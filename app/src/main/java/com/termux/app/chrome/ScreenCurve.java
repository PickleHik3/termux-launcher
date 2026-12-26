package com.termux.app.chrome;

import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.LayerDrawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The CRT's bend on a pane's glass: the picture behind the glass is curved by the map the pane's
 * text is ({@link com.termux.app.terminal.ScreenBend}), so text and wallpaper are one picture on
 * one tube. The slab itself does not bend: its outline, rim, tint and grain stay, as a tube's
 * frame does.
 *
 * <p>The map goes on past its rect without a break, so glass that carries the pane's on (a bare
 * window's, round the screen) takes the same rect in its own px and meets the pane's with no seam.
 */
public final class ScreenCurve {

    private ScreenCurve() {}

    /** A glass whose picture can be curved; it keeps the curve across a re-dress. */
    public interface Curved {
        /**
         * Curves the picture by {@code bend} over the rect {@code left, top, right, bottom} in this
         * glass's own px; a bend of 0 is a flat picture.
         */
        void setScreenCurve(float bend, float left, float top, float right, float bottom);
    }

    /**
     * Curves every part of {@code glass} that can be, through the layers and wrappers a glass stack
     * is built of. Run when the curve or its rect moves, and on a glass just made.
     */
    public static void apply(@Nullable Drawable glass, float bend, @NonNull float[] rect) {
        if (glass instanceof Curved) {
            ((Curved) glass).setScreenCurve(bend, rect[0], rect[1], rect[2], rect[3]);
        } else if (glass instanceof LayerDrawable) {
            LayerDrawable layers = (LayerDrawable) glass;
            for (int i = 0; i < layers.getNumberOfLayers(); i++) apply(layers.getDrawable(i), bend, rect);
        } else if (glass instanceof DrawableWrapper) {
            apply(((DrawableWrapper) glass).getDrawable(), bend, rect);
        }
    }
}
