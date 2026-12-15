package com.termux.app.launcher.az;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.az.AzScrubGesture.Bounds;
import com.termux.app.place.PlaceLayout.Edge;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** The fan's state: letter, ranked matches, page and focus, with no view in the way. */
public class AzStripMatchesTest {

    private static final float DENSITY = 2.75f;

    private static final class Catalogue implements AzStripMatches.Source {
        boolean ready = true;
        int count = 20;
        int ranked;

        @Override public boolean ready() {
            return ready;
        }

        @NonNull
        @Override public List<LauncherAppEntry> ranked(char letter) {
            ranked++;
            List<LauncherAppEntry> out = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                out.add(new LauncherAppEntry(new AppRef("com.example." + letter + i, "Main"), letter + "pp " + i, null));
            }
            return out;
        }
    }

    private static AzFloatingStripPolicy.Strip strip(int count) {
        return AzFloatingStripPolicy.layout(Edge.BOTTOM, new Bounds(0f, 800f, 1080f, 860f),
            new Bounds(0f, 0f, 1080f, 2000f), 540f, 830f, count, DENSITY);
    }

    @Test
    public void aColdCatalogueHasNothingToShowAndKeepsNoLetter() {
        Catalogue catalogue = new Catalogue();
        catalogue.ready = false;
        AzStripMatches matches = new AzStripMatches(catalogue);
        assertFalse(matches.preview('a', 6));
        assertFalse(matches.hasMatches());
        assertEquals(0, catalogue.ranked);
    }

    @Test
    public void aLetterShowsOnePageOfItsMatchesInSlotOrder() {
        AzStripMatches matches = new AzStripMatches(new Catalogue());
        assertTrue(matches.preview('b', 6));
        assertEquals(6, matches.visible().size());
        assertEquals("Bpp 0", matches.visible().get(0).label);
        assertEquals(4, matches.pageCount());
    }

    @Test
    public void pagingWrapsAndAnotherLetterStartsOnPageOne() {
        AzStripMatches matches = new AzStripMatches(new Catalogue());
        matches.preview('b', 6);
        assertTrue(matches.pageBy(1));
        assertEquals(1, matches.pageIndex());
        assertTrue(matches.pageBy(-2));
        assertEquals(3, matches.pageIndex());
        matches.preview('c', 6);
        assertEquals(0, matches.pageIndex());
    }

    @Test
    public void aSinglePageDoesNotTurn() {
        Catalogue catalogue = new Catalogue();
        catalogue.count = 3;
        AzStripMatches matches = new AzStripMatches(catalogue);
        matches.preview('a', 6);
        assertFalse(matches.pageBy(1));
        assertEquals(0, matches.pageIndex());
    }

    @Test
    public void aLetterIsWarmedOncePerTouch() {
        Catalogue catalogue = new Catalogue();
        AzStripMatches matches = new AzStripMatches(catalogue);
        assertEquals(6, matches.warm('a', 6).size());
        assertTrue(matches.warm('A', 6).isEmpty());
        assertEquals(6, matches.warm('b', 6).size());
        matches.endWarm();
        assertEquals(6, matches.warm('b', 6).size());
    }

    @Test
    public void pickNamesTheSlotUnderTheFingerAndClearsOffTheFan() {
        AzStripMatches matches = new AzStripMatches(new Catalogue());
        matches.preview('a', 6);
        AzFloatingStripPolicy.Strip strip = strip(6);
        matches.setGeometry(strip);
        AzStripMatches.Pick on = matches.pick(strip.slotCenterX(2), (strip.top + strip.bottom) / 2f, DENSITY);
        assertEquals(2, on.slot);
        assertEquals(2, matches.focusedSlot());
        assertTrue(on.entry != null);
        assertEquals(strip.top, on.iconTop, 0.01f);
        AzStripMatches.Pick off = matches.pick(strip.slotCenterX(2), strip.bottom + 600f, DENSITY);
        assertEquals(-1, off.slot);
        assertNull(off.entry);
        assertEquals(-1, matches.focusedSlot());
    }

    @Test
    public void clearForgetsTheFan() {
        AzStripMatches matches = new AzStripMatches(new Catalogue());
        matches.preview('a', 6);
        matches.clear();
        assertFalse(matches.hasMatches());
        assertTrue(matches.visible().isEmpty());
    }
}
