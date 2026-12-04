package com.termux.app.surfaces;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.color.MaterialColors;
import com.termux.app.chrome.surface.PhysicalSurface;
import com.termux.app.chrome.surface.PhysicalSurfaceViews;
import com.termux.app.material.M3;

/**
 * The one place every edit surface (edit mode, the widget edit bar and overlay, the widget picker,
 * the Dock editor) takes its look from, so nothing in edit mode stands bare or unlike the rest.
 * Three roles:
 *
 * <ul>
 * <li>{@link Role#SHEET}: the bar, cards, Add sheets and lists wear the sheets' glass through the
 * host's {@link Glass} (TermuxActivity's {@code terlGlass(SHEETS, ...)}, the path Overview uses;
 * the glass registers itself with the glass service for the view it is worn by and lets go when
 * that view detaches). Only when the host gives none (Terl off, no control bar, no glass service)
 * does a sheet wear the Appearance editor's solid sheet fill, outlined in dark themes.</li>
 * <li>{@link Role#RAISED}: size chips, pills and notes wear the Physical surface's fill and rim
 * (flat here: no shadow, so a view's size and padding stay what its layout gave).</li>
 * <li>{@link Role#STROKE}: rings, handles, outlines wear the accent or the ink, as strokes.</li>
 * </ul>
 *
 * Colours come from the context's Material roles only, which every theme and the launcher's scheme
 * chrome write, so they all follow. {@code EditSurfaceLookRulesTest} fails on a background set in
 * those packages by any other route.
 */
public final class EditSurfaceLook {

    private EditSurfaceLook() { }

    /** What a surface is. */
    public enum Role { SHEET, RAISED, STROKE }

    /** What a role resolves to. */
    public enum Fill { GLASS, SOLID_SHEET, PHYSICAL, STROKE }

    /** The host's sheets' glass at {@code radiusPx}, cut for {@code anchor}; null when there is none. */
    public interface Glass {
        @Nullable Drawable glass(float radiusPx, @NonNull View anchor);

        /**
         * Lets the glass worn by {@code anchor} go (its Live slot with it): a sheet that is closed
         * wears none, and asks again as it opens.
         */
        default void release(@NonNull View anchor) { }
    }

    /** A ring's own numbers. */
    public static final int RING_FILL_ALPHA = 0x33;
    public static final int RING_REST_STROKE_ALPHA = 0x40;
    public static final int RING_CHOSEN_STROKE_DP = 2;
    public static final int RING_REST_STROKE_DP = 1;

    /** Pure: what {@code role} wears when the host's glass is {@code glassAvailable}. */
    @NonNull
    public static Fill fill(@NonNull Role role, boolean glassAvailable) {
        switch (role) {
            case SHEET: return glassAvailable ? Fill.GLASS : Fill.SOLID_SHEET;
            case RAISED: return Fill.PHYSICAL;
            default: return Fill.STROKE;
        }
    }

    /** Pure: whether a sheet is outlined (the solid fill in a dark theme; glass has its own rim). */
    public static boolean sheetOutlined(@NonNull Fill fill, boolean dark) {
        return fill == Fill.SOLID_SHEET && dark;
    }

    /** Pure: a raised pill's fill: the accent while lit, otherwise the Physical surface's. */
    @ColorInt
    public static int pillFill(boolean lit, @ColorInt int accent, @ColorInt int raised) {
        return lit ? accent : raised;
    }

    /** Pure: a ring's fill alpha (0 at rest) by whether it is chosen. */
    public static int ringFillAlpha(boolean chosen) {
        return chosen ? RING_FILL_ALPHA : 0;
    }

    /** Pure: a ring's stroke width in dp by whether it is chosen. */
    public static int ringStrokeDp(boolean chosen) {
        return chosen ? RING_CHOSEN_STROKE_DP : RING_REST_STROKE_DP;
    }

    // ---- SHEET ----

    /**
     * Dresses {@code view} as a sheet at {@code radiusPx}: the host's glass when it gives one,
     * else the solid sheet fill. Call once the view exists; the glass asks again on its own as
     * the view attaches.
     */
    public static void sheet(@NonNull View view, @Nullable Glass glass, float radiusPx) {
        sheet(view, glass, radiusPx, false);
    }

    /**
     * {@link #sheet(View, Glass, float)} for a sheet that rises from the screen's bottom edge:
     * {@code topOnly} rounds only the solid fill's top corners (the glass is cut at one radius).
     */
    public static void sheet(@NonNull View view, @Nullable Glass glass, float radiusPx, boolean topOnly) {
        Drawable worn = glass == null ? null : glass.glass(radiusPx, view);
        view.setBackground(worn != null ? worn : solidSheet(view.getContext(), radiusPx, topOnly));
    }

    /**
     * A closed sheet's look: the glass {@code view} wore is let go (no Live slot while it is out of
     * sight) and the solid fill stands until {@link #sheet} dresses it again as it opens.
     */
    public static void closeSheet(@NonNull View view, @Nullable Glass glass, float radiusPx, boolean topOnly) {
        if (glass != null) glass.release(view);
        view.setBackground(solidSheet(view.getContext(), radiusPx, topOnly));
    }

    /** The solid sheet fill: the Appearance editor's, from the theme's roles. */
    @NonNull
    public static Drawable solidSheet(@NonNull Context context, float radiusPx, boolean topOnly) {
        boolean dark = EditorSheetFill.dark(context);
        GradientDrawable fill = new GradientDrawable();
        if (topOnly) {
            fill.setCornerRadii(new float[] {radiusPx, radiusPx, radiusPx, radiusPx, 0f, 0f, 0f, 0f});
        } else {
            fill.setCornerRadius(radiusPx);
        }
        fill.setColor(MaterialColors.getColor(context, EditorSheetFill.fill(dark), 0));
        if (sheetOutlined(Fill.SOLID_SHEET, dark)) {
            fill.setStroke(Math.round(context.getResources().getDisplayMetrics().density),
                MaterialColors.getColor(context,
                    com.google.android.material.R.attr.colorOutlineVariant, 0));
        }
        return fill;
    }

    /** The dimming behind a modal sheet. */
    @ColorInt
    public static int scrim(@NonNull Context context) {
        return M3.scrim(context);
    }

    // ---- RAISED ----

    /** The Physical surface's fill, Raised: what a size chip or hint pill is filled with. */
    @ColorInt
    public static int raisedFill(@NonNull Context context) {
        return PhysicalSurfaceViews.spec(context, PhysicalSurface.Level.RAISED).fill;
    }

    /** A raised pill at {@code radiusPx}: the accent while {@code lit}, else the Physical surface. */
    @NonNull
    public static Drawable raisedPill(@NonNull Context context, boolean lit, float radiusPx) {
        PhysicalSurface.Spec spec = PhysicalSurfaceViews.spec(context, PhysicalSurface.Level.RAISED);
        GradientDrawable pill = new GradientDrawable();
        pill.setCornerRadius(radiusPx);
        pill.setColor(pillFill(lit, accent(context), spec.fill));
        if (!lit) {
            pill.setStroke(Math.max(1, Math.round(PhysicalSurface.RIM_DP
                * context.getResources().getDisplayMetrics().density)), spec.rim);
        }
        return pill;
    }

    /**
     * A chip's background: {@code face} (a raised pill or ring) inset by {@code gapPx} sideways and
     * {@code verticalPx} above and below, with a ripple of {@code ripple} over it.
     */
    @NonNull
    public static Drawable chipBackground(@NonNull Drawable face, @ColorInt int ripple, int gapPx,
                                          int verticalPx) {
        return new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(ripple),
            new android.graphics.drawable.InsetDrawable(face, gapPx, verticalPx, gapPx, verticalPx), null);
    }

    // ---- STROKE ----

    @ColorInt
    public static int accent(@NonNull Context context) {
        return MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, 0xFF6750A4);
    }

    @ColorInt
    public static int ink(@NonNull Context context) {
        return MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorOnSurface, 0xFFFFFFFF);
    }

    /** A chip's ring: the accent, tinted inside, while {@code chosen}; a faint ink line at rest. */
    @NonNull
    public static Drawable ring(@NonNull Context context, boolean chosen, float radiusPx) {
        float density = context.getResources().getDisplayMetrics().density;
        GradientDrawable ring = new GradientDrawable();
        ring.setCornerRadius(radiusPx);
        int accent = accent(context);
        if (chosen) ring.setColor(withAlpha(accent, ringFillAlpha(true)));
        ring.setStroke(Math.round(ringStrokeDp(chosen) * density),
            chosen ? accent : withAlpha(ink(context), RING_REST_STROKE_ALPHA));
        return ring;
    }

    @ColorInt
    public static int withAlpha(@ColorInt int colour, int alpha) {
        return (colour & 0x00FFFFFF) | (alpha << 24);
    }
}
