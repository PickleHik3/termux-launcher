package com.termux.app.terminal;

/**
 * What the two sliders under the Terminal effect mean to the shaders: Strength (0 to 100) scales
 * every part of the look but its shape, Curve (0 to 100) is the CRT's bend alone. The middle of
 * Strength is the look as designed. Pure arithmetic.
 */
public final class RetroTuning {

    private RetroTuning() {}

    /** The Strength the look was drawn at: every part at the amount its constant names. */
    static final int DESIGNED_STRENGTH = 50;
    /** The amount at full Strength; short of the double, where text would lose rows to the gaps. */
    static final float MOST_AMOUNT = 1.8f;
    /** The bend at full Curve. */
    static final float MOST_BEND = 0.15f;

    /** How much of each part is drawn at {@code strength}: 0 for none, 1 as designed. */
    public static float amount(int strength) {
        int s = Math.max(0, Math.min(100, strength));
        if (s <= DESIGNED_STRENGTH) return s / (float) DESIGNED_STRENGTH;
        return 1f + (s - DESIGNED_STRENGTH) * (MOST_AMOUNT - 1f) / (100 - DESIGNED_STRENGTH);
    }

    /** The barrel bend at {@code curve}: 0 for a flat screen. */
    public static float bend(int curve) {
        return Math.max(0, Math.min(100, curve)) / 100f * MOST_BEND;
    }
}
