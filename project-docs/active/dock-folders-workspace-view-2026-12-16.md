# Dock folder cascade, pushed panes dissolve, fold panes into tabs as a mode

Confirmed by the developer 2026-12-16 after a four-round grill (board session
`.grill/dock-folders-workspace-view`, settled). Designs: `cascade_wireframe.html` and
`terminal-edge-dissolution.html` (copies in the grill folder). Three independent branches from v2-redesign.

## 1. Dock folder cascade (feat/dock-folder-cascade)

- Closed Dock folder (`controlbar/DeckFolderTile`): the folder's first three apps in folder order
  fan out (design: back icon 80 % offset up-left, middle 90 % offset right, front 100 % offset down;
  soft drop shadow). Two apps fan two. **No plate, no name.**
- Open: today's grid, unchanged (grows from the icon, title renames, tap outside closes).
- Dock folders only. Home and drawer folders keep the 2x2 mosaic.
- Same look on Docked and Floating, Outline on or off.
- Dragging must work: a Dock folder lifts and moves within Pinned apps; a Home folder drops into
  Pinned apps; a Dock folder drops onto Home. Code says all three work (`DeckCarry`, `ItemRules`);
  check each on the office emulator and fix what fails.

## 2. Pushed panes dissolve (feat/pushed-pane-dissolve)

- A pane pushed past its window's edge fades as a whole (glass, live blur, text, rim) to clear,
  so the wallpaper shows through. Stationary mask at the window edge; the pane moves under it.
- Every pushed edge: top, bottom, left, right. Window swipes: no fade.
- Fade reach grows with the cut, up to 28 dp (`Windows.KEEP_VISIBLE_DP` is also 28). Curve: the
  design's smooth stops (alpha 0, .156, .5, .844, 1 at 0, 1/4, 1/2, 3/4, 1 of the reach). A pane
  that only ends at the edge gets none.
- Remove the chevron and today's 14 dp ground shade (`PushedEdgePainter`, chevron), code and tests.
- Push motion unchanged (260 ms ease). A cut pane draws through one layer only while cut; measure
  it with runaway output.

## 3. Fold panes into tabs, as a mode (feat/fold-mode-capsules)

- Switch label "Fold panes into tabs", description "The other panes wait as tabs above the Dock."
  Default **off** for everyone: a new key, so existing installs start off once. Lives in Edit mode › Workspace ›
  Shape (merged 4f40fdb776) and Settings, one setting (`terl_windows_fold_mode`; the old `terl_windows_fold_tabs` is no longer read).
- On: always folded, keyboard up or down. One pane: no capsule. First split: two capsules.
- The pane in front follows "Frame a single pane" (bare by default; feat/bare-single-window). That is
  every pane behind a capsule, split or alone in its window (2026-12-26): each is a full-width pane
  of its own, and the ones behind wait at that same size, so changing capsules resizes nothing.
- Capsules: one per pane, focused one lit; span the Dock's width (Floating: the card; Docked: 16 dp
  in); share it equally, shrink as panes come; below 48 dp each, "+n" shows and opens Overview.
- Look: 28 dp tall, glyph + "number · name" as today; live glass when live blur is on; corner
  radius follows the pane radius (global or Workspace's own), at most half the height.
- Under the capsules: the shell's grid ends above them and never resizes for them; lines outside
  the grid pass under them when scrolling, mirroring the top bar on a bare window (needs the bare
  window's history band, feat/bare-single-window). The room is the Workspace's (decided after
  review, 2026-12-16): a folded Workspace keeps the capsules' room whatever is in front, Home
  included; a one-pane Workspace never reserves it. Its panes resize only when its own fold
  changes (first split, back to one pane). Code: `KeyboardFold.Reserve`, `FoldTabRow.reserve`.
- Resting behind them (the developer, 2026-12-25): a shell opens with its last line above the
  capsules. Scrolled back by no more lines than their room holds, it stays there while typing and
  output go on (`TerminalView.followsOutput`), until a swipe up. From further back typing returns
  it above them. The lines below show under the capsules on Docked and Floating, Live blur on or off.
- Motion: first split, capsules fade in and rise from the Dock ~180 ms, once; back to one pane,
  they leave the same way.
- Gestures: tap focuses; sideways swipe on the terminal moves one window as always; Dock swipes move
  between capsules; up/down stays Workspaces.
- Off: panes stand as laid out; keyboard up shortens them to end above it (today's SHORTEN).

## Words
- Glossary: "Dock folder" (closed: cascade) under the App deck; folded tabs are "capsules".
- Docs: the tiling spec's "36 dp row" and the keyboard-only fold become history.

## Left open on purpose
- Fold mode on wide views: applies as on a phone unless raised.
- No Dock button to fold/unfold. Dock folder cap stays 36.
