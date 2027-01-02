# Status

A box is ticked by the last commit of its step, so a ticked box on `restructure` is a merged step.
Under a ticked box stands its evidence line (`PROTOCOL.md`). A step with a branch `rs/<step>-…`
is taken. `./status.sh` prints the counts and the branches; where it and this file differ, it is right.

## Phase 0: guards and baselines

- [x] 0.0 Pictures compared by a machine: one command, no noise, pairs for what differs; in the three below · needs none
      done: f43661f5c0 · the evidence is under the third box · `PROTOCOL.md`'s row for edits names the command · the skill's wording is in `notes/skill-step-1.md`
  - [x] 0.0 A cursor trail's sample rests on one picture
        done: 77694d2053 · `TerminalSampleTileRestTest` red before it: every style rests the same at 11, 16 and 37 ms a frame and when played again, and as it last flew · contract-tests pass · touched-tests and `*CursorTrail*` 105 pass · assembleDebug
  - [x] 0.0 Two folders of pictures compared to the pixel, pairs for what differs
        done: bd6f68f0a4 · `python3 -I scripts/test_picture_pairs.py` 11 pass, one pixel one level off among them · contract-tests pass
  - [x] 0.0 The tour, and the command that runs it on the base build and on this checkout's
        done: f43661f5c0 · `SLOT=hp-office scripts/app-driver.sh compare`, d825423fef on both sides, three runs in a row: 151 of 151 pictures the same each time; 29 min with the base's pictures to take, then 14 min a run · `paddingTop` of `preference_settings_root_row` 12 to 16 dp and "Grain" reworded: 12 of 151 differ, Settings and Global > Look in light, dark, large and side, nothing else · nothing masked: the clock, the status bar and the memory figure are set to one value · `python3 -I scripts/test_picture_pairs.py` 13 pass · contract-tests pass · not on a local emulator or the HTC
- [x] 0.1 Boundary check in the gate, scanning every module root · needs none
      done: 8c83966ea2 · `python3 -I test_boundaries.py` 8 pass · boundaries 1740: the plan's 1733, 5 in the library modules, 2 in `app/src/debug` · an import of `IconSizeCap` planted in `Page`: contract-tests exit 1 and name it; a line taken out of the list: exit 1 by this check alone · contract-tests pass as committed · no device, no build
- [x] 0.2 #564's structure counts committed and held · needs none
      done: d75275a17e · `structure.py` gives the ticket's figures on dac047d874 (137 update methods, 422 calls, 653 states, 885 questions, 82 pairs) and the old script's on `restructure` (132, 384, 650, 915, 82), which are now held · `python3 -I test_structure.py` 4 pass (6 with c6e356b81a, after the review), each count raised by one among them · a line taken out of the list: contract-tests exit 1 and name it · contract-tests pass as committed · no device, no build
- [x] 0.3 Check that a move commit is a pure move · needs none
      done: ace71bf9f8 · `python3 -I test_moves.py` 11 pass (13 with 7fb9861eac, after the review) · over the 127 commits of the history that rename a Java file (at 30% likeness): 6 pass, d7ea770d47 with 9 files among them, and 1a01f2d4c3, a rename with one line edited, fails and shows the line · a commit marked as a move that edits a line: contract-tests exit 1 and name it · contract-tests pass as committed · no device, no build
- [x] 0.4 ADRs renumbered and corrected · needs none
      done: c13aa2668d · done on `v2-redesign` (960e8cef12, cc29e3fe7a, f6f1bfc851) and merged from it at 28dca83d9f · 85 records, no number twice, none names a class that is gone; `scripts/check-docs.py` 0 problems · boundaries 1740 to 1743, states 650 to 654, by that merge (`DECISIONS.md`) · 2acbc769e5: the new merge gate looks at marked moves each time, `scripts/test_merge_gated.sh` 212 ok · `contract-tests.sh --build` pass · no device · the box in #564 itself is the developer's to tick
0.5, `scripts/` grouped, is the last step: see the end of phase 7.

## Phase 1: two editions, one branch

- [x] 1.0 Baseline taken again on the starting commit, by someone not restructuring · needs 0.2
      done: `baseline.md`, of 9db9d417e8 · boundaries 1743 · full-suite 22,719 tests, 0 failed, 75 skipped · tour twice on `hp-office`, 151 of 151 the same · on `htc` against dac047d874: cold start 2426 against 2341 ms with the stock launcher as home (slower in 3 of 3 rounds); on the mean late frames fewer in three movements and more in three, with either app as home; with `com.termux` home the starting commit's rounds swing (drawer 44, 154, 47) · no app code changed
- [x] 1.1 `trmx-edition` merged into `restructure` · needs 0.1
      done: c157e8be45 · `trmx-edition` at 58e841318a; against the same merge with `trmx-edition` winning every line: ids, ABI rules, version, workflows, `.gitignore`, and the welcome and launcherctl help that `v2-redesign` rewrote · its hooks followed to their callers, one was cut off and is joined again (2c688aa7fe) · boundaries 1743, structure 132, 384, 654, 915, 82, none up · touched-tests: app 3447 (1 skipped), terminal-emulator 794, terminal-view 77, 0 failed (they left out three classes of the Assistant's terminals, where 64 tests failed until 050e5c903d) · `contract-tests.sh --build` pass, `com.termux` for three ABIs and universal · the Trmx edition not seen on a device: it is not built before 1.2, and 1.8 tests both
- [x] 1.2 Flavors `termux` and `trmx` · needs 1.1
      done: ab30b0c9ab · `assembleTermuxDebug` (three ABIs and universal) and `assembleTrmxDebug` (x86_64, arm64) build · the Termux APK against 60aa2dcef6's: the same 2424 entries, different only in dex and in the build ids of small native libraries, which differ between two folders of one commit too · the two editions differ in manifest, resource table, dex and X11 loader, which names its own edition's id · `contract-tests.sh --build` pass, 76 s warm with both · `lintDebug`, `assembleTermuxRelease`, `assembleTrmxStaging` pass; the R8 guard fails both when a package that R8 strips is listed as native · x11-server 38 tests, touched-tests pass · not on a device; the Trmx APK cannot run before 1.4
- [x] 1.3 Trmx-only files in `app/src/trmx/` · needs 1.2
      done: 8cae3ade18 · a pure move of 21 files · what both editions call has a twin in `src/termux/` that does nothing (`RepathTool`, `MadeForTermuxNotice`, `EditionMotd`), and no `if (edition)` was added · the icon is the same in both, and the store goes by the package name in its list, so neither moved · `shortcuts.xml` of the Trmx edition is made from the one list: in both APKs four shortcuts, each with its own id · arm64 debug APK of `com.termux` 93.8 to 93.2 MB: `assets/repath/` and one icon are gone from it and are in the Trmx one · `testTrmxDebugUnitTest` 22 tests, touched-tests 410 in app, 0 failed · `contract-tests.sh --build` pass · not on a device; the Trmx APK cannot run before 1.4
- [x] 1.4 Package name from a per-flavor constant; literals audited · needs 1.2
      done: f3593612b0 · in the dex of the Trmx APK 260 paths name `io.trmx.tl` and 2 name `com.termux`, both what `MadeForTermuxNotice` looks for · of the other files that name such a path, `as-termux` and `tl-repath` are for Termux's packages, `libXlorie.so` gets its folders from the start script (`X11CliInstaller`), and the guides and the store's list are texts; none in the resource table, where a text of `termux-shared` had Termux's folder in 12 languages; the folder in the example `termux.properties` is each edition's own now · the literals: names of classes, extras and actions, which both editions share, and two that ask for the edition (`AssistantWeb`, `AndroidUtils`) · seven names made from the id named no class or screen in the Trmx edition, fixed with a test that was red before · on an emulator (Android 16, x86_64) the Trmx debug APK starts, sets its prefix up and opens a shell, and `disable-file-share-receiver` and `disable-file-view-receiver` switch their screens off and on · `contract-tests.sh --build` pass, `testTrmxDebugUnitTest` 30 tests, 0 failed
- [x] 1.3b The Made for Termux notice in a separate terminal too · needs 1.3, 1.4
      done: 30411418d1 · `SeparateTerminalNoticeTest`: without the change "no notice came", with it both tests pass · a window that is closing takes no notice (a third test, red before its fix) · on an emulator (Android 16, x86_64, Trmx debug APK): `cat` of a file under `/data/data/com.termux` fails in a separate terminal; before the change nothing was said, now the notice comes, and a tap on it starts `as-termux` · the launcher's own terminal still has it · tests around it (`SessionReportsTest`, `SeparateTerminalTest`, `UnusedCodeTest`) pass
- [x] 1.5 The emulator's four differing files on trunk · needs 1.1
      done: by 1.1's merge, 60aa2dcef6 · all 19 lines `trmx-edition` added to `terminal-emulator` are in, hooks that do nothing by default, and none names an edition · `terminal-emulator/build.gradle` has no flavor · 794 tests of the module passed in 1.1
- [ ] 1.6 Nix and VAJ deleted; `AppEdition` reads `BuildConfig` · needs 1.2
- [ ] 1.7 CI and release scripts build both from one commit · needs 1.3, 1.4, 1.5, 1.6
- [ ] 1.8 Both APKs compared with the branch-built ones; upgrade checked on the test phone · needs 1.7

## Phase 2: sink the hubs

- [ ] 2.1 `ReducedMotion`, `AnimationSpeed`, `Spring`, `AppEdition` to `core:platform` · needs 0.1, 0.3, 1.6
- [ ] 2.2 `notice/` to `core:notice`, in the branch of 2.6 (`DECISIONS.md`, 2 January) · needs 1.8, 2.1, 2.3, 2.4
- [x] 2.3a `PaneKind` and `X11Apps` to `core:model` · needs 0.1, 0.3
      done: 8862bdf74c · a pure move by `moves.py`, after an edit that turned 84 lines with full names into imports · boundaries 1782 to 1751, the 31 these two had; none to either is left · `contract-tests.sh --build` passes, both editions build · touched tests 6,080 in the Termux edition, 33 in the Trmx edition, 94 in `termux-shared`, 0 failed · not on a device, as a move asks
- [x] 2.3b `UseAs` to `core:model`, free of the desktop's three classes first · needs 2.3a
      done: 1a93c282b5 and 6cb3624bda, in two branches · `UseAs` and the `StartInPolicy` it asks are in `app/page` and name nothing of the app's but each other and `PageKind` · both moves pure by `moves.py` · the stored words of Start in are as they were, which `StartInPolicyTest` and `UseAsTest` hold · boundaries 1751 to 1727, structure 2171 to 2170 (`app/controlbar` and `app/wall` no longer use each other both ways) · `contract-tests.sh --build` passes · touched tests 1,065 and 1,301 in the Termux edition, 33 in the Trmx edition, 94 in `termux-shared`, 0 failed · not on a device
- [x] 2.3c `WindowStateMark` to `core:model`, free of `ShellPhaseTracker` first · needs 2.3a
      done: 7a97d1f8fe · `WindowStateMark` is in `app/page` and names nothing of the app's or the terminal's · what a shell's phase and a program's own report mean for the mark is asked of `ShellPhaseTracker.Phase` and `ProgramStatusAlerts`, with the tests they had · a pure move by `moves.py` · boundaries 1727 to 1716, the 11 it had; structure 2170 as before · `contract-tests.sh --build` passes · touched tests 5,433 in the Termux edition, 33 in the Trmx edition, 94 in `termux-shared`, 0 failed · not on a device
- [x] 2.3d1 The full names of the dock's model become imports, in branches by size · needs 2.3a
      done: 1fddbbc8e4 to 8fee2c8bfc, in six branches · made by a script, and a second one wrote the names out again and found the 76 files the same · one full name is left, in `KeyboardSymbolIcons`: `WindowSourceRulesTest` reads only imports, and would count the terminal and the dock as naming each other, so it goes with 2.3d2 · no count changed · `contract-tests.sh --build` passes on each branch · touched tests on the last 2,935 in the Termux edition, 33 in the Trmx edition, 94 in `termux-shared`, 0 failed · not on a device
- [x] 2.3d2 The dock's model to `core:model`, free of `AzFold` first · needs 2.3d1, 2.4a
      done: 2554be1bf7 · the seventeen classes are in `app/controlbar/dock/model`, which `boundaries.py` counts as `core:model`, and name nothing of the app's but each other, `LauncherToolRegistry` and `R` · a pure move by `moves.py` · boundaries 1682 to 1562, structure 2170 as before · `WindowSourceRulesTest` has a node for a feature's `model` package; its lists did not change · `contract-tests.sh --build` passes · touched tests 2,998 in the Termux edition, 33 in the Trmx edition, 94 in `termux-shared`, 0 failed · not on a device
- [x] 2.3d The dock's model to `core:model` · needs 2.3d1, 2.3d2
      done: 120 references fewer, 119 to the dock's model and its own one to `AzFold`
- [x] 2.3 `PaneKind`, `UseAs`, `WindowStateMark`, `X11Apps`, the dock's model to `core:model` · needs 2.3a, 2.3b, 2.3c, 2.3d
      done: 2.3a to 2.3d · boundaries 1782 to 1562 with 2.4a's 34 · the modules come with 2.6
- [x] 2.4a `LauncherToolRegistry` whole to `core:model` · needs 0.1, 0.3
      done: d218847140 · `LauncherToolRegistry` is in `app/models` and names nothing of the app's but `R` · a pure move by `moves.py`, after an edit that turned full names into imports · boundaries 1716 to 1682, the 34 it had; none to or from it is left; structure 2170 as before · `contract-tests.sh --build` passes · touched tests 5,819 in the Termux edition, 33 in the Trmx edition, 94 in `termux-shared`, 0 failed · not on a device
- [x] 2.4b The registry takes tools from a feature, in the place they have today; the Assistant's are the first · needs 2.4a
      done: 31361b571e · the Assistant's five tools are in `app/assistant/AssistantTools.java`, and `AppTools.fill()` puts them on the list when the app starts · `ToolListTest` holds all 153 tools as they were before · 195 changed lines without the generated `tool-list.txt`, 348 with it · `contract-tests.sh --build` passes · touched tests 1,573 in the Termux edition, 0 failed · `app-driver.sh compare ec4cdd4b05` on the office emulator: 151 of 151 pictures are the same
- [x] 2.4 `LauncherToolRegistry` as a registry in `core` · needs 2.4a, 2.4b
      done: 2.4a and 2.4b · each other feature's tools come with it in phase 6, the two font tools with `ui:look` in 4.4
- [ ] 2.5 Shared host questions as a few interfaces · needs 0.2, 2.1
- [ ] 2.6 `core:platform`, `core:model`, `core:notice` as Gradle modules, 2.2 with it · needs 1.8, 2.1, 2.3, 2.4

## Phase 3: settings

- [ ] 3.1 Features register their settings; `core:settings` knows no feature · needs 2.6
- [ ] 3.2 Preferences class and keys split by owner; backup test · needs 3.1
- [ ] 3.3 SharedPreferences only through a store · needs 3.2

## Phase 4: services and ui

- [ ] 4.1 `service:install` · needs 2.6
- [ ] 4.2 `service:privileged` · needs 4.1
- [ ] 4.3 `service:ai` · needs 2.6
- [ ] 4.4 `ui:look` · needs 3.1
- [ ] 4.5 `service:apps` · needs 4.3
- [ ] 4.6 `ui:glass` · needs 4.4

## Phase 5: the activity becomes wiring

- [ ] 5.1 Nested classes to `shell/`, one box each below · needs 0.2, 0.3
      so far: a2b919b0f9 to 0f37e0f74b · 21 of 56, in eight branches of 167 to 238 changed lines · the compiled code of `com.termux.app` is the same before and after, 268 classes and 4,823 members compared; a second reader of the class files, by the reviewer, agrees · `contract-tests.sh --build` passes on each · boundaries 1586 and structure 2176 as before · `app-driver.sh compare 81050d658e` on the office emulator: 151 of 151 pictures are the same
      then: f177c40f41 to 7298cb415c · 23 more, 44 of 56, in 21 branches of 82 to 225 changed lines (`SurfaceKeyboard` went inside `SurfaceLongPressHost`) · the compiled code is the same but for two methods that moved into `DesktopShell` first and a sum with its terms swapped · three rules about the activity's text read its hosts too, so that no count fell by a move · `contract-tests.sh --build` passes on each; 339 tests around the activity on the last, 0 failed · boundaries 1586 and structure 2176 as before · `app-driver.sh compare 81050d658e` on the office emulator: 151 of 151 pictures are the same · the twelve left are each over the 250 lines: `notes/5.1.md`
  - [x] 5.1 `SettingsRefreshHost`
  - [x] 5.1 `WallpaperPhotoTrip`
  - [x] 5.1 `WallpaperPanHost`
  - [x] 5.1 `GroundGlass`
  - [x] 5.1 `GroundHost`
  - [x] 5.1 `AiPagePlaceHost`
  - [x] 5.1 `GeometryHost`
  - [x] 5.1 `AzEngineHost`
  - [x] 5.1 `DepthEffectsHost`
  - [ ] 5.1 `EditModeHost`
  - [x] 5.1 `SurfaceLongPressHost`
  - [x] 5.1 `SurfaceKeyboard`
  - [ ] 5.1 `FloatingKeyboardActivityHost`
  - [ ] 5.1 `InAppKeyboardActivityHost`
  - [x] 5.1 `KeyThingsHost`
  - [x] 5.1 `AssistantRideBar`
  - [ ] 5.1 `CommandPaletteActivityHost`
  - [x] 5.1 `TerminalSheetHost`
  - [ ] 5.1 `AppDrawerHost`
  - [x] 5.1 `TerminalFindHost`
  - [ ] 5.1 `TerminalRenameHost`
  - [x] 5.1 `VoiceCardEditHost`
  - [x] 5.1 `WallpaperCardHost`
  - [x] 5.1 `PickerSurfaceHost`
  - [x] 5.1 `SheetsControllerHost`
  - [x] 5.1 `KeyboardMover`
  - [x] 5.1 `PageSlideHost`
  - [x] 5.1 `HomePagesKeyboardHost`
  - [x] 5.1 `RestRoomHost`
  - [x] 5.1 `DisplayServerHost`
  - [x] 5.1 `TrmxMarks`
  - [x] 5.1 `DesktopShells`
  - [x] 5.1 `DesktopShell`
  - [x] 5.1 `SwitcherHost`
  - [x] 5.1 `QuickReplyHost`
  - [x] 5.1 `AzRailHost`
  - [ ] 5.1 `StackOverviewHost`
  - [x] 5.1 `AddSheetHost`
  - [x] 5.1 `TerminalWidgetHost`
  - [x] 5.1 `PagesHost`
  - [x] 5.1 `KeptHomePage`
  - [ ] 5.1 `ControlBarLayoutHost`
  - [x] 5.1 `ControlBarReadingHost`
  - [x] 5.1 `TrmxHintCardHost`
  - [ ] 5.1 `PalettePlaceHost`
  - [x] 5.1 `FrequentAppsHost`
  - [ ] 5.1 `ControlBarHost`
  - [x] 5.1 `TilingHost`
  - [x] 5.1 `SavedLinuxAppsHost`
  - [ ] 5.1 `PaneHost`
  - [ ] 5.1 `ActivityTerminalHost`
  - [x] 5.1 `TrmxPrefixSearchHost`
  - [x] 5.1 `PackageChangeReceiver`
  - [x] 5.1 `TermuxActivityBroadcastReceiver`
  - [x] 5.1 `LayoutNeutralDrawable`
  - [x] 5.1 `MotionPlaces`
- [ ] 5.2 `ShellScope`; no host holds the activity · needs 5.1
- [ ] 5.3 Nothing outside `shell/` names the activity · needs 5.2
- [ ] 5.4 Only lifecycle, intents and result launchers are left · needs 5.3

## Phase 6: features, then surfaces

- [ ] 6.1 `voice` · needs 4.3
- [ ] 6.2 `keyboard` · needs 4.6
- [ ] 6.3 `linux` · needs 4.1, 4.6
- [ ] 6.4 `wallpaper` · needs 4.6
- [ ] 6.5 `home` · needs 4.5, 4.6
- [ ] 6.6 `drawer` · needs 4.5, 4.6
- [ ] 6.7 `desktop` · needs 4.6
- [ ] 6.8 `terminal` · needs 6.2, 6.7
- [ ] 6.9 `assistant` · needs 4.3, 6.8
- [ ] 6.10 `widgets` · needs 6.5
- [ ] 6.11 `dock` · needs 6.7, 6.10
- [ ] 6.12a `help` · needs 6.11
- [ ] 6.12b `launcherctl` · needs 6.11
- [ ] 6.12c `setup` · needs 6.11
- [ ] 6.12d `editmode` · needs 6.11
- [ ] 6.12e `settings-ui`: pages into their features · needs 6.11

## Phase 7: tests, resources, docs

- [ ] 7.1 Tests picked by module · needs 6.12e
- [ ] 7.2 Tests that need no Android leave Robolectric · needs 2.6
- [ ] 7.3 Source-rule tests learn the module roots · needs 2.6
- [ ] 7.4 Strings split by module · needs 6.12e
- [ ] 7.5 Docs' paths fixed; `project-docs/` into `docs/` · needs 6.12e
- [ ] 7.6 Baseline repeated and compared, by someone not restructuring · needs 7.1, 7.2, 7.4
- [ ] 0.5 `scripts/` grouped, with stubs, just before `restructure` goes into `v2-redesign` · needs 7.3, 7.5, 7.6

## Audit log

Date · commit · what was checked · what was found. Newest last.

None yet.
