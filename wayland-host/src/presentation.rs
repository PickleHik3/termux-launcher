//! What `wp_presentation` feedback says about a post.
//!
//! A window's frame is presented when the host has posted it to the window's surface: the time is
//! that post's (CLOCK_MONOTONIC, the clock the host tells clients about), the refresh interval is
//! the display's frame period when the launcher told one, else unknown (sent as 0). The post is a
//! CPU copy handed to the compositor, not a vsync, so no vsync, hardware-clock or zero-copy flag
//! is ever set. Feedback for a frame that is never posted is discarded
//! (`android/signals.rs`).

use std::time::{Duration, Instant};

/// Shortest and longest frame period taken as the display's (a 1000 Hz and a 5 Hz display);
/// anything else is a bad number and counts as unknown.
const MIN_PERIOD: Duration = Duration::from_millis(1);
const MAX_PERIOD: Duration = Duration::from_millis(200);

/// The refresh interval to tell clients, None when the display's rate is not known.
pub fn refresh_interval(frame_period: Duration) -> Option<Duration> {
    (MIN_PERIOD..=MAX_PERIOD).contains(&frame_period).then_some(frame_period)
}

/// The output's refresh in millihertz for a measured frame `period`, rounded to whole hertz: the
/// measured period moves by a few microseconds every frame, the display's rate does not.
pub fn output_refresh_mhz(period: Duration) -> i32 {
    let hz = 1_000_000_000f64 / period.as_nanos().max(1) as f64;
    (hz.round() as i32).saturating_mul(1000)
}

/// Whether a measured rate `now_mhz` is a new display rate against the announced `told_mhz`
/// (more than 2 Hz apart), so the output's mode is announced again: a switch between 60, 90 and
/// 120 Hz, never the measurement's jitter.
pub fn refresh_changed(told_mhz: i32, now_mhz: i32) -> bool {
    told_mhz.abs_diff(now_mhz) > 2000
}

/// How long a new display rate must hold before the output announces it: Android dips from
/// 120 to 90 Hz and back within 50 ms about once a second while a window animates on pong.
pub const REFRESH_HOLD: Duration = Duration::from_millis(250);

/// The display rate the output announces: a new rate once it has held for `REFRESH_HOLD`.
#[derive(Default)]
pub struct RefreshFollow {
    /// A rate other than the announced one, and since when it has been seen.
    seen: Option<(i32, Instant)>,
}

impl RefreshFollow {
    /// The rate to announce now, given the announced `told_mhz` and the display's `now_mhz` at
    /// `at`; None while nothing changes or the change has not held yet.
    pub fn next(&mut self, told_mhz: i32, now_mhz: i32, at: Instant) -> Option<i32> {
        if !refresh_changed(told_mhz, now_mhz) {
            self.seen = None;
            return None;
        }
        match self.seen {
            Some((rate, since)) if !refresh_changed(rate, now_mhz) => {
                if at.saturating_duration_since(since) < REFRESH_HOLD {
                    return None;
                }
                self.seen = None;
                Some(now_mhz)
            }
            _ => {
                self.seen = Some((now_mhz, at));
                None
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_new_rate_is_announced_once_it_holds_and_a_dip_never_is() {
        let t0 = Instant::now();
        let ms = |n: u64| t0 + Duration::from_millis(n);
        let mut f = RefreshFollow::default();
        // A dip to 90 and back within 50 ms.
        assert_eq!(f.next(120_000, 90_000, ms(0)), None);
        assert_eq!(f.next(120_000, 120_000, ms(50)), None);
        assert_eq!(f.next(120_000, 90_000, ms(300)), None, "a new dip starts its own hold");
        // A switch that holds.
        assert_eq!(f.next(120_000, 90_000, ms(400)), None);
        assert_eq!(f.next(120_000, 90_000, ms(550)), Some(90_000));
        assert_eq!(f.next(90_000, 90_000, ms(560)), None);
    }

    #[test]
    fn the_output_rate_follows_a_mode_switch_and_ignores_jitter() {
        assert_eq!(output_refresh_mhz(Duration::from_nanos(11_111_111)), 90_000);
        assert_eq!(output_refresh_mhz(Duration::from_nanos(8_333_333)), 120_000);
        assert_eq!(output_refresh_mhz(Duration::from_nanos(16_683_000)), 60_000);
        let told = output_refresh_mhz(Duration::from_nanos(11_111_111));
        assert!(!refresh_changed(told, output_refresh_mhz(Duration::from_nanos(11_190_000))));
        assert!(refresh_changed(told, output_refresh_mhz(Duration::from_nanos(8_333_333))));
        assert!(refresh_changed(told, output_refresh_mhz(Duration::from_nanos(16_666_667))));
    }

    #[test]
    fn a_display_rate_is_told_as_its_period() {
        assert_eq!(refresh_interval(Duration::from_nanos(16_666_667)), Some(Duration::from_nanos(16_666_667)));
        assert_eq!(refresh_interval(Duration::from_micros(8_333)), Some(Duration::from_micros(8_333)));
    }

    #[test]
    fn a_missing_or_absurd_rate_is_unknown() {
        assert_eq!(refresh_interval(Duration::ZERO), None);
        assert_eq!(refresh_interval(Duration::from_micros(10)), None);
        assert_eq!(refresh_interval(Duration::from_secs(5)), None);
    }
}
