package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockLayoutDefaults;
import com.termux.app.controlbar.dock.DockTestHomes;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.edit.DockEdit;
import com.termux.app.controlbar.dock.editor.DockEditorStage;
import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.controlbar.dock.model.ControlBarToolOrder;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingPane;
import com.termux.app.tiling.desktop.TilingDesktop;
import com.termux.shared.termux.extrakeys.ExtraKeyButton;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The live Dock as the Dock editor's stage (ADR 0051, {@link DockEditorStage}): it stands in the
 * asked layout on its grid, takes no ordinary touch and no nodes while it does, answers where
 * everything stands, and goes back to the front's layout on {@code clear()}.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class ControlBarEditorStageTest {

    /** One cell of the shipped ten-cell grid, in units. */
    private static final int C = DockLayout.UNITS / 10;

    private Activity activity;
    private ControlBar bar;
    private ControlBarView view;
    private DockEditorStage stage;
    private Place place = Place.home(0);
    private final List<String> sent = new ArrayList<>();
    private final List<String> heard = new ArrayList<>();
    private DockLayouts shipped;
    private boolean fullScreen;

    @Before public void setUp() {
        ControlBar.resetDockPages();
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        bar = new ControlBar(activity, new FakeHost(), new FakeDesktop());
        view = (ControlBarView) bar.view();
        bar.setHomeKeyTarget(() -> true);
        bar.setDockSender(new ControlBar.DockSender() {
            @Override public void sendKey(@NonNull ExtraKeyButton key) {
                sent.add("key " + key.getKey());
            }

            @Override public void openApp(@NonNull String packageName, @Nullable String activity) {
                sent.add("app " + packageName);
            }
        });
        // Home with its status row in the Dock: the place chip these tests measure stands on it.
        shipped = DockLayoutDefaults.shipped(true, false, false)
            .with(DockLayoutKind.HOME, DockTestHomes.home(true, false, false));
        stage = bar.editorStage();
    }

    private void front(@NonNull Place front, @NonNull DockLayouts layouts) {
        place = front;
        bar.onFrontChanged();
        bar.setDockLayouts(layouts);
        lay();
    }

    private void lay() {
        int height = view.morphBoundsPx();
        view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(Math.max(0, height), View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 388, Math.max(0, height));
        ShadowLooper.idleMainLooper();
    }

    private long downTime;

    private boolean touch(int action, float x, float y) {
        long now = SystemClock.uptimeMillis();
        if (action == MotionEvent.ACTION_DOWN) downTime = now;
        MotionEvent event = MotionEvent.obtain(downTime, now, action, x, y + view.contentTopPx(), 0);
        boolean taken = view.dispatchTouchEvent(event);
        event.recycle();
        return taken;
    }

    private static DockRow keys(String... names) {
        List<DockItem> items = new ArrayList<>();
        for (int i = 0; i < names.length; i++) items.add(DockItem.button(DockButton.of(DockAct.key(names[i])), i * C, C));
        return DockRow.of(DockRow.Show.ALWAYS, true, items);
    }

    /** The editor's marks are drawn on the Dock of the same frame, not of the one before. */
    @Test public void aNewShapeIsToldBeforeItsFrameIsDrawn() {
        activity.setContentView(view);
        front(Place.home(0), shipped);
        stage.show(DockLayoutKind.TERMINAL, false, 0);
        lay();
        int rows = stage.geometry().rows.size();
        List<DockRow> more = new ArrayList<>(shipped.of(DockLayoutKind.TERMINAL).rows());
        more.add(keys("ESC"));
        bar.setDockLayouts(shipped.with(DockLayoutKind.TERMINAL, DockLayout.of(more)));
        view.getViewTreeObserver().dispatchOnPreDraw();
        assertEquals(rows + 1, stage.geometry().rows.size());
    }

    /**
     * Apps in a row of its own while typing, beside the Apps that always stands: the board shows both
     * rows and the Dock draws one of them. The blank one's ring went round the other's icons, and Remove
     * took the blank one.
     */
    @Test public void aSecondCopyOfAWidgetStandsInItsOwnPlace() {
        DockItem typing = DockItem.block(DockBlock.PINNED_APPS, 0, 5 * C);
        DockItem always = DockItem.block(DockBlock.PINNED_APPS, 0, DockLayout.UNITS);
        DockLayout both = DockLayout.of(Arrays.asList(
            DockRow.of(DockRow.Show.TYPING, true, Collections.singletonList(typing)),
            DockRow.of(DockRow.Show.ALWAYS, true, Collections.singletonList(always)),
            DockRow.of(DockRow.Show.ALWAYS, true, Arrays.asList(DockItem.block(DockBlock.CLOCK, 0, 2 * C),
                DockItem.block(DockBlock.CLOCK, 5 * C, 2 * C)))));
        front(Place.home(0), DockLayouts.linked(both, DockLayoutDefaults.terminal()));
        stage.setBoard(true);
        stage.show(DockLayoutKind.HOME, false, 0);
        lay();
        List<DockEditorStage.Item> apps = new ArrayList<>();
        List<DockEditorStage.Item> clocks = new ArrayList<>();
        for (DockEditorStage.Row row : stage.geometry().rows) {
            for (DockEditorStage.Item item : row.items) (row.index < 2 ? apps : clocks).add(item);
        }
        assertEquals(2, apps.size());
        int drawn = 0;
        for (DockEditorStage.Item item : apps) {
            assertTrue("its ring stands in its own row: " + item.drawn + " of " + item.bounds,
                item.drawn.top >= item.bounds.top && item.drawn.bottom <= item.bounds.bottom);
            if (!item.elsewhere) drawn++;
        }
        assertEquals("the Dock draws one of the two", 1, drawn);
        assertEquals(2, clocks.size());
        for (DockEditorStage.Item item : clocks) assertFalse("each status item is drawn", item.elsewhere);
        stage.clear();
        stage.setBoard(false);
    }

    /** What was let go sets out from the finger though the Dock lost a row under it; the rest go with the Dock. */
    @Test public void whatWasLetGoStaysUnderTheFingerWhenTheDockMoves() {
        DockItem let = DockItem.button(DockButton.of(DockAct.key("ESC")), 0, C);
        DockItem other = DockItem.button(DockButton.of(DockAct.key("TAB")), C, C);
        DockGlide.Piece landed = new DockGlide.Piece(let, new RectF(0, 100, 40, 140));
        landed.landed = true;
        List<DockGlide.Piece> after = Arrays.asList(new DockGlide.Piece(let, new RectF(0, 0, 40, 60)),
            new DockGlide.Piece(other, new RectF(40, 0, 80, 40)));
        DockGlide glide = new DockGlide();
        DockPlate beside = new DockPlate(-2, -2, 42, 62, 1, 0);
        beside.matchApps(8, 52, 4);
        List<RectF> plates = Collections.singletonList(beside);
        assertTrue(glide.begin(Arrays.asList(landed, new DockGlide.Piece(other, new RectF(80, 0, 120, 40))), after,
            Collections.<RectF>emptyList(), plates,
            Collections.<RectF>emptyList(), Collections.<RectF>emptyList()));
        glide.settleLanded(0, -50);
        glide.settleLanded(0, -50);
        assertEquals(new RectF(0, 50, 40, 90), after.get(0).box);
        assertEquals("its middle under the finger, in a taller row too", 40f, after.get(0).dy(), 0f);
        assertEquals(new RectF(80, 0, 120, 40), after.get(1).box);
        RectF drawn = new RectF();
        glide.drawOnWay(plates, true, () -> DockButtonDrawer.pillShape(beside, 40, drawn));
        assertEquals("its plate comes with it, beside the apps too", new RectF(-2, 58, 42, 82), drawn);
    }

    /** Its tallest item in the air leaves the row at its height: the Dock stands still under a carry. */
    @Test public void theDockKeepsItsHeightWhileItsTallestItemIsCarried() {
        front(Place.home(0), shipped);
        stage.setBoard(true);
        stage.show(DockLayoutKind.TERMINAL, false, 0);
        int stood = view.morphBoundsPx();
        DockLayout stored = shipped.of(DockLayoutKind.TERMINAL);
        DockEdit.Spot apps = null;
        for (int row = 0; row < stored.rows().size(); row++) {
            for (DockItem item : stored.itemsOf(row, 0)) {
                if (item.block() == DockBlock.PINNED_APPS) apps = DockEdit.Spot.of(row, 0, item.first(), item.line());
            }
        }

        stage.preview(DockEdit.lifted(stored, apps, false));

        assertEquals(stood, view.morphBoundsPx());
    }

    /** A picture of Home's board for a look: the top row first, then the Dock's rows (build/reports/status-items). */
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Config(sdk = Build.VERSION_CODES.TIRAMISU)
    @Test public void pictureOfTheBoardWithItsTopRow() throws java.io.IOException {
        com.termux.app.testing.ReportRenders.assumeRequested();
        DockLayout home = com.termux.app.controlbar.dock.StatusItems.withTop(shipped.of(DockLayoutKind.HOME),
            java.util.Arrays.asList(DockItem.block(DockBlock.GPU, 6 * C, C), DockItem.block(DockBlock.CLOCK, 8 * C, 2 * C)));
        for (boolean empty : new boolean[] {false, true}) {
            DockLayout shown = empty ? com.termux.app.controlbar.dock.StatusItems.withTopRow(shipped.of(DockLayoutKind.HOME)) : home;
            front(Place.home(0), DockLayouts.linked(shown, DockLayoutDefaults.terminal()));
            stage.setBoard(true);
            stage.show(DockLayoutKind.HOME, false, 0);
            lay();
            android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(Math.max(1, view.getWidth()),
                Math.max(1, view.getHeight()), android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas canvas = new android.graphics.Canvas(bitmap);
            canvas.drawColor(0xFF20242C);
            // A software canvas ignores the outline the glass is cut to: the picture cuts to it itself.
            int save = canvas.save();
            canvas.clipPath(outlinePath());
            canvas.drawColor(0xFF3A4150);
            view.draw(canvas);
            canvas.restoreToCount(save);
            java.io.File dir = new java.io.File("build/reports/status-items");
            dir.mkdirs();
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(
                new java.io.File(dir, empty ? "board-empty-top.png" : "board-top.png"))) {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
            }
            stage.clear();
            stage.setBoard(false);
        }
    }

    /**
     * The editor's sheet asks for a widget the Dock does not hold: it is drawn at the width it will
     * stand at, and the Dock itself is as it was, with nobody told of a change.
     */
    @Config(sdk = Build.VERSION_CODES.TIRAMISU)
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test public void aWidgetIsDrawnForTheSheetWithoutMovingTheDock() {
        front(Place.home(0), shipped);
        stage.setBoard(true);
        stage.show(DockLayoutKind.HOME, false, 0);
        lay();
        String before = spots();
        int[] told = {0};
        stage.setListener(() -> told[0]++);
        for (DockBlock block : new DockBlock[] {DockBlock.CLOCK, DockBlock.CPU, DockBlock.MEDIA, DockBlock.PINNED_APPS}) {
            android.graphics.Picture picture = stage.picture(block, block.addWidth());
            assertNotNull(block.toString(), picture);
            float share = block.addWidth() / (float) DockLayout.UNITS;
            assertEquals(block + " width", view.getWidth() * share, picture.getWidth(), view.getWidth() * 0.06f);
            assertTrue(block + " height", picture.getHeight() > 20);
        }
        ShadowLooper.idleMainLooper();
        assertEquals("the Dock stands as it did", before, spots());
        assertEquals("and nobody is told it moved", 0, told[0]);
        stage.setListener(null);
        stage.clear();
        stage.setBoard(false);
        assertNull("off the stage there is nothing to draw for", stage.picture(DockBlock.CLOCK, DockLayout.STANDARD_WIDTH));
    }

    @NonNull
    private String spots() {
        StringBuilder out = new StringBuilder();
        for (DockEditorStage.Row row : stage.geometry().rows) {
            for (DockEditorStage.Item item : row.items) out.append(item.bounds).append(' ');
        }
        return out.toString();
    }

    /** The bar's outline as a path: the card the glass is cut to. */
    @NonNull
    private android.graphics.Path outlinePath() {
        android.graphics.Outline outline = new android.graphics.Outline();
        view.getOutlineProvider().getOutline(view, outline);
        android.graphics.Path path = new android.graphics.Path();
        android.graphics.Rect rect = new android.graphics.Rect();
        if (outline.getRect(rect)) {
            float r = outline.getRadius();
            path.addRoundRect(new RectF(rect), r, r, android.graphics.Path.Direction.CW);
            return path;
        }
        try {
            java.lang.reflect.Field field = android.graphics.Outline.class.getDeclaredField("mPath");
            field.setAccessible(true);
            android.graphics.Path kept = (android.graphics.Path) field.get(outline);
            if (kept != null) path.set(kept);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
        return path;
    }

    /**
     * On the board the top row stands apart from the Dock's own rows, one row's height of clear
     * room between, as the top bar stands apart in use: an empty one the editor's dashed outline
     * (the card starts under the room), one that holds something the top bar's capsule.
     */
    @Config(sdk = Build.VERSION_CODES.TIRAMISU)
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test public void theBoardStandsItsTopRowApartFromTheDock() {
        boardStandsItsTopRowApart(true);
    }

    /**
     * Before Android 13 a clip of two shapes does not cut: a top row holding something
     * stands under one card that runs over the room between, so nothing of it is cut away.
     */
    @Config(sdk = Build.VERSION_CODES.S)
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test public void beforeAndroid13TheBoardsFilledTopRowSharesTheDocksCard() {
        boardStandsItsTopRowApart(false);
    }

    /** Glass that notes where its rim's top was put. */
    private static final class RimmedGlass extends android.graphics.drawable.ColorDrawable
            implements com.termux.app.chrome.GlassTop.Topped {
        int top;

        @Override public void setGlassTopPx(int topPx) {
            top = topPx;
        }
    }

    private void boardStandsItsTopRowApart(boolean twoShapes) {
        float density = activity.getResources().getDisplayMetrics().density;
        for (boolean empty : new boolean[] {true, false}) {
            DockLayout shown = empty ? com.termux.app.controlbar.dock.StatusItems.withTopRow(shipped.of(DockLayoutKind.HOME))
                : com.termux.app.controlbar.dock.StatusItems.withTop(shipped.of(DockLayoutKind.HOME),
                    java.util.Collections.singletonList(DockItem.block(DockBlock.CLOCK, 8 * C, 2 * C)));
            front(Place.home(0), DockLayouts.linked(shown, DockLayoutDefaults.terminal()));
            stage.setBoard(true);
            stage.show(DockLayoutKind.HOME, false, 0);
            lay();
            com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry geometry = stage.geometry();
            assertFalse(geometry.isEmpty());
            com.termux.app.controlbar.dock.editor.DockEditorStage.Row top = geometry.rows.get(0);
            // A top row that holds something has the place for another under it; an empty one is that place.
            int own = empty ? 0 : 1;
            float under = empty ? 0f : (DockButtonRows.NEW_ROW_DP + 2f * DockButtonRows.NEW_ROW_AIR_DP) * density;
            assertEquals(empty ? 0 : com.termux.app.controlbar.dock.edit.DockEdit.UNDER_TOP, geometry.newRows.get(0).before);
            if (!empty) {
                assertEquals("right under the top row", DockButtonRows.NEW_ROW_AIR_DP * density,
                    geometry.newRows.get(0).bounds.top - top.bounds.bottom, 1.5f);
            }
            if (empty || twoShapes) {
                assertEquals("room between them",
                    (DockButtonRows.TOP_APART_DP - ControlBarPlacement.PAD_DP) * density + under,
                    geometry.dock.top - top.bounds.bottom, 1.5f);
                assertEquals("the Dock's own padding over its first place for a row",
                    (ControlBarPlacement.PAD_DP + DockButtonRows.NEW_ROW_AIR_DP) * density,
                    geometry.newRows.get(own).bounds.top - geometry.dock.top, 1.5f);
            } else {
                // One card over both: the Dock's box is that card, its grip on the card's top edge.
                assertEquals("the Dock's box is the shared card", geometry.card.top, geometry.dock.top, 0.5f);
                assertEquals("room between them",
                    (DockButtonRows.TOP_APART_DP - ControlBarPlacement.PAD_DP) * density + under,
                    geometry.newRows.get(own).bounds.top
                        - (ControlBarPlacement.PAD_DP + DockButtonRows.NEW_ROW_AIR_DP) * density - top.bounds.bottom, 1.5f);
            }
            android.graphics.RectF cut = new android.graphics.RectF();
            outlinePath().computeBounds(cut, true);
            float topInView = top.bounds.top - geometry.card.top + view.contentTopPx();
            RimmedGlass glass = new RimmedGlass();
            view.setBackground(glass);
            if (empty) assertEquals("the rim stands on the card", cut.top, glass.top, 1f);
            else assertTrue("the rim goes round the top row too: " + glass.top, glass.top <= cut.top);
            android.graphics.Path clip = outlinePath();
            android.graphics.Region region = new android.graphics.Region();
            region.setPath(clip, new android.graphics.Region(-10000, -10000, 10000, 10000));
            float gapInView = top.bounds.bottom + 10f * density - geometry.card.top + view.contentTopPx();
            int middle = Math.round(view.getWidth() / 2f);
            if (empty) {
                assertTrue("the glass starts under the room", cut.top >= topInView + top.bounds.height());
            } else {
                if (twoShapes) assertEquals("the top row wears its capsule", topInView, cut.top, 1.5f);
                else assertTrue("the top row's items stand under the card", cut.top <= topInView);
                assertEquals(twoShapes ? "the room between is clear" : "one card runs over the room between",
                    !twoShapes, region.contains(middle, Math.round(gapInView)));
            }
            stage.clear();
            stage.setBoard(false);
        }
    }

    /**
     * Pins in the top row drew page dashes on the board that the live top row does not (pong
     * 2026-12-11): on the board the top row's deck is one line, one page, as in the top spot.
     */
    @Test public void theBoardsTopRowPinsAreOneLineAsTheLiveTopRowsAre() {
        DockLayout home = DockLayout.of(java.util.Arrays.asList(
            DockRow.of(DockRow.Show.TOP, false,
                java.util.Collections.singletonList(DockItem.block(DockBlock.PINNED_APPS, 0, DockLayout.UNITS))),
            keys("esc", "tab")));
        front(Place.home(0), DockLayouts.linked(home, DockLayoutDefaults.terminal()));
        stage.setBoard(true);
        stage.show(DockLayoutKind.HOME, false, 0);
        lay();
        assertTrue(view.staged());
        assertTrue("the top row's deck is one line on the board", view.mDeck.oneLine);
        assertEquals(1, view.mDeck.pages);
        stage.clear();
        stage.setBoard(false);
    }

    /** A tall group is one plate from its first line's cap to its last line's, and a divider a rule between two cells. */
    @Test public void aTallGroupIsOnePlateAndADividerARule() {
        DockLayouts base = DockLayouts.linked(shipped.of(DockLayoutKind.HOME), DockLayout.of(Arrays.asList(
            keys("esc", "tab"), keys("up", "down", "left", "right", "home", "end"))));
        DockLayouts grouped = DockEdit.group(base, DockLayoutKind.TERMINAL, DockEdit.Spot.of(0, 0, 0),
            DockEdit.Spot.of(1, 0, 2 * C)).layouts();
        assertNotNull(grouped);
        DockLayouts trimmed = DockEdit.toggleDivider(grouped, DockLayoutKind.TERMINAL, DockEdit.Spot.of(0, 0, 5 * C, 1)).layouts();
        assertNotNull(trimmed);
        front(Place.workspace(1), trimmed);
        assertEquals(1, view.mButtonPills.size());
        RectF pill = view.mButtonPills.get(0);
        RectF plate = new RectF();
        float density = activity.getResources().getDisplayMetrics().density;
        float corner = DockButtonDrawer.pillShape(pill, DockButtonLook.PLATE_DP * density, plate);
        float half = DockButtonLook.PLATE_DP * density / 2f;
        // The plate wears the bar's piece corner, half its height at most.
        assertEquals("the piece corner", Math.min(((DockPlate) pill).cornerPx, half), corner, 0.01f);
        RectF first = null;
        RectF last = null;
        for (int i = 0; i < view.mButtonItems.size(); i++) {
            String key = view.mButtonItems.get(i).button().tap().value();
            if ("esc".equals(key)) first = view.mButtonCells.get(i);
            if ("down".equals(key)) last = view.mButtonCells.get(i);
        }
        assertNotNull(first);
        assertNotNull(last);
        assertTrue("two lines tall", last.top > first.bottom - 1f);
        assertEquals(first.centerY() - half, plate.top, 0.5f);
        assertEquals(last.centerY() + half, plate.bottom, 0.5f);
        // The group starts the line: the card's padding is its air at the side.
        assertEquals(first.left, plate.left, 0.5f);
        assertEquals(1, view.mButtonDividers.size());
        RectF rule = view.mButtonDividers.get(0);
        assertTrue("on the second line", rule.top > first.bottom - 1f);
        assertTrue("thin", rule.width() <= 2f * density);
        assertTrue("past the plate", rule.left > plate.right);
    }

    /** A picture of groups and dividers for a look (build/reports/status-items/groups.png). */
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test public void pictureOfGroupsAndDividers() throws java.io.IOException {
        com.termux.app.testing.ReportRenders.assumeRequested();
        List<DockRow> rows = new ArrayList<>(shipped.of(DockLayoutKind.HOME).rows());
        rows.add(1, keys("esc", "tab", "f1", "f2", "left", "right"));
        rows.add(2, keys("up", "down", "home", "end"));
        DockLayouts next = DockLayouts.linked(shipped.of(DockLayoutKind.HOME).withRows(rows), DockLayoutDefaults.terminal());
        DockLayoutKind home = DockLayoutKind.HOME;
        DockEdit.Result[] steps = new DockEdit.Result[5];
        steps[0] = DockEdit.group(next, home, DockEdit.Spot.of(1, 0, 0), DockEdit.Spot.of(2, 0, C));
        assertTrue(steps[0].message(), steps[0].isOk());
        steps[1] = DockEdit.group(steps[0].layouts(), home, DockEdit.Spot.of(1, 0, 4 * C), DockEdit.Spot.of(1, 0, 6 * C));
        assertTrue(steps[1].message(), steps[1].isOk());
        steps[2] = DockEdit.toggleDivider(steps[1].layouts(), home, DockEdit.Spot.of(1, 0, 3 * C));
        assertTrue(steps[2].message(), steps[2].isOk());
        steps[3] = DockEdit.toggleDivider(steps[2].layouts(), home, DockEdit.Spot.of(1, 0, 3 * C, 1));
        assertTrue(steps[3].message(), steps[3].isOk());
        steps[4] = DockEdit.toggleDivider(steps[3].layouts(), home, DockEdit.Spot.of(1, 0, 2 * C));
        assertTrue(steps[4].message(), steps[4].isOk());
        front(Place.home(0), steps[4].layouts());
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(Math.max(1, view.getWidth()),
            Math.max(1, view.getHeight()), android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(bitmap);
        canvas.drawColor(0xFF20242C);
        view.draw(canvas);
        java.io.File dir = new java.io.File("build/reports/status-items");
        dir.mkdirs();
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(new java.io.File(dir, "groups.png"))) {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    /** Home's shipped rows with a key row between them: a changed Home layout, on its grid. */
    private DockLayouts homeWithKeys() {
        List<DockRow> rows = new ArrayList<>(shipped.of(DockLayoutKind.HOME).rows());
        rows.add(1, keys("esc", "tab"));
        return DockLayouts.linked(shipped.of(DockLayoutKind.HOME).withRows(rows), DockLayoutDefaults.terminal());
    }

    /**
     * The board drew a 3-cell A-Z as A·G·M·S·Z, the alphabet alone, beside a Dock reading ☆A·F·L·R·#
     * (pong 2026-12-11): it draws the item's own glyphs, the pinned-apps mark first.
     */
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test public void theBoardDrawsTheAzItemsOwnGlyphsThePinnedMarkFirst() {
        List<DockRow> rows = new ArrayList<>(shipped.of(DockLayoutKind.HOME).rows());
        rows.add(DockRow.of(DockRow.Show.ALWAYS, true,
            java.util.Collections.singletonList(DockItem.block(DockBlock.AZ, 0, 3 * C))));
        front(Place.home(0), DockLayouts.linked(shipped.of(DockLayoutKind.HOME).withRows(rows),
            DockLayoutDefaults.terminal()));
        bar.setAzRow(new com.termux.app.AzScrubRowView(activity));
        stage.show(DockLayoutKind.HOME, false, 0);
        lay();
        StringBuilder drawn = new StringBuilder();
        android.graphics.Canvas canvas = new android.graphics.Canvas(android.graphics.Bitmap.createBitmap(
            388, Math.max(1, view.getHeight()), android.graphics.Bitmap.Config.ARGB_8888)) {
            @Override public void drawText(@NonNull char[] text, int index, int count, float x, float y,
                                           @NonNull android.graphics.Paint paint) {
                drawn.append(text, index, count);
                super.drawText(text, index, count, x, y, paint);
            }
        };
        view.draw(canvas);
        String letters = drawn.toString();
        assertTrue("the pinned-apps mark leads: " + letters, letters.startsWith("\u2606"));
        assertTrue("the # stands at the end: " + letters, letters.endsWith("#"));
    }

    /** Full screen hides the Dock; staged it is visible, and clearing puts the hidden state back. */
    @Test public void hiddenDockIsVisibleOnlyWhileStaged() {
        fullScreen = true;
        bar.onFrontChanged();
        // It slides out of sight first.
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));
        assertEquals(View.GONE, view.getVisibility());
        assertFalse(bar.isStaged());
        stage.show(DockLayoutKind.HOME, false, 0);
        assertTrue(bar.isStaged());
        assertEquals(View.VISIBLE, view.getVisibility());
        stage.clear();
        assertFalse(bar.isStaged());
        assertEquals(View.GONE, view.getVisibility());
        // A Dock that was showing stays showing.
        fullScreen = false;
        bar.onFrontChanged();
        stage.show(DockLayoutKind.HOME, false, 0);
        stage.clear();
        assertEquals(View.VISIBLE, view.getVisibility());
    }

    @Test
    public void homesLayoutStandsOnAWorkspacePageWithHomesOwnBlocks() {
        front(Place.home(0), homeWithKeys());
        RectF homeChip = new RectF(view.zoneBounds(ControlBarRows.Zone.PLACE));
        front(Place.workspace(2), homeWithKeys());
        assertEquals(DockLayoutKind.TERMINAL, bar.frontLayoutKind());
        stage.show(DockLayoutKind.HOME, false, 0);
        lay();
        assertTrue(view.staged());
        assertTrue(view.buttonRows().staged());
        assertEquals(DockPlacement.Case.CHANGED, view.placement());
        // Home's key row and Home's deck stand, though a Workspace is in front.
        assertEquals("esc", view.mButtonItems.get(0).button().tap().value());
        assertTrue(view.gridShows(DockBlock.PINNED_APPS));
        // Home's place chip where Home itself stands it, not the Workspace's capsule.
        assertTrue(homeChip.width() > 0f);
        assertEquals(homeChip, view.zoneBounds(ControlBarRows.Zone.PLACE));
    }

    /** Home's row stands on the Assistant's page behind the Workspace: the Assistant's mark is the lit one, as Home would show it. */
    @Test
    public void homesLayoutOnAWorkspaceOpenedFromTheAssistantLightsTheAssistantsMark() {
        bar.setAiPage(new com.termux.app.page.AiPageReach() {
            @Override public boolean shows() { return true; }
            @Override public boolean inFront() { return false; }
            @Override public boolean behind() { return true; }
            @Override public boolean show() { return true; }
        });
        front(Place.workspace(2), homeWithKeys());
        stage.show(DockLayoutKind.HOME, false, 0);
        lay();
        List<ControlBarRows.Mark> marks = view.placedRows().marks;
        assertTrue("the Assistant's", marks.get(0).lit);
        assertFalse("Home page 1", marks.get(1).lit);
    }

    @Test
    public void noKeyIsSentAndNoToolRunsWhileShownAndAPressInFlightIsCancelled() {
        front(Place.home(0), homeWithKeys());
        RectF esc = new RectF(view.mButtonCells.get(0));
        touch(MotionEvent.ACTION_DOWN, esc.centerX(), esc.centerY());
        assertTrue(view.buttonPressActive());
        stage.show(DockLayoutKind.HOME, false, 0);
        assertFalse(view.buttonPressActive());
        touch(MotionEvent.ACTION_UP, esc.centerX(), esc.centerY());
        lay();
        // A fresh press on a key and on the Search tool: nothing acts.
        RectF key = view.mButtonCells.get(0);
        touch(MotionEvent.ACTION_DOWN, key.centerX(), key.centerY());
        touch(MotionEvent.ACTION_UP, key.centerX(), key.centerY());
        RectF search = view.zoneBounds(ControlBarRows.Zone.SEARCH);
        touch(MotionEvent.ACTION_DOWN, search.centerX(), search.centerY());
        touch(MotionEvent.ACTION_UP, search.centerX(), search.centerY());
        ShadowLooper.idleMainLooper();
        assertEquals(Collections.<String>emptyList(), sent);
        assertEquals(Collections.<String>emptyList(), heard);
        assertFalse(view.deckTakes());

        // Back: the key acts again.
        stage.clear();
        lay();
        key = view.mButtonCells.get(0);
        touch(MotionEvent.ACTION_DOWN, key.centerX(), key.centerY());
        touch(MotionEvent.ACTION_UP, key.centerX(), key.centerY());
        assertEquals(Collections.singletonList("key ESC"), sent);
    }

    @NonNull
    private static List<DockBlock> blocksOf(@NonNull List<DockItem> items) {
        List<DockBlock> out = new ArrayList<>();
        for (DockItem item : items) out.add(item.block());
        return out;
    }

    private static final class FakeReadings implements ReadingSlot.Host {
        @Override public boolean shown() { return true; }
        @Override public boolean fahrenheit() { return false; }
        @Override public void samplerWanted(boolean wanted, boolean hardware, boolean card, boolean processes) { }
        @Override public void weatherWanted() { }
    }

    @Test
    public void theBarHasNoNodesOfItsOwnWhileShown() {
        front(Place.home(0), homeWithKeys());
        int before = view.getImportantForAccessibility();
        AccessibilityNodeProvider provider = view.getAccessibilityNodeProvider();
        assertTrue(provider.createAccessibilityNodeInfo(View.NO_ID).getChildCount() > 0);
        stage.show(DockLayoutKind.HOME, false, 0);
        lay();
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS, view.getImportantForAccessibility());
        AccessibilityNodeInfo root = provider.createAccessibilityNodeInfo(View.NO_ID);
        assertEquals(0, root.getChildCount());
        stage.clear();
        lay();
        assertEquals(before, view.getImportantForAccessibility());
        assertTrue(provider.createAccessibilityNodeInfo(View.NO_ID).getChildCount() > 0);
    }

    @Test
    public void detachingClearsThePreview() {
        FrameLayout root = new FrameLayout(activity);
        activity.setContentView(root);
        root.addView(view);
        front(Place.home(0), shipped);
        stage.show(DockLayoutKind.HOME, false, 0);
        assertTrue(view.staged());
        root.removeView(view);
        assertFalse(view.staged());
        assertEquals(DockPlacement.Case.CHANGED, view.placement());
    }

    @Test
    public void theGeometryListsHomesRowsWithTheirSpotsAndTheSameCellsTouchUses() {
        front(Place.workspace(2), homeWithKeys());
        assertTrue(stage.geometry().isEmpty());
        stage.show(DockLayoutKind.HOME, false, 0);
        lay();
        DockEditorStage.Geometry geometry = stage.geometry();
        assertFalse(geometry.isEmpty());
        DockLayout home = homeWithKeys().of(DockLayoutKind.HOME);
        // Every row of Home's layout that shows with the keyboard down, top to bottom.
        int shown = 0;
        for (DockRow row : home.rows()) if (row.shows(false)) shown++;
        assertEquals(shown, geometry.rows.size());
        DockEditorStage.Row keys = geometry.row(1);
        assertNotNull(keys);
        DockEditorStage.Item esc = geometry.item(DockEdit.Spot.of(1, 0, 0));
        DockEditorStage.Item tab = geometry.item(DockEdit.Spot.of(1, 0, C));
        assertNotNull(esc);
        assertNotNull(tab);
        assertEquals(C, esc.width);
        // The item stands where the key's touch target is (the view is the pane here).
        RectF cell = view.mButtonCells.get(0);
        float top = view.contentTopPx();
        assertEquals(Math.round(cell.left), esc.bounds.left);
        assertEquals(Math.round(cell.top + top), esc.bounds.top);
        assertEquals(Math.round(cell.right), esc.bounds.right);
        assertEquals(Math.round(keys.xOf(0)), esc.bounds.left);
        assertEquals(Math.round(keys.xOf(C)), esc.bounds.right);
        // Blocks are items too: the place chip's row holds the PLACE block at its first cell.
        DockEditorStage.Row first = geometry.rows.get(0);
        assertEquals(0, first.index);
        assertFalse(first.items.isEmpty());
        // The card holds every row.
        DockEditorStage.Row last = geometry.rows.get(geometry.rows.size() - 1);
        assertTrue(geometry.card.top <= first.bounds.top);
        assertTrue(geometry.card.bottom >= last.bounds.bottom);

        stage.clear();
        lay();
        assertTrue(stage.geometry().isEmpty());
    }

    @Test
    public void aStoreChangeWhileShownUpdatesTheGeometryAndTellsTheListenerOnce() {
        front(Place.home(0), homeWithKeys());
        stage.show(DockLayoutKind.HOME, false, 0);
        lay();
        int[] told = new int[1];
        stage.setListener(() -> told[0]++);
        // The editor saves a step: F1 joins the key row.
        DockLayout home = homeWithKeys().of(DockLayoutKind.HOME);
        List<DockRow> rows = new ArrayList<>(home.rows());
        rows.set(1, keys("esc", "tab", "f1"));
        bar.setDockLayouts(DockLayouts.linked(home.withRows(rows), DockLayoutDefaults.terminal()));
        lay();
        assertEquals(1, told[0]);
        assertNotNull(stage.geometry().item(DockEdit.Spot.of(1, 0, 2 * C)));
        // The same placing again changes nothing: nobody is told.
        lay();
        assertEquals(1, told[0]);
    }

    /** A steady layout's miniature keeps the stored row indices: the editor's spots name the stored rows. */
    @Test
    public void aSteadyMiniatureKeepsTheStoredRowIndices() {
        List<DockRow> rows = new ArrayList<>();
        rows.add(keys("esc"));
        rows.add(keys("tab").withShow(DockRow.Show.TYPING));
        rows.add(keys("f1").withShow(DockRow.Show.KEYBOARD_DOWN));
        DockLayout terminal = DockLayoutDefaults.terminal().withRows(rows).withSteady(true);
        front(Place.workspace(1), DockLayouts.linked(shipped.of(DockLayoutKind.HOME), terminal));
        stage.setBoard(false);
        stage.show(DockLayoutKind.TERMINAL, true, 0);
        lay();
        DockEditorStage.Geometry geometry = stage.geometry();
        List<Integer> indices = new ArrayList<>();
        for (DockEditorStage.Row row : geometry.rows) indices.add(row.index);
        assertEquals(java.util.Arrays.asList(0, 2), indices);
        assertNotNull(geometry.item(DockEdit.Spot.of(2, 0, 0)));
    }

    @Test
    public void pageTwoPutsPageTwosItemsInTheGeometry() {
        DockRow turning = DockRow.of(DockRow.Show.ALWAYS, false, Collections.singletonList(
            DockItem.button(DockButton.of(DockAct.key("tab")), 0, C)))
            .withPage(1, Collections.singletonList(DockItem.button(DockButton.of(DockAct.key("f1")), 3 * C, C)));
        DockLayout terminal = DockLayoutDefaults.terminal().withRows(Collections.singletonList(turning));
        front(Place.workspace(1), DockLayouts.linked(shipped.of(DockLayoutKind.HOME), terminal));
        stage.show(DockLayoutKind.TERMINAL, false, 1);
        lay();
        DockEditorStage.Row row = stage.geometry().row(0);
        assertNotNull(row);
        assertEquals(1, row.page);
        assertEquals(2, row.pageCount);
        assertNull(row.itemAt(0, 0));
        assertNotNull(row.itemAt(0, 3 * C));
        assertEquals(DockEdit.Spot.of(0, 1, 3 * C), row.itemAt(0, 3 * C).spot);
        // The kind's own kept page is untouched by the editor's.
        assertEquals(0, bar.dockPage(DockLayoutKind.TERMINAL));
    }

    /** A place for a new row stands over, between and under the board's rows, and the thickness counts them. */
    @Test
    public void thePlacesForANewRowStandRoundEveryRow() throws Exception {
        front(Place.home(0), homeWithKeys());
        DockLayout home = homeWithKeys().of(DockLayoutKind.HOME);
        float rows = 0f;
        for (DockRow row : home.rows()) if (row.shows(false)) rows += DockPlacement.rowDp(row, home,
            ControlBarPlacement.Place.HOME);
        // The board form stands only when Arrange asks for it; else the miniature's Dock in use.
        stage.setBoard(true);
        stage.show(DockLayoutKind.HOME, false, 0);
        lay();
        float density = activity.getResources().getDisplayMetrics().density;
        float place = DockButtonRows.NEW_ROW_DP + 2 * DockButtonRows.NEW_ROW_AIR_DP;
        DockEditorStage.Geometry geometry = stage.geometry();
        assertEquals(geometry.rows.size() + 1, geometry.newRows.size());
        assertEquals(2 * ControlBarPlacement.PAD_DP + rows + geometry.newRows.size() * place, bar.layoutDp(false), 0.01f);
        // Whichever keyboard state the room is asked for: the staged state stands.
        assertEquals(bar.layoutDp(false), bar.layoutDp(true), 0f);
        for (int i = 0; i < geometry.newRows.size(); i++) {
            DockEditorStage.NewRow at = geometry.newRows.get(i);
            assertEquals(DockButtonRows.NEW_ROW_DP * density, at.bounds.height(), 1f);
            if (i > 0) {
                assertTrue(at.bounds.top >= geometry.rows.get(i - 1).bounds.bottom);
                assertEquals(geometry.rows.get(i - 1).index + 1, at.before);
            }
            if (i < geometry.rows.size()) assertTrue(at.bounds.bottom <= geometry.rows.get(i).bounds.top);
        }
        // The last one stands whole in the card, with the card's padding under it.
        assertEquals((ControlBarPlacement.PAD_DP + DockButtonRows.NEW_ROW_AIR_DP) * density,
            geometry.card.bottom - geometry.newRows.get(geometry.newRows.size() - 1).bounds.bottom, 1.5f);
        stage.clear();
        stage.setBoard(false);
        stage.show(DockLayoutKind.HOME, false, 0);
        lay();
        assertTrue("the miniature keeps none", stage.geometry().newRows.isEmpty());
    }

    /** Pages to turn: "Page 1 of 2" has its line in the card, under the last place for a new row. */
    @Test
    public void theBoardKeepsRoomForThePageLineUnderTheLastPlace() {
        DockRow turning = DockRow.of(DockRow.Show.ALWAYS, false, Collections.singletonList(
            DockItem.button(DockButton.of(DockAct.key("tab")), 0, C)));
        front(Place.workspace(1), DockLayouts.linked(shipped.of(DockLayoutKind.HOME),
            DockLayoutDefaults.terminal().withRows(Collections.singletonList(turning))));
        stage.setBoard(true);
        stage.show(DockLayoutKind.TERMINAL, false, 0);
        lay();
        float onePage = bar.layoutDp(false);
        front(Place.workspace(1), DockLayouts.linked(shipped.of(DockLayoutKind.HOME),
            DockLayoutDefaults.terminal().withRows(Collections.singletonList(turning.withPage(1,
                Collections.singletonList(DockItem.button(DockButton.of(DockAct.key("f1")), 0, C)))))));
        stage.show(DockLayoutKind.TERMINAL, false, 0);
        lay();
        assertEquals(onePage + DockButtonRows.STAGE_LINE_DP, bar.layoutDp(false), 0.01f);
        DockEditorStage.Geometry geometry = stage.geometry();
        float density = activity.getResources().getDisplayMetrics().density;
        assertTrue(geometry.card.bottom - geometry.newRows.get(geometry.newRows.size() - 1).bounds.bottom
            >= DockButtonRows.STAGE_LINE_DP * density - 1f);
    }

    @Test
    public void anEmptyLayoutShowsAnEmptyCardWithOnePlaceForARow() {
        DockLayout empty = DockLayoutDefaults.terminal().withRows(Collections.<DockRow>emptyList());
        front(Place.workspace(1), DockLayouts.linked(shipped.of(DockLayoutKind.HOME), empty));
        assertEquals(DockPlacement.Case.EMPTY, view.placement());
        stage.setBoard(true);
        stage.show(DockLayoutKind.TERMINAL, false, 0);
        lay();
        DockEditorStage.Geometry geometry = stage.geometry();
        assertFalse(geometry.isEmpty());
        assertTrue(geometry.rows.isEmpty());
        assertEquals(1, geometry.newRows.size());
        assertEquals(0, geometry.newRows.get(0).before);
    }

    /**
     * A tool on the board is ringed by the shape the Dock draws for it: in a pill (Move and Search,
     * two items in one capsule), its own half of the pill's capsule with the capsule's corner; on its
     * own, the disc it is lit in (on Home, its whole tool cell, half its smaller side for the corner).
     */
    @Test
    public void everyToolCarriesTheShapeTheDockDrawsForIt() {
        // The shipped Home holds no pill, so the apps row is set by hand: the drawer, the apps, one pill of two.
        DockLayout shipped = DockTestHomes.home(true, true, false);
        List<DockItem> held = new ArrayList<>();
        held.add(DockItem.button(DockButton.of(DockAct.action(ControlBarToolOrder.id(ControlBarTool.DRAWER))), 0, C));
        held.add(DockItem.block(DockBlock.PINNED_APPS, C, 7 * C));
        held.add(DockItem.button(DockButton.of(DockAct.action(ControlBarToolOrder.id(ControlBarTool.NAVIGATION))), 8 * C, C));
        held.add(DockItem.button(DockButton.of(DockAct.action(ControlBarToolOrder.id(ControlBarTool.SEARCH))), 9 * C, C));
        List<DockRow> heldRows = new ArrayList<>(shipped.rows());
        heldRows.set(1, com.termux.app.controlbar.dock.TestGroups.grouped(DockRow.of(DockRow.Show.ALWAYS, true, held), 0, com.termux.app.controlbar.dock.TestGroups.group(0, 8 * C, 2 * C)));
        DockLayout home = shipped.withRows(heldRows);
        front(Place.home(0), DockLayouts.linked(home, DockLayoutDefaults.terminal()));
        stage.show(DockLayoutKind.HOME, false, 0);
        lay();
        DockEditorStage.Geometry geometry = stage.geometry();
        float dx = geometry.card.left;
        float dy = geometry.card.top;
        float plate = DockButtonLook.PLATE_DP * activity.getResources().getDisplayMetrics().density;
        int checked = 0;
        int matched = 0;
        for (DockItem item : home.rows().get(1).itemsOf(0)) {
            if (item.isBlock()) continue;
            DockEditorStage.Item shown = geometry.item(DockEdit.Spot.of(1, 0, item.first()));
            String what = item.button().tap().value();
            assertNotNull(what, shown);
            RectF cell = null;
            for (RectF c : view.mToolCells) {
                if (c.centerX() + dx > shown.bounds.left && c.centerX() + dx < shown.bounds.right) cell = c;
            }
            assertNotNull(what + " is drawn as a tool", cell);
            RectF pill = null;
            for (RectF p : view.mButtonPills) if (p.contains(cell.centerX(), cell.centerY())) pill = p;
            RectF want;
            float corner;
            if (home.rows().get(1).trim(0).groupAt(item.line(), item.first()) != null) {
                assertNotNull(what + " stands in its pill", pill);
                // A pill on the pinned apps' line wears their capsule's height and corner.
                RectF shape = new RectF();
                corner = DockButtonDrawer.pillShape(pill, plate, shape);
                want = new RectF(Math.max(pill.left, cell.left), Math.max(shape.top, cell.top),
                    Math.min(pill.right, cell.right), Math.min(shape.bottom, cell.bottom));
                if (((DockPlate) pill).matchesApps()) {
                    assertEquals(what + " wears the apps' corner", view.mDeck.radiusPx, corner, 0.01f);
                    assertEquals(what + " as tall as the apps", view.mDeck.deckTop, shape.top, 0.01f);
                }
            } else {
                assertNull(what + " stands in no pill", pill);
                want = new RectF(cell);
                corner = Math.min(cell.width(), cell.height()) / 2f;
            }
            want.offset(dx, dy);
            assertShape(what, want, corner, shown);
            if (pill != null && ((DockPlate) pill).matchesApps()) matched++;
            checked++;
        }
        assertEquals("the drawer, Move and Search", 3, checked);
        assertTrue("Home's group stands on the apps' line and wears their capsule", matched > 0);
    }

    /**
     * Home's blocks on the board are ringed by what the Dock draws: the pinned apps by the deck's
     * plane and its corner; Status (one item) by its drawn pieces together, the place badge to the
     * reading pill, at the smaller of their corners.
     */
    @Test
    public void everyHomeBlockCarriesTheShapeTheDockDrawsForIt() {
        DockLayout home = DockTestHomes.home(true, false, false);
        front(Place.home(0), DockLayouts.linked(home, DockLayoutDefaults.terminal()));
        stage.show(DockLayoutKind.HOME, false, 0);
        lay();
        DockEditorStage.Geometry geometry = stage.geometry();
        float dx = geometry.card.left;
        float dy = geometry.card.top;
        DockItem apps = home.rows().get(1).itemsOf(0).get(0);
        assertEquals(DockBlock.PINNED_APPS, apps.block());
        RectF deck = new RectF(view.mDeck.plateLeft, view.mDeck.deckTop, view.mDeck.deckRight, view.mDeck.deckBottom);
        assertFalse(deck.isEmpty());
        deck.offset(dx, dy);
        assertShape("pinned apps", deck, view.mDeck.radiusPx, geometry.item(DockEdit.Spot.of(1, 0, apps.first())));

        // The status items are outlined each in its own cell.
        for (DockItem item : home.rows().get(0).itemsOf(0)) {
            assertNotNull(item.block().id(), geometry.item(DockEdit.Spot.of(0, 0, item.first())));
        }
    }

    /** A Workspaces block of its own is ringed by the reel's rect and corner. */
    @Test
    public void theWorkspacesReelCarriesTheShapeTheDockDraws() {
        List<DockRow> rows = new ArrayList<>(DockTestHomes.home(false, false, false).rows());
        List<DockItem> blocks = new ArrayList<>();
        blocks.add(DockItem.block(DockBlock.PLACE, 0, 2 * C));
        blocks.add(DockItem.block(DockBlock.CPU, 4 * C, 3 * C));
        rows.add(0, DockRow.of(DockRow.Show.ALWAYS, true, blocks));
        DockLayout home = DockTestHomes.home(false, false, false).withRows(rows);
        front(Place.home(0), DockLayouts.linked(home, DockLayoutDefaults.terminal()));
        stage.show(DockLayoutKind.HOME, false, 0);
        lay();
        DockEditorStage.Geometry geometry = stage.geometry();
        float dx = geometry.card.left;
        float dy = geometry.card.top;
        RectF reel = new RectF(view.mReelDrawer.rect());
        assertFalse("the reel is drawn", reel.isEmpty());
        reel.offset(dx, dy);
        assertShape("workspaces", reel, view.mReelDrawer.cornerPx(), geometry.item(DockEdit.Spot.of(0, 0, 0)));
    }

    private static void assertShape(@NonNull String what, @NonNull RectF want, float corner,
                                    @Nullable DockEditorStage.Item shown) {
        assertNotNull(what, shown);
        assertEquals(what + " left", want.left, shown.drawn.left, 1f);
        assertEquals(what + " top", want.top, shown.drawn.top, 1f);
        assertEquals(what + " right", want.right, shown.drawn.right, 1f);
        assertEquals(what + " bottom", want.bottom, shown.drawn.bottom, 1f);
        assertEquals(what + " corner", corner, shown.drawnRadius, 0.5f);
    }

    /**
     * Office emulator, 1 January: with the phone on its side, Edit Dock asks to turn it upright and shows the Dock
     * beside it. The empty top row had a column there, and the last of the Dock's own was pushed past its side.
     */
    @Test
    public void onItsSideTheBoardShowsTheDockAsItStands() {
        front(Place.home(0), com.termux.app.controlbar.dock.StatusItems.withTopRows(shipped));
        bar.setForm(ControlBarForm.RAIL);
        float inUse = view.railDp(false);
        int rows = view.buttonRows().gridRows(false).size();
        stage.show(DockLayoutKind.HOME, false, 0);
        stage.setBoard(true);
        assertEquals("its columns", rows, view.buttonRows().gridRows(false).size());
        assertEquals("its width", inUse, view.railDp(false), 0f);

        bar.setForm(ControlBarForm.TWO_ROWS);
        assertTrue("turned upright, the board has its top row", view.buttonRows().gridRows(false).get(0).isTop());
        lay();
        assertTrue("and the Dock's card starts under it", cardTop() > 0);
        bar.setForm(ControlBarForm.RAIL);
        view.measure(View.MeasureSpec.makeMeasureSpec(Math.round(inUse), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, Math.round(inUse), 360);
        assertEquals("no part of the Dock at the side is cut away for a top row", 0, cardTop());
        assertEquals("and turned back, the Dock again", inUse, view.railDp(false), 0f);
        stage.clear();
        assertEquals(inUse, view.railDp(false), 0f);
    }

    /** Where the Dock's glass starts in the view. */
    private int cardTop() {
        android.graphics.Outline outline = new android.graphics.Outline();
        view.getOutlineProvider().getOutline(view, outline);
        android.graphics.Rect rect = new android.graphics.Rect();
        assertTrue("one card", outline.getRect(rect));
        return rect.top;
    }

    @Test
    public void theRailAnswersEmpty() {
        front(Place.home(0), homeWithKeys());
        view.setForm(ControlBarForm.RAIL);
        stage.show(DockLayoutKind.HOME, false, 0);
        lay();
        assertTrue(stage.geometry().isEmpty());
    }

    private final class FakeDesktop implements ControlBar.Desktop {
        @Override public void setFrontListener(@Nullable TilingDesktop.FrontListener listener) { }
        @NonNull @Override public Place front() { return place; }
        @NonNull @Override public List<TilingPane> frontPanes() { return Collections.emptyList(); }
        @Nullable @Override public TilingPane frontMainPane() { return null; }
        @Override public long frontFocusedPaneId() { return -1; }
        @Override public boolean focusPane(long paneId) { return true; }
        @Override public void split() { }
        @Override public void newTerminal() { heard.add("new terminal"); }
        @Override public boolean toggleFrontKeyboard() { return false; }
        @Override public boolean toggleFrontMouseMode() { return false; }
        @Override public boolean frontFullScreen() { return fullScreen; }
        @Override public boolean setFrontFullScreen(boolean value) { return false; }
    }

    private final class FakeHost implements ControlBar.Host {
        @Override public int homePageCount() { return 1; }
        @Override public int homePageInFront() { return 0; }
        @Override public void showHomePage(int page) { }
        @NonNull @Override public List<ControlBarView.PinnedApp> pinnedApps() { return Collections.emptyList(); }
        @Override public void openPinnedApp(int index) { }
        @Override public void holdPinnedApp(int index, @NonNull View anchor) { }
        @Override public void openSearch() { heard.add("search"); }
        @Override public void openDrawer() { heard.add("drawer"); }
        @Override public void openOverview() { heard.add("overview"); }
        @Override public boolean drawerToolShown() { return false; }
        @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return null; }
        @Override public float cornerRadiusPx() { return 0f; }
        @Override public int ink() { return 0xFFFFFFFF; }
        @Override public int accent() { return 0xFF00FF00; }
    }

    /**
     * The ring's source: every button the editor is given carries the shape the Dock draws for it at
     * rest. A key on its own: its cap (38 dp at most, centred, half the chips' gap in from each side,
     * 12 dp corners at most). A key in a pill: its part of the pill's capsule (the capsule's height,
     * half of it for the corner). Worked out here from the Dock's own cells and pills, not the editor.
     */
    @Test
    public void everyButtonCarriesTheShapeTheDockDrawsForIt() {
        List<DockRow> rows = new ArrayList<>(shipped.of(DockLayoutKind.HOME).rows());
        List<DockItem> keys = new ArrayList<>();
        keys.add(DockItem.button(DockButton.of(DockAct.key("esc")), 0, C));
        keys.add(DockItem.button(DockButton.of(DockAct.key("tab")), C, C));
        keys.add(DockItem.button(DockButton.of(DockAct.key("ctrl")), 2 * C, C));
        keys.add(DockItem.button(DockButton.of(DockAct.key("alt")), 4 * C, 2 * C));
        rows.add(1, com.termux.app.controlbar.dock.TestGroups.grouped(DockRow.of(DockRow.Show.ALWAYS, true, keys), 0, com.termux.app.controlbar.dock.TestGroups.group(0, C, 2 * C)));
        DockLayouts layouts = DockLayouts.linked(shipped.of(DockLayoutKind.HOME).withRows(rows), DockLayoutDefaults.terminal());
        front(Place.home(0), layouts);
        stage.show(DockLayoutKind.HOME, false, 0);
        lay();
        DockEditorStage.Geometry geometry = stage.geometry();
        float density = activity.getResources().getDisplayMetrics().density;
        float plate = DockButtonLook.PLATE_DP * density;
        int checked = 0;
        for (int k = 0; k < keys.size(); k++) {
            DockItem key = keys.get(k);
            DockEditorStage.Item shown = geometry.item(DockEdit.Spot.of(1, 0, key.first()));
            assertNotNull(key.button().tap().value(), shown);
            int at = view.mButtonItems.indexOf(view.mButtonItems.stream().filter(
                d -> d.first() == key.first() && d.button() != null && d.button().equals(key.button())).findFirst().orElse(null));
            assertTrue(key.button().tap().value() + " is drawn", at >= 0);
            RectF cell = view.mButtonCells.get(at);
            // The Dock's cell to the editor's coordinates: the item's bounds are that cell, moved.
            float dx = shown.bounds.left - cell.left;
            float dy = shown.bounds.top - cell.top;
            RectF pill = null;
            for (RectF p : view.mButtonPills) if (p.contains(cell.centerX(), cell.centerY())) pill = p;
            RectF want;
            float corner;
            if (pill != null) {
                assertNotNull("a pilled key stands in its pill", pill);
                float half = Math.min(plate, pill.height()) / 2f;
                // A group's plate stands its air in from its room: its ends are the plate's.
                want = new RectF(Math.max(cell.left, pill.left), pill.centerY() - half, Math.min(cell.right, pill.right),
                    pill.centerY() + half);
                corner = Math.min(((DockPlate) pill).cornerPx, half);
            } else {
                float half = Math.min(plate, cell.height()) / 2f;
                float in = ControlBarView.INNER_GAP_DP * density / 2f;
                want = new RectF(cell.left + in, cell.centerY() - half, cell.right - in, cell.centerY() + half);
                corner = Math.min(DockButtonLook.PLATE_CORNER_DP * density, half);
            }
            want.offset(dx, dy);
            String what = key.button().tap().value();
            assertEquals(what + " left", want.left, shown.drawn.left, 1f);
            assertEquals(what + " top", want.top, shown.drawn.top, 1f);
            assertEquals(what + " right", want.right, shown.drawn.right, 1f);
            assertEquals(what + " bottom", want.bottom, shown.drawn.bottom, 1f);
            assertEquals(what + " corner", corner, shown.drawnRadius, 0.01f);
            checked++;
        }
        assertEquals(4, checked);
    }
}
