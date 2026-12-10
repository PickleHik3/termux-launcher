# Glossary

The language the code, the docs and the developer use. One file: the product model (the wall, chrome,
editors, widgets, voice, local AI) and the words the project uses about itself (editions, releases, pong,
the seams). AGENTS.md carries the rules; this carries the names. Terms are alphabetical within
each section. `_Avoid_` lines list the words not to use for a term.

Related: [`CONTEXT.md`](../CONTEXT.md) (a pointer to this file), [`docs/adr/`](adr/) (decisions),
[`project-docs/README.md`](../project-docs/README.md) (developer specs and research).

## Language

### The wall and its chrome

The wall rework (ADR 0008, agreed 2026-10-17, spec `project-docs/active/wall-rework-2026-10-17.md`)
is built on `feat/wall-rework-phase2`, and the entries here are its words. Some code names still
say place, Widgets and Terminal (`PaneWallPage`); the retired words are kept under _Avoid_ so the
old prose can be read.

**A–Z index**:
The row or column of letters along an edge that jumps the app list to the apps beginning with a
letter: scrub across it and the matches show. One of the Layout editor's elements: on an edge, or
put away in the tray. See `docs/en/Launcher_Usage.md`.
_Avoid_: alphabet bar (the Layout editor's file names still say `alphabets`), fast scroller
_Tiling desktop (decided 2026-11-27, not built): kept. On Home it may stand along the left, right or bottom edge, bare letters with no glass behind them. In every place, pressing the **control bar**'s search and sliding up raises an A–Z rail on the thumb's side; a letter fans its apps beside the thumb, and letting go on one opens it._
_The search slide-up rail is built (#437); the rest of this note is not._

**Auto** (tiling desktop, decided 2026-11-29, built in wave 1):
The one layout of every **Workspace** (ADR 0045): windows are columns in a row that scrolls sideways, a
column full, half, a third or two thirds wide, two windows stackable in a column, plus **tab groups**
that stand in the row like a column. A window dropped on another's centre joins it as a tab group; on
its edge it goes beside it. It replaced Scrolling and Dwindle; there is no layout picker. Spec: `project-docs/active/terl-switcher-auto-trackpad-2026-11-29.md`.
_Avoid_: Scrolling, Dwindle, tiling mode, layout (as a choice)

**Body swipe**:
A clearly sideways swipe that starts on a terminal's text and moves the place the terminal stands
in, exactly as the **border drag** does: on a terminal **window** it pages the wall's row (between
windows, the display window among them, and from the first window back to the last **Home page**);
on a **Home float** it pages Home. Clearly sideways means at least 1.5 times as far across as up or
down at the touch slop; anything steeper stays the terminal's scroll. The terminal keeps the swipe
while it is selecting text, a program is tracking the mouse or asked for touch reports, or mouse
mode is on; taps, the long press, vertical scrolls and pinches are always the terminal's. Any pane
of a split pages the row, never between panes. Not on the display window's picture. On by default:
Settings › Home › Gestures › Swipe on the terminal to switch windows (the Home float's
is always on). One rule, `TerminalBodySwipe`. Under the tiling desktop a terminal tile's swipe is the
**Row swipe** instead.
_Avoid_: terminal swipe, text swipe, rule B

**Bottom stack**:
The bottom of the window seen as one stack: the dock's rows, the keyboard and the glass behind them, laid out once for both **sides** and moved by a crossing as a single piece. See **Top stack** for its twin and **Stack layout** for its geometry.
_Avoid_: dock area, accessory stack

**Border drag**:
The one-finger gesture that pages the wall from a **window**, in every mode. It starts on the
current window's border: the frame line on any of its four sides and the air between it and the next
thing out, less the corner squares. Anywhere on it outside the window's text (the air on all four
sides, and the side borders' 2 dp of clearance inside the frame) it is a plain sideways swipe that
pages at once, past the touch slop, with no hold. A hold there still starts it too. Where the border
reaches further into the window (a window almost flush with the wall) it is a hold and then a
sideways drag. The bottom border reaches a little further, a fingertip tall: a clearly sideways
swipe from the window's last row or the dock's top air pages too. A drag that starts in the
terminal's text is the terminal's, unless it is a **body swipe**, which pages the same way. On the
**display window** the border stops at the window's edge: its picture is the Linux app's to the rim,
so neither the side clearance, the boxes by the grabbers nor the last row's band reach into it, and
only where the air is thinner than the least band does the frame line itself page. The edge lights in
the accent colour inside the frame where a finger can page. A **Home page** has no border: it pages
by a plain swipe anywhere on it, as any launcher does. Reach, hold, glow and tilt are
specified in `project-docs/reference/launcher/gestures-and-style.md`.
_Avoid_: edge swipe, status bar swipe, page swipe

**Border hold**:
A finger held still on a **window**'s left or right border for about 1.5 s pages the row once,
with a vibration and a small `<` or `>` at that border as the hold fills. On every window kind and
during a **carry**; a hold that moves first is a **border drag**. Decided 2026-11-24, not built.
_Avoid_: edge hold, long-press paging
_Tiling desktop (decided 2026-11-27, not built): the hold works on all four edges of a window, the gap between two tiles included, and moves the user one step that way (the neighbouring window, or the Workspace above or below); holding on steps again. A drag that starts on a gap at once still resizes. It is always on, with no delay, width or haptic settings; an on/off switch is added only if testing shows people need one._

**Carry**:
Moving a **Linux window** by sliding onto Move in its mark's controls (or holding Move on its pane's
**corner tab**): the window lifts and follows the
finger across pages (a **border hold** or a second finger's swipe pages under it), and the drop
decides the result: over a pane or another Linux window, a split on that half; over a **Home page**,
a **Float**; between two windows, its own window in that spot. Decided 2026-11-24, not built.
_Avoid_: drag and drop, move mode

**Chrome**:
Everything the launcher draws around a page: the status bar, dock, keyboard, borders and corner
tabs. The **Terminal** wears all of it; a **Home page** wears the same status bar, starting below
it as a window's page does, and the same dock (without the extra keys) and the keyboard, as
overlays that take no room from the grid. The dock and
status bar are one each across both halves and stay put while the wall moves (decided 2026-10-21,
replacing the 2026-10-19 Home without a launcher status bar).
_Avoid_: UI (too wide), decoration

**Crossing**:
One slide of the wall between Home and the Terminal, from the first frame the wall moves to the
frame it lands. During a crossing the dock morphs from the leaving half's **Dress** to the arriving
one in step with the wall's offset (icon size, row width, bands, Search field and Drawer tile), so
nothing changes at the landing. The keyboard travels with the half that has it open, and a reversal
or a chip tapped mid-slide retargets from where the wall is. The pages move by the **Page
transition**; the status bar, window bar, dock and keyboard stay flat and ease every difference
between the two dresses (Margin, glass) with the offset. A crossing is over only when the wall
lands.
_Avoid_: travel (the code's older word for the same motion), transition, page swipe
_ADR 0015 (proposed): any slide between two neighbouring pages, not only between the halves._

**Display**, **display window**:
One X display, shown whole by the embedded X server (`x11-server/`) as a **window** in the
**Terminal**: a Linux desktop or the X11 apps on it, managed inside by the display's own window
manager. It appears when something asks for it (a **Linux app** tapped in the drawer, the Display
entry under Linux Apps), joining the end of the current session's row, and leaves when the display
stops. It is an ordinary window of the row (2026-10-19): it has a chip among the windows' chips,
can be dragged to another place in the row, and its chip's × closes it, which stops the display.
There is one at most, no Display page, and no switch or mode for it. Settings has a root entry
named **Linux apps** (2026-10-24), never Display: set-up, drawer visibility and the window's input,
resolution, start-up and fixes. With a **Display place** the X11 display shows there instead
(ADR 0055).
See `docs/en/X11_Display.md`.
_Avoid_: Display page, the third place, X11 page, Termux:X11 (the server is our fork of it, but the
window is the display)

**Display place**:
Under Terl, a place of its own in the stack for Linux apps' screen (ADR 0055): added from the pages
view's + (Workspace or Display), it stands among the Workspaces wherever it is dragged, is passed as
one more stop by the moves through the stack (up and down Below Home, sideways Beside it), and has a
row in Overview and a card in the pages view, both removed from their menu. It is named Display and
never numbered: the Workspaces keep the numbers they are shown with around it, so Workspace 1 (home's
Workspace) is the first Workspace, never the Display place. One at most, none until the user adds
it. It holds one window at most, full size and with no title bar: the X11 display, or under
Wayland the first Linux app opened while it is empty. Empty, it shows "Open a Linux app" and the
installed Linux apps. Removed, its window goes to the Workspace in front. In code a `TilingWorkspace`
whose `isDisplayPlace()`, kept while empty; `TilingStack.shownNumber` names the others.
Spec: `project-docs/active/display-place-2026-12-10.md`.
_Avoid_: Display page, Display Workspace, Workspace 0

**X11 Display**, **Wayland Display**:
The two ways Linux apps reach the screen, chosen under Settings › Linux apps › Linux apps open
in, where Wayland Display is offered as **Windows** and X11 Display as **Single screen**. **X11
Display** is the embedded X server and its one **display window**; **Wayland Display** is the
launcher's own compositor (`wayland-host/`, its own process), which shows each app window as a
**Linux window**. X11 Display is the default and stays until the developer says otherwise; Wayland
Display is in every build, CI's included, unless it is made with `-Pwayland=false`.
_Avoid_: backend (in copy), Termux:X11, compositor (in copy)

**Dock**:
Two things have worn the word. Under the Terl desktop (ADR 0038; the user-facing name Dock since
#482, 2026-12-01), the Dock is what the code calls the **control bar**: the launcher's one bar at
the bottom of every place, Home included, riding on the keyboard when it is up — see
**Control bar**.
Before Terl (the v1 dock, `app/dock/`, `dock/DockLayoutPolicy`), the Dock was the band of chrome
that carried the pinned-apps row, the A–Z index and the extra keys along the bottom, one for both
halves of the wall, dressed by one **Dock design**; only the Terminal's carried the extra keys. Its
shape followed the **Style**, and its rows might stand under the keyboard instead of over it. Which
one a word means: the v1 dock is gone while the Terl desktop is on (no pinned-apps row apart from
Home's tools, no A–Z index in a band, no extra-keys row under it), so in anything a user reads the
word is Terl's bar. The v1 sense survives only in code and in the older docs below.
Not the same as the Layout editor's restore tray, which holds elements that are put away.
_Avoid_: taskbar, nav bar, hotseat
_ADR 0030 (accepted, not yet built): the dock's rows belong to a **side** and travel with it, riding the keyboard's top; the glass slab stays with the shared stack and only blends. Floating follows the same rule with its own card geometry._

**Dock geometry**:
The pure module that answers every measurement of the dock: one snapshot of both halves in, one DockLayout out, down to the final per-slot icon. A slide is an input to it, never a path of its own (ADR 0011).
_Avoid_: dock sizing, dock policy (the internal arithmetic only), per-caller measuring, travel icon size

**Dock rows**:
The one adapter that writes the dock's accessory views (the pinned-apps row, the A–Z index, the extra keys and the bands under the keyboard) from the applied DockLayout, and announces which Elements are on screen. Not the rows themselves.
_Avoid_: dock controller, row visibility code
_ADR 0030 (accepted, not yet built): the stack's writer places each side's row host from the scene, and both sides' rows stay laid out and dressed at all times; a landing only switches touch and focus._

**Dock design**:
Which of the dock's variants dresses it, held by the layout (so on both halves unless Home holds a
**Home layout**): #1 Tray (the default), #2 Beads (each pinned app its own round glass bead floating
on the background with air between, no shared card, in both Styles) or #3 Strip (a big clock and a
tile per terminal over the apps; the clock slides out at 3+ terminals). The extra keys are not part
of any design: the Terminal shows them under every design and Style. Separate from the **Style**, which shapes all the chrome, and from the **Search field** and
the **Drawer tile**, which any design can carry.
_Avoid_: dock style (the old name, it collides with **Style**), dock form, dock theme, Glass tray,
Lens beads, Wall strip, Taskbar (old names; Taskbar became the Drawer tile, Prompt line the Search field)

**Stack layout**:
The pure module that answers the whole bottom stack from one snapshot: heights, margins, overlap, reservation and the DockLayout from **Dock geometry**. Travel asks it for a half's rest.
_Avoid_: bottom-stack assembly, stack caches, inset math

**Dress**:
Everything a page wears: the layout it follows and the elements it leaves out, the **Dock design**,
the **Search field** and **Drawer tile**, the **Style**, Corners and Margin. The keyboard's shape
comes from the layout the dress names; the dress itself does not carry the numbers. Home's dress equals a window's, less the extra keys, unless Home holds a **Home layout**.
Whether the keyboard is open is not dress; each half remembers that.
_Avoid_: outfit, chrome plan, place chrome

**Dock item**:
A launcher action standing in the dock's apps row beside the pinned apps, added, removed and
reordered like a pin (decided 2026-10-23): the **Drawer tile**, New terminal (a new window),
New float terminal (a **Home float** on the page you are on) and Command palette. One list per
layout, so a **Home layout** may hold its own. Each has its own glyph; the drawer's is the universal one.
_Avoid_: launcher shortcut, system tile, anchored tile

**Drawer tile**:
The **Dock item** that opens the app drawer, with any **Dock design**. Until 2026-10-23 the
layout turned it on and anchored it at the start, middle or end of the apps row; now it stands
where the dock items put it. Once the Taskbar design's (until 2026-10-21).
_Avoid_: Home tile (it does not go Home), Taskbar

**Default drawer**, **section**:
The app drawer type a new install opens on (2026-11-21): two pages side by side, **Apps** (the
Vertical grid with its A–Z strip) and **Categories** (the Categories tiles), moved between by a
horizontal swipe or a tap on the **section switch**. Each page is a **section**; the drawer
remembers the one it was left on, and Back never changes it. Upgrading installs keep their type.
Code: `AppDrawerViewType.DEFAULT`, `AppDrawerSection`, `AppDrawerSectionPager` (the one position).
_Avoid_: tab, page (Horizontal's pages), section index (the A–Z index, `AppDrawerSectionIndex`)
_Tiling desktop (decided 2026-11-27, not built): the drawer and its categories stay, beside the **control bar**'s search. It opens by swiping up on Home's empty space or from an optional Drawer item in the bar's Home row; on a Workspace, the bar's search with nothing typed offers All apps first._
_Control bar refinement (decided 2026-11-29, not built): superseded for the empty search: the **command palette** opened with nothing typed shows the user's most-used rows, All apps among them._

**Section switch**:
The centred capsule at the top of the **Default drawer** with the two section names; a smaller
capsule rides under the selected one, following the swipe. In code `AppDrawerSectionSwitchView`.
In Terl's drawer sheet it stands inside the **drawer capsule** instead.
_Avoid_: pill (the dictation pill), tabs, toggle

**Drawer capsule**:
Terl's drawer sheet's one capsule at the sheet's bottom: the search field on the left, the
**section switch** on the right, or a round clear button while a query shows. It rides above the
keyboard when one is up. In code `AppDrawerCapsuleLayout` (where it stands), drawn by the search
pill with the switch and `AppDrawerCapsuleClearView` laid in it.
_Avoid_: search bar (the stacked drawer's), toggle

**App menu**:
The card a long press on an app icon opens, on the dock, on Home or in the drawer: grouped rows
with a small arrow to the icon, in the system palette's shades (decided 2026-10-23). Rows, in
order: notifications when badged, the app's shortcuts, Widgets, App info, Add to home, Pin or
Unpin, Change icon (with Reset icon once one is set), Uninstall. Home's own long press is
a sheet, not a menu: it has more to show.
_Avoid_: context popup, anchored menu (the class), popup, context menu

**Grabber**:
The small pill on a page's bottom or top border that marks the **keyboard swipe** or the **status
swipe**. A swipe starting on it, or one row into the page beside it, is taken. A tap on it, a long
press or a sideways drag stays with the page. When a border drag's glow hands over, the grabber lights.
_Avoid_: handle (the Layout editor's size control), pull tab

**Home**:
The launcher half of the wall: the **Home pages**, left of the **Terminal**. It is always there,
and it is where the home press lands. Its chrome is the dock with the pinned-apps row and the A–Z
index, the launcher status bar it shares with the Terminal, and the keyboard; it has no borders.
_Avoid_: home screen (as a name for the whole launcher), the widgets place, Widgets page
_Tiling desktop (decided 2026-11-27, not built): Home is the top of the **Workspace** stack, above Workspace 1; the home press goes up to it, and sideways on Home flips Home pages._
_ADR 0015 (proposed): Home stops being a half; a **Home page** is one page kind among three, and the home press lands on the **home page**._

**Home page**:
One page of **Home**: a grid of widgets, paged by a plain swipe anywhere on it. Pages 2…n lie to the
right of page 1, and the first window lies to the right of the last page. A long press on an empty
cell offers Add widget, Wallpaper and Terminal (a **Home float** here). A Home page's floats are
pinned to it.
_Avoid_: place, widgets page, desktop
_Tiling desktop (decided 2026-11-27, not built): Home pages keep app icons, folders and widgets on one grid per page, rearranged in **edit mode**._
_Tiling desktop (decided 2026-11-27, not built): on Home the **control bar**'s top row shows a dot per Home page in place of marks, the page in front lit; sliding along them flips pages._
_Control bar refinement (decided 2026-11-29, not built): the dots become numbered segments beside the Home pill, the page in front filled; a tap on a number goes to that page._

**Home exit**:
What a home press does with a screen open over a page (ADR 0034). A screen holding unsaved changes
asks first, over itself; then everything open leaves together and the press stays on the page
underneath: the wall does not page. With nothing open it is not a Home exit: the home press goes to
the **home page**, or back to the page left when it returns from another app.
_Avoid_: Home close, clear on home

**Home float**:
A **window** of the current session drawn floating over one Home page instead of in the Terminal's
row: born full-size, moved only by its **titlebar** (a **body swipe** on its terminal pages Home as
a swipe beside it does), resized at its bottom-right corner, minimised into
its **window chip** in the status bar and docked into the row by the titlebar's Dock. It is what
Terminal from Home opens. The bar's chips, the drawer and the shortcuts see it like any window.
_Avoid_: floating terminal (in prose), scratchpad (that is the toggled one), popup
_ADR 0015 (proposed): becomes a **Float**, which may also hang over a Terminal page window._

**Float chip**:
Retired 2026-10-21: a minimised **Home float** is a **window chip** in the status bar on both
halves, and Minimise flies the float into that chip. There is no row of chips above the dock.
_Avoid_: float chip (for the bar's chip, say window chip), minimised pill, Home pill (that names the extra keys on Home, not a minimised float)

**Home pill**:
Home's extra keys as a small floating glass pill over Home's content, in the same spot on every
**Home page**. A hold picks it up to move it and shows "Edit keys". It flies to the docked bar above
the keyboard, and between Home and the **Terminal**'s pages.
_Avoid_: floating bar, key bubble

**Keyboard swipe**:
The legacy wall's way to the keyboard in the **Terminal**: an up or down swipe that starts on the
window's bottom border, or at its **grabber**, before the border drag's hold takes. Up opens the
keyboard (turning a switched-off keyboard back on), down closes it. On a **Home page** the same
swipe is the palette gesture (configurable): it opens the command palette and the keyboard
together, and both close on Esc, on a tap outside, or when the action is done. Workspaces have no
keyboard swipe: there the **keyboard handle** and the **peek card** are the way to the keyboard,
and who raised it lowers it (`project-docs/active/keyboard-model-2026-12-03.md`). Full legacy
behaviour in `project-docs/reference/launcher/gestures-and-style.md`.
_Avoid_: pull-up, keyboard gesture, hide swipe (the retired swipe on the keyboard's top edge)

**Keyboard mode** (the **display window**):
Whether an open keyboard, or the touchpad that stands in its place, floats over the **display
window** (**Overlay**) or takes its room so the display shrinks to what is left (**Resize**). One
value per orientation, whatever brought the keyboard up. Only the display window has one; a
terminal's text always makes room.
_Avoid_: pan, adjust resize, keyboard covers display

**Always on** (the Home keyboard):
The Home layout's keyboard element shown rather than put away: the keyboard stays up on every Home
page and the widget grid gives it the rows, with the earlier arrangement kept so that turning it
off puts things back if nothing was edited meanwhile. With it on, a typed key opens the command
palette with that key, after the bound keys have had their turn.
_Avoid_: persistent keyboard, keyboard lock

**Commit** (a key):
The moment a key press is sent: on release, never on finger-down, so a swipe legend, a long press or
tap correction can still decide which key it was.
_Avoid_: send, key-down

**Echo**:
What the shell writes back for a committed key, drawn in the terminal; the typed character appearing
is the echo, not the key press.
_Avoid_: local echo (the app never draws a character before the shell sends it)

**Layer**, **open layer**:
Launcher UI that opens over a page and closes again: the app drawer, the command palette, a sheet,
help, the widget editor. While a layer is open it takes Back and the keys first, over the
**display window** as over a terminal window; what it does not take reaches the page below.
_Avoid_: overlay (a **keyboard mode** value), popup, modal
_ADR 0028 (accepted, not yet built): open layers live in the sheets **window layer**. Do not call a window layer plain "layer"._

**Linux app**:
An app installed in the prefix or in a `proot-distro` container, read from its desktop file and
listed in the drawer under Linux Apps beside the Android apps. Under **X11 Display** a tap runs it on the
**display**, opening a display window if none is up; under **Wayland Display** it opens a **Linux
window**. One marked `Terminal=true` opens a new terminal **window** under either. A **desktop**,
the **Terminal** entry and the Display entry are listed with them.
_Avoid_: X11 app (some run in a terminal), desktop entry (the file, not the app)

**Desktop**:
A whole Linux desktop the user installs and opens as one thing: XFCE, LXQt, MATE, Plasma, sway,
labwc. It is listed in the drawer with the **Linux apps**, and the apps opened inside it stay
inside it. Under **X11 Display** it takes the **display** for as long as it runs; under **Wayland
Display** it is one **Linux window**. A desktop made for X11 can open under either; one made for
Wayland opens only under Wayland Display. Decided 2026-11-26.
_Avoid_: display (that is X11 Display or Wayland Display), session (a terminal's), desktop
environment (too long for a row, and wrong for sway and labwc), DE, window manager (in copy)

**Linux window**:
One app window shown as its own **window** in the **Terminal**'s row under **Wayland Display**,
beside terminal windows: the window dress, a window chip with the app's name and icon, and a **rim
tab**. An app opens full screen in a new Linux window after the current one; the user **carries** it
into a split or a **Float** on purpose. A dialog with a parent is drawn over its parent's window. The
**border drag** stops at its edge, as on the display window. Decided 2026-11-24; until it is built,
Wayland Display shows Linux windows as tabs on their own screen.
_Avoid_: app window (confusable with Android apps), Wayland window, X11 window

**Managed wallpaper**:
A wallpaper set through the launcher's own picker, of which the launcher keeps its own copy.
Only a managed wallpaper can move with parallax; a wallpaper set anywhere else stays still.
_Avoid_: custom wallpaper, in-app wallpaper

**Depth effects**:
What the user sees, and what the switch is called, in the Wallpaper card of **edit mode** (ADR 0052):
the wallpaper made into a **Layered photo**. The switch works on any managed photo, because the
launcher keeps the original of the current one. Once made, the card holds In front (depth-cut
photos), Clock behind the subject, Move with the phone and Also on the lock screen. While Depth
effects is selected, taps on the live picture choose the **subject mask** until the user steps out
with the bar or Done. Changes preview on the live screen and are set on Done, one Undo step each.
_Avoid_: Layered photo (in anything a user reads), depth wallpaper, 3D wallpaper

**Layered photo**:
The name in code (`LayeredMaker`, `LayeredPhotoWallpaper`) and the old name of **Depth effects**: a
**managed wallpaper** made from one photo and held as a background, an optional **wallpaper
clock** and the subject in front. It is made on purpose, from the Depth effects switch (ADR 0052,
which replaced the Layered button of the wallpaper picker; ADR 0044, spec #464).
_Avoid_: depth wallpaper, depth photo (Depth is a glass setting), 3D wallpaper

**Subject mask**:
The part of a **Layered photo** that stands in front of the **wallpaper clock**: found by the
phone, then added to or taken from by the user's taps, or on a smaller phone the near part of the
picture. One mask per photo, however it was arrived at.
_Avoid_: cut-out, foreground, segmentation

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

**Slide depth**:
The subject of a **Layered photo** travelling a little further than its background while the
pages slide. Always on; it adds to **parallax** and stops when the pages stop.
_Avoid_: layer parallax, depth parallax

**Minimal mode**:
A second saved **Terminal** layout, and nothing more. It starts with only each window's content, so
by default the bars, the A–Z index, the extra keys and the keyboard go away, and it changes no
behaviour. It is one mode for every window, turned on and off only from the corner tab's minimal
button or the command palette's Minimal action, and stays on until turned off. Home ignores it:
Home wears the normal shared layout (or its **Home layout**) whatever minimal says (decided
2026-10-21, after a day of Minimal on both halves left Home with no way out). The Layout editor opened while it
is on edits the **minimal layout**. Full behaviour in
`project-docs/reference/launcher/gestures-and-style.md`.
_Avoid_: full screen, focus mode, zen mode, zen view
_Tiling desktop (decided 2026-11-27, not built): retires; full screen hides the bar for one window, and Settings keeps only the choice of using Terl as a home screen or as a terminal._

**Notice**:
The one transient message in the app, on a pill centred at the top of the screen, inside the
terminal's rim while a terminal is on screen. Replaces stock toasts.
_Avoid_: toast, pill (that is the dictation card), banner, chip
_Tiling desktop (decided 2026-11-27, not built): Terl's own messages are a small glass pill that drops from the top for about two seconds, with Undo when the action can be undone; it never covers the **control bar**._

**Orientation**:
Portrait or landscape. The shared layout has one version per orientation (and per layout variant,
see Minimal mode); appearance is never per orientation. Home's grid has its own columns and rows per
orientation, while its widgets keep one layout (ADR 0020 §13).

**Control bar** (tiling desktop, decided 2026-11-27, built; the code's name for the **Dock**):
The launcher's one bar at the bottom of every place, Home included, riding on the keyboard when it
is up. It holds where you are (the Workspace number and a **mark** per window; slide along them to
change window, tap the place for the **Switcher**, hold for **Overview**), the tools for what is in
front (on Home, the pinned apps), **navigation mode** and search. It replaces the dock, the
launcher's status row and, by default, the extra-keys row; Android's own status bar stays at the top
and keeps the clock and notifications.
Two rows: where you are (the marks) on top, the tools (Home's pinned apps) below; one row while
typing, and always under the Terminal launcher mode. In landscape it is a rail down one side.
The word on screen and in the docs is **Dock** (ADR 0038's name was provisional until #482, decided
2026-12-01): edit mode's chip, card and outline label say Dock, and so does what a screen reader
calls the bar. The code keeps the older identifier (`controlbar/`, `ControlBarView`,
`TerlSurface.CONTROL_BAR`, `terl_settings_heading_…`); a rename is a later cleanup.
_Avoid_: status bar, taskbar, waybar (but not Dock: that is the user-facing name)
_Tiling desktop (decided 2026-11-27, not built): one floating glass card in every place; its Margin can go to 0, which makes it flush with square bottom corners. Superseded 2026-12-05: the Dock card's Form decides the bar's flushness. Docked runs it flush to the screen's sides and bottom, square at rest; Floating keeps Margin's air. Margin still sets the gap round the windows._
_Dock layouts (ADR 0051): what the bar holds is no longer fixed: it shows one of three **Dock layouts** the user arranges, and the extra keys are **Dock buttons** in them, not a row beside it._
_Tiling desktop (decided 2026-11-27, not built): app icons carry a notification dot (no count) here, on Home, in the drawer and in search; holding an icon shows its notifications above it, with quick reply where the app offers one. On phones with three-button navigation the bar sits above Android's buttons._

**Command palette**:
The launcher's one search: apps, Linux apps, Home actions, contacts, sessions and open windows in one ranked list, where a leading `>` keeps only the actions. There is one palette: under Terl it opens inside the **control bar**, whose glass grows upward to hold it; without Terl it stands on its own glass above the dock and the keyboard. Its results are one column of rows with the search line on the card's bottom edge, beside the keyboard, the best match on it and the rest stacked upward (decided 2026-12-08; the search line moved from the top edge 2026-12-09); with nothing typed the rows are the most-used ones, under the **Glance line**: **Glance**'s reading on one line (date and weather at the start, the one item at the end), which a hold offers to hide (`GlanceReading`, the one reading the widget and the line share). Its rows follow the place in front: terminal actions only with a terminal window in front, Home's rows (Add widget) only on Home. `bar.search` and `app.command_palette` are two ids for it. In code `TerminalCommandPaletteController` (one presentation; the older terminal and Home presentations and their keycap strip were removed 2026-12-02).
_Avoid_: command dock, search sheet, launcher search, keycap strip

**App deck** (control bar refinement, decided 2026-11-29, not built):
The inset glass plane in the **control bar** on Home that holds the pinned apps, with their reflections on it.
_Avoid_: dock, apps row, tray

**App page** (control bar refinement, decided 2026-11-29, not built):
One screenful of the **app deck**'s pinned apps; a sideways swipe on the deck flips app pages, shown by a rail under it, apart from the **Home page** in front.
_Avoid_: dock page, Home page (a different thing)

**Dock layout** (decided 2026-12-03, ADR 0051):
One of the three arrangements of the **Dock**: Home, Terminal, and Linux apps (the Display and full
desktops included). The Dock shows the layout of the window in front; on a **Home page** it is
always Home's, a floating terminal included. Terminal and Linux apps ship linked as one arrangement
and can be split. A layout is rows on a grid of cells; each row says when it shows (always,
keyboard down, typing) and whether it stays on every page, and holds **Dock buttons** and blocks
(the pinned apps, the A–Z strip, the place chip, the readings). At most four rows
show with the keyboard down and three while typing. Every part can be moved, resized or removed, an
empty Dock included, and the Dock never rearranges itself. What ships equals the Dock before the
decision.
_Avoid_: Home layout (the Layout editor's, a different thing), Dock design (v1's variants), profile,
mode, key set, target

**Dock button** (decided 2026-12-03, ADR 0051):
One cell or more of a **Dock layout** that does one thing on a tap: sends a key or a combination,
arms a modifier, types text (a command is text plus Enter into the window in front), runs a launcher
action, opens an app, or opens the text field (one line typed with the phone's own keyboard). A key
keeps Termux's gestures: a swipe up for its second key, hold to repeat or to lock. Buttons can
stand on a **group**'s plate. Under Terl this is what an extra key is.
_Avoid_: extra key (v1's strip), Dock item (v1's launcher actions in the apps row), tool (the
action kind only), tile, macro (say a Text button)

**Dock editor** (retired 2026-12-05, ADR 0052):
No longer a screen of its own: the three **Dock layouts** are arranged in **edit mode** on the live
Dock, the way widgets are. The layout edited is the one of the page in front; the Terminal to Linux
apps link stands in the head of the Dock card's **Layout tab**. Settings > Dock layout opens the
Dock card on that tab, and that is still the way back for anything a user removed.
_Avoid_: Dock editor (as a place), extra-keys editor, key editor, Layout editor (a different thing)

**Group** (ADR 0051 as amended 2026-12-09):
A rectangle of cells of a **Dock layout**, in one row or across rows that show together, drawn as
one plate. It holds nothing itself: what stands in its cells belongs to it, so an item moved off
the plate leaves the group and the plate moved carries all that stands on it. Made with the Layout
tab's Group tool by one drag across cells; taken apart with Ungroup. Groups do not overlap. A
layout saved with a pill reads as a one-row group. Code: `DockGroup`, `DockTrim`.
_Avoid_: pill (the old one-row drawing; also the dictation pill and the Home pill), cluster

**Divider** (ADR 0051 as amended 2026-12-09):
A short rule on the line between two cells of a **Dock layout**'s row, placed with the Layout
tab's Divider tool and taken away by a tap with the tool on. It takes no cell. Code: `DockDivider`.
_Avoid_: separator, pane divider (the border between two panes is another thing)

**Status item** (ADR 0051 and 0052 as amended 2026-12-09):
One part of status the Dock editor places like a button: the Place chip, the Window marks, CPU,
Memory, GPU, Battery, Weather, Notifications, Text size, Clock and Now playing. Each stands once, in
a cell of the **Dock** or of the **top row**, and is offered in the Layout tab's table while it is
not placed. A reading draws in its own cell and opens the **status popover**; Text size switches
the terminal's text size; a layout saved with the older one-piece Status or readings cluster reads
as items in the same cells. Code: `DockBlock`, `StatusItems`, `StatusItemCells`.
_Avoid_: status block, status piece, reading slot (the older cluster)

**Top row**:
Home's row at the top of the screen, a row of Home's **Dock layout** that holds **status items**
only. It shows there while it holds anything and Home is in front; a Workspace has none. On the
board it is the first row, so an item is dragged between it and the Dock. Replaces the one place
status stood in (Dock, Top or Hidden) and the Status card that set it. Code: `DockRow.Show.TOP`,
`StatusItems.withTopRow`, `TopStatusBar`.
_Avoid_: status bar (Android's own bar, or the legacy terminal strip), top bar, status row

**Status look**:
How the status items draw, one choice in the Layout tab's Grid row: **Classic** (a glyph and its
number) or **Minimal** (a caption over a meter for CPU, Memory and GPU, the weather's glyph and
temperature, a battery that fills). Replaces Calm | Expressive and Glyphs | Values.
_Avoid_: status style, readings look, Calm, Expressive

**Navigation mode** (tiling desktop, decided 2026-11-27, not built):
A mode, entered from the **control bar**, in which windows take no input: one finger slides over the
whole stack of Home and Workspaces as one picture, and a long press on a window picks it up to drop
it in a new place.
Letting go of a slide settles on the nearest window; a tap on a window focuses it and leaves the
mode, as do the mode's button and Back. A picked-up window dropped on another window's side takes
that side, in its centre joins it as a tab, in a gap becomes its own column, and can be carried to
another Workspace.
_Avoid_: pan mode, map mode, overview

**Overview**:
The screen that shows every page of the **wall** as one sideways strip of cards in wall order and
goes to any of them: a tap on a card lands on its page, and the card of the page it was opened
from wears the accent ring. Opened from the status bar's session number or from its mark at the start of the **Marks** line; Back and its ✕ return to
that page. A sheet: it wears **Global**'s glass at the sheets' floor over the wallpaper. Under the
strip, a row of session cards for each **Workspace** that holds several sessions, and a Saved row
for saved sessions. It replaced the sessions manager and Edit pages (#360). Spec: `project-docs/active/overview-2026-11-24.md`.
Code: `com.termux.app.overview`.
_Avoid_: page overview, Edit pages, sessions manager, sessions drawer, sessions panel, recents, switcher (the **Switcher** is the four-arrow button's thumb switcher)
_Tiling desktop (decided 2026-11-27, not built): Overview shows the stack, one row each for Home and every **Workspace**, a small card per window; a card dragged to another row moves the window there, onto another card makes them tabs. Opened by holding the **control bar**._
_Tiling desktop (decided 2026-11-27, not built): saved Workspaces are managed only here: a Workspace's menu has Save; the Saved row lists them, a tap loads one, a hold offers Rename, Delete and Open at start. Settings has nothing for them._

**Page**:
One full-screen stop on the **wall**: a **Home page** or a **window**, each with a **page kind**, a **side**, a **rest** and its own **front** and **back** handling. Appearance is one look for
every page. One layout dresses both halves, minimal only for windows; a Home page wears its own
only when Home holds a **Home layout**.
_Avoid_: place (the retired word for Home, Terminal and Display as three pages), screen, tab
_ADR 0015 (proposed): a page is a Home page, the Terminal page or a Display page, and each follows **Global** or detaches its own look values._
_ADR 0030 (accepted, not yet built): every Home page and every window (terminal, display, Assistant) is a page of one contract and names its **side**; a window is a page of the Terminal._

**Page bar**:
The glass pill above the dock on Home: one glyph per page in the wall's order (a stacked glyph with
a count where neighbouring pages of one kind fold), the current page in the accent, and the dock's
page capsules under it. Tap a glyph, or slide along it and let go; the glyph under the finger rides
in a round bubble with the page's name. The page switcher key pops the same bar up for one use.
Under the **Marks** look the pill is fitted to its marks and shows no bubble.
Spec: `project-docs/active/page-glyph-switcher-2026-11-16.md` ("Page bar"). Code:
`com.termux.app.wall.pageswitch` (`PageBar*`).
_Avoid_: glyph row, page panel, dots, ticks (the retired versions), scrubber

**Marks**:
The second look for the pages, chosen under Status bar › Page bar (Glyphs or Marks; a new install
wears Marks, an existing one keeps Glyphs). Each page is a plain mark: Home a dot (only Home is a
dot), a Terminal window a rounded square with its number cut out, a Display a screen, the Assistant a
spark, **Overview** two cards at the line's start. A Linux app wears its own icon in its own colours,
and a window running a full-screen program wears that program's glyph. The current page's mark is in the accent, and a Linux app's icon is at full strength while the others are dimmed; a window that wants you gets a small burst. In the status bar the
**Marks line** stands where the window chips were, packed at the row's start or down a side edge's
column, on the Terminal's pages; on Home the **page bar** wears the look as a small pill above the
dock. A tap on a mark goes to its page; a touch zooms the marks at once and the finger slides to a
page, whose **title** shows at the row's end. Spec:
`project-docs/active/status-row-and-marks-2026-11-23.md`. Code: `PageBarLook`, `PageMarkShapes`,
`MarksLook`, `MarksRowLayout`, `MarksTouchLayout`, `MarksTouch`, `MarksZoomPlan` in
`com.termux.app.wall.pageswitch`; `MarksLineView`, `MarksZoomView` in `com.termux.app.statusbar`.
_Avoid_: dots, ticks, glyph row (the page bar's own **Glyphs** look)

**Title** (of a mark):
The name of the page under the finger, shown at the right end of the status bar while the finger
slides along the **Marks line**; the readings give it their place. It replaced the Marks line's
bubble (2026-11-26). A bar down a side edge shows none, and Home's pill shows it in Home's status bar
when that bar is shown.
_Avoid_: readout, chip, label, bubble (the round bubble is the **page bar**'s, under Glyphs)

**Page switcher**:
The page switcher key: an optional key on the extra-keys bar whose cap shows the current page's
glyph; it pops up the **page bar**.
_Avoid_: dot, picker, places dock (the retired space-bar version), nav button, floating button

**Pane**:
One terminal view inside a split. Panes have corner tabs but no appearance of their own. A split is resized by dragging the divider, the gap between its panes, and a corner hold only shows the pane's buttons.
Their border is the shared rim; only the focused pane of a split wears the active colour, and a pane
asking for the user (bell, blocked agent, progress error) glows in the attention colour until focused.
Under the Floating **Style** each pane of a split is its own card with Margin's air between; under
Docked each pane is its own rounded insert, with Margin's gutter of frame glass between them.
_Tiling desktop (decided 2026-11-27, not built): the word retires; every shell is a **window** of its own, and a split is windows side by side in a **Workspace**._
_Action set (ADR 0054, 2026-12-08): Pane is the word under Terl too: one shell or Linux app (the code's `TilingWindow`, the tile). Action ids say `pane.*`._

**Parallax**:
The wallpaper panning by a fraction of the distance while the pages slide sideways, with the
glass on every surface staying aligned to the wallpaper behind it. Edit mode's Wallpaper card
labels its switch "Parallax".
_Avoid_: wallpaper scroll, wall motion, Drift

**Home view**:
The screen-sized part of a **managed wallpaper** that Home page 1 shows at rest, and that the lock
screen shows. The user frames it in the wallpaper picker; every other page's view is measured
from it, to its right and, for the AI page, to its left. Decided 2026-11-29 (ADR 0047), not built.
_Avoid_: crop, safe area, focus area

**Quick reply** (tiling desktop, 2026-11-29):
A card opened by a swipe up that starts on a pinned app icon showing a notification dot on the
**control bar** (a swipe up from anywhere else on the bar does not open it): that app's newest
notification that takes a typed reply, with its app icon, sender, conversation title, last few
lines and the reply field, typed with the launcher's own keyboard. Sideways moves to the next or
previous conversation, Send replies and closes; Back, a tap outside or a swipe down closes with no
change. A sheet.
_Avoid_: reply popup, notification card (the held icon's slab)
_Dock layouts (decided 2026-12-03, ADR 0051, not built): a swipe up anywhere on the bar no longer opens it; it opens from a swipe up on an app icon that shows a notification._

**Reach**:
The picture a **managed wallpaper** keeps beyond its **home view**, on any of the four sides: the
room **parallax** travels into, and for a **Layered photo** the little extra its layers need. A side
with no reach does not move that way. Decided 2026-11-29 (ADR 0047), not built.
_Avoid_: overscan, bleed, margin (margin is the layers' share of the reach)

**Framing**:
Placing a picture under the wallpaper picker's dotted overlay: the centre cell is the **home view**
and the lines run out as far as the **reach** goes on each side. One step for Photo, Layered photo,
Video and a photo under a Shader. Decided 2026-11-29 (ADR 0047), not built.
_Avoid_: cropping (nothing the user sees is cut to the screen; the picture keeps its reach)

**Pinned notification**:
A notification held as a card in the status bar's widget slot, beside the clock, because it matched
one of the user's rules. Settings calls the rules "Essential notifications"; in code a rule is an
`EssentialNotificationRule` (package and/or keywords, whether dismissing also clears the
notification, and whether it is on at all) and a card is a `PinnedNotification`. Messages from one
conversation fold into one card with a count. Tap opens it, a sideways swipe dismisses it with a
4 s undo, and a long press shows the whole message with Open, Dismiss and Mute this rule. See
`project-docs/reference/launcher/pinned-notification-SPEC.md`.
_Avoid_: essential notification (that is the rule, not the card), heads-up, pin (alone)

**Read-out**:
A fleeting **notice** naming what a key just did or something still under way, such as a pane's
size in cells during a resize drag. A new label swaps its words in place, and any real notice
displaces it.
_Avoid_: size banner, resize overlay, hint

**Rim tab**:
Retired. The small glass tab that used to sit on a **Linux window**'s rim is gone, with the band it
stood in above the app's pixels. Its Close, Minimise, Move (**carry**) and Scale are controls on the
window's mark (hold the mark: Minimise, Maximise, Move, Scale, Close) and, for a Linux window that is
a pane of a split, on the pane's **corner tab**. An app asking for its window menu opens those
controls.
_Avoid_: corner tab (that is the terminal window's), handle, pill

**Rest**:
What a **page** asks of the chrome while it is in front and still: whether the keyboard is up, whose extra keys show, whether its text fields type with the phone's keyboard, what the bars show and the look it wears.
_Avoid_: resting state, chrome plan

**Scene**:
The pure answer to everything a stack shows on one frame, from a crossing's two ends and how far it has gone; a renderer is the only code that writes it to the views.
_Avoid_: pose table, layout pass

**Saved sessions**:
A named set of sessions, windows, splits and working directories kept under `~/.termux/workspaces/`
and loaded back as new shells. Overview's Saved row lists them; a card's Save adds one.
_Avoid_: workspace, saved workspace, durable workspace (the files and `launcherctl` keep the old
name; prose and Overview do not)
_Tiling desktop (decided 2026-11-27, not built): sessions retire; a saved set is a saved **Workspace** (its windows, layout and working directories; Linux apps open again)._

**Session**, **window**:
The terminal's own layers: a session holds windows, and a window holds a tree of **panes**. A window
is also the unit the **Terminal** pages between: a terminal window (its split tree) or a **display
window**. New windows (Ctrl+Alt+C, a Terminal=true Linux app, Terminal from Home) land right after
the current one. Each pane runs its own shell, which is a `TerminalSession` in code; that is the
code's word for a pane's shell, not for a session. See `project-docs/reference/terminal/split-panes.md`.
_Avoid_: tab (for a window), terminal (for a pane), column (Niri's word; in prose say window)
_Tiling desktop (decided 2026-11-27, not built): a **window** is one shell or one Linux app, the same kind of tile either way, and windows belong to a **Workspace**, not to a session. When a dwindle split would leave a window too small to use, the new window joins the window in focus as a tab._
_Tiling desktop (decided 2026-11-27, not built): a window carries no title bar or handle, only its name in a very thin strip along its top edge that answers no touch; its actions (float, full screen, move to a Workspace, tab, stack, close) are on its **mark** in the bar, held. Dragging the mark moves the window. A window opens from the bar's search into the current Workspace, after the window in focus._
_Action set (ADR 0054, 2026-12-08): the multiplexer has three words, **Workspace**, **Window** and **Pane**. Session is no user word; a Terl window is a bay, and what the lines above call a Terl window is a pane._

**Side**:
Home or the Terminal: the two halves of the **wall** seen from the seam. A side owns the rows its pages share (Home: the apps row, the A–Z row, the search field and Home's own extra-keys bar; the Terminal: the extra keys, the minimal-layout tab and the **window chips**) and travels with them across a crossing. Every **page** names its side.
_Avoid_: half (the pre-0030 word), place, "its page" for a shared row
_ADR 0030 (accepted, not yet built): the app as built still lays rows out per page and swaps them at the landing._

**Top stack**:
The top of the window seen as one stack, like the bottom one: the status bar's glass (the strip behind the system bar and the bar's own card) is one slab both ends of a crossing share. It stays put and blends its look, frost and ink from the leaving page to the arriving one on the crossing's curve; the clock and readings stand on it; the **window chips** are the Terminal's and slide across it with the Terminal, so on Home they rest out of sight. A bar only one end shows still rides with its page. The bar edge setting puts the same stack at the top or the bottom. In code `TopStackScene` (pure) and `TopStackRenderer` (its one writer), ADR 0030 section 6.
_Avoid_: top band (the pre-#267 name for the strip and bar's glass), wallpaper twin (the bars draw their own frost now)

**Side lane**:
The part of the **bottom stack** that only one **side** uses: a row only Home's layout has stands in Home's lane and a row only the Terminal's has in the Terminal's, while a row both show in the same place belongs to the shared stack.
_Avoid_: half row, per-side row

**Start in**:
The one setting that says where a cold start and a home press land: Home (the default), the
Terminal, which opens one fresh shell window (a home press goes to its first window), or Display, the **display window**, which holds only while the
display starts with the launcher (choosing it turns that on; turning it off falls back to the
Terminal when a terminal window is open, else Home). It is also what the page overview's home
button sets: a Home page, the first terminal window or the display window. It replaces the usage
mode's Terminal alone. Under **Use as** Terminal only it offers Terminal and Display, and a stored
Home reads as the Terminal.
Under Terl (ADR 0051) it has two values, Home (the default) and **Workspace** (`home.start_in`,
policy in `HomePlacePolicy`), kept under the same key; a stored Display or Assistant reads as Home.
The Home button goes to what is set, like any launcher's home: Home is the Home page (from another
app, the place left); Workspace is Workspace 1 (the first Workspace, never the **Display place**) from anywhere, another app and the Home page
included, and pressed there it stays, so the Home page is one more page to visit. A cold start
lands there too (Home opens where the desktop was left). Under **Use as** Terminal only it is not
offered and Workspace 1 is home.
Under Terl it is chosen only in **Overview** (2026-12-10): "Set as home" on a Home page's card (that
page becomes the **home page**, Start in Home) or on Workspace 1's (Start in Workspace); no Settings
row offers it.
_Avoid_: default place, start page, usage mode
_ADR 0015 (proposed): retires into the **home page**._

**Use as**:
Home screen (the default) or Terminal only, asked on the welcome sheet's first page and kept in
Settings › General › Launcher beside **Start in** (`use_as`, policy in `UseAs`). Terminal only takes
the Home page off the wall, hides Home's settings, drops Home from Start in and removes the Home
card and both Match rows; the home press lands on the Terminal. Whether the app is the phone's
home app is a separate choice.
_Avoid_: usage mode, launcher mode, terminal alone
_ADR 0015 (proposed): retires as a setting; the welcome sheet's choice only seeds the wall._

**Search field**:
The field under the dock's apps row that opens the command palette, there when the layout turns it
on, with any **Dock design**. It was once a design of its own, Prompt line (until 2026-10-21).
_Avoid_: Prompt line, Ask, omnibar, search bar

**Status popover**:
What a tap on the bar's status group (the CPU, RAM and battery glyphs and the weather) opens: one
popover on the **Physical surface** with a tab per glyph, opening on the glyph tapped. Each tab
shows two large readings, a line of the last minute (the weather's: the hours ahead) and a few
facts; a reading the phone does not share is a dash that says so aloud. It opens away from the bar
(up from a dock at the bottom, down from a bar at the top), never over the keyboard, and closes on
an outside tap or Back. It reads the status group's own sources, which stop when neither is on
screen. In code `ReadingCardView` (which it replaced, #494), `StatusPopoverPage`,
`StatusPopoverPlacement`.
_Avoid_: telemetry popover, reading card, stats card (the v1 status bar's own card)

**Status swipe**:
The keyboard swipe's mirror on the top border: down unfolds the status bar, up folds it, on Home as
in the Terminal. It is there only while the status bar stands along the top and can unfold. The bar has these two forms only (a
third, the capsule, was tried in phase two and removed). A press in Android's own strip at
the top of the screen is never taken, so the notification shade still pulls down. Full behaviour in
`project-docs/reference/launcher/gestures-and-style.md`.
_Avoid_: status bar swipe (the retired page swipe on the bar), pull-down

**Style**:
How the chrome is shaped as a whole: **Docked** or **Floating**. In Floating each piece is a rounded
card with air around it. In Docked the bars join flush into one frame of glass, and the pane is a
rounded insert over it; under a **Beads** dock the frame ends above the beads, which float on the
background as they do in Floating, with no glass under the gesture pill. Corners and Margin mean the same in both: the radius, and the air or the
gutter of glass around the pane. One Style holds for both orientations and the minimal layout. It
never changes a floating or split keyboard's own shape.
Full behaviour in `project-docs/reference/launcher/gestures-and-style.md`.
_Avoid_: surface mode, dock style (it is no longer the dock's alone),
capsule, rounded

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
_Tiling desktop (decided 2026-11-27, not built): the surfaces are the **control bar**, the keyboard, **windows** (every kind wears one card), the sheets (search, the drawer, the Workspace list, Overview, menus, notices) and the Home widgets; the status bar and the dock retire._

**Switcher** (tiling desktop, decided 2026-11-29, reworked the same day as a thumb switcher):
Worked from the **control bar**'s four-arrow (navigation-mode) button. A tap still toggles navigation
mode; a quick flick moves the focus one pane its way (on Home, sideways turns its pages) with a tick and a
hint that fades; a hold opens **Overview**, as a hold anywhere on the bar does. A tap on the place
badge opens the navigator's map (#495): the places run up and down as pills (Home, each **Workspace**, New), each with its glyph and
name, the picked one larger with an accent outline; Home's row holds its pages left and right, the
**AI page** (the Assistant) always left of Home 1 and never a place of its own; the picked
Workspace's row holds its windows, drawn as the bar's window pips draw them, the showing one in the
accent. Every pill stands on the physical surface. A tap on a pill or a stop goes, Back cancels; a mark
dragged up carries its window to a place on the same map. It replaced the Workspace list. Spec:
`project-docs/active/terl-switcher-auto-trackpad-2026-11-29.md`. Code: `controlbar/Switcher*`
(`SwitcherMap` lays the map out).
_Workspace navigation (decided 2026-12-09; the flick is built and the joystick is gone, its hold opening today's Overview; the rest is not): the map retires too. A hold raises **Overview** in the command palette's frame, one row per Workspace with every window drawn small across it; a slide picks a Workspace, lifting goes, and the + row is the only way to make a Workspace._
_Avoid_: Workspace list (the retired sheet), page switcher (the extra-keys key), recents, Overview (the held-bar screen)

**Swipe on the Dock to move** (2026-12-05, setting `gestures.dock_swipe`, on by default since 2026-12-09, under Settings › Gestures):
With it on, a swipe that starts on the **Dock** anywhere but its apps row steps one place or window
that way, as a flick on the **Switcher**'s four-arrow button does. A key
with a secondary action keeps its swipe-up for it, and Search keeps its A-Z slide; every other swipe
from a key navigates. The apps row keeps quick reply and page flips, and so do the gaps between its icons and its empty cells; a Dock that turns pages keeps
its sideways swipe for turning them. Code: `controlbar/DockSwipePolicy` decides, `ControlBarView` applies.
_Workspace navigation (decided 2026-12-09, `project-docs/active/workspace-navigation-2026-12-09.md`): a flick, here or on the four-arrow button, moves the focus one **pane** that way by the keys' own rule (`Switcher.Host.stepFocus`, the desktop's `moveFocus`): on to the next window, and past the Workspace's edge to the next place along the Workspaces' line. It never opens a Workspace._

**Bay** (tiling desktop, decided 2026-11-30, built on feat/tiling-wall):
One phone-sized group of **windows** inside a **Workspace**. A Workspace is a row of bays and the
phone rests on exactly one. A new window from the keys splits the focused one along its longer side
until the bay holds three (four in a bay wider than tall); the next opens a full-screen bay to the
right, as leader+Shift+Return always does (ADR 0050). With the Workspace's **Auto tile** off every
new window is a bay of its own. Windows pushed aside by a resize stay inside their own bay. Spec:
`project-docs/active/tiling-wall-2026-11-30.md`, `project-docs/active/terl-tiling-rework-2026-12-02.md`.
_Avoid_: screen (the phone's display), group (that is a **Tab group**), frame, column
_Action set (ADR 0054, 2026-12-08): in user words a bay is a **Window**, and action ids say `window.*`; bay stays the code's word (`Bays`, `BayPlacement`)._

**Row swipe** (tiling desktop, decided 2026-12-02, ADR 0050 §5):
A clearly sideways swipe on a terminal **window**'s text in a **Workspace**: the row moves one **bay**
that way and the window focused last in the bay that lands takes focus (finger left, the bay to the
right). Clearly sideways is the **body swipe**'s rule (1.5 times as far across as up or down at the
touch slop); it steps on a lift past 64 dp or a flick of 400 dp/s the way it travelled. Nothing past
the first or last bay. The terminal keeps taps, the long press, vertical scrolls, pinches, and every
drag while it is selecting text, a program tracks the mouse or asked for touch reports, or mouse mode
is on. Terminals only: a Linux app's window, the Display and a **Float** keep their own swipes and use
the **border hold**. A screen reader gets Next window and Previous window on the terminal instead.
Code: `RowSwipePolicy`, `Bays.bayStep`.
_Avoid_: body swipe (v1's wall paging), page swipe

**Auto tile** (tiling desktop, ADR 0050):
A **Workspace**'s switch, on by default and kept with it: on, a new window splits the focused one
(see **Bay**); off, every new window opens as a full-screen bay to the right and the user arranges
by hand. leader+T flips it for the Workspace in front. Code: `BayPlacement`, `TilingDesktop.setAutoTile`.
_Avoid_: auto layout, dwindle (the retired layout), tiling mode

**Window pill** (tiling desktop, decided 2026-11-30; moved into the **titlebar** 2026-12-02):
The short capsule at the right end of a **window**'s **titlebar**, in the focus colour on the
focused window. Dragging it picks the window up at once (a **tab group** whole); a tap grows it into
four floating glass buttons: minimise, maximise, float and close. It no longer opens the
**window card**. Spec: `project-docs/active/terl-title-bar-2026-12-02.md`.
_Avoid_: header, tab strip, grip, pill (alone)

**Window card** (tiling desktop, #496):
What a hold on the window's mark in the bar opens (a tap on the **window pill** did until 2026-12-02): a raised physical
surface with the window's name, Rename and a round Close; four state tiles, Tiled, Maximised,
Floating and Full screen, the window's own lit with the accent; Split beside, Split below, Minimise
and Pin to all; and Send to, a chip per **Workspace** (the window's own dimmed), Home, and New.
Close asks first when the window's shell is running a program. Sizes (a third, a half, two thirds)
are the gaps' handles and the width keys; tabbing and stacking are the pill's drag.
_Avoid_: window menu, chevron menu, context menu

**Window pip** (tiling desktop, #486; moved into the **Workspaces capsule** 2026-12-02):
A Workspace's mark for one **window** in the control bar: a round pip on the front Workspace's lit
plate in the **Workspaces capsule**, after its number. At most four pips show; the other windows
read as "+n" after them (with a state mark when one of them wears one), and the four slide only as
far as keeps the focused window's pip in view. A pip draws the whole tiling small, its own window's
tile filled and the others as faint outlines; a window alone in the tiling, or one with no tile
(minimised, floating), wears its app glyph. Past four tiles the outlines drop and the pip draws the
tiling's frame with its own tile at its place. The focused window's pip is filled with the accent.
A tap focuses the window; a hold opens its menu and carries it. Code: `WindowPips`, `TileMiniature`,
`WindowPipDrawer` in `com.termux.app.controlbar`.
_Avoid_: miniature (the bays drawn in their real shape, which pips replaced), dot, chip, pill (alone)

**Workspaces capsule** (tiling desktop, decided and built 2026-12-02, spec
`project-docs/active/terl-tiling-rework-2026-12-02.md` decision 6):
The control bar's first capsule on a Workspace: every Workspace that exists, in number order. The one
in front stands expanded on a lit glass plate: its number, then its **window pips**. Every other
Workspace is its number alone, with a state mark when any of its windows wears one; a tap goes
there. A tap on the front's number opens the **Switcher**, a hold its menu. Its corners are
concentric with the bar's (the bar's radius less the room between them), and the plate's with the
capsule's. Numbers furthest from the front drop out first when the row is short. There is no pip
row of its own. Code: `WorkspaceCapsule` (pure), `WorkspaceCapsuleDrawer` in
`com.termux.app.controlbar`.
_Avoid_: place badge, chip, Workspace pill, pip track

**Window state mark** (tiling desktop, #488):
What a **window** whose program signalled a state wears wherever it is shown: a badge at its frame's
top right, after its name on a **folded tab**, and on its **window pip**. Needs attention is a bell on
amber (a solid amber dot on the pip); finished is a tick on green (a green ring on the pip). Needs
attention is any cause the pane's rim glows for (the bell and the messages that ring it, a blocked
agent, a progress error, a Linux app's urgency, a command stopped on a question); finished is a
program reporting done or a command going quiet after a stretch of work while unseen. Focusing the
window clears both. Code: `WindowStateMark`, `PaneAttention` (`com.termux.app.terminal`),
`WindowMarkLook`, `WindowMarkPainter` (`com.termux.app.tiling`).
_Avoid_: badge (alone), dot, notification, status

**Keyboard handle** (tiling desktop; replaced the keyboard pill 2026-12-03):
On a **Workspace**, a short glass bar at the top centre of the launcher keyboard's own glass, in a
thin band above its keys. A press lights it in the accent; a tap hides the keyboard, a drag moves
the keyboard with the finger and settles it up or down. Only a touch that starts on the handle is
the handle's; the top row's keys keep theirs. Not on Home, nor on a floating keyboard. Code:
`KeyboardHandle`, `KeyboardGrip` (`com.termux.app.controlbar`).
_Avoid_: keyboard pill (the retired pill above the keyboard), grabber (the Terminal's), pill (alone)

**Peek card** (tiling desktop, 2026-12-03):
With the keyboard down on a **Workspace**, the keyboard's top border peeking from the screen's
bottom, above Android's home gesture: the keyboard's glass with the same **keyboard handle** in the
middle. A tap shows the keyboard, a pull up brings it out under the finger; as the keyboard rises the
card rides on its top, so the two are one surface. The control bar stands on it. Code:
`KeyboardPeekView`.
_Avoid_: keyboard pill, drawer, tab

**Kept down** (retired 2026-12-03):
The old lock that stopped terminal taps raising a keyboard put away by the **keyboard handle**. The
keyboard model replaced it (`project-docs/active/keyboard-model-2026-12-03.md`): whoever raised the
keyboard lowers it, and a keyboard you put away is away for now, so a terminal tap brings it back.
Code: `KeyboardOwner`.
_Avoid_: hold (that is the system-IME Hold), locked, dismissed

**Folded tabs** (tiling desktop, #487; moved into the bar 2026-12-02, spec decision 7):
With Settings › Workspace › Fold windows into tabs on, the tabs that stand in the
control bar's row while the keyboard is up, in place of the bar's parts: while folded the tabs are
the whole bar, and the **Workspaces capsule** and the tools return when the keyboard goes down. Each
tab is a capsule of the bar's glass: the focused **window** takes the room and every other window of
the Workspace is one tab, "number · name", numbered by its place, at least 48dp long. When they do
not fit, the tabs around the focused window show and one "+n" cell opens the Switcher. A tap swaps
that window in; closing the keyboard puts every window back as it was. There is no row of its own above the bar. On is the default; off folds nothing and
shortens every window to end above the keyboard instead. Code: `KeyboardFold` (`com.termux.app.tiling`), `FoldTabs`,
`FoldTabDrawer` (`com.termux.app.controlbar`).
_Avoid_: tab group (windows sharing one tile), tab strip, minimised

**Landing frame** (tiling desktop, decided 2026-12-07):
The one filled frame shown while a **window** is carried: where the window will be if the finger
lets go now, with the new edges of the windows that give way. On another window's centre or a tab
row it is a tab shape; where nothing can land it sits on the window's own slot. It glides between
landing places. Spec: `project-docs/active/landing-frame-2026-12-07.md`.
_Avoid_: drop zone, lit zone, ghost, drop preview

**Tab group** (tiling desktop, decided 2026-11-29, built in wave 1):
Several **windows** sharing one tile in **Auto**'s row, one shown at a time, its tabs on the left of the
**titlebar** (icon and short name per tab, the shown one lit). Made by dropping a window on another's centre;
a tab is reordered by dragging it along the row and leaves by being dragged out or by leader+G. Tabs
switch by a tap or a swipe along the row, and by leader+Up/Down; a tap on the shown tab offers its Close. Spec: `project-docs/active/terl-switcher-auto-trackpad-2026-11-29.md`.
_Avoid_: tabbed tile (Dwindle's word), stack (windows top over bottom in a column), tabs (for the group)

**Terminal entry**:
The launcher's own app entry, pinned to the dock at migration and listed in the drawer: a tap goes
to the **Terminal** at the window you left, opening one if there is none; a long press opens a new
**Home float** on the page you are on, as Home's long-press Terminal item does.
_Avoid_: terminal icon (in prose), Create Pane, Open Workspace

**Terminal engine**:
What reads a pane's output and keeps its screen and history: **Standard** (the Java core Termux
has always had) or **Fast** (libghostty-vt, Ghostty's terminal library, about 20 times quicker at
reading heavy output). Chosen on Settings › Terminal › Clipboard & compatibility for panes opened after the
change; offered only in builds that carry the library. A native crash with a Fast pane open turns
Fast off for new panes until the app is updated. In code a `TerminalContent` behind
`TerminalSession.chooseEngine` (ADR 0026); `debug.tl.terminal_core` overrides it for testing.
_Avoid_: core (in prose), backend, Ghostty mode, renderer (drawing is the same for both)

**Titlebar**:
Under Terl (2026-12-02): the 18 dp glass bar flush with every **window**'s top edge (or bottom, a
choice on edit mode's Workspace card) on terminals, Linux app windows, Floats and Home floats, never
on a terminal widget: the name or a **tab group**'s tabs on the left, the **window pill** on the
right. Spec: `project-docs/active/terl-title-bar-2026-12-02.md`.
Before Terl: the translucent glass strip along the top of every floating pane, Home float and the scratchpad:
the drag handle and Minimise, Maximise and Close; Dock is in the menu a long press on the handle
opens. It carries no readings: the status bar shows them on both halves (2026-10-21). It replaces
the floating pane's move corner and pill; resizing stays at the bottom-right corner.
_Avoid_: pill (the retired control; the dictation pill is another thing), header, handle bar

**Wall**:
The one horizontal row the launcher pages along: the **Home pages**, then the **Terminal**. Swiping
past the last Home page reaches the first window, opening a fresh one when the Terminal has none;
dragging back before the first window returns to the last Home page. In code it is still `PaneWallController` and `PaneWallLayout`, and a page is a
`PaneWallPage`. See ADR 0008.
_Avoid_: pane wall (the retired name), pager, strip, carousel, home screen
_ADR 0015 (proposed): the wall is one ordered list of pages of any **page kind**, in any order, arranged in Overview._

**Window chip**:
The status bar's chip for one window, the display window or a **Home float**, the same chips in the
same order on both halves of the wall. #3 Strip's tiles show the same window chips at tile size.
_Avoid_: pill (the dictation control), window pill, run strip entry, float chip

**Window layer**:
One of the six named layers of the launcher's window, back to front: ground (wallpaper, live scene, the X11 surface), pages, chrome, sheets, editor and notices. The layer's number is the only Z between layers; inside a layer the order is child order, and elevation only draws shadows. Not an **open layer**, which lives in the sheets window layer.
_Avoid_: layer (on its own), z-level, overlay
_Built so far: every top-level view stands in a layer's host (ground, chrome, sheets inside the launcher's shell; editor and notices beside it), runtime views join their host through `WindowLayers`, and `bringToFront` is gone. The shell's body holds the pages and, until the stacks move, the chrome laid out against them; elevation orders nothing but the A-Z row and the edge stacks, which the row rebuild (#260) replaces; every other elevation draws a shadow (ADR 0028)._

**Window picture** (tiling desktop, decided 2026-11-29, not built):
A scaled-down still of a **window**, taken when the user leaves it (and for the windows on screen when
the **Switcher** or **Overview** opens), kept in one store with a byte budget (`WindowPictureStore`) and
shown on the window's card inside a border that glows for focus or under the finger. A window with no
picture yet shows its schematic card. Not live. Spec: `project-docs/active/terl-switcher-auto-trackpad-2026-11-29.md`.
_Avoid_: thumbnail, screenshot, live preview, still (a page still is the wall's)

**Workspace Trackpad mode** (tiling desktop, decided 2026-11-29, not built):
A mode of the whole **Workspace**, turned on from the **control bar** or `mouse.toggle` and left the same
way or by Esc (ADR 0046): one cursor drawn over every window, moved by a finger anywhere in the
Workspace; the window under it gets clicks, drags and scrolls (Linux windows as pointer events,
terminals as mouse events), and holding it on a window's top bar picks the window up. The bar, the
keyboard, the border holds and the gaps stay direct touch; Home stays touch. Off when the launcher
starts. Per app, Linux apps choose only Touch or Direct. Spec: `project-docs/active/terl-switcher-auto-trackpad-2026-11-29.md`.
_Avoid_: mouse mode (the retired per-window toggle), touchpad, Trackpad (as a per-app value)

**Terminal**:
The terminal half of the wall, right of Home: the current session's windows, then the display
windows, under the full chrome. It exists while its row has at least one window; closing the last
one returns to Home. A **Home float** is a session window that is not in the row and does not keep
the Terminal alive. A home press on it goes to Home page 1; a home press from another app comes back
to the window that was left. The drawer, the corner tab and the border drag also lead back to Home.
_Avoid_: Workspace (an old name for this half; it is now the page kind), usage mode, Terminal place, terminal environment, saved workspace (that is **Saved
sessions**)

### Pages (ADR 0015, proposed)

These words come from ADR 0015 (the wall is a list of pages), still a draft on 2026-10-27. Until it
is accepted the entries above describe the app as built.

**Page kind**:
What a page is: Home, Terminal, Display or Assistant; the **side** follows from it (Home for Home, the Terminal for the rest). Each kind has its own
default **Dress**: the dock on Home pages; the status bar and extra keys, dock off, on the others.
_Avoid_: page type, place

**home page** (the one set as home):
The one page, of any kind, that a cold start and a home press inside the launcher land on, chosen
in Overview with Set as home. Written lower-case; a **Home page** (capitalised) is the kind. A
home press from another app returns to the page that was left first.
_Avoid_: start page, default page, Start in

**Terminal page**:
The one page (at most one) that holds the sessions: one session's row of windows side by side,
extended sideways by windows (Ctrl+Alt+C) and vertically by sessions (Ctrl+Alt+Shift+C, swapped in
place by Ctrl+Alt+Up/Down). It stays on the wall when its last window closes and starts a shell
when landed on. Named "Terminal" in the UI; the **Workspace** page kind is what it becomes.
_Avoid_: run, shell (that is what a pane runs)

**Workspace** (the page kind):
A page that is one split layout of terminal and Linux app panes, where a window was. Its place on
the wall holds one or more **sessions** (a session is one such layout): the one in front is the
page, the others wait in that Workspace's row in **Overview**, and choosing one swaps it in. Named
"Workspace" in Overview's + card and menus.
_Avoid_: Terminal page (the old kind), window (that is a pane tree inside a session), tab,
saved workspace (that is **Saved sessions**)
_Tiling desktop (decided 2026-11-27, not built): a Workspace is one numbered screen of **windows** (shells and Linux apps alike) arranged by its own layout. Workspaces are stacked one above another, with an empty one always waiting at the end: sideways moves among a Workspace's windows, up and down moves between Workspaces. Every Workspace is laid out by **Auto** (ADR 0045: each window a column the screen's width or half of it, windows stackable within a column, tab groups standing in the row like a column); there is no layout to switch to. A column's width is dragged freely; a double tap on the gap snaps it to the nearest preset._

**Workspace place** (ADR 0052; `workspaces.place`):
Where the **Workspaces** sit against Home: Below Home (the default) or Beside Home. Below, up and
down moves between places and sideways moves among a Workspace's windows. Beside, the stack turns on
its side: the next Workspace is to the right, past Home's last page, and the wallpaper drifts
sideways. A Workspace can also be moved in the **pages view**; the waiting one stays last.
_Avoid_: Workspace axis, orientation (the phone's)

**Display page**:
A page showing the one X display, either unbound (the screen as it is) or bound to a Linux app,
which landing on it raises (and launches). Landing starts the display when it is not running. Any
number; it takes no Floats and no drops.
_Avoid_: display window (the retired row window), X11 page
_Tiling desktop (decided 2026-11-27, not built): the page kind retires; the X11 Display is a **window** like any other (usually full screen in a Workspace of its own). The Assistant is no window: under Terl it is the **AI page** (ADR 0043, 2026-11-28)._

**Float**:
A session window floating over a Home page or a Terminal page window, with one titlebar and chip.
A floating pane is lifted into a Float pinned to its window.
_Tiling desktop (decided 2026-11-27, not built): a Float belongs to one **Workspace** or one **Home page** and sits above its tiles; Pin keeps it showing on every Workspace._
_Avoid_: Home float (the narrower old word), floating pane

**Carry**:
Moving a held thing (a Float, an app icon, a folder or a widget) across pages: a second finger's
swipe or a rest at the side edge pages the wall under it. A release where it cannot drop flies it
back.
_Avoid_: drag across pages, pick up (that is the first half of a carry)

**Multi-pick**:
A carry of several items: after one is picked up, taps on more Home items fly them into the held
stack; the drop lays them out in pick order.
_Avoid_: multi-select, bulk move

**Page list**:
The wall's ordered pages and its **home page**, held by one module (`WallPages`, designed
2026-10-27). Pages have stable ids; what stands on a page is kept by its owner under that id.
_Avoid_: page order (as a store), wall model

**Stop**:
One place the wall can land: a page, or one window of the **Terminal page**. The Terminal page
gives one stop per window of the current session, or one when it has none.
_Avoid_: page index, position

**Widgets** (the surface):
The glass of the widget cards on a Home page. It holds no look of its own: it wears **Global**'s
while Glass widgets is on, and each widget only chooses Card or **Bare**.
_Avoid_: widget glass (in prose)
_ADR 0031 (accepted, not yet built): as built it is a surface with look values of its own._

**Ground**:
What is painted between the wallpaper and a page: its wallpaper dim, plus the canvas tint on the
**Terminal page** when the canvas is not glass. One per page; neighbouring grounds meet in a soft
seam that travels with the pages. The ink solver reads the ground under a rect.
_Avoid_: wall ground (the retired single colour), unified background dim

**Wallpaper dim**:
A black dim over the wallpaper behind the Terminal's pages, set on the Terminal card. It darkens
everything around the panes, the chrome's glass included; the panes' own darkness is their
Opacity. Home's pages have none. Under Terl, edit mode's Wallpaper card labels the row "Wallpaper
tint"; the legibility meter's one-tap action is still "Dim wallpaper". Both set this dim.
_Avoid_: background dim, wallpaper opacity, Dim behind windows
_ADR 0031 (accepted, not yet built): as built the Home card sets a dim for Home's pages, the Terminal's pages read a wall-wide one that no card sets, and chrome glass does not show it._

**Cell**:
The stretch of the **wall** one page takes, in the order Overview arranged: every page has one,
whatever its kind, and the wall pages from cell to cell. A cell shows its page **live** or as a
**still**.
_Avoid_: wall slot, place window (the retired list of at most one page per kind around the current
one), slot

**Live page**:
The page its kind's one view is drawing right now: the widget grid for one Home page, the row of
windows for the Terminal page, the X display for one Display page. At most one live page per kind;
the page the wall stands on is always live once it has landed.
_Avoid_: bound page (binding is the choice, live is the state), current page (that is the page the
wall stands on, which may still be a still mid-slide)

**Still**:
What a cell shows while its page is not live: the page's last picture, else a card with the page's
name and its kind's icon. A still takes no touch and wears no chrome of its own; the **Dress** is the
page kind's whether the page is live or still. Landing on a still binds the kind's view to that page
and the still gives way to the view.
_Avoid_: stand-in (that is the surface's copy while a live display moves), placeholder, snapshot

**Binding**:
Which page of a kind the kind's one view draws. A landing re-binds; a far jump by name re-binds to
the page landed on and never to the pages passed over.
_Avoid_: bound run, bound slot

**Page override**:
A look value one page holds instead of the wall's: a **Cell** in the page's row of the look grid
(`look.<property>@<page id>`, or `look.<property>.<element>@<page id>` for one element). Reset at
that cell deletes it (ADR 0017).
_Avoid_: half value, per-page setting
_ADR 0031 (accepted, not yet built): goes; no look value is held for a page or a kind of page._

**Page transition**:
How pages move past each other on the wall: Slide, Depth, Fade or Stack, one setting for
every page move (Home ⇄ Home, a **Crossing**, window ⇄ window). A live Display page always slides.
_Avoid_: page effect, swipe animation
_Tiling desktop (decided 2026-11-27, not built): there is no choice; the stack has one motion made for it, and Android's Remove animations turns it into a quick fade._

**Own value**:
A look value a surface holds for itself in place of **Global**'s: the Opacity or the Blur of the
status bar, the dock or the keyboard. A surface without one **follows** Global. Nothing set on
Global clears it; the **reset arrow** does.
_Avoid_: cell (the look grid's earlier word; a **Cell** is a page's stretch of the wall), override,
detached value
_ADR 0031 (accepted, not yet built): as built a value is a cell of the look grid, keyed `look.<property>[.<element>][@kind:<kind>]`, read element on the kind, element everywhere, every element (the "all glass" scope, shown as Global since #482) on the kind, then Global; every element has a cell for every property._
_Tiling desktop (decided 2026-11-27, not built): only the **control bar**, the keyboard and **windows** may hold one; the sheets and the Home widgets always wear the Look. It is cleared by Follow Global on its dot (the reset arrow retires), by picking any Look after Terl asks, or by `follow` in **terl.conf**._

**Scope chip**:
The two chips at the top of every Appearance card: **Where it applies** (Everywhere | Home pages,
Terminal or Display pages, the kind of the page in front | <page name>) and **What it applies to**
(Global | <element>; "All glass" until #482, 2026-12-01). Together they name the **Cell** the card's
rows read and write. Before ADR 0017 there was one chip, **Global | <page name>**, on four cards.
_Avoid_: Global | <page name> as the scope chip's label (the old chip). **Global** is the Appearance
editor's card for the look every surface wears (developer, 2026-11-03).
_ADR 0031 (accepted, not yet built): goes, with the Applies to row that replaced it; no card chooses a page._

### Look and motion

**Adaptive legibility**:
The switch beside Contrast on the Global and Terminal cards (one stored value, off by default).
Off, the wallpaper's lightness range and ink are measured once from the whole still picture and
every glass item (panes, Home floats, widgets, dock, keyboard, status bar, strip) takes its
correction and ink tone from that one measurement, so moving an item changes nothing about it.
On, each item measures the wallpaper behind itself (ADR 0014, amendment of 2026-11-20;
`LegibilityScope`).
_Avoid_: even-out (in user-facing text), per-item contrast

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

**Ambient effect**:
A built-in shader effect that animates continuously rather than in answer to something. It is off
unless chosen, is labelled as a battery cost, and stops drawing under **Lazy mode**, when its page or
pane is not visible, and after about ten seconds without input, resuming on the next touch.
_Avoid_: animated background, live wallpaper (removed), animation

**Global**:
The look every glass surface wears until it holds an **own value**: one value for each look
property, set on the Global card. A surface **follows** Global where it holds none. Settings rows,
presets, the wallpaper policy and launcherctl write Global unless they name a surface.
_Avoid_: Base (the earlier word, renamed in ADR 0031), default (the shipped value is the default; Global is what the
user set), inherited and detached (the old flag words)

**Backstop**:
The time or frame count after which a **Hold** releases on its own because its signal has not
come. A backstop is a fail-safe, not a schedule: the design is that the signal arrives first, and
every backstop that releases a hold is written to the motion log by name so it can be counted.
_Avoid_: timeout (a timeout is an error; a backstop keeps the screen alive), fallback delay
Every Hold's release is counted by name and reason in the counter table, and a backstop release also leaves a ring line. _ADR 0028: an unexpected backstop counts against the release bar; the waits that are not yet Holds (the keyboard's gates, the apps row's settles) join as their steps land._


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

**Edge** (the slider):
Look › Custom's colour split along the glass edge, shown with Depth where the edge is drawn
(Android 13+): 0 no fringe, 40 Glint (Clear's corner glint), 100 a bold coloured edge about
3.5 dp wide all round. It is the stored dispersion (`fancier_glass_dispersion`). Clear ships 40,
the other Looks 0. It replaced the Off/Glint/Prism pill (2026-10-17).
_Avoid_: Prism for this control (the retired third step; since 2026-12-09 Prism is one of Terl's **Looks**), edge light (the gathered light itself, which is fixed)

Shade, a dimmer layer under the tint, was retired on 2026-10-17; a stored value is dropped.

**Tint amount**:
What Look › Custom's Tint slider sets since phase B: how much accent colour is mixed into the
Look's own colour, 0 to 100, from any Look. 100 is the Tint Look's Material blend. The **Hue** pill
picks which accent (primary, secondary, tertiary).
_Avoid_: tint strength (the old meaning, a share of the Look's tint family)

**Vibrancy**:
Look › Custom's saturation of what the glass shows, 0.7x to 1.5x: baked once into the shared frame
the glass samples, never into the bare wallpaper. 1.0x in every Look.
_Avoid_: saturation of the wallpaper

**Text size**:
Edit mode's Global card (Reading tab) labels it "Display scaling". A **Global** slider, 80% to 150%: one size for the type the launcher draws itself,
the terminal font, the keyboard's key legends and the chrome labels (status bar figures, window
chips, the dock strip's titles, Home's app labels). Each is drawn at its own size times it, so a
surface's own size stays an offset: pane zoom and the terminal font setting, Home's label size.
100% is every install's sizes as they were (`text_size_percent`, unset until moved).
_Avoid_: font scale (Android's own, which still applies on top), zoom (the terminal's pinch), Text size (in edit mode)
_ADR 0031 (accepted, not yet built): as built the slider sits on the Terminal card under the name Font size._

**Frame pipeline**:
The window's one frame order: inputs only record that they have work and ask for a frame, and the pipeline then runs the **frame steps** in a fixed order, only on frames something asked for.
_Avoid_: frame loop, draw hooks

**Frame step**:
One entry in the frame pipeline's fixed table, such as the page's front work, the chrome geometry pass or the glass commit; new code that touches a view a **scene** owns joins as a step instead of hooking a frame of its own.
_Avoid_: callback, listener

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

**Page glass declaration**:
How a **page** hands the **glass service** its own glass surfaces (panes, widgets, floats): the page lists them and the service joins them, so the page never registers glass itself.
_Avoid_: page glass consumer, glass hook

**Legibility correction**:
What a band's legends have to stand on at a page's rest: the opaque face under each row of the dock or the keyboard, and the legend tone chosen on the keyboard's bare face. The glass service keeps one per **page** and band (dock, keyboard, strip, panes) in its legibility store, which is what the tint sampler became: measured when the page rests and measured again only when the wallpaper, the palette, light or dark, the band's rest rectangle or its look changes. Keying on the page covers parallax. A crossing reads the two ends' stored corrections and blends the ink between pale and dark on the glass's own curve; it measures nothing, and a page never visited is measured once, at rest, before its first crossing.
_Avoid_: tint sample, even-out (that is the stage that narrows the wallpaper's range, not the stored value).

_ADR 0029 section 9 (built for the dock and the keyboard): the dock's legends (extra keys, tiles, prompt line) and the keyboard's palette drift between the two pages' kept inks on a look-only crossing. The strip and panes bands have no crossing consumer: the A–Z letters belong to Home's rail and the panes travel with their page._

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

**Counter table**:
The tally of every hold release, guard hit and invariant, one line per name with its count, first and last time and last detail. It lives outside the motion log's ring, so it survives the ring rolling over; `launcherctl motion-log dump` ends with it after a `--- counters ---` line and `motion-log clear` resets it. It counts only while the motion log is on. The 2.0 release bar reads it: every guard and an unexpected backstop at zero after a day of use.
_Avoid_: stats, metrics

**First-layout helper**:
The one shared way for a sheet, popup, widget or gate to wait for its own first layout or draw (`window.FirstLayout`): it runs a callback in the next pre-draw pass (or after the next draw or layout), never cancels a draw and lets go of its listener. A wait on something delivered late is a **Hold** instead.
_Avoid_: pre-draw listener (the helper is the only code besides the frame pipeline that registers one)


**Lazy mode**:
The Battery setting that stops the launcher animating while nobody is watching: the clock swaps its
digits instead of folding them, a working window's rim holds lit, and the status readings are sampled
less often. It is meant to become the default. See `docs/en/Launcher_Settings.md`.
_Avoid_: battery saver (Android's own), low-power mode

**Look**:
The glass every surface wears, set on the Global card. Its slider has five
stops: Clear, Mist, Tint, Solid and Custom. A surface's own slider moves the Look to Custom by
itself; Custom is never a gate. One Look covers every page and both orientations (ADR 0031).
_Avoid_: theme (the light, dark and black scheme is separate), preset, skin
_ADR 0031 (accepted, not yet built): as built Home and the Terminal each hold a Look of their own (ADR 0013)._
_Tiling desktop (decided 2026-11-27, not built): chosen from a filmstrip of named Looks swiped one at a time, full size on the live desktop: the shipped Looks, three made from the wallpaper, and Custom at the end, which sets Opacity and Blur for every surface and keeps its values while other Looks are tried. Picking any Look puts every surface on it, asking first if one holds an **own value**. There is no five-stop slider._

**Material palette**:
The colours the launcher takes from the system's Material roles, from the wallpaper or from a colour
scheme: primary, containers, outline and the rest. Chrome, the in-app keyboard and terminal tools
follow it, and it is exported to `~/.termux/material-colors.sh` and `.properties` for scripts. A
keyboard swatch is either dynamic (follows the palette) or pinned (an explicit colour).
_Avoid_: theme colours, dynamic colours (the keyboard's word for an unpinned swatch)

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

### Editing

**Appearance editor**:
The one editor for how the launcher looks and sits, over the launcher scaled into a frame that
slides between Home and the Terminal. Its rule is **tap the thing**: tap a surface (Home, Status
bar, Terminal, Dock, Keyboard) and its **card** rises with everything about it, ordered by how
often it is touched, rare controls under **More**; drag a surface to move it; tap the **pill** for
what has no surface (the Look slider, wallpaper, theme, icon pack, text size, full screen, minimal,
orientation, Undo, Done; that bar is the **editor bar**, never the Pill, which is the dictation
card). A moved Opacity or Blur slider on a surface's card is that surface's **own value**, marked
by the **reset arrow**. Every edit goes into one **draft** shown over the saved values: Undo and
Discard drop the draft, Done saves it once, and a look set from outside while the editor is open
(`launcherctl look`) shows at once and survives both. Every door to it is named Appearance and
opens on that door's object.
_Avoid_: Edit Home & looks, Edit look (the doors' old names), surface editor, look editor, Look page, Layout page (the 2026-10-24 merge removed the pages), style editor
_ADR 0031 (accepted, not yet built): as built the editor edits the half the frame shows, marks an own value with a coloured dot and resets it from the card's menu._
_Tiling desktop (decided 2026-11-27, not built): replaced by **edit mode** on the live desktop, with no scaled frame: every surface shows a faint outline, a tap raises its card low on the screen, and the stack still moves while editing. Every change applies at once and stays; Undo steps back and Revert drops everything since edit mode opened. There is no draft and no unsaved-changes dialog; the one exception is a new wallpaper picture, which is set on Done (ADR 0052)._

**Edit mode** (tiling desktop, decided 2026-11-27, built; one edit mode 2026-12-05, ADR 0052):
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
Doors, each opening on the thing it came from: holding empty Home (Edit, Wallpaper | New terminal,
Settings), a widget long press, Settings > Dock layout, the Edit button in **Overview**, and
search. (The leader+comma door once named here has no binding in the code.)
Cards, by thing. The cards named Global, Wallpaper, Home, Workspace, Dock and Keyboard (#482,
2026-12-01) stay. The Workspace card holds Opacity, Blur, Gap, Rim colour (an override of the
accent) and Unfocused dim; Corners and the rest follow **Global**. The Global card holds the Look,
Corners, Tint colour, the icon pack and text size. The Keyboard card holds Opacity, Blur, Height and
the extra-keys row; the launcher keyboard has one docked form (floating and split retire). A terminal
window's card has two tabs: Window (its glass) and Text (font, size, colours, cursor and effects,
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
_Avoid_: Appearance editor (v1's framed editor), customise mode, widget editing (it is edit mode on a widget)

**Thing** (edit mode, ADR 0052):
Anything on the screen that edit mode can select: the wallpaper, the status bar, a widget, the
**Dock**, a Dock row, a Dock button, the keyboard, a page, the **wallpaper clock**. A thing has a
parent (a Dock button's is the Dock), and a tap goes to the smallest thing under the finger. In
code a `Thing` with an id from `ThingIds`, served by a `ThingProvider`.
_Avoid_: element (the Layout editor's), surface (a thing's glass, not the thing), item (the Dock's cell)

**Card** (edit mode, ADR 0052):
What rises low on the screen when a **thing** is selected, holding everything about it. In code a
`ThingCard`, built once per visit to a thing.
_Avoid_: sheet (a card is not a sheet), panel, popover

**Edit journal** (ADR 0052):
The one list of steps behind edit mode's Undo and Revert, bounded at 50. Each step names the domain
it belongs to (looks, widgets, the Dock, pages, the wallpaper picture) and Undo hands it back to
that domain; Revert asks every domain that changed to take its changes back. Looks, widget and page
steps survive edit mode being rebuilt.
_Avoid_: history, undo stack (the domains keep their own)

**Add sheet** (edit mode, ADR 0052):
The one sheet behind the bar's Add and every replace glyph, for widgets, Dock buttons and blocks,
apps and pages. It opens on what fits the selection; a replace keeps the place, size and row of what
it replaces. A tap places an item and a hold carries it to the place under the finger.
_Avoid_: widget picker (a view it uses), Add widget, picker

**Quick add** (retired 2026-12-08):
The short list for adding to the **Dock**, with its Extra keys and Custom pages. The **table** took
its place; nothing shows it any more.

**Status** (Dock item, decided 2026-12-07, retired 2026-12-09):
The one-piece Dock item that held the place chip, the marks and the readings. Replaced by one
**status item** per part; a layout saved with it reads as those items in the same cells.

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

**Board** (edit mode, decided 2026-12-07):
The live **Dock** on the **Layout tab**, at its real size: one smooth surface with a dot in each free
cell and row numbers at its left edge (a tap selects the row). Items are tapped to select, held then
dragged to carry, sized by the corner handle; a tap on a free cell aims the **table** at it.
_Avoid_: grid, dashed rows

**Miniature** (edit mode, decided 2026-12-07):
The whole live desktop drawn small at the top of **edit mode**, under the bar, with rounded corners:
the shell under a view transform, never a picture. A tap selects the surface under the finger.
_Avoid_: preview, thumbnail, snapshot

**Table** (edit mode, decided 2026-12-08; the shelf of 2026-12-07):
The sheet of the **Layout tab** while nothing on the **board** is selected: everything the Dock can
hold, as tiles in four fixed columns under a search field. Its sections are Items (the blocks),
Multiplexer, Launcher, Terminal, Extra keys and Macro; a tap on a section's heading folds it, and
the fold is kept. A tap places a tile at the aimed cell or the first free place, where it flashes
once and is not selected; a hold then drag carries it onto the board. The one place Dock items are
added: the **Add sheet** has no Dock section. Its buttons come from the **catalogue**.
_Avoid_: shelf, palette, add menu, quick add

**Catalogue** (Dock, decided 2026-12-08):
The one list of the buttons the **table** offers (`DockCatalogue`): each states its id, its glyph,
its section and the value it carries, once. The table, its search, a placed button's face and its
form read it. A button the catalogue does not list is not offered; one already stored still runs.
_Avoid_: picker list, action list, quick add

**Number button** (Dock, decided 2026-12-08):
Go to pane, Go to Workspace or Send pane to Workspace: one tile in the **table** that offers the
next number the layout does not hold, 1 to 15. The placed button shows its number, and its form
steps it.
_Avoid_: numbered action, index button

**Sub-page** (edit mode, decided 2026-12-08):
Replace, Tap or Swipe up for the selected Dock item: the **table** in the same sheet under the
editor's back arrow. A tile fills the item's place or slot and the sub-page closes; the arrow or
Back closes it and changes nothing.
_Avoid_: picking sheet, action sheet, replace mode (the Add sheet's, which widgets keep)

**Strip** (edit mode, decided 2026-12-07):
The one row under the **miniature** naming the seven things edit mode changes: Global, Wallpaper,
Home, Workspace, Dock, Status, Keyboard. A tap selects that thing; it scrolls sideways where it does
not fit. It stays on the Dock's **Layout tab**.
_Avoid_: tabs (a card's own tab row), chips bar

**Workspaces reel** (Dock item, decided 2026-12-07):
The **Dock**'s Workspaces item (the model's Place block): the places as stations on a reel, the one
in front lit; drag along it to go to another Workspace. Sizes 1 × 1, 1 × 2, 2 × 1. Named Workspaces
on its card, its shelf tile and the Status pieces.
_Avoid_: place chip (its old drawing), Place (as a name users see)

**Pages view** (edit mode, ADR 0052):
What pinching in shows inside **edit mode**: the stack of Home pages and **Workspaces** over its one
wallpaper. Drag a page to reorder, tap + to add, tap a page to go in, hold for its kind, name and
delete. Moving and adding a page are Undo steps. **Overview** keeps going to a page or session.
_Avoid_: Edit pages (retired in #360), page manager

**Reset arrow**:
The mark of an **own value** and the way back to **Global**: at a row's end it resets that value,
in a surface card's header that surface, and in the Global card's header every surface, after
asking once.
_Avoid_: source dot (the earlier coloured mark), Reset this row
_ADR 0031 (accepted, not yet built)._
_Tiling desktop (decided 2026-11-27, not built): replaced by the own-value dot: a row's value shows a hollow ring while it follows **Global** and a filled dot when it is the surface's own; a tap on the dot offers Follow Global. In **edit mode** a surface holding an own value carries the dot on its outline too._

**Corner tab**:
The small control strip revealed by holding a page's corner. On a Home page it carries Appearance,
Layout, Wallpaper and help; on a window it carries Appearance, Layout, Wallpaper, Minimal mode,
Settings, help and Home. On a split pane it carries Close, Move and Maximise instead: a
split pane has no Appearance or Layout of its own, and a corner hold only shows the buttons.
_Avoid_: corner menu, pane menu, controls view

**Element**:
One piece of the arrangement the Layout editor shows or hides: the status bar, the pinned apps,
the A–Z index, the extra keys — each on an edge, in an order, or put away in the tray, the
status bar included now that paging is the border drag — and the keyboard,
which has no edge and no order, only on or off (in the tray or out). Along the bottom the dock's rows (not the status
bar) may stand **under the keyboard** instead of over it; with the keyboard down they are simply
the bottom's outermost bands. The keyboard's on/off is the one switch the
palette's **Keyboard on/off** flips (`keyboard_turned_off`), shared by both orientations and every
page; the last write wins, whichever door it came through.
_Avoid_: bar (for the keyboard), widget, slot (the store's word for where an element stands)

**Home layout**:
An opt-in layout of Home's own, for a user who wants Home laid out unlike the Terminal. Off by
default, when Home wears the one shared layout. While on, Home holds its own copy of which rows show
(the apps row, the A–Z row, the status bar), their order, edge and under-keyboard placement, the
**Dock design**, and the Search field and Drawer tile toggles (with the tile's position). The sizes
stay **linked** to the shared layout either way: the apps row's height, the #3 Strip row's height,
the keyboard's height and chin, and **Style**, Corners and Margin are one value on both halves,
edited from either, so nothing resizes on the swipe (decided 2026-10-21, #84). The keyboard's form
stays Home's own. It is the Layout editor's "Layout: One layout | Home's own" line; the row's house
segment previews Home. It is to the layout what a surface's **own value** is to **Global**.
_Avoid_: Home variant, Home place

**Layout editor**:
Legacy name for the Appearance editor's move and size controls (2026-10-24: there is one editor,
see **Appearance editor**). Its shrunken Layout mode, the **layout canvas** with its drags and
handles, was retired on 2026-10-26 (editor-redesign §1): a bar moves by its card's **Position**
row, sizes are rows on the cards, a hidden bar waits in the stack beside the frame, and the
editor edits the orientation the phone is in (turn the phone for the other). The session
underneath keeps the name in code (`LayoutEditorController`, `LayoutEditorPlan`).
_Avoid_: Layout page, Layout tab, Layout mode, Layout (as the name of a door; the door is Appearance)
_Tiling desktop (decided 2026-11-27, not built): retires with the dock and the status bar; what is still placed or sized (the bar's rail side, the keyboard's height) is changed in **edit mode**._

**Layout canvas**:
Retired 2026-10-26 with Layout mode: the scaled model of a page's layout (`LayoutCanvasView`,
once called the miniature) that elements were dragged around on. Nothing draws it now.
_Avoid_: miniature, preview, thumbnail (and not overview: **Overview** is the wall's screen)

**Restore tray**:
Retired with the layout canvas. Hidden bars now wait as cards in the stack beside the editor's
frame: a tap opens the bar's card, a drag onto the frame brings it back.
_Avoid_: Hidden box, shelf

### Widgets

The launcher's own Home widgets after the redesign (ADR 0010, decided 2026-10-21, research
`project-docs/active/widget-redesign-research.md`). None of it is built yet: until it is, the code
and the picker still have the twelve older kinds, whose names are kept under _Avoid_.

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

**AI page**:
Under Terl, the Assistant as a page to the left of Home 1, turned on by the Home setting "AI page"
(`home.ai_page`, off by default). Every way into the Assistant goes there, offering to turn it on
first while it is off (ADR 0043). In code it is the wall's Assistant page, laid out by `TerlWall`.
_Avoid_: Assistant window (retired), feed

**Free online assistant**:
A service with a free plan whose key the user gets in the browser and pastes in Settings › AI; it
becomes the remote provider the Assistant's requests use. The services are data
(`FreeAssistantProviders`); the app never ships a key.
_Avoid_: cloud key, shared key

**Default model**:
The model On-device AI answers with when a program, or the Assistant page, names none, chosen in the
launcher's AI settings. In code it is the `tai_role_default_assistant` role (ADR 0027).
_Avoid_: default assistant model (its old name), current model, loaded model (a model can be the
default without being loaded)

**Feature** (AI feature):
A launcher task that uses a model: the assistant, cleanup, app sorting, Dawn search, Dawn chat, voice
typing, read aloud. Each has its own model picker in the Model Centre. In code it is a `TaiFunction`.
_Avoid_: function (in prose), role, task

**Feature load plan**:
The one answer to "how does this feature run on this phone": on-device or remote, the model, CPU or
GPU, speculative decoding, the context window and how long the model stays loaded, each with the
reason it was chosen (your pick, measured on this phone, or the phone's default). Requests name the
feature and the runtime follows the plan; the Model Centre shows the same plan.
_Avoid_: load policy, load options (those are what one load was given, not the plan)

**Feature check**:
The part of the benchmark that runs each feature's real workload on this phone, compares CPU and GPU
and speculative decoding on and off, and records the result the feature load plan reads.
_Avoid_: speed test, feature bench

**Feature group**:
Features that work together and stay loaded together while in use: voice typing and cleanup, Dawn
search and Dawn chat, a spoken Dawn conversation.
_Avoid_: session, bundle

**Feature request**:
The one way a Feature asks for an answer: it names the Feature, the messages and where the answer
goes, and gets back events (Waiting, Loading, Text, Done, Error) and a handle that cancels that
request alone. It follows the Feature load plan, chooses on-device or remote and loads the model.
Launcherctl's chat routes, the Assistant page and Cleanup all go through it (ADR 0027).
_Avoid_: chat call, request pipeline, transport

**GPU verdict**:
Whether the phone's GPU gives fast, correct answers. It starts from a rule by GPU family and becomes a
measurement once the self-test or a feature check has run on the GPU; "Try GPU again" clears it.
_Avoid_: GPU path (the code's name for the family rule), GPU support

**Speculative decoding**:
Generating several tokens per step from a draft the model checks, so replies come faster. Only some
model files support it.
_Avoid_: Eagle, MTP, draft model (older names in code, the CLI and the bench)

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

**TAI**:
Short for the on-device AI runtime: the `tai` command, the `com.termux.ai` code prefix and the
`:tai_runtime` process that keeps native model work out of the app process. In prose the product is
On-device AI; "TAI" appears in code, the CLI and the few in-app strings that still say it.
_Avoid_: TAI (as a product name in prose)

### Voice input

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

**Undo**:
The panel's icon that puts the cleaned (or formatted) text back to what went into the cleanup: the
text as heard, or as carried on from. It turns into redo. It is only there while there is a cleanup
to take back.
_Avoid_: raw toggle, long-press (retired)

**×**:
The pill's discard: it stops listening if need be, throws the text away and closes. A sideways swipe
of the card is the same. It never means stop.
_Avoid_: close (on its own), bin (retired)

### Settings

The words for the launcher's own settings and the one list of them (spec #311). Nothing here is
built yet; these are the names the build uses.

**Settings registry**:
The one list of the launcher's settings. Settings rows, the Appearance editor, `launcherctl config`,
backup restore, resets and the Assistant all read and save a setting through it. A save returns a
Change (old and new value) or a Refusal (the reason and the allowed values). Storage does not move:
it reads and writes the stores and keys the settings already use. Its index (lookup by id, titles,
complaint phrases) builds only when something asks for it, never at start-up.
_Avoid_: settings service, config (the file and the command are faces of it, not the source)
_Tiling desktop (decided 2026-11-27, not built): Settings holds behaviour only, grouped by place (Home, Workspace, AI, Keyboard & input, System; round 3 of 2026-11-28, replacing the first seven groups). Anything that can be seen is changed where it is, in **edit mode**. While Terl is used as a terminal, Home's settings and cards are hidden and one line in their place says Home is off, with Change; search still finds them with that note. Settings opens on its search field, then the groups, each one page, no page deeper than two levels; a Changed filter lists every setting moved from its default, each with its reset. Settings search reaches every row and every edit-mode control, and **terl.conf** lists the same settings._

**terl.conf** (tiling desktop, decided 2026-11-27, not built):
The text form of every setting, `~/.config/terl/terl.conf`, one `id = value` per line with comments
allowed, using the **settings registry**'s ids. Saving it applies it once, all of it or none: a line
that cannot be read, or a setting that refuses its value, shows a notice and changes nothing. The
settings themselves are the truth (ADR 0041): an unchanged file never applies again, and Terl never
writes into the file by itself. A setting the file leaves out keeps its value; `follow` puts a
surface back on **Global** and `default` resets any setting. Every Settings row and **edit mode**
control offers Copy as config, Export writes the whole file, and launcherctl reads and writes the
same ids.
_Avoid_: kitty.conf, termux.properties (other files), preferences file

**Terl key** (tiling desktop, decided 2026-11-27, not built):
A key of Terl's own that no app ever receives, the default **leader**, marked by Terl's glyph. On the
launcher keyboard it is a north-east swipe on Ctrl (a plain tap is still Ctrl): swiping and letting go
makes the next key a chord, swiping and holding slides out the hint card of the current bindings. A
hardware keyboard has none; there Ctrl+Alt plays its part.
_Avoid_: Super, Meta, Windows key (Android takes those from hardware keyboards; Meta is an ordinary key apps receive)

**Leader** (tiling desktop, decided 2026-11-27, not built):
What starts every desktop binding: the **Terl key**, Ctrl+Alt, or a custom combination of two or more
keys, chosen in Settings > Keys & keyboard. A leader of modifiers alone is held while the key is
pressed; one that includes a normal key is a **prefix**, pressed and let go before the key. Bindings
are written against the leader ("leader+Q closes the window"), so changing the leader keeps them.
Terl takes a leader chord only when it is bound; anything else goes to whatever is in front, on every
screen.
_Avoid_: modifier (one key; a leader may be two), Super key, hotkey prefix

**Edit keys** (tiling desktop, decided 2026-11-27, not built):
Select all, Cut, Copy and Paste on the launcher keyboard, as south-east swipes on A, X, C and V. Each
means the action wherever it is used: a terminal copies its selection and pastes as a terminal does, a
Linux window gets the app's own chord (its paste following the app's Paste shortcut), a text field
edits as Android does.
_Avoid_: Ctrl+C keys (in a terminal Ctrl+C stops the program), clipboard keys (the clipboard history is Alt's swipe)

**Hint card** (tiling desktop, decided 2026-11-27, not built):
A small glass card on the first Home that teaches one gesture where it is done (hold the bar for
**Overview**, slide along the marks, hold empty Home for **edit mode**) and leaves once the user has
done it. There is no tour; Settings > System > Tips brings the cards back.
_Avoid_: tour, onboarding, setup (a **setup** is a tlstore item)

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
