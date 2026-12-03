# 03 Idle (empty chat)

Replaces wave-1 sheet 01.1. A new chat, nothing typed, keyboard down. From the canvas "Idle" frame
(390 x 844, px taken as dp). Where the canvas disagrees with wave-1 (README, Decided 12-03), the
decisions there apply: one glass pane (ADR 0022, not pills), the canvas's type scale, title,
chip and recent rows.

## Layout, top to bottom

1. Header (see `07`): Chats button 44, title, model chip, New chat 44. No mini face here: the hero
   is the face.
2. Hero face, centred, `READY`: 109 x 83 dp (17 dots of 5 dp with 1.5 dp gaps; 13 rows). Section
   padding 22 above and 14 below.
3. Heading "What can I help with?" 10 below the face (6 extra margin), centred. Canvas 26/600,
   tracking -0.01em; the canvas's type scale applies (heading 26 sp/600).
4. Subline "Runs on this phone. Nothing leaves it." 14 sp, onSurfaceVariant. Shown only while the chosen model runs on the phone.
5. Recent chats, 13/600, tracking 0.04em, onSurfaceVariant, margin 0 4: vertical rows (three,
   newest first), each 56 high, corner 20, padding 0 14, a 1 px hairline, the title 15/500 single
   line ellipsized over the date 12 sp, a chevron 18 at the end. Replaces wave-1's card rail. Hidden with its label
   when there are no chats.
6. (Deferred: the 2x2 quick-action tile grid sits between 4 and 5 in the canvas. Not built.)
7. Composer pinned at the bottom (`04`, as the canvas draws it).

The empty block is the existing `empty` LinearLayout in `AssistantChatView` (heading, recent-chats label,
rows; wave-1's rail is removed); the face is added as its first child. The block scrolls with the thread when it does not fit
(large font scale, a short screen); the face keeps its size.

## States

| State | Face | Notes |
|---|---|---|
| Model ready | `READY`; blink and glance when active | The resting look. |
| No model, or not loaded | `ASLEEP`, still frame | Canvas: "Asleep: No model loaded". Wave-1 04's inline notice stays below. `doze` entering, `wake` when a model becomes ready. |
| Model loading | `READY` | The chip already says Loading. |
| Keyboard up | hero hidden, see `04` | |
| Glass off (Solid) | unchanged | Off dots are onSurface at 8%, so they still read. |
| Light, dark, black, Material You, scheme chrome | colours from `AssistantUi.Palette` only | |

Accent is the palette's `primary` (the canvas offers four accents; the app has one). The face is not
a button.

## Code

- `AssistantChatView`: hero in `empty`; `showEmpty(boolean)` also calls the director's `setActive`;
  recent rows replace the rail.
- `AssistantPageController`: owns the `FaceDirector`; maps `AssistantModelStatus` to `READY` or
  `ASLEEP`.

## Tests

`AssistantChatViewTest` additions: the empty state contains the hero; it is hidden once a message
exists; recent rows hidden with no chats; `ASLEEP` for a no-model status. Pure `FaceStateMapperTest`:
model status to face state.
