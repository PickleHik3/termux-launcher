//! The rules of a window's own buffers on its layer: which buffer the next frame goes into, and
//! which part of it has to be copied.
//!
//! The compositor owns a few buffers per layer and writes each frame into one the display has let
//! go. A buffer keeps what was last written into it, so a frame only copies what changed since
//! that buffer last held the window: the frame's own damage plus every damage the other buffers
//! took since. Damage is kept as one bounding rectangle per buffer, the shape a lock takes.

use crate::geometry::Rect;

/// Buffers per layer: one on screen, one queued, one being written, and one more because the
/// display hands a buffer back more than one frame after the next one replaced it (measured on
/// pong at 120 Hz: three ran dry).
pub const SLOTS: usize = 4;

/// The smallest rectangle holding both; an empty rectangle adds nothing.
pub fn union(a: Rect, b: Rect) -> Rect {
    if a.2 <= 0 || a.3 <= 0 {
        return b;
    }
    if b.2 <= 0 || b.3 <= 0 {
        return a;
    }
    let x0 = a.0.min(b.0);
    let y0 = a.1.min(b.1);
    let x1 = (a.0 + a.2).max(b.0 + b.2);
    let y1 = (a.1 + a.3).max(b.1 + b.3);
    (x0, y0, x1 - x0, y1 - y0)
}

/// `r` clipped to a `size` buffer; empty (zero size) when it falls outside.
pub fn clip(r: Rect, size: (i32, i32)) -> Rect {
    let x0 = r.0.clamp(0, size.0);
    let y0 = r.1.clamp(0, size.1);
    let x1 = (r.0.saturating_add(r.2)).clamp(0, size.0);
    let y1 = (r.1.saturating_add(r.3)).clamp(0, size.1);
    if x1 <= x0 || y1 <= y0 {
        (0, 0, 0, 0)
    } else {
        (x0, y0, x1 - x0, y1 - y0)
    }
}

/// What each buffer of one size is missing, and which one shows.
#[derive(Debug, Clone)]
pub struct FramePool {
    size: (i32, i32),
    /// Per buffer: what it lacks against the newest frame. A buffer never written lacks it all.
    stale: [Rect; SLOTS],
    shown: Option<usize>,
}

impl FramePool {
    /// A pool of `size` buffers, none written yet.
    pub fn new(size: (i32, i32)) -> FramePool {
        let all = (0, 0, size.0, size.1);
        FramePool { size, stale: [all; SLOTS], shown: None }
    }

    pub fn size(&self) -> (i32, i32) {
        self.size
    }

    /// The buffer on screen, None before the first frame.
    pub fn shown(&self) -> Option<usize> {
        self.shown
    }

    /// The buffer for the next frame among those the display has let go (`free`), never the one
    /// on screen: the one with the least to copy, the lowest on a tie. None when none is free.
    pub fn pick(&self, free: [bool; SLOTS]) -> Option<usize> {
        (0..SLOTS)
            .filter(|&i| free[i] && Some(i) != self.shown)
            .min_by_key(|&i| (self.stale[i].2 as i64 * self.stale[i].3 as i64, i))
    }

    /// Records a frame written into buffer `slot` with `damage` (the whole buffer when None, or
    /// when the frame cannot say): every other buffer now lacks it too, and `slot` becomes the
    /// one shown. Returns the part to copy into `slot`, clipped to the buffer.
    pub fn write(&mut self, slot: usize, damage: Option<Rect>) -> Rect {
        let all = (0, 0, self.size.0, self.size.1);
        let damage = damage.map_or(all, |d| clip(d, self.size));
        let copy = clip(union(self.stale[slot], damage), self.size);
        for (i, s) in self.stale.iter_mut().enumerate() {
            *s = if i == slot { (0, 0, 0, 0) } else { union(*s, damage) };
        }
        self.shown = Some(slot);
        copy
    }

    /// Something other than these buffers goes on screen: returns the buffer that was shown (the
    /// display lets it go with the replacing transaction) and makes every buffer lack the whole
    /// frame, since the window changed without them.
    pub fn leave(&mut self) -> Option<usize> {
        self.invalidate();
        self.shown.take()
    }

    /// Every buffer lacks the whole frame again (its pixels were lost or the source changed in a
    /// way damage does not say).
    pub fn invalidate(&mut self) {
        self.stale = [(0, 0, self.size.0, self.size.1); SLOTS];
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const ALL_FREE: [bool; SLOTS] = [true; SLOTS];

    /// A pool whose every buffer holds the newest frame.
    fn settled(size: (i32, i32)) -> FramePool {
        let mut p = FramePool::new(size);
        for i in 0..SLOTS {
            p.write(i, None);
        }
        for i in 0..SLOTS {
            p.write(i, Some((0, 0, 0, 0)));
        }
        p
    }

    #[test]
    fn leaving_hands_back_the_shown_buffer_and_the_next_frame_copies_everything() {
        let mut p = settled((100, 50));
        let shown = p.pick(ALL_FREE).unwrap();
        p.write(shown, Some((0, 0, 10, 10)));
        assert_eq!(p.leave(), Some(shown));
        assert_eq!(p.leave(), None);
        let slot = p.pick(ALL_FREE).unwrap();
        assert_eq!(p.write(slot, Some((0, 0, 1, 1))), (0, 0, 100, 50));
    }

    #[test]
    fn a_fresh_buffer_copies_the_whole_frame_whatever_the_damage() {
        let mut p = FramePool::new((100, 50));
        let slot = p.pick(ALL_FREE).unwrap();
        assert_eq!(p.write(slot, Some((10, 10, 5, 5))), (0, 0, 100, 50));
    }

    #[test]
    fn a_buffer_written_before_copies_only_what_changed_since() {
        let mut p = settled((100, 100));
        // Frame A damages a 10x10 corner into buffer 0.
        assert_eq!(p.write(0, Some((0, 0, 10, 10))), (0, 0, 10, 10));
        // Frame B damages the opposite corner into buffer 1: buffer 1 lacks A's damage too.
        assert_eq!(p.write(1, Some((90, 90, 10, 10))), (0, 0, 100, 100));
        // Buffer 0 now lacks only B's corner plus its own new damage.
        assert_eq!(p.write(0, Some((90, 90, 10, 10))), (90, 90, 10, 10));
    }

    #[test]
    fn pick_skips_the_shown_and_busy_buffers_and_prefers_the_least_stale() {
        let mut p = settled((100, 100));
        p.write(2, Some((0, 0, 50, 50)));
        p.write(0, Some((0, 0, 1, 1)));
        // 0 shows; 1 and 3 lack both damages (50x50), 2 lacks only the 1x1.
        assert_eq!(p.pick(ALL_FREE), Some(2));
        assert_eq!(p.pick([true, true, false, true]), Some(1));
        assert_eq!(p.pick([true, false, false, false]), None);
    }

    #[test]
    fn damage_outside_the_buffer_is_clipped_and_none_means_everything() {
        let mut p = settled((20, 20));
        assert_eq!(p.write(1, Some((15, 15, 100, 100))), (15, 15, 5, 5));
        assert_eq!(p.write(1, Some((-5, -5, 2, 2))), (0, 0, 0, 0));
        assert_eq!(p.write(1, None), (0, 0, 20, 20));
    }

    #[test]
    fn invalidate_makes_every_buffer_copy_the_whole_frame() {
        let mut p = settled((30, 30));
        p.invalidate();
        assert_eq!(p.write(3, Some((0, 0, 1, 1))), (0, 0, 30, 30));
    }

    #[test]
    fn union_and_clip_rules() {
        assert_eq!(union((0, 0, 0, 0), (1, 2, 3, 4)), (1, 2, 3, 4));
        assert_eq!(union((0, 0, 2, 2), (4, 4, 2, 2)), (0, 0, 6, 6));
        assert_eq!(clip((-1, -1, 5, 5), (3, 3)), (0, 0, 3, 3));
    }
}
