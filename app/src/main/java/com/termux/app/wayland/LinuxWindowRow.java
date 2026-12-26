package com.termux.app.wayland;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Where a Linux window stands and what it shows (spec #384, "The window contract"): its place in
 * the Terminal's row, its chip's name, whether it holds a surface, where its app's pixels start
 * and where a dialog draws over its parent. Pure; the controller and the page view apply the answers.
 */
public final class LinuxWindowRow {

    private LinuxWindowRow() {}

    /**
     * A Linux window's chip name: its app's name from the desktop entry, else what its app id says, else
     * {@code fallback}. Never the window's title, which the app changes as it likes.
     */
    @NonNull
    public static String chipLabel(@Nullable String appName, @Nullable String appId,
                                   @NonNull String fallback) {
        if (appName != null && !appName.trim().isEmpty()) return appName.trim();
        if (appId != null && !appId.trim().isEmpty()) return com.termux.app.x11.DisplayWindowName.fromId(appId);
        return fallback;
    }

    /**
     * Whether a window gets a page of its own: a dialog whose parent is open draws over the
     * parent's window instead.
     */
    public static boolean ownsPage(long parentId, boolean parentOpen) {
        return parentId == 0L || !parentOpen;
    }

    /** Where a window stands (see {@link #placement}). */
    public static final int PLACE_ROW = 0;
    public static final int PLACE_OVER_PARENT = 1;
    public static final int PLACE_OVER_FRONT = 2;

    /** The class in a window's flags: 0 Main, 1 Dialog, 2 Fixed, 3 Transient; anything unknown reads Main. */
    public static int windowClass(int flags) {
        int cls = (flags & ILinuxWindows.WINDOW_CLASS_MASK) >>> ILinuxWindows.WINDOW_CLASS_SHIFT;
        return cls >= ILinuxWindows.WINDOW_CLASS_MAIN && cls <= ILinuxWindows.WINDOW_CLASS_TRANSIENT
            ? cls : ILinuxWindows.WINDOW_CLASS_MAIN;
    }

    /** Whether the window is a layer surface (an overlay or top layer launcher or bubble), not a window of the row. */
    public static boolean isLayer(int flags) {
        return (flags & ILinuxWindows.WINDOW_LAYER) != 0;
    }

    /** Whether the service re-sent this window to a newly registered launcher (it was open before). */
    public static boolean replayed(int flags) {
        return (flags & ILinuxWindows.WINDOW_REPLAYED) != 0;
    }

    /**
     * Where a window of {@code windowClass} stands: a place of its own in the row (Main, Fixed), over its open parent (a dialog with a parent, and today's
     * rule for Main), or over the page in front (a Dialog without an open parent, and Transient).
     */
    public static int placement(int windowClass, long parentId, boolean parentOpen) {
        switch (windowClass) {
            case ILinuxWindows.WINDOW_CLASS_TRANSIENT:
                return PLACE_OVER_FRONT;
            case ILinuxWindows.WINDOW_CLASS_FIXED:
                return PLACE_ROW;
            case ILinuxWindows.WINDOW_CLASS_DIALOG:
                return parentId != 0L && parentOpen ? PLACE_OVER_PARENT : PLACE_OVER_FRONT;
            default:
                return ownsPage(parentId, parentOpen) ? PLACE_ROW : PLACE_OVER_PARENT;
        }
    }

    /**
     * Whether a dialog that opens over {@code parentId} takes the keys: the user is in that window
     * or in another dialog over it. A terminal or another tile the user is in keeps them.
     */
    public static boolean dialogTakesFocus(long focusedId, long parentId, boolean focusedIsDialogOfParent) {
        return parentId != 0L && (focusedId == parentId || focusedIsDialogOfParent);
    }

    /** Whether a window of {@code windowClass} gets a page of its own in the row. */
    public static boolean ownsPage(int windowClass, long parentId, boolean parentOpen) {
        return placement(windowClass, parentId, parentOpen) == PLACE_ROW;
    }

    /**
     * Where a dialog draws over its parent's area of {@code parentW} x {@code parentH}: centred,
     * at its own drawn size but never larger than the area. {@code out} gets left, top, width,
     * height; a dialog that has not drawn yet (0) takes the area's size until it has.
     */
    public static void dialogFrame(int parentW, int parentH, int drawnW, int drawnH, @NonNull int[] out) {
        int w = drawnW > 0 ? Math.min(drawnW, parentW) : parentW;
        int h = drawnH > 0 ? Math.min(drawnH, parentH) : parentH;
        out[0] = Math.max(0, (parentW - w) / 2);
        out[1] = Math.max(0, (parentH - h) / 2);
        out[2] = Math.max(0, w);
        out[3] = Math.max(0, h);
    }

    /**
     * {@code px} drawn at scale {@code from}, restated at scale {@code to}: the same logical size.
     * Unchanged when either scale is unknown (not above 0), they are equal, or {@code px} is not
     * a size yet.
     */
    public static int rescaledPx(int px, float from, float to) {
        if (px <= 0 || !(from > 0f) || !(to > 0f) || from == to) return px;
        return Math.max(1, Math.round(px * to / from));
    }

    /**
     * Where a layer surface of {@code w} x {@code h} (its drawn size, else the size the host
     * configured it with) stands in a slot of {@code slotW} x {@code slotH}: on an axis it is
     * anchored to one edge it sits that far in by its margin, anchored to both it is centred
     * between the margins, anchored to neither it is centred. Never larger than the slot. {@code
     * margins} is top, right, bottom, left in px; {@code out} gets left, top, width, height.
     * Exclusive zones are ignored.
     */
    public static void layerFrame(int slotW, int slotH, int w, int h, int anchor, @NonNull int[] margins,
                                  @NonNull int[] out) {
        int fw = Math.max(1, Math.min(w > 0 ? w : slotW, Math.max(1, slotW)));
        int fh = Math.max(1, Math.min(h > 0 ? h : slotH, Math.max(1, slotH)));
        out[0] = along(slotW, fw, margins[3], margins[1], (anchor & ILinuxWindows.LAYER_ANCHOR_LEFT) != 0,
            (anchor & ILinuxWindows.LAYER_ANCHOR_RIGHT) != 0);
        out[1] = along(slotH, fh, margins[0], margins[2], (anchor & ILinuxWindows.LAYER_ANCHOR_TOP) != 0,
            (anchor & ILinuxWindows.LAYER_ANCHOR_BOTTOM) != 0);
        out[2] = fw;
        out[3] = fh;
    }

    /** One axis of {@link #layerFrame}: the start of a {@code size} long span in {@code room}. */
    private static int along(int room, int size, int startMargin, int endMargin, boolean start, boolean end) {
        int at;
        if (start && end) at = startMargin + (room - startMargin - endMargin - size) / 2;
        else if (start) at = startMargin;
        else if (end) at = room - endMargin - size;
        else at = (room - size) / 2;
        return Math.max(0, Math.min(at, Math.max(0, room - size)));
    }

    /**
     * Where a Fixed window of {@code drawnW} x {@code drawnH} stands in its slot of {@code slotW} x
     * {@code slotH}: centred, at 1:1 when it fits, else scaled down uniformly until it does (never
     * stretched, never larger than 1:1). {@code out} gets the visible frame's left, top, width and
     * height; the result is the scale. A window that has not drawn yet (0) takes the slot, at 1.
     * The view is laid out at the drawn size and scaled about its centre, so touches map through the
     * view's own transform and a touch outside the frame never reaches it.
     */
    public static float fixedFrame(int slotW, int slotH, int drawnW, int drawnH, @NonNull int[] out) {
        float scale = 1f;
        int w = slotW;
        int h = slotH;
        if (drawnW > 0 && drawnH > 0) {
            w = drawnW;
            h = drawnH;
            if (slotW > 0 && slotH > 0 && (drawnW > slotW || drawnH > slotH)) {
                scale = Math.min((float) slotW / drawnW, (float) slotH / drawnH);
                w = Math.max(1, Math.round(drawnW * scale));
                h = Math.max(1, Math.round(drawnH * scale));
            }
        }
        out[0] = Math.max(0, (slotW - w) / 2);
        out[1] = Math.max(0, (slotH - h) / 2);
        out[2] = Math.max(0, w);
        out[3] = Math.max(0, h);
        return scale;
    }

    /** Finest step of a scale the host carries (120ths, wp_fractional_scale_v1). */
    private static final float SCALE_UNITS = 120f;

    /**
     * The scale a Main window draws at in a slot of {@code slotW} x {@code slotH} px, where it would
     * draw at {@code scale} and its app cannot draw itself smaller than {@code leastW} x
     * {@code leastH} of its own units (0: unsaid): finer than {@code scale} as far as the app needs to
     * fit, but not under 1, where some apps stop following; {@link #fitFrame} does the rest.
     */
    public static float fitScale(float scale, int leastW, int leastH, int slotW, int slotH) {
        float fit = scale;
        if (leastW > 0 && slotW > 0) fit = Math.min(fit, (float) slotW / leastW);
        if (leastH > 0 && slotH > 0) fit = Math.min(fit, (float) slotH / leastH);
        if (fit >= scale) return scale;
        // Down to a step the host carries exactly: rounded up, the app would be a unit too big again.
        return Math.min(scale, Math.max(1f, (float) Math.floor(fit * SCALE_UNITS) / SCALE_UNITS));
    }

    /** How much bigger an app must be able to draw before a scale it was made to fit with is given up. */
    private static final float REFIT_SHARE = 1.1f;

    /**
     * {@link #fitScale} for a window that draws at {@code kept} in this slot already (0: not yet). An
     * app's least size moves a little with its scale, as its text rounds to whole pixels (Firefox:
     * 499 units at one step, 506 at the next), so what fits at one scale asks for the other, for
     * ever. The finer one that fits is kept, unless the app could draw clearly bigger.
     */
    public static float settledScale(float kept, float fit) {
        return kept > 0f && fit > kept && fit < kept * REFIT_SHARE ? kept : fit;
    }

    /**
     * The size, into {@code out}, to lay out a Main window's view at in its slot when its app cannot
     * draw itself smaller than {@code leastW} x {@code leastH} px, and the scale to show the view at:
     * the slot's own size at 1 when the app fits it, else as much bigger, the same on both axes, as
     * makes the app fit, so that shown smaller it fills the slot in its true shape. No side is laid
     * out over {@code maxSide} unless the app needs it: past it a frame is cut, so in a thin slot the
     * app stands in the slot's middle instead of filling it.
     */
    public static float fitFrame(int slotW, int slotH, float leastW, float leastH, int maxSide, @NonNull int[] out) {
        out[0] = slotW;
        out[1] = slotH;
        if (slotW <= 0 || slotH <= 0) return 1f;
        float over = Math.max(leastW / slotW, leastH / slotH);
        // Up to a pixel over is a rounding of the scale, not an app that does not fit.
        if (leastW <= slotW + 1f && leastH <= slotH + 1f) return 1f;
        out[0] = fitSide(slotW * over, leastW, maxSide);
        out[1] = fitSide(slotH * over, leastH, maxSide);
        return 1f / over;
    }

    private static int fitSide(float side, float least, int maxSide) {
        return (int) Math.ceil(Math.max(Math.min(side, maxSide), least) - 1e-3f);
    }

    /**
     * The width a window's scale is chosen for ({@link LinuxDisplayScale#windowScale}): its slot's
     * when its view is laid out at its drawn size (a Fixed window, a Main one shown whole), else its
     * view's. A slot not laid out yet ({@code slotPx <= 0}) leaves the view's.
     */
    public static int scaleWidth(boolean atDrawn, int viewPx, int slotPx) {
        return atDrawn && slotPx > 0 ? slotPx : viewPx;
    }

    /**
     * A touch at {@code v} px along an axis of a view {@code viewPx} long, in the units of the size
     * the host was told ({@code sentPx}), which it maps onto the app. They differ for a Main window
     * shown whole at its drawn size while it is told its slot's ({@link #fixedFrame}); otherwise
     * they are equal and the touch passes unchanged, as it does before either size is known.
     */
    public static float toConfigured(float v, int viewPx, int sentPx) {
        if (viewPx <= 0 || sentPx <= 0 || viewPx == sentPx) return v;
        return v * sentPx / viewPx;
    }
}
