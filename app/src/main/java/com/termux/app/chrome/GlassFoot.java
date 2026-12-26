package com.termux.app.chrome;

import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;

import androidx.annotation.Nullable;

/**
 * How much of a glass's foot another surface covers, handed to whatever glass a view wears (as {@link GlassTop} hands
 * its top): the part of Docked's one sheet that runs on below the bar, which the keyboard rises over with a bed of
 * its own.
 */
public final class GlassFoot {

    private GlassFoot() {}

    /** A glass whose lowest part can belong to the surface over it. */
    public interface Footed {
        /** The foot's height in px up from the bounds' bottom, and the share of it covered, 0 to 1. */
        void setGlassFoot(int footPx, float covered);
    }

    /** Sets the foot on {@code glass}; cheap where nothing moved. */
    public static void apply(@Nullable Drawable glass, int footPx, float covered) {
        if (glass instanceof Footed) ((Footed) glass).setGlassFoot(footPx, covered);
        else if (glass instanceof DrawableWrapper) apply(((DrawableWrapper) glass).getDrawable(), footPx, covered);
    }
}
