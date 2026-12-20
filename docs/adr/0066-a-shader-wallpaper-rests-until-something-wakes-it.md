---
status: accepted
date: 2026-12-20
amends: 0024-the-wallpaper-moves-in-glsl (decision 2's frame policy, and the shader contract of decision 3)
---

# A shader wallpaper rests until something wakes it, and its knobs tune it without code

Under ADR 0024 a shader wallpaper drew at its rate (30 fps by default) whenever it could be seen.
It drew all day while Home was on screen, whether or not anyone was looking. Its only settings were
quality and rate, so a scene with the wrong colour or pace had to be edited or swapped. The developer
judged it unfinished on both counts (2026-12-20), and also found the four bundled shaders not
polished enough.

We decided, with the developer (2026-12-20):

1. **A shader rests by default.** At rest it draws nothing: the frame it reached stays on screen and
   the glass holds the matching picture.
2. **It wakes where the launcher is already drawing** (the developer, 2026-12-20: show the motion
   where its cost is already being paid, to keep the added cost minimal):
   - the screen coming on, and unlocking;
   - swiping Home's pages or moving through the stack;
   - switching windows on a Workspace;
   - any touch on Home, where the wallpaper is the page;
   - a touch on the Dock, anywhere;
   - a long press, anywhere.

   Other touches on a Workspace (typing, scrolling, tapping in a pane) leave it at rest, though the
   wallpaper shows through the panes there. The keys never wake it.
3. **A wake plays for about 4 seconds after the last wake,** then the shader's clock eases to a
   stop. It freezes where it stopped, and the next wake continues from there. There is no rewind and
   no set still.
4. **"Keep moving" is a per-shader switch,** off by default and described as a battery cost. While
   it is on, the shader draws at its rate, as under ADR 0024.
5. **Video and GIF wallpapers keep playing** while they are visible. Only shaders rest.
6. **Shared knobs.** Every shader can be tuned with:
   - **Speed**, which scales the clock the launcher hands it, so it works on any shader, pasted ones
     included;
   - **Intensity**, which is `tlIntensity` (0..1, 0.5 being the design);
   - **Colours**, which follow the Look (`tlColor0..2`) or are picked.

   A shader may also declare up to two knobs of its own in its source:
   `uniform float uName; // @param "Label" min max default`.
   A knob shows on the shader's page only when the shader reads it.
7. **The moving kinds still play only with Live blur on** (Android 13 and later), as they do today.
8. **The renderer stays.** That means the scene layer, its GL thread, the safety rules of ADR 0024
   decision 4, the video and photo channels, the glass's low-res pass and the still for the system
   wallpaper. Pacing, knobs, storage and the picker are rebuilt on top of it.
9. **The bundled set is chosen again, and kept small.** Original scenes are written and reviewed as
   clips, and today's four compete with them. Three to five ship inside the app, so the shader page
   works on a new phone and offline. The rest of the picks are hosted (decision 10).
10. **Scenes travel as packages, from a hosted gallery.** A scene is one file (`.tlscene`) that the
    shader page imports as a saved shader of the user's own. A gallery on its own GitHub Pages site
    shows each scene as a clip with a Get link that opens the launcher's import, and the shader page
    has a row that browses the same gallery in the app. A scene can be added or fixed without an app
    release.
11. **The shader editor exports the same package,** so people can share the scenes they write and
    send them to the gallery.
12. **An imported scene is treated like a shader the user wrote.** It passes the same safety rules
    (ADR 0024 decision 4), and the import checks the package before anything is saved.

Considered:
- Always moving while visible (ADR 0024): kept only as the Keep moving switch.
- One global Keep moving switch: rejected for a per-shader one.
- Waking on a return to Home: not chosen.
- Resting video too: rejected; a clip plays whole.
- Easing back to a composed still: rejected; the rewind would show.
- Freeing the moving kinds from Live blur: rejected; the glass must show the motion exactly.
- Shipping every pick in the app: rejected; a fix would need a release.
- Hosting everything: rejected; the page would be empty offline and on a new phone.
- Only the website, or only the in-app row: rejected for both.
- Delivering scenes through tlstore: rejected; a scene is a few kilobytes of data, not a Termux
  package.
- Multipass shaders (Shadertoy Buffer A-D) and launcher events beyond the three wakes: not asked
  for in this rework.
