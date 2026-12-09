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

import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutDefaults;
import com.termux.app.controlbar.dock.DockRow;
import com.termux.app.tiling.WindowKind;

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

    private static final int WIDTH = 388;
    /** One grid cell across at 388 px: the card's 6 px sides, ten cells. */
    private static final float CELL = (WIDTH - 2 * ControlBarView.SIDE_PAD_DP) / DockLayout.DEFAULT_CELLS;

    private final List<String> heard = new ArrayList<>();
    private Activity activity;
    private ControlBarView view;

    @Before public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        view = new ControlBarView(activity, new ControlBarView.Listener() {
            @Override public void onMark(int index) { heard.add("mark " + index); }
            @Override public void onTool(@NonNull ControlBarTool tool) { heard.add("tool " + tool); }
            @Override public void onPinnedApp(int index) { heard.add("app " + index); }
            @Override public void onPinnedAppHeld(int index, @NonNull android.graphics.Rect cell) { heard.add("held app " + index); }
            @Override public void onBarHeld() { heard.add("bar held"); }
            @Override public void onDockAct(@NonNull DockAct act, boolean hold) { heard.add("act " + act.value()); }
            @Override public boolean onAzRaise(float downRawX) { heard.add("az raise"); return true; }
            @Override public void onAzTrack(float rawX, float rawY) { heard.add("az track"); }
            @Override public void onAzRelease(float rawX, float rawY) { heard.add("az release"); }
            @Override public int placeFirst() { return 0; }
            @Override public int placeLast() { return 4; }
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

    private static DockItem tool(@NonNull ControlBarTool tool, int first, int pill) {
        return DockItem.button(DockButton.of(DockAct.action(ControlBarToolOrder.id(tool))), first, 1, pill);
    }

    private static DockItem key(@NonNull String name, int first) {
        return DockItem.button(DockButton.of(DockAct.key(name)), first);
    }

    private static DockRow row(@NonNull DockRow.Show show, DockItem... items) {
        return DockRow.of(show, true, Arrays.asList(items));
    }

    /** Home's shipped apps row: the deck, then Navigation and Search in a pill. */
    private static DockRow shippedAppsRow() {
        return DockLayoutDefaults.home(true, false, false).rows().get(1);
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
        view.setButtonRows(DockButtonRows.of(DockLayout.of(rows), shipped,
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
        // Home's chip opens the Workspace list: a node and a tap while the list is on.
        view.setListEnabled(true);
        List<DockRow> rows = new ArrayList<>();
        rows.add(row(DockRow.Show.KEYBOARD_DOWN, DockItem.block(DockBlock.READINGS, 0, 3),
            DockItem.block(DockBlock.MARKS, 3, 5), DockItem.block(DockBlock.PLACE, 8, 2)));
        rows.add(shippedAppsRow());
        show(rows, DockLayoutDefaults.home(true, false, false), ControlBarFront.home(3, 0));
        assertEquals(DockPlacement.Case.CHANGED, view.placement());

        RectF chip = view.zoneBounds(ControlBarRows.Zone.PLACE);
        assertFalse(chip.isEmpty());
        // In its two cells at the row's end, on the status row's centre line: the wide Workspaces
        // reel, at its own proportion centred in the span.
        assertTrue(chip.left >= cellFrom(8) - 0.5f);
        assertTrue(chip.right <= cellFrom(10) + 0.5f);
        assertEquals(4f + 18f, chip.centerY(), 0.5f);
        assertEquals(ControlBarView.BADGE_NODE, view.virtualViewAt(chip.centerX(), chip.centerY()));
        // The readings at their span's end, the marks between them.
        RectF reading = view.zoneBounds(ControlBarRows.Zone.READING);
        assertTrue(reading.right <= cellFrom(3) + 0.5f);
        assertEquals(ControlBarView.READING_NODE, view.virtualViewAt(reading.centerX(), reading.centerY()));
        RectF mark = view.zoneBounds(ControlBarRows.Zone.MARKS);
        assertFalse(mark.isEmpty());
        assertTrue(mark.left >= cellFrom(3) - 0.5f && mark.right <= cellFrom(8) + 0.5f);
        tap(mark.centerX(), mark.centerY());
        assertTrue(heard.toString(), heard.contains("mark 0"));
    }

    @Test public void theDeckNarrowedToFiveCellsHoldsItsPinsWithKeysBeside() {
        pins(9);
        List<DockRow> rows = new ArrayList<>();
        rows.add(DockLayoutDefaults.home(true, false, false).rows().get(0));
        rows.add(row(DockRow.Show.ALWAYS, DockItem.block(DockBlock.PINNED_APPS, 0, 5), key("esc", 5),
            key("tab", 6), tool(ControlBarTool.NAVIGATION, 8, 1), tool(ControlBarTool.SEARCH, 9, 1)));
        show(rows, DockLayoutDefaults.home(true, false, false), ControlBarFront.home(1, 0));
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
        // The keys stand beside the deck, in the deck's row (68 dp under the 36 dp status row).
        RectF esc = view.mButtonCells.get(0);
        assertEquals(cellFrom(5), esc.left, 0.5f);
        assertEquals(4f + 36f, esc.top, 0.5f);
        assertEquals(4f + 36f + 68f, esc.bottom, 0.5f);
        tap(first.centerX(), first.centerY());
        assertEquals(Collections.singletonList("app 0"), heard);
    }

    @Test public void marksRemovedLeaveNoMarksAndTheirRoomTakesNoMarkTouch() {
        List<DockRow> rows = new ArrayList<>();
        rows.add(row(DockRow.Show.KEYBOARD_DOWN, DockItem.block(DockBlock.PLACE, 0, 2),
            DockItem.block(DockBlock.READINGS, 7, 3)));
        rows.add(shippedAppsRow());
        show(rows, DockLayoutDefaults.home(true, false, false), ControlBarFront.home(3, 1));
        assertEquals(DockPlacement.Case.CHANGED, view.placement());
        assertTrue(view.zoneBounds(ControlBarRows.Zone.MARKS).isEmpty());
        tap(cellFrom(5), 4f + 22f);
        for (String each : heard) assertFalse(each, each.startsWith("mark"));
    }

    @Test public void theTerminalLayoutHoldingTheDeckShowsPinsWithTheirDots() {
        pins(3, "app1");
        view.setQuickReplyEnabled(true);
        DockLayout terminal = DockLayoutDefaults.terminal();
        List<DockRow> rows = new ArrayList<>(terminal.rows());
        rows.add(row(DockRow.Show.KEYBOARD_DOWN, DockItem.block(DockBlock.PINNED_APPS, 0, 10)));
        show(rows, terminal, ControlBarFront.workspace(1, WindowKind.SHELL, Arrays.asList(
            new ControlBarFront.Window(1, WindowKind.SHELL), new ControlBarFront.Window(2, WindowKind.SHELL)), 1));
        assertEquals(DockPlacement.Case.CHANGED, view.placement());
        assertTrue(view.deckShown());
        // The Workspace row keeps its capsule (the place) at its cells.
        RectF capsule = view.zoneBounds(ControlBarRows.Zone.PLACE);
        assertFalse(capsule.isEmpty());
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
        rows.add(row(DockRow.Show.ALWAYS, key("esc", 0), tool(ControlBarTool.SEARCH, 1, DockItem.NO_PILL)));
        rows.add(shippedAppsRow());
        show(rows, DockLayoutDefaults.home(true, false, false), ControlBarFront.home(1, 0));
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

    @Test public void aPillHoldingABlockIsDrawnBehindIt() {
        List<DockRow> rows = new ArrayList<>();
        rows.add(row(DockRow.Show.ALWAYS, DockItem.block(DockBlock.PINNED_APPS, 0, 8, 1),
            tool(ControlBarTool.SEARCH, 8, 1), key("esc", 9)));
        show(rows, DockLayoutDefaults.home(true, false, false), ControlBarFront.home(1, 0));
        assertEquals(DockPlacement.Case.CHANGED, view.placement());
        assertEquals(1, view.mButtonPills.size());
        RectF pill = view.mButtonPills.get(0);
        assertEquals(cellFrom(0), pill.left, 0.5f);
        assertEquals(cellFrom(9), pill.right, 0.5f);
    }

    /**
     * Home's shipped rows moved onto the grid unchanged (only a row's page mark differs): the grid
     * stands every part within this many px of the fixed rows' (its cells are not the fixed rows'
     * packing). Measured 2026-12-03 at 388 px, mdpi: 14.2 px, the first mark (the marks start at
     * their span, not after the chip's own width) and Navigation and Search (a cell of the row
     * across, the row's height down, not a 40 px tool square).
     */
    private static final float GRID_TOLERANCE_PX = 15f;

    @Test public void homesShippedRowsOnTheGridStayCloseToTheFixedRows() {
        pins(4);
        DockLayout shipped = DockLayoutDefaults.home(true, false, false);
        show(new ArrayList<>(shipped.rows()), shipped, ControlBarFront.home(3, 0));
        assertEquals(DockPlacement.Case.UNCHANGED, view.placement());
        RectF[] fixed = parts();
        List<DockRow> rows = new ArrayList<>();
        DockRow status = shipped.rows().get(0);
        rows.add(DockRow.of(status.show(), false, status.itemsOf(0)));
        rows.add(shipped.rows().get(1));
        show(rows, shipped, ControlBarFront.home(3, 0));
        assertEquals(DockPlacement.Case.CHANGED, view.placement());
        // The same thickness: one owner of the rows' heights.
        assertEquals(ControlBarPlacement.HOME_HEIGHT_DP, view.layoutDp(false), 0f);
        RectF[] grid = parts();
        float worst = 0f;
        String[] names = {"chip", "reading", "first mark", "first pin", "navigation", "search"};
        StringBuilder report = new StringBuilder();
        for (int i = 0; i < fixed.length; i++) {
            // On the grid the chip fills its cells, the marks start at theirs and each reading
            // stands in a cell of its own: none is the fixed rows' status line.
            if (i <= 2) continue;
            float d = Math.max(Math.max(Math.abs(fixed[i].left - grid[i].left), Math.abs(fixed[i].right - grid[i].right)),
                Math.max(Math.abs(fixed[i].top - grid[i].top), Math.abs(fixed[i].bottom - grid[i].bottom)));
            report.append(names[i]).append(' ').append(fixed[i]).append(" -> ").append(grid[i])
                .append(" d=").append(d).append('\n');
            worst = Math.max(worst, d);
        }
        System.out.println("grid vs fixed rows:\n" + report + "worst " + worst);
        assertTrue(report.toString(), worst <= GRID_TOLERANCE_PX);
    }

    /**
     * Home's Dock is as deep above the status pill as under the app deck, on the fixed rows and on
     * the grid, square (Docked) or not (Floating): the top row is the pill and the deck's inset.
     */
    @Test public void homesStatusPillAndAppDeckKeepEvenPadding() {
        pins(4);
        DockLayout shipped = DockLayoutDefaults.home(true, false, false);
        List<DockRow> grid = new ArrayList<>();
        DockRow status = shipped.rows().get(0);
        grid.add(DockRow.of(status.show(), false, status.itemsOf(0)));
        grid.add(shipped.rows().get(1));
        for (boolean flush : new boolean[] {true, false}) {
            view.setFlush(flush);
            for (boolean onGrid : new boolean[] {false, true}) {
                show(onGrid ? grid : new ArrayList<>(shipped.rows()), shipped, ControlBarFront.home(3, 0));
                assertEquals(onGrid ? DockPlacement.Case.CHANGED : DockPlacement.Case.UNCHANGED, view.placement());
                RectF pill = view.zoneBounds(ControlBarRows.Zone.PLACE);
                float above = pill.top;
                float under = view.getHeight() - view.deckGeometry().deckBottom;
                String where = (flush ? "docked" : "floating") + (onGrid ? " grid" : " fixed rows")
                    + ": above " + above + " under " + under;
                System.out.println("even padding " + where);
                assertEquals(where, ControlBarPlacement.PAD_DP + AppDeckLayout.INSET_DP, under, 0.01f);
                // On the grid the chip fills its cells' height: only the fixed rows draw the pill.
                if (!onGrid) assertEquals(where, under, above, 0.01f);
            }
        }
    }

    private static final DockBlock[] ITEM_BLOCKS = {DockBlock.CPU, DockBlock.MEMORY, DockBlock.BATTERY,
        DockBlock.TEXT_SIZE, DockBlock.CLOCK};
    private static final int[] ITEM_FIRST = {2, 4, 5, 7, 8};
    private static final int[] ITEM_WIDTH = {2, 1, 2, 1, 2};

    /** A Home whose first row is the place chip and five status items, over the shipped apps row. */
    private void showStatusItems() {
        pins(4);
        List<DockItem> items = new ArrayList<>();
        items.add(DockItem.block(DockBlock.PLACE, 0, 2));
        for (int i = 0; i < ITEM_BLOCKS.length; i++) {
            items.add(DockItem.block(ITEM_BLOCKS[i], ITEM_FIRST[i], ITEM_WIDTH[i]));
        }
        List<DockRow> rows = new ArrayList<>();
        rows.add(DockRow.of(DockRow.Show.KEYBOARD_DOWN, true, items));
        rows.add(shippedAppsRow());
        show(rows, DockLayoutDefaults.home(true, false, false), ControlBarFront.home(3, 0));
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
        assertTrue(view.zoneBounds(ControlBarRows.Zone.READING).isEmpty());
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

    /** Pictures of the items for a look: Classic and Minimal (build/reports/status-items). */
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test public void picturesOfTheStatusItems() throws java.io.IOException {
        com.termux.app.testing.ReportRenders.assumeRequested();
        ReadingGlyphs glyphs = new ReadingGlyphs();
        glyphs.update(42, 61, 87, false, "21\u00b0");
        glyphs.updateExtras(33, new com.termux.app.statusbar.TopPaneMediaState("pkg", "A song", "An artist", "Player", null, 0L, 0L, true));
        for (boolean minimal : new boolean[] {false, true}) {
            view.setStatusStyle(minimal);
            view.setReadingGlyphs(glyphs);
            showStatusItems();
            android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(view.getWidth(), view.getHeight(),
                android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas canvas = new android.graphics.Canvas(bitmap);
            canvas.drawColor(0xFF20242C);
            view.draw(canvas);
            java.io.File dir = new java.io.File("build/reports/status-items");
            dir.mkdirs();
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(
                new java.io.File(dir, (minimal ? "minimal" : "classic") + ".png"))) {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
            }
        }
    }

    private RectF showSquareReel() {
        List<DockRow> rows = new ArrayList<>();
        rows.add(row(DockRow.Show.KEYBOARD_DOWN, DockItem.block(DockBlock.PLACE, 0, 1),
            DockItem.block(DockBlock.READINGS, 5, 5)));
        rows.add(shippedAppsRow());
        show(rows, DockLayoutDefaults.home(true, false, false), ControlBarFront.home(3, 0));
        assertEquals(DockPlacement.Case.CHANGED, view.placement());
        RectF reel = view.zoneBounds(ControlBarRows.Zone.PLACE);
        assertFalse(reel.isEmpty());
        // One cell, one line: the square reel.
        assertEquals(reel.width(), reel.height(), 0.5f);
        return reel;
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

    @Test public void aTapOnTheFrontStationIsLeftToTheChip() {
        RectF reel = showSquareReel();
        tap(reel.centerX(), reel.centerY());
        assertTrue(heard.toString(), heard.isEmpty());
    }

    /** The Place block alone is the Workspaces reel, which holds no pips:the marks draw theirs in their own row. */
    @Test public void workspacePipsStandInTheMarksRowBesideTheReelInEitherRowOrder() {
        DockLayout terminal = DockLayoutDefaults.terminal();
        ControlBarFront front = ControlBarFront.workspace(1, WindowKind.SHELL, Arrays.asList(
            new ControlBarFront.Window(1, WindowKind.SHELL), new ControlBarFront.Window(2, WindowKind.SHELL)), 1);
        DockRow place = row(DockRow.Show.ALWAYS, DockItem.block(DockBlock.PLACE, 0, 4), key("esc", 9));
        DockRow marks = row(DockRow.Show.ALWAYS, DockItem.block(DockBlock.MARKS, 0, 10));
        for (int order = 0; order < 2; order++) {
            show(order == 0 ? Arrays.asList(place, marks) : Arrays.asList(marks, place), terminal, front);
            assertEquals(DockPlacement.Case.CHANGED, view.placement());
            RectF reel = view.zoneBounds(ControlBarRows.Zone.PLACE);
            RectF pip = view.zoneBounds(ControlBarRows.Zone.MARKS);
            assertFalse(reel.isEmpty());
            assertFalse(pip.isEmpty());
            String where = "order " + order + ": pip " + pip + " reel " + reel;
            assertFalse(where, reel.contains(pip.centerX(), pip.centerY()));
            // Touch and the screen reader find the pip where it is drawn.
            int node = view.virtualViewAt(pip.centerX(), pip.centerY());
            assertTrue(where + " node " + node, node >= 0 && node < ControlBarView.TOOL_BASE);
            assertEquals(where, ControlBarView.BADGE_NODE, view.virtualViewAt(reel.centerX(), reel.centerY()));
        }
    }

    @Test public void theStripKeepsNothingOfARemovedCapsule() {
        DockLayout terminal = DockLayoutDefaults.terminal();
        ControlBarFront front = ControlBarFront.workspace(1, WindowKind.SHELL, Arrays.asList(
            new ControlBarFront.Window(1, WindowKind.SHELL), new ControlBarFront.Window(2, WindowKind.SHELL)), 1);
        DockRow place = row(DockRow.Show.ALWAYS, DockItem.block(DockBlock.PLACE, 0, 4), key("esc", 9));
        DockRow marks = row(DockRow.Show.ALWAYS, DockItem.block(DockBlock.MARKS, 0, 10));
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
        DockLayout shipped = DockLayoutDefaults.home(true, false, false);
        // A row swap under a finger on a tool: Search at cell 1, then Navigation there.
        List<DockRow> first = Collections.singletonList(row(DockRow.Show.ALWAYS, key("esc", 0),
            tool(ControlBarTool.SEARCH, 1, DockItem.NO_PILL)));
        List<DockRow> second = Collections.singletonList(row(DockRow.Show.ALWAYS, key("tab", 0),
            tool(ControlBarTool.NAVIGATION, 1, DockItem.NO_PILL)));
        show(first, shipped, ControlBarFront.home(1, 0));
        RectF tool = new RectF(view.zoneBounds(ControlBarRows.Zone.SEARCH));
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, tool.centerX(), tool.centerY(), 0));
        view.setButtonRows(DockButtonRows.of(DockLayout.of(second), shipped));
        lay();
        view.onTouchEvent(MotionEvent.obtain(t, t + 30, MotionEvent.ACTION_UP, tool.centerX(), tool.centerY(), 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS);
        assertTrue(heard.toString(), heard.isEmpty());

        // A pin held down, then the Dock becomes empty: no release, no pending hold.
        pins(3);
        List<DockRow> deck = Collections.singletonList(row(DockRow.Show.ALWAYS,
            DockItem.block(DockBlock.PINNED_APPS, 0, 10)));
        show(deck, shipped, ControlBarFront.home(1, 0));
        RectF pin = new RectF(view.zoneBounds(ControlBarRows.Zone.TOOLS));
        t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, pin.centerX(), pin.centerY(), 0));
        view.setButtonRows(DockButtonRows.of(DockLayout.of(Collections.<DockRow>emptyList()), shipped));
        assertEquals(DockPlacement.Case.EMPTY, view.placement());
        org.robolectric.shadows.ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS);
        view.onTouchEvent(MotionEvent.obtain(t, t + 30, MotionEvent.ACTION_UP, pin.centerX(), pin.centerY(), 0));
        assertTrue(heard.toString(), heard.isEmpty());

        // The same pin a second time, with the deck back: a press runs again.
        show(deck, shipped, ControlBarFront.home(1, 0));
        tap(pin.centerX(), pin.centerY());
        assertEquals(Collections.singletonList("app 0"), heard);
    }

    @Test public void narrowDeckRejectsDropsOverAdjacentCells() {
        activity.setContentView(view, new android.view.ViewGroup.LayoutParams(WIDTH, 200));
        pins(3);
        List<DockRow> rows = new ArrayList<>();
        rows.add(row(DockRow.Show.ALWAYS, DockItem.block(DockBlock.PINNED_APPS, 0, 5), key("esc", 5),
            key("tab", 6)));
        show(rows, DockLayoutDefaults.home(true, false, false), ControlBarFront.home(1, 0));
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
        return new RectF[] {view.zoneBounds(ControlBarRows.Zone.PLACE), view.zoneBounds(ControlBarRows.Zone.READING),
            view.zoneBounds(ControlBarRows.Zone.MARKS), view.zoneBounds(ControlBarRows.Zone.TOOLS),
            view.zoneBounds(ControlBarRows.Zone.NAVIGATION), view.zoneBounds(ControlBarRows.Zone.SEARCH)};
    }
}
