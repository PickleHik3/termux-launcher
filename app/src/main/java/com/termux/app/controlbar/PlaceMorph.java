package com.termux.app.controlbar;

import androidx.annotation.NonNull;

/**
 * One dock between Home and a Workspace (#489, board "Motion"), pure: the dock's geometry as a
 * function of the move's progress, so a page and the view read the same numbers. Its height runs
 * from Home's two rows ({@link #homeDp}, 120 dp) to a Workspace's one row ({@link #workspaceDp},
 * 52 dp) in {@link #HEIGHT_MS} on the emphasized curve, its bottom edge fixed; the top row rides
 * the outline's top ({@link #rowTopPx}), so the indicator pill stays where the dock's top is while
 * the app row below it is clipped away as the outline closes over it. The leaving parts fade out in
 * {@link #OUT_MS} and the arriving ones in in {@link #IN_MS}, linear; the pill's track morphs from
 * one pill's to the other's and the accent thumb travels from the lit pip to the focused one
 * ({@link #lerp}). With Animation speed off or Reduce motion on the move is a {@link #FADE_MS}
 * cross-fade in place.
 *
 * <p>The height is a two-phase number: the layout keeps {@link ControlBarPlacement#thicknessDp}
 * for each end and the morph ({@link ControlBarMorph#roomDp}) settles on it; {@link #heightDp} is
 * both ends read from one place, with a parity test. Built for the place change; the keyboard's
 * dock (#490) reads the same height function.</p>
 */
public final class PlaceMorph {

    /** The dock's height change, ms: the morph's own. */
    public static final long HEIGHT_MS = ControlBarMorph.DURATION_MS;
    /** The leaving pips and parts fade out over this, ms, linear. */
    public static final long OUT_MS = 120L;
    /** The arriving pips and parts fade in over this, ms, linear. */
    public static final long IN_MS = 160L;
    /** The cross-fade that stands in for the move with Animation speed off or Reduce motion, ms. */
    public static final long FADE_MS = PillThumb.FADE_MS;
    /** The height's and the thumb's curve. */
    @NonNull public static final CubicCurve CURVE = CubicCurve.EMPHASIZED;

    private PlaceMorph() {}

    /** Home's dock, dp: its two rows, with the A–Z row when it is a row of the card. */
    public static float homeDp(boolean azRow) {
        return ControlBarMorph.roomDp(ControlBarMorph.State.HOME, ControlBarPlacement.Place.HOME, azRow);
    }

    /** A Workspace's dock in portrait, dp: its one row (a Workspace keeps no A–Z row). */
    public static float workspaceDp() {
        ControlBarMorph.State state = ControlBarMorph.State.of(workspaceForm(),
            ControlBarPlacement.Place.WORKSPACE, false);
        return ControlBarMorph.roomDp(state, ControlBarPlacement.Place.WORKSPACE, false);
    }

    /** The form a Workspace's dock stands in on a portrait phone, keyboard down. */
    @NonNull
    static ControlBarForm workspaceForm() {
        return ControlBarForm.of(false, false, false, true, false);
    }

    /**
     * The dock's height at {@code progress} (0 Home, 1 the Workspace, held inside) of the move's
     * time, dp, on {@link #CURVE}.
     */
    public static float heightDp(float progress, boolean azRow) {
        return lerp(homeDp(azRow), workspaceDp(), CURVE.at(progress));
    }

    /** A height {@code progress} of the move's time from {@code fromPx} to {@code toPx}, on {@link #CURVE}. */
    public static float heightPx(float fromPx, float toPx, float progress) {
        return lerp(fromPx, toPx, CURVE.at(progress));
    }

    /** The move's time fraction {@code elapsedMs} in, 0..1. */
    public static float progress(long elapsedMs, boolean fade) {
        long total = fade ? FADE_MS : HEIGHT_MS;
        return fraction(elapsedMs, total);
    }

    /** Whether the move still runs {@code elapsedMs} in; it repaints only while it does. */
    public static boolean runningAt(long elapsedMs, boolean fade) {
        return elapsedMs >= 0L && elapsedMs < (fade ? FADE_MS : HEIGHT_MS);
    }

    /** The leaving parts' opacity {@code elapsedMs} in: 1 to 0 over {@link #OUT_MS} (or the fade). */
    public static float leavingAlpha(long elapsedMs, boolean fade) {
        return 1f - fraction(elapsedMs, fade ? FADE_MS : OUT_MS);
    }

    /** The arriving parts' opacity {@code elapsedMs} in: 0 to 1 over {@link #IN_MS} (or the fade). */
    public static float arrivingAlpha(long elapsedMs, boolean fade) {
        return fraction(elapsedMs, fade ? FADE_MS : IN_MS);
    }

    /**
     * The top of the dock's rows in the view, px: the outline's top, {@code outlinePx} up from the
     * bottom of bounds {@code boundsPx} tall. Each state's rows stand from its room's top.
     */
    public static float rowTopPx(float boundsPx, float outlinePx) {
        return Math.max(0f, boundsPx - Math.max(0f, Math.min(outlinePx, boundsPx)));
    }

    /**
     * The pill's track or thumb {@code progress} of the move's time from {@code from} to
     * {@code to} (each left, top, right, bottom), on {@link #CURVE}, into {@code out}.
     */
    public static void lerp(@NonNull float[] from, @NonNull float[] to, float progress, @NonNull float[] out) {
        float t = CURVE.at(progress);
        for (int i = 0; i < 4; i++) out[i] = lerp(from[i], to[i], t);
    }

    /** A rounded shape's corner for a rect {@code w} by {@code h}: a capsule's, a disc's when square. */
    public static float cornerPx(float w, float h) {
        return Math.max(0f, Math.min(w, h)) / 2f;
    }

    /**
     * Home's pages pill on {@code strip} from {@code stripStart}, in the band {@code bandFrom} to
     * {@code bandTo}, with its thumb at {@code slot}: the track and the thumb into {@code track}
     * and {@code thumb}. A strip longer than {@code roomPx} is scrolled by {@code scrollPx}
     * ({@link PageRowScroll}). False when it draws no pill or no thumb, or its thumb is scrolled away.
     */
    public static boolean pagesPill(@NonNull MarkStrip strip, float stripStart, float roomPx, float scrollPx,
                                    float bandFrom, float bandTo, float slot, float density, @NonNull float[] track, @NonNull float[] thumb,
                                    @NonNull float[] scratch2) {
        int count = strip.count();
        if (count <= 0 || slot < 0f) return false;
        float height = PageSegments.heightPx(bandTo - bandFrom, density);
        float top = PageSegments.top((bandFrom + bandTo) / 2f, height);
        PageSegments.track(stripStart, stripStart + Math.min(strip.packedLength(), roomPx), top, height, track);
        PillThumb.edges(strip, slot, scratch2);
        float origin = stripStart - scrollPx;
        PageSegments.litFill(origin + scratch2[0], origin + scratch2[1], top, height, density, thumb);
        return thumb[0] >= track[0] && thumb[2] <= track[2];
    }

    /**
     * A Workspace's window pips on {@code strip} (a row's), as {@link #pagesPill}: the track behind
     * the first {@code count} pips and the lit window's fill ({@link WindowPips#lit}). False with no
     * pips, none lit, or cards, which wear no fill.
     */
    public static boolean windowPill(@NonNull MarkStrip strip, int count, float stripStart, float bandFrom,
                                     float bandTo, int lit, float density, @NonNull float[] track,
                                     @NonNull float[] thumb) {
        int n = Math.min(strip.count(), count);
        if (n <= 0 || lit < 0 || lit >= n) return false;
        float height = PageSegments.heightPx(bandTo - bandFrom, density);
        float top = PageSegments.top((bandFrom + bandTo) / 2f, height);
        PageSegments.track(stripStart + strip.cellStart(0), stripStart + strip.cellEnd(n - 1), top, height,
            track);
        // Cards wear no accent plate: there is no thumb to move.
        if (WindowPips.form(strip.cellWidth(), bandTo - bandFrom, density) == WindowPips.Form.CARD) return false;
        WindowPips.lit(stripStart + strip.cellStart(lit), stripStart + strip.cellEnd(lit), top, height,
            density, thumb);
        return true;
    }

    private static float fraction(long elapsedMs, long totalMs) {
        if (totalMs <= 0L || elapsedMs >= totalMs) return 1f;
        if (elapsedMs <= 0L) return 0f;
        return elapsedMs / (float) totalMs;
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }
}
