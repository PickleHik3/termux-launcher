package com.termux.app.chrome;

import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;

import androidx.annotation.Nullable;

/**
 * The corner a glass's program draws its outline and bend round, handed to whatever glass a view
 * wears (as {@link UnderLight#apply} hands the light), so a view that changes its outline without
 * a new glass (a drag box, whose corner clamps to its size) keeps the shader on the same curve.
 */
public final class GlassCorner {

    private GlassCorner() {}

    /** A glass whose program draws a rounded outline. */
    public interface Rounded {
        /** The outline's corner radius in px; a glass keeps it across a swap of its picture. */
        void setCornerRadiusPx(float radiusPx);
    }

    /**
     * Sets the corner on every {@link Rounded} part of {@code glass}, and on the tints laid over it. Run at a
     * size change, never per frame draw.
     */
    public static void apply(@Nullable Drawable glass, float radiusPx) {
        if (glass == null) return;
        if (glass instanceof Rounded) {
            ((Rounded) glass).setCornerRadiusPx(radiusPx);
        } else if (glass instanceof GradientDrawable) {
            ((GradientDrawable) glass).setCornerRadius(radiusPx);
        } else if (glass instanceof LayerDrawable) {
            LayerDrawable layers = (LayerDrawable) glass;
            for (int i = 0; i < layers.getNumberOfLayers(); i++) apply(layers.getDrawable(i), radiusPx);
        } else if (glass instanceof DrawableWrapper) {
            apply(((DrawableWrapper) glass).getDrawable(), radiusPx);
        }
    }
}
