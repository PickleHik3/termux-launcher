package com.termux.app.wall;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.page.PlaceSide;
import com.termux.app.tiling.PlaceMap;
import com.termux.app.tiling.StackAxis;
import com.termux.app.tiling.StackStep;

import org.junit.Test;

import java.util.List;
import java.util.Random;

/** Every place has its own spot on the wallpaper, whatever else is open. */
public class WallMapTest {

    private static final int W = 1000;
    private static final int H = 2000;
    private static final float EPS = 1e-4f;

    private static float column(float home, int pages, float position, boolean beside, float... windows) {
        StackAxis axis = beside ? StackAxis.BESIDE : StackAxis.BELOW;
        return column(home, pages, position, StackStep.ofHome(axis), axis, windows);
    }

    private static float column(float home, int pages, float position, StackStep step, StackAxis axis, float... windows) {
        int from = (int) position;
        return WallMap.column(home, pages, step.levelAt(from, axis), step.levelAt(from + 1, axis), position - from,
            axis.sideways(), level -> level <= windows.length ? windows[level - 1] : 0f);
    }

    private static float row(float position, int firstLevel, boolean beside) {
        StackAxis axis = beside ? StackAxis.BESIDE : StackAxis.BELOW;
        return row(0f, 0, position, StackStep.ofHome(axis), axis, firstLevel);
    }

    private static float row(float home, int assistantBy, float position, StackStep step, StackAxis axis, int firstLevel) {
        int from = (int) position;
        return WallMap.row(home, assistantBy, step.levelAt(from, axis), step.levelAt(from + 1, axis), position - from,
            axis.sideways(), firstLevel);
    }

    @Test public void homePagesAndWindowsShareTheirColumns() {
        assertEquals("the Assistant's page", -1f, column(-1f, 2, 0f, false), EPS);
        assertEquals("Home page 2", 1f, column(1f, 2, 0f, false), EPS);
        assertEquals("the first window, from Home page 2", 0f, column(1f, 2, 1f, false, 0f), EPS);
        assertEquals("the third window of Workspace 2", 2f, column(0f, 2, 2f, false, 0f, 2f), EPS);
        assertEquals("rows go down from Home", 2f, row(2f, 0, false), EPS);
        assertEquals("with no Home Workspace 1 is the top", 0f, row(1f, 1, false), EPS);
    }

    @Test public void besideHomeWorkspaceOneGoesOnWhereHomeEnds() {
        assertEquals(2f, column(1f, 2, 1f, true, 0f), EPS);
        assertEquals(3f, column(1f, 2, 1f, true, 1f), EPS);
        assertEquals("the others hang below it", 2f, column(1f, 2, 3f, true, 0f, 0f, 0f), EPS);
        assertEquals("in Home's row", 0f, row(1f, 0, true), EPS);
        assertEquals(0f, row(0.4f, 0, true), EPS);
        assertEquals(2f, row(3f, 0, true), EPS);
    }

    @Test public void overviewDrawsTheSamePlaces() {
        for (StackAxis axis : StackAxis.values()) {
            List<List<PlaceMap.Stop>> lines = PlaceMap.of(3, 4, true, axis).lines();
            for (int row = 0; row < lines.size(); row++) {
                List<PlaceMap.Stop> line = lines.get(row);
                for (int i = 0; i < line.size(); i++) {
                    PlaceMap.Stop stop = line.get(i);
                    boolean beside = axis.sideways();
                    int position = stop.number;
                    float home = stop.kind == PlaceMap.Kind.AI_PAGE ? -1f : Math.max(0, stop.page);
                    assertEquals(axis + " " + stop, row, row(position, 0, beside), EPS);
                    // The Assistant's page stands left of column 0; a line that starts without it starts further right.
                    float column = column(home, 3, position, beside);
                    if (row == 0) assertEquals(axis + " " + stop, i - 1f, column, EPS);
                }
            }
        }
    }

    /** What the developer asked for: opening or closing anything else never moves a place's part of the picture. */
    @Test public void aPlaceKeepsItsPartWhateverElseIsOpen() {
        Random random = new Random(20261231);
        for (int run = 0; run < 500; run++) {
            int level = 1 + random.nextInt(5);
            float window = random.nextInt(4);
            float before = Float.NaN;
            for (int change = 0; change < 6; change++) {
                float[] windows = new float[level + random.nextInt(4)];
                for (int i = 0; i < windows.length; i++) windows[i] = random.nextInt(6);
                windows[level - 1] = window;
                float at = column(-1f + random.nextInt(4), 1 + random.nextInt(4), level, false, windows);
                if (change > 0) assertEquals(before, at, 0f);
                before = at;
            }
        }
    }

    @Test public void aSlideNeverJumps() {
        for (boolean beside : new boolean[] {false, true}) {
            for (float home : new float[] {-1f, 0f, 0.5f, 2f}) {
                float x = column(home, 3, 0f, beside, 3f, 0f, 1f);
                float y = 0f;
                for (float p = 0.001f; p <= 3f; p += 0.001f) {
                    float nextX = column(home, 3, p, beside, 3f, 0f, 1f);
                    float nextY = row(p, 0, beside);
                    assertTrue("no jump at " + p, Math.abs(nextX - x) < 0.01f && Math.abs(nextY - y) < 0.01f);
                    x = nextX;
                    y = nextY;
                }
            }
        }
    }

    /** The Assistant stands left of every Workspace, on that one's row of the picture. */
    @Test public void theAssistantHasTheRowOfTheWorkspaceItStandsBeside() {
        for (StackAxis axis : StackAxis.values()) {
            StackStep home = StackStep.ofHome(axis);
            int top = axis.sideways() ? 1 : 0;
            assertEquals("beside Workspace 3", 3f - top, row(-1f, 3, 0f, home, axis, 0), EPS);
            assertEquals("beside Home", 0f, row(-1f, 0, 0f, home, axis, 0), EPS);
            assertEquals("Home itself stays at the top", 0f, row(0f, 3, 0f, home, axis, 0), EPS);
            // From a Workspace and on to its neighbours, sideways and up and down: no jump, from place to place.
            int pages = axis.sideways() ? 2 : 0;
            for (StackStep step : new StackStep[] {new StackStep(PlaceSide.RIGHT, 3),
                    new StackStep(PlaceSide.BELOW, 4), new StackStep(PlaceSide.ABOVE, 2)}) {
                float x = -1f, y = 3f - top;
                for (int i = 0; i <= 1000; i++) {
                    float nextX = column(-1f, 2, i / 1000f, step, axis, 0f, 1f, 2f, 3f);
                    float nextY = row(-1f, 3, i / 1000f, step, axis, 0);
                    assertTrue(step + " jumps at " + i, Math.abs(nextX - x) < 0.01f && Math.abs(nextY - y) < 0.01f);
                    x = nextX;
                    y = nextY;
                }
                assertEquals(step.toString(), pages + step.level - 1f, x, EPS);
                assertEquals(step.toString(), step.level - top, y, EPS);
            }
        }
    }

    @Test public void aRowOfWindowsSaysWhichIsInView() {
        float[] stops = {0f, 1000f, 1600f};
        assertEquals(0f, WallMap.windowAt(0f, stops), EPS);
        assertEquals(0.25f, WallMap.windowAt(250f, stops), EPS);
        assertEquals(1f, WallMap.windowAt(1000f, stops), EPS);
        assertEquals("the narrow last one comes in sooner", 1.5f, WallMap.windowAt(1300f, stops), EPS);
        assertEquals(2f, WallMap.windowAt(1600f, stops), EPS);
        assertEquals("a finger past either end", 0f, WallMap.windowAt(-60f, stops), EPS);
        assertEquals(2f, WallMap.windowAt(1700f, stops), EPS);
        assertEquals("two that rest at one place", 2f, WallMap.windowAt(500f, new float[] {0f, 500f, 500f}), EPS);
        assertEquals(0f, WallMap.windowAt(300f, new float[] {0f}), EPS);
        assertEquals(0f, WallMap.windowAt(0f, new float[0]), EPS);
        assertEquals(0f, WallMap.windowAt(Float.NaN, stops), EPS);
    }

    @Test public void aStepIsAShareOfTheScreenAndThePicturesEdgeStays() {
        assertEquals(0f, WallMap.acrossPx(0f, W, 300, 300), 0f);
        assertEquals(-125f, WallMap.acrossPx(-1f, W, 300, 300), EPS);
        assertEquals(250f, WallMap.acrossPx(2f, W, 300, 300), EPS);
        assertEquals("past the picture's edge its last part stays", 300f, WallMap.acrossPx(9f, W, 300, 300), 0f);
        assertEquals("no room to the left: it stays on Home's part", 0f, WallMap.acrossPx(-1f, W, 0, 300), 0f);
        assertEquals(400f, WallMap.downPx(2f, H, 500), EPS);
        assertEquals(500f, WallMap.downPx(3f, H, 500), 0f);
        assertEquals("a picture as tall as the screen", 0f, WallMap.downPx(3f, H, 0), 0f);
        assertEquals(0f, WallMap.acrossPx(Float.NaN, W, 300, 300), 0f);
    }

    /** The further out the photo was zoomed, the less is left of it and the less a step moves it. */
    @Test public void withLittleLeftOfThePictureTheStepsAreSmallerAndAlike() {
        assertEquals(50f, WallMap.acrossPx(1f, W, 40, 100), EPS);
        assertEquals("two steps reach the edge", 100f, WallMap.acrossPx(2f, W, 40, 100), EPS);
        assertEquals(100f, WallMap.acrossPx(3f, W, 40, 100), 0f);
        assertEquals("the Assistant takes all there is", -40f, WallMap.acrossPx(-1f, W, 40, 100), EPS);
        assertEquals(-20f, WallMap.acrossPx(-0.5f, W, 40, 100), EPS);
        assertEquals(60f, WallMap.downPx(1f, H, 120), EPS);
        assertEquals(120f, WallMap.downPx(2f, H, 120), EPS);
        assertEquals("Home shows the whole photo: it stands still", 0f, WallMap.acrossPx(2f, W, 0, 0), 0f);
    }

    /** At any zoom a step is never longer than the most, never back, and a slide has no jump in it. */
    @Test public void aStepGrowsWithTheRoomUpToTheMost() {
        for (int room = 0; room <= 900; room += 30) {
            for (float at = -1f; at < 5f; at += 0.01f) {
                float across = WallMap.acrossPx(at + 0.01f, W, room, room) - WallMap.acrossPx(at, W, room, room);
                float down = WallMap.downPx(at + 0.01f, H, room) - WallMap.downPx(at, H, room);
                assertTrue(across >= 0f && across <= 0.01f * W * WallMap.COLUMN_SCREENS + EPS);
                assertTrue(down >= 0f && down <= 0.01f * H * WallMap.ROW_SCREENS + EPS);
            }
        }
    }
}
