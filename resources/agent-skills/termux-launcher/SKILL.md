---
name: termux-launcher
description: Use when running as a coding agent (Claude Code, Codex, OpenCode, pi or any agent) inside Termux Launcher (TERM_PROGRAM=termux-launcher) and you want to run a command in a terminal of its own and get its output and exit code, start a server or a long build, show something in a pane or window, notify the user, set your working/blocked/idle status, open an app or a browser on the display, move around the launcher (Home, a Workspace, the app drawer, Overview, Settings) or run most command palette actions, use terminal graphics/text features like kitty images or sized text, use terminal-browser to show or drive a web page beside the user, or change the launcher's settings, look, layout or wallpaper when the user asks. Also use when the user asks for help setting up or configuring Termux Launcher, or asks how something in the launcher works: settings, keyboard, panes, widgets, on-device AI, tlstore, Shizuku, X11, or the Nix or VAJ edition.
---

# Termux Launcher

You're running inside Termux Launcher, an Android terminal that's also the home screen and tiles
panes like a tiling window manager. Everything you know about stock Termux still holds (same
`$PREFIX`, same `pkg`); this skill is the delta.

## Detect it

```sh
[ "$TERM_PROGRAM" = termux-launcher ] || exit 0
```

`TERMUX_LAUNCHER_PANE` (this pane's id), `TERM_PROGRAM_VERSION`, `COLORTERM=truecolor` are also
set. `$TERMUX_APP__PACKAGE_NAME` names the edition (`com.termux`, `io.trmx.tl`,
`com.termux.launcher.nix`, `io.vaj.tl`) if you need to branch on that. Without `TERMUX_LAUNCHER_PANE` (opencode's tool
service, a cron job) you are not in a pane: commands about "this pane" need an explicit id.

## Learn the installed CLI

`launcherctl` on `PATH` drives the launcher. The installed script is the authority for syntax:
the launcher rewrites it on every start, so it always matches the launcher you are talking to.
Start with:

```sh
launcherctl --help          # the commands to start with
launcherctl --help all      # every command
launcherctl run --help      # one of them: usage, every flag, what it does
```

Any group takes `--help`: `run`, `start`, `status`, `read`, `wait`, `send`, `stop`, `show`, `settings`, `launch`, `apps`, `action`, `workspace`, `pane`, `window`, `agent`, `notify`, `progress`, `clipboard`,
`notifications`, `keyboard`, `vibrate`, `torch`, `battery`, `motion-log`, `look`, `config`,
`layout`, `volume`, `toast`, `wallpaper`, `x11`, `linux-apps`, `linux-app`, `dns`, `media`, `root`.
A group that needs a command, run bare, prints its help and exits 2 without acting. Do not probe a
command by leaving arguments off: `launcherctl pane open` with nothing else is valid and opens a
pane. Output is JSON, or lines where the help says so; a refusal prints its `code` and `message` and
exits 1, a command-line mistake exits 2. `run`, `start` and `wait` exit with the code of your command
instead, 124 while it still runs and 125 when nothing ran.

## Three rules

1. **You own only what you open.** Your named terminals are yours alone, and other agents' are theirs.
   `launcherctl pane` `write`, `read`, `wait` and `close` work only on
   panes opened with `launcherctl` — every other pane, including the user's own shells, answers 403
   `not_owned`. `current`, `get`, `list`, `focus` and `resize` work on anything.
2. **Draw in your own pane, never in the one you're running in.** Anything that puts pixels or
   sized text on the grid (an image, `kitten icat`, OSC 66) belongs in a pane you open with
   `launcherctl pane open`. Writing it into your own pane corrupts whatever your shell or a TUI is
   showing there — and your shell tool's stdout is a pipe anyway, not the terminal. Things that
   don't draw (a notification, a progress report, the clipboard) aren't escapes for you at all:
   `launcherctl notify|progress|clipboard` does them over the local API from any process.
3. **Never relaunch the app** with `am start -n com.termux/.app.TermuxActivity` — it spins up a
   second instance that fights the running one. Use `launcherctl launch` or `pane focus` instead.

## Where to look

| You want to... | Read | Or just run |
| --- | --- | --- |
| Run a command in a terminal of its own and get its output and exit code | `launcherctl.md` → *Running commands* | `launcherctl run tests -- make test` |
| Start a server or a long build and go on | `launcherctl.md` → *Running commands* | `launcherctl start web -- npm run dev`, then `launcherctl wait web --for 'ready'` |
| See what your terminals do, and what the user looks at | `launcherctl.md` → *Running commands* | `launcherctl status` |
| Show something in a pane beside you | `launcherctl.md` → *Showing something in a pane* | `id=$(launcherctl pane open --print-id --no-focus)` |
| Know where you are (your window, your pane's size) | `launcherctl.md` | `launcherctl pane current` |
| Open/drive a pane or window, launch an app, report agent status, show/hide keyboard | `launcherctl.md` | `launcherctl <group> --help` |
| Find an app's id | `launcherctl.md` | `launcherctl apps mail` |
| Go to a Workspace, name one, or open your work in one of its own | `launcherctl.md` → *Workspaces* | `launcherctl workspace list` |
| Go to a place or open a launcher screen for the user | `launcherctl.md` → *Command palette actions* | `launcherctl action list`, then `launcherctl action run ID` |
| Notify the user | `launcherctl.md` | `launcherctl notify [--title T] "body"` (or `scripts/notify.sh`) |
| Mark a pane that failed | `launcherctl.md` | `launcherctl progress error`, then `clear` |
| Put text on the clipboard | `launcherctl.md` | `launcherctl clipboard copy "text"` / `cmd \| launcherctl clipboard copy` |
| Show an image | `terminal.md` | `sh "<skill dir>/scripts/show.sh" out.png` |
| Use kitty graphics/text-sizing/links directly | `terminal.md` | — |
| Open a Linux app on the display | `display.md` | `launcherctl linux-apps`, then `launcherctl linux-app open ID` |
| Change a setting, the glass look or a layout (only when asked) | `launcherctl.md` → *Settings, the look and layouts* | `launcherctl settings find WORDS`, then `launcherctl settings set ID VALUE` |
| Set the wallpaper (only when asked) | `launcherctl.md` | `launcherctl wallpaper set FILE` |
| Show or drive a web page beside the user | *terminal-browser* below | `terminal-browser --help` |
| Answer how the launcher works or how to set it up | `help.md` | — |

`<skill dir>` is wherever this file lives. It is installed at `~/.agents/skills/termux-launcher/`,
with `~/.claude/skills/termux-launcher` linked to it.
Run scripts as `sh "<skill dir>/scripts/x.sh"` — they're POSIX sh, no shebang dependency assumed.

## Helping the user with the launcher

When the user asks how something in the launcher works or how to set it up, read the matching page
under `<skill dir>/docs/` before you answer; `help.md` says which page answers what. Answer from the
page, name the setting by its real on-screen path (Settings → … → …), and say so when the docs do
not cover it. Upstream Termux docs and your memory describe a different app.

## terminal-browser

When the user wants a web page shown beside the shell, or wants you to drive a browser, use
`terminal-browser` if `command -v terminal-browser` finds it; otherwise offer
`tlstore install terminal-browser`. It opens its own pane through the launcher's pane API, and
places it beside you when `launcherctl pane list` lists `placement` under `"features"`. Run
`terminal-browser --help` for its commands. Never draw a page into your own pane. Driving it
is in its own skill, which its first run links into `~/.claude/skills`, `~/.codex/skills` and
`~/.agents/skills`; after a fresh install, run `terminal-browser` once so the skill is there.

## Terminals in one breath

`launcherctl run NAME -- CMD` runs it, waits and gives you the output and the exit code; `start` does not wait;
`wait`, `read`, `send` and `stop` go on from there, and `status` lists them. The user is not taken anywhere. For a place on
the screen, such as an image beside you, open a pane (`--no-focus`, `--print-id`) and close it when done. The
workflow, with the reasons, is in `launcherctl.md`.

`notify`, `progress` and `clipboard` work from any process — no terminal, no tty, no
`TERMUX_LAUNCHER_PANE` needed (they fall back to the current pane). They are the same code the
OSC 99 / OSC 9;4 / OSC 52 escapes run, just reachable over HTTP.

## Manners

- One or two panes, not a wall. Open one to show something, `pane close` it when done.
- Never `write` secrets into a pane — it's visible on screen.
- Name panes by id. Never rely on whichever pane the user has focused.
- Clear a progress report when you're actually done; don't leave its error on the pane.
- No screenshot exists anywhere in this stack. A web page you can read and drive only through
  terminal-browser; anything on the X11 display you cannot see, so say so plainly.
- Your working/idle/blocked status reports itself: through Claude Code's hooks once
  `launcherctl agent install-hooks` has wired them, and from the window title and screen for
  Codex, OpenCode and the rest. Don't also spam `launcherctl agent` calls by hand.
- An action moves the user's screen: run one when they asked to go somewhere or see something, not
  to look around.
- Settings, the look, layouts and the wallpaper are the user's: change them only when asked, and
  say what you changed.
