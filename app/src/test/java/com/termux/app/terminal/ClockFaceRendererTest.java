package com.termux.app.terminal;

import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Build;

import androidx.test.core.app.ApplicationProvider;


import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.TimeZone;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * The status bar's clock draws through {@link ClockFaceRenderer}. Its fit plan at the bar's
 * sizes must keep the face inside the budget the bar hands it, and the bar must report exactly
 * the renderer's plan and bounds.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.Q, application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ClockFaceRendererTest {

    /** 2026-07-23 04:05:06 UTC: a fixed time, so the date and minute-track text are fixed too. */
    private static final long WALL = 1_784_779_506_000L;
    private static final String[] FACES = {"flip", "lcd", "minimal", "minimal_medium", "led",
        "tape", "slab"};

    /**
     * {width budget dp, height budget dp}: wide, narrow and low boxes. Whatever the box, the face
     * fits it and its date row stays.
     */
    private static final float[][] BAR_BUDGETS = {
        {340f, 49f},
        {190f, 49f},
        {100f, 49f},
        {340f, 30f},
        {120f, 49f},
    };

    private TimeZone mSavedZone;

    @Before
    public void pinZone() {
        mSavedZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
    }

    @After
    public void restoreZone() {
        TimeZone.setDefault(mSavedZone);
    }

    @Test
    public void fitPlanAtBarSizes_keepsTheFaceInsideTheBudget() {
        Context context = ApplicationProvider.getApplicationContext();
        float density = context.getResources().getDisplayMetrics().density;
        int slot = Math.round(65f * density);
        for (String face : FACES) {
            for (boolean amPm : new boolean[] {false, true}) {
                for (float[] row : BAR_BUDGETS) {
                    float width = row[0] * density;
                    float height = row[1] * density;
                    ClockFaceRenderer renderer = new ClockFaceRenderer(context.getResources());
                    renderer.setStyle(face);
                    renderer.setUseAmPm(amPm);
                    renderer.updateTime(WALL, 1_000L);
                    float[] plan = renderer.fitPlan(width, height);
                    String label = face + (amPm ? " 12h " : " 24h ") + row[0] + "x" + row[1];
                    assertTrue(label + " scale " + plan[0],
                        plan[0] > 0f && plan[0] <= ClockFaceRenderer.FIT_MAX_SCALE);
                    assertTrue(label + " painted width " + plan[2], plan[2] <= width + 1e-3f);
                    assertEquals(label + " date kept", 1f, plan[1], 0f);

                    renderer.setFitBudget(width, height);
                    assertTrue(label + " painted column " + renderer.fullColumnPx(slot),
                        renderer.fullColumnPx(slot) <= height + 1e-3f);
                }
            }
        }
    }

    @Test
    public void everyFaceDrawsIntoAHostsBox() {
        Context context = ApplicationProvider.getApplicationContext();
        ClockFaceRenderer.Palette palette = new ClockFaceRenderer.Palette(Color.WHITE,
            Color.LTGRAY, Color.CYAN, Color.BLACK, Color.DKGRAY, Color.GRAY, Color.LTGRAY,
            Color.GRAY, Color.LTGRAY);
        int width = 200;
        int height = 80;
        for (String face : FACES) {
            ClockFaceRenderer renderer = new ClockFaceRenderer(context.getResources());
            assertTrue(renderer.setPalette(palette));
            renderer.setStyle(face);
            renderer.setLazyMode(true);
            renderer.updateTime(WALL, 1_000L);
            Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            renderer.draw(new Canvas(bitmap), width, height, 2_000L);
            assertTrue(face + " painted nothing", hasInk(bitmap));
        }
    }

    /**
     * A Clock widget behind a depth photo's subject: on a tablet in landscape its box can be about
     * 1200dp wide. A card's ceiling stops every face short of that box (on a phone, whose box is
     * about 300dp, it does not bind); the ceiling behind the subject fills it, stays inside it, and
     * draws.
     */
    @Test
    public void atWallpaperSizeTheLargeTypeVariantFillsTheBox() {
        Context context = ApplicationProvider.getApplicationContext();
        float density = context.getResources().getDisplayMetrics().density;
        // A tablet in landscape: a home view about 1280dp wide, the clock at its largest size.
        float width = 1200f * density;
        // The Clock's box shape behind the subject without a date line (DepthLook's moved clock).
        float height = width * 0.42f;
        ClockFaceRenderer.Palette palette = new ClockFaceRenderer.Palette(Color.WHITE,
            Color.WHITE, Color.WHITE, Color.BLACK, Color.BLACK, Color.BLACK, Color.BLACK,
            Color.GRAY, Color.WHITE);
        for (String face : FACES) {
            for (boolean amPm : new boolean[] {false, true}) {
                String label = face + (amPm ? " 12h" : " 24h");
                ClockFaceRenderer widget = ClockFaceRenderer.forWidget(context.getResources());
                widget.setStyle(face);
                widget.setSeconds(false);
                widget.setUseAmPm(amPm);
                widget.updateTime(WALL, 0L);
                ClockFaceRenderer wallpaper = ClockFaceRenderer.forWidget(context.getResources());
                wallpaper.setFitCeiling(ClockFaceRenderer.WALLPAPER_FIT_MAX_SCALE);
                wallpaper.setSeconds(false);
                wallpaper.setStyle(face);
                wallpaper.setUseAmPm(amPm);
                wallpaper.updateTime(WALL, 0L);
                assertTrue(label + " the wallpaper's face shows no seconds", !wallpaper.isShowingSeconds());
                float widgetScale = widget.fittedScale(width, height);
                float wallpaperScale = wallpaper.fittedScale(width, height);
                assertEquals(label + " the widget's ceiling stops it", ClockFaceRenderer.WIDGET_FIT_MAX_SCALE,
                    widgetScale, 1e-3f);
                assertTrue(label + " wallpaper scale " + wallpaperScale, wallpaperScale > widgetScale
                    && wallpaperScale <= ClockFaceRenderer.WALLPAPER_FIT_MAX_SCALE);
                float paintedWidth = wallpaper.fittedWidthPx(width, height);
                float column = wallpaper.fittedColumnPx(width, height);
                assertTrue(label + " painted width " + paintedWidth, paintedWidth <= width + 1e-2f);
                assertTrue(label + " painted column " + column, column <= height + 1e-2f);
                assertTrue(label + " fills the box: " + paintedWidth + "x" + column,
                    paintedWidth >= width * 0.98f || column >= height * 0.98f);

                assertTrue(wallpaper.setPalette(palette));
                wallpaper.setFitBudget(width, height);
                Bitmap bitmap = Bitmap.createBitmap(Math.round(width), Math.round(height),
                    Bitmap.Config.ARGB_8888);
                wallpaper.draw(new Canvas(bitmap), bitmap.getWidth(), bitmap.getHeight(), 0L);
                assertTrue(label + " painted nothing", hasInk(bitmap));
                assertTrue(label + " still turning", !wallpaper.hasRunningAnimation(1L));
                bitmap.recycle();
            }
        }
    }

    @Test
    public void anUnchangedPaletteKeepsWhatItResolved() {
        ClockFaceRenderer renderer = new ClockFaceRenderer(
            ApplicationProvider.getApplicationContext().getResources());
        ClockFaceRenderer.Palette palette = new ClockFaceRenderer.Palette(1, 2, 3, 4, 5, 6, 7, 8,
            9);
        assertTrue(renderer.setPalette(palette));
        assertTrue("the same roles must not re-resolve",
            !renderer.setPalette(new ClockFaceRenderer.Palette(1, 2, 3, 4, 5, 6, 7, 8, 9)));
        assertTrue(renderer.setPalette(new ClockFaceRenderer.Palette(1, 2, 3, 4, 5, 6, 7, 8,
            10)));
    }

    private static boolean hasInk(Bitmap bitmap) {
        for (int y = 0; y < bitmap.getHeight(); y++) {
            for (int x = 0; x < bitmap.getWidth(); x++) {
                if (Color.alpha(bitmap.getPixel(x, y)) != 0) return true;
            }
        }
        return false;
    }
}
