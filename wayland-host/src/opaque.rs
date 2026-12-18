//! Which pixels of a window's shown rectangle are opaque, so the launcher may put the window on
//! a layer of its own (docs/adr/0062-windows-with-shadows-rounded-corners-or-a-content-subsurface-stand-on-their-own-layers.md).
//!
//! A layer below the launcher's window shows what is under the launcher through every see-through
//! pixel, so a window may stand on one only when nothing it shows is see-through, except in its
//! four corners, which the launcher's corner mask paints over. A client that draws its own
//! rounded frame (GTK, Firefox) declares its opaque region as the window minus those corners;
//! one that draws its shadow declares it inside the shadow, outside the window geometry that is
//! shown. This module answers, from the declared regions and the shown rectangle, how big the
//! corner squares have to be. It also picks the one surface of a composed view that can be shown
//! as it is.

use crate::geometry::{Rect, RectF};

/// More region rectangles than this in one window and the answer is "not opaque": the grid below
/// grows with their square.
const MAX_RECTS: usize = 48;

/// One surface's claim on the shown rectangle.
#[derive(Clone, Copy, Debug)]
pub struct Cover<'a> {
    /// Where the surface lies, in the shown rectangle's coordinates (logical).
    pub rect: RectF,
    /// Its pixel format has no alpha: all of `rect` is opaque.
    pub whole: bool,
    /// Its committed opaque region (`true` adds, `false` subtracts), in the surface's own logical
    /// coordinates; None when it set none.
    pub region: Option<&'a [(bool, Rect)]>,
}

/// The side of the smallest corner squares that hold every pixel of `shown` (x, y, width, height,
/// logical) that none of `covers` makes opaque: 0 when all are, None when they are not within
/// squares of at most half the shorter side (an uncovered edge, a hole in the middle).
///
/// A surface's pixels are opaque where its region says so, later rectangles over earlier ones
/// (the protocol's order), or everywhere when its format has no alpha; a pixel is opaque when
/// any surface makes it so (a surface over an opaque one leaves it opaque).
pub fn clear_corner(covers: &[Cover], shown: RectF) -> Option<f64> {
    let (sx, sy, sw, sh) = shown;
    if !(sw > 0.0 && sh > 0.0) {
        return None;
    }
    let (x1, y1) = (sx + sw, sy + sh);
    let rects: usize = covers.iter().map(|c| c.region.map_or(0, |r| r.len())).sum();
    if rects > MAX_RECTS {
        return None;
    }
    // A surface that makes the whole rectangle opaque by its format or one added rectangle is the
    // common answer: no grid.
    if covers.iter().any(|c| c.whole && holds(c.rect, shown) || c.region.is_some_and(|r| region_holds(c, r, shown))) {
        return Some(0.0);
    }
    let mut xs = vec![sx, x1];
    let mut ys = vec![sy, y1];
    for c in covers {
        edges(c.rect, (sx, sy, x1, y1), (0.0, 0.0), &mut xs, &mut ys);
        for &(_, (rx, ry, rw, rh)) in c.region.unwrap_or(&[]) {
            let r = (rx as f64, ry as f64, rw as f64, rh as f64);
            edges(r, (sx, sy, x1, y1), (c.rect.0, c.rect.1), &mut xs, &mut ys);
        }
    }
    xs.sort_by(f64::total_cmp);
    xs.dedup();
    ys.sort_by(f64::total_cmp);
    ys.dedup();
    let mut need = 0.0f64;
    for yw in ys.windows(2) {
        for xw in xs.windows(2) {
            let (cx, cy) = ((xw[0] + xw[1]) / 2.0, (yw[0] + yw[1]) / 2.0);
            if covers.iter().any(|c| covers_point(c, cx, cy)) {
                continue;
            }
            // The corner square this cell needs: the nearest corner's, the farther of its edges.
            let left = xw[1] - sx;
            let right = x1 - xw[0];
            let top = yw[1] - sy;
            let bottom = y1 - yw[0];
            let c = left.min(right).max(top.min(bottom));
            need = need.max(c);
        }
    }
    (need <= sw.min(sh) / 2.0 + 1e-6).then_some(need)
}

/// `r` (offset by `origin`) cut to `within`: its edges inside it join the breakpoints.
fn edges(r: RectF, within: (f64, f64, f64, f64), origin: (f64, f64), xs: &mut Vec<f64>, ys: &mut Vec<f64>) {
    for x in [r.0 + origin.0, r.0 + r.2 + origin.0] {
        if x > within.0 && x < within.2 {
            xs.push(x);
        }
    }
    for y in [r.1 + origin.1, r.1 + r.3 + origin.1] {
        if y > within.1 && y < within.3 {
            ys.push(y);
        }
    }
}

fn holds(outer: RectF, inner: RectF) -> bool {
    const E: f64 = 1e-6;
    outer.0 <= inner.0 + E && outer.1 <= inner.1 + E && outer.0 + outer.2 >= inner.0 + inner.2 - E && outer.1 + outer.3 >= inner.1 + inner.3 - E
}

/// One added rectangle, inside the surface, holds all of `shown` and no later one takes from it.
fn region_holds(c: &Cover, region: &[(bool, Rect)], shown: RectF) -> bool {
    let mut covered = false;
    for &(add, (x, y, w, h)) in region {
        let r = (x as f64 + c.rect.0, y as f64 + c.rect.1, w as f64, h as f64);
        if add {
            if holds(c.rect, shown) && holds(r, shown) {
                covered = true;
            }
        } else if w > 0 && h > 0 && overlaps(r, shown) {
            covered = false;
        }
    }
    covered
}

fn overlaps(a: RectF, b: RectF) -> bool {
    a.0 < b.0 + b.2 && b.0 < a.0 + a.2 && a.1 < b.1 + b.3 && b.1 < a.1 + a.3
}

/// Whether the point is opaque through this surface.
fn covers_point(c: &Cover, x: f64, y: f64) -> bool {
    let inside = |r: RectF| x >= r.0 && y >= r.1 && x < r.0 + r.2 && y < r.1 + r.3;
    if !inside(c.rect) {
        return false;
    }
    if c.whole {
        return true;
    }
    let mut opaque = false;
    for &(add, (rx, ry, rw, rh)) in c.region.unwrap_or(&[]) {
        if inside((rx as f64 + c.rect.0, ry as f64 + c.rect.1, rw as f64, rh as f64)) {
            opaque = add;
        }
    }
    opaque
}

/// The corner square side in launcher pixels for one in logical units, at `scale` view pixels
/// per logical unit: rounded up, 0 for 0.
pub fn corner_px(logical: f64, scale: f64) -> u32 {
    if !(logical > 0.0) {
        return 0;
    }
    let s = if scale.is_finite() && scale > 0.0 { scale } else { 1.0 };
    (logical * s - 1e-6).ceil().clamp(1.0, 4096.0) as u32
}

/// Whether a surface shown on its own (clear corner `part`) leaves no more see-through than the
/// composed tree it came from (`tree`, which promotion was granted on): the part's corner may not
/// be larger, or the window would flip between its layer and its view as the surface changes.
pub fn direct_keeps_corner(part: f64, tree: Option<f64>) -> bool {
    tree.is_some_and(|t| part <= t + 1e-6)
}

/// What a composed view of several surfaces shows on top, within its canvas.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Topmost {
    /// Nothing reaches the canvas.
    Nothing,
    /// A popup (or another overlay) is over the canvas: the view has to be composed.
    Overlay,
    /// The surface at this index of the scene is the topmost one on the canvas.
    Part(usize),
}

/// The topmost surface of `scene` (back to front, each `(placed, overlay)` with `placed` in canvas
/// pixels, which may reach past the canvas) that reaches into a `canvas`-sized area, unless an
/// overlay does: surfaces wholly outside the canvas (a parked 2x2 subsurface) are ignored.
pub fn topmost_in_canvas(scene: impl DoubleEndedIterator<Item = (Rect, bool)> + Clone, canvas: (i32, i32)) -> Topmost {
    let reaches = |r: Rect| crate::compose::clip(r, canvas).is_some();
    if scene.clone().any(|(r, overlay)| overlay && reaches(r)) {
        return Topmost::Overlay;
    }
    let n = scene.clone().count();
    for (k, (r, _)) in scene.rev().enumerate() {
        if reaches(r) {
            return Topmost::Part(n - 1 - k);
        }
    }
    Topmost::Nothing
}

/// The part of a surface's buffer that fills a `canvas`-sized area, when the surface placed at
/// `placed` (canvas pixels, one buffer pixel to one canvas pixel) covers all of it and its
/// `buffer` holds those pixels: x, y, width, height in buffer pixels. None when the surface does
/// not cover the canvas or its buffer is too small for it.
pub fn crop_of(placed: Rect, canvas: (i32, i32), buffer: (i32, i32)) -> Option<Rect> {
    if canvas.0 <= 0 || canvas.1 <= 0 {
        return None;
    }
    let (x, y) = (-(placed.0 as i64), -(placed.1 as i64));
    let covers = x >= 0 && y >= 0 && placed.2 as i64 - x >= canvas.0 as i64 && placed.3 as i64 - y >= canvas.1 as i64;
    let inside = x + canvas.0 as i64 <= buffer.0 as i64 && y + canvas.1 as i64 <= buffer.1 as i64;
    (covers && inside).then(|| (x as i32, y as i32, canvas.0, canvas.1))
}

#[cfg(test)]
mod tests {
    use super::*;

    fn cover<'a>(rect: RectF, region: &'a [(bool, Rect)]) -> Cover<'a> {
        Cover { rect, whole: false, region: Some(region) }
    }

    /// A GTK3 window on a 559x315 surface: 20 px shadows, the 519x275 window inside.
    const SHOWN: RectF = (20.0, 20.0, 519.0, 275.0);
    const SURFACE: RectF = (0.0, 0.0, 559.0, 315.0);

    #[test]
    fn a_region_exactly_on_the_shown_window_is_opaque_whatever_the_shadow_is() {
        let region = [(true, (20, 20, 519, 275))];
        assert_eq!(clear_corner(&[cover(SURFACE, &region)], SHOWN), Some(0.0));
    }

    #[test]
    fn a_region_inside_the_shadow_only_is_not_opaque() {
        let region = [(true, (30, 30, 400, 200))];
        assert_eq!(clear_corner(&[cover(SURFACE, &region)], SHOWN), None);
    }

    #[test]
    fn no_region_and_no_alpha_free_format_is_not_opaque() {
        assert_eq!(clear_corner(&[Cover { rect: SURFACE, whole: false, region: None }], SHOWN), None);
        assert_eq!(clear_corner(&[Cover { rect: SURFACE, whole: true, region: None }], SHOWN), Some(0.0));
    }

    #[test]
    fn rounded_corners_make_a_clear_corner_of_their_inset() {
        // Rows 20..28 and 287..295 inset by 8 at both ends: a staircase of one step per corner.
        let region = [(true, (28, 20, 503, 8)), (true, (20, 28, 519, 259)), (true, (28, 287, 503, 8))];
        let got = clear_corner(&[cover(SURFACE, &region)], SHOWN).unwrap();
        assert_eq!(got, 8.0);
    }

    #[test]
    fn a_staircase_corner_needs_the_larger_of_its_two_extents() {
        // Top rows inset by 6 for 2 rows, by 3 for the next 2: the corner square is 6.
        let region = [(true, (26, 20, 507, 2)), (true, (23, 22, 513, 2)), (true, (20, 24, 519, 271))];
        let got = clear_corner(&[cover(SURFACE, &region)], SHOWN).unwrap();
        assert_eq!(got, 6.0);
    }

    #[test]
    fn an_uncovered_edge_or_a_hole_is_not_a_corner() {
        // The top row all clear.
        let region = [(true, (20, 21, 519, 274))];
        assert_eq!(clear_corner(&[cover(SURFACE, &region)], SHOWN), None);
        // A hole in the middle.
        let hole = [(true, (20, 20, 519, 275)), (false, (200, 100, 50, 50))];
        assert_eq!(clear_corner(&[cover(SURFACE, &hole)], SHOWN), None);
    }

    #[test]
    fn corners_taller_than_half_the_window_are_not_corners() {
        let region = [(true, (120, 20, 319, 275))];
        assert_eq!(clear_corner(&[cover(SURFACE, &region)], SHOWN), None);
    }

    #[test]
    fn later_rectangles_win_in_order() {
        let region = [(false, (20, 20, 519, 275)), (true, (20, 20, 519, 275))];
        assert_eq!(clear_corner(&[cover(SURFACE, &region)], SHOWN), Some(0.0));
        let reversed = [(true, (20, 20, 519, 275)), (false, (20, 20, 519, 275))];
        assert_eq!(clear_corner(&[cover(SURFACE, &reversed)], SHOWN), None);
    }

    #[test]
    fn two_surfaces_cover_what_each_leaves_clear() {
        // A root with its corners inset and a content subsurface at (20,20) as large as the window.
        let root_region = [(true, (28, 20, 503, 8)), (true, (20, 28, 519, 259)), (true, (28, 287, 503, 8))];
        let sub_region = [(true, (8, 0, 503, 8)), (true, (0, 8, 519, 259)), (true, (8, 267, 503, 8))];
        let covers = [cover(SURFACE, &root_region), cover((20.0, 20.0, 519.0, 275.0), &sub_region)];
        assert_eq!(clear_corner(&covers, SHOWN), Some(8.0));
        // The subsurface alone says the same.
        assert_eq!(clear_corner(&covers[1..], SHOWN), Some(8.0));
        // A subsurface with an opaque format on top of an uncovered root fills the window.
        let covers = [Cover { rect: SURFACE, whole: false, region: None }, Cover { rect: (20.0, 20.0, 519.0, 275.0), whole: true, region: None }];
        assert_eq!(clear_corner(&covers, SHOWN), Some(0.0));
    }

    #[test]
    fn a_surface_outside_the_shown_rectangle_covers_nothing_in_it() {
        let parked = Cover { rect: (-200.0, -200.0, 1.0, 1.0), whole: true, region: None };
        assert_eq!(clear_corner(&[parked], SHOWN), None);
    }

    #[test]
    fn too_many_rectangles_are_not_read() {
        let region: Vec<(bool, Rect)> = (0..60).map(|i| (true, (20 + i, 20, 1, 275))).collect();
        assert_eq!(clear_corner(&[cover(SURFACE, &region)], SHOWN), None);
    }

    #[test]
    fn a_corner_in_launcher_pixels_rounds_up() {
        assert_eq!(corner_px(0.0, 2.0), 0);
        assert_eq!(corner_px(8.0, 2.0), 16);
        assert_eq!(corner_px(8.0, 2.625), 21);
        assert_eq!(corner_px(1.0, 0.5), 1);
    }

    #[test]
    fn a_surface_shown_alone_may_not_leave_more_clear_than_the_tree() {
        assert!(direct_keeps_corner(8.0, Some(8.0)));
        assert!(direct_keeps_corner(0.0, Some(8.0)));
        assert!(!direct_keeps_corner(8.0, Some(0.0)));
        assert!(!direct_keeps_corner(8.0, None));
    }

    #[test]
    fn the_topmost_surface_on_the_canvas_skips_one_parked_outside() {
        let canvas = (1038, 550);
        let scene = [((-40, -40, 1118, 630), false), ((0, 0, 1038, 550), false), ((-400, -400, 2, 2), false)];
        assert_eq!(topmost_in_canvas(scene.iter().copied(), canvas), Topmost::Part(1));
    }

    #[test]
    fn a_popup_over_the_canvas_blocks_it_and_one_outside_does_not() {
        let canvas = (1038, 550);
        let over = [((0, 0, 1038, 550), false), ((100, 100, 200, 200), true)];
        assert_eq!(topmost_in_canvas(over.iter().copied(), canvas), Topmost::Overlay);
        let away = [((0, 0, 1038, 550), false), ((2000, 100, 200, 200), true)];
        assert_eq!(topmost_in_canvas(away.iter().copied(), canvas), Topmost::Part(0));
        assert_eq!(topmost_in_canvas([].into_iter(), canvas), Topmost::Nothing);
    }

    #[test]
    fn a_surface_on_top_of_a_smaller_one_wins_even_when_it_does_not_cover() {
        let canvas = (100, 100);
        let scene = [((0, 0, 100, 100), false), ((10, 10, 20, 20), false)];
        assert_eq!(topmost_in_canvas(scene.iter().copied(), canvas), Topmost::Part(1));
    }

    #[test]
    fn the_crop_is_where_the_canvas_lies_in_the_buffer() {
        assert_eq!(crop_of((0, 0, 1038, 550), (1038, 550), (1038, 550)), Some((0, 0, 1038, 550)));
        // A shadowed buffer whose window starts 40 px in.
        assert_eq!(crop_of((-40, -40, 1118, 630), (1038, 550), (1118, 630)), Some((40, 40, 1038, 550)));
    }

    #[test]
    fn no_crop_when_the_surface_does_not_cover_the_canvas_or_the_buffer_is_short() {
        assert_eq!(crop_of((10, 0, 1028, 550), (1038, 550), (1028, 550)), None);
        assert_eq!(crop_of((0, 0, 1000, 550), (1038, 550), (1000, 550)), None);
        assert_eq!(crop_of((0, 0, 1038, 550), (1038, 550), (1000, 550)), None);
    }
}
