package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import com.termux.app.chrome.GlassBackdropCache;
import com.termux.app.chrome.WallpaperInk;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * Pong round 4 (a10-home2, a10-bar-zoom), review ruling: the "Home" pill on Home 2 stood on pale
 * beige while the bar's ink was solved on ADR 0014's shared whole-wallpaper measurement. The pill
 * wears a backing that holds the bar's ink to the body-text floor over any ground.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class PlacePillTest {

    /** pong a10: the face under the pill, the deep blue of the rest, the scheme's pale ink and accent. */
    private static final int BEIGE = 0xFFD5B7A5;
    private static final int NAVY = 0xFF08304A;
    private static final int THEME_INK = 0xFFF8DDD1;
    private static final int ACCENT = 0xFFFFB590;
    private static final int W = 1080;
    private static final int H = 2412;

    /**
     * The wallpaper two Home pages wide, sampled as the launcher samples it by default (Adaptive
     * legibility off: the whole picture's mean, GlassBackdropCache's shared path), the bar's ink
     * chosen on that face as the activity chooses it; Home 2's pill, at Home 2's pan, stands on beige.
     */
    @Test public void onHomeTwoTheLabelHoldsTheFloorOnWhatThePillReallyStandsOn() {
        Bitmap wallpaper = Bitmap.createBitmap(2 * W, H, Bitmap.Config.ARGB_8888);
        wallpaper.eraseColor(NAVY);
        // Home 2's screen (x from W): its left third pale beige.
        int[] beige = new int[360 * H];
        java.util.Arrays.fill(beige, BEIGE);
        wallpaper.setPixels(beige, 0, 360, W, 0, 360, H);
        GlassBackdropCache cache = new GlassBackdropCache();
        Rect whole = new Rect(0, 0, 2 * W, H);
        cache.setScope(new GlassBackdropCache.Scope() {
            @Override public boolean adaptive() { return false; }
            @NonNull @Override public Rect wholePicture() { return whole; }
        });
        // The production sampler's arithmetic over a frame captured at the screen's scale.
        cache.setSampler(rect -> GlassBackdropCache.sampleBitmapRegion(wallpaper, rect));
        Rect bar = new Rect(W + 16, 2020, 2 * W - 16, 2300);
        int wall = cache.wallpaperUnder(GlassBackdropCache.Band.DOCK, bar);
        int glassBase = 0xFF1B1B1F;
        int face = WallpaperInk.faceOf(wall, Color.TRANSPARENT, glassBase, 0.2f);
        int ink = ControlBarLegibility.ink(face, THEME_INK, ControlBarView.PLACE_TARGET);

        Rect pill = new Rect(W + 32, 2040, W + 290, 2120);
        int under = WallpaperInk.faceOf(GlassBackdropCache.sampleBitmapRegion(wallpaper, pill),
            Color.TRANSPARENT, glassBase, 0.2f);
        int tintOnly = ColorUtils.compositeColors(ColorUtils.setAlphaComponent(ACCENT, PlacePill.TINT_ALPHA), under);
        assertTrue("the accent's tint alone was faint: " + contrast(ink, tintOnly), contrast(ink, tintOnly) < 4.5);

        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ControlBarView view = new ControlBarView(activity, (ControlBarView.Listener)
            java.lang.reflect.Proxy.newProxyInstance(ControlBarView.Listener.class.getClassLoader(),
                new Class<?>[] {ControlBarView.Listener.class}, (proxy, method, args) -> null));
        view.setInks(ink, ACCENT);
        int body = PlacePill.bodyOver(under, view.placeBacking(), ACCENT);
        assertTrue("the label reads on Home 2's pill: " + contrast(ink, body), contrast(ink, body) >= 4.5);
        // And on any ground: the brightest and the darkest.
        assertTrue(contrast(ink, PlacePill.bodyOver(Color.WHITE, view.placeBacking(), ACCENT)) >= 4.5);
        assertTrue(contrast(ink, PlacePill.bodyOver(Color.BLACK, view.placeBacking(), ACCENT)) >= 4.5);
    }

    /** Through a crossing the backing follows the bar's blended ink, on one curve, never switching. */
    @Test public void theBackingFollowsTheInkAcrossACrossing() {
        int pale = 0xFFF0F0F0;
        int dark = 0xFF202020;
        int previous = PlacePill.backingColor(pale, ACCENT, 4.5);
        for (int i = 1; i <= 20; i++) {
            int ink = ControlBarLegibility.blend(pale, dark, i / 20f);
            int backing = PlacePill.backingColor(ink, ACCENT, 4.5);
            for (int shift = 0; shift <= 24; shift += 8) {
                int step = Math.abs(((backing >> shift) & 0xFF) - ((previous >> shift) & 0xFF));
                assertTrue("no jump at " + i + ": " + Integer.toHexString(previous) + " -> "
                    + Integer.toHexString(backing), step <= 64);
            }
            previous = backing;
        }
        assertEquals("pale ink: the dark halo", ReadingPill.backingColor(pale) & 0xFFFFFF,
            PlacePill.backingColor(pale, ACCENT, 4.5) & 0xFFFFFF);
    }

    private static double contrast(int ink, int ground) {
        return ColorUtils.calculateContrast(ink | 0xFF000000, ground | 0xFF000000);
    }
}
