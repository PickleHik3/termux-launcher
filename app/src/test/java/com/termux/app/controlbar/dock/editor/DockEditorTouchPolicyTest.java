package com.termux.app.controlbar.dock.editor;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class DockEditorTouchPolicyTest {

    /** The status row's claim is one of the underlying claims; the activity wiring stays untested. */
    @Test
    public void stagedEditorDoesNotDispatchToStatusRow() {
        assertFalse(DockEditorTouchPolicy.underlyingChromeMayClaim(true));
        assertTrue(DockEditorTouchPolicy.underlyingChromeMayClaim(false));
    }
}
