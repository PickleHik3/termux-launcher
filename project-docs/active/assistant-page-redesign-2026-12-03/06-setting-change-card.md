# 06 Setting-change card

Built by `SettingsCard` / `AssistantCards`, drawn through `AssistantThreadAdapter`. Behaviour kept:
the changes offered with one Apply for all, Undo after applying ("Changed since you applied it" when
the setting moved), links into Settings rows for settings the Assistant may not change itself, and
"No matching setting" with Search Settings. Nothing in it is the model's text; the app builds it from
checked values.

## Layout (canvas "Conversation", the changes card)

A card in the thread after the Assistant's sentence, full width of the thread:
- Surface: corner 24, glass-light fill (white at 10% on the canvas; the palette's card surface in
  the app), 1 px hairline, padding 14 / 14 / 12 (top, sides, bottom), 12 between rows.
- Row 1: a settings glyph 20 in the accent (three sliders), 10 gap, the **setting path** "Dock ·
  Icon size" 13 sp in onSurfaceVariant (area, then setting).
- Row 2: the change, 22 sp, 600: old value struck through in onSurfaceVariant at weight 500, an arrow
  glyph 18, the new value in onSurface. Baseline aligned, 10 gap. Example: "56 dp" to "48 dp".
- Row 3: two buttons, 8 gap, each 44 high, corner 22, equal width: **Apply** (accent fill, 15 sp 600,
  on-accent text) and **Not now** (1 px outline, 22% onSurface, 15 sp 500).
- A card with several changes repeats rows 1 and 2 per change (12 between pairs) with one button
  row at the end (one Apply for all, as today).
- After Apply: the buttons are replaced by "Applied" and Undo (existing strings); after Undo,
  "Undone". Same placement and height, so the card does not change size.
- Links card and "No matching setting" card: same surface, padding and corner; the link rows and
  Search Settings button take the Not-now (outline) button style, 44 high.
- Large font scale: path single line ellipsized; values may wrap to two lines; buttons keep 44 high
  and stay side by side until "Not now" would ellipsize, then stack.

## Not now

New to this redesign: it closes the offer without changing anything. Decided 12-03: the card is
resolved and kept in the thread like an Undo; the buttons are replaced by a caption "Not
applied" (onSurfaceVariant, 13 sp). It never writes a setting.

## Face

The canvas ties mood to events: "A setting that applies lifts the mood; a request it can't do lowers
it." Amended 12-03 (`10`): these are impulses into the bot's chemistry, shown by the bot in its
band, not clips on a status-row mini (the bar mark mirrors only a running request):

| Event | Bot (`10`, app events) |
|---|---|
| Apply succeeds | dopamine +0.25, endorphins +0.15: ^ ^ eyes, fading over about a minute |
| Undo, Not now | none |
| "No matching setting" card appears | cortisol +0.10, dopamine -0.05 |
| Apply fails, or the setting moved | cortisol +0.10, dopamine -0.05 |

## Hit every surface

Light and dark pane, glass and Solid; palette through `AssistantInk`, never system roles; scheme
chrome; large font scale (above); Docked and Floating have no effect on the card.

## Code

`AssistantCards` and `SettingsCard`'s view building, `AssistantThreadAdapter` (the card item),
`assistant_card_not_now` and `assistant_card_not_applied` in `strings_assistant.xml`;
`AssistantThreadAdapter.Actions` gains `declineCard(long messageId)`, implemented in
`AssistantPageController`. Settings pages are fragile: no change outside the assistant package and
its strings.

## Tests

`AssistantCardStateTest`: Not now never writes a setting, stores the card as declined, and survives a
restart. `AssistantCardFactsTest` stays green. `AppMoodEventsTest` (`10`): apply success,
failure, no match give the impulses above.
