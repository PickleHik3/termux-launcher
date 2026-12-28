package com.termux.app.editmode;

import androidx.annotation.NonNull;

/**
 * How a drag on edit mode's sheet is shared between the sheet's height and the rows in its card, as
 * a bottom sheet does it: up, the sheet rises first and then the rows scroll; down, the rows scroll
 * back to their top first and then the sheet lowers, all in one drag and each by exactly the finger's
 * travel. Sideways drags stay the card's own (a slider, a row of chips). Pure, so the rules are
 * tested without views; {@link SheetTouchFrame} feeds them the finger and {@link SheetRise} holds
 * the height.
 */
public final class SheetDrag {

    /** Whose the drag so far is. */
    public enum Verdict {
        /** Still inside the touch slop: keep watching. */
        UNDECIDED,
        /** The sheet has room to move this way: it takes the drag. */
        SHEET,
        /** Up or down, but only the rows can move this way: theirs, until they stand at their top. */
        ROWS,
        /** Sideways, or a sheet with one height: the card's own drag, not watched any more. */
        CARD
    }

    /**
     * A drag counts as vertical only when it moves this many times further up or down than across,
     * so a slider's or a chip row's sideways drag that wanders never moves the sheet.
     */
    static final float VERTICAL_RATIO = 1.5f;
    /** A release faster than this, dp per second, lands the sheet the way it was thrown. */
    static final float FLICK_DP_PER_SEC = 300f;
    /** How long a flick carries on, in seconds: its speed falls to 1/e of itself in this time. */
    static final float CARRY_SEC = 0.325f;
    /** A flick up runs on into the rows when it would travel this many times the way the sheet has left. */
    static final float CARRY_RATIO = 1.6f;

    private SheetDrag() {}

    /**
     * The verdict for a drag that has moved {@code dx}, {@code dy} px since it went down (y grows
     * downwards), with {@code slop} the touch slop. {@code twoHeights}: the sheet has a raised and
     * a low height (a wide pane and the Dock's Layout tab have one). {@code rise}: how far it stands
     * raised, 0 to 1. {@code rowsAtTop}: nothing under the finger can scroll further up.
     */
    @NonNull
    public static Verdict judge(float dx, float dy, float slop, boolean twoHeights, float rise,
                                boolean rowsAtTop) {
        if (!twoHeights) return Verdict.CARD;
        float across = Math.abs(dx);
        float along = Math.abs(dy);
        if (along <= slop && across <= slop) return Verdict.UNDECIDED;
        if (along < across * VERTICAL_RATIO) return Verdict.CARD;
        boolean sheets = dy < 0 ? rise < 1f : rise > 0f && rowsAtTop;
        return sheets ? Verdict.SHEET : Verdict.ROWS;
    }

    /**
     * The sheet's part, px, of a finger's travel {@code up} px (negative is down), with
     * {@code left} px for it to rise and the rows scrolled {@code scrolled} px from their top. The
     * rest of the travel is the rows'.
     */
    public static float sheetPart(float up, float left, float scrolled) {
        if (up >= 0f) return Math.min(up, Math.max(0f, left));
        return Math.min(0f, up + Math.max(0f, scrolled));
    }

    /**
     * Whether a sheet let go at {@code rise} moving up at {@code velocity} dp per second lands
     * raised: the way it was thrown, or else the nearer height.
     */
    public static boolean landsRaised(float rise, float velocity) {
        if (Math.abs(velocity) > FLICK_DP_PER_SEC) return velocity > 0f;
        return rise > 0.5f;
    }

    /**
     * The speed left for the rows when a flick up at {@code velocity} px per second has raised the
     * sheet the {@code left} px it had to go; 0 when the flick is not hard enough to run on.
     */
    public static float carriedVelocity(float velocity, float left) {
        if (velocity <= 0f || velocity * CARRY_SEC < left * CARRY_RATIO) return 0f;
        return velocity - Math.max(0f, left) / CARRY_SEC;
    }

    /** How far, px, a flick at {@code velocity} px per second has come after {@code seconds}. */
    static float carried(float velocity, float seconds) {
        return (float) (velocity * CARRY_SEC * (1d - Math.exp(-seconds / CARRY_SEC)));
    }

    /** When, in seconds, a flick at {@code velocity} that leaves {@code after} for the rows gets to them. */
    static float carrySeconds(float velocity, float after) {
        return (float) (CARRY_SEC * Math.log(velocity / after));
    }
}
