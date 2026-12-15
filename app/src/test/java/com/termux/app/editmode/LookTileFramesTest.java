package com.termux.app.editmode;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;

import org.junit.Test;

public class LookTileFramesTest {

    @Test
    public void hardwareTileIsCopiedBeforePixelAccess() {
        assertTrue(LookTileFrames.needsSoftwareCopy(Bitmap.Config.HARDWARE, false));
        assertTrue(LookTileFrames.needsSoftwareCopy(Bitmap.Config.HARDWARE, true));
    }

    @Test
    public void immutableOrUnknownTileIsCopied() {
        assertTrue(LookTileFrames.needsSoftwareCopy(Bitmap.Config.ARGB_8888, false));
        assertTrue(LookTileFrames.needsSoftwareCopy(null, true));
    }

    @Test
    public void mutableSoftwareTileIsUsedAsIs() {
        assertFalse(LookTileFrames.needsSoftwareCopy(Bitmap.Config.ARGB_8888, true));
    }
}
