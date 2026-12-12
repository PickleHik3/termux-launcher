package com.termux.app.tiling;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

/**
 * A push drag's look, worked out as it begins (ADR 0019's preview, for bays): the drag's state is
 * sampled at its ends, at home and where it began, and each move reads every window of the bay
 * between two samples. Between them each edge of each window moves in a straight line, so the
 * frames are moved and cut (or grown) by translation and outline alone: nothing is allocated or
 * laid out per move, and the release lays out once ({@link Bays.Drag#to}).
 *
 * <p>Rectangles are in strip coordinates, as the layout places the frames.
 */
public final class PushPreview {

    /** The bay's windows, in the order of the samples' rows. */
    @NonNull public final long[] ids;
    /** Whether the edge moves sideways (between side-by-side windows) or up and down. */
    public final boolean sideways;
    @NonNull private final float[] travels;
    /** [sample][window * 4 + (left, top, width, height)]. */
    @NonNull private final float[][] rects;
    @NonNull private final float[] centres;
    private final float minTravel;
    private final float maxTravel;
    private final float homeTravel;
    private final int origin;

    private PushPreview(@NonNull long[] ids, boolean sideways, @NonNull float[] travels, @NonNull float[][] rects,
                        @NonNull float[] centres, float minTravel, float maxTravel, float homeTravel, int origin) {
        this.ids = ids;
        this.sideways = sideways;
        this.travels = travels;
        this.rects = rects;
        this.centres = centres;
        this.minTravel = minTravel;
        this.maxTravel = maxTravel;
        this.homeTravel = homeTravel;
        this.origin = origin;
    }

    /** The plan of {@code drag}, which began on {@code state} laid out in {@code metrics}. */
    @NonNull
    public static PushPreview of(@NonNull Windows.Drag drag, @NonNull Windows.State state, @NonNull Windows.Metrics metrics) {
        Windows.Edge edge = drag.edge();
        float min = drag.minTravel();
        float max = drag.maxTravel();
        float home = Math.max(min, Math.min(max, drag.homeTravel()));
        List<Float> samples = new ArrayList<>();
        for (float d : new float[] {min, home, 0f, max}) {
            boolean seen = false;
            for (float s : samples) seen |= Math.abs(s - d) < 0.01f;
            if (!seen) samples.add(d);
        }
        java.util.Collections.sort(samples);
        long[] ids = state.windows.get(edge.window).panes();
        float[] travels = new float[samples.size()];
        float[][] rects = new float[samples.size()][ids.length * 4];
        float[] centres = new float[samples.size()];
        int origin = 0;
        for (int k = 0; k < samples.size(); k++) {
            float d = samples.get(k);
            travels[k] = d;
            if (Math.abs(d) < 0.01f) origin = k;
            Windows.Arranged arranged = Windows.arrange(d == 0f ? state : drag.to(d), metrics);
            for (Windows.Placed p : arranged.placed) {
                for (int i = 0; i < ids.length; i++) {
                    if (ids[i] != p.id) continue;
                    rects[k][i * 4] = p.left;
                    rects[k][i * 4 + 1] = p.top;
                    rects[k][i * 4 + 2] = p.right - p.left;
                    rects[k][i * 4 + 3] = p.bottom - p.top;
                }
            }
            for (Windows.Edge e : arranged.edges) {
                if (e.window == edge.window && java.util.Arrays.equals(e.path, edge.path)) {
                    centres[k] = edge.horizontal ? (e.top + e.bottom) / 2f : (e.left + e.right) / 2f;
                }
            }
        }
        return new PushPreview(ids, !edge.horizontal, travels, rects, centres, min, max, home, origin);
    }

    /** The finger's travel along the edge ({@code dx} or {@code dy}) as the edge may follow it. */
    public float delta(float dx, float dy) {
        float d = sideways ? dx : dy;
        return Math.max(minTravel, Math.min(maxTravel, d));
    }

    public int count() {
        return ids.length;
    }

    public float leftAt(int i, float d) {
        return at(i * 4, d);
    }

    public float topAt(int i, float d) {
        return at(i * 4 + 1, d);
    }

    public float widthAt(int i, float d) {
        return at(i * 4 + 2, d);
    }

    public float heightAt(int i, float d) {
        return at(i * 4 + 3, d);
    }

    /** The most window {@code i} grows past its size as the drag began, px: how far past its bounds it may be drawn. */
    public float maxGrowth(int i) {
        float most = 0f;
        for (float[] r : rects) {
            most = Math.max(most, r[i * 4 + 2] - rects[origin][i * 4 + 2]);
            most = Math.max(most, r[i * 4 + 3] - rects[origin][i * 4 + 3]);
        }
        return most;
    }

    /** The edge's middle across it after a travel of {@code d}. */
    public float centreAt(float d) {
        int k = segment(d);
        if (travels.length == 1) return centres[0];
        float t = (d - travels[k]) / (travels[k + 1] - travels[k]);
        return centres[k] + (centres[k + 1] - centres[k]) * t;
    }

    /** Whether a travel of {@code d} leaves the anchored window at its home. */
    public boolean atHome(float d) {
        return Math.abs(d - homeTravel) < 1f;
    }

    private float at(int column, float d) {
        if (travels.length == 1) return rects[0][column];
        int k = segment(d);
        float t = (d - travels[k]) / (travels[k + 1] - travels[k]);
        return rects[k][column] + (rects[k + 1][column] - rects[k][column]) * t;
    }

    /** The sample before {@code d}: its segment runs to the next one. */
    private int segment(float d) {
        int k = 0;
        while (k < travels.length - 2 && d > travels[k + 1]) k++;
        return k;
    }
}
