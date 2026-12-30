# Programs and agents inside the terminal
<!-- asked: how do I install packages in this terminal | this terminal is not like regular Termux | terminal packages -->

You are running inside **Trmx Launcher**, a fork of Termux that is also the Android home screen.
Everything you know about Termux holds: same `$PREFIX`, same `pkg`, same package `com.termux`
(`io.trmx.tl` on the Trmx edition, `com.termux.launcher.nix` on the Nix edition, `io.vaj.tl` on the VAJ edition).
On the Nix edition packages come from `nix`, not `pkg`. This page is
the difference: what this terminal can do that stock Termux cannot, and the two things that bite.

## Know where you are
<!-- asked: how do I tell which terminal app I am in | my terminal says the wrong program name | terminal name -->

Every shell gets these on top of the stock Termux environment:

| Variable | Value | Use it for |
| --- | --- | --- |
| `TERM_PROGRAM` | `termux-launcher` | Branch on the launcher instead of sniffing `TERM` |
| `TERM_PROGRAM_VERSION` | installed version | Feature-gate on a release |
| `TERMUX_LAUNCHER_PANE` | id of the pane you run in | `launcherctl` opens panes beside it and reports for it |
| `COLORTERM` | `truecolor` | 24-bit colour is real |

`TERM` stays `xterm-256color`; the `terminal-term` property can switch it to `xterm-kitty` (see
[Graphics, protocols and compatibility](Terminal_Kitty_Protocols.md#terminal-identity-and-detection)).
XTVERSION answers `termux-launcher(<version>)`. A tool that only trusts `TERM_PROGRAM=kitty` for
pictures needs that value for its own process; the recipes are in
[Telling a TUI it is in kitty](Terminal_Kitty_Protocols.md#telling-a-tui-it-is-in-kitty).

## Two things that bite
<!-- asked: how do I switch to another pane | I opened the app twice and it broke | switch pane -->

- **Never relaunch the app with `am start -n com.termux/.app.TermuxActivity`.** The launcher is the
  home task; a plain `am start` creates a second instance and the two tear each other down. To bring
  a pane forward use `launcherctl pane focus <id>`; to open something use `launcherctl launch`.
- **Panes are the unit, not sessions.** A Workspace is a row of windows, a window is one screenful of
  panes, and a pane is one terminal or Linux app. `launcherctl pane list` shows them all. Panes you open through `launcherctl` are yours to
  write, read and close; everyone else's you can only list and focus.

## What the terminal understands beyond stock Termux
<!-- asked: how do I view pictures in the terminal | my images are not showing in the terminal | show images -->

Send these and they work. Details and limits are in
[Graphics, protocols and compatibility](Terminal_Kitty_Protocols.md).

| Sequence | What happens |
| --- | --- |
| Kitty graphics (`ESC _ G`), direct, file (`t=f`) and temp-file (`t=t`) media, animation, Unicode placeholders | Pictures in the pane; `timg -pk`, `kitten icat`, image.nvim, md-render.nvim |
| Sixel, iTerm inline images (OSC 1337) | Same, older protocols |
| Kitty keyboard protocol (`CSI > flags u`) | Exact modifiers, key release, disambiguated Esc |
| Mouse reporting | A click carries Ctrl, Alt and Shift from Dock buttons or a hardware keyboard, xterm style |
| OSC 8 | Clickable links, opened through a Copy / Open strip |
| OSC 52 | Write, or with `?` read, the Android clipboard. A write needs the launcher on screen; a read also needs *Let programs read the clipboard* on |
| OSC 5522 | kitty's clipboard protocol: text and pictures, same rules as OSC 52, and paste events (`CSI ? 5522 h`), where a paste reaches the program as an offer it reads; `kitten clipboard` uses it |
| OSC 133 A/C/D | Prompt marks; the window title shows whether the foreground is a command or an idle prompt |
| OSC 7 `file:///path` | New panes opened from this one start in that folder |
| OSC 9;4;state;pct | Progress (ConEmu style): an error marks the pane as needing you. 2.0 draws no ring for the percentage |
| OSC 9;9;path | The working directory, as OSC 7 reports it (ConEmu style). The other numbered ConEmu reports, 9;1 to 9;12, are ignored |
| OSC 9 / OSC 777 / OSC 99 | Notifications. 9 and 777 are one-line in-app notices; 99 is kitty's, in the phone's shade: title, body, urgency, chunked, buttons that report back by number, tap returns to the pane |
| OSC 22 | Pointer shape for a hardware mouse |
| Private mode 2026 | Synchronized output: hold redraws, paint once |
| Private mode 2048 | In-band resize reports with cell and pixel sizes |
| Private mode 2031 | Dark/light theme change notifications |
| Mode 2033 | Visibility reports: the program hears when its pane can or cannot be seen (the convention Ghostty, kitty and foot share) |
| Private mode 5523 | Touch reports: every finger goes to the program as raw down, move, up and cancel events with pixel positions, and the terminal does nothing else with it |
| `CSI # P` / `# Q` / `# R` | Push, pop, report the colour palette |
| OSC 66 | Kitty text sizing: text drawn 2 to 7 times larger across as many rows, a forced cell width, and fractions for sub- and superscripts |
| DECSCUSR, SGR 4:3 curly and coloured underlines, focus events, bracketed paste, XTWINOPS 14/16 | As in kitty |

Not there: kitty file transfer (OSC 5113), shared-memory image transfer (Android has no
`shm_open`; fall back to `t=f`), kitty remote control (`kitten @`).

The shell integration that emits the OSC 133 and OSC 7 marks is written to
`~/.termux/shell-integration/termux-launcher.{bash,zsh}` on startup; source the one for your shell if
the prompt marks are missing.

A notification from a script, kitty style:

```sh
printf '\033]99;i=1:d=0:p=title;Build finished\033\\'
printf '\033]99;i=1:d=1:p=body;42 tests passed\033\\'
```

## launcherctl
<!-- asked: how do I check my AI agent status | my notifications are not appearing | agent status -->

`launcherctl` drives the launcher from the shell: open apps and panes, report agent status, post
notifications, use the clipboard, and more. It shares one implementation with
the escapes above, so a notification posted either way is the same notification, and
`launcherctl clipboard copy` also works while the launcher is off screen. The full command list is
in [LauncherCtl](LauncherCtl.md); the HTTP routes are in [LauncherCtl API](LauncherCtl_API.md).

AI coding agents report **Working**, **Needs you** or **Idle** with `launcherctl agent`; see
[Agent status](Agent_Status.md).

## Graphics, tools, models
<!-- asked: how do I run Linux desktop apps | my display is not starting | Linux display -->

- **Linux display.** `termux-x11 :0 &` then `export DISPLAY=:0`; the Display place shows it.
  [The Linux display](X11_Display.md).
- **tlstore** is the launcher's own tool store: `tlstore list`, `tlstore install <name>`,
  `tlstore doctor`. It never replaces a config file silently. [Tlstore](Tlstore.md).
- **Local models.** `tai` and an OpenAI/Ollama compatible endpoint at the same base URL as
  launcherctl. [On-device AI](On_Device_AI.md).
