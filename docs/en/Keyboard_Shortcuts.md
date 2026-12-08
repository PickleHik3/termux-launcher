# Keyboard shortcuts

These are the launcher's default shortcuts. They work from a hardware keyboard, and from the
[built-in keyboard](Keyboard.md) with Ctrl and Alt latched. To change or add one, see
[Custom keybindings](Custom_Keybindings.md).

## See them on screen

- Latch **Ctrl** and **Alt** on the built-in keyboard and every key with a shortcut lights up,
  coloured by what it does, with a legend in the top-right corner. Press a lit key to run it.
- **Settings → Terminal → Windows & panes → Shortcut hints** ("Show pane shortcuts while holding
  Ctrl+Alt. Off lights the ? key instead.") turns that legend off.
- The [command palette](Command_Palette_And_Actions.md) shows each action's shortcut beside it, and
  you can search by shortcut: typing `ctrl+alt+w` finds what it runs.

Shortcuts follow physical key positions, not the character your layout types. An upper-case
letter in a shortcut means Shift, so `Ctrl+Alt+R` is `Ctrl+Alt+Shift+R`.

## Which column applies

**Multiplexer** on the Terminal card is on by default. With it on,
the terminal has windows and panes and the **Split panes on** column applies. Turning it off gives
traditional single-pane Termux behaviour and the **Split panes off** column applies. "(to the shell)" means
the keys go to the shell.

## Panes

| Shortcut | Split panes on | Split panes off |
|---|---|---|
| `Ctrl+Alt+Enter` | **Split pane** (along the focused pane's longer side) | (to the shell) |
| `Ctrl+Alt+Shift+C` | **New pane** | **New pane** (a new shell) |
| `Ctrl+Alt+W` | **Close pane** | (to the shell) |
| `Alt+Arrow` | **Focus pane** left, right, up or down | (to the shell) |
| `Ctrl+Alt+R` | **Rename pane…** | same |
| `Ctrl+Alt+V` | (to the shell) | **Paste** |

## Windows

| Shortcut | Split panes on | Split panes off |
|---|---|---|
| `Ctrl+Alt+C` | **New window** | **New pane** (a new shell) |
| `Ctrl+Alt+[` / `Ctrl+Alt+]` | **Previous window** / **Next window** | (to the shell) |
| `Ctrl+Alt+Left` / `Ctrl+Alt+Right` | **Previous window** / **Next window** | (to the shell) |

On the Display place, next and previous window step through the apps open on the display.

## Workspaces

| Shortcut | Split panes on | Split panes off |
|---|---|---|
| `Ctrl+Alt+Up` / `Ctrl+Alt+Down` | **Previous Workspace** / **Next Workspace** | same |
| `Ctrl+Alt+P` / `Ctrl+Alt+N` | **Previous Workspace** / **Next Workspace** | same |
| `Ctrl+Alt+Shift+S` | **Overview** | same |

With **Terl desktop** on, the window, pane and Workspace actions have chords of their own on the
leader key; the [command palette's list](Command_Palette_And_Actions.md) shows each one.

## Terminal and app

These work the same in both columns.

| Shortcut | Action |
|---|---|
| `Ctrl+Alt+Shift+P`, or `Ctrl+Alt+Space` then `P` | **Command palette** |
| `Ctrl+Alt+M` | **Terminal actions** (the action sheet) |
| `Ctrl+Alt+K` | **Toggle keyboard** |
| `Ctrl+Alt++` or `Ctrl+Alt+Shift+=` | **Increase font size** of the focused pane |
| `Ctrl+Alt+-` | **Decrease font size** of the focused pane |
| `Ctrl+Alt+U` | **Quick select**: pick a URL, path or hash on screen by its label |
| `Ctrl+Alt+S` | **Search scrollback** |

## On the built-in keyboard's space bar

The space bar has its own swipes, which are not shortcuts and are not changed by the bindings
file: up opens the command palette, up-left and up-right go to the pane on the left and right,
down-left and down-right to the pane above and below. See [Keyboard](Keyboard.md).

## When a shortcut does nothing

- Check whether **Multiplexer** changes its meaning (the two columns above).
- Open **Key inspector** from the command palette and press the shortcut. It shows the key event,
  the binding that claimed it, and the bytes sent to the shell. It has no shortcut of its own, so
  it can inspect any key.
- Check `~/.termux/termux-launcher-bindings.conf` for a line that replaces or removes it, then run
  `termux-reload-settings`.
- On the Display place every key goes to the Linux program, so launcher shortcuts do not apply.
- With **Settings → Keyboard → Hardware keyboard → Android language shortcut** on, `Ctrl+Space`
  goes to Android, not to the launcher.
