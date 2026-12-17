package com.termux.app.launcher.popup;

import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;

/**
 * A monochrome glyph tinted a theme ink (a menu row's icon, check or chevron): a popup that
 * re-inks its text where it stands ({@link PopupGlass}) re-inks it with it. Coloured artwork beside
 * text (a shortcut's icon, a weather glyph, a legend's dot) is not one, and keeps its colours.
 */
public final class ThemeGlyph extends DrawableWrapper {

    @ColorInt private final int mThemeInk;
    @ColorInt private int mWorn;

    public ThemeGlyph(@NonNull Drawable glyph, @ColorInt int themeInk) {
        super(glyph);
        mThemeInk = themeInk;
        mWorn = themeInk;
        glyph.setTint(themeInk);
    }

    /** The theme's ink it was tinted. */
    @ColorInt
    public int themeInk() {
        return mThemeInk;
    }

    /** The ink it wears now. */
    @ColorInt
    public int worn() {
        return mWorn;
    }

    /** Wears {@code ink} in place of its theme's. */
    void wear(@ColorInt int ink) {
        if (ink == mWorn) return;
        mWorn = ink;
        Drawable glyph = getDrawable();
        if (glyph != null) glyph.setTint(ink);
        invalidateSelf();
    }
}
