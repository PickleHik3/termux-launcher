# 03 Idle (empty chat)

Replaces wave-1 sheet 01.1. A new chat, nothing typed, keyboard down. From the canvas "Idle" frame
(390 x 844, px taken as dp). Where the canvas disagrees with wave-1 (README, Decided 12-03), the
decisions there apply: one glass pane (ADR 0022, not pills), the canvas's type scale, title,
chip and recent rows.

**Amended 12-03 (the bot, `10`):** the 17x13 hero is gone. The bot's band sits under the header in
Idle as in every state; the empty block starts under it.

## Layout, top to bottom

1. Header (see `07`): Chats button 44, title, model chip, New chat 44. No face in the header.
2. The bot's band (`10`, "The band"): keyboard down, header plus band is 40% of the chat; the bot
   centred in it, looking down (gaze (0, +1)). Not part of the empty block and does not scroll.
3. Heading "What can I help with?" 14 below the band, centred. Canvas 26/600, tracking -0.01em;
   the canvas's type scale applies (heading 26 sp/600).
4. Subline "Runs on this phone. Nothing leaves it." 14 sp, onSurfaceVariant. Shown only while the chosen model runs on the phone.
5. Recent chats, 13/600, tracking 0.04em, onSurfaceVariant, margin 0 4: vertical rows (three,
   newest first), each 56 high, corner 20, padding 0 14, a 1 px hairline, the title 15/500 single
   line ellipsized over the date 12 sp, a chevron 18 at the end. Replaces wave-1's card rail. Hidden with its label
   when there are no chats.
6. (Deferred: the 2x2 quick-action tile grid sits between 4 and 5 in the canvas. Not built.)
7. Composer pinned at the bottom (`04`, as the canvas draws it).

The empty block is the existing `empty` LinearLayout in `AssistantChatView` (heading, subline,
recent-chats label, rows); the hero `FaceView` that was its first child is removed. The block
scrolls in the room under the band when it does not fit (large font scale, a short screen); the
band keeps its size.

## States

| State | Bot | Notes |
|---|---|---|
| Model ready | the mood's face, gaze down; one blink when the page becomes active | The resting look. |
| No model, or not loaded | eyes closed, gaze down, still | Wave-1 04's inline notice stays below. Opens with one blink when a model becomes ready. |
| Model loading | the mood's face | The chip already says Loading. |
| Remote model set up | the mood's face | No subline (the model does not run on the phone). |
| Keyboard up | the band's small size, see `04` | |
| Glass off (Solid) | unchanged | Off dots are onSurface at 8%, so they still read. |
| Light, dark, black, Material You, scheme chrome | colours from `AssistantUi.Palette` only | |

The bot is not a button.

## Code

- `AssistantChatView`: the band and `BotView` above the thread; the hero removed from `empty`.
- `AssistantPageController`: owns the `BotDirector` and the `MoodEngine`; maps the model status
  to the asleep pose. It still owns the `FaceDirector`, for the bar mark only (`07`).

## Tests

`AssistantChatViewTest`: the band stands above the empty block and the thread; the empty block
holds no face; recent rows hidden with no chats; the asleep pose for a no-model status.
