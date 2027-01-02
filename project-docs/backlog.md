# Backlog

What may still be built, with the reason it waits. A bug belongs in the issues. Delete a row once it is built or dropped.

Nothing new goes in before v2.0 is out.

## Features

| Item | State |
|---|---|
| Glass for the last two plain popups, `WorkspaceMenu` and `WidgetGridSizePopup` | Wanted. Every other popup has it. |
| A stream of events from `launcherctl`: windows, focus, Workspaces | Wanted, for scripts. Not built. |
| One list of actions for gestures, menus and commands | Home's gestures pick from `HomeGestures.Action`; the palette and `launcherctl` have `LauncherToolRegistry`. With one list a gesture could run any action. |
| The widget picker's search at the thumb, and its rows as cards | Small gain. |
| A Work tab in the drawer, with a switch to pause the work apps | `LauncherAppDataProvider` reads work profiles already. Few users run one here. |
| Kitty pictures sent by file name or shared memory (`t=f/t/s`) | They take a file's name from an escape sequence, so a security decision comes first. Each is answered with an error today. |
| File transfer over the terminal (kitty's protocol) | Sensitive for the same reason. Android's share and file picker may serve better. |
| A terminal keeps its place in the scrollback when its view takes another shell | `TerminalView.attachSession` goes to the bottom. Upstream keeps the row on the emulator (termux-app `74ab5126c`); ours has a `TopRowProvider`, so the change does not drop in. |
| Kitty's unscroll (`CSI + T`) | No program has asked for it. |
| Octants and the rest of the legacy computing symbols (`U+1CD00`–`U+1CDE5`, `U+1FB3C`–`U+1FB6F`, `U+1FB90`–`U+1FBFF`) drawn by the launcher | The font draws them today. Octants are what newer plotting programs print, and need a 2×4 grid in the cell. |
| Iosevka in the font list | It is published only as an archive of several hundred megabytes. |
| **Get** on the scenes site opens the launcher | It needs `/.well-known/assetlinks.json` on the site with the release certificate of each edition. Until then Get downloads the `.tlscene`, which opens in the launcher. |
| More scenes on the scenes site | It holds the four shipped ones, which the app's gallery row hides, so the row is empty. The developer picks which go up. |
| A font list that is refreshed from the net (`refreshUrl` in `assets/fonts/catalog.json`) | It needs signing first. |

## Builds, models and the store

| Item | State |
|---|---|
| Rebuild `libmnnllmapp.so` for pictures made with MNN | By CI or the local recipe, then update the SHA lines in `app/src/main/jniLibs/arm64-v8a/README.md`. Until then the image routes answer `501 mnn_image_unavailable`. |
| Gemma 4's `-gpu` files | On an Adreno 730 they gave corrupted text, because they run at FP16. Try `EngineConfig.activationDataType = FLOAT32` once a LiteRT-LM release after 0.17.1 has it. Until then the list has only the standard files. |
| Remove the `TaiAcceleratorFallback` side channel | Still used by `LiteRtTaiRuntime` and `TaiManager`. |
| tlstore's `termux-api-shim-*` items and `tl-priv` | If they work only with a matching launcher they belong in the APK. Not checked. `tl-priv` pairs with `LaneAllowlist`. |
| Remove `tlstore display` | It is the older name of `termux-x11-gpu-setup`. Remove it from the store and from `docs/en/Tlstore.md` once a stable has **Settings → Workspace → Linux apps → Graphics acceleration**. |

## Tests

| Item | State |
|---|---|
| Tests on a device for `terminal-view` | The module has no `androidTest` folder. `FallbackFontResolver`'s check for what a font covers needs a real `Paint`. |
| The switch for speculative decoding, where a model has it | Needs a device with such a model. The tests cover only the cases where it is hidden. |

## Names

The extra keys row a new install gets still says `tool:session.browser` and `tool:session.new`, and Home is `wall.widgets` and the page id `widgets`. `ToolAliases` turns the first two into today's actions; the
other two would need an alias first.
