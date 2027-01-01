package com.termux.app.tiling.desktop;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The landing frame drawn while a pane is carried (spec
 * {@code project-docs/active/landing-frame-2026-12-07.md}): one frame where the pane lands, a
 * thin outline round a tab join's target, and the new edges of the panes that give way. A change
 * of landing place glides every edge in a straight line from where it is drawn to the new place,
 * once ({@link StackMotion#MOVE_MS}, {@link StackMotion#EASE}); with reduced motion the new place
 * fades in instead ({@link StackMotion#FADE_MS}). The first of a carry fades in, and the last fades
 * out where it stands. Nothing runs while the place stays the same.
 *
 * <p>Rectangles are kept in their Workspace page's strip coordinates and placed on the screen at
 * each draw, so a slide of the strip or the stack carries them along. When the place is let go
 * with nothing to land on, the pill flies home ({@link #flyHome}). The draw allocates nothing.
 */
final class LandingOverlay {

    /** The view the overlay draws in. */
    interface Host {
        /** Where page {@code level}'s strip origin stands in the view, into {@code out}; false when it has no page. */
        boolean stripOrigin(int level, @NonNull float[] out);

        /** Pane {@code id}'s laid-out frame on page {@code level}, strip coordinates, into {@code out}; false for none. */
        boolean laidFrame(int level, long id, @NonNull float[] out);

        void invalidate();
    }

    /** Alpha of the landing frame's fill, and of the giving edges and the target's outline. */
    private static final int FILL_ALPHA = 0x40;
    private static final int EDGE_ALPHA = 0x99;

    @NonNull private final android.content.Context mContext;
    @NonNull private final Host mHost;
    @NonNull private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final float[] mOrigin = new float[2];
    @NonNull private final float[] mScratch = new float[4];

    /** Whether a frame shows: false before the first {@link #show} of a carry and after {@link #clear}. */
    private boolean mShown;
    /** How much of the frame shows: it comes with the carry, and fades out where it stood ({@link #leave}). */
    @NonNull private final Fade mSeen;
    private boolean mLeaving;
    private int mLevel;
    /** The landing frame: where it glides from and to (left, top, right, bottom), strip coordinates. */
    @NonNull private final float[] mFrom = new float[4];
    @NonNull private final float[] mTo = new float[4];
    /** A tab join's target outline (its whole tile), or none. */
    private boolean mOutline;
    @NonNull private final float[] mOutlineRect = new float[4];
    /** The panes giving way: their ids, and four numbers each from and to. */
    @NonNull private long[] mIds = new long[0];
    @NonNull private float[] mGiveFrom = new float[0];
    @NonNull private float[] mGiveTo = new float[0];
    /** How many of {@link #mIds} give way at the place shown; the rest glide back and go at the glide's end. */
    private int mGiving;
    /** How far the glide has gone, 0..1; with reduced motion how far the new place has faded in. */
    private float mT = 1f;
    private boolean mFading;
    @Nullable private ValueAnimator mGlide;

    /** The pill flying home after a let-go with nowhere to land, in view coordinates. */
    private boolean mFlying;
    private boolean mFlyFading;
    @NonNull private final float[] mFlyFrom = new float[4];
    @NonNull private final float[] mFlyTo = new float[4];

    LandingOverlay(@NonNull android.content.Context context, @NonNull Host host) {
        mContext = context;
        mHost = host;
        mSeen = new Fade(context, host::invalidate);
    }

    int level() {
        return mLevel;
    }

    /** The page it stands on has the number {@code level} now. */
    void standOn(int level) {
        mLevel = level;
    }

    /**
     * The landing place changed: the frame goes to {@code frame} on page {@code level}, with the
     * target's outline {@code outline} (a tab join) or none, and the panes {@code givingIds} at
     * {@code givingRects} (four numbers each), all strip coordinates. Glides from what is drawn now.
     * Called once per change of place, so its arrays are made here and never in a draw.
     */
    void show(int level, @NonNull float[] frame, @Nullable float[] outline, @NonNull long[] givingIds,
              @NonNull float[] givingRects, boolean reduced) {
        boolean glide = mShown && !reduced;
        boolean fade = reduced;
        // What is left of the carry before gives way to this one.
        mFlying = false;
        mLeaving = false;
        if (reduced) {
            mSeen.set(1f);
        } else if (!mShown) {
            mSeen.set(0f);
            mSeen.to(1f);
        }
        // Where everything stands now, moved onto the new page's strip if the page changed.
        float shiftX = 0f;
        float shiftY = 0f;
        if (glide && level != mLevel) {
            boolean seen = mHost.stripOrigin(mLevel, mOrigin);
            float oldX = mOrigin[0];
            float oldY = mOrigin[1];
            if (seen && mHost.stripOrigin(level, mOrigin)) {
                shiftX = oldX - mOrigin[0];
                shiftY = oldY - mOrigin[1];
            } else {
                // The page it stood on has gone from view, and the frame with it: it comes in where it lands.
                glide = false;
                fade = true;
            }
        }
        if (glide) {
            for (int i = 0; i < 4; i++) mScratch[i] = lerp(mFrom[i], mTo[i], mT) + (i % 2 == 0 ? shiftX : shiftY);
            System.arraycopy(mScratch, 0, mFrom, 0, 4);
        } else {
            System.arraycopy(frame, 0, mFrom, 0, 4);
        }
        System.arraycopy(frame, 0, mTo, 0, 4);
        mOutline = outline != null;
        if (outline != null) System.arraycopy(outline, 0, mOutlineRect, 0, 4);
        // Every pane that gives way now or gave way before: the ones no longer giving glide back to their own frames.
        long[] ids = new long[mIds.length + givingIds.length];
        float[] from = new float[ids.length * 4];
        float[] to = new float[ids.length * 4];
        int n = 0;
        for (int i = 0; i < givingIds.length; i++) {
            ids[n] = givingIds[i];
            System.arraycopy(givingRects, i * 4, to, n * 4, 4);
            int old = indexOf(mIds, givingIds[i]);
            if (glide && old >= 0) {
                for (int k = 0; k < 4; k++) {
                    from[n * 4 + k] = lerp(mGiveFrom[old * 4 + k], mGiveTo[old * 4 + k], mT) + (k % 2 == 0 ? shiftX : shiftY);
                }
            } else if (glide && mHost.laidFrame(level, givingIds[i], mScratch)) {
                System.arraycopy(mScratch, 0, from, n * 4, 4);
            } else {
                System.arraycopy(givingRects, i * 4, from, n * 4, 4);
            }
            n++;
        }
        if (glide && level == mLevel) {
            for (int old = 0; old < mIds.length; old++) {
                if (indexOf(givingIds, mIds[old]) >= 0 || !mHost.laidFrame(level, mIds[old], mScratch)) continue;
                ids[n] = mIds[old];
                for (int k = 0; k < 4; k++) from[n * 4 + k] = lerp(mGiveFrom[old * 4 + k], mGiveTo[old * 4 + k], mT);
                System.arraycopy(mScratch, 0, to, n * 4, 4);
                n++;
            }
        }
        mGiving = givingIds.length;
        mIds = java.util.Arrays.copyOf(ids, n);
        mGiveFrom = java.util.Arrays.copyOf(from, n * 4);
        mGiveTo = java.util.Arrays.copyOf(to, n * 4);
        mLevel = level;
        mShown = true;
        mFading = fade;
        start(durationMs(fade), glide || fade);
    }

    /** The carry ended: its frame fades out where it is drawn now. */
    void leave() {
        if (!mShown) {
            clear();
            return;
        }
        float t = mFading ? 1f : mT;
        for (int i = 0; i < 4; i++) mFrom[i] = mTo[i] = lerp(mFrom[i], mTo[i], t);
        for (int i = 0; i < mGiveTo.length; i++) mGiveFrom[i] = mGiveTo[i] = lerp(mGiveFrom[i], mGiveTo[i], t);
        stop();
        mFading = false;
        mShown = false;
        mLeaving = true;
        mSeen.to(0f);
        mHost.invalidate();
    }

    /** Nothing more is drawn, at once. */
    void clear() {
        stop();
        mLeaving = false;
        mFlying = false;
        mShown = false;
        mOutline = false;
        mGiving = 0;
        dropGlidedBack();
        mHost.invalidate();
    }

    /** The pill flies from {@code from} to the pane's own slot {@code to} (view coordinates) and fades as it lands. */
    void flyHome(@NonNull float[] from, @NonNull float[] to, boolean reduced) {
        if (mShown) leave();
        else if (!mLeaving) clear();
        System.arraycopy(from, 0, mFlyFrom, 0, 4);
        System.arraycopy(to, 0, mFlyTo, 0, 4);
        mFlying = true;
        mFlyFading = reduced;
        start(durationMs(reduced), true);
    }

    /** Whether anything is drawn: a frame of a carry, one fading out, or a pill flying home. */
    boolean drawing() {
        return mShown || mFlying || mLeaving && mSeen.now() > 0f;
    }

    private long durationMs(boolean fade) {
        return StackMotion.durationMs(mContext, fade ? StackMotion.Kind.FADE : StackMotion.Kind.SLIDE);
    }

    private void start(long durationMs, boolean animate) {
        stop();
        if (!animate) {
            mT = 1f;
            mHost.invalidate();
            return;
        }
        mT = 0f;
        ValueAnimator glide = ValueAnimator.ofFloat(0f, 1f);
        glide.setDuration(durationMs);
        glide.setInterpolator(new PathInterpolator(StackMotion.EASE[0], StackMotion.EASE[1], StackMotion.EASE[2],
            StackMotion.EASE[3]));
        glide.addUpdateListener(a -> {
            mT = (float) a.getAnimatedValue();
            mHost.invalidate();
        });
        glide.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (mGlide != animation) return;
                mGlide = null;
                mT = 1f;
                if (mFlying) mFlying = false;
                dropGlidedBack();
                mHost.invalidate();
            }
        });
        mGlide = glide;
        glide.start();
    }

    /** The panes that glided back to their own frames are drawn no more. */
    private void dropGlidedBack() {
        if (mGiving >= mIds.length) return;
        mIds = java.util.Arrays.copyOf(mIds, mGiving);
        mGiveFrom = java.util.Arrays.copyOf(mGiveFrom, mGiving * 4);
        mGiveTo = java.util.Arrays.copyOf(mGiveTo, mGiving * 4);
    }

    private void stop() {
        ValueAnimator glide = mGlide;
        mGlide = null;
        if (glide != null) glide.cancel();
        mT = 1f;
    }

    /**
     * Draws the frame, the giving edges and a tab join's outline in {@code accent}, corners from
     * the panes' look ({@code cornerDp}), edges {@code stroke} px wide.
     */
    void draw(@NonNull Canvas canvas, int accent, int cornerDp, float density, float stroke) {
        mPaint.setStrokeWidth(stroke);
        if (mShown || mLeaving) drawFrame(canvas, accent, cornerDp, density);
        if (mFlying) drawFlight(canvas, accent, cornerDp, density);
    }

    private void drawFrame(@NonNull Canvas canvas, int accent, int cornerDp, float density) {
        if (mSeen.now() <= 0f || !mHost.stripOrigin(mLevel, mOrigin)) return;
        float ox = mOrigin[0];
        float oy = mOrigin[1];
        float t = mFading ? 1f : mT;
        float alpha = (mFading ? mT : 1f) * mSeen.now();
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setColor(withAlpha(accent, Math.round(EDGE_ALPHA * alpha)));
        for (int i = 0; i < mIds.length; i++) {
            int k = i * 4;
            rect(canvas, ox + lerp(mGiveFrom[k], mGiveTo[k], t), oy + lerp(mGiveFrom[k + 1], mGiveTo[k + 1], t),
                ox + lerp(mGiveFrom[k + 2], mGiveTo[k + 2], t), oy + lerp(mGiveFrom[k + 3], mGiveTo[k + 3], t),
                cornerDp, density);
        }
        if (mOutline) {
            rect(canvas, ox + mOutlineRect[0], oy + mOutlineRect[1], ox + mOutlineRect[2], oy + mOutlineRect[3],
                cornerDp, density);
        }
        float l = ox + lerp(mFrom[0], mTo[0], t);
        float tp = oy + lerp(mFrom[1], mTo[1], t);
        float r = ox + lerp(mFrom[2], mTo[2], t);
        float b = oy + lerp(mFrom[3], mTo[3], t);
        mPaint.setStyle(Paint.Style.FILL);
        mPaint.setColor(withAlpha(accent, Math.round(FILL_ALPHA * alpha)));
        rect(canvas, l, tp, r, b, cornerDp, density);
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setColor(withAlpha(accent, Math.round(0xFF * alpha)));
        rect(canvas, l, tp, r, b, cornerDp, density);
    }

    private void drawFlight(@NonNull Canvas canvas, int accent, int cornerDp, float density) {
        float t = mFlyFading ? 1f : mT;
        // It lands as the pane comes back: the pill fades out on the way.
        float alpha = 1f - mT;
        float l = lerp(mFlyFrom[0], mFlyTo[0], t);
        float tp = lerp(mFlyFrom[1], mFlyTo[1], t);
        float r = lerp(mFlyFrom[2], mFlyTo[2], t);
        float b = lerp(mFlyFrom[3], mFlyTo[3], t);
        mPaint.setStyle(Paint.Style.FILL);
        mPaint.setColor(withAlpha(accent, Math.round(FILL_ALPHA * alpha)));
        rect(canvas, l, tp, r, b, cornerDp, density);
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setColor(withAlpha(accent, Math.round(0xFF * alpha)));
        rect(canvas, l, tp, r, b, cornerDp, density);
    }

    private void rect(@NonNull Canvas canvas, float l, float t, float r, float b, int cornerDp, float density) {
        float radius = PaneLook.cornerPx(cornerDp, density, Math.round(r - l), Math.round(b - t));
        canvas.drawRoundRect(l, t, r, b, radius, radius, mPaint);
    }

    private static int withAlpha(int colour, int alpha) {
        return androidx.core.graphics.ColorUtils.setAlphaComponent(colour, Math.max(0, Math.min(0xFF, alpha)));
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static int indexOf(@NonNull long[] ids, long id) {
        for (int i = 0; i < ids.length; i++) if (ids[i] == id) return i;
        return -1;
    }
}
