package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;

import com.termux.app.launcher.icon.AppDeckGeometry;

/**
 * What the bar draws the launcher's own entries with: bare glyphs, white in the icon store, that
 * take the bar's ink as they are drawn ({@link com.termux.app.launcher.LauncherEntries#wearsGlyph}).
 * The picture itself is left alone: the store and the deck's art share it with other surfaces.
 */
final class GlyphInk {

    /** For the glyph's rendered art. */
    @NonNull final Paint icon = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    /** For the reflection under it. */
    @NonNull final Paint reflection = new Paint(Paint.FILTER_BITMAP_FLAG);
    private int mInk;

    GlyphInk() {
        reflection.setAlpha(Math.round(255f * AppDeckGeometry.REFLECTION_ALPHA));
    }

    /** The ink from now on. */
    void set(@ColorInt int ink) {
        if (ink == mInk && icon.getColorFilter() != null) return;
        mInk = ink;
        PorterDuffColorFilter inked = new PorterDuffColorFilter(ink, PorterDuff.Mode.SRC_IN);
        icon.setColorFilter(inked);
        reflection.setColorFilter(inked);
    }

    /** {@code glyph}, a plain icon with no rendered art, in the ink, within its bounds. */
    void draw(@NonNull Canvas canvas, @NonNull Drawable glyph) {
        android.graphics.Rect at = glyph.getBounds();
        int saved = canvas.saveLayer(at.left, at.top, at.right, at.bottom, icon);
        glyph.draw(canvas);
        canvas.restoreToCount(saved);
    }
}
