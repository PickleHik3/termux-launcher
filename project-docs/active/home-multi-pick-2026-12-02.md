# Home multi-pick (2026-12-02)

Decided in ADR 0015 §5 and the glossary (**Multi-pick**): a carry of several items. This spec fills in
the behaviour ADR 0015 left to a spec. Terl only (the developer, 2026-12-02); v1 keeps its single carry.

## Picking
- A multi-pick starts from an ordinary carry: an app icon, a folder or a widget lifted on a Home page
  (the hold-and-drag lift, or a drag in edit mode).
- While the first finger holds the carry, a **tap with another finger** on another Home item on the page
  under it (app, folder, widget) or on a pinned app or folder on the dock flies that item into the held
  stack. The item leaves its cell or dock slot, which shows as empty while the stack is held.
- The carried icon shows a small count badge once the stack holds more than one item. The stack draws as
  the first item with up to two items fanned behind it; nothing else is drawn per item.
- A tap on the empty place an item left sends it back there and takes it out of the stack.
- Paging works as in a single carry: rest at a side edge or swipe with a second finger. A second
  finger's tap and its swipe are told apart by movement (the tap slop), as Android's own taps are.

## Dropping
- **On a Home cell:** the items are laid out from the drop cell in pick order. The first goes to the drop
  cell, or the nearest free cell if the drop cell is taken; each next one goes to the next free cell in
  reading order (row by row) after it. A widget takes the first place where its whole span is free.
  Whatever doesn't fit spills onto the next page, then onto a new page (the trailing-page rule single
  carries already use).
- **On the dock:** apps and folders are pinned from the drop position in pick order, by the dock's own
  drop rules (DockDropPolicy: a full page spills onto the next deck page). Widgets fly back to where
  they came from.
- **On an app or folder:** when every stacked item is an app, they all join (or make) that folder in pick
  order. Otherwise the drop lays the items out from that cell, as on a Home cell.
- **Nowhere that takes them** (a cancel, a refused drop): every item flies back to where it was picked.

## Undo and persistence
- One drop is one Undo step: Undo puts every item back where it was picked, pages that the drop created
  included (HomeItemUndo).
- Positions are written once, at the drop, through the stores single carries use. A restart or a
  rotation mid-carry cancels the carry; every item stays where it was.

## Accessibility
- Each Home item and dock pin gets an accessibility action "Add to moving items" while a carry is held.
  The carry itself keeps its existing move actions.

## Out of scope
- Rubber-band selection, select-all, and multi-pick that starts in the app drawer.
