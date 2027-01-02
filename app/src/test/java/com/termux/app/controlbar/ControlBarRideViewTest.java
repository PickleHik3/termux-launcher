package com.termux.app.controlbar;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.app.Application;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.RelativeLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.place.KeyboardScene;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingPane;
import com.termux.app.tiling.desktop.TilingDesktop;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The bar rides the keyboard through real views (#427, terl-integration-1): laid out in a pages
 * host over the accessory stack, the bar's drawn bottom stands its margin above the keyboard's
 * drawn top at the keyboard's rest up, at its rest down, and on a frame between; a Workspace
 * terminal's keyboard folds it to one row. The bar does not stand a keyboard's height too high.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class ControlBarRideViewTest {

    private static final int W = 400;
    private static final int H = 800;
    private static final int KEYBOARD = 300;
    private static final int MARGIN = 8;
    /** What the stack keeps under the keyboard, whatever the bar's Margin. */
    private static final int KEYBOARD_GAP = 6;
    /** The keyboard's peek card under a Workspace's bar with nothing taller drawn there (mdpi, so dp is px). */
    private static final int BAND = (int) ControlBarLayout.KEYBOARD_PEEK_DP;
    /** The card's height with no navigation under it: its foot's room for the keyboard mark, and the band. */
    private static final int FOOT = KeyboardHandle.markFootPx(0, 1f);
    private static final int REST = FOOT + BAND;

    private final List<String> calls = new ArrayList<>();
    private final boolean frontTakesKeyboard = false;
    private List<TilingPane> panes = Collections.emptyList();
    private List<ControlBarFront.FoldTab> foldTabs = Collections.emptyList();
    private long focused = -1;
    private final com.termux.app.tiling.TilingStack stack = com.termux.app.tiling.TilingStack.empty(1);

    private RelativeLayout host;
    private FrameLayout accessory;
    private ControlBar bar;
    private ControlBarLayout layout;
    private boolean keyboardUp;
    /** Android's keyboard shows, or is on its way in. */
    private boolean phoneKeyboardUp;
    /** Home in front: its bar is two rows with the keyboard down. */
    private boolean homeFront;
    private int searchGrowth;
    private boolean searchCameOrWent;
    /** Global's Corners, px. */
    private float corner;
    /** The room Android's navigation keeps at the screen's bottom. */
    private int kept;
    /** Android's mandatory bottom gesture inset. */
    private int gesture;
    /** Room the stack keeps above what it draws. */
    private int emptyTop;
    /** The keyboard's glass top inside the stack, or -1 where none is drawn. */
    private int glassTop = -1;
    /** Whether the launcher keyboard can stand for a handle ({@link KeyboardHandle.Listener#applies}). */
    private boolean handleApplies = true;
    /** What the handle and the card asked of the keyboard. */
    private final List<KeyboardHandle.Swipe> swipes = new ArrayList<>();
    private int barMoves;
    private final List<Runnable> posted = new ArrayList<>();
    /** The keyboard's glass inside the stack, from its top, with the handle in it. */
    private View keyboardGlass;
    private KeyboardGrip grip;
    /** How often the card's glass was worn and let go. */
    private int glassWorn;
    private int glassLetGo;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        host = new RelativeLayout(activity);
        activity.setContentView(host);
        accessory = new FrameLayout(activity);
        accessory.setId(View.generateViewId());
        RelativeLayout.LayoutParams stackParams = new RelativeLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, KEYBOARD);
        stackParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        host.addView(accessory, stackParams);
        keyboardGlass = new View(activity);
        accessory.addView(keyboardGlass, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        grip = new KeyboardGrip(activity, KeyboardHandle.Listener.NONE);
        grip.attach(keyboardGlass);
        bar = new ControlBar(activity, new FakeHost(), new FakeDesktop());
        DockTestRows.installShipped(bar);
        bar.view().setId(View.generateViewId());
        layout = layoutOver(null);
        host.addView(bar.view(), host.indexOfChild(accessory), layout.firstParams());
        host.addView(bar.keyboardPeekView(), host.indexOfChild(accessory) + 1, layout.keyboardPeekParams());
        bar.pairKeyboardGrip(grip);
        bar.onFrontChanged();
        settle();
    }

    private ControlBarLayout layoutOver(View workspaces) {
        return new ControlBarLayout(bar, host, accessory, workspaces, new ControlBarLayout.Host() {
            @Override public int keptBottomPx() { return kept; }
            @NonNull @Override public KeyboardHandle.Navigation navigation() { return new KeyboardHandle.Navigation(gesture, 0); }
            // The in-app keyboard stays laid out while it is down.
            @Override public int keyboardDownLaidOutPx() { return KEYBOARD; }
            @Override public boolean launcherKeyboardShown() { return keyboardUp; }
            @Override public boolean phoneKeyboardShown() { return phoneKeyboardUp; }
            @Override public boolean terminalMode() { return false; }
            @NonNull @Override public ControlBarPlacement.RailSide railSide() { return ControlBarPlacement.RailSide.RIGHT; }
            @Override public int cutoutClearPx(int cutoutPx) { return 0; }
            @Override public int marginDp() { return MARGIN; }
            @Override public void pagesBesideBar(int leftPx, int rightPx, int assistantLeftPx, int assistantRightPx) { }
            // Later, as the launcher's handler runs it: after the frame that asked.
            @Override public void post(@NonNull Runnable work) { posted.add(work); }
            @NonNull @Override public ControlBarLayout.Stack stack() {
                return new ControlBarLayout.Stack() {
                    @Override public int emptyTopPx() { return emptyTop; }
                    @Override public int keyboardTopPx() { return glassTop; }
                    @Override public int keyboardGapPx() { return KEYBOARD_GAP; }
                };
            }
            @Override public void barMoved() { barMoves++; }
        });
    }

    private void settle() {
        host.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
        host.layout(0, 0, W, H);
        // As a pane's pass ends: the bar rides once the whole pass has landed.
        host.getViewTreeObserver().dispatchOnGlobalLayout();
    }

    /**
     * The stack drawn at keyboard reveal {@code reveal}: laid out, translated down by the down
     * share, and the bar told on that frame only (as the stack's writer tells it); what the ride
     * posted runs after the frame and the next layout pass follows, with no ride of its own.
     */
    private float drawStack(float reveal) {
        float ty = KeyboardScene.keyboardTranslationPx(reveal, KEYBOARD);
        accessory.setTranslationY(ty);
        layout.ride(ty);
        runPosted();
        settle();
        return ty;
    }

    private void runPosted() {
        while (!posted.isEmpty()) posted.remove(0).run();
    }

    /**
     * Office emulator, 12-25: the window is laid out for all of Android's keyboard before the first of
     * it shows, and the Dock jumped to its place over it and waited there while the keyboard slid up.
     */
    @Test public void androidsKeyboardCarriesTheDockUpFromWhereItStood() {
        accessory.setVisibility(View.GONE);
        // The host now ends on the keyboard's top, 300 px up; without it the Dock stood on the pill's band.
        int keyboard = 300;
        int pill = 24;
        settle();
        layout.ride(0f, 0f, keyboard - pill);
        float up = drawnBottom();
        for (int shown : new int[] {0, 10, pill, 100, 200, keyboard}) {
            float coming = keyboard - shown;
            layout.ride(coming, -coming, keyboard - pill);
            float below = drawnBottom() - up;
            assertEquals("on the keyboard, or the band while that is higher, at " + shown,
                keyboard - Math.max(shown, pill), below, 0.5f);
            assertTrue("a page laid out for the ride reaches the Dock at " + shown,
                layout.rideFloorAbovePx() <= layout.drawnTopAbovePx());
            settle();
            assertEquals("a layout on the way moves nothing", below, drawnBottom() - up, 0.5f);
        }
    }

    /** A full-screen window's handle was at its raised place before that keyboard showed, and fell on its edge as it went. */
    @Test public void androidsKeyboardCarriesTheFullScreenHandle() {
        accessory.setVisibility(View.GONE);
        // Nothing of the launcher's keyboard peeks here: the handle stands clear of the gesture alone.
        handleApplies = false;
        int pill = 24;
        gesture = 60;
        View handle = bar.handleView();
        host.addView(handle, layout.handleParams());
        handle.setVisibility(View.VISIBLE);
        int keyboard = 300;
        settle();
        layout.ride(0f, 0f, keyboard - pill);
        float up = handle.getBottom() + handle.getTranslationY();
        for (int shown : new int[] {0, 100, keyboard}) {
            float coming = keyboard - shown;
            layout.ride(coming, -coming, keyboard - pill);
            assertEquals("coming, with the keyboard at " + shown,
                coming, handle.getBottom() + handle.getTranslationY() - up, 1f);
        }
        // Going, the host reaches the screen's bottom from the first frame.
        layout.ride(0f, 0f, 0);
        float down = handle.getBottom() + handle.getTranslationY();
        for (int shown : new int[] {keyboard, 100, 0}) {
            layout.ride(0f, shown, 0);
            assertEquals("going, with the keyboard at " + shown,
                -shown, handle.getBottom() + handle.getTranslationY() - down, 1f);
        }
    }

    /** The same emulator: as that keyboard went, the Dock was at its rest at once, behind it. */
    @Test public void androidsKeyboardCarriesTheDockDown() {
        accessory.setVisibility(View.GONE);
        // The host is laid out to the screen's bottom from the first frame; the Dock rests REST above it.
        settle();
        layout.ride(0f, 0f, 0);
        float screen = drawnBottom() + REST;
        for (int shown : new int[] {300, 200, 100, 10, 0}) {
            layout.ride(0f, shown, 0);
            float stands = Math.max(shown, REST);
            assertEquals("on the keyboard at " + shown, stands, screen - drawnBottom(), 0.5f);
            settle();
            assertEquals("a layout on the way moves nothing", stands, screen - drawnBottom(), 0.5f);
        }
    }

    /**
     * Motion pass of 01-02: the row of apps was gone in one frame as Android's keyboard was called, and an empty Dock
     * shrank before any of the keyboard showed. It goes, and comes, with that keyboard.
     */
    @Test public void androidsKeyboardTakesTheDocksRowsEvenly() {
        accessory.setVisibility(View.GONE);
        int keyboard = 300;
        int take = keyboard - REST;
        phoneKeyboardUp = true;
        float up = restsAt(take);
        phoneKeyboardUp = false;
        float down = restsAt(0);
        assertTrue("fewer rows over the keyboard", up < down - 20f);
        phoneKeyboardUp = true;
        for (int shown : new int[] {0, REST, 100, 200, 290}) {
            layout.ride(keyboard - shown, shown - keyboard, take);
            assertEquals("coming, at " + shown, 1f, rowsLeft(up, down, take, shown), 0.01f);
            runPosted();
            settle();
            assertEquals("coming, laid out at " + shown, 1f, rowsLeft(up, down, take, shown), 0.01f);
        }
        assertEquals(up, restsAt(take), 0.5f);
        assertTrue(bar.typing());

        // Its own row of suggestions comes: the keyboard grows, and the Dock's rows stay as they are.
        layout.ride(40f, -40f, take + 40);
        assertEquals("a taller keyboard", up, bar.barView().outlineHeightPx(), 0.5f);
        layout.ride(0f, 0f, take);

        phoneKeyboardUp = false;
        for (int shown : new int[] {keyboard, 200, 100, REST}) {
            layout.ride(0f, shown, 0);
            runPosted();
            settle();
            assertEquals("going, at " + shown, 1f, rowsLeft(up, down, take, shown), 0.01f);
        }
        assertEquals(down, restsAt(0), 0.5f);
        assertFalse(bar.typing());
    }

    /** The Dock's height with Android's keyboard at rest, {@code take} of the host taken. */
    private float restsAt(int take) {
        layout.sync();
        settle();
        layout.ride(0f, 0f, take);
        runPosted();
        settle();
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        return bar.barView().outlineHeightPx();
    }

    /** How tall the Dock is drawn against how tall it should be with that much of Android's keyboard showing. */
    private float rowsLeft(float up, float down, int take, int shown) {
        float share = Math.max(0f, Math.min(1f, (shown - REST) / (float) take));
        return bar.barView().outlineHeightPx() / (down + (up - down) * share);
    }

    private float drawnBottom() {
        return bar.view().getBottom() + bar.view().getTranslationY();
    }

    /**
     * Emulator, 12-22: the panes ended on the Dock's top line while it sank, so its round corners
     * showed bare wallpaper until the slide landed. What slides beneath reaches past the corners.
     */
    @Test public void whatSlidesUnderTheDockReachesPastItsRoundCorners() {
        View workspaces = new View(host.getContext());
        host.addView(workspaces, 0, new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 400));
        ControlBarLayout over = layoutOver(workspaces);
        ((ControlBarView) bar.view()).setCornerRadiusPx(20f);
        settle();
        float[] cover = {Float.NaN};
        over.setDockCoverListener(px -> cover[0] = px);
        for (float reveal : new float[] {1f, 0.5f, 0f}) {
            over.ride(KeyboardScene.keyboardTranslationPx(reveal, KEYBOARD));
            float top = H - over.drawnOutlineTopAbovePx();
            assertTrue("the Dock is round", bar.outlineCornerPx() > 0f);
            assertEquals("at " + reveal, top + bar.outlineCornerPx(), cover[0], 0.5f);
        }
    }

    /** Scrollback search's strip stands in the Dock's place, and the panes grow down to it. */
    @Test public void theSearchStripTakesTheDocksPlaceAndGivesItBack() {
        View workspaces = new View(host.getContext());
        host.addView(workspaces, 0, new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        layout = layoutOver(workspaces);
        layout.setSearchGrowthListener((px, comesOrGoes) -> {
            searchGrowth = px;
            searchCameOrWent = comesOrGoes;
        });
        bar.view().setLayoutParams(layout.firstParams());
        View strip = new View(host.getContext());
        RelativeLayout.LayoutParams params = new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0);
        params.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        host.addView(strip, params);
        keyboardUp = true;
        drawStack(1f);
        int before = workspaces.getBottom();

        bar.setSearchShown(true, null);
        layout.setSearch(strip, 40, 10);
        for (float reveal : new float[] {1f, 0f, 1f}) {
            keyboardUp = reveal == 1f;
            drawStack(reveal);
            float keysTop = keyboardUp ? H - KEYBOARD : H - REST;
            assertEquals("at " + reveal, keysTop - 10, strip.getBottom() + strip.getTranslationY(), 0.5f);
            assertEquals(40, strip.getHeight());
            assertEquals(10, strip.getLeft());
            assertEquals(W - 10, strip.getRight());
            assertEquals("the panes end on it", strip.getTop(), workspaces.getBottom());
        }
        assertTrue("room gained", workspaces.getBottom() > before);
        assertEquals("and the desktop knows how much of it passes", workspaces.getBottom() - before, searchGrowth);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
            .idleFor(java.time.Duration.ofMillis(400));
        assertEquals("the Dock takes no touch over the panes", View.INVISIBLE, bar.view().getVisibility());

        // Over a full-screen pane the Dock is away: its bounds stay where they were last laid out.
        bar.view().setVisibility(View.GONE);
        for (float reveal : new float[] {0f, 1f, 0f}) {
            keyboardUp = reveal == 1f;
            drawStack(reveal);
            assertEquals("no Dock to go by, at " + reveal, (keyboardUp ? H - KEYBOARD : H - REST) - 10,
                strip.getBottom() + strip.getTranslationY(), 0.5f);
        }
        bar.view().setVisibility(View.INVISIBLE);
        keyboardUp = true;
        drawStack(1f);

        bar.setSearchShown(false, null);
        layout.setSearch(null, 0, 0);
        settle();
        assertEquals(before, workspaces.getBottom());
        assertEquals(View.VISIBLE, bar.view().getVisibility());

        // Home came in front first, and holds the panes as they were left.
        bar.setSearchShown(true, null);
        layout.setSearch(strip, 40, 10);
        settle();
        assertTrue(workspaces.getBottom() > before);
        homeFront = true;
        bar.onFrontChanged();
        layout.sync();
        bar.setSearchShown(false, null);
        layout.setSearch(null, 0, 0);
        settle();
        assertEquals("the panes come back as they stood", before, workspaces.getBottom());
        assertEquals(0, searchGrowth);

        // The same out of a full-screen pane, which going Home leaves before the search ends.
        homeFront = false;
        bar.onFrontChanged();
        layout.setFullScreen(true);
        layout.sync();
        settle();
        int full = workspaces.getBottom();
        layout.setSearch(strip, 40, 10);
        settle();
        assertEquals(full - 60, workspaces.getBottom());
        assertEquals(-60, searchGrowth);
        assertTrue(searchCameOrWent);
        layout.setFullScreen(false);
        assertTrue("told ahead of the pass that brings the tiled room", searchGrowth > 0);
        assertFalse("which changes by more than the search's share", searchCameOrWent);
        layout.setFullScreen(true);
        settle();
        homeFront = true;
        bar.onFrontChanged();
        layout.setFullScreen(false);
        layout.sync();
        layout.setSearch(null, 0, 0);
        settle();
        assertEquals(full, workspaces.getBottom());
    }

    /** With no Dock the panes leave behind the keyboard, and end where the navigation cuts it. */
    @Test public void withNoDockWhatSlidesAwayReachesPastTheKeyboardsCorners() {
        kept = 24;
        corner = 20f;
        View workspaces = new View(host.getContext());
        host.addView(workspaces, 0, new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 400));
        ControlBarLayout over = layoutOver(workspaces);
        settle();
        bar.view().layout(0, H, W, H);
        float[] cover = {Float.NaN};
        over.setDockCoverListener(px -> cover[0] = px);
        for (float reveal : new float[] {1f, 0.5f}) {
            float down = KeyboardScene.keyboardTranslationPx(reveal, KEYBOARD);
            over.ride(down);
            assertEquals("at " + reveal, H - KEYBOARD + down + bar.cornerRadiusPx(), cover[0], 0.5f);
        }
        over.ride(KEYBOARD - kept - 1);
        assertEquals("never below where the keyboard is cut", H - kept - KEYBOARD_GAP, cover[0], 0.5f);
    }

    private float barDrawnBottom() {
        return bar.view().getBottom() + bar.view().getTranslationY();
    }

    private float keyboardDrawnTop() {
        return accessory.getTop() + accessory.getTranslationY();
    }

    /**
     * Between Home and a Workspace the keyboard's peek card came, or went, with its whole height
     * under the bar in one frame (pong, 12-24). The bar glides over it, both ways, and the card
     * fades with it, standing on until the bar is down.
     */
    @Config(sdk = Build.VERSION_CODES.Q)
    @Test public void theBarGlidesOverThePeekCardBetweenHomeAndAWorkspace() {
        goTo(true);
        idle();
        float home = barBottom();
        View card = bar.keyboardPeekView();

        goTo(false);
        assertEquals("from where it stood", home, barBottom(), 1f);
        assertEquals(0f, card.getAlpha(), 0.05f);
        idle();
        assertEquals("its margin over the card", home - REST, barBottom(), 0.5f);
        assertEquals(1f, card.getAlpha(), 0f);
        assertEquals(0f, card.getTranslationY(), 0f);

        goTo(true);
        assertEquals("and back from there", home - REST, barBottom(), 1f);
        assertEquals("the card goes with it", View.VISIBLE, card.getVisibility());
        idle();
        assertEquals(home, barBottom(), 0.5f);
        assertEquals(View.INVISIBLE, card.getVisibility());
    }

    /** Pong 2027-01-02: the bar knows of Home a frame before it is laid out for it, and its strip was gone for that one. */
    @Config(sdk = Build.VERSION_CODES.Q)
    @Test public void theStripGoesWithTheBarFromTheFrameHomeComes() {
        goTo(false);
        idle();
        View card = bar.keyboardPeekView();
        homeFront = true;
        bar.onFrontChanged();
        assertEquals("before the layout's pass", View.VISIBLE, card.getVisibility());
        runPosted();
        assertEquals("before its ride", View.VISIBLE, card.getVisibility());
        settle();
        layout.ride(KEYBOARD);
        assertEquals("on its way", View.VISIBLE, card.getVisibility());
        idle();
        assertEquals("with the bar down", View.INVISIBLE, card.getVisibility());
    }

    /**
     * Pong 2027-01-01, Home's Dock a row taller than a Workspace's: the folded tabs' row came over Home's Dock, stood on
     * the app icons a frame later, 178 px down, and went up from there.
     */
    @Config(sdk = Build.VERSION_CODES.Q)
    @Test public void theTabsRowStandsOnTheBarsDrawnTopBetweenHomeAndAWorkspace() {
        com.termux.app.controlbar.dock.DockRow row = DockButtonRowsTest.keyRow(
            com.termux.app.controlbar.dock.DockRow.Show.ALWAYS);
        bar.setDockLayouts(com.termux.app.controlbar.dock.DockLayouts.linked(
            com.termux.app.controlbar.dock.DockLayout.of(Arrays.asList(row, row, row)),
            com.termux.app.controlbar.dock.DockLayout.of(Collections.singletonList(row))));
        host.addView(bar.foldRowView(), layout.foldRowParams());
        foldTabs = Arrays.asList(
            new ControlBarFront.FoldTab(1, 1, com.termux.app.tiling.PaneKind.SHELL, "~",
                com.termux.app.terminal.WindowStateMark.NONE, true),
            new ControlBarFront.FoldTab(2, 2, com.termux.app.tiling.PaneKind.SHELL, "~",
                com.termux.app.terminal.WindowStateMark.NONE));
        goTo(false);
        idle();
        float gap = tabsOverBar();
        float workspace = bar.barView().outlineHeightPx();
        goTo(true);
        idle();
        assertTrue("Home's Dock is the taller", bar.barView().outlineHeightPx() > workspace + 20f);

        homeFront = false;
        bar.onFrontChanged();
        settle();
        assertEquals("over Home's Dock as they come", gap, tabsOverBar(), 1f);
        runPosted();
        settle();
        layout.ride(KEYBOARD);
        assertTrue("the bar is on its way", bar.barView().outlineHeightPx() > workspace + 20f);
        assertEquals("a frame later", gap, tabsOverBar(), 1f);
        for (int i = 0; i < 6; i++) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper(PlaceMorph.HEIGHT_MS / 6,
                java.util.concurrent.TimeUnit.MILLISECONDS);
            assertEquals("on the way, step " + i, gap, tabsOverBar(), 1f);
        }
        idle();
        runPosted();
        settle();
        assertEquals("at rest", gap, tabsOverBar(), 1f);
        assertEquals(workspace, bar.barView().outlineHeightPx(), 1f);
    }

    /** The air between the folded tabs' row and the top the bar draws. */
    private float tabsOverBar() {
        View tabs = bar.foldRowView();
        assertEquals(View.VISIBLE, tabs.getVisibility());
        return barBottom() - bar.barView().outlineHeightPx() - tabs.getBottom() - tabs.getTranslationY();
    }

    private void goTo(boolean home) {
        homeFront = home;
        bar.onFrontChanged();
        runPosted();
        layout.sync();
        settle();
        layout.ride(KEYBOARD);
    }

    private float barBottom() {
        return bar.view().getBottom() + bar.view().getTranslationY();
    }

    private static void idle() {
        org.robolectric.shadows.ShadowLooper.idleMainLooper(2 * PlaceMorph.HEIGHT_MS,
            java.util.concurrent.TimeUnit.MILLISECONDS);
    }

    /**
     * Emulator, 2026-11-30: a grab in the bar's margin alone stood inside Android's home gesture,
     * and a swipe up on it went home. With the keyboard down a Workspace's bar stands on the
     * keyboard's peek card: the card's top is the bar's floor (one owner,
     * {@link KeyboardHandle#peekTopPx}), and the card stands above the home gesture.
     */
    @Test public void theBarStandsOnThePeekCardWhichStandsAboveTheHomeGesture() {
        for (int inset : new int[] {0, 24}) {
            gesture = inset;
            keyboardUp = false;
            settle();
            layout.sync();
            settle();
            drawStack(0f);
            RelativeLayout.LayoutParams peek = layout.keyboardPeekParams();
            // Developer 12-04: the card runs on under the navigation to the screen's edge; its
            // band, and so the bar's floor, stays above the home gesture.
            assertEquals(inset + ": the card stands on the screen's edge", 0, peek.bottomMargin);
            assertEquals(inset + ": the card from the edge to the band's top", Math.max(inset, FOOT) + BAND, peek.height);
            assertEquals(inset + ": the bar its margin over the card's top, where it stood",
                H - Math.max(inset, FOOT) - BAND - MARGIN, barDrawnBottom(), 0.5f);
        }
    }

    /**
     * Review P1: with a translucent keyboard the card and the keyboard's own handle must never
     * both draw. One owner at every reveal: the card while the keyboard's glass top is at or below
     * the card's rest, the keyboard's grip once it has risen past it, and at the switch the card
     * stands where the keyboard's top band does.
     */
    @Test public void aTranslucentKeyboardIsDrawnByOneOwnerAtEveryRevealAndAtTheHandOff() {
        glassTop = 0;
        keyboardUp = true;
        layout.sync();
        settle();
        assertTrue(bar.keyboardHandleShown());
        for (float reveal = 0f; reveal <= 1f; reveal += 0.125f) {
            drawStack(reveal);
            boolean peek = bar.keyboardPeekView().getVisibility() == View.VISIBLE;
            assertTrue("reveal " + reveal + ": exactly one owner", peek != bar.keyboardGripShown());
            float above = H - keyboardDrawnTop();
            assertEquals("reveal " + reveal + ": the card owns only while the keyboard is at its rest",
                above <= REST + 0.5f, peek);
            assertOneLayerOfGlass("reveal " + reveal);
        }
        // Review round 6 (P1): the keyboard's top halfway through the card's band. The card is the
        // keyboard's top border: it draws the band whole, and the keyboard's glass is drawn only
        // below the card's foot, meeting it.
        rideTo(KEYBOARD - FOOT - BAND / 2f);
        assertEquals(View.VISIBLE, bar.keyboardPeekView().getVisibility());
        assertFalse(bar.keyboardGripShown());
        assertEquals("the keyboard's glass is cut where it stands under the card", BAND / 2,
            glassCut());
        assertOneLayerOfGlass("halfway through the band");
        // The hand-off: the keyboard's top on the card's top, then a pixel past it.
        rideTo(KEYBOARD - REST);
        assertEquals(View.VISIBLE, bar.keyboardPeekView().getVisibility());
        assertFalse(bar.keyboardGripShown());
        assertEquals("the card at its rest: where the keyboard's band is", 0f,
            bar.keyboardPeekView().getTranslationY(), 0.5f);
        assertEquals("the keyboard's whole band stands under the card, undrawn", BAND, glassCut());
        assertOneLayerOfGlass("at the hand-off");
        float before = H - REST;
        rideTo(KEYBOARD - REST - 3);
        assertEquals(View.INVISIBLE, bar.keyboardPeekView().getVisibility());
        assertTrue(bar.keyboardGripShown());
        assertEquals("past it the keyboard draws its band itself", 0, glassCut());
        assertEquals("the glass's top moves only with the keyboard across the hand-off", before - 3,
            keyboardDrawnTop() + glassTop + glassCut(), 0.5f);
        assertOneLayerOfGlass("past the hand-off");
        // And back down: the card takes the strip again, the keyboard cut under it.
        rideTo(KEYBOARD - FOOT - BAND / 4f);
        assertEquals(View.VISIBLE, bar.keyboardPeekView().getVisibility());
        assertOneLayerOfGlass("going down through the band");
    }

    /**
     * Review round 6 (P2): a card that cannot show on any frame (the keyboard up at rest) holds no
     * glass entry, so it takes no Live slot from a surface on the screen; it wears its glass again
     * as soon as the keyboard leaves its rest, before it can own the strip. A ride's frames neither
     * let go nor wear it again.
     */
    @Test public void hiddenPeekReleasesLiveGlass() {
        glassTop = 0;
        keyboardUp = false;
        layout.sync();
        settle();
        drawStack(0f);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertEquals(View.VISIBLE, bar.keyboardPeekView().getVisibility());
        assertTrue("the card wears its glass once it has a size", glassWorn > 0);
        assertEquals(0, glassLetGo);
        int worn = glassWorn;

        keyboardUp = true;
        for (float reveal = 0.25f; reveal < 1f; reveal += 0.25f) drawStack(reveal);
        assertEquals("hidden mid-ride, the glass is kept for the way back", 0, glassLetGo);
        drawStack(1f);
        drawStack(1f);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertEquals(View.INVISIBLE, bar.keyboardPeekView().getVisibility());
        assertEquals("up at rest, the card lets its glass go, once", 1, glassLetGo);
        assertEquals("nothing worn on the ride's frames", worn, glassWorn);
        bar.restyle();
        assertEquals("a restyle does not dress a card that cannot show", worn, glassWorn);

        keyboardUp = false;
        drawStack(0.75f);
        assertEquals("leaving the rest, the glass is worn again", worn + 1, glassWorn);
        assertEquals("still hidden while the keyboard's own handle owns the strip", View.INVISIBLE,
            bar.keyboardPeekView().getVisibility());
        drawStack(0.25f);
        drawStack(0f);
        assertEquals(View.VISIBLE, bar.keyboardPeekView().getVisibility());
        assertEquals(worn + 1, glassWorn);
        assertEquals(1, glassLetGo);

        // No handle here at all: the entry goes with it.
        handleApplies = false;
        drawStack(0f);
        assertEquals(View.INVISIBLE, bar.keyboardPeekView().getVisibility());
        assertEquals(2, glassLetGo);
        assertEquals("no cut outlives the handle", 0, glassCut());
    }

    /** A press on the card that drags the keyboard past the hand-off keeps the handle lit. */
    @Test public void aDragPassingTheStripKeepsTheHandleLit() {
        KeyboardHandleDrawable cardHandle = ((KeyboardPeekView) bar.keyboardPeekView()).handle();
        KeyboardHandleTouch touch = new KeyboardHandleTouch(host.getContext(), KeyboardHandle.Listener.NONE,
            cardHandle, true);
        touch.pressTogether(grip.handle());
        View card = bar.keyboardPeekView();
        touch.onTouchEvent(card, android.view.MotionEvent.obtain(0L, 0L,
            android.view.MotionEvent.ACTION_DOWN, 100f, H - 8f, 0));
        assertTrue(cardHandle.pressed());
        assertTrue("the keyboard's own handle shows lit when it takes the strip", grip.handle().pressed());
        touch.onTouchEvent(card, android.view.MotionEvent.obtain(0L, 40L,
            android.view.MotionEvent.ACTION_UP, 100f, H - 8f, 0));
        assertFalse(cardHandle.pressed());
        assertFalse(grip.handle().pressed());
    }

    /** The stack drawn {@code ty} below its up rest, ridden on this frame. */
    private void rideTo(float ty) {
        accessory.setTranslationY(ty);
        layout.ride(ty);
        runPosted();
    }

    /** How much of the keyboard glass's top is left undrawn now, px. */
    private int glassCut() {
        android.graphics.Rect clip = keyboardGlass.getClipBounds();
        return clip == null ? 0 : clip.top;
    }

    /**
     * One layer of glass on every row: where the card draws, the keyboard's glass is not drawn,
     * and where the keyboard's glass reaches the card's foot it meets it with no gap.
     */
    private void assertOneLayerOfGlass(String at) {
        assertOneLayerOfGlass(at, false);
    }

    /**
     * Counts the glass on every row from the screen's edge to the card's top and the keyboard's:
     * the card's rows (its foot from the edge, its band while it owns the strip) and the keyboard's
     * (its glass top as cut, down to the screen's edge in this stack). None carries two; with
     * {@code noneBare}, none under the card's top carries none.
     */
    private void assertOneLayerOfGlass(String at, boolean noneBare) {
        KeyboardPeekView card = (KeyboardPeekView) bar.keyboardPeekView();
        boolean shown = card.getVisibility() == View.VISIBLE;
        float cardTy = card.getTranslationY();
        int cardH = card.getHeight();
        float keyboardTop = keyboardDrawnTop() + glassTop + glassCut();
        float keyboardBottom = keyboardDrawnTop() + KEYBOARD;
        int top = Math.max(cardH, (int) Math.ceil(H - Math.min(H, keyboardTop)));
        for (int row = 0; row < top; row++) {
            float y = H - row - 0.5f;
            boolean inCard = false;
            if (shown) {
                float rowInCard = (card.getBottom() + cardTy) - y;
                inCard = rowInCard >= 0f && rowInCard < cardH
                    && (rowInCard < card.footDrawnPx() || rowInCard >= card.bandFromPx());
            }
            boolean inKeyboard = glassTop >= 0 && y >= keyboardTop && y < keyboardBottom;
            int layers = (inCard ? 1 : 0) + (inKeyboard ? 1 : 0);
            assertTrue(at + ": row " + row + " carries " + layers + " layers of glass", layers <= 1);
            if (noneBare && row < cardH) {
                assertEquals(at + ": row " + row + " under the card's top is bare", 1, layers);
            }
        }
    }

    /**
     * Developer 12-04: the card ran over the pill as a long pill. It now runs on under the
     * navigation to the screen's edge, and a pull-up hands its rows to the keyboard one by one:
     * one layer of glass on every row, none bare, at every frame, under the gesture pill and with
     * none.
     */
    @Test public void aPullUpThroughACardUnderThePillDrawsOneLayerOnEveryRow() {
        for (int inset : new int[] {0, 24}) {
            gesture = inset;
            glassTop = 0;
            keyboardUp = true;
            layout.sync();
            settle();
            int footBefore = -1;
            for (int px = KEYBOARD; px >= KEYBOARD - Math.max(inset, FOOT) - BAND - 8; px--) {
                rideTo(px);
                settle();
                KeyboardPeekView card = (KeyboardPeekView) bar.keyboardPeekView();
                assertEquals(inset + ": the card's foot", Math.max(inset, FOOT), card.footPx());
                assertEquals(inset + ": the card on the screen's edge", H, card.getBottom()
                    + card.getTranslationY(), 0.5f);
                assertOneLayerOfGlass(inset + " at " + px, true);
                footBefore = card.footDrawnPx();
            }
            assertTrue(footBefore >= 0);
            // Raised at rest: the card draws nothing, the keyboard its glass whole.
            drawStack(1f);
            assertTrue(bar.keyboardPeekView().getVisibility() != View.VISIBLE);
            assertEquals(0, glassCut());
        }
    }

    /** The foot under the navigation is Android's: a touch there is not the card's. */
    @Test public void aTouchOnTheFootIsLeftToAndroid() {
        gesture = 24;
        keyboardUp = false;
        layout.sync();
        settle();
        drawStack(0f);
        KeyboardPeekView card = (KeyboardPeekView) bar.keyboardPeekView();
        assertEquals(24 + BAND, card.getHeight());
        assertTrue("the band is the card's", card.onBand(BAND / 2f));
        assertFalse("the foot is Android's", card.onBand(BAND + 12f));
        android.view.MotionEvent down = android.view.MotionEvent.obtain(0L, 0L,
            android.view.MotionEvent.ACTION_DOWN, 100f, BAND + 12f, 0);
        assertFalse(card.dispatchTouchEvent(down));
    }

    /** Review P1: once the keyboard owns the strip, the card left drawing its foot takes no input. */
    @Test public void footOnlyPeekDoesNotHandleInput() {
        gesture = 24;
        keyboardUp = false;
        layout.sync();
        settle();
        drawStack(0f);
        KeyboardPeekView card = (KeyboardPeekView) bar.keyboardPeekView();
        card.setDrawnRows(24, BAND + 24, false);
        assertFalse("the band is the keyboard's", card.onBand(BAND / 2f));
        android.view.MotionEvent down = android.view.MotionEvent.obtain(0L, 0L,
            android.view.MotionEvent.ACTION_DOWN, 100f, BAND / 2f, 0);
        assertFalse(card.dispatchTouchEvent(down));
        android.view.accessibility.AccessibilityNodeInfo info =
            android.view.accessibility.AccessibilityNodeInfo.obtain();
        card.onInitializeAccessibilityNodeInfo(info);
        for (android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction a : info.getActionList()) {
            assertFalse("no keyboard action on a foot-only card",
                a.getId() == com.termux.R.id.keyboard_pill_action_show
                    || a.getId() == com.termux.R.id.keyboard_pill_action_hide);
        }
        assertFalse(card.performAccessibilityAction(com.termux.R.id.keyboard_pill_action_show, null));
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO, card.getImportantForAccessibility());

        card.setDrawnRows(24, BAND + 24, true);
        assertTrue("the band is the card's again", card.onBand(BAND / 2f));
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO, card.getImportantForAccessibility());
    }

    /** Review P2: the bar reserves the card's band only where the card can show. */
    @Test public void withoutAHandleTheBarStandsOnTheNavigationFloorWithoutThePeekBand() {
        handleApplies = false;
        keyboardUp = false;
        layout.sync();
        settle();
        drawStack(0f);
        assertFalse(bar.keyboardHandleShown());
        assertEquals(H - MARGIN, barDrawnBottom(), 0.5f);
    }

    /**
     * Review round 7: a flip of {@code applies()} (Floating, the keyboard off, a hardware or the
     * phone's keyboard) with the keyboard down, and no ride or layout of its own, drops the card
     * and the floor band, and brings both back.
     */
    @Test public void aFlipOfAppliesFollowsWithoutARideOrALayout() {
        keyboardUp = false;
        layout.sync();
        settle();
        drawStack(0f);
        assertEquals(View.VISIBLE, bar.keyboardPeekView().getVisibility());
        assertEquals(H - REST - MARGIN, barDrawnBottom(), 0.5f);

        handleApplies = false;
        layout.keyboardHandleAppliesChanged();
        assertEquals("the card goes at once", View.INVISIBLE, bar.keyboardPeekView().getVisibility());
        runPosted();
        settle();
        assertEquals("the floor drops its band", H - MARGIN, barDrawnBottom(), 0.5f);

        handleApplies = true;
        layout.keyboardHandleAppliesChanged();
        runPosted();
        settle();
        assertEquals("the card is back", View.VISIBLE, bar.keyboardPeekView().getVisibility());
        assertEquals("the band comes back", H - REST - MARGIN, barDrawnBottom(), 0.5f);
    }

    /**
     * A Floating keyboard is not in the stack (the glass reads none): put away, the same card
     * stands at the bottom for it, and a tap or a pull-up on it asks for the keyboard back; up
     * (its own card on screen) the card is out of the way.
     */
    @Test public void thePeekCardStandsForAPutAwayFloatingKeyboard() {
        glassTop = -1;
        keyboardUp = false;
        layout.sync();
        settle();
        drawStack(0f);
        assertTrue(bar.keyboardHandleShown());
        assertEquals(View.VISIBLE, bar.keyboardPeekView().getVisibility());
        assertEquals(H - REST - MARGIN, barDrawnBottom(), 0.5f);

        View card = bar.keyboardPeekView();
        android.view.MotionEvent down = android.view.MotionEvent.obtain(0L, 0L,
            android.view.MotionEvent.ACTION_DOWN, 100f, BAND / 2f, 0);
        card.dispatchTouchEvent(down);
        card.dispatchTouchEvent(android.view.MotionEvent.obtain(0L, 40L,
            android.view.MotionEvent.ACTION_UP, 100f, BAND / 2f, 0));
        assertEquals("a tap brings it back", Arrays.asList(KeyboardHandle.Swipe.UP), swipes);

        // Up in its own card: nothing of the bar's stands for it.
        keyboardUp = true;
        layout.sync();
        settle();
        drawStack(1f);
        assertEquals(View.INVISIBLE, bar.keyboardPeekView().getVisibility());
    }

    /**
     * Emulator 12-03 (kb-fold logs): on a fall the keyboard reports down well after its slide, and
     * the bar's form returns with that report. A page landing on the keyboard-down rest in between
     * is laid out for the form the bar returns to, so the report lays it out no more: the page's
     * rest before the form returns equals the bar's top once it has.
     */
    @Test public void aFallsLandingRestIsTheFormTheBarReturnsTo() {
        homeFront = true;
        bar.onFrontChanged();
        keyboardUp = true;
        layout.sync();
        settle();
        drawStack(1f);
        assertEquals(ControlBarForm.ONE_ROW, bar.form());

        // The slide ends; the keyboard has not reported down yet, so the bar is still one row.
        drawStack(0f);
        assertEquals("the form waits for the report", ControlBarForm.ONE_ROW, bar.form());
        int landing = layout.pageTopInsetPx(0, false);

        keyboardUp = false;
        layout.sync();
        settle();
        drawStack(0f);
        assertEquals(ControlBarForm.TWO_ROWS, bar.form());
        assertEquals("the page's landing rest is the bar's top in the form it returned to",
            layout.topAbovePx(), landing);
        assertEquals("and the same read once the form has returned", landing,
            layout.pageTopInsetPx(0, false));
    }

    /**
     * Pong 11-28: with the keyboard up on a Workspace the bar stood a bar's height above the
     * keyboard. The stack was laid out taller than what it drew, and the bar stood on the stack's
     * top. It stands on what is drawn.
     */
    @Test public void theBarStandsOnTheKeyboardNotOnRoomTheStackKeepsAboveIt() {
        int room = 104;
        ViewGroup.LayoutParams params = accessory.getLayoutParams();
        params.height = KEYBOARD + room;
        accessory.setLayoutParams(params);
        emptyTop = room;
        keyboardUp = true;
        settle();
        layout.sync();
        settle();
        drawStack(1f);

        assertEquals(ControlBarForm.ONE_ROW, bar.form());
        assertEquals("on the keyboard's top, not the room's", keyboardDrawnTop() + room - MARGIN,
            barDrawnBottom(), 0.5f);

        keyboardUp = false;
        layout.sync();
        settle();
        drawStack(0f);
        // A Workspace's bar is one row with the keyboard down too.
        assertEquals(ControlBarForm.ONE_ROW, bar.form());
        assertEquals("down, at the screen's bottom: the room is not counted", H - REST - MARGIN,
            barDrawnBottom(), 0.5f);
    }

    @Test public void onEveryFrameOfTheRevealTheBarRidesTheKeyboardsTop() {
        keyboardUp = true;
        layout.sync();
        settle();
        for (float reveal = 0f; reveal <= 1f; reveal += 0.25f) {
            drawStack(reveal);
            assertEquals("reveal " + reveal, Math.min(H - REST, keyboardDrawnTop()) - MARGIN, barDrawnBottom(), 0.5f);
        }
    }

    /**
     * Seen on a phone: a question opened in the Assistant's field as the keyboard went, the Dock was that much taller in
     * one frame, and the chat over it jumped up and came down again.
     */
    @Test public void aFieldThatGrowsAsTheKeyboardGoesTakesTheRoomItLeaves() {
        fieldGrows(0);
    }

    /** It grows a few frames before the keyboard sets out, which is what the phone did. */
    @Test public void aFieldThatGrowsJustBeforeTheKeyboardGoesHangsFromTheCardsEdgeAllTheWay() {
        org.robolectric.util.ReflectionHelpers.callStaticMethod(android.animation.ValueAnimator.class, "setDurationScale",
            org.robolectric.util.ReflectionHelpers.ClassParameter.from(float.class, 1f));
        try {
            fieldGrows(3);
        } finally {
            org.robolectric.shadows.ShadowValueAnimator.reset();
            org.robolectric.shadows.ShadowChoreographer.reset();
        }
    }

    private void fieldGrows(int framesBefore) {
        homeFront = true;
        bar.setAiPage(new com.termux.app.page.AiPageReach() {
            @Override public boolean shows() { return true; }
            @Override public boolean inFront() { return true; }
            @Override public boolean behind() { return true; }
            @Override public boolean show() { return true; }
        });
        // One with a clock in it: with buttons alone the field stands free, over no card (FreeField).
        bar.setDockLayouts(com.termux.app.controlbar.dock.DockLayoutDefaults.shipped(false, true, false).with(
            com.termux.app.controlbar.dock.DockLayoutKind.ASSISTANT, com.termux.app.controlbar.dock.DockLayout.of(java.util.Collections.singletonList(
                com.termux.app.controlbar.dock.DockRow.of(com.termux.app.controlbar.dock.DockRow.Show.KEYBOARD_DOWN, true, java.util.Collections.singletonList(
                    com.termux.app.controlbar.dock.DockItem.block(com.termux.app.controlbar.dock.DockBlock.CLOCK, 0, com.termux.app.controlbar.dock.DockLayout.UNITS)))))));
        View field = new View(host.getContext());
        DockFieldHolder holder = new DockFieldHolder(host.getContext(), bar.barView(), bar::fieldSized);
        assertTrue(holder.standIn(host));
        holder.addView(field, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 48));
        bar.setField(holder, () -> { }, alone -> { });
        keyboardUp = true;
        bar.onFrontChanged();
        layout.sync();
        for (int i = 0; i < 3; i++) {
            settle();
            org.robolectric.shadows.ShadowLooper.idleMainLooper();
            runPosted();
        }
        drawStack(1f);
        float before = layout.drawnOutlineTopAbovePx();
        // As tall as the keyboard is, near enough.
        field.getLayoutParams().height = 260;
        field.requestLayout();
        List<Float> tops = new ArrayList<>();
        // Frames come when the time does, or one idle runs the Dock's own move to its end.
        org.robolectric.shadows.ShadowChoreographer.setPaused(framesBefore > 0);
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(8));
        for (int i = 0; i < framesBefore; i++) {
            settle();
            layout.ride(0f);
            org.robolectric.shadows.ShadowLooper.shadowMainLooper().idleFor(java.time.Duration.ofMillis(8));
            runPosted();
            tops.add(layout.drawnOutlineTopAbovePx());
        }
        for (float reveal = 0.98f; reveal > 0f; reveal -= 0.07f) {
            // The parts of a frame, and what it posted: whatever is drawn after any of them has the field on the card's edge.
            float ty = KeyboardScene.keyboardTranslationPx(reveal, KEYBOARD);
            accessory.setTranslationY(ty);
            layout.ride(ty);
            assertFieldOnEdge(holder, "ride " + reveal);
            settle();
            assertFieldOnEdge(holder, "layout " + reveal);
            org.robolectric.shadows.ShadowLooper.shadowMainLooper().idle();
            assertFieldOnEdge(holder, "field " + reveal);
            runPosted();
            assertFieldOnEdge(holder, "posted " + reveal);
            settle();
            assertFieldOnEdge(holder, "layout after " + reveal);
            tops.add(layout.drawnOutlineTopAbovePx());
        }
        keyboardUp = false;
        drawStack(0f);
        layout.sync();
        settle();
        float after = layout.drawnOutlineTopAbovePx();
        String way = before + " to " + after + " by " + tops;
        if (framesBefore > 0) {
            // It was on its way up, and had not got there.
            before = tops.get(framesBefore - 1);
            assertTrue(way, before > after + 20f && before < 560f);
        }
        float least = Math.min(before, after), most = Math.max(before, after);
        for (float top : tops) assertTrue(way, top >= least - 25f && top <= most + 1f);
        for (int i = framesBefore + 1; i < tops.size(); i++) {
            assertTrue("in one step: " + way, Math.abs(tops.get(i) - tops.get(i - 1)) < 30f);
        }
        assertEquals("it lands without a step: " + tops, after, tops.get(tops.size() - 1), 12f);
    }

    private void assertFieldOnEdge(DockFieldHolder holder, String when) {
        assertEquals(when, bar.view().getY() + bar.barView().fieldEdgePx(), holder.getY(), 1f);
    }

    @Test public void aRevealThatEndsBeforeTheBarIsLaidOutCountsTheKeyboardOnce() {
        // Round 2: the keyboard came up on frames that rode the bar from its down layout; the
        // layout for the up rest followed with no frame of the stack, and the bar stood a
        // keyboard's height too high.
        keyboardUp = false;
        layout.sync();
        settle();
        drawStack(0f);
        keyboardUp = true;
        for (float reveal = 0.25f; reveal <= 1f; reveal += 0.25f) {
            float ty = KeyboardScene.keyboardTranslationPx(reveal, KEYBOARD);
            accessory.setTranslationY(ty);
            layout.ride(ty);
        }
        runPosted();
        settle();
        runPosted();
        settle();

        assertEquals(keyboardDrawnTop() - MARGIN, barDrawnBottom(), 0.5f);
    }

    @Test public void aHideThatEndsBeforeTheBarIsLaidOutLeavesItOnScreen() {
        // Round 2: after the keyboard hid, the bar was laid out low with the hide's ride still on
        // it and stood off the screen's bottom.
        keyboardUp = true;
        layout.sync();
        settle();
        drawStack(1f);
        keyboardUp = false;
        for (float reveal = 0.75f; reveal >= 0f; reveal -= 0.25f) {
            float ty = KeyboardScene.keyboardTranslationPx(reveal, KEYBOARD);
            accessory.setTranslationY(ty);
            layout.ride(ty);
        }
        runPosted();
        settle();
        runPosted();
        settle();

        assertEquals(H - REST - MARGIN, barDrawnBottom(), 0.5f);
    }

    private final class FakeDesktop implements ControlBar.Desktop {
        @Override public void setFrontListener(@Nullable TilingDesktop.FrontListener listener) { }
        @NonNull @Override public Place front() { return homeFront ? Place.home(0) : Place.workspace(1); }
        @NonNull @Override public List<TilingPane> frontPanes() { return panes; }
        @Nullable @Override public TilingPane frontMainPane() { return null; }
        @Override public long frontFocusedPaneId() { return focused; }
        @NonNull @Override public List<ControlBarFront.FoldTab> frontFoldTabs() { return foldTabs; }
        @NonNull @Override public ControlBar.PaneActions paneActions() { return new FakeActions(); }
        @Override public boolean focusPane(long paneId) { calls.add("focus " + paneId); return true; }
        @Override public void split() { calls.add("split"); }
        @Override public void newTerminal() { calls.add("new terminal"); }
        @Override public boolean toggleFrontKeyboard() { calls.add("desktop keyboard"); return frontTakesKeyboard; }
        @Override public boolean toggleFrontMouseMode() { calls.add("desktop mouse"); return true; }
        @Override public boolean frontFullScreen() { return false; }
        @Override public boolean setFrontFullScreen(boolean fullScreen) { return false; }

        @Override public void saveFront() { calls.add("save"); }
    }

    private final class FakeActions implements ControlBar.PaneActions {
        @Nullable @Override public PaneMenu.Subject menuOf(long paneId) {
            return PaneMenu.subjectOf(stack, paneId, true, false);
        }
        @Override public boolean toggleFloat(long paneId) { calls.add("float " + paneId); return true; }
        @Override public boolean togglePin(long paneId) { calls.add("pin " + paneId); return true; }
        @Override public boolean setFullScreen(long paneId, boolean fullScreen) {
            calls.add((fullScreen ? "full screen " : "leave full screen ") + paneId);
            return true;
        }
        @Override public boolean setMinimised(long paneId, boolean minimised) {
            calls.add((minimised ? "minimise " : "restore ") + paneId);
            return true;
        }
        @Override public boolean toggleMaximised(long paneId) { calls.add("maximise " + paneId); return true; }
        @Override public boolean showScale(long paneId) { calls.add("scale " + paneId); return true; }
        @Override public boolean moveTo(long paneId, @NonNull Place place) {
            calls.add("move " + paneId + " " + place);
            return true;
        }
        @Override public void close(long paneId) { calls.add("close " + paneId); }
        @Override public boolean reorder(long paneId, long targetId) {
            calls.add("reorder " + paneId + " " + targetId);
            return true;
        }
    }

    /** Docked's keyboard mark stands on the Dock's own slab: printed as the Dock is, not as a keyboard nobody dressed. */
    @Test public void onDockedsSheetTheKeyboardsMarkIsPrintedAsTheDockIs() {
        com.termux.app.chrome.RetroCaseSkin skin = com.termux.app.chrome.RetroCases.dockedStone();
        bar.setRetroCase(skin);
        bar.retroCaseChanged();
        KeyboardHandleDrawable mark = ((KeyboardPeekView) bar.keyboardPeekView()).handle();
        assertEquals("a card of its own", skin.keyboardInFront().ink, mark.ink());
        bar.setSheetBehindKeyboard(true);
        assertTrue("the Dock is printed another way", skin.inFront().ink != skin.keyboardInFront().ink);
        assertEquals("on the sheet", skin.inFront().ink, mark.ink());
        bar.setSheetBehindKeyboard(false);
        assertEquals("off it again", skin.keyboardInFront().ink, mark.ink());
    }

    private final class FakeHost implements ControlBar.Host {
        @Override public int homePageCount() { return 1; }
        @Override public int homePageInFront() { return 0; }
        @Override public void showHomePage(int page) { calls.add("home " + page); }
        @NonNull @Override public List<ControlBarView.PinnedApp> pinnedApps() { return Collections.emptyList(); }
        @Override public void openPinnedApp(int index) { calls.add("app " + index); }
        @Override public void holdPinnedApp(int index, @NonNull View anchor) { calls.add("hold " + index); }
        @Override public void openSearch() { calls.add("search"); }
        @Override public void openDrawer() { calls.add("drawer"); }
        @Override public boolean drawerToolShown() { return false; }
        @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return null; }
        @Override public float cornerRadiusPx() { return corner; }
        @Override public int ink() { return 0xFFFFFFFF; }
        @Override public int accent() { return 0xFF00FF00; }
        @Override public void openOverview() { calls.add("overview"); }
        @NonNull @Override public KeyboardHandle.Listener keyboardHandle() {
            return new KeyboardHandle.Listener() {
                @Override public void onSwiped(@NonNull KeyboardHandle.Swipe swipe) { swipes.add(swipe); }
                @Override public boolean applies() { return handleApplies; }
                @Nullable @Override public Drawable glass(@NonNull View anchor) {
                    glassWorn++;
                    return new android.graphics.drawable.ColorDrawable(0x80FFFFFF);
                }
                @Override public void letGlassGo(@NonNull View anchor) { glassLetGo++; }
            };
        }
    }
}
