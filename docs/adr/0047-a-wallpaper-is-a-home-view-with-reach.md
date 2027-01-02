---
status: accepted
date: 2026-11-29
---

# A wallpaper is a home view with room round it

A cropped picture said nothing about pages: the user could not tell which part Home would show, and the lock screen showed another one.

## Decision

1. **Every wallpaper set in the launcher has a home view**: the part, as large as the screen, that Home page 1 shows at rest. The lock screen shows the same. It is stored with the picture as a rectangle in it.
2. **Round it is reach**, the room the other places move into. How far each place goes is [0097](0097-a-place-is-a-column-and-a-row.md). A side without reach does not move.
3. **Framing is one step with one overlay** for photos, videos and a photo under a shader. The dotted middle is the home view, the lines show the reach, and what is past it is dimmed. The user is never forced to zoom until a frame is full.
4. **What is stored is the user's framing.** What is shown is worked out from it each time and never written over it.
5. **A shader is told what a photo is**: how far the view stands from the home view, both ways.
6. **The layers of a photo with depth take their room from a margin of their own**, so no layer's edge comes into the screen. The subject goes a fixed share further than its background, measured from the home view, so there the layers add up to the plain photo.
7. **Glass is cut again once a page rests** on a wallpaper whose layers have parted. In a slide it shows the page before.
8. **A photo with depth keeps a patch**, the fill behind its subject, and not a second picture.

With the phone on its side there is no movement, only the home view.
