package com.termux.app.chrome;

import java.util.regex.Pattern;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.termux.shared.termux.settings.preferences.GlassMaterial;


import org.junit.Test;

/**
 * Vibrancy is the program's input (#321): the look carries it, the
 * program applies it to the backdrop it samples, and the result is the colour the stored frame
 * used to be baked to, whichever route (stored frame or live picture) handed it the backdrop.
 */
public class GlassColourShaderTest {

    private static final int[] VIBRANCY = {70, 100, 130, 150};
    private static final int[][] WALLPAPER = {
        {255, 255, 255}, {0, 0, 0}, {128, 128, 128}, {200, 60, 30}, {30, 90, 210}, {250, 240, 20},
    };

    private static GlassRefraction.Look look() {
        return GlassRefraction.Look.DEFAULT.withShine(GlassMaterial.SHINE_DEFAULT);
    }

    @Test
    public void aLookWithoutColourLeavesTheBackdropAlone() {
        GlassRefraction.Look plain = look();
        assertFalse(plain.coloursBackdrop());
        assertNull(plain.colourMatrix());
        assertSame("no colour is the same look", plain, plain.withColour(100));
        assertFalse(GlassRefraction.colourApplies(plain, true));
    }

    @Test
    public void theColourIsPartOfTheLookAndSurvivesItsOtherChanges() {
        GlassRefraction.Look coloured = look().withColour(130);
        assertTrue(coloured.coloursBackdrop());
        assertNotEquals("a colour change re-dresses every glass", look(), coloured);
        assertNotEquals(look().hashCode(), coloured.hashCode());
        assertEquals(coloured, look().withColour(130));
        GlassRefraction.Look concave = coloured.withConcave(true);
        assertEquals(130, concave.vibrancyPercent);
        assertEquals(130, coloured.withFaceTerms(20, 10, 30).vibrancyPercent);
        GlassRefraction.Look shone = coloured.withShine(GlassMaterial.SHINE_DEFAULT + 10);
        assertEquals(130, shone.vibrancyPercent);
        assertEquals("held to the range", 150, look().withColour(400).vibrancyPercent);
    }

    @Test
    public void onlyABackdropTakesTheColour() {
        GlassRefraction.Look coloured = look().withColour(130);
        assertTrue("a bound frame or a live picture", GlassRefraction.colourApplies(coloured, true));
        assertFalse("a view's own icons and text", GlassRefraction.colourApplies(coloured, false));
        assertFalse(GlassRefraction.colourApplies(null, true));
    }

    @Test
    public void theShadersColourIsTheBakeTheStoredFrameUsedToCarry() {
        float[] out = new float[3];
        for (int vibrancy : VIBRANCY) {
            if (vibrancy == GlassVibrancy.NO_VIBRANCY) continue;
            float[] matrix = look().withColour(vibrancy).colourMatrix();
            float[] bake = GlassVibrancy.bakeMatrix(vibrancy);
            for (int[] rgb : WALLPAPER) {
                float[] baked = LiveStoredParity.apply(bake, rgb[0], rgb[1], rgb[2]);
                GlassRefraction.colourOf(matrix, rgb[0] / 255f, rgb[1] / 255f, rgb[2] / 255f,
                    1f, out);
                for (int c = 0; c < 3; c++) {
                    float want = Math.max(0f, Math.min(255f, baked[c]));
                    assertEquals("vibrancy " + vibrancy, want, out[c] * 255f, 0.01f);
                }
            }
        }
    }

    @Test
    public void theInkCheckMeasuresTheColourTheProgramShows() {
        // A raw frame's pixel through apply() is the pixel the program shows: the ink check reads
        // the same colour on either route.
        float[] matrix = GlassVibrancy.bakeMatrix(140);
        float[] shown = new float[3];
        for (int[] rgb : WALLPAPER) {
            int color = 0xFF000000 | (rgb[0] << 16) | (rgb[1] << 8) | rgb[2];
            GlassRefraction.colourOf(matrix, rgb[0] / 255f, rgb[1] / 255f, rgb[2] / 255f, 1f, shown);
            int read = GlassVibrancy.apply(matrix, color);
            for (int c = 0; c < 3; c++) {
                assertEquals(Integer.toHexString(color), shown[c] * 255f,
                    (read >> (16 - 8 * c)) & 0xFF, 0.51f);
            }
        }
    }

    @Test
    public void premultipliedSamplesStayUnderTheirAlpha() {
        float[] out = new float[3];
        float[] matrix = look().withColour(150).colourMatrix();
        GlassRefraction.colourOf(matrix, 0.5f, 0.1f, 0.05f, 0.5f, out);
        for (float c : out) assertTrue(c >= 0f && c <= 0.5f);
    }

    @Test
    public void theProgramDeclaresAndAppliesTheColour() {
        String agsl = GlassRefraction.AGSL;
        for (String name : new String[] {"uColourOn", "uColourR", "uColourG", "uColourB"}) {
            assertTrue(name + " is declared",
                Pattern.compile("uniform \\w+ " + name + ";").matcher(agsl).find());
        }
        // Every backdrop sample takes it: the bent and sharp picture, the concave lens and the
        // reflected tap.
        assertTrue(agsl.contains("    col = glassColour(col);\n"));
        assertTrue(agsl.contains("return glassColour(content.eval(framePx(fragCoord + cn * concavePull("));
        assertTrue(agsl.contains("half4 envS = glassColour(content.eval(framePx(envAt)));"));
        // Off, it reads nothing and hands the sample back.
        assertTrue(agsl.contains("if (uColourOn <= 0.0) { return c; }"));
    }
}
