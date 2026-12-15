package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.termux.ai.LayeredMaker;

import org.junit.Test;

/** Depth effects for the photo on screen: the row's end, the card's download, "3 of 6", a failure, redraw on step change only. */
public class DepthRowTest {

    private static LayeredMaking.Shown running(String step, int percent) {
        return LayeredMaking.of(new LayeredMaking.Make(LayeredMaker.Phase.RUNNING, step, percent, percent, "", "",
            false), null, true, 0L, true);
    }

    @Test public void sixStepsDownloadToSave() {
        assertEquals(6, DepthRow.STEPS);
    }

    @Test public void offWithNoPhotoCannotBeTurned() {
        DepthRow row = DepthRow.of(false, false, false, null, 0);
        assertFalse(row.on);
        assertFalse(row.enabled);
        assertEquals(DepthRow.Line.NONE, row.line);
    }

    @Test public void theDownloadIsAskedInOneLine() {
        DepthRow row = DepthRow.of(false, false, true, LayeredMaking.of(null, null, true, 180_000_000L, false), 0);
        assertFalse("nothing reads on before it is made", row.on);
        assertEquals(DepthRow.Line.ASK, row.line);
        assertEquals(DepthRow.Trail.MAKE, row.trail());
        assertEquals(180_000_000L, row.downloadBytes);
    }

    @Test public void theSubjectStepIsThreeOfSix() {
        DepthRow row = DepthRow.of(false, false, true, running("subject", 10), 0);
        assertEquals(DepthRow.Line.STEP, row.line);
        assertEquals(3, row.stepNumber);
        assertEquals(LayeredMaking.Step.SUBJECT, row.step);
        assertEquals(1, DepthRow.of(false, false, true, running("download", 0), 0).stepNumber);
        assertEquals(6, DepthRow.of(false, false, true, running("save", 0), 0).stepNumber);
        assertEquals(1, DepthRow.of(false, false, true, running("", 0), 0).stepNumber);
    }

    @Test public void aPercentAloneIsNothingToRedraw() {
        assertEquals(DepthRow.of(false, false, true, running("fill", 10), 0), DepthRow.of(false, false, true, running("fill", 70), 0));
        assertNotEquals(DepthRow.of(false, false, true, running("fill", 10), 0), DepthRow.of(false, false, true, running("save", 10), 0));
    }

    @Test public void aFailureShowsItsReasonWithTryAgain() {
        DepthRow row = DepthRow.of(false, false, true, LayeredMaking.of(new LayeredMaking.Make(LayeredMaker.Phase.FAILED,
            "download", 0, 0, "no_space", "", false), null, true, 0L, true), 0);
        assertEquals(DepthRow.Line.FAILED, row.line);
        assertEquals(com.termux.ai.MakeFailure.Cause.NO_SPACE, row.failure.cause);
    }

    @Test public void readyIsTheSwitchOnWithNoLine() {
        DepthRow row = DepthRow.of(true, true, true, LayeredMaking.of(new LayeredMaking.Make(LayeredMaker.Phase.DONE,
            "save", 100, 100, "", "subject", false), null, true, 0L, true), 0);
        assertTrue(row.on);
        assertEquals(DepthRow.Line.NONE, row.line);
    }

    @Test public void theRowEndsInWhatCanBeDoneNext() {
        assertEquals(DepthRow.Trail.NEEDS_PHOTO, DepthRow.of(false, false, false, null, 0).trail());
        assertEquals(DepthRow.Trail.MAKE, DepthRow.of(false, false, true, null, 0).trail());
        assertEquals(DepthRow.Trail.MAKING, DepthRow.of(false, false, true, running("depth", 5), 0).trail());
        assertEquals(DepthRow.Trail.MADE, DepthRow.of(false, true, true, null, 0).trail());
        assertEquals(DepthRow.Trail.MADE, DepthRow.of(true, true, true, null, 0).trail());
    }

    /** A model fetched mid-make reports the download step again: the count holds (emulator, 2026-12-10). */
    @Test public void theStepCountNeverGoesBack() {
        DepthRow row = DepthRow.of(false, false, true, running("download", 40), 3);
        assertEquals(3, row.stepNumber);
        assertEquals(4, DepthRow.of(false, false, true, running("objects", 0), 3).stepNumber);
    }

    @Test public void theBarFillsAcrossTheSteps() {
        DepthRow subject = DepthRow.of(false, false, true, running("subject", 50), 0);
        assertEquals((2 + 0.5f) / 6f, subject.share(50), 1e-4f);
        assertEquals(0f, DepthRow.of(false, false, true, null, 0).share(50), 0f);
    }

    /** Between the make's end and its taking up, Make never shows again (review, 2026-12-11). */
    @Test public void aFinishedMakeReadsAsItsLastStepUntilTakenUp() {
        LayeredMaking.Shown done = LayeredMaking.of(new LayeredMaking.Make(LayeredMaker.Phase.DONE,
            "save", 100, 100, "", "subject", false), null, true, 0L, true);
        DepthRow row = DepthRow.of(false, false, true, done, 5);
        assertEquals(DepthRow.Trail.MAKING, row.trail());
        assertEquals(DepthRow.STEPS, row.stepNumber);
    }
}
