//! A window's commits that came with an acquire fence and are still being drawn.
//!
//! A fenced commit does not take effect when it arrives: it waits here, with the state that goes
//! with its buffer (size, scale, geometry), until its fence has signalled. Then the newest
//! finished one takes effect (`Paced::commit_final_at`) and every older one, finished or not, goes
//! back to the client unshown. So the window always shows a finished frame with its own state, and
//! a client with several frames in flight whose GPU runs behind its commits still gets each
//! finished frame on screen.
//!
//! Generic over the buffer, the fence and the deferred state so the rules are testable without a
//! Wayland connection.

use std::collections::VecDeque;
use std::time::Instant;

/// At most this many commits wait; past it the oldest goes back unshown. A Vulkan swapchain has
/// 2 to 4 images, so a client never has more in flight than this.
pub const MAX_IN_FLIGHT: usize = 8;

struct Entry<B, S, D> {
    buffer: B,
    fence: S,
    state: D,
    committed: Instant,
}

pub struct InFlight<B, S, D> {
    entries: VecDeque<Entry<B, S, D>>,
}

/// The commit that takes effect now.
pub struct Ready<B, D> {
    pub buffer: B,
    pub state: D,
    pub committed: Instant,
}

impl<B: PartialEq + Clone, S, D> InFlight<B, S, D> {
    pub fn new() -> InFlight<B, S, D> {
        InFlight { entries: VecDeque::new() }
    }

    pub fn is_empty(&self) -> bool {
        self.entries.is_empty()
    }

    /// A fenced commit arrived. Returns the buffer of the oldest one when too many wait.
    pub fn push(&mut self, buffer: B, fence: S, state: D, committed: Instant) -> Option<B> {
        self.entries.push_back(Entry { buffer, fence, state, committed });
        if self.entries.len() > MAX_IN_FLIGHT {
            let old = self.entries.pop_front()?;
            return (!self.holds(&old.buffer)).then_some(old.buffer);
        }
        None
    }

    /// The newest commit whose fence has signalled, taken out with every older one. The older
    /// ones' buffers go to `unshown`, except one still waiting in a newer commit or the ready one.
    pub fn take_ready(&mut self, signalled: impl Fn(&S) -> bool, unshown: &mut Vec<B>) -> Option<Ready<B, D>> {
        let newest = self.entries.iter().rposition(|e| signalled(&e.fence))?;
        let older: Vec<Entry<B, S, D>> = self.entries.drain(..newest).collect();
        let ready = self.entries.pop_front()?;
        for e in older {
            if e.buffer != ready.buffer && !self.holds(&e.buffer) && !unshown.contains(&e.buffer) {
                unshown.push(e.buffer);
            }
        }
        Some(Ready { buffer: ready.buffer, state: ready.state, committed: ready.committed })
    }

    /// Everything waiting goes back unshown (an unfenced commit replaced it, or the window goes).
    pub fn drain(&mut self, unshown: &mut Vec<B>) {
        for e in self.entries.drain(..) {
            if !unshown.contains(&e.buffer) {
                unshown.push(e.buffer);
            }
        }
    }

    /// A commit with no new buffer keeps the newest committed one, which may still be waiting:
    /// its state goes with that one (`f` gets its buffer). False when nothing waits, so the state
    /// applies now.
    pub fn fold_into_newest(&mut self, f: impl FnOnce(&B, &mut D)) -> bool {
        match self.entries.back_mut() {
            Some(e) => {
                f(&e.buffer, &mut e.state);
                true
            }
            None => false,
        }
    }

    pub fn holds(&self, buffer: &B) -> bool {
        self.entries.iter().any(|e| e.buffer == *buffer)
    }

    /// The client destroyed `buffer`: its commits can no longer be shown.
    pub fn forget(&mut self, buffer: &B) {
        self.entries.retain(|e| e.buffer != *buffer);
    }
}

impl<B: PartialEq + Clone, S, D> Default for InFlight<B, S, D> {
    fn default() -> InFlight<B, S, D> {
        InFlight::new()
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::cell::Cell;

    /// A fence is the frame number it finishes; `done` is the newest frame the GPU finished.
    fn ready(q: &mut InFlight<u32, u32, &'static str>, done: u32) -> (Option<(u32, &'static str)>, Vec<u32>) {
        let mut unshown = Vec::new();
        let r = q.take_ready(|f| *f <= done, &mut unshown).map(|r| (r.buffer, r.state));
        (r, unshown)
    }

    #[test]
    fn a_commit_takes_effect_only_once_its_fence_has_signalled() {
        let mut q = InFlight::new();
        let t = Instant::now();
        assert_eq!(q.push(1, 1, "a", t), None);
        assert_eq!(ready(&mut q, 0), (None, vec![]));
        assert!(q.holds(&1));
        assert_eq!(ready(&mut q, 1), (Some((1, "a")), vec![]));
        assert!(q.is_empty());
    }

    /// The review's case: two frames in flight, each taking longer than a tick, so a frame is
    /// always replaced before it finishes. Each finished frame still takes effect.
    #[test]
    fn a_gpu_bound_client_with_two_frames_in_flight_still_shows_frames() {
        let mut q = InFlight::new();
        let t = Instant::now();
        let done = Cell::new(0u32);
        let mut shown = Vec::new();
        // Buffers cycle through a 3-image swapchain; frame n's fence is n.
        for n in 1..=12u32 {
            q.push(n % 3, n, "s", t);
            // The client commits n+1 before n finishes; the GPU finishes n-1 meanwhile.
            done.set(n.saturating_sub(1));
            let mut unshown = Vec::new();
            if let Some(r) = q.take_ready(|f| *f <= done.get(), &mut unshown) {
                shown.push(r.buffer);
            }
        }
        // Every frame but the last, still being drawn, reached the screen, in order.
        assert_eq!(shown, (1..=11u32).map(|n| n % 3).collect::<Vec<_>>());
    }

    #[test]
    fn the_newest_finished_commit_wins_and_older_ones_go_back_unshown() {
        let mut q = InFlight::new();
        let t = Instant::now();
        q.push(1, 1, "a", t);
        q.push(2, 2, "b", t);
        q.push(3, 3, "c", t);
        // 1 and 2 finished at once: 2 takes effect with its own state, 1 goes back, 3 waits.
        assert_eq!(ready(&mut q, 2), (Some((2, "b")), vec![1]));
        assert!(q.holds(&3) && !q.holds(&1));
    }

    #[test]
    fn a_buffer_committed_again_is_not_handed_back_while_a_newer_commit_holds_it() {
        let mut q = InFlight::new();
        let t = Instant::now();
        q.push(1, 1, "a", t);
        q.push(2, 2, "b", t);
        q.push(1, 3, "c", t);
        assert_eq!(ready(&mut q, 2), (Some((2, "b")), vec![]));
        assert!(q.holds(&1));
    }

    #[test]
    fn too_many_waiting_lets_the_oldest_go() {
        let mut q = InFlight::new();
        let t = Instant::now();
        for n in 0..MAX_IN_FLIGHT as u32 {
            assert_eq!(q.push(n, n, "x", t), None);
        }
        assert_eq!(q.push(100, 100, "x", t), Some(0));
    }

    #[test]
    fn a_commit_without_a_buffer_keeps_the_waiting_frames() {
        let mut q = InFlight::new();
        let t = Instant::now();
        assert!(!q.fold_into_newest(|_, d: &mut &'static str| *d = "x"));
        q.push(1, 1, "a", t);
        q.push(2, 2, "b", t);
        assert!(q.fold_into_newest(|b, d| {
            assert_eq!(*b, 2);
            *d = "b2";
        }));
        assert_eq!(ready(&mut q, 2), (Some((2, "b2")), vec![1]));
    }

    #[test]
    fn drain_and_forget() {
        let mut q = InFlight::new();
        let t = Instant::now();
        q.push(1, 1, "a", t);
        q.push(2, 2, "b", t);
        q.forget(&1);
        let mut unshown = Vec::new();
        q.drain(&mut unshown);
        assert_eq!(unshown, vec![2]);
        assert!(q.is_empty());
    }
}
