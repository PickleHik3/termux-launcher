package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Where a Home or window label stands against its outline. */
public class EditOutlinesViewTest {

    @Test
    public void labelStandsAboveTheTopEdgeWhenThereIsRoom() {
        // Height scales with font: the label clears the edge at any height.
        assertEquals(100f - 10f - 30f, EditOutlinesView.insideLabelTop(100f, 30f, 10f, 60f), 0f);
        assertEquals(100f - 10f - 39f, EditOutlinesView.insideLabelTop(100f, 39f, 10f, 40f), 0f);
    }

    @Test
    public void labelRidesTheEdgeWhereTheBarsLeaveNoRoomAbove() {
        assertEquals(50f - 15f, EditOutlinesView.insideLabelTop(50f, 30f, 10f, 60f), 0f);
    }

    @Test
    public void statusLabelClearsTopInsetAtLargeFontScale() {
        // Label 30px tall, strip top 100 under a 60px inset: upper half (15px) fits, rides the edge.
        assertEquals(85f, EditOutlinesView.statusLabelTop(100f, 160f, 30f, 10f, 60f), 0f);
        // Large font: 60px tall label, inset 90 leaves 10px above the strip: fully inside, never above.
        float top = EditOutlinesView.statusLabelTop(100f, 190f, 60f, 10f, 90f);
        assertTrue(top >= 100f);
        assertTrue(top + 60f <= 190f);
        // A strip shorter than the label still never starts the label above it.
        assertEquals(100f, EditOutlinesView.statusLabelTop(100f, 120f, 60f, 10f, 90f), 0f);
        for (int h = 10; h < 120; h += 5) {
            float t = EditOutlinesView.statusLabelTop(100f, 160f, h, 10f, 90f);
            assertTrue(t >= 90f && (t == 100f - h / 2f || t >= 100f));
        }
    }

    @Test
    public void chipStandsBelowTheBarAndCutoutByItsGap() {
        // 24dp-ish bar plus a cutout: 130 px of room leaves the chip at 130 + gap or lower.
        assertEquals(130f + 15f, EditOutlinesView.chipTop(60f, 130f, 15f), 0f);
        assertEquals(60f, EditOutlinesView.chipTop(60f, 10f, 15f), 0f);
        for (int n = 0; n < 300; n += 7) {
            assertTrue(EditOutlinesView.chipTop(60f, n, 15f) >= n + 15f);
        }
    }
    @Test
    public void twoLabelsOnOnePlaceStandSideBySideOnTheFirstsLine() {
        // Two "Terminal" tags about 9dp apart, as two overlapping windows on Home gave them.
        float[] boxes = {40f, 300f, 140f, 330f, 40f, 309f, 140f, 339f};
        assertTrue(EditOutlinesView.placeApart(boxes, 0, 1080f, 6f));
        assertTrue(EditOutlinesView.placeApart(boxes, 1, 1080f, 6f));
        assertEquals(146f, boxes[4], 0f);
        assertEquals(300f, boxes[5], 0f);
        assertEquals(246f, boxes[6], 0f);
        assertEquals(330f, boxes[7], 0f);
        assertApart(boxes, 2);
    }

    @Test
    public void aLabelWithNoRoomBesideIsLeftOut() {
        float[] boxes = {900f, 300f, 1000f, 330f, 910f, 305f, 1010f, 335f};
        assertTrue(EditOutlinesView.placeApart(boxes, 0, 1080f, 6f));
        assertFalse(EditOutlinesView.placeApart(boxes, 1, 1080f, 6f));
        assertTrue(Float.isNaN(boxes[4]));
    }

    @Test
    public void manyLabelsOnOnePlaceNeverDrawOverEachOther() {
        int n = 12;
        float[] boxes = new float[4 * n];
        for (int i = 0; i < n; i++) {
            boxes[4 * i] = 40f + i;
            boxes[4 * i + 1] = 300f + 3f * i;
            boxes[4 * i + 2] = 140f + i;
            boxes[4 * i + 3] = 330f + 3f * i;
            boolean placed = EditOutlinesView.placeApart(boxes, i, 1080f, 6f);
            if (placed) assertTrue(boxes[4 * i + 2] <= 1080f);
        }
        assertApart(boxes, n);
    }

    @Test
    public void labelsApartStayWhereTheyAre() {
        float[] boxes = {40f, 300f, 140f, 330f, 40f, 400f, 140f, 430f};
        assertTrue(EditOutlinesView.placeApart(boxes, 1, 1080f, 6f));
        assertEquals(40f, boxes[4], 0f);
        assertEquals(400f, boxes[5], 0f);
    }

    private static void assertApart(float[] boxes, int count) {
        for (int i = 0; i < count; i++) {
            for (int j = 0; j < i; j++) {
                if (Float.isNaN(boxes[4 * i]) || Float.isNaN(boxes[4 * j])) continue;
                boolean overlap = boxes[4 * i] < boxes[4 * j + 2] && boxes[4 * j] < boxes[4 * i + 2]
                    && boxes[4 * i + 1] < boxes[4 * j + 3] && boxes[4 * j + 1] < boxes[4 * i + 3];
                assertFalse("labels " + j + " and " + i + " overlap", overlap);
            }
        }
    }

    @Test
    public void chipStandsAtItsRestingPlaceWithNoWidgetUnderIt() {
        float[] none = new float[0];
        assertEquals(1000f - 100f, EditOutlinesView.chipLeft(100f, 26f, 60f, 1000f, none, 0, 6f, 0f), 0f);
        // A widget below the chip's line is no hindrance.
        float[] below = {800f, 200f, 1000f, 400f};
        assertEquals(900f, EditOutlinesView.chipLeft(100f, 26f, 60f, 1000f, below, 1, 6f, 0f), 0f);
    }

    @Test
    public void chipStandsLeftOfATopRightWidget() {
        float[] widget = {700f, 40f, 1000f, 300f};
        float left = EditOutlinesView.chipLeft(100f, 26f, 60f, 1000f, widget, 1, 6f, 0f);
        assertEquals(700f - 6f - 100f, left, 0f);
    }

    @Test
    public void chipClearsTwoWidgetsInARow() {
        float[] widgets = {800f, 40f, 1000f, 300f, 500f, 40f, 790f, 300f};
        float left = EditOutlinesView.chipLeft(100f, 26f, 60f, 1000f, widgets, 2, 6f, 0f);
        assertEquals(500f - 6f - 100f, left, 0f);
    }

    @Test
    public void chipKeepsItsPlaceWhenNoFreeSpotLies() {
        float[] wall = {0f, 40f, 1000f, 300f};
        assertEquals(900f, EditOutlinesView.chipLeft(100f, 26f, 60f, 1000f, wall, 1, 6f, 0f), 0f);
    }

    @Test
    public void aOneWordTagIsNeverCutWhereItFitsTheView() {
        assertEquals(500f, EditOutlinesView.labelRoom(20f, "Dock", 500f), 0f);
        assertEquals(20f, EditOutlinesView.labelRoom(20f, "Home layout", 500f), 0f);
        assertEquals(Float.MAX_VALUE, EditOutlinesView.labelRoom(20f, "Dock", 0f), 0f);
    }

    @Test
    public void aTagStaysInsideTheViewsRightEdge() {
        assertEquals(1000f - 6f - 50f, EditOutlinesView.labelLeft(990f, 50f, 1000f, 6f), 0f);
        assertEquals(100f, EditOutlinesView.labelLeft(100f, 50f, 1000f, 6f), 0f);
        assertEquals(0f, EditOutlinesView.labelLeft(-5f, 50f, 1000f, 6f), 0f);
    }

    @Test
    public void theChipStandsLeftOfARail() {
        float[] rail = {940f, 0f, 1000f, 600f};
        assertEquals(940f - 6f - 100f, EditOutlinesView.chipLeft(100f, 26f, 60f, 990f, rail, 1, 6f, 0f), 0f);
    }
}
