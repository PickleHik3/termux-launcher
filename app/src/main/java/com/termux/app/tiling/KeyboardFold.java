package com.termux.app.tiling;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What the windows of a tiled Workspace do while the keyboard is up (#487, Settings › Workspace ›
 * Fold windows into tabs). Off ({@link Mode#SHORTEN}) minimises nothing: every window keeps its
 * place and width and the whole tiling shortens to end at the keyboard's top. On, the default, gives the focused window the whole room above the keyboard; every other window
 * becomes one tab, in the Workspace's order, which the control bar shows in its own row in place of
 * its parts (spec terl-tiling-rework, decision 7), and its frame is hidden at the size it was laid
 * out at, so its content neither resizes nor restarts. A tap on a tab focuses its window, and the
 * fold is worked out again for the new focus.
 *
 * <p>Pure, and worked out at every render from the layout for the room with the keyboard down:
 * nothing it answers is stored, so with the keyboard down ({@link #arrange} answers null) the
 * windows stand exactly as they were laid out. The answer is the fold's state only; a motion
 * between the states is the view's.
 *
 * <p>Coordinates are {@link KeyboardRoom}'s: windows along the strip, x from the strip's start and
 * y from the room's top.
 */
public final class KeyboardFold {

    private static final float EPS = 0.5f;

    /** The switch: fold the other windows into tabs, or shorten every window to end above the keyboard. */
    public enum Mode {
        SHORTEN, FOLD;

        /** The mode the switch names. */
        @NonNull
        public static Mode of(boolean folded) {
            return folded ? FOLD : SHORTEN;
        }
    }

    /** One folded window's tab: its window and its place in the Workspace, from 1. */
    public static final class Tab {
        public final long windowId;
        public final int number;

        public Tab(long windowId, int number) {
            this.windowId = windowId;
            this.number = number;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Tab)) return false;
            Tab that = (Tab) other;
            return windowId == that.windowId && number == that.number;
        }

        @Override
        public int hashCode() {
            return Long.hashCode(windowId) * 31 + number;
        }
    }

    /** The windows as they stand with the keyboard up. */
    public static final class Arranged {
        /** The layout with the focused window's new bounds; every other window keeps its own. */
        @NonNull public final ScrollingLayoutPolicy.Layout layout;
        /** Each covered window's move and clip, by its id: a strip or sliver, or (folded) nothing shown. */
        @NonNull public final Map<Long, KeyboardRoom.Shown> covers;
        /** The folded windows' tabs, in the Workspace's order; empty unless folded. */
        @NonNull public final List<Tab> tabs;

        Arranged(@NonNull ScrollingLayoutPolicy.Layout layout, @NonNull Map<Long, KeyboardRoom.Shown> covers,
                 @NonNull List<Tab> tabs) {
            this.layout = layout;
            this.covers = covers;
            this.tabs = tabs;
        }

        /** Whether the other windows are folded into tabs. */
        public boolean folded() {
            return !tabs.isEmpty();
        }
    }

    private KeyboardFold() {}

    /**
     * {@code layout}, laid out for a room {@code laidHeight} tall, as it stands while the keyboard
     * leaves only {@code visibleBottom} of it, in {@code mode}; the view, {@code viewWidth} wide,
     * shows the strip from {@code scroll}. Null when the keyboard leaves the room whole (it is
     * down), or leaves every window whole, or {@code focused} is not in the layout: the layout
     * then shows as laid out.
     */
    @Nullable
    public static Arranged arrange(@NonNull Mode mode, @NonNull ScrollingLayoutPolicy.Layout layout, long focused,
                                   float scroll, float viewWidth, float laidHeight, float visibleBottom, float gap,
                                   float density) {
        return arrange(mode, layout, focused, scroll, viewWidth, laidHeight, visibleBottom, gap, density, false);
    }

    /** As above, the covered windows' strips showing their titlebar edge ({@code barAtBottom}: the bottom). */
    @Nullable
    public static Arranged arrange(@NonNull Mode mode, @NonNull ScrollingLayoutPolicy.Layout layout, long focused,
                                   float scroll, float viewWidth, float laidHeight, float visibleBottom, float gap,
                                   float density, boolean barAtBottom) {
        if (visibleBottom >= laidHeight - EPS) return null;
        if (mode == Mode.SHORTEN) return shorten(layout, laidHeight, visibleBottom);
        if (layout.placements.size() > 1) {
            Arranged folded = fold(layout, focused, scroll, viewWidth, visibleBottom);
            if (folded != null) return folded;
        }
        KeyboardRoom.Covered covered = KeyboardRoom.over(layout, focused, scroll, viewWidth, visibleBottom, gap,
            density, barAtBottom);
        return covered == null ? null
            : new Arranged(covered.layout, covered.covers, Collections.<Tab>emptyList());
    }

    /** Every placement's top and bottom scaled to the room the keyboard leaves; nothing covered, nothing folded. */
    @NonNull
    private static Arranged shorten(@NonNull ScrollingLayoutPolicy.Layout layout, float laidHeight,
                                    float visibleBottom) {
        float k = Math.max(0f, visibleBottom) / laidHeight;
        List<ScrollingLayoutPolicy.Placement> placements = new ArrayList<>(layout.placements.size());
        for (ScrollingLayoutPolicy.Placement p : layout.placements) {
            placements.add(new ScrollingLayoutPolicy.Placement(p.windowId, p.column, p.row, p.left, p.top * k,
                p.right, p.bottom * k));
        }
        return new Arranged(new ScrollingLayoutPolicy.Layout(placements, layout.stripWidth),
            Collections.<Long, KeyboardRoom.Shown>emptyMap(), Collections.<Tab>emptyList());
    }

    @Nullable
    private static Arranged fold(@NonNull ScrollingLayoutPolicy.Layout layout, long focused, float scroll,
                                 float viewWidth, float visibleBottom) {
        int shown = -1;
        for (int i = 0; i < layout.placements.size(); i++) {
            if (layout.placements.get(i).windowId == focused) shown = i;
        }
        if (shown < 0) return null;
        int count = layout.placements.size() - 1;
        List<ScrollingLayoutPolicy.Placement> placements = new ArrayList<>(layout.placements.size());
        Map<Long, KeyboardRoom.Shown> covers = new HashMap<>();
        List<Tab> tabs = new ArrayList<>(count);
        for (int i = 0; i < layout.placements.size(); i++) {
            ScrollingLayoutPolicy.Placement p = layout.placements.get(i);
            if (i == shown) {
                placements.add(new ScrollingLayoutPolicy.Placement(p.windowId, p.column, p.row, scroll, 0f,
                    scroll + viewWidth, Math.max(0f, visibleBottom)));
                continue;
            }
            placements.add(p);
            // Hidden where it stands, at its own size: moved nowhere and clipped to nothing.
            covers.put(p.windowId, new KeyboardRoom.Shown(p.windowId, p.left, p.top, p.right, p.bottom, 0f, 0f,
                0f, 0f, 0f, 0f));
            tabs.add(new Tab(p.windowId, i + 1));
        }
        return new Arranged(new ScrollingLayoutPolicy.Layout(placements, layout.stripWidth), covers, tabs);
    }
}
