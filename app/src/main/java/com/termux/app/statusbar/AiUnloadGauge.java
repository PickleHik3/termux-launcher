package com.termux.app.statusbar;

/**
 * The AI glyph as a gauge: how much of the idle window before the model unloads is left, drawn as
 * the robot filling from the bottom and draining from the top.
 *
 * <p>The runtime publishes only the deadline, not the window it was counted from, and the window
 * is the model's load options rather than anything this process can read. So the window is
 * whatever the deadline was ahead of the moment it was seen to move: every use of the model
 * pushes the deadline later and publishes it, and the gauge is full again from there. The first
 * deadline seen — the launcher started while a model was already counting down — has no such
 * moment, so it is measured against the idle-unload setting, or the deadline's own distance if
 * that is longer (a keep-warm running past the idle window).</p>
 */
public final class AiUnloadGauge {


    /**
     * The first pixel row of the filled part, between the ink's top and bottom rows: the fill
     * line. Whole rows, so the icon is redrawn only when this number changes — the fill crossing
     * a pixel row — however often the clock ticks.
     */
    public static int fillTopRow(float fraction, int inkTopPx, int inkBottomPx) {
        float clamped = fraction < 0f ? 0f : Math.min(1f, fraction);
        int height = Math.max(0, inkBottomPx - inkTopPx);
        return inkBottomPx - Math.round(clamped * height);
    }
}
