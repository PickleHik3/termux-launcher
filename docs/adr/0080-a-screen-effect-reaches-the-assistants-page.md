---
status: accepted
date: 2026-12-29
amends: 0074 §3 (the case also comes with the Assistant's page), 0077 §3 (a screen that is no pane)
amended-by: 0086 (§5: the terminal stands in the chat, over the dots)
---

# A screen effect reaches the Assistant's page

Decided with the developer on 2026-12-29: "can the assistant page be rendered as CRT, Starfield, TFT", with a
switch of its own.

The page is a face of dots, a chat in the launcher's own text, and a terminal that opens in it. Beside a Workspace
in an effect it stayed glass, with its Dock in glass, so one swipe led from one app into another.

## Decision

1. **The page is a screen, printed as its kind of screen prints.** It is not a picture with a filter over it: the
   sheet of dots draws what the effect is made of, and the words stay sharp and flat on top.
   - *CRT*: the tube's lines and glow lie over the dots and the face, under the words. Every colour of the page is
     what the tube makes of it, by the panes' own rule. The page stands in the panes' charcoal cabinet.
   - *TFT*: the dots are square cells, under the panel's grid, and the field's button is square with the Dock's.
   - *Starfield*: the panes' sky lies under the dots, bright round the face and quiet behind the words. On a slide
     each depth stays behind as in a pane. The field's button is lit in the light's two colours, as Enter is.
2. **`terminal.effect_assistant`, "Effect on the Assistant".** On for a new install, off for one that is updated:
   an update never changes a page. The switch stands beside the effect in edit mode, while an effect is on.
3. **Its Dock and keyboard come with it.** `RetroStage` holds one share for the case: the Workspace's, or the
   Assistant's page's while the switch is on, whichever is more. Home stays glass between them.
4. **An effect's page is dark in a light theme too**, as its case is. Over light glass it takes a veil deep enough
   to look switched on.
5. **The terminal in the page keeps the lines of its own**, as each pane does; it stands in the chat, over the dots
   and their lines. With the switch off that terminal still wears the effect: it is a terminal.
6. **At rest it asks for no frame.** The stars are points worked out once for the page's size, not the panes'
   program run for every pixel, and the lines are a still picture. Nothing twinkles.

What the page wears is one value (`PageEffect`), read from its host; it follows the effect's strength, and is none
wherever the effect is (before Android 13, or with the effects saved).

## Rejected

- **The panes' effect program over the whole page**: it bends and tints small text, and runs on each frame of the
  face's life.
- **A bent page**: words in a chat are read and touched; a curve helps neither.
- **An effect of the page's own to choose**: two screens side by side in two looks, and one more list.
