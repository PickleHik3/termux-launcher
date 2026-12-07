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

    /**
     * The visibility rule for sheets: a surface wears the host's glass only while its view is
     * VISIBLE (a Live slot is a budget, about eight, and a hidden panel must not hold one), and is
     * let go as it goes GONE or INVISIBLE. An owner {@link #track}s each sheet view once and calls
     * {@link #sync(View)} wherever it changes that view's visibility, and {@link #redress()} when
     * the Look changed (the glass captured its Opacity and Blur when asked, so an open surface asks
     * again). Views that detach release their glass on their own.
     */
    public static final class Dresser {
        private static final class Entry {
            final View view;
            final float radiusPx;
            final boolean topOnly;
            boolean worn;

            Entry(View view, float radiusPx, boolean topOnly) {
                this.view = view;
                this.radiusPx = radiusPx;
                this.topOnly = topOnly;
            }
        }

        @Nullable private final Glass mGlass;
        @NonNull private final java.util.ArrayList<Entry> mEntries = new java.util.ArrayList<>();

        public Dresser(@Nullable Glass glass) {
            mGlass = glass;
        }

        /** Adds {@code view} as a sheet at {@code radiusPx}; it is dressed by the next {@link #sync}. */
        public void track(@NonNull View view, float radiusPx) {
            track(view, radiusPx, false);
        }

        public void track(@NonNull View view, float radiusPx, boolean topOnly) {
            forget(view);
            mEntries.add(new Entry(view, radiusPx, topOnly));
        }

        /** Drops {@code view}: its glass is let go and it is no longer followed. */
        public void forget(@NonNull View view) {
            for (int i = mEntries.size() - 1; i >= 0; i--) {
                Entry e = mEntries.get(i);
                if (e.view != view) continue;
                if (e.worn) closeSheet(e.view, mGlass, e.radiusPx, e.topOnly);
                mEntries.remove(i);
            }
        }

        /** Dresses {@code view} if it is VISIBLE and bare, lets its glass go if it is not. */
        public void sync(@NonNull View view) {
            for (int i = 0; i < mEntries.size(); i++) {
                if (mEntries.get(i).view == view) sync(mEntries.get(i));
            }
        }

        public void syncAll() {
            for (int i = 0; i < mEntries.size(); i++) sync(mEntries.get(i));
        }

        /** The Look changed: every visible surface asks for its glass again, at the new numbers. */
        public void redress() {
            for (int i = 0; i < mEntries.size(); i++) {
                Entry e = mEntries.get(i);
                if (e.worn) EditSurfaceLook.sheet(e.view, mGlass, e.radiusPx, e.topOnly);
            }
        }

        /** Lets every glass go (the surfaces close). */
        public void releaseAll() {
            for (int i = 0; i < mEntries.size(); i++) {
                Entry e = mEntries.get(i);
                if (!e.worn) continue;
                e.worn = false;
                closeSheet(e.view, mGlass, e.radiusPx, e.topOnly);
            }
        }

        /** Whether {@code view} is tracked and wearing the host's glass now. */
        public boolean wears(@NonNull View view) {
            for (int i = 0; i < mEntries.size(); i++) {
                if (mEntries.get(i).view == view) return mEntries.get(i).worn;
            }
            return false;
        }

        /** VISIBLE itself and in every ancestor (a bar kept GONE hides the strip inside it). */
        private static boolean shown(@NonNull View view) {
            View v = view;
            while (true) {
                if (v.getVisibility() != View.VISIBLE) return false;
                if (!(v.getParent() instanceof View)) return true;
                v = (View) v.getParent();
            }
        }

        private void sync(@NonNull Entry e) {
            boolean visible = shown(e.view);
            if (visible == e.worn) return;
            e.worn = visible;
            if (visible) EditSurfaceLook.sheet(e.view, mGlass, e.radiusPx, e.topOnly);
            else closeSheet(e.view, mGlass, e.radiusPx, e.topOnly);
        }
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

    /** What edit mode's screen shows round the miniature: the theme's background. */
    @ColorInt
    public static int stage(@NonNull Context context) {
        return MaterialColors.getColor(context, android.R.attr.colorBackground, 0xFF000000);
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

    /** The Physical surface's rim, Raised: the line a size chip is outlined with. */
    @ColorInt
    public static int raisedRim(@NonNull Context context) {
        return PhysicalSurfaceViews.spec(context, PhysicalSurface.Level.RAISED).rim;
    }

    /** The rim's width in px: one {@code PhysicalSurface.RIM_DP}, at least a pixel. */
    public static float raisedRimPx(@NonNull Context context) {
        return Math.max(1f, PhysicalSurface.RIM_DP * context.getResources().getDisplayMetrics().density);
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

    private static final int SEARCH_FIELD_ALPHA = 0x1F;

    /** A search field's fill on a raised surface: a faint wash of {@code ink} at {@code radiusPx}. */
    @NonNull
    public static Drawable searchField(@ColorInt int ink, float radiusPx) {
        GradientDrawable field = new GradientDrawable();
        field.setColor(withAlpha(ink, SEARCH_FIELD_ALPHA));
        field.setCornerRadius(radiusPx);
        return field;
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

    /**
     * The edit cards' switch tint: thumb and track in the accent while on, in the ink at rest, so
     * a switch reads on light glass as well as dark. Every edit-card switch goes through here.
     */
    public static void tintSwitch(@NonNull android.widget.Switch toggle) {
        Context context = toggle.getContext();
        tintSwitch(toggle, ink(context), accent(context));
    }

    /** {@link #tintSwitch(android.widget.Switch)} for a surface that already holds its ink and accent. */
    public static void tintSwitch(@NonNull android.widget.Switch toggle, @ColorInt int ink,
                                  @ColorInt int accent) {
        int[][] states = {{android.R.attr.state_checked}, {}};
        toggle.setThumbTintList(new android.content.res.ColorStateList(states,
            new int[] {accent, ink}));
        toggle.setTrackTintList(new android.content.res.ColorStateList(states, new int[] {
            androidx.core.graphics.ColorUtils.setAlphaComponent(accent, 120),
            androidx.core.graphics.ColorUtils.setAlphaComponent(ink, 70)}));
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
