# Terminal modernization backlog

The single list of what is left from the Kitty feasibility study that opened this work. It exists
because the remaining work was spread across three documents, and a list kept in more than one
place drifts — which is exactly the bug that made two registered actions answer `501` while being
advertised everywhere else.

Only unfinished work is listed here. For what is built, and why each decision was made, read the
slice records instead. Those no longer in `reference/terminal/` are in git history
(`git log --all -- project-docs/<path>`):

- `reference/terminal/action-registry-terminal-actions.md` — the registry, dispatcher, binding resolver, command
  palette, chords, user binding file, hints, search, and modal maps (the study's Phase 1–2).
- `reference/terminal/kitty-protocol-features.md` — underlines, decoration colour, OSC 8, cursor trail, OSC 133 and
  its bash/zsh scripts, the kitty keyboard protocol, the key inspector, and the Phase 0 performance
  counters and parser fuzz/size-limit work, multiple cursors, and graphics Tier 1 (Phase 4–5).
- `reference/terminal/fonts-and-shaping.md` — the decided `fonts.conf` contract, four-face first delivery, Canvas
  cluster experiment, symbol maps, features/axes/metrics, safety rules, and explicit exclusions.
- `reference/terminal/durable-workspaces.md` — versioned workspace files, atomic storage, safe shell+CWD restore, and
  opt-in foreground-command capture/execution (the first Phase 3 project).
- `reference/terminal/automatic-pane-layouts.md` — six automatic layouts plus equalize, geometric rotation, and
  focused-pane movement to an outer edge (Phase 3 multiplexer completion).
- `reference/terminal/session-browser.md` — searchable session/window/pane hierarchy, clone-with-CWD, and browser
  management actions (Phase 3 multiplexer completion).
The study itself was never checked in; its phase numbering survives only in the labels above.

Sizes follow the study: **S** 2–5 days, **M** 1–3 weeks, **L** 4–8 weeks, **XL** 2–6 months.

## Ready to start

| Item | Size | State |
|---|---|---|
| Rebuild `libmnnllmapp.so` for MNN diffusion | S | CI or the local recipe, then update the SHA lines in `app/src/main/jniLibs/arm64-v8a/README.md`. Until then image routes answer `501 mnn_image_unavailable`. Record: `reference/voice-ai/mnn-diffusion.md`; its device checks are in `device-checks.md`. |

Tlstore items that may belong in the APK (2026-10-21), unverified: the rule of thumb is that
anything that only works with a matching launcher version ships in the APK, while optional programs
and personal configuration stay in tlstore.

- `termux-api-shim-*` (10 file items in tlstore's catalog): if they call the launcher's own API, a
  launcher update can break them until the store catches up. Verify what they call and whether they
  should ship in the APK like `launcherctl`.
- `tl-priv` (built in PickleHik3/tlstore, `recipes/cross/tl-priv`) pairs with the privileged lane
  allowlist (`app/src/main/java/com/termux/privileged/lane/LaneAllowlist.java`). Verify the version
  coupling and whether the APK should pin and install it the way `app/tlstore.lock` pins tlstore.
- `tlstore display` is pending removal, probably one release after the Benchmark graphics row
  (Settings → Display → Linux apps → Set up Linux apps → Graphics, merge d55271a54 on `pre`)
  reaches a stable. Until then it stays as the old name for `termux-x11-gpu-setup`. Removing it
  means: drop `cmd_display` in PickleHik3/tlstore (`engine/tlstore`, dispatch and help), cut a
  tlstore release, bump `app/tlstore.lock`, and remove the mentions in `docs/en/Tlstore.md`.

There is no other unblocked implementation slice left from the feasibility study. The remaining
projects below are gated on measurements, concrete client demand, security/UX design, or an
explicit product decision.

## Deferred on purpose

Not "forgotten" — each has a stated reason to wait.

| Item | Size | Why it waits |
|---|---|---|
| Scrollback position across session switches (upstream termux-app 74ab5126c) | S | Upstream caches `TerminalView.mTopRow` on the `TerminalEmulator` (`getTopRow`/`setTopRow`) and restores it in `updateSize()` when the emulator is set, so switching sessions, restarting the activity or opening the soft keyboard keeps the scrollback position instead of snapping to the bottom. Our `TerminalView` keeps `mTopRow` itself and `TerminalEmulator` exposes a `TopRowProvider` (around line 5194) rather than a cached row, so the diff is not a drop-in. To pick up: check what our view does to `mTopRow` on session switch (`TerminalView` ~825, 1006-1039, 2136) and keyboard show/hide, reproduce the snap on pong, then either cache the row per emulator as upstream does or route it through the provider. Diff saved from upstream commit 74ab5126c; also ties into smooth-scroll whole-pixel travel (3aabb3d55). |
| `androidTest` source set for `terminal-view` | S | `FallbackFontResolver`'s coverage probe is the only font code with no real-`Paint` verification, because the module has only `main` and `test`. The blocker is the missing source set and its build wiring, not the test: once it exists, one instrumentation case per chain-precedence rule plus one `Paint.hasGlyph` fixture covers it. Worth doing before the next font batch rather than after. |
| Geometric octants and the excluded legacy-computing sub-ranges | M | `U+1CD00-U+1CDE5` (octants, Symbols for Legacy Computing Supplement) is outside the block the geometric batch scoped, and `U+1FB3C-U+1FB6F` (wedges, diagonal fills) plus `U+1FB90-U+1FBFF` (inverse shades, pattern fills, segmented digits) were left to the font. Octants are the valuable half — they are what modern TUI plotters emit — but they need their own `Segments` budget and a genuine 2×4 sub-cell grid, so they are a slice, not a range addition. Wait for a client that emits them. |
| Iosevka in the font catalog | S | Deliberately dropped: upstream publishes no small per-face artifact, so one family would cost a multi-hundred-megabyte download for four faces. Reopen if upstream ships per-face releases or if the downloader learns partial-archive extraction. |
| Kitty graphics file/shared-memory transmission | M | Unicode placeholders (`U=1`, the renderer path to images inside tmux) shipped as slice 17 of `kitty-protocol-features.md`. The remaining `t=f/t/s` media accept filesystem or shared-memory names from escape sequences and therefore still need a security decision; each answers a bounded `ENOSYS` today. |
| AGSL glass experiment: cursor trail in its test matrix | M | The planned experiment moves the pane glass blur to an Android AGSL `RuntimeShader` (API 33+). The kitty-law cursor trail is drawn by `PaneMotionOverlayView` over the glass slabs, both inside a pane and between panes, so any AGSL glass test run must also exercise the trail: a jump inside one pane, a pane switch, a pane switch under tilt and press, and frame time while the trail and the blur animate together. A shader-drawn trail (kitty's `cursor-trail-blaze` / `cursor-trail-motion-blur`) only becomes possible on that path, so decide it there too. |
| Explicit OpenGL ES / Vulkan renderer | XL | **Gate measured, condition not met — recommend closing.** Canvas draw is ~2.4 ms typical and 5.0 ms worst against an 8.333 ms budget with zero slow draws, and 36 s of sustained glyph work caused no GC. Frame time does overrun at 120 Hz but outside draw, where a renderer swap cannot help. Numbers in `kitty-protocol-features.md` slice 10a. Reopen only if draw percentiles or GC counts move materially. |
| Multicell / variable-sized text | XL | Every buffer mutation and reflow path would need multirow ownership metadata. Wait until a concrete Android workflow depends on it. |
| File transfer over TTY | M | Security sensitive. Android share and SAF flows may simply be better UX. |
| Unscroll | S | Kitty's `CSI + T`. The rest of the old "colour stack, palette notifications, pointer shapes" item is built: XTPUSHCOLORS/XTPOPCOLORS, mode 2031 with `CSI ? 997 n`, and OSC 22 are in `TerminalEmulator`, and OSC 99 desktop notifications are in `KittyNotifications`. Parser and state work with no current demand; prioritize when an application asks. |
| Kittens and plugin scripts | M | Do not embed kitty's Python app API. `launcherctl` plus the registry already lets a shell script in any language drive the app. |
| Multiple Android top-level windows as a core abstraction | — | The study rejects it outright: on a phone, tabs and panes inside one Activity are predictable and OS-managed multi-window is not. |
| One action list for gestures, menus and commands | M | From the Octopi study (`active/power-user-round-2026-10-25.md`). Home gestures pick from `HomeGestures.Action` (eight actions), while the palette and `launcherctl` keep their own lists. One registry would let gestures, dock items and icon swipes run any palette action. Parked for the settings-access work. |
| Richer widget picker | S | Also from the Octopi study. Ours already has search, per-app counts and previews; Octopi adds its search field at the bottom (thumb reach) and card rows. Small gain. |
| Personal / Work tab in the drawer | M | `LauncherAppDataProvider` reads profiles, but the drawer has no Work tab or pause toggle (`reference/launcher/launcher-basics-research-2026-10-25.md`, flow 8). Few users run a work profile here. |

## Loose ends inside finished slices

Small, deliberate omissions recorded where they happened. Listed here so they are not lost.

- The terminal action sheet is still hand-curated rather than generated from the registry. That was a
  product decision, not an oversight: auto-generating all 50 UI tools into it would bury the common
  actions. See `action-registry-terminal-actions.md` slice 7.
- `appearance.set_wallpaper` was device-invoked: it returns 200 and launches the system photo picker
  (`com.google.android.photopicker`), and cancelling returns to `TermuxActivity` with no crash and the
  API still responsive. The pick-and-crop completion is still unexercised, deliberately — finishing it
  writes a real wallpaper to the device, so it needs a human who wants that outcome.
- The keyboard protocol reports the shifted alternate key but not the base-layout one: Android
  exposes no PC-101 physical mapping to derive it from.
- Workspace files do not record a window's retained layout, so a window restored by `workspace.load`
  starts manually managed. Adding the field is a `TerminalWorkspace` format/version decision owned by
  `durable-workspaces.md`, not by the layout slice.
- Direct `goto_layout`/`toggle_layout` bindings still wait on user-editable bindings being able to
  carry an enum argument. `next_layout` cycling is the shipped substitute.
- `:app:testDebugUnitTest` is green (769 tests, 109 classes, re-measured 2026-08-04). The former "48 environmental failures
  across 12 classes" baseline was a misdiagnosis — nothing in it was environmental, and 9 of the 48
  were real assertion failures the label concealed. Fixed. Do not reintroduce an accepted-failure
  count: it launders regressions exactly the way a duplicated backlog launders unfinished scope.
- `powerline_symbols synthesize` has no effect while `box_drawing font` is set, because
  `BoxDrawingPolicy.synthesizes()` gates on the mode before consulting the range. That is the intended
  reading of `box_drawing font` — hand the whole geometric repertoire back to the font — and it is
  documented rather than fixed. Revisit only if someone genuinely wants font box drawing with
  synthesized separators.
- Mirroring an installed family to `~/.termux/font.ttf`/`font-italic.ttf` is **closed, not pending.**
  It shipped once, silently replaced the user's own Nerd Font build on a real device, and was removed;
  the picker now writes nothing outside `~/.termux/fonts/` and `~/.termux/fonts.d/10-launcher.conf`.
  Do not reopen it as "make the picker visible to Termux:Styling" — the managed config already names
  all four faces by path, so there is nothing to gain and a user's font to lose. Two picker bugs found
  in the same pass are also fixed rather than open: the reload broadcast that a stopped
  `TermuxActivity` dropped, and the window bar loading `font.ttf` directly so `symbol_map` icons in
  tab labels drew as tofu. Both are recorded under "Fixed while delivering the picker" in
  `fonts-and-shaping.md`.
- The font catalog is bundled with no refresh URL wired up (`refreshUrl` is empty in
  `assets/fonts/catalog.json`). That was the point: the picker must work with no network and no apt
  repository, and every hash in the file was verified by hand. A remote catalog needs a signing story
  before it is an improvement.
- The positive case for the speculative-decoding settings switch has no JVM coverage.
  `TaiModelSpec` only promotes that capability into its endpoint set after reading flags out of a
  real `.litertlm` package, so the shown path needs instrumentation with a model installed.
  `TaiParameterPreferencesFragmentHidingTest` covers only the hidden cases.
- Retest litert-community's Gemma 4 `-gpu` files on pong (Adreno 730) once a LiteRT-LM release ships
  commit 495bee7da (`EngineConfig.activationDataType`, merged 2026-09-16, not in 0.17.1). The files
  are text-only GPU_ARTISAN bundles that run at FP16 activations and produced corrupted, mixed-script
  text on pong (`project-docs/reference/voice-ai/voice-cleanup-benchmark-2026-09-27.md`, round 4), matching
  LiteRT-LM #2992 and #2814. Try `activationDataType = FLOAT32` with the `-gpu` file; if the output is
  clean, weigh its speed and memory against the standard file before offering it. Until then the
  catalogue ships only the standard `gemma-4-E2B-it.litertlm` and `gemma-4-E4B-it.litertlm`, and the
  importer names Artisan bundles and never pre-selects them.

## Left open by specs deleted on 2027-01-01

The specs of finished work are gone from `active/`. This is what they still listed as open and the code does not have. Read one with
`git show b76b269aab:project-docs/active/<name>.md`. Whether an item is still wanted was not asked.

| Item | Spec | State |
|---|---|---|
| Overview in the command palette's frame, standing on the Dock: hold, slide to a Workspace and let go | `workspace-navigation-2026-12-09` | Planned, not built. Overview has changed since, so ask first. |
| Pointer lock and relative pointer for Linux apps, for games and 3D programs | `terl-switcher-auto-trackpad-2026-11-29`, section D | Out of scope then. `wayland-host/` has neither protocol. |
| Wayland windows on a 32-bit phone | `linux-windows-wayland-2026-11-24`, "Open" | Built for it, never run on one. |
| Remove the `TaiAcceleratorFallback` side channel | `tai-feature-load-plan-2026-10-08`, "Not in step 1" | Still there. The spec also wanted the native benchmark route gone; that one is documented now, as `tai benchmark --native`. |
| A dotted strip of glyph bottoms under the top bar of a bare window with small corners | `bare-single-window-2026-12-16`, "Build notes" | Seen on an emulator on 2026-12-16, not looked at since. Aligning the grid to the bar would end it. |
| Popups: TalkBack is not kept inside a modal one, and generic menus lost Material's motion | `terl-glass-sliders-2026-12-02`, "Owed" | From a review on 2026-12-02, not looked at since. |
| Every popup wears glass | `terl-glass-sliders-2026-12-02`, decision 9 | `WorkspaceMenu` and `WidgetGridSizePopup` are still plain. |
| An app's own "Opens as" and "Opens on" for Linux apps | `tiling-desktop-2026-11-27`, "Per-app rules" | Not built. `X11AppSettings` has touch, scale, graphics and paste. |
| A stream of events from `launcherctl`: windows, focus, Workspaces | `tiling-desktop-2026-11-27`, "launcherctl" | Not built. |
| A wallpaper clip that plays as the phone unlocks, and packs of such pairs from a repository `tlwalls` | `fancier-glass/SPEC`, sections 5 and 7 | Not built. ADR 0005 calls them later slices. |
| The old names in code: the shipped extra-keys row says `tool:session.browser` and `tool:session.new`, and Home is `wall.widgets` and the page id `widgets` | `action-set-2026-12-08`, "Not in this pass" | They work through aliases. Home's stored name would need one too. |
