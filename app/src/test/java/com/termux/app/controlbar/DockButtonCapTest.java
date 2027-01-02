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

import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.controlbar.dock.model.ControlBarToolOrder;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockDivider;
import com.termux.app.controlbar.dock.model.DockGroup;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.controlbar.dock.model.DockTrim;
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
    private static final int C = DockLayout.UNITS / 10;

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
    public void theCapFillIsTheInkAtTheSharedFaintAlpha() {
        Context context = ApplicationProvider.getApplicationContext();
        DockButtonDrawer drawer = drawer(context);
        List<DockItem> items = Collections.singletonList(DockItem.button(DockButton.of(DockAct.key("home")), 0, 2 * C));
        List<RectF> cells = Collections.singletonList(new RectF(0f, 0f, 200f, 88f));
        drawer.prepare(items, cells, Collections.emptyList());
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

    /**
     * Review P2, 12-17: down a rail wider than a plate the cap is a plate across, and a long legend
     * fitted to the cell's width drew past it and its group's capsule. It is laid out on the cap.
     */
    @Test
    public void downAWideRailALegendKeepsOnItsCap() {
        Context context = ApplicationProvider.getApplicationContext();
        DockButtonDrawer drawer = drawer(context);
        DockButton button = DockButton.of(DockAct.text("make deploy", false)).withLabel("Deploy everything");
        List<DockItem> items = Collections.singletonList(DockItem.button(button, 0, C));
        RectF cell = new RectF(0f, 0f, 68f * DENSITY, 60f * DENSITY);
        List<RectF> cells = Collections.singletonList(cell);
        List<RectF> pills = Collections.singletonList(
            new DockPlate(cell.left, cell.top, cell.right, cell.bottom, 1, 0f, true));
        drawer.prepare(items, cells, pills);
        RectF cap = new RectF();
        DockButtonDrawer.capShapeIn(cell, pills, DockButtonLook.PLATE_DP * DENSITY,
            ControlBarView.INNER_GAP_DP / 2f * DENSITY, 8f * DENSITY, cap);
        List<Float> lefts = new ArrayList<>();
        Canvas recorder = new Canvas(Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)) {
            @Override
            public void translate(float dx, float dy) {
                lefts.add(dx);
            }
        };
        drawer.draw(recorder, items, cells, pills, new DockButtonLook.State[DockAct.MODIFIERS.size()], true, true,
            new DockButtonArt(context.getResources(), Runnable::run, Runnable::run, () -> { }), -1);
        assertNotNull(drawer.legendLine(0));
        assertEquals("the legend starts on the cap", cap.left, lefts.get(0), 0.5f);
        assertTrue("and ends on it", lefts.get(0) + drawer.legendLine(0).getWidth() <= cap.right + 0.5f);
    }

    /**
     * Office emulator, 12-17: down a rail the end keys' caps, 8dp round, poked past their group's
     * capsule, round as half its width. A cap at a capsule's end is cut to it.
     */
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test
    public void downARailAnEndKeysCapKeepsInsideTheCapsulesRoundEnd() {
        Context context = ApplicationProvider.getApplicationContext();
        DockButtonDrawer drawer = drawer(context);
        List<DockItem> items = java.util.Arrays.asList(
            DockItem.button(DockButton.of(DockAct.key("esc")), 0, C),
            DockItem.button(DockButton.of(DockAct.key("tab")), 1, C));
        float wide = 68f * DENSITY;
        List<RectF> cells = java.util.Arrays.asList(new RectF(0f, 0f, wide, 40f * DENSITY),
            new RectF(0f, 40f * DENSITY, wide, 80f * DENSITY));
        List<RectF> pills = Collections.singletonList(new DockPlate(0f, 0f, wide, 80f * DENSITY, 1, 0f, true));
        drawer.prepare(items, cells, pills);
        Bitmap bitmap = Bitmap.createBitmap(Math.round(wide), Math.round(80f * DENSITY), Bitmap.Config.ARGB_8888);
        drawer.draw(new Canvas(bitmap), items, cells, pills, new DockButtonLook.State[DockAct.MODIFIERS.size()],
            true, true, new DockButtonArt(context.getResources(), Runnable::run, Runnable::run, () -> { }), -1);
        RectF capsule = new RectF();
        DockButtonDrawer.pillShape(pills.get(0), DockButtonLook.PLATE_DP * DENSITY, capsule);
        assertTrue("the cap is drawn", android.graphics.Color.alpha(bitmap.getPixel(
            Math.round(capsule.left + 10f * DENSITY), Math.round(20f * DENSITY))) > 0);
        // Inside the cap's 8dp corner, outside the capsule's 19dp end.
        assertEquals("nothing past the capsule's end", 0, android.graphics.Color.alpha(bitmap.getPixel(
            Math.round(capsule.left + 4f * DENSITY), Math.round(capsule.top + 6f * DENSITY))));
    }

    @Test
    public void aNerdFontCodePointInALabelIsDrawnThroughTheSpanPath() {
        Context context = ApplicationProvider.getApplicationContext();
        DockButtonDrawer drawer = drawer(context);
        DockButton button = DockButton.of(DockAct.text("x", false)).withLabel("");
        List<DockItem> items = Collections.singletonList(DockItem.button(button, 0, C));
        drawer.prepare(items, Collections.singletonList(new RectF(0f, 0f, 120f, 88f)), Collections.emptyList());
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
        drawer.prepare(items, cells, Collections.emptyList());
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
    public void theUpLegendIsDrawnFromTheCapsTop() {
        Context context = ApplicationProvider.getApplicationContext();
        DockButtonDrawer drawer = drawer(context);
        List<DockItem> items = Collections.singletonList(DockItem.button(
            DockButton.of(DockAct.key("esc")).withUp(DockAct.key("tab")), 0, C));
        RectF cell = new RectF(0f, 50f, 120f, 50f + 56f * DENSITY);
        List<RectF> cells = Collections.singletonList(cell);
        drawer.prepare(items, cells, Collections.emptyList());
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
        drawer.prepare(items, Collections.singletonList(new RectF(0f, 0f, cellWidth, 88f)), Collections.emptyList());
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

    /** An action beside Dock tools on one plate looks as they do; on a plate of its own it keeps its cap. */
    @Test
    public void anActionBesideToolsOnAPlateHasNoCap() {
        RectF cell = new RectF(80f, 0f, 160f, 88f);
        DockPlate plate = new DockPlate(0f, 0f, 240f, 88f, 1, 0f);
        List<RectF> pills = Collections.singletonList(plate);
        assertTrue("no tool on it", DockButtonDrawer.capped(DockButtonLook.Face.ACTION_ICON, cell, pills));
        plate.holdsTool = true;
        assertFalse("beside a tool", DockButtonDrawer.capped(DockButtonLook.Face.ACTION_ICON, cell, pills));
        assertTrue("a key is a cap anywhere", DockButtonDrawer.capped(DockButtonLook.Face.LEGEND, cell, pills));
        assertTrue("off the plate", DockButtonDrawer.capped(DockButtonLook.Face.ACTION_ICON,
            new RectF(260f, 0f, 340f, 88f), pills));
    }

    @Test
    public void aPlateKnowsWhetherAToolStandsOnIt() {
        DockButtonRows rows = DockButtonRows.NONE;
        for (boolean tool : new boolean[] {true, false}) {
            DockItem beside = DockItem.button(DockButton.of(DockAct.action(tool ? ControlBarToolOrder.id(ControlBarTool.SEARCH) : "overview.toggle")), C, C);
            DockRow row = new DockRow(Collections.singletonList(java.util.Arrays.asList(
                DockItem.button(DockButton.of(DockAct.action("pane.float")), 0, C), beside)),
                Collections.singletonList(DockTrim.of(
                    Collections.singletonList(new DockGroup(0, 0, 1, 2 * C)),
                    Collections.<DockDivider>emptyList())), DockRow.Show.ALWAYS, true, 1);
            List<RectF> pills = new ArrayList<>();
            rows.place(row, 0, 0f, 1000f, 0f, 88f, 0f, 0f, new ArrayList<>(), new ArrayList<>(), pills);
            assertEquals(tool, ((DockPlate) pills.get(0)).holdsTool);
        }
    }
}
