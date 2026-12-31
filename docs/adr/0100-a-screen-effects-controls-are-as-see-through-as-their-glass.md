---
status: accepted
date: 2026-12-31
amends: 0074 (§6), 0077 (§6)
---

# A screen effect's controls are as see-through as their glass

[ADR 0074](0074-a-crt-makes-the-chrome-a-television-set.md) kept the Dock and every bar like it solid under
a CRT, and let the keyboard through only where the person had set its Opacity on its own card.
[ADR 0077](0077-every-screen-effect-dresses-the-controls.md) gave TFT and Starfield the same. The
developer missed the wallpaper behind the top bar, and on 2026-12-31 picked from pictures of both that the
controls are see-through as soon as an effect is on.

1. **The Opacity is the glass's own.** The bars wear the Dock's, the keyboard its own or the Dock's in the
   Docked style: a Look's, Global's or the one on the surface's card, the number its glass has with no
   effect. There is no second rule. At 0% two fifths of the plastic stay (`RetroCase#slab`), so it still
   looks like equipment; at 100% it is the solid case of 0074.
2. **The plastic is the only colour.** The glass under it keeps its blur and its edge and gives up its own
   tint as the case comes in (`GlassWash`). Both together were nearly solid.
3. **What is printed on it always reads** (`RetroCase#through`). The slab's colour is worked out over what
   lies under the Dock and under the top of the screen, and print has to reach the text contrast there. If
   it does not, the slab stays as solid as its print needs. Every bar is held alike, or two that touch
   would differ.
4. **Stone turns its print pale** over a dark wallpaper, and its plastic a little darker where pale print
   needs that. Its keys keep their dark letters. Held solid instead, Opacity would do nothing in Stone.
5. **Over a wallpaper Android will not hand over** the plastic covers it as far as the glass does without
   an effect (94%): nothing can be worked out for print there.
6. **The panes' cabinets, the keys and the small dark displays stay solid.** They carry what is read.

Everybody who uses an effect gets this with the update, on the developer's word: an exception to "updates
never change options".

## Considered

- **Only once Opacity is set on the Dock's card**, the keyboard's old rule: an update would change nothing,
  but a person who only moves the Look's Opacity sees solid bars and takes it for a fault.
- **Stone's print stays dark**: over a dark wallpaper it only reads on a solid slab.
- **No glass under a slab that is held solid**, to save drawing it: Android empties a picture nothing draws,
  and the next style came up with no blur and no edge.
