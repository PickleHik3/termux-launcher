package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The capsule material's numbers, held to the spec's ranges (control bar refinement, "Capsules"). */
public class CapsuleLookTest {

    @Test public void theBorderIsAFineLineAtAboutAFifthOfTheInk() {
        assertTrue(CapsuleLook.BORDER_DP >= 0.5f && CapsuleLook.BORDER_DP <= 0.8f);
        assertEquals(51, CapsuleLook.borderAlpha());
    }

    @Test public void theTintIsAboutHalfAndWithinTheRange() {
        float tint = CapsuleLook.TINT_ALPHA / 255f;
        assertTrue(tint >= 0.45f && tint <= 0.60f);
        assertEquals(Math.round(255f * 0.52f), CapsuleLook.TINT_ALPHA);
    }

    @Test public void theReadingPillAndTheBackingsFloorWearTheTint() {
        assertEquals(CapsuleLook.TINT_ALPHA, ReadingPill.BACKING_ALPHA);
        assertEquals(CapsuleLook.TINT_ALPHA, ReadingPill.backingColor(0xFFE6E1E5) >>> 24);
    }

    @Test public void theSheenIsFiveAndFourPercentOfWhite() {
        assertEquals(13, CapsuleLook.sheenAlpha(CapsuleLook.Role.PLACE, true));
        assertEquals(13, CapsuleLook.sheenAlpha(CapsuleLook.Role.TOOLS, true));
        assertEquals(10, CapsuleLook.sheenAlpha(CapsuleLook.Role.STATUS, true));
    }

    @Test public void noSheenWhenItIsDropped() {
        for (CapsuleLook.Role role : CapsuleLook.Role.values()) {
            assertEquals(0, CapsuleLook.sheenAlpha(role, false));
        }
    }

    @Test public void batterySaverAndHighContrastDropTheSheenOnly() {
        assertTrue(CapsuleLook.sheenWanted(false, false, false));
        assertFalse(CapsuleLook.sheenWanted(true, false, false));
        assertFalse(CapsuleLook.sheenWanted(false, true, false));
        assertFalse(CapsuleLook.sheenWanted(false, false, true));
        assertFalse(CapsuleLook.sheenWanted(true, true, true));
    }

    @Test public void theSheenBandIsShortAndNeverPastTheCapsulesMiddle() {
        assertEquals(12f * 2f, CapsuleLook.sheenBandPx(96f, 2f), 0.001f);
        assertEquals(10f, CapsuleLook.sheenBandPx(20f, 2f), 0.001f);
        assertEquals(0f, CapsuleLook.sheenBandPx(0f, 2f), 0.001f);
    }

    @Test public void theTypeIsInTheSpecsRanges() {
        assertTrue(BarType.LABEL_SP >= 15f && BarType.LABEL_SP <= 16f);
        assertEquals(600, BarType.LABEL_WEIGHT);
        assertTrue(BarType.READING_SP >= 14f && BarType.READING_SP <= 15f);
        assertEquals(500, BarType.READING_WEIGHT);
        assertTrue(BarType.SEGMENT_SP >= 12f && BarType.SEGMENT_SP <= 13f);
        assertTrue(BarType.SEGMENT_WEIGHT >= 500 && BarType.SEGMENT_WEIGHT <= 600);
        assertEquals(12.5f * 1.3f * 3f, BarType.px(BarType.SEGMENT_SP, 1.3f, 3f), 0.001f);
    }
}
