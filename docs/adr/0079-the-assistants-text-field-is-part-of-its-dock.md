---
status: accepted
date: 2026-12-29
---

# The Assistant's text field is part of its Dock

Two bars would stand on each other at the bottom in two styles, and a row at the top is out of the thumb's reach.

## Decision

1. **The page has a Dock layout of its own**, `bar.assistant`, arranged in Edit Dock like the others. It starts with Chats, Attach and the model ([0096](0096-a-chat-says-where-it-works-and-takes-any-file.md)). What the page offers are launcher actions, so they can be on a key, in the palette or on another Dock too. It has no rows at the top of the screen.
2. **The field is always there and is no item**: it cannot be moved or removed, no line of the layout names it, and an emptied Dock still holds it.
3. **The keyboard takes the other rows' place**: while typing only the field stands over it.
4. **What needs the user opens in the field**, one thing at a time: a step that asks, then what went wrong, then an offer. The thread keeps what was said and never a card that waits.
5. **The page has no title.** The Chats list has it.
6. **A side Dock has no room for a field**, so there it stands at the foot of the page, and the Dock keeps the buttons.

## How it is built

The Dock knows nothing of the Assistant. A page lends it a view through `PageDock`. `PageDockLink` is the Dock's side and `DockFieldHolder` the view's place over the bar: it moves by translation, so no frame of a ride lays anything out, and the bar draws its plate.

## Rejected

- **The field as an item that can be removed**: a page to talk on with nowhere to type.
- **Apps in this Dock from the start**: the same row as on Home, one swipe away.
