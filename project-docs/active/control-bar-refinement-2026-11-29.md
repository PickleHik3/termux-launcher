# Control bar refinement: Adaptive Reflective Glass (2026-11-29)

Decided by the developer on 2026-11-29 in a grilling session over an external design study
("Adaptive Reflective Glass — Dock design specification", v1.0, made from three pong screenshots of
the Terl control bar). This file is the decision record; where the study and this file differ, this
file wins. Builds on the Terl spec ([`tiling-desktop-2026-11-27.md`](tiling-desktop-2026-11-27.md))
and [ADR 0038](../../docs/adr/0038-one-control-bar.md) (one control bar). Words (**control bar**,
**App deck**, **App page**, **Home page**, **mark**) are the glossary's.

Grounded against `v2-redesign` at `ef976c7bc`. Paths are under
`app/src/main/java/com/termux/app/controlbar/` unless shown in full; line numbers drift.

## Scope

- The Terl **control bar** only (`terl.desktop`). The legacy dock is untouched.
- The landscape rail takes the material only (capsules, status capsule, masked icons): no app deck,
  reflections or app pages.
- Colours come from the scheme roles (`LauncherSchemeTheme`, the bar's accent and ink as today),
  never the study's hex values. Focus is the scheme accent; status keeps fixed meanings (ok,
  caution, critical, info) harmonised toward the scheme as `ReadingGlyphColor` does now.
- Every new value is a fixed design value. No new Appearance controls; the bar's existing Opacity
  and Blur still apply to the whole card (one-look model, ADR 0031).

## Heights

| Place | Today | New |
|---|---|---|
| Home (two rows) | 96 dp | **120 dp** |
| Workspace (two rows) | 96 dp | **104 dp** |
| Keyboard up / Terminal launcher mode (one row) | 52 dp | 52 dp |
| Landscape rail width | 52 dp | 52 dp |

Today `ControlBarPlacement.HEIGHT_DP` is one number and `thicknessDp(form)` does not know the
place. The place (Home or Workspace) becomes an input to `ControlBarPlacement`, which stays the one
pure owner of the bar's thickness; every caller (`ControlBarLayout` :289 and :563,
`TermuxActivity` :38561, `ControlBar.startRaise`) reads it from there. The A–Z row still adds
`AZ_ROW_DP` on top.

## Home bar

Top row: **Home pill** with **numbered Home-page segments** beside it, then the **status capsule**
at the end.

- The Home-page dots (`ControlBarRows` :215–221, `DOT_*`) become numbered segments: the page in
  front glass-filled, the others' numbers at 65% of the ink. A tap on a number goes to that Home
  page; sliding along them still flips pages. Hidden with a single Home page.
- Type: Home label 15–16 sp weight 600; segment numbers 12–13 sp weight 500–600.

Bottom row: the **App deck**, then the **tools pill** (move, search).

- **App deck**: an inset glass plane, 20 dp corner radius, 0.5 dp border at 12–18%, tint 8–12%,
  inheriting the card's backdrop (no blur pass of its own). It holds the pinned apps, their
  reflections and the app-page rail. It exists on Home only.
- **Tools pill**: shares the deck's top and bottom edges and its 20 dp radius, so the two read as
  siblings; its glyphs (20 dp, stroke 1.5–1.75 dp) sit on the icons' centre line, not the pill's
  centre, so they line up with the icons across the row.
- **Capacity**: utility room is reserved first, then as many whole 48 dp targets as fit (44 dp when
  that wins one more icon); targets never shrink below 44 dp to force a count.

### App pages

- Pinned apps no longer drop silently past the edge (`ControlBarView` :879–889): they flow onto
  **App pages**. A sideways swipe on the deck flips app pages (200–260 ms, horizontal translation;
  icons and reflections travel together); a sideways swipe on the wallpaper still flips Home pages.
- The **rail**: centred under the icons inside the deck's bottom band (17 dp), segments
  18 × 3 dp, gap 4 dp, active 95%, inactive 28% of the ink; the active segment interpolates with the
  gesture. Hidden with a single app page. **Display only**: no tap targets. The deck announces
  "App page 1 of 3" to accessibility services and offers scroll forward and back actions, so
  TalkBack can still change pages.
- **Memory**: a home press resets to app page 1 (with Home page 1, as today). Any other way back to
  Home (closing an app, a swipe up) keeps the app page the user left.

### Icons

- Circular mask, 34 dp visible diameter in a 48 dp target (44 dp compact). Brand colours and the
  app's own background are kept; no added plate, no double border.
- Foreground safe zone about 76% of the diameter, with per-icon optical sizing (normalise visual
  mass, not bounds: a dense mark like Firefox may sit smaller than a simple phone glyph).
- Shared lighting from the upper left: an edge highlight of 0.6 dp at 25%, and a contact shadow at
  0–1 dp offset with a 2–3 dp blur.
- Masked artwork is cached with the icon (`LauncherIconStore`'s budget), never rebuilt per frame.

### Reflections

- Each icon's mirrored copy below it: **35% opacity, 50% height (scaleY −0.5), 1.2 dp blur**, 2 dp
  gap, fading to transparent, clipped to the app deck. It inherits the icon's translation, scale and
  opacity (page swipes, press).
- Drawn from the cached masked texture; redrawn only when the icons, page or press state change.
  No continuous repaint.
- Home only. Off on a Workspace, with the keyboard up, in the rail, under Android's battery saver
  and when the system asks for reduced transparency.

### Notification dot

- A small glass **bead in the scheme accent** with an icon-style highlight, on the masked circle's
  upper-right edge.
- It is reflected, but its reflection is cropped to the icon's own reflection footprint and fades
  with it, so it never spills onto a neighbour or lands as a bright smear.

## Workspace bar

Top row as today (Workspace chip, one **mark** per window, the status capsule). The active window's
mark uses the scheme accent; the others are subdued.

Bottom row: **two matched capsules on one centre line**: the left tools (keyboard, layout, +, ⋯) in
one capsule, move and search in the other, both of the same height. No deck, no reflections.

## Keyboard up

One row, 52 dp, as today: compact Workspace ID, mouse and ⋯ where space allows, the status capsule,
move and search. No rail, no reflections.

## Capsules (Home pill, status capsule, tools pills, Workspace chip)

Denser glass than the card: border 0.5–0.8 dp at about 20%, tint 45–60%, a faint reflected sheen
(5% on the Home and tools capsules, 4% on the status capsule; a sheen, not a mirrored copy of the
glyphs). Today's plain fills (`PlacePill`, `ReadingPill.backingColor`) take this treatment. The
sheen is dropped under battery saver and reduced transparency.

## Status capsule

CPU, RAM, battery and weather, in that order, at one optical height (glyphs 16 dp, stroke 1.5 dp,
temperature 14–15 sp weight 500).

- The battery becomes a **horizontal** silhouette.
- A fine divider separates the weather.
- Levels show as **fill length** as well as colour (CPU and RAM fill as utilisation; the battery
  fills as charge, with its own thresholds). Today's hue-by-percent stays, harmonised to the scheme.
  Colour is never the only signal.

## Material and contrast

- The card: refraction limited to about a 6 dp perimeter band, with a stable interior
  (`GlassRefraction`'s rim).
- The **adaptive tint** extends the existing legibility correction (`ControlBarLegibility`, ADR 0029
  section 9): the face under the bar, measured once per page at rest and never in a crossing, now
  sets the card's tint as well as its ink, holding 4.5:1 for text and 3:1 for glyphs. No new
  sampler, nothing per frame.

## Motion

- **Press**: icons and glyphs scale to 94% in 110 ms and return in about 160 ms, with the
  reflection following. They animate only while a finger is down.
- **App page swipe**: 200–260 ms.
- **State morph** (Home ↔ Workspace ↔ keyboard up): about 300 ms. The view draws the moving
  outline, deck and capsules from one pure policy over the morph fraction; its bounds jump once, so
  no layout runs per frame. The terminal's room changes in one step. The policy that predicts the
  geometry and the one that settles it are the same (one owner, parity test; see
  [`motion-invariants-2026-10-30.md`](motion-invariants-2026-10-30.md)).
- Easing `cubic-bezier(0.2, 0.8, 0.2, 1)`. Reduced motion jumps.

## Hit every surface

Both bar places and the keyboard up and down; the landscape rail (material only); flush bar (margin
0, square bottom corners) and the floating card; light, dark, black, Material You and the scheme
chrome; density and font scale (the numbered segments and the status capsule's text); battery
saver and reduced transparency. All three editions build the same code (no identity change).

## Out of scope

The legacy dock and its Docked and Floating designs; the study's fixed palette; new Appearance
editor controls.
