# Glossary: The Dock

Terms are alphabetical. `_Avoid_` lines list the words not to use for a term.

**App deck**:
The inset glass plane in the **control bar** on Home that holds the pinned apps, with their reflections on it.
An adaptive icon, an icon pack's too, is drawn there as a circle; one that comes as a picture (most icon packs', a Linux app's) keeps its own shape.
_Avoid_: dock, apps row, tray

**App page**:
One screenful of the **app deck**'s pinned apps; a sideways swipe on the deck flips app pages, shown by its **page line**, apart from the **Home page** in front.
_Avoid_: dock page, Home page (a different thing)

**Control bar** (the code's name for the **Dock**):
The launcher's one bar at the bottom of every place, Home included, riding on the keyboard when it
is up. It holds where you are (the Workspace number and a **mark** per window; slide along them to
change window, tap the place for **Overview**), the tools for what is in
front (on Home, the pinned apps), **navigation mode** and search. The pinned apps, the status
readings and the extra keys are all items in it; Android's own status bar stays at the top
and keeps the clock and notifications.
Two rows: where you are (the marks) on top, the tools (Home's pinned apps) below; one row while
typing, and always under the Terminal launcher mode. In landscape it is a rail down one side.
The word on screen and in the docs is **Dock** (ADR 0038's name was provisional until #482, decided
2026-12-01): edit mode's chip, card and outline label say Dock, and so does what a screen reader
calls the bar. The code keeps the older identifier (`controlbar/`, `ControlBarView`,
`TrmxSurface.CONTROL_BAR`, `terl_settings_heading_…`); a rename is a later cleanup.
_Avoid_: status bar, taskbar, waybar (but not Dock: that is the user-facing name)
_The Dock card's Form decides the bar's flushness. Docked runs it flush to the screen's sides and bottom, square at rest; Floating keeps Margin's air. Margin still sets the gap round the panes._
_Dock layouts (ADR 0051): the bar shows one of four **Dock layouts** the user arranges, and the extra keys are **Dock buttons** in them._
_App icons carry a notification dot (no count) here, on Home and in the drawer; holding a pinned icon shows its notifications above it, with quick reply where the app offers one. On phones with three-button navigation the bar sits above Android's buttons._

**Button hint** (decided 2026-12-22, setting `gestures.dock_hints`, on by default):
The card a held **Dock button** raises close over itself: its name and what it does (Edit Dock left it on 2026-12-29). It is there to
explain the launcher's own buttons, whose glyphs are new to people; a key, typed text or an app says what
it is and has none (developer, 2026-12-28). A held key acts at once, as in Termux: a modifier stays on, an
arrow repeats until the lift. Slid along the Dock, a held button lifts and the others part for it (ADR 0051,
2026-12-22), except a key whose hold is its own. With the setting off nothing has a card and nothing lifts. A hold
where nothing has one of its own (the Dock's and the top row's empty room, another Workspace's number,
Home's badge) opens **Overview**; gone on 2026-12-22, back on 2026-12-26 (developer).
Which of these a button gets goes by its kind, `DockHold`: `LOCKS` (Ctrl, Alt, Shift, Fn), `REPEATS` (arrows, Backspace, Delete, Page Up, Page Down), `EXPLAINS` (the launcher's own actions),
`PLAIN` (every other key, text and apps) and `NONE` (the text field).
A screen reader's long press goes by the same kinds: Lock on a modifier, "See what it does" on the
launcher's own buttons and tools. The card then takes the reader, stays until it is closed, or the Dock
moves or something else on it is used, and hands the reader back to the button.
Code: `DockHold`, `DockHintCard`, `DockHintText`, `DockItemMove`.
A button whose effect shows only later, or that is easily taken for another, has pictures under the words
(#551): On | Off, Split | New window, Float | Pop out, Maximise | Full screen, with its own one outlined,
or one picture alone. They are sample panes, play once and stand on their last pose; Play again, or a tap
on them, plays them once more. They show what the button would do now (`SplitOutcome`, `PaneOutcome`);
where it would put the pane back, or do nothing, the words say so and there is no picture. Code:
`DockPreview`, `DockScene`.
_Avoid_: tooltip, hint card (the first Home's)

**Dock cue** (#551, `trmx_dock_cues_shown`):
The short moving picture a mode's button plays in place of its icon the first time the mode is turned on
(Fit panes, Auto tile, Navigation, Trackpad) or off (Fit panes and Auto tile), however it was turned.
Once each, and not for a pane carried by its tab; Settings > System > Tips brings them back. With animations off none plays and none counts as
seen. It draws the same scenes as the hint's pictures. Code: `DockCues`, `DockCue`, `DockModes`.
_Avoid_: animated icon (the icon at rest is still)

**Assistant's widget** (2026-12-29, `assistant:status` in a row line):
What the Assistant is doing in all its chats, on a Dock: its text field, which turns into the job, the question and the
answer. Its size says how much of that it shows (`DockItemForm`): the **cursor** alone in one cell, a word under it in two
narrow lines, the step or the answer with Stop or the microphone in a wide line, and at the Dock's whole width also the
chats, the folder, the model and a question with its answers. A question comes before work, and work before an
end; an end stays until its chat was in view. A tap calls the Assistant over the place in front; with a question, an end
or a step to show it opens that chat in the Dock. On a side Dock a question opens in a card at the widget.
In the top row and in a side Dock it is the cursor and at most a word, with no buttons.
It took the place of the Go to Assistant button: a stored one is read as the widget, where it stood and as
wide, once in each Dock. A second one, and one the user named or gave a swipe up, stay buttons.
Code: `AssistantStatus`, `AssistantDock`, `DockAssistant`, `DockAssistantLayout`, `DockAssistantDrawer`.
_Avoid_: AI button, status dot

**Assistant's cursor** (ADR 0099):
The Assistant's sign everywhere: a terminal's cursor that turns while it works, a "!" when it needs the user, a check, a
cross. Code: `CursorSign`, `CursorView`.
_Avoid_: face, bot, spinner

**Assistant's line** (ADR 0099):
The one line on top of a Dock in every place but the Assistant's page, while a chat works, asks or has ended unseen
(`PlaceLine`, `AssistantDockLine`). A question opens in it. It is not there while the **Assistant's widget** in that Dock
says the same by itself (`ControlBarView.assistantSays`): one with room for words, and for a question one that asks it.
_Avoid_: job card, pill, banner

**Dock chat** (ADR 0099):
The chat open inside the Dock's glass, in the place of its rows, as a text (`AssistantDockChat`). It is the page's one
view, lent to the Dock. Called, it is the text field alone, with what is on the screen as the chip **This screen**.
_Avoid_: overlay, sheet, mini chat

**Button names** (decided 2026-12-22, setting `dock.button_names`):
A small name under each of the Dock's icon buttons; on for a new install, off for one from before it.
_Avoid_: labels (a button's **Label** replaces its icon)

**Divider** (ADR 0051 as amended 2026-12-09):
A short rule on the line between two cells of a **Dock layout**'s row, put there and taken away with
Divider's Left and Right on the card of an item beside it (**Edit Dock**). It takes no cell. Code: `DockDivider`.
_Avoid_: separator, pane divider (the border between two panes is another thing)

**Dock**:
The user's name (since #482, 2026-12-01) for what the code calls the **control bar**: the
launcher's one bar at the bottom of every place, Home included, riding on the keyboard when it is
up.
_Avoid_: taskbar, nav bar, hotseat

**Dock button** (decided 2026-12-03, ADR 0051):
One cell or more of a **Dock layout** that does one thing on a tap: sends a key or a combination,
arms a modifier, types text (a command is text plus Enter into the pane in front), runs a launcher
action, opens an app, or opens the text field (one line typed with the phone's own keyboard). A key
keeps Termux's gestures: a swipe up for its second key, hold to repeat or to lock. Buttons can
stand on a **group**'s plate. This is what an extra key is.
_Avoid_: extra key, Dock item, tool (the
action kind only), tile, macro (say a Text button)

**Dock editor** (retired 2026-12-05, ADR 0052):
No longer a screen of its own: the four **Dock layouts** are arranged in **edit mode** on the live
Dock, the way widgets are. The layout edited is the one of the page in front, or the one the bar
of **Edit Dock** picks (Home | Terminal | Display); Display can share Terminal's. Settings > Dock
layout opens that page, and that is still the way back for anything a user removed.
_Avoid_: Dock editor (as a place), extra-keys editor, key editor

**Dock folder** (closed look decided 2026-12-16):
A folder among the **app deck**'s pinned apps. Closed, it is a cascade: its first three apps
fanned out (the first at the back, the third in front), with no plate and no name; a folder of two
fans two. A tap opens it as the same grid as a Home folder; its name is on top of that grid. It is
made, carried and dropped like a pinned app (rest one app on another). Home and drawer folders keep
their two-by-two mosaic. Code: `DeckFolderTile`, `PinnedFolderItem`.
_Avoid_: group (a **Group** is a set of Dock layout cells), stack, tray

**Reflection and Background** (decided 2026-12-16, ADR 0057; Background was called Outline until 2026-12-23):
Two switches on the **Apps** item's card in edit mode (**Edit Dock**), both on by default
and set for each **Dock layout** on its own. Reflection draws the mirrored reflection under each
pinned app icon; Background off leaves bare app icons, with no border or tint plane around the item.
What is off leaves its room to a bigger **Icon size**.
There is one Apps design (the Glass tray) and no design picker. Stored in the Dock layout
text as `bar.<home|terminal|linux_apps>.reflection = off` and `.outline = off`, written only when off.
_Avoid_: Dock design, Reflection slider

**Icon size** (the Apps item's, decided 2026-12-23):
The one control for how big the **Apps** item's icons are: a slider with no percentage, on the item's
card (**Edit Dock**). Its end is the biggest icon this phone's Dock holds, from the row's height and the
screen's width; what is switched off (**Reflection and Background**) leaves its room to the icons, and the
**page line** takes none. At its end it stores 200, so the icons go on filling the Dock as apps are
pinned or a switch is flipped. An item two lines tall or more holds a row of icons a line while they
fit, and one row once they are bigger. Stored as `bar.app_icon_size`, in percent of today's 34 dp icon.
It replaced the switch Rows of apps (`bar.app_rows`, 2026-12-20). Code: `AppDeckLayout.largestIconDp`,
`DockIconSteps`.
_Avoid_: Rows of apps, two-row dock, double dock

**Dock size in landscape** (decided 2026-12-23):
How big the side Dock is: a slider with no percentage on the Dock card, under Dock side in landscape. One
size for all four layouts, apart from **Icon size**, which is the upright Dock's.
Everything on the side Dock is drawn at that scale and its width follows, the windows taking what it
gives up. A column of apps gives up the air beside its icons first; the Dock's length and the air at its
ends stay, and the A–Z letters stop at 80%. Stored as `bar.rail_size`, 60 to 150 percent, 100 as
shipped. Code: `RailSize`, `BarDrawKit.setScale`.
_Avoid_: rail scale, landscape icon size

**Side Dock that scrolls** (decided 2026-12-25):
What a side Dock does when a keyboard leaves it too short: its buttons close up while each keeps
24 dp, room for a thumb, and below that it scrolls, the last button in view cut in half. Then up and down
on it scroll and never move the screen, from the window marks too; sideways still moves windows, and a
button's own swipe-up works once the last button is in view. The A–Z letters keep every touch, so they leave
one button's room beside them. Code: `DockButtonRows.railGrid`, `RailScroll`,
`DockSwipePolicy.scrolls`.
_Avoid_: overflow, rail paging

**Page line** (decided 2026-12-23):
How the **Apps** item marks its pages: its own bottom border, the page in front's stretch lit in the
accent and travelling with the swipe. It lights up while the pages turn and dims a moment after. With
Background off it stands on a thin line where that border would be. Nothing is drawn for one page. Code:
`AppDeckLayout.Geometry.pageLineY`, `DeckDrawer.drawPageLine`, `PageLineLight`.
_Avoid_: page dots, rail, page indicator

**Frequent apps** (decided 2026-12-22):
The apps opened most, as many as fit on one page: a **Dock layout** item of its own, or, dropped into the
**Apps** item on Edit Dock (or with its card's Frequent apps page on), that item's last page (2026-12-28).
A Dock shows them once: turned into the page, the item goes. The top row's Apps, one line on one page, take
none. Its card's Show is All apps but Terminal (the usual on Home) or Linux apps (the usual on Terminal and Display: the
Linux apps and desktops of the drawer, never Terminal, Display or Assistant). A launch counts one and
fades by half in two weeks; going back to an open Linux window is a launch too. The icons keep their
places: a newcomer takes the place of the app that dropped out. Beside the **Apps** item it leaves out
the pinned apps. An icon dragged onto the pins is pinned; "Hide from here" in its menu leaves it out
until its card shows it again. Size, spacing and look follow the **Apps** item. An app
carried over their page brings the pins in front, to be dropped among them. Stored as the block `frequent`,
or as the page in the Apps item's name, `apps:frequent`, and
`bar.<home|terminal|linux_apps>.frequent = all|linux`, written only when it is not the usual. Code:
`FrequentApps`, `FrequentDeck`, `FrequentAppsSource`.
_Avoid_: recent apps, most used row, suggestions

**Dock layout** (decided 2026-12-03, ADR 0051; the fourth 2026-12-29, ADR 0079):
One of the four arrangements of the **Dock**: Home, the Assistant's, Terminal, and Linux apps (the X11 and Wayland
Displays and full desktops included; the editor's head and the docs call it **Display**, the code
`LINUX_APPS`). The Dock shows the layout of the pane in front; on a **Home page** it is
always Home's, a floating terminal included, and on the Assistant's page the Assistant's. Terminal and Linux apps ship linked as one arrangement
and can be split. A layout is rows on a grid of cells; each row says when it shows (always,
keyboard down, typing) and whether it stays on every page, and holds **Dock buttons** and blocks
(the pinned apps, the A–Z strip, the place chip, the readings). At most four rows
show with the keyboard down and three while typing. Every part can be moved, resized or removed, an
empty Dock included, and the Dock never rearranges itself. What ships equals the Dock before the
decision.
_Avoid_: Home layout, profile,
mode, key set, target

**Assistant's text field** (ADR 0079):
The first line of the Assistant's Dock: a view its page lends the Dock (`PageDock`, `DockFieldHolder`), never an
item of the layout. A question, an error, an offer or the answer's checklist opens in it, and the Dock grows by that.
It is one thing at a time: the words, the job with its step and Stop, or a question. Over a Dock that holds only buttons
and the model it stands free, with the folder, the model and those buttons over it, and the Dock is not drawn (`FreeField`,
ADR 0099). Beside a side Dock it stands at the foot of the page. In code the view is `AssistantComposer`.
_Avoid_: message box, composer, input pill

**Folded tabs**, or **capsules** (#487; a mode since 2026-12-16, spec
dock-folders-workspace-view-2026-12-16): with Settings › Workspace › Fold panes into tabs on (also
on edit mode's Shape card; off by default), a Workspace of two or more panes is folded with the
keyboard up or down: the focused **pane** takes the room and every pane of the Workspace, the
focused one too, is a capsule of the bar's glass in a row above the Dock. One pane shows none; the
first split shows two. The row is as wide as the Dock (a Floating card's width, 16 dp in on a
Docked Dock); the capsules share it equally, 28 dp tall, "number · name", the focused one lit, their
corners the panes' Corners (at most half their height). Below 48 dp each, the capsules around the
focused pane show, with a "+n" cell on each side capsules hide on; "+n" opens Overview. A tap swaps that pane in; a Dock swipe or an
arrow moves to the capsule before or after, while up and down still go to the Workspaces; a sideways swipe on the terminal still moves one
window. The capsules fade in and rise from the Dock once when a Workspace folds, and leave the same
way, never on a trip Home or to another Workspace. Every pane has the full width; its text ends above
them, and passes under them while it is scrolled back, unless the pane keeps a frame; a one-pane
Workspace keeps its whole room. Off, nothing folds and the keyboard shortens every pane to
end above it. Code: `KeyboardFold` (`com.termux.app.tiling`), `FoldTabs`, `FoldTabRow`,
`FoldTabRowView`, `FoldTabDrawer` (`com.termux.app.controlbar`).
_Avoid_: chips, tab group (panes sharing one tile), tab strip, minimised

**Group** (ADR 0051 as amended 2026-12-09):
A rectangle of cells of a **Dock layout**, in one row or across rows that show together, drawn as
one plate. It holds nothing itself: what stands in its cells belongs to it, so an item moved off
the plate leaves the group and the plate moved carries all that stands on it. A hold lifts the button
under the finger; a tap selects the group, which a drag then moves. Made with Group with,
Left or Right, on an item's card in **Edit Dock**, so with an item on its own line; taken apart there or with
Ungroup. Groups do not overlap. A
layout saved with a pill reads as a one-row group. Code: `DockGroup`, `DockTrim`.
_Avoid_: pill (the old one-row drawing; also the dictation pill and the Home pill), cluster

**Kept down** (retired 2026-12-03):
The old lock that stopped terminal taps raising a keyboard put away by the **keyboard handle**. The
keyboard model replaced it (`project-docs/active/keyboard-model-2026-12-03.md`): whoever raised the
keyboard lowers it, and a keyboard you put away is away for now, so a terminal tap brings it back.
Code: `KeyboardOwner`.
_Avoid_: hold (that is the system-IME Hold), locked, dismissed

**Keyboard handle** (replaced the keyboard pill 2026-12-03):
On a **Workspace** and on **Home** (there since 2026-12-25), a short hairline at the top centre of the
launcher keyboard's own glass, in a thin band above its keys. A press thickens it and lights it in the accent; a tap hides the
keyboard, a drag moves the keyboard with the finger and settles it up or down. A touch that starts on a key is the
key's, until it has gone straight down by a row and a half: then it is a drag on the handle, wherever it began, and also
where no handle shows (since 2026-12-29). Not on a Home that keeps its keyboard up, nor on a
floating keyboard, which has its own; only a Workspace leaves the **peek card**. Code:
`KeyboardHandle`, `KeyboardGrip` (`com.termux.app.controlbar`).
_Avoid_: keyboard pill (the retired pill above the keyboard), grabber (the Terminal's), pill (alone)

**Keyboard mark** (2026-12-27):
The long, low keyboard with an arrow up among its keys, drawn on the **peek card** where the keyboard's
hairline was: it says what the card brings back. A tap anywhere on it shows the keyboard. Its lower part
stands in the room where a swipe is Android's, so only a tap counts there. Code: `KeyboardMark`.
_Avoid_: dash, pill, keyboard icon (the Dock button's)

**Navigation item** (its look and its lean, 2026-12-22):
The **Dock**'s button for **navigation mode**, drawn as four arrows or, by its card's Look, as one
line whose ends are as round as the Dock's pieces. It leans towards where the user is heading: as
its own flick goes, and as any swipe on the Dock that moves between places, windows or pages goes,
also when that is the other way from the finger. A swipe with nowhere to go lets it come back.
_Avoid_: joystick, d-pad, four-arrow widget

**Peek card** (2026-12-03):
With the keyboard down on a **Workspace**, the keyboard's top border peeking from the screen's
bottom, above Android's home gesture: the keyboard's glass with the **keyboard mark** in the
middle. A tap shows the keyboard, a pull up on its band brings it out under the finger; as the keyboard rises the
card rides on its top, so the two are one surface, and the **keyboard handle** takes the mark's place. The control bar stands on it. Code:
`KeyboardPeekView`.
_Avoid_: keyboard pill, drawer, tab

**Quick reply** (2026-11-29):
A card opened by a swipe up that starts on a pinned app icon showing a notification dot on the
**control bar** (a swipe up from anywhere else on the bar does not open it): that app's newest
notification that takes a typed reply, with its app icon, sender, conversation title, last few
lines and the reply field, typed with the launcher's own keyboard. Sideways moves to the next or
previous conversation, Send replies and closes; Back, a tap outside or a swipe down closes with no
change. A sheet.
_Avoid_: reply popup, notification card (the held icon's slab)
_Dock layouts (ADR 0051): a swipe up anywhere on the bar no longer opens it; it opens from a swipe up on an app icon that shows a notification._

**Status item** (ADR 0051 and 0052 as amended 2026-12-09):
One part of status the Dock editor places like a button: the Place chip, the Window marks, CPU,
Memory, GPU, Battery, Weather, Notifications, Text size, Clock and Now playing. Each stands once, in
a cell of the **Dock** or of the **top row**, and is greyed in **Edit Dock**'s list while it
stands there. A reading draws in its own cell and opens the **status popover**; Text size switches
the terminal's text size. Code: `DockBlock`, `StatusItems`, `StatusItemCells`.
_Avoid_: status block, status piece, reading slot (the older cluster)

**Status look** (retired 2026-12-12):
The old choice between **Classic** (a glyph and its number) and **Minimal** (a caption over a
meter). Only Classic's drawing is left: every status item draws its glyph with its number, and
there is no choice to make.
_Avoid_: status style, readings look, Calm, Expressive, Minimal (as a look of the status items)

**Status popover**:
What a tap on a **status item** opens: one popover on the **Physical surface** with a tab per
reading, opening on the one tapped. Each tab shows two large readings, a line of the last minute
(the weather's: the hours ahead) and a few facts; a reading the phone does not share is a dash that
says so aloud. It opens away from the bar, never over the keyboard, and closes on an outside tap or
Back. It reads the status items' own sources, which stop when neither is on screen. In code
`ReadingCardView` (which it replaced, #494), `StatusPopoverPage`, `StatusPopoverPlacement`.
_Avoid_: telemetry popover, reading card, stats card

**Swipe on the Dock to move** (2026-12-05, setting `gestures.dock_swipe`, on by default since 2026-12-09, under Settings › Gestures):
With it on, a swipe on the **Dock**, its **Top row** or a pane's title bar moves the screen with the finger (2026-12-23,
`project-docs/active/dock-drag-navigation-2026-12-23.md`): up and down the next place, sideways the next window (folded, the next
tab), on Home the next page. Letting go lands it or puts it back. It starts anywhere, apps included, but for what has a swipe of
its own that way: an app with a notification dot, a key with a secondary action and Search's A-Z keep up; apps or button rows of
more than one page keep sideways; the window marks keep the swipe along them. On a title bar a press comes first to pick the pane
up. Code: `controlbar/DockFinger` says who has a
finger on the Dock, by `controlbar/DockSwipePolicy`, `tiling/ScreenDrag` moves, `tiling/ScreenDragFinger` reads the finger.
_Swipe direction (2026-12-12, setting `gestures.dock_swipe_direction`, beside it in Settings › Gestures): **Natural** (named Follow the finger until 2026-12-14), the default, moves the screen with the finger as Home's pages turn: a swipe left brings the window on the right, a swipe up the Workspace below. **Directional** (once Point the way) steps one pane the way the finger went, once, without following it. The four-arrow button's flick always points the way. Code: `DockSwipePolicy.step`._
_Workspace navigation (decided 2026-12-09, `project-docs/active/workspace-navigation-2026-12-09.md`): a flick on the four-arrow button, or a Directional swipe, moves the focus one **pane** that way by the keys' own rule (`Switcher.Host.stepFocus`, the desktop's `moveFocus`): on to the next window, and past the Workspace's edge to the next place along the Workspaces' line. It never opens a Workspace._

**Top row** (2026-12-10: a Dock row standing on top; 2026-12-27: up to three lines):
The row of a **Dock layout** that stands at the top of the screen, under Android's status bar: Home's
over Home, Terminal's over a Workspace's windows. It is a Dock row like any other, one to three lines on
one page: buttons, tools, **status items**, groups and dividers. A layout has one; a row
dragged onto it by its handle goes under the lines there, and it comes down into the Dock as a row for
each line. The user reads each line as a row of the **top bar**. Turned on its side the phone puts two
of them on one line. An item stands once across the top and the Dock. It is drawn by the Dock's own view
standing in the top spot.
Code: `DockRow.Show.TOP`, `StatusItems.topRows`, `StatusItems.topAsDock`, `ControlBarView.topSpot`, `TopSpot`.
_Avoid_: status bar (Android's own bar), status row
