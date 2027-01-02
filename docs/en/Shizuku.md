# Permissions and Shizuku
<!-- asked: how do I see all launcher permissions? | I do not understand why the launcher needs so many permissions -->

This page lists every permission Trmx Launcher asks for and what it uses each one for, then
explains Shizuku and root, the optional ways to let the launcher read system information Android
normally hides. Both live under **Settings → System → Permissions & services**.

## Permissions
<!-- asked: how do I allow wallpaper access? | the weather widget keeps asking for my location | default home app -->

**Settings → System → Permissions & services** has two groups. **Permissions**: **Files and media**,
**Wallpaper access**, **Notification access**, **Accessibility service**, **App notifications** and
**All app permissions** (Android's own page). **Connected services**: **Shizuku** and
**Termux:API**. A permission is asked for when a feature first needs it; turn down the ones for
features you do not use.

| Permission | What it is for |
| --- | --- |
| Default home app | Trmx Launcher as the home screen. Set it in Android's settings (**Apps → Default apps → Home app**). |
| Approximate location | The Dock's Weather item and the Weather widget, and only while no location is picked. Tap the Dock's weather, then **Allow location**. To do without the permission, tap the Weather widget and pick a city. |
| Microphone | [Dictation](Voice_Input.md), in the terminal and in the Assistant's text field, while it listens; and the Dock's [**Sound bars**](Dock.md#status-items-and-the-popover), if you turn them on. |
| Contacts | Finds your contacts in the [command palette](Command_Palette_And_Actions.md). |
| Notification access | Notification dots, the notification and media widgets, media controls, the Assistant's [summary of what you missed](On_Device_AI.md#ask-what-you-missed) and, if you choose apps for it, **Settings → Home → Notification history**, which `launcherctl notifications` reads. See [Notifications](Notifications.md). |
| Notifications (app notifications) | The launcher's own notices, and messages and progress sent from the shell (`launcherctl notify`, `launcherctl progress`, the OSC 99 escape). |
| Wallpaper access | Lets the glass bars blur the system wallpaper; without it they render flat. Setup offers it beside the Look you pick; Solid does not need it. |
| Set wallpaper | The wallpaper picker's Home and Lock wallpapers, and `launcherctl wallpaper set`. See [Wallpaper](Wallpaper.md). |
| Calendar | The built-in Agenda and Calendar widgets, asked when you place one. |
| Bind app widgets | Android widgets on Home pages; Android asks when you place one. |
| Change audio settings | `launcherctl volume`. |
| Vibrate | Haptic feedback and `launcherctl vibrate`. |
| Files and media / All files access | Shell access to shared storage (`termux-setup-storage`). With it the keyboard's paste key can also offer your newest screenshot. |
| Accessibility service | [Home gestures](Launcher_Settings.md#gestures) that lock the screen or pull down notifications or quick settings. It does nothing else, and Shizuku or root can do the same without it. |
| Internet and network state | Everything online: package downloads, the weather, an online AI model, model and font downloads, and any program you run. |
| Battery optimisation exemption, wake lock, display over other apps, start at boot, install packages | As in Termux: keeping sessions alive, `termux-wake-lock`, Termux:Boot scripts and installing APKs from the shell. |
| Uninstall apps, set alarms | **Uninstall** in an app's menu, and finding your phone's clock app. |
| Run commands (`RUN_COMMAND`) | Lets other apps run commands in the launcher's shell, as in Termux. Its name follows the edition: `com.termux.permission.RUN_COMMAND`, `io.trmx.tl.permission.RUN_COMMAND`, `com.termux.launcher.nix.permission.RUN_COMMAND`, or `io.vaj.tl.permission.RUN_COMMAND`. |
| Display server (`X11_DISPLAY`) | Lets the display server started from your shell show its screen in the launcher. Only apps signed like the launcher can hold it. |

`READ_LOGS`, `DUMP`, `WRITE_SECURE_SETTINGS` and `PACKAGE_USAGE_STATS` are declared as in Termux and
can only be granted over ADB. The launcher does not ask for `QUERY_ALL_PACKAGES`.

## What the launcher uses Shizuku for
<!-- asked: how do I see CPU and memory in Dock? | my pane titles never show the open file | CPU and process details | can I use root instead of Shizuku -->

Shizuku is optional. The launcher, terminal, dock, panes, workspaces and app launching all work
without it. With it, the launcher can:

- **Show CPU and process details.** The Dock's CPU and Memory items open a small system
  monitor. Shizuku lets it read CPU and per-core activity, load average, detailed memory and a real
  list of processes.
- **Name what runs in each pane.** Window titles can show a process name or an editor's open file and
  use measured CPU activity for the working indicator.
- **Lock the screen, or pull down notifications or quick settings,** with a
  [gesture on Home](Launcher_Settings.md#gestures).
- **Lift Android's limit on background programs**, which can stop Linux apps and shells. See
  [Linux apps or shells stop on their own](Launcher_Troubleshooting.md#linux-apps-or-shells-stop-on-their-own).
- **Run catalogue tools as the shell user** through the [privileged lane](#the-privileged-lane),
  which is how tlstore's `btop` sees the whole phone.

Root can stand in for Shizuku for all of this. The gestures also work with the **Accessibility
service** alone. With neither Shizuku nor root, basic memory use still comes from Android; CPU can show `--`, old readings are
marked `stale`, and the process list is absent.

## Setting it up
<!-- asked: how do I start Shizuku without root? | Shizuku will not start after I reboot my phone | install Shizuku app -->

Shizuku lets an app use selected system APIs with the privileges of ADB or root, after you approve
that app. Root is not required: Shizuku can start through Wireless debugging.

1. Install the Shizuku app.
2. Start its service through Wireless debugging or root. Follow the
   [official Shizuku setup guide](https://shizuku.rikka.app/guide/setup/).
3. In Trmx Launcher, open **Settings → System → Permissions & services → Shizuku**.
4. Tap **Request Shizuku permission** and approve the Shizuku dialog. The row is there while Shizuku
   still needs your permission.

On a rooted phone Shizuku is not needed: allow Trmx Launcher in your root manager when it asks.

## The Shizuku page
<!-- asked: how do I turn off privileged features? | I do not see Backend status on Shizuku page | Backend status READY | use root instead of Shizuku -->

**Settings → System → Permissions & services → Shizuku** opens **Shizuku and root**:

- **Backend status** says what is running now: **Using Shizuku**, **Using root**, **Shizuku needs your
  permission**, **Shizuku is not running**, **Root was denied**, **Not available on this phone** or
  **Off**.
- **Use** chooses what the launcher may use. **Automatic**, the default, takes Shizuku when it is
  running and otherwise root. **Shizuku** and **Root** use only that one, and **Off** turns every
  privileged feature off.
- **Request Shizuku permission** asks Shizuku for the permission again.
- **Let launcherctl restart the phone** lets scripts ask for a restart, recovery or bootloader. It is
  off until you turn it on.

### The privileged lane
<!-- asked: how do I run btop as shell user? | btop says it cannot see the real disks | privileged lane status -->

The **Privileged lane** section lets tools from the tlstore catalogue that are marked to need it
start as Android's shell user from a terminal session. `btop` is one: it can then see every process,
the real disks and the network.

- **Lane status**: **Running as shell**, **Running through root**, **Connecting to Shizuku…**,
  **Shizuku isn't running**, **Shizuku permission missing**, **Root is not available** or **Off**.
- **Allow catalog tools to run as shell via Shizuku or root** (on by default). Off, every request from the
  terminal is refused.

## rish in the terminal
<!-- asked: how do I use rish in terminal? | rish commands fail with permission denied | rish shell helper -->

`rish` is Shizuku's shell helper. It gives commands in the terminal an ADB-privileged shell, which
can read system process data and run tools outside the app sandbox. Its `RISH_APPLICATION_ID` must
match the installed edition: `com.termux`, `io.trmx.tl`, `com.termux.launcher.nix` or `io.vaj.tl`.

If `rish` does not start, its second file, `rish_shizuku.dex`, is usually missing or old:

1. In Shizuku, export the terminal files again (`rish` and `rish_shizuku.dex`).
2. Copy both into the same folder of your `$PATH`, and make `rish` executable: `chmod +x "$(command -v rish)"`.
3. At the bottom of `rish`, set `RISH_APPLICATION_ID` to what `echo $TERMUX_APP__PACKAGE_NAME` prints.
4. Run `rish -c id` once and allow it in Shizuku's prompt.

## Troubleshooting

### Shizuku is unavailable after a reboot
<!-- asked: how do I start Shizuku after reboot? | Shizuku stops working every time I restart phone | start Shizuku after reboot -->

A Wireless debugging start does not survive a reboot. Start Shizuku again, then open **Settings → System → Permissions & services → Shizuku** so the launcher checks again. Until then, with
**Use** on **Automatic**, the launcher uses root if the phone has it, and otherwise does without.

### Permission is denied or the prompt does not appear
<!-- asked: how do I fix Shizuku permission denied? | the Shizuku prompt never shows on my screen | request Shizuku permission -->

Open the Shizuku app and check Trmx Launcher's authorisation. Grant it there, or reset an earlier
denial, then tap **Request Shizuku permission** again. Check that **Use** is
**Automatic** or **Shizuku**.

### The stats card shows `--`, `stale`, or no processes
<!-- asked: how do I make stats card show CPU? | my process list is empty and CPU shows dashes | test privileged backend -->

Without Shizuku or root connected, CPU use and the process list stay empty: Android does not share
them with apps. With one connected, CPU percentages need two samples, and the process list is sampled only while the card is open, so
leave it open for a few seconds. If it does not recover, check that **Backend status** says
**Using Shizuku** or **Using root**, restart Shizuku, and try **Settings → System → Diagnostics → Test privileged backend**.

### btop says the lane isn't there
<!-- asked: how do I enable privileged lane for btop? | btop cannot run because the lane is missing | allow catalog tools shell -->

Shizuku must be running and Trmx Launcher granted in it, and **Allow catalog tools to run as shell
via Shizuku or root** must be on. **Lane status** names what is missing.

### btop lists only its own processes
<!-- asked: why does btop only show btop? | btop process list is empty except itself | btop cannot see other apps -->

Shizuku started through root, and on some phones Shizuku itself, cannot see other apps'
processes. Start Shizuku through Wireless debugging instead, or on a rooted phone set **Use** to
**Root**. Some root tools still keep btop to its own processes.
