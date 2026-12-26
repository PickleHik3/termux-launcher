package com.termux.app.launcher.widget.builtin;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;

/**
 * The handful of pieces every built-in widget is assembled from, so twelve widgets at five spans
 * share one vocabulary: a numeral, a caption, a mono label, a glyph, a bar, a row and a column.
 * Sizes are the design's dp values; text is in sp so a large font scale still applies, and every
 * label is single-line and ellipsised, because what clips on other phones is text, not geometry.
 */
public final class BuiltinWidgetUi {
    @NonNull public final Context context;
    @NonNull public final BuiltinWidgetStyle style;
    /** The widget's live corner, which the inner shapes are cut from. */
    @NonNull public final BuiltinWidgetCorner corner;

    public BuiltinWidgetUi(@NonNull Context context, @NonNull BuiltinWidgetStyle style) {
        this(context, style, new BuiltinWidgetCorner(style.cornerRadiusPx, style.density));
    }

    public BuiltinWidgetUi(@NonNull Context context, @NonNull BuiltinWidgetStyle style,
                           @NonNull BuiltinWidgetCorner corner) {
        this.context = context; this.style = style; this.corner = corner;
    }

    public int dp(float value) { return style.dp(value); }

    // ----- text -----------------------------------------------------------------------------

    /** A mono label in the variant colour, the design's secondary line. */
    @NonNull public TextView mono(@NonNull CharSequence text, float sp) {
        return text(text, sp, style.monoMedium, style.onSurfaceVariant);
    }

    /** A sans label on the surface colour. */
    @NonNull public TextView sans(@NonNull CharSequence text, float sp, boolean bold) {
        return text(text, sp, bold ? style.sansBold : style.sansMedium, style.onSurface);
    }

    @NonNull public TextView text(@NonNull CharSequence text, float sp, @NonNull Typeface face,
                                  @ColorInt int color) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTypeface(face);
        view.setTextColor(color);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setIncludeFontPadding(false);
        return view;
    }

    /** A Nerd Font glyph, or the Roundline icon a {@link WidgetIcons} glyph stands for; falls back to the plain character when the symbol font is missing. */
    @NonNull public TextView glyph(@NonNull String glyph, float sp, @ColorInt int color) {
        TextView view = new TextView(context);
        view.setText(WidgetIcons.label(context, glyph));
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        if (style.nerd != null) view.setTypeface(style.nerd);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER);
        view.setIncludeFontPadding(false);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }

    // ----- layout ---------------------------------------------------------------------------

    @NonNull public LinearLayout row(int gapDp, @NonNull View... children) {
        return box(LinearLayout.HORIZONTAL, gapDp, children);
    }

    @NonNull public LinearLayout column(int gapDp, @NonNull View... children) {
        return box(LinearLayout.VERTICAL, gapDp, children);
    }

    @NonNull private LinearLayout box(int orientation, int gapDp, @NonNull View... children) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(orientation);
        box.setGravity(orientation == LinearLayout.HORIZONTAL ? Gravity.CENTER_VERTICAL : Gravity.START);
        for (int i = 0; i < children.length; i++) {
            View child = children[i];
            ViewGroup.LayoutParams existing = child.getLayoutParams();
            LinearLayout.LayoutParams params = existing instanceof LinearLayout.LayoutParams
                ? (LinearLayout.LayoutParams) existing
                : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) {
                if (orientation == LinearLayout.HORIZONTAL) params.leftMargin = dp(gapDp);
                else params.topMargin = dp(gapDp);
            }
            box.addView(child, params);
        }
        return box;
    }

    /** Marks {@code view} to take the remaining room along its row or column. */
    @NonNull public static <V extends View> V flex(@NonNull V view) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        view.setLayoutParams(params);
        return view;
    }

    /** Marks {@code view} to take the remaining height of its column. */
    @NonNull public static <V extends View> V flexTall(@NonNull V view) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        view.setLayoutParams(params);
        return view;
    }

    /** A horizontal progress bar, {@code fraction} filled in {@code color}, rounded per direction. */
    @NonNull public BarView bar(float fraction, @ColorInt int color, int heightDp) {
        BarView bar = new BarView(context, style);
        bar.set(fraction, color);
        bar.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(heightDp)));
        return bar;
    }

    /** A rounded container the design draws lists and album art on. */
    @NonNull public android.graphics.drawable.GradientDrawable rounded(@ColorInt int fill, float radiusPx) {
        android.graphics.drawable.GradientDrawable shape = new android.graphics.drawable.GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(radiusPx);
        return shape;
    }

    /** The inner radius: the card's corner less the inset, never below zero, as it stands now. */
    public float innerRadius(int insetDp) {
        return corner.innerRadiusPx(insetDp);
    }

    /**
     * A container {@code insetDp} inside the card, rounded to the card's corner less that, and
     * kept so whenever the Look's Corners move (in place: no rebuild).
     */
    @NonNull public android.graphics.drawable.GradientDrawable innerRounded(@ColorInt int fill,
                                                                           int insetDp) {
        return corner.track(rounded(fill, 0f), insetDp);
    }

    /** {@code view} draws or clips with the corner it reads at the time; it redraws as it moves. */
    @NonNull public <V extends View> V followCorner(@NonNull V view) {
        return corner.follow(view);
    }

    // ----- small views ----------------------------------------------------------------------

    /** The bar the design draws under a value: track in the high container, fill in a role. */
    public static final class BarView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final BuiltinWidgetStyle style;
        private float fraction;
        private float start;
        @ColorInt private int color;

        public BarView(@NonNull Context context, @NonNull BuiltinWidgetStyle style) {
            super(context);
            this.style = style;
            color = style.primary;
        }

        public void set(float fraction, @ColorInt int color) { set(0f, fraction, color); }

        /** A range bar: filled from {@code start} to {@code end}, both 0..1. */
        public void set(float start, float end, @ColorInt int color) {
            float from = clamp(start), to = clamp(end);
            if (from == this.start && to == this.fraction && color == this.color) return;
            this.start = from;
            this.fraction = to;
            this.color = color;
            invalidate();
        }

        private static float clamp(float value) { return Math.max(0f, Math.min(1f, value)); }

        @Override protected void onDraw(@NonNull Canvas canvas) {
            float width = getWidth(), height = getHeight();
            float radius = Math.min(style.barRadiusPx, height / 2f);
            paint.setColor(style.containerHigh);
            rect.set(0, 0, width, height);
            canvas.drawRoundRect(rect, radius, radius, paint);
            if (fraction > start) {
                paint.setColor(color);
                rect.set(width * start, 0, width * fraction, height);
                canvas.drawRoundRect(rect, radius, radius, paint);
            }
        }
    }
}
