package com.termux.app.chrome;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.chrome.scene.LiveSceneFrame;

import java.util.Objects;

/**
 * A glass surface's view onto the shared pre-blurred wallpaper frame: the frame is sampled, on
 * every draw, at wherever the surface is on screen right then, shifted by the wallpaper's live
 * parallax offset. Nothing is ever cut out of the frame.
 *
 * <p>This replaces the per-surface crops the dock, the keyboard, the under-pill strip, the top
 * bars, the palette, the sheet and the drawer plane used to hold. A crop is a picture of where
 * the surface was when it was cut: cut while the stack travelled it landed at the translated
 * position for the rest of the slide, cut wider for the parallax it still had to be re-cut on
 * every geometry change, each one a main-thread bitmap the size of the surface, swapped in with
 * no fade. Here the frame is drawn through a {@link BitmapShader} whose matrix is re-aimed per
 * draw from the surface's {@link GlassAnchor.Origin}, which is exactly what the pane slabs
 * already did — every surface now reads the same frame the same way, so none can drift.</p>
 *
 * <p>The frame is stored at the resolution it was blurred at, so the matrix scales it up to the
 * rect it was captured for; a wallpaper change's replacement fades in over the frame it
 * displaced ({@link FrameCrossfade}) by drawing both, never by compositing a third bitmap. The
 * bitmaps are the cache's own and are never recycled here: {@link #shows} lets the in-use scan
 * find them so the cache leaves them alone while they are on screen.</p>
 *
 * <p>With Fancier Glass on ({@link #setRefraction}), the same aim goes to
 * {@link GlassRefraction} as uniforms and the frame is drawn through its program instead, bent
 * at the rim and its outline gathering the wallpaper's light, in the one pass the plain draw
 * already took.</p>
 *
 * <p>The drawable reports no intrinsic size. Every host is a {@code fitXY} {@code ImageView} or
 * a background, both of which size the drawable to the view, and neither host pads, so drawable
 * coordinates are the view's own — which is what the anchor's origin describes.</p>
 */
public final class SharedFrameDrawable extends Drawable
        implements LiveSceneFrame.Surface, UnderLight.Lit, GlassCorner.Rounded, FrameGlide.Surface,
        ScreenCurve.Curved, GlassTop.Topped, GlassEdge.Edged {

    @NonNull private final Paint mPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    @NonNull private final Paint mPreviousPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    @NonNull private final Matrix mMatrix = new Matrix();
    @NonNull private final float[] mAim = new float[4];
    @NonNull private final float[] mRim = new float[4];
    @NonNull private final Rect mFrameRect = new Rect();
    @NonNull private final int[] mOrigin = new int[2];
    @NonNull private final FrameCrossfade mCrossfade = new FrameCrossfade();
    /**
     * A slide toward a kept rest: while it runs {@link #mFrame} is that rest's frame and
     * {@link #mPreviousFrame} the one it fades from, at the slide's progress, not the clock's.
     */
    @NonNull private final FrameGlide mGlide = new FrameGlide();
    @NonNull private final GlassAnchor.Origin mAnchor;
    @Nullable private final WallpaperParallax mParallax;

    @Nullable private Bitmap mFrame;
    @Nullable private BitmapShader mShader;
    /** The frame {@link #mFrame} is fading in from; held, not recycled, until the fade lands. */
    @Nullable private Bitmap mPreviousFrame;
    @Nullable private BitmapShader mPreviousShader;
    private int mAlpha = 255;
    /** What this draw reads, the stored frame or the scene's live frame, and which the paints hold. */
    @NonNull private final GlassSource mSource = new GlassSource();
    /** A clearer frame of the same rect for the bent edge to show, or null; see {@link #setClearFrame}. */
    @Nullable private Bitmap mClearFrame;
    @Nullable private BitmapShader mClearShader;
    /** A finger on this surface, in its own coordinates; see {@link #setTouch}. */
    private boolean mTouchOn;
    /** The light beneath ({@link UnderLight#uniform}): linear rgb and strength, all 0 while out. */
    private final float[] mUnder = new float[4];
    private final float[] mUnderNext = new float[4];
    private float mTouchX, mTouchY, mTouchRadiusPx, mTouchIntensity;

    /** Fancier Glass, or null for the plain draw. */
    @Nullable private GlassRefraction.Look mLook;
    private float mLookDensity;
    private float mRimRadiusPx;
    private int mSeams;
    /**
     * The host view's pose ({@link GlassPose}) as the programs were last handed it, scratch to read
     * the next into, the gate's answer for the pose under way, and the draws in a row it read the
     * same: as on a pane's slab, a pose held still for {@link #POSE_STILL_DRAWS} draws asks for no
     * more frames, and a pose at rest asks for none.
     */
    @NonNull private final GlassPose mPose = new GlassPose();
    @NonNull private final GlassPose mPoseNext = new GlassPose();
    private int mPoseAllowed = POSE_UNASKED;
    private int mPoseStillDraws;
    @Nullable private GlassMotionGate.Gate mMotionGate;
    private static final int POSE_UNASKED = -1;
    private static final int POSE_NO = 0;
    private static final int POSE_YES = 1;
    private static final int POSE_STILL_DRAWS = 6;

    /**
     * The programs the frame and the frame it crossfades from draw through, while {@link #mLook}
     * is set and the phone runs one; every uniform a kept program reads is written afresh before
     * it draws again.
     */
    @NonNull private final GlassPrograms mPrograms = new GlassPrograms(mPaint, mPreviousPaint);

    /**
     * @param frame     a resident frame of the blur cache, at whatever resolution it holds it
     * @param frameRect the screen rect that frame was captured for
     * @param parallax  the wallpaper's live offset, or null while nothing pans
     * @param anchor    where this surface samples from; see {@link GlassAnchor}
     */
    public SharedFrameDrawable(@NonNull Bitmap frame, @NonNull Rect frameRect,
                               @Nullable WallpaperParallax parallax,
                               @NonNull GlassAnchor.Origin anchor) {
        mAnchor = anchor;
        mParallax = parallax;
        setFrame(frame, frameRect, false);
    }

    /**
     * A surface that holds no stored frame and draws only the wallpaper scene's published frame
     * ({@link LiveSceneFrame}), nothing while none is out. For a sheet that must cover what is
     * beneath it while the scene runs without a still to blur ({@code TermuxActivity.buildTrmxGlass}).
     * {@link #frame} is not answered here: such a drawable is on a sheet's stack alone, which the
     * stored-frame scans never reach.
     */
    public SharedFrameDrawable(@Nullable WallpaperParallax parallax, @NonNull GlassAnchor.Origin anchor) {
        mAnchor = anchor;
        mParallax = parallax;
    }

    /** The blur this surface wears, dp: what it asks of the wallpaper scene's frame when it draws that. */
    private int mBlurDp;

    public void setBlurDp(int blurDp) {
        mBlurDp = blurDp;
    }

    @androidx.annotation.VisibleForTesting
    public int blurDp() {
        return mBlurDp;
    }

    /**
     * Points this surface at another frame — the same radius re-blurred for a new wallpaper, or a
     * rotation's new capture. With {@code crossfade}, and only while the new frame was captured
     * for the very rect the old one was (a wallpaper change, never a rotation), the old one stays
     * underneath and the new one fades in over {@link FrameCrossfade#DURATION_MS}.
     */
    public void setFrame(@NonNull Bitmap frame, @NonNull Rect frameRect, boolean crossfade) {
        // A recycled bitmap cannot be wrapped in a shader (it throws): keep drawing what is held
        // (draw() skips a frame that is itself recycled) until the next pass hands a live one.
        if (frame.isRecycled()) return;
        if (frame == mFrame && mFrameRect.equals(frameRect)) return;
        if (mGlide.gliding()) {
            // The frame the glide fades from, handed again while the slide runs: it stands.
            if (frame == mPreviousFrame && mFrameRect.equals(frameRect)) return;
            // Anything else ends it. What showed was mostly the glide's frame, now mFrame, which
            // the new one fades in over.
            mGlide.reset();
        }
        if (MotionLog.enabled) {
            Callback host = getCallback();
            MotionLog.log("glass", "s=" + (host instanceof android.view.View
                ? MotionLog.surfaceName((android.view.View) host) : "drawable" + MotionLog.tag(this))
                + " r=shared f=" + MotionLog.tag(frame) + (crossfade && mFrame != null ? " fade" : ""));
        }
        if (crossfade && mFrame != null && mFrame != frame && !mFrame.isRecycled()
            && mFrameRect.equals(frameRect)) {
            mPreviousFrame = mFrame;
            mPreviousShader = mShader;
            mCrossfade.start();
        } else {
            mPreviousFrame = null;
            mPreviousShader = null;
            mCrossfade.cancel();
        }
        mFrame = frame;
        // CLAMP: the frame may fall a pixel short of its rect once it has been scaled down for
        // the blur and back up here; the edge column is stretched over the shortfall rather than
        // showing a strip of nothing, as the pane slabs already draw it.
        mShader = new BitmapShader(frame, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        mFrameRect.set(frameRect);
        syncRefraction();
        invalidateSelf();
    }

    /**
     * Fancier Glass on this surface: the frame is bent under the rim and lit along it, through
     * {@link GlassRefraction}. Null puts the plain draw back — the default mode, and what every
     * phone below API 33 draws whatever it is handed. Idempotent, so every pass may restate it.
     *
     * @param density        the screen's density, which converts the look's dp
     * @param cornerRadiusPx the rounded rect the rim follows: the surface's own corner
     * @param seams          {@link GlassRefraction#SEAM_TOP} and friends: edges another glass
     *                       surface continues past, which take no rim
     */
    public void setRefraction(@Nullable GlassRefraction.Look look, float density,
                              float cornerRadiusPx, int seams) {
        if (Objects.equals(look, mLook) && mLookDensity == density
            && mRimRadiusPx == cornerRadiusPx && mSeams == seams) return;
        boolean hadLens = hasLensZone();
        mLook = look;
        mLookDensity = density;
        mRimRadiusPx = cornerRadiusPx;
        mSeams = seams;
        syncRefraction();
        invalidateSelf();
        // A look that gains or loses its lens zone (Depth to or from 0) changes whether the lamp
        // can be seen, with no new glass and no new bounds: the owner decides its cue again.
        Runnable listener = mOnLightsChanged;
        if (listener != null && hadLens != hasLensZone()) listener.run();
    }

    private float mCurveBend;
    @NonNull private final float[] mCurveRect = new float[4];

    /** Drawn by the program alone: below Android 13, where no screen effect runs, it stays flat. */
    @Override
    public void setScreenCurve(float bend, float left, float top, float right, float bottom) {
        float[] r = mCurveRect;
        if (bend == mCurveBend && (bend == 0f
            || (r[0] == left && r[1] == top && r[2] == right && r[3] == bottom))) return;
        mCurveBend = bend;
        r[0] = left;
        r[1] = top;
        r[2] = right;
        r[3] = bottom;
        mPrograms.curve(bend, r);
        invalidateSelf();
    }

    /** The outline's radius in px, the program's rim; a drag box clamps it to its size. */
    @Override
    public void setCornerRadiusPx(float radiusPx) {
        GlassRefraction.Look look = mLook;
        if (look == null) return;
        setRefraction(look, mLookDensity, radiusPx, mSeams);
    }

    @Nullable private Runnable mOnLightsChanged;

    @Override
    public void setOnLightsChanged(@Nullable Runnable listener) {
        mOnLightsChanged = listener;
    }

    /** The look has a lens zone: Depth above 0. At Depth 0 the shader skips the bend. */
    private boolean hasLensZone() {
        GlassRefraction.Look look = mLook;
        return look != null && look.bendDp > 0;
    }

    /**
     * True while the frame is drawn through the refraction program rather than plain: the
     * program then draws this surface's outline, the gathered light, and a stack over it lays no
     * rim of its own ({@link GlassStack#build}).
     */
    public boolean refracts() {
        return mPrograms.program() != null;
    }

    /**
     * A clearer frame of the wallpaper, captured for the very rect the frame was (the cache's
     * one rect at a lower blur), which the bent edge shows in place of the frost under the look's
     * clarity. It may be held at any resolution; the program is told its pixel size against the
     * frame's. Null, the default, keeps the frost at the edge. Plain draws ignore it. The frame
     * counts as on screen ({@link #shows}) while it is set.
     */
    public void setClearFrame(@Nullable Bitmap clearFrame) {
        // A recycled bitmap cannot be wrapped in a shader (it throws): keep the frost at the edge.
        if (clearFrame != null && clearFrame.isRecycled()) clearFrame = null;
        if (clearFrame == mClearFrame) return;
        mClearFrame = clearFrame;
        mClearShader = clearFrame == null ? null
            : new BitmapShader(clearFrame, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        mSource.storedBound();
        syncClarity();
        invalidateSelf();
    }

    /** Hands the program the clear frame at its pixel size against the frame's, or nothing. */
    private void syncClarity() {
        mPrograms.setClarity(mFrame, mClearFrame, mClearShader);
    }

    /**
     * A finger resting on this surface at {@code (x, y)} in its own coordinates (the view's), its
     * light reaching {@code radiusPx}, at {@code intensity} 0..1. The caller animates the fade
     * and restates the position on every move; a plain draw, and a phone without the program,
     * ignore it. See {@link GlassRefraction.Program#setTouch}.
     */
    public void setTouch(float x, float y, float radiusPx, float intensity) {
        if (mTouchOn && mTouchX == x && mTouchY == y && mTouchRadiusPx == radiusPx
            && mTouchIntensity == intensity) return;
        mTouchOn = true;
        mTouchX = x;
        mTouchY = y;
        mTouchRadiusPx = radiusPx;
        mTouchIntensity = intensity;
        GlassRefraction.Program program = mPrograms.program();
        if (program == null) return;
        program.setTouch(x, y, radiusPx, intensity);
        invalidateSelf();
    }

    /** No finger on this surface. */
    public void clearTouch() {
        if (!mTouchOn) return;
        mTouchOn = false;
        mTouchIntensity = 0f;
        GlassRefraction.Program program = mPrograms.program();
        if (program == null) return;
        program.clearTouch();
        invalidateSelf();
    }

    /**
     * The light beneath the slab ({@link UnderLight}) in {@code colour} at {@code strength}; 0 puts
     * it out. Drawn by the program only, so a plain draw shows none (answers {@link #canShowUnderLight}).
     * Written only on a change.
     */
    @Override
    public boolean setUnderLight(int colour, float strength) {
        UnderLight.uniform(colour, strength, mUnderNext);
        if (!java.util.Arrays.equals(mUnderNext, mUnder)) {
            System.arraycopy(mUnderNext, 0, mUnder, 0, 4);
            syncUnderLight();
            if (mPrograms.program() != null) invalidateSelf();
        }
        return canShowUnderLight();
    }

    /**
     * Whether this glass can show the lamp: its program runs, and the Depth is above 0, so the
     * lens zone the light is seen in exists (at Depth 0 the shader skips the bend).
     */
    boolean canShowUnderLight() {
        return mPrograms.program() != null && hasLensZone();
    }

    /** The light beneath's strength as last set, read back by tests. */
    @VisibleForTesting
    float underLightStrength() {
        return mUnder[3];
    }

    /** The light beneath as the programs should carry it, after either was set or replaced. */
    private void syncUnderLight() {
        GlassRefraction.Program program = mPrograms.program();
        if (program != null) program.setUnderLight(mUnder[0], mUnder[1], mUnder[2], mUnder[3]);
        GlassRefraction.Program previous = mPrograms.previous();
        if (previous != null) previous.setUnderLight(mUnder[0], mUnder[1], mUnder[2], mUnder[3]);
    }

    /** The touch state as the program should carry it, after the program was set or replaced. */
    private void syncTouch() {
        GlassRefraction.Program program = mPrograms.program();
        if (program == null) return;
        if (mTouchOn) program.setTouch(mTouchX, mTouchY, mTouchRadiusPx, mTouchIntensity);
        else program.clearTouch();
    }

    /** The look, rim radius and seams last handed to {@link #setRefraction}, read back by tests. */
    @VisibleForTesting
    @Nullable
    GlassRefraction.Look refractionLook() {
        return mLook;
    }

    @VisibleForTesting
    public float refractionRadiusPx() {
        return mRimRadiusPx;
    }

    /**
     * Points the paints at the program or at the frame's own shader, whichever the look asks for
     * and the phone can run. On every frame change and look change, never per draw: the program
     * captures its input when it is set.
     */
    private void syncRefraction() {
        mSource.storedBound();
        if (!mPrograms.dress(mLook, mLookDensity, mShader, mPreviousShader)) return;
        syncClarity();
        syncTouch();
        syncRimRect();
        syncUnderLight();
        mPrograms.curve(mCurveBend, mCurveRect);
    }

    /** The rim's top edge below the bounds' own ({@link GlassTop}). */
    private int mTopPx;

    @Override
    public void setGlassTopPx(int topPx) {
        if (mTopPx == topPx) return;
        mTopPx = topPx;
        syncRimRect();
        invalidateSelf();
    }

    private float mEdgeOut = GlassEdge.AS_DRESSED;

    @Override
    public void setEdgeOut(float share) {
        if (mEdgeOut == share) return;
        mEdgeOut = share;
        syncRimRect();
        invalidateSelf();
    }

    /** The rim follows the bounds, pushed past them on every seam side; see {@link GlassRefraction#rimRect}. */
    private void syncRimRect() {
        GlassRefraction.Look look = mLook;
        if (look == null) return;
        Rect bounds = getBounds();
        GlassRefraction.rimRect(mRim, bounds.left, bounds.top + mTopPx, bounds.right, bounds.bottom,
            GlassRefraction.seamReachPx(look, mLookDensity, mRimRadiusPx), mSeams, mEdgeOut);
    }

    @Override
    protected void onBoundsChange(@NonNull Rect bounds) {
        super.onBoundsChange(bounds);
        syncRimRect();
    }

    /** The frame this surface draws. */
    @NonNull
    public Bitmap frame() {
        Bitmap frame = mFrame;
        if (frame == null) throw new IllegalStateException("a shared frame drawable always holds a frame");
        return frame;
    }

    /** The screen rect the frame was captured for. Read only. */
    @NonNull
    public Rect frameRect() {
        return mFrameRect;
    }

    /** True while {@code bitmap} is on screen through this drawable: the frame, or one still fading out. */
    public boolean shows(@Nullable Bitmap bitmap) {
        if (bitmap == null) return false;
        if (bitmap == mFrame || bitmap == mClearFrame) return true;
        return bitmap == mPreviousFrame && (mGlide.gliding() || !mCrossfade.isFinished());
    }

    @Override
    public void invalidateGlide() {
        invalidateSelf();
    }

    /**
     * False under Reduce motion: a glide that ends short of 1 lands outright. The view is found
     * through any drawable this one sits in (a glass stack's layers, an outline around it).
     */
    private boolean glideEases() {
        Callback host = getCallback();
        for (int depth = 0; depth < 8 && host instanceof Drawable; depth++) {
            host = ((Drawable) host).getCallback();
        }
        return !(host instanceof android.view.View)
            || !com.termux.app.ReducedMotion.isEnabled(((android.view.View) host).getContext());
    }

    /**
     * One step of a slide's glide, before this draw picks its frame ({@link FrameGlide#step}): a
     * glide that starts puts the rest's frame over the one shown, one that turns swaps the frame
     * over it, one that lands or is let go carries on as a timed fade from where it stood.
     */
    private void stepGlide() {
        boolean was = mGlide.gliding();
        int step = mGlide.step(was ? mPreviousFrame : mFrame);
        if (step != FrameGlide.NONE && MotionLog.enabled) {
            Callback host = getCallback();
            MotionLog.log("glass", "s=" + (host instanceof android.view.View
                ? MotionLog.surfaceName((android.view.View) host) : "drawable" + MotionLog.tag(this))
                + " r=shared-glide step=" + step + " to=" + MotionLog.tag(mGlide.target())
                + " at=" + mGlide.weight());
        }
        if (step == FrameGlide.START) {
            Bitmap target = mGlide.target();
            if (target == null) return;
            if (!was) {
                mPreviousFrame = mFrame;
                mPreviousShader = mShader;
            }
            mCrossfade.cancel();
            mFrame = target;
            mShader = new BitmapShader(target, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            syncRefraction();
        } else if (step == FrameGlide.LAND) {
            // At rest away from the base: the rest of the way on the clock, from where the slide
            // left it, or at once under Reduce motion.
            if (glideEases()) mCrossfade.startAt(mGlide.weight());
            else mCrossfade.cancel();
        } else if (step == FrameGlide.LOSE) {
            Bitmap base = mPreviousFrame;
            if (base == null || base.isRecycled()) {
                mCrossfade.cancel();
                return;
            }
            // Back to the base, fading out of the frame that was gliding in, from where it stood.
            mPreviousFrame = mFrame;
            mPreviousShader = mShader;
            mFrame = base;
            mShader = new BitmapShader(base, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            if (glideEases()) mCrossfade.startAt(1f - mGlide.weight());
            else mCrossfade.cancel();
            syncRefraction();
        }
    }

    /**
     * The shared-frame drawable a view holds, looking inside a {@link LayerDrawable} for the
     * keyboard's stacked material; null when the view draws something else.
     */
    @Nullable
    public static SharedFrameDrawable of(@Nullable Drawable drawable) {
        if (drawable instanceof SharedFrameDrawable) return (SharedFrameDrawable) drawable;
        if (drawable instanceof LayerDrawable) {
            LayerDrawable layers = (LayerDrawable) drawable;
            for (int i = 0; i < layers.getNumberOfLayers(); i++) {
                SharedFrameDrawable found = of(layers.getDrawable(i));
                if (found != null) return found;
            }
        }
        if (drawable instanceof OutlinedGlass) return of(((OutlinedGlass) drawable).getDrawable());
        return null;
    }

    /** The ground its stack lays over this frame; null for none. */
    @Nullable private GroundUnderGlass mGround;

    /** Names the ground laid over this frame, which may cover it whole ({@link GroundUnderGlass#hidesFrame}). */
    void setGround(@Nullable GroundUnderGlass ground) {
        mGround = ground;
    }

    /**
     * Draws the frame {@link GlassSource} picks: the scene's live frame while one is out, else the
     * stored frame. Either is one shared shader re-aimed by this surface's anchor and drawn through
     * the program or plain; only the stored frame pans with the wallpaper and crossfades. With the
     * scene on, the program's clearer picture is the live frame itself ({@code setInput} binds it
     * as both), so the bent edge keeps the frost.
     */
    @Override
    public void draw(@NonNull Canvas canvas) {
        if (mGround != null && mGround.hidesFrame()) return;
        Rect bounds = getBounds();
        // Only a GPU draw of the stored frame glides: a software pass (a window capture) and a
        // scene's live frame leave the glide as it stands.
        if (mFrame != null && canvas.isHardwareAccelerated() && LiveSceneFrame.current() == null) {
            FrameGlide.noteDrawn(this);
            stepGlide();
        }
        Bitmap frame = mFrame;
        BitmapShader shader = mShader;
        if (bounds.isEmpty() || (frame != null && (frame.isRecycled() || shader == null))) return;
        GlassSource source = mSource;
        int kind = source.select(false, LiveSceneFrame.current(), frame, shader, mFrameRect,
            mParallax == null ? 0f : mParallax.offsetPx(),
            mParallax == null ? 0f : mParallax.offsetYPx());
        boolean hardwareCanvas = canvas.isHardwareAccelerated();
        // The live frame is a hardware bitmap: a software pass (a RealtimeBlurView capturing the
        // window) sits it out rather than throwing.
        if (kind == GlassSource.SCENE && !hardwareCanvas) return;
        // The scene went off: the still frame goes back on the paints. Re-syncing is safe on a
        // software pass too, so it is taken here; the scene's one-shot rebind is taken only once
        // this draw is past every early return, or a pass that sits out would consume it.
        if (kind != GlassSource.SCENE && source.takeRebind()) syncRefraction();
        GlassRefraction.Program program = mPrograms.program();
        // A software canvas refuses a RuntimeShader outright: a RealtimeBlurView drawing the
        // window into its bitmap is one. That pass only feeds another view's blur, so the frame
        // is left out of it rather than drawn and thrown. A frame held in GPU memory
        // (HardwareFrame) is refused the same way, and sits the pass out the same way.
        if (!hardwareCanvas && (program != null
                || (frame != null && frame.getConfig() == Bitmap.Config.HARDWARE)
                || (mPreviousFrame != null
                    && mPreviousFrame.getConfig() == Bitmap.Config.HARDWARE))) return;
        BitmapShader aimShader = source.shader();
        Bitmap aimFrame = source.bitmap();
        if (aimShader == null || aimFrame == null) return;
        if (kind == GlassSource.SCENE && source.takeRebind()) {
            if (program != null) program.setInput(aimShader);
            else mPaint.setShader(aimShader);
        }
        mAnchor.originOnScreen(mOrigin);
        source.aim(mAim, mOrigin[0], mOrigin[1]);
        float ownScale = mAnchor instanceof GlassAnchor.Scaled ? ((GlassAnchor.Scaled) mAnchor).scale() : 1f;
        unscale(mAim, ownScale);
        boolean crossfades = source.crossfades();
        if (program != null) {
            // The same aim, as uniforms: the program samples the frame by its own pixels.
            program.setAim(mAim[0], mAim[1], mAim[2], mAim[3]);
            program.setFrameSize(aimFrame.getWidth(), aimFrame.getHeight());
            program.setRect(mRim[0], mRim[1], mRim[2], mRim[3], mRimRadiusPx);
            syncPose(program, crossfades ? mPrograms.previous() : null);
        } else {
            matrixOf(mMatrix, mAim);
            aimShader.setLocalMatrix(mMatrix);
        }
        if (kind == GlassSource.SCENE) LiveSceneFrame.noteDrawn(this, mBlurDp);
        boolean gliding = mGlide.gliding();
        float progress = gliding ? mGlide.weight() : mCrossfade.progress();
        Bitmap previous = mPreviousFrame;
        BitmapShader previousShader = mPreviousShader;
        boolean fading = crossfades && progress < 1f && previous != null && !previous.isRecycled()
            && previousShader != null;
        if (fading) {
            // The retired frame shares this rect; only its own pixel size may differ.
            aim(mAim, mFrameRect, previous.getWidth(), previous.getHeight(), mOrigin[0],
                mOrigin[1], source.parallaxPx(), source.parallaxYPx());
            unscale(mAim, ownScale);
            GlassRefraction.Program previousProgram = program == null ? null : mPrograms.previous();
            if (previousProgram != null) {
                previousProgram.setAim(mAim[0], mAim[1], mAim[2], mAim[3]);
                previousProgram.setFrameSize(previous.getWidth(), previous.getHeight());
                previousProgram.setRect(mRim[0], mRim[1], mRim[2], mRim[3], mRimRadiusPx);
            } else {
                matrixOf(mMatrix, mAim);
                previousShader.setLocalMatrix(mMatrix);
                mPreviousPaint.setShader(previousShader);
            }
            mPreviousPaint.setAlpha(mAlpha);
            mPrograms.drawPrevious(canvas, bounds.left, bounds.top, bounds.right, bounds.bottom);
            mPaint.setAlpha(Math.round(mAlpha * progress));
            mPrograms.draw(canvas, bounds.left, bounds.top, bounds.right, bounds.bottom);
            // A glide is drawn again as the slide moves (FrameGlide.moved), a fade by the clock.
            if (!gliding) invalidateSelf();
            return;
        }
        // A glide that has come all the way keeps its base until its frame is served.
        if (crossfades && !gliding) {
            mPreviousFrame = null;
            mPreviousShader = null;
            mPrograms.endCrossfade();
        }
        mPaint.setAlpha(mAlpha);
        mPrograms.draw(canvas, bounds.left, bounds.top, bounds.right, bounds.bottom);
    }

    /**
     * Hands the programs the host view's pose ({@link GlassPose#read}): the page's turn and scale
     * and any turn on the way up (the plank's tip), never its slide. The gate is asked once, as
     * the pose leaves rest; where the glass may not move the surface draws at rest. While the
     * pose moves the surface asks for its next frame, since a page's turn changes its view
     * properties without redrawing it; at rest it asks for none. Allocates nothing.
     */
    private void syncPose(@NonNull GlassRefraction.Program program,
                          @Nullable GlassRefraction.Program previous) {
        GlassRefraction.Look look = mLook;
        View host = look == null || look.concave ? null : GlassPose.hostOf(this);
        GlassPose next = mPoseNext;
        if (host == null) next.reset();
        else GlassPose.read(host, next);
        if (next.isRest()) {
            mPoseAllowed = POSE_UNASKED;
        } else if (host != null) {
            if (mPoseAllowed == POSE_UNASKED) {
                GlassMotionGate.Gate gate = mMotionGate;
                if (gate == null) {
                    gate = GlassMotionGate.of(host.getContext());
                    mMotionGate = gate;
                }
                mPoseAllowed = gate.allowed() ? POSE_YES : POSE_NO;
            }
            if (mPoseAllowed == POSE_NO) next.reset();
        }
        boolean moved = !next.same(mPose);
        mPose.set(next);
        program.setPose(mPose);
        if (previous != null) previous.setPose(mPose);
        if (mPose.isRest()) {
            mPoseStillDraws = 0;
            return;
        }
        if (moved) mPoseStillDraws = 0;
        else mPoseStillDraws++;
        if (mPoseStillDraws < POSE_STILL_DRAWS) invalidateSelf();
    }

    /** A new live frame is out: draw it. */
    @Override
    public void invalidateLive() {
        invalidateSelf();
    }

    /**
     * The aim that puts frame pixel {@code (0, 0)} where the frame's rect begins on screen, seen
     * from a surface whose own origin is {@code (originX, originY)}: the frame is scaled from its
     * stored size up to the rect, then moved so that this surface's local {@code (0, 0)} samples
     * the frame at {@code origin - rect + offset}. The parallax carries the wallpaper left under
     * the surface, so the sample moves right by the same amount; Trmx's stack pan
     * ({@code offsetYPx}) carries it up, so the sample moves down.
     *
     * @param out {@code {scaleX, scaleY, translateX, translateY}}: local = frame * scale + translate
     */
    static void aim(@NonNull float[] out, @NonNull Rect frameRect, int frameWidth, int frameHeight,
                    int originX, int originY, float offsetPx, float offsetYPx) {
        out[0] = frameRect.width() / (float) Math.max(1, frameWidth);
        out[1] = frameRect.height() / (float) Math.max(1, frameHeight);
        out[2] = frameRect.left - originX - offsetPx;
        out[3] = frameRect.top - originY - offsetYPx;
    }

    /** {@link #aim(float[], Rect, int, int, int, int, float, float)} as the shader matrix the plain draw sets. */
    static void aim(@NonNull Matrix out, @NonNull Rect frameRect, int frameWidth, int frameHeight,
                    int originX, int originY, float offsetPx, float offsetYPx) {
        float[] aim = new float[4];
        aim(aim, frameRect, frameWidth, frameHeight, originX, originY, offsetPx, offsetYPx);
        matrixOf(out, aim);
    }

    /**
     * {@code aim} for a surface drawn at {@code scale} of its size ({@link GlassAnchor.Scaled}):
     * a screen px from its origin is {@code 1 / scale} of its own px, so the whole aim divides by
     * it. Nothing at a scale of 1 or none.
     */
    static void unscale(@NonNull float[] aim, float scale) {
        if (scale == 1f || !(scale > 0f)) return;
        for (int i = 0; i < 4; i++) aim[i] /= scale;
    }

    private static void matrixOf(@NonNull Matrix out, @NonNull float[] aim) {
        out.setScale(aim[0], aim[1]);
        out.postTranslate(aim[2], aim[3]);
    }

    @Override
    public void setAlpha(int alpha) {
        if (mAlpha == alpha) return;
        mAlpha = alpha;
        invalidateSelf();
    }

    @Override
    public int getAlpha() {
        return mAlpha;
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
        mPaint.setColorFilter(colorFilter);
        mPreviousPaint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
