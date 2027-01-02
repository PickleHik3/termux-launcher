# The launcher, from above

Where things are, for someone about to change the code. Each area's own page says how it works; where there is none
yet, start at the class named here and the decisions beside it. Change this page in the commit that moves something.

Trmx Launcher is [termux-app](https://github.com/termux/termux-app) grown into a home screen. Android keeps its process
alive, and a crash leaves the phone without a home screen.

## Processes

| Process | What runs there | Starts at |
|---|---|---|
| The launcher's own | Home, the Workspaces, the terminals' screens, the Assistant, the local API | `TermuxActivity`; `TermuxService` holds the shells and outlives it |
| `:linuxwindows` | The Wayland compositor (Rust, `wayland-host/`), so its crash is not the launcher's | `app/wayland/LinuxWindowsService` |
| The X server | The older display. The `termux-x11` command starts it, and the launcher does when the user wants it up from the start. It outlives the activity | `x11-server/loader`, `app/x11/X11Autostart`; `X11DisplayHostController` has the link to it |
| `:tai_runtime` | The on-device models, for the same reason | `ai/TaiRuntimeService` |
| Node | pi's extensions, only while a chat needs one | `app/assistant/extensions`, [0081](../adr/0081-pi-extensions-run-in-a-node-process-of-their-own.md) |

Shells and coding agents are child processes of the launcher's own.

## Modules

| Module | Holds |
|---|---|
| `app` | The launcher |
| `terminal-emulator`, `terminal-view` | The terminal: its two engines, and the view that draws it |
| `inapp-keyboard` | The built-in keyboard's core, from Unexpected-Keyboard |
| `termux-shared` | What the app and its add-ons share, with the settings' declarations |
| `x11-server` | The embedded X server |
| `termux-am-library` | The `am` command, for shells |
| `wayland-host`, `phonon-host` | Rust libraries: the Wayland compositor, and a speech engine |

## Areas

Packages are under `app/src/main/java/com/termux/`.

| Area | Package | Start at | Decisions |
|---|---|---|---|
| [The Dock](dock.md) | `app/controlbar` | `ControlBar` | [0051](../adr/0051-the-dock-is-layouts-of-buttons.md) |
| [Home's pages and the Assistant's page beside them](wall-and-workspaces.md) | `app/wall`, `app/page` | `PaneWallController` | [0015](../adr/0015-home-is-a-list-of-pages.md), [0097](../adr/0097-a-place-is-a-column-and-a-row.md) |
| [Workspaces, windows and panes](wall-and-workspaces.md) | `app/tiling` | `TilingStack` (the model), `desktop/TilingDesktopView` (the screen) | [0037](../adr/0037-every-shell-and-app-is-a-pane.md), [0048](../adr/0048-a-workspace-is-a-row-of-windows.md) |
| [Apps, folders, widgets and the drawer](home-and-drawer.md) | `app/launcher` | `items/ItemWriter`, `drawer/AppDrawerController` | [0049](../adr/0049-one-item-model.md) |
| [Glass, looks and screen effects](glass-and-effects.md) | `app/glass`, `app/chrome`, `app/look` | `GlassService`, `TrmxLookStore` | [0029](../adr/0029-each-glass-surface-keeps-one-picture.md), [0063](../adr/0063-glass-is-resolved-per-wearer-and-handed-out-by-the-service.md) |
| [Wallpaper](wallpaper.md) | `app/chrome/wallpaper`, `app/chrome/scene` | `SceneController` for what moves | [0066](../adr/0066-a-shader-wallpaper-rests-until-something-wakes-it.md), [0102](../adr/0102-the-launcher-can-wear-a-wallpaper-of-its-own.md) |
| Edit mode | `app/editmode`, `app/things` | `EditModeController` | [0052](../adr/0052-one-edit-mode.md), [0053](../adr/0053-edit-mode-shows-a-miniature.md) |
| [Terminal](terminal.md) | `app/terminal` | `TerminalPaneController`, and `TerminalContent` in `terminal-emulator` | [0026](../adr/0026-both-terminal-cores-serve-rows-through-one-interface.md) |
| Keyboard | `app/terminal/inappkeyboard`, `app/place` | `TermuxInAppKeyboard` | [0028](../adr/0028-one-frame-pipeline-a-view-property-has-one-writer.md) |
| [Linux apps and sound](linux-apps.md) | `app/wayland`, `app/x11`, `app/sound` | `LinuxWindowsController`, `DisplayServer` | [0059](../adr/0059-linux-apps-draw-into-buffers-the-host-owns.md) |
| [The Assistant](assistant-and-ai.md) | `app/assistant` | `AssistantEngine`, `agent/AgentLoop` | [0078](../adr/0078-a-capable-model-gets-plain-tools.md), [0099](../adr/0099-the-assistant-is-one-piece-of-glass-and-a-cursor.md) |
| [On-device models and speech](assistant-and-ai.md) | `ai` | `TaiManager`, `MultiBackendTaiRuntime` | [0027](../adr/0027-ai-requests-go-through-one-feature-request.md) |
| The local API, `launcherctl` and `tai` | `launcherctl` | `LauncherCtlApiServer`. It holds a copy of `resources/bin/tai`, which a test keeps equal | [0083](../adr/0083-launcherctl-speaks-of-workspaces-windows-and-panes.md) |
| Notifications and what is playing | `launcherctl` | `LauncherCtlNotificationListener` | |
| Shizuku and root | `privileged` | `PrivilegedBackendManager` | |
| Settings | `app/settings`, `app/fragments/settings` | `trmx/TrmxSettingsTree` (the pages), `SettingDeclarations` (the settings) | [0040](../adr/0040-looks-are-edited-where-they-are.md), [0041](../adr/0041-the-settings-store-is-the-truth.md) |
| The first launch | `app/setup` | `SetupWizardController` | |

## Rules that hold everywhere

- **`TermuxActivity` is 29,000 lines and only joins things.** It hands each controller what that one cannot work out
  itself. New behaviour goes in a class of its own, pure where it can be, so that it is tested without a phone.
- **One frame order, one writer.** Places, pages, the keyboard and glass move in one table of steps, `app/window/FrameStep`. Code that
  touches a view one of those owns joins as a step there, and only the property's owner writes it ([0028](../adr/0028-one-frame-pipeline-a-view-property-has-one-writer.md)).
- **What waits for a layout is booked with `AtOnce.post`, not `View.post`.** For a picture of a place that is not in front the launcher goes there, is laid
  out and comes back in one step of the main thread (`app/sight`). What a plain `post` books is not in that picture. A listener that
  tells others of a keyboard, a focus or a size asks `AtOnce.on()` first ([0105](../adr/0105-an-agent-sees-the-launcher-as-the-launcher-draws-it.md)).
- **Nothing draws at rest.** What moves by itself must stop when nobody can see it.
- **A setting is declared once**, in `SettingDeclarations` ([0041](../adr/0041-the-settings-store-is-the-truth.md)), and
  the contract tests' `--regenerate` rewrites what is made from it.
- **An action is declared once**, in `LauncherToolRegistry`. A retired id goes in `ToolAliases`, because users' keys, Dock
  buttons and scripts still name it ([0054](../adr/0054-three-words-one-action-set.md)).
- **What is stored outlives the release that wrote it.** A changed format needs a migration, and a new default is for new
  installs only.
