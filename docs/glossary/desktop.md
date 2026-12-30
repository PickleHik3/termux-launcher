# Glossary: The desktop

Terms are alphabetical. `_Avoid_` lines list the words not to use for a term.

**AI page**:
The Assistant as a page to the left of Home 1, turned on by the setting "AI page" on Settings › AI › Assistant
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

**Fit panes** (ADR 0069):
A **Workspace**'s switch, on by default and kept with it: on, dragging a border gives one side what the
other loses and every pane stays in view; off, a **window**'s outermost border, and one between
side-by-side panes that together are as wide as the window, pushes the panes beyond it off the window at
their own size. Any other border trades space either way. The `pane.fit` action
and the Workspace's menu flip it. Code: `Windows.Metrics.trades`, `TilingDesktop.setFitPanes`.
_Avoid_: fit width, push mode

**A–Z index**:
An item of the **Dock** like any other, placed in any row among its neighbours and given a width in
cells (three at the least), added from **Edit Dock**'s table, moved, carried and resized like a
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

**Display**:
The X11 Display is a **pane**, held full size in the **Display place** (ADR 0055); there is no
Display page kind. The Assistant is no pane either: it is the **AI page** (ADR 0043).

**Display place**:
A place of its own in the stack for Linux apps' screen (ADR 0055): added from its **place glyph** in
**Overview**, it stands among the Workspaces wherever it is dragged, is passed as
one more stop by the moves through the stack (up and down Below Home, sideways Beside it), and has a
row in Overview, whose menu removes it. It is named Display and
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
on every Workspace. The one that takes the focus comes over the others.
_Avoid_: Home float, floating pane

**Full screen**:
A pane's state that hides the bar for that pane, leaving a handle; its ground runs to the screen's
edges, its text clear of the camera. Also the setting that hides Android's bars: the top bar then
stands beside the camera, and with none the panes start at the screen's top.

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
another Workspace. Carried into a window or a Workspace with nothing in it, it settles there full size
by itself (2026-12-23).
_Avoid_: pan mode, map mode, overview

**Overview**:
The stack seen whole: one row each for Home and every **Workspace**, a small card per pane. A card
dragged to another row moves the pane there; dropped onto another card, the two become tabs. A held
Home page or Workspace row is carried to another place in the order, a **Workspace** is renamed or
closed whole from its row's menu, and a + after Home's last page adds one (2026-12-24, the jobs of edit
mode's pages view, which is gone).
Opened by a hold on the Dock's empty room, a tap on the place badge, the Dock's Overview button,
leader+Tab or a pinch on Home's free area; there is only this one (code: `overview/StackOverview`). Its header holds a **place glyph**
for the **AI page** and the **Display place** while each is out of the layout. A hold opens the
launcher's rounded menu card, the one an app's hold opens.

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
drag while it is selecting text, a held finger is the program's mouse, or a program asked for touch
reports. A program that tracks the mouse gives the swipe away unless the pane's pill or card sends it
the swipes (**Send swipes to program**, kept with the pane), or there is no window to go to. Settings'
Swipe on the terminal to switch windows turns the row swipe off.
Terminals only, and an extra: the **control bar** moves between windows over everything, and a
Linux app's pane, the Display and a **Float** keep their own swipes. A screen reader gets Next window
and Previous window on the terminal instead.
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
**AI page** left of Home 1) with a tick and a hint that fades; a hold is its **Button hint**.
A tap on the place badge opens **Overview**, to stay. Spec:
`project-docs/active/terl-switcher-auto-trackpad-2026-11-29.md`; code: `controlbar/Switcher`.
_Workspace navigation (2026-12-09): the joystick and the navigator's map (#495) are gone; a pane
moves to another Workspace by a drag in Overview. Planned, not built: Overview opens in the command
palette's frame (`project-docs/active/workspace-navigation-2026-12-09.md`)._
_Avoid_: Workspace list (the retired sheet), page switcher (the extra-keys key), recents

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
new pane is a window of its own. **One Linux app at a time** (Settings, Linux apps) gives each Linux app a
window of its own whatever Auto tile says, and nothing opens beside one unasked; panes already placed stay. Panes pushed aside by a resize (**Fit panes** off) stay inside their own window. The Dock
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
sideways. A Workspace is moved by dragging its row in **Overview**; the waiting one stays last.
_Avoid_: Workspace axis, orientation (the phone's)

**Workspace Trackpad mode**:
A mode of the whole **Workspace**, turned on from the **control bar** or `mouse.toggle` and left the same
way or by Esc (ADR 0046): one cursor drawn over every pane, moved by a finger anywhere in the
Workspace; the pane under it gets clicks, drags and scrolls (Linux apps as pointer events,
terminals as mouse events), and holding it on a pane's titlebar picks the pane up. The bar, the
keyboard and the gaps stay direct touch; Home stays touch. Off when the launcher
starts. Per app, Linux apps choose only Touch or Direct. With the Display in front `mouse.toggle`
opens its touchpad in the keyboard's place instead (`DisplayTouchpad`). Spec: `project-docs/active/terl-switcher-auto-trackpad-2026-11-29.md`.
_Avoid_: mouse mode (the terminal's own, retired 2026-12-26), touchpad, Trackpad (as a per-app value)
