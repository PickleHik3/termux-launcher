package com.termux.app.tiling;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

/**
 * A push drag's look, worked out as it begins (ADR 0019's preview, for windows): the drag's state is
 * sampled over its whole travel, and each move reads every pane and every gap of the window between
 * two samples. The samples stand at the drag's ends, at home, where it began, and wherever between
 * them something stops moving in a straight line (a pane reaching its least size, a push meeting its
 * part's edge), so the frames are moved and cut (or grown) by translation and outline alone: nothing is
 * allocated or laid out per move, and the release lays out once ({@link Windows.Drag#to}) where the
 * last move left them.
 *
 * <p>Rectangles are in strip coordinates, as the layout places the frames.
 */
public final class PushPreview {

    /** Numbers per pane: left, top, width, height, then where it may show (left, top, right, bottom). */
    private static final int PANE = 8;
    /** Numbers per gap: the middle of what shows of it (along it, across it) and how long that is. */
    private static final int GAP = 3;
    private static final int ACROSS = 1;
    /** Each gap's two sides, as rows of this plan's panes; reused by every move ({@link GapFaces}). */
    @NonNull private final int[][] mFirsts;
    @NonNull private final int[][] mSeconds;
    @NonNull private final float[][] mFirstShown;
    @NonNull private final float[][] mSecondShown;
    @NonNull private final float[][] mFaces;
    @NonNull private final boolean[] mFlat;
    /** How far a straight line between two samples may stand off the layout, px. */
    private static final float SLACK_PX = 0.5f;
    /** How often a stretch between two samples is halved looking for a bend. */
    private static final int DEPTH = 9;
    /** The most samples a plan takes, whatever the layout. */
    private static final int MOST = 64;

    /** The window's panes, in the order of the samples' rows. */
    @NonNull public final long[] ids;
    /** Whether the edge moves sideways (between side-by-side panes) or up and down. */
    public final boolean sideways;
    /** The window, the place of its first gap among the page's edges, and which of its gaps is dragged. */
    public final int window;
    private final int mFirstEdge;
    private final int mDragged;
    private final int mGaps;
    @NonNull private final float[] travels;
    /** [sample][the panes' numbers, then the gaps']. */
    @NonNull private final float[][] rows;
    private final float minTravel;
    private final float maxTravel;
    private final float homeTravel;
    private final int origin;

    private PushPreview(@NonNull long[] ids, @NonNull Windows.Edge edge, int firstEdge, int dragged, @NonNull List<Windows.Edge> gaps,
                        @NonNull float[] travels, @NonNull float[][] rows, float minTravel, float maxTravel,
                        float homeTravel, int origin) {
        this.ids = ids;
        this.sideways = !edge.horizontal;
        this.window = edge.window;
        mFirstEdge = firstEdge;
        mDragged = dragged;
        mGaps = gaps.size();
        mFirsts = new int[mGaps][];
        mSeconds = new int[mGaps][];
        mFirstShown = new float[mGaps][];
        mSecondShown = new float[mGaps][];
        mFaces = new float[mGaps][];
        mFlat = new boolean[mGaps];
        for (int g = 0; g < mGaps; g++) {
            Windows.Edge e = gaps.get(g);
            mFirsts[g] = rowsOf(ids, e.firstIds);
            mSeconds[g] = rowsOf(ids, e.secondIds);
            mFirstShown[g] = new float[e.firstIds.length * 4];
            mSecondShown[g] = new float[e.secondIds.length * 4];
            mFaces[g] = new float[e.handles() * 2];
            mFlat[g] = e.horizontal;
        }
        this.travels = travels;
        this.rows = rows;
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
        long[] ids = state.windows.get(edge.window).panes();
        int first = -1;
        List<Windows.Edge> own = new ArrayList<>();
        int dragged = 0;
        List<Windows.Edge> edges = Windows.arrange(state, metrics).edges;
        for (int i = 0; i < edges.size(); i++) {
            Windows.Edge e = edges.get(i);
            if (e.window != edge.window) continue;
            if (first < 0) first = i;
            if (java.util.Arrays.equals(e.path, edge.path)) dragged = own.size();
            own.add(e);
        }
        int gaps = own.size();
        List<Float> ends = new ArrayList<>();
        for (float d : new float[] {min, home, 0f, max}) {
            boolean seen = false;
            for (float s : ends) seen |= Math.abs(s - d) < 0.01f;
            if (!seen) ends.add(d);
        }
        java.util.Collections.sort(ends);
        List<Float> samples = new ArrayList<>();
        List<float[]> rows = new ArrayList<>();
        for (int k = 0; k < ends.size(); k++) {
            float d = ends.get(k);
            float[] row = row(drag, state, metrics, ids, edge.window, gaps, d);
            if (k > 0) bends(drag, state, metrics, ids, edge.window, gaps, samples, rows, d, row, DEPTH);
            samples.add(d);
            rows.add(row);
        }
        float[] travels = new float[samples.size()];
        int origin = 0;
        for (int k = 0; k < travels.length; k++) {
            travels[k] = samples.get(k);
            if (Math.abs(travels[k]) < 0.01f) origin = k;
        }
        return new PushPreview(ids, edge, Math.max(0, first), dragged, own, travels, rows.toArray(new float[0][]), min,
            max, home, origin);
    }

    /** Adds the samples between the last one and ({@code to}, {@code end}) that a straight line would miss. */
    private static void bends(@NonNull Windows.Drag drag, @NonNull Windows.State state, @NonNull Windows.Metrics metrics,
                              @NonNull long[] ids, int window, int gaps, @NonNull List<Float> samples,
                              @NonNull List<float[]> rows, float to, @NonNull float[] end, int depth) {
        float from = samples.get(samples.size() - 1);
        if (depth == 0 || to - from < 2f || samples.size() >= MOST) return;
        float[] start = rows.get(rows.size() - 1);
        float mid = (from + to) / 2f;
        float[] row = row(drag, state, metrics, ids, window, gaps, mid);
        boolean straight = true;
        // Two points inside: a bend symmetrical about the middle would pass at the middle alone.
        float third = from + (to - from) / 3f;
        float[] other = row(drag, state, metrics, ids, window, gaps, third);
        int panes = ids.length * PANE;
        for (int i = 0; i < row.length && straight; i++) {
            // On whole pixels, so never quite straight; the panes beside the gap show its bends.
            if (i >= panes && (i - panes) % GAP == ACROSS) continue;
            straight = Math.abs((start[i] + end[i]) / 2f - row[i]) <= SLACK_PX
                && Math.abs(start[i] + (end[i] - start[i]) / 3f - other[i]) <= SLACK_PX;
        }
        if (straight) return;
        bends(drag, state, metrics, ids, window, gaps, samples, rows, mid, row, depth - 1);
        samples.add(mid);
        rows.add(row);
        bends(drag, state, metrics, ids, window, gaps, samples, rows, to, end, depth - 1);
    }

    /** The window's panes and gaps after a travel of {@code d}. */
    @NonNull
    private static float[] row(@NonNull Windows.Drag drag, @NonNull Windows.State state, @NonNull Windows.Metrics metrics,
                               @NonNull long[] ids, int window, int gaps, float d) {
        float[] row = new float[ids.length * PANE + gaps * GAP];
        Windows.Arranged arranged = Windows.arrange(d == 0f ? state : drag.to(d), metrics);
        for (Windows.Placed p : arranged.placed) {
            for (int i = 0; i < ids.length; i++) {
                if (ids[i] != p.id) continue;
                int at = i * PANE;
                row[at] = p.left;
                row[at + 1] = p.top;
                row[at + 2] = p.right - p.left;
                row[at + 3] = p.bottom - p.top;
                row[at + 4] = p.clip.left;
                row[at + 5] = p.clip.top;
                row[at + 6] = p.clip.right;
                row[at + 7] = p.clip.bottom;
            }
        }
        int at = ids.length * PANE;
        for (Windows.Edge e : arranged.edges) {
            if (e.window != window || at + GAP > row.length) continue;
            row[at] = e.horizontal ? e.middleX() : e.middleY();
            row[at + ACROSS] = e.horizontal ? e.middleY() : e.middleX();
            row[at + 2] = e.shownLength();
            at += GAP;
        }
        return row;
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
        return at(i * PANE, d);
    }

    public float topAt(int i, float d) {
        return at(i * PANE + 1, d);
    }

    public float widthAt(int i, float d) {
        return at(i * PANE + 2, d);
    }

    public float heightAt(int i, float d) {
        return at(i * PANE + 3, d);
    }

    /** Where pane {@code i} may show after a travel of {@code d} ({@link Windows.Placed#clip}). */
    public float clipLeftAt(int i, float d) {
        return at(i * PANE + 4, d);
    }

    public float clipTopAt(int i, float d) {
        return at(i * PANE + 5, d);
    }

    public float clipRightAt(int i, float d) {
        return at(i * PANE + 6, d);
    }

    public float clipBottomAt(int i, float d) {
        return at(i * PANE + 7, d);
    }

    /** The most pane {@code i} grows past its size as the drag began, px: how far past its bounds it may be drawn. */
    public float maxGrowth(int i) {
        float most = 0f;
        for (float[] r : rows) {
            most = Math.max(most, r[i * PANE + 2] - rows[origin][i * PANE + 2]);
            most = Math.max(most, r[i * PANE + 3] - rows[origin][i * PANE + 3]);
        }
        return most;
    }

    /** Which gap of this plan the page's edge {@code index} is; -1 for one of another window. */
    public int gapOf(int index) {
        int gap = index - mFirstEdge;
        return gap >= 0 && gap < mGaps ? gap : -1;
    }

    /** The gap the finger drags. */
    public int dragged() {
        return mDragged;
    }

    /** The middle of what shows of gap {@code gap} after a travel of {@code d}. */
    public float middleXAt(int gap, float d) {
        return at(ids.length * PANE + gap * GAP + (mFlat[gap] ? 0 : ACROSS), d);
    }

    public float middleYAt(int gap, float d) {
        return at(ids.length * PANE + gap * GAP + (mFlat[gap] ? ACROSS : 0), d);
    }

    /**
     * Gap {@code gap}'s handles after a travel of {@code d}, as {@link Windows.Edge#handleX(int)} and
     * the rest have them: the stretch of each along the gap, (from, to). Good until the next call.
     */
    @NonNull
    public float[] facesAt(int gap, float d) {
        shownAt(mFirsts[gap], d, mFirstShown[gap]);
        shownAt(mSeconds[gap], d, mSecondShown[gap]);
        float middle = at(ids.length * PANE + gap * GAP, d);
        float half = at(ids.length * PANE + gap * GAP + 2, d) / 2f;
        GapFaces.between(mFlat[gap], mFirstShown[gap], mSecondShown[gap], middle - half, middle + half, mFaces[gap]);
        return mFaces[gap];
    }

    private void shownAt(@NonNull int[] panes, float d, @NonNull float[] out) {
        for (int k = 0; k < panes.length; k++) {
            int i = panes[k];
            float left = leftAt(i, d);
            float top = topAt(i, d);
            out[k * 4] = Math.max(left, clipLeftAt(i, d));
            out[k * 4 + 1] = Math.max(top, clipTopAt(i, d));
            out[k * 4 + 2] = Math.min(left + widthAt(i, d), clipRightAt(i, d));
            out[k * 4 + 3] = Math.min(top + heightAt(i, d), clipBottomAt(i, d));
        }
    }

    @NonNull
    private static int[] rowsOf(@NonNull long[] ids, @NonNull long[] of) {
        int[] out = new int[of.length];
        for (int k = 0; k < of.length; k++) {
            for (int i = 0; i < ids.length; i++) if (ids[i] == of[k]) out[k] = i;
        }
        return out;
    }

    /** Whether a travel of {@code d} leaves the anchored pane at its home. */
    public boolean atHome(float d) {
        return Math.abs(d - homeTravel) < 1f;
    }

    private float at(int column, float d) {
        if (travels.length == 1) return rows[0][column];
        int k = segment(d);
        float t = (d - travels[k]) / (travels[k + 1] - travels[k]);
        return rows[k][column] + (rows[k + 1][column] - rows[k][column]) * t;
    }

    /** The sample before {@code d}: its segment runs to the next one. */
    private int segment(float d) {
        int k = 0;
        while (k < travels.length - 2 && d > travels[k + 1]) k++;
        return k;
    }
}
