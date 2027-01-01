# The wall and the Workspaces

How places, windows and panes work now, for someone changing their code. What the user sees is in
[the guide](../en/Panes_Windows_And_Sessions.md), why it is so in [the decisions](#decisions), the words in
[the glossary](../glossary/desktop.md). Change this page in the commit that changes what it says.

Sideways is always **windows** (on Home, pages), up and down is always **Workspaces**, and inside a window are its
**panes**. One exception: with the Workspaces set beside Home, Workspace 1 stands right of Home's last page (`StackAxis`). Older specs and decisions say bay for a window, and window or tile for a pane.

## Before you change it

- **One class says where a place is, and everybody asks it.** `StackAxis` has the axis, `PlaceMap` the lines Overview
  draws, `WallMap` the part of the wallpaper a place shows. `PlaceMapTest` holds the first two together.
- **A Workspace's position is not its number on screen.** The Display place stands in the same list without a number.
  Show `TilingStack.shownNumber`, never the level.
- **An empty Workspace always waits at the end**, and one that empties anywhere else goes at once: the numbers below it
  change. Keep a pane's id across a step, not a Workspace's number.
- **A number one phase predicts and a later one settles needs one owner.** The landing frame runs the real drop on a copy
  (`LandingPlan`, `PaneDrop`, `ShownLayout`), so what is promised is what is given. Two formulas for one size once
  resized every terminal twice on a slide.
- **A slide resizes no terminal.** A page is sized for its own rest (`place/PageRoom`), written at rest only. With Motion log on,
  `chrome/MotionInvariants` checks this for the slide between Home and the Assistant's page only. Nothing checks a Workspace's slide: look for `pty-resize` in the log yourself.
- **`TilingDesktop` and `TilingDesktopView` are 7,600 and 9,500 lines.** Rules go in the pure classes of `tiling/`, which have tests.

## Parts

| Part | Owns |
|---|---|
| `tiling/TilingStack` | The model: Home's pages, the Workspaces, whose each pane is, and where focus is. No Android |
| `tiling/Windows`, `tiling/WindowPlacement` | A Workspace's row of windows: splits, pushes and trades, and where a new pane goes |
| `tiling/ShownLayout` | What a page shows of it: maximised, folded into tabs, shortened by the keyboard, bare |
| `tiling/desktop/TilingDesktop` | Joins the model, the view and the activity |
| `tiling/desktop/TilingDesktopView` | Draws the places and reads the finger. The places move by one number, the position; a Workspace's windows by their row's own scroll |
| `tiling/desktop/PaneResidency`, `glass/GlassResidency` | Which places and panes hold views and live glass |
| `tiling/desktop/StackMotion` | The one timing and curve for every move |
| `wall/PaneWallController`, `wall/PaneWallLayout` | Home's pages and the Assistant's page beside them |
| `overview/` | Overview. Its rows come from `PlaceMap` |
| `terminal/inappkeyboard/KeyboardOwner` | Who raised the keyboard, and so who lowers it |

## Windows and panes

- With Auto tile on, a new pane splits the focused one along its longer side, until the window holds 3 panes (4 when it is
  wider than tall). Then, and always with Auto tile off, it opens a window to the right.
- As many windows show as fit at 480 dp each, and the view rests on whole ones.
- With Fit panes on, a border trades space between its two sides. Off, a window's outer border pushes: the pane behind the finger
  grows, and the others slide aside at their own size, cut and faded at the edge. At least 28 dp of a pushed pane stays in view.
- A shell hears of its new size once, when the finger lifts.
- **One pane alone is bare** unless Frame a single pane is on: no rim, no corners, its ground to all four edges, its title
  on the bar beside it (`controlbar/TitleLine`). Only lines that scrolled away run under the top bar, so the bar never resizes the shell.
- A title bar takes the colour of the content's row that touches it. `SteadyRow` holds that colour, because rain or a video made it blink.
- **Folded into tabs, every pane is as wide as the screen**, and those behind wait at that size, so changing resizes nothing (`KeyboardFold`). The room for the tabs belongs to the Workspace, whatever is in front.
- A Linux app outlives the launcher. `LinuxWindowReturn` puts a running one back in the pane it had.
- **The Display place** holds one pane, full size. It is never split, floated or a target of a drop.

## The finger

- `touch/ScreenDrag` is the one way a finger outside the panes moves the screen: from the Dock, its top row or a title bar.
  One drag is one place or one window. `ScreenDragPolicy` decides whether it lands.
- On a title bar a finger that rests 180 ms first picks the pane up; one that sets off at once swipes (`TitleBarIntent`).
- A flick on the four-arrow button and the keys' pane focus are one rule, `TilingDesktop.moveFocus`. Neither makes a Workspace.
- While a pane is carried there is one landing frame, and it shows the result, never a zone. Held at an edge for 600 ms, the
  view goes one place on. Nothing can be carried onto Home.

## The keyboard

**Whoever raised it lowers it.** Raised by the user, it stays up through windows closing, a trip to Home, and a restart.
Raised by a field, the palette or a search, it goes when that ends. Put away by the user it is away for now: a tap on a
terminal brings it back, but a tap that only moves focus to another pane does not. `KeyboardOwner` has the table. Don't hide the
keyboard from anywhere else: tell the owner what ended.

With it up and Fold panes into tabs off, every pane keeps its place and width, and all get shorter, to end at the keyboard. Folded, only the pane in front is
shortened, and the others keep their size behind it. `KeyboardFold` decides both.

## What must stay fast

- **Lay nothing out while something moves.** Every place and page is moved by translation. A push is drawn from samples
  worked out as it begins (`PushPreview`).
- **Build no views in a slide's first frame.** A neighbour a step makes gets its views when the slide settles
  (`153fbb5763`: 23 ms on a Nothing Phone 2), and so does the work of a lift (`01998ea514`: 14 ms).
- **Take no picture of a terminal under a finger.** It waits for the next rest (`da8d645367`: 30 ms). Work nobody waits for
  asks `window/UserMotion` or goes in `window/IdleSteps` (`238c513fb5`).
- **Get ready on the press.** Overview is built while the finger is down and dropped if no tap comes (`5453e66e16`).
- **Draw a pane once while glass over it moves** (`50794ee913`), and once while it rides the keyboard (`09d7f0be8e`).
- **Lay the desktop out only for a change something stands against** (`09637de34f`: up to three layouts in one slide).

## Tests and tools

The pure rules are tested in `app/src/test/java/com/termux/app/tiling/`. `launcherctl motion-log dump` prints the last 2,000 motion
events, and `project-docs/verification/motion-invariants.sh <serial>` fails on a broken rule in the slide between Home and the
Assistant's page.

## Decisions

| For | Read |
|---|---|
| Every shell is a pane in one stack of places | [0037](../adr/0037-every-shell-and-app-is-a-pane.md) |
| A Workspace is a row of windows, and where new ones go | [0048](../adr/0048-a-workspace-is-a-row-of-windows.md), [0050](../adr/0050-new-windows-split-where-you-are.md) |
| Trade or push | [0069](../adr/0069-a-resize-trades-space-and-pushing-is-a-switch.md) |
| Resize on pause, not live | [0019](../adr/0019-a-pane-resizes-on-pause-not-live.md) |
| The words and the actions' ids | [0054](../adr/0054-three-words-one-action-set.md) |
| The Display place | [0055](../adr/0055-the-display-has-a-place-of-its-own.md) |
| Trackpad, and moving from the Dock | [0046](../adr/0046-trackpad-is-a-workspace-mode.md), [0073](../adr/0073-the-dock-is-how-you-move.md) |
| A place has a fixed part of the wallpaper | [0097](../adr/0097-a-place-is-a-column-and-a-row.md) |
| One frame order, one writer | [0028](../adr/0028-one-frame-pipeline-a-view-property-has-one-writer.md) |
