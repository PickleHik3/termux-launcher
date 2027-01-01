# Glossary: Widgets

Terms are alphabetical. `_Avoid_` lines list the words not to use for a term.

The launcher's own Home widgets after the redesign (ADR 0010, research
`project-docs/active/widget-redesign-research.md`).

**Bare**:
A widget drawn without its card: its ink sits straight on the wallpaper and nothing is drawn behind
it (decided 2026-10-27; it used to lay a soft dim where the ink would not read). Only the ink adapts:
its tone moves, or it flips to the other side, and on a wallpaper where neither reads the text may
fall short. It is an opt-in per widget, offered by every widget with a Glass row; a Bare Terminal keeps a hairline at its edge so an idle prompt does not lose the widget on the wallpaper, unless its **Outline** switch is off; with a CRT that hairline is a case (ADR 0074). **Glance** is always Bare. The **Look**'s
Clear stop does not turn it on.
_Avoid_: Clear (that is a Look stop), transparent, no card

**Calendar design**:
What the Calendar draws at a size. The 2×2 and the 4×2 are each set to one of several (Events, Month,
Dots, Date; Five weeks, Almanac, Day) and keep their choice when the widget is resized; the other
sizes have one each. Where a design's numbers would be too small to read, a simpler one takes over.
_Avoid_: calendar view, mode, Agenda and Calendar month (the two widgets the Calendar replaces)

**Clock face**:
One of the designs a clock is drawn in: Analog, Bauhaus, Numerals, Slab, Flip, LCD, LED matrix, Tape
and Minimal on the Clock widget; the Dock's Clock item offers those that read at its sizes, without
Bauhaus, Numerals and Tape. A new Clock widget starts on the Dock's current face, and from then on
each is chosen on its own.
_Avoid_: clock style (the setting's old name), skin, Analog clock and Digital clock (the two widgets
the Clock replaces)

**Device**:
The widget for the phone's own state: battery first, then storage, memory and temperature as it
grows, and the processor only where the launcher has privileged access.
_Avoid_: Battery widget, System widget (the two it replaces), stats

**Glance**:
The one-row widget for the first look of the day: the date, the next event, the weather, the next
alarm and, when low and not charging, the battery. It draws **Bare**. It never shows the time, which is the Clock's.
_Avoid_: At a Glance (Pixel's), summary, today

**Notes**:
The widget that shows a markdown file from the home folder, opening it in the editor on a tap.
_Avoid_: Scratchpad (as the widget's name; the scratchpad is the toggled floating terminal), memo

**Open terminals** (2026-12-31, ADR 0101):
The app's one Android widget, so that any launcher can show it: a list of the terminals that are open,
each opening as a **separate terminal**, and a button for a new one. Code: `OpenTerminalsWidget`.
_Avoid_: Terminal (the launcher's own widget, a live shell on Home), sessions widget

**Widgets on glass**:
The **Look**'s one switch for whether the launcher's widgets wear its glass, following **Global**. A
widget's own Glass switch can still set it apart.
_Avoid_: widget glass (for the per-widget switch alone), glass mode
