package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RimColourTest {

    private static final int PRIMARY = 0xFF112233;
    private static final int SECONDARY = 0xFF445566;
    private static final int TERTIARY = 0xFF778899;

    @Test public void aSixDigitHexIsOpaqueAndAnEightDigitOneEndsInItsOpacity() {
        assertEquals(Integer.valueOf(0xFF336699), RimColour.parseHex("#336699"));
        assertEquals(Integer.valueOf(0x80336699), RimColour.parseHex("#33669980"));
        assertEquals(Integer.valueOf(0x00336699), RimColour.parseHex("#33669900"));
        assertEquals(Integer.valueOf(0xFFABCDEF), RimColour.parseHex("  abcdef "));
        assertEquals(Integer.valueOf(0xFFABCDEF), RimColour.parseHex("#AbCdEf"));
    }

    @Test public void anythingElseDoesNotRead() {
        assertNull(RimColour.parseHex(null));
        assertNull(RimColour.parseHex(""));
        assertNull(RimColour.parseHex("#"));
        assertNull(RimColour.parseHex("#12345"));
        assertNull(RimColour.parseHex("#1234567"));
        assertNull(RimColour.parseHex("#123456789"));
        assertNull(RimColour.parseHex("#12345G"));
        assertNull(RimColour.parseHex("red"));
        assertNull(RimColour.storedForHex("nope"));
    }

    @Test public void aColourIsStoredAsSixDigitsAndItsOpacity() {
        assertEquals("#336699FF", RimColour.storedForHex("#336699"));
        assertEquals("#33669980", RimColour.storedForHex("#33669980"));
        assertEquals("#336699FF", RimColour.formatHex(0xFF336699));
        assertEquals("#33669900", RimColour.formatHex(0x00336699));
        assertEquals(Integer.valueOf(0x7F00FF00), RimColour.parseHex(RimColour.formatHex(0x7F00FF00)));
    }

    @Test public void theRolesResolveToTheThemesColours() {
        assertEquals(PRIMARY, RimColour.resolve("primary", PRIMARY, SECONDARY, TERTIARY));
        assertEquals(SECONDARY, RimColour.resolve("secondary", PRIMARY, SECONDARY, TERTIARY));
        assertEquals(TERTIARY, RimColour.resolve("tertiary", PRIMARY, SECONDARY, TERTIARY));
        assertTrue(RimColour.isRole("tertiary"));
        assertFalse(RimColour.isRole("accent"));
    }

    @Test public void aStoreTheMigrationHasNotReachedStillReads() {
        assertEquals(PRIMARY, RimColour.resolve("accent", PRIMARY, SECONDARY, TERTIARY));
        assertEquals(PRIMARY, RimColour.resolve(null, PRIMARY, SECONDARY, TERTIARY));
        assertEquals(PRIMARY, RimColour.resolve("nonsense", PRIMARY, SECONDARY, TERTIARY));
        assertEquals(0xFFFFFFFF, RimColour.resolve("white", PRIMARY, SECONDARY, TERTIARY));
        assertEquals(0xFF42A5F5, RimColour.resolve("blue", PRIMARY, SECONDARY, TERTIARY));
        assertEquals(0x80123456, RimColour.resolve("#12345680", PRIMARY, SECONDARY, TERTIARY));
    }

    @Test public void theOpacityIsTheAlpha() {
        assertEquals(1f, RimColour.opacity(0xFF000000), 0f);
        assertEquals(0f, RimColour.opacity(0x00FFFFFF), 0f);
        assertEquals(128 / 255f, RimColour.opacity(0x80000000), 1e-6f);
    }

    // ---- migration: every old value, the rim on and off

    private static final String[] NAMES = {"white", "red", "orange", "green", "blue"};
    private static final String[] NAMED_HEX = {"#FFFFFFFF", "#EF5350FF", "#FFA726FF", "#66BB6AFF", "#42A5F5FF"};
    private static final String[] NAMED_HEX_OFF = {"#FFFFFF00", "#EF535000", "#FFA72600", "#66BB6A00", "#42A5F500"};

    @Test public void aRimThatWasOnKeepsItsColour() {
        assertEquals("accent becomes the primary role", "primary", RimColour.migrate(true, "accent", PRIMARY));
        assertEquals("nothing stored is the accent", "primary", RimColour.migrate(true, null, PRIMARY));
        for (int i = 0; i < NAMES.length; i++) {
            assertEquals(NAMES[i], NAMED_HEX[i], RimColour.migrate(true, NAMES[i], PRIMARY));
        }
    }

    @Test public void aRimThatWasOffKeepsItsColourAtZeroOpacity() {
        assertEquals("#11223300", RimColour.migrate(false, "accent", PRIMARY));
        assertEquals("#11223300", RimColour.migrate(false, null, PRIMARY));
        for (int i = 0; i < NAMES.length; i++) {
            assertEquals(NAMES[i], NAMED_HEX_OFF[i], RimColour.migrate(false, NAMES[i], PRIMARY));
            assertEquals("no visible rim", 0f, RimColour.opacity(
                RimColour.parseHex(RimColour.migrate(false, NAMES[i], PRIMARY))), 0f);
        }
    }

    @Test public void aValueAlreadyInTheNewFormatIsKeptAndTheMigrationIsIdempotent() {
        assertEquals("secondary", RimColour.migrate(true, "secondary", PRIMARY));
        assertEquals("#33669980", RimColour.migrate(true, "#33669980", PRIMARY));
        assertEquals("a six digit custom is stored with its opacity", "#336699FF",
            RimColour.migrate(true, "#336699", PRIMARY));
        assertEquals("#33669900", RimColour.migrate(false, "#33669980", PRIMARY));
        assertEquals("unreadable text falls to the primary", "primary", RimColour.migrate(true, "weird", PRIMARY));
        for (boolean on : new boolean[] {true, false}) {
            for (String old : new String[] {"accent", "white", "red", "orange", "green", "blue"}) {
                String once = RimColour.migrate(on, old, PRIMARY);
                assertEquals(old + " " + on, once, RimColour.migrate(on, once, PRIMARY));
            }
        }
    }

    @Test public void theLookIsUnchangedByTheMigration() {
        // On: the colour drawn is the one the old name drew; off: the same colour, nothing of it showing.
        for (int i = 0; i < NAMES.length; i++) {
            int before = RimColour.resolve(NAMES[i], PRIMARY, SECONDARY, TERTIARY);
            int after = RimColour.resolve(RimColour.migrate(true, NAMES[i], PRIMARY), PRIMARY, SECONDARY, TERTIARY);
            assertEquals(NAMES[i], before, after);
            int off = RimColour.resolve(RimColour.migrate(false, NAMES[i], PRIMARY), PRIMARY, SECONDARY, TERTIARY);
            assertEquals(NAMES[i], before & 0x00FFFFFF, off & 0x00FFFFFF);
            assertEquals(NAMES[i], 0, off >>> 24);
        }
    }
}
