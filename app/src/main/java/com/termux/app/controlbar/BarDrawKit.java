package com.termux.app.controlbar;

import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

/**
 * What the control bar's drawers share: the size they draw at, the two paints and scratch objects (allocated
 * once, never per frame), and the ink, accent and form the view sets. The view owns the values; a
 * drawer only reads them.
 */
final class BarDrawKit {
    /** The screen's density. */
    final float screenDensity;
    /** The density everything here is drawn at: the screen's, times the side Dock's size on a rail ({@link #setScale}). */
    float density;
    /** The user's font scale, as the bar's type was sized with. */
    float fontScale = 1f;
    @NonNull final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Every width taken on {@link #text}, kept with what it came from: a redraw that changed no words measures none. */
    @NonNull final FittedWords.Measure measure = new FittedWords.Measure(text);
    @NonNull final Rect iconBounds = new Rect();
    @NonNull final RectF scratch = new RectF();
    /** The capsule glass every capsule is drawn with. */
    @NonNull final CapsuleGlass capsule;
    /** The card the plates stand in: a plate in its corner runs with its arc. */
    @NonNull final DockCard card;
    /** The faces of the bar's type ({@link BarType}), made once. */
    @NonNull final Typeface labelFace = face(BarType.LABEL_WEIGHT);
    @NonNull final Typeface readingFace = face(BarType.READING_WEIGHT);
    @NonNull final Typeface segmentFace = face(BarType.SEGMENT_WEIGHT);
    int ink = 0xFFE6E1E5;
    int accent = 0xFFA8C7FA;
    /** The scheme's tertiary and secondary, which the memory and battery glyph fills wear (#491). */
    int tertiary = 0xFFD0BCFF;
    int secondary = 0xFFA8D5C0;
    /** The capsules' backing for the ink ({@link ReadingPill#backingColor}), worked out as the ink changes. */
    int capsuleBacking = ReadingPill.backingColor(0xFFE6E1E5);
    @NonNull ControlBarForm form = ControlBarForm.TWO_ROWS;

    BarDrawKit(float density) {
        screenDensity = density;
        this.density = density;
        capsule = new CapsuleGlass(density);
        card = new DockCard(density);
    }

    /** Draws everything at {@code scale} of its size from now on; whether that changed it. */
    boolean setScale(float scale) {
        float scaled = screenDensity * scale;
        if (scaled == density) return false;
        density = scaled;
        capsule.setDensity(scaled);
        card.setDensity(scaled);
        return true;
    }

    /** {@link #pageLight} and {@link #litInk}, and what they were worked out from. */
    private int mPageLight;
    private int mLitInk;
    private int mPageLightAccent;
    private boolean mPageLightDark;

    /** The page in front's light ({@link PageLight}), worked out again only as the accent or the ink's side changes. */
    int pageLight() {
        syncLights();
        return mPageLight;
    }

    /** The ink of a lit tool or key: the accent, or its light where the accent would not read ({@link PageLight#legible}). */
    int litInk() {
        syncLights();
        return mLitInk;
    }

    private void syncLights() {
        boolean dark = ColorUtils.calculateLuminance(ink) > 0.5d;
        if (mPageLight == 0 || mPageLightAccent != accent || mPageLightDark != dark) {
            mPageLightAccent = accent;
            mPageLightDark = dark;
            mPageLight = PageLight.of(accent, dark);
            mLitInk = PageLight.legible(accent, dark);
        }
    }

    float dp(float value) {
        return value * density;
    }

    /** {@code sp} in pixels at the bar's density and font scale. */
    float sp(float sp) {
        return BarType.px(sp, fontScale, density);
    }

    float textHeight() {
        Paint.FontMetrics metrics = text.getFontMetrics();
        return metrics.descent - metrics.ascent;
    }

    /** The system face at {@code weight}; before Android 9 the nearest of regular and bold. */
    @NonNull
    private static Typeface face(int weight) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return Typeface.create(Typeface.DEFAULT, weight, false);
        }
        return Typeface.create(Typeface.DEFAULT, weight >= 600 ? Typeface.BOLD : Typeface.NORMAL);
    }
}
