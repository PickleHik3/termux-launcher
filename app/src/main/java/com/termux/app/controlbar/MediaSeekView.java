package com.termux.app.controlbar;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.TextPaint;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.SeekBar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.graphics.ColorUtils;

import com.termux.R;
import com.termux.app.statusbar.TopPaneFeed;
import com.termux.app.statusbar.TopPaneMediaState;

/**
 * The Media tab's seek bar: a thin track between the elapsed time and the time left, both in tabular
 * figures. Where the session takes a seek, a drag moves the point and lets go to seek ({@link
 * TopPaneFeed#seekTo}), the D-pad and accessibility step it, and a drag begun on one track is dropped
 * if another takes its place; otherwise the bar only shows. While {@link #setTicking ticking} (shown
 * and playing) and its window is visible it repaints once a {@link MediaSeek#tickMs tick}, slower in
 * lazy mode; otherwise never on its own.
 */
final class MediaSeekView extends View {

    private static final float TIME_SP = 11f;
    private static final float TRACK_DP = 3f;
    private static final float KNOB_DP = 4f;
    private static final float KNOB_HELD_DP = 7f;
    private static final float TIME_GAP_DP = 10f;
    /** How dim the track's unplayed part is against the ink. */
    private static final int TRACK_ALPHA = 0x38;

    private final TextPaint mText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final float mDensity;
    private final int mInk;

    /** What is playing as last reported; null before the first. */
    @Nullable private TopPaneMediaState mState;
    /** Where playback stands for the times: the report, or where a seek was let go until the next report. */
    private long mPositionMs;
    private boolean mPositionKnown;
    private float mSpeed;
    private long mUpdatedAtMs;
    /** The width each time is given: the widest the length can be written, so the track holds still. */
    private float mTimeWidth;
    private boolean mTicking;
    private boolean mLazy;
    /** The window's visibility as last told, so the ticker stops while the launcher is hidden. */
    private boolean mWindowVisible = true;
    private boolean mTickPosted;
    /** The track a drag began on; null with no drag. */
    @Nullable private TopPaneMediaState mDragOn;
    private float mDragFraction;
    /** The finger the drag follows: the first down; a second finger never takes it over. */
    private int mDragPointer = -1;
    /** The times last written and the second they were written for, so a repaint allocates nothing new. */
    private long mShownSecond = -1L;
    private long mShownDuration = -1L;
    @NonNull private String mElapsed = "";
    @NonNull private String mLeft = "";

    private final Runnable mTick = new Runnable() {
        @Override public void run() {
            mTickPosted = false;
            redraw();
            syncTick();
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
        setContentDescription(context.getString(R.string.status_popover_media_position));
    }

    /**
     * What is playing: where it stood when, how fast it moves, how long it is and whether it seeks.
     * Only that is kept (the state without its artwork), so the bar never holds the bitmap.
     */
    void setPlayback(@NonNull TopPaneMediaState incoming) {
        TopPaneMediaState was = mState;
        TopPaneMediaState state = incoming;
        // A drag begun on another track (or session) is dropped: it must not seek this one.
        if (mDragOn != null && !mDragOn.sameTrackAs(state)) {
            mDragOn = null;
            redraw();
        }
        // Compared with what was last reported, not what is shown, so a report that has not moved
        // since a seek does not pull the point back before the player answers.
        if (was != null && was.positionMs == state.positionMs
            && was.positionUpdatedAtElapsedMs == state.positionUpdatedAtElapsedMs
            && was.playing == state.playing && was.durationMs == state.durationMs
            && was.speed == state.speed && was.waiting == state.waiting && was.positionKnown == state.positionKnown
            && was.canSeek == state.canSeek && was.sameTrackAs(state)) {
            return;
        }
        mState = state.withoutArt();
        mPositionMs = state.positionMs;
        mPositionKnown = state.positionKnown;
        mSpeed = state.speed;
        mUpdatedAtMs = state.positionUpdatedAtElapsedMs;
        if (was == null || was.durationMs != state.durationMs) {
            mTimeWidth = state.durationMs > 0L
                ? mText.measureText(MediaSeek.remaining(0L, state.durationMs)) : 0f;
        }
        boolean seekable = seekable();
        if (isFocusable() != seekable) setFocusable(seekable);
        if (!seekable) mDragOn = null;
        redraw();
        syncTick();
    }

    /** Lets go of the playback and any drag; the bar shows nothing until it is given one again. */
    void clear() {
        mState = null;
        mDragOn = null;
        mShownSecond = -1L;
        mShownDuration = -1L;
        setTicking(false);
    }

    @VisibleForTesting
    boolean holdsPlayback() {
        return mState != null;
    }

    /** Whether the times move on by themselves: the tab is shown and something plays. */
    void setTicking(boolean ticking) {
        if (mTicking == ticking) return;
        mTicking = ticking;
        prepareLabels();
        syncTick();
    }

    /** Whether lazy mode stretches the tick. */
    void setLazy(boolean lazy) {
        if (mLazy == lazy) return;
        mLazy = lazy;
        if (mTickPosted) {
            removeCallbacks(mTick);
            mTickPosted = false;
        }
        syncTick();
    }

    @VisibleForTesting
    boolean isTickPosted() {
        return mTickPosted;
    }

    @VisibleForTesting
    long tickMs() {
        return MediaSeek.tickMs(mLazy);
    }

    /** Posts the next tick exactly while ticking, attached and in a visible window. */
    private void syncTick() {
        // A frozen position (paused, buffering) or an unknown one (a livestream) has nothing to repaint.
        boolean want = mTicking && mWindowVisible && isAttachedToWindow() && mSpeed > 0f
            && mPositionKnown;
        if (want && !mTickPosted) {
            mTickPosted = true;
            postDelayed(mTick, MediaSeek.tickMs(mLazy));
        } else if (!want && mTickPosted) {
            mTickPosted = false;
            removeCallbacks(mTick);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mWindowVisible = getWindowVisibility() == VISIBLE;
        prepareLabels();
        syncTick();
    }

    @Override
    protected void onDetachedFromWindow() {
        mTickPosted = false;
        removeCallbacks(mTick);
        mDragOn = null;
        super.onDetachedFromWindow();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        mWindowVisible = visibility == VISIBLE;
        syncTick();
    }

    private boolean seekable() {
        TopPaneMediaState state = mState;
        return state != null && state.canSeek && state.durationMs > 0L;
    }

    private long durationMs() {
        TopPaneMediaState state = mState;
        return state == null ? 0L : state.durationMs;
    }

    /** Where playback stands: {@link MediaSeek#UNKNOWN} when the session reported no position. */
    private long now() {
        TopPaneMediaState state = mState;
        if (state == null) return 0L;
        return MediaSeek.positionAt(mPositionMs, mPositionKnown, mUpdatedAtMs, mSpeed, state.durationMs,
            SystemClock.elapsedRealtime());
    }

    /** {@link #now} for stepping from: an unknown position steps from the start. */
    private long nowOrStart() {
        return Math.max(0L, now());
    }

    /** Prepares the clocks for what is shown now, then asks for a repaint. */
    private void redraw() {
        prepareLabels();
        invalidate();
    }

    /**
     * Writes the two clocks when the shown second or the length changes; {@link #onDraw} only paints
     * them, so a repaint formats nothing.
     */
    private void prepareLabels() {
        if (mState == null) return;
        long duration = durationMs();
        long at = mDragOn != null ? MediaSeek.timeAt(mDragFraction, duration) : now();
        long second = at < 0L ? Long.MIN_VALUE : at / 1000L;
        if (second == mShownSecond && duration == mShownDuration) return;
        mShownSecond = second;
        mShownDuration = duration;
        mElapsed = at < 0L ? "--:--" : MediaSeek.clock(at);
        mLeft = duration > 0L && at >= 0L ? MediaSeek.remaining(at, duration) : "";
    }

    @VisibleForTesting
    @NonNull
    String elapsedLabel() {
        return mElapsed;
    }

    private float cy() {
        return getHeight() / 2f;
    }

    /** Whether a touch is on the drawn track (a little slop around it), not on a time or a collapsed track. */
    private boolean onTrack(float x, float y) {
        return MediaSeek.onTrack(x, y, trackLeft(), trackRight(), cy(),
            MediaSeek.TRACK_SLOP_X_DP * mDensity, MediaSeek.TRACK_SLOP_Y_DP * mDensity);
    }

    private float trackLeft() {
        return getPaddingLeft() + mTimeWidth + (mTimeWidth > 0f ? TIME_GAP_DP * mDensity : 0f);
    }

    private float trackRight() {
        return getWidth() - getPaddingRight() - mTimeWidth - (mTimeWidth > 0f ? TIME_GAP_DP * mDensity : 0f);
    }

    /** Sends a seek to {@code targetMs}; where the session takes it, shows it there until the next report. */
    private boolean commit(long targetMs, @Nullable TopPaneMediaState on) {
        if (!seekable() || on == null) return false;
        if (!TopPaneFeed.seekTo(on, targetMs)) return false;
        mPositionMs = targetMs;
        mPositionKnown = true;
        mUpdatedAtMs = SystemClock.elapsedRealtime();
        redraw();
        return true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (getWidth() <= 0 || getHeight() <= 0 || mState == null) return;
        long duration = durationMs();
        boolean dragging = mDragOn != null;
        long at = dragging ? MediaSeek.timeAt(mDragFraction, duration) : now();
        float cy = cy();
        float baseline = cy - (mText.ascent() + mText.descent()) / 2f;
        mText.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(mElapsed, getPaddingLeft(), baseline, mText);
        if (duration <= 0L) return;
        mText.setTextAlign(Paint.Align.RIGHT);
        if (!mLeft.isEmpty()) canvas.drawText(mLeft, getWidth() - getPaddingRight(), baseline, mText);

        float left = trackLeft();
        float right = trackRight();
        if (right <= left) return;
        float track = TRACK_DP * mDensity;
        float fraction = dragging ? mDragFraction : MediaSeek.fractionOf(at, duration);
        float end = left + (right - left) * fraction;
        mFill.setColor(ColorUtils.setAlphaComponent(mInk, TRACK_ALPHA));
        mRect.set(left, cy - track / 2f, right, cy + track / 2f);
        canvas.drawRoundRect(mRect, track / 2f, track / 2f, mFill);
        mFill.setColor(mInk);
        mRect.set(left, cy - track / 2f, end, cy + track / 2f);
        if (end > left) canvas.drawRoundRect(mRect, track / 2f, track / 2f, mFill);
        // The knob says the point can be moved: only where the session takes a seek.
        if (seekable()) canvas.drawCircle(end, cy, (dragging ? KNOB_HELD_DP : KNOB_DP) * mDensity, mFill);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!seekable()) {
            mDragOn = null;
            return false;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                // Only a touch on the drawn track is the bar's: not the times, not a collapsed track.
                if (!onTrack(event.getX(), event.getY())) {
                    mDragOn = null;
                    return false;
                }
                mDragOn = mState;
                mDragPointer = event.getPointerId(0);
                // The popover scrolls: a drag along the track is the track's.
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                mDragFraction = MediaSeek.fractionAt(event.getX(), trackLeft(), trackRight());
                redraw();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (mDragOn == null) return false;
                int move = event.findPointerIndex(mDragPointer);
                if (move < 0) return true;
                mDragFraction = MediaSeek.fractionAt(event.getX(move), trackLeft(), trackRight());
                redraw();
                return true;
            case MotionEvent.ACTION_POINTER_UP:
                // The drag's own finger leaving ends it unsent; another finger leaving changes nothing.
                if (mDragOn != null && event.getPointerId(event.getActionIndex()) == mDragPointer) {
                    mDragOn = null;
                    redraw();
                }
                return true;
            case MotionEvent.ACTION_UP: {
                TopPaneMediaState on = mDragOn;
                mDragOn = null;
                redraw();
                // Only the track the drag began on is sought; a replaced one was dropped above.
                int up = event.findPointerIndex(mDragPointer);
                if (on == null || up < 0 || !on.sameTrackAs(mState)) return on != null;
                commit(MediaSeek.timeAt(
                    MediaSeek.fractionAt(event.getX(up), trackLeft(), trackRight()), durationMs()), on);
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                mDragOn = null;
                redraw();
                return true;
            default:
                return mDragOn != null;
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (seekable() && (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            long step = MediaSeek.stepMs(durationMs());
            commit(MediaSeek.stepped(nowOrStart(), keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ? step : -step,
                durationMs()), mState);
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(@NonNull AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        long duration = durationMs();
        if (duration <= 0L) return;
        info.setClassName(SeekBar.class.getName());
        // The range in seconds, so a reader speaks how far along playback is.
        info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_FLOAT,
            0f, duration / 1000f, nowOrStart() / 1000f));
        if (!seekable()) return;
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
    }

    @Override
    public boolean performAccessibilityAction(int action, @Nullable Bundle arguments) {
        if (seekable()) {
            long duration = durationMs();
            long step = MediaSeek.stepMs(duration);
            if (action == AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId()) {
                if (arguments == null
                    || !arguments.containsKey(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE)) return false;
                float seconds = arguments.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE);
                return commit(MediaSeek.stepped(0L, Math.round(seconds * 1000.0), duration), mState);
            }
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) {
                return commit(MediaSeek.stepped(nowOrStart(), step, duration), mState);
            }
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
                return commit(MediaSeek.stepped(nowOrStart(), -step, duration), mState);
            }
        }
        return super.performAccessibilityAction(action, arguments);
    }
}
