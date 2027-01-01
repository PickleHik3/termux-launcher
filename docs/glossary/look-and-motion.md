# Glossary: Look and motion

What the words mean. How glass and the screen effects work is in [their architecture page](../architecture/glass-and-effects.md), how to use them
in [the guide](../en/Look_And_Themes.md). Terms are alphabetical. `_Avoid_` lines list the words not to use for a term.

**Adaptive legibility** (ADR 0014):
The switch beside Contrast that makes each glass item measure the wallpaper behind itself. Off, all share one measurement of the whole picture.
Code: `LegibilityScope`, `WindowWallpaper`.
_Avoid_: even-out (in user-facing text), per-item contrast

**Ambient effect**:
A shader effect that moves by itself. It is off until chosen, and stops when nobody can see it. The other kind is an **event effect**.
_Avoid_: animated background, live wallpaper (removed), animation

**Backdrop layers** (ADR 0029):
What a Live glass surface shows, as a short stack of pictures that are each taken again for their own reason: the ground, the pages and what is near. Code:
`BackdropLayers`.
_Avoid_: frozen glass, page snapshot, freeze frame

**Backstop** (ADR 0028):
The time or number of frames after which a **hold** lets go by itself because its signal did not come. It is a fail-safe, and each use is counted.
_Avoid_: timeout (a timeout is an error; a backstop keeps the screen alive), fallback delay

**Base chrome** (ADR 0031):
The glass that stands beside the content, never over it: the top bar, the Dock, a docked keyboard. Code: `TrmxGlass.Stand.BESIDE`.
_Avoid_: bars layer, lower chrome

**Case** (ADR 0074):
What the Dock, the bars and the keyboard are made of while a screen effect is on. Code: `RetroCase`, painted by `RetroCaseSkin`.
_Avoid_: deck look, bezel, skin (the painter, not the look)

**Content layer** (ADR 0031):
The glass of what the chrome stands beside: panes, Linux windows, Home widgets, the AI page. It wears the **Look** as it is.
_Avoid_: base layer, background tier

**Control style** (ADR 0077, `terminal.control_style`):
What a CRT makes the controls of: Graphite, Ink or Stone.
_Avoid_: theme, skin, Standard (there is no fourth)

**Counter table**:
The tally of every **hold** let go, **guard** hit and broken rule of motion, at the end of `launcherctl motion-log dump`. Code: `CounterTable`.
_Avoid_: stats, metrics

**Demote**, **Promote** (ADR 0058):
To take a **Linux window** back to its view, and to move it onto its **own layer**.
_Avoid_: swap, detach

**Display scaling**:
The scale of the Linux Display's own picture. The launcher's text follows Android's Font size.
_Avoid_: zoom (the terminal's pinch)

**Edge** (the slider):
How much the glass splits colours along its edge.
_Avoid_: Prism for this control (Prism is one of the **Looks**), edge light (the gathered light itself, which is fixed)

**Effects preset** (ADR 0071):
Low memory, Balanced or Full: a name for where the effects' own switches stand. Code: `EffectsPreset`.
_Avoid_: performance mode, low-memory mode, quality level

**Element on glass**:
A flat fill that stands on glass and carries text. It is never glass itself. Code: `TrmxGlass.ELEMENT_FILL_PERCENT`.
_Avoid_: inner glass, nested glass

**Event effect**:
A shader effect that answers to something that happened, such as a bell or a pane taking focus, and ends. At rest it costs nothing.
_Avoid_: animation, custom shader (users cannot load their own)

**Fancier Glass** (ADR 0005):
The bend at the edges of glass. On screen the switch is Glass refraction. It needs Android 13 and a **managed wallpaper**.
_Avoid_: glass mode, refraction mode

**First-layout helper**:
The one shared way for a sheet, popup or widget to wait for its own first layout or draw. Code: `FirstLayout`.
_Avoid_: pre-draw listener (the helper is the only code besides the frame pipeline that registers one)

**Frame pipeline** (ADR 0028):
The window's one frame order: inputs ask for a frame, and the **frame steps** then run in a fixed order. Code: `FramePipeline`.
_Avoid_: frame loop, draw hooks

**Frame step**:
One entry in the **frame pipeline**'s table. Code: `FrameStep`.
_Avoid_: callback, listener

**Frost** (the slider):
How frosted glass is: it moves blur and grain together. In code it is still called Glass (`GlassControls`).
_Avoid_: Glass (the old label; every control on that page is about the glass), material (the older family macro)

**Gate**:
A **hold** that keeps the window from drawing until its first frame is right.
_Avoid_: block, freeze

**Glass service** (ADR 0029, 0063):
The one registry every glass surface joins. It decides which kind of picture a surface gets, and when. Code: `GlassService`.
_Avoid_: backdrop service (the 0021 name), blur manager

**Global**:
The look every surface wears until it holds an **own value**.
_Avoid_: Base (the earlier word, renamed in ADR 0031), default (the shipped value is the default; Global is what the user set), inherited and detached (the old
flag words)

**Ground**:
What stands behind the windows, over the wallpaper: a page's tint, the Wallpaper tint, what a bare window runs on to the edges. Code: `ScreenGround`.
_Avoid_: dim, background

**Guard**:
One of three checks on whoever moves a view, run while the motion log is on. It logs and counts, and never crashes. Code: `FrameGuards`.
_Avoid_: assertion, invariant check (an invariant is a motion-log rule over events; a guard watches a writer)

**Hold** (ADR 0028):
A named wait for one signal before something is let go, with a **backstop**. Code: `window.Hold`.
_Avoid_: wait, timer, delay, debounce (a debounce coalesces repeats; it waits for nothing)

**Lazy mode**:
The setting that stops the launcher moving by itself while nobody watches. On screen it is Reduce idle activity.
_Avoid_: battery saver (Android's own), low-power mode

**Legibility correction** (ADR 0029):
What is kept for each page about the face its legends stand on, and the ink chosen for it. Code: `LegibilityCorrection`, `LegibilityStore`.
_Avoid_: tint sample, even-out (that is the stage that narrows the wallpaper's range, not the stored value).

**Look** (ADR 0031):
The glass every surface wears: one of the shipped ones, or Custom. Code: `TrmxLookStore`.
_Avoid_: theme (the light, dark and black scheme is separate), preset, skin

**Material palette**:
The colours the launcher takes from the wallpaper or a colour scheme, which scripts can read too.
_Avoid_: theme colours, dynamic colours (the keyboard's word for an unpinned swatch)

**Own layer** (ADR 0058):
The surface a **Linux window** stands on while it rests, which the compositor fills by itself. Code: `LinuxLayers`.
_Avoid_: layer (on its own), overlay, promoted surface (in copy)

**Own value** (ADR 0031):
An Opacity or Blur that the Dock, the keyboard or the windows hold in place of **Global**'s.
_Avoid_: cell (the look grid's earlier word), override, detached value

**Page glass declaration**:
How a page tells the **glass service** which glass stands on it. Code: `DeclaredSlabs`.
_Avoid_: page glass consumer, glass hook

**Physical surface**:
The solid look menus, popovers and raised pills can wear instead of glass: a tonal fill, a lit edge and a real shadow. Code: `PhysicalSurface`.
_Avoid_: solid glass, opaque glass, card glass

**Plank**:
A glass surface that tips toward the finger and springs back. Code: `PanePlank`, `PlankTilt`.
_Avoid_: card (a card is what departs or arrives during a pane change)

**Raised** (ADR 0031):
The glass that stands over content or other chrome: Floats, sheets, menus, the drawer, the palette. It always has some blur. Code: `TrmxGlass.Stand.OVER`.
_Avoid_: elevated (v1's rule), floating (that is a dock Style)

**Screen veil** (ADR 0070, 0077):
The painter of a screen effect's lines and tint. Code: `RetroVeilView`.
_Avoid_: overlay, scanline layer

**Shared frame** (ADR 0004):
The one wallpaper picture, blurred once for each radius, that every glass surface samples where it stands. Code: `WallpaperBlurCache`.
_Avoid_: blurred wallpaper, backdrop crop (the retired per-surface cut-outs)

**Slab**:
The rounded sheet of glass a pane or a page is drawn on. Code: `GlassSlab`.
_Avoid_: tile, card, panel (the Panel is the dictation text)

**Thicker glass behind text**:
The switch that makes glass with text on it more solid. Code: `TrmxLookStore.readableGlass`.
_Avoid_: readable glass (in user-facing text), legibility floor switch

**Tint amount**:
How much of the accent colour is mixed into the **Look**'s own colour.
_Avoid_: tint strength (the old meaning, a share of the Look's tint family)

**Vibrancy**:
The saturation of what glass shows. It never touches the bare wallpaper.
_Avoid_: saturation of the wallpaper

**Wearer** (ADR 0063):
Where a piece of glass is worn, as far as deciding its look goes: there are nine, such as a tiled window, a Float, the Dock or the drawer. Code: `Wearer`.
_Avoid_: place (a Display or Workspace place), site, surface (the editor's holder of **own values**)
