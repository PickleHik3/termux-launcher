# Terminal features: graphics, notifications, text

Depth: `docs/Terminal_Kitty_Protocols.md`,
`docs/Programs_Inside_The_Terminal.md`.

## The one constraint that shapes everything here

Your shell tool captures stdout/stderr into a pipe — it does **not** write to the pane's real
terminal device. A bare `printf '\033]99;...'` from a tool call goes nowhere. Two different
answers follow, depending on what the escape does:

- **Things that don't draw** — a notification, a progress report, the clipboard — are not
  escapes for you at all. `launcherctl notify`, `launcherctl progress` and
  `launcherctl clipboard copy` run the very same code OSC 99, OSC 9;4 and OSC 52 run inside the
  app, over the local HTTP API, so they work from **any** process: Claude Code's tools, opencode
  2's background tool service (parent PID 1, stdin `/dev/null`, no tty, no
  `TERMUX_LAUNCHER_PANE`), a pipe, a cron job. Without a pane id they attribute to the current
  pane; `--pane ID` picks another. See `launcherctl.md`. (`launcherctl agent` still wants
  `--pane` in opencode, since a status belongs to a specific pane.)
- **Anything that draws** (an image, OSC 66 sized text, styled TUI output) must **never** go to
  your own pane — even if you could reach its tty, you'd scribble over whatever your own output
  or a TUI is showing there. Draw in a pane you open for the purpose:
  `launcherctl pane open --no-focus --title … -- <cmd>` (see `launcherctl.md`). `show.sh`
  does this for a single image. For anything more (multiple sequences, a script driving a TUI),
  write a small script to a temp file and run *that* in the opened pane, e.g.:
  ```sh
  cat >"$TMPDIR/draw.sh" <<'EOF'
  #!/bin/sh
  printf '\033]66;s=2;Report\033\\\n'
  cat results.txt
  EOF
  launcherctl pane open --no-focus --title report -- sh "$TMPDIR/draw.sh"
  ```

## Detection

```sh
[ "$TERM_PROGRAM" = termux-launcher ] || exit 0   # branch on this, not on TERM
```

`TERM_PROGRAM_VERSION` carries the installed version; `TERM` stays `xterm-256color` unless the
user opted into `terminal-term = xterm-kitty`. `TERMUX_LAUNCHER_PANE` is this pane's id — the
same id the `launcherctl pane` and `agent` routes address. `COLORTERM=truecolor` always. XTVERSION
answers `termux-launcher(<version>)`.

A TUI that only turns on kitty features for `TERM_PROGRAM=kitty` (older Neovim image plugins) can
be told per-invocation: `TERM_PROGRAM=kitty nvim file.md`. Don't export it shell-wide — it breaks
your own and others' `TERM_PROGRAM=termux-launcher` checks and makes some tools assume kitty
features that aren't here (shared-memory image transfer, OSC 5113 file transfer, `kitten @`
remote control — none of those work).

## Notifications, progress, clipboard

Use `launcherctl notify`, `progress` and `clipboard` (`launcherctl.md`, *Notify, progress, clipboard*). A program that has
a terminal can send the escapes instead: OSC 99 for a notification, with buttons if it needs them, OSC 9;4 for progress,
OSC 52 for the clipboard. OSC 9 and OSC 777 are weaker: a line in the app, seen only while the launcher is on the screen.

## Graphics

Kitty graphics Tier 2 (direct PNG/RGBA, chunking, placements, animation, Unicode placeholders),
plus sixel and iTerm inline images (OSC 1337). No shared-memory transfer (`t=s` — Android has no
`shm_open`), no kitty file transfer (OSC 5113), no `kitten @` remote control.

```sh
sh "<skill dir>/show.sh" out.png               # opens a pane: kitten icat --hold out.png
```

Or directly, always in a pane you open (never your own):

```sh
launcherctl pane open --no-focus --title preview -- kitten icat --hold out.png
launcherctl pane open --no-focus --title preview -- timg -pk out.png
launcherctl pane open --no-focus --title preview -- chafa -f kitty out.png
```

`kitten` is installed via tlstore (`tlstore install kitten`); `show.sh` checks for it and fails
with a clear message if missing.

## Text sizing (OSC 66)

`ESC ] 66 ; s=2 ; Heading ESC \` draws text 2-7x larger. Draw-only — same rule applies: send it in
a pane you opened, never your own. Full syntax: `docs/Terminal_Kitty_Protocols.md`, *Text sizing*.

## Links and prompts

- **OSC 8 hyperlinks**: only `http`, `https`, `mailto`, `tel`, `sms`, `geo`, `ftp`, `ftps` open on
  tap; other schemes (including `file://`) are copy-only. Emitting one from your own pane is
  safe — it's a link, not a drawn block.
- **OSC 133 / OSC 7**: prompt marks and cwd reporting, for shell integration — not something you
  need to emit yourself.

## Kitty keyboard protocol, mouse modes, DECSCUSR, sync output (mode 2026)

All supported if you're driving a TUI; programs negotiate these themselves, nothing to do by hand.
Mouse 1003 reports as 1002. Details: `docs/Terminal_Kitty_Protocols.md`.

## What's not here

Kitty file transfer (OSC 5113), shared-memory image transfer, `kitten @` remote control,
multiple top-level Android windows.
