package com.termux.app.chrome;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class KeyboardLookBlendTest {

    @Test
    public void floatingArrivalKeepsKeysHostBare() {
        // While floating the frame alone owns the material, so no blend goes on the keys' host
        // and the keys' host is held bare, through a crossing and on its cancel.
        assertFalse(KeyboardMaterialHost.blendOnKeysHost(true));
        assertTrue(KeyboardMaterialHost.keysHostBare(true));
    }

    @Test
    public void dockedKeepsItsBlend() {
        assertTrue(KeyboardMaterialHost.blendOnKeysHost(false));
        assertFalse(KeyboardMaterialHost.keysHostBare(false));
    }
}
