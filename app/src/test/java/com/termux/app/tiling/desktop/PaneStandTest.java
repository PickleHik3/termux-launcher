package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/** A pane between one stand and another. */
public class PaneStandTest {

    private static PaneStand at(float left, float top, float width, float height) {
        PaneStand stand = new PaneStand();
        stand.box(left, top, width, height);
        return stand;
    }

    /** Every number a stand has goes along: one that is added and forgotten in {@code between} fails here. */
    @Test
    public void halfWayEverythingIsHalfWay() throws Exception {
        PaneStand from = new PaneStand(), to = new PaneStand(), now = new PaneStand();
        float next = 1f;
        for (Field field : PaneStand.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || field.getType() != float.class) continue;
            field.setFloat(from, next);
            field.setFloat(to, next + 10f);
            next += 3f;
        }
        now.between(from, to, 0.5f);
        for (Field field : PaneStand.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || field.getType() != float.class) continue;
            assertEquals(field.getName(), field.getFloat(from) + 5f, field.getFloat(now), 0.001f);
        }
    }

    @Test
    public void aStandMovesWithWhatCutsIt() {
        PaneStand stand = at(10f, 20f, 100f, 200f);
        stand.cut = new float[] {0f, 0f, 90f, 300f, 1f, 2f, 3f, 4f};
        stand.moveBy(5f, -5f);
        assertArrayEquals(new float[] {15f, 15f, 115f, 215f}, stand.edges(), 0f);
        assertArrayEquals("the air past it stays", new float[] {5f, -5f, 95f, 295f, 1f, 2f, 3f, 4f}, stand.cut, 0f);
    }

    @Test
    public void aPaneWholeAtBothEndsIsNeverCut() {
        assertFalse(PaneStand.cutBetween(at(0f, 0f, 100f, 100f), at(50f, 0f, 100f, 100f), 0.5f, 25f, 0f, 125f, 100f,
            new float[PaneStand.CUT]));
    }

    @Test
    public void aPaneAPushCutsStaysCutAllTheWay() {
        PaneStand from = at(0f, 0f, 100f, 100f), to = at(60f, 0f, 100f, 100f);
        to.cut = new float[] {0f, 0f, 120f, 100f, 0f, 0f, 8f, 0f};
        float[] out = new float[PaneStand.CUT];
        assertTrue(PaneStand.cutBetween(from, to, 0.5f, 30f, 0f, 130f, 100f, out));
        assertEquals("half way between its own edge and the box", 110f, out[2], 0f);
        assertEquals("with the air it ends with", 8f, out[6], 0f);
        assertEquals("the side nothing cuts is the pane's own", 0f, out[0], 0f);
    }

    @Test
    public void roundingAloneCutsNothing() {
        PaneStand from = at(0f, 0f, 100f, 100f), to = at(0.6f, 0f, 100f, 100f);
        to.cut = new float[] {0f, 0f, 100.6f, 100f, 0f, 0f, 0f, 0f};
        float[] out = new float[PaneStand.CUT];
        assertTrue(PaneStand.cutBetween(from, to, 0.9f, 1f, 0f, 101f, 100f, out));
        assertEquals("the pane's whole px show", 101f, out[2], 0f);
    }
}
