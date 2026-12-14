package com.termux.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** When tap-to-choose's decoder and a photo's features stay loaded between taps. */
public class TapWarmthTest {
    private static TapWarmth.Key key(String features, long length, long modified) {
        return new TapWarmth.Key(features, length, modified, "/m/decoder.tflite", 16_968_160L);
    }

    @Test
    public void theSameFilesAreReusedAndAnyChangeLoadsAgain() {
        TapWarmth.Key held = key("/p/a/objects.bin", 8_388_668L, 100L);
        assertTrue(TapWarmth.reusable(held, key("/p/a/objects.bin", 8_388_668L, 100L)));
        assertFalse(TapWarmth.reusable(null, held));
        // Another photo, the same photo's features made again, or another decoder file.
        assertFalse(TapWarmth.reusable(held, key("/p/b/objects.bin", 8_388_668L, 100L)));
        assertFalse(TapWarmth.reusable(held, key("/p/a/objects.bin", 8_388_668L, 200L)));
        assertFalse(TapWarmth.reusable(held, key("/p/a/objects.bin", 12L, 100L)));
        assertFalse(TapWarmth.reusable(held,
            new TapWarmth.Key("/p/a/objects.bin", 8_388_668L, 100L, "/m/other.tflite", 16_968_160L)));
    }

    @Test
    public void itIsLetGoOnlyOnceIdleForTheWholeWindow() {
        assertFalse(TapWarmth.idle(1_000L, 1_000L));
        assertFalse(TapWarmth.idle(1_000L + TapWarmth.IDLE_MS - 1L, 1_000L));
        assertTrue(TapWarmth.idle(1_000L + TapWarmth.IDLE_MS, 1_000L));
    }

    @Test
    public void aTapShortOfMemoryOrOnUnusableFilesLetsGoAndOthersKeep() {
        assertTrue(TapWarmth.keepsAfter(SubjectMaker.CODE_OK));
        assertTrue(TapWarmth.keepsAfter(SubjectTapper.CODE_NOTHING_FOUND));
        assertTrue(TapWarmth.keepsAfter(SubjectMaker.CODE_CANCELLED));
        assertTrue(TapWarmth.keepsAfter(SubjectMaker.CODE_WRITE_FAILED));
        assertFalse(TapWarmth.keepsAfter(SubjectMaker.CODE_INSUFFICIENT_MEMORY));
        assertFalse(TapWarmth.keepsAfter(SubjectMaker.CODE_OUT_OF_MEMORY));
        assertFalse(TapWarmth.keepsAfter(SubjectTapper.CODE_NO_FEATURES));
        assertFalse(TapWarmth.keepsAfter(SubjectMaker.CODE_MODEL_UNUSABLE));
        assertFalse(TapWarmth.keepsAfter(SubjectMaker.CODE_RUN_FAILED));
    }

    @Test
    public void theWarmBuffersHoldTheFeaturesOnceAsFloats() {
        // 4,194,304 features x 4 bytes, the prompt, three masks written and read back, scores and constants.
        assertEquals(16_777_216L + 2_048L + 786_432L + 12L + 786_432L + 3_072L, TapWarmth.heldBytes());
    }
}
