package com.termux.app.controlbar;

import android.graphics.Paint;
import android.graphics.Typeface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Words in their room: shrunk toward a least size where they overrun it, then cut with an
 * ellipsis at the end or the start. One per label, kept with what it was fitted from: asked again
 * with the same words, room, sizes, face and cut, it measures nothing. A redraw for a colour, a
 * glide or a press so costs a few compares, not a measure of every word.
 */
final class FittedWords {

    static final String ELLIPSIS = "…";

    /** Which end of the words gives way to the ellipsis. */
    enum Cut { END, START }

    /**
     * Text widths on one {@link Paint}, left as it was found. Each measure is counted, so a test
     * can tell a redraw that measured nothing.
     */
    static final class Measure {
        @NonNull private final Paint mPaint;
        private int mCount;

        Measure(@NonNull Paint paint) {
            mPaint = paint;
        }

        /** How many measures this has made. */
        int count() {
            return mCount;
        }

        float width(@NonNull String text, float sizePx, @NonNull Typeface face) {
            return width(text, text.length(), sizePx, face, null);
        }

        /** The width of {@code text}'s first {@code end} characters in {@code face} at {@code sizePx}, with {@code features} on. */
        float width(@NonNull String text, int end, float sizePx, @NonNull Typeface face, @Nullable String features) {
            mCount++;
            float size = mPaint.getTextSize();
            Typeface face0 = mPaint.getTypeface();
            String features0 = features == null ? null : mPaint.getFontFeatureSettings();
            mPaint.setTextSize(sizePx);
            mPaint.setTypeface(face);
            if (features != null) mPaint.setFontFeatureSettings(features);
            float width = mPaint.measureText(text, 0, end);
            if (features != null) mPaint.setFontFeatureSettings(features0);
            mPaint.setTextSize(size);
            mPaint.setTypeface(face0);
            return width;
        }

        /** How many characters of {@code text}, from its start or from its end, stand within {@code room}. */
        int fits(@NonNull String text, boolean fromStart, float room, float sizePx, @NonNull Typeface face) {
            mCount++;
            float size = mPaint.getTextSize();
            Typeface face0 = mPaint.getTypeface();
            mPaint.setTextSize(sizePx);
            mPaint.setTypeface(face);
            int kept = mPaint.breakText(text, fromStart, Math.max(0f, room), null);
            mPaint.setTextSize(size);
            mPaint.setTypeface(face0);
            return kept;
        }
    }

    /** How many times a fitted size is measured again before it stands: once is nearly always enough. */
    static final int SETTLE_STEPS = 3;

    /**
     * The size {@code text} in {@code face} stands whole in {@code room} at: {@code mostPx} where it
     * fits, shrunk to the room where it does not, never below {@code leastPx}; below that
     * {@link #cut} cuts it.
     */
    static float size(@NonNull Measure measure, @NonNull String text, float room, float mostPx, float leastPx,
                      @NonNull Typeface face) {
        if (text.isEmpty() || mostPx <= 0f) return mostPx;
        float least = Math.min(leastPx, mostPx);
        float size = mostPx * WordsFit.scale(measure.width(text, mostPx, face), room, 1f, least / mostPx);
        // Text does not widen exactly with its size (hinting rounds each glyph): measured again at
        // the size picked, and brought down by what it still overruns.
        for (int i = 0; i < SETTLE_STEPS && size > least; i++) {
            float drawn = measure.width(text, size, face);
            if (drawn <= room) break;
            size = Math.max(least, size * room / drawn);
        }
        return size;
    }

    /** {@code text} cut to {@code room} px in {@code face} at {@code sizePx}, an ellipsis where it gave way. */
    @NonNull
    static String cut(@NonNull Measure measure, @NonNull String text, float room, float sizePx,
                      @NonNull Typeface face, @NonNull Cut cut) {
        if (text.isEmpty() || measure.width(text, sizePx, face) <= room) return text;
        float left = room - measure.width(ELLIPSIS, sizePx, face);
        boolean fromStart = cut == Cut.END;
        int kept = measure.fits(text, fromStart, left, sizePx, face);
        if (kept <= 0) return "";
        return fromStart ? text.substring(0, kept).trim() + ELLIPSIS
            : ELLIPSIS + text.substring(text.length() - kept).trim();
    }

    @Nullable private String mFrom;
    private float mRoom = -1f;
    private float mMost = -1f;
    private float mLeast = -1f;
    @Nullable private Typeface mFace;
    @Nullable private Cut mCut;
    @NonNull private String mShown = "";
    private float mSize;

    /**
     * Fits {@code text} into {@code room}: at {@code mostPx} where it stands whole, shrunk no lower
     * than {@code leastPx} (equal to {@code mostPx} only cuts), then cut at {@code cut}'s end. Kept
     * until one of these changes. Read the answer from {@link #shown} and {@link #size}.
     */
    @NonNull
    FittedWords fit(@NonNull Measure measure, @NonNull String text, float room, float mostPx, float leastPx,
                    @NonNull Typeface face, @NonNull Cut cut) {
        if (text.equals(mFrom) && room == mRoom && mostPx == mMost && leastPx == mLeast && face == mFace
            && cut == mCut) {
            return this;
        }
        mFrom = text;
        mRoom = room;
        mMost = mostPx;
        mLeast = leastPx;
        mFace = face;
        mCut = cut;
        mSize = size(measure, text, room, mostPx, leastPx, face);
        mShown = cut(measure, text, room, mSize, face, cut);
        return this;
    }

    /** The words as they stand in the room. */
    @NonNull
    String shown() {
        return mShown;
    }

    /** The size they stand at, px. */
    float size() {
        return mSize;
    }
}
