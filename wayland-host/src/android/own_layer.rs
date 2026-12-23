//! A window's own layer: a child of the launcher's SurfaceView layer, shown from buffers the
//! compositor owns.
//!
//! The launcher's SurfaceView hands over its Surface; the layer is created under it with
//! `ASurfaceControl_createFromWindow`, so it moves, clips and hides with the SurfaceView while the
//! launcher draws nothing for it. Each frame is written into one of `frame_pool::SLOTS` hardware
//! buffers the display has let go, only where it changed (`FramePool`), and set on the layer in
//! one transaction. The display hands a buffer back through the completion of the transaction
//! that replaced it, with a fence the next write waits on.
//!
//! A window whose client draws into buffers the host lent it (`host_buffers`) shows those on the
//! layer as they are (`present_lent`): no copy, and the layer's own buffers are freed once lent
//! frames run unbroken. A lent buffer goes back to the client only after the display's previous-release fence for it fires
//! (`LentHolds`).
//!
//! Completions arrive on a binder thread and may outlive the layer: the SurfaceControl is released
//! by whichever comes last, the layer's drop or the final completion.

use std::os::raw::{c_int, c_void};
use std::sync::atomic::{AtomicBool, AtomicI32, AtomicU32, Ordering};
use std::sync::{Arc, Mutex};
use std::time::Instant;

use crate::flush;
use crate::frame_pool::{FramePool, SLOTS};
use crate::geometry::Rect;
use crate::lent::LentHolds;
use crate::region::{Region, MAX_RECTS};

use super::log::{linfo, lwarn};
use super::surface_ndk::{self as ndk, ARect, AHardwareBufferDesc, HardwareBuffer, SurfaceControl, SurfaceNdk, TransactionStats};
use super::window::{NativeWindow, PostTiming, TraceSection};

/// Why a frame did not reach the layer.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum LayerError {
    /// Every buffer is on screen or still in the display's hands: the frame waits for the next tick.
    Busy,
    /// The buffers for a new size could not be allocated.
    Alloc,
    /// A buffer could not be locked for writing (the platform's code).
    Lock(i32),
}

struct Slot {
    free: AtomicBool,
    /// The fence the next write waits on, handed over by a completion; -1 for none.
    fence: AtomicI32,
}

struct Shared {
    control: SurfaceControl,
    slots: [Slot; SLOTS],
    /// Bumped with each new set of buffers: a completion of an older set frees nothing.
    generation: AtomicU32,
    /// Transactions applied and not completed yet.
    pending: AtomicU32,
    retired: AtomicBool,
    released: AtomicBool,
    /// Lent buffers (by dma-buf inode) the display let go, each with the fence it reads until.
    let_go: Mutex<Vec<(u64, c_int)>>,
}

// The SurfaceControl is a refcounted platform object, usable from any thread.
unsafe impl Send for Shared {}
unsafe impl Sync for Shared {}

impl Shared {
    /// Releases the SurfaceControl once: after the layer is gone and nothing is in flight.
    fn release_if_done(&self) {
        if self.retired.load(Ordering::SeqCst) && self.pending.load(Ordering::SeqCst) == 0 && !self.released.swap(true, Ordering::SeqCst) {
            if let Some(n) = ndk::surface_ndk() {
                // SAFETY: the control this layer created; nothing uses it any more.
                unsafe { (n.control_release)(self.control) }
            }
            for s in &self.slots {
                close_fence(s.fence.swap(-1, Ordering::AcqRel));
            }
            if let Ok(mut l) = self.let_go.lock() {
                l.drain(..).for_each(|(_, f)| close_fence(f));
            }
        }
    }
}

fn close_fence(fd: c_int) {
    if fd >= 0 {
        // SAFETY: a fence fd this layer owns.
        unsafe { libc::close(fd) };
    }
}

/// What a transaction's completion frees.
struct Done {
    shared: Arc<Shared>,
    generation: u32,
    /// The buffer this transaction replaced on screen.
    previous: Option<usize>,
    /// The lent buffer it replaced (its dma-buf inode).
    previous_lent: Option<u64>,
}

unsafe extern "C" fn on_complete(context: *mut c_void, stats: TransactionStats) {
    // SAFETY: `context` is the Box this layer leaked for exactly this callback.
    let done = Box::from_raw(context as *mut Done);
    let shared = &done.shared;
    let fence = match ndk::surface_ndk() {
        Some(n) => (n.previous_release_fence)(stats, shared.control),
        None => -1,
    };
    match done.previous {
        Some(p) if done.generation == shared.generation.load(Ordering::Acquire) && !shared.retired.load(Ordering::Acquire) => {
            close_fence(shared.slots[p].fence.swap(fence, Ordering::AcqRel));
            shared.slots[p].free.store(true, Ordering::Release);
        }
        _ => match (done.previous_lent, shared.let_go.lock()) {
            (Some(ino), Ok(mut l)) if !shared.retired.load(Ordering::Acquire) => l.push((ino, fence)),
            _ => close_fence(fence),
        },
    }
    shared.pending.fetch_sub(1, Ordering::SeqCst);
    shared.release_if_done();
}

/// The buffers of one size.
struct Buffers {
    handles: [HardwareBuffer; SLOTS],
    /// Each buffer's pixels once it has been locked, for as long as it lives; null when it is locked
    /// for one frame at a time.
    kept: [*mut c_void; SLOTS],
    /// Whether these buffers may stay locked (`flush`): known at the first lock.
    keep: Option<bool>,
    /// In bytes.
    stride: usize,
    frames: FramePool,
}

impl Buffers {
    /// Lets the buffers go; the display keeps its own reference to one it still shows.
    fn release(self, n: &SurfaceNdk) {
        for (&h, kept) in self.handles.iter().zip(self.kept) {
            // SAFETY: handles this layer allocated, unlocked first when they stayed locked.
            unsafe {
                if !kept.is_null() {
                    (n.buffer_unlock)(h, std::ptr::null_mut());
                }
                (n.buffer_release)(h)
            }
        }
    }

    /// The pixels of buffer `slot`, once `fence` has fired. A buffer stays locked from its first frame
    /// on where the written lines can be flushed instead; `written` ends the frame either way.
    fn pixels(&mut self, n: &SurfaceNdk, slot: usize, fence: c_int) -> Result<*mut c_void, i32> {
        if !self.kept[slot].is_null() {
            wait_fence(fence);
            return Ok(self.kept[slot]);
        }
        let mut addr: *mut c_void = std::ptr::null_mut();
        // SAFETY: a live buffer; the lock waits on the fence and takes it.
        let rc = unsafe { (n.buffer_lock)(self.handles[slot], ndk::USAGE_CPU_WRITE_OFTEN, fence, std::ptr::null(), &mut addr) };
        if rc != 0 || addr.is_null() {
            return Err(rc);
        }
        let keep = *self.keep.get_or_insert_with(|| {
            let keep = flush::CAN_FLUSH && std::fs::read_to_string("/proc/self/maps").is_ok_and(|maps| flush::is_dma_buf(&maps, addr as usize));
            linfo!("layer: {}", if keep { "flushes only the lines it writes" } else { "locks a whole buffer for each frame" });
            keep
        });
        if keep {
            self.kept[slot] = addr;
        }
        Ok(addr)
    }

    /// Hands what `copy` covers of buffer `slot` to the display; returns the fence it must wait on,
    /// or -1.
    fn written(&self, n: &SurfaceNdk, slot: usize, copy: &Region) -> c_int {
        let mut acquire: c_int = -1;
        // SAFETY: the buffer `pixels` locked, whose mapping holds `copy` (clipped to its size).
        unsafe {
            if self.kept[slot].is_null() {
                (n.buffer_unlock)(self.handles[slot], &mut acquire);
            } else {
                flush::flush(self.kept[slot] as *const u8, self.stride, copy);
            }
        }
        acquire
    }
}

/// Waits until `fence` fires and closes it: the wait `AHardwareBuffer_lock` does for a buffer that is
/// not locked already.
fn wait_fence(fence: c_int) {
    if fence < 0 {
        return;
    }
    let mut pfd = libc::pollfd { fd: fence, events: libc::POLLIN, revents: 0 };
    // SAFETY: one valid pollfd. A signal only starts the wait over.
    while unsafe { libc::poll(&mut pfd, 1, -1) } < 0 && std::io::Error::last_os_error().raw_os_error() == Some(libc::EINTR) {}
    close_fence(fence);
}

/// Whether the parent window's size must be asked again for the frame about to be shown: never
/// asked yet (`dest` is 0x0), or the frame's size changed. The launcher demotes a window before it
/// moves or resizes and every promotion makes a new SurfaceView and layer, so the parent's size is
/// fixed for a layer's life; a new frame size is the cheap sign that the window changed anyway.
fn must_read_dest(dest: (i32, i32), buffers: Option<(i32, i32)>, size: (i32, i32)) -> bool {
    dest == (0, 0) || buffers != Some(size)
}

/// Tells the display which part of the frame changed; a frame that changed nothing names one empty
/// rectangle.
///
/// # Safety
/// `t` and `control` must be live.
unsafe fn set_damage(n: &SurfaceNdk, t: ndk::Transaction, control: SurfaceControl, damage: Region) {
    let mut rects = [ARect::of((0, 0, 0, 0)); MAX_RECTS];
    for (to, &r) in rects.iter_mut().zip(damage.rects()) {
        *to = ARect::of(r);
    }
    (n.set_damage_region)(t, control, rects.as_ptr(), damage.rects().len().max(1) as u32);
}

/// Lent frames in a row after which the layer's own buffers are freed.
const LENT_RUN_FREES_OWN: u32 = 8;

pub struct OwnLayer {
    /// The launcher's SurfaceView Surface: the layer's parent, and the size it fills.
    parent: NativeWindow,
    shared: Arc<Shared>,
    buffers: Option<Buffers>,
    opaque: Option<bool>,
    dest: (i32, i32),
    presented: u64,
    /// The lent buffers the display may still read.
    lent: LentHolds<c_int>,
    /// The size of the last lent frame: the parent's size is asked again when it changes.
    lent_size: Option<(i32, i32)>,
    /// Lent frames in a row. A swapchain can be part lent, part the app's own (the budget ran
    /// out midway): the layer's own buffers are freed only once lent frames run unbroken.
    lent_run: u32,
}

// Created on the JNI thread, then used only on the compositor thread.
unsafe impl Send for OwnLayer {}

impl OwnLayer {
    /// A layer under `parent`'s; None (logged) on a system without SurfaceControl or when the
    /// platform refuses one.
    pub fn create(parent: NativeWindow) -> Option<OwnLayer> {
        let n = ndk::surface_ndk()?;
        // SAFETY: `parent` holds a live window reference; the name is NUL-terminated.
        let control = unsafe { (n.create_from_window)(parent.ptr(), b"TL linux window\0".as_ptr() as *const std::os::raw::c_char) };
        if control.is_null() {
            lwarn!("layer: the system refused a layer under the view's surface");
            return None;
        }
        let shared = Arc::new(Shared {
            control,
            slots: std::array::from_fn(|_| Slot { free: AtomicBool::new(true), fence: AtomicI32::new(-1) }),
            generation: AtomicU32::new(0),
            pending: AtomicU32::new(0),
            retired: AtomicBool::new(false),
            released: AtomicBool::new(false),
            let_go: Mutex::new(Vec::new()),
        });
        Some(OwnLayer { parent, shared, buffers: None, opaque: None, dest: (0, 0), presented: 0, lent: LentHolds::default(), lent_size: None, lent_run: 0 })
    }

    /// The bytes its own buffers hold.
    pub fn own_bytes(&self) -> u64 {
        self.buffers.as_ref().map_or(0, |b| (b.stride * b.frames.size().1 as usize * SLOTS) as u64)
    }

    /// The bytes it holds: its own buffers, and the lent ones the display may read.
    pub fn bytes(&self) -> u64 {
        self.own_bytes() + self.lent.bytes()
    }

    /// Makes `size` buffers when the frame's size changed. False when they could not be made.
    fn ensure_buffers(&mut self, n: &SurfaceNdk, size: (i32, i32)) -> bool {
        if self.buffers.as_ref().is_some_and(|b| b.frames.size() == size) {
            return true;
        }
        if let Some(old) = self.buffers.take() {
            old.release(n);
        }
        self.shared.generation.fetch_add(1, Ordering::AcqRel);
        for s in &self.shared.slots {
            close_fence(s.fence.swap(-1, Ordering::AcqRel));
            s.free.store(true, Ordering::Release);
        }
        let desc = AHardwareBufferDesc {
            width: size.0 as u32,
            height: size.1 as u32,
            layers: 1,
            format: ndk::FORMAT_R8G8B8A8_UNORM,
            usage: ndk::USAGE_CPU_WRITE_OFTEN | ndk::USAGE_CPU_READ_OFTEN | ndk::USAGE_GPU_SAMPLED_IMAGE | ndk::USAGE_COMPOSER_OVERLAY,
            ..Default::default()
        };
        let mut handles: [HardwareBuffer; SLOTS] = [std::ptr::null_mut(); SLOTS];
        for i in 0..SLOTS {
            // SAFETY: desc and the out pointer are valid for the call.
            let rc = unsafe { (n.buffer_allocate)(&desc, &mut handles[i]) };
            if rc != 0 || handles[i].is_null() {
                lwarn!("layer: no {}x{} buffer ({rc})", size.0, size.1);
                // SAFETY: the handles allocated so far.
                unsafe { handles[..i].iter().for_each(|&h| (n.buffer_release)(h)) };
                return false;
            }
        }
        let mut out = AHardwareBufferDesc::default();
        // SAFETY: a live buffer and a valid out pointer.
        unsafe { (n.buffer_describe)(handles[0], &mut out) };
        self.buffers = Some(Buffers { handles, kept: [std::ptr::null_mut(); SLOTS], keep: None, stride: out.stride as usize * 4, frames: FramePool::new(size) });
        true
    }

    /// Shows a `size` frame on the layer. `fill` gets the whole locked RGBA buffer and its stride
    /// in bytes, and must write at least the rectangles it is given, which the buffer lacks (it may
    /// write more). `damage` is what changed since the last frame, None for all of it.
    pub fn present(
        &mut self,
        size: (i32, i32),
        opaque: bool,
        damage: Option<Region>,
        fill: impl FnOnce(&mut [u8], usize, &Region),
    ) -> Result<PostTiming, LayerError> {
        let start = Instant::now();
        let n = ndk::surface_ndk().ok_or(LayerError::Alloc)?;
        let reread = must_read_dest(self.dest, self.buffers.as_ref().map(|b| b.frames.size()), size);
        if !self.ensure_buffers(n, size) {
            return Err(LayerError::Alloc);
        }
        self.lent_run = 0;
        let shared = self.shared.clone();
        let b = self.buffers.as_mut().expect("buffers were just made");
        let free = std::array::from_fn(|i| shared.slots[i].free.load(Ordering::Acquire));
        let slot = b.frames.pick(free).ok_or(LayerError::Busy)?;
        let fence = shared.slots[slot].fence.swap(-1, Ordering::AcqRel);
        let previous = b.frames.shown();
        let lock_span = TraceSection::begin(b"Wl.lock\0");
        let addr = b.pixels(n, slot, fence).map_err(LayerError::Lock)?;
        drop(lock_span);
        let copy = b.frames.write(slot, damage);
        let copy_start = Instant::now();
        {
            let _span = TraceSection::begin(b"Wl.copy\0");
            // SAFETY: the locked buffer spans stride * height bytes.
            let dst = unsafe { std::slice::from_raw_parts_mut(addr as *mut u8, b.stride * size.1 as usize) };
            fill(dst, b.stride, &copy);
        }
        let copy_us = copy_start.elapsed().as_micros() as u64;
        let acquire = {
            let _span = TraceSection::begin(b"Wl.flush\0");
            b.written(n, slot, &copy)
        };

        let _span = TraceSection::begin(b"Wl.post\0");
        // Each query is a round trip to the system: ask only when the answer can have changed.
        let dest = if reread {
            // SAFETY: the parent window is live.
            unsafe { ((n.window_width)(self.parent.ptr()).max(1), (n.window_height)(self.parent.ptr()).max(1)) }
        } else {
            self.dest
        };
        shared.slots[slot].free.store(false, Ordering::Release);
        let previous_lent = self.lent.show_other();
        let done = Box::new(Done { shared: shared.clone(), generation: shared.generation.load(Ordering::Acquire), previous, previous_lent });
        // SAFETY: a fresh transaction on this layer's live control and buffer; the completion
        // context is the leaked Box, reclaimed exactly once by `on_complete`.
        unsafe {
            let t = (n.transaction_create)();
            (n.set_buffer)(t, shared.control, b.handles[slot], acquire);
            let src = ARect::of((0, 0, size.0, size.1));
            let dst = ARect::of((0, 0, dest.0, dest.1));
            (n.set_geometry)(t, shared.control, &src, &dst, 0);
            if self.opaque != Some(opaque) {
                let t_mode = if opaque { ndk::TRANSPARENCY_OPAQUE } else { ndk::TRANSPARENCY_TRANSLUCENT };
                (n.set_buffer_transparency)(t, shared.control, t_mode);
                self.opaque = Some(opaque);
            }
            set_damage(n, t, shared.control, copy);
            if self.presented == 0 {
                (n.set_visibility)(t, shared.control, ndk::VISIBILITY_SHOW);
            }
            shared.pending.fetch_add(1, Ordering::SeqCst);
            (n.set_on_complete)(t, Box::into_raw(done) as *mut c_void, on_complete);
            (n.transaction_apply)(t);
            (n.transaction_delete)(t);
        }
        if dest != self.dest {
            linfo!("layer: frame {}x{} fills {}x{}", size.0, size.1, dest.0, dest.1);
            self.dest = dest;
        }
        self.presented += 1;
        Ok(PostTiming { copy_us, total_us: start.elapsed().as_micros() as u64 })
    }
}

impl OwnLayer {
    /// Shows a lent buffer as it is: no copy. `id` is its dma-buf inode and `bytes` what it
    /// weighs; the buffer stays the display's until `reap` hears it was let go. The layer's own
    /// buffers are not needed while the client's are shown: they are freed after `LENT_RUN_FREES_OWN` lent frames in a row.
    ///
    /// `crop` is the part of the buffer that is the window (x, y, width, height in buffer pixels:
    /// a client's shadow margins are outside it); the display scales it to the layer, as it does a
    /// whole buffer. `damage` is in the crop's own pixels.
    pub fn present_lent(&mut self, buffer: HardwareBuffer, id: u64, bytes: u64, crop: Rect, opaque: bool, damage: Option<Region>) -> Result<PostTiming, LayerError> {
        let size = (crop.2, crop.3);
        let start = Instant::now();
        let n = ndk::surface_ndk().ok_or(LayerError::Alloc)?;
        let shared = self.shared.clone();
        self.lent_run += 1;
        // The own buffer on screen is replaced by this frame: the display lets it go with this
        // transaction.
        let mut previous = None;
        if self.lent_run >= LENT_RUN_FREES_OWN {
            if let Some(old) = self.buffers.take() {
                old.release(n);
                // A completion of the old set frees nothing (generation).
                shared.generation.fetch_add(1, Ordering::AcqRel);
                for s in &shared.slots {
                    close_fence(s.fence.swap(-1, Ordering::AcqRel));
                    s.free.store(true, Ordering::Release);
                }
            }
        } else if let Some(b) = self.buffers.as_mut() {
            previous = b.frames.leave();
        }
        let previous_lent = self.lent.present(id, bytes);
        let _span = TraceSection::begin(b"Wl.postLent\0");
        // The parent's size is fixed for a layer's life (the launcher demotes before any move or
        // resize), and each query is a round trip: ask when the frame's size changes.
        let dest = if self.dest == (0, 0) || self.lent_size != Some(size) {
            // SAFETY: the parent window is live.
            unsafe { ((n.window_width)(self.parent.ptr()).max(1), (n.window_height)(self.parent.ptr()).max(1)) }
        } else {
            self.dest
        };
        self.lent_size = Some(size);
        let done = Box::new(Done { shared: shared.clone(), generation: shared.generation.load(Ordering::Acquire), previous, previous_lent });
        // SAFETY: a fresh transaction on this layer's live control and a live buffer; the
        // completion context is the leaked Box, reclaimed exactly once by `on_complete`. The
        // client's GPU work finished before the commit took effect (its acquire fence), so the
        // display waits on none.
        unsafe {
            let t = (n.transaction_create)();
            (n.set_buffer)(t, shared.control, buffer, -1);
            let src = ARect::of(crop);
            let dst = ARect::of((0, 0, dest.0, dest.1));
            (n.set_geometry)(t, shared.control, &src, &dst, 0);
            if self.opaque != Some(opaque) {
                let t_mode = if opaque { ndk::TRANSPARENCY_OPAQUE } else { ndk::TRANSPARENCY_TRANSLUCENT };
                (n.set_buffer_transparency)(t, shared.control, t_mode);
                self.opaque = Some(opaque);
            }
            set_damage(n, t, shared.control, damage.map_or(crop.into(), |d| d.map(|r| (r.0 + crop.0, r.1 + crop.1, r.2, r.3))));
            if self.presented == 0 {
                (n.set_visibility)(t, shared.control, ndk::VISIBILITY_SHOW);
            }
            shared.pending.fetch_add(1, Ordering::SeqCst);
            (n.set_on_complete)(t, Box::into_raw(done) as *mut c_void, on_complete);
            (n.transaction_apply)(t);
            (n.transaction_delete)(t);
        }
        if dest != self.dest {
            linfo!("layer: lent frame {}x{} fills {}x{}", size.0, size.1, dest.0, dest.1);
            self.dest = dest;
        }
        self.presented += 1;
        Ok(PostTiming { copy_us: 0, total_us: start.elapsed().as_micros() as u64 })
    }

    /// Whether the display may still read the lent buffer `id`.
    pub fn holds_lent(&self, id: u64) -> bool {
        self.lent.holds(id)
    }

    /// Takes back the lent buffers the display has finished with (their fences fired); true when
    /// any came back.
    pub fn reap(&mut self) -> bool {
        if let Ok(mut l) = self.shared.let_go.lock() {
            for (id, fence) in l.drain(..) {
                self.lent.let_go(id, fence);
            }
        }
        // A buffer let go without a fence is no longer read.
        self.lent.reap(|&fence| fence < 0 || fence_fired(fence), close_fence)
    }

    /// Whether `reap` has something to wait for.
    pub fn has_waiting(&self) -> bool {
        self.lent.has_waiting()
    }
}

fn fence_fired(fd: c_int) -> bool {
    let mut pfd = libc::pollfd { fd, events: libc::POLLIN, revents: 0 };
    // SAFETY: one valid pollfd; a zero timeout never blocks.
    unsafe { libc::poll(&mut pfd, 1, 0) > 0 }
}

impl Drop for OwnLayer {
    fn drop(&mut self) {
        self.shared.retired.store(true, Ordering::SeqCst);
        self.lent.clear(close_fence);
        if let (Some(n), Some(b)) = (ndk::surface_ndk(), self.buffers.take()) {
            b.release(n);
        }
        self.shared.release_if_done();
        linfo!("layer: released after {} frames", self.presented);
    }
}
