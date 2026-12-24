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
 * The Trmx key's hint card (ADR 0042): what it lists comes from the live binding table (Trmx's
 * defaults with the user's rebinds), grouped, and when it shows follows the held leader.
 */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class TrmxHintCardTest {

    private static final LauncherToolRegistry.ActionContext CONTEXT =
        new LauncherToolRegistry.ActionContext() {
            @Override public boolean isSplitPanesEnabled() { return true; }
            @Override public boolean hasCurrentSession() { return true; }
            @Override public boolean hasSelectedText() { return false; }
        };

    private static final TrmxHintCard.Labels LABELS = (tool, label) ->
        label != null ? label : tool;

    @Before public void setUp() { TerminalBindingConfigTesting.reset(); }
    @After public void tearDown() { TerminalBindingConfigTesting.reset(); }

    /** The live resolver under Trmx with {@code file} as the user's bindings (null for none). */
    private static TrmxHintCardPresenter.Hints trmx(@Nullable String file) {
        TerminalKeyBindingResolver.getInstance();
        if (file != null) TerminalBindingConfigTesting.install(file);
        TerminalKeyBindingResolver.setLeader(Leader.TRMX_KEY);
        return new TrmxHintCardPresenter.Hints() {
            @NonNull @Override
            public Map<String, TerminalKeyBindingResolver.Hint> hintsForPrefix(@NonNull String prefix) {
                return TerminalKeyBindingResolver.getInstance().hintsForPrefix(prefix, CONTEXT);
            }

            @NonNull @Override public Leader leader() {
                return TerminalKeyBindingResolver.getInstance().leader();
            }
        };
    }

    private static List<TrmxHintCard.Section> card(TrmxHintCardPresenter.Hints hints) {
        return TrmxHintCard.build(
            hints.hintsForPrefix(TerminalKeyBindingResolver.LEADER_HINT_PREFIX),
            hints.hintsForPrefix(TerminalKeyBindingResolver.LEADER_HINT_PREFIX + "shift+"), LABELS);
    }

    @Nullable
    private static TrmxHintCard.Row row(List<TrmxHintCard.Section> card, TrmxHintCard.Family family) {
        for (TrmxHintCard.Section section : card)
            for (TrmxHintCard.Row row : section.rows) if (row.family == family) return row;
        return null;
    }

    // ------------------------------------------------------------------ what it lists

    @Test
    public void theDefaultsAreGroupedByIntent() {
        List<TrmxHintCard.Section> card = card(trmx(null));
        List<TrmxHintCard.Group> groups = new ArrayList<>();
        for (TrmxHintCard.Section section : card) groups.add(section.group);
        // Round 3: every binding, by intent.
        assertEquals(java.util.Arrays.asList(TrmxHintCard.Group.OPEN_CLOSE, TrmxHintCard.Group.FOCUS,
            TrmxHintCard.Group.MOVE, TrmxHintCard.Group.RESIZE_SPLIT, TrmxHintCard.Group.WORKSPACES,
            TrmxHintCard.Group.LAYOUT, TrmxHintCard.Group.TOOLS), groups);

        assertEquals("↵", row(card, TrmxHintCard.Family.NEW_PANE).capsText());
        assertEquals("⇧ ↵", row(card, TrmxHintCard.Family.NEW_WINDOW).capsText());
        assertEquals("W", row(card, TrmxHintCard.Family.CLOSE).capsText());
        assertEquals("O", row(card, TrmxHintCard.Family.POP_OUT).capsText());
        assertEquals("← ↑ ↓ →", row(card, TrmxHintCard.Family.FOCUS).capsText());
        assertEquals("Home End", row(card, TrmxHintCard.Family.FOCUS_ENDS).capsText());
        assertEquals("[ ]", row(card, TrmxHintCard.Family.WINDOW_STEP).capsText());
        assertEquals("⇧ ← ↑ ↓ →", row(card, TrmxHintCard.Family.MOVE).capsText());
        assertEquals("J", row(card, TrmxHintCard.Family.SPLIT).capsText());
        assertEquals("⇧ J", row(card, TrmxHintCard.Family.SPLIT_OTHER).capsText());
        assertEquals("R", row(card, TrmxHintCard.Family.SIZE_NEXT).capsText());
        assertEquals("⇧ R", row(card, TrmxHintCard.Family.SIZE_PREVIOUS).capsText());
        assertEquals("- =", row(card, TrmxHintCard.Family.WIDTH).capsText());
        assertEquals("⇧ - =", row(card, TrmxHintCard.Family.HEIGHT).capsText());
        assertEquals("⇧ F", row(card, TrmxHintCard.Family.MAXIMISE).capsText());
        // ADR 0050: leader+N Workspace N, leader+Shift+N sends there; pane N has no default chord.
        assertEquals("1 … 0", row(card, TrmxHintCard.Family.GO).capsText());
        assertEquals("⇧ 1 … 0", row(card, TrmxHintCard.Family.SEND).capsText());
        assertNull("pane.go.N has no hint row", TrmxHintCard.familyOf("pane.go.3"));
        assertEquals("PgUp PgDn", row(card, TrmxHintCard.Family.WORKSPACE_STEP).capsText());
        assertEquals("V", row(card, TrmxHintCard.Family.FLOAT).capsText());
        assertEquals("F", row(card, TrmxHintCard.Family.FULL_SCREEN).capsText());
        assertEquals("G", row(card, TrmxHintCard.Family.TAB).capsText());
        assertEquals("T", row(card, TrmxHintCard.Family.AUTO_TILE).capsText());
        assertEquals("Tab", row(card, TrmxHintCard.Family.OVERVIEW).capsText());
        assertEquals("Space", row(card, TrmxHintCard.Family.SEARCH).capsText());
        assertEquals(",", row(card, TrmxHintCard.Family.EDIT_MODE).capsText());
        // Each cap fires its own chord; ⇧ and the elided run fire nothing.
        TrmxHintCard.Row move = row(card, TrmxHintCard.Family.MOVE);
        assertNull(move.caps.get(0).chord);
        assertEquals("shift+left", move.caps.get(1).chord);
        assertNull(row(card, TrmxHintCard.Family.GO).caps.get(1).chord);
        assertEquals("0", row(card, TrmxHintCard.Family.GO).caps.get(2).chord);
    }

    @Test
    public void aRebindShowsWhereTheActionNowIs() {
        // The user moved Close to X and bound G (now Tab group's default) to an app: the card
        // follows the table, and the user's own binding wins over the new default.
        List<TrmxHintCard.Section> card = card(trmx(
            "unmap ctrl+alt+w\nmap ctrl+alt+x window.close\n"
                + "map --label Browser ctrl+alt+g app.launch com.example\n"));
        assertEquals("X", row(card, TrmxHintCard.Family.CLOSE).capsText());
        assertNull("Tab group lost G to the user's binding", row(card, TrmxHintCard.Family.TAB));
        TrmxHintCard.Row app = null;
        for (TrmxHintCard.Section section : card)
            for (TrmxHintCard.Row row : section.rows) if ("Browser".equals(row.label)) app = row;
        assertNotNull(app);
        assertEquals(TrmxHintCard.Group.TOOLS, app.group);
        assertEquals("G", app.capsText());
    }

    @Test
    public void aStoredLineWithAnOldIdShowsAsItsSuccessorsRow() {
        List<TrmxHintCard.Section> card = card(trmx("map ctrl+alt+k window.split\n"));
        assertEquals("J K", row(card, TrmxHintCard.Family.SPLIT).capsText());
        assertEquals(TrmxHintCard.Family.WIDTH, TrmxHintCard.familyOf("window.wider"));
    }

    @Test
    public void aGapInTheWorkspacesShowsEveryKeyItHolds() {
        // Workspace 5's key was taken off: the row must not read as 1 … 0.
        List<TrmxHintCard.Section> card = card(trmx("unmap ctrl+alt+5\n"));
        assertEquals("1 2 3 4 6 7 8 9 0", row(card, TrmxHintCard.Family.GO).capsText());
        assertEquals("⇧ 1 … 0", row(card, TrmxHintCard.Family.SEND).capsText());
    }

    @Test
    public void theFallbackFillFollowsTheInk() {
        int pale = 0xFFF0F0F0;
        int dark = 0xFF202020;
        assertTrue("pale ink stands on a dark fill",
            androidx.core.graphics.ColorUtils.calculateLuminance(TrmxHintCardView.fallbackFill(pale)) < 0.2d);
        assertTrue("dark ink stands on a pale fill",
            androidx.core.graphics.ColorUtils.calculateLuminance(TrmxHintCardView.fallbackFill(dark)) > 0.6d);
    }

    @Test
    public void aCardRaisedWithQuestionHasNoHoldAndResetTakesItDown() {
        FakeSurface surface = new FakeSurface();
        TrmxHintCardPresenter presenter = new TrmxHintCardPresenter(surface, new FakeClock(), trmx(null), LABELS);
        presenter.toggle();
        assertTrue(surface.showing);
        // Nothing to let go: Back (the HINT_CARD overlay) resets it.
        presenter.reset();
        assertFalse(surface.showing);
    }

    @Test
    public void theFootNamesTheHeldLeader() {
        assertEquals("Trmx", TrmxHintCardPresenter.leaderName(
            TrmxHintCardPresenter.Source.TRMX_KEY, Leader.TRMX_KEY));
        assertEquals("Ctrl+Alt", TrmxHintCardPresenter.leaderName(
            TrmxHintCardPresenter.Source.HARDWARE, Leader.TRMX_KEY));
        assertEquals("Ctrl+Shift", TrmxHintCardPresenter.leaderName(
            TrmxHintCardPresenter.Source.HARDWARE,
            Leader.custom(LeaderChord.parse("ctrl+shift").chord)));
        assertEquals("it waits for a second key", "Ctrl+B \u25b8", TrmxHintCardPresenter.leaderName(
            TrmxHintCardPresenter.Source.HARDWARE,
            Leader.custom(LeaderChord.parse("ctrl+b").chord)));
        assertEquals("Super", TrmxHintCardPresenter.leaderName(
            TrmxHintCardPresenter.Source.SUPER, Leader.TRMX_KEY));
    }

    // ------------------------------------------------------------------ when it shows

    private static final class FakeSurface implements TrmxHintCardPresenter.Surface {
        String header;
        List<TrmxHintCard.Section> sections;
        boolean showing;
        boolean shift;
        boolean more;
        String lit;

        @Override public void show(@NonNull String leaderName, @NonNull List<TrmxHintCard.Section> s,
                                   boolean shiftLayer, boolean hasMore) {
            header = leaderName;
            sections = s;
            shift = shiftLayer;
            more = hasMore;
            showing = true;
        }

        @Override public void light(@NonNull String chord) { lit = chord; }

        @Override public void hide() { showing = false; }

        @Override public boolean isShowing() { return showing; }
    }

    private static final class FakeClock implements TrmxHintCardPresenter.Scheduler {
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
    public void theTrmxKeyHeldShowsAtOnceAndLettingGoTakesItDown() {
        FakeSurface surface = new FakeSurface();
        TrmxHintCardPresenter presenter = new TrmxHintCardPresenter(surface, new FakeClock(),
            trmx(null), LABELS);
        presenter.setTrmxKeyHeld(true);
        assertTrue(surface.showing);
        assertEquals("Trmx", surface.header);
        assertEquals(TrmxHintCard.Group.OPEN_CLOSE, surface.sections.get(0).group);
        presenter.setTrmxKeyHeld(false);
        assertFalse(surface.showing);
    }

    @Test
    public void aChordFiredWhileItShowsClosesItForTheRestOfTheHold() {
        FakeSurface surface = new FakeSurface();
        FakeClock clock = new FakeClock();
        TrmxHintCardPresenter presenter = new TrmxHintCardPresenter(surface, clock, trmx(null), LABELS);
        presenter.setHardwareLeaderHeld(true);
        assertFalse("a quick chord never flashes it", surface.showing);
        clock.elapse();
        assertTrue(surface.showing);
        assertEquals("Ctrl+Alt", surface.header);
        presenter.onConsumed();
        assertFalse(surface.showing);
        presenter.setTrmxKeyHeld(true);
        assertFalse("spent until every leader is let go", surface.showing);
        presenter.setTrmxKeyHeld(false);
        presenter.setHardwareLeaderHeld(false);
        presenter.setHardwareLeaderHeld(true);
        clock.elapse();
        assertTrue(surface.showing);
    }

    @Test
    public void onScreenCtrlAltShowsAfterTheDelayAndEndsWhenEitherIsLetGo() {
        FakeSurface surface = new FakeSurface();
        FakeClock clock = new FakeClock();
        TrmxHintCardPresenter presenter = new TrmxHintCardPresenter(surface, clock, trmx(null), LABELS);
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
        TrmxHintCardPresenter presenter = new TrmxHintCardPresenter(surface, clock, trmx(null), LABELS);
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
        TrmxHintCardPresenter presenter = new TrmxHintCardPresenter(surface, clock, trmx(null), LABELS);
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
        TrmxHintCardPresenter presenter = new TrmxHintCardPresenter(surface, clock, trmx(null), LABELS);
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
        TrmxHintCardPresenter presenter = new TrmxHintCardPresenter(surface, clock, trmx(null), LABELS);
        presenter.setHardwareLeaderHeld(true);
        presenter.onConsumed();
        clock.elapse();
        assertFalse(surface.showing);
    }

    @Test
    public void superHeldShowsItAndItsReleaseIsNoTap() {
        FakeSurface surface = new FakeSurface();
        FakeClock clock = new FakeClock();
        TrmxHintCardPresenter presenter = new TrmxHintCardPresenter(surface, clock, trmx(null), LABELS);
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

    @Test
    public void shiftSwapsTheLayerWhileTheStripShows() {
        FakeSurface surface = new FakeSurface();
        TrmxHintCardPresenter presenter = new TrmxHintCardPresenter(surface, new FakeClock(), trmx(null), LABELS);
        presenter.setTrmxKeyHeld(true);
        assertFalse(surface.shift);
        assertTrue("Shift has more to show", surface.more);
        assertNotNull(row(surface.sections, TrmxHintCard.Family.NEW_PANE));
        assertNull("the shifted keys wait for Shift", row(surface.sections, TrmxHintCard.Family.NEW_WINDOW));

        presenter.setOnScreenShift(true);
        assertTrue(surface.shift);
        assertNull(row(surface.sections, TrmxHintCard.Family.NEW_PANE));
        assertEquals("⇧ ↵", row(surface.sections, TrmxHintCard.Family.NEW_WINDOW).capsText());
        // Either keyboard's Shift holds the layer.
        presenter.setHardwareShift(true);
        presenter.setOnScreenShift(false);
        assertTrue(surface.shift);
        presenter.setHardwareShift(false);
        assertFalse(surface.shift);
    }

    @Test
    public void shiftAloneRaisesNothingAndAHoldUnderShiftOpensOnItsLayer() {
        FakeSurface surface = new FakeSurface();
        TrmxHintCardPresenter presenter = new TrmxHintCardPresenter(surface, new FakeClock(), trmx(null), LABELS);
        presenter.setOnScreenShift(true);
        assertFalse(surface.showing);
        presenter.setTrmxKeyHeld(true);
        assertTrue(surface.showing);
        assertTrue(surface.shift);
        // A chord took it down: Shift let go does not bring it back.
        presenter.onConsumed();
        presenter.setOnScreenShift(false);
        assertFalse(surface.showing);
    }

    @Test
    public void aLatchedShiftOutlivesAReset() {
        // The launcher keyboard says Shift only when it changes: a reset (the shade, Back) must not
        // forget a latch, or the strip would name the plain keys while the chords arrive shifted.
        FakeSurface surface = new FakeSurface();
        TrmxHintCardPresenter presenter = new TrmxHintCardPresenter(surface, new FakeClock(), trmx(null), LABELS);
        presenter.setOnScreenShift(true);
        presenter.reset();
        presenter.setTrmxKeyHeld(true);
        assertTrue(surface.shift);
    }

    @Test
    public void aTableWithNothingUnderShiftKeepsThePlainLayer() {
        StringBuilder file = new StringBuilder();
        for (String key : new String[] {"enter", "left", "right", "up", "down", "f", "j", "r", "minus", "equals", "p",
            "1", "2", "3", "4", "5", "6", "7", "8", "9", "0"})
            file.append("unmap ctrl+alt+shift+").append(key).append('\n');
        FakeSurface surface = new FakeSurface();
        TrmxHintCardPresenter presenter = new TrmxHintCardPresenter(surface, new FakeClock(),
            trmx(file.toString()), LABELS);
        presenter.setOnScreenShift(true);
        presenter.setTrmxKeyHeld(true);
        assertTrue(surface.showing);
        assertFalse(surface.shift);
        assertFalse("nothing more under Shift", surface.more);
    }

    @Test
    public void aChordThatRunsLightsItsRowOnlyWhileTheStripShows() {
        FakeSurface surface = new FakeSurface();
        TrmxHintCardPresenter presenter = new TrmxHintCardPresenter(surface, new FakeClock(), trmx(null), LABELS);
        presenter.onFired("w");
        assertNull(surface.lit);
        presenter.setTrmxKeyHeld(true);
        presenter.onFired("w");
        assertEquals("w", surface.lit);
    }

    // ------------------------------------------------------------------ on screen

    private static TrmxHintCardView.Host host(FrameLayout sheets, int top, int floor, boolean reducedMotion,
                                             List<String> fired) {
        return new TrmxHintCardView.Host() {
            @Override public ViewGroup sheetsHost() { return sheets; }
            @Override public int floorPx(@NonNull ViewGroup host) { return floor; }
            @Override public int topPx(@NonNull ViewGroup host) { return top; }
            @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return null; }
            @Override public float cornerRadiusPx() { return 20f; }
            @Override public int ink() { return 0xFFFFFFFF; }
            @Override public boolean isReducedMotionEnabled() { return reducedMotion; }
            @Override public void fire(@NonNull String chord) { fired.add(chord); }
            // A wide pane in front: Split goes side by side.
            @Override public Boolean splitGoesBeside(boolean otherWay) { return !otherWay; }
        };
    }

    private static FrameLayout sheets(android.content.Context context, int width, int height) {
        FrameLayout sheets = new FrameLayout(context);
        sheets.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        sheets.layout(0, 0, width, height);
        return sheets;
    }

    /** The strip's top edge in its host, measured as the host would lay it out. */
    private static int topOf(TrmxHintCardView view, int hostHeight) {
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) view.getLayoutParams();
        view.measure(View.MeasureSpec.makeMeasureSpec(params.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(hostHeight, View.MeasureSpec.AT_MOST));
        return hostHeight - params.bottomMargin - view.getMeasuredHeight();
    }

    @Test
    public void theStripRestsOnTheFloorFullWidthOneLayerAtATimeAndATapFiresTheChord() {
        Application app = ApplicationProvider.getApplicationContext();
        FrameLayout sheets = sheets(app, 1080, 2000);
        List<String> fired = new ArrayList<>();
        TrmxHintCardView view = new TrmxHintCardView(app, host(sheets, 60, 1400, true, fired));
        TrmxHintCardPresenter presenter = new TrmxHintCardPresenter(view, new FakeClock(),
            trmx(null), LABELS);
        presenter.setTrmxKeyHeld(true);
        assertTrue(view.isShowing());
        assertEquals(sheets, view.getParent());
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) view.getLayoutParams();
        // Resting on the floor (the bar and the keyboard), the width less a gap each side, never
        // reaching above the status bar.
        float density = app.getResources().getDisplayMetrics().density;
        int gap = Math.round(6f * density);
        assertEquals(android.view.Gravity.BOTTOM | android.view.Gravity.START, params.gravity);
        assertEquals(2000 - 1400 + Math.round(TrmxHintCardView.FLOOR_GAP_DP * density), params.bottomMargin);
        assertEquals(gap, params.leftMargin);
        assertEquals(1080 - 2 * gap, params.width);
        assertTrue("under the status bar", topOf(view, 2000) >= 60);
        // One capsule a group; the plain layer has no Move.
        assertEquals(6, view.capsuleCount());
        assertEquals(java.util.Arrays.asList("OPEN", "FOCUS", "RESIZE", "WORKSPACES", "LAYOUT", "TOOLS"), view.titleTexts());
        assertEquals("Trmx · hold ⇧ for more", view.footText());
        List<String> rows = view.rowTexts();
        assertTrue(rows.toString(), rows.contains("J Split side by side"));
        assertTrue(rows.toString(), rows.contains("↵ New pane"));
        assertTrue(rows.toString(), rows.contains("1 … 0 Workspace"));
        assertFalse("the shifted keys wait for Shift: " + rows, rows.contains("⇧ ↵ New window"));
        assertEquals("Enter, New pane", String.valueOf(view.capDescription("↵")));
        assertEquals("Left arrow, Focus", String.valueOf(view.capDescription("←")));
        assertEquals("W, Close", String.valueOf(view.capDescription("W")));
        assertEquals("Page up, Up / down", String.valueOf(view.capDescription("PgUp")));
        assertTrue(view.tapCap("W"));
        assertEquals(java.util.Collections.singletonList("w"), fired);
        assertTrue("a one-key row is tappable on its words too", view.tapRowOf("W"));
        assertFalse("a row of several keys is not one key", view.tapRowOf("←"));
        assertEquals(java.util.Arrays.asList("w", "w"), fired);

        // Shift down: the other layer, its rows without a ⇧ each (the foot says it).
        presenter.setOnScreenShift(true);
        rows = view.rowTexts();
        assertEquals("Trmx + ⇧", view.footText());
        assertTrue(rows.toString(), rows.contains("↵ New window"));
        assertTrue(rows.toString(), rows.contains("← ↑ ↓ → Move"));
        assertFalse(rows.toString(), rows.contains("↵ New pane"));
        assertEquals("Shift Enter, New window", String.valueOf(view.capDescription("↵")));
        assertTrue(view.tapCap("↵"));
        assertEquals(java.util.Arrays.asList("w", "w", "shift+enter"), fired);

        presenter.setTrmxKeyHeld(false);
        assertFalse(view.isShowing());
        assertNull(view.getParent());
    }

    /**
     * On pong in portrait with the keyboard up the plain layer shows every binding, nothing
     * scrolled away, clear of the bar, each group on one line.
     */
    @Test
    @Config(qualifiers = "w411dp-h918dp-port-420dpi")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void onPongInPortraitWithTheKeyboardUpEveryBindingOfTheLayerShowsAboveTheBar() {
        Application app = ApplicationProvider.getApplicationContext();
        float density = app.getResources().getDisplayMetrics().density;
        // pong, a4-hint: the screen, the status bar's foot and the one-row bar's top on the keyboard.
        int barTop = 1530;
        TrmxHintCardView view = new TrmxHintCardView(app, host(sheets(app, 1080, 2412), 110, barTop, true,
            new ArrayList<>()));
        TrmxHintCardPresenter.Hints hints = trmx(null);
        TrmxHintCardPresenter presenter = new TrmxHintCardPresenter(view, new FakeClock(), hints, LABELS);
        presenter.setTrmxKeyHeld(true);
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) view.getLayoutParams();

        assertFalse("nothing scrolled away", view.scrollsWithCue());
        assertEquals("at the roomiest step", 1f, view.step(), 0f);
        assertEquals("clear of the bar", 2412 - barTop + Math.round(TrmxHintCardView.FLOOR_GAP_DP * density),
            params.bottomMargin);
        int height = 2412 - params.bottomMargin - topOf(view, 2412);
        assertTrue("a strip, not a card: " + height / density + "dp", height <= Math.round(260f * density));
        List<String> rows = view.rowTexts();
        for (TrmxHintCard.Section section : TrmxHintCard.build(
                hints.hintsForPrefix(TerminalKeyBindingResolver.LEADER_HINT_PREFIX),
                java.util.Collections.emptyMap(), LABELS)) {
            for (TrmxHintCard.Row row : section.rows) {
                boolean shown = false;
                for (String text : rows) if (text.startsWith(row.capsText() + " ")) shown = true;
                assertTrue(row.capsText() + " shows: " + rows, shown);
            }
        }
        // Every group keeps to one line beside its title, on both layers.
        assertEquals(0, view.wrappedCapsules());
        presenter.setOnScreenShift(true);
        topOf(view, 2412);
        assertEquals(0, view.wrappedCapsules());
    }

    /** With too little room even at the floor step the strip scrolls, says so, and keeps under the status bar. */
    @Test
    @Config(qualifiers = "w411dp-h918dp-port-420dpi")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void aStripThatStillDoesNotFitScrollsWithACueAndNeverLeavesItsRoom() {
        Application app = ApplicationProvider.getApplicationContext();
        int barTop = 400;
        TrmxHintCardView view = new TrmxHintCardView(app, host(sheets(app, 1080, 2412), 110, barTop, true,
            new ArrayList<>()));
        TrmxHintCardPresenter presenter = new TrmxHintCardPresenter(view, new FakeClock(), trmx(null), LABELS);
        presenter.setTrmxKeyHeld(true);

        assertTrue("it scrolls, with its cue", view.scrollsWithCue());
        assertEquals("at the floor step", 0.8f, view.step(), 0f);
        assertTrue(topOf(view, 2412) >= 110);
    }

    /**
     * Review of pong round 4: in landscape the bar is a rail down the right side, and the card,
     * the host's width less its gaps, ran over it. It stands beside the rail.
     */
    @Test
    @Config(qualifiers = "w918dp-h411dp-land-420dpi")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void inLandscapeTheStripStandsBesideTheRail() {
        Application app = ApplicationProvider.getApplicationContext();
        float density = app.getResources().getDisplayMetrics().density;
        int width = 2412;
        int height = 1080;
        int railLeft = width - 170;
        FrameLayout sheets = sheets(app, width, height);
        TrmxHintCardView view = new TrmxHintCardView(app, new TrmxHintCardView.Host() {
            @Override public ViewGroup sheetsHost() { return sheets; }
            @Override public int floorPx(@NonNull ViewGroup host) { return height; }
            @Override public int topPx(@NonNull ViewGroup host) { return 0; }
            @NonNull @Override public int[] sideClearPx(@NonNull ViewGroup host) {
                return TrmxHintCardFit.sideClearPx(host.getWidth(), railLeft, width);
            }
            @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return null; }
            @Override public float cornerRadiusPx() { return 20f; }
            @Override public int ink() { return 0xFFFFFFFF; }
            @Override public boolean isReducedMotionEnabled() { return true; }
            @Override public void fire(@NonNull String chord) { }
        });
        TrmxHintCardPresenter presenter = new TrmxHintCardPresenter(view, new FakeClock(), trmx(null), LABELS);
        presenter.setTrmxKeyHeld(true);
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) view.getLayoutParams();
        int gap = Math.round(6f * density);
        assertEquals(gap, params.leftMargin);
        assertTrue("clear of the rail: " + (params.leftMargin + params.width),
            params.leftMargin + params.width <= railLeft - gap);
        topOf(view, height);
        assertEquals("every group on one line in landscape", 0, view.wrappedCapsules());
    }

    @Test
    public void splitIsNamedByTheWayItWouldGoNow() {
        Application app = ApplicationProvider.getApplicationContext();
        FrameLayout sheets = sheets(app, 1080, 2000);
        Boolean[] beside = {null};
        TrmxHintCardView.Host plain = host(sheets, 60, 1400, true, new ArrayList<>());
        TrmxHintCardView view = new TrmxHintCardView(app, new TrmxHintCardView.Host() {
            @Override public ViewGroup sheetsHost() { return sheets; }
            @Override public int floorPx(@NonNull ViewGroup host) { return plain.floorPx(host); }
            @Override public int topPx(@NonNull ViewGroup host) { return plain.topPx(host); }
            @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return null; }
            @Override public float cornerRadiusPx() { return 20f; }
            @Override public int ink() { return 0xFFFFFFFF; }
            @Override public boolean isReducedMotionEnabled() { return true; }
            @Override public void fire(@NonNull String chord) { }
            @Override public Boolean splitGoesBeside(boolean otherWay) {
                return beside[0] == null ? null : beside[0] != otherWay;
            }
        });
        TrmxHintCardPresenter presenter = new TrmxHintCardPresenter(view, new FakeClock(), trmx(null), LABELS);
        presenter.setTrmxKeyHeld(true);
        assertTrue("unknown: the plain word", view.rowTexts().contains("J Split"));
        presenter.setTrmxKeyHeld(false);
        // A wide pane: J splits it side by side, Shift+J the other way.
        beside[0] = true;
        presenter.setTrmxKeyHeld(true);
        assertTrue(view.rowTexts().toString(), view.rowTexts().contains("J Split side by side"));
        presenter.setOnScreenShift(true);
        assertTrue(view.rowTexts().toString(), view.rowTexts().contains("J Split top / bottom"));
        presenter.setTrmxKeyHeld(false);
        presenter.setOnScreenShift(false);
        // A tall pane: the two swap.
        beside[0] = false;
        presenter.setTrmxKeyHeld(true);
        assertTrue(view.rowTexts().toString(), view.rowTexts().contains("J Split top / bottom"));
    }

    @Test
    public void theRowOfAChordThatRanLightsAndTheStripStillGoes() {
        Application app = ApplicationProvider.getApplicationContext();
        android.app.Activity activity = org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get();
        FrameLayout sheets = new FrameLayout(activity);
        activity.setContentView(sheets, new ViewGroup.LayoutParams(1080, 2412));
        sheets.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2412, View.MeasureSpec.EXACTLY));
        sheets.layout(0, 0, 1080, 2412);
        TrmxHintCardView view = new TrmxHintCardView(app, host(sheets, 110, 2000, false, new ArrayList<>()));
        TrmxHintCardPresenter presenter = new TrmxHintCardPresenter(view, new FakeClock(), trmx(null), LABELS);
        presenter.setTrmxKeyHeld(true);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertFalse(view.isLit("W"));
        presenter.onFired("w");
        presenter.onConsumed();
        assertTrue("Close lights", view.isLit("W"));
        assertFalse("only the chord that ran", view.isLit("O"));
        assertFalse("on its way out it is no card a hold owns", view.isShowing());
        org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS);
        assertNull("gone after the beat", view.getParent());
        // The next hold shows it with nothing lit.
        presenter.setTrmxKeyHeld(false);
        presenter.setTrmxKeyHeld(true);
        assertFalse(view.isLit("W"));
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
        TrmxHintCardView view = new TrmxHintCardView(app, new TrmxHintCardView.Host() {
            @Override public ViewGroup sheetsHost() { return sheets; }
            @Override public int floorPx(@NonNull ViewGroup host) { return 2000; }
            @Override public int topPx(@NonNull ViewGroup host) { return 110; }
            @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return null; }
            @Override public float cornerRadiusPx() { return 20f; }
            @Override public int ink() { return 0xFFFFFFFF; }
            @Override public boolean isReducedMotionEnabled() { return false; }
            @Override public void fire(@NonNull String chord) { }
        });
        TrmxHintCardPresenter presenter = new TrmxHintCardPresenter(view, new FakeClock(), trmx(null), LABELS);
        presenter.setTrmxKeyHeld(true);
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
        presenter.setTrmxKeyHeld(false);
        presenter.setTrmxKeyHeld(true);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertTrue(view.isShowing());
        assertEquals(1f, view.getAlpha(), 0f);
    }

}
