package com.termux.app.chrome;

import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.LayerDrawable;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The light beneath a glass slab (ADR 0033, amendment 2026-12-03): a lamp under the slab whose light
 * runs nearly flat along its underside. A ray from the eye through the flat face goes straight down
 * and never meets it; through the edge's lens zone the Snell bend leans the ray over, and the share
 * of the lamp it meets in place of the ground is its lean, as a share of the steepest lean the index
 * allows, to the power {@link #LEAN_POWER}. {@link GlassRefraction}'s program draws it; the focused
 * window lights it ({@code tiling.desktop.FocusRim}).
 *
 * <p>Values only, plus {@link #apply}, which hands a light to whatever glass a view wears.</p>
 */
public final class UnderLight {

    private UnderLight() {}

    /**
     * The power of the lean the lamp's seen share follows: the program's {@code kUnderPow}. The
     * lamp runs so flat that only a ray leaning nearly as far as the index allows meets much of
     * it: the bevel standing up in the outermost dp or two of the lens zone, not the zone's
     * gentle inner part (pong 2026-12-04: at 1 the light reached about 40 px in).
     */
    public static final float LEAN_POWER = 3f;

    /**
     * The lamp's radiance against the ground it replaces, in linear light: the program's
     * {@code kUnderRadiance}. 1 is the accent's own colour where the ray meets the whole lamp,
     * still brighter than a dark ground; a quiet light, not a neon one (pong 2026-12-04: 1.6).
     */
    public static final float LAMP_RADIANCE = 1f;

    /** A glass that can be lit from beneath; it keeps the light across a re-dress. */
    public interface Lit {
        /**
         * The lamp in {@code colour} (sRGB) at {@code strength} 0..1; 0 puts it out. Answers
         * whether this glass draws the light: its program runs and samples a backdrop.
         */
        boolean setUnderLight(@ColorInt int colour, float strength);

        /**
         * Tells {@code listener} when this glass changes whether it draws the light on its own (a
         * swap of the picture it shows), never per frame; null clears it. A glass that never swaps
         * has nothing to tell.
         */
        default void setOnLightsChanged(@Nullable Runnable listener) {}
    }

    /**
     * The program's {@code uUnder}: the lamp's colour in linear light (rgb) and its strength (w),
     * all 0 for a lamp that is out. Written into {@code out}, four floats.
     */
    public static void uniform(@ColorInt int colour, float strength, @NonNull float[] out) {
        float k = Math.max(0f, Math.min(1f, strength));
        if (!(k > 0f)) {
            out[0] = 0f;
            out[1] = 0f;
            out[2] = 0f;
            out[3] = 0f;
            return;
        }
        out[0] = toLinear((colour >> 16) & 0xFF);
        out[1] = toLinear((colour >> 8) & 0xFF);
        out[2] = toLinear(colour & 0xFF);
        out[3] = k;
    }

    /**
     * How much of the lamp a ray leaning {@code lean} (0 straight down, 1 the steepest the index
     * allows) sees in place of the ground, at {@code strength}: the program's mix weight.
     */
    public static float seenShare(float lean, float strength) {
        float l = Math.max(0f, Math.min(1f, lean));
        float k = Math.max(0f, Math.min(1f, strength));
        return (float) Math.pow(l, LEAN_POWER) * k;
    }

    /**
     * One linear channel of what a ray leaning {@code lean} sees: {@code ground} taken toward the
     * lamp's {@code lamp} times {@link #LAMP_RADIANCE} by {@link #seenShare}. The program's mix.
     */
    public static float seenLevel(float ground, float lamp, float lean, float strength) {
        float share = seenShare(lean, strength);
        return ground + (lamp * LAMP_RADIANCE - ground) * share;
    }

    /**
     * The lean of the ray seen {@code insidePx} in from the outline through {@code slab}'s lens
     * zone {@code wPx} wide and {@code tPx} thick, at its own index: the bend's travel as a share
     * of the steepest the index allows ({@code T sqrt(n² - 1)}), 0 on the face. The program's
     * {@code lean} (green, the slab's own index).
     */
    static float leanAt(@NonNull GlassSlab slab, float insidePx, float wPx, float tPx) {
        if (!(tPx > 0f)) return 0f;
        float bound = tPx * (float) Math.sqrt(slab.ior * slab.ior - 1f);
        return Math.min(1f, slab.shiftPx(insidePx, wPx, tPx, slab.ior) / bound);
    }

    /** An sRGB channel 0..255 in linear light, 0..1. */
    static float toLinear(int channel) {
        float c = Math.max(0, Math.min(255, channel)) / 255f;
        return c <= 0.04045f ? c / 12.92f : (float) Math.pow((c + 0.055f) / 1.055f, 2.4f);
    }

    /** Hands {@code listener} (or null to clear it) to every {@link Lit} part of {@code glass}. */
    public static void watch(@Nullable Drawable glass, @Nullable Runnable listener) {
        if (glass == null) return;
        if (glass instanceof Lit) {
            ((Lit) glass).setOnLightsChanged(listener);
        } else if (glass instanceof LayerDrawable) {
            LayerDrawable layers = (LayerDrawable) glass;
            for (int i = 0; i < layers.getNumberOfLayers(); i++) watch(layers.getDrawable(i), listener);
        } else if (glass instanceof DrawableWrapper) {
            watch(((DrawableWrapper) glass).getDrawable(), listener);
        }
    }

    /**
     * Lights {@code glass} from beneath: every part of it that can be lit ({@link Lit}) takes the
     * lamp, through the layers and wrappers a glass stack is built of. A glass with no such part
     * (a flat tint, a picture drawn without the program) shows nothing. Run at a cue change or a
     * re-dress, never per frame. Answers whether it reached a {@link Lit} part that draws the light;
     * when it did not, whoever asked must show the focus cue another way.
     */
    public static boolean apply(@Nullable Drawable glass, @ColorInt int colour, float strength) {
        if (glass == null) return false;
        if (glass instanceof Lit) return ((Lit) glass).setUnderLight(colour, strength);
        if (glass instanceof LayerDrawable) {
            LayerDrawable layers = (LayerDrawable) glass;
            boolean draws = false;
            for (int i = 0; i < layers.getNumberOfLayers(); i++) {
                if (apply(layers.getDrawable(i), colour, strength)) draws = true;
            }
            return draws;
        }
        if (glass instanceof DrawableWrapper) {
            return apply(((DrawableWrapper) glass).getDrawable(), colour, strength);
        }
        return false;
    }
}
