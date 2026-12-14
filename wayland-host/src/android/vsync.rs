//! The display's vsync for the compositor thread, and the backstop timer that stands in for it.
//!
//! A small thread (`tl-vsync`) owns an ALooper and the process's AChoreographer for that thread.
//! Each time the compositor asks (`request`), the thread posts one frame callback; the callback
//! stores the frame's time and pings the compositor's loop. A request is one-shot and nothing is
//! posted unless asked, so at rest the thread sleeps in its looper and no vsync is delivered.
//! A process without a window gets vsync this way too (termux-x11's X server does the same).
//!
//! Symbols: ALooper_* are API 9 and linked; AChoreographer_getInstance and
//! AChoreographer_postFrameCallback (API 24) and AChoreographer_postFrameCallback64 (API 29) are
//! looked up with dlsym, so a system without them only loses vsync, never the library.
//! AChoreographer_registerRefreshRateCallback (API 30) tells the thread the display's period
//! whenever its rate switches; without it the host keeps the rate it announced at start.
//!
//! The backstop is a timerfd the compositor's loop watches: armed for each request's deadline,
//! re-armed without allocating, disarmed when nothing is asked.

use std::cell::Cell;
use std::os::fd::{AsRawFd, FromRawFd, OwnedFd};
use std::os::raw::{c_int, c_long, c_void};
use std::sync::atomic::{AtomicBool, AtomicI64, Ordering};
use std::sync::Arc;
use std::time::{Duration, Instant};

use smithay::reexports::calloop::ping::{make_ping, Ping, PingSource};

use super::log::{linfo, lwarn};

#[repr(C)]
struct ALooper {
    _private: [u8; 0],
}

#[repr(C)]
struct AChoreographer {
    _private: [u8; 0],
}

#[link(name = "android")]
extern "C" {
    fn ALooper_prepare(opts: c_int) -> *mut ALooper;
    fn ALooper_acquire(looper: *mut ALooper);
    fn ALooper_release(looper: *mut ALooper);
    fn ALooper_wake(looper: *mut ALooper);
    fn ALooper_pollOnce(timeout_millis: c_int, out_fd: *mut c_int, out_events: *mut c_int, out_data: *mut *mut c_void) -> c_int;
}

type FrameCallback = unsafe extern "C" fn(c_long, *mut c_void);
type FrameCallback64 = unsafe extern "C" fn(i64, *mut c_void);
type GetInstance = unsafe extern "C" fn() -> *mut AChoreographer;
type PostFrame = unsafe extern "C" fn(*mut AChoreographer, FrameCallback, *mut c_void);
type PostFrame64 = unsafe extern "C" fn(*mut AChoreographer, FrameCallback64, *mut c_void);
type RefreshCallback = unsafe extern "C" fn(i64, *mut c_void);
type RefreshRegistration = unsafe extern "C" fn(*mut AChoreographer, RefreshCallback, *mut c_void);

#[derive(Clone, Copy)]
enum Post {
    /// API 24; its `long` is 32 bits on 32-bit ABIs, so the time is widened from the clock.
    Long(PostFrame),
    /// API 29.
    Wide(PostFrame64),
}

fn lookup(name: &[u8]) -> *mut c_void {
    debug_assert!(name.last() == Some(&0));
    // SAFETY: dlsym with a NUL-terminated name.
    unsafe { libc::dlsym(libc::RTLD_DEFAULT, name.as_ptr() as *const std::os::raw::c_char) }
}

/// CLOCK_MONOTONIC in nanoseconds, the clock of Choreographer's frame times.
pub fn mono_now_ns() -> i64 {
    let mut ts = libc::timespec { tv_sec: 0, tv_nsec: 0 };
    // SAFETY: a valid out pointer to a timespec on this stack.
    unsafe { libc::clock_gettime(libc::CLOCK_MONOTONIC, &mut ts) };
    (ts.tv_sec as i64).saturating_mul(1_000_000_000).saturating_add(ts.tv_nsec as i64)
}

struct Shared {
    /// The compositor asked for a vsync the thread has not posted yet.
    want: AtomicBool,
    stop: AtomicBool,
    /// The last frame's time, CLOCK_MONOTONIC nanoseconds.
    frame_ns: AtomicI64,
    /// The display's vsync period as Android last reported it, nanoseconds; 0 until it has.
    refresh_ns: AtomicI64,
    ping: Ping,
}

/// The frame callback's data: lives on the vsync thread's stack for the thread's whole life, and
/// callbacks only run inside that thread's `ALooper_pollOnce`.
struct Ctx {
    shared: Arc<Shared>,
    /// A frame callback is posted and has not run: a new request rides on it.
    posted: Cell<bool>,
}

/// The vsync thread, the ping that wakes the compositor's loop, and the backstop timer.
pub struct Vsync {
    shared: Arc<Shared>,
    /// One reference held for `ALooper_wake`, released on drop.
    looper: *mut ALooper,
    timer: OwnedFd,
    /// The deadline the backstop timer is armed for.
    armed: Option<Instant>,
}

impl Vsync {
    /// Starts the vsync thread. Also returns the ping source and the backstop timer's fd for the
    /// compositor's loop. None when this process cannot have vsync (no choreographer, no looper,
    /// no timerfd); the host then paces from its timer as before.
    pub fn start(nice: c_int) -> Option<(Vsync, PingSource, OwnedFd)> {
        let get = lookup(b"AChoreographer_getInstance\0");
        if get.is_null() {
            lwarn!("vsync: no AChoreographer_getInstance");
            return None;
        }
        // SAFETY: a non-null result of these names has these C signatures.
        let get = unsafe { std::mem::transmute::<*mut c_void, GetInstance>(get) };
        let post64 = lookup(b"AChoreographer_postFrameCallback64\0");
        let post = if !post64.is_null() {
            Post::Wide(unsafe { std::mem::transmute::<*mut c_void, PostFrame64>(post64) })
        } else {
            let p = lookup(b"AChoreographer_postFrameCallback\0");
            if p.is_null() {
                lwarn!("vsync: no AChoreographer_postFrameCallback");
                return None;
            }
            Post::Long(unsafe { std::mem::transmute::<*mut c_void, PostFrame>(p) })
        };
        let timer = backstop_timer()?;
        let watched = match timer.try_clone() {
            Ok(fd) => fd,
            Err(e) => {
                lwarn!("vsync: backstop timer: {e}");
                return None;
            }
        };
        let (ping, ping_source) = match make_ping() {
            Ok(p) => p,
            Err(e) => {
                lwarn!("vsync: ping: {e}");
                return None;
            }
        };
        let shared = Arc::new(Shared { want: AtomicBool::new(false), stop: AtomicBool::new(false), frame_ns: AtomicI64::new(0), refresh_ns: AtomicI64::new(0), ping });
        let (tx, rx) = std::sync::mpsc::sync_channel::<usize>(1);
        let thread_shared = shared.clone();
        let spawned = std::thread::Builder::new().name("tl-vsync".into()).spawn(move || run(thread_shared, get, post, nice, tx));
        if let Err(e) = spawned {
            lwarn!("vsync: thread: {e}");
            return None;
        }
        // The thread answers at once: a looper and a choreographer, or 0.
        let looper = rx.recv().unwrap_or(0) as *mut ALooper;
        if looper.is_null() {
            lwarn!("vsync: no choreographer on the vsync thread");
            return None;
        }
        linfo!("vsync: frames follow the display ({})", if matches!(post, Post::Wide(_)) { "postFrameCallback64" } else { "postFrameCallback" });
        Some((Vsync { shared, looper, timer, armed: None }, ping_source, watched))
    }

    /// Asks for one frame callback at the next vsync. Cheap: a flag, and a looper wake when the
    /// flag was clear.
    pub fn request(&self) {
        if !self.shared.want.swap(true, Ordering::AcqRel) {
            // SAFETY: the looper is kept alive by the reference this struct holds.
            unsafe { ALooper_wake(self.looper) }
        }
    }

    /// The last frame's time, CLOCK_MONOTONIC nanoseconds.
    pub fn frame_ns(&self) -> i64 {
        self.shared.frame_ns.load(Ordering::Acquire)
    }

    /// The display's vsync period as Android last reported it on a rate switch; None until it
    /// has, and on a system that does not say.
    pub fn refresh_period(&self) -> Option<Duration> {
        let ns = self.shared.refresh_ns.load(Ordering::Acquire);
        (ns > 0).then(|| Duration::from_nanos(ns as u64))
    }

    /// Arms the backstop timer for `deadline`, or disarms it for None. Only a change reaches the
    /// kernel.
    pub fn arm(&mut self, deadline: Option<Instant>, now: Instant) {
        if self.armed == deadline {
            return;
        }
        self.armed = deadline;
        // A zero it_value disarms, so a due deadline fires in 1 µs instead.
        let left = deadline.map_or(Duration::ZERO, |d| d.saturating_duration_since(now).max(Duration::from_micros(1)));
        let spec = libc::itimerspec {
            it_interval: libc::timespec { tv_sec: 0, tv_nsec: 0 },
            it_value: libc::timespec { tv_sec: left.as_secs() as libc::time_t, tv_nsec: left.subsec_nanos() as libc::c_long },
        };
        // SAFETY: a timerfd this struct owns and a valid itimerspec on this stack.
        let rc = unsafe { libc::timerfd_settime(self.timer.as_raw_fd(), 0, &spec, std::ptr::null_mut()) };
        if rc != 0 {
            self.armed = None;
        }
    }
}

impl Drop for Vsync {
    fn drop(&mut self) {
        self.shared.stop.store(true, Ordering::Release);
        // SAFETY: the reference taken for this struct is still held; the thread keeps its own
        // until it exits, which it does on this wake.
        unsafe {
            ALooper_wake(self.looper);
            ALooper_release(self.looper);
        }
    }
}

/// Empties the backstop timer's expiry count so its level-triggered source goes quiet.
pub fn drain_timer(fd: &OwnedFd) {
    let mut n = 0u64;
    // SAFETY: reading 8 bytes into a u64 on this stack from a non-blocking timerfd.
    unsafe { libc::read(fd.as_raw_fd(), &mut n as *mut u64 as *mut c_void, 8) };
}

fn backstop_timer() -> Option<OwnedFd> {
    // SAFETY: plain syscall; the result is checked.
    let fd = unsafe { libc::timerfd_create(libc::CLOCK_MONOTONIC, libc::TFD_NONBLOCK | libc::TFD_CLOEXEC) };
    if fd < 0 {
        lwarn!("vsync: timerfd_create failed");
        return None;
    }
    // SAFETY: a fresh fd nothing else owns.
    Some(unsafe { OwnedFd::from_raw_fd(fd) })
}

fn run(shared: Arc<Shared>, get: GetInstance, post: Post, nice: c_int, ready: std::sync::mpsc::SyncSender<usize>) {
    // SAFETY: plain syscalls and NDK calls on this thread; every result is checked.
    unsafe {
        // The compositor's priority: a late vsync is a late frame.
        libc::setpriority(libc::PRIO_PROCESS, libc::gettid() as libc::id_t, nice);
        let looper = ALooper_prepare(0);
        if looper.is_null() {
            let _ = ready.send(0);
            return;
        }
        let choreographer = get();
        if choreographer.is_null() {
            let _ = ready.send(0);
            return;
        }
        // The reference `Vsync` holds for waking this thread.
        ALooper_acquire(looper);
        if ready.send(looper as usize).is_err() {
            ALooper_release(looper);
            return;
        }
        let ctx = Ctx { shared, posted: Cell::new(false) };
        let data = &ctx as *const Ctx as *mut c_void;
        // A rate switch only stores the new period: the next vsync's tick reads it.
        let register = lookup(b"AChoreographer_registerRefreshRateCallback\0");
        let unregister = lookup(b"AChoreographer_unregisterRefreshRateCallback\0");
        let refresh = !register.is_null() && !unregister.is_null();
        if refresh {
            std::mem::transmute::<*mut c_void, RefreshRegistration>(register)(choreographer, on_refresh, data);
        }
        loop {
            // Sleeps until a request's wake or a vsync; frame callbacks run inside.
            ALooper_pollOnce(-1, std::ptr::null_mut(), std::ptr::null_mut(), std::ptr::null_mut());
            if ctx.shared.stop.load(Ordering::Acquire) {
                break;
            }
            if ctx.shared.want.swap(false, Ordering::AcqRel) && !ctx.posted.get() {
                ctx.posted.set(true);
                match post {
                    Post::Wide(p) => p(choreographer, on_frame64, data),
                    Post::Long(p) => p(choreographer, on_frame_long, data),
                }
            }
        }
        if refresh {
            std::mem::transmute::<*mut c_void, RefreshRegistration>(unregister)(choreographer, on_refresh, data);
        }
        // A callback still posted never runs: nothing polls this looper again.
    }
}

unsafe extern "C" fn on_frame64(frame_ns: i64, data: *mut c_void) {
    on_frame(frame_ns, data);
}

unsafe extern "C" fn on_frame_long(frame_ns: c_long, data: *mut c_void) {
    let t = if std::mem::size_of::<c_long>() >= 8 { frame_ns as i64 } else { crate::vsync::widen_frame_time(frame_ns as i64, mono_now_ns()) };
    on_frame(t, data);
}

/// # Safety
/// `data` is the vsync thread's `Ctx`, and this runs on that thread.
unsafe extern "C" fn on_refresh(period_ns: i64, data: *mut c_void) {
    if data.is_null() || period_ns <= 0 {
        return;
    }
    let ctx = &*(data as *const Ctx);
    ctx.shared.refresh_ns.store(period_ns, Ordering::Release);
}

/// # Safety
/// `data` is the vsync thread's `Ctx`, and this runs on that thread.
unsafe fn on_frame(frame_ns: i64, data: *mut c_void) {
    if data.is_null() {
        return;
    }
    let ctx = &*(data as *const Ctx);
    ctx.posted.set(false);
    ctx.shared.frame_ns.store(frame_ns, Ordering::Release);
    ctx.shared.ping.ping();
}
