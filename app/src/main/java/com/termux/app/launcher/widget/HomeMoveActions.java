package com.termux.app.launcher.widget;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The accessibility actions a Home item offers in place of a drag, and where a page move lands.
 * Pure: the controller reads the answer and calls the same writes a drag does.
 */
public final class HomeMoveActions {

    /** One action, in the order a screen reader lists them. */
    public enum Action { PREVIOUS_PAGE, NEXT_PAGE, ADD_TO_DOCK, REMOVE }

    private HomeMoveActions() {}

    /**
     * The actions for an item on {@code page} of {@code pageCount}. Next page stays offered on the
     * last page (it makes a page), unless the item is alone there and so would only trade pages.
     * Add to dock is offered when {@code dockable} ({@link #dockable}).
     */
    @NonNull
    public static List<Action> actionsFor(int page, int pageCount, boolean aloneOnPage,
                                          boolean dockable) {
        List<Action> out = new ArrayList<>(4);
        if (page > 0) out.add(Action.PREVIOUS_PAGE);
        if (page < pageCount - 1 || !aloneOnPage) out.add(Action.NEXT_PAGE);
        if (dockable) out.add(Action.ADD_TO_DOCK);
        out.add(Action.REMOVE);
        return out;
    }

    /**
     * Whether an item can go to the dock: only when a dock is there to take items
     * ({@code dockTakesItems}), an app always, a folder only when that dock holds folders as pins
     * ({@code dockTakesFolders}, Trmx's App deck; v1's row does not). A widget or a shortcut never.
     */
    public static boolean dockable(boolean app, boolean folder, boolean dockTakesItems,
                                   boolean dockTakesFolders) {
        if (!dockTakesItems) return false;
        if (app) return LiftDropPolicy.accepts(LiftDropPolicy.Item.HOME_APP, LiftDropPolicy.Place.DOCK);
        return folder && dockTakesFolders
            && LiftDropPolicy.accepts(LiftDropPolicy.Item.HOME_FOLDER, LiftDropPolicy.Place.DOCK);
    }

    /**
     * Where {@code record} lands when moved one page toward {@code direction} (-1 or +1): the free
     * cell on that page nearest the one it leaves (a bigger item, the first place it fits), or the
     * same cell on a new page after the last. Null when there is no such page or it has no room,
     * as a drag onto a full page is refused.
     */
    @Nullable
    public static HomeItemPlacementPolicy.Choice landing(@NonNull WidgetGridDefinition grid,
                                                         int pageCount,
                                                         @NonNull LauncherWidgetRecord record,
                                                         int direction,
                                                         @NonNull HomeItemPlacementPolicy.Pages pages) {
        int target = record.page + direction;
        if (target < 0 || target > pageCount) return null;
        WidgetCellRect from = record.cell;
        if (target == pageCount) {
            return new HomeItemPlacementPolicy.Choice(target, from, true);
        }
        List<LauncherWidgetRecord> there = pages.onPage(target);
        int columns = from.right - from.left;
        int rows = from.bottom - from.top;
        if (columns == 1 && rows == 1) {
            List<WidgetCellRect> occupied = new ArrayList<>(there.size());
            for (LauncherWidgetRecord other : there) occupied.add(other.cell);
            WidgetCellRect cell = HomeAppDropPolicy.nearestFreeCell(grid.columns, grid.rows,
                occupied, (from.left + from.right) / 2f, (from.top + from.bottom) / 2f);
            return cell == null ? null : new HomeItemPlacementPolicy.Choice(target, cell, false);
        }
        WidgetGridPlacementPolicy.Result found = WidgetGridPlacementPolicy.findPlacement(grid,
            there, columns, rows);
        return found.rect == null ? null
            : new HomeItemPlacementPolicy.Choice(target, found.rect, false);
    }
}
