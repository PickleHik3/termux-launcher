package com.termux.app.launcher.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

public class HiddenAppsListTest {

    private static LauncherAppEntry entry(String pkg, String label) {
        return new LauncherAppEntry(new AppRef(pkg, "Main"), label, null);
    }

    @Test
    public void keepsOnlyHiddenEntriesSortedByLabel() {
        LauncherAppEntry zed = entry("p.zed", "Zed");
        LauncherAppEntry alpha = entry("p.alpha", "alpha");
        LauncherAppEntry shown = entry("p.shown", "Shown");
        List<LauncherAppEntry> hidden = HiddenAppsList.hiddenEntries(
            Arrays.asList(zed, shown, alpha),
            new HashSet<>(Arrays.asList(zed.appRef.stableId(), alpha.appRef.stableId())));
        assertEquals(Arrays.asList(alpha, zed), hidden);
    }

    @Test
    public void nothingHiddenGivesEmptyList() {
        assertTrue(HiddenAppsList.hiddenEntries(
            Collections.singletonList(entry("p.a", "A")), Collections.<String>emptySet()).isEmpty());
    }
}
