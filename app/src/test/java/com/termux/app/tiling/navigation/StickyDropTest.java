package com.termux.app.tiling.navigation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/** Sticky borders: a landing place holds until the finger is clearly inside the next. */
public class StickyDropTest {

    private static final float CATCH = 28f;
    private static final float MARGIN = 12f;
    /** Two bays side by side, 400 wide each with an 8 px gap; window 2 over window 3 in the second. */
    private static final List<NavigationDrop.Tile> TILES = Arrays.asList(
        new NavigationDrop.Tile(1L, 0, 0f, 0f, 400f, 800f),
        new NavigationDrop.Tile(2L, 1, 408f, 0f, 808f, 396f),
        new NavigationDrop.Tile(3L, 1, 408f, 404f, 808f, 800f));
    private static final float[] SPAN = {0f, 0f, 808f, 800f};
    private static final long CARRIED = 3L;

    private static final StickyDrop.Probe PROBE = (x, y) -> NavigationDrop.at(TILES, CARRIED, x, y, CATCH, SPAN);

    private static NavigationDrop.Drop at(float x, float y) {
        return PROBE.at(x, y);
    }

    @Test
    public void nothingHeldTakesThePlaceUnderTheFinger() {
        NavigationDrop.Drop drop = StickyDrop.hold(null, PROBE, 100f, 400f, MARGIN);
        assertTrue(StickyDrop.same(at(100f, 400f), drop));
    }

    @Test
    public void theDiagonalBetweenASideAndTheTopHoldsUntilClearlyPast() {
        // Window 1: (100, 200) is in its left half, nearer the left (u = -0.5, v = -0.5 on the diagonal).
        NavigationDrop.Drop left = at(90f, 200f);
        assertEquals(NavigationDrop.Side.LEFT, left.side);
        // Just over the diagonal: the hit test says top, the held left stays.
        NavigationDrop.Drop onBorder = at(101f, 200f);
        assertEquals(NavigationDrop.Side.TOP, onBorder.side);
        assertSame(left, StickyDrop.hold(left, PROBE, 101f, 200f, MARGIN));
        // Well inside the top place it changes.
        NavigationDrop.Drop top = StickyDrop.hold(left, PROBE, 200f, 60f, MARGIN);
        assertEquals(NavigationDrop.Type.SIDE, top.type);
        assertEquals(NavigationDrop.Side.TOP, top.side);
    }

    @Test
    public void theCentreAndASideHoldEachOther() {
        // Window 1's centre band ends at 0.4 of its half-width: x = 200 - 80 = 120.
        NavigationDrop.Drop side = at(110f, 400f);
        assertEquals(NavigationDrop.Type.SIDE, side.type);
        assertSame(side, StickyDrop.hold(side, PROBE, 125f, 400f, MARGIN));
        NavigationDrop.Drop tab = StickyDrop.hold(side, PROBE, 200f, 400f, MARGIN);
        assertEquals(NavigationDrop.Type.TAB, tab.type);
        assertSame(tab, StickyDrop.hold(tab, PROBE, 115f, 400f, MARGIN));
    }

    @Test
    public void aGapHoldsAgainstTheWindowBesideIt() {
        // The gap between the bays catches 28 px into each window.
        NavigationDrop.Drop gap = at(404f, 200f);
        assertEquals(NavigationDrop.Type.COLUMN, gap.type);
        // Just past the band into window 1: still the gap.
        assertSame(gap, StickyDrop.hold(gap, PROBE, 370f, 200f, MARGIN));
        NavigationDrop.Drop window = StickyDrop.hold(gap, PROBE, 340f, 200f, MARGIN);
        assertEquals(NavigationDrop.Type.SIDE, window.type);
        assertEquals(1L, window.targetId);
    }

    @Test
    public void boundaryProbesReusePreparedTiles() {
        // One index for the five points a border probes, answering as the hit test always did.
        NavigationDrop.Index index = NavigationDrop.index(TILES, CARRIED, CATCH, SPAN);
        int[] probes = {0};
        StickyDrop.Probe counted = (x, y) -> {
            probes[0]++;
            return index.at(x, y);
        };
        NavigationDrop.Drop left = at(90f, 200f);
        assertSame(left, StickyDrop.hold(left, counted, 101f, 200f, MARGIN));
        StickyDrop.hold(left, counted, 200f, 60f, MARGIN);
        assertEquals("every probe of both moves read the one index", 7, probes[0]);
        for (float x = -20f; x <= 830f; x += 7f) {
            for (float y = -10f; y <= 810f; y += 13f) {
                NavigationDrop.Drop fresh = at(x, y);
                NavigationDrop.Drop indexed = index.at(x, y);
                assertTrue("same answer at " + x + "," + y, StickyDrop.same(fresh, indexed));
                assertEquals(fresh.left, indexed.left, 0f);
                assertEquals(fresh.right, indexed.right, 0f);
            }
        }
        assertTrue(index.isFor(CARRIED, CATCH, SPAN.clone()));
    }

    @Test
    public void aTabSlotHoldsAtATabsMiddleUntilClearlyPast() {
        // A tab row of 100 px tabs: the slot flips at each tab's middle (50, 150, ...).
        StickyDrop.PlaceProbe<Integer> slots = (x, y) -> Math.max(0, Math.round(x / 100f));
        StickyDrop.Same<Integer> same = Integer::equals;
        Integer held = StickyDrop.hold(null, slots, 40f, 10f, MARGIN, same);
        assertEquals(Integer.valueOf(0), held);
        // Jitter across the middle keeps the shown slot.
        for (float x : new float[] {52f, 48f, 55f, 49f}) {
            assertEquals(Integer.valueOf(0), StickyDrop.hold(held, slots, x, 10f, MARGIN, same));
        }
        // Clearly past it, the slot changes.
        assertEquals(Integer.valueOf(1), StickyDrop.hold(held, slots, 70f, 10f, MARGIN, same));
    }

    @Test
    public void theSamePlaceKeepsItsAnswer() {
        NavigationDrop.Drop held = at(200f, 400f);
        assertTrue(StickyDrop.same(held, StickyDrop.hold(held, PROBE, 210f, 410f, MARGIN)));
    }
}
