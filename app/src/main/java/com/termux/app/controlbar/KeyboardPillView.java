package com.termux.app.controlbar;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;

/**
 * The keyboard pill (spec "The tiling wall", The keyboard): a thin pill in the gap between the
 * Workspace bar and what it stands on, the launcher keyboard's top border while it is up and the
 * bottom of the screen while it is down, so it is always within reach. A swipe up on it shows the
 * keyboard, a swipe down hides it ({@link KeyboardPill#release}). Where the keyboard can follow
 * the finger (#490) a drag moves keyboard, dock and windows with it ({@link Listener#onDragBegin})
 * and the release settles them. It rides with the bar's bottom; nothing draws per frame.
 */
final class KeyboardPillView extends View {

    /** What a swipe on the pill asks. */
    interface Listener {
        void onSwiped(@NonNull KeyboardPill.Swipe swipe);

        /**
         * A drag began, going up ({@code opening}) or down: the keyboard's height in px the finger
         * moves it over, or 0 where it cannot follow, and the release is then a swipe.
         */
        default int onDragBegin(boolean opening) { return 0; }

        /** The finger stands {@code dyPx} below where it went down (negative above). */
        default void onDrag(float dyPx) { }

        /** The finger let go {@code dyPx} from where it went down, at {@code vyPxPerSec}. */
        default void onDragEnd(float dyPx, float vyPxPerSec) { }
    }

    /** The pill, as the window pill's at rest, in dp. */
    static final float PILL_WIDTH_DP = 44f;
    static final float PILL_HEIGHT_DP = 5f;
    /** The touch band, in dp: centred on the pill, a little into the bar and the keyboard. */
    static final float TOUCH_WIDTH_DP = 120f;
    static final float TOUCH_HEIGHT_DP = 24f;

    @NonNull private final Listener mListener;
    @NonNull private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float mDensity;
    private float mDownY;
    private boolean mTracking;
    /** Whether this touch asked to drag the keyboard yet, and whether it is dragging it. */
    private boolean mDragAsked;
    private boolean mDragging;
    private final float mTouchSlop;
    @Nullable private VelocityTracker mVelocity;

    KeyboardPillView(@NonNull Context context, @NonNull Listener listener) {
        super(context);
        mListener = listener;
        mDensity = context.getResources().getDisplayMetrics().density;
        mTouchSlop = android.view.ViewConfiguration.get(context).getScaledTouchSlop();
        setContentDescription(context.getString(R.string.control_bar_keyboard_pill));
        setVisibility(GONE);
    }

    /** The pill's colour: the scheme's ink, quiet. */
    void setInk(int ink) {
        int colour = (ink & 0x00FFFFFF) | 0x99000000;
        if (mPaint.getColor() == colour) return;
        mPaint.setColor(colour);
        invalidate();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        float w = PILL_WIDTH_DP * mDensity;
        float h = PILL_HEIGHT_DP * mDensity;
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        canvas.drawRoundRect(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f, h / 2f, h / 2f, mPaint);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(@NonNull MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownY = ev.getRawY();
                mTracking = true;
                mDragAsked = false;
                mDragging = false;
                if (mVelocity == null) mVelocity = VelocityTracker.obtain();
                else mVelocity.clear();
                mVelocity.addMovement(ev);
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (!mTracking) return true;
                if (mVelocity != null) mVelocity.addMovement(ev);
                float dy = ev.getRawY() - mDownY;
                if (!mDragAsked && Math.abs(dy) > mTouchSlop) {
                    mDragAsked = true;
                    mDragging = mListener.onDragBegin(dy < 0f) > 0;
                }
                if (mDragging) mListener.onDrag(dy);
                return true;
            }
            case MotionEvent.ACTION_UP: {
                if (!mTracking) return true;
                mTracking = false;
                float vy = 0f;
                if (mVelocity != null) {
                    mVelocity.addMovement(ev);
                    mVelocity.computeCurrentVelocity(1000);
                    vy = mVelocity.getYVelocity();
                }
                if (mDragging) {
                    mDragging = false;
                    mListener.onDragEnd(ev.getRawY() - mDownY, vy);
                    return true;
                }
                KeyboardPill.Swipe swipe = KeyboardPill.release(ev.getRawY() - mDownY, vy, mDensity);
                if (swipe != KeyboardPill.Swipe.NONE) mListener.onSwiped(swipe);
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                mTracking = false;
                // A drag taken away settles from where the finger left it.
                if (mDragging) {
                    mDragging = false;
                    mListener.onDragEnd(ev.getRawY() - mDownY, 0f);
                }
                return true;
            default:
                return true;
        }
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(@NonNull android.view.accessibility.AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        // A screen reader shows or hides the keyboard as the swipes do.
        info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
            R.id.keyboard_pill_action_show, getContext().getString(R.string.control_bar_keyboard_pill_show)));
        info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
            R.id.keyboard_pill_action_hide, getContext().getString(R.string.control_bar_keyboard_pill_hide)));
    }

    @Override
    public boolean performAccessibilityAction(int action, @Nullable android.os.Bundle arguments) {
        if (action == R.id.keyboard_pill_action_show) {
            mListener.onSwiped(KeyboardPill.Swipe.UP);
            return true;
        }
        if (action == R.id.keyboard_pill_action_hide) {
            mListener.onSwiped(KeyboardPill.Swipe.DOWN);
            return true;
        }
        return super.performAccessibilityAction(action, arguments);
    }

    @Override
    protected void onDetachedFromWindow() {
        if (mVelocity != null) {
            mVelocity.recycle();
            mVelocity = null;
        }
        super.onDetachedFromWindow();
    }
}
