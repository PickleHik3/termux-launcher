package com.termux.app.wall;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** What a shader is told about the view: the offset in screens and the home view in its photo. */
public class WallShaderViewTest {

    private static final float EPS = 1e-5f;

    @Test
    public void offsetIsThePanInScreens() {
        assertEquals(0.5f, WallShaderView.offsetScreens(540f, 1080), EPS);
        assertEquals(-1f, WallShaderView.offsetScreens(-1080f, 1080), EPS);
        assertEquals(0f, WallShaderView.offsetScreens(0f, 1080), EPS);
        assertEquals("no screen width, no offset", 0f, WallShaderView.offsetScreens(300f, 0), EPS);
    }

    @Test
    public void aRecordsHomeBecomesFractionsOfThePhoto() {
        float[] out = new float[4];
        assertTrue(WallShaderView.homeFractionsInto(1000, 2000, new int[] {100, 500, 600, 1500}, out));
        assertArrayEquals(new float[] {0.1f, 0.25f, 0.6f, 0.75f}, out, EPS);
        assertFalse(WallShaderView.homeFractionsInto(0, 2000, new int[] {0, 0, 1, 1}, out));
        assertFalse("an empty rectangle is no home view",
            WallShaderView.homeFractionsInto(1000, 2000, new int[] {5, 5, 5, 9}, out));
    }

    @Test
    public void aFramedHomeIsHandedOverInTextureSpaceWithTheOriginAtTheBottom() {
        float[] out = new float[4];
        WallShaderView.photoHomeInto(new float[] {0.1f, 0.25f, 0.6f, 0.75f}, 1000, 2000, 1080, 2400,
            new float[4], out);
        assertArrayEquals(new float[] {0.1f, 0.25f, 0.6f, 0.75f}, out, EPS);
        WallShaderView.photoHomeInto(new float[] {0.1f, 0.0f, 0.6f, 0.5f}, 1000, 2000, 1080, 2400,
            new float[4], out);
        assertEquals("the photo's top is the high v", 0.5f, out[1], EPS);
        assertEquals(1f, out[3], EPS);
    }

    @Test
    public void aPhotoWithNoFramingGetsTheCentreCoverOfTheWholePhoto() {
        float[] out = new float[4];
        // A landscape photo on a portrait screen: full height, a centred slice of the width.
        WallShaderView.photoHomeInto(null, 4000, 2000, 1000, 2000, new float[4], out);
        assertArrayEquals(new float[] {0.375f, 0f, 0.625f, 1f}, out, EPS);
        // A photo of the screen's own shape is the whole photo.
        WallShaderView.photoHomeInto(null, 1000, 2000, 1080, 2160, new float[4], out);
        assertArrayEquals(new float[] {0f, 0f, 1f, 1f}, out, EPS);
        // A photo of unknown size, the whole.
        WallShaderView.photoHomeInto(null, 0, 0, 1080, 2160, new float[4], out);
        assertArrayEquals(new float[] {0f, 0f, 1f, 1f}, out, EPS);
    }

    @Test
    public void thePhotoPansTheWayAVideoDoes() {
        // The guide's example: the window is the home view moved by the offset in its own widths.
        float[] home = {0.2f, 0f, 0.5f, 1f};
        float[] window = new float[4];
        WallVideo.windowInto(home, 0.5f, 0f, window);
        assertEquals(0.35f, window[WallCanvas.LEFT], EPS);
        assertEquals(0.65f, window[WallCanvas.RIGHT], EPS);
    }
}
