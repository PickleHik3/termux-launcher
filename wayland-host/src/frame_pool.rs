//! The rules of a window's own buffers on its layer: which buffer the next frame goes into, and
//! which part of it has to be copied.
//!
//! The compositor owns a few buffers per layer and writes each frame into one the display has let
//! go. A buffer keeps what was last written into it, so a frame only copies what changed since
//! that buffer last held the window: the frame's own damage plus every damage the other buffers
//! took since, each kept as a `Region`: a buffer missed several frames, and what changed in one of
//! them can lie far from what changed in the next.

use crate::region::Region;

/// Buffers per layer: one on screen, one queued, one being written, and one more because the
/// display hands a buffer back more than one frame after the next one replaced it (measured on
/// pong at 120 Hz: three ran dry).
pub const SLOTS: usize = 4;

/// What each buffer of one size is missing, and which one shows.
#[derive(Debug, Clone)]
pub struct FramePool {
    size: (i32, i32),
    /// Per buffer: what it lacks against the newest frame. A buffer never written lacks it all.
    stale: [Region; SLOTS],
    shown: Option<usize>,
}

impl FramePool {
    /// A pool of `size` buffers, none written yet.
    pub fn new(size: (i32, i32)) -> FramePool {
        FramePool { size, stale: [(0, 0, size.0, size.1).into(); SLOTS], shown: None }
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
            .min_by_key(|&i| (self.stale[i].area(), i))
    }

    /// Records a frame written into buffer `slot` with `damage` (the whole buffer when None, or
    /// when the frame cannot say): every other buffer now lacks it too, and `slot` becomes the
    /// one shown. Returns the part to copy into `slot`, clipped to the buffer.
    pub fn write(&mut self, slot: usize, damage: Option<Region>) -> Region {
        let damage = damage.map_or((0, 0, self.size.0, self.size.1).into(), |d| d.clip(self.size));
        let mut copy = std::mem::replace(&mut self.stale[slot], Region::EMPTY);
        copy.add_all(&damage);
        for (_, s) in self.stale.iter_mut().enumerate().filter(|&(i, _)| i != slot) {
            s.add_all(&damage);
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
        self.stale = [(0, 0, self.size.0, self.size.1).into(); SLOTS];
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::geometry::Rect;

    /// What `write` copies for `damage`, as rectangles.
    fn write(p: &mut FramePool, slot: usize, damage: Option<Rect>) -> Vec<Rect> {
        p.write(slot, damage.map(Region::from)).rects().to_vec()
    }

    const ALL_FREE: [bool; SLOTS] = [true; SLOTS];

    /// A pool whose every buffer holds the newest frame.
    fn settled(size: (i32, i32)) -> FramePool {
        let mut p = FramePool::new(size);
        for i in 0..SLOTS {
            write(&mut p, i, None);
        }
        for i in 0..SLOTS {
            write(&mut p, i, Some((0, 0, 0, 0)));
        }
        p
    }

    #[test]
    fn leaving_hands_back_the_shown_buffer_and_the_next_frame_copies_everything() {
        let mut p = settled((100, 50));
        let shown = p.pick(ALL_FREE).unwrap();
        write(&mut p, shown, Some((0, 0, 10, 10)));
        assert_eq!(p.leave(), Some(shown));
        assert_eq!(p.leave(), None);
        let slot = p.pick(ALL_FREE).unwrap();
        assert_eq!(write(&mut p, slot, Some((0, 0, 1, 1))), [(0, 0, 100, 50)]);
    }

    #[test]
    fn a_fresh_buffer_copies_the_whole_frame_whatever_the_damage() {
        let mut p = FramePool::new((100, 50));
        let slot = p.pick(ALL_FREE).unwrap();
        assert_eq!(write(&mut p, slot, Some((10, 10, 5, 5))), [(0, 0, 100, 50)]);
    }

    #[test]
    fn a_buffer_written_before_copies_only_what_changed_since() {
        let (w, h) = (1080, 2400);
        let mut p = settled((w, h));
        // A desktop's clock ticks in the top corner; that frame goes into buffer 0.
        let clock = (900, 0, 150, 40);
        assert_eq!(write(&mut p, 0, Some(clock)), [clock]);
        // Its caret blinks far below: buffer 1 lacks both, and nothing between them.
        let caret = (60, 2200, 4, 44);
        assert_eq!(write(&mut p, 1, Some(caret)), [clock, caret]);
        // Buffer 0 now lacks only the caret.
        assert_eq!(write(&mut p, 0, Some(caret)), [caret]);
    }

    #[test]
    fn pick_skips_the_shown_and_busy_buffers_and_prefers_the_least_stale() {
        let mut p = settled((100, 100));
        write(&mut p, 2, Some((0, 0, 50, 50)));
        write(&mut p, 0, Some((0, 0, 1, 1)));
        // 0 shows; 1 and 3 lack both damages (50x50), 2 lacks only the 1x1.
        assert_eq!(p.pick(ALL_FREE), Some(2));
        assert_eq!(p.pick([true, true, false, true]), Some(1));
        assert_eq!(p.pick([true, false, false, false]), None);
    }

    #[test]
    fn damage_outside_the_buffer_is_clipped_and_none_means_everything() {
        let mut p = settled((20, 20));
        assert_eq!(write(&mut p, 1, Some((15, 15, 100, 100))), [(15, 15, 5, 5)]);
        assert_eq!(write(&mut p, 1, Some((-5, -5, 2, 2))), []);
        assert_eq!(write(&mut p, 1, None), [(0, 0, 20, 20)]);
    }

    #[test]
    fn invalidate_makes_every_buffer_copy_the_whole_frame() {
        let mut p = settled((30, 30));
        p.invalidate();
        assert_eq!(write(&mut p, 3, Some((0, 0, 1, 1))), [(0, 0, 30, 30)]);
    }
}
