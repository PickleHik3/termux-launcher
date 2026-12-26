package com.termux.app.tiling.desktop;


/**
 * The Workspace cursor's shapes (Workspace Trackpad mode, ADR 0046). Each draws
 * {@code R.drawable.ic_cursor_<name>} (busy and progress step through eight frames,
 * {@code ic_cursor_<name>_0..7}, every {@link #FRAME_MS} while they show). Each has a hotspot, the
 * point that clicks, in the drawable's {@link #VIEWPORT}-unit viewport; {@link #hotspotPx} scales it
 * to the drawn size ({@link #sizeDp}). The table is the cursor set's own ({@code hotspots.json}).
 */
public enum CursorShape {
    DEFAULT(3f, 2f),
    PRESSED(3f, 2f),
    LINK(9.5f, 1.6f),
    TEXT(12f, 12f),
    BUSY(12f, 12f, 8),
    PROGRESS(3f, 2f, 8),
    HANG(12f, 12f),
    NOT_ALLOWED(12f, 12f),
    GRAB(12f, 11f),
    GRABBING(12f, 12f),
    MOVE(12f, 12f),
    RESIZE_EW(12f, 12f),
    RESIZE_NS(12f, 12f),
    RESIZE_NWSE(12f, 12f),
    RESIZE_NESW(12f, 12f),
    CROSSHAIR(12f, 12f);

    /** The drawables' viewport, in units. */
    public static final float VIEWPORT = 24f;
    /** The largest the cursor draws, in dp (on a large screen). */
    public static final float MAX_SIZE_DP = 20f;
    /** The size on a phone, and the smallest it draws, in dp. */
    public static final float MIN_SIZE_DP = 10f;
    /** The smallest width, in dp, at which the cursor draws {@link #MIN_SIZE_DP} (a 1080 px phone at 420 dpi). */
    public static final float PHONE_SMALLEST_WIDTH_DP = 411f;
    /** How long one frame of an animated shape shows, in ms. */
    public static final long FRAME_MS = 100L;

    /** The hotspot in viewport units. */
    public final float hotspotX;
    public final float hotspotY;
    /** How many frames it steps through; 1 for a still shape. */
    public final int frames;

    CursorShape(float hotspotX, float hotspotY) {
        this(hotspotX, hotspotY, 1);
    }

    CursorShape(float hotspotX, float hotspotY, int frames) {
        this.hotspotX = hotspotX;
        this.hotspotY = hotspotY;
        this.frames = frames;
    }

    public boolean animated() {
        return frames > 1;
    }

    /**
     * The cursor's size in dp on a display whose smallest width is {@code smallestWidthDp}: the
     * phone size at a phone's width, growing in proportion with it, never past {@link #MAX_SIZE_DP}.
     */
    public static float sizeDp(float smallestWidthDp) {
        float size = MIN_SIZE_DP * smallestWidthDp / PHONE_SMALLEST_WIDTH_DP;
        return Math.max(MIN_SIZE_DP, Math.min(MAX_SIZE_DP, size));
    }

    /** A viewport coordinate as px on the cursor drawn {@code sizePx} wide. */
    public static float hotspotPx(float viewportUnits, float sizePx) {
        return viewportUnits / VIEWPORT * sizePx;
    }

    /** The frame showing {@code elapsedMs} after the shape appeared; 0 for a still shape. */
    public int frameAt(long elapsedMs) {
        if (frames <= 1 || elapsedMs <= 0L) return 0;
        return (int) ((elapsedMs / FRAME_MS) % frames);
    }
}
