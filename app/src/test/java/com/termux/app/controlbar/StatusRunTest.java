package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The status row's items stand by their content, one gap apart, in either bar (StatusRun). */
public class StatusRunTest {

    private final StatusRun run = new StatusRun();

    // pong 12-06: Home's house badge took a third of its span and the marks stood 28dp off it.
    @Test
    public void marksStartOneGapAfterABadgeNarrowerThanItsSpan() {
        run.drew(0, 0, 2, 34f);
        assertEquals(42f, run.startPx(0, 2, 80f, 8f), 0f);
    }

    // Review 12-06: pushing marks off a badge that fills its span took their cells' room.
    @Test
    public void marksWithNoRoomToReclaimKeepTheirSpan() {
        run.drew(0, 0, 2, 80f);
        assertEquals(80f, run.startPx(0, 2, 80f, 8f), 0f);
        run.reset();
        run.drew(0, 0, 2, 75f);
        assertEquals(80f, run.startPx(0, 2, 80f, 8f), 0f);
    }

    @Test
    public void withNothingDrawnBeforeTheSpanIsKept() {
        assertEquals(80f, run.startPx(0, 2, 80f, 8f), 0f);
        run.drew(0, 0, 2, Float.NaN);
        assertEquals(80f, run.startPx(0, 2, 80f, 8f), 0f);
    }

    // Review 12-06: PLACE | Search | MARKS: the marks never cross into Search's cell.
    @Test
    public void somethingBetweenTwoItemsKeepsItsRoom() {
        run.drew(0, 0, 2, 34f);
        assertEquals(80f, run.startPx(0, 3, 80f, 8f), 0f);
        // Another line is not the run either.
        assertEquals(80f, run.startPx(1, 2, 80f, 8f), 0f);
    }

    @Test
    public void aBadgeEndingPastTheSpanIsNotBeforeIt() {
        run.drew(0, 0, 2, 120f);
        assertEquals(80f, run.startPx(0, 2, 80f, 8f), 0f);
    }

    @Test
    public void theReadingsFollowTheLastItemThatDrew() {
        // Badge, then marks that drew up to 120, then the readings.
        run.drew(0, 0, 2, 34f);
        assertEquals(42f, run.startPx(0, 2, 80f, 8f), 0f);
        run.drew(0, 2, 7, 120f);
        assertEquals(128f, run.startPx(0, 7, 280f, 8f), 0f);
        // With no marks shown, the readings take the room up to one gap after the badge.
        run.reset();
        run.drew(0, 0, 2, 34f);
        run.drew(0, 2, 7, Float.NaN);
        assertEquals(42f, run.startPx(0, 7, 280f, 8f), 0f);
    }

    @Test
    public void aGapInTheRunEndsIt() {
        // The badge, an empty cell, marks that drew nothing, then readings meeting the marks.
        run.drew(0, 0, 2, 34f);
        run.drew(0, 3, 7, Float.NaN);
        assertEquals(280f, run.startPx(0, 7, 280f, 8f), 0f);
    }
}
