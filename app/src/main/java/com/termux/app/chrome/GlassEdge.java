package com.termux.app.chrome;

import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.LayerDrawable;

import androidx.annotation.Nullable;

/**
 * How far a glass's edge stands outside its bounds, handed to whatever glass a view wears (as
 * {@link GlassCorner} hands the corner). A bare window's glass has none, its edges pushed past the
 * screen ({@link GlassRefraction#rimRect}); a pane that turns framed, or bare, in one motion has it
 * come in, or go out, with that motion.
 */
public final class GlassEdge {

    private GlassEdge() {}

    /** The glass wears the edge its own seams say. */
    public static final float AS_DRESSED = -1f;

    /** A glass bent and lit along its edge. */
    public interface Edged {
        /** 0 for an edge on the bounds, 1 for one wholly past them on every side; {@link #AS_DRESSED} at rest. */
        void setEdgeOut(float share);
    }

    /** Sets it on every {@link Edged} part of {@code glass}; cheap where nothing moved. */
    public static void apply(@Nullable Drawable glass, float share) {
        if (glass instanceof Edged) {
            ((Edged) glass).setEdgeOut(share);
        } else if (glass instanceof LayerDrawable) {
            LayerDrawable layers = (LayerDrawable) glass;
            for (int i = 0; i < layers.getNumberOfLayers(); i++) apply(layers.getDrawable(i), share);
        } else if (glass instanceof DrawableWrapper) {
            apply(((DrawableWrapper) glass).getDrawable(), share);
        }
    }
}
