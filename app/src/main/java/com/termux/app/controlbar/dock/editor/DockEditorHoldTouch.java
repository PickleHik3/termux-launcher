package com.termux.app.controlbar.dock.editor;

import android.view.MotionEvent;

/**
 * What one event of a held touch means for hold-to-place: only the finger that picked the chip up
 * decides. A second finger going down, or the held finger lifting while another is down, ends the
 * hold with nothing placed. Pure, so the sequence is tested without a view.
 */
final class DockEditorHoldTouch {

    enum Verdict { IGNORE, MOVE, RELEASE, CANCEL }

    private DockEditorHoldTouch() {}

    /**
     * The finger the card follows before a chip is picked up: the one that went down, and when it
     * lifts while another is still down, that other one (the only finger left to pick a chip up).
     *
     * @param action     {@link MotionEvent#getActionMasked()}
     * @param followedId the pointer id followed so far
     * @param actionId   the pointer id of {@link MotionEvent#getActionIndex()}
     * @param otherId    a pointer id in the event other than {@code actionId} ({@code actionId} when alone)
     */
    static int followed(int action, int followedId, int actionId, int otherId) {
        if (action == MotionEvent.ACTION_DOWN) return actionId;
        if (action == MotionEvent.ACTION_POINTER_UP && actionId == followedId) return otherId;
        return followedId;
    }

    /**
     * @param action        {@link MotionEvent#getActionMasked()}
     * @param heldId        the pointer id remembered at DOWN
     * @param actionId      the pointer id of {@link MotionEvent#getActionIndex()}
     * @param heldIndex     {@link MotionEvent#findPointerIndex(int)} of {@code heldId}, -1 when it is not in the event
     */
    static Verdict of(int action, int heldId, int actionId, int heldIndex) {
        switch (action) {
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                return Verdict.CANCEL;
            case MotionEvent.ACTION_POINTER_UP:
                return actionId == heldId ? Verdict.CANCEL : Verdict.IGNORE;
            case MotionEvent.ACTION_MOVE:
                return heldIndex < 0 ? Verdict.IGNORE : Verdict.MOVE;
            case MotionEvent.ACTION_UP:
                return heldIndex < 0 ? Verdict.IGNORE : Verdict.RELEASE;
            default:
                return Verdict.IGNORE;
        }
    }
}
