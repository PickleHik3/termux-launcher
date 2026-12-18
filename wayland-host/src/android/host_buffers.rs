//! Buffers the compositor lends to a client to draw into (`tl_buffer_pool_v1`), so a frame reaches
//! the window's layer without a copy.
//!
//! The host allocates a hardware buffer the display can show, and hands the client its dma-buf.
//! The client draws into it (the Mesa add-on's Vulkan swapchain blits each frame there), wraps it
//! in a wl_buffer through linux-dmabuf and commits it as usual. On a commit the host knows its
//! own buffer by the dma-buf's inode, and a window on its layer shows the hardware buffer itself;
//! anywhere else (the view, a picture) the hardware buffer is read like any frame.
//!
//! A buffer lives as long as the client's `tl_pool_buffer_v1` object: destroying it, or the client
//! going away, gives it back. What the display still reads, it keeps its own reference to. The
//! rules (formats, budget, who holds a buffer) are in `crate::lent`.
//!
//! The host refuses (`failed`) whenever it cannot lend a buffer the display shows safely, and the
//! client keeps its own buffers: no NDK entry points, a format other than public RGBA, a size out
//! of range, no dma-buf behind the hardware buffer (the emulators' gralloc has none), the budget.

use std::os::fd::{AsFd, AsRawFd, FromRawFd, OwnedFd, RawFd};
use std::os::raw::c_int;

use smithay::reexports::wayland_server::protocol::wl_buffer::WlBuffer;
use smithay::reexports::wayland_server::{Client, DataInit, Dispatch, DisplayHandle, GlobalDispatch, New};
use smithay::wayland::dmabuf::get_dmabuf;

use crate::lent::{self, Loans, Writer};

use super::host::State;
use super::log::{linfo, lwarn};
use super::surface_ndk::{self as ndk, AHardwareBufferDesc, HardwareBuffer};

#[allow(clippy::all, non_upper_case_globals, non_camel_case_types, unused_imports, dead_code)]
pub mod protocol {
    use smithay::reexports::wayland_server;
    use smithay::reexports::wayland_server::protocol::*;
    pub mod __interfaces {
        use smithay::reexports::wayland_server::backend as wayland_backend;
        use smithay::reexports::wayland_server::protocol::__interfaces::*;
        wayland_scanner::generate_interfaces!("protocols/tl-buffer-pool-v1.xml");
    }
    use self::__interfaces::*;
    wayland_scanner::generate_server_code!("protocols/tl-buffer-pool-v1.xml");
}

use protocol::tl_buffer_pool_v1::{self, TlBufferPoolV1};
use protocol::tl_pool_buffer_v1::{self, TlPoolBufferV1};

/// Offered only where the platform can hand out a hardware buffer's dma-buf (API 26) and say
/// which formats it can show (API 29).
pub fn create_global(dh: &DisplayHandle) {
    if ndk::surface_ndk().is_some_and(|n| n.send_handle.is_some() && n.buffer_is_supported.is_some()) {
        dh.create_global::<State, TlBufferPoolV1, ()>(2, ());
    } else {
        linfo!("host buffers: not offered on this system");
    }
}

/// One lent buffer.
pub struct Lent {
    pub buffer: HardwareBuffer,
    pub size: (i32, i32),
    /// Bytes per row of the hardware buffer.
    pub stride: u32,
    ino: u64,
}

impl Lent {
    /// Its dma-buf's inode, the id the layer knows it by.
    pub fn id(&self) -> u64 {
        self.ino
    }

    pub fn bytes(&self) -> u64 {
        lent::buffer_bytes(self.stride, self.size.1 as u32)
    }
}

/// Every buffer lent and not given back.
pub struct HostBuffers {
    lent: Vec<Lent>,
    loans: Loans,
}

// The hardware buffers are refcounted platform objects; this store lives on the compositor thread.
unsafe impl Send for HostBuffers {}

impl Drop for HostBuffers {
    /// The compositor stops with loans still out: the references this store holds go back.
    fn drop(&mut self) {
        if let Some(n) = ndk::surface_ndk() {
            for l in self.lent.drain(..) {
                // SAFETY: the reference `allocate` took.
                unsafe { (n.buffer_release)(l.buffer) };
            }
        }
    }
}

impl Default for HostBuffers {
    fn default() -> Self {
        HostBuffers { lent: Vec::new(), loans: Loans::new(lent::budget_bytes(total_ram())) }
    }
}

/// The device's physical memory in bytes; 0 when the platform does not say.
fn total_ram() -> u64 {
    // SAFETY: sysconf only reads.
    let (pages, size) = unsafe { (libc::sysconf(libc::_SC_PHYS_PAGES), libc::sysconf(libc::_SC_PAGESIZE)) };
    if pages > 0 && size > 0 {
        pages as u64 * size as u64
    } else {
        0
    }
}

/// The inode of a dmabuf wl_buffer's first plane; None for anything else.
pub fn inode_of(buffer: &WlBuffer) -> Option<u64> {
    let dmabuf = get_dmabuf(buffer).ok()?;
    let fd = dmabuf.handles().next()?;
    inode(fd.as_raw_fd())
}

impl HostBuffers {
    /// The lent buffer `buffer` was made from, if it is one.
    pub fn of(&self, buffer: &WlBuffer) -> Option<&Lent> {
        if self.lent.is_empty() {
            return None;
        }
        let ino = inode_of(buffer)?;
        self.lent.iter().find(|l| l.ino == ino)
    }

    pub fn count(&self) -> usize {
        self.lent.len()
    }

    /// What a read of buffer `ino` needs: its hardware buffer, bytes per row and rows.
    fn lending(&self, ino: u64) -> Option<(HardwareBuffer, usize, usize)> {
        self.lent.iter().find(|l| l.ino == ino).map(|l| (l.buffer, l.stride as usize, l.size.1 as usize))
    }

    /// Allocates one buffer for a client that draws rows of at least `stride` bytes; its dma-buf,
    /// its own row length, the size of the dma-buf and its inode. `others` is what the windows'
    /// own layer buffers hold, which share the budget.
    fn allocate(&mut self, writer: Writer, width: u32, height: u32, fourcc: u32, stride: u32, others: u64) -> Result<(OwnedFd, u32, u32, u64), &'static str> {
        let n = ndk::surface_ndk().ok_or("no NDK")?;
        let send = n.send_handle.ok_or("no sendHandleToUnixSocket")?;
        let is_supported = n.buffer_is_supported.ok_or("no isSupported")?;
        let format = lent::lent_format(fourcc).ok_or("format")?;
        if width == 0 || height == 0 || width > 8192 || height > 8192 || stride % 4 != 0 || stride / 4 < width {
            return Err("size");
        }
        // The platform picks the row length (Adreno pads 512 px rows to 768); the client writes
        // rows of the length the answer says. CPU read keeps gralloc's layout linear and lets the
        // host read the buffer when the window is not on its layer.
        let desc = AHardwareBufferDesc {
            width,
            height,
            layers: 1,
            format,
            usage: lent::usage_for(writer),
            ..Default::default()
        };
        // A format the display can scan out but SurfaceFlinger cannot draw with the GPU brings
        // SurfaceFlinger down (and every app with it) the first time it composes the layer.
        // SAFETY: a valid description.
        if unsafe { is_supported(&desc) } == 0 {
            return Err("unsupported");
        }
        let mut buffer: HardwareBuffer = std::ptr::null_mut();
        // SAFETY: desc and the out pointer are valid for the call.
        let rc = unsafe { (n.buffer_allocate)(&desc, &mut buffer) };
        if rc != 0 || buffer.is_null() {
            return Err("allocate");
        }
        let release = |b: HardwareBuffer| unsafe { (n.buffer_release)(b) };
        let mut out = AHardwareBufferDesc::default();
        // SAFETY: a live buffer and a valid out pointer.
        unsafe { (n.buffer_describe)(buffer, &mut out) };
        let row = out.stride * 4;
        if row < stride {
            release(buffer);
            linfo!("host buffers: {width}x{height} has rows of {} px, the client needs {stride} bytes", out.stride);
            return Err("stride");
        }
        let bytes = lent::buffer_bytes(row, height);
        if !self.loans.fits(bytes, others) {
            release(buffer);
            return Err("budget");
        }
        let fd = match dmabuf_of(buffer, send) {
            Ok(fd) => fd,
            Err(e) => {
                release(buffer);
                return Err(e);
            }
        };
        // SAFETY: a valid fd this function owns; the offset is put back.
        let size = unsafe {
            let end = libc::lseek(fd.as_raw_fd(), 0, libc::SEEK_END);
            libc::lseek(fd.as_raw_fd(), 0, libc::SEEK_SET);
            end as i64
        };
        let Some(ino) = inode(fd.as_raw_fd()) else {
            release(buffer);
            return Err("fstat");
        };
        if size < bytes as i64 {
            release(buffer);
            return Err("small");
        }
        if self.loans.lend(ino, bytes, others).is_err() {
            release(buffer);
            return Err("budget");
        }
        self.lent.push(Lent { buffer, size: (width as i32, height as i32), stride: row, ino });
        Ok((fd, row, size.min(i64::from(u32::MAX)) as u32, ino))
    }

    /// The client gave buffer `ino` up, or went away.
    fn give_back(&mut self, ino: u64) {
        self.loans.give_back(ino);
        if let Some(k) = self.lent.iter().position(|l| l.ino == ino) {
            let l = self.lent.swap_remove(k);
            if let Some(n) = ndk::surface_ndk() {
                // SAFETY: the reference this store took; the display keeps its own while it shows it.
                unsafe { (n.buffer_release)(l.buffer) };
            }
        }
    }
}

fn inode(fd: RawFd) -> Option<u64> {
    let mut st: libc::stat = unsafe { std::mem::zeroed() };
    // SAFETY: a valid out pointer; a bad fd only fails.
    (unsafe { libc::fstat(fd, &mut st) } == 0).then_some(st.st_ino as u64)
}

/// The dma-buf behind a hardware buffer: its native handle goes through a socket pair (the only
/// public way out), and the one fd that is a dma-buf is kept.
fn dmabuf_of(buffer: HardwareBuffer, send: unsafe extern "C" fn(HardwareBuffer, c_int) -> c_int) -> Result<OwnedFd, &'static str> {
    let mut pair = [-1 as c_int; 2];
    // SAFETY: a valid out array.
    if unsafe { libc::socketpair(libc::AF_UNIX, libc::SOCK_SEQPACKET | libc::SOCK_CLOEXEC, 0, pair.as_mut_ptr()) } != 0 {
        return Err("socketpair");
    }
    // SAFETY: both fds were just made and are owned here.
    let (a, b) = unsafe { (OwnedFd::from_raw_fd(pair[0]), OwnedFd::from_raw_fd(pair[1])) };
    // SAFETY: a live buffer and an open socket.
    if unsafe { send(buffer, a.as_raw_fd()) } != 0 {
        return Err("send");
    }
    let mut data = [0u8; 4096];
    let mut control = [0u8; 512];
    let mut iov = libc::iovec { iov_base: data.as_mut_ptr() as *mut _, iov_len: data.len() };
    let mut msg: libc::msghdr = unsafe { std::mem::zeroed() };
    msg.msg_iov = &mut iov;
    msg.msg_iovlen = 1;
    msg.msg_control = control.as_mut_ptr() as *mut _;
    msg.msg_controllen = control.len() as _;
    // SAFETY: msg points at live buffers of the lengths given.
    if unsafe { libc::recvmsg(b.as_fd().as_raw_fd(), &mut msg, libc::MSG_CMSG_CLOEXEC) } < 0 {
        return Err("recvmsg");
    }
    let mut fds: Vec<OwnedFd> = Vec::new();
    // SAFETY: walking the control buffer recvmsg filled, with the libc macros.
    unsafe {
        let mut c = libc::CMSG_FIRSTHDR(&msg);
        while !c.is_null() {
            if (*c).cmsg_level == libc::SOL_SOCKET && (*c).cmsg_type == libc::SCM_RIGHTS {
                let count = ((*c).cmsg_len as usize - libc::CMSG_LEN(0) as usize) / std::mem::size_of::<c_int>();
                let p = libc::CMSG_DATA(c) as *const c_int;
                for k in 0..count {
                    fds.push(OwnedFd::from_raw_fd(std::ptr::read_unaligned(p.add(k))));
                }
            }
            c = libc::CMSG_NXTHDR(&msg, c);
        }
    }
    let n = fds.len();
    let pick = fds.into_iter().find(|fd| {
        std::fs::read_link(format!("/proc/self/fd/{}", fd.as_raw_fd())).is_ok_and(|p| p.to_string_lossy().contains("dmabuf"))
    });
    match pick {
        Some(fd) => Ok(fd),
        None => {
            // The emulators' gralloc has no dma-buf behind a hardware buffer.
            lwarn!("host buffers: none of the buffer's {n} fds is a dma-buf");
            Err("no dmabuf")
        }
    }
}

impl GlobalDispatch<TlBufferPoolV1, ()> for State {
    fn bind(_state: &mut State, _dh: &DisplayHandle, _client: &Client, resource: New<TlBufferPoolV1>, _data: &(), data_init: &mut DataInit<'_, State>) {
        data_init.init(resource, ());
    }
}

impl Dispatch<TlBufferPoolV1, ()> for State {
    fn request(
        state: &mut State,
        _client: &Client,
        _resource: &TlBufferPoolV1,
        request: tl_buffer_pool_v1::Request,
        _data: &(),
        _dh: &DisplayHandle,
        data_init: &mut DataInit<'_, State>,
    ) {
        let (id, width, height, format, stride, writer) = match request {
            tl_buffer_pool_v1::Request::Allocate { id, width, height, format, stride } => (id, width, height, format, stride, Writer::Gpu),
            tl_buffer_pool_v1::Request::AllocateCpu { id, width, height, format, stride } => (id, width, height, format, stride, Writer::Cpu),
            _ => return,
        };
        {
            let others = state.own_layer_bytes();
            match state.host_buffers.allocate(writer, width, height, format, stride, others) {
                Ok((fd, stride, size, ino)) => {
                    if let Some((buffer, row, rows)) = state.host_buffers.lending(ino) {
                        state.maps.lend(ino, buffer, row, rows);
                    }
                    let lent = data_init.init(id, ino);
                    lent.ready(fd.as_fd(), stride, 0, size);
                    let how = if writer == Writer::Cpu { " cpu" } else { "" };
                    linfo!("host buffers: lent {width}x{height} stride {stride} ({} lent){how}", state.host_buffers.count());
                }
                Err(why) => {
                    let lent = data_init.init(id, 0);
                    lent.failed();
                    lwarn!("host buffers: no {width}x{height} buffer ({why})");
                }
            }
        }
    }
}

impl Dispatch<TlPoolBufferV1, u64> for State {
    fn request(
        _state: &mut State,
        _client: &Client,
        _resource: &TlPoolBufferV1,
        _request: tl_pool_buffer_v1::Request,
        _data: &u64,
        _dh: &DisplayHandle,
        _data_init: &mut DataInit<'_, State>,
    ) {
    }

    /// The client destroyed the object, or it went away without: either way the loan ends.
    fn destroyed(state: &mut State, _client: smithay::reexports::wayland_server::backend::ClientId, _resource: &TlPoolBufferV1, ino: &u64) {
        if *ino != 0 {
            state.maps.unlend(*ino);
            state.host_buffers.give_back(*ino);
        }
    }
}
