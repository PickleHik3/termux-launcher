# 07 Header and bar mini-mark

## Page header (canvas: 56 dp high)

A 56 dp row, corner 28, padding 0 6, gap 8 (inside the page's one glass pane, decided 12-03). Left to right: Chats
button 44 touch (history glyph 22); title 17 sp 600 (the canvas's type scale, decided 12-03); the model
chip 36 high, corner 18, padding 0 12, gap 8, on a darker fill: status dot 8 (green when ready), the
model name 14 sp 500, in Idle "· on phone" 14 sp 400, a chevron 14; New chat button 44
touch.

**Amended 12-03 (the bot, `10`): the header has no face in any state.** The 26 x 20 mini that sat
between the Chats button and the title in Composing is removed, with `showHeaderMark`; the bot in
its band under the header is the page's only face (`03`, `04`, `05`).

Title per state: "Assistant" in Idle and Composing, the chat's title in a conversation; New chat is absent in Composing. The Chats header overlap is the other
branch's fix; do not touch it. The title keeps one line and ellipsizes; at large font scale the title
gives way first.

Code: `AssistantChatView` (top bar); `showHeaderMark(boolean)` is removed.

## Control bar mark

**Unchanged by the 12-03 bot amendment.** The bar keeps the 9x7 mark and the behaviour below. With
no page view left on the `FaceDirector`, the controller never makes it active: it schedules frames
only while a request runs (`02` rule 7, the inactive case), for the bar alone. The 17x13 hero size
stays in the model (`01`) but nothing draws it.

Today `MarkDrawer` / `PagePill` draw the Assistant's sparkle (`WindowKind.ASSISTANT` icon) for the AI
page's pip. The canvas: "A nine-by-seven face stands in for it in the header and the dock." Replace
the sparkle with the mini face. Decided 12-03: the mark **mirrors the face while a request runs**
(thinking, answering, the error look) and parks on the still `READY` frame when none runs, so the
developer can see from any page that an answer is still coming and when it is done.

- It follows the same director the page's face reads (`02`), not a second clock: the bar redraws
  only when the director's frame changes, and only while a request runs. When the request ends, or
  thinking hits its 30 s cap and holds its pose, the bar draws once more and stops. At rest nothing
  in the bar draws (performance rule 1).
- The director keeps ticking for the bar while the AI page is away; with no request running it
  schedules nothing.

- Draw through `FaceMark.draw(Canvas, rect, frame, color, accentColor)`: the mini frame the director
  holds (63 floats, painted as circles; no `Bitmap`); the parked `READY` frame is a class constant.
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
stay green; add one: the AI page's pip draws the mark and other kinds do not; at rest the mark
schedules no callbacks; during a request it redraws only on director frame changes and stops after the
request ends.
