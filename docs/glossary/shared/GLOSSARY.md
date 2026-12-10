# Shared

Words that mean the same with either desktop: wallpaper, glass and look, widgets, Linux apps,
local AI, voice input, settings, tlstore, and the project's own words (editions, releases, pong).
A term that differs under Terl says so in an _Under Terl_ note.

Terms are alphabetical within each section. `_Avoid_` lines list the words not to use for a term.

## Language

### Wallpaper, Linux apps and the terminal

**App menu**:
The card a long press on an app icon opens, on the dock, on Home or in the drawer: grouped rows
with a small arrow to the icon, in the system palette's shades (decided 2026-10-23). Rows, in
order: notifications when badged, the app's shortcuts, Widgets, App info, Add to home, Pin or
Unpin, Change icon (with Reset icon once one is set), Uninstall. Home's own long press is
a sheet, not a menu: it has more to show.
_Avoid_: context popup, anchored menu (the class), popup, context menu

**Command palette**:
The launcher's one search: apps, Linux apps, Home actions, contacts, sessions and open windows in one ranked list, where a leading `>` keeps only the actions. There is one palette: under Terl it opens inside the **control bar**, whose glass grows upward to hold it; without Terl it stands on its own glass above the dock and the keyboard. Its results are one column of rows with the search line on the card's bottom edge, beside the keyboard, the best match on it and the rest stacked upward (decided 2026-12-08; the search line moved from the top edge 2026-12-09); with nothing typed the rows are the most-used ones, under the **Glance line**: **Glance**'s reading on one line (date and weather at the start, the one item at the end), which a hold offers to hide (`GlanceReading`, the one reading the widget and the line share). Its rows follow the place in front: terminal actions only with a terminal window in front, Home's rows (Add widget) only on Home. `bar.search` and `app.command_palette` are two ids for it. In code `TerminalCommandPaletteController` (one presentation; the older terminal and Home presentations and their keycap strip were removed 2026-12-02).
_Avoid_: command dock, search sheet, launcher search, keycap strip
_Under Terl: the **command palette** opened with nothing typed shows the user's most-used rows, All apps among them._

**Commit** (a key):
The moment a key press is sent: on release, never on finger-down, so a swipe legend, a long press or
tap correction can still decide which key it was.
_Avoid_: send, key-down

**Depth effects**:
What the user sees, and what the switch is called, in the Wallpaper card of **edit mode** (ADR 0052):
the wallpaper made into a **Layered photo**. The switch works on any managed photo, because the
launcher keeps the original of the current one. Once made, the card holds In front (depth-cut
photos), Clock behind the subject, Move with the phone and Also on the lock screen. While Depth
effects is selected, taps on the live picture choose the **subject mask** until the user steps out
with the bar or Done. Changes preview on the live screen and are set on Done, one Undo step each.
_Avoid_: Layered photo (in anything a user reads), depth wallpaper, 3D wallpaper

**Desktop**:
A whole Linux desktop the user installs and opens as one thing: XFCE, LXQt, MATE, Plasma, sway,
labwc. It is listed in the drawer with the **Linux apps**, and the apps opened inside it stay
inside it. Under **X11 Display** it takes the **display** for as long as it runs; under **Wayland
Display** it is one **Linux window**. A desktop made for X11 can open under either; one made for
Wayland opens only under Wayland Display, and none is offered yet.
_Avoid_: display (that is X11 Display or Wayland Display), session (a terminal's), desktop
environment (too long for a row, and wrong for sway and labwc), DE, window manager (in copy)

**Echo**:
What the shell writes back for a committed key, drawn in the terminal; the typed character appearing
is the echo, not the key press.
_Avoid_: local echo (the app never draws a character before the shell sends it)

**Framing**:
Placing a picture under the wallpaper picker's dotted overlay: the centre cell is the **home view**
and the lines run out as far as the **reach** goes on each side. One step for Photo, Layered photo,
Video and a photo under a Shader (ADR 0047).
_Avoid_: cropping (nothing the user sees is cut to the screen; the picture keeps its reach)

**Home view**:
The screen-sized part of a **managed wallpaper** that Home page 1 shows at rest, and that the lock
screen shows. The user frames it in the wallpaper picker; every other page's view is measured
from it, to its right and, for the AI page, to its left (ADR 0047).
_Avoid_: crop, safe area, focus area

**Layered photo**:
The name in code (`LayeredMaker`, `LayeredPhotoWallpaper`) and the old name of **Depth effects**: a
**managed wallpaper** made from one photo and held as a background, an optional **wallpaper
clock** and the subject in front. It is made on purpose, from the Depth effects switch (ADR 0052,
which replaced the Layered button of the wallpaper picker; ADR 0044, spec #464).
_Avoid_: depth wallpaper, depth photo (Depth is a glass setting), 3D wallpaper

**Linux app**:
An app installed in the prefix or in a `proot-distro` container, read from its desktop file and
listed in the drawer under Linux Apps beside the Android apps. Under **X11 Display** a tap runs it on the
**display**, opening a display window if none is up; under **Wayland Display** it opens a **Linux
window**. One marked `Terminal=true` opens a new terminal **window** under either. A **desktop**,
the **Terminal** entry and the Display entry are listed with them.
_Avoid_: X11 app (some run in a terminal), desktop entry (the file, not the app)

**Managed wallpaper**:
A wallpaper set through the launcher's own picker, of which the launcher keeps its own copy.
Only a managed wallpaper can move with parallax; a wallpaper set anywhere else stays still.
_Avoid_: custom wallpaper, in-app wallpaper

**Notice**:
The one transient message in the app, on a pill centred at the top of the screen, inside the
terminal's rim while a terminal is on screen. Replaces stock toasts.
_Avoid_: toast, pill (that is the dictation card), banner, chip
_Under Terl: Terl's own messages are a small glass pill that drops from the top, held longer the more it says and longest when it offers Undo._

**Parallax**:
The wallpaper panning by a fraction of the distance while the pages slide sideways, with the
glass on every surface staying aligned to the wallpaper behind it. Edit mode's Wallpaper card
labels its switch "Parallax".
_Avoid_: wallpaper scroll, wall motion, Drift

**Reach**:
The picture a **managed wallpaper** keeps beyond its **home view**, on any of the four sides: the
room **parallax** travels into, and for a **Layered photo** the little extra its layers need. A side
with no reach does not move that way (ADR 0047).
_Avoid_: overscan, bleed, margin (margin is the layers' share of the reach)

**Read-out**:
A fleeting **notice** naming what a key just did or something still under way, such as a pane's
size in cells during a resize drag. A new label swaps its words in place, and any real notice
displaces it.
_Avoid_: size banner, resize overlay, hint

**Slide depth**:
The subject of a **Layered photo** travelling a little further than its background while the
pages slide. Always on; it adds to **parallax** and stops when the pages stop.
_Avoid_: layer parallax, depth parallax

**Subject mask**:
The part of a **Layered photo** that stands in front of the **wallpaper clock**: found by the
phone, then added to or taken from by the user's taps, or on a smaller phone the near part of the
picture. One mask per photo, however it was arrived at.
_Avoid_: cut-out, foreground, segmentation

**Surface**:
One piece of glass whose look can be set, also called an **element** in the look grid: the status
bar, the dock, the keyboard, the terminal (the canvas), the **Widgets** (the Card-form widgets'
glass on a Home page) and the **Sheets** (the app drawer, folders, anchored menus, the command
palette, notices and the Home float, which share one set of cells). In code it is a
`SurfaceSlot`. The status bar, the dock and the keyboard may each hold an **own value** for
Opacity and Blur and otherwise follow **Global**; the Widgets and the Sheets hold nothing of their
own; the terminal has its own background (ADR 0031). AGENTS.md's "Hit every surface" uses the word
more broadly, for every path a change has to cover.
_Avoid_: panel, layer, widget (for the Widgets element say "the Widgets surface")
_ADR 0031 (accepted, not yet built): as built every element holds every look property, per kind of page._
_Under Terl: the surfaces are the **control bar**, the keyboard, **windows** (every kind wears one card), the sheets (search, the drawer, Overview, menus, notices) and the Home widgets._

**Terminal engine**:
What reads a pane's output and keeps its screen and history: **Standard** (the Java core Termux
has always had) or **Fast** (libghostty-vt, Ghostty's terminal library, about 20 times quicker at
reading heavy output). Chosen on Settings › Terminal › Clipboard & compatibility for panes opened after the
change; offered only in builds that carry the library. A native crash with a Fast pane open turns
Fast off for new panes until the app is updated. In code a `TerminalContent` behind
`TerminalSession.chooseEngine` (ADR 0026); `debug.tl.terminal_core` overrides it for testing.
_Avoid_: core (in prose), backend, Ghostty mode, renderer (drawing is the same for both)

**Terminal entry**:
The launcher's own app entry, pinned to the dock at migration and listed in the drawer: a tap goes
to the **Terminal** at the window you left, opening one if there is none; a long press opens a new
**Home float** on the page you are on, as Home's long-press Terminal item does.
_Avoid_: terminal icon (in prose), Create Pane, Open Workspace

**Use as**:
Home screen (the default) or Terminal only, asked on the welcome sheet's first page and kept in
Settings › General › Launcher beside **Start in** (`use_as`, policy in `UseAs`). Terminal only takes
the Home page off the wall, hides Home's settings, drops Home from Start in and removes the Home
card and both Match rows; the home press lands on the Terminal. Whether the app is the phone's
home app is a separate choice.
_Avoid_: usage mode, launcher mode, terminal alone
_ADR 0015 (proposed): retires as a setting; the welcome sheet's choice only seeds the wall._

**Wallpaper clock**:
The clock drawn inside a **Layered photo**, between its background and its subject. It is part of
the wallpaper on every page, centred when the **home page** is in front, and moves with the
wallpaper. It is not a widget. Outside edit mode it takes no touches; in **edit mode** it is a
**thing**: a tap selects it, a drag sets its height, and its **card** holds Face, Size, Colour and
Date under the time (ADR 0052).
_Avoid_: depth clock, lock clock, clock widget (that is the built-in widget on a Home page)

**Wallpaper tilt**:
A **Layered photo**'s layers moving as the phone is tilted, on Home pages only. Off unless the
user switches it on. Tilt alone names a page motion.
_Avoid_: gyro parallax, 3D parallax; **parallax** is the pan while pages slide

**Window layer**:
One of the six named layers of the launcher's window, back to front: ground (wallpaper, live scene, the X11 surface), pages, chrome, sheets, editor and notices. The layer's number is the only Z between layers; inside a layer the order is child order, and elevation only draws shadows. Not an **open layer**, which lives in the sheets window layer.
_Avoid_: layer (on its own), z-level, overlay
_Built so far: every top-level view stands in a layer's host (ground, chrome, sheets inside the launcher's shell; editor and notices beside it), runtime views join their host through `WindowLayers`, and `bringToFront` is gone. The shell's body holds the pages and, until the stacks move, the chrome laid out against them; elevation orders nothing but the A-Z row and the edge stacks, which the row rebuild (#260) replaces; every other elevation draws a shadow (ADR 0028)._

**X11 Display**, **Wayland Display**:
The two ways Linux apps reach the screen, chosen under Settings › Linux apps › Linux apps open
in, where Wayland Display is offered as **Windows** and X11 Display as **Single screen**. **X11
Display** is the embedded X server and its one **display window**; **Wayland Display** is the
launcher's own compositor (`wayland-host/`, its own process), which shows each app window as a
**Linux window**. X11 Display is the default and stays until the developer says otherwise; Wayland
Display is in every build, CI's included, unless it is made with `-Pwayland=false`.
_Avoid_: backend (in copy), Termux:X11, compositor (in copy)

### Look and motion

**Adaptive legibility**:
The switch beside Contrast on the Global and Terminal cards (one stored value, off by default).
Off, the wallpaper's lightness range and ink are measured once from the whole still picture and
every glass item (panes, Home floats, widgets, dock, keyboard, status bar, strip) takes its
correction and ink tone from that one measurement, so moving an item changes nothing about it.
On, each item measures the wallpaper behind itself (ADR 0014, amendment of 2026-11-20;
`LegibilityScope`).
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

**Counter table**:
The tally of every hold release, guard hit and invariant, one line per name with its count, first and last time and last detail. It lives outside the motion log's ring, so it survives the ring rolling over; `launcherctl motion-log dump` ends with it after a `--- counters ---` line and `motion-log clear` resets it. It counts only while the motion log is on. The 2.0 release bar reads it: every guard and an unexpected backstop at zero after a day of use.
_Avoid_: stats, metrics

**Edge** (the slider):
Look › Custom's colour split along the glass edge, shown with Depth where the edge is drawn
(Android 13+): 0 no fringe, 40 Glint (Clear's corner glint), 100 a bold coloured edge about
3.5 dp wide all round. It is the stored dispersion (`fancier_glass_dispersion`). Clear ships 40,
the other Looks 0. It replaced the Off/Glint/Prism pill (2026-10-17).
_Avoid_: Prism for this control (the retired third step; since 2026-12-09 Prism is one of Terl's **Looks**), edge light (the gathered light itself, which is fixed)

Shade, a dimmer layer under the tint, was retired on 2026-10-17; a stored value is dropped.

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
A **Hold** that keeps a window from drawing until the first frame is right: the keyboard reveal
gate, the first-draw gate. A gate's **Backstop** is short, because a gate that stays shut is a
black home screen.
_Avoid_: block, freeze
The window's first frame after a relaunch is a gate on the frame pipeline: the relaunch reveal holds it for the surface it carried, with frame-count and time backstops. The first-draw gate waits through the **First-layout helper**. _ADR 0028 (partly built): the keyboard reveal gate and close correction are deleted in step 3, after which nothing else cancels a draw._

**Glass service**:
The one registry every glass surface joins. An entry names its element (the look cells it reads), the view it draws in, the kind it wants and a budget priority (dock, then floats, then widgets); the service owns the granted kind, the layers, refresh, commit order and release. There are four kinds: **Wallpaper** (the stored pre-blurred frame), **Snapshot**, **Live**, and **Compositor** (the keyboard's frost over the X11 screen on the display window, falling back to Wallpaper). A surface keeps one picture for its life, and its kind changes only on a policy event (the Live blur switch, battery saver, a memory trim, a slot freeing).
_Avoid_: backdrop service (the 0021 name), blur manager
_ADR 0029 (accepted, partly built): the registry, its four kinds, the Live core and the commit as the frame table's last step are built (`com.termux.app.glass`), and the commit walks the entries back to front by window layer. The dock, floats, widgets, pane slabs and the tab, the panels (drawer, palette, sheet, menus) and the keyboard's Compositor frost have joined: panels pay from the same eight Live slots, a slab is aimed in the commit and nobody pushes it, and the Compositor falls back to Wallpaper on a policy event or a failure. The bars and the foot join in later steps._

**Global**:
The look every glass surface wears until it holds an **own value**: one value for each look
property, set on the Global card. A surface **follows** Global where it holds none. Settings rows,
presets, the wallpaper policy and launcherctl write Global unless they name a surface.
_Avoid_: Base (the earlier word, renamed in ADR 0031), default (the shipped value is the default; Global is what the
user set), inherited and detached (the old flag words)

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

_ADR 0029 section 9 (built for the dock and the keyboard): the dock's legends (extra keys, tiles, prompt line) and the keyboard's palette drift between the two pages' kept inks on a look-only crossing. The strip and panes bands have no crossing consumer: the A–Z letters belong to Home's rail and the panes travel with their page._

**Look**:
The glass every surface wears, set on the Global card. Its slider has five
stops: Clear, Mist, Tint, Solid and Custom. A surface's own slider moves the Look to Custom by
itself; Custom is never a gate. One Look covers every page and both orientations (ADR 0031).
_Avoid_: theme (the light, dark and black scheme is separate), preset, skin
_ADR 0031 (accepted, not yet built): as built Home and the Terminal each hold a Look of their own (ADR 0013)._
_Under Terl: chosen from a filmstrip of named Looks swiped one at a time, full size on the live desktop: the shipped Looks, and Custom at the end, which sets Opacity and Blur for every surface and keeps its values while other Looks are tried. Picking any Look puts every surface on it, asking first if one holds an **own value**. There is no five-stop slider._

**Material palette**:
The colours the launcher takes from the system's Material roles, from the wallpaper or from a colour
scheme: primary, containers, outline and the rest. Chrome, the in-app keyboard and terminal tools
follow it, and it is exported to `~/.termux/material-colors.sh` and `.properties` for scripts. A
keyboard swatch is either dynamic (follows the palette) or pinned (an explicit colour).
_Avoid_: theme colours, dynamic colours (the keyboard's word for an unpinned swatch)

**Own value**:
A look value a surface holds for itself in place of **Global**'s: the Opacity or the Blur of the
status bar, the dock or the keyboard. A surface without one **follows** Global. Nothing set on
Global clears it; the **reset arrow** does.
_Avoid_: cell (the look grid's earlier word; a **Cell** is a page's stretch of the wall), override,
detached value
_ADR 0031 (accepted, not yet built): as built a value is a cell of the look grid, keyed `look.<property>[.<element>][@kind:<kind>]`, read element on the kind, element everywhere, every element (the "all glass" scope, shown as Global since #482) on the kind, then Global; every element has a cell for every property._
_Under Terl: only the **control bar**, the keyboard and **windows** may hold one; the sheets and the Home widgets always wear the Look. It is cleared by Follow Global on its dot, by picking any Look after Terl asks, or by `follow` in **terl.conf**._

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
The dock's press reaction (`DockPlankController`) and the pages tipping under the border drag
(`PlankTilt`) are both planks. The off-dock apps sheet is also called a plank in the Fancier Glass
spec.
_Avoid_: card (a card is what departs or arrives during a pane change)

**Shared frame**:
The one wallpaper picture, blurred once per radius into a frame wider than the screen (1.5 times),
that every glass surface samples at its live screen position on every draw. It is why nothing
re-blurs or cuts a bitmap while pages slide, and why glass stays registered to the wallpaper during
parallax. Held at blur resolution, about a quarter of the screen. See ADR 0002, 0004 and 0005.
_Avoid_: blurred wallpaper, backdrop crop (the retired per-surface cut-outs)

**Slab**:
The rounded sheet of glass a pane, a Home page or a display window is drawn on: its outline
(`PaneGlass.slabOutline`) sets the radius the glass and its rim are cut to. Anything that copies a
pane while it moves, such as the departure card, copies the slab and nothing around it.
_Avoid_: tile, card, panel (the Panel is the dictation text)

**Stand-in**:
A still copy of a display window's picture that stands in for its `SurfaceView` while the wall
moves (`wall/SurfaceStandIn`). A surface is composited outside the view hierarchy, so it cannot
tilt or take a layer; the stand-in is a plain view that can. The picture freezes for the few hundred
milliseconds of the motion.
_Avoid_: screenshot, freeze frame

**Text size**:
Edit mode's Global card (Reading tab) labels it "Display scaling". A **Global** slider, 80% to 150%: one size for the type the launcher draws itself,
the terminal font, the keyboard's key legends and the chrome labels (status bar figures, window
chips, the dock strip's titles, Home's app labels). Each is drawn at its own size times it, so a
surface's own size stays an offset: pane zoom and the terminal font setting, Home's label size.
100% is every install's sizes as they were (`text_size_percent`, unset until moved).
_Avoid_: font scale (Android's own, which still applies on top), zoom (the terminal's pinch), Text size (in edit mode)
_ADR 0031 (accepted, not yet built): as built the slider sits on the Terminal card under the name Font size._

**Tint amount**:
What Look › Custom's Tint slider sets since phase B: how much accent colour is mixed into the
Look's own colour, 0 to 100, from any Look. 100 is the Tint Look's Material blend. The **Hue** pill
picks which accent (primary, secondary, tertiary).
_Avoid_: tint strength (the old meaning, a share of the Look's tint family)

**Vibrancy**:
Look › Custom's saturation of what the glass shows, 0.7x to 1.5x: baked once into the shared frame
the glass samples, never into the bare wallpaper. 1.0x in every Look.
_Avoid_: saturation of the wallpaper

### Widgets

The launcher's own Home widgets after the redesign (ADR 0010, research
`project-docs/active/widget-redesign-research.md`).

**Bare**:
A widget drawn without its card: its ink sits straight on the wallpaper and nothing is drawn behind
it (decided 2026-10-27; it used to lay a soft dim where the ink would not read). Only the ink adapts:
its tone moves, or it flips to the other side, and on a wallpaper where neither reads the text may
fall short. It is an opt-in per widget, offered by the Clock, **Glance** and Weather. The **Look**'s
Clear stop does not turn it on.
_Avoid_: Clear (that is a Look stop), transparent, no card

**Clock face**:
One of the designs a clock is drawn in: Analog, Numerals, Slab, Flip, LCD, LED matrix, Tape and
Minimal, the same designs in the status bar and on the Clock widget. A new Clock widget starts on the
bar's current face, and from then on each is chosen on its own.
_Avoid_: clock style (the setting's old name), skin, Analog clock and Digital clock (the two widgets
the Clock replaces)

**Device**:
The widget for the phone's own state: battery first, then storage, memory and temperature as it
grows, and the processor only where the launcher has privileged access.
_Avoid_: Battery widget, System widget (the two it replaces), stats

**Glance**:
The one-row widget for the first look of the day: the date, the next event, the weather, the next
alarm and, when low and not charging, the battery. It draws **Bare**. It never shows the time, which is the Clock's.
_Avoid_: At a Glance (Pixel's), summary, today

**Notes**:
The widget that shows a markdown file from the home folder, opening it in the editor on a tap.
_Avoid_: Scratchpad (as the widget's name; the scratchpad is the toggled floating terminal), memo

**Widgets on glass**:
The **Look**'s one switch for whether the launcher's widgets wear its glass, following **Global**. A
widget's own Glass switch can still set it apart.
_Avoid_: widget glass (for the per-widget switch alone), glass mode

### Tlstore

The store's design lives in [PickleHik3/tlstore](https://github.com/PickleHik3/tlstore); these
terms are kept here because the launcher's own code and docs still use them.

**dawn**:
A terminal program in tlstore's catalog, not part of the launcher. It draws headings with kitty text
sizing (OSC 66) and is a client of the launcher's embeddings endpoint, which is why several
On-device AI details cite the "dawn brief". See `docs/en/Programs_Inside_The_Terminal.md`.
_Avoid_: the launcher's assistant

**Facts strip**:
The dim line under the standfirst: state and version, licence, author, size, `starred`.
_Avoid_: metadata, facts table

**Featured item**:
The one item, chosen by hand in the catalog, that the Front page starts on and marks `new` until
it is installed.
_Avoid_: hero, spotlight

**Front**:
The store's first screen: the header of the item under the cursor over the list of every item.
_Avoid_: home, apps page, cover

**Header**:
The top of every store screen, at the same rows on each: the item's picture, its name in the
script face, its standfirst and its facts strip. On Front it follows the cursor; opening an item
keeps it still.
_Avoid_: hero, masthead (the single top row with the mark and the repo link)

**Item**:
One thing a person can choose to install from tlstore, by name (`fastfetch`, `fish-shell`).
_Avoid_: package, app, tool

**Part**:
Something an item brings along that cannot be installed on its own (`fisher`, `musl-loader`).
_Avoid_: dependency, component

**Setup**:
An item that is the launcher's own arrangement of files and programs (`fish-shell`), not someone
else's program. A setup has no upstream and is never starred, nor are the programs it brings.
_Avoid_: dotfiles, config, bundle (the catalog kind that happens to hold it)

**Standfirst**:
The one line we write about an item: what it is for, in plain words, under its name.
_Avoid_: tagline, summary (the catalog's `summary` column is the old one-line description)

**tlstore**:
A simple store where prebuilt binaries for termux-launcher are distributed: the tools and configs
the launcher shows off but does not ship in the APK. It is a separate repository, [PickleHik3/tlstore](https://github.com/PickleHik3/tlstore); the
launcher pins the release it ships (`app/tlstore.lock`) and installs `tlstore`, `tl` and `tls`,
which are the same command. See `docs/en/Tlstore.md`.
_Avoid_: the store (for the command), package manager (for the store's catalog)

**Upstream**:
The outside project an item's program comes from, named by its GitHub repository
(`fastfetch-cli/fastfetch`). Stars go to upstreams. An item keeps its upstream when its recipe
patches the program.
_Avoid_: origin, source (the catalog's `source` column is where the file is fetched from)

### Local AI

**Default model**:
The model On-device AI answers with when a program, or the Assistant page, names none, chosen in the
launcher's AI settings. In code it is the `tai_role_default_assistant` role (ADR 0027).
_Avoid_: default assistant model (its old name), current model, loaded model (a model can be the
default without being loaded)

**Feature** (AI feature):
A launcher task that uses a model: the assistant, cleanup, app sorting, Dawn search, Dawn chat, voice
typing, read aloud. Each has its own model picker in the Model Centre. In code it is a `TaiFunction`.
_Avoid_: function (in prose), role, task

**Feature check**:
The part of the benchmark that runs each feature's real workload on this phone, compares CPU and GPU
and speculative decoding on and off, and records the result the feature load plan reads.
_Avoid_: speed test, feature bench

**Feature group**:
Features that work together and stay loaded together while in use: voice typing and cleanup, Dawn
search and Dawn chat, a spoken Dawn conversation.
_Avoid_: session, bundle

**Feature load plan**:
The one answer to "how does this feature run on this phone": on-device or remote, the model, CPU or
GPU, speculative decoding, the context window and how long the model stays loaded, each with the
reason it was chosen (your pick, measured on this phone, or the phone's default). Requests name the
feature and the runtime follows the plan; the Model Centre shows the same plan.
_Avoid_: load policy, load options (those are what one load was given, not the plan)

**Feature request**:
The one way a Feature asks for an answer: it names the Feature, the messages and where the answer
goes, and gets back events (Waiting, Loading, Text, Done, Error) and a handle that cancels that
request alone. It follows the Feature load plan, chooses on-device or remote and loads the model.
Launcherctl's chat routes, the Assistant page and Cleanup all go through it (ADR 0027).
_Avoid_: chat call, request pipeline, transport

**Free online assistant**:
A service with a free plan whose key the user gets in the browser and pastes in Settings › AI; it
becomes the remote provider the Assistant's requests use. The services are data
(`FreeAssistantProviders`); the app never ships a key.
_Avoid_: cloud key, shared key

**GPU verdict**:
Whether the phone's GPU gives fast, correct answers. It starts from a rule by GPU family and becomes a
measurement once the self-test or a feature check has run on the GPU; "Try GPU again" clears it.
_Avoid_: GPU path (the code's name for the family rule), GPU support

**Launcherctl**:
The launcher's localhost HTTP server and its command-line tool. The server exposes the OpenAI- and
Ollama-compatible endpoint, model management, app launch, the pane routes a shell uses to drive
terminal panes of its own, notifications, progress, clipboard and the device commands. `launcherctl`
is the client for everything but AI, and `tai` is the client for the model routes. Both read
`~/.launcherctl/endpoint` and `~/.launcherctl/token`. See `docs/en/LauncherCtl_API.md`.
_Avoid_: the API server, the launcher daemon

**Model availability**:
Which models are on this phone and, for a Feature, which model serves it and that model's state:
missing, downloading, on the phone, loading, loaded, remote ready, remote not set up. Every screen
that shows a model's state reads it here (ADR 0027).
_Avoid_: model presence (presence means loaded in the runtime), installed models, model status

**On-device AI**:
The launcher's on-device AI: the models it holds and the local endpoint programs in the terminal
talk to. Programs reach it the way they reach any OpenAI-compatible service. Its runtime and
command are **TAI**.
_Avoid_: the AI backend, the internal AI, the model server, TAI (as a product name in prose)

**Speculative decoding**:
Generating several tokens per step from a draft the model checks, so replies come faster. Only some
model files support it.
_Avoid_: Eagle, MTP, draft model (older names in code, the CLI and the bench)

**TAI**:
Short for the on-device AI runtime: the `tai` command, the `com.termux.ai` code prefix and the
`:tai_runtime` process that keeps native model work out of the app process. In prose the product is
On-device AI; "TAI" appears in code, the CLI and the few in-app strings that still say it.
_Avoid_: TAI (as a product name in prose)

### Voice input

**×**:
The pill's discard: it stops listening if need be, throws the text away and closes. A sideways swipe
of the card is the same. It never means stop.
_Avoid_: close (on its own), bin (retired)

**Cleanup**:
The one pass a local chat model makes over the whole dictation once it pauses, at the level chosen in
Settings (Light or Polished; off by default). The panel marks what it changed, and the cleaned text
is what ✓ and Copy use; a refusal or an answer falls back to the text as heard. A dictated command
never goes to the model: command formatting handles it.
_Avoid_: polish (the setting's old name), rewrite, per-phrase cleanup

**Command formatting**:
The fixed, model-free rules that write a dictation starting with a command name as a command:
"L S dash La" becomes `ls -la`, "cd slash home" becomes `cd /home`. It runs whatever the length and
whether cleanup is on or off. The panel shows it like a cleanup, and undo takes it back.
_Avoid_: command cleanup, command rule (the model prompt's old rule)

**Dictate key**:
`tool:voice.dictate` on the extra-keys row: starts or stops a dictation on any page, with the
keyboard up, down or not the launcher's.

**Dictation**:
One stretch of speech-to-text, from the voice key or the Dictate key until it pauses (a second tap,
the pill's pause, the silence timeout). What is said collects in the panel as heard; nothing is typed
while the user speaks.
_Avoid_: voice typing (the Android recognizer's path), voice session

**Dictation pill** (renamed 2026-11-30 from plain "Pill"; "pill" alone is now only a shape word):
The dictation card at the top right of the page viewport while a dictation is up: a strip (state,
a few words of detail, the handle, ×), then the panel. Same corner on every page until moved by
its strip. The screen stays on for as long as it is up (released after 3 minutes of untouched
waiting text, and at once when it closes or the app pauses).
_Avoid_: voice indicator, overlay, pill (alone)

**Dictation pill handle** (renamed 2026-11-30 from "Pill handle"):
The strip along the top of the dictation pill, with its short centred handle: dragged, it moves the
dictation pill anywhere in the page viewport, remembered per orientation beside the floating
keyboard's spot; a double tap puts it back in the top right corner. Placed low, the panel grows
upward.
_Avoid_: drag bar, grip (the floating keyboard's resize corner)

**Insert**:
✓: the dictation typed once where the keyboard would type on the page on screen, never with an
Enter. Where nothing takes typing, it copies instead.
_Avoid_: replace, swap (the retired in-place rewrite of the terminal line). The pane's rounded
"insert" under the Docked **Style** is a different thing; say "the pane insert" there.

**Mic sensitivity**:
How readily quiet speech opens a phrase: Normal (the default) or High. It sets how far the audio
Silero judges is lifted to match the room, and the voiced time a phrase needs. High catches soft
speech and hears nearby talk and TVs more.
_Avoid_: gain, VAD threshold, microphone volume

**Panel**:
The dictation card's body under its strip, growing downward (upward when placed low): the
dictation's text (seven lines, the oldest scrolling off the top) over one row of controls: pause
with the waveform in it (resume once the microphone is closed), undo, Copy and Insert. It is where
the text waits until Copy or Insert is used. Text as heard is italic in the secondary colour;
cleaned text is upright in the primary one.
_Avoid_: transcript view, preview

**Pause / resume**:
Pause stops listening: the phrases still transcribing arrive, then the cleanup runs on its own.
Resume listens again and carries on the same text; the next pause cleans all of it. The voice key
and the Dictate key do the same (start, pause, resume).
_Avoid_: stop (the × is not a stop)

**Undo**:
The panel's icon that puts the cleaned (or formatted) text back to what went into the cleanup: the
text as heard, or as carried on from. It turns into redo. It is only there while there is a cleanup
to take back.
_Avoid_: raw toggle, long-press (retired)

### Settings

The words for the launcher's own settings and the one list of them (spec #311).

**Setting declaration**:
One setting written down once: its dotted id (`terminal.contrast`), kind and range or choices,
default, store and key, refresh, reset group, the complaints it answers, whether the Assistant may
offer it and whether it is exported. A declaration is a constant, so the store's getters take their
range from it and each range is written once. The look grid, the layout documents and the font
sizes (whose key follows the display and whose range follows the screen's density) are reached
through adapters instead of one declaration per value.
_Avoid_: entry, setting definition

**Settings applier**:
Carries out the refresh a setting declaration names after a save: at once while the launcher is on
screen, otherwise when it next comes back. A declaration whose key a preference listener already
refreshes says so, and the applier adds nothing.
_Avoid_: styling request (one of the refreshes it can run), refresh manager

**Settings registry**:
The one list of the launcher's settings. Settings rows, the Appearance editor, `launcherctl config`,
backup restore, resets and the Assistant all read and save a setting through it. A save returns a
Change (old and new value) or a Refusal (the reason and the allowed values). Storage does not move:
it reads and writes the stores and keys the settings already use. Its index (lookup by id, titles,
complaint phrases) builds only when something asks for it, never at start-up.
_Avoid_: settings service, config (the file and the command are faces of it, not the source)
_Under Terl: Settings holds behaviour only, grouped by place (Home, Gestures, Workspace, AI, Keyboard & input, System). Anything that can be seen is changed where it is, in **edit mode**. While Terl is used as a terminal, Home's settings and cards are hidden and one line in their place says Home is off, with Change; search still finds them with that note. Settings opens on its search field, then the groups, each one page, no page deeper than two levels; a Changed filter lists every setting moved from its default, each with its reset. Settings search reaches every row and every edit-mode control, and **terl.conf** lists the same settings._

### Project and process

The words for how the project is built, shipped and tested. AGENTS.md has the rules; these are the names.

**Baseline**:
A performance number measured on pong that a change must not move the wrong way: idle PSS, frame
time while typing, frame rate at rest, cold start. A move bigger than the noise in the wrong
direction makes the change **red**. The table is in `docs/agents/performance.md`.
_Avoid_: benchmark (that is `tai benchmark`), target (a target is a goal not yet met)

**Budget**:
A limit the code enforces on what a store may keep, as a constant beside the store with a test that
asserts it: `KittyImageStore.FrameBudget`, `LauncherIconStore`, `DockIconCache`,
`WallpaperBlurCache`. Anything that holds pixels has one. See `docs/agents/performance.md`.
_Avoid_: cap, quota (in prose; `frameQuotaForThisDevice` is the code's name for a budget's size)

**Companion apps**:
Forks of the Termux plugins (termux-api, termux-styling, termux-boot), one branch per edition and
released on their own cadence, not with a launcher cut. A plugin is only granted the launcher's
permissions when it shares that edition's `sharedUserId` and signature, so each edition needs its
own build; all are signed with the shared `testkey_untrusted.jks`, which is why an F-Droid
plugin never pairs. The Nix edition's are TLNix API, Styling and Boot.
_Avoid_: plugins, add-ons (the README's word for the same apps)

**Edition**:
One shipped applicationId, each on its own release branch: `com.termux` (the Termux edition, on
`main`), `com.termux.launcher.nix` (the Nix edition, on `nix-edition`) and `io.vaj.tl` (the VAJ
edition, on `io-vaj-package`). Content reaches an edition only by merging `dev`. An
edition owns its identity (applicationId, package name, manifest placeholders, ABI and bootstrap
rules) and nothing else. Every edition has its own package and so its own prefix,
`/data/data/<pkg>/files/usr`; a literal `com.termux` in code is a bug on the other two.
_Avoid_: flavour, variant, build type

**Hotfix**:
A release that ships fixes only and bumps the patch number: 1.0.1 after 1.0.0. A feature is never a
hotfix; it waits for the next minor or patch release under its own number.
_Avoid_: patch build, point release

**Integ branch**:
A throwaway branch named `integ/<topic-or-device-date>` that combines `dev` with work that is not
on it yet, so that one build can carry it to the developer's phone. It is what is installed on pong
when the note says "integ 8f3d7ed0 = dev plus the dictation marks". It is never released, and
nothing is merged from it.
_Avoid_: staging (the build type), release candidate

**Janky**:
In the developer's words, something that looks wrong: misplaced, stale, abrupt or ugly. Read it as
a visual complaint first. For frames that miss their deadline, write "long frame" or "dropped
frame" and give the number.
_Avoid_: janky (for a frame-time measurement; say "long frame" there)

**Lane**:
The privileged lane: it runs allowlisted tlstore tools as the shell uid (2000) through Shizuku.
`PrivilegedLaneService` runs as shell, `PrivilegedLaneServer` listens on an abstract socket and
accepts only the app's own uid, and the client is `tl-priv` in the tlstore repository. The wire
protocol between them is `tlpriv1` (`LaneRequest`), a contract changed on both sides in step. The
allowlist guards against accidents, not against code already running as that uid. See
`docs/agents/privileged-lane.md`.
_Avoid_: root mode, shell mode

**Nightly**:
A build of `dev` between releases, with `versionName` `X.Y.Z+dev.<sha>`: the release it follows,
then the commit it was built from. Build metadata after `+` does not change version precedence, so
a nightly sorts equal to the release before it.
_Avoid_: dev build, snapshot

**Pong**:
The developer's own test phone, a Nothing Phone (2) A065 running Android 16, and the device of
record for measurements and device checks. Its panel is 120 Hz; the launcher runs at 90 Hz while
active and 10 Hz at rest. It is also the developer's daily driver, often in use
while an agent works: ask before installing, force-stopping or sending input to it. Builds for it
usually come from an integ branch.
_Avoid_: the device (when a note means a phone the agent owns), the emulator

**Pre-release**:
The rolling channel that gets new work first. The order is `pre`, then `dev`, then the release
branches. A **drop** is one pre-release, versioned `X.Y.Z-pre.N` and shipped in all three editions.
`X.Y.Z` is the next minor version above the current stable. The rules are in
`docs/agents/releasing.md`.
_Avoid_: beta, nightly (a nightly is any build of `dev`), release candidate

**Release**:
A published version, written as plain `X.Y.Z` and shared by every edition: the three editions ship
the same number in the same pass. Each release branch owns its `versionName`; `dev`'s is not
authoritative. Release notes are the only changelog (`project-docs/release-notes.md`).
_Avoid_: build (for a published version), edition version

**Seams**:
The deep modules and their host interfaces that were extracted out of `TermuxActivity`:
`TerminalHost`, `SurfaceEditorController.Host`, `ChromeRenderer` and friends. Work on a controller
through its seam, not through the activity.
_Avoid_: managers, helpers

**Staging build**:
`assembleStaging`: the release build's R8 shrinking and keep rules, but debuggable (so `run-as`
works) and signed with the published test key. Nightlies and phones get this build. A debug build
skips R8, so it cannot show a hole in the keep rules.
_Avoid_: release build (that is the published, non-debuggable type), debug build

**Tag**:
The git tag of a release, one per edition: `vX.Y.Z` for the Termux edition, `nix-vX.Y.Z` for the
Nix edition and `vaj-vX.Y.Z` for the VAJ edition. The `versionName` of the release commit is the
plain `X.Y.Z`. The companion apps use their own tags on their own repositories.
_Avoid_: edition suffix, version name (the tag is what the version name is prefixed to)

**VAJ edition**:
`io.vaj.tl`, on the `io-vaj-package` branch: the demo edition and the least recommended one to
install. Its packages come from the developer's own apt repository, updated sometimes, with no
promises. It gets every release like the others, but nothing should describe it as maintained,
revived or production-ready.
_Avoid_: the maintained edition, VAJ (alone, for the migration path to Nix)

**You and the developer**:
**You** is the agent reading AGENTS.md and changing the launcher. **The developer** or **the user**
is the maintainer you are talking to, who also uses the launcher as their daily driver and is often
testing your change on their own phone while you work. **The device** is that phone, pong.
_Avoid_: the owner, the client
