package com.termux.app.chrome.scene;

import static org.junit.Assert.assertEquals;

import com.termux.app.wall.WallCanvas;

import org.junit.Test;

/** The front's rectangle: the home view in the photo, the same one tlPhotoHome is made from. */
public class ShaderFrontPlanTest {

    private static final float EPS = 0.01f;

    @Test
    public void aFramedPhotoUsesItsHomeViewInPixels() {
        float[] out = new float[4];
        ShaderFrontPlan.homeInPhotoInto(new float[] {0.25f, 0.1f, 0.75f, 0.9f}, 2000, 1000, 1080, 2400, out);
        assertEquals(500f, out[WallCanvas.LEFT], EPS);
        assertEquals(100f, out[WallCanvas.TOP], EPS);
        assertEquals(1500f, out[WallCanvas.RIGHT], EPS);
        assertEquals(900f, out[WallCanvas.BOTTOM], EPS);
    }

    @Test
    public void anUnframedPhotoUsesTheCentreCoverOfTheScreensShape() {
        float[] out = new float[4];
        // A square photo on a 1:2 screen keeps half its width, centred, and all its height.
        ShaderFrontPlan.homeInPhotoInto(null, 1000, 1000, 1000, 2000, out);
        assertEquals(250f, out[WallCanvas.LEFT], EPS);
        assertEquals(0f, out[WallCanvas.TOP], EPS);
        assertEquals(750f, out[WallCanvas.RIGHT], EPS);
        assertEquals(1000f, out[WallCanvas.BOTTOM], EPS);
    }

    @Test
    public void aPhotoTheScreensShapeIsWhole() {
        float[] out = new float[4];
        ShaderFrontPlan.homeInPhotoInto(null, 1080, 2400, 540, 1200, out);
        assertEquals(0f, out[WallCanvas.LEFT], EPS);
        assertEquals(1080f, out[WallCanvas.RIGHT], EPS);
        assertEquals(2400f, out[WallCanvas.BOTTOM], EPS);
    }

    @Test
    public void theFractionsAreNotWrittenInto() {
        float[] fractions = {0.2f, 0.2f, 0.8f, 0.8f};
        ShaderFrontPlan.homeInPhotoInto(fractions, 100, 100, 10, 10, new float[4]);
        assertEquals(0.2f, fractions[0], 0f);
        assertEquals(0.8f, fractions[3], 0f);
    }
}
