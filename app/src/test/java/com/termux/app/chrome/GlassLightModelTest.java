package com.termux.app.chrome;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class GlassLightModelTest {
    @Test public void grainAlphaClampsToProductionRange() {
        assertEquals(0, GlassLightModel.grainAlpha(-1));
        assertEquals(30, GlassLightModel.grainAlpha(50));
        assertEquals(60, GlassLightModel.grainAlpha(100));
        assertEquals(60, GlassLightModel.grainAlpha(500));
    }
}
