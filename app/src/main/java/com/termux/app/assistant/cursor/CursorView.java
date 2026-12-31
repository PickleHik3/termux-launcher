package com.termux.app.assistant.cursor;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.View;

import androidx.annotation.NonNull;

import com.termux.app.AnimationSpeed;
import com.termux.app.ReducedMotion;
import com.termux.app.controlbar.DockAssistant;
import com.termux.app.controlbar.DockAssistantSign;

/** The Assistant's cursor as a view of its own: only it is drawn again while it turns. */
public final class CursorView extends View {

    private final CursorSign sign = new CursorSign();
    private final int size;
    @NonNull private DockAssistant.State state = DockAssistant.State.REST;
    private final Runnable next = this::invalidate;

    public CursorView(@NonNull Context context, float sizeDp) {
        super(context);
        size = Math.round(sizeDp * context.getResources().getDisplayMetrics().density);
        // What stands beside it says the state in words.
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void show(@NonNull DockAssistant.State state, int colour) {
        this.state = state;
        sign.show(state, colour, SystemClock.uptimeMillis(), isMotionOff(getContext()));
        invalidate();
    }

    @NonNull
    public DockAssistant.State state() {
        return state;
    }

    /** Whether the user, or Android, wants nothing to move by itself. */
    public static boolean isMotionOff(@NonNull Context context) {
        return ReducedMotion.isEnabled(context) || !ValueAnimator.areAnimatorsEnabled() || AnimationSpeed.isOff(context);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(resolveSize(size, widthSpec), resolveSize(size, heightSpec));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        long now = SystemClock.uptimeMillis();
        sign.draw(canvas, getWidth() / 2f, getHeight() / 2f, Math.min(getWidth(), getHeight()), now);
        removeCallbacks(next);
        long wait = sign.waitAt(now);
        if (wait == DockAssistantSign.STILL) return;
        if (wait <= 0L) postInvalidateOnAnimation();
        else postDelayed(next, wait);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(next);
        super.onDetachedFromWindow();
    }
}
