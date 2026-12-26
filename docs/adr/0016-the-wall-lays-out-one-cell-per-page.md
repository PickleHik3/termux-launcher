---
status: accepted
date: 2026-10-29
amends: 0015 (the wall slot and its window of neighbours; W3 kept, W4 lifted; the empty Terminal page is always a stop), 0012 (a crossing may land on a still)
---

# The wall lays out one cell per page, with stills

> Amended 2026-12-24: the wall holds Home's pages and, while it is on, the AI page left of them (ADR
> 0043). Terminals, Linux windows and the Display are panes of the Workspaces (ADR 0037, ADR 0055),
> so §5's Terminal and Display keys, §6 and the kinds' own dress in §3 no longer describe the wall.
> One cell per page, and a still where the kind's view is bound elsewhere, stand.

Implemented in #183 to #187. Emulator pass of the sweep's repro and of the extra-keys row: https://amal-build.taild9c5dc.ts.net/reports/wall-cells-2026-10-30/ . The pong checks are in `project-docs/device-checks.md`.

ADR 0015 made the wall one ordered list of pages, but the layout kept the shape it had with two
halves: one view per page kind (`PaneWallLayout`'s `EnumMap`), and a *window* of at most one page
per kind around the current slot, built by `PaneWallPolicy.builtWindow` and installed only when
`refreshPages()` runs. An emulator sweep on 2026-10-29 (feat/page-model b539dd301,
`~/reports/page-transitions-2026-10-29/findings.html`) showed what that costs. A named jump to a
Display page rebuilds the window as `[TERMINAL, DISPLAY]`; nothing rebuilds it when the wall lands;
so afterwards a swipe left on Home slides the Display page in and skips the Terminal page, the
Android home press is refused (`goTo WIDGETS … pages=[TERMINAL, DISPLAY] REFUSED`), the extra-keys
row hides its Home key, and a fling on the Terminal page's seam rubber-bands against a neighbour
that exists. Swipes alone keep the window right; keys, chords and the home press leave it stale.
Three consumers (the swipe's neighbours, `wall.go`, the row's eligibility) were reading an
implementation detail as if it were the wall.

We decided that **the wall lays out one cell per arranged page**, in Edit pages' order, by page id.
A cell shows its page **live** while its kind's one view is bound to it, and otherwise as a
**still**: the page's last picture, else a card with the page's name and kind icon. Landing on a
still binds the kind's view to that page and the still gives way. The arranged page list plus the
current page id is the only answer to "which pages exist and which is next"; the layout's list is
nobody else's to read.

1. **Cells, not a window.** Every page is laid out, whatever its kind and wherever it stands.
   Neighbours are cell neighbours. Two Display pages side by side and a Home run on each side of
   the Terminal page are allowed (W4 lifted, WallPages' adjacency refusal goes).
2. **Stills, one rule for every kind.** A page's picture is taken when it stops being live, at
   half resolution, and dropped when it is live again or removed; one per page, no cap. A page
   with no picture shows its card. `DisplayPagePolicy` becomes the page-still policy for all kinds.
3. **The dress is the page kind's, live or still.** A crossing onto a still morphs the dock,
   status bar, extra keys and keyboard to the arriving kind exactly as onto a live page; the
   landing only swaps the still for the view and changes nothing on the chrome (0012's point).
4. **Far jumps by name keep W3**: a one-width slide from a stand-off, the pages in between never
   announced or started.
5. **Named targets with several pages of a kind**: the Home key and `wall.widgets` go to the home
   page when it is a Home page, else (Start in is the Terminal or a Display page) the first Home
   page (amended 2026-11-02; it was the nearest Home page by cell distance); the Display key and
   `wall.display` to the bound (last used) Display page, else the nearest; the Terminal key to the
   one Terminal page; `wall.go left/right` to the adjacent cell whatever its kind.
6. **The empty Terminal page is always a stop** (0015 §1 as written): the slide onto it shows its
   card, the landing starts the shell. The default-order special case that kept it off the row,
   the over-swipe that started the first shell from Home (`emptyStop`, `seamIntoEmpty`) and W8's
   measuring go.
7. **The row's wall keys show by existence**: a key is on the row iff the wall has a page of that
   kind, the current kind at full strength; the Display key no longer waits for the display to have
   run.

## Consequences

- `PaneWallLayout` lays out N cells and positions each kind's view at its bound page's cell;
  `PaneWallPolicy.builtWindow`, `rowPages`, the landing slot and the kind-keyed
  `relativePosition` go. `PaneWallPage` survives as the page kind only; a rename to page kind is a
  separate mechanical ticket.
- `PaneWallController.refreshPages()` and its ten callers in `TermuxActivity` stop deciding what
  the wall holds; they re-read the page list. `onWallPlacesChanged` and the row's eligibility read
  `WallPages`, not `pages()`.
- Pictures need a capture for Home pages (the display already keeps one). The Terminal page
  takes none: it is one page, always bound, so it is never a still with a picture; its only
  still is its card, shown while it has no window.
- Regression tests at the controller seam (`PaneWallControllerTest`'s fake host): a named jump,
  then a landing, then a drag release must find the arranged neighbour; the row's eligibility test
  reads the page list.
- The glossary gains cell, live page, still and binding; wall slot, place window and slot retire.
- Chords on a live Display page still belong to X (0015); the Ctrl+Alt+Shift+T sheet found in the
  sweep is a separate bug, not this decision's.
