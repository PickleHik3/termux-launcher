package com.termux.app.controlbar;

/**
 * The Workspaces reel's numbers (the Place block alone in the Dock): the stations stand on a
 * cylinder about the reel's axis and are seen with a perspective, as the approved prototypes
 * (project-docs/active/edit-mode-miniature-2026-12-07/reels) lay them out. Pure floats: lengths
 * are in the prototype's CSS px ("design px") and the caller multiplies by its px per design px
 * ({@link #unitPx}), so the reel scales with the block it stands in.
 *
 * <p>Station {@code i} is {@code d = i - position} stations from the front. Its centre moves
 * along the axis by {@code R sin(49 d)}, its length along the axis is foreshortened by
 * {@code cos(49 d)}, and the perspective (170 at the cylinder's depth {@code R (cos - 1)}) scales
 * both ways.
 */
public final class WorkspaceReelGeometry {

    private WorkspaceReelGeometry() {}

    /** How a reel stands, by the cells its block takes. */
    public enum Shape {
        /** One cell wide, one line tall: 40 x 40, travelling vertically (horizontally on the landscape rail). */
        SQUARE(40f, 40f, 23f),
        /** Two cells or more wide, one line tall: 76 x 40, travelling vertically as the square one does, with room for a label. */
        WIDE(76f, 40f, 23f),
        /**
         * One line with room for words: the square reel, then the place in front by name and a
         * rail of dots, one per place. The container is as wide as its block, {@link #NAME_MOST_DP} at most.
         */
        NAME(40f, 40f, 23f),
        /** Two lines tall: 40 x 76, vertical. */
        TALL(40f, 76f, 34f),
        /** Every place in a row, flat: no longer chosen, Workspaces standing one under another (2026-12-12). */
        ROW(40f, 40f, 0f),
        /** Three lines tall and narrower than four cells: every place in a column, flat, as tall as the block. */
        COLUMN(40f, 40f, 0f);

        /** The reel's size in design px. */
        public final float width;
        public final float height;
        /** The cylinder's radius, design px. */
        public final float radius;

        Shape(float width, float height, float radius) {
            this.width = width;
            this.height = height;
            this.radius = radius;
        }

        /** Whether every place stands in it side by side rather than on a turning reel. */
        public boolean flat() {
            return this == ROW || this == COLUMN;
        }
    }

    /** Degrees between neighbouring stations. */
    public static final float STEP_DEG = 49f;
    /** The perspective distance, design px. */
    public static final float PERSPECTIVE = 170f;
    /** A station is hidden past this many stations from the front. */
    public static final float VISIBLE_RANGE = 1.8f;
    /** The exponent on the fade {@code 1 - |d| / VISIBLE_RANGE}. */
    public static final float FADE_POWER = 1.25f;
    /** A tap reaches a station this close to the front. */
    public static final float HIT_RANGE = 1.4f;
    /** Design px of finger travel per station. */
    public static final float DRAG_PX_PER_STATION = 27f;
    /** How much of a drag past either end the reel follows. */
    public static final float END_RESISTANCE = 0.18f;
    /** The share of the settle left after one 60 Hz frame is {@code 1 - SETTLE_PER_FRAME}. */
    public static final float SETTLE_PER_FRAME = 0.21f;
    /** One frame at 60 Hz, ms: the time the prototype's 0.21 is measured in. */
    public static final float FRAME_MS = 1000f / 60f;
    /** Closer than this to the target, in stations, the settle is over. */
    public static final float SETTLED = 0.001f;
    /** The edge fade covers this share of the axis at each end. */
    public static final float EDGE_FADE = 0.23f;
    /** The container's corner at the design height of 40. */
    public static final float CORNER = 17f;
    /** The short side the prototypes are drawn at. */
    public static final float SHORT_SIDE = 40f;
    /** A station's box: 32 wide, 28 tall. */
    public static final float STATION_WIDTH = 32f;
    public static final float STATION_HEIGHT = 28f;
    /** A touch that moved less than this, design px, is a tap. */
    public static final float TAP_SLOP = 4f;

    /** From this width a one-line block names the place in front, dp; the container is never wider than the most. */
    public static final float NAME_LEAST_DP = 110f;
    public static final float NAME_MOST_DP = 190f;
    /** From this width a one-line block holds the wide reel, dp: it scales down a little to its block. */
    public static final float WIDE_LEAST_DP = 64f;

    /**
     * The places a block {@code widthDp} wide and {@code lines} tall holds (spec
     * dock-item-sizes-and-forms-2026-12-12, amending 2026-12-12's "always the reel"): three lines
     * every place in a column, two lines the tall reel, one line the square reel, the wide one
     * with room, and with room for words the place in front by name. Every reel turns up and down.
     */
    public static Shape shapeOf(float widthDp, int lines) {
        if (lines >= 3) return Shape.COLUMN;
        if (lines >= 2) return Shape.TALL;
        return widthDp >= NAME_LEAST_DP ? Shape.NAME : widthDp >= WIDE_LEAST_DP ? Shape.WIDE : Shape.SQUARE;
    }

    /**
     * How much of a one-line reel's neighbours shows at {@code position}: nothing at rest on a
     * place (a line has no room for them, and half a glyph cut at the edge reads as a fault), all
     * of them a quarter of a station into a turn. The arrows at the reel's ends show by the rest.
     */
    public static float neighbourShare(float position) {
        float away = Math.abs(position - Math.round(position));
        return Math.max(0f, Math.min(1f, away * 4f));
    }

    /** Whether {@code shape} stands in one line, where neighbours show only in a turn. */
    public static boolean oneLine(Shape shape) {
        return shape == Shape.SQUARE || shape == Shape.WIDE || shape == Shape.NAME;
    }

    /**
     * The place a tap {@code along} px from the start of a flat row or column {@code length} px
     * long lands on, with {@code count} places sharing it alike; -1 outside it.
     */
    public static int flatStationAt(float along, float length, int count) {
        if (count <= 0 || length <= 0f || along < 0f || along > length) return -1;
        return Math.max(0, Math.min(count - 1, (int) (along / (length / count))));
    }

    /**
     * Px per design px for {@code shape}'s glyphs in a block {@code room} wide and {@code height}
     * tall: the shape at its proportion fits the block. A reel turning up and down then stands
     * the block's whole height ({@code WorkspaceReelDrawer#place}).
     */
    public static float unitPx(Shape shape, float room, float height) {
        float unit = Math.min(room / shape.width, height / shape.height);
        return Math.max(0f, unit);
    }

    /**
     * Whether the reel travels along y: always, Workspaces standing one under another, but for the
     * square one when {@code squareSideways} (the landscape rail) and the retired row.
     */
    public static boolean vertical(Shape shape, boolean squareSideways) {
        switch (shape) {
            case TALL:
            case COLUMN:
            case NAME:
            case WIDE: return true;
            case ROW: return false;
            default: return !squareSideways;
        }
    }

    /** The station's angle about the axis, degrees. */
    public static float angleDeg(float d) {
        return d * STEP_DEG;
    }

    /** How far the station's centre stands from the reel's centre along the axis, design px, before RTL. */
    public static float offset(float d, float radius) {
        return (float) (radius * Math.sin(Math.toRadians(angleDeg(d))));
    }

    /** The perspective's scale for the station: it recedes by {@code R (1 - cos)}. */
    public static float depthScale(float d, float radius) {
        float back = radius * (1f - (float) Math.cos(Math.toRadians(angleDeg(d))));
        return PERSPECTIVE / (PERSPECTIVE + back);
    }

    /** The station's scale across the axis. */
    public static float crossScale(float d, float radius) {
        return depthScale(d, radius);
    }

    /** The station's scale along the axis: the perspective's, and the cylinder's foreshortening. */
    public static float alongScale(float d, float radius) {
        return depthScale(d, radius) * (float) Math.cos(Math.toRadians(angleDeg(d)));
    }

    /** The station's opacity: {@code max(0, 1 - |d| / 1.8) ^ 1.25}. */
    public static float alpha(float d) {
        float p = Math.max(0f, 1f - Math.abs(d) / VISIBLE_RANGE);
        return (float) Math.pow(p, FADE_POWER);
    }

    /** Whether the station is drawn at all. */
    public static boolean visible(float d) {
        return Math.abs(d) <= VISIBLE_RANGE;
    }

    /** The edge fade's opacity at {@code t} (0 to 1) along the axis: 0 at each end, 1 from 23% in. */
    public static float edgeFade(float t) {
        if (t <= 0f || t >= 1f) return 0f;
        if (t < EDGE_FADE) return t / EDGE_FADE;
        if (t > 1f - EDGE_FADE) return (1f - t) / EDGE_FADE;
        return 1f;
    }

    /**
     * The station a tap lands on: along the axis {@code along} design px from the centre, the one
     * within {@link #HIT_RANGE} of the front whose foreshortened box holds it, the nearest first;
     * -1 for none. {@code dir} is 1, or -1 where the order mirrors (RTL along x).
     */
    public static int stationAt(float along, float position, int count, float radius, float halfAlong,
                                int dir) {
        int best = -1;
        float bestD = Float.MAX_VALUE;
        int from = Math.max(0, (int) Math.floor(position - HIT_RANGE));
        int to = Math.min(count - 1, (int) Math.ceil(position + HIT_RANGE));
        for (int i = from; i <= to; i++) {
            float d = i - position;
            if (Math.abs(d) > HIT_RANGE) continue;
            float centre = dir * offset(d, radius);
            float half = halfAlong * alongScale(d, radius);
            if (Math.abs(along - centre) <= half && Math.abs(d) < bestD) {
                best = i;
                bestD = Math.abs(d);
            }
        }
        return best;
    }

    /**
     * The position a drag has reached: the finger moved {@code travelPx} design px along the axis
     * (against the reel's way: dragging toward the next station is negative for {@code dir} 1)
     * from {@code start}; past either end it follows by {@link #END_RESISTANCE}. No wrapping.
     */
    public static float dragPosition(float start, float travelPx, int count, int dir) {
        float p = start - dir * travelPx / DRAG_PX_PER_STATION;
        float last = Math.max(0, count - 1);
        if (p < 0f) return p * END_RESISTANCE;
        if (p > last) return last + (p - last) * END_RESISTANCE;
        return p;
    }

    /** The station a released drag lands on. */
    public static int release(float position, int count) {
        return Math.max(0, Math.min(count - 1, Math.round(position)));
    }

    /**
     * One settle step of {@code dtMs}: the distance left shrinks by the prototype's 0.21 per 60 Hz
     * frame, whatever the frame rate. Lands on {@code target} once within {@link #SETTLED}.
     */
    public static float settle(float position, float target, float dtMs) {
        float keep = (float) Math.pow(1f - SETTLE_PER_FRAME, Math.max(0f, dtMs) / FRAME_MS);
        float next = target + (position - target) * keep;
        return Math.abs(target - next) < SETTLED ? target : next;
    }
}
