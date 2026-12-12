package com.termux.app.launcher.folder;

import androidx.annotation.NonNull;

import com.termux.app.launcher.widget.HomeFolderDensity;

/**
 * How Trmx's dock folder popup lays out its apps: the Home folder popup's grid (the user's Folder
 * density: as many columns as it takes and the screen fits, square cells its width), and a popup
 * at least as wide as Home's, so the title stays on one line beside the gear. Rows beyond what
 * {@code availableHeightDp} holds scroll.
 */
public final class DockFolderPopupGrid {

    /** The share of a cell its icon takes; the rest is the touch room around it. */
    static final float ICON_SHARE = 0.64f;
    /** The most of the screen's height the grid takes before its rows scroll. */
    static final float MAX_HEIGHT_SHARE = 0.45f;

    public final int columns;
    /** Every row the apps fill. */
    public final int rows;
    /** The rows shown at once; the grid scrolls through the rest. */
    public final int visibleRows;
    public final int cellDp;
    public final int iconDp;
    public final int popupWidthDp;

    private DockFolderPopupGrid(int columns, int rows, int visibleRows, int cellDp, int iconDp,
                                int popupWidthDp) {
        this.columns = columns;
        this.rows = rows;
        this.visibleRows = visibleRows;
        this.cellDp = cellDp;
        this.iconDp = iconDp;
        this.popupWidthDp = popupWidthDp;
    }

    /** The grid for {@code apps} apps on a screen {@code screenWidthDp} x {@code screenHeightDp}. */
    @NonNull
    public static DockFolderPopupGrid of(@NonNull HomeFolderDensity density, int apps,
                                         float screenWidthDp, float screenHeightDp) {
        int count = Math.max(1, apps);
        int columns = density.columnsFor(count, screenWidthDp);
        int rows = (count + columns - 1) / columns;
        int cell = density.cellWidthDp;
        int fit = (int) Math.floor(screenHeightDp * MAX_HEIGHT_SHARE / cell);
        int visibleRows = Math.max(1, Math.min(rows, fit));
        int icon = Math.round(cell * ICON_SHARE);
        return new DockFolderPopupGrid(columns, rows, visibleRows, cell, icon,
            density.popupWidthDp(columns));
    }
}
