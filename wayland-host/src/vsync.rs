//! Frame ticks from the display's vsync: when the host asks for the next vsync, when it stops
//! waiting and ticks from a timer instead, and the refresh period measured from the vsyncs.
//!
//! The host asks for one vsync at a time, and only while a shown window has work: a request is
//! one-shot, so at rest nothing is asked and nothing arrives. A tick with work asks for the next
//! vsync when it starts, not when it ends, so a tick that runs past the next frame's start still
//! serves that frame; a burst's last tick leaves one request that wakes for nothing and stops. Each request has a backstop: if its
//! vsync has not come by then, the timer ticks in its place, so a missing or stalled vsync costs a
//! frame, never a hang. After `GIVE_UP_MISSES` backstop ticks in a row the backstop paces at one
//! period after the last tick, as the timer alone did, until a vsync comes again.
//!
//! The period starts as the launcher's and then follows the interval between adjacent vsyncs, so a
//! 60/90/120 Hz switch is followed within a frame or two.

use std::time::{Duration, Instant};

use crate::paced::{MAX_FRAME_PERIOD, MIN_FRAME_PERIOD};

/// How many periods after a request its backstop fires while vsync answers: one period is the
/// latest a vsync can be due, the second absorbs a late delivery without racing it.
pub const BACKSTOP_PERIODS: u32 = 2;
/// Backstop ticks in a row after which the timer paces at one period, as without vsync.
pub const GIVE_UP_MISSES: u32 = 3;

pub struct Pacer {
    /// The display's refresh period as measured (the launcher's until a vsync pair says otherwise).
    period: Duration,
    /// When the outstanding request was made.
    requested: Option<Instant>,
    /// When the outstanding request's backstop fires.
    backstop: Option<Instant>,
    /// The outstanding request went out within the frame of `last_vsync`: the vsync answering it
    /// is the adjacent one, and the interval between them is one period.
    chained: bool,
    last_vsync: Option<Instant>,
    /// A longer interval seen once: adopted when the next one agrees (the rate dropped), ignored
    /// otherwise (one frame skipped).
    slower: Option<Duration>,
    misses: u32,
    /// When the last backstop tick ran: a vsync from before it is a frame already served.
    fallback_at: Option<Instant>,
    fallbacks: u64,
}

impl Pacer {
    pub fn new(period: Duration) -> Pacer {
        Pacer {
            period: period.clamp(MIN_FRAME_PERIOD, MAX_FRAME_PERIOD),
            requested: None,
            backstop: None,
            chained: false,
            last_vsync: None,
            slower: None,
            misses: 0,
            fallback_at: None,
            fallbacks: 0,
        }
    }

    /// The refresh period in use.
    pub fn period(&self) -> Duration {
        self.period
    }

    /// Ticks the backstop has served so far.
    pub fn fallbacks(&self) -> u64 {
        self.fallbacks
    }

    /// When the outstanding request's backstop fires; None when nothing is asked.
    pub fn backstop(&self) -> Option<Instant> {
        self.backstop
    }

    /// The host wants a tick at the next vsync; `last_tick` is when its last tick started. True
    /// when a request must go out (none is outstanding); its backstop is then `backstop()`.
    pub fn request(&mut self, now: Instant, last_tick: Instant) -> bool {
        if self.requested.is_some() {
            return false;
        }
        self.requested = Some(now);
        self.chained = self.last_vsync.is_some_and(|v| now.saturating_duration_since(v) < self.period);
        self.backstop = Some(if self.misses >= GIVE_UP_MISSES {
            (last_tick + self.period).max(now)
        } else {
            now + self.period * BACKSTOP_PERIODS
        });
        true
    }

    /// A vsync whose frame started at `t` came. True when it may tick; false when the backstop
    /// already ticked for that frame.
    pub fn on_vsync(&mut self, t: Instant) -> bool {
        let answered = self.requested.take().is_some();
        self.backstop = None;
        if answered && self.chained {
            if let Some(prev) = self.last_vsync {
                self.measure(t.saturating_duration_since(prev));
            }
        }
        self.chained = false;
        self.last_vsync = Some(t);
        let fresh = !self.fallback_at.is_some_and(|f| t <= f);
        if fresh {
            self.misses = 0;
        }
        fresh
    }

    /// The backstop timer fired at `now`. Some(deadline) when it ticks in place of the vsync (the
    /// request is dropped and counted as a fallback); None when nothing is due.
    pub fn on_backstop(&mut self, now: Instant) -> Option<Instant> {
        let deadline = self.backstop?;
        if now < deadline {
            return None;
        }
        self.requested = None;
        self.backstop = None;
        self.chained = false;
        self.misses = self.misses.saturating_add(1);
        self.fallbacks += 1;
        self.fallback_at = Some(now);
        Some(deadline)
    }

    /// One interval between adjacent vsyncs. The same or a faster rate is taken at once; a slower
    /// one only when two intervals in a row agree, so a skipped frame does not halve the period.
    fn measure(&mut self, d: Duration) {
        if d < MIN_FRAME_PERIOD || d > MAX_FRAME_PERIOD {
            return;
        }
        if d.as_nanos() * 2 <= self.period.as_nanos() * 3 {
            self.period = d;
            self.slower = None;
        } else if self.slower.is_some_and(|s| s.abs_diff(d) <= d / 8) {
            self.period = d;
            self.slower = None;
        } else {
            self.slower = Some(d);
        }
    }
}

/// The instant of a CLOCK_MONOTONIC frame time `frame_ns`, read at `now` when that clock showed
/// `mono_now_ns`. A frame time in the future or more than a second old is taken as `now`'s
/// (a bad number, not a vsync).
pub fn vsync_instant(now: Instant, mono_now_ns: i64, frame_ns: i64) -> Instant {
    let age = mono_now_ns.saturating_sub(frame_ns);
    if !(0..=1_000_000_000).contains(&age) {
        return now;
    }
    now.checked_sub(Duration::from_nanos(age as u64)).unwrap_or(now)
}

/// A frame time cut to 32 bits (the `long` of `AChoreographer_frameCallback` on 32-bit ABIs)
/// made whole again from the clock's time `now_ns`, which is less than 4.29 s later.
pub fn widen_frame_time(low: i64, now_ns: i64) -> i64 {
    let low = low as u32 as i64;
    let t = (now_ns & !0xFFFF_FFFF) | low;
    if t > now_ns {
        (t - (1 << 32)).max(0)
    } else {
        t
    }
}

/// A frame-rate request within this of the last one sent is not worth a call.
pub const FRAME_RATE_STEP_HZ: f32 = 0.5;

/// The rate to tell the system a window posts at, from the pacing period: 1 / period within
/// 24-240 Hz; None for a zero period (unknown).
pub fn requested_frame_rate_hz(period: Duration) -> Option<f32> {
    if period.is_zero() {
        return None;
    }
    Some((1.0 / period.as_secs_f32()).clamp(24.0, 240.0))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn the_requested_rate_is_the_period_inverted_and_clamped() {
        assert_eq!(requested_frame_rate_hz(Duration::ZERO), None);
        assert!((requested_frame_rate_hz(P90).unwrap() - 90.0).abs() < 0.01);
        assert!((requested_frame_rate_hz(P120).unwrap() - 120.0).abs() < 0.01);
        assert_eq!(requested_frame_rate_hz(Duration::from_millis(100)), Some(24.0));
        assert_eq!(requested_frame_rate_hz(Duration::from_millis(1)), Some(240.0));
    }

    const P90: Duration = Duration::from_nanos(11_111_111);
    const P120: Duration = Duration::from_nanos(8_333_333);
    const P60: Duration = Duration::from_nanos(16_666_667);

    fn us(t0: Instant, n: u64) -> Instant {
        t0 + Duration::from_micros(n)
    }

    /// Serves `n` adjacent vsyncs `period` apart from `t0`, asking for the next one 1 ms into each
    /// frame as the host's tick does. Returns the time of the last one.
    fn run(p: &mut Pacer, t0: Instant, period: Duration, n: u32) -> Instant {
        let mut t = t0;
        for _ in 0..n {
            p.request(t + Duration::from_millis(1), t);
            t += period;
            assert!(p.on_vsync(t));
        }
        t
    }

    #[test]
    fn nothing_is_asked_until_the_host_wants_a_frame() {
        let p = Pacer::new(P90);
        assert_eq!(p.backstop(), None);
        assert_eq!(p.period(), P90);
    }

    #[test]
    fn one_request_is_outstanding_at_a_time() {
        let t0 = Instant::now();
        let mut p = Pacer::new(P90);
        assert!(p.request(t0, t0));
        assert!(!p.request(us(t0, 500), t0));
        assert_eq!(p.backstop(), Some(t0 + P90 * BACKSTOP_PERIODS));
        assert!(p.on_vsync(us(t0, 9000)));
        assert_eq!(p.backstop(), None);
        assert!(p.request(us(t0, 10_000), t0));
    }

    #[test]
    fn the_backstop_ticks_only_once_due_and_counts() {
        let t0 = Instant::now();
        let mut p = Pacer::new(P90);
        assert_eq!(p.on_backstop(t0), None);
        p.request(t0, t0);
        let due = t0 + P90 * BACKSTOP_PERIODS;
        assert_eq!(p.on_backstop(due - Duration::from_micros(1)), None);
        assert_eq!(p.on_backstop(due), Some(due));
        assert_eq!(p.fallbacks(), 1);
        assert_eq!(p.backstop(), None);
        // The request is gone: the next frame asks again.
        assert!(p.request(due, due));
    }

    #[test]
    fn a_vsync_the_backstop_already_served_does_not_tick() {
        let t0 = Instant::now();
        let mut p = Pacer::new(P90);
        p.request(t0, t0);
        let due = t0 + P90 * BACKSTOP_PERIODS;
        p.on_backstop(due);
        p.request(due, due);
        // The late vsync of a frame before the backstop tick, then a fresh one.
        assert!(!p.on_vsync(due - Duration::from_millis(2)));
        p.request(due, due);
        assert!(p.on_vsync(due + P90));
    }

    #[test]
    fn missing_vsyncs_fall_back_to_the_timer_cadence_until_one_comes() {
        let t0 = Instant::now();
        let mut p = Pacer::new(P90);
        let mut now = t0;
        for _ in 0..GIVE_UP_MISSES {
            p.request(now, now);
            assert_eq!(p.backstop(), Some(now + P90 * BACKSTOP_PERIODS));
            now = p.backstop().unwrap();
            assert!(p.on_backstop(now).is_some());
        }
        // Given up: one period after the last tick, as the timer alone paced.
        p.request(now + Duration::from_millis(2), now);
        assert_eq!(p.backstop(), Some(now + P90));
        let tick = now + P90;
        assert!(p.on_backstop(tick).is_some());
        assert_eq!(p.fallbacks(), GIVE_UP_MISSES as u64 + 1);
        // A vsync comes back: the generous backstop again.
        p.request(tick, tick);
        assert!(p.on_vsync(tick + Duration::from_millis(3)));
        let later = tick + Duration::from_millis(5);
        p.request(later, later);
        assert_eq!(p.backstop(), Some(later + P90 * BACKSTOP_PERIODS));
    }

    #[test]
    fn a_faster_rate_is_followed_at_once() {
        let t0 = Instant::now();
        let mut p = Pacer::new(P90);
        let t = run(&mut p, t0, P90, 3);
        assert_eq!(p.period(), P90);
        run(&mut p, t, P120, 1);
        assert_eq!(p.period(), P120);
    }

    #[test]
    fn a_slower_rate_needs_two_intervals_and_one_skipped_frame_is_ignored() {
        let t0 = Instant::now();
        let mut p = Pacer::new(P120);
        let mut t = run(&mut p, t0, P120, 2);
        // One frame skipped: 2 x 8.3 ms once, then 8.3 ms again.
        t = run(&mut p, t, P60, 1);
        assert_eq!(p.period(), P120);
        t = run(&mut p, t, P120, 1);
        assert_eq!(p.period(), P120);
        // The display drops to 60 Hz.
        t = run(&mut p, t, P60, 1);
        assert_eq!(p.period(), P120);
        run(&mut p, t, P60, 1);
        assert_eq!(p.period(), P60);
    }

    #[test]
    fn an_interval_across_an_idle_gap_or_a_late_request_is_not_measured() {
        let t0 = Instant::now();
        let mut p = Pacer::new(P90);
        let t = run(&mut p, t0, P90, 2);
        // Idle for a while: the next request goes out long after the last vsync.
        let later = t + Duration::from_millis(500);
        p.request(later, later);
        assert!(p.on_vsync(later + Duration::from_millis(4)));
        assert_eq!(p.period(), P90);
        // A tick that overran its frame asks after the next vsync was due: not adjacent.
        let v = later + Duration::from_millis(4);
        p.request(v + P90 + Duration::from_millis(1), v);
        assert!(p.on_vsync(v + P90 * 2));
        assert_eq!(p.period(), P90);
    }

    #[test]
    fn the_measured_period_stays_within_the_frame_bounds() {
        let t0 = Instant::now();
        let mut p = Pacer::new(P90);
        let t = run(&mut p, t0, Duration::from_millis(2), 2);
        assert_eq!(p.period(), P90);
        run(&mut p, t, Duration::from_millis(150), 3);
        assert_eq!(p.period(), P90);
        assert_eq!(Pacer::new(Duration::ZERO).period(), MIN_FRAME_PERIOD);
    }

    #[test]
    fn a_frame_time_becomes_an_instant_of_its_age() {
        let now = Instant::now();
        assert_eq!(vsync_instant(now, 5_000_000_000, 4_997_000_000), now - Duration::from_millis(3));
        assert_eq!(vsync_instant(now, 5_000_000_000, 5_000_000_000), now);
        // From the future, or older than a second: not a vsync time.
        assert_eq!(vsync_instant(now, 5_000_000_000, 5_000_000_100), now);
        assert_eq!(vsync_instant(now, 5_000_000_000, 3_000_000_000), now);
    }

    #[test]
    fn a_32_bit_frame_time_is_made_whole() {
        let full: i64 = 123_456_789_012_345;
        let low = full as u32 as i32 as i64;
        assert_eq!(widen_frame_time(low, full + 3_000_000), full);
        // Across a 2^32 boundary of the clock.
        let edge: i64 = (7 << 32) - 1_000;
        assert_eq!(widen_frame_time(edge as u32 as i32 as i64, edge + 5_000), edge);
        assert_eq!(widen_frame_time(full, full), full);
    }

    /// Simulates ticks served by vsync: each vsync (every `period` from t0) is delivered when the
    /// thread is free, the tick starts `late` after it and runs `dur`. With `at_start` the next
    /// request goes out when the tick starts, else when it ends. Ticks have work until `work_until`
    /// ticks have run. Returns (ticks run, requests still outstanding at the end).
    fn simulate(at_start: bool, late: Duration, dur: Duration, work_until: u32, vsyncs: u32) -> (u32, bool) {
        let t0 = Instant::now();
        let mut p = Pacer::new(P90);
        let mut busy_until = t0;
        let mut ticks = 0;
        p.request(t0, t0);
        let mut asked = t0;
        for n in 1..=vsyncs {
            let v = t0 + P90 * n;
            if p.backstop().is_none() || asked >= v {
                continue; // not asked for before this vsync: it does not arrive
            }
            let start = (v + late).max(busy_until);
            assert!(p.on_vsync(v));
            ticks += 1;
            let work = ticks < work_until;
            if at_start && work {
                p.request(start, start);
                asked = start;
            }
            busy_until = start + dur;
            if !at_start && work {
                p.request(busy_until, start);
                asked = busy_until;
            }
        }
        (ticks, p.backstop().is_some())
    }

    #[test]
    fn a_tick_that_overruns_the_next_vsync_by_lateness_keeps_one_tick_per_period() {
        let late = Duration::from_micros(1600);
        let dur = Duration::from_micros(9800); // past period - late, short of a period
        let (at_start, _) = simulate(true, late, dur, 1000, 40);
        assert_eq!(at_start, 40);
        let (at_end, _) = simulate(false, late, dur, 1000, 40);
        assert_eq!(at_end, 20, "asking at the end halves the rate");
    }

    #[test]
    fn a_tick_longer_than_a_period_serves_every_second_vsync_and_no_worse() {
        let late = Duration::from_micros(1600);
        let dur = Duration::from_micros(14_000);
        let (ticks, _) = simulate(true, late, dur, 1000, 40);
        assert!(ticks >= 20, "{ticks}");
    }

    #[test]
    fn a_burst_that_ends_leaves_at_most_one_request_then_stops() {
        let late = Duration::from_micros(1600);
        let dur = Duration::from_micros(3000);
        // Work for 5 ticks: the sixth finds none and asks for nothing, but the request made at
        // the fifth tick's start is still answered by the sixth vsync.
        let (ticks, outstanding) = simulate(true, late, dur, 6, 30);
        assert_eq!(ticks, 6);
        assert!(!outstanding);
    }

    #[test]
    fn a_request_made_at_tick_start_still_has_its_backstop() {
        let t0 = Instant::now();
        let mut p = Pacer::new(P90);
        p.request(t0, t0);
        assert!(p.on_vsync(t0 + P90));
        let start = t0 + P90 + Duration::from_micros(1600);
        assert!(p.request(start, start));
        let due = start + P90 * BACKSTOP_PERIODS;
        assert_eq!(p.backstop(), Some(due));
        assert_eq!(p.on_backstop(due), Some(due));
        assert_eq!(p.fallbacks(), 1);
    }
}
