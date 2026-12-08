package com.termux.app.statusbar;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

import androidx.annotation.ColorInt;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.termux.app.theme.SchemeTone;

/**
 * A weather picture, in its line or its filled drawing, drawn in one tint per colour role: each layer (cloud, sun, rain...) is a
 * mutated copy of the shared vector, loaded when the icon changes and never in {@link #draw}, and
 * tinted from a {@link WeatherPalette}. A change of palette only re-tints the layers, so a
 * light/dark change redraws correctly without a reload.
 *
 * <p>The view's own image tint is ignored on purpose ({@link #setTintList} stays a no-op): one
 * tint over every layer would flatten the picture to one colour.
 */
public final class WeatherIconDrawable extends Drawable {
    /** Loads one layer's vector by resource id; a test hands in its own. */
    interface LayerLoader { @Nullable Drawable load(@DrawableRes int res); }

    @NonNull private final LayerLoader mLoader;
    @Nullable private WeatherIcons.Icon mIcon;
    @NonNull private WeatherIcons.Set mSet = WeatherIcons.Set.LINE;
    @Nullable private WeatherPalette mPalette;
    /** The mutated layer of each role, null where the picture has none. */
    @NonNull private final Drawable[] mLayers = new Drawable[WeatherIcons.ROLE_COUNT];
    /** The ink is light from this HCT tone up, dark below it. */
    static final double INK_SIDE_TONE = 50d;
    /** The least tone an accent has beside a light ink, and the most beside a dark one. */
    static final double ACCENT_TONE_ON_LIGHT_INK = 80d;
    static final double ACCENT_TONE_ON_DARK_INK = 40d;
    private int mAlpha = 255;
    /** The ink the neutral parts are drawn in: the palette's, until {@link #setInk} moves it. */
    private int mInk;

    public WeatherIconDrawable(@NonNull Context context) {
        this(loaderFor(context.getApplicationContext() != null ? context.getApplicationContext()
            : context));
    }

    @NonNull private static LayerLoader loaderFor(@NonNull Context appContext) {
        return res -> ContextCompat.getDrawable(appContext, res);
    }

    WeatherIconDrawable(@NonNull LayerLoader loader) {
        mLoader = loader;
    }

    /**
     * Shows {@code icon} with each layer in its role's colour from {@code palette}. Layers are
     * reloaded only when the icon differs from the one shown, and re-tinted only when the palette
     * does.
     */
    public void set(@NonNull WeatherIcons.Icon icon, @NonNull WeatherPalette palette) {
        set(icon, WeatherIcons.Set.LINE, palette);
    }

    /** As {@link #set(WeatherIcons.Icon, WeatherPalette)}, in the drawing {@code set} names. */
    public void set(@NonNull WeatherIcons.Icon icon, @NonNull WeatherIcons.Set set,
                    @NonNull WeatherPalette palette) {
        boolean reload = mIcon != icon || mSet != set;
        mSet = set;
        boolean retint = reload || !palette.equals(mPalette);
        mIcon = icon;
        mPalette = palette;
        if (reload) {
            Rect bounds = getBounds();
            for (int role = 0; role < mLayers.length; role++) {
                mLayers[role] = layer(icon.layer(set, role));
                if (mLayers[role] != null) mLayers[role].setBounds(bounds);
            }
        }
        if (retint) {
            mInk = palette.color(WeatherIcons.NEUTRAL);
            for (int role = 0; role < mLayers.length; role++) {
                if (mLayers[role] != null) mLayers[role].setTint(palette.color(role));
            }
            invalidateSelf();
        }
    }

    /**
     * Draws the parts that wear the palette's ink (the cloud, and whatever else the palette left
     * in it) in {@code ink} instead, keeping every other part's colour. For an ink that moves
     * frame by frame, as a bar's does across a page change: the palette is not made again.
     */
    public void setInk(@ColorInt int ink) {
        if (mPalette == null || ink == mInk) return;
        mInk = ink;
        int neutral = mPalette.color(WeatherIcons.NEUTRAL);
        for (int role = 0; role < mLayers.length; role++) {
            if (mLayers[role] != null && mPalette.color(role) == neutral) mLayers[role].setTint(ink);
        }
        invalidateSelf();
    }

    @Nullable private Drawable layer(@DrawableRes int res) {
        if (res == 0) return null;
        Drawable drawable = mLoader.load(res);
        if (drawable == null) return null;
        drawable = drawable.mutate();
        drawable.setAlpha(mAlpha);
        return drawable;
    }

    @Nullable public WeatherIcons.Icon icon() { return mIcon; }

    /** The loaded layer of {@code role}, null when the picture has none. */
    @Nullable Drawable layerOf(int role) { return mLayers[role]; }

    /**
     * {@code accent} put on the ink's side of the tone scale, as Material does for a primary on a
     * dark or a light surface: beside a light ink (tone 50 or more) the accent is raised to at
     * least {@link #ACCENT_TONE_ON_LIGHT_INK}, beside a dark ink lowered to at most
     * {@link #ACCENT_TONE_ON_DARK_INK}, keeping hue and chroma as far as the gamut allows
     * ({@link SchemeTone#toneShift}). An accent already on the right side is returned unchanged,
     * and alpha is the accent's own. No ground is assumed: the ink was measured against the real
     * one. Call on a colour change only, never per draw.
     */
    @ColorInt
    static int legibleAccent(@ColorInt int accent, @ColorInt int ink) {
        int opaqueAccent = accent | 0xFF000000;
        double tone = SchemeTone.tone(opaqueAccent);
        boolean lightInk = SchemeTone.tone(ink | 0xFF000000) >= INK_SIDE_TONE;
        if (lightInk ? tone >= ACCENT_TONE_ON_LIGHT_INK : tone <= ACCENT_TONE_ON_DARK_INK) {
            return accent;
        }
        int moved = SchemeTone.toneShift(opaqueAccent,
            (lightInk ? ACCENT_TONE_ON_LIGHT_INK : ACCENT_TONE_ON_DARK_INK) - tone);
        return (moved & 0x00FFFFFF) | (Color.alpha(accent) << 24);
    }

    @Override public void draw(@NonNull Canvas canvas) {
        for (Drawable layer : mLayers) if (layer != null) layer.draw(canvas);
    }

    @Override protected void onBoundsChange(@NonNull Rect bounds) {
        for (Drawable layer : mLayers) if (layer != null) layer.setBounds(bounds);
    }

    @Override public int getIntrinsicWidth() {
        for (Drawable layer : mLayers) if (layer != null) return layer.getIntrinsicWidth();
        return -1;
    }

    @Override public int getIntrinsicHeight() {
        for (Drawable layer : mLayers) if (layer != null) return layer.getIntrinsicHeight();
        return -1;
    }

    @Override public void setAlpha(int alpha) {
        mAlpha = alpha;
        for (Drawable layer : mLayers) if (layer != null) layer.setAlpha(alpha);
        invalidateSelf();
    }

    @Override public void setColorFilter(@Nullable ColorFilter colorFilter) { }

    @Override public void setTintList(@Nullable ColorStateList tint) { }

    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
