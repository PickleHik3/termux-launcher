# Terl: every glass surface against the Appearance sliders (2026-12-02)

Research note for the developer's complaint: "currently the settings are not well tied together, so ensure that
every slider applies to the relevant glass surfaces in a way that feels natural for the user." Facts come from
the code at `c60dd3a26`; anything inferred is marked **inferred**. Nothing was built, run or put on a device.
Sections 4 and 5 are the proposal a builder implements next.

## Sources and short forms

| Short | File |
|---|---|
| TA | `app/src/main/java/com/termux/app/TermuxActivity.java` |
| A | `app/src/main/java/com/termux/app/` (prefix for every other app path) |
| S | `termux-shared/src/main/java/com/termux/shared/termux/settings/preferences/` |
| A29 / A31 / A33 / A38 / A40 | `docs/adr/0029-…`, `0031-the-chrome-wears-one-look-a-page-carries-what-differs.md`, `0033-glass-is-a-physical-material.md`, `0038-one-control-bar.md`, `0040-looks-are-edited-where-they-are.md` |
| TD | `project-docs/active/tiling-desktop-2026-11-27.md` (section "Looks", "Edit mode and Settings") |
| TDEC | `project-docs/active/terl-decisions-2026-11-28.md` |
| HDR | `project-docs/active/terl-window-header-2026-11-29.md` |
| SURF | `docs/research/terl-surfaces-2026-11-27.md` (secondary; not repeated unless re-checked) |

Words follow `docs/GLOSSARY.md` and A31 §6: **Global** (not Base), **Look** (the preset), **own value**.

---

## 0. The two look models side by side

Terl has its own look model, built beside v1's and never reading it (A/look/TerlLookStore.java:11-20):

- **Terl look** (keys `terl.look.*`, A/look/StoredTerlLookStore.java:330-339). One Look id (`terl.look.id`), the
  shipped Looks Clear / Frosted / Tinted / Solid / Liquid with ids `minimal` / `frost` / `stock` / `solid` /
  `liquid` (A/look/TerlLooks.java:234-249) plus Custom. A Look sets Opacity and Blur for every surface without an
  own value, and Depth (slab thickness), Shine and the tint mix under Auto (A/look/TerlLookSource.java:276-298).
  Own Opacity and Blur only for `control-bar`, `keyboard`, `windows`; `sheets` and `home-widgets` never
  (A/look/TerlSurface.java:11-16). Corners (`terl.look.corners`, default 26, max 48,
  StoredTerlLookStore.java:341-342) and the Tint colour (`terl.look.tint`) are Global's alone. Blur snaps to
  Frost's eight stops and carries its stop's grain (A/look/TerlBlurStops.java:127-164). Depth and Shine are
  written through to v1's renderer keys (`getFancierGlassBendDp`, `getGlassShine`; StoredTerlLookStore.java:387-395).
- **v1 look grid** (keys `look.<property>[.<element>]`, S/LookGrid.java). Read by `ElementGlass.of`
  (A/chrome/ElementGlass.java:77-82), `SheetGlass.of` (A/chrome/SheetGlass.java:84-92) and `LookGlassSpec`
  (A/chrome/LookGlassSpec.java:6-11). Under Terl nothing in edit mode writes it; the v1 Appearance editor does.

The mismatch in one sentence: **edit mode writes only the Terl look, but about half of the glass a Terl user sees
still reads the v1 grid, wholly or for one property.**

---

## 1. Surface table

Registry column: element and kind as the glass service is asked (A/glass/GlassKind.java:114-123 has WALLPAPER,
SNAPSHOT, LIVE, COMPOSITOR). "Terl glass" means `TA.terlGlass` (TA:40264) → `TerlGlassWear.wear` → `dress`, which
declares the element LIVE when it samples and the recorder can run (A/chrome/TerlGlassWear.java:117-121, 233-245),
else **undeclares** it and draws the stored wallpaper frame (TerlGlassWear.java:261-268).

| # | Surface (Terl) | Draws it | Registry | Look it reads |
|---|---|---|---|---|
| 1 | Control bar | `controlbar/ControlBarView`, glass from `ControlBarHost.glass` → `terlGlass(CONTROL_BAR)` (TA:40568-40569) | `dock` (TerlGlassWear.java:56), LIVE; stored frame undeclared | Terl CONTROL_BAR Opacity/Blur (TA:40268-40269), grain = Blur stop (SheetGlass.java:61), Terl Tint colour + amount (TA:40302-40307), Terl Corners (TA:40572-40575), Margin `terl_windows_gap` (A/controlbar/ControlBarPlacement.java:93-95), Depth/Shine refracted on Live (`refract = bar`, TA:40312, TerlGlassWear.java:446). **v1**: rim on/off (`withRim(!global.rimOff())`, SheetGlass.java:62); ink correction's tint % (TA:40415) |
| 2 | Full-screen handle pill | `controlbar/FullScreenHandleView` (:61-71), dressed by the bar | via the bar (**inferred**) | as the bar (**inferred**) |
| 3 | Terl sheets: Overview (TA:36040), quick reply (TA:36152), A–Z rail from search (TA:36205), held-mark / window ⋯ menu (TA:39451-39452), tips (TA:39604), hint card (TA:40003) | `terlGlass(SHEETS)` | `terl-sheets-<hash>` (TerlGlassWear.java:100-103), LIVE; stored frame undeclared | Look's Opacity floored at 60 (SheetGlass.java:27, 37-39; TA:40273), Look's Blur + stop grain, Terl Tint, Corners as each caller passes `radiusPx` (not traced per caller). **No refraction on Live** (`refract=false`, TA:40312); refracts on the stored route (`GlassStack.build` → `SharedFrameDrawable::refracts`, A/chrome/GlassStack.java:286). **v1** rim |
| 4 | Command palette from the bar | `terminal/TerminalCommandPaletteController` with `mTerlMaterial` (:676, :734) from `material()` (TA:40221-40245) | palette element via `PanelBackdrop` (A/chrome/PanelBackdrop.java:307; palette at TerminalCommandPaletteController.java:848) | Look's Opacity floored, Look's Blur, Terl Corners (TA:40234). **v1**: tint strength and hue (`spec.tintStrengthPercent` from `ElementGlass.spec`, ElementGlass.java:166-168; `mChrome.glass()` not `terlTintedGlass`, TA:40239) |
| 5 | Command palette from any other door (leader, terminal) | same controller, `mTerlMaterial == null` (:676) | as 4 | **all v1**: corners `SheetGlass.of(...).cornersDp` (A/chrome/sheets/SheetsController.java:1114-1116), v1 floor and material |
| 6 | App drawer (the bar's Drawer tool) | v1 Default drawer: `openDrawer` → `mSheets.openAppDrawerFromHome()` (TA:40559-40562) | `drawer`, via `PanelBackdrop` (AppDrawerController.java:2408) | **all v1**: `SheetGlass.of(preferences)` (A/launcher/drawer/AppDrawerController.java:2074, 2084); drawer corner `getAppLauncherDrawerCornerRadius`, `-1` → 20 dp (S/TermuxAppSharedPreferences.java:539-545, 4491-4500, per scout) |
| 7 | App menu from a held pinned app | `mSuggestionBarView.showAppMenuFor` (TA:40548-40550) | `AnchoredMenu` via `PanelBackdrop` (A/…/AnchoredMenu.java:640, per scout) | **all v1**: `SheetGlass.of(preferences)` (A/SuggestionBarView.java:420) |
| 8 | Window ground (every kind) | `tiling/desktop/TilingDesktopView` frame, `wearGround` (:3063-3080) → `WindowLookSettings.glass` (:85-91) → `TA.windowGlass` (TA:39088-39095) → `chrome/TerlWindowGlass` | `terl-window-<id>` LIVE (TerlWindowGlass.java:71; TerlGlassWear.java:106-110); plus the aim `terl-windows@hash` WALLPAPER (A/tiling/desktop/WindowGlassAim.java:47) | Terl WINDOWS Opacity/Blur (WindowLookSettings.java:68, 83), grain = stop (WindowLook.java:173-174), Corners (WindowLookSettings.java:66), Margin as gap (:64). **v1**: tint hue (`mChrome.glass()`, TA:39118, 39125) and tint strength (`global.spec(...)`, TA:39134-39138 → ElementGlass.java:166-168). Depth/Shine: Live route not refracted (`overLive(…, false)`, TA:39125-39126); stored route refracts |
| 9 | Terminal window's ground | the pane's own background at `groundAlpha()` = Windows Opacity (TilingDesktopView.java:3615-3618); the frame wears glass with tint 0 (:3065) | as 8 | as 8 |
| 10 | Linux / Display window | `setLinuxOpacity` / `setCardGround` (TilingDesktopView.java:3037-3055) | as 8 | as 8, plus Linux opacity per app or `terl_linux_opacity` 20-100 (WindowLookSettings.java:104-108) |
| 11 | Window focus rim, unfocused dim | TilingDesktopView.java:3111-3117, 3249 | none (paint) | `terl_windows_rim`, `terl_windows_rim_colour`, `terl_windows_unfocused_dim` (WindowLookSettings.java:93-97); rim 2 dp constant |
| 12 | Window header / tab strip | `tiling/desktop/TilingTabStrip` | none | **hard-coded**: capsule ground = scheme surface at alpha `0xD9` (:109-110), edge `0x40` (:113-115), capsule radius = half its height (:351-356). Reads no Opacity, Blur or Corners |
| 13 | In-app keyboard bed | `chrome/KeyboardFrost` (`show`, TA:9054-9056) and the keyboard's tint | `keyboard-frost`, COMPOSITOR, DOCK priority, GROUND layer (KeyboardFrost.java:39, 108) | Terl KEYBOARD Opacity/Blur, grain = stop, Terl Tint hue and amount, key corners scaled from Corners (A/look/TerlKeyboardLook.java:34-89; used at TA:7972, 8467, 9055, 9308, 16210) |
| 14 | Home widgets | `launcher/widget/builtin/BuiltinWidgetView` over `chrome/LookGlassStyle` (A/wall/WidgetPaneFrame.java:150-155, 203-211) | `widget@hash`, LIVE, via `DeclaredSlabs` (A/chrome/DeclaredSlabs.java:76; A/launcher/home/HomeGlass.java:46, 59) | **all v1**: `LookGlassSpec.read(prefs, WIDGETS)` → `look.<prop>.widgets` else `look.<prop>` (per scout, LookGlassSpec.java:74-84). `TerlSurface.HOME_WIDGETS` has no reader anywhere (grep of `TerlSurface.HOME_WIDGETS`) |
| 15 | Home floats | `HomeGlass` (:59) | `float@hash`, LIVE | **v1**: `terminal_bg_blur` (per scout; not re-checked) |
| 16 | Terminal pane slab (glass behind a pane) | `terminal/PaneGlassBackdropView` | `slab@hash`, WALLPAPER (:1078) | grain from v1 `SheetGlass.global(...)` (A/terminal/PaneGlass.java:252); tint = Windows Opacity via #9. Whether the v1 pane blur still runs under Terl: **not verified** |
| 17 | Wallpaper dim | root and backdrop dim (TA:5927-5954) | n/a | `terminal_wallpaper_dim`, applied only on Terminal-kind places: `pageDimPercent` returns 0 elsewhere (A/terminal/TerminalSurfacePolicy.java:109-112; TA:5862-5870). Home gets none |
| 18 | Navigation mode veil and rim | `WindowLook` NAVIGATION_* constants | none | hard-coded (per scout) |

Not covered (could not trace in budget): Terl notices (the dropping pill, TD "Terl's own messages"), the
Settings sheets, Overview's v1 half (TA:36031-36033), the float title bar under Terl (`terminal/FloatTitlebarView`
reads v1 `terminal_bg_*` per scout; whether Terl Floats use it is **not verified**). The launcher status bar and
the dock retire under Terl (A38 §1, §4); the v1 dock registration returns early when the control bar exists
(TA:5319-5321).

---

## 2. Slider matrix

The controls are edit mode's one list (A/editmode/EditModeControls.java:49-157). Column key: **B** bar (1-2),
**S** Terl sheets (3), **P** palette (4 / 5), **D** drawer and app menu (6-7), **W** windows (8-11), **H** window
header (12), **K** keyboard (13), **Wg** widgets and Home floats (14-15), **G** wallpaper ground (17).
✓ reaches, ½ partly, ✗ does not reach, – not applicable.

| Control (card) | Key it writes | B | S | P | D | W | H | K | Wg | G |
|---|---|---|---|---|---|---|---|---|---|---|
| Look filmstrip (Global) | `terl.look.id` + Depth/Shine keys (TerlLookStore.java:123-130) | ✓ | ✓ | ½ (4 ✓ minus tint, 5 ✗) | ✗ | ½ (no tint) | ✗ | ✓ | ✗ | – |
| Custom Opacity / Blur (Global, only while Custom) | `terl.look.custom.{opacity,blur}` | ✓ | ✓ | ½ as above | ✗ | ✓ | ✗ | ✓ | ✗ | – |
| Custom Tint (Global) | `terl.look.custom.tint` | ✓ | ✓ | ✗ (v1 tint, TA:40239) | ✗ | ✗ (v1 tint, TA:39134-39138) | ✗ | ✓ | ✗ | – |
| Tint colour chips (Global) | `terl.look.tint` | ✓ glass; ½ ink (v1 tint %, TA:40415) | ✓ | ✗ | ✗ | ✗ (`mChrome.glass()`, TA:39118) | ✗ | ✓ | ✗ | – |
| Corners (Global) | `terl.look.corners` | ✓ | ✓ (callers pass radius; **inferred**) | ½ (4 ✓, 5 ✗) | ✗ (v1 drawer corner) | ✓ | ✗ (pill radius) | ½ keys only | ✗ | – |
| Margin (Global › Shape) | `terl_windows_gap` (TA:17012) | ✓ air at the edges | ✗ | ✗ | ✗ | ✓ gap | – | – | ✗ | – |
| Depth, Shine (Global › Refraction) | `fancier_glass_bend`, glass shine (StoredTerlLookStore.java:387-395) | ✓ | ½ stored route only | ½ | ½ v1 path | ½ stored route only | ✗ | **not verified** | **not verified** | – |
| Contrast (Global › Reading) | terminal contrast level (TA:17015-17020) | – | – | – | – | terminal text | – | – | – | – |
| Bar Opacity / Blur (Control bar) | `terl.look.own.control-bar.*` | ✓ | ✗ (by design) | ✗ | ✗ | ✗ | ✗ | ✗ | ✗ | – |
| Keyboard Opacity / Blur (Keyboard) | `terl.look.own.keyboard.*` | – | – | – | – | – | – | ✓ | – | – |
| Windows Opacity / Blur (Windows › Window) | `terl.look.own.windows.*` | – | – | – | – | ✓ (ground, terminal tint, Linux ground) | ✗ | – | – | – |
| Rim switch, Rim colour (Windows) | `terl_windows_rim`, `terl_windows_rim_colour` | ✗ | ✗ | ✗ | ✗ | focus rim only | – | – | – | – |
| Unfocused dim (Windows) | `terl_windows_unfocused_dim` | – | – | – | – | ✓ | – | – | – | – |
| Dim (Wallpaper & colours) | `terminal_wallpaper_dim` (TA:16765-16771) | ½ Live picture only (**inferred**) | ½ same | ½ | ½ | ✓ around windows | – | ½ | ✗ on Home | ½ Workspaces only |
| Reflection (Control bar) | `dock.reflection` (EditModeControls.java:122) | **not verified** under Terl | | | | | | | | |
| Keyboard form, width, float height, split gap (Keyboard) | layout store / keyboard prefs (EditModeControls.java:65-74) | – | – | – | – | – | – | **shown?** TD retires floating and split; whether `KeyboardCardRules` hides them: **not verified** | | |

Sliders reachable under Terl that write the **v1** grid: the v1 Appearance editor is not gated by Terl.
`openAppearanceSurface` has no Terl check (TA:26827-26841), and its doors stay live: the AI tool
`TOOL_APPEARANCE_SURFACE_EDITOR` (A/terminal/TerminalActionDispatcher.java:1366-1368), a widget's Appearance action
(A/wall/WidgetPaneFrame.java:512), launcherctl (TA:41860) and the pane controls (TA:30948). Its Global, Dock,
Status bar, Keyboard and Terminal cards write `look.*` (A/surfaces/SurfaceEditorController.java:569-580). Under
Terl they still move rows 5-7, 14-16 and the v1-sourced parts of rows 1, 3, 4, 8 (rim, tint), while the Dock and
Status bar cards describe surfaces that are gone (A38).

---

## 3. Gaps

| # | Symptom the user sees | Cause | Severity |
|---|---|---|---|
| G1 | Picking Solid, or dragging Custom's Opacity, leaves the app drawer, the held app's menu and the palette opened from a key as they were | Drawer and menu read `SheetGlass.of(preferences)` over the v1 grid (AppDrawerController.java:2074, 2084; SuggestionBarView.java:420); the palette uses Terl only when opened from the bar (TerminalCommandPaletteController.java:676, 734-736) | High |
| G2 | Home widgets never change with the Look, Custom or Tint | `LookGlassStyle`/`LookGlassSpec` read v1 (WidgetPaneFrame.java:152-155; LookGlassSpec.java:6-11); `TerlSurface.HOME_WIDGETS` has no reader | High |
| G3 | A second, hidden look: an "Appearance" door (AI tool, widget menu, launcherctl) opens the v1 editor, whose sliders change the drawer, menus and widgets and the rim of Terl glass, but not the bar, windows or keyboard | v1 editor ungated under Terl (TA:26827-26841; doors above) | High |
| G4 | Choosing a Tint colour tints the bar, sheets and keyboard but not windows or the bar's palette | `windowGlassSpec` and `material()` use `mChrome.glass()` and v1 tint strength (TA:39118, 39125, 39134-39138, 40231-40240) | Medium |
| G5 | Window headers stay a fixed grey capsule whatever Opacity, Blur or Corners say; at Corners 0 the capsules are still pills | TilingTabStrip.java:109-115, 351-356 hard-code alpha and radius; HDR:28-30 asks for concentric corners | Medium |
| G6 | Raising Depth or Shine bends the bar's edge but not the windows or sheets while Live blur is on; with Live blur off they do bend | Live route refracts only for the bar (`overLive(..., bar)` TA:40312; `overLive(..., false)` TA:39125); the stored route refracts (GlassStack.java:286) | Medium |
| G7 | Wallpaper dim, opened from the wallpaper on Home, does nothing on Home | `pageDimPercent` gives 0 off Terminal places (TerminalSurfacePolicy.java:109-112); TD "Looks": "One wallpaper behind the whole stack" | Medium (decision OPEN-1) |
| G8 | With dim set, a glass on the stored route looks lighter than the same glass on Live | `terlGlassFrame` samples the undimmed wallpaper blur cache (TA:40336-40344) while Live records the dimmed ground (**inferred**) | Low |
| G9 | The bar's ink correction is computed for a tint the bar does not wear | `controlBarFace` uses v1 `tintPercent` (TA:40415) while the glass uses `terlLooks().tintAmountPercent()` (TA:40306) | Low |
| G10 | Terl glass rim follows a v1 Rim cell no Terl control shows | `SheetGlass.terlSpec` `withRim(!global.rimOff())` (SheetGlass.java:62) | Low |
| G11 | ~~Withdrawn.~~ Settings search and terl.conf already say "Dock" and "Workspace", the names #482 chose (3876379d2, GLOSSARY "Dock"); the doc misread the pre-#482 code identifiers as on-screen names | – | – |
| G12 | Keyboard card may offer floating width, float height and split gap that TD retires | EditModeControls.java:65-74; visibility under Terl not verified | Low (check) |
| G13 | Margin moves windows and the bar but sheets keep their own side inset | Margin read only by ControlBarPlacement.java:94 and WindowLookSettings.java:64 | Low (decision OPEN-2) |
| G14 | (registry, not a slider) Terl glass on the stored route draws the wallpaper without being declared | TerlGlassWear.java:261-268 | Low |

---

## 4. Proposed mapping

**Target model: every glass a Terl user sees reads one resolver over the Terl look; the v1 grid is not read while
Terl is on.** It is A31 and A40 applied completely: one Look; own Opacity and Blur on the bar, the keyboard and
windows only; everything else Global's.

Surfaces group into the five `TerlSurface` values, extended in meaning, not in number:

- `CONTROL_BAR`: the bar, its full-screen handle pill, the A–Z strip when it joins the bar (TDEC "Home").
- `KEYBOARD`: the keyboard bed and its pill.
- `WINDOWS`: every window's ground (terminal, Linux, Display, Assistant), Float frames, and the window header's
  capsules and buttons.
- `SHEETS`: everything that opens over the windows: Overview, Workspace list, search and command palette (from
  any door), app drawer, app and window menus, folders, quick reply, tips, hint card, notices.
- `HOME_WIDGETS`: Home widgets and Home floats.

One rule per control:

1. **Look** sets Opacity and Blur for every surface that holds no own value, and Depth, Shine and the Auto tint
   mix for all glass. Natural because "one Look for everything" (A40 §4) must include the drawer and widgets.
2. **Custom Opacity / Blur / Tint**: exactly as a Look, while Custom is worn.
3. **Opacity** (own on B, K, W): the tint's alpha on that surface's glass. SHEETS wear the Look's with the 60%
   floor (A31 §2, SheetGlass.java:27); HOME_WIDGETS wear it without a floor. Header capsules wear the Windows
   value at the sheets' floor, so labels stay readable (OPEN-3).
4. **Blur** (own on B, K, W): the stop; grain follows the stop everywhere (TerlBlurStops.java:161-164).
5. **Tint colour and amount**: every glass, windows and palette included, and the bar's ink measure.
6. **Corners**: one radius for every glass. Nested pieces are concentric (header capsule = window corner minus
   its 10 dp padding, at least 4 dp, at most half the capsule, HDR:28-30); small panes clamp
   (`PaneShape.radiusForBounds` via WindowLook.java:108-109); keyboard keys scale (TerlKeyboardLook.java:67-72).
   Never negative; Terl never stores `-1` (StoredTerlLookStore.java:341), so `resolveAutoCornerRadiusDp` stays a
   v1-only path.
7. **Margin**: the air between glass and the screen edge and between glass pieces: window gap, bar air and the
   side inset of sheets (OPEN-2). A flush bar at 0 keeps its square bottom corners (TD card table).
8. **Depth and Shine**: every glass on both routes (A33 §2: "the realistic look is the default on every glass
   surface"). The Live route refracts for sheets and windows as it does for the bar.
9. **Rim** (Windows card): the focused window's accent rim only. The material's own rim (A33 §1, drawn by the
   shader) is always on under Terl; the v1 Rim cell is not read.
10. **Unfocused dim**: windows only.
11. **Wallpaper dim**: the ground of every place under Terl, Home included (OPEN-1), and every glass on either
    route sees it (A31 §5).
12. **The v1 Appearance editor** is not opened under Terl: each of its doors opens edit mode on the matching card
    (Global for Global, Bar for Dock and Status bar, Keyboard, Windows for Terminal).

### Open decisions (the developer's)

- **OPEN-1, Wallpaper dim on Home.** (a) Dim every place under Terl. Gain: the slider does something wherever it
  is opened (it opens from the wallpaper, also on Home); one wallpaper behind the stack reads as one ground. Lose:
  a bright Home wallpaper can no longer stay bright while Workspaces are dimmed. (b) Keep A31 §4: Workspaces only,
  and label the row "Dim behind windows". Gain: Home stays as the photo is. Lose: on Home the row does nothing
  visible. **Recommend (a)**: the Terl spec already says one wallpaper behind the whole stack.
- **OPEN-2, Margin reaches sheets.** (a) Sheets inset by Margin. Gain: one number spaces everything. Lose: at 0 the
  drawer and palette touch the screen sides. (b) Sheets keep their own inset. **Recommend (a)** with the sheet
  inset floored at the bar's air so it never goes below what the bar shows.
- **OPEN-3, header capsules are glass.** (a) Capsules are Windows glass at the sheets' floor. Gain: headers move
  with Opacity, Blur and Corners like the window under them. Lose: a little legibility at a clear Look. (b) Keep a
  solid capsule and only follow Corners. **Recommend (a)**; HDR already calls them "glass circle" buttons.

### Taken overnight (2026-12-02), for the developer to confirm

The developer was away; the orchestrating session took these so the build could proceed. Each is one commit
and reverts cleanly.

- **OPEN-1: (b), keep ADR 0031 §4.** "Home's pages have no wallpaper dim" is a recorded decision, so it was not
  undone overnight. The row says what it does ("Dim behind windows") instead of doing nothing silently. Option
  (a) stays on the table.
- **OPEN-2: deferred, no change.** Sheet insets are layout in the drawer and palette, which the launcher-basics
  session is changing tonight.
- **OPEN-3: a variant of (a).** Capsules take the Windows Opacity (at the sheets' 60% floor) and concentric
  Corners, but no glass of their own: they sit on the window's glass, which is already blurred, so a second
  sample would add GPU work and show nothing new.
- **Live refraction for sheets and windows (S2)** is built on its own branch and not merged until it is measured on
  pong: it adds a refraction program to every Live sheet and window.

---

## 5. Build plan

Slices are ordered; slices with disjoint files can run in parallel (S1 first, then S2, S4, S5, S6 together; S3
after the launcher-basics merge).

**S1. One pure resolver (new, no view code).** `A/look/TerlGlass.java`: `static Worn resolve(TerlSurface,
TerlLookStore, int marginDp)` returning opacity (floor applied for SHEETS, none for HOME_WIDGETS), blurDp, grain,
tint hue (null for Auto), tint amount, cornersDp, refract=true, rim=true, insetDp. Moves the floor from
`SheetGlass.terlSheetOpacityPercent` into it (keep the constant in `SheetGlass`). Test `TerlGlassTest`: every
surface × each shipped Look, Custom, and an own value; floor at 59/60/61; grain equals the stop's; Tint Auto vs a
colour vs Custom tint; HOME_WIDGETS never takes an own value.

**S2. Terl glass wears the resolver** (TA and chrome/ only). `TA.terlGlass` / `buildTerlGlass` (TA:40264-40330),
`material()` (TA:40221-40245: use `terlTintedGlass`, Terl tint amount), `windowGlassSpec` and both `TerlWindowGlass`
dress paths (TA:39110-39139: `terlTintedGlass`, `withTintStrength`), `controlBarFace` tint (TA:40415).
`SheetGlass.terlSpec` stops reading `global.rimOff()` (SheetGlass.java:57-63). `TerlGlassWear.overLive` refracts
for every caller (TerlGlassWear.java:441-455; callers TA:39125, 40312). Tests: `TerlGlassWearTest` (live material
spec with refraction for a sheet), a parity test that a window's stored and Live specs carry the same tint and
look. Performance: a refraction program per Live sheet and window is new GPU work; measure on pong before merging
(docs/agents/performance.md).

**S3. v1 sheets under Terl wear SHEETS** (needs the launcher-basics session's files; schedule after it merges):
`AppDrawerController.java:2074, 2084` and the drawer corner path, `SuggestionBarView.java:420`,
`SheetsController.java:1114-1135`, `TerminalCommandPaletteController.java:676, 734-736` (always take the Terl
material while Terl is on). Route through one `SheetLook` provider (Terl → `TerlGlass.resolve(SHEETS)`, else
`SheetGlass.of`). Test: a provider test switching the Terl flag. **Overlap**: the palette, the drawer (drawer→Home)
and folders are in `~/hd-worktrees/termux-launcher/launcher-basics`.

**S4. Widgets and Home floats wear HOME_WIDGETS**: `LookGlassStyle` / `LookGlassSpec` take their numbers from
`TerlGlass.resolve(HOME_WIDGETS)` while Terl is on; `HomeGlass.java:59` likewise. Test: `LookGlassSpecTest` case
under Terl. **Overlap**: Home is in launcher-basics (drawer→Home, folders); coordinate.

**S5. Window header capsules** (tiling/ only): `TilingTabStrip.java:109-115, 351-356` take radius from a pure
`HeaderCapsule.radiusPx(windowCornerDp, padDp, capsuleHeightPx)` (HDR:28-30) and their ground from
`TerlGlass.resolve(WINDOWS)` per OPEN-3. Test: `HeaderCapsuleTest` (corner 0, 26, 48; min 4; max half height).

**S6. Wallpaper dim** (after OPEN-1): `TerminalSurfacePolicy.pageDimPercent` takes a `terl` flag (all places);
`terlGlassFrame` (TA:40336-40344) samples a dimmed frame or the dim is laid over the stored backdrop. Test in
`TerminalSurfacePolicyTest`.

**S7. Doors and words**: `openAppearanceSurface` (TA:26827) opens edit mode on the mapped card while Terl is on (a
pure `EditorCard → EditModeController.Card` map with a test); `TerlLookSettingsAdapter.java:83-84` names "Control
bar" and "Windows"; check `KeyboardCardRules` hides the retired keyboard rows (G12); Margin's sheet inset per
OPEN-2 (sheets' layout, files depend on S3).

**S8 (optional, registry)**: declare the stored-frame route as WALLPAPER in `TerlGlassWear.dress`
(TerlGlassWear.java:261-268) so every Terl glass is in the registry.

Every slice ends with its tests and `scripts/contract-tests.sh` (settings declarations change in S7). Look on
pong is owed for S2, S4, S5, S6 (`project-docs/device-checks.md`).
