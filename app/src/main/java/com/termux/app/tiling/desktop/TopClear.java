package com.termux.app.tiling.desktop;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.CameraHoleGeometry;
import com.termux.app.chrome.FullScreenCornerPolicy;

/**
 * What a pane keeps clear of the camera in Full screen, pure. The pane's ground runs up to the
 * screen's top; its text starts under the camera's box, and its title bar stands beside it.
 * In px down and across the pane.
 */
final class TopClear {

    /** The least room the name and the pill need on either side of the camera, dp. */
    static final float SIDE_DP = 48f;

    /** {@link #gapToPx} at the pane's right end, whatever its frame's width rounds to. */
    static final int END = Integer.MAX_VALUE;

    /** How far down the pane its text starts; 0 with no camera over it. */
    final int reachPx;
    /** Where the title bar stands down the pane; -1 where the camera leaves it no room beside it. */
    final int barTopPx;
    /**
     * The camera across that bar, from and to, in the pane's x; equal when it stands clear of it.
     * From 0, or to {@link #END}, that end of the bar is given up and its parts keep to the rest.
     */
    final int gapFromPx;
    final int gapToPx;

    TopClear(int reachPx, int barTopPx, int gapFromPx, int gapToPx) {
        this.reachPx = reachPx;
        this.barTopPx = barTopPx;
        this.gapFromPx = gapFromPx;
        this.gapToPx = gapToPx;
    }

    /**
     * The answer for a pane from {@code left} to {@code right} with its top at {@code top}, all in
     * window px like the camera's {@code box} (null for none), whose title bar, {@code barPx} tall,
     * would stand {@code barTopPx} down it; null when nothing of the pane moves. {@code anywhere}
     * says the pane may stand at any place across the screen: it then clears the camera's whole band.
     */
    @Nullable
    static TopClear of(@Nullable int[] box, int left, int top, int right, int barTopPx, int barPx,
                       boolean anywhere, float density) {
        if (box == null) return barTopPx > 0 ? new TopClear(0, barTopPx, 0, 0) : null;
        int reach = FullScreenCornerPolicy.paneTextTopInsetPx(true, anywhere ? box[0] : left, top,
            anywhere ? box[2] : right, box[0], box[2], box[3]);
        if (reach <= 0) return barTopPx > 0 ? new TopClear(0, barTopPx, 0, 0) : null;
        if (anywhere) return new TopClear(reach, -1, 0, 0);
        CameraHoleGeometry.Split split = CameraHoleGeometry.split(box, left, top + barTopPx, right,
            top + barTopPx + barPx, Math.round(SIDE_DP * density));
        switch (split.kind) {
            case NONE:
                return new TopClear(reach, barTopPx, 0, 0);
            case TWO:
                return new TopClear(reach, barTopPx, split.leftCardRightPx - left, split.rightCardLeftPx - left);
            case TRIM_LEFT:
                return new TopClear(reach, barTopPx, 0, split.rightCardLeftPx - left);
            case TRIM_RIGHT:
                return new TopClear(reach, barTopPx, split.leftCardRightPx - left, END);
            default:
                return new TopClear(reach, -1, 0, 0);
        }
    }

    @Override
    public boolean equals(@Nullable Object other) {
        if (this == other) return true;
        if (!(other instanceof TopClear)) return false;
        TopClear c = (TopClear) other;
        return reachPx == c.reachPx && barTopPx == c.barTopPx && gapFromPx == c.gapFromPx
            && gapToPx == c.gapToPx;
    }

    @Override
    public int hashCode() {
        return ((reachPx * 31 + barTopPx) * 31 + gapFromPx) * 31 + gapToPx;
    }

    @NonNull
    @Override
    public String toString() {
        return "TopClear{" + reachPx + ", bar " + barTopPx + ", gap " + gapFromPx + ".." + gapToPx + "}";
    }
}
