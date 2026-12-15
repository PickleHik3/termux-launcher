package com.termux.app.launcher.drawer;

import androidx.annotation.NonNull;

/** Immutable page and cell geometry for the horizontal drawer. */
public final class AppDrawerHorizontalGridMetrics {

    public static final int MIN_ROWS = 2;
    /** Largest explicit row preference; AUTO remains bounded by the usable page height. */
    public static final int MAX_ROWS = 6;

    public final int columns;
    public final int rows;
    public final int itemsPerPage;
    public final float usablePageWidthPx;
    public final float usablePageHeightPx;
    public final float cellWidthPx;
    public final float iconPx;
    public final float rowHeightPx;

    private AppDrawerHorizontalGridMetrics(int columns, int rows, float usablePageWidthPx,
                                           float usablePageHeightPx, float cellWidthPx,
                                           float iconPx, float rowHeightPx) {
        this.columns = columns;
        this.rows = rows;
        this.itemsPerPage = Math.max(1, columns * rows);
        this.usablePageWidthPx = usablePageWidthPx;
        this.usablePageHeightPx = usablePageHeightPx;
        this.cellWidthPx = cellWidthPx;
        this.iconPx = iconPx;
        this.rowHeightPx = rowHeightPx;
    }

    /** Value equality, so a re-resolve of unchanged inputs can be told from a real change. */
    @Override public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof AppDrawerHorizontalGridMetrics)) return false;
        AppDrawerHorizontalGridMetrics m = (AppDrawerHorizontalGridMetrics) o;
        return columns == m.columns && rows == m.rows && itemsPerPage == m.itemsPerPage
            && Float.compare(usablePageWidthPx, m.usablePageWidthPx) == 0
            && Float.compare(usablePageHeightPx, m.usablePageHeightPx) == 0
            && Float.compare(cellWidthPx, m.cellWidthPx) == 0
            && Float.compare(iconPx, m.iconPx) == 0
            && Float.compare(rowHeightPx, m.rowHeightPx) == 0;
    }

    @Override public int hashCode() {
        return java.util.Arrays.hashCode(new float[] {
            columns, rows, itemsPerPage, usablePageWidthPx, usablePageHeightPx, cellWidthPx,
            iconPx, rowHeightPx});
    }

    /**
     * Resolves full-width page geometry from the pager's already-reserved usable bounds.
     * Requested columns/rows are independent preferences; zero means AUTO.
     */
    @NonNull
    public static AppDrawerHorizontalGridMetrics resolve(float usableWidthPx,
                                                         float usableHeightPx,
                                                         float density,
                                                         float labelHeightPx,
                                                         int requestedColumns,
                                                         int requestedRows) {
        return resolve(usableWidthPx, usableHeightPx, density, labelHeightPx, requestedColumns,
            requestedRows, 0);
    }

    @NonNull
    public static AppDrawerHorizontalGridMetrics resolve(float usableWidthPx,
                                                         float usableHeightPx,
                                                         float density,
                                                         float labelHeightPx,
                                                         int requestedColumns,
                                                         int requestedRows,
                                                         int requestedIconDp) {
        float width = Math.max(0f, finiteOrZero(usableWidthPx));
        float height = Math.max(0f, finiteOrZero(usableHeightPx));
        AppDrawerGridMetrics cells = AppDrawerGridMetrics.resolve(width, density,
            labelHeightPx, requestedColumns, requestedIconDp);
        float naturalRowHeight = Math.max(1f, finiteOrOne(cells.rowHeightPx));
        int rows;
        if (requestedRows == 0) {
            rows = Math.max(1, (int) Math.floor(height / naturalRowHeight));
        } else {
            // Chosen rows are bounded by what fits a row of the Automatic icon, so a larger icon
            // shrinks to the rows asked for (below) instead of taking rows away.
            AppDrawerGridMetrics autoIcon = requestedIconDp == 0 ? cells
                : AppDrawerGridMetrics.resolve(width, density, labelHeightPx, requestedColumns, 0);
            int physicallyFit = Math.max(1, (int) Math.floor(
                height / Math.max(1f, finiteOrOne(autoIcon.rowHeightPx))));
            int explicit = Math.max(MIN_ROWS, Math.min(MAX_ROWS, requestedRows));
            rows = Math.max(1, Math.min(explicit, physicallyFit));
        }
        // The rows share the page's height: the leftover under a whole row spreads between them
        // instead of collecting under the last one. A height shorter than one row gives that row
        // the height there is and relies on clipping; no height keeps the natural row.
        float rowHeight = height > 0f ? height / rows : naturalRowHeight;
        return new AppDrawerHorizontalGridMetrics(cells.columns, rows, width, height,
            cells.cellWidthPx, Math.min(cells.iconPx,
                Math.max(0f, rowHeight - Math.max(0f, labelHeightPx)
                    - (AppDrawerGridMetrics.rowTopPx(density)
                        + AppDrawerGridMetrics.LABEL_GAP_DP * (density > 0f ? density : 1f)
                        + AppDrawerGridMetrics.rowBottomPx(density)))), rowHeight);
    }

    private static float finiteOrZero(float value) {
        return Float.isNaN(value) || Float.isInfinite(value) ? 0f : value;
    }

    private static float finiteOrOne(float value) {
        return Float.isNaN(value) || Float.isInfinite(value) ? 1f : value;
    }
}
