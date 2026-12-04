package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** A tap on the live screen lands on the Layered photo where the making screen's preview would put it. */
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner.class)
public class DepthTapMapTest {

    @Test public void frameThroughPictureToPhoto() {
        // A 1000x2000 photo; the stored picture (500x1000) is its rectangle 200..700 x 400..1400;
        // the 100x200 frame is the picture's part 100..300 x 200..600.
        LayeredPhotoPictures.Placement p = new LayeredPhotoPictures.Placement(100, 200, 500, 1000, 1000, 2000,
            new int[] {200, 400, 700, 1400}, new float[] {100f, 200f, 300f, 600f});
        float[] out = new float[2];
        assertTrue(DepthTapMap.toPhoto(p, 50f, 100f, out));
        // Frame (50,100) -> picture (200,400) -> photo (400,800) -> (0.4, 0.4).
        assertEquals(0.4f, out[0], 1e-5f);
        assertEquals(0.4f, out[1], 1e-5f);
        assertTrue(DepthTapMap.toPhoto(p, 0f, 0f, out));
        // Frame (0,0) -> picture (100,200) -> photo (300,600) -> (0.3, 0.3).
        assertEquals(0.3f, out[0], 1e-5f);
        assertEquals(0.3f, out[1], 1e-5f);
    }

    @Test public void aPlacementWithoutItsPhotoTakesNoTap() {
        LayeredPhotoPictures.Placement p = new LayeredPhotoPictures.Placement(100, 200, 500, 1000, 1000, 2000,
            null, new float[] {0f, 0f, 500f, 1000f});
        assertFalse(DepthTapMap.toPhoto(p, 10f, 10f, new float[2]));
    }

    @Test public void theOutlineMatrixIsTheInverseOfTheTap() {
        LayeredPhotoPictures.Placement p = new LayeredPhotoPictures.Placement(100, 200, 500, 1000, 1000, 2000,
            new int[] {200, 400, 700, 1400}, new float[] {100f, 200f, 300f, 600f});
        android.graphics.Matrix m = new android.graphics.Matrix();
        // A mask 10 x 20 over the whole photo: its pixel (4, 8) is the photo place (0.4, 0.4).
        assertTrue(DepthTapMap.outlineMatrix(p, 10, 20, m));
        float[] point = {4f, 8f};
        m.mapPoints(point);
        float[] back = new float[2];
        assertTrue(DepthTapMap.toPhoto(p, point[0], point[1], back));
        assertEquals(0.4f, back[0], 1e-4f);
        assertEquals(0.4f, back[1], 1e-4f);
    }

    @Test public void noOutlineMatrixWithoutThePhotoPlace() {
        LayeredPhotoPictures.Placement p = new LayeredPhotoPictures.Placement(100, 200, 500, 1000, 1000, 2000,
            null, new float[] {0f, 0f, 500f, 1000f});
        assertFalse(DepthTapMap.outlineMatrix(p, 10, 20, new android.graphics.Matrix()));
    }
}
