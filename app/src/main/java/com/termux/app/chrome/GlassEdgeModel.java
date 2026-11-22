package com.termux.app.chrome;

import android.os.SystemClock;

import androidx.annotation.Nullable;

import com.termux.terminal.DebugChoice;
import com.termux.terminal.DebugSwitch;

/**
 * Experiment: how a glass surface's edge is drawn, picked by {@code debug.tl.glass_edge} so it can
 * be compared on a phone without a rebuild. Unset is today's rim (the look's band, bend, gathered
 * light and colour split).
 *
 * <p>{@code thin} is thin glass at its edge: a bevel of {@link #BEVEL_DP} through which the
 * picture just outside the outline is seen pressed together ({@link #outwardOffsetPx}) and sharp
 * (the clearer frame, where one is bound); no colour gain at the rim; a thin specular line on
 * the side facing the key light and a thin dark line, darkest on the far side
 * ({@link #specShare}, {@link #darkShare}, {@link #lineWeight}). A tilt moves the line and grows or
 * shrinks the bevel a little ({@link #TILT_BEVEL}, {@link #TILT_LINE}) instead of widening a band.
 * The face (frost, tint, veil, tone) is the same as today's.</p>
 *
 * <p>The program mirrors every function here ({@code uThinEdge}, {@code kThin*}).</p>
 */
public final class GlassEdgeModel {

    private GlassEdgeModel() {}

    /** The system property that picks the edge: unset for today's, {@code thin}. */
    public static final String PROP = "debug.tl.glass_edge";

    /** The bevel's width, dp. {@code kThinBevelDp}. */
    static final float BEVEL_DP = 3f;
    /**
     * How far out the outline's own pixel looks, as a share of the bevel: the picture across
     * {@code (1 + PULL)} bevels is pressed into one, twice as tight right at the outline.
     * {@code kThinPull}.
     */
    static final float PULL = 0.5f;
    /** How much a whole tilt lean widens the bevel on the edge rising toward the viewer (and narrows the other). {@code kThinTiltBevel}. */
    static final float TILT_BEVEL = 0.35f;
    /** How deep the lines sit, dp in from the outline. {@code kThinLineDp}. */
    static final float LINE_DP = 0.6f;
    /** The lines' half width, dp, never under {@link #LINE_MIN_PX}. {@code kThinLineWDp}. */
    static final float LINE_WIDTH_DP = 0.5f;
    static final float LINE_MIN_PX = 0.75f;
    /** How far a whole tilt lean moves the lines in (or out), as a share of their depth. {@code kThinTiltLine}. */
    static final float TILT_LINE = 0.5f;
    /** The specular line's white at its peak, facing the key light squarely. {@code kThinSpec}. */
    static final float SPEC = 0.25f;
    /**
     * The white every side's line keeps, top, bottom, sides and corners alike, so the whole
     * outline reads at rest and under any turn; the key light's lobe ({@link #SPEC}) and a turn's
     * Fresnel only add to it. {@code kThinBase}.
     */
    static final float BASE = 0.18f;
    /** The dark line's darkening at its peak, facing straight away. {@code kThinDark}. */
    static final float DARK = 0.3f;
    /** The share of the dark line every side keeps, so the outline reads crisp all round. {@code kThinDarkAll}. */
    static final float DARK_ALL = 0.35f;

    private static final DebugChoice CHOICE =
        new DebugChoice(PROP, "", DebugSwitch.SYSTEM_PROPERTIES);

    /** Whether a property value names the thin edge: {@code thin}, or {@code real}, which wears it too. */
    public static boolean isThin(@Nullable String value) {
        return "thin".equals(value) || isReal(value);
    }

    /** Whether a property value names the real slab ({@link GlassRealOptics}) over the thin edge. */
    public static boolean isReal(@Nullable String value) {
        return "real".equals(value);
    }

    /** Whether {@code debug.tl.glass_edge} picks the real slab now. */
    public static boolean realNow() {
        return isReal(CHOICE.get(SystemClock.uptimeMillis()));
    }

    /** Whether {@code debug.tl.glass_edge} picks the thin edge now. */
    public static boolean thinNow() {
        return isThin(CHOICE.get(SystemClock.uptimeMillis()));
    }

    /** The bevel's width, px, for a whole tilt lean {@code lean} (-1..1) on this edge, held at half the short side. */
    static float bevelPx(float density, float halfShortPx, float lean) {
        float l = Math.max(-1f, Math.min(1f, lean));
        return Math.min(BEVEL_DP * density * (1f + TILT_BEVEL * l), halfShortPx);
    }

    /**
     * How far out along the outline's normal a pixel {@code insidePx} in looks, px: the share
     * {@link #PULL} of the bevel at the outline, easing to 0 at the bevel's inner edge with the
     * slope of the face, so the picture is pressed together across the bevel, never folded.
     */
    static float outwardOffsetPx(float insidePx, float bevelPx) {
        float t = Math.max(0f, Math.min(1f, insidePx / Math.max(bevelPx, 1e-3f)));
        float u = 1f - t;
        return PULL * bevelPx * u * u;
    }

    /** The lines' weight at {@code insidePx}, 0..1, for a whole tilt lean {@code lean}. */
    static float lineWeight(float insidePx, float density, float lean) {
        float l = Math.max(-1f, Math.min(1f, lean));
        float centre = LINE_DP * density * (1f + TILT_LINE * l);
        float width = Math.max(LINE_WIDTH_DP * density, LINE_MIN_PX);
        float d = (Math.max(insidePx, 0f) - centre) / width;
        return (float) Math.exp(-d * d);
    }

    /** The specular line's white for an outline facing the key light by cosine {@code c}. */
    static float specShare(float c) {
        return BASE + (c > 0f ? SPEC * c * c : 0f);
    }

    /** The dark line's darkening for an outline facing the key light by cosine {@code c}. */
    static float darkShare(float c) {
        float away = c < 0f ? c * c : 0f;
        return DARK * (DARK_ALL + (1f - DARK_ALL) * away);
    }

    /**
     * One premultiplied channel {@code v} of alpha {@code a} under the lines: darkened by
     * {@code dark}, plus white {@code spec}, at line weight {@code line}; held under the alpha.
     * The same white on every channel, so the rim adds no colour of its own.
     */
    static float lit(float v, float a, float spec, float dark, float line) {
        return Math.min(a, v * (1f - dark * line) + spec * line * a);
    }
}
