package com.termux.app.controlbar;

/**
 * Where the quick reply's card stands and how its insides nest, pure. The card stands centred
 * across the screen a gap above the floor (the bar's top, or the keyboard's when it is up,
 * whichever is higher), below the status bar; it is as wide as a sheet and never wider than the
 * room. It is as tall as its contents want; when the room is short (the keyboard up on a small
 * screen) it shows fewer message lines, down to one, and then shrinks to the room.
 *
 * <p>Nothing clips at the corners: the inner padding is at least the depth a round corner of the
 * card's radius cuts in at 45 degrees, and the reply field and the message area take the card's
 * radius less that padding, so their corners run concentric with the card's.
 */
public final class QuickReplyGeometry {

    /** The card's width at font scale 1, and its gutter from the screen's sides, in dp. */
    public static final float WIDTH_DP = 400f;
    public static final float GUTTER_DP = 12f;
    /** The card's gap above the floor and below the status bar, in dp. */
    public static final float GAP_DP = 12f;
    /** The least inner padding, in dp. */
    public static final float PAD_DP = 12f;
    /** The header row (icon, sender and title), a message line and the reply field, in dp at font scale 1. */
    public static final float HEADER_DP = 40f;
    public static final float LINE_DP = 20f;
    public static final float FIELD_DP = 48f;
    /** The space between the header, the messages and the field, in dp. */
    public static final float SPACING_DP = 8f;
    /** How deep a round corner cuts into a square at 45 degrees, as a part of its radius: 1 - cos 45. */
    static final float CORNER_CUT = 0.2929f;

    /** The card's box in the host, px, and how its insides are laid. */
    public static final class Box {
        public final int left;
        public final int top;
        public final int right;
        public final int bottom;
        /** The inner padding on every side. */
        public final int pad;
        /** The reply field's and the message area's corner radius. */
        public final float innerRadius;
        /** How many message lines fit. */
        public final int lines;

        Box(int left, int top, int right, int bottom, int pad, float innerRadius, int lines) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
            this.pad = pad;
            this.innerRadius = innerRadius;
            this.lines = lines;
        }

        public int width() {
            return right - left;
        }

        public int height() {
            return bottom - top;
        }
    }

    private QuickReplyGeometry() {
    }

    /** The inner padding for a card of {@code radiusPx}. */
    public static int pad(float radiusPx, float density) {
        return Math.round(Math.max(PAD_DP * density, radiusPx * CORNER_CUT));
    }

    /** The radius of what nests inside a card of {@code radiusPx} padded {@code padPx}. */
    public static float innerRadius(float radiusPx, int padPx) {
        return Math.max(0f, radiusPx - padPx);
    }

    /**
     * The card in a host {@code hostW} wide, between {@code freeTop} (below the status bar) and
     * {@code floor} (the bar's or the keyboard's top), px, for {@code wantLines} message lines.
     */
    public static Box place(int hostW, int freeTop, int floor, int wantLines, float radiusPx,
                            float density, float fontScale) {
        float scale = Math.max(1f, fontScale);
        int pad = pad(radiusPx, density);
        int gutter = Math.round(GUTTER_DP * density);
        int gap = Math.round(GAP_DP * density);
        int width = Math.max(0, Math.min(Math.round(WIDTH_DP * density * scale), hostW - 2 * gutter));
        int left = (hostW - width) / 2;
        int bottom = floor - gap;
        int top0 = freeTop + gap;
        int room = Math.max(0, bottom - top0);
        int header = Math.round(HEADER_DP * density * scale);
        int field = Math.round(FIELD_DP * density * scale);
        int spacing = Math.round(SPACING_DP * density);
        int line = Math.round(LINE_DP * density * scale);
        int fixed = 2 * pad + header + field + 2 * spacing;
        int lines = Math.max(1, Math.min(Math.max(1, wantLines), QuickReplyPicks.MAX_LINES));
        while (lines > 1 && fixed + lines * line > room) lines--;
        int height = Math.min(room, fixed + lines * line);
        return new Box(left, bottom - height, left + width, bottom, pad,
            innerRadius(radiusPx, pad), lines);
    }
}
