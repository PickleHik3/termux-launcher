# Glossary: Edit mode

What the words mean. Why there is one edit mode is in [ADR 0052](../adr/0052-one-edit-mode.md) and
[0053](../adr/0053-edit-mode-shows-a-miniature.md), how to use it in [the guide](../en/Edit_Mode.md). Terms are alphabetical. `_Avoid_` lines list the
words not to use for a term.

**Add sheet**:
The sheet that offers what can be added or put in a thing's place: widgets, apps, pages. Code: `AddTarget`, `AddItem`.
_Avoid_: widget picker (a view it uses), Add widget, picker

**Board**:
The Dock as **Edit Dock** shows it, at the bottom of the page. Code: `DockEditorStage`.
_Avoid_: grid, dashed rows, grip, corner bracket

**Card**:
What rises low on the screen when a **thing** is picked, with everything about it. Code: `ThingCard`.
_Avoid_: sheet (a card is not a sheet), panel, popover

**Catalogue**:
The one list of the buttons the **table** offers. A button that is not in it is not offered, but one already stored still runs. Code: `DockCatalogue`.
_Avoid_: picker list, action list, quick add

**Edit Dock**:
The one page where the Dock is arranged: the **board**, and over it the **table** or the picked thing's card. Code: `DockEditorController`.
_Avoid_: Layout tab, Arrange (both retired), Dock editor (retired), inventory screen

**Edit journal** (ADR 0052):
The one list of steps behind edit mode's Undo and Revert. Each step goes back to the part it came from: looks, widgets, the Dock, pages, the wallpaper.
Code: `EditSession`.
_Avoid_: history, undo stack (the domains keep their own)

**Edit mode** (ADR 0052):
The live desktop with every **thing** outlined, for changing how it looks and where it sits. Nothing in the desktop runs meanwhile, and every change
applies at once. Code: `EditModeController`.
_Avoid_: customise mode, widget editing (it is edit mode on a widget)

**Miniature** (ADR 0053):
The whole live desktop, drawn small at the top of **edit mode**. It is the real one under a transform, never a picture.
_Avoid_: preview, thumbnail, snapshot

**Number button**:
A Dock button with a number of its own: Go to pane, Go to Workspace, Send pane to Workspace.
_Avoid_: numbered action, index button

**Own-value link**:
The mark on a card's row that says whether it follows **Global** (a link) or has an **own value** (a broken link, which a tap mends).
_Avoid_: own-value dot (its look until 2026-12-23), marker (in copy)

**Pages view** (retired 2026-12-24):
Edit mode's old view of all pages. **Overview** does its work.
_Avoid_: Edit pages (retired in #360), page manager

**Quick add** (retired 2026-12-08):
The old short list for adding to the Dock. The **table** took its place.

**Status** (Dock item, retired 2026-12-09):
The old one-piece item with the place, the marks and the readings. There is a **status item** for each now.

**Strip**:
The row under the **miniature** that names what edit mode changes, from Global to Keyboard. A tap picks it.
_Avoid_: tabs (a card's own tab row), chips bar

**Sub-page**:
The **table** opened for one slot of a picked Dock button, its Tap or its Swipe up.
_Avoid_: picking sheet, action sheet, replace mode (the Add sheet's, which widgets keep)

**Table**:
The list in **Edit Dock** of everything the Dock can hold, in sections and with a search. Its buttons come from the **catalogue**.

**Thing** (ADR 0052):
Anything on the screen that edit mode can pick: the wallpaper, a widget, the Dock, a Dock row or button, the keyboard, a page. Code: `Thing`,
`ThingProvider`.
_Avoid_: element, surface (a thing's glass, not the thing), item (the Dock's cell)

**Workspaces capsule**:
The Dock's capsule with every Workspace by number, the one in front on a lit plate with its **window pips**. Code: `WorkspaceCapsule`.
_Avoid_: place badge, chip, Workspace pill, pip track

**Workspaces reel**:
The Dock's Workspaces item as a reel that turns under the finger. Code: `DockBlock.PLACE`.
_Avoid_: place chip (its old drawing), Place (as a name users see)
