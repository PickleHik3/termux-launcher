# Get started
<!-- asked: how do I start using Trmx Launcher | I don't know where to begin | get started help -->

This page takes you from choosing an APK to a working launcher and terminal. When you are done,
[Learn the launcher](Learn_The_Launcher.md) shows you how to move around.

## Choose the edition
<!-- asked: how do I pick the right APK edition | which APK file matches my phone | choose edition APK -->

Trmx Launcher (called Termux Launcher before 2.0) ships in four editions. They run the same launcher; they differ in Android package
name and in the package manager the shell uses. Pick one and keep its add-ons from the same family.

| Edition | Android package | Use it when |
|---|---|---|
| Termux (recommended) | `com.termux` | You want the official Termux package repositories. It replaces a standard Termux install (see [Coming from Termux](#coming-from-termux)). |
| Trmx | `io.trmx.tl` | You want it beside standard Termux with Termux's own packages, on a 64-bit phone. A pre-release edition from 2.0.0-pre.13 on. |
| Nix (retires with 2.0) | `com.termux.launcher.nix` | You already use it. It gets no updates after 2.0: see [Moving to the Trmx edition](Moving_To_Trmx.md). |
| VAJ (retires with 2.0) | `io.vaj.tl` | You already use it. It gets no updates after 2.0: see [Moving to the Trmx edition](Moving_To_Trmx.md). |

Open the [GitHub releases page](https://github.com/PickleHik3/termux-launcher/releases). The Termux
edition is tagged `vX.Y.Z`. The others put their name in front: `trmx-vX.Y.Z`, `nix-vX.Y.Z` and `vaj-vX.Y.Z`;
older releases used `vX.Y.Z-nix` and `vX.Y.Z-vaj`. Most phones need the `arm64-v8a` APK. Choose
`universal` if you do not know your phone's architecture (the Trmx and VAJ editions have none).

Do not install one edition over another. Android treats them as different apps with separate
home directories, and an APK signed by a different Termux distribution cannot update the
installed app in place.

Add-ons (Termux:API, Termux:Styling, Termux:Boot) must be the matching builds from this project's
forks: for the Trmx edition, the releases whose tag starts with `trmx-`. The F-Droid add-ons do not pair
with any edition.

## Install or update
<!-- asked: how do I install the APK on my phone | my update closed the running terminal | allow unknown app install -->

- Download the APK from the release and open it from Android's download notification or a file
  manager.
- If Android asks, allow that browser or file manager to install unknown apps. You can turn the
  permission off again afterwards.
- To update, install a newer APK of the same edition over the old one. Your home directory,
  packages, settings and saved Workspaces stay.

An update stops the app, so save work in running shells first. Never uninstall as an update step:
Android then deletes your home folder and everything you installed.

## Back up your home folder and packages
<!-- asked: how do I back up my home folder | does termux-backup save my files | back up everything in Termux | termux backup restore | I want to uninstall without losing my files -->

Uninstalling the app, or clearing its storage in Android's settings, deletes your home folder and
everything you installed. **`termux-backup` alone does not save your files**: it saves the installed
packages (`$PREFIX`) and leaves your home folder out. The Nix edition has no `termux-backup`; there,
[take your files along](Moving_To_Trmx.md#3-take-your-files-along) shows how to save your own files. In the
other editions a full backup is two files:

```sh
termux-setup-storage
```

Allow the access Android asks for, then:

```sh
termux-backup /sdcard/termux-packages.tar.gz
tar -czf /sdcard/termux-home.tar.gz -C ~ .
```

Before you uninstall anything, check that both files can be read to the end. Each line must print
`good`:

```sh
tar -tzf /sdcard/termux-packages.tar.gz > /dev/null && echo good
tar -tzf /sdcard/termux-home.tar.gz > /dev/null && echo good
```

- If `tar` named a file in an error while saving, that file is not in the backup.
- Copy both files to a computer or another safe place as well.
- `termux-backup` refuses to write over a file that is already there. For a newer backup, use a new name.
- The home file can hold SSH keys and passwords, and apps with access to your files can read it. Delete
  both files from the phone once you no longer need them.
- Your shared files, the ones under `~/storage`, are not in the backup. They stay on the phone.

**To restore**, on the same phone or one with the same kind of processor, in the same edition:

```sh
termux-setup-storage
```

```sh
termux-restore /sdcard/termux-packages.tar.gz
tar -xzf /sdcard/termux-home.tar.gz -C ~
```

- `termux-restore` replaces everything installed: a package you added after the backup is gone. It does
  not touch your home folder; the `tar` line does, and writes over files of the same name.
- Then stop the app and open it again: hold its icon, tap **App info**, then **Force stop**. Until you do,
  `launcherctl`, `tai`, `tlstore` and `termux-x11` can be missing or refuse to work. **Restart launcher** in
  Settings is not enough.

The launcher's own settings are not in these files. **Export settings** saves those; see
[Backup & restore](Launcher_Settings.md#backup--restore). To move to the Trmx edition, follow
[Moving to the Trmx edition](Moving_To_Trmx.md) instead: packages of one edition do not run in another.

## Coming from Termux
<!-- asked: how do I switch from official Termux | Android blocked install over Google Play Termux | go back to official Termux | version downgrade error -->

**Back up first, whichever way you go:** make the
[two backup files](#back-up-your-home-folder-and-packages) in your current Termux, and check them. What
comes next depends on where that Termux came from:

- **From GitHub** (the `termux/termux-app` releases page), **0.118.3**: install the Termux edition APK
  over it. Your home folder and packages stay.
- **From GitHub, 0.119.0 beta 3**: Android refuses, because its version number is higher than the
  launcher's. Move over with the backup, below.
- **From F-Droid**: Android refuses, because that build is signed with a different key. Move over with the
  backup, below.
- **From Google Play**: Android refuses for the same reason, and its packages are made differently from
  the ones here. Bring over your home folder only, and install your programs again with `pkg install`.
  This way has not been tried.

**Moving over with the backup:**

1. Check that both backup files are good and that you have a copy off the phone. The next step deletes
   your home folder and packages.
2. Uninstall Termux and its add-ons (Termux:API, Termux:Styling and the others).
3. Install the Termux edition, open it and wait until the terminal is ready.
4. [Restore both files](#back-up-your-home-folder-and-packages), then force-stop the app and open it again.

Whichever way you came, replace your add-ons with the matching builds from this project's forks.

**Going back to official Termux.** Android will not install an official build with a lower version number,
such as 0.118.3, over the launcher. Make the two backup files in the launcher, check them, uninstall it,
install Termux and restore both there. The launcher's own settings do not carry over.

**Keep official updates away from the launcher.** An official GitHub build with a higher version number,
such as 0.119.0 beta 3, does install over the launcher and takes its place. If an updater app such as
Obtainium follows `termux/termux-app`, remove that entry.

## First launch
<!-- asked: how do I finish the first launch setup | do I need termux-setup-storage | first launch setup -->

The first start shows five short pages once, then a short practice. Nothing on the pages has to be
picked: the button at the bottom goes on, and Back goes to the page before. The terminal installs
while you read; a line at the top says when it is ready.

1. **Your terminal, right on Home.** Short films of what the launcher does: tiled and floating
   terminals, the CRT and TFT screen effects, images in the terminal, Linux apps, voice and app
   sorting. Swipe through them, or go on.
2. **Use as.** What the Home button opens. **Home screen** opens your Home page, with your terminals a
   swipe on the Dock away. **Terminal first** opens your terminals, with your Home page a swipe
   away. **Terminal only** keeps your old launcher. Later it is **Settings → System → Use as**.
3. **Terminal text.** The font and its size, on a sample of a terminal.
4. **AI options.** On this phone, with an API key from a service such as Groq, or not now. Dictation
   and Read aloud are not part of it: each asks for its own small download the first time you use it.
5. **Review setup.** What you picked, and what else the launcher can wear or install: the look,
   the wallpaper, the Dock and Linux apps. Tap a row to change it.

**Guided practice** then starts by itself, on the launcher as it is: a few made-up windows, and a
card that says the next move. **Show me** makes the move for you and **End practice** leaves it. When
it is over those windows close and your own layout opens; a program you started among them stays. Left
alone it ends by itself, and then a terminal you typed in stays too. It starts again from
**Settings → System → About & help → Getting around**.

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
- To open the launcher's Settings, touch and hold an empty area of Home and tap **Settings**. From another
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
