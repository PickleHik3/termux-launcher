package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The picker narrowed to one app for the App menu's Widgets row. */
public class WidgetCatalogFilterTest {

    private static WidgetAppGroup group(long serial, String pkg) {
        return new WidgetAppGroup(serial, pkg, pkg, null, new ArrayList<>());
    }

    @Test
    public void noPackage_keepsEveryApp() {
        List<WidgetAppGroup> all = Arrays.asList(group(0, "a"), group(0, "b"));
        assertSame(all, WidgetCatalogFilter.onlyPackage(all, null));
        assertSame(all, WidgetCatalogFilter.onlyPackage(all, ""));
    }

    @Test
    public void aPackage_keepsOnlyItsGroupsAcrossProfiles() {
        WidgetAppGroup mine = group(0, "b");
        WidgetAppGroup work = group(10, "b");
        List<WidgetAppGroup> kept = WidgetCatalogFilter.onlyPackage(
            Arrays.asList(group(0, "a"), mine, work, group(0, "c")), "b");
        assertEquals(Arrays.asList(mine, work), kept);
    }

    @Test
    public void anAppWithNoWidgets_givesAnEmptyList() {
        assertTrue(WidgetCatalogFilter.onlyPackage(
            Collections.singletonList(group(0, "a")), "z").isEmpty());
    }
}
