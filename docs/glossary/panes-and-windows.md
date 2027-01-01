# Glossary: Panes and windows

What the words mean. How panes work is in [their architecture page](../architecture/wall-and-workspaces.md), how a shell's output gets on the
screen in [the terminal's](../architecture/terminal.md). Terms are alphabetical. `_Avoid_` lines list the words not to use for a term.

**Minimised pill**:
A minimised **Float** of a Home page, waiting above the Dock. A tap brings it back. Code: `MinimisedPills`.
_Avoid_: chip, taskbar, float chips row (v1's, retired in #91)

**Pane card** (#496):
The card with everything a **pane** can do: its name, its state, split, minimise, send to a Workspace, close. Code: `PaneMenu`, `PaneCardLayout`.
_Avoid_: window card (a window's card is Rename and Close only), window menu, chevron menu, context menu

**Pane colour**:
A **pane**'s own colour, one of six from the terminal's scheme, which a Home Float's pill wears. Code: `PaneHues`.

**Pane pill**:
The short capsule at the right end of a **titlebar**. Dragging it picks the pane up; a tap shows minimise, maximise, float and close. Code:
`PanePill`, `PaneButtons`.
_Avoid_: header, tab strip, grip, pill (alone), window pill

**Pane state mark** (#488):
The sign on a **pane** that its program needs the user (a bell, amber) or has finished (a tick, green), wherever that pane is shown. Focusing it
clears the mark. Code: `WindowStateMark`, `PaneAttention`.
_Avoid_: badge (alone), dot, notification, status, window state mark

**Separate terminal** (ADR 0101):
One shell in an Android activity of its own, with its own card in Recents. A shell stands in a **pane** or in one of these, never both. Code:
`SeparateTerminalActivity`.
_Avoid_: pop out (that floats a pane over every Workspace), window, detached session, mini terminal

**Shell reports** (ADR 0095):
What a shell tells the app for its whole life: output, title, bell, messages, the clipboard, its end. Code: `SessionReports`, `ShellScreen`.
_Avoid_: session client (the interface it implements), roster

**Shell watch**:
The module that reads from every shell whether its command works, asks or has finished, and which agent runs in it. Code: `ShellWatch`.
_Avoid_: shell activity, shell signals (`ShellSignals` is what programs send out: notifications, progress, the clipboard), status tracker

**Titlebar**:
The thin glass bar on every framed **pane**: its name or its tabs, and the **pane pill**. Code: `TitleBar`, `TilingTabStrip`.
_Avoid_: pill (the retired control; the dictation pill is another thing), header, handle bar

**Window pip** (#486):
The Dock's mark for one **window**: a small picture of its split, with the pane in front filled. Code: `WindowPips`.
_Avoid_: miniature (the windows drawn in their real shape, which pips replaced), dot, chip, pill (alone)
