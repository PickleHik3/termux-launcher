---
status: accepted
date: 2026-11-09
---

# Both terminal engines serve rows through one interface

There are two engines: Termux's own, in Java, which is the default, and libghostty, which reads heavy output about 20 times faster. Copying the
library's history into Java after each piece of output had cost most of that gain.

## Decision

1. **One way to read**, `TerminalContent`, a row at a time, with `TerminalRow` as what it hands out. `TerminalBuffer` is it for the Java engine,
   `GhosttyContent` for the other. The cursor and the modes stay on `TerminalEmulator`.
2. **libghostty keeps its history.** Only changed rows of the screen are copied, once for each turn of output. History is read when somebody asks, into a few reused rows,
   also after the shell has ended, until the app lets the session go.
3. **One owner for each number.** Cursor, size, history and scrolled rows come from the same state as the rows. `TerminalView.mTopRow` is the only viewport.
4. **The library stores and decodes kitty pictures**, and the app holds only the bitmaps being drawn. Sixel goes through one Java reader for both engines.
5. **Parsing stays on the main thread.** With the history copy gone there is little left to win, and a lock to pay for it.
6. **A pane whose engine fails goes on in Java**, from the screen and recent history written out as text. A native crash turns the library off for new panes
   (`GhosttyCrashGuard`).

The engine is a setting, Terminal core, for terminals opened after the change.

## What it cost and gave

On a Nothing Phone 2 libghostty reads 300 to 340 MB/s against 14 to 18, and the main thread's frame delay in a flood is 1.6 ms against 8.4 (90 of 100 frames).
A full redraw takes the same on both, because drawing is the limit.
