# Graphics, protocols and compatibility
<!-- asked: how do I send pictures in the terminal | my apps dont use the new terminal features | terminal pictures -->

What the terminal offers programs beyond stock Termux: pictures, the kitty keyboard protocol, text
sizing, colour-scheme reports, the clipboard protocols, and the cursor trail and screen effects.
Programs negotiate the protocols themselves; there is no compatibility switch to turn on.

## What works without setup
<!-- asked: how do I view images in terminal without setup | yazi image previews are not showing | view images in terminal -->

- Underline styles: single, double, curly, dotted and dashed, with their own colour (SGR 58).
- Shaping for combining marks, Indic conjuncts, emoji joined with ZWJ, flags and programming
  ligatures, all within fixed cells. Arabic letters are drawn separately, left to right.
- The kitty keyboard protocol and the kitty multiple-cursors protocol (below).
- Pictures through kitty graphics, Sixel and iTerm inline images (below).
- Text sizing (OSC 66), colour-scheme reports, OSC 52 and OSC 5522 clipboard access, OSC 99
  notifications and OSC 9;4 progress reports.

`timg -pk` (PNG), `chafa -f kitty` (raw RGBA) and yazi image previews work with no configuration.
Programs that do not negotiate the keyboard protocol keep the normal Termux key encoding.

## Terminal identity and detection
<!-- asked: how do I change terminal identity to kitty | my programs still see xterm-256color after editing properties | set TERM to xterm-kitty -->

Every Termux shell receives:

```sh
TERM_PROGRAM=termux-launcher
TERM_PROGRAM_VERSION=<installed version>
```

`TERM` remains `xterm-256color` by default. To use a different terminal identity for programs that
string-match it, set this in `~/.termux/termux.properties`. The app seeds that file with the
property documented and commented out, so it is already there to uncomment:

```properties
terminal-term = xterm-kitty
```

The property supplies the default for new sessions. An explicit environment value supplied when a
session is launched still wins, so a caller's `TERM` is not overwritten.

Properties are read from the app's cached copy, so editing the file is not enough on its own. Run
`termux-reload-settings` and then open a new session; a running session keeps the `TERM` it started
with. Verified on device: a session opened straight after the file edit still reported
`xterm-256color`, while one opened after `termux-reload-settings` reported `xterm-kitty`.

XTVERSION reports `termux-launcher(version)`; with the libghostty [terminal engine](#terminal-engine) it
reports `termux-launcher(version) (libghostty-vt 1.1)`. XTSMGRAPHICS reports the Sixel color-register count and
geometry for the current screen. Capability detectors such as chafa and notcurses can therefore pick
a supported renderer instead of relying on a conservative terminal-name fallback.

### Telling a TUI it is in kitty
<!-- asked: how do I make neovim show images | neovim image plugin draws nothing in terminal | force TERM_PROGRAM kitty -->

Some programs skip the probe and only switch on their kitty features when the environment says
`TERM_PROGRAM=kitty`. Neovim 0.12 image plugins such as md-render.nvim and image.nvim are the common
case: they read the variable, find `termux-launcher`, and draw nothing. The terminal speaks the
protocols anyway, so the fix is to tell those programs what they want to hear.

Per program, which keeps the rest of the shell honest:

```sh
TERM_PROGRAM=kitty nvim README.md        # bash, zsh, fish 3.1+
```

As an alias or abbreviation so you never type it:

```sh
alias nn='TERM_PROGRAM=kitty nvim'                 # bash or zsh, in ~/.bashrc or ~/.zshrc
abbr -a nn "TERM_PROGRAM=kitty nvim"               # fish, in ~/.config/fish/conf.d/*.fish
```

For every program, in the shell rc:

```sh
export TERM_PROGRAM=kitty
```

What changes and what does not:

- Programs that gate pictures or the keyboard protocol on the variable start using them. Both work
  here.
- The XTVERSION reply stays `termux-launcher(version)`, so features that check the real terminal
  version stay off; md-render.nvim, for one, enables text sizing only for a kitty version, even
  though the terminal supports it (see [Text sizing](#text-sizing-osc-66)). Nothing pretends to be
  a kitty release it is not.
- `TERM_PROGRAM_VERSION` still carries the launcher's version; a program that reads both will see a
  kitty name with a version such as 0.2.37. Some turn features off for a version that old; others
  compare it against kitty release gates that mean nothing here.
- Neovim 0.13 and newer sends the graphics query instead of reading the variable, and the terminal
  answers it. Once your Neovim is 0.13 the variable is only there for older tools.

Why the launcher does not set it for you, and why the per-program form is the one to prefer:

- Programs that see `kitty` stop asking and start assuming the whole kitty feature set. They then
  send what the launcher does not have: shared-memory image transfer (`t=s`, impossible on
  Android, so the picture fails instead of falling back to a file; fzf's preview script forces
  this path when `KITTY_WINDOW_ID` is set, as does `kitten icat --transfer-mode=memory`, while
  plain `kitten icat` asks first and avoids it), file transfer over OSC 5113, and kitty's
  remote-control commands. A program that queries gets a true answer; a program that trusts the name gets a
  broken feature.
- The launcher loses its own name. Scripts branch on `TERM_PROGRAM=termux-launcher` to know they
  are inside the launcher; the tlstore installer does, to skip its download path when it is
  already home. Exporting `kitty` shell-wide breaks that check and any user script written the
  same way.
- Setting `TERM=xterm-kitty` as well goes further. Neovim then takes its kitty path, which drops
  its fallback key handling if the keyboard query goes unanswered, and Vim and Neovim both need
  kitty's terminfo entry installed. `TERM_PROGRAM` and the `KITTY_*` variables on their own change
  no program's key handling.
- Bug reports lose their terminal. A problem seen here gets filed upstream as "works in kitty",
  and the launcher is invisible in it.

The per-program wrapper above gives the sniffing program what it wants and leaves everything else
truthful. Reach for the shell-wide export only if most of what you run is such a program, and
expect the four points above.

The in-app Help has the same one-line recipe under **Pictures in the terminal**.

## Kitty keyboard protocol
<!-- asked: how do I enable kitty keyboard mode | my editor keys are not working right -->

Supported negotiation includes:

- disambiguated escape codes;
- key press, repeat, and release events;
- alternate key values;
- all-keys-as-escape-codes mode;
- associated text; and
- independent flags and bounded mode stacks for main and alternate screens.

Applications opt in and out themselves. Programs that do not negotiate the protocol continue through
the normal Termux key encoder.

## Multiple cursors
<!-- asked: how do I use multiple cursors in terminal | cursor shapes are not changing | multiple cursors support -->

The Kitty multiple-cursors protocol supports point and rectangular cursors, cursor shape, and color.
This is independent of the launcher's animated input cursor trail.

## Cursor trail
<!-- asked: how do I change cursor trail style | cursor trail is not appearing while typing | toggle cursor trail -->

When the cursor jumps, inside a pane or from one pane to another, a short animated trail follows
it. Ordinary one-cell typing is not animated, and there is no trail while you are scrolled back.
Over a text-sizing block the trail covers the whole enlarged cursor.

Pick its look with **Cursor trail** on edit mode's Workspace card, **Terminal** tab:

- **Default**: kitty's own trail, a solid shape that shears toward the cursor and is gone once it
  lands.
- **Motion blur**: a soft, wide smear of blurred cursor copies that lags behind and lingers.
- **Railgun**: a thin, white-hot beam from the old position that vanishes in a blink, throwing a
  few sparks.
- **Torpedo**: a pointed body that travels the path nose first into the cursor, leaving a faint
  wake of rings.
- **Pixie dust**: glittering dust that drifts off the path and falls.
- **Comet**: a tapered streak with a glowing head that draws in behind the cursor.

**Toggle cursor trail** in the [command palette](Command_Palette_And_Actions.md) turns it on or
off. It is also off in Android's power-save mode and when reduced motion is on.

The Default style is a port of kitty's own `cursor_trail.c`: each corner of the shape chases the
cursor at its own rate, so the leading edge arrives first. kitty's own directives tune it, read
from `~/.config/kitty/kitty.conf`:

- `cursor_trail <ms>`: a positive value sets the delay before a cursor move becomes a new target.
  kitty's `0` does not switch the trail off here; use **Toggle cursor trail**.
- `cursor_trail_decay <fast> <slow>`: the fastest and slowest decay times, in seconds. Motion blur
  and Torpedo take longer with a longer slow time, Railgun's shot with a longer fast time; Comet
  and Pixie dust keep their own timing.
- `cursor_trail_start_threshold <x> [y]`: how many cells a move must cross before a trail shows.
- `cursor_trail_color <color>|none`: colours every style; `none` (the default) uses the cursor's
  colour.

`custom_shaders cursor-trail-motion-blur | cursor-trail-railgun | cursor-trail-torpedo | cursor-trail-pixiedust | cursor-trail-default`
in `kitty.conf` picks a style and overrides the Settings choice; any other shader name is ignored.
Motion blur, Railgun and Torpedo are this app's own takes on the kitty shaders they are named
after; Pixie dust follows kitty's particles.

## Terminal effect
<!-- asked: how do I add a CRT effect to my home screen | screen effect makes the dock look curved | CRT screen effect -->

**Screen effect** on edit mode's Workspace card (**Look** tab) gives your Workspaces a **CRT**,
**CRT (green)**, **CRT (amber)**, **CRT (Material colours)**, **TFT grid** or **Starfield** look; **None** is the
default. It needs Android 13 or newer. A CRT look makes every terminal pane an old television's
screen, and the Dock, bars, keyboard and command palette around them its solid case. The TFT grid covers panes, Dock,
bars and keyboard alike. Starfield shows in the panes only. **Effect strength** sets how much
of the effect you see, and **Screen curve** (CRT only) how far the panes bend like a tube; the bars
stay flat so every key is where you touch it. Home itself stays clear: a terminal floating on it
wears the same effect, and a Terminal widget has a **Screen effect** of its own in its settings.

## Kitty graphics Tier 2
<!-- asked: how do I display PNG images in terminal | kitty graphics images are not showing | terminal image previews -->

The terminal supports:

- direct PNG and raw RGB/RGBA transmission;
- zlib-compressed raw pixels and chunked transfers;
- stored images by image ID or number;
- placements with source cropping, cell scaling, sub-cell offsets, and z-index;
- Unicode placeholder virtual placements (`U=1`), including row/column diacritics, 32-bit image
  IDs, placement IDs in underline colour, and left-cell inheritance;
- acknowledgements, quiet modes, and delete forms;
- feature queries (`a=q` with `e=`), so a program can ask what is supported instead of guessing
  from the terminal's name: `ESC _ G a=q,i=31,e=T,U=1 ESC \` is answered `i=31,e=T,U=1;OK` (Standard
  engine; the libghostty engine answers a plain `OK` until its library adds them); and
- text-safe negative-z placement: text remains visible while the image occupies surrounding blanks.

Examples that work without extra launcher configuration include:

```sh
timg -pk image.png
chafa -f kitty image.png
```

Yazi can also use Kitty image previews when configured to select that backend.

Unicode placeholders keep U+10EEEE cells as ordinary terminal text while drawing slices of the
stored image through them. This lets tmux and full-screen editors move or redraw the cells without
understanding image state, which is the path used by Neovim image integrations inside tmux.

## Kitty graphics animation
<!-- asked: how do I play animated GIFs in terminal | animated image stops when program closes | terminal gif animation -->

Animation support includes frame upload, partial-frame rectangles, base-frame and background-color
composition, frame gaps, animation control, composition, and frame deletion.

Both client-driven and terminal-driven playback are supported. With terminal-driven playback, a GIF
uploaded as Kitty frames keeps animating on the terminal's own clock after the sender exits.

The repository's patched Fastfetch recipe demonstrates this path without replacing APT-owned
files; it places its logo through the Unicode placeholders above, so the animation runs on
cells that are ordinary text.
See [Building terminal showcase tools](Building_Terminal_Showcase_Tools.md).

## Sixel and iTerm paths
<!-- asked: how do I use Sixel images in terminal | iTerm inline images are not working | Sixel image support -->

Existing Sixel and iTerm bitmap rendering remain available alongside Kitty graphics. Applications can
choose their preferred protocol from capability replies or explicit command-line options.

## Color scheme notifications
<!-- asked: how do I get dark mode change alerts in terminal | programs do not follow terminal color scheme -->

Programs can follow the terminal between dark and light instead of guessing from `$COLORFGBG`.

- `CSI ? 996 n` asks for the current preference. The reply is `CSI ? 997 ; 1 n` when the default
  background is dark and `CSI ? 997 ; 2 n` when it is light, and it is sent whether or not the
  notification mode below is enabled.
- `CSI ? 2031 h` turns on unsolicited notifications and `CSI ? 2031 l` turns them off. While the mode
  is on, the same `CSI ? 997 ; Ps n` report is sent once each time the default background crosses
  between dark and light, whether the change came from the app's color scheme, from `OSC 11`, or from
  a reset such as `OSC 111` or `OSC 104`. A color change that stays on the same side is silent.
  `CSI ? 2031 $ p` (DECRQM) answers with the mode's state, and a terminal reset turns it back off.
- `OSC 4 ; <index> ; ? ST` reports an indexed color as `OSC 4 ; <index> ; rgb:RRRR/GGGG/BBBB ST`,
  matching the existing `OSC 10`, `OSC 11` and `OSC 12` query replies.

nvim 0.11, fish 4.3 and tmux 3.6 use these reports to restyle themselves when the terminal's scheme
changes.

## Visibility reports (mode 2033)
<!-- asked: how do I check if terminal pane is visible | visibility reports are not firing when pane hides | pane visibility reports -->

Programs can tell whether their pane can be seen and draw less when it cannot. This is the shared
"Visibility Reports" convention that Ghostty, kitty and foot use, not a private mode of this terminal.

- `CSI ? 2033 h` turns reports on and `CSI ? 2033 l` turns them off. Turning them on reports the
  current state at once, every time.
- `CSI ? 998 n` asks once, whether or not the mode is on.
- The report is `CSI ? 999 ; 1 n` (potentially visible) or `CSI ? 999 ; 2 n` (not visible). While the
  mode is on it is sent once each time the answer changes.
- `CSI ? 2033 $ p` (DECRQM) answers `; 1 $ y` (on) or `; 2 $ y` (off).
- A pane is not visible when another Home page or Workspace is in front, its Trmx column is wholly
  off screen, a Linux window covers it, or the launcher is in the background or the
  screen is off. A pane that is partly covered (keyboard, sheet, notice, a
  float) or only unfocused is visible: focus is its own mode, 1004. A pane that becomes visible is
  reported at once; one that becomes hidden is reported after it has stayed hidden for 200 ms.
- The terminal keeps the state across a reset; only the mode itself is turned off.

## Text sizing (OSC 66)
<!-- asked: how do I make text larger in terminal with escape codes | big text block disappears when pane is too narrow | terminal text sizing -->

`ESC ] 66 ; s=2 ; Heading ESC \` draws "Heading" twice as large, across two rows and twice the
columns. The keys follow kitty's text sizing protocol: `s` 1 to 7 is the scale and the number of
rows the text takes; `w` 0 to 7 forces a width in cells before scaling (0 measures the text);
`n` and `d`, with `n` under `d`, draw the text at n/d of the block height, with `v` (0 top,
1 bottom, 2 centre) and `h` (0 left, 1 right, 2 centre) placing it inside the block. With `w` unset
every character is its own block; with `w` set the whole text is one block and anything past `w`
cells is cut. Text drawn at a fraction is smaller, so more of it fits: `n=1:d=2:w=2` holds four
characters.

What a program can rely on:

- The cursor moves `s × w` cells to the right on the same row, so the usual detection, writing a
  `w=2` character and reading the cursor position, answers "supported". No environment variable is
  involved.
- Writing over the top-left cell of a block removes the whole block; writing over any other cell
  blanks that cell. Erase, insert and delete sequences and scrolling inside a region remove every
  block they touch. A block larger than the screen is discarded.
- The cursor covers the whole block when it stands on any of its cells. Selecting any part of a
  block selects all of it, and copying yields its text once.
- When the pane becomes too narrow for a block, the text is shown at normal size on its first row
  and grows back when the pane is wide enough again. Rotating the phone keeps blocks whole.

Full-screen programs redraw on resize anyway; the narrow-pane rule matters only for text already in
the scrollback.

## Notifications (OSC 99), progress (OSC 9;4) and the clipboard (OSC 52)
<!-- asked: how do I send a notification from terminal command | clipboard read is blocked in terminal | terminal notifications -->

- **OSC 99** posts a notification in the phone's shade: named, replaceable, with an urgency. Its
  buttons become Android notification actions, and pressing one reports back to the program by
  number. Tapping the notification returns to the pane.
- **OSC 9;4;state;pct** reports a command's progress. An error marks the pane as needing you; 2.0
  draws no ring for the percentage.
- **OSC 52** writes the Android clipboard, and with `?` reads it. A write from a pane needs the
  launcher on screen; a read also needs **Settings → Workspace → Clipboard & compatibility → Let programs read the
  clipboard**.

Each escape shares one implementation with `launcherctl`, for a process that has no terminal to
write an escape into, such as a coding agent's tool runner: `launcherctl notify` (and
`notify --close` to remove one), `launcherctl progress`, and `launcherctl clipboard copy|paste`.
They attribute to the current pane unless `--pane` says otherwise. `launcherctl clipboard copy`
writes even while the launcher is off screen. See [LauncherCtl](LauncherCtl.md) and
[LauncherCtl API](LauncherCtl_API.md#notifications-progress-and-the-clipboard).

## Extended clipboard (OSC 5522)
<!-- asked: how do I copy an image to clipboard from terminal | kitten clipboard paste is not working | extended clipboard protocol -->

`kitten clipboard` works. The terminal implements kitty's
[clipboard protocol](https://sw.kovidgoyal.net/kitty/clipboard/) for text and pictures, on the same
Android clipboard `OSC 52` uses and under the same rules: a write needs the launcher on screen, and
a read needs it on screen and *Settings → Workspace → Clipboard & compatibility → Let programs read the clipboard* on. A refused
read is answered `status=EPERM`. `CSI ? 5522 $ p` answers `CSI ? 5522 ; 2 $ y` (supported, paste
events off) or `; 1 $ y` (on), so a program can tell the protocol is there before it uses it.

- **Read** (`type=read`): `text/plain` and `text/plain;charset=utf-8` are answered `OK`, `DATA`
  packets (3 KiB each, under the requested name) and `DONE`. A picture on the clipboard is offered
  in its own type (`image/png`, `image/jpeg`, …) and also as `image/png`, re-encoded on request;
  its text types are offered only when the clip has text beside the picture. The payload `.`
  lists the types on offer (none for an empty clipboard). A picture is read in the background and
  may carry up to 32 MiB; a larger one is `EFBIG`, one that cannot be read `EIO`. Every requested
  type is fetched before `OK`, so a failure is a single status, never half an answer.
- **Write** (`type=write`, `wdata` chunks, a bare `wdata` to end, optional `walias`): text is
  assembled and put on the clipboard; `image/*` data (sent under a picture type, or aliased to
  one) puts that picture on the clipboard instead, with the write's text as a second item when it
  carried any. Either way the answer is `type=write:status=DONE`. Chunks may split base64 groups;
  bad base64 is `EINVAL`, more than 64 MiB in all `EFBIG`. Other apps paste the picture through a
  content link the clipboard grants them; the newest five copied pictures are kept in the app's
  cache. Pictures do not go into the keyboard's clipboard history.
- **Paste events** (`CSI ? 5522 h`, off with `l`; saved, restored and reset like any private
  mode): while on, a paste is not typed into the program. Every way of pasting into the pane
  instead sends `type=read:status=OK`, one `type=read:status=DATA:mime=Lg==` packet listing the
  types on offer, and `type=read:status=DONE`, each with `pw=` carrying a single-use password.
  A read that brings the password back together with a `name=` is answered even with the setting
  off: the user pasted, which is consent. The password
  works once, for 60 seconds, and a newer paste replaces it; a read without it, or with a wrong
  one, is an ordinary read. The launcher still has to be on screen. A picture a keyboard inserts
  is offered the same way, and the program reads that picture rather than the clipboard.
- **`id`** is echoed on every answer, stripped to the spec's characters.
- **Other types**: reading a type the clipboard does not hold is `ENOSYS`; a write that carries only
  types other than text and pictures is `ENOSYS`, and such data next to text or a picture is
  dropped. `loc=primary` is `ENOSYS` (Android has no primary selection).
- **Not implemented**: the `pw`/`name` permission cache beyond the paste-event password; the
  setting is the gate for every other read.
- A refused read and an unset clipboard both reach the terminal as "nothing", so both answer
  `EPERM`; an empty but readable clipboard answers `OK`/`DONE` with no data.

## Touch reports (private mode 5523)
<!-- asked: how do I enable touch reports for a terminal app | touch events are not reaching my terminal program | raw touch reports -->

A program that draws its own page, such as a browser shown with kitty graphics, can take the
fingers raw and recognise taps, drags, flings, pinches and long presses itself. This mode is this
terminal's own; no other terminal has it.

`CSI ? 5523 h` turns it on, `CSI ? 5523 l` off. It is saved, restored and reset (RIS) like any
private mode and ends with the session. `CSI ? 5523 $ p` answers `CSI ? 5523 ; 1 $ y` (on) or
`; 2 $ y` (off), never "not recognised", so a program can probe for it.

While it is on, every finger on the pane is written to the program as

```
CSI < K ; I ; X ; Y ; T t
```

- **K**: 0 down, 1 move, 2 up, 3 cancel.
- **I**: the pointer id, from 0. It stays the same from the finger's down to its up or cancel; a
  second finger gets another.
- **X, Y**: the pixel of the text area under the finger, from 1 at the top-left, counted exactly
  as mode 1016 (SGR-Pixels mouse) counts it, and clamped to the text area.
- **T**: the event's time in milliseconds on a monotonic clock, masked to 31 bits. Only
  differences mean anything.

Each finger gets one down when it lands, one move per touch event in which its pixel changed (the
latest position only, no history), and one up when it lifts. When Android takes the gesture away,
every finger still down gets a cancel. A finger that lands outside the text area (the padding
around the grid) is not reported at all.

The terminal does nothing else with these fingers: no tap-to-click, no wheel, no fling, no
scrollback, no selection, no hold, no pinch font zoom, whatever mouse modes (1000, 1002, 1003,
1006, 1016) are set. A real mouse or trackpad is not a finger: it keeps reporting through the
mouse modes, and the keyboard is unchanged. A mode set while a finger is already down takes effect
from the next touch.

## kitty's own tools
<!-- asked: how do I use kitten icat to show images | kitten remote control does nothing in terminal | kitten tools -->

`kitten` installs from [tlstore](Tlstore.md). `kitten icat` works: it warns that it cannot create
shared memory and falls back to sending the picture through the terminal. `kitten clipboard` works
(OSC 5522, above). `kitten @` remote control does nothing.

## Key inspector
<!-- asked: how do I open key inspector in terminal | key inspector does not have a shortcut | inspect key events -->

**Key inspector** in the [command palette](Command_Palette_And_Actions.md) shows each key event,
the binding that claimed it, the active kitty keyboard flags, and the exact bytes written to the
shell. It has no shortcut of its own, so it can inspect any key.

## Terminal engine
<!-- asked: how do I switch to the fast terminal engine | how do I turn on libghostty | the ghostty engine makes emoji take two cells | terminal engine setting -->

Builds that carry libghostty-vt (Ghostty's terminal library) offer **Settings → Workspace →
Terminal core**:

- **Termux**, the default, is the Java engine Termux has always used.
- **libghostty** reads output with libghostty-vt. It handles heavy output much faster,
  keeps scrollback compressed when idle, and holds the screen still while a program draws a frame
  (synchronized output, mode 2026).

Measured on a Nothing Phone 2 (120 Hz):

| | Termux | libghostty |
|---|---|---|
| Reading output (13 MB of mixed text, nothing drawn) | 14–18 MB/s | 300–340 MB/s |
| `cat` of 200,000 lines on screen | about 5 s | about 1 s |
| Main thread's frame delay during that `cat` (p90) | 8.4 ms | 1.6 ms |
| Full-screen redraw, btop, typing while output streams | same | same |
| An animated kitty image: frames over twice the budget in 10 s | 15 | 30 |

Drawing is shared, so screens that redraw everything cost the same on both; libghostty pays off when
programs print a lot.

The choice applies to panes you open after changing it; open panes keep their engine. Drawing,
fonts, links, copy, prompt jumps, kitty images, sixel and keyboard are the same on both. Where libghostty differs:

- Emoji follow Ghostty's widths: an emoji with VS16 (❤️) and a flag take two cells, and programs can
  see this through mode 2027.
- Text sizing (OSC 66) prints as plain text; tlstore's headings fall back to one size.
- iTerm2 images are not shown.
- A kitty temporary-file transfer (`t=t`) is read only from the app's temporary folder; tools such
  as `kitten icat` notice and send the pixels directly instead.

If the app crashes in native code while a libghostty pane is open, new panes use Termux until the app
is updated, so a fault cannot bring the home screen down twice; force-stopping the app does not
count as a crash.

## Current limitations
<!-- asked: how do I transfer files through kitty graphics protocol | kitty remote control is not implemented | terminal limitations -->

- File (`t=f`) and temporary-file (`t=t`) transfers are accepted; a `t=t` file is deleted only when
  its path contains `tty-graphics-protocol` and sits in a temporary folder. Shared-memory (`t=s`)
  transfer is not possible: Android has no `shm_open`.
- Unsupported or oversized requests get a protocol error instead of using unbounded memory.
- Image geometry follows terminal cells, so changing a pane's size or font may make the program
  redraw or resend a picture.
- kitty file transfer (OSC 5113) and kitty remote control are not implemented.
- There is no bidirectional paragraph layout; complex scripts are shaped in logical order.
- Drawing uses Android's canvas; there is no GPU glyph atlas or custom gamma.
- The legacy-computing wedges, inverse shades, pattern fills and the octant block are drawn from
  the font, not as geometry (see [Terminal fonts](Terminal_Fonts.md#box-drawing-blocks-braille-and-powerline)).
- Workspace files do not record a window's layout, so a restored window starts under manual
  control.
- The launcher has one terminal screen; it does not open several top-level Android windows.
