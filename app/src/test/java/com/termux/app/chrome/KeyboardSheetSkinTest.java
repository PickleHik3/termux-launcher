package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * The keyboard under the open drawer wears the drawer's dim as the drawer's glass shows it. A
 * Live drawer's picture carries the dim (its veil), so the keyboard's sheet, a stored picture of
 * the wallpaper that would hide a dim laid beneath it, lays it over its glass (pong 2026-12-18:
 * the keyboard read lighter than the dimmed drawer); a stored drawer's frost hides the dim, and
 * so does the keyboard's.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class KeyboardSheetSkinTest {

    private static final int WALLPAPER_PICTURE = 0xFF0078F0;

    @Test
    public void overALiveDrawerTheSheetWearsTheDimItsPictureWouldHide() {
        KeyboardSheetSkin skin = new KeyboardSheetSkin();
        skin.setSheet(new ColorDrawable(WALLPAPER_PICTURE), 0);
        skin.setFraction(1f);
        skin.setDim(128);

        skin.setDimOverGlass(false);
        assertEquals("a stored drawer's frost hides its dim, and so does the keyboard's",
            WALLPAPER_PICTURE, drawn(skin.dress(null)));

        skin.setDimOverGlass(true);
        int dimmed = drawn(skin.dress(null));
        assertNear("the Live drawer's dim darkens the keyboard's glass too", 0x78 / 2,
            (dimmed >> 8) & 0xFF, 2);
    }

    private static int drawn(Drawable drawable) {
        Bitmap bitmap = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888);
        drawable.setBounds(0, 0, 20, 20);
        drawable.draw(new Canvas(bitmap));
        return bitmap.getPixel(10, 10);
    }

    private static void assertNear(String message, int expected, int actual, int slack) {
        org.junit.Assert.assertTrue(message + " (" + actual + " vs " + expected + ")",
            Math.abs(actual - expected) <= slack);
    }
}
