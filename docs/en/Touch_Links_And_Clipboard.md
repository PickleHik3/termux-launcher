# Touch, links and the clipboard
<!-- asked: how do I copy and paste text in the terminal | copy paste is not working inside the terminal | copy paste terminal help -->

How your finger works in the terminal, how links open, how to find text in the scrollback, and how
copying and pasting work, including the keyboard's clipboard history.

## Touch works like a mouse
<!-- asked: how do I select text by holding the screen | touch text selection does not start when I hold | finger text selection -->

Touch is tuned for full-screen programs, not only for a shell prompt.

- **Drag scrolls.** Inside a program that tracks the mouse the drag becomes scroll-wheel events,
  so lists in `htop`, lazygit or vim scroll as expected.
- **A sideways swipe changes window**, over these programs too. To scroll the program sideways
  instead, keep holding on its text until the menu opens and tap **Send swipes to program**; the
  same menu has **Swipe to change window** to go back. The
  [pane pill](Panes_Windows_And_Sessions.md#the-titlebar-and-the-pane-pill) has a swipe button for
  it too. To keep every sideways swipe in the terminal, turn off **Settings →
  Gestures → Swipe on the terminal to switch windows**.
- **Tap clicks** when the running program tracks the mouse.
- **Hold for a moment, then drag** to hold the mouse button. A small haptic hands the finger to the
  program; lift and that cell is clicked, or drag and the button stays down (a second haptic marks
  it), so you can select in vim, move tmux splits or resize a program's panes. If the program did
  not ask for motion, dragging sends nothing and the lift still clicks.
- **Keep holding to select text.** A different haptic says the hold went further: **Copy**,
  **Paste** and **More** open where your finger landed. **More** leads to the rest of the actions.
- **In a plain shell** there is no mouse to hand over, so the hold starts text selection at the
  first haptic, and a drag before it scrolls.
- **In a Terminal widget on Home** a hold edits the widget, as it does for any widget. With Home's
  layout locked, it selects text.
- **Two fingers** scroll or pinch. **Pinch** changes the focused pane's text size, with filtering
  so a two-finger scroll does not zoom by accident.
- **A brisk two-finger flick** on a split pane swaps it with the pane across the edge you flick
  towards. See
  [Workspaces, windows and panes](Panes_Windows_And_Sessions.md).

Ctrl, Alt and Shift go along with a mouse click, from Dock buttons or a hardware keyboard,
the way xterm sends them. A latched Ctrl covers one click, so **Ctrl+tap** lets a program open its
own links.

## Trackpad
<!-- asked: how do I turn on mouse mode for programs | mouse mode dock button is not lighting up | enable mouse mode dock -->

**Trackpad** puts one mouse pointer over every pane of the Workspace. One finger anywhere moves it, a
tap clicks, a tap and then a drag drags, two fingers scroll and a two-finger tap is the right button.
Programs that track the mouse get all of it as a mouse; in a plain shell a drag selects text.

Turn it on with the **Trackpad** button in the Dock, **Trackpad** in the
[command palette](Command_Palette_And_Actions.md), or a `tool:mouse.toggle` key or binding. The Dock
button lights while it is on. Leave it the same way, or press Esc twice. With the Linux display in
front, the palette, key or binding swaps the keyboard for a touchpad instead; see
[The Linux display](X11_Display.md).

## Links
<!-- asked: how do I open a link from terminal output | link copy open strip does not appear | open terminal link -->

Web addresses in the output and OSC 8 hyperlinks from programs are underlined. Tap one and a small
**Copy** / **Open** strip appears above the line with the full address, before anything opens.

- The link is read the moment your finger lifts, so a program that keeps redrawing does not move it
  out from under the tap.
- Over a program that tracks the mouse, the tap still goes to the program as its click, and the
  strip appears as well. Hold or latch **Shift** for the tap and nothing goes to the program; only
  the strip appears.
- An address a program wrapped by hand across rows, even inside a padded box with a border, is
  followed whole. A symbol right after an address, such as fish's `⏎`, is not taken as part of it.
- Only `http`, `https`, `mailto`, `tel`, `sms`, `geo`, `ftp` and `ftps` links can be opened. Others,
  `file` included, can only be copied.

`terminal-onclick-url-open = true` in `~/.termux/termux.properties` (the launcher's default) is what
underlines and opens plain addresses. Set it to `false` for upstream Termux behaviour, where a URL
is reached through **Select URL**.

## Find things on screen
<!-- asked: how do I search text in my scrollback history | quick select labels are not showing on screen | search scrollback history -->

- **Quick select** labels the URLs, paths, hashes and `file:line` references on
  screen with keys. Press a label to open a URL or copy anything else; hold Shift while choosing a
  URL to copy it instead.
- **Search scrollback** searches the focused pane's history without regard to case
  and jumps to the match you pick.
- **Select URL** lists the links in the scrollback.
- **Select at cursor** starts a selection on the word under the shell's cursor; **Select all**
  selects the whole buffer. **Copy selected text** and **Share selected text** then act on it.

## Jump between prompts
<!-- asked: how do I jump between shell prompts | jump to previous prompt does not work in bash -->

**Jump to previous prompt** and **Jump to next prompt** in the palette need shell marks (OSC 133).
fish 4 sends them on its own. For bash or zsh, source the script the app keeps up to date:

```sh
# in ~/.bashrc
source ~/.termux/shell-integration/termux-launcher.bash
# or in ~/.zshrc
source ~/.termux/shell-integration/termux-launcher.zsh
```

The app never edits your rc files. Open a new shell afterwards; scrollback from before has no marks.

## Copy and paste
<!-- asked: how do I paste from clipboard into terminal | pasted text has extra spaces and newlines | paste clipboard text -->

- Copy a selection with **Copy**, or **Copy selected text** in the palette.
- Paste with the paste key on the keyboard, **Paste** in the selection menu, or **Paste** in the
  palette (`Ctrl+Shift+V`).
- **Settings → Workspace → Clipboard & compatibility → Clean up clipboard text** ("Trim trailing spaces and
  single-line paste newlines."), on by default, tidies copied text.
- **Pictures.** When the clipboard holds a picture, pasting saves a copy and pastes the path to it,
  such as `/data/data/com.termux/files/usr/tmp/clipboard/clip-20261012-080910.png` (each edition
  has its own folder). Shells, and coding agents such as Claude Code and Codex, take a picture that
  way. Copies are named for the moment they were pasted, and only the newest 20 are kept.
- **Pictures from the keyboard.** A picture the system keyboard inserts (from its clipboard strip,
  or a GIF) pastes the same way.
- A program that asks to handle pastes itself (kitty's paste events, as some editors and browsers
  do) is told what you pasted and fetches it, text or picture, instead of having it typed in.

The terminal, the keyboard's paste key, the Linux display and every Android app share one
clipboard.

## Programs and the clipboard
<!-- asked: how do I let terminal programs read clipboard | program cannot write to clipboard in background | program clipboard access -->

A program in the terminal can write the clipboard with the OSC 52 escape or kitty's OSC 5522 (as
`kitten clipboard` does), and with OSC 5522 it can copy and read pictures too; a write from a pane
needs the launcher on screen. A picture a program copies pastes into other apps like any copied
picture. Reading it back needs
the launcher on screen and **Settings → Workspace → Clipboard & compatibility → Let programs read the clipboard**
("Programs in the terminal can paste what you copied."), on by default. With it on, and the terminal
core on **Termux** (the default), any program in any of your terminals can read what you copied without
asking while the launcher is on screen, a program on another computer you reached over `ssh` included. Turn it off if you
copy passwords or other secrets. With the core on **libghostty** the launcher asks first: **Deny**,
**Allow once**, **Allow for this session** or **Always allow**; **Reset clipboard permissions**, on the
same page, makes the ones you always allowed ask again. `launcherctl clipboard copy` writes even while the
launcher is in the background. See [Programs inside the terminal](Programs_Inside_The_Terminal.md).

## Clipboard history
<!-- asked: how do I open clipboard history from keyboard | clipboard history panel is missing my items | keyboard clipboard history -->

Swipe up and to the right on the **Alt** key of the built-in keyboard to open its clipboard
history in place of the keys. **Clipboard history** in the palette, or a `tool:keyboard.clipboard`
key, opens the same panel.

It lists what you copied **in the launcher**: a selection in the terminal, the keyboard's copy and
cut keys, a link or a Quick select item you copy, a yank in find mode, and text a program copies with
`launcherctl clipboard copy` or OSC 52. What you copy in other apps is not collected, though the
paste key still pastes whatever the phone's clipboard holds.

- Tap an item to paste it and put it back on the clipboard.
- Pin an item to keep it above the rest and across restarts. Up to 20 pins are kept.
- Recent items live in memory only, about thirty of them. Copies over 16 KB reach the clipboard but
  are not listed.
- **Clear** asks for a second tap and never removes pins. The keyboard pill in the panel's corner
  brings the keys back.
