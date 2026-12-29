---
status: accepted
date: 2026-12-29
amended-by: 0082 (§1 and §3: Share a terminal is Add)
amends: 0051 §1 (a fourth layout), 0022 §2 and §3 (the page has a Dock, and no top bar or composer of its own), 0043 (Home's Dock no longer stands under the page)
---

# The Assistant's text field is part of its Dock

Decided with the developer on 2026-12-29, from pictures.

The Assistant's page stood over Home's Dock with a text field of its own above that, and a row at the top
for the chats, the title, the model and a new chat. Two bars stood on each other at the bottom, in two
styles; the top row was out of the thumb's reach and too narrow for a title and a model's name; and the
user could not choose what stands on the page.

## Decision

1. **The page has a Dock of its own**: a fourth layout, `bar.assistant`, arranged in Edit Dock like the
   others while the Assistant has its page. It starts with Chats, New chat, Share a terminal, Search and the
   model, one row, no apps and no open windows. It has no rows on top of the screen: Home's stay there.
2. **Its first line is the text field, always.** The field is no item: it cannot be moved or removed, no
   line of `bar.assistant` names it, and a Dock emptied by the user still holds it. The buttons of the old
   top row are launcher actions (`assistant.chats`, `assistant.new_chat`, `assistant.share_terminal`,
   `assistant.model`), so they can also be on a key, in the palette or on another Dock.
3. **While typing only the field stands over the keyboard.** It then has what the buttons would: sharing a
   terminal at its start, the model at its end until something is written.
4. **What needs the user opens in the field**: a step that asks, what went wrong, an offer; one at a time,
   in that order. The Dock grows by it and the page is cut along the Dock's edge on the way, laid out once
   at the end, as on a keyboard's ride. The thread keeps what was said, never a card that waits.
5. **The title is gone from the page.** The Chats list has it.
6. **A side Dock has no room for a field**: on a phone turned on its side, and where the Dock is a rail, the
   field stands at the foot of the page on the same plate, and the Dock keeps the buttons.

## How it is built

The Dock knows nothing of the Assistant. A page lends it a view through `PageDock` (`page/`), and the Dock
says when it takes it, gives it back, has no button under it, or wears other inks. `PageDockLink` is the
Dock's side, `DockFieldHolder` the view's place over the bar: it moves by translation, so no frame of a ride
lays anything out, and the bar draws its plate, so the plate, the card's edge and the page move as one.
A finger that starts on the field and goes sideways is the Dock's, as anywhere on it.

## Rejected

- **A field above the Dock, restyled**: two bars on each other, and the most space.
- **The field as an item the user can remove**: a page to talk on with nowhere to type.
- **Apps in the Assistant's Dock from the start**: the same row as on Home one swipe away.
