package com.termux.app.place;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.LayoutStyle;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.util.Objects;

/**
 * The Style, Corners and Margin the wall wears (ADR 0008): one value for every page, the
 * Terminal's keys (linked since #84, and wall-wide since the page model, #171). Corners and Margin
 * are in dp as stored, Corners' -1 being the auto token. A value, so the chrome can compare the
 * shape two pages wear ({@link com.termux.app.chrome.Dress#shape}).
 */
public final class WallShape {

    /** What a launcher with no preferences yet wears. */
    public static final WallShape DEFAULT = new WallShape(
        LayoutStyle.parse(TERMUX_APP.DEFAULT_APP_LAUNCHER_DOCK_STYLE),
        TERMUX_APP.DEFAULT_SURFACE_GLOBAL_CORNER_RADIUS, TERMUX_APP.DEFAULT_SURFACE_GLOBAL_SIDE_GAP);

    @NonNull public final LayoutStyle style;
    public final int cornersDp;
    public final int marginDp;

    private WallShape(@NonNull LayoutStyle style, int cornersDp, int marginDp) {
        this.style = style;
        this.cornersDp = cornersDp;
        this.marginDp = marginDp;
    }

    @NonNull
    public static WallShape of(@NonNull LayoutStyle style, int cornersDp, int marginDp) {
        return new WallShape(style, cornersDp, marginDp);
    }

    /**
     * The three values as preferences hold them now.
     */
    @NonNull
    public static WallShape read(@Nullable TermuxAppSharedPreferences prefs) {
        return read(prefs, false);
    }

    /**
     * {@link #read} for Home pages ({@code home}) or the Terminal's: Margin is per kind. Corners are
     * Global's ({@link com.termux.app.look.StoredTrmxLookStore#cornerRadiusDp(android.content.SharedPreferences)}), the
     * number the Dock's card and the panes wear, so the cards beside the Dock match them.
     */
    @NonNull
    public static WallShape read(@Nullable TermuxAppSharedPreferences prefs, boolean home) {
        if (prefs == null) return DEFAULT;
        return new WallShape(prefs.getLayoutStyle(), cornersDp(prefs), prefs.getLayoutMarginDp(home));
    }

    /** Global's Corners in {@code prefs}' store. */
    private static int cornersDp(@NonNull TermuxAppSharedPreferences prefs) {
        android.content.SharedPreferences sp = prefs.getSharedPreferences();
        return sp == null ? com.termux.app.look.StoredTrmxLookStore.DEFAULT_CORNER_DP
            : com.termux.app.look.StoredTrmxLookStore.cornerRadiusDp(sp);
    }

    public boolean isFloating() {
        return style == LayoutStyle.FLOATING;
    }

    /**
     * Whether {@code other} outlines a surface as this does, its Style and Corners, whatever its
     * Margin: Margin only insets a surface from the edge, so a bar both halves stand alike keeps
     * its outline across the seam when only their Margins differ (Margin is per kind).
     */
    public boolean sameOutline(@NonNull WallShape other) {
        return style == other.style && cornersDp == other.cornersDp;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        if (this == other) return true;
        if (!(other instanceof WallShape)) return false;
        WallShape that = (WallShape) other;
        return style == that.style && cornersDp == that.cornersDp && marginDp == that.marginDp;
    }

    @Override
    public int hashCode() {
        return Objects.hash(style, cornersDp, marginDp);
    }

    @NonNull
    @Override
    public String toString() {
        return style + " corners=" + cornersDp + " margin=" + marginDp;
    }
}
