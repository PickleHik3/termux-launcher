//! `zwp_linux_explicit_synchronization_v1`: a client's "GPU finished" fence for each commit.
//!
//! On Adreno phones a frame drawn by Turnip arrives as a dmabuf that carries no fence (KGSL keeps
//! none in the buffer, and kernels before 6.1 have no dma-buf sync_file ioctls), so without this
//! the host cannot tell a finished frame from one still being drawn. tlstore's Mesa sends the
//! sync_file of each present here; the commit waits in the window's `InFlight` queue until it has
//! signalled, then takes effect with its own size and geometry and needs no settle reads.
//!
//! The acquire fence and the release object are double-buffered with the surface's other state
//! (`AcquireFence`, read in the commit handler). Departures from the protocol, all lenient: a
//! fence on a commit with no buffer, or with an shm buffer, is dropped rather than raising
//! `no_buffer` or `unsupported_buffer`, and the commit is shown as an unfenced one; a release
//! object always gets `immediate_release`, when the host lets the buffer go (the copy is on the
//! CPU and done by then).

use std::os::fd::{AsRawFd, OwnedFd};
use std::sync::atomic::{AtomicBool, Ordering};

use smithay::reexports::wayland_protocols::wp::linux_explicit_synchronization::zv1::server::zwp_linux_buffer_release_v1::{
    self, ZwpLinuxBufferReleaseV1,
};
use smithay::reexports::wayland_protocols::wp::linux_explicit_synchronization::zv1::server::zwp_linux_explicit_synchronization_v1::{
    self, ZwpLinuxExplicitSynchronizationV1,
};
use smithay::reexports::wayland_protocols::wp::linux_explicit_synchronization::zv1::server::zwp_linux_surface_synchronization_v1::{
    self, ZwpLinuxSurfaceSynchronizationV1,
};
use smithay::reexports::wayland_server::backend::ClientId;
use smithay::reexports::wayland_server::protocol::wl_buffer::WlBuffer;
use smithay::reexports::wayland_server::protocol::wl_surface::WlSurface;
use smithay::reexports::wayland_server::{Client, DataInit, Dispatch, DisplayHandle, GlobalDispatch, New, Resource};
use smithay::wayland::compositor::{with_states, Cacheable};

use super::host::State;

/// Version 2 only adds opaque EGL buffers, which this host does not take.
const VERSION: u32 = 1;

pub fn create_global(dh: &DisplayHandle) {
    dh.create_global::<State, ZwpLinuxExplicitSynchronizationV1, ()>(VERSION, ());
}

/// A surface's acquire fence and release object, double-buffered with its buffer.
#[derive(Default)]
pub struct AcquireFence {
    pub fence: Option<OwnedFd>,
    pub release: Option<ZwpLinuxBufferReleaseV1>,
}

impl Cacheable for AcquireFence {
    fn commit(&mut self, _dh: &DisplayHandle) -> Self {
        AcquireFence { fence: self.fence.take(), release: self.release.take() }
    }

    fn merge_into(self, into: &mut Self, _dh: &DisplayHandle) {
        if self.fence.is_some() {
            into.fence = self.fence;
        }
        if let Some(release) = self.release {
            // The commit it answered was replaced before it was applied: nothing was read.
            if let Some(old) = into.release.replace(release) {
                old.immediate_release();
            }
        }
    }
}

/// The surface already has a synchronization object (only one at a time).
struct HasSync(AtomicBool);

/// True when `fd` is a sync_file (the kernel answers SYNC_IOC_FILE_INFO for it).
fn is_sync_file(fd: &OwnedFd) -> bool {
    // struct sync_file_info: name[32], status, flags, num_fences, pad, sync_fence_info.
    #[repr(C)]
    struct SyncFileInfo {
        name: [u8; 32],
        status: i32,
        flags: u32,
        num_fences: u32,
        pad: u32,
        sync_fence_info: u64,
    }
    // _IOWR('>', 4, struct sync_file_info)
    const SYNC_IOC_FILE_INFO: u32 = 0xC000_0000 | ((std::mem::size_of::<SyncFileInfo>() as u32) << 16) | (0x3E << 8) | 4;
    let mut info = SyncFileInfo { name: [0; 32], status: 0, flags: 0, num_fences: 0, pad: 0, sync_fence_info: 0 };
    // SAFETY: the fd is open for the call; `info` is a valid sync_file_info the kernel fills, and
    // with num_fences 0 it writes no fence array.
    unsafe { libc::ioctl(fd.as_raw_fd(), SYNC_IOC_FILE_INFO as _, &mut info as *mut SyncFileInfo) == 0 }
}

/// The fence has signalled (a sync_file polls readable once every fence in it has).
pub fn signalled(fd: &OwnedFd) -> bool {
    let mut pfd = libc::pollfd { fd: fd.as_raw_fd(), events: libc::POLLIN, revents: 0 };
    // SAFETY: one valid pollfd, no wait.
    unsafe { libc::poll(&mut pfd, 1, 0) > 0 }
}

/// Release objects waiting for their buffer to be let go.
#[derive(Default)]
pub struct Releases {
    waiting: Vec<(WlBuffer, ZwpLinuxBufferReleaseV1)>,
}

impl Releases {
    /// The commit that attached `buffer` asked to hear when the host is done with it.
    pub fn wait(&mut self, buffer: WlBuffer, release: ZwpLinuxBufferReleaseV1) {
        self.waiting.push((buffer, release));
    }

    /// The host let `buffer` go (released or destroyed): every release object for it fires.
    pub fn let_go(&mut self, buffer: &WlBuffer) {
        if self.waiting.is_empty() {
            return;
        }
        self.waiting.retain(|(b, r)| {
            if b == buffer || !b.is_alive() || !r.is_alive() {
                if r.is_alive() {
                    r.immediate_release();
                }
                false
            } else {
                true
            }
        });
    }
}

impl GlobalDispatch<ZwpLinuxExplicitSynchronizationV1, ()> for State {
    fn bind(
        _state: &mut State,
        _dh: &DisplayHandle,
        _client: &Client,
        resource: New<ZwpLinuxExplicitSynchronizationV1>,
        _data: &(),
        data_init: &mut DataInit<'_, State>,
    ) {
        data_init.init(resource, ());
    }
}

impl Dispatch<ZwpLinuxExplicitSynchronizationV1, ()> for State {
    fn request(
        _state: &mut State,
        _client: &Client,
        resource: &ZwpLinuxExplicitSynchronizationV1,
        request: zwp_linux_explicit_synchronization_v1::Request,
        _data: &(),
        _dh: &DisplayHandle,
        data_init: &mut DataInit<'_, State>,
    ) {
        if let zwp_linux_explicit_synchronization_v1::Request::GetSynchronization { id, surface } = request {
            let taken = with_states(&surface, |states| {
                states.data_map.insert_if_missing_threadsafe(|| HasSync(AtomicBool::new(false)));
                states.data_map.get::<HasSync>().is_some_and(|h| h.0.swap(true, Ordering::SeqCst))
            });
            data_init.init(id, surface);
            if taken {
                resource.post_error(
                    zwp_linux_explicit_synchronization_v1::Error::SynchronizationExists,
                    "the surface already has a synchronization object",
                );
            }
        }
    }
}

/// The surface no longer has a synchronization object; fences set since its last commit are
/// discarded.
fn drop_sync(surface: &WlSurface) {
    if !surface.is_alive() {
        return;
    }
    with_states(surface, |states| {
        if let Some(h) = states.data_map.get::<HasSync>() {
            h.0.store(false, Ordering::SeqCst);
        }
        states.cached_state.get::<AcquireFence>().pending().fence = None;
    });
}

impl Dispatch<ZwpLinuxSurfaceSynchronizationV1, WlSurface> for State {
    fn request(
        _state: &mut State,
        _client: &Client,
        resource: &ZwpLinuxSurfaceSynchronizationV1,
        request: zwp_linux_surface_synchronization_v1::Request,
        surface: &WlSurface,
        _dh: &DisplayHandle,
        data_init: &mut DataInit<'_, State>,
    ) {
        use zwp_linux_surface_synchronization_v1::Error;
        match request {
            zwp_linux_surface_synchronization_v1::Request::SetAcquireFence { fd } => {
                if !surface.is_alive() {
                    resource.post_error(Error::NoSurface, "the surface was destroyed");
                    return;
                }
                if !is_sync_file(&fd) {
                    resource.post_error(Error::InvalidFence, "the fd is not a sync_file");
                    return;
                }
                let duplicate = with_states(surface, |states| {
                    let mut cache = states.cached_state.get::<AcquireFence>();
                    let pending = cache.pending();
                    if pending.fence.is_some() {
                        return true;
                    }
                    pending.fence = Some(fd);
                    false
                });
                if duplicate {
                    resource.post_error(Error::DuplicateFence, "a fence was already set for this commit");
                }
            }
            zwp_linux_surface_synchronization_v1::Request::GetRelease { release } => {
                let release = data_init.init(release, ());
                if !surface.is_alive() {
                    resource.post_error(Error::NoSurface, "the surface was destroyed");
                    return;
                }
                let duplicate = with_states(surface, |states| {
                    let mut cache = states.cached_state.get::<AcquireFence>();
                    let pending = cache.pending();
                    if pending.release.is_some() {
                        return true;
                    }
                    pending.release = Some(release);
                    false
                });
                if duplicate {
                    resource.post_error(Error::DuplicateRelease, "a release was already asked for this commit");
                }
            }
            zwp_linux_surface_synchronization_v1::Request::Destroy => drop_sync(surface),
            _ => {}
        }
    }

    fn destroyed(_state: &mut State, _client: ClientId, _resource: &ZwpLinuxSurfaceSynchronizationV1, surface: &WlSurface) {
        drop_sync(surface);
    }
}

impl Dispatch<ZwpLinuxBufferReleaseV1, ()> for State {
    fn request(
        _state: &mut State,
        _client: &Client,
        _resource: &ZwpLinuxBufferReleaseV1,
        _request: zwp_linux_buffer_release_v1::Request,
        _data: &(),
        _dh: &DisplayHandle,
        _data_init: &mut DataInit<'_, State>,
    ) {
        // Events only.
    }
}
