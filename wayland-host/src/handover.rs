//! What the launcher hears about a window's posts while it moves the window between two
//! Surfaces (a TextureView and a SurfaceView layer, the "promote at rest" hand-over): the first
//! post on a Surface it handed over with a token, and whether the posted pixels are opaque.
//!
//! The launcher holds its old picture until the new Surface has a frame, so the token is told
//! once, after the first post that really reached that Surface. Opacity and the solid colours of
//! the first and last row (`edge_rows`) are told only when they change, so a steady window costs
//! no callbacks.

/// Per window: the token waiting for its first post, and the opacity the launcher was last told.
#[derive(Debug, Default, Clone, Copy, PartialEq, Eq)]
pub struct Handover {
    /// The token of the Surface handed over last; 0 when none waits.
    token: i32,
    /// What the launcher was last told; None before the first post.
    told_opaque: Option<bool>,
    /// The solid top and bottom row colours the launcher was last told; None before the first
    /// post on a Surface, and again when a Surface is handed over or taken away.
    told_edges: Option<(u32, u32)>,
}

impl Handover {
    /// A Surface was handed over (`has_window`) with `token` (0: the launcher waits for nothing),
    /// or taken away. A newer Surface replaces a token still waiting: only its post is told.
    pub fn set_target(&mut self, token: i32, has_window: bool) {
        self.token = if has_window { token } else { 0 };
        self.told_edges = None;
    }

    /// A frame reached the window's Surface, `opaque` when every posted pixel is. Returns the token
    /// to tell (once) and the opacity to tell when it changed.
    pub fn posted(&mut self, opaque: bool) -> (Option<i32>, Option<bool>) {
        let token = std::mem::take(&mut self.token);
        let changed = self.told_opaque != Some(opaque);
        self.told_opaque = Some(opaque);
        ((token != 0).then_some(token), changed.then_some(opaque))
    }

    /// A frame reached the window's Surface with `edges` as its first and last row's solid colours
    /// (`edge_rows::NONE` for a row that is not). Returns them when they differ from what the
    /// launcher was last told.
    pub fn posted_edges(&mut self, edges: (u32, u32)) -> Option<(u32, u32)> {
        let changed = self.told_edges != Some(edges);
        self.told_edges = Some(edges);
        changed.then_some(edges)
    }
}

/// Whether a `wl_surface.set_opaque_region` covers a whole surface of `size` (logical px):
/// `rects` in the region's order as (added, x, y, width, height). Conservative and allocation
/// free: covered once one added rect holds the whole surface, uncovered again by any later
/// subtracted rect that meets it. A union of smaller rects that happens to cover is not seen.
pub fn region_covers(rects: impl Iterator<Item = (bool, i32, i32, i32, i32)>, size: (i32, i32)) -> bool {
    let (w, h) = size;
    if w <= 0 || h <= 0 {
        return false;
    }
    let mut covered = false;
    for (add, x, y, rw, rh) in rects {
        if add {
            if x <= 0 && y <= 0 && x.saturating_add(rw) >= w && y.saturating_add(rh) >= h {
                covered = true;
            }
        } else if rw > 0 && rh > 0 && x < w && y < h && x.saturating_add(rw) > 0 && y.saturating_add(rh) > 0 {
            covered = false;
        }
    }
    covered
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_region_holding_the_whole_surface_covers_it() {
        assert!(region_covers([(true, 0, 0, 800, 600)].into_iter(), (800, 600)));
        assert!(region_covers([(true, -5, -5, 900, 700)].into_iter(), (800, 600)));
    }

    #[test]
    fn no_region_or_a_smaller_one_does_not_cover() {
        assert!(!region_covers(std::iter::empty(), (800, 600)));
        // A CSD window: opaque inside its shadow only.
        assert!(!region_covers([(true, 20, 20, 760, 560)].into_iter(), (800, 600)));
    }

    #[test]
    fn a_later_subtraction_inside_uncovers_and_one_outside_does_not() {
        assert!(!region_covers([(true, 0, 0, 800, 600), (false, 10, 10, 5, 5)].into_iter(), (800, 600)));
        assert!(region_covers([(true, 0, 0, 800, 600), (false, 900, 0, 5, 5)].into_iter(), (800, 600)));
        assert!(region_covers([(false, 10, 10, 5, 5), (true, 0, 0, 800, 600)].into_iter(), (800, 600)));
    }

    #[test]
    fn an_empty_surface_is_never_covered() {
        assert!(!region_covers([(true, 0, 0, 800, 600)].into_iter(), (0, 600)));
    }

    #[test]
    fn the_token_is_told_once_after_the_first_post() {
        let mut h = Handover::default();
        h.set_target(7, true);
        assert_eq!(h.posted(true).0, Some(7));
        assert_eq!(h.posted(true).0, None);
    }

    #[test]
    fn no_token_means_nothing_is_told() {
        let mut h = Handover::default();
        h.set_target(0, true);
        assert_eq!(h.posted(true).0, None);
    }

    #[test]
    fn a_newer_surface_replaces_the_waiting_token() {
        let mut h = Handover::default();
        h.set_target(3, true);
        h.set_target(4, true);
        assert_eq!(h.posted(false).0, Some(4));
    }

    #[test]
    fn a_surface_taken_away_drops_its_token() {
        let mut h = Handover::default();
        h.set_target(5, true);
        h.set_target(5, false);
        assert_eq!(h.posted(true).0, None);
    }

    #[test]
    fn opacity_is_told_first_and_then_only_on_a_change() {
        let mut h = Handover::default();
        assert_eq!(h.posted(true).1, Some(true));
        assert_eq!(h.posted(true).1, None);
        assert_eq!(h.posted(false).1, Some(false));
        assert_eq!(h.posted(false).1, None);
    }

    #[test]
    fn edge_colours_are_told_first_and_then_only_on_a_change() {
        let mut h = Handover::default();
        assert_eq!(h.posted_edges((0, 0)), Some((0, 0)));
        assert_eq!(h.posted_edges((0, 0)), None);
        assert_eq!(h.posted_edges((0xFF10_2030, 0)), Some((0xFF10_2030, 0)));
        assert_eq!(h.posted_edges((0xFF10_2030, 0)), None);
        assert_eq!(h.posted_edges((0xFF10_2030, 0xFF10_2030)), Some((0xFF10_2030, 0xFF10_2030)));
        assert_eq!(h.posted_edges((0, 0)), Some((0, 0)));
    }

    #[test]
    fn a_surface_handed_over_or_taken_away_has_its_edge_colours_told_again() {
        let mut h = Handover::default();
        h.posted_edges((0xFF10_2030, 0));
        h.set_target(0, true);
        assert_eq!(h.posted_edges((0xFF10_2030, 0)), Some((0xFF10_2030, 0)));
        h.set_target(0, false);
        assert_eq!(h.posted_edges((0xFF10_2030, 0)), Some((0xFF10_2030, 0)));
    }
}
