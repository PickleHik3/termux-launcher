package com.termux.app;

import android.app.Application;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;

import com.termux.R;
import com.termux.app.dock.DockLayout;
import com.termux.app.dock.DockLayoutPolicy;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedItem;
import com.termux.app.launcher.paging.PageTickStrip;
import com.termux.app.launcher.paging.PageTickStripView;
import com.termux.app.place.EdgeStackView;
import com.termux.app.place.Element;
import com.termux.app.place.PlaceLayout;
import com.termux.app.place.PlaceLayout.Edge;
import com.termux.app.place.Slot;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * The whole bottom edge stands in one ordered stack, so every bottom order renders.
 *
 * <p>They used to hang off each other by {@code layout_above} — apps over the indicator band over
 * the letters over the keyboard — which is an order written into the
 * layout file. Whatever the Layout editor stored, the screen drew that one. The oracle here is that
 * same chain: the default arrangement has to land every host on the pixel the chain put it on, and
 * a re-ordered one has to follow {@code EdgeStackPolicy.stack} instead.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {Build.VERSION_CODES.P}, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class TermuxActivityBottomStackOrderTest {

    private static final int WIDTH = 1080;
    private static final int HEIGHT = 700;
    /** The bands, given distinct heights so a swapped pair cannot pass by coincidence. */
    private static final int APPS_PX = 160;
    private static final int BAND_PX = 9;
    private static final int AZ_PX = 52;
    private static final int STATUS_PX = 64;
    private static final int KEYBOARD_PX = 300;

    private TermuxActivity activity;
    private ViewGroup container;
    private EdgeStackView rows;

    @Before
    public void setUp() {
        activity = Robolectric.buildActivity(TermuxActivity.class).get();
        activity.setContentView(R.layout.activity_termux);
        container = activity.findViewById(R.id.accessory_stack_container);
        rows = activity.findViewById(R.id.accessory_row_stack);
        assertNotNull(container);
        assertNotNull(rows);
        container.setVisibility(View.VISIBLE);
        show(R.id.apps_bar_viewpager, APPS_PX);
        show(R.id.apps_bar_indicator_band, BAND_PX);
        show(R.id.apps_bar_az_row, AZ_PX);
        show(R.id.terminal_window_bar_host, STATUS_PX);
        show(R.id.inapp_keyboard_container, KEYBOARD_PX);
    }

    // ---------------------------------------------------------------- the default order

    @Test
    public void theDefaultOrderStandsExactlyWhereTheChainStood() {
        activity.applyEdgeStacks(bottom(Element.APPS, Element.AZ));
        layoutContainer();

        // Read off the layout_above chain this replaced: the keyboard on the parent's bottom, the
        // letters over it, then the apps row's own host. Updated for Q6: the ticks stand on the
        // row's centre-facing side, so inside that host they are above the icons rather than
        // under them — the host spans the same pixels either way.
        int keyboardTop = HEIGHT - KEYBOARD_PX;
        assertBand(R.id.apps_bar_az_row, keyboardTop - AZ_PX, keyboardTop);
        assertBand(R.id.apps_bar_indicator_band, keyboardTop - AZ_PX - BAND_PX - APPS_PX,
            keyboardTop - AZ_PX - APPS_PX);
        assertBand(R.id.apps_bar_viewpager, keyboardTop - AZ_PX - APPS_PX, keyboardTop - AZ_PX);
    }

    @Test
    public void theHostsStandInTheOrderThePolicyGivesThem() {
        activity.applyEdgeStacks(bottom(Element.APPS, Element.AZ));
        assertEquals(2, rows.getChildCount());
        assertSame("the apps row is the innermost band, so the first child",
            activity.findViewById(R.id.apps_bar_row_host), rows.getChildAt(0));
        assertSame("the letters are on the dock's rim, so the last child",
            activity.findViewById(R.id.apps_bar_az_host), rows.getChildAt(1));
    }

    // ---------------------------------------------------------------- a re-ordered stack

    @Test
    public void aReorderedStackTurnsTheDockOver() {
        // Apps outermost (on the rim), the letters innermost — the defect: nothing but the
        // shipped order ever rendered.
        activity.applyEdgeStacks(bottom(Element.AZ, Element.APPS));
        layoutContainer();

        assertSame(activity.findViewById(R.id.apps_bar_az_host), rows.getChildAt(0));
        assertSame(activity.findViewById(R.id.apps_bar_row_host), rows.getChildAt(1));

        int keyboardTop = HEIGHT - KEYBOARD_PX;
        assertBand(R.id.apps_bar_indicator_band, keyboardTop - APPS_PX - BAND_PX,
            keyboardTop - APPS_PX);
        assertBand(R.id.apps_bar_viewpager, keyboardTop - APPS_PX, keyboardTop);
        assertBand(R.id.apps_bar_az_row, keyboardTop - APPS_PX - BAND_PX - AZ_PX,
            keyboardTop - APPS_PX - BAND_PX);
    }

    @Test
    public void everyBandIsOnScreenWhicheverOrderTheyStandIn() {
        Element[][] orders = {
            {Element.APPS, Element.AZ, Element.STATUS},
            {Element.STATUS, Element.AZ, Element.APPS},
            {Element.AZ, Element.STATUS, Element.APPS},
            {Element.APPS, Element.STATUS, Element.AZ},
        };
        for (Element[] order : orders) {
            activity.applyEdgeStacks(bottom(order));
            layoutContainer();
            int total = APPS_PX + BAND_PX + AZ_PX + STATUS_PX;
            assertEquals(java.util.Arrays.toString(order) + " fills the dock",
                total, rows.getHeight());
            assertEquals(java.util.Arrays.toString(order) + " sits on the keyboard",
                HEIGHT - KEYBOARD_PX, topIn(container, rows) + rows.getHeight());
        }
    }

    // ---------------------------------------------------------------- under the keyboard

    @Test
    public void aBandUnderTheKeyboardStandsBelowItAndTheRestAboveIt() {
        activity.applyEdgeStacks(appsUnderKeyboard());
        EdgeStackView under = activity.findViewById(R.id.accessory_under_keyboard_stack);
        assertEquals(View.VISIBLE, under.getVisibility());
        assertSame(activity.findViewById(R.id.apps_bar_row_host), under.getChildAt(0));
        assertEquals("the row over it is the letters", 1, rows.getChildCount());
        layoutContainer();

        // Reading up from the dock's bottom: the apps row, the keyboard, then the letters.
        int appsHostPx = APPS_PX + BAND_PX;
        assertBand(R.id.apps_bar_row_host, HEIGHT - appsHostPx, HEIGHT);
        View keyboard = activity.findViewById(R.id.inapp_keyboard_container);
        assertEquals(HEIGHT - appsHostPx - KEYBOARD_PX, topIn(container, keyboard));
        assertEquals("the rows sit on the keyboard", HEIGHT - appsHostPx - KEYBOARD_PX,
            topIn(container, rows) + rows.getHeight());
        assertBand(R.id.apps_bar_az_row, HEIGHT - appsHostPx - KEYBOARD_PX - AZ_PX,
            HEIGHT - appsHostPx - KEYBOARD_PX);
    }

    @Test
    public void withTheKeyboardDownOrLiftedOutTheRowsSitOnTheBandsUnderItWithNoHole() {
        activity.applyEdgeStacks(appsUnderKeyboard());
        View keyboard = activity.findViewById(R.id.inapp_keyboard_container);
        int appsHostPx = APPS_PX + BAND_PX;

        keyboard.setVisibility(View.GONE);
        layoutContainer();
        assertBand(R.id.apps_bar_row_host, HEIGHT - appsHostPx, HEIGHT);
        assertEquals("keyboard down: the rows are straight on the apps row", HEIGHT - appsHostPx,
            topIn(container, rows) + rows.getHeight());

        ((ViewGroup) keyboard.getParent()).removeView(keyboard);
        layoutContainer();
        assertBand(R.id.apps_bar_row_host, HEIGHT - appsHostPx, HEIGHT);
        assertEquals("keyboard lifted out: the same", HEIGHT - appsHostPx,
            topIn(container, rows) + rows.getHeight());
    }

    @Test
    public void aBandTakenBackOverTheKeyboardLeavesNothingUnderIt() {
        activity.applyEdgeStacks(appsUnderKeyboard());
        activity.applyEdgeStacks(bottom(Element.AZ, Element.APPS));
        EdgeStackView under = activity.findViewById(R.id.accessory_under_keyboard_stack);
        assertEquals(View.GONE, under.getVisibility());
        assertEquals(0, under.getChildCount());
        assertSame(activity.findViewById(R.id.apps_bar_row_host), rows.getChildAt(1));
        layoutContainer();
        int keyboardTop = HEIGHT - KEYBOARD_PX;
        assertBand(R.id.apps_bar_row_host, keyboardTop - APPS_PX - BAND_PX, keyboardTop);
    }

    @Test
    public void aBandUnderTheKeyboardThatLeavesTheBottomGoesBackToTheDocksStack() {
        activity.applyEdgeStacks(appsUnderKeyboard());
        // The apps stand in a rail on the left now: their bottom host is no one's.
        activity.applyEdgeStacks(appsUnderKeyboard()
            .withSlot(Element.APPS, Slot.on(Edge.LEFT, Element.APPS)));
        EdgeStackView under = activity.findViewById(R.id.accessory_under_keyboard_stack);
        assertEquals(View.GONE, under.getVisibility());
        assertEquals(0, under.getChildCount());
    }

    /** The letters over the keyboard and the pinned apps standing under it (pong's). */
    private static PlaceLayout appsUnderKeyboard() {
        return bottom(Element.AZ, Element.APPS)
            .withSlot(Element.APPS, new Slot(false, Edge.BOTTOM, 0, true));
    }

    // ---------------------------------------------------------------- the furniture travels

    @Test
    public void theFurnitureTravelsWithItsOwnRow() {
        assertSame("the ticks over the icons belong to the apps row",
            activity.findViewById(R.id.apps_bar_row_host),
            activity.findViewById(R.id.apps_bar_indicator_band).getParent());
        assertSame("the keybind strip keeps the letters' slot",
            activity.findViewById(R.id.apps_bar_az_host),
            activity.findViewById(R.id.keybind_hint_dock_row).getParent());
    }

    // ---------------------------------------------------------------- the seams

    @Test
    public void theStackDrawsNoLineBetweenItsBandsOrAtItsEdges() {
        // No line between joined pieces in either Style: three bands on one sheet draw none.
        activity.applyEdgeStacks(bottom(Element.APPS, Element.AZ, Element.STATUS));
        assertEquals(0, rows.getSeparatorCount());

        // Re-ordered, still none.
        activity.applyEdgeStacks(bottom(Element.AZ, Element.STATUS, Element.APPS));
        assertEquals(0, rows.getSeparatorCount());

        // A lone band has nothing to be joined to.
        activity.applyEdgeStacks(bottom(Element.APPS)
            .withSlot(Element.AZ, new Slot(true, Edge.BOTTOM, 1)));
        assertEquals(0, rows.getSeparatorCount());
    }

    @Test
    public void theKeybindStripFillsTheLettersBand() {
        activity.applyEdgeStacks(bottom(Element.APPS, Element.AZ));
        View strip = activity.findViewById(R.id.keybind_hint_dock_row);
        strip.setVisibility(View.VISIBLE);
        // The letters go INVISIBLE, not gone, while the strip holds their slot.
        activity.findViewById(R.id.apps_bar_az_row).setVisibility(View.INVISIBLE);
        layoutContainer();
        assertEquals(AZ_PX, strip.getHeight());
        assertEquals(topIn(container, activity.findViewById(R.id.apps_bar_az_row)),
            topIn(container, strip));
    }

    // ---------------------------------------------------------------- the status bar

    @Test
    public void theStatusBarStandsWhereItsOrderPutsItAmongTheDocksRows() {
        // The defect P9 fixed: the bar had a stack of its own above the whole dock, so this order
        // — apps, status, letters, reading down the screen — drew as status, apps, letters
        // however the user arranged it.
        activity.applyEdgeStacks(bottom(Element.APPS, Element.STATUS, Element.AZ));

        assertEquals(3, rows.getChildCount());
        assertSame(activity.findViewById(R.id.apps_bar_row_host), rows.getChildAt(0));
        assertSame("the bar stands between the apps and the letters, as ordered",
            activity.findViewById(R.id.terminal_window_bar_host), rows.getChildAt(1));
        assertSame(activity.findViewById(R.id.apps_bar_az_host), rows.getChildAt(2));

        layoutContainer();
        int keyboardTop = HEIGHT - KEYBOARD_PX;
        assertBand(R.id.apps_bar_az_row, keyboardTop - AZ_PX, keyboardTop);
        assertBand(R.id.terminal_window_bar_host, keyboardTop - AZ_PX - STATUS_PX,
            keyboardTop - AZ_PX);
        assertBand(R.id.apps_bar_viewpager, keyboardTop - AZ_PX - STATUS_PX - APPS_PX,
            keyboardTop - AZ_PX - STATUS_PX);

        assertTrue("on the plank it wears no glass of its own",
            activity.statusBarStandsOnTheDockPlank());
        assertEquals("three bands on one sheet, joined with no line between them",
            0, rows.getSeparatorCount());
    }

    @Test
    public void theBandTouchingTheCanvasKeepsItsOwnGlassAndTodaysPixels() {
        // Status innermost, which is the only placement a bottom bar has ever had: it stands over
        // the whole dock on a sheet of its own, and the dock's rows are seamed as before.
        activity.applyEdgeStacks(bottom(Element.STATUS, Element.APPS, Element.AZ));

        assertEquals(3, rows.getChildCount());
        assertSame(activity.findViewById(R.id.terminal_window_bar_host), rows.getChildAt(0));
        assertSame(activity.findViewById(R.id.apps_bar_row_host), rows.getChildAt(1));
        assertSame(activity.findViewById(R.id.apps_bar_az_host), rows.getChildAt(2));

        layoutContainer();
        // The same pixels the chain drew, with the bar sitting exactly on top of them.
        int keyboardTop = HEIGHT - KEYBOARD_PX;
        assertBand(R.id.apps_bar_az_row, keyboardTop - AZ_PX, keyboardTop);
        assertBand(R.id.apps_bar_indicator_band, keyboardTop - AZ_PX - BAND_PX - APPS_PX,
            keyboardTop - AZ_PX - APPS_PX);
        assertBand(R.id.apps_bar_viewpager, keyboardTop - AZ_PX - APPS_PX, keyboardTop - AZ_PX);
        assertBand(R.id.terminal_window_bar_host,
            keyboardTop - AZ_PX - BAND_PX - APPS_PX - STATUS_PX,
            keyboardTop - AZ_PX - BAND_PX - APPS_PX);

        assertFalse("it is not on the dock's sheet, so it keeps its own",
            activity.statusBarStandsOnTheDockPlank());
        assertEquals("and no line floats between the two sheets", 0, rows.getSeparatorCount());
    }

    @Test
    public void theWholeBottomStackStandsAboveTheKeyboardInEveryForm() {
        activity.applyEdgeStacks(bottom(Element.APPS, Element.STATUS, Element.AZ));
        View keyboard = activity.findViewById(R.id.inapp_keyboard_container);
        View statusBar = activity.findViewById(R.id.terminal_window_bar_host);

        // Docked: the keyboard is the stack's own bottom child and every band is over it.
        layoutContainer();
        assertTrue(topIn(container, rows) + rows.getHeight() <= topIn(container, keyboard));
        assertTrue(topIn(container, statusBar) + statusBar.getHeight()
            <= topIn(container, keyboard));
        assertEquals(APPS_PX + BAND_PX + STATUS_PX + AZ_PX, rows.getHeight());

        // Closed.
        keyboard.setVisibility(View.GONE);
        layoutContainer();
        assertEquals("keyboard down", HEIGHT, topIn(container, rows) + rows.getHeight());

        // Floating or split: the controller lifts the keyboard container out of the stack, and
        // the bands — the status bar with them — land on the stack's own bottom.
        ((ViewGroup) keyboard.getParent()).removeView(keyboard);
        layoutContainer();
        assertEquals("keyboard lifted out", HEIGHT, topIn(container, rows) + rows.getHeight());
        assertEquals(APPS_PX + BAND_PX + STATUS_PX + AZ_PX, rows.getHeight());
    }

    /**
     * The order the developer arranged — status bar, apps row, letters reading up from the dock's rim — with
     * the apps row carrying the air the dock gives its icons. Joined bands draw no line between
     * them, so what is left is the air: each band starts where the one before it ends, and the
     * gap between two bands' content is that air alone, measured from the band edges.
     */
    @Test
    public void everyBandStartsWhereTheOneBeforeItEndsAndTheGapBetweenContentIsAir() {
        int airTop = 17;
        int airBottom = 8;
        activity.findViewById(R.id.apps_bar_viewpager).setPadding(0, airTop, 0, airBottom);
        activity.applyEdgeStacks(bottom(Element.STATUS, Element.APPS, Element.AZ));
        layoutContainer();

        assertEquals(0, rows.getSeparatorCount());

        // Walking down the stack: the status bar, then the apps row's host, then the letters.
        int barBottom = topIn(rows, activity.findViewById(R.id.terminal_window_bar_host))
            + STATUS_PX;
        View appsHost = activity.findViewById(R.id.apps_bar_row_host);
        int hostTop = topIn(rows, appsHost);
        int hostBottom = hostTop + appsHost.getHeight();
        // The ticks are the row's own air on that side rather than its content, so the gap
        // between the bar and the icons reaches the icons, ticks and all.
        int iconsTop = topIn(rows, activity.findViewById(R.id.apps_bar_viewpager)) + airTop;
        int iconsBottom = topIn(rows, activity.findViewById(R.id.apps_bar_viewpager))
            + APPS_PX - airBottom;
        int lettersTop = topIn(rows, activity.findViewById(R.id.apps_bar_az_row));

        assertTrue("the row stands under the bar: " + hostTop, hostTop >= barBottom);
        assertEquals("the letters stand directly under the row", hostBottom, lettersTop);
        assertTrue("the icons keep their own air from the bar: " + iconsTop,
            iconsTop >= barBottom);
        assertTrue("and from the letters: " + iconsBottom, iconsBottom <= lettersTop);
    }

    // ------------------------------------------------- which side of the row the ticks stand on

    // ---------------------------------------------------------------- helpers

    /** Everything on the bottom edge, innermost (nearest the canvas) first — nothing anywhere else. */
    private static PlaceLayout bottomStack(Element... innermostFirst) {
        Map<Element, Slot> slots = new EnumMap<>(Element.class);
        for (int i = 0; i < innermostFirst.length; i++)
            slots.put(innermostFirst[i], new Slot(false, Edge.BOTTOM, innermostFirst.length - i));
        return new PlaceLayout(slots, PlaceLayout.KeyboardMode.RESIZE,
            PlaceLayout.KeyboardForm.DOCKED, 4, 4);
    }

    /** Everything on the bottom edge in the order given, outermost (on the dock's rim) last. */
    private static PlaceLayout bottom(Element... innermostFirst) {
        Map<Element, Slot> slots = new EnumMap<>(Element.class);
        slots.put(Element.STATUS, Slot.on(Edge.TOP, Element.STATUS));
        for (int i = 0; i < innermostFirst.length; i++)
            slots.put(innermostFirst[i], new Slot(false, Edge.BOTTOM, innermostFirst.length - i));
        return new PlaceLayout(slots, PlaceLayout.KeyboardMode.RESIZE,
            PlaceLayout.KeyboardForm.DOCKED, 4, 4);
    }

    private void show(int viewId, int heightPx) {
        View view = activity.findViewById(viewId);
        assertNotNull(view);
        view.setVisibility(View.VISIBLE);
        ViewGroup.LayoutParams params = view.getLayoutParams();
        params.height = heightPx;
        view.setLayoutParams(params);
    }

    private void layoutContainer() {
        container.measure(
            View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        container.layout(0, 0, WIDTH, HEIGHT);
    }

    private void assertBand(int viewId, int top, int bottom) {
        View view = activity.findViewById(viewId);
        int actualTop = topIn(container, view);
        assertEquals(view.getClass().getSimpleName() + " top", top, actualTop);
        assertEquals(view.getClass().getSimpleName() + " bottom", bottom,
            actualTop + view.getHeight());
    }

    /** A band's top inside the accessory stack, whatever host it now travels in. */
    private static int topIn(ViewGroup root, View view) {
        int top = 0;
        for (View at = view; at != root; ) {
            top += at.getTop();
            ViewParent parent = at.getParent();
            assertTrue(view + " is inside the accessory stack", parent instanceof View);
            at = (View) parent;
        }
        return top;
    }
}
