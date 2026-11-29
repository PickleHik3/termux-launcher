package com.termux.app.tiling;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * How a Workspace arranges its tiles: Auto, the one layout (ADR 0045), a sideways row of columns
 * (a column one window, two stacked, or a tab group). The stack model records it so the saved
 * form names it; the geometry is {@link ScrollingLayoutPolicy}'s and {@link AutoPlacement}'s.
 */
public enum WorkspaceLayout {
    /** Columns side by side, with tab groups standing in the row like a column. */
    AUTO("auto");

    /** The word an older build wrote for the scrolling layout; read as Auto with its state kept. */
    public static final String SCROLLING_KEY = "scrolling";
    /** The word an older build wrote for the split-tree layout; read as Auto, its tree dropped. */
    public static final String DWINDLE_KEY = "dwindle";

    /** The word the saved form writes. */
    @NonNull public final String key;

    WorkspaceLayout(@NonNull String key) {
        this.key = key;
    }

    /** The layout a saved form names: Auto, whatever the word ({@code scrolling}, {@code dwindle}, {@code auto}, other). */
    @NonNull
    public static WorkspaceLayout fromKey(@Nullable String key) {
        return AUTO;
    }

    /**
     * Whether a Workspace saved under {@code key} must drop its layout state and lay its columns
     * out afresh from its groups: a Dwindle tree means nothing to Auto. Its groups (tiles, tab
     * groups) are kept as they are; each becomes a column at the opened width.
     */
    public static boolean needsResync(@Nullable String key) {
        return DWINDLE_KEY.equals(key);
    }
}
