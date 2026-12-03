package com.termux.app.tiling;

import androidx.annotation.NonNull;

/**
 * The liquid-glass look of a window that needs attention, pure: its arrival (amber light swelling
 * from the badge's side across the pill's glass while a short beam runs round the rounded outline,
 * then fading) and the rest it settles into (an amber wash and a thin lit rim, brightest along the
 * top). Arc-length parameterised round a rounded box, so a beam stays continuous through the
 * corners (the BorderBeam idea, docs/research/glass-realism-2026-11-22.md section 3.6). Times are
 * {@code t} in 0..1 over {@link #DURATION_MS}; {@link AttentionGlassPainter} just paints these answers.
 */
public final class AttentionGlass {

    private AttentionGlass() {}

    /** The arrival's length at normal animation speed. */
    public static final long DURATION_MS = 1400L;
    /** Laps the beam runs round the outline. */
    public static final float LAPS = 2f;
    /** The beam's length along the outline, dp, capped at {@link #BEAM_MAX_FRACTION} of it. */
    public static final float BEAM_DP = 64f;
    public static final float BEAM_MAX_FRACTION = 0.4f;
    /** Line widths, dp: the beam's crisp core and its halo; the rest rim. */
    public static final float CORE_DP = 1.5f;
    public static final float HALO_DP = 4f;
    public static final float RIM_DP = 1f;
    /** Rest alphas, 0..1: the amber wash over the glass, and the rim at its brightest (top). */
    public static final float REST_WASH = 0.22f;
    public static final float REST_RIM_TOP = 0.85f;
    public static final float REST_RIM_BOTTOM = 0.25f;
    /** The extra light at the swell's peak. */
    public static final float GLOW_PEAK = 0.5f;
    /** Beam colours: amber light, whitened at the core. */
    public static final int AMBER = WindowMarkLook.ATTENTION_FILL;
    public static final int CORE = 0xFFFFEBC2;

    private static final float SWELL_END = 0.55f;
    private static final float GLOW_PEAK_AT = 0.35f;
    private static final float WASH_IN_END = 0.6f;
    private static final float BEAM_FROM = 0.1f;
    private static final float BEAM_TO = 0.9f;

    /** Whether the arrival is still running at {@code elapsedMs}. */
    public static boolean running(long elapsedMs, long durationMs) {
        return elapsedMs >= 0L && elapsedMs < durationMs;
    }

    /** {@code elapsedMs} as 0..1 of {@code durationMs}; 1 once over or for no duration. */
    public static float progress(long elapsedMs, long durationMs) {
        if (durationMs <= 0L || elapsedMs >= durationMs) return 1f;
        return elapsedMs <= 0L ? 0f : (float) elapsedMs / durationMs;
    }

    /** How far the light has spread from the badge's side, 0..1 of its reach. */
    public static float swellRadius(float t) {
        float u = clamp01(t / SWELL_END);
        return 1f - (1f - u) * (1f - u);
    }

    /** The swell's extra light: up to {@link #GLOW_PEAK}, gone at the end. */
    public static float glowAlpha(float t) {
        t = clamp01(t);
        float shape = t < GLOW_PEAK_AT ? t / GLOW_PEAK_AT : 1f - (t - GLOW_PEAK_AT) / (1f - GLOW_PEAK_AT);
        return GLOW_PEAK * shape;
    }

    /** How much of the rest look has arrived, 0..1: it materialises by light, not alpha alone. */
    public static float restIn(float t) {
        float u = clamp01(t / WASH_IN_END);
        return u * u * (3f - 2f * u);
    }

    /** The beam's head, in laps of the outline (continuous; wrap it with {@link #boundaryPoint}). */
    public static float beamHeadLaps(float t) {
        float u = clamp01((t - BEAM_FROM) / (BEAM_TO - BEAM_FROM));
        float eased = u < 0.5f ? 4f * u * u * u : 1f - (float) Math.pow(-2f * u + 2f, 3) / 2f;
        return LAPS * eased;
    }

    /** The beam's brightness: in over the first tenth of its run, out over the last third. */
    public static float beamAlpha(float t) {
        if (t <= BEAM_FROM || t >= BEAM_TO) return 0f;
        float u = (t - BEAM_FROM) / (BEAM_TO - BEAM_FROM);
        float in = clamp01(u / 0.1f);
        float out = clamp01((1f - u) / 0.33f);
        return in * out;
    }

    /** The beam's length as a fraction of a {@code perimeter}-px outline. */
    public static float beamFraction(float perimeter, float density) {
        if (perimeter <= 0f) return 0f;
        return Math.min(BEAM_MAX_FRACTION, BEAM_DP * density / perimeter);
    }

    /** The outline of a {@code w} by {@code h} box with corner {@code r} (clamped to a capsule), px. */
    public static float perimeter(float w, float h, float r) {
        r = corner(w, h, r);
        return 2f * (w - 2f * r) + 2f * (h - 2f * r) + (float) (2.0 * Math.PI * r);
    }

    /**
     * The outline's parameter, 0..1, at the middle of its right edge: where a lap starts, on the
     * badge's side. Parameter 0 is the start of the top edge, running clockwise.
     */
    public static float rightMid(float w, float h, float r) {
        r = corner(w, h, r);
        float p = perimeter(w, h, r);
        if (p <= 0f) return 0f;
        float arc = (float) (Math.PI * r / 2f);
        return ((w - 2f * r) + arc + (h - 2f * r) / 2f) / p;
    }

    /**
     * The point at parameter {@code s} (any real; its fraction counts, so laps wrap) round the
     * outline of a {@code w} by {@code h} box with corner {@code r}, true to arc length: written
     * into {@code out} as x, y from the box's top-left.
     */
    public static void boundaryPoint(float s, float w, float h, float r, @NonNull float[] out) {
        r = corner(w, h, r);
        float p = perimeter(w, h, r);
        float d = (s - (float) Math.floor(s)) * p;
        float top = w - 2f * r;
        float side = h - 2f * r;
        float arc = (float) (Math.PI * r / 2f);
        if (d < top) { out[0] = r + d; out[1] = 0f; return; }
        d -= top;
        if (d < arc) { arcPoint(out, w - r, r, d / r - (float) (Math.PI / 2.0), r); return; }
        d -= arc;
        if (d < side) { out[0] = w; out[1] = r + d; return; }
        d -= side;
        if (d < arc) { arcPoint(out, w - r, h - r, d / r, r); return; }
        d -= arc;
        if (d < top) { out[0] = w - r - d; out[1] = h; return; }
        d -= top;
        if (d < arc) { arcPoint(out, r, h - r, d / r + (float) (Math.PI / 2.0), r); return; }
        d -= arc;
        if (d < side) { out[0] = 0f; out[1] = h - r - d; return; }
        d -= side;
        arcPoint(out, r, r, d / r + (float) Math.PI, r);
    }

    private static void arcPoint(@NonNull float[] out, float cx, float cy, float angle, float r) {
        out[0] = cx + r * (float) Math.cos(angle);
        out[1] = cy + r * (float) Math.sin(angle);
    }

    private static float corner(float w, float h, float r) {
        return Math.max(0f, Math.min(r, Math.min(w, h) / 2f));
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : Math.min(v, 1f);
    }
}
