package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Build;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * The frame bake's software route (below Android 12, or after a GPU bake failed): the colour
 * after the blur. Publishing is {@link HardwareFrameTest}'s; the GPU route does both in one pass
 * and is proven on the phone.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class FrameBakeTest {

    private static final int MUTED = Color.rgb(150, 110, 100);

    @Test
    public void aBlurredFrameCarriesTheGlassColour() {
        Bitmap blurred = filled(MUTED);

        Bitmap frame = FrameBake.finish(blurred, 12, 150, GlassFrameTint.NONE, false);

        assertNotNull(frame);
        assertTrue("the blurred copy is the bake's own, and let go", blurred.isRecycled());
        assertEquals("Vibrancy is baked into what the glass samples",
            GlassVibrancy.apply(GlassVibrancy.bakeMatrix(150, GlassFrameTint.NONE), MUTED),
            frame.getPixel(0, 0));
    }

    private static Bitmap filled(int colour) {
        Bitmap bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(colour);
        return bitmap;
    }
}
