package com.termux.app.terminal.keybind;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.view.ViewGroup;
import android.view.View;
import android.widget.FrameLayout;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.core.app.ApplicationProvider;

import com.termux.app.leader.Leader;
import com.termux.app.leader.LeaderChord;
import com.termux.app.terminal.TerminalBindingConfigTesting;
import com.termux.app.terminal.TerminalKeyBindingResolver;
import com.termux.launcherctl.LauncherToolRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The Terl key's hint card (ADR 0042): what it lists comes from the live binding table (Terl's
 * defaults with the user's rebinds), grouped, and when it shows follows the held leader.
 */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class TerlHintCardTest {

    private static final LauncherToolRegistry.ActionContext CONTEXT =
        new LauncherToolRegistry.ActionContext() {
            @Override public boolean isSplitPanesEnabled() { return true; }
            @Override public boolean hasCurrentSession() { return true; }
            @Override public boolean hasSelectedText() { return false; }
        };

    private static final KeybindHintModel.Labels LABELS = (tool, label) ->
        label != null ? label : tool;

    @Before public void setUp() { TerminalBindingConfigTesting.reset(); }
    @After public void tearDown() { TerminalBindingConfigTesting.reset(); }

    /** The live resolver under Terl with {@code file} as the user's bindings (null for none). */
    private static KeybindHintPresenter.Hints terl(@Nullable String file) {
        TerminalKeyBindingResolver.getInstance();
        if (file != null) TerminalBindingConfigTesting.install(file);
        TerminalKeyBindingResolver.setLeader(Leader.TERL_KEY, true);
        return new KeybindHintPresenter.Hints() {
            @NonNull @Override
            public Map<String, TerminalKeyBindingResolver.Hint> hintsForPrefix(@NonNull String prefix) {
                return TerminalKeyBindingResolver.getInstance().hintsForPrefix(prefix, CONTEXT);
            }

            @NonNull @Override public Leader leader() {
                return TerminalKeyBindingResolver.getInstance().leader();
            }
        };
    }

    private static List<TerlHintCard.Section> card(KeybindHintPresenter.Hints hints) {
        return TerlHintCard.build(
            hints.hintsForPrefix(TerminalKeyBindingResolver.LEADER_HINT_PREFIX),
            hints.hintsForPrefix(TerminalKeyBindingResolver.LEADER_HINT_PREFIX + "shift+"), LABELS);
    }

    @Nullable
    private static TerlHintCard.Row row(List<TerlHintCard.Section> card, TerlHintCard.Family family) {
        for (TerlHintCard.Section section : card)
            for (TerlHintCard.Row row : section.rows) if (row.family == family) return row;
        return null;
    }

    // ------------------------------------------------------------------ what it lists

    @Test
    public void theDefaultsAreGroupedByIntent() {
        List<TerlHintCard.Section> card = card(terl(null));
        List<TerlHintCard.Group> groups = new ArrayList<>();
        for (TerlHintCard.Section section : card) groups.add(section.group);
        // Round 3: every binding, by intent.
        assertEquals(java.util.Arrays.asList(TerlHintCard.Group.OPEN_CLOSE, TerlHintCard.Group.FOCUS,
            TerlHintCard.Group.MOVE, TerlHintCard.Group.RESIZE_SPLIT, TerlHintCard.Group.WORKSPACES,
            TerlHintCard.Group.LAYOUT, TerlHintCard.Group.TOOLS), groups);

        assertEquals("↵", row(card, TerlHintCard.Family.NEW_PANE).capsText());
        assertEquals("⇧ ↵", row(card, TerlHintCard.Family.NEW_WINDOW).capsText());
        assertEquals("W", row(card, TerlHintCard.Family.CLOSE).capsText());
        assertEquals("O", row(card, TerlHintCard.Family.POP_OUT).capsText());
        assertEquals("← ↑ ↓ →", row(card, TerlHintCard.Family.FOCUS).capsText());
        assertEquals("Home End", row(card, TerlHintCard.Family.FOCUS_ENDS).capsText());
        assertEquals("[ ]", row(card, TerlHintCard.Family.WINDOW_STEP).capsText());
        assertEquals("⇧ ← ↑ ↓ →", row(card, TerlHintCard.Family.MOVE).capsText());
        assertEquals("J", row(card, TerlHintCard.Family.SPLIT).capsText());
        assertEquals("⇧ J", row(card, TerlHintCard.Family.SPLIT_OTHER).capsText());
        assertEquals("R", row(card, TerlHintCard.Family.SIZE_NEXT).capsText());
        assertEquals("⇧ R", row(card, TerlHintCard.Family.SIZE_PREVIOUS).capsText());
        assertEquals("- =", row(card, TerlHintCard.Family.WIDTH).capsText());
        assertEquals("⇧ - =", row(card, TerlHintCard.Family.HEIGHT).capsText());
        assertEquals("⇧ F", row(card, TerlHintCard.Family.MAXIMISE).capsText());
        // ADR 0050: leader+N Workspace N, leader+Shift+N sends there; pane N has no default chord.
        assertEquals("1 2 3 …0", row(card, TerlHintCard.Family.GO).capsText());
        assertEquals("⇧ 1 2 3 …0", row(card, TerlHintCard.Family.SEND).capsText());
        assertNull("pane.go.N has no hint row", TerlHintCard.familyOf("pane.go.3"));
        assertEquals("PgUp PgDn", row(card, TerlHintCard.Family.WORKSPACE_STEP).capsText());
        assertEquals("V", row(card, TerlHintCard.Family.FLOAT).capsText());
        assertEquals("F", row(card, TerlHintCard.Family.FULL_SCREEN).capsText());
        assertEquals("G", row(card, TerlHintCard.Family.TAB).capsText());
        assertEquals("T", row(card, TerlHintCard.Family.AUTO_TILE).capsText());
        assertEquals("Tab", row(card, TerlHintCard.Family.OVERVIEW).capsText());
        assertEquals("Space", row(card, TerlHintCard.Family.SEARCH).capsText());
        assertEquals(",", row(card, TerlHintCard.Family.EDIT_MODE).capsText());
        // Each cap fires its own chord; ⇧ and the elided run fire nothing.
        TerlHintCard.Row move = row(card, TerlHintCard.Family.MOVE);
        assertNull(move.caps.get(0).chord);
        assertEquals("shift+left", move.caps.get(1).chord);
        assertNull(row(card, TerlHintCard.Family.GO).caps.get(3).chord);
    }

    @Test
    public void aRebindShowsWhereTheActionNowIs() {
        // The user moved Close to X and bound G (now Tab group's default) to an app: the card
        // follows the table, and the user's own binding wins over the new default.
        List<TerlHintCard.Section> card = card(terl(
            "unmap ctrl+alt+w\nmap ctrl+alt+x window.close\n"
                + "map --label Browser ctrl+alt+g app.launch com.example\n"));
        assertEquals("X", row(card, TerlHintCard.Family.CLOSE).capsText());
        assertNull("Tab group lost G to the user's binding", row(card, TerlHintCard.Family.TAB));
        TerlHintCard.Row app = null;
        for (TerlHintCard.Section section : card)
            for (TerlHintCard.Row row : section.rows) if ("Browser".equals(row.label)) app = row;
        assertNotNull(app);
        assertEquals(TerlHintCard.Group.TOOLS, app.group);
        assertEquals("G", app.capsText());
    }

    @Test
    public void aStoredLineWithAnOldIdShowsAsItsSuccessorsRow() {
        List<TerlHintCard.Section> card = card(terl("map ctrl+alt+k window.split\n"));
        assertEquals("J K", row(card, TerlHintCard.Family.SPLIT).capsText());
        assertEquals(TerlHintCard.Family.WIDTH, TerlHintCard.familyOf("window.wider"));
    }

    @Test
    public void aGapInTheWorkspacesShowsEveryKeyItHolds() {
        // Workspace 5's key was taken off: the row must not read as 1 2 3 …0.
        List<TerlHintCard.Section> card = card(terl("unmap ctrl+alt+5\n"));
        assertEquals("1 2 3 4 6 7 8 9 0", row(card, TerlHintCard.Family.GO).capsText());
        assertEquals("⇧ 1 2 3 …0", row(card, TerlHintCard.Family.SEND).capsText());
    }

    @Test
    public void theFallbackFillFollowsTheInk() {
        int pale = 0xFFF0F0F0;
        int dark = 0xFF202020;
        assertTrue("pale ink stands on a dark fill",
            androidx.core.graphics.ColorUtils.calculateLuminance(TerlHintCardView.fallbackFill(pale)) < 0.2d);
        assertTrue("dark ink stands on a pale fill",
            androidx.core.graphics.ColorUtils.calculateLuminance(TerlHintCardView.fallbackFill(dark)) > 0.6d);
    }

    @Test
    public void aCardRaisedWithQuestionHasNoHoldAndResetTakesItDown() {
        FakeSurface surface = new FakeSurface();
        TerlHintCardPresenter presenter = new TerlHintCardPresenter(surface, new FakeClock(), terl(null), LABELS);
        presenter.toggle();
        assertTrue(surface.showing);
        // Nothing to let go: Back (the HINT_CARD overlay) resets it.
        presenter.reset();
        assertFalse(surface.showing);
    }

    @Test
    public void theHeaderNamesTheHeldLeader() {
        assertEquals("Terl", TerlHintCardPresenter.leaderName(
            TerlHintCardPresenter.Source.TERL_KEY, Leader.TERL_KEY));
        assertEquals("Ctrl+Alt", TerlHintCardPresenter.leaderName(
            TerlHintCardPresenter.Source.HARDWARE, Leader.TERL_KEY));
        assertEquals("Ctrl+Shift", TerlHintCardPresenter.leaderName(
            TerlHintCardPresenter.Source.HARDWARE,
            Leader.custom(LeaderChord.parse("ctrl+shift").chord)));
        assertEquals("Super", TerlHintCardPresenter.leaderName(
            TerlHintCardPresenter.Source.SUPER, Leader.TERL_KEY));
    }

    // ------------------------------------------------------------------ when it shows

    private static final class FakeSurface implements TerlHintCardPresenter.Surface {
        String header;
        List<TerlHintCard.Section> sections;
        boolean showing;

        @Override public void show(@NonNull String leaderName, @NonNull List<TerlHintCard.Section> s) {
            header = leaderName;
            sections = s;
            showing = true;
        }

        @Override public void hide() { showing = false; }

        @Override public boolean isShowing() { return showing; }
    }

    private static final class FakeClock implements KeybindHintPresenter.Scheduler {
        final List<Runnable> pending = new ArrayList<>();

        @Override public void postDelayed(@NonNull Runnable runnable, long delayMs) {
            pending.add(runnable);
        }

        @Override public void remove(@NonNull Runnable runnable) {
            pending.remove(runnable);
        }

        void elapse() {
            List<Runnable> due = new ArrayList<>(pending);
            pending.clear();
            for (Runnable runnable : due) runnable.run();
        }
    }

    @Test
    public void theTerlKeyHeldShowsAtOnceAndLettingGoTakesItDown() {
        FakeSurface surface = new FakeSurface();
        TerlHintCardPresenter presenter = new TerlHintCardPresenter(surface, new FakeClock(),
            terl(null), LABELS);
        presenter.setTerlKeyHeld(true);
        assertTrue(surface.showing);
        assertEquals("Terl", surface.header);
        assertEquals(TerlHintCard.Group.OPEN_CLOSE, surface.sections.get(0).group);
        presenter.setTerlKeyHeld(false);
        assertFalse(surface.showing);
    }

    @Test
    public void aChordFiredWhileItShowsClosesItForTheRestOfTheHold() {
        FakeSurface surface = new FakeSurface();
        FakeClock clock = new FakeClock();
        TerlHintCardPresenter presenter = new TerlHintCardPresenter(surface, clock, terl(null), LABELS);
        presenter.setHardwareLeaderHeld(true);
        assertFalse("a quick chord never flashes it", surface.showing);
        clock.elapse();
        assertTrue(surface.showing);
        assertEquals("Ctrl+Alt", surface.header);
        presenter.onConsumed();
        assertFalse(surface.showing);
        presenter.setTerlKeyHeld(true);
        assertFalse("spent until every leader is let go", surface.showing);
        presenter.setTerlKeyHeld(false);
        presenter.setHardwareLeaderHeld(false);
        presenter.setHardwareLeaderHeld(true);
        clock.elapse();
        assertTrue(surface.showing);
    }

    @Test
    public void onScreenCtrlAltShowsAfterTheDelayAndEndsWhenEitherIsLetGo() {
        FakeSurface surface = new FakeSurface();
        FakeClock clock = new FakeClock();
        TerlHintCardPresenter presenter = new TerlHintCardPresenter(surface, clock, terl(null), LABELS);
        presenter.setOnScreenCtrlAltHeld(true);
        assertFalse(surface.showing);
        clock.elapse();
        assertTrue(surface.showing);
        assertEquals("Ctrl+Alt", surface.header);
        presenter.setOnScreenCtrlAltHeld(false);
        assertFalse(surface.showing);
    }

    @Test
    public void onScreenCtrlAltLetGoBeforeTheDelayNeverShowsIt() {
        FakeSurface surface = new FakeSurface();
        FakeClock clock = new FakeClock();
        TerlHintCardPresenter presenter = new TerlHintCardPresenter(surface, clock, terl(null), LABELS);
        presenter.setOnScreenCtrlAltHeld(true);
        presenter.setOnScreenCtrlAltHeld(false);
        clock.elapse();
        assertFalse(surface.showing);
        assertTrue(clock.pending.isEmpty());
    }

    @Test
    public void onScreenCtrlAltChordClosesItAndTheLatchClearingReArmsIt() {
        FakeSurface surface = new FakeSurface();
        FakeClock clock = new FakeClock();
        TerlHintCardPresenter presenter = new TerlHintCardPresenter(surface, clock, terl(null), LABELS);
        presenter.setOnScreenCtrlAltHeld(true);
        clock.elapse();
        presenter.onConsumed();
        assertFalse(surface.showing);
        presenter.setOnScreenCtrlAltHeld(true);
        clock.elapse();
        assertFalse("spent while held", surface.showing);
        presenter.setOnScreenCtrlAltHeld(false);
        presenter.setOnScreenCtrlAltHeld(true);
        clock.elapse();
        assertTrue(surface.showing);
    }

    @Test
    public void onScreenAndHardwareCtrlAltStayUpUntilBothAreLetGo() {
        FakeSurface surface = new FakeSurface();
        FakeClock clock = new FakeClock();
        TerlHintCardPresenter presenter = new TerlHintCardPresenter(surface, clock, terl(null), LABELS);
        presenter.setHardwareLeaderHeld(true);
        presenter.setOnScreenCtrlAltHeld(true);
        clock.elapse();
        assertTrue(surface.showing);
        presenter.setOnScreenCtrlAltHeld(false);
        assertTrue(surface.showing);
        presenter.setHardwareLeaderHeld(false);
        assertFalse(surface.showing);
    }

    @Test
    public void aQuickChordBeforeTheHoldNeverShowsIt() {
        FakeSurface surface = new FakeSurface();
        FakeClock clock = new FakeClock();
        TerlHintCardPresenter presenter = new TerlHintCardPresenter(surface, clock, terl(null), LABELS);
        presenter.setHardwareLeaderHeld(true);
        presenter.onConsumed();
        clock.elapse();
        assertFalse(surface.showing);
    }

    @Test
    public void superHeldShowsItAndItsReleaseIsNoTap() {
        FakeSurface surface = new FakeSurface();
        FakeClock clock = new FakeClock();
        TerlHintCardPresenter presenter = new TerlHintCardPresenter(surface, clock, terl(null), LABELS);
        // A quick tap: no card, so the release is a tap (the search opens).
        presenter.setSuperHeld(true);
        assertFalse(presenter.setSuperHeld(false));
        assertFalse(surface.showing);
        assertTrue("the tap's show was cancelled", clock.pending.isEmpty());
        // Held: the card, and the release is no tap.
        presenter.setSuperHeld(true);
        assertTrue(presenter.isSuperHeld());
        clock.elapse();
        assertTrue(surface.showing);
        assertEquals("Super", surface.header);
        assertTrue(presenter.setSuperHeld(false));
        assertFalse(surface.showing);
    }

    // ------------------------------------------------------------------ on screen

    @Test
    public void theCardHangsFromTheTopFullWidthInColumnsAboveTheFloorAndATapFiresTheChord() {
        Application app = ApplicationProvider.getApplicationContext();
        FrameLayout sheets = new FrameLayout(app);
        sheets.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY));
        sheets.layout(0, 0, 1080, 2000);
        List<String> fired = new ArrayList<>();
        TerlHintCardView view = new TerlHintCardView(app, new TerlHintCardView.Host() {
            @Override public ViewGroup sheetsHost() { return sheets; }
            @Override public int floorPx(@NonNull ViewGroup host) { return 1400; }
            @Override public int topPx(@NonNull ViewGroup host) { return 60; }
            @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return null; }
            @Override public float cornerRadiusPx() { return 20f; }
            @Override public int ink() { return 0xFFFFFFFF; }
            @Override public boolean isReducedMotionEnabled() { return true; }
            @Override public void fire(@NonNull String chord) { fired.add(chord); }
        });
        TerlHintCardPresenter presenter = new TerlHintCardPresenter(view, new FakeClock(),
            terl(null), LABELS);
        presenter.setTerlKeyHeld(true);
        assertTrue(view.isShowing());
        assertEquals(sheets, view.getParent());
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) view.getLayoutParams();
        // Round 3: anchored to the top under the status bar, the width less a gap each side, never
        // reaching below the floor (the bar and the keyboard).
        float density = app.getResources().getDisplayMetrics().density;
        int gap = Math.round(6f * density);
        assertEquals(android.view.Gravity.TOP | android.view.Gravity.START, params.gravity);
        assertEquals(60 + gap, params.topMargin);
        assertEquals(gap, params.leftMargin);
        assertEquals(1080 - 2 * gap, params.width);
        view.measure(View.MeasureSpec.makeMeasureSpec(params.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.AT_MOST));
        assertTrue("above the floor", params.topMargin + view.getMeasuredHeight() <= 1400);
        assertEquals("as many columns as fit", view.columnsFor(params.width), view.columnCount());
        assertTrue(view.columnCount() >= 2 || 1080 / density < 2 * 240f + 24f);
        List<String> rows = view.rowTexts();
        assertEquals("TERL +", rows.get(0));
        assertTrue(rows.toString(), rows.contains("OPEN & CLOSE"));
        assertTrue(rows.toString(), rows.contains("RESIZE & SPLIT"));
        assertTrue(rows.toString(), rows.contains("J Split"));
        assertTrue(rows.toString(), rows.contains("↵ New pane"));
        assertTrue(rows.toString(), rows.contains("⇧ ↵ New window"));
        assertTrue(rows.toString(), rows.contains("⇧ ← ↑ ↓ → Move"));
        assertEquals("Enter, New pane", String.valueOf(view.capDescription("↵")));
        assertEquals("Left arrow, Focus", String.valueOf(view.capDescription("←")));
        assertEquals("⇧ says nothing of its own", null, view.capDescription("⇧"));
        assertEquals("W, Close", String.valueOf(view.capDescription("W")));
        assertEquals("Page up, Workspace above / below", String.valueOf(view.capDescription("PgUp")));
        assertTrue(view.tapCap("W"));
        assertEquals(java.util.Collections.singletonList("w"), fired);
        presenter.setTerlKeyHeld(false);
        assertFalse(view.isShowing());
        assertNull(view.getParent());
    }

    /**
     * Pong round 4 (a4-hint): in portrait, keyboard up, the card stood in one column, stopped at
     * "Next width" with no cue and ran into the bar. On pong's screen it now shows every binding in
     * two columns above the bar, nothing scrolled away.
     */
    @Test
    @Config(qualifiers = "w411dp-h918dp-port-420dpi")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void onPongInPortraitWithTheKeyboardUpEveryBindingShowsInTwoColumnsAboveTheBar() {
        Application app = ApplicationProvider.getApplicationContext();
        float density = app.getResources().getDisplayMetrics().density;
        // pong, a4-hint: the screen, the status bar's foot and the one-row bar's top on the keyboard.
        int barTop = 1530;
        TerlHintCardView view = cardOn(app, 1080, 2412, 110, barTop);
        TerlHintCardPresenter presenter = new TerlHintCardPresenter(view, new FakeClock(), terl(null), LABELS);
        presenter.setTerlKeyHeld(true);
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) view.getLayoutParams();
        view.measure(View.MeasureSpec.makeMeasureSpec(params.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2412, View.MeasureSpec.AT_MOST));

        assertEquals("two columns in portrait", 2, view.columnCount());
        assertFalse("nothing scrolled away", view.scrollsWithCue());
        int bottom = params.topMargin + view.getMeasuredHeight();
        assertTrue("clear of the bar: " + bottom, bottom <= barTop - Math.round(TerlHintCardView.FLOOR_GAP_DP * density));
        List<String> rows = view.rowTexts();
        for (TerlHintCard.Section section : card(terl(null))) {
            for (TerlHintCard.Row row : section.rows) {
                boolean shown = false;
                for (String text : rows) if (text.startsWith(row.capsText() + " ")) shown = true;
                assertTrue(row.capsText() + " shows: " + rows, shown);
            }
        }
    }

    /** With too little room even at the floor step the card scrolls, says so, and keeps off the bar. */
    @Test
    @Config(qualifiers = "w411dp-h918dp-port-420dpi")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void aCardThatStillDoesNotFitScrollsWithACueAndNeverReachesTheBar() {
        Application app = ApplicationProvider.getApplicationContext();
        float density = app.getResources().getDisplayMetrics().density;
        int barTop = 700;
        TerlHintCardView view = cardOn(app, 1080, 2412, 110, barTop);
        TerlHintCardPresenter presenter = new TerlHintCardPresenter(view, new FakeClock(), terl(null), LABELS);
        presenter.setTerlKeyHeld(true);
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) view.getLayoutParams();
        view.measure(View.MeasureSpec.makeMeasureSpec(params.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2412, View.MeasureSpec.AT_MOST));

        assertTrue("it scrolls, with its cue", view.scrollsWithCue());
        assertEquals("at the floor step", 0.8f, view.step(), 0f);
        assertTrue(params.topMargin + view.getMeasuredHeight()
            <= barTop - Math.round(TerlHintCardView.FLOOR_GAP_DP * density));
    }

    /**
     * Review of pong round 4: in landscape the bar is a rail down the right side, and the card,
     * the host's width less its gaps, ran over it. It stands beside the rail.
     */
    @Test
    @Config(qualifiers = "w918dp-h411dp-land-420dpi")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void inLandscapeTheCardStandsBesideTheRail() {
        Application app = ApplicationProvider.getApplicationContext();
        float density = app.getResources().getDisplayMetrics().density;
        int width = 2412;
        int height = 1080;
        int railLeft = width - 170;
        FrameLayout sheets = new FrameLayout(app);
        sheets.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        sheets.layout(0, 0, width, height);
        TerlHintCardView view = new TerlHintCardView(app, new TerlHintCardView.Host() {
            @Override public ViewGroup sheetsHost() { return sheets; }
            @Override public int floorPx(@NonNull ViewGroup host) { return height; }
            @Override public int topPx(@NonNull ViewGroup host) { return 0; }
            @NonNull @Override public int[] sideClearPx(@NonNull ViewGroup host) {
                return TerlHintCardFit.sideClearPx(host.getWidth(), railLeft, width);
            }
            @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return null; }
            @Override public float cornerRadiusPx() { return 20f; }
            @Override public int ink() { return 0xFFFFFFFF; }
            @Override public boolean isReducedMotionEnabled() { return true; }
            @Override public void fire(@NonNull String chord) { }
        });
        TerlHintCardPresenter presenter = new TerlHintCardPresenter(view, new FakeClock(), terl(null), LABELS);
        presenter.setTerlKeyHeld(true);
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) view.getLayoutParams();
        int gap = Math.round(6f * density);
        assertEquals(gap, params.leftMargin);
        assertTrue("clear of the rail: " + (params.leftMargin + params.width),
            params.leftMargin + params.width <= railLeft - gap);
        assertTrue("columns side by side in landscape", view.columnCount() >= 3);
    }

    @Test
    public void aCardCutOffOnItsWayOutDoesNotComeBack() {
        Application app = ApplicationProvider.getApplicationContext();
        android.app.Activity activity = org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get();
        FrameLayout sheets = new FrameLayout(activity);
        activity.setContentView(sheets, new ViewGroup.LayoutParams(1080, 2412));
        sheets.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2412, View.MeasureSpec.EXACTLY));
        sheets.layout(0, 0, 1080, 2412);
        TerlHintCardView view = new TerlHintCardView(app, new TerlHintCardView.Host() {
            @Override public ViewGroup sheetsHost() { return sheets; }
            @Override public int floorPx(@NonNull ViewGroup host) { return 2000; }
            @Override public int topPx(@NonNull ViewGroup host) { return 110; }
            @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return null; }
            @Override public float cornerRadiusPx() { return 20f; }
            @Override public int ink() { return 0xFFFFFFFF; }
            @Override public boolean isReducedMotionEnabled() { return false; }
            @Override public void fire(@NonNull String chord) { }
        });
        TerlHintCardPresenter presenter = new TerlHintCardPresenter(view, new FakeClock(), terl(null), LABELS);
        presenter.setTerlKeyHeld(true);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertTrue(view.isShowing());
        // The chord runs and the card starts out; the action re-attaches the layer it stands in
        // before it is gone (a new pane does).
        presenter.onConsumed();
        ViewGroup content = (ViewGroup) sheets.getParent();
        content.removeView(sheets);
        content.addView(sheets);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertFalse("no hold owns a card: it is not on screen", view.isShowing());
        assertEquals(null, view.getParent());
        // The next hold shows it as new.
        presenter.setTerlKeyHeld(false);
        presenter.setTerlKeyHeld(true);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertTrue(view.isShowing());
        assertEquals(1f, view.getAlpha(), 0f);
    }

    @NonNull
    private static TerlHintCardView cardOn(@NonNull Application app, int width, int height, int top, int floor) {
        FrameLayout sheets = new FrameLayout(app);
        sheets.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        sheets.layout(0, 0, width, height);
        return new TerlHintCardView(app, new TerlHintCardView.Host() {
            @Override public ViewGroup sheetsHost() { return sheets; }
            @Override public int floorPx(@NonNull ViewGroup host) { return floor; }
            @Override public int topPx(@NonNull ViewGroup host) { return top; }
            @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return null; }
            @Override public float cornerRadiusPx() { return 20f; }
            @Override public int ink() { return 0xFFFFFFFF; }
            @Override public boolean isReducedMotionEnabled() { return true; }
            @Override public void fire(@NonNull String chord) { }
        });
    }
}
