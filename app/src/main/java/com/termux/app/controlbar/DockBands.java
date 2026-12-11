package com.termux.app.controlbar;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockRow;

import java.util.List;

/**
 * How tall the Dock's bands are and how big the Pinned apps grow in them (spec "Rows × columns and
 * tall items"): the one policy the measure pass ({@link DockPlacement#gridDp},
 * {@link DockButtonRows#layoutDp}), the placing pass
 * ({@code ControlBarView.placeGrid}) and the editor's stage all read, so the room a band is given
 * is the room it is drawn in.
 *
 * <p>A line is the layout's row height. A band of n lines is n·line + (n−1)·gap and never less
 * than its tallest block's own height; a one-line band holding a block keeps exactly that block's
 * height, as every block row did before bands. Inside a band the lines share its height evenly (a
 * {@link com.termux.app.controlbar.dock.DockGrid} across the row).
 */
public final class DockBands {

    private DockBands() {}

    /** The height of {@code lines} lines of {@code lineDp} with {@code gapDp} between them, dp. */
    public static float linesDp(int lines, float lineDp, float gapDp) {
        int n = Math.max(1, lines);
        return n * lineDp + (n - 1) * gapDp;
    }

    /**
     * One band's height on the grid, dp: a band of buttons takes its lines at the layout's row
     * height; a band holding a block takes that block's own height (the
     * app deck the Home app row's, the A–Z strip its letters' row, the place chip, marks and
     * readings the status row's), the tallest when it holds several, and a band of more than one
     * line never less than its lines. {@code place} is the Dock's: its top row's height is its own
     * ({@link ControlBarPlacement#topRowDp}).
     */
    public static float bandDp(@NonNull DockRow row, @NonNull DockLayout layout,
                               @NonNull ControlBarPlacement.Place place) {
        float blocks = 0f;
        boolean any = false;
        for (List<DockItem> page : row.pages()) {
            for (DockItem item : page) {
                if (!item.isBlock()) continue;
                // The A-Z item is a line tall like its neighbours; only a row of its own is the thin band.
                if (item.block() == DockBlock.AZ && !row.holdsOnlyAz()) continue;
                any = true;
                blocks = Math.max(blocks, blockRowDp(item.block(), place));
            }
        }
        float lines = linesDp(row.lines(), layout.rowHeightDp(), DockButtonRows.ROW_GAP_DP);
        if (row.lines() <= 1) return any ? blocks : lines;
        return any ? Math.max(blocks, lines) : lines;
    }

    /** The height a one-line row holding {@code block} takes in {@code place}'s Dock, dp. */
    public static float blockRowDp(@NonNull DockBlock block, @NonNull ControlBarPlacement.Place place) {
        switch (block) {
            case PINNED_APPS:
                return ControlBarPlacement.HOME_BOTTOM_ROW_DP;
            case AZ:
                return ControlBarPlacement.AZ_ROW_DP;
            default:
                return ControlBarPlacement.topRowDp(place);
        }
    }

    /**
     * How much the Pinned apps grow in a span {@code spanDp} tall: 1 in a one-line apps row (the
     * Home app row's height), in proportion past it, never smaller. The deck's targets, padding
     * and icons all scale by it, so a two-line apps block draws bigger icons and holds fewer a page.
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
