# Classic desktop

The launcher as it is with the Terl desktop off (the default, setting `terl_desktop`): the
**wall** of Home and the Terminal, its chrome, the Appearance and Layout editors, and the page model
of ADR 0015. Words both desktops use are in [the shared glossary](../shared/GLOSSARY.md); Terl's
are in [the Terl glossary](../terl/GLOSSARY.md).

Terms are alphabetical within each section. `_Avoid_` lines list the words not to use for a term.

## Language

### The wall and its chrome

The wall rework (ADR 0008, spec `project-docs/active/wall-rework-2026-10-17.md`) named these.
Some code names still say place, Widgets and Terminal (`PaneWallPage`); the retired words are
kept under _Avoid_ so the old prose can be read.

**Always on** (the Home keyboard):
The Home layout's keyboard element shown rather than put away: the keyboard stays up on every Home
page and the widget grid gives it the rows, with the earlier arrangement kept so that turning it
off puts things back if nothing was edited meanwhile. With it on, a typed key opens the command
palette with that key, after the bound keys have had their turn.
_Avoid_: persistent keyboard, keyboard lock

**A–Z index**:
The row or column of letters along an edge that jumps the app list to the apps beginning with a
letter: scrub across it and the matches show. One of the Layout editor's elements: on an edge, or
put away in the tray. See `docs/en/Launcher_Usage.md`.
_Avoid_: alphabet bar (the Layout editor's file names still say `alphabets`), fast scroller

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
during a **carry**; a hold that moves first is a **border drag**.
_Avoid_: edge hold, long-press paging

**Bottom stack**:
The bottom of the window seen as one stack: the dock's rows, the keyboard and the glass behind them, laid out once for both **sides** and moved by a crossing as a single piece. See **Top stack** for its twin and **Stack layout** for its geometry.
_Avoid_: dock area, accessory stack

**Carry**:
Moving a **Linux window** by sliding onto Move in its mark's controls (or holding Move on its pane's
**corner tab**): the window lifts and follows the
finger across pages (a **border hold** or a second finger's swipe pages under it), and the drop
decides the result: over a pane or another Linux window, a split on that half; over a **Home page**,
a **Float**; between two windows, its own window in that spot.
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

**Default drawer**, **section**:
The app drawer type a new install opens on (2026-11-21): two pages side by side, **Apps** (the
Vertical grid with its A–Z strip) and **Categories** (the Categories tiles), moved between by a
horizontal swipe or a tap on the **section switch**. Each page is a **section**; the drawer
remembers the one it was left on, and Back never changes it. Upgrading installs keep their type.
Code: `AppDrawerViewType.DEFAULT`, `AppDrawerSection`, `AppDrawerSectionPager` (the one position).
_Avoid_: tab, page (Horizontal's pages), section index (the A–Z index, `AppDrawerSectionIndex`)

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

**Dock**:
The v1 dock (`app/dock/`, `dock/DockLayoutPolicy`): the band of chrome
that carried the pinned-apps row, the A–Z index and the extra keys along the bottom, one for both
halves of the wall, dressed by one **Dock design**; only the Terminal's carried the extra keys. Its
shape followed the **Style**, and its rows might stand under the keyboard instead of over it.
Under Terl the word means the **control bar** (see the Terl glossary); this sense survives in code
and older docs.
Not the same as the Layout editor's restore tray, which holds elements that are put away.
_Avoid_: taskbar, nav bar, hotseat
_ADR 0030 (accepted, not yet built): the dock's rows belong to a **side** and travel with it, riding the keyboard's top; the glass slab stays with the shared stack and only blends. Floating follows the same rule with its own card geometry._

**Dock design**:
Which of the dock's variants dresses it, held by the layout (so on both halves unless Home holds a
**Home layout**): #1 Tray (the default), #2 Beads (each pinned app its own round glass bead floating
on the background with air between, no shared card, in both Styles) or #3 Strip (a big clock and a
tile per terminal over the apps; the clock slides out at 3+ terminals). The extra keys are not part
of any design: the Terminal shows them under every design and Style. Separate from the **Style**, which shapes all the chrome, and from the **Search field** and
the **Drawer tile**, which any design can carry.
_Avoid_: dock style (the old name, it collides with **Style**), dock form, dock theme, Glass tray,
Lens beads, Wall strip, Taskbar (old names; Taskbar became the Drawer tile, Prompt line the Search field)

**Dock geometry**:
The pure module that answers every measurement of the dock: one snapshot of both halves in, one DockLayout out, down to the final per-slot icon. A slide is an input to it, never a path of its own (ADR 0011).
_Avoid_: dock sizing, dock policy (the internal arithmetic only), per-caller measuring, travel icon size

**Dock item**:
A launcher action standing in the dock's apps row beside the pinned apps, added, removed and
reordered like a pin (decided 2026-10-23): the **Drawer tile**, New terminal (a new window),
New float terminal (a **Home float** on the page you are on) and Command palette. One list per
layout, so a **Home layout** may hold its own. Each has its own glyph; the drawer's is the universal one.
_Avoid_: launcher shortcut, system tile, anchored tile

**Dock rows**:
The one adapter that writes the dock's accessory views (the pinned-apps row, the A–Z index, the extra keys and the bands under the keyboard) from the applied DockLayout, and announces which Elements are on screen. Not the rows themselves.
_Avoid_: dock controller, row visibility code
_ADR 0030 (accepted, not yet built): the stack's writer places each side's row host from the scene, and both sides' rows stay laid out and dressed at all times; a landing only switches touch and focus._

**Drawer tile**:
The **Dock item** that opens the app drawer, with any **Dock design**. Until 2026-10-23 the
layout turned it on and anchored it at the start, middle or end of the apps row; now it stands
where the dock items put it. Once the Taskbar design's (until 2026-10-21).
_Avoid_: Home tile (it does not go Home), Taskbar

**Dress**:
Everything a page wears: the layout it follows and the elements it leaves out, the **Dock design**,
the **Search field** and **Drawer tile**, the **Style**, Corners and Margin. The keyboard's shape
comes from the layout the dress names; the dress itself does not carry the numbers. Home's dress equals a window's, less the extra keys, unless Home holds a **Home layout**.
Whether the keyboard is open is not dress; each half remembers that.
_Avoid_: outfit, chrome plan, place chrome

**Float chip**:
Retired 2026-10-21: a minimised **Home float** is a **window chip** in the status bar on both
halves, and Minimise flies the float into that chip. There is no row of chips above the dock.
_Avoid_: float chip (for the bar's chip, say window chip), minimised pill, Home pill (that names the extra keys on Home, not a minimised float)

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
_ADR 0015 (proposed): Home stops being a half; a **Home page** is one page kind among three, and the home press lands on the **home page**._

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

**Home page**:
One page of **Home**: a grid of widgets, paged by a plain swipe anywhere on it. Pages 2…n lie to the
right of page 1, and the first window lies to the right of the last page. A long press on an empty
cell offers Add widget, Wallpaper and Terminal (a **Home float** here). A Home page's floats are
pinned to it.
_Avoid_: place, widgets page, desktop

**Home pill**:
Home's extra keys as a small floating glass pill over Home's content, in the same spot on every
**Home page**. A hold picks it up to move it and shows "Edit keys". It flies to the docked bar above
the keyboard, and between Home and the **Terminal**'s pages.
_Avoid_: floating bar, key bubble

**Keyboard mode** (the **display window**):
Whether an open keyboard, or the touchpad that stands in its place, floats over the **display
window** (**Overlay**) or takes its room so the display shrinks to what is left (**Resize**). One
value per orientation, whatever brought the keyboard up. Only the display window has one; a
terminal's text always makes room.
_Avoid_: pan, adjust resize, keyboard covers display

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

**Layer**, **open layer**:
Launcher UI that opens over a page and closes again: the app drawer, the command palette, a sheet,
help, the widget editor. While a layer is open it takes Back and the keys first, over the
**display window** as over a terminal window; what it does not take reaches the page below.
_Avoid_: overlay (a **keyboard mode** value), popup, modal
_ADR 0028 (accepted, not yet built): open layers live in the sheets **window layer**. Do not call a window layer plain "layer"._

**Linux window**:
One app window shown as its own **window** in the **Terminal**'s row under **Wayland Display**,
beside terminal windows: the window dress, a window chip with the app's name and icon, and a **rim
tab**. An app opens full screen in a new Linux window after the current one; the user **carries** it
into a split or a **Float** on purpose. A dialog with a parent is drawn over its parent's window. The
**border drag** stops at its edge, as on the display window.
_Avoid_: app window (confusable with Android apps), Wayland window, X11 window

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

**Orientation**:
Portrait or landscape. The shared layout has one version per orientation (and per layout variant,
see Minimal mode); appearance is never per orientation. Home's grid has its own columns and rows per
orientation, while its widgets keep one layout (ADR 0020 §13).

**Overview**:
The screen that shows every page of the **wall** as one sideways strip of cards in wall order and
goes to any of them: a tap on a card lands on its page, and the card of the page it was opened
from wears the accent ring. Opened from the status bar's session number or from its mark at the start of the **Marks** line; Back and its ✕ return to
that page. A sheet: it wears **Global**'s glass at the sheets' floor over the wallpaper. Under the
strip, a row of session cards for each **Workspace** that holds several sessions, and a Saved row
for saved sessions. It replaced the sessions manager and Edit pages (#360). Spec: `project-docs/active/overview-2026-11-24.md`.
Code: `com.termux.app.overview`.
_Avoid_: page overview, Edit pages, sessions manager, sessions drawer, sessions panel, recents, switcher (the **Switcher** is the four-arrow button's thumb switcher)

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

**Pinned notification**:
A notification held as a card in the status bar's widget slot, beside the clock, because it matched
one of the user's rules. Settings calls the rules "Essential notifications"; in code a rule is an
`EssentialNotificationRule` (package and/or keywords, whether dismissing also clears the
notification, and whether it is on at all) and a card is a `PinnedNotification`. Messages from one
conversation fold into one card with a count. Tap opens it, a sideways swipe dismisses it with a
4 s undo, and a long press shows the whole message with Open, Dismiss and Mute this rule. See
`project-docs/reference/launcher/pinned-notification-SPEC.md`.
_Avoid_: essential notification (that is the rule, not the card), heads-up, pin (alone)

**Rest**:
What a **page** asks of the chrome while it is in front and still: whether the keyboard is up, whose extra keys show, whether its text fields type with the phone's keyboard, what the bars show and the look it wears.
_Avoid_: resting state, chrome plan

**Rim tab**:
Retired. The small glass tab that used to sit on a **Linux window**'s rim is gone, with the band it
stood in above the app's pixels. Its Close, Minimise, Move (**carry**) and Scale are controls on the
window's mark (hold the mark: Minimise, Maximise, Move, Scale, Close) and, for a Linux window that is
a pane of a split, on the pane's **corner tab**. An app asking for its window menu opens those
controls.
_Avoid_: corner tab (that is the terminal window's), handle, pill

**Saved sessions**:
A named set of sessions, windows, splits and working directories kept under `~/.termux/workspaces/`
and loaded back as new shells. Overview's Saved row lists them; a card's Save adds one.
_Avoid_: workspace, saved workspace, durable workspace (the files and `launcherctl` keep the old
name; prose and Overview do not)

**Scene**:
The pure answer to everything a stack shows on one frame, from a crossing's two ends and how far it has gone; a renderer is the only code that writes it to the views.
_Avoid_: pose table, layout pass

**Search field**:
The field under the dock's apps row that opens the command palette, there when the layout turns it
on, with any **Dock design**. It was once a design of its own, Prompt line (until 2026-10-21).
_Avoid_: Prompt line, Ask, omnibar, search bar

**Section switch**:
The centred capsule at the top of the **Default drawer** with the two section names; a smaller
capsule rides under the selected one, following the swipe. In code `AppDrawerSectionSwitchView`.
In Terl's drawer sheet it stands inside the **drawer capsule** instead.
_Avoid_: pill (the dictation pill), tabs, toggle

**Session**, **window**:
The terminal's own layers: a session holds windows, and a window holds a tree of **panes**. A window
is also the unit the **Terminal** pages between: a terminal window (its split tree) or a **display
window**. New windows (Ctrl+Alt+C, a Terminal=true Linux app, Terminal from Home) land right after
the current one. Each pane runs its own shell, which is a `TerminalSession` in code; that is the
code's word for a pane's shell, not for a session. See `project-docs/reference/terminal/split-panes.md`.
_Avoid_: tab (for a window), terminal (for a pane), column (Niri's word; in prose say window)

**Side**:
Home or the Terminal: the two halves of the **wall** seen from the seam. A side owns the rows its pages share (Home: the apps row, the A–Z row, the search field and Home's own extra-keys bar; the Terminal: the extra keys, the minimal-layout tab and the **window chips**) and travels with them across a crossing. Every **page** names its side.
_Avoid_: half (the pre-0030 word), place, "its page" for a shared row
_ADR 0030 (accepted, not yet built): the app as built still lays rows out per page and swaps them at the landing._

**Side lane**:
The part of the **bottom stack** that only one **side** uses: a row only Home's layout has stands in Home's lane and a row only the Terminal's has in the Terminal's, while a row both show in the same place belongs to the shared stack.
_Avoid_: half row, per-side row

**Stack layout**:
The pure module that answers the whole bottom stack from one snapshot: heights, margins, overlap, reservation and the DockLayout from **Dock geometry**. Travel asks it for a half's rest.
_Avoid_: bottom-stack assembly, stack caches, inset math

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

**Terminal**:
The terminal half of the wall, right of Home: the current session's windows, then the display
windows, under the full chrome. It exists while its row has at least one window; closing the last
one returns to Home. A **Home float** is a session window that is not in the row and does not keep
the Terminal alive. A home press on it goes to Home page 1; a home press from another app comes back
to the window that was left. The drawer, the corner tab and the border drag also lead back to Home.
_Avoid_: Workspace (an old name for this half; it is now the page kind), usage mode, Terminal place, terminal environment, saved workspace (that is **Saved
sessions**)

**Title** (of a mark):
The name of the page under the finger, shown at the right end of the status bar while the finger
slides along the **Marks line**; the readings give it their place. It replaced the Marks line's
bubble (2026-11-26). A bar down a side edge shows none, and Home's pill shows it in Home's status bar
when that bar is shown.
_Avoid_: readout, chip, label, bubble (the round bubble is the **page bar**'s, under Glyphs)

**Top stack**:
The top of the window seen as one stack, like the bottom one: the status bar's glass (the strip behind the system bar and the bar's own card) is one slab both ends of a crossing share. It stays put and blends its look, frost and ink from the leaving page to the arriving one on the crossing's curve; the clock and readings stand on it; the **window chips** are the Terminal's and slide across it with the Terminal, so on Home they rest out of sight. A bar only one end shows still rides with its page. The bar edge setting puts the same stack at the top or the bottom. In code `TopStackScene` (pure) and `TopStackRenderer` (its one writer), ADR 0030 section 6.
_Avoid_: top band (the pre-#267 name for the strip and bar's glass), wallpaper twin (the bars draw their own frost now)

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

### Pages (ADR 0015, proposed)

These words come from ADR 0015 (the wall is a list of pages), still a draft on 2026-10-27. Until it
is accepted the entries above describe the app as built.

**Binding**:
Which page of a kind the kind's one view draws. A landing re-binds; a far jump by name re-binds to
the page landed on and never to the pages passed over.
_Avoid_: bound run, bound slot

**Carry**:
Moving a held thing (a Float, an app icon, a folder or a widget) across pages: a second finger's
swipe or a rest at the side edge pages the wall under it. A release where it cannot drop flies it
back.
_Avoid_: drag across pages, pick up (that is the first half of a carry)

**Cell**:
The stretch of the **wall** one page takes, in the order Overview arranged: every page has one,
whatever its kind, and the wall pages from cell to cell. A cell shows its page **live** or as a
**still**.
_Avoid_: wall slot, place window (the retired list of at most one page per kind around the current
one), slot

**Display page**:
A page showing the one X display, either unbound (the screen as it is) or bound to a Linux app,
which landing on it raises (and launches). Landing starts the display when it is not running. Any
number; it takes no Floats and no drops.
_Avoid_: display window (the retired row window), X11 page

**Float**:
A session window floating over a Home page or a Terminal page window, with one titlebar and chip.
A floating pane is lifted into a Float pinned to its window.
_Avoid_: Home float (the narrower old word), floating pane

**Ground**:
What is painted between the wallpaper and a page: its wallpaper dim, plus the canvas tint on the
**Terminal page** when the canvas is not glass. One per page; neighbouring grounds meet in a soft
seam that travels with the pages. The ink solver reads the ground under a rect.
_Avoid_: wall ground (the retired single colour), unified background dim

**home page** (the one set as home):
The one page, of any kind, that a cold start and a home press inside the launcher land on, chosen
in Overview with Set as home. Written lower-case; a **Home page** (capitalised) is the kind. A
home press from another app returns to the page that was left first.
_Avoid_: start page, default page, Start in

**Live page**:
The page its kind's one view is drawing right now: the widget grid for one Home page, the row of
windows for the Terminal page, the X display for one Display page. At most one live page per kind;
the page the wall stands on is always live once it has landed.
_Avoid_: bound page (binding is the choice, live is the state), current page (that is the page the
wall stands on, which may still be a still mid-slide)

**Multi-pick**:
A carry of several items: after one is picked up, taps on more Home items fly them into the held
stack; the drop lays them out in pick order.
_Avoid_: multi-select, bulk move

**Page kind**:
What a page is: Home, Terminal, Display or Assistant; the **side** follows from it (Home for Home, the Terminal for the rest). Each kind has its own
default **Dress**: the dock on Home pages; the status bar and extra keys, dock off, on the others.
_Avoid_: page type, place

**Page list**:
The wall's ordered pages and its **home page**, held by one module (`WallPages`, designed
2026-10-27). Pages have stable ids; what stands on a page is kept by its owner under that id.
_Avoid_: page order (as a store), wall model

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

**Scope chip**:
The two chips at the top of every Appearance card: **Where it applies** (Everywhere | Home pages,
Terminal or Display pages, the kind of the page in front | <page name>) and **What it applies to**
(Global | <element>; "All glass" until #482, 2026-12-01). Together they name the **Cell** the card's
rows read and write. Before ADR 0017 there was one chip, **Global | <page name>**, on four cards.
_Avoid_: Global | <page name> as the scope chip's label (the old chip). **Global** is the Appearance
editor's card for the look every surface wears (developer, 2026-11-03).
_ADR 0031 (accepted, not yet built): goes, with the Applies to row that replaced it; no card chooses a page._

**Still**:
What a cell shows while its page is not live: the page's last picture, else a card with the page's
name and its kind's icon. A still takes no touch and wears no chrome of its own; the **Dress** is the
page kind's whether the page is live or still. Landing on a still binds the kind's view to that page
and the still gives way to the view.
_Avoid_: stand-in (that is the surface's copy while a live display moves), placeholder, snapshot

**Stop**:
One place the wall can land: a page, or one window of the **Terminal page**. The Terminal page
gives one stop per window of the current session, or one when it has none.
_Avoid_: page index, position

**Terminal page**:
The one page (at most one) that holds the sessions: one session's row of windows side by side,
extended sideways by windows (Ctrl+Alt+C) and vertically by sessions (Ctrl+Alt+Shift+C, swapped in
place by Ctrl+Alt+Up/Down). It stays on the wall when its last window closes and starts a shell
when landed on. Named "Terminal" in the UI; the **Workspace** page kind is what it becomes.
_Avoid_: run, shell (that is what a pane runs)

**Wallpaper dim**:
A black dim over the wallpaper behind the Terminal's pages, set on the Terminal card. It darkens
everything around the panes, the chrome's glass included; the panes' own darkness is their
Opacity. Home's pages have none. Under Terl, edit mode's Wallpaper card labels the row "Wallpaper
tint"; the legibility meter's one-tap action is still "Dim wallpaper". Both set this dim.
_Avoid_: background dim, wallpaper opacity, Dim behind windows
_ADR 0031 (accepted, not yet built): as built the Home card sets a dim for Home's pages, the Terminal's pages read a wall-wide one that no card sets, and chrome glass does not show it._

**Widgets** (the surface):
The glass of the widget cards on a Home page. It holds no look of its own: it wears **Global**'s
while Glass widgets is on, and each widget only chooses Card or **Bare**.
_Avoid_: widget glass (in prose)
_ADR 0031 (accepted, not yet built): as built it is a surface with look values of its own._

**Workspace** (the page kind):
A page that is one split layout of terminal and Linux app panes, where a window was. Its place on
the wall holds one or more **sessions** (a session is one such layout): the one in front is the
page, the others wait in that Workspace's row in **Overview**, and choosing one swaps it in. Named
"Workspace" in Overview's + card and menus.
_Avoid_: Terminal page (the old kind), window (that is a pane tree inside a session), tab,
saved workspace (that is **Saved sessions**)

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

**Layout canvas**:
Retired 2026-10-26 with Layout mode: the scaled model of a page's layout (`LayoutCanvasView`,
once called the miniature) that elements were dragged around on. Nothing draws it now.
_Avoid_: miniature, preview, thumbnail (and not overview: **Overview** is the wall's screen)

**Layout editor**:
Legacy name for the Appearance editor's move and size controls (2026-10-24: there is one editor,
see **Appearance editor**). Its shrunken Layout mode, the **layout canvas** with its drags and
handles, was retired on 2026-10-26 (editor-redesign §1): a bar moves by its card's **Position**
row, sizes are rows on the cards, a hidden bar waits in the stack beside the frame, and the
editor edits the orientation the phone is in (turn the phone for the other). The session
underneath keeps the name in code (`LayoutEditorController`, `LayoutEditorPlan`).
_Avoid_: Layout page, Layout tab, Layout mode, Layout (as the name of a door; the door is Appearance)

**Reset arrow**:
The mark of an **own value** and the way back to **Global**: at a row's end it resets that value,
in a surface card's header that surface, and in the Global card's header every surface, after
asking once.
_Avoid_: source dot (the earlier coloured mark), Reset this row
_ADR 0031 (accepted, not yet built)._

**Restore tray**:
Retired with the layout canvas. Hidden bars now wait as cards in the stack beside the editor's
frame: a tap opens the bar's card, a drag onto the frame brings it back.
_Avoid_: Hidden box, shelf
