//! Which frame a view's buffer still holds, so a frame draws only what that buffer lacks.
//!
//! A view's Surface hands out a few buffers in turn, each with the pixels it was last given. The
//! platform's own partial lock does not use that: it copies the rest of the frame back from the
//! buffer on screen, all of it every time (a 4x44 caret in a 1038x1798 window took 5.4 ms on pong,
//! as long as the whole frame). So the whole buffer is locked, which copies nothing, and each
//! frame leaves its number in the buffer, in the row padding past the picture's right edge where
//! nothing reads. A buffer that brings a number back lacks the frames since; one without (new
//! memory, someone else's, no padding) is drawn whole.

use crate::region::Region;

/// Frames whose damage is kept. A Surface has three or four buffers; an older one is drawn whole.
const KEPT: u32 = 8;
/// The mark (this window's number, the frame's), two pixels long.
const MARK: usize = 8;

pub struct BufferAges {
    window: u32,
    frame: u32,
    damage: [Region; KEPT as usize],
}

impl BufferAges {
    /// `window` is a random number, so another window's marks (or an earlier process's) in a
    /// buffer are not taken for this one's.
    pub fn new(window: u32) -> BufferAges {
        BufferAges { window, frame: 0, damage: [Region::EMPTY; KEPT as usize] }
    }

    /// The next frame goes into `buffer`, whose rows of `stride` bytes hold a `size` picture.
    /// `damage` is what changed since the last frame (None: all of it). Marks the buffer and
    /// returns the part to draw into it.
    pub fn next(&mut self, buffer: &mut [u8], stride: usize, size: (i32, i32), damage: Option<Region>) -> Region {
        let size = (size.0.max(0), size.1.max(0));
        let all = Region::from((0, 0, size.0, size.1));
        self.frame = self.frame.wrapping_add(1);
        self.damage[(self.frame % KEPT) as usize] = damage.map_or(all, |d| d.clip(size));
        let end = size.0 as usize * 4;
        if stride < end + MARK {
            return all;
        }
        let Some(mark) = buffer.get_mut(end..end + MARK) else { return all };
        let (window, frame) = mark.split_at_mut(4);
        let held = (*window == self.window.to_le_bytes()).then(|| u32::from_le_bytes([frame[0], frame[1], frame[2], frame[3]]));
        window.copy_from_slice(&self.window.to_le_bytes());
        frame.copy_from_slice(&self.frame.to_le_bytes());
        match held.map(|h| self.frame.wrapping_sub(h)) {
            Some(age @ 1..KEPT) => (0..age).fold(Region::EMPTY, |mut lacks, back| {
                lacks.add_all(&self.damage[(self.frame.wrapping_sub(back) % KEPT) as usize]);
                lacks
            }),
            _ => all,
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::geometry::Rect;

    const SIZE: (i32, i32) = (20, 10);
    const STRIDE: usize = 32 * 4;
    const ALL: Rect = (0, 0, 20, 10);

    /// What `next` draws for `damage`, as the one rectangle around it.
    fn next(ages: &mut BufferAges, buffer: &mut [u8], stride: usize, size: (i32, i32), damage: Option<Rect>) -> Rect {
        ages.next(buffer, stride, size, damage.map(Region::from)).bounds()
    }

    fn buffer() -> Vec<u8> {
        vec![0; STRIDE * SIZE.1 as usize]
    }

    #[test]
    fn a_buffer_that_comes_back_is_drawn_where_it_lacks_the_frames_since() {
        let mut ages = BufferAges::new(7);
        let mut b = [buffer(), buffer(), buffer()];
        for b in &mut b {
            assert_eq!(next(&mut ages, b, STRIDE, SIZE, None), ALL);
        }
        // Buffer 0 lacks the two whole frames after its own, then only small ones.
        assert_eq!(next(&mut ages, &mut b[0], STRIDE, SIZE, Some((1, 1, 2, 2))), ALL);
        assert_eq!(next(&mut ages, &mut b[1], STRIDE, SIZE, Some((4, 1, 2, 2))), ALL);
        assert_eq!(next(&mut ages, &mut b[2], STRIDE, SIZE, Some((1, 5, 2, 2))), (1, 1, 5, 6));
        assert_eq!(next(&mut ages, &mut b[0], STRIDE, SIZE, Some((0, 0, 0, 0))), (1, 1, 5, 6));
        assert_eq!(next(&mut ages, &mut b[0], STRIDE, SIZE, Some((9, 9, 50, 50))), (9, 9, 11, 1));
    }

    #[test]
    fn a_buffer_nobody_marked_or_too_old_is_drawn_whole() {
        let small = Some((1, 1, 1, 1));
        let mut ages = BufferAges::new(7);
        let mut b = buffer();
        next(&mut ages, &mut b, STRIDE, SIZE, None);
        assert_eq!(next(&mut ages, &mut b, STRIDE, SIZE, small), (1, 1, 1, 1));
        assert_eq!(next(&mut ages, &mut buffer(), STRIDE, SIZE, small), ALL);
        // Another window's mark.
        assert_eq!(next(&mut BufferAges::new(8), &mut b, STRIDE, SIZE, small), ALL);
        let mut old = buffer();
        next(&mut ages, &mut old, STRIDE, SIZE, small);
        for _ in 0..KEPT {
            next(&mut ages, &mut b, STRIDE, SIZE, small);
        }
        assert_eq!(next(&mut ages, &mut old, STRIDE, SIZE, small), ALL);
    }

    #[test]
    fn without_room_beside_the_picture_every_frame_is_whole() {
        let mut ages = BufferAges::new(7);
        let mut b = vec![0u8; 21 * 4 * 10];
        assert_eq!(next(&mut ages, &mut b, 21 * 4, SIZE, None), ALL);
        assert_eq!(next(&mut ages, &mut b, 21 * 4, SIZE, Some((1, 1, 1, 1))), ALL);
        assert!(b.iter().all(|&v| v == 0), "nothing is written where the picture may be");
    }

    #[test]
    fn the_pictures_pixels_are_never_marked() {
        let mut ages = BufferAges::new(u32::MAX);
        let mut b = buffer();
        next(&mut ages, &mut b, STRIDE, SIZE, None);
        for row in b.chunks(STRIDE) {
            assert!(row[..SIZE.0 as usize * 4].iter().all(|&v| v == 0));
        }
    }
}
