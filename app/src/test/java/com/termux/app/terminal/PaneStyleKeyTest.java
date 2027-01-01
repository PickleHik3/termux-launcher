package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.ColorFilter;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import android.app.Application;

/**
 * The pane style is a live view onto the activity's state, so two reads of it can only be told
 * apart by what they answer. The key is that answer, and the chrome passes skip re-dressing the
 * panes while it holds.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class PaneStyleKeyTest {

    private static class Style implements PaneSurfaceStyle {
        boolean glass = true;
        boolean border = true;
        Bitmap frame = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888);
        final Rect frameRect = new Rect(0, 0, 1080, 2412);
        int tint = 0x80102030;
        boolean rim;
        int grain = 12;
        float radiusPx = 26f;
        int radiusDp = -1;
        int gap = 6;
        Bitmap wallBehind;
        int wallBehindColor = 0x40000000;
        com.termux.app.chrome.GlassRefraction.Look refraction;
        Bitmap clearFrame;
        int grainLayersBuilt;

        @Override public boolean isPaneGlassActive() { return glass; }
        @Override public boolean paneBorderEnabled() { return border; }
        @Override public int paneGlassBlurDp() { return 0; }
        @Nullable @Override public Bitmap paneGlassBlurFrame() { return frame; }
        @NonNull @Override public Rect paneGlassBlurFrameRect() { return frameRect; }
        @Nullable @Override public ColorFilter paneGlassFrostFilter() { return null; }
        @Override public int paneGlassTintColor() { return tint; }
        @Override public boolean paneGlassRimWanted() { return rim; }
        @Nullable @Override public Drawable paneGlassGrainLayer() {
            grainLayersBuilt++;
            return null;
        }
        @Override public int paneGlassGrainStrength() { return grain; }
        @Override public float paneGlassCornerRadiusPx() { return radiusPx; }
        @Override public int paneCornerRadiusDp() { return radiusDp; }
        @Override public int paneGapDp() { return gap; }
        @Nullable @Override public Bitmap wallBehindFrame() { return wallBehind; }
        @Override public int wallBehindColor() { return wallBehindColor; }
        @Nullable @Override public com.termux.app.chrome.GlassRefraction.Look paneGlassRefraction() {
            return refraction;
        }
        @Nullable @Override public Bitmap paneGlassClearFrame() { return clearFrame; }
    }

    @Test
    public void twoReadsThatAnswerTheSameAreTheSameKey() {
        Style style = new Style();
        PaneStyleKey first = PaneStyleKey.of(style);
        assertEquals(first, PaneStyleKey.of(style));
        assertEquals(first.hashCode(), PaneStyleKey.of(style).hashCode());
    }

    @Test
    public void theKeyIsAValueNotALiveView() {
        Style style = new Style();
        PaneStyleKey before = PaneStyleKey.of(style);
        // The frame rect is handed out by reference and moved in place by the blur cache.
        style.frameRect.offset(0, 40);
        assertNotEquals(before, PaneStyleKey.of(style));
    }

    @Test
    public void everyAnswerAPaneIsDressedWithMovesTheKey() {
        Style style = new Style();
        PaneStyleKey base = PaneStyleKey.of(style);

        style.frame = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888);
        assertNotEquals("a new blur frame", base, PaneStyleKey.of(style));
        base = PaneStyleKey.of(style);

        style.glass = false;
        assertNotEquals(base, PaneStyleKey.of(style));
        style.glass = true;

        // The border preference dresses the pages with a plain line even with the glass off.
        style.border = false;
        assertNotEquals(base, PaneStyleKey.of(style));
        style.border = true;

        style.tint = 0x00000000;
        assertNotEquals(base, PaneStyleKey.of(style));
        style.tint = 0x80102030;

        // The preset's gradient rim is drawn by the pane, so a switch to it re-dresses the panes.
        style.rim = true;
        assertNotEquals(base, PaneStyleKey.of(style));
        style.rim = false;

        style.grain = 0;
        assertNotEquals(base, PaneStyleKey.of(style));
        style.grain = 12;

        style.radiusPx = 0f;
        assertNotEquals(base, PaneStyleKey.of(style));
        style.radiusPx = 26f;

        style.radiusDp = 8;
        assertNotEquals(base, PaneStyleKey.of(style));
        style.radiusDp = -1;

        style.gap = 0;
        assertNotEquals(base, PaneStyleKey.of(style));
        style.gap = 6;

        style.wallBehind = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888);
        assertNotEquals(base, PaneStyleKey.of(style));
        style.wallBehind = null;

        style.wallBehindColor = 0;
        assertNotEquals(base, PaneStyleKey.of(style));
        style.wallBehindColor = 0x40000000;

        // Fancier Glass switching on, and a knob moving while it is on, each re-dress the slabs.
        style.refraction = com.termux.app.chrome.GlassRefraction.Look.DEFAULT;
        assertNotEquals(base, PaneStyleKey.of(style));
        PaneStyleKey refracting = PaneStyleKey.of(style);
        style.refraction = new com.termux.app.chrome.GlassRefraction.Look(9, 20, 60);
        assertNotEquals(refracting, PaneStyleKey.of(style));
        style.refraction = null;

        // The edge's clear frame landing, or going, re-dresses the slabs too.
        style.clearFrame = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888);
        assertNotEquals(base, PaneStyleKey.of(style));
        style.clearFrame = null;

        assertEquals("and back where it started", base, PaneStyleKey.of(style));
    }

    @Test
    public void takingTheKeyBuildsNoGrainLayer() {
        // The grain layer is a fresh drawable per call; its strength stands in for it.
        Style style = new Style();
        PaneStyleKey.of(style);
        assertEquals(0, style.grainLayersBuilt);
    }

    @Test
    public void onlyTheWallGroundMovedIsTold() {
        Style style = new Style();
        PaneStyleKey before = PaneStyleKey.of(style);
        style.wallBehindColor = 0x7f00ff00;
        PaneStyleKey after = PaneStyleKey.of(style);
        assertNotEquals(before, after);
        assertTrue(after.sameButWallGround(before));
        assertEquals("wallBehindColor", after.movedFields(before));
    }

    @Test
    public void anotherFieldMovingToo() {
        Style style = new Style();
        PaneStyleKey before = PaneStyleKey.of(style);
        style.wallBehindColor = 0x7f00ff00;
        style.tint = 0x11223344;
        PaneStyleKey after = PaneStyleKey.of(style);
        assertFalse(after.sameButWallGround(before));
        // Off Trmx a float is dressed with the style itself, so the float fields add nothing.
        assertEquals("tint,wallBehindColor", after.movedFields(before));
    }

    @Test
    public void equalKeysAndNullAreNotWallGroundOnly() {
        Style style = new Style();
        PaneStyleKey key = PaneStyleKey.of(style);
        assertFalse(key.sameButWallGround(PaneStyleKey.of(style)));
        assertEquals("", key.movedFields(PaneStyleKey.of(style)));
        assertFalse(key.sameButWallGround(null));
        assertEquals("all", key.movedFields(null));
    }

    @Test
    public void aHomeFloatStyleMovingMovesTheKeyAlone() {
        Style floats = new Style();
        Style style = new Style() {
            @Override public PaneSurfaceStyle forHomeFloat() { return floats; }
        };
        PaneStyleKey before = PaneStyleKey.of(style);
        floats.tint = 0x11223344;
        PaneStyleKey after = PaneStyleKey.of(style);
        assertFalse(after.equals(before));
        assertEquals("floatTint", after.movedFields(before));
    }

    @Test
    public void noFloatOnScreenAsksNoFloatLook() {
        Style floats = new Style();
        Style style = new Style() {
            @Override public PaneSurfaceStyle forHomeFloat() { return floats; }
        };
        PaneStyleKey none = PaneStyleKey.of(style, false);
        floats.tint = 0x11223344;
        assertEquals(none, PaneStyleKey.of(style, false));
        assertNotEquals(none, PaneStyleKey.of(style, true));
    }

    @Test
    public void aStyleThatIsItsOwnFloatLookAddsNothing() {
        Style style = new Style();
        assertEquals(PaneStyleKey.of(style, false), PaneStyleKey.of(style, true));
    }

    /** A float's clearer edge frame moving re-dresses the floats (it is the Windows Blur's under Trmx). */
    @Test
    public void theFloatsClearFrameMovesTheKey() {
        Style base = new Style();
        Style floats = new Style() {
            @NonNull @Override public PaneSurfaceStyle forHomeFloat() { return this; }
        };
        Style withFloat = new Style() {
            @NonNull @Override public PaneSurfaceStyle forHomeFloat() { return floats; }
        };
        PaneStyleKey before = PaneStyleKey.of(withFloat, true);
        floats.clearFrame = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888);
        PaneStyleKey after = PaneStyleKey.of(withFloat, true);
        org.junit.Assert.assertNotEquals(before, after);
        org.junit.Assert.assertEquals("no float on screen asks nothing of it",
            PaneStyleKey.of(withFloat, false), PaneStyleKey.of(withFloat, false));
    }
}
