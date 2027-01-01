---
status: accepted
date: 2026-12-28
amends: 0070 (points 1 and 5 for TFT and Starfield), 0074 (the colours of point 1, and what TFT and Starfield wear)
amended-by: 0080 (§3: the Assistant's page is a screen too)
---

# Every screen effect dresses the controls, and a CRT's have a style of their own

[ADR 0074](0074-a-crt-makes-the-chrome-a-television-set.md) made the chrome a television's case,
in plastic worked out from the theme, and left TFT and Starfield with the glass of
[ADR 0070](0070-a-screen-effect-is-one-layer-over-the-screen.md). The theme's plastic looked like
the theme and not like equipment, and beside a TFT or Starfield pane the glass Dock, keyboard and
palette looked like another app's. The developer picked the looks below from a study on 2026-12-28.
0074's structure stays (one skin, its pieces, how it follows the slide); this replaces its point 1,
0070's points 1 and 5, and "TFT grid and Starfield keep 0070 whole".

1. **Five finishes** (`RetroCase.Finish`). A CRT wears the **control style** the person picked:
   *Graphite* (dark plastic, tools straight on the slab), *Ink* (black, everything in the light's
   colour, thin rules for keys) or *Stone* (pale plastic, dark tool caps, cream keys). *TFT* is navy
   with the grid's cells and square outlined pieces. *Starfield* is night glass, blue to violet.
   Null, for no effect, is still the whole off-switch.
2. **A finish's colours are its own**, not the theme's, in light and dark alike: it is a thing on the
   desk. What glows takes the CRT's colour; for Material colours that is the theme's primary, and
   for a CRT with no colour it is amber.
3. **The panes stay as they were.** A CRT's cabinets are charcoal in all three styles, and TFT and
   Starfield panes keep the Look's glass. The lines of any effect are the panes' own.
4. **CRT colour and Control style are rows of the CRT.** The effect is picked first (None, CRT, TFT,
   Starfield). `terminal.effect` keeps its seven values, so a stored effect, a preset and
   `launcherctl` go on working; `terminal.control_style` is the one new setting. The page remembers
   the CRT's colour while the others are tried.
5. **The keyboard is told how its keys are made** (`KeyDress`: raised, ruled, cells or glass) and
   draws no finish it knows by name. The bed takes its texture from the skin.
6. **An existing CRT becomes Graphite, and TFT and Starfield get their finish**, on the
   developer's word: an exception to "updates never change options", since the old case is gone.

## Considered

- **The old plastic as a fourth style**, "Standard": a choice nobody would make on purpose.
- **One finish for every effect, in other colours**: a night sky is not made of plastic.
- **A migration to split the effect from its colour**: seven ids already say both.
