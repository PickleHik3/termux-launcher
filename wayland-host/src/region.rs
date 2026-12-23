//! What changed in a picture, as a few rectangles.
//!
//! A whole desktop is one window: its clock ticks in one corner while text is typed in another.
//! One rectangle around both is nearly the whole screen, and every frame would copy all of it. A
//! region keeps such changes apart, up to `MAX_RECTS`, and joins the ones that cost no more
//! together than apart. It never asks for more pixels than the one rectangle around it would.
//!
//! The rectangles may overlap: whoever copies them copies the same pixels twice there, never wrong
//! ones. Whoever blends takes them `apart` first.

use crate::geometry::Rect;

/// The rectangles a region keeps apart. A frame walks all of them, and hands them to the display.
pub const MAX_RECTS: usize = 8;

/// Two rectangles become one when that draws at most this many pixels more: starting another
/// rectangle costs about as much.
const JOIN_SLACK: i64 = 1024;

const NONE: Rect = (0, 0, 0, 0);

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
    let x1 = a.0.saturating_add(a.2).max(b.0.saturating_add(b.2));
    let y1 = a.1.saturating_add(a.3).max(b.1.saturating_add(b.3));
    (x0, y0, x1.saturating_sub(x0), y1.saturating_sub(y0))
}

/// `r` clipped to a `size` buffer; empty (zero size) when it falls outside.
pub fn clip(r: Rect, size: (i32, i32)) -> Rect {
    let x0 = r.0.clamp(0, size.0);
    let y0 = r.1.clamp(0, size.1);
    let x1 = (r.0.saturating_add(r.2)).clamp(0, size.0);
    let y1 = (r.1.saturating_add(r.3)).clamp(0, size.1);
    if x1 <= x0 || y1 <= y0 {
        NONE
    } else {
        (x0, y0, x1 - x0, y1 - y0)
    }
}

/// Whether the two share a pixel.
fn meet(a: Rect, b: Rect) -> bool {
    let along = |a: i32, al: i32, b: i32, bl: i32| al > 0 && bl > 0 && a < b.saturating_add(bl) && b < a.saturating_add(al);
    along(a.0, a.2, b.0, b.2) && along(a.1, a.3, b.1, b.3)
}

fn area(r: Rect) -> i64 {
    r.2.max(0) as i64 * r.3.max(0) as i64
}

#[derive(Clone, Copy)]
pub struct Region {
    rects: [Rect; MAX_RECTS],
    len: usize,
}

impl Region {
    pub const EMPTY: Region = Region { rects: [NONE; MAX_RECTS], len: 0 };

    /// The rectangles, none of them empty.
    pub fn rects(&self) -> &[Rect] {
        &self.rects[..self.len]
    }

    pub fn is_empty(&self) -> bool {
        self.len == 0
    }

    /// The pixels its rectangles hold together.
    pub fn area(&self) -> i64 {
        self.rects().iter().fold(0, |sum, &r| sum.saturating_add(area(r)))
    }

    /// The one rectangle around all of it.
    pub fn bounds(&self) -> Rect {
        self.rects().iter().fold(NONE, |b, &r| union(b, r))
    }

    /// Adds a rectangle; an empty one adds nothing.
    pub fn add(&mut self, r: Rect) {
        if r.2 <= 0 || r.3 <= 0 {
            return;
        }
        self.join(r);
        // Rectangles that cross each other can hold more together than the one around them.
        if self.len > 2 {
            let around = self.bounds();
            if self.area() >= area(around) {
                *self = around.into();
            }
        }
    }

    fn join(&mut self, mut r: Rect) {
        loop {
            let waste = |a: Rect, b: Rect| area(union(a, b)).saturating_sub(area(a)).saturating_sub(area(b));
            let Some((i, cost)) = self.rects().iter().enumerate().map(|(i, &k)| (i, waste(k, r))).min_by_key(|&(_, cost)| cost) else {
                break;
            };
            if cost > JOIN_SLACK {
                if self.len < MAX_RECTS {
                    break;
                }
                // Full: the two that lie closest become one, and make room if neither is `r`.
                let kept = (0..self.len).flat_map(|a| (a + 1..self.len).map(move |b| (a, b)));
                let closest = kept.map(|(a, b)| (a, b, waste(self.rects[a], self.rects[b]))).min_by_key(|&(_, _, cost)| cost);
                if let Some((a, b, _)) = closest.filter(|&(_, _, between)| between < cost) {
                    let joined = union(self.rects[a], self.rects[b]);
                    self.take(b);
                    self.take(a);
                    self.join(joined);
                    continue;
                }
            }
            // What the joined rectangle now reaches is looked at again.
            r = union(self.take(i), r);
        }
        self.rects[self.len] = r;
        self.len += 1;
    }

    fn take(&mut self, i: usize) -> Rect {
        let r = self.rects[i];
        self.len -= 1;
        self.rects[i] = self.rects[self.len];
        r
    }

    pub fn add_all(&mut self, other: &Region) {
        for &r in other.rects() {
            self.add(r);
        }
    }

    /// Each rectangle passed through `f`; those it empties go.
    pub fn map(&self, f: impl Fn(Rect) -> Rect) -> Region {
        let mut out = Region::EMPTY;
        for &r in self.rects() {
            out.add(f(r));
        }
        out
    }

    /// Whether any of its rectangles shares a pixel with `r`.
    pub fn meets(&self, r: Rect) -> bool {
        self.rects().iter().any(|&k| meet(k, r))
    }

    /// The same region with rectangles that share no pixel: those that do become one.
    pub fn apart(&self) -> Region {
        let mut out = Region::EMPTY;
        for &r in self.rects() {
            let mut r = r;
            while let Some(i) = out.rects().iter().position(|&k| meet(k, r)) {
                r = union(out.take(i), r);
            }
            out.rects[out.len] = r;
            out.len += 1;
        }
        out
    }

    pub fn clip(&self, size: (i32, i32)) -> Region {
        self.map(|r| clip(r, size))
    }
}

impl From<Rect> for Region {
    fn from(r: Rect) -> Region {
        let mut out = Region::EMPTY;
        if r.2 > 0 && r.3 > 0 {
            out.rects[0] = r;
            out.len = 1;
        }
        out
    }
}

impl FromIterator<Rect> for Region {
    fn from_iter<I: IntoIterator<Item = Rect>>(rects: I) -> Region {
        let mut out = Region::EMPTY;
        for r in rects {
            out.add(r);
        }
        out
    }
}

impl PartialEq for Region {
    fn eq(&self, other: &Region) -> bool {
        self.rects() == other.rects()
    }
}

impl std::fmt::Debug for Region {
    fn fmt(&self, f: &mut std::fmt::Formatter) -> std::fmt::Result {
        f.debug_list().entries(self.rects()).finish()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn far_changes_stay_apart_and_near_ones_join() {
        let clock = (900, 0, 150, 40);
        let caret = (60, 2200, 4, 44);
        assert_eq!(Region::from_iter([clock, caret]).rects(), [clock, caret]);
        // The next letter beside the last one, and a rectangle over both.
        assert_eq!(Region::from_iter([(0, 0, 10, 20), (10, 0, 10, 20)]).rects(), [(0, 0, 20, 20)]);
        assert_eq!(Region::from_iter([clock, caret, (0, 0, 1080, 2400)]).rects(), [(0, 0, 1080, 2400)]);
        assert!(Region::from_iter([(5, 5, 0, 9), (5, 5, 9, -1)]).is_empty());
        assert_eq!(Region::from_iter([(0, 0, i32::MAX, i32::MAX), clock]).rects(), [(0, 0, i32::MAX, i32::MAX)]);
    }

    #[test]
    fn a_full_region_joins_the_closest_two() {
        let far = |i: i32| (0, i * 1000, 100, 100);
        let mut r = Region::from_iter((0..MAX_RECTS as i32).map(far));
        assert_eq!(r.rects().len(), MAX_RECTS);
        r.add((0, 150, 100, 100));
        assert_eq!(r.rects().len(), MAX_RECTS);
        assert!(r.rects().contains(&(0, 0, 100, 250)), "{r:?}");
        // Two already in it, when they lie closer than the new one does to any.
        let mut r = Region::from_iter((0..MAX_RECTS as i32 - 1).map(far).chain([(0, 6200, 100, 100)]));
        r.add((0, 60_000, 100, 100));
        assert!(r.rects().contains(&(0, 6000, 100, 300)) && r.rects().contains(&(0, 60_000, 100, 100)), "{r:?}");
    }

    /// Every pixel given is held, and never more pixels than the one rectangle around them: what
    /// a frame draws is right, and no dearer than before regions.
    #[test]
    fn nothing_given_is_lost_and_it_never_costs_more_than_one_rectangle() {
        let mut seed = 0x9E37_79B9u32;
        let mut below = |n: i32| {
            seed ^= seed << 13;
            seed ^= seed >> 17;
            seed ^= seed << 5;
            (seed % n as u32) as i32
        };
        for _ in 0..2000 {
            let given: Vec<Rect> = (0..1 + below(20)).map(|_| (below(400), below(400), 1 + below(200), 1 + below(200))).collect();
            let region = Region::from_iter(given.iter().copied());
            let around = given.iter().fold(NONE, |b, &r| union(b, r));
            let apart = region.apart();
            for region in [region, apart] {
                assert!(region.area() <= area(around), "{given:?} {region:?}");
                for &(x, y, w, h) in &given {
                    for (px, py) in [(x, y), (x + w - 1, y), (x, y + h - 1), (x + w - 1, y + h - 1), (x + w / 2, y + h / 2)] {
                        assert!(region.meets((px, py, 1, 1)), "{px},{py} of {given:?} not in {region:?}");
                    }
                }
            }
            // Blended once each: no pixel is in two of them.
            for (i, &a) in apart.rects().iter().enumerate() {
                assert!(!apart.rects()[i + 1..].iter().any(|&b| meet(a, b)), "{apart:?}");
            }
        }
    }

    #[test]
    fn union_and_clip_rules() {
        assert_eq!(union(NONE, (1, 2, 3, 4)), (1, 2, 3, 4));
        assert_eq!(union((0, 0, 2, 2), (4, 4, 2, 2)), (0, 0, 6, 6));
        assert_eq!(clip((-1, -1, 5, 5), (3, 3)), (0, 0, 3, 3));
    }
}
