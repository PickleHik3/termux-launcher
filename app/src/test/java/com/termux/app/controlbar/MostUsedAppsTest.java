package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The Most-used apps page's ranking: unpinned, opened at least once, count then label, one page. */
public class MostUsedAppsTest {

    private final Map<String, Integer> counts = new HashMap<>();

    private static LauncherAppEntry app(String name) {
        return new LauncherAppEntry(new AppRef("pkg." + name, "pkg." + name + ".Main"), name, null);
    }

    private static String id(LauncherAppEntry entry) {
        return entry.appRef.stableId();
    }

    private List<String> labels(List<LauncherAppEntry> all, Set<String> pinned, int limit) {
        List<String> out = new ArrayList<>();
        for (LauncherAppEntry e : MostUsedApps.rank(all, pinned,
                key -> counts.getOrDefault(key, 0), limit)) out.add(e.label);
        return out;
    }

    @Test public void aMoreOpenedAppComesFirstAndEqualCountsGoByLabel() {
        LauncherAppEntry maps = app("Maps"), clock = app("clock"), mail = app("Mail");
        counts.put(id(maps), 3);
        counts.put(id(clock), 7);
        counts.put(id(mail), 3);
        assertEquals(Arrays.asList("clock", "Mail", "Maps"),
            labels(Arrays.asList(maps, clock, mail), new HashSet<>(), 8));
    }

    @Test public void pinnedAppsAndFolderMembersNeverAppear() {
        LauncherAppEntry pinned = app("Pinned"), inFolder = app("InFolder"), free = app("Free");
        counts.put(id(pinned), 50);
        counts.put(id(inFolder), 40);
        counts.put(id(free), 1);
        Set<String> pins = new HashSet<>(Arrays.asList(id(pinned), id(inFolder)));
        assertEquals(Arrays.asList("Free"), labels(Arrays.asList(pinned, inFolder, free), pins, 8));
    }

    @Test public void noAppOpenedMeansNoPage() {
        assertTrue(labels(Arrays.asList(app("A"), app("B")), new HashSet<>(), 8).isEmpty());
    }

    @Test public void thePageHoldsNoMoreThanTheLimit() {
        List<LauncherAppEntry> all = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            LauncherAppEntry e = app("App" + i);
            counts.put(id(e), 100 - i);
            all.add(e);
        }
        assertEquals(Arrays.asList("App0", "App1", "App2", "App3"), labels(all, new HashSet<>(), 4));
        assertTrue(labels(all, new HashSet<>(), 0).isEmpty());
    }
}
