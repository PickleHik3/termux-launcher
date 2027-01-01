# Learn the launcher
<!-- asked: how do I use the new Trmx launcher | where did the old layout go | launcher overview -->

This page explains how the launcher is laid out, what is on screen, how to move around and where
to find help. Read it once after [Get started](Get_Started.md).

From 2.0 the launcher has one desktop, called Trmx, and the app is called **Trmx Launcher**. If you
used a 1.x release: the three places side by side (Widgets, Terminal, Display), the corner tabs,
sessions, the launcher's own status bar and the extra-keys editor are gone. This page describes
what replaced them.

## Home and Workspaces
<!-- asked: how do I move between Home and Workspace | I am stuck in Workspace and cannot get back to my apps | switch workspaces -->

The launcher is a stack of places:

```text
(AI page)  Home page 1 · Home page 2 · …      Home: your apps, folders and widgets
                │
           Workspace 1: window · window · …   each window holds one or more panes
                │
           Workspace 2: window · …
                │
           (an empty Workspace, always waiting at the end)
```

- **Home** is the top of the stack: your Home pages with app icons, folders and widgets. Swipe
  sideways to turn its pages. See [Home screen and apps](Home_Screen_And_Apps.md).
- A **Workspace** is a numbered screen of panes. Workspaces stand below Home, one above another,
  and an empty one always waits at the end.
- A Workspace is a row of **windows**, each the size of the screen; you rest on one window at a
  time. A window holds one or more **panes**.
- A **pane** is one shell or one Linux app; both are the same kind of tile. See
  [Workspaces, windows and panes](Panes_Windows_And_Sessions.md).
- The **AI page** (off by default) stands to the left of Home page 1 and of every Workspace: swipe right
  on a Workspace's first window to open it, or tap its speech bubble before the window marks, and swipe back to
  return to that Workspace. It is one page, with the same chats everywhere. Up and down on it go to the
  Workspaces above and below the one you came from. See [On-device AI](On_Device_AI.md).
- The **Display** (optional) is a place of its own among the Workspaces for Linux apps' screen. See
  [The Linux display](X11_Display.md).

**Settings → Workspace → Workspaces** turns the stack on its side: **Beside Home** puts Workspace 1
to the right of Home's last page instead of below it. Workspace 1 then has Home's last page on its left; the
AI page stands left of the others.

**Settings → System → Use as** chooses **Home screen**, **Terminal first** or **Terminal
only**. Terminal first keeps every Home page but opens on Workspace 1, with your Home pages a
step away. With Terminal only, Home leaves the stack and the launcher opens on your windows. Whether
the launcher is Android's home app is a separate choice; see [Get started](Get_Started.md).

Shells keep running when you move away from them. Closing a pane ends its shell.

## What is on screen
<!-- asked: how do I get battery and clock on screen | my clock and battery are missing from the top | dock at top -->

From top to bottom:

- **Android's status bar** keeps the clock and notifications. The launcher no longer draws a
  status bar of its own: CPU, battery, weather, the clock and the rest are items you place in the
  Dock.
- **The top row** (optional): up to three rows of the Dock standing at the top of the screen. See
  [The Dock](Dock.md#the-top-row).
- **The page**: a Home page, or the window you are on.
- **The Dock**: one bar at the bottom of every place, riding on the keyboard when it is up. It
  shows where you are (the Workspace numbers and a mark per window), your pinned apps on Home,
  status readings, and the keys that used to be the extra-keys row. See [The Dock](Dock.md).
- **The keyboard**: the launcher's own keyboard. See [Keyboard](Keyboard.md).

In landscape the Dock is a rail down one side of the screen.

## Move around
<!-- asked: how do I open the stack view | swiping the Dock does not move windows | go back to Home -->

The Dock is how you get around. It is in the same place on Home and on every Workspace, and it works
the same whatever is on screen: a terminal, a Linux app or a Home page.

**Swipe on the Dock.** The whole Dock is a handle: put a finger on it, its apps and buttons included,
and the screen moves with you. A few things on it keep a swipe of their own, such as the four-arrow
button below and your apps when they fill more than one page; see
[Moving with the Dock](Dock.md#moving-with-the-dock).

| Swipe on the Dock | You go to |
|---|---|
| Up | the place below: from Home to Workspace 1, then Workspace 2 |
| Down | the place above, back up to Home |
| Left or right | the next window, or the next Home page |

Let go early and it goes back. The Dock's top row and a pane's titlebar take the same swipes. If up
and down feel the wrong way round, change **Settings → Gestures → Swipe direction** to
**Directional**; **Swipe on the Dock to move** turns the swipe off.

**Open Overview.** Hold an empty area of the Dock, or tap the number of the Workspace you are on. It
shows every Home page and Workspace at once, a row for each and a card for each window. Tap a card to
go there, or drag it to another row to move that window. See
[Overview](Panes_Windows_And_Sessions.md#overview).

More on the Dock:

- **Tap a Workspace number** to go there. After the number of the Workspace you are on stands a mark
  per window: tap one, or slide along them, to change window.
- **The four-arrow button**: flick it to move to the next pane that way (up is up here), tap it for
  navigation mode.
- **Hold a Dock button** such as **Fit panes** to see what it does.

And two shortcuts away from it:

- **The Home button** goes up to Home. Coming back from another app shows the place you left.
- **Swipe sideways across a terminal's text** to move one window, over a full-screen program too. A
  scroll or a text selection keeps its own drag, and so does a Linux app. To give a program the swipe,
  tap the pane pill at the end of the title bar, then its swipe button. **Settings → Gestures → Swipe
  on the terminal to switch windows** turns this off.

## Change how it looks: edit mode
<!-- asked: how do I change my wallpaper | I cannot start editing my Home screen | change Dock keys -->

Everything you can see is changed where it is, in **edit mode**: the glass and colours, the
wallpaper, Home's pages and widgets, the Dock's rows and keys, the keyboard's size. Settings holds
only behaviour.

Open edit mode by touching and holding an empty area of Home and tapping **Edit**, or with **Edit** in
Overview. Then tap the thing you want to change and its card rises from the bottom. See
[Edit mode](Edit_Mode.md).

## Try these first
<!-- asked: how do I open the app drawer | I cannot find the Terminal app anywhere | copy terminal text -->

- Touch and hold an empty area of Home: **Edit**, **Widgets**, **Wallpaper**, **Float terminal** and
  **Settings**.
- Swipe up on an empty area of Home for the app drawer.
- Open a terminal: go down to Workspace 1, or tap **Terminal** in the command palette.
- Tap Search in the Dock for the command palette: apps, actions, contacts and open windows in one
  list. See [Command palette and actions](Command_Palette_And_Actions.md).
- Swipe up-right on **Ctrl** (the Trmx key), let go, then press **Enter** for a new pane. Swipe and
  hold instead to see every shortcut. See [Keyboard shortcuts](Keyboard_Shortcuts.md).
- Hold on terminal text to select and copy it. In a full-screen program such as htop or nvim, the
  same hold makes your finger the mouse. See [Touch, links and clipboard](Touch_Links_And_Clipboard.md).

## The keyboard
<!-- asked: how do I bring up the keyboard | the keyboard will not appear when I tap terminal | hide keyboard -->

Tap a terminal to bring the keyboard up. The keyboard has a short handle at its top: swipe it down,
or tap it, to put the keyboard away. On a Workspace with the keyboard down, a small keyboard mark
stands at the bottom of the screen; tap it to bring the keyboard back.

**Settings → Keyboard & input → Keyboard** chooses **Trmx's** (the default), **Your phone's** or
**None**. Swipe up on Enter to dictate; see [Dictation](Voice_Input.md). Everything else about
typing is on [Keyboard](Keyboard.md).

## Optional components
<!-- asked: how do I get extra tools | the AI feature is missing | install extras -->

None of these are needed for the launcher and terminal:

- **Termux:API**: install the build from the same edition family when scripts need Android APIs.
- **Termux:Styling**: its colour schemes and `~/.termux/font.ttf` still work. The launcher's own
  font picker is **Settings → Workspace → Terminal fonts**; see [Terminal fonts](Terminal_Fonts.md).
- **Shizuku** or root: optional privileged access, used for example by double-tap to lock. See
  [Permissions and Shizuku](Shizuku.md).
- **AI**: online and local models under **Settings → AI**. See
  [On-device AI](On_Device_AI.md).
- **`tlstore`**: the launcher's tool store, for extras such as fastfetch, the sigye clock, Claude
  Code and kitten. See [tlstore](Tlstore.md).

## Get help
<!-- asked: how do I send feedback to the team | I cannot find the help or user guide -->

A few hint cards on Home each teach one gesture (hold a Dock button to see what it does, slide along the window
marks, touch and hold an empty area of Home for edit mode) and leave once you have done it. **Settings → System →
Tips** brings them back.

**Settings → System → About & help** has **Help**, **Getting around** (guided
practice, and how to move about), **Guide** (a page of pictures and short clips, in your browser), **Ask on
Discord** and **Send feedback**. See [Troubleshooting](Launcher_Troubleshooting.md) before reporting a bug.
