# A single window without a frame (2026-12-16)

Decided in the grill of 2026-12-16 (board session "A single window without a frame", 17 questions,
confirmed with the go-ahead to build). A window of one tile shows its terminal or Linux app edge to
edge, as Termux does; the first split brings today's frames back.

## When a window goes bare

| Window holds | Looks |
|---|---|
| One pane | Bare |
| One tab group, alone | Bare, its tabs on the title line |
| Two or more tiles | Today's frames on every tile |
| A Float | Always framed |
| A pane maximised in a split | Framed, as today |
| A Linux app (Wayland, X11, the Display) | Same rules as a terminal |

- Every new window and every new Workspace starts bare.
- The first split frames every tile of that window; back to one tile, it is bare again.
- Settings: **Frame a single pane** ("Show the border and title bar when a window holds one pane."),
  Edit mode › Workspace › Shape, under Title bar position. Off (bare) for new installs; existing
  installs are pinned on (framed) once, by `PaneLookPin` with its own marker (an install that already
  adopted the shipped defaults would never run them again). A `Notes:` line names the switch.
- Only where one window shows at a time (a phone, portrait). A wide view that shows windows side by
  side keeps them framed.

## How a bare window looks

- No rim, no corners, no margin. The window's ground runs edge to edge, behind both bars and round
  Floating's bars (no wallpaper strips).
- Text sits about 2 dp from the screen's sides.
- **Only lines that scrolled away run under the top row.** The screen the shell and programs see
  always starts below the bar, so the bar never resizes the shell. Full-screen programs (alternate
  screen) show plain ground under the bar. Built in the app alone; no shell config is touched.
- **Docked:** old lines show in the top row's round bottom corners. Below 5 dp the row's bottom
  corners are square and the text is cut straight.
- **Live glass** is followed as it really runs (`LiveBlurPolicy.live`), not the switch alone. While it
  runs, old lines show through the top row, blurred, on Floating and on Docked. While it is out,
  Floating's text starts below the bar (Docked keeps its corners).
- Old lines stop at the bottom of Android's status bar, never under the clock.
- Text never runs under the Dock.
- **Linux apps** start below the bar, never under it; the bar and its corners show plain ground.

## The title line

| Title bar position | Bare window | Framed panes |
|---|---|---|
| Top | A thin line joined under the top row, same glass, hairline between | Today's title bar on each pane's top |
| Bottom | A thin line joined to the top of the Dock | Today's, on each pane's bottom |
| Off (new) | No line | No title bars; rim and corners stay; keys and Overview move, tab and close |

- The line holds what a title bar holds: the name or the tabs, and the pane pill.
- When the bar it joins holds nothing, the line stands alone in that bar's place: under Android's
  status bar at the top; on the keyboard or the screen's bottom edge at the bottom.
- Needs attention / finished: the bell or tick sits on the line before the pill, and the line glows
  amber. With Off, the Dock's window pip carries it (it already does).
- Floating (carried over from Docked, not asked): the line joins the floating top row's card, in the
  same glass.

## Motion

| Change | What moves |
|---|---|
| First split | One motion: text slides out from under the bar, margins and corners grow, the rim fades in, the new pane opens; the app's split timing |
| Back to one tile | The same, reversed; old lines go back under the bar |
| Swipe between a bare and a split window | The title line slides out from under the top row with the finger, by a clip, no layout per frame; a swipe let go puts it back |
| Live glass starts or stops | The band of old lines fades in or out; the shell is not resized |

## Left open on purpose

- Exact timings and easing: the app's split motion, tuned on pong.
- How many old lines the band holds: follows the bar's height and the text size.
- Edit mode's miniature shows the bare look when the switch is off; how it draws it is a build detail.
- Home and its Floats are not touched.

## Build notes

- Slice 1 (2026-12-16): the switch, Title bar Off, the rule, and the bare geometry. Windows stand a
  screen apart while single windows are bare (`Metrics.withBare`), so a bare window's reach never
  covers its neighbour mid-swipe; framed-only layouts keep the tiles' gap between windows.
- Owed to slice 2: the glass's bend still draws a faint 1 px edge on a bare pane's sides and bottom
  (`PaneLook.trmxGroundSpec`); the ground behind both bars; the history band; Docked corners.
