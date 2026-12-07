package com.termux.app.tiling;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.navigation.NavigationDrop;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * A carried window let go (#433, ADR 0045 §2 with ADR 0048's bays): what the drop does to a stack
 * and to the bays each of its Workspaces was last laid out with ({@code book}). The desktop runs it
 * on its own stack; {@link LandingPlan} runs it on a copy to show where the window will land, so
 * the preview and the drop cannot disagree.
 *
 * <p>Pure: no Android views.
 */
public final class WindowDrop {

    private WindowDrop() {}

    /**
     * The bays of {@code workspace}: as last laid out ({@code book}), else read from its saved
     * state, brought up to the stack's tiles now.
     */
    @NonNull
    public static Bays.State baysOf(@NonNull TilingWorkspace workspace, @NonNull Map<TilingWorkspace, Bays.State> book,
                                    @NonNull Bays.Metrics metrics) {
        Bays.State before = book.get(workspace);
        if (before == null) before = Bays.decode(workspace.layoutState());
        return Bays.sync(Bays.tilesOf(workspace), before, focusedTileOf(workspace), metrics, workspace.autoTile());
    }

    /** The focused tiled window of {@code workspace}, or {@link Bays#NONE}. */
    public static long focusedTileOf(@NonNull TilingWorkspace workspace) {
        TilingWindow focused = workspace.focusedWindow();
        return focused != null && !focused.isFloat() && !focused.isMinimised() ? focused.id() : Bays.NONE;
    }

    /** The index of the tile group of {@code workspace} holding {@code windowId}, or -1. */
    public static int groupIndexOf(@NonNull TilingWorkspace workspace, long windowId) {
        List<TileGroup> groups = workspace.groups();
        for (int i = 0; i < groups.size(); i++)
            for (TilingWindow window : groups.get(i).windows()) if (window.id() == windowId) return i;
        return -1;
    }

    /** The windows of {@code windowId}'s tile group, in order; empty for a Float or a window on Home. */
    @NonNull
    public static List<TilingWindow> groupOf(@NonNull TilingStack stack, long windowId) {
        TilingWorkspace workspace = workspaceOf(stack, windowId);
        int index = workspace == null ? -1 : groupIndexOf(workspace, windowId);
        return index < 0 ? Collections.<TilingWindow>emptyList()
            : new java.util.ArrayList<>(workspace.groups().get(index).windows());
    }

    /** The tab shown in {@code windowId}'s tile group; NO_WINDOW for a Float or a window on Home. */
    public static long shownTabOf(@NonNull TilingStack stack, long windowId) {
        TilingWorkspace workspace = workspaceOf(stack, windowId);
        int index = workspace == null ? -1 : groupIndexOf(workspace, windowId);
        return index < 0 ? TilingStack.NO_WINDOW : workspace.groups().get(index).active().id();
    }

    @Nullable
    private static TilingWorkspace workspaceOf(@NonNull TilingStack stack, long windowId) {
        Place place = stack.placeOf(windowId);
        return place == null || place.isHome() ? null : stack.workspace(place.workspaceNumber());
    }

    /**
     * Window {@code windowId} let go on the page of Workspace {@code level} as {@code drop} says.
     * The caller focuses it afterwards. False when nothing changed.
     */
    public static boolean dropWindow(@NonNull TilingStack stack, @NonNull Map<TilingWorkspace, Bays.State> book,
                                     @NonNull Bays.Metrics metrics, long windowId, int level,
                                     @NonNull NavigationDrop.Drop drop) {
        TilingWindow window = stack.window(windowId);
        if (window == null || level < 1) return false;
        // A Float carried by its pill keeps being a Float: it only changes Workspace.
        if (window.isFloat()) return drop.type != NavigationDrop.Type.NONE && stack.moveWindow(windowId, Place.workspace(level));
        switch (drop.type) {
            case TAB:
                return stack.joinTab(windowId, drop.targetId);
            case COLUMN:
                if (drop.targetId == NavigationDrop.NO_WINDOW) return stack.moveWindow(windowId, Place.workspace(level));
                return placeDropped(stack, book, metrics, windowId, drop.targetId, drop.side, true);
            case SIDE:
                return placeDropped(stack, book, metrics, windowId, drop.targetId, drop.side, false);
            default:
                return false;
        }
    }

    /**
     * Window {@code windowId} takes {@code side} of {@code targetId}, moving to its Workspace first:
     * {@code targetId}'s pane splits with it on that side ({@link Bays#placeBeside}); or, dropped in
     * the gap between bays ({@code newBay}), it becomes a bay of its own beside {@code targetId}'s.
     */
    private static boolean placeDropped(@NonNull TilingStack stack, @NonNull Map<TilingWorkspace, Bays.State> book,
                                        @NonNull Bays.Metrics metrics, long windowId, long targetId,
                                        @NonNull NavigationDrop.Side side, boolean newBay) {
        Place place = stack.placeOf(targetId);
        if (place == null || place.isHome()) return false;
        TilingWorkspace workspace = stack.workspace(place.workspaceNumber());
        if (workspace == null) return false;
        if (!place.equals(stack.placeOf(windowId)) && !stack.moveWindow(windowId, place)) return false;
        // A window that shared a tile leaves it first: it lands as a window of its own.
        int group = groupIndexOf(workspace, windowId);
        boolean shared = group >= 0 && workspace.groups().get(group).windows().size() > 1;
        if (windowId == targetId && !shared) return false;
        if (shared) {
            stack.moveWithin(windowId, group + 1);
            // Dropped past its own tile: the tabs that stayed behind are the target now.
            if (windowId == targetId) targetId = workspace.groups().get(group).active().id();
        }
        Bays.State bays = baysOf(workspace, book, metrics);
        Bays.State placed;
        if (newBay) {
            placed = Bays.newBayBeside(bays, targetId, windowId, side == NavigationDrop.Side.LEFT, metrics);
        } else {
            int to;
            switch (side) {
                case LEFT: to = Bays.SIDE_LEFT; break;
                case TOP: to = Bays.SIDE_TOP; break;
                case RIGHT: to = Bays.SIDE_RIGHT; break;
                default: to = Bays.SIDE_BOTTOM; break;
            }
            placed = Bays.placeBeside(bays, targetId, windowId, to, metrics);
        }
        book.put(workspace, placed);
        return true;
    }

    /**
     * A tab ({@code windowId}) or a whole window (its group, {@code wholeGroup}) let go from a
     * header on the page of Workspace {@code level}: a tab drop goes in before tab {@code slot}
     * of the target's group (its count, or -1, appends), any other drop as {@link #dropWindow}.
     * A whole window lands as its first tab does and its other tabs join it, in order. It focuses
     * where the spec puts the focus. False when nothing changed.
     */
    public static boolean dropFromHeader(@NonNull TilingStack stack, @NonNull Map<TilingWorkspace, Bays.State> book,
                                         @NonNull Bays.Metrics metrics, long windowId, boolean wholeGroup, int level,
                                         @NonNull NavigationDrop.Drop drop, int slot) {
        List<TilingWindow> carried = wholeGroup ? groupOf(stack, windowId) : Collections.<TilingWindow>emptyList();
        if (carried.isEmpty()) {
            TilingWindow window = stack.window(windowId);
            if (window == null) return false;
            carried = Collections.singletonList(window);
        }
        long first = carried.get(0).id();
        boolean changed;
        long keep = TilingStack.NO_WINDOW;
        if (drop.type == NavigationDrop.Type.TAB && !carried.get(0).isFloat()) {
            if (level < 1) return false;
            List<TilingWindow> target = groupOf(stack, drop.targetId);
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
            changed = dropWindow(stack, book, metrics, first, level, drop);
            // One tab dragged out of its group and let go on empty space is a window of its own there
            // (a whole window keeps where it was).
            if (!changed && !wholeGroup && drop.type == NavigationDrop.Type.COLUMN
                && drop.targetId == NavigationDrop.NO_WINDOW) {
                changed = stack.moveWithin(first, Integer.MAX_VALUE);
            }
        }
        if (!changed) return false;
        long previous = first;
        for (int i = 1; i < carried.size(); i++) {
            long id = carried.get(i).id();
            if (stack.joinTab(id, previous, false)) previous = id;
        }
        long focus = keep != TilingStack.NO_WINDOW ? keep : windowId;
        if (stack.window(focus) != null) stack.focusWindow(focus);
        return true;
    }
}
