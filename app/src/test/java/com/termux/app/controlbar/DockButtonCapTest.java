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
        List<DockItem> items = Collections.singletonList(DockItem.button(DockButton.of(DockAct.key("home")), 0, 2, 0));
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
            new DockButtonLook.State[DockAct.MODIFIERS.size()], true,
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
        List<DockItem> items = Collections.singletonList(DockItem.button(button, 0, 1, 0));
        drawer.prepare(items, Collections.singletonList(new RectF(0f, 0f, 120f, 88f)));
        CharSequence drawn = drawer.legendText(0);
        assertNotNull(drawn);
        CharSequence expected = NerdFontSpans.span(context, "");
        assertEquals(expected instanceof Spanned, drawn instanceof Spanned);
        assertEquals("", drawn.toString());
    }
}
