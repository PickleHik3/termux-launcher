//! The pointer image a Linux app asks for, as one of Android's own pointer icons.
//!
//! An app names its cursor through `wp_cursor_shape_v1` (a CSS cursor name: "text", "pointer",
//! "ew-resize"), hides it, or attaches a picture of its own to `wl_pointer.set_cursor`. The
//! launcher shows the named ones with the matching Android pointer icon on the window's view;
//! a picture of the app's own, like a name Android has no icon for, shows Android's arrow.
//!
//! The numbers are Android's `PointerIcon.TYPE_*` values, which the launcher hands to
//! `PointerIcon.getSystemIcon` as they are.

/// `PointerIcon.TYPE_NULL`: no pointer drawn.
pub const HIDDEN: i32 = 0;
/// `PointerIcon.TYPE_ARROW`.
pub const ARROW: i32 = 1000;
const CONTEXT_MENU: i32 = 1001;
const HAND: i32 = 1002;
const HELP: i32 = 1003;
const WAIT: i32 = 1004;
const CELL: i32 = 1006;
const CROSSHAIR: i32 = 1007;
const TEXT: i32 = 1008;
const VERTICAL_TEXT: i32 = 1009;
const ALIAS: i32 = 1010;
const COPY: i32 = 1011;
const NO_DROP: i32 = 1012;
const ALL_SCROLL: i32 = 1013;
const HORIZONTAL_DOUBLE_ARROW: i32 = 1014;
const VERTICAL_DOUBLE_ARROW: i32 = 1015;
const TOP_RIGHT_DIAGONAL_DOUBLE_ARROW: i32 = 1016;
const TOP_LEFT_DIAGONAL_DOUBLE_ARROW: i32 = 1017;
const ZOOM_IN: i32 = 1018;
const ZOOM_OUT: i32 = 1019;
const GRAB: i32 = 1020;
const GRABBING: i32 = 1021;

/// What an app asked its pointer to look like.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Asked<'a> {
    /// A cursor by its CSS name.
    Named(&'a str),
    /// No pointer at all.
    Hidden,
    /// A picture of the app's own.
    Drawn,
}

/// The Android pointer icon for what the app asked.
pub fn android_icon(asked: Asked<'_>) -> i32 {
    match asked {
        Asked::Hidden => HIDDEN,
        Asked::Drawn => ARROW,
        Asked::Named(name) => named(name),
    }
}

fn named(name: &str) -> i32 {
    match name {
        "context-menu" => CONTEXT_MENU,
        "help" => HELP,
        "pointer" => HAND,
        "progress" | "wait" => WAIT,
        "cell" => CELL,
        "crosshair" => CROSSHAIR,
        "text" => TEXT,
        "vertical-text" => VERTICAL_TEXT,
        "alias" => ALIAS,
        "copy" | "dnd-ask" => COPY,
        "no-drop" | "not-allowed" => NO_DROP,
        "move" | "all-scroll" | "all-resize" => ALL_SCROLL,
        "grab" => GRAB,
        "grabbing" => GRABBING,
        "e-resize" | "w-resize" | "ew-resize" | "col-resize" => HORIZONTAL_DOUBLE_ARROW,
        "n-resize" | "s-resize" | "ns-resize" | "row-resize" => VERTICAL_DOUBLE_ARROW,
        "ne-resize" | "sw-resize" | "nesw-resize" => TOP_RIGHT_DIAGONAL_DOUBLE_ARROW,
        "nw-resize" | "se-resize" | "nwse-resize" => TOP_LEFT_DIAGONAL_DOUBLE_ARROW,
        "zoom-in" => ZOOM_IN,
        "zoom-out" => ZOOM_OUT,
        _ => ARROW,
    }
}

/// The icon last told for one window, so a cursor set again on every motion crosses binder once.
#[derive(Debug, Default)]
pub struct Told {
    last: Option<(i64, i32)>,
}

impl Told {
    /// Whether `icon` for window `id` is news; it becomes what was last told.
    pub fn news(&mut self, id: i64, icon: i32) -> bool {
        if self.last == Some((id, icon)) {
            return false;
        }
        self.last = Some((id, icon));
        true
    }

    /// The window went: its icon is told again if it comes back with the same id.
    pub fn forget(&mut self, id: i64) {
        if self.last.is_some_and(|(last, _)| last == id) {
            self.last = None;
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_text_field_shows_the_text_beam_and_a_link_the_hand() {
        assert_eq!(android_icon(Asked::Named("text")), 1008);
        assert_eq!(android_icon(Asked::Named("pointer")), 1002);
    }

    #[test]
    fn window_edges_show_the_matching_double_arrows() {
        assert_eq!(android_icon(Asked::Named("ew-resize")), 1014);
        assert_eq!(android_icon(Asked::Named("ns-resize")), 1015);
        assert_eq!(android_icon(Asked::Named("nesw-resize")), 1016);
        assert_eq!(android_icon(Asked::Named("nwse-resize")), 1017);
    }

    #[test]
    fn a_hidden_pointer_draws_nothing_and_an_own_picture_or_unknown_name_the_arrow() {
        assert_eq!(android_icon(Asked::Hidden), 0);
        assert_eq!(android_icon(Asked::Drawn), 1000);
        assert_eq!(android_icon(Asked::Named("default")), 1000);
        assert_eq!(android_icon(Asked::Named("no-such-cursor")), 1000);
    }

    #[test]
    fn the_same_icon_for_the_same_window_is_told_once() {
        let mut told = Told::default();
        assert!(told.news(3, TEXT));
        assert!(!told.news(3, TEXT));
        assert!(told.news(3, HAND));
        assert!(told.news(4, HAND));
        told.forget(4);
        assert!(told.news(4, HAND));
    }
}
