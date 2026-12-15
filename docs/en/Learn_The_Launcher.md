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
- The **AI page** (off by default) stands to the left of Home page 1. See
  [On-device AI](On_Device_AI.md).
- The **Display** (optional) is a place of its own among the Workspaces for Linux apps' screen. See
  [The Linux display](X11_Display.md).

**Settings → Workspace → Workspaces** turns the stack on its side: **Beside Home** puts Workspace 1
to the right of Home's last page instead of below it.

**Settings → System → Use Trmx as** chooses **Home screen** (the default), **Terminal Home
screen** or **Terminal**. Terminal Home screen keeps every Home page but opens on Workspace 1, with
your Home pages a step away. With Terminal, Home leaves the stack and the launcher opens on your
windows. Whether the launcher is
Android's home app is a separate choice; see [Get started](Get_Started.md).

Shells keep running when you move away from them. Closing a pane ends its shell.

## What is on screen
<!-- asked: how do I get battery and clock on screen | my clock and battery are missing from the top | dock at top -->

From top to bottom:

- **Android's status bar** keeps the clock and notifications. The launcher no longer draws a
  status bar of its own: CPU, battery, weather, the clock and the rest are items you place in the
  Dock.
- **The top row** (optional): one row of the Dock standing at the top of the screen. See
  [The Dock](Dock.md#the-top-row).
- **The page**: a Home page, or the window you are on.
- **The Dock**: one bar at the bottom of every place, riding on the keyboard when it is up. It
  shows where you are (the Workspace numbers and a mark per window), your pinned apps on Home,
  status readings, and the keys that used to be the extra-keys row. See [The Dock](Dock.md).
- **The keyboard**: the launcher's own keyboard. See [Keyboard](Keyboard.md).

In landscape the Dock is a rail down one side of the screen.

## Move around
<!-- asked: how do I open the stack view | swiping the Dock does not move windows | go back to Home -->

- **The Home button** goes up to Home. Coming back from another app shows the place you left.
- **Swipe on the Dock** (anywhere but its apps) to move one pane, window or Workspace. By default
  the screen follows your finger, as Home's pages do: swipe left to bring in the window on the
  right, swipe up to bring in the Workspace below. **Settings → Gestures → Swipe direction**
  switches to **Directional**; **Swipe on the Dock to move** turns the swipe off.
- **Tap a Workspace number** in the Dock to go there. After the number of the Workspace you are on
  stands a mark per window: tap one, or slide along them, to change window.
- **The four-arrow button** in the Dock: flick it to move to the next pane that way, hold it for
  Overview, tap it for navigation mode.
- **Hold the Dock** for **Overview**: the whole stack at once, a row per Workspace and a card per
  window. Tap a card to go there. See [Overview](Panes_Windows_And_Sessions.md#overview).
- **Hold a finger still on a pane's edge**, or on the gap between two panes, to step to the
  neighbouring pane, or to the Workspace above or below. Keep holding to keep stepping.
- **Swipe sideways across a terminal's text** to move one window. A scroll, a text selection or a
  program using the mouse keeps its own drag. **Settings → Gestures → Swipe on the terminal to
  switch windows** turns this off.

## Change how it looks: edit mode
<!-- asked: how do I change my wallpaper | I cannot start editing my Home screen | change Dock keys -->

Everything you can see is changed where it is, in **edit mode**: the glass and colours, the
wallpaper, Home's pages and widgets, the Dock's rows and keys, the keyboard's size. Settings holds
only behaviour.

Open edit mode by holding an empty spot on Home and tapping **Edit**, or with **Edit** in
Overview. Then tap the thing you want to change and its card rises from the bottom. See
[Edit mode](Edit_Mode.md).

## Try these first
<!-- asked: how do I open the app drawer | I cannot find the Terminal app anywhere | copy terminal text -->

- Hold an empty spot on Home: **Edit**, **Widgets**, **Wallpaper**, **Float terminal** and
  **Settings**.
- Swipe up on empty Home for the app drawer.
- Open a terminal: tap **Terminal** in the drawer, or go down to Workspace 1.
- Tap Search in the Dock for the command palette: apps, actions, contacts and open windows in one
  list. See [Command palette and actions](Command_Palette_And_Actions.md).
- Swipe up-right on **Ctrl** (the Trmx key), let go, then press **Enter** for a new pane. Swipe and
  hold instead to see every shortcut. See [Keyboard shortcuts](Keyboard_Shortcuts.md).
- Hold on terminal text to select and copy it. In a full-screen program such as htop or nvim, the
  same hold makes your finger the mouse. See [Touch, links and clipboard](Touch_Links_And_Clipboard.md).

## The keyboard
<!-- asked: how do I bring up the keyboard | the keyboard will not appear when I tap terminal | hide keyboard -->

Tap a terminal to bring the keyboard up. On a Workspace the keyboard has a short handle at its top:
tap it to put the keyboard away, or drag it. With the keyboard down, its top edge peeks from the
bottom of the screen; tap it or pull it up to bring the keyboard back.

**Settings → Keyboard & input → Keyboard** chooses **Trmx's** (the default), **Your phone's** or
**None**. Swipe up on Enter to dictate; see [Voice input](Voice_Input.md). Everything else about
typing is on [Keyboard](Keyboard.md).

## Optional components
<!-- asked: how do I get extra tools | the AI feature is missing | install extras -->

None of these are needed for the launcher and terminal:

- **Termux:API**: install the build from the same edition family when scripts need Android APIs.
- **Termux:Styling**: its colour schemes and `~/.termux/font.ttf` still work. The launcher's own
  font picker is **Settings → Workspace → Terminal fonts**; see [Terminal fonts](Terminal_Fonts.md).
- **Shizuku** or root: optional privileged access, used for example by double-tap to lock. See
  [Permissions and Shizuku](Shizuku.md).
- **On-device AI**: local models under **Settings → AI features → On-device AI**. See
  [On-device AI](On_Device_AI.md).
- **Shell setup:** run `setup-launcher` at the first prompt. It installs the flake template and
  switches; `setup-toolkits` then chooses which toolkits are installed. See
  [Nix getting started](Nix_Getting_Started.md) and [Nix package management](Nix_Package_Management.md).
  `setup-nvim` sets up Neovim with the distro of your choice (AstroNvim by
  default, NvChad, LazyVim, kickstart or stock) with OSC 52 clipboard, line wrap and, on AstroNvim
  and NvChad, a colour scheme generated from the wallpaper palette on a transparent background.
  `:MaterialTransparent off` gives you solid Material surfaces instead.

## Get help
<!-- asked: how do I send feedback to the team | I cannot find the help or user guide -->

A few hint cards on Home each teach one gesture (hold the Dock for Overview, slide along the window
marks, hold empty Home for edit mode) and leave once you have done it. **Settings → System →
Tips** brings them back.

**Settings → System → About & help** has **Help** for where you are, **Getting around** (short
demos of moving about), **Documentation** (these guides), **Ask on Discord** and **Send
feedback**. See [Troubleshooting](Launcher_Troubleshooting.md) before reporting a bug.
