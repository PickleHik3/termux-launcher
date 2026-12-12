package com.termux.app.launcher.folder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.launcher.widget.HomeFolderDensity;

import org.junit.Test;

/** Trmx's dock folder popup lays its apps out as Home's folder popup does. */
public class DockFolderPopupGridTest {

    @Test public void twoAppsSitSideBySideInAPopupAsWideAsHomes() {
        DockFolderPopupGrid grid = DockFolderPopupGrid.of(HomeFolderDensity.DEFAULT, 2, 411f, 891f);
        assertEquals(2, grid.columns);
        assertEquals(1, grid.rows);
        assertEquals(1, grid.visibleRows);
        assertEquals(HomeFolderDensity.DEFAULT.popupWidthDp(2), grid.popupWidthDp);
        // Wide enough for a one-line title beside the 48dp gear.
        assertTrue(grid.popupWidthDp >= 176);
    }

    @Test public void manyAppsWrapAtTheDensitysColumns() {
        DockFolderPopupGrid grid = DockFolderPopupGrid.of(HomeFolderDensity.DEFAULT, 9, 411f, 891f);
        assertEquals(4, grid.columns);
        assertEquals(3, grid.rows);
        assertEquals(HomeFolderDensity.DEFAULT.cellWidthDp, grid.cellDp);
        assertTrue(grid.iconDp >= 40 && grid.iconDp < grid.cellDp);
    }

    @Test public void aNarrowScreenTakesTheColumnsThatFit() {
        DockFolderPopupGrid grid = DockFolderPopupGrid.of(HomeFolderDensity.DEFAULT, 9, 240f, 891f);
        assertEquals(3, grid.columns);
    }

    @Test public void rowsPastTheScreensShareScroll() {
        // A short (landscape) screen: 40 apps in 4 columns are 10 rows; only some show at once.
        DockFolderPopupGrid grid = DockFolderPopupGrid.of(HomeFolderDensity.DEFAULT, 40, 891f, 411f);
        assertEquals(10, grid.rows);
        assertEquals((int) Math.floor(411f * 0.45f / 76), grid.visibleRows);
    }

    @Test public void anEmptyFolderStillHasOneCell() {
        DockFolderPopupGrid grid = DockFolderPopupGrid.of(HomeFolderDensity.COMPACT, 0, 411f, 891f);
        assertEquals(1, grid.columns);
        assertEquals(1, grid.visibleRows);
    }
}
