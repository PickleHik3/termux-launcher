package com.termux.app.chrome.scene;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The inputs that tell a shader about the view: the offset and the photo's home view. */
public class ShaderInputsViewTest {

    private static final float EPS = 1e-5f;

    @Test
    public void theViewStartsAtTheHomeView() {
        ShaderInputs in = new ShaderInputs();
        assertArrayEquals(new float[] {0f, 0f}, in.viewOffset, EPS);
        assertArrayEquals(new float[] {0f, 0f, 1f, 1f}, in.photoHome, EPS);
    }

    @Test
    public void aFramedHomeReachesTheShader() {
        ShaderInputs in = new ShaderInputs();
        in.settlePhotoHome(new float[] {0.1f, 0.25f, 0.6f, 0.75f}, 1000, 2000, 1080, 2400);
        assertArrayEquals(new float[] {0.1f, 0.25f, 0.6f, 0.75f}, in.photoHome, EPS);
    }

    @Test
    public void anUnframedPhotoIsToldTheCentreCoverAndFollowsTheScreen() {
        ShaderInputs in = new ShaderInputs();
        in.settlePhotoHome(null, 4000, 2000, 1000, 2000);
        assertArrayEquals(new float[] {0.375f, 0f, 0.625f, 1f}, in.photoHome, EPS);
        in.settlePhotoHome(null, 4000, 2000, 2000, 2000);
        assertEquals(0.25f, in.photoHome[0], EPS);
    }

    @Test
    public void theHomeIsOnlyRecomputedWhenASizeChanges() {
        ShaderInputs in = new ShaderInputs();
        in.settlePhotoHome(null, 4000, 2000, 1000, 2000);
        in.photoHome[0] = 9f;
        in.settlePhotoHome(null, 4000, 2000, 1000, 2000);
        assertEquals("same sizes: untouched", 9f, in.photoHome[0], EPS);
    }
}
