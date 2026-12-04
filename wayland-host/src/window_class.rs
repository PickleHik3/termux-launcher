//! A toplevel's class, decided before it is announced to the launcher. The class says what size the
//! window is told (Main gets the pane, the others keep their own) and where the launcher puts it.
//! `WindowClass::of` is pure; the xdg and X11 paths gather the hints and call it.

use std::time::Duration;

use crate::protocol::{
    WINDOW_CLASS_DIALOG, WINDOW_CLASS_FIXED, WINDOW_CLASS_MAIN, WINDOW_CLASS_MASK, WINDOW_CLASS_SHIFT,
    WINDOW_CLASS_TRANSIENT,
};

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum WindowClass {
    Main,
    Dialog,
    Fixed,
    Transient,
}

/// The X11 window type; xdg toplevels pass `Normal`.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum WindowKind {
    Normal,
    Dialog,
    Utility,
    Splash,
    Toolbar,
    Notification,
    Unknown,
}

#[derive(Clone, Copy, Debug)]
pub struct WindowHints {
    pub has_parent: bool,
    pub kind: WindowKind,
    pub modal: bool,
    /// Size limits in logical px; 0 on an axis means unset.
    pub min: (i32, i32),
    pub max: (i32, i32),
    /// The pane in logical px; (0, 0) when no view size is known yet.
    pub pane: (i32, i32),
}

impl WindowClass {
    pub fn of(h: &WindowHints) -> WindowClass {
        let (minw, minh) = h.min;
        let (maxw, maxh) = h.max;
        let set = maxw > 0 && maxh > 0;
        let fixed = set
            && ((minw == maxw && minh == maxh)
                || (h.pane.0 > 0 && h.pane.1 > 0 && maxw < h.pane.0 && maxh < h.pane.1));
        if h.has_parent || h.modal || h.kind == WindowKind::Dialog {
            return WindowClass::Dialog;
        }
        match h.kind {
            WindowKind::Splash
            | WindowKind::Notification
            | WindowKind::Toolbar
            | WindowKind::Utility => return WindowClass::Transient,
            _ => {}
        }
        if fixed {
            WindowClass::Fixed
        } else {
            WindowClass::Main
        }
    }

    /// This class in `window_created`'s flags.
    pub fn flags(self) -> i32 {
        let n = match self {
            WindowClass::Main => WINDOW_CLASS_MAIN,
            WindowClass::Dialog => WINDOW_CLASS_DIALOG,
            WindowClass::Fixed => WINDOW_CLASS_FIXED,
            WindowClass::Transient => WINDOW_CLASS_TRANSIENT,
        };
        (n << WINDOW_CLASS_SHIFT) & WINDOW_CLASS_MASK
    }
}

/// Whether a root commit of a toplevel the launcher has not heard of yet announces it, with the
/// class its hints give by then. An xdg toplevel is announced at the commit that brings its first
/// buffer: GTK 3 sends its size limits only after the first configure, with that buffer, and may
/// name a parent that is not announced yet, so its bufferless initial commit would class a
/// fixed-size window Main and stretch it over its pane. A layer surface is announced at its initial
/// commit, which carries its whole request.
pub fn announces(xdg: bool, buffer: bool) -> bool {
    buffer || !xdg
}

/// The longest a toplevel with its first buffer waits for its parent's announce
/// (`waits_for_parent`). A parent that maps within it owns the child; one that never maps (an
/// unmapped GTK parent) leaves the child announced without one after it.
pub const PARENT_WAIT: Duration = Duration::from_millis(500);

/// Whether a toplevel that has its first buffer waits before it is announced: only while it names
/// a parent toplevel that is not announced yet (`parent_pending`), and for at most `PARENT_WAIT`
/// since it first could have been (`waited`). The launcher learns a window's parent only at its
/// announce, so a dialog whose buffer comes before its parent's would otherwise be announced
/// parentless and placed over the page in front, apart from the parent it belongs to.
pub fn waits_for_parent(parent_pending: bool, waited: Duration) -> bool {
    parent_pending && waited < PARENT_WAIT
}

/// The steps of a toplevel's way to the launcher's screen and off it.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Lifecycle {
    /// The client created it.
    Created,
    /// It got a first configure: at its start, and again when it maps after an unmap.
    FirstConfigure,
    /// The launcher was told about it.
    Announced,
    /// It was unmapped, or it went.
    Withdrawn,
}

/// Whether a toplevel is opening after `step`: its client is about to draw a first frame, and
/// the launcher does not know the window yet. An unmapped toplevel is not opening until its
/// client starts to map it again.
pub fn opening_after(step: Lifecycle) -> bool {
    matches!(step, Lifecycle::Created | Lifecycle::FirstConfigure)
}

/// How many toplevels are in use: announced to the launcher, or opening (`(announced, opening)`
/// per toplevel). An idle stop reads it so the host is not stopped under a client that has a
/// window open or has connected and not drawn its first frame. Both are in one number so that a
/// window being announced is never counted as neither.
pub fn live_count(toplevels: impl Iterator<Item = (bool, bool)>) -> usize {
    toplevels.filter(|(announced, opening)| *announced || *opening).count()
}

#[cfg(test)]
mod tests {
    use super::*;

    fn h() -> WindowHints {
        WindowHints {
            has_parent: false,
            kind: WindowKind::Normal,
            modal: false,
            min: (0, 0),
            max: (0, 0),
            pane: (500, 900),
        }
    }

    #[test]
    fn plain_window_is_main() {
        assert_eq!(WindowClass::of(&h()), WindowClass::Main);
    }

    #[test]
    fn unknown_type_is_main() {
        let mut x = h();
        x.kind = WindowKind::Unknown;
        assert_eq!(WindowClass::of(&x), WindowClass::Main);
    }

    #[test]
    fn large_max_stays_main() {
        let mut x = h();
        x.max = (2000, 2000);
        assert_eq!(WindowClass::of(&x), WindowClass::Main);
    }

    #[test]
    fn min_bigger_than_pane_stays_main() {
        let mut x = h();
        x.min = (800, 600);
        assert_eq!(WindowClass::of(&x), WindowClass::Main);
    }

    #[test]
    fn parent_is_dialog() {
        let mut x = h();
        x.has_parent = true;
        assert_eq!(WindowClass::of(&x), WindowClass::Dialog);
    }

    #[test]
    fn dialog_type_is_dialog() {
        let mut x = h();
        x.kind = WindowKind::Dialog;
        assert_eq!(WindowClass::of(&x), WindowClass::Dialog);
    }

    #[test]
    fn modal_is_dialog() {
        let mut x = h();
        x.modal = true;
        assert_eq!(WindowClass::of(&x), WindowClass::Dialog);
    }

    #[test]
    fn min_equals_max_is_fixed() {
        let mut x = h();
        x.min = (300, 200);
        x.max = (300, 200);
        assert_eq!(WindowClass::of(&x), WindowClass::Fixed);
    }

    #[test]
    fn max_smaller_than_pane_on_both_axes_is_fixed() {
        let mut x = h();
        x.max = (400, 700);
        assert_eq!(WindowClass::of(&x), WindowClass::Fixed);
    }

    #[test]
    fn max_smaller_on_one_axis_is_main() {
        let mut x = h();
        x.max = (400, 1200);
        assert_eq!(WindowClass::of(&x), WindowClass::Main);
    }

    #[test]
    fn splash_notification_toolbar_utility_are_transient() {
        for k in [
            WindowKind::Splash,
            WindowKind::Notification,
            WindowKind::Toolbar,
            WindowKind::Utility,
        ] {
            let mut x = h();
            x.kind = k;
            assert_eq!(WindowClass::of(&x), WindowClass::Transient);
        }
    }

    #[test]
    fn utility_with_parent_is_dialog() {
        let mut x = h();
        x.kind = WindowKind::Utility;
        x.has_parent = true;
        assert_eq!(WindowClass::of(&x), WindowClass::Dialog);
    }

    /// GTK 3's order: get_toplevel, title, app id, the initial commit, the compositor's configure
    /// (the pane's size), and only then set_min_size / set_max_size with the first buffer.
    #[test]
    fn gtk_fixed_window_is_classed_at_its_first_buffer() {
        let mut x = h();
        // The initial commit: no limits yet, so it would be Main; it is not announced.
        assert_eq!(WindowClass::of(&x), WindowClass::Main);
        assert!(!announces(true, false));
        // A non-resizable window (gtk3-demo's Entry Buffer): min == max, with the first buffer.
        x.min = (477, 198);
        x.max = (477, 198);
        assert!(announces(true, true));
        assert_eq!(WindowClass::of(&x), WindowClass::Fixed);
    }

    #[test]
    fn gtk_window_with_a_parent_not_yet_announced_is_a_dialog_at_its_first_buffer() {
        let mut x = h();
        x.has_parent = true;
        x.min = (477, 198);
        x.max = (477, 198);
        assert!(announces(true, true));
        assert_eq!(WindowClass::of(&x), WindowClass::Dialog);
    }

    #[test]
    fn gtk_resizable_window_stays_main_at_its_first_buffer() {
        let mut x = h();
        // A resizable GTK window sends its minimum only.
        x.min = (300, 200);
        assert!(announces(true, true));
        assert_eq!(WindowClass::of(&x), WindowClass::Main);
    }

    /// A dialog whose first buffer comes before its parent's waits for the parent's announce, so
    /// it is announced with its owner; never longer than `PARENT_WAIT`.
    #[test]
    fn dialog_mapping_before_parent_keeps_owner() {
        assert!(waits_for_parent(true, Duration::ZERO));
        assert!(waits_for_parent(true, PARENT_WAIT - Duration::from_millis(1)));
        // A parent that never maps does not hide its child: it is announced without one.
        assert!(!waits_for_parent(true, PARENT_WAIT));
        // No parent, or one already announced: announced at once.
        assert!(!waits_for_parent(false, Duration::ZERO));
    }

    #[test]
    fn layer_surface_is_announced_at_its_initial_commit() {
        assert!(announces(false, false));
        assert!(announces(false, true));
    }

    #[test]
    fn flags_use_bits_4_to_7() {
        assert_eq!(WindowClass::Main.flags(), 0);
        assert_eq!(WindowClass::Dialog.flags(), 0x10);
        assert_eq!(WindowClass::Fixed.flags(), 0x20);
        assert_eq!(WindowClass::Transient.flags(), 0x30);
    }

    #[test]
    fn live_counts_announced_and_opening_toplevels() {
        assert_eq!(live_count([].into_iter()), 0);
        assert_eq!(live_count([(false, true), (true, false), (false, false)].into_iter()), 2);
        assert_eq!(live_count([(false, false), (false, false)].into_iter()), 0);
    }

    /// The host flips both flags of a toplevel before it publishes, so the count holds across
    /// the first frame: an idle check that runs as a window is announced never reads 0.
    #[test]
    fn first_frame_keeps_the_toplevel_live() {
        let opening = (false, opening_after(Lifecycle::Created));
        let announced = (true, opening_after(Lifecycle::Announced));
        assert_eq!(live_count([opening].into_iter()), 1);
        assert_eq!(live_count([announced].into_iter()), 1);
    }

    #[test]
    fn remapping_xdg_toplevel_counts_as_opening() {
        let live = |announced: bool, step: Lifecycle| live_count([(announced, opening_after(step))].into_iter());
        assert_eq!(live(false, Lifecycle::Withdrawn), 0);
        assert_eq!(live(false, Lifecycle::FirstConfigure), 1);
        assert_eq!(live(true, Lifecycle::Announced), 1);
        assert_eq!(live(false, Lifecycle::Withdrawn), 0);
    }
}
