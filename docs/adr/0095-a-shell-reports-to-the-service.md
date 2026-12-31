---
status: accepted
date: 2026-12-31
---

# A shell reports to the service, and one activity decides the colours

Glossary: **Shell reports**, **Terminal palette**.

A terminal session has one client, and it was an activity's: the service gave every running shell
another client as activities opened and closed. That held while there was one activity. With two
open (Android starts a second one for a second display, and issue discussion #509 asks for a
terminal beside the launcher) the shells reported to the one opened last, so the other stopped
drawing what its shells wrote. With none open, a client that did nothing took over, and a
notification a program sent was lost.

The colours had the same fault. There is one palette for all shells, and every activity built it
from its own glass.

## Decision

1. Every shell has one client for its whole life, `SessionReports`, which belongs to the service.
   What needs no activity is done there: the shell's pid, its engine, what ends with it, and a
   message or a bell for the phone's notification shade.
2. An activity that shows shells is a `ShellScreen`, attached to the reports while it is open. It
   hears of the shells it shows. What is drawn goes to every one that shows the shell; what is asked
   once (a bell, a message, the clipboard) goes to one, the one in sight. A shell shown nowhere
   belongs to the launcher opened last.
3. There is one palette, `TerminalPalette`, and one activity decides it: the launcher, whose
   glass the text stands on; of two, the one in sight, then the one opened last. While no launcher is
   open the terminal that is decides. The others wear the palette and hold their own text to its contrast when they draw it.
4. The clipboard is still read and written only while an activity is on screen.

## Consequences

- An activity that shows a terminal needs a `ShellScreen` and a `TerminalPalette.Wearer`, and none of
  the launcher's `TerminalHost`.
- Two activities on different backgrounds share one palette: the second may stand on a ground the
  palette was not built for. Its contrast floor keeps the text readable; the hues stay the
  launcher's.
