package com.termux.app.chrome;

/**
 * Immutable snapshot of what a chrome pass renders from: whether the in-app keyboard is up and how
 * tall, and the tuning values (opacity, blur radius) the surfaces are built with.
 *
 * <p>It is derived, never stored: one is built per render pass and handed to the apply pass, so no
 * two surfaces in a frame can read different states.</p>
 */
public final class ChromeSpec {

    public final boolean keyboardShown;
    public final int keyboardHeight;
    public final boolean blurEnabled;
    public final float barAlpha;
    public final int blurRadiusDp;

    public ChromeSpec(boolean keyboardShown, int keyboardHeight, boolean blurEnabled,
                      float barAlpha, int blurRadiusDp) {
        this.keyboardShown = keyboardShown;
        this.keyboardHeight = Math.max(0, keyboardHeight);
        this.blurEnabled = blurEnabled;
        this.barAlpha = barAlpha;
        this.blurRadiusDp = blurRadiusDp;
    }
}
