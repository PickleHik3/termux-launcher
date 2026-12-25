package com.termux.app.chrome;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.function.BooleanSupplier;

/**
 * What a pane wears on its way between two glasses, a Float's and a tile's: the tile's whole, and the
 * Float's over it as much as the pane still is one ({@link #apply}). The two never swap in one frame.
 */
public final class GlassBetween extends LayerDrawable implements UnderLight.Lit {

    private static final int TILE = 0;
    private static final int FLOAT = 1;

    /** Whether the Float's glass has a picture of its own now; without one the two are the same tint. */
    @NonNull private final BooleanSupplier mCovers;
    private float mFloats = 1f;

    /** {@code tile} may be null where a tile wears nothing. */
    public GlassBetween(@Nullable Drawable tile, @NonNull Drawable floating, @NonNull BooleanSupplier covers) {
        super(new Drawable[] {tile == null ? new ColorDrawable(Color.TRANSPARENT) : tile, floating});
        mCovers = covers;
    }

    /** {@code glass}, when it is one of these, shows {@code floats}, 0 to 1, of the Float's glass. */
    public static void apply(@Nullable Drawable glass, float floats) {
        if (!(glass instanceof GlassBetween)) return;
        GlassBetween between = (GlassBetween) glass;
        float share = Math.max(0f, Math.min(1f, floats));
        if (between.mFloats == share) return;
        between.mFloats = share;
        between.invalidateSelf();
    }

    /** How much of the Float's glass shows. */
    public float floats() {
        return mCovers.getAsBoolean() ? mFloats : 0f;
    }

    /** Only a tile's glass is lit from beneath: a Float wears its own rim. */
    @Override
    public boolean setUnderLight(int colour, float strength) {
        return UnderLight.apply(getDrawable(TILE), colour, strength);
    }

    @Override
    public void setOnLightsChanged(@Nullable Runnable listener) {
        UnderLight.watch(getDrawable(TILE), listener);
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        float floats = floats();
        // A Float's glass covers: it alone shows at first, and what fades it in or out leaves the tile's as it is.
        if (floats < 1f) getDrawable(TILE).draw(canvas);
        if (floats <= 0f) return;
        Drawable floating = getDrawable(FLOAT);
        if (floats >= 1f) {
            floating.draw(canvas);
            return;
        }
        Rect bounds = getBounds();
        int save = canvas.saveLayerAlpha(bounds.left, bounds.top, bounds.right, bounds.bottom,
            Math.round(255f * floats));
        floating.draw(canvas);
        canvas.restoreToCount(save);
    }
}
