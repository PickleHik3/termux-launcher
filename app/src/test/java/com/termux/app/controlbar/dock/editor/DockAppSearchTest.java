package com.termux.app.controlbar.dock.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** App…'s search over the drawer's apps. */
public class DockAppSearchTest {

    private static final class App implements DockAppSearch.Named {
        final String label;
        final String pkg;

        App(String label, String pkg) {
            this.label = label;
            this.pkg = pkg;
        }

        @NonNull @Override public String label() { return label; }
        @NonNull @Override public String packageName() { return pkg; }
    }

    private static final List<App> ALL = Arrays.asList(new App("Calendar", "com.google.android.calendar"),
        new App("Cortex Arch (experiment)", "com.termux.x11app"), new App("Firefox", "org.mozilla.firefox"),
        new App("GNU Image Manipulation Program", "com.termux.x11app"));

    private static List<String> labels(List<App> apps) {
        List<String> out = new ArrayList<>();
        for (App app : apps) out.add(app.label);
        return out;
    }

    @Test
    public void noQueryKeepsEveryAppInItsOrder() {
        assertEquals(labels(ALL), labels(DockAppSearch.matching(ALL, null)));
        assertEquals(labels(ALL), labels(DockAppSearch.matching(ALL, "   ")));
    }

    @Test
    public void aWordKeepsTheAppsWithANameWordItStarts() {
        assertEquals(Arrays.asList("Cortex Arch (experiment)"), labels(DockAppSearch.matching(ALL, "arch")));
        assertEquals(Arrays.asList("Cortex Arch (experiment)"), labels(DockAppSearch.matching(ALL, "exper")));
        assertEquals("not from inside a word", Arrays.asList(), labels(DockAppSearch.matching(ALL, "endar")));
        assertEquals("nor from inside a package part", Arrays.asList(), labels(DockAppSearch.matching(ALL, "zilla")));
    }

    @Test
    public void everyWordMustMatchAndThePackageCountsToo() {
        assertEquals(Arrays.asList("GNU Image Manipulation Program"), labels(DockAppSearch.matching(ALL, "gnu image")));
        assertEquals(Arrays.asList("Firefox"), labels(DockAppSearch.matching(ALL, "mozilla")));
        assertEquals("case does not matter", Arrays.asList("Firefox"), labels(DockAppSearch.matching(ALL, "FIRE")));
    }

    @Test
    public void aWordStartsAfterAnythingButALetterOrDigit() {
        assertTrue(DockAppSearch.startsAWord("cortex arch (experiment)", "exp"));
        assertTrue(DockAppSearch.startsAWord("org.mozilla", "mozilla"));
        assertFalse(DockAppSearch.startsAWord("calendar", "lend"));
    }
}
