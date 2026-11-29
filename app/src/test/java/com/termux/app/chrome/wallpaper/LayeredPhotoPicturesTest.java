package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;

/** Registering a layer with the wallpaper frame, and what keeps the pictures from being made. */
public class LayeredPhotoPicturesTest {

    private static final long BUDGET = LayeredPhotoPictureStore.BUDGET_BYTES;

    @Test
    public void aLayerTheFrameSizeOfThePhotoLandsWhereThePhotoDoes() {
        // A 3000 x 4000 photo into a 1620 x 2400 frame: cover-scaled by the height, centred.
        float[] photo = new float[4];
        LayeredPhotoPictures.coverMatrix(3000, 4000, 3000, 4000, 1620, 2400, photo);
        assertEquals(0.6f, photo[0], 1e-6f);
        assertEquals(0.6f, photo[1], 1e-6f);
        assertEquals((1620f - 1800f) / 2f, photo[2], 1e-4f);
        assertEquals(0f, photo[3], 1e-4f);
        // The background stored at 1536 x 2048 lands on the same pixels: its edges map onto the photo's.
        float[] layer = new float[4];
        LayeredPhotoPictures.coverMatrix(3000, 4000, 1536, 2048, 1620, 2400, layer);
        assertEquals(photo[0] * 3000f, layer[0] * 1536f, 1e-3f);
        assertEquals(photo[1] * 4000f, layer[1] * 2048f, 1e-3f);
        assertEquals(photo[2], layer[2], 0f);
        assertEquals(photo[3], layer[3], 0f);
    }

    @Test
    public void onlyThePhotosShapeRegisters() {
        assertTrue(LayeredPhotoPictures.registers(3000, 4000, 1536, 2048));
        assertTrue(LayeredPhotoPictures.registers(4000, 3001, 1024, 768));
        // Turned, or another picture.
        assertFalse(LayeredPhotoPictures.registers(3000, 4000, 2048, 1536));
        assertFalse(LayeredPhotoPictures.registers(3000, 4000, 1024, 1024));
        assertFalse(LayeredPhotoPictures.registers(0, 4000, 1024, 1024));
    }

    @Test
    public void theJudgeRefusesWhatCannotBeDrawn() {
        assertNull(LayeredPhotoPictures.judge(3000, 4000, 1536, 2048, 768, 1024, 1620, 2400, BUDGET));
        assertEquals(LayeredPhotoPictures.Status.UNREGISTERED,
            LayeredPhotoPictures.judge(3000, 4000, 2048, 1536, 768, 1024, 1620, 2400, BUDGET));
        assertEquals(LayeredPhotoPictures.Status.UNREGISTERED,
            LayeredPhotoPictures.judge(3000, 4000, 1536, 2048, 1024, 768, 1620, 2400, BUDGET));
        assertEquals(LayeredPhotoPictures.Status.OVER_BUDGET,
            LayeredPhotoPictures.judge(3000, 4000, 1536, 2048, 768, 1024, 4000, 3000, BUDGET));
        assertEquals(LayeredPhotoPictures.Status.FAILED,
            LayeredPhotoPictures.judge(3000, 4000, 0, 0, 768, 1024, 1620, 2400, BUDGET));
        assertEquals(LayeredPhotoPictures.Status.FAILED,
            LayeredPhotoPictures.judge(3000, 4000, 1536, 2048, 768, 1024, 0, 2400, BUDGET));
    }

    @Test
    public void theExpectedBytesAreAFullFrameAndAByteAMaskPixel() {
        assertEquals(4L * 1620 * 2400 + 768L * 1024,
            LayeredPhotoPictures.expectedBytes(1620, 2400, 768, 1024));
    }

    @Test
    public void aFolderThatIsGoneIsMissing() {
        LayeredPhotoPictures.Load load = LayeredPhotoPictures.load("lgone",
            new File("/nonexistent/layered/lgone"), 1620, 2400, 3000, 4000, BUDGET);
        assertEquals(LayeredPhotoPictures.Status.MISSING, load.status);
        assertNull(load.pictures);
    }
}
