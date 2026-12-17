//! The NDK's SurfaceControl and AHardwareBuffer calls a window's own layer uses, looked up once.
//!
//! The library is built for API 26, where `ASurfaceControl` and `ASurfaceTransaction` do not exist
//! (they are API 29); linking them would stop the library loading on older systems. Looked up at
//! run time, their absence only means windows stay on their views.

use std::os::raw::{c_char, c_int, c_void};
use std::sync::OnceLock;

use super::log::linfo;
use super::window::ANativeWindow;

#[repr(C)]
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct ARect {
    pub left: i32,
    pub top: i32,
    pub right: i32,
    pub bottom: i32,
}

impl ARect {
    /// From x, y, width, height.
    pub fn of(r: crate::geometry::Rect) -> ARect {
        ARect { left: r.0, top: r.1, right: r.0 + r.2, bottom: r.1 + r.3 }
    }
}

#[repr(C)]
#[derive(Default)]
pub struct AHardwareBufferDesc {
    pub width: u32,
    pub height: u32,
    pub layers: u32,
    pub format: u32,
    pub usage: u64,
    /// In pixels.
    pub stride: u32,
    pub rfu0: u32,
    pub rfu1: u64,
}

pub type SurfaceControl = *mut c_void;
pub type Transaction = *mut c_void;
pub type HardwareBuffer = *mut c_void;
pub type TransactionStats = *mut c_void;
pub type OnComplete = unsafe extern "C" fn(*mut c_void, TransactionStats);

pub const FORMAT_R8G8B8A8_UNORM: u32 = 1;
pub const USAGE_CPU_READ_RARELY: u64 = 0x2;
pub const USAGE_GPU_COLOR_OUTPUT: u64 = 0x200;
pub const USAGE_CPU_READ_OFTEN: u64 = 0x3;
pub const USAGE_CPU_WRITE_OFTEN: u64 = 0x30;
pub const USAGE_GPU_SAMPLED_IMAGE: u64 = 0x100;
pub const USAGE_COMPOSER_OVERLAY: u64 = 0x800;
pub const VISIBILITY_SHOW: i8 = 1;
pub const TRANSPARENCY_TRANSLUCENT: i8 = 1;
pub const TRANSPARENCY_OPAQUE: i8 = 2;

pub struct SurfaceNdk {
    pub create_from_window: unsafe extern "C" fn(*mut ANativeWindow, *const c_char) -> SurfaceControl,
    pub control_release: unsafe extern "C" fn(SurfaceControl),
    pub transaction_create: unsafe extern "C" fn() -> Transaction,
    pub transaction_delete: unsafe extern "C" fn(Transaction),
    pub transaction_apply: unsafe extern "C" fn(Transaction),
    pub set_buffer: unsafe extern "C" fn(Transaction, SurfaceControl, HardwareBuffer, c_int),
    pub set_visibility: unsafe extern "C" fn(Transaction, SurfaceControl, i8),
    /// The NDK header declares the rectangles as C++ references: pointers in the ABI.
    pub set_geometry: unsafe extern "C" fn(Transaction, SurfaceControl, *const ARect, *const ARect, i32),
    pub set_buffer_transparency: unsafe extern "C" fn(Transaction, SurfaceControl, i8),
    pub set_damage_region: unsafe extern "C" fn(Transaction, SurfaceControl, *const ARect, u32),
    pub set_on_complete: unsafe extern "C" fn(Transaction, *mut c_void, OnComplete),
    pub previous_release_fence: unsafe extern "C" fn(TransactionStats, SurfaceControl) -> c_int,
    pub buffer_allocate: unsafe extern "C" fn(*const AHardwareBufferDesc, *mut HardwareBuffer) -> c_int,
    pub buffer_acquire: unsafe extern "C" fn(HardwareBuffer),
    pub buffer_release: unsafe extern "C" fn(HardwareBuffer),
    pub buffer_describe: unsafe extern "C" fn(HardwareBuffer, *mut AHardwareBufferDesc),
    pub buffer_lock: unsafe extern "C" fn(HardwareBuffer, u64, c_int, *const ARect, *mut *mut c_void) -> c_int,
    pub buffer_unlock: unsafe extern "C" fn(HardwareBuffer, *mut c_int) -> c_int,
    pub window_width: unsafe extern "C" fn(*mut ANativeWindow) -> i32,
    pub window_height: unsafe extern "C" fn(*mut ANativeWindow) -> i32,
    /// API 26; optional, for lending buffers (`host_buffers`).
    pub send_handle: Option<unsafe extern "C" fn(HardwareBuffer, c_int) -> c_int>,
    /// API 29; optional, for lending buffers.
    pub buffer_is_supported: Option<unsafe extern "C" fn(*const AHardwareBufferDesc) -> c_int>,
}

/// # Safety
/// `name` is NUL-terminated and `T` is the C signature the symbol has.
unsafe fn sym<T>(name: &[u8]) -> Option<T> {
    let p = libc::dlsym(libc::RTLD_DEFAULT, name.as_ptr() as *const c_char);
    if p.is_null() {
        linfo!("layer: {} is not on this system", String::from_utf8_lossy(&name[..name.len() - 1]));
        return None;
    }
    Some(std::mem::transmute_copy::<*mut c_void, T>(&p))
}

/// The table, None on a system without SurfaceControl (API 28 and older).
pub fn surface_ndk() -> Option<&'static SurfaceNdk> {
    static NDK: OnceLock<Option<SurfaceNdk>> = OnceLock::new();
    NDK.get_or_init(|| {
        // SAFETY: each name is NUL-terminated and paired with its NDK signature.
        unsafe {
            Some(SurfaceNdk {
                create_from_window: sym(b"ASurfaceControl_createFromWindow\0")?,
                control_release: sym(b"ASurfaceControl_release\0")?,
                transaction_create: sym(b"ASurfaceTransaction_create\0")?,
                transaction_delete: sym(b"ASurfaceTransaction_delete\0")?,
                transaction_apply: sym(b"ASurfaceTransaction_apply\0")?,
                set_buffer: sym(b"ASurfaceTransaction_setBuffer\0")?,
                set_visibility: sym(b"ASurfaceTransaction_setVisibility\0")?,
                set_geometry: sym(b"ASurfaceTransaction_setGeometry\0")?,
                set_buffer_transparency: sym(b"ASurfaceTransaction_setBufferTransparency\0")?,
                set_damage_region: sym(b"ASurfaceTransaction_setDamageRegion\0")?,
                set_on_complete: sym(b"ASurfaceTransaction_setOnComplete\0")?,
                previous_release_fence: sym(b"ASurfaceTransactionStats_getPreviousReleaseFenceFd\0")?,
                buffer_allocate: sym(b"AHardwareBuffer_allocate\0")?,
                buffer_acquire: sym(b"AHardwareBuffer_acquire\0")?,
                buffer_release: sym(b"AHardwareBuffer_release\0")?,
                buffer_describe: sym(b"AHardwareBuffer_describe\0")?,
                buffer_lock: sym(b"AHardwareBuffer_lock\0")?,
                buffer_unlock: sym(b"AHardwareBuffer_unlock\0")?,
                window_width: sym(b"ANativeWindow_getWidth\0")?,
                window_height: sym(b"ANativeWindow_getHeight\0")?,
                send_handle: sym(b"AHardwareBuffer_sendHandleToUnixSocket\0"),
                buffer_is_supported: sym(b"AHardwareBuffer_isSupported\0"),
            })
        }
    })
    .as_ref()
}
