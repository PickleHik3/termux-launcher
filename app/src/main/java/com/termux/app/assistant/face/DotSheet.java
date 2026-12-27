package com.termux.app.assistant.face;

/**
 * Where every dot of the AI page stands. The page is one sheet of dots seen through a lens over the
 * face: even and close near it, wider apart with the distance. A dot is a point of the face's grid
 * carried on past the grid's edge, so the {@link BotRaster} cells are simply the dots in the middle.
 *
 * <p>A {@link Place} (the face's centre and its pitch) moves the whole sheet: every dot is a
 * straight sum of it, so a step between two places costs one multiply-add per axis and dot. The
 * set of dots is made once for a page and covers it at every place the page uses. Pure; pixels.
 */
public final class DotSheet {

    /** The dots stand evenly this many cells round the face's centre. */
    static final float EVEN_CELLS = 13.7f;
    /** Past the even part a dot's step grows by the pitch over this many dp for each dp. */
    static final float BEND_DP = 210f;
    /** The sheet is at its faintest this many cells past the even part. */
    private static final float FAR_CELLS = 19.7f;
    /** The face's light reaches about this many cells. */
    private static final float LAMP_CELLS = 25f;
    /** The steps of faintness the dots are drawn in, brightest first. */
    static final int LEVELS = 8;
    /** The pitch of a page with no room for a face, dp. */
    static final float FLAT_PITCH_DP = 15f;

    /** Where the face stands and how close its dots are; {@link #bend} spreads the far ones. */
    public static final class Place {
        public float cx, cy, cell, bend;

        public void set(float cx, float cy, float cell, float bend) {
            this.cx = cx;
            this.cy = cy;
            this.cell = cell;
            this.bend = bend;
        }

        public void set(Place o) {
            set(o.cx, o.cy, o.cell, o.bend);
        }

        /** This place {@code t} of the way from {@code a} to {@code b}. */
        public void between(Place a, Place b, float t) {
            float u = 1f - t;
            set(u * a.cx + t * b.cx, u * a.cy + t * b.cy, u * a.cell + t * b.cell, u * a.bend + t * b.bend);
        }

        public boolean same(Place o) {
            return cx == o.cx && cy == o.cy && cell == o.cell && bend == o.bend;
        }
    }

    /** A run of dots: each dot's cells from the centre and how far the bend carries it. */
    static final class Dots {
        final int count;
        /** Cells from the face's centre, and the same direction times the bend's reach. */
        final float[] gx, gy, bx, by;
        /** 0 near the face, 1 at the faintest. */
        final float[] far;
        /** The dot's faintness step; the dots of a run stand in this order. */
        final byte[] level;
        /** The dot's {@link BotRaster} cell, -1 outside the grid. */
        final short[] cell;

        Dots(int count) {
            this.count = count;
            gx = new float[count];
            gy = new float[count];
            bx = new float[count];
            by = new float[count];
            far = new float[count];
            level = new byte[count];
            cell = new short[count];
        }

        float x(int i, Place p) {
            return p.cx + p.cell * gx[i] + p.bend * bx[i];
        }

        float y(int i, Place p) {
            return p.cy + p.cell * gy[i] + p.bend * by[i];
        }
    }

    /** The dots of the face's own grid, and every other dot of the page. */
    final Dots face;
    final Dots rest;

    private DotSheet(Dots face, Dots rest) {
        this.face = face;
        this.rest = rest;
    }

    /** The bend for a page whose face stands at {@code cellPx} with the keyboard down. */
    static float bendPx(float cellPx, float density) {
        return cellPx * cellPx / (BEND_DP * density);
    }

    /**
     * The sheet of a page {@code width} by {@code height} px that shows its face at {@code down}
     * or at {@code up}: every dot that stands on the page at either.
     */
    static DotSheet build(float width, float height, Place down, Place up) {
        int reach = (int) Math.ceil(Math.max(reachCells(width, height, down), reachCells(width, height, up)));
        Dots face = new Dots(BotRaster.CELLS);
        int seen = 0;
        int[] perLevel = new int[LEVELS + 1];
        for (int j = -reach; j < reach; j++) {
            for (int i = -reach; i < reach; i++) {
                if (cellOf(i, j) >= 0 || !onPage(i + .5f, j + .5f, width, height, down, up)) continue;
                perLevel[level(i + .5f, j + .5f) + 1]++;
                seen++;
            }
        }
        Dots rest = new Dots(seen);
        for (int l = 0; l < LEVELS; l++) perLevel[l + 1] += perLevel[l];
        for (int j = -reach; j < reach; j++) {
            for (int i = -reach; i < reach; i++) {
                int cell = cellOf(i, j);
                if (cell >= 0) {
                    put(face, cell, i + .5f, j + .5f, cell);
                } else if (onPage(i + .5f, j + .5f, width, height, down, up)) {
                    put(rest, perLevel[level(i + .5f, j + .5f)]++, i + .5f, j + .5f, -1);
                }
            }
        }
        return new DotSheet(face, rest);
    }

    private static int cellOf(int i, int j) {
        int col = i + BotRaster.COLS / 2, row = j + BotRaster.ROWS / 2;
        return col < 0 || col >= BotRaster.COLS || row < 0 || row >= BotRaster.ROWS ? -1
            : row * BotRaster.COLS + col;
    }

    private static void put(Dots d, int at, float gx, float gy, int cell) {
        float r = (float) Math.hypot(gx, gy);
        float past = Math.max(0f, r - EVEN_CELLS);
        d.gx[at] = gx;
        d.gy[at] = gy;
        d.bx[at] = gx / r * past * past;
        d.by[at] = gy / r * past * past;
        d.far[at] = Math.min(1f, past / FAR_CELLS);
        d.level[at] = (byte) level(gx, gy);
        d.cell[at] = (short) cell;
    }

    /** The faintness step of the dot at these cells: its share of the way out, less the face's light. */
    private static int level(float gx, float gy) {
        double r = Math.hypot(gx, gy);
        double far = Math.min(1, Math.max(0, r - EVEN_CELLS) / FAR_CELLS);
        double lamp = Math.exp(-r * r / (LAMP_CELLS * LAMP_CELLS));
        double shade = 1 - alphaShare(far, lamp);
        return (int) Math.min(LEVELS - 1, Math.max(0, Math.round(shade * (LEVELS - 1))));
    }

    /** The dot's alpha between the faintest (0) and the brightest (1) of the sheet. */
    private static double alphaShare(double far, double lamp) {
        double a = (1 - far) * (1 + .7 * lamp) + far * .62;
        return (a - .62) / (1.7 - .62);
    }

    /** The alpha of a level, as a multiple of the sheet's own. */
    static float levelAlpha(int level) {
        return .62f + (1.7f - .62f) * (1f - level / (float) (LEVELS - 1));
    }

    private static boolean onPage(float gx, float gy, float w, float h, Place a, Place b) {
        return stands(gx, gy, w, h, a) || stands(gx, gy, w, h, b);
    }

    private static boolean stands(float gx, float gy, float w, float h, Place p) {
        double r = Math.hypot(gx, gy), past = Math.max(0, r - EVEN_CELLS);
        double k = p.cell + p.bend * past * past / r;
        double x = p.cx + gx * k, y = p.cy + gy * k;
        return x > -p.cell && x < w + p.cell && y > -p.cell && y < h + p.cell;
    }

    /** How many cells out the page's farthest corner is. */
    private static double reachCells(float w, float h, Place p) {
        double d = Math.hypot(Math.max(p.cx, w - p.cx), Math.max(p.cy, h - p.cy));
        double r = EVEN_CELLS;
        while (p.cell * r + p.bend * (r - EVEN_CELLS) * (r - EVEN_CELLS) < d) r++;
        return r + 1;
    }
}
