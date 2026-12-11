package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Color;

import com.termux.app.chrome.OnGlass;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = android.os.Build.VERSION_CODES.P, application = android.app.Application.class)
public class WindowInkFloorTest {

    private static final int WHITE = Color.WHITE;
    private static final int GROUND = Color.BLACK;
    private static final int PALE = Color.WHITE;
    /** Windows Opacity 40, where the dark theme over a white wallpaper left pale text short. */
    private static final int ALPHA_40 = WindowLook.glassAlpha(40);

    private static double ratioAt(int alpha, int backdrop) {
        int surface = OnGlass.opaque(OnGlass.composite(OnGlass.withAlpha(GROUND, alpha), backdrop));
        return OnGlass.ratio(PALE, surface);
    }

    @Test
    public void paleInkOverABrightWallpaperDarkensTheGroundToTheBodyTarget() {
        assertTrue("the case is short before the floor", ratioAt(ALPHA_40, WHITE) < OnGlass.TARGET_BODY_TEXT);
        int alpha = WindowInkFloor.groundAlpha(true, ALPHA_40, WHITE, GROUND, PALE);
        assertTrue("darker than the Look's", alpha > ALPHA_40);
        assertTrue("pale text reads at 4.5:1, was " + ratioAt(alpha, WHITE),
            ratioAt(alpha, WHITE) >= OnGlass.TARGET_BODY_TEXT - 0.01);
    }

    @Test
    public void theFloorIsJustEnough() {
        int alpha = WindowInkFloor.groundAlpha(true, ALPHA_40, WHITE, GROUND, PALE);
        assertTrue("a few steps lighter no longer reads",
            ratioAt(alpha - 4, WHITE) < OnGlass.TARGET_BODY_TEXT);
    }

    @Test
    public void withoutPaleInkHeldTheWindowsOpacityStands() {
        assertEquals(ALPHA_40, WindowInkFloor.groundAlpha(false, ALPHA_40, WHITE, GROUND, PALE));
        assertEquals(0, WindowInkFloor.groundAlpha(false, 0, WHITE, GROUND, PALE));
    }

    @Test
    public void aDarkWallpaperNeedsNoFloor() {
        int dark = Color.rgb(20, 24, 30);
        assertEquals(ALPHA_40, WindowInkFloor.groundAlpha(true, ALPHA_40, dark, GROUND, PALE));
    }

    @Test
    public void nothingReadYetLeavesTheLooksAlpha() {
        assertEquals(ALPHA_40, WindowInkFloor.groundAlpha(true, ALPHA_40, Color.TRANSPARENT, GROUND, PALE));
    }

    @Test
    public void aLookThatOwnsNoFloorKeepsItsOpacityAndAPartShareLiftsPartWay() {
        int whole = WindowInkFloor.groundAlpha(true, ALPHA_40, WHITE, GROUND, PALE);
        assertTrue(whole > ALPHA_40);
        assertEquals(ALPHA_40, WindowInkFloor.groundAlpha(true, ALPHA_40, WHITE, GROUND, PALE, 0));
        assertEquals(whole, WindowInkFloor.groundAlpha(true, ALPHA_40, WHITE, GROUND, PALE, 100));
        int half = WindowInkFloor.groundAlpha(true, ALPHA_40, WHITE, GROUND, PALE, 50);
        assertTrue(half > ALPHA_40 && half < whole);
    }

    @Test
    public void theExtremesOfWindowsOpacity() {
        assertEquals("opaque stays opaque", 255,
            WindowInkFloor.groundAlpha(true, 255, WHITE, GROUND, PALE));
        int fromClear = WindowInkFloor.groundAlpha(true, 0, WHITE, GROUND, PALE);
        assertTrue("a clear window over white still reads, was " + ratioAt(fromClear, WHITE),
            ratioAt(fromClear, WHITE) >= OnGlass.TARGET_BODY_TEXT - 0.01);
    }
}
