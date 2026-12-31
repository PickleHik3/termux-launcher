package com.termux.app.assistant;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.widget.ImageViewCompat;

import com.google.android.material.color.MaterialColors;
import com.termux.R;
import com.termux.app.chrome.OnGlass;

/**
 * Sizes, type and colour roles of the Assistant page's views (sheet 01's tokens), in one place so
 * the page, the thread, the composer and the sheets agree. Colours are the theme's Material roles,
 * read from a view in the page ({@link Palette#read}) so they follow the launcher's scheme.
 */
final class AssistantUi {

    /** The roles the page draws with; read again on every dress so a scheme change reaches it. */
    static final class Palette {
        int surface;
        int surfaceHigh;
        int surfaceHighest;
        int onSurface;
        int onSurfaceVariant;
        int primary;
        int onPrimary;
        int primaryContainer;
        int onPrimaryContainer;
        int secondaryContainer;
        int onSecondaryContainer;
        int outline;
        int outlineVariant;
        int error;
        int errorContainer;
        int onErrorContainer;
        int success;
        /** Under the words of an answer. */
        int bubble;
        /** Under what was done, unless it touched something of the user's. */
        int stepLook;
        /** Under and on a step that touches what is the user's own, and one that loses something. */
        int stepOwn, stepOwnInk, stepLose, stepLoseInk;
        /** On {@link #stepLoseInk}, where that fills a button. */
        int onStepLose;
        /** The chat is read as a text, with no bubbles: it is open in the Dock, whose glass is under all of it. */
        boolean plain;

        @NonNull
        static Palette read(@NonNull View view) {
            Palette p = new Palette();
            p.surface = role(view, com.google.android.material.R.attr.colorSurface, 0xFF1B1B1F);
            p.surfaceHigh = role(view, com.google.android.material.R.attr.colorSurfaceContainerHigh, 0xFF2A2A2F);
            p.surfaceHighest = role(view, com.google.android.material.R.attr.colorSurfaceContainerHighest, 0xFF343439);
            p.onSurface = role(view, com.google.android.material.R.attr.colorOnSurface, 0xFFE3E2E6);
            p.onSurfaceVariant = role(view, com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFFC4C6D0);
            p.primary = role(view, androidx.appcompat.R.attr.colorPrimary, 0xFFAFC6FF);
            p.onPrimary = role(view, com.google.android.material.R.attr.colorOnPrimary, 0xFF002D6C);
            p.primaryContainer = role(view, com.google.android.material.R.attr.colorPrimaryContainer, 0xFF264585);
            p.onPrimaryContainer = role(view, com.google.android.material.R.attr.colorOnPrimaryContainer, 0xFFD9E2FF);
            p.secondaryContainer = role(view, com.google.android.material.R.attr.colorSecondaryContainer, 0xFF3F4759);
            p.onSecondaryContainer = role(view, com.google.android.material.R.attr.colorOnSecondaryContainer, 0xFFDBE2F9);
            p.outline = role(view, com.google.android.material.R.attr.colorOutline, 0xFF8E9099);
            p.outlineVariant = role(view, com.google.android.material.R.attr.colorOutlineVariant, 0xFF44474F);
            p.error = role(view, androidx.appcompat.R.attr.colorError, 0xFFFFB4AB);
            p.errorContainer = role(view, com.google.android.material.R.attr.colorErrorContainer, 0xFF93000A);
            p.onErrorContainer = role(view, com.google.android.material.R.attr.colorOnErrorContainer, 0xFFFFDAD6);
            p.success = ContextCompat.getColor(view.getContext(), R.color.termux_chip_done);
            boolean dark = androidx.core.graphics.ColorUtils.calculateLuminance(p.onSurface) > .5;
            p.grounds(dark);
            return p;
        }

        /** What the chat's bubbles and cards stand on: more glass on the page's. {@code dark}: the words on them are pale. */
        void grounds(boolean dark) {
            bubble = dark ? ColorUtils.setAlphaComponent(onSurface, 28) : 0xC7FFFFFF;
            stepLook = dark ? fill() : 0x8FFFFFFF;
            marks(dark);
        }

        /** The ink as a ground: under a field, a row or a pill, and stronger under a button; and as a hairline. */
        int fill() { return ColorUtils.setAlphaComponent(onSurface, 23); }
        int fillStrong() { return ColorUtils.setAlphaComponent(onSurface, 38); }
        int hair() { return ColorUtils.setAlphaComponent(onSurface, 36); }

        /** Amber and red say the same whatever the theme's accent is, so they are no roles of it. */
        void marks(boolean dark) {
            stepOwn = dark ? 0xFF43351B : 0xFFFBE3B4;
            stepOwnInk = dark ? 0xFFF5C36C : 0xFF6B4700;
            stepLose = dark ? 0xFF4C272B : 0xFFFFDAD6;
            stepLoseInk = dark ? 0xFFFFB4AB : 0xFF9C1C17;
            onStepLose = dark ? 0xFF561E19 : 0xFFFFFFFF;
        }

        private static int role(View view, int attr, int fallback) {
            return MaterialColors.getColor(view, attr, fallback);
        }
    }

    private AssistantUi() {
    }

    static int dp(@NonNull View view, float dp) {
        return dp(view.getContext(), dp);
    }

    static int dp(@NonNull Context context, float dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }

    @NonNull
    static GradientDrawable fill(int color, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radiusPx);
        return d;
    }

    @NonNull
    static GradientDrawable disc(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        return d;
    }

    /** Type tokens: size in sp, line height in sp, medium or regular. */
    static void type(@NonNull TextView view, float sizeSp, float lineSp, boolean medium, int color) {
        view.setTextSize(sizeSp);
        view.setTypeface(Typeface.create(medium ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        view.setTextColor(color);
        view.setIncludeFontPadding(false);
        // After the size and the face: the height is met by adding to what the font takes by itself.
        androidx.core.widget.TextViewCompat.setLineHeight(view, android.util.TypedValue.COMPLEX_UNIT_SP, lineSp);
    }

    private static Typeface serif;

    /** What is asked, and what a page says of itself: in a serif. */
    static void serif(@NonNull TextView view, float sizeSp, float lineSp, int color) {
        type(view, sizeSp, lineSp, false, color);
        view.setTypeface(serifFace(view.getContext()));
        androidx.core.widget.TextViewCompat.setLineHeight(view, android.util.TypedValue.COMPLEX_UNIT_SP, lineSp);
    }

    /** Caladea, with the phone's own serif for the letters it has none of: it draws no Cyrillic. */
    @NonNull
    static Typeface serifFace(@NonNull Context context) {
        if (serif != null) return serif;
        Typeface made = null;
        try {
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                made = new Typeface.CustomFallbackBuilder(new android.graphics.fonts.FontFamily.Builder(
                    new android.graphics.fonts.Font.Builder(context.getAssets(), "fonts/Caladea-Regular.ttf").build()).build())
                    .setSystemFallback("serif").build();
            } else {
                made = Typeface.createFromAsset(context.getAssets(), "fonts/Caladea-Regular.ttf");
            }
        } catch (java.io.IOException | RuntimeException e) {
            // Without it the phone's own says the same words.
        }
        return serif = made == null ? Typeface.SERIF : made;
    }

    /** {@link #type} at an exact weight (600 for the semibold titles); medium before API 28. */
    static void typeWeight(@NonNull TextView view, float sizeSp, float lineSp, int weight, int color) {
        type(view, sizeSp, lineSp, true, color);
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            view.setTypeface(Typeface.create(Typeface.create("sans-serif", Typeface.NORMAL), weight, false));
        }
    }

    static void body(@NonNull TextView v, int color) {
        type(v, 16.5f, 24f, false, color);
    }

    static void bodySmall(@NonNull TextView v, int color) {
        type(v, 14f, 20f, false, color);
    }

    static void labelSmall(@NonNull TextView v, int color) {
        type(v, 14f, 20f, true, color);
    }

    static void label(@NonNull TextView v, int color) {
        type(v, 16f, 24f, true, color);
    }

    static void meta(@NonNull TextView v, int color) {
        type(v, 12f, 16f, false, color);
    }

    /** A row of a card, and what it says small. */
    static void row(@NonNull TextView v, int color) {
        type(v, 16.5f, 22f, false, color);
    }

    static void rowSmall(@NonNull TextView v, int color) {
        type(v, 14f, 19f, false, color);
    }

    @NonNull
    static TextView text(@NonNull Context context) {
        TextView v = new TextView(context);
        v.setIncludeFontPadding(false);
        return v;
    }

    /** A 48 dp touch target holding a 24 dp icon (or {@code iconDp}). */
    @NonNull
    static ImageButton iconButton(@NonNull Context context, @DrawableRes int icon, @StringRes int description,
                                  int tint, float iconDp) {
        return iconButton(context, icon, description, tint, iconDp, 48f);
    }

    /** A {@code touchDp} square touch target holding an {@code iconDp} icon. */
    @NonNull
    static ImageButton iconButton(@NonNull Context context, @DrawableRes int icon, @StringRes int description,
                                  int tint, float iconDp, float touchDp) {
        ImageButton b = new ImageButton(context);
        b.setImageResource(icon);
        b.setContentDescription(context.getString(description));
        b.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
        int pad = dp(context, (touchDp - iconDp) / 2f);
        b.setPadding(pad, pad, pad, pad);
        b.setBackground(rippleBackground(context));
        ImageViewCompat.setImageTintList(b, ColorStateList.valueOf(tint));
        b.setMinimumWidth(dp(context, touchDp));
        b.setMinimumHeight(dp(context, touchDp));
        return b;
    }

    /** The drawable a pressed row of a list is lit with. */
    @DrawableRes
    static int selectable(@NonNull Context context) {
        android.util.TypedValue value = new android.util.TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, value, true);
        return value.resourceId;
    }

    @NonNull
    static android.graphics.drawable.Drawable rippleBackground(@NonNull Context context) {
        android.util.TypedValue value = new android.util.TypedValue();
        if (context.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, value, true)) {
            android.graphics.drawable.Drawable d = ContextCompat.getDrawable(context, value.resourceId);
            if (d != null) return d;
        }
        return new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT);
    }

    /** For a line of words: the ripple keeps to the line. */
    @NonNull
    static android.graphics.drawable.Drawable lineRipple(@NonNull Context context) {
        return lineRipple(context, 10);
    }

    @NonNull
    static android.graphics.drawable.Drawable lineRipple(@NonNull Context context, int radiusDp) {
        return ripple(context, fill(Color.WHITE, dp(context, radiusDp)));
    }

    /** What lights under a finger, within {@code mask}. */
    @NonNull
    static android.graphics.drawable.Drawable ripple(@NonNull Context context, @NonNull android.graphics.drawable.Drawable mask) {
        int color = com.google.android.material.color.MaterialColors.getColor(context, androidx.appcompat.R.attr.colorControlHighlight, 0x33888888);
        return new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(color), null, mask);
    }

    static void tint(@NonNull ImageButton b, int color) {
        ImageViewCompat.setImageTintList(b, ColorStateList.valueOf(color));
    }

    static void setVisible(@NonNull View view, boolean visible) {
        int target = visible ? View.VISIBLE : View.GONE;
        if (view.getVisibility() != target) view.setVisibility(target);
    }

    static void setText(@NonNull TextView view, CharSequence text) {
        if (!view.getText().toString().contentEquals(text)) view.setText(text);
    }

    /** A 44 dp pill; the caller colours it ({@link #filled}, {@link #outline}, {@link #tonal}). */
    @NonNull
    static com.google.android.material.button.MaterialButton pill(@NonNull Context context) {
        com.google.android.material.button.MaterialButton b = new com.google.android.material.button.MaterialButton(context);
        b.setAllCaps(false);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(dp(context, 44));
        b.setMinimumHeight(dp(context, 44));
        b.setInsetTop(0);
        b.setInsetBottom(0);
        b.setCornerRadius(dp(context, 22));
        b.setMaxLines(1);
        b.setEllipsize(android.text.TextUtils.TruncateAt.END);
        b.setStateListAnimator(null);
        return b;
    }

    static void outline(@NonNull com.google.android.material.button.MaterialButton b, @NonNull Palette p) {
        dress(b, 0, p.onSurface);
        b.setStrokeWidth(dp(b, 1));
        b.setStrokeColor(ColorStateList.valueOf(ColorUtils.setAlphaComponent(p.onSurface, 56)));
    }

    static void filled(@NonNull com.google.android.material.button.MaterialButton b, @NonNull Palette p) {
        dress(b, p.primary, p.onPrimary);
        b.setStrokeWidth(0);
    }

    /** What it does cannot be taken back. */
    static void filledToLose(@NonNull com.google.android.material.button.MaterialButton b, @NonNull Palette p) {
        dress(b, p.stepLoseInk, p.onStepLose);
        b.setStrokeWidth(0);
    }

    /** Quieter than filled, and made of the ink alone, so it reads on any glass. */
    static void tonal(@NonNull com.google.android.material.button.MaterialButton b, @NonNull Palette p) {
        dress(b, ColorUtils.setAlphaComponent(p.onSurface, 36), p.onSurface);
        b.setStrokeWidth(0);
    }

    private static void dress(@NonNull com.google.android.material.button.MaterialButton b, int fill, int ink) {
        b.setBackgroundTintList(ColorStateList.valueOf(fill));
        b.setTextColor(ink);
        b.setRippleColor(ColorStateList.valueOf(ColorUtils.setAlphaComponent(ink, 41)));
        b.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        b.setTextSize(15f);
    }

    /** What is typed or printed, from left to right in every language. */
    @NonNull
    static TextView mono(@NonNull Context context, float sp) {
        TextView v = text(context);
        v.setTypeface(android.graphics.Typeface.MONOSPACE);
        v.setTextSize(sp);
        v.setTextDirection(View.TEXT_DIRECTION_LTR);
        return v;
    }
}
