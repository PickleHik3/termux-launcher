# Glossary: Look and motion

Terms are alphabetical. `_Avoid_` lines list the words not to use for a term.

**Adaptive legibility**:
The switch beside Contrast on the Global and Terminal cards (one stored value, off by default).
Off, the wallpaper's lightness range and ink are measured once from the whole still picture and
every glass item (panes, Floats, widgets, the Dock, keyboard) takes its
correction and ink tone from that one measurement, so moving an item changes nothing about it.
On, each item measures the wallpaper behind itself (ADR 0014, amendments of 2026-11-20 and, for the
terminals' windows, 2026-12-31; `LegibilityScope`, `WindowWallpaper`).
_Avoid_: even-out (in user-facing text), per-item contrast

**Ambient effect**:
A built-in shader effect that animates continuously rather than in answer to something. It is off
unless chosen, is labelled as a battery cost, and stops drawing under **Lazy mode**, when its page or
pane is not visible, and after about ten seconds without input, resuming on the next touch.
_Avoid_: animated background, live wallpaper (removed), animation

**Backdrop layers**:
A Live glass surface's backdrop, at rest and while the pages move alike, as a short stack of
pictures that each refresh on their own trigger: the **ground** (the stored pre-blurred wallpaper
frame at the parallax offset, or a live scene's frame at its glass rate), the **pages** (while the
pages move, the pages under the dock or a pinned float, captured blurred as the swipe starts and
moved by their travel; at rest they are in the local layer) and the **local** layer (everything
else beneath the surface, drawn from the views themselves and blurred). The glass composites them
in its one draw, so the first, every and the landed frame of a swipe are one composition and a
landing has nothing to swap (ADR 0029 §3, `BackdropLayers`).
_Avoid_: frozen glass, page snapshot, freeze frame

**Backstop**:
The time or frame count after which a **Hold** releases on its own because its signal has not
come. A backstop is a fail-safe, not a schedule: the design is that the signal arrives first, and
every backstop that releases a hold is written to the motion log by name so it can be counted.
_Avoid_: timeout (a timeout is an error; a backstop keeps the screen alive), fallback delay
Every Hold's release is counted by name and reason in the counter table, and a backstop release also leaves a ring line. _ADR 0028: an unexpected backstop counts against the release bar; the waits that are not yet Holds (the keyboard's gates, the apps row's settles) join as their steps land._

**Base chrome**:
The glass that sits beside the content, never over it: the top bar and the strip behind Android's
status bar, the Dock and everything on it, the fold pills, a docked keyboard and its extra keys
(`TrmxGlass.Stand.BESIDE`). It wears the Look or the Bar and Keyboard's own values; **Thicker glass
behind text** lifts it to a 30% floor. In the Floating style it is a hole in a Workspace's
Wallpaper tint, as the windows are; Docked, the joined frame is the margin and keeps the tint
(`WorkspaceGround.chromeAlpha`).
_Avoid_: bars layer, lower chrome

**Case**:
What the Dock, bars, keyboard and command palette are made of on a Workspace while a screen effect
is on, so they belong with the panes, and by the Assistant's page while that wears the effect
(`RetroCase`, painted by `RetroCaseSkin`). A CRT's comes in
three **Control styles** and frames the panes too; TFT and Starfield have one each. Only the
keyboard's lets anything through, and only at an Opacity the person set. Its pieces are the slab, the
well, the key, the display and the cabinet. _ADR 0074, 0077, 0080._
_Avoid_: deck look, bezel, skin (the painter, not the look)

**Content layer**:
The tier of glass the chrome stands on or beside: tiled panes, the bare window, Display and Linux
windows, Home widgets, the AI page's cards. It wears the Look, or the Windows' own values, as they
are (`TrmxGlass`, ADR 0031 amendment of 2026-12-17).
_Avoid_: base layer, background tier

**Control style**:
What a CRT makes the controls of: Graphite, Ink or Stone (`terminal.control_style`,
`RetroCase.Finish`), lit in the CRT's colour. The panes' frames are the same in all three. _ADR 0077._
_Avoid_: theme, skin, Standard (there is no fourth)

**Counter table**:
The tally of every hold release, guard hit and invariant, one line per name with its count, first and last time and last detail. It lives outside the motion log's ring, so it survives the ring rolling over; `launcherctl motion-log dump` ends with it after a `--- counters ---` line and `motion-log clear` resets it. It counts only while the motion log is on. The 2.0 release bar reads it: every guard and an unexpected backstop at zero after a day of use.
_Avoid_: stats, metrics

**Edge** (the slider):
Look › Custom's colour split along the glass edge, shown with Depth where the edge is drawn
(Android 13+): 0 no fringe, 40 Glint (Clear's corner glint), 100 a bold coloured edge about
3.5 dp wide all round. It is the stored dispersion (`fancier_glass_dispersion`). Clear ships 40,
the other Looks 0. It replaced the Off/Glint/Prism pill (2026-10-17).
_Avoid_: Prism for this control (the retired third step; since 2026-12-09 Prism is one of Trmx's **Looks**), edge light (the gathered light itself, which is fixed)

Shade, a dimmer layer under the tint, was retired on 2026-10-17; a stored value is dropped.

**Effects preset**:
Low memory, Balanced or Full: a name for where the effects' own switches stand (Reduce idle activity,
Glass refraction, Live blur, parallax, cursor trail, terminal effect). Picking one moves the switches;
flipping a switch moves the name, to none for the user's own mix (ADR 0071, `EffectsPreset`).
_Avoid_: performance mode, low-memory mode, quality level

**Element on glass**:
A flat fill that stands on another glass and carries text: the rename chip, the scrollback find
strip, the drawer's result veil, a popup's fill. Never glass on glass: a fill of at
least 85% (`TrmxGlass.ELEMENT_FILL_PERCENT`).
_Avoid_: inner glass, nested glass

**Event effect**:
A built-in shader effect that draws only in answer to something happening (a keystroke, a cursor
move, the bell, a pane taking focus) and stops when its motion ends, so it costs nothing at rest.
Every effect is an event effect unless it is an **Ambient effect**. Effects are built in; there are
no user-supplied shaders.
_Avoid_: animation, custom shader (users cannot load their own)

**Fancier Glass**:
The extra glass: refraction at glass edges on every glass surface and the
tilting page motions. It has no switch any more (it left the old Settings › Look page with the Looks): it is on
wherever the device supports it — Android 13 and later, with a managed wallpaper — and each Look
sets how deep the bend is. Lazy mode, battery saver and reduced motion override it. See ADR 0005
and `project-docs/active/fancier-glass/SPEC.md`.
_Avoid_: glass mode, refraction mode

**First-layout helper**:
The one shared way for a sheet, popup, widget or gate to wait for its own first layout or draw (`window.FirstLayout`): it runs a callback in the next pre-draw pass (or after the next draw or layout), never cancels a draw and lets go of its listener. A wait on something delivered late is a **Hold** instead.
_Avoid_: pre-draw listener (the helper is the only code besides the frame pipeline that registers one)

**Frame pipeline**:
The window's one frame order: inputs only record that they have work and ask for a frame, and the pipeline then runs the **frame steps** in a fixed order, only on frames something asked for.
_Avoid_: frame loop, draw hooks

**Frame step**:
One entry in the frame pipeline's fixed table, such as the page's front work, the chrome geometry pass or the glass commit; new code that touches a view a **scene** owns joins as a step instead of hooking a frame of its own.
_Avoid_: callback, listener

**Frost** (the slider):
The glass strip's first slider on every card with glass (and All surfaces' on the Appearance
card), clear to frosted: it moves a surface's blur and grain together along
one curve (`surfaces/GlassControls`; the code still calls it Glass, `GLASS`, `surface_glass_position`).
Since ADR 0017 it snaps to eight **Frost stops** (0, 10, 20, 40, 55, 75, 90, 100 on the old
scale) so that every distinct blur radius in use fits the shared-frame cache; Solid sits at 0,
Clear at 20, Tint at 40, Mist at 75. Storage keeps the stop, and a **Grain** set on its own
under More holds while Frost moves blur alone. Not the frost layer itself (the blurred picture a
surface draws).
_Avoid_: Glass (the old label; every control on that page is about the glass), material (the older
family macro)

**Gate**:
A **Hold** that keeps a window from drawing until the first frame is right: the relaunch
reveal, the first-draw gate. A gate's **Backstop** is short, because a gate that stays shut is a
black home screen.
_Avoid_: block, freeze
The window's first frame after a relaunch is a gate on the frame pipeline: the relaunch reveal holds it for the surface it carried, with frame-count and time backstops. The first-draw gate waits through the **First-layout helper**. _ADR 0028: the keyboard reveal gate and close correction are gone (37811b0142); the keyboard shows on the frame it is asked for, and the relaunch hold is the only draw the pipeline cancels._

**Glass service**:
The one registry every glass surface joins. An entry names its element (the look cells it reads), the view it draws in, the kind it wants and a budget priority (dock, then floats, then widgets); the service owns the granted kind, the layers, refresh, commit order and release. There are three kinds: **Wallpaper** (the stored pre-blurred frame), **Snapshot** and **Live**. A surface keeps one picture for its life, and its kind changes only on a policy event (the Live blur switch, battery saver, a memory trim, a slot freeing).
_Avoid_: backdrop service (the 0021 name), blur manager
_ADR 0029 (built, `com.termux.app.glass`): the commit is the frame table's last step and walks the entries back to front by window layer. Panels (drawer, palette, sheet, menus) pay from the same eight Live slots as the rest, and a slab is aimed in the commit and nobody pushes it. The record's fourth kind, Compositor (the keyboard's frost over the old Display page), went with that page on 2026-12-24._

**Global**:
The look every glass surface wears until it holds an **own value**: one value for each look
property, set on the Global card. A surface **follows** Global where it holds none. Settings rows,
presets, the wallpaper policy and launcherctl write Global unless they name a surface.
_Avoid_: Base (the earlier word, renamed in ADR 0031), default (the shipped value is the default; Global is what the
user set), inherited and detached (the old flag words)

**Ground**:
What stands behind the windows, over the wallpaper: each page's tint, the Wallpaper tint round a
Workspace's windows, what a bare window runs on to the screen's edges, and the colour under a Linux
window that made room for the keyboard. Glass shows it, and ink on glass is measured on it. With Show
wallpaper off it is one colour. `chrome/ScreenGround` keeps it and says when it changed;
`GroundStripView` draws it. The **ground** of the **Backdrop layers** is another thing, a glass's own
wallpaper frame.
_Avoid_: dim, background

**Guard**:
One of three checks every layer's writer runs while the motion log is on: a **foreign writer** (a property the writer owns was changed by someone else), **landing wrote** (the landing frame changed something) and **crossing laid out** (a layout request from a pose writer, or one a pre-draw step made late in the frame, which draws the new look on the old layout). A guard logs and counts in the **Counter table** and never crashes.
_Avoid_: assertion, invariant check (an invariant is a motion-log rule over events; a guard watches a writer)

**Hold**:
A wait for one signal before something is let go: a layout the pass booked, a view's first draw,
a surface's first frame after a swap, the settle of a return. A hold is named, is released once
by the signal it waits for or by its **Backstop**, and says which of the two released it. A hold
that is superseded by a newer one is a no-op when it fires.
_Avoid_: wait, timer, delay, debounce (a debounce coalesces repeats; it waits for nothing)
A hold is the `window.Hold` type: a name, a backstop, and a release that logs signal, landing or backstop and counts under `hold:<name>:<reason>`. The waiting element stays at its before-pose and the rest of the window keeps drawing. The X11 surface's cover, swap and size settling and the window-foreground reply are Holds today. _ADR 0028 (partly built): the hold as state in the frame's snapshot, and the wallpaper colours callback as a Hold, wait for the steps that build the snapshot and the editor's draft._

**Lazy mode**:
The Battery setting that stops the launcher animating while nobody is watching: the clock swaps its
digits instead of folding them, a working window's rim holds lit, and the status readings are sampled
less often. It is meant to become the default. See `docs/en/Launcher_Settings.md`.
_Avoid_: battery saver (Android's own), low-power mode

**Legibility correction**:
What a band's legends have to stand on at a page's rest: the opaque face under each row of the dock or the keyboard, and the legend tone chosen on the keyboard's bare face. The glass service keeps one per **page** and band (dock, keyboard, strip, panes) in its legibility store, which is what the tint sampler became: measured when the page rests and measured again only when the wallpaper, the palette, light or dark, the band's rest rectangle or its look changes. Keying on the page covers parallax. A crossing reads the two ends' stored corrections and blends the ink between pale and dark on the glass's own curve; it measures nothing, and a page never visited is measured once, at rest, before its first crossing.
_Avoid_: tint sample, even-out (that is the stage that narrows the wallpaper's range, not the stored value).

_ADR 0029 section 9 (built for the dock and the keyboard): the Dock's legends and the keyboard's palette drift between the two places' kept inks on the way from one to the other. The strip and panes bands have no consumer: Home's letters and the panes travel with their page._

**Look**:
The glass every surface wears, set on the Global card. It is chosen from a filmstrip of named Looks
swiped one at a time, full size on the live desktop: the shipped Looks, and Custom at the end, which
sets Opacity and Blur for every surface and keeps its values while other Looks are tried. Picking
any Look puts every surface on it, asking first if one holds an **own value**. One Look covers every
page and both orientations (ADR 0031).
_Avoid_: theme (the light, dark and black scheme is separate), preset, skin

**Material palette**:
The colours the launcher takes from the system's Material roles, from the wallpaper or from a colour
scheme: primary, containers, outline and the rest. Chrome, the in-app keyboard and terminal tools
follow it, and it is exported to `~/.termux/material-colors.sh` and `.properties` for scripts. A
keyboard swatch is either dynamic (follows the palette) or pinned (an explicit colour).
_Avoid_: theme colours, dynamic colours (the keyboard's word for an unpinned swatch)

**Own layer**:
The layer a **Linux window** stands on while it rests: a surface of its own under the launcher's
window, which the compositor fills directly, so the launcher draws nothing for its frames. Anything
that moves or composes the window brings it back to its view first (ADR 0058). Not a **Window
layer**.
_Avoid_: layer (on its own), overlay, promoted surface (in copy)

**Own value**:
A look value a surface holds for itself in place of **Global**'s: the Opacity or the Blur of the
Dock, the keyboard or a window. A surface without one **follows** Global. Nothing set on Global
clears it. Only the Dock, the keyboard and windows may hold one; the sheets (the drawer, search,
menus) wear the Dock's, and the Home widgets always wear the Look. It is cleared by Follow Global on its **own-value link**, by picking any Look
after the launcher asks, or by `follow` in **terl.conf**.
_Avoid_: cell (the look grid's earlier word), override, detached value
_ADR 0031: a value is read for the element, then **Global**, then the shipped default (`LookGrid.resolve`). Keys may still carry `@kind:`, parsed only so the appearance reset can delete them._

**Page glass declaration**:
How a **page** hands the **glass service** its own glass surfaces (panes, widgets, floats): the page lists them and the service joins them, so the page never registers glass itself.
_Avoid_: page glass consumer, glass hook

**Physical surface**:
The one look menus, popovers and raised pills wear instead of glass: a solid tonal fill from the
theme's surface containers (Raised: `colorSurfaceContainerHigh`; Base: `colorSurfaceContainer`), a
1 dp lit top edge, a faint rim and a real two-layer shadow. Never see-through and never blurred, so
widgets and the clock under it never read through. It follows light, dark, Black, Material You and
the scheme chrome through the Material roles. Built once in `com.termux.app.chrome.surface`
(`PhysicalSurface` the pure spec, `PhysicalSurfaceViews` to dress a view and make its rows and
dividers); the Home menu is its first user (#484).
_Avoid_: solid glass, opaque glass, card glass

**Plank**:
A glass surface treated as a plank on a centre pivot: it tips toward the finger and springs back.
A pane's press (`PanePlank`) and Home's pages tipping under the border drag (`PlankTilt`) are both
planks.
_Avoid_: card (a card is what departs or arrives during a pane change)

**Promote** / **Demote**:
To move a **Linux window** onto its **own layer**, after it has rested and posted for the dwell;
and back to its view, at once for anything that moves or composes it.
_Avoid_: swap, detach

**Raised**:
The tier of glass that stands over the content or other chrome: Floats, a floating keyboard, the
command palette, the drawer and its layers, Overview, the Workspace list, the A–Z rail, sheets,
menus, popups and cards (`TrmxGlass.Stand.OVER`). It always wears at least the Tint stop's Blur
(12 dp) unless it holds its own Blur or is opaque; **Thicker glass behind text** lifts it to a 60%
floor. It shows a Workspace's Wallpaper tint whole. Edit mode's own glass is floored always.
_Avoid_: elevated (v1's rule), floating (that is a dock Style)

**Screen veil**:
The painter of a screen effect's lines and tint (`RetroVeilView`). It lays them on the ground round a
bare window and lends them to a pane that is no terminal; over the chrome it lays nothing, which
wears a **Case**. _ADR 0070, 0077._
_Avoid_: overlay, scanline layer

**Shared frame**:
The one wallpaper picture, blurred once per radius into a frame wider than the screen (1.5 times),
that every glass surface samples at its live screen position on every draw. It is why nothing
re-blurs or cuts a bitmap while pages slide, and why glass stays registered to the wallpaper during
parallax. Held at blur resolution, about a quarter of the screen. See ADR 0002, 0004 and 0005.
_Avoid_: blurred wallpaper, backdrop crop (the retired per-surface cut-outs)

**Slab**:
The rounded sheet of glass a pane or a Home page is drawn on: its outline
(`PaneGlass.slabOutline`) sets the radius the glass and its rim are cut to. Anything that copies a
pane while it moves, such as the departure card, copies the slab and nothing around it.
_Avoid_: tile, card, panel (the Panel is the dictation text)

**Display scaling**:
The Display's own scale (edit mode's Workspace card › Display tab, the scale rail on its window,
Settings › Linux apps › Display › Resolution): 100% is the screen's own pixels, more makes
everything in it larger. The launcher's own text follows Android's Font size; it has no text size
of its own (removed 2026-12-12).
_Avoid_: zoom (the terminal's pinch)

**Thicker glass behind text**:
The switch under Global › Reading that makes glass carrying text more solid: base chrome lifted to
a 30% Opacity floor, raised glass to 60%, the drawer's frost to the Mist stop, in Looks that wear
the floors (Clear and Prism wear none). It moves no Blur; raised glass blurs either way. Contrast
and **Adaptive legibility** change ink only (`TrmxLookStore.readableGlass`).
_Avoid_: readable glass (in user-facing text), legibility floor switch

**Tint amount**:
What Look › Custom's Tint slider sets since phase B: how much accent colour is mixed into the
Look's own colour, 0 to 100, from any Look. 100 is the Tint Look's Material blend. The **Hue** pill
picks which accent (primary, secondary, tertiary).
_Avoid_: tint strength (the old meaning, a share of the Look's tint family)

**Vibrancy**:
Look › Custom's saturation of what the glass shows, 0.7x to 1.5x: baked once into the shared frame
the glass samples, never into the bare wallpaper. 1.0x in every Look.
_Avoid_: saturation of the wallpaper

**Wearer**:
Where a piece of glass is worn, as far as deciding what it wears goes. There are nine:
- the tiled window;
- the Float;
- the Home widget;
- the Dock (with the top bar and the strip behind Android's status bar);
- the docked keyboard;
- the floating keyboard;
- the sheet or popup (menus, cards and the Marks title capsule too);
- the drawer;
- edit mode.

Each wearer stands in one tier (**Content layer**, **Base chrome** or **Raised**) and reads its values from one **surface**. Its answer is all of it: Opacity, Blur, grain, tint, corners and the fills that follow from them (an **Element on glass** standing on it, a bare window's cover). A wearer is finer than a surface: a Float and a tiled window are both the Windows surface, but one is Raised and the other is not. Decided 2026-12-18.
_Avoid_: place (a Display or Workspace place), site, surface (the editor's holder of **own values**)
