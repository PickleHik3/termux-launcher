package com.termux.app.tiling;

/**
 * The line nothing of a Workspace draws below while the keyboard takes room: the floor every page
 * of the desktop is clipped at, in the desktop view's own coordinates, so it stands still while
 * the pages slide between places (vertically or sideways) and their strips slide between panes.
 * A slide then enters and leaves at the keyboard's or the lifted dock's top, never passing under
 * them (both are glass, and a live glass records what is beneath it). Pure.
 *
 * <p>While the keyboard moves the floor is its top as drawn
 * ({@code controlbar.KeyboardMove#roomBottomPx} over the held room), the one number the panes'
 * visible bottom follows during the move. At rest with the keyboard up it is the view's own visible
 * bottom: the view already ends above the bar and the keyboard, so at rest the floor cuts nothing a
 * page's own bounds do not, and it can never hide a resting pane. With the keyboard down there is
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
     * @param reachPx how far a place reaches now ({@link #reachPx}): past the view's bottom, the floor
     *     is there, behind the Dock
     */
    public static float bottomPx(boolean keyboardUp, float moveTopPx, int viewHeightPx, int insetBottomPx,
                                 float reachPx) {
        if (!Float.isNaN(moveTopPx)) return Math.max(0f, moveTopPx);
        if (!keyboardUp || viewHeightPx <= 0) return Float.NaN;
        if (reachPx > viewHeightPx) return reachPx;
        return Math.max(0, viewHeightPx - Math.max(0, insetBottomPx));
    }

    /**
     * How far down a place reaches, px from the view's top, with the stack at {@code position} (0
     * Home, 1 Workspace 1) and the Dock covering its whole width from {@code dockCoverPx} down on
     * this frame, its top past its round corners (NaN before it is known): what a step through the
     * stack moves a page by, and where the Workspace's tint ends.
     * The view keeps the height it has with the keyboard up while the Dock sinks with the keyboard
     * on the way to Home, so between Home and Workspace 1 a page leaves behind the Dock, wherever it
     * stands, instead of ending over bare wallpaper above it. The view's height from Workspace 1 on.
     */
    public static float reachPx(float position, int viewHeightPx, float dockCoverPx) {
        if (!(position < 1f) || !(dockCoverPx > viewHeightPx)) return viewHeightPx;
        return dockCoverPx;
    }

    /** The last part of a place's way out, as a share of its reach, on which it fades. */
    private static final float FADES_ON = 0.2f;

    /**
     * How much of a place shows, 0 to 1, {@code offsetYPx} from its rest where a step moves it by {@code reachPx}: all of
     * it, but on the last part of its way out. Out, its top is at the Dock's and its first lines are behind it: seen
     * through clear glass, or under a Floating Dock, they stood there over Home till the slide had landed.
     */
    public static float shown(float offsetYPx, float reachPx) {
        if (!(reachPx > 0f)) return 1f;
        return Math.max(0f, Math.min(1f, (1f - Math.abs(offsetYPx) / reachPx) / FADES_ON));
    }

    /**
     * The room's bottom with the keyboard down, px: the room as laid out ({@code roomTop},
     * {@code roomBottom}) while it is that tall, else the down room's height remembered for the
     * same width ({@code downWidth}, {@code downHeight}; -1 before any). The keyboard's move is
     * measured from it ({@code KeyboardMove#roomBottomPx}), so a closing move's first frames,
     * which run before the view is laid out for the taller room, still put the floor on the
     * keyboard's top rather than a keyboard's height above it.
     */
    public static float downRoomBottomPx(float roomTop, float roomBottom, float roomWidth,
                                         float downWidth, float downHeight) {
        if (downWidth == roomWidth && downHeight > roomBottom - roomTop) return roomTop + downHeight;
        return roomBottom;
    }
}
