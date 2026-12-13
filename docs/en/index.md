---
page_ref: /docs/apps/termux-launcher/index.html
---

# Trmx Launcher user guide

Trmx Launcher (called Termux Launcher before 2.0) is an Android home screen with a real Termux shell at its centre: Home pages with your apps and widgets, and below them Workspaces of terminal and Linux-app panes, with one Dock, a built-in keyboard and optional on-device AI.

These pages describe the **2.0 pre-release** (the Trmx desktop). The current stable release, 1.x, is described by the same pages on the `main` branch and on the website below. The Nix and VAJ editions use the same interface under a different package name.

The same guide, on one page: [picklehik3.github.io/termux-launcher-site/docs](https://picklehik3.github.io/termux-launcher-site/docs/).

Each page covers one job and reads in a few minutes.

## New here?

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

- [Home screen and apps](Home_Screen_And_Apps.md): Home pages, icons and folders, the drawer, the Terminal entry.
- [The Dock](Dock.md): its three layouts, buttons, status items, A–Z, pinned apps and quick reply, and arranging it.
- [Edit mode](Edit_Mode.md): change how everything looks and where it sits, on the live desktop.
- [Widgets](Widgets.md): the built-in widgets, placing and sizing.
- [Notifications](Notifications.md): dots, history for the shell.
- [Layout and full screen](Layout_And_Full_Screen.md): the Dock's form, corners and margin, landscape, full-screen panes.
- [Look and themes](Look_And_Themes.md): Looks and glass, colours, the terminal's look, icon packs.
- [Wallpaper](Wallpaper.md): photos, videos and shaders, framing, parallax and Depth effects.
- [Photo shader wallpapers](Photo_Shader_Wallpapers.md): make your own photo move, with an AI tool, and what a depth image is.

## Typing

- [Keyboard](Keyboard.md): the built-in keyboard, its swipes, theme and font.
- [Keyboard shortcuts](Keyboard_Shortcuts.md): the leader and every default shortcut.
- [Custom keybindings](Custom_Keybindings.md): `~/.termux/termux-launcher-bindings.conf`.

## Terminal

- [Workspaces, windows and panes](Panes_Windows_And_Sessions.md): panes, tabs, floating panes, Overview, saved Workspaces.
- [Command palette and actions](Command_Palette_And_Actions.md): the palette and every action it can run.
- [Touch, links and clipboard](Touch_Links_And_Clipboard.md): touch as a mouse, links, scrollback, clipboard history.
- [Terminal fonts](Terminal_Fonts.md): the font store, Nerd Fonts, ligatures, `fonts.conf`.
- [Graphics, protocols and compatibility](Terminal_Kitty_Protocols.md): kitty and Sixel graphics, text sizing, OSC escapes, cursor trail styles.
- [Programs and agents inside the terminal](Programs_Inside_The_Terminal.md) and [Agent status](Agent_Status.md): what scripts and AI agents can rely on.
- [Config files](Config_Files.md): every file the launcher reads under `~/.termux` and `~/.config`.
- [Settings reference](Settings_Reference.md): every setting `launcherctl config` can change, with its values and default.

## Extras

- [The Linux display](X11_Display.md) and [Linux apps from a distro](Linux_Apps_From_A_Distro.md) and [Desktops](Desktops.md): graphical apps beside the terminal.
- [The environment Linux apps get](Linux_Environment.md): the variables every shell and app gets, and where to put your own.
- [On-device AI](On_Device_AI.md) and [On-device AI models](On_Device_AI_Models.md): local models, voice, the OpenAI-compatible endpoint.
- [Voice input](Voice_Input.md) and [Text to speech](Text_To_Speech.md): dictation, cleanup, read aloud, `tai speak`.
- [tlstore](Tlstore.md): the tool store (fastfetch, sigye, kitten, coding agents, btop).
- [Permissions and Shizuku](Shizuku.md): what each permission is for, and the privileged backend.

On-device AI is optional. Nothing in the terminal or the launcher needs a model, an API token or Shizuku.

## Reference

- [launcherctl](LauncherCtl.md): the shell companion (panes, settings, notifications, clipboard, wallpaper, keyboard, agent status).
- [LauncherCtl HTTP API](LauncherCtl_API.md): the local OpenAI- and Ollama-compatible endpoint.
- [Agent skills](Agent_Skills.md): teach Claude Code, Codex and other agents the launcher, and have them read answers aloud.
- [On-device AI backends](On_Device_AI_Backends.md): LiteRT-LM and MNN internals, model formats, validation.
- [Settings map](Launcher_Settings.md): every Settings group and the page that explains it.
- [Troubleshooting](Launcher_Troubleshooting.md).

## Nix edition

- [Nix: beginner's guide](Nix_Getting_Started.md), [Nix package management](Nix_Package_Management.md), [Nix fork differences](Nix_Fork_Differences.md), [Migrating from the VAJ edition](VAJ_To_Nix_Migration.md).

## Project

- [Showcase tools](Building_Terminal_Showcase_Tools.md), [Developer docs](Developer_Docs.md), [Releases and changelog](https://github.com/PickleHik3/termux-launcher/releases), [Source repository](https://github.com/PickleHik3/termux-launcher).

This guide covers the launcher's own behaviour. General shell commands, Linux packages and programming-language setup are covered by the upstream [Termux wiki](https://github.com/termux/termux-app/wiki).
