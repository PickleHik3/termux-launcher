# Glossary: The Dock

What the words mean. How the Dock works is in [its architecture page](../architecture/dock.md), how to use it in
[the guide](../en/Dock.md). Terms are alphabetical. `_Avoid_` lines list the words not to use for a term.

**App deck**:
The glass plate in the **Dock** that the pinned apps stand on, with their reflections; on screen the item is called
Apps. Code: `AppDeckLayout`, `DeckDrawer`.
_Avoid_: dock, apps row, tray

**App page**:
One screenful of the **app deck**'s apps, turned by a sideways swipe on them and marked by the **page line**.
_Avoid_: dock page, Home page (a different thing)

**Assistant's cursor** (ADR 0099):
The Assistant's sign everywhere: a terminal's cursor that turns while it works, a "!" when it needs the user, a check, a
cross. Code: `CursorSign`, `CursorView`.
_Avoid_: face, bot, spinner

**Assistant's line** (ADR 0099):
The one line on top of a Dock's rows, in any place but the Assistant's page, while a chat works, asks or has ended
unseen. It stays away where the **Assistant's widget** says the same. Code: `PlaceLine`, `AssistantDockLine`.
_Avoid_: job card, pill, banner

**Assistant's text field** (ADR 0079):
The first line of the Assistant's Dock: a view its page lends the Dock, never an item of the layout. It shows one
thing at a time: the words, the job or a question. Code: `AssistantComposer`, `PageDock`, `FreeField`.
_Avoid_: message box, composer, input pill

**Assistant's widget** (ADR 0051, 0099):
The Dock item that shows what the Assistant is doing in all its chats, and more of it the larger it is made. Saved as
`assistant:status`. Code: `DockAssistant`, `AssistantStatus`.
_Avoid_: AI button, status dot

**Button hint** (setting `gestures.dock_hints`):
The card a held **Dock button** raises over itself: its name, what it does, and for some small pictures of it. Only the
launcher's own buttons have one; keys, typed text and apps do not. Code: `DockHintCard`, `DockHold`.
_Avoid_: tooltip, hint card (the first Home's)

**Button names** (setting `dock.button_names`):
The small name under each of the Dock's icon buttons.
_Avoid_: labels (a button's **Label** replaces its icon)

**Control bar**:
The code's name for the **Dock** (`controlbar/`, `ControlBarView`). On screen and in the docs it is always the Dock.
_Avoid_: status bar, taskbar, waybar

**Divider** (ADR 0051):
A short line between two items of a **Dock layout**'s row. It takes no room of its own. Code: `DockDivider`.
_Avoid_: separator, pane divider (the border between two panes is another thing)

**Dock** (ADR 0038):
The launcher's one bar: at the bottom of every place, Home included, or down one side in landscape. It rides on the
keyboard when that is up. The code calls it the **control bar**.
_Avoid_: taskbar, nav bar, hotseat

**Dock button** (ADR 0051):
An item of a **Dock layout** that does one thing on a tap: sends a key, arms a modifier, types text, runs a launcher
action, opens an app or opens the text field. This is what an extra key was.
_Avoid_: extra key, Dock item, tool (the action kind only), tile, macro (say a Text button)

**Dock chat** (ADR 0099):
The Assistant's chat open inside the Dock's glass, in the place of its rows. It is the page's one view, lent to the Dock.
Code: `AssistantDockChat`.
_Avoid_: overlay, sheet, mini chat

**Dock cue** (ADR 0051):
The short moving picture a mode's button plays in place of its icon the first time the mode is turned on or off.
Settings › System › Tips brings them back. Code: `DockCues`, `DockCue`.
_Avoid_: animated icon (the icon at rest is still)

**Dock editor** (retired 2026-12-05, ADR 0052):
The old screen for arranging the Dock, and still the name in some code and older specs. Say **Edit Dock**.

**Dock folder**:
A folder among the **app deck**'s pinned apps. Closed, it shows its first three apps fanned out, with no plate and no
name. Code: `DeckFolderTile`, `PinnedFolderItem`.
_Avoid_: group (a **Group** is a plate under Dock items), stack, tray

**Dock layout** (ADR 0051, 0079):
One of the Dock's four arrangements, each the user's own: Home, Terminal, Linux apps (on screen **Display**) and the
Assistant's. What is in front decides which one shows. Code: `DockLayout`, `DockLayoutKind`.
_Avoid_: Home layout, profile, mode, key set, target

**Dock size in landscape** (`bar.rail_size`):
How big the side Dock is, one size for all four layouts. **Icon size** is the upright Dock's. Code: `RailSize`.
_Avoid_: rail scale, landscape icon size

**Folded tabs**, or **capsules** (#487):
The row of glass capsules above the Dock, one for each **pane**, while Fold panes into tabs shows a **Workspace** one
pane at a time. Code: `KeyboardFold`, `FoldTabs`, `FoldTabRow`.
_Avoid_: chips, tab group (panes sharing one tile), tab strip, minimised

**Frequent apps**:
The apps opened most, as many as fit: a Dock item of its own, or the last page of the Apps item. Saved as `frequent` and
`apps:frequent`. Code: `FrequentApps`, `FrequentDeck`.
_Avoid_: recent apps, most used row, suggestions

**Group** (ADR 0051):
A plate under neighbouring items of a **Dock layout**. What stands on it belongs to it and moves with it. Code:
`DockGroup`.
_Avoid_: pill (the old one-row drawing; also the dictation pill and the Home pill), cluster

**Icon size** (`bar.app_icon_size`):
How big the Apps item's icons are on the upright Dock. At the slider's end they go on filling the Dock as apps come and
go. Code: `AppDeckLayout.largestIconDp`, `DockIconSteps`.
_Avoid_: Rows of apps, two-row dock, double dock

**Kept down** (retired 2026-12-03):
An old lock: a keyboard put away by hand stayed away. Now a tap on a terminal brings it back. Code: `KeyboardOwner`.
_Avoid_: hold (that is the system-IME Hold), locked, dismissed

**Keyboard handle**:
The short line at the top centre of the launcher keyboard's glass. A tap hides the keyboard, a drag moves it. Code:
`KeyboardHandle`, `KeyboardGrip`.
_Avoid_: keyboard pill (the retired pill above the keyboard), grabber (the Terminal's), pill (alone)

**Keyboard mark**:
The small keyboard with an arrow up, drawn on the **peek card**. Code: `KeyboardMark`.
_Avoid_: dash, pill, keyboard icon (the Dock button's)

**Navigation item**:
The Dock's button for **navigation mode**, drawn as four arrows or as one line. It leans the way the user is heading.
_Avoid_: joystick, d-pad, four-arrow widget

**Page line**:
The bottom border of the Apps item, lit along the stretch that stands for the **app page** in front. Code:
`PageLineLight`.
_Avoid_: page dots, rail, page indicator

**Peek card**:
The strip of the keyboard's glass that shows at the bottom of a **Workspace** while the keyboard is down. A tap or a pull
up brings the keyboard back. Code: `KeyboardPeekView`.
_Avoid_: keyboard pill, drawer, tab

**Quick reply**:
The card with an app's newest conversation and a reply field, opened by a swipe up on a pinned app that shows a
notification dot. Code: `QuickReplyView`.
_Avoid_: reply popup, notification card (the held icon's slab)

**Reflection and Background** (ADR 0057):
Two switches on the Apps item's card, kept for each **Dock layout**: the mirrored icon under each app, and the glass
plate behind them. Background is saved as `outline`, its older name.
_Avoid_: Dock design, Reflection slider

**Side Dock that scrolls** (ADR 0051):
What a side Dock does when a keyboard leaves it too short for its buttons. Code: `RailScroll`.
_Avoid_: overflow, rail paging

**Status item** (ADR 0051):
A Dock item that shows something: the Place chip, the Window marks, CPU, Memory, GPU, Battery, Weather, Notifications,
Text size, Clock or Now playing. The Dock never shows the same one twice. Code: `DockBlock`, `StatusItems`.
_Avoid_: status block, status piece, reading slot (the older cluster)

**Status look** (retired 2026-12-12):
The old choice between two drawings of the status items, Classic and Minimal. Only Classic's is left.
_Avoid_: status style, readings look, Calm, Expressive, Minimal (as a look of the status items)

**Status popover** (#494):
The card a tap on a reading opens, with a tab for each reading. Code: `ReadingCardView`, `StatusPopoverPage`.
_Avoid_: telemetry popover, reading card, stats card

**Swipe on the Dock to move** (setting `gestures.dock_swipe`, ADR 0073):
A swipe on the Dock, its **top row** or a pane's title bar moves the screen to the next place, window or Home page. Swipe
direction is Natural (the screen follows the finger) or Directional (one pane, the way the finger went). Code:
`DockSwipePolicy`.

**Top row** (ADR 0051):
The row of a **Dock layout** that stands at the top of the screen, under Android's status bar, one to three lines tall.
Each line is a row of the **top bar** to the user. Code: `DockRow.Show.TOP`, `TopSpot`.
_Avoid_: status bar (Android's own bar), status row
