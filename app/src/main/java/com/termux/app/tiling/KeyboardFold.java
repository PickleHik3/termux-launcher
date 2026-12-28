package com.termux.app.tiling;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Fold panes into tabs (#487, Settings › Workspace and edit mode's Shape card; spec
 * dock-folders-workspace-view-2026-12-16). On ({@link Mode#FOLD}), with the keyboard up or down,
 * a Workspace of two or more panes gives the focused pane the whole room; every pane, the focused
 * one too, is a tab in the Workspace's order, which the control bar shows as capsules above the
 * Dock, and every other pane waits hidden in that same place, so no program is resized as its
 * turn comes. A tap on a tab focuses its pane, and the fold is worked out again for the new focus.
 * One pane is never folded: it has no tabs. Off ({@link Mode#SHORTEN}) minimises nothing: with the
 * keyboard up every pane keeps its place and width and the whole tiling shortens to end at the
 * keyboard's top.
 *
 * <p>Pure, and worked out at every render from the layout for the room with the keyboard down:
 * nothing it answers is stored, so when it answers null the panes stand exactly as they were
 * laid out. The answer is the fold's state only; a motion between the states is the view's.
 *
 * <p>Coordinates are {@link KeyboardRoom}'s: panes along the strip, x from the strip's start and
 * y from the room's top.
 */
public final class KeyboardFold {

    private static final float EPS = 0.5f;

    /** The switch: fold the other panes into tabs, or shorten every pane to end above the keyboard. */
    public enum Mode {
        SHORTEN, FOLD;

        /** The mode the switch names. */
        @NonNull
        public static Mode of(boolean folded) {
            return folded ? FOLD : SHORTEN;
        }
    }

    /** One pane's tab while folded: its pane, its place in the Workspace from 1, and whether it is the one in front. */
    public static final class Tab {
        public final long paneId;
        public final int number;
        /** The focused pane's tab: the one shown, lit among the others. */
        public final boolean focused;

        public Tab(long paneId, int number) {
            this(paneId, number, false);
        }

        public Tab(long paneId, int number, boolean focused) {
            this.paneId = paneId;
            this.number = number;
            this.focused = focused;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Tab)) return false;
            Tab that = (Tab) other;
            return paneId == that.paneId && number == that.number && focused == that.focused;
        }

        @Override
        public int hashCode() {
            return (Long.hashCode(paneId) * 31 + number) * 2 + (focused ? 1 : 0);
        }
    }

    /** The panes as they stand with the keyboard up. */
    public static final class Arranged {
        /** The layout with the focused pane's new bounds; folded, the others' too, behind it. */
        @NonNull public final ScrollingLayoutPolicy.Layout layout;
        /** Each covered pane's move and clip, by its id: a strip or sliver, or (folded) nothing shown. */
        @NonNull public final Map<Long, KeyboardRoom.Shown> covers;
        /** Every pane's tab, the focused one's too, in the Workspace's order; empty unless folded. */
        @NonNull public final List<Tab> tabs;
        /**
         * Shortened ({@link Mode#SHORTEN}): what every top and bottom was multiplied by, so the edges
         * between panes stand where the panes now meet. 1 when the panes were not shortened.
         */
        public final float scaleY;
        /** The room's height the panes were laid out for, with the keyboard down; 0 when not shortened. */
        private final float mLaidHeight;
        /**
         * How far a bare window reaches past the keyboard's room, px, no further than it does at rest:
         * with the title bar at the bottom, to the end of its line on the Dock, so the bar answers
         * wherever it is drawn. 0 with the bar elsewhere, and where panes are covered or folded.
         */
        final float bareBelow;

        Arranged(@NonNull ScrollingLayoutPolicy.Layout layout, @NonNull Map<Long, KeyboardRoom.Shown> covers,
                 @NonNull List<Tab> tabs) {
            this(layout, covers, tabs, 1f, 0f, 0f);
        }

        Arranged(@NonNull ScrollingLayoutPolicy.Layout layout, @NonNull Map<Long, KeyboardRoom.Shown> covers,
                 @NonNull List<Tab> tabs, float scaleY, float laidHeight, float bareBelow) {
            this.layout = layout;
            this.covers = covers;
            this.tabs = tabs;
            this.scaleY = scaleY;
            mLaidHeight = laidHeight;
            this.bareBelow = bareBelow;
        }

        /** This, a bare window reaching {@code below} px past the keyboard's room ({@link #bareBelow}). */
        @NonNull
        Arranged reaching(float below) {
            if (below <= 0f || !shortened()) return this;
            return new Arranged(layout, covers, tabs, scaleY, mLaidHeight, below);
        }

        /** This, folded: each pane, with the room to itself, going on {@code left} and {@code right} px past its sides. */
        @NonNull
        Arranged withSides(float left, float right) {
            if (!folded() || left <= 0f && right <= 0f) return this;
            List<ScrollingLayoutPolicy.Placement> out = new ArrayList<>(layout.placements.size());
            for (ScrollingLayoutPolicy.Placement p : layout.placements) out.add(p.reaching(left, right));
            return new Arranged(new ScrollingLayoutPolicy.Layout(out, layout.stripWidth), covers, tabs, scaleY,
                mLaidHeight, bareBelow);
        }

        /** Whether every pane still shows whole, shortened to end above the keyboard: their edges can be dragged. */
        public boolean shortened() {
            return covers.isEmpty() && tabs.isEmpty() && scaleY > 0f;
        }

        /**
         * The windows {@code laid} as they stand: shortened, each as much shorter as its panes
         * ({@link #scaleY}), so a pane pushed past its window's edge is still cut there and dissolves
         * (PushedEdge); otherwise as laid. A bare window's reach past the room is kept as its
         * pane's is ({@link #shortenY}); where a swipe stops at each window stays.
         */
        @NonNull
        public List<Windows.Box> windows(@NonNull List<Windows.Box> laid) {
            if (scaleY == 1f || !shortened()) return laid;
            List<Windows.Box> out = new ArrayList<>(laid.size());
            for (Windows.Box box : laid) out.add(shorter(box));
            return out;
        }

        /** Where each pane may show ({@link Windows.Placed#clip}), shortened as {@link #windows} is. */
        @NonNull
        public Map<Long, Windows.Box> clips(@NonNull Map<Long, Windows.Box> laid) {
            if (scaleY == 1f || !shortened()) return laid;
            Map<Long, Windows.Box> out = new HashMap<>();
            for (Map.Entry<Long, Windows.Box> e : laid.entrySet()) out.put(e.getKey(), shorter(e.getValue()));
            return out;
        }

        @NonNull
        private Windows.Box shorter(@NonNull Windows.Box box) {
            return new Windows.Box(box.left, shortenY(box.top, scaleY, mLaidHeight), box.right,
                shortenY(box.bottom, scaleY, mLaidHeight)
                    + Math.min(bareBelow, Math.max(0f, box.bottom - mLaidHeight)), box.stop);
        }

        /** Whether the other panes are folded into tabs. */
        public boolean folded() {
            return !tabs.isEmpty();
        }
    }

    private KeyboardFold() {}

    /**
     * The capsules' room a folded Workspace keeps (spec dock-folders-workspace-view-2026-12-16): the
     * Dock's row of capsules under the focused pane, or their column beside a rail, in px. Only a
     * Workspace that folds keeps it, and its focused pane ends short of it ({@link #arrange}); a
     * lone pane keeps the whole room. It is the bar's form that sets it, never the place in front,
     * so a Workspace's panes resize only when its own fold changes (its first split, its last pane
     * back alone), not on a trip Home or a swipe to another Workspace.
     */
    public static final class Reserve {
        public static final Reserve NONE = new Reserve(0f, 0f, 0f);

        public final float left;
        public final float right;
        public final float bottom;

        public Reserve(float left, float right, float bottom) {
            this.left = Math.max(0f, left);
            this.right = Math.max(0f, right);
            this.bottom = Math.max(0f, bottom);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Reserve)) return false;
            Reserve r = (Reserve) o;
            return Float.compare(left, r.left) == 0 && Float.compare(right, r.right) == 0
                && Float.compare(bottom, r.bottom) == 0;
        }

        @Override
        public int hashCode() {
            return (Float.floatToIntBits(left) * 31 + Float.floatToIntBits(right)) * 31
                + Float.floatToIntBits(bottom);
        }

        @Override
        public String toString() {
            return "Reserve(" + left + ", " + right + ", " + bottom + ")";
        }
    }

    /** No tab that way: {@link #stepTab} at either end. */
    public static final long NO_TAB = -1L;

    /**
     * The pane {@code step} tabs from the focused one's among {@code tabs} (-1 the one before, 1
     * the one after), as a Dock swipe or an arrow moves between the capsules while folded;
     * {@link #NO_TAB} past either end, or with no focused tab.
     */
    public static long stepTab(@NonNull List<Tab> tabs, int step) {
        for (int i = 0; i < tabs.size(); i++) {
            if (!tabs.get(i).focused) continue;
            int to = i + Integer.signum(step);
            return step == 0 || to < 0 || to >= tabs.size() ? NO_TAB : tabs.get(to).paneId;
        }
        return NO_TAB;
    }

    /**
     * {@code layout}, laid out for a room {@code laidHeight} tall, as it stands while the keyboard
     * leaves only {@code visibleBottom} of it (all of it with the keyboard down), in {@code mode};
     * the view, {@code viewWidth} wide, shows the strip from {@code scroll}. Folded whenever
     * {@code mode} folds and there are two or more panes, the keyboard up or down. Otherwise null
     * when the keyboard leaves the room whole (it is down), or leaves every pane whole, or
     * {@code focused} is not in the layout: the layout then shows as laid out.
     */
    @Nullable
    public static Arranged arrange(@NonNull Mode mode, @NonNull ScrollingLayoutPolicy.Layout layout, long focused,
                                   float scroll, float viewWidth, float laidHeight, float visibleBottom, float gap,
                                   float density) {
        return arrange(mode, layout, focused, scroll, viewWidth, laidHeight, visibleBottom, gap, density, false);
    }

    /** As above, the covered panes' strips showing their titlebar edge ({@code barAtBottom}: the bottom). */
    @Nullable
    public static Arranged arrange(@NonNull Mode mode, @NonNull ScrollingLayoutPolicy.Layout layout, long focused,
                                   float scroll, float viewWidth, float laidHeight, float visibleBottom, float gap,
                                   float density, boolean barAtBottom) {
        return arrange(mode, layout, focused, scroll, viewWidth, laidHeight, visibleBottom, gap, density,
            barAtBottom, Reserve.NONE);
    }

    /**
     * As above; folded, the focused pane ends short of the capsules' {@code reserve}, which a
     * Workspace that does not fold never gives up.
     */
    @Nullable
    public static Arranged arrange(@NonNull Mode mode, @NonNull ScrollingLayoutPolicy.Layout layout, long focused,
                                   float scroll, float viewWidth, float laidHeight, float visibleBottom, float gap,
                                   float density, boolean barAtBottom, @NonNull Reserve reserve) {
        if (mode == Mode.FOLD && layout.placements.size() > 1) {
            Arranged folded = fold(layout, focused, scroll, viewWidth, laidHeight,
                Math.min(laidHeight, visibleBottom), reserve);
            if (folded != null) return folded;
        }
        if (visibleBottom >= laidHeight - EPS) return null;
        if (mode == Mode.SHORTEN) return shorten(layout, laidHeight, visibleBottom);
        KeyboardRoom.Covered covered = KeyboardRoom.over(layout, focused, scroll, viewWidth, visibleBottom, gap,
            density, barAtBottom);
        return covered == null ? null
            : new Arranged(covered.layout, covered.covers, Collections.<Tab>emptyList());
    }

    /** Every placement's top and bottom scaled to the room the keyboard leaves; nothing covered, nothing folded. */
    @NonNull
    private static Arranged shorten(@NonNull ScrollingLayoutPolicy.Layout layout, float laidHeight,
                                    float visibleBottom) {
        return new Arranged(shortened(layout, laidHeight, visibleBottom),
            Collections.<Long, KeyboardRoom.Shown>emptyMap(), Collections.<Tab>emptyList(),
            Math.max(0f, visibleBottom) / laidHeight, laidHeight, 0f);
    }

    /** {@code layout}, made for a room {@code laidHeight} tall, in the part of it above {@code visibleBottom}. */
    @NonNull
    public static ScrollingLayoutPolicy.Layout shortened(@NonNull ScrollingLayoutPolicy.Layout layout, float laidHeight,
                                                         float visibleBottom) {
        if (visibleBottom >= laidHeight - EPS) return layout;
        float k = Math.max(0f, visibleBottom) / laidHeight;
        List<ScrollingLayoutPolicy.Placement> placements = new ArrayList<>(layout.placements.size());
        for (ScrollingLayoutPolicy.Placement p : layout.placements) {
            placements.add(p.at(p.left, p.top * k, p.right, p.bottom * k));
        }
        return new ScrollingLayoutPolicy.Layout(placements, layout.stripWidth);
    }

    /**
     * A window's edge {@code y}, laid out for a room {@code laidHeight} tall, in the room the
     * keyboard leaves ({@code k} of it). Windows tile the room, so only a bare window's reaches past
     * it: its reach above (under the top row) stays as it is, and its reach below ends where the
     * keyboard's room ends ({@link Arranged#bareBelow} adds what it keeps), as its pane's does
     * ({@code Windows#bareOverShorten}). A pane's own edges
     * are only scaled: one pushed past its window's edge stays past it, to dissolve there.
     */
    static float shortenY(float y, float k, float laidHeight) {
        if (y <= 0f) return y;
        return Math.min(y, laidHeight) * k;
    }

    @Nullable
    private static Arranged fold(@NonNull ScrollingLayoutPolicy.Layout layout, long focused, float scroll,
                                 float viewWidth, float laidHeight, float visibleBottom,
                                 @NonNull Reserve reserve) {
        int shown = -1;
        for (int i = 0; i < layout.placements.size(); i++) {
            if (layout.placements.get(i).paneId == focused) shown = i;
        }
        if (shown < 0) return null;
        List<ScrollingLayoutPolicy.Placement> placements = new ArrayList<>(layout.placements.size());
        Map<Long, KeyboardRoom.Shown> covers = new HashMap<>();
        List<Tab> tabs = new ArrayList<>(layout.placements.size());
        float left = scroll + Math.min(reserve.left, viewWidth);
        float right = Math.max(left, scroll + viewWidth - reserve.right);
        float bottom = Math.max(0f, laidHeight - reserve.bottom);
        for (int i = 0; i < layout.placements.size(); i++) {
            ScrollingLayoutPolicy.Placement p = layout.placements.get(i);
            if (i == shown) {
                placements.add(new ScrollingLayoutPolicy.Placement(p.paneId, p.column, p.row, left, 0f,
                    right, Math.max(0f, visibleBottom - reserve.bottom)));
                tabs.add(new Tab(p.paneId, i + 1, true));
                continue;
            }
            // Behind the one shown, in the place it takes when its turn comes, clipped to nothing: its
            // program is not resized on the way. Not for the keyboard either, which only the one shown meets.
            placements.add(new ScrollingLayoutPolicy.Placement(p.paneId, p.column, p.row, left, 0f, right, bottom));
            covers.put(p.paneId, new KeyboardRoom.Shown(p.paneId, left, 0f, right, bottom, 0f, 0f,
                0f, 0f, 0f, 0f));
            tabs.add(new Tab(p.paneId, i + 1));
        }
        return new Arranged(new ScrollingLayoutPolicy.Layout(placements, layout.stripWidth), covers, tabs);
    }
}
