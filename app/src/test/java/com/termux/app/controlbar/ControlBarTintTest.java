package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Color;
import android.os.Build;

import com.termux.app.chrome.OnGlass;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The adaptive tint: a pure function of the kept face, the look's tint and the scheme's ink. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class ControlBarTintTest {

    private static final int WHITE = 0xFFFFFFFF;
    private static final int BLACK = 0xFF000000;
    private static final int MID_GREY = 0xFF808080;
    private static final int SATURATED = 0xFF00FF00;
    private static final int RED = 0xFFFF0000;
    private static final double TEXT = OnGlass.TARGET_BODY_TEXT;
    private static final double GLYPH = OnGlass.TARGET_LARGE_TEXT;

    private static final int DARK_SCHEME_TINT = (133 << 24) | 0x1C1B1F;
    private static final int PALE_INK = 0xFFE6E1E5;
    private static final int LIGHT_SCHEME_TINT = (133 << 24) | 0xFFFBFE;
    private static final int DARK_INK = 0xFF1C1B1F;

    private static int alpha(ControlBarTint.Result r) {
        return Color.alpha(r.tint);
    }

    private static double ratio(int face, ControlBarTint.Result r) {
        return OnGlass.ratio(OnGlass.opaque(r.ink), OnGlass.opaque(OnGlass.composite(r.tint, OnGlass.opaque(face))));
    }

    private static void assertHolds(int face, int tint, int ink) {
        ControlBarTint.Result r = ControlBarTint.decide(face, tint, ink, TEXT);
        assertTrue("text 4.5 on " + Integer.toHexString(face) + ": " + ratio(face, r), ratio(face, r) >= TEXT);
        assertTrue(ratio(face, r) >= GLYPH);
        int base = Color.alpha(tint);
        assertTrue(alpha(r) >= ControlBarTint.floor(base));
        assertTrue(alpha(r) <= ControlBarTint.ceiling(base));
        assertEquals("the colour is the look's", tint & 0x00FFFFFF, r.tint & 0x00FFFFFF);
    }

    @Test public void everyFaceHoldsTextAndGlyphsInBothSchemes() {
        for (int face : new int[] {WHITE, BLACK, MID_GREY, SATURATED, RED}) {
            assertHolds(face, DARK_SCHEME_TINT, PALE_INK);
            assertHolds(face, LIGHT_SCHEME_TINT, DARK_INK);
        }
    }

    @Test public void aBrightFaceDeepensADarkSchemesTintAndADarkOneThinsIt() {
        int base = Color.alpha(DARK_SCHEME_TINT);
        int onWhite = alpha(ControlBarTint.decide(WHITE, DARK_SCHEME_TINT, PALE_INK, TEXT));
        int onMid = alpha(ControlBarTint.decide(MID_GREY, DARK_SCHEME_TINT, PALE_INK, TEXT));
        int onBlack = alpha(ControlBarTint.decide(BLACK, DARK_SCHEME_TINT, PALE_INK, TEXT));
        assertTrue("deepens over white", onWhite > base);
        assertTrue(onWhite >= onMid && onMid >= onBlack);
        assertEquals("thins over black to the floor", ControlBarTint.floor(base), onBlack);
        assertTrue(onWhite <= ControlBarTint.ceiling(base));
    }

    @Test public void aLightSchemeDoesTheMirror() {
        int base = Color.alpha(LIGHT_SCHEME_TINT);
        int onWhite = alpha(ControlBarTint.decide(WHITE, LIGHT_SCHEME_TINT, DARK_INK, TEXT));
        int onBlack = alpha(ControlBarTint.decide(BLACK, LIGHT_SCHEME_TINT, DARK_INK, TEXT));
        assertEquals(ControlBarTint.floor(base), onWhite);
        assertTrue(onBlack > base);
    }

    @Test public void noFaceKeepsTheLooksTintAndTheThemesInk() {
        ControlBarTint.Result r = ControlBarTint.decide(0, DARK_SCHEME_TINT, PALE_INK, TEXT);
        assertEquals(DARK_SCHEME_TINT, r.tint);
        assertEquals(PALE_INK, r.ink);
        ControlBarTint.Result viaLegibility = ControlBarLegibility.tinted(0, DARK_SCHEME_TINT, PALE_INK, TEXT);
        assertEquals(r.tint, viaLegibility.tint);
    }

    @Test public void aTransparentLookStillMayDeepenWithinTheBound() {
        int clear = 0x001C1B1F;
        ControlBarTint.Result r = ControlBarTint.decide(WHITE, clear, PALE_INK, TEXT);
        assertTrue(alpha(r) <= ControlBarTint.DEEPEN);
    }
}
