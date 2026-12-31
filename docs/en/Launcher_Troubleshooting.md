# Troubleshooting
<!-- asked: how do I fix a problem without losing my files | I uninstalled the app and now my files are gone | do not uninstall -->

Start with the symptom below. Avoid uninstalling the app, or clearing its storage, as a generic fix:
Android then deletes your home folder and everything you installed, and nothing brings them back
except [a backup you made before](Get_Started.md#back-up-your-home-folder-and-packages).

## An APK will not install or update
<!-- asked: how do I install the right APK edition | app not installed error when I try to update | wrong signing certificate | app conflicts with another package | INSTALL_FAILED_UPDATE_INCOMPATIBLE or shared user -->

Check all three identities:

1. **Edition:** the Termux edition is `com.termux`, the Trmx edition `io.trmx.tl`, the Nix
   edition `com.termux.launcher.nix`, the VAJ edition `io.vaj.tl`.
2. **Signing family:** Termux, its launcher build, and add-ons must use compatible signatures.
3. **Architecture:** most current phones use `arm64-v8a`; use `universal` when unsure and available.

Android messages such as "App not installed" or an incompatible-update error commonly mean the
package name matches but the signing certificate does not. Download the matching APK from the
[official project releases](https://github.com/PickleHik3/termux-launcher/releases). Do not uninstall
the existing app until its files are
[backed up](Get_Started.md#back-up-your-home-folder-and-packages).

**It still conflicts, and Termux is not installed.** An add-on from another source is usually left
behind. Termux:API, Termux:Boot, Termux:Float, Termux:Styling, Termux:Tasker and Termux:Widget share
an identity with the Termux edition, and Android refuses the launcher while one signed by someone
else is there. Uninstall the add-on, then install the launcher.

## The first shell or bootstrap does not finish
<!-- asked: how do I start the failsafe shell | first bootstrap never finishes and shell will not open | long press failsafe -->

Keep the app open and allow the first bootstrap extraction to complete. Ensure the device has free
internal storage. If a shell opens but package metadata is incomplete, run:

```sh
pkg update
pkg upgrade
```

If the shell you chose cannot start, its pane stays open and shows why: press Enter there to open Bash.
If the terminal cannot start at all, long-press the app icon and use the **Failsafe** shortcut. A
failsafe shell avoids normal startup files so you can repair `.bashrc`, `.zshrc`, Fish config, or
other shell initialisation.

## Shared-storage files are missing
<!-- asked: how do I access shared storage files | my downloaded files are missing from storage | termux setup storage -->

Run:

```sh
termux-setup-storage
```

Approve Android's prompt, then check `~/storage`. Also open **Settings → System → Permissions & services →
Files and media** and resolve its status if needed. Android shared storage is separate from Termux's
private home directory.

## The keyboard is missing or the wrong keyboard opens
<!-- asked: how do I change the on screen keyboard | no keyboard shows up when I tap a field | keyboard not working -->

Open **Settings → Keyboard & input → Keyboard** and choose **Trmx's**, **Your phone's** or **None**.

Also check:

- **Settings → Keyboard & input → Hardware keyboard → Hide on-screen keyboard**, which hides it while a
  hardware keyboard is connected;
- whether the keyboard was switched off with the **Keyboard on/off** action, so a tap no longer
  raises it: tap the keyboard mark at the bottom of the screen, or the Dock's **Keyboard** button, to
  turn it back on;
- **Settings → Workspace → Clipboard & compatibility → Keyboard resize workaround** for Android-keyboard overlap;
  and
- the independently remembered portrait and landscape keyboard heights.

If a custom layout fails, temporarily move `~/.termux/keyboard/layout.xml`, reload settings, and test
the bundled layout:

```sh
mv ~/.termux/keyboard/layout.xml ~/.termux/keyboard/layout.xml.disabled
termux-reload-settings
```

More in [Keyboard](Keyboard.md).

## Pane or window actions are unavailable
<!-- asked: how do I get to a workspace from home | pane actions are greyed out on my home page | go to workspace -->

Pane and window actions work on the Workspace in front. On a Home page there is no pane to act on:
go down to a Workspace first (the Home button, or swipe up on the Dock's Workspace numbers).

## A shortcut reaches the shell instead of the launcher
<!-- asked: how do I fix a shortcut that opens the shell | my launcher shortcut starts the terminal instead | key inspector bindings -->

Most launcher shortcuts start with the leader (see [Keyboard shortcuts](Keyboard_Shortcuts.md)),
and a custom binding can override a default. Open the command palette and use **Key inspector**,
then inspect:

```text
~/.termux/termux-launcher-bindings.conf
```

Compare it with the example under `~/.termux/launcher/examples/`. Reload after editing:

```sh
termux-reload-settings
```

## A saved Workspace did not resume a program
<!-- asked: how do I resume a saved workspace program | my workspace saved state is gone after reloading | workspace not a checkpoint -->

A saved Workspace is a layout, not a process checkpoint. Opening one from Overview's Saved row
starts its programs again from the beginning, and neither a program's state nor its scrollback is
kept. Claude Code, Codex and OpenCode do come back in their conversation once their hooks are set up:
run `launcherctl agent install-hooks`, then save the Workspace again. See
[Saved Workspaces](Panes_Windows_And_Sessions.md#saved-workspaces).

Deleting a saved Workspace removes its file but does not close running shells.

## App search does not start
<!-- asked: how do I start app search from the shell | typing the search prefix does nothing in the terminal | app search prefix -->

Search is designed for an idle shell prompt. Confirm the current prefix under **Settings →
Workspace → Search → App search prefix**; `%` is the default. Check that **Search apps from the
terminal** above it is on. If the prefix conflicts with shell input, choose a different single
character, or turn **Search apps from the terminal** off to type the prefix like any other character.

For browsing without terminal input, tap **Search** in the Dock, or add the **A–Z** item to the Dock
in edit mode ([The Dock](Dock.md#az)).

## CPU, memory, weather, media, or notifications are missing
<!-- asked: how do I add weather to the dock | the dock shows no cpu or memory readings | dock status items -->

These readings are status items in the Dock. In edit mode, tap the Dock, then **Edit Dock**, and drag
the one you want from **Widgets** onto the Dock. If it is there but shows a dash, check
**Settings → System → Permissions & services**:

- CPU use needs Shizuku or root connected ([Shizuku](Shizuku.md)): Android hides it from apps, so
  without them it stays a dash. Memory works without either;
- weather needs either a place picked (tap the Weather widget or item when it has none) or location
  access;
- notifications need **Notification access**;
- media information depends on an active Android media session; and
- the list of busy apps needs Shizuku or root too.

Weather data is provided by Open-Meteo. See [The Dock](Dock.md#status-items-and-the-popover) and
[Notifications](Notifications.md).

## The launcher uses CPU or battery while it sits idle
<!-- asked: how do I reduce battery use while idle | the launcher drains battery while sitting on screen | reduce idle activity -->

Turn on **Settings → System → Reduce idle activity**, then leave the launcher on screen and check
again. [What it changes](Look_And_Themes.md#reduce-idle-activity) is on the look page.

If idle cost stays high with it on, something else is drawing. A shell producing output
keeps the terminal repainting, and so does a long-running agent or job holding a window in its
working state. Check what the visible session is running before treating it as a launcher problem.

## Blur, wallpaper colors, or transparency look wrong
<!-- asked: how do I make the glass blur work | transparency looks flat on my home screen | wallpaper access permission -->

Open [edit mode](Edit_Mode.md) and test against the real home screen.

- Video and Shader wallpapers play only with **Live blur** on (Settings → System → Glass); with it off they stay still, and glass blurs only the wallpaper.
- GPU blur requires Android 12 or later; older Android versions use a simpler surface.
- Without **Wallpaper access** (Settings → System → Permissions & services) the glass bars render flat.
- **Colours from wallpaper**, on the Global card, changes the generated palette, while the
  opacity controls decide how much wallpaper remains visible.
- Full-screen TUIs may need a resize after font or surface geometry changes.

See [Look and themes](Look_And_Themes.md).

## A page change looks wrong
<!-- asked: how do I record a page change problem | switching pages looks broken on my screen | motion log dump -->

Turn on **Settings → System → Diagnostics → Motion log**, repeat the page change once, then run
`launcherctl motion-log dump` and attach the lines to your report.

## A font change is ignored
<!-- asked: how do I apply a new terminal font | my chosen font is not showing in the terminal | reload settings -->

The terminal resolves font configuration in this order:

1. active directives in your `~/.termux/fonts.conf`;
2. `~/.termux/fonts.d/*.conf`, including the picker-managed `10-launcher.conf`; and
3. `~/.termux/font.ttf`, Termux:Styling, or Android monospace.

A higher item can override the picker. Open **Terminal fonts** (**Settings → Workspace → Terminal fonts**, or run **Terminal fonts** from the command palette) to see the managed state.
**Use font.ttf / Termux:Styling** removes only `10-launcher.conf`, and so does picking a font in
Termux:Styling.

After manual changes, run:

```sh
termux-reload-settings
```

The terminal reports configuration errors and uses safe fallbacks instead of refusing to start.

## Shizuku features do not work
<!-- asked: how do I connect shizuku to the launcher | shizuku permissions are not granted | grant shizuku connection -->

Shizuku is optional. Start its service, then open **Settings → System → Permissions & services → Shizuku**
and grant the requested connection. If you use `rish`, its `RISH_APPLICATION_ID` must match the
installed edition: `com.termux`, `io.trmx.tl`, `com.termux.launcher.nix` or `io.vaj.tl`.

Loss of Shizuku must not stop ordinary terminal, dock, pane, workspace, or app-launch behaviour.
More in [Permissions and Shizuku](Shizuku.md#troubleshooting).

## On-device AI does not start or a client cannot connect
<!-- asked: how do I fix the ai connection refused error | on device ai says connection refused | tai status endpoint -->

Open **Settings → AI** and check what each feature uses, the model in memory on its own page under **Models**, and
**Local API**. Then run:

```sh
tai doctor
tai status
tai runtime
tai models
```

- **The CLI cannot connect, or `Connection refused`.** Open Trmx Launcher once after installing
  so it writes `~/.launcherctl/endpoint` and `~/.launcherctl/token`, check the port in the endpoint
  file, and run `tai status`.
- **401 Unauthorized.** Refresh your client with the current value from `~/.launcherctl/token`, or
  turn off **Require API token** for localhost use. LAN access always requires the token. If the
  token leaked, tap **Settings → AI → Advanced → Local API → API base URL**, then **Recreate token**.
- **The model is not found.** Finish downloading or importing it, then check `tai models`; the
  request must use the exact id.
- **`model_not_loaded`.** Turn on **Local API → Load models automatically**, or run `tai load MODEL_ID`.
- **The model does not load, or the GPU load crashes.** Check `tai runtime` and `tai logs`, then
  try `tai load MODEL_ID --cpu`. Under **Advanced** on a feature's page, **Answers look wrong? Use the CPU** does the
  same for that feature.
- **Not enough memory.** Close other apps, choose the CPU, or use a smaller model.
- **An MNN model replies with repeated characters.** Run `tai load MODEL_ID --fresh`.
- **Tools are ignored.** Check that the model lists `tool_use` in `tai models`.
- **Image or audio rejected.** Use the model's `-vision` or `-audio` id from `/v1/models`.
- **A gated download fails with "needs a token".** Accept the model's terms on huggingface.co, then
  tap **Add token**.

To report a problem, use **Settings → AI → Advanced → Share diagnostics log**: loads, evictions,
failures, the runtime history and the last crash, with no prompts or replies. More in
[On-device AI](On_Device_AI.md) and [LauncherCtl API](LauncherCtl_API.md).

## Dictation does not hear or type
<!-- asked: how do I enable voice dictation | the microphone permission is missing for voice input | install speech model -->

- **The voice key opens Google's (or another) recognizer.** Dictation's **Runs on** is set to
  **Android**: you chose it, there or when the first dictation asked. Tap a speech model under **Runs on** in
  **Settings → Keyboard & input → Dictation**.
- **Dictation's Runs on list has only Android.** No speech model is installed. Tap **Add a model**
  there, or open **Settings → AI → Add a model → Speech**.
- **Microphone permission.** The first dictation asks for the microphone. Refusing uses the Android
  recognizer instead, but not when you picked an online service under **Runs on**: then it only says
  **Microphone access denied**. To allow it later, open Android's app settings for Termux
  Launcher → **Permissions** → **Microphone**.
- **Nothing heard.** Start speaking just after the sound, hold the phone nearer, and avoid single
  very short words. If you speak softly, set **Mic sensitivity** to **High**. In a noisy room try
  **Parakeet**.
- **Phrases appear that you did not say.** On **Mic sensitivity: High**, a TV or people nearby can
  be heard. Set it back to **Normal**.
- **Media playing.** Dictation does not pause music or videos, and the microphone hears them, so
  **Stop after silence** may never fire. Pause the media while you dictate.
- **The dictation stops when the keyboard hides.** A dictation from the voice key belongs to the
  keyboard. Use the **Dictation** key to dictate with the keyboard down.
- **Memory.** A speech model and a cleanup model can be loaded at once. If the runtime runs short,
  the dictation stops with **Dictation stopped: …**. Close other apps, use
  **TinyASR**, the smallest model, or turn **Tidy dictation** off. A shorter **Unload after** frees the speech model sooner
  between dictations.
- **The text is "Kept as heard" every time.** Check that **Tidy dictation** is on and that the tick under
  **Runs on** on its page is before a model (on a phone with 6 GB of RAM or less, Automatic means **Raw
  text**). Dictations under four words are always kept as heard, and commands follow fixed rules.

More in [Dictation](Voice_Input.md).

## Text to speech is silent or refuses
<!-- asked: how do I install a voice output model | text to speech is completely silent | voice model missing -->

- **No Read aloud in the selection toolbar.** This phone cannot run a voice model. Where it can,
  Read aloud is always there, and offers the download the first time.
- **`tts_model_not_installed`.** No voice model is installed. Get it from **Add a model
  → Read aloud**.
- **`tts_audio_busy`.** A call or another app holds the phone's audio. Try again in a moment.
- **`tts_voice_not_found`.** Use a [voice](Text_To_Speech.md#the-voice-models) of a model you have installed, or an
  OpenAI voice name.
- **`tts_input_too_long`.** `/v1/audio/speech` takes up to 4,096 characters; split the text, or use
  `tai speak`, which takes up to 20,000.
- **`tts_files_missing` or `tts_load_failed`.** The download is incomplete or damaged. Delete the
  voice model on its page under **Models** and download it again.
- **Nothing is heard.** Check the media volume; the voice follows it, not the ringer volume.
- **Non-English text sounds wrong.** The voice models read English only.

More in [Text to speech](Text_To_Speech.md).

## fastfetch does not start after tlstore install
<!-- asked: how do I fix fastfetch library error | fastfetch exits with libandroid-glob.so missing | tlstore install fastfetch -->

If `fastfetch` exits immediately with a message about `libandroid-glob.so` not being found, the
installed binary was built for another edition. Each edition installs under its own path, and
`fastfetch` finds its libraries through a path fixed when it was built.

Run `tlstore install fastfetch` in the edition you are using; it installs the build for that
edition, or tells you that none is published for it yet. Delete `~/.local/bin/fastfetch` first if
you want a clean check. The Termux `fastfetch` package still works; it just sends only the first
frame of an animated logo.

## The Linux display will not start, or apps cannot reach it
<!-- asked: how do I start the linux display server | linux apps cannot open the display socket | termux x11 display -->

The display window hides its
**Start display** button until the keyboard layouts are installed:
`pkg install x11-repo xkeyboard-config` (on pacman, `pacman -S xkeyboard-config`).

- **"No display is running" although you started one.** The server exits before it opens a port
  when the keyboard layouts are missing; install `xkeyboard-config`. Run `termux-x11 :0` in the
  foreground to read its message.
- **Apps say they cannot open the display, though the server is running.** X programs look for the
  display's socket in `$PREFIX/tmp`. If your shell sets `TMPDIR` somewhere else, a server started
  from that shell puts its socket there and no program finds it; start the server with
  `TMPDIR=$PREFIX/tmp termux-x11 :0`, or leave `TMPDIR` alone. A socket left behind by a server that
  has exited causes the same symptom; remove it from `$PREFIX/tmp/.X11-unix/`.
- **A black display.** Turn on **Settings → Workspace → Fixes → Compatibility drawing**
  (the server's `-legacy-drawing`).
- **Apps cannot open the display from a proot.** Log in with `--shared-x11`, and check
  `echo $DISPLAY` inside.
- **The whole phone freezes when a Linux app opens.** On some GPUs (reported on a Mali-G52, the
  Moto G15) an app opening OpenGL through the virgl server hangs the phone; only a forced restart
  (hold the power button) brings it back. The launcher uses software rendering on those
  phones and says so in **Graphics acceleration**, and the benchmark tries only software there;
  the other profiles stay under **Advanced**, with the warning. On any other phone, a forced restart
  while a graphics driver was at work makes the launcher stop using that driver and tell you;
  picking it again on the page asks first. To keep acceleration for everything else and run one app in software, turn that
  app on under **Draw in software** on the same page (from a terminal:
  `env -u GALLIUM_DRIVER code-oss`). Electron apps (Code-OSS among them) started from the app
  drawer under a virgl profile get `--disable-gpu` on their own.
- **Nothing is accelerated.** `glmark2-es2` names the renderer in its first lines; `llvmpipe`
  means a profile variable is missing or the profile does not fit this GPU. Open
  **Settings → Workspace → Set up Linux apps → Graphics acceleration** and tap
  **Run benchmark**: Linux apps draw in software until it has run. It tries every graphics profile
  that fits the phone and keeps the best, and the page then shows each profile's result and lets you
  pick one (Automatic uses the best that passed). `launcherctl x11 gpu` says which profile fits, which one you picked
  and what apps are started with.
- **`termux-x11-gpu-setup` says even software rendering did not finish.** The test could not talk
  to a display at all; the first two causes above are the usual ones, and the full log it names
  shows the test program's own message.
- **A profile's package is "not available here".** Not every package source carries every driver
  (pacman's repositories have no `vulkan-wrapper-android`, for instance). The script skips that
  profile and tries the rest.

More in [The Linux display](X11_Display.md).

## Linux apps from a distro do not show or do not open
<!-- asked: how do I add linux apps to the drawer | no linux apps appear in my app drawer | set up linux apps -->

- **No Linux apps in the drawer at all.** Nothing is installed yet (use **Settings → Workspace → Set up Linux apps**). Check too that the
  distro was installed by `proot-distro` 5.x.
- **One app is missing.** Look in **Settings → Workspace → Per app** first. Otherwise the app has no menu entry
  of its own: command-line programs usually have none. Write the entry yourself; see
  [Writing an entry yourself](Linux_Apps_From_A_Distro.md#writing-an-entry-yourself).
- **An app opens and closes again, or nothing happens.** Most often a fresh distro missing fonts;
  **Set up Linux apps** installs them. To see the app's own complaint, run it by hand:
  `proot-distro login debian --shared-x11 -e DISPLAY=:0 -- <command>`.
- **`Failed to connect to the bus`, over and over.** Harmless; apps that print it still open. One
  that really needs a session bus wants `dbus-run-session -- <command>` inside the distro.
- **The display never comes up.** That is the display itself, not the app; see the section above.
- **The tile is blank.** The app's icon is in a format the launcher cannot read. PNG and SVG icons
  are used; anything else gets the default tile.

## Linux apps or shells stop on their own
<!-- asked: how do I stop android killing background linux apps | my linux desktop session keeps closing by itself | disable child process restrictions -->

Android 12 and later stop an app's background programs once all apps together run more than 32
of them (Android calls them phantom processes). A desktop session with its helpers is enough: the
display closes, the desktop quits, and terminal panes end with `[Process completed (signal 9)]`.
The launcher notices such a stop and shows **Android stopped your Linux apps** at the top of
Settings, and under **More** when you hold the terminal to select text, until the limit is lifted
or you dismiss it. Lift the limit one of these ways, then start your shells and apps again:

- **Android 14 or later:** open **Developer options** and turn on **Disable child process
  restrictions**.
- **Android 12 or 13:** from a computer with `adb`, run:

  ```sh
  adb shell "/system/bin/device_config set_sync_disabled_for_tests persistent"
  adb shell "/system/bin/device_config put activity_manager max_phantom_processes 2147483647"
  adb shell settings put global settings_enable_monitor_phantom_procs false
  ```

  The first line keeps Android from putting the limit back at its next configuration update.
- **Any version, with [Shizuku](Shizuku.md):** set Shizuku up for the launcher, then tap **Fix** on
  the notice. The launcher runs the same commands and checks the limit afterwards.

**Settings → System → Diagnostics → Process limit** shows whether the limit is on. With Shizuku
connected and the limit off, tap it to restore Android's default, which undoes all three commands:

```sh
adb shell "/system/bin/device_config delete activity_manager max_phantom_processes"
adb shell settings delete global settings_enable_monitor_phantom_procs
adb shell "/system/bin/device_config set_sync_disabled_for_tests none"
```

Android also closes an app whose programs use the processor in the background. The launcher shows a
notification while a program runs to prevent that; see
[The notification that keeps programs running](Notifications.md#the-notification-that-keeps-programs-running).

## Collect useful diagnostics
<!-- asked: how do I send diagnostics to support | where do I find the export logs button | copy diagnostics -->

Open **Settings → System → Diagnostics**:

1. reproduce the issue;
2. choose **Copy diagnostics** for a short environment summary or **Export logs** for a report that also lists recent crashes and freezes (with where the main thread was stuck);
3. review the output for private paths, commands, or other sensitive information; and
4. attach only the relevant material to a GitHub issue.

For On-device AI problems, **Settings → AI → Advanced → Share diagnostics log** adds the runtime's
own log. Include the Trmx Launcher version, edition, Android version, device architecture, and
exact steps. The version is under **Settings → System → About & help → Version and build**.
