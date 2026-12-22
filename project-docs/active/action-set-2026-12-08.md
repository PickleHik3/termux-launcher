# One action set: Workspace, Window, Pane (2026-12-08)

The launcher's actions (the registry's tools: keys, extra keys, Dock buttons, the palette,
bindings) grew in three eras: v1's classic panes and sessions, Terl's scrolling columns, then
Terl's bays. Each era added ids and none retired the last era's, so the list carried dead tools
(Centre column), tools whose effect the bays removed (Join or leave column), five ids for one
Overview, and four words for the same three things.

Decided with the developer on 2026-12-08 (ADR 0054):

- The multiplexer has three words only. **Workspace** (a numbered screen of windows),
  **Window** (one phone-sized screen of panes: Terl's bay, v1's window), **Pane** (one shell or
  Linux app: Terl's tile, v1's pane). Session, column, bay and stack are not user words.
- Classic mode is retiring: actions that only the classic panes run are cut; an action both
  modes have is one id that does the right thing in either.
- An action's id, its Java constant and its title use the same words
  (`pane.width_increase`, `TOOL_PANE_WIDTH_INCREASE`, "Increase pane width"). A stored old id
  keeps working through one alias table, termux-shared `tools/ToolAliases`, and nowhere else.

The scripting API (`/v1/panes`, `/v1/windows`, `window.open`, `window.focus`,
`window.close_by_id`, `pane.open|list|info|focus|close|write|read|set_size|text_field`,
`agent.*`, `shell.*`, `clipboard.write|read`, `workspace.save|load|list|delete`) is out of this
pass: outside scripts, tlstore and the Linux app runners call it, and under Terl its "window"
is a pane. Renaming it is its own change with its own compatibility plan.

## The set

### Workspace

| Id | Title | Was | Terl | Classic |
|---|---|---|---|---|
| `workspace.next` / `.previous` | Next / Previous Workspace | `workspace.next/previous`, `session.next/previous` | the place below / above | next / previous session |
| `workspace.go.N` | Go to Workspace N | same | | |
| `workspace.auto_tile` | Auto tile | `workspace.layout.toggle` | | |
| `overview.toggle` | Overview | `session.browser`, `session.panel`, `app.open_drawer`, `workspace.picker`, `workspace.save_prompt` | Overview | Overview |

### Window (Terl: a bay)

| Id | Title | Was | Terl | Classic |
|---|---|---|---|---|
| `window.new` | New window | `window.new_bay`, `window.new_left`, classic `window.new` | a full-screen window right of this one | a new window in the row |
| `window.next` / `.previous` | Next / Previous window | same ids (under Terl they moved focus a tile) | the window right / left (the row swipe) | next / previous window |

### Pane (Terl: a tile)

| Id | Title | Was |
|---|---|---|
| `pane.new` | New pane | Terl's `window.new` (split where you are, ADR 0050), `session.new` |
| `pane.split` / `.split_other` | Split pane / Split pane the other way | `pane.split`, `window.split`, `pane.split_vertical`, `pane.split_horizontal` / `window.split_other` |
| `pane.close_focused` | Close pane | `pane.kill_focused`, `window.close` (under Terl it closed the tile) |
| `pane.focus_left/right/up/down` | Focus pane left / right / up / down | Terl's `window.previous/next` (focus), `window.focus_up/down`, `pane.focus_direction` |
| `pane.focus_first` / `_last` | First pane / Last pane | `window.focus_first/last` |
| `pane.go.N` | Go to pane N | `window.go.N` |
| `pane.move_left` / `_right` | Move pane left / right | `window.move_left/right` |
| `pane.move_up` / `_down` | Move pane to the Workspace above / below | `window.move_up/down` |
| `pane.send.N` | Send pane to Workspace N | `window.send.N` |
| `pane.width_increase` / `_decrease` | Increase / Decrease pane width | `window.wider` / `window.narrower` |
| `pane.height_increase` / `_decrease` | Increase / Decrease pane height | `window.taller` / `window.shorter` |
| `pane.size_next` / `_previous` | Next / Previous pane size | `window.width_next/previous` |
| `pane.fit` | Fit panes | (new 2026-12-17; the Workspace's switch since 2026-12-22) |
| `pane.maximise` | Maximise pane | `window.full_width` |
| `pane.fullscreen` | Full screen | `window.fullscreen` |
| `pane.float` | Float pane | `window.float`, `pane.toggle_float` |
| `pane.pin` | (no row: a binding only) | `window.pin` |
| `pane.pop_out` | Pop out pane | `window.pop_out` |
| `pane.tab` | Tab with neighbour | `window.tab` |
| `pane.rename`, `pane.rename_prompt` | unchanged | |

`pane.new`, `pane.split`, `pane.close_focused` and `pane.focus_*` also run under the classic
panes (a new pane there is a split). Every other pane action is the Terl desktop's.

### Cut

| Id | Why |
|---|---|
| `window.centre` | Dead since the bays: the view rests on whole windows, nothing to centre. |
| `window.consume_left`, `window.consume_right` | The bays give a column's every pane its own place, so joining or leaving a column changes nothing on screen. |
| `pane.focus_direction`, `pane.resize`, `pane.layout`, `pane.next_layout`, `pane.equalize`, `pane.rotate`, `pane.move_to_edge`, `pane.consume`, `pane.expel` | Classic split-tree layout. Terl's are Auto tile, the pane moves and the size steps. |
| `terminal.toggle_scratchpad` | Classic's scratchpad pane; Terl's Pop out pane is the same idea. |
| `window.move`, `window.rename_prompt` | Classic window row. (`window.move_left` and `window.move_right` are aliases of `pane.move_left` and `pane.move_right`, above.) |
| `session.clone_current`, `session.close_current`, `session.rename_prompt` | Classic sessions; the word retires. |
| `app.close_drawer` | Closed the legacy Sessions sidebar; Back closes any sheet. |
| `pane.root_shell` | Cut with the Dock editor polish (2026-12-08): `su` in any pane is the same shell. The root lane's other actions stay. |

Kept as plumbing, offered by no list, no chord and no picker: `window.select`, `window.rename`,
`session.rename`, `session.rename_at_index`, `session.activate_by_index`. The palette's rows for
open windows and sessions run them, and a binding line or an extra key may still name them.

A cut id with an obvious successor is an alias (`window.close` → `pane.close_focused`); the rest
resolve to nothing, so a stored key naming one does nothing, as an unknown id always has.

## Default chords (Terl table)

Leader+Enter New pane, leader+Shift+Enter New window, leader+W Close pane, leader+arrows focus
a pane, leader+[ and ] Previous and Next window (freed by the column join), leader+Home/End the
first and last pane, leader+Shift+arrows move the pane, leader+J split (Shift: the other way),
leader+R pane size (Shift: back), leader+minus/equals pane width (Shift: height), leader+N /
Shift+N Workspace N / send the pane there, leader+PageUp/PageDown the Workspace above and below,
leader+T Auto tile, leader+V float, leader+F full screen (Shift: maximise), leader+G tab,
leader+O pop out, leader+Space search, leader+Tab Overview, leader+comma edit mode. Leader+C is
free.

## How old ids resolve

`ToolAliases.canonical(id)` maps an old id to its successor (one step, never a chain), with the
`window.go.N` and `window.send.N` prefixes. `canonical(id, direction)` resolves the directional
tools: `pane.focus_direction` to `pane.focus_<dir>`, `pane.move_to_edge` to `pane.move_<dir>`,
`pane.resize` left/right to `pane.width_increase` and up/down to `pane.height_increase`.
`canonicalSpec` does the same for an extra key's `tool:<id>[:args]`, the bare `tool:x:left` form
included. The dispatcher, the bindings parser, extra keys, Dock buttons (`DockAct.action`), the
Dock picker and the help copy all go through it; `isRetired` keeps old ids out of every list.

Under Terl a bindings-file line naming `pane.split_vertical` or `pane.split_horizontal` is skipped
(the classic orientation splits had their own chords, Ctrl+Alt+V and H), so an old file cannot
take Leader+V from Float. With Terl off the same line splits.

## What changes for a user

- Under Terl, `window.new` opens a new window (a bay) and `window.next`/`previous` step windows
  (they moved focus a pane before). Leader+[ and ] are Previous and Next window.
- `workspace.next`/`previous` always step Workspaces; the beside/below variant is gone.
- Classic loses the cut tools and the digit chords; Ctrl+Alt+V is free with **Multiplexer** on.
- Every Terl pane action is filed under Pane in the palette and Settings (they were under Window),
  so the Home palette leaves them out with the other pane actions.

## Not in this pass

- The Terl chrome's own words (the titlebar's window card and window menu, "window" in the marks
  line, notices) still say window for a pane. A string sweep follows this one.
- `wall.*` (Go to Home, Terminal, Display, Assistant) is the Home wall's, not the multiplexer's.
- The scripting API, above.
- The shipped extra-keys row (`TermuxPropertyConstants.DEFAULT_IVALUE_EXTRA_KEYS`) still names
  `tool:session.browser` and `tool:session.new`; they run through the aliases. Changing the string
  moves the "is this the shipped row" comparisons, so it waits for its own change.
- Home is still "widgets" in code (`wall.widgets`, the `widgets` page id); renaming it needs an
  alias for the stored value and is the next slice.
