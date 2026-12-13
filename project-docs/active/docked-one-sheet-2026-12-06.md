# Docked: the palette, the bar and the keyboard as one sheet (2026-12-06)

Decided in the grill of 2026-12-06: with the **Docked** Form, the command palette, the control
bar and the in-app keyboard read as one edge-to-edge sheet of glass. Only the top edge of the
topmost part is rounded, and thin hairlines run between the parts. **Floating does not change.**

Status: **A approved 2026-12-06 and built** (coordinator review of this page). **B chosen by the
developer and built 2026-12-13** (fix/docked-keyboard-sheet), after pong showed the strip under the
pill emptying as the keyboard fell and the Dock and keyboard reading as two pieces next to pre.7.
Decisions:

1. **A, not B.** The developer approved "one sheet with hairlines between the parts". The
   hairline covers the difference between the two separately blurred pictures.
2. **On Docked the in-app keyboard wears the Control bar's Opacity and Blur** (and its grain,
   which moves with Blur). The tint is already Global's for both, so the two halves are one
   material. Floating keeps the Keyboard look, and so does a floating keyboard under Docked
   (`DockedSheet.keyboardLook`, read by `TerlKeyboardLook`).
3. **The Docked keyboard's top edge draws no rim light.** Under Terl the shape model knows
   nothing of the bar, so the keyboard's top faced the opening and drew a rim. That edge is now
   plain on Docked only (`DockedSheet.keyboardRimEdges`). Only the sheet's topmost edge keeps the
   rim and the top corners: the bar's, or the palette's while it is open.
4. **Hairlines:** 1 px, drawn by the bar (`ControlBarView.drawSheetSeams`):
   - one where the palette meets the bar's row while the palette is open;
   - one along the bar's bottom while the in-app keyboard is up under it.

   Their colour is the bar's existing hairline role: its ink at the capsules' border alpha
   (`CapsuleLook.borderAlpha`, the same role as the Workspaces capsule's hairlines). It follows
   the theme and the scheme chrome; there is no new colour constant. Which seams show comes from
   `DockedSheet.paletteSeam` and `DockedSheet.keyboardSeam`, given the Form, the rail, the
   keyboard (its reveal, floating) and the palette. The bottom hairline shows while any of the
   keyboard is under the bar: its reveal, read off the stack translation the fold and the ride
   read (`DockedSheet.keyboardReveal`), above 0, so it stays through the whole fall. A switch of
   the keyboard into its floating card or back derives the seams again.
5. **The Keyboard card on Docked edits the bar's look.** Since the Docked keyboard wears the
   Control bar's Opacity and Blur, the edit-mode Keyboard card's Opacity and Blur show and write
   the Control bar's values there (they are one sheet); Floating, and a floating keyboard, keep
   the Keyboard look's own values (`KeyboardCardRules.wearsBarLook`). No caption: the card swaps
   which pair of rows it shows. Writes go through the session like every row, so they commit on
   Done.

## What the code already does (read from the code, not yet seen on pong)

- **Order, bottom to top:** the keyboard column (`accessory_keyboard_column`, at the screen's
  bottom), then the bar on it (`ControlBarPlacement.bottomAbovePx`: the stack, plus the bar's
  margin as the gap), then the palette above the bar's row. The keyboard is never above the bar,
  so this page keeps that order and the keyboard is never the topmost part.
- **Bar:** flush on Docked since 12-05 (`ControlBarPlacement.barMarginDp`: margin 0). It has
  rounded top corners and square bottom ones (`ControlBarView` outline, `FlushGlass` lays the
  glass a radius taller so its bottom corners and rim sit outside the clip).
- **Palette:** in a row form it is drawn *inside the bar's glass*
  (`CommandPaletteTerlHost.barHoldsPalette`, `ControlBar.setPalette`, the bar's morph grows its
  outline up). It already takes the bar's edges and ignores Margin, and the palette paints no
  glass of its own (`CommandPaletteView.setOverBarGlass`). Palette and bar are already one glass.
  Overnight check L579 says the same. Nothing marks where the palette ends and the bar's row
  begins.
- **Keyboard on Docked:** no side gap (`ChromePolicy.keyboardHostSideMarginPx` gives 0 unless
  it is a capsule), no top gap (`keyboardHostTopMarginPx`, capsule only), and radius 0
  (`dressInAppKeyboardHostBody`; the Terl peek card's glass radius is also 0 unless it is a
  capsule). A capsule is `isInAppKeyboardCapsule()`, which is false under a Docked arrangement.
  So the brief's "the keyboard loses its own rounded card and gap" is already true in the code.
  **Verify on pong.**

## One glass or two

- The bar's glass is a Terl glass entry (`TerlGlassWear`, element `dock`, the Control bar's
  Opacity and Blur). It draws in the bar's view, is clipped by the bar's outline, and rides the
  keyboard with `rideTyPx`.
- The keyboard's glass is v1's chrome glass, dressed by `dressInAppKeyboardHostBody`. It has its
  own picture and its own materials: the Display frost, the solid overlay panel, the deck slab,
  the unified accessory glass, and the crossing blends. Its look is the Keyboard surface's
  Opacity and Blur (`TerlKeyboardLook`).
- One picture across both means one view that spans the bar and the keyboard and carries the
  glass, with the bar and the keyboard host painting none. That is a renderer and structure
  change (B). With the palette already inside the bar, keyboard down is one glass today.

## A: the closest honest version (built)

Two glasses meet edge to edge on a hairline, and wear the same numbers.

1. **Geometry:** no change. The parts are already flush, square and gapless (above).
2. **Corners:** the bar's outline keeps rounding only its top. With the palette open, that top
   is the palette's, because the outline has grown. The keyboard stays square.
3. **Seam:** the bar's bottom is clipped (`FlushGlass`); the keyboard's top is plain (decision 3).
4. **Hairlines:** as decision 4. Both ride with the bar (its view, its translation), so A adds no
   new two-phase number and no parity test.
5. **Tone:** decision 2.
6. **What differs from a true single glass:** the two pictures are blurred separately, so soft
   content beneath (a Home icon straddling the seam) can blur slightly differently on either
   side. The hairline sits exactly there.
7. **The system IME:** the in-app keyboard is down, so the bar draws no bottom hairline.

## B: a true single glass (built 2026-12-13)

As built, not as sketched below: no new view. The bar's own glass is the sheet. Its card's outline
runs on to the screen's edge on every frame (`ControlBarPlacement.footPx` with `sheetBehind`),
behind the keyboard, its grip band and the peek card, which paint no glass (the keyboard keeps the
band's veil so its legends are still judged, ADR 0014). One rule, `DockedSheet.sheetBehindKeyboard`,
decides it for the bar and the keyboard's dressing alike: Docked in a row, the bar shown, the
keyboard plain glass in the stack (not floating, not the Display page's see-through bed), no rows
drawn there, Android 13+ (the outline is a path). The Docked bar is rimmed on its top edge only and
draws no keyboard hairline; a crossing builds no keyboard glass to fade in; Live blur records the
card's reach below it only (`LivePicture.Reach.liveReachBottomPx`). The bar sits below the stack in
Z, so the keys draw over its glass. The sketch it replaced:

### The sketch

One sheet view in the chrome layer behind the bar and the keyboard column. It is one glass
service entry (the dock's priority) with one picture, and it rides the stack's translation as
the bar does. The bar's background and the keyboard host's glass go on Docked, and the sheet's
outline rounds only its top. Cost and risk:
- The keyboard's other materials (the Display frost, the solid overlay, the deck slab, crossing
  blends) need a rule each on Docked.
- The sheet's top is a two-phase number (keyboard reveal, dock lift), so it needs a parity test
  against `StackScene` and `ControlBarPlacement.rideTyPx`.
- It touches `TermuxActivity`'s stack pass, where the perf worker is working now.

## What Floating keeps

Everything: the bar's Margin air and its four corners, the palette's own geometry in the bar's
glass, and the keyboard's capsule card, side gap, top gap and corners. No hairlines are drawn.

## Surfaces to check once built

Docked and Floating; keyboard up and down; palette open and closed; one pane and many;
landscape (the rail is never flush, so it is unchanged, and the palette stands beside it as
before); light, dark, black, Material You, the scheme chrome; glass on and off; density and font
scale 1.3; the system IME (the in-app keyboard is down, so the bar draws no bottom hairline).
