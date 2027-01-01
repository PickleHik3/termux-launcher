# Linux apps

How graphical Linux apps, their display and their sound work now, for someone changing that code. What the user sees is in
[the guide](../en/X11_Display.md), why it is so in [the decisions](#decisions), the words in
[the glossary](../glossary/wallpaper-linux-apps-terminal.md). Change this page in the commit that changes what it says.

There are two ways to the screen, and the user picks one (`LinuxDisplayBackend`). With **Wayland** (on screen: Windows) the launcher is the compositor, and
each app's window is a pane. With **X11** (on screen: Single screen) an X server shows all apps in one pane. Both can run at once. X11 gets fixes only.

## Before you change it

- **The compositor is in another process** (`:linuxwindows`), and every call to it is `oneway`. Nothing may wait for it: results come back as calls.
  Its crash ends the Linux apps and not the home screen.
- **Binding does not start it.** Only the launch of an app creates the host (`WaylandAppRunner`), so a phone without Linux apps never pays for the process.
- **A graphics driver can freeze the whole phone.** Automatic uses one that passed the test on this phone, or the one this phone already used before there was a test, else
  software (`GraphicsEvidence`). `GraphicsGuard` writes down which driver is at work before it is used. Never pick one by the chip's name.
- **Lend only the one public colour format.** Another one on a layer crashed Android's own display service, and the whole screen with it.
- **A lent buffer goes back only after the screen has let go of it** (`LentHolds`), or the app draws into what is being shown.
- **A refusal is normal.** Every fast way falls back to a copy, on the phone at hand, without a word.
- **Every shell gets the same environment**, from one file (`ShellEnvironment`). One group of shells with another `XDG_RUNTIME_DIR` once started a second copy of a
  user's program. A new variable also goes on [its guide page](../en/Linux_Environment.md), which a test checks.
- **A Linux app looks like any app to the catalogue**, under a package name of its own (`X11Apps`). Ask `isLinuxApp` before asking Android about it.
- **The user's own sound setup is theirs.** `StepAside` looks first, and then the launcher starts and writes nothing.

## Parts

| Part | Owns |
|---|---|
| `wayland-host/` (Rust) | The compositor, on a patched smithay. `UPSTREAM.md` there lists each patch and why |
| `app/wayland/LinuxWindowsService` | Its process |
| `app/wayland/LinuxWindowsController` | The launcher's side: which window is in which pane |
| `app/wayland/LinuxLayers`, `LinuxLayerPolicy` | Which windows stand on a layer of their own |
| `app/wayland/WaylandAppRunner`, `app/x11/X11LinuxAppRunner` | Opening an app. The second builds the environment for both |
| `app/x11/DisplayServer`, `X11DisplayHostController`, `x11-server/` | The X server: its life, the link to it, and its Java half |
| `app/x11/LinuxAppCatalog`, `ProotDistro` | The installed apps, from their desktop files, in the prefix and in distros |
| `app/x11/DesktopCatalogue` | The whole desktops on offer. Adding one is one entry |
| `app/sound/LauncherSound`, `MediaBridge` | One sound server for everything, and Linux players as Android media |

## A frame's way to the screen

1. **At rest, a layer.** A window that stands still, whole and opaque, and keeps drawing, gets a surface of its own that the compositor fills. The launcher then draws nothing for its frames.
2. **With lent buffers, no copy.** The app draws into a buffer the host owns, which the layer shows as it is.
3. **In motion, a view.** Whatever moves or covers the window puts it back on its `TextureView` first. The layer keeps its last frame until the view has a new one.

Layers and lent buffers share one budget, 1/64 of the phone's memory, 32 to 128 MB (`LinuxLayerBudget`, and the same sum in the host). Short memory drops every layer.

## The keyboard, the clipboard and the finger

- A text field in front raises the keyboard through `LinuxTextFieldPolicy`, and [`KeyboardOwner`](wall-and-workspaces.md#the-keyboard) lowers it.
- Linux apps get what was copied in Android only while a Linux window has the focus. What a Linux app copies goes to Android at any time (`LinuxClipboardBridge`).
- Touches go to the window as they come, not at the next frame (`c7656d5eaf`).

## Sound

The launcher runs one PulseAudio server for its shells, Linux apps and distros. Comments in `app/sound` cite these rules by number.

1. It starts when something may first want sound, as the launcher's own child, and never ends by itself when idle.
2. It puts out sound through AAudio, and through OpenSL where that does not load. Its start-up file is the launcher's. Termux's is not touched.
3. If it ends, it is started again at once. After 3 ends in 60 s it stays down until the next need.
4. Everyone finds the same server: shells by `PULSE_SERVER`, others by a file for the client library, a distro by a file the launcher writes there. Files the user wrote are never changed.
5. The port for distros is on loopback and asks for a cookie, because every Android app can reach it.
6. Set-up gives a distro the bridge from ALSA.
7. With a PulseAudio set-up of the user's own, the launcher starts and writes nothing.
8. A plain server that some program started by itself is replaced.
9. One session bus runs beside it, for media players.
10. A shell helper tells of players as they come, change and go. Nothing polls.
11. The player that began to play last is shown as Android media. Its picture comes from a local file only.
12. Audio focus is held while anything plays. For the first 3 s it only asks others to be quieter, so a short alert pauses nobody's music. After a short loss of focus it resumes what it paused; after a lasting one, nothing.
13. There are two switches, Sound and Media controls. Sound off takes everything down and removes what was written.
14. The server lives on when the terminal service stops: its folder is not the one that service empties.

## What must stay fast

- **Copy what changed**, as up to eight rectangles and not the one around them (`a24c5cf0a0`). The same for X11 (`c0647ab76e`).
- **An open menu must not cost a copy of its window for each frame** (`db5f77da51`, `TreeDamage`).
- **The host runs with the launcher's priority**, bound as important. Otherwise it sat on the slow cores (`9f9a54921b`).
- **Poll nothing.** The compositor ticks with the screen, sound helpers wait on their process, and a desktop's end is waited for (`94d80c5cee`).

## Building

`scripts/build-wayland-host.sh` builds the compositor. `-Pwayland=false` leaves it out for a quick build, and `-Px11Server=false` the X server.

## Decisions

| For | Read |
|---|---|
| A window at rest on its own layer | [0058](../adr/0058-linux-windows-at-rest-own-a-layer.md), [0062](../adr/0062-windows-with-shadows-rounded-corners-or-a-content-subsurface-stand-on-their-own-layers.md) |
| Lent buffers | [0059](../adr/0059-linux-apps-draw-into-buffers-the-host-owns.md), [0060](../adr/0060-lent-buffers-on-every-turnip-adreno-and-on-mali-through-the-wrapper.md), [0061](../adr/0061-virgl-apps-draw-into-cpu-writable-lent-buffers.md) |
| A driver only once it is tested here | [0072](../adr/0072-a-graphics-driver-is-used-once-this-phone-has-tested-it.md) |
| One runtime folder | [0036](../adr/0036-every-shell-shares-one-runtime-folder.md) |
| The Display's own place | [0055](../adr/0055-the-display-has-a-place-of-its-own.md) |
