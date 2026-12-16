package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.ControlBarMorph.State;
import com.termux.app.controlbar.ControlBarPlacement.Place;

import org.junit.Test;

/** The bar's state morph: one owner of its outline at rest and between states. */
public class ControlBarMorphTest {

    private static final float EPS = 1e-3f;
    private static final float DENSITY = 2.75f;
    private static final float PALETTE_DP = 230f;

    @Test
    public void everyRowFormAndPlaceIsAState() {
        assertEquals(State.HOME, State.of(ControlBarForm.TWO_ROWS, Place.HOME, false));
        assertEquals(State.WORKSPACE, State.of(ControlBarForm.TWO_ROWS, Place.WORKSPACE, false));
        assertEquals(State.KEYBOARD_UP, State.of(ControlBarForm.ONE_ROW, Place.HOME, false));
        assertEquals(State.KEYBOARD_UP, State.of(ControlBarForm.ONE_ROW, Place.WORKSPACE, false));
        assertEquals(State.PALETTE_OPEN, State.of(ControlBarForm.ONE_ROW, Place.WORKSPACE, true));
        assertEquals(State.PALETTE_OPEN, State.of(ControlBarForm.TWO_ROWS, Place.HOME, true));
    }

    @Test
    public void theRailDoesNotMorph() {
        assertNull(State.of(ControlBarForm.RAIL, Place.HOME, false));
        assertNull(State.of(ControlBarForm.RAIL, Place.WORKSPACE, true));
    }

    /** Parity: the room every state keeps is Placement's thickness for its form and place. */
    @Test
    public void theRoomIsPlacementsThicknessInEveryState() {
        for (Place place : Place.values()) {
            for (boolean az : new boolean[] {false, true}) {
                for (State state : State.values()) {
                    assertEquals(state + " " + place + " az=" + az,
                        ControlBarPlacement.thicknessDp(state.form(), place, az),
                        ControlBarMorph.roomDp(state, place, az), 0f);
                }
            }
        }
        assertEquals(108f, ControlBarMorph.roomDp(State.HOME, Place.HOME, false), 0f);
        assertEquals(104f, ControlBarMorph.roomDp(State.WORKSPACE, Place.WORKSPACE, false), 0f);
        assertEquals(52f, ControlBarMorph.roomDp(State.KEYBOARD_UP, Place.WORKSPACE, false), 0f);
    }

    @Test
    public void thePaletteKeepsTheOneRowsRoomAndGrowsTheOutlineAboveIt() {
        assertEquals(ControlBarPlacement.ONE_ROW_DP,
            ControlBarMorph.roomDp(State.PALETTE_OPEN, Place.WORKSPACE, false), 0f);
        assertEquals(ControlBarPlacement.ONE_ROW_DP + PALETTE_DP,
            ControlBarMorph.heightDp(State.PALETTE_OPEN, Place.WORKSPACE, false, PALETTE_DP), 0f);
        // Without the palette the outline is the room.
        for (State state : new State[] {State.HOME, State.WORKSPACE, State.KEYBOARD_UP}) {
            assertEquals(ControlBarMorph.roomDp(state, Place.HOME, false),
                ControlBarMorph.heightDp(state, Place.HOME, false, PALETTE_DP), 0f);
        }
    }

    /**
     * Parity: the Workspaces end on the room the layout reads for the bar's form, and with the
     * palette open (the one row) that is the keyboard-up room, whatever the palette's height.
     */
    @Test
    public void thePaletteOpenKeepsTheKeyboardUpRoomForTheWorkspaces() {
        for (Place place : Place.values()) {
            State open = State.of(ControlBarForm.ONE_ROW, place, true);
            State typing = State.of(ControlBarForm.ONE_ROW, place, false);
            // The layout reads the room of the form's state without the palette.
            State laidOut = State.of(open.form(), place, false);
            assertEquals(typing, laidOut);
            int room = Math.round(ControlBarMorph.roomDp(laidOut, place, false) * DENSITY);
            int keyboardUp = Math.round(ControlBarMorph.roomDp(State.KEYBOARD_UP, place, false) * DENSITY);
            assertEquals(keyboardUp, room);
            // And the outline the bar draws reaches above that room by the palette alone.
            float outline = ControlBarMorph.heightDp(open, place, false, PALETTE_DP);
            assertEquals(ControlBarMorph.roomDp(State.KEYBOARD_UP, place, false) + PALETTE_DP, outline, 0f);
        }
    }

    @Test
    public void theCurveRunsFromZeroToOneAndNeverBack() {
        assertEquals(0f, ControlBarMorph.ease(0f), 0f);
        assertEquals(1f, ControlBarMorph.ease(1f), 0f);
        assertEquals(0f, ControlBarMorph.ease(-1f), 0f);
        assertEquals(1f, ControlBarMorph.ease(2f), 0f);
        float last = 0f;
        for (int i = 1; i <= 100; i++) {
            float y = ControlBarMorph.ease(i / 100f);
            assertTrue("monotone at " + i, y >= last - 1e-5f);
            last = y;
        }
        // An ease-out: well past half by a quarter of the time.
        assertTrue(ControlBarMorph.ease(0.25f) > 0.6f);
    }

    @Test
    public void theCurveMatchesTheCubicBezier() {
        // Points on cubic-bezier(0.2, 0.8, 0.2, 1) at the parameter s = 0.5: x = 0.275, y = 0.8.
        assertEquals(0.8f, ControlBarMorph.ease(0.275f), 2e-3f);
    }

    /** Parity: every pair of states lands on each end's rest outline at fraction 0 and 1. */
    @Test
    public void theOutlineAtEachEndIsThatStatesRest() {
        float width = 1000f;
        float[] out = new float[4];
        for (State from : State.values()) {
            for (State to : State.values()) {
                float a = ControlBarMorph.heightDp(from, Place.HOME, false, PALETTE_DP) * DENSITY;
                float b = ControlBarMorph.heightDp(to, Place.HOME, false, PALETTE_DP) * DENSITY;
                float bounds = Math.max(a, b);
                ControlBarMorph.outline(out, width, bounds, ControlBarMorph.heightPx(a, b, 0f));
                assertEquals(bounds - a, out[1], EPS);
                assertEquals(bounds, out[3], EPS);
                ControlBarMorph.outline(out, width, bounds, ControlBarMorph.heightPx(a, b, 1f));
                assertEquals(bounds - b, out[1], EPS);
                assertEquals(0f, out[0], 0f);
                assertEquals(width, out[2], 0f);
            }
        }
    }

    @Test
    public void theOutlineNeverLeavesTheBounds() {
        float[] out = new float[4];
        ControlBarMorph.outline(out, 500f, 200f, 300f);
        assertEquals(0f, out[1], 0f);
        ControlBarMorph.outline(out, 500f, 200f, -5f);
        assertEquals(200f, out[1], 0f);
    }

    @Test
    public void cornersHoldTheCardsRadiusAndSquareTheFlushBottom() {
        assertEquals(26f, ControlBarMorph.topCornerPx(26f, 300f), 0f);
        assertEquals(20f, ControlBarMorph.topCornerPx(26f, 40f), 0f);
        assertEquals(26f, ControlBarMorph.bottomCornerPx(false, 26f, 300f), 0f);
        assertEquals(0f, ControlBarMorph.bottomCornerPx(true, 26f, 300f), 0f);
    }

    @Test
    public void growingTheBoundsJumpAtTheStartShrinkingAtTheEnd() {
        ControlBarMorph.Run run = new ControlBarMorph.Run(104f);
        run.retarget(120f, 1000L, false);
        assertEquals(120f, run.boundsPx(1000L), 0f);
        assertEquals(104f, run.heightAt(1000L), EPS);
        assertEquals(120f, run.boundsPx(1150L), 0f);
        assertEquals(120f, run.heightAt(1000L + ControlBarMorph.DURATION_MS), EPS);
        assertTrue(run.doneAt(1000L + ControlBarMorph.DURATION_MS));

        run.retarget(52f, 2000L, false);
        assertEquals(120f, run.boundsPx(2000L), 0f);
        assertEquals(120f, run.boundsPx(2000L + ControlBarMorph.DURATION_MS - 1), 0f);
        assertFalse(run.doneAt(2000L + ControlBarMorph.DURATION_MS - 1));
        assertEquals(52f, run.boundsPx(2000L + ControlBarMorph.DURATION_MS), 0f);
        assertEquals(52f, run.heightAt(2000L + ControlBarMorph.DURATION_MS), 0f);
    }

    @Test
    public void anInterruptedMorphRetargetsFromWhereItStands() {
        ControlBarMorph.Run run = new ControlBarMorph.Run(120f);
        run.retarget(52f, 0L, false);
        long mid = ControlBarMorph.DURATION_MS / 3;
        float standing = run.heightAt(mid);
        assertTrue(standing < 120f && standing > 52f);
        run.retarget(52f + 300f, mid, false);
        assertEquals(standing, run.heightAt(mid), EPS);
        assertEquals(standing, run.fromPx(), EPS);
        // Shrinking had kept 120; growing past it takes the larger bounds now.
        assertEquals(352f, run.boundsPx(mid), 0f);
        assertEquals(352f, run.heightAt(mid + ControlBarMorph.DURATION_MS), EPS);
    }

    @Test
    public void aShrinkInterruptedByAnotherShrinkKeepsItsBoundsUntilTheEnd() {
        ControlBarMorph.Run run = new ControlBarMorph.Run(400f);
        run.retarget(200f, 0L, false);
        run.retarget(52f, 100L, false);
        assertEquals(400f, run.boundsPx(100L), 0f);
        assertEquals(52f, run.boundsPx(100L + ControlBarMorph.DURATION_MS), 0f);
    }

    @Test
    public void jumpingLandsAtOnce() {
        ControlBarMorph.Run run = new ControlBarMorph.Run(120f);
        run.retarget(52f, 0L, true);
        assertTrue(run.doneAt(0L));
        assertEquals(52f, run.heightAt(0L), 0f);
        assertEquals(52f, run.boundsPx(0L), 0f);
    }

    @Test
    public void landingIsTheFailSafe() {
        ControlBarMorph.Run run = new ControlBarMorph.Run(52f);
        run.retarget(282f, 0L, false);
        run.land();
        assertTrue(run.doneAt(1L));
        assertEquals(282f, run.heightAt(1L), 0f);
        assertEquals(282f, run.boundsPx(1L), 0f);
    }

    @Test
    public void theRoomCarriesTheLayoutsThicknessThroughThePolicy() {
        for (State state : State.values()) {
            for (Place place : Place.values()) {
                for (float layout : new float[] {0f, 52f, 96f, 140f}) {
                    assertEquals(ControlBarPlacement.thicknessDp(state.form(), place, false, true, layout),
                        ControlBarMorph.roomDp(state, place, false, true, layout), 0f);
                }
                // No layout to ask: the form's own room.
                assertEquals(ControlBarMorph.roomDp(state, place, true, false),
                    ControlBarMorph.roomDp(state, place, true, false, Float.NaN), 0f);
            }
        }
        // A key row marked keyboard down leaves as the keyboard comes up: one morph between the two.
        ControlBarMorph.Run run = new ControlBarMorph.Run(
            ControlBarMorph.roomDp(State.KEYBOARD_UP, Place.WORKSPACE, false, true, 96f));
        float typing = ControlBarMorph.roomDp(State.KEYBOARD_UP, Place.WORKSPACE, false, true, 52f);
        run.retarget(typing, 0L, false);
        assertEquals(96f, run.boundsPx(0L), 0f);
        assertEquals(52f, run.heightAt(ControlBarMorph.DURATION_MS), 0f);
    }

    /**
     * Parity: the palette's top (its row's top less its drawn part) is the outline's top in every
     * state and place, while it is drawn. On Home the palette's room is the one row, not the cells'
     * two-row box: the box's top stood the query line a row above the glass (pong, 2026-12-04).
     */
    @Test
    public void thePalettesTopIsTheOutlinesTop() {
        float[] out = new float[4];
        for (Place place : Place.values()) {
            for (float clear : new float[] {0f, 30f}) {
                float room = ControlBarMorph.roomDp(State.PALETTE_OPEN, place, false) * DENSITY;
                for (float palette : new float[] {1f, 120f, PALETTE_DP * DENSITY}) {
                    float height = room + clear + palette;
                    float bounds = height + 40f;
                    ControlBarMorph.outline(out, 400f, bounds, height);
                    float top = ControlBarMorph.paletteRowTopPx(bounds, room, clear)
                        - ControlBarMorph.paletteDrawnPx(height, room, clear);
                    assertEquals(place + " clear " + clear + " palette " + palette, out[1], top, EPS);
                }
            }
        }
    }

    @Test
    public void aDockedTopRowsSmallCornersAreSquare() {
        float density = 2.625f;
        // Under 5 dp the row's corners are none: a bare terminal under it is cut straight.
        assertEquals(0f, ControlBarMorph.dockedRowCornerPx(4.9f * density, 4.9f * density, density), 0f);
        assertEquals(0f, ControlBarMorph.dockedRowCornerPx(0f, 0f, density), 0f);
        // From 5 dp the corner stands as the row shows it (half its band at most).
        assertEquals(5f * density, ControlBarMorph.dockedRowCornerPx(5f * density, 5f * density, density), 0f);
        assertEquals(20f, ControlBarMorph.dockedRowCornerPx(28f * density, 20f, density), 0f);
    }
}
