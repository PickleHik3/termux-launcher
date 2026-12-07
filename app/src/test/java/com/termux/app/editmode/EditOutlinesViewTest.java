package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** How the outlines view sizes and cuts its labels; where they stand is EditOutlinesTest's. */
public class EditOutlinesViewTest {

    @Test
    public void aPillHoldsItsTextOnOneLineAtAnyFontScale() {
        // 10sp at 1x and at 2x font scale, density 2.625: the pill grows with the text.
        assertEquals(30f + 2f * 2f * 2.625f, EditOutlinesView.pillHeight(30f, false, 2.625f), 0.001f);
        assertEquals(60f + 2f * 2f * 2.625f, EditOutlinesView.pillHeight(60f, false, 2.625f), 0.001f);
    }

    @Test
    public void theChipIsNeverShorterThanItsRestingHeightNorItsText() {
        assertEquals(26f * 2.625f, EditOutlinesView.pillHeight(30f, true, 2.625f), 0.001f);
        // Large font: 80px of text outgrows the 68px chip, which grows rather than clip it.
        assertEquals(80f + 4f * 2.625f, EditOutlinesView.pillHeight(80f, true, 2.625f), 0.001f);
    }

    @Test
    public void aOneWordTagIsNeverCutWhereItFitsTheView() {
        assertEquals(500f, EditOutlinesView.labelRoom(20f, "Dock", 500f), 0f);
        assertEquals(20f, EditOutlinesView.labelRoom(20f, "Home layout", 500f), 0f);
        assertEquals(Float.MAX_VALUE, EditOutlinesView.labelRoom(20f, "Dock", 0f), 0f);
    }

    @Test
    public void longWindowNameFitsInsideNarrowPane() {
        // A pane's one-word name is cut to the pane's room even where the view has more; at a
        // larger font scale the room is smaller still and the cut is shorter.
        assertEquals(60f, EditOutlinesView.labelRoom(60f, "supercalifragilistic", 900f, true), 0f);
        assertEquals(30f, EditOutlinesView.labelRoom(30f, "supercalifragilistic", 900f, true), 0f);
        assertEquals(900f, EditOutlinesView.labelRoom(60f, "supercalifragilistic", 900f, false), 0f);
    }
}
