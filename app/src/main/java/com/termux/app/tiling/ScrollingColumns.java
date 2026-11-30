package com.termux.app.tiling;

import androidx.annotation.NonNull;


import java.util.ArrayList;
import java.util.List;

/**
 * A Workspace's tab groups over its layout: each group's strip of tabs along the top of its shown
 * window ({@link #withTabStrips}). Pure: no Android views.
 */
public final class ScrollingColumns {

    private ScrollingColumns() {}

    /**
     * A tab group's strip: its windows in order, the shown one, and the band along the top of the
     * shown window's frame the window draws its tabs in, in strip coordinates.
     */
    public static final class TabStrip {
        @NonNull public final long[] windows;
        public final long shown;
        public final float left;
        public final float top;
        public final float right;
        public final float bottom;

        public TabStrip(@NonNull long[] windows, long shown, float left, float top, float right, float bottom) {
            this.windows = windows.clone();
            this.shown = shown;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }
    }

    /** A layout with each tab group's strip over the top of its shown window, and the strips. */
    public static final class Tabbed {
        @NonNull public final ScrollingLayoutPolicy.Layout layout;
        @NonNull public final List<TabStrip> strips;

        Tabbed(@NonNull ScrollingLayoutPolicy.Layout layout, @NonNull List<TabStrip> strips) {
            this.layout = layout;
            this.strips = strips;
        }

        /** {@code layout} as it is, with no strips (full screen, maximised). */
        @NonNull
        public static Tabbed none(@NonNull ScrollingLayoutPolicy.Layout layout) {
            return new Tabbed(layout, java.util.Collections.<TabStrip>emptyList());
        }
    }

    /**
     * {@code layout} with a tab strip {@code stripPx} tall over each tab group of {@code workspace}
     * (two windows or more): the shown window keeps its whole place in the row (ADR 0045, Auto
     * keeps tab groups in the row) and the strip is the top of its frame, which draws the tabs as
     * its own top bar, so the group is one shape. The layout's placements are {@code layout}'s.
     */
    @NonNull
    public static Tabbed withTabStrips(@NonNull TilingWorkspace workspace, @NonNull ScrollingLayoutPolicy.Layout layout,
                                       float stripPx) {
        List<TabStrip> strips = null;
        for (TileGroup group : workspace.groups()) {
            if (group.mode() != TileGroup.Mode.TABS || group.windows().size() < 2 || group.active().isMinimised()) continue;
            long shown = group.active().id();
            for (ScrollingLayoutPolicy.Placement p : layout.placements) {
                if (p.windowId != shown) continue;
                if (strips == null) strips = new ArrayList<>();
                float stripBottom = Math.min(p.bottom, p.top + Math.max(0f, stripPx));
                long[] ids = new long[group.windows().size()];
                for (int w = 0; w < ids.length; w++) ids[w] = group.windows().get(w).id();
                strips.add(new TabStrip(ids, shown, p.left, p.top, p.right, stripBottom));
            }
        }
        if (strips == null) return Tabbed.none(layout);
        return new Tabbed(layout, strips);
    }
}
