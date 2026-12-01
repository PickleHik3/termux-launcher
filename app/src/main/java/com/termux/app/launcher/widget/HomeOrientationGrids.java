package com.termux.app.launcher.widget;

import androidx.annotation.NonNull;

/**
 * Home's grid in each orientation (ADR 0020 §13): portrait's columns and rows, and landscape's
 * own where the user set them. An axis landscape has not set follows portrait, held to portrait's
 * caps as before, so an install that never set one draws exactly the grid it drew when one grid
 * served both orientations. An axis landscape holds is held to landscape's caps.
 *
 * <p>The widgets keep one layout, portrait's. When the two grids come out the same, landscape
 * wears that layout as it is, and an edit made turned is an edit of it. When they differ,
 * landscape is portrait's layout reflowed into its grid ({@link WidgetGridReflow}), worked out on
 * the turn, and the turn back puts portrait's layout back as it stood.
 */
public final class HomeOrientationGrids {
    public final int portraitColumns;
    public final int portraitRows;
    /** Landscape's own columns, or 0 while they follow portrait's. */
    public final int landscapeColumns;
    /** Landscape's own rows, or 0 while they follow portrait's. */
    public final int landscapeRows;

    public HomeOrientationGrids(int portraitColumns, int portraitRows, int landscapeColumns,
                                int landscapeRows) {
        this.portraitColumns = portraitColumns;
        this.portraitRows = portraitRows;
        this.landscapeColumns = Math.max(0, landscapeColumns);
        this.landscapeRows = Math.max(0, landscapeRows);
    }

    /** The columns asked for in this orientation, before any cap. */
    public int wantedColumns(boolean landscape) {
        return landscape && landscapeColumns > 0 ? landscapeColumns : portraitColumns;
    }

    /** The rows asked for in this orientation, before any cap. */
    public int wantedRows(boolean landscape) {
        return landscape && landscapeRows > 0 ? landscapeRows : portraitRows;
    }

    /**
     * The caps the grid on screen is held to: portrait's upright; turned, landscape's on an axis
     * landscape holds and portrait's on one that follows portrait.
     */
    @NonNull
    public WidgetGridCaps drawCaps(boolean landscape, @NonNull WidgetGridCaps portraitCaps,
                                   @NonNull WidgetGridCaps landscapeCaps) {
        if (!landscape || (landscapeColumns <= 0 && landscapeRows <= 0)) return portraitCaps;
        if (landscapeColumns > 0 && landscapeRows > 0) return landscapeCaps;
        return WidgetGridCaps.of(
            landscapeColumns > 0 ? landscapeCaps.maxColumns : portraitCaps.maxColumns,
            landscapeRows > 0 ? landscapeCaps.maxRows : portraitCaps.maxRows);
    }

    /** The columns drawn in this orientation. */
    public int drawnColumns(boolean landscape, @NonNull WidgetGridCaps portraitCaps,
                            @NonNull WidgetGridCaps landscapeCaps) {
        return drawCaps(landscape, portraitCaps, landscapeCaps)
            .clampColumns(wantedColumns(landscape));
    }

    /** The rows drawn in this orientation. */
    public int drawnRows(boolean landscape, @NonNull WidgetGridCaps portraitCaps,
                         @NonNull WidgetGridCaps landscapeCaps) {
        return drawCaps(landscape, portraitCaps, landscapeCaps).clampRows(wantedRows(landscape));
    }

    /**
     * Whether landscape draws the grid portrait does, and so wears portrait's layout as it is
     * rather than a reflow of it.
     */
    public boolean landscapeSharesPortrait(@NonNull WidgetGridCaps portraitCaps,
                                           @NonNull WidgetGridCaps landscapeCaps) {
        return drawnColumns(true, portraitCaps, landscapeCaps)
                == drawnColumns(false, portraitCaps, landscapeCaps)
            && drawnRows(true, portraitCaps, landscapeCaps)
                == drawnRows(false, portraitCaps, landscapeCaps);
    }

    @Override public boolean equals(Object other) {
        if (!(other instanceof HomeOrientationGrids)) return false;
        HomeOrientationGrids that = (HomeOrientationGrids) other;
        return portraitColumns == that.portraitColumns && portraitRows == that.portraitRows
            && landscapeColumns == that.landscapeColumns && landscapeRows == that.landscapeRows;
    }

    @Override public int hashCode() {
        return ((portraitColumns * 31 + portraitRows) * 31 + landscapeColumns) * 31 + landscapeRows;
    }
}
