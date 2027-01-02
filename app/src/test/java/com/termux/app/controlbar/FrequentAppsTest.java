package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import com.termux.app.controlbar.dock.model.FrequentShow;
import com.termux.app.launcher.LauncherEntries;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.model.X11Apps;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** The Frequent apps item: which apps it holds, and that an icon keeps its place as they change. */
public class FrequentAppsTest {

    private final Map<String, Double> mUse = new HashMap<>();

    private LauncherAppEntry used(AppRef ref, String label, double use) {
        mUse.put(ref.stableId(), use);
        return new LauncherAppEntry(ref, label, null);
    }

    private static List<String> labels(List<LauncherAppEntry> apps) {
        return apps.stream().map(app -> app.label).collect(Collectors.toList());
    }

    private List<String> rank(List<LauncherAppEntry> all, FrequentShow show, String... left) {
        return labels(FrequentApps.rank(all, show, new java.util.HashSet<>(Arrays.asList(left)),
            id -> mUse.getOrDefault(id, 0.0), 3));
    }

    @Test public void theMostUsedComeFirstWithoutTheOnesLeftOutOrNeverOpened() {
        LauncherAppEntry mail = used(new AppRef("mail", "Main"), "Mail", 4);
        LauncherAppEntry maps = used(new AppRef("maps", "Main"), "Maps", 9);
        LauncherAppEntry pinned = used(new AppRef("phone", "Main"), "Phone", 50);
        LauncherAppEntry never = used(new AppRef("never", "Main"), "Never", 0);
        LauncherAppEntry clock = used(new AppRef("clock", "Main"), "Clock", 4);
        LauncherAppEntry fourth = used(new AppRef("notes", "Main"), "Notes", 1);
        assertEquals(Arrays.asList("Maps", "Clock", "Mail"),
            rank(Arrays.asList(mail, maps, pinned, never, clock, fourth), FrequentShow.ALL, pinned.appRef.stableId()));
    }

    @Test public void linuxLeavesOutAndroidAppsAndTheLaunchersOwnEntriesAndAllLeavesOutTerminal() {
        LauncherAppEntry gimp = used(X11Apps.ref("gimp"), "GIMP", 1);
        List<LauncherAppEntry> all = Arrays.asList(used(new AppRef("maps", "Main"), "Maps", 9),
            used(LauncherEntries.display(), "Display", 5), used(LauncherEntries.terminal(), "Terminal", 50), gimp);
        assertEquals(Collections.singletonList("GIMP"), rank(all, FrequentShow.LINUX));
        assertEquals(Arrays.asList("Maps", "Display", "GIMP"), rank(all, FrequentShow.ALL));
    }

    private static List<String> arrange(String shown, String ranked, int room) {
        return FrequentApps.arrange(Arrays.asList(shown.split("")), Arrays.asList(ranked.split("")),
            Function.identity(), room);
    }

    @Test public void theIconsFollowARoomThatGrowsOrShrinksAndCloseAGap() {
        assertEquals("more room", Arrays.asList("a", "b", "d", "c"), arrange("ab", "dcba", 4));
        assertEquals("less room: the two most used", Arrays.asList("c", "b"), arrange("abc", "cba", 2));
        assertEquals("one gone, the gap closes", Arrays.asList("a", "c"), arrange("abc", "ca", 3));
        assertEquals("nothing shown before", Arrays.asList("b", "a"), arrange("", "ba", 3));
    }
}
