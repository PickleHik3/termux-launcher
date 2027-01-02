package com.termux.app.tiling;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.page.PaneKind;
import com.termux.app.tiling.navigation.NavigationDrop;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * A carried pane let go (ADR 0048 §2): what the drop does to a stack
 * and to the windows each of its Workspaces was last laid out with ({@code book}). The desktop runs it
 * on its own stack; {@link LandingPlan} runs it on a copy to show where the pane will land, so
 * the preview and the drop cannot disagree.
 *
 * <p>Pure: no Android views.
 */
public final class PaneDrop {

    private PaneDrop() {}

    /**
     * The windows of {@code workspace}: as last laid out ({@code book}), else read from its saved
     * state, brought up to the stack's tiles now.
     */
    @NonNull
    public static Windows.State windowsOf(@NonNull TilingWorkspace workspace, @NonNull Map<TilingWorkspace, Windows.State> book,
                                    @NonNull Windows.Metrics metrics) {
        Windows.State before = book.get(workspace);
        if (before == null) before = Windows.decode(workspace.layoutState());
        Windows.State now = Windows.sync(Windows.tilesOf(workspace), before, focusedTileOf(workspace), metrics,
            workspace.autoTile(), linuxAppsOf(workspace));
        // With Fit panes on nothing is pushed, whatever pushed it.
        return Windows.fit(now, metrics.withFits(workspace.fitPanes()));
    }

    /** The panes of {@code workspace} that are Linux apps, and those that share a tile's tabs with one. */
    @NonNull
    private static java.util.Set<Long> linuxAppsOf(@NonNull TilingWorkspace workspace) {
        java.util.Set<Long> linux = new java.util.HashSet<>();
        for (TilingPane pane : workspace.panes()) if (pane.kind() == PaneKind.LINUX_APP) linux.add(pane.id());
        for (long[] tile : Windows.tilesOf(workspace)) {
            boolean holds = false;
            for (long id : tile) holds |= linux.contains(id);
            if (holds) for (long id : tile) linux.add(id);
        }
        return linux;
    }

    /** The focused tiled pane of {@code workspace}, or {@link Windows#NONE}. */
    public static long focusedTileOf(@NonNull TilingWorkspace workspace) {
        TilingPane focused = workspace.focusedPane();
        return focused != null && !focused.isFloat() && !focused.isMinimised() ? focused.id() : Windows.NONE;
    }

    /** The index of the tile group of {@code workspace} holding {@code paneId}, or -1. */
    public static int groupIndexOf(@NonNull TilingWorkspace workspace, long paneId) {
        List<TileGroup> groups = workspace.groups();
        for (int i = 0; i < groups.size(); i++)
            for (TilingPane pane : groups.get(i).panes()) if (pane.id() == paneId) return i;
        return -1;
    }

    /** The panes of {@code paneId}'s tile group, in order; empty for a Float or a pane on Home. */
    @NonNull
    public static List<TilingPane> groupOf(@NonNull TilingStack stack, long paneId) {
        TilingWorkspace workspace = workspaceOf(stack, paneId);
        int index = workspace == null ? -1 : groupIndexOf(workspace, paneId);
        return index < 0 ? Collections.<TilingPane>emptyList()
            : new java.util.ArrayList<>(workspace.groups().get(index).panes());
    }

    /** The tab shown in {@code paneId}'s tile group; NO_PANE for a Float or a pane on Home. */
    public static long shownTabOf(@NonNull TilingStack stack, long paneId) {
        TilingWorkspace workspace = workspaceOf(stack, paneId);
        int index = workspace == null ? -1 : groupIndexOf(workspace, paneId);
        return index < 0 ? TilingStack.NO_PANE : workspace.groups().get(index).active().id();
    }

    @Nullable
    private static TilingWorkspace workspaceOf(@NonNull TilingStack stack, long paneId) {
        Place place = stack.placeOf(paneId);
        return place == null || place.isHome() ? null : stack.workspace(place.workspaceNumber());
    }

    /**
     * Pane {@code paneId} let go on the page of Workspace {@code level} as {@code drop} says.
     * The caller focuses it afterwards. False when nothing changed.
     */
    public static boolean dropPane(@NonNull TilingStack stack, @NonNull Map<TilingWorkspace, Windows.State> book,
                                     @NonNull Windows.Metrics metrics, long paneId, int level,
                                     @NonNull NavigationDrop.Drop drop) {
        TilingPane pane = stack.pane(paneId);
        if (pane == null || level < 1) return false;
        // A Float carried by its pill keeps being a Float: it only changes Workspace.
        if (pane.isFloat()) return drop.type != NavigationDrop.Type.NONE && stack.movePane(paneId, Place.workspace(level));
        switch (drop.type) {
            case TAB:
                return stack.joinTab(paneId, drop.targetId);
            case COLUMN:
                if (drop.targetId == NavigationDrop.NO_PANE) return stack.movePane(paneId, Place.workspace(level));
                return placeDropped(stack, book, metrics, paneId, drop.targetId, drop.side, true);
            case SIDE:
                return placeDropped(stack, book, metrics, paneId, drop.targetId, drop.side, false);
            default:
                return false;
        }
    }

    /**
     * Pane {@code paneId} takes {@code side} of {@code targetId}, moving to its Workspace first:
     * {@code targetId}'s pane splits with it on that side ({@link Windows#placeBeside}); or, dropped in
     * the gap between windows ({@code newWindow}), it becomes a window of its own beside {@code targetId}'s.
     */
    private static boolean placeDropped(@NonNull TilingStack stack, @NonNull Map<TilingWorkspace, Windows.State> book,
                                        @NonNull Windows.Metrics metrics, long paneId, long targetId,
                                        @NonNull NavigationDrop.Side side, boolean newWindow) {
        Place place = stack.placeOf(targetId);
        if (place == null || place.isHome()) return false;
        TilingWorkspace workspace = stack.workspace(place.workspaceNumber());
        if (workspace == null) return false;
        if (!place.equals(stack.placeOf(paneId)) && !stack.movePane(paneId, place)) return false;
        // A pane that shared a tile leaves it first: it lands as a pane of its own.
        int group = groupIndexOf(workspace, paneId);
        boolean shared = group >= 0 && workspace.groups().get(group).panes().size() > 1;
        if (paneId == targetId && !shared) return false;
        if (shared) {
            stack.moveWithin(paneId, group + 1);
            // Dropped past its own tile: the tabs that stayed behind are the target now.
            if (paneId == targetId) targetId = workspace.groups().get(group).active().id();
        }
        Windows.State windows = windowsOf(workspace, book, metrics);
        Windows.State placed;
        if (newWindow) {
            placed = Windows.newWindowBeside(windows, targetId, paneId, side == NavigationDrop.Side.LEFT, metrics);
        } else {
            int to;
            switch (side) {
                case LEFT: to = Windows.SIDE_LEFT; break;
                case TOP: to = Windows.SIDE_TOP; break;
                case RIGHT: to = Windows.SIDE_RIGHT; break;
                default: to = Windows.SIDE_BOTTOM; break;
            }
            placed = Windows.placeBeside(windows, targetId, paneId, to, metrics);
        }
        book.put(workspace, placed);
        return true;
    }

    /**
     * A tab ({@code paneId}) or a whole pane (its group, {@code wholeGroup}) let go from a
     * header on the page of Workspace {@code level}: a tab drop goes in before tab {@code slot}
     * of the target's group (its count, or -1, appends), any other drop as {@link #dropPane}.
     * A whole pane lands as its first tab does and its other tabs join it, in order. What was
     * carried takes the focus; after a move within its own group, the tab shown there does. False when
     * nothing changed.
     */
    public static boolean dropFromHeader(@NonNull TilingStack stack, @NonNull Map<TilingWorkspace, Windows.State> book,
                                         @NonNull Windows.Metrics metrics, long paneId, boolean wholeGroup, int level,
                                         @NonNull NavigationDrop.Drop drop, int slot) {
        List<TilingPane> carried = wholeGroup ? groupOf(stack, paneId) : Collections.<TilingPane>emptyList();
        if (carried.isEmpty()) {
            TilingPane pane = stack.pane(paneId);
            if (pane == null) return false;
            carried = Collections.singletonList(pane);
        }
        long first = carried.get(0).id();
        boolean changed;
        long keep = TilingStack.NO_PANE;
        if (drop.type == NavigationDrop.Type.TAB && !carried.get(0).isFloat()) {
            if (level < 1) return false;
            List<TilingPane> target = groupOf(stack, drop.targetId);
            if (target.isEmpty()) return false;
            // A tab moved within its own group: a reorder, which keeps the selection and focus.
            if (!wholeGroup && target.contains(carried.get(0))) keep = shownTabOf(stack, first);
            int at = slot < 0 ? target.size() : Math.min(slot, target.size());
            // Before the tab at the slot, else after the last; a slot on the carried tab itself is no move.
            long anchor = at < target.size() ? target.get(at).id() : target.get(target.size() - 1).id();
            boolean before = at < target.size();
            if (anchor == first) return false;
            changed = stack.joinTab(first, anchor, before);
        } else {
            changed = dropPane(stack, book, metrics, first, level, drop);
            // One tab dragged out of its group and let go on empty space is a pane of its own there
            // (a whole pane keeps where it was).
            if (!changed && !wholeGroup && drop.type == NavigationDrop.Type.COLUMN
                && drop.targetId == NavigationDrop.NO_PANE) {
                changed = stack.moveWithin(first, Integer.MAX_VALUE);
            }
        }
        if (!changed) return false;
        long previous = first;
        for (int i = 1; i < carried.size(); i++) {
            long id = carried.get(i).id();
            if (stack.joinTab(id, previous, false)) previous = id;
        }
        long focus = keep != TilingStack.NO_PANE ? keep : paneId;
        if (stack.pane(focus) != null) stack.focusPane(focus);
        return true;
    }
}
