# Command palette and actions

The command palette is the launcher's one search: apps, actions, contacts and your open windows in
one list, from the terminal and from Home. The same actions sit behind keyboard shortcuts, extra keys and keyboard swipes, so this
page also lists every action id you can use in those places.

## Open it

- Swipe up on the space bar of the [built-in keyboard](Keyboard.md).
- Press `Ctrl+Alt+Shift+P`, or `Ctrl+Alt+Space` then `P`. With the tiling desktop on, press the
  leader and `Space` or `Shift+P`, or tap search on the control bar.
- Hold the terminal, tap **More**, then **Command palette**.
- On Home, swipe up on the page's free area (anywhere but a widget or the dock). The palette and the keyboard open together, and both
  close on **Esc**, on a tap outside, or once the action is done. With the
  [keyboard always on](Widgets.md#keyboard-always-on), just start typing: the palette opens with
  what you typed. With the tiling desktop on, typing on Home always opens it.

With the tiling desktop on, the palette opens inside the control bar, whose glass grows upward to
hold it. Without it, the palette stands on its own glass above the dock and the keyboard.

## Use it

- Type to filter. Matching is fuzzy and also looks at action ids and shortcuts, so `split`,
  `pane.split` and `ctrl+alt+enter` all find **New pane**.
- Actions, apps and contacts share one list, ordered by how well they match: an exact name first,
  then names that start with what you typed, then a word that does, then anything containing it,
  then looser matches. Among equally good matches, what you use more often comes first, and with
  no history apps come before actions and actions before contacts.
- The palette remembers what you picked for a search. Type the same thing again and that row is
  first, whatever else matches; if you picked different rows for it, the latest one leads.
- Start with `>` to search actions only, without apps or contacts: `>split` lists just the pane
  actions, and `>` alone lists every action by category. **Enter** never sends a `>` search to
  the shell.
- What you type shows on the palette's bottom line, beside the keyboard. Results are one column
  of rows over it: the best match is the row right above that line, and the rest stack upward.
- **Enter** runs the selected row, which starts as the best match. **Up** selects the row above
  and **Down** the row below; **Left** and **Right** move the caret in what you typed. **Esc**
  closes.
- With nothing typed, the palette shows the rows you use most, **All apps** among them. Over them,
  on the palette's top edge, stands the Glance line: the date and the weather now, and the one thing that matters most, such
  as your next event. Tap the event to open it, or the date to open the calendar. The line leaves
  when you start typing. To hide it, hold it and tap **Hide Glance**; **Settings › Search › Glance
  in search** brings it back.
- If nothing matches, **Enter** runs what you typed in the shell.
- Rows marked **›** open a list of choices (a layout, an edge). Some rows ask you to type a
  value, such as a new window name, then **Enter** applies it.
- Actions that end shells (**Kill focused pane**, **Close window**, **Close session**) ask first.
- An action that cannot run right now stays in the list, greyed, with the reason, for example
  "Unavailable: compatibility mode is on" when **Multiplexer** is off.

Besides the actions, the palette has three sections of its own:

- **Apps**: the best matches while you type, the terminal, Linux apps and Android apps each in
  their own group. A row says what a tap does, or shows any shortcut bound to it. Hold a row to bind a key to it (see
  [Custom keybindings](Custom_Keybindings.md#bind-from-the-palette)).
- **Sessions**: two rows per session, one to switch to it and one to rename it.
- **Keyboard**: a row per keyboard type and, once you cycle through more than one layout, a row per
  layout, with the one in use marked.

### On Home

On Home the palette adds a **Home** section with **Add widget**. Without the tiling desktop it also
has **Open terminal here** (a [Home float](Panes_Windows_And_Sessions.md#home-floats) on this
page), **Go to Terminal**, **Minimise all floats** and **Restore floats**. Actions that work on a
terminal pane (its text, splits, clipboard and mouse mode) show only while a terminal is in front.

**Windows** lists every open window by name: with the tiling desktop on, each with its Workspace;
without it, the windows of the current session, and each Home float with its page. Pick one to go
to it.

The shorter **Terminal actions** sheet (`Ctrl+Alt+M`, or hold the terminal and tap **More**) has
**Command palette**, **Select URL**, **Share transcript**, **Appearance**, **Wallpaper** (pick a
new one), **Show wallpaper** or **Hide wallpaper**, **Style** (when Termux:Styling is installed), **Settings**, **Reset** and
**Kill process**.

## Action ids

Every action below can be bound in `~/.termux/termux-launcher-bindings.conf`, put on an extra key as
`tool:<id>` (with arguments as `tool:<id>:name=value`), or put on a keyboard swipe as
`tool:<id>` (no arguments). The title is what the palette shows. Shortcuts marked "on" or "off"
apply only with **Multiplexer** on or off; see [Keyboard shortcuts](Keyboard_Shortcuts.md).
Window and pane actions need **Multiplexer** on, except **Close pane** and **Rename pane**, which
need only a running session.

### Workspace

| Id | Title | Shortcut | Terl shortcut |
|---|---|---|---|
| `workspace.next` | Next Workspace | `Ctrl+Alt+N`, `Ctrl+Alt+Down` | Leader+PageDown |
| `workspace.previous` | Previous Workspace | `Ctrl+Alt+P`, `Ctrl+Alt+Up` | Leader+PageUp |
| `workspace.go.1` to `.15` | Go to Workspace N ¹ |  | Leader+1 to 0 (1 to 10) |
| `workspace.auto_tile` | Auto tile ¹ |  | Leader+T |
| `overview.toggle` | Overview | `Ctrl+Alt+Shift+S` | Leader+Tab |

### Window

A window is one phone-sized screen of panes; a Workspace is a row of them under Terl.

| Id | Title | Shortcut | Terl shortcut |
|---|---|---|---|
| `window.new` | New window | `Ctrl+Alt+C` (on) | Leader+Shift+Enter |
| `window.next` | Next window | `Ctrl+Alt+]` (on), `Ctrl+Alt+Right` (on) | Leader+] |
| `window.previous` | Previous window | `Ctrl+Alt+[` (on), `Ctrl+Alt+Left` (on) | Leader+[ |

### Pane

A pane is one shell or Linux app. `pane.rename` takes `name` (required; empty restores the
default); the rest take no arguments.

| Id | Title | Shortcut | Terl shortcut |
|---|---|---|---|
| `pane.new` | New pane | `Ctrl+Alt+Shift+C`, `Ctrl+Alt+C` (off) | Leader+Enter |
| `pane.split` | Split pane | `Ctrl+Alt+Enter` (on) | Leader+J |
| `pane.split_other` | Split pane the other way ¹ |  | Leader+Shift+J |
| `pane.close_focused` | Close pane | `Ctrl+Alt+W` (on) | Leader+W |
| `pane.focus_left` | Focus pane left | `Alt+Left` (on) | Leader+Left |
| `pane.focus_right` | Focus pane right | `Alt+Right` (on) | Leader+Right |
| `pane.focus_up` | Focus pane up | `Alt+Up` (on) | Leader+Up |
| `pane.focus_down` | Focus pane down | `Alt+Down` (on) | Leader+Down |
| `pane.focus_first` | First pane ¹ |  | Leader+Home |
| `pane.focus_last` | Last pane ¹ |  | Leader+End |
| `pane.go.1` to `.15` | Go to pane N ¹ |  |  |
| `pane.move_left` | Move pane left ¹ |  | Leader+Shift+Left |
| `pane.move_right` | Move pane right ¹ |  | Leader+Shift+Right |
| `pane.move_up` | Move pane to the Workspace above ¹ |  | Leader+Shift+Up |
| `pane.move_down` | Move pane to the Workspace below ¹ |  | Leader+Shift+Down |
| `pane.send.1` to `.15` | Send pane to Workspace N ¹ |  | Leader+Shift+1 to 0 (1 to 10) |
| `pane.width_increase` | Increase pane width ¹ |  | Leader+= |
| `pane.width_decrease` | Decrease pane width ¹ |  | Leader+- |
| `pane.height_increase` | Increase pane height ¹ |  | Leader+Shift+= |
| `pane.height_decrease` | Decrease pane height ¹ |  | Leader+Shift+- |
| `pane.size_next` | Next pane size ¹ |  | Leader+R |
| `pane.size_previous` | Previous pane size ¹ |  | Leader+Shift+R |
| `pane.maximise` | Maximise pane ¹ |  | Leader+Shift+F |
| `pane.fullscreen` | Full screen ¹ |  | Leader+F |
| `pane.float` | Float pane ¹ |  | Leader+V |
| `pane.pop_out` | Pop out pane ¹ |  | Leader+O |
| `pane.tab` | Tab with neighbour ¹ |  | Leader+G |
| `pane.rename` | Rename pane |  |  |
| `pane.rename_prompt` | Rename pane… | `Ctrl+Alt+R` |  |

¹ Terl desktop only: listed, and run, only with **Terl desktop** on.
"On" and "off" mean **Multiplexer** on or off; the Terl shortcut column is the leader's table,
which replaces the Ctrl+Alt one while **Terl desktop** is on.

Older ids keep working wherever an id is stored (a binding line, an extra key, a Dock button, a
keyboard swipe, `launcherctl`) and run the action that replaced them: `session.new` runs
`pane.new`, `session.browser`, `session.panel`, `app.open_drawer`, `workspace.picker` and
`workspace.save_prompt` run `overview.toggle`, `pane.kill_focused` and `window.close` run
`pane.close_focused`, `pane.split_vertical` and `pane.split_horizontal` run `pane.split`,
`session.next` and `session.previous` run `workspace.next` and `workspace.previous`,
`pane.toggle_float` runs `pane.float`, Terl's `window.wider`, `window.narrower`, `window.taller`
and `window.shorter` run the `pane.width_*` and `pane.height_*` actions, and the rest of Terl's
`window.*` pane actions run their `pane.*` names. `pane.focus_direction`, `pane.move_to_edge`
and `pane.resize` run the action for their direction (`pane.focus_direction left` is
`pane.focus_left`). The classic layout actions (`pane.layout`, `pane.next_layout`,
`pane.equalize`, `pane.rotate`, `pane.consume`, `pane.expel`), `window.centre`, the column joins
and the session actions are gone; a key naming one does nothing.

### Terminal

| Id | Title | Arguments | Default shortcut |
|---|---|---|---|
| `terminal.toggle_soft_keyboard` | Toggle keyboard | | `Ctrl+Alt+K` |
| `terminal.toggle_toolbar` | Toggle dock | | |
| `terminal.font_size_increase` | Increase font size | | `Ctrl+Alt++`, `Ctrl+Alt+Shift+=` |
| `terminal.font_size_decrease` | Decrease font size | | `Ctrl+Alt+-` |
| `terminal.select_url` | Select URL | | |
| `terminal.select_at_cursor` | Select at cursor | | |
| `terminal.select_all` | Select all | | |
| `terminal.hints` | Quick select | | `Ctrl+Alt+U` |
| `terminal.search_scrollback` | Search scrollback | | `Ctrl+Alt+S` |
| `terminal.share_transcript` | Share transcript | | |
| `terminal.share_selected` | Share selected text | | |
| `terminal.reset` | Reset terminal | | |
| `terminal.jump_previous_prompt` | Jump to previous prompt | | |
| `terminal.jump_next_prompt` | Jump to next prompt | | |
| `terminal.toggle_scratchpad` | Toggle scratchpad | | ``Ctrl+Alt+` `` (on) |
| `terminal.action_sheet` | Terminal actions | | `Ctrl+Alt+M` |
| `extrakeys.edit` | Edit key row | | |

### Clipboard

| Id | Title | Arguments | Default shortcut |
|---|---|---|---|
| `clipboard.paste` | Paste | | `Ctrl+Alt+V` (off) |
| `clipboard.copy_selected` | Copy selected text | | |

### Keyboard

Most of these need the built-in keyboard; **Keyboard on/off**, **Dictate** and **Mouse mode** do
not.

| Id | Title | Arguments | Default shortcut |
|---|---|---|---|
| `keyboard.set_form` | Keyboard type | `form`: `docked`, `floating`, `split` (required) | |
| `keyboard.cycle_form` | Next keyboard type | `direction`: `forward` (default), `backward` | |
| `keyboard.show` | Show keyboard | `source`: `manual` (default), `focus` | |
| `keyboard.hide` | Hide keyboard | `source`: `manual` (default), `focus` | |
| `keyboard.clipboard` | Clipboard history | | |
| `keyboard.toggle_enabled` | Keyboard on/off | | |
| `keyboard.cycle_layout` | Cycle keyboard layout | `direction`: `forward` (default), `backward` | |
| `keyboard.select_layout` | Switch keyboard layout | `layout`: a layout id such as `latn_dvorak`, or `main` for your `layout.xml` (required) | |
| `voice.dictate` | Dictate | | |
| `mouse.toggle` | Mouse mode | | |

### Wall

| Id | Title | Arguments | Default shortcut |
|---|---|---|---|
| `wall.go` | Go to place | `page`: `widgets`, `terminal`, `display`, `left`, `right` (required) | |
| `wall.widgets` | Go to Home | | |
| `wall.terminal` | Go to Terminal | | |
| `wall.display` | Go to Display | | |
| `wall.assistant` | Go to Assistant | | |

### Appearance

| Id | Title | Arguments | Default shortcut |
|---|---|---|---|
| `appearance.set_wallpaper` | Set wallpaper | | |
| `appearance.toggle_wallpaper` | Toggle wallpaper | | |
| `appearance.toggle_cursor_trail` | Toggle cursor trail | | |
| `appearance.surface_editor` | Appearance | | |
| `fonts.pick` | Terminal fonts | | |
| `fonts.install` | Install terminal font | `id`: a family id such as `maple-mono` (required); `nerd_icons`: `true` (default) or `false`; `ligatures`: `never`, `cursor` (default), `always`; `weight`: 0 to 1000, 0 keeps the family default | |

The old id `appearance.glass_lab` still runs **Appearance**.

### App

| Id | Title | Arguments | Default shortcut |
|---|---|---|---|
| `app.command_palette` | Command palette | | `Ctrl+Alt+Shift+P`, `Ctrl+Alt+Space` then `P` |
| `app.open_settings` | Open settings | | |
| `app.open_help` | Help | | |
| `app.open_look_and_feel` | Look and feel settings (the theme, wallpaper and icon settings as a list) | | |
| `app.open_apps_bar` | Apps bar settings | | |
| `app.key_inspector` | Key inspector | | |
| `app.open_app_drawer` | App drawer | | |
| `app.launch` | Launch app | `query`: a package name, app label or stable id (required) | |

### Not in the palette

The palette offers an action that needs one text or choice argument; it leaves out actions that
need a number or several values: `app.launch` is reached through **Apps**; `keyboard.set_form` and `keyboard.select_layout` through
**Keyboard**.

These have no palette row at all but can still be bound:

| Id | Arguments | What it does |
|---|---|---|
| `workspace.save` | `name` (required); `overwrite`: `true` or `false` (default) | Save a workspace without asking |
| `workspace.load` | `name` (required); `mode`: `append` (default) or `replace` | Load a workspace |
| `workspace.list` | | List saved workspaces |
| `workspace.delete` | `name` (required) | Delete a saved workspace |
| `contact.open` | `lookup_key` (required); `contact_id` | Open a contact's card |

## Actions for programs only

`pane.open`, `pane.list`, `pane.focus`, `pane.close`, `pane.write`, `pane.read` and `terminal.state`
exist for programs and scripts, through `launcherctl` and the local API. A binding can name them,
but they are not meant for a key. `window.open`, `agent.status`, `shell.notify`, `shell.progress`,
`clipboard.write` and `clipboard.read` are only reachable from `launcherctl` and cannot be bound;
the bindings file reports them as unknown. See [LauncherCtl](LauncherCtl.md).
