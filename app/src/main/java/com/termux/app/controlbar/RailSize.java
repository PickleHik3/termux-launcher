package com.termux.app.controlbar;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.util.List;

/**
 * How big the side Dock stands in landscape ({@code bar.rail_size}), pure. Everything on it is drawn
 * at one scale. A column of apps is wider than its icons at full size, so a smaller Dock takes that
 * air first and a bigger one grows into it: the smallest is a thin strip, not a wide one of small icons.
 */
public final class RailSize {

    public static final int LEAST = TERMUX_APP.MIN_TRMX_BAR_RAIL_SIZE;
    public static final int FULL = TERMUX_APP.DEFAULT_VALUE_TRMX_BAR_RAIL_SIZE;
    public static final int MOST = TERMUX_APP.MAX_TRMX_BAR_RAIL_SIZE;
    public static final int STEP = TERMUX_APP.STEP_TRMX_BAR_RAIL_SIZE;

    /** The width a column of apps needs at full size, dp: an icon and the air beside it. */
    static final float APPS_DP = ToolDrawer.PINNED_ICON_DP + 14f;

    /** The least the A-Z letters are drawn at: smaller, they could not be read. */
    private static final float LEAST_LETTERS = 0.8f;

    private RailSize() {}

    /** What the A-Z letters are drawn at beside a Dock drawn at {@code scale}. */
    static float letterScale(float scale) {
        return Math.max(LEAST_LETTERS, scale);
    }

    /** The scale of {@code percent}, held to the setting's range. */
    public static float scale(int percent) {
        return Math.max(LEAST, Math.min(MOST, percent)) / 100f;
    }

    /**
     * How wide a column stands on the screen at {@code scale}, dp: {@code fullDp} at full size, all
     * of it scaled but the spare air of a column that holds {@code onlyApps}.
     */
    static float columnDp(float fullDp, boolean onlyApps, float scale) {
        float needs = Math.min(fullDp, APPS_DP);
        if (!onlyApps) return fullDp * scale;
        if (scale >= 1f) return Math.max(fullDp, needs * scale);
        float least = LEAST / 100f;
        return needs * scale + (fullDp - needs) * Math.max(0f, scale - least) / (1f - least);
    }

    /** Whether {@code row}, a column of the side Dock, holds apps and nothing else on any of its pages. */
    static boolean onlyApps(@NonNull DockRow row) {
        boolean apps = false;
        for (List<DockItem> page : row.pages()) {
            for (DockItem item : page) {
                if (item.block() != DockBlock.PINNED_APPS && item.block() != DockBlock.FREQUENT_APPS) return false;
                apps = true;
            }
        }
        return apps;
    }
}
