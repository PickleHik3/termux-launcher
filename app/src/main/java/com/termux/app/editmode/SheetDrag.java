package com.termux.app.editmode;

import androidx.annotation.NonNull;

/**
 * What a drag that starts on edit mode's sheet does to the sheet's height, as a bottom sheet does:
 * a drag up on a lowered sheet raises it before anything in it scrolls, and a drag down on a raised
 * sheet whose content is already at its top lowers it. Everything else stays the card's own (a
 * slider, a row of chips scrolling sideways, the list scrolling). Pure, so the rule is tested
 * without views; {@link SheetTouchFrame} feeds it the finger.
 */
public final class SheetDrag {

    /** What the drag so far asks of the sheet. */
    public enum Verdict {
        /** Still inside the touch slop: keep watching. */
        UNDECIDED,
        /** Raise the sheet and keep the rest of this drag. */
        RAISE,
        /** Lower the sheet and keep the rest of this drag. */
        LOWER,
        /** The card's own drag: stop watching it. */
        IGNORE
    }

    /**
     * A drag counts as vertical only when it moves this many times further up or down than across,
     * so a slider's or a chip row's sideways drag that wanders never moves the sheet.
     */
    static final float VERTICAL_RATIO = 1.5f;

    private SheetDrag() {}

    /**
     * The verdict for a drag that has moved {@code dx}, {@code dy} px since it went down (y grows
     * downwards), with {@code slop} the touch slop. {@code twoHeights}: the sheet has a raised and
     * a lowered height (a wide window and the Dock's Layout tab have one). {@code raised}: it stands
     * raised now. {@code contentAtTop}: nothing under the finger can scroll further up.
     */
    @NonNull
    public static Verdict judge(float dx, float dy, float slop, boolean twoHeights, boolean raised,
                                boolean contentAtTop) {
        if (!twoHeights) return Verdict.IGNORE;
        float across = Math.abs(dx);
        float along = Math.abs(dy);
        if (along <= slop && across <= slop) return Verdict.UNDECIDED;
        if (along < across * VERTICAL_RATIO) return Verdict.IGNORE;
        if (dy < 0) return raised ? Verdict.IGNORE : Verdict.RAISE;
        return raised && contentAtTop ? Verdict.LOWER : Verdict.IGNORE;
    }
}
