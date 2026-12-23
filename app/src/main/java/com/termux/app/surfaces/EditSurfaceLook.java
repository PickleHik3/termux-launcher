package com.termux.app.surfaces;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.materialswitch.MaterialSwitch;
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
 * host's {@link Glass} (TermuxActivity's {@code trmxGlass(SHEETS, ...)}, the path Overview uses;
 * the glass registers itself with the glass service for the view it is worn by and lets go when
 * that view detaches). Only when the host gives none (Trmx off, no control bar, no glass service)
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

    /** The solid sheet's colour alone. */
    @ColorInt
    public static int sheetColour(@NonNull Context context) {
        return MaterialColors.getColor(context, EditorSheetFill.fill(EditorSheetFill.dark(context)), 0);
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
        fill.setColor(sheetColour(context));
        if (sheetOutlined(Fill.SOLID_SHEET, dark)) {
            fill.setStroke(Math.round(context.getResources().getDisplayMetrics().density),
                MaterialColors.getColor(context,
                    com.google.android.material.R.attr.colorOutlineVariant, 0));
        }
        return fill;
    }

    /** What edit mode's screen shows round the miniature: a dark ground in every theme. */
    @ColorInt
    public static int stage(@NonNull Context context) {
        return stageLook(context).ground;
    }

    /**
     * The ground round the miniature and what is drawn on it (the bar, the preview buttons, the
     * strip): always dark, as the settled prototype has it, so a light theme still reads as a dark
     * stage with a light sheet below. A dark theme's own surface and primary; a light theme's
     * inverse roles, which Material defines as that theme's dark counterpart.
     */
    public static final class StageLook {
        @ColorInt public final int ground;
        @ColorInt public final int ink;
        @ColorInt public final int accent;
        @ColorInt public final int onAccent;

        StageLook(int ground, int ink, int accent, int onAccent) {
            this.ground = ground;
            this.ink = ink;
            this.accent = accent;
            this.onAccent = onAccent;
        }
    }

    /** Pure: the stage's colours from a theme's roles. */
    @NonNull
    static StageLook stageLook(boolean dark, @ColorInt int background, @ColorInt int onSurface,
                               @ColorInt int primary, @ColorInt int onPrimary, @ColorInt int surfaceInverse,
                               @ColorInt int onSurfaceInverse, @ColorInt int primaryInverse) {
        return dark ? new StageLook(background, onSurface, primary, onPrimary)
            : new StageLook(surfaceInverse, onSurfaceInverse, primaryInverse, surfaceInverse);
    }

    /** The stage's colours in {@code context}'s theme. */
    @NonNull
    public static StageLook stageLook(@NonNull Context context) {
        return stageLook(EditorSheetFill.dark(context),
            MaterialColors.getColor(context, android.R.attr.colorBackground, 0xFF000000),
            ink(context), accent(context),
            MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnPrimary, 0xFFFFFFFF),
            MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurfaceInverse, 0xFF15171D),
            MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceInverse, 0xFFEFF1F8),
            MaterialColors.getColor(context, com.google.android.material.R.attr.colorPrimaryInverse, 0xFFB8C8E8));
    }

    /** A button's resting face on the stage: a faint wash of its ink. */
    public static final int STAGE_FACE_ALPHA = 0x24;

    /** A pill of {@code ink}'s faint wash at {@code radiusPx}: a chip's face on the stage. */
    @NonNull
    public static Drawable stagePill(@ColorInt int ink, float radiusPx) {
        GradientDrawable pill = new GradientDrawable();
        pill.setCornerRadius(radiusPx);
        pill.setColor(withAlpha(ink, STAGE_FACE_ALPHA));
        return pill;
    }

    /** A pill filled with {@code fill} at {@code radiusPx}: the chosen segment of a switch on the stage. */
    @NonNull
    public static Drawable stageChosen(@ColorInt int fill, float radiusPx) {
        GradientDrawable pill = new GradientDrawable();
        pill.setCornerRadius(radiusPx);
        pill.setColor(fill);
        return pill;
    }

    /** A filled disc of {@code fill}, {@code sizePx} across: an entry's circle on the stage. */
    @NonNull
    public static Drawable disc(@ColorInt int fill, int sizePx) {
        GradientDrawable disc = new GradientDrawable();
        disc.setShape(GradientDrawable.OVAL);
        disc.setColor(fill);
        disc.setSize(sizePx, sizePx);
        return disc;
    }

    /** The ground a terminal's sample stands on: {@code lit} at its top right, down to {@code ground}. */
    public static void sampleGround(@NonNull View view, @ColorInt int lit, @ColorInt int ground) {
        view.setBackground(new GradientDrawable(GradientDrawable.Orientation.TR_BL,
            new int[] {lit, ground}));
    }

    // ---- SEGMENTS, PANEL ----

    /** The share of a hairline's ink and of a panel's, and a track's and a chosen segment's, as alphas. */
    public static final int HAIRLINE_ALPHA = 0x26;
    public static final int PANEL_ALPHA = 0x14;
    public static final int TRACK_ALPHA = 0x1F;

    /** The segmented control's track: one rounded wash the segments stand in. */
    @NonNull
    public static Drawable segmentTrack(@NonNull Context context, float radiusPx) {
        GradientDrawable track = new GradientDrawable();
        track.setCornerRadius(radiusPx);
        track.setColor(withAlpha(ink(context), TRACK_ALPHA));
        return track;
    }

    /** How much of the accent the chosen segment's fill carries over the surface, and of the ink its label. */
    private static final float SEGMENT_ACCENT = 0.30f;
    private static final float SEGMENT_INK = 0.45f;

    /** The chosen segment, raised inside the track: the surface tinted with the accent, lighter than the track. */
    @NonNull
    public static Drawable segmentChosen(@NonNull Context context, float radiusPx) {
        GradientDrawable segment = new GradientDrawable();
        segment.setCornerRadius(radiusPx);
        int surface = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurface, 0xFFFFFFFF);
        segment.setColor(androidx.core.graphics.ColorUtils.blendARGB(surface, accent(context), SEGMENT_ACCENT));
        return segment;
    }

    /** The chosen segment's label: the accent deepened toward the ink, so it reads on {@link #segmentChosen}. */
    @ColorInt
    public static int segmentChosenInk(@NonNull Context context) {
        return androidx.core.graphics.ColorUtils.blendARGB(accent(context), ink(context), SEGMENT_INK);
    }

    /**
     * The air above each row of a panel, dp: the one spacing that sets rows apart (no line is drawn
     * between them). A row whose own touch height already holds that air adds none.
     */
    public static final int ROW_GAP_DP = 12;

    /** The one inset panel a card's rows stand in: a faint wash of the ink on the sheet. */
    @NonNull
    public static Drawable panel(@NonNull Context context, float radiusPx) {
        GradientDrawable panel = new PanelDrawable();
        panel.setCornerRadius(radiusPx);
        panel.setColor(withAlpha(ink(context), PANEL_ALPHA));
        return panel;
    }

    /** Marks the view that wears it as a panel. */
    private static final class PanelDrawable extends GradientDrawable { }

    /**
     * Whether {@code view} stands as a card's panel of rows: {@link #panel}'s wash, or its rows'
     * capsules ({@link com.termux.app.editmode.RowCapsules}).
     */
    public static boolean isPanel(@NonNull View view) {
        return view.getBackground() instanceof PanelDrawable
            || com.termux.app.editmode.RowCapsules.dressed(view);
    }

    /**
     * Where something carried fits: the landing outline on the Dock's board ("green where it fits,
     * red where it does not"; red is the theme's error). Material has no success role, so this is
     * the project's one done colour, {@code termux_chip_done}: a dark green on light, a light green
     * in values-night.
     */
    @ColorInt
    public static int fits(@NonNull Context context) {
        return androidx.core.content.ContextCompat.getColor(context, com.termux.R.color.termux_chip_done);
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

    /**
     * The strip that takes away what is let go on it: solid, a wash of {@code error} over the raised step,
     * and {@code error} itself while something is {@code over} it.
     */
    @NonNull
    public static Drawable removeStrip(@NonNull Context context, @ColorInt int error, boolean over, float radiusPx) {
        GradientDrawable strip = new GradientDrawable();
        strip.setCornerRadius(radiusPx);
        strip.setColor(over ? error : androidx.core.graphics.ColorUtils.compositeColors(
            (error & 0x00FFFFFF) | 0x29000000, raisedFill(context) | 0xFF000000));
        return strip;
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

    /** An edit card's switch: a Material 3 switch in the surface's ink and accent ({@link #tintSwitch(MaterialSwitch, int, int, int)}). */
    @NonNull
    public static MaterialSwitch newSwitch(@NonNull Context context) {
        MaterialSwitch toggle = new MaterialSwitch(materialThemed(context));
        tintSwitch(toggle, ink(context), accent(context), MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorOnPrimary, onAccent(accent(context))));
        return toggle;
    }

    /** {@link #newSwitch(Context)} on a surface that holds its own ink and accent. */
    @NonNull
    public static MaterialSwitch newSwitch(@NonNull Context context, @ColorInt int ink, @ColorInt int accent) {
        MaterialSwitch toggle = new MaterialSwitch(materialThemed(context));
        tintSwitch(toggle, ink, accent, onAccent(accent));
        return toggle;
    }

    /**
     * {@code context}, or it under the app's theme when it holds no Material one: a Material view
     * built on a bare context throws, and on the home screen a throw is a lost home. The colours
     * still come from {@code context} itself.
     */
    @NonNull
    static Context materialThemed(@NonNull Context context) {
        android.util.TypedValue value = new android.util.TypedValue();
        boolean material = context.getTheme().resolveAttribute(androidx.appcompat.R.attr.colorPrimary, value, true)
            && context.getTheme().resolveAttribute(com.google.android.material.R.attr.colorPrimaryVariant, value, true);
        return material ? context
            : new android.view.ContextThemeWrapper(context, com.termux.R.style.Theme_TermuxApp_DayNight_NoActionBar);
    }

    /**
     * Material 3's switch roles from the surface's own colours: on, the track is the accent and the
     * thumb its on-colour; off, an outlined track of the faint ink with an ink thumb; disabled,
     * both faded.
     */
    private static void tintSwitch(@NonNull MaterialSwitch toggle, @ColorInt int ink, @ColorInt int accent,
                                   @ColorInt int onAccent) {
        int[][] states = {{-android.R.attr.state_enabled}, {android.R.attr.state_checked}, {}};
        int outline = withAlpha(ink, SWITCH_OUTLINE_ALPHA);
        toggle.setThumbTintList(new android.content.res.ColorStateList(states,
            new int[] {withAlpha(ink, SWITCH_DISABLED_ALPHA), onAccent, outline}));
        toggle.setTrackTintList(new android.content.res.ColorStateList(states,
            new int[] {withAlpha(ink, TRACK_ALPHA), accent, withAlpha(ink, TRACK_ALPHA)}));
        toggle.setTrackDecorationTintList(new android.content.res.ColorStateList(states,
            new int[] {withAlpha(ink, TRACK_ALPHA), android.graphics.Color.TRANSPARENT, outline}));
    }

    /** The off switch's outline and thumb, and a disabled thumb: the ink at these alphas (M3's outline and 38%). */
    private static final int SWITCH_OUTLINE_ALPHA = 0x99;
    private static final int SWITCH_DISABLED_ALPHA = 0x61;

    /** What reads on the accent when the theme names nothing: near-black on a light accent, white on a dark one. */
    @ColorInt
    static int onAccent(@ColorInt int accent) {
        return MaterialColors.isColorLight(accent) ? 0xFF1D1B20 : 0xFFFFFFFF;
    }

    /** Dresses a Material button as the cards' own: the outline and ink of a chip that is not chosen. */
    public static void cardButton(@NonNull com.google.android.material.button.MaterialButton button) {
        Context context = button.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        int ink = ink(context);
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(android.graphics.Color.TRANSPARENT));
        button.setStrokeColor(android.content.res.ColorStateList.valueOf(withAlpha(ink, RING_REST_STROKE_ALPHA)));
        button.setStrokeWidth(Math.round(ringStrokeDp(false) * density));
        // A button waiting for work shows it: the ink fades with it.
        button.setTextColor(new android.content.res.ColorStateList(
            new int[][] {{android.R.attr.state_enabled}, {}}, new int[] {ink, withAlpha(ink, 97)}));
        button.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14);
        button.setStateListAnimator(null);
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
