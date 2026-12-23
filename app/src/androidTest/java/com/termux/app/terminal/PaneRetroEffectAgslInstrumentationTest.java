package com.termux.app.terminal;

import static org.junit.Assert.assertNotNull;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.LinearGradient;
import android.graphics.RuntimeShader;
import android.graphics.Shader;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * The effects' programs on a real device compiler: each compiles, and every uniform written to it
 * is one it declares (a missing name throws, and the effect is then null).
 */
@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 33)
public class PaneRetroEffectAgslInstrumentationTest {

    @Test
    public void everyLookMakesAnEffectOnAPane() {
        RetroUniforms pane = new RetroUniforms().place(240f, 320f, 12f, 40f, 1f, 1f, 2f, 5f, 1f)
            .card(0f, 0f, 240f, 300f, 24f, 320f)
            .tuning(RetroTuning.amount(80), RetroTuning.bend(60))
            .picture(true, 1f, true)
            .event(PaneScreenEvent.Kind.BELL_TEAR.id, 0.5f, 0.3f)
            .ambient(PaneAmbient.FLICKER_MAX, 3.2f);
        for (PaneRetroStyle style : PaneRetroStyle.values()) {
            if (!style.wearsVeil()) continue;
            assertNotNull(style.name(), new PaneRetroEffect().effectFor(style, pane));
        }
        assertNotNull(new StarfieldEffect().effectFor(
            new StarfieldSky.Place().set(0f, 0f, 1f, 1f, 480f, 960f, 0f, 0f, false), pane));
    }

    @Test
    public void theScreensLayerCompilesAndTakesItsUniforms() {
        for (String source : new String[] {RetroVeil.VEIL_AGSL, RetroVeil.BEHIND_AGSL}) {
            RuntimeShader shader = new RuntimeShader(source);
            shader.setInputBuffer("uTile", new BitmapShader(Bitmap.createBitmap(
                RetroVeil.tile(PaneRetroStyle.CRT_GREEN, 5, 1f, false), 5, 5, Bitmap.Config.ARGB_8888),
                Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
            shader.setFloatUniform("uShare", 0.5f);
            if (!source.equals(RetroVeil.BEHIND_AGSL)) continue;
            shader.setFloatUniform("uScreenTint", 1f, 0.5f, 0.2f, 0.5f);
            shader.setInputShader("uWallpaper", new LinearGradient(0f, 0f, 1f, 0f, 0xFF808080,
                0xFF808080, Shader.TileMode.CLAMP));
            shader.setFloatUniform("uAim", 1f, 1f, 0f, 0f);
            shader.setFloatUniform("uKnown", 1f);
        }
    }
}
