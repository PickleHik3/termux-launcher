//! Where a committed buffer's pixels are read from: a wl_shm pool, or a linear single-plane
//! dmabuf mapped read-only. Both give the copy the same description (size, stride, offset,
//! format), so the paced copy path, crop and size cap are shared.
//!
//! A dmabuf the host lent to its client (`host_buffers`) is read through its hardware buffer
//! instead (`AHardwareBuffer_lock`, which does the cache maintenance gralloc wants), so a window
//! that is not on its layer shows a lent frame like any other.
//!
//! A dmabuf is mapped once per wl_buffer (whole fd, offset 0, so the plane offset is honoured by
//! the copy's own bounds check) and unmapped when the client destroys the buffer. Each read is
//! bracketed with DMA_BUF_IOCTL_SYNC (start/end, read); a driver without it is logged once and
//! read anyway (KGSL attaches no implicit fence, and the client's release follows our tick).

use std::collections::HashMap;
use std::os::fd::AsRawFd;
use std::sync::atomic::{AtomicBool, Ordering};

use smithay::backend::allocator::dmabuf::{Dmabuf, DmabufSyncFlags};
use smithay::backend::allocator::{Buffer, Fourcc, Modifier};
use smithay::reexports::wayland_server::backend::ObjectId;
use smithay::reexports::wayland_server::protocol::wl_buffer::WlBuffer;
use smithay::reexports::wayland_server::protocol::wl_shm;
use smithay::reexports::wayland_server::Resource;
use smithay::wayland::dmabuf::get_dmabuf;
use smithay::wayland::shm::with_buffer_contents;

use crate::pixels::{self, PixelFormat};

use super::log::lwarn;
use super::surface_ndk::{self as ndk, HardwareBuffer};

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Kind {
    Shm,
    Dmabuf,
    /// A dmabuf the host lent (`host_buffers`).
    Lent,
}

impl Kind {
    pub fn name(self) -> &'static str {
        match self {
            Kind::Shm => "shm",
            Kind::Dmabuf => "dmabuf",
            Kind::Lent => "lent",
        }
    }
}

/// One buffer as the copy sees it. `offset` and `stride` are bytes into the readable range.
#[derive(Clone, Copy, Debug)]
pub struct Desc {
    pub kind: Kind,
    pub width: i32,
    pub height: i32,
    pub stride: i32,
    pub offset: i64,
    /// DRM fourcc (wl_shm's ARGB/XRGB codes 0 and 1 are given as their DRM codes).
    pub fourcc: u32,
    pub modifier: u64,
    pub format: PixelFormat,
}

/// `AR24` and the like, for the log.
pub fn fourcc_name(fourcc: u32) -> String {
    fourcc.to_le_bytes().iter().map(|&b| if b.is_ascii_graphic() { b as char } else { '?' }).collect()
}

/// The dmabuf formats the host advertises, each with the linear modifier only: anything tiled or
/// compressed could not be read by a plain mapping.
pub fn advertised_formats() -> Vec<smithay::backend::allocator::Format> {
    [Fourcc::Argb8888, Fourcc::Xrgb8888, Fourcc::Abgr8888, Fourcc::Xbgr8888]
        .into_iter()
        .map(|code| smithay::backend::allocator::Format { code, modifier: Modifier::Linear })
        .collect()
}

/// Whether an imported dmabuf is one the copy can read; the reason when not.
pub fn check_import(dmabuf: &Dmabuf) -> Result<(), &'static str> {
    let format = dmabuf.format();
    if pixels::drm_format(format.code as u32).is_none() {
        return Err("format");
    }
    if format.modifier != Modifier::Linear {
        return Err("modifier");
    }
    if dmabuf.num_planes() != 1 {
        return Err("planes");
    }
    let size = dmabuf.size();
    let stride = dmabuf.strides().next().unwrap_or(0) as i64;
    if size.w <= 0 || size.h <= 0 || stride < size.w as i64 * 4 {
        return Err("size or stride");
    }
    Ok(())
}

/// A read-only mapping of a whole dmabuf fd, unmapped on drop.
struct Mapping {
    ptr: *mut libc::c_void,
    len: usize,
}

impl Mapping {
    fn new(dmabuf: &Dmabuf) -> Result<Mapping, String> {
        let fd = dmabuf.handles().next().ok_or("no plane")?.as_raw_fd();
        // SAFETY: lseek on a dmabuf fd we hold; SEEK_END gives the buffer's size.
        let end = unsafe { libc::lseek(fd, 0, libc::SEEK_END) };
        // SAFETY: as above; put the offset back for anyone else reading the fd.
        unsafe { libc::lseek(fd, 0, libc::SEEK_SET) };
        let len = usize::try_from(end).ok().filter(|l| *l > 0).ok_or_else(|| format!("size {end}"))?;
        // SAFETY: a fresh shared read-only mapping of `len` bytes of an fd we hold; unmapped in Drop.
        let ptr = unsafe { libc::mmap(std::ptr::null_mut(), len, libc::PROT_READ, libc::MAP_SHARED, fd, 0) };
        if ptr == libc::MAP_FAILED {
            return Err(std::io::Error::last_os_error().to_string());
        }
        Ok(Mapping { ptr, len })
    }
}

impl Drop for Mapping {
    fn drop(&mut self) {
        // SAFETY: ptr and len are exactly what mmap returned.
        unsafe { libc::munmap(self.ptr, self.len) };
    }
}

/// A lent hardware buffer read through `AHardwareBuffer_lock`. It holds its own reference, so a
/// wl_buffer outlives the client's `tl_pool_buffer_v1` it was made from.
struct LentRead {
    buffer: HardwareBuffer,
    /// Bytes per row, and rows.
    stride: usize,
    rows: usize,
}

impl LentRead {
    fn new(buffer: HardwareBuffer, stride: usize, rows: usize) -> Option<LentRead> {
        let n = ndk::surface_ndk()?;
        // SAFETY: a live buffer the host lent; this takes a reference of its own.
        unsafe { (n.buffer_acquire)(buffer) };
        Some(LentRead { buffer, stride, rows })
    }
}

impl Drop for LentRead {
    fn drop(&mut self) {
        if let Some(n) = ndk::surface_ndk() {
            // SAFETY: the reference `new` took.
            unsafe { (n.buffer_release)(self.buffer) };
        }
    }
}

/// How one dmabuf wl_buffer is read.
enum Backing {
    Map(Mapping),
    Lent(LentRead),
}

/// A lent buffer the reads may use: its hardware buffer and bytes per row.
#[derive(Clone, Copy)]
struct Lending {
    buffer: HardwareBuffer,
    stride: usize,
    rows: usize,
}

/// Mappings per dmabuf wl_buffer. `None` marks a buffer whose mapping failed: it is dropped
/// (logged once) and not tried again.
#[derive(Default)]
pub struct DmabufMaps {
    maps: HashMap<ObjectId, Option<Backing>>,
    /// The buffers lent to clients, by dma-buf inode.
    lent: HashMap<u64, Lending>,
}

impl DmabufMaps {
    /// The client destroyed `buffer`.
    pub fn forget(&mut self, buffer: &WlBuffer) {
        self.maps.remove(&buffer.id());
    }

    pub fn clear(&mut self) {
        self.maps.clear();
    }

    /// Buffer `ino` was lent to a client: a wl_buffer made from it is read through `buffer`.
    pub fn lend(&mut self, ino: u64, buffer: HardwareBuffer, stride: usize, rows: usize) {
        self.lent.insert(ino, Lending { buffer, stride, rows });
    }

    /// The client gave `ino` back. Readers made from it keep their own reference.
    pub fn unlend(&mut self, ino: u64) {
        self.lent.remove(&ino);
    }
}

static SYNC_FAILED_LOGGED: AtomicBool = AtomicBool::new(false);

fn sync(dmabuf: &Dmabuf, flags: DmabufSyncFlags) {
    if let Err(e) = dmabuf.sync_plane(0, flags | DmabufSyncFlags::READ) {
        if !SYNC_FAILED_LOGGED.swap(true, Ordering::Relaxed) {
            lwarn!("DMA_BUF_IOCTL_SYNC failed ({e}); dmabufs are read without it");
        }
    }
}

/// The inode of a dmabuf fd, the id a lent buffer is known by.
fn inode(fd: std::os::fd::RawFd) -> Option<u64> {
    let mut st: libc::stat = unsafe { std::mem::zeroed() };
    // SAFETY: a valid out pointer; a bad fd only fails.
    (unsafe { libc::fstat(fd, &mut st) } == 0).then_some(st.st_ino as u64)
}

/// Locks a lent buffer for reading, calls `f` with its pixels and unlocks it. None when the
/// platform refuses the lock (logged once): the window keeps its previous frame.
fn read_lent<R>(l: &LentRead, f: impl FnOnce(*const u8, usize) -> Option<R>) -> Option<R> {
    static LOCK_FAILED_LOGGED: AtomicBool = AtomicBool::new(false);
    let n = ndk::surface_ndk()?;
    let mut addr: *mut libc::c_void = std::ptr::null_mut();
    // SAFETY: a live buffer; no fence (the commit took effect after the client's fence signalled).
    let rc = unsafe { (n.buffer_lock)(l.buffer, ndk::USAGE_CPU_READ_RARELY, -1, std::ptr::null(), &mut addr) };
    if rc != 0 || addr.is_null() {
        if !LOCK_FAILED_LOGGED.swap(true, Ordering::Relaxed) {
            lwarn!("a lent buffer cannot be locked for reading ({rc}); its window keeps its previous frame");
        }
        return None;
    }
    let result = f(addr as *const u8, l.stride * l.rows);
    // SAFETY: the buffer this call locked.
    unsafe { (n.buffer_unlock)(l.buffer, std::ptr::null_mut()) };
    result
}

/// A buffer's size in pixels without reading its pixels; None for a buffer that is neither shm
/// nor dmabuf.
pub fn buffer_size(buffer: &WlBuffer) -> Option<(i32, i32)> {
    if let Ok(dmabuf) = get_dmabuf(buffer) {
        let size = dmabuf.size();
        return Some((size.w, size.h));
    }
    with_buffer_contents(buffer, |_, _, data| (data.width, data.height)).ok()
}

/// Whether the buffer may still be written after a commit that brought no fence: any but shm.
pub fn may_settle(buffer: &WlBuffer) -> bool {
    get_dmabuf(buffer).is_ok()
}

/// Whether the buffer's pixel format has no alpha (XRGB, XBGR), without reading its pixels.
pub fn has_no_alpha(buffer: &WlBuffer) -> bool {
    if let Ok(dmabuf) = get_dmabuf(buffer) {
        return pixels::drm_format(dmabuf.format().code as u32).is_some_and(|f| f.opaque);
    }
    with_buffer_contents(buffer, |_, _, data| matches!(data.format, wl_shm::Format::Xrgb8888 | wl_shm::Format::Xbgr8888)).unwrap_or(false)
}

/// Calls `f` with the buffer's readable bytes (pointer and length) and its description. Ok(None)
/// when the buffer is of a format the copy does not take, or its dmabuf could not be mapped (the
/// window keeps its previous frame); Err for a buffer that is neither shm nor dmabuf.
pub fn with_pixels<R>(
    buffer: &WlBuffer,
    maps: &mut DmabufMaps,
    f: impl FnOnce(*const u8, usize, &Desc) -> Option<R>,
) -> Result<Option<R>, String> {
    if let Ok(dmabuf) = get_dmabuf(buffer) {
        let Some(format) = pixels::drm_format(dmabuf.format().code as u32) else { return Ok(None) };
        let (Some(offset), Some(stride)) = (dmabuf.offsets().next(), dmabuf.strides().next()) else {
            return Ok(None);
        };
        let size = dmabuf.size();
        let desc = Desc {
            kind: Kind::Dmabuf,
            width: size.w,
            height: size.h,
            stride: i32::try_from(stride).unwrap_or(-1),
            offset: offset as i64,
            fourcc: dmabuf.format().code as u32,
            modifier: u64::from(dmabuf.format().modifier),
            format,
        };
        let id = buffer.id();
        let lent = &maps.lent;
        let backing = maps.maps.entry(id).or_insert_with(|| {
            let lending = dmabuf.handles().next().and_then(|fd| inode(fd.as_raw_fd())).and_then(|ino| lent.get(&ino));
            if let Some(l) = lending {
                return LentRead::new(l.buffer, l.stride, l.rows).map(Backing::Lent);
            }
            match Mapping::new(dmabuf) {
                Ok(m) => Some(Backing::Map(m)),
                Err(e) => {
                    lwarn!("dmabuf {}x{}: cannot map ({e}); this buffer is not shown", size.w, size.h);
                    None
                }
            }
        });
        match backing.as_ref() {
            None => return Ok(None),
            Some(Backing::Map(mapping)) => {
                sync(dmabuf, DmabufSyncFlags::START);
                let result = f(mapping.ptr as *const u8, mapping.len, &desc);
                sync(dmabuf, DmabufSyncFlags::END);
                return Ok(result);
            }
            Some(Backing::Lent(l)) => {
                let desc = Desc { kind: Kind::Lent, ..desc };
                return Ok(read_lent(l, |ptr, len| f(ptr, len, &desc)));
            }
        }
    }
    with_buffer_contents(buffer, |ptr, len, data| {
        let (format, fourcc) = match data.format {
            wl_shm::Format::Argb8888 => (pixels::ARGB, pixels::DRM_FORMAT_ARGB8888),
            wl_shm::Format::Xrgb8888 => (pixels::XRGB, pixels::DRM_FORMAT_XRGB8888),
            wl_shm::Format::Abgr8888 => (pixels::ABGR, pixels::DRM_FORMAT_ABGR8888),
            wl_shm::Format::Xbgr8888 => (pixels::XBGR, pixels::DRM_FORMAT_XBGR8888),
            _ => return None,
        };
        let desc = Desc {
            kind: Kind::Shm,
            width: data.width,
            height: data.height,
            stride: data.stride,
            offset: data.offset as i64,
            fourcc,
            modifier: 0,
            format,
        };
        f(ptr, len, &desc)
    })
    .map_err(|e| format!("{e:?}"))
}
