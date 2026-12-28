# Tlstore
<!-- asked: how do I open tlstore | tlstore command not found | tlstore install fish-shell -->

Tlstore is the launcher's own store for the tools and configs it shows off but does not ship in the
APK: a fish shell setup, a few terminal programs, three coding agents, and more, all installed and
kept up to date by one command. The app puts `tlstore` in place for you, along with the shorter
`tl` and `tls`; all three names run the same store.

## Quick start
<!-- asked: how do I make fish my shell | my prompt does not match my wallpaper | open tlstore -->

```sh
tlstore install fish-shell
```

installs the whole fish setup in one go and makes fish the shell new sessions start in
(`tlstore remove fish-shell` puts the default shell back). The prompt follows your wallpaper once
Oh My Posh is ticked under **Settings → Workspace → TUI app themes**.
Then:

```sh
tlstore install
```

opens a picker over every item you do not have yet. Inside the launcher, plain `tlstore` with
nothing after it opens the store in a window of its own.

## What's in the store
<!-- asked: how do I see what an item does | dawn does not respond to ctrl slash | tlstore info dawn -->

Each item brings whatever it needs along with it. `tlstore list` shows what your edition has, and
`tlstore info <name>` says more about one.

| Item | What you get |
| --- | --- |
| `btop` | A resource monitor that sees the whole phone, run as the shell user through [Shizuku](Shizuku.md#the-privileged-lane). Launcher only. |
| `claude-code` | Claude Code, Anthropic's coding agent for the terminal. About 200 MB. Sign in by running `claude`. |
| `codex` | Codex, OpenAI's coding agent, from Termux's own package, about 400 MB (in the io.vaj.tl edition, the last codex-termux build, about 275 MB). Sign in by running `codex`. |
| `dawn` | A writing pad for the terminal: your markdown takes shape as you type. |
| `fastfetch` | System information beside an animated logo. Launcher only. |
| `fish-shell` | The fish shell with the launcher's setup: a prompt that follows your wallpaper colours, `eza`, `zoxide` and two plugins. |
| `herdr` | Herdr, a workspace for coding agents: they keep working after you close the terminal, and it shows which one needs you. |
| `herdr-gui` | Herdr's desktop app, on the [Linux display](X11_Display.md): your terminals and agents in one window. |
| `herdr-nightglass` | A glass look for `herdr-gui`. |
| `kitten` | Kitty's companion tool, for images and files in the terminal. |
| `mesa-wayland-egl` | Lets Linux apps use the graphics chip under [Wayland Display](X11_Display.md). Launcher only. |
| `opencode` | opencode, an open source coding agent for the terminal. About 200 MB. |
| `pulse-aaudio-sink` | Keeps Linux apps' sound playing after a pause. Launcher only. |
| `sigye` | A clock for the terminal. |
| `terminal-browser` | A real web browser in the terminal. It needs Termux's Electron, about 1 GB installed. Launcher only. |
| `termux-api-shims` | The Termux:API commands, working without the Termux:API app. See [Termux API commands](#termux-api-commands). Launcher only. |
| `tuios` | A window manager for the terminal that shows what your coding agents are doing. |

**Not every edition has every item.** `mesa-wayland-egl`, `pulse-aaudio-sink` and `terminal-browser` are for
the Termux edition only. `claude-code`, `codex`, `dawn`, `fastfetch` and `opencode` are for the Termux and
VAJ editions, and `herdr-gui` and `herdr-nightglass` cannot be installed on Trmx or Nix. The rest are for
all.

The coding agents' own updaters are switched off; `tlstore upgrade` is how they get new versions.
**dawn** asks the launcher's AI with `Ctrl+/`, using the model picked for **Assistant** in the [AI features](On_Device_AI.md#what-uses-it), and finds notes by meaning through the
**Dawn notes** feature. When the Assistant uses an online model, your open note goes to it too, unless
you picked a model on the phone in Dawn's own chat; see [Online model](On_Device_AI.md#online-model).

The wallpaper-matching prompt theme and the Neovim colour scheme are not tlstore items: they are
set up from **Settings → Workspace → TUI app themes**. See
[Look and themes](Look_And_Themes.md).

## Commands
<!-- asked: how do I check for updates | tlstore install command not found | tlstore doctor -->

| Command | What it does |
| --- | --- |
| `tlstore list` | Everything in the store; `*` marks what you have. `-i` only installed, `-a` only not installed |
| `tlstore search fish` | Find an item by name or description |
| `tlstore info fish-shell` | What an item is, its version, and where it goes |
| `tlstore install kitten sigye` | Install items by name, from the newest item list; with no name, open the picker |
| `tlstore remove kitten` | Remove an item tlstore installed |
| `tlstore update` | Fetch the newest item list and show what can be upgraded, tlstore included; installs nothing. `--offline` uses the item list you already have |
| `tlstore upgrade` | Bring everything up to date, tlstore itself too; `tlstore upgrade codex` does just that item |
| `tlstore rollback opencode` | Go back one version and hold the item there |
| `tlstore hold opencode` / `tlstore unhold opencode` | Keep an item at its version when you upgrade, or let it upgrade again |
| `tlstore refresh` | Fetch the newest item list without changing anything installed |
| `tlstore display` | Set up graphics for Linux apps on the display |
| `tlstore doctor` | Check that everything is in place |
| `tlstore self-update` | Bring tlstore itself up to date (`--check` only says) |
| `tlstore help` | The list of commands; `tlstore help install` or `tlstore install --help` is one command's own page |
| `tlstore version` | The tlstore and item-list versions |
| `tlstore readme kitten` | Where a copy of the item's README is saved |

- `--dry-run` on `install`, `remove`, `upgrade` and `rollback` shows what would happen and changes
  nothing.
- `-y` says yes to everything except replacing a config file of yours; `--configs` on `install`
  and `upgrade` answers that one too, for scripts.
- `--tsv` on `list`, `search`, `info` and `update --check` prints tab-separated columns for a
  program to read.
- `tlstore update <name>` still works, as `tlstore upgrade <name>`, for scripts written before
  tlstore 0.21.
- Exit status: 0 done, 1 something failed, 2 a mistake in what you typed.
- `tlstore shell` is gone; it is now `tlstore install fish-shell`.

## Going back a version
<!-- asked: how do I go back a version | rollback is not available for this item | tlstore rollback fish-shell -->

`tlstore rollback <name>` puts an item back at the version it had before its last update, then
holds it there so the next `tlstore upgrade` does not undo it.

- A held item is skipped by `tlstore upgrade` and marked in `tlstore list -i` and `tlstore info`.
- `tlstore upgrade <name>` upgrades it anyway and releases the hold. `tlstore unhold <name>` releases
  it without upgrading.
- Rollback goes one step only, to a version tlstore recorded.
- Package items, bundles and fish plugins cannot go back.

## Your config files are never replaced silently
<!-- asked: how do I keep my config file | tlstore keeps asking about my config | keep my config -->

When tlstore is about to write a config file you already have and yours is different, it shows you
the change and asks, defaulting to no. Answering yes leaves a timestamped backup beside your file.
Either answer is remembered, so you are not asked again until that file itself changes. In a
script, your file is kept and one line says so.

## Termux API commands
<!-- asked: how do I install termux api shims | tlstore says termux api is already installed | remove termux api -->

`tlstore install termux-api-shims` puts the familiar Termux:API commands in `~/.local/bin`:
`termux-clipboard-get`, `termux-clipboard-set`, `termux-notification`,
`termux-notification-remove`, `termux-notification-list`, `termux-toast`, `termux-vibrate`,
`termux-torch`, `termux-battery-status`, `termux-volume` and `termux-wallpaper`. They print what the
originals print and take the same options, so scripts written for Termux:API run unchanged, with no
companion app. Each one calls a [launcherctl](LauncherCtl.md#termuxapi-commands-on-top-of-launcherctl)
command.

- Options the launcher cannot honour (notification buttons, sounds, LED colours, toast position)
  are accepted and skipped with a one-line warning.
- When the launcher is not running, the commands exit non-zero and say why.
- tlstore refuses to install them while the Termux:API app is installed; uninstall the app first.
  The `termux-api` package can stay.

## Where things go
<!-- asked: where does tlstore install programs | my tools are not in termux bin | in dot local -->

The programs tlstore brings itself live under `~/.local` (in `~/.local/bin`, larger tools in
`~/.local/lib`), never in Termux's own `bin`, so a bootstrap reinstall never takes them with it.
New terminals find them by name, before a Termux program of the same name.
Codex, `fish`, `eza` and `zoxide` are Termux packages, and go where `pkg` puts them. Configs go where
the program that reads them expects, under `~/.config`. The list of items is signed, and tlstore only
accepts a newer list whose signature checks out.

## More
<!-- asked: where is the full tlstore guide | i can not find the guide | read the guide -->

Tlstore's full user guide (the store window's keys, the fish setup, which items are offered in the
launcher and in plain Termux, and how to install tlstore on plain Termux) lives with its source:
[PickleHik3/tlstore: docs/user/Tlstore.md](https://github.com/PickleHik3/tlstore/blob/main/docs/user/Tlstore.md).
