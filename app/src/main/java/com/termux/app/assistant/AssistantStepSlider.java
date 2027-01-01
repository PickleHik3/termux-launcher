package com.termux.app.assistant;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.SeekBar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.function.IntConsumer;

/** A slider with a few steps that have names, as a card of the page has it: a thin line, full as far as its white knob. */
@SuppressLint({"ViewConstructor", "AppCompatCustomView"})
final class AssistantStepSlider extends SeekBar {
    private static final float KNOB_DP = 22f, LINE_DP = 4f, SIDE_DP = 20f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int full, track;
    private final String[] steps;
    private final float knob, line;
    /** Told at each step it passes, and once the user has settled on one: at once with a key, else as the finger is off it. */
    @Nullable private IntConsumer onStep, onChosen;
    private boolean held;
    private int from;

    AssistantStepSlider(@NonNull Context context, @NonNull AssistantUi.Palette p, @NonNull String name, @NonNull String[] steps) {
        super(context);
        this.steps = steps;
        full = p.primary;
        track = p.fillStrong();
        knob = AssistantUi.dp(context, KNOB_DP) / 2f;
        line = AssistantUi.dp(context, LINE_DP);
        // The knob's middle goes from one end of the line to the other.
        int side = Math.round(AssistantUi.dp(context, SIDE_DP) + knob);
        setPadding(side, 0, side, 0);
        setMax(steps.length - 1);
        setThumb(null);
        setProgressDrawable(null);
        setBackground(null);
        setProgressTintList(ColorStateList.valueOf(full));
        setContentDescription(name);
        setOnSeekBarChangeListener(new OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int step, boolean byUser) {
                say();
                if (!byUser) return;
                performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                if (onStep != null) onStep.accept(step);
                if (!held && onChosen != null) onChosen.accept(step);
            }

            @Override public void onStartTrackingTouch(SeekBar bar) {
                held = true;
                from = getProgress();
            }

            @Override public void onStopTrackingTouch(SeekBar bar) {
                held = false;
                if (getProgress() != from && onChosen != null) onChosen.accept(getProgress());
            }
        });
        say();
    }

    void setOnStep(@NonNull IntConsumer onStep) {
        this.onStep = onStep;
    }

    void setOnChosen(@NonNull IntConsumer onChosen) {
        this.onChosen = onChosen;
    }

    /** False while a finger has it: it stays where that holds it. */
    boolean setStep(int step) {
        if (held) return false;
        setProgress(step);
        say();
        return true;
    }

    @androidx.annotation.VisibleForTesting
    String stepForTest(int at) {
        return steps[at];
    }

    private void say() {
        if (android.os.Build.VERSION.SDK_INT >= 30) setStateDescription(steps[getProgress()]);
        invalidate();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(@NonNull AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (android.os.Build.VERSION.SDK_INT < 30) info.setText(steps[getProgress()]);
    }

    @Override
    protected synchronized void onDraw(@NonNull Canvas canvas) {
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        float from = getPaddingLeft(), to = getWidth() - getPaddingRight(), y = getHeight() / 2f, r = line / 2f;
        float part = (float) getProgress() / Math.max(1, getMax()), x = rtl ? to - (to - from) * part : from + (to - from) * part;
        // The line itself starts at the knob's outer edge.
        paint.setColor(track);
        canvas.drawRoundRect(from - knob, y - r, to + knob, y + r, r, r, paint);
        paint.setColor(full);
        canvas.drawRoundRect(rtl ? x : from - knob, y - r, rtl ? to + knob : x, y + r, r, r, paint);
        paint.setColor(0xFFFFFFFF);
        paint.setShadowLayer(line, 0f, line / 4f, 0x59000000);
        canvas.drawCircle(x, y, knob, paint);
        paint.clearShadowLayer();
    }
}
