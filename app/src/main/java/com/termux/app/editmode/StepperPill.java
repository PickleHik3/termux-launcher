package com.termux.app.editmode;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.termux.app.surfaces.EditSurfaceLook;

/**
 * A stepper as one pill: "−", the value and "+" inside a single rounded track, the two signs bare
 * glyphs with a round ripple. The Dock's item cards wear it, so Width, Height and Apps per page
 * read as one control each, all of one width.
 */
public final class StepperPill {

    /** The pill's height and its signs' width, dp; the value's least width. */
    static final int HEIGHT_DP = 40;
    static final int SIGN_DP = 44;
    static final int VALUE_DP = 64;
    /** The track's fill: a wash of the ink, as the search bar's. */
    private static final int TRACK_ALPHA = 0x1F;
    private static final int SIGN_SP = 20;

    private StepperPill() {}

    /**
     * Dresses {@code controls}, holding {@code less}, {@code value} and {@code more} in that order,
     * as the pill. A dimmed sign keeps its alpha; nothing else of the stepper changes.
     */
    public static void dress(@NonNull LinearLayout controls, @NonNull TextView less, @NonNull TextView value,
                             @NonNull TextView more) {
        Context context = controls.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        int height = Math.round(HEIGHT_DP * density);
        GradientDrawable track = new GradientDrawable();
        track.setCornerRadius(height / 2f);
        track.setColor(EditSurfaceLook.withAlpha(EditSurfaceLook.ink(context), TRACK_ALPHA));
        controls.setBackground(track);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.setPadding(0, 0, 0, 0);
        sign(less, height, density);
        sign(more, height, density);
        value.setGravity(Gravity.CENTER);
        value.setMinWidth(Math.round(VALUE_DP * density));
        value.setMinimumWidth(Math.round(VALUE_DP * density));
        ViewGroup.LayoutParams at = value.getLayoutParams();
        if (at instanceof ViewGroup.MarginLayoutParams) ((ViewGroup.MarginLayoutParams) at).setMargins(0, 0, 0, 0);
    }

    private static void sign(@NonNull TextView sign, int height, float density) {
        Context context = sign.getContext();
        TypedValue ripple = new TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true);
        sign.setBackgroundResource(ripple.resourceId);
        sign.setTextColor(EditSurfaceLook.ink(context));
        // A chip's sign sizes itself to fit (ChipFit); the pill's signs are one size everywhere.
        androidx.core.widget.TextViewCompat.setAutoSizeTextTypeWithDefaults(sign,
            androidx.core.widget.TextViewCompat.AUTO_SIZE_TEXT_TYPE_NONE);
        sign.setTextSize(TypedValue.COMPLEX_UNIT_SP, SIGN_SP);
        sign.setGravity(Gravity.CENTER);
        sign.setPadding(0, 0, 0, 0);
        int width = Math.round(SIGN_DP * density);
        sign.setMinWidth(width);
        sign.setMinimumWidth(width);
        sign.setMinHeight(height);
        sign.setMinimumHeight(height);
        ViewGroup.LayoutParams at = sign.getLayoutParams();
        if (at instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) at;
            params.setMargins(0, 0, 0, 0);
            params.width = width;
            params.height = height;
        }
    }
}
