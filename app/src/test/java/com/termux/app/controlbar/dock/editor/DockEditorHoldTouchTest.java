package com.termux.app.controlbar.dock.editor;

import static org.junit.Assert.assertEquals;

import android.view.MotionEvent;

import com.termux.app.controlbar.dock.editor.DockEditorHoldTouch.Verdict;

import org.junit.Test;

public class DockEditorHoldTouchTest {

    private static final int HELD = 3;
    private static final int OTHER = 5;

    @Test
    public void theHeldFingerMovesAndLiftsNormally() {
        assertEquals(Verdict.MOVE, DockEditorHoldTouch.of(MotionEvent.ACTION_MOVE, HELD, HELD, 0));
        assertEquals(Verdict.RELEASE, DockEditorHoldTouch.of(MotionEvent.ACTION_UP, HELD, HELD, 0));
    }

    @Test
    public void aSecondFingerDownEndsTheHoldWithNothingPlaced() {
        assertEquals(Verdict.CANCEL, DockEditorHoldTouch.of(MotionEvent.ACTION_POINTER_DOWN, HELD, OTHER, 0));
    }

    @Test
    public void theHeldFingersLiftAfterASecondFingerWentDownPlacesNothing() {
        assertEquals(Verdict.CANCEL, DockEditorHoldTouch.of(MotionEvent.ACTION_POINTER_UP, HELD, HELD, 0));
        // The other finger lifting is not the held one's business.
        assertEquals(Verdict.IGNORE, DockEditorHoldTouch.of(MotionEvent.ACTION_POINTER_UP, HELD, OTHER, 0));
        // A final UP that no longer carries the held finger places nothing either.
        assertEquals(Verdict.IGNORE, DockEditorHoldTouch.of(MotionEvent.ACTION_UP, HELD, OTHER, -1));
    }

    @Test
    public void aCancelEndsTheHold() {
        assertEquals(Verdict.CANCEL, DockEditorHoldTouch.of(MotionEvent.ACTION_CANCEL, HELD, 0, 0));
    }
}
