package com.termux.app.place;

/**
 * The one owner of the navigation inset at the screen's bottom (ADR 0018 §1, D3, D8): how much of
 * it the content keeps clear and how much the keyboard's own surface takes.
 *
 * <p>The root does not pad its children by the navigation inset. With the system keyboard visible
 * it fits the window (nothing reaches under the keyboard, D8). With it away the root pads nothing
 * at the bottom and the content container keeps the band clear for every child but the layout the
 * in-app keyboard stands in, which reaches the screen's bottom edge; there a Docked keyboard's
 * surface continues down into the band as its foot. Its keys stand at the same height either way.
 */
public final class BottomInsets {

    /** The keyboard container's bottom margin. */
    public final int containerMarginPx;
    /** The kept band the container is laid out taller by, whether or not the keyboard wears it. */
    public final int containerExtraPx;
    /** The keyboard's bottom margin in its container: the kept band it does not wear itself. */
    public final int keyboardMarginPx;
    /**
     * The keyboard's foot: the kept band the in-app keyboard's own host reaches down by, below its
     * keys, while it is laid out in its container as a Docked slice (shown, or down and still laid
     * out). A keyboard that wears its own material then reaches the screen's bottom itself. The foot
     * is inside the keyboard's measured height; the pass's own numbers (its height, the rooms, the
     * keyboard's translation) all count the keys alone ({@link #keyboardKeysPx}).
     */
    public final int keyboardFootPx;

    private BottomInsets(int containerMarginPx, int containerExtraPx, int keyboardFootPx) {
        this.containerMarginPx = containerMarginPx;
        this.containerExtraPx = containerExtraPx;
        this.keyboardMarginPx = containerExtraPx - keyboardFootPx;
        this.keyboardFootPx = keyboardFootPx;
    }

    /**
     * The root's bottom padding for the legacy fit {@code fitPx} the window gives it, the bars'
     * own bottom inset {@code restPx}, and the system keyboard visible or not.
     */
    public static int rootPaddingPx(boolean imeVisible, int fitPx, int restPx) {
        if (imeVisible) return Math.max(0, fitPx);
        return Math.max(0, fitPx - Math.max(0, restPx));
    }

    /**
     * How far the stack's rows are lifted above where the root's padding leaves them, for a system
     * keyboard reaching {@code imeBottomPx} up from the screen's bottom: the band of it neither the
     * navigation bar {@code navBottomPx} nor the root's padding with the keyboard up
     * ({@link #rootPaddingPx}{@code (true, fitPx, restPx)}) already clears. A window resized for
     * the keyboard pads the root by all of it and lifts nothing; one that is not lifts the rows by
     * the whole keyboard. Both numbers come from the same insets, so the rows always stand on the
     * keyboard's top: {@code rootPaddingPx + systemImeLiftPx} is the keyboard's reach.
     */
    public static int systemImeLiftPx(int imeBottomPx, int navBottomPx, int fitPx, int restPx) {
        int cleared = Math.max(Math.max(0, navBottomPx), rootPaddingPx(true, fitPx, restPx));
        return Math.max(0, imeBottomPx - cleared);
    }

    /** What the content keeps clear below itself: the part of the fit the root no longer pads. */
    public static int keptPx(boolean imeVisible, int fitPx, int restPx) {
        return Math.max(0, fitPx) - rootPaddingPx(imeVisible, fitPx, restPx);
    }

    /**
     * The band at the screen's bottom the sheets layer reaches through, under the gesture pill:
     * the kept band {@code keptPx}. A surface in the layer runs its glass through it and keeps its
     * content above it. 0 while the system keyboard is up, when the layer stops at the root's
     * padding.
     */
    public static int sheetsBandPx(int keptPx) {
        return Math.max(0, keptPx);
    }

    /**
     * The container's placement for a kept band, the pass's own margin, and whether the keyboard
     * wears the band ({@link #keyboardWearsFoot}). The band is laid out the same either way, so the
     * foot changing hands moves no layout number: with it the band is inside the keyboard's host
     * instead of under it.
     */
    public static BottomInsets forKept(int keptPx, int passMarginPx, boolean keyboardFoot) {
        return new BottomInsets(Math.max(0, passMarginPx), Math.max(0, keptPx),
            keyboardFootPx(keptPx, keyboardFoot));
    }

    /**
     * The foot the keyboard's own host wears for a kept band: the whole band while the keyboard is
     * laid out in the column as a Docked slice ({@code keyboardFoot}), else none. The dress phase
     * asks this with the stack pass's inputs, so both put the same band in the same place.
     */
    public static int keyboardFootPx(int kept, boolean keyboardFoot) {
        return keyboardFoot && kept > 0 ? kept : 0;
    }

    /**
     * Whether the keyboard wears the kept band as its own foot: it is laid out in its container
     * ({@code laidOut}: shown, or down and still laid out) as a Docked slice (not a {@code capsule},
     * not in its floating frame) and the system keyboard is away. The one question the dress and the
     * geometry pass both ask.
     */
    public static boolean keyboardWearsFoot(boolean capsule, boolean floatingForm,
                                            boolean imeVisible, boolean laidOut) {
        return laidOut && !capsule && !floatingForm && !imeVisible;
    }

    /** The keyboard's keys, without its foot, of a laid-out height. */
    public static int keyboardKeysPx(int laidOutPx, int footPx) {
        return Math.max(0, laidOutPx - Math.max(0, footPx));
    }

    /**
     * How far a Home page's content column reaches below where it stands with the keyboard down
     * and no band kept, for the system keyboard's take on the root {@code systemImeTakePx}
     * ({@link KeyboardOverlayPolicy#systemImeTakePx}) and the band kept {@code keptPx}. The column
     * hangs above the keyboard's container, which stands on the kept band (by its margin, or by its
     * foot's height), and the root's padding grows by the take plus the band whenever the system
     * keyboard comes up ({@link #rootPaddingPx}): both moves have to be answered together, or the
     * frame between this inset dispatch and the stack's pass lays the grid out a band short
     * (keyboard up) or a band tall (keyboard down). Only its change between two dispatches is
     * meaningful.
     */
    public static int homeContentReachPx(int systemImeTakePx, int keptPx) {
        return Math.max(0, systemImeTakePx) - Math.max(0, keptPx);
    }

    /**
     * How much of a docked keyboard the travel hides at its bottom: what its container has sunk by,
     * and its foot with the share of the keys that is gone, so the foot goes under the pill with them.
     */
    public static int keyboardHiddenPx(float travelPx, int footPx, int keysPx) {
        float hidden = Math.max(0f, travelPx);
        if (footPx > 0 && keysPx > 0) hidden += footPx * Math.min(1f, hidden / keysPx);
        return Math.round(hidden);
    }
}
