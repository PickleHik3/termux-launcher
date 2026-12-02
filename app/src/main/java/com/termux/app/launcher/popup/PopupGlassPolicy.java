package com.termux.app.launcher.popup;

import androidx.annotation.Nullable;

import com.termux.app.window.WindowLayer;

/**
 * Where a launcher popup stands and what it wears under Terl (decisions 9 and 10 of
 * {@code project-docs/active/terl-glass-sliders-2026-12-02.md}). Pure, so every rule is tested
 * without a window; {@link LayerPopupWindow} and {@link PopupGlass} apply the answers.
 *
 * <ul>
 *   <li><b>Where</b>: under Terl a popup joins the {@link WindowLayer#SHEETS} host of the launcher's
 *   own window, the last layer the glass recorder reaches, so its Live glass shows the windows,
 *   the Dock and the icons beneath it. A popup opened from the editor or the notices (layers the
 *   recorder does not reach, and that would stand over a popup in the sheets) or from a view in no
 *   layer keeps a window of its own. With Terl off every popup keeps its window.</li>
 *   <li><b>What</b>: under Terl the popup is the Look's glass where it holds a Live picture, and a
 *   solid card in the Tint colour everywhere else (no slot, no blur, no recorder, a window of its
 *   own): never the stored wallpaper frame, never a frozen Snapshot.</li>
 * </ul>
 */
public final class PopupGlassPolicy {

    /** The layer a hosted popup joins. */
    public static final WindowLayer LAYER = WindowLayer.SHEETS;

    private PopupGlassPolicy() {}

    /**
     * Whether a popup opened from a view in {@code hostLayer} stands in {@link #LAYER} of the
     * launcher's window rather than in a window of its own.
     */
    public static boolean hostedInLayer(boolean terl, @Nullable WindowLayer hostLayer) {
        return terl && hostLayer != null && !hostLayer.isAbove(LAYER);
    }

    /**
     * Whether the popup asks for a Live picture at all: under Terl, standing in the layer, with a
     * blur to cut it at. Otherwise it is the solid card from the start.
     */
    public static boolean asksLive(boolean terl, boolean hostedInLayer, int blurDp) {
        return terl && hostedInLayer && blurDp > 0;
    }

    /**
     * The alpha, 0..255, of the Tint fill laid over the popup: the Look's opacity over a Live
     * picture, fully solid without one.
     */
    public static int fillAlpha(boolean live, int opacityPercent) {
        if (!live) return 255;
        int percent = Math.max(0, Math.min(100, opacityPercent));
        return Math.round(255f * (percent / 100f));
    }

    /** The fill colour: the Tint's colour {@code tintRgb} at {@link #fillAlpha}. */
    public static int fillColor(int tintRgb, boolean live, int opacityPercent) {
        return (fillAlpha(live, opacityPercent) << 24) | (tintRgb & 0x00FFFFFF);
    }
}
