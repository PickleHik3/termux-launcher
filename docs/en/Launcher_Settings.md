# Settings map
<!-- asked: how do i open settings | settings page wont open | open settings -->

This page lists every group in Settings, in the order they appear, with what each holds and a link
to the page that explains it.

From 2.0, Settings holds behaviour only: anything you can see (glass, colours, sizes, the
wallpaper, the Dock's rows and keys) is changed where it is, in [edit mode](Edit_Mode.md). Settings
is grouped by place: **Home**, **Gestures**, **Workspace**, **AI**, **Keyboard & input**
and **System**. **Edit**, above them, opens edit mode.

Open Settings by touching and holding an empty area of Home and tapping **Settings**, from the command palette,
or from the **Settings** shortcut on the app icon in another launcher. Settings opens on its search
field, which finds any setting and every edit-mode control, and shows whether a switch is on or off.
**Finish setting up** stands above the groups only while something needs you: a setup that stopped, or
pieces your Linux apps are missing. Tap it to finish, or to stop being told.
**Changed settings** (under System) lists every setting moved from its default, each with its
reset.

## Home
<!-- asked: how do i set a wallpaper | home settings are hidden | wallpaper parallax -->

"Home pages, icons, drawer and notifications".

- **Home pages**: **Lock Home layout** keeps icons and widgets from being moved by
  accident. See [Lock Home](Home_Screen_And_Apps.md#lock-home). The **AI page** switch is under
  [AI](#ai) › **Assistant**.
- **Icons and labels**: **Labels**, **Label size**, **Two-line labels**, **Label shadow**,
  **Folders**, **Monochrome icons**, and **Icon pack**, which opens edit mode. See
  [Home screen and apps](Home_Screen_And_Apps.md).
- **Drawer and search**: **Drawer** (grid, icon size, columns, rows, the A–Z column, the keyboard,
  categories and hidden apps), **Auto-open keyboard** and **Reset usage ranking**. See
  [App drawer](Home_Screen_And_Apps.md#app-drawer).
- **Notifications**: **Notification dots** and **Notification history**. See
  [Notifications](Notifications.md).
- **Wallpaper**: **Wallpaper parallax**. See [Wallpaper](Wallpaper.md#parallax).

While **Use as** is **Terminal only**, Home's settings are hidden and one line says Home is off.

## Gestures
<!-- asked: how do i set swipe up | gestures do nothing on home | dock swipe direction -->

"Swipes and taps on the Dock, Home and terminal".

- **Dock**: **Button hints** (hold a Dock button such as Fit panes to see what it does), **Swipe on the
  Dock to move** and **Swipe direction** (**Natural** or **Directional**). See [The Dock](Dock.md#moving-with-the-dock).
- **Home**: what a swipe up, swipe down, double tap and two-finger swipes on Home's free space do.
  Each can open the command palette or the app drawer, go to the Workspace, open a floating
  terminal, open an app you pick, or, with the accessibility service or Shizuku on, pull down
  notifications or quick settings or lock the screen. **More gestures** is there until one of those two is
  on, and says how to get them.
- **Workspace**: **Swipe on the terminal to switch windows**.

## Workspace
<!-- asked: how do i add linux apps | terminal font is too small | workspaces beside home -->

"Windows, terminals and Linux apps".

- **Windows**: **Workspaces** (**Below Home** or **Beside Home**) and **Fold panes into tabs**.
  See [Workspaces, windows and panes](Panes_Windows_And_Sessions.md).
- **Terminals**: **Scrollback**, **Bell**, **Command status on the cursor**, **Terminal fonts** ([Terminal fonts](Terminal_Fonts.md)),
  **TUI app themes** ([Tools that follow the terminal colours](Look_And_Themes.md#tools-that-follow-the-terminal-colours)),
  **Clipboard & compatibility** (what programs may read, and the keyboard resize workaround) and **Terminal core**
  (**Termux** or **libghostty**, for builds that have it; see
  [Graphics, protocols and compatibility](Terminal_Kitty_Protocols.md)).
- **Linux apps** (builds with the display): **Set up Linux apps**, **Display server**, **One Linux app
  at a time**, **Desktops**,
  **Per app**, **Resolution and scaling**, **Graphics acceleration**, **Startup**, **Environment**
  and **Fixes**. See [The Linux display](X11_Display.md), [Desktops](Desktops.md) and
  [The environment Linux apps get](Linux_Environment.md).
- **Audio**: **Sound** for the terminal and Linux apps, and **Media controls** in notifications. See
  [Sound for Linux apps](X11_Display.md#sound-for-linux-apps).
- **Search**: **Search apps from the terminal**, **App search prefix**, **Open the only match** and **Glance in search**. See
  [Command palette and actions](Command_Palette_And_Actions.md).
- **Camera cutout**: **Camera cutout** (**Automatic** or **Custom**) and **Room around the camera**.

## AI
<!-- asked: how do i use ai assistant | online assistant wont answer | assistant settings | how do I turn off the AI page | how do I turn on the AI page -->

**Features**: the Assistant, dictation, Read aloud and the others, each with what it does and where it
runs. **Assistant** opens its own page, which starts with **AI page**: the switch that adds the Assistant
as a page left of Home and your Workspaces, or takes it away. **Models**: a row for each model you have, **Add a model**, and which goes first. The rest is under
**Advanced**.
See [On-device AI](On_Device_AI.md). With an online model the Assistant can also
[run commands for you](On_Device_AI.md#let-the-assistant-run-commands).

## Keyboard & input
<!-- asked: how do i change keyboard layout | keyboard wont show up | key sound -->

- **Keyboard**: **Trmx's**, **Your phone's** or **None**.
- **Shortcuts**: **Leader** and **Shortcut keys**. See [Keyboard shortcuts](Keyboard_Shortcuts.md).
- **Launcher keyboard**: **Keyboard layout**, **Edit layout**, **Layouts and keys**, **Height and
  key spacing** (opens edit mode), **Keyboard style**, **Key sound**, **Key preview** and **Vibrate
  on keypress**. See [Keyboard](Keyboard.md).
- **Dock**: **Dock layout** opens Edit Dock, and **Button names** shows a small name under each icon. See [The Dock](Dock.md).
- **Voice**: **Dictation**. See [Dictation](Voice_Input.md).
- **Hardware keyboard** and, in builds with the display, **Input** for Linux apps.

## System
<!-- asked: how do i set trmx as home | launcher feels slow | animation speed -->

- **Use as**: **Home screen**, **Terminal first** or **Terminal only**. See
  [Learn the launcher](Learn_The_Launcher.md#home-and-workspaces).
- **Default home app** opens Android's own choice, to make Trmx your home screen or stop using it.
- **Show in Recents when not the default launcher** keeps Trmx in the Recents screen while another
  app is your home screen.
- **Vibration**: **Allow vibration** covers the launcher and its keyboard; **Launcher vibration** is
  the tick as you slide over the Dock and the app index.
- **Battery & performance**: **Reduce idle activity** and **Effects** (**Low memory**, **Balanced**
  or **Full**); under **Glass**, **Glass refraction** and **Live blur**; under **Motion**,
  **Animation speed**. Each glass switch says what you get when it is on and what you give up when it
  is off. See [Look and themes](Look_And_Themes.md#effects).
- **This app**: **Backup & restore**, **Permissions & services**, **Diagnostics**, **About & help**
  and **Changed settings**.
- **Setup progress** shows what is still being set up, and **Run setup again** asks the first
  launch's questions over.
- **Tips** brings back the hint cards on Home and the pictures on the Dock's buttons.
- **Restart launcher**, under **Diagnostics**, reloads the launcher's screens; terminal sessions keep
  running.

### Language
<!-- asked: how do i change the app language | the launcher is in the wrong language | is there a german or russian translation | what languages does it support -->

Trmx is in English, German, Spanish, French, Portuguese and Russian, and follows your phone's
language. To give the launcher a language of its own, on Android 13 or newer, open Android's own
settings for the app (**App info**) and tap **Language**. Settings here has no language row. On an
older Android it always follows the phone. Any other language shows English.

### Backup & restore
<!-- asked: how do i backup settings | how do I back up my settings | import settings wont work | export settings | does the backup include my files -->

"Move your setup to another phone": **Export settings** saves your launcher setup to one `.zip`
file (it suggests Downloads), and **Import settings** restores it, on this phone or a new one, on
any edition.

The file holds:

- the launcher's settings: the look, the Dock, the drawer, pinned and hidden apps, the keyboard,
  the terminal, the display, on-device AI settings, terminal font choices and Shizuku switches;
- your config files in `~/.termux`: `termux.properties`, `colors.properties`, `font.ttf`,
  `font-italic.ttf`, `fonts.conf` and your own files in `fonts.d/`,
  `termux-launcher-bindings.conf`, `keyboard/layout.xml`, `launcher-theme.properties`,
  `app-categories.conf`, `shell`, and the `theme-templates/`, `workspaces/` and `background/`
  folders, plus `~/.config/termux/termux.properties`;
- the keyboard's label font, and the home and lock screen pictures you set from the launcher.

It leaves out your home folder, installed packages, tokens and API keys, usage history, the
clipboard, notification history and widgets. A file over 20 MB is left out of the export.

**It is not a backup of your files.** Uninstalling the app deletes your home folder and everything you
installed; to keep those, follow
[Back up your home folder and packages](Get_Started.md#back-up-your-home-folder-and-packages).

Importing replaces your current launcher settings and restarts the launcher, which closes open
terminals. Afterwards, add your widgets again, grant the permissions the launcher asks
for, and pick your downloaded terminal font again so it downloads on this phone.

#### Earlier states
<!-- asked: undo everything the assistant changed | go back to my old launcher setup | the assistant changed my launcher and i want it back | restore earlier state -->

Before a chat of the Assistant's changes the launcher, the launcher saves itself. **Earlier states** lists the ten newest, with the
chat's title and the time; tap one and then **Go back**. What that chat changed is put back, and what you changed again yourself
since stays. The list is there once something was saved.

One you or an agent saved by name, with [`launcherctl state save`](LauncherCtl.md#state), puts all of the settings, the Dock, the pinned apps, Home's pages, the layouts
and the wallpapers back to how they were then. Either way the launcher is saved as it is first, so you can come back.
Chats, models and accounts are not part of a state.

#### AI models
<!-- asked: how do i export ai models | ai model import failed -->

Downloaded on-device AI models are too large for the settings file, so they have their own rows.
**Export AI models** shows how many models you have and how much space they take, and copies them
into a folder you pick (it opens in Documents). It makes a `Termux Launcher models` folder there,
with one folder per model: chat models, speech-to-text, voice output, embedding and image models
alike, each with every file it needs. The copy runs in the background with a notification you can
cancel from; a model already saved there at the same size is skipped, so running it again finishes
an export that was cut short.

**Import AI models** adds them back, on this phone or a new one: pick the `Termux Launcher models`
folder (or one model's folder inside it). Each model returns under its own name with its
settings, so the features that used it pick it up again. A model already on the phone is left as
it is. The same folder import is under **AI → Add a model**, in the link bar's menu.

Import your settings first, then your models.

### Permissions & services
<!-- asked: how do i fix action needed | shizuku keeps disconnecting | wallpaper access -->

"Access and connected services": **Files and media**, **Wallpaper access**, **Notification
access**, **Accessibility service**, **App notifications**, **All app permissions**, then
**Shizuku** and **Termux:API**. An **Action needed** badge is a status, not a failure; fix it only
if you want the feature that needs it. See [Shizuku](Shizuku.md).

### Diagnostics
<!-- asked: how do i export logs | launcher keeps crashing | log level -->

"Logs and troubleshooting", the one place for logging: **Log level** (the launcher's),
**Termux:API log level** (shown while Termux:API is installed), **Log keyboard input**,
**Motion log** (page changes and resizes, for bug reports), plugin and crash alerts, **Test privileged backend**, **Process limit** (whether Android stops the launcher's
programs past its limit, and with Shizuku a way back to Android's default), **Copy diagnostics**, **Export logs**,
**Restart launcher** and **Clear logs**. Diagnostics can contain device, package and path details; review them before posting. See
[Troubleshooting](Launcher_Troubleshooting.md).

### About & help
<!-- asked: how do i send feedback | guide page wont open | documentation page wont open | app version -->

"Guides and app information": **Help** (the in-app help), **Guide** (a page of pictures and short
clips, in your browser), **Ask on Discord**, **Getting around**, **Send feedback**, **Version and build**, **What's new**, **Open-source
licenses**, **Source code** and **Donate**. When reporting a bug, include the version and edition, Android
version, device architecture and the shortest steps to reproduce it. See
[Learn the launcher](Learn_The_Launcher.md#get-help).
