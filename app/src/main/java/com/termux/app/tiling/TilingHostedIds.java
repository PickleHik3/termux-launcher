package com.termux.app.tiling;

/**
 * The one adapter between the stack's pane ids ({@code long}, from 1) and the pane controller's
 * hosted-float ids ({@code int}): a tiling pane's shell is drawn as a hosted float
 * ({@code TerminalPaneController.openHostedFloat}), the way a Terminal widget's is, under an id no
 * widget can have. AppWidget ids are 0 or more, and the launcher's built-in widgets (the Terminal
 * widget among them) are keyed from -1 downward ({@code LauncherWidgetRepository.allocateBuiltinId}),
 * so a tiling pane's hosted id sits in a band at the bottom of the range, just above the
 * controller's "not hosted" mark ({@code Integer.MIN_VALUE}), that built-in keys never reach.
 */
public final class TilingHostedIds {

    /** {@link #hostedId} for a pane id the hosted range cannot hold. */
    public static final int NONE = 0;

    /** The most panes the band holds: pane ids 1 … this. Built-in keys stay above the band. */
    static final int MAX_PANE_ID = 1 << 30;

    private TilingHostedIds() {}

    /** The hosted id of pane {@code paneId}, or {@link #NONE} outside 1 … {@link #MAX_PANE_ID}. */
    public static int hostedId(long paneId) {
        if (paneId < 1 || paneId > MAX_PANE_ID) return NONE;
        return Integer.MIN_VALUE + (int) paneId;
    }

    /** Whether {@code hostedId} names a tiling pane rather than a widget's float. */
    public static boolean isTilingPane(int hostedId) {
        return hostedId > Integer.MIN_VALUE && hostedId <= Integer.MIN_VALUE + MAX_PANE_ID;
    }

    /** The pane id behind {@code hostedId}, or {@link TilingStack#NO_PANE} for a widget's. */
    public static long paneId(int hostedId) {
        return isTilingPane(hostedId) ? (long) hostedId - Integer.MIN_VALUE : TilingStack.NO_PANE;
    }
}
