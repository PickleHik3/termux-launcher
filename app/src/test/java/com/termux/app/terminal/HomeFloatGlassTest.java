package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTrmxLookStore;
import com.termux.app.look.TrmxBlurStops;
import com.termux.app.look.TrmxGlass;
import com.termux.app.look.TrmxLookStore;
import com.termux.app.look.TrmxLooks;
import com.termux.app.look.TrmxProperty;
import com.termux.app.look.TrmxSurface;

import org.junit.Test;

public class HomeFloatGlassTest {

    private final TrmxLookStore store = new StoredTrmxLookStore(new MemoryLookStore());

    @Test
    public void withTrmxOffAFloatWearsTheTerminalGlass() {
        assertEquals(18, HomeFloatGlass.blurDp(null, 18));
        assertEquals(7, HomeFloatGlass.grainPercent(null, 7));
        assertTrue(HomeFloatGlass.wearsGlass(true, false, true));
        assertFalse(HomeFloatGlass.wearsGlass(false, false, true));
    }

    @Test
    public void underTrmxAFloatWearsTheWindowsBlurGrainAndOpacity() {
        store.pick(TrmxLooks.FROSTED, true);
        store.setOwn(TrmxSurface.WINDOWS, TrmxProperty.BLUR, 20);
        store.setOwn(TrmxSurface.WINDOWS, TrmxProperty.OPACITY, 40);
        TrmxGlass.Worn windows = store.wear(com.termux.app.look.Wearer.TILED_WINDOW);
        assertEquals(windows.blurDp, HomeFloatGlass.blurDp(windows, 5));
        assertEquals(TrmxBlurStops.grainPercent(windows.blurDp), HomeFloatGlass.grainPercent(windows, 99));
        assertEquals(Math.round(40 * 255f / 100f), HomeFloatGlass.tintAlpha(windows));
    }

    @Test
    public void underTrmxAFloatWearsGlassEvenAtBlurZeroAndSolid() {
        store.pick(TrmxLooks.SOLID, true);
        store.setOwn(TrmxSurface.WINDOWS, TrmxProperty.BLUR, 0);
        TrmxGlass.Worn windows = store.wear(com.termux.app.look.Wearer.TILED_WINDOW);
        assertEquals(0, HomeFloatGlass.blurDp(windows, 18));
        // The terminal's own gate is off (no blur, no grain); Trmx still dresses the slab.
        assertTrue(HomeFloatGlass.wearsGlass(false, true, true));
        // Off the wallpaper there is no slab to dress.
        assertFalse(HomeFloatGlass.wearsGlass(false, true, false));
    }
}
