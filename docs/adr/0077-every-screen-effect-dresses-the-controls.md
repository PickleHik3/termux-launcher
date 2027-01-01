---
status: accepted
date: 2026-12-28
---

# Five styles for a screen effect's controls

Plastic in the theme's colours looked like the theme and not like equipment, and a glass Dock beside a TFT or Starfield pane looked like another app's.

## Decision

1. **Five** (`RetroCase.Finish`). A CRT wears the **Control style** the user picked: *Graphite* (dark plastic), *Ink* (black, all in the light's colour, thin rules for keys) or *Stone* (pale plastic, cream keys). *TFT* is navy with square cells. *Starfield* is night glass, blue to violet.
2. **A style's colours are its own**, by day and night alike. What glows takes the CRT's colour, which for Material colours is the theme's primary.
3. **The panes are the same in all of them.** A CRT's cabinets are charcoal, and TFT and Starfield panes keep the Look's glass.
4. **The effect is picked first** (None, CRT, TFT, Starfield), and colour and Control style are rows of the CRT. `terminal.effect` holds effect and colour in one of seven values, and `terminal.control_style` the style.
5. **The keyboard is told how its keys are made** (`KeyDress`) and knows no style by name.
