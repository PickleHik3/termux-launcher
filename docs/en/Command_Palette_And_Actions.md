# Command palette and actions
<!-- asked: how do I search for apps and actions together | the command palette does not show my contacts | search everything -->

The command palette is the launcher's one search: apps, actions, contacts and your open windows in
one list, from every place. The same actions sit behind keyboard shortcuts, Dock buttons and keyboard
swipes, so this page also lists every action id you can use in those places.

## Open it
<!-- asked: how do I open the command palette | tapping the dock magnifier does nothing | open palette -->

- Tap **Search** (the magnifier) in the Dock.
- Press the leader, then `Space` or `Shift+P` (see [Keyboard shortcuts](Keyboard_Shortcuts.md)).
- Swipe up on the space bar of the [launcher keyboard](Keyboard.md).

The palette opens on a card over the Dock and the keyboard. It closes on **Esc**, on a
tap outside, on a swipe down on the card, or once the action is done. Leaving the page puts away the keyboard it raised.

## Use it
<!-- asked: how do I filter to actions only | typing shows apps when I want actions | search actions -->

- Type to filter. Matching is fuzzy and also looks at action ids and shortcuts, so `split`,
  `pane.split` and `ctrl+alt+enter` all find **New pane**.
- Actions are also found by everyday words, in the app's language: `side by side` finds
  **New pane** and **Split pane**, `text too small` finds **Increase font size**. See
  [Settings and help](#settings-and-help).
- Actions, apps and contacts share one list, ordered by how well they match: an exact name first,
  then names that start with what you typed, then a word that does, then anything containing it,
  then looser matches. Among equally good matches, what you use more often comes first, and with
  no history apps come before actions and actions before contacts.
- The palette remembers what you picked for a search. Type the same thing again and that row is
  first, whatever else matches; if you picked different rows for it, the latest one leads.
- Start with `>` to search actions only, without apps or contacts: `>split` lists just the pane
  actions, and `>` alone lists every action by category. **Enter** never sends a `>` search to
  the shell. `>` searches never list settings or the guide.
- What you type shows on the palette's bottom line, beside the keyboard. Results stand over it, two
  to a line: the best match is the first one right above that line, and the rest fill the lines
  upward. Pull the results down to see more. A wide screen fits more to a line, and very large text
  gets a line each.
- **Enter** runs the selected result, which starts as the best match. **Up** selects one on the line
  above and **Down** one on the line below; then **Left** and **Right** go along the line. Until you
  press **Up** or **Down**, they move the caret in what you typed. **Esc** closes.
- With nothing typed, the palette shows what you use most, **All apps** among them and Terminal
  left out. Apps you can already tap, in the Dock below or on the Home page, make room for the
  others you use; a search still finds them.
- The top line is for two people: the ones you opened from the palette lately, then your starred
  contacts. Without access to your contacts, more of what you use stands there.
- Over them, on the palette's top edge, stands the Glance line: the date and the weather now, and the one thing that matters most, such
  as your next event. Tap the event to open it, or the date to open the calendar. The line leaves
  when you start typing. To hide it, hold it and tap **Hide Glance**; **Settings → Workspace →
  Search → Glance in search** brings it back.
- **Trmx settings** opens the launcher's settings; **Android Settings** opens your phone's.
- If nothing matches, **Enter** does nothing. Over a terminal, a **Run … in the shell** row runs what
  you typed: tap it, or press **Up** and then **Enter**.
- Start with `!` to run a command in the shell without searching: `!ls` and **Enter**.
- Rows marked **›** open a list of choices (a layout, an edge). Some rows ask you to type a
  value, such as a new window name, then **Enter** applies it.
- Actions that end shells (**Close pane**, **Close window**) ask first.
- An action that cannot run right now stays in the list, greyed, with the reason.

Besides the actions, the palette has three sections of its own:

- **Apps**: the best matches while you type, the terminal, Linux apps and Android apps each in
  their own group. A row says what a tap does, or shows any shortcut bound to it. Hold a row to bind a key to it (see
  [Custom keybindings](Custom_Keybindings.md#bind-from-the-palette)).
- **Keyboard**: once you cycle through more than one layout, a row per layout, with the one in use
  marked.

### Settings and help
<!-- asked: can search find a setting | find a setting from the command palette | search the user guide | open help from search -->

Under the matches by name, a search also lists up to three settings and two sections of this
guide, when your words clearly mean them. A setting is found by its name, its description and
what people say when they want it changed; a guide section by its heading and the questions it
answers (the guide is in English).

- A result ending in **Settings** opens that setting's page. Nothing changes until you change it.
- A result ending in **Edit mode** opens edit mode on the card with that control.
- A result ending in **Guide** opens the section to read, without a connection.

As with every result, what you picked for a search comes first the next time.

With no match by name, **Enter** takes the first of these results. **Reset terminal** found by an
everyday word is the exception: tap it, or move to it with the arrows. **Close pane** asks first,
as it always does.

### On Home
<!-- asked: how do I add a widget from home | my open windows are missing from the list | add widget -->

On Home the palette adds a **Home** section with **Add widget**. Actions that work on a terminal
pane (its text, splits and clipboard) show only while a terminal is in front, and **Trackpad** in any
Workspace.

**Windows** lists every open window by name, each with its Workspace. Pick one to go to it.

## Action ids
<!-- asked: how do I bind an action to a key | my dock button will not run the action id | bind action -->

Every action below can be bound in `~/.termux/termux-launcher-bindings.conf`, or put on a keyboard
swipe as `tool:<id>` (no arguments). The title is what the palette shows, and the shortcut is the default
key after the leader; see [Keyboard shortcuts](Keyboard_Shortcuts.md). Dock buttons are picked from the Dock's own table in edit mode rather than by id;
see [The Dock](Dock.md).

### Workspace
<!-- asked: how do I switch to the next workspace | auto tile is not arranging my panes | next workspace -->

| Id | Title | Shortcut |
|---|---|---|
| `workspace.next` | Next Workspace | `leader+Page Down` |
| `workspace.previous` | Previous Workspace | `leader+Page Up` |
| `workspace.go.1` to `.15` | Go to Workspace N ¹ | leader+1 to 0 (1 to 10) |
| `workspace.auto_tile` | Auto tile ¹ | `leader+T` |
| `overview.toggle` | Overview | `leader+Tab` |

### Window
<!-- asked: how do I open a new window | I cannot switch between my windows | new window -->

A window is one phone-sized screen of panes; a Workspace is a row of them under Trmx.

| Id | Title | Shortcut |
|---|---|---|
| `window.new` | New window | `leader+Shift+Enter` |
| `window.next` | Next window | `leader+]` |
| `window.previous` | Previous window | `leader+[` |

### Pane
<!-- asked: how do I split a pane in the terminal | close focused pane does not work | split pane -->

A pane is one shell or Linux app. `pane.rename` takes `name` (required; empty restores the
default); the rest take no arguments.

| Id | Title | Shortcut |
|---|---|---|
| `pane.new` | New pane | `leader+Enter` |
| `pane.split` | Split pane | `leader+J` |
| `pane.split_other` | Split pane the other way ¹ | `leader+Shift+J` |
| `pane.close_focused` | Close pane | `leader+W` |
| `pane.focus_left` | Focus pane left | `leader+Left` |
| `pane.focus_right` | Focus pane right | `leader+Right` |
| `pane.focus_up` | Focus pane up | `leader+Up` |
| `pane.focus_down` | Focus pane down | `leader+Down` |
| `pane.focus_first` | First pane ¹ | `leader+Home` |
| `pane.focus_last` | Last pane ¹ | `leader+End` |
| `pane.go.1` to `.15` | Go to pane N ¹ |  |
| `pane.move_left` | Move pane left ¹ | `leader+Shift+Left` |
| `pane.move_right` | Move pane right ¹ | `leader+Shift+Right` |
| `pane.move_up` | Move pane to the Workspace above ¹ | `leader+Shift+Up` |
| `pane.move_down` | Move pane to the Workspace below ¹ | `leader+Shift+Down` |
| `pane.send.1` to `.15` | Send pane to Workspace N ¹ | leader+Shift+1 to 0 (1 to 10) |
| `pane.width_increase` | Increase pane width ¹ | `leader+=` |
| `pane.width_decrease` | Decrease pane width ¹ | `leader+-` |
| `pane.height_increase` | Increase pane height ¹ | `leader+Shift+=` |
| `pane.height_decrease` | Decrease pane height ¹ | `leader+Shift+-` |
| `pane.size_next` | Next pane size ¹ | `leader+R` |
| `pane.size_previous` | Previous pane size ¹ | `leader+Shift+R` |
| `pane.fit` | Fit panes ¹ |  |
| `pane.maximise` | Maximise pane ¹ | `leader+Shift+F` |
| `pane.fullscreen` | Full screen ¹ | `leader+F` |
| `pane.float` | Float pane ¹ | `leader+V` |
| `pane.pop_out` | Pop out pane ¹ | `leader+O` |
| `pane.tab` | Tab with neighbour ¹ | `leader+G` |
| `pane.rename` | Rename pane |  |
| `pane.rename_prompt` | Rename pane… |  |

¹ Run by a leader chord or a binding; these have no palette row.

Older ids keep working wherever an id is stored (a binding line, an extra key, a Dock button, a
keyboard swipe, `launcherctl`) and run the action that replaced them: `session.new` runs
`pane.new`, `session.browser`, `session.panel`, `app.open_drawer`, `workspace.picker` and
`workspace.save_prompt` run `overview.toggle`, `pane.kill_focused` and `window.close` run
`pane.close_focused`, `pane.split_vertical` and `pane.split_horizontal` run `pane.split`,
`session.next` and `session.previous` run `workspace.next` and `workspace.previous`,
`pane.toggle_float` runs `pane.float`, Trmx's `window.wider`, `window.narrower`, `window.taller`
and `window.shorter` run the `pane.width_*` and `pane.height_*` actions, and the rest of Trmx's
`window.*` pane actions run their `pane.*` names. `pane.focus_direction`, `pane.move_to_edge`
and `pane.resize` run the action for their direction (`pane.focus_direction left` is
`pane.focus_left`). The classic layout actions (`pane.layout`, `pane.next_layout`,
`pane.equalize`, `pane.rotate`, `pane.consume`, `pane.expel`), `window.centre`, the column joins
and the session actions are gone; a key naming one does nothing.

### Terminal
<!-- asked: how do I search terminal scrollback | my terminal font is too small | search scrollback -->

| Id | Title | Arguments | Default shortcut |
|---|---|---|---|
| `terminal.toggle_soft_keyboard` | Toggle keyboard |  |  |
| `terminal.font_size_increase` | Increase font size |  |  |
| `terminal.font_size_decrease` | Decrease font size |  |  |
| `terminal.font_size_toggle_compact` | Switch text size |  |  |
| `terminal.select_url` | Select URL |  |  |
| `terminal.select_at_cursor` | Select at cursor |  |  |
| `terminal.select_all` | Select all |  |  |
| `terminal.hints` | Quick select |  |  |
| `terminal.search_scrollback` | Search scrollback |  |  |
| `terminal.share_transcript` | Share transcript |  |  |
| `terminal.share_selected` | Share selected text |  |  |
| `terminal.reset` | Reset terminal |  |  |
| `terminal.jump_previous_prompt` | Jump to previous prompt |  |  |
| `terminal.jump_next_prompt` | Jump to next prompt |  |  |
| `terminal.action_sheet` | Terminal actions |  |  |
| `extrakeys.edit` | Edit key row |  |  |

### Clipboard
<!-- asked: how do I paste from the clipboard | copy selected text is not showing up | paste clipboard -->

| Id | Title | Arguments | Default shortcut |
|---|---|---|---|
| `clipboard.paste` | Paste |  | `Ctrl+Shift+V` |
| `clipboard.copy_selected` | Copy selected text |  |  |

### Keyboard
<!-- asked: how do I show the on screen keyboard | the keyboard will not hide when I tap away | show keyboard -->

Most of these need the built-in keyboard; **Keyboard on/off**, **Dictation** and **Trackpad** do
not.

| Id | Title | Arguments | Default shortcut |
|---|---|---|---|
| `keyboard.set_form` | Keyboard type | `form`: `docked`, `floating` (required) |  |
| `keyboard.cycle_form` | Next keyboard type | `direction`: `forward` (default), `backward` |  |
| `keyboard.show` | Show keyboard | `source`: `manual` (default), `focus` |  |
| `keyboard.hide` | Hide keyboard | `source`: `manual` (default), `focus` |  |
| `keyboard.clipboard` | Clipboard history |  |  |
| `keyboard.toggle_enabled` | Keyboard on/off |  |  |
| `keyboard.cycle_layout` | Cycle keyboard layout | `direction`: `forward` (default), `backward` |  |
| `keyboard.select_layout` | Switch keyboard layout | `layout`: a layout id such as `latn_dvorak`, or `main` for your `layout.xml` (required) |  |
| `voice.dictate` | Dictation |  |  |
| `mouse.toggle` | Trackpad |  |  |

### Wall
<!-- asked: how do I go to the display page | I cannot open the assistant from search | go to terminal -->

| Id | Title | Arguments | Default shortcut |
|---|---|---|---|
| `wall.go` | Go to place | `page`: `widgets`, `terminal`, `display`, `left`, `right` (required) |  |
| `wall.widgets` | Go to Home |  |  |
| `wall.terminal` | Go to Terminal |  |  |
| `wall.display` | Go to Display |  |  |
| `wall.assistant` | Go to Assistant |  |  |
| `assistant.chats` | Assistant chats |  |  |
| `assistant.new_chat` | New chat with the Assistant |  |  |
| `assistant.share_terminal` | Share a terminal with the Assistant |  |  |
| `assistant.model` | Assistant’s model |  |  |

### Appearance
<!-- asked: how do I set a new wallpaper | toggle cursor trail does nothing | set wallpaper -->

| Id | Title | Arguments | Default shortcut |
|---|---|---|---|
| `appearance.set_wallpaper` | Set wallpaper |  |  |
| `appearance.toggle_wallpaper` | Toggle wallpaper |  |  |
| `appearance.toggle_cursor_trail` | Toggle cursor trail |  |  |
| `appearance.surface_editor` | Appearance |  |  |
| `fonts.pick` | Terminal fonts |  |  |
| `fonts.install` | Install terminal font | `id`: a family id such as `maple-mono` (required); `nerd_icons`: `true` (default) or `false`; `ligatures`: `never`, `cursor` (default), `always`; `weight`: 0 to 1000, 0 keeps the family default |  |

The old id `appearance.glass_lab` still runs **Appearance**.

### App
<!-- asked: how do I open the settings app | launch app asks for a package name I do not know | open settings -->

| Id | Title | Arguments | Default shortcut |
|---|---|---|---|
| `app.command_palette` | Command palette |  | `leader+Shift+P` |
| `bar.search` | Search |  | `leader+Space` |
| `edit_mode.open` | Edit mode |  | `leader+,` |
| `app.open_settings` | Trmx settings |  |  |
| `app.open_help` | Help |  |  |
| `app.open_look_and_feel` | Look and feel settings (opens edit mode on the **Global** card) |  |  |
| `app.open_apps_bar` | Apps settings |  |  |
| `app.key_inspector` | Key inspector |  |  |
| `app.open_app_drawer` | App drawer |  |  |
| `app.launch` | Launch app | `query`: a package name, app label or stable id (required) |  |
| `device.restart` | Restart phone (needs root) |  |  |
| `device.restart_recovery` | Restart to recovery (needs root) |  |  |
| `device.restart_bootloader` | Restart to bootloader (needs root) |  |  |

### Not in the palette
<!-- asked: how do I save my current workspace | contact open is missing from the list | save workspace -->

The palette offers an action that needs one text or choice argument; it leaves out actions that
need a number or several values: `app.launch` is reached through **Apps**; `keyboard.set_form` and `keyboard.select_layout` through
**Keyboard**.

These have no palette row at all but can still be bound:

| Id | Arguments | What it does |
|---|---|---|
| `workspace.save` | `name` (required); `overwrite`: `true` or `false` (default) | Not available: saved sessions are gone; Overview's Saved row keeps Workspaces |
| `workspace.load` | `name` (required); `mode`: `append` (default) or `replace` | Not available: saved sessions are gone; Overview's Saved row keeps Workspaces |
| `workspace.list` |  | List the old saved session files |
| `workspace.delete` | `name` (required) | Delete an old saved session file |
| `contact.open` | `lookup_key` (required); `contact_id` | Open a contact's card |

## Actions for programs only
<!-- asked: how do I write text to a pane from a script | launcherctl cannot find pane write | pane write -->

`pane.open`, `pane.list`, `pane.focus`, `pane.close`, `pane.write`, `pane.read` and `terminal.state`
exist for programs and scripts, through `launcherctl` and the local API. A binding can name them,
but they are not meant for a key. `window.open`, `agent.status`, `shell.notify`, `shell.progress`,
`clipboard.write` and `clipboard.read` are only reachable from `launcherctl` and cannot be bound;
the bindings file reports them as unknown. See [LauncherCtl](LauncherCtl.md).
