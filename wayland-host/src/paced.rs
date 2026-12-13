//! One window's frame pacing: what a commit leaves for the next tick, and what the tick does.
//!
//! A commit only records: the new buffer is held (the window is dirty), the buffer it replaces
//! and the commit's frame callbacks wait. On the tick a shown window copies its held buffer once
//! (however many commits came), and only then are the waiting buffers released and the frame
//! callbacks answered, so a client that draws on wl_buffer.release or ignores frame callbacks
//! still gets at most one round per tick. A hidden window copies nothing and keeps its dirty
//! buffer for when it is shown; its waiting buffers and callbacks are let go only on the slow
//! keep-alive, so a client of a hidden window draws about once per keep-alive.
//!
//! A commit that came with an acquire fence (the client's "GPU finished" signal) is copied only
//! once the fence has signalled, and then once, with no settle: its pixels are final. Until then
//! the newest earlier commit known finished and not yet shown, if any, is shown in its place, so
//! a client whose GPU runs behind its commits still gets pictures on screen.
//!
//! Generic over the buffer and callback types so the rules are testable without a Wayland
//! connection.

use std::time::{Duration, Instant};

use crate::held::Held;

/// The frame tick when the launcher gives none: 60 Hz.
pub const DEFAULT_FRAME_PERIOD: Duration = Duration::from_nanos(16_666_667);
/// The tick is never faster than 240 Hz nor slower than 10 Hz, whatever the launcher says.
pub const MIN_FRAME_PERIOD: Duration = Duration::from_nanos(4_166_667);
pub const MAX_FRAME_PERIOD: Duration = Duration::from_millis(100);

/// The display's refresh period from Java as the host's frame tick.
pub fn frame_period(nanos: i64) -> Duration {
    if nanos <= 0 {
        return DEFAULT_FRAME_PERIOD;
    }
    Duration::from_nanos(nanos as u64).clamp(MIN_FRAME_PERIOD, MAX_FRAME_PERIOD)
}

/// Microseconds a tick that started at `now` came after the deadline its timer was armed for;
/// 0 when the deadline is unknown or not yet reached.
pub fn tick_late_us(now: Instant, deadline: Option<Instant>) -> u64 {
    deadline.map_or(0, |d| now.saturating_duration_since(d).as_micros() as u64)
}

pub struct Paced<B, F> {
    held: Held<B>,
    dirty: bool,
    releases: Vec<B>,
    frames: Vec<F>,
    settle: Settle,
    /// When the held buffer was committed: the start of its settle window.
    committed: Option<Instant>,
    /// The content hash last posted from each dmabuf (one entry per live buffer).
    posted: Vec<(B, u64)>,
    /// The held buffer's first read matched what it last posted (the client's GPU has not written
    /// it yet) and nothing has been posted for this commit.
    held_back: bool,
    /// When the first commit held back since the last post was made. A newer commit keeps it: a
    /// client that commits faster than its writes land (or commits the same picture again and
    /// again) would otherwise supersede every held-back buffer before its window ends, and the
    /// window would show nothing at all.
    held_since: Option<Instant>,
    /// The window of a held-back buffer ended unchanged: post it now.
    overdue: bool,
    /// The next first read posts whatever the buffer holds (a repaint of a blank Surface).
    forced: bool,
    /// The held buffer came with an acquire fence that has not been seen signalled.
    held_pending: bool,
    /// The held buffer came with an acquire fence (signalled or not): its copy is final.
    held_fenced: bool,
    /// While the held buffer's fence is pending: the newest earlier commit whose fence had
    /// signalled and that was never shown. Shown in the held one's place, then released.
    finished: Option<B>,
    /// The last tick's copy came from a fenced commit.
    copied_fenced: bool,
}

/// How long after its commit the held dmabuf is read again: the client's GPU may still be
/// writing it when the copy runs (no fence on KGSL), and it commits nothing more. Measured
/// late writes land up to about 30 ms after the commit.
pub const SETTLE_WINDOW: Duration = Duration::from_millis(60);

/// A dmabuf copy that may still change: the content hash of the last read that was posted.
struct Settle {
    active: bool,
    hash: u64,
}

impl<B: PartialEq + Clone, F> Paced<B, F> {
    pub fn new() -> Paced<B, F> {
        Paced {
            held: Held::new(),
            dirty: false,
            releases: Vec::new(),
            frames: Vec::new(),
            settle: Settle { active: false, hash: 0 },
            committed: None,
            posted: Vec::new(),
            held_back: false,
            held_since: None,
            overdue: false,
            forced: false,
            held_pending: false,
            held_fenced: false,
            finished: None,
            copied_fenced: false,
        }
    }

    /// The held buffer's first read after its commit. `hash` is the content hash for a dmabuf,
    /// None for shm (complete at commit). True: copy and post it now. False: the dmabuf still
    /// holds what it last posted, so the client's GPU has not written it yet; post nothing, the
    /// window keeps the previous frame and the settle reads it on every tick, posting at the first
    /// change or, if the window ends unchanged, at its end.
    pub fn first_read(&mut self, hash: Option<u64>) -> bool {
        let forced = std::mem::take(&mut self.forced);
        self.overdue = false;
        let Some(hash) = hash else {
            self.settle = Settle { active: false, hash: 0 };
            self.held_back = false;
            self.held_since = None;
            return true;
        };
        let mut stale = !forced && self.posted_hash().is_some_and(|p| p == hash);
        if stale {
            let since = *self.held_since.get_or_insert(self.committed.unwrap_or_else(Instant::now));
            // Held back for a whole window across newer commits: post this one now.
            if self.committed.is_some_and(|c| c.saturating_duration_since(since) >= SETTLE_WINDOW) {
                stale = false;
            }
        }
        self.held_back = stale;
        self.settle = Settle { active: true, hash };
        if !stale {
            self.held_since = None;
            self.record(hash);
        }
        !stale
    }

    fn posted_hash(&self) -> Option<u64> {
        let cur = self.held.current()?;
        self.posted.iter().find(|(b, _)| b == cur).map(|(_, h)| *h)
    }

    fn record(&mut self, hash: u64) {
        let Some(cur) = self.held.current() else { return };
        match self.posted.iter_mut().find(|(b, _)| b == cur) {
            Some(e) => e.1 = hash,
            None => self.posted.push((cur.clone(), hash)),
        }
    }

    /// The held buffer to read again now: a shown window whose last copy may still change, has no
    /// newer commit waiting and is within `SETTLE_WINDOW` of its commit. Past the window the
    /// settle is over.
    pub fn settle_due(&mut self, shown: bool, now: Instant) -> Option<B> {
        if !shown || self.dirty || !self.settle.active {
            return None;
        }
        let within = self.committed.is_some_and(|c| now.saturating_duration_since(c) < SETTLE_WINDOW);
        if !within {
            self.settle.active = false;
            if self.held_back {
                self.overdue = true;
                return self.held.current().cloned();
            }
            return None;
        }
        self.held.current().cloned()
    }

    /// The content hash of the buffer read by `settle_due`. True when it must be posted: it differs
    /// from the last posted one, or a held-back buffer's window ended unchanged. An unchanged read
    /// inside the window changes nothing: the write may still come.
    pub fn settled(&mut self, hash: Option<u64>) -> bool {
        let overdue = std::mem::take(&mut self.overdue);
        let post = match hash {
            Some(h) if h != self.settle.hash => {
                self.settle.hash = h;
                self.record(h);
                true
            }
            Some(_) => overdue,
            None => {
                self.settle.active = false;
                self.held_back
            }
        };
        if post {
            self.held_back = false;
            self.held_since = None;
        }
        post
    }

    /// The buffer on screen (or to be put there), held until the client replaces it.
    pub fn current(&self) -> Option<&B> {
        self.held.current()
    }

    pub fn is_dirty(&self) -> bool {
        self.dirty
    }

    /// Something waits for a tick.
    pub fn has_work(&self) -> bool {
        self.dirty || self.settle.active || !self.releases.is_empty() || !self.frames.is_empty()
    }

    /// Buffers or frame callbacks wait to be let go (a hidden window needs a keep-alive).
    pub fn has_waiting(&self) -> bool {
        !self.releases.is_empty() || !self.frames.is_empty()
    }

    /// What this window adds to the next tick's wait: (due at frame cadence, due at the hidden
    /// keep-alive). A shown window's work is due next frame; so are the callbacks of one not yet
    /// announced (no view will ever show it before its first buffer, which a client may draw only
    /// after a frame callback); a hidden announced window's wait for the keep-alive.
    pub fn waits(&self, shown: bool, announced: bool) -> (bool, bool) {
        if shown {
            (self.has_work(), false)
        } else if !announced {
            (self.has_waiting(), false)
        } else {
            (false, self.has_waiting())
        }
    }

    /// The client committed `buffer`: hold it, and let the one it replaces wait for the tick.
    pub fn commit_buffer(&mut self, buffer: B) {
        self.commit_buffer_at(buffer, Instant::now());
    }

    /// `commit_buffer` with the commit's time.
    pub fn commit_buffer_at(&mut self, buffer: B, now: Instant) {
        self.commit_at(buffer, now, false);
    }

    /// The client committed `buffer` with an acquire fence: it is copied once `fence_signalled`
    /// says the fence fired. The caller checks the held buffer's own fence first, so a commit
    /// that finished meanwhile counts as finished here.
    pub fn commit_fenced_at(&mut self, buffer: B, now: Instant) {
        self.commit_at(buffer, now, true);
    }

    fn commit_at(&mut self, buffer: B, now: Instant, fenced: bool) {
        self.committed = Some(now);
        // The held buffer finished but was never shown: keep it to show while the new one's fence
        // is pending. A newer finished one replaces an older; an unfenced commit needs none.
        let unshown_finished = self.dirty && !self.held_pending && self.held_fenced;
        if let Some(old) = self.held.attach(buffer) {
            if fenced && unshown_finished {
                if let Some(older) = self.finished.replace(old) {
                    self.releases.push(older);
                }
            } else {
                self.releases.push(old);
            }
        }
        if !fenced {
            if let Some(older) = self.finished.take() {
                self.releases.push(older);
            }
        }
        self.held_pending = fenced;
        self.held_fenced = fenced;
        self.dirty = true;
        self.settle.active = false;
        self.held_back = false;
        self.overdue = false;
    }

    /// The held buffer's acquire fence fired: its copy may run.
    pub fn fence_signalled(&mut self) {
        self.held_pending = false;
    }

    /// The held buffer waits for its acquire fence.
    pub fn fence_pending(&self) -> bool {
        self.held_pending
    }

    /// The last tick's copy is final (its commit's fence had fired): no settle read is needed.
    pub fn copied_fenced(&self) -> bool {
        self.copied_fenced
    }

    /// How long before `now` the held buffer was committed; None when nothing was committed.
    pub fn commit_age(&self, now: Instant) -> Option<Duration> {
        self.committed.map(|c| now.saturating_duration_since(c))
    }

    /// The client attached no buffer: the window is unmapped. The held buffer waits for the tick.
    pub fn remove_buffer(&mut self) {
        if let Some(old) = self.held.remove() {
            self.releases.push(old);
        }
        if let Some(older) = self.finished.take() {
            self.releases.push(older);
        }
        self.held_pending = false;
        self.held_fenced = false;
        self.dirty = false;
        self.settle.active = false;
    }

    /// A buffer another surface of this window let go (a subsurface or popup replaced or
    /// removed it): released after the next copy, like the window's own.
    pub fn release_later(&mut self, buffer: B) {
        self.releases.push(buffer);
    }

    /// The commit's frame callbacks wait for the tick (moved out of `frames`).
    pub fn add_frames(&mut self, frames: &mut Vec<F>) {
        self.frames.append(frames);
    }

    /// Asks for the held buffer to be copied again on the next shown tick (a new or resized
    /// Surface is blank). False when nothing is held.
    pub fn repaint(&mut self) -> bool {
        self.dirty = self.held.current().is_some();
        self.forced = self.dirty;
        self.dirty
    }

    /// The client destroyed `buffer`: it can no longer be read or released.
    pub fn forget(&mut self, buffer: &B) {
        self.held.forget(buffer);
        if self.finished.as_ref() == Some(buffer) {
            self.finished = None;
        }
        self.releases.retain(|b| b != buffer);
        self.posted.retain(|(b, _)| b != buffer);
        if self.held.current().is_none() {
            self.dirty = false;
            self.settle.active = false;
        }
    }

    /// One tick. Returns the buffer to copy now (shown and dirty). Buffers to release and frame
    /// callbacks to answer go to `releases` and `frames`; the caller does both after the copy.
    /// A hidden window gives them up only when `keepalive` is due, and keeps its dirty buffer.
    pub fn tick(&mut self, shown: bool, keepalive: bool, releases: &mut Vec<B>, frames: &mut Vec<F>) -> Option<B> {
        self.copied_fenced = false;
        let copy = if !shown || !self.dirty {
            None
        } else if !self.held_pending {
            self.dirty = false;
            self.copied_fenced = self.held_fenced;
            if let Some(older) = self.finished.take() {
                self.releases.push(older);
            }
            self.held.current().cloned()
        } else if let Some(older) = self.finished.take() {
            // The held commit is still being drawn: show the newest finished one meanwhile. It is
            // released after this copy, and the held one stays due.
            self.copied_fenced = true;
            self.releases.push(older.clone());
            Some(older)
        } else {
            None
        };
        if shown || keepalive {
            releases.append(&mut self.releases);
            frames.append(&mut self.frames);
        }
        copy
    }

    /// The window is going: everything it holds is let go.
    pub fn take_all(&mut self, releases: &mut Vec<B>, frames: &mut Vec<F>) {
        if let Some(b) = self.held.remove() {
            releases.push(b);
        }
        if let Some(b) = self.finished.take() {
            releases.push(b);
        }
        self.held_pending = false;
        self.held_fenced = false;
        releases.append(&mut self.releases);
        frames.append(&mut self.frames);
        self.dirty = false;
        self.settle.active = false;
    }
}

impl<B: PartialEq + Clone, F> Default for Paced<B, F> {
    fn default() -> Paced<B, F> {
        Paced::new()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn the_frame_period_follows_the_display_within_bounds() {
        assert_eq!(frame_period(0), DEFAULT_FRAME_PERIOD);
        assert_eq!(frame_period(-1), DEFAULT_FRAME_PERIOD);
        assert_eq!(frame_period(8_333_333), Duration::from_nanos(8_333_333));
        assert_eq!(frame_period(1), MIN_FRAME_PERIOD);
        assert_eq!(frame_period(i64::MAX), MAX_FRAME_PERIOD);
    }

    #[test]
    fn a_late_tick_counts_from_its_deadline() {
        let t0 = Instant::now();
        assert_eq!(tick_late_us(t0, None), 0);
        assert_eq!(tick_late_us(t0, Some(t0 + Duration::from_millis(3))), 0);
        assert_eq!(tick_late_us(t0 + Duration::from_micros(2500), Some(t0)), 2500);
    }

    #[test]
    fn the_commit_age_counts_from_the_last_commit() {
        let mut p: Paced<u32, u32> = Paced::default();
        let t0 = Instant::now();
        assert_eq!(p.commit_age(t0), None);
        p.commit_buffer_at(1, t0);
        assert_eq!(p.commit_age(t0 + Duration::from_millis(7)), Some(Duration::from_millis(7)));
        p.commit_buffer_at(2, t0 + Duration::from_millis(10));
        assert_eq!(p.commit_age(t0 + Duration::from_millis(12)), Some(Duration::from_millis(2)));
        assert_eq!(p.commit_age(t0), Some(Duration::ZERO));
    }

    fn tick(p: &mut Paced<u32, u32>, shown: bool, keepalive: bool) -> (Option<u32>, Vec<u32>, Vec<u32>) {
        let (mut r, mut f) = (Vec::new(), Vec::new());
        let copy = p.tick(shown, keepalive, &mut r, &mut f);
        (copy, r, f)
    }

    #[test]
    fn a_fenced_commit_is_copied_once_its_fence_fires_and_needs_no_settle() {
        let mut p: Paced<u32, u32> = Paced::new();
        let t0 = Instant::now();
        p.commit_fenced_at(1, t0);
        p.add_frames(&mut vec![10]);
        // Still being drawn: nothing to copy, but the frame callback is answered and it stays due.
        assert_eq!(tick(&mut p, true, false), (None, vec![], vec![10]));
        assert!(p.is_dirty() && p.has_work());
        p.fence_signalled();
        assert_eq!(tick(&mut p, true, false).0, Some(1));
        assert!(p.copied_fenced());
        // Final pixels: the first read posts it and no settle read follows.
        assert!(p.first_read(None));
        assert_eq!(p.settle_due(true, t0), None);
    }

    #[test]
    fn while_the_newest_commit_is_drawn_the_newest_finished_one_is_shown() {
        let mut p: Paced<u32, u32> = Paced::new();
        let t0 = Instant::now();
        p.commit_fenced_at(1, t0);
        p.fence_signalled();
        // 2 arrives before 1 was shown; 3 before 2 finished. 1 is the newest finished commit.
        p.commit_fenced_at(2, t0);
        p.fence_signalled();
        p.commit_fenced_at(3, t0);
        let (copy, releases, _) = tick(&mut p, true, false);
        assert_eq!(copy, Some(2));
        assert!(p.copied_fenced());
        // 1 was replaced by 2 as the finished one; 2 goes after its copy. 3 stays due.
        assert_eq!(releases, vec![1, 2]);
        assert!(p.is_dirty());
        assert_eq!(tick(&mut p, true, false).0, None);
        p.fence_signalled();
        assert_eq!(tick(&mut p, true, false).0, Some(3));
    }

    #[test]
    fn a_commit_still_drawn_when_replaced_is_never_shown() {
        let mut p: Paced<u32, u32> = Paced::new();
        let t0 = Instant::now();
        p.commit_fenced_at(1, t0);
        p.commit_fenced_at(2, t0);
        let (copy, releases, _) = tick(&mut p, true, false);
        assert_eq!((copy, releases), (None, vec![1]));
        p.fence_signalled();
        assert_eq!(tick(&mut p, true, false).0, Some(2));
    }

    #[test]
    fn an_unfenced_commit_lets_the_finished_one_go_and_keeps_the_settle() {
        let mut p: Paced<u32, u32> = Paced::new();
        let t0 = Instant::now();
        p.commit_fenced_at(1, t0);
        p.fence_signalled();
        p.commit_fenced_at(2, t0);
        p.commit_buffer_at(3, t0);
        let (copy, mut releases, _) = tick(&mut p, true, false);
        assert_eq!(copy, Some(3));
        assert!(!p.copied_fenced());
        releases.sort();
        assert_eq!(releases, vec![1, 2]);
    }

    #[test]
    fn a_destroyed_finished_buffer_is_not_shown() {
        let mut p: Paced<u32, u32> = Paced::new();
        let t0 = Instant::now();
        p.commit_fenced_at(1, t0);
        p.fence_signalled();
        p.commit_fenced_at(2, t0);
        p.forget(&1);
        assert_eq!(tick(&mut p, true, false), (None, vec![], vec![]));
        // Unmapping lets both the held and any finished one go.
        p.commit_fenced_at(3, t0);
        p.remove_buffer();
        assert_eq!(tick(&mut p, true, false).1, vec![2, 3]);
    }

    #[test]
    fn many_commits_in_one_tick_copy_once_and_release_after() {
        let mut p = Paced::new();
        p.commit_buffer(1);
        p.add_frames(&mut vec![10]);
        p.commit_buffer(2);
        p.add_frames(&mut vec![11]);
        p.commit_buffer(3);
        // Nothing is released before the tick: a release-driven client waits for it.
        let (copy, releases, frames) = tick(&mut p, true, false);
        assert_eq!(copy, Some(3));
        assert_eq!(releases, vec![1, 2]);
        assert_eq!(frames, vec![10, 11]);
        // No new commit, no second copy.
        assert_eq!(tick(&mut p, true, false), (None, vec![], vec![]));
        assert_eq!(p.current(), Some(&3));
    }

    /// A bufferless commit's frame callback, before the window is announced, is due next frame,
    /// not at the 1 s keep-alive: a client may wait for it before drawing its first buffer.
    #[test]
    fn pre_map_callback_uses_frame_deadline() {
        let mut p: Paced<u32, u32> = Paced::new();
        assert_eq!(p.waits(false, false), (false, false));
        p.add_frames(&mut vec![10]);
        assert_eq!(p.waits(false, false), (true, false));
        // Announced and hidden, the same callback waits for the keep-alive; shown, for the frame.
        assert_eq!(p.waits(false, true), (false, true));
        assert_eq!(p.waits(true, true), (true, false));
    }

    #[test]
    fn a_hidden_window_copies_nothing_and_waits_for_the_keepalive() {
        let mut p = Paced::new();
        p.commit_buffer(1);
        p.commit_buffer(2);
        p.add_frames(&mut vec![10]);
        assert_eq!(tick(&mut p, false, false), (None, vec![], vec![]));
        assert!(p.has_waiting());
        assert_eq!(tick(&mut p, false, true), (None, vec![1], vec![10]));
        // The last frame stays dirty, so showing the window paints it at once.
        assert!(p.is_dirty());
        assert_eq!(tick(&mut p, true, false).0, Some(2));
    }

    #[test]
    fn recommitting_the_held_buffer_releases_nothing_but_copies_again() {
        let mut p: Paced<u32, u32> = Paced::new();
        p.commit_buffer(1);
        tick(&mut p, true, false);
        p.commit_buffer(1);
        assert_eq!(tick(&mut p, true, false), (Some(1), vec![], vec![]));
    }

    #[test]
    fn repaint_needs_a_held_buffer() {
        let mut p: Paced<u32, u32> = Paced::new();
        assert!(!p.repaint());
        p.commit_buffer(1);
        tick(&mut p, true, false);
        assert!(p.repaint());
        assert_eq!(tick(&mut p, true, false).0, Some(1));
    }

    #[test]
    fn unmap_lets_the_held_buffer_go_on_the_tick() {
        let mut p: Paced<u32, u32> = Paced::new();
        p.commit_buffer(1);
        p.remove_buffer();
        assert_eq!(p.current(), None);
        assert_eq!(tick(&mut p, true, false), (None, vec![1], vec![]));
    }

    #[test]
    fn a_destroyed_buffer_is_neither_copied_nor_released() {
        let mut p: Paced<u32, u32> = Paced::new();
        p.commit_buffer(1);
        p.commit_buffer(2);
        p.forget(&1);
        p.forget(&2);
        assert_eq!(tick(&mut p, true, false), (None, vec![], vec![]));
    }

    #[test]
    fn a_subsurface_buffer_waits_for_the_copy_like_the_root() {
        let mut p: Paced<u32, u32> = Paced::new();
        p.commit_buffer(1);
        tick(&mut p, true, false);
        // A subsurface replaced buffer 7 and the window is marked for a new copy.
        p.release_later(7);
        assert!(p.repaint());
        assert_eq!(tick(&mut p, true, false), (Some(1), vec![7], vec![]));
        // Hidden: it waits for the keep-alive.
        p.release_later(8);
        assert_eq!(tick(&mut p, false, false), (None, vec![], vec![]));
        assert_eq!(tick(&mut p, false, true), (None, vec![8], vec![]));
    }

    /// The host's tick for a dmabuf window at `now`: `content` is what the buffer holds when
    /// read. Returns what was copied this tick.
    fn dmabuf_tick(p: &mut Paced<u32, u32>, now: Instant, content: impl Fn(u32) -> u64) -> Option<(u32, u64)> {
        if let Some(b) = tick(p, true, false).0 {
            let h = content(b);
            return if p.first_read(Some(h)) { Some((b, h)) } else { None };
        }
        let b = p.settle_due(true, now)?;
        let h = content(b);
        if p.settled(Some(h)) { Some((b, h)) } else { None }
    }

    fn ms(t0: Instant, n: u64) -> Instant {
        t0 + Duration::from_millis(n)
    }

    #[test]
    fn a_dmabuf_that_changes_after_an_unchanged_read_is_copied_again() {
        let t0 = Instant::now();
        let mut p: Paced<u32, u32> = Paced::new();
        p.commit_buffer_at(1, t0);
        p.commit_buffer_at(2, t0);
        // The GPU starts late: the copy and two more reads see the old picture, then the new one.
        assert_eq!(tick(&mut p, true, false).0, Some(2));
        assert!(p.first_read(Some(100)));
        let mut shown = Vec::new();
        for (t, h) in [(17u64, 100u64), (33, 100), (50, 200), (58, 200)] {
            if let Some(c) = dmabuf_tick(&mut p, ms(t0, t), |_| h) {
                shown.push(c);
            }
        }
        assert_eq!(shown, vec![(2, 200)]);
    }

    #[test]
    fn a_change_after_the_window_is_not_copied_and_idle_stays_idle() {
        let t0 = Instant::now();
        let mut p: Paced<u32, u32> = Paced::new();
        p.commit_buffer_at(1, t0);
        assert_eq!(dmabuf_tick(&mut p, t0, |_| 7), Some((1, 7)));
        assert!(p.has_work());
        assert_eq!(dmabuf_tick(&mut p, ms(t0, 20), |_| 7), None);
        assert!(p.has_work());
        assert_eq!(dmabuf_tick(&mut p, t0 + SETTLE_WINDOW, |_| 8), None);
        assert!(!p.has_work());
        assert_eq!(dmabuf_tick(&mut p, ms(t0, 80), |_| 9), None);
    }

    #[test]
    fn a_buffer_that_does_not_change_is_copied_exactly_once() {
        let t0 = Instant::now();
        let mut p: Paced<u32, u32> = Paced::new();
        p.commit_buffer_at(1, t0);
        let mut copies = 0;
        for n in 0..8 {
            if dmabuf_tick(&mut p, ms(t0, n * 10), |_| 7).is_some() {
                copies += 1;
            }
        }
        assert_eq!(copies, 1);
        assert!(!p.has_work());
    }

    #[test]
    fn a_newer_commit_ends_the_settle_of_the_old_buffer() {
        let t0 = Instant::now();
        let mut p: Paced<u32, u32> = Paced::new();
        p.commit_buffer_at(1, t0);
        assert_eq!(dmabuf_tick(&mut p, t0, |_| 1), Some((1, 1)));
        assert!(p.has_work());
        p.commit_buffer_at(2, ms(t0, 10));
        // The old buffer is not read again: the next tick copies the new one.
        assert_eq!(p.settle_due(true, ms(t0, 10)), None);
        assert_eq!(dmabuf_tick(&mut p, ms(t0, 17), |b| b as u64 * 10), Some((2, 20)));
        // The window now runs from the newer commit.
        assert_eq!(dmabuf_tick(&mut p, ms(t0, 65), |_| 21), Some((2, 21)));
    }

    #[test]
    fn a_buffer_that_keeps_changing_stops_at_the_window() {
        let t0 = Instant::now();
        let mut p: Paced<u32, u32> = Paced::new();
        p.commit_buffer_at(1, t0);
        let n = std::cell::Cell::new(0u64);
        let mut copies = 0;
        for k in 0..20 {
            if dmabuf_tick(&mut p, ms(t0, k * 10), |_| {
                n.set(n.get() + 1);
                n.get()
            })
            .is_some()
            {
                copies += 1;
            }
        }
        // The copy at 0 ms and a read each 10 ms up to 50 ms.
        assert_eq!(copies, 6);
        assert!(!p.has_work());
    }

    #[test]
    fn a_hidden_window_and_a_shm_copy_do_not_settle() {
        let mut p: Paced<u32, u32> = Paced::new();
        p.commit_buffer(1);
        tick(&mut p, true, false);
        assert!(p.first_read(None));
        assert_eq!(p.settle_due(true, Instant::now()), None);
        assert!(!p.has_work());
        assert!(p.first_read(Some(5)));
        assert_eq!(p.settle_due(false, Instant::now()), None);
    }

    #[test]
    fn take_all_hands_back_everything() {
        let mut p = Paced::new();
        p.commit_buffer(1);
        p.commit_buffer(2);
        p.add_frames(&mut vec![10]);
        let (mut r, mut f) = (Vec::new(), Vec::new());
        p.take_all(&mut r, &mut f);
        assert_eq!((r, f), (vec![2, 1], vec![10]));
        assert!(!p.has_work());
    }

    /// Commits `buffer` at `t` and runs the first tick, as the host does.
    fn commit_and_first(p: &mut Paced<u32, u32>, buffer: u32, t: Instant, h: u64) -> bool {
        p.commit_buffer_at(buffer, t);
        assert_eq!(tick(p, true, false).0, Some(buffer));
        p.first_read(Some(h))
    }

    #[test]
    fn a_buffer_not_written_yet_is_not_posted_until_it_changes() {
        let t0 = Instant::now();
        let mut p: Paced<u32, u32> = Paced::new();
        assert!(commit_and_first(&mut p, 1, t0, 10));
        // Buffer 2 is new: posted at once. Then buffer 1 comes back still holding picture 10.
        assert!(commit_and_first(&mut p, 2, ms(t0, 20), 20));
        assert!(!commit_and_first(&mut p, 1, ms(t0, 40), 10));
        assert!(p.has_work());
        assert_eq!(dmabuf_tick(&mut p, ms(t0, 51), |_| 10), None);
        // The GPU lands: posted once, at the change.
        assert_eq!(dmabuf_tick(&mut p, ms(t0, 62), |_| 30), Some((1, 30)));
        assert_eq!(dmabuf_tick(&mut p, ms(t0, 73), |_| 30), None);
    }

    #[test]
    fn a_buffer_that_never_changes_is_posted_at_the_end_of_the_window() {
        let t0 = Instant::now();
        let mut p: Paced<u32, u32> = Paced::new();
        assert!(commit_and_first(&mut p, 1, t0, 10));
        assert!(commit_and_first(&mut p, 2, ms(t0, 5), 20));
        assert!(!commit_and_first(&mut p, 1, ms(t0, 20), 10));
        assert_eq!(dmabuf_tick(&mut p, ms(t0, 50), |_| 10), None);
        assert_eq!(dmabuf_tick(&mut p, ms(t0, 20) + SETTLE_WINDOW, |_| 10), Some((1, 10)));
        assert!(!p.has_work());
        assert_eq!(dmabuf_tick(&mut p, ms(t0, 100), |_| 10), None);
    }

    #[test]
    fn a_repaint_is_posted_even_when_the_buffer_is_unchanged() {
        let t0 = Instant::now();
        let mut p: Paced<u32, u32> = Paced::new();
        assert!(commit_and_first(&mut p, 1, t0, 10));
        assert!(p.repaint());
        assert_eq!(tick(&mut p, true, false).0, Some(1));
        assert!(p.first_read(Some(10)));
    }

    #[test]
    fn a_newer_commit_supersedes_a_held_back_buffer() {
        let t0 = Instant::now();
        let mut p: Paced<u32, u32> = Paced::new();
        assert!(commit_and_first(&mut p, 1, t0, 10));
        assert!(commit_and_first(&mut p, 2, ms(t0, 5), 20));
        assert!(!commit_and_first(&mut p, 1, ms(t0, 20), 10));
        // Buffer 2 is committed again with new content before buffer 1 ever posts.
        assert!(commit_and_first(&mut p, 2, ms(t0, 30), 21));
        assert_eq!(p.settle_due(true, ms(t0, 40)), Some(2));
        // The window of buffer 1 is gone: no late post for it.
        assert!(!p.settled(Some(21)));
        assert_eq!(p.settle_due(true, ms(t0, 20) + SETTLE_WINDOW), Some(2));
        assert!(!p.settled(Some(21)));
    }

    #[test]
    fn a_stream_of_commits_held_back_still_posts_once_a_window() {
        let t0 = Instant::now();
        let mut p: Paced<u32, u32> = Paced::new();
        for b in 1..=4u32 {
            assert!(commit_and_first(&mut p, b, ms(t0, b as u64), b as u64));
        }
        // Every buffer comes back holding what it last posted, a newer commit every 22 ms, so no
        // held-back buffer lives to the end of its own window.
        let mut posted = Vec::new();
        for k in 0..12u64 {
            let b = (k % 4) as u32 + 1;
            let at = ms(t0, 10 + k * 22);
            if commit_and_first(&mut p, b, at, b as u64) {
                posted.push(k);
            }
            assert_eq!(dmabuf_tick(&mut p, at + Duration::from_millis(11), |b| b as u64), None);
        }
        // Posted at the first commit a window after the first held back, and so on from the
        // next held-back commit: at least one picture every 60 to 90 ms, never a frozen window.
        assert_eq!(posted, vec![3, 7, 11]);
    }

    #[test]
    fn a_post_ends_the_hold_back_streak() {
        let t0 = Instant::now();
        let mut p: Paced<u32, u32> = Paced::new();
        assert!(commit_and_first(&mut p, 1, t0, 10));
        assert!(commit_and_first(&mut p, 2, ms(t0, 1), 20));
        assert!(!commit_and_first(&mut p, 1, ms(t0, 10), 10));
        // The write lands: posted on the change, and a new streak starts from scratch.
        assert_eq!(dmabuf_tick(&mut p, ms(t0, 21), |_| 11), Some((1, 11)));
        assert!(!commit_and_first(&mut p, 2, ms(t0, 50), 20));
        assert!(!commit_and_first(&mut p, 1, ms(t0, 72), 11));
    }

    #[test]
    fn a_destroyed_buffer_forgets_its_hash() {
        let t0 = Instant::now();
        let mut p: Paced<u32, u32> = Paced::new();
        assert!(commit_and_first(&mut p, 1, t0, 10));
        assert!(commit_and_first(&mut p, 2, ms(t0, 5), 20));
        p.forget(&1);
        // A new buffer with a recycled id and the same pixels posts at once.
        assert!(commit_and_first(&mut p, 1, ms(t0, 20), 10));
    }

    #[test]
    fn holding_a_post_still_releases_and_answers_frames_on_the_tick() {
        let t0 = Instant::now();
        let mut p: Paced<u32, u32> = Paced::new();
        assert!(commit_and_first(&mut p, 1, t0, 10));
        assert!(commit_and_first(&mut p, 2, ms(t0, 5), 20));
        p.commit_buffer_at(1, ms(t0, 20));
        let mut f = vec![7];
        p.add_frames(&mut f);
        let (copy, rel, fr) = tick(&mut p, true, false);
        assert_eq!((copy, rel, fr), (Some(1), vec![2], vec![7]));
        assert!(!p.first_read(Some(10)));
    }
}
