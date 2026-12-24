package com.termux.app.chrome;

import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.LayerDrawable;

import androidx.annotation.Nullable;

/**
 * How far below its bounds a glass's top edge is drawn, handed to whatever glass a view wears (as
 * {@link GlassCorner} hands the corner). A view that grows or shrinks without a layout, by cutting
 * its outline inside bounds that stand still (the Dock changing rows), moves the rim along with
 * the cut; the rim would otherwise stay at the bounds' top, outside what shows.
 */
public final class GlassTop {

    private GlassTop() {}

    /** A glass that draws a rim round its bounds. */
    public interface Topped {
        /** The rim's top edge in px below the bounds' own; a glass keeps it across a swap of its picture. */
        void setGlassTopPx(int topPx);
    }

    /** Sets the top on every {@link Topped} part of {@code glass}; cheap where nothing moved. */
    public static void apply(@Nullable Drawable glass, int topPx) {
        if (glass instanceof Topped) {
            ((Topped) glass).setGlassTopPx(topPx);
        } else if (glass instanceof LayerDrawable) {
            LayerDrawable layers = (LayerDrawable) glass;
            for (int i = 0; i < layers.getNumberOfLayers(); i++) apply(layers.getDrawable(i), topPx);
        } else if (glass instanceof DrawableWrapper) {
            apply(((DrawableWrapper) glass).getDrawable(), topPx);
        }
    }
}
