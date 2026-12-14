package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.termux.app.install.InstallUi;
import com.termux.app.material.M3;

/**
 * The benchmark's screens in the install screen's look: the step line with its chips, the bar,
 * three meters, one content slot and two buttons in reach of the thumb. The screen fills the
 * slot and says what each part shows; every setter compares before it touches a view, so a
 * screen can bind on every state change.
 *
 * <p>The header and the buttons sit 16dp in from the sides; the content slot runs edge to edge,
 * so a list of {@link TaiBenchViews#card} cards keeps its own margins.
 */
final class TaiBenchFrame {
    /** Below this height the meters give way to the content, as on the install screen. */
    private static final int SHORT_SCREEN_DP = 520;

    @NonNull final LinearLayout root;
    @NonNull final LinearLayout stepRow;
    @NonNull final TextView step;
    @NonNull final TextView count;
    @NonNull final TextView percent;
    /** After the chips: the Home's Text and Voice. Empty unless a screen adds to it. */
    @NonNull final LinearLayout stepEnd;
    @NonNull final LinearProgressIndicator bar;
    @NonNull final LinearLayout meterRow;
    @NonNull final InstallUi.MeterCard[] meters;
    @NonNull final FrameLayout content;
    @NonNull final MaterialButton left;
    @NonNull final MaterialButton right;
    private boolean barRunning;

    /** {@code meterNames} null or empty: no meters. */
    TaiBenchFrame(@NonNull Context context, @Nullable String[] meterNames) {
        int side = TaiBenchViews.dp(context, 16);
        root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, TaiBenchViews.dp(context, 4), 0, side);

        stepRow = new LinearLayout(context);
        stepRow.setOrientation(LinearLayout.HORIZONTAL);
        stepRow.setGravity(Gravity.CENTER_VERTICAL);
        step = new TextView(context);
        step.setTextAppearance(M3.textAppearanceRes(context, com.google.android.material.R.attr.textAppearanceTitleMedium));
        step.setTextColor(M3.primary(context));
        step.setSingleLine(true);
        step.setEllipsize(android.text.TextUtils.TruncateAt.END);
        stepRow.addView(step, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        count = InstallUi.chip(context);
        percent = InstallUi.chip(context);
        count.setVisibility(View.GONE);
        percent.setVisibility(View.GONE);
        stepRow.addView(count, chipParams(context));
        stepRow.addView(percent, chipParams(context));
        stepEnd = new LinearLayout(context);
        stepEnd.setOrientation(LinearLayout.HORIZONTAL);
        stepEnd.setGravity(Gravity.CENTER_VERTICAL);
        stepRow.addView(stepEnd, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(stepRow, sides(context, 0));

        bar = new LinearProgressIndicator(context);
        bar.setMax(100);
        bar.setTrackThickness(TaiBenchViews.dp(context, 4));
        bar.setTrackCornerRadius(TaiBenchViews.dp(context, 2));
        bar.setWavelength(TaiBenchViews.dp(context, 24));
        bar.setWaveSpeed(0); // the wave stands still: nothing repaints between updates
        bar.setIndicatorTrackGapSize(TaiBenchViews.dp(context, 4));
        bar.setVisibility(View.GONE);
        root.addView(bar, sides(context, 12));

        meterRow = new LinearLayout(context);
        meterRow.setOrientation(LinearLayout.HORIZONTAL);
        int n = meterNames == null ? 0 : meterNames.length;
        meters = new InstallUi.MeterCard[n];
        for (int i = 0; i < n; i++) {
            meters[i] = new InstallUi.MeterCard(context, meterNames[i]);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.setMarginStart(TaiBenchViews.dp(context, 8));
            meterRow.addView(meters[i].view, lp);
        }
        meterRow.setVisibility(n > 0 && context.getResources().getConfiguration().screenHeightDp >= SHORT_SCREEN_DP
            ? View.VISIBLE : View.GONE);
        root.addView(meterRow, sides(context, 16));

        content = new FrameLayout(context);
        LinearLayout.LayoutParams contentLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        contentLp.topMargin = TaiBenchViews.dp(context, 12);
        root.addView(content, contentLp);

        LinearLayout buttons = new LinearLayout(context);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        left = new MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        right = new MaterialButton(context);
        for (MaterialButton b : new MaterialButton[] {left, right}) {
            b.setSingleLine(true);
            b.setEllipsize(android.text.TextUtils.TruncateAt.END);
            b.setMinWidth(0);
            b.setMinimumWidth(0);
        }
        int height = TaiBenchViews.dp(context, 56);
        buttons.addView(left, new LinearLayout.LayoutParams(0, height, 1f));
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, height, 1f);
        rightLp.setMarginStart(TaiBenchViews.dp(context, 12));
        buttons.addView(right, rightLp);
        root.addView(buttons, sides(context, 12));
    }

    @NonNull
    private static LinearLayout.LayoutParams chipParams(@NonNull Context context) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(TaiBenchViews.dp(context, 8));
        return lp;
    }

    @NonNull
    static LinearLayout.LayoutParams sides(@NonNull Context context, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        int side = TaiBenchViews.dp(context, 16);
        lp.setMargins(side, TaiBenchViews.dp(context, topDp), side, 0);
        return lp;
    }

    /** The step line and its colour. */
    void setStep(@NonNull CharSequence text, @ColorInt int color) {
        if (!text.toString().contentEquals(step.getText())) step.setText(text);
        if (step.getCurrentTextColor() != color) step.setTextColor(color);
    }

    /** A chip's text, or gone for null; {@code bad} gives it the error container. */
    static void setChip(@NonNull TextView chip, @Nullable String text, boolean bad) {
        InstallUi.tintChip(chip, bad);
        int visibility = text == null ? View.GONE : View.VISIBLE;
        if (chip.getVisibility() != visibility) chip.setVisibility(visibility);
        if (text != null && !text.contentEquals(chip.getText())) chip.setText(text);
    }

    /**
     * The bar: {@code value} 0 to 100, or gone for -1. A still wave while {@code running}, flat once
     * it ended; the value moves smoothly only from one running state to the next.
     */
    void setBar(int value, @ColorInt int color, boolean running) {
        int visibility = value < 0 ? View.GONE : View.VISIBLE;
        if (bar.getVisibility() != visibility) bar.setVisibility(visibility);
        if (value < 0) return;
        if (bar.getIndicatorColor().length != 1 || bar.getIndicatorColor()[0] != color) bar.setIndicatorColor(color);
        int amplitude = running ? TaiBenchViews.dp(bar.getContext(), 3) : 0;
        if (bar.getWaveAmplitude() != amplitude) bar.setWaveAmplitude(amplitude);
        if (bar.getProgress() != value) bar.setProgressCompat(value, running && barRunning && !TaiMotion.reduced(bar.getContext()));
        barRunning = running;
    }

    /**
     * The buttons: {@code leftText} outlined (in the error tone when {@code danger}), {@code rightText}
     * filled. A null text hides its button; one button alone takes the whole row.
     */
    void setButtons(@Nullable String leftText, boolean danger, @Nullable String rightText) {
        Context context = root.getContext();
        show(left, leftText);
        show(right, rightText);
        LinearLayout.LayoutParams rightLp = (LinearLayout.LayoutParams) right.getLayoutParams();
        int start = leftText == null ? 0 : TaiBenchViews.dp(context, 12);
        if (rightLp.getMarginStart() != start) {
            rightLp.setMarginStart(start);
            right.setLayoutParams(rightLp);
        }
        @ColorInt int tone = danger ? M3.error(context) : M3.primary(context);
        if (left.getCurrentTextColor() != tone) {
            left.setTextColor(tone);
            left.setStrokeColor(ColorStateList.valueOf(danger ? M3.color(context,
                com.google.android.material.R.attr.colorErrorContainer,
                com.google.android.material.R.color.m3_sys_color_dark_error_container) : M3.outlineVariant(context)));
        }
    }

    private static void show(@NonNull MaterialButton button, @Nullable String text) {
        int visibility = text == null ? View.GONE : View.VISIBLE;
        if (button.getVisibility() != visibility) button.setVisibility(visibility);
        if (text != null && !text.contentEquals(button.getText())) button.setText(text);
    }
}
