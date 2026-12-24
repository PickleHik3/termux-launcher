package com.termux.app.terminal;

import android.app.Application;
import android.os.Build;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class ClockFaceMetricsTest {

    @Test
    public void snapshot_usesPadded24HourTimeAndSpecifiedDateFormat() {
        TimeZone utc = TimeZone.getTimeZone("UTC");
        Calendar calendar = Calendar.getInstance(utc);
        calendar.clear();
        calendar.set(2026, Calendar.JULY, 22, 4, 5, 6);

        Locale saved = Locale.getDefault();
        Locale.setDefault(Locale.UK);
        try {
            ClockFaceRenderer.ClockSnapshot snapshot =
                ClockFaceRenderer.snapshot(calendar.getTimeInMillis(), utc);

            assertEquals("04", snapshot.hh);
            assertEquals("05", snapshot.mm);
            assertEquals("06", snapshot.ss);
            // Sentence case from the locale's own pattern (#111), no longer "WED 22 JUL".
            assertEquals("Wed 22 Jul", snapshot.date);
            assertEquals("", snapshot.period);
        } finally {
            Locale.setDefault(saved);
        }
    }

    @Test
    public void snapshot_amPmMode_usesTwelveHourTimeAndPeriod() {
        TimeZone utc = TimeZone.getTimeZone("UTC");
        Calendar calendar = Calendar.getInstance(utc);
        calendar.clear();
        calendar.set(2026, Calendar.JULY, 22, 16, 5, 6);

        ClockFaceRenderer.ClockSnapshot snapshot =
            ClockFaceRenderer.snapshot(calendar.getTimeInMillis(), utc, true);

        assertEquals("04", snapshot.hh);
        assertEquals("PM", snapshot.period);
    }

    @Test
    public void flip_pairGapIsOneAndAHalfDigitGaps() {
        // 5.7dp between the cards of a pair, so the hour stands 8.55dp off the minutes
        // (it was 13.5dp, which read as two separate numbers).
        assertEquals(1.5f, ClockFaceRenderer.FLIP_PAIR_GAP_RATIO, 0f);
        assertEquals(8.55f, ClockFaceRenderer.flipPairGapDp(5.7f), 1e-4f);
        assertEquals(4f * 26f + 2f * 5.7f + 8.55f,
            ClockFaceRenderer.flipRowWidthDp(26f, 5.7f), 1e-4f);
    }

    /**
     * A face whose parts all scale — the shape every face had before #111 — so the old cases
     * read the same: a 48 column, a 34 band, a 130-wide time row and a 150-wide date row.
     */
    private static ClockFaceRenderer.FitParts allScaled() {
        ClockFaceRenderer.FitParts parts = new ClockFaceRenderer.FitParts();
        parts.band = 34f;
        parts.columnScaled = 48f;
        parts.timeScaled = 130f;
        parts.dateScaled = 150f;
        return parts;
    }

    private static float[] plan(ClockFaceRenderer.FitParts parts, float height, float width) {
        return ClockFaceRenderer.fitScalePlan(parts, height, width, new float[3]);
    }

    @Test
    public void fitScale_growsTheWholeColumnToTheBudgetButNeverPastTheCeiling() {
        // 58 budget over a 48 column: the date stays and the face grows by one uniform scale.
        float[] plan = plan(allScaled(), 58f, 400f);
        assertEquals(58f / 48f, plan[0], 1e-4f);
        assertEquals(1f, plan[1], 0f);
        assertEquals(150f * plan[0], plan[2], 1e-3f);
        // A tall budget stops at the ceiling.
        float[] tall = plan(allScaled(), 200f, 4000f);
        assertEquals(ClockFaceRenderer.FIT_MAX_SCALE, tall[0], 0f);
    }

    @Test
    public void fitScale_widthBudgetShrinksTheWholeFaceTogether() {
        float[] plan = plan(allScaled(), 58f, 120f);
        assertEquals(120f / 150f, plan[0], 1e-4f);
        assertEquals(1f, plan[1], 0f);
    }

    @Test
    public void fitScale_dropsTheDateOnlyWhereItsTextAloneIsTallerThanTheBox() {
        ClockFaceRenderer.FitParts parts = allScaled();
        parts.columnFixed = 14f;
        assertEquals(1f, plan(parts, 15f, 400f)[1], 0f);
        float[] low = plan(parts, 12f, 400f);
        assertEquals(0f, low[1], 0f);
        assertEquals(12f / 34f, low[0], 1e-4f);
        assertEquals(130f * low[0], low[2], 1e-3f);
    }

    @Test
    public void fitScale_theLabelRowKeepsItsSizeAndTheDigitsMakeRoomForIt() {
        // A 14px label row under a 39px scaled column in a 49px budget: (49 - 14) / 39.
        ClockFaceRenderer.FitParts parts = allScaled();
        parts.columnScaled = 39f;
        parts.columnFixed = 14f;
        parts.timeFixed = 13f;
        parts.dateScaled = 39f;
        parts.dateFixed = 55f;
        float[] plan = plan(parts, 49f, 400f);
        assertEquals(35f / 39f, plan[0], 1e-4f);
        assertEquals("the column fills the budget exactly", 49f, parts.column(plan[0], true),
            1e-3f);
        // Width: the 13px seconds hold, only the 130px of digits shrink: (120 - 13) / 130.
        float[] narrow = plan(parts, 49f, 120f);
        assertEquals(107f / 130f, narrow[0], 1e-4f);
        assertEquals(120f, narrow[2], 1e-3f);
    }

    @Test
    public void fitScale_aStackedStrokeNeverPaintsUnderItsFloor() {
        // Tape: a .1-per-scale track under the column, floored at 1px.
        ClockFaceRenderer.FitParts parts = allScaled();
        parts.columnFixed = 14f;
        parts.strokeScaled = 1.5f;
        parts.strokeFloor = 1f;
        float scale = plan(parts, 49f, 400f)[0];
        assertEquals(49f, parts.column(scale, true), 1e-3f);
        // Squeezed until the track would be under 1px: the floor is reserved instead.
        float squeezed = plan(parts, 20f, 400f)[0];
        assertTrue(1.5f * squeezed < 1f);
        assertEquals(20f, parts.column(squeezed, true), 1e-3f);
    }

    @Test
    public void bandStroke_isAFractionOfTheBandWithAOnePixelFloorOncePainted() {
        // Proportional: twice the band, twice the stroke.
        assertEquals(3f, ClockFaceRenderer.bandStroke(1f / 11f, 33f, 1f, 1f), 1e-4f);
        assertEquals(6f, ClockFaceRenderer.bandStroke(1f / 11f, 66f, 1f, 1f), 1e-4f);
        // Floored: a .5 stroke at scale .8 is raised so it paints 1px (1.25 before the scale).
        assertEquals(1.25f, ClockFaceRenderer.bandStroke(1f / 64f, 32f, .8f, 1f), 1e-4f);
    }
}
