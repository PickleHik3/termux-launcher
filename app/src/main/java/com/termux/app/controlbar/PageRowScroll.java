package com.termux.app.controlbar;

/**
 * Where Home's page numbers stand when they are more than the Dock has room for, pure: the cells
 * keep their size, share the room evenly and the row shows as many whole ones as fit ({@link #fits},
 * {@link #cellPx}). At rest it follows the accent thumb ({@link PillThumb}), which it holds as near
 * its middle as its ends allow, so the page in front is always in view and the row moves with it. A
 * finger takes the row along and a flick lets it glide; it comes to rest on whole cells and stays
 * there until the page in front changes or it was left alone a while, when it glides back to the
 * thumb ({@link #follow(float, long, long)}).
 *
 * <p>Offsets are px from the strip's start, along it: x on a row, y down the rail. It runs on the
 * caller's clock (ms), as the thumb does; between moves it is still and nothing repaints.</p>
 */
final class PageRowScroll {

    /** How fast a row let go slows: what is left to go falls to a third every this many ms. */
    static final float GLIDE_MS = 150f;
    /** How far in from an end with more numbers past it a number shows whole, in cells: the last one in view is dimmed. */
    private static final float FADE_CELLS = 0.7f;
    /** Nearer than this is there, px. */
    private static final float STILL_PX = 0.5f;

    /** How many numbers show, how far apart they start, and how far the row can go. */
    private int mShown = 1;
    private float mPitch;
    private float mMost;
    /** Whether a finger left it where it stands, instead of it following the thumb. */
    private boolean mHeld;
    /** Where a held row stands or comes to rest, how far short of it the glide began, and when. */
    private float mRest;
    private float mShort;
    private long mGlideStart;
    /** On its way back to the thumb: from where, since when and for how long. */
    private float mBackFrom;
    private long mBackStart;
    private long mBackMs;

    /** How many of {@code count} cells fit whole in {@code roomPx}, each at least {@code leastPx} long; one at the least. */
    static int fits(int count, float leastPx, float gapPx, float roomPx) {
        int fit = (int) Math.floor((roomPx + gapPx) / Math.max(1f, leastPx + gapPx) + 0.001f);
        return Math.max(1, Math.min(count, fit));
    }

    /** The cell that lets {@code shown} of them share {@code roomPx} evenly. */
    static float cellPx(int shown, float gapPx, float roomPx) {
        return Math.max(0f, (roomPx - gapPx * (shown - 1)) / shown);
    }

    /** {@code count} numbers, {@code shown} of them in view, start {@code pitchPx} apart. Where a finger left the row is kept. */
    void fit(int count, int shown, float pitchPx) {
        mShown = Math.max(1, shown);
        mPitch = Math.max(0f, pitchPx);
        mMost = Math.max(0, count - mShown) * mPitch;
    }

    /** Whether there are more numbers than show. */
    boolean scrolls() {
        return mMost > 0f;
    }

    /** How far the row is scrolled at {@code now}, with the thumb standing at {@code slot} ({@link PillThumb#slotAt}). */
    float at(float slot, long now) {
        if (!scrolls()) return 0f;
        if (mHeld) return inside(mRest - shortAt(now));
        float follow = around(slot);
        float back = backAt(now);
        if (back >= 1f) return follow;
        float from = inside(mBackFrom);
        return from + (follow - from) * CubicCurve.EMPHASIZED.at(back);
    }

    /** Whether it moves by itself at {@code now}: gliding to its rest, or back to the thumb. */
    boolean movingAt(long now) {
        return scrolls() && (mHeld ? Math.abs(shortAt(now)) > STILL_PX : backAt(now) < 1f);
    }

    /** Whether it still glides so far from its rest at {@code now} that a finger landing means to stop it. */
    boolean glidingAt(long now) {
        return scrolls() && mHeld && Math.abs(shortAt(now)) > mPitch / 4f;
    }

    /** Holds the row at {@code offsetPx}, stopping any glide. */
    void hold(float offsetPx) {
        mHeld = true;
        mRest = inside(offsetPx);
        mShort = 0f;
    }

    /** Holds the row, standing at {@code fromPx}, with number {@code index} whole in view: one that is leaves it where it stands. */
    void show(int index, float fromPx) {
        if (mPitch <= 0f) return;
        int first = Math.round(fromPx / mPitch);
        hold(Math.max(index - mShown + 1, Math.min(index, first)) * mPitch);
    }

    /** The finger holding it moved it {@code px} on; past an end it stays there. */
    void dragBy(float px) {
        if (mHeld) hold(mRest + px);
    }

    /** The finger let it go at {@code pxPerSecond}: it glides on from there to rest on whole cells. */
    void release(float pxPerSecond, long now) {
        if (!mHeld || mPitch <= 0f) return;
        float from = mRest;
        mRest = inside(Math.round((from + pxPerSecond * GLIDE_MS / 1000f) / mPitch) * mPitch);
        mShort = mRest - from;
        mGlideStart = now;
    }

    /** The page in front changes: a row a finger left at {@code fromPx} goes back to the thumb over {@code durationMs}. */
    void follow(float fromPx, long now, long durationMs) {
        if (!mHeld) return;
        mHeld = false;
        mBackFrom = fromPx;
        mBackStart = now;
        mBackMs = durationMs;
    }

    /** Follows the thumb from now on, at once. */
    void follow() {
        mHeld = false;
        mBackMs = 0L;
    }

    /** The fade ({@link #shown}) for numbers in cells {@code cellPx} long. */
    static float fadePx(float cellPx) {
        return cellPx * FADE_CELLS;
    }

    /**
     * How much of a thing is seen with its middle at {@code middle}, in a row shown from
     * {@code start} to {@code end}: whole but near an end that has more past it ({@code before} and
     * {@code after} px of it), where it fades out over {@code fadePx}.
     */
    static float shown(float middle, float start, float end, float before, float after, float fadePx) {
        float fade = Math.min(fadePx, (end - start) / 2f);
        if (fade <= 0f) return 1f;
        return edge(middle - start, before, fade) * edge(end - middle, after, fade);
    }

    private static float edge(float in, float past, float fade) {
        return 1f - share(past / fade) * (1f - share(in / fade));
    }

    private static float share(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    /** Where the row stands with {@code slot} as near its middle as its ends allow, on whole cells for a whole slot. */
    private float around(float slot) {
        return inside((slot - (mShown - 1) / 2) * mPitch);
    }

    private float inside(float offset) {
        return Math.max(0f, Math.min(mMost, offset));
    }

    private float shortAt(long now) {
        return mShort == 0f ? 0f : mShort * (float) Math.exp(-Math.max(0L, now - mGlideStart) / GLIDE_MS);
    }

    private float backAt(long now) {
        return mBackMs <= 0L ? 1f : share((now - mBackStart) / (float) mBackMs);
    }
}
