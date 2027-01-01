# kitty custom shaders, and making similar ones for the launcher

Research note. Researched 2026-12-20.

Method: kitty's facts come from its own repository, a shallow clone of `master` at
[`2e1675b7`](https://github.com/kovidgoyal/kitty/tree/2e1675b71853dda4b41953dd5a6bc037fcf80ab7)
(2026-12-20). Its docs, shader sources and changelog were read as files, so the line anchors below
point at that commit. Ghostty's facts come from a clone of `ghostty-org/ghostty` at `ef34846e`
(2026-12-19). The Android facts come from developer.android.com's AGSL pages, fetched on
2026-12-20. The launcher's facts come from this tree (`v2-redesign` at `8403466704`) and its git
history. My own readings are marked **[inference]**, and claims I could not check are marked
**[unverified]**.

This note follows an earlier one: `project-docs/reference/terminal/kitty-custom-shaders-research.md`
(2026-09-30, written against kitty 0.49.0). It was deleted in `919f018112` and can be read with
`git show 919f018112^:project-docs/reference/terminal/kitty-custom-shaders-research.md`. Its
community companion, `kitty-shaders-community-research.md`, was deleted in the same commit. The
earlier note's AGSL translation table, licence table and API-level table still hold. This note
does not repeat them. It covers what has changed in kitty since then, what the launcher has built
since then, and the gap between the two.

## 1. Summary

1. **kitty's custom shaders are post-process passes driven by events.** You write a Slang
   `fragment_main(color, t, d)` that rewrites the finished terminal frame, plus a `.pipeline` file
   that says which events start, stop or toggle each group of shaders. "Custom shaders are run at
   the very end of the kitty rendering pipeline"
   ([custom-shaders.rst#L226](https://github.com/kovidgoyal/kitty/blob/2e1675b71853dda4b41953dd5a6bc037fcf80ab7/docs/custom-shaders.rst#L226)).
   A group whose events have not fired is not drawn at all
   ([#L185-L187](https://github.com/kovidgoyal/kitty/blob/2e1675b71853dda4b41953dd5a6bc037fcf80ab7/docs/custom-shaders.rst#L185-L187)).
2. **The event model is the part worth copying.** Since 0.49.0 kitty has added: shake on bell
   (0.51.0); command start/finish and alt-screen enter/exit events (0.51.0); `user:<name>` events
   fired from key mappings and scripts, toggles, fade in and out, reverse and loop (0.50.0);
   `pointer_map()` so clicks land on the right cell under a warp (0.50.0); and a per-window
   texture with every pane's geometry and OSC 9;4 progress (unreleased 1.0.0). See §2.2.
3. **The launcher already has much of kitty's shader catalogue, written its own way:** the cursor
   trail law and five of kitty's trail looks, CRT and TFT, a starfield, and user GLSL wallpapers
   with bundled Aurora and Water. See §4. The big gap is the **event-driven effects on panes
   without a CRT look**: shake on bell, ripple on tap, a flash when focus changes, a progress
   glow, and an effect while a command runs. Today the launcher's six screen events play only on
   a CRT pane (`PaneContentFrame.screenEvent`, `app/src/main/java/com/termux/app/terminal/PaneContentFrame.java:302-308`).
4. **The seam for "similar ones" already exists.** `RetroEffectBinder` puts one AGSL
   `RenderEffect` on each pane and re-wraps it only when the pane moves, and
   `PaneScreenEvent` + `RetroUniforms.event/eventT` already make up a small event clock. Effects
   like kitty's can be new event kinds and a few new uniforms on that path, not a new renderer
   **[inference]**. See §5.
5. **Users' own kitty shader files can't run here as they are.** They are Slang, compiled on the
   desktop by `kitty-slangc`. AGSL is pinned at GLSL ES 1.0 and has no samplers, no preprocessor
   and only unrollable loops ([AGSL vs GLSL](https://developer.android.com/develop/ui/views/graphics/agsl/agsl-vs-glsl),
   [quick reference](https://developer.android.com/develop/ui/views/graphics/agsl/agsl-quick-reference)).
   On 2026-10-22 the launcher also decided that pane effects are "built in only ... no user shader
   files and no kitty.conf `custom_shaders`" (decision 4 of the deleted
   `agsl-effects-and-touch-latency-2026-10-22.md`, readable at `919f018112^`). That decision still
   stands for panes. ADR 0024 later opened **wallpapers** to user GLSL. See §6.
6. **Possible bug: taps on a bent CRT pane are not mapped back to the cell under them**
   **[inference]**. The trail is aimed through the bend (`TerminalPaneController.java:616-628`,
   `PaneRetroEffect.displayedPoint`), but I found no inverse map for touches. kitty fixed this
   for its own `crt` in 0.50.0 with `pointer_map()`. By my arithmetic the offset at a corner is
   about a cell wide (§4.3). Check this on a device before acting on it.

## 2. kitty's feature as of 2026-12-20

### 2.1 Shape

| Item | Fact | Source |
|---|---|---|
| Option | `custom_shaders <pipeline…>` in kitty.conf, default empty | [definition.py#L3204](https://github.com/kovidgoyal/kitty/blob/2e1675b71853dda4b41953dd5a6bc037fcf80ab7/kitty/options/definition.py#L3204) |
| Shader | Slang. It "must define a function called `fragment_main()`", which takes the incoming colour, `KittyTextures t` and `KittyCustomShaderData d` | [custom-shaders.rst#L261](https://github.com/kovidgoyal/kitty/blob/2e1675b71853dda4b41953dd5a6bc037fcf80ab7/docs/custom-shaders.rst#L261), [sample.slang](https://github.com/kovidgoyal/kitty/blob/2e1675b71853dda4b41953dd5a6bc037fcf80ab7/kitty/shaders/custom/sample.slang) |
| Pipeline | Up to 16 groups. Each group chains shaders, the output colour of one feeding the next. A group writes to the backbuffer or to the named textures `a`, `b` or `persist` (`persist` survives across frames) | [#L392](https://github.com/kovidgoyal/kitty/blob/2e1675b71853dda4b41953dd5a6bc037fcf80ab7/docs/custom-shaders.rst#L392), [#L556-L585](https://github.com/kovidgoyal/kitty/blob/2e1675b71853dda4b41953dd5a6bc037fcf80ab7/docs/custom-shaders.rst#L556-L585) |
| Tuning | `var <type> <name> <value>` replaces a `static const` before compiling. Values are baked in, not uniforms | [#L375-L384](https://github.com/kovidgoyal/kitty/blob/2e1675b71853dda4b41953dd5a6bc037fcf80ab7/docs/custom-shaders.rst#L375-L384) |
| Frame pacing | `animation_step` defaults to 50 ms (20 fps). `0` means "redraw only when content or shader events change" | [#L516-L524](https://github.com/kovidgoyal/kitty/blob/2e1675b71853dda4b41953dd5a6bc037fcf80ab7/docs/custom-shaders.rst#L516-L524) |
| Idle | The shipped backgrounds start on `os-window-focus-in \| user-activity` and stop on `os-window-focus-out \| user-idle`. `user-idle` fires once `cursor_stop_blinking_after` passes with no input | [northern-lights.pipeline](https://github.com/kovidgoyal/kitty/blob/2e1675b71853dda4b41953dd5a6bc037fcf80ab7/kitty/shaders/custom/northern-lights.pipeline), [child-monitor.c#L1231-L1242](https://github.com/kovidgoyal/kitty/blob/2e1675b71853dda4b41953dd5a6bc037fcf80ab7/kitty/child-monitor.c#L1231-L1242) |
| Compiling | Through `kitty-slangc`, a helper linked against the shader-slang library. Its `--server` mode reuses one Slang session across compiles. The shader-slang dependency is needed "only if you use custom shaders" | [slangc.cpp#L1-L20](https://github.com/kovidgoyal/kitty/blob/2e1675b71853dda4b41953dd5a6bc037fcf80ab7/kitty/launcher/slangc.cpp), [build.rst#L93](https://github.com/kovidgoyal/kitty/blob/2e1675b71853dda4b41953dd5a6bc037fcf80ab7/docs/build.rst#L93), [#L201-L203](https://github.com/kovidgoyal/kitty/blob/2e1675b71853dda4b41953dd5a6bc037fcf80ab7/docs/build.rst#L201-L203) |
| Coordinates | Linear RGB colour. UV origin at the bottom left, Y pointing up | [#L226-L230](https://github.com/kovidgoyal/kitty/blob/2e1675b71853dda4b41953dd5a6bc037fcf80ab7/docs/custom-shaders.rst#L226-L230) |

### 2.2 What changed since the 2026-09-30 note

| Release | Change | Source |
|---|---|---|
| 0.50.0 (2026-11-03) | New `cursor-trail-railgun`, `-torpedo` and `-pixiedust` trails ("particles fly off the cursor ... in the style of neovide"). A `shader_event` action, so a key mapping or `kitten @ action shader_event NAME` can start an effect. `animation_toggle`, `animation_duration`, `animation_reverse` and `animation_loops` let effects fade in, fade out and blink. `pointer_map()` | [changelog.rst#L633-L642](https://github.com/kovidgoyal/kitty/blob/2e1675b71853dda4b41953dd5a6bc037fcf80ab7/docs/changelog.rst#L633-L642), [custom-shaders.rst#L153-L187](https://github.com/kovidgoyal/kitty/blob/2e1675b71853dda4b41953dd5a6bc037fcf80ab7/docs/custom-shaders.rst#L153-L187), [#L473-L550](https://github.com/kovidgoyal/kitty/blob/2e1675b71853dda4b41953dd5a6bc037fcf80ab7/docs/custom-shaders.rst#L473-L550) |
| 0.51.0 (2026-11-18) | `screen-shake` and `screen-shake-random` on bell. New events `command-start`, `command-finish` (from shell integration, OSC 133), `alternate-screen-enter` and `alternate-screen-exit`, and matching uniforms (`active_window_command_running`, `active_window_alternate_screen`, their `_age`s) | [changelog.rst#L501-L503](https://github.com/kovidgoyal/kitty/blob/2e1675b71853dda4b41953dd5a6bc037fcf80ab7/docs/changelog.rst#L501-L503), [types.slang#L134-L149](https://github.com/kovidgoyal/kitty/blob/2e1675b71853dda4b41953dd5a6bc037fcf80ab7/kitty/shaders/custom/types.slang#L134-L149) |
| 1.0.0 (unreleased) | Shaders can draw OSC 9;4 progress bars (`progress-bar`, events `progress-start`/`-stop`). `t.windows` exposes every visible pane's geometry, focus, alt-screen, command and progress state. Shaders compile "much faster". Rendering moves to Vulkan and Metal, with OpenGL and CPU fallbacks | [changelog.rst#L125-L139](https://github.com/kovidgoyal/kitty/blob/2e1675b71853dda4b41953dd5a6bc037fcf80ab7/docs/changelog.rst#L125-L139), [#L220-L223](https://github.com/kovidgoyal/kitty/blob/2e1675b71853dda4b41953dd5a6bc037fcf80ab7/docs/changelog.rst#L220-L223), [custom-shaders.rst#L277-L314](https://github.com/kovidgoyal/kitty/blob/2e1675b71853dda4b41953dd5a6bc037fcf80ab7/docs/custom-shaders.rst#L277-L314) |

kitty's full event list today: `pointer-left-button-press`, OS-window and pane focus in and out,
`tab-change`, `bell-in-window`, `user-activity`, `user-idle`, `cursor-trail-move`/`-stop`,
`command-start`/`-finish`, `alternate-screen-enter`/`-exit`, `progress-start`/`-stop` and
`user:<name>` (up to 44 per pipeline)
([#L656-L761](https://github.com/kovidgoyal/kitty/blob/2e1675b71853dda4b41953dd5a6bc037fcf80ab7/docs/custom-shaders.rst#L656-L761)).
A group that subscribes to `cursor-trail-move` replaces kitty's built-in trail, and one that
subscribes to `progress-start` replaces the built-in progress bars (same table).

### 2.3 The shipped shaders

All are © Kovid Goyal under GPLv3 unless noted. The licence notes come from each file's header,
lines 2-8.

| Category | Shader (lines) | Trigger | Upstream licence note |
|---|---|---|---|
| Cursor trail | `cursor-trail-default` (60), `-motion-blur` (150), `-particles` (196; railgun, torpedo, pixiedust), `-blaze` (138), `-lightning` (139) | `cursor-trail-move` | blaze is a port of a GitHub gist; lightning a port of `cursor_lightning.glsl` |
| Background | `northern-lights` (592, © Sami Farin), `inside-the-matrix` (373), `fireworks` (108), `fireworks-rockets` (126), `water` (44), `underwater` (94) | focus-in or activity, until idle | northern-lights: MIT ideas. fireworks: **CC BY-NC-SA**. matrix, rockets and underwater: Shadertoy ports with no licence stated |
| Mouse | `pond-ripple` (91), `spotlight` (61) | left press; activity | spotlight: "Original GLSL by Paul Robello" |
| Navigation | `focus-highlight` (66; also `dim-inactive-windows`), `tab-change` (92) | `window-focus-in` (750 ms); `tab-change` | — |
| Bell | `screen-shake` (98; also `-random`) | `bell-in-window`, 300 ms | — |
| Progress | `progress-bar` (114) | `progress-start`, step 0 | — |
| Retro | `crt` (55), `tft` (28), `crt-blue` (a pipeline) | always | crt: **CC BY-NC-SA 3.0** (Shadertoy WsVSzV) |
| Other | `bloom` (67), `negative` (12) | — | — |

Source: [`kitty/shaders/custom/`](https://github.com/kovidgoyal/kitty/tree/2e1675b71853dda4b41953dd5a6bc037fcf80ab7/kitty/shaders/custom).

### 2.4 Ghostty, for contrast

Ghostty's `custom-shader` takes Shadertoy-style GLSL. `iChannel0` is "the current terminal
screen", and several shaders chain through it. It also exposes cursor, focus and palette uniforms.
It has no events or pipeline. Instead, `custom-shader-animation` either runs a loop while the
surface is focused (the default, "generally less than 10%" CPU), runs it `always`, or redraws only
on terminal updates (`false`). A shader that fails to compile is ignored, and the error goes to the
log only (`src/config/Config.zig:3163-3289`, `src/renderer/shaders/shadertoy_prefix.glsl`). The
launcher's wallpaper contract is also Shadertoy's (ADR 0024), so a Ghostty shader's maths ports
more directly than a kitty one's **[inference]**.

## 3. Android constraints that shape a port

Re-checked on 2026-12-20. Full table in the 09-30 note, §2.2.

- AGSL "fixes its GLSL feature set at GLSL ES 1.0", and has no preprocessor: "Convert `#define`
  statements to const variables" ([AGSL vs GLSL](https://developer.android.com/develop/ui/views/graphics/agsl/agsl-vs-glsl)).
- "Sampler types aren't supported, but you can evaluate other shaders." A texture comes in as a
  `BitmapShader` uniform. A `for` loop must be unrollable, with constant init, test and step
  ([quick reference](https://developer.android.com/develop/ui/views/graphics/agsl/agsl-quick-reference)).
- `RenderEffect` with a `RuntimeShader` "is more expensive than drawing a custom View", but it
  takes in what the view would have drawn
  ([Using AGSL](https://developer.android.com/develop/ui/views/graphics/agsl/using-agsl)). This is
  exactly kitty's `t.backbuffer`, limited to one pane.
- No `persist` texture: AGSL reads no previous frame. kitty's feedback shaders
  (`northern-lights`' `a`/`persist` passes) have no counterpart on a pane. On the wallpaper they
  could have one, since that is our own GLES 3 surface (`chrome/scene/SceneGl.java`) **[inference]**.
- API levels: `RuntimeShader` needs 33. The app gates pane effects there
  (`PaneRetroEffect.available()`, `RetroEffectBinder` `Api33`). minSdk is 26 (`gradle.properties:29`).

## 4. What the launcher already has

### 4.1 kitty shader → launcher counterpart

| kitty | Here | Where | Notes |
|---|---|---|---|
| `cursor_trail` law, `cursor-trail-default` | DEFAULT trail plus an AGSL halo | `terminal-view/.../KittyCursorTrail.java` (a line-for-line port, GPL header), `terminal/CursorTrailHalo.java` | The quad is drawn on Canvas by `PaneMotionOverlayView`, not as a post-process |
| `-motion-blur`, `-railgun`, `-torpedo`, `-pixiedust` | MOTION_BLUR, RAILGUN, TORPEDO, PIXIEDUST | `terminal/CursorTrailStyle.java`, `CursorTrail{MotionBlur,Railgun,Torpedo,Particles}.java` | "named after kitty's bundled shaders but drawn this app's own way" (`CursorTrailStyle` javadoc). COMET is the launcher's own |
| `-blaze`, `-lightning` | — | — | Not built |
| `crt`, `crt-blue`, `tft` | CRT (green, amber, Material) and TFT pane looks, flat on the chrome | `terminal/PaneRetroEffect.java`, `RetroEffectBinder.java` | Original AGSL. kitty's `crt` is CC BY-NC-SA upstream, so not copying it was right |
| `screen-shake` (bell) | BELL_TEAR | `terminal/PaneScreenEvent.java` | **CRT only** |
| `focus-highlight` | FOCUS_WOBBLE (300 ms degauss) | same | **CRT only** |
| `dim-inactive-windows` | Unfocused panes dim | spec `project-docs/active/agsl-crt-trail-effects-2026-11-02.md` decision 8 | **CRT only** (inside the CRT pass) |
| — (none in kitty) | POWER_ON, POWER_OFF, DEATH_SNOW, AMBIENT_TEAR | `PaneScreenEvent.Kind` | The launcher's own. **CRT only** |
| `northern-lights`, `water`, `underwater` | User GLSL wallpapers, bundled Aurora, Caustics, Water, Starfield | `assets/shaders/examples/`, `chrome/scene/` (ADR 0024) | Behind the glass, not over the text: the 09-30 note's recommended seam |
| — | Starfield pane look | `terminal/StarfieldEffect.java` | Drawn on the pane's glass, under the text |
| `progress-bar` | Progress ring | `TermuxActivity.java:33496-33510` | Not a shader. Both engines parse OSC 9;4 (`TerminalEmulator.java:687-695`, `GhosttyNative.java:110`) |
| `pond-ripple`, `spotlight` | — | — | Wallpaper shaders get touch (`iMouse`, `tlTouchAge`); panes get nothing |
| `tab-change` | — | — | — |
| `pointer_map()` | Forward map for the trail only | `PaneRetroEffect.displayedPoint`, `TerminalPaneController.java:616-628` | See §4.3 |
| `shader_event` / `user:<name>` | — | — | No way for a shell or key to fire an effect |

### 4.2 Inputs the launcher already has for kitty's new events

| kitty event or uniform | Launcher source |
|---|---|
| `bell-in-window` | `TerminalSession.onBell` → `TermuxActivity.java:33491`. `SceneController.onBell` is an empty hook kept "for the activity's call site" (`chrome/scene/SceneController.java:347-348`) |
| `command-start` / `command-finish`, `active_window_command_running` | OSC 133 marks in `TerminalEmulator` ("True between OSC 133;C ... and OSC 133;D", `TerminalEmulator.java:708`) and the last exit code (`:5131`) |
| `progress-*`, `KittyWindow.progress*` | `TerminalEmulator` progress states (`:687-695`), one landing point for both engines (`:5166`) |
| `window-focus-in` | Pane focus, which already fires FOCUS_WOBBLE |
| `alternate-screen-*` | `TerminalEmulator.isAlternateBufferActive()` (`TerminalEmulator.java:981`) |
| `user-idle` | `InputQuiet` (last key or scroll) and Idle animations (`PaneAmbient`) |

### 4.3 The pointer-map gap

kitty: a shader that moves content "makes the mouse pointer and the text under it disagree, so
that clicks and selections land on the wrong cells", and `pointer_map()` fixes it
([custom-shaders.rst#L317-L350](https://github.com/kovidgoyal/kitty/blob/2e1675b71853dda4b41953dd5a6bc037fcf80ab7/docs/custom-shaders.rst#L317-L350)).
The launcher maps the cursor *forward* through the bend, so the trail lands where the cursor
appears. A grep for an inverse map on the touch path (`unbend`, `contentPoint`, "inverse"
near "bend") found only `PaneRetroEffect.java:50`, which documents the forward map.
**[inference]** With `CRT_BEND = 0.04` and the `c(1 + b|c|²)/(1 + b)` map (spec wave 6), a
corner point samples at about 1.038× its distance from the centre. On a 1000 px wide pane that is
about 19 px, roughly one cell. A tap or long-press selection near a corner of a CRT pane could
pick the neighbouring cell. Check on a device before fixing anything.

## 5. Making similar effects here

### 5.1 Where they would go

- **Event effects on any pane, not only CRT ones.** Generalise `PaneScreenEvent`'s clock
  (kind, start time, duration) and `RetroEffectBinder`'s "wrap only while something moves" rule
  into a pane effect that runs with retro style NONE too. Candidates, each a bounded event like
  the CRT ones:
  - **Shake on bell**: a sideways displacement of `content.eval()` with a decaying sine, about
    300 ms (kitty's pipeline uses `animation_stop 300`, step 16 ms).
  - **Ripple on tap**: kitty's `pond-ripple` maths (a Gaussian ring, an analytic normal, a
    Blinn-Phong glint; 91 lines) has no loops, samplers or bit operations, so it ports to AGSL
    almost line for line (`.Sample(uv)` becomes `content.eval(px)`, and `lerp` becomes `mix`)
    **[inference]**. Being a translation, it would be a derivative of a GPLv3 file: keep the
    copyright line and add a `THIRD_PARTY_NOTICES.md` entry, as `KittyCursorTrail` does. An
    original ring avoids that.
  - **Focus flash**: a short edge glow on the pane taking focus, without the CRT's wobble.
  - **Command running / failed**: a faint edge pulse while OSC 133 says a command runs, and a
    shake or red flash on a non-zero exit. kitty's docs suggest exactly this with a bell on error
    ([custom-shaders.rst#L67-L102](https://github.com/kovidgoyal/kitty/blob/2e1675b71853dda4b41953dd5a6bc037fcf80ab7/docs/custom-shaders.rst#L67-L102)).
  - **Progress glow**: an edge bar driven by OSC 9;4 instead of, or beside, the ring.
- **Trails:** blaze and lightning would be two more `CursorTrailStyle`s drawn on Canvas, as the
  other four were. No post-process is needed.
- **Backgrounds:** already served by user GLSL wallpapers. A kitty background reaches a user
  through the wallpaper's Shadertoy contract, minus its backbuffer blend (the 09-30 note, §3.2).
- **Inverse mapping for touches** under CRT, if §4.3 is confirmed.

### 5.2 Rules a new pane effect must keep (from this repo)

- No continuously repainting animation (AGENTS.md, "Feel"). kitty's `animation_step 0` and
  "inactive groups are not drawn" match this. Every effect above is an event with an end.
- Events the user or their shell caused play at once; ambient parts wait out the typing hold.
  Everything is off under "Remove animations" (spec 2026-11-02, decision 3 as amended 11-07).
- A `RenderEffect` on the live pane costs echo frames. The 10-22 spec measured that before
  allowing it (its decisions 6 and 8). A non-CRT pane carries no `RenderEffect` today
  **[inference from `RetroEffectBinder.java:438`, which clears it for NONE]**, so attaching one
  only while an event plays keeps a pane at rest free.
- Both terminal engines, both dock styles, keyboard up and down, one pane and many (AGENTS.md).

## 6. Could users bring their own kitty shaders?

| Path | Verdict | Why |
|---|---|---|
| Run `.slang` files as they are | No | No Slang compiler on the device. kitty's own compile runs in a helper process to keep compiler crashes out of the terminal (§2.1) |
| Honour `custom_shaders` in kitty.conf for names we ship | Not recommended | A synced desktop kitty.conf would silently change the phone, and the 10-22 decision 4 rules it out (09-30 note, option C) |
| User-written AGSL for panes | Against decision 4 | In-process compile on the RenderThread, which also draws the text and keyboard. Nothing like `ShaderSafety`'s heavy-frame step-down exists for `RenderEffect` **[inference]** |
| User GLSL on the wallpaper | Exists | ADR 0024, `ShaderSafety` (offscreen compile, step-down, revert) |

Raise decision 4 with the developer if the answer is to be "yes" to pane shaders. This note does
not reopen it.

## 7. Not verified

- Whether the CRT touch offset in §4.3 shows on a device.
- Whether `isAlternateBufferActive()` reads right on the Fast (libghostty-vt) engine.
- Echo-frame cost of a `RenderEffect` attached only for an event's 150-400 ms on a non-CRT pane.
- kitty's performance figures were not re-read (the 09-30 note's §1.4 has the maintainer's
  0.49 numbers). The 1.0.0 Vulkan path's shader cost is not documented in what I read.
- Shadertoy's default licence for the unlicensed ports.
