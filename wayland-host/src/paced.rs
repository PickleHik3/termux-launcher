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
//! A shm buffer goes back as soon as it is copied (`give_back`), before the frame callbacks: GTK
//! draws its next frame into the buffer it gets back, and without one makes a new buffer and
//! copies the old picture into it, for every frame. It stays the held buffer: a repaint (a new
//! Surface, a popup over it) reads it again. The client may be drawing in it by then, so after such
//! a read the next commit is copied whole.
//!
//! A commit whose acquire fence has already signalled (`in_flight` holds it until then) is final:
//! its copy is posted as it is, with no settle reads.
//!
//! Generic over the buffer and callback types so the rules are testable without a Wayland
//! connection.

use std::time::{Duration, Instant};

use crate::held::Held;
use crate::region::Region;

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
    /// The held buffer's read was judged fresh and its copy found no free buffer: its next read
    /// posts. Only for that buffer: a newer commit clears it (`repaint`'s `forced` survives one).
    retried: bool,
    /// The held buffer's acquire fence had signalled when it took effect: its pixels are final.
    held_final: bool,
    /// The last tick's copy was of a final buffer.
    copied_final: bool,
    /// What changed in the held frame since the last copy.
    damage: Damage,
    /// The held buffer was released already (`give_back`): it is not released again.
    given_back: bool,
    /// The held buffer was copied after it was given back: what the client had drawn in it by then
    /// is on screen, whatever its next commit names as changed.
    read_back: bool,
}

/// How long a window's first frame may wait for one of the size its app was told.
pub const FIRST_FRAME_WAIT: Duration = Duration::from_secs(2);

/// Whether a window's first frame waits: the app has not answered its size yet (`caught_up`), and
/// the wait, `waited` long so far, is not up.
pub fn holds_first(caught_up: bool, waited: Duration) -> bool {
    !caught_up && waited < FIRST_FRAME_WAIT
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

/// What changed in the held frame since it was last copied.
#[derive(Clone, Copy, Debug, PartialEq)]
enum Damage {
    Clean,
    /// These buffer pixels.
    Part(Region),
    /// All of it, or nobody can say.
    Full,
}

impl Damage {
    fn add(self, d: Option<Region>) -> Damage {
        match (self, d) {
            (Damage::Full, _) | (_, None) => Damage::Full,
            (Damage::Clean, Some(r)) => Damage::Part(r),
            (Damage::Part(mut a), Some(r)) => {
                a.add_all(&r);
                Damage::Part(a)
            }
        }
    }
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
            retried: false,
            held_final: false,
            copied_final: false,
            damage: Damage::Full,
            given_back: false,
            read_back: false,
        }
    }

    /// The held buffer's first read after its commit. `hash` is the content hash for a dmabuf,
    /// None for shm (complete at commit). True: copy and post it now. False: the dmabuf still
    /// holds what it last posted, so the client's GPU has not written it yet; post nothing, the
    /// window keeps the previous frame and the settle reads it on every tick, posting at the first
    /// change or, if the window ends unchanged, at its end.
    pub fn first_read(&mut self, hash: Option<u64>) -> bool {
        let forced = std::mem::take(&mut self.forced) | std::mem::take(&mut self.retried);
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

    /// `commit_buffer` with what the commit says it changed, in buffer pixels (None: all of it).
    pub fn commit_damaged(&mut self, buffer: B, damage: Option<Region>) {
        self.commit_at(buffer, Instant::now(), false, damage);
    }

    /// What changed since the last copy, for the copy about to run, which then starts clean: a
    /// rectangle in buffer pixels, or None for all of it.
    pub fn take_damage(&mut self) -> Option<Region> {
        match std::mem::replace(&mut self.damage, Damage::Clean) {
            Damage::Full => None,
            Damage::Part(r) => Some(r),
            Damage::Clean => Some(Region::EMPTY),
        }
    }

    /// A copy taken with `take_damage` reached no target (no Surface, or an unreadable buffer):
    /// what it changed was shown nowhere, so the next copy is of the whole buffer.
    pub fn damage_lost(&mut self) {
        self.damage = Damage::Full;
    }

    /// A copy taken with `take_damage` did not reach the screen (no buffer was free): it runs
    /// again on the next shown tick with that damage.
    pub fn retry(&mut self, damage: Option<Region>) {
        self.dirty = self.held.current().is_some();
        self.damage = self.damage.add(damage);
        // The read was already judged fresh and recorded: the next one must not take it for stale.
        self.retried = self.dirty;
    }

    /// `commit_buffer` with the commit's time.
    pub fn commit_buffer_at(&mut self, buffer: B, now: Instant) {
        self.commit_at(buffer, now, false, None);
    }

    /// A commit whose acquire fence has signalled takes effect: its copy is final, no settle.
    pub fn commit_final_at(&mut self, buffer: B, now: Instant) {
        self.commit_at(buffer, now, true, None);
    }

    /// The last tick's copy was of a final buffer: post it without a content hash.
    pub fn copied_final(&self) -> bool {
        self.copied_final
    }

    fn commit_at(&mut self, buffer: B, now: Instant, last: bool, damage: Option<Region>) {
        let read_back = std::mem::take(&mut self.read_back);
        self.damage = self.damage.add(damage.filter(|_| !read_back));
        self.retried = false;
        self.held_final = last;
        self.committed = Some(now);
        let owed = !std::mem::take(&mut self.given_back);
        self.releases.extend(self.held.attach(buffer).filter(|_| owed));
        self.dirty = true;
        self.settle.active = false;
        self.held_back = false;
        self.overdue = false;
    }

    /// Until when the held buffer, a dmabuf, may still be written; None when its fence had
    /// signalled before it took effect.
    pub fn settles_at(&self) -> Option<Instant> {
        self.committed.filter(|_| !self.held_final).map(|c| c + SETTLE_WINDOW)
    }

    /// How long before `now` the held buffer was committed; None when nothing was committed.
    pub fn commit_age(&self, now: Instant) -> Option<Duration> {
        self.committed.map(|c| now.saturating_duration_since(c))
    }

    /// The client attached no buffer: the window is unmapped. The held buffer waits for the tick.
    pub fn remove_buffer(&mut self) {
        let owed = !std::mem::take(&mut self.given_back);
        self.releases.extend(self.held.remove().filter(|_| owed));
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
        self.damage = Damage::Full;
        self.part_changed()
    }

    /// Another surface of the window's view changed (a subsurface, a popup): the view is drawn
    /// again on the next shown tick. The held buffer's own damage stays as it is; what the others
    /// changed is `TreeDamage`'s to say.
    pub fn part_changed(&mut self) -> bool {
        self.dirty = self.held.current().is_some();
        self.forced = self.dirty;
        self.dirty
    }

    /// The held buffer's pixels are copied and it is a shm one: the client may have it back now.
    /// True when the caller must release it (once per commit). It is still held for repaints.
    pub fn give_back(&mut self) -> bool {
        if self.dirty || self.given_back || self.held.current().is_none() {
            return false;
        }
        self.given_back = true;
        true
    }

    /// The held buffer was released already (`give_back`).
    pub fn given_back(&self) -> bool {
        self.given_back
    }

    /// The client destroyed `buffer`: it can no longer be read or released. One it was given back
    /// first stays the window's picture (its memory is mapped for as long as it is held).
    pub fn forget(&mut self, buffer: &B) {
        if !self.given_back {
            self.held.forget(buffer);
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
        self.copied_final = false;
        let copy = if shown && self.dirty {
            self.dirty = false;
            self.read_back |= self.given_back;
            self.copied_final = self.held_final;
            self.held.current().cloned()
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
        let owed = !std::mem::take(&mut self.given_back);
        releases.extend(self.held.remove().filter(|_| owed));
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

    /// What a tick of a shown window lets go.
    fn released(p: &mut Paced<u32, ()>) -> Vec<u32> {
        let (mut releases, mut frames) = (Vec::new(), Vec::new());
        p.tick(true, false, &mut releases, &mut frames);
        releases
    }

    #[test]
    fn a_given_back_buffer_is_released_once_and_still_repaints() {
        let mut p: Paced<u32, ()> = Paced::new();
        p.commit_buffer(1);
        assert!(!p.give_back(), "not copied yet");
        assert_eq!(released(&mut p), vec![]);
        assert!(p.give_back());
        assert!(!p.give_back());
        assert!(p.repaint());
        assert_eq!(p.tick(true, false, &mut Vec::new(), &mut Vec::new()), Some(1));
        assert!(!p.give_back(), "a repaint owes no second release");
        // The next buffer takes its place without another release of it.
        p.commit_buffer(2);
        assert_eq!(released(&mut p), vec![]);
        // The same buffer again is a new commit: it goes back again.
        assert!(p.give_back());
        p.commit_buffer(2);
        assert_eq!(released(&mut p), vec![]);
        assert!(p.give_back());
        let mut rest = Vec::new();
        p.take_all(&mut rest, &mut Vec::new());
        assert_eq!(rest, vec![]);
        // One that was never given back is released when it is replaced or removed.
        p.commit_buffer(3);
        p.commit_buffer(4);
        p.remove_buffer();
        assert_eq!(released(&mut p), vec![3, 4]);
    }

    #[test]
    fn a_picture_read_after_it_went_back_makes_the_next_copy_whole() {
        let part = || Some((0, 0, 4, 4).into());
        let mut p: Paced<u32, ()> = Paced::new();
        p.commit_buffer(1);
        released(&mut p);
        p.take_damage();
        p.give_back();
        p.commit_damaged(1, part());
        released(&mut p);
        assert_eq!(p.take_damage(), part(), "nothing read it: only what changed");
        p.give_back();
        p.part_changed();
        released(&mut p);
        p.take_damage();
        p.commit_damaged(1, part());
        assert_eq!(p.take_damage(), None);
        // Once is enough.
        released(&mut p);
        p.commit_damaged(1, part());
        assert_eq!(p.take_damage(), part());
    }

    #[test]
    fn a_buffer_destroyed_after_it_went_back_stays_the_picture() {
        let mut p: Paced<u32, ()> = Paced::new();
        p.commit_buffer(1);
        released(&mut p);
        p.give_back();
        p.forget(&1);
        assert!(p.repaint());
        assert_eq!(p.current(), Some(&1));
        p.commit_buffer(2);
        assert_eq!(released(&mut p), vec![]);
        p.forget(&2);
        assert_eq!(p.current(), None, "destroyed before it went back: gone");
    }

    #[test]
    fn damage_adds_up_until_a_copy_takes_it() {
        let mut p: Paced<u32, ()> = Paced::new();
        // A new window copies everything first.
        p.commit_damaged(1, Some((0, 0, 4, 4).into()));
        assert_eq!(p.take_damage(), None);
        p.commit_damaged(2, Some((0, 0, 4, 4).into()));
        p.commit_damaged(3, Some((10, 10, 2, 2).into()));
        assert_eq!(p.take_damage(), Some((0, 0, 12, 12).into()));
        assert_eq!(p.take_damage(), Some(Region::EMPTY));
    }

    #[test]
    fn a_commit_or_repaint_that_cannot_say_makes_it_all() {
        let mut p: Paced<u32, ()> = Paced::new();
        p.commit_damaged(1, None);
        p.take_damage();
        p.commit_damaged(2, Some((1, 1, 1, 1).into()));
        p.commit_buffer(3);
        assert_eq!(p.take_damage(), None);
        p.commit_damaged(4, Some((1, 1, 1, 1).into()));
        p.repaint();
        assert_eq!(p.take_damage(), None);
    }

    #[test]
    fn a_retried_copy_keeps_its_damage_and_runs_again() {
        let mut p: Paced<u32, ()> = Paced::new();
        p.commit_damaged(1, None);
        p.take_damage();
        p.commit_damaged(2, Some((5, 5, 1, 1).into()));
        let (mut r, mut f) = (Vec::new(), Vec::new());
        assert_eq!(p.tick(true, false, &mut r, &mut f), Some(2));
        let d = p.take_damage();
        p.retry(d);
        assert_eq!(p.tick(true, false, &mut r, &mut f), Some(2));
        assert_eq!(p.take_damage(), Some((5, 5, 1, 1).into()));
    }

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
    fn a_final_commit_is_posted_without_a_settle_and_an_unfinal_one_keeps_it() {
        let mut p: Paced<u32, u32> = Paced::new();
        let t0 = Instant::now();
        p.commit_final_at(1, t0);
        assert_eq!(tick(&mut p, true, false).0, Some(1));
        assert!(p.copied_final());
        assert!(p.first_read(None));
        assert_eq!(p.settle_due(true, t0), None);
        p.commit_buffer_at(2, t0);
        assert_eq!(tick(&mut p, true, false).0, Some(2));
        assert!(!p.copied_final());
        // Nothing copied: not final either.
        assert_eq!(tick(&mut p, true, false).0, None);
        assert!(!p.copied_final());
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
    fn a_changed_part_draws_the_view_again_and_leaves_the_held_buffers_damage_alone() {
        let mut p: Paced<u32, u32> = Paced::new();
        assert!(!p.part_changed());
        p.commit_buffer(1);
        tick(&mut p, true, false);
        p.take_damage();
        assert!(p.part_changed());
        assert_eq!(tick(&mut p, true, false).0, Some(1));
        assert_eq!(p.take_damage(), Some(Region::EMPTY));
        p.commit_damaged(2, Some((1, 2, 3, 4).into()));
        assert!(p.part_changed());
        assert_eq!(p.take_damage(), Some((1, 2, 3, 4).into()));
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
    fn a_busy_retry_of_a_dmabuf_frame_posts_on_the_next_tick() {
        let t0 = Instant::now();
        let mut p: Paced<u32, u32> = Paced::new();
        assert!(commit_and_first(&mut p, 1, t0, 10));
        // Every layer buffer was busy: the read already recorded, the copy is asked for again.
        p.retry(None);
        assert_eq!(tick(&mut p, true, false).0, Some(1));
        assert!(p.first_read(Some(10)));
    }

    #[test]
    fn a_busy_retry_does_not_force_a_newer_unwritten_commit() {
        let t0 = Instant::now();
        let mut p: Paced<u32, u32> = Paced::new();
        assert!(commit_and_first(&mut p, 1, t0, 10));
        assert!(commit_and_first(&mut p, 2, t0, 20));
        assert!(commit_and_first(&mut p, 1, t0, 11));
        // Buffer 1's copy found no free layer buffer; before the retry the client commits 2 again,
        // which its GPU has not written yet: it still holds what it last posted.
        p.retry(None);
        p.commit_buffer_at(2, t0);
        assert_eq!(tick(&mut p, true, false).0, Some(2));
        assert!(!p.first_read(Some(20)));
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
