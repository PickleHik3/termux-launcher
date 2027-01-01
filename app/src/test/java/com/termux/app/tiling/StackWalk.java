package com.termux.app.tiling;

import androidx.annotation.NonNull;

/** Moves a bare stack as Up and Down do: the tile's other pane, then the place {@link Beyond} names. */
public final class StackWalk {

    private StackWalk() {}

    public static boolean up(@NonNull TilingStack stack) {
        return stack.focusInTile(-1) || toPlace(stack, Windows.UP);
    }

    public static boolean down(@NonNull TilingStack stack) {
        return stack.focusInTile(1) || toPlace(stack, Windows.DOWN);
    }

    private static boolean toPlace(@NonNull TilingStack stack, int direction) {
        Place at = stack.current();
        Beyond there = Beyond.of(direction, at.isHome() ? 0 : at.workspaceNumber(), 0, false, StackAxis.BELOW,
            stack.homePageCount() > 0 ? 0 : 1, stack.reachableCount());
        if (there == null || !there.exists) return false;
        stack.goTo(there.level == 0 ? Place.home(stack.homePage()) : Place.workspace(there.level));
        return true;
    }
}
