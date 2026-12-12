# Terl desktop

The tiling desktop, on when the setting `terl_desktop` is (`isTerlDesktopEnabled()`): the stack
of Home and **Workspaces**, the **Dock**, panes, and edit mode. Specs:
`project-docs/active/tiling-desktop-2026-11-27.md` and the `terl-*` files beside it.
Under Terl the multiplexer has three words, and the code says them too
(2026-12-12): a **Workspace** holds **windows** across, a window holds **panes**. Words both
desktops use are in [the shared glossary](../shared/GLOSSARY.md); a word here can mean something
else in [the Classic glossary](../classic/GLOSSARY.md).

Terms are alphabetical within each section. `_Avoid_` lines list the words not to use for a term.

## Language

### The desktop

**AI page**:
Under Terl, the Assistant as a page to the left of Home 1, turned on by the Home setting "AI page"
(`home.ai_page`, off by default). Every way into the Assistant goes there, offering to turn it on
first while it is off (ADR 0043). In code it is the wall's Assistant page, laid out by `TerlWall`.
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
Under Terl, a place of its own in the stack for Linux apps' screen (ADR 0055): added from the pages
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
Terl's drawer sheet's one capsule at the sheet's bottom: the search field on the left, the
**section switch** on the right, or a round clear button while a query shows. It rides above the
keyboard when one is up. In code `AppDrawerCapsuleLayout` (where it stands), drawn by the search
pill with the switch and `AppDrawerCapsuleClearView` laid in it.
_Avoid_: search bar (the stacked drawer's), toggle

**Float**:
A **pane** floating above the tiles of one **Workspace** or one **Home page**; Pin keeps it showing
on every Workspace.
_Avoid_: Home float (Classic's narrower word), floating pane

**Full screen**:
A pane's state that hides the bar for that pane, leaving a handle. Terl's stand-in for Classic's
**minimal mode**.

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
Opened by holding the **control bar**.

**Page transition**:
There is no choice: the stack has one motion made for it, and Android's Remove animations turns it
into a quick fade.

**Pane** (ADR 0054):
One shell or one Linux app, the same kind of tile either way (the code's `TilingPane`, its kind a
`PaneKind`). Panes belong to a **Workspace**, not to a session; when a split would leave a pane too
small to use, the new pane starts a **window** of its own. A pane wears a thin **titlebar** along its
top edge with its name or tabs, and the **pane pill**'s buttons at its right. Action ids say `pane.*`.
Before 2026-12-12 the code called a pane a window (`TilingWindow`, `WindowKind`).
_Avoid_: session (no user word under Terl), window (that is the group of panes)

**Pane picture**:
A scaled-down still of a **pane**, taken when the user leaves it (and for the panes on screen when
the **Switcher** or **Overview** opens), kept in one store with a byte budget (`PanePictureStore`) and
shown on the pane's card inside a border that glows for focus or under the finger. A pane with no
picture yet shows its schematic card. Not live. Spec: `project-docs/active/terl-switcher-auto-trackpad-2026-11-29.md`.
_Avoid_: thumbnail, screenshot, live preview, still (a page still is the wall's), window picture

**Row swipe** (decided 2026-12-02, ADR 0050 §5):
A clearly sideways swipe on a terminal **pane**'s text in a **Workspace**: the row moves one **window**
that way and the pane focused last in the window that lands takes focus (finger left, the window to the
right). Clearly sideways is the **body swipe**'s rule (1.5 times as far across as up or down at the
touch slop); it steps on a lift past 64 dp or a flick of 400 dp/s the way it travelled. Nothing past
the first or last window. The terminal keeps taps, the long press, vertical scrolls, pinches, and every
drag while it is selecting text, a program tracks the mouse or asked for touch reports, or mouse mode
is on. Terminals only: a Linux app's pane, the Display and a **Float** keep their own swipes and use
the **border hold**. A screen reader gets Next window and Previous window on the terminal instead.
Code: `RowSwipePolicy`, `Windows.windowStep`.
_Avoid_: body swipe (v1's wall paging), page swipe

**Saved Workspace**:
A **Workspace** kept with its panes, layout and working directories; Linux apps open again when it
loads. Saved Workspaces are managed only in **Overview**: a Workspace's menu has Save, the Saved row
lists them, a tap loads one, and a hold offers Rename, Delete and Open at start.
_Avoid_: saved session

**Switcher** (decided 2026-11-29, reworked the same day as a thumb switcher):
Worked from the **control bar**'s four-arrow (navigation-mode) button. A tap still toggles navigation
mode; a quick flick moves the focus one pane its way (on Home, sideways turns its pages) with a tick and a
hint that fades; a hold opens **Overview**, as a hold anywhere on the bar does. A tap on the place
badge opens the navigator's map (#495): the places run up and down as pills (Home, each **Workspace**, New), each with its glyph and
name, the picked one larger with an accent outline; Home's row holds its pages left and right, the
**AI page** (the Assistant) always left of Home 1 and never a place of its own; the picked
Workspace's row holds its panes, the showing one in the
accent. Every pill stands on the physical surface. A tap on a pill or a stop goes, Back cancels; a mark
dragged up carries its pane to a place on the same map. It replaced the Workspace list. Spec:
`project-docs/active/terl-switcher-auto-trackpad-2026-11-29.md`. Code: `controlbar/Switcher*`
(`SwitcherMap` lays the map out).
_Workspace navigation (2026-12-09): the joystick is gone, and its hold opens **Overview**. Planned, not built: the map retires and Overview opens in the command palette's frame (`project-docs/active/workspace-navigation-2026-12-09.md`)._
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
_The Dock card's Form decides the bar's flushness. Docked runs it flush to the screen's sides and bottom, square at rest; Floating keeps Margin's air. Margin still sets the gap round the panes._
_Dock layouts (ADR 0051): what the bar holds is no longer fixed: it shows one of three **Dock layouts** the user arranges, and the extra keys are **Dock buttons** in them, not a row beside it._
_App icons carry a notification dot (no count) here, on Home and in the drawer; holding a pinned icon shows its notifications above it, with quick reply where the app offers one. On phones with three-button navigation the bar sits above Android's buttons._

**Divider** (ADR 0051 as amended 2026-12-09):
A short rule on the line between two cells of a **Dock layout**'s row, placed with the Layout
tab's Divider tool and taken away by a tap with the tool on. It takes no cell. Code: `DockDivider`.
_Avoid_: separator, pane divider (the border between two panes is another thing)

**Dock**:
The user's name (since #482, 2026-12-01) for what the code calls the **control bar**: the
launcher's one bar at the bottom of every place, Home included, riding on the keyboard when it is
up. Classic's **Dock** is a different thing.
_Avoid_: taskbar, nav bar, hotseat

**Dock button** (decided 2026-12-03, ADR 0051):
One cell or more of a **Dock layout** that does one thing on a tap: sends a key or a combination,
arms a modifier, types text (a command is text plus Enter into the pane in front), runs a launcher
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

**Dock layout** (decided 2026-12-03, ADR 0051):
One of the three arrangements of the **Dock**: Home, Terminal, and Linux apps (the Display and full
desktops included). The Dock shows the layout of the pane in front; on a **Home page** it is
always Home's, a floating terminal included. Terminal and Linux apps ship linked as one arrangement
and can be split. A layout is rows on a grid of cells; each row says when it shows (always,
keyboard down, typing) and whether it stays on every page, and holds **Dock buttons** and blocks
(the pinned apps, the A–Z strip, the place chip, the readings). At most four rows
show with the keyboard down and three while typing. Every part can be moved, resized or removed, an
empty Dock included, and the Dock never rearranges itself. What ships equals the Dock before the
decision.
_Avoid_: Home layout (the Layout editor's, a different thing), Dock design (v1's variants), profile,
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

**Status look**:
How the status items draw, one choice in the Layout tab's Grid row: **Classic** (a glyph and its
number) or **Minimal** (a caption over a meter for CPU, Memory and GPU, the weather's glyph and
temperature, a battery that fills). Replaces Calm | Expressive and Glyphs | Values.
_Avoid_: status style, readings look, Calm, Expressive

**Swipe on the Dock to move** (2026-12-05, setting `gestures.dock_swipe`, on by default since 2026-12-09, under Settings › Gestures):
With it on, a swipe that starts on the **Dock** anywhere but its apps row steps one place or pane
that way, as a flick on the **Switcher**'s four-arrow button does. A key
with a secondary action keeps its swipe-up for it, and Search keeps its A-Z slide; every other swipe
from a key navigates. The apps row keeps quick reply and page flips, and so do the gaps between its icons and its empty cells; a Dock that turns pages keeps
its sideways swipe for turning them. Code: `controlbar/DockSwipePolicy` decides, `ControlBarView` applies.
_Workspace navigation (decided 2026-12-09, `project-docs/active/workspace-navigation-2026-12-09.md`): a flick, here or on the four-arrow button, moves the focus one **pane** that way by the keys' own rule (`Switcher.Host.stepFocus`, the desktop's `moveFocus`): on to the next window, and past the Workspace's edge to the next place along the Workspaces' line. It never opens a Workspace._

**Top row** (2026-12-10: a Dock row standing on top):
The row of a **Dock layout** that stands at the top of the screen, under Android's status bar: Home's
over Home, Terminal's over a Workspace's windows. It is a Dock row like any other, one line on one
page: buttons, tools, **status items**, groups and dividers (the pinned apps are too tall for it). A layout has one; a row
dragged onto it by its handle swaps with it, and it comes down into the Dock the same way. An item
stands once across the top and the Dock. It is drawn by the Dock's own view standing in the top spot.
Code: `DockRow.Show.TOP`, `StatusItems.topAsDock`, `ControlBarView.topSpot`, `TopSpot`.
_Avoid_: status bar (Android's own bar, or the legacy terminal strip), top bar, status row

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
focused pane. Dragging it picks the pane up at once (a **tab group** whole); a tap grows it into
four floating glass buttons: minimise, maximise, float and close (`PaneButtons`). It no longer opens
the **pane card**. Spec: `project-docs/active/terl-title-bar-2026-12-02.md`.
_Avoid_: header, tab strip, grip, pill (alone), window pill

**Pane state mark** (#488):
What a **pane** whose program signalled a state wears wherever it is shown: a badge at its frame's
top right, after its name on a **folded tab**, and on its window's **window pip** (the most urgent of
its panes'). Needs attention is a bell on amber (a solid amber dot on the pip); finished is a tick on
green (a green ring on the pip). Needs attention is any cause the pane's rim glows for (the bell and
the messages that ring it, a blocked agent, a progress error, a Linux app's urgency, a command
stopped on a question); finished is a program reporting done or a command going quiet after a
stretch of work while unseen. Focusing the pane clears both. Code: `WindowStateMark`, `PaneAttention`
(`com.termux.app.terminal`; the Classic desktop's windows wear it too), `PaneMarkLook`,
`PaneMarkPainter` (`com.termux.app.tiling`).
_Avoid_: badge (alone), dot, notification, status, window state mark

**Shell watch** (2026-12-10):
The one module that reads what every shell on the desktop tells: whether its command works, asks for
the user or finished, which agent runs in it, and what program has the terminal. The desktop hands it
its shells, held on screen or parked, and the one on screen; the terminal hands it each shell's
output, bell, agent report and program report. It sets and clears a shell's **pane state mark**,
runs its own timers, and the shell on screen never takes a mark. The wall's windows keep their own
path until the switch-over (#444). Code: `ShellWatch` (`com.termux.app.terminal.shellwatch`), with
the rules it uses beside it.
_Avoid_: shell activity, shell signals (`ShellSignals` is what programs send out: notifications,
progress, the clipboard), status tracker

**Titlebar**:
Under Terl (2026-12-02): the 18 dp glass bar flush with every **pane**'s top edge (or bottom, a
choice on edit mode's Workspace card) on terminals, Linux apps, Floats and Home floats, never
on a terminal widget: the name or a **tab group**'s tabs on the left, the **pane pill** on the
right. Spec: `project-docs/active/terl-title-bar-2026-12-02.md`.
Before Terl: the translucent glass strip along the top of every floating pane, Home float and the scratchpad:
the drag handle and Minimise, Maximise and Close; Dock is in the menu a long press on the handle
opens. It carries no readings: the status bar shows them on both halves (2026-10-21). It replaces
the floating pane's move corner and pill; resizing stays at the bottom-right corner.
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

**Appearance editor**:
Not part of Terl: **edit mode** on the live desktop replaces it.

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
_Avoid_: Appearance editor (v1's framed editor), customise mode, widget editing (it is edit mode on a widget)

**Layout editor**:
Not part of Terl: what is still placed or sized (the bar's rail side, the keyboard's height) is
changed in **edit mode**.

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
filled dot when the value is the surface's own; a tap on the dot offers Follow Global. Terl's
stand-in for Classic's **reset arrow**.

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
Anything on the screen that edit mode can select: the wallpaper, the status bar, a widget, the
**Dock**, a Dock row, a Dock button, the keyboard, a page, the **wallpaper clock**. A thing has a
parent (a Dock button's is the Dock), and a tap goes to the smallest thing under the finger. In
code a `Thing` with an id from `ThingIds`, served by a `ThingProvider`.
_Avoid_: element (the Layout editor's), surface (a thing's glass, not the thing), item (the Dock's cell)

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
What starts every desktop binding: the **Terl key**, Ctrl+Alt, or a custom combination of two or more
keys, chosen in Settings > Keys & keyboard. A leader of modifiers alone is held while the key is
pressed; one that includes a normal key is a **prefix**, pressed and let go before the key. Bindings
are written against the leader ("leader+Q closes the pane"), so changing the leader keeps them.
Terl takes a leader chord only when it is bound; anything else goes to whatever is in front, on every
screen.
_Avoid_: modifier (one key; a leader may be two), Super key, hotkey prefix

**Terl key**:
A key of Terl's own that no app ever receives, the default **leader**, marked by Terl's glyph. On the
launcher keyboard it is a north-east swipe on Ctrl (a plain tap is still Ctrl): swiping and letting go
makes the next key a chord, swiping and holding slides out the hint card of the current bindings. A
hardware keyboard has none; there Ctrl+Alt plays its part.
_Avoid_: Super, Meta, Windows key (Android takes those from hardware keyboards; Meta is an ordinary key apps receive)

**terl.conf**:
The text form of every setting, `~/.config/terl/terl.conf`, one `id = value` per line with comments
allowed, using the **settings registry**'s ids. Saving it applies it once, all of it or none: a line
that cannot be read, or a setting that refuses its value, shows a notice and changes nothing. The
settings themselves are the truth (ADR 0041): an unchanged file never applies again, and Terl never
writes into the file by itself. A setting the file leaves out keeps its value; `follow` puts a
surface back on **Global** and `default` resets any setting. Every Settings row and **edit mode**
control offers Copy as config, Export writes the whole file, and launcherctl reads and writes the
same ids.
_Avoid_: kitty.conf, termux.properties (other files), preferences file
