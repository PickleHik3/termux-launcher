# launcherctl
<!-- asked: how do I control the launcher from a shell script | launcherctl command not found in my terminal | open apps from command line -->

`launcherctl` drives the launcher from a shell: open apps, open and drive panes and windows, post
notifications, report progress, use the clipboard, read notification history, raise or lower
the keyboard, and reach a few phone functions (vibration, the torch, the battery, volume, toasts and
the wallpaper). It is installed in `$PREFIX/bin` when the launcher starts, and works from any
shell, script or coding agent on the phone. For local AI models the companion command is `tai`;
see [On-device AI](On_Device_AI.md).

## How it works
<!-- asked: how do I find my launcherctl endpoint and token | launcherctl gave me an error pane_not_found | check launcherctl help -->

- It talks to the launcher's local server, using the address and token in `~/.launcherctl/endpoint`
  and `~/.launcherctl/token`. If they are missing, open the launcher once.
- The launcher only has to be running, not on screen. A command that needs the screen says so.
- Output is JSON. On an error it prints the server's answer (such as `not_owned` or
  `pane_not_found`) and exits 1; a mistake in the command line exits 2.
- `launcherctl --help` prints the full usage, and `launcherctl <group> --help` (for example
  `launcherctl pane --help`) one group's commands, flags and what they do. A group that needs a
  command, run without one, prints the same help and exits 2 instead of doing anything. The HTTP
  routes behind each command are in [LauncherCtl API](LauncherCtl_API.md).

**The ownership rule.** A pane or window opened through `launcherctl` belongs to the opener:
`write`, `read`, `wait`, `resize` and `close` only work on panes and windows opened this way.
`list`, `current`, `get` and `focus` work on every pane. Your own shells cannot be typed into or
read by a script.

Commands that report about "this pane" (`agent`, `notify`, `progress`) use `$TERMUX_LAUNCHER_PANE`,
which every launcher shell has, unless `--pane ID` names another.

## launch
<!-- asked: how do I open whatsapp from the command line | launcherctl launch did not find my app | start an app -->

```text
launcherctl launch <app name, package, or activity>
```

Opens an Android app, matched by name, package or activity; exact matches rank first. A Linux app
from the drawer opens on [the Linux display](X11_Display.md).

```sh
launcherctl launch whatsapp
```

## action
<!-- asked: how do I go to a workspace from a script | launcherctl action says needs_user | run command palette action from shell -->

```text
launcherctl action list [--json]
launcherctl action run <id> [NAME=VALUE...]
```

Runs what the command palette runs, by id: go Home or to a Workspace, open the app drawer, Overview,
edit mode or Settings, change the focused pane's size. `list` prints one action per line, separated by
tabs: its id, its name in the palette, and `NAME=` for each value it takes. The launcher has to be on
screen.

Not every action is open to a script. Closing a pane, pasting, copying or sharing a terminal's text,
dictation, restarting the phone and a few more are refused with `needs_user`: pick those in the
palette yourself. New panes and windows are refused too, since [`pane open`](#pane) and
[`window open`](#window) do that and give the script a pane of its own.

```sh
launcherctl action run wall.widgets       # Home
launcherctl action run workspace.go.2
launcherctl action list | grep -i drawer
```

## pane
<!-- asked: how do I open a new terminal pane | I cannot write to a pane I did not open | list open panes -->

```text
launcherctl pane open [--cwd DIR] [--title NAME] [--tag TAG] [--no-focus] [--print-id]
                      [--from ID] [--direction right|left|down|up]
                      [--size 0.1-0.9 | --columns N | --rows N] [--] [CMD ARGS...]
launcherctl pane current
launcherctl pane get <id>
launcherctl pane list
launcherctl pane focus <id>
launcherctl pane resize <id> --size 0.1-0.9 | --columns N | --rows N
launcherctl pane write <id> [--enter] <text>      (or the text on stdin)
launcherctl pane read <id> [--lines N]
launcherctl pane wait <id> (--match TEXT | --regex RE) [--timeout MS] [--lines N]
launcherctl pane close <id>
```

- `open` splits a new pane off the pane the command runs in and prints its `id`. With a command it
  runs that command in your login shell, and the shell stays when the command ends. It starts in
  the folder the command runs in unless `--cwd` names another. `--no-focus` leaves the keyboard
  where it is; `--tag` is a label `list` reports back; `--print-id` prints only the new pane's id,
  one line, instead of the JSON, so `id=$(launcherctl pane open --print-id …)` needs no parsing.
- Where the pane goes: it splits the focused tile, and Auto tile chooses the side and the size. `--from`,
  `--direction`, `--size`, `--columns` and `--rows` are accepted and ignored. On Home, or with a
  floating pane focused, `open` adds a new window instead.
- Auto tile sizes the panes: `resize` is still accepted, and answers `no_split`.
- `list` prints every window and pane. Each pane reports its `window`, whether it floats, and its
  `geometry`: left, top, columns and rows in cells within its window. `list` also prints
  `features`, what this launcher's pane commands can do (`info`, `wait` and `print-id` are the
  newest), for a script that may meet an older launcher.
- `current` prints the pane the command runs in, the way `get` prints any pane of the current
  session: the record `list` has, plus its window. Outside a launcher pane (`$TERMUX_LAUNCHER_PANE`
  unset) it says so and exits 2.
- `write` types into the pane; `--enter` presses Enter after it. At most 16 KiB per call.
- `read` prints the last lines of the pane, 60 by default, up to 500.
- `wait` returns as soon as one of the pane's last lines (60 by default, `--lines` for more)
  contains `TEXT`, or matches the regular expression `RE`, and prints that line as `text`. Text
  already in the pane counts. It gives up after `--timeout` milliseconds, 30000 by default and at
  most 300000, with `timeout`, or with `pane_not_running` when the pane's shell ends first; both
  exit 1. A timeout does not mean the command did not run, only that the text did not appear: read
  the pane before running it again.

```sh
id=$(launcherctl pane open --print-id --title tests --no-focus)
launcherctl pane write "$id" --enter 'make test'
launcherctl pane wait "$id" --regex 'passed|failed' --timeout 120000
launcherctl pane read "$id" --lines 40
launcherctl pane open --no-focus -- htop   # splits the focused pane
launcherctl pane current | jq .pane.geometry                          # with jq installed
```

## window
<!-- asked: how do I open a new full screen window | window close will not close my pane | open a window -->

```text
launcherctl window open [--cwd DIR] [--title NAME] [--no-focus] [--print-id] [--] CMD ARGS...
launcherctl window list
launcherctl window focus <id>
launcherctl window close <id>
```

`open` opens a whole new full-size window with its own title, not a pane beside the one on screen.
The command is required, and the window closes when it ends. `--cwd` is the folder it starts in,
the folder the command runs in by default; `--no-focus` keeps the current window in front while
the new one runs behind it. The `pane` commands reach the new window's pane by its `id` (also
printed as `pane`); `--print-id` prints only that id.

`list` prints the same windows and panes as `pane list`. `focus` brings a window to the front;
`close` closes one opened with `window open`, and only while every pane in it was opened that way.
Both take a window's `id` from `list`, or the `id` of any pane in it.

```sh
id=$(launcherctl window open --print-id --title tlstore --no-focus -- tlstore)
```

## agent
<!-- asked: how do I mark my agent as blocked | my agent status never shows up in the pane title | set agent status -->

```text
launcherctl agent working|blocked|idle|clear [--agent NAME] [--pane ID]
launcherctl agent session --agent NAME [--id ID]
launcherctl agent install-hooks
```

Tells the window titles what the AI coding agent in this pane is doing, so a pane
waiting on an answer is visible from anywhere. `session` says which conversation the agent is in. `install-hooks` adds the Claude Code hooks to `~/.claude/settings.json`,
Codex's to `~/.codex/hooks.json` and an OpenCode plugin file, leaving any hook already there alone;
Codex asks you to trust its hook once (`/hooks` in Codex). Details are in
[Agent status](Agent_Status.md).

```sh
launcherctl agent blocked --agent claude
```

## notify
<!-- asked: how do I send a notification from a script | my notification did not appear in the shade | post a notification -->

```text
launcherctl notify [--title T] [--id ID] [--urgency low|normal|critical] [--pane ID] <body>
launcherctl notify --close ID [--pane ID]
```

Posts a message in the phone's notification shade, exactly as the OSC 99 escape does. The body
comes from the arguments or from stdin. Sending the same `--id` again replaces the earlier message;
`--close ID` takes it down. `low` is silent, `critical` uses the urgent channel. Tapping the
notification returns to the pane. See [Notifications](Notifications.md).

```sh
launcherctl notify --title Build '42 tests passed'
```

## progress
<!-- asked: how do I report progress from a script | my pane still asks for attention after a failed build | progress ring -->

```text
launcherctl progress <0-100|clear|error [PCT]|indeterminate|paused [PCT]> [--pane ID]
```

Reports how far a command has got, as the OSC 9;4 escape does. `error` marks the pane as needing
you until you go to it. The percentage is kept with the pane, but 2.0 draws no progress ring for it.
`error` and `paused` keep the last percentage when none is given. Always `clear` when the work is
done.

```sh
launcherctl progress 42; launcherctl progress clear
```

## clipboard
<!-- asked: how do I copy text to the clipboard | paste will not work while the launcher is hidden | copy to clipboard -->

```text
launcherctl clipboard copy [<text>]      (or the text on stdin)
launcherctl clipboard paste
```

Writes or reads the Android clipboard, the one the terminal, the keyboard, the display and every
app share. `copy` works whether or not the launcher is on screen. `paste` only answers while the
launcher is on screen and **Settings → Workspace → Clipboard & compatibility → Let programs read the clipboard** is on.
The clipboard holds 102,400 characters; `copy` keeps the start of a longer text and answers
`"truncated": true`.

```sh
git diff | launcherctl clipboard copy
```

## notifications
<!-- asked: how do I read old notifications from an app | notification history shows no apps at all | view notification history -->

```text
launcherctl notifications [--app PKG|LABEL] [--since 7d|ISO] [--until 1d|ISO] [--query TEXT] [--limit N] [--json]
launcherctl notifications apps|active [--json]
launcherctl notifications clear [--app PKG|LABEL]
```

Reads the notification history of the apps you chose in **Settings → Home → Notification history** (none by default). Newest first, one line per message as
`time · app · title — text`, or JSON with `--json`. `--since` and `--until` take `90m`, `12h`,
`7d`, `2w` or an ISO date; `--app` takes a package or part of the app's name; `--limit` is 1 to
1000, 100 by default. `apps` lists the recorded apps, `active` lists what is in the shade now, and
`clear` deletes recorded messages. One-time codes are masked when they are stored, unless that is
switched off in Settings.

```sh
launcherctl notifications --app "Work Mail" --since 7d
```

## keyboard
<!-- asked: how do I show the on screen keyboard | the keyboard hides itself when I tap away | show the keyboard -->

```text
launcherctl keyboard show|hide [--source manual|focus] [--hold]
```

Raises or lowers the launcher's own keyboard. `--source manual` (the default) is you asking.
`--source focus` says a text field took focus or let it go: on the Display place it follows the
same rules as a tap, elsewhere it simply opens or closes the keyboard. `hide --hold` keeps the
keyboard down until this shell shows it again or ends. See [Keyboard](Keyboard.md).

```sh
launcherctl keyboard show --source focus
launcherctl keyboard hide --hold
```

## vibrate
<!-- asked: how do I make the phone vibrate | vibrate does nothing in silent mode | vibrate the phone -->

```text
launcherctl vibrate [-d MS] [--force]
```

Vibrates for `MS` milliseconds, 1000 by default and at most 10 seconds. Silent mode and your
vibration setting apply unless `--force` is given.

```sh
launcherctl vibrate -d 200
```

## torch
<!-- asked: how do I turn on the torch | torch says no torch on this phone | turn on flashlight -->

```text
launcherctl torch on|off
```

Switches the camera flash on or off. It fails with `no_torch` on a phone without one, and with
`torch_unavailable` while another app holds the camera.

```sh
launcherctl torch on
```

## battery
<!-- asked: how do I check battery percentage | battery output is hard to read | check battery status -->

```text
launcherctl battery
```

Prints the battery state as `termux-battery-status` does: `health`, `percentage`, `plugged`,
`status`, `temperature` (°C) and `current` (microamperes).

```sh
launcherctl battery
```

## volume
<!-- asked: how do I change the music volume | volume will not change ring while do not disturb is on | set music volume -->

```text
launcherctl volume [STREAM VALUE]
```

With no arguments, lists every stream with its volume and maximum. With a stream and a whole
number, sets it. Streams are `alarm`, `music`, `notification`, `ring`, `system` and `call`. A value
above the maximum is clamped; Android refuses ring and notification changes under Do Not Disturb.

```sh
launcherctl volume music 7
```

## toast
<!-- asked: how do I show a toast message | my toast disappeared too fast | show a toast -->

```text
launcherctl toast [--short] <text>
```

Shows a short message on screen: the launcher's own notice while it is on screen, a system toast
otherwise. Long by default; `--short` for a brief one.

```sh
launcherctl toast --short 'build done'
```

## motion-log
<!-- asked: how do I dump the motion log | motion log records nothing at all | clear motion log -->

```text
launcherctl motion-log dump
launcherctl motion-log clear
launcherctl motion-log places
launcherctl motion-log go home:N|workspace:N
```

With **Settings → System → Diagnostics → Motion log** on, the launcher notes each page change and resize as
one line with its uptime in milliseconds, in memory and in `adb logcat -s TermuxMotion`. `dump`
prints the last 2,000 lines, oldest first; `clear` empties them. Nothing is recorded while the
switch is off. For scripted checks, `places` prints Home's pages, the Workspaces with their windows
and the place in front as JSON, and `go` brings a place to the front (Home's page `N`, from 1, or
Workspace `N`).

```sh
launcherctl motion-log clear
launcherctl motion-log dump > motion.txt
```

## config
<!-- asked: how do I change the theme mode | config set refused my value and changed nothing | list launcher settings -->

```
launcherctl config list [--json]
launcherctl config get ID
launcherctl config set ID VALUE
launcherctl config export
launcherctl config apply FILE
```

Reads and changes the launcher's settings by id, the same ones Settings and edit mode
change. `list` prints every setting with its value; `set` takes effect at once while the launcher
is open. A value outside a setting's range is refused and nothing changes. `export` prints your
setup as `ID = VALUE` lines, and `apply` checks every line of a file before changing anything.
Every id, its values and its default are on the [settings reference](Settings_Reference.md).

```sh
launcherctl config set theme.mode dark
launcherctl config get terminal.scrollback
```

## look
<!-- asked: how do I set dock opacity | look set widgets is not allowed | change dock blur -->

```text
launcherctl look get PROPERTY [--element ELEMENT]
launcherctl look set PROPERTY VALUE [--element ELEMENT]
launcherctl look reset [PROPERTY] [--element ELEMENT]
```

Reads and sets the look the way edit mode's cards do, and nothing more.

- **Global**, without `--element`: `blur`, `opacity`, `tint`, `colour`, `corners`, `depth`, `edge`,
  `grain`, `rim`, `vibrancy` and `margin`.
- **A surface's own look**, with `--element status`, `dock` or `keyboard`: `opacity` and `blur`
  only. Setting one gives that surface its own value; everything else about it is Global's, so
  `--element` with any other property is refused.
- **The Terminal's Background**, with `--element background`: `opacity`, `blur` and `dim`
  (Wallpaper dim). These are the Terminal's own and never follow Global.

The look is the same on every page, so there is no `--page` or `--kind`. Menus, dialogs and
widgets wear Global and have no look of their own; `--element widgets`, `sheets` and `terminal`
are refused.

```text
launcherctl look set opacity 60 --element dock
launcherctl look set dim 30 --element background
```

Values are numbers, except `blur`, which takes a step from 0 to 7 or a size in dp such as `12dp`
(the Terminal's blur is always a size in dp, up to 48); `colour`, which takes `primary`,
`secondary` or `tertiary`; `rim`, which takes `off`, `hairline` or `bright`; and `corners`, which
takes dp or `auto`. A value outside a property's range is held to it.

`get` answers the value and whose it is: the element's own (`"from":"dock"`), Global's
(`"from":"Global"`), the shipped look (`"from":"shipped"`) or, for the Background, the Terminal's
(`"from":"Terminal"`). `set` changes one value and the launcher redraws at once. `reset` puts an
element back on Global, which is the reset arrow in the editor; without a property it resets
everything the element owns. Without `--element` it resets Global's own values, and for the
Background it puts the shipped numbers back.

```sh
launcherctl look set opacity 60 --element dock
launcherctl look get opacity --element dock
launcherctl look reset --element dock
```

## layout
<!-- asked: how do I replace the home layout | layout set rejected my file with a bad field | get home layout -->

```
launcherctl layout get <kind>
launcherctl layout set <kind> FILE
```

Prints or replaces one layout document (ADR 0020). `<kind>` is `home`, `terminal`,
`terminal_minimal` or `sizes` (the sizes every kind shares); `display` is accepted and is the
Terminal's. `set` checks the file
first and refuses it with the bad field named; nothing changes then. `set` replaces the whole
document: a field left out falls back to its default, so start from `layout get`. A known field
with a value the launcher cannot read (a placement that is not an
edge, an `icon_size` outside s/m/l/xl, a negative `*_order`, a size outside its range) is
refused; a field this build does not know is kept as it is. A good file is written whole and
shows at once.

```
launcherctl layout get home > h.json
# edit one value in h.json
launcherctl layout set home h.json
```

## wallpaper
<!-- asked: how do I set the lock screen wallpaper | wallpaper set failed with a big image file | set home wallpaper -->

```text
launcherctl wallpaper set FILE [--home|--lock|--both]
launcherctl wallpaper get
```

`set` makes a picture the wallpaper, through the same code as the launcher's wallpaper picker, on
the home screen, the lock screen or both (the default). The picture must be an image of at most
48 MB under the Termux home or shared storage. With the home screen included, the launcher's
colours and glass follow the new picture. `get` reports what is set now. See
[Look and themes](Look_And_Themes.md).

```sh
launcherctl wallpaper set ~/pics/a.jpg --lock
```

## x11 gpu
<!-- asked: how do I pick the best gpu profile | x11 gpu env exports are confusing | check gpu profile -->

```text
launcherctl x11 gpu [--env|--table|--wayland-env PROFILE [XDISPLAY]|--lent-ready|--lent-check [APPID]]
```

Says which graphics profile fits this phone for Linux apps on the display, and whether its packages
are installed; `pick` is the profile chosen on the Graphics acceleration page (`auto` uses the best one
that passed the benchmark on this phone, software until then), `in_use` / `in_use_env` what an app is
started with now, and `froze` the profiles that froze this phone. `--env` prints the exports an app gets
instead, ready to `eval`; `--table` prints the list of profiles the graphics benchmark tries.
`--wayland-env` prints the exports an app picked to `PROFILE` gets in a Linux window.
`--lent-ready` prints `ready` when the benchmark can check on this phone that frames reach the
screen without a copy (otherwise `sdk`, `switch-off` or `no-program`); `--lent-check` asks the
window host about the newest window of `APPID` (default `tl-gl-check`) and prints
`posts=N lent=M pattern=ok|bad:WHY`, or `window=none`, or `unavailable`. See
[GPU acceleration for your apps](X11_Display.md#gpu-acceleration-for-your-apps).

```sh
eval "$(launcherctl x11 gpu --env)"
```

## linux-apps and linux-app
<!-- asked: how do I open a linux app from the drawer | linux-app open says id unknown | list linux apps -->

```text
launcherctl linux-apps [--json]
launcherctl linux-app open ID
```

`linux-apps` lists the Linux apps the app drawer shows, one per line and separated by tabs: the id,
the name and the source (`termux`, or the container's name), with a fourth column `desktop` for a
whole desktop. `linux-app open` opens the app with that id exactly as a tap in the drawer would,
on the display you chose, and prints `opened ID` once the launch is handed over; it does not wait
for a window. It exits 1 with a one-line reason when the id is unknown or Linux apps are
unavailable (the launcher's home screen has to have been shown since it started).

```sh
launcherctl linux-apps | cut -f1,2
launcherctl linux-app open distro:arch:firefox
```

## dns
<!-- asked: how do I sync the dns file now | dns shows the wrong search domains | check dns settings -->

```text
launcherctl dns
launcherctl dns sync
```

Linux programs that read their own resolver file (Nix, proot distros) follow Android's active
network: the launcher keeps `$PREFIX/etc/android-dns/resolv.conf` in step with its DNS servers and
search domains. `dns` prints the network it follows, the search domains and the file; `dns sync`
reads the active network again now. With a private DNS host set in Android, the file holds 1.1.1.1 and
8.8.8.8 instead of the network's servers and `dns` says so.

## Termux:API commands on top of launcherctl
<!-- asked: how do I install termux api shims | tlstore refuses because the Termux:API app is installed | install termux api shims -->

The tlstore item `termux-api-shims` puts the familiar Termux:API commands in `~/.local/bin`, built
on these commands, so scripts written for Termux:API run without the Termux:API app:

| Termux:API command | launcherctl command |
| --- | --- |
| `termux-clipboard-get`, `termux-clipboard-set` | `clipboard paste`, `clipboard copy` |
| `termux-notification`, `termux-notification-remove` | `notify`, `notify --close` |
| `termux-notification-list` | `notifications active` |
| `termux-toast` | `toast` |
| `termux-vibrate` | `vibrate` |
| `termux-torch` | `torch` |
| `termux-battery-status` | `battery` |
| `termux-volume` | `volume` |
| `termux-wallpaper` | `wallpaper set` |

Install them with `tlstore install termux-api-shims`; tlstore refuses while the Termux:API
app is installed. See [Tlstore](Tlstore.md#termux-api-commands).
