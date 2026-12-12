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
public final class FittedWords {

    public static final String ELLIPSIS = "…";

    /** Which end of the words gives way to the ellipsis. */
    public enum Cut { END, START }

    /**
     * Text widths on one {@link Paint}, left as it was found. Each answer is kept with the inputs it
     * came from (the words, how much of them, the size, the face, the font features and letter
     * spacing, the room), and
     * a question asked again with the same inputs is answered from what was kept: a redraw for a
     * colour, a glide or a press measures nothing. Each real measure is counted, so a test can tell.
     * Keeps {@link #SETS} by two answers, the older of a pair giving way; nothing is allocated per question.
     */
    public static final class Measure {
        /** How many pairs of kept answers: room for every status item's words on a full bar. */
        static final int SETS = 128;

        @NonNull private final Paint mPaint;
        private int mCount;
        @NonNull private final Kept[] mKept = new Kept[SETS * 2];
        /** Per pair, which of its two was asked last. */
        @NonNull private final boolean[] mSecondLast = new boolean[SETS];

        public Measure(@NonNull Paint paint) {
            mPaint = paint;
            for (int i = 0; i < mKept.length; i++) mKept[i] = new Kept();
        }

        /** How many measures this has made. */
        public int count() {
            return mCount;
        }

        /** One kept answer and what it came from. */
        private static final class Kept {
            @Nullable String text;
            int end;
            float size;
            @Nullable Typeface face;
            @Nullable String features;
            float spacing;
            /** NaN for a width; the room, for a count of characters that fit. */
            float room;
            boolean fromStart;
            float answer;

            boolean is(@NonNull String text, int end, float size, @Nullable Typeface face, @Nullable String features,
                       float spacing, float room, boolean fromStart) {
                return this.text != null && end == this.end && size == this.size && face == this.face
                    && spacing == this.spacing
                    && fromStart == this.fromStart
                    && (Float.isNaN(room) ? Float.isNaN(this.room) : room == this.room)
                    && (features == null ? this.features == null : features.equals(this.features))
                    && (text == this.text || text.equals(this.text));
            }
        }

        private int set(@NonNull String text, int end, float size, @Nullable String features, float room) {
            int hash = text.hashCode() * 31 + end;
            hash = hash * 31 + Float.floatToIntBits(size);
            hash = hash * 31 + (Float.isNaN(room) ? 0 : Float.floatToIntBits(room));
            hash = hash * 31 + (features == null ? 0 : features.hashCode());
            hash ^= hash >>> 16;
            return (hash & 0x7fffffff) % SETS;
        }

        /** The kept answer for these inputs, or null; marks it asked last. */
        @Nullable
        private Kept find(int set, @NonNull String text, int end, float size, @Nullable Typeface face,
                          @Nullable String features, float room, boolean fromStart) {
            for (int k = 0; k < 2; k++) {
                Kept kept = mKept[set * 2 + k];
                if (kept.is(text, end, size, face, features, mPaint.getLetterSpacing(), room, fromStart)) {
                    mSecondLast[set] = k == 1;
                    return kept;
                }
            }
            return null;
        }

        private void keep(int set, @NonNull String text, int end, float size, @Nullable Typeface face,
                          @Nullable String features, float room, boolean fromStart, float answer) {
            // The one not asked last gives way.
            int k = mSecondLast[set] ? 0 : 1;
            Kept kept = mKept[set * 2 + k];
            kept.text = text;
            kept.end = end;
            kept.size = size;
            kept.face = face;
            kept.features = features;
            kept.spacing = mPaint.getLetterSpacing();
            kept.room = room;
            kept.fromStart = fromStart;
            kept.answer = answer;
            mSecondLast[set] = k == 1;
        }

        public float width(@NonNull String text, float sizePx, @Nullable Typeface face) {
            return width(text, text.length(), sizePx, face, null);
        }

        /** The width of {@code text}'s first {@code end} characters in {@code face} at {@code sizePx}, with {@code features} on. */
        public float width(@NonNull String text, int end, float sizePx, @Nullable Typeface face, @Nullable String features) {
            // Named or not, the features the width is taken with are part of what it came from.
            String asked = features;
            if (features == null) features = mPaint.getFontFeatureSettings();
            int set = set(text, end, sizePx, features, Float.NaN);
            Kept kept = find(set, text, end, sizePx, face, features, Float.NaN, true);
            if (kept != null) return kept.answer;
            mCount++;
            float size = mPaint.getTextSize();
            Typeface face0 = mPaint.getTypeface();
            String features0 = asked == null ? null : mPaint.getFontFeatureSettings();
            mPaint.setTextSize(sizePx);
            mPaint.setTypeface(face);
            if (asked != null) mPaint.setFontFeatureSettings(asked);
            float width = mPaint.measureText(text, 0, end);
            if (asked != null) mPaint.setFontFeatureSettings(features0);
            mPaint.setTextSize(size);
            mPaint.setTypeface(face0);
            keep(set, text, end, sizePx, face, features, Float.NaN, true, width);
            return width;
        }

        /** How many characters of {@code text}, from its start or from its end, stand within {@code room}. */
        public int fits(@NonNull String text, boolean fromStart, float room, float sizePx, @Nullable Typeface face) {
            float within = Math.max(0f, room);
            String features = mPaint.getFontFeatureSettings();
            int set = set(text, text.length(), sizePx, features, within);
            Kept kept = find(set, text, text.length(), sizePx, face, features, within, fromStart);
            if (kept != null) return (int) kept.answer;
            mCount++;
            float size = mPaint.getTextSize();
            Typeface face0 = mPaint.getTypeface();
            mPaint.setTextSize(sizePx);
            mPaint.setTypeface(face);
            int count = mPaint.breakText(text, fromStart, within, null);
            mPaint.setTextSize(size);
            mPaint.setTypeface(face0);
            keep(set, text, text.length(), sizePx, face, features, within, fromStart, count);
            return count;
        }
    }

    /**
     * Words as {@link android.text.TextUtils#ellipsize} cuts them, kept with what they were cut
     * from (the paint, its size, letter spacing and face, the words, the room, the end): for a view whose look is
     * the platform's cut. A redraw that moved and changed nothing cuts none again. Holds a fixed
     * number of answers, the oldest giving way.
     */
    public static final class Ellipsized {
        @NonNull private final android.text.TextPaint[] mPaint;
        @NonNull private final float[] mSize;
        @NonNull private final float[] mSpacing;
        @NonNull private final Typeface[] mFace;
        @NonNull private final String[] mText;
        @NonNull private final float[] mWidth;
        @NonNull private final android.text.TextUtils.TruncateAt[] mEnd;
        @NonNull private final String[] mShown;
        private int mNext;
        private int mMade;

        /** Keeps the last {@code slots} answers. */
        public Ellipsized(int slots) {
            mPaint = new android.text.TextPaint[slots];
            mSize = new float[slots];
            mSpacing = new float[slots];
            mFace = new Typeface[slots];
            mText = new String[slots];
            mWidth = new float[slots];
            mEnd = new android.text.TextUtils.TruncateAt[slots];
            mShown = new String[slots];
        }

        /** How many cuts this has made. */
        public int made() {
            return mMade;
        }

        @NonNull
        public String cut(@NonNull android.text.TextPaint paint, @NonNull String text, float width,
                          @NonNull android.text.TextUtils.TruncateAt end) {
            float size = paint.getTextSize();
            float spacing = paint.getLetterSpacing();
            Typeface face = paint.getTypeface();
            for (int i = 0; i < mShown.length; i++) {
                if (mPaint[i] == paint && mSize[i] == size && mSpacing[i] == spacing && mFace[i] == face
                    && mWidth[i] == width
                    && mEnd[i] == end && text.equals(mText[i])) {
                    return mShown[i];
                }
            }
            String shown = android.text.TextUtils.ellipsize(text, paint, width, end).toString();
            int i = mNext;
            mNext = (mNext + 1) % mShown.length;
            mPaint[i] = paint;
            mSize[i] = size;
            mSpacing[i] = spacing;
            mFace[i] = face;
            mText[i] = text;
            mWidth[i] = width;
            mEnd[i] = end;
            mShown[i] = shown;
            mMade++;
            return shown;
        }
    }

    /** How many times a fitted size is measured again before it stands: once is nearly always enough. */
    static final int SETTLE_STEPS = 3;

    /**
     * The size {@code text} in {@code face} stands whole in {@code room} at: {@code mostPx} where it
     * fits, shrunk to the room where it does not, never below {@code leastPx}; below that
     * {@link #cut} cuts it.
     */
    public static float size(@NonNull Measure measure, @NonNull String text, float room, float mostPx, float leastPx,
                             @Nullable Typeface face) {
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

    /**
     * {@code text} cut to {@code room} px in {@code face} at {@code sizePx}, an ellipsis where it gave
     * way. Cut at the end, a space left before the ellipsis goes; cut at the start, the kept tail
     * stands as typed.
     */
    @NonNull
    public static String cut(@NonNull Measure measure, @NonNull String text, float room, float sizePx,
                             @Nullable Typeface face, @NonNull Cut cut) {
        if (text.isEmpty() || measure.width(text, sizePx, face) <= room) return text;
        float left = room - measure.width(ELLIPSIS, sizePx, face);
        boolean fromStart = cut == Cut.END;
        int kept = measure.fits(text, fromStart, left, sizePx, face);
        // Nothing fits beside it: cut at the end the words go; cut at the start the ellipsis stays, as the search pill's always did.
        if (kept <= 0) return fromStart ? "" : ELLIPSIS;
        return fromStart ? text.substring(0, kept).trim() + ELLIPSIS
            : ELLIPSIS + text.substring(text.length() - kept);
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
    public FittedWords fit(@NonNull Measure measure, @NonNull String text, float room, float mostPx, float leastPx,
                           @Nullable Typeface face, @NonNull Cut cut) {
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
    public String shown() {
        return mShown;
    }

    /** The size they stand at, px. */
    public float size() {
        return mSize;
    }
}
