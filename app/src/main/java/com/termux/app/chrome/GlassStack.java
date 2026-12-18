package com.termux.app.chrome;

import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.ArrayList;
import java.util.List;

/**
 * The whole glass stack of one surface — shared wallpaper frame, frost, refraction, tint and grain,
 * rim — built from one plain {@link Spec}. The dock, the keyboard's capsule and the card under the
 * keyboard are the same material because they are the same call with their own values, so a change
 * to the material is made here once.
 *
 * <p>Everything that decides a value is pure ({@link Spec}, {@link #lookFor}, {@link #keyboard}),
 * and only {@link #build} touches drawables.</p>
 */
public final class GlassStack {

    private GlassStack() {}

    /** One surface's glass, as values. Immutable; the {@code with} methods return a changed copy. */
    public static final class Spec {
        public final int blurRadiusDp;
        /** The tint's opacity, 0..1: what {@link GlassSurfaceFactory#surface} calls barAlpha. */
        public final float tintAlpha;
        public final int grainPercent;
        public final float cornerRadiusPx;
        public final boolean rim;
        @NonNull public final GlassRefraction.Look look;
        /** {@link GlassRefraction#SEAM_BOTTOM} and friends: edges another surface continues past. */
        public final int seams;
        /**
         * Where this view's piece of the light model starts: 0 for a surface that renders its top.
         */
        public final float sliceStart;
        /** How much of the light model this view renders; less than 1 leaves the rest to a strip. */
        public final float sliceEnd;
        public final boolean foot;
        /** One alpha over the finished stack, in percent; 100 leaves it untouched. */
        public final int stackAlphaPercent;
        /** Stands in for the tint (a colour scheme's background), or null for the glass tint. */
        @Nullable public final Integer tintColor;
        /**
         * The band this glass is, so it is measured and drawn with the veil {@link ChromeInk}
         * resolves for it; null for glass no content is measured against.
         */
        @Nullable public final GlassBackdropCache.Band band;
        /** How much accent the glass mixes in, in percent (the Tint control). */
        public final int tintStrengthPercent;
        /**
         * The stack draws the ground of the page beneath it over its frame ({@link GlassGround}):
         * the keyboard's, the joined Docked frame's and the under-keyboard card's. Kept by every
         * {@code with} copy.
         */
        private boolean ground;
        /**
         * Its ground is base chrome's in the Floating style, a hole in the Workspaces' tint
         * ({@link GroundUnderGlass#setChrome}). Kept by every {@code with} copy.
         */
        private boolean chromeGround;
        /**
         * The stack is cut to its own rounded outline ({@link OutlinedGlass}): for a plain view
         * that wears it without clipping it. Kept by every {@code with} copy.
         */
        private boolean ownOutline;
        /**
         * The Blur its frame is taken at, dp, when that is not its own: the keyboard seeing through
         * a blurrier bare window takes its frame at the window's ({@link #withFrameBlur}). -1 for
         * its own. Kept by every {@code with} copy.
         */
        private int frameBlurDp = -1;
        /** This glass drawing the page's ground over its frame ({@link GlassGround}). */
        @NonNull public Spec withGround(boolean on) {
            Spec copy = carry(new Spec(blurRadiusDp, tintAlpha, grainPercent, cornerRadiusPx, rim,
                look, seams, sliceStart, sliceEnd, foot, stackAlphaPercent, tintColor, band,
                tintStrengthPercent));
            copy.ground = on && GlassGround.ON;
            return copy;
        }

        public boolean drawsGround() {
            return ground;
        }

        /** This glass's ground laying no Workspace tint, as base chrome in the Floating style. */
        @NonNull public Spec withChromeGround(boolean on) {
            Spec copy = carry(new Spec(blurRadiusDp, tintAlpha, grainPercent, cornerRadiusPx, rim,
                look, seams, sliceStart, sliceEnd, foot, stackAlphaPercent, tintColor, band,
                tintStrengthPercent));
            copy.chromeGround = on;
            return copy;
        }

        public boolean chromeGround() {
            return chromeGround;
        }

        /** This glass cut to its own rounded outline, for a view that does not clip it. */
        @NonNull public Spec withOwnOutline(boolean on) {
            Spec copy = carry(new Spec(blurRadiusDp, tintAlpha, grainPercent, cornerRadiusPx, rim,
                look, seams, sliceStart, sliceEnd, foot, stackAlphaPercent, tintColor, band,
                tintStrengthPercent));
            copy.ownOutline = on;
            return copy;
        }

        /**
         * This glass's frame taken at {@code blurDp} rather than its own Blur (a frame that bends
         * shows what that frame holds); -1, or its own Blur, for its own.
         */
        @NonNull public Spec withFrameBlur(int blurDp) {
            Spec copy = carry(new Spec(blurRadiusDp, tintAlpha, grainPercent, cornerRadiusPx, rim,
                look, seams, sliceStart, sliceEnd, foot, stackAlphaPercent, tintColor, band,
                tintStrengthPercent));
            copy.frameBlurDp = blurDp == blurRadiusDp ? -1 : blurDp;
            return copy;
        }

        /** The Blur its frame is taken at, dp: {@link #withFrameBlur}'s, else its own. */
        public int frameBlurDp() {
            return frameBlurDp < 0 ? blurRadiusDp : frameBlurDp;
        }

        @NonNull private Spec carry(@NonNull Spec copy) {
            copy.frameBlurDp = frameBlurDp;
            copy.ground = ground;
            copy.chromeGround = chromeGround;
            copy.ownOutline = ownOutline;
            return copy;
        }

        private Spec(int blurRadiusDp, float tintAlpha, int grainPercent, float cornerRadiusPx,
                     boolean rim, @NonNull GlassRefraction.Look look, int seams, float sliceStart,
                     float sliceEnd, boolean foot, int stackAlphaPercent, @Nullable Integer tintColor,
                     @Nullable GlassBackdropCache.Band band, int tintStrengthPercent) {
            this.band = band;
            this.tintStrengthPercent = tintStrengthPercent;
            this.blurRadiusDp = blurRadiusDp;
            this.tintAlpha = tintAlpha;
            this.grainPercent = grainPercent;
            this.cornerRadiusPx = cornerRadiusPx;
            this.rim = rim;
            this.look = look;
            this.seams = seams;
            this.sliceStart = sliceStart;
            this.sliceEnd = sliceEnd;
            this.foot = foot;
            this.stackAlphaPercent = stackAlphaPercent;
            this.tintColor = tintColor;
        }

        /** The dock's material: the whole light model, no foot, no seams, the dock's refraction. */
        @NonNull
        public static Spec of(int blurRadiusDp, float tintAlpha, int grainPercent,
                              float cornerRadiusPx, @Nullable GlassRefraction.Look fancierLook) {
            return new Spec(blurRadiusDp, tintAlpha, grainPercent, cornerRadiusPx, false,
                lookFor(fancierLook), 0, 0f, 1f, false, 100, null, null,
                com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP
                    .DEFAULT_SURFACE_GLOBAL_TINT);
        }

        @NonNull public Spec withBlur(int dp) {
            return carry(new Spec(dp, tintAlpha, grainPercent, cornerRadiusPx, rim, look, seams,
                sliceStart, sliceEnd, foot, stackAlphaPercent, tintColor, band, tintStrengthPercent));
        }

        /** This glass with its grain at {@code percent}, 0 to 100. */
        @NonNull public Spec withGrain(int percent) {
            return carry(new Spec(blurRadiusDp, tintAlpha, Math.max(0, Math.min(100, percent)),
                cornerRadiusPx, rim, look, seams, sliceStart, sliceEnd, foot, stackAlphaPercent,
                tintColor, band, tintStrengthPercent));
        }

        /** This glass with its tint at {@code alpha}, 0..1. */
        @NonNull public Spec withTintAlpha(float alpha) {
            return carry(new Spec(blurRadiusDp, alpha, grainPercent, cornerRadiusPx, rim, look, seams,
                sliceStart, sliceEnd, foot, stackAlphaPercent, tintColor, band, tintStrengthPercent));
        }

        @NonNull public Spec withRim(boolean on) {
            return carry(new Spec(blurRadiusDp, tintAlpha, grainPercent, cornerRadiusPx, on, look, seams,
                sliceStart, sliceEnd, foot, stackAlphaPercent, tintColor, band, tintStrengthPercent));
        }

        @NonNull public Spec withSeams(int edges) {
            return carry(new Spec(blurRadiusDp, tintAlpha, grainPercent, cornerRadiusPx, rim, look, edges,
                sliceStart, sliceEnd, foot, stackAlphaPercent, tintColor, band, tintStrengthPercent));
        }

        @NonNull public Spec withSlice(float end, boolean withFoot) {
            return carry(new Spec(blurRadiusDp, tintAlpha, grainPercent, cornerRadiusPx, rim, look, seams,
                sliceStart, end, withFoot, stackAlphaPercent, tintColor, band, tintStrengthPercent));
        }

        @NonNull public Spec withStackAlpha(int percent) {
            return carry(new Spec(blurRadiusDp, tintAlpha, grainPercent, cornerRadiusPx, rim, look, seams,
                sliceStart, sliceEnd, foot, percent, tintColor, band, tintStrengthPercent));
        }

        @NonNull public Spec withTintColor(@Nullable Integer argb) {
            return carry(new Spec(blurRadiusDp, tintAlpha, grainPercent, cornerRadiusPx, rim, look, seams,
                sliceStart, sliceEnd, foot, stackAlphaPercent, argb, band, tintStrengthPercent));
        }

        /** This glass mixing in {@code percent} of the accent (the Tint control). */
        @NonNull public Spec withTintStrength(int percent) {
            return carry(new Spec(blurRadiusDp, tintAlpha, grainPercent, cornerRadiusPx, rim, look, seams,
                sliceStart, sliceEnd, foot, stackAlphaPercent, tintColor, band,
                Math.max(0, Math.min(100, percent))));
        }

        /** This glass as {@code band}'s, measured and veiled for it; null for none. */
        @NonNull public Spec withBand(@Nullable GlassBackdropCache.Band band) {
            return carry(new Spec(blurRadiusDp, tintAlpha, grainPercent, cornerRadiusPx, rim, look, seams,
                sliceStart, sliceEnd, foot, stackAlphaPercent, tintColor, band, tintStrengthPercent));
        }

        @Override
        public boolean equals(@Nullable Object other) {
            if (this == other) return true;
            if (!(other instanceof Spec)) return false;
            Spec that = (Spec) other;
            return blurRadiusDp == that.blurRadiusDp && tintAlpha == that.tintAlpha
                && grainPercent == that.grainPercent && cornerRadiusPx == that.cornerRadiusPx
                && rim == that.rim && look.equals(that.look) && seams == that.seams
                && sliceStart == that.sliceStart && sliceEnd == that.sliceEnd && foot == that.foot
                && stackAlphaPercent == that.stackAlphaPercent
                && java.util.Objects.equals(tintColor, that.tintColor) && band == that.band
                && tintStrengthPercent == that.tintStrengthPercent && ground == that.ground
                && chromeGround == that.chromeGround && ownOutline == that.ownOutline
                && frameBlurDp == that.frameBlurDp;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(blurRadiusDp, tintAlpha, grainPercent, cornerRadiusPx,
                rim, look, seams, sliceStart, sliceEnd, foot, stackAlphaPercent, tintColor, band, tintStrengthPercent,
                ground, chromeGround, ownOutline, frameBlurDp);
        }
    }

    /**
     * The refraction a glass surface draws with: the user's Fancier Glass look while it is on, and
     * the numbers the dock always ran with otherwise. The one rule for every surface that follows
     * the dock's material, so none of them can be plain while the dock is not. A phone that runs no
     * shader draws the plain frost whatever this answers ({@link SharedFrameDrawable}).
     */
    @NonNull
    public static GlassRefraction.Look lookFor(@Nullable GlassRefraction.Look fancierLook) {
        return fancierLook != null ? fancierLook : GlassRefraction.Look.DEFAULT;
    }

    /**
     * The keyboard's glass as its own slot says: its blur and grain follow Global until detached, its
     * tint follows the dock's opacity ({@code dockAlpha}) while its own Intensity row does, and the
     * whole-stack alpha is its Opacity row once that detaches ({@link #keyboardStackAlphaPercent}).
     * Rim, seams and slice are the caller's to set; the tint colour and rim style come from the
     * factory's look in {@link #build}, the same as the dock's.
     */
    @NonNull
    public static Spec keyboard(@NonNull TermuxAppSharedPreferences preferences, float dockAlpha,
                                float cornerRadiusPx, @Nullable GlassRefraction.Look fancierLook) {
        return keyboard(preferences, TermuxAppSharedPreferences.terminalPageId(), dockAlpha,
            cornerRadiusPx, fancierLook);
    }

    /** The keyboard's glass on one half of the wall, which may hold its own values (ADR 0013). */
    @NonNull
    public static Spec keyboard(@NonNull TermuxAppSharedPreferences preferences,
                                int pageId, float dockAlpha,
                                float cornerRadiusPx, @Nullable GlassRefraction.Look fancierLook) {
        boolean linked = preferences.isSurfaceInheriting(
            TermuxAppSharedPreferences.SurfaceSlot.KEYBOARD,
            TermuxAppSharedPreferences.SurfaceProperty.OPACITY, pageId);
        float tint = linked ? dockAlpha
            : preferences.getInAppKeyboardBackgroundOpacity(pageId) / 100f;
        // The keyboard's own Depth and Edge where it holds them (ADR 0017).
        fancierLook = ElementGlass.refraction(preferences,
            com.termux.shared.termux.settings.preferences.LookGrid.Element.KEYBOARD, pageId, fancierLook);
        return Spec.of(preferences.getInAppKeyboardBlurRadius(pageId), tint,
            preferences.getInAppKeyboardGrain(pageId), cornerRadiusPx, fancierLook)
            .withTintStrength(preferences.getInAppKeyboardTintStrength(pageId))
            .withStackAlpha(keyboardStackAlphaPercent(preferences, pageId));
    }

    /**
     * The one alpha over the keyboard's finished stack, in percent. While the keyboard's opacity
     * still follows Global it is the dock's material, and a whole-stack fade would let the unblurred,
     * ungrained wallpaper through and read as a different material, so it stays at 100 exactly as
     * the background colour and Intensity are ignored in that state. Detached, the keyboard's own
     * Opacity row applies. The under-keyboard strip asks here too, so both fade together.
     */
    public static int keyboardStackAlphaPercent(@NonNull TermuxAppSharedPreferences preferences) {
        return keyboardStackAlphaPercent(preferences,
            TermuxAppSharedPreferences.terminalPageId());
    }

    /** {@link #keyboardStackAlphaPercent(TermuxAppSharedPreferences)} on one half of the wall. */
    public static int keyboardStackAlphaPercent(@NonNull TermuxAppSharedPreferences preferences,
                                                int pageId) {
        boolean linked = preferences.isSurfaceInheriting(
            TermuxAppSharedPreferences.SurfaceSlot.KEYBOARD,
            TermuxAppSharedPreferences.SurfaceProperty.OPACITY, pageId);
        return linked ? 100 : preferences.getInAppKeyboardBackdropOpacity(pageId);
    }

    /**
     * The stack itself, bottom to top: {@code backdrop} (the caller's view onto the shared frame,
     * or null where there is nothing to blur) dressed with the frost and the refraction, the tint
     * with its grain and rim, all under the spec's one stack alpha. Where this stack's own
     * backdrop runs the program ({@link SharedFrameDrawable#refracts}) the program draws the
     * outline as its rim and the spec's rim is left out ({@link #wearsRim}); a stack with
     * no backdrop, or one drawn plain, keeps its rim.
     */
    @NonNull
    public static Drawable build(@NonNull GlassSurfaceFactory glass, @NonNull Spec spec,
                                 float density, @Nullable SharedFrameDrawable backdrop) {
        return build(glass, spec, density, backdrop, SharedFrameDrawable::refracts);
    }

    /** How a stack asks whether its own backdrop draws its edge: {@link SharedFrameDrawable#refracts}. */
    interface EdgeProbe {
        boolean drawsEdge(@NonNull SharedFrameDrawable backdrop);
    }

    /**
     * {@link #build(GlassSurfaceFactory, Spec, float, SharedFrameDrawable)} with the question of
     * whether the backdrop refracts put to {@code probe}, asked once it has been handed the look.
     * The tests' way to stand in a refracting frame on a JVM that runs no program.
     */
    @VisibleForTesting
    @NonNull
    static Drawable build(@NonNull GlassSurfaceFactory glass, @NonNull Spec spec, float density,
                          @Nullable SharedFrameDrawable backdrop, @NonNull EdgeProbe probe) {
        List<Drawable> layers = new ArrayList<>(3);
        boolean programEdge = false;
        // The frame the band's face is: its own blur when it draws one, the sharp wallpaper when
        // it has none, so its rows are measured where its content really stands.
        // Glass 0 with Opacity 0 (blur, tint and grain all 0) is no material at all: no backdrop,
        // tint or grain, only the rim the spec asks for. Without this the unblurred wallpaper copy
        // under the frost filter still reads as a faint wash.
        boolean bare = spec.blurRadiusDp <= 0 && spec.tintAlpha <= 0f && spec.grainPercent <= 0
            && spec.tintColor == null;
        // ... unless the frame bends: then it is the glass itself, its bend, edge and rim drawn
        // by the program, as a Home widget card wears them over a Look with no Blur (Prism).
        if (bare && backdrop != null) {
            backdrop.setRefraction(spec.look, density, spec.cornerRadiusPx, spec.seams);
            if (probe.drawsEdge(backdrop)) bare = false;
        }
        if (bare) backdrop = null;
        glass.noteBandBlur(spec.band, backdrop != null ? spec.frameBlurDp() : 0);
        // The frame, when there is one, is drawn over the page's dim: the band's content stands
        // on no dim then, and its ink and even-out are measured so.
        glass.noteBandFrame(spec.band, backdrop != null);
        if (bare) {
            Drawable rimOnly = spec.rim ? glass.rimDrawable(spec.cornerRadiusPx)
                : new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT);
            if (spec.stackAlphaPercent < 100)
                applyStackAlpha(rimOnly, Math.round(255f * spec.stackAlphaPercent / 100f));
            return rimOnly;
        }
        if (backdrop != null) {
            // The content-aware light scatter every glass surface's frame wears.
            // Even-out first where the band has one (ADR 0014, wave 2c): the keyboard's frame is
            // evened on its own rect, then frosted as before. Null for every other stack.
            backdrop.setColorFilter(GlassFilters.withEvenOut(glass.bandEvenOut(spec.band),
                GlassFilters.frost(Math.round(spec.tintAlpha * 100f))));
            // The rim (GlassRim) is drawn under the tint, which dims it as it dims the face.
            backdrop.setRefraction(spec.look, density, spec.cornerRadiusPx, spec.seams);
            programEdge = probe.drawsEdge(backdrop);
            layers.add(backdrop);
            // The page's ground over the frame and under the tint (#283), drawn where the stack's
            // view stands; the frame covers the ground strip otherwise.
            if (spec.ground) {
                GroundUnderGlass ground = new GroundUnderGlass(spec.band == null ? "stack"
                    : spec.band.name().toLowerCase(java.util.Locale.ROOT));
                ground.setOwnBlurDp(spec.blurRadiusDp);
                // A frame that bends draws the glass's bend, edge and rim itself: a bare window's
                // glass laid over it as a picture would hide them, so the ground lays its tint
                // only, where the frame already holds the window's picture.
                ground.setFrameBends(programEdge ? spec.frameBlurDp() : -1);
                ground.setChrome(spec.chromeGround);
                layers.add(ground);
            }
        }
        boolean rim = wearsRim(spec.rim, programEdge);
        if (spec.tintColor != null) {
            layers.add(new android.graphics.drawable.ColorDrawable(spec.tintColor));
            // A scheme colour stands in for the glass tint, and the band's veil still goes over
            // it, under the rim, exactly where the glass path puts it.
            int veil = glass.bandVeil(spec.band);
            if (android.graphics.Color.alpha(veil) > 0)
                layers.add(new android.graphics.drawable.ColorDrawable(veil));
            // The scheme tint wears the surface's grain like every other glass stack.
            if (spec.grainPercent > 0) layers.add(glass.grainLayer(spec.grainPercent));
            if (rim) layers.add(glass.rimDrawable(spec.cornerRadiusPx));
        } else {
            layers.add(glass.surface(spec.tintAlpha, spec.sliceStart, spec.sliceEnd, spec.foot,
                spec.grainPercent, spec.cornerRadiusPx, rim, spec.band,
                spec.tintStrengthPercent));
        }
        Drawable material = layers.size() == 1
            ? layers.get(0) : new LayerDrawable(layers.toArray(new Drawable[0]));
        if (spec.stackAlphaPercent < 100)
            applyStackAlpha(material, Math.round(255f * spec.stackAlphaPercent / 100f));
        // Every layer above paints its full bounds; a view that does not clip the stack (the
        // marks' title capsule) has it cut to its rounded outline here.
        return spec.ownOutline ? new OutlinedGlass(material, spec.cornerRadiusPx) : material;
    }

    /**
     * Whether a stack lays its gradient rim: when its spec asks for one and its own backdrop does
     * not already draw the outline ({@code programEdge}, the program's rim). One edge
     * per surface, decided per stack: another surface's glass refracting says nothing about this
     * one's.
     */
    static boolean wearsRim(boolean specRim, boolean programEdge) {
        return specRim && !programEdge;
    }

    /**
     * Fades a finished glass stack by {@code alpha} (0..255) without flattening it.
     *
     * <p>{@code LayerDrawable.setAlpha} hands the same alpha to every layer, which overwrote the
     * alpha each layer was built at: the grain, built faint on purpose
     * ({@code DockGlassRendering.grainAlpha}, never over 60), came out at the stack's alpha and
     * several times too strong. This scales each layer's own alpha instead, so the grain keeps its
     * proportion to the tint at any opacity. A {@code ColorDrawable} already treats its alpha as a
     * modulator of its colour's own, so it is handed the stack alpha as is.</p>
     */
    public static void applyStackAlpha(@Nullable Drawable drawable, int alpha) {
        if (drawable == null) return;
        int clamped = Math.max(0, Math.min(255, alpha));
        if (clamped == 255) return;
        if (drawable instanceof LayerDrawable) {
            LayerDrawable layers = (LayerDrawable) drawable;
            for (int index = 0; index < layers.getNumberOfLayers(); index++)
                applyStackAlpha(layers.getDrawable(index), clamped);
            return;
        }
        if (drawable instanceof OutlinedGlass) {
            applyStackAlpha(((OutlinedGlass) drawable).getDrawable(), clamped);
            return;
        }
        if (drawable instanceof android.graphics.drawable.ColorDrawable) {
            drawable.setAlpha(clamped);
            return;
        }
        drawable.setAlpha(Math.round(drawable.getAlpha() * clamped / 255f));
    }
}
