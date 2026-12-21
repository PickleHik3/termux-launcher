package com.termux.app.chrome;

import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;

import java.lang.ref.WeakReference;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

/**
 * A stored glass surface's glide, the twin of the live ground's ({@link LivePicture}): while a
 * slide heads for a rest whose frame the blur cache keeps ({@link WallpaperBlurCache#glideFrame}),
 * the surface crossfades from the frame it shows into that rest's frame as far as the slide has
 * come, so its glass lands with the page and nothing fades in after it.
 *
 * <p>The surface draws the glide with the crossfade it already has: the frame it had (its
 * <em>base</em>) goes underneath as the frame it fades from, the rest's frame becomes its frame,
 * and {@link #weight} stands in for the fade's progress. {@link #step} says, once per hardware
 * draw, what to do; when the glide ends short of 1 the surface carries on as a timed fade from
 * where it stood ({@link FrameCrossfade#startAt}), so the glass never jumps.</p>
 *
 * <p>One source serves every surface: the blur cache, set by its renderer. Surfaces that drew
 * over a frame of it list themselves ({@link #noteDrawn}); each step of a slide invalidates them
 * ({@link #moved}), since a still Dock is not redrawn by a page moving under it.</p>
 */
public final class FrameGlide {

    /** What the blur cache answers about glides; main thread. */
    public interface Source {
        /** A count that moves when a slide sets out or its glides end; lookups are kept until it moves. */
        int glideGeneration();

        /** Whether any glide is under way or still shown; false costs a surface nothing more. */
        boolean glides();

        /** The radius whose served frame is {@code frame}, or -1. */
        int radiusServing(@NonNull Bitmap frame);

        /** {@link WallpaperBlurCache#glideFrame}. */
        @Nullable
        Bitmap glideFrame(int blurRadiusDp);

        /** {@link WallpaperBlurCache#glideWeight}. */
        float glideWeight(int blurRadiusDp);
    }

    /** A surface the glide redraws. */
    public interface Surface {
        void invalidateGlide();
    }

    /** Nothing to do: no glide, or one under way at the same frame (its weight moved). */
    public static final int NONE = 0;
    /** A glide began, or turned to another rest: {@link #target} is the frame to fade into. */
    public static final int START = 1;
    /**
     * The glide came to rest away from its base (its frame served, or a fresh cut of its rest on
     * the way): the surface keeps the frame, fading the rest of the way.
     */
    public static final int LAND = 2;
    /** The slide went back: its base is served again, and the surface fades back to it. */
    public static final int LOSE = 3;

    private static final int MAX_SURFACES = 32;

    @Nullable private static Source sSource;
    /**
     * Weak: a surface drawn once and never again (an activity recreated for a theme switch) must
     * not keep its views alive, and goes when the list is full.
     */
    @SuppressWarnings("unchecked")
    @NonNull private static final WeakReference<Surface>[] sDrawn = new WeakReference[MAX_SURFACES];
    private static int sDrawnCount;
    @Nullable private static Handler sMain;
    @NonNull private static final Runnable MOVED = FrameGlide::invalidateDrawn;

    /** The radius the glide runs at; -1 while none runs. */
    private int mRadius = -1;
    @Nullable private Bitmap mTarget;
    private float mWeight;
    /** The slide the glide set out on ({@link Source#glideGeneration}). */
    private int mGeneration;
    /** The base last looked up, the generation it was asked in and the radius serving it (-1 none). */
    @Nullable private Bitmap mLookupBase;
    private int mLookupGeneration;
    private int mLookupRadius = -1;

    /** Main thread: the blur cache glides are read from; null lets none run. */
    public static void setSource(@Nullable Source source) {
        sSource = source;
    }

    /** Main thread: lets {@code source} go, if it is still the one set. */
    public static void clearSource(@NonNull Source source) {
        if (sSource == source) sSource = null;
    }

    /**
     * Main thread, from a draw over a stored frame: this surface is redrawn at the next step of a
     * slide. Listed once; the list empties at each step and refills from the draws it causes.
     */
    public static void noteDrawn(@NonNull Surface surface) {
        for (int i = 0; i < sDrawnCount; i++) {
            if (sDrawn[i].get() == surface) return;
        }
        if (sDrawnCount == MAX_SURFACES) {
            // Full: the surfaces gone go first, then the one listed longest ago.
            int kept = 0;
            for (int i = 0; i < sDrawnCount; i++) {
                if (sDrawn[i].get() != null) sDrawn[kept++] = sDrawn[i];
            }
            if (kept == MAX_SURFACES) {
                System.arraycopy(sDrawn, 1, sDrawn, 0, MAX_SURFACES - 1);
                kept--;
            }
            for (int i = kept; i < sDrawnCount; i++) sDrawn[i] = null;
            sDrawnCount = kept;
        }
        sDrawn[sDrawnCount++] = new WeakReference<>(surface);
    }

    /** Any thread: the layers moved, or a glide came to rest: the listed surfaces draw again. */
    public static void moved() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            invalidateDrawn();
            return;
        }
        Handler main = sMain;
        if (main == null) {
            main = new Handler(Looper.getMainLooper());
            sMain = main;
        }
        main.removeCallbacks(MOVED);
        main.post(MOVED);
    }

    private static void invalidateDrawn() {
        int n = sDrawnCount;
        for (int i = 0; i < n; i++) {
            Surface s = sDrawn[i] == null ? null : sDrawn[i].get();
            sDrawn[i] = null;
            if (s != null) s.invalidateGlide();
        }
        sDrawnCount = 0;
    }

    /** True while a glide runs: the surface's frame is {@link #target}, its base fades under it. */
    public boolean gliding() {
        return mTarget != null;
    }

    /** The frame the glide fades into, or null while none runs. */
    @Nullable
    public Bitmap target() {
        return mTarget;
    }

    /** How far the glide has come, 0 to 1: the progress its crossfade draws at. */
    public float weight() {
        return mWeight;
    }

    /**
     * Once per hardware draw over a stored frame. {@code base} is the frame the surface fades
     * from while gliding, else the frame it shows. Returns {@link #NONE}, {@link #START},
     * {@link #LAND} or {@link #LOSE}; after {@link #LAND} or {@link #LOSE}, {@link #weight} is
     * still where the glide stood, for the fade that carries on from it.
     */
    public int step(@Nullable Bitmap base) {
        Source source = sSource;
        if (mTarget == null) {
            if (source == null || base == null || base.isRecycled() || !source.glides()) return NONE;
            // Which radius serves the base is asked once per slide, not on every draw of it.
            int generation = source.glideGeneration();
            if (base != mLookupBase || generation != mLookupGeneration) {
                mLookupBase = base;
                mLookupGeneration = generation;
                mLookupRadius = source.radiusServing(base);
            }
            int radius = mLookupRadius;
            if (radius < 0) return NONE;
            // The cache picks a rest once the layers set out toward one: until then, none.
            Bitmap target = source.glideFrame(radius);
            float weight = target == null ? 0f : clamp(source.glideWeight(radius));
            if (target == null || target == base || target.isRecycled() || weight <= 0f) return NONE;
            mRadius = radius;
            mTarget = target;
            mWeight = weight;
            mGeneration = generation;
            return START;
        }
        if (source != null && source.glideGeneration() != mGeneration) {
            // A glide from an earlier slide the surface was not drawn to the end of: it left the
            // screen as the slide ran. Unseen since, it ends with no fade on the frame its rest
            // serves (its base, when that slide went back), and the next draw sets out from there,
            // as the rest of the glass does.
            boolean back = base != null && !base.isRecycled()
                && source.radiusServing(base) == mRadius;
            mTarget = null;
            mRadius = -1;
            mWeight = back ? 0f : 1f;
            return back ? LOSE : LAND;
        }
        Bitmap target = source == null ? null : source.glideFrame(mRadius);
        if (target != null && !target.isRecycled()) {
            mWeight = clamp(source.glideWeight(mRadius));
            if (target == mTarget) return NONE;
            // The slide turned toward another rest: the base stays, the frame over it changes.
            mTarget = target;
            return START;
        }
        // The glide ended. Let go short only when the slide went back: the frame it set out from
        // is served again. Its own frame served, or a fresh cut of its rest on the way, it is
        // kept until the surface is handed what the radius serves, which fades in over it.
        boolean back = source != null && base != null && !base.isRecycled()
            && source.radiusServing(base) == mRadius;
        mTarget = null;
        mRadius = -1;
        return back ? LOSE : LAND;
    }

    /** The surface was handed another frame or let its frame go: no glide runs from here. */
    public void reset() {
        mTarget = null;
        mRadius = -1;
        mWeight = 0f;
        mLookupBase = null;
    }

    private static float clamp(float weight) {
        return weight != weight ? 0f : Math.max(0f, Math.min(1f, weight));
    }

    @VisibleForTesting
    static void clearForTest() {
        sSource = null;
        for (int i = 0; i < MAX_SURFACES; i++) sDrawn[i] = null;
        sDrawnCount = 0;
    }
}
