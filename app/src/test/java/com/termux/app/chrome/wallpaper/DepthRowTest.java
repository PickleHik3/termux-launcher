package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.termux.ai.LayeredMaker;

import org.junit.Test;

/** The Depth effects row: the download asked once, "3 of 6", a failure with Try again, redraw on step change only. */
public class DepthRowTest {

    private static LayeredMaking.Shown running(String step, int percent) {
        return LayeredMaking.of(new LayeredMaking.Make(LayeredMaker.Phase.RUNNING, step, percent, percent, "", "",
            false), null, true, 0L, true);
    }

    @Test public void sixStepsDownloadToSave() {
        assertEquals(6, DepthRow.STEPS);
    }

    @Test public void offWithNoPhotoCannotBeTurned() {
        DepthRow row = DepthRow.of(false, false, null);
        assertFalse(row.on);
        assertFalse(row.enabled);
        assertEquals(DepthRow.Line.NONE, row.line);
    }

    @Test public void theDownloadIsAskedInOneLine() {
        DepthRow row = DepthRow.of(false, true, LayeredMaking.of(null, null, true, 180_000_000L, false));
        assertTrue(row.on);
        assertEquals(DepthRow.Line.ASK, row.line);
        assertEquals(180_000_000L, row.downloadBytes);
    }

    @Test public void theSubjectStepIsThreeOfSix() {
        DepthRow row = DepthRow.of(false, true, running("subject", 10));
        assertEquals(DepthRow.Line.STEP, row.line);
        assertEquals(3, row.stepNumber);
        assertEquals(LayeredMaking.Step.SUBJECT, row.step);
        assertEquals(1, DepthRow.of(false, true, running("download", 0)).stepNumber);
        assertEquals(6, DepthRow.of(false, true, running("save", 0)).stepNumber);
        assertEquals(1, DepthRow.of(false, true, running("", 0)).stepNumber);
    }

    @Test public void aPercentAloneIsNothingToRedraw() {
        assertEquals(DepthRow.of(false, true, running("fill", 10)), DepthRow.of(false, true, running("fill", 70)));
        assertNotEquals(DepthRow.of(false, true, running("fill", 10)), DepthRow.of(false, true, running("save", 10)));
    }

    @Test public void aFailureShowsItsReasonWithTryAgain() {
        DepthRow row = DepthRow.of(false, true, LayeredMaking.of(new LayeredMaking.Make(LayeredMaker.Phase.FAILED,
            "download", 0, 0, "no_space", "", false), null, true, 0L, true));
        assertEquals(DepthRow.Line.FAILED, row.line);
        assertEquals(LayeredMaking.Reason.NO_SPACE, row.reason);
    }

    @Test public void readyIsTheSwitchOnWithNoLine() {
        DepthRow row = DepthRow.of(true, true, LayeredMaking.of(new LayeredMaking.Make(LayeredMaker.Phase.DONE,
            "save", 100, 100, "", "subject", false), null, true, 0L, true));
        assertTrue(row.on);
        assertEquals(DepthRow.Line.NONE, row.line);
    }
}
