//! What the launcher hears about a window's posts while it moves the window between two
//! Surfaces (a TextureView and a SurfaceView layer, the "promote at rest" hand-over): the first
//! post on a Surface it handed over with a token, and whether the posted pixels are opaque.
//!
//! The launcher holds its old picture until the new Surface has a frame, so the token is told
//! once, after the first post that really reached that Surface. Opacity is told only when it
//! changes, so a steady window costs no callbacks.

/// Per window: the token waiting for its first post, and the opacity the launcher was last told.
#[derive(Debug, Default, Clone, Copy, PartialEq, Eq)]
pub struct Handover {
    /// The token of the Surface handed over last; 0 when none waits.
    token: i32,
    /// What the launcher was last told; None before the first post.
    told_opaque: Option<bool>,
}

impl Handover {
    /// A Surface was handed over (`has_window`) with `token` (0: the launcher waits for nothing),
    /// or taken away. A newer Surface replaces a token still waiting: only its post is told.
    pub fn set_target(&mut self, token: i32, has_window: bool) {
        self.token = if has_window { token } else { 0 };
    }

    /// A frame reached the window's Surface, `opaque` when every posted pixel is. Returns the token
    /// to tell (once) and the opacity to tell when it changed.
    pub fn posted(&mut self, opaque: bool) -> (Option<i32>, Option<bool>) {
        let token = std::mem::take(&mut self.token);
        let changed = self.told_opaque != Some(opaque);
        self.told_opaque = Some(opaque);
        ((token != 0).then_some(token), changed.then_some(opaque))
    }
}

#[cfg(test)]
mod tests {
    use super::*;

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
}
