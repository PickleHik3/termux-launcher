package com.termux.app.chrome;

import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.logger.Logger;

/**
 * Builds the dock's and the under-pill strip's glass {@code RenderEffect}: the refraction program
 * fed by whatever picture the backdrop view holds ({@link GlassPicture}). It owns the two programs
 * (the strip's is its own, because an effect copies the uniforms at creation and a dock lens
 * rebuild between the two would hand the strip the dock's rect and the pressed key's lens), and the
 * dock params last built, so a key's lens or a touch light can rebuild the effect without
 * recapturing. Everything the activity owns is read through {@link Host}.
 */
public final class GlassEffects {

    private static final String LOG_TAG = "GlassEffects";

    /** What the activity owns that the effect reads. */
    public interface Host {
        float density();

        /** The dock backdrop view, or null before it is inflated. */
        @Nullable
        View dockBackdrop();

        /** The Fancier Glass look, or null for the numbers the dock always ran with. */
        @Nullable
        GlassRefraction.Look fancierLook();

        /** What the dock's tint covers of the gathered edge, as the last dress pass worked it out. */
        float dockCover();

        /**
         * The dock style's own glass: {@code out[0]} its soft rim band, dp, {@code out[1]} the
         * shelf under a floating slab (0 where it does not float). Asked on every build.
         */
        void slabSurface(@NonNull float[] out);

        boolean keyLensActive();

        float keyLensIntensity();

        /**
         * Fills {@code out} with the held key's lens {centreX, centreY, halfX, halfY, radius} in
         * backdrop coordinates. Filled, not returned: the lens rebuilds the effect every frame.
         */
        void keyLens(@NonNull float[] out);
    }

    @NonNull private final Host mHost;
    @Nullable private GlassRefraction.Program mDockRefraction;

    private boolean mParamsValid = false;
    private float mBlurPx, mCapLeft, mCapTop, mCapRight, mCapBottom, mRadiusPx;
    @NonNull private final float[] mLens = new float[5];
    /** The dock style's soft rim and shelf ({@link Host#slabSurface}), reused. */
    @NonNull private final float[] mSurface = new float[2];
    /** The slab's cap and the program's rect, reused: a crossing rebuilds the effect per frame. */
    @NonNull private final float[] mCap = new float[RoundCut.SIZE];
    @NonNull private final float[] mRect = new float[RoundCut.SIZE];

    public GlassEffects(@NonNull Host host) {
        mHost = host;
    }

    /** True while the dock's effect is installed and its params are remembered. */
    public boolean paramsValid() {
        return mParamsValid;
    }

    /** No live backdrop shader any more: the key lens falls back to the bubble border. */
    public void invalidateParams() {
        mParamsValid = false;
    }

    /** Whether the dock's glass refracts: built once at least (never below Android 13). */
    public boolean refracts() {
        return mDockRefraction != null;
    }

    /**
     * Lights the dock's glass at {@code x, y} (the effect's coordinates) at {@code intensity} and
     * redraws it, as a key lens does; a key's lens holding the glass puts the light out instead
     * and leaves its effect alone. Nothing before the glass refracts.
     */
    public void touch(float x, float y, float intensity) {
        GlassRefraction.Program program = mDockRefraction;
        if (program == null) return;
        if (mHost.keyLensActive()) {
            program.clearTouch();
            return;
        }
        program.setTouch(x, y, GlassTouchLight.RADIUS_DP * mHost.density(), intensity);
        rebuildForLens();
    }

    /** Puts the dock's touch light out, redrawing the glass unless a key's lens holds it. */
    public void clearTouch() {
        GlassRefraction.Program program = mDockRefraction;
        if (program == null) return;
        program.clearTouch();
        if (!mHost.keyLensActive()) rebuildForLens();
    }

    /**
     * Builds the dock's effect and remembers its params for {@link #rebuildForLens}. Null below
     * Android 13 or if the shader fails to compile, so the caller falls back to a plain blur.
     */
    @Nullable
    public RenderEffect buildDockAndRemember(float blurPx, float capLeft, float capTop,
                                             float capRight, float capBottom, float radiusPx) {
        RenderEffect glass = buildDock(blurPx, capLeft, capTop, capRight, capBottom, radiusPx);
        mBlurPx = blurPx;
        mCapLeft = capLeft;
        mCapTop = capTop;
        mCapRight = capRight;
        mCapBottom = capBottom;
        mRadiusPx = radiusPx;
        mParamsValid = (glass != null);
        return glass;
    }

    @Nullable
    public RenderEffect buildDock(float blurPx, float capLeft, float capTop, float capRight,
                                  float capBottom, float radiusPx) {
        return build(blurPx, capLeft, capTop, capRight, capBottom, radiusPx);
    }

    /** Rebuild + re-apply the dock's effect with the current lens state (no recapture). */
    public void rebuildForLens() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !mParamsValid) {
            if (MotionLog.enabled) MotionLog.log("lens-rebuild", "skipped params=" + mParamsValid); // DIAG(lens)
            return;
        }
        View backdrop = mHost.dockBackdrop();
        if (backdrop == null || backdrop.getVisibility() != View.VISIBLE) {
            if (MotionLog.enabled) MotionLog.log("lens-rebuild", "skipped backdrop="
                + (backdrop == null ? "none" : backdrop.getVisibility())); // DIAG(lens)
            return;
        }
        RenderEffect glass = buildDock(mBlurPx, mCapLeft, mCapTop, mCapRight, mCapBottom, mRadiusPx);
        if (MotionLog.enabled) MotionLog.log("lens-rebuild", "rect=" + mRect[0] + "," + mRect[1]
            + "," + mRect[2] + "," + mRect[3] + " r=" + mRect[4]
            + " backdropTy=" + backdrop.getTranslationY() + " top=" + backdrop.getTop()); // DIAG(lens)
        if (glass != null) {
            backdrop.setRenderEffect(glass);
        }
    }

    @Nullable
    private RenderEffect build(float blurPx, float capLeft, float capTop,
                               float capRight, float capBottom, float radiusPx) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return null;
        }
        try {
            GlassRefraction.Program program = mDockRefraction;
            if (program == null) {
                // The backdrop view draws the stored frame alone: it is the content the glass
                // bends, and takes the glass's colour.
                program = GlassRefraction.Program.overContent(mHost.density());
                mDockRefraction = program;
            }
            if (program == null) {
                return null;
            }
            RoundCut.set(mCap, capLeft, capTop, capRight, capBottom, radiusPx);
            program.setRect(mCap[RoundCut.LEFT], mCap[RoundCut.TOP], mCap[RoundCut.RIGHT],
                mCap[RoundCut.BOTTOM], mCap[RoundCut.RADIUS]);
            // The user's knobs while Fancier Glass is on, the numbers this dock always ran with
            // otherwise. The look is a value the host already holds, so a key's lens rebuilding
            // this per frame reads no preference.
            program.setLook(GlassStack.lookFor(mHost.fancierLook()));
            // The Dock design's own glass (the Tray's soft rim and shelf).
            mHost.slabSurface(mSurface);
            program.setDockSurface(mSurface[0], mSurface[1]);
            // Per-key lens state (0 intensity == no lens, dock refraction unchanged).
            if (mHost.keyLensActive() && mHost.keyLensIntensity() > 0f) {
                mHost.keyLens(mLens);
                program.setLens(mLens[0], mLens[1], mLens[2], mLens[3], mLens[4],
                    mHost.keyLensIntensity());
                // A held key's lens owns the dock's glass: an icon's touch light yields to it.
                program.clearTouch();
            } else {
                program.clearLens();
            }
            // Built afresh each time: the effect copies the program's uniforms as they are now.
            RenderEffect shaderEffect = program.effect();
            if (shaderEffect == null) return null;
            if (blurPx > 0f) {
                RenderEffect blur = RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP);
                return RenderEffect.createChainEffect(shaderEffect, blur);
            }
            return shaderEffect;
        } catch (Throwable t) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Glass refraction shader failed; falling back to blur", t);
            return null;
        }
    }
}
