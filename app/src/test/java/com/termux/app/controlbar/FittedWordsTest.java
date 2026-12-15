package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Paint;
import android.graphics.Typeface;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** Words in their room: kept until an input changes, shrunk before cut, cut at either end. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class FittedWordsTest {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final FittedWords.Measure measure = new FittedWords.Measure(paint);
    private static final Typeface FACE = Typeface.DEFAULT;
    private static final String WORDS = "Partly cloudy all afternoon";

    @Test public void anAnswerIsKeptUntilAnInputChanges() {
        FittedWords words = new FittedWords();
        words.fit(measure, WORDS, 80f, 20f, 12f, FACE, FittedWords.Cut.END);
        int first = measure.count();
        assertTrue(first > 0);
        words.fit(measure, WORDS, 80f, 20f, 12f, FACE, FittedWords.Cut.END);
        assertEquals("the same inputs measure nothing", first, measure.count());
        words.fit(measure, WORDS, 90f, 20f, 12f, FACE, FittedWords.Cut.END);
        assertTrue("a new room measures again", measure.count() > first);
        int second = measure.count();
        words.fit(measure, WORDS + "!", 90f, 20f, 12f, FACE, FittedWords.Cut.END);
        assertTrue("new words measure again", measure.count() > second);
    }

    @Test public void wordsShrinkTowardTheLeastSizeBeforeTheyAreCut() {
        float whole = measure.width(WORDS, 20f, FACE);
        FittedWords words = new FittedWords().fit(measure, WORDS, whole * 0.8f, 20f, 12f, FACE, FittedWords.Cut.END);
        assertEquals("shrunk, not cut", WORDS, words.shown());
        assertTrue(words.size() < 20f && words.size() >= 12f);
        assertTrue(measure.width(WORDS, words.size(), FACE) <= whole * 0.8f + 0.5f);
        // Too little room even at the least size: cut at the least size.
        FittedWords cut = new FittedWords().fit(measure, WORDS, whole * 0.3f, 20f, 12f, FACE, FittedWords.Cut.END);
        assertEquals(12f, cut.size(), 0f);
        assertTrue(cut.shown().endsWith(FittedWords.ELLIPSIS));
    }

    @Test public void wordsCutAtTheEndOrAtTheStart() {
        float room = measure.width(WORDS, 16f, FACE) / 2f;
        String end = new FittedWords().fit(measure, WORDS, room, 16f, 16f, FACE, FittedWords.Cut.END).shown();
        String start = new FittedWords().fit(measure, WORDS, room, 16f, 16f, FACE, FittedWords.Cut.START).shown();
        assertTrue(end, end.startsWith("Partly") && end.endsWith(FittedWords.ELLIPSIS));
        assertTrue(start, start.startsWith(FittedWords.ELLIPSIS) && start.endsWith("afternoon"));
        assertTrue(measure.width(end, 16f, FACE) <= room + 0.5f);
        assertTrue(measure.width(start, 16f, FACE) <= room + 0.5f);
        // Equal most and least sizes only cut: the size never moves.
        assertEquals(16f, new FittedWords().fit(measure, WORDS, room, 16f, 16f, FACE, FittedWords.Cut.END).size(), 0f);
    }

    /** A width taken under other font features is another question: tabular figures are not proportional ones. */
    @Test public void theFeaturesAWidthWasTakenWithArePartOfItsQuestion() {
        float proportional = measure.width("1111", 20f, FACE);
        int counted = measure.count();
        paint.setFontFeatureSettings("tnum");
        measure.width("1111", 20f, FACE);
        assertTrue("asked again under other features", measure.count() > counted);
        paint.setFontFeatureSettings(null);
        assertEquals(proportional, measure.width("1111", 20f, FACE), 0f);
    }

    /** The platform's cut, kept: the same words, room and paint cut once; another size cuts again. */
    @Test public void aPlatformCutIsKeptWithWhatItWasCutFrom() {
        android.text.TextPaint text = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
        text.setTextSize(18f);
        FittedWords.Ellipsized cuts = new FittedWords.Ellipsized(4);
        String once = cuts.cut(text, WORDS, 90f, android.text.TextUtils.TruncateAt.END);
        assertEquals(android.text.TextUtils.ellipsize(WORDS, text, 90f, android.text.TextUtils.TruncateAt.END).toString(), once);
        cuts.cut(text, WORDS, 90f, android.text.TextUtils.TruncateAt.END);
        assertEquals(1, cuts.made());
        text.setTextSize(14f);
        cuts.cut(text, WORDS, 90f, android.text.TextUtils.TruncateAt.END);
        assertEquals("a new size cuts again", 2, cuts.made());
    }

    /** Letter spacing is part of a width's question: the palette's mono rows set it. */
    @Test public void aWidthUnderOtherLetterSpacingIsMeasuredAgain() {
        float plain = measure.width(WORDS, 20f, FACE);
        paint.setLetterSpacing(0.1f);
        assertTrue("wider with spacing", measure.width(WORDS, 20f, FACE) > plain);
        paint.setLetterSpacing(0f);
        assertEquals(plain, measure.width(WORDS, 20f, FACE), 0f);
    }

    /** Cut at its start, the kept tail stands as typed: a space after the ellipsis stays (the search pill's look). */
    @Test public void aStartCutKeepsTheTailAsTyped() {
        String typed = "abcdefghij klmnop";
        float room = measure.width(FittedWords.ELLIPSIS + " klmnop", 16f, FACE) + 0.5f;
        String shown = FittedWords.cut(measure, typed, room, 16f, FACE, FittedWords.Cut.START);
        assertEquals(FittedWords.ELLIPSIS + " klmnop", shown);
        // No room for one character beside the ellipsis: the ellipsis alone stays.
        float tight = measure.width(FittedWords.ELLIPSIS, 16f, FACE) + 0.1f;
        assertEquals(FittedWords.ELLIPSIS, FittedWords.cut(measure, typed, tight, 16f, FACE, FittedWords.Cut.START));
    }

    @Test public void theMeasureLeavesThePaintAsItFoundIt() {
        paint.setTextSize(9f);
        paint.setTypeface(Typeface.MONOSPACE);
        measure.width(WORDS, WORDS.length(), 30f, FACE, "tnum");
        measure.fits(WORDS, true, 40f, 30f, FACE);
        assertEquals(9f, paint.getTextSize(), 0f);
        assertEquals(Typeface.MONOSPACE, paint.getTypeface());
    }
}
