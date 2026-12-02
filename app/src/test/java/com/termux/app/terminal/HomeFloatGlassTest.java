package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTerlLookStore;
import com.termux.app.look.TerlBlurStops;
import com.termux.app.look.TerlGlass;
import com.termux.app.look.TerlLookStore;
import com.termux.app.look.TerlLooks;
import com.termux.app.look.TerlProperty;
import com.termux.app.look.TerlSurface;

import org.junit.Test;

public class HomeFloatGlassTest {

    private final TerlLookStore store = new StoredTerlLookStore(new MemoryLookStore());

    @Test
    public void withTerlOffAFloatWearsTheTerminalGlass() {
        assertEquals(18, HomeFloatGlass.blurDp(null, 18));
        assertEquals(7, HomeFloatGlass.grainPercent(null, 7));
        assertTrue(HomeFloatGlass.wearsGlass(true, false, true));
        assertFalse(HomeFloatGlass.wearsGlass(false, false, true));
    }

    @Test
    public void underTerlAFloatWearsTheWindowsBlurGrainAndOpacity() {
        store.pick(TerlLooks.FROSTED, true);
        store.setOwn(TerlSurface.WINDOWS, TerlProperty.BLUR, 20);
        store.setOwn(TerlSurface.WINDOWS, TerlProperty.OPACITY, 40);
        TerlGlass.Worn windows = TerlGlass.resolve(TerlSurface.WINDOWS, store);
        assertEquals(windows.blurDp, HomeFloatGlass.blurDp(windows, 5));
        assertEquals(TerlBlurStops.grainPercent(windows.blurDp), HomeFloatGlass.grainPercent(windows, 99));
        assertEquals(Math.round(40 * 255f / 100f), HomeFloatGlass.tintAlpha(windows));
    }

    @Test
    public void underTerlAFloatWearsGlassEvenAtBlurZeroAndSolid() {
        store.pick(TerlLooks.SOLID, true);
        store.setOwn(TerlSurface.WINDOWS, TerlProperty.BLUR, 0);
        TerlGlass.Worn windows = TerlGlass.resolve(TerlSurface.WINDOWS, store);
        assertEquals(0, HomeFloatGlass.blurDp(windows, 18));
        // The terminal's own gate is off (no blur, no grain); Terl still dresses the slab.
        assertTrue(HomeFloatGlass.wearsGlass(false, true, true));
        // Off the wallpaper there is no slab to dress.
        assertFalse(HomeFloatGlass.wearsGlass(false, true, false));
    }
}
