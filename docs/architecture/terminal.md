# The terminal

How a shell's output gets on the screen now, for someone changing that code. What the user sees is in the guide's Terminal pages
([links, touch and the clipboard](../en/Touch_Links_And_Clipboard.md), [fonts](../en/Terminal_Fonts.md),
[graphics and protocols](../en/Terminal_Kitty_Protocols.md)), why it is so in [the decisions](#decisions). Where panes stand is in
[the Workspaces' page](wall-and-workspaces.md). Change this page in the commit that changes what it says.

## Before you change it

- **There are two engines, and both must answer.** The Java one is Termux's, and libghostty is the faster one. Read the screen and its history through
  `TerminalContent`, never from `TerminalBuffer`: with libghostty the history stays in the library and is read a row at a time.
- **A read of the history is a cost on the main thread.** People set 50,000 lines. Read the screen in view, or stop when you have enough.
- **A crash in libghostty is a crash of the home screen.** `GhosttyCrashGuard` turns the engine off for new panes after one. Keep its marker round every new way in.
- **A shell outlives the activity.** It belongs to `TermuxService`, and reports to `SessionReports` for its whole life. What needs a screen goes on to the
  `ShellScreen` that shows it. Don't keep an activity in anything a shell holds.
- **A shell stands in one place**: a pane, a widget or a separate terminal, never two. It has one `TerminalView`.
- **After its first size, a new one reaches the program only through `TerminalView.updateSize`.** (A shell that starts out of sight gets its first from `TilingDesktop`.) Anything that moves a pane must leave it alone until the pane stands.
- **Never distort a character.** `GlyphFit` scales both ways at once or not at all.
- **Text a program sends is not to be trusted.** A file it names, a picture's size, a link and the clipboard each have a limit. Keep one on anything new.

## Parts

| Part | Owns |
|---|---|
| `terminal-emulator`: `TerminalSession` | One shell: its process, its pty and its engine |
| `TerminalEmulator`, `TerminalBuffer` | The Java engine, and the modes and cursor of both |
| `GhosttyCore`, `GhosttyContent` | The other engine. It copies only changed screen rows to Java |
| `Kitty…`, `SixelReader`, `ITermImage` | Pictures. Both engines read sixel with the same class |
| `terminal-view`: `TerminalView` | The view: touch, selection, scrolling, the size |
| `TerminalRenderer`, `RowRenderCache` | Drawing, and which rows need it again |
| `app/terminal/TerminalPaneController` | The views of the shells that panes and widgets show |
| `app/terminal/shellwatch/ShellWatch` | Whether a shell works, asks or has finished, and which agent runs in it |
| `app/terminal/TerminalPalette` | One set of colours for every shell |
| `app/terminal/inappkeyboard/` | The built-in keyboard, round the core in `inapp-keyboard/` |

## What must stay fast

- **A row that did not change is replayed, not shaped again** (`RowRenderCache`). Clear the cache only for what rows are drawn from, and at the frame: handing a
  contrast away and back once redrew every row (`510c72156e`).
- **A hidden terminal costs no frame, and keeps its rows.** Losing them cost 24 to 42 ms in the slide that brought it back (`45ec30f2d2`).
- **A slide redraws a terminal only when it missed output** (`4dee36b592`).
- **Search and Quick select read from the newest row up, and no further than they need** (`27352520c6`: 10.7 s before, `4633a4108e`, `edd56b8197`).
- **A change of width makes no rows for history that is not there** (`650ffe5506`).
- **No file work on the main thread.** Deleting one picture's file waited 0.7 s on busy storage (`c58d1de5a3`).
- **Draw a picture into an array, and make a bitmap once** (`4c2bb92878`).

## Tests and tools

`terminal-emulator/src/test` and `terminal-view/src/test` need no Android device. `project-docs/verification/test-terminal-protocols.sh` shows the protocols in a pane,
`fuzz-terminal-escape-parser.sh` beside it attacks the parser, and `ghostty-core-bench.sh` times the engines. What is known to be missing is in
`project-docs/backlog.md`.

## Decisions

| For | Read |
|---|---|
| Two engines behind one interface | [0026](../adr/0026-both-terminal-cores-serve-rows-through-one-interface.md) |
| When a pane resizes | [0019](../adr/0019-a-pane-resizes-on-pause-not-live.md) |
| Characters that fit their cells | [0068](../adr/0068-a-character-is-fitted-to-its-cells-never-stretched.md) |
| A shell reports to the service | [0095](../adr/0095-a-shell-reports-to-the-service.md) |
| A terminal in a window of its own | [0101](../adr/0101-a-separate-terminal-is-an-activity-of-its-own.md) |
| One folder for what shells share while they run | [0036](../adr/0036-every-shell-shares-one-runtime-folder.md) |
