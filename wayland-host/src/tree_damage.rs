//! Which part of a composed view has to be drawn again.
//!
//! A window with subsurfaces, popups or menus is composed from all its surfaces' buffers. Between
//! two frames most of it stays as it was: a caret blinks beside an open menu, one menu row lights
//! up. This remembers what the last frame drew (each surface's buffer and where it landed) and
//! what the commits since changed, and answers with the region that holds every canvas pixel that
//! can differ. Anything it cannot tell is the whole canvas.
//!
//! A dmabuf with no fence can still be written after its commit (`paced::SETTLE_WINDOW`), so a
//! frame that drew one too early is mended by the next: such a surface is drawn whole until a
//! frame has drawn it after its window ended.

use std::time::Instant;

use crate::compose;
use crate::geometry::Rect;
use crate::region::{clip, Region};

/// One surface of the view, as a frame draws it.
#[derive(Clone, Debug)]
pub struct Drawn<S, B> {
    pub surface: S,
    pub buffer: B,
    /// The part of the buffer that shows, in buffer pixels.
    pub src: Rect,
    /// Where it lands, in canvas pixels; may be partly or wholly off the canvas.
    pub dst: Rect,
}

struct Commit<S> {
    surface: S,
    /// Buffer pixels; None for all of it.
    damage: Option<Region>,
}

pub struct TreeDamage<S, B> {
    canvas: (i32, i32),
    /// The last frame's surfaces, back to front; empty when the next frame is drawn whole.
    shown: Vec<Drawn<S, B>>,
    commits: Vec<Commit<S>>,
    /// The surfaces whose buffer may still be written, each until when. Kept apart from what was
    /// drawn, and past `forget`: a frame drawn whole reads such a buffer too early as well.
    settling: Vec<(S, Instant)>,
    /// The damage of a frame that did not reach the screen, in canvas pixels.
    owed: Region,
    /// The window's last frame was one of its whole view, however it was shown.
    entered: bool,
}

impl<S, B> Default for TreeDamage<S, B> {
    fn default() -> Self {
        TreeDamage { canvas: (0, 0), shown: Vec::new(), commits: Vec::new(), settling: Vec::new(), owed: Region::EMPTY, entered: false }
    }
}

impl<S: PartialEq + Clone, B: PartialEq> TreeDamage<S, B> {
    /// `surface` committed: `damage` is what changed in its buffer (buffer pixels, None for all of
    /// it).
    pub fn commit(&mut self, surface: &S, damage: Option<Region>) {
        if self.shown.is_empty() {
            return;
        }
        match self.commits.iter_mut().find(|c| c.surface == *surface) {
            Some(c) => {
                c.damage = c.damage.zip(damage).map(|(mut a, b)| {
                    a.add_all(&b);
                    a
                })
            }
            None => self.commits.push(Commit { surface: surface.clone(), damage }),
        }
    }

    /// The buffer `surface` shows may still be written until `until`.
    pub fn settle(&mut self, surface: &S, until: Instant) {
        match self.settling.iter_mut().find(|(s, _)| s == surface) {
            Some((_, at)) => *at = until.max(*at),
            None => self.settling.push((surface.clone(), until)),
        }
    }

    /// The next frame is drawn whole.
    pub fn forget(&mut self) {
        self.shown.clear();
        self.commits.clear();
        self.owed = Region::EMPTY;
    }

    /// This frame is one of the window's whole view, composed or not.
    pub fn enter(&mut self) {
        self.entered = true;
    }

    /// This frame is of the window's own buffer alone. True when the last one was of its whole
    /// view: that buffer's own damage does not say what lay over it.
    pub fn leave(&mut self) -> bool {
        self.forget();
        self.settling.clear();
        std::mem::take(&mut self.entered)
    }

    /// The frame whose damage `next` gave did not reach the screen: the next one adds it.
    pub fn owe(&mut self, damage: Option<Region>) {
        match damage {
            Some(d) => self.owed.add_all(&d),
            None => self.forget(),
        }
    }

    /// A frame of `layers` (back to front) is about to be drawn at `now`: the part of the canvas
    /// that can differ from the last one, None for all of it.
    pub fn next(&mut self, canvas: (i32, i32), layers: Vec<Drawn<S, B>>, now: Instant) -> Option<Region> {
        let known = self.canvas == canvas && self.same_stack(&layers);
        let mut damage = std::mem::replace(&mut self.owed, Region::EMPTY);
        // Cut to the canvas one by one: a surface far off it adds nothing.
        let mut add = |r: Rect| damage.add(clip(r, canvas));
        for s in &self.shown {
            if !layers.iter().any(|l| l.surface == s.surface) {
                add(s.dst);
            }
        }
        for l in &layers {
            let before = self.shown.iter().find(|s| s.surface == l.surface);
            let commit = self.commits.iter().find(|c| c.surface == l.surface);
            match (before, commit) {
                (None, _) => add(l.dst),
                (Some(b), _) if b.src != l.src || b.dst != l.dst => {
                    add(b.dst);
                    add(l.dst);
                }
                _ if self.settling.iter().any(|(s, _)| *s == l.surface) => add(l.dst),
                (Some(b), None) if b.buffer == l.buffer => {}
                (Some(_), Some(Commit { damage: Some(d), .. })) => d.rects().iter().for_each(|&r| add(compose::damage_on_canvas(r, l.src, l.dst))),
                (Some(_), _) => add(l.dst),
            }
        }
        // This frame draws every one of them; one drawn before its time ended is drawn again.
        self.settling.retain(|&(_, until)| now < until);
        self.shown = layers;
        self.canvas = canvas;
        self.commits.clear();
        known.then_some(damage)
    }

    /// Whether the surfaces in both frames lie in the same order, over the same bottom one.
    fn same_stack(&self, layers: &[Drawn<S, B>]) -> bool {
        let (Some(old), Some(new)) = (self.shown.first(), layers.first()) else { return false };
        if old.surface != new.surface {
            return false;
        }
        let mut from = 0;
        for l in layers {
            if let Some(at) = self.shown.iter().position(|s| s.surface == l.surface) {
                if at < from {
                    return false;
                }
                from = at;
            }
        }
        true
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::compose::Mode;
    use crate::pixels::ARGB;
    use std::time::Duration;

    const CANVAS: (i32, i32) = (100, 80);

    fn layer(surface: u32, buffer: u32, dst: Rect) -> Drawn<u32, u32> {
        Drawn { surface, buffer, src: (0, 0, dst.2, dst.3), dst }
    }

    /// A window (1) with an open menu (2), drawn once.
    fn window_and_menu(now: Instant) -> TreeDamage<u32, u32> {
        let mut t = TreeDamage::default();
        assert_eq!(t.next(CANVAS, both(10, 20), now), None);
        t
    }

    fn both(root: u32, menu: u32) -> Vec<Drawn<u32, u32>> {
        vec![layer(1, root, (0, 0, 100, 80)), layer(2, menu, (30, 20, 40, 50))]
    }

    #[test]
    fn a_caret_beside_an_open_menu_draws_the_caret_alone() {
        let now = Instant::now();
        let mut t = window_and_menu(now);
        t.commit(&1, Some((5, 6, 2, 10).into()));
        assert_eq!(t.next(CANVAS, both(11, 20), now), Some((5, 6, 2, 10).into()));
        // A menu row lights up: its rectangle where the menu lies.
        t.commit(&2, Some((0, 10, 40, 8).into()));
        assert_eq!(t.next(CANVAS, both(11, 21), now), Some((30, 30, 40, 8).into()));
        assert_eq!(t.next(CANVAS, both(11, 21), now), Some(Region::EMPTY));
    }

    #[test]
    fn a_menu_that_opens_moves_or_closes_draws_where_it_is_and_was() {
        let now = Instant::now();
        let root = || layer(1, 10, (0, 0, 100, 80));
        let mut t = TreeDamage::default();
        t.next(CANVAS, vec![root()], now);
        assert_eq!(t.next(CANVAS, vec![root(), layer(2, 20, (30, 20, 10, 10))], now), Some((30, 20, 10, 10).into()));
        assert_eq!(t.next(CANVAS, vec![root(), layer(2, 20, (50, 20, 10, 10))], now), Some((30, 20, 30, 10).into()));
        assert_eq!(t.next(CANVAS, vec![root()], now), Some((50, 20, 10, 10).into()));
        // One wholly off the canvas adds nothing.
        assert_eq!(t.next(CANVAS, vec![root(), layer(2, 20, (500, 500, 10, 10))], now), Some(Region::EMPTY));
    }

    #[test]
    fn what_cannot_be_told_is_drawn_whole() {
        let now = Instant::now();
        // Another canvas size, another order, another bottom surface.
        assert_eq!(window_and_menu(now).next((90, 80), both(10, 20), now), None);
        let swapped = |a: u32, b: u32| vec![layer(1, 10, (0, 0, 100, 80)), layer(a, a, (0, 0, 9, 9)), layer(b, b, (0, 0, 9, 9))];
        let mut t = TreeDamage::default();
        t.next(CANVAS, swapped(2, 3), now);
        assert_eq!(t.next(CANVAS, swapped(3, 2), now), None);
        assert_eq!(window_and_menu(now).next(CANVAS, vec![layer(2, 20, (30, 20, 40, 50))], now), None);
        // A commit without damage, and a new buffer nobody told about: that surface, whole.
        let mut t = window_and_menu(now);
        t.commit(&2, Some((0, 0, 1, 1).into()));
        t.commit(&2, None);
        assert_eq!(t.next(CANVAS, both(10, 21), now), Some((30, 20, 40, 50).into()));
        assert_eq!(t.next(CANVAS, both(10, 22), now), Some((30, 20, 40, 50).into()));
    }

    #[test]
    fn a_buffer_drawn_while_it_could_still_be_written_is_drawn_again() {
        let start = Instant::now();
        let ms = |n: u64| start + Duration::from_millis(n);
        let mut t = window_and_menu(start);
        t.commit(&2, Some((0, 0, 4, 4).into()));
        t.settle(&2, ms(60));
        // Drawn 8 ms after its commit: the client's GPU may not have finished it.
        assert_eq!(t.next(CANVAS, both(10, 21), ms(8)), Some((30, 20, 40, 50).into()));
        // The next frames, whatever they are for, draw it again until one comes after its window.
        assert_eq!(t.next(CANVAS, both(10, 21), ms(30)), Some((30, 20, 40, 50).into()));
        assert_eq!(t.next(CANVAS, both(10, 21), ms(70)), Some((30, 20, 40, 50).into()));
        assert_eq!(t.next(CANVAS, both(10, 21), ms(80)), Some(Region::EMPTY));
    }

    #[test]
    fn a_whole_frame_reads_such_a_buffer_too_early_as_well() {
        let start = Instant::now();
        let ms = |n: u64| start + Duration::from_millis(n);
        let menu = Some((30, 20, 40, 50).into());
        // The menu's first commit came before any frame of the tree.
        let mut t = TreeDamage::default();
        t.commit(&2, None);
        t.settle(&2, ms(60));
        assert_eq!(t.next(CANVAS, both(10, 20), ms(8)), None);
        t.commit(&1, Some((5, 6, 2, 10).into()));
        assert_eq!(t.next(CANVAS, both(11, 20), ms(30)), Some(Region::from_iter([(5, 6, 2, 10), (30, 20, 40, 50)])), "the caret and the menu");
        // The window cannot say what changed, or a frame found no free buffer: whole again.
        t.forget();
        let lost = t.next(CANVAS, both(12, 20), ms(40));
        assert_eq!(lost, None);
        t.owe(lost);
        assert_eq!(t.next(CANVAS, both(12, 20), ms(50)), None);
        assert_eq!(t.next(CANVAS, both(12, 20), ms(70)), menu);
        assert_eq!(t.next(CANVAS, both(12, 20), ms(80)), Some(Region::EMPTY));
    }

    #[test]
    fn a_later_commit_does_not_end_the_time_of_the_buffer_before_it() {
        let start = Instant::now();
        let ms = |n: u64| start + Duration::from_millis(n);
        let mut t = window_and_menu(start);
        t.commit(&2, Some((0, 0, 4, 4).into()));
        t.settle(&2, ms(60));
        // The same buffer, drawn into again.
        t.commit(&2, Some((0, 0, 1, 1).into()));
        assert_eq!(t.next(CANVAS, both(10, 20), ms(8)), Some((30, 20, 40, 50).into()));
        assert_eq!(t.next(CANVAS, both(10, 20), ms(30)), Some((30, 20, 40, 50).into()));
    }

    #[test]
    fn a_frame_that_never_reached_the_screen_is_added_to_the_next() {
        let now = Instant::now();
        let mut t = window_and_menu(now);
        t.commit(&1, Some((0, 0, 5, 5).into()));
        let lost = t.next(CANVAS, both(11, 20), now);
        t.owe(lost);
        t.commit(&1, Some((8, 8, 2, 2).into()));
        assert_eq!(t.next(CANVAS, both(12, 20), now), Some((0, 0, 10, 10).into()));
        t.owe(None);
        assert_eq!(t.next(CANVAS, both(12, 20), now), None);
    }

    #[test]
    fn the_first_frame_of_the_window_alone_is_drawn_whole() {
        let mut t = window_and_menu(Instant::now());
        t.enter();
        // Shown some other way meanwhile, as a lent buffer is.
        t.forget();
        assert!(t.leave());
        assert!(!t.leave());
    }

    /// Small numbers in a fixed order (xorshift), so a failure repeats.
    struct Dice(u32);

    impl Dice {
        fn below(&mut self, n: u32) -> u32 {
            self.0 ^= self.0 << 13;
            self.0 ^= self.0 >> 17;
            self.0 ^= self.0 << 5;
            self.0 % n
        }
        fn between(&mut self, lo: i32, hi: i32) -> i32 {
            lo + self.below((hi - lo) as u32) as i32
        }
    }

    struct Surface {
        id: u32,
        size: (i32, i32),
        pixels: Vec<u8>,
        src: Rect,
        dst: Rect,
        /// Counts up with every commit, standing in for the buffer.
        version: u32,
    }

    impl Surface {
        fn new(id: u32, dice: &mut Dice) -> Surface {
            let size = (dice.between(4, 40), dice.between(4, 30));
            let mut s = Surface { id, size, pixels: vec![0; (size.0 * size.1 * 4) as usize], src: (0, 0, 0, 0), dst: (0, 0, 0, 0), version: 0 };
            s.paint((0, 0, size.0, size.1), dice);
            s.place(dice);
            s
        }

        fn paint(&mut self, r: Rect, dice: &mut Dice) {
            for y in r.1..r.1 + r.3 {
                for x in r.0..r.0 + r.2 {
                    let i = ((y * self.size.0 + x) * 4) as usize;
                    let a = [0, 128, 255][dice.below(3) as usize];
                    let c = dice.below(a + 1);
                    self.pixels[i..i + 4].copy_from_slice(&[c as u8, (a - c) as u8, c as u8, a as u8]);
                }
            }
            self.version += 1;
        }

        /// Somewhere on or off the canvas, at its own size or resampled, whole or cropped.
        fn place(&mut self, dice: &mut Dice) {
            let (w, h) = self.size;
            self.src = if dice.below(3) == 0 { (1, 2, w - 2, h - 3) } else { (0, 0, w, h) };
            let scale = |v: i32, dice: &mut Dice| if dice.below(2) == 0 { v } else { dice.between(1, 3 * v) };
            self.dst = (dice.between(-20, 90), dice.between(-20, 70), scale(self.src.2, dice), scale(self.src.3, dice));
        }
    }

    fn compose(surfaces: &[Surface], dst: &mut [u8], area: Rect) {
        let stride = CANVAS.0 as usize * 4;
        let Some(dst) = compose::part_of(dst, stride, area) else { return };
        assert!(compose::clear(dst, stride, (area.2, area.3)));
        for (n, s) in surfaces.iter().enumerate() {
            let mode = if n == 0 { Mode::Copy } else { Mode::Over };
            compose::draw(&s.pixels, 0, s.size.0 as usize * 4, s.src, ARGB, dst, stride, (area.2, area.3), compose::in_part(s.dst, area), mode);
        }
    }

    #[test]
    fn drawing_only_the_damage_gives_the_same_picture_as_drawing_it_all() {
        let mut dice = Dice(0x9E37_79B9);
        let now = Instant::now();
        let (mut partial, mut drawn, mut whole) = (0u32, 0i64, 0i64);
        for _ in 0..300 {
            let mut tree = TreeDamage::default();
            let mut surfaces: Vec<Surface> = (0..3).map(|id| Surface::new(id, &mut dice)).collect();
            let mut next_id = 3;
            let mut canvas = vec![0xEEu8; (CANVAS.0 * CANVAS.1 * 4) as usize];
            for _ in 0..40 {
                for _ in 0..=dice.below(2) {
                    let k = dice.below(surfaces.len() as u32) as usize;
                    match dice.below(12) {
                        0 => surfaces[k].place(&mut dice),
                        1 if surfaces.len() < 6 => {
                            let at = dice.between(1, surfaces.len() as i32 + 1) as usize;
                            surfaces.insert(at, Surface::new(next_id, &mut dice));
                            next_id += 1;
                        }
                        2 if k > 0 => {
                            surfaces.remove(k);
                        }
                        3 if k > 1 => surfaces.swap(k, k - 1),
                        _ => {
                            let s = &mut surfaces[k];
                            let (x, y) = (dice.between(0, s.size.0), dice.between(0, s.size.1));
                            let r = (x, y, dice.between(1, s.size.0 - x + 1), dice.between(1, s.size.1 - y + 1));
                            s.paint(r, &mut dice);
                            tree.commit(&s.id, Some(r.into()));
                        }
                    }
                }
                let layers = surfaces.iter().map(|s| Drawn { surface: s.id, buffer: s.version, src: s.src, dst: s.dst }).collect();
                let all = (0, 0, CANVAS.0, CANVAS.1);
                let damage = tree.next(CANVAS, layers, now);
                for &area in damage.unwrap_or(all.into()).rects() {
                    compose(&surfaces, &mut canvas, area);
                }
                let mut expected = vec![0u8; canvas.len()];
                compose(&surfaces, &mut expected, all);
                assert!(canvas == expected, "damage {damage:?} left a stale pixel");
                partial += damage.is_some() as u32;
                drawn += damage.unwrap_or(all.into()).area();
                whole += all.2 as i64 * all.3 as i64;
            }
        }
        // The rule is worth nothing if it always answers "all of it".
        assert!(partial > 9_000 && drawn * 2 < whole, "{partial} partial frames, {drawn} of {whole} pixels");
    }
}
