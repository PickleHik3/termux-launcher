package com.termux.app.tiling.desktop;

import androidx.annotation.Nullable;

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

    /**
     * A Linux client's cursor name (wl_pointer.set_cursor's shape: a CSS cursor name or an X cursor
     * name) as a shape; null for a name it has none for, or none.
     */
    @Nullable
    public static CursorShape fromClientName(@Nullable String name) {
        if (name == null) return null;
        switch (name) {
            case "default": case "left_ptr": case "arrow": case "top_left_arrow": case "context-menu":
                return DEFAULT;
            case "pointer": case "hand": case "hand1": case "hand2": case "pointing_hand":
                return LINK;
            case "text": case "xterm": case "ibeam": case "vertical-text":
                return TEXT;
            case "wait": case "watch":
                return BUSY;
            case "progress": case "left_ptr_watch": case "half-busy":
                return PROGRESS;
            case "not-allowed": case "no-drop": case "forbidden": case "crossed_circle":
                return NOT_ALLOWED;
            case "grab": case "openhand":
                return GRAB;
            case "grabbing": case "closedhand": case "dnd-move":
                return GRABBING;
            case "move": case "all-scroll": case "fleur": case "size_all":
                return MOVE;
            case "ew-resize": case "col-resize": case "e-resize": case "w-resize":
            case "sb_h_double_arrow": case "h_double_arrow": case "size_hor":
                return RESIZE_EW;
            case "ns-resize": case "row-resize": case "n-resize": case "s-resize":
            case "sb_v_double_arrow": case "v_double_arrow": case "size_ver":
                return RESIZE_NS;
            case "nwse-resize": case "nw-resize": case "se-resize": case "size_fdiag":
            case "top_left_corner": case "bottom_right_corner":
                return RESIZE_NWSE;
            case "nesw-resize": case "ne-resize": case "sw-resize": case "size_bdiag":
            case "top_right_corner": case "bottom_left_corner":
                return RESIZE_NESW;
            case "crosshair": case "cross": case "tcross": case "cell":
                return CROSSHAIR;
            default:
                return null;
        }
    }
}
