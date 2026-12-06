package com.termux.app.controlbar;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.text.TextPaint;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import com.termux.app.statusbar.TopPaneFeed;

/**
 * The Media tab's seek bar: a thin track between the elapsed time and the time left, both in tabular
 * figures. A drag moves the point and lets go to seek ({@link TopPaneFeed#seekTo}). While {@link
 * #setTicking ticking} (shown and playing) it repaints once a second; otherwise never on its own.
 */
final class MediaSeekView extends View {

    private static final float TIME_SP = 11f;
    private static final float TRACK_DP = 3f;
    private static final float KNOB_DP = 4f;
    private static final float KNOB_HELD_DP = 7f;
    private static final float TIME_GAP_DP = 10f;
    private static final long TICK_MS = 1000L;
    /** How dim the track's unplayed part is against the ink. */
    private static final int TRACK_ALPHA = 0x38;

    private final TextPaint mText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final float mDensity;
    private final int mInk;

    private long mPositionMs;
    private long mUpdatedAtMs;
    private long mReportedMs = -1L;
    private long mReportedAtMs = -1L;
    private boolean mPlaying;
    private long mDurationMs;
    /** The width each time is given: the widest the length can be written, so the track holds still. */
    private float mTimeWidth;
    private boolean mTicking;
    private boolean mDragging;
    private float mDragFraction;
    /** The times last written and the second they were written for, so a repaint allocates nothing new. */
    private long mShownSecond = -1L;
    private long mShownDuration = -1L;
    @NonNull private String mElapsed = "";
    @NonNull private String mLeft = "";

    private final Runnable mTick = new Runnable() {
        @Override public void run() {
            invalidate();
            if (mTicking) postDelayed(this, TICK_MS);
        }
    };

    MediaSeekView(@NonNull Context context, int ink, int dim) {
        super(context);
        mDensity = context.getResources().getDisplayMetrics().density;
        mInk = ink;
        mText.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, TIME_SP,
            context.getResources().getDisplayMetrics()));
        mText.setFontFeatureSettings("tnum");
        mText.setColor(dim);
    }

    /** What is playing: where it stood when, whether it plays and how long it is. */
    void setPlayback(long positionMs, long updatedAtElapsedMs, boolean playing, long durationMs) {
        // Compared with what was last reported, not what is shown, so a report that has not moved
        // since a seek does not pull the point back before the player answers.
        if (mReportedMs == positionMs && mReportedAtMs == updatedAtElapsedMs && mPlaying == playing
            && mDurationMs == durationMs) return;
        mReportedMs = positionMs;
        mReportedAtMs = updatedAtElapsedMs;
        mPositionMs = positionMs;
        mUpdatedAtMs = updatedAtElapsedMs;
        mPlaying = playing;
        if (mDurationMs != durationMs) {
            mDurationMs = durationMs;
            mTimeWidth = durationMs > 0L ? mText.measureText(MediaSeek.remaining(0L, durationMs)) : 0f;
        }
        invalidate();
    }

    /** Whether the times move on by themselves: the tab is shown and something plays. */
    void setTicking(boolean ticking) {
        if (mTicking == ticking) return;
        mTicking = ticking;
        removeCallbacks(mTick);
        if (ticking && isAttachedToWindow()) postDelayed(mTick, TICK_MS);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (mTicking) postDelayed(mTick, TICK_MS);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(mTick);
        mDragging = false;
        super.onDetachedFromWindow();
    }

    private long now() {
        return MediaSeek.positionAt(mPositionMs, mUpdatedAtMs, mPlaying, mDurationMs,
            SystemClock.elapsedRealtime());
    }

    private float trackLeft() {
        return getPaddingLeft() + mTimeWidth + (mTimeWidth > 0f ? TIME_GAP_DP * mDensity : 0f);
    }

    private float trackRight() {
        return getWidth() - getPaddingRight() - mTimeWidth - (mTimeWidth > 0f ? TIME_GAP_DP * mDensity : 0f);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (getWidth() <= 0 || getHeight() <= 0) return;
        long at = mDragging ? MediaSeek.timeAt(mDragFraction, mDurationMs) : now();
        long second = at / 1000L;
        if (second != mShownSecond || mDurationMs != mShownDuration) {
            mShownSecond = second;
            mShownDuration = mDurationMs;
            mElapsed = MediaSeek.clock(at);
            mLeft = mDurationMs > 0L ? MediaSeek.remaining(at, mDurationMs) : "";
        }
        float cy = getHeight() / 2f;
        float baseline = cy - (mText.ascent() + mText.descent()) / 2f;
        mText.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(mElapsed, getPaddingLeft(), baseline, mText);
        if (mDurationMs <= 0L) return;
        mText.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(mLeft, getWidth() - getPaddingRight(), baseline, mText);

        float left = trackLeft();
        float right = trackRight();
        if (right <= left) return;
        float track = TRACK_DP * mDensity;
        float fraction = mDragging ? mDragFraction : MediaSeek.fractionOf(at, mDurationMs);
        float end = left + (right - left) * fraction;
        mFill.setColor(ColorUtils.setAlphaComponent(mInk, TRACK_ALPHA));
        mRect.set(left, cy - track / 2f, right, cy + track / 2f);
        canvas.drawRoundRect(mRect, track / 2f, track / 2f, mFill);
        mFill.setColor(mInk);
        mRect.set(left, cy - track / 2f, end, cy + track / 2f);
        if (end > left) canvas.drawRoundRect(mRect, track / 2f, track / 2f, mFill);
        canvas.drawCircle(end, cy, (mDragging ? KNOB_HELD_DP : KNOB_DP) * mDensity, mFill);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (mDurationMs <= 0L) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDragging = true;
                // The popover scrolls: a drag along the track is the track's.
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                mDragFraction = MediaSeek.fractionAt(event.getX(), trackLeft(), trackRight());
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!mDragging) return false;
                mDragFraction = MediaSeek.fractionAt(event.getX(), trackLeft(), trackRight());
                invalidate();
                return true;
            case MotionEvent.ACTION_UP: {
                if (!mDragging) return false;
                mDragging = false;
                long target = MediaSeek.timeAt(
                    MediaSeek.fractionAt(event.getX(), trackLeft(), trackRight()), mDurationMs);
                // Shown where it was let go until the player reports where it went.
                if (TopPaneFeed.seekTo(target)) {
                    mPositionMs = target;
                    mUpdatedAtMs = SystemClock.elapsedRealtime();
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                mDragging = false;
                invalidate();
                return true;
            default:
                return mDragging;
        }
    }
}
