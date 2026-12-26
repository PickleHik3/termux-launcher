//! libtlwayland: a Wayland compositor that runs in the launcher's `:linuxwindows` process.
//!
//! Each toplevel is shown in its own Android view: the launcher hands this library one
//! `Surface` per toplevel over binder and the compositor copies the client's wl_shm buffer into
//! it, at most once per frame tick.

pub mod activation;
pub mod buffer_age;
pub mod clipboard;
pub mod compose;
pub mod cursor;
pub mod edge_rows;
pub mod flush;
pub mod frame_pool;
pub mod geometry;
pub mod handover;
pub mod held;
pub mod idle;
pub mod in_flight;
pub mod keymap;
pub mod layer;
pub mod lent;
pub mod opaque;
pub mod paced;
pub mod pixel_clients;
pub mod pixels;
pub mod png;
pub mod presentation;
pub mod protocol;
pub mod region;
pub mod small_picture;
pub mod teardown;
pub mod toplevel_icon;
pub mod touch_pointer;
pub mod tree_damage;
pub mod vsync;
pub mod text_field;
pub mod xkbroot;
pub mod xlock;
pub mod window_class;
pub mod xscale;

#[cfg(target_os = "android")]
mod android;
