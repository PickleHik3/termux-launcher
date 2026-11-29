package com.termux.app.chrome.wallpaper;

/**
 * How the making screen shares its room between the preview and the controls: the preview is the
 * point of the screen. Wider than tall, the controls take a column beside the preview and the
 * preview the full height; otherwise the controls sit under the preview in a scroll held to
 * {@link #SHARE} of the height (never under {@link #MIN_CONTROLS_DP}, a few rows), and the preview
 * takes the rest.
 */
final class LayeredPreviewRoom {
    /** The most of the height the controls' scroll takes under the preview. */
    static final float SHARE = 0.3f;
    /** The least the controls' scroll is offered under the preview, so a few rows always show. */
    static final int MIN_CONTROLS_DP = 168;
    /** The controls' column beside the preview: a share of the width, held between two widths. */
    static final float SIDE_SHARE = 0.4f;
    static final int SIDE_MIN_DP = 300;
    static final int SIDE_MAX_DP = 440;

    private LayeredPreviewRoom() {}

    /** True when the controls go beside the preview. */
    static boolean beside(int width, int height) {
        return width > height;
    }

    /** The most height the controls' scroll may take under a preview, in a room {@code height} tall. */
    static int controlsCap(int height, float density) {
        int least = Math.min(Math.round(MIN_CONTROLS_DP * density), height / 2);
        return Math.max(least, Math.round(height * SHARE));
    }

    /** The controls' column width beside a preview, in a room {@code width} wide. */
    static int sideWidth(int width, float density) {
        int wanted = Math.round(width * SIDE_SHARE);
        wanted = Math.max(Math.round(SIDE_MIN_DP * density), Math.min(Math.round(SIDE_MAX_DP * density), wanted));
        return Math.min(wanted, width / 2);
    }
}
