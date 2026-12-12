package com.termux.app.controlbar;

import androidx.annotation.NonNull;

import com.termux.app.tiling.desktop.PanePill;

/**
 * The minimised panes' pills above the Dock (the developer, 2026-12-12): each minimised pane of the
 * place in front waits as its titlebar pill, in its own colour, and a tap brings it back. Where the
 * Dock's row already gives a minimised pane a mark (a Workspace without windows) the marks carry
 * them and no pill shows.
 *
 * <p>The row is a band laid along the Dock's top, its bottom {@link #LIFT_DP} above the Dock's
 * drawn top so Home's grabber under it keeps its line; the pills stand centred in slots a
 * fingertip wide. Pure: the view draws the answer.
 */
public final class MinimisedPills {

    /** The band's height, which is also a slot's: a fingertip, in dp. */
    public static final float BAND_DP = 28f;
    /** A slot's width, in dp: the pill and the air for a finger beside it. */
    public static final float SLOT_DP = 40f;
    /** The air between the Dock's drawn top and the band's bottom, in dp: Home's grabber stands in it. */
    public static final float LIFT_DP = 8f;

    private MinimisedPills() {}

    /**
     * Whether the place in front shows its minimised panes as pills: Home always; a Workspace laid
     * out in windows (its Dock row's marks are the windows and give minimised panes none).
     */
    public static boolean shownFor(@NonNull ControlBarFront front) {
        return front.home || !front.windows.isEmpty();
    }

    /** How many of {@code count} pills fit a row {@code widthPx} wide; the rest wait in Overview. */
    public static int fitting(int count, float widthPx, float density) {
        float slot = SLOT_DP * density;
        if (slot <= 0f) return 0;
        return Math.max(0, Math.min(count, (int) Math.floor(widthPx / slot)));
    }

    /** The left edge of slot {@code index} of {@code count}, centred in a row {@code widthPx} wide. */
    public static float slotLeft(int index, int count, float widthPx, float density) {
        float slot = SLOT_DP * density;
        return (widthPx - count * slot) / 2f + index * slot;
    }

    /** The pill in slot {@code index} of {@code count}, {@code left, top, right, bottom}, in a band {@code heightPx} tall. */
    public static void pill(int index, int count, float widthPx, float heightPx, float density,
                            @NonNull float[] out) {
        float centreX = slotLeft(index, count, widthPx, density) + SLOT_DP * density / 2f;
        float centreY = heightPx / 2f;
        float w = PanePill.WIDTH_DP * density / 2f;
        float h = PanePill.HEIGHT_DP * density / 2f;
        out[0] = centreX - w;
        out[1] = centreY - h;
        out[2] = centreX + w;
        out[3] = centreY + h;
    }

    /** The slot of {@code count} under {@code x} (the band's whole height takes it), or -1 beside them. */
    public static int slotAt(float x, int count, float widthPx, float density) {
        if (count <= 0) return -1;
        float slot = SLOT_DP * density;
        float left = slotLeft(0, count, widthPx, density);
        if (x < left || x >= left + count * slot) return -1;
        return Math.min(count - 1, (int) ((x - left) / slot));
    }

    /**
     * How far the band's bottom stands above the host's bottom: {@link #LIFT_DP} above the Dock's
     * drawn top ({@code dockTopAbovePx}), and above the folded tabs' row ({@code foldRowPx}) when
     * one stands there.
     */
    public static float bottomAbovePx(float dockTopAbovePx, int foldRowPx, float density) {
        return dockTopAbovePx + Math.max(0, foldRowPx) + LIFT_DP * density;
    }

    /** The room the panes keep clear above the Dock while a pill waits: the band and its lift. */
    public static int roomPx(boolean shown, float density) {
        return shown ? Math.round((BAND_DP + LIFT_DP) * density) : 0;
    }
}
