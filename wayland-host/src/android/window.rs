//! The few ANativeWindow calls the presenter needs (libandroid, API 26).

use std::os::raw::{c_int, c_void};
use std::time::Instant;

use super::log::lwarn;
use crate::pixels;

#[repr(C)]
pub struct ANativeWindow {
    _private: [u8; 0],
}

#[repr(C)]
struct ANativeWindowBuffer {
    width: i32,
    height: i32,
    /// In pixels.
    stride: i32,
    format: i32,
    bits: *mut c_void,
    reserved: [u32; 6],
}

#[repr(C)]
struct ARect {
    left: i32,
    top: i32,
    right: i32,
    bottom: i32,
}

pub const WINDOW_FORMAT_RGBA_8888: i32 = 1;

#[link(name = "android")]
extern "C" {
    fn ANativeWindow_fromSurface(env: *mut jni::sys::JNIEnv, surface: jni::sys::jobject) -> *mut ANativeWindow;
    fn ANativeWindow_release(window: *mut ANativeWindow);
    fn ANativeWindow_setBuffersGeometry(window: *mut ANativeWindow, width: i32, height: i32, format: i32) -> c_int;
    fn ANativeWindow_lock(window: *mut ANativeWindow, out: *mut ANativeWindowBuffer, dirty: *mut ARect) -> c_int;
    fn ANativeWindow_unlockAndPost(window: *mut ANativeWindow) -> c_int;
    // libandroid, API 23: the same app-level trace sections Java's android.os.Trace writes.
    fn ATrace_isEnabled() -> bool;
    fn ATrace_beginSection(name: *const std::os::raw::c_char);
    fn ATrace_endSection();
}

/// A named section in the system trace, ended on drop. Costs one flag test when no trace is
/// recording. `name` must end in a NUL byte.
pub struct TraceSection(bool);

impl TraceSection {
    pub fn begin(name: &'static [u8]) -> TraceSection {
        debug_assert!(name.last() == Some(&0));
        // SAFETY: ATrace_* only read their argument, which is NUL-terminated and 'static.
        unsafe {
            let on = ATrace_isEnabled();
            if on {
                ATrace_beginSection(name.as_ptr() as *const std::os::raw::c_char);
            }
            TraceSection(on)
        }
    }
}

impl Drop for TraceSection {
    fn drop(&mut self) {
        if self.0 {
            // SAFETY: paired with the begin that set the flag.
            unsafe { ATrace_endSection() }
        }
    }
}

type SetCounter = unsafe extern "C" fn(*const std::os::raw::c_char, i64);

/// `ATrace_setCounter` (libandroid, API 29), looked up once. Declaring it in the extern block
/// above would stop the library loading on API 26-28; here its absence only means no counters.
fn set_counter_fn() -> Option<SetCounter> {
    static FN: std::sync::OnceLock<Option<SetCounter>> = std::sync::OnceLock::new();
    *FN.get_or_init(|| {
        // SAFETY: dlsym with a NUL-terminated name; a non-null result has this C signature.
        unsafe {
            let sym = libc::dlsym(libc::RTLD_DEFAULT, b"ATrace_setCounter\0".as_ptr() as *const std::os::raw::c_char);
            if sym.is_null() {
                None
            } else {
                Some(std::mem::transmute::<*mut c_void, SetCounter>(sym))
            }
        }
    })
}

/// Writes the counter `prefix` (+ `id` when given) with `value` to the system trace. Nothing
/// when no trace records or the system is older than API 29; the name is built on the stack.
pub fn trace_counter(prefix: &str, id: Option<i64>, value: i64) {
    use std::io::Write;
    // SAFETY: a plain flag read.
    if !unsafe { ATrace_isEnabled() } {
        return;
    }
    let Some(set) = set_counter_fn() else { return };
    let mut name = [0u8; 64];
    let len = {
        let mut out = &mut name[..63];
        let ok = match id {
            Some(id) => write!(out, "{prefix}:{id}"),
            None => write!(out, "{prefix}"),
        };
        if ok.is_err() {
            return;
        }
        63 - out.len()
    };
    name[len] = 0;
    // SAFETY: `name` is NUL-terminated and lives across the call.
    unsafe { set(name.as_ptr() as *const std::os::raw::c_char, value) }
}

type SetFrameRate = unsafe extern "C" fn(*mut ANativeWindow, f32, i8) -> c_int;

/// `ANativeWindow_setFrameRate` (libnativewindow, reached through libandroid; API 30), looked up
/// once. Absent on API 26-29, where asking for a rate does nothing.
fn set_frame_rate_fn() -> Option<SetFrameRate> {
    static FN: std::sync::OnceLock<Option<SetFrameRate>> = std::sync::OnceLock::new();
    *FN.get_or_init(|| {
        // SAFETY: dlsym with a NUL-terminated name; a non-null result has this C signature.
        unsafe {
            let sym = libc::dlsym(libc::RTLD_DEFAULT, b"ANativeWindow_setFrameRate\0".as_ptr() as *const std::os::raw::c_char);
            if sym.is_null() {
                None
            } else {
                Some(std::mem::transmute::<*mut c_void, SetFrameRate>(sym))
            }
        }
    })
}

/// ANATIVEWINDOW_FRAME_RATE_COMPATIBILITY_DEFAULT.
const FRAME_RATE_COMPATIBILITY_DEFAULT: i8 = 0;

/// One reference on an ANativeWindow, released on drop. Used only on the compositor thread
/// after it is handed over.
pub struct NativeWindow {
    ptr: *mut ANativeWindow,
    geometry: (i32, i32),
    /// The last frame rate sent to the system, 0 before the first.
    frame_rate: f32,
    frame_rate_failed: bool,
}

// The window is created on the JNI thread and then only touched by the compositor thread.
unsafe impl Send for NativeWindow {}

/// Timings of one post, for the once-a-second log line.
pub struct PostTiming {
    /// Pixel conversion only.
    pub copy_us: u64,
    /// lock + conversion + unlockAndPost.
    pub total_us: u64,
}

impl NativeWindow {
    /// # Safety
    /// `env` and `surface` must be a live JNI env and an `android.view.Surface` reference.
    pub unsafe fn from_surface(env: *mut jni::sys::JNIEnv, surface: jni::sys::jobject) -> Option<NativeWindow> {
        let ptr = ANativeWindow_fromSurface(env, surface);
        if ptr.is_null() {
            None
        } else {
            Some(NativeWindow { ptr, geometry: (0, 0), frame_rate: 0.0, frame_rate_failed: false })
        }
    }

    /// Tells the system the rate this window posts at, so its consumer is not held lower. Skipped
    /// when within `FRAME_RATE_STEP_HZ` of the last rate sent, or when the system lacks the call.
    /// Returns true when a request was sent.
    pub fn set_frame_rate(&mut self, hz: f32) -> bool {
        if (hz - self.frame_rate).abs() <= crate::vsync::FRAME_RATE_STEP_HZ {
            return false;
        }
        let Some(set) = set_frame_rate_fn() else { return false };
        // SAFETY: `ptr` is a live window reference held by `self`.
        let rc = unsafe { set(self.ptr, hz, FRAME_RATE_COMPATIBILITY_DEFAULT) };
        if rc != 0 {
            if !self.frame_rate_failed {
                self.frame_rate_failed = true;
                lwarn!("setFrameRate({hz}) failed: {rc}");
            }
            return false;
        }
        self.frame_rate = hz;
        true
    }

    /// Copies a `width` x `height` client image (`stride` bytes per row) into the window and
    /// posts it. The window's buffers take the client's size; TextureView scales to the view.
    pub fn post(&mut self, src: &[u8], stride: usize, width: i32, height: i32, format: pixels::PixelFormat) -> Result<PostTiming, i32> {
        self.post_with(width, height, |dst, dst_stride, w, h| pixels::convert(src, stride, dst, dst_stride, w, h, format))
    }

    /// Posts a `width` x `height` frame that `fill` draws: it gets the locked RGBA_8888 buffer,
    /// its stride in bytes and the size it may draw (never more than asked).
    pub fn post_with(&mut self, width: i32, height: i32, fill: impl FnOnce(&mut [u8], usize, usize, usize)) -> Result<PostTiming, i32> {
        let start = Instant::now();
        unsafe {
            let lock_span = TraceSection::begin(b"Wl.lock\0");
            if self.geometry != (width, height) {
                let rc = ANativeWindow_setBuffersGeometry(self.ptr, width, height, WINDOW_FORMAT_RGBA_8888);
                if rc != 0 {
                    return Err(rc);
                }
                self.geometry = (width, height);
            }
            let mut buf = ANativeWindowBuffer {
                width: 0,
                height: 0,
                stride: 0,
                format: 0,
                bits: std::ptr::null_mut(),
                reserved: [0; 6],
            };
            let rc = ANativeWindow_lock(self.ptr, &mut buf, std::ptr::null_mut());
            if rc != 0 {
                return Err(rc);
            }
            drop(lock_span);
            let copy_start = Instant::now();
            let copy_span = TraceSection::begin(b"Wl.copy\0");
            if !buf.bits.is_null() && buf.format == WINDOW_FORMAT_RGBA_8888 {
                let w = width.min(buf.width).max(0) as usize;
                let h = height.min(buf.height).max(0) as usize;
                let dst_stride = buf.stride as usize * 4;
                let dst = std::slice::from_raw_parts_mut(buf.bits as *mut u8, dst_stride * buf.height as usize);
                fill(dst, dst_stride, w, h);
            }
            drop(copy_span);
            let copy_us = copy_start.elapsed().as_micros() as u64;
            let post_span = TraceSection::begin(b"Wl.post\0");
            let rc = ANativeWindow_unlockAndPost(self.ptr);
            drop(post_span);
            if rc != 0 {
                return Err(rc);
            }
            Ok(PostTiming { copy_us, total_us: start.elapsed().as_micros() as u64 })
        }
    }
}

impl Drop for NativeWindow {
    fn drop(&mut self) {
        unsafe { ANativeWindow_release(self.ptr) }
    }
}
