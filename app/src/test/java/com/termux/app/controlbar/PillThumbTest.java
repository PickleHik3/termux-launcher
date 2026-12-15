package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The pages pill's accent thumb (#485): one shape that travels between pips, or cross-fades. */
public class PillThumbTest {

    @Test
    public void firstPlacementSnaps() {
        PillThumb thumb = new PillThumb();
        assertFalse(thumb.retarget(1, 0L, false, PillThumb.TRAVEL_MS));
        assertFalse(thumb.movingAt(0L));
        assertEquals(1f, thumb.slotAt(0L), 0f);
        assertEquals(1f, thumb.arrivingAlphaAt(0L), 0f);
        assertEquals(0f, thumb.leavingAlphaAt(0L), 0f);
    }

    @Test
    public void travelsOnTheEmphasizedCurveIn200Ms() {
        PillThumb thumb = new PillThumb();
        thumb.snap(1);
        assertTrue(thumb.retarget(2, 1000L, false, PillThumb.TRAVEL_MS));
        assertEquals(200L, PillThumb.TRAVEL_MS);
        assertEquals(1f, thumb.slotAt(1000L), 0f);
        assertTrue(thumb.movingAt(1100L));
        assertEquals(1f + CubicCurve.EMPHASIZED.at(0.5f), thumb.slotAt(1100L), 1e-5f);
        assertFalse(thumb.movingAt(1200L));
        assertEquals(2f, thumb.slotAt(1200L), 0f);
        // One shape: no second thumb while it travels.
        assertEquals(0f, thumb.leavingAlphaAt(1100L), 0f);
        assertEquals(1f, thumb.arrivingAlphaAt(1100L), 0f);
    }

    @Test
    public void nothingMovesAtRest() {
        PillThumb thumb = new PillThumb();
        thumb.snap(0);
        assertFalse(thumb.retarget(0, 50L, false, PillThumb.TRAVEL_MS));
        assertFalse(thumb.movingAt(50L));
        thumb.retarget(1, 100L, false, PillThumb.TRAVEL_MS);
        assertFalse(thumb.movingAt(100L + PillThumb.TRAVEL_MS));
    }

    @Test
    public void retargetMidFlightStartsFromWhereItStands() {
        PillThumb thumb = new PillThumb();
        thumb.snap(0);
        thumb.retarget(2, 0L, false, PillThumb.TRAVEL_MS);
        float mid = thumb.slotAt(100L);
        thumb.retarget(1, 100L, false, PillThumb.TRAVEL_MS);
        assertEquals(mid, thumb.slotAt(100L), 1e-5f);
        assertEquals(1f, thumb.slotAt(300L), 0f);
    }

    @Test
    public void fadeCrossFadesInPlace() {
        PillThumb thumb = new PillThumb();
        thumb.snap(0);
        assertTrue(thumb.retarget(2, 0L, true, PillThumb.FADE_MS));
        // No travel: the arriving thumb stands on its pip, the leaving one on the old.
        assertEquals(2f, thumb.slotAt(50L), 0f);
        assertEquals(0f, thumb.leavingSlot(), 0f);
        assertEquals(0.5f, thumb.arrivingAlphaAt(50L), 1e-5f);
        assertEquals(0.5f, thumb.leavingAlphaAt(50L), 1e-5f);
        assertEquals(0.5f, thumb.coverAt(0, 50L), 1e-5f);
        assertEquals(0f, thumb.coverAt(1, 50L), 1e-5f);
        assertEquals(0.5f, thumb.coverAt(2, 50L), 1e-5f);
        assertFalse(thumb.movingAt(100L));
        assertEquals(0f, thumb.leavingAlphaAt(100L), 0f);
        assertEquals(1f, thumb.coverAt(2, 100L), 0f);
    }

    @Test
    public void coverFollowsTheTravellingThumb() {
        PillThumb thumb = new PillThumb();
        thumb.snap(0);
        assertEquals(1f, thumb.coverAt(0, 0L), 0f);
        assertEquals(0f, thumb.coverAt(1, 0L), 0f);
        thumb.retarget(1, 0L, false, PillThumb.TRAVEL_MS);
        float slot = thumb.slotAt(60L);
        assertEquals(1f - slot, thumb.coverAt(0, 60L), 1e-5f);
        assertEquals(slot, thumb.coverAt(1, 60L), 1e-5f);
        assertEquals(0f, thumb.coverAt(2, 60L), 0f);
    }

    @Test
    public void noLitPipDrawsNoThumb() {
        PillThumb thumb = new PillThumb();
        thumb.snap(-1);
        assertEquals(0f, thumb.arrivingAlphaAt(0L), 0f);
        assertEquals(0f, thumb.coverAt(0, 0L), 0f);
        // Lighting one from none snaps: there is nowhere to travel from.
        assertFalse(thumb.retarget(1, 0L, false, PillThumb.TRAVEL_MS));
        assertEquals(1f, thumb.arrivingAlphaAt(0L), 0f);
    }

    @Test
    public void zeroDurationLandsAtOnce() {
        PillThumb thumb = new PillThumb();
        thumb.snap(0);
        assertFalse(thumb.retarget(1, 0L, false, 0L));
        assertEquals(1f, thumb.slotAt(0L), 0f);
    }

    @Test
    public void fadesWithAnimationOffOrReducedMotion() {
        assertFalse(PillThumb.fades(false, false));
        assertTrue(PillThumb.fades(true, false));
        assertTrue(PillThumb.fades(false, true));
    }

    @Test
    public void durationFollowsAnimationSpeedOrIsTheShortFade() {
        assertEquals(200L, PillThumb.durationMs(false, 1f));
        assertEquals(300L, PillThumb.durationMs(false, 1.5f));
        assertEquals(134L, PillThumb.durationMs(false, 0.67f));
        assertEquals(PillThumb.FADE_MS, PillThumb.durationMs(true, 1.5f));
    }

    @Test
    public void edgesSlideBetweenCells() {
        // Cells 20 wide, 4 apart: starts 0, 24, 48.
        MarkStrip strip = new MarkStrip(3, 20f, 4f, 1000f);
        float[] out = new float[2];
        PillThumb.edges(strip, 1f, out);
        assertEquals(24f, out[0], 1e-5f);
        assertEquals(44f, out[1], 1e-5f);
        PillThumb.edges(strip, 1.5f, out);
        assertEquals(36f, out[0], 1e-5f);
        assertEquals(56f, out[1], 1e-5f);
        // Held inside the strip.
        PillThumb.edges(strip, 5f, out);
        assertEquals(48f, out[0], 1e-5f);
        PillThumb.edges(strip, -1f, out);
        assertEquals(0f, out[0], 1e-5f);
    }

    @Test
    public void inkOnAccentContrasts() {
        // A light accent (the board's #9bd4fa) takes a dark ink of its own hue; a dark one white.
        int dark = PillThumb.inkOnAccent(0xFF9BD4FA);
        assertTrue(luma(dark) < 0.2);
        assertEquals(0xFF, dark >>> 24);
        assertTrue(((dark & 0xFF) > ((dark >> 16) & 0xFF)));
        assertEquals(0xFFFFFFFF, PillThumb.inkOnAccent(0xFF1A3A5C));
    }

    @Test
    public void blendMixesInk() {
        assertEquals(0xFF000000, PillThumb.blend(0xFF000000, 0xFFFFFFFF, 0f));
        assertEquals(0xFFFFFFFF, PillThumb.blend(0xFF000000, 0xFFFFFFFF, 1f));
        int half = PillThumb.blend(0x00000000, 0xFFFFFFFF, 0.5f);
        for (int shift = 0; shift < 32; shift += 8) assertEquals(128, (half >>> shift) & 0xFF, 1);
    }

    private static double luma(int color) {
        return (0.299 * ((color >> 16) & 0xFF) + 0.587 * ((color >> 8) & 0xFF) + 0.114 * (color & 0xFF)) / 255d;
    }
}
