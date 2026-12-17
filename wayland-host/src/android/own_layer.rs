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
//! Completions arrive on a binder thread and may outlive the layer: the SurfaceControl is released
//! by whichever comes last, the layer's drop or the final completion.

use std::os::raw::{c_int, c_void};
use std::sync::atomic::{AtomicBool, AtomicI32, AtomicU32, Ordering};
use std::sync::Arc;
use std::time::Instant;

use crate::frame_pool::{FramePool, SLOTS};
use crate::geometry::Rect;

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
        _ => close_fence(fence),
    }
    shared.pending.fetch_sub(1, Ordering::SeqCst);
    shared.release_if_done();
}

/// The buffers of one size.
struct Buffers {
    handles: [HardwareBuffer; SLOTS],
    /// In bytes.
    stride: usize,
    frames: FramePool,
}

/// Whether the parent window's size must be asked again for the frame about to be shown: never
/// asked yet (`dest` is 0x0), or the frame's size changed. The launcher demotes a window before it
/// moves or resizes and every promotion makes a new SurfaceView and layer, so the parent's size is
/// fixed for a layer's life; a new frame size is the cheap sign that the window changed anyway.
fn must_read_dest(dest: (i32, i32), buffers: Option<(i32, i32)>, size: (i32, i32)) -> bool {
    dest == (0, 0) || buffers != Some(size)
}

pub struct OwnLayer {
    /// The launcher's SurfaceView Surface: the layer's parent, and the size it fills.
    parent: NativeWindow,
    shared: Arc<Shared>,
    buffers: Option<Buffers>,
    opaque: Option<bool>,
    dest: (i32, i32),
    presented: u64,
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
        });
        Some(OwnLayer { parent, shared, buffers: None, opaque: None, dest: (0, 0), presented: 0 })
    }

    /// The bytes its buffers hold.
    pub fn bytes(&self) -> u64 {
        self.buffers.as_ref().map_or(0, |b| (b.stride * b.frames.size().1 as usize * SLOTS) as u64)
    }

    /// Makes `size` buffers when the frame's size changed. False when they could not be made.
    fn ensure_buffers(&mut self, n: &SurfaceNdk, size: (i32, i32)) -> bool {
        if self.buffers.as_ref().is_some_and(|b| b.frames.size() == size) {
            return true;
        }
        if let Some(old) = self.buffers.take() {
            // SurfaceFlinger keeps its own reference to a buffer it still shows.
            // SAFETY: handles this layer allocated.
            unsafe { old.handles.iter().for_each(|&h| (n.buffer_release)(h)) };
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
        self.buffers = Some(Buffers { handles, stride: out.stride as usize * 4, frames: FramePool::new(size) });
        true
    }

    /// Shows a `size` frame on the layer. `fill` gets the whole locked RGBA buffer and its stride
    /// in bytes, and must write at least the rectangle it is given (it may write more). `damage`
    /// is what changed since the last frame, None for all of it.
    pub fn present(
        &mut self,
        size: (i32, i32),
        opaque: bool,
        damage: Option<Rect>,
        fill: impl FnOnce(&mut [u8], usize, Rect),
    ) -> Result<PostTiming, LayerError> {
        let start = Instant::now();
        let n = ndk::surface_ndk().ok_or(LayerError::Alloc)?;
        let reread = must_read_dest(self.dest, self.buffers.as_ref().map(|b| b.frames.size()), size);
        if !self.ensure_buffers(n, size) {
            return Err(LayerError::Alloc);
        }
        let shared = self.shared.clone();
        let b = self.buffers.as_mut().expect("buffers were just made");
        let free = std::array::from_fn(|i| shared.slots[i].free.load(Ordering::Acquire));
        let slot = b.frames.pick(free).ok_or(LayerError::Busy)?;
        let fence = shared.slots[slot].fence.swap(-1, Ordering::AcqRel);
        let previous = b.frames.shown();
        let lock_span = TraceSection::begin(b"Wl.lock\0");
        let mut addr: *mut c_void = std::ptr::null_mut();
        // SAFETY: a live buffer; the lock waits on the fence and takes it.
        let rc = unsafe { (n.buffer_lock)(b.handles[slot], ndk::USAGE_CPU_WRITE_OFTEN, fence, std::ptr::null(), &mut addr) };
        drop(lock_span);
        if rc != 0 || addr.is_null() {
            return Err(LayerError::Lock(rc));
        }
        let copy = b.frames.write(slot, damage);
        let copy_start = Instant::now();
        {
            let _span = TraceSection::begin(b"Wl.copy\0");
            // SAFETY: the locked buffer spans stride * height bytes.
            let dst = unsafe { std::slice::from_raw_parts_mut(addr as *mut u8, b.stride * size.1 as usize) };
            fill(dst, b.stride, copy);
        }
        let copy_us = copy_start.elapsed().as_micros() as u64;
        let mut acquire: c_int = -1;
        // SAFETY: the buffer this call locked.
        unsafe { (n.buffer_unlock)(b.handles[slot], &mut acquire) };

        let _span = TraceSection::begin(b"Wl.post\0");
        // Each query is a round trip to the system: ask only when the answer can have changed.
        let dest = if reread {
            // SAFETY: the parent window is live.
            unsafe { ((n.window_width)(self.parent.ptr()).max(1), (n.window_height)(self.parent.ptr()).max(1)) }
        } else {
            self.dest
        };
        shared.slots[slot].free.store(false, Ordering::Release);
        let done = Box::new(Done { shared: shared.clone(), generation: shared.generation.load(Ordering::Acquire), previous });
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
            let damaged = ARect::of(copy);
            (n.set_damage_region)(t, shared.control, &damaged, 1);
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

impl Drop for OwnLayer {
    fn drop(&mut self) {
        self.shared.retired.store(true, Ordering::SeqCst);
        if let (Some(n), Some(b)) = (ndk::surface_ndk(), self.buffers.take()) {
            // SAFETY: handles this layer allocated; the display keeps its own references.
            unsafe { b.handles.iter().for_each(|&h| (n.buffer_release)(h)) };
        }
        self.shared.release_if_done();
        linfo!("layer: released after {} frames", self.presented);
    }
}
