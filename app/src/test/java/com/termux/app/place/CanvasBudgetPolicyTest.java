package com.termux.app.place;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/**
 * What the canvas is held to, at a 180dpi and a 260dpi screen and at the 1300×600 landscape one.
 */
public class CanvasBudgetPolicyTest {

    /** 180dpi. */
    private static final float D180 = 1.125f;
    /** 260dpi, the denser of the two screens. */
    private static final float D260 = 1.625f;

    /** The measured landscape screen. */
    private static final int LANDSCAPE_HEIGHT_180 = 600;

    private static int px(float dp, float density) {
        return Math.round(dp * density);
    }

    /** Every band at its shipped dp, so a wrong term cannot cancel out against a round number. */
    @Test
    public void portraitIsHeldToTheFlatSliceItHasAlwaysBeenHeldTo() {
        // Unchanged, to the pixel, at every screen height: this is the number the accessory
        // stack's ceiling has always reserved, and nothing in portrait is allowed to move.
        for (int height : new int[] {800, 1600, 1920, 2400, 3200}) {
            assertEquals("portrait " + height + " @180",
                px(72f, D180), CanvasBudgetPolicy.canvasFloorPx(height, PlaceOrientation.PORTRAIT, D180));
            assertEquals("portrait " + height + " @260",
                px(72f, D260), CanvasBudgetPolicy.canvasFloorPx(height, PlaceOrientation.PORTRAIT, D260));
        }
    }

    @Test
    public void landscapeIsHeldToAShareOfWhatTheScreenActuallyHas() {
        // 35% of the measured screen, which is more than twice what it was left with.
        assertEquals(210, CanvasBudgetPolicy.canvasFloorPx(
            LANDSCAPE_HEIGHT_180, PlaceOrientation.LANDSCAPE, D180));
        // A 1080px landscape screen at 260dpi wants 378px of that share, which is past the point
        // where more terminal stops being what the screen is short of: it is held at 200dp.
        assertEquals(px(200f, D260), CanvasBudgetPolicy.canvasFloorPx(
            1080, PlaceOrientation.LANDSCAPE, D260));
        assertEquals(Math.round(500 * 0.35f), CanvasBudgetPolicy.canvasFloorPx(
            500, PlaceOrientation.LANDSCAPE, D180));
        // Never below the flat slice portrait keeps, and never past the point where the screen has
        // stopped being short of terminal.
        assertEquals(px(72f, D180), CanvasBudgetPolicy.canvasFloorPx(
            180, PlaceOrientation.LANDSCAPE, D180));
        assertEquals(px(200f, D260), CanvasBudgetPolicy.canvasFloorPx(
            4000, PlaceOrientation.LANDSCAPE, D260));
        // And never more than there is.
        assertEquals(40, CanvasBudgetPolicy.canvasFloorPx(40, PlaceOrientation.LANDSCAPE, D260));
        assertEquals(0, CanvasBudgetPolicy.canvasFloorPx(0, PlaceOrientation.PORTRAIT, D180));
    }
}
