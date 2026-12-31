package com.termux.app.chrome;

import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.LayerDrawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * How much of a glass's own colour is laid over its picture, handed to whatever glass a view wears (as
 * {@link GlassEdge} hands the edge). A bar dressed as a see-through piece of equipment ({@link RetroCaseSkin}) is
 * coloured by that alone: its own tint under it would make the two together nearly solid.
 */
public final class GlassWash {

    private GlassWash() {}

    /** A glass that colours the picture it stands on. */
    public interface Washed {
        /** The share of its tint and light it lays, 1 at rest. */
        void setWash(float share);
    }

    /** Sets it on every {@link Washed} part of {@code glass}; cheap where nothing moved. */
    public static void apply(@Nullable Drawable glass, float share) {
        if (glass instanceof Washed) {
            ((Washed) glass).setWash(share);
        } else if (glass instanceof LayerDrawable) {
            LayerDrawable layers = (LayerDrawable) glass;
            for (int i = 0; i < layers.getNumberOfLayers(); i++) apply(layers.getDrawable(i), share);
        } else if (glass instanceof DrawableWrapper) {
            apply(((DrawableWrapper) glass).getDrawable(), share);
        }
    }

    /** A surface's layers, of which the first two are its tint and its light. */
    static final class Layers extends LayerDrawable implements Washed {
        private float mShare = 1f;

        Layers(@NonNull Drawable[] layers) {
            super(layers);
        }

        @Override
        public void setWash(float share) {
            if (share == mShare) return;
            mShare = share;
            int alpha = Math.round(255f * share);
            getDrawable(0).setAlpha(alpha);
            getDrawable(1).setAlpha(alpha);
        }
    }
}
