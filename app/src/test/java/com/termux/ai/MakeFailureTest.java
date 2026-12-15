package com.termux.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.termux.R;

import org.junit.Test;

public class MakeFailureTest {

    @Test public void aCrashIsNeverCalledMemory() {
        assertEquals(MakeFailure.Cause.OTHER, MakeFailure.of(SubjectMaker.CODE_RUN_FAILED).cause);
        assertEquals(R.string.layered_photo_failed_other, MakeFailure.of(SubjectMaker.CODE_RUN_FAILED).text());
        assertNotEquals(R.string.layered_photo_failed_memory, MakeFailure.of("tai_runtime_crashed").text());
    }

    @Test public void onlyARefusedCheckOrARealOutOfMemoryIsMemory() {
        assertEquals(MakeFailure.Cause.MEMORY, MakeFailure.of("insufficient_memory").cause);
        assertEquals(MakeFailure.Cause.MEMORY, MakeFailure.of("out_of_memory").cause);
        assertEquals(R.string.layered_photo_failed_memory, MakeFailure.of("insufficient_memory").text());
    }

    @Test public void everyCodeTheMakeKnowsHasItsCause() {
        assertEquals(MakeFailure.Cause.CONNECTION, MakeFailure.of("download_failed").cause);
        assertEquals(MakeFailure.Cause.CONNECTION, MakeFailure.of("hash_mismatch").cause);
        assertEquals(MakeFailure.Cause.WAITING_FOR_WIFI, MakeFailure.of("download_paused").cause);
        assertEquals(MakeFailure.Cause.NO_SPACE, MakeFailure.of("no_space").cause);
        assertEquals(MakeFailure.Cause.BUSY, MakeFailure.of("depth_busy").cause);
        assertEquals(MakeFailure.Cause.PHOTO, MakeFailure.of("photo_unreadable").cause);
        assertEquals(MakeFailure.Cause.SAVE, MakeFailure.of("write_failed").cause);
        assertEquals(MakeFailure.Cause.MISSING, MakeFailure.of("model_unusable").cause);
        assertEquals(MakeFailure.Cause.OTHER, MakeFailure.of("something_new").cause);
        assertEquals(MakeFailure.Cause.OTHER, MakeFailure.of(null).cause);
    }

    @Test public void tryAgainShowsOnlyWhereItCanHelp() {
        assertFalse(MakeFailure.of("photo_unreadable").retryable());
        assertFalse(MakeFailure.of("bad_request").retryable());
        assertFalse(MakeFailure.of("nothing_found").retryable());
        assertFalse(MakeFailure.of("too_many").retryable());
        for (String code : new String[] {"download_failed", "download_paused", "no_space", "depth_busy",
                "insufficient_memory", "write_failed", "model_unusable", "run_failed"}) {
            assertTrue(code, MakeFailure.of(code).retryable());
        }
    }

    @Test public void theMakeAndTheTapToolEachHaveWordsForEveryCause() {
        for (MakeFailure.Cause cause : MakeFailure.Cause.values()) {
            String code = codeFor(cause);
            assertEquals(cause, MakeFailure.of(code).cause);
            assertNotEquals(0, MakeFailure.of(code).text());
            assertNotEquals(0, MakeFailure.of(code).tapText());
        }
    }

    @Test public void theEventLineNamesTheStepTheCodeAndTheCause() {
        assertEquals("step=fill code=run_failed cause=other IllegalStateException: bad",
            MakeFailure.of("run_failed").eventReason("fill", "IllegalStateException: bad"));
        assertEquals("step=depth code=insufficient_memory cause=memory",
            MakeFailure.of("insufficient_memory").eventReason("depth", ""));
    }

    private static String codeFor(MakeFailure.Cause cause) {
        switch (cause) {
            case CONNECTION: return "download_failed";
            case WAITING_FOR_WIFI: return "download_paused";
            case NO_SPACE: return "no_space";
            case BUSY: return "runtime_busy";
            case MEMORY: return "out_of_memory";
            case PHOTO: return "photo_unreadable";
            case SAVE: return "write_failed";
            case MISSING: return "subject_model_missing";
            case NOTHING_FOUND: return "nothing_found";
            case TOO_MANY: return "too_many";
            default: return "run_failed";
        }
    }
}
