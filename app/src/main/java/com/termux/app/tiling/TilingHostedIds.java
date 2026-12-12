package com.termux.app.tiling;

/**
 * The one adapter between the stack's pane ids ({@code long}, from 1) and the pane controller's
 * hosted-float ids ({@code int}): a tiling pane's shell is drawn as a hosted float
 * ({@code TerminalPaneController.openHostedFloat}), the way a Terminal widget's is, under an id no
 * widget can have. AppWidget ids are 0 or more and the controller's "not hosted" mark is
 * {@code Integer.MIN_VALUE}, so a tiling pane's hosted id is its pane id negated.
 */
public final class TilingHostedIds {

    /** {@link #hostedId} for a pane id the hosted range cannot hold. */
    public static final int NONE = 0;

    private TilingHostedIds() {}

    /** The hosted id of pane {@code paneId}, or {@link #NONE} outside 1 … Integer.MAX_VALUE. */
    public static int hostedId(long paneId) {
        if (paneId < 1 || paneId > Integer.MAX_VALUE) return NONE;
        return (int) -paneId;
    }

    /** Whether {@code hostedId} names a tiling pane rather than a widget's float. */
    public static boolean isTilingPane(int hostedId) {
        return hostedId < 0 && hostedId != Integer.MIN_VALUE;
    }

    /** The pane id behind {@code hostedId}, or {@link TilingStack#NO_PANE} for a widget's. */
    public static long paneId(int hostedId) {
        return isTilingPane(hostedId) ? -(long) hostedId : TilingStack.NO_PANE;
    }
}
