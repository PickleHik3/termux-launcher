# Space-bar places dock — spec (grilled with the developer 2026-11-09)

A glass dock that opens from a held space bar on the in-app keyboard, for moving between places
(Home, Terminal, Display, Assistant) and their windows. Replaces, for now, the parked status-bar /
extra-keys navigation redesign.

## Opening
- Any page where the in-app keyboard is up (Home only when it is up there).
- Hold space still. About 150 ms after touch-down a fill starts at the touch x and grows both ways
  to the key's ends; full at 600 ms (today's long-press timeout) and the dock opens.
- Moving past the touch slop before 600 ms cancels the fill and runs today's swipe unchanged
  (w/e cursor sliders, n command palette, nw/ne previous/next window, s layout switch).
- Held space no longer auto-repeats while the feature is on.
- Haptics: three light ticks rising in strength during the fill; a crisp double click when the dock
  opens (unique to this gesture); a light tick on crossing onto a cell; a firm click on commit.
  VibrationEffect.Composition primitives on API 30+, predefined effects/HapticFeedbackConstants
  fallback; follows the system haptics setting.
- Reduced motion: fill and cell lift are instant.

## Layout
- Inside the keyboard, just above the space row, covering the letter rows; never outside the
  keyboard's bounds. Glass in the keyboard's own glass / Base look.
- Place row (bottom of the dock): Home, Terminal, Display, Assistant, always these four in this
  order, glyphs as on the extra keys (house, , , ic_wall_assistant).
- Window columns stacked above their place glyph, all visible at once:
  - Terminal: its windows/sessions, labelled as on the window bar.
  - Display: running X11 apps (window titles/app names). Display not running: one "Start display"
    cell.
  - Home: no column. Assistant: no column.
- Overflow: a column fills the dock height; its top cell becomes "+N", which opens that place's full
  window list (Terminal: today's session browser; Display: its app/window list).

## Targets
- Home glyph: the default start page if it is a Home page; the only Home page if there is one;
  otherwise Home 1.
- Terminal glyph: the Terminal page at its current window. A terminal window cell: that window.
- Display glyph: the last-used Display page. An app cell: its page, its window raised. "Start
  display": starts the display (explicit user action).
- Assistant glyph: the Assistant page.
- Missing place (no Assistant page / no Display page): glyph shown dimmed; releasing on it adds the
  page — Assistant via the existing AssistantEntry path (after Home 1, Undo snackbar); Display adds a
  Display page showing its Start screen without starting the display.
- Current place glyph lit, current window underlined; releasing on the current window just closes.

## Interaction
- Under the finger: the cell glows in its place's colour (PlaceSwitchGlyph colours), scales ~1.12,
  and a small name label shows above the finger.
- Release on a cell: go there (firm click), dock closes.
- Release elsewhere: dock stays open for taps.
- Back closes it. A tap outside the dock, including on keyboard keys, closes it without typing.
- Command palette entry "Places" opens the same dock (accessibility, no long press needed).
  TalkBack: cells are focusable buttons with their names.

## Setting
- "Hold space for places" in Keyboard settings, on by default. Off restores today's held-space
  behaviour. Settings pages are fragile: add the row only.
