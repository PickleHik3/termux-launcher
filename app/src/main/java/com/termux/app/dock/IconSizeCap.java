package com.termux.app.dock;

import androidx.annotation.NonNull;

import com.termux.app.place.layout.IconSize;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants;

/**
 * The cap the pinned-app count puts on the one icon size (ADR 0020 §3, developer 2026-11-01).
 * Icons are one size everywhere, so a step is offered only where the dock's pinned apps fit at
 * it, with the least gap between them ({@link DockLayoutPolicy#MIN_ICON_GAP_DP}), in the style the dock wears (Docked or
 * Floating; developer, 2026-11-02): no dock has to shrink or clip an icon and the step drawn is
 * the same on every page. Turning the dock floating can lower the step drawn; turning it back
 * brings the choice back.
 *
 * <p>The stored choice is kept as the user made it; what draws is {@link #effective}: the largest
 * step no bigger than the choice that fits. Unpinning apps brings the choice back.</p>
 *
 * <p>The fit is measured at the screen's smallest width (a phone's portrait width), so it is the
 * same in both orientations, and at a reference density: the row's arithmetic is in dp, so the
 * density moves the result by rounding only.</p>
 */
public final class IconSizeCap {

    /** The density the fit is measured at. */
    static final float REFERENCE_DENSITY = 2.75f;

    /** The side gap the fit is measured at, dp: the shipped one, whatever the user's is. */
    private static final int DEFAULT_SIDE_GAP_DP =
        TermuxPreferenceConstants.TERMUX_APP.DEFAULT_SURFACE_HORIZONTAL_INSET;
    /** The padding between a capsule's border and its icons, dp. */
    private static final float CAPSULE_PADDING_DP = 14f;

    private IconSizeCap() {}

    /**
     * Whether {@code count} pinned icons of {@code step} stand in a row {@code widthDp} wide with
     * the least gap, in the style the dock wears. Zero or fewer pins always fit.
     *
     * @param floating whether the dock is Floating (its capsule form) rather than Docked
     * @param gridEdgeDp the Home grid's side margin, dp (the dock's least side inset)
     * @param gridColumns the Home grid's columns (a row of that many stands on the grid's margin)
     */
    public static boolean fits(@NonNull IconSize step, int count, int widthDp, float gridEdgeDp,
                               int gridColumns, boolean floating) {
        if (count <= 0 || widthDp <= 0) return true;
        float density = REFERENCE_DENSITY;
        int usablePx = Math.max(0, Math.round(widthDp * density)
            - 2 * sideInsetPx(count, gridEdgeDp, gridColumns, floating, density));
        return !DockLayoutPolicy.overflows(Math.round(step.dp * density), usablePx, count, density);
    }

    /**
     * The row's side inset: the style's own, but never less than the least inset from the screen
     * edge. A row of as many icons as the grid has columns stands on the grid's column centres: the
     * grid shares its width less the gaps between its columns, so slots of its pitch start half a
     * gap outside its margin, and the icon, centred in its slot, still stands well inside it.
     */
    private static int sideInsetPx(int count, float gridEdgeDp, int gridColumns, boolean floating,
                                   float density) {
        float leastDp = floating ? gridEdgeDp
            : Math.max(gridEdgeDp, DockLayoutPolicy.DOCKED_MIN_SIDE_INSET_DP);
        int leastPx = Math.max(0, Math.round(leastDp * density));
        if (count == gridColumns && leastDp > 0f)
            return Math.max(0, leastPx
                - Math.round(com.termux.app.launcher.widget.WidgetGridMetrics.GAP_DP * density) / 2);
        // The dock's own side gap and the capsule's inner padding, trimmed: the icons share their
        // width evenly, so each end already holds half a slot of empty space.
        int ownPx = floating ? DockLayoutPolicy.appsRowSideInsetPx(
            DockLayoutPolicy.surfaceHorizontalInsetPx(DEFAULT_SIDE_GAP_DP, true, density)
                + Math.round(density * CAPSULE_PADDING_DP)) : 0;
        return Math.max(ownPx, leastPx);
    }

    /** The largest step at which {@code count} pins fit; {@link IconSize#S} when none does. */
    @NonNull
    public static IconSize largestFitting(int count, int widthDp, float gridEdgeDp,
                                          int gridColumns, boolean floating) {
        IconSize[] steps = IconSize.values();
        for (int i = steps.length - 1; i > 0; i--) {
            if (fits(steps[i], count, widthDp, gridEdgeDp, gridColumns, floating)) {
                return steps[i];
            }
        }
        return steps[0];
    }

    /** The step that draws: the largest no bigger than {@code chosen} that fits. */
    @NonNull
    public static IconSize effective(@NonNull IconSize chosen, @NonNull IconSize cap) {
        return chosen.dp <= cap.dp ? chosen : cap;
    }

    /**
     * The most icons, up to {@code upTo}, that stand in the row at {@code step} with the least
     * gap in the style the dock wears; 0 when none does. The
     * Dock card's Apps in the dock stops there.
     */
    public static int mostFitting(@NonNull IconSize step, int upTo, int widthDp,
                                  float gridEdgeDp, int gridColumns, boolean floating) {
        for (int count = upTo; count > 0; count--) {
            if (fits(step, count, widthDp, gridEdgeDp, gridColumns, floating))
                return count;
        }
        return 0;
    }

    /** What the launcher last measured the fit on; no width before it measured. */
    private static volatile int sFitWidthDp;
    private static volatile float sFitEdgeDp;
    private static volatile int sFitColumns;

    /** The launcher publishes what it measures the fit on, for the editor's Apps in the dock. */
    public static void publishFit(int widthDp, float gridEdgeDp, int gridColumns) {
        sFitWidthDp = widthDp;
        sFitEdgeDp = gridEdgeDp;
        sFitColumns = gridColumns;
    }

    /**
     * {@link #mostFitting} on what the launcher last measured, in the style {@code floating};
     * {@code upTo} before it measured anything.
     */
    public static int publishedMostFitting(@NonNull IconSize step, boolean floating, int upTo) {
        if (sFitWidthDp <= 0) return upTo;
        return mostFitting(step, upTo, sFitWidthDp, sFitEdgeDp, sFitColumns, floating);
    }

    /** The cap the launcher last measured, and the pinned count it measured it for. */
    private static volatile IconSize sCap = IconSize.XL;
    private static volatile int sCount;

    /** The launcher publishes the cap it measured, for the editor's and Settings' rows. */
    public static void publish(@NonNull IconSize cap, int count) {
        sCap = cap;
        sCount = count;
        Runnable listener = sPublishListener;
        if (listener != null) listener.run();
    }

    /** Told after each {@link #publish}, on the publishing thread; the artwork cap follows Home's drawn size. */
    @androidx.annotation.Nullable private static volatile Runnable sPublishListener;

    public static void setPublishListener(@androidx.annotation.Nullable Runnable listener) {
        sPublishListener = listener;
    }

    /** Drops {@code listener} if it is still the one told, leaving a newer owner's in place. */
    public static void clearPublishListener(@androidx.annotation.NonNull Runnable listener) {
        if (sPublishListener == listener) sPublishListener = null;
    }

    /** The cap last published; {@link IconSize#XL} (no cap) before the launcher measured one. */
    @NonNull
    public static IconSize published() {
        return sCap;
    }

    /** The pinned count the published cap was measured for. */
    public static int publishedCount() {
        return sCount;
    }
}
