# Launcher UI practices against a ChatGPT review of Terl's flow (2026-12-02)

Question from the developer: what does the saved review page say about Terl's UI flow and animations,
does it hold, and what do Android, Material and Launcher3 say a launcher should do?

## Sources and what was verified

- The review page: `~/reports/ui-flow-review-2026-12-02/review-launcher-ui-flow.html` (21 MB). It is a
  saved ChatGPT conversation ("Review Launcher UI Flow"), not a design export. The developer attached a
  38.9 s screen recording (`465643.mp4`) and asked: "Thoroughly review the ui flow, animations of my android
  launcher and inform me what is wrong and what aspect in the code I should change, no need for codeblocks
  just guidance". The page holds one answer. Its text is in `~/reports/ui-flow-review-2026-12-02/text.txt`;
  15 analysis images (the recording's frames, contact sheets) were extracted to
  `~/reports/ui-flow-review-2026-12-02/img/` (`raw01-15.jpg`, at most 900 px wide;
  `sheet-frames.jpg` is the ten key frames in order). The answer's own diagrams are inline SVG and were
  not extracted. The video itself is not in the file, so frames were judged from the sheets.
- The reviewer says itself that it had "no source code, device performance traces or project
  architecture", that causes are "diagnostic hypotheses", and that its durations, blur values and
  navigation model are "design decisions I proposed", not measurements. It also assumes Compose
  (`recomposition`, `AnimatedVisibility`, `imePadding`); Terl is Java Views.
- Web was reachable. Read this session: developer.android.com pages on predictive back
  (`/guide/navigation/custom-back/predictive-back-gesture`), system bars
  (`/design/ui/mobile/guides/foundations/system-bars`), the software keyboard
  (`/develop/ui/views/layout/sw-keyboard`), accessibility (`/guide/topics/ui/accessibility/apps` and
  `/principles`) and haptics (`/develop/ui/views/haptics/haptics-principles`). Launcher3 files were fetched
  from `android.googlesource.com/platform/packages/apps/Launcher3` at `refs/heads/main` on 2026-12-02;
  line numbers will drift. **Not verified:** the Material 3 motion token page (m3.material.io is a
  script-rendered page and returned no text), so Material duration and easing numbers below are marked
  unverified. Nothing was run on a device; "Terl does" is read from the code on `v2-redesign` (b5c364317).
- Repo handoffs and decisions: `docs/GLOSSARY.md`, `docs/research/dock-implementation-2026-12-02.md`
  (cited as the dock note), `git log` around a94f52344 (launcher basics: one palette, keyboard over app
  windows, Terl dock/Home/folder basics) and the glass merge 6420b3915.

---

## 1. What the review covers and each point

The recording shows, in order (frame sheet, timestamps from the recording clock): Home 1 with flip clock,
weather and system widgets over a layered wallpaper (0:00); swipe to the AI page with a chat composer and
the keyboard up (0:04-0:06); the dock collapsing from the two-row bar with the app deck to the one-row
bar (0:05); the categorised app drawer with the capsule and keyboard (0:08-0:16); the drawer closing back
to Home (0:15-0:16); a Workspace with one big window, then three tiled windows, then folded tabs with the
keyboard up (0:17-0:32); the assistant again (0:34-0:36); Home reappearing (0:36-0:38).

Scores it gives: visual identity 8.5, UI consistency 6.5, animation design 6, animation coordination 4.5,
navigation flow 5.5, hierarchy 6, polish 6. Verdict: keep the concept; the weakness is that surfaces "do
not yet behave like a unified window management and navigation system".

Points (P1-P16), restated plainly:

- **P1 Page swipe has too much 3D turn.** Pages rotate so panels look like separate objects, with slivers
  at the edge. Cut rotation to about 8-12 degrees or make it a setting; drive translate, rotate, scale and
  alpha from one progress value; make the swipe follow the finger, be interruptible and keep velocity; keep
  the dock outside the moving pages. (0:00-0:04, 0:34-0:36.)
- **P2 The keyboard is a second timeline.** At about 0:05 the chat and its input go behind the dock while
  the dock changes form; at about 0:16 the keyboard appears while the drawer closes. Wants one source of
  truth for the free height that assistant, dock, workspace and search all read; no padding at several
  layout levels; no delays to line things up; clear focus when leaving; no stale focus request reopening
  the keyboard; follow the real keyboard animation instead of fixed durations. Rated "critical".
- **P3 The dock swaps layouts instead of morphing.** Expanded and collapsed bars look like two layouts.
  Keep stable item identity and animate bounds; suppress the icon reflections while moving; keep search and
  Home controls in the same place in every mode. Also says the dock does too many jobs (apps, running
  windows, navigation, weather and hardware, search).
- **P4 The drawer opens the keyboard at once.** It eats the lower quarter of the screen. Separate "browse
  apps" from "search apps": swipe in shows apps, tap on search (or a search gesture) shows the keyboard.
- **P5 The search bar changes into something else on scroll.** The wide field with the Apps/Categories
  switch collapses to a small Search pill and the switch disappears. Wants the same component shrinking by
  scroll progress, keeping the mode, with separate expand and collapse thresholds.
- **P6 Drawer dismissal shows intermediate states.** At 0:15.35-0:16.35: drawer gone, wallpaper bare,
  translucent icons ghosting, clock visible, keyboard appears, then widgets and dock settle. One
  coordinated exit; drawer visibility must not depend on keyboard visibility.
- **P7 Glass everywhere.** Nearly everything is translucent and blurred, so surfaces, controls and active
  windows blur together. Wants one central glass material and a table of starting values (blur 12-36 dp,
  tint 25-90 %), one shared blurred backdrop, no per-frame blur recomputation.
- **P8 The Workspace does not say what state it is in.** Empty-looking translucent panes over a dominant
  clock; no clear focused window, titles or resize handles. Wants a clear active indicator (border and
  tint), titles, and an empty-state cue.
- **P9 Tiling transitions rebuild instead of morph.** Several containers change bounds at once. Give each
  window a stable id and animate rectangles; keep terminal sessions independent of their containers.
- **P10 The keyboard-induced Workspace change is unexplained.** At 0:21 three tiles become one big window
  plus small selectors above the dock. Animate the others into their chips; the keyboard layout and the
  normal layout are different states, and closing the keyboard must restore the earlier arrangement.
- **P11 Workspace controls are small.** Layout icons, workspace numbers, handles and prompts are tiny.
  Wants 48 x 48 dp effective targets, selected states and spoken descriptions for layout presets.
- **P12 Home composition.** The clock dwarfs everything; the weather card hugs the left edge and the
  system card the right. Wants one grid with shared margins, spacing and corner tokens; widget positions
  relative to one page container; widget polling kept away from layout; fewer decorative outlines. It says
  to keep the wallpaper depth, flip clock, asymmetry, drawer categories, assistant, workspaces, terminal
  persistence and translucent dock.
- **P13 No motion system.** Many animation styles with no shared tokens. Proposes durations (touch 100 ms,
  controls 150, search 200, dock 220, drawer 260, page settle 280, workspace 320), decelerate in /
  accelerate out, springs near critically damped, gestures direct with velocity-aware settle.
- **P14 One state controller for navigation.** Home, assistant, widgets, drawer and workspace as explicit
  destinations; keyboard, dock form, focus, layout and scroll as separate state dimensions; each
  transition defined by start, end, progress, participants, interruption and completion; arbitrate
  gestures (slop, direction lock, velocity, explicit owner); contextual Back (keyboard, then search, then
  the open sheet), integrating predictive back progress.
- **P15 Performance suspects.** Main-thread icon loading, whole-hierarchy invalidation from clock and
  stats ticks, overdraw, full-resolution blur per frame, eager drawer composition, layout per frame,
  recreating panes on resize, stale callbacks overwriting newer state. Test at 120 Hz with System Trace,
  Perfetto, JankStats, Macrobenchmark.
- **P16 Reduced motion and accessibility.** Listed last (P3 in its checklist): honour reduced motion and
  accessibility preferences.

Its 14-item checklist ranks: P0 central navigation/transition state, keyboard insets and focus, drawer
dismissal ghosting, assistant/dock overlap; P1 interruptible animations, one dock layout, stable window
ids, browse vs search, less rotation; P2 glass system, workspace targets, spacing tokens, profiling; P3
reduced motion.

---

## 2. Each point against Terl and the norms

Terms follow `docs/GLOSSARY.md`: the page's "dock" is Terl's **Dock** (control bar), its "taskbar" is the
bar's Workspace row, "app library" is the **Default drawer** Categories section.

### P1 Page swipe rotation

- **Terl today.** The default page effect is Slide, with no rotation: `HomePageTransition.DEFAULT = SLIDE`
  (`app/src/main/java/com/termux/app/launcher/home/HomePageTransition.java:42`). Five effects exist (Slide,
  Depth, Fade, Carousel, Stack, `:24-31`). Only Carousel rotates, at `CAROUSEL_DEGREES = 60f` (`:51`,
  `:126`), through a camera at 8000 dp (`:53`). All transforms come from one position value
  (`transform(position, ...)`, `:95-135`) and are applied in `WidgetPaneView.applyTransform`
  (`launcher/widget/WidgetPaneView.java:1868-1876`). The dock is outside the pages (the bar is its own
  surface, glossary **Control bar**). The pager is finger-following with release-velocity commit
  (`wall/KeyboardReveal.java` is the same rule for the keyboard; the pager's is
  `PaneWallPolicy.DRAG_COMMIT_VELOCITY_DP_PER_SEC`, cited there).
- **Norm.** Launcher3's pager is a plain slide: its `PagedView` carries no rotation (grep of the file for
  rotation returned nothing, 2026-12-02), and Launcher3's own page effects are translation only. Android's
  gesture guidance wants motion to track the finger; I did not find a Material rule on a maximum rotation,
  so the "8-12 degrees" is the reviewer's own number (unverified).
- **Holds?** Partly. Nothing in the repo rotates a page by default; if the recording showed rotation, the
  developer's phone was on Carousel (not checkable from the file) or the reviewer read the layered
  wallpaper's Slide depth (subject travels further than background, glossary **Slide depth**) or the
  AI-page entrance as rotation. The remaining advice (one progress value, finger-following, dock outside
  the pages) already holds. Interruptibility during the settle is not verified here.

### P2 Keyboard as a second timeline

- **Terl today.** The system keyboard is handled by the `SystemImeRide` (`place/SystemImeRide.java:1-24`):
  an insets animation callback (`place/SystemImeAnimation.java:37-39`,
  `WindowInsetsAnimationCompat.Callback`, `DISPATCH_MODE_CONTINUE_ON_SUBTREE`) lets the stack "draw at the
  animated keyboard's height ... so the dock and rows rise and sink with it frame by frame". Only an
  owned keyboard's insets move the layout and a request that never shows backs off after 1500 ms
  (`SystemImeRide.BACKSTOP_MS`, `:28`; `AGENTS.md`, "The system IME"). The in-app keyboard is Terl's own:
  `KeyboardMove` makes it one move with the dock riding its top edge and the windows giving way in the same
  beat, one reveal number, opening and closing on the dock's emphasized curve
  (`controlbar/KeyboardMove.java:1-27`, `CLOSE_MS = 250`, `:29`); a swipe on the keyboard pill sets the
  reveal under the finger (`wall/KeyboardReveal.java`). `docs/agents/performance.md` and
  `project-docs/active/motion-invariants-2026-10-30.md` hold the "one owner per two-phase number" rule.
  Recent fixes in this area: 3b9768b9d (folder popup follows the bar), d9bf87fe7 (menus above the in-app
  keyboard), 0cc5b32c9 and 271913b93 (palette above folded tabs).
- **Norm.** Android: "use `WindowInsetsAnimationCompat`" to synchronise the app with the keyboard sliding;
  do not consume insets in parent apply listeners; read IME height from insets
  (developer.android.com `/develop/ui/views/layout/sw-keyboard`; system-bars page, "Keyboard and
  navigation"). From the 37.2 platform level, apps with default resize or pan can opt in to platform
  frame-by-frame synchronised animation via a manifest property (same page); not relevant at
  targetSdk 28.
- **Holds?** The model the reviewer asks for (one source of truth, follow the real animation) is what the
  code claims. What the frames show is not proof of a bug: at 0:05 the AI page has the in-app keyboard up
  and the bar is already in its typing form (one row, `ControlBarForm`); the chat composer sits above
  the bar in the frame, not behind it. At 0:16 the keyboard returning while the drawer closes is the
  designed lowering (`AppDrawerKeyboardLowering`, `launcher/drawer/AppDrawerKeyboardLowering.java:1-24`
  runs the keyboard out as the plane shrinks); whether it flashes is a pong question (unverified).
  The claim "chat moves behind the dock" is checkable on the device and has an owed device check
  (`project-docs/device-checks.md`, not re-read here).

### P3 Dock morph

- **Terl today.** The bar has a state morph: one owner of its outline in every state, a 300 ms
  `cubic-bezier(0.2, 0.8, 0.2, 1)` (`controlbar/ControlBarMorph.java:25-27`), bounds changed once per morph
  and no layout per frame. Its parts crossfade: "Nothing travels between the two states, so no part
  crosses another of its own state on the way" (`ControlBarCrossfade.java:1-8`). So the reviewer's
  observation (icons disappear and the layout replaces itself) is the design: a crossfade of two rows, not
  a shared-element move. The App deck (glossary **App deck**) is "not built" in the glossary but the code
  has `AppDeckLayout`, `DeckPins`, `DeckHost` in `controlbar/`. The bar's jobs are listed in the glossary
  **Control bar**: where you are (marks), the tools (Home's pinned apps), navigation mode, search - and
  the reviewer is right that it is one bar with many jobs; that was a deliberate merge of the old dock,
  status row and extra keys (ADR 0038).
- **Norm.** Launcher3's hotseat is one persistent `CellLayout` whose items keep identity
  (dock note section 1.1; `Hotseat.java:54, 171-176`). The icons are the same views at every moment; only
  chrome (QSB) fades. Material's "container transform" keeps shared elements (Material 3 motion, not
  fetched: unverified).
- **Holds?** Yes as a description, no as a bug: the crossfade was chosen so icons never cross (comment
  above). Whether it reads as "replacement" to a user is a taste decision (Section 4, D3). The reflections
  during movement (a Terl feature, "reflections on the plane", glossary **App deck**) are the one claim
  that touches the performance rules (`docs/agents/performance.md`): not measured.

### P4 Drawer opens the keyboard

- **Terl today.** It is a setting, off by default: `drawer.search_on_open`, "Keyboard when the drawer
  opens" (`termux-shared/.../SettingDeclarations.java:261-264`), default false
  (`TermuxPreferenceConstants.java:562`). `AppDrawerController.requestSearchKeyboardOnOpenIfEnabled`
  (`launcher/drawer/AppDrawerController.java:1123-1131`) raises it only when on, and not in landscape
  with the Android-keyboard search (`:1140-1142`). A scroll of the list puts the keyboard down
  (`scrollPutsKeyboardDown`, `:278`, `:2733-2740`). The drawer's search is the **Drawer capsule** at the
  bottom of the sheet, riding above the keyboard (glossary). Also, with the Home keyboard **Always on**
  the keyboard is up on every Home page (glossary), which could be what the recording shows.
- **Norm.** Launcher3 does not open the keyboard when all apps opens; the search box gets focus on tap
  (`AllAppsSearchBarController.focusSearchField` calls `showKeyboard`, `AllAppsSearchBarController.java:160-161`),
  and the keyboard is hidden when the list is dragged
  (`AllAppsRecyclerView.onScrollStateChanged`, `SCROLL_STATE_DRAGGING` -> `hideKeyboard()`,
  `AllAppsRecyclerView.java:164-170`) and when the active page changes
  (`ActivityAllAppsContainerView.onActivePageChanged`, `:553`).
- **Holds?** The default already matches. In the recording the keyboard was up either because the setting
  is on, or Always on is on, or typing-first is the developer's habit (the palette opens on a typed key,
  glossary **Command palette**). Verify on pong which (unverified). The review's suggestion is therefore
  only a question of which default to ship for the Terl layout (D1).

### P5 Search bar collapse

- **Terl today.** The drawer capsule is one component (search field left, section switch right, round
  clear button while a query shows; `AppDrawerCapsuleLayout`, glossary **Drawer capsule**). The page's
  "collapses to a small Search pill at the bottom" is in the frame at 0:10 (a "Search" pill below the
  Categories grid). That state is the capsule at rest with the keyboard down, as a pill; the Apps/Categories
  switch is not in the small pill. (Source for the pill's size change not read here: unverified.)
- **Norm.** Launcher3 keeps the search box as one persistent component in a header that scrolls away
  (`ActivityAllAppsContainerView.setupHeader`, `:724`, header protection on scroll `:798`).
- **Holds?** Plausible: the mode (Apps/Categories) is invisible in the small state. A hysteresis claim is
  generic advice; not checked.

### P6 Drawer dismissal ghosting

- **Terl today.** Close is a drag-and-time animation, 100-220 ms by travel
  (`AppDrawerController.CLOSE_ANIM_*`, `:349-350`), and a lowering of the dock/keyboard that "owns where
  the dock, the extra keys and the keyboard are drawn" until the layout catches up
  (`AppDrawerKeyboardLowering.java:3-12`). Home exit is one group animation with no layout and three
  fail-safes (`chrome/HomeExit.java:12-35`, 250 ms). Wallpaper frost follows the drawer's blur
  (a9a3e683f, 53eaa014d). Several fixes landed in the overnight round; none of them is a recording of the
  close on pong, so the ghosting claim is not disproved.
- **Norm.** Launcher3 drives the whole transition from one progress (`AllAppsTransitionController`,
  `LauncherState` objects) and hides the keyboard when the page changes
  (`ActivityAllAppsContainerView.java:553`); the Back handler takes it down as a state change
  (`Launcher.java:637-693` shows `getOnBackAnimationCallback` forwarding to the state's `onBackProgressed`).
- **Holds?** Unproven but consistent with the history (recurring keyboard-layer fixes). Worth a pong
  recording (`android-control` skill) before any design change. Do not claim a root cause from a frame sheet.

### P7 Glass everywhere

- **Terl today.** There is already a central glass service: one registry, four kinds, at most 8 Live
  surfaces at once (`glass/GlassRegistry.java`, `LIVE_SLOTS = 8`, `:52`; ADR 0029/0031/0033; the memory note
  "Terl glass must use the glass service"). Opacity, blur, grain and corners are per-surface settings with
  "one look" (ADR 0031) and Base inheritance (`AGENTS.md`, "Inherited and detached"). The overnight glass merge
  (6420b3915) made every Appearance slider reach the glass.
- **Norm.** Android guidance on contrast: text 4.5:1 (3:1 for 18sp or bold 14sp)
  (developer.android.com `/guide/topics/ui/accessibility/apps`, "Increase text visibility"). Translucency
  must not cost that. Launcher3 itself uses a solid scrim for the drawer (not fetched in this session:
  unverified). Material avoids a blur-everywhere hierarchy (no primary source read).
- **Holds?** The reviewer's request for "a centralised material system" is already built. The real
  question is the defaults and the legibility floor over bright wallpapers (D5). `ControlBarLegibility`
  exists in `controlbar/`; its guarantee was not measured.

### P8-P10 Workspace state, tiling morph, keyboard layout

- **Terl today.** Windows have stable ids and a pill on their top border; the pill wears the accent when its
  card is open (glossary **Window pill**, **Window card**); a pip per window in the bar, the focused one
  filled with the accent (**Window pip**); a state mark (bell, tick) on needs-attention/finished
  (**Window state mark**); a focus outline (`FocusOutlineRenderer`). With the keyboard up, Fold into tabs
  shows the focused window large and the others as numbered tabs; closing the keyboard "puts every window
  back as it was" (**Folded tabs**) - the state is separate and restored, as the review asks. Tile motion:
  the wall slides on `PaneWallLayout.startSlide` (AnimationSpeed readers list,
  `AnimationSpeed.java:15-20`).
- **Norm.** Material 3 and Android guidance on windowing (desktop windowing): a focused window is clearly
  marked (title bar state). I did not fetch a primary source for this and mark it unverified; Hyprland and
  other tiling managers are the model the glossary cites (and ruled out as a name,
  `docs/research/omarchy-keybinds-2026-11-28.md`).
- **Holds?** Mostly already designed. In the 0:17 frame the Workspace has one empty window with a
  faint border and a bare "Workspace 1" chip: there is no title, no prompt and the clock is bigger than
  the window. That is true to the frame: an empty terminal on a new Workspace reads as "nothing here" and
  the claim (focused vs unfocused differs only slightly by tint) can be tested on pong (D6). Folded
  tabs restoring the previous layout: yes (glossary). Animated move of tiles into the tabs: not verified.

### P11 Workspace control targets

- **Terl today.** 48 dp is the target everywhere the bar sets one: the App deck cell (`AppDeckLayout.TARGET_DP =
  48f`, `COMPACT_TARGET_DP = 44f`, `controlbar/AppDeckLayout.java:28-29`) and the Workspace row
  (`WorkspaceRow.TARGET_DP = 48f`, `controlbar/WorkspaceRow.java:13`, a tight fallback when the row would
  overflow, `:66-72`). The bar exposes virtual accessibility nodes for marks, tools, pinned apps and more
  (`ExploreByTouchHelper` subclass `Access`, `controlbar/ControlBarView.java:3529-3560`) with a long-click
  replaced for the bar (`:673`). The drop of "Add to dock" is offered through TalkBack (fe09050e7).
- **Norm.** "at least 48dp x 48dp" focusable area, "Larger is even better"; labels that explain purpose;
  "For complex interactions not mappable to standard taps, use `customActions`" and "drag an item to another
  location or swipe" must have an accessible alternative (developer.android.com accessibility `/apps` and
  `/principles`). Launcher3 provides the same through `LauncherAccessibilityDelegate` (MOVE, RESIZE,
  ADD_TO_WORKSPACE, REMOVE actions, `LauncherAccessibilityDelegate.java:74-99`).
- **Holds?** Mostly no for the bar: the 48 dp rule is encoded. Frame 0:21 shows the tiny layout-preset glyphs
  and the window tab chips: the glyphs may draw at 24 dp inside 48 dp cells; I did not measure them. The
  accessibility alternative for window drags (move a window, resize a gap, pick up by the pill) is not
  evident in the grep of `controlbar/` and `tiling/`: only `WindowHeaderAccess` and the control bar nodes
  appear. That is a real gap (Section 3).

### P12 Home composition

- **Terl today.** Home pages are a grid with edit mode (glossary **Home page**); widgets are placed on cells,
  so the positions are page-relative, not absolute. The clock is the **Wallpaper clock** (layered photo,
  ADR 0044) and its size is the developer's own design. Side margins are the per-surface Gap.
- **Norm.** Launcher3's `CellLayout` is the grid with occupancy; widgets snap to cells
  (dock note section 1.3-1.4). Material layouts use a 16/24 dp margin grid (no primary source fetched).
- **Holds?** The asymmetric widgets are a stated preference (the reviewer itself says keep it). Treat as
  a taste decision, not a bug.

### P13 Motion system

- **Terl today.** There are tokens: the dock's emphasized curves `EMPHASIZED`, `EMPHASIZED_DECELERATE`
  (`controlbar/CubicCurve.java:10-12`), one `AnimationSpeed` multiplier (Slower x1.5, Faster x0.67, Off) read
  once per motion (`AnimationSpeed.java:10-30`), `GlassMotion`, `MotionInvariants` (`chrome/`). Durations
  seen: keyboard close 250 ms, Home exit 250, bar morph 300, drawer close 100-220. No single table.
  Springs are used for the keyboard settle (`KeyboardReveal.SETTLE_OMEGA = 22`) and the palette.
- **Norm.** Material 3 defines duration tokens (short 50-200, medium 250-400, long 450-600 ms) and an emphasized
  easing `cubic-bezier(0.2, 0, 0, 1)`; Terl's `EMPHASIZED` is exactly that curve. (Not fetched this session:
  unverified, from the published token set.) Android's reduce-motion principle: animations should be
  switchable.
- **Holds?** Partly. The curves are shared; the durations are not in one table (D7). The reviewer's table
  is its invention, not a Material figure.

### P14 State controller, gestures, Back

- **Terl today.** The wall and place model are the explicit destinations (Home pages, AI page left of Home 1,
  Workspaces, the drawer and sheets as window layers: `WindowLayer`, `AGENTS.md`). `HomeExit` is one animator
  for "everything open leaves together" (ADR 0034). The Back order is a registry: `mOverlays.onBackPressed()`
  (`TermuxActivity.java:24404-24409`; `createOverlayRegistry`, `chrome/OverlayRegistry.java`), with the
  drawer, terminal sheet, help overlay as members (`TermuxActivity.java:23853, 23883`). Gesture arbitration
  for the drawer is `AppDrawerGestureArbiter`; the wall has the grabber/pill ownership rules (glossary
  **Grabber**). The manifest has no `android:enableOnBackInvokedCallback` (grep of
  `app/src/main/AndroidManifest.xml` found none) and `targetSdkVersion` is fixed at 28
  (`gradle.properties:30`, `AGENTS.md`). Back is the legacy `onBackPressed`.
- **Norm.** Android: predictive back is "enabled by default" for apps that update their back handling, uses
  `OnBackPressedCallback` or `OnBackInvokedCallback`, and a callback at default/overlay priority means "the
  predictive back animations don't run and you must handle the back event"
  (`/guide/navigation/custom-back/predictive-back-gesture`). The same page says intercepting
  `KeyEvent.KEYCODE_BACK`/`onBackPressed` "is no longer supported". Launcher3 (a platform app) drives its
  state transitions from back progress: `Launcher.getOnBackAnimationCallback` forwards
  `onBackStarted/onBackProgressed/onBackInvoked` to the state (`Launcher.java:637-693, 914-937`) and
  `Folder.onBackInvoked` (`Folder.java:1675`).
- **Holds?** The "contextual Back hierarchy" holds by design; "predictive back progress" does not apply
  cleanly: a launcher is the root of the back stack, and the two-state Back that matters is
  keyboard -> search -> sheet. Whether a targetSdk 28 app can opt in is unverified (the page above
  describes the flag but not the target-level rule for old targets; the repo's decision is to stay on 28,
  `AGENTS.md`). The gap that does matter is that Back-to-close animations are not driven by the gesture's
  progress (Section 3, G3).

### P15 Performance suspects

- **Terl today.** `docs/agents/performance.md` and `AGENTS.md` ("It has to feel right") ban continuous
  repaint and layout per frame; the glass service budgets 8 Live surfaces; the kitty and icon stores are
  bounded (`KittyImageStore.FrameBudget`, `LauncherIconStore`); `67af56cba` skips Terl look reads on hot
  paths with Terl off. Compose-specific suspects do not apply.
- **Holds?** The method is right and already the house rule ("trace before theorizing" memory: a perfetto
  trace found the corner flash). No new finding.

### P16 Reduced motion

- **Terl today.** `ReducedMotion.isEnabled` reads the system animator scale and treats exactly 0 as reduced
  (`ReducedMotion.java:20-27`); 53 call sites; `AnimationSpeed` adds an in-app Off (`AnimationSpeed.java`);
  `GlassTouchLight.allowed` requires animators enabled and not reduced (`chrome/GlassTouchLight.java:108-115`).
  An in-app "Animation speed" setting stays under the phone's.
- **Norm.** The Android accessibility pages say to use cues other than colour and to give assistive
  alternatives to gestures; for motion I did not find a primary-source rule in this session beyond the
  animator-scale convention (unverified).
- **Holds?** Already shipped, with a binary test (0 or not). A scale of 0.5 does not count as reduced.

---

## 3. Gaps the page does not name

- **G1 Gestures without an assistive twin.** The bar and the wall carry many gestures: keyboard swipe, status
  swipe, pill drag to carry a window, slide along marks, hold for the switcher joystick, body swipe. Android's
  principles require a non-gesture route for "drag an item to another location or swipe"
  (accessibility `/principles`, "Add accessibility actions"). Launcher3 builds one action list from the
  item model (`LauncherAccessibilityDelegate.java:74-99`; dock note principle 6). Terl has it for Home items
  (`HomeMoveActions`) and virtual nodes for the bar, but the dock note itself marks accessibility as
  "departs (per surface)" (section 3.6). Window move/resize/tab actions: not found in a grep.
- **G2 Back is not a gesture.** Back closes things in order but does not scale or peek (Launcher3 and the
  platform do). With the legacy path there is no "peek behind" cue before releasing. Restricted by the
  targetSdk 28 rule; any change needs a decision.
- **G3 Insets and edge-to-edge.** Android: keep the gesture navigation bar transparent; "avoid adding
  interactions or touch targets under gesture navigation insets"; on three-button navigation the bar sits
  above (system-bars page). Terl's bar sits above the buttons (glossary **Control bar**). In the frames
  the gesture handle overlaps the bar's bottom edge at 0:00 (the home indicator draws over the dock
  glass). Whether the bar's tap area extends under the handle is not read.
- **G4 Font scale and density.** Android: text 4.5:1 and sp units. Terl's bar has `fontScale` in
  `BarDrawKit` (`controlbar/BarDrawKit.java:19`, `BarType.java:18`), but the frames show 10-11 sp labels
  in the pips and the capsule ("1 2" numerals); no test at 1.3-2.0 font scale was found (`AGENTS.md`
  lists density and font scale as a surface to hit; device check owed).
- **G5 Contrast over a live wallpaper.** The bar over a bright layered photo (0:08 frame text "Apps" /
  "Categories" in the capsule) depends on the tint; `ControlBarLegibility` exists, unmeasured. 4.5:1 is the
  floor (accessibility `/apps`).
- **G6 Haptics.** Android: "less is more", use `HapticFeedbackConstants`, correlate strength with importance,
  avoid legacy one-shot vibrations (haptics-principles). Terl has one master switch (`haptics/Haptics.java`),
  131 `HapticFeedbackConstants` uses, 3 of the confirm/reject/gesture family by grep, and its own row ticks
  (`RowHapticTickHelper`). Whether pager, pill carry and keyboard settle share a vocabulary: not checked.
- **G7 Long-press menus, folders and widgets vs Launcher3.** Launcher3 has popup menus with
  shortcuts and widgets (`PopupContainerWithArrow`), folders that accept apps and shortcuts
  (`Folder.willAccept`), and an undo for deletes (dock note principle 5). Terl has the App menu (glossary),
  folder popups and Undo (fe09050e7). Gaps against Launcher3 are listed in the dock note (section 3):
  three drag streams, two item models, two stores.
- **G8 Overview.** The page never mentions Overview, the Switcher or the window card. Glossary **Overview**
  (held bar) and **Switcher** exist; the review's flows skip them, so nothing is said about them here.
- **G9 Recording coverage.** The review covers 38.9 s on one phone, one wallpaper, Terl on. No pass over
  landscape, a second page, the palette, edit mode, Home pages 2-n, folders, TalkBack, 1.5x font.

---

## 4. Decisions the developer needs to make

Phrased for a user of the phone. Each lists what is gained and lost. Recommended first.

**D1. Does the app drawer open with the keyboard up?** (Terl's default today: no.)
1. *Apps first, keyboard on tap (Recommended).* Gain: the whole grid is visible, the drawer feels like browsing;
   matches Pixel's launcher. Lose: one extra tap to start typing (typing on Home already opens the palette).
2. *Keyboard first.* Gain: search in one gesture, for people who always type a name. Lose: the keyboard hides
   a quarter of the apps and the close has the most moving parts.
3. *Remember what I did last.* Gain: matches habit. Lose: the same swipe behaves differently on different
   days, which the user cannot predict.

**D2. How much should a page swipe show?**
1. *Slide only, with the wallpaper depth (Recommended; today's default).* Gain: calm, the dock never moves.
   Lose: less drama.
2. *A small turn, 8 to 12 degrees.* Gain: keeps a hint of the 3D look the page praises. Lose: a new effect
   to keep tidy at the edges and in edit mode.
3. *Leave the five effects as they are.* Gain: nothing to build. Lose: a user may pick the 60-degree Carousel
   and judge the launcher by it.

**D3. When the bar changes from two rows to one (typing, keyboard up), how should it move?**
1. *Crossfade (today).* Gain: icons never cross each other; the move is simple and cheap. Lose: reads as
   "one bar replaced by another".
2. *The pinned apps stay put and the row above folds away.* Gain: the app icons you touch never move; feels
   like one bar. Lose: more work and a new rule for where the other tools go.
3. *Do not change the bar's form on typing.* Gain: nothing moves. Lose: the bar keeps two rows' height and
   takes screen from the keyboard view.

**D4. What should Back do first when several things are open?**
1. *Keyboard, then search, then the open sheet, then the page (Recommended; today's order, to be shown in a
   written list).* Gain: predictable. Lose: no change.
2. *Close everything at once.* Gain: one press to Home. Lose: an accidental press loses a half-typed search.
3. *Add the Android back preview (the sheet shrinks as you swipe back).* Gain: you see what Back will do
   before letting go. Lose: it needs a platform-level change that conflicts with staying on target 28.

**D5. How see-through should surfaces be by default?**
1. *Readable first (Recommended): the bar, drawer and keyboard get a stronger tint than widgets.* Gain: text
   stays legible on a bright wallpaper. Lose: less glass look.
2. *As today.* Gain: the identity the page praises. Lose: legibility depends on the wallpaper.
3. *Let each wallpaper decide automatically.* Gain: the best of both. Lose: surfaces change shade between
   wallpapers, which can surprise.

**D6. How should a Workspace show which window you are in?**
1. *A clearer rim and tint on the focused window plus a name in its pill (Recommended).* Gain: no doubt which
   window gets typing. Lose: more chrome on small windows.
2. *Only dim the others.* Gain: clean. Lose: with one window, nothing to dim.
3. *Leave as is.* Gain: nothing to build. Lose: an empty Workspace still reads as inactive (frame at 0:17).

**D7. One speed table for all motion?**
1. *Yes: three or four named durations, shared curves (Recommended).* Gain: everything feels like one family
   and the Animation speed setting scales all of it. Lose: some hand-tuned moments change by tens of ms.
2. *Only unify the bar, keyboard and drawer.* Gain: the three most-seen moves match. Lose: Settings and
   windows stay on their own timings.
3. *Leave it.* Gain: nothing changes. Lose: each new move picks its own duration.

**D8. What does "reduce motion" mean in the launcher?**
1. *Follows the phone's Remove animations (animator scale 0) and also at low scales (Recommended).* Gain:
   anyone with animations lowered gets calmer motion. Lose: a user who wants faster-not-off loses the
   spring.
2. *As today: only at exactly 0.* Gain: simple. Lose: a scale of 0.5 still plays full moves.
3. *Only the in-app Animation speed.* Gain: one place to look. Lose: ignores the phone's accessibility
   setting.

**D9. Can every gesture also be done another way?** (TalkBack, Switch Access.)
1. *Yes: every pill drag, mark carry and tile resize gets an action in the screen reader's menu
   (Recommended).* Gain: usable without gestures; matches Launcher3's Move/Resize actions. Lose: a list of
   labels to write and keep in step with each new gesture.
2. *Only Home and the dock (today).* Gain: nothing to build. Lose: windows cannot be moved without a
   gesture.
3. *Provide a keyboard-only route* (Super-key shortcuts exist). Gain: covers external keyboards. Lose: does
   not help TalkBack on touch.

**D10. What should the small Search pill keep when the drawer is scrolled?**
1. *The same capsule, smaller, keeping the Apps/Categories choice (Recommended).* Gain: the drawer's mode is
   always visible. Lose: a wider pill over the grid.
2. *Today's small pill alone.* Gain: most room for apps. Lose: the user cannot tell Apps from Categories.
3. *Hide the whole capsule while scrolling and bring it back on a pull.* Gain: the largest view of apps.
   Lose: search is not at hand.

**D11. How crowded should the bar be?**
1. *Keep the one bar, but let it show fewer things at rest (Recommended): where you are and the apps;
   weather and device stats only on a long press.* Gain: calmer; targets stay 48 dp. Lose: a glance at
   the temperature costs a press.
2. *As today.* Gain: everything at a glance. Lose: small glyphs; the page's "too many jobs".
3. *Two bars (apps, and a separate status row).* Gain: each does one job. Lose: back to the old dock and
   status row that Terl removed.

---

## What would change the answers

- A pong screen recording of the drawer close and of the 0:05 assistant frame, with keyboard Always on read
  from settings, would settle P2, P4 and P6 (they are device questions, not code reading).
- A fetch of the Material 3 motion pages (the browser-rendered site) to replace the three unverified Material
  numbers in P13.
- The target-level rule for predictive-back opt-in at targetSdk 28 (not stated on the page read).
