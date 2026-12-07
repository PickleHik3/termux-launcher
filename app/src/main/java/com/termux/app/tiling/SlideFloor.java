package com.termux.app.tiling;

/**
 * The line nothing of a Workspace draws below while the keyboard takes room: the floor every page
 * of the desktop is clipped at, in the desktop view's own coordinates, so it stands still while
 * the pages slide between places (vertically or sideways) and their strips slide between windows.
 * A slide then enters and leaves at the keyboard's or the lifted dock's top, never passing under
 * them (both are glass, and a live glass records what is beneath it). Pure.
 *
 * <p>While the keyboard moves the floor is its top as drawn
 * ({@code controlbar.KeyboardMove#keyboardTopPx} over the held room), the one number the windows'
 * visible bottom follows during the move. At rest with the keyboard up it is the view's own visible
 * bottom: the view already ends above the bar and the keyboard, so at rest the floor cuts nothing a
 * page's own bounds do not, and it can never hide a resting window. With the keyboard down there is
 * none.
 */
public final class SlideFloor {

    private SlideFloor() {}

    /**
     * The floor in px from the view's top, or NaN for none.
     *
     * @param keyboardUp whether the keyboard takes room now ({@link KeyboardRoom#takesRoom})
     * @param moveTopPx the keyboard's top while it moves, in the view's coordinates; NaN at rest
     * @param viewHeightPx the desktop view's height
     * @param insetBottomPx how far Android's bars reach over the view's bottom
     */
    public static float bottomPx(boolean keyboardUp, float moveTopPx, int viewHeightPx, int insetBottomPx) {
        if (!Float.isNaN(moveTopPx)) return Math.max(0f, moveTopPx);
        if (!keyboardUp || viewHeightPx <= 0) return Float.NaN;
        return Math.max(0, viewHeightPx - Math.max(0, insetBottomPx));
    }

    /**
     * The room's bottom with the keyboard down, px: the room as laid out ({@code roomTop},
     * {@code roomBottom}) while it is that tall, else the down room's height remembered for the
     * same width ({@code downWidth}, {@code downHeight}; -1 before any). The keyboard's move is
     * measured from it ({@code KeyboardMove#keyboardTopPx}), so a closing move's first frames,
     * which run before the view is laid out for the taller room, still put the floor on the
     * keyboard's top rather than a keyboard's height above it.
     */
    public static float downRoomBottomPx(float roomTop, float roomBottom, float roomWidth,
                                         float downWidth, float downHeight) {
        if (downWidth == roomWidth && downHeight > roomBottom - roomTop) return roomTop + downHeight;
        return roomBottom;
    }
}
