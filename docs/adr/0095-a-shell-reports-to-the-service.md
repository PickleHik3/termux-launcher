---
status: accepted
date: 2026-12-31
---

# A shell reports to the service, and one activity decides the colours

A terminal session has one client. Several activities can show shells at once (a second display, a separate terminal), or
none. If the client were an activity's, the others would stop drawing what their shells write, and with none open a
notification a program sends would be lost. The colours have the same trouble: there is one palette for all shells.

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
