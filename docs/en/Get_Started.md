# Get started
<!-- asked: how do I start using Trmx Launcher | I don't know where to begin | get started help -->

This page takes you from choosing an APK to a working launcher and terminal. When you are done,
[Learn the launcher](Learn_The_Launcher.md) shows you how to move around.

## Choose the edition
<!-- asked: how do I pick the right APK edition | which APK file matches my phone | choose edition APK -->

Trmx Launcher (called Termux Launcher before 2.0) ships in three editions. They run the same launcher; they differ in Android package
name and in the package manager the shell uses. Pick one and keep its add-ons from the same family.

| Edition | Android package | Use it when |
|---|---|---|
| Termux (recommended) | `com.termux` | You want the official Termux package repositories. It replaces a standard Termux install (see [Coming from Termux](#coming-from-termux)). |
| Nix | `com.termux.launcher.nix` | You want it beside standard Termux, with packages from Nix. See [Nix: beginner's guide](Nix_Getting_Started.md). |
| VAJ (demo) | `io.vaj.tl` | You want it beside standard Termux with `pkg`, from a small APT repository that carries few packages. |

Open the [GitHub releases page](https://github.com/PickleHik3/termux-launcher/releases). The Termux
edition is tagged `vX.Y.Z`. From v1.0.0 the other two are tagged `nix-vX.Y.Z` and `vaj-vX.Y.Z`;
older releases used `vX.Y.Z-nix` and `vX.Y.Z-vaj`. Most phones need the `arm64-v8a` APK. Choose
`universal` if you do not know your phone's architecture.

Do not install one edition over another. Android treats them as different apps with separate
home directories, and an APK signed by a different Termux distribution cannot update the
installed app in place.

Add-ons (Termux:API, Termux:Styling, Termux:Boot) must be the matching builds from this project's
forks. The F-Droid add-ons do not pair with any edition.

## Install or update
<!-- asked: how do I install the APK on my phone | my update closed the running terminal | allow unknown app install -->

- Download the APK from the release and open it from Android's download notification or a file
  manager.
- If Android asks, allow that browser or file manager to install unknown apps. You can turn the
  permission off again afterwards.
- To update, install a newer APK of the same edition over the old one. Your home directory,
  packages, settings and saved Workspaces stay.

An update stops the app, so save work in running shells first. Never uninstall as an update step
unless you have a backup: Android deletes the app's private data on uninstall.

## Coming from Termux
<!-- asked: how do I switch from official Termux | Android blocked install over Google Play Termux | termux backup restore -->

The Termux edition can take over an existing Termux install, depending on where that install came
from:

- **Termux from GitHub** (the `termux/termux-app` releases page): install the Termux edition APK
  over it. Your home directory and packages stay.
- **Termux from F-Droid or Google Play**: Android refuses the install, because those builds are
  signed with a different key. Move over with a backup instead:

  ```sh
  termux-setup-storage
  termux-backup /sdcard/termux-backup.tar.gz
  ```

  Uninstall Termux, install the Termux edition, then in the launcher's terminal:

  ```sh
  termux-setup-storage
  termux-restore /sdcard/termux-backup.tar.gz
  ```

Either way, replace your add-ons with the matching builds from this project's forks.

The switch is one way. Trmx Launcher carries a higher version number than official Termux, so
Android will not install official Termux over it, even the GitHub build. To go back, take a backup
the same way, uninstall the launcher, install Termux and restore. The launcher's own settings do
not carry over.

## First launch
<!-- asked: how do I finish the first launch setup | do I need termux-setup-storage | first launch setup -->

The first start shows five short pages once. Nothing on them has to be picked: the button at the
bottom goes on, and Back goes to the page before. The terminal installs while you read; a line at the
top says when it is ready.

1. **Your phone. Your terminal.** Your Home page as it will be. Swipe up on its Dock to see a
   Workspace, where your terminals are.
2. **Choose where to start.** **Home first** opens on your Home page, **Terminal first** opens on a
   terminal with Home a swipe away, and **Terminal only** has no Home page. The picture changes as you
   tap. Later it is **Settings → System → Use Trmx as**, where the first two are called **Home
   screen** and **Terminal Home screen**.
3. **What it can do.** Tap a name to watch it: tiling, floating terminals, the CRT and TFT screens,
   pictures in the terminal, Linux apps, and voice and AI on phones that can run them.
4. **Getting around.** Three moves to try on a practice Dock: going between places, Overview, and a
   key shortcut. **Show me** plays the move first; **Skip** leaves the page. It opens again, with short
   demos, from **Settings → System → About & help → Getting around**.
5. **Ready when you are.** What was picked for you, and what installs when you finish. Tap a row to
   change it: the terminal's prompt, the look, the wallpaper, the pinned apps, and **Extras** (Linux
   apps, Voice Dictate, Read aloud, coding agents and the Assistant). **Default home app** makes the
   phone's Home button open Trmx.

A new install starts with this:

- **Home**: today's date, the weather (a clock until Trmx may know where you are) and a floating
  terminal. Drag the terminal by its top edge, or hold a card to move or remove it.
- **A Workspace**: one row of buttons in the Dock for **New terminal**, **Float pane**, **Overview**,
  **Navigation**, **Search** and **Keyboard**, with your pinned apps above it while the keyboard is
  down. The Workspace numbers, CPU, memory and battery stand at the top.

An update keeps the Dock, Home and look you have.

Everything can be changed later, in Settings or in [edit mode](Edit_Mode.md). Hint cards on Home
teach a gesture each and leave once you have done it; see [Learn the launcher](Learn_The_Launcher.md#get-help).

Then run these in your first terminal:

```sh
pkg update && pkg upgrade
```

```sh
termux-setup-storage
```

The first refreshes the Termux packages. The second asks Android for shared-storage access and
creates links to your shared folders under `~/storage`. Skip it if your tools do not need your
shared files.

## Updating from 1.x
<!-- asked: how do I update from version 1.x | why did my Dock and panes change | update from 1.x -->

The first start of a 2.0 build moves you to the Trmx desktop. Your behaviour settings, wallpaper,
Home pages and widgets, pinned apps, AI models and files stay. The look and layout start fresh: the
Dock, panes and the glass settings take 2.0's defaults. If you wrote extra keys in
`~/.termux/termux.properties`, the Dock offers to add them; see
[The Dock](Dock.md#arrange-the-dock).

## Make it your home app
<!-- asked: how do I set Trmx as my home app | I can't pick Trmx in default apps | set default home app -->

- The last page of setup offers it. Otherwise pick Trmx Launcher in Android's **Settings → Apps → Default
  apps → Home app** (the path varies a little by phone).
- To open the launcher's Settings, hold an empty spot on Home and tap **Settings**. From another
  launcher, long-press the app's icon and choose its **Settings** shortcut.

## First recovery commands
<!-- asked: how do I reload termux settings | my packages are half upgraded | reload termux settings -->

After you change files under `~/.termux`, reload them:

```sh
termux-reload-settings
```

If packages are half upgraded or commands are missing, finish the upgrade:

```sh
pkg update
pkg upgrade
```

For installation, input, layout, permission or service problems, see
[Troubleshooting](Launcher_Troubleshooting.md).
