package com.termux.app.controlbar;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockRow;

import java.util.List;

/**
 * How tall the Dock's bands are and how big the Pinned apps grow in them (spec
 * {@code dock-canvas-2026-12-11}): the one policy the measure pass ({@link DockPlacement#gridDp},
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

    /** The least height {@code item} is drawn at, dp: a button's is the standard. */
    public static float leastDp(@NonNull DockItem item) {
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

    /**
     * How much the Pinned apps grow in a span {@code spanDp} tall: 1 in a one-line apps row (the
     * Home app row's height), in proportion past it, never smaller. The deck's targets, padding
     * and icons all scale by it. Only a tall block too short for rows of icons draws that way: a
     * block that holds a row a line keeps the one-line size ({@link AppDeckLayout#rowsFor}).
     */
    public static float appsScale(float spanDp) {
        if (!(spanDp > 0f)) return 1f;
        return Math.max(1f, spanDp / ControlBarPlacement.HOME_BOTTOM_ROW_DP);
    }

    /**
     * The Pinned apps' scale for a block {@code lines} lines tall drawn in a span {@code spanDp}
     * tall: exactly 1 for a one-line block whatever its span, so a one-line deck renders and holds
     * the art it always has; {@link #appsScale(float)} for a taller one.
     */
    public static float appsScale(int lines, float spanDp) {
        return lines <= 1 ? 1f : appsScale(spanDp);
    }
}
