package com.termux.app.setup;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Gravity;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.materialswitch.MaterialSwitch;

/** The wizard's colours and small view builders, so the sections look alike. */
final class SetupUi {

    private SetupUi() {}

    static int dp(@NonNull Context context, float dp) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp,
            context.getResources().getDisplayMetrics()));
    }

    static int surface(@NonNull View view) {
        return MaterialColors.getColor(view, com.google.android.material.R.attr.colorSurface,
            Color.BLACK);
    }

    static int onSurface(@NonNull View view) {
        return MaterialColors.getColor(view, com.google.android.material.R.attr.colorOnSurface,
            Color.WHITE);
    }

    static int onSurfaceVariant(@NonNull View view) {
        return MaterialColors.getColor(view,
            com.google.android.material.R.attr.colorOnSurfaceVariant, onSurface(view));
    }

    static int accent(@NonNull View view) {
        return MaterialColors.getColor(view, androidx.appcompat.R.attr.colorPrimary,
            onSurface(view));
    }

    @NonNull
    static TextView text(@NonNull Context context, float sp, boolean bold, int color) {
        TextView view = new TextView(context);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        view.setTextColor(color);
        return view;
    }

    /**
     * A page's headline: a serif, with the part the words set in italics in the accent colour.
     */
    @NonNull
    static TextView headline(@NonNull LinearLayout page, @androidx.annotation.StringRes int words, float sp) {
        Context context = page.getContext();
        TextView view = text(context, sp, false, onSurface(page));
        view.setTypeface(Typeface.create("serif", Typeface.NORMAL));
        android.text.SpannableStringBuilder styled =
            new android.text.SpannableStringBuilder(context.getText(words));
        for (android.text.style.StyleSpan span : styled.getSpans(0, styled.length(),
                android.text.style.StyleSpan.class))
            if (span.getStyle() == Typeface.ITALIC)
                styled.setSpan(new android.text.style.ForegroundColorSpan(accent(page)),
                    styled.getSpanStart(span), styled.getSpanEnd(span), 0);
        view.setText(styled);
        view.setLineSpacing(0f, 0.98f);
        androidx.core.view.ViewCompat.setAccessibilityHeading(view, true);
        page.addView(view, matchWrap(0));
        return view;
    }

    /** The one sentence under a headline. */
    @NonNull
    static TextView lead(@NonNull LinearLayout page, @NonNull CharSequence words) {
        Context context = page.getContext();
        TextView view = text(context, 16f, false, onSurface(page));
        view.setText(words);
        page.addView(view, matchWrap(dp(context, 8)));
        return view;
    }

    @NonNull
    static LinearLayout.LayoutParams matchWrap(int topMarginPx) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = topMarginPx;
        return params;
    }

    /** A choice card's outline and wash: the chosen one carries the accent. */
    static void dressChoice(@NonNull View card, boolean chosen) {
        Context context = card.getContext();
        int accent = accent(card);
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(context, 16));
        // Nearly the surface, so the words read over a wallpaper too.
        shape.setColor(ColorUtils.setAlphaComponent(
            ColorUtils.blendARGB(surface(card), accent, chosen ? 0.16f : 0f), 205));
        shape.setStroke(dp(context, chosen ? 2 : 1), chosen ? accent
            : ColorUtils.setAlphaComponent(onSurface(card), 60));
        card.setBackground(shape);
        card.setSelected(chosen);
    }

    /** A choice of one among several, as a screen reader names it. */
    static void asRadio(@NonNull View choice, boolean chosen) {
        androidx.core.view.ViewCompat.setAccessibilityDelegate(choice,
            new androidx.core.view.AccessibilityDelegateCompat() {
                @Override public void onInitializeAccessibilityNodeInfo(@NonNull View host,
                        @NonNull androidx.core.view.accessibility.AccessibilityNodeInfoCompat info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    info.setClassName(android.widget.RadioButton.class.getName());
                    info.setCheckable(true);
                    info.setChecked(chosen);
                }
            });
    }

    /** A section's heading and its one-line description. */
    static void header(@NonNull LinearLayout page, int titleRes, int descriptionRes) {
        Context context = page.getContext();
        TextView title = text(context, 22f, true, onSurface(page));
        title.setText(titleRes);
        page.addView(title, matchWrap(0));
        TextView description = text(context, 14f, false, onSurfaceVariant(page));
        description.setText(descriptionRes);
        page.addView(description, matchWrap(dp(context, 4)));
    }

    /** A title, an optional helper line and a switch on the right. */
    @NonNull
    static MaterialSwitch toggleRow(@NonNull LinearLayout page, int titleRes, int helperRes,
                                    boolean checked, int topMarginDp,
                                    @NonNull CompoundButton.OnCheckedChangeListener listener) {
        Context context = page.getContext();
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout words = new LinearLayout(context);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView title = text(context, 16f, true, onSurface(page));
        title.setText(titleRes);
        words.addView(title, matchWrap(0));
        if (helperRes != 0) {
            TextView helper = text(context, 13f, false, onSurfaceVariant(page));
            helper.setText(helperRes);
            words.addView(helper, matchWrap(dp(context, 1)));
        }
        row.addView(words, new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        MaterialSwitch toggle = new MaterialSwitch(context);
        toggle.setContentDescription(context.getString(titleRes));
        toggle.setChecked(checked);
        toggle.setOnCheckedChangeListener(listener);
        row.addView(toggle, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        // The whole row flips the switch.
        row.setOnClickListener(view -> toggle.toggle());
        page.addView(row, matchWrap(dp(context, topMarginDp)));
        return toggle;
    }

    /**
     * Shows a notice's {@code sheet}, at the bottom of {@code scrim}, in {@code layer}, with
     * {@code side} and {@code pad} around its content and that clear of the system's bars, a cutout
     * and its keyboard. Read from the window after each layout: the shell's root consumes the insets,
     * so a dispatch never reaches the layers after it.
     */
    static void showSheet(@NonNull ViewGroup layer, @NonNull FrameLayout scrim, @NonNull View sheet, int side, int pad) {
        ViewTreeObserver.OnGlobalLayoutListener follow = () -> clearOfSystem(layer, scrim, sheet, side, pad);
        follow.onGlobalLayout();
        scrim.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(@NonNull View view) {
                view.getViewTreeObserver().addOnGlobalLayoutListener(follow);
            }

            @Override public void onViewDetachedFromWindow(@NonNull View view) {
                view.getViewTreeObserver().removeOnGlobalLayoutListener(follow);
            }
        });
        layer.addView(scrim, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private static void clearOfSystem(@NonNull View layer, @NonNull View scrim, @NonNull View sheet, int side, int pad) {
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(layer);
        Insets covered = insets == null ? Insets.NONE : insets.getInsets(WindowInsetsCompat.Type.systemBars()
            | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
        if (scrim.getPaddingTop() != covered.top) scrim.setPadding(0, covered.top, 0, 0);
        int left = side + covered.left, right = side + covered.right, bottom = pad + covered.bottom;
        if (sheet.getPaddingLeft() != left || sheet.getPaddingTop() != pad
            || sheet.getPaddingRight() != right || sheet.getPaddingBottom() != bottom)
            sheet.setPadding(left, pad, right, bottom);
    }
}
