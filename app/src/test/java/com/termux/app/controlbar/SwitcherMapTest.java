package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The navigator's map of the launcher (#495): places run up and down (Home, each Workspace, New),
 * each place's pages or windows left and right of its pill. The Assistant is a page of Home, left
 * of Home 1. At density 1 on a 412 x 919 dp phone, so every number is a dp.
 */
public class SwitcherMapTest {

    private static final float D = 1f;
    private static final float W = 412f;
    private static final float GUTTER = 16f;
    private static final float TOP = 40f;
    private static final float FLOOR = 760f;
    /** The joystick's centre: the navigator button's, at the bar's right. */
    private static final float JOY_X = 330f;
    private static final float JOY_Y = 820f;
    private static final float EPS = 0.01f;

    private static SwitcherMap.Row home(boolean ai, int pages) {
        return SwitcherMap.Row.home(40f, ai, pages);
    }

    private static SwitcherMap.Row workspace(int windows) {
        return SwitcherMap.Row.workspace(20f, windows);
    }

    private static SwitcherMap.Layout map(SwitcherMap.Row[] rows, int picked, int pickedStop) {
        return SwitcherMap.place(GUTTER, TOP, W - GUTTER, FLOOR, JOY_X, JOY_Y, true, rows, picked, pickedStop, D);
    }

    /** The board's launcher: Home with the Assistant and two pages, Workspaces 1 and 2, New. */
    private static SwitcherMap.Row[] board() {
        return new SwitcherMap.Row[] {home(true, 2), workspace(2), workspace(3), workspace(0)};
    }

    @Test
    public void theHomeRowReadsTheAssistantThenHomeThenItsPages() {
        SwitcherMap.Layout layout = map(board(), 1, 1);
        SwitcherMap.Box pill = layout.pill(0);
        SwitcherMap.Tile ai = layout.tile(0, 0);
        SwitcherMap.Tile two = layout.tile(0, 2);
        assertNotNull("the Assistant stands in Home's row", ai);
        assertNotNull("Home 2 stands in Home's row", two);
        assertNull("Home 1 is the pill itself, not a tile", layout.tile(0, 1));
        assertEquals("the Assistant just left of Home", pill.left - SwitcherMap.GAP_DP, ai.box.right, EPS);
        assertEquals("page 2 just right of Home", pill.right + SwitcherMap.GAP_DP, two.box.left, EPS);
        assertEquals(pill.centerY(), ai.box.centerY(), EPS);
        assertEquals(pill.centerY(), two.box.centerY(), EPS);
    }

    @Test
    public void theAssistantIsNotAPlaceOfItsOwn() {
        SwitcherMap.Layout layout = map(board(), 0, 1);
        assertEquals("Home, two Workspaces, New", 4, layout.places.length);
    }

    @Test
    public void withTheAssistantOffHome1StandsFirstAndThePagesFollow() {
        SwitcherMap.Layout layout = map(new SwitcherMap.Row[] {home(false, 3), workspace(1)}, 1, 0);
        assertNull(layout.tile(0, 0));
        assertEquals(layout.pill(0).right + SwitcherMap.GAP_DP, layout.tile(0, 1).box.left, EPS);
        assertTrue(layout.tile(0, 2).box.left > layout.tile(0, 1).box.right);
    }

    @Test
    public void aHomeOfOnePageWithNoAssistantHasNoTiles() {
        SwitcherMap.Layout layout = map(new SwitcherMap.Row[] {home(false, 1), workspace(1)}, 1, 0);
        for (SwitcherMap.Tile tile : layout.tiles) assertFalse(tile.place == 0);
    }

    @Test
    public void thePickedWorkspacesWindowsStandEitherSideOfItsPillInOrder() {
        SwitcherMap.Layout layout = map(board(), 1, 1);
        SwitcherMap.Box pill = layout.pill(1);
        SwitcherMap.Tile first = layout.tile(1, 0);
        SwitcherMap.Tile second = layout.tile(1, 1);
        assertEquals(pill.left - SwitcherMap.GAP_DP, first.box.right, EPS);
        assertEquals(pill.right + SwitcherMap.GAP_DP, second.box.left, EPS);
        assertEquals(SwitcherMap.TILE_W_DP, first.box.width(), EPS);
        assertEquals(SwitcherMap.TILE_H_DP, first.box.height(), EPS);
    }

    @Test
    public void aWorkspaceNotPickedShowsOnlyItsPill() {
        SwitcherMap.Layout layout = map(board(), 1, 0);
        for (SwitcherMap.Tile tile : layout.tiles) assertTrue(tile.place == 0 || tile.place == 1);
        layout = map(board(), 2, 0);
        for (SwitcherMap.Tile tile : layout.tiles) assertTrue(tile.place == 0 || tile.place == 2);
    }

    @Test
    public void placesRunTopToBottomAndThePickedPillIsLarger() {
        SwitcherMap.Layout layout = map(board(), 1, 0);
        for (int i = 1; i < layout.places.length; i++) {
            assertTrue(layout.places[i].top > layout.places[i - 1].bottom);
        }
        assertEquals(SwitcherMap.PICKED_H_DP, layout.pill(1).height(), EPS);
        assertEquals(SwitcherMap.PILL_H_DP, layout.pill(2).height(), EPS);
        assertTrue(layout.pill(1).width() >= SwitcherMap.PICKED_MIN_W_DP);
        assertEquals("the pills stand in one column", layout.pill(0).centerX(), layout.pill(3).centerX(), EPS);
    }

    @Test
    public void aPillIsAsWideAsItsGlyphAndName() {
        assertEquals("short names keep the least width", SwitcherMap.PILL_MIN_W_DP,
            SwitcherMap.pillWidth(10f, false, D), EPS);
        assertEquals(60f + 2f * SwitcherMap.PILL_PAD_DP, SwitcherMap.pillWidth(60f, false, D), EPS);
        assertTrue("the picked one is larger", SwitcherMap.pillWidth(60f, true, D) > SwitcherMap.pillWidth(60f, false, D));
        assertEquals("a long name is capped", SwitcherMap.PILL_MAX_W_DP, SwitcherMap.pillWidth(900f, false, D), EPS);
    }

    @Test
    public void manyHomePagesShowTheOnesNearThePickedPage() {
        SwitcherMap.Row[] rows = {home(true, 6), workspace(1)};
        SwitcherMap.Layout layout = map(rows, 0, 6);
        assertNotNull("the picked page is shown", layout.tile(0, 6));
        int right = 0;
        for (SwitcherMap.Tile tile : layout.tiles) if (tile.place == 0 && tile.stop > 1) right++;
        assertTrue(right <= SwitcherMap.MAX_TILES_SIDE);
        assertNotNull("the Assistant keeps its side", layout.tile(0, 0));
    }

    @Test
    public void withHomeNotPickedItsPagesNearestHome1Show() {
        SwitcherMap.Row[] rows = {home(false, 6), workspace(1)};
        SwitcherMap.Layout layout = map(rows, 1, 0);
        assertNotNull(layout.tile(0, 1));
        assertNotNull(layout.tile(0, 2));
        assertNull(layout.tile(0, 5));
    }

    @Test
    public void manyWindowsShowTheOnesAroundThePickedOne() {
        SwitcherMap.Row[] rows = {home(false, 1), workspace(7)};
        SwitcherMap.Layout layout = map(rows, 1, 6);
        assertNotNull(layout.tile(1, 6));
        assertNull(layout.tile(1, 0));
        int shown = 0;
        for (SwitcherMap.Tile tile : layout.tiles) if (tile.place == 1) shown++;
        assertEquals(2 * SwitcherMap.MAX_TILES_SIDE, shown);
    }

    @Test
    public void nearAnEdgeTheMapShiftsAsOneAndTheJoystickStays() {
        SwitcherMap.Layout layout = map(board(), 1, 1);
        assertEquals(JOY_X, layout.joyX, 0f);
        assertEquals(JOY_Y, layout.joyY, 0f);
        assertTrue(layout.bounds.right <= W - GUTTER + EPS);
        assertEquals(layout.pill(0).centerX(), layout.pill(1).centerX(), EPS);
    }

    @Test
    public void everyPillAndTileStaysInsideTheRoomAndClearOfTheJoystick() {
        for (int picked = 0; picked < 4; picked++) {
            for (float x : new float[] {40f, 206f, 380f}) {
                SwitcherMap.Layout layout = SwitcherMap.place(GUTTER, TOP, W - GUTTER, FLOOR, x, JOY_Y, true,
                    board(), picked, 1, D);
                for (SwitcherMap.Box box : layout.places) inside(box, layout);
                for (SwitcherMap.Tile tile : layout.tiles) inside(tile.box, layout);
            }
        }
    }

    private static void inside(SwitcherMap.Box box, SwitcherMap.Layout layout) {
        assertTrue(box.left >= GUTTER - EPS && box.right <= W - GUTTER + EPS);
        assertTrue(box.top >= TOP - EPS && box.bottom <= FLOOR + EPS);
        assertTrue("above the joystick", box.bottom <= layout.joyY - layout.joyR + EPS);
    }

    @Test
    public void aShortRoomShowsFewerPlacesKeepingThePickedOne() {
        SwitcherMap.Row[] rows = {home(false, 1), workspace(1), workspace(1), workspace(1), workspace(1), workspace(0)};
        SwitcherMap.Layout layout = SwitcherMap.place(GUTTER, 650f, W - GUTTER, FLOOR, JOY_X, JOY_Y, true,
            rows, 5, 0, D);
        assertTrue(layout.places.length < rows.length);
        assertTrue(layout.firstPlace + layout.places.length - 1 >= 5);
        assertNotNull(layout.pill(5));
        assertNull(layout.pill(0));
    }

    @Test
    public void atMostFivePlacesShow() {
        SwitcherMap.Row[] rows = new SwitcherMap.Row[9];
        rows[0] = home(false, 1);
        for (int i = 1; i < rows.length; i++) rows[i] = workspace(1);
        SwitcherMap.Layout layout = SwitcherMap.place(GUTTER, 0f, W - GUTTER, FLOOR, JOY_X, JOY_Y, true, rows, 4, 0, D);
        assertEquals(SwitcherMap.MAX_PLACES, layout.places.length);
    }

    @Test
    public void hitsFindThePillOrTileUnderTheFinger() {
        SwitcherMap.Layout layout = map(board(), 1, 1);
        SwitcherMap.Box pill = layout.pill(2);
        assertEquals(2, layout.placeAt(pill.centerX(), pill.centerY()));
        SwitcherMap.Tile ai = layout.tile(0, 0);
        int hit = layout.tileAt(ai.box.centerX(), ai.box.centerY());
        assertEquals(0, layout.tiles[hit].place);
        assertEquals(0, layout.tiles[hit].stop);
        assertEquals(-1, layout.placeAt(GUTTER + 1f, TOP + 1f));
        assertEquals(-1, layout.tileAt(GUTTER + 1f, TOP + 1f));
    }

    @Test
    public void withoutAJoystickTheColumnStandsJustAboveTheAnchor() {
        SwitcherMap.Layout layout = SwitcherMap.place(GUTTER, TOP, W - GUTTER, FLOOR, 206f, 700f, false,
            board(), 3, -1, D);
        assertEquals(0f, layout.joyR, 0f);
        assertEquals(700f - SwitcherMap.ANCHOR_GAP_DP, layout.places[layout.places.length - 1].bottom, EPS);
    }

    @Test
    public void aFloorBelowTheAnchorKeepsTheMapAboveTheFloor() {
        SwitcherMap.Layout layout = SwitcherMap.place(GUTTER, TOP, W - GUTTER, 500f, 206f, 860f, false,
            board(), 1, 0, D);
        assertTrue(layout.bounds.bottom <= 500f + EPS);
    }

    @Test
    public void theKnobFollowsAFingerInsideTheRingAndIsHeldOnIt() {
        float[] out = new float[2];
        SwitcherMap.knobOffset(10f, -20f, 100f, out);
        assertEquals(10f, out[0], 0f);
        assertEquals(-20f, out[1], 0f);
        SwitcherMap.knobOffset(300f, 400f, 100f, out);
        assertEquals(60f, out[0], 0.001f);
        assertEquals(80f, out[1], 0.001f);
        SwitcherMap.knobOffset(0f, 0f, 100f, out);
        assertEquals(0f, out[0], 0f);
        assertEquals(0f, out[1], 0f);
    }

    @Test
    public void homeStopsNameTheAssistantAndThePages() {
        assertEquals(ThumbHome.AI, SwitcherMap.Row.home(0f, true, 2).pageOf(0));
        assertEquals(0, SwitcherMap.Row.home(0f, true, 2).pageOf(1));
        assertEquals(1, SwitcherMap.Row.home(0f, false, 2).pageOf(1));
        assertEquals(0, SwitcherMap.Row.home(0f, true, 2).stopOf(ThumbHome.AI));
        assertEquals(2, SwitcherMap.Row.home(0f, true, 2).stopOf(1));
        assertEquals("a page gone falls back to Home 1", 1, SwitcherMap.Row.home(0f, true, 2).stopOf(7));
        assertEquals(3, SwitcherMap.Row.home(0f, true, 2).stops);
    }
}
