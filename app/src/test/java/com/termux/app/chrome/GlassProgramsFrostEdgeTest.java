package com.termux.app.chrome;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.Build;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * With Live blur on, a widget's card takes the stored route over a still wallpaper and the live
 * one over a moving wallpaper (ADR 0067). The live route's edge keeps the frost, so the stored
 * route's binds no sharp picture for it then; every other surface keeps its sharp edge.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class)
public class GlassProgramsFrostEdgeTest {

    private final Bitmap mFrame = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
    private final Bitmap mClear = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888);

    @Before
    public void recordPrograms() {
        GlassRefraction.Program.setFactoryForTest(
            density -> GlassRefraction.Program.recording(density, new RecordingUniforms()));
    }

    @After
    public void reset() {
        GlassRefraction.Program.setFactoryForTest(null);
        GlassPrograms.setLiveOn(false);
    }

    private GlassPrograms dressed(boolean card) {
        GlassPrograms programs = new GlassPrograms(new Paint(), null);
        programs.setFrostsWhileLive(card);
        programs.dress(GlassRefraction.Look.DEFAULT, 2f,
            new BitmapShader(mFrame, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP), null);
        programs.setClarity(mFrame, mClear,
            new BitmapShader(mClear, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        return programs;
    }

    @Test
    public void withLiveBlurOnAWidgetsCardKeepsAFrostedEdgeAndOtherGlassItsSharpOne() {
        GlassPrograms.setLiveOn(true);
        assertFalse(dressed(true).bindsClarity());
        assertTrue(dressed(false).bindsClarity());
    }

    @Test
    public void withLiveBlurOffAWidgetsCardShowsTheSharpEdge() {
        GlassPrograms.setLiveOn(false);
        assertTrue(dressed(true).bindsClarity());
    }

    @Test
    public void aLiveBlurToggleBetweenWearsCountsAsAChangeOfTheEdge() {
        // A card is worn again after Live blur is turned on or off; its edge must be asked again then,
        // though its own flag did not move.
        GlassPrograms.setLiveOn(true);
        GlassPrograms programs = dressed(true);
        assertFalse("the same ask again changes nothing", programs.setFrostsWhileLive(true));
        GlassPrograms.setLiveOn(false);
        assertTrue(programs.setFrostsWhileLive(true));
    }
}
