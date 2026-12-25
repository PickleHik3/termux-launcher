---
status: accepted
date: 2026-11-21
amends: 0030 §4 (a card both ends show in the same place stays put; any other card belongs to a side and travels with it), 0018 §1 (the unit of glass is the card a rest draws, not the element)
---

# A glass card keeps its rest size; what differs between rests is two cards

> Amended 2026-12-24: `RestCards`, `StackScene` and the cards they paired are gone with the old
> Dock, its Peek design and the off-dock A–Z bar. The one Dock cross-fades between two forms, each
> drawn at its own size (`controlbar/ControlBarCrossfade`), which keeps §1's rule.

Under Floating with Peek, the dock's one glass host was the Peek card on Home (about 1080 x 951,
flush) and the extra-keys bar's card on the Terminal (1038 x 98, inset). A crossing may not lay out
([ADR 0028](0028-one-frame-pipeline-a-view-property-has-one-writer.md)), so the host stood at one
end's size, was reshaped toward the other, and was laid out only on landing. Everything read from
its layout (frost anchor, seam overscan, shelf, keyboard coat) then stepped in one frame; 26
commits chased the symptoms. The status bar, the same size on both pages, never snapped.

## Decision

1. **A view holding glass is laid out once per rest and never changes size in a crossing.** A
   crossing only translates, clips and fades it; no glass value is read from a layout the crossing
   will change.
2. **The unit of glass is the card a rest draws** (as `ChromeShape` defines it): a run of pieces on
   one edge under Floating, the joined frame under Docked, the keyboard, a lone bar.
3. **A card both ends draw at the same rect is shared and stays put** (status bar, a keyboard up at
   both ends, the foot under the gesture pill). Any other card belongs to its side and travels with
   it. Home's Peek card and the Terminal's extra-keys card are two cards: one slides out as the
   other slides in. Nothing morphs.
4. **One pure answer per rest gives every card's rect, corners and edges** (`RestCards`, grown from
   `ChromeShapeModel`). Views are laid out from it and outlines cut from it. Docked and Floating keep
   separate formulas inside it.
5. **The stack's scene works on cards.** `StackScene.at(from, to, p)` pairs the two rests' cards;
   the renderer writes what it says and reads no Style or page.
6. **A property test pins it** (`RestCardsCrossingTest`): at p = 0 and 1 every card is its rest's,
   no laid-out size changes at landing, and touching cards meet on a join or seam, never a gap.

## Settled after acceptance (2026-11-24 and 25)

- Docked fails the test too, so its slab splits into flush cards: the Terminal's card is its own
  host (`terminal_surface_host` / `terminal_dock_host`), laid out once per Terminal rest.
- The A-Z bar off the dock is its own card on its edge host. On a side edge it is one card per side,
  each its own length; two A-Z cards on screen mid-crossing are accepted.
- The foot under the gesture pill is one shared view (`dock_foot_host`) with one owner; both hosts
  stop at its top and join it seamlessly.
- **The keyboard is one card.** With the keyboard up, Home lays its keyboard column out the way the
  Terminal does (`KeyboardColumn.homeStandsTerminalsBands`), so Home <-> Terminal moves no key. A
  keyboard up at the leaving rest and down at the arriving one leaves with its page
  (`StackScene.Motion#leavesDirection`).
- Home's keyboard memory is kept per Home page; only a page holding a floating or widget terminal
  keeps it up.
- `RestCardsCrossingTest.KNOWN_FAILURES` lists the cases still open.

## Consequences

- The Floating crossing machinery (host reshaping, Peek blending, keyboard clipping under Peek) goes,
  with the tests that pinned it.
- One more Live glass surface while the extra-keys card is on screen; ADR 0029's budget holds it.
- What stays deliberately different: Docked joins its cards flush with square outer corners; Floating
  keeps air, Margin and its 6 dp bottom gap; Peek stands flush under either Style. Those differences
  live as formulas inside the per-rest answer and nowhere else.
