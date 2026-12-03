# 04 Composing (typing and dictating)

From the canvas "Composing" frame. Adds the face's reaction to wave-1 sheet 02. Starts after the
bottom-edge branch merges, because it touches the same listener wiring; it does not change composer
geometry. The composer is laid out as the canvas draws it for this screen (decided 12-03).

**Amended 12-03 (the bot, `10`):** the bot **stays, smaller**, in its band, watching the field. No
face in the header: the 26 x 20 header mini is removed.

## What the canvas shows (as amended)

- Keyboard up (292 dp tall in the canvas), the thread area empty (the quick-action chips that fill
  it in the canvas are deferred), the composer above the keyboard.
- Under the header, the bot's band at its keyboard-up size: half the keyboard-down dot pitch, the
  band as tall as the face over 0.94 (`10`, "The band"; 120 dp on the canvas frame).
- Header: the Chats button, then the title "Assistant"; no New chat button in this frame (decided
  12-03), no mini.
- Composer while focused: accent border 1.5 px; field 16 sp at 1.4 line height, two rows showing;
  Dictate 44 touch; Send 48 round in the accent with an up-arrow glyph.

The same holds when typing a follow-up in a conversation: the band takes its small size whenever
the keyboard is up.

## Bot rules

| Moment | Bot |
|---|---|
| Field focused, keyboard up | small size; gaze (0, +1.6), at the field |
| Typing | no reaction per keystroke (a reaction per key would be a continuous animation) |
| Dictating (wave-1 02.6) | gaze at the field, still. Level bars in the composer stay; the bot has no meter |
| Done or Cancel | unchanged |
| Keyboard down | the keyboard-down size; gaze (0, +1) |
| Send | one blink, the Send impulse, then waiting glances (`05`, `10`) |

The size change is `BotBand`'s answer applied in the layout the keyboard ride already makes at its
start, compared before set (no layout inside layout, none per frame). With the system IME the same
rule holds: the bot reads `AssistantComposer.Listener.onFieldFocused` and the page's keyboard
state; every path showing the system IME already calls `TermuxActivity.onSystemImeRequested()`,
and the bot adds none.

## Code

- `AssistantComposer`: no change (listener already has `onFieldFocused`, `onMic`, `onDoneDictation`,
  `onCancelDictation`).
- `AssistantPageController`: turns those callbacks into `BotDirector.setGaze`; no longer calls
  `showHeaderMark`.
- `AssistantChatView` / `AssistantPageView`: apply `BotBand`; `showHeaderMark` and the header mini
  are removed.

## Tests

Pure `ComposingBotTest` on the controller's mapping: focus gives gaze (0, +1.6); keyboard down
gives (0, +1); send gives one blink and the Send impulse. `AssistantChatViewTest`: keyboard up
gives the band `BotBand`'s up size and no header mini; down reverses it; a second identical
answer sets nothing.
