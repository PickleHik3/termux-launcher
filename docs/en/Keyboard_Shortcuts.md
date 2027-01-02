# Keyboard shortcuts
<!-- asked: how do I open a new pane with a key combo | my shortcut keys do not open anything anymore after update | keyboard shortcut setup -->

Every desktop shortcut starts with the **leader**, then one key: leader+`Enter` opens a pane,
leader+`W` closes it. This page lists the default keys. To change one, see
[Change a shortcut](#change-a-shortcut).

(Before 2.0 the shortcuts were fixed `Ctrl+Alt` combinations with different keys. They are written
against the leader now, so changing the leader keeps every binding.)

## The leader
<!-- asked: how do I pick the key that starts shortcuts | swipe on control does not trigger shortcuts | change start key -->

**Settings → Keyboard & input → Leader** chooses what starts a shortcut:

- **The Trmx key** (the default). On the launcher keyboard it is a swipe up-right on **Ctrl** (a
  plain tap is still Ctrl): swipe and let go, then press the key. Swipe and hold instead to slide
  out a card of your shortcuts, and tap one with another finger. A hardware keyboard has no Trmx
  key; there **Ctrl+Alt** plays its part.
- **Ctrl+Alt**, held while you press the key.
- **Custom**: two or more keys of your choice. Modifiers alone are held while you press the key; a
  combination that includes a normal key is pressed and let go before the key, as tmux's prefix
  is.

The launcher takes a leader shortcut only when it is bound; anything else goes to whatever is in
front.

## Panes and windows
<!-- asked: how do I split a pane up and down | arrow keys do not move focus between panes | close current pane -->

| Leader + | Action |
|---|---|
| `Enter` | **New pane** where you are |
| `Shift+Enter` | **New window** (a full-screen window to the right) |
| `W` | **Close pane** |
| `J` / `Shift+J` | **Split pane** / **Split pane the other way** |
| arrow keys | **Focus pane** that way; up and down go on to the Workspace there |
| `Home` / `End` | **First pane** / **Last pane** |
| `[` / `]` | **Previous window** / **Next window** |
| `Shift`+arrow keys | **Move pane** that way |
| `R` / `Shift+R` | **Next pane size** / **Previous pane size** |
| `-` / `=` | **Decrease pane width** / **Increase pane width** |
| `Shift+-` / `Shift+=` | **Decrease pane height** / **Increase pane height** |
| `V` | **Float pane** |
| `O` | **Pop out pane** (float it and show it on every Workspace) |
| `F` / `Shift+F` | **Full screen** / **Maximise pane** |
| `G` | **Tab with neighbour** |

## Workspaces
<!-- asked: how do I jump to workspace number three | shortcut to send pane to workspace does nothing | switch workspace -->

| Leader + | Action |
|---|---|
| `1` … `9`, `0` | **Go to Workspace** 1 to 9, and 10 |
| `Shift+1` … `Shift+0` | **Send pane to Workspace** 1 to 10 |
| `Page Up` / `Page Down` | **Previous Workspace** / **Next Workspace** |
| `T` | **Auto tile** on or off for the Workspace in front |
| `Tab` | **Overview** |

## Launcher
<!-- asked: how do I open search with the keyboard | paste into terminal from keyboard is not working | command palette key -->

| Leader + | Action |
|---|---|
| `Space` | **Search** (the command palette) |
| `Shift+P` | **Command palette** |
| `,` | **Edit mode** |

Outside the leader, `Ctrl+Shift+V` pastes from a hardware keyboard: into the terminal you type in, and on Home
into Search.

## See them on screen
<!-- asked: how do I see what each shortcut key does | shortcut help card does not appear when I hold | show shortcut list -->

- Swipe up-right on Ctrl and hold: a card lists what each key does under the leader.
- The [command palette](Command_Palette_And_Actions.md) shows each action's shortcut beside it.

Shortcuts follow physical key positions, not the character your layout types.

## Change a shortcut
<!-- asked: how do I change which key runs an action | the key I want is already taken by another shortcut | edit shortcut keys -->

**Settings → Keyboard & input → Shortcut keys** lists every action with its key after the leader.
Tap an action and press the new key. A key another action holds is shown in place and waits for
**Replace** or **Cancel**; nothing is saved until then.

A default that Android itself takes on a hardware keyboard (some Ctrl+Alt combinations are system
shortcuts on some phones) is left unbound, and its row says why.

The bindings are kept in `~/.termux/termux-launcher-bindings.conf`, which you can also edit by
hand; see [Custom keybindings](Custom_Keybindings.md).

## On the launcher keyboard's space bar
<!-- asked: how do I use swipes on the space bar | space bar swipe does not open the shortcut list | space bar gestures -->

The space bar has its own swipes, which are not shortcuts: see [Keyboard](Keyboard.md).

## When a shortcut does nothing
<!-- asked: how do I fix a shortcut that does nothing | control space changes language instead of my shortcut | shortcut broken -->

- Check **Settings → Keyboard & input → Shortcut keys**: the action may be unbound, or bound to
  another key.
- Open **Key inspector** from the command palette and press the shortcut. It shows the key event,
  the binding that claimed it, and the bytes sent to the shell.
- Check `~/.termux/termux-launcher-bindings.conf` for a line that replaces or removes it, then run
  `termux-reload-settings`.
- With **Settings → Keyboard & input → Hardware keyboard → Android language shortcut** on,
  `Ctrl+Space` goes to Android, not to the launcher.
