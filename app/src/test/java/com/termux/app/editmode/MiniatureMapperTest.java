package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.things.Thing;

import org.junit.Test;

/** The one mapper between the desktop's coordinates and the screen's. */
public class MiniatureMapperTest {

    @Test
    public void isTheIdentityAtRest() {
        MiniatureMapper map = new MiniatureMapper();
        assertEquals(123f, map.toScreenX(123f), 0f);
        assertEquals(45f, map.toDesktopY(45f), 0f);
        map.set(0.5f, 540f, 63f, 0f, 100f);
        map.reset();
        assertEquals(1f, map.scale(), 0f);
        assertEquals(700f, map.toScreenY(700f), 0f);
    }

    @Test
    public void scalesAboutThePivotThenTranslates() {
        MiniatureMapper map = new MiniatureMapper();
        map.set(0.5f, 540f, 63f, 0f, 100f);
        // The pivot (the shell's top centre) lands only the translation away.
        assertEquals(540f, map.toScreenX(540f), 0f);
        assertEquals(163f, map.toScreenY(63f), 0f);
        // A point 400 px right and 1000 px down of it lands half as far.
        assertEquals(740f, map.toScreenX(940f), 0f);
        assertEquals(663f, map.toScreenY(1063f), 0f);
    }

    @Test
    public void touchesComeBackToWhereTheyStandOnTheDesktop() {
        MiniatureMapper map = new MiniatureMapper();
        map.set(0.55f, 540f, 63f, 12f, 140f);
        for (float x : new float[] {0f, 333f, 1079f}) {
            assertEquals(x, map.toDesktopX(map.toScreenX(x)), 0.01f);
            assertEquals(x, map.toDesktopY(map.toScreenY(x)), 0.01f);
        }
    }

    @Test
    public void mapsBoxesOutAndGrowsSmallTargetsToTheLeastSize() {
        MiniatureMapper map = new MiniatureMapper();
        map.set(0.5f, 540f, 0f, 0f, 0f);
        Thing.Box status = new Thing.Box(0, 0, 1080, 40);
        Thing.Box onScreen = map.toScreen(status);
        assertEquals(new Thing.Box(270, 0, 810, 20), onScreen);
        assertNull(map.toScreen((Thing.Box) null));
        // 20 px on screen, grown to 44: a press 30 px down still touches it.
        assertTrue(map.touches(status, 500f, 30f, 44f));
        assertFalse(map.touches(status, 500f, 40f, 44f));
        assertFalse(map.touches(status, 200f, 10f, 44f));
    }
}
