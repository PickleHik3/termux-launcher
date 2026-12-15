package com.termux.x11;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class NativeContextStateTest {
    @Test public void aViewWithoutAContextNeedsOneOnAttach() {
        assertTrue(NativeContextState.needsNewContext(0));
        assertFalse(NativeContextState.needsNewContext(0x7f00001234L));
    }

    @Test public void onlyALiveContextCanTakeAConnection() {
        assertFalse(NativeContextState.canTakeConnection(0));
        assertTrue(NativeContextState.canTakeConnection(0x7f00001234L));
    }
}
