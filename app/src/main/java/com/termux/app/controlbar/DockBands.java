package com.termux.app.controlbar;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockRow;

import java.util.List;

/**
 * How tall the Dock's bands are
 * ({@code docs/architecture/dock.md}): the one policy the measure pass ({@link DockPlacement#gridDp},
 * {@link DockButtonRows#layoutDp}), the placing pass ({@code ControlBarView.placeGrid}) and the
 * editor's stage all read, so the room a band is given is the room it is drawn in.
 *
 * <p>A line is as tall as the tallest least height among its items ({@link #leastDp}): a standard
 * item's {@link #STANDARD_DP} for a button, the kind's own for a block, so a smaller item beside a
 * bigger one fills the line. An empty line is a standard item tall. A band of n lines is never less
 * than n standard lines and its gaps, and inside it the lines share its height evenly (a
 * {@link com.termux.app.controlbar.dock.DockGrid} across the row).
 */
public final class DockBands {

    /** A standard item's height, dp: a button's, and an empty line's. */
    public static final float STANDARD_DP = 44f;
    /** The least height of a status item (a reading, the clock, the place chip, the marks), dp. */
    public static final float STATUS_DP = 32f;
    /** The least height of Now playing, dp. */
    public static final float MEDIA_DP = 56f;

    private DockBands() {}

    /** The height of {@code lines} lines of {@code lineDp} with {@code gapDp} between them, dp. */
    public static float linesDp(int lines, float lineDp, float gapDp) {
        int n = Math.max(1, lines);
        return n * lineDp + (n - 1) * gapDp;
    }

    /**
     * One band's height, dp: the tallest least height among the items of its pages, and for a band
     * of more than one line never less than its lines at the standard height. The A-Z letters sharing
     * a line take the line's height; a band holding only them is their thin band.
     */
    public static float bandDp(@NonNull DockRow row, @NonNull DockLayout layout,
                               @NonNull ControlBarPlacement.Place place) {
        float tallest = 0f;
        for (List<DockItem> page : row.pages()) {
            for (DockItem item : page) {
                if (item.isBlock() && item.block() == DockBlock.AZ && !row.holdsOnlyAz()) continue;
                tallest = Math.max(tallest, leastDp(item));
            }
        }
        if (row.lines() <= 1) return tallest > 0f ? tallest : STANDARD_DP;
        return Math.max(tallest, linesDp(row.lines(), STANDARD_DP, DockButtonRows.ROW_GAP_DP));
    }

    /**
     * The least height {@code item} is drawn at, dp: a button's is the standard. Now playing with its
     * scrolling title on one line has no buttons to press and stands as low as any reading.
     */
    public static float leastDp(@NonNull DockItem item) {
        if (item.block() == DockBlock.MEDIA && item.height() <= 1 && item.media().title()) return STATUS_DP;
        return item.isBlock() ? blockRowDp(item.block(), ControlBarPlacement.Place.WORKSPACE) : STANDARD_DP;
    }

    /** The least height of {@code block}, dp; the same in every place. */
    public static float blockRowDp(@NonNull DockBlock block, @NonNull ControlBarPlacement.Place place) {
        switch (block) {
            case PINNED_APPS:
            case FREQUENT_APPS:
                return ControlBarPlacement.HOME_BOTTOM_ROW_DP;
            case MEDIA:
                return MEDIA_DP;
            case AZ:
                return ControlBarPlacement.AZ_ROW_DP;
            default:
                return STATUS_DP;
        }
    }
}
