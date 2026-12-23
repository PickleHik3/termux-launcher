package com.termux.app.launcher.icon;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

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
        resources.getDisplayMetrics().density = DENSITY;
    }

    private AppDeckArt renderAdaptive() {
        Drawable foreground = new InsetDrawable(new ColorDrawable(FOREGROUND), 0.4f);
        AdaptiveIconDrawable icon = new AdaptiveIconDrawable(new ColorDrawable(BACKGROUND), foreground);
        return AppDeckArtRenderer.render(resources, icon, DENSITY);
    }

    private AppDeckArt renderLegacy() {
        Bitmap square = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
        new Canvas(square).drawColor(FOREGROUND);
        return AppDeckArtRenderer.render(resources, new BitmapDrawable(resources, square), DENSITY);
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

    @Test
    public void legacySquareIsCutToTheCircleAndKeepsItsCentre() {
        AppDeckArt art = renderLegacy();
        assertNotNull(art);
        int d = AppDeckGeometry.diameterPx(DENSITY);
        assertEquals(d, art.icon.getWidth());
        for (int[] corner : new int[][] {{0, 0}, {d - 1, 0}, {0, d - 1}, {d - 1, d - 1}}) {
            assertEquals(0, art.icon.getPixel(corner[0], corner[1]) >>> 24);
        }
        assertEquals(FOREGROUND, art.icon.getPixel(d / 2, d / 2));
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
