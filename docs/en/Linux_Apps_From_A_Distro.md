# Linux apps from a distro
<!-- asked: how do I add Debian apps to my app drawer | I installed a program inside Linux but I cannot find it in the drawer | linux apps in drawer -->

A Linux system installed inside Termux (Debian, Ubuntu, Arch) can hold ordinary desktop apps, and
the launcher puts them in the app drawer for you. Install one inside the distro and it is there when
you come back, with its own name and its own icon. There is no file to write and no command to run.
A whole desktop environment (XFCE, LXQt, MATE) is listed the same way, under its own **Desktops**
group in the drawer rather than mixed in with single apps. See [Desktops](Desktops.md) to install
or remove one.

The apps open on [the Linux display](X11_Display.md), which starts by itself with the first one. Everything here was checked on a
phone, against a Debian 13 container and `proot-distro` 5.8.0.

**On the Nix edition** none of this applies: there is no `proot-distro` and no apt repository, and
graphical apps come from nixpkgs instead. Add the app and `xkeyboard-config` to your config, run
`nix-on-droid switch`, and the drawer picks them up; see
[Graphical apps](Nix_Package_Management.md#graphical-apps).

**On the VAJ edition** the screen looks the same, with two differences: its own repository carries
the graphical packages directly, so the Termux X11 repo route needs no repository step and lists no
browser (none is built for it), and the window manager is `pkg install openbox`.

## Set it up in one go
<!-- asked: how do I set up Linux apps for the first time | the setup screen says not set up yet and I do not know where to start | set up linux apps -->

**Settings → Workspace → Set up Linux apps** opens a short guide, one choice to a screen, with
a line of numbered steps along the top and **Back** and **Next** along the bottom. The row says
"Not set up yet" until the setup has run, and afterwards what you set up ("Debian with Firefox ESR,
PCManFM").

1. **Source.** **Termux's own apps** install in a minute or two and offer a smaller choice of apps.
   **A full Linux** takes longer and runs far more apps. Choosing Termux's own apps skips the next
   step.
2. **Pick a Linux.** Debian, Ubuntu or Arch Linux, Debian if you are not sure. On arm64 phones the setup installs Arch from the `menci/archlinuxarm` image, because the Docker `archlinux` image is amd64-only.
3. **Starter apps.** Tick a browser, a file manager, a text editor, an image viewer or a PDF viewer.
   Each says which app you will get, or where to get one this source does not have. A desktop is
   optional. For Termux's own apps a line above **Back** and **Next** says about how much your picks
   download and how much space they add, leaving out what is already installed.
4. **Install.** For a full Linux, type a username and a password for your account inside it first.
   **Install** opens the **Installing** screen, which shows each step, how much is downloaded and
   a log of what happens. You can leave it while it runs: a notification shows the step and opens
   the screen again, and the step's button reads **See progress** until it ends.
5. **Graphics.** Optional: run the graphics benchmark to find the smoothest way to draw on this phone, or **Skip**.

For a full Linux, the setup installs it if you have none and makes your account with the username
and password you typed. The password is used for that run only and never stored, and the
Installing screen hides it. The username is kept so the launcher knows which account your apps
belong to, which is what lets a tap on a Linux app open as you. The same run adds the fonts a fresh
Linux does not ship, adds its graphics support, and installs the apps you ticked. Drivers for your
phone's graphics chip come with the graphics benchmark.

The last step of the guide, **Graphics**, opens **Graphics acceleration**: a page where you run
the graphics benchmark, see how each way of drawing did on this phone, and pick the one Linux apps
use. See [GPU acceleration for your apps](X11_Display.md#gpu-acceleration-for-your-apps).

The Display place offers this screen by itself when it finds a distro that is not ready. Start
the setup from it and it stops asking about that distro. The offer is for distros that install with
`apt` (Debian, Ubuntu and their relatives). An Arch or Alpine distro is left alone; its apps are
still listed in the drawer, you just install them yourself from the terminal.

A first run downloads a few hundred megabytes and takes several minutes. If it stops partway,
**Try again** on the Installing screen: nothing is lost and it carries on from where it stopped.

## Install an app, and it is in the drawer
<!-- asked: how do I make an app I installed in Linux appear in the drawer | I installed mousepad inside Debian but it is not in the app drawer | new linux app drawer -->

Anything with a window will do:

```sh
proot-distro login debian
apt install -y mousepad
exit
```

Go back to the launcher and open the app drawer. **Mousepad** is there under **Linux apps**, with
its icon. The drawer looks the distro over again every time you return to the launcher, so an app
installed a minute ago is already waiting.

The tile is called what the app calls itself (*Typora*, not *Typora (Debian)*). Distro apps can be
pinned and searched like any other app.

## Opening one
<!-- asked: how do I open a Linux app from my phone home screen | the app opened inside a terminal window instead of by itself | open linux app -->

A tap opens the app on the [display](X11_Display.md), full size, and takes you to the Display
place. The display starts itself if it was not running. An app whose menu entry asks for a terminal
(a text editor, a file manager) opens in a terminal pane instead.

Some apps need a small allowance before they will run inside a distro. The launcher works that out
by itself the first time you open one, and remembers it; all you notice is a slightly slower first
start.

## Hiding the ones you do not want
<!-- asked: how do I hide a Linux app I do not use from the drawer | I tapped the cog in the app window but it did not open settings | hide linux app -->

A distro installs menu entries for helpers and viewers you may never open by hand.
**Settings → Workspace → Per app** lists the Linux apps it found; hide one
and it leaves the drawer. It is one app at a time, not a whole distro, and it holds across
restarts. Your Android apps are not in this list. To reach one app's settings from its window, tap
the pill at the right of its title bar, then the cog: Settings opens on that app's page. The
Display window's cog opens the display's settings.

Only distros installed by `proot-distro` **5.x** are read. An older installation keeps its distros
in a different place and is not listed; upgrade `proot-distro` or reinstall the distro under it.

## Running one from a shell
<!-- asked: how do I start a Linux app from the terminal command line | when I run a Linux app from the shell it says unable to open display | run linux app terminal -->

If you start a distro yourself instead of tapping a tile, two things matter and only those two:

```sh
termux-x11 :0 &
proot-distro login debian --shared-x11 -e DISPLAY=:0 -- xeyes
```

- **`--shared-x11`** lets the distro reach the display. Without it every app says *unable to open
  display*.
- **`-e DISPLAY=:0`** passes the display in. Exporting it in your Termux shell does not carry it
  across; nothing of your shell's environment does.
- **Nothing else.** You do not need `-ac` on the server, and you do not need `xauth` in the
  distro. The display accepts the connection because both sides are the same Android app.

Sound needs no setup either. The launcher's sound server listens on `127.0.0.1:4713`, and the
launcher writes `/etc/pulse/client.conf.d/termux-launcher.conf` into every distro, pointing at it
with the cookie it asks for; the setup guide also points ALSA at it through `/etc/asound.conf`.
See [Sound for Linux apps](X11_Display.md#sound-for-linux-apps). For a player started this way
to show in Android's media controls, hand it the launcher's bus as well:
`-e DBUS_SESSION_BUS_ADDRESS=unix:path=/tmp/.X11-unix/termux-launcher-bus` (it needs
`--shared-x11` too). From the drawer the launcher does both.

Apps built on Electron (Typora, VS Code, Obsidian) need `--no-sandbox` on the end of their command
when you start them this way. From the drawer the launcher takes care of it.

## When something is off
<!-- asked: how do I fix a Linux app that will not open or shows a blank tile | my linux app tile is blank and tapping it does nothing | linux app not working -->

A missing app, an app that closes at once, a blank tile or bus warnings: see
[Linux apps from a distro do not show or do not open](Launcher_Troubleshooting.md#linux-apps-from-a-distro-do-not-show-or-do-not-open).

## Writing an entry yourself
<!-- asked: how do I add my own script as a tile in the app drawer | I made a desktop file for my script but it is not in the drawer | custom app drawer tile -->

Only for an app the distro's menu does not know about: your own script, or a command you want a
tile for. Everything else is found on its own, and an entry written by hand for an app that is
already listed simply shows up twice.

The launcher reads these files from `$PREFIX/local/share/applications`:

```sh
mkdir -p $PREFIX/local/share/applications
cat > $PREFIX/local/share/applications/debian-xeyes.desktop <<'EOF'
[Desktop Entry]
Type=Application
Name=Eyes
Exec=proot-distro login debian --shared-x11 -e DISPLAY=${DISPLAY:-:0} -- /bin/sh -c 'xeyes'
Terminal=false
EOF
```

Return to the launcher and **Eyes** is in the drawer. `Icon=` takes a full path to a PNG or SVG
file (`$PREFIX` is not expanded inside one of these files), and `StartupWMClass=`, if the app has
one, is what names its window on the display. Delete the file to remove the tile; nothing inside
the distro is touched.
