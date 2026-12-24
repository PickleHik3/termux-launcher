package com.termux.app.place;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import com.termux.app.page.PageKind;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/** What is on screen while Home's wall moves, read off where the wall stands. */
public class WallFrameTest {

    private static final int WIDTH = 1000;
    private static final float EPSILON = 1e-4f;
    /** The AI page left of two Home pages, as the wall lays them out. */
    private static final List<PageKind> WALL =
        Arrays.asList(PageKind.ASSISTANT, PageKind.HOME, PageKind.HOME);

    @Test
    public void theCommitAtReleaseChangesNothingOnScreen() {
        // Home dragged 700 px right, then committed to the AI page with the same pages in view.
        WallFrame dragged = WallFrame.at(WALL, 1, 700f, WIDTH);
        WallFrame committed = WallFrame.at(WALL, 0, 700f - WIDTH, WIDTH);
        assertSame(PageKind.ASSISTANT, dragged.left);
        assertSame(PageKind.HOME, dragged.right);
        assertSame(dragged.left, committed.left);
        assertSame(dragged.right, committed.right);
        assertEquals(dragged.fraction, committed.fraction, EPSILON);
        assertEquals(0.7f, dragged.leaving(PageKind.HOME), EPSILON);
        assertEquals(0.3f, dragged.leaving(PageKind.ASSISTANT), EPSILON);
    }

    /** The AI page is left of Home, so Home leaves to the right for it and it leaves to the left. */
    @Test
    public void aPageLeavesTowardTheSideItsNeighbourIsNotOn() {
        WallFrame frame = WallFrame.at(WALL, 1, 300f, WIDTH);
        assertEquals(KeyboardRide.LEAVES_RIGHT, frame.leavesDirection(PageKind.HOME));
        assertEquals(KeyboardRide.LEAVES_LEFT, frame.leavesDirection(PageKind.ASSISTANT));
        assertSame(PageKind.ASSISTANT, frame.besides(PageKind.HOME));
        assertSame(PageKind.HOME, frame.besides(PageKind.ASSISTANT));
    }

    @Test
    public void aPageAloneOnScreenLeavesNowhere() {
        WallFrame rest = WallFrame.at(WALL, 1, 0f, WIDTH);
        // Past the wall's first page, and before the wall has a width.
        WallFrame pastEdge = WallFrame.at(WALL, 0, 120f, WIDTH);
        WallFrame unmeasured = WallFrame.at(WALL, 1, 120f, 0);
        for (WallFrame alone : new WallFrame[] {rest, pastEdge, unmeasured}) {
            assertNull(alone.toString(), alone.besides(alone.left));
            assertEquals(0f, alone.leaving(alone.left), EPSILON);
            assertEquals(KeyboardRide.LEAVES_UNKNOWN, alone.leavesDirection(alone.left));
        }
    }
}
