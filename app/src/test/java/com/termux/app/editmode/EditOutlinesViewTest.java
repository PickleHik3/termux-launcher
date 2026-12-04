package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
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
    public void chipStandsBelowTheBarAndCutoutByItsGap() {
        // 24dp-ish bar plus a cutout: 130 px of room leaves the chip at 130 + gap or lower.
        assertEquals(130f + 15f, EditOutlinesView.chipTop(60f, 130f, 15f), 0f);
        assertEquals(60f, EditOutlinesView.chipTop(60f, 10f, 15f), 0f);
        for (int n = 0; n < 300; n += 7) {
            assertTrue(EditOutlinesView.chipTop(60f, n, 15f) >= n + 15f);
        }
    }
}
