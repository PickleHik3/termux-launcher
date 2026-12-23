package com.termux.app.wayland;

/**
 * Whether a Linux window may stand on its own SurfaceFlinger layer, and which ones do
 * (docs/adr/0058-linux-windows-at-rest-own-a-layer.md). Pure: the controller fills {@link Inputs}
 * from the facts' owners and {@link LinuxLayers} acts on the answer.
 *
 * <p>A window on its layer shows every frame it posts without the launcher drawing, but the layer
 * takes no alpha, tilt, outline or glass, so it is allowed only while nothing composes it: an
 * opaque window, shown whole and at rest, alone, under no glass that records it (a recording
 * cannot draw a layer, so the glass would show it sharp), whose rect meets no rounded corner or whose frame
 * or page paints its corners over it (the corner mask). "Opaque" lets a client's own rounded
 * corners through ({@link Inputs#clearCornerPx}) only where that mask paints them over
 * (docs/adr/0062-windows-with-shadows-rounded-corners-or-a-content-subsurface-stand-on-their-own-layers.md). Any "no" demotes at once; a "yes" promotes
 * only after the window has rested and kept posting for {@link #DWELL_MS}, and only those
 * {@link #chooseSet} picks within {@link LinuxLayerBudget}.
 */
final class LinuxLayerPolicy {

    /** How long a window rests, posting, before it is promoted (Chromium waits 2 s; swipes are quicker). */
    static final long DWELL_MS = 600L;
    /** Frames the window must post during the dwell: an idle window costs nothing and stays put. */
    static final int DWELL_FRAMES = 12;
    /** The layer's first frame must arrive within this, else the window stays a TextureView for good. */
    static final long PROMOTE_BACKSTOP_MS = 300L;
    /** A demotion waits at most this for the TextureView's fresh frame, then swaps regardless. */
    static final long DEMOTE_BACKSTOP_MS = 160L;
    /** From Android 12 a SurfaceView's position and scale follow its view in the same frame (BLAST). */
    static final int MIN_SDK = 31;

    /** The facts, filled in place by the controller (reused: no allocation per check). */
    static final class Inputs {
        /** Own layers are on: not turned off by the debug view-only preference. */
        boolean switchOn;
        /** The platform is at least {@link #MIN_SDK}. */
        boolean sdkOk;
        /** Bound to the page in front (or full screen), attached and visible, its surface held. */
        boolean shown;
        /** A Main window of the row (or full screen), an app's or a whole desktop's: not a dialog, Float, pane or layer. */
        boolean mainWindow;
        /** No dialog, floating window or layer surface of the host shows over it. */
        boolean alone;
        /**
         * Launcher glass that records what is beneath it (Live, or a Snapshot) stands over it: the
         * palette, a sheet, a menu, a Float. A recording cannot draw a layer, so on one the window
         * would show through that glass sharp; on its view the glass blurs it.
         */
        boolean underGlass;
        /** The host told that its posted pixels are all opaque, but for the corner squares {@link #clearCornerPx} names. */
        boolean opaque;
        /** The side of the corner squares the window itself leaves see-through (a client's rounded corners), px; 0 for none. */
        int clearCornerPx;
        /** The window's rect reaches all four corners of what paints the corner mask (the tile's frame, or the page). */
        boolean fillsCorners;
        /** The view stands untransformed: scale 1, no translation or rotation, alpha 1. */
        boolean plainTransform;
        /** Its rect meets none of the page's rounded corners ({@link #clearOfCorners}). */
        boolean cornersClear;
        /** The page can paint its corners over the layer (the corner mask has a picture to paint). */
        boolean cornerMaskReady;
        /** The wall, the keyboard, the geometry or a layout session is in motion. */
        boolean motion;
        /** A promotion of this window already failed: it stays on the TextureView. */
        boolean failed;
        /** A tile of the Trmx desktop (its frame rounds it), not a window of the row or full screen. */
        boolean tile;
        /** The whole view is inside the window's visible area, unclipped and unscaled (a tile on the current Workspace). */
        boolean onScreen;
        /** Nothing moves, sinks, fades or resizes the tile's frame or its strip ({@link LinuxLayerFrame#layerAtRest}); true off the desktop. */
        boolean frameAtRest;
        /** Why the corners cannot be masked, for the log ({@link LinuxLayerFrame#CORNERS_FLOAT} and the like); null: just "corners". */
        @androidx.annotation.Nullable String cornersNo;
        /** The view's rect in the window, left, top, right, bottom; it must not change while the window rests. */
        final int[] pose = new int[4];
        /**
         * The radius the tile's frame or the page rounds the window with, px; 0 for square. Its
         * corner mask is cut to it at promotion, so it must not change while the window rests.
         */
        float cornerPx;
    }


    private LinuxLayerPolicy() {}

    /** Everything but time allows the window on its own layer. */
    static boolean mayPromote(Inputs in) {
        return firstNo(in) == null;
    }

    /**
     * The first input that keeps the window off its own layer, by name (for the debug log), or
     * null when every input allows it. Constant strings: nothing is allocated.
     */
    @androidx.annotation.Nullable
    static String firstNo(Inputs in) {
        if (!in.switchOn) return "switch";
        if (!in.sdkOk) return "sdk";
        if (in.failed) return "failed";
        if (!in.shown) return "shown";
        if (!in.onScreen) return "onScreen";
        if (!in.mainWindow) return "mainWindow";
        if (!in.alone) return "alone";
        if (in.underGlass) return "glass";
        if (!in.opaque) return "opaque";
        if (!clearCornersCovered(in)) return "clearCorners";
        if (!in.plainTransform) return "plainTransform";
        if (!in.cornersClear && !in.cornerMaskReady) return in.cornersNo != null ? in.cornersNo : "corners";
        if (in.motion) return "motion";
        if (!in.frameAtRest) return "frameMotion";
        return null;
    }

    /**
     * True when what the window leaves see-through in its corners (the host's clear corner, a
     * client's rounded frame) is painted over: there is none, or the corner mask is ready, the
     * window reaches the corners it paints, and its radius is at least the clear corner's side
     * (a larger radius cuts away more of the corner, so the see-through pixels lie under it).
     */
    static boolean clearCornersCovered(Inputs in) {
        if (in.clearCornerPx <= 0) return true;
        return in.cornerMaskReady && in.fillsCorners && in.cornerPx >= in.clearCornerPx;
    }

    /**
     * Why a window no longer rests where it came to rest ({@code restPose}, {@code restCornerPx}),
     * by name for the log, or null while it does: it moved (a slide, a drag, a resize), or its
     * corners changed (a Look or corner setting; its mask was cut to the old ones). Promotion
     * starts a rest over on the same answer that demotes, so the two never disagree.
     */
    @androidx.annotation.Nullable
    static String restBroken(Inputs in, int[] restPose, float restCornerPx) {
        if (!samePose(in.pose, restPose)) return "moved";
        if (in.cornerPx != restCornerPx) return "corners changed";
        return null;
    }

    /** True when two poses ({@link Inputs#pose}) are the same rect: the window has not moved. */
    private static boolean samePose(int[] a, int[] b) {
        return a[0] == b[0] && a[1] == b[1] && a[2] == b[2] && a[3] == b[3];
    }

    /** A window that may stand on its own layer, as {@link #chooseSet} weighs it. */
    static final class Candidate {
        final long id;
        /** On its layer, or moving there, now. */
        final boolean promoted;
        final boolean focused;
        /** When its view last latched a frame (uptime ms); a promoted window's last check. */
        final long lastFrameMs;
        /** What its layer holds, or would: {@link LinuxLayerBudget#estimate} until the host tells. */
        final long bytes;

        Candidate(long id, boolean promoted, boolean focused, long lastFrameMs, long bytes) {
            this.id = id;
            this.promoted = promoted;
            this.focused = focused;
            this.lastFrameMs = lastFrameMs;
            this.bytes = bytes;
        }
    }

    /**
     * Which of {@code candidates} (each one that {@link #mayPromote may promote}) stand on their
     * own layers within {@code budgetBytes}: the promoted ones first, so the choice never flaps,
     * then the focused window, then the most recently posting. A window whose layer would pass
     * the budget waits; a smaller one after it may still fit. Returns the chosen ids in that order.
     */
    @androidx.annotation.NonNull
    static java.util.List<Long> chooseSet(@androidx.annotation.NonNull java.util.List<Candidate> candidates, long budgetBytes) {
        java.util.List<Candidate> order = new java.util.ArrayList<>(candidates);
        java.util.Collections.sort(order, (a, b) -> {
            if (a.promoted != b.promoted) return a.promoted ? -1 : 1;
            if (a.focused != b.focused) return a.focused ? -1 : 1;
            return Long.compare(b.lastFrameMs, a.lastFrameMs);
        });
        java.util.List<Long> chosen = new java.util.ArrayList<>();
        long used = 0;
        for (Candidate c : order) {
            if (used + c.bytes > budgetBytes) continue;
            used += c.bytes;
            chosen.add(c.id);
        }
        return chosen;
    }

    /**
     * A window that {@link #mayPromote may promote} has rested since {@code restSinceMs} and
     * posted {@code frames} frames since: promote now.
     */
    static boolean dwellDone(long nowMs, long restSinceMs, int frames) {
        return nowMs - restSinceMs >= DWELL_MS && frames >= DWELL_FRAMES;
    }

    /**
     * True when the rect {@code l, t, r, b} reaches all four corners of a {@code width} x
     * {@code height} area, within {@code slack} pixels: what a corner mask painted at that area's
     * corners then covers the rect's own.
     */
    static boolean reachesCorners(int l, int t, int r, int b, int width, int height, int slack) {
        return l <= slack && t <= slack && r >= width - slack && b >= height - slack;
    }

    /**
     * True when the rect {@code l, t, r, b} (page pixels) overlaps none of the four
     * {@code radius} x {@code radius} corner squares of a {@code width} x {@code height} page.
     * The layer cannot be rounded (no public API) and its view's hole is square, so a window that
     * reaches a rounded corner would show square there. Radius 0 is always clear.
     */
    static boolean clearOfCorners(int l, int t, int r, int b, int width, int height, float radius) {
        if (radius <= 0f) return true;
        if (r <= l || b <= t) return false;
        float leftBand = radius;
        float rightBand = width - radius;
        float topBand = radius;
        float bottomBand = height - radius;
        boolean meetsLeft = l < leftBand;
        boolean meetsRight = r > rightBand;
        boolean meetsTop = t < topBand;
        boolean meetsBottom = b > bottomBand;
        return !(meetsLeft && meetsTop || meetsRight && meetsTop || meetsLeft && meetsBottom
            || meetsRight && meetsBottom);
    }
}
