# Glossary: Edit mode

Terms are alphabetical. `_Avoid_` lines list the words not to use for a term.

**Add sheet** (edit mode, ADR 0052):
The one sheet behind the bar's Add and every replace glyph, for widgets, Dock buttons and blocks,
apps and pages. It opens on what fits the selection; a replace keeps the place, size and row of what
it replaces. A tap places an item and a hold carries it to the place under the finger.
_Avoid_: widget picker (a view it uses), Add widget, picker

**Board** (edit mode, decided 2026-12-07):
The live **Dock** on the **Layout tab**, at its real size: one smooth surface with a dot in each free
cell and row numbers at its left edge (a tap selects the row). Items are tapped to select, held then
dragged to carry, sized by the corner handle; a tap on a free cell aims the **table** at it.
_Avoid_: grid, dashed rows

**Card** (edit mode, ADR 0052):
What rises low on the screen when a **thing** is selected, holding everything about it. In code a
`ThingCard`, built once per visit to a thing.
_Avoid_: sheet (a card is not a sheet), panel, popover

**Catalogue** (Dock, decided 2026-12-08):
The one list of the buttons the **table** offers (`DockCatalogue`): each states its id, its glyph,
its section and the value it carries, once. The table, its search, a placed button's face and its
form read it. A button the catalogue does not list is not offered; one already stored still runs.
_Avoid_: picker list, action list, quick add

**Edit journal** (ADR 0052):
The one list of steps behind edit mode's Undo and Revert, bounded at 50. Each step names the domain
it belongs to (looks, widgets, the Dock, pages, the wallpaper picture) and Undo hands it back to
that domain; Revert asks every domain that changed to take its changes back. Looks, widget and page
steps survive edit mode being rebuilt.
_Avoid_: history, undo stack (the domains keep their own)

**Edit mode** (ADR 0052):
The live desktop with every **thing** outlined, for changing how it looks and where it sits. One
edit mode covers what were four: surface cards, widget editing, the **Dock editor** and the
wallpaper picker. Its rule is **tap the thing**: a tap selects the smallest thing under the finger
and raises its **card** low on the screen, in thumb reach; a drag moves it; its handles size it; a
hold on a second thing adds it to the selection; a tap on empty space clears it. The stack still
moves while editing: a swipe on empty space turns a page.
One bar, always the same: Add, the selection, Undo, Revert, Done. The selection names the path
(`Dock > Esc`); a tap on a parent's name selects the parent, and a tap on the selection opens a list
of everything, on this screen and then everywhere (Global, Workspace, Home...), with search. Add
opens the **Add sheet**. Pinching in shows the **pages view**.
Every change applies at once and goes into one **edit journal**: Undo steps back one change and
Revert drops everything since edit mode opened. One slider drag is one step, and so are a Revert, a
Look pick, a page move and a newly picked wallpaper picture. A setting changed from outside
(terl.conf, launcherctl, the Assistant) after the session last changed it stays as the outside set
it: Undo and Revert leave it alone. A card whose thing is hidden brings it up while the card is open.
Doors, each opening on the thing it came from: holding empty Home (Edit, Add widget, Wallpaper | Float
terminal, Settings; Add widget opens the widget picker straight over Home and Float terminal opens a
**Float** on the Home page held), a widget long press, Settings > Dock layout, the Edit button in **Overview**, and
search. (The leader+comma door once named here has no binding in the code.)
Cards, by thing. The cards named Global, Wallpaper, Home, Workspace, Dock and Keyboard (#482,
2026-12-01) stay. The Global card holds the Look,
Corners, Tint colour, the icon pack and text size. The Keyboard card holds Opacity, Blur, Height and
the extra-keys row; the launcher keyboard has one docked form (floating and split retire). The Workspace
card has Global's sections (2026-12-16): Look (Opacity, Blur, Border colour, Wallpaper tint, Dim other
windows), Shape (Corner radius, which follows **Global** until moved, Padding between panes, Title
bar position, where the Workspaces stand), Terminal (font, size, cursor and effects, for every
terminal) and Display (the Display's scale, touch and keyboard).
The Wallpaper card holds the picker itself (Photo, Video and Shader, recent thumbnails, the Android
picker, a crop glyph for framing on the live screen), Wallpaper tint, Parallax and the **Depth effects**
switch (the theme and Colours from wallpaper are on the Global card's Colour tab). The live screen is the preview. A picked photo, video or shader,
and the Depth effects layers, show in the launcher at once and are kept only on Done (a tried video
plays from a staging copy until then); Back leaves and puts the old wallpaper back. Every other
change stays as soon as it is made.
The Dock card (the **control bar**, ADR 0038) holds Opacity, Blur, Cells across, Row height, Form
(Docked or Floating), the pages, the link and keyboard glyphs and Copy as terl.conf. A Dock row's
card holds when it shows and On every page; a drag on its left handle reorders it. A Dock button's
card holds Tap, Swipe up, Label and Hold, with a replace glyph and a bin; several held things get
Group in pill and Ungroup. A widget's card holds its own options, with replace and bin glyphs. The
status bar has no card of its own: its parts are **status items** on the Dock's Layout tab. Dropping a
widget or button where it cannot go shows the reason at the drop point.
In landscape the rail, Floats and **Overview** keep clear of the camera cutout, Automatic by default
with a Custom setting for a phone that reports its cutout wrongly.
Done and Back both leave, with nothing to confirm. Undo and Revert sit in the bar; its Done shows
how many changes were made since edit mode opened. While Opacity or Blur is dragged, a legibility
meter beside the slider shows the contrast measured on screen; below readable it turns amber and
offers Dim wallpaper as one tap. Nothing is blocked. There is no copying of one surface's look to
another; picking a shipped Look is the way back: it puts every surface on that Look, clearing their
own values, after asking first if any surface holds one. Every edit surface takes its look from one
helper (glass from the sheets' kind for the bar, cards and sheets, the **Physical surface** for
chips and pills), so it follows the theme and the scheme chrome.
_Avoid_: customise mode, widget editing (it is edit mode on a widget)

**Layout tab** (edit mode, decided 2026-12-08, spec `dock-editor-polish-2026-12-08.md`):
The second tab of the **Dock**'s card (Appearance | Layout), and the one place the Dock is laid out:
the **board** takes the **miniature**'s place with the **strip** still under it, a head on the dark
ground over it switches Home | Terminal (and links Terminal's layout to Linux apps'), and the sheet
holds the folded Grid row (Cells, Rows, Row height) and the **table**, or, while an item is picked,
that item's card alone (decided 2026-12-16): its rows grouped (Size; the Pinned apps' Apps), with
Replace, Remove and Close in its head. Close or Back lets the item go and the table stands again.
Every door into Dock editing opens it: Settings › Dock layout, the setup wizard, the "extra keys
moved" card, the Home pill's Edit keys, `extrakeys.edit`, and a tap on a Dock item. Back lets go of
a selected item; with nothing selected it leaves edit mode. While an item is carried a bin stands in
the bar's place.
_Avoid_: Arrange (retired 2026-12-08: the pose and its word), Dock editor (retired), inventory screen

**Miniature** (edit mode, decided 2026-12-07):
The whole live desktop drawn small at the top of **edit mode**, under the bar, with rounded corners:
the shell under a view transform, never a picture. A tap selects the surface under the finger.
_Avoid_: preview, thumbnail, snapshot

**Number button** (Dock, decided 2026-12-08):
Go to pane, Go to Workspace or Send pane to Workspace: one tile in the **table** that offers the
next number the layout does not hold, 1 to 15. The placed button shows its number, and its form
steps it.
_Avoid_: numbered action, index button

**Own-value dot**:
The mark of an **own value** on a card row: a hollow ring while the row follows **Global**, a
filled dot when the value is the surface's own; a tap on the dot offers Follow Global.

**Pages view** (edit mode, ADR 0052):
What pinching in shows inside **edit mode**: the stack of Home pages and **Workspaces** over its one
wallpaper. Drag a page to reorder, tap + to add, tap a page to go in, hold for its kind, name and
delete. Moving and adding a page are Undo steps. **Overview** keeps going to a page or session.
_Avoid_: Edit pages (retired in #360), page manager

**Quick add** (retired 2026-12-08):
The short list for adding to the **Dock**, with its Extra keys and Custom pages. The **table** took
its place; nothing shows it any more.

**Status** (Dock item, decided 2026-12-07, retired 2026-12-09):
The one-piece Dock item that held the place chip, the marks and the readings. Replaced by one
**status item** per part; a layout saved with it reads as those items in the same cells.

**Strip** (edit mode, decided 2026-12-07):
The one row under the **miniature** naming the seven things edit mode changes: Global, Wallpaper,
Home, Workspace, Dock, Status, Keyboard. A tap selects that thing; it scrolls sideways where it does
not fit. It stays on the Dock's **Layout tab**.
_Avoid_: tabs (a card's own tab row), chips bar

**Sub-page** (edit mode, decided 2026-12-08):
Replace, Tap or Swipe up for the selected Dock item: the **table** in the same sheet under the
editor's back arrow. A tile fills the item's place or slot and the sub-page closes; the arrow or
Back closes it and changes nothing.
_Avoid_: picking sheet, action sheet, replace mode (the Add sheet's, which widgets keep)

**Table** (edit mode, decided 2026-12-08; the shelf of 2026-12-07):
The sheet of the **Layout tab** while nothing on the **board** is selected: everything the Dock can
hold, as tiles in four fixed columns under a search bar. Its sections are Status and widgets (the
blocks), Launcher, Windows and panes, Terminal, Extra keys and Macros, one chip each; one section's
tiles show at a time and the chosen one is kept (decided 2026-12-16; folding headings retired). A
search spans every section, a heading over each one's matches. Launcher's first tile is **App…**:
any app of the drawer's index (Android, Linux or the launcher's own) as one button. A tap places a tile at the aimed cell or the first free place, where it flashes
once and is not selected; a hold then drag carries it onto the board. The one place Dock items are
added: the **Add sheet** has no Dock section. Its buttons come from the **catalogue**.
_Avoid_: shelf, palette, add menu, quick add

**Thing** (edit mode, ADR 0052):
Anything on the screen that edit mode can select: the wallpaper, a widget, the
**Dock**, a Dock row, a Dock button, the keyboard, a page, the **widget behind the subject**. A thing has a
parent (a Dock button's is the Dock), and a tap goes to the smallest thing under the finger. In
code a `Thing` with an id from `ThingIds`, served by a `ThingProvider`.
_Avoid_: element, surface (a thing's glass, not the thing), item (the Dock's cell)

**Workspaces capsule** (decided and built 2026-12-02, spec
`project-docs/active/terl-tiling-rework-2026-12-02.md` decision 6):
The **Dock**'s first capsule on a Workspace: every Workspace that exists, in number order. The one
in front stands expanded on a lit glass plate: its number, then its **window pips**. Every other
Workspace is its number alone, with a state mark when any of its windows wears one; a tap goes
there. A tap on the front's number opens the **Switcher**, a hold its menu. Its corners are
concentric with the bar's (the bar's radius less the room between them), and the plate's with the
capsule's. Numbers furthest from the front drop out first when the row is short. There is no pip
row of its own. Code: `WorkspaceCapsule` (pure), `WorkspaceCapsuleDrawer` in
`com.termux.app.controlbar`.
_Avoid_: place badge, chip, Workspace pill, pip track

**Workspaces reel** (Dock item, decided 2026-12-07):
The **Dock**'s Workspaces item (the model's Place block): the places as stations on a reel, the one
in front lit; drag along it to go to another Workspace. Sizes 1 × 1, 1 × 2, 2 × 1. Named Workspaces
on its card, its shelf tile and the Status pieces.
_Avoid_: place chip (its old drawing), Place (as a name users see)
