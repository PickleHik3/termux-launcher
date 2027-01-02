---
page_ref: /docs/apps/termux-launcher/index.html
---

# Trmx Launcher user guide
<!-- asked: how do I make Trmx my home screen | I cannot find the terminal after installing | install Trmx Launcher -->

Trmx Launcher (called Termux Launcher before 2.0) is an Android home screen with a real Termux shell at its centre: Home pages with your apps and widgets, and below them Workspaces of terminal and Linux-app panes, with one Dock, a built-in keyboard and optional on-device AI.

These pages describe the **2.0 pre-release** (the Trmx desktop). The current stable release, 1.x, is described by the same pages on the `main` branch and on [the website](https://picklehik3.github.io/termux-launcher-site/docs/). The Trmx, Nix and VAJ editions use the same interface under a different package name.

What 2.0 does, in pictures and short clips: [picklehik3.github.io/termux-launcher-site/guide](https://picklehik3.github.io/termux-launcher-site/guide/).

Each page covers one job and reads in a few minutes.

## New here?
<!-- asked: how do I set Trmx as my default home app | the setup storage command did not work | first launch steps -->

1. [Get started](Get_Started.md): pick an edition, install, finish the first launch and make it your home app.
2. [Learn the launcher](Learn_The_Launcher.md): Home and Workspaces, the Dock, getting around, edit mode and where help lives.
3. Then set up what you use every day, below.

Two commands are worth running in your first terminal regardless:

```sh
pkg update && pkg upgrade
termux-setup-storage
```

The first updates the Termux package environment. The second asks Android for shared-storage access; skip it if your command-line tools do not need your shared files.

## Everyday
<!-- asked: how do I add a widget to my Home page | my wallpaper keeps resetting after reboot | change Dock layout -->

- [Home screen and apps](Home_Screen_And_Apps.md): Home pages, icons and folders, the drawer, the Terminal entry.
- [The Dock](Dock.md): its four layouts, buttons, status items, A–Z, pinned apps and quick reply, and arranging it.
- [Edit mode](Edit_Mode.md): change how everything looks and where it sits, on the live desktop.
- [Change the launcher by command](Change_The_Launcher.md): the same from a script or an agent, with the words of a Dock line.
- [Widgets](Widgets.md): the built-in widgets, placing and sizing.
- [Notifications](Notifications.md): dots, history for the shell.
- [Layout and full screen](Layout_And_Full_Screen.md): the Dock's form, corners and margin, landscape, full-screen panes.
- [Look and themes](Look_And_Themes.md): Looks and glass, colours, the terminal's look, icon packs.
- [Wallpaper](Wallpaper.md): photos, videos and shaders, framing, parallax and Depth effects.
- [Photo shader wallpapers](Photo_Shader_Wallpapers.md): make your own photo move, with an AI tool, and what a depth image is.

## Typing
<!-- asked: how do I change the keyboard theme | keyboard shortcuts are not working in terminal | built-in keyboard swipes -->

- [Keyboard](Keyboard.md): the built-in keyboard, its swipes, theme and font.
- [Keyboard shortcuts](Keyboard_Shortcuts.md): the leader and every default shortcut.
- [Custom keybindings](Custom_Keybindings.md): `~/.termux/termux-launcher-bindings.conf`.

## Terminal
<!-- asked: how do I save a Workspace layout | terminal pane will not float on top | launcherctl config settings -->

- [Workspaces, windows and panes](Panes_Windows_And_Sessions.md): panes, tabs, floating panes, Overview, saved Workspaces.
- [Command palette and actions](Command_Palette_And_Actions.md): the palette and every action it can run.
- [Touch, links and clipboard](Touch_Links_And_Clipboard.md): touch as a mouse, links, scrollback, clipboard history.
- [Terminal fonts](Terminal_Fonts.md): the font store, Nerd Fonts, ligatures, `fonts.conf`.
- [Graphics, protocols and compatibility](Terminal_Kitty_Protocols.md): kitty and Sixel graphics, text sizing, OSC escapes, cursor trail styles.
- [Following a Termux guide in the Trmx edition](Termux_Guides.md): scripts and guides written for the Termux app, and what to do when one fails.
- [Programs and agents inside the terminal](Programs_Inside_The_Terminal.md) and [Agent status](Agent_Status.md): what scripts and AI agents can rely on.
- [Config files](Config_Files.md): every file the launcher reads under `~/.termux` and `~/.config`.
- [Settings reference](Settings_Reference.md): every setting `launcherctl config` can change, with its values and default.

## Extras
<!-- asked: how do I run a Linux desktop app | on-device AI will not start without a token | tlstore tool store -->

- [The Linux display](X11_Display.md) and [Linux apps from a distro](Linux_Apps_From_A_Distro.md) and [Desktops](Desktops.md): graphical apps beside the terminal.
- [The environment Linux apps get](Linux_Environment.md): the variables every shell and app gets, and where to put your own.
- [On-device AI](On_Device_AI.md) and [On-device AI models](On_Device_AI_Models.md): local models, voice, the OpenAI-compatible endpoint.
- [Dictation](Voice_Input.md) and [Text to speech](Text_To_Speech.md): speak instead of typing, cleanup, read aloud, `tai speak`.
- [tlstore](Tlstore.md): the launcher's own store for terminal tools, coding agents and the fish setup.
- [Permissions and Shizuku](Shizuku.md): what each permission is for, and the privileged backend.

On-device AI is optional. Nothing in the terminal or the launcher needs a model, an API token or Shizuku.

## Reference
<!-- asked: how do I restart the launcher with launcherctl | HTTP API is not responding on my phone | launcher troubleshooting guide -->

- [launcherctl](LauncherCtl.md): the shell companion (panes, settings, notifications, clipboard, wallpaper, keyboard, agent status).
- [LauncherCtl HTTP API](LauncherCtl_API.md): the local OpenAI- and Ollama-compatible endpoint.
- [Agent skills](Agent_Skills.md): teach Claude Code, Codex and other agents the launcher, and have them read answers aloud.
- [On-device AI backends](On_Device_AI_Backends.md): LiteRT-LM and MNN internals, model formats, validation.
- [Settings map](Launcher_Settings.md): every Settings group and the page that explains it.
- [Troubleshooting](Launcher_Troubleshooting.md).

## Nix edition
<!-- asked: is the Nix edition going away | Nix package management feels too complicated | Nix getting started -->

The Nix and VAJ editions retire with version 2.0: see [Moving to the Trmx edition](Moving_To_Trmx.md).

- [Nix: beginner's guide](Nix_Getting_Started.md), [Nix package management](Nix_Package_Management.md), [Nix fork differences](Nix_Fork_Differences.md).

## Project
<!-- asked: how do I find the source code repository | changelog link is broken on my device | release notes -->

- [Releases and changelog](https://github.com/PickleHik3/termux-launcher/releases), [Source repository](https://github.com/PickleHik3/termux-launcher).

This guide covers the launcher's own behaviour. General shell commands, Linux packages and programming-language setup are covered by the upstream [Termux wiki](https://github.com/termux/termux-app/wiki).
