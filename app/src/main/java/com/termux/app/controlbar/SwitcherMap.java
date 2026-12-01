package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The navigator's map of the launcher (#495, board "Navigator map"), pure. The places run up and
 * down as a short column of pills (Home, each Workspace, New), the picked one larger. Each place's
 * stops run left and right of its pill: Home's are its pages, the Assistant first, left of Home 1
 * (ADR 0043; Home 1 is the pill itself), then Home 2 onward to the right; the picked Workspace's
 * are its windows (one per bay, ADR 0048), the first half left of its pill and the rest right, in
 * mark order. Home's row always shows its pages; a Workspace's row shows its windows only while it
 * is picked. The column shows at most {@link #MAX_PLACES} places and each side at most
 * {@link #MAX_TILES_SIDE} tiles (fewer when the room is small), the picked ones always among them.
 * The map shifts as one to stay inside the free room; the joystick never moves.
 */
public final class SwitcherMap {

    /** A place pill at rest and picked: its height, least width, side padding and most width, in dp. */
    public static final float PILL_H_DP = 40f;
    public static final float PICKED_H_DP = 48f;
    public static final float PILL_MIN_W_DP = 56f;
    public static final float PICKED_MIN_W_DP = 68f;
    public static final float PILL_PAD_DP = 14f;
    public static final float PILL_MAX_W_DP = 148f;
    /** How much larger the picked pill's glyph and name stand (the board's 14 over 13). */
    public static final float PICKED_SCALE = 14f / 13f;
    /** A page or window tile, in dp. */
    public static final float TILE_W_DP = 56f;
    public static final float TILE_H_DP = 40f;
    /** The gap between pills and tiles, in dp. */
    public static final float GAP_DP = 8f;
    /** The joystick's ring radius, and the column's gap above it, in dp. */
    public static final float JOY_R_DP = 40f;
    public static final float JOY_GAP_DP = 12f;
    /** The column's gap above the anchor when there is no joystick (a tap or a carried mark), in dp. */
    public static final float ANCHOR_GAP_DP = 12f;
    /** The most places in the column, and tiles on each side of a pill. */
    public static final int MAX_PLACES = 5;
    public static final int MAX_TILES_SIDE = 2;

    private SwitcherMap() {
    }

    /** One place: its pill's content and its stops left and right. */
    public static final class Row {
        /** The pill's glyph and name at rest, px. */
        public final float contentPx;
        /** The stops along the row: Home's pages (the Assistant first while it is on), a Workspace's windows. */
        public final int stops;
        /** The stop the pill itself stands for (Home 1); -1 when the pill is not a stop (a Workspace). */
        public final int pillStop;
        public final boolean home;

        private Row(float contentPx, int stops, int pillStop, boolean home) {
            this.contentPx = Math.max(0f, contentPx);
            this.stops = Math.max(0, stops);
            this.pillStop = pillStop;
            this.home = home;
        }

        /** Home with {@code pages} pages, and the Assistant before them when {@code ai}. */
        @NonNull
        public static Row home(float contentPx, boolean ai, int pages) {
            int offset = ai ? 1 : 0;
            return new Row(contentPx, Math.max(1, pages) + offset, offset, true);
        }

        /** A Workspace (or the waiting New one) with {@code windows} window tiles. */
        @NonNull
        public static Row workspace(float contentPx, int windows) {
            return new Row(contentPx, windows, -1, false);
        }

        /** Home's page at stop {@code stop}: {@link ThumbHome#AI}, or a page index from 0. */
        public int pageOf(int stop) {
            return stop - Math.max(0, pillStop);
        }

        /** The stop of Home's page {@code page} ({@link ThumbHome#AI} included); Home 1's when it is not there. */
        public int stopOf(int page) {
            int stop = page + Math.max(0, pillStop);
            return stop >= 0 && stop < stops ? stop : Math.max(0, pillStop);
        }
    }

    /** A box, px. */
    public static final class Box {
        public float left;
        public float top;
        public float right;
        public float bottom;

        Box(float left, float top, float right, float bottom) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        public float width() {
            return right - left;
        }

        public float height() {
            return bottom - top;
        }

        public float centerX() {
            return (left + right) / 2f;
        }

        public float centerY() {
            return (top + bottom) / 2f;
        }

        public boolean contains(float x, float y) {
            return x >= left && x <= right && y >= top && y <= bottom;
        }

        void offset(float dx, float dy) {
            left += dx;
            right += dx;
            top += dy;
            bottom += dy;
        }
    }

    /** One page or window tile beside a place's pill. */
    public static final class Tile {
        public final int place;
        public final int stop;
        @NonNull public final Box box;

        Tile(int place, int stop, @NonNull Box box) {
            this.place = place;
            this.stop = stop;
            this.box = box;
        }
    }

    /** The map's boxes, px. */
    public static final class Layout {
        /** The shown places' pills, top to bottom; {@code places[i]} is place {@code firstPlace + i}. */
        @NonNull public final Box[] places;
        public final int firstPlace;
        /** The shown tiles, row by row, left to right in each row. */
        @NonNull public final Tile[] tiles;
        /** Every pill and tile together (not the joystick). */
        @NonNull public final Box bounds;
        /** The joystick's centre and ring radius; radius 0 for none. */
        public final float joyX;
        public final float joyY;
        public final float joyR;

        Layout(@NonNull Box[] places, int firstPlace, @NonNull Tile[] tiles, @NonNull Box bounds,
               float joyX, float joyY, float joyR) {
            this.places = places;
            this.firstPlace = firstPlace;
            this.tiles = tiles;
            this.bounds = bounds;
            this.joyX = joyX;
            this.joyY = joyY;
            this.joyR = joyR;
        }

        /** Place {@code place}'s pill; null when it is not shown. */
        @Nullable
        public Box pill(int place) {
            int i = place - firstPlace;
            return i >= 0 && i < places.length ? places[i] : null;
        }

        /** Stop {@code stop}'s tile in place {@code place}'s row; null when it is not shown. */
        @Nullable
        public Tile tile(int place, int stop) {
            for (Tile tile : tiles) if (tile.place == place && tile.stop == stop) return tile;
            return null;
        }

        /** The place whose pill holds ({@code x}, {@code y}); -1 for none. */
        public int placeAt(float x, float y) {
            for (int i = 0; i < places.length; i++) if (places[i].contains(x, y)) return firstPlace + i;
            return -1;
        }

        /** The index in {@link #tiles} of the tile holding ({@code x}, {@code y}); -1 for none. */
        public int tileAt(float x, float y) {
            for (int i = 0; i < tiles.length; i++) if (tiles[i].box.contains(x, y)) return i;
            return -1;
        }
    }

    /** A pill's width for content {@code contentPx} wide at rest: padded, at least the least, at most the most. */
    public static float pillWidth(float contentPx, boolean picked, float density) {
        float pad = PILL_PAD_DP * density;
        float content = Math.max(0f, contentPx) * (picked ? PICKED_SCALE : 1f);
        float least = (picked ? PICKED_MIN_W_DP : PILL_MIN_W_DP) * density;
        float most = (picked ? PILL_MAX_W_DP + PICKED_MIN_W_DP - PILL_MIN_W_DP : PILL_MAX_W_DP) * density;
        return Math.max(least, Math.min(most, content + 2f * pad));
    }

    /** The most a pill's content may take at rest, px: a longer name is cut to it. */
    public static float maxContentPx(float density) {
        return (PILL_MAX_W_DP - 2f * PILL_PAD_DP) * density;
    }

    /**
     * The map for {@code rows} with place {@code picked} picked and stop {@code pickedStop} of its
     * row picked (-1 for none), around the thumb at ({@code thumbX}, {@code thumbY}) inside the
     * free room; {@code joystick} puts the joystick at the thumb.
     */
    @NonNull
    public static Layout place(float freeLeft, float freeTop, float freeRight, float freeBottom,
                               float thumbX, float thumbY, boolean joystick,
                               @NonNull Row[] rows, int picked, int pickedStop, float density) {
        float pillH = PILL_H_DP * density;
        float pickedH = PICKED_H_DP * density;
        float tileW = TILE_W_DP * density;
        float tileH = TILE_H_DP * density;
        float gap = GAP_DP * density;
        float joyR = joystick ? JOY_R_DP * density : 0f;
        float bottom = joystick ? thumbY - joyR - JOY_GAP_DP * density : thumbY - ANCHOR_GAP_DP * density;
        bottom = Math.min(bottom, freeBottom);
        int places = rows.length;
        if (places <= 0) {
            return new Layout(new Box[0], 0, new Tile[0], new Box(thumbX, bottom, thumbX, bottom),
                thumbX, thumbY, joyR);
        }
        int pick = clamp(picked, 0, places - 1);
        // The column: as many places as fit above the thumb, the picked one among them.
        float room = bottom - freeTop;
        int fit = room < pickedH ? 1 : 1 + (int) ((room - pickedH) / (pillH + gap));
        int shown = Math.max(1, Math.min(Math.min(places, MAX_PLACES), fit));
        int first = clamp(pick - shown / 2, 0, places - shown);
        Box[] column = new Box[shown];
        float widest = 0f;
        float y = bottom;
        for (int i = shown - 1; i >= 0; i--) {
            int place = first + i;
            boolean big = place == pick;
            float w = pillWidth(rows[place].contentPx, big, density);
            float h = big ? pickedH : pillH;
            column[i] = new Box(thumbX - w / 2f, y - h, thumbX + w / 2f, y);
            widest = Math.max(widest, w);
            y -= h + gap;
        }
        // Each side holds as many tiles as fit beside the widest pill.
        float side = ((freeRight - freeLeft) - widest) / 2f - gap;
        int perSide = Math.max(0, Math.min(MAX_TILES_SIDE, (int) (side / (tileW + gap))));
        java.util.List<Tile> tiles = new java.util.ArrayList<>();
        for (int i = 0; i < shown; i++) {
            int place = first + i;
            Row row = rows[place];
            if (!row.home && place != pick) continue;
            int focus = place == pick ? pickedStop : row.pillStop;
            rowTiles(place, row, focus, perSide, column[i], tileW, tileH, gap, tiles);
        }
        Box bounds = new Box(column[0].left, column[0].top, column[0].right, column[shown - 1].bottom);
        for (Box box : column) grow(bounds, box);
        for (Tile tile : tiles) grow(bounds, tile.box);
        // Shift the map as one to keep every pill and tile inside the room.
        float dx = 0f;
        if (bounds.left < freeLeft || bounds.width() > freeRight - freeLeft) dx = freeLeft - bounds.left;
        else if (bounds.right > freeRight) dx = freeRight - bounds.right;
        float dy = bounds.bottom > freeBottom ? freeBottom - bounds.bottom : 0f;
        if (bounds.top + dy < freeTop) dy = freeTop - bounds.top;
        if (dx != 0f || dy != 0f) {
            for (Box box : column) box.offset(dx, dy);
            for (Tile tile : tiles) tile.box.offset(dx, dy);
            bounds.offset(dx, dy);
        }
        return new Layout(column, first, tiles.toArray(new Tile[0]), bounds, thumbX, thumbY, joyR);
    }

    /** Row {@code place}'s tiles beside {@code pill}, the ones around stop {@code focus} when they do not all fit. */
    private static void rowTiles(int place, @NonNull Row row, int focus, int perSide, @NonNull Box pill,
                                 float tileW, float tileH, float gap, @NonNull java.util.List<Tile> out) {
        if (row.stops <= 0 || perSide <= 0) return;
        int leftFrom;
        int leftTo;
        int rightFrom;
        int rightTo;
        if (row.pillStop >= 0) {
            // Home: the stops before the pill's stand left of it, the ones after it right.
            int[] left = window(0, row.pillStop, perSide, focus, true);
            int[] right = window(row.pillStop + 1, row.stops, perSide, focus, false);
            leftFrom = left[0];
            leftTo = left[1];
            rightFrom = right[0];
            rightTo = right[1];
        } else {
            // A Workspace: the shown windows around the picked one, the first half on the left.
            int shown = Math.min(row.stops, 2 * perSide);
            int around = focus < 0 ? 0 : Math.min(focus, row.stops - 1);
            int start = clamp(around - shown / 2, 0, row.stops - shown);
            leftFrom = start;
            leftTo = start + shown / 2;
            rightFrom = leftTo;
            rightTo = start + shown;
        }
        float cy = pill.centerY();
        for (int stop = leftFrom; stop < leftTo; stop++) {
            float r = pill.left - gap - (leftTo - 1 - stop) * (tileW + gap);
            out.add(new Tile(place, stop, new Box(r - tileW, cy - tileH / 2f, r, cy + tileH / 2f)));
        }
        for (int stop = rightFrom; stop < rightTo; stop++) {
            float l = pill.right + gap + (stop - rightFrom) * (tileW + gap);
            out.add(new Tile(place, stop, new Box(l, cy - tileH / 2f, l + tileW, cy + tileH / 2f)));
        }
    }

    /**
     * At most {@code cap} stops of {@code from}..{@code to} (end exclusive): around {@code focus}
     * when it is among them, else the ones nearest the pill (the high end when {@code nearHigh}).
     * Returned as {start, end}.
     */
    @NonNull
    private static int[] window(int from, int to, int cap, int focus, boolean nearHigh) {
        int n = Math.max(0, to - from);
        if (n <= cap) return new int[] {from, from + n};
        int start;
        if (focus >= from && focus < to) start = clamp(focus - cap / 2, from, to - cap);
        else start = nearHigh ? to - cap : from;
        return new int[] {start, start + cap};
    }

    /**
     * The joystick knob's offset from the ring's centre for a finger at ({@code dx}, {@code dy})
     * from it: the finger's own offset, held on the ring when it is further out. Written into
     * {@code out} ({@code out[0]} x, {@code out[1]} y) so a move allocates nothing.
     */
    public static void knobOffset(float dx, float dy, float ringR, @NonNull float[] out) {
        float r = Math.max(0f, ringR);
        double dist = Math.hypot(dx, dy);
        if (dist <= r || dist == 0d) {
            out[0] = dx;
            out[1] = dy;
            return;
        }
        float k = (float) (r / dist);
        out[0] = dx * k;
        out[1] = dy * k;
    }

    private static void grow(@NonNull Box into, @NonNull Box box) {
        into.left = Math.min(into.left, box.left);
        into.top = Math.min(into.top, box.top);
        into.right = Math.max(into.right, box.right);
        into.bottom = Math.max(into.bottom, box.bottom);
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : Math.min(v, hi);
    }
}
