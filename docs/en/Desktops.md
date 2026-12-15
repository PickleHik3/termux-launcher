# Desktops
<!-- asked: how do I add a desktop to my phone | my desktop app won't open from the app drawer | install desktop -->

A desktop is a whole Linux desktop (a panel, a menu, windows) running on your phone, opened like any
other app. You install it from Settings, open it from the app drawer, and remove it from its own
settings page. There is nothing to paste into a terminal.

Desktops are Linux apps, so they need [the Linux display](X11_Display.md) and are listed alongside
[Linux apps from a distro](Linux_Apps_From_A_Distro.md).

## Which desktops you can install
<!-- asked: how do I install XFCE on my phone | I installed LXQt but it says not installed | which desktop can I use -->

- **XFCE**
- **LXQt**
- **MATE**
- **Plasma** (its X11 desktop)

Each one shows **Install** or **Installed**. Several can be installed side by side; only one runs
at a time.

## Install one
<!-- asked: how do I install a desktop from settings | my desktop install failed and I see an error in the terminal | try again install -->

Go to **Settings → Workspace → Desktops** and tap **Install** on a desktop. A small terminal opens
under the row so you can watch it work, and the row says **Installed** when it finishes. You can
leave the page while it runs: the install carries on. If it fails, the terminal stays open with the
error and the row offers **Try again**.

A desktop you set up before this page existed shows as **Installed** too.

If you use the [set-up guide](Linux_Apps_From_A_Distro.md#set-it-up-in-one-go) on Termux's own
apps, its desktop step is a choice from this same list, or none.

## Desktops inside a container
<!-- asked: how do I remove a desktop inside a container | I cannot find the install button for my container desktop | container desktop settings -->

A desktop you installed inside a `proot-distro` container is listed as installed, under the name of
its distro. Its row opens its settings, but it has no **Install** or **Remove**: manage those from
the container.

## Open one
<!-- asked: how do I open a desktop from the app drawer | I tried opening two desktops at once and it stopped the first one | open desktop full screen -->

An installed desktop is in the app drawer with your Linux apps. Tap it to open it. Opening a second
desktop while one is running asks "Stop XFCE and open LXQt instead?", so the phone's memory is not
spent on two at once.

Closing a desktop's window ends the desktop, and a desktop that ends closes its window. Apps you
open inside a desktop stay inside it.

Hold a desktop's mark and lift on **Maximise** to give it the whole screen (in a split, the same
from its pane card). **Back** leaves full screen, and a swipe up from the bottom edge shows
the extra keys for a moment.

## Display and Graphics
<!-- asked: how do I change my desktop display to X11 | my desktop window looks wrong after changing graphics | desktop display settings -->

Each desktop's settings page has two rows.

- **Display** chooses where it opens: **Default** (follow the main Display setting), **X11 Display**
  or **Wayland Display**, where it opens as a normal window you can split beside a terminal.
- **Graphics** chooses how it draws. It follows the main graphics setting until you pick another,
  so you can try one desktop on one choice and a second desktop on another. See
  [GPU acceleration for your apps](X11_Display.md#gpu-acceleration-for-your-apps).

A graphics choice that does not suit a desktop is never a trap: change it back here without
opening the desktop.

## Remove one
<!-- asked: how do I delete a desktop from my phone | I removed a desktop but my files are still there | remove desktop app -->

Open the desktop's settings page and tap **Remove**. You are asked first, and if the desktop is
running it is stopped.

Remove takes away what the desktop brought and nothing you installed yourself. A program that
another installed desktop or your starter apps use stays.

**Also delete its settings** is off by default. Leave it off and the desktop comes back as you left
it if you install it again. Turn it on for a clean slate.

## Which desktops are not offered
<!-- asked: how do I install Hyprland on my phone | why can't I get Plasma Wayland to work | Hyprland not supported -->

**Hyprland** and **Plasma's Wayland desktop** are not offered, and cannot be. They need direct
access to the phone's graphics hardware, and Android gives no app that access. Putting them in a
container does not change that, because the container runs on the same phone with the same limit.
**Plasma's X11 desktop** works and is in the list.
