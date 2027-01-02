package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockRow;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The side Dock's size in landscape: how wide its columns stand. */
public class RailSizeTest {

    private static final float LEAST = RailSize.scale(RailSize.LEAST);

    @Test public void theSmallestAppsColumnIsItsIconsAndTheirAir() {
        assertEquals("68 dp of a two-line row", RailSize.APPS_DP * LEAST, RailSize.columnDp(68f, true, LEAST), 1e-3f);
        assertEquals("a one-line row has none to spare", 44f * LEAST, RailSize.columnDp(44f, true, LEAST), 1e-3f);
        assertEquals("the letters only shrink", 24f * LEAST, RailSize.columnDp(24f, false, LEAST), 1e-3f);
    }

    @Test public void everyStepIsWiderThanTheLastAndFullSizeIsTheRowsOwn() {
        float last = 0f;
        for (int percent = RailSize.LEAST; percent <= RailSize.FULL; percent += RailSize.STEP) {
            float dp = RailSize.columnDp(68f, true, RailSize.scale(percent));
            assertTrue(percent + "%", dp > last);
            last = dp;
        }
        assertEquals(68f, last, 1e-3f);
        assertEquals(24f, RailSize.columnDp(24f, false, 1f), 0f);
    }

    @Test public void biggerIconsTakeTheColumnsAirBeforeTheScreens() {
        assertEquals("they still fit", 68f, RailSize.columnDp(68f, true, 1.5f), 0f);
        assertEquals("a one-line row grows", 66f, RailSize.columnDp(44f, true, 1.5f), 1e-3f);
        assertEquals(36f, RailSize.columnDp(24f, false, 1.5f), 1e-3f);
    }

    /** The column keeps one width on all its pages, so a button on a later one needs its room. */
    @Test public void onlyAColumnOfAppsOnEveryPageGivesUpItsAir() {
        DockItem pins = DockItem.block(DockBlock.PINNED_APPS, 0, 12);
        assertTrue(RailSize.onlyApps(row(Collections.singletonList(pins))));
        assertFalse(RailSize.onlyApps(row(Collections.singletonList(pins),
            Collections.singletonList(DockItem.block(DockBlock.CPU, 0, 12)))));
    }

    @NonNull
    @SafeVarargs
    private static DockRow row(@NonNull List<DockItem>... pages) {
        return new DockRow(Arrays.asList(pages), DockRow.Show.ALWAYS, false);
    }
}
