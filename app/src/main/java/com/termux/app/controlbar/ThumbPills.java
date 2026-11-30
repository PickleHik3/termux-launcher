package com.termux.app.controlbar;

import androidx.annotation.NonNull;

/**
 * Where the thumb switcher's pills stand (Terl spec B, mockup C), pure. The joystick sits at the
 * thumb. The places are a short column of pills centred above it, the picked one larger; the
 * picked place's windows are pills to its left and right, in mark order, the first half on the
 * left. The column shows at most {@link #MAX_PLACES} places and each side at most
 * {@link #MAX_WINDOWS_SIDE} windows (fewer when the room is small), the picked ones always among
 * them. The pills shift as one group to stay inside the free room; the joystick never moves.
 */
public final class ThumbPills {

    /** A place pill, and the picked one, in dp. */
    public static final float PLACE_W_DP = 56f;
    public static final float PLACE_H_DP = 40f;
    public static final float PICKED_W_DP = 68f;
    public static final float PICKED_H_DP = 48f;
    /** A window pill, in dp. */
    public static final float WINDOW_W_DP = 64f;
    public static final float WINDOW_H_DP = 40f;
    /** The gap between pills, in dp. */
    public static final float GAP_DP = 8f;
    /** The joystick's ring radius, and the column's gap above it, in dp. */
    public static final float JOY_R_DP = 40f;
    public static final float JOY_GAP_DP = 12f;
    /** The column's gap above the anchor when there is no joystick (a tap or a carried mark), in dp. */
    public static final float ANCHOR_GAP_DP = 12f;
    /** The most places in the column, and windows on each side. */
    public static final int MAX_PLACES = 5;
    public static final int MAX_WINDOWS_SIDE = 2;

    private ThumbPills() {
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

    /** The pills' places, px. */
    public static final class Layout {
        /** The shown places' pills, top to bottom; {@code places[i]} is place {@code firstPlace + i}. */
        @NonNull public final Box[] places;
        public final int firstPlace;
        /** The shown windows' pills, left to right; {@code windows[i]} is window {@code firstWindow + i}. */
        @NonNull public final Box[] windows;
        public final int firstWindow;
        /** How many of {@link #windows} stand left of the picked place. */
        public final int leftWindows;
        /** Every pill together (not the joystick); empty when there is none. */
        @NonNull public final Box bounds;
        /** The joystick's centre and ring radius; radius 0 for none. */
        public final float joyX;
        public final float joyY;
        public final float joyR;

        Layout(@NonNull Box[] places, int firstPlace, @NonNull Box[] windows, int firstWindow, int leftWindows,
               @NonNull Box bounds, float joyX, float joyY, float joyR) {
            this.places = places;
            this.firstPlace = firstPlace;
            this.windows = windows;
            this.firstWindow = firstWindow;
            this.leftWindows = leftWindows;
            this.bounds = bounds;
            this.joyX = joyX;
            this.joyY = joyY;
            this.joyR = joyR;
        }

        /** The place whose pill holds ({@code x}, {@code y}); -1 for none. */
        public int placeAt(float x, float y) {
            for (int i = 0; i < places.length; i++) if (places[i].contains(x, y)) return firstPlace + i;
            return -1;
        }

        /** The window whose pill holds ({@code x}, {@code y}); -1 for none. */
        public int windowAt(float x, float y) {
            for (int i = 0; i < windows.length; i++) if (windows[i].contains(x, y)) return firstWindow + i;
            return -1;
        }
    }

    /**
     * The pills for {@code places} places with {@code picked} picked, whose {@code windows} windows
     * have {@code pickedWindow} picked (-1 for none), around the thumb at ({@code thumbX},
     * {@code thumbY}) inside the free room; {@code joystick} puts the joystick at the thumb.
     */
    @NonNull
    public static Layout place(float freeLeft, float freeTop, float freeRight, float freeBottom,
                               float thumbX, float thumbY, boolean joystick,
                               int places, int picked, int windows, int pickedWindow, float density) {
        float placeW = PLACE_W_DP * density;
        float placeH = PLACE_H_DP * density;
        float pickedW = PICKED_W_DP * density;
        float pickedH = PICKED_H_DP * density;
        float windowW = WINDOW_W_DP * density;
        float windowH = WINDOW_H_DP * density;
        float gap = GAP_DP * density;
        float joyR = joystick ? JOY_R_DP * density : 0f;
        float bottom = joystick ? thumbY - joyR - JOY_GAP_DP * density : thumbY - ANCHOR_GAP_DP * density;
        bottom = Math.min(bottom, freeBottom);
        if (places <= 0) {
            return new Layout(new Box[0], 0, new Box[0], 0, 0, new Box(thumbX, bottom, thumbX, bottom),
                thumbX, thumbY, joyR);
        }
        int pick = clamp(picked, 0, places - 1);
        // The column: as many places as fit above the thumb, the picked one among them.
        float room = bottom - freeTop;
        int fit = room < pickedH ? 1 : 1 + (int) ((room - pickedH) / (placeH + gap));
        int shown = Math.max(1, Math.min(Math.min(places, MAX_PLACES), fit));
        int first = clamp(pick - shown / 2, 0, places - shown);
        Box[] column = new Box[shown];
        float y = bottom;
        for (int i = shown - 1; i >= 0; i--) {
            boolean big = first + i == pick;
            float w = big ? pickedW : placeW;
            float h = big ? pickedH : placeH;
            column[i] = new Box(thumbX - w / 2f, y - h, thumbX + w / 2f, y);
            y -= h + gap;
        }
        Box pickedBox = column[pick - first];
        // The windows: the picked one among them, split either side of the picked place.
        int count = Math.max(0, windows);
        float side = ((freeRight - freeLeft) - pickedW) / 2f - gap;
        int perSide = Math.max(0, Math.min(MAX_WINDOWS_SIDE, (int) (side / (windowW + gap))));
        int shownWindows = Math.min(count, 2 * perSide);
        int around = pickedWindow < 0 ? 0 : Math.min(pickedWindow, count - 1);
        int firstWindow = shownWindows == 0 ? 0 : clamp(around - shownWindows / 2, 0, count - shownWindows);
        int left = shownWindows / 2;
        Box[] row = new Box[shownWindows];
        float cy = pickedBox.centerY();
        for (int i = 0; i < shownWindows; i++) {
            float l = i < left
                ? pickedBox.left - gap - (left - i) * windowW - (left - 1 - i) * gap
                : pickedBox.right + gap + (i - left) * (windowW + gap);
            row[i] = new Box(l, cy - windowH / 2f, l + windowW, cy + windowH / 2f);
        }
        Box bounds = new Box(column[0].left, column[0].top, column[0].right, column[shown - 1].bottom);
        for (Box box : column) grow(bounds, box);
        for (Box box : row) grow(bounds, box);
        // Shift the group as one to keep every pill inside the room.
        float dx = 0f;
        if (bounds.left < freeLeft || bounds.width() > freeRight - freeLeft) dx = freeLeft - bounds.left;
        else if (bounds.right > freeRight) dx = freeRight - bounds.right;
        // Up as one when the group's foot passes the room's floor, down when its head passes the ceiling.
        float dy = bounds.bottom > freeBottom ? freeBottom - bounds.bottom : 0f;
        if (bounds.top + dy < freeTop) dy = freeTop - bounds.top;
        if (dx != 0f || dy != 0f) {
            for (Box box : column) box.offset(dx, dy);
            for (Box box : row) box.offset(dx, dy);
            bounds.offset(dx, dy);
        }
        return new Layout(column, first, row, firstWindow, left, bounds, thumbX, thumbY, joyR);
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
