# 03 Idle (empty chat)

Replaces wave-1 sheet 01.1. A new chat, nothing typed, keyboard down. Canvas unread; numbers marked
*proposed* need a check against it (README, "Could not be read").

## Layout (keyboard down, 412 x 915 dp, pane as wave-1 01.0)

Top to bottom inside the pane, below the top bar (56):
1. Hero face, centred horizontally, state `READY`, top margin 24 (*proposed*), size per `02`.
2. Heading "What can I help with?" 24 below the face, margins 0 20, heading type 28/34 (unchanged).
3. Recent chats rail as today (open question 1; kept by default), label and rail hidden when there are
   no chats. The rail's 152 x 72 cards and 16 start inset are unchanged.
4. Composer pinned at the bottom (unchanged).

The empty block is the existing `empty` LinearLayout in `AssistantChatView` (heading, rail label,
rail). The face is added as its first child. Vertical centring: the block is centred in the thread
area when it fits, else it scrolls with the thread's scroll view; the face never shrinks.

## States

| State | Face | Notes |
|---|---|---|
| Model ready | `READY`, idle blink and glance when active | The resting look. |
| No model, or model not loaded | `ASLEEP`, still frame | Wave-1 04 stays: the inline notice below the heading. `doze` on entering, `wake` when the model becomes ready (open question 5). |
| Model loading | `READY` | The chip already says Loading. |
| Font scale large | face keeps its size; heading wraps to two lines; the block scrolls | Density and font scale rule. |
| Keyboard up | see `04` | |
| Glass off (Solid pane) | unchanged; off-dot colour is onSurface at 8% so it still reads | |
| Light, dark, black, Material You, scheme chrome | colours come from `AssistantUi.Palette` only, never system resources directly | `LauncherSchemeTheme.isSchemeChromeActive()` already reaches the palette through `AssistantInk`. |

Tap on the face: nothing in this spec (no easter egg). The face is not a button.

## Code

- `AssistantChatView`: add `FaceView hero` to `empty`; `showEmpty(boolean)` also tells the director
  `setActive`. `setRecent` unchanged.
- `AssistantPageController`: owns the `FaceDirector`, passes the model status in (`AssistantModelStatus`
  already says ready, loading, absent) and maps it to `READY` or `ASLEEP`.

## Tests

`AssistantChatViewTest` additions: empty state contains the hero; hero is hidden when a message
exists; the rail is still hidden with no chats; the hero holds `ASLEEP` for a no-model status. Pure
mapping test `FaceStateMapperTest`: model status to face state (no Android).
