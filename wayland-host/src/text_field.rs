//! The text field a Linux app has focused, through `zwp_text_input_v3`: each text input's
//! double-buffered state, which window's field the launcher was told about, and the offsets the
//! launcher's UTF-16 numbers become in the protocol's UTF-8 bytes. Pure, so `cargo test` covers
//! it; `android::text_input` speaks the protocol and feeds it.

/// The longest text one `commit_string` or `preedit_string` carries: a Wayland message is at
/// most 4096 bytes, header and length included. Longer typed text goes in several
/// `commit_string` + `done` cycles ([`split_text`]); a longer preedit is cut ([`truncate_text`]).
pub const MAX_TEXT_BYTES: usize = 4000;

/// One text input's protocol state: what its app sent, what the last `commit` applied, and the
/// serial `done` carries back. Pure, so `cargo test` covers the enter, leave and commit rules.
#[derive(Debug, Default)]
pub struct InputState {
    /// Commits the client sent, entered or not: `done` carries it back.
    pub serial: u32,
    pub pending: Pending,
    pub state: Committed,
    /// `enter` was sent for the current focus.
    pub entered: bool,
}

impl InputState {
    pub fn new(entered: bool) -> Self {
        InputState { entered, ..InputState::default() }
    }

    pub fn enter(&mut self) {
        self.entered = true;
    }

    /// A text input that left is disabled until its app enables it again.
    pub fn leave(&mut self) {
        self.entered = false;
        self.state = Committed::default();
        self.pending = Pending::default();
    }

    /// The app's `commit`. Counted even while not entered, so `done` stays in step with the app;
    /// requests between leave and the next enter are ignored, as the protocol says. Returns None
    /// when not entered, else whether this commit enabled the text input (again).
    pub fn commit(&mut self) -> Option<bool> {
        self.serial = self.serial.wrapping_add(1);
        let pending = std::mem::take(&mut self.pending);
        if !self.entered {
            return None;
        }
        let renewed = pending.enable == Some(true);
        self.state.apply(pending);
        Some(renewed)
    }

    /// Whether the launcher may type into this text input.
    pub fn is_active(&self) -> bool {
        self.entered && self.state.enabled
    }

    /// The field this text input is for the launcher, as window `window`'s.
    pub fn field(&self, window: i64) -> Option<Field> {
        self.is_active().then(|| Field { window, hint: self.state.hint, purpose: self.state.purpose })
    }
}

/// `text` cut into pieces of at most `max` bytes, never inside a code point and, where a piece
/// has room to give, not between a character and the combining mark, joiner or variation selector
/// that goes with it. A `max` below 4 bytes is taken as 4.
pub fn split_text(text: &str, max: usize) -> Vec<&str> {
    let max = max.max(4);
    let mut pieces = Vec::new();
    let mut rest = text;
    while !rest.is_empty() {
        if rest.len() <= max {
            pieces.push(rest);
            break;
        }
        let mut at = floor_boundary(rest, max);
        // Keep a cluster whole: step back while the piece would end inside one.
        let mut back = at;
        while back > 0 {
            let next_continues = rest[back..].chars().next().map_or(false, continues_cluster);
            let after_joiner = rest[..back].chars().next_back() == Some('\u{200D}');
            if !next_continues && !after_joiner {
                break;
            }
            back = floor_boundary(rest, back - 1);
        }
        // A cluster longer than the piece is cut at the byte limit instead.
        if back > 0 {
            at = back;
        }
        pieces.push(&rest[..at]);
        rest = &rest[at..];
    }
    pieces
}

/// `text` cut to at most `max` bytes at a code point boundary.
pub fn truncate_text(text: &str, max: usize) -> &str {
    &text[..floor_boundary(text, max)]
}

/// Whether `c` belongs with the character before it: a combining mark, a joiner, a variation
/// selector or an emoji skin tone.
fn continues_cluster(c: char) -> bool {
    matches!(c as u32,
        0x0300..=0x036F | 0x200D | 0xFE00..=0xFE0F | 0x1F3FB..=0x1F3FF | 0x20D0..=0x20FF)
}

/// What a text input sends before its next `commit`; `commit` applies it whole.
#[derive(Debug, Default, Clone, PartialEq, Eq)]
pub struct Pending {
    /// `enable` (true) or `disable` (false) since the last commit.
    pub enable: Option<bool>,
    /// `set_content_type`: the hint bits and the purpose, raw protocol values.
    pub content: Option<(u32, u32)>,
    /// `set_surrounding_text`: the text around the cursor and the cursor's byte offset in it.
    pub surrounding: Option<(String, u32)>,
}

/// A text input's state as of its last `commit`.
#[derive(Debug, Default, Clone, PartialEq, Eq)]
pub struct Committed {
    pub enabled: bool,
    pub hint: u32,
    pub purpose: u32,
    /// The text around the cursor the app last told, and the cursor's byte offset in it; empty
    /// when it told none.
    pub surrounding: String,
    pub cursor: u32,
}

impl Committed {
    /// Applies one `commit`. Enabling or disabling starts from the protocol's initial state
    /// (no content type, no surrounding text) before the rest of the commit applies.
    pub fn apply(&mut self, pending: Pending) {
        if let Some(on) = pending.enable {
            *self = Committed { enabled: on, ..Committed::default() };
        }
        if let Some((hint, purpose)) = pending.content {
            self.hint = hint;
            self.purpose = purpose;
        }
        if let Some((text, cursor)) = pending.surrounding {
            self.cursor = cursor.min(text.len() as u32);
            self.surrounding = text;
        }
    }
}

/// The field the launcher is told about: the focused window's enabled text input.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Field {
    pub window: i64,
    pub hint: u32,
    pub purpose: u32,
}

/// Which field the launcher was last told about, so it hears each change once.
#[derive(Debug, Default)]
pub struct FieldTracker {
    told: Option<Field>,
}

impl FieldTracker {
    /// The field as it stands now (None: no enabled text input on the focused surface). Returns
    /// the window whose field the launcher should hear left, then the field it should hear
    /// focused; both None when nothing changed. A new content type on the same window's field is
    /// told as focused again, without a left first. `renewed`: the app enabled its text input
    /// again in this commit (GTK does on a tap in a field that already has focus, to ask for the
    /// keyboard back), so the field is told focused again even unchanged.
    pub fn update(&mut self, now: Option<Field>, renewed: bool) -> (Option<i64>, Option<Field>) {
        if now == self.told && !(renewed && now.is_some()) {
            return (None, None);
        }
        let left = match (self.told, now) {
            (Some(old), Some(new)) if old.window == new.window => None,
            (Some(old), _) => Some(old.window),
            (None, _) => None,
        };
        self.told = now;
        (left, now)
    }

    /// The window whose field the launcher was last told focused.
    pub fn told(&self) -> Option<i64> {
        self.told.map(|f| f.window)
    }
}

/// Bytes of the `units` UTF-16 code units of `text` that end at byte `cursor`, for
/// `delete_surrounding_text`'s before length. With no surrounding text known each unit counts as
/// one byte, which is right for ASCII.
pub fn bytes_before(text: &str, cursor: u32, units: u32) -> u32 {
    if text.is_empty() {
        return units;
    }
    let end = floor_boundary(text, cursor as usize);
    let mut left = units as usize;
    let mut bytes = 0usize;
    for c in text[..end].chars().rev() {
        if left == 0 {
            break;
        }
        left = left.saturating_sub(c.len_utf16());
        bytes += c.len_utf8();
    }
    bytes as u32
}

/// Bytes of the `units` UTF-16 code units of `text` that start at byte `cursor`, for
/// `delete_surrounding_text`'s after length; ASCII-sized with no surrounding text, as above.
pub fn bytes_after(text: &str, cursor: u32, units: u32) -> u32 {
    if text.is_empty() {
        return units;
    }
    let start = floor_boundary(text, cursor as usize);
    let mut left = units as usize;
    let mut bytes = 0usize;
    for c in text[start..].chars() {
        if left == 0 {
            break;
        }
        left = left.saturating_sub(c.len_utf16());
        bytes += c.len_utf8();
    }
    bytes as u32
}

/// The byte offset in `text` of UTF-16 index `unit` (clamped to the text), for the preedit
/// cursor; -1 (no cursor shown) stays -1.
pub fn utf16_to_byte(text: &str, unit: i32) -> i32 {
    if unit < 0 {
        return -1;
    }
    let mut left = unit as usize;
    let mut bytes = 0usize;
    for c in text.chars() {
        if left == 0 {
            break;
        }
        left = left.saturating_sub(c.len_utf16());
        bytes += c.len_utf8();
    }
    bytes as i32
}

fn floor_boundary(text: &str, at: usize) -> usize {
    let mut at = at.min(text.len());
    while !text.is_char_boundary(at) {
        at -= 1;
    }
    at
}

/// Whether an entered text input is sent `leave` for the surface that lost the keyboard focus:
/// only when that surface is still alive and belongs to the text input's own client. An event
/// that names another client's surface is a protocol error on the compositor's side (the
/// library panics), and a destroyed surface cannot be named at all. The text input stops being
/// entered either way.
pub fn sends_leave(old_alive: bool, same_client: bool) -> bool {
    old_alive && same_client
}

#[cfg(test)]
mod tests {
    use super::*;

    fn enable() -> Pending {
        Pending { enable: Some(true), ..Pending::default() }
    }

    #[test]
    fn nothing_is_committed_before_commit() {
        let c = Committed::default();
        assert!(!c.enabled);
    }

    #[test]
    fn enable_with_content_type_in_one_commit_keeps_the_type() {
        let mut c = Committed::default();
        c.apply(Pending { enable: Some(true), content: Some((0x80, 8)), surrounding: None });
        assert!(c.enabled);
        assert_eq!((c.hint, c.purpose), (0x80, 8));
    }

    #[test]
    fn enable_again_resets_the_old_state() {
        let mut c = Committed::default();
        c.apply(Pending { enable: Some(true), content: Some((1, 2)), surrounding: Some(("ab".into(), 1)) });
        c.apply(enable());
        assert_eq!(c, Committed { enabled: true, ..Committed::default() });
    }

    #[test]
    fn disable_clears_everything() {
        let mut c = Committed::default();
        c.apply(Pending { enable: Some(true), content: Some((1, 2)), surrounding: None });
        c.apply(Pending { enable: Some(false), ..Pending::default() });
        assert_eq!(c, Committed::default());
    }

    #[test]
    fn a_commit_without_enable_keeps_the_enabled_state() {
        let mut c = Committed::default();
        c.apply(enable());
        c.apply(Pending { content: Some((4, 5)), ..Pending::default() });
        assert!(c.enabled);
        assert_eq!((c.hint, c.purpose), (4, 5));
    }

    #[test]
    fn a_cursor_past_the_text_is_clamped() {
        let mut c = Committed::default();
        c.apply(Pending { surrounding: Some(("abc".into(), 99)), ..Pending::default() });
        assert_eq!(c.cursor, 3);
    }

    fn field(window: i64, purpose: u32) -> Field {
        Field { window, hint: 0, purpose }
    }

    #[test]
    fn the_launcher_hears_a_field_once() {
        let mut t = FieldTracker::default();
        assert_eq!(t.update(Some(field(3, 0)), false), (None, Some(field(3, 0))));
        assert_eq!(t.update(Some(field(3, 0)), false), (None, None));
        assert_eq!(t.told(), Some(3));
    }

    #[test]
    fn enabling_again_tells_the_same_field_again() {
        let mut t = FieldTracker::default();
        t.update(Some(field(3, 0)), true);
        assert_eq!(t.update(Some(field(3, 0)), true), (None, Some(field(3, 0))));
        assert_eq!(t.update(None, true), (Some(3), None));
    }

    #[test]
    fn a_field_left_is_told_with_its_window() {
        let mut t = FieldTracker::default();
        t.update(Some(field(3, 0)), false);
        assert_eq!(t.update(None, false), (Some(3), None));
        assert_eq!(t.update(None, false), (None, None));
        assert_eq!(t.told(), None);
    }

    #[test]
    fn focus_moving_to_another_window_leaves_the_old_field_first() {
        let mut t = FieldTracker::default();
        t.update(Some(field(3, 0)), false);
        assert_eq!(t.update(Some(field(4, 0)), false), (Some(3), Some(field(4, 0))));
    }

    #[test]
    fn a_new_content_type_in_the_same_window_is_told_without_leaving() {
        let mut t = FieldTracker::default();
        t.update(Some(field(3, 0)), false);
        assert_eq!(t.update(Some(field(3, 8)), false), (None, Some(field(3, 8))));
    }

    #[test]
    fn utf16_units_become_utf8_bytes_before_the_cursor() {
        // "aé😀|b": é is 2 bytes / 1 unit, 😀 is 4 bytes / 2 units.
        let text = "aé😀b";
        let cursor = (1 + 2 + 4) as u32;
        assert_eq!(bytes_before(text, cursor, 2), 4);
        assert_eq!(bytes_before(text, cursor, 3), 6);
        assert_eq!(bytes_before(text, cursor, 99), 7);
        assert_eq!(bytes_after(text, cursor, 1), 1);
        assert_eq!(bytes_after(text, cursor, 5), 1);
    }

    #[test]
    fn without_surrounding_text_units_count_as_bytes() {
        assert_eq!(bytes_before("", 0, 3), 3);
        assert_eq!(bytes_after("", 0, 2), 2);
    }

    #[test]
    fn a_cursor_inside_a_character_rounds_down() {
        assert_eq!(bytes_before("é", 1, 1), 0);
        assert_eq!(bytes_after("é", 1, 1), 2);
    }

    #[test]
    fn preedit_cursor_is_a_byte_offset() {
        assert_eq!(utf16_to_byte("aé😀", 0), 0);
        assert_eq!(utf16_to_byte("aé😀", 2), 3);
        assert_eq!(utf16_to_byte("aé😀", 4), 7);
        assert_eq!(utf16_to_byte("aé😀", 9), 7);
        assert_eq!(utf16_to_byte("abc", -1), -1);
    }

    // The dispatch rules of `android::text_input`, on the pure state it feeds.

    /// What the launcher hears for one window after a commit, as `text_input_changed` works it out.
    fn hear(t: &mut FieldTracker, input: &InputState, renewed: bool) -> (Option<i64>, Option<Field>) {
        t.update(input.field(5), renewed)
    }

    /// A window destroyed while it had the focus leaves its text input entered with no surface
    /// to name; the next focus is another client's. Neither may be named in a leave.
    #[test]
    fn leave_names_only_a_live_surface_of_the_same_client() {
        assert!(sends_leave(true, true));
        assert!(!sends_leave(true, false));
        assert!(!sends_leave(false, false));
        assert!(!sends_leave(false, true));
    }

    #[test]
    fn a_text_input_made_while_its_client_is_focused_starts_entered() {
        assert!(InputState::new(true).entered);
        assert!(!InputState::new(false).entered);
    }

    #[test]
    fn enabling_after_enter_tells_the_launcher_the_field() {
        let mut input = InputState::new(false);
        let mut t = FieldTracker::default();
        input.enter();
        input.pending.enable = Some(true);
        input.pending.content = Some((0x80, 8));
        let renewed = input.commit().unwrap();
        assert!(renewed);
        assert_eq!(hear(&mut t, &input, renewed), (None, Some(Field { window: 5, hint: 0x80, purpose: 8 })));
    }

    #[test]
    fn leaving_disables_the_field_until_the_app_enables_it_again() {
        let mut input = InputState::new(true);
        let mut t = FieldTracker::default();
        input.pending.enable = Some(true);
        let renewed = input.commit().unwrap();
        hear(&mut t, &input, renewed);
        input.pending.content = Some((1, 2));
        input.leave();
        assert!(!input.entered);
        assert_eq!(input.state, Committed::default());
        assert_eq!(input.pending, Pending::default());
        assert_eq!(hear(&mut t, &input, false), (Some(5), None));
        input.enter();
        assert_eq!(hear(&mut t, &input, false), (None, None));
    }

    #[test]
    fn disabling_tells_the_launcher_the_field_left() {
        let mut input = InputState::new(true);
        let mut t = FieldTracker::default();
        input.pending.enable = Some(true);
        let renewed = input.commit().unwrap();
        hear(&mut t, &input, renewed);
        input.pending.enable = Some(false);
        let renewed = input.commit().unwrap();
        assert!(!renewed);
        assert_eq!(hear(&mut t, &input, renewed), (Some(5), None));
    }

    #[test]
    fn enable_and_disable_in_one_commit_tell_nothing() {
        let mut input = InputState::new(true);
        let mut t = FieldTracker::default();
        input.pending.enable = Some(true);
        input.pending.enable = Some(false);
        let renewed = input.commit().unwrap();
        assert!(!renewed);
        assert!(!input.is_active());
        assert_eq!(hear(&mut t, &input, renewed), (None, None));
    }

    #[test]
    fn the_done_serial_counts_every_commit_even_those_made_while_not_entered() {
        let mut input = InputState::new(false);
        input.pending.enable = Some(true);
        assert_eq!(input.commit(), None);
        assert!(!input.state.enabled, "a commit while not entered applies nothing");
        assert_eq!(input.commit(), None);
        input.enter();
        assert_eq!(input.commit(), Some(false));
        assert_eq!(input.serial, 3);
    }

    #[test]
    fn requests_sent_while_not_entered_do_not_survive_into_the_next_enter() {
        let mut input = InputState::new(true);
        input.pending.enable = Some(true);
        input.leave();
        input.enter();
        input.commit();
        assert!(!input.is_active());
    }

    #[test]
    fn short_text_is_one_piece() {
        assert_eq!(split_text("hello", 4000), vec!["hello"]);
        assert!(split_text("", 4000).is_empty());
    }

    #[test]
    fn long_text_splits_into_pieces_that_rejoin_to_the_text() {
        let text = "ab".repeat(5000);
        let pieces = split_text(&text, MAX_TEXT_BYTES);
        assert!(pieces.len() >= 3);
        assert!(pieces.iter().all(|p| p.len() <= MAX_TEXT_BYTES));
        assert_eq!(pieces.concat(), text);
    }

    #[test]
    fn a_split_never_lands_inside_a_code_point() {
        // 3-byte characters against a 4-byte limit: every cut would land inside one at 4.
        let text = "€".repeat(40);
        let pieces = split_text(&text, 4);
        assert!(pieces.iter().all(|p| p.len() <= 4 && !p.is_empty()));
        assert_eq!(pieces.concat(), text);
        // 4-byte emoji at the 4000 limit.
        let text = format!("a{}", "😀".repeat(2000));
        let pieces = split_text(&text, MAX_TEXT_BYTES);
        assert!(pieces.iter().all(|p| p.len() <= MAX_TEXT_BYTES));
        assert_eq!(pieces.concat(), text);
    }

    #[test]
    fn a_split_keeps_a_combining_mark_with_its_letter() {
        // "ee\u{301}": the accent must not start a piece.
        let text = "aaae\u{301}aaa";
        let pieces = split_text(text, 4);
        assert_eq!(pieces.concat(), text);
        assert!(pieces.iter().all(|p| !p.starts_with('\u{301}')), "{pieces:?}");
    }

    #[test]
    fn a_split_keeps_a_joined_emoji_together_when_it_fits() {
        let family = "👨\u{200D}👩";
        let text = format!("ab{family}cd");
        let pieces = split_text(&text, 12);
        assert_eq!(pieces.concat(), text);
        assert!(pieces.iter().any(|p| p.contains(family)), "{pieces:?}");
    }

    #[test]
    fn a_cluster_longer_than_a_piece_is_still_cut() {
        let text = format!("a{}", "\u{301}".repeat(10));
        let pieces = split_text(&text, 8);
        assert!(pieces.iter().all(|p| p.len() <= 8));
        assert_eq!(pieces.concat(), text);
    }

    #[test]
    fn a_long_preedit_is_cut_at_a_boundary() {
        assert_eq!(truncate_text("abc", 10), "abc");
        assert_eq!(truncate_text("aé", 2), "a");
        assert_eq!(truncate_text("😀😀", 5), "😀");
    }
}
