package com.termux.app.tiling.desktop;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * What a bare window in front wears, which the screen around it wears too (spec bare-window-glass
 * 2026-12-17): its glass at the Windows Blur with {@link #glassTintPercent} of tint, and over it
 * {@link #ground}, the terminal's own ground at the Windows Opacity. A terminal's glass carries no
 * tint (its ground does); a Linux app's or a card's carries the Opacity as its tint and has no
 * ground over it. Immutable; made only when what the window wears changes.
 */
public final class BareGround {

    /** The terminal's ground as worn (ARGB), laid over the glass; 0 for none. */
    public final int ground;
    /** The window's glass Blur, dp. */
    public final int blurDp;
    /** The tint the window's glass itself wears, percent. */
    public final int glassTintPercent;
    /**
     * That tint's colour as the chrome's ink reads it (ARGB, {@link #glassTintPercent} as alpha); 0
     * for none. Its hue is part of what the window wears, so a new hue re-dresses the glass too.
     */
    public final int glassInk;

    public BareGround(int ground, int blurDp, int glassTintPercent, int glassTint) {
        this.ground = ground;
        this.blurDp = Math.max(0, blurDp);
        this.glassTintPercent = Math.max(0, Math.min(100, glassTintPercent));
        int alpha = Math.round(255f * this.glassTintPercent / 100f);
        this.glassInk = this.glassTintPercent == 0 || this.glassTintPercent >= NO_GLASS ? 0
            : (alpha << 24) | (glassTint & 0x00FFFFFF);
    }

    /** A terminal's: untinted glass under its worn ground. */
    @NonNull
    public static BareGround shell(int wornGround, int blurDp) {
        return new BareGround(wornGround, blurDp, 0, 0);
    }

    /** A Linux app's or a card's: glass tinted {@code tint} (RGB) at the Windows Opacity, nothing over it. */
    @NonNull
    public static BareGround tinted(int blurDp, int opacityPercent, int tint) {
        return new BareGround(0, blurDp, opacityPercent, tint);
    }

    /** A window that wears no glass picture, only {@code ground}, a flat tint (ARGB). */
    @NonNull
    public static BareGround flat(int ground) {
        return new BareGround(ground, 0, NO_GLASS, 0);
    }

    /** {@link #glassTintPercent} of a window that wears no glass: its tint covers. */
    public static final int NO_GLASS = 100;

    /** Whether the window wears a glass picture under its ground. */
    public boolean wearsGlass() {
        return glassTintPercent < NO_GLASS;
    }

    public static boolean same(@Nullable BareGround a, @Nullable BareGround b) {
        return a == null ? b == null : a.equals(b);
    }

    @Override public boolean equals(@Nullable Object other) {
        if (this == other) return true;
        if (!(other instanceof BareGround)) return false;
        BareGround that = (BareGround) other;
        return ground == that.ground && blurDp == that.blurDp
            && glassTintPercent == that.glassTintPercent && glassInk == that.glassInk;
    }

    @Override public int hashCode() {
        return ((ground * 31 + blurDp) * 31 + glassTintPercent) * 31 + glassInk;
    }

    @NonNull @Override public String toString() {
        return "BareGround{ground=#" + Integer.toHexString(ground) + ", blur=" + blurDp
            + ", tint=" + glassTintPercent + ", ink=#" + Integer.toHexString(glassInk) + "}";
    }
}
