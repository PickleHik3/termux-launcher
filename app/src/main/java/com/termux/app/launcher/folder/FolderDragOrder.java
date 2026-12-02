package com.termux.app.launcher.folder;

import androidx.annotation.NonNull;

import java.util.List;

/**
 * The order of an open folder's apps while one of them is dragged inside it: the held app shows at
 * the slot under the finger and the apps between close up behind it, and a release there makes
 * that the folder's order. The dock folder's popup uses it; Home's folder makes the same move
 * ({@code HomeFolderPolicy.move}).
 */
public final class FolderDragOrder {

    private FolderDragOrder() {
    }

    /**
     * The slot the app at {@code index} shows in while the app at {@code from} is held over slot
     * {@code to}: the held app takes {@code to}, the apps between step one toward {@code from}, the
     * rest stay.
     */
    public static int shownSlot(int index, int from, int to) {
        if (from < 0 || to < 0 || from == to) return index;
        if (index == from) return to;
        if (from < to && index > from && index <= to) return index - 1;
        if (to < from && index >= to && index < from) return index + 1;
        return index;
    }

    /**
     * Moves the item at {@code from} to {@code to} in {@code items}, the items between closing up.
     * False, and nothing changes, when either index is out of range or they are the same.
     */
    public static <T> boolean move(@NonNull List<T> items, int from, int to) {
        if (from == to || from < 0 || to < 0 || from >= items.size() || to >= items.size()) {
            return false;
        }
        items.add(to, items.remove(from));
        return true;
    }
}
