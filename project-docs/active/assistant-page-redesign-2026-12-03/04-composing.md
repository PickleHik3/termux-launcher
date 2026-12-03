# 04 Composing (typing and dictating)

From the canvas "Composing" frame. Adds the face's reaction to wave-1 sheet 02. Starts after the
bottom-edge branch merges, because it touches the same listener wiring; it does not change composer
geometry. The composer is laid out as the canvas draws it for this screen (decided 12-03).

## What the canvas shows

- Keyboard up (292 dp tall in the canvas), the thread area empty (the quick-action chips that fill
  it in the canvas are deferred), the composer above the keyboard.
- No hero. The header carries a 26 x 20 mini (`READY`, dot 2, gap 1) between the Chats button and the
  title "Assistant". The header has no New chat button in this frame; the title is "Assistant" (decided 12-03).
- Composer while focused: accent border 1.5 px; field 16 sp at 1.4 line height, two rows showing;
  Dictate 44 touch; Send 48 round in the accent with an up-arrow glyph.

## Face rules

| Moment | Face |
|---|---|
| Field focused, keyboard up | Mini `READY`, attention (0, +1) toward the field (*proposed*, not drawn in the canvas) |
| Typing | no reaction per keystroke (a reaction per key would be a continuous animation) |
| Dictating (wave-1 02.6) | Mini `LISTENING`: the mouth is a meter. Level bars in the composer stay; the face's meter is its own procedural loop, not fed by the mic level |
| Done or Cancel | back to `READY` by a morph (0.72 s) |
| Send | `THINKING` at once (`05`) |

One `FaceDirector` serves the hero and the header mini. Which is visible is a visibility change on
keyboard up and down, compared before set (no layout inside layout). With the system IME the same
rule holds: the face reads `AssistantComposer.Listener.onFieldFocused`; every path showing the
system IME already calls `TermuxActivity.onSystemImeRequested()`, and the face adds none.

## Code

- `AssistantComposer`: no change (listener already has `onFieldFocused`, `onMic`, `onDoneDictation`,
  `onCancelDictation`).
- `AssistantPageController`: turns those callbacks into `FaceDirector.setState` and `setAttention`.
- `AssistantChatView`: `showHeaderMark(boolean)` toggles hero and mini.

## Tests

Pure `ComposingFaceTest` on the controller's mapping: focus gives READY with attention (0, +1); mic
gives LISTENING; done and cancel give READY; send gives THINKING. `AssistantChatViewTest`: keyboard up
hides the hero and shows the mini, down reverses it.
