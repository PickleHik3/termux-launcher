# 07 Header and bar mini-mark

## Page header (wave-1 01.0 items 5 to 8, top bar 56 dp)

Today: Chats button (48), title (flex), model chip, New chat (48). Add the 9x7 mini face as the
first element left of the title: 36 x 28 dp inside a 48 touch area (*proposed*), 4 dp before the
title. The mini is decorative: no tap. Hidden in Idle with the keyboard down (the hero is the face
there, so the two never show together); shown otherwise (see `04`, `05`). The title keeps one line
and ellipsizes; at large font scale the title gives way first, the mini and buttons never overlap
it. Chats header overlap is the other branch's fix (README); do not touch it.

Hero and mini share one `FaceDirector`. The mini gets `BLINK` only (no glance, no double blink).

Code: `AssistantChatView` (the top bar). Decorative, so `importantForAccessibility` is `no` unless
open question 7 says otherwise.

## Control bar mark

Today `MarkDrawer` / `PagePill` draw the Assistant's sparkle (`WindowKind.ASSISTANT` icon) for the AI
page's pip. Replace it with the 9x7 mini `READY` frame, drawn once, **static** (open question 3).
No timer, no blink, no redraw loop in the bar: the bar is global chrome that is always on screen.

- Draw through a static `FaceMark.draw(Canvas, rect, color, accentColor)` in the face package,
  which renders the parked `READY` frame of the mini from `FaceRaster` once into a `float[]` cache
  (63 floats, class constant) and paints circles. No `Bitmap`.
- Ink: the pill already takes an idle ink and the ink on the accent as the thumb covers it; the mark
  uses those two colours with accent equal to the pill's ink, so it reads in both states.
- Size: the sparkle's slot (about 24 dp). A 9x7 grid at 24 dp wide has a pitch of 2.67 dp; if the dots
  fall under 2 dp on Docked or Floating at any density, draw 9 bars of the face's lower half
  instead; the slice decides on pong and records it (Docked and Floating, bar sizes differ).
- Only the AI page's pip changes. Other kinds' icons are untouched; the Terl-off wall's Assistant
  page uses the same kind icon and gets the same mark.

Code: `controlbar/MarkDrawer.java`, `controlbar/PagePill.java`; new `assistant/face/FaceMark.java`.

## Hit every surface

Docked and Floating bar; keyboard up and down (the bar lifts and mirrors the nav strip); light, dark,
black, Material You and scheme chrome (ink comes from the pill, not from system resources);
density and font scale (the slot does not scale with font).

## Tests

`FaceMarkTest` (pure part): the cached ready frame matches the golden mini `ready`.
`MarkDrawer` existing tests stay green; add one: the AI page's pip draws the mark, other kinds do
not. No bar redraw is scheduled by the mark (assert no callbacks).
