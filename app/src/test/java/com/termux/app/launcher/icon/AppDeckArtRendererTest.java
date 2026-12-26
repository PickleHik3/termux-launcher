package com.termux.app.launcher.icon;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.os.Build;

import com.termux.app.launcher.model.AppRef;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** Pixels of the rendered art, which needs native graphics. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = {Build.VERSION_CODES.P}, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class AppDeckArtRendererTest {

    private static final float DENSITY = 3f;
    private static final int BACKGROUND = 0xFF2040C0;
    private static final int FOREGROUND = 0xFFF0B020;

    private Resources resources;

    @Before
    public void setUp() {
        resources = RuntimeEnvironment.getApplication().getResources();
    }

    private AppDeckArt renderAdaptive() {
        Drawable foreground = new InsetDrawable(new ColorDrawable(FOREGROUND), 0.4f);
        AdaptiveIconDrawable icon = new AdaptiveIconDrawable(new ColorDrawable(BACKGROUND), foreground);
        return AppDeckArtRenderer.render(resources, icon, DENSITY, DENSITY);
    }

    private AppDeckArt renderLegacy() {
        Bitmap square = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
        new Canvas(square).drawColor(FOREGROUND);
        return AppDeckArtRenderer.render(resources, new BitmapDrawable(resources, square), DENSITY, DENSITY);
    }

    @Test
    public void adaptiveIconIsMaskedToTheCircleWithItsOwnColours() {
        AppDeckArt art = renderAdaptive();
        assertNotNull(art);
        int d = AppDeckGeometry.diameterPx(DENSITY);
        assertEquals(102, d);
        assertEquals(d, art.icon.getWidth());
        assertEquals(d, art.icon.getHeight());
        for (int[] corner : new int[][] {{0, 0}, {d - 1, 0}, {0, d - 1}, {d - 1, d - 1}}) {
            assertEquals(0, art.icon.getPixel(corner[0], corner[1]) >>> 24);
        }
        // Just inside the rim, clear of the 0.6 dp highlight: the app's own background, no plate.
        assertEquals(BACKGROUND, art.icon.getPixel(d / 2, 4));
        assertEquals(BACKGROUND, art.icon.getPixel(4, d / 2));
        assertEquals(FOREGROUND, art.icon.getPixel(d / 2, d / 2));
    }

    /** Monochrome icons takes an icon's colour and nothing else: the Dock's picture keeps its shape. */
    @Test
    public void aGreyAdaptiveIconIsDrawnAsItsColouredSelfIs() {
        Drawable foreground = new InsetDrawable(new ColorDrawable(FOREGROUND), 0.4f);
        Drawable grey = GreyArtwork.of(resources,
            new AdaptiveIconDrawable(new ColorDrawable(BACKGROUND), foreground));
        Bitmap icon = AppDeckArtRenderer.render(resources, grey, DENSITY, DENSITY).icon;
        Bitmap coloured = renderAdaptive().icon;
        for (int y = 0; y < icon.getHeight(); y++) {
            for (int x = 0; x < icon.getWidth(); x++) {
                int pixel = icon.getPixel(x, y);
                assertEquals(coloured.getPixel(x, y) >>> 24, pixel >>> 24);
                assertEquals((pixel >> 16) & 0xFF, pixel & 0xFF);
                assertEquals((pixel >> 8) & 0xFF, pixel & 0xFF);
            }
        }
        int d = icon.getWidth();
        assertNotEquals(icon.getPixel(d / 2, 4), icon.getPixel(d / 2, d / 2));
    }

    /** An icon pack's square came out of the Dock's circle cropped, and unlike itself on Home. */
    @Test
    public void anIconInItsOwnShapeKeepsItAndCastsItsOwnShadow() {
        AppDeckArt art = renderLegacy();
        assertNotNull(art);
        int d = AppDeckGeometry.diameterPx(DENSITY);
        assertEquals(d, art.icon.getWidth());
        int in = Math.round(d * 0.035f) + 2;
        for (int[] corner : new int[][] {{in, in}, {d - 1 - in, in}, {in, d - 1 - in}, {d - 1 - in, d - 1 - in}}) {
            assertEquals(FOREGROUND, art.icon.getPixel(corner[0], corner[1]));
        }

        assertFalse(art.isCircle());
        Bitmap shadow = art.ownShadow;
        int side = shadow.getWidth();
        int pad = Math.round(AppDeckArtRenderer.shadowPadPx(DENSITY) * side
            / (d + 2f * AppDeckArtRenderer.shadowPadPx(DENSITY)));
        int middle = shadow.getPixel(side / 2, side / 2) >>> 24;
        assertEquals(255 * AppDeckGeometry.SHADOW_ALPHA, middle, 3f);
        assertTrue("it reaches the corner a circle leaves empty",
            shadow.getPixel(pad + in / 2 + 2, pad + in / 2 + 2) >>> 24 > middle / 2);
        assertEquals("and ends inside its bitmap", 0, shadow.getPixel(0, 0) >>> 24);
        assertTrue("an adaptive icon shares the circle's", renderAdaptive().isCircle());
    }

    /** Most apps' icons hold pictures, which the store flattens through the phone's own mask before the Dock sees them. */
    @Test
    public void anAdaptiveIconTheStoreFlattenedIsACircleStill() {
        Bitmap layer = Bitmap.createBitmap(284, 284, Bitmap.Config.ARGB_8888);
        new Canvas(layer).drawColor(BACKGROUND);
        for (boolean monochrome : new boolean[] {false, true}) {
            LauncherIconStore store = new LauncherIconStore(resources, 256, ref ->
                new AdaptiveIconDrawable(new BitmapDrawable(resources, layer), new BitmapDrawable(resources, layer)));
            store.setMonochrome(monochrome);
            Drawable held = store.artwork(new AppRef("com.example.app", "Main"));
            assertTrue("flattened", held instanceof BitmapDrawable);
            // As a bar holds it: a copy of its own.
            Drawable copy = held.getConstantState().newDrawable(resources);
            AppDeckArt art = AppDeckArtRenderer.render(resources, copy, DENSITY, DENSITY);
            assertTrue("monochrome " + monochrome, art.isCircle());
            assertTrue(AppDeckArtRenderer.isCircle(copy));
            int in = Math.round(AppDeckGeometry.diameterPx(DENSITY) * 0.035f) + 2;
            assertEquals("cut to it", 0, art.icon.getPixel(in, in) >>> 24);
        }
    }

    @Test
    public void reflectionIsHalfHeightAndFadesToNothingAtItsBottom() {
        for (AppDeckArt art : new AppDeckArt[] {renderAdaptive(), renderLegacy()}) {
            int w = art.reflection.getWidth();
            assertEquals(art.icon.getHeight() / 2, art.reflection.getHeight());
            int bottom = art.reflection.getHeight() - 1;
            int maxAlpha = 0;
            for (int x = 0; x < w; x++) {
                maxAlpha = Math.max(maxAlpha, art.reflection.getPixel(x, bottom) >>> 24);
            }
            assertEquals(0, maxAlpha);
            assertNotNull(art.reflection);
            // The top of the mirror is the icon's bottom edge: visible at its centre.
            assertEquals(true, (art.reflection.getPixel(w / 2, 0) >>> 24) > 0);
        }
    }
}
