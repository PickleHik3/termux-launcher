# Glossary: Edit mode

Terms are alphabetical. `_Avoid_` lines list the words not to use for a term.

**Add sheet** (edit mode, ADR 0052):
The one sheet behind every add and replace glyph (the bar has no Add since 2026-12-12), for widgets,
Dock buttons and blocks, apps and pages. It opens on what fits the selection; a replace keeps the
place, size and row of what it replaces. A tap places an item and a hold carries it to the place under
the finger.
_Avoid_: widget picker (a view it uses), Add widget, picker

**Board** (edit mode, decided 2026-12-07, redrawn 2026-12-22):
The **Dock** as **Edit Dock** shows it, at the bottom of the page, with its top bar just over it.
Each item stands on a quiet plate. A drag picks an item up at once; a tap picks it for its **card**,
and bars at its sides and top edge size it. A **new-row place** (a dashed outline with a plus) stands
over, between and under the rows while the Dock has room for one: a drop on it, or a tap with something
picked, moves that thing into a row there. Rows of both
keyboard states stand together, those shown only while typing with a small keyboard at their side.
_Avoid_: grid, dashed rows, grip, corner bracket

**Card** (edit mode, ADR 0052):
What rises low on the screen when a **thing** is selected, holding everything about it. In code a
`ThingCard`, built once per visit to a thing.
_Avoid_: sheet (a card is not a sheet), panel, popover

**Catalogue** (Dock, decided 2026-12-08):
The one list of the buttons the **table** offers (`DockCatalogue`): each states its id, its glyph,
its section and the value it carries, once. The table, its search, a placed button's face and its
form read it. A button the catalogue does not list is not offered; one already stored still runs.
_Avoid_: picker list, action list, quick add

**Edit Dock** (edit mode, 2026-12-22; the Dock card's Layout tab until then):
The one page where the Dock is laid out, opened by the Edit Dock row of the **Dock**'s card, Settings ›
Dock layout, the "extra keys moved" card, `extrakeys.edit` and a tap on a Dock item. The bar holds
Back, Home | Terminal | Display, Undo and Done. The **board** stands at the bottom, and the sheet
over it holds the **table** or, while something is picked, that thing's card alone: an item's (its
options, Group with, Divider, its row), a group's (its items, Ungroup) or a row's (when it shows, its
pages). Back goes to the card it was opened from, then to the table; Close, or a second tap on what is
picked, goes to the table at once. The whole sheet is the bin while an item is carried. On Display,
"Same as Terminal" shares Terminal's layout, and the table goes while it is on.
_Avoid_: Layout tab, Arrange (both retired), Dock editor (retired), inventory screen

**Edit journal** (ADR 0052):
The one list of steps behind edit mode's Undo and Revert, bounded at 50. Each step names the domain it
belongs to (looks, widgets, the Dock, pages, the wallpaper picture) and Undo hands it back to that
domain; Revert asks every domain that changed to take its changes back, as one more step. Looks, widget
and page steps survive edit mode being rebuilt.
_Avoid_: history, undo stack (the domains keep their own)

**Edit mode** (ADR 0052):
The live desktop with every **thing** outlined, for changing how it looks and where it sits. One
edit mode covers what were four: surface cards, widget editing, the **Dock editor** and the
wallpaper picker. Its rule is **tap the thing**: a tap selects the smallest thing under the finger
and raises its **card** low on the screen, in thumb reach; a drag moves it; its handles size it; a
hold on a second thing adds it to the selection. Nothing in the desktop runs while editing (see
**Miniature**): the buttons beside it change the page. A tap on the lit one steps to the next Home page
or Workspace, and its dots say which is shown. **Overview** adds, moves, renames and removes them.
One bar, always the same: Back, the selection, Undo, Revert, Done. The selection names the path
(`Dock > Esc`); a tap on a parent's name selects the parent, and a tap on the selection opens a list
of everything, on this screen and then everywhere (Global, Workspace, Home...), with search.
Every change applies at once and goes into one **edit journal**: Undo steps back one change and
Revert drops everything since edit mode opened, itself a step Undo takes back. One slider drag is one
step, and so are a Revert, a Look pick, an added page and a newly picked wallpaper picture. A setting changed from outside
(terl.conf, launcherctl, the Assistant) after the session last changed it stays as the outside set
it: Undo and Revert leave it alone. A card whose thing is hidden brings it up while the card is open.
Doors, each opening on the thing it came from: holding empty Home (Edit, Add widget, Wallpaper | Float
terminal, Settings; Add widget opens the widget picker straight over Home and Float terminal opens a
**Float** on the Home page held), a widget long press, Settings > Dock layout, the Edit button in
**Overview**, leader+comma and search.
Cards, by thing. The cards named Global, Wallpaper, Home, Workspace, Dock and Keyboard (#482,
2026-12-01) stay; none shows its name on itself, the lit entry in the strip does. The Global card holds
the Look, Corners, Tint colour, the icon pack and text size. The Keyboard card holds Layout (Form,
Height, the keys' spacing and corners) and Appearance (Opacity, Blur, Keyboard style); while it and the
Dock are one docked sheet, Appearance is the Dock's too and both are ringed. The Workspace
card has Global's sections (2026-12-16): Look (Opacity, Blur, Border colour, Wallpaper tint, Dim other
panes, and the screen effect over every pane), Shape (Frame a single terminal, Frame a single Display,
Corner radius, which follows **Global** until moved, Gap between panes, Title bar position, where the
Workspaces stand), Terminal (font, size, cursor and its trail, for every terminal) and Display (the
Display's scale, touch and keyboard). The Wallpaper card holds the picker itself (Photo, Video and
Shader, recent thumbnails, the Android picker, a crop glyph for framing on the live screen), Wallpaper
tint, Parallax and the **Depth effects** switch (the theme and Colours from wallpaper are on the Global
card's Colour tab). The live screen is the preview. A picked photo, video or shader, and the Depth
effects layers, show in the launcher at once and are kept only on Done (a tried video plays from a
staging copy until then); Back leaves and puts the old wallpaper back. Every other change stays as soon
as it is made. The Dock card (the **control bar**, ADR 0038) holds the Edit Dock row, Opacity, Blur,
Form, and Dock side and Dock size in landscape; what stands on the Dock is **Edit Dock**'s. A widget's
card holds its own options, with replace and bin glyphs. The status bar has no card of its own: its parts are **status
items**, placed on Edit Dock. Dropping a widget or button where it cannot go shows the reason at the
drop point. In landscape the rail, Floats and **Overview** keep clear of the camera cutout, Automatic
by default with a Custom setting for a phone that reports its cutout wrongly; the glass of a Docked
rail and keyboard and the frames of tiled panes go on under it to the screen's edge. Done and Back both leave,
with nothing to confirm. Undo and Revert sit in the bar; its Done shows how many changes were made
since edit mode opened. While Opacity or Blur is dragged, a legibility meter beside the slider shows
the contrast measured on screen; below readable it turns amber and offers Dim wallpaper as one tap.
Nothing is blocked. There is no copying of one surface's look to another; picking a shipped Look is the
way back: it puts every surface on that Look, clearing their own values, after asking first if any
surface holds one. Every edit surface takes its look from one helper (glass from the sheets' kind for
the bar, cards and sheets, the **Physical surface** for chips and pills), so it follows the theme and
the scheme chrome.
_Avoid_: customise mode, widget editing (it is edit mode on a widget)

**Miniature** (edit mode, decided 2026-12-07):
The whole live desktop drawn small at the top of **edit mode**, under the bar, with rounded corners:
the shell under a view transform, never a picture. A tap selects the surface under the finger, the
Dock too; widgets and handles are edit mode's own to drag. No other touch does anything and none
reaches the desktop (2026-12-24): no app opens, no button presses, nothing scrolls and no page turns.
Trackpad's pointer hides meanwhile and comes back on leaving.
_Avoid_: preview, thumbnail, snapshot

**Number button** (Dock, decided 2026-12-08):
Go to pane, Go to Workspace or Send pane to Workspace: one tile in the **table** that offers the
next number the layout does not hold, 1 to 15. The placed button shows its number, and its form
steps it.
_Avoid_: numbered action, index button

**Own-value link**:
The mark of an **own value** on a card row: a link while the row follows **Global**, a broken link
when the value is the surface's own; a tap on the broken link follows Global again.
_Avoid_: own-value dot (its look until 2026-12-23), marker (in copy)

**Pages view** (edit mode, retired 2026-12-24):
Pinching in showed the Home pages and **Workspaces** over the wallpaper, to reorder, add and remove.
**Overview** does all of that.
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
not fit. **Edit Dock** has no strip.
_Avoid_: tabs (a card's own tab row), chips bar

**Sub-page** (edit mode, decided 2026-12-08):
Tap or Swipe up of the picked Dock button: the **table** in the same sheet under the editor's back
arrow. A tile fills the slot and the sub-page closes; the arrow or Back closes it and changes nothing.
_Avoid_: picking sheet, action sheet, replace mode (the Add sheet's, which widgets keep)

**Table** (edit mode, decided 2026-12-08; the shelf of 2026-12-07):
The sheet of **Edit Dock** while nothing on the **board** is picked: everything the Dock can hold
under a search bar, one section at a time by its chip: Suggested, Widgets, Launcher, Windows, Terminal,
Keys and Macros. A widget stands there as it looks on the Dock, live, with its name; a button or key is
a tile. A search spans every section. Launcher's first tile is **App…**: any app of the drawer's index
(Android, Linux or the launcher's own) as one button. A tap places a tile at the first free place,
where it flashes once and is not picked; a hold then drag carries it onto the board. Reset this Dock
ends the list. The one place Dock items are added: the **Add sheet** has no Dock section. Its buttons
come from the **catalogue**.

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
