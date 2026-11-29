//! Touch for clients that never bound wl_touch: the compositor drives their pointer instead, as
//! KWin does. gpui's Wayland backend (herdr's GUI) binds only wl_keyboard and wl_pointer.
//!
//! The choice is made once per touch sequence, at the first finger's down, from whether the
//! touched surface's client holds a wl_touch. A client that does gets real touch, unchanged.
//! For one that does not, the first finger is the pointer: it moves the pointer there and holds
//! the left button until it lifts. A second finger turns the sequence into a two-finger scroll:
//! the button is let go and the pair's vertical travel becomes finger-source axis events, with
//! an axis stop when either lifts. Any other finger is ignored, and once the scroll ends the
//! rest of the sequence goes nowhere. Every group of pointer events ends with a frame.
//!
//! Pure, so the host's tests cover it; `android/host.rs` applies the ops to smithay's pointer.

use crate::protocol::{TOUCH_CANCEL, TOUCH_DOWN, TOUCH_MOVE, TOUCH_POINTER_DOWN, TOUCH_POINTER_UP, TOUCH_UP};

/// One pointer event the host sends, in surface coordinates.
#[derive(Clone, Copy, Debug, PartialEq)]
pub enum PointerOp {
    /// Pointer motion to the point (with enter when the surface under it changes).
    Motion { x: f64, y: f64 },
    /// The left button (BTN_LEFT).
    Button { pressed: bool },
    /// Vertical scroll, finger source; positive scrolls down, so fingers moving up scroll down.
    Axis { vertical: f64 },
    /// The vertical scroll ended (axis_stop).
    AxisStop,
    /// wl_pointer.frame: ends the group.
    Frame,
}

/// Most ops one touch event yields.
pub const MAX_OPS: usize = 4;

/// The ops one touch event yields; a fixed array, so the touch path does not allocate.
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Ops {
    len: usize,
    ops: [PointerOp; MAX_OPS],
}

impl Ops {
    pub const fn new() -> Ops {
        Ops { len: 0, ops: [PointerOp::Frame; MAX_OPS] }
    }

    pub fn as_slice(&self) -> &[PointerOp] {
        &self.ops[..self.len]
    }

    fn clear(&mut self) {
        self.len = 0;
    }

    fn push(&mut self, op: PointerOp) {
        if self.len < MAX_OPS {
            self.ops[self.len] = op;
            self.len += 1;
        }
    }
}

impl Default for Ops {
    fn default() -> Ops {
        Ops::new()
    }
}

/// Where one touch event goes.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Route {
    /// The wl_touch path, as before.
    Touch,
    /// Send the ops through wl_pointer (possibly none: an ignored finger).
    Pointer,
}

#[derive(Clone, Copy, Debug, PartialEq)]
enum Mode {
    /// No sequence, or one this state never saw begin: real touch.
    Idle,
    /// The sequence's client has wl_touch.
    Touch,
    /// The first finger (`primary`, an Android pointer id) holds the left button.
    Pointer { primary: i32 },
    /// Two fingers scroll; `y` is their midpoint's last height.
    Scroll { a: i32, b: i32, y: f64 },
    /// The scroll ended with fingers still down: nothing more until the last lifts.
    Spent,
}

/// One view's touch sequence, touch or emulated pointer.
#[derive(Clone, Copy, Debug)]
pub struct TouchPointer {
    mode: Mode,
}

impl Default for TouchPointer {
    fn default() -> TouchPointer {
        TouchPointer::new()
    }
}

impl TouchPointer {
    pub const fn new() -> TouchPointer {
        TouchPointer { mode: Mode::Idle }
    }

    /// Whether this sequence drives the pointer.
    pub fn emulating(&self) -> bool {
        matches!(self.mode, Mode::Pointer { .. } | Mode::Scroll { .. } | Mode::Spent)
    }

    /// One MotionEvent: `action` (`TOUCH_*`), the index of the acting point in `points`
    /// ((pointer id, x, y) in surface coordinates), and, read only on `TOUCH_DOWN`, whether the
    /// touched surface's client has wl_touch. Fills `out` when the route is `Pointer`.
    pub fn event(&mut self, action: i32, action_index: i32, points: &[(i32, f64, f64)], has_touch: bool, out: &mut Ops) -> Route {
        out.clear();
        let acting = usize::try_from(action_index).ok().and_then(|k| points.get(k)).copied();
        if action == TOUCH_DOWN {
            self.mode = Mode::Idle;
            let Some((id, x, y)) = acting else { return Route::Touch };
            if has_touch {
                self.mode = Mode::Touch;
                return Route::Touch;
            }
            self.mode = Mode::Pointer { primary: id };
            out.push(PointerOp::Motion { x, y });
            out.push(PointerOp::Button { pressed: true });
            out.push(PointerOp::Frame);
            return Route::Pointer;
        }
        let ends = action == TOUCH_UP || action == TOUCH_CANCEL;
        match self.mode {
            Mode::Idle | Mode::Touch => {
                if ends {
                    self.mode = Mode::Idle;
                }
                Route::Touch
            }
            Mode::Pointer { primary } => {
                match action {
                    TOUCH_MOVE => {
                        if let Some((x, y)) = find(points, primary) {
                            out.push(PointerOp::Motion { x, y });
                            out.push(PointerOp::Frame);
                        }
                    }
                    TOUCH_POINTER_DOWN => {
                        out.push(PointerOp::Button { pressed: false });
                        out.push(PointerOp::Frame);
                        match (find(points, primary), acting) {
                            (Some((_, ya)), Some((b, _, yb))) if b != primary => {
                                self.mode = Mode::Scroll { a: primary, b, y: (ya + yb) / 2.0 };
                            }
                            _ => self.mode = Mode::Spent,
                        }
                    }
                    TOUCH_UP | TOUCH_POINTER_UP if acting.map(|p| p.0) == Some(primary) => {
                        if let Some((_, x, y)) = acting {
                            out.push(PointerOp::Motion { x, y });
                        }
                        out.push(PointerOp::Button { pressed: false });
                        out.push(PointerOp::Frame);
                        self.mode = if action == TOUCH_UP { Mode::Idle } else { Mode::Spent };
                    }
                    TOUCH_UP | TOUCH_CANCEL => {
                        out.push(PointerOp::Button { pressed: false });
                        out.push(PointerOp::Frame);
                        self.mode = Mode::Idle;
                    }
                    _ => {}
                }
                Route::Pointer
            }
            Mode::Scroll { a, b, y } => {
                match action {
                    TOUCH_MOVE => {
                        if let (Some((_, ya)), Some((_, yb))) = (find(points, a), find(points, b)) {
                            let mid = (ya + yb) / 2.0;
                            let dy = mid - y;
                            if dy != 0.0 {
                                self.mode = Mode::Scroll { a, b, y: mid };
                                out.push(PointerOp::Axis { vertical: -dy });
                                out.push(PointerOp::Frame);
                            }
                        }
                    }
                    TOUCH_POINTER_UP if acting.is_some_and(|p| p.0 == a || p.0 == b) => {
                        out.push(PointerOp::AxisStop);
                        out.push(PointerOp::Frame);
                        self.mode = Mode::Spent;
                    }
                    TOUCH_UP | TOUCH_CANCEL => {
                        out.push(PointerOp::AxisStop);
                        out.push(PointerOp::Frame);
                        self.mode = Mode::Idle;
                    }
                    _ => {}
                }
                Route::Pointer
            }
            Mode::Spent => {
                if ends {
                    self.mode = Mode::Idle;
                }
                Route::Pointer
            }
        }
    }
}

fn find(points: &[(i32, f64, f64)], id: i32) -> Option<(f64, f64)> {
    points.iter().find(|p| p.0 == id).map(|p| (p.1, p.2))
}

#[cfg(test)]
mod tests {
    use super::*;
    use PointerOp::*;

    fn ev(t: &mut TouchPointer, action: i32, index: i32, points: &[(i32, f64, f64)], has_touch: bool) -> (Route, Vec<PointerOp>) {
        let mut out = Ops::new();
        let route = t.event(action, index, points, has_touch, &mut out);
        (route, out.as_slice().to_vec())
    }

    #[test]
    fn a_client_with_touch_keeps_real_touch_for_the_whole_sequence() {
        let mut t = TouchPointer::new();
        assert_eq!(ev(&mut t, TOUCH_DOWN, 0, &[(0, 1.0, 2.0)], true), (Route::Touch, vec![]));
        assert_eq!(ev(&mut t, TOUCH_POINTER_DOWN, 1, &[(0, 1.0, 2.0), (1, 5.0, 5.0)], false), (Route::Touch, vec![]));
        assert_eq!(ev(&mut t, TOUCH_MOVE, 0, &[(0, 1.0, 3.0), (1, 5.0, 6.0)], false), (Route::Touch, vec![]));
        assert_eq!(ev(&mut t, TOUCH_POINTER_UP, 1, &[(0, 1.0, 3.0), (1, 5.0, 6.0)], false), (Route::Touch, vec![]));
        assert_eq!(ev(&mut t, TOUCH_UP, 0, &[(0, 1.0, 3.0)], false), (Route::Touch, vec![]));
        assert!(!t.emulating());
    }

    #[test]
    fn a_tap_without_touch_is_a_left_click_at_the_point() {
        let mut t = TouchPointer::new();
        assert_eq!(
            ev(&mut t, TOUCH_DOWN, 0, &[(3, 10.0, 20.0)], false),
            (Route::Pointer, vec![Motion { x: 10.0, y: 20.0 }, Button { pressed: true }, Frame])
        );
        assert!(t.emulating());
        assert_eq!(
            ev(&mut t, TOUCH_UP, 0, &[(3, 11.0, 20.0)], false),
            (Route::Pointer, vec![Motion { x: 11.0, y: 20.0 }, Button { pressed: false }, Frame])
        );
        assert!(!t.emulating());
    }

    #[test]
    fn a_drag_without_touch_moves_the_pressed_pointer() {
        let mut t = TouchPointer::new();
        ev(&mut t, TOUCH_DOWN, 0, &[(0, 0.0, 0.0)], false);
        assert_eq!(ev(&mut t, TOUCH_MOVE, 0, &[(0, 4.0, 5.0)], false), (Route::Pointer, vec![Motion { x: 4.0, y: 5.0 }, Frame]));
        assert_eq!(ev(&mut t, TOUCH_MOVE, 0, &[(0, 6.0, 7.0)], false), (Route::Pointer, vec![Motion { x: 6.0, y: 7.0 }, Frame]));
    }

    #[test]
    fn the_choice_is_made_at_the_down_and_kept() {
        // has_touch is read only at the first finger's down.
        let mut t = TouchPointer::new();
        ev(&mut t, TOUCH_DOWN, 0, &[(0, 0.0, 0.0)], false);
        assert_eq!(ev(&mut t, TOUCH_MOVE, 0, &[(0, 1.0, 1.0)], true).0, Route::Pointer);
        ev(&mut t, TOUCH_UP, 0, &[(0, 1.0, 1.0)], false);
        // The next sequence decides afresh.
        assert_eq!(ev(&mut t, TOUCH_DOWN, 0, &[(0, 0.0, 0.0)], true).0, Route::Touch);
    }

    #[test]
    fn cancel_lets_the_button_go() {
        let mut t = TouchPointer::new();
        ev(&mut t, TOUCH_DOWN, 0, &[(0, 0.0, 0.0)], false);
        assert_eq!(ev(&mut t, TOUCH_CANCEL, -1, &[], false), (Route::Pointer, vec![Button { pressed: false }, Frame]));
        assert!(!t.emulating());
    }

    #[test]
    fn cancel_on_a_touch_sequence_stays_touch() {
        let mut t = TouchPointer::new();
        ev(&mut t, TOUCH_DOWN, 0, &[(0, 0.0, 0.0)], true);
        assert_eq!(ev(&mut t, TOUCH_CANCEL, -1, &[], false).0, Route::Touch);
    }

    #[test]
    fn two_fingers_scroll_and_stop_when_one_lifts() {
        let mut t = TouchPointer::new();
        ev(&mut t, TOUCH_DOWN, 0, &[(0, 10.0, 100.0)], false);
        // The second finger lets the button go before scrolling starts.
        assert_eq!(
            ev(&mut t, TOUCH_POINTER_DOWN, 1, &[(0, 10.0, 100.0), (1, 30.0, 120.0)], false),
            (Route::Pointer, vec![Button { pressed: false }, Frame])
        );
        // Midpoint 110 -> 100: fingers up 10 scroll down 10.
        assert_eq!(
            ev(&mut t, TOUCH_MOVE, 0, &[(0, 10.0, 90.0), (1, 30.0, 110.0)], false),
            (Route::Pointer, vec![Axis { vertical: 10.0 }, Frame])
        );
        // Midpoint 100 -> 105: fingers down 5 scroll up 5.
        assert_eq!(
            ev(&mut t, TOUCH_MOVE, 0, &[(0, 12.0, 95.0), (1, 30.0, 115.0)], false),
            (Route::Pointer, vec![Axis { vertical: -5.0 }, Frame])
        );
        // Sideways only: nothing.
        assert_eq!(ev(&mut t, TOUCH_MOVE, 0, &[(0, 40.0, 95.0), (1, 60.0, 115.0)], false), (Route::Pointer, vec![]));
        assert_eq!(
            ev(&mut t, TOUCH_POINTER_UP, 0, &[(0, 40.0, 95.0), (1, 60.0, 115.0)], false),
            (Route::Pointer, vec![AxisStop, Frame])
        );
        // The rest of the sequence goes nowhere.
        assert_eq!(ev(&mut t, TOUCH_MOVE, 0, &[(1, 60.0, 50.0)], false), (Route::Pointer, vec![]));
        assert_eq!(ev(&mut t, TOUCH_UP, 0, &[(1, 60.0, 50.0)], false), (Route::Pointer, vec![]));
        assert!(!t.emulating());
    }

    #[test]
    fn a_third_finger_is_ignored() {
        let mut t = TouchPointer::new();
        ev(&mut t, TOUCH_DOWN, 0, &[(0, 0.0, 0.0)], false);
        ev(&mut t, TOUCH_POINTER_DOWN, 1, &[(0, 0.0, 0.0), (1, 0.0, 20.0)], false);
        let three = [(0, 0.0, 0.0), (1, 0.0, 20.0), (2, 50.0, 50.0)];
        assert_eq!(ev(&mut t, TOUCH_POINTER_DOWN, 2, &three, false), (Route::Pointer, vec![]));
        // Only the scrolling pair counts for the midpoint.
        let moved = [(0, 0.0, 4.0), (1, 0.0, 24.0), (2, 50.0, 500.0)];
        assert_eq!(ev(&mut t, TOUCH_MOVE, 0, &moved, false), (Route::Pointer, vec![Axis { vertical: -4.0 }, Frame]));
        assert_eq!(ev(&mut t, TOUCH_POINTER_UP, 2, &moved, false), (Route::Pointer, vec![]));
    }

    #[test]
    fn the_whole_scroll_ending_at_once_stops_the_axis() {
        let mut t = TouchPointer::new();
        ev(&mut t, TOUCH_DOWN, 0, &[(0, 0.0, 0.0)], false);
        ev(&mut t, TOUCH_POINTER_DOWN, 1, &[(0, 0.0, 0.0), (1, 0.0, 20.0)], false);
        assert_eq!(ev(&mut t, TOUCH_CANCEL, -1, &[], false), (Route::Pointer, vec![AxisStop, Frame]));
        assert!(!t.emulating());
    }

    #[test]
    fn a_sequence_never_seen_starting_stays_touch() {
        let mut t = TouchPointer::new();
        assert_eq!(ev(&mut t, TOUCH_MOVE, 0, &[(0, 1.0, 1.0)], false).0, Route::Touch);
        assert_eq!(ev(&mut t, TOUCH_UP, 0, &[(0, 1.0, 1.0)], false).0, Route::Touch);
    }

    #[test]
    fn no_op_list_overflows() {
        let mut out = Ops::new();
        for _ in 0..10 {
            out.push(Frame);
        }
        assert_eq!(out.as_slice().len(), MAX_OPS);
    }
}
