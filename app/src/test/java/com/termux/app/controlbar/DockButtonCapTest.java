package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.text.Spanned;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.shared.termux.font.NerdFontSpans;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;

/** Every button with a legend or a glyph sits on a faint cap of the Dock's ink; an app's icon does not. */
@RunWith(RobolectricTestRunner.class)
public class DockButtonCapTest {

    /** One cell of the shipped ten-cell grid, in units. */
    private static final int C = com.termux.app.controlbar.dock.DockLayout.UNITS / 10;

    private static final float DENSITY = 2f;
    private static final int INK = 0xFFE6E1E5;

    private static DockButtonDrawer drawer(Context context) {
        BarDrawKit kit = new BarDrawKit(DENSITY);
        kit.ink = INK;
        ToolDrawer tools = new ToolDrawer(kit, new EnumMap<>(ControlBarTool.class), new ArrayList<>(),
            new ArrayList<>(), new ArrayList<>());
        return new DockButtonDrawer(context, kit, tools, new EnumMap<>(ControlBarTool.class));
    }

    @Test
    public void aCapStandsInsideItsWholeSpanByTheGapBetweenChips() {
        float inset = DENSITY * ControlBarView.INNER_GAP_DP / 2f;
        float plate = DENSITY * DockButtonLook.PLATE_DP;
        RectF one = new RectF(0f, 0f, 80f, 88f);
        RectF two = new RectF(80f, 0f, 240f, 88f);
        RectF cap = new RectF();
        DockButtonDrawer.capRect(one, plate, inset, cap);
        assertEquals(inset, cap.left, 0.001f);
        assertEquals(80f - inset, cap.right, 0.001f);
        assertEquals(plate, cap.height(), 0.001f);
        assertEquals(one.centerY(), cap.centerY(), 0.001f);
        DockButtonDrawer.capRect(two, plate, inset, cap);
        assertEquals(80f + inset, cap.left, 0.001f);
        assertEquals(240f - inset, cap.right, 0.001f);
    }

    @Test
    public void everyFaceButAnAppIconIsCapped() {
        assertTrue(DockButtonDrawer.capped(DockButtonLook.Face.LEGEND));
        assertTrue(DockButtonDrawer.capped(DockButtonLook.Face.TOOL_GLYPH));
        assertTrue(DockButtonDrawer.capped(DockButtonLook.Face.ACTION_ICON));
        assertFalse(DockButtonDrawer.capped(DockButtonLook.Face.APP_ICON));
    }

    @Test
    public void theCapFillIsTheInkAtTheSharedFaintAlpha() {
        Context context = ApplicationProvider.getApplicationContext();
        DockButtonDrawer drawer = drawer(context);
        List<DockItem> items = Collections.singletonList(DockItem.button(DockButton.of(DockAct.key("home")), 0, 2 * C));
        List<RectF> cells = Collections.singletonList(new RectF(0f, 0f, 200f, 88f));
        drawer.prepare(items, cells);
        List<RectF> rects = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        Canvas recorder = new Canvas(Bitmap.createBitmap(200, 88, Bitmap.Config.ARGB_8888)) {
            @Override
            public void drawRoundRect(RectF rect, float rx, float ry, android.graphics.Paint paint) {
                rects.add(new RectF(rect));
                colors.add(paint.getColor());
            }
        };
        drawer.draw(recorder, items, cells, Collections.emptyList(),
            new DockButtonLook.State[DockAct.MODIFIERS.size()], true, true,
            new DockButtonArt(context.getResources(), Runnable::run, Runnable::run, () -> { }), -1);
        assertEquals("one cap over the two-cell span, nothing else at rest", 1, rects.size());
        float inset = DENSITY * ControlBarView.INNER_GAP_DP / 2f;
        assertEquals(inset, rects.get(0).left, 0.001f);
        assertEquals(200f - inset, rects.get(0).right, 0.001f);
        assertEquals(androidx.core.graphics.ColorUtils.setAlphaComponent(INK,
            Math.round(255f * DockButtonLook.CAP_FILL)), (int) colors.get(0));
    }

    @Test
    public void aNerdFontCodePointInALabelIsDrawnThroughTheSpanPath() {
        Context context = ApplicationProvider.getApplicationContext();
        DockButtonDrawer drawer = drawer(context);
        DockButton button = DockButton.of(DockAct.text("x", false)).withLabel("");
        List<DockItem> items = Collections.singletonList(DockItem.button(button, 0, C));
        drawer.prepare(items, Collections.singletonList(new RectF(0f, 0f, 120f, 88f)));
        CharSequence drawn = drawer.legendText(0);
        assertNotNull(drawn);
        CharSequence expected = NerdFontSpans.span(context, "");
        assertEquals(expected instanceof Spanned, drawn instanceof Spanned);
        assertEquals("", drawn.toString());
    }

    private static final String MAIL = "org.example.mail";

    /** The round rects and translations a draw of one app button makes, with the art as given. */
    private static List<RectF> drawApp(Context context, boolean absent, boolean unfit, boolean icon,
                                       List<Float> translateY) throws Exception {
        DockButtonDrawer drawer = drawer(context);
        DockButtonArt art = new DockButtonArt(context.getResources(), Runnable::run, Runnable::run, () -> { });
        if (absent) field(art, "mAbsent", new ArrayList<>(Collections.singletonList(MAIL)));
        if (unfit) field(art, "mUnfit", new ArrayList<>(Collections.singletonList(MAIL)));
        if (icon) {
            java.util.Map<String, android.graphics.drawable.Drawable> icons = new java.util.HashMap<>();
            icons.put(MAIL, new android.graphics.drawable.ColorDrawable(0xFF336699));
            field(art, "mIcons", icons);
        }
        List<DockItem> items = Collections.singletonList(DockItem.button(DockButton.of(DockAct.app(MAIL)), 0, 2 * C));
        List<RectF> cells = Collections.singletonList(new RectF(0f, 0f, 200f, 88f));
        drawer.prepare(items, cells);
        List<RectF> rects = new ArrayList<>();
        Canvas recorder = new Canvas(Bitmap.createBitmap(200, 88, Bitmap.Config.ARGB_8888)) {
            @Override
            public void drawRoundRect(RectF rect, float rx, float ry, android.graphics.Paint paint) {
                rects.add(new RectF(rect));
            }

            @Override
            public void translate(float dx, float dy) {
                translateY.add(dy);
            }
        };
        drawer.draw(recorder, items, cells, Collections.emptyList(),
            new DockButtonLook.State[DockAct.MODIFIERS.size()], true, true, art, -1);
        return rects;
    }

    private static void field(Object target, String name, Object value) throws Exception {
        java.lang.reflect.Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, value);
    }

    @Test
    public void anAppButtonDrawingItsLabelIsCappedAndOneWithAnIconOrALoadingIconIsNot() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        assertEquals("no icon to wait for", 1, drawApp(context, true, false, false, new ArrayList<>()).size());
        assertEquals("over the budget", 1, drawApp(context, false, true, false, new ArrayList<>()).size());
        assertEquals("still loading", 0, drawApp(context, false, false, false, new ArrayList<>()).size());
        assertEquals("the icon shows", 0, drawApp(context, false, false, true, new ArrayList<>()).size());
    }

    @Test
    public void theSwipeUpMarksHangFromTheCapsTopAtAnyRowHeight() {
        float up = DENSITY * DockButtonLook.UP_TOP_DP;
        float plate = DENSITY * DockButtonLook.PLATE_DP;
        float inset = DENSITY * ControlBarView.INNER_GAP_DP / 2f;
        for (float rowDp : new float[] {56f, DockBands.STANDARD_DP}) {
            RectF cell = new RectF(0f, 100f, 160f, 100f + rowDp * DENSITY);
            RectF cap = new RectF();
            DockButtonDrawer.capRect(cell, plate, inset, cap);
            assertEquals(cap.top + up, DockButtonDrawer.markTopPx(cell, cap, true, up), 0.001f);
            assertEquals(cell.top + up, DockButtonDrawer.markTopPx(cell, cap, false, up), 0.001f);
        }
    }

    @Test
    public void theUpLegendIsDrawnFromTheCapsTop() {
        Context context = ApplicationProvider.getApplicationContext();
        DockButtonDrawer drawer = drawer(context);
        List<DockItem> items = Collections.singletonList(DockItem.button(
            DockButton.of(DockAct.key("esc")).withUp(DockAct.key("tab")), 0, C));
        RectF cell = new RectF(0f, 50f, 120f, 50f + 56f * DENSITY);
        List<RectF> cells = Collections.singletonList(cell);
        drawer.prepare(items, cells);
        List<RectF> rects = new ArrayList<>();
        List<Float> ys = new ArrayList<>();
        Canvas recorder = new Canvas(Bitmap.createBitmap(200, 400, Bitmap.Config.ARGB_8888)) {
            @Override
            public void drawRoundRect(RectF rect, float rx, float ry, android.graphics.Paint paint) {
                rects.add(new RectF(rect));
            }

            @Override
            public void translate(float dx, float dy) {
                ys.add(dy);
            }
        };
        drawer.draw(recorder, items, cells, Collections.emptyList(),
            new DockButtonLook.State[DockAct.MODIFIERS.size()], true, true,
            new DockButtonArt(context.getResources(), Runnable::run, Runnable::run, () -> { }), -1);
        assertEquals(1, rects.size());
        assertTrue("the cap starts below the cell top", rects.get(0).top > cell.top + 1f);
        assertEquals(rects.get(0).top + DENSITY * DockButtonLook.UP_TOP_DP, ys.get(ys.size() - 1), 0.001f);
    }

    @Test
    public void aLongLabelStaysInsideItsCell() {
        Context context = ApplicationProvider.getApplicationContext();
        DockButtonDrawer drawer = drawer(context);
        DockButton button = DockButton.of(DockAct.text("x", false)).withLabel("JumpJump");
        List<DockItem> items = Collections.singletonList(DockItem.button(button, 0, C));
        float cellWidth = 56f;
        drawer.prepare(items, Collections.singletonList(new RectF(0f, 0f, cellWidth, 88f)));
        android.text.Layout line = drawer.legendLine(0);
        assertNotNull(line);
        assertTrue("the line is laid out no wider than its cell", line.getWidth() <= cellWidth);
        assertTrue("what is drawn is no wider than the line", line.getLineWidth(0) <= line.getWidth() + 0.5f);
    }

    @Test
    public void aLegendShrinksInProportionButNotBelowItsMinimum() {
        assertEquals(12f, DockButtonDrawer.fittedSizePx(12f, 40f, 50f), 0f);
        assertEquals(10f, DockButtonDrawer.fittedSizePx(12f, 60f, 50f), 0.001f);
        assertEquals(9f, DockButtonDrawer.fittedSizePx(12f, 120f, 50f), 0.001f);
    }
}
