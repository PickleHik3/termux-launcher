package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The selection's path drops whole parents from the left and says so with a mark. */
public class PathFitTest {

    private static final String[] NAMES = {"Home", "Dock", "Jump"};

    /** One unit a letter; the separator and the mark are 3 and 1. */
    private static float[] widths(String... names) {
        float[] out = new float[names.length];
        for (int i = 0; i < names.length; i++) out[i] = names[i].length();
        return out;
    }

    private static String fit(float available) {
        int first = PathFit.firstShown(widths(NAMES), 3f, 1f, available);
        return PathFit.shown(NAMES, first, "…", " › ");
    }

    @Test public void aPathThatFitsIsShownWhole() {
        assertEquals("Home › Dock › Jump", fit(18f));
        assertEquals("Home › Dock › Jump", fit(100f));
    }

    @Test public void theEarliestParentGoesFirstAndAMarkStandsForIt() {
        assertEquals("… › Dock › Jump", fit(17f));
        assertEquals("… › Dock › Jump", fit(15f));
    }

    @Test public void parentsKeepGoingWholeUntilOnlyTheCurrentNameIsLeft() {
        assertEquals("… › Jump", fit(14f));
        assertEquals("… › Jump", fit(8f));
        assertEquals("… › Jump", fit(2f));
    }

    @Test public void aSingleNameNeverDrops() {
        assertEquals(0, PathFit.firstShown(widths("Home"), 3f, 1f, 1f));
    }
}
