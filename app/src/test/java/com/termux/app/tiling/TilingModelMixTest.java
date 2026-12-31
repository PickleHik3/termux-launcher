package com.termux.app.tiling;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.overview.StackOverviewModel;
import com.termux.app.tiling.navigation.NavigationDrop;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Any mix of changes leaves every pane in its place (#564): random steps over the pane model the desktop draws from
 * ({@link TilingStack}, {@link Windows}, {@link PaneDrop}, {@link LandingPlan}, {@link ShownLayout}). After each one
 * the panes must stand as every {@link Rule} says, with the keyboard down and up, shortened and folded into tabs; the
 * rules about a restart, a turn, a search, a drop and a pane that goes are asked at those steps. A run has its own
 * screen: phone, phone on its side, open foldable or tablet, with or without a camera at the side, at one of five
 * densities. It has its own settings too: single terminals and Linux apps framed or bare, One Linux app at a time, and
 * Fit panes for new Workspaces.
 *
 * <p>The seeds are fixed, so a red run is red again. Each broken rule is told once, by the run that broke it in the
 * fewest steps: its seed, the steps (the last one broke it) and what stood where. When a decision changes what panes
 * do, the rule changes with it.
 *
 * <p>Not seen from here: panes on Home, the Display, a split made by hand ({@link Windows#split}), a window sent whole
 * to another Workspace, a Float put back in its old place ({@link Windows#restore}), whether {@code TilingDesktop}
 * calls the model at the right moment, motion, and glass.
 */
public class TilingModelMixTest {

    private static final int RUNS = 300;
    private static final int STEPS = 40;
    /** How far two places may lie apart and still be the same one, in pixels. */
    private static final float EPS = 1.01f;

    private enum Rule {
        NO_CRASH("no step throws"),
        ONE_PLACE("a pane stands in one place only"),
        WINDOWS_HOLD_THE_TILES("the windows hold exactly the Workspace's tiles, each once"),
        FOCUS_IS_SHOWN("a Workspace that shows a pane has one of its shown panes in focus"),
        FULL_SCREEN_IN_FOCUS("a full-screen pane has the focus and is not minimised"),
        TABS_GO_TOGETHER("the tabs of one tile are minimised together"),
        MAXIMISED_IS_A_TILE("a maximised pane is no Float and not minimised"),
        IN_OVERVIEW("Overview has a card for each window with its panes, and each pane on one card"),
        FOCUS_IN_VIEW("the window of the pane in focus is in view"),
        HAS_A_SIZE("a pane has a width and a height, also one pushed out of view"),
        ABOVE_THE_KEYBOARD("a shown pane ends in the room, above the keyboard"),
        NONE_VANISHES("the keyboard makes panes shorter and hides none"),
        NO_OVERLAP("no pane lies over another"),
        ONE_WHEN_FOLDED("folded into tabs one pane shows, the one in focus"),
        BARE_REACHES_UP("a bare pane reaches the top of the screen"),
        FRAMED_STAYS_IN("a framed pane starts under the top row"),
        WINDOW_BOX("over the keyboard a window ends with its panes, and a swipe still stops where it did"),
        SAME_AFTER_RESTART("a restart puts every pane back where it stood"),
        SAME_AFTER_ON_AND_OFF("maximised or full screen, and back, leaves every pane where it stood"),
        SAME_AFTER_TURNING("the phone turned and turned back leaves every pane where it stood"),
        SEARCH_MOVES_NOTHING("a search makes panes shorter while it is open, no pane goes sideways, and all stand as before after it"),
        HEIR_IN_ITS_WINDOW("a pane that goes leaves the focus in its window while one stays there"),
        HEIR_UNDER_THE_FLOAT("the last Float gone leaves the focus in a window in front"),
        HEIR_USED_LAST("the last Float gone leaves the focus on the pane used last, while that one's window is in front"),
        STAYS_IN_FRONT("folded into tabs, the pane in front under the last Float is in front when it has gone"),
        LANDS_AS_SHOWN("a drop lands where its preview stood");

        final String says;

        Rule(String says) {
            this.says = says;
        }
    }

    /** What can happen to the panes, and how often: a drag, a drop, a turn and a restart have broken the most. */
    private enum Step {
        OPEN(2), OPEN_AS_WINDOW(1), CLOSE(1), MINIMISE(1), SEND(1), FLOAT(3), MAXIMISE(1), FULL_SCREEN(1), TAB(1),
        TAB_OR_NOT(1), FOCUS(2), GO(1), DROP(3), DRAG_AN_EDGE(6), NUDGE(1), SWAP(1), COME_AND_GO(2), FIT_PANES(1), AUTO_TILE(1), TURN(1),
        TURN_AND_BACK(3), SEARCH(1), RESTART(2);

        final int weight;

        Step(int weight) {
            this.weight = weight;
        }
    }

    private static final List<Step> MIX = new ArrayList<>();
    static {
        for (Step step : Step.values()) MIX.addAll(Collections.nCopies(step.weight, step));
    }

    /** What a rule's shortest broken run did. */
    private static final class Broken {
        final int steps;
        final String told;

        Broken(int steps, String told) {
            this.steps = steps;
            this.told = told;
        }
    }

    private final Map<Rule, Broken> mBroken = new EnumMap<>(Rule.class);
    private final Map<Rule, Integer> mAsked = new EnumMap<>(Rule.class);

    @Test
    public void anyMixOfChangesLeavesEveryPaneInItsPlace() {
        for (int seed = 0; seed < RUNS; seed++) {
            Run run = new Run(seed);
            try {
                for (int i = 0; i < STEPS; i++) run.step();
            } catch (RuntimeException e) {
                run.broke(Rule.NO_CRASH, "after the steps below, " + run.mDoing + " threw " + thrown(e));
            }
        }
        if (!mBroken.isEmpty()) {
            StringBuilder told = new StringBuilder();
            for (Map.Entry<Rule, Broken> each : mBroken.entrySet()) {
                told.append("\n\n").append(each.getKey()).append(": ").append(each.getKey().says).append(".\n")
                    .append(each.getValue().told);
            }
            fail(told.toString());
        }
        // A rule no run came to says nothing by being green.
        for (Rule rule : Rule.values()) {
            if (rule == Rule.NO_CRASH) continue;
            Integer asked = mAsked.get(rule);
            assertTrue(rule + " was asked " + asked + " times", asked != null && asked >= RUNS / 10);
        }
    }

    /** {@code e}, what caused it, and the first place in the app it came from. */
    private static String thrown(Throwable e) {
        String at = "";
        for (StackTraceElement each : e.getStackTrace()) {
            if (at.isEmpty() && each.getClassName().startsWith("com.termux")) at = " at " + each;
        }
        return e + at + (e.getCause() == null ? "" : ", caused by " + thrown(e.getCause()));
    }

    /** One seed's screen, its panes and what was done to them. */
    private final class Run {
        private final int mSeed;
        private final Random mRandom;
        private final List<String> mDone = new ArrayList<>();
        /** The step going on, for one that throws before it is told as done. */
        private String mDoing = "";

        private final float mDensity;
        private final float mGap;
        private final float[] mBleed;
        private final boolean mTerminalsFramed;
        private final boolean mAppsFramed;
        private final float mCamera;
        private final boolean mOneApp;
        /** The least width a Linux app can be shown in, 0 for any. */
        private final float mAppWidth;
        private final boolean mFits;
        private final Set<Long> mKnownWorkspaces = new HashSet<>();
        /** The height a search takes while it is open. */
        private float mSearch;
        private float mWidth;
        private float mHeight;
        /** The room with the phone turned, a second fixed pair: one worked out from the last would shrink at each turn. */
        private float mTurnedWidth;
        private float mTurnedHeight;
        private Windows.Metrics mMetrics;

        private TilingStack mStack = TilingStack.empty(1);
        private final Map<TilingWorkspace, Windows.State> mBook = new IdentityHashMap<>();
        /** Each Workspace's tile last seen with the focus: this test's own memory, to hold the windows' order against. */
        private final Map<TilingWorkspace, Long> mUsedLast = new IdentityHashMap<>();

        Run(int seed) {
            mSeed = seed;
            mRandom = new Random(seed);
            mDensity = new float[] {1f, 1.75f, 2f, 2.625f, 3.5f}[mRandom.nextInt(5)];
            float width, height;
            switch (mRandom.nextInt(6)) {
                case 0: width = 780; height = 330; break; // a phone on its side
                case 1: width = 1100; height = 700; break; // a tablet
                case 2: width = 680 + mRandom.nextInt(60); height = 720; break; // a foldable, open: nearly square
                default: width = 360 + mRandom.nextInt(60); height = 640 + mRandom.nextInt(120); break; // a phone
            }
            mGap = Math.round(8 * mDensity);
            mWidth = Math.round(width * mDensity) - 2 * mGap;
            mHeight = Math.round(height * mDensity);
            mTurnedWidth = Math.round((height + 60) * mDensity) - 2 * mGap;
            mTurnedHeight = Math.round((width - 60) * mDensity);
            mBleed = new float[] {mGap, Math.round(40 * mDensity), mGap, mGap};
            mTerminalsFramed = mRandom.nextBoolean();
            mAppsFramed = mRandom.nextBoolean();
            mCamera = mRandom.nextInt(3) == 0 ? Math.round(24 * mDensity) : 0f;
            mOneApp = mRandom.nextInt(3) == 0;
            mAppWidth = mRandom.nextInt(3) == 0 ? 240 * mDensity : 0f;
            mFits = mRandom.nextBoolean();
            mMetrics = metrics();
            mStack.heir = this::heirOf;
            layOut();
        }

        // ---- as the desktop does it ----------------------------------------------------------------

        private Windows.Metrics metrics() {
            return new Windows.Metrics(mWidth, mHeight - mSearch, mGap, mDensity, 140 * mDensity, 90 * mDensity)
                .withLinuxAlone(mOneApp).withPassing(-mSearch).withLeast(id -> isApp(id) ? mAppWidth : 0f)
                .withBare(mBleed[0], mBleed[1], mBleed[2], mBleed[3], this::framed)
                .withSides(mWidth > mHeight ? mCamera : 0f, 0f);
        }

        private boolean isApp(long id) {
            TilingPane pane = mStack.pane(id);
            return pane != null && pane.kind() == PaneKind.LINUX_APP;
        }

        private boolean framed(long id) {
            return isApp(id) ? mAppsFramed : mTerminalsFramed;
        }

        private void layOut() {
            for (int n = 1; n <= mStack.workspaceCount(); n++) {
                if (mKnownWorkspaces.add(mStack.workspace(n).uid())) mStack.setFitPanes(n, mFits);
            }
            Map<TilingWorkspace, Windows.State> next = new IdentityHashMap<>();
            for (int n = 1; n <= mStack.workspaceCount(); n++) {
                Windows.State state = PaneDrop.windowsOf(mStack.workspace(n), mBook, mMetrics);
                next.put(mStack.workspace(n), state);
                if (state.focused != Windows.NONE) mUsedLast.put(mStack.workspace(n), state.focused);
            }
            mBook.clear();
            mBook.putAll(next);
        }

        /** A copy of {@code TilingDesktop#heirOf}, which is private and needs the whole desktop. */
        private long heirOf(long id, boolean withTabs) {
            Place place = mStack.placeOf(id);
            TilingPane pane = mStack.pane(id);
            if (place == null || place.isHome() || pane == null || pane.isMinimised()) return TilingStack.NO_PANE;
            TilingWorkspace workspace = mStack.workspace(place.workspaceNumber());
            Windows.State state = PaneDrop.windowsOf(workspace, mBook, mMetrics);
            long heir;
            if (pane.isFloat()) {
                if (showsAFloatBut(workspace, id)) return TilingStack.NO_PANE;
                heir = state.front(mMetrics);
            } else {
                TileGroup group = groupOf(workspace, id);
                if (group == null || !withTabs && sharesATab(group)) return TilingStack.NO_PANE;
                heir = Windows.landingAfterClose(state, id);
            }
            return heir == Windows.NONE ? TilingStack.NO_PANE : heir;
        }

        private boolean showsAFloatBut(TilingWorkspace workspace, long id) {
            for (TilingPane each : workspace.floats()) if (each.id() != id && !each.isMinimised()) return true;
            return false;
        }

        @Nullable
        private TileGroup groupOf(TilingWorkspace workspace, long id) {
            int index = PaneDrop.groupIndexOf(workspace, id);
            return index < 0 ? null : workspace.groups().get(index);
        }

        private boolean sharesATab(TileGroup group) {
            return group.mode() == TileGroup.Mode.TABS && group.panes().size() > 1;
        }

        /** The room a page shows its panes in, {@code share} of it left by the keyboard. */
        private ShownLayout.Room room(KeyboardFold.Mode mode, float share) {
            KeyboardFold.Reserve capsules = mode == KeyboardFold.Mode.FOLD
                ? new KeyboardFold.Reserve(0f, 0f, Math.round(30 * mDensity)) : KeyboardFold.Reserve.NONE;
            float height = mMetrics.height;
            return new ShownLayout.Room(mode, mWidth, mWidth, height, share >= 1f ? height : Math.round(height * share),
                mGap, mDensity, false, mWidth + mBleed[0] + mBleed[2], height + mBleed[1] + mBleed[3], capsules, 0f)
                .withSides(mMetrics.sideLeft, mMetrics.sideRight);
        }

        // ---- the steps -----------------------------------------------------------------------------

        void step() {
            List<Long> ids = ids();
            long id = any(ids);
            Step step = ids.size() < 2 ? Step.OPEN : MIX.get(mRandom.nextInt(MIX.size()));
            if (ids.size() > 9 && (step == Step.OPEN || step == Step.OPEN_AS_WINDOW)) step = Step.CLOSE;
            mDoing = step + " with pane " + id;
            switch (step) {
                case OPEN: did("open " + mStack.open(spec())); break;
                case OPEN_AS_WINDOW: did("open as a window " + mStack.openAsWindow(spec())); break;
                case CLOSE: leave("close", id, () -> mStack.close(id)); break;
                case MINIMISE: minimiseOrShow(id); break;
                case SEND: send(id, anyWorkspace()); break;
                case FLOAT: floatOrTile(id); break;
                case MAXIMISE: maximise(id); break;
                case FULL_SCREEN: fullScreen(id); break;
                case TAB: tab(id, any(ids)); break;
                case TAB_OR_NOT: did("tab or untab " + id + ok(mStack.toggleTab(id))); break;
                case FOCUS: did("focus " + id + ok(mStack.focusPane(id))); break;
                case GO: goTo(mRandom.nextInt(mStack.workspaceCount() + 1)); break;
                case DROP: drop(id); break;
                case DRAG_AN_EDGE: dragAnEdge(); break;
                case NUDGE: nudge(id); break;
                case SWAP: swap(id, any(ids)); break;
                case COME_AND_GO: floatComesAndGoes(id, any(ids)); break;
                case FIT_PANES: fitPanes(anyWorkspace(), mRandom.nextBoolean()); break;
                case AUTO_TILE: autoTile(anyWorkspace(), mRandom.nextBoolean()); break;
                case TURN: turn(); did("turn the phone"); break;
                case TURN_AND_BACK: turnThereAndBack(); break;
                case SEARCH: search(); break;
                case RESTART: restart(); break;
            }
            layOut();
            check();
        }

        private void did(String what) {
            mDone.add(what);
        }

        private String ok(boolean done) {
            return done ? "" : " (refused)";
        }

        private List<Long> ids() {
            List<Long> out = new ArrayList<>();
            for (int n = 1; n <= mStack.workspaceCount(); n++) {
                for (TilingPane pane : mStack.workspace(n).panes()) out.add(pane.id());
            }
            for (int page = 0; page < mStack.homePageCount(); page++) {
                for (TilingPane pane : mStack.homeFloats(page)) out.add(pane.id());
            }
            return out;
        }

        private long any(List<Long> ids) {
            return ids.isEmpty() ? TilingStack.NO_PANE : ids.get(mRandom.nextInt(ids.size()));
        }

        private int anyWorkspace() {
            return 1 + mRandom.nextInt(mStack.workspaceCount());
        }

        private PaneSpec spec() {
            return mRandom.nextInt(4) == 0 ? PaneSpec.linuxApp("app" + mRandom.nextInt(3), "App") : PaneSpec.shell("/home");
        }

        /** The Workspace pane {@code id} is on; null on Home. */
        @Nullable
        private TilingWorkspace workspaceOf(long id) {
            Place place = mStack.placeOf(id);
            return place == null || place.isHome() ? null : mStack.workspace(place.workspaceNumber());
        }

        private boolean inFocus(TilingWorkspace workspace, long id) {
            return workspace.focusedPane() != null && workspace.focusedPane().id() == id;
        }

        private void send(long id, int to) {
            leave("send to " + to + " pane", id, () -> mStack.movePane(id, Place.workspace(to)));
        }

        private void tab(long id, long target) {
            did("tab " + id + " with " + target + ok(mStack.joinTab(id, target, mRandom.nextBoolean())));
        }

        private void goTo(int number) {
            did("go to " + number + ok(mStack.goTo(number == 0 ? Place.home(0) : Place.workspace(number))));
        }

        private void fitPanes(int n, boolean on) {
            did("Fit panes " + (on ? "on" : "off") + " on " + n + ok(mStack.setFitPanes(n, on)));
        }

        private void autoTile(int n, boolean on) {
            did("Auto tile " + (on ? "on" : "off") + " on " + n + ok(mStack.setAutoTile(n, on)));
        }

        private void minimiseOrShow(long id) {
            if (mStack.pane(id).isMinimised()) did("show " + id + ok(mStack.focusPane(id)));
            else leave("minimise", id, () -> mStack.setMinimised(id, true));
        }

        /** As a pane's menu does it: the pane takes the focus first. */
        private void floatOrTile(long id) {
            mStack.focusPane(id);
            layOut();
            boolean floats = !mStack.pane(id).isFloat();
            did((floats ? "float " : "tile ") + id + ok(mStack.setFloat(id, floats)));
            layOut();
            if (mRandom.nextBoolean()) leave("close", id, () -> mStack.close(id));
        }

        private void maximise(long id) {
            boolean on = !mStack.pane(id).isMaximised();
            if (on) onAndOff("maximise", id, to -> mStack.setMaximised(id, to));
            did((on ? "maximise " : "unmaximise ") + id + ok(mStack.setMaximised(id, on)));
        }

        private void fullScreen(long id) {
            boolean on = !mStack.pane(id).isFullScreen();
            if (on) onAndOff("full screen", id, to -> mStack.setFullScreen(id, to));
            did((on ? "full screen " : "leave full screen ") + id + ok(mStack.setFullScreen(id, on)));
        }

        private void onAndOff(String what, long id, Switch set) {
            TilingWorkspace workspace = workspaceOf(id);
            if (workspace == null) return;
            did("focus " + id + ok(mStack.focusPane(id)));
            layOut();
            if (!inFocus(workspace, id)) return;
            String before = everyPane();
            if (!set.to(true)) return;
            layOut();
            set.to(false);
            layOut();
            did(what + " " + id + " and back");
            same(Rule.SAME_AFTER_ON_AND_OFF, before);
        }

        /** The pane in focus trades places, as the desktop's keys do it. */
        private void swap(long id, long other) {
            TilingWorkspace workspace = workspaceOf(id);
            if (workspace == null || workspace != workspaceOf(other)) return;
            mStack.focusPane(id);
            layOut();
            Windows.State before = mBook.get(workspace);
            Windows.State after = Windows.swap(before, PaneDrop.shownTabOf(mStack, id), PaneDrop.shownTabOf(mStack, other));
            mBook.put(workspace, after);
            did("swap " + id + " and " + other + ok(after != before));
        }

        /** Pane {@code id} gets the focus and moves, or not; then a new Float comes over it and goes. */
        private void floatComesAndGoes(long id, long other) {
            TilingWorkspace workspace = workspaceOf(id);
            if (workspace == null) return;
            did("focus " + id + ok(mStack.focusPane(id)));
            layOut();
            switch (mRandom.nextInt(3)) {
                case 0: swap(id, other); break;
                case 1: tab(id, other); break;
                default: break;
            }
            layOut();
            long over = mStack.openIn(mStack.placeOf(id), spec(), true);
            did("a Float " + over + " opens over " + id);
            layOut();
            leave("close", over, () -> mStack.close(over));
        }

        private void nudge(long id) {
            TilingWorkspace workspace = workspaceOf(id);
            if (workspace == null) return;
            boolean across = mRandom.nextBoolean();
            float by = (mRandom.nextBoolean() ? 24 : -24) * mDensity;
            Windows.State before = mBook.get(workspace);
            Windows.State after = Windows.nudge(before, id, across, by, mMetrics.withFits(workspace.fitPanes()));
            mBook.put(workspace, after);
            did((across ? "widen " : "heighten ") + id + " by " + Math.round(by) + ok(after != before));
        }

        private void dragAnEdge() {
            int n = anyWorkspace();
            // On to the next with panes side by side.
            for (int i = 0; i < mStack.workspaceCount() && Windows.tilesOf(mStack.workspace(n)).size() < 2; i++) {
                n = n % mStack.workspaceCount() + 1;
            }
            TilingWorkspace workspace = mStack.workspace(n);
            Windows.Metrics metrics = mMetrics.withFits(workspace.fitPanes());
            Windows.State state = mBook.get(workspace);
            List<Windows.Edge> edges = Windows.arrange(state, metrics).edges;
            if (edges.isEmpty()) return;
            int which = mRandom.nextInt(edges.size());
            float travel = (mRandom.nextFloat() * 2f - 1f) * mHeight; // up to the whole screen, past where the edge stops
            mBook.put(workspace, Windows.beginDrag(state, edges.get(which), travel > 0 ? 1 : -1, metrics).to(travel));
            did("drag edge " + which + " on " + n + " by " + Math.round(travel));
        }

        private void turn() {
            float width = mWidth, height = mHeight;
            mWidth = mTurnedWidth;
            mHeight = mTurnedHeight;
            mTurnedWidth = width;
            mTurnedHeight = height;
            mMetrics = metrics();
            layOut();
        }

        /** Turned back, the row may rest a window further on: it moves only as far as the focus needs (Windows#withFirst). */
        private void turnThereAndBack() {
            String before = everyPane(false);
            turn();
            did("turn the phone");
            check();
            turn();
            did("turn it back");
            String now = everyPane(false);
            must(Rule.SAME_AFTER_TURNING, before.equals(now), "stood " + before + "\n  stands " + now);
        }

        private void search() {
            String before = everyPane(), sides = everySide();
            mSearch = Math.round(48 * mDensity);
            mMetrics = metrics();
            layOut();
            did("open a search");
            must(Rule.SEARCH_MOVES_NOTHING, sides.equals(everySide()), "stood " + before + "\n  stands " + everyPane());
            check();
            mSearch = 0f;
            mMetrics = metrics();
            layOut();
            did("close it");
            same(Rule.SEARCH_MOVES_NOTHING, before);
        }

        private void restart() {
            // A drag can push the pane in focus out of sight; the start brings it back into view (Windows#sync).
            for (int n = 1; n <= mStack.workspaceCount(); n++) {
                Windows.State state = mBook.get(mStack.workspace(n));
                if (state.focused != Windows.NONE) mBook.put(mStack.workspace(n), Windows.focus(state, state.focused));
            }
            String before = everyPane();
            keepWindows(mStack);
            did("restart");
            mStack = copyOf(mStack);
            mStack.heir = this::heirOf;
            mBook.clear();
            mUsedLast.clear();
            layOut();
            same(Rule.SAME_AFTER_RESTART, before);
        }

        /** The windows as last laid out go to {@code stack}, this one or a copy, which saves them. */
        private void keepWindows(TilingStack stack) {
            for (int n = 1; n <= mStack.workspaceCount(); n++) {
                stack.setLayoutState(n, Windows.encode(mBook.get(mStack.workspace(n))));
            }
        }

        private TilingStack copyOf(TilingStack stack) {
            try {
                return TilingStack.fromJson(new JSONObject(stack.toJson().toString()));
            } catch (Exception e) {
                throw new IllegalStateException("the saved panes do not read back", e);
            }
        }

        /** Pane {@code id} leaves its place by {@code how}, and who has the focus then. */
        private void leave(String what, long id, Leaving how) {
            TilingWorkspace workspace = workspaceOf(id);
            TilingPane pane = mStack.pane(id);
            boolean floats = pane.isFloat();
            boolean hadFocus = workspace != null && !pane.isMinimised() && inFocus(workspace, id);
            Set<Long> beside = new HashSet<>(), inFront = new HashSet<>();
            if (hadFocus) {
                Windows.State state = mBook.get(workspace);
                TileGroup group = groupOf(workspace, id);
                // Minimised, a tab group goes whole.
                boolean tabsGoToo = what.equals("minimise") && group != null && sharesATab(group);
                int window = state.windowOf(PaneDrop.shownTabOf(mStack, id));
                if (window >= 0) beside.addAll(panesOf(state.windows.get(window)));
                beside.remove(id);
                if (tabsGoToo) for (TilingPane tab : group.panes()) beside.remove(tab.id());
                for (int w = state.first; w < Math.min(state.windows.size(), state.first + mMetrics.shown()); w++) {
                    inFront.addAll(panesOf(state.windows.get(w)));
                }
            }
            long under = floats && hadFocus ? frontFolded(workspace) : TilingStack.NO_PANE;
            boolean left = how.leaves();
            did(what + " " + id + ok(left));
            if (!hadFocus || !left || mStack.numberOfUid(workspace.uid()) < 1) return;
            long now = workspace.focusedPane() == null ? TilingStack.NO_PANE : workspace.focusedPane().id();
            if (!floats && !beside.isEmpty()) {
                must(Rule.HEIR_IN_ITS_WINDOW, beside.contains(now), "beside " + id + " stood " + beside + ", the focus went to " + now);
            } else if (floats && !inFront.isEmpty() && !showsAFloatBut(workspace, id)) {
                must(Rule.HEIR_UNDER_THE_FLOAT, inFront.contains(now), "under " + id + " stood " + inFront + ", the focus went to " + now);
                Long last = mUsedLast.get(workspace);
                if (last != null && inFront.contains(last))
                    must(Rule.HEIR_USED_LAST, now == last, "under " + id + " " + last + " was used last, the focus went to " + now);
                layOut();
                long front = frontFolded(workspace);
                if (under != TilingStack.NO_PANE) {
                    must(Rule.STAYS_IN_FRONT, front == under, "under " + id + " stood pane " + under + ", then pane " + front);
                }
            }
        }

        /** The pane {@code workspace} shows folded into tabs, none while one is full screen over them. */
        private long frontFolded(TilingWorkspace workspace) {
            if (mStack.fullScreenPane(mStack.numberOfUid(workspace.uid())) != null) return TilingStack.NO_PANE;
            List<LandingPlan.Frame> frames = LandingPlan.frames(mStack, mStack.numberOfUid(workspace.uid()), mBook, mMetrics,
                room(KeyboardFold.Mode.FOLD, 1f));
            return frames.size() == 1 ? frames.get(0).id : TilingStack.NO_PANE;
        }

        private Set<Long> panesOf(Windows.Window window) {
            Set<Long> out = new HashSet<>();
            for (long tile : window.panes()) for (TilingPane pane : PaneDrop.groupOf(mStack, tile)) out.add(pane.id());
            return out;
        }

        /** A pane carried to a random point of a Workspace, by its header or from Navigation, and let go. */
        private void drop(long id) {
            int level = anyWorkspace();
            Windows.Arranged laid = Windows.arrange(PaneDrop.windowsOf(mStack.workspace(level), mBook, mMetrics), mMetrics);
            List<NavigationDrop.Tile> tiles = new ArrayList<>();
            for (Windows.Placed p : laid.placed) {
                tiles.add(new NavigationDrop.Tile(p.id, p.window, p.left, p.top, p.right, p.bottom));
            }
            float[] view = {laid.scroll, 0f, laid.scroll + mWidth, mHeight};
            float reach = 28 * mDensity;
            float x = laid.scroll + mRandom.nextFloat() * mWidth, y = mRandom.nextFloat() * mHeight;
            NavigationDrop.Drop drop = mRandom.nextInt(6) == 0 ? NavigationDrop.pastEnd(tiles, id, true, reach, view)
                : NavigationDrop.at(tiles, id, x, y, reach, view);
            if (drop == null) return;
            boolean header = mRandom.nextInt(3) == 0;
            boolean whole = header && mRandom.nextBoolean();
            ShownLayout.Room room = room(mRandom.nextBoolean() ? KeyboardFold.Mode.FOLD : KeyboardFold.Mode.SHORTEN,
                mRandom.nextBoolean() ? 1f : 0.45f + mRandom.nextFloat() * 0.2f);
            long[] uids = new long[mStack.workspaceCount() + 1];
            for (int n = 1; n < uids.length; n++) uids[n] = mStack.workspace(n).uid();

            boolean floats = mStack.pane(id).isFloat();
            LandingPlan.Landing plan = LandingPlan.plan(mStack, mBook, mMetrics, room, id, header, whole, level, drop, -1);
            boolean changed = header ? PaneDrop.dropFromHeader(mStack, mBook, mMetrics, id, whole, level, drop, -1)
                : PaneDrop.dropPane(mStack, mBook, mMetrics, id, level, drop);
            if (changed && !header) mStack.focusPane(id);
            layOut();
            did("drop " + id + (whole ? " with its tabs" : "") + (header ? " by its header" : "") + " on " + level + ", "
                + drop.type + " " + drop.targetId + " " + drop.side + ok(changed));

            if (!changed || plan.home) {
                // For a Float the preview may go home though the drop changes something, but never says "no change" of it.
                must(Rule.LANDS_AS_SHOWN, changed ? floats && !plan.isNoChange() : plan.home, "the preview "
                    + (plan.home ? "went home" : "stood at " + text(plan.frame)) + ", the drop " + (changed ? "changed it" : "did nothing"));
                return;
            }
            int number = mStack.placeOf(id).workspaceNumber();
            boolean page = plan.page < 1 || plan.page >= uids.length || mStack.numberOfUid(uids[plan.page]) == plan.level;
            LandingPlan.Frame stands = null;
            for (LandingPlan.Frame each : LandingPlan.frames(mStack, plan.level, mBook, mMetrics, room)) {
                if (each.id == PaneDrop.shownTabOf(mStack, id)) stands = each;
            }
            must(Rule.LANDS_AS_SHOWN, number == plan.level && page && stands != null && near(stands.left, plan.frame.left)
                && near(stands.top, plan.frame.top) && near(stands.right, plan.frame.right) && near(stands.bottom, plan.frame.bottom),
                "the preview stood on " + plan.level + " at " + text(plan.frame) + ", the pane is on " + number + " at "
                    + (stands == null ? "no place" : text(stands)));
        }

        // ---- the rules -----------------------------------------------------------------------------

        private void must(Rule rule, boolean holds, String otherwise) {
            mAsked.merge(rule, 1, Integer::sum);
            if (!holds) broke(rule, otherwise);
        }

        void broke(Rule rule, String how) {
            Broken known = mBroken.get(rule);
            if (known != null && known.steps <= mDone.size()) return;
            mBroken.put(rule, new Broken(mDone.size(), "  " + how + "\n  seed " + mSeed + ", density " + mDensity + ", room "
                + Math.round(mWidth) + " x " + Math.round(mHeight) + (mMetrics.sideLeft > 0f ? ", camera at its left" : "")
                + ", terminals " + (mTerminalsFramed ? "framed" : "bare") + ", Linux apps " + (mAppsFramed ? "framed" : "bare")
                + (mAppWidth > 0f ? " and " + Math.round(mAppWidth) + " wide at least" : "") + (mOneApp ? ", one at a time" : "")
                + ", Fit panes " + (mFits ? "on" : "off")
                + "\n  steps: " + String.join("; ", mDone)));
        }

        private void same(Rule rule, String before) {
            String now = everyPane();
            must(rule, before.equals(now), "stood " + before + "\n  stands " + now);
        }

        private void check() {
            Set<Long> seen = new HashSet<>();
            for (long id : ids()) must(Rule.ONE_PLACE, seen.add(id), "pane " + id + " is there twice");
            checkOverview();
            for (int n = 1; n <= mStack.workspaceCount(); n++) {
                checkWindows(n);
                for (KeyboardFold.Mode mode : KeyboardFold.Mode.values()) {
                    checkFrames(n, mode, 1f);
                    checkFrames(n, mode, 0.55f);
                }
            }
        }

        /** Overview reads a copy of the stack with the windows as last laid out ({@code TilingDesktop#snapshot}). */
        private void checkOverview() {
            TilingStack copy = copyOf(mStack);
            keepWindows(copy);
            for (StackOverviewModel.Row row : StackOverviewModel.of(copy).rows()) {
                if (row.place.isHome()) continue;
                TilingWorkspace workspace = mStack.workspace(row.place.workspaceNumber());
                for (TilingPane pane : workspace.panes()) {
                    int on = 0;
                    for (StackOverviewModel.Card card : row.cards) if (card.holds(pane.id())) on++;
                    must(Rule.IN_OVERVIEW, on == 1, "on " + workspace.number() + " pane " + pane.id() + " is on " + on + " cards");
                }
                // A maximised pane fills the Workspace, and Overview shows its panes one by one.
                if (ShownLayout.maximisedOf(workspace) != TilingStack.NO_PANE) continue;
                List<Set<Long>> windows = new ArrayList<>(), cards = new ArrayList<>();
                for (Windows.Window window : mBook.get(workspace).windows) windows.add(panesOf(window));
                for (StackOverviewModel.Card card : row.cards) {
                    if (cards.size() == windows.size()) break;
                    Set<Long> holds = new HashSet<>();
                    for (TilingPane pane : workspace.panes()) if (card.holds(pane.id())) holds.add(pane.id());
                    cards.add(holds);
                }
                must(Rule.IN_OVERVIEW, windows.equals(cards),
                    "on " + workspace.number() + " the windows hold " + windows + ", the cards " + cards);
            }
        }

        private void checkWindows(int n) {
            TilingWorkspace workspace = mStack.workspace(n);
            Windows.State state = mBook.get(workspace);
            List<Long> tiles = new ArrayList<>(), held = new ArrayList<>();
            for (long[] tile : Windows.tilesOf(workspace)) tiles.add(tile[0]);
            boolean anyEmpty = false;
            for (Windows.Window window : state.windows) {
                anyEmpty |= window.size() == 0;
                for (long id : window.panes()) held.add(id);
            }
            Collections.sort(tiles);
            Collections.sort(held);
            must(Rule.WINDOWS_HOLD_THE_TILES, !anyEmpty && tiles.equals(held),
                "on " + n + " the tiles are " + tiles + ", the windows hold " + held + (anyEmpty ? " and one is empty" : ""));

            TilingPane focused = workspace.focusedPane();
            boolean anyShown = false;
            for (TilingPane pane : workspace.panes()) anyShown |= !pane.isMinimised();
            must(Rule.FOCUS_IS_SHOWN, focused == null ? !anyShown
                : workspace.panes().contains(focused) && (!anyShown || !focused.isMinimised()
                    && (focused.isFloat() || PaneDrop.shownTabOf(mStack, focused.id()) == focused.id())),
                "on " + n + " the focus is on " + (focused == null ? "nothing" : "pane " + focused.id()));
            for (TilingPane pane : workspace.panes()) {
                if (pane.isFullScreen()) {
                    must(Rule.FULL_SCREEN_IN_FOCUS, pane == focused && !pane.isMinimised(), "on " + n + " pane " + pane.id()
                        + (pane.isMinimised() ? " is minimised" : " has no focus"));
                }
                if (pane.isMaximised()) {
                    must(Rule.MAXIMISED_IS_A_TILE, !pane.isFloat() && !pane.isMinimised(), "on " + n + " pane " + pane.id());
                }
            }
            for (TileGroup group : workspace.groups()) {
                if (!sharesATab(group)) continue;
                int away = 0;
                for (TilingPane tab : group.panes()) if (tab.isMinimised()) away++;
                if (away > 0) must(Rule.TABS_GO_TOGETHER, away == group.panes().size(),
                    "on " + n + " " + away + " of the " + group.panes().size() + " tabs with pane " + group.active().id());
            }
            if (state.focused == Windows.NONE) return;
            int window = state.windowOf(state.focused);
            must(Rule.FOCUS_IN_VIEW, window >= state.first && window < state.first + mMetrics.shown(),
                "on " + n + " pane " + state.focused + " is in window " + window + ", the first in view is " + state.first);
        }

        /** Whether {@code window} wears no frame: alone on the screen, with one pane that wants none. */
        private boolean bare(Windows.Window window) {
            return mMetrics.shown() == 1 && window.size() == 1 && !framed(window.panes()[0]);
        }

        /** Workspace {@code n} as its page shows it, {@code share} of the room left by the keyboard. */
        private void checkFrames(int n, KeyboardFold.Mode mode, float share) {
            TilingWorkspace workspace = mStack.workspace(n);
            Windows.State state = mBook.get(workspace);
            ShownLayout.Room room = room(mode, share);
            List<LandingPlan.Frame> frames = LandingPlan.frames(mStack, n, mBook, mMetrics, room);
            String where = "on " + n + (mode == KeyboardFold.Mode.FOLD ? ", folded into tabs" : "")
                + (share < 1f ? ", keyboard up, " : ", ");
            for (int i = 0; i < frames.size(); i++) {
                LandingPlan.Frame p = frames.get(i);
                for (int j = 0; j < i; j++) {
                    LandingPlan.Frame q = frames.get(j);
                    must(Rule.NO_OVERLAP, Math.min(p.right, q.right) - Math.max(p.left, q.left) <= EPS
                        || Math.min(p.bottom, q.bottom) - Math.max(p.top, q.top) <= EPS, where + text(p) + " and " + text(q));
                }
            }
            if (mode == KeyboardFold.Mode.SHORTEN && share < 1f) {
                Set<Long> up = idsOf(frames), down = idsOf(LandingPlan.frames(mStack, n, mBook, mMetrics, room(mode, 1f)));
                must(Rule.NONE_VANISHES, up.equals(down), where + up + " show, with it down " + down);
            }
            // Full screen is a look of its own, past every edge of the room.
            if (mStack.fullScreenPane(n) != null) return;

            int tiles = Windows.tilesOf(workspace).size();
            boolean folds = mode == KeyboardFold.Mode.FOLD && tiles > 1;
            // One pane is never folded: under a Float in focus it stays as laid out (KeyboardFold#arrange).
            boolean staysPut = mode == KeyboardFold.Mode.FOLD && !folds && state.focused == Windows.NONE;
            if (folds) {
                must(Rule.ONE_WHEN_FOLDED, frames.size() == 1 && (state.focused == Windows.NONE || frames.get(0).id == state.focused),
                    where + "the focus is on " + state.focused + ", " + texts(frames));
            }
            for (LandingPlan.Frame p : frames) {
                if (staysPut) break;
                // Maximised, a pane wears its frame. Folded, each has the room to itself, whatever its window holds.
                boolean bare = ShownLayout.maximisedOf(workspace) != p.id
                    && (folds ? mMetrics.shown() == 1 && !framed(p.id) : bare(state.windows.get(state.windowOf(p.id))));
                float foot = share < 1f ? room.visibleBottom : mMetrics.height + (bare ? mBleed[3] : 0f);
                must(Rule.ABOVE_THE_KEYBOARD, p.bottom <= foot + EPS, where + text(p) + ", the room ends at " + foot);
                if (bare) must(Rule.BARE_REACHES_UP, near(p.top, -mBleed[1]), where + text(p) + ", the top is " + -mBleed[1]);
                else must(Rule.FRAMED_STAYS_IN, p.top >= -EPS, where + text(p));
            }

            ShownLayout.Shown shown = ShownLayout.of(workspace, state, TilingStack.NO_PANE, Float.NaN, mMetrics, room);
            for (ScrollingLayoutPolicy.Placement p : shown.layout.placements) {
                must(Rule.HAS_A_SIZE, p.right - p.left >= 1f && p.bottom - p.top >= 1f,
                    where + "pane " + p.paneId + " is " + (p.right - p.left) + " x " + (p.bottom - p.top));
            }
            if (shown.mode != ShownLayout.ROW || shown.edgeScaleY >= 1f) return;
            List<Windows.Box> laid = Windows.arrange(state, mMetrics).windows;
            for (int w = 0; w < shown.windows.size(); w++) {
                Windows.Box box = shown.windows.get(w);
                must(Rule.WINDOW_BOX, near(box.stop, laid.get(w).stop) && near(box.bottom, room.visibleBottom)
                    && (!bare(state.windows.get(w)) || near(box.top, -mBleed[1])), where + "window " + w + " goes from " + box.top + " to "
                    + box.bottom + " and stops at " + box.stop + "; laid out it stops at " + laid.get(w).stop);
            }
        }

        private Set<Long> idsOf(List<LandingPlan.Frame> frames) {
            Set<Long> out = new HashSet<>();
            for (LandingPlan.Frame p : frames) out.add(p.id);
            return out;
        }

        private boolean near(float a, float b) {
            return Math.abs(a - b) <= EPS;
        }

        private String everyPane() {
            return everyPane(true);
        }

        /**
         * Every Workspace's panes as they stand in its row with the keyboard down, and where the row {@code rests}. A
         * maximised one stands wherever the row rests, so without that it is told from there.
         */
        private String everyPane(boolean rests) {
            StringBuilder out = new StringBuilder();
            for (int n = 1; n <= mStack.workspaceCount(); n++) {
                TilingWorkspace workspace = mStack.workspace(n);
                float rest = Windows.arrange(mBook.get(workspace), mMetrics).scroll;
                boolean over = mStack.fullScreenPane(n) == null && ShownLayout.maximisedOf(workspace) != TilingStack.NO_PANE;
                out.append(n == 1 ? "" : " | ").append(n).append(rests ? " resting at " + Math.round(rest) : "").append(": ");
                for (LandingPlan.Frame p : LandingPlan.frames(mStack, n, mBook, mMetrics, room(KeyboardFold.Mode.SHORTEN, 1f))) {
                    out.append(!rests && over ? "maximised, " + text(p, rest) : text(p, 0f)).append(' ');
                }
            }
            return out.toString();
        }

        /** Every Workspace's panes as laid out, each from its left to its right side. */
        private String everySide() {
            StringBuilder out = new StringBuilder();
            for (int n = 1; n <= mStack.workspaceCount(); n++) {
                for (Windows.Placed p : Windows.arrange(mBook.get(mStack.workspace(n)), mMetrics).placed) {
                    out.append(n).append(' ').append(p.id).append(' ').append(Math.round(p.left)).append(' ')
                        .append(Math.round(p.right)).append('\n');
                }
            }
            return out.toString();
        }

        private String texts(List<LandingPlan.Frame> frames) {
            StringBuilder out = new StringBuilder();
            for (LandingPlan.Frame p : frames) out.append(out.length() == 0 ? "" : " ").append(text(p));
            return out.toString();
        }

        private String text(@NonNull LandingPlan.Frame p) {
            return text(p, 0f);
        }

        /** {@code p} with its sides counted from {@code from}. */
        private String text(@NonNull LandingPlan.Frame p, float from) {
            return "pane " + p.id + " [" + Math.round(p.left - from) + "," + Math.round(p.top) + " "
                + Math.round(p.right - from) + "," + Math.round(p.bottom) + "]";
        }
    }

    private interface Switch {
        /** Turns it on or off; false when it was refused. */
        boolean to(boolean on);
    }

    private interface Leaving {
        /** False when it was refused. */
        boolean leaves();
    }
}
