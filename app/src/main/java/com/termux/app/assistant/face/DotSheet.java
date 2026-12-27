package com.termux.app.assistant.face;

/**
 * Where every dot of the AI page stands. The page is one flat sheet of dots in straight rows: every
 * point of the face's grid near it, and with the distance fewer of them, every other one and then
 * every fourth, the ones between fading away. A dot is a point of the face's grid carried on past the
 * grid's edge, so the {@link BotRaster} cells are simply the dots in the middle.
 *
 * <p>A {@link Place} (the face's centre and its pitch) moves the whole sheet: every dot is a
 * straight sum of it, so a step between two places costs one multiply-add per axis and dot. A small
 * face draws the rows together, so there the far ones thin out once more ({@link #thinned}). The
 * set of dots is made once for a page and covers it at every place the page uses. Pure; pixels.
 */
public final class DotSheet {

    /** The dots are at their brightest this many cells round the face's centre. */
    static final float NEAR_CELLS = 13.7f;
    /** The sheet is at its faintest this many cells past that. */
    private static final float FAR_CELLS = 19.7f;
    /** From here out every other dot fades, and is gone this many cells further. */
    private static final float HALVES_FROM = 15f, HALVES_OVER = 11f;
    /** No dot that goes there shows this far out. */
    private static final int HALVED = (int) (HALVES_FROM + HALVES_OVER) + 2;
    /** The same for every other one of those that are left, where the face is small. */
    private static final float QUARTERS_FROM = 30f, QUARTERS_OVER = 22f;
    /** The face's pitch, as a share of its largest, at which those are gone. */
    private static final float THINNED_AT = .6f;
    /** The face's light reaches about this many cells. */
    private static final float LAMP_CELLS = 25f;
    private static final float FAINTEST = .62f, BRIGHTEST = 1.7f;
    /** The steps of faintness the dots are drawn in, brightest first; the last is nothing at all. */
    static final int LEVELS = 16;
    /** The steps in which a dot goes where the sheet thins out once more; 0 stays, the last goes wholly. */
    static final int GOES = 5;
    /** A run is the dots that look the same at every place. */
    static final int RUNS = LEVELS * GOES;
    /** The pitch of a page with no room for a face, dp. */
    static final float FLAT_PITCH_DP = 15f;

    /** Where the face stands and how close its dots are. */
    public static final class Place {
        public float cx, cy, cell;

        public void set(float cx, float cy, float cell) {
            this.cx = cx;
            this.cy = cy;
            this.cell = cell;
        }

        public void set(Place o) {
            set(o.cx, o.cy, o.cell);
        }

        /** This place {@code t} of the way from {@code a} to {@code b}. */
        public void between(Place a, Place b, float t) {
            float u = 1f - t;
            set(u * a.cx + t * b.cx, u * a.cy + t * b.cy, u * a.cell + t * b.cell);
        }

        public boolean same(Place o) {
            return cx == o.cx && cy == o.cy && cell == o.cell;
        }
    }

    /** Some of the sheet's dots, each at so many cells from the centre. */
    static final class Dots {
        final int count;
        /** Cells from the face's centre. */
        final float[] gx, gy;
        /** 0 near the face, 1 at the faintest. */
        final float[] far;
        /** The dot's run: its faintness step times {@link #GOES} and the step in which it goes. */
        final byte[] run;

        Dots(int count) {
            this.count = count;
            gx = new float[count];
            gy = new float[count];
            far = new float[count];
            run = new byte[count];
        }

        float x(int i, Place p) {
            return p.cx + p.cell * gx[i];
        }

        float y(int i, Place p) {
            return p.cy + p.cell * gy[i];
        }
    }

    /** The dots of the face's own grid, by {@link BotRaster} cell, and every other dot of the page, by run. */
    final Dots face;
    final Dots rest;

    private DotSheet(Dots face, Dots rest) {
        this.face = face;
        this.rest = rest;
    }

    /**
     * The sheet of a page {@code width} by {@code height} px that shows its face at {@code down}
     * or at {@code up}: every dot that stands on the page at either and shows there. A page with no
     * face ({@code faced} false) has all its dots alike.
     */
    static DotSheet build(float width, float height, Place down, Place up, boolean faced) {
        // By the time the face is this small the dots that go are gone: no more of them are needed.
        Place gone = new Place();
        gone.between(down, up, up.cell < THINNED_AT * down.cell ? (1f - THINNED_AT) * down.cell / (down.cell - up.cell) : 1f);
        int left = -cells(down.cx, down, up.cx, up), right = cells(width - down.cx, down, width - up.cx, up);
        int top = -cells(down.cy, down, up.cy, up), bottom = cells(height - down.cy, down, height - up.cy, up);
        Dots face = new Dots(BotRaster.CELLS);
        for (int c = 0; c < BotRaster.CELLS; c++) {
            int i = c % BotRaster.COLS - BotRaster.COLS / 2, j = c / BotRaster.COLS - BotRaster.ROWS / 2;
            put(face, c, i, j, faced ? run(i, j) : 0);
        }
        // Once to count each run's dots, once to put them in their places.
        int[] ends = new int[RUNS + 1];
        Dots rest = null;
        for (int pass = 0; pass < 2; pass++) {
            for (int j = top; j < bottom; j++) {
                for (int i = left; i < right; i++) {
                    if (inFace(i, j) || faced && ((i | j) & 1) != 0 && i * i + j * j > HALVED * HALVED) continue;
                    int run = faced ? run(i, j) : 0;
                    if (!shows(i, j, run, width, height, down, up, gone)) continue;
                    if (rest == null) ends[run + 1]++;
                    else put(rest, ends[run]++, i, j, run);
                }
            }
            if (rest != null) break;
            for (int k = 0; k < RUNS; k++) ends[k + 1] += ends[k];
            rest = new Dots(ends[RUNS]);
        }
        return new DotSheet(face, rest);
    }

    private static boolean inFace(int i, int j) {
        return i >= -BotRaster.COLS / 2 && i < BotRaster.COLS / 2 && j >= -BotRaster.ROWS / 2 && j < BotRaster.ROWS / 2;
    }

    private static void put(Dots d, int at, int i, int j, int run) {
        d.gx[at] = i + .5f;
        d.gy[at] = j + .5f;
        d.far[at] = (float) far(Math.hypot(i + .5, j + .5));
        d.run[at] = (byte) run;
    }

    private static double far(double r) {
        return Math.min(1, Math.max(0, r - NEAR_CELLS) / FAR_CELLS);
    }

    /** How the dot in column {@code i} and row {@code j} looks: fainter with the distance, but for the face's light. */
    private static int run(int i, int j) {
        double r = Math.hypot(i + .5, j + .5), far = far(r);
        double a = (1 - far) * (1 + (BRIGHTEST - 1) * Math.exp(-r * r / (LAMP_CELLS * LAMP_CELLS))) + far * FAINTEST;
        int goes = 0;
        if (((i | j) & 1) != 0) a *= 1 - smooth((r - HALVES_FROM) / HALVES_OVER);
        else if (((i | j) & 2) != 0) goes = (int) Math.round((GOES - 1) * smooth((r - QUARTERS_FROM) / QUARTERS_OVER));
        int level = (int) Math.round((1 - a / BRIGHTEST) * (LEVELS - 1));
        return Math.min(LEVELS - 1, Math.max(0, level)) * GOES + goes;
    }

    private static double smooth(double t) {
        t = Math.min(1, Math.max(0, t));
        return t * t * (3 - 2 * t);
    }

    /** How far the sheet has thinned out once more for a face of this pitch: 0 at its largest, 1 wholly. */
    static float thinned(float cell, float largest) {
        return Math.min(1f, Math.max(0f, (1f - cell / largest) / (1f - THINNED_AT)));
    }

    /** The alpha of a run, as a multiple of the sheet's own, with the sheet so far {@link #thinned}. */
    static float alphaOf(int run, float thinned) {
        return BRIGHTEST * (1f - run / GOES / (float) (LEVELS - 1)) * (1f - thinned * (run % GOES) / (GOES - 1));
    }

    private static boolean shows(int i, int j, int run, float w, float h, Place down, Place up, Place gone) {
        if (run / GOES == LEVELS - 1) return false;
        return stands(i, j, w, h, down) || stands(i, j, w, h, run % GOES == GOES - 1 ? gone : up);
    }

    private static boolean stands(int i, int j, float w, float h, Place p) {
        float x = p.cx + (i + .5f) * p.cell, y = p.cy + (j + .5f) * p.cell;
        return x > -p.cell && x < w + p.cell && y > -p.cell && y < h + p.cell;
    }

    /** How many cells there are on one side of the face, at the place with more of them; 0 with none. */
    private static int cells(float down, Place atDown, float up, Place atUp) {
        return Math.max(0, (int) Math.ceil(Math.max(down / atDown.cell, up / atUp.cell)) + 1);
    }
}
