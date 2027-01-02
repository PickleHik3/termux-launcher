# The Dock
<!-- asked: how do I change what is on the bottom bar | my bottom bar disappeared after the update | bottom bar items -->

The Dock is the launcher's one bar, at the bottom of every place, Home included. It rides on the
keyboard when the keyboard is up. Everything that used to be the status bar, the pinned-apps row,
the A–Z index and the extra-keys row is now an item in it, placed where you want it. This page
covers what it holds, how it moves you around, and how to arrange it.

In landscape the Dock is a rail down one side of the screen, at a side and size
[of your choice](Layout_And_Full_Screen.md#landscape). On phones with three-button navigation
it sits above Android's buttons.

## Four layouts
<!-- asked: how do I set a different dock for terminal | dock changes when I open a terminal | dock layout types | change the buttons under the assistant -->

The Dock has four layouts you arrange yourself:

- **Home**: shown on every Home page, a floating terminal over Home included.
- **Terminal**: shown when a terminal pane is in front.
- **Display**: shown when a Linux app or a whole Linux desktop is in front, on the X11 or the
  Wayland Display.
- **Assistant**: shown on the [Assistant's page](On_Device_AI.md#the-assistants-page). The text field always stays;
  the buttons you add stand over it, and anything else, such as apps or a clock, on a Dock under it.

Terminal and Display start linked as one arrangement; turn off **Same as
Terminal** on Edit Dock's **Display** page to give each its own. The first start of a 2.0 build gives every Dock a new default for how you
use the launcher (**Home screen**, **Terminal first** or **Terminal only**), replacing a Dock saved by an older build.

A layout is rows on a grid of cells. Each row says when it shows (**always**, **keyboard down** or
**typing**) and whether it stays the same on every page. At most four rows show with the keyboard
down and three while typing. Nothing rearranges itself: every part can be moved, resized or
removed, the whole Dock included.

## What it can hold
<!-- asked: how do I add a clock to the dock | battery widget will not show in dock | dock items list | how do I make the dock icons bigger | show the song title on the dock | hide the music player when nothing is playing | now playing disappeared from the dock -->

- **Buttons.** A button does one thing on a tap: sends a key or a combination such as `Ctrl+C`,
  arms a modifier, types text, runs a command (text and Enter into the pane in front), runs a
  launcher action, opens an app, or opens a one-line text field typed with the phone's own
  keyboard. A key keeps Termux's gestures: swipe up for its second key, hold to repeat or to lock a
  modifier. These are what the extra keys were.
- **Apps.** Your pinned apps on a glass deck. Swipe sideways to turn its pages; the line on its bottom edge lights up for the page you are on. In edit mode the item's card sets how it looks:
  - **Icon size** goes up to the biggest icons your screen has room for. All the way up, the icons go on filling the Dock as you pin and unpin apps. In a taller Apps item, smaller icons stand in rows and bigger ones in one row.
  - **Reflection** mirrors each icon under it, and **Background** draws the glass plate behind them. Turn either off to leave more room for bigger icons. Both are on by default and kept for each Dock layout.
- **Frequent apps.** The apps you open most, as many as fit. Terminal is never one of them. Hold an icon and drag it onto your pinned apps to pin it, or hold it and tap **Hide from here** to leave it out. In edit mode, **Show** in the item's card picks all apps or only Linux apps, and hidden apps are listed there to bring back. Drop it onto your pinned apps in Edit Dock and it becomes their last page, a swipe away; **Frequent apps page** in their card turns that page on or off.
- **A–Z.** See [A–Z](#az) below.
- **Where you are.** The Workspaces reel, the Workspace numbers and the window marks.
- **Status items.** CPU, Memory, GPU, Battery, Weather, Notifications, Clock and Now playing.
- **Now playing.** On one row it shows the cover and a title that scrolls slowly when it is long. Tap it for the player's card, hold it to play or pause. In edit mode the item's card sets how it looks:
  - **Look** picks **Scrolling title** or **Buttons**: the title beside previous, play and next.
  - **Sound bars** move with the music behind the scrolling title. They need the microphone permission and are off until you turn them on.
  - **Hide when nothing plays** takes the item away with no music, a minute after you pause, and gives its room to your apps or whatever stands beside it. Music brings it back.
- **Assistant.** A speech bubble with stars that shows what the [Assistant](On_Device_AI.md#the-assistant-in-a-workspace-and-on-home) is
  doing: the bar in it turns while it works, and it has an amber **!** when it needs you and a green check when it is done. Tap it to ask
  something where you are, or, with something to see, to open the chat. The larger you make it, the more it does:
  - **Wide, on one row**, it is a text field with a microphone. While the Assistant works it shows the step and **Stop**,
    and at the end how the answer begins.
  - **Two rows, narrow**, it is a large bubble with a word under it, such as **4 of 5** or **Needs you**.
  - **As wide as the Dock, on two rows or more**, it also has your chats, the folder and the model. What the Assistant asks
    you is answered right in it. A command too long to read there opens above your Dock's rows.
- **Tools.** Search, Keyboard, Trackpad, Navigation (the four-arrow button), New terminal, Overview,
  the drawer, the window menu and more.

Items can be several cells wide and tall, and each shows the richest form its size holds: Now
playing grows into a cover with title, artist, buttons and progress, and the Clock wears any of the
Clock widget's faces. **Groups** put several items on one plate, and **dividers** draw a short
line between two items.

## Where you are
<!-- asked: how do I switch workspaces from the dock | tapping workspace numbers does nothing | workspace switcher -->

On a Workspace the Dock shows every Workspace by number. The one you are on stands on a lit plate,
followed by a mark per window that draws the window's own split small, the window you are in
filled with the accent.

- **Tap a number** to go to that Workspace.
- **Tap the Assistant's icon**, the speech bubble before the window marks, to open the AI page beside this
  Workspace. It shows while the AI page is on, and it changes as the Assistant works, needs you or is done.
- **Tap a window mark**, or slide along the marks, to change window. **Hold** a mark for that
  window's card: **Rename** and **Close**.
- **Hold the Workspace's own number** for its menu: **Auto tile**, **Fit panes** and **Save Workspace**.
- A mark wears a state when a program in that window needs you (amber) or finished (green); see
  [Agent status](Agent_Status.md).

On Home, Home's page numbers sit in the Dock beside the house: tap a number, or slide along them,
to turn pages. With more pages than the Dock has room for, sliding along the numbers scrolls them
instead, and a tap opens one.

## What a button does
<!-- asked: what do the dock buttons do | how do I lock ctrl on the dock | turn off the dock hints | names under the dock icons -->

- **Hold one of the launcher's own buttons**, such as **Fit panes** or **Split pane**, to see what it
  does.
- The card for **Fit panes**, **Auto tile**, **Split pane** and buttons like them has small pictures of
  what the button does. Tap them, or **Play again**, to watch once more.
- **Hold a key** to hold the key itself: an arrow, Backspace, Delete, Page up or Page down repeats until
  you lift, and Ctrl, Alt, Shift and Fn stay on until you tap them again.
- **With a screen reader**, a long press on one of the launcher's own buttons reads out what it does and
  keeps the card open until you close it. On Ctrl and its like the long press is **Lock**.
- **Settings → Gestures → Button hints** turns the cards off.
- A button that switches something is lit while it is on, and says what it did at the top of the screen.
  The first time you turn on **Fit panes**, **Auto tile**, **Navigation** or **Trackpad**, the button also
  plays a short picture of what changed. **Settings → System → Tips** brings these back.
- **Settings → Keyboard & input → Button names** shows a small name under each icon.

## Moving with the Dock
<!-- asked: how do I swipe on the dock to move windows | swiping the dock does not change panes | dock swipe gestures -->

- **Swipe on the Dock** and the screen moves with your finger: up or down to the next Workspace,
  sideways to the next window. Let go past the tick to land there, or slide back to stay. A quick
  flick lands too.
- **On your apps** it works the same, with two exceptions: with more than one page of apps a sideways
  swipe turns the page, and a swipe up on an app with a notification dot opens Quick reply. A key
  with a second action keeps its swipe up for that.
- **The top row**, if your Dock has one, takes the same swipes: pull down from it to go back up to Home.
- **Settings → Gestures** holds **Swipe on the Dock to move** and **Swipe direction** (**Natural**, the
  default, or **Directional**, which moves one pane the way you swipe).
- **The four-arrow button**: a flick moves to the next pane that way, a tap enters navigation mode.
- **Overview**: hold an empty area of the Dock or its top row, tap the Workspace number, or put the
  **Overview** button on your Dock; see
  [Overview](Panes_Windows_And_Sessions.md#overview).

## Status items and the popover
<!-- asked: how do I see battery time left on the dock | dock weather shows no place selected | dock status popover | the CPU on my dock is blank or a dash -->

Tap a status item for one popover with a tab per reading, opening on the one you tapped:

- **CPU** and **Memory** show the last minute and end on **More**, which lists the busiest apps. CPU
  needs Shizuku or root connected (**Settings → System → Permissions & services**); without them it
  shows a dash.
- **Battery** estimates the time left.
- **Weather** shows the next hours. Tap the Weather widget to pick a place when it has none.
- **Notifications** lists who is waiting.

A reading the phone does not share shows a dash, and a reading that needs more access says what
it needs; see [Permissions and Shizuku](Shizuku.md). The readings describe the whole phone, not
only your shells.

## Apps
<!-- asked: how do I remove an app from the dock | pinned app will not open from dock | dock pinned apps | bigger icons in the dock | how do I add an app to the dock | how do I pin an app -->

- **Pin** an app: hold it in the app drawer and tap **Pin**. **Unpin** in the same menu takes it off.
- **Tap** an app to open it.
- **Hold** an app for its menu: its notifications, its shortcuts, **Widgets**, **App info**, **Add
  to home**, **Unpin**, **Change icon** and **Uninstall**.
- **Swipe up** on an app that shows a notification dot for **Quick reply**: that app's newest
  conversation with a reply field, typed with the launcher's keyboard. Swipe sideways for the next
  conversation; Back, a tap outside or a swipe down closes it.
- Pin and unpin apps, and make folders, in edit mode; see [Edit mode](Edit_Mode.md). Folders can be
  carried between the Dock and Home.

Notification dots need **Settings → Home → Notification dots** and notification access; see
[Notifications](Notifications.md).

## A–Z
<!-- asked: how do I use the A to Z in the dock | A to Z hides most of my letters | dock A to Z -->

A–Z is an ordinary Dock item: place it in any row, or on Home's left or right edge, and give it a
width (three cells at the least).

- Slide along the letters: a finger on a letter fans that letter's apps beside your thumb, and
  letting go on one opens it.
- With too few cells for every letter, it folds them: a few letters with dots between, and the
  letters near your thumb fan out as you slide.
- Pressing Search and sliding up raises the same A–Z over the Dock on your thumb's side.

## The top row
<!-- asked: how do I put a dock row at the top | dock item is stuck at the top | top dock row | how do I add more rows to the top bar -->

Up to three rows of a layout can stand at the top of the screen, under Android's status bar: Home's
over Home, Terminal's over a Workspace. They are Dock rows like any other, holding buttons, tools,
status items, groups and dividers; the A–Z letters and a row's further pages stay in the Dock. An item
stands once, either at the top or in the Dock.

In Edit Dock, drag an item onto the top bar, or choose **On top** on a row's card to move the whole
row there. Tap the **+** under the top bar for another row, then tap what goes in it. A row left
empty goes away. With the phone on its side, two rows share one line.

## Pane tabs above the Dock
<!-- asked: how do I use dock tabs with the keyboard up | what are the pills above the dock | keyboard dock tabs -->

With **Settings → Workspace → Fold panes into tabs** on, a Workspace of two or more panes shows one
pane at a time, and every pane has a pill in a row above the Dock; a tap brings that pane in. See
[Workspaces, windows and panes](Panes_Windows_And_Sessions.md#fold-panes-into-tabs).

## Arrange the Dock
<!-- asked: how do I edit the dock layout | I cannot resize items in the dock | edit dock layout -->

In [edit mode](Edit_Mode.md), tap the Dock, then **Edit Dock** on its card, or tap an item on the
small Dock to open it straight away. **Settings → Keyboard & input → Dock layout** opens the same page. Your Dock stands at the bottom, and everything it can hold
is in the list above it. **Home**, **Terminal**, **Display** and, while the Assistant has its page, **Assistant**
at the top choose which Dock you edit.

- **Add.** Tap something in the list, or hold it and drag it down to where you want it. The Dock then
  shows the places it can go. What cannot go in again is greyed; a tap on it shows you
  where it is. A button can go in more than once, unless it is on the top bar. The chips and
  the search bar find the rest: Suggested, Widgets, Launcher, Windows, Terminal, Keys and Macros.
  **App…**, first in Launcher, adds any app as its own button.
- **Move.** Drag an item. The others make room.
- **New row.** The dashed lines with a **+** over, between and under the rows each make one. Drag an
  item there, or tap the item and then the line. A row left empty goes away, and a Dock that holds all
  the rows it can shows no lines.
- **Remove.** Tap an item, then the bin at the top of its card, or drag the item up onto the list. The
  notice that follows brings it back with a tap.
- **Resize.** Tap an item, then drag the bars at its sides, or pull the one at its top edge up to make
  it taller.
- **Change.** Tap an item for its card. A button has **Tap**, **Swipe up** and **Label**. **Group
  with** puts it on one plate with the item to its left or right, and **Divider** draws a line between
  them. **This row** sets when the row shows and its pages. Tap the item again to close its card.
- **Rows that show only while typing** have a small keyboard at their side.
- **Hold your phone upright.** The Dock cannot be arranged in landscape.
- **Undo** takes back one step at a time. **Reset this Dock**, at the end of the list, puts the
  default back.

The Dock's card holds its **Opacity** and **Blur**.

**Your old extra keys.** If you wrote extra keys in `~/.termux/termux.properties`, Edit Dock
offers **Add them to the Dock**: they become a row of the Terminal layout. Keys the Dock has no
button for are listed as left out. The properties file is not read again after that.
