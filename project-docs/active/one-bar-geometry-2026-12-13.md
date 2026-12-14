# One owner for the bars' Corners, Margin and Form (2026-12-13)

Confirmed by the developer on the grill board (`.grill/dock-bar-geometry`, three rounds). Built on
`feat/one-bar-geometry`.

## Why

Two editors wrote two sets of numbers. Edit mode wrote the Look's Corners (`terl.look.corners`), the
one Margin (`terl_windows_gap`) and Form (`app_launcher_dock_style`). The Appearance editor wrote the
old Corners (`surface_base_corner_radius`), the old Margin (`surface_base_side_gap`) and own values per
bar. The Dock read the Look's Corners and the one Margin; the keyboard read the old Margin and the old
Corners through the sheet glass; the top bar kept a fixed 12 dp side gap. Inside the Dock three corner
rules mixed, and an item at a group pill's end could cross the pill's curve.

## Where the numbers live

- Corners, Margin and Form keep one number each. Edit mode's Global card is the only place to edit
  them, named **Corner radius**, **Margin** (was "Padding") and **Form** (moved from the Dock card).
- A Settings row that held one of them opens edit mode's Global card.
- Corners reaches the Dock, the rail, the top bar, the keyboard and the windows (windows may still
  hold their own, decided 2026-12-12).
- Margin is the air from the screen edge round the Dock, the top bar, the floating keyboard and the
  windows.
- Form shapes the Dock, the rail, the top bar and the keyboard.

## What Form does

| | Floating | Docked |
|---|---|---|
| Dock (portrait) | A card, Margin from the sides and bottom, Corners on all four corners. Margin 0 touches the edges and stays round. | Flush to the sides and bottom, on Android's navigation. Square bottom, Corners at the top. |
| Rail (landscape) | A card, Margin from its side, top and bottom. | Flush to its side, top to bottom. Square on the screen's side, Corners on the inner side. |
| Top bar | A card under Android's status bar, Margin from each side. | One band from the screen top, behind Android's status bar, full width. Square top, Corners at the bottom. |
| Keyboard | A card, Margin from the sides. | One sheet with the Dock (docked-one-sheet, unchanged). |

Only Docked is flush: Margin 0 no longer makes a Floating bar flush. Content in a Docked rail or top
bar keeps clear of the camera cutout; only the glass reaches behind it.

## Inside the bars

- **Inside air:** one number in code for both bars, the same on all four sides, 4 dp (the Dock's top
  and bottom air before; rows keep their height). Not a setting.
- **Every piece's corner:** the card's corner less the inside air, on all four corners, wherever the
  piece stands; at least 4 dp, at most half the piece's height. The Workspaces item, the window
  tabs, the lit tab, group pills and the pinned apps alike. A piece inside a piece takes its
  parent's corner less their gap.
- **Docked:** the pieces keep the inner corner on all four corners, the square side too.
- **Item at a pill's end:** every kind of item starts past the pill's curve. The pad comes first; the
  item drops its % or shrinks a step to fit.
- **Readings on one line** share one size and drop their % together, as before.

## What goes

- Old Corners `surface_base_corner_radius`, its cap 40 and the "auto" corner (`launcherctl look
  --corners auto` stops taking it).
- Old Margin `surface_base_side_gap`.
- Own values: Dock and status corner, Dock, status and keyboard inset.
- The Appearance editor's Corner radius, Margin and Style rows.
- `TopStatusBar.SIDE_MARGIN_DP` (12 dp) and `DockLayoutPolicy.DOCKED_MIN_SIDE_INSET_DP` (16 dp).
- Margin 0 as a flush trigger.

## Existing installs

Keep the Look's Corners and the one Margin, as the Dock shows them. The old numbers are dropped
without a notice; the keyboard's and the top bar's side gap may move once to match the Dock. The
reset number (`AppearanceReset.NUMBER`) stays.

## Not decided, on purpose

- The Appearance editor's other rows (wallpaper, theme, glass) and whether it stays at all.
- The Workspaces item's name cut short ("Worksp…") at three cells: a separate fit question.

## As built (2026-12-13)

- The old Corners and Margin readers (`getSurfaceGlobalValue`, `getSurfaceValue`, the Look grid's
  Corners and Margin cells, `launcherctl look`) read and write the two numbers; the old keys and
  grid cells are deleted once (`dropOldShapeKeys`, marker `old_shape_keys_dropped_2026_12_13`).
- Flush is an edge (`ControlBarPlacement.FlushEdge`): the bottom for a Docked Dock, the rail's
  side, the top for a Docked top bar. The glass is laid past that edge (`FlushGlass`).
- The inside air is `ControlBarPlacement.INSIDE_AIR_DP` (4 dp): the Dock's ends were 6 dp, the
  top bar's 2 dp. In the least top bar (32 dp) the row is now 24 dp tall, so its items are 4 dp
  smaller than before.
- Every piece's corner is `ControlBarPlacement.pieceCornerPx`; the lit tab takes the Windows
  piece's corner less its gap.
- Kept, against the "What goes" list: `DockLayoutPolicy.DOCKED_MIN_SIDE_INSET_DP` is the old
  Dock row's icon inset, which also sizes the icon cap (`IconSizeCap`), not a side gap round a
  bar; removing it would change icon sizes. The "auto" corner's readers
  (`resolveAutoCornerRadiusDp`) stay: no store answers -1 any more, and the drawer still uses it.
- Open: a Docked rail is still placed in from the edge by the camera cutout and side navigation
  (`ControlBarLayout.railEdgeMarginPx`). The window draws behind the cutout, so on the camera's
  side the square rail stands that far off the screen edge, with wallpaper beside it. The spec
  wants the glass to reach the edge and only the content to keep clear. It needs a pong look in
  landscape before the fix. A Docked top bar in landscape likewise keeps clear of only the top
  cutout, not a side one.
