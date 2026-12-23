# The Dock is a handle: swipes that follow the finger

Decided with the developer on 2026-12-23. It changes the 12-09 rule that a Dock swipe is one flick
and one pane (`workspace-navigation-2026-12-09.md`); the four-arrow button keeps that rule.

## Why

"Swipe on the Dock to move" fired once after 24 dp and spent the rest of the finger: nothing to peek
at, no changing one's mind, and a short swipe that did nothing said nothing. After a step a pill named
the pane wherever the finger happened to be, which read as random.

## A swipe on the Dock

| It starts on | Up or down | Sideways |
|---|---|---|
| An app icon with a notification dot | Up: Quick reply, when that app has something to reply to. Else as the next row. | As the next row. |
| Any other app icon, a gap, the deck's empty room | The place above or below. | The apps' own pages; with one page of apps, as the rest of the Dock. |
| The window marks | The place above or below. | Along the marks, as before: from window to window under the finger. |
| A key with a swipe-up of its own, Search with the A-Z | Up: the key's own. Down: the place above. | As the rest of the Dock. |
| The four-arrow button | Its own flick, pane by pane. | The same. |
| Anywhere else on the Dock (the Workspace numbers too), the top row | The place above or below. | The next window; on Home the next Home page. |

- The screen moves with the finger from the first movement past the touch slop. Letting go lands it, or
  puts it back: a flick decides by its way, a slow lift by its distance. The distance is a share of the
  screen, or half the room the finger has before the screen's edge when that is less, so a pull down from
  the bottom Dock can land too.
- A tick says the point is passed where letting go lands, and again when the finger goes back over it.
- No words. The Dock's marks and the four-arrow glyph go with the finger.
- One drag is one place or one window. Past the last one the screen gives a little and comes back.
- Sideways is a window, never a pane beside the one in front: a tap picks a pane that shows. Folded
  into tabs the other panes do not show, so there it is the next tab.
- With the panes' direction set to Directional the screen would go against the finger, so that
  setting keeps the old step.
- Direction decides between turning the apps' pages and moving; the deck's size, place, gaps and
  number of icons do not.

## The top row and the title bar

Going back up from a Workspace is a pull down, and under the bottom Dock there is no room for one. The
top row takes the same drags as the Dock and has the whole screen under it.

A swipe on a pane's title bar moves the same way. Picking the pane up takes a press first: a finger that
rests `TitleBarIntent.LIFT_MS` before it moves lifts the pane (or slides the tab), one that sets off at
once swipes. Floating panes keep moving at once. With the Dock's swipes off the title bar picks up at once.

## Carrying a pane

A carried pane that reaches a window or a Workspace with nothing in it settles there by itself, full
size, and the rest of the finger is ignored. Bringing it back is a new pick-up.

## Short messages

One spot, at the top under Android's status bar, the same on Home and over a terminal. What a Dock button
switched and the tips go there too. A swipe says nothing there.

## Teaching

After a neighbouring Workspace's number has been tapped a few times by someone who has not swiped, one
message says the swipe does the same. Once.
