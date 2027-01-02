# launcherctl
<!-- asked: how do I control the launcher from a shell script | launcherctl command not found in my terminal | open apps from command line -->

`launcherctl` drives the launcher from a shell: run commands in terminals of their own, open apps, open
panes and windows, go to a Workspace, post notifications, use the clipboard, change settings, and reach a
few phone functions (vibration, the torch, the battery, volume, the wallpaper). It is installed in `$PREFIX/bin` when the
launcher starts, and works from any shell or script on the phone. Coding agents and the
[Assistant](On_Device_AI.md#let-the-assistant-run-commands) use it to work in the launcher; you may never need more than
`launcherctl launch`. For local AI models the companion command is `tai`; see
[On-device AI](On_Device_AI.md).

## How it works
<!-- asked: how do I find my launcherctl endpoint and token | launcherctl gave me an error pane_not_found | check launcherctl help -->

- `launcherctl --help` lists the commands to start with, and `launcherctl --help all` every one.
  `launcherctl <command> --help` (for example
  `launcherctl pane --help`) says what one takes and what it answers. A command that needs more words,
  run without them, prints the same help and does nothing.
- A command prints JSON, or lines of text where its help says so. It exits 0 when it worked, 1 when the
  launcher refused (the reason is in `code` and `message`), and 2 when the command line was wrong.
- `run`, `start` and `wait` exit with the code of the command in the terminal instead: see [run](#run).
- Text that starts with a dash goes after `--`.
- It talks to the launcher's local server, using the address and token in `~/.launcherctl/endpoint`
  and `~/.launcherctl/token`. If they are missing, open the launcher once. The launcher has to be
  running, not on the screen; a command that needs the screen says so. The HTTP routes are in
  [LauncherCtl API](LauncherCtl_API.md).

**Workspaces, windows and panes.** A Workspace is a numbered screen, a row of windows. A window is one
screenful of panes. A pane is one terminal or Linux app. A pane has an `id` and a short `number`, and
the commands take either. A window's id is the number of its first pane.

**Terminals with a name.** `run`, `start`, `status`, `read`, `wait`, `send`, `stop` and `show` work with
terminals you call by a name of your choice, such as `tests` or `web`. Each pane has names of its own, and so
has each chat with the Assistant: none can reach the terminals of another. From a pane they open as a window
beside its own, and you stay where you are. The Assistant's stay out of sight until you open them.

**What a script may touch.** Of the panes, `write`, `read`, `wait` and `close` work only on panes that were opened with
`launcherctl`: a script cannot type into your own terminals or read them. Looking, going to a pane and
resizing one work on every pane. **Settings → Workspace → Windows & panes → Let programs and agents
control panes** switches it all off.

**This pane.** Every terminal in the launcher has its pane's id in `$TERMUX_LAUNCHER_PANE`. `pane open` and
`window open` start from it, and `agent`, `notify` and `progress` report for it unless `--pane ID` names
another.

## run
<!-- asked: run a command and get its exit code | launcherctl exits with 124 | run tests in another terminal and wait for them | launcherctl run says busy -->

```text
launcherctl run NAME [--timeout TIME] [--cwd DIR] -- CMD [ARGS...]
```

Runs `CMD` in the terminal called `NAME` and waits for it. It prints what the command printed, says on
stderr how it ended, and exits with the command's own code. The first `run` with a name opens the terminal, in
the folder you are in or in `--cwd`. After that the terminal stays as the command left it, so `cd` and
`export` hold for the next one. A command that ends its shell, as `exit` does, closes the terminal.

One word after `--` is a line for the shell, with pipes and variables, so quote it. Several words are a program
and its arguments, just as they stand.

It waits for a minute, or for `--timeout`: `90`, `90s` or `5m`, and at most 10 minutes. Then the command goes
on and `run` exits.

| Exit code | What it means |
| --- | --- |
| The command's own | It has ended |
| 124 | It still runs, or waits for an answer: go on with [`wait`](#wait), or answer with [`send`](#send) |
| 125 | `launcherctl` could not run it, and says why. A terminal takes one command at a time, so a busy one refuses the next |

```sh
launcherctl run tests -- make test
launcherctl run tests --timeout 5m -- 'cd app && make 2>&1 | tail -40'
```

## start
<!-- asked: start a server and go on working | launcherctl start a long build in the background | keep a dev server running | start another agent from claude code | launcherctl --agent codex -->

```text
launcherctl start NAME [--cwd DIR] -- CMD [ARGS...]
launcherctl start NAME --agent AGENT [--model MODEL] [--cwd DIR] -- TEXT
```

The same as `run` without waiting, for a server, a watcher or a long build. It answers after a moment with
what the command has printed so far. When the command has ended by then, `start` exits with its code.

```sh
launcherctl start web -- npm run dev
launcherctl wait web --for 'ready in'
```

With `--agent` a coding agent works on TEXT: `claude`, `codex`, `opencode` or `pi`, when you have it installed and
[**Other agents**](On_Device_AI.md#let-the-assistant-give-work-to-other-agents) is on. TEXT is all it knows of the job. It
works in a chat on the Assistant page, where you see its steps and answer its questions. `wait NAME` waits until it is
done and prints its last words, `send NAME TEXT` tells it more, `stop NAME` stops it and `show NAME` opens its chat.

```sh
launcherctl start tests --agent codex -- "Run the tests in app/ and fix what fails"
launcherctl wait tests --timeout 10m
```

## status
<!-- asked: which of my terminals still run | launcherctl status shows nothing | see what an agent started -->

```text
launcherctl status [--json]
```

Prints what you have in front of you, then one line for each terminal with a name: how it stands (`running
12 min`, `waits for an answer`, `exit 2, 3 min ago`), its last command and, while that runs, the last line it
printed.

## read
<!-- asked: read the output of a command again | see more lines of what a terminal printed -->

```text
launcherctl read NAME [--lines N]
```

Prints what the last command in the terminal printed: its last 60 lines, or `N`, at most 2000.

## wait
<!-- asked: wait until the server is ready | wait for a command to finish in a script | launcherctl wait for a text -->

```text
launcherctl wait NAME [--for TEXT] [--timeout TIME]
```

Waits until the command in the terminal has ended, and answers as `run` does. With `--for` it returns as soon
as the command has printed `TEXT`, prints that line and exits 0, or 1 when the command ended without it.
`--timeout` is as for `run`.

## send
<!-- asked: answer yes to a program from a script | send ctrl c to a terminal | type into a running program -->

```text
launcherctl send NAME TEXT
launcherctl send NAME --key KEY
```

Types `TEXT` and Enter at the program that runs in the terminal, or presses one key: `ctrl+c`, `ctrl+d`,
`enter`, `esc`, `up` or `down`. It prints what the program shows a moment later. When nothing runs there it types
nothing.

```sh
launcherctl send tests y
launcherctl send web --key ctrl+c
```

## stop
<!-- asked: stop the server I started with launcherctl | close a terminal from a script -->

```text
launcherctl stop NAME
```

Ends what runs in the terminal and closes it.

## show
<!-- asked: open the terminal an agent works in | bring a workspace to the front from a script -->

```text
launcherctl show NAME
```

Brings the terminal in front, in a Workspace. `NAME` can also be the number or name of a Workspace.

## browser
<!-- asked: let claude code use a web page | launcherctl browser says it is for an agent | how does an agent open a website -->

```text
launcherctl browser open ADDRESS
launcherctl browser look
launcherctl browser click REF
launcherctl browser type REF TEXT
```

For a coding agent that answers in a
[chat on the Assistant page](On_Device_AI.md#chat-with-claude-code-codex-opencode-or-pi): it uses a web page in the
Assistant's browser. `launcherctl browser --help` has all steps. You see each step in the chat, and are asked before something is
sent, bought or deleted. It needs **Settings › AI › Experimental › Web browser**. In a terminal of your own it does nothing;
`terminal-browser` is for that.

## launch
<!-- asked: how do I open whatsapp from the command line | launcherctl launch did not find my app | start an app -->

```text
launcherctl launch <app name, package, or activity>
```

Opens the app that matches best by name, package or activity. When several match equally well it opens
none, answers `ambiguous` and lists them. A Linux app from the drawer opens on
[the Linux display](X11_Display.md).

```sh
launcherctl launch whatsapp
```

## apps
<!-- asked: how do I list installed apps from the shell | which name does launcherctl launch want | find an app's package name -->

```text
launcherctl apps [QUERY] [--json]
```

Lists the apps in the drawer, one per line: the name, a tab, and the id `launch` takes. `QUERY` keeps
those with these words in their name or package.

```sh
launcherctl apps mail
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

A script may not run every action. Closing a pane, pasting, copying or sharing a terminal's text,
dictation and a few more are refused with `needs_user`: pick those in the
palette yourself. New panes and windows are refused too, since [`pane open`](#pane) and
[`window open`](#window) do that and give the script a pane of its own.

```sh
launcherctl action run wall.widgets       # Home
launcherctl action run overview.toggle
launcherctl action list | grep -i drawer
```

## workspace
<!-- asked: how do I go to a workspace from a script | launcherctl workspace_not_found | name a workspace from the shell -->

```text
launcherctl workspace list [--json]
launcherctl workspace go N|NAME
launcherctl workspace rename N|NAME NEW-NAME
```

`list` prints one line per Workspace, separated by tabs: its number, its name, how many windows and panes
it has, and `current` for the one in front. `go` takes you there. `rename` with an empty name (`''`)
takes the name away.

A Workspace exists while something is in it. To make one, open a pane or a window with
`--workspace new`, or with `--workspace NAME` for one with a name. Numbers move up when an earlier
Workspace closes, so a script does better with a name.

```sh
launcherctl window open --workspace notes -- vim notes.md
launcherctl workspace go notes
```

## pane
<!-- asked: how do I open a new terminal pane | I cannot write to a pane I did not open | list open panes -->

```text
launcherctl pane open [options] [--] [CMD ARGS...]
launcherctl pane current
launcherctl pane list
launcherctl pane get ID
launcherctl pane focus ID
launcherctl pane resize ID --size 0.1-0.9 | --columns N | --rows N
launcherctl pane write ID [--enter] [TEXT...]      (or the text on stdin)
launcherctl pane read ID [--lines N] [--text]
launcherctl pane wait ID --match TEXT | --regex RE [--timeout MS] [--lines N]
launcherctl pane close ID
```

**`open`** splits the pane the command runs in. Where there is no room for another pane, the new one gets
a window of its own. With a command it runs that in your login shell, and the shell stays when the
command ends.

| Option | What it does |
| --- | --- |
| `--direction right\|left\|down\|up` | The side the new pane takes; without it, across the longer side |
| `--size 0.1-0.9` | Its part of the room, half by default. Or `--columns N`, or `--rows N` |
| `--title NAME` | What its title bar says |
| `--cwd DIR` | The folder it starts in, by default the one the command runs in |
| `--from ID` | Split that pane instead |
| `--workspace N\|NAME\|new` | Open it in that Workspace; a name there is none of makes one called so |
| `--no-focus` | Stay where you are. `--focus`, the default in a terminal, goes to the new pane |
| `--close` | Close the pane when the command ends. `--keep`, the default, keeps its shell |
| `--tag TAG` | A label `list` shows with the pane |
| `--print-id` | Print only the new pane's id |

A program that has no pane of its own, such as the Assistant, gets a new Workspace for the first pane it
opens, the next ones join it there, and you stay where you are.

**`list`** prints every window of every Workspace with its panes. `current` and `get` print one pane and
its window. A pane's record has its `id`, `number`, `kind` (`shell`, `linux_app` or `display`), `name`,
`title`, `cwd`, `window`, `workspace`, `focused`, `visible`, `floating`, `columns`, `rows` and
`geometry`, its place in the window in cells. A Linux app has a `number` and no `id`.

**`resize`** gives a pane a part of the room it shares with its neighbour, or a width or height in cells. A
pane that stands alone in that direction answers `no_split`.

**`write`** types into the pane, and `--enter` presses Enter after the text. Every other word after the id is typed
as it stands, dashes and all; a text that starts with a dash goes after `--`. From stdin the newlines at the
end are left out. At most 16 KiB per call.

**`read`** prints the pane's last lines, 60 by default and 500 at most, as `text` in JSON. With `--text` it
prints just the lines.

**`wait`** returns as soon as one of the pane's last lines contains `TEXT`, or matches the regular
expression `RE`, and prints that line as `text`. Lines already there count. It gives up with `timeout`
after `--timeout` milliseconds, 30000 by default and at most 300000, or with `pane_not_running` when
the pane's shell ends first. After a timeout the command may still be running: read the pane before you
run it again.

```sh
id=$(launcherctl pane open --print-id --title tests --no-focus)
launcherctl pane write "$id" --enter 'make test'
launcherctl pane wait "$id" --regex 'passed|failed' --timeout 120000
launcherctl pane read "$id" --lines 40 --text
launcherctl pane close "$id"
launcherctl pane open --direction down --size 0.3 --no-focus -- htop
```

## window
<!-- asked: how do I open a new full screen window | window close will not close my pane | open a window -->

```text
launcherctl window open [options] [--] [CMD ARGS...]
launcherctl window list
launcherctl window focus ID
launcherctl window close ID
```

`open` makes a window with one pane, right of the window the command runs in, whatever **Auto tile** is set
to. The window closes when its command ends; without a command it holds a shell. It takes the options of
`pane open` but for `--direction` and the sizes, and here `--close` is the default. The `id` it prints is
the pane's, for the `pane` commands; `windowId` is the window's.

`list` prints what `pane list` prints. `focus` goes to the window and the pane last used in it. `close`
closes every pane in it, and only when all of them were opened with `launcherctl`. `ID` is a window's id
from the list, or the id or number of any pane in it.

```sh
launcherctl window open --title monitor --no-focus -- htop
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
<!-- asked: how do I mark a pane that failed | my pane still asks for attention after a failed build | progress from a script -->

```text
launcherctl progress <0-100|clear|error [PCT]|indeterminate|paused [PCT]> [--pane ID]
```

`error` marks this pane as needing you, until you go to it or a `clear`. The other states are kept with
the pane, as the OSC 9;4 escape keeps them, and are shown nowhere: to say how far something is, print it
in the pane or use [`notify`](#notify).

```sh
make || launcherctl progress error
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

## root
<!-- asked: how do I turn wifi off from a script | launcherctl root says root_unavailable | reboot the phone from the shell -->

```text
launcherctl root lock
launcherctl root reboot [recovery|bootloader]
launcherctl root wifi|data|airplane|dnd on|off
```

What Android lets only root do, on a phone with root access given to the launcher; without it they answer
`root_unavailable`. `lock` turns the screen off. `dnd on` lets priority notifications through. `reboot`
works only while **Let launcherctl restart the phone** is on, under **Settings → System → Permissions &
services → Shizuku**.

```sh
launcherctl root wifi off
```

## screenshot
<!-- asked: take a screenshot of the launcher from a script | can an agent see my home screen | picture of a workspace | what does a screenshot leave out -->

```text
launcherctl screenshot [PLACE] FILE.png
```

A picture of the launcher as it looks now. `PLACE` is `home`, `home:N`, `workspace`, `workspace:N`, `display` or `front`, which is what
you see and what you get without it. The place need not be in front: you stay where you are.

Terminals and Linux apps are empty in the picture, except the terminal the command runs in and the ones it opened. Home
is shown as it is, with its widgets. Nothing outside the launcher is ever in it.

```sh
launcherctl screenshot home home.png
launcherctl screenshot workspace:2 ~/w2.png
```

## state
<!-- asked: save my launcher setup before changing it | go back to how the launcher looked before | undo what an agent changed | list saved states -->

```text
launcherctl state save NAME
launcherctl state list [--json]
launcherctl state restore STATE
```

Saves the launcher as it is, and puts it back. A state holds the settings, the Dock, the pinned apps, what is on Home's pages,
the layouts, the wallpapers and the files under `~/.termux` and `~/.config/terl` that say how the launcher looks. It holds no chats, models or accounts,
and none of the Assistant's own settings.

`save` keeps all of it under a name, in place of an earlier state with that name. Before a chat of the Assistant's changes the
launcher, the launcher saves itself, so that needs no `save`. The ten newest states are kept, and they are also in **Settings › System › Backup & restore**.
`list` prints a line for each: its id, when it was saved, and its name.

`restore` takes an id or a name. A state you saved puts everything back to how it was then. One of a chat puts back what that
chat changed; what was changed again since stays, and the answer names it under `changed_since`. What was there before is
saved first.

```sh
launcherctl state save 'before the blue theme'
launcherctl state restore 'before the blue theme'
```

## motion-log
<!-- asked: how do I dump the motion log | motion log records nothing at all | clear motion log -->

```text
launcherctl motion-log dump
launcherctl motion-log clear
launcherctl motion-log places
launcherctl motion-log go home:N|workspace:N
launcherctl motion-log probe on|off
```

With **Settings → System → Diagnostics → Motion log** on, the launcher notes each page change and resize as
one line with its uptime in milliseconds, in memory and in `adb logcat -s TermuxMotion`. `dump`
prints the last 2,000 lines, oldest first; `clear` empties them. Nothing is recorded while the
switch is off. For scripted checks, `places` prints Home's pages, the Workspaces with their windows
and the place in front as JSON, and `go` brings a place to the front (Home's page `N`, from 1, or
Workspace `N`). `probe on` makes the launcher write where each view and the wallpaper stand, frame by
frame, into a system trace that records at the time; it costs time in every frame until `probe off`.

```sh
launcherctl motion-log clear
launcherctl motion-log dump > motion.txt
```

## settings
<!-- asked: find a setting from the shell | which id does a setting have | change one setting from a script -->

```text
launcherctl settings find WORDS...
launcherctl settings get ID
launcherctl settings set ID VALUE
```

`find` prints the settings that match the words, one a line: the id, the name, the value it has and the values it
takes. `get` and `set` are those of [config](#config), which also has all settings at once and as a file.

```sh
launcherctl settings find dark theme
launcherctl settings set theme.mode dark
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
is open. A value outside a setting's range is refused and nothing changes. A switch that needs others moved,
such as Glass refraction while Reduce idle activity holds it off, moves them as its row in Settings does: the
answer names them under `also`. A `note` says what Android still has to allow before the change shows. `export` prints your
setup as `ID = VALUE` lines, and `apply` checks every line of a file before changing anything.
Every id, its values and its default are on the [settings reference](Settings_Reference.md).

```sh
launcherctl config set theme.mode dark
launcherctl config get terminal.scrollback
```

## look
<!-- asked: how do I set dock opacity | look set widgets is not allowed | change dock blur -->

What edit mode sets is a setting like any other, under [config](#config): `look` (the Look),
`look.custom.*` (the Custom Look), `look.corners`, `look.tint`, `look.film_grain` and
`look.edge_width` for every surface, and the own values of the Dock (`look.control-bar.*`), the
keyboard (`look.keyboard.*`) and the windows (`look.windows.*`). An own value set to `follow` goes
back to the Look. [Settings reference](Settings_Reference.md#look) lists them with their ranges.

```sh
launcherctl config set look frost
launcherctl config set look.control-bar.opacity 60
launcherctl config set look.control-bar.opacity follow
```

`launcherctl look` sets the few values that are kept apart from those:

```text
launcherctl look get PROPERTY [--element background]
launcherctl look set PROPERTY VALUE [--element background]
launcherctl look reset [PROPERTY] [--element background]
```

- **Global**, without `--element`: `depth`, `shine`, `vibrancy`, `corners` and `margin`.
- **The Terminal's Background**, with `--element background`: `dim` (Wallpaper dim).

```sh
launcherctl look set depth 30
launcherctl look set dim 30 --element background
```

Values are numbers. A value outside a property's range is held to it.

`get` answers the value and whose it is: Global's (`"from":"Global"`), the shipped look
(`"from":"shipped"`) or the Terminal's (`"from":"Terminal"`). `set` changes one value and the
launcher redraws at once. `reset` puts the shipped value back; without a property it resets every
one of them. A property or an element that has moved to `config` is refused, naming the setting to
use.

## home
<!-- asked: move home screen icons by command | add a clock widget from the shell | change the pinned apps with launcherctl | home set refused my file -->

```
launcherctl home get
launcherctl home set FILE
launcherctl home widgets
```

What is on Home's pages, and the pinned apps. `get` prints both as JSON, `set` has Home hold what the file says, and `widgets`
lists the launcher's own widgets with their sizes and options. What can stand in a file is under
[Home's pages and the pinned apps](Change_The_Launcher.md#homes-pages-and-the-pinned-apps).

```
launcherctl home get > home.json
# move, change, add or take out items in home.json
launcherctl home set home.json
```

`set` answers with the names of what was `added`, `removed` and `changed`, with `pages` if their order, names or number changed, and with `pinned` if that changed. Where anything in the
file can't be done, nothing is, and `message` names all of it. The answer is `locked` while **Lock Home layout** is on and the file
changes the pages, and `busy` while you have something on Home in hand.

## layout
<!-- asked: how do I replace the home layout | layout set rejected my file with a bad field | get home layout | see a dock layout before I use it | picture of a proposed layout -->

```
launcherctl layout get <kind>
launcherctl layout set <kind> FILE
launcherctl layout picture PLACE FILE... OUT.png
```

Prints or replaces one layout document (ADR 0020). `<kind>` is `home`, `terminal` or
`sizes` (the sizes every kind shares); `display` is accepted and is the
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

`picture` shows how a place would look with a layout, and puts nothing on: your screen and your settings stay as they are.
`PLACE` is `home`, `home:N`, `workspace`, `workspace:N` or `display`. A `FILE` is a layout as `layout get` prints it, or lines of
the Dock as `config export` prints them. More than one are drawn together. Other lines may be in a file where they say what is
set already, so a whole export with one Dock row changed works; a line that would change something else is refused with its name,
since a picture cannot show it ahead of time. So is another grid for Home's widgets (`widget_columns`, `widget_rows`): they would
be moved to fit it. Terminals are empty in it, as in a [screenshot](#screenshot).

```
echo 'bar.home.row.1 = apps*60% search' > wide.conf
launcherctl layout picture home wide.conf wide.png
launcherctl config apply wide.conf        # puts it on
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
colours and glass follow the new picture, and a shader or video that was playing there ends. `get`
reports what is set now. See [Look and themes](Look_And_Themes.md).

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
