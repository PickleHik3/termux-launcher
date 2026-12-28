# Unexpected-Keyboard source snapshot

This module vendors and adapts the keyboard core from
[Unexpected-Keyboard](https://github.com/Julow/Unexpected-Keyboard), licensed
under GPL-3.0.

- Upstream commit: `38836e440d8ca779d572b52601c6b2ad10f3bb7f`
- Snapshot purpose: render the keyboard as an ordinary app-owned Android
  `View`; this module is not an Android input method.
- Generated source: `ComposeKeyData.java` is the verbatim output present at
  that commit. Its upstream generator is `srcs/compose/compile.py`.

## Copied paths

- Selected core files from `srcs/juloo.keyboard2/`: `ComposeKey.java`,
  `ComposeKeyData.java`, `Gesture.java`, `KeyModifier.java`, `KeyValue.java`,
  `KeyValueParser.java`, `Keyboard2View.java`, `KeyboardData.java`,
  `LayoutModifier.java`, `Logs.java`, `Modmap.java`, `Pointers.java`,
  `Theme.java`, `Utils.java`, and `VibratorCompat.java`. `TapGeometry.java` is
  a local addition with no upstream counterpart.
- All 90 XML layouts from `srcs/layouts/`, copied as ordinary resources under
  `src/main/res/xml/`.
- `res/xml/bottom_row.xml`, `number_row.xml`, `number_row_no_symbols.xml`,
  `numeric.xml`, `numeric_landscape.xml`, `numpad.xml`, and `greekmath.xml`.
- The keyboard declarations and Light/Dark/Black values derived from
  `res/values/themes.xml`, and keyboard dimensions derived from
  `res/values/values.xml`.
- Generated `assets/special_font.ttf`.

## Deliberate removals

The snapshot excludes the input-method service, editor connection/event
handler, settings and launcher activities, preferences and migrations,
dictionaries and native `cdict`, suggestions/candidates, autocapitalisation,
emoji, clipboard history, voice switching, direct-boot state, fold/window
tracking, layout editor UI, numeric-editor inference,
split/landscape modifiers, panes, and their resources. It also excludes
`res/layout/keyboard.xml`, `res/xml/split_middle_column.xml`, and
settings/method resources. Upstream's clipboard pane stays excluded, but its
key is live: `switch_clipboard` / `switch_back_clipboard` (`Event.SWITCH_CLIPBOARD`,
`SWITCH_BACK_CLIPBOARD`) are dispatched by the launcher's
`TerminalKeyEventHandler` to its own clipboard panel
(`app/.../terminal/inappkeyboard/ClipboardPanelView`), which stands over the
keys in the host the way the mouse-mode touchpad does. The module itself is
unchanged for this; the bundled `termux_launcher_qwerty.xml` already carried
the key as a `loc` slot on Ctrl, and the launcher's extra-keys catalogue now
enables it by default. (Trmx's layout, below, carries it on Alt.)

## Generated layout catalogue

`res/values/layouts.xml` lists every named layout in `res/xml` — its id, its
display name, and its resource id — for the launcher's layout picker and its
hot-swap ring. It is generated, not hand-written:

```sh
python3 inapp-keyboard/tools/gen_layouts.py
```

`tools/gen_layouts.py` is adapted from upstream's `gen_layouts.py`, which reads
`srcs/layouts` and emits `pref_layout_*`. Ours reads the copied resources and
emits `inapp_layout_values`, `inapp_layout_entries` and `inapp_layout_ids`, with
no `system` or `custom` pseudo entries: the launcher owns those, and its own
"launcher layout" entry stands for `~/.termux/keyboard/layout.xml`. Rerun it
after adding, removing, or renaming a layout — `LauncherKeyboardLayoutsTest`
fails when the catalogue has gone stale.

## Local adaptations

- `Config` is immutable, instance-owned, constructor-injected, and contains no
  preferences or process-wide handler. Its fixed defaults retain upstream's
  DPI-scaled swipe thresholds and default character-size multiplier.
  `EditorConfig` is a terminal-only stub with selection mode removed.
- `Keyboard2View` has an explicit `(Context, Config, Theme.Palette)`
  constructor, measures only from parent specs, exposes main-thread
  mutation/reset APIs, cancels callbacks on detach, and prevents parent
  interception during active touches. Unlike upstream's IME window (which gets
  automatic exclusion), the activity-embedded view registers its own
  view-local `setSystemGestureExclusionRects` in `onLayout` and
  `onApplyWindowInsets` (SDK >= 29) so edge-column swipes are not recognized
  as system Back gestures. It asks for the two side strips, each as wide as
  the window's system-gesture inset on that side, and for its rows between
  them down to the last row's bottom: Quickstep takes a sideways drag that
  lands in the navigation handle's band for its quick switch unless the touch
  is inside an exclusion, which stole the space bar's cursor slide wherever
  the bottom row reached that band. The bottom margin under the last row is
  left out, so the handle's sideways swipe still works where only the margin
  reaches it; a sideways swipe that starts on a key in the band slides or
  types instead of switching apps. The host may
  also apply a live height scale; measurement multiplies `Config.rowHeightPx`
  and derives the height cap from `maxKeyboardHeightFraction` by the same factor
  so enlarged keyboards are not silently limited by the unscaled cap. An
  optional host-supplied height-cap reference keeps that fraction based on the
  full activity content height when the embedded view is later measured inside
  a shorter accessory container. The host may also apply live key-margin and
  corner-radius overrides: the former scales both immutable `Config` margin
  ratios, while the latter takes precedence over `Config`/palette radius;
  setters clear `Theme.Computed` and rebuild it during the next measurement.
- `ACTION_CANCEL` commits a live pointer (`Pointers.onTouchCancelCommit`)
  only where it went down inside a side back-swipe strip, instead of aborting
  like upstream: the exclusion request above can be partially denied (the
  per-edge 200dp budget is shared with accessibility overlays such as
  QuickCursor), and aborting would silently drop the pressed key. Any other
  press or swipe is dropped without a key, since there the cancel is the
  system or the launcher taking the stream (home, quick switch, a page swipe)
  and committing typed keys never tapped, such as a space at the start of a
  space-bar cursor slide. A sliding pointer ends as on release (no key).
  A host that takes the stream for its own popup calls `dropPresses` first,
  so a hold on the frame inside a strip types nothing either.
- `Theme.Palette` accepts resolved ARGB roles, upstream label-dimming factors,
  palette opacity, and border geometry; static keyboard styles remain a
  fallback. `Keyboard2View` exposes its resolved keyboard and label colors for
  activity-owned inset and adjustment controls. The icon font asset and its
  upstream text sizing are unchanged.
- `Gesture` receives circle sensitivity; `Pointers` receives configuration,
  uses the main looper, exposes reset, and cancels pending callbacks.
- `KeyModifier.apply_gesture` (clockwise-circle / round-trip) tries `apply_shift`
  first and returns it when Shift changes the key (i.e. letters), consulting the
  modmap `Fn` binding only afterwards. Upstream consults the modmap `Fn` binding
  first, which made the circle gesture yield the Fn key instead of a capital on
  our terminal layouts that bind `<fn>` for every letter. Non-letters and
  non-`Char` kinds still fall through to the Fn binding unchanged.
- `KeyboardData` has no static resource cache and enforces 16 rows, 32 keys per
  row, and 512 keys total, with public parse location details.
- `LayoutModifier.modify` is pure and composes the curated bottom row, the
  optional number row, and the host-enabled extra keys. The bundled bottom row
  omits clipboard, emoji, voice, and Android method-picker actions.
- Upstream's extra-key injection is ported: `KeyboardData.addExtraKeys`,
  `add_key_to_preferred_pos`, `add_key_to_pos`, `PreferredPos`, and
  `KeyPos.with_dir` match upstream, except `addExtraKeys` works on deep copies
  of the rows (upstream mutates `Row.keys` in place; our `KeyboardData`
  instances are cached and shared). `LayoutModifier.modify` mirrors upstream
  `modify_layout` ordering (bottom row, `loc` strip against the enabled extra
  keys — now active — placement of missing keys, then number row) with the
  enabled set supplied by the host through `LayoutOptions.extraKeys` instead
  of a global config; locale/method extra keys and the always-added `CONFIG`
  key are not ported.
- Launcher tool keys (local addition): the `Launcher_tool` kind, its
  `LauncherTool` payload, `makeLauncherToolKey`, `parseLauncherToolKey` and the
  `tool:` name prefix have no upstream counterpart. They are the one seam
  between a key slot and the launcher's action registry, so any slot — including
  a space-bar swipe written in `~/.termux/keyboard/layout.xml` — can run a
  registry tool with no per-tool code in this module. `LauncherTool` carries its
  own `hashCode`/`equals`: `KeyValue.hashCode` delegates to the payload, and
  tool keys are freshly built on every `getKeyByName`, so without them a tool
  key could not be looked up in the key maps `addExtraKeys` uses.
  The bundled space bar's four diagonal swipes (`bottom_row.xml`,
  `termux_launcher_qwerty.xml`) move pane focus left, right, up and down
  (`pane.focus_*`, 2026-12-08); they named the retired window and session steps.
- Split keyboard type (local addition): the new file `SplitLayout.java`, the
  `LayoutModifier.gapUnits`/`LayoutModifier.split` delegates in front of it,
  `Keyboard2View.setSplitGapUnits`/`getSplitGapUnits`/`getSplitGapBounds`, and
  the `split_before`/`split_at` key attributes (`KeyboardData.Key.splitAt`,
  carried through every key copy and scaled by `scaleWidth`).
  Upstream's own split — `split_middle_column.xml` plus its layout modifier —
  was not ported (see "Deliberate removals"); this one is a step of its own
  after `modify` that lays the composed layout out as two rectangular halves
  against the edges with one straight gap between them, given in key-width
  units. Each row is cut once: before a key marked `split_before="true"`, inside
  a key at its `split_at` offset, or else at the key edge nearest the row's
  midpoint (a key of 1.5 units or more — the space bar — is cut there instead).
  Both halves are C wide, the widest run on either side of any row; left runs
  keep their place, right runs are pushed to end on the right edge, so the band
  [C, C+G] is clear on every row and letter keys keep one width throughout. A
  cut key's two pieces both type its centre value; the west swipes stay left,
  the east ones go right, north/south and the circle go to the wider piece. The
  view is told the same gap, and only its keys part: the view background still
  fills it, and a press in the parting is the keyboard's and lands on no key,
  as upstream treats any press between keys. `getSplitGapBounds` reports the
  strip between the two key runs (the band, cell edge to cell edge, the view's
  full height); `getSplitGapKeyBounds` reports where a key standing in that
  strip would be drawn (inset by half a key margin, so it keeps a whole margin
  from the caps beside it, and spanning the first row's cap top to the last
  row's cap bottom). Both are false at gap zero, which is the docked keyboard.
- Parting asked for in pixels (local addition):
  `SplitLayout.gapUnitsForPx` with `MAX_GAP_FRACTION`, the
  `LayoutModifier.gapUnitsForPx` delegate, and
  `Keyboard2View.getKeyContentWidthPx`/`getKeyCapRadiusPx`/`getKeyCapColor`.
  The launcher stands
  its mouse-mode touchpad in the parting and needs a floor on it in dp, but the
  parting is stored in key-width units and parting widens the keyboard, so the
  units that buy a pixel shrink as the gap grows; `gapUnitsForPx` inverts that.
  The band is the same on every row, so no per-row correction is needed, and
  the floor is the strip `getSplitGapBounds` reports. The ask is capped at half
  the width so both halves keep their keys. `getKeyContentWidthPx` is the width
  the keys are laid out across, which is what the conversion is measured
  against; `getKeyCapRadiusPx` (the caps' fill radius out to the stroke's outer
  edge) and `getKeyCapColor` (a letter cap's plain fill) let a host panel
  seated at `getSplitGapKeyBounds` read as one more key.
- Stateful suggestion labels have no global provider and render empty.
- Key rect probe (local addition): `Keyboard2View.getKeyRectOnScreen` and its
  `getSpaceBarRectOnScreen` alias. The host has to be able to point at a key —
  the first-boot tour glows the keys of a chord, and surfaces grow out of the
  space bar — and a rendered cap is not a child view it could measure. The walk
  mirrors `onDraw` exactly so the rect lands on the drawn cap rather than on its
  cell, and only a key's centre value is matched, never one of its eight corner
  values: a corner is a swipe, not the key being named. Kind and value decide
  the match, with flags left out, because the same key carries different
  rendering flags depending on how a layout file spells it. A layout that does
  not carry the named key answers false, which is a normal answer.
- Key edits (local addition, 2026-12-19): `LayoutModifier.LayoutOptions.keyEdits`, a
  `KeyboardData.MapKey` that `modify` applies to every key last, over the layout as composed,
  and `Keyboard2View.keyAt`, the key under a point. `KeyboardData.Key.origin` (with
  `withOrigin`) remembers what an edited key's centre was; every copy of a key carries it, so the
  split halves still say which key they are. The launcher keeps the user's own edits to
  keys (any key's tap or swipes, set from edit mode's key card) outside the layout files and
  lays them over whichever layout shows, so this module only needs the hook and the lookup.
  `KeyValue.LAUNCHER_TOOL_DEFAULT_SYMBOL` names the symbol a `tool:` key with none gets, so the
  launcher can tell such a key apart and draw the Dock's glyph for its tool.
- Function-key palette slot (local addition): `Theme.Palette.functionKeyBackground` /
  `functionLabelColor`, the matching `Theme.colorKeyFunction` / `functionLabelColor` /
  `functionSubLabelColor` / `functionSecondaryLabelColor` / `functionGreyedLabelColor` fields,
  `Theme.Computed.key_function`, and the `functionStyle` parameter on
  `Theme.Computed.Key`'s constructor. Upstream's Action role covers both the real enter/editor-
  action key and every other modifier key sharing that role (shift, ctrl, backspace, arrows,
  layout switch, config — see `bottom_row.xml`), with no way to give the actual action key a
  different look from the rest. Since re-splitting that role in every layout's `role=` attribute
  would be a layout change, `Keyboard2View.isEnterKey` tells them apart at draw time instead, from

- `Keyboard2View.tierFor` (2026-09-16): a `Normal`-role key is classified from its value (enter → action tier, modifiers/non-printing key events/layout events → function tier, the space editing key → space bar) because the shipped `termux_launcher_qwerty.xml` bottom row and user layouts omit `role`; the bottom row in that layout now also carries `role="action"`/`role="space_bar"` like upstream's `bottom_row.xml`.
  a key's own value (`Kind.Keyevent` with `KEYCODE_ENTER`) rather than its role, and picks
  `key_action` (the filled Material action-button look) only for that key, `key_function`
  (function-key look) for the rest of the Action role. Space_bar no longer borrows the Action
  role's label colors — it now reads from the same label source as Normal, since
  `InAppKeyboardPaletteFactory` gives it the letter keys' tone rather than the action role's. Every
  shorter `Palette` constructor overload defaults the two new fields to `keyBackground`/
  `labelColor`, so a caller that does not migrate (the imported-Base16-palette path in
  `InAppKeyboardColorScheme.applyToPalette`, and `KeyboardColorSchemeFragment`'s preview-only
  `withKeyboardBackground` copy) renders function keys like ordinary letter keys instead of
  losing color entirely.
- Tap correction hook (local addition): `Keyboard2View.TapResolver`,
  `Keyboard2View.TapRelease` and `setTapResolver`, and the new file
  `TapGeometry.java`. `ACTION_DOWN` is upstream's: the pointer holds the key
  under the finger (the raw key), so its highlight, swipe legends, long press
  and key repeat are always that key's. At `ACTION_UP`, before
  `Pointers.onTouchUp` sends anything, a press that is still a plain tap
  (`Pointers.plainTapModifiers`: never left its centre, never long-pressed or
  repeated, never slid, not a modifier or latched key, and `TouchFx.swiped`
  never fired) and has neither Ctrl nor Alt held (a shortcut is never
  corrected) is offered to `resolveTap`; when the host names another key,
  `Pointers.retargetPlainTap` swaps the pointer's key and value (re-modified
  under the same modifiers) so that key is sent instead. There is no extra
  highlight for a corrected tap. Every release, and every press an
  `ACTION_CANCEL` takes, is reported to `observeTap` as a `TapRelease`: raw and
  sent key, finger-down point, plain or not, whether Ctrl or Alt was held,
  down and up times, and `getTouchMajor` at finger-down in key units.
  `Pointers.Pointer.key` is no longer final and `Pointer` gained a `held` flag
  set when the long-press timer fires; `TouchFx` holds only the raw key plus
  its contact size. `TapGeometry` labels each key's role (character, space,
  Esc, Tab, Backspace, other) and which keys may be corrected: characters,
  space, Esc and Tab. Its `signature` hashes only the layout's own units —
  each row's key count, shift and height, each key's shift, width and role —
  never the rendered key width or row height, so a resize or edge-gap change
  keeps the host's learned grid and an edit to the keys starts a new one. The
  coordinates themselves stay in rendered key widths on both axes; the host
  turns vertical offsets into key heights. The colour-editor paint path (`paintKeyAt`) never
  consults the resolver. The engine itself lives in the launcher
  (`app/.../terminal/inappkeyboard/touch/`, adapted by `TapModelStore` and
  `TapCorrectionController`); the module holds no learning logic.
- Pressed-key popup hook (local addition): `Pointers.IPointerPreview` plus
  `Pointers.setPreviewHandler`, a `slot` field on `Pointer`, and
  `Keyboard2View.KeyPopupListener` / `KeyPopupInfo` / `setKeyPopupListener` /
  `labelFont()` / the private `keyBoundsInView` and `popupLabel`. The host draws
  a floating glyph above the key under each finger; the module only reports what
  every live pointer holds. It reports from `Pointers` — the value that would be
  committed on release, and which of the eight corners it came from — rather than
  letting the host re-derive the gesture from the touch stream, so the popup can
  never disagree with what the keyboard types. The design handoff describes its
  own gesture model (a 13px dead zone and a dot product over the configured
  directions); that model belongs to the prototype and is deliberately not
  reimplemented. Nothing in this hook changes what a key commits: every callback
  is fired beside an existing `IPointerEventHandler` call, never in place of one.
  `getNearestKeyAtDirection` additionally records the corner it chose on the
  pointer, and `apply_gesture` clears it for circle gestures, whose value comes
  from no corner. The popup view, its geometry and its palette live in the
  launcher (`app/.../terminal/inappkeyboard/KeyPopupOverlayView`,
  `KeyPopupGeometry`, `KeyPopupPalette`, `KeyPopupController`); the module draws
  none of it.
- Label faces (local addition): upstream draws every label in the system font
  except `FLAG_KEY_FONT` values, which use `special_font.ttf`. Here `Config`
  carries `labelFont` (the face the user picks for labels) and `symbolFont`
  (the launcher's bundled Nerd Font symbols), and `LabelFace` (no upstream
  counterpart) picks one of three faces per label: the key font for
  `FLAG_KEY_FONT`, `symbolFont` for any label holding a private-use code point
  (the space bar's `tool:<id>:<glyph>` swipe icons are Nerd Font glyphs a picked
  font lacks), `labelFont` for the rest. So `Theme.Computed.Key` holds a third
  pair of label paints and `label_paint` / `sublabel_paint` take the label text
  beside the key-font flag; `Keyboard2View.symbolFont()` hands the face to the
  launcher's popup.
- Logging, utilities, and haptics are reduced to the retained embedded needs.
- Per-key color overrides (local addition: `KeyColorOverride`, the host's color-scheme
  overrides) reach the draw path as primitives. `onDraw` resolves a key's overrides into one
  reused `OverrideSlots` (a set flag and an `int` per slot) instead of passing boxed `Integer`s. So
  `drawKeyFrame`, `drawLabel` and `drawSubLabel` take `(boolean has…, int color)` pairs where
  upstream's `drawKeyFrame` takes no override and the labels take none. Upstream draws no
  overrides, so a refresh keeps upstream's drawing and re-applies these parameters.
  A border override on a theme whose border width is 0 (the launcher's palettes draw no key
  borders) is stroked at 1dp, so the colour scheme's Border role is visible.
- Dressed keys (local addition, 2026-12-26, more cuts 2026-12-28): `Keyboard2View.setKeyDress` takes a
  `KeyDress` (no upstream counterpart), which says how a cap is made: push-buttons on a dark foot with a
  lit top edge (`drawRaisedKey`), fine lines between the keys in place of caps (`drawRowRule` and
  `drawKeyRules`, called from `onDraw`), outlined cells, or see-through caps with a gradient Enter; and the
  recess they stand in (`drawKeyWell`, its corner from `setCardCornerPx`); null, the
  default, keeps the theme's flat caps. A dressed key's middle legend is not dimmed (`labelColor`). The launcher sets it while a screen effect is on. A cap with a colour
  override is drawn in full in every cut, and a border override as a line inside its edge. Overrides picked for other
  caps than the ones shown (`setKeyColorOverrides`' second argument) lose the legend colours that do not read
  there. A push-button's
  colour that is see-through has its parts drawn beside each other (`drawThinKey`, Android 10 and later),
  so none shows through another.
- Enter's north swipe in the bundled `termux_launcher_qwerty.xml` (2026-10-09) is
  `tool:voice.dictate` — the launcher's own dictation — not upstream's `voice_typing`, which hands
  off to the voice engine the settings name (possibly the system's).
- Picture paste glyph (local addition, 2026-10-12): `Keyboard2View.setPasteShowsPicture`,
  pushed by the launcher while paste will put in a picture (one on the clipboard, or a fresh
  screenshot it offers), makes `drawLabel`, `drawSubLabel`,
  the corner-bounds probe and the popup labels draw `paste` and `pasteAsPlainText` as Nerd Font
  nf-md-image (U+F02E9, symbols face) instead of their key-font glyphs. Only the drawn label
  changes, drawn at `PASTE_PICTURE_SCALE` (0.78) of the key's size so the full-em picture
  matches the key-font glyphs beside it; colour and the value sent are the key's own. Upstream has
  no such state.
- Edge reach (local addition, 2026-11-16): `Keyboard2View.getKeyForPress` is what `onTouch`
  asks on finger-down. A press on the keyboard's frame starts the outer key beside it: the margin
  above the top row, the margin under the bottom row, the side margins, and a row's indent up to
  `EDGE_REACH_KEY_WIDTHS` (half a key) from its first or last key. Upstream starts nothing there,
  so a thumb that lands a few pixels off `q`, `a`, `p` or the bottom row loses the keystroke. The
  cap keeps a blank wider than the usual half-key indent from typing a key the user was nowhere
  near. Space between two keys of a row and anything past the bottom margin still start nothing,
  and `getKeyAtPosition`, which the popup, `hasKeyAt` and key painting read, is unchanged.

- Palette blend (local addition, 2026-11-17): `Theme.Palette.blend(from, to, t)` returns the palette
  `t` of the way between two palettes, every colour blended channel by channel in ARGB and
  everything else (geometry, dimming, indicator) taken from `from`; exactly `from` at 0 and
  `to` at 1. `Keyboard2View.setPaletteColors(palette)` is `setPalette` without `requestLayout`, for a
  palette that differs only in colours; it computes the caps' paints again at the measured size
  (2026-12-23). The launcher blends the legends' ink between two page looks as a crossing moves
  (ADR 0029 section 8), so they drift pale to dark with no flip and no layout, and the whole
  keyboard between its own look and the colours of the Linux window it types into. Upstream has
  no such state.

- Symbol icons (deliberate deviation, 2026-11-21): a key's symbol can be drawn from a drawable
  instead of a font glyph, so the keyboard matches the extra-keys bar's Roundline icons. Upstream
  draws every symbol as text from `special_font.ttf`. The hook is `SymbolIcons` (new file,
  `Config.symbolIcons` / `Config.Builder.symbolIcons`, null by default): `iconFor(label, keyFont)`
  answers a drawable or null, `toolLabel(toolId, symbol)` lets a launcher tool key's glyph resolve
  to an icon label. Null hook or null answer draws exactly as upstream. The module never sees the
  host's resources. Touched upstream-derived files: `Keyboard2View.java` (the icon cache and
  `symbolIcon`, `drawSymbolIcon`, `iconTextSize`; branches at the top of `drawLabel`,
  `drawSubLabel`, `subLabelBounds`; `drawnString` asks `toolLabel` for tool keys;
  `SYMBOL_ICON_EM`, the icon box in text sizes; the cache is cleared in `applyTheme`) and
  `Theme.java` (`Computed.Key.label_ink`, the colour a label paint would take). `KeyValue.java` and
  `LabelFace.java` are untouched; the app's table is `KeyboardSymbolIcons` and the key pop-up
  reads the same cache through `Keyboard2View.symbolIcon`. On a refresh, re-add the three
  branches and the `drawnString` hook after taking upstream's new label drawing, and keep
  `label_ink` beside `label_paint` so both colours stay one rule. Test:
  `Keyboard2ViewSymbolIconsTest`. Nothing inside this module changed when the table grew to the
  settings, input-method, layout-switch, emoji, caps, compose, clipboard, edit and
  window/session keys: only the app's `KeyboardSymbolIcons` table did.

- The Trmx key (local addition, 2026-11-27, ADR 0042): `KeyValue.Modifier.TRMX`, the `terl` key (its name in layout files)
  name, `KeyValue.TRMX_KEY_SYMBOL` and `KeyValue.isTrmxKey`. It is the launcher's leader, a key no
  app receives, and changes no key it is applied to (`KeyModifier.modify` falls through to its
  default); the host reads it off the modifiers a key is sent with. It sits at the end of the
  `Modifier` enum so no upstream ordinal moves. It is an ordinary latchable modifier, so a swipe
  onto it and let go latches it for one key, and a second finger on another key while it is held
  sends that key with it, both by upstream's own rules. Its hold is the one difference:
  `Pointers.handleLongPress` neither locks it nor latches it on release, and reports
  `IPointerEventHandler.onLeaderHeld(true)` instead; `onTouchUp`, `reset` and a pointer
  `onTouchCancelCommit` drops report `onLeaderHeld(false)` when a held one goes. A held one is also
  gesture-locked (`FLAG_P_GESTURE_LOCKED`), so a thumb that drifts back to Ctrl or across it stays
  the Trmx key and its release still ends the hold (2026-12-08). A key held under
  the Trmx key does not key-repeat (`handleLongPress`): its chord is one binding. `Keyboard2View.onLeaderHeld` forwards it to
  `Config.IKeyEventHandler.leader_held`. Both interface methods are defaults, so upstream's
  handlers compile unchanged. The cap draws U+F0633 from the symbols face unless the host's
  `SymbolIcons` replaces it with Trmx's glyph. Test: `PointersTrmxKeyTest`. On a refresh, re-add
  the enum value, the key name and the five `Pointers` branches.
- Trmx's launcher layout (local addition, 2026-11-27): `res/xml/trmx_launcher_qwerty.xml`, a copy
  of `termux_launcher_qwerty.xml` with the Trmx key on Ctrl's north-east corner, the clipboard key
  moved from there to Alt's north-east corner and the switch-keyboard key from there to Alt's
  south-west, the space bar's four diagonal window and session swipes removed, and the edit keys
  (`selectAll`, `cut`, `copy`, `paste`) as south-east swipes on A, X, C and V, as the Trmx spec's
  "Keys" section lays it out. It has no `name` attribute, so `tools/gen_layouts.py` leaves it out of the picker
  catalogue. The module never chooses it: the launcher loads it in place of
  `termux_launcher_qwerty.xml` only while its Trmx desktop switch is on
  (`TrmxKeyboardLayout` in the app), so with the switch off the keyboard is unchanged. Keep the
  two files in step on a refresh (the launcher's `TrmxKeyboardLayoutTest` checks that they differ
  only in those keys).
- Trmx's other layouts (local addition, 2026-11-28, #456): `res/xml/terl_launcher_qwertz.xml`,
  `terl_launcher_azerty.xml`, `terl_launcher_dvorak.xml` and `terl_launcher_colemak.xml`. Each is the letter rows of
  `latn_qwertz.xml`, `latn_azerty_fr.xml`, `latn_dvorak.xml` and `latn_colemak.xml` with
  `trmx_launcher_qwerty.xml`'s bottom row and Fn layer (`bottom_row="false"`) and the edit keys as south-east swipes
  on A, X, C and V. Symbols those south-east slots held moved to a free slot: AZERTY Esc to Q, `?` to M and `.` to
  N's south-west; Dvorak `!` to I and `}` to G; Colemak Tab to A's north-west. No `name`, so the picker leaves them
  out; the app's `TrmxKeyboardLayout.resFor` picks one from Settings' `keyboard.layout` while the switch is on
  (`TrmxKeyboardLayoutTest.everyTrmxLayoutHasTheSpecsCorners` checks the corners). On a refresh, re-derive the letter
  rows from the upstream file and keep the corners.

- The launcher's own layout is named "QWERTY (Trmx Launcher)" (2026-12-20, #513), in
  `termux_launcher_qwerty.xml` and its `inapp_layout_entries` item; it was "QWERTY (Termux Launcher)".

## Refresh procedure

1. Record the new upstream commit and copy the selected sources, all layout
   XML, special XML resources, generated compose table, and icon font into a
   temporary tree; do not overwrite this module directly.
2. Compare every copied file semantically against this snapshot and preserve
   upstream copyright/license headers.
3. Reapply the adaptations listed above, including the curated bottom row and
   parser limits. Do not import stripped packages or build generators.
4. Replace the reviewed files, rerun `tools/gen_layouts.py` so the catalogue
   matches the layouts that arrived, update this document's commit and path
   list, and inspect the final diff for input-method, editor-connection,
   window, or native dependencies.
5. Run `./gradlew :inapp-keyboard:assembleDebug
   :inapp-keyboard:testDebugUnitTest --console=plain` and the forbidden-import
   grep documented in the project design before merging.
