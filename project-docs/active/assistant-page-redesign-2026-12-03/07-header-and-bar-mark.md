# 07 Header and bar mini-mark

## Page header (canvas: 56 dp high)

A 56 dp row, corner 28, padding 0 6, gap 8 (README question 1 for the pane). Left to right: Chats
button 44 touch (history glyph 22); title 17 sp 600 (wave-1: 18/24 Medium, question 3); the model
chip 36 high, corner 18, padding 0 12, gap 8, on a darker fill: status dot 8 (green when ready), the
model name 14 sp 500, in Idle "· on phone" 14 sp 400, a chevron 14 (question 5); New chat button 44
touch.

The 9x7 mini, 26 x 20 dp (dot 2, gap 1), sits **between the Chats button and the title in Composing
only**. It is absent in Idle (the hero is the face) and in a conversation (the face is beside the
status text, `05`). It is an image with a spoken label (`08`).

Header title and New chat variants per state are question 4. The Chats header overlap is the other
branch's fix; do not touch it. The title keeps one line and ellipsizes; at large font scale the title
gives way first.

Code: `AssistantChatView` (top bar); `showHeaderMark(boolean)`.

## Control bar mark

Today `MarkDrawer` / `PagePill` draw the Assistant's sparkle (`WindowKind.ASSISTANT` icon) for the AI
page's pip. The canvas: "A nine-by-seven face stands in for it in the header and the dock." Replace
the sparkle with the mini `READY` frame, drawn once, **static** (question 11). No timer, blink or
redraw loop in the bar: global chrome that is always on screen.

- Draw through static `FaceMark.draw(Canvas, rect, color, accentColor)`: the parked `READY` frame of
  the mini rendered by `FaceRaster` once into a 63-float class constant, painted as circles; no
  `Bitmap`.
- Size: 26 x 20 dp (dot 2, gap 1), the same as the header mini. If the bar's slot is smaller on
  Docked or Floating at some density, the slice measures on pong and reports; a dot below 2 dp stops
  reading, so do not scale below it and do not fall back to a different mark without asking.
- Ink: the pill takes an idle ink and the ink on the accent as the thumb covers it; the mark takes
  those two colours.
- Only the AI page's pip changes; other kinds keep their icons. The Terl-off wall's Assistant page
  uses the same kind icon and gets the same mark.

Code: `controlbar/MarkDrawer.java`, `controlbar/PagePill.java`; new `assistant/face/FaceMark.java`.

## Hit every surface

Docked and Floating bar; keyboard up and down (the bar lifts and mirrors the nav strip); light, dark,
black, Material You and scheme chrome (ink from the pill); density and font scale (the slot does not
scale with font).

## Tests

`FaceMarkTest`: the cached ready frame matches the golden mini `ready`. Existing `MarkDrawer` tests
stay green; add one: the AI page's pip draws the mark and other kinds do not; the mark schedules no
callbacks.
