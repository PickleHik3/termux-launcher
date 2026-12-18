package com.termux.app.launcher.popup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.look.TrmxGlass;
import com.termux.app.window.WindowLayer;

/**
 * Where a launcher popup stands and what it wears (decisions 9 and 10 of
 * {@code project-docs/active/terl-glass-sliders-2026-12-02.md}). Pure, so every rule is tested
 * without a window; {@link LayerPopupWindow} and {@link PopupGlass} apply the answers.
 *
 * <ul>
 *   <li><b>Where</b>: a popup joins the {@link WindowLayer#SHEETS} host of the launcher's
 *   own window, the last layer the glass recorder reaches, so its Live glass shows the windows,
 *   the Dock and the icons beneath it. A popup opened from the editor or the notices (layers the
 *   recorder does not reach, and that would stand over a popup in the sheets) or from a view in no
 *   layer keeps a window of its own.</li>
 *   <li><b>What</b>: the popup is the Look's glass where it holds a Live picture; a
 *   Look with no Blur (Prism, Solid) in the layer is the Look's fill over what is really beneath
 *   it, which needs no picture ({@link Kind#CLEAR}, 2026-12-11); a solid card in the Tint colour
 *   everywhere else (no slot, no blur, no recorder, a window of its own): never the stored
 *   wallpaper frame, never a frozen Snapshot.</li>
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
    public static boolean hostedInLayer(@Nullable WindowLayer hostLayer) {
        return hostLayer != null && !hostLayer.isAbove(LAYER);
    }

    /** What a popup's glass is made of. */
    public enum Kind {
        /** The Look's fill over a Live picture of what is beneath, cut at its Blur. */
        LIVE,
        /**
         * The Look's fill alone over what is really beneath: a popup in the layer under a Look
         * with no Blur, which an unblurred picture would only repeat.
         */
        CLEAR,
        /** The solid card in the Tint colour. */
        SOLID;

        /** Whether what is beneath shows through the fill, so the fill wears the Look's opacity. */
        public boolean seesThrough() {
            return this != SOLID;
        }
    }

    /** {@link Kind} of a popup, {@code hostedInLayer} or not, at {@code blurDp}. */
    @NonNull
    public static Kind kind(boolean hostedInLayer, int blurDp) {
        if (!hostedInLayer) return Kind.SOLID;
        return blurDp > 0 ? Kind.LIVE : Kind.CLEAR;
    }

    /**
     * Whether the popup asks for a Live picture at all: standing in the layer, with a
     * blur to cut it at. Otherwise it is the solid card from the start.
     */
    public static boolean asksLive(boolean hostedInLayer, int blurDp) {
        return hostedInLayer && blurDp > 0;
    }

    /**
     * Whether a popup stands on another glass surface: it opens from a sheet (Overview, the
     * drawer, the palette), which it always stands on, or a glass surface lies under its middle
     * once it is placed (a window, the dock, the bar, a widget). There it is a fill, not more
     * glass ({@link #fillFloorPercent}), so it stands clearly above the glass it opens over; over
     * the bare wallpaper it wears the Look.
     */
    public static boolean standsOnGlass(@Nullable WindowLayer anchorLayer, boolean glassUnderMiddle) {
        return glassUnderMiddle || anchorLayer == WindowLayer.SHEETS;
    }

    /**
     * The opacity, percent, a popup wears over the Look's {@code lookOpacityPercent}: on glass at
     * least {@link TrmxGlass#ELEMENT_FILL_PERCENT}, as every element on glass; elsewhere the Look's.
     */
    public static int fillFloorPercent(boolean onGlass, int lookOpacityPercent) {
        if (!onGlass) return lookOpacityPercent;
        return Math.min(100, Math.round(TrmxGlass.elementFillPercent(lookOpacityPercent)));
    }

    /**
     * The alpha, 0..255, of the Tint fill laid over the popup: the Look's opacity where what is
     * beneath shows ({@code live}: a Live picture, or {@link Kind#CLEAR}), fully solid otherwise.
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
