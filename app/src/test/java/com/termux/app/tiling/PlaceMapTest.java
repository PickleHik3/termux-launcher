package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** One rule for where places stand: windows across, Workspaces down (docs/architecture/wall-and-workspaces.md). */
public class PlaceMapTest {

    @Test
    public void belowHomeEveryWorkspaceStartsALineOfItsOwn() {
        PlaceMap map = PlaceMap.of(2, 3, true, StackAxis.BELOW);
        assertEquals("[[AI, H0, H1], [W1], [W2], [W3]]", map.lines().toString());
        assertEquals(0, map.lineOf(Place.home(1)));
        assertEquals(1, map.lineOf(Place.workspace(1)));
        assertEquals(3, map.lineOf(Place.workspace(3)));
        assertFalse(map.shareLine(Place.home(1), Place.workspace(1)));
    }

    @Test
    public void besideHomeWorkspaceOneEndsHomesLineAndTheRestStandBelow() {
        PlaceMap map = PlaceMap.of(2, 3, true, StackAxis.BESIDE);
        assertEquals("[[AI, H0, H1, W1], [W2], [W3]]", map.lines().toString());
        assertTrue(map.shareLine(Place.home(0), Place.workspace(1)));
        assertEquals(1, map.lineOf(Place.workspace(2)));
        assertFalse(map.shareLine(Place.workspace(1), Place.workspace(2)));
    }

    @Test
    public void theAiPageStandsOnlyBeforeAHomeAndIsNoPlace() {
        assertEquals("[[H0], [W1]]", PlaceMap.of(1, 1, false, StackAxis.BELOW).lines().toString());
        assertEquals("no Home, no AI page", "[[W1], [W2]]", PlaceMap.of(0, 2, true, StackAxis.BESIDE).lines().toString());
        assertNull(PlaceMap.of(1, 0, true, StackAxis.BELOW).lines().get(0).get(0).place());
    }

    @Test
    public void aPlaceNotOnTheMapHasNoLine() {
        assertEquals(-1, PlaceMap.of(1, 1, false, StackAxis.BELOW).lineOf(Place.workspace(4)));
        assertEquals("[[H0]]", PlaceMap.of(1, 0, false, StackAxis.BESIDE).lines().toString());
    }

    /** The desktop's slides and keys ({@link StackAxis}) stand the places on the lines Overview draws. */
    @Test
    public void theDesktopAndOverviewAgreeOnEveryLine() {
        for (StackAxis axis : StackAxis.values()) {
            PlaceMap map = PlaceMap.of(1, 3, true, axis);
            for (int a = 0; a <= 3; a++) {
                Place pa = a == 0 ? Place.home(0) : Place.workspace(a);
                for (int b = 0; b <= 3; b++) {
                    Place pb = b == 0 ? Place.home(0) : Place.workspace(b);
                    boolean sameRow = axis.offsetYPx(a, 0f, 800) == axis.offsetYPx(b, 0f, 800);
                    assertEquals(axis + " " + pa + " and " + pb, map.shareLine(pa, pb), sameRow);
                    if (!sameRow) {
                        assertEquals(axis + " line order", map.lineOf(pa) < map.lineOf(pb),
                            axis.offsetYPx(a, 0f, 800) < axis.offsetYPx(b, 0f, 800));
                    }
                }
                if (a < 3) {
                    Place next = Place.workspace(a + 1);
                    boolean across = map.shareLine(pa, next);
                    assertEquals(axis + " right from " + pa, across ? 1 : 0, axis.stepOf(Windows.RIGHT, a));
                    assertEquals(axis + " down from " + pa, across ? 0 : 1, axis.stepOf(Windows.DOWN, a));
                }
            }
        }
    }
}
