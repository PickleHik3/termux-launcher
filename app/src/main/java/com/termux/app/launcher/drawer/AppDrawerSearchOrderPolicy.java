package com.termux.app.launcher.drawer;

import androidx.annotation.NonNull;

/**
 * Which way a search's results stack, pure. With the search row at the bottom the results sit on
 * it, best match nearest the row, weaker ones going up; with the row on top (or nothing typed) the
 * list reads from the top as it always did. The view applies the answer when either input changes.
 */
public final class AppDrawerSearchOrderPolicy {

    private AppDrawerSearchOrderPolicy() {}

    /**
     * Whether the results list is laid out from its bottom edge, best match first at the bottom.
     * The horizontal pager pages instead of scrolling, so it keeps its order.
     */
    public static boolean anchorsToBottom(boolean searchAtBottom, boolean hasQuery,
                                          @NonNull AppDrawerViewType presented) {
        return searchAtBottom && hasQuery && presented != AppDrawerViewType.HORIZONTAL;
    }

    /**
     * How far the "N RESULTS" band moves down from its resting top so it sits on the top end of a
     * block that is shorter than the list: zero when the block fills the list, or holds nothing.
     *
     * @param listHeightPx    the list's height
     * @param bottomPaddingPx the list's bottom padding (the search row's band)
     * @param contentPx       the rows' total height
     * @param bandPx          the band's height
     * @param restingTopPx    where the band rests when the block fills the list
     */
    public static int labelShiftPx(int listHeightPx, int bottomPaddingPx, int contentPx,
                                   int bandPx, int restingTopPx) {
        if (contentPx <= 0) return 0;
        int blockTop = listHeightPx - Math.max(0, bottomPaddingPx) - contentPx;
        return Math.max(0, blockTop - Math.max(0, bandPx) - restingTopPx);
    }

    /**
     * The arrow keys read the screen: with the list reversed, the key that points up moves to the
     * next weaker row. @return the row step for Up ({@code reversed ? +1 : -1}).
     */
    public static int upRowStep(boolean reversed) {
        return reversed ? 1 : -1;
    }
}
