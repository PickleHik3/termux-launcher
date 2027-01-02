---
status: accepted
date: 2026-12-20
---

# A shader wallpaper rests until something wakes it, and knobs tune it without code

A shader that draws whenever it can be seen draws all day, whether or not anyone looks.

## Decision

1. **A shader rests.** At rest it draws nothing: the frame it reached stays, and the glass holds the matching picture.
2. **It wakes where the launcher is already drawing**, so the motion costs little more: the screen coming on or being unlocked, a slide between pages or places, another window in front, any touch on Home, a touch on the Dock, and a long press anywhere. Typing, scrolling
   and taps in a pane leave it at rest.
3. **A wake plays for about 4 s after the last one**, then the shader's clock eases to a stop. The next goes on from there. There is no rewind.
4. **Keep moving** is a switch of each shader, off by default, and named as a cost in battery.
5. **Videos and GIFs play while they are in sight.**
6. **Knobs**: Speed works on every shader, Intensity (`tlIntensity`) and Colours on those that read them, and a shader may declare two of its own: `uniform float uName; // @param "Label" min max default`. A knob shows only where the shader reads it.
7. **The moving kinds play only with Live blur on** (Android 13 and later), because the glass has to show the motion exactly.
8. **Four scenes ship with the app**, so that the page works offline. The others are in a gallery of their own.
9. **A scene travels as one file** (`.tlscene`), which the shader page imports as a shader of the user's own and the editor exports. The gallery's page shows each as a clip, and the shader page lists the same ones.
10. **An imported scene is treated like a shader the user wrote** ([0024](0024-the-wallpaper-moves-in-glsl.md)), and the file is checked before anything is saved.

## Rejected

- **One Keep moving for all shaders**, and **easing back to a composed still**: the rewind would show.
- **All scenes in the app**, where a fix needs a release, or **all of them hosted**, where a new phone finds nothing.
- **tlstore for scenes**: a few kilobytes of data are no Termux package.
