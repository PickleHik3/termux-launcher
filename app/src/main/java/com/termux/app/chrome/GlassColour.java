package com.termux.app.chrome;

import androidx.annotation.NonNull;

/**
 * The glass's colour: Vibrancy (percent), with the 4x5 matrix it makes
 * ({@link GlassVibrancy#bakeMatrix}) built the first time it is asked for.
 * Immutable. One is made only when the colour changes; per-frame callers ask {@link #is} and keep
 * the one they hold, so nothing allocates at rest.
 */
public final class GlassColour {

    /** The colour that leaves the backdrop as it is. */
    public static final GlassColour NONE = new GlassColour(GlassVibrancy.NO_VIBRANCY);

    /** Vibrancy held to the control's range, 70 to 150. */
    public final int vibrancyPercent;
    private float[] mMatrix;

    private GlassColour(int vibrancyPercent) {
        this.vibrancyPercent = GlassVibrancy.clampPercent(vibrancyPercent);
    }

    @NonNull
    public static GlassColour of(int vibrancyPercent) {
        if (NONE.is(vibrancyPercent)) return NONE;
        return new GlassColour(vibrancyPercent);
    }

    /** Whether this is the colour {@code vibrancyPercent} describes. */
    public boolean is(int vibrancyPercent) {
        return this.vibrancyPercent == GlassVibrancy.clampPercent(vibrancyPercent);
    }

    /** True when the colour changes the backdrop at all. */
    public boolean changesBackdrop() {
        return vibrancyPercent != GlassVibrancy.NO_VIBRANCY;
    }

    /** The colour matrix, built once. Read only: callers never write into it. */
    @NonNull
    public synchronized float[] matrix() {
        float[] m = mMatrix;
        if (m == null) {
            m = GlassVibrancy.bakeMatrix(vibrancyPercent);
            mMatrix = m;
        }
        return m;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof GlassColour)) return false;
        GlassColour that = (GlassColour) o;
        return vibrancyPercent == that.vibrancyPercent;
    }

    @Override
    public int hashCode() {
        return vibrancyPercent;
    }
}
