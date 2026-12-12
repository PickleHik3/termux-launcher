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
public class WindowNamesTest {

    private static final Windows.Metrics PHONE = new Windows.Metrics(400f, 800f, 8f, 1f, 0f, 0f);

    private static List<long[]> tiles(long... ids) {
        List<long[]> out = new ArrayList<>();
        for (long id : ids) out.add(new long[] {id});
        return out;
    }

    private static Windows.State open(long... ids) {
        Windows.State state = null;
        for (int i = 0; i < ids.length; i++) state = Windows.sync(tiles(Arrays.copyOf(ids, i + 1)), state, ids[i], PHONE);
        return state;
    }

    @Test
    public void aNameStaysWithItsWindowThroughSplitsAndASave() {
        Windows.State state = Windows.named(open(1), 0, "  build  ");
        assertEquals("trimmed", "build", state.windows.get(0).name);
        // A second pane splits the window: it is the same window, the name stays.
        state = Windows.sync(tiles(1, 2), state, 2, PHONE);
        assertEquals(1, state.windows.size());
        assertEquals("build", state.windows.get(0).name);
        assertEquals("its miniature says it", "build", Windows.shapes(state, PHONE).get(0).name);
        // Saved and read back.
        Windows.State back = Windows.decode(Windows.encode(state));
        assertEquals("build", back.windows.get(0).name);
        // A pane closed in it: the window keeps its name.
        assertEquals("build", Windows.remove(state, 2).windows.get(0).name);
    }

    @Test
    public void aNewWindowHasNoNameAndABlankNameClearsOne() {
        Windows.State state = Windows.named(open(1), 0, "logs");
        state = Windows.newWindow(state, 9);
        assertEquals(2, state.windows.size());
        assertNull("a new window starts unnamed", state.windows.get(1).name);
        assertEquals("logs", state.windows.get(0).name);
        assertNull(Windows.named(state, 0, "   ").windows.get(0).name);
        assertSame("no such window", state, Windows.named(state, 5, "x"));
    }
}
