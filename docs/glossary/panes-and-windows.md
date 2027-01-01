# Glossary: Panes and windows

Terms are alphabetical. `_Avoid_` lines list the words not to use for a term.

**Pane card** (#496):
A pane's raised physical card (a tap on the **pane pill** opened it until 2026-12-02): the pane's
name, Rename and a round Close; four state tiles, Tiled, Maximised, Floating and Full screen, the
pane's own lit with the accent; Split beside, Split below, Minimise and Pin to all; and Send to, a
chip per **Workspace** (the pane's own dimmed), Home, and New. Close asks first when the pane's shell
is running a program. Sizes (a third, a half, two thirds) are the gaps' handles and the width keys;
tabbing and stacking are the pill's drag. Code: `PaneMenu`, `PaneMenuView`, `PaneCardLayout`.
_Avoid_: window card (a window's card is Rename and Close only), window menu, chevron menu, context menu

**Pane pill** (decided 2026-11-30; moved into the **titlebar** 2026-12-02):
The short capsule at the right end of a **pane**'s **titlebar**, in the focus colour on the
focused pane; a Home **Float**'s wears its **pane colour** instead. Dragging it picks the pane up at once (a **tab group** whole); a tap grows it into
four floating glass buttons: minimise, maximise, float and close (`PaneButtons`), led by a swipe
button while the pane's program reads the mouse (who gets its sideways swipes). It no longer opens
the **pane card**. Spec: `project-docs/active/terl-title-bar-2026-12-02.md`.
_Avoid_: header, tab strip, grip, pill (alone), window pill

**Pane colour** (decided 2026-12-12):
A **pane**'s own colour within its place, one of the terminal scheme's six ANSI hues, kept for the
pane's life: a Home **Float**'s **pane pill** wears it, and so does its **minimised pill**. Code: `PaneHues`.

**Minimised pill** (decided 2026-12-12):
A minimised **Float** of the Home page shown, waiting above the **Dock** as its **pane pill**, in its
**pane colour**, centred in a row of them; a tap, or a pull up, brings it back. Home only: a
Workspace's room is its panes', and the Dock's windows reach them. Code: `MinimisedPills`,
`MinimisedPillsView`.
_Avoid_: chip, taskbar, float chips row (v1's, retired in #91)

**Pane state mark** (#488):
What a **pane** whose program signalled a state wears wherever it is shown: a badge at its frame's
top right, after its name on a **folded tab**, and on its window's **window pip** (the most urgent of
its panes'). Needs attention is a bell on amber (a solid amber dot on the pip); finished is a tick on
green (a green ring on the pip). Needs attention is any cause the pane's rim glows for (the bell and
the messages that ring it, a blocked agent, a progress error, a Linux app's urgency, a command
stopped on a question); finished is a program reporting done or a command going quiet after a
stretch of work while unseen. Focusing the pane clears both. Code: `WindowStateMark`, `PaneAttention`
(`com.termux.app.terminal`), `PaneMarkLook`,
`PaneMarkPainter` (`com.termux.app.tiling`).
_Avoid_: badge (alone), dot, notification, status, window state mark

**Separate terminal** (2026-12-31, ADR 0101):
One shell in an Android activity of its own, with its own card in Recents and its own half of a split
screen: opened from the app icon's menu, the **Open terminals** widget or `pane.separate`. A shell
stands in a **pane** or in one of these, never both. Code: `SeparateTerminalActivity`,
`SeparateTerminals` (`com.termux.app.terminal`).
_Avoid_: pop out (that floats a pane over every Workspace), window, detached session, mini terminal

**Shell reports** (2026-12-31, ADR 0095):
What a shell tells the app for its whole life: output, title, bell, messages, the clipboard, its end.
They go to the service, which passes each on to the activity that shows the shell. Code:
`SessionReports`, `ShellScreen` (`com.termux.app.terminal`).
_Avoid_: session client (the interface it implements), roster

**Shell watch** (2026-12-10):
The one module that reads what every shell on the desktop tells: whether its command works, asks for
the user or finished, which agent runs in it, and what program has the terminal. The desktop hands it
its shells, held on screen or parked, and the one on screen; the terminal hands it each shell's
output, bell, agent report and program report. It sets and clears a shell's **pane state mark**,
runs its own timers, and the shell on screen never takes a mark. Code: `ShellWatch` (`com.termux.app.terminal.shellwatch`), with
the rules it uses beside it.
_Avoid_: shell activity, shell signals (`ShellSignals` is what programs send out: notifications,
progress, the clipboard), status tracker

**Titlebar**:
The 18 dp glass bar flush with every **pane**'s top edge (or bottom, a
choice on edit mode's Workspace card) on terminals, Linux apps, Floats, never
on a terminal widget: the name or a **tab group**'s tabs on the left, the **pane pill** on the
right. Spec: `project-docs/active/terl-title-bar-2026-12-02.md`.
_Avoid_: pill (the retired control; the dictation pill is another thing), header, handle bar

**Window pip** (#486; moved into the **Workspaces capsule** 2026-12-02; one per window 2026-12-12):
A Workspace's mark for one **window** in the Dock: a round pip on the front Workspace's lit plate in
the **Workspaces capsule**, after its number. It draws its window's own split small, the pane in
front filled and the others as faint outlines; a window of one pane wears its app glyph. The pip of
the window holding the focused pane is filled with the accent. Panes get no pip of their own. A tap
goes to the window, focusing the pane focused there last; a hold opens the window's card, Rename
and Close. Code: `WindowPips`, `TileMiniature`, `WindowPipDrawer` in `com.termux.app.controlbar`.
_Avoid_: miniature (the windows drawn in their real shape, which pips replaced), dot, chip, pill (alone)
