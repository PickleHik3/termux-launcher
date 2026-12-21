package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.os.Build;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import android.app.Application;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {Build.VERSION_CODES.P}, application = Application.class)
public class PaneRetroEffectTest {

    private static final String[] REQUIRED = {
        "uniform shader content", "uniform float2 uSize", "uniform float2 uOrigin", "uniform float uDensity",
        "uniform float4 uCard", "uniform float uRadius", "uniform half4 uTint", "uniform float uBend",
        "uniform float uVignette", "uniform float uAberr", "uniform float uAberrFlat",
        "uniform float uRecess", "uniform float uDim", "half4 main(float2 "
    };
    private static final String[] FORBIDDEN = {"uint", "<<", ">>", "#define", "^", "fwidth", "dFdx"};

    @Test public void bothSourcesDeclareTheContractAndAvoidUnsupportedSyntax() {
        for (String src : new String[]{PaneRetroEffect.CRT_AGSL, PaneRetroEffect.TFT_AGSL}) {
            for (String r : REQUIRED) assertTrue(r, src.contains(r));
            for (String f : FORBIDDEN) assertFalse(f, src.contains(f));
        }
    }

    @Test public void belowApi33NothingIsAvailableAndNoEffectIsMade() {
        assertFalse(PaneRetroEffect.available());
        RetroUniforms uniforms = new RetroUniforms().set(100f, 100f, 0f, 0f, 1f, 1f, 2f,
            0f, 0f, 100f, 100f, 8f, PaneRetroEffect.CRT_BEND, PaneRetroEffect.PANE_VIGNETTE);
        assertNull(new PaneRetroEffect().effectFor(PaneRetroStyle.CRT, uniforms));
    }

    @Test public void displayedPointInvertsTheCrtBendAndLeavesOtherStylesAlone() {
        float w = 1016f, h = 2048f, bend = PaneRetroEffect.CRT_BEND;
        float[] out = new float[2];
        for (float[] p : new float[][] {{0f, 0f}, {w, h}, {w / 2f, h / 2f}, {40f, 1990f}, {700f, 300f}}) {
            PaneRetroEffect.displayedPoint(PaneRetroStyle.CRT_AMBER, w, h, p[0], p[1], out);
            // The shader samples content at bend(displayed); it must be the point we started from.
            float cx = out[0] / w * 2f - 1f, cy = out[1] / h * 2f - 1f;
            float f = (1f + bend * (cx * cx + cy * cy)) / (1f + bend);
            assertEquals(p[0], (cx * f + 1f) * 0.5f * w, 0.5f);
            assertEquals(p[1], (cy * f + 1f) * 0.5f * h, 0.5f);
        }
        PaneRetroEffect.displayedPoint(PaneRetroStyle.TFT, w, h, 123f, 456f, out);
        assertEquals(123f, out[0], 0f);
        assertEquals(456f, out[1], 0f);
        assertTrue("the shader bends by the uniform the pane sets to CRT_BEND",
            PaneRetroEffect.CRT_AGSL.contains("c * (1.0 + uBend * dot(c, c)) / (1.0 + uBend)"));
        // Pinned at the middle of each edge: the content's edge middle shows at the screen's,
        // and its corner lands inside the screen, where the tube face fills the gap.
        PaneRetroEffect.displayedPoint(PaneRetroStyle.CRT, w, h, w, h / 2f, out);
        assertEquals(w, out[0], 0.5f);
        PaneRetroEffect.displayedPoint(PaneRetroStyle.CRT, w, h, w, h, out);
        // 1 - 1/f at the corner, f = (1 + 2b)/(1 + b): 3.7 % of the half-extent, 1.8 % of the whole.
        assertTrue(out[0] < w - 0.015f * w && out[1] < h - 0.015f * h);
    }

    @Test public void scanlinesAndCellsAreTheScreensRowsNotTheBentPicture() {
        // Straight rows, as kitty draws them, offset by the view's place on the screen: the bend
        // moves the picture and never the scanlines, which run on into the next surface.
        assertTrue(PaneRetroEffect.CRT_AGSL.contains("cos(2.0 * PI * (p.y + uOrigin.y) / (3.0 * uDensity))"));
        assertFalse(PaneRetroEffect.CRT_AGSL.contains("sp.y"));
        assertTrue(PaneRetroEffect.TFT_AGSL.contains("fract((p + uOrigin) / (3.0 * uDensity))"));
        assertEquals(3f, RetroUniforms.PERIOD_DP, 0f);
    }

    @Test public void timeReachesThePictureOnlyThroughTheFlicker() {
        String crt = PaneRetroEffect.CRT_AGSL;
        // uFlicker is 0 unless the ambient loop runs: the static pass itself never moves.
        String flickLine = "float flick = sin(uTime * 2.0 * PI * 1.3) * 0.6"
            + " + sin(uTime * 2.0 * PI * 0.37 + 1.7) * 0.4;";
        assertTrue(crt.contains(flickLine));
        assertTrue(crt.contains("rgb *= 1.0 - uFlicker * (0.5 + 0.5 * flick);"));
        String main = crt.substring(crt.indexOf("half4 main(")).replace(flickLine, "");
        assertFalse(main.contains("uTime"));
    }

    @Test public void thePaneAndTheChromeEachSetTheirOwnSurfaceParts() {
        View view = new View(RuntimeEnvironment.getApplication());
        RetroEffectBinder chrome = RetroEffectBinder.flat(view);
        assertEquals(0.3f, chrome.mAberr, 0f);
        assertEquals(1f, chrome.mAberrFlat, 0f);
        assertEquals(0f, chrome.mRecess, 0f);
        RetroEffectBinder pane = RetroEffectBinder.pane(view, new RetroEffectBinder.ScreenShape() {
            @Override public float card(View v, float[] rect) { return 0f; }
            @Override public float screen(View v, float[] rect) { return 0f; }
        });
        assertEquals(0.6f, pane.mAberr, 0f);
        assertEquals(0f, pane.mAberrFlat, 0f);
        assertEquals(1f, pane.mRecess, 0f);
        chrome.release();
        pane.release();
    }

    @Test public void setRetroStyleOnOldApiIsHarmless() {
        PaneContentFrame frame = new PaneContentFrame(RuntimeEnvironment.getApplication());
        for (PaneRetroStyle s : PaneRetroStyle.values()) {
            frame.setRetroStyle(s);
            // Nothing is drawn below API 33, so nothing re-aims the cursor trail through a bend.
            assertEquals(PaneRetroStyle.NONE, frame.retroStyle());
        }
        frame.setRetroStyle(null);
        frame.measure(View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY));
        frame.layout(0, 0, 300, 300);
        assertEquals(300, frame.getWidth());
    }

    @Test public void starfieldIsOfferedOnlyWithGlassOnAndShaderApi() {
        assertTrue(PaneRetroEffect.starfieldOffered(Build.VERSION_CODES.TIRAMISU, true));
        assertTrue(PaneRetroEffect.starfieldOffered(Build.VERSION_CODES.UPSIDE_DOWN_CAKE, true));
        assertFalse(PaneRetroEffect.starfieldOffered(Build.VERSION_CODES.TIRAMISU, false));
        assertFalse(PaneRetroEffect.starfieldOffered(Build.VERSION_CODES.S, true));
        assertFalse(PaneRetroEffect.starfieldOffered(Build.VERSION_CODES.S, false));
    }

    @Test public void terminalGlassIsOnWithBorderAndBlurOrGrain() {
        assertTrue(PaneRetroEffect.terminalGlassOn(true, 8, 0, true));
        assertTrue(PaneRetroEffect.terminalGlassOn(true, 0, 3, true));
        assertFalse(PaneRetroEffect.terminalGlassOn(true, 0, 0, true));
        assertFalse(PaneRetroEffect.terminalGlassOn(true, 8, 3, false));
        assertFalse("system wallpaper off", PaneRetroEffect.terminalGlassOn(false, 8, 3, true));
    }
}
