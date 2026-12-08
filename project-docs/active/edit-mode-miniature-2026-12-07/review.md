# Review: Terl edit mode, prototype 4 (v4/index.html)

Reviewed 2026-12-07 against the build inventory (editor-shots/inventory.md, contact shots), GLOSSARY
(Global, Own value, Look, Marks, Parallax, Text size) and AGENTS.md. Read-only; nothing in the repo
or the prototype was changed.

How I looked: rendered with headless Chromium at 420x850 @2x. Each state is a copy of the file with a
script appended that clicks `[data-act]` buttons or sends PointerEvents. All copies, PNGs and the
harness (`shot.sh`) are in this folder. Sizes are given in CSS px and converted to dp, assuming the
phone's 370 px inner width stands for a 411 dp screen (1 px ≈ 1.11 dp). The miniature adds its own
scale: 0.7 normally, 0.44 when the sheet is raised.

Tags: **[R]** verified by rendering or by measuring the rendered DOM, **[C]** verified by reading the
code, **[J]** judgement.

---

## Ranked findings (by how much they would change the build)

### 1. Every touch on a Dock item or a shelf tile starts a drag at once, including in the miniature
- [C] `pointerdown` on any `.item[data-item]` (the board *and* the miniature's dock) or any
  `.shelftile` starts a drag. A 5 px move then counts as a drag (lines 738-751), and both elements
  set `touch-action:none` (lines 146, 230). Nothing asks for a long-press or a selected state first.
- [R] Miniature: dragging the Home dock's second Search 40 px to the right moved it from column 5 to
  column 7. No drop outline appeared, because `#drop` exists only on the board, and nothing told
  the user what happened apart from the Done badge. (06-mini-drag.png) At 0.44 a cell is 11 px
  wide, so a 6-7 px slip of the thumb while tapping to select is enough to move an item one cell.
- [C/J] Shelf: the shelf scrolls (it holds 14 tiles and runs past the fold, 01-arrange.png). On
  touch, a vertical swipe that starts on a tile becomes "add this item" and does not scroll. The
  only scroll surface left is the 10-12 px gaps between tiles.
- Build consequence: native needs a lift gesture (long-press or select-then-drag) that is
  separate from tap-to-select and from scrolling. It also has to decide whether the miniature may
  move items at all. That decision changes the touch handling in both places, so the prototype
  cannot settle the "feel" while it accepts drags without any lift.

### 2. "Drag it off the Dock to remove it" is unreliable, and removing then re-adding Status loses it
- [R] Dragging down past the board grows a phantom fifth row: `#drop` is a grid child, and once it
  is placed on a row beyond the last, `grid-auto-rows` adds a row. The board's bottom edge moves
  away from the finger, and a red outline appears in the new row (52c.png). Search was still
  there after releasing 16 px and 30 px below the board (each time the toast said "No room for
  that"). It was removed at 60 px. (51c.png)
- [C/R] Dragging sideways off the board never removes: `d.out` checks only top and bottom (line
  768). The result is a red outline and "No room for that" (50c.png).
- [C] Nothing on the board marks a remove target (no trash zone). The item only fades to 40 % once
  it is already "out". The toast "Search removed" has no Undo in it; Undo is the top-bar arrow.
- [R] Status: removing it sets Position to Hidden (line 685). On the Terminal layout, where Status
  is Hidden from the start, the shelf's Status tile is enabled. Tapping it (after adding a free
  row) selected "Status 10 × 1", raised the Done badge, and drew nothing on the board: the item
  is stored, but `live()` filters it out because Position is still Hidden (04-ws-add-status.png).
- [R/J] The thumb covers both the dragged item and its drop outline, because the item moves under
  the finger and the outline snaps to the same cell. On a 27 dp cell the green/red feedback is
  under the nail.

### 3. Rows: half the row model has no home, and some rows cannot be previewed
- [C] `rowControls()` holds "On every page" and is never reached. `surface:row:N` buttons exist
  only in the Dock editor's row numbers (line 606), the Dock editor's info panel shows only
  "Shows" (line 610), and Back from the Dock editor resets a row selection to Dock (line 723).
  "Remove row" (for a middle row) and "Add page" from the build's Row card are missing entirely.
- [R] Home has no keyboard scene button (log in 16-home-typing-row.png: "Show Home, Show
  Workspace, Show the command palette"), and `scene:home` and `choose('home')` force the keyboard
  down. A Home row set to Typing therefore disappears from the miniature, and nothing can show it
  (16-home-typing-row.png). The build has a "Show the Dock while typing" toggle on the Dock card
  for this.
- [R] An item two rows tall whose first row is hidden is not drawn at all. Its second row shows as
  an empty band with no dots. The cause is `shown.indexOf(it.r)` (line 418), which contradicts the
  comment on line 413 ("draws from its first showing row"). Reproduced with a 1×2 Workspaces reel
  and row 1 set to Typing: drawn with the keyboard up, missing with it down
  (17-ws-tall-reel-hidden.png).
- [J] The Dock editor board always shows every row; amber row numbers are the only sign of
  "Typing" or "Keyboard down". Neither the user nor the developer can see the keyboard-up layout
  while arranging.

### 4. The miniature is too small to tap, and the build's list of everything on the screen has no replacement
- [R] Measured hit areas (DOM): a 1×1 dock item is 17.9×21.2 px at 0.7 (≈20×24 dp) and 11.2×13.3 px
  at 0.44 (≈12×15 dp). In the Dock editor at 12 across it is 24.5×36 px (≈27×40 dp). The resize
  handle is 16×16 px (≈18 dp) and appears only on the selected item. All are below 48 dp.
- [R] The wallpaper is almost untappable in the miniature. A 3 px sweep of the frame hit
  `wallpaper` in 194 of ~8,700 samples on Home and 123 on Workspace: only the slivers that no
  other surface covers. 250 and 781 samples hit nothing (20c.png). The clock and weather widgets
  open Global (964 samples), which is not what a user expects from tapping the clock.
- [C] The build's breadcrumb chip opens "On this screen": every surface, row and item by name,
  plus a Search field. In the prototype the crumb is plain text (line 637). The strip reaches 7
  surfaces, but rows and items outside the Dock editor can only be reached by tapping them in the
  miniature.
- [R] Text in the miniature: status pills are 8 px × 0.7 ≈ 6 dp, terminal text
  12 × 0.78 × 0.7 ≈ 7 dp, app labels ≈ 6.6 dp. At 0.44 the terminal is unreadable (43-tall.png).
  The miniature is fine as a picture of the change but not as a place to read values.
- [R] The sheet's first screen shows two controls. Dock › Appearance shows only Opacity and Blur;
  Form and Reflection are below the fold (00-start.png). Raising the sheet buys about 140 px and
  shrinks the miniature to 0.44.

### 5. Look and own values behave against the glossary; size notation contradicts itself
- [R] After detaching the Dock's Opacity (filled ring), picking Frosted on Global opened no dialog.
  The Dock kept 10 % against Frosted's 42 %, and the ring stayed filled (40-own-look.png log). The
  GLOSSARY's tiling-desktop decision says: "Picking any Look puts every surface on it, asking first
  if one holds an own value."
- [R/C] Workspaces reel: the board tag and the info panel say "2 × 1" (columns × rows, like the
  shelf's "1 × 1 to 2 × 2"). The reel's own card selects "1 × 2" with the hint "Rows × columns"
  (03-arrange-ws.png against 05-reel-card.png; line 522).
- [R] A long breadcrumb pushes Done off the phone. With "Workspace › Dock › Navigation mode", Done's
  right edge sits at 446 px against the phone's inner edge at 435 (20c.png log; visible clipped in
  05-reel-card.png). `.crumb` has no `min-width:0`, so it never ellipsizes enough. With a larger
  font scale this gets worse.

### 6. Other defects that would mislead a judgement (each verified)
- [C] Depth effects on the Photo tab is always disabled, with "Choose a photo wallpaper to use
  this.", even while a photo tile (Wave) is selected (line 510).
- [C] Adaptive legibility, Unfocused dim, Rail side in landscape, Frame rate and Also set as phone
  wallpaper change nothing in the miniature (no reads of `c.adaptive`, `c.unfocusedDim`, `c.rail`).
  Unfocused dim also cannot show, because the miniature draws one window while the Windows bar
  claims three.
- [C/R] Theme changes only the sheet's colours. The editor's top bar, strip and scene buttons are
  hard-coded dark, System renders the same as Light, and the miniature ignores the theme
  (42-dark-palette.png).
- [C] With Status at Top, the status bar wears the Dock's own Opacity and Blur
  (`glass('dock', 12)`, line 430), so it is not following Global as a surface of its own.
- [C] The Done badge counts state keys, not changes. Any number of item moves count as 1
  (`hDock` is one JSON key), while detaching a ring counts the Follow flag on its own.
- [C] Refusals are inconsistent. The Cells across slider refuses an impossible value silently and
  snaps back (line 793); the same change through the stepper says "No room for that".
- [C] Parallax (renamed from Drift, decided) runs a continuous 14 s CSS sway in the miniature. The
  GLOSSARY's Parallax is panning with the page slide, and AGENTS.md rules out continuously
  repainting animations. The miniature shows a behaviour the product should not have.
- [R] The Dock editor board ignores Row height (fixed 40 px) and Form (always a rounded card), so it
  is not "the Dock at full size" as the guide panel says.
- [R] From an item card there is no button into the Dock editor; Back to Dock first.

---

## Q1. The Dock editor as an interaction

| Operation | Discoverable? | Safe? | What breaks |
|---|---|---|---|
| Move | Hint text in the info panel until something is selected, then it is gone [R] | No lift step; any touch drags (finding 1) | Item and outline under the thumb; 27 dp cells at 12 across |
| Resize | Corner handle only on the selected item, 18 dp [R] | Refused moves snap back with a toast | At 1×1 / 12 across the handle and "1 × 1" tag cover most of the item; the tag is clipped to "× 1" (02-arrange-12.png) |
| Add | Shelf, tap or drag; footprint drawn to scale [R] | Tap adds at the first free cell, which may sit in a row the current keyboard state hides [C] | On a full dock (Terminal: 10 of 10) every enabled tile only toasts "No room" [R]; no hint to add a row first |
| Remove | Trash in the info panel; drag off [R] | Drag off fails as described in finding 2; toast has no Undo | Status re-add invisible |
| Rows | Row numbers, amber when not Always [R] | — | Only "Shows" is editable; On every page, Remove row and Add page are missing |
| Undo | Top bar only [C] | Works across moves and removes [C] | No Undo on the "removed" toast |

Missing compared with the build's Dock, item and row cards (inventory.md):
- "Show the Dock while typing" on Home.
- Linux apps' own layout ("Linux apps follows Terminal…").
- Row Remove, On every page and Add page.
- Status Replace.
- The Place item on the Terminal layout (absent from `KIND`; the reel may replace it, so this
  needs deciding).
- Tap, Swipe up, Label and Height on action items: these exist only in the sheet's item card, not
  in the Dock editor's info panel, so the user leaves the editor to finish an item.
- The Dock "+" menu (App drawer, Search, Extra keys, Macro, Custom) is a stub that duplicates the
  shelf under different names ("App drawer" against "Drawer").

## Q2. Miniature and sheet at phone size
- See finding 4 for the measurements.
- [J] Tap-to-select works at 0.7 for wide items (Status, Pinned apps, the window) and fails for 1×1
  dock items, the wallpaper and rows. It cannot work at all at 0.44.
- [J] The only route that does not depend on the miniature is the strip, which stops at surfaces.
  A per-surface list of rows and items, or the build's "On this screen", is what makes small items
  reachable.
- [R] Nothing covers the miniature; the sheet sits below it. What gets hidden is the sheet's own
  content: 2-3 controls per screen.
- [R] The Dock editor replaces the miniature with the board, so the dock is not seen in context
  (page, keyboard, Docked or Floating) while it is being arranged.
- [J] The command palette stand-in overlays the lower Home grid in the miniature (42-dark-palette.png).

## Q3. Information architecture: where each control lives

| Control | In the build | In the prototype |
|---|---|---|
| Everything on this screen, with search | Breadcrumb chip menu | **missing** (crumb is plain text) |
| Add (Widgets / Dock / Apps / Pages) | Top bar sheet | Top bar menu (stub) |
| Add to the Dock | Dock card + popup | Dock header + (stub) **and** Dock editor shelf: two lists, different names |
| Show the Dock while typing | Dock card header toggle | Workspace scene button only; **missing on Home** |
| Linux apps' own buttons | Workspace Dock card note | **missing** |
| Opacity / Blur with ring | Dock, Keyboard, Workspace cards | Same, under Appearance / Window tabs |
| Cells across | Dock card slider | Dock › Layout slider **and** Dock editor stepper (duplicate; slider refuses silently) |
| Rows / + Add row | Dock card stepper, "+ Add row" in frame | Dock › Layout stepper **and** Dock editor stepper |
| Row height | Dock card | Dock › Layout (board ignores it) |
| Form | Dock card | Dock › **Appearance**; Keyboard's Form is under **Layout** (inconsistent) |
| Status In the dock / Top / Hidden | Dock card | Status › Position |
| Reset this layout, Copy as terl.conf | Dock card | Dock › Layout |
| Row Shows | Row card | Dock editor row number → info panel |
| Row On every page | Row card | **unreachable** (`rowControls` dead) |
| Row Remove, Add page | Row card | **missing** |
| Status Replace / Remove | Status card | **missing** (Position Hidden; trash in the Dock editor) |
| Status Width | Status card | Status card **and** board resize |
| Place / Marks / Readings, Shows | Status card | Status card (Processor renamed CPU) |
| Action Tap / Swipe up / Label / Height | Item card | Sheet item card only, not in the Dock editor |
| Pinned Width / Height / A–Z strip | Pinned card | Sheet item card |
| Place (Workspace item) | Row 1 item | **missing** from the shelf |
| Frame the picture | Wallpaper card | Wallpaper header (stub) |
| Shader Edit (pencil per example) | Shader tab | **missing** |
| Depth effects | Wallpaper | Photo tab, always disabled (finding 6) |
| Theme, Colours from wallpaper | Wallpaper card | Global › Colour |
| Also set as phone wallpaper | Wallpaper card | Wallpaper, every tab |
| Columns, Rows, A–Z letters | Home card | Home › Layout |
| Labels, Icon size, Monochrome | Home card | Home › Icons |
| Widget numerals Sans / Mono | Home card | **missing** |
| Icon pack | Global look | Home › Icons |
| Text size | Workspace Text tab **and** Global look | Global › Reading as "Display scaling", 80–130 (GLOSSARY Text size: 80–150) |
| Font size, Font, Cursor | Workspace Text tab | Workspace › Terminal (+ Blinking cursor) |
| Terminal colour schemes | Workspace Text tab | Global › Colour "Terminal colours" |
| Corners, Margin | Global look | Global › Shape "Corner radius", "Padding" |
| Window Gap | Workspace Window | "Padding": same word as Global's Padding, different thing |
| Contrast, Tint colour, All settings | Global look | Global › Reading / Colour |
| Keyboard style | Keyboard card | Keyboard › Appearance picker |
| Unsaved-changes dialog | Not reached: Back twice exits and keeps the change | Back with changes asks Save / Discard / Keep: a behaviour change to decide |
| New, no build equivalent | — | Depth, Shine, Reflection, Adaptive legibility, Apps per page, Frequent apps in dock, Rail side in landscape, Readings look |

Labels that do not say what the user gets (AGENTS.md "User-facing text"):
- **Depth**, **Shine**, **Reflection**: what changes on screen?
- **Adaptive legibility** names a mechanism and changes nothing in the miniature.
- **Display scaling** reads as Android's display size but is Text size, and it also scales the
  terminal font.
- **Rail side in landscape**: "rail" is jargon.
- **Readings look: Lines | Glyphs**.
- **Place / Marks / Readings** chips with no description.
- **Apps per page** under Dock (which pages?).
- **Keyboard style: Follows the Look**.
- **Copy as terl.conf** and the hint "Paste any icon from nerdfonts.com/cheat-sheet": a file name
  and a URL as copy, carried over from the build.
- "Terminal" means three things: the Dock editor's segment ("Home | Terminal") and the subtitle
  "Terminal layout" for the Workspace page, the Workspace card's tab, and the app.

## Q4. States the prototype does not show that the native build must handle
- **Keyboard up on Home**: no scene for it, so Typing rows on Home are never seen (finding 3).
  With the keyboard up on Workspace, rows are shown, but a multi-row item with a hidden first row
  vanishes.
- **Docked vs Floating**: the miniature handles Docked (radius 0, flush on a Docked keyboard). The
  Dock editor board always draws a Floating card. A Floating keyboard together with a Docked dock,
  and the nav strip mirroring, are not shown.
- **Inherited vs own**: rings exist only for Opacity and Blur (matches the own-value set). Picking
  a Look does not ask or clear (finding 5). The miniature never shows which surfaces hold an own
  value.
- **Themes and scheme**: Theme affects only the sheet. Dark, Black and Material You (Colours from
  wallpaper) are not reflected in the miniature or the editor chrome; `isSchemeChromeActive` has
  no stand-in.
- **Font scale and density**: everything is fixed px with `white-space:nowrap`. Places that will
  break at 1.3× font scale:
  - strip labels (58 px buttons, "Workspace", "Wallpaper")
  - segmented buttons with ellipsis ("Keyboard down" in the three-way Shows)
  - the header crumb, which already clips Done (finding 5)
  - shelf size captions at 8 px
- **One pane and many**: the Windows bar shows three windows, but the miniature draws one, so
  Unfocused dim, small-pane radius clamping and Padding between windows cannot be judged.
- **Reverse states**:
  - Status removed and re-added: broken (finding 2).
  - A row hidden in every state: the dock shows "No row shows in this state", with the way back
    only through the Dock editor.
  - A full dock: no path offered except adding a row.
  - Hiding Status at Top, then dock-only.
- **System IME**: the Label field and the Rim hex field need the system keyboard. The prototype
  shows neither the IME nor where the sheet goes with it up, nor whether the miniature survives.
  Native must route these through `onSystemImeRequested()`.
- **Landscape** (Rail side) and **Linux windows' own dock layout**: not shown.

## Q5. Defects in the prototype (summary of the verified ones)
1. Status added from the shelf while Position is Hidden: stored but invisible. [R]
2. Drag-off removal grows a phantom row and needs ~60 px; sideways never removes. [R]
3. The miniature accepts drags that move items, with no outline. [R]
4. A multi-row item whose first row is hidden is not drawn. [R]
5. The row card (On every page) is unreachable. [C]
6. Home cannot show the keyboard-up state. [R]
7. Reel size notation is reversed against the board and shelf. [R]
8. Picking a Look keeps own values without asking. [R]
9. A long crumb pushes Done off screen. [R]
10. The Depth effects hint contradicts the selected photo. [C]
11. Several controls are inert (Adaptive legibility, Unfocused dim, Rail, Theme in the miniature). [C]
12. A Top status bar uses the Dock's own glass. [C]
13. The badge counts keys, not changes. [C]
14. Parallax is drawn as a continuous animation. [C]

## Q6. The Windows bar beside the reel (rendered: m4.png)
- **Tabs reads best.** It is the only style that differs in kind from the reel. The reel already
  says "which Workspace" with a glyph and a number. The Windows bar needs to say "which window",
  and the focused window's name ("zsh") does that at a glance.
- **Glyphs** puts a `>_` in a wide, otherwise empty focused pill right next to the reel's
  rounded-square `>1`. The two read as one control, the more so because in the GLOSSARY's Marks
  that rounded square with a number is a Terminal window. The focused segment also stretches
  (`flex:1 1 auto`) with nothing to fill it.
- **Pips** reads as a page indicator. It drops which window is which, and leaves a 4 px-tall tap
  target per window inside a 4-cell slab of empty glass. The attention dot floats above the pip
  rather than on it.
- **One concrete improvement for Tabs**: drop the shell glyph from the focused tab and show only
  the name ("zsh"), keeping glyphs for the unfocused windows and for Linux apps (whose icon tells
  them apart). The chevron-in-a-frame then belongs only to the reel, and the focused tab gains
  room for a longer name.

## Not verified
- Real touch behaviour: all drags were synthetic PointerEvents, with no scroll or fling on a touch
  device.
- Font scale: the file is fixed px, so overflow at 1.3× is predicted from widths, not rendered.
- The build's own behaviour beyond inventory.md and the three shots I opened (11, 70, 22).
