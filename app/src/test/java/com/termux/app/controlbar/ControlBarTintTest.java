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

/** The tint correction layer: a pure function of the kept face, the look's tint colour and the scheme's ink. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class ControlBarTintTest {

    private static final int WHITE = 0xFFFFFFFF;
    private static final int BLACK = 0xFF000000;
    private static final int MID_GREY = 0xFF808080;
    private static final int SATURATED = 0xFF00FF00;
    private static final double TEXT = OnGlass.TARGET_BODY_TEXT;

    private static final int DARK_SCHEME_TINT = 0xFF1C1B1F;
    private static final int PALE_INK = 0xFFE6E1E5;
    private static final int LIGHT_SCHEME_TINT = 0xFFFFFBFE;
    private static final int DARK_INK = 0xFF1C1B1F;

    private static int alpha(ControlBarTint.Result r) {
        return Color.alpha(r.layer);
    }

    private static double ratioOf(int face, ControlBarTint.Result r, int ink) {
        return OnGlass.ratio(OnGlass.opaque(ink),
            OnGlass.opaque(OnGlass.composite(r.layer, OnGlass.opaque(face))));
    }

    private static void assertSane(int face, int tint, int themeInk) {
        ControlBarTint.Result r = ControlBarTint.decide(face, tint, themeInk, TEXT);
        assertTrue("never negative and capped", alpha(r) >= 0 && alpha(r) <= ControlBarTint.DEEPEN);
        assertEquals("the colour is the look's", tint & 0x00FFFFFF, r.layer & 0x00FFFFFF);
        assertTrue("the chosen ink holds text on " + Integer.toHexString(face),
            ratioOf(face, r, r.ink) >= TEXT);
        double bare = OnGlass.ratio(OnGlass.opaque(themeInk), OnGlass.opaque(face));
        if (bare >= TEXT) assertEquals("already holds: no layer", 0, alpha(r));
        else assertTrue("the layer reads no worse than none", ratioOf(face, r, themeInk) >= bare);
    }

    @Test public void everyFaceHoldsInBothSchemes() {
        for (int face : new int[] {WHITE, BLACK, MID_GREY, SATURATED}) {
            assertSane(face, DARK_SCHEME_TINT, PALE_INK);
            assertSane(face, LIGHT_SCHEME_TINT, DARK_INK);
        }
    }

    @Test public void aDarkSchemeNeedsNothingOverADarkFaceAndDeepensOverABrightOne() {
        assertEquals(0, alpha(ControlBarTint.decide(BLACK, DARK_SCHEME_TINT, PALE_INK, TEXT)));
        int onMid = alpha(ControlBarTint.decide(MID_GREY, DARK_SCHEME_TINT, PALE_INK, TEXT));
        int onWhite = alpha(ControlBarTint.decide(WHITE, DARK_SCHEME_TINT, PALE_INK, TEXT));
        int onGreen = alpha(ControlBarTint.decide(SATURATED, DARK_SCHEME_TINT, PALE_INK, TEXT));
        assertTrue("deepens over mid-grey", onMid > 0);
        assertTrue(onWhite >= onMid);
        assertEquals("capped over white", ControlBarTint.DEEPEN, onWhite);
        assertTrue(onGreen > 0 && onGreen <= ControlBarTint.DEEPEN);
    }

    @Test public void aLightSchemeDoesTheMirror() {
        assertEquals(0, alpha(ControlBarTint.decide(WHITE, LIGHT_SCHEME_TINT, DARK_INK, TEXT)));
        assertEquals(ControlBarTint.DEEPEN,
            alpha(ControlBarTint.decide(BLACK, LIGHT_SCHEME_TINT, DARK_INK, TEXT)));
        assertTrue(alpha(ControlBarTint.decide(MID_GREY, LIGHT_SCHEME_TINT, DARK_INK, TEXT)) > 0);
    }

    @Test public void noFaceHasNoLayerAndTheThemesInk() {
        ControlBarTint.Result r = ControlBarTint.decide(0, DARK_SCHEME_TINT, PALE_INK, TEXT);
        assertEquals(0, alpha(r));
        assertEquals(PALE_INK, r.ink);
        assertEquals(0, alpha(ControlBarLegibility.tinted(0, DARK_SCHEME_TINT, PALE_INK, TEXT)));
    }

    @Test public void theTintColoursAlphaIsIgnored() {
        assertEquals(ControlBarTint.decide(WHITE, DARK_SCHEME_TINT, PALE_INK, TEXT).layer,
            ControlBarTint.decide(WHITE, 0x331C1B1F, PALE_INK, TEXT).layer);
    }

    /** 2026-12-11: a Look that owns no floor (Clear, Prism) gets no tint layer; the ink alone reads. */
    @Test
    public void aLookThatOwnsNoFloorGetsNoLayerAndTheInkMovesInstead() {
        assertEquals(ControlBarTint.DEEPEN, ControlBarTint.deepenFor(100));
        assertEquals(0, ControlBarTint.deepenFor(0));
        int white = 0xFFFFFFFF;
        ControlBarTint.Result whole = ControlBarTint.decide(white, DARK_SCHEME_TINT, PALE_INK, TEXT);
        org.junit.Assert.assertTrue("over white the pale ink buys a layer", alpha(whole) > 0);
        ControlBarTint.Result none = ControlBarTint.decide(white, DARK_SCHEME_TINT, PALE_INK, TEXT,
            ControlBarTint.deepenFor(0));
        assertEquals(0, alpha(none));
        org.junit.Assert.assertTrue("the ink moves to read on the bare face",
            com.termux.app.chrome.OnGlass.ratio(none.ink, white) >= TEXT - 0.01);
        ControlBarTint.Result half = ControlBarTint.decide(white, DARK_SCHEME_TINT, PALE_INK, TEXT,
            ControlBarTint.deepenFor(50));
        org.junit.Assert.assertTrue(alpha(half) <= ControlBarTint.deepenFor(50));
    }
}
