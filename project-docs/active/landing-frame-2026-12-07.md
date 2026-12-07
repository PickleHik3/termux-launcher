# The landing frame: a carried window shows where it will land (2026-12-07)

Decided by the developer on 2026-12-07 in a grilling session. The reason, in their words: "when
picking up windows and dropping them into place, I would like to show where they will land, since
this is a new way of interacting on Android I don't think we can expect people to understand it
like someone would understand Hyprland."

Scope: the Terl tiling desktop's carry of a **window** (`tiling/`, `tiling/desktop/`), by finger
and by trackpad alike. Overview cards and the carry of Linux windows are unchanged.

Three previews were weighed: resizing the real windows while carrying, an overlay, and glyphs of
the arrangement. The overlay was chosen: it costs one layout calculation per change of landing
place and touches no terminal. Live resize would reflow every shell on each crossing and goes
against [ADR 0019](../../docs/adr/0019-a-pane-resizes-on-pause-not-live.md); glyphs ask the user
to map a small diagram onto the screen.

Words are the glossary's (**window**, **bay**, **window pill**, **tab group**, **titlebar**,
**landing frame**).

## The rule

While a window is carried there is exactly one **landing frame**, and it always answers "where does
this window go if I let go now". It is the result, never a zone.

## Pick-up

- The landing frame appears on the window's own slot.
- The window's pill rides the finger. The scaled outline that followed the finger is gone.
- The source window fades as it does today.

## Carry: what the frame shows per landing place

| Finger on | The frame is | Also drawn |
|---|---|---|
| A window's side, top or bottom | the frame the carried window will have there | the new edge of every window that shrinks or moves for it |
| A gap, or past the row's end (a new bay) | the new bay's frame | the new edges of the bays pushed aside |
| A window's centre (joins as a tab) | a tab shape in the target's tab row, where the tab will sit | a thin outline round the target, which keeps its size |
| A tab row (reorder, or join at a position) | the same tab shape at its position; the other tabs part for it | (the insertion line is gone) |
| Nowhere it can land (its own slot, outside every page) | back on the window's own slot | nothing |

The frames come from the same layout code a real drop uses, run on a copy, so the frame and the
drop cannot disagree (one owner for a number one phase predicts and a later phase settles).

## Carry: changing landing place

- The frame glides: one frame travels and reshapes from the old place to the new, once per
  crossing. The edges of the windows that give way glide with it.
- A change of axis (a side place to a top or bottom place of the same window) is the same straight
  morph of the frame's four edges; it passes through the shared corner.
- Borders between landing places are sticky: the current place holds until the finger is clearly
  inside the next one, so a resting finger never makes the frame flutter.
- Nothing animates while the finger stays within one landing place.

## Letting go

- On a landing place: the pill opens out from the finger into the landing frame and becomes the
  window; the old slot closes; the other windows slide to their new frames.
- During the slide a window's text keeps its size: the moving edge covers or uncovers content, and
  a window that grows shows its own background in the new area. Nothing is stretched.
- Terminals resize once, when the slide ends.
- Where nothing can land: the pill flies home and the source un-fades.
- A new pick-up while a slide runs ends the slide at once.

## Motion

- Timing and curve are the page move's (`StackMotion.MOVE_MS`, `StackMotion.EASE`); no new
  numbers unless pong shows they are wrong.
- With reduced motion the glides become fades and the drop does not slide.

## Owed

A pong round (`project-docs/device-checks.md`): the frame on each landing place in Docked and
Floating, keyboard up and down, one window and many, light and dark, and the feel of the sticky
borders and the slide.
