package com.termux.app.tiling.navigation;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Where a window carried in navigation mode lands (#433): a half, the centre, or a gap. */
public class NavigationDropTest {

    private static final long NONE = NavigationDrop.NO_WINDOW;
    private static final float CATCH = 30f;
    /** The page's room, in its strip's coordinates. */
    private static final float[] SPAN = {0f, 0f, 1000f, 2000f};

    private static NavigationDrop.Tile tile(long id, int column, float l, float t, float r, float b) {
        return new NavigationDrop.Tile(id, column, l, t, r, b);
    }

    /** Three half-width Scrolling columns, the middle one holding two stacked windows. */
    private static final List<NavigationDrop.Tile> COLUMNS = Arrays.asList(
        tile(1L, 0, 0f, 0f, 490f, 2000f),
        tile(2L, 1, 510f, 0f, 1000f, 990f),
        tile(3L, 1, 510f, 1010f, 1000f, 2000f),
        tile(4L, 2, 1020f, 0f, 1510f, 2000f));

    private static NavigationDrop.Drop scrolling(long carried, float x, float y) {
        return NavigationDrop.at(COLUMNS, carried, x, y, CATCH, SPAN);
    }

    @Test
    public void theCentreOfAnotherWindowJoinsItAsATab() {
        NavigationDrop.Drop drop = scrolling(4L, 245f, 1000f);
        assertEquals(NavigationDrop.Type.TAB, drop.type);
        assertEquals(1L, drop.targetId);
    }

    @Test
    public void theCentreZoneEndsWhereTheEdgeBandBegins() {
        // Window 1 is 490 wide, its middle at 245: the centre is 0.4 of the half-width, 98px each way.
        assertEquals(NavigationDrop.Type.TAB, scrolling(4L, 245f + 96f, 1000f).type);
        NavigationDrop.Drop edge = scrolling(4L, 245f + 100f, 1000f);
        assertEquals(NavigationDrop.Type.SIDE, edge.type);
        assertEquals(NavigationDrop.Side.RIGHT, edge.side);
        // The lit band is a third of the window, along its right edge.
        assertEquals(490f - 490f * NavigationDrop.EDGE_BAND, edge.left, 0.01f);
        assertEquals(490f, edge.right, 0.01f);
    }

    @Test
    public void aWindowsTopOrBottomHalfStacksAboveOrBelowIt() {
        NavigationDrop.Drop top = scrolling(4L, 245f, 150f);
        assertEquals(NavigationDrop.Type.SIDE, top.type);
        assertEquals(NavigationDrop.Side.TOP, top.side);
        assertEquals(1L, top.targetId);
        // What it lights: a band along the top, a third of the window deep.
        assertEquals(0f, top.top, 0.01f);
        assertEquals(2000f / 3f, top.bottom, 0.01f);

        NavigationDrop.Drop bottom = scrolling(4L, 245f, 1900f);
        assertEquals(NavigationDrop.Side.BOTTOM, bottom.side);
        assertEquals(2000f - 2000f / 3f, bottom.top, 0.01f);
    }

    @Test
    public void aWindowsLeftOrRightHalfGoesBesideItWithABandAThirdDeepLit() {
        // One window filling the room: its left and right halves; the glow a third of it deep.
        List<NavigationDrop.Tile> one = Collections.singletonList(tile(1L, 0, 0f, 0f, 1000f, 2000f));
        NavigationDrop.Drop left = NavigationDrop.at(one, 9L, 120f, 1000f, CATCH, SPAN);
        assertEquals(NavigationDrop.Type.SIDE, left.type);
        assertEquals(NavigationDrop.Side.LEFT, left.side);
        assertEquals(0f, left.left, 0.01f);
        assertEquals(1000f / 3f, left.right, 0.01f);

        NavigationDrop.Drop right = NavigationDrop.at(one, 9L, 880f, 1000f, CATCH, SPAN);
        assertEquals(NavigationDrop.Side.RIGHT, right.side);
        assertEquals(1000f - 1000f / 3f, right.left, 0.01f);
        assertEquals(1000f, right.right, 0.01f);
    }

    @Test
    public void theCentreGlowsAsTheWholeTargetWindow() {
        NavigationDrop.Drop drop = scrolling(4L, 245f, 1000f);
        assertEquals(0f, drop.left, 0.01f);
        assertEquals(490f, drop.right, 0.01f);
        assertEquals(0f, drop.top, 0.01f);
        assertEquals(2000f, drop.bottom, 0.01f);
    }

    @Test
    public void aGapBesideItsOwnStackIsNamedByTheWindowItLeaves() {
        // Window 2, the top of the middle stack, into the gap on its right: a column of its own
        // after window 3, never "right of itself".
        NavigationDrop.Drop right = scrolling(2L, 1010f, 400f);
        assertEquals(NavigationDrop.Type.COLUMN, right.type);
        assertEquals(3L, right.targetId);
        assertEquals(NavigationDrop.Side.RIGHT, right.side);
        // And the first gap, when the first column is a stack whose top is carried.
        List<NavigationDrop.Tile> stacked = Arrays.asList(
            tile(5L, 0, 0f, 0f, 490f, 990f),
            tile(6L, 0, 0f, 1010f, 490f, 2000f),
            tile(7L, 1, 510f, 0f, 1000f, 2000f));
        NavigationDrop.Drop first = NavigationDrop.at(stacked, 5L, -5f, 400f, CATCH, SPAN);
        assertEquals(NavigationDrop.Type.COLUMN, first.type);
        assertEquals(6L, first.targetId);
        assertEquals(NavigationDrop.Side.LEFT, first.side);
    }

    @Test
    public void aGapBetweenColumnsMakesItsOwnColumnThere() {
        NavigationDrop.Drop drop = scrolling(4L, 500f, 400f);
        assertEquals(NavigationDrop.Type.COLUMN, drop.type);
        // After window 1's column.
        assertEquals(1L, drop.targetId);
        assertEquals(NavigationDrop.Side.RIGHT, drop.side);
        // A band centred on the gap, the room's height.
        assertEquals(500f - CATCH / 2f, drop.left, 0.01f);
        assertEquals(500f + CATCH / 2f, drop.right, 0.01f);
        assertEquals(0f, drop.top, 0.01f);
        assertEquals(2000f, drop.bottom, 0.01f);
    }

    @Test
    public void theGapCatchesALittleInsideTheWindowsBesideIt() {
        assertEquals(NavigationDrop.Type.COLUMN, scrolling(4L, 490f - CATCH + 1f, 400f).type);
        assertEquals(NavigationDrop.Type.COLUMN, scrolling(4L, 510f + CATCH - 1f, 400f).type);
    }

    @Test
    public void beforeTheFirstColumnAndAfterTheLastAreGapsToo() {
        NavigationDrop.Drop first = scrolling(2L, 5f, 400f);
        assertEquals(NavigationDrop.Type.COLUMN, first.type);
        assertEquals(1L, first.targetId);
        assertEquals(NavigationDrop.Side.LEFT, first.side);

        NavigationDrop.Drop last = scrolling(2L, 1600f, 400f);
        assertEquals(NavigationDrop.Type.COLUMN, last.type);
        assertEquals(4L, last.targetId);
        assertEquals(NavigationDrop.Side.RIGHT, last.side);
    }

    @Test
    public void anEmptyPlaceTakesTheWindowAsItsFirstColumn() {
        NavigationDrop.Drop drop = NavigationDrop.at(Collections.<NavigationDrop.Tile>emptyList(),
            4L, 500f, 500f, CATCH, SPAN);
        assertEquals(NavigationDrop.Type.COLUMN, drop.type);
        assertEquals(NONE, drop.targetId);
        assertEquals(1000f, drop.right, 0.01f);
        assertEquals(2000f, drop.bottom, 0.01f);
    }

    @Test
    public void theCarriedWindowItselfIsNoPlaceToLand() {
        assertEquals(NavigationDrop.Type.NONE, scrolling(1L, 245f, 1000f).type);
        assertEquals(NavigationDrop.Type.NONE, scrolling(1L, 245f, 100f).type);
    }

    @Test
    public void theGapsBesideAWindowAloneInItsColumnChangeNothing() {
        // Window 4 stands alone in the last column: the gap before it and the end are its own slot.
        assertEquals(NavigationDrop.Type.NONE, scrolling(4L, 1010f, 400f).type);
        assertEquals(NavigationDrop.Type.NONE, scrolling(4L, 1600f, 400f).type);
        // Window 1 alone in the first column: the start is its own slot too.
        assertEquals(NavigationDrop.Type.NONE, scrolling(1L, 5f, 400f).type);
    }

    @Test
    public void heldPastTheRowsEndMakesABayAfterTheLastOne() {
        List<NavigationDrop.Tile> tiles = Arrays.asList(
            new NavigationDrop.Tile(1, 0, 0f, 0f, 400f, 800f),
            new NavigationDrop.Tile(2, 1, 420f, 0f, 820f, 800f));
        float[] span = {0f, 0f, 820f, 800f};

        NavigationDrop.Drop drop = NavigationDrop.pastEnd(tiles, 1L, true, 30f, span);

        assertEquals(NavigationDrop.Type.COLUMN, drop.type);
        assertEquals(2L, drop.targetId);
        assertEquals(NavigationDrop.Side.RIGHT, drop.side);
        assertEquals(820f, drop.right, 0f);
        // Already alone in the last bay: nothing would change.
        assertEquals(NavigationDrop.Type.NONE, NavigationDrop.pastEnd(tiles, 2L, true, 30f, span).type);
    }

    @Test
    public void aTabTornFromTheLastBaysGroupStillMakesABayPastIt() {
        List<NavigationDrop.Tile> tiles = Arrays.asList(
            new NavigationDrop.Tile(1, 0, 0f, 0f, 400f, 800f),
            new NavigationDrop.Tile(2, 1, 420f, 0f, 820f, 800f));
        float[] span = {0f, 0f, 820f, 800f};

        NavigationDrop.Drop drop = NavigationDrop.pastEnd(tiles, 2L, false, 30f, span);

        assertEquals(NavigationDrop.Type.COLUMN, drop.type);
        assertEquals(NavigationDrop.Side.RIGHT, drop.side);
    }
}
