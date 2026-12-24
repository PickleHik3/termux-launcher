package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.chrome.GlassRefraction;

import org.junit.Test;

public class AppDrawerPillGlassTest {

    @Test
    public void onlyTheConcaveGlassWithFancierGlassBends() {
        GlassRefraction.Look fancier = GlassRefraction.Look.DEFAULT;
        int tint = 0x66000000;
        assertNull("the switch's glass", AppDrawerPillGlass.refractionFor(false, fancier, tint));
        assertNull("Fancier Glass off", AppDrawerPillGlass.refractionFor(true, null, tint));
        GlassRefraction.Look concave = AppDrawerPillGlass.refractionFor(true, fancier, tint);
        assertTrue(concave.concave);
        assertEquals("the look itself, sunk", fancier.withConcave(true), concave);
    }
}
