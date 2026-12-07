package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;
import android.os.Build;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockGrid;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

/**
 * The top status bar stands in the chrome layer, which starts below the root's status-bar padding.
 * Where the layer starts is known only after layout; read at attach it was 0 and the bar stood the
 * whole padding too low under Android's status bar (pong, 12-02).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w412dp-h800dp-mdpi")
public class TopStatusBarViewPlacementTest {

    @Test public void theBarStandsByWhereTheLayerStartsOnceItIsLaidOut() {
        ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class);
        Activity activity = controller.get();
        int rootPadding = 5;
        FrameLayout root = new FrameLayout(activity);
        root.setPadding(0, rootPadding, 0, 0);
        FrameLayout layer = new FrameLayout(activity);
        root.addView(layer, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        TopStatusBarView bar = new TopStatusBarView(activity, new TopStatusBarView.Listener() {
            @Override public void onTopPage(int index) {}

            @Override public void onTopPlace() {}

            @Override public void onTopStatus(@NonNull Rect cell, @Nullable ReadingKind glyph) {}
        });
        layer.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 40));
        activity.setContentView(root);
        controller.setup();
        ShadowLooper.idleMainLooper();

        int[] at = new int[2];
        layer.getLocationInWindow(at);
        assertEquals("the layer starts below the root's padding", rootPadding, at[1], 0);
        float density = activity.getResources().getDisplayMetrics().density;
        int expected = TopStatusBar.topInLayerPx(0, 0, at[1], density);
        assertEquals("the bar is placed from where the layer stands, not from 0",
            expected, bar.getTranslationY(), 0f);
    }

    private static final int BAR_W = 388;

    private TopStatusBarView laidOut(@NonNull Activity activity) {
        TopStatusBarView bar = new TopStatusBarView(activity, new TopStatusBarView.Listener() {
            @Override public void onTopPage(int index) {}

            @Override public void onTopPlace() {}

            @Override public void onTopStatus(@NonNull Rect cell, @Nullable ReadingKind glyph) {}
        });
        int height = Math.round(StatusPlacement.TOP_BAR_DP * activity.getResources().getDisplayMetrics().density);
        bar.measure(View.MeasureSpec.makeMeasureSpec(BAR_W, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        bar.layout(0, 0, BAR_W, height);
        return bar;
    }

    /**
     * #493: at 412 dp with three Home marks and every reading on, the shipped row (the chip, the
     * marks, the indicators) still has the indicators their values, as the one pill did.
     */
    @Test public void valuesFitInTheShippedRowAt412DpWithThreeMarks() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        TopStatusBarView bar = laidOut(activity);
        bar.setItems(StatusRow.topItems(null), DockLayout.DEFAULT_CELLS);
        bar.setRows(ControlBarRows.of(ControlBarFront.home(3, 0)));
        bar.setReadingDetail(true);
        ReadingGlyphs glyphs = new ReadingGlyphs();
        glyphs.update(100, 100, 100, false, "-12\u00b0");
        bar.setReadingGlyphs(glyphs);
        bar.setReading(true, new ReadingValue(ReadingKind.CPU, "100", "%"));
        assertTrue("the values stand beside the glyphs", bar.valuesShown());
    }

    /** A chip too narrow for "Home" gives the icon alone: no clipped label, the icon's own width. */
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test public void homesBadgeIsTheIconAloneWhenItsSpanCannotHoldTheLabel() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        TopStatusBarView bar = laidOut(activity);
        int cells = DockLayout.DEFAULT_CELLS;
        bar.setItems(java.util.Collections.singletonList(DockItem.block(DockBlock.PLACE, 0, 2)), cells);
        ControlBarRows home = ControlBarRows.of(ControlBarFront.home(3, 0));
        bar.setRows(home);
        float density = activity.getResources().getDisplayMetrics().density;
        float pad = TopStatusBar.endPadPx(bar.getHeight(), density);
        float span = new DockGrid(pad, BAR_W - pad, 0f, cells)
            .span(DockItem.block(DockBlock.PLACE, 0, 2)).length();
        assertTrue("the label does not fit the 2-cell span", bar.badgeFullWidth(home) > span);
        assertEquals(bar.badgeIconOnlyWidth(home), bar.badgeBounds().width(), 0.5f);
        assertFalse(bar.badgeLabelShown());
    }

    /** A long media title is cut to the pill: the pill holds the icon, the gap and the drawn title. */
    @Test public void longMediaTitleStaysInsideReadingPill() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        TopStatusBarView bar = laidOut(activity);
        int cells = DockLayout.DEFAULT_CELLS;
        DockItem readings = DockItem.block(DockBlock.READINGS, cells - 3, 3);
        bar.setItems(java.util.Collections.singletonList(readings), cells);
        bar.setRows(ControlBarRows.of(ControlBarFront.home(3, 0)));
        bar.setReading(true, new ReadingValue(ReadingKind.MEDIA,
            "A very long song title that goes on and on, by an artist with a long name too", ""));
        float density = activity.getResources().getDisplayMetrics().density;
        float pad = TopStatusBar.endPadPx(bar.getHeight(), density);
        DockGrid.Span span = new DockGrid(pad, BAR_W - pad, 0f, cells).span(readings);
        android.graphics.RectF pill = bar.readingBounds();
        assertFalse(pill.isEmpty());
        assertTrue("pill inside its cell", pill.left >= span.from - 0.5f && pill.right <= span.to + 0.5f);
        float drawn = 2f * ReadingPill.END_PAD_DP * density + ControlBarView.READING_ICON_DP * density
            + 3f * density + bar.readingTitleWidthPx();
        assertTrue("the title is cut", bar.readingTitleWidthPx() > 0f);
        assertTrue("icon and title " + drawn + " inside the pill " + pill.width(), drawn <= pill.width() + 0.5f);
    }

    /** Many pages in a narrow Marks block: the strip ends with its span, so the next block's taps are its own. */
    @Test public void narrowMarksDoNotStealAdjacentTaps() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        final int[] pages = {0};
        TopStatusBarView bar = new TopStatusBarView(activity, new TopStatusBarView.Listener() {
            @Override public void onTopPage(int index) { pages[0]++; }

            @Override public void onTopPlace() {}

            @Override public void onTopStatus(@NonNull Rect cell, @Nullable ReadingKind glyph) {}
        });
        int height = Math.round(StatusPlacement.TOP_BAR_DP * activity.getResources().getDisplayMetrics().density);
        bar.measure(View.MeasureSpec.makeMeasureSpec(BAR_W, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        bar.layout(0, 0, BAR_W, height);
        int cells = DockLayout.DEFAULT_CELLS;
        DockItem marks = DockItem.block(DockBlock.MARKS, 0, 1);
        DockItem readings = DockItem.block(DockBlock.READINGS, 4, 6);
        bar.setItems(java.util.Arrays.asList(marks, readings), cells);
        bar.setRows(ControlBarRows.of(ControlBarFront.home(40, 0)));
        bar.setReading(true, new ReadingValue(ReadingKind.CPU, "100", "%"));
        android.graphics.RectF pill = bar.readingBounds();
        assertFalse(pill.isEmpty());
        float pad = TopStatusBar.endPadPx(bar.getHeight(), activity.getResources().getDisplayMetrics().density);
        DockGrid.Span span = new DockGrid(pad, BAR_W - pad, 0f, cells).span(marks);
        float x = Math.max(pill.left + 1f, span.to + 1f);
        long t = android.os.SystemClock.uptimeMillis();
        float y = bar.getHeight() / 2f;
        bar.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        bar.onTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_UP, x, y, 0));
        assertEquals("no page was picked", 0, pages[0]);
    }

    /**
     * A narrow custom Readings span: the readings give way as on the Dock's grid (ReadingFit, Calm
     * by its own widths), so what is drawn stays inside the cell, in Expressive and in Calm.
     */
    @Test public void narrowReadingsStayInsideTheirCell() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        for (boolean calm : new boolean[] {false, true}) {
            TopStatusBarView bar = laidOut(activity);
            int cells = DockLayout.DEFAULT_CELLS;
            DockItem readings = DockItem.block(DockBlock.READINGS, cells - 2, 2);
            bar.setItems(java.util.Collections.singletonList(readings), cells);
            bar.setRows(ControlBarRows.of(ControlBarFront.home(3, 0)));
            bar.setStatusStyle(calm);
            bar.setReadingDetail(true);
            ReadingGlyphs glyphs = new ReadingGlyphs();
            glyphs.update(100, 100, 100, true, "-12\u00b0");
            bar.setReadingGlyphs(glyphs);
            bar.setReading(true, new ReadingValue(ReadingKind.CPU, "100", "%"));
            float pad = TopStatusBar.endPadPx(bar.getHeight(), activity.getResources().getDisplayMetrics().density);
            DockGrid.Span span = new DockGrid(pad, BAR_W - pad, 0f, cells).span(readings);
            android.graphics.RectF pill = bar.readingBounds();
            String style = calm ? "Calm" : "Expressive";
            assertFalse(style, pill.isEmpty());
            assertTrue(style + " pill inside its cell", pill.left >= span.from - 0.5f && pill.right <= span.to + 0.5f);
            assertTrue(style + " drawn line " + bar.readingContentPx() + " inside its pill " + pill.width(),
                bar.readingContentPx() <= pill.width() + 0.5f);
        }
    }

    /** The glass the dock's service grants is the bar's background; none grants the capsule's own fill. */
    @Test public void theBarWearsTheDocksGlassOrTheCapsuleFill() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        TopStatusBarView bar = laidOut(activity);
        final Drawable glass = new ColorDrawable(0x80FFFFFF);
        final Drawable[] grant = {glass};
        final float[] radius = {-1f};
        final int[] letGo = {0};
        bar.setGlassSource(new TopStatusBarView.GlassSource() {
            @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) {
                radius[0] = radiusPx;
                return grant[0];
            }

            @Override public void letGo(@NonNull View anchor) {
                letGo[0]++;
            }
        });
        // Hidden, it asks for none (the controller adds the bar hidden).
        bar.show(false);
        assertFalse(bar.wearsGlass());
        assertNull(bar.getBackground());
        bar.show(true);
        assertTrue(bar.wearsGlass());
        assertSame(glass, bar.getBackground());
        assertEquals("a capsule: round at half its height", bar.getHeight() / 2f, radius[0], 0f);
        // The glass is not granted (no frame yet): the capsule's own fill stands.
        grant[0] = null;
        bar.redressGlass();
        assertFalse(bar.wearsGlass());
        assertNull(bar.getBackground());
    }

    /** Hiding the bar (status moved to the Dock, or the dock is away) lets its glass go. */
    @Test public void hidingTheBarLetsItsGlassGo() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        TopStatusBarView bar = laidOut(activity);
        final int[] letGo = {0};
        bar.setGlassSource(new TopStatusBarView.GlassSource() {
            @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) {
                return new ColorDrawable(0x80FFFFFF);
            }

            @Override public void letGo(@NonNull View anchor) {
                letGo[0]++;
            }
        });
        bar.show(false);
        bar.show(true);
        assertTrue(bar.wearsGlass());
        int before = letGo[0];
        bar.show(false);
        assertEquals(before + 1, letGo[0]);
        assertFalse(bar.wearsGlass());
        assertNull(bar.getBackground());
        // Hiding it again changes nothing.
        bar.show(false);
        assertEquals(before + 1, letGo[0]);
    }

    /**
     * A tall status row may hold two status blocks in the same cells on different lines; the top bar
     * is one line, so the upper one keeps the cells and nothing is drawn over it.
     */
    @Test public void statusBlocksOnSeparateLinesOfTheSameCellsDoNotOverlapOnTop() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        TopStatusBarView bar = laidOut(activity);
        int cells = DockLayout.DEFAULT_CELLS;
        DockItem marks = DockItem.block(DockBlock.MARKS, 0, 6);
        DockItem readings = DockItem.block(DockBlock.READINGS, 0, 6).withLine(1);
        DockItem place = DockItem.block(DockBlock.PLACE, 7, 2).withLine(1);
        bar.setItems(java.util.Arrays.asList(marks, readings, place), cells);
        bar.setRows(ControlBarRows.of(ControlBarFront.home(3, 0)));
        bar.setReading(true, new ReadingValue(ReadingKind.CPU, "100", "%"));
        assertEquals(java.util.Arrays.asList(marks, place.withLine(0)), bar.items());
        assertTrue("the readings are not laid over the marks", bar.readingBounds().isEmpty());
        assertFalse("a lower-line block in free cells still stands", bar.badgeBounds().isEmpty());
    }
}
