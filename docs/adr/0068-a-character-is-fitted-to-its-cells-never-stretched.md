---
status: accepted
date: 2026-12-22
---

# A character is fitted to its cells, never stretched

A terminal gives every character one cell or two, but fonts and fallback fonts draw many characters
at another width. Since 2017 Termux stretched or squeezed such a character sideways, alone, in a draw
of its own. Symbols, Chinese, Japanese, Korean and proportional fonts looked distorted, and a screen
of them was slow. Sized text (OSC 66) had a second drawing path with other rules.

We decided, with the developer (2026-12-22, issue #548):

1. **Both axes change together, or neither does.** One rule, `GlyphFit`, serves plain cells and sized
   text, on both terminal engines:
   - it fits exactly: drawn as it is;
   - too wide: a symbol may use the blank cell after it, anything else shrinks evenly;
   - too narrow: it keeps its size and is centred;
   - Chinese, Japanese and Korean grow evenly to fill their cells, never past the line height.
2. **A symbol that takes the blank after it starts at its own cell,** so lists stay in line. A symbol
   right after another does not spread, so `★★★` keeps one size. Box drawing is not a symbol.
3. **Letters stay on the baseline.** East Asian characters, symbols and emoji change size around
   their own middle.
4. **Neighbours with the same correction share one draw,** through letter spacing with subpixel and
   linear text on. Scripts that join or reorder are left out of the sharing.
5. **Widths are remembered** in a fixed table of 1024 entries per renderer (`AdvanceCache`, 8 KB).
6. **One rule says where a character ends in sized text** (`KittyTextSizing.characterEnd`), for
   counting, cutting and drawing.
7. **Ligatures are one switch,** "Join symbols like -> and !=". A joined sign always splits under the
   cursor, so the old "always" and "under the cursor" choices drew the same picture. Off clears
   `calt`, `liga` and `clig`, and leaves out the style sets a font keeps its ligatures in
   (`ligatureFeatures` in the font catalog). Config files keep all three words.

Considered:
- Keeping the sideways stretch: rejected; it is the distortion people see.
- Placing every glyph ourselves (`TextRunShaper` and `Canvas.drawGlyphs`): rejected; slower for plain
  text in a quick test, and Android 12 only.
- Our own GPU glyph atlas, as kitty and Ghostty have: rejected without a test. Android already keeps
  one and we replay unchanged rows, and a separate GPU surface would have to be fitted into the glass,
  blur and animations.
- Raising the minimum Android version: rejected; the costs come from the grid, not the version.
- Right-to-left Arabic with joined letters: left out. It touches the cursor, selection and copying, so
  it is a project of its own.

Costs we accept:
- Chinese, Japanese and Korean stand taller than the Latin text beside them.
- A symbol can change size when the blank after it is typed over.
- A bold face wider than the regular one is drawn smaller.
- Proportional fonts still look loose on a grid.
- A plain English screen records about 4% slower (0.02 ms on pong). Cyrillic records 4 times faster
  and Chinese/Japanese almost 7 times.

Measurements, findings and the known gaps: `docs/research/font-drawing-2026-12-22.md`.
