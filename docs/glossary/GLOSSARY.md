# Glossary

The language the code, the docs and the developer use for the launcher: the tiling desktop (the
stack of Home and **Workspaces**, the **Dock**, panes and edit mode), wallpaper, glass and look,
widgets, Linux apps, local AI, voice input, settings, tlstore, and the project's own words
(editions, releases, pong). Specs: `project-docs/active/tiling-desktop-2026-11-27.md` and the
`terl-*` files beside it.
The multiplexer has three words, and the code says them too (2026-12-12): a **Workspace** holds
**windows** across, a window holds **panes**.

**Trmx** is the desktop's name since 2026-12-12; it was called **Terl** before, and the ADRs, specs
and research written earlier still say Terl. Stored names keep the old spelling so no install loses
anything: preference keys and registry ids (`terl_*`, `terl.*`), the typed chord prefix `terl+` and
files such as `terl-windows`. The app is shown as **Trmx Launcher**.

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
The launcher's one search: apps, Linux apps, Home actions, contacts, sessions and open windows in one ranked list, where a leading `>` keeps only the actions. There is one palette: it opens inside the **Dock**, whose glass grows upward to hold it. Its results are one column of rows with the search line on the card's bottom edge, beside the keyboard, the best match on it and the rest stacked upward (decided 2026-12-08; the search line moved from the top edge 2026-12-09); with nothing typed the rows are the most-used ones, All apps among them, under the **Glance line**: **Glance**'s reading on one line (date and weather at the start, the one item at the end), which a hold offers to hide (`GlanceReading`, the one reading the widget and the line share). Its rows follow the place in front: terminal actions only with a terminal window in front, Home's rows (Add widget) only on Home. `bar.search` and `app.command_palette` are two ids for it; the Dock has one button for it, Command palette on the magnifier (the bar's Search tool, `search`, which a placed `app.command_palette` becomes; 2026-12-14). In code `TerminalCommandPaletteController` (one presentation; the older terminal and Home presentations and their keycap strip were removed 2026-12-02).
_Avoid_: command dock, search sheet, launcher search, keycap strip

**Commit** (a key):
The moment a key press is sent: on release, never on finger-down, so a swipe legend, a long press or
tap correction can still decide which key it was.
_Avoid_: send, key-down

**Depth effects**:
What the user sees, and what the switch is called, in the Wallpaper card of **edit mode** (ADR 0052):
the wallpaper made into a **Layered photo**. The switch works on any managed photo, because the
launcher keeps the original of the current one. Once made, the card holds every control on itself:
Fine tune (Less, a slider and More, the finger that chooses by tapping, Undo last tap and the reset
arrow), Clock (its door opens the clock's look), Tilt with its strength, and Set lock screen.
Taps on the live picture choose the **subject mask** only while Fine tune's finger is lit. The
clock is moved by dragging it anywhere, and sized by its corner bracket or a pinch. Changes preview
on the live screen and are set on Done, one Undo step each.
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

**Foreign wallpaper**:
The wallpaper on Home when it was set outside the launcher (another app, the system picker) after the
launcher's last set. It has no kept original, so Depth effects is never made from an earlier photo of
the launcher's (`HomeWallpaper`, which answers what is on Home as one value).
_Avoid_: external wallpaper

**Framed picture**:
A picture file together with its **home view** record, kept beside it as `<name>.canvas`. It is
copied, moved and deleted as one (`FramedPicture`), so a picture never travels without its framing
and never keeps the framing of an older picture. A picture with no record has its framing treated
as none.
_Avoid_: cropped picture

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
**display**, opening the **Display place** if none is up; under **Wayland Display** it opens a **Linux
window**. Opened from Home, either joins the Workspace visited last as a new **window** (a new
Workspace only when no window is open anywhere). One marked `Terminal=true` opens a new terminal
**window** under either. A **desktop**,
the **Terminal** entry and the Display entry are listed with them.
_Avoid_: X11 app (some run in a terminal), desktop entry (the file, not the app)

**Managed wallpaper**:
A wallpaper set through the launcher's own picker, of which the launcher keeps its own copy.
Only a managed wallpaper can move with parallax; a wallpaper set anywhere else stays still.
_Avoid_: custom wallpaper, in-app wallpaper

**Notice**:
The one transient message in the app: a small glass pill that drops from the top, held longer the
more it says and longest when it offers Undo. Replaces stock toasts.
_Avoid_: toast, pill (that is the dictation card), banner, chip

**Parallax**:
The wallpaper panning by a fraction of the distance while the pages slide sideways, with the
glass on every surface staying aligned to the wallpaper behind it. Edit mode's Wallpaper card
labels its switch "Parallax".
_Avoid_: wallpaper scroll, wall motion, Drift

**Reach**:
The picture a **managed wallpaper** keeps beyond its **home view**, on any of the four sides: the
room **parallax** travels into, and for a **Layered photo** the little extra its layers need. A side
with no reach does not move that way (ADR 0047). Reach below exists only for a plain photo while the
Workspaces are below Home; `HomeViewPolicy` is the one place that says so.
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
One piece of glass whose look can be set: the **Dock**, the keyboard, **windows** (every kind wears
one card), the sheets (search, the drawer, Overview, menus, notices) and the Home widgets. In code it
is a `SurfaceSlot`. The Dock, the keyboard and windows may each hold an **own value** for Opacity and
Blur and otherwise follow **Global**; the sheets and the Home widgets hold nothing of their own and
always wear the Look (ADR 0031). AGENTS.md's "Hit every surface" uses the word more broadly, for
every path a change has to cover.
_Avoid_: panel, layer, widget (for the Home widgets' glass say "the Widgets surface")
_ADR 0031: no look value is held per kind of page. Every element can still store its own Tint, Grain, Depth, Corners and Rim (`LookGrid`'s per-element cells), though the Dock and Keyboard cards offer only Opacity and Frost._

**Terminal engine**:
What reads a pane's output and keeps its screen and history: **Standard** (the Java core Termux
has always had) or **Fast** (libghostty-vt, Ghostty's terminal library, about 20 times quicker at
reading heavy output). Chosen on Settings › Terminal › Clipboard & compatibility for panes opened after the
change; offered only in builds that carry the library. A native crash with a Fast pane open turns
Fast off for new panes until the app is updated. In code a `TerminalContent` behind
`TerminalSession.chooseEngine` (ADR 0026); `debug.tl.terminal_core` overrides it for testing.
_Avoid_: core (in prose), backend, Ghostty mode, renderer (drawing is the same for both)

**Terminal entry**:
The launcher's own app entry, listed in the drawer: a tap goes to the terminal at the pane you
left, opening one if there is none; a long press opens a new **Float** on the page you are on.
_Avoid_: terminal icon (in prose), Create Pane, Open Workspace

**Use as**:
Home screen (the default), Terminal Home screen or Terminal only, asked on the welcome sheet's first page and kept in
Settings › General › Launcher beside **Start in** (`use_as`, policy in `UseAs`). Terminal Home screen
is Home screen opening on Workspace 1 (choosing it sets Start in to Workspace; Home screen sets it
back) with its own Workspace Dock: pinned apps, the A-Z strip, then Command palette, Keyboard and Mouse mode
in one centred group. Terminal only takes
Home off the stack, hides Home's settings and cards, drops Home from Start in and removes the Home
card and both Match rows; the home press lands on the terminal. Whether the app is the phone's
home app is a separate choice.
_Avoid_: usage mode, launcher mode, terminal alone

**Wallpaper clock**:
The clock drawn inside a **Layered photo**, between its background and its subject. It is part of
the wallpaper on every page, centred when the **Home page** is in front, and moves with the
wallpaper. It is not a widget. Outside edit mode it takes no touches; in **edit mode** it is a
**thing**: a tap selects it, a drag sets its height, and its **card** holds Face, Size, Colour and
Date under the time (ADR 0052).
_Avoid_: depth clock, lock clock, clock widget (that is the built-in widget on a Home page)

**Wallpaper tilt**:
A **Layered photo**'s layers moving as the phone is tilted, on Home pages only: the background,
the clock and the subject as one rig, the same way, the nearest most, following the phone on a
damped spring (`LayeredTiltMotion`). Off unless the user switches it on; its strength scales the
whole rig. The Depth card calls it **Tilt** (the developer's name, 2026-12-14; briefly Parallax, renamed so it
does not share a name with the Wallpaper card's Parallax, the page slide).
_Avoid_: gyro parallax, 3D parallax, Parallax (the Wallpaper card's slide), Move with the phone (the old label)

**Window layer**:
One of the six named layers of the launcher's window, back to front: ground (wallpaper, live scene, the X11 surface), pages, chrome, sheets, editor and notices. The layer's number is the only Z between layers; inside a layer the order is child order, and elevation only draws shadows. Not an **open layer**, which lives in the sheets window layer.
_Avoid_: layer (on its own), z-level, overlay
_Built so far: every top-level view stands in a layer's host (ground, chrome, sheets inside the launcher's shell; editor and notices beside it), runtime views join their host through `WindowLayers`, and `bringToFront` is gone. The shell's body holds the pages and, until the stacks move, the chrome laid out against them; elevation orders nothing but the A-Z row and the edge stacks, which the row rebuild (#260) replaces; every other elevation draws a shadow (ADR 0028)._

**X11 Display**, **Wayland Display**:
The two ways Linux apps reach the screen, chosen under Settings › Linux apps › Linux apps open
in, where Wayland Display is offered as **Windows** and X11 Display as **Single screen**. **X11
Display** is the embedded X server and its one pane in the **Display place**; **Wayland Display** is the
launcher's own compositor (`wayland-host/`, its own process), which shows each app window as a
**Linux window**. X11 Display is the default and stays until the developer says otherwise; Wayland
Display is in every build, CI's included, unless it is made with `-Pwayland=false`.
_Avoid_: backend (in copy), Termux:X11, compositor (in copy)

### Look and motion

**Adaptive legibility**:
The switch beside Contrast on the Global and Terminal cards (one stored value, off by default).
Off, the wallpaper's lightness range and ink are measured once from the whole still picture and
every glass item (panes, Floats, widgets, the Dock, keyboard) takes its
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
_Avoid_: Prism for this control (the retired third step; since 2026-12-09 Prism is one of Trmx's **Looks**), edge light (the gathered light itself, which is fixed)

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
The window's first frame after a relaunch is a gate on the frame pipeline: the relaunch reveal holds it for the surface it carried, with frame-count and time backstops. The first-draw gate waits through the **First-layout helper**. _ADR 0028: the keyboard reveal gate and close correction are gone (37811b0142); the keyboard shows on the frame it is asked for, and the relaunch hold is the only draw the pipeline cancels._

**Glass service**:
The one registry every glass surface joins. An entry names its element (the look cells it reads), the view it draws in, the kind it wants and a budget priority (dock, then floats, then widgets); the service owns the granted kind, the layers, refresh, commit order and release. There are four kinds: **Wallpaper** (the stored pre-blurred frame), **Snapshot**, **Live**, and **Compositor** (the keyboard's frost over the X11 screen on the display window, falling back to Wallpaper). A surface keeps one picture for its life, and its kind changes only on a policy event (the Live blur switch, battery saver, a memory trim, a slot freeing).
_Avoid_: backdrop service (the 0021 name), blur manager
_ADR 0029 (accepted, partly built): the registry, its four kinds, the Live core and the commit as the frame table's last step are built (`com.termux.app.glass`), and the commit walks the entries back to front by window layer. The dock, floats, widgets, pane slabs and the tab, the panels (drawer, palette, sheet, menus) and the keyboard's Compositor frost have joined: panels pay from the same eight Live slots, a slab is aimed in the commit and nobody pushes it, and the Compositor falls back to Wallpaper on a policy event or a failure. The bars have joined too (`BarGlassView`); the foot has not._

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

**Own value**:
A look value a surface holds for itself in place of **Global**'s: the Opacity or the Blur of the
Dock, the keyboard or a window. A surface without one **follows** Global. Nothing set on Global
clears it. Only the Dock, the keyboard and windows may hold one; the sheets and the Home widgets
always wear the Look. It is cleared by Follow Global on its **own-value dot**, by picking any Look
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
The rounded sheet of glass a pane or a Home page is drawn on: its outline
(`PaneGlass.slabOutline`) sets the radius the glass and its rim are cut to. Anything that copies a
pane while it moves, such as the departure card, copies the slab and nothing around it.
_Avoid_: tile, card, panel (the Panel is the dictation text)

**Stand-in**:
A still copy of a Linux app's or the X11 display's picture that stands in for its `SurfaceView`
while the stack moves (`wall/SurfaceStandIn`). A surface is composited outside the view hierarchy, so it cannot
tilt or take a layer; the stand-in is a plain view that can. The picture freezes for the few hundred
milliseconds of the motion.
_Avoid_: screenshot, freeze frame

**Display scaling**:
The Display's own scale (edit mode's Workspace card › Display tab, the scale rail on its window,
Settings › Linux apps › Display › Resolution): 100% is the screen's own pixels, more makes
everything in it larger. The launcher's own text follows Android's Font size; it has no text size
of its own (removed 2026-12-12).
_Avoid_: zoom (the terminal's pinch)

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
Minimal, the same designs on the Dock's Clock item and on the Clock widget. A new Clock widget starts on the
Dock's current face, and from then on each is chosen on its own.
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

**Guide index**:
The user guide (`docs/en`) packed into the APK at build time for the Assistant's help answers: one
entry a heading, with the page, the heading's anchor, its text and its **asked as** lines, the ways a
person would ask for that section, written as `<!-- asked: one | two -->` under the heading. Built
every build, never committed (`bundleGuideIndex`, read by `GuideIndex`). A cloud model reads it
through the **guide tools** (search, read a section, list pages or sections), answered on the phone
by word matching, then answers in one more request that carries what it read; an on-device model gets
the best sections with the question (`AssistantHelpTurn`).
_Avoid_: docs bundle, embeddings, knowledge base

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
"insert" under the Docked style is a different thing; say "the pane insert" there.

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
The one list of the launcher's settings. Settings rows, **edit mode**, `launcherctl config`,
backup restore, resets and the Assistant all read and save a setting through it. A save returns a
Change (old and new value) or a Refusal (the reason and the allowed values). Storage does not move:
it reads and writes the stores and keys the settings already use. Its index (lookup by id, titles,
complaint phrases) builds only when something asks for it, never at start-up.
_Avoid_: settings service, config (the file and the command are faces of it, not the source)
_Settings holds behaviour only, grouped by place (Home, Gestures, Workspace, AI, Keyboard & input, System). Anything that can be seen is changed where it is, in **edit mode**. While Home is off (**Use as**: Terminal only), Home's settings and cards are hidden and one line in their place says Home is off, with Change; search still finds them with that note. Settings opens on its search field, then the groups, each one page, no page deeper than two levels; a Changed filter lists every setting moved from its default, each with its reset. Settings search reaches every row and every edit-mode control, and **terl.conf** lists the same settings._

### The desktop

**AI page**:
The Assistant as a page to the left of Home 1, turned on by the Home setting "AI page"
(`home.ai_page`, off by default), or from **Overview**: its **place glyph** places it, and Hide in its
card's hold menu turns it off. Every way into the Assistant goes there, offering to turn it on
first while it is off (ADR 0043). In code it is the Assistant page, laid out by `TrmxWall`.
_Avoid_: Assistant window (retired), feed

**Auto**:
The one layout of every **Workspace** (ADR 0045): panes are columns in a row that scrolls sideways, a
column full, half, a third or two thirds wide, two panes stackable in a column, plus **tab groups**
that stand in the row like a column. A pane dropped on another's centre joins it as a tab group; on
its edge it goes beside it. It replaced Scrolling and Dwindle; there is no layout picker. Spec: `project-docs/active/terl-switcher-auto-trackpad-2026-11-29.md`.
_Avoid_: Scrolling, Dwindle, tiling mode, layout (as a choice)

**Auto tile** (ADR 0050):
A **Workspace**'s switch, on by default and kept with it: on, a new pane splits the focused one
(see **Window**); off, every new pane opens as a full-screen window to the right and the user arranges
by hand. leader+T flips it for the Workspace in front. Code: `WindowPlacement`, `TilingDesktop.setAutoTile`.
_Avoid_: auto layout, dwindle (the retired layout), tiling mode

**A–Z index**:
An item of the **Dock** like any other, placed in any row among its neighbours and given a width in
cells (three at the least), added from the Layout tab's table, moved, carried and resized like a
button. The Dock draws the letters in the item's own cells and owns its touch; a row holding only
the item is a thin band that does not count toward the Dock's row limit. With too few cells for all
the letters the item **folds** them: every few letters stand with a dot between, and the letters
near the thumb fan out to a readable size as it slides. A finger on a letter fans its apps beside
the thumb on the floating strip, and letting go on one opens it; on the landscape rail the item
turns with its column and the fan opens away from the rail. A row holding only the item may stand on
Home's left or right edge instead (its Show says which), grouped toward the bottom of the screen
for the thumb. It never stands on the top row. Pressing the **control bar**'s search and sliding up
raises the same A–Z over the Dock on the thumb's side. TalkBack meets the item as one adjustable
control ("Alphabet"): scroll steps through the letters, activating opens the letter's first app. The
Dock layout says where it stands; the old `home.az_edge` setting is read once into the layout and
not read again (ADR 0051, 2026-12-10 and 2026-12-11). Code: `AzEngine`, `AzFold`.
_Avoid_: A-Z strip, alphabet bar (the old whole-row form), side Alphabets row

**Border hold**:
A finger held still on any of a **pane**'s four edges, the gap between two tiles included, moves the
user one step that way (the neighbouring pane, or the **Workspace** above or below); holding on
steps again. A drag that starts on a gap at once still resizes. Always on, with no delay, width or
haptic settings.

**Display**:
The X11 Display is a **pane**, held full size in the **Display place** (ADR 0055); there is no
Display page kind. The Assistant is no pane either: it is the **AI page** (ADR 0043).

**Display place**:
A place of its own in the stack for Linux apps' screen (ADR 0055): added from the pages
view's + (Workspace or Display), it stands among the Workspaces wherever it is dragged, is passed as
one more stop by the moves through the stack (up and down Below Home, sideways Beside it), and has a
row in Overview and a card in the pages view, both removed from their menu. It is named Display and
never numbered: the Workspaces keep the numbers they are shown with around it, so Workspace 1 (home's
Workspace) is the first Workspace, never the Display place. One at most, none until the user adds
it. It holds one pane at most, full size and with no title bar: the X11 display, or under
Wayland the first Linux app opened while it is empty. Empty, it shows "Open a Linux app" and the
installed Linux apps. Removed, its pane goes to the Workspace in front. In code a `TilingWorkspace`
whose `isDisplayPlace()`, kept while empty; `TilingStack.shownNumber` names the others.
Spec: `project-docs/active/display-place-2026-12-10.md`.
_Avoid_: Display page, Display Workspace, Workspace 0

**Drawer**:
The app drawer, beside the **control bar**'s search. It opens by swiping up on Home's empty space or
from an optional Drawer item in the bar's Home row.

**Drawer capsule**:
Trmx's drawer sheet's one capsule at the sheet's bottom: the search field on the left, the
**section switch** on the right, or a round clear button while a query shows. It rides above the
keyboard when one is up. In code `AppDrawerCapsuleLayout` (where it stands), drawn by the search
pill with the switch and `AppDrawerCapsuleClearView` laid in it.
_Avoid_: search bar (the stacked drawer's), toggle

**Float**:
A **pane** floating above the tiles of one **Workspace** or one **Home page**; Pin keeps it showing
on every Workspace.
_Avoid_: Home float, floating pane

**Full screen**:
A pane's state that hides the bar for that pane, leaving a handle.

**Home**:
The top of the **Workspace** stack, above Workspace 1. The home press goes up to it, and sideways on
Home flips **Home pages**.

**Home page**:
One page of **Home**: app icons, folders and widgets on one grid, rearranged in **edit mode**. The
**control bar** shows a numbered segment per Home page beside the Home pill, the page in front
filled; a tap on a number goes to that page, and sliding along them flips pages.

**Landing frame** (decided 2026-12-07):
The one filled frame shown while a **pane** is carried: where the pane will be if the finger
lets go now, with the new edges of the panes that give way. On another pane's centre or a tab
row it is a tab shape; where nothing can land it sits on the pane's own slot. It glides between
landing places. Spec: `project-docs/active/landing-frame-2026-12-07.md`.
_Avoid_: drop zone, lit zone, ghost, drop preview

**Navigation mode**:
A mode, entered from the **control bar**, in which panes take no input: one finger slides over the
whole stack of Home and Workspaces as one picture, and a long press on a pane picks it up to drop
it in a new place.
Letting go of a slide settles on the nearest pane; a tap on a pane focuses it and leaves the
mode, as do the mode's button and Back. A picked-up pane dropped on another pane's side takes
that side, in its centre joins it as a tab, in a gap becomes its own column, and can be carried to
another Workspace.
_Avoid_: pan mode, map mode, overview

**Overview**:
The stack seen whole: one row each for Home and every **Workspace**, a small card per pane. A card
dragged to another row moves the pane there; dropped onto another card, the two become tabs.
Opened by holding the **control bar**. Its header holds a **place glyph** for the **AI page** and the
**Display place** while each is out of the layout. A hold opens the launcher's rounded menu card,
the one an app's hold opens.

**Place glyph** (decided 2026-12-13):
The round sign of a place not placed yet, in **Overview**'s header beside Edit: the **AI page** while it
is off and Home is shown, the **Display place** while there is none. Dragged onto the rows it places
the place there (the AI page on Home's row only, where it stands left of Home 1; the Display place
before or after the row under the finger); a tap places it where it goes by default (the Display
place after the last Workspace). Hiding the AI page (its card's hold, Hide) or removing the Display
place brings the glyph back. Code: `PlaceGlyphs`.
_Avoid_: tray, chip, palette (the command palette)

**Page transition**:
There is no choice: the stack has one motion made for it, and Android's Remove animations turns it
into a quick fade.

**Pane** (ADR 0054):
One shell or one Linux app, the same kind of tile either way (the code's `TilingPane`, its kind a
`PaneKind`). Panes belong to a **Workspace**, not to a session; when a split would leave a pane too
small to use, the new pane starts a **window** of its own. A pane wears a thin **titlebar** along its
top edge with its name or tabs, and the **pane pill**'s buttons at its right. Action ids say `pane.*`.
_Avoid_: session (no user word), window (that is the group of panes)

**Pane picture**:
A scaled-down still of a **pane**, taken when the user leaves it (and for the panes on screen when
the **Switcher** or **Overview** opens), kept in one store with a byte budget (`PanePictureStore`) and
shown on the pane's card inside a border that glows for focus or under the finger. A pane with no
picture yet shows its schematic card. Not live. Spec: `project-docs/active/terl-switcher-auto-trackpad-2026-11-29.md`.
_Avoid_: thumbnail, screenshot, live preview, window picture

**Row swipe** (decided 2026-12-02, ADR 0050 §5):
A clearly sideways swipe on a terminal **pane**'s text in a **Workspace**: the row moves one **window**
that way and the pane focused last in the window that lands takes focus (finger left, the window to the
right). Clearly sideways means 1.5 times as far across as up or down at the touch slop; it steps on a lift past 64 dp or a flick of 400 dp/s the way it travelled. Nothing past
the first or last window. The terminal keeps taps, the long press, vertical scrolls, pinches, and every
drag while it is selecting text, a program tracks the mouse or asked for touch reports, or mouse mode
is on. Terminals only: a Linux app's pane, the Display and a **Float** keep their own swipes and use
the **border hold**. A screen reader gets Next window and Previous window on the terminal instead.
Code: `RowSwipePolicy`, `Windows.windowStep`.
_Avoid_: body swipe, page swipe

**Saved Workspace**:
A **Workspace** kept with its panes, layout and working directories; Linux apps open again when it
loads. Saved Workspaces are managed only in **Overview**: a Workspace's menu has Save, the Saved row
lists them, a tap loads one, and a hold offers Rename, Delete and Open at start.
_Avoid_: saved session

**Section switch**:
The capsule with the two section names in the **drawer capsule**; a smaller capsule rides under the
selected one, following the swipe. In code `AppDrawerSectionSwitchView`.
_Avoid_: pill (the dictation pill), tabs, toggle

**Switcher** (decided 2026-11-29, reworked the same day as a thumb switcher):
Worked from the **control bar**'s four-arrow (navigation-mode) button. A tap still toggles navigation
mode; a quick flick moves the focus one pane its way (on Home, sideways turns its pages, the
**AI page** left of Home 1) with a tick and a hint that fades; a hold opens **Overview**, as a hold
anywhere on the bar does. A tap on the place badge opens **Overview** too, to stay. Spec:
`project-docs/active/terl-switcher-auto-trackpad-2026-11-29.md`; code: `controlbar/Switcher`.
_Workspace navigation (2026-12-09): the joystick and the navigator's map (#495) are gone; a pane
moves to another Workspace by a drag in Overview. Planned, not built: Overview opens in the command
palette's frame (`project-docs/active/workspace-navigation-2026-12-09.md`)._
_Avoid_: Workspace list (the retired sheet), page switcher (the extra-keys key), recents, Overview (the held-bar screen)

**Tab group**:
Several **panes** sharing one tile in **Auto**'s row, one shown at a time, its tabs on the left of the
**titlebar** (icon and short name per tab, the shown one lit). Made by dropping a pane on another's centre;
a tab is reordered by dragging it along the row and leaves by being dragged out or by leader+G. Tabs
switch by a tap or a swipe along the row, and by leader+Up/Down; a tap on the shown tab offers its Close. Spec: `project-docs/active/terl-switcher-auto-trackpad-2026-11-29.md`.
_Avoid_: tabbed tile (Dwindle's word), stack (panes top over bottom in a column), tabs (for the group)

**Window** (ADR 0054; the code's word since 2026-12-12, which said bay before):
One phone-sized group of **panes** inside a **Workspace**. A Workspace is a row of windows and the
phone rests on exactly one. A new pane from the keys splits the focused one along its longer side
until the window holds three (four in a window wider than tall); the next opens a full-screen window to
the right, as leader+Shift+Return always does (ADR 0050). With the Workspace's **Auto tile** off every
new pane is a window of its own. Panes pushed aside by a resize stay inside their own window. The Dock
has a **window pip** per window and Overview a card per window; a hold on the pip opens the window's
card, Rename and Close (spec `project-docs/active/windows-and-workspaces-2026-12-12.md`). Action ids
say `window.*`. Code: `Windows` (`Windows.Window`, `Windows.Shape`), `WindowPlacement`. Spec:
`project-docs/active/tiling-wall-2026-11-30.md`, `project-docs/active/terl-tiling-rework-2026-12-02.md`.
_Avoid_: bay (the code's word until 2026-12-12), screen (the phone's display), group (that is a
**Tab group**), frame, column

**Workspace**:
One numbered screen of **panes** (shells and Linux apps alike). Workspaces are stacked one above
another, with an empty one always waiting at the end: sideways moves among a Workspace's panes, up
and down moves between Workspaces. Every Workspace is laid out by **Auto** (ADR 0045); there is no
layout to switch to. A column's width is dragged freely; a double tap on the gap snaps it to the
nearest preset.

**Workspace place** (ADR 0052; `workspaces.place`):
Where the **Workspaces** sit against Home: Below Home (the default) or Beside Home. Below, up and
down moves between places and sideways moves among a Workspace's windows and panes. Beside, the stack turns on
its side: the next Workspace is to the right, past Home's last page, and the wallpaper drifts
sideways. A Workspace can also be moved in the **pages view**; the waiting one stays last.
_Avoid_: Workspace axis, orientation (the phone's)

**Workspace Trackpad mode**:
A mode of the whole **Workspace**, turned on from the **control bar** or `mouse.toggle` and left the same
way or by Esc (ADR 0046): one cursor drawn over every pane, moved by a finger anywhere in the
Workspace; the pane under it gets clicks, drags and scrolls (Linux apps as pointer events,
terminals as mouse events), and holding it on a pane's titlebar picks the pane up. The bar, the
keyboard, the border holds and the gaps stay direct touch; Home stays touch. Off when the launcher
starts. Per app, Linux apps choose only Touch or Direct. Spec: `project-docs/active/terl-switcher-auto-trackpad-2026-11-29.md`.
_Avoid_: mouse mode (the retired per-pane toggle), touchpad, Trackpad (as a per-app value)

### The Dock

**App deck**:
The inset glass plane in the **control bar** on Home that holds the pinned apps, with their reflections on it.
_Avoid_: dock, apps row, tray

**App page**:
One screenful of the **app deck**'s pinned apps; a sideways swipe on the deck flips app pages, shown by a rail under it, apart from the **Home page** in front.
_Avoid_: dock page, Home page (a different thing)

**Control bar** (the code's name for the **Dock**):
The launcher's one bar at the bottom of every place, Home included, riding on the keyboard when it
is up. It holds where you are (the Workspace number and a **mark** per window; slide along them to
change window, tap the place for the **Switcher**, hold for **Overview**), the tools for what is in
front (on Home, the pinned apps), **navigation mode** and search. The pinned apps, the status
readings and the extra keys are all items in it; Android's own status bar stays at the top
and keeps the clock and notifications.
Two rows: where you are (the marks) on top, the tools (Home's pinned apps) below; one row while
typing, and always under the Terminal launcher mode. In landscape it is a rail down one side.
The word on screen and in the docs is **Dock** (ADR 0038's name was provisional until #482, decided
2026-12-01): edit mode's chip, card and outline label say Dock, and so does what a screen reader
calls the bar. The code keeps the older identifier (`controlbar/`, `ControlBarView`,
`TrmxSurface.CONTROL_BAR`, `terl_settings_heading_…`); a rename is a later cleanup.
_Avoid_: status bar, taskbar, waybar (but not Dock: that is the user-facing name)
_The Dock card's Form decides the bar's flushness. Docked runs it flush to the screen's sides and bottom, square at rest; Floating keeps Margin's air. Margin still sets the gap round the panes._
_Dock layouts (ADR 0051): the bar shows one of three **Dock layouts** the user arranges, and the extra keys are **Dock buttons** in them._
_App icons carry a notification dot (no count) here, on Home and in the drawer; holding a pinned icon shows its notifications above it, with quick reply where the app offers one. On phones with three-button navigation the bar sits above Android's buttons._

**Divider** (ADR 0051 as amended 2026-12-09):
A short rule on the line between two cells of a **Dock layout**'s row, placed with the Layout
tab's Divider tool and taken away by a tap with the tool on. It takes no cell. Code: `DockDivider`.
_Avoid_: separator, pane divider (the border between two panes is another thing)

**Dock**:
The user's name (since #482, 2026-12-01) for what the code calls the **control bar**: the
launcher's one bar at the bottom of every place, Home included, riding on the keyboard when it is
up.
_Avoid_: taskbar, nav bar, hotseat

**Dock button** (decided 2026-12-03, ADR 0051):
One cell or more of a **Dock layout** that does one thing on a tap: sends a key or a combination,
arms a modifier, types text (a command is text plus Enter into the pane in front), runs a launcher
action, opens an app, or opens the text field (one line typed with the phone's own keyboard). A key
keeps Termux's gestures: a swipe up for its second key, hold to repeat or to lock. Buttons can
stand on a **group**'s plate. This is what an extra key is.
_Avoid_: extra key, Dock item, tool (the
action kind only), tile, macro (say a Text button)

**Dock editor** (retired 2026-12-05, ADR 0052):
No longer a screen of its own: the three **Dock layouts** are arranged in **edit mode** on the live
Dock, the way widgets are. The layout edited is the one of the page in front, or the one the head
of the Dock card's **Layout tab** picks (Home | Terminal | Display, 2026-12-14); the Display to
Terminal link stands beside it on Display. Settings > Dock layout opens the
Dock card on that tab, and that is still the way back for anything a user removed.
_Avoid_: Dock editor (as a place), extra-keys editor, key editor

**Dock layout** (decided 2026-12-03, ADR 0051):
One of the three arrangements of the **Dock**: Home, Terminal, and Linux apps (the X11 and Wayland
Displays and full desktops included; the editor's head and the docs call it **Display**, the code
`LINUX_APPS`). The Dock shows the layout of the pane in front; on a **Home page** it is
always Home's, a floating terminal included. Terminal and Linux apps ship linked as one arrangement
and can be split. A layout is rows on a grid of cells; each row says when it shows (always,
keyboard down, typing) and whether it stays on every page, and holds **Dock buttons** and blocks
(the pinned apps, the A–Z strip, the place chip, the readings). At most four rows
show with the keyboard down and three while typing. Every part can be moved, resized or removed, an
empty Dock included, and the Dock never rearranges itself. What ships equals the Dock before the
decision.
_Avoid_: Home layout, Dock design, profile,
mode, key set, target

**Folded tabs** (#487; moved into the bar 2026-12-02, spec decision 7):
With Settings › Workspace › Fold windows into tabs on, the tabs that stand in the
control bar's row while the keyboard is up, in place of the bar's parts: while folded the tabs are
the whole bar, and the **Workspaces capsule** and the tools return when the keyboard goes down. Each
tab is a capsule of the bar's glass: the focused **pane** takes the room and every other pane of
the Workspace is one tab, "number · name", numbered by its place, at least 48dp long. When they do
not fit, the tabs around the focused pane show and one "+n" cell opens the Switcher. A tap swaps
that pane in; closing the keyboard puts every pane back as it was. There is no row of its own above the bar. On is the default; off folds nothing and
shortens every pane to end above the keyboard instead. Code: `KeyboardFold` (`com.termux.app.tiling`), `FoldTabs`,
`FoldTabDrawer` (`com.termux.app.controlbar`).
_Avoid_: tab group (panes sharing one tile), tab strip, minimised

**Group** (ADR 0051 as amended 2026-12-09):
A rectangle of cells of a **Dock layout**, in one row or across rows that show together, drawn as
one plate. It holds nothing itself: what stands in its cells belongs to it, so an item moved off
the plate leaves the group and the plate moved carries all that stands on it. Made with the Layout
tab's Group tool by one drag across cells; taken apart with Ungroup. Groups do not overlap. A
layout saved with a pill reads as a one-row group. Code: `DockGroup`, `DockTrim`.
_Avoid_: pill (the old one-row drawing; also the dictation pill and the Home pill), cluster

**Kept down** (retired 2026-12-03):
The old lock that stopped terminal taps raising a keyboard put away by the **keyboard handle**. The
keyboard model replaced it (`project-docs/active/keyboard-model-2026-12-03.md`): whoever raised the
keyboard lowers it, and a keyboard you put away is away for now, so a terminal tap brings it back.
Code: `KeyboardOwner`.
_Avoid_: hold (that is the system-IME Hold), locked, dismissed

**Keyboard handle** (replaced the keyboard pill 2026-12-03):
On a **Workspace**, a short glass bar at the top centre of the launcher keyboard's own glass, in a
thin band above its keys. A press lights it in the accent; a tap hides the keyboard, a drag moves
the keyboard with the finger and settles it up or down. Only a touch that starts on the handle is
the handle's; the top row's keys keep theirs. Not on Home, nor on a floating keyboard. Code:
`KeyboardHandle`, `KeyboardGrip` (`com.termux.app.controlbar`).
_Avoid_: keyboard pill (the retired pill above the keyboard), grabber (the Terminal's), pill (alone)

**Peek card** (2026-12-03):
With the keyboard down on a **Workspace**, the keyboard's top border peeking from the screen's
bottom, above Android's home gesture: the keyboard's glass with the same **keyboard handle** in the
middle. A tap shows the keyboard, a pull up brings it out under the finger; as the keyboard rises the
card rides on its top, so the two are one surface. The control bar stands on it. Code:
`KeyboardPeekView`.
_Avoid_: keyboard pill, drawer, tab

**Quick reply** (2026-11-29):
A card opened by a swipe up that starts on a pinned app icon showing a notification dot on the
**control bar** (a swipe up from anywhere else on the bar does not open it): that app's newest
notification that takes a typed reply, with its app icon, sender, conversation title, last few
lines and the reply field, typed with the launcher's own keyboard. Sideways moves to the next or
previous conversation, Send replies and closes; Back, a tap outside or a swipe down closes with no
change. A sheet.
_Avoid_: reply popup, notification card (the held icon's slab)
_Dock layouts (ADR 0051): a swipe up anywhere on the bar no longer opens it; it opens from a swipe up on an app icon that shows a notification._

**Status item** (ADR 0051 and 0052 as amended 2026-12-09):
One part of status the Dock editor places like a button: the Place chip, the Window marks, CPU,
Memory, GPU, Battery, Weather, Notifications, Text size, Clock and Now playing. Each stands once, in
a cell of the **Dock** or of the **top row**, and is offered in the Layout tab's table while it is
not placed. A reading draws in its own cell and opens the **status popover**; Text size switches
the terminal's text size. Code: `DockBlock`, `StatusItems`, `StatusItemCells`.
_Avoid_: status block, status piece, reading slot (the older cluster)

**Status look** (retired 2026-12-12):
The old choice between **Classic** (a glyph and its number) and **Minimal** (a caption over a
meter). Only Classic's drawing is left: every status item draws its glyph with its number, and
there is no choice to make.
_Avoid_: status style, readings look, Calm, Expressive, Minimal (as a look of the status items)

**Status popover**:
What a tap on a **status item** opens: one popover on the **Physical surface** with a tab per
reading, opening on the one tapped. Each tab shows two large readings, a line of the last minute
(the weather's: the hours ahead) and a few facts; a reading the phone does not share is a dash that
says so aloud. It opens away from the bar, never over the keyboard, and closes on an outside tap or
Back. It reads the status items' own sources, which stop when neither is on screen. In code
`ReadingCardView` (which it replaced, #494), `StatusPopoverPage`, `StatusPopoverPlacement`.
_Avoid_: telemetry popover, reading card, stats card

**Swipe on the Dock to move** (2026-12-05, setting `gestures.dock_swipe`, on by default since 2026-12-09, under Settings › Gestures):
With it on, a swipe that starts on the **Dock** anywhere but its apps row steps one place or pane
that way, as a flick on the **Switcher**'s four-arrow button does. A key
with a secondary action keeps its swipe-up for it, and the Command palette button keeps its A-Z slide; every other swipe
from a key navigates. The apps row keeps quick reply and page flips, and so do the gaps between its icons and its empty cells; a Dock that turns pages keeps
its sideways swipe for turning them. Code: `controlbar/DockSwipePolicy` decides, `ControlBarView` applies.
_Swipe direction (2026-12-12, setting `gestures.dock_swipe_direction`, beside it in Settings › Gestures): **Natural** (named Follow the finger until 2026-12-14), the default, moves the screen with the finger as Home's pages turn: a swipe left brings the window on the right, a swipe up the Workspace below. **Directional** (once Point the way) steps the way the finger went, as before. The four-arrow button's flick always points the way. Code: `DockSwipePolicy.step`._
_Workspace navigation (decided 2026-12-09, `project-docs/active/workspace-navigation-2026-12-09.md`): a flick, here or on the four-arrow button, moves the focus one **pane** that way by the keys' own rule (`Switcher.Host.stepFocus`, the desktop's `moveFocus`): on to the next window, and past the Workspace's edge to the next place along the Workspaces' line. It never opens a Workspace._

**Top row** (2026-12-10: a Dock row standing on top):
The row of a **Dock layout** that stands at the top of the screen, under Android's status bar: Home's
over Home, Terminal's over a Workspace's windows. It is a Dock row like any other, one line on one
page: buttons, tools, **status items**, groups and dividers (the pinned apps are too tall for it). A layout has one; a row
dragged onto it by its handle swaps with it, and it comes down into the Dock the same way. An item
stands once across the top and the Dock. It is drawn by the Dock's own view standing in the top spot.
Code: `DockRow.Show.TOP`, `StatusItems.topAsDock`, `ControlBarView.topSpot`, `TopSpot`.
_Avoid_: status bar (Android's own bar), top bar, status row

### Panes and windows

**Pane card** (#496):
A pane's raised physical card (a tap on the **pane pill** opened it until 2026-12-02): the pane's
name, Rename and a round Close; four state tiles, Tiled, Maximised, Floating and Full screen, the
pane's own lit with the accent; Split beside, Split below, Minimise and Pin to all; and Send to, a
chip per **Workspace** (the pane's own dimmed), Home, and New. Close asks first when the pane's shell
is running a program. Sizes (a third, a half, two thirds) are the gaps' handles and the width keys;
tabbing and stacking are the pill's drag. Code: `PaneMenu`, `PaneMenuView`, `PaneCardLayout`.
_Avoid_: window card (a window's card is Rename and Close only), window menu, chevron menu, context menu

**Pane pill** (decided 2026-11-30; moved into the **titlebar** 2026-12-02):
The short capsule at the right end of a **pane**'s **titlebar**, in the focus colour on the
focused pane; a Home **Float**'s wears its **pane colour** instead. Dragging it picks the pane up at once (a **tab group** whole); a tap grows it into
four floating glass buttons: minimise, maximise, float and close (`PaneButtons`). It no longer opens
the **pane card**. Spec: `project-docs/active/terl-title-bar-2026-12-02.md`.
_Avoid_: header, tab strip, grip, pill (alone), window pill

**Pane colour** (decided 2026-12-12):
A **pane**'s own colour within its place, one of the terminal scheme's six ANSI hues, kept for the
pane's life: a Home **Float**'s **pane pill** wears it, and so does its **minimised pill**. Code: `PaneHues`.

**Minimised pill** (decided 2026-12-12):
A minimised **Float** of the Home page shown, waiting above the **Dock** as its **pane pill**, in its
**pane colour**, centred in a row of them; a tap, or a pull up, brings it back. Home only: a
Workspace's room is its panes', and the Dock's windows reach them. Code: `MinimisedPills`,
`MinimisedPillsView`.
_Avoid_: chip, taskbar, float chips row (v1's, retired in #91)

**Pane state mark** (#488):
What a **pane** whose program signalled a state wears wherever it is shown: a badge at its frame's
top right, after its name on a **folded tab**, and on its window's **window pip** (the most urgent of
its panes'). Needs attention is a bell on amber (a solid amber dot on the pip); finished is a tick on
green (a green ring on the pip). Needs attention is any cause the pane's rim glows for (the bell and
the messages that ring it, a blocked agent, a progress error, a Linux app's urgency, a command
stopped on a question); finished is a program reporting done or a command going quiet after a
stretch of work while unseen. Focusing the pane clears both. Code: `WindowStateMark`, `PaneAttention`
(`com.termux.app.terminal`), `PaneMarkLook`,
`PaneMarkPainter` (`com.termux.app.tiling`).
_Avoid_: badge (alone), dot, notification, status, window state mark

**Shell watch** (2026-12-10):
The one module that reads what every shell on the desktop tells: whether its command works, asks for
the user or finished, which agent runs in it, and what program has the terminal. The desktop hands it
its shells, held on screen or parked, and the one on screen; the terminal hands it each shell's
output, bell, agent report and program report. It sets and clears a shell's **pane state mark**,
runs its own timers, and the shell on screen never takes a mark. Code: `ShellWatch` (`com.termux.app.terminal.shellwatch`), with
the rules it uses beside it.
_Avoid_: shell activity, shell signals (`ShellSignals` is what programs send out: notifications,
progress, the clipboard), status tracker

**Titlebar**:
The 18 dp glass bar flush with every **pane**'s top edge (or bottom, a
choice on edit mode's Workspace card) on terminals, Linux apps, Floats, never
on a terminal widget: the name or a **tab group**'s tabs on the left, the **pane pill** on the
right. Spec: `project-docs/active/terl-title-bar-2026-12-02.md`.
_Avoid_: pill (the retired control; the dictation pill is another thing), header, handle bar

**Window pip** (#486; moved into the **Workspaces capsule** 2026-12-02; one per window 2026-12-12):
A Workspace's mark for one **window** in the Dock: a round pip on the front Workspace's lit plate in
the **Workspaces capsule**, after its number. It draws its window's own split small, the pane in
front filled and the others as faint outlines; a window of one pane wears its app glyph. The pip of
the window holding the focused pane is filled with the accent. Panes get no pip of their own. A tap
goes to the window, focusing the pane focused there last; a hold opens the window's card, Rename
and Close. Code: `WindowPips`, `TileMiniature`, `WindowPipDrawer` in `com.termux.app.controlbar`.
_Avoid_: miniature (the windows drawn in their real shape, which pips replaced), dot, chip, pill (alone)

### Edit mode

**Add sheet** (edit mode, ADR 0052):
The one sheet behind the bar's Add and every replace glyph, for widgets, Dock buttons and blocks,
apps and pages. It opens on what fits the selection; a replace keeps the place, size and row of what
it replaces. A tap places an item and a hold carries it to the place under the finger.
_Avoid_: widget picker (a view it uses), Add widget, picker

**Board** (edit mode, decided 2026-12-07):
The live **Dock** on the **Layout tab**, at its real size: one smooth surface with a dot in each free
cell and row numbers at its left edge (a tap selects the row). Items are tapped to select, held then
dragged to carry, sized by the corner handle; a tap on a free cell aims the **table** at it.
_Avoid_: grid, dashed rows

**Card** (edit mode, ADR 0052):
What rises low on the screen when a **thing** is selected, holding everything about it. In code a
`ThingCard`, built once per visit to a thing.
_Avoid_: sheet (a card is not a sheet), panel, popover

**Catalogue** (Dock, decided 2026-12-08):
The one list of the buttons the **table** offers (`DockCatalogue`): each states its id, its glyph,
its section and the value it carries, once. The table, its search, a placed button's face and its
form read it. A button the catalogue does not list is not offered; one already stored still runs.
_Avoid_: picker list, action list, quick add

**Edit journal** (ADR 0052):
The one list of steps behind edit mode's Undo and Revert, bounded at 50. Each step names the domain
it belongs to (looks, widgets, the Dock, pages, the wallpaper picture) and Undo hands it back to
that domain; Revert asks every domain that changed to take its changes back. Looks, widget and page
steps survive edit mode being rebuilt.
_Avoid_: history, undo stack (the domains keep their own)

**Edit mode** (ADR 0052):
The live desktop with every **thing** outlined, for changing how it looks and where it sits. One
edit mode covers what were four: surface cards, widget editing, the **Dock editor** and the
wallpaper picker. Its rule is **tap the thing**: a tap selects the smallest thing under the finger
and raises its **card** low on the screen, in thumb reach; a drag moves it; its handles size it; a
hold on a second thing adds it to the selection; a tap on empty space clears it. The stack still
moves while editing: a swipe on empty space turns a page.
One bar, always the same: Add, the selection, Undo, Revert, Done. The selection names the path
(`Dock > Esc`); a tap on a parent's name selects the parent, and a tap on the selection opens a list
of everything, on this screen and then everywhere (Global, Workspace, Home...), with search. Add
opens the **Add sheet**. Pinching in shows the **pages view**.
Every change applies at once and goes into one **edit journal**: Undo steps back one change and
Revert drops everything since edit mode opened. One slider drag is one step, and so are a Revert, a
Look pick, a page move and a newly picked wallpaper picture. A setting changed from outside
(terl.conf, launcherctl, the Assistant) after the session last changed it stays as the outside set
it: Undo and Revert leave it alone. A card whose thing is hidden brings it up while the card is open.
Doors, each opening on the thing it came from: holding empty Home (Edit, Add widget, Wallpaper | Float
terminal, Settings; Add widget opens the widget picker straight over Home and Float terminal opens a
**Float** on the Home page held), a widget long press, Settings > Dock layout, the Edit button in **Overview**, and
search. (The leader+comma door once named here has no binding in the code.)
Cards, by thing. The cards named Global, Wallpaper, Home, Workspace, Dock and Keyboard (#482,
2026-12-01) stay. The Workspace card holds Opacity, Blur, Gap, Rim colour (an override of the
accent) and Unfocused dim; Corners and the rest follow **Global**. The Global card holds the Look,
Corners, Tint colour, the icon pack and text size. The Keyboard card holds Opacity, Blur, Height and
the extra-keys row; the launcher keyboard has one docked form (floating and split retire). The Workspace
card has two tabs: Pane (the panes' glass) and Terminal (font, size, colours, cursor and effects,
for every terminal).
The Wallpaper card holds the picker itself (Photo, Video and Shader, recent thumbnails, the Android
picker, a crop glyph for framing on the live screen), Wallpaper tint, Parallax and the **Depth effects**
switch (the theme and Colours from wallpaper are on the Global card's Colour tab). The live screen is the preview. A picked photo, video or shader,
and the Depth effects layers, show in the launcher at once and are kept only on Done (a tried video
plays from a staging copy until then); Back leaves and puts the old wallpaper back. Every other
change stays as soon as it is made.
The Dock card (the **control bar**, ADR 0038) holds Opacity, Blur, Cells across, Row height, Form
(Docked or Floating), the pages, the link and keyboard glyphs and Copy as terl.conf. A Dock row's
card holds when it shows and On every page; a drag on its left handle reorders it. A Dock button's
card holds Tap, Swipe up, Label and Hold, with a replace glyph and a bin; several held things get
Group in pill and Ungroup. A widget's card holds its own options, with replace and bin glyphs. The
status bar has no card of its own: its parts are **status items** on the Dock's Layout tab. Dropping a
widget or button where it cannot go shows the reason at the drop point.
In landscape the rail, Floats and **Overview** keep clear of the camera cutout, Automatic by default
with a Custom setting for a phone that reports its cutout wrongly.
Done and Back both leave, with nothing to confirm. Undo and Revert sit in the bar; its Done shows
how many changes were made since edit mode opened. While Opacity or Blur is dragged, a legibility
meter beside the slider shows the contrast measured on screen; below readable it turns amber and
offers Dim wallpaper as one tap. Nothing is blocked. There is no copying of one surface's look to
another; picking a shipped Look is the way back: it puts every surface on that Look, clearing their
own values, after asking first if any surface holds one. Every edit surface takes its look from one
helper (glass from the sheets' kind for the bar, cards and sheets, the **Physical surface** for
chips and pills), so it follows the theme and the scheme chrome.
_Avoid_: customise mode, widget editing (it is edit mode on a widget)

**Layout tab** (edit mode, decided 2026-12-08, spec `dock-editor-polish-2026-12-08.md`):
The second tab of the **Dock**'s card (Appearance | Layout), and the one place the Dock is laid out:
the **board** takes the **miniature**'s place with the **strip** still under it, a head on the dark
ground over it switches Home | Terminal (and links Terminal's layout to Linux apps'), and the sheet
holds the folded Grid row (Cells, Rows, Row height) and the **table**, or the selected item's form.
Every door into Dock editing opens it: Settings › Dock layout, the setup wizard, the "extra keys
moved" card, the Home pill's Edit keys, `extrakeys.edit`, and a tap on a Dock item. Back lets go of
a selected item; with nothing selected it leaves edit mode. While an item is carried a bin stands in
the bar's place.
_Avoid_: Arrange (retired 2026-12-08: the pose and its word), Dock editor (retired), inventory screen

**Miniature** (edit mode, decided 2026-12-07):
The whole live desktop drawn small at the top of **edit mode**, under the bar, with rounded corners:
the shell under a view transform, never a picture. A tap selects the surface under the finger.
_Avoid_: preview, thumbnail, snapshot

**Number button** (Dock, decided 2026-12-08):
Go to pane, Go to Workspace or Send pane to Workspace: one tile in the **table** that offers the
next number the layout does not hold, 1 to 15. The placed button shows its number, and its form
steps it.
_Avoid_: numbered action, index button

**Own-value dot**:
The mark of an **own value** on a card row: a hollow ring while the row follows **Global**, a
filled dot when the value is the surface's own; a tap on the dot offers Follow Global.

**Pages view** (edit mode, ADR 0052):
What pinching in shows inside **edit mode**: the stack of Home pages and **Workspaces** over its one
wallpaper. Drag a page to reorder, tap + to add, tap a page to go in, hold for its kind, name and
delete. Moving and adding a page are Undo steps. **Overview** keeps going to a page or session.
_Avoid_: Edit pages (retired in #360), page manager

**Quick add** (retired 2026-12-08):
The short list for adding to the **Dock**, with its Extra keys and Custom pages. The **table** took
its place; nothing shows it any more.

**Status** (Dock item, decided 2026-12-07, retired 2026-12-09):
The one-piece Dock item that held the place chip, the marks and the readings. Replaced by one
**status item** per part; a layout saved with it reads as those items in the same cells.

**Strip** (edit mode, decided 2026-12-07):
The one row under the **miniature** naming the seven things edit mode changes: Global, Wallpaper,
Home, Workspace, Dock, Status, Keyboard. A tap selects that thing; it scrolls sideways where it does
not fit. It stays on the Dock's **Layout tab**.
_Avoid_: tabs (a card's own tab row), chips bar

**Sub-page** (edit mode, decided 2026-12-08):
Replace, Tap or Swipe up for the selected Dock item: the **table** in the same sheet under the
editor's back arrow. A tile fills the item's place or slot and the sub-page closes; the arrow or
Back closes it and changes nothing.
_Avoid_: picking sheet, action sheet, replace mode (the Add sheet's, which widgets keep)

**Table** (edit mode, decided 2026-12-08; the shelf of 2026-12-07):
The sheet of the **Layout tab** while nothing on the **board** is selected: everything the Dock can
hold, as tiles in four fixed columns under a search field. Its sections are Items (the blocks),
Multiplexer, Launcher, Terminal, Extra keys and Macro; a tap on a section's heading folds it, and
the fold is kept. A tap places a tile at the aimed cell or the first free place, where it flashes
once and is not selected; a hold then drag carries it onto the board. The one place Dock items are
added: the **Add sheet** has no Dock section. Its buttons come from the **catalogue**.
_Avoid_: shelf, palette, add menu, quick add

**Thing** (edit mode, ADR 0052):
Anything on the screen that edit mode can select: the wallpaper, a widget, the
**Dock**, a Dock row, a Dock button, the keyboard, a page, the **wallpaper clock**. A thing has a
parent (a Dock button's is the Dock), and a tap goes to the smallest thing under the finger. In
code a `Thing` with an id from `ThingIds`, served by a `ThingProvider`.
_Avoid_: element, surface (a thing's glass, not the thing), item (the Dock's cell)

**Workspaces capsule** (decided and built 2026-12-02, spec
`project-docs/active/terl-tiling-rework-2026-12-02.md` decision 6):
The **Dock**'s first capsule on a Workspace: every Workspace that exists, in number order. The one
in front stands expanded on a lit glass plate: its number, then its **window pips**. Every other
Workspace is its number alone, with a state mark when any of its windows wears one; a tap goes
there. A tap on the front's number opens the **Switcher**, a hold its menu. Its corners are
concentric with the bar's (the bar's radius less the room between them), and the plate's with the
capsule's. Numbers furthest from the front drop out first when the row is short. There is no pip
row of its own. Code: `WorkspaceCapsule` (pure), `WorkspaceCapsuleDrawer` in
`com.termux.app.controlbar`.
_Avoid_: place badge, chip, Workspace pill, pip track

**Workspaces reel** (Dock item, decided 2026-12-07):
The **Dock**'s Workspaces item (the model's Place block): the places as stations on a reel, the one
in front lit; drag along it to go to another Workspace. Sizes 1 × 1, 1 × 2, 2 × 1. Named Workspaces
on its card, its shelf tile and the Status pieces.
_Avoid_: place chip (its old drawing), Place (as a name users see)

### Keys and settings

**Edit keys**:
Select all, Cut, Copy and Paste on the launcher keyboard, as south-east swipes on A, X, C and V. Each
means the action wherever it is used: a terminal copies its selection and pastes as a terminal does, a
Linux window gets the app's own chord (its paste following the app's Paste shortcut), a text field
edits as Android does. Only the QWERTY layout carries them so far.
_Avoid_: Ctrl+C keys (in a terminal Ctrl+C stops the program), clipboard keys (the clipboard history is Alt's swipe)

**Hint card**:
A small glass card on the first Home that teaches one gesture where it is done (hold the bar for
**Overview**, slide along the marks, hold empty Home for **edit mode**) and leaves once the user has
done it. There is no tour; Settings > System > Tips brings the cards back.
_Avoid_: tour, onboarding, setup (a **setup** is a tlstore item)

**Leader**:
What starts every desktop binding: the **Trmx key**, Ctrl+Alt, or a custom combination of two or more
keys, chosen in Settings > Keys & keyboard. A leader of modifiers alone is held while the key is
pressed; one that includes a normal key is a **prefix**, pressed and let go before the key. Bindings
are written against the leader ("leader+Q closes the pane"), so changing the leader keeps them.
Trmx takes a leader chord only when it is bound; anything else goes to whatever is in front, on every
screen.
_Avoid_: modifier (one key; a leader may be two), Super key, hotkey prefix

**Trmx key**:
A key of Trmx's own that no app ever receives, the default **leader**, marked by Trmx's glyph. On the
launcher keyboard it is a north-east swipe on Ctrl (a plain tap is still Ctrl): swiping and letting go
makes the next key a chord, swiping and holding slides out the hint card of the current bindings. A
hardware keyboard has none; there Ctrl+Alt plays its part.
_Avoid_: Super, Meta, Windows key (Android takes those from hardware keyboards; Meta is an ordinary key apps receive)

**terl.conf**:
The text form of every setting, `~/.config/terl/terl.conf`, one `id = value` per line with comments
allowed, using the **settings registry**'s ids. Saving it applies it once, all of it or none: a line
that cannot be read, or a setting that refuses its value, shows a notice and changes nothing. The
settings themselves are the truth (ADR 0041): an unchanged file never applies again, and Trmx never
writes into the file by itself. A setting the file leaves out keeps its value; `follow` puts a
surface back on **Global** and `default` resets any setting. Every Settings row and **edit mode**
control offers Copy as config, Export writes the whole file, and launcherctl reads and writes the
same ids.
_Avoid_: kitty.conf, termux.properties (other files), preferences file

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
