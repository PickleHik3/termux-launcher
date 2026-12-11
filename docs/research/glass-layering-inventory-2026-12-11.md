# Glass layering inventory under the Terl desktop

Date: 2026-12-11
Worktree read: `/home/amalvajdan/Projects/termux-launcher/app/wt-int-prism` (HEAD 2694cc91fa, includes today's `0eea07692d` floor share, `dbe30543dd` every surface wears the Look, `f6b7f96fe2` Float with no Blur).

## Question

Under `isTerlDesktopEnabled()`: which glass or tinted surfaces exist, which can appear above which, and exactly how is each one's glass dressed today under each shipped Look (Clear, Frosted, Tinted, Solid, Prism) and Custom's default?

## How to read this note

- Every claim carries a `path:line` in the worktree. `J` stands for `app/src/main/java/com/termux/app`, `TA` for `J/TermuxActivity.java`, `SH` for `termux-shared/src/main/java/com/termux/shared/termux/settings/preferences`.
- Numbers are computed from the code, with the arithmetic shown. "not determined" means I did not trace it or the code does not settle it.
- Percent is opacity of the tint fill over the glass picture (0 = clear, 100 = opaque). dp is Blur. Grain is the Blur stop's.
- No own values (control bar, keyboard, windows) are assumed held. Tint colour is Auto (no accent mixed) unless a column says otherwise.
- The previous audit notes (`terl-surface-map.md` was not found; `audit-A/B/floors`, `prism-fix-list`) were read as hints only. They describe the older `wt-prism` tree; several of their findings are already fixed here (popups at Blur 0, control bar tint layer, find bar, prompt sheets, keyboard card). Items below that differ from them are checked against this tree.

---

## 1. The machinery

### 1.1 Looks as shipped

| Look (id) | Opacity | Blur dp (stop) | Grain | Tint amount (Auto) | Depth bend dp | Shine | floorShare | Source |
|---|---|---|---|---|---|---|---|---|
| Clear (`minimal`) | 8 | 7 (stop pos 20) | 3 | 0 | 41 | 85 | 0 | `J/look/TerlLooks.java:42-43`, `:38` |
| Frosted (`frost`) | 60 | 25 (Mist, pos 75) | 7 | 0 | 27 | 50 | 100 (default) | `J/look/TerlLooks.java:44-45`, `J/look/TerlLookSource.java:43-45` |
| Tinted (`stock`) | 46 | 12 (Tint, pos 40) | 4 | 35 | 21 | 50 | 100 | `J/look/TerlLooks.java:46-47` |
| Solid (`solid`) | 92 | 0 | 0 | 0 | 0 | 30 | 100 | `J/look/TerlLooks.java:48` |
| Prism (`prism`) | 4 | 0 | 0 | 0 | 45 | 100 | 0 | `J/look/TerlLooks.java:49`, `:39` |
| Custom (`custom`) | Custom's own; a fresh Custom starts as the first Look (Clear): 8 | Custom's own: 7 | stop's: 3 | `customTint()`, default first Look's 0 | whatever was last worn (a Custom pick sets no physical) | same | 100 (no preset) | `J/look/StoredTerlLookStore.java:351-368`, `:199-202`, `:285-293` |

Arithmetic behind the table:
- Blur curve `blur = R(4 + 32 t^1.5)`, `grain = R(2 + 6t)`, `t = pos/100`, position 0 is blur 0 and grain 0 (`SH/FrostStops.java:36-50`). Stops 0,10,20,40,55,75,90,100 (`SH/FrostStops.java:21`). pos 20: 4+32(0.0894)=6.86 -> 7 dp, grain 3.2 -> 3. pos 40: 4+32(0.2530)=12.1 -> 12 dp, grain 4.4 -> 4. pos 75: 4+32(0.6495)=24.8 -> 25 dp, grain 6.5 -> 7 (round half up). Clear = stop 2, Tint = stop 3, Mist = stop 5, Solid = stop 0 (`SH/FrostStops.java:27-30`).
- Grain is the Blur stop's unless the Grain stop is set (`J/look/TerlBlurStops.java:61-64`).
- Depth: `bendForDepth(90) = 27 + round(18*30/40) = 27 + round(13.5) = 41`; `bendForDepth(100) = 45` (`SH/GlassMaterial.java:61-66`). Clear's physical is `bendForDepth(90)`, shine 85; Prism `bendForDepth(100)`, shine 100 (`J/look/TerlLooks.java:43,49`).
- Picking a shipped Look writes its bend and shine into the app-wide prefs; Custom writes none (`J/look/StoredTerlLookStore.java:285-293`); the renderer reads them from v1 prefs (`J/look/StoredTerlLookStore.java:134-143`).
- Tint amount: a non-Auto Tint colour mixes 35% in every Look (`J/look/TerlLookStore.java:45,72-74`); under Auto only Tinted mixes (35) and Custom uses `customTint()` (`J/look/StoredTerlLookStore.java:190-197`).
- A fresh install's Look is Frosted (`J/look/StoredTerlLookStore.java:273-274`).
- Only the control bar, keyboard and windows may hold an own Opacity/Blur; sheets and Home widgets always wear the Look (`J/look/TerlSurface.java:12-16`, `J/look/TerlGlass.java:155-158`).

### 1.2 Resolver and floors

- `TerlGlass.resolve(surface, look)`: opacity = `lift(value, opacityFloor(surface), floorShare)`, blur and grain unchanged (`J/look/TerlGlass.java:152-168`). `lift(v, f, s) = v` if `v >= f`, else `v + round((f - v) * s/100)` (`J/look/TerlGlass.java:60-63`).
- Opacity floors: SHEETS 60, CONTROL_BAR and KEYBOARD 30, WINDOWS and HOME_WIDGETS none (`J/look/TerlGlass.java:21,29,87-89,106-108`).
- `floorShare`: Clear 0, Prism 0, every other Look 100 (and Custom, whose preset is null) (`J/look/StoredTerlLookStore.java:199-202`).
- `resolveFloored` (the drawer's, `SheetLook.drawer`): SHEETS resolved at the Look's share, then opacity lifted toward 60 and blur toward `FLOOR_BLUR_DP` by the same share (`J/look/TerlGlass.java:187-189,202-212`). `FLOOR_BLUR_DP` = Mist = 25 dp (`J/look/TerlGlass.java:35-37`; 4+32(0.6495)=24.8).
- `resolveEditFloored` (edit mode surfaces and the first-run tip): the same with floors whole in every Look (`J/look/TerlGlass.java:197-200`).
- `global()` (Marks capsule): the Look's own Opacity/Blur, no surface, no floor (`J/look/TerlGlass.java:170-177`).
- `flooredWearsLive()` is false: a floored `terlGlass` sheet never records Live, it stands on the stored blurred wallpaper frame (`J/look/TerlGlass.java:72-74`, used at `TA:43130`). `coverOpacityPercent` makes the fill at least 94% when no wallpaper frame exists (`J/look/TerlGlass.java:43,82-84`).
- The control bar's tint correction layer is capped at `lift(0, 77, share)` of 255 (`J/controlbar/ControlBarTint.java:25,61-63`, `TA:43341-43343`).
- The shell windows' contrast floor (`WindowInkFloor`) lifts the ground by `floorShare`; 0 leaves the Look's alpha (`J/tiling/desktop/WindowInkFloor.java:47-52`).

### 1.3 Window layers and draw order

Back to front: GROUND, PAGES, CHROME, SHEETS, EDITOR, NOTICES (`J/window/WindowLayer.java:18-28`). `layerOf(view)` is the layer whose host is the view's nearest ancestor (`J/window/WindowLayers.java:118-130`), and the glass registry is told that actual layer, overriding the layer a caller named (`J/chrome/TerlGlassWear.java:285-286`).

Inside PAGES (the shell's relative layout), child order is: wall pages (Home, widgets) then the tiling desktop (tiles, Workspace Floats, Home's Floats), then the control bar, its handle, fold row and pills, then the bottom stack (the in-app keyboard), then the keyboard peek card (`TA:41338`, `TA:41794-41806`; the stack and pages share the relative layout, `app/src/main/res/layout/activity_termux.xml:118,845`). Home's Floats are a `FloatLayer` of the tiling view (`J/tiling/desktop/TilingDesktopView.java:396,787-790`).

CHROME holds the Home pill and page switch panel (`J/window/WindowLayer.java:21-22`, layout `window_layer_chrome` at `activity_termux.xml:1474`), the first-run tip card (`J/tips/TipCardView.java:103`), the Marks zoom (`J/statusbar/MarksLineView.java:1534`) and the chip controls (`J/statusbar/ChipControlsView.java:103`).
SHEETS holds the drawer, palette, terminal sheet, action sheets and rename chip (`J/window/WindowLayer.java:23-24`), and also the Switcher (`J/controlbar/Switcher.java:259`), quick reply (`J/controlbar/QuickReply.java:127`), the A-Z rail (`J/azrail/AzRail.java:82`), Workspace list/Overview (`J/overview/StackOverview.java:225`), the reading card (`J/controlbar/ReadingCardView.java:336`), the Home hold menu (`J/launcher/home/HomeHoldMenuView.java:131`) and every hosted popup (`J/launcher/popup/PopupGlassPolicy.java:29`, `J/launcher/popup/LayerPopupWindow.java:168,189`).
EDITOR holds edit mode (`J/window/WindowLayer.java:25-26`, `TA:39010-39013`); NOTICES holds notices, reset cards, help and the transient popups over the keyboard (`J/window/WindowLayer.java:27-28`, `J/notice/AppNotice.java:439`).

### 1.4 Glass service and recorder rules

- Registry order is layer, then worse priority first, then registration (`J/glass/GlassRegistry.java:42-43,110,429-433`). Priorities: DOCK 0 (bar, panels, popups), FLOAT 1, TILE 2, WIDGET 3 (`J/glass/GlassEntry.java:22-25`).
- The recorder records everything the window draws beneath a surface, "never the surface itself or anything above it", so glass on glass falls out (`J/chrome/LiveBackdrop.java:30-34`). Layers: GROUND (stored blurred wallpaper frame), PAGES (frozen pages), LOCAL (everything else beneath, blurred) (`J/chrome/BackdropLayers.java:9-40`).
- At most 8 effect-route Live surfaces; past that the worst priority, newest first, falls back to the stored wallpaper frame (`J/glass/GlassRegistry.java:46-55`, `:34-36`).
- A tile takes the PARITY route: only the stored frame, no recorder, no slot. A Float, the bar and a sheet take EFFECT (the recorder) (`J/glass/GlassResidency.java:23-25,128-137`).
- A surface wholly inside a sheet standing at rest on a later layer is granted the wallpaper frame and loses its Live slot while covered (`J/glass/GlassCover.java:15-23`, `J/glass/GlassRegistry.java:23-26`).
- A `terlGlass` surface registers an entry only if it samples: `samplesBackdrop = blur > 0 && opacity < 100` (`J/chrome/SheetGlass.java:46-48`, `TA:43129`). A glass with blur 0 or opacity 100 holds no entry and no Live picture; it is the tint fill alone.
- `TerlGlassWear.wants` asks LIVE only on Android 12+ GPU in the launcher window (`J/chrome/TerlGlassWear.java:130-133`, `J/chrome/PanelBackdropPolicy.java:76-78`).
- A panel (`PanelBackdrop`: drawer, palette, terminal sheet) shows a Live picture only when Live is granted and its radius is above 0; at radius 0 it shows the stored frame, i.e. draws no picture (`J/chrome/PanelBackdropPolicy.java:84-86`, `J/chrome/PanelBackdrop.java:294-300`). Panels register in SHEETS at DOCK priority (`J/chrome/PanelBackdrop.java:323-324`).
- Popups: `hostedInLayer = terl && hostLayer != null && !hostLayer.isAbove(SHEETS)` (`J/launcher/popup/PopupGlassPolicy.java:37-39`). Kind: not terl or not hosted -> SOLID; blur > 0 -> LIVE; blur 0 -> CLEAR (`J/launcher/popup/PopupGlassPolicy.java:61-64`). Fill alpha is the Look's opacity for LIVE and CLEAR, 255 for SOLID (`J/launcher/popup/PopupGlassPolicy.java:78-82`). A LIVE popup is a `PanelBackdrop` in the same window (`J/launcher/popup/PopupGlass.java:148-172`); CLEAR has no picture at all, fill over what is really beneath (`J/launcher/popup/PopupGlass.java:119,176`).

### 1.5 Refraction (what bends the picture)

- Stored-frame glass built by `GlassStack.build` hands the frame to `SharedFrameDrawable.setRefraction(spec.look, ...)`; the look is the user's Fancier Glass look when on, else `GlassRefraction.Look.DEFAULT` (`J/chrome/GlassStack.java:217-219,331`, `J/chrome/SharedFrameDrawable.java:183`). The shader needs Android 13 (`J/chrome/GlassRefraction.java:103-105`).
- A Live picture is refracted (a `RefractedPicture` program) only when `overLive(..., refract=true)`; only the control bar passes true (`J/chrome/TerlGlassWear.java:508-522`, `TA:43157-43195` via `bar`). Windows pass false (`TA:41269-41271`).
- The Look's Depth and Shine reach the renderer as v1 prefs (above); Fancier Glass only takes effect when the switch is on and the wallpaper is launcher-managed (`J/chrome/FancierGlassPolicy.java:48-50`, `TA:5567-5583`). So Depth/Shine per Look matter only then; otherwise refraction numbers are `DEFAULT` (not determined: whether Shine is read elsewhere with the switch off).

---

## 2. Every glass or tinted surface under Terl

Legend for "samples": **Live** = recorder picture of what is beneath (glass on glass); **stored** = stored pre-blurred wallpaper frame only (never sees windows/widgets); **none** = flat tint, no picture; **phys** = solid PhysicalSurface.
Opacity/blur columns give the source; the numbers per Look are in section 4.

| # | Surface | WindowLayer (actual) | Resolver / TerlSurface | Opacity source | Blur / grain / tint source | Refracts | Floor, veil, backing, scrim | Samples | Corner / rim | Cite |
|---|---|---|---|---|---|---|---|---|---|---|
| 1 | Wallpaper ground and dim | GROUND | none | the wallpaper; the dim is a page's own (not the Look) | n/a | no | page dim in the ground strip; reset deletes per-page dim | n/a | n/a | `J/window/WindowLayer.java:18`, `J/chrome/GroundStripView.java:14-18`, `J/look/PageLook.java:27` |
| 2 | Home widgets and their slab | PAGES (wall page) | HOME_WIDGETS via `SheetLook.widgets` | Look opacity, no floor | Look blur and grain; Tint colour and amount | stored frame: yes (GlassStack look); Live: not determined | +15 points body lift (`1 - (1-a)(1-l) = a + 0.15`), then a measured veil that may reach opaque; solid card on battery saver, outline text, high contrast, no frame | Live at WIDGET priority (3), the last in the budget | Global Corners (`widgetCornersDp`), rim on | `J/chrome/SheetLook.java:154-163,176-181`, `J/chrome/LookGlassStyle.java:78`, `J/chrome/OnGlass.java:775-790,821-827`, `J/launcher/home/HomeGlass.java:46`, `J/chrome/DeclaredSlabs.java:77`, `J/launcher/widget/builtin/BuiltinWidgetGlass.java:117-131` |
| 3 | AI page pane (Assistant) | PAGES (wall page) | widget recipe, HOME_WIDGETS through `HomeCardDress` | as widgets | as widgets | as widgets | as widgets (lift + veil + solid card) | Live at WIDGET priority | as widgets | `J/chrome/HomeCardDress.java:15-25`, `J/assistant/AssistantPageView.java:213-216` |
| 4 | Home page bar pill and dots | CHROME (Home pill layer) | widget recipe on the Look slab | as widgets | as widgets | Fancier lens when on (PageBarGlassStyle imports GlassRefraction) | widget card lift and veil; the well may keep the card's whole body | stored (not determined: Live) | pill | `J/wall/pageswitch/PageBarGlass.java:28-37`, `J/window/WindowLayer.java:21` |
| 5 | Tiled window (shell) ground | PAGES (tiling desktop) | WINDOWS via `WindowLookSettings` | Look opacity (own if held), no floor: ground alpha `round(op*255/100)` | Blur of WINDOWS | stored frame refracts (GlassStack) | `WindowInkFloor` lifts ground toward the widget veil in dark theme by floorShare; unfocused dim and navigation darken (user settings) | PARITY: stored frame only. At blur 0 no glass entry at all | window Corners, rim | `J/tiling/desktop/WindowLookSettings.java:70,85`, `J/tiling/desktop/TilingDesktopView.java:4207,4213,4227-4234,5263-5270`, `J/chrome/TerlWindowGlass.java:66-70`, `J/glass/GlassResidency.java:136` |
| 6 | Tiled window glass picture (shell: tint 0) | PAGES | WINDOWS | none in the picture (shell tint percent 0; the pane draws its own ground) | WINDOWS Blur and its grain; `.withRim(false)` | no (live path passes refract=false); stored path refracts | none | stored (tiles) | cut round, no own rim | `J/tiling/desktop/TilingDesktopView.java:4207`, `J/tiling/desktop/WindowLook.java:196-208`, `TA:41269-41271` |
| 7 | Linux window / Display card / Assistant card ground | PAGES | WINDOWS | tint percent = WINDOWS opacity; Linux content alpha is the user's Linux opacity (min 20) | WINDOWS blur; at blur 0 a flat `colorSurface` at `glassAlpha` | as 5 | none | PARITY (tile) or EFFECT (Float) | window corners | `J/tiling/desktop/TilingDesktopView.java:4166-4178,4191-4196,4207-4240`, `J/tiling/desktop/WindowLook.java:21-23` |
| 8 | Window titlebar (tile and Float) | PAGES | WINDOWS | `min(255, glassAlpha(op) + 0x40)` | none (flat tint of the ground colour) | no | +64/255 (25 points) step over the window | none | window radius | `J/tiling/desktop/TilingTabStrip.java:156,172-175`, `J/tiling/desktop/TilingDesktopView.java:523-526,4146` |
| 9 | Workspace Float and Home Float (tiling `FloatFrame`) | PAGES (above tiles and Home page, below the bar) | WINDOWS | as 5 | as 5 | stored: yes; Live: no | `Backing` solid ground only while the window wears a glass picture (blur > 0), none at blur 0 (`f6b7f96fe2`); titlebar as 8 | EFFECT route at FLOAT priority (1): sees tiles, widgets, Home | `floatRadiusPx`, rim | `J/tiling/desktop/TilingDesktopView.java:5445-5476,5510-5517`, `J/chrome/TerlWindowGlass.java:70`, `J/glass/GlassResidency.java:23-25` |
| 10 | Home float via the pane controller (`HomeFloatStyle`) | PAGES (pane) | WINDOWS | Windows opacity (`tintAlpha = glassAlpha`) | Windows blur and grain; stored frame at that blur | pane refraction (`paneGlassRefraction`) | widget-recipe veil `paneGlassVeil`, even-out at Windows opacity; frost filter keyed to opacity | stored | windows' Corners | `J/terminal/HomeFloatGlass.java:20-40`, `J/terminal/HomeFloatStyle.java:60-110,128-131`, `TA:5148-5158` |
| 11 | Control bar (Docked or Floating card) | PAGES | CONTROL_BAR via `terlGlass` | Look or own opacity, lifted toward 30 by floorShare | Blur of CONTROL_BAR; grain stop; Tint colour and amount | **yes**: Live picture through the refraction program; stored frame refracts too | tint correction layer up to `lift(0,77,share)`/255 in the Look's tint colour, measured on the kept face; capsule/pill backings below | **Live** (effect route), sees tiles, Floats, widgets, Home; also an entry named `dock` | Global Corners, rim on | `TA:43101-43150`, `TA:43584-43591`, `J/chrome/TerlGlassWear.java:508-522`, `J/controlbar/ControlBarTint.java:25,61-63`, `TA:43341-43343` |
| 12 | Bar palette/search inside the bar (Docked) | PAGES then SHEETS panel | SHEETS (`material()`), not floored | sheets opacity | sheets blur | no | Docked: hairline seam between parts; palette in the bar's glass is `mBarGlass` | panel Live in SHEETS | Global Corners | `TA:42999-43020`, `J/controlbar/DockedSheet.java:12-15,42-46`, `J/terminal/TerminalCommandPaletteController.java:535-536,920-935` |
| 13 | Peek card (keyboard handle band) | PAGES (above the stack) | KEYBOARD, or CONTROL_BAR while Docked joins | keyboard look | keyboard blur | stored/Live per `terlGlass` (bar=false: no program) | none | **Live** (effect route) | radius `peekTopRadiusPx`, 0 when not a capsule | `TA:43471-43482`, `J/controlbar/ControlBar.java:840`, `J/controlbar/DockedSheet.java:63-70`, `TA:41804` |
| 14 | Control bar pills, handle pill, fold row | PAGES | CONTROL_BAR via `terlGlass` | as 11 | as 11 | as 11 (bar flag only for the bar view itself) | each pill is its own registry entry `terl-control_bar-<id>` | Live, each counts against the 8 slots | h/2 | `J/controlbar/ControlBar.java:2205-2207,2221-2231`, `J/chrome/TerlGlassWear.java:112-116`, `TA:43110-43112` |
| 15 | Reading pill and workspace capsule backing | PAGES (in the bar) | none | fixed `CapsuleLook.TINT_ALPHA = 133/255` (52%) | none | no | halo-coloured backing, Look-blind | none | pill | `J/controlbar/CapsuleLook.java:15`, `J/controlbar/ReadingPill.java:16` |
| 16 | Place badge backing | PAGES (in the bar) | none | 52% minimum up to opaque, solved against black and white ground; accent wash 51/255 (20%) | none | no | Look-blind | none | pill | `J/controlbar/PlacePill.java:22,31-51`, `J/controlbar/ReadingPill.java:24` |
| 17 | In-app keyboard (Docked and Floating card) | PAGES (bottom stack) | KEYBOARD; CONTROL_BAR while Docked and not floating | `TerlKeyboardLook.opacityPercent` lifted toward 30 by floorShare; stack alpha 100 | keyboard blur and its Blur stop grain; Tint amount | stored frame refracts when blur > 0 (frame sampled through `SharedFrameDrawable`) | per-row legend veil may reach opaque (measured); band even-out; page ground drawn under the tint | **stored** only; not in the registry; opaque frame covers what is beneath it | card rim all round, Docked rim on the facing edge only | `J/look/TerlKeyboardLook.java:54-84`, `TA:8849-8895`, `TA:9948-9995`, `TA:10181-10200`, `J/controlbar/DockedSheet.java:63-70` |
| 18 | Keyboard handle and strip, height-adjust controls | PAGES / in keyboard | KEYBOARD (`terlTintSurface`) | keyboard look opacity | flat tint, grain | no | none | none | n/a | `TA:19325-19331`, `TA:43242-43247` |
| 19 | Keyboard card while the drawer opens over it | PAGES (keyboard host) | SHEETS floored | `resolveFloored` | floored blur and grain | stored | none | stored | card | `TA:9863-9872` |
| 20 | App drawer plane | SHEETS | SHEETS floored (`SheetLook.drawer`) | `resolveFloored` (share-lifted to 60) | floored blur (to 25) and grain; Tint | Live picture plain (not refracted) | **scrim**: 33% black behind it (`MAX_ALPHA 0x54`) and a matching veil on its picture; plane turns opaque only at opacity 100 | **Live** at DOCK priority (sees bar, keyboard, tiles beneath) | sheets corners | `J/chrome/SheetLook.java:127-133`, `J/launcher/drawer/AppDrawerController.java:2101-2112,2428-2440,2693`, `J/GlassBackdropTint.java:10` |
| 21 | Drawer cards, folders, section switch | SHEETS | SHEETS floored | same | same | stored frame (frost) | same | stored | card | `J/chrome/DrawerCardGlassStyle.java:105-117,175-187` |
| 22 | Drawer search pill | SHEETS | widget recipe on the drawer glass | drawer opacity | `drawerBlurDp` | no | widget lift and veil (`PageBarGlass`) | Live slab at FLOAT priority in SHEETS | capsule | `TA:8427-8433`, `TA:24106-24108`, `TA:5682-5702`, `J/wall/pageswitch/PageBarGlass.java:28-37` |
| 23 | Popups hosted in the sheets layer: app and long-press menus, keyboard handle menu, window buttons, status cards, notification popup | SHEETS | SHEETS via `PopupGlass.terlLook` (`SheetLook.sheets`, not floored) | sheets opacity, then a menu's own minimum lifted by floorShare (two menus set 88 and 90) | sheets blur and grain | no | none; LIVE needs blur > 0; CLEAR = fill only | LIVE: **Live** (sees what is beneath incl. the drawer); CLEAR: nothing, fill over the real content; SOLID outside the layer | Global Corners, rim stroke | `J/launcher/popup/PopupGlass.java:82-93`, `J/launcher/popup/AnchoredMenu.java:317-339,349-366`, `J/controlbar/KeyboardHandleMenu.java:116-124`, `J/tiling/desktop/WindowButtons.java:118-126`, `J/statusbar/StatusCardHost.java:194-205`, `J/launcher/widget/builtin/NotificationsWidgetView.java:352-360`, `J/statusbar/PinnedNotificationsView.java:1504`, `J/SuggestionBarView.java:7663` |
| 24 | Page bar raised popup (`ElevatedGlass`) | not determined (page bar popup) | SHEETS raised | `o + (100-o)*0.12` capped 80, never below base | blur `max(1.5b, b+8)` to 48, 0 stays 0; grain `max(1.6g, g+4)` to 50 | stored (rim x1.5) | raised, denser | stored | page bar | `J/chrome/ElevatedGlass.java:24-26,56-60,72-90`, `TA:35051-35058` |
| 25 | Physical surfaces: Home hold menu, window menu, reading card, Switcher | SHEETS | none (PhysicalSurface RAISED) | solid tonal fill | none | no | real shadow, lit edge | none, "never see-through" | per spec | `J/chrome/surface/PhysicalSurface.java:6-9`, `J/launcher/home/HomeHoldMenuView.java:18,131`, `J/controlbar/WindowMenuView.java:93`, `J/controlbar/ReadingCardView.java:134`, `J/controlbar/SwitcherView.java:132` |
| 26 | Window menu glass variant (bar's held-mark sheet) | SHEETS | SHEETS via `sheetStyle` | sheets opacity | sheets blur | no | none | Live (via `terlGlass`) | bar radius | `J/controlbar/ControlBar.java:3150-3169` (`sheetStyle` at 3161), `TA:41948-41950` |
| 27 | Quick reply card | SHEETS | SHEETS | sheets | sheets | no | none | Live | bar radius | `TA:38049-38052`, `J/controlbar/QuickReply.java:127-131` |
| 28 | Workspace list / Overview sheet | SHEETS | SHEETS | sheets (first frame: flat tint at the same opacity) | sheets | no | none | Live after the first frame | overview corner | `TA:37906-37926`, `J/overview/StackOverviewView.java:189-201` |
| 29 | Command palette (not in the bar) | SHEETS | SHEETS | sheets | sheets blur | no | none | Live panel `palette` | Global Corners | `TA:42999-43020`, `J/terminal/TerminalCommandPaletteController.java:694,920-935` |
| 30 | Terminal prompt sheets: plane and card | SHEETS | SHEETS | plane at sheets blur; card = flat tint at sheets opacity | `terminalSheetBlurDp` (sheets) | no | none | Live plane `sheet`; card none | card corner | `TA:8413-8418`, `J/chrome/sheets/SheetsController.java:1088-1101`, `TA:29827-29832`, `J/terminal/TerminalSheetController.java:869` |
| 31 | Terminal hint cards (keybind) | not determined (layerOf) | SHEETS | sheets | sheets | no | none | Live | bar radius | `TA:42581-42583`, `J/terminal/keybind/TerlHintCardView.java:470` |
| 32 | Terminal scrollback find bar | not determined | CONTROL_BAR numbers, `terlTintSurface` | `min(45, 0.6 x bar opacity)` | flat, no blur; grain | no | none | none | n/a | `TA:25259-25268`, `TA:43250-43252` |
| 33 | Rename chip | SHEETS | SHEETS flat tint | sheets opacity | no blur; grain | no | none | none | 20 dp pill | `TA:25396-25405` |
| 34 | Marks / title capsule | CHROME (zoom) | `TerlGlass.global` | Look opacity, no floor | Look blur (stored frame only), grain | no | none; stored on purpose (Live would ghost the readings) | stored | capsule | `TA:21040-21050`, `TA:21058-21090` |
| 35 | Chip controls, Marks zoom | CHROME | not determined | not determined | not determined | not determined | not determined | not determined | not determined | `J/statusbar/ChipControlsView.java:103`, `J/statusbar/MarksLineView.java:1534` |
| 36 | A-Z rail (bar search) | SHEETS | SHEETS | sheets | sheets | no | none | Live | rail | `TA:38106-38109`, `J/azrail/AzRail.java:82` |
| 37 | A-Z pull tab and letters' sheet | not determined | CONTROL_BAR, `terlTintSurface` | bar opacity lifted toward 85% by floorShare | flat | no | `AzTabPolicy` floor 85% x share | none | tab | `TA:14570-14584` (floor `lift` at 14580-14581) |
| 38 | A-Z side column | wall (Dock row) | none under Terl | none | none | none | the glass switch is v1's alone: `glassShown = !terl && stored` | none | n/a | `J/launcher/az/AzShowMode.java:70-79` |
| 39 | Edit mode bar, cards, Add sheet, Dock editor, widget picker | EDITOR | SHEETS edit-floored | `resolveEditFloored` | edit-floored blur 25, grain | stored refracts | `OpaqueBacking` solid under the frame, fill >= 94% with no frame | **stored** only (floored never Live) | card radius | `TA:43080-43092`, `TA:43101-43150`, `TA:43197-43200`, `J/look/TerlGlass.java:197-200`, `J/chrome/OpaqueBacking.java:23-26` |
| 40 | First-run tip card | CHROME | SHEETS edit-floored | as 39 | as 39 | as 39 | as 39 | stored | bar radius | `TA:42133-42139`, `J/tips/TipCardView.java:103,245` |
| 41 | Notices and toasts (`AppNotice`) | NOTICES | none (terminal dress) | fixed `FILL_ALPHA 246/255` (96.5%) | none | no | hairline stroke alpha 70 | none | terminal's radius or 4 dp min | `J/notice/TerminalDress.java:51-57,141-153`, `J/notice/AppNotice.java:439` |
| 42 | Reset cards, help overlay | NOTICES | not determined | not determined | not determined | not determined | not determined | not determined | n/a | `J/setup/GlassResetNudgeCard.java:95`, `J/window/WindowLayer.java:27` |
| 43 | Display card's keyboard blur | PAGES | COMPOSITOR | n/a | system blur | n/a | n/a | compositor | n/a | `J/chrome/KeyboardFrost.java:108` (not determined beyond this) |
| 44 | Dock edge glow and press effects | PAGES | none | n/a | n/a | n/a | not a glass fill | n/a | n/a | not determined |

Notes on specific rows:
- Row 8: the titlebar step is why a Prism window (body 4%) carries a 29% band.
- Row 11: the bar's registry element is `dock`; its glass is built by `buildTerlGlass` and uses `overLive(..., bar)` so only it refracts a Live picture (`TA:43157-43195`, `J/chrome/TerlGlassWear.java:508-522`).
- Row 17: the keyboard does not call `declare`/`register`; the only keyboard registry entry is the Compositor one for the X11 screen (`J/chrome/KeyboardFrost.java:108`). Its picture is the stored frame (`TA:9958-9976`).
- Row 23: which layer the host is in decides LIVE/CLEAR versus SOLID; a popup opened from a view in EDITOR or NOTICES, or in no layer, is `hostedInLayer == false` and so a solid card in every Look (`J/launcher/popup/PopupGlassPolicy.java:37-39,61-62,78-80`).
- Row 38: the earlier audits listed the side A-Z glass as a v1-number bug; it is now letters-only by decision (`J/launcher/az/AzShowMode.java:70-79`).

---

## 3. Stacking matrix

### 3.1 What can be directly beneath each surface

| Upper surface (layer) | Can have directly beneath it | Does its glass sample what is beneath? | Rule |
|---|---|---|---|
| Tile (PAGES) | wallpaper and ground strip only (tiles do not overlap) | stored frame only | `J/glass/GlassResidency.java:128-137` |
| Float over Home or tiles (PAGES, tiling) | Home widgets, tiles, other Floats | **Live** when blur > 0 (effect route). At blur 0 the window has no glass entry; widgets show through the Look's tint fill | `J/glass/GlassResidency.java:23-25`, `J/chrome/TerlWindowGlass.java:66` |
| Float over Float | the lower Float's glass | Live, so a blur of a blur (glass on glass) | `J/chrome/LiveBackdrop.java:30-34` |
| Control bar (PAGES, above the desktop) | Floats, tiles, Home widgets and pages | **Live** (effect route), refracted | `TA:41794`, `J/chrome/TerlGlassWear.java:508-522` |
| Docked keyboard (PAGES stack) | only the ground (the desktop ends where the stack begins) | stored | `TA:41338`, `TA:41304-41306` doc of `installTilingDesktop` |
| Floating keyboard card | Floats, tiles, widgets, the bar | **stored frame**: an opaque wallpaper picture under the tint, so it covers rather than shows them; not Live | `TA:9948-9995`, `J/glass/GlassRegistry.java` has no keyboard entry |
| Peek card (PAGES, over the stack) | the keyboard, the bar | Live | `TA:43471-43482` |
| Drawer, palette, terminal sheet (SHEETS) | everything in PAGES and CHROME: bar, keyboard, Floats, tiles, widgets, tip card, pill | **Live** when blur > 0 (ground, pages, local layers); at blur 0 none | `J/chrome/PanelBackdrop.java:323-324`, `J/chrome/PanelBackdropPolicy.java:84-86` |
| Popup menu (SHEETS) | the drawer, palette, quick reply, bar, keyboard, tiles, widgets | LIVE kind: **Live** (blur of the drawer's text); CLEAR kind: nothing, the 4% or 92% fill alone | `J/launcher/popup/PopupGlassPolicy.java:61-64` |
| Popup menu from EDITOR/NOTICES | edit cards, notices | solid card, samples nothing | `J/launcher/popup/PopupGlassPolicy.java:37-39,61-62` |
| Home hold menu, window menu, reading card, Switcher (SHEETS) | anything | none, solid | `J/chrome/surface/PhysicalSurface.java:6-9` |
| Quick reply, A-Z rail, Workspace list, hint cards (SHEETS) | PAGES and CHROME, other sheets | Live (via `terlGlass`) | `TA:38049-38052`, `TA:38106-38109`, `TA:37906-37926`, `TA:42581-42583` |
| Edit mode cards and sheets (EDITOR) | every other layer | stored frame under an opaque backing; the surfaces beneath vanish by design | `J/look/TerlGlass.java:67-74`, `TA:43130,43197-43200` |
| Tip card (CHROME) | PAGES | stored, floored | `TA:42133-42139` |
| Notices (NOTICES) | everything | none, 96.5% flat | `J/notice/TerminalDress.java:57` |
| Rename chip, find bar, Marks capsule, terminal sheet card, A-Z tab | the page they stand on | none or stored; never a picture of beneath | `TA:25396-25405`, `TA:25259-25268`, `TA:21058-21090` |
| Home widgets (PAGES) | wallpaper and ground | Live at the lowest priority; nothing else is beneath a widget | `J/glass/GlassEntry.java:25` |

### 3.2 Pair cases asked about

- Menu over drawer: the menu is a SHEETS child added after the drawer (`J/launcher/popup/LayerPopupWindow.java:168-189`), so the recorder includes the drawer in its local layer. Frosted, Tinted, Clear, Custom: LIVE, blur of the drawer. Solid and Prism: CLEAR, no picture (`J/launcher/popup/PopupGlassPolicy.java:61-64`).
- Float over widgets: Float is later in PAGES than the wall (`TA:41338`), Live, blur at Windows blur; at blur 0 widgets read straight through.
- Keyboard over window: only a Floating keyboard card can overlap a window; it draws a stored frame, not the window (`TA:9948-9995`).
- Palette over keyboard: palette is SHEETS above PAGES; Live blur at sheets blur, 0 under Prism/Solid (`TA:42999-43020`).
- Edit card over everything: EDITOR, stored frame plus opaque backing (`TA:43197-43200`).
- Drawer over bar: the bar's own Live entry is covered where the drawer lies wholly over it and is granted the wallpaper frame meanwhile (`J/glass/GlassCover.java:15-23`).
- Bar over Float: the bar is Live and registered after the Float in the same layer (`J/glass/GlassRegistry.java:429-433`), so the bar blurs the Float's glass.

---

## 4. Per-Look numbers each surface wears today

Notation `op / blur / grain / tint` (tint is the Look's Auto mix, percent). Shares: Clear 0, Prism 0, Frosted/Tinted/Solid/Custom 100.
Custom column = Custom at its default (Clear's 8 / 7 dp / tint 0) with `floorShare` 100.

| Surface (resolver) | Clear | Frosted | Tinted | Solid | Prism | Custom default |
|---|---|---|---|---|---|---|
| Control bar and keyboard (floor 30) | 8 / 7 / 3 / 0 | 60 / 25 / 7 / 0 | 46 / 12 / 4 / 35 | 92 / 0 / 0 / 0 | 4 / 0 / 0 / 0 | 30 / 7 / 3 / 0 |
| Bar tint-layer cap (of 255) | 0 | 77 | 77 | 77 | 0 | 77 |
| Windows ground (WINDOWS) | 8 / 7 / 3 / 0 | 60 / 25 / 7 / 0 | 46 / 12 / 4 / 35 | 92 / 0 / 0 / 0 | 4 / 0 / 0 / 0 | 8 / 7 / 3 / 0 |
| Window ground alpha (of 255) | 20 | 153 | 117 | 235 | 10 | 20 |
| Window titlebar alpha (of 255, +64 cap 255) | 84 (33%) | 217 (85%) | 181 (71%) | 255 (100%) | 74 (29%) | 84 (33%) |
| Window glass entry | yes (7 > 0) | yes | yes | no | no | yes |
| Home widgets slab (HOME_WIDGETS) | 8 / 7 / 3 / 0 | 60 / 25 / 7 / 0 | 46 / 12 / 4 / 35 | 92 / 0 / 0 / 0 | 4 / 0 / 0 / 0 | 8 / 7 / 3 / 0 |
| Widget body with +15 lift (before the measured veil) | 23% | 75% | 61% | 100% | 19% | 23% |
| Sheets via `resolve` (menus, palette, quick reply, A-Z rail, Workspace list, hint cards, terminal sheet, rename chip) | 8 / 7 / 3 / 0 | 60 / 25 / 7 / 0 | 60 / 12 / 4 / 35 | 92 / 0 / 0 / 0 | 4 / 0 / 0 / 0 | 60 / 7 / 3 / 0 |
| Sheets entry samples (blur > 0 and op < 100) | yes | yes | yes | no | no | yes |
| Drawer, keyboard card under drawer (`resolveFloored`) | 8 / 7 / 3 / 0 | 60 / 25 / 7 / 0 | 60 / 25 / 7 / 35 | 92 / 25 / 7 / 0 | 4 / 0 / 0 / 0 | 60 / 25 / 7 / 0 |
| Edit surfaces and tip (`resolveEditFloored`) | 60 / 25 / 7 / 0 | 60 / 25 / 7 / 0 | 60 / 25 / 7 / 35 | 92 / 25 / 7 / 0 | 60 / 25 / 7 / 0 | 60 / 25 / 7 / 0 |
| Edit fill with no frame (`max(94, op)`) | 94 | 94 | 94 | 94 | 94 | 94 |
| Popup kind (sheets blur) | LIVE | LIVE | LIVE | CLEAR | CLEAR | LIVE |
| Popup fill alpha (of 255) | 20 | 153 | 153 | 235 | 10 | 153 |
| Marks capsule (`global`, stored) | 8 / 7 | 60 / 25 | 46 / 12 | 92 / 0 | 4 / 0 | 8 / 7 |
| Find bar flat (`min(45, 0.6 x bar op)`) | 4.8 | 36 | 27.6 | 45 | 2.4 | 18 |
| Page bar raised popup (op / blur / grain) | 19 / 15 / 7 | 65 / 38 / 11 | 65 / 20 / 8 | 92 / 0 / 4 | 16 / 0 / 4 | 65 / 15 / 7 |
| Notices | 96.5 | 96.5 | 96.5 | 96.5 | 96.5 | 96.5 |
| Pills backing, drawer scrim | 52 / 33 | 52 / 33 | 52 / 33 | 52 / 33 | 52 / 33 | 52 / 33 |
| Depth bend / Shine (Fancier on) | 41 / 85 | 27 / 50 | 21 / 50 | 0 / 30 | 45 / 100 | last worn |

Arithmetic and citations for the cells:
- Bar and keyboard: `lift(op, 30, share)`; Clear and Prism stay (share 0), Custom `8 + round((30-8)*1.0) = 30`; others already above 30 (`J/look/TerlGlass.java:60-63,106-108`, `J/look/TerlKeyboardLook.java:68-72`). Cap: `lift(0, 77, share)` is 0 or 77 (`J/controlbar/ControlBarTint.java:61-63`).
- Window ground alpha `round(op x 255/100)`: 8 -> 20.4 -> 20; 60 -> 153; 46 -> 117.3 -> 117; 92 -> 234.6 -> 235; 4 -> 10.2 -> 10 (`J/tiling/desktop/WindowLook.java:240-242`). Titlebar `min(255, that + 64)` (`J/tiling/desktop/TilingTabStrip.java:156,173-175`).
- Window glass entry only at blur > 0 (`J/chrome/TerlWindowGlass.java:66-69`).
- Widget body: `min(1, a + 0.15)`: 0.08 -> 23%; 0.60 -> 75%; 0.46 -> 61%; 0.92 -> 1.07 -> 100%; 0.04 -> 19% (`J/chrome/OnGlass.java:775-790`).
- Sheets: opacity `lift(op, 60, share)`: Tinted 46 -> 60, Custom 8 -> 60, Frosted 60, Solid 92, Clear 8 and Prism 4 unlifted (`J/look/TerlGlass.java:152-168`).
- Drawer: blur `lift(blur, 25, share)` then `snap`: Tinted 12 -> 25, Solid 0 -> 25, Custom 7 -> 25; Clear and Prism unlifted (`J/look/TerlGlass.java:202-212`); grain follows the new stop: 25 dp is stop 5, grain 7.
- Edit: floors whole: opacity `max(60, op)`, blur `max(25, blur)`, so Prism, Clear and Custom 60/25/7 (`J/look/TerlGlass.java:197-212`). With no frame, `max(94, op)` (`J/look/TerlGlass.java:82-84`).
- Popup: kind and fill `round(255 x op/100)`: 8 -> 20; 60 -> 153; 92 -> 234.6 -> 235; 4 -> 10 (`J/launcher/popup/PopupGlassPolicy.java:61-64,78-82`). Tinted uses the lifted 60 -> 153. A menu's minimum opacity lifts by share: Prism/Clear unlifted, others 88 or 90 on those two menus only (`J/launcher/popup/AnchoredMenu.java:355-357`).
- Find bar: `0.6 x barOpacity`, cap 45: Custom bar 30 -> 18 (`TA:43250-43252`).
- Raised popup: opacity `max(base, min(80, round(base + (100-base) x 0.12)))`, blur `max(round(1.5b), b+8)` capped 48 (0 stays 0), grain `max(round(1.6g), g+4)` capped 50: Clear 8 -> 19.04 -> 19; blur max(10.5->11, 15) = 15; grain max(round(4.8)=5, 7) = 7. Frosted 60 -> 64.8 -> 65; blur max(37.5->38, 33) = 38; grain max(11, 11) = 11. Tinted/Custom: sheets 60 -> 65; blur 12 -> max(18, 20) = 20; 7 -> 15; grain 4 -> max(6, 8) = 8; 3 -> 7. Solid 92 -> 92.96 -> 93 -> capped 80 but never below 92, so 92; blur 0; grain max(0, 4) = 4. Prism 4 -> 15.52 -> 16; grain 4 (`J/chrome/ElevatedGlass.java:24-26,72-90`, source of sheets numbers `TA:35051-35058`).
- Notices: 246/255 = 96.5% (`J/notice/TerminalDress.java:57`). Pill backing 133/255 = 52% (`J/controlbar/CapsuleLook.java:15`). Scrim 0x54/255 = 33% (`J/GlassBackdropTint.java:10`).

---

## 5. Known problem cases

Each is how stacking or dressing reads badly today, with the code path. Whether each is a defect or intended is the developer's call.

1. **Prism: a clear menu over the clear drawer, text over text.** Drawer is `resolveFloored` with share 0: 4% opacity, blur 0 (`J/look/TerlGlass.java:187-189,202-212`), so no frost or picture is cut for it (`J/launcher/drawer/AppDrawerController.java:2428-2450`; `PanelBackdropPolicy.layeredKind` is STORED at radius 0, `J/chrome/PanelBackdropPolicy.java:84-86`). The menu is a CLEAR popup, a 4% fill with no picture (`J/launcher/popup/PopupGlassPolicy.java:61-64`, `J/launcher/popup/PopupGlass.java:176`). The drawer's app labels and the menu's rows stand on 4% over each other and over Home. Only the 33% scrim behind the drawer darkens anything (`J/launcher/drawer/AppDrawerController.java:2693`).
2. **Prism and Solid bars, sheets, windows: no glass entry, only a tint.** `samplesBackdrop` needs blur > 0; Prism and Solid have blur 0, so the control bar, palette, Workspace list, quick reply, A-Z rail and every `terlGlass` sheet register nothing and draw the tint alone (`J/chrome/SheetGlass.java:46-48`, `TA:43129`). Windows register nothing at blur 0 (`J/chrome/TerlWindowGlass.java:66-69`). A Float over widgets under Prism or Solid shows sharp widget text under its terminal text (Prism 4%, Solid 92% covers).
3. **Solid is frosted in one place and flat in the others.** Solid's drawer lifts blur 0 -> 25 (floored, share 100) while its palette, popups, bar and windows are blur 0 (`J/look/TerlGlass.java:202-212`). Within one Look the drawer reads frosted at 92% and a popup over it reads as a flat 92% CLEAR card.
4. **Double frost under Frosted and Tinted.** A drawer (25 dp, 60%) is a Live panel over the bar and Floats that are themselves 25 dp glass; the recorder includes their glass, so the drawer blurs a blur, then a 33% scrim veil is laid on its picture (`J/chrome/LiveBackdrop.java:30-34`, `J/launcher/drawer/AppDrawerController.java:2440`). A Frosted menu over that drawer blurs it again.
5. **Window titlebar thicker than its window.** The step is +64/255 whatever the Look, so Prism's 4% body carries a 29% band, Clear's 8% a 33% band, and Solid caps at 100% (`J/tiling/desktop/TilingTabStrip.java:156,173-175`).
6. **Fixed backings ignore the Look.** Reading pill and workspace capsule are 52% in every Look, so on a 4% Prism bar they read as dark slabs (`J/controlbar/CapsuleLook.java:15`, `J/controlbar/ReadingPill.java:16`); the Place badge is 52% to opaque (`J/controlbar/PlacePill.java:31-51`).
7. **Two menu families side by side.** Home hold menu, window menu, reading card and Switcher are solid PhysicalSurfaces in every Look, while long-press menus, the keyboard handle menu, window buttons and status cards are Look glass (`J/chrome/surface/PhysicalSurface.java:6-9`, `J/launcher/popup/PopupGlass.java:82-93`). In one gesture sequence both can appear (for example the Home hold menu then an app menu).
8. **Edit mode is opaque under every Look, including Prism.** EDITOR surfaces are edit-floored to 60/25 on a stored frame, with an opaque backing and 94% fill with no frame (`TA:43130,43197-43200`, `J/look/TerlGlass.java:197-200,82-84`). The editor you pick Prism in does not look like Prism; that is a decision, recorded at `J/look/TerlLooks.java:15-20`.
9. **Floating keyboard card covers instead of showing.** It draws an opaque stored wallpaper frame under its tint and is not in the registry, so over a Float it shows frosted wallpaper where the Float is, while the bar over the same Float is Live (`TA:9948-9995`, `TA:10181-10200`). At blur 0 (Prism, Solid) it has no frame and is just the tint (`TA:9957`).
10. **Popups outside the sheets layer are solid in every Look.** A popup opened from a view in EDITOR or NOTICES, or in no layer, takes SOLID and fills alpha 255 (`J/launcher/popup/PopupGlassPolicy.java:37-39,61-62,78-80`).
11. **Rename chip, find bar, Marks capsule, terminal sheet card, A-Z tab: no frost under any Look.** They are `terlTintSurface` flats or stored-frame only, so over text they have only a fill (Prism 2.4-4%, Frosted 36-60%) (`TA:43242-43247`, `TA:25259-25268`, `TA:25396-25405`, `TA:21058-21090`).
12. **Raised page-bar popup blurs of 15, 20 and 38 dp are not Frost stops.** The stops are 5, 7, 12, 17, 25, 31, 36 and the blur cache is sized for those (`SH/FrostStops.java:21,36-43`, `J/look/TerlBlurStops.java:104-107`); `ElevatedGlass.blurDp` does not snap (`J/chrome/ElevatedGlass.java:72-77`). Whether the cache snaps or makes ad hoc radii is not determined.
13. **Live slot budget of 8.** Bar, every pill (each its own entry, `TA:43110-43112`), peek card, palette, drawer, drawer search pill, popups, Floats and widgets share 8 effect-route slots; past that a surface falls to the stored wallpaper frame, i.e. its glass stops seeing what is beneath (`J/glass/GlassRegistry.java:46-55,34-36`).
14. **Custom's default is Clear's numbers with full floors.** Custom at default is 8% / 7 dp but with `floorShare` 100, so its bar is 30%, sheets 60%, drawer 60%/25 dp, while Clear is 8% everywhere (`J/look/StoredTerlLookStore.java:199-202,351-363`).
15. **Notices are 96.5% opaque in every Look** and stand above everything (`J/notice/TerminalDress.java:57`, `J/window/WindowLayer.java:27-28`).
16. **Window Ink floor is invisible under Clear and Prism** but still lifts Frosted, Tinted, Solid and Custom in the dark theme by a measured amount (not computable statically) (`J/tiling/desktop/WindowInkFloor.java:47-52`).

---

## 6. Open questions

- Two Home float routes exist: `TerminalPaneController` windows dressed by `HomeFloatStyle` (`J/terminal/TerminalPaneController.java:4135-4141`) and tiling `FloatFrame`s in `mHomeFloats` (`J/tiling/desktop/TilingDesktopView.java:396,787-790`). Which a user sees in each state, and whether both can draw a slab and a window glass at once (double fill), is not determined.
- Rows 4, 24, 31, 32, 35, 37, 42, 43, 44 of section 2 have layers or numbers I did not trace.
- Refraction: whether Depth and Shine per Look are read anywhere with Fancier Glass off is not determined; the stored-frame path refracts with `Look.DEFAULT` regardless (`J/chrome/GlassStack.java:217-219`).
- Widgets: whether a widget at Blur 0 holds a frame (affects `solidFallback`) was not traced to the end; `slabShown` is the gate (`J/chrome/LookGlassStyle.java:202-204`).
- Whether the palette inside the bar (`mBarGlass`) stands in PAGES or SHEETS in each Form was not determined (`J/terminal/TerminalCommandPaletteController.java:253,530,609`).
- Appearance editor card (`SurfaceEditorController`) and the setup sheet glass were not traced.
- Whether Prism popups CLEAR at 4% should keep a floor (design question) and whether Solid's drawer frost is intended: both are Look design decisions, not code facts.
