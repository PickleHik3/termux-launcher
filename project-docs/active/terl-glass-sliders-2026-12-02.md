# Terl glass sliders: what shipped overnight and what is left (2026-12-02)

Research: `docs/research/terl-glass-sliders-2026-12-02.md`. Merged into `v2-redesign` at `6420b3915`
after seven blind review rounds (the last passed with P3s only), the full unit suite and the contract
tests. Checked on the emulator (tl16b) in three rounds; nothing seen on pong yet.

## Shipped

- One resolver (`look/TerlGlass`) answers every Terl glass: Look, Custom, Tint colour and amount,
  Corners. The Tint now reaches windows (open ones restyle on a change) and the Dock's palette; the
  material rim no longer follows a hidden v1 cell; the Dock's ink is measured again on a hue change.
- The drawer (card, Apps | Categories switch, blur on both routes), the held-app category and
  shortcut menus (opacity, tint, Corners) and Home widgets follow the Terl look (`chrome/SheetLook`).
- Window header capsules follow Workspace Opacity (never below 60%) and Corners (4 dp minimum).
- Under Terl the Appearance doors (AI tool, widget menu, launcherctl, Settings rows, palette) open
  edit mode on the matching card, Home included. The Wallpaper doors are unchanged (see below).
- "Dim behind windows" names the wallpaper dim row; Dock and Workspace keep their #482 names.
- Stored-frame Terl glass is declared in the glass registry as Wallpaper.

## Decisions taken overnight, to confirm

1. **Wallpaper dim on Home** stays off (ADR 0031 §4); the row is labelled "Dim behind windows".
2. **Margin does not inset the drawer or palette** yet (deferred; that layout was moving overnight).
3. **Header capsules** follow Opacity and Corners but draw no blur of their own (they sit on the
   window's blurred glass). At Opacity 100 they are now fully solid (were 85%).
4. **With blur off** (Solid, Blur 0) menu plates fill with the Terl tint base, not M3's surface
   container.
5. **Windows at Blur 0** keep a flat surface colour without the Tint hue; the Dock, sheets and menus
   take the hue. Say if Solid windows should carry the Tint.
6. **The held-app app menu card** (`AppMenuCard`) is "no plate, no glass" by design, so the Look does
   not change it. Say if it should become glass.
7. **A dock folder's own tint** is re-mixed by the Terl Tint in its menu.

## Decided with the developer (2026-12-02, grilling; supersedes the list above where they differ)

1. A Tint colour tints windows too, under Solid and at Blur 0.
2. A Dock folder's own colour wins over the Tint.
3. Home stays bright: "Dim behind windows" dims Workspaces only (ADR 0031 §4 stands).
4. The tab pill is fully solid at Workspace opacity 100; below, it follows, never under 60%.
5. Margin also sets the drawer's and the palette's gap, never below the Dock's air.
6. A Home float looks like a Workspace window: Workspace Opacity, Blur and Tint, Live and stored alike.
7. Edit mode's Global card keeps the stage on the Workspace you were on.
8. Every Wallpaper door opens edit mode's Wallpaper card with the picker over it; Done or Back
   returns to that card, never the v1 editor (a Terl-only picker; the photo picker's return lands
   there too; the picker's Look and Icon pack shortcuts go to edit mode).
9. Every popup is real glass that blurs what is beneath it (windows, Dock, icons): app menus in the
   Dock, drawer and Home, category and shortcut menus, notification and status cards; they follow
   the Look. This moves them from separate PopupWindows into a window layer, as Live surfaces.
10. A popup that cannot get a Live picture shows a solid card in the Tint colour, never the
    wallpaper-only blur.
11. Under Terl the Keyboard card offers Docked only; a stored Floating or Split choice is kept and
    comes back with Terl off.
12. Live refraction (Depth and Shine) goes to every glass only if pong shows no lost smoothness;
    otherwise the Dock alone keeps it.

## Built 2026-12-02 (day round, `feat/terl-glass-round2`)

Split with the other session (launcher-basics): it owns #2 (folder colour, in its dock-folder rebuild),
#5, #7, #8 and #11 and the welcome-box and Done-count investigations; this round built:

- **#9, #10 popups: built, not merged** (branch `feat/terl-popup-glass`, reviewed twice, full suite green). On the emulator (6 GiB, so Live blur defaults off) every popup was the solid Tint card as designed; a pass with Live blur on is still owed (it was set through a missing pref key and not confirmed), and Back did not close the Dock's app menu once a terminal window had been opened. Under Terl the App menu card, category and shortcut menus, the notification
  popup and composer, the Notifications widget composer and status cards stand in the sheets layer
  (`launcher/popup/LayerPopupWindow`, a PopupWindow that is a view) as Live glass (`PopupGlass`); no
  Live picture gives a solid Tint card (`PopupGlassPolicy`). Keys, Back, touch claims, long-press,
  the system IME and TalkBack go through `LayerPopups`. The dock folder popup gets this through the
  shared `AnchoredMenu.buildDetached`. Popups from the editor and notices layers keep a window (the
  recorder does not reach those layers) and wear the solid card.
- **#1** Solid and Blur-0 windows, shell windows included, take the Tint (`WindowGroundTint`); Auto
  leaves them plain.
- **#6** Home floats follow the Windows look on every route (`HomeFloatStyle`, `HomeFloatGlass`).
  Under Terl most new floats are already stack Floats; this covers restored and window-onto-Home ones.
- **Readable first** (from the other session's grilling): the bar and keyboard never wear under 30%
  opacity; sheets keep 60% (`TerlGlass.READABLE_OPACITY_FLOOR_PERCENT`).
- **Focused window rim** (from the same grilling): with two or more windows, the focused one wears a
  3.5 dp rim in the Look's rim colour (`tiling/desktop/FocusRim`); the name in the pill is the other
  session's.

Merged: everything above except the popups. Blind reviews: windows three rounds, popups two; all P1 and P2 fixed. Left from them, below.

## Owed

- **A Terl-only wallpaper picker.** Under Terl the Wallpaper doors still open the v1 picker inside the
  v1 editor; Back from it lands on v1's Global card, and the picker's Look and Icon pack shortcuts
  open the v1 editor. Routing the doors through edit mode first made Back worse (review 3), so it
  was reverted.
- **Live refraction** for sheets and windows: branch `feat/glass-live-refraction` (40a70a0b8, cut
  before the merge; rebase first). Measure frame time on pong with several windows and a sheet open
  before merging.
- From this round's reviews (P3): popups dismiss at once on pause and configuration change, and generic
  menus lose M3's popup motion for a 150 ms fade; `WorkspaceMenu` (a PopupMenu), `WidgetGridSizePopup`
  and the ExtraKeys bubble are not glass; a modal popup does not confine TalkBack the way a window
  did; a raw IME inset re-places popups even for a keyboard the launcher does not own. Windows:
  pinned Floats show the old page's focus cue during a page slide; a Terl Home float with the
  terminal's glass off has no press effect and its close ghost uses the terminal tint; dragged floats
  share ChromeInk's 32-entry widget cache with Home widgets; shell double tint at Blur above 0 is a
  device look.
- **The palette from every door**: after the palette rewrite, confirm under Terl it wears the sheets'
  material whichever door opened it.
- Edit mode's Keyboard Form row still offers Floating and Split under Terl.
- P3s from review 7: rows of an unblurred menu plate are not clipped to a large Corners value;
  about eight preference objects per held-app menu show; no test pins `SuggestionBarView.menuTheme`'s
  Terl corners and tint or `WindowLookSettings.tintKey`.
- Seen on the emulator, not glass: the terminal's welcome box redraws broken after a window resize
  (tiled windows at Corners 0 too); the Global card switches the stage to Home, so a Look cannot be
  judged against a window while editing; Done counted "save 3 changes" then "save 4 changes".

## Pong

Every look above is owed on pong: `project-docs/device-checks.md`, the "Terl glass sliders and
doors" entries and the palette blur entry.
