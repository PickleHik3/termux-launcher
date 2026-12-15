package com.termux.app.controlbar;

import android.graphics.RectF;

import androidx.annotation.NonNull;

/**
 * The ring round the match Enter opens while the Dock's row shows app-search results, as a pure
 * function: it wraps the icon as drawn, one even gap out on every side, and never leaves the row's
 * inner band, so it cannot run over the plate's border. The view only draws {@link Result}.
 *
 * <p>The ring is concentric with the icon: its corner is the icon's corner plus the gap. Where the
 * band is tighter than icon plus gap, the gap gives way first (down to none), then the ring itself
 * shrinks to the band.
 */
public final class SearchMatchRing {

    /** The air between the icon's edge and the ring's outer edge, dp, the same on all four sides. */
    public static final float GAP_DP = 3f;
    /** The ring's weight, dp; drawn wholly inside the outer edge. */
    public static final float STROKE_DP = 2f;
    /** The corner of an icon drawn as it comes (a square box), as a share of its side. */
    public static final float BOX_CORNER_SHARE = 0.3f;

    private SearchMatchRing() {
    }

    /** What to draw: the outer edge, and the stroked round rect inset by half the stroke. */
    public static final class Result {
        /** The ring's outer edge: never past the band. */
        public final RectF outer = new RectF();
        /** The round rect to stroke: {@link #outer} inset by half of {@link #stroke}. */
        public final RectF strokeRect = new RectF();
        /** The corner of {@link #outer}. */
        public float corner;
        /** The corner of {@link #strokeRect}. */
        public float strokeCorner;
        public float stroke;
        /** The gap that was kept after the band took its share. */
        public float gap;
    }

    /**
     * Places the ring.
     *
     * @param icon the icon as drawn in the cell
     * @param iconCorner the icon's corner: half its side for a circle
     * @param band the row's inner band the outer edge must stay in
     */
    public static void place(@NonNull RectF icon, float iconCorner, @NonNull RectF band,
                             float density, @NonNull Result out) {
        float cx = icon.centerX();
        float cy = icon.centerY();
        float iconHalfW = icon.width() / 2f;
        float iconHalfH = icon.height() / 2f;
        // The room each way from the icon's centre to the band's nearest edge on that axis.
        float roomW = Math.max(0f, Math.min(cx - band.left, band.right - cx));
        float roomH = Math.max(0f, Math.min(cy - band.top, band.bottom - cy));
        float gap = Math.max(0f, Math.min(GAP_DP * density, Math.min(roomW - iconHalfW, roomH - iconHalfH)));
        float halfW = Math.min(iconHalfW + gap, roomW);
        float halfH = Math.min(iconHalfH + gap, roomH);
        out.outer.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH);
        out.gap = gap;
        out.corner = Math.min(Math.max(0f, iconCorner) + gap, Math.min(halfW, halfH));
        out.stroke = Math.min(STROKE_DP * density, Math.min(halfW, halfH));
        float inset = out.stroke / 2f;
        out.strokeRect.set(out.outer.left + inset, out.outer.top + inset, out.outer.right - inset,
            out.outer.bottom - inset);
        out.strokeCorner = Math.max(0f, out.corner - inset);
    }
}
