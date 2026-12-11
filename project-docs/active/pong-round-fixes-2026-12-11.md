# Fixes from the pong round of 2026-12-11

The pong round on staging 08f6d9c98 (results in `project-docs/device-checks.md`, Dock group)
found two failures and a set of smaller faults. This plan names each cause as far as the code
shows it, the fix, its test, and the questions only the developer can answer. All of it is
channel-only work: branches from `v2-redesign`, in worktrees, reviewed with `pre-merge-review`.

## Questions for the developer

1. **Lifting the thumb off the A–Z letters.** The feat/az-item check says release opens the
   first app of the letter. The code opens an app only when the thumb has moved onto the fan's
   icons (`AzEngine.java:264-279`); "first app" exists only for TalkBack's double tap
   (`openFirstAppOf`, `AzEngine.java:850`). Which is wanted: release on a letter opens its first
   app, or the fan stays open for a pick?
2. **Status ink in light theme over dark glass.** When the theme's dark ink fails on the glass,
   the ink is lightened only until it reaches the contrast floor (`OnGlass.resolveBare`, tone
   walk, `OnGlass.java:739`): 4.5:1 measured on pong, against 9.3:1 for dark theme's white. Should
   an ink that has to cross to the pale side go all the way to the pale pole, as dark theme's
   does?
3. **Top-row pin size.** Pins on the top row are 31 dp: the row's 36 dp slot minus 4 dp of air
   caps the 40 dp preset (`DockLayoutPolicy.java:541-547, 902-906`). Is 31 dp right for the top
   row, or should the top row grow when it holds pins?
4. **Prism.** Three looks under Prism: Workspace windows clear enough that the wallpaper's clock
   reads through terminal text; the Close-pane confirm drawn as a solid card; the pin hold menu
   letting the clock's digits show behind its rows. Which of these are intended?

Left as it is unless the developer says otherwise: Done counts 2 after holding the keyboard
button twice (the journal's steps, `EditModeController.refreshOneBar`).

## Slice 1 · The A–Z item fans its apps (failure)

**Seen.** A 3-cell A–Z item in its own Home Dock row: sliding along it parts the letters, but
no apps fan beside the thumb and release opens nothing. Logcat is silent.

**Likely cause.** The lens is the row view's own drawing (`AzScrubRowView.onTouchEvent`), so it
runs without the engine. The engine returns at once when `isAzIndexEnabled()` is false
(`AzEngine.java:174`). That needs the place layout's own A–Z element shown
(`PlaceChromePolicy.azIndexShown`) or the joined row being the scrub row
(`TermuxActivity.azJoinedRowServes`, `TermuxActivity.java:14395-14404`). An A–Z placed as a Dock
item may satisfy neither. Other silent skips on the way: `AzStripMatches.preview` with an empty
or not-ready catalogue (`AzEngine.java:305, 316-328`), zero row size or no overlay
(`AzEngine.java:291-293`).

**Fix.**
1. First a Robolectric test in the style of `AzStandaloneStripEmptyPinnedTest`: a Home layout
   with pinned apps in row 1 and `az*3` in row 3, scrub, assert the floating strip gets matches.
   It names the failing branch; no pong round is needed for that.
2. Make the index enabled whenever the Dock holds the A–Z item (`AzEdgeMigration.placeOf` is not
   `OFF`) and its view is the engine's row, through the arrangement so the two cannot disagree.
3. Release follows the answer to question 1.

**Also in this slice (fix/az-fan-spread faults).**
- Letters pushed past the item's left end fade while drawn over the Dock's rounded corner:
  `AzFold.edgeFade` (`AzFold.java:70-84`) fades by centre and `AzScrubRowView` draws with no
  clip. Clip the letters to the item's own bounds, or finish the fade before the edge.
- While sliding, the `#` drops out and leaves a dot after the last letter. Dots stand only
  between standing letters (`AzFold.java:322-325`), so the dot is drawn on the fold's rest
  positions while the lens has removed the `#`. Not reproduced in code reading: reproduce in a
  test first (`AzFoldTest`, a lens at the left end of a 3-cell fold).

**Regression.** Restore an end-to-end test for the Dock-row path; the two apps-row fan tests
in `SuggestionBarPageCommitTest` went with f0aa81f353 and nothing replaced them.

## Slice 2 · Status numbers keep their place at large text (failure)

**Seen.** One-cell Weather, CPU, Memory and Battery. At font 1.3 the Dock row's numbers grow but
its glyphs do not, and Weather and Battery drop their numbers; at 2.0 no number stands. In the top
row, at 1.3 glyphs grow and every number goes. At 1.0, Battery at 100 % drops its number where
99 % kept it.

**Cause.**
- Glyphs grow only by √fontScale (`DockMetrics.java:30-31`), but the line's shared scale then
  multiplies glyph and number alike (`ReadingDrawer.java:1043-1048`, drawn at 945-953). At 1.3
  the line scale is about 0.88, so 1.14 × 0.88 leaves the glyph where it was.
- A number fits only at or above `LEAST_SCALE` = 9/14.5 ≈ 0.62 (`GlyphLineFit.java:20`), measured
  against the item's own cell (`ReadingDrawer.java:1038`, `GlyphLineFit.java:55-74`). Below it the
  number is dropped, not shrunk further. That is why "100" goes where "99" stays.
- When nothing on the line fits, `out.scale = any ? rest : 1f` (`GlyphLineFit.java:80`) puts the
  scale back to 1, which is why the top row's glyphs jump in size as the numbers vanish.

**Fix.**
1. The number owns the line's size: apply the line scale to numbers only. Glyphs keep their own
   √fontScale growth, one size per line.
2. Shrink before dropping, in this order: gap and edge (2 dp to 1 dp), the number down to a named
   legibility floor below 0.62, the "%", and only then the number itself.
3. When nothing holds a number, keep the smallest scale in use; never reset to 1.
4. Re-read `fontScale` on a configuration change (`ControlBarView.java:841` reads it once).

**Tests.** `GlyphLineFitTest`: the ladder, and no reset to 1. Four items at 1.0, 1.3 and 2.0 for
the Dock row and the top row (`ControlBarTopSpotTest`): every number present at 1.3, glyphs larger
at 1.3 than at 1.0. "100%" keeps "100" when "99%" does.

## Slice 3 · Dock editor faults

Each is small; one branch, one commit each.

1. **Switch keyboard layout.** The card's one choice takes the segment path
   (`DockEditorCards.java:185-208`, segments at three values or fewer). Segment chips have 2 dp of
   side padding and a 7 sp fit (`DockEditorLook.java:238-250`), so the long label touches its
   outline. Give a lone choice a plain chip and a short user-facing name. The long string
   `settings_keyboard_layout_main` is shared with the settings catalogue
   (`LauncherKeyboardLayouts.java:121`), so add a new short string rather than editing that one.
   The button's own name overflowing its field goes with it.
2. **New text card under the system keyboard.** The card (`DockEditorCards.java:454-482`) sits in
   a ScrollView (`DockEditorLook.java:139`), and `DockThings.onImeMoved` is an empty stub
   (`DockThings.java:398-399`). Make the sheet lift with the system keyboard, as edit mode does
   (`EditModeController.java:5116-5124`), or at least scroll the focused field and Add into view.
   Bring its rows to the capsule rows the other cards use.
3. **Help card title spacing.** `helpCard` sets bottom-only padding after `sentence()` set 8 dp on
   top, zeroing it (`DockEditorCards.java:91`, `DockEditorLook.java:173`). Keep the top padding.
4. **Resize corner over a one-cell item's glyph.** The 14 dp corner dot sits at the selection's
   bottom-right (`DockEditorOverlay.java:1010-1012`, `CORNER_DOT_DP` line 63). On a one-cell item,
   put it outside the item's corner.
5. **Keyboard button state.** The head's button always draws `ic_ms_keyboard`
   (`EditModeController.java:3648-3672`). Give it a second glyph when the Dock stays put; the
   state is already in `DockThings.java:1236-1262`.
6. **A–Z refused with every row full.** `place()` falls back to the top row
   (`DockEditorController.java:1287-1305`), and the A–Z guard refuses it by name
   (`DockEdit.java:260`). Skip the top row for A–Z and say there is no room.
7. **Board miniature vs the live Dock.** The board drew a 3-cell A–Z as `A·G·M·S·Z` (no ☆, no #),
   while the live item read `☆A·F·L·R·#`. Top-row pins drew page dashes and reflections on the
   board that the live row does not. The live fold is `AzFold.build` (`AzFold.java:314-326`);
   which renderer the board uses was not found. Find it, then have the board use the same fold and
   the top row's pin style.

## Slice 4 · Light ink on dark glass

Follows question 2. If yes: in `OnGlass.resolveBare`, when the toned ink has crossed to the other
side of the face, take that side's pole (`mostLegibleInk`) instead of the first tone that clears
the floor. Test in `OnGlassTest`: dark theme ink on a dark face resolves to the pale pole, and a
face where the theme ink already reads keeps it.

## Order and checks

Slices 1 and 2 first, in parallel worktrees (they touch different files); 3 after them; 4 once
question 2 is answered. Each runs its touched tests and `scripts/contract-tests.sh`. One staging
build on pong at the end for every slice together. The re-checks are the owed clauses already
written into the device-checks items: feat/az-item (4), fix/az-fan-spread (3), feat/dock-metrics
(4), and the editor findings under feat/dock-one-editor and feat/dock-one-list.
