# Workspaces, windows and panes
<!-- asked: how do I switch between workspaces and home | my old sessions are gone after the update | workspaces and panes -->

The launcher runs many shells and Linux apps at once without tmux. This page covers opening and
arranging panes, windows and Workspaces, tabs, floating panes, Overview, and saving a Workspace to
open again later.

(Before 2.0 this page was "Panes, windows and sessions". Sessions, the window chips and the layout
picker are gone; Workspaces and Overview replace them.)

## How it fits together
<!-- asked: how do I make a new Workspace | what is the difference between a window and a pane | how do I move between windows and panes | the layout changes by itself and I do not know why | auto tile layout -->

```text
Workspace 1, 2, 3 …   stacked below Home; an empty one always waits at the end
└── Window            one screen-sized group; a Workspace is a row of them
    ├── Pane          one shell or one Linux app
    ├── Pane
    └── Tab group     several panes sharing one tile, one shown at a time
```

- Moving sideways moves among a Workspace's windows and panes; up and down moves between
  Workspaces (sideways, past Home's last page, with **Settings → Workspace → Workspaces → Beside
  Home**).
- Every Workspace lays itself out (**Auto**): panes are columns in a row, each column full, half,
  a third or two thirds of the screen wide, and two panes can stack in one column.
- Switching away from a pane leaves its shell or app running. Closing it ends it.

## Open and close panes
<!-- asked: how do I open a new pane | how do I split the terminal into two panes | how do I close a pane | the new pane opened in the wrong spot | open new pane -->

| To | Keys (after the leader) | Elsewhere |
|---|---|---|
| Open a pane where you are | `Enter` | **New pane** in the palette, or a New pane button in the Dock |
| Open a full-screen window to the right | `Shift+Enter` | **New window** |
| Split the focused pane | `J` (`Shift+J` the other way) | **Split beside** / **Split below** on the pane's card |
| Close the focused pane | `W` | the pane pill's close button |

The leader is the Trmx key (swipe up-right on Ctrl on the launcher keyboard) or Ctrl+Alt on a
hardware keyboard; see [Keyboard shortcuts](Keyboard_Shortcuts.md).

A new pane splits the focused one along its longer side, until the window holds three panes (four
in a window wider than tall). The next one opens a full-screen window to the right. Tap
**Terminal** in the command palette to go to the pane you left, or to open one if there is none.

**Auto tile.** Each Workspace has an **Auto tile** switch, on by default and kept with it. Off,
every new pane opens as a full-screen window to the right and you arrange them by hand. Change it
in the Workspace's menu (hold the Workspace's number in the Dock), or with leader+`T` for the
Workspace in front.

**Linux apps.** With **One Linux app at a time** on (Settings, Workspace), each Linux app opens as a
full-screen window and nothing opens beside it unless you split it yourself. With it off, Linux apps
share a window like terminals do, but one that needs more width than half the window opens below the
focused pane or in a full-screen window of its own. In a pane you make narrower yourself, the whole
app is shown smaller.

## Move between panes
<!-- asked: how do I move to the next pane | swiping on the terminal does not switch windows | switch panes -->

Tap a pane you can see to use it. To reach the others, use the Dock:

- **Swipe on the Dock**: sideways for the next window, up or down for the next Workspace. It works over
  everything, Linux apps and the Display included. A pane's titlebar takes the same swipes.
- **Tap a window's mark** in the Dock, or slide along the marks.
- **Flick the four-arrow button** to go to the next pane that way.

See [Learn the launcher](Learn_The_Launcher.md#move-around) for the whole Dock.

With a keyboard, leader+arrow keys focus the pane that way; up and down go on to the Workspace above
or below. Leader+`[` and leader+`]` go to the previous and next window, leader+`Home` and leader+`End`
to the first and last pane.

On a terminal you can also **swipe sideways across its text** to move one window, over a full-screen
program too. Linux apps, the Display and floating panes keep their own swipes. To give a terminal's
program the sideways swipes, tap the pane pill and then its swipe button.

## Size panes
<!-- asked: how do I make a pane wider | my pane size keeps snapping back | resize pane -->

- **Drag the divider** between two panes to resize them. A double tap on it brings back a pane
  that was pushed off the screen's edge.
- Leader+`R` steps the focused pane to the next size (`Shift+R` back); leader+`-` and leader+`=`
  make it narrower or wider (`Shift` for height).
- **Fit panes** is a switch on each Workspace, on by default: what one pane gains the other gives up,
  so every pane stays in view. Turn it off to make a pane bigger while the one beside it keeps its
  size and slides off the screen's edge, up, down or to either side; focus that pane to bring it
  back. Between panes stacked in one column of a grid, one always gives up what the other gains. Find it in the Workspace's menu, or as the **Fit panes** action.

Text size is separate from pane size: pinch inside a terminal to change its text.

## Move panes
<!-- asked: how do I move a pane to another workspace | I dragged a pane and it became a tab | move pane -->

- **Carry a pane**: press its titlebar or its pill (the short capsule at the right) for a moment until
  you feel a tick, then drag. A frame shows where it will land before you let go: on another pane's
  edge it goes beside it, on its centre the two become tabs, and in a gap it becomes a column of its own.
- **To another window or Workspace**: hold the pane at the screen's edge and the view moves on. In an
  empty one the pane settles by itself, full size; pick it up again to bring it back.
- Leader+`Shift`+arrow keys move the focused pane that way.
- Leader+`Shift`+a number sends the focused pane to that Workspace (`0` is Workspace 10).
- In **Overview**, drag a window's card to another Workspace's row.

## The titlebar and the pane pill
<!-- asked: how do I close a pane using the pill | the close button on the pill is too small | pane pill menu -->

Every pane wears a thin glass titlebar along its top edge (edit mode's Workspace card can put it
at the bottom): its name, or a tab group's tabs, on the left, and the **pane pill** on the right,
in the focus colour on the focused pane.

- **Tap the pill** for four floating buttons: minimise, maximise, float and close. A Linux app that
  has settings gets a settings button too. While a terminal's program reads the mouse and there is
  another window to go to, a **swipe button** comes first: tap it and sideways swipes scroll the
  program instead of changing window. It is lit while on, stays with the pane, and a second tap
  turns it off.
- **Press the pill, then drag** to carry the pane, a tab group whole.
- **Swipe on the titlebar** to move the screen, as on the Dock: down goes back up to Home or the
  Workspace above, sideways goes to the next window.
- **Hold the name, then let go** to rename the pane.

## The pane's card
<!-- asked: how do I rename a pane | closing a pane asks me first every time | pane card -->

The **Window menu** button in the Dock opens the focused pane's card; holding a window's mark in the
Dock opens that window's card. A pane's card has:

- its name, **Rename** and a round **Close** (Close asks first while a program is running);
- **Tiled**, **Maximised**, **Floating** and **Full screen**, the pane's own state lit;
- **Split beside**, **Split below**, **Minimise** and **Pin to all**;
- **Send swipes to program**, the pill's swipe button, while the pill has it;
- **Send to**: a chip per Workspace, Home, and New.

## Tabs
<!-- asked: how do I group panes into tabs | I cannot see which tab is open | tab group -->

Drop a pane on another's centre to make a **tab group**: several panes sharing one tile, one shown
at a time, their tabs on the left of the titlebar. Leader+`G` puts the focused pane in its
neighbour's group.

- Tap a tab, or swipe along the titlebar, to switch; leader+Up/Down also switch tabs.
- Press a tab, then drag it along the titlebar to reorder it, or out of the group to take it out.
- Tap the shown tab for its **Close**. A tab group also offers **Move**, **Rename** and **Close**
  under the shown tab.

## Floating panes
<!-- asked: how do I float a terminal over the home screen | my floating pane got hidden behind the dock | how do I bring a covered floating terminal to the front | floating pane -->

Any pane can float above its Workspace or above a Home page: **Floating** on its card, the pill's
float button, or leader+`V`.

- Drag its titlebar to move it; resize it from its corner.
- Tap one that lies behind another to bring it to the front.
- On Home it moves up while the keyboard is open, so you see what you type, and back when it closes.
- **Pin to all** keeps it showing on every Workspace. Leader+`O` (**Pop out pane**) floats the
  focused pane and pins it in one go.
- **Float terminal** in Home's hold menu opens a new terminal floating on that Home page. A hold on
  **Terminal** on the Dock or Home does the same on the page you are on.
- A floating pane minimised on Home waits as a coloured pill above the Dock; tap it, or pull it up,
  to bring it back.

## A terminal of its own
<!-- asked: how do I use a terminal in split screen next to another app | the launcher is not in recents so I cannot split it | can I open a session in its own window | separate terminal beside ChatGPT -->

A **separate terminal** is one terminal outside the launcher. It has its own card in Recents, so
Android can put it in split screen beside another app.

- **A new one**: hold the Trmx Launcher icon and tap **Separate terminal**; in this launcher it is under
  **More shortcuts**. Android's own launcher shows only four entries there: when **Separate terminal** is
  not among them, use the widget below.
- **One that is running**: open the command palette on its pane and choose **Open as separate
  terminal** (`pane.separate`). The pane closes and what runs in it goes on. The action can also go on
  the Dock or a key.
- **From a home screen**: the **Open terminals** [widget](Widgets.md#open-terminals) lists every open
  terminal. A tap opens one on its own.

It types with your phone's keyboard, with a row of keys above it: Esc, Tab, Ctrl, Alt and the arrows.
Hold Ctrl or Alt to keep it on. Pinch to change the text size.

**Back** leaves it in Recents, still running. To close it, type `exit` or swipe its card away. A
terminal that came from a pane, or in which something runs, then goes back into the launcher as a
pane; one that only waits at its prompt ends.

## Maximised and full screen
<!-- asked: how do I hide the dock for one pane | full screen hid my dock and I cannot find it | full screen pane -->

- **Maximised** (leader+`Shift+F`) fills the window with the pane; the others wait behind it.
- **Full screen** (leader+`F`) also hides the Dock for that pane, leaving a small handle. A floating
  pane in full screen hides the other floating panes until you leave it.
- A Linux app fills the screen when it asks to, with a video's own full screen button for example.
  Only the app you are using can. **Back** ends it.

## Fold panes into tabs
<!-- asked: how do I stop panes turning into tabs when the keyboard opens | my panes disappear into tabs | show one pane at a time -->

With **Settings → Workspace → Fold panes into tabs** on, a Workspace of two or more panes shows one
pane at a time, full size, with the keyboard up or down. Every pane has a pill in a row above the
Dock, the one in front lit; a tap brings that pane in. Off (the default), every pane keeps its
place, and raising the keyboard makes them shorter to end above it.

The pills float over a terminal that has no frame. It opens with its last line above them. Drag the
text down and the last lines go behind the pills, where they stay while you type; swipe up to bring
them out again. From further back in the scrollback, typing returns you to the last line, above the
pills.

## Overview
<!-- asked: how do I see all my workspaces at once | I removed a card in overview by mistake | overview screen -->

**Overview** shows the whole stack: a row for Home and for every Workspace, a card per window. Open
it by holding an empty area of the Dock, by tapping the Workspace number you are on, by pinching two
fingers together on an empty area of Home, with the **Overview** button if your Dock has one, or with
leader+`Tab`.

- **Tap a card** to go there.
- **Drag a window's card** to another row to move that window there; drop it on another card to make
  tabs.
- **Drag a Home page or a Workspace** to change their order: hold the page's card or the Workspace's
  row, then move.
- **Hold a Home page or a Workspace** for its menu: **Set as home**, **Rename**, and **Remove** for a
  page or **Close** for a Workspace. Closing a Workspace closes every window in it, and asks first.
- **+** after Home's last page adds a Home page.
- **A cup** marks the terminal that ran `termux-wake-lock`, for as long as the phone is kept awake. It
  stands in the header when that terminal has closed, or when the notification's button was used.
  `termux-wake-unlock` in any terminal lets the phone sleep again.
- While the AI page is off or there is no Display, its round sign stands in the header beside
  **Edit**: drag it onto the rows to place it, or tap it to put it where it usually goes. Hide the
  AI page from its card's menu, or remove the Display from its row's menu, and the sign comes back.
- **Edit** opens [edit mode](Edit_Mode.md).

Home is chosen in Overview too: **Set as home** on any Home page or on Workspace 1 makes it the
place the Home button goes to.

## Saved Workspaces
<!-- asked: how do I save a workspace to reopen later | my agent did not resume when I opened a saved workspace | saved workspace -->

Save a Workspace and it comes back later with its panes, layout and working directories. Linux apps
open again, and each terminal pane starts again what was running in it when you saved.

- **Save**: choose **Save Workspace** in the Workspace's menu (hold its number in the Dock).
- **Open**: saved Workspaces are cards in Overview's **Saved** row. Tap one to open it.
- **Rename**, **Delete** and **Open at start**: hold a saved card.

Claude Code, Codex and OpenCode come back in the conversation they were in. When one of them cannot
yet, Save says so: choose **Set up resume** there (it is what `launcherctl agent install-hooks`
does), and for Codex open it once and run `/hooks` to trust the new hook. When a program is not
installed or its folder is gone, the pane says so in one line and opens your shell; an agent whose
conversation is gone starts a new one and says so. A program that was busy when you saved, such as
a build, runs again from the start. Opening a saved Workspace that is already open takes you to it.

Saved Workspaces are files under `~/.termux/workspaces/terl/`.

## Navigation mode and trackpad mode
<!-- asked: how do I move panes without tapping inside them | trackpad mode clicked the wrong pane | navigation mode -->

- **Navigation mode** (tap the four-arrow button in the Dock): panes take no input; one finger
  slides over the whole stack as one picture, and a long press on a pane picks it up to drop in a
  new place, another Workspace included. A tap on a pane focuses it and leaves the mode, as do the
  button and Back.
- **Trackpad mode** (tap **Trackpad** in the Dock or the command palette) puts one cursor over every pane of the Workspace, moved by a finger anywhere.
  The pane under it gets clicks, drags and scrolls. The Dock, the keyboard and the gaps between panes
  stay direct touch. Leave it the way you entered, or press Esc twice.

## After a restart
<!-- asked: how do I get my panes back after a restart | my running programs started again after a restart | restart recovery -->

The launcher keeps your Workspaces, windows, panes and floating panes without you saving anything.
When the screen turns or Android recreates the launcher while your shells keep running, everything
comes back attached to the same shells. When Android stops the whole app, the next start rebuilds
the panes, each a new shell in the folder it was in that starts again what was running there, as a
saved Workspace does (agents resume their conversation); the scrollback is gone. If the launcher
closes while those programs are starting, the next start opens plain shells instead. Saved
Workspaces are separate and stay as you saved them.

## Let programs open panes
<!-- asked: how do I let a program open its own pane | a program closed a pane I was using | launcherctl pane -->

Programs you run can open, switch and close panes of their own with `launcherctl`: beside or below the
pane they run in, in a window of their own, or in another Workspace. A program can type into, read and
close only the panes it opened, never yours. A program can also run a command in a terminal it calls by a
name, and get its output and exit code; that terminal opens as a window beside the program's. See
[launcherctl](LauncherCtl.md).

```sh
launcherctl run tests -- make test
launcherctl pane open --no-focus -- htop
```
