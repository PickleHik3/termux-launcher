package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import org.junit.Test;

/**
 * Review P1 (feat/bend-every-surface): every Live glass bends, and a policy event dresses them all
 * again in one frame; a program compiled per dress cost about 10 ms each. A surface keeps its own.
 */
public class KeptProgramsTest {

    private int made;

    private Object make() {
        made++;
        return new Object();
    }

    @Test
    public void aSurfaceDressedAgainKeepsItsProgram() {
        KeptPrograms<Object> kept = new KeptPrograms<>();
        Object surface = new Object();
        Object first = kept.programFor(surface, 2.625f, this::make);
        assertSame(first, kept.programFor(surface, 2.625f, this::make));
        assertSame(first, kept.programFor(surface, 2.625f, this::make));
        assertEquals("compiled once", 1, made);
    }

    @Test
    public void anotherSurfaceOrDensityMakesItsOwn() {
        KeptPrograms<Object> kept = new KeptPrograms<>();
        Object bar = new Object();
        Object sheet = new Object();
        Object barProgram = kept.programFor(bar, 2.625f, this::make);
        assertNotSame(barProgram, kept.programFor(sheet, 2.625f, this::make));
        assertNotSame("a new density is a new scale", barProgram, kept.programFor(bar, 3f, this::make));
        assertEquals(3, made);
    }

    @Test
    public void aPhoneThatRunsNoneIsNotAskedAgain() {
        KeptPrograms<Object> kept = new KeptPrograms<>();
        Object surface = new Object();
        assertNull(kept.programFor(surface, 2f, () -> { made++; return null; }));
        assertNull(kept.programFor(surface, 2f, () -> { made++; return null; }));
        assertEquals(1, made);
    }
}
