# Glossary: Wallpaper, Linux apps and the terminal

Terms are alphabetical. `_Avoid_` lines list the words not to use for a term.

**App menu**:
The card a long press on an app icon opens, on the dock, on Home or in the drawer: grouped rows
with a small arrow to the icon, in the system palette's shades (decided 2026-10-23). Rows, in
order: notifications when badged, the app's shortcuts, Widgets, App info, Add to home, Pin or
Unpin, Change icon (with Reset icon once one is set), Uninstall. Home's own long press is
a sheet, not a menu: it has more to show.
_Avoid_: context popup, anchored menu (the class), popup, context menu

**Command palette**:
The launcher's one search: apps, Linux apps, Home actions, contacts, sessions and open windows in one ranked list, where a leading `>` keeps only the actions. There is one palette: a card of its own floating above the **Dock** and the keyboard, on glass held legible in every Look (it opened inside the Dock's glass until 2026-12-17). Its results are tiles, each an icon and a name with its chord under it, two to a line (more on a wide card, one with very large text): the best match stands at the start of the line beside the search line on the card's bottom edge, the rest fill the lines upward, and past four lines they scroll (two columns since 2026-12-28; one row of chips before, a column before that). Up and Down walk the lines, Left and Right go along one once an arrow walked onto them or with nothing typed. With nothing typed the tiles are the most-used ones, All apps among them, and two people last, on the top line: those opened from the palette lately, then the starred contacts (`CommandPaletteStrip.people`). An app **in reach** where the palette opened, in the Dock in front or on Home's pages with Home in front (`CommandPaletteTrmxHost.appsInReach`), steps behind every other row used; a search finds it as before. Over them stands the **Glance line**: **Glance**'s reading on one line (date and weather at the start, the one item at the end), which a hold offers to hide (`GlanceReading`, the one reading the widget and the line share). Its rows follow the place in front: terminal actions only with a terminal window in front, Home's rows (Add widget) only on Home. `bar.search` and `app.command_palette` are two ids for it; the Dock has one button for it, Command palette on the magnifier (the bar's Search tool, `search`, which a placed `app.command_palette` becomes; 2026-12-14). In code `TerminalCommandPaletteController` (one presentation; the older terminal and Home presentations and their keycap strip were removed 2026-12-02).
_Avoid_: command dock, search sheet, launcher search, keycap strip

**Commit** (a key):
The moment a key press is sent: on release, never on finger-down, so a swipe legend, a long press or
tap correction can still decide which key it was.
_Avoid_: send, key-down

**Depth effects**:
What the user sees, and what the switch is called, in the Wallpaper card of **edit mode** (ADR 0052):
the wallpaper made into a **Layered photo**. The switch works on any managed photo, because the
launcher keeps the original of the current one. Once made, the card holds every control on itself:
Choose what is in front (a door), Behind the subject (its door opens the **widget behind the
subject**, or the Add sheet with none), Tilt with its strength,
and Lock screen. The make puts only the main subject in front. **Choose front**, opened by the door,
stands alone on the card: it dims what stands behind, taps on the live picture choose the
**subject mask**, and it holds Undo, Start over and Done. The widget is moved by dragging it
anywhere, and sized by its corner bracket or a pinch. The widget, Tilt and Lock screen are one
launcher-wide **Depth look**, carried to every photo; only the front belongs to a photo. Changes
preview on the live screen and are set on Done, one Undo step each.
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
**managed wallpaper** made from one photo and held as a background, an optional **widget
behind the subject** and the subject in front. It is made on purpose, from the Depth effects switch (ADR 0052,
which replaced the Layered button of the wallpaper picker; ADR 0044, spec #464).
_Avoid_: depth wallpaper, depth photo (Depth is a glass setting), 3D wallpaper

**Keep moving**:
The switch on a shader wallpaper's page that makes it draw at its rate all the time instead of
resting between **wakes** (ADR 0066). Off by default; described as a battery cost. Video and GIF
wallpapers keep playing regardless.
_Avoid_: ambient mode, always on

**Scene package**:
A shader wallpaper as one `.tlscene` file: its source, its settings and knobs, its credit and
licence, and a poster. The shader page imports one as a saved shader of the user's own, and the
editor exports one (ADR 0066). The bundled scenes use the same layout.
_Avoid_: shader pack, theme

**Scene gallery**:
The hosted collection of scene packages: a website with a clip of each and a Get link, and a row on
the shader page that browses the same scenes (ADR 0066).
_Avoid_: store, marketplace, tlstore

**Lent buffer**:
A hardware buffer the Linux windows host allocates and lends to a **Linux app**, which draws its frames
straight into it, so a **Linux window** on its **Own layer** shows them with no copy (ADR 0059). In
user copy: "draws straight into the picture the screen shows", and "less battery, same smoothness".
_Avoid_: zero-copy (in copy), host buffer, shared buffer

**Linux app**:
An app installed in the prefix or in a `proot-distro` container, read from its desktop file and
listed in the drawer under Linux Apps beside the Android apps. Under **X11 Display** a tap runs it on the
**display**, opening the **Display place** if none is up; under **Wayland Display** it opens a **Linux
window**. Opened from Home, either joins the Workspace visited last as a new **window** (a new
Workspace only when no window is open anywhere). One marked `Terminal=true` opens a new terminal
**window** under either. A **desktop** is listed with them.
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
displaces it. What a **Dock button** switched is one too, in the same pill at the top (2026-12-23).
_Avoid_: size banner, resize overlay, hint

**Slide depth**:
The subject of a **Layered photo** travelling a little further than its background while the
pages slide. Always on; it adds to **parallax** and stops when the pages stop.
_Avoid_: layer parallax, depth parallax

**Subject mask**:
The part of a **Layered photo** that stands in front of the **widget behind the subject**: found by the
phone, then added to or taken from by the user's taps, or on a smaller phone the near part of the
picture. One mask per photo, however it was arrived at.
_Avoid_: cut-out, foreground, segmentation

**Surface**:
One piece of glass whose look can be set: the **Dock**, the keyboard, **windows** (every kind wears
one card), the sheets (search, the drawer, Overview, menus, notices) and the Home widgets. In code it
is a `SurfaceSlot`. The Dock, the keyboard and windows may each hold an **own value** for Opacity and
Blur and otherwise follow **Global**; the sheets hold nothing of their own and wear the
Dock's, and the Home widgets always wear the Look (ADR 0031).
_Avoid_: panel, layer, widget (for the Home widgets' glass say "the Widgets surface")
_ADR 0031: no look value is held per kind of page. Every element can still store its own Tint, Grain, Depth, Corners and Rim (`LookGrid`'s per-element cells), though the Dock and Keyboard cards offer only Opacity and Frost._

**Terminal engine**:
What reads a pane's output and keeps its screen and history: **Termux** (the Java core Termux
has always had) or **libghostty** (libghostty-vt, Ghostty's terminal library, about 20 times quicker at
reading heavy output). Chosen on Settings › Workspace › Terminal core for panes opened after the
change; offered only in builds that carry the library. A native crash with a libghostty pane open turns
it off for new panes until the app is updated. In code a `TerminalContent` behind
`TerminalSession.chooseEngine` (ADR 0026); `debug.tl.terminal_core` overrides it for testing.
_Avoid_: core (in prose), backend, Ghostty mode, renderer (drawing is the same for both)

**Terminal entry**:
The launcher's own app entry, for the Dock and Home: a tap goes to the terminal at the pane you
left, opening one if there is none; a long press opens a new **Float** on the page you are on. The
drawer lists none of the launcher's own entries (Terminal, Assistant, Display; decided 2026-12-28).
_Avoid_: terminal icon (in prose), Create Pane, Open Workspace

**Terminal palette** (2026-12-31, ADR 0095):
The one set of terminal colours every shell wears, decided by one activity: the launcher opened last.
Code: `TerminalPalette` (`com.termux.app.terminal`).
_Avoid_: colour scheme (the file it can be built from), Material palette

**Use as**:
Home screen (the default), Terminal first or Terminal only, asked on the welcome sheet's first page and kept in
Settings › System (`use_as`, policy in `UseAs`). Terminal first
is Home screen opening on Workspace 1 (choosing it sets Start in to Workspace; Home screen sets it
back) with its own Workspace Dock: pinned apps, the A-Z strip, then Search, Keyboard and Trackpad
in one centred group. Terminal only takes
Home off the stack, hides Home's settings and cards, drops Home from Start in and removes the Home
card and both Match rows; the home press lands on the terminal. Whether the app is the phone's
home app is a separate choice.
_Avoid_: usage mode, launcher mode, terminal alone

**Wake** (a shader wallpaper):
What brings a resting shader wallpaper to life for about 4 s, after which its clock eases to a stop
and it freezes where it stopped (ADR 0066). It wakes where the launcher is already drawing: the
screen coming on, unlocking, sliding pages or the stack, switching windows, any touch on Home, a
touch on the Dock, and a long press anywhere. At **rest** it draws nothing and the glass holds the
matching picture.
_Avoid_: trigger, play, animate (for the state)

**Wallpaper tilt**:
A **Layered photo**'s layers moving as the phone is tilted, on Home pages only: the background,
the widget behind the subject and the subject as one rig, the same way, the nearest most, following the phone on a
damped spring (`LayeredTiltMotion`). Off unless the user switches it on; its strength scales the
whole rig. The Depth card calls it **Tilt** (the developer's name, 2026-12-14; briefly Parallax, renamed so it
does not share a name with the Wallpaper card's Parallax, the page slide).
_Avoid_: gyro parallax, 3D parallax, Parallax (the Wallpaper card's slide), Move with the phone (the old label)

**Widget behind the subject**:
The one widget a **Layered photo** stands between its background and its subject: one of the
launcher's own (always **Bare**) or an app's, on a host of its own (ADR 0064, which retired the
wallpaper clock). It is a picture of the widget, part of the wallpaper on every page, placed in the
**home view**, and it moves with the wallpaper. Outside edit mode it takes no touches; in **edit
mode** it is a **thing** under Depth effects: a drag moves it, its corner bracket or a pinch sizes
it, and its **card** holds Widget settings, Replace and Remove. In code `BehindWidget`, stood on
the `BehindLayer` stage.
_Avoid_: wallpaper clock (retired), depth widget, depth clock

**Window layer**:
One of the six named layers of the launcher's window, back to front: ground (wallpaper, live scene, the X11 surface), pages, chrome, sheets, editor and notices. The layer's number is the only Z between layers; inside a layer the order is child order, and elevation only draws shadows. Not an **open layer**, which lives in the sheets window layer.
_Avoid_: layer (on its own), z-level, overlay
_Built so far: every top-level view stands in a layer's host (ground, chrome, sheets inside the launcher's shell; editor and notices beside it), runtime views join their host through `WindowLayers`, and `bringToFront` is gone. The shell's body holds the pages and, until the stacks move, the chrome laid out against them; elevation orders nothing but the A-Z row and the edge stacks, which the row rebuild (#260) replaces; every other elevation draws a shadow (ADR 0028)._

**X11 Display**, **Wayland Display**:
The two ways Linux apps reach the screen, chosen under Settings › Linux apps › Linux apps open
in, where Wayland Display is offered as **Windows** and X11 Display as **Single screen**. **X11
Display** is the embedded X server and its one pane in the **Display place**; **Wayland Display** is the
launcher's own compositor (`wayland-host/`, its own process), which shows each app window as a
**Linux window**. Wayland Display is the default for new installs from Android 13 up (the developer,
2026-12-25); older installs, older Androids and the Nix and VAJ editions stay on X11 Display. Wayland
Display is in every build, CI's included, unless it is made with `-Pwayland=false`.
_Avoid_: backend (in copy), Termux:X11, compositor (in copy)
