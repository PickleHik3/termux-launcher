# How the terminal draws fonts, and what is missing (2026-12-22)

Question: why some fonts and characters look wrong, and what drawing rule would make any font work
out of the box without costing speed. Asked before adding DotMatrix to the font picker.

**Status:** built and merged the same day (issue #548). The decision is ADR 0068. "The result" and
"Known gaps" below describe the shipped code. The sections after them are the research from before it,
where "now" means the old code.

## The result

Time to record one full 48 x 40 screen on pong (Nothing Phone 2, Android 16), with the row cache off:
the worst case, not a normal frame, and without GPU time. Six runs of each version in turn, the order
swapped each round, phone idle and cool. Median of 12 samples; every sample was itself the median of
40 frames.

| Screen of | Before | After | |
|---|---|---|---|
| Plain English | 0.51 ms | 0.53 ms | 4% slower |
| Cyrillic | 2.10 ms | 0.52 ms | 4.0x faster |
| Chinese/Japanese | 3.27 ms | 0.49 ms | 6.7x |
| Korean with spaces | 3.31 ms | 1.55 ms | 2.1x |
| Symbols mixed with text | 2.26 ms | 1.85 ms | 1.2x |
| Emoji mixed with text | 2.14 ms | 2.01 ms | 1.1x |
| DotMatrix Sans (proportional) | 3.92 ms | 3.52 ms | 1.1x |
| Arabic | 5.42 ms | 4.57 ms | 1.2x |

The plain English cost is real: it showed in every sample. To run it again, use the files in
`font-drawing-2026-12-22/bench/`: `build.sh` makes one app from the old classes and one from the new,
`run-on-device.sh` runs them in turn and `stat.py` reads the output.

An emulator on a busy machine (load about 50) had shown larger gains for symbols, emoji and Arabic.
Trust the phone.

## Learned while building

- Android rounds widths to whole pixels unless `SUBPIXEL_TEXT_FLAG` and `LINEAR_TEXT_FLAG` are set.
  Without them a shared run of Chinese could drift a pixel per character.
- A character resized on the baseline looks too high or too low. The middle of the em box, 0.38 em
  above the baseline, is the point to resize around.
- ⚠️ and ❤️ are a text symbol plus the emoji selector. Measure them with the selector, or they seem to
  fit and squeeze the word they stand in.
- Some fonts keep ligatures in style sets, not in `calt`. Monaspace joined `!=` with `calt`, `liga`
  and `clig` all off, because our own catalog turned its style sets on. The tested picker fonts and
  DotMatrix Code separate fully with those left out; Iosevka Term was not tested.
- Font changes did not reach open terminals: `TermuxActivity.getTerminalPaneViews()` had returned an
  empty list since 2026-12-15. This is probably why the ligature setting never seemed to do anything.
  Fixed with the rest.
- Code points are not characters: sized text split 👍🏽 and family emoji until it counted whole
  characters.

## Known gaps

- Standard engine: when a two-cell character (Chinese, a flag) does not fit at the end of a row and
  wraps, the empty cell it leaves stays in the text as a space once the pane is wide again
  (`TerminalBuffer.resize`). Not part of drawing.
- Sized text with `w` set still draws Hindi conjuncts, decomposed Hangul and tag flags (England) in
  parts. Using `GraphemeClusterer`, as plain cells do, would give both one rule.
- Sized text: a symbol with the emoji selector (⚠️) does not use the blank after it.
- Monaspace with ligatures already off before the update keeps joining until the switch is flipped
  once, because its config file is only rewritten on a change.
- A font whose ligature has another width than its characters is drawn word by word.
- Arabic is still drawn letter by letter, left to right.
- Nothing was checked on an old Android version. Letter spacing on Android 8 and 9 is the thing to
  look at.

## Research before the change

Compared with kitty `2db6238` and Ghostty `8f8705b`. Measured with the real `TerminalRenderer` on an
Android 16 emulator (x86_64) and in Robolectric native graphics. The prototype was thrown away; its
picture is `font-drawing-2026-12-22/now-vs-prototype.png`, and it did not yet grow Chinese, Japanese
and Korean.

## The cause

`TerminalRenderer.drawTextRunConfigured` ends with `canvas.scale(runWidthColumns / mes, 1.f)`
(Termux, 2017). A character whose advance differs from its cells by over 1% is stretched or squeezed
sideways, alone, in a draw of its own. kitty shrinks both axes together and only when the glyph is too
wide (`freetype.c`, `render_bitmap`). Ghostty sizes fallback fonts to match (`Collection.zig`,
`scaleFactor`, default `ic_width`) and fits symbols evenly (`generic.zig`, `.size = .fit`).

## Findings

| # | What is wrong | Evidence |
|---|---|---|
| 1 | Off-width characters are distorted sideways: wide symbols, Chinese/Japanese/Korean, proportional fonts, a bold face of another width | rendered on Android 16 |
| 2 | Only private-use icons may spread over the blank after them. kitty and Ghostty let ordinary symbols do it too | code; prototype |
| 3 | Each off-width character is a separate draw | 960 draws for a CJK screen against 41 for Latin |
| 4 | Widths beyond ASCII are measured again for every cell | Cyrillic 5.0-5.5 ms a screen against 0.8 for ASCII, same 41 draws |
| 5 | Arabic letters never join and run left to right | rendered on Android 16 |
| 6 | OSC 66: text is cut to `w` cells ignoring `n/d`, so `n=1:d=2:w=1;ab` keeps only `a` | rendered; spec's own example |
| 7 | OSC 66: `n >= d` enlarges the text past its block; the spec applies the fraction only when `n < d` | rendered |
| 8 | OSC 66 blocks have their own drawing path: a wide emoji is cut in half, ligatures ignore the off setting, box lines come from the font | first two rendered, third from code |
| 9 | "Turn ligatures off" clears only `calt`. Monaspace Neon still joins `!=` and `//` through another default feature | HarfBuzz on 8 of the 9 picker fonts with ligatures; Iosevka Term not tested |
| 10 | "Keep ligatures" breaks one under the cursor or a selection edge, as "break under cursor" does. kitty keeps it whole; Ghostty breaks it | rendered |

Checked and fine: cell widths are whole pixels on Android 16 for JetBrains Mono, DotMatrix Mono and
the system font at 8 sizes, so there is no uneven spacing or wrong cell size reported to programs.
Not checked: a percentage `modify_font cell_width`, which can still make a fractional cell.

## Prototype timings

Median time to record one full 48 x 40 screen. Emulator numbers: read the ratios, not the values.

| Screen | Draws now | Draws new | Now | New |
|---|---|---|---|---|
| ASCII, JetBrains Mono | 41 | 41 | 0.8 ms | 0.75 ms |
| Cyrillic, system font | 41 | 41 | 5.0-5.5 ms | 0.7 ms |
| Chinese/Japanese | 960 | 41 | 9.9-11.9 ms | 0.8 ms |
| Proportional (DotMatrix Sans) | 1920 | 1920 | 5.9-12.7 ms | 5.5 ms |

The proportional range is mostly warm-up, so count it as no gain. Arabic and symbols were timed "now"
only while cold, so no ratio is claimed for them.

## The rule as proposed

One fit rule, used by plain cells and OSC 66 blocks alike:

1. Exact width: batch as today.
2. Too wide: use the blank after it if it is a symbol, otherwise shrink both axes together.
3. Too narrow: keep the shape and centre it. For CJK, grow both axes to fill two cells, bounded by
   the line height, as Ghostty does. The prototype centres without growing; growing is untested.
4. Neighbours with the same correction share one draw.
5. Remember each character's width per face in a small fixed table.

Arabic needs more than fitting: right-to-left ordering plus joined runs. kitty has added both.
It touches the cursor, selection and copying, so it is a project of its own.

## Is there a more modern way?

Two alternatives were weighed the same day.

- **Per-glyph drawing (`TextRunShaper` + `Canvas.drawGlyphs`, Android 12+).** Timed on a slower CPU-only
  emulator, warm, one 48 x 40 screen: ASCII 9.2 ms against 2.3 ms for today's runs; proportional 9.4 against
  11.7; CJK 5.1 against 15.0. It is slower for plain text and the app supports Android 8, so shared
  runs stay the better default. A naive test: it shaped every row afresh and cached nothing.
  A second test remembered each glyph's id and width, so nothing was shaped again. The emulator was busy
  and the numbers noisy, last two of three passes: ASCII 9-19 ms placed against 0.4-0.7 as one
  `drawTextRun` a row; CJK 5 ms placed against 0.5 with letter spacing; proportional 5-21 ms placed
  against 47 for today's renderer. So placing glyphs could only help proportional fonts, and a runtime check for
  Android 12 is enough for that.
- **Our own GPU glyph atlas, as kitty and Ghostty have.** Not tried. Android already keeps glyphs in a
  GPU atlas and we replay unchanged rows, while a separate GPU surface would have to be fitted into the
  glass, blur and animations.

## What the rule costs

- CJK enlarged to fill its cells stands taller than the Latin text beside it.
- A symbol can change size when the blank after it is typed over, and a spread one can sit against
  the next character. Columns never move.
- A bold face wider than the regular one is drawn smaller, not squashed.
- Proportional fonts still look loose on a grid and gain no real speed.
- The prototype shares CJK draws through letter spacing, whose placement varies by Android version;
  the real change must be checked on old and new Android.

## Engines and Android versions

- Both engines draw through `TerminalRenderer`, so the fit rule, the width memory and the ligature
  switch reach both. OSC 66 blocks exist only on Standard; Fast writes the text back as plain text
  (`ghostty_jni.c`, `GhosttyContent.textBlockAt` returns null), so findings 6-8 are Standard only.
- Raising the minimum Android version removes none of the costs above: they come from fitting
  characters to a grid. Row recordings need Android 10 and placed glyphs Android 12, and both can be
  chosen at runtime. Right-to-left drawing (`drawTextRun`, `isRtl`) has been there since Android 6.

## The ligature setting

The wiring works: with Maple Mono, "Always shaped" and "Un-fuse under the cursor" draw the same picture
because of finding 10, and "Off" separates the signs. The labels are config words, and the Preview
sample does not show the effect. Decided 2026-12-22: one switch, "Join symbols like -> and !=",
with the signs in the preview; a joined sign always splits under the cursor.

Not in the prototype: findings 5, 7, 8, 9 and 10.
