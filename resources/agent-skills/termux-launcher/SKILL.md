---
name: termux-launcher
description: Use inside Termux Launcher (TERM_PROGRAM=termux-launcher) to run commands in terminals of their own, give work to another coding agent, show the user something beside the shell (a pane, an image, a web page), notify them, open an app or a place of the launcher, change its settings, look, Dock or layout, or answer how the launcher works and how to set it up.
---

# Termux Launcher

You run inside Termux Launcher: an Android terminal that is also the home screen and lays out panes like a tiling
window manager. What you know of Termux still holds (the same `$PREFIX`, the same `pkg`). This skill is what differs.

`TERM_PROGRAM` is `termux-launcher` in here. `TERMUX_LAUNCHER_PANE` is the id of your pane. Without it (OpenCode's tool
service, a cron job) you are in no pane, and commands about "this pane" need an id.

## launcherctl

`launcherctl` drives the launcher. The launcher writes it at every start, so its help is always right:

```sh
launcherctl --help          # the commands to start with
launcherctl --help all      # every command
launcherctl run --help      # one of them: usage, every flag, what it does
```

`run` and `wait` exit with your command's own code, and with 124 while it still runs or waits for an answer. `start` exits 0,
or with the command's code when that ended at once. All three exit 125 when `launcherctl` itself could not. The other
commands exit 1 when the launcher refuses, with its `code` and `message`, and 2 for a mistake in the command line. Don't
leave arguments off to see what a command wants: `launcherctl pane open` alone opens a pane.

| You want to... | Run | More in |
| --- | --- | --- |
| Run something long, or apart from your own shell, and get its output and exit code | `launcherctl run tests -- make test` | `launcherctl.md`, *Running commands* |
| Start a server or a long build and go on | `launcherctl start web -- npm run dev`, then `launcherctl wait web --for 'ready'` | the same |
| Give a part of the work to another coding agent | `launcherctl start tests --agent codex -- "Run the tests and fix what fails"` | `launcherctl.md`, *Another agent* |
| See what your terminals do, and what the user looks at | `launcherctl status` | the same |
| Show something in a pane beside you | `id=$(launcherctl pane open --print-id --no-focus)` | `launcherctl.md`, *Showing something in a pane* |
| Show an image | `sh "<skill dir>/show.sh" out.png` | `terminal.md` |
| Read or use a web page yourself, in a chat on the Assistant page | `launcherctl browser open ADDRESS` | *Web pages* below |
| Show a web page, or drive one from a terminal | `terminal-browser --help` | the same |
| Tell the user something while they are elsewhere | `launcherctl notify --title Build "42 tests passed"` | `launcherctl.md`, *Notify* |
| Put text on the clipboard | `cmd \| launcherctl clipboard copy` | the same |
| Open an app | `launcherctl apps mail`, then `launcherctl launch ID` | `launcherctl.md`, *Apps* |
| Open a Linux app | `launcherctl linux-apps`, then `launcherctl linux-app open ID` | `display.md` |
| Take the user to a place or a screen of the launcher | `launcherctl action list`, then `launcherctl action run ID` | `launcherctl.md`, *Command palette actions* |
| Go to, name or fill a Workspace | `launcherctl workspace list` | `launcherctl.md`, *Workspaces* |
| See how the launcher looks | `launcherctl screenshot home home.png` | `launcherctl.md`, *A picture of the launcher* |
| Change a setting, the look or a layout | `launcherctl settings find WORDS`, then `launcherctl settings set ID VALUE` | `launcherctl.md`, *Settings, the look and layouts* |
| Change how the launcher looks or is laid out as a whole: every part, and the words of a Dock line | read `docs/Change_The_Launcher.md` | the same |
| Move, add or take off apps, folders and widgets on Home, or change the pinned apps | `launcherctl home get > home.json`, then `launcherctl home set home.json` | the same |
| Save the launcher as it is, and go back to it | `launcherctl state save NAME`, then `launcherctl state restore NAME` | the same |
| Answer how the launcher works | read the page that `help.md` names | `help.md` |

`<skill dir>` is the folder of this file.

## Rules

- **You own what you open.** You can type in, read and close only terminals and panes that you opened with `launcherctl`.
  The user's and other agents' answer 403 `not_owned`; don't look for another way.
- **Draw in a pane you opened, never in your own.** An image, sized text or a full-screen program written into your own
  pane spoils what stands there, and your tool's output is a pipe, not the terminal.
- **Leave the user where they are.** `run`, `start` and `--no-focus` do; `show`, `launch` and an action take them somewhere,
  so use those when they asked to go or to see.
- **Clean up.** One or two panes, not a wall, and close them when done.
- **Settings, the look, layouts and the wallpaper are the user's**, and a change shows at once. From a pane nothing is saved for you:
  `launcherctl state save NAME` keeps what was there.
- **A question that a command puts to the user is theirs to answer.** Don't send a yes for them.
- **No secrets in a pane.** It is on the screen.
- **You can see the launcher, and nothing else on the screen.** `launcherctl screenshot [PLACE] FILE.png` makes a picture of
  Home, a Workspace or what is in front (`launcherctl.md`, *A picture of the launcher*). Other apps are not in it, and other
  people's terminals are empty in it.
- **Never start the app with `am start`.** It makes a second one that fights the first. Use `launcherctl launch`.
- **Your status reports itself** (working, needs you, idle), so don't call `launcherctl agent` by hand.

## Web pages

Show a page when the user would want to look at it: the site you are building, a preview, a page they asked for. To read
one yourself, `curl` is quicker, unless it needs a sign-in or builds itself with JavaScript.

**In a chat on the launcher's Assistant page** (`LAUNCHERCTL_CALLER` is set, `TERMUX_LAUNCHER_PANE` is not) use `launcherctl browser`.
The user does not see the page, and is asked only where something is sent, bought or deleted; for `terminal-browser` they
are asked at each command there. `launcherctl.md`, *A web page of your own*, says how. When it answers that it is not switched on,
tell the user where, and go on without it.

**In a terminal**, `terminal-browser` opens a page in a pane beside you and lets you drive it. If `command -v terminal-browser` finds nothing,
offer the user `tlstore install terminal-browser`. It brings a skill of its own with its commands; right after an install,
run `terminal-browser` once so that the skill is there.

## Helping the user with the launcher

Read the page before you answer, and answer from it: `help.md` says which one. Name a setting by its path on the screen
(Settings › … › …). When the guide does not say it, tell the user so. What you remember of Termux, or of an earlier
version, describes another app.
