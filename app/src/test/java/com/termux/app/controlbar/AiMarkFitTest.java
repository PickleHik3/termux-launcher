package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.RectF;
import android.os.Build;

import com.termux.app.assistant.face.FaceMark;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The AI page's mark stands wholly inside the thumb's fill, and the thumb slides cell to cell around it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class AiMarkFitTest {

    private static final float DELTA = 0.001f;
    private static final float[] DENSITIES = {2f, 2.625f, 2.75f};

    private static MarkStrip strip(float density, int pages) {
        float number = PageSegments.cellPx(0f, density);
        float first = PageSegments.markCellPx(MarkDrawer.AI_MARK_W_DP * density, density);
        return new MarkStrip(pages + 1, number, 2f * density, 2000f, first);
    }

    @Test
    public void theMarkLiesInsideTheThumbFillWhenTheAiPipIsSelected() {
        for (float d : DENSITIES) {
            MarkStrip strip = strip(d, 3);
            float height = PageSegments.heightPx(40f * d, d);
            float top = PageSegments.top(20f * d, height);
            float[] fill = new float[4];
            PageSegments.litFill(strip.cellStart(0), strip.cellEnd(0), top, height, d, fill);
            RectF cell = new RectF(strip.cellStart(0), top, strip.cellEnd(0), top + height);
            RectF mark = new RectF();
            float room = cell.width() - 2f * PageSegments.TRACK_PAD_DP * d;
            AiBarMark.place(cell, Math.min(MarkDrawer.AI_MARK_W_DP * d, room), MarkDrawer.AI_MARK_H_DP * d, mark);
            assertTrue("left at " + d, mark.left >= fill[0] - DELTA);
            assertTrue("right at " + d, mark.right <= fill[2] + DELTA);
            assertTrue("top at " + d, mark.top >= fill[1] - DELTA);
            assertTrue("bottom at " + d, mark.bottom <= fill[3] + DELTA);
            // The full 26 x 20 dp, and centred in its cell.
            assertEquals(MarkDrawer.AI_MARK_W_DP * d, mark.width(), DELTA);
            assertEquals(cell.centerX(), mark.centerX(), DELTA);
            assertEquals(cell.centerY(), mark.centerY(), DELTA);
        }
    }

    @Test
    public void theThumbGrowsAroundTheMarkAndSlidesSmoothlyToTheNextCell() {
        float d = 2.75f;
        MarkStrip strip = strip(d, 2);
        assertTrue(strip.cellWidth() < strip.cellEnd(0) - strip.cellStart(0));
        float[] edges = new float[2];
        float lastStart = -1f;
        float lastEnd = -1f;
        for (float slot = 0f; slot <= 2f; slot += 0.125f) {
            PillThumb.edges(strip, slot, edges);
            assertTrue(edges[0] >= lastStart && edges[1] >= lastEnd);
            lastStart = edges[0];
            lastEnd = edges[1];
        }
        PillThumb.edges(strip, 0.5f, edges);
        assertEquals((strip.cellStart(0) + strip.cellStart(1)) / 2f, edges[0], DELTA);
        assertEquals((strip.cellEnd(0) + strip.cellEnd(1)) / 2f, edges[1], DELTA);
    }

    @Test
    public void aWiderFirstCellKeepsHitTestingAndNarrowingConsistent() {
        MarkStrip strip = new MarkStrip(3, 30f, 2f, 1000f, 50f);
        assertEquals(0f, strip.cellStart(0), DELTA);
        assertEquals(50f, strip.cellEnd(0), DELTA);
        assertEquals(52f, strip.cellStart(1), DELTA);
        assertEquals(82f, strip.cellEnd(1), DELTA);
        assertEquals(114f, strip.packedLength(), DELTA);
        assertEquals(0, strip.indexAt(50.5f));
        assertEquals(1, strip.indexAt(51.5f));
        assertEquals(2, strip.indexAt(90f));
        MarkStrip tight = new MarkStrip(3, 30f, 2f, 57f, 50f);
        assertEquals(57f, tight.packedLength(), DELTA);
    }

    @Test
    public void everyDrawnDotLiesInsideTheThumbStadiumAndTheReadyFaceKeepsItsEyesAndMouth() {
        for (float d : DENSITIES) {
            MarkStrip strip = strip(d, 3);
            float height = PageSegments.heightPx(40f * d, d);
            float top = PageSegments.top(20f * d, height);
            RectF cell = new RectF(strip.cellStart(0), top, strip.cellEnd(0), top + height);
            float room = cell.width() - 2f * PageSegments.TRACK_PAD_DP * d;
            RectF mark = new RectF();
            AiBarMark.place(cell, Math.min(MarkDrawer.AI_MARK_W_DP * d, room), MarkDrawer.AI_MARK_H_DP * d, mark);
            RectF stadium = new RectF();
            AiBarMark.thumbOutline(cell, d, new float[4], stadium);
            float dot = Math.min(mark.width() / FaceMark.widthFor(1f), mark.height() / FaceMark.heightFor(1f));
            float pitch = dot * 1.3f;
            float r = dot / 2f;
            float x0 = mark.centerX() - FaceMark.widthFor(dot) / 2f + r;
            float y0 = mark.centerY() - FaceMark.heightFor(dot) / 2f + r;
            int drawn = 0;
            for (int row = 0; row < FaceMark.ROWS; row++) {
                for (int col = 0; col < FaceMark.COLS; col++) {
                    boolean inside = FaceMark.insideStadium(x0 + col * pitch, y0 + row * pitch, r, stadium);
                    if (inside) drawn++;
                    if (FaceMark.READY[row * FaceMark.COLS + col] > 0f) {
                        assertTrue("lit dot " + col + "," + row + " drawn at " + d, inside);
                    }
                }
            }
            assertTrue("the corners drop, the rest stay at " + d,
                drawn < FaceMark.COLS * FaceMark.ROWS && drawn > FaceMark.COLS * FaceMark.ROWS - 8);
            assertTrue("dots stay 2 dp or wider at " + d, dot >= 2f * d);
        }
    }
}
