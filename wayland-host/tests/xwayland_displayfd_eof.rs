//! A failed Xwayland start must end the source, not spin the event loop.
//!
//! On a phone whose Xwayland cannot link, the child exits before it writes its display number to
//! the displayfd pipe. The pipe then reads EOF for ever; the patched smithay
//! (patches/smithay-0.7.0-xwayland-displayfd-eof.patch) reports that as `XWaylandEvent::Error`
//! and disables the source. Unpatched, `take_socket` answered "not yet", the level-triggered EOF
//! woke the loop again at once, and the compositor thread burned a core.
#![cfg(all(unix, not(target_os = "android")))]

use std::cell::Cell;
use std::os::unix::fs::PermissionsExt;
use std::process::Stdio;
use std::rc::Rc;
use std::time::{Duration, Instant};

use smithay::reexports::calloop::EventLoop;
use smithay::reexports::wayland_server::Display;
use smithay::xwayland::{XWayland, XWaylandEvent};

#[test]
fn xwayland_exiting_before_its_display_number_is_one_error_and_a_quiet_loop() {
    let dir = std::env::temp_dir().join(format!("tl-xwayland-eof-{}", std::process::id()));
    let bin = dir.join("bin");
    std::fs::create_dir_all(&bin).unwrap();
    // Xwayland that fails to start: exits at once, closing its end of the displayfd pipe.
    let fake = bin.join("Xwayland");
    std::fs::write(&fake, "#!/bin/sh\nexit 1\n").unwrap();
    std::fs::set_permissions(&fake, std::fs::Permissions::from_mode(0o755)).unwrap();
    std::fs::create_dir_all(dir.join(".X11-unix")).unwrap();
    // Set before any thread of this test binary reads them; this is its only test.
    std::env::set_var("SMITHAY_X11_TMPDIR", &dir);
    std::env::set_var("PATH", &bin);

    let display: Display<()> = Display::new().unwrap();
    let (xwayland, _client) =
        XWayland::spawn(&display.handle(), Some(97), std::iter::empty::<(&str, &str)>(), false, Stdio::null(), Stdio::null(), |_| {})
            .expect("spawns");

    let mut event_loop: EventLoop<()> = EventLoop::try_new().unwrap();
    let errors = Rc::new(Cell::new(0u32));
    let seen = errors.clone();
    event_loop
        .handle()
        .insert_source(xwayland, move |event, _, _| match event {
            XWaylandEvent::Error => seen.set(seen.get() + 1),
            XWaylandEvent::Ready { .. } => panic!("the fake Xwayland never becomes ready"),
        })
        .unwrap();

    // A quiet loop sleeps out each 20 ms timeout (about 25 turns in half a second); a spinning
    // one returns at once, thousands of times.
    let start = Instant::now();
    let mut turns = 0u32;
    while start.elapsed() < Duration::from_millis(500) {
        event_loop.dispatch(Some(Duration::from_millis(20)), &mut ()).unwrap();
        turns += 1;
    }
    let _ = std::fs::remove_dir_all(&dir);

    assert_eq!(errors.get(), 1, "one Error for the failed start");
    assert!(turns < 100, "the loop spun: {turns} turns in 500 ms");
}
