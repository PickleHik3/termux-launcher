package com.termux.app.chrome.surface;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.ColorInt;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import com.google.android.material.color.MaterialColors;
import com.termux.app.theme.SchemeTone;

/**
 * Puts a {@link PhysicalSurface} on views: reads the palette from the theme, dresses a card, and
 * makes the menu rows and dividers that stand on it. Every menu, popover and raised pill takes its
 * surface from here, so the look is changed in one place. See {@link PhysicalSurface} for usage.
 */
public final class PhysicalSurfaceViews {

    private PhysicalSurfaceViews() { }

    /** How long a released row's state layer takes to fade, ms. */
    private static final int PRESS_FADE_MS = 150;

    /**
     * The palette {@code context}'s theme gives: its Material roles, which every theme (light, dark,
     * Black, Material You, the scheme chrome) writes. Black is told by its true-black surface.
     */
    @NonNull
    public static PhysicalSurface.Palette palette(@NonNull Context context) {
        int surface = role(context, com.google.android.material.R.attr.colorSurface, 0xFF121316);
        boolean dark = SchemeTone.isDark(surface);
        return new PhysicalSurface.Palette(
            role(context, com.google.android.material.R.attr.colorSurfaceContainer, 0xFF1E1F23),
            role(context, com.google.android.material.R.attr.colorSurfaceContainerHigh, 0xFF292A2E),
            role(context, com.google.android.material.R.attr.colorOnSurface, 0xFFE3E2E6),
            role(context, androidx.appcompat.R.attr.colorPrimary, 0xFF9BD4FA),
            dark, dark && (surface & 0xFFFFFF) == 0);
    }

    /** The look at {@code level} in {@code context}'s theme. */
    @NonNull
    public static PhysicalSurface.Spec spec(@NonNull Context context, @NonNull PhysicalSurface.Level level) {
        return PhysicalSurface.of(palette(context), level);
    }

    @ColorInt
    private static int role(@NonNull Context context, int attr, @ColorInt int fallback) {
        return MaterialColors.getColor(context, attr, fallback);
    }

    /**
     * Puts the surface on {@code view} at {@code radiusPx} corners, and pads it by the shadow's
     * insets plus {@code contentPadPx} on every side. Returns the shadow insets in pixels,
     * {left, top, right, bottom}: the view's bounds less these are the surface.
     */
    @NonNull
    public static int[] dress(@NonNull View view, @NonNull PhysicalSurface.Spec spec, float radiusPx,
                              int contentPadPx) {
        float density = view.getResources().getDisplayMetrics().density;
        view.setBackground(new PhysicalSurfaceDrawable(spec, radiusPx, density));
        // The shadow lies in the view's margin: an outline clip would cut it.
        view.setClipToOutline(false);
        int[] insets = insetsPx(spec, density);
        view.setPadding(insets[0] + contentPadPx, insets[1] + contentPadPx,
            insets[2] + contentPadPx, insets[3] + contentPadPx);
        return insets;
    }

    /** The spec's shadow insets in pixels at {@code density}, {left, top, right, bottom}. */
    @NonNull
    public static int[] insetsPx(@NonNull PhysicalSurface.Spec spec, float density) {
        float[] dp = spec.shadowInsets();
        int[] px = new int[dp.length];
        for (int i = 0; i < dp.length; i++) px[i] = Math.round(dp[i] * density);
        return px;
    }

    /**
     * A row's background: clear at rest, the spec's accent state layer while pressed, focused or
     * hovered, in the menu row's corners.
     */
    @NonNull
    public static Drawable rowStateLayer(@NonNull Context context, @NonNull PhysicalSurface.Spec spec) {
        float density = context.getResources().getDisplayMetrics().density;
        StateListDrawable states = new StateListDrawable();
        Drawable layer = layer(spec.pressed, PhysicalSurface.Menu.ROW_CORNER_DP * density);
        states.addState(new int[] {android.R.attr.state_pressed}, layer);
        states.addState(new int[] {android.R.attr.state_focused}, layer);
        states.addState(new int[] {android.R.attr.state_hovered}, layer);
        states.addState(new int[0], null);
        states.setExitFadeDuration(PRESS_FADE_MS);
        return states;
    }

    @NonNull
    private static Drawable layer(@ColorInt int color, float radiusPx) {
        GradientDrawable layer = new GradientDrawable();
        layer.setColor(color);
        layer.setCornerRadius(radiusPx);
        return layer;
    }

    /**
     * One menu row on the surface: 48 dp high, the glyph in the spec's ink, the words single-line,
     * the accent state layer on press. The caller adds it to a vertical {@link LinearLayout}.
     */
    @NonNull
    public static TextView menuRow(@NonNull Context context, @NonNull PhysicalSurface.Spec spec,
                                   @StringRes int label, @DrawableRes int icon) {
        return menuRow(context, spec, context.getString(label), ContextCompat.getDrawable(context, icon));
    }

    /** {@link #menuRow(Context, PhysicalSurface.Spec, int, int)} for words and a glyph made at run time; no glyph for null. */
    @NonNull
    public static TextView menuRow(@NonNull Context context, @NonNull PhysicalSurface.Spec spec,
                                   @NonNull CharSequence label, @androidx.annotation.Nullable Drawable icon) {
        float density = context.getResources().getDisplayMetrics().density;
        TextView row = new TextView(context);
        row.setText(label);
        row.setTextColor(spec.ink);
        row.setTextSize(TypedValue.COMPLEX_UNIT_SP, PhysicalSurface.Menu.TEXT_SP);
        row.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        row.setSingleLine(true);
        row.setEllipsize(TextUtils.TruncateAt.END);
        row.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        row.setPaddingRelative(px(PhysicalSurface.Menu.ROW_START_DP, density), 0,
            px(PhysicalSurface.Menu.ROW_END_DP, density), 0);
        Drawable glyph = icon;
        if (glyph != null) {
            glyph = glyph.mutate();
            glyph.setTint(spec.ink);
            int size = px(PhysicalSurface.Menu.ICON_DP, density);
            glyph.setBounds(0, 0, size, size);
            row.setCompoundDrawablesRelative(glyph, null, null, null);
            row.setCompoundDrawablePadding(px(PhysicalSurface.Menu.ICON_GAP_DP, density));
        }
        row.setBackground(rowStateLayer(context, spec));
        row.setFocusable(true);
        row.setClickable(true);
        row.setMinHeight(px(PhysicalSurface.Menu.ROW_DP, density));
        return row;
    }

    /** Layout params for a {@link #menuRow} in a vertical {@link LinearLayout}: 48 dp, rows 2 dp apart. */
    @NonNull
    public static LinearLayout.LayoutParams menuRowParams(@NonNull Context context, boolean first) {
        float density = context.getResources().getDisplayMetrics().density;
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, px(PhysicalSurface.Menu.ROW_DP, density));
        if (!first) params.topMargin = px(PhysicalSurface.Menu.ROW_GAP_DP, density);
        return params;
    }

    /** The rule between two groups of rows, with its own layout params for a vertical {@link LinearLayout}. */
    @NonNull
    public static View divider(@NonNull Context context, @NonNull PhysicalSurface.Spec spec) {
        float density = context.getResources().getDisplayMetrics().density;
        View rule = new View(context);
        rule.setBackgroundColor(spec.divider);
        rule.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, px(PhysicalSurface.Menu.DIVIDER_DP, density)));
        int inset = px(PhysicalSurface.Menu.DIVIDER_INSET_DP, density);
        int margin = px(PhysicalSurface.Menu.DIVIDER_MARGIN_V_DP, density);
        params.setMargins(inset, margin, inset, margin);
        rule.setLayoutParams(params);
        return rule;
    }

    private static int px(float dp, float density) {
        return Math.round(dp * density);
    }
}
