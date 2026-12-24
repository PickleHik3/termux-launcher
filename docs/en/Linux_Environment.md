# The environment Linux apps get
<!-- asked: how do i see the environment variables linux apps use | i cannot find where the shell variables are shown | environment variables list -->

The launcher sets a few environment variables so Linux apps find its displays, its sound and the
graphics chip. This page lists every one, what it is for and when it is set. **Settings › Workspace
› Linux apps › Environment** shows the shell and app ones with what each holds right now.

## Every shell
<!-- asked: how do i make every new shell get the display | my new terminal does not know the wayland display | shell display variables -->

Every shell gets these, whichever it is (bash, zsh, sh, fish) and however it was opened (a terminal
window, ssh, Termux:Boot):

| Variable | Value | What it is for |
|---|---|---|
| `XDG_RUNTIME_DIR` | `$TMPDIR`, else the prefix's `tmp` | The folder programs keep their sockets in. One for every shell, so programs started from different shells find each other (Herdr, the Wayland display). |
| `WAYLAND_DISPLAY` | the socket's path | The launcher's Wayland display, for Linux apps started from a shell. Set while it runs and **Connect new shells** is on (**Settings › Workspace › Linux apps › Startup**). |
| `DISPLAY` | `:0`, `:1`… | The X display, for X11 apps started from a shell: X11 Display, or the Wayland display's Xwayland. Set while one runs and **Connect new shells** is on. |
| `MESA_VK_WSI_DEBUG` | `sw` | Set while the Wayland display runs. See below. |

### `MESA_VK_WSI_DEBUG=sw`
<!-- asked: how do i turn off mesa wsi debug sw | my games lost half their frames per second | disable sw wait -->

With `sw`, Mesa's Vulkan drivers wait for the GPU to finish each frame, then hand it to the
Wayland display through shared memory. Android's GPU drivers cannot tell the
display when a frame handed over as a GPU buffer is finished. Without `sw` the display may show a
half-drawn frame, or almost none of a steady animation.

The cost is one copy of each frame. Apps that draw at the screen's refresh rate lose little. An app
that draws as fast as it can loses its headroom above that rate: a full-screen OpenGL test went from
169 to 92 frames a second. Only Mesa reads this variable: the Turnip driver for Adreno GPUs, and
Zink. Other Vulkan drivers ignore it.

The Turnip in the launcher's Mesa add-on (**mesa-wayland-egl** in the store) tells the Wayland
display when each frame is finished, so under the Wayland display it ignores `sw`: a Vulkan app
skips the wait and hands its frames over as GPU buffers, and the display shows each one once it is
finished. Apps opened from the app drawer use that Turnip; a shell keeps the one from the
`mesa-vulkan-icd-freedreno` package. OpenGL apps through Zink hand their frames over the same way
when `LIBGL_KOPPER_DRI2=1` is set, as it is for apps on the **Adreno driver**; without it they go
through shared memory.

Turn it off with the switch on the Environment page, or with `MESA_VK_WSI_DEBUG=` in a file of your
own (below).

### Sound
<!-- asked: how do i get sound from linux terminal apps | no sound from linux terminal apps | linux app sound -->

A terminal window, a background task (Termux:Boot, an app's command) and a Linux app from the app
drawer also get these while **Sound** is on (**Settings › Workspace › Audio**), `pulseaudio` is
installed and you have no PulseAudio setup of your own. A shell over ssh finds the same server
through the prefix's PulseAudio client file.

| Variable | Value | What it is for |
|---|---|---|
| `PULSE_SERVER` | the launcher's sound server | Linux apps play through the launcher's sound server. |
| `PULSE_COOKIE` | its cookie file | The key that server asks for. |
| `DBUS_SESSION_BUS_ADDRESS` | the launcher's bus | Apps find the session bus the launcher runs, when `dbus-daemon` is installed. |
| `TERMUX_LAUNCHER_DISTRO_BUS` | the same bus, as a distro sees it | A distro's login takes the launcher's bus with it. |

## Where they live
<!-- asked: how do i find the environment file location | my exported variable disappeared after display restarted | environment file path -->

The launcher writes the variables to one file, each with a comment saying what it is for:

```
$PREFIX/etc/termux-launcher/environment
```

It rewrites the file whenever a display starts or stops. A new shell reads it through
`$PREFIX/etc/profile.d/termux-launcher-env.sh` (bash, zsh and sh) or
`$PREFIX/etc/fish/conf.d/termux-launcher-env.fish` (fish). A line in this file fills its variable only
when the shell does not already have one, so a value you export yourself stays.

### Your own values
<!-- asked: how do i add my own environment values | the launcher keeps overwriting my config file | custom environment values -->

Put your own in `~/.config/environment.d/`: any file ending in `.conf`, one `NAME=value` per line,
the same folder and form a Linux desktop uses. New shells read these files in name order, after the
launcher's, and your values win.

- An empty value removes a variable: `MESA_VK_WSI_DEBUG=`.
- A value may use `$VAR` and `${VAR:-default}`. A value in single quotes is taken as it is.
- Lines starting with `#` are comments.

The Environment page's switches write `~/.config/environment.d/90-termux-launcher.conf`. Keep your
own values in another file, because the launcher rewrites that one.

### Other shells
<!-- asked: how do i read launcher variables in another shell | nushell does not pick up the launcher environment | other shell variables -->

Another shell can run the reader and read its answer. It prints `NAME=value` for each variable to
set and `-NAME` for each to remove:

```sh
sh $PREFIX/libexec/termux-launcher/environment --env
```

For nushell, for example, add this to `env.nu`:

```nu
sh $"($env.PREFIX)/libexec/termux-launcher/environment" --env | lines | where ($it | str contains "=") | parse "{name}={value}" | reduce -f {} {|it, acc| $acc | upsert $it.name $it.value } | load-env
```

## Apps opened from the app drawer
<!-- asked: how do app drawer apps get their environment | apps from the drawer miss important variables | app drawer environment -->

An app opened from the app drawer, or with `launcherctl linux-app open`, starts from the launcher
rather than a shell. It gets the variables for the display it opens on, plus the ones below. The
per-app settings (**Settings → Workspace → Per app**) choose which of them apply.

### Display and toolkits
<!-- asked: how do i force wayland for my gtk app | my qt app opens on x11 instead of wayland | app display backend -->

| Variable | Value | What it is for |
|---|---|---|
| `WAYLAND_DISPLAY` | the socket's path | The Wayland display. An app sent to X11 gets a name that leads nowhere, so it cannot pick Wayland by itself. |
| `DISPLAY` | `:n` | The X display the app opens on. |
| `GDK_BACKEND` | `wayland,x11` (`x11` or `wayland` when the app is sent to one) | GTK apps try Wayland first, then X11. |
| `QT_QPA_PLATFORM` | `wayland;xcb` (`xcb` or `wayland`) | Qt apps try Wayland first, then X11. |
| `SDL_VIDEODRIVER` | `x11` | Only for an app sent to X11: SDL apps open on X11. |
| `MOZ_ENABLE_WAYLAND` | `1` or `0` | Firefox, when it is sent to Wayland or to X11. |
| `ELECTRON_OZONE_PLATFORM_HINT` | `wayland` or `x11` | Electron apps, when they are sent to Wayland or to X11. |
| `GDK_SCALE`, `GDK_DPI_SCALE` | the scale | A desktop's GTK apps at the desktop's scale. |
| `XCURSOR_SIZE` | pixels | A desktop's pointer at the desktop's scale. |
| `XCURSOR_PATH`, `XCURSOR_THEME` | your icon folders, then the prefix's; `Adwaita` | Apps from the prefix find a pointer theme: yours when you have one, else Adwaita when it is installed. |
| `MOZ_USE_XINPUT2` | `1` | Firefox reads touch as touch, not as a mouse, in Touch mode. |
| `GTK_IM_MODULE`, `QT_IM_MODULE`, `XMODIFIERS` | `fcitx`, `@im=fcitx` | Text fields tell the launcher when they take focus, so the keyboard shows. |
| `DBUS_SESSION_BUS_ADDRESS` | the launcher's bus | Apps find the session bus the launcher runs. |

### Graphics
<!-- asked: how do i switch to cpu rendering for an app | my vulkan app uses the wrong graphics driver | app graphics driver -->

Each app gets the variables for the graphics it runs with, chosen in **Graphics acceleration** or in
its own settings:

| Variable | What it is for |
|---|---|
| `MESA_LOADER_DRIVER_OVERRIDE` | Which Mesa OpenGL driver draws: `zink` (OpenGL on Vulkan, on the GPU) or `llvmpipe` (on the CPU). |
| `GALLIUM_DRIVER` | The same for Mesa's Gallium drivers: `llvmpipe`, or `virpipe` for the virgl server. |
| `LIBGL_ALWAYS_SOFTWARE` | `1`: draw on the CPU. |
| `VK_ICD_FILENAMES`, `VK_DRIVER_FILES` | Which Vulkan driver the loader uses: Turnip (`freedreno`, the Mesa add-on's own when it has one), or the wrapper over the phone's own driver. |
| `TU_DEBUG` | Turnip's options: `noconform`, plus `flushall,syncdraw` where a GPU needs them. |
| `LIBGL_KOPPER_DRI2` | `1`: Zink hands its frames to Wayland windows as GPU buffers, through the Vulkan driver (with the launcher's Mesa add-on). |
| `LIBGL_KOPPER_DISABLE`, `LIBGL_DRI3_DISABLE` | `1`: the virgl profile's own way of presenting. |
| `MESA_GL_VERSION_OVERRIDE`, `MESA_GLES_VERSION_OVERRIDE`, `MESA_NO_ERROR` | The OpenGL versions the virgl profile reports, and fewer checks. |
| `MESA_VK_WSI_DEBUG` | `sw` with Turnip under the Wayland display (as for shells, above); `blit` with the wrapper on Mali. |
| `MESA_VK_WSI_PRESENT_MODE` | `mailbox` with the wrapper on Mali. |
| `LD_LIBRARY_PATH` | The Mesa add-on's libraries first, when the add-on is in use. An add-on from before 26.3.3 is used only with the same Mesa version. |

Start an app from a terminal with `TL_NO_HOST_BUFFERS=1` in front of its command to keep it
drawing into its own buffers instead of the ones the launcher lends it. That costs the app a copy on every frame; it is for finding out
whether lending is behind a problem.

### Desktops
<!-- asked: how do i set the desktop session type | sway will not start in the desktop world | desktop session variables -->

A desktop started from **Desktops** gets these besides, in the world it runs in (the prefix or a
distro):

| Variable | Value | What it is for |
|---|---|---|
| `XDG_SESSION_TYPE` | `x11` | Tells the desktop's pieces what kind of session they are in. |
| `XDG_CURRENT_DESKTOP` | from the desktop's session file | Which desktop runs, for apps and settings that follow it. |
| `XDG_DATA_DIRS` | `$PREFIX/local/share` first | A desktop in the prefix lists the apps the launcher's store installs in its menu. |
| `XDG_RUNTIME_DIR` | a folder of its own | A desktop in a distro gets its own; one in the prefix shares the shells' (above). |
| `WLR_RENDERER`, `WLR_ALLOCATOR` | `pixman`, `shm` | Sway or labwc draws into the launcher's window. A value you set wins. |
