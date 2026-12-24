package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;

import com.termux.app.tiling.PaneKind;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.Map;

/** Home's pages pill draws the Assistant's sparkle as the AI page's pip, in the pill's own pip cell. */
@RunWith(RobolectricTestRunner.class)
public class AiPipSparkleTest {

    private static final float DENSITY = 2f;

    /** Counts its draws and remembers where it was drawn. */
    private static final class Spark extends Drawable {
        int draws;
        int left;
        int right;

        @Override public void draw(@NonNull Canvas canvas) {
            draws++;
            left = getBounds().left;
            right = getBounds().right;
        }
        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter filter) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    @Test
    public void theAiPipDrawsTheAssistantSparkleInTheOrdinaryCell() {
        Spark spark = new Spark();
        Map<PaneKind, Drawable> icons = new EnumMap<>(PaneKind.class);
        icons.put(PaneKind.ASSISTANT, spark);
        BarDrawKit kit = new BarDrawKit(DENSITY);
        ToolDrawer tools = new ToolDrawer(kit, new EnumMap<>(ControlBarTool.class), new ArrayList<>(),
            new ArrayList<>(), new ArrayList<>());
        PillThumb thumb = new PillThumb();
        thumb.snap(1);
        MarkDrawer drawer = new MarkDrawer(kit, icons, tools, thumb);
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.home(2, 0, true, false), false);
        float cell = drawer.segmentCellPx(rows.homePageMarks());
        float gap = DENSITY * ControlBarView.MARK_GAP_DP;
        MarkStrip strip = new MarkStrip(rows.marks.size(), cell, gap, 1000f);

        drawer.drawMarks(new Canvas(), rows, strip, 0f, 1000f, 0f, 0f, 36f * DENSITY, false, 0L, true, 1f);

        assertEquals("the sparkle is drawn once", 1, spark.draws);
        assertEquals("centred in the first, ordinary cell", cell / 2f, (spark.left + spark.right) / 2f, 1f);
    }

    @Test
    public void theSparkleStaysInsideTheThumbInACompressedCell() {
        BarDrawKit kit = new BarDrawKit(DENSITY);
        ToolDrawer tools = new ToolDrawer(kit, new EnumMap<>(ControlBarTool.class), new ArrayList<>(),
            new ArrayList<>(), new ArrayList<>());
        PagePill pill = new PagePill(kit, tools);
        float height = PageSegments.heightPx(36f * DENSITY, DENSITY);
        for (float cellDp = 8f; cellDp <= 40f; cellDp += 1f) {
            float cell = cellDp * DENSITY;
            float[] fill = new float[4];
            PageSegments.litFill(0f, cell, 0f, height, DENSITY, fill);
            float size = pill.iconPx(cell, height, DENSITY);
            assertTrue("cell " + cellDp, size <= fill[2] - fill[0] + 0.001f);
            assertTrue("cell " + cellDp, size <= fill[3] - fill[1] + 0.001f);
        }
    }
}
