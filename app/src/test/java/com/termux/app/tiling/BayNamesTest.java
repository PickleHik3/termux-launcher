package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A window's name (in user words; the code's bay), given from its Dock mark's card (the developer,
 * 2026-12-12): it stays with the window through splits, a neighbour's close and a save, and a
 * blank name clears it.
 */
public class BayNamesTest {

    private static final Bays.Metrics PHONE = new Bays.Metrics(400f, 800f, 8f, 1f, 0f, 0f);

    private static List<long[]> tiles(long... ids) {
        List<long[]> out = new ArrayList<>();
        for (long id : ids) out.add(new long[] {id});
        return out;
    }

    private static Bays.State open(long... ids) {
        Bays.State state = null;
        for (int i = 0; i < ids.length; i++) state = Bays.sync(tiles(Arrays.copyOf(ids, i + 1)), state, ids[i], PHONE);
        return state;
    }

    @Test
    public void aNameStaysWithItsWindowThroughSplitsAndASave() {
        Bays.State state = Bays.named(open(1), 0, "  build  ");
        assertEquals("trimmed", "build", state.bays.get(0).name);
        // A second pane splits the window: it is the same window, the name stays.
        state = Bays.sync(tiles(1, 2), state, 2, PHONE);
        assertEquals(1, state.bays.size());
        assertEquals("build", state.bays.get(0).name);
        assertEquals("its miniature says it", "build", Bays.shapes(state, PHONE).get(0).name);
        // Saved and read back.
        Bays.State back = Bays.decode(Bays.encode(state));
        assertEquals("build", back.bays.get(0).name);
        // A pane closed in it: the window keeps its name.
        assertEquals("build", Bays.remove(state, 2).bays.get(0).name);
    }

    @Test
    public void aNewWindowHasNoNameAndABlankNameClearsOne() {
        Bays.State state = Bays.named(open(1), 0, "logs");
        state = Bays.newBay(state, 9);
        assertEquals(2, state.bays.size());
        assertNull("a new window starts unnamed", state.bays.get(1).name);
        assertEquals("logs", state.bays.get(0).name);
        assertNull(Bays.named(state, 0, "   ").bays.get(0).name);
        assertSame("no such window", state, Bays.named(state, 5, "x"));
    }
}
