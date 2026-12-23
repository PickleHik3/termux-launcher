//! A small picture of the one window the launcher follows, for the launcher's keyboard: it takes
//! its colours from what the window shows.
//!
//! The launcher names the window when it takes the focus and says whether to keep following it
//! (the keyboard is up). The picture is read when asked, then only after the window posted a new
//! frame and drew no other for [`QUIET`], at most once every [`GAP`], and is told only when it
//! differs from the last one told. So a window nobody types into costs nothing, a still one costs
//! nothing more, and one that animates costs one small read a second.

use std::time::{Duration, Instant};

/// At most this many pixels on the longer side: enough to tell which colours fill the window.
pub const EDGE: i32 = 64;

/// The least time between two reads of a window that keeps changing.
pub const GAP: Duration = Duration::from_secs(1);

/// How long a window draws nothing before it is read: a desktop that resizes shows a black frame
/// on the way, which is not what it looks like.
pub const QUIET: Duration = Duration::from_millis(400);

/// The picture's size for a window of `canvas` pixels: its shape within [`EDGE`], never larger
/// than the window. None when the window is empty.
pub fn size(canvas: (i32, i32)) -> Option<(i32, i32)> {
    let (w, h) = canvas;
    if w <= 0 || h <= 0 {
        return None;
    }
    let long = w.max(h) as i64;
    if long <= EDGE as i64 {
        return Some((w, h));
    }
    let cut = |v: i32| ((v as i64 * EDGE as i64 + long / 2) / long).max(1) as i32;
    Some((cut(w), cut(h)))
}

/// The picture of a window whose buffers cannot be read: the launcher then waits for no other.
pub fn unreadable() -> ((i32, i32), Vec<i32>) {
    ((0, 0), Vec::new())
}

/// RGBA bytes as Android's `0xAARRGGBB` ints.
pub fn argb(rgba: &[u8]) -> Vec<i32> {
    rgba.chunks_exact(4).map(|p| i32::from_be_bytes([p[3], p[0], p[1], p[2]])).collect()
}

/// Which window is followed, and when its picture is read next.
#[derive(Debug, Default)]
pub struct Follow {
    /// 0 for none.
    id: i64,
    live: bool,
    /// Named, and not read yet.
    asked: bool,
    /// The first and the last frame posted since the last read.
    unread: Option<(Instant, Instant)>,
    read_at: Option<Instant>,
    told: Option<((i32, i32), Vec<i32>)>,
}

impl Follow {
    /// Follow window `id` (0 for none): one picture, and more as it changes while `live`. True
    /// when that window's last picture is told again: whoever asks may be a relaunched launcher
    /// that never heard it.
    pub fn set(&mut self, id: i64, live: bool) -> bool {
        let same = id == self.id;
        if !same {
            *self = Follow { id, asked: id != 0, ..Follow::default() };
        }
        self.live = live;
        same && self.told.is_some()
    }

    pub fn id(&self) -> i64 {
        self.id
    }

    /// Window `id` posted a frame.
    pub fn posted(&mut self, id: i64, now: Instant) {
        if id == self.id && id != 0 {
            let first = self.unread.map_or(now, |(first, _)| first);
            self.unread = Some((first, now));
        }
    }

    /// When to read next: at once for a window just named, else once its new frames settled (or
    /// kept coming for [`GAP`]), and no sooner than [`GAP`] after the last read. None while nothing
    /// new is wanted.
    pub fn due(&self, now: Instant) -> Option<Instant> {
        if self.asked {
            return Some(now);
        }
        let (first, last) = self.unread?;
        let settled = (last + QUIET).min(first + GAP);
        match self.read_at {
            None => Some(settled),
            Some(at) if self.live => Some(settled.max(at + GAP)),
            Some(_) => None,
        }
    }

    /// The picture was read (`pixels` None when the window had none to read: its next frame is
    /// awaited). True when it differs from the last one told.
    pub fn read(&mut self, now: Instant, picture: Option<((i32, i32), Vec<i32>)>) -> bool {
        self.asked = false;
        self.unread = None;
        let Some(picture) = picture else { return false };
        self.read_at = Some(now);
        if self.told.as_ref() == Some(&picture) {
            return false;
        }
        self.told = Some(picture);
        true
    }

    /// The picture last told, with its size.
    pub fn told(&self) -> Option<((i32, i32), &[i32])> {
        self.told.as_ref().map(|(size, pixels)| (*size, pixels.as_slice()))
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn picture(v: i32) -> Option<((i32, i32), Vec<i32>)> {
        Some(((1, 1), vec![v]))
    }

    #[test]
    fn the_picture_keeps_the_windows_shape_and_never_grows_it() {
        assert_eq!(size((1080, 2160)), Some((32, 64)));
        assert_eq!(size((2160, 1080)), Some((64, 32)));
        assert_eq!(size((40, 20)), Some((40, 20)));
        assert_eq!(size((4000, 3)), Some((64, 1)));
        assert_eq!(size((0, 10)), None);
    }

    #[test]
    fn red_stays_red_on_the_way_to_android() {
        assert_eq!(argb(&[0x11, 0x22, 0x33, 0xFF]), [0xFF11_2233_u32 as i32]);
    }

    #[test]
    fn a_window_that_keeps_drawing_is_read_once_a_gap_and_a_still_one_never_again() {
        let t = Instant::now();
        let mut f = Follow::default();
        f.set(7, true);
        assert_eq!(f.due(t), Some(t), "the first picture at once");
        assert!(f.read(t, picture(1)));
        assert_eq!(f.due(t), None, "still: nothing to read");
        f.posted(7, t);
        assert_eq!(f.due(t), Some(t + GAP));
        assert!(!f.read(t + GAP, picture(1)), "the same picture is not told again");
        for ms in (0..1200).step_by(16) {
            f.posted(7, t + GAP + Duration::from_millis(ms));
        }
        assert_eq!(f.due(t), Some(t + GAP * 2), "it never rests: read all the same");
        assert!(f.read(t + GAP * 2, picture(2)));
    }

    #[test]
    fn the_black_frame_of_a_resize_is_not_read() {
        let t = Instant::now();
        let mut f = Follow::default();
        f.set(7, true);
        f.read(t, picture(1));
        let black = t + GAP * 9;
        f.posted(7, black);
        assert_eq!(f.due(black), Some(black + QUIET));
        let drawn = black + QUIET / 2;
        f.posted(7, drawn);
        assert_eq!(f.due(drawn), Some(drawn + QUIET));
    }

    #[test]
    fn with_the_keyboard_down_only_the_first_picture_is_read() {
        let t = Instant::now();
        let mut f = Follow::default();
        f.set(7, false);
        assert!(f.read(t, picture(1)));
        f.posted(7, t);
        assert_eq!(f.due(t), None);
        f.set(7, true);
        assert_eq!(f.due(t), Some(t + GAP), "the keyboard came up: what changed meanwhile is read");
    }

    #[test]
    fn a_window_with_no_frame_yet_is_read_at_its_first() {
        let t = Instant::now();
        let mut f = Follow::default();
        f.set(7, false);
        assert!(!f.read(t, None));
        assert_eq!(f.due(t), None);
        f.posted(9, t);
        assert_eq!(f.due(t), None, "another window's frame is not its own");
        f.posted(7, t);
        assert_eq!(f.due(t), Some(t + QUIET));
    }

    #[test]
    fn a_relaunched_launcher_asking_again_is_told_what_is_known() {
        let mut f = Follow::default();
        assert!(!f.set(7, true), "nothing read yet");
        f.read(Instant::now(), picture(1));
        assert!(f.set(7, true));
        assert!(!f.set(8, true));
    }

    #[test]
    fn another_window_starts_afresh_and_none_ends_it() {
        let t = Instant::now();
        let mut f = Follow::default();
        f.set(7, true);
        f.read(t, picture(1));
        f.set(8, true);
        assert_eq!(f.due(t), Some(t));
        assert!(f.read(t, picture(1)), "the launcher has not heard of this window yet");
        f.set(0, true);
        f.posted(0, t);
        assert_eq!(f.due(t), None);
    }
}
