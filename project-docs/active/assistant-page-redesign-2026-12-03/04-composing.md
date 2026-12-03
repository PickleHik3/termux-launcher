# 04 Composing (typing and dictating)

Adds the face's reaction to wave-1 sheet 02 (composer sizes, growth to six lines, dictation are
unchanged). Starts after the bottom-edge branch merges, because it touches the same listener
wiring; it does not change composer geometry.

## What the user sees

| Moment | Face | Where |
|---|---|---|
| Field focused, keyboard up | Hero hides; the header mini shows `READY` with attention (0, +1) (open question 2) | Room: the keyboard leaves about 300 dp, a hero plus heading plus composer does not fit. |
| Typing | Same; no per-keystroke reaction (a reaction on every key would be a continuous animation) | |
| Send enabled | none | |
| Dictating (wave-1 02.6 Listening row) | Mini `LISTENING` (the seven-bar meter), hero too when it is visible | Level bars in the composer stay; the face's meter is its own procedural loop, not fed by the mic level. |
| Dictation Done or Cancel | Mini returns to `READY` by a morph (0.72 s) | |
| Send tapped | `THINKING` begins at once (see `05`) | |

The header mini and the hero share one `FaceDirector`; swapping which view shows is a visibility
change on keyboard up and down, compared before it is set (no layout inside layout).

## Keyboard up and down, system IME

Whichever keyboard is up (in-app or system), the rule is the same: the face reads
`AssistantComposer.Listener.onFieldFocused`. Every path that shows the system IME already calls
`TermuxActivity.onSystemImeRequested()`; the face adds no new IME path.

## Code

- `AssistantComposer`: no change except the listener already exists (`onFieldFocused`,
  `onMic`, `onDoneDictation`, `onCancelDictation`).
- `AssistantPageController`: translates those callbacks into `FaceDirector.setState` and
  `setAttention`.
- `AssistantChatView`: a method `showHeaderMark(boolean)` toggling hero and mini.

## Tests

Pure `ComposingFaceTest` over the controller's mapping function: focus gives attention (0, +1) and
READY; mic gives LISTENING; done and cancel give READY; send gives THINKING. `AssistantChatViewTest`:
keyboard up hides the hero and shows the mini; down reverses it.
