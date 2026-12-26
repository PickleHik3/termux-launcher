---
status: accepted
date: 2026-12-25
---

# The Dock is how you move; the edge hold retires

Amends ADR 0038 point 3, ADR 0046 point 3 and ADR 0050 point 5.

Navigation had two answers that worked over any content: the Dock, and a finger held (or swiped inward)
on a pane's edge or on the gap between two panes. The hold came first, from before the Dock could be
swiped. By 2026-12-23 the whole Dock, the top row and the title bar dragged the screen, and the hold
only cost touches: the desktop kept an 8 dp band round every pane for it, and a lone unframed window or
a full screen one, which has no air round it, lost that band from its own content. The top third of
the window's title bar was in it, so the pane pill was hard to press.

The band hid a second fault. The strip that holds a Workspace's windows is laid out in the framed
room, and Android gives a child no touch outside its parent's bounds, so the same top rows, the first
window's left edge and the last one's right edge would have stayed dead without the hold.

## Decision

1. **The Dock is the primary way to move**, on every place and over every kind of content. The top row
   and a pane's title bar take the same swipes.
2. **The edge hold retires**: a finger held on a pane's edge, the air round the panes or the gap between
   two panes does nothing, and one held on the AI page's side border no longer turns the page. A drag
   on a gap still resizes and a double tap on it still puts a pushed pane back.
3. **A pane owns every touch on it**, to the last row and column, terminal and Linux app alike. What
   lands on a bare window outside the strip's bounds is handed to the strip.
4. A sideways swipe on a terminal's text stays, as an extra on top of the Dock.

## Consequences

- With three-button navigation a swipe in from the screen's side used to change windows over a Linux
  app. Now it is the app's. (With gesture navigation Android's back swipe has that strip.)
- A carried pane held at the screen's edge still moves the view on: that is the carry's own dwell
  (`NavigationEdgePan`), not the edge hold.
