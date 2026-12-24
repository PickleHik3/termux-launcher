package com.termux.app.dock;

import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants;

/**
 * Pure sizes the Dock and the size controls read: the presets, the icon scale curves, the icon a
 * stored size draws and the side gap each style keeps. Plain values in, no views and no
 * preference reads.
 */
public final class DockLayoutPolicy {

    private DockLayoutPolicy() {}

    /** Where the dock size sliders land; index 2 is the shipped default. */
    private static final float[] SIZE_PRESETS = {1.72f, 1.95f, 2.18f, 2.45f};

    /**
     * The size-progress window the presets are normalized into: progress 0 at the first figure,
     * 1 at the second. It is the unit every curve below is drawn in, so it never moves; how far
     * past it a style's size runs is its own ceiling.
     */
    private static final float SIZE_PROGRESS_MIN_SCALE = 1.45f;
    private static final float SIZE_PROGRESS_MAX_SCALE = 2.45f;

    /**
     * Where Floating's size stops: the top of the stored range, so the largest size the store
     * keeps is the largest icon it draws (about 55dp). Past the window's last preset point both
     * styles' curves run on along their last segment ({@link #interpolatePresetCurve}
     * extrapolates), so every size inside the
     * window draws exactly the icon it always did; only the stretch above it is new.
     */
    private static final float SIZE_PROGRESS_CEILING =
        (TermuxPreferenceConstants.TERMUX_APP.MAX_APP_LAUNCHER_BAR_HEIGHT - SIZE_PROGRESS_MIN_SCALE)
            / (SIZE_PROGRESS_MAX_SCALE - SIZE_PROGRESS_MIN_SCALE);

    /**
     * The default (square) dock runs the same slider one notch up the icon curve than the capsule,
     * because its rows carry less padding for the same visual weight.
     */
    private static final float DEFAULT_DOCK_SIZE_PRESET_SHIFT = 0.27f;
    /**
     * Where Docked's shifted progress stops: a stored 2.56, which draws about the 55-56dp icon
     * Floating tops out at. Docked's curve climbs about twice as fast per step of the scale, so
     * running it to the top of the stored range would have drawn a 75dp icon. It was 1.18 (2.36,
     * a 47dp icon) before the largest size grew.
     */
    private static final float DEFAULT_DOCK_SIZE_MAX_PROGRESS = 1.38f;
    private static final float[] DEFAULT_DOCK_ICON_PROGRESS_POINTS = {0.54f, 0.77f, 1.00f, 1.18f};
    private static final float[] DEFAULT_DOCK_ICON_SCALE_POINTS = {
        1.3068f, 1.487604f, 1.68f, 1.89072f
    };
    private static final float[] CAPSULE_DOCK_ICON_PROGRESS_POINTS = {0.27f, 0.50f, 0.73f, 1.00f};
    private static final float[] CAPSULE_DOCK_ICON_SCALE_POINTS = {
        1.7252f, 1.9633334f, 2.21312f, 2.508f
    };

    /**
     * The shipped height of one extra-keys row, the unit the dock's size curve is measured in.
     * The activity hands the row's laid-out height over instead once it has one; it is this.
     */
    public static final float BASE_TOOLBAR_HEIGHT_DP = 37.5f;

    /** The smallest a pinned icon lying down is ever drawn: a target still worth a thumb. */
    public static final float MIN_DOCK_ICON_DP = 20f;

    /**
     * How finely {@link #scaleForIconPx} walks the size scale. The icon moves a pixel at a time
     * and only wobbles by one where two rounded figures meet, so a walk rather than a bisection;
     * at this pitch every pixel of the range is visited several times over.
     */
    private static final float ICON_SEARCH_STEP_SCALE = 0.001f;

    /** The square dock's legacy row paddings, kept as the icon baseline's (see compute). */
    private static final float LEGACY_DEFAULT_TOP_PADDING_DP = 6f;
    private static final float LEGACY_DEFAULT_BOTTOM_PADDING_DP = 3f;

    /**
     * Breathing room between a rail icon and the display edge it is docked to, on top of whatever
     * cutout inset that edge already carries.
     */
    public static final float DOCK_RAIL_EDGE_MARGIN_DP = 10f;
    public static final float DOCK_RAIL_ICON_SIZE_DP = 38f;
    public static final float DOCK_RAIL_ICON_SPACING_DP = 10f;

    /**
     * The air a pinned-apps row standing by itself keeps around its icons, on every edge and in
     * both forms — the one place the row's vertical padding is decided.
     *
     * <p>Sharing a container the row keeps the dock's own paddings, which are the space between
     * three rows on one sheet of glass. Alone on a plank of its own they were that space spent
     * twice over: the plank's air around the sheet, then the row's air inside it, for a bar that is
     * one icon tall. Screen space is worth more than the margin.
     *
     * <p>It is the whole of the air on the side without the ticks; the side with them is the
     * strip's own band and nothing added to it. A lone row is asymmetric for it, which is what a
     * bar with nothing beside it can afford to be.
     */
    public static final float LONE_ROW_AIR_DP = 4f;

    /**
     * The dock's apps row's side inset from the screen edge, on each side, for the content inset
     * the row's style gives ({@code contentInsetPx}: the capsule's content inset, or the slab's
     * margin docked). The row reads with more side padding than the A–Z row because its icons
     * are space-between (half a slot of empty space at each edge), so the inset is trimmed ~18%
     * to line the icons up with the letters' span.
     */
    public static int appsRowSideInsetPx(int contentInsetPx) {
        return Math.round(contentInsetPx * 0.82f);
    }

    /**
     * The pinned icon a row lying down draws from its preset's baseline. Sharing its container the
     * row's band is formed around the icon, a fill ratio of the baseline. Alone, the band is the
     * baseline itself, the height every size has always given a lone bar, and the icon fills it:
     * a fill ratio there left a tall bar around a small icon.
     */
    private static int rowIconPx(int baselinePx, float iconScale, boolean alone, float density) {
        if (baselinePx <= 0) return 0;
        return alone ? baselinePx : dockIconSizePx(baselinePx, iconScale, density);
    }

    /**
     * One pinned icon in the form that lies down: a fill ratio of the row's content box, floored
     * at a thumb-sized 20dp and never taller than the box it is centred in.
     *
     * <p>The row asks the same question of its own host on the frames before the dock has answered
     * it, so the answer lives here rather than in the view: the band the policy hands over is this
     * icon and its air, and the two cannot drift apart.
     */
    public static int dockIconSizePx(int rowContentHeightPx, float iconScale, float density) {
        float safeDensity = Math.max(0f, density);
        int minPx = minRowContentPx(safeDensity);
        int usablePx = Math.max(Math.round(safeDensity * 24f),
            rowContentHeightPx - Math.round(safeDensity * 2f));
        int candidate = Math.round(
            usablePx * iconFillRatio(iconScale));
        return Math.max(minPx, Math.min(Math.max(minPx, usablePx), candidate));
    }

    /** The least gap between two pinned icons of the one icon size (spec §8a). */
    public static final float MIN_ICON_GAP_DP = 4f;
    /** The least side inset of a Docked (full-width) dock, from the screen edge (spec §8a). */
    public static final float DOCKED_MIN_SIDE_INSET_DP = 16f;

    /**
     * Whether {@code slotCount} icons of {@code iconPx} cannot stand in {@code usableWidthPx}
     * with the least gap between them: the row shares its width evenly between its slots, each
     * icon centred in its own, so two neighbours stand one slot less one icon apart. A slot
     * narrower than the icon and that gap would clip or crowd it. Such a row is reported, never
     * overflowed.
     */
    public static boolean overflows(int iconPx, int usableWidthPx, int slotCount, float density) {
        if (usableWidthPx <= 0 || slotCount <= 0) return false;
        int gapPx = Math.round(MIN_ICON_GAP_DP * Math.max(0f, density));
        return usableWidthPx / slotCount - iconPx < gapPx;
    }

    /**
     * The shortest box a pinned-apps row lying down is ever handed: its smallest icon,
     * {@link #MIN_DOCK_ICON_DP}. The row's box is its icon, so a row that asks for more than this
     * before it renders refuses sizes the dock really gives it — Docked sharing its container at
     * the bottom of the size stretch is a 21dp box.
     */
    public static int minRowContentPx(float density) {
        return Math.round(Math.max(0f, density) * MIN_DOCK_ICON_DP);
    }

    /** One rail icon's size, the same on every side and independent of the dock's size preset. */
    public static int railIconSizePx(float density) {
        return Math.round(Math.max(0f, density) * DOCK_RAIL_ICON_SIZE_DP);
    }

    /** The air above and below one rail icon. */
    public static int railIconSpacingPx(float density) {
        return Math.round(Math.max(0f, density) * DOCK_RAIL_ICON_SPACING_DP);
    }

    /**
     * How much of the rail's axis one icon takes: itself and its air either side. The vertical
     * form of the pinned-apps row gives each of its slots exactly this.
     */
    public static int railSlotLengthPx(float density) {
        return railIconSizePx(density) + 2 * railIconSpacingPx(density);
    }

    /**
     * The deepest a row lying down is ever drawn: two rail slots. Every preset's band, the tuning
     * drag's extra height included, sits well inside it. It is a backstop rather than a limit, for
     * the frames where nothing has told the row its band yet and the only figure it has is the
     * host it was lent to, which can be a whole content column rather than a row.
     */
    public static int maxRowBandPx(float density) {
        return 2 * railSlotLengthPx(density);
    }

    /**
     * The pinned icon a stored dock size draws, lying down, with no tuning drag on top. The dock's
     * band is this icon and its air, so it is the one figure the size control moves. A lone row's icon is the larger of the two at
     * every size, since it fills the band a shared row only takes a share of.
     */
    public static int iconPxForScale(boolean capsule, boolean alone, float barHeightScale,
                                     int baseToolbarHeightPx, float density) {
        int baselinePx = iconBaselinePx(capsule, barHeightScale, baseToolbarHeightPx, density, 0);
        return rowIconPx(baselinePx,
            iconScaleFor(capsule, styleProgress(capsule, barHeightScale)), alone, density);
    }

    /**
     * As {@link #iconPxForScale(boolean, boolean, float, int, float)} on the shipped extra-keys
     * row.
     */
    public static int iconPxForScale(boolean capsule, boolean alone, float barHeightScale,
                                     float density) {
        return iconPxForScale(capsule, alone, barHeightScale, baseToolbarHeightPx(density),
            density);
    }

    /** {@link #BASE_TOOLBAR_HEIGHT_DP} in pixels. */
    public static int baseToolbarHeightPx(float density) {
        return Math.round(Math.max(0f, density) * BASE_TOOLBAR_HEIGHT_DP);
    }

    /**
     * The lowest stored dock size the icon still answers to. Below it the size curve's progress
     * is pinned at zero, so the icon — and the band, which is formed around it — stand still.
     */
    public static float minUsefulScale() {
        return SIZE_PROGRESS_MIN_SCALE;
    }

    /**
     * The highest stored dock size the icon still answers to, per style. Floating's curve runs to
     * the top of the stored range; Docked's runs one notch ahead of it and reaches its own cap
     * first, so its last stretch is a dead band unless the controls stop here.
     */
    public static float maxUsefulScale(boolean capsule) {
        float progress = capsule
            ? SIZE_PROGRESS_CEILING
            : DEFAULT_DOCK_SIZE_MAX_PROGRESS - DEFAULT_DOCK_SIZE_PRESET_SHIFT;
        return SIZE_PROGRESS_MIN_SCALE
            + progress * (SIZE_PROGRESS_MAX_SCALE - SIZE_PROGRESS_MIN_SCALE);
    }

    /** A stored dock size held to the stretch where the icon follows it. */
    public static float clampToUsefulScale(boolean capsule, float barHeightScale) {
        return Math.max(minUsefulScale(), Math.min(maxUsefulScale(capsule), barHeightScale));
    }

    /**
     * The stored dock size that draws an icon of {@code iconPx}, or the nearest one the curve
     * reaches: the inverse of {@link #iconPxForScale}, always inside the useful stretch. A shipped
     * preset that draws that icon is the answer before anything else, so a control brought back
     * to a preset's icon stores the preset itself; otherwise the smallest scale that draws it.
     */
    public static float scaleForIconPx(boolean capsule, boolean alone, int iconPx,
                                       int baseToolbarHeightPx, float density) {
        float min = minUsefulScale();
        float max = maxUsefulScale(capsule);
        for (float preset : SIZE_PRESETS) {
            if (preset >= min && preset <= max
                && iconPxForScale(capsule, alone, preset, baseToolbarHeightPx, density) == iconPx)
                return preset;
        }
        int steps = Math.max(1, Math.round((max - min) / ICON_SEARCH_STEP_SCALE));
        float best = min;
        int bestDiff = Integer.MAX_VALUE;
        for (int i = 0; i <= steps; i++) {
            float scale = min + (max - min) * i / steps;
            int diff = Math.abs(
                iconPxForScale(capsule, alone, scale, baseToolbarHeightPx, density) - iconPx);
            if (diff < bestDiff) {
                bestDiff = diff;
                best = scale;
                if (diff == 0) break;
            }
        }
        return best;
    }

    /**
     * As {@link #scaleForIconPx(boolean, boolean, int, int, float)} on the shipped extra-keys
     * row.
     */
    public static float scaleForIconPx(boolean capsule, boolean alone, int iconPx,
                                       float density) {
        return scaleForIconPx(capsule, alone, iconPx, baseToolbarHeightPx(density), density);
    }

    /** The progress a style's icon curve reads: its own window, or Docked's shifted one. */
    private static float styleProgress(boolean capsule, float barHeightScale) {
        return capsule ? sizeProgress(barHeightScale) : defaultDockSizeProgress(barHeightScale);
    }

    /**
     * The row content an icon is a fill ratio of, for a stored size: the preset's baseline band
     * less the legacy paddings. A lone row's icon is all of it ({@link #rowIconPx}). Shared by
     * {@link #compute} and {@link #iconPxForScale} so the dock and its size control can never
     * disagree about the icon.
     */
    private static int iconBaselinePx(boolean capsule, float barHeightScale,
                                      int baseToolbarHeightPx, float density,
                                      int additionalAppsBarHeightPx) {
        float sizeProgress = sizeProgress(barHeightScale);
        int paddingPx = capsule
            ? capsuleTotalPaddingPx(sizeProgress, density)
            : Math.round(density * LEGACY_DEFAULT_TOP_PADDING_DP)
                + Math.round(density * LEGACY_DEFAULT_BOTTOM_PADDING_DP);
        return Math.max(0, presetBaselineBandPx(capsule, sizeProgress,
            defaultDockSizeProgress(barHeightScale), baseToolbarHeightPx, paddingPx, density,
            Math.max(0, additionalAppsBarHeightPx)) - paddingPx);
    }

    /** The capsule's legacy row paddings, top and bottom together, at a size progress. */
    private static int capsuleTotalPaddingPx(float progress, float density) {
        return Math.round((6f + progress * 7f) * density) + Math.round(density);
    }

    /**
     * The preset's baseline row height — the extra-keys row scaled, then grown enough for the icon
     * curve. It is not the row's band any more (that is the icon and its air): the caller takes the
     * legacy paddings back off it and sizes the icon from what is left, which is the one thing this
     * curve still decides.
     */
    private static int presetBaselineBandPx(boolean capsule, float sizeProgress,
                                           float defaultDockProgress, int baseToolbarHeightPx,
                                           int verticalPaddingPx, float density,
                                           int additionalAppsBarHeightPx) {
        float baselineHeightFactor = capsule
            ? (1.12f + (sizeProgress * 0.60f))
            : (1.00f + (defaultDockProgress * 0.52f));
        int baselineRowHeightPx = Math.round(baseToolbarHeightPx * baselineHeightFactor);
        int twoDpPx = Math.round(density * 2f);
        int minUsablePx = Math.round(density * 24f);
        int baselineHintPx = Math.max(0, baselineRowHeightPx - verticalPaddingPx);
        int baselineUsablePx = Math.max(minUsablePx, baselineHintPx - twoDpPx);

        float baselineIconScale = capsule
            ? (1.52f + (sizeProgress * 0.76f))
            : (1.08f + (defaultDockProgress * 0.42f));
        float targetIconScale = iconScaleFor(capsule, capsule ? sizeProgress : defaultDockProgress);
        float requestedIconGrowth = targetIconScale / Math.max(0.0001f, baselineIconScale);
        if (Math.abs(requestedIconGrowth - 1f) < 0.0001f) {
            return Math.max(0, baselineRowHeightPx + additionalAppsBarHeightPx);
        }

        int baselineIconPx = Math.round(baselineUsablePx
            * iconFillRatio(baselineIconScale));
        int targetIconPx = Math.max(1, Math.round(baselineIconPx * requestedIconGrowth));
        float targetFill = iconFillRatio(targetIconScale);
        int targetUsablePx = Math.max(minUsablePx, Math.round(targetIconPx / targetFill));
        return Math.max(0, targetUsablePx + twoDpPx + verticalPaddingPx + additionalAppsBarHeightPx);
    }

    /**
     * A floating capsule keeps its configured inset as-is; the flush styles spend the shipped
     * default first, so their shape stays flush until the user pushes past that baseline.
     */
    public static int surfaceHorizontalInsetPx(int configuredDp, boolean capsule, float density) {
        // Docked surfaces are flush with the screen edges by definition - that is what separates
        // them from Floating - so the side gap simply does not apply there. It used to spend the
        // 10dp shipped default first and then start moving, which made a control that is supposed
        // to be inert in this style quietly do something past a threshold.
        if (!capsule)
            return 0;
        int insetDp = TermuxAppSharedPreferences.clampSurfaceHorizontalInset(configuredDp);
        return Math.round(Math.max(0f, density) * insetDp);
    }

    /**
     * The stored size preset normalized into the preset window, 0..1 inside it and on up to
     * {@link #SIZE_PROGRESS_CEILING} above it.
     */
    public static float sizeProgress(float barHeightScale) {
        return Math.max(0f, Math.min(SIZE_PROGRESS_CEILING,
            (barHeightScale - SIZE_PROGRESS_MIN_SCALE)
                / (SIZE_PROGRESS_MAX_SCALE - SIZE_PROGRESS_MIN_SCALE)));
    }

    /** The default dock's shifted progress, which runs one preset notch above the capsule's. */
    public static float defaultDockSizeProgress(float barHeightScale) {
        float progress = sizeProgress(barHeightScale) + DEFAULT_DOCK_SIZE_PRESET_SHIFT;
        return Math.max(0f, Math.min(DEFAULT_DOCK_SIZE_MAX_PROGRESS, progress));
    }

    /**
     * The icon scale for a style's own progress: {@link #sizeProgress} for the capsule,
     * {@link #defaultDockSizeProgress} for the default dock.
     */
    public static float iconScaleFor(boolean capsule, float progress) {
        return capsule ? capsuleDockIconScaleForProgress(progress)
                       : defaultDockIconScaleForProgress(progress);
    }

    public static float defaultDockIconScaleForProgress(float defaultDockProgress) {
        return interpolatePresetCurve(defaultDockProgress,
            DEFAULT_DOCK_ICON_PROGRESS_POINTS, DEFAULT_DOCK_ICON_SCALE_POINTS);
    }

    public static float capsuleDockIconScaleForProgress(float normalizedProgress) {
        return interpolatePresetCurve(normalizedProgress,
            CAPSULE_DOCK_ICON_PROGRESS_POINTS, CAPSULE_DOCK_ICON_SCALE_POINTS);
    }

    /** How much of its row an icon fills, so the row can grow with the icon without clipping it. */
    private static float iconFillRatio(float iconScale) {
        float normalized = Math.max(0f, Math.min(1f, (iconScale - 1f) / 0.8f));
        return 0.68f + (normalized * 0.16f);
    }

    /** The curve through the points, straight between them and on along its end segments. */
    private static float interpolatePresetCurve(float progress, float[] progressPoints,
                                                float[] valuePoints) {
        int segment = 0;
        while (segment < progressPoints.length - 2 && progress > progressPoints[segment + 1]) segment++;
        float start = progressPoints[segment];
        float fraction = (progress - start) / (progressPoints[segment + 1] - start);
        return valuePoints[segment] + (valuePoints[segment + 1] - valuePoints[segment]) * fraction;
    }
}
