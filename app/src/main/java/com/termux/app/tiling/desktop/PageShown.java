package com.termux.app.tiling.desktop;

import androidx.annotation.NonNull;

import com.termux.app.tiling.ScrollingLayoutPolicy;
import com.termux.app.tiling.ShownLayout;
import com.termux.app.tiling.TilingStack;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * What a page showed at a render, and whether the next render's change is one motion: its panes
 * slide to their new places ({@link LandingSlide}) where they would otherwise jump. Pure.
 */
final class PageShown {

    /** The panes the page showed. */
    @NonNull final Set<Long> panes;
    /** The panes of its bare windows. */
    @NonNull final Set<Long> bare;
    /** The window in front, by its place in the row. */
    final int first;
    /** The full-screen pane, {@link TilingStack#NO_PANE} for none. */
    final long full;
    /** Whether that pane is a Float: it stands over the panes, and they stay where they are. */
    final boolean fullFloats;
    /** The panes of that window and where each is laid out. */
    @NonNull final Map<Long, ScrollingLayoutPolicy.Placement> front;
    /** Every pane of the row and its place there, in the room as it shows, those behind a maximised or full-screen one too. */
    @NonNull final Map<Long, ScrollingLayoutPolicy.Placement> row;
    /** The room they are laid out in. */
    @NonNull private final ScrollingLayoutPolicy.Viewport mRoom;

    /**
     * {@code shown} at a render in {@code room}, {@code first} its window in front; {@code full} is full screen,
     * {@link TilingStack#NO_PANE} for none, and {@code fullFloats} when that is a Float.
     */
    PageShown(@NonNull ShownLayout.Shown shown, int first, long full, boolean fullFloats,
              @NonNull ScrollingLayoutPolicy.Viewport room) {
        this.full = full;
        this.fullFloats = fullFloats;
        this.first = first;
        bare = shown.bare;
        panes = new HashSet<>();
        for (ScrollingLayoutPolicy.Placement p : shown.layout.placements) panes.add(p.paneId);
        front = new HashMap<>();
        for (ScrollingLayoutPolicy.Placement p : shown.maxed.frames().placements) {
            if (p.column == first || p.paneId == full) front.put(p.paneId, p);
        }
        row = new HashMap<>();
        for (ScrollingLayoutPolicy.Placement p : shown.wholeRow().frames().placements) row.put(p.paneId, p);
        mRoom = room;
    }

    /** Worked out before the screen had a size, as at a start: nothing moves from where that puts it. */
    boolean unsized() {
        return mRoom.width <= 0f;
    }

    /**
     * Whether a render moves as one motion from {@code before}: a window turned bare or split
     * ({@link #turned}), or the panes of the window in front, all in sight before and now, gained
     * one, lost one or changed places. Not while the row runs to another window: a pane moved there
     * goes with the row. {@code stayed}: this page was the one in front at that render too.
     */
    boolean movesFrom(@NonNull PageShown before, boolean stayed) {
        if (before.first != first) return false;
        if (full != before.full) return stayed && turnsFull(before);
        if (full != TilingStack.NO_PANE) return false;
        return turned(before) || (stayed && rearranged(before));
    }

    /** A pane in sight went full screen, or the one that was is in sight in its place again, or closed. */
    boolean turnsFull(@NonNull PageShown before) {
        if (full == before.full) return false;
        if (full == TilingStack.NO_PANE) return before.fullFloats || panes.contains(before.full) || uncovers(before);
        return before.full == TilingStack.NO_PANE && (fullFloats || before.panes.contains(full));
    }

    /**
     * The page went from having a bare window to having none or back, or a pane of the window in
     * front that showed before too went bare or was framed. The second alone tells it where another
     * window in the row stays bare.
     */
    private boolean turned(@NonNull PageShown before) {
        if (before.bare.isEmpty() != bare.isEmpty()) return true;
        for (long pane : front.keySet()) {
            if (before.panes.contains(pane) && before.bare.contains(pane) != bare.contains(pane)) return true;
        }
        return false;
    }

    private boolean rearranged(@NonNull PageShown before) {
        Set<Long> now = front.keySet();
        Set<Long> then = before.front.keySet();
        // With one pane folded over the others, the row behind is not what changes on screen.
        if (then.isEmpty() || !panes.containsAll(now) || !before.panes.containsAll(then)) return false;
        if (uncovers(before)) return true;
        // Another tab shown in a group's place is neither a pane more nor one less.
        if (now.size() != then.size()) return now.containsAll(then) || then.containsAll(now);
        if (!now.equals(then) || !sameRoom(before.mRoom)) return false;
        for (Map.Entry<Long, ScrollingLayoutPolicy.Placement> pane : front.entrySet()) {
            if (!samePlace(pane.getValue(), before.front.get(pane.getKey()))) return true;
        }
        return false;
    }

    /**
     * The maximised or full-screen pane that stood alone at {@code before} went, and the panes it hid, or one of
     * them maximised in its turn, stand in its room. So does the window that comes into the place of
     * a window of one pane that closed.
     */
    boolean uncovers(@NonNull PageShown before) {
        if (before.first != first || before.front.size() != 1 || front.isEmpty()) return false;
        return !front.containsKey(before.front.keySet().iterator().next())
            && before.row.keySet().containsAll(front.keySet());
    }

    private boolean sameRoom(@NonNull ScrollingLayoutPolicy.Viewport other) {
        return mRoom.width == other.width && mRoom.height == other.height && mRoom.gap == other.gap;
    }

    private static boolean samePlace(@NonNull ScrollingLayoutPolicy.Placement a,
                                     @NonNull ScrollingLayoutPolicy.Placement b) {
        return Math.abs(a.left - b.left) < 0.5f && Math.abs(a.top - b.top) < 0.5f
            && Math.abs(a.right - b.right) < 0.5f && Math.abs(a.bottom - b.bottom) < 0.5f;
    }
}
