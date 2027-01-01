# Glossary: The desktop

What the words mean. How places, windows and panes work is in [their architecture page](../architecture/wall-and-workspaces.md), how to
use them in [the guide](../en/Panes_Windows_And_Sessions.md). Terms are alphabetical. `_Avoid_` lines list the words not to use for a term.

**AI page** (ADR 0043):
The Assistant as a page to the left of Home 1, switched on by `home.ai_page` or from **Overview**. Code: `TrmxWall`, `AssistantPageView`.
_Avoid_: Assistant window (retired), feed

**Auto** (ADR 0045):
The one layout of every **Workspace**: a row of **windows**, with panes split inside them. There is no layout to pick.
_Avoid_: Scrolling, Dwindle, tiling mode, layout (as a choice)

**Auto tile** (ADR 0050):
A **Workspace**'s switch. On, a new pane splits the focused one; off, it opens as a window of its own to the right. Code: `WindowPlacement`.
_Avoid_: auto layout, dwindle (the retired layout), tiling mode

**A–Z index** (ADR 0051):
A Dock item with the letters of the alphabet: a finger on a letter fans out its apps, and letting go on one opens it. Code: `AzEngine`, `AzFold`.
_Avoid_: A-Z strip, alphabet bar (the old whole-row form), side Alphabets row

**Display**:
The X11 Display's pane, which shows every X11 app in one picture. It stands in the **Display place** if there is one.

**Display place** (ADR 0055):
An optional place among the Workspaces that holds Linux apps' screen: one pane, full size, with no number. The user adds it in **Overview**.
Code: `TilingStack.isDisplayPlace`.
_Avoid_: Display page, Display Workspace, Workspace 0

**Drawer**:
The list of all apps, opened by a swipe up on Home's empty space or a Dock button. Code: `AppDrawerController`.

**Drawer capsule**:
The one capsule at the bottom of the drawer: the search field, and the **section switch** or a clear button. Code: `AppDrawerCapsuleLayout`.
_Avoid_: search bar (the stacked drawer's), toggle

**Fit panes** (ADR 0069):
A **Workspace**'s switch. On, a dragged border gives one side what the other loses; off, a window's outer border pushes the panes beyond it aside.
Code: `Windows.Metrics.trades`.
_Avoid_: fit width, push mode

**Float**:
A **pane** that floats above the tiles of one **Workspace** or one **Home page**. Pin keeps it on every Workspace.
_Avoid_: Home float, floating pane

**Full screen**:
A pane that fills the screen with the Dock away. Also the setting that hides Android's bars.

**Home**:
The top of the stack, above Workspace 1. The home press goes there.

**Home page**:
One page of **Home**: app icons, folders and widgets on one grid.

**Landing frame**:
The one frame shown while a **pane** is carried: where it will be if the finger lets go now. Code: `LandingPlan`.
_Avoid_: drop zone, lit zone, ghost, drop preview

**Navigation mode**:
A mode in which panes take no input: one finger slides over all places as one picture, and a long press picks a pane up. Code:
`NavigationGesture`.
_Avoid_: pan mode, map mode, overview

**Overview**:
All places at once: a row for Home and for each **Workspace**, a card for each window. It is where places are added, moved, renamed and
closed. Code: `overview/StackOverview`.

**Page transition**:
There is no choice: every move through the stack has one motion, and a short fade with Android's Remove animations. Code: `StackMotion`.

**Pane** (ADR 0054):
One shell or one Linux app. Panes stand in **windows**. Code: `TilingPane`, `PaneKind`.
_Avoid_: session (no user word), window (that is the group of panes)

**Pane picture**:
A small still of a **pane**, shown on its card in **Overview**. Not live. Code: `PanePictureStore`.
_Avoid_: thumbnail, screenshot, live preview, window picture

**Place glyph**:
The round sign in **Overview**'s header for a place that is not there yet: the **AI page** or the **Display place**. A tap or a drag puts it
there. Code: `PlaceGlyphs`.
_Avoid_: tray, chip, palette (the command palette)

**Row swipe** (ADR 0050):
A clearly sideways swipe on a terminal's text, which moves one **window** that way. Code: `RowSwipePolicy`.
_Avoid_: body swipe, page swipe

**Saved Workspace**:
A **Workspace** kept with its panes, layout and folders, and managed in **Overview**. Code: `SavedWorkspace`.
_Avoid_: saved session

**Section switch**:
The capsule with the drawer's two section names. Code: `AppDrawerSectionSwitchView`.
_Avoid_: pill (the dictation pill), tabs, toggle

**Switcher**:
The code behind the Dock's four-arrow button: a flick moves the focus one pane, a tap enters **navigation mode**. Code: `controlbar/Switcher`.
_Avoid_: Workspace list (the retired sheet), page switcher (the extra-keys key), recents

**Tab group**:
Several **panes** that share one tile, one shown at a time, with their tabs on the **titlebar**. Code: `TileGroup`.
_Avoid_: tabbed tile (Dwindle's word), stack (panes top over bottom in a column), tabs (for the group)

**Window** (ADR 0054):
One phone-sized group of **panes** in a **Workspace**. The phone rests on one at a time. Older decisions and specs call it a bay. Code: `Windows`.
_Avoid_: bay (the code's word until 2026-12-12), screen (the phone's display), group (that is a **Tab group**), frame, column

**Workspace**:
One numbered place of **windows**. Workspaces stand one under another, and an empty one always waits at the end. Code: `TilingWorkspace`.

**Workspace place** (ADR 0052, `workspaces.place`):
Whether the Workspaces start below Home or beside it. Code: `StackAxis`.
_Avoid_: Workspace axis, orientation (the phone's)

**Workspace Trackpad mode** (ADR 0046, `mouse.toggle`):
One cursor over every pane of a **Workspace**, moved by a finger anywhere in it. On screen it is Trackpad. Code: `WorkspaceTrackpad`.
_Avoid_: mouse mode (the terminal's own, retired 2026-12-26), touchpad, Trackpad (as a per-app value)
