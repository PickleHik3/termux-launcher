package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockRow;

import java.util.ArrayList;
import java.util.List;

/**
 * How the Dock places the layout in front (ADR 0051), pure: the one answer the bar's height (the
 * room both phases read, {@link ControlBarPlacement#thicknessDp}) and the view's placement share.
 *
 * <ul>
 *   <li>{@link Case#UNCHANGED}: the layout's fixed rows (those holding a block or equal to a row
 *   the settings derive) are exactly the derived rows, in order and next to each other, with the
 *   user's button rows only above or under them. The fixed rows keep their own placement.</li>
 *   <li>{@link Case#CHANGED}: anything else. Every row is placed on the layout's grid, top to
 *   bottom, each item at its cells.</li>
 *   <li>{@link Case#EMPTY}: no row shows in the keyboard state asked. No Dock: no room, nothing
 *   drawn, no touch.</li>
 * </ul>
 */
final class DockPlacement {

    enum Case {
        UNCHANGED,
        CHANGED,
        EMPTY
    }

    private DockPlacement() {}

    /**
     * The case of {@code layout} while {@code typing} (or with the keyboard down), where
     * {@code shipped} is the layout of the same kind the settings derive today. No layout, or no
     * derived one to compare against, is today's Dock: {@link Case#UNCHANGED}.
     */
    @NonNull
    static Case caseOf(@Nullable DockLayout layout, @Nullable DockLayout shipped, boolean typing) {
        if (layout == null) return Case.UNCHANGED;
        boolean shows = false;
        for (DockRow row : layout.rows()) {
            if (row.shows(typing) && hasItems(row)) {
                shows = true;
                break;
            }
        }
        if (!shows) return Case.EMPTY;
        if (shipped == null) return Case.UNCHANGED;
        // The derived rows shown in this state, empty ones aside (they draw nothing either way). A
        // row hidden in this state takes no place, so it neither changes the rows compared nor
        // parts them.
        List<DockRow> derived = new ArrayList<>();
        for (DockRow row : shipped.rows()) if (row.shows(typing) && hasItems(row)) derived.add(row);
        List<DockRow> fixed = new ArrayList<>();
        int first = -1;
        int last = -1;
        int index = 0;
        for (DockRow row : layout.rows()) {
            if (!row.shows(typing) || !hasItems(row)) continue;
            if (!DockButtonRows.isButtonRow(row, shipped)) {
                fixed.add(row);
                if (first < 0) first = index;
                last = index;
            }
            index++;
        }
        if (!fixed.equals(derived)) return Case.CHANGED;
        // A user row between two fixed rows has no place in the fixed band.
        if (!fixed.isEmpty() && last - first + 1 != fixed.size()) return Case.CHANGED;
        return Case.UNCHANGED;
    }

    /** Whether any page of {@code row} holds an item. */
    static boolean hasItems(@NonNull DockRow row) {
        for (List<DockItem> page : row.pages()) if (!page.isEmpty()) return true;
        return false;
    }

    /**
     * One row's height on the grid, dp: a row of buttons takes the layout's row height; a row
     * holding a block takes that block's own height as the fixed rows give it (the app deck the
     * Home app row's, the A–Z strip its letters' row, the place chip, marks, readings and search
     * field the status row's), the tallest when it holds several.
     */
    static float rowDp(@NonNull DockRow row, @NonNull DockLayout layout) {
        float blocks = 0f;
        boolean any = false;
        for (List<DockItem> page : row.pages()) {
            for (DockItem item : page) {
                if (!item.isBlock()) continue;
                any = true;
                blocks = Math.max(blocks, blockRowDp(item.block()));
            }
        }
        return any ? blocks : layout.rowHeightDp();
    }

    /** The height a row holding {@code block} takes, dp. */
    static float blockRowDp(@NonNull DockBlock block) {
        switch (block) {
            case PINNED_APPS:
                return ControlBarPlacement.HOME_BOTTOM_ROW_DP;
            case AZ:
                return ControlBarPlacement.AZ_ROW_DP;
            default:
                return ControlBarPlacement.ROW_DP;
        }
    }

    /**
     * The Dock's thickness for a layout placed on its grid while {@code typing}, dp: the card's
     * padding above and under and every row shown with items, edge to edge; 0 when none shows.
     */
    static float gridDp(@NonNull DockLayout layout, boolean typing) {
        float rows = 0f;
        boolean any = false;
        for (DockRow row : layout.rows()) {
            if (!row.shows(typing) || !hasItems(row)) continue;
            any = true;
            rows += rowDp(row, layout);
        }
        return any ? 2 * ControlBarPlacement.PAD_DP + rows : 0f;
    }
}
