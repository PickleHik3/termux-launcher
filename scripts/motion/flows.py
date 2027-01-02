#!/usr/bin/env python3
"""What the motion pass plays: every way the launcher moves, and the looks and states it is played in.

    flows.py list                the batches and their flows
    flows.py plan [--quick]      the runs in order, with how long they take
    flows.py coverage            every source file that animates must belong to a batch or be left out for a stated
                                 reason; exits 1 and names the ones that do neither

A batch starts and ends at one place and is played in one go. A flow in it is a line "= name" and the steps after it.
A step is a touch or key of `ad play` (tap, hold, swipe, down, move, up, key, wait), with {points} that run.py reads from
the screen; a launcherctl command (action, config, keyboard); SPLIT and CLOSE, which open and close a pane of the pass's
own beside its first; or a step in the phone's own shell (start, turn, unlock, gesture-home).

A batch on a Workspace plays in a terminal the pass opened for itself, never in one the owner works in: "workspace:own" is a
Workspace that was empty, "workspace:1" the one next to Home, for the ways between the two. "keyboard" asks
for the launcher's keyboard up before the first step, and "state" says what is in the terminal: a plain shell, "long text", "reader" (takes what is typed and shows nothing), "busy", "two panes".
"""
import hashlib
import json
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]

# Each: the place it starts at, what must be there ("asks": only with the owner's word; "on": with this setting on), the steps, the source files whose motion it plays.
BATCHES = {
    "home-pages": dict(place="home:1", needs="two Home pages", steps="""
= page-next
swipe {home.free.right} {home.free.left} 120
wait 1100
= page-prev
swipe {home.free.left} {home.free.right} 120
wait 1100
= page-drag-slow
down {home.free.right}
move {home.free.left} 700 flat
up
wait 1100
= page-drag-back
down {home.free.left}
move {home.free.right} 700 flat
up
wait 1100
= page-half-and-back
down {home.free.right}
move {home.free.mid} 300
move {home.free.right} 300
up
wait 1000
= page-two-flicks
swipe {home.free.right} {home.free.left} 90
wait 90
swipe {home.free.left} {home.free.right} 90
wait 1200
= page-by-dock
tap {home.page2}
wait 1100
= page-by-dock-back
tap {home.page1}
wait 1100
""", covers="""PaneWallLayout WallSlideClock WidgetPaneView WidgetPaneController WallpaperPan WallpaperBackdropView
    LivePicture PageSlideController BorderGlow BorderGrabber ControlBarView SettleSpring ClockFaceView"""),

    "home-workspace": dict(place="home:1", needs="", steps="""
= to-workspace
swipe {home.dock} {home.dock.up} 120
wait 1200
= to-home
swipe {ws.dock} {ws.dock.down} 120
wait 1200
= to-workspace-slow
down {home.dock}
move {home.dock.up2} 700 flat
up
wait 1200
= to-home-key
key HOME
wait 1300
= to-workspace-half-and-back
down {home.dock}
move {home.dock.up} 300
move {home.dock} 300
up
wait 1100
= to-workspace-turned-round
swipe {home.dock} {home.dock.up} 100
wait 120
swipe {ws.dock} {ws.dock.down} 100
wait 1400
""", covers="""TilingDesktopView StackMotion GroundStripView ScreenGround HomeExit HomeLandingGate DockFieldHolder
    ControlBarLayout ControlBar FramePipeline FirstLayout FrameBeat TermuxActivity"""),

    # In place of home-workspace where the Workspaces lie beside Home (run.py sees to it). A swipe back leads to the
    # window before, and Home's first page may not be the one beside them, so it goes back by the Home key and a command.
    "home-workspace-beside": dict(place="home:last", asks="beside", window=True, needs="played for home-workspace where Workspaces lie beside Home",
                                  steps="""
= to-workspace-sideways
swipe {home.dock} {home.dock.left} 120
wait 1200
= to-home-key-sideways
key HOME
wait 1300
motion-log go home:{last}
wait 1000
= to-workspace-sideways-slow
down {home.dock}
move {home.dock.left2} 700 flat
up
wait 1200
= home-again-sideways
motion-log go home:{last}
wait 1200
= to-workspace-sideways-half-and-back
down {home.dock}
move {home.dock.left} 300
move {home.dock} 300
up
wait 1100
""", covers="TilingDesktopView StackMotion"),

    "keyboard": dict(place="workspace:own", needs="", steps="""
= keyboard-open
tap {ws.keyboard}
wait 1100
= keyboard-close
key BACK
wait 1100
= keyboard-turned-round
tap {ws.keyboard}
wait 130
key BACK
wait 1300
""", covers="""KeyboardGeometryChoreographer TermuxInAppKeyboard KeyboardColours PanePlank PaneGlassBackdropView
    TerminalPaneController LandingSlide PaneMotionOverlayView"""),

    # Apart from the taps, so that a pull that fails has no tap after it that lands on something else.
    "keyboard-by-hand": dict(place="workspace:own", needs="the keyboard's handle clear of Android's gesture area", steps="""
= keyboard-pull-up
down {ws.handle}
move {ws.handle.up} 500
up
wait 1000
= keyboard-pull-down
down {wskb.handle}
move {wskb.handle.down} 500
up
wait 1000
= keyboard-half-and-back
down {ws.handle}
move {ws.handle.half} 300
move {ws.handle} 300
up
wait 1000
""", covers="KeyboardGeometryChoreographer TermuxInAppKeyboard TilingDesktop"),

    "keyboard-and-pages": dict(place="workspace:1", needs="", steps="""
= keyboard-open-then-home
tap {ws.keyboard}
wait 160
key HOME
wait 1500
= back-with-keyboard
swipe {home.dock} {home.dock.up} 120
wait 1400
= home-with-keyboard-up
swipe {wskb.dock} {wskb.dock.down} 120
wait 1400
= back-with-keyboard-slow
down {home.dock}
move {home.dock.up2} 700 flat
up
wait 1400
= keyboard-down-again
key BACK
wait 1100
""", covers="KeyboardGeometryChoreographer PaneWallLayout HomePagesKeyboard"),

    "keys": dict(place="workspace:own", state="reader", keyboard=True, needs="", steps="""
= key-presses
tap {wskb.key1}
wait 90
tap {wskb.key2}
wait 90
tap {wskb.key3}
wait 90
tap {wskb.key1}
wait 700
= key-held
hold {wskb.key2} 600
wait 700
= keys-deleted
hold {wskb.delete} 1400
wait 900
= keyboard-away
key BACK
wait 1000
= keyboard-back-for-keys
keyboard show
wait 1100
""", covers="KeyPopupOverlayView Keyboard2View PaneMotionOverlayView TerminalView TermuxTerminalSessionActivityClient"),

    "drawer": dict(place="home:1", needs="", steps="""
= drawer-open
swipe {home.low} {centre} {high} 160
wait 1300
= drawer-close
key BACK
wait 500
key BACK
wait 1200
= drawer-half-and-back
down {home.low}
move {centre} {mid} 300
move {home.low} 300
up
wait 1100
= drawer-turned-round
swipe {home.low} {centre} {high} 160
wait 140
key BACK
wait 1400
""", covers="""AppDrawerController AppDrawerContentView AppDrawerCategoryView AppDrawerRopeModel AppDrawerRopeColumnView
    AsyncIconBinder AppShelf GlassMotionPlayer"""),

    # Opened by a command: if the drawer did not come, the sweeps below would be Home's own.
    "drawer-inside": dict(place="home:1", needs="", steps="""
= drawer-open-by-key
action run app.open_app_drawer
wait 1300
= drawer-sections
swipe {home.free.right} {home.free.left} 120
wait 1000
= drawer-sections-back
swipe {home.free.left} {home.free.right} 120
wait 1000
= drawer-fling
swipe {centre} {low} {centre} {high} 110
wait 1400
= drawer-fling-back
swipe {centre} {high} {centre} {low} 110
wait 1400
key BACK
wait 500
key BACK
wait 900
""", covers="AppDrawerController AppDrawerContentView AppDrawerCategoryView"),

    "letters": dict(place="home:1", asks="letters", needs="letting go on a letter may open an app", steps="""
= letters-scrub
down {home.letters.left}
move {home.letters.right} 1200 flat
move {home.letters.left} 900 flat
up
wait 1000
= letters-press
hold {home.letters.mid} 500
wait 900
""", covers="LauncherAzGestureFxView AzEngine AzScrubRowView AzScrubGesture"),

    "dock-apps": dict(place="home:1", needs="two pages of apps on Home's Dock", steps="""
= dock-apps-next
swipe {home.apps.right} {home.apps.left} 120
wait 1000
= dock-apps-back
swipe {home.apps.left} {home.apps.right} 120
wait 1000
= dock-apps-half-and-back
down {home.apps.right}
move {home.apps.left} 300
move {home.apps.right} 300
up
wait 900
""", covers="AppShelf ControlBarView"),

    "palette": dict(place="home:1", needs="a Search button on the Dock", steps="""
= palette-open
tap {home.search}
wait 1200
= palette-scroll
swipe {centre} {mid} {centre} {high} 110
wait 1100
= palette-close
key BACK
wait 600
key BACK
wait 1100
= palette-turned-round
tap {home.search}
wait 140
key BACK
wait 1300
= palette-away
key BACK
wait 700
""", covers="CommandPaletteView TerminalCommandPaletteController GlassMotion"),

    # By its command: not every Dock has a button for it, and where the Workspaces stand as a reel, a tap on them leads to
    # the next one.
    "overview": dict(place="workspace:own", stays=True, needs="", steps="""
= overview-open
action run overview.toggle
wait 1300
= overview-close
action run overview.toggle
wait 1200
= overview-turned-round
action run overview.toggle
wait 60
action run overview.toggle
wait 1300
""", covers="StackOverviewView LayersUnderOverview GlassMotionPlayer"),

    "menus": dict(place="home:1", needs="", steps="""
= home-menu-open
hold {home.empty} 700
wait 900
= home-menu-close
key BACK
wait 900
= icon-menu-open
hold {home.icon} 700
wait 900
= icon-menu-close
key BACK
wait 1000
""", covers="""LayerPopupWindow AnchoredMenu MenuRowFactory GlassPress GlassTouchLight AppShelf DockPreviewView
    WidgetEditOverlayView"""),

    "windows": dict(place="workspace:own", state="two panes", needs="", steps="""
= window-tab
tap {ws.tab2}
wait 1100
= window-tab-back
tap {ws.tab1}
wait 1100
= window-swipe
swipe {ws.title.right} {ws.title.left} 120
wait 1100
= window-swipe-back
swipe {ws.title.left} {ws.title.right} 120
wait 1100
= window-half-and-back
down {ws.title.right}
move {ws.title.mid} 300
move {ws.title.right} 300
up
wait 1000
= window-tabs-fast
tap {ws.tab2}
wait 130
tap {ws.tab1}
wait 1300
= pane-menu-open
tap {ws.pill}
wait 1000
= pane-menu-close
key BACK
wait 1000
""", covers="""TilingDesktopView FoldTabRowView FoldTabDrawer PaneButtons Fade LandingOverlay PaneControlsView
    ReadingCardView DockPreviewView"""),

    "terminal": dict(place="workspace:own", state="long text", needs="", steps="""
= text-fling
swipe {centre} {high} {centre} {low} 90
wait 1500
= text-fling-back
swipe {centre} {low} {centre} {high} 90
wait 1500
= text-drag
down {centre} {mid}
move {centre} {low} 600 flat
move {centre} {mid} 600 flat
up
wait 800
= text-held
hold {centre} {mid} 600
wait 900
= text-held-away
key BACK
wait 900
""", covers="TerminalView TerminalRenderer TextSelectionCursorController RetroEffectBinder"),

    "panes": dict(place="workspace:own", stays=True, state="own pane", needs="", steps="""
= pane-split
SPLIT
wait 1300
= pane-focus
action run pane.focus_first
wait 900
= pane-focus-back
action run pane.focus_last
wait 900
= pane-taller
action run pane.height_increase
wait 900
= pane-shorter
action run pane.height_decrease
wait 900
= pane-maximise
action run pane.maximise
wait 1100
= pane-maximise-off
action run pane.maximise
wait 1100
= pane-full-screen
action run pane.fullscreen
wait 1500
= pane-full-screen-off
action run pane.fullscreen
wait 1500
= pane-float
action run pane.float
wait 1200
= pane-float-off
action run pane.float
wait 1200
= pane-close
CLOSE
wait 1300
""", covers="""TilingDesktopView LandingSlide GapHandles Fade PaneMotionOverlayView PaneGlassBackdropView RetroEffectBinder
    FullScreenBar WorkspaceTrackpad"""),

    "workspaces": dict(place="workspace:own", state="second workspace", needs="", steps="""
= workspace-next
action run workspace.next
wait 1200
= workspace-previous
action run workspace.previous
wait 1200
= workspace-next-fast
action run workspace.next
wait 120
action run workspace.previous
wait 1500
= workspace-to-home
action run wall.widgets
wait 1300
= workspace-from-home
action run wall.terminal
wait 1300
""", covers="TilingDesktopView StackMotion GroundStripView"),

    "surfaces": dict(place="workspace:own", stays=True, state="long text", needs="", steps="""
= search-text-open
action run terminal.search_scrollback
wait 1200
= search-text-close
key BACK
wait 500
key BACK
wait 1100
= quick-select
action run terminal.hints
wait 1000
= quick-select-off
key BACK
wait 1000
= sheet-open
action run terminal.action_sheet
wait 1200
= sheet-close
key BACK
wait 1100
= rename-open
action run pane.rename_prompt
wait 1200
= rename-close
key BACK
wait 400
key BACK
wait 1100
= clipboard-open
action run keyboard.clipboard
wait 1200
= clipboard-close
key BACK
wait 400
key BACK
wait 1200
""", covers="""TerminalFindCoordinator TerminalRenameCoordinator TerminalSheetController ClipboardPanelController
    TrmxHintCardView FirstLayout"""),

    "keyboard-types": dict(place="workspace:own", needs="", steps="""
= keyboard-up-for-types
keyboard show
wait 1200
= keyboard-type-floating
action run keyboard.set_form form=floating
wait 1300
= keyboard-type-docked
action run keyboard.set_form form=docked
wait 1300
= keyboard-layout-next
action run keyboard.cycle_layout
wait 1000
= keyboard-layout-back
action run keyboard.cycle_layout direction=previous
wait 1000
= keyboard-down-after-types
keyboard hide
wait 1100
= keyboard-type-as-it-was
action run keyboard.set_form form={keyboard.type}
wait 900
keyboard hide
wait 900
""", covers="FloatingKeyboardController TermuxInAppKeyboard KeyboardColours KeyboardGeometryChoreographer"),

    "assistant": dict(place="home:1", on="home.ai_page", films="private", needs="the Assistant's page turned on; sends no question", steps="""
= assistant-open
action run wall.assistant
wait 1500
= assistant-chats
action run assistant.chats
wait 1200
= assistant-chats-close
key BACK
wait 1100
= assistant-model
action run assistant.model
wait 1200
= assistant-model-close
key BACK
wait 1100
= assistant-to-home
action run wall.widgets
wait 1400
""", covers="""AssistantPageController AssistantPageView AssistantChatsView AssistantPopupCard AssistantComposer SignTurn
    AssistantChatView"""),

    "edit-mode": dict(place="home:1", needs="", steps="""
= edit-open
action run edit_mode.open
wait 2200
= edit-close
key BACK
wait 900
key BACK
wait 900
key BACK
wait 1500
""", covers="EditModeController Miniature SheetRise WidgetEditBar"),

    "theme": dict(place="workspace:own", needs="", steps="""
= theme-light
config set theme.mode light
wait 2500
= theme-dark
config set theme.mode dark
wait 2500
= live-blur-off
config set glass.live_blur false
wait 1500
= live-blur-on
config set glass.live_blur true
wait 1500
= dock-docked
config set dock.style docked
wait 1800
= dock-floating
config set dock.style floating
wait 1800
""", covers="FrameCrossfade WallpaperBackdropView LivePicture GlassMotionGate"),

    "apps": dict(place="home:1", asks="leave", films="private", needs="leaves the launcher for an app and comes back", steps="""
= app-open
tap {home.icon}
wait 2000
= app-to-home
key HOME
wait 1800
= app-open-by-settings
start com.android.settings/.Settings
wait 2000
= app-to-home-gesture
gesture-home
wait 1900
""", covers="""LauncherTransitionController GestureNavContractCompat AppShelf HomeLandingGate LayeredEntranceAnimator
    SceneLayerView"""),

    "unlock": dict(place="home:1", asks="screen", films="private", needs="the screen goes off and on, and the phone must have no lock code", steps="""
= screen-off-on
key POWER
wait 1800
key WAKEUP
wait 900
unlock
wait 2200
""", covers="LayeredEntranceAnimator SceneLayerView TermuxActivity"),

    "turned": dict(place="workspace:own", asks="turn", needs="turns the screen, and puts it back", steps="""
= turn-sideways
turn 1
wait 2500
= turn-upright
turn 0
wait 2500
""", covers="TermuxActivity RailScroll ControlBarView MotionOverlayPlacement"),
}

# The batches that a changed setting can break, played in every mix of settings.
CORE = ["home-pages", "home-workspace", "keyboard", "keyboard-by-hand", "drawer", "overview", "panes"]

# A look is the phone as its owner has it, with these settings changed for the run and put back after. These change one
# thing each, to find out which one is at fault: --look NAME plays them.
LOOKS = {
    "own": {},
    "no-effect": {"terminal.effect": "none"},
    "light": {"theme.mode": "light"},
    "stored-glass": {"glass.live_blur": "false"},
    "frost": {"look": "frost"},
    "docked": {"dock.style": "docked"},
    "panes-side-by-side": {"windows.keyboard": "false"},
    "workspaces-beside": {"workspaces.place": "beside"},
    "standard-engine": {"terminal.core": "termux"},
    "android-keyboard": {"keyboard.input_method": "android"},
    "no-parallax": {"motion.wallpaper_parallax": "false"},
    "slower": {"motion.animation_speed": "slower"},
}

# What a mix is made of, and what runs in the terminal meanwhile.
VALUES = {
    "theme.mode": ["dark", "light"], "glass.live_blur": ["true", "false"], "look": ["frost", "prism"],
    "dock.style": ["floating", "docked"], "windows.keyboard": ["true", "false"], "workspaces.place": ["below", "beside"],
    "terminal.core": ["libghostty", "termux"], "keyboard.input_method": ["built_in", "android"],
    "terminal.effect": ["none", "crt_material"], "motion.wallpaper_parallax": ["true", "false"],
    "motion.animation_speed": ["normal", "slower"], "": ["", "busy"],
}


def private(name):
    """What the owner copied, and what they talked about, does not belong in a film."""
    return name.startswith(("clipboard", "assistant-chats"))


def mixes():
    """{name: (settings, state)}: as few mixes as hold every pair of two settings' values at least once. Always the same ones.

    Each next mix takes, one setting after the other, the value that brings the most pairs nobody has had yet.
    """
    names = list(VALUES)
    pairs = {(a, x, b, y) for i, a in enumerate(names) for b in names[i + 1:] for x in VALUES[a] for y in VALUES[b]}
    found = {}
    while pairs:
        seed = min(pairs)
        mix = {seed[0]: seed[1], seed[2]: seed[3]}
        for name in names:
            if name not in mix:
                mix[name] = max(VALUES[name], key=lambda v: sum(
                    (p[0] == name and p[1] == v and mix.get(p[2]) == p[3]) or (p[2] == name and p[3] == v and mix.get(p[0]) == p[1])
                    for p in pairs))
        pairs -= {p for p in pairs if mix[p[0]] == p[1] and mix[p[2]] == p[3]}
        found[f"mix-{len(found) + 1}"] = ({k: mix[k] for k in names if k}, mix[""])
    return found


MIXES = mixes()
LOOKS.update({name: settings for name, (settings, _) in MIXES.items()})

# Source files with a clock of their own that the pass leaves out, and why.
LEFT_OUT = {
    "needs a microphone and speech": "VoiceListeningIndicator VoiceWaveformView ReadAloudPanel VoiceTranscriptPanel",
    "a first run only, which an emulator films": "SetupWizardController WelcomeSection FilmView PracticeView "
                                                 "WallpaperPickerSurface LivePageSwap",
    "moves or removes what the owner arranged": "WidgetDragLayerView HomeDropTargetsDrawable HomeFolderPopup LiftOverlay "
                                               "AppDrawerDragOverlayView DockFolderPopupDrag DockEditorOverlay",
    "takes a real notification or notice away": "SwipeDismissFrame NotificationsWidgetView AppNoticeHostView",
    "needs an answer being written, which costs tokens": "AssistantThreadRide AssistantThreadLayout AssistantWorkView",
    "needs a Linux app or its display": "DisplayTouchpad DisplayTouchpadView DisplayScaleRailView",
    "needs a folder on Home; played by hand once": "FolderExpandMotion",
    "pages of Settings, which has an activity of its own": "TaiMotion SettingsRowRing KeyboardLayoutsFragment "
                                                           "BuiltinWidgetConfigSheet ModalSheetSlide HelpOverlayView "
                                                           "HelpDiagramView",
    "plays only with music": "MediaTitleItem",
    "is the system keyboard's; the android-keyboard look plays it": "SystemImeAnimation",
    "holds rules or measures, and draws nothing": "ReducedMotion MotionProbe SceneFramePolicy GifToVideo TopRefreshMode "
                                                  "PaceProbe LandedFrameSettle",
}

ANIMATES = re.compile(r"ValueAnimator|ObjectAnimator|AnimatorSet|SpringAnimation|FlingAnimation|\.animate\(\)|TransitionManager"
                      r"|Choreographer|postInvalidateOnAnimation|postOnAnimation|OverScroller|\bnew Scroller\("
                      r"|WindowInsetsAnimation|AnimatedVectorDrawable|new FrameBeat|overridePendingTransition"
                      r"|makeCustomAnimation|makeClipReveal")
SOURCES = ["app/src/main/java", "terminal-view/src/main", "inapp-keyboard/src/main"]


def flows_of(batch):
    """[(flow, [step, ...])] of a batch."""
    found = []
    for line in BATCHES[batch]["steps"].strip().splitlines():
        line = line.strip()
        if line.startswith("= "):
            found.append((line[2:], []))
        elif line:
            found[-1][1].append(line)
    return found


def prints(batch):
    """{flow: a short print of how it is played}: two passes can be compared in a flow only while this stays the same."""
    about = {k: v for k, v in BATCHES[batch].items() if k in ("place", "state", "keyboard", "window", "stays")}
    before, found = "", {}
    for flow, steps in flows_of(batch):
        found[flow] = hashlib.sha1(json.dumps([about, before, steps], sort_keys=True).encode()).hexdigest()[:10]
        before = steps[-1]  # how long the phone had rested since the movement before
    return found


def seconds(batch):
    return sum(int(s.split()[1]) + 150 for _, steps in flows_of(batch) for s in steps if s.startswith("wait")) / 1000


def rounds(batch, kind):
    """How often a batch is played in a run: a time needs several, a film one."""
    if kind != "time":
        return 1
    return max(2, min(5, int(50 / seconds(batch))))


def plan(quick=False, allow=(), looks=()):
    """[(batch, look, state, kind)] in the order they are run: every batch timed and filmed in the owner's look, then the
    batches of CORE filmed in every mix of settings. With `looks`, the batches of CORE timed and filmed in those.
    A batch with "asks" is played, and one with "films" filmed, only with that word in `allow`."""
    may = lambda batch, kind: BATCHES[batch].get("asks", "") in ("", *allow) and (
        kind == "time" or BATCHES[batch].get("films", "") in ("", *allow))
    if looks:
        return [(batch, look, MIXES.get(look, ("", ""))[1], kind) for look in looks for batch in (BATCHES if look == "own" else CORE)
                for kind in ("time", "film") if may(batch, kind)]
    own = [(batch, "own", "", kind) for kind in ("time", "film") for batch in BATCHES if may(batch, kind)]
    if quick:
        return [r for r in own if r[0] in CORE]
    return own + [(batch, mix, state, "film") for mix, (_, state) in MIXES.items() for batch in CORE]


def animating():
    for source in SOURCES:
        for path in sorted((ROOT / source).rglob("*.java")):
            if ANIMATES.search(path.read_text(errors="replace")):
                yield path


def coverage():
    """Files that animate and that nobody has said anything about; and names here that no file has."""
    covered = {n: b for b, v in BATCHES.items() for n in v["covers"].split()}
    left = {n: why for why, names in LEFT_OUT.items() for n in names.split()}
    files = {p.stem: p for p in animating()}
    missing = [str(p.relative_to(ROOT)) for n, p in files.items() if n not in covered and n not in left]
    every = {p.stem for s in SOURCES for p in (ROOT / s).rglob("*.java")}
    gone = sorted(n for n in [*covered, *left] if n not in every)
    return files, covered, left, missing, gone


def main():
    what = sys.argv[1] if len(sys.argv) > 1 else "list"
    if what == "list":
        for name, batch in BATCHES.items():
            print(f"{name} (from {batch['place']}{', ' + batch['needs'] if batch['needs'] else ''})")
            print("   " + ", ".join(f for f, _ in flows_of(name)))
    elif what == "plan":
        runs = plan("--quick" in sys.argv, ("leave", "screen", "turn", "letters"))
        total = sum(seconds(b) * rounds(b, k) + 12 for b, _, _, k in runs)
        for b, look, state, kind in runs:
            print(f"{b:20s} {look:20s} {state or '-':6s} {kind:6s} {seconds(b) * rounds(b, kind):4.0f} s")
        print(f"{len(runs)} runs, about {total / 60:.0f} minutes of the phone's time")
    elif what == "coverage":
        files, covered, left, missing, gone = coverage()
        played = sum(n in covered for n in files)
        print(f"{len(files)} source files animate: {played} are played, {sum(n in left and n not in covered for n in files)} left out")
        for n in missing:
            print("nobody plays", n)
        for n in gone:
            print("no such file any more:", n)
        sys.exit(1 if missing or gone else 0)
    else:
        sys.exit(__doc__)


if __name__ == "__main__":
    main()
