---
status: accepted
date: 2026-10-27
supersedes: the 2026-10-10 rule in ChromeInk.veilCeiling255 ("every surface is exactly the glass its Look and sliders say; legibility is the ink's job")
---

# Legibility is one contract: a pair table, solved against a bounded ground

On 2026-10-25 a tester (Lamgerr) reported that termux-change-repo's mirror list was pale red on
light grey and barely visible. Reproduced on 2026-10-27: dialog fills its box with ANSI white
(slot 7) and draws red and blue on it. In our dark recipe, slots 1–6 and slot 7 are both at HCT
tone 80, so red on white is 1.00:1 in a unit test and 1.00–1.01:1 in pong's pixels. The
developer's own long-standing complaint, grey text lost on glass, has a second cause. The palette
is solved against one colour, the *mean* of the wallpaper under the pane, while the ground under
one pane on pong spans tone 24 to 67. Over the bright patch the grey reads 1.18:1 and body text
2.29:1.

Each fix so far moved one pair against one ground: grey per contrast level (410458fea), accents
against the background, the foreground against glass. Every pair nobody listed stayed unguarded,
and every ground the mean did not describe stayed unmeasured. So the same class of bug keeps
coming back.

We decided that legibility is a single contract with three parts.

1. **A pair table.** Every (ink, ground, floor) the terminal promises is listed in one place, and
   the palette solver holds every slot to every pair it appears in, in both recipes and at every
   Contrast level. The table is at kitty parity: the foreground, accents (1–6, 9–14) and grey (8)
   on the background; black, red and blue (0, 1, 4) on ANSI white at 3:1, which is what
   dialog and whiptail draw; white and bright white (7, 15) on ANSI black. Green and yellow on white are
   exempt, as they are in kitty, xterm and upstream Termux. The exported palettes
   (colors.properties, kitty, noctalia) are the same solved palette.
2. **A bounded ground.** Glass that carries text gets an *even-out* stage after blur and frost,
   before tint, opacity and grain. It narrows the wallpaper's lightness range around its own
   average, and moves the average only as far as the ink needs. Its strength comes from the
   Contrast level. The sampler reports the band's two ends, not a mean, and the palette solves
   against both. The ground can no longer fall outside what was solved for.
3. **One test grid.** Every pair, over a set of seed themes × Softer, Default and Harder × opaque
   and both glass band ends, fails with the pair and its ratio. A device card (a script that
   prints the pairs, measured from a screenshot) is the device check.

Consequences:

- **The sliders keep their meaning.** Blur, Grain, Tint and Opacity remain exactly what the user
  set. Even-out acts on the wallpaper beneath them and has less to do as Opacity rises, and
  nothing at 100%. This keeps what the 10-10 rule protected (no hidden veil, and the terminal no
  darker than the keyboard, since every text-bearing band takes the same stage) while removing
  "legibility is only the ink's job", which a mean-solved palette cannot honour on a wallpaper
  with both dark and bright patches.
- **Contrast is the one legibility knob.** It sets the floors and the even-out width. No slider is
  added.
- **The polarity flip stays.** Over a light wallpaper the band moves toward the light side and the
  palette takes the light recipe. Because both recipes hold the whole pair table, a flip cannot
  reintroduce the dialog bug.
- **Dark-mode accents get darker and more saturated** (around tone 46–50, close to kitty's red and
  blue) and ANSI white gets lighter (toward tone 88). Bright slots stay light.
- **Rejected:** a fixed dark band under every pane (darker than the sliders say), and a veil sized
  by the brightest patch (the hidden veil back, darkening the whole pane for one cloud). Both
  break the sliders' contract.
- **Fallback:** even-out runs as AGSL on Android 13+ and as a CPU pass over the cached pre-blurred
  frame below that, recomputed only when an input changes, so every supported Android gets the
  same guarantee. A Developer switch turns it off for comparison, and is removed after one
  release.

Spec: project-docs/active/legibility-contract-2026-10-27.md. Research:
project-docs/reference/terminal/material-terminal-palette-research-2026-10-27.md.

Amendment (2026-10-27): **Bare widgets are the one exception.** A widget the user set to Bare
draws nothing behind itself, so the contract cannot bound its ground. Its ink is still toned and
flipped against the wallpaper it stands on, but on a busy wallpaper it may fall short of the floor.
The user chose fully clear over the soft dim that used to keep it legible.

Amendment (2026-10-27): **The terminal's Opacity slider stays the user's.** At 0% even-out is off
(plain glass, today's mean ground and floors), and below the default 34% its strength scales down
linearly with Opacity; the text may then fall short of the floor, which is the user's choice.
Decided 2026-10-27.

Amendment (2026-11-17): **The correction is measured at rest and kept per page.**
[ADR 0029](0029-each-glass-surface-keeps-one-picture.md) section 9: the glass service keeps one
correction per page and band, measured at the page's rest position and measured again only when the
wallpaper, the palette, light or dark, or the band's rest rectangle changes. A crossing blends two
stored values and measures nothing. The strength still follows the terminal's Opacity as above.

Amendment (2026-11-20): **One measurement of the whole wallpaper is the default; Adaptive legibility
is the per-item mode.** Measuring under each item made a widget or a Home float change its glass and
its ink when it was moved, and one Home float over a bright patch changed the palette of every pane.
The developer found that surprising: people do not expect what they place to change. So:

- By default the lightness range and the ink are measured once from the whole still wallpaper
  picture, and every text-bearing surface (panes, Home floats, widgets, dock, keyboard, status bar,
  strip) takes its legibility correction, its ink tone and, for the terminal, its palette ground
  from that one measurement. Any item's own range lies inside the whole picture's, so the floors
  still hold. It is measured again only when the wallpaper or the scheme changes; a moving wallpaper
  is measured from its still picture and never while it moves.
- **Adaptive legibility** (Global and Terminal cards, one stored value, off by default) puts each
  item back on the wallpaper behind itself. This replaces "Contrast is the one legibility knob":
  Contrast still sets the floors and the width, the switch sets where the ground is measured.
- Every install moves to the shared default, upgraded ones too.
- Widget glass takes the correction in both modes (it had none), scaled by the widget glass's own
  Opacity by the rule the terminal uses. Bare widgets take the shared ink in the default mode; the
  10-27 amendment above describes them only with Adaptive legibility on.
- The page bar's pill is a widget surface: it wears a widget's card, lift, veil and even-out
  (`WidgetBody`), so its ink is solved on the body it draws. The dock's page capsules take the
  bare-text ink of the wallpaper behind them where they stand over it, the dock's ink on the slab.
- The Developer switch "Even out glass" is removed.
- Known gap, not fixed by this: with Adaptive legibility on, the sampler does not follow the
  wallpaper's scroll between Home pages.

Amendment (2026-12-01, #500): **Contrast is on the Global card and reaches every band.** Edit mode's
Global card holds Contrast (Softer, Default, Harder) under Reading, the one reading control; the
Workspace card no longer has it. The stored choice is the one it always was (`terminal.contrast`),
and it now sets every chrome band's targets as well as the terminal's palette and even-out width
(`LegibilityLevel.of` reads it instead of always answering Default, which it had done since
2026-10-05). Default changes nothing, so an install on Default sees nothing move. Adaptive
legibility stays the switch for where the ground is measured.

Amendment (2026-12-17): **Contrast and Adaptive legibility change ink only.** Neither moves any
glass: Contrast sets the ink's targets and the even-out width, Adaptive legibility where the ground
is measured. Only **Thicker glass behind text** changes glass, by lifting Opacity floors (ADR 0031,
"Glass tiers").

Amendment (2026-12-31, #564): **The terminals' windows had neither measurement, and now have both.** Since the panes
became windows nothing measured what their text stands on: the palette and the contrast floor used Android's
description of the wallpaper, kept from an earlier start and perhaps of another wallpaper, and Adaptive legibility
changed no terminal at all. `WindowWallpaper` is the one place that answers it now, and a window tells its terminal
as it puts on its ground. The developer chose:

- **Off, one measurement**, as decided on 2026-11-20: a terminal's colours are the same in every window and wherever
  it is moved. The sentence above that "the floors still hold" is wrong for a wallpaper with bright and dark parts:
  the measurement is a mean, and coloured text over a part far from it falls short. The switch is the answer to that.
- **On, each window measures behind itself**, where it stands with its place in front and nothing moving, so the
  known gap about the wallpaper's scroll is closed for windows (it stays for widgets on Home's later pages). The
  text is held to the darkest or the lightest of its window, whichever plain text reads worse on (a fiftieth of the
  window at either end left out); the lift of Thicker glass behind text takes the
  window's mean, as a lift sized by the brightest part was rejected above. The palette stays one for all terminals and
  is always built on the one measurement.
- **What is not promised:** over a window with both bright and dark parts, in a see-through Look by day, no ink may
  read on all of them (`TerminalTextReadsOnGlassTest`).

Amendment (2026-12-31, #564, second): **A terminal is no longer an even-out surface.** Every terminal is a window or a
Float now, and the even-out, the veil and the shared ink the terminal panes had were asked for by nothing: a build that
logged them ran them no time in two walks through the app, by day and by night. That code is gone, so where the text
above says "pane" or "panes" about the even-out or the veil, read the surfaces that still have it: Home's widgets, the
keyboard and the app drawer. A terminal's legibility is its palette and the floor its text is held to, both on what
`WindowWallpaper` answers.
