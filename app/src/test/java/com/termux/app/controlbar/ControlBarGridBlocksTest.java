package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.DockLayoutDefaults;
import com.termux.app.controlbar.dock.DockTestHomes;
import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.controlbar.dock.model.ControlBarToolOrder;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockGroup;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.controlbar.dock.model.MediaLook;
import com.termux.app.controlbar.dock.model.ReadingKind;
import com.termux.app.page.PaneKind;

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
 * The blocks of a layout the user changed stand in their cells on the grid (ADR 0051): the place
 * chip, the marks, the readings, the app deck and a Workspace's capsule draw, take touch and speak
 * where the layout put them. At mdpi a dp is a pixel.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class ControlBarGridBlocksTest {

    /** One cell of the shipped ten-cell grid, in units. */
    private static final int C = DockLayout.UNITS / 10;
    private static final int WIDTH = 388;
    /** One grid cell across at 388 px: the card's 6 px sides, ten cells. */
    private static final float CELL = (WIDTH - 2 * ControlBarView.SIDE_PAD_DP) / 10;

    private final List<String> heard = new ArrayList<>();
    /** What the Assistant's sign was last told to show, and how often one was drawn. */
    private DockAssistant.State shown;
    private int signs;
    private Activity activity;
    private ControlBarView view;

    @Before public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        view = new ControlBarView(activity, new ControlBarView.Listener() {
            @Override public void onMark(int index) { heard.add("mark " + index); }
            @Override public void onAssistantMark() { heard.add("assistant"); }
            @Override public DockAssistantSign assistantSign() {
                return new DockAssistantSign() {
                    @Override public void show(@NonNull DockAssistant.State state, int lit, long time, boolean still) { shown = state; }
                    @Override public long waitAt(long time) { return STILL; }
                    @Override public void draw(@NonNull android.graphics.Canvas canvas, float cx, float cy, float size, long time) { signs++; }
                };
            }
            @Override public void onTool(@NonNull ControlBarTool tool) { heard.add("tool " + tool); }
            @Override public void onPinnedApp(int index) { heard.add("app " + index); }
            @Override public void onPinnedAppHeld(int index, @NonNull android.graphics.Rect cell) { heard.add("held app " + index); }
            @Override public void onDockAct(@NonNull DockAct act, boolean hold) { heard.add("act " + act.value()); }
            @Override public boolean onAzRaise(float downRawX) { heard.add("az raise"); return true; }
            @Override public void onAzTrack(float rawX, float rawY) { heard.add("az track"); }
            @Override public void onAzRelease(float rawX, float rawY) { heard.add("az release"); }
            @Override public void onReading(@androidx.annotation.Nullable ReadingKind glyph) { heard.add("reading " + glyph); }
            @Override public int placeFirst() { return 0; }
            @Override public int placeLast() { return 4; }
            @Override public void onOverviewAsked() { heard.add("overview"); }
            @Override public boolean onPlaceLevel(int level) { heard.add("place " + level); return true; }
            @Override public boolean onQuickReplyClaims(java.util.Set<String> dotted, String start) {
                return dotted.contains(start);
            }
            @Override public boolean onQuickReplyOpen(java.util.Set<String> dotted, String start) {
                heard.add("reply " + start);
                return true;
            }
        });
    }

    private static float cellFrom(int cell) {
        return ControlBarView.SIDE_PAD_DP + cell * CELL;
    }

    private static DockItem tool(@NonNull ControlBarTool tool, int first) {
        return DockItem.button(DockButton.of(DockAct.action(ControlBarToolOrder.id(tool))), first * C, C);
    }

    private static DockItem key(@NonNull String name, int first) {
        return DockItem.button(DockButton.of(DockAct.key(name)), first * C, C);
    }

    /** A block {@code cells} of the ten cells wide from cell {@code first}. */
    private static DockItem blk(@NonNull DockBlock block, int first, int cells) {
        return DockItem.block(block, first * C, cells * C);
    }

    /** A group one line tall, {@code cells} cells wide from cell {@code first}. */
    private static DockGroup group(int line, int first, int cells) {
        return com.termux.app.controlbar.dock.TestGroups.group(line, first * C, cells * C);
    }

    private static DockRow row(@NonNull DockRow.Show show, DockItem... items) {
        return DockRow.of(show, true, Arrays.asList(items));
    }

    /** Home's shipped apps row: the deck, then Navigation and Search in a pill. */
    private static DockRow shippedAppsRow() {
        return DockTestHomes.home(true, false, false).rows().get(1);
    }

    private void pins(int count, String... dotted) {
        List<ControlBarView.PinnedApp> apps = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            apps.add(new ControlBarView.PinnedApp(new ColorDrawable(0xFF336699), "App " + i, "app" + i));
        }
        view.setPinnedApps(apps);
        view.setDotPackages(new java.util.HashSet<>(Arrays.asList(dotted)));
    }

    /** Shows {@code rows} as the layout over {@code shipped}, for {@code front}, laid out at its room. */
    private void show(@NonNull List<DockRow> rows, @NonNull DockLayout shipped, @NonNull ControlBarFront front) {
        ControlBarRows bar = ControlBarRows.of(front);
        view.setButtonRows(DockButtonRows.of(DockLayout.of(rows),
            ControlBarPlacement.Place.of(bar.home)));
        view.setRows(bar);
        lay();
    }

    private void lay() {
        float dp = view.layoutDp(false);
        int height = Float.isNaN(dp) ? Math.round(ControlBarPlacement.HOME_HEIGHT_DP) : Math.round(dp);
        view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, WIDTH, height);
    }

    private void tap(float x, float y) {
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 30, MotionEvent.ACTION_UP, x, y, 0));
    }

    private void swipe(float x0, float y0, float x1, float y1) {
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x0, y0, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE, (x0 * 2 + x1) / 3f,
            (y0 * 2 + y1) / 3f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_MOVE, x1, y1, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 30, MotionEvent.ACTION_UP, x1, y1, 0));
    }

    @Test public void thePlaceChipMovedToTheRightEndStandsThereAndSpeaks() {
        // Home's chip opens Overview: a node and a tap while that is on.
        view.setOverviewTapEnabled(true);
        List<DockRow> rows = new ArrayList<>();
        rows.add(row(DockRow.Show.KEYBOARD_DOWN, blk(DockBlock.CPU, 0, 3),
            blk(DockBlock.MARKS, 3, 5), blk(DockBlock.PLACE, 8, 2)));
        rows.add(shippedAppsRow());
        show(rows, DockTestHomes.home(true, false, false), ControlBarFront.home(3, 0));
        assertEquals(DockPlacement.Case.CHANGED, view.placement());

        RectF chip = view.zoneBounds(ControlBarRows.Zone.PLACE);
        assertFalse(chip.isEmpty());
        // In its two cells at the row's end, on the status row's centre line: the wide Workspaces
        // reel, at its own proportion centred in the span.
        assertTrue(chip.left >= cellFrom(8) - 0.5f);
        assertTrue(chip.right <= cellFrom(10) + 0.5f);
        assertEquals(4f + 16f, chip.centerY(), 0.5f);
        assertEquals(ControlBarView.BADGE_NODE, view.virtualViewAt(chip.centerX(), chip.centerY()));
        // The marks between the reading and the chip.
        RectF mark = view.zoneBounds(ControlBarRows.Zone.MARKS);
        assertFalse(mark.isEmpty());
        assertTrue(mark.left >= cellFrom(3) - 0.5f && mark.right <= cellFrom(8) + 0.5f);
        tap(mark.centerX(), mark.centerY());
        assertTrue(heard.toString(), heard.contains("mark 0"));
    }

    @Test public void theDeckNarrowedToFiveCellsHoldsItsPinsWithKeysBeside() {
        pins(9);
        List<DockRow> rows = new ArrayList<>();
        rows.add(DockTestHomes.home(true, false, false).rows().get(0));
        rows.add(com.termux.app.controlbar.dock.TestGroups.grouped(row(DockRow.Show.ALWAYS, blk(DockBlock.PINNED_APPS, 0, 5), key("esc", 5),
            key("tab", 6), tool(ControlBarTool.NAVIGATION, 8), tool(ControlBarTool.SEARCH, 9)), 0, group(0, 8, 2)));
        show(rows, DockTestHomes.home(true, false, false), ControlBarFront.home(1, 0));
        assertEquals(DockPlacement.Case.CHANGED, view.placement());
        assertTrue(view.deckShown());

        // Every pin of the page in front stands inside the deck's five cells.
        RectF first = view.zoneBounds(ControlBarRows.Zone.TOOLS);
        assertTrue(first.left >= cellFrom(0) - 0.5f);
        int shown = 0;
        for (float x = 1f; x < WIDTH; x += 2f) {
            if (view.virtualViewAt(x, first.centerY()) >= ControlBarView.APP_BASE
                && view.virtualViewAt(x, first.centerY()) < ControlBarView.APP_BASE + 100) {
                assertTrue("pin at " + x, x <= cellFrom(5));
                shown++;
            }
        }
        assertTrue(shown > 0);
        // Nine pins do not fit five cells: they page.
        assertTrue(view.appPageCount() > 1);
        // The keys stand beside the deck, in the deck's row (68 dp under the 32 dp status row).
        RectF esc = view.mButtonCells.get(0);
        assertEquals(cellFrom(5), esc.left, 0.5f);
        assertEquals(4f + 32f, esc.top, 0.5f);
        assertEquals(4f + 32f + 68f, esc.bottom, 0.5f);
        tap(first.centerX(), first.centerY());
        assertEquals(Collections.singletonList("app 0"), heard);
    }

    @Test public void marksRemovedLeaveNoMarksAndTheirRoomTakesNoMarkTouch() {
        List<DockRow> rows = new ArrayList<>();
        rows.add(row(DockRow.Show.KEYBOARD_DOWN, blk(DockBlock.PLACE, 0, 2),
            blk(DockBlock.CPU, 7, 3)));
        rows.add(shippedAppsRow());
        show(rows, DockTestHomes.home(true, false, false), ControlBarFront.home(3, 1));
        assertEquals(DockPlacement.Case.CHANGED, view.placement());
        assertTrue(view.zoneBounds(ControlBarRows.Zone.MARKS).isEmpty());
        tap(cellFrom(5), 4f + 22f);
        for (String each : heard) assertFalse(each, each.startsWith("mark"));
    }

    @Test public void theTerminalLayoutHoldingTheDeckShowsPinsWithTheirDots() {
        pins(3, "app1");
        view.setQuickReplyEnabled(true);
        // A Workspace row holding the place chip (the Terminal only set's), the pins in the row under it.
        DockLayout terminal = DockLayoutDefaults.terminalOnlyRow();
        List<DockRow> rows = new ArrayList<>(terminal.rows());
        rows.add(row(DockRow.Show.KEYBOARD_DOWN, blk(DockBlock.PINNED_APPS, 0, 10)));
        show(rows, terminal, ControlBarFront.workspace(1, PaneKind.SHELL, Arrays.asList(
            new ControlBarFront.Pane(1, PaneKind.SHELL), new ControlBarFront.Pane(2, PaneKind.SHELL)), 1));
        assertEquals(DockPlacement.Case.CHANGED, view.placement());
        assertTrue(view.deckShown());
        // The Workspace row keeps its capsule (the place) at its cells.
        RectF capsule = view.zoneBounds(ControlBarRows.Zone.PLACE);
        assertFalse(capsule.isEmpty());
        // At the card's side the card's padding is the capsule's air.
        assertEquals(cellFrom(0), capsule.left, 0.5f);
        assertTrue(capsule.right <= cellFrom(2) + 0.5f);
        // The pins, in the deck's row under it, speak as apps; the dotted one opens Quick reply.
        RectF first = view.zoneBounds(ControlBarRows.Zone.TOOLS);
        assertTrue(first.top >= 4f + 44f - 0.5f);
        assertEquals(ControlBarView.APP_BASE, view.virtualViewAt(first.centerX(), first.centerY()));
        float second = first.centerX() + first.width();
        assertEquals(ControlBarView.APP_BASE + 1, view.virtualViewAt(second, first.centerY()));
        swipe(second, first.centerY(), second, first.centerY() - 110f);
        assertTrue(heard.toString(), heard.contains("reply app1"));
        // The terminal's app search shows its matches in the deck.
        assertTrue(view.canShowSearchResults());
    }

    @Test public void searchMovedIntoAKeyRowKeepsItsSlideUpToTheAzRail() {
        view.setAzEnabled(true);
        List<DockRow> rows = new ArrayList<>();
        rows.add(row(DockRow.Show.ALWAYS, key("esc", 0), tool(ControlBarTool.SEARCH, 1)));
        rows.add(shippedAppsRow());
        show(rows, DockTestHomes.home(true, false, false), ControlBarFront.home(1, 0));
        assertEquals(DockPlacement.Case.CHANGED, view.placement());
        // The key row's Search is the first Search tool cell (the apps row holds the other).
        RectF search = view.zoneBounds(ControlBarRows.Zone.SEARCH);
        assertTrue(search.bottom <= 4f + 44f + 0.5f);
        assertEquals(cellFrom(1), search.left, 0.5f);
        long t = SystemClock.uptimeMillis();
        float x = search.centerX();
        float y = search.centerY();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE, x, y - 50f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_MOVE, x - 22f, y - 100f, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 30, MotionEvent.ACTION_UP, x - 22f, y - 100f, 0));
        // A slide, not a tap: the rail rises and tracks the finger; Search's tap never fires.
        assertEquals(Arrays.asList("az raise", "az track", "az track", "az release"), heard);
    }

    /**
     * The pinned apps beside a group of keys: the two capsules wear one height and one corner, and
     * the apps keep the Dock's gap from the group, so they never touch (pong, 12-11).
     */
    @Test public void theAppsAndAGroupBesideThemAreOneHeightAndApart() {
        pins(9);
        List<DockRow> rows = new ArrayList<>();
        rows.add(DockTestHomes.home(true, false, false).rows().get(0));
        rows.add(com.termux.app.controlbar.dock.TestGroups.grouped(row(DockRow.Show.ALWAYS,
            blk(DockBlock.PINNED_APPS, 0, 6), key("left", 6), key("right", 7),
            tool(ControlBarTool.SEARCH, 8), tool(ControlBarTool.KEYBOARD, 9)), 0,
            group(0, 6, 4)));
        show(rows, DockTestHomes.home(true, false, false), ControlBarFront.home(1, 0));
        assertTrue(view.deckShown());
        assertEquals(1, view.mButtonPills.size());
        AppDeckLayout.Geometry deck = view.deckGeometry();
        RectF shape = new RectF();
        float corner = DockButtonDrawer.pillShape(view.mButtonPills.get(0), DockButtonLook.PLATE_DP, shape);
        assertEquals("one top", deck.deckTop, shape.top, 0.01f);
        assertEquals("one bottom", deck.deckBottom, shape.bottom, 0.01f);
        assertEquals("one corner", deck.radiusPx, corner, 0.01f);
        assertEquals("the Dock's gap between them", ControlBarView.INNER_GAP_DP, shape.left - deck.deckRight, 0.5f);
        assertEquals("the apps start at the card's side", cellFrom(0), deck.plateLeft, 0.5f);

        // A new corner for the Dock, with no new layout: the group takes the apps' new corner.
        view.setCornerRadiusPx(deck.radiusPx + 10f);
        float again = DockButtonDrawer.pillShape(view.mButtonPills.get(0), DockButtonLook.PLATE_DP, shape);
        assertEquals("the corner follows", view.deckGeometry().radiusPx, again, 0.01f);
    }

    @Test public void aPillHoldingABlockIsDrawnBehindIt() {
        List<DockRow> rows = new ArrayList<>();
        rows.add(com.termux.app.controlbar.dock.TestGroups.grouped(row(DockRow.Show.ALWAYS, blk(DockBlock.PINNED_APPS, 0, 8),
            tool(ControlBarTool.SEARCH, 8), key("esc", 9)), 0, group(0, 0, 9)));
        show(rows, DockTestHomes.home(true, false, false), ControlBarFront.home(1, 0));
        assertEquals(DockPlacement.Case.CHANGED, view.placement());
        assertEquals(1, view.mButtonPills.size());
        RectF pill = view.mButtonPills.get(0);
        // A plate is drawn the item air in from a neighbour's side, none at the card's side.
        assertEquals(cellFrom(0), pill.left, 0.5f);
        assertEquals(cellFrom(9) - DockButtonRows.ITEM_AIR_DP, pill.right, 0.5f);
    }

    /**
     * Home's Dock is as deep under the app deck as the card's padding and the deck's inset, square
     * (Docked) or not (Floating).
     */
    @Test public void homesAppDeckKeepsItsPaddingUnderIt() {
        pins(4);
        DockLayout shipped = DockTestHomes.home(true, false, false);
        List<DockRow> grid = new ArrayList<>();
        DockRow status = shipped.rows().get(0);
        grid.add(DockRow.of(status.show(), false, status.itemsOf(0)));
        grid.add(shipped.rows().get(1));
        for (boolean flush : new boolean[] {true, false}) {
            view.setFlush(flush ? ControlBarPlacement.FlushEdge.BOTTOM : ControlBarPlacement.FlushEdge.NONE);
            show(grid, shipped, ControlBarFront.home(3, 0));
            assertEquals(DockPlacement.Case.CHANGED, view.placement());
            float under = view.getHeight() - view.deckGeometry().deckBottom;
            assertEquals((flush ? "docked" : "floating") + ": under " + under,
                ControlBarPlacement.PAD_DP + AppDeckLayout.INSET_DP + DockButtonRows.ITEM_AIR_DP, under, 0.01f);
        }
    }

    private static final DockBlock[] ITEM_BLOCKS = {DockBlock.CPU, DockBlock.MEMORY, DockBlock.BATTERY,
        DockBlock.TEXT_SIZE, DockBlock.CLOCK};
    private static final int[] ITEM_FIRST = {2, 4, 5, 7, 8};
    private static final int[] ITEM_WIDTH = {2, 1, 2, 1, 2};

    /** A Home whose first row is the place chip and five status items, over the shipped apps row. */
    /**
     * CPU, memory and weather grouped one cell each: the plate's pad comes first, so the line shrinks or drops its % to fit, never grows, and
     * its items still share one size; the items at the plate's ends draw clear of its curve.
     */
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test public void groupedNarrowReadingsGiveThePadFirstAndShareOneSize() {
        float[] alone = narrowReadingsScales(false);
        float[] grouped = narrowReadingsScales(true);
        for (int i = 0; i < 3; i++) {
            assertTrue("item " + i + " never grows", grouped[i] <= alone[i] + 1e-4f);
        }
        assertEquals("CPU and memory share the line's size", grouped[0], grouped[1], 1e-4f);
        StatusItemCells.Cell first = view.mStatusItems.get(0);
        StatusItemCells.Cell last = view.mStatusItems.get(2);
        assertTrue("the first item starts past the curve", first.drawn.left > first.rect.left);
        assertTrue("the last item ends before the curve", last.drawn.right < last.rect.right);
    }

    /** A bar draws again for the readings its own items show, not for each one that moves. */
    @Test public void aBarRedrawsOnlyForTheReadingsItShows() {
        ReadingGlyphs glyphs = new ReadingGlyphs();
        glyphs.setItems(true);
        glyphs.update(10, 20, 30, false, "21\u00b0");
        view.setReadingGlyphs(glyphs);
        com.termux.app.statusbar.WeatherController.Weather weather = new com.termux.app.statusbar.WeatherController.Weather();
        weather.valid = true;
        weather.currentCode = 0;
        java.util.Calendar now = java.util.Calendar.getInstance();
        view.setDockWeather(DockWeather.of(view.getContext(), weather, false, now));
        List<DockRow> rows = new ArrayList<>();
        rows.add(row(DockRow.Show.KEYBOARD_DOWN, blk(DockBlock.WEATHER, 2, 3)));
        rows.add(shippedAppsRow());
        show(rows, DockTestHomes.home(true, false, false), ControlBarFront.home(3, 0));
        android.graphics.Canvas canvas = new android.graphics.Canvas(android.graphics.Bitmap.createBitmap(
            view.getWidth(), view.getHeight(), android.graphics.Bitmap.Config.ARGB_8888));
        view.draw(canvas);
        assertFalse("drawn", view.isDirty());

        glyphs.update(55, 66, 29, true, "21\u00b0");
        view.setReadingGlyphs(glyphs);
        view.setDockWeather(DockWeather.of(view.getContext(), weather, false, now));
        assertFalse("no processor here, and the same weather again", view.isDirty());

        glyphs.update(55, 66, 29, true, "22\u00b0");
        view.setReadingGlyphs(glyphs);
        assertTrue("another temperature", view.isDirty());
        view.draw(canvas);
        weather.currentCode = 61;
        view.setDockWeather(DockWeather.of(view.getContext(), weather, false, now));
        assertTrue("another sky", view.isDirty());
    }

    /** The line scale of each of three one-cell readings drawn, then 1 when they drop their unit. */
    private float[] narrowReadingsScales(boolean grouped) {
        ReadingGlyphs glyphs = new ReadingGlyphs();
        glyphs.update(100, 100, 100, false, "-12\u00b0");
        view.setReadingGlyphs(glyphs);
        DockRow row = row(DockRow.Show.KEYBOARD_DOWN, blk(DockBlock.CPU, 2, 1), blk(DockBlock.MEMORY, 3, 1),
            blk(DockBlock.WEATHER, 4, 1));
        if (grouped) row = com.termux.app.controlbar.dock.TestGroups.grouped(row, 0, group(0, 2, 3));
        List<DockRow> rows = new ArrayList<>();
        rows.add(row);
        rows.add(shippedAppsRow());
        show(rows, DockTestHomes.home(true, false, false), ControlBarFront.home(3, 0));
        android.graphics.Canvas canvas = new android.graphics.Canvas(android.graphics.Bitmap.createBitmap(
            view.getWidth(), view.getHeight(), android.graphics.Bitmap.Config.ARGB_8888));
        view.draw(canvas);
        assertEquals(3, view.mStatusItems.count());
        float[] out = new float[4];
        for (int i = 0; i < 3; i++) out[i] = view.mStatusItems.get(i).line.scale;
        out[3] = view.mStatusItems.get(0).line.bare ? 1f : 0f;
        return out;
    }

    private void showStatusItems() {
        pins(4);
        List<DockItem> items = new ArrayList<>();
        items.add(blk(DockBlock.PLACE, 0, 2));
        for (int i = 0; i < ITEM_BLOCKS.length; i++) {
            items.add(blk(ITEM_BLOCKS[i], ITEM_FIRST[i], ITEM_WIDTH[i]));
        }
        List<DockRow> rows = new ArrayList<>();
        rows.add(DockRow.of(DockRow.Show.KEYBOARD_DOWN, true, items));
        rows.add(shippedAppsRow());
        show(rows, DockTestHomes.home(true, false, false), ControlBarFront.home(3, 0));
        assertEquals(DockPlacement.Case.CHANGED, view.placement());
    }

    /** Each status item stands in the cells its layout gives it; no readings cluster is drawn beside them. */
    @Test public void statusItemsStandEachInTheirOwnCells() {
        showStatusItems();
        assertEquals(ITEM_BLOCKS.length, view.mStatusItems.count());
        for (int i = 0; i < ITEM_BLOCKS.length; i++) {
            StatusItemCells.Cell cell = view.mStatusItems.get(i);
            String what = ITEM_BLOCKS[i].id() + " " + cell.rect;
            assertEquals(what, ITEM_BLOCKS[i], cell.block);
            assertTrue(what, cell.rect.left >= cellFrom(ITEM_FIRST[i]) - 0.5f);
            assertTrue(what, cell.rect.right <= cellFrom(ITEM_FIRST[i] + ITEM_WIDTH[i]) + 0.5f);
            assertTrue(what, cell.rect.width() > CELL * ITEM_WIDTH[i] / 2f);
        }
    }

    /** A tap on the Text size item switches the terminal's text size; a reading's tap is its popover's. */
    @Test public void aTapOnTheTextSizeItemSwitchesTheSize() {
        showStatusItems();
        RectF size = view.mStatusItems.get(3).rect;
        tap(size.centerX(), size.centerY());
        assertTrue(heard.toString(), heard.contains("act terminal.font_size_toggle_compact"));
        heard.clear();
        RectF cpu = view.mStatusItems.get(0).rect;
        tap(cpu.centerX(), cpu.centerY());
        assertFalse(heard.toString(), heard.toString().contains("act "));
    }

    /** A picture of the status items (build/reports/status-items). */
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test public void picturesOfTheStatusItems() throws java.io.IOException {
        com.termux.app.testing.ReportRenders.assumeRequested();
        ReadingGlyphs glyphs = new ReadingGlyphs();
        glyphs.update(42, 61, 87, false, "21\u00b0");
        glyphs.updateExtras(33, new com.termux.app.statusbar.TopPaneMediaState("pkg", "A song", "An artist", "Player", null, 0L, 0L, true));
        view.setReadingGlyphs(glyphs);
        showStatusItems();
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(view.getWidth(), view.getHeight(),
            android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(bitmap);
        canvas.drawColor(0xFF20242C);
        view.draw(canvas);
        java.io.File dir = new java.io.File("build/reports/status-items");
        dir.mkdirs();
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(new java.io.File(dir, "status-items.png"))) {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    private RectF showSquareReel() {
        List<DockRow> rows = new ArrayList<>();
        rows.add(row(DockRow.Show.KEYBOARD_DOWN, blk(DockBlock.PLACE, 0, 1),
            blk(DockBlock.CPU, 5, 5)));
        rows.add(shippedAppsRow());
        show(rows, DockTestHomes.home(true, false, false), ControlBarFront.home(3, 0));
        assertEquals(DockPlacement.Case.CHANGED, view.placement());
        RectF reel = view.zoneBounds(ControlBarRows.Zone.PLACE);
        assertFalse(reel.isEmpty());
        // One cell, one line: the reel fills them, the item air in from each edge.
        assertEquals(32f - 2 * DockButtonRows.ITEM_AIR_DP, reel.height(), 0.5f);
        return reel;
    }

    /** Whichever way it goes, a finger that moved is no hold, however slow. */
    @Test public void aSlowSlideAcrossTheReelIsNoHold() {
        // A hold is only timed on a view in a window.
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(WIDTH, 200));
        view.setOverviewTapEnabled(true);
        RectF reel = showSquareReel();
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, reel.centerX(), reel.centerY(), 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 100, MotionEvent.ACTION_MOVE, reel.centerX() + 60f, reel.centerY(), 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            android.view.ViewConfiguration.getLongPressTimeout() + 50, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertEquals(Collections.emptyList(), heard);
    }

    @Test public void aReelOneCellWideAndTwoLinesTallStandsBothLinesTall() {
        // Home and Workspaces in one cell, two lines tall: the narrow cell no longer caps its height.
        List<DockRow> rows = new ArrayList<>();
        rows.add(new DockRow(Collections.singletonList(Collections.singletonList(blk(DockBlock.PLACE, 0, 1).withHeight(2))),
            DockRow.Show.KEYBOARD_DOWN, true, 2));
        rows.add(shippedAppsRow());
        show(rows, DockTestHomes.home(true, false, false), ControlBarFront.home(3, 0));
        float band = DockButtonRows.of(DockLayout.of(rows), ControlBarPlacement.Place.HOME).gridRowDp(false, 0);
        RectF reel = view.zoneBounds(ControlBarRows.Zone.PLACE);
        assertFalse(reel.isEmpty());
        assertEquals(band - 2 * DockButtonRows.ITEM_AIR_DP, reel.height(), 0.5f);
        assertTrue("within its cell", reel.width() <= cellFrom(1) - cellFrom(0) + 0.5f);
        // The front place's next neighbour stands further down a taller reel, and a tap on it goes there.
        tap(reel.centerX(), reel.centerY() + 26f * reel.height() / 76f);
        assertEquals(Arrays.asList("place 1"), heard);
    }

    @Test public void aReelInTheDocksCornerIsConcentricWithIt() {
        // The developer's Dock (2026-12-12): Home and Workspaces one cell wide, two lines tall, in
        // the top right cell. Its corner is the card's less its gap from the card's edge.
        List<DockRow> rows = new ArrayList<>();
        rows.add(new DockRow(Collections.singletonList(Collections.singletonList(blk(DockBlock.PLACE, 9, 1).withHeight(2))),
            DockRow.Show.KEYBOARD_DOWN, true, 2));
        rows.add(shippedAppsRow());
        show(rows, DockTestHomes.home(true, false, false), ControlBarFront.home(3, 0));
        for (float card : new float[] {12f, 20f, 28f}) {
            view.setCornerRadiusPx(card);
            RectF reel = view.zoneBounds(ControlBarRows.Zone.PLACE);
            assertFalse(reel.isEmpty());
            float expected = ControlBarPlacement.pieceCornerPx(card,
                Math.min(reel.width(), reel.height()), 1f);
            assertEquals("card " + card, expected, view.mReelDrawer.cornerPx(), 0.01f);
        }
    }

    @Test public void aTapOnTheReelsNeighbourGoesToThatPlace() {
        RectF reel = showSquareReel();
        // Home is in front; the next station stands a little below its centre.
        tap(reel.centerX(), reel.centerY() + 17f * reel.height() / 40f);
        assertEquals(Arrays.asList("place 1"), heard);
    }

    @Test public void aDragOnTheReelChangesThePlaceOnlyWhenItIsLetGo() {
        RectF reel = showSquareReel();
        long t = SystemClock.uptimeMillis();
        float unit = reel.height() / 40f;
        float x = reel.centerX();
        float y = reel.centerY();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE, x, y - 30f * unit, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_MOVE, x, y - 55f * unit, 0));
        assertTrue(heard.toString(), heard.isEmpty());
        view.onTouchEvent(MotionEvent.obtain(t, t + 30, MotionEvent.ACTION_UP, x, y - 55f * unit, 0));
        // 55 design px is two stations (27 each, rounded).
        assertEquals(Arrays.asList("place 2"), heard);
    }

    @Test public void aDragOnATallNarrowReelTurnsOneStationPerItsOwnLength() {
        List<DockRow> rows = new ArrayList<>();
        rows.add(new DockRow(Collections.singletonList(Collections.singletonList(blk(DockBlock.PLACE, 0, 1).withHeight(2))),
            DockRow.Show.KEYBOARD_DOWN, true, 2));
        rows.add(shippedAppsRow());
        show(rows, DockTestHomes.home(true, false, false), ControlBarFront.home(3, 0));
        RectF reel = view.zoneBounds(ControlBarRows.Zone.PLACE);
        // The stations spread along the reel's whole height: a drag turns by that length, not the width's.
        float along = reel.height() / 76f;
        long t = SystemClock.uptimeMillis();
        float x = reel.centerX();
        float y = reel.centerY();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE, x, y - 30f * along, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_MOVE, x, y - 55f * along, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 30, MotionEvent.ACTION_UP, x, y - 55f * along, 0));
        assertEquals(Arrays.asList("place 2"), heard);
    }

    @Test public void aTapOnTheFrontStationIsLeftToTheChip() {
        RectF reel = showSquareReel();
        tap(reel.centerX(), reel.centerY());
        assertTrue(heard.toString(), heard.isEmpty());
    }

    /** The Place block alone is the Workspaces reel, which holds no pips:the marks draw theirs in their own row. */
    @Test public void workspacePipsStandInTheMarksRowBesideTheReelInEitherRowOrder() {
        DockLayout terminal = DockLayoutDefaults.terminal();
        ControlBarFront front = ControlBarFront.workspace(1, PaneKind.SHELL, Arrays.asList(
            new ControlBarFront.Pane(1, PaneKind.SHELL), new ControlBarFront.Pane(2, PaneKind.SHELL)), 1);
        DockRow place = row(DockRow.Show.ALWAYS, blk(DockBlock.PLACE, 0, 4), key("esc", 9));
        DockRow marks = row(DockRow.Show.ALWAYS, blk(DockBlock.MARKS, 0, 10));
        for (int order = 0; order < 2; order++) {
            show(order == 0 ? Arrays.asList(place, marks) : Arrays.asList(marks, place), terminal, front);
            assertEquals(DockPlacement.Case.CHANGED, view.placement());
            RectF reel = view.zoneBounds(ControlBarRows.Zone.PLACE);
            RectF pip = view.zoneBounds(ControlBarRows.Zone.MARKS);
            assertFalse(reel.isEmpty());
            assertFalse("no capsule beside the reel", view.workspaceCapsuleShown());
            assertFalse(pip.isEmpty());
            String where = "order " + order + ": pip " + pip + " reel " + reel;
            assertFalse(where, reel.contains(pip.centerX(), pip.centerY()));
            // Touch and the screen reader find the pip where it is drawn.
            int node = view.virtualViewAt(pip.centerX(), pip.centerY());
            assertTrue(where + " node " + node, node >= 0 && node < ControlBarView.TOOL_BASE);
            assertEquals(where, ControlBarView.BADGE_NODE, view.virtualViewAt(reel.centerX(), reel.centerY()));
        }
    }

    /** What a finger finds along the row at {@code y}, each thing once, left to right. */
    private List<Integer> along(float y) {
        List<Integer> found = new ArrayList<>();
        for (float x = ControlBarView.SIDE_PAD_DP; x < WIDTH - ControlBarView.SIDE_PAD_DP; x += 0.5f) {
            int node = view.virtualViewAt(x, y);
            if (node >= 0 && !found.contains(node)) found.add(node);
        }
        return found;
    }

    private static ControlBarFront windows(int count, int lit, boolean ai) {
        List<ControlBarFront.Pane> panes = new ArrayList<>();
        for (int i = 0; i < count; i++) panes.add(new ControlBarFront.Pane(i + 1, PaneKind.SHELL));
        return ControlBarFront.workspace(2, count == 0 ? null : PaneKind.SHELL, panes, count == 0 ? -1 : lit + 1).withAiPage(ai);
    }

    /**
     * The Assistant stands before a Workspace's windows, and one spot leads to it however many they are, in every item
     * that holds a window and a "+n" after it. It stands as far from them as they do from each other; before one that
     * shows its name, in the middle between that and what comes before the item.
     */
    @Test public void theAssistantsIconStandsBeforeTheWindowsAndTakesItsRoomFromThem() {
        DockLayout terminal = DockLayoutDefaults.terminal();
        for (int cells : new int[] {3, 4, 7, 10}) {
            float spot = Float.NaN;
            for (int count : new int[] {0, 1, 2, 5, 12}) {
                int lit = Math.max(0, count - 1);
                List<DockRow> rows = Collections.singletonList(row(DockRow.Show.ALWAYS, blk(DockBlock.MARKS, 0, cells)));
                String where = cells + " cells, " + count + " windows";
                show(rows, terminal, windows(count, lit, true));
                float y = 8f + 22f;
                List<Integer> with = along(y);
                assertEquals(where, ControlBarView.ASSISTANT_NODE, (int) with.get(0));
                assertEquals(where, "Assistant page", view.labelOf(ControlBarView.ASSISTANT_NODE).toString());
                List<Float> stands = new ArrayList<>();
                for (float x = 0f; x < WIDTH; x += 0.5f) {
                    if (view.virtualViewAt(x, y) == ControlBarView.ASSISTANT_NODE) stands.add(x);
                }
                float from = stands.get(0), to = stands.get(stands.size() - 1), middle = (from + to) / 2f;
                if (Float.isNaN(spot)) spot = middle;
                assertTrue(where + ": its spot is in " + from + " to " + to, from < spot && spot < to);
                if (count > 0) {
                    float[] first = spanOf(with.get(1), y), second = with.size() > 2 && with.get(2) < ControlBarView.TOOL_BASE ? spanOf(with.get(2), y) : null;
                    if (first[1] - first[0] >= WindowPips.TAB_LEAST_DP - 1f) {
                        float before = middle - (ControlBarView.SIDE_PAD_DP - StatusRun.GAP_DP), after = first[0] + PageSegments.TRACK_PAD_DP - middle;
                        assertEquals(where + ": in the middle of its room", before, after, 1f);
                    } else if (second != null) {
                        // A window's touches reach into the gap beside it.
                        assertEquals(where + ": all as far apart", (second[0] + second[1] - first[0] - first[1]) / 2f, (first[0] + first[1]) / 2f - middle, ControlBarView.MARK_GAP_DP);
                    }
                }
                if (count > 0) assertTrue(where + " shows the window in front: " + with, with.contains(lit));
                assertEquals(where + ": the icon and the windows each have a place of their own", with.size() - 1,
                    view.zoneBounds(ControlBarRows.Zone.MARKS).isEmpty() ? 0 : with.stream().filter(n -> n < ControlBarView.TOOL_BASE).count());
                for (float x = ControlBarView.SIDE_PAD_DP; x < cellFrom(cells); x += 3f) {
                    if (view.virtualViewAt(x, y) != ControlBarView.ASSISTANT_NODE) continue;
                    heard.clear();
                    tap(x, y);
                    assertEquals(where + " at " + x, Collections.singletonList("assistant"), heard);
                }
                show(rows, terminal, windows(count, lit, false));
                assertFalse(where, along(y).contains(ControlBarView.ASSISTANT_NODE));
                org.junit.Assert.assertNull(where, view.labelOf(ControlBarView.ASSISTANT_NODE));
            }
        }
    }

    /** With no widget of the Assistant's in the Dock, Open windows alone says how its job goes: in a Workspace and on Home. */
    @Test public void theAssistantsIconSaysHowItsJobGoes() {
        List<DockRow> rows = Collections.singletonList(row(DockRow.Show.ALWAYS, blk(DockBlock.MARKS, 0, 7)));
        for (boolean home : new boolean[] {false, true}) {
            show(rows, DockLayoutDefaults.terminal(), home ? ControlBarFront.home(2, 0, true, false) : windows(2, 0, true));
            for (DockAssistant.State state : new DockAssistant.State[] {DockAssistant.State.WORKS, DockAssistant.State.DONE, DockAssistant.State.REST}) {
                view.setAssistant(new DockAssistant(state, false));
                signs = 0;
                view.draw(new android.graphics.Canvas(android.graphics.Bitmap.createBitmap(WIDTH, 120, android.graphics.Bitmap.Config.ARGB_8888)));
                assertEquals(state, shown);
                assertEquals(1, signs);
                assertEquals(new DockAssistant(state, false).spokenOn(activity, "Assistant page"),
                    view.labelOf(home ? 0 : ControlBarView.ASSISTANT_NODE).toString());
            }
        }
    }

    /** Two lines tall the windows are cards, and the icon keeps to its own size before them. */
    @Test public void beforeCardsTheAssistantsIconKeepsItsSmallPlace() {
        for (int count : new int[] {0, 1, 3}) {
            show(Collections.singletonList(row(DockRow.Show.ALWAYS, blk(DockBlock.MARKS, 0, 10).withHeight(2)).withLines(2)), DockLayoutDefaults.terminal(), windows(count, 0, true));
            float[] icon = spanOf(ControlBarView.ASSISTANT_NODE, view.getHeight() / 2f);
            assertTrue(count + " windows: " + icon[0] + " to " + icon[1], icon[1] - icon[0] <= PageSegments.HEIGHT_DP + StatusRun.GAP_DP);
        }
    }

    /** From where to where along {@code y} a touch is {@code node}'s. */
    private float[] spanOf(int node, float y) {
        float[] span = {Float.NaN, Float.NaN};
        for (float x = 0f; x < WIDTH; x += 0.5f) {
            if (view.virtualViewAt(x, y) != node) continue;
            if (Float.isNaN(span[0])) span[0] = x;
            span[1] = x;
        }
        return span;
    }

    @Test public void downASideDockTheAssistantsIconStandsOverTheWindows() {
        view.setForm(ControlBarForm.RAIL);
        List<DockRow> rows = Collections.singletonList(row(DockRow.Show.ALWAYS, blk(DockBlock.MARKS, 0, 6)));
        for (boolean ai : new boolean[] {true, false}) {
            ControlBarRows bar = ControlBarRows.of(windows(3, 1, ai));
            view.setButtonRows(DockButtonRows.of(DockLayout.of(rows), ControlBarPlacement.Place.of(false)));
            view.setRows(bar);
            int width = Math.round(view.railDp(false));
            view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY));
            view.layout(0, 0, width, 388);
            List<Integer> found = new ArrayList<>();
            for (float y = 0f; y < 388f; y += 0.5f) {
                int node = view.virtualViewAt(width / 2f, y);
                if (node >= 0 && !found.contains(node)) found.add(node);
            }
            assertEquals(ai ? Arrays.asList(ControlBarView.ASSISTANT_NODE, 0, 1, 2) : Arrays.asList(0, 1, 2), found);
        }
    }

    /** Beside the icon neither the window nor the "+n" would keep its room: the item shows its windows alone. */
    @Test public void anItemTooNarrowForBothKeepsTheWindowsHoweverManyTheyAre() {
        for (int cells : new int[] {1, 2}) {
            List<DockRow> rows = Collections.singletonList(row(DockRow.Show.ALWAYS, blk(DockBlock.MARKS, 0, cells)));
            for (int count : new int[] {1, 2, 5}) {
                show(rows, DockLayoutDefaults.terminal(), windows(count, 0, true));
                List<Integer> with = along(8f + 22f);
                show(rows, DockLayoutDefaults.terminal(), windows(count, 0, false));
                assertEquals(cells + " cells, " + count + " windows", along(8f + 22f), with);
                assertTrue(with.contains(0));
            }
        }
    }

    @Test public void theStripKeepsNothingOfARemovedCapsule() {
        DockLayout terminal = DockLayoutDefaults.terminal();
        ControlBarFront front = ControlBarFront.workspace(1, PaneKind.SHELL, Arrays.asList(
            new ControlBarFront.Pane(1, PaneKind.SHELL), new ControlBarFront.Pane(2, PaneKind.SHELL)), 1);
        DockRow place = row(DockRow.Show.ALWAYS, blk(DockBlock.PLACE, 0, 4), key("esc", 9));
        DockRow marks = row(DockRow.Show.ALWAYS, blk(DockBlock.MARKS, 0, 10));
        // The capsule in the second row, the marks row first, then the capsule's row gone.
        show(Arrays.asList(marks, place), terminal, front);
        assertFalse(view.zoneBounds(ControlBarRows.Zone.PLACE).isEmpty());
        show(Collections.singletonList(marks), terminal, front);
        assertTrue(view.zoneBounds(ControlBarRows.Zone.PLACE).isEmpty());
        RectF pip = view.zoneBounds(ControlBarRows.Zone.MARKS);
        assertFalse(pip.isEmpty());
        // The marks row is the only row: the strip stands in it, not where the capsule was.
        float rowBottom = view.contentTopPx() + 8f + 44f;
        assertTrue("pip " + pip, pip.bottom <= rowBottom + 0.5f);
        // With no marks block at all, nothing of the strip is left to touch.
        show(Collections.singletonList(row(DockRow.Show.ALWAYS, key("esc", 0))), terminal, front);
        assertTrue(view.zoneBounds(ControlBarRows.Zone.MARKS).isEmpty());
    }

    @Test public void layoutChangeCancelsToolAndPinGestures() {
        DockLayout shipped = DockTestHomes.home(true, false, false);
        // A row swap under a finger on a tool: Search at cell 1, then Navigation there.
        List<DockRow> first = Collections.singletonList(row(DockRow.Show.ALWAYS, key("esc", 0),
            tool(ControlBarTool.SEARCH, 1)));
        List<DockRow> second = Collections.singletonList(row(DockRow.Show.ALWAYS, key("tab", 0),
            tool(ControlBarTool.NAVIGATION, 1)));
        show(first, shipped, ControlBarFront.home(1, 0));
        RectF tool = new RectF(view.zoneBounds(ControlBarRows.Zone.SEARCH));
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, tool.centerX(), tool.centerY(), 0));
        view.setButtonRows(DockButtonRows.of(DockLayout.of(second)));
        lay();
        view.onTouchEvent(MotionEvent.obtain(t, t + 30, MotionEvent.ACTION_UP, tool.centerX(), tool.centerY(), 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS);
        assertTrue(heard.toString(), heard.isEmpty());

        // A pin held down, then the Dock becomes empty: no release, no pending hold.
        pins(3);
        List<DockRow> deck = Collections.singletonList(row(DockRow.Show.ALWAYS,
            blk(DockBlock.PINNED_APPS, 0, 10)));
        show(deck, shipped, ControlBarFront.home(1, 0));
        RectF pin = new RectF(view.zoneBounds(ControlBarRows.Zone.TOOLS));
        t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, pin.centerX(), pin.centerY(), 0));
        view.setButtonRows(DockButtonRows.of(DockLayout.of(Collections.<DockRow>emptyList())));
        assertEquals(DockPlacement.Case.EMPTY, view.placement());
        org.robolectric.shadows.ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS);
        view.onTouchEvent(MotionEvent.obtain(t, t + 30, MotionEvent.ACTION_UP, pin.centerX(), pin.centerY(), 0));
        assertTrue(heard.toString(), heard.isEmpty());

        // The same pin a second time, with the deck back: a press runs again.
        show(deck, shipped, ControlBarFront.home(1, 0));
        tap(pin.centerX(), pin.centerY());
        assertEquals(Collections.singletonList("app 0"), heard);
    }

    /** An icon dragged on edit mode's miniature passes over the Dock and is not dropped into it. */
    @Test public void theDeckTakesNoIconWhileItIsEdited() {
        activity.setContentView(view, new android.view.ViewGroup.LayoutParams(WIDTH, 200));
        pins(3);
        List<DockRow> rows = new ArrayList<>();
        rows.add(row(DockRow.Show.ALWAYS, blk(DockBlock.PINNED_APPS, 0, 5), key("esc", 5)));
        show(rows, DockTestHomes.home(true, false, false), ControlBarFront.home(1, 0));
        assertTrue(view.deckTakes());

        view.setEditing(true);
        assertFalse(view.deckTakes());
        view.setEditing(false);
        assertTrue(view.deckTakes());
    }

    @Test public void narrowDeckRejectsDropsOverAdjacentCells() {
        activity.setContentView(view, new android.view.ViewGroup.LayoutParams(WIDTH, 200));
        pins(3);
        List<DockRow> rows = new ArrayList<>();
        rows.add(row(DockRow.Show.ALWAYS, blk(DockBlock.PINNED_APPS, 0, 5), key("esc", 5),
            key("tab", 6)));
        show(rows, DockTestHomes.home(true, false, false), ControlBarFront.home(1, 0));
        assertEquals(DockPlacement.Case.CHANGED, view.placement());
        assertTrue(view.deckTakes());
        int[] at = new int[2];
        view.getLocationOnScreen(at);
        RectF esc = view.mButtonCells.get(0);
        RectF pin = view.zoneBounds(ControlBarRows.Zone.TOOLS);
        float rawY = at[1] + view.contentTopPx() + pin.centerY();
        com.termux.app.launcher.items.Payload app = new com.termux.app.launcher.items.Payload.App(
            new com.termux.app.launcher.model.AppRef("pkg.new", "pkg.new.Main"));
        // Over Esc, beside the deck: not the deck's.
        assertFalse(view.overDeck(at[0] + esc.centerX(), rawY));
        assertFalse(view.deckTarget().hover(app, at[0] + esc.centerX(), rawY));
        // The same drop inside the deck lands.
        assertTrue(view.overDeck(at[0] + pin.centerX(), rawY));
        assertTrue(view.deckTarget().hover(app, at[0] + pin.centerX(), rawY));
    }

    private RectF[] parts() {
        return new RectF[] {view.zoneBounds(ControlBarRows.Zone.PLACE),
            view.zoneBounds(ControlBarRows.Zone.MARKS), view.zoneBounds(ControlBarRows.Zone.TOOLS),
            view.zoneBounds(ControlBarRows.Zone.NAVIGATION), view.zoneBounds(ControlBarRows.Zone.SEARCH)};
    }

    /** The system's animator duration scale (hidden API, reached by reflection as the framework's tests do). */
    private static void durationScale(float scale) {
        try {
            android.animation.ValueAnimator.class.getMethod("setDurationScale", float.class).invoke(null, scale);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    @Test public void theReelJumpsWithoutASettleWhenAnimatorsAreOff() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(WIDTH, 100));
        float scale = android.animation.ValueAnimator.getDurationScale();
        try {
            for (int pass = 0; pass < 2; pass++) {
                boolean off = pass == 1;
                durationScale(off ? 0f : 1f);
                List<DockRow> rows = new ArrayList<>();
                rows.add(row(DockRow.Show.KEYBOARD_DOWN, blk(DockBlock.PLACE, 0, 1),
                    blk(DockBlock.CPU, 5, 5)));
                rows.add(shippedAppsRow());
                DockLayout shipped = DockTestHomes.home(true, false, false);
                show(rows, shipped, ControlBarFront.home(3, 0));
                // Another Workspace comes in front while the bar is on screen.
                ControlBarFront front = ControlBarFront.workspace(2, PaneKind.SHELL, Arrays.asList(
                    new ControlBarFront.Pane(1, PaneKind.SHELL)), 1);
                show(rows, shipped, front);
                if (off) {
                    assertFalse("animators off: the reel stands at its place", view.reelMoving());
                    assertEquals(2f, view.reelPosition(), 0f);
                } else {
                    assertTrue("animators on: the reel travels", view.reelMoving());
                }
            }
        } finally {
            durationScale(scale);
        }
    }

    /** Now playing with its scrolling title: a tap opens its card, a hold plays or pauses; with its buttons a tap does. */
    @Test public void aTapOnAScrollingTitleOpensItsCardAndAHoldPauses() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(WIDTH, 200));
        List<Boolean> asked = new ArrayList<>();
        com.termux.app.statusbar.TopPaneFeed.setControls(new com.termux.app.statusbar.TopPaneFeed.Controls() {
            @Override public boolean skipPrevious() { return false; }
            @Override public boolean togglePlayPause(boolean play) { return asked.add(play); }
            @Override public boolean skipNext() { return false; }
            @Override public void resyncMedia() {}
        });
        try {
            ReadingGlyphs glyphs = new ReadingGlyphs();
            glyphs.updateExtras(0, new com.termux.app.statusbar.TopPaneMediaState("pkg", "A song", "An artist", "Player",
                null, 0L, 0L, true));
            view.setReadingGlyphs(glyphs);
            showPlayer(MediaLook.ADDED);
            RectF title = view.mStatusItems.get(0).rect;
            tap(title.centerX(), title.centerY());
            assertEquals(Collections.singletonList("reading MEDIA"), heard);
            assertEquals(Collections.emptyList(), asked);
            long t = SystemClock.uptimeMillis();
            view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, title.centerX(), title.centerY(), 0));
            org.robolectric.shadows.ShadowLooper.idleMainLooper(
                android.view.ViewConfiguration.getLongPressTimeout() + 50, java.util.concurrent.TimeUnit.MILLISECONDS);
            assertEquals(Collections.singletonList(false), asked);
            assertEquals("the hold opens nothing", 1, heard.size());
        } finally {
            com.termux.app.statusbar.TopPaneFeed.setControls(null);
        }
    }

    /** A player that hides stays a moment after its app closed it, as it was; one that stays put shows its place empty. */
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test public void aPlayerThatHidesShowsItsSongToTheEnd() {
        android.graphics.Bitmap art = android.graphics.Bitmap.createBitmap(40, 40, android.graphics.Bitmap.Config.ARGB_8888);
        com.termux.app.statusbar.TopPaneMediaState song =
            new com.termux.app.statusbar.TopPaneMediaState("pkg", "A song", "An artist", "Player", art, 0L, 0L, true);
        android.graphics.Canvas canvas = new android.graphics.Canvas(
            android.graphics.Bitmap.createBitmap(WIDTH, 200, android.graphics.Bitmap.Config.ARGB_8888));
        com.termux.app.statusbar.TopPaneFeed.setListenerConnected(true);
        try {
            for (boolean hides : new boolean[] {true, false}) {
                ReadingGlyphs glyphs = new ReadingGlyphs();
                com.termux.app.statusbar.TopPaneFeed.setMedia(song);
                glyphs.updateExtras(0, song);
                view.setReadingGlyphs(glyphs);
                showPlayer(MediaLook.ADDED.withHides(hides));
                view.draw(canvas);
                assertTrue("a cover while it plays", view.mReadingDrawer.holdsCover());
                com.termux.app.statusbar.TopPaneFeed.setMedia(null);
                glyphs.updateExtras(0, null);
                view.draw(canvas);
                com.termux.app.statusbar.TopPaneMediaState shown = view.mReadingDrawer.mediaShown(glyphs);
                assertEquals("hides " + hides, hides ? "A song" : null, shown == null ? null : shown.title);
                assertEquals("cover, hides " + hides, hides, view.mReadingDrawer.holdsCover());
            }
        } finally {
            com.termux.app.statusbar.TopPaneFeed.setMedia(null);
            com.termux.app.statusbar.TopPaneFeed.setListenerConnected(false);
        }
    }

    private void showPlayer(@NonNull MediaLook look) {
        List<DockRow> rows = new ArrayList<>();
        rows.add(row(DockRow.Show.KEYBOARD_DOWN, blk(DockBlock.MEDIA, 0, 5).withMedia(look)));
        rows.add(shippedAppsRow());
        show(rows, DockTestHomes.home(true, false, false), ControlBarFront.home(3, 0));
    }
}
