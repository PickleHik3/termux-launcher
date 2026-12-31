package com.termux.app.chrome;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.PixelFormat;
import android.graphics.RecordingCanvas;
import android.graphics.Rect;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import java.util.ArrayList;

/**
 * The live route's picture: what the window draws beneath one glass surface, blurred, drawn by
 * that surface's backdrop view. {@link LiveBackdrop} hands one out per surface and re-records it.
 *
 * <p>Two nodes hold it. The <em>record</em> node is {@link LiveBackdrop#recordBelow}'s recording,
 * in the surface's own coordinates plus a margin of one blur radius on every side (so the blur
 * at the glass's edge has real pixels to reach). The <em>blur</em> node draws the record node at a
 * quarter of its size (half under a glass with no blur, {@link #scaleFor}) and carries
 * {@link RenderEffect#createBlurEffect} at a quarter of the radius (and the frost colour filter,
 * chained after it); it is the one GPU layer this picture costs. The
 * drawable draws the blur node back at full size, aimed so the recording's origin lands on the
 * surface's. Both nodes are referenced, not copied: when the record node is re-recorded or anything
 * it references redraws, the frame being drawn picks it up without anyone invalidating the
 * surface.</p>
 *
 * <p>Nodes are made on the first recording and dropped by {@link #release}, so a picture that is
 * handed out but never drawn holds no pixels.</p>
 */
public final class LivePicture implements GlassPicture {

    /** The blur layer's scale against the recording: a quarter on each side, a sixteenth of the pixels. */
    public static final int SCALE = 4;

    /**
     * The same under a glass that does not blur ({@link #scaleFor}). A pane with a screen effect is
     * a finished picture, and drawing one smaller reads two pixels by two for each it puts out: at
     * a half that is every pixel, at a quarter one in four, which left the pane's text as specks of
     * single colours. A blur hides them; clear glass showed them.
     */
    static final int CLEAR_SCALE = 2;

    @NonNull final View mSurface;
    @NonNull private final LiveDrawable mDrawable = new LiveDrawable(false);
    /**
     * A second holder's drawable ({@link #aimedDrawable}): the same blur node, aimed at another
     * view's place. A float's titlebar shows the float's one picture through it.
     */
    @NonNull private final LiveDrawable mAimed = new LiveDrawable(true);
    /** Where the second holder's origin stands against the surface's, in px; see {@link #aimAt}. */
    private int mAimedX;
    private int mAimedY;
    /** How far above the surface the recording reaches, in px; see {@link #setReachTop}. */
    private int mReachTopPx;
    private float mRadiusPx;
    private int mMarginPx;
    @Nullable private ColorFilter mFilter;
    /** The wall's dim the last recording was made under ({@link LiveStoredParity}). */
    private int mParityDim;
    /** {@link LiveStoredParity#matrix} for the dim above, or null; rebuilt only when it moves. */
    @Nullable private ColorFilter mParityFilter;

    @Nullable private RenderNode mRecord;
    @Nullable private RenderNode mBlur;
    private int mBlurWidth = -1;
    private int mBlurHeight = -1;
    /** The scale the blur node was last cut at ({@link #scaleFor}), and {@link #mShown} drew it at. */
    private int mBlurScale = SCALE;
    private int mShownScale = SCALE;

    /** What the last recording was made from; a pre-draw that finds the same skips re-recording. */
    @NonNull final ArrayList<View> mRecordedBeneath = new ArrayList<>();
    @NonNull final Matrix mRecordedMatrix = new Matrix();
    int mRecordedWidth = -1;
    int mRecordedHeight = -1;
    int mRecordedMargin = -1;
    int mRecordedReach = -1;
    /** The scene frame generation the recording drew (0: none); a new one re-records. */
    int mRecordedSceneGen;
    /** {@link com.termux.app.glass.BackdropRecording#generation} when the one picture was recorded; a new one re-records. */
    int mRecordedSkipsGen;
    /** {@link com.termux.app.glass.BackdropRecording#generation} when the local layer was recorded; a new one re-records it. */
    int mLocalSkipsGen;
    /** {@link com.termux.app.glass.BackdropRecording#standing} when the one picture was recorded; another re-records. */
    long mRecordedStanding;
    /** {@link com.termux.app.glass.BackdropRecording#standing} when the local layer was recorded; another re-records it. */
    long mLocalStanding;
    /** What it holds in the ground strip's place; null for the strip as drawn ({@link LiveBackdrop.WallGround#shownTo}). */
    @Nullable RenderNode mLocalStripShown;
    /** What it holds over the Workspaces' windows; null for nothing ({@link LiveBackdrop.WallGround#overWindows}). */
    @Nullable RenderNode mLocalOverWindows;
    /** {@link #setTintsWindows}. */
    private boolean mTintsWindows;
    /** Its place in the budget's order ({@link LiveBackdrop#RANK_CHROME}); set by the recorder. */
    int mRank = LiveBackdrop.RANK_CHROME;
    /** The parallax offset the one picture was recorded at. */
    float mRecordedParallax;

    // ---- Backdrop layers ({@link BackdropLayers}) ------------------------------------------
    /**
     * While the wall moves: the layers composited in one draw, bottom first: {@link #mGround},
     * {@link #mPagesAt} and the blur node, which then holds only the local layer. Drawn by both
     * holders in the blur node's place while {@link #mLayered}.
     */
    @Nullable private RenderNode mShown;
    /** The ground in the root's coordinates, aimed at the surface by its animation matrix. */
    @Nullable private RenderNode mGround;
    /** Over a live scene: the scene's frame over {@link #mSceneRegion}, blurred as the blur node is. */
    @Nullable private RenderNode mSceneGround;
    /** The blur the scene frame under {@link #mSceneGround} carries ({@link com.termux.app.chrome.scene.LiveSceneFrame.Frame#sigmaPx}). */
    private float mSceneSigmaPx;
    /** Draws the page node at full scale, aimed by its animation matrix. */
    @Nullable private RenderNode mPagesAt;
    /** The holders draw {@link #mShown}. */
    private boolean mLayered;
    /** {@link #mShown} draws a pages layer. */
    private boolean mShownPages;
    /** The record node holds the local layer only, not the one picture. */
    boolean mRecordHoldsLocal;
    /** The local layer holds the window's ground and the wallpaper ({@link LiveBackdrop}). */
    boolean mLocalHoldsGround;
    /** A live scene frame was out when the local layer was recorded ({@link BackdropLayers#localStale}). */
    boolean mLocalSceneLive;
    /** The scene frame out when the local layer was planned; a layer holding the ground shows that one. */
    int mLocalSceneGen;
    /**
     * The nodes the local layer drew the sliding stack through ({@link LiveBackdrop}), reused in
     * order on each recording; the first {@link #mStackNodesUsed} are the last one's. The record
     * node draws them, so their content goes with its.
     */
    @NonNull private final ArrayList<RenderNode> mStackNodes = new ArrayList<>();
    int mStackNodesUsed;

    @RequiresApi(Build.VERSION_CODES.Q)
    @NonNull
    RenderNode nextStackNode() {
        if (mStackNodesUsed == mStackNodes.size()) {
            mStackNodes.add(new RenderNode("LiveBackdrop.stack"));
        }
        return mStackNodes.get(mStackNodesUsed++);
    }

    /** The views the local layer was recorded from, and where the surface stood then. */
    @NonNull final ArrayList<View> mRecordedLocal = new ArrayList<>();
    @NonNull final Matrix mLocalMatrix = new Matrix();
    /**
     * For a surface on a page: its place over the views of that page in the local layer, in the
     * outermost one's parent, when it was recorded. Identity with none of them beneath it.
     */
    @NonNull final Matrix mLocalOnPage = new Matrix();
    /** What {@link #mGround} draws now: the frame, its rect in the root, the scene's publish. */
    @Nullable private Bitmap mGroundFrame;
    @NonNull private final Rect mGroundRect = new Rect();
    @NonNull final Rect mSceneRegion = new Rect();
    private int mGroundGen = -1;
    @Nullable private ColorFilter mGroundFilter;
    /** The tint the ground was recorded with ({@link #groundStored}). */
    private int mGroundTint;
    @NonNull private final android.graphics.Paint mGroundPaint =
        new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);
    /** The page layer's aim now, in px; pages that have not moved leave the one picture up. */
    float mPageAimPx;

    // ---- The page layer ({@link BackdropLayers}) -------------------------------------
    /**
     * The wall's pages on their own, at a quarter scale, drawn by the record node in the wall's
     * place: a layer over the pages as they are ({@code REFERENCE}), or a node drawing
     * {@link #mFrozen} ({@code FROZEN}). Empty in {@code LIVE}.
     */
    @Nullable private RenderNode mPage;
    /** The pages pictured as the swipe started; held only while the wall moves. */
    @Nullable private Bitmap mFrozen;
    @Nullable private Bitmap mRetiredFrozen;
    /** The capture of {@link #mFrozen} under way ({@link PageLayerCapture}); Android 10+. */
    @Nullable private Object mCapture;
    /** The node a capture renders; kept between swipes so a swipe allocates no node. */
    @Nullable private RenderNode mCaptureRoot;
    /** What the record node was last recorded as: one layer, or around the page layer. */
    @NonNull BackdropLayers.Mode mRecordedMode = BackdropLayers.Mode.LIVE;
    /** What the page layer holds now. */
    @NonNull BackdropLayers.Mode mPageMode = BackdropLayers.Mode.LIVE;
    /** The pages the page layer was recorded from, and their poses then. */
    @NonNull final ArrayList<View> mRecordedPages = new ArrayList<>();
    @NonNull float[] mRecordedPoses = new float[BackdropLayers.POSE_STRIDE * 4];
    int mRecordedPoseCount = -1;
    /**
     * The poses the held picture was captured at: what its reach ({@link #mPageReach}) and its
     * pages' membership were laid out for. {@link #mRecordedPoses} is where it is drawn now, which
     * turning pages move away from these.
     */
    @NonNull float[] mCapturePoses = new float[BackdropLayers.POSE_STRIDE * 4];
    int mCapturePoseCount = -1;
    /**
     * Captures this swipe has started for a real change of the pages
     * ({@link LiveBackdrop#MAX_CAPTURES_PER_SWIPE}); turning pages start none.
     */
    int mSwipeCaptures;
    /** When the pages layer is taken again at rest ({@link PageLayerRefresh}). */
    @NonNull final PageLayerRefresh mRefresh = new PageLayerRefresh();
    /**
     * A refresh capture under way behind a held layer: what it was taken from, kept apart so the
     * held layer keeps its own poses, reach and rect until the new picture lands
     * ({@link #collectCapture}).
     */
    boolean mStaged;
    @NonNull private final ArrayList<View> mStagedPages = new ArrayList<>();
    @NonNull private float[] mStagedPoses = new float[BackdropLayers.POSE_STRIDE * 4];
    private int mStagedPoseCount = -1;
    @NonNull private final android.graphics.RectF mStagedReach = new android.graphics.RectF();
    @NonNull private final Rect mPendingRect = new Rect();
    /** Where the page layer stands in the wall's coordinates, and what it was recorded to hold. */
    @NonNull final Rect mPageRect = new Rect();
    @NonNull final android.graphics.RectF mPageReach = new android.graphics.RectF();
    /** What the recorder's walks found for this picture, kept while the wall moves. */
    @NonNull final LiveBackdrop.MotionPlan mMotionPlan = new LiveBackdrop.MotionPlan();
    /** Recycles {@link #mRetiredFrozen} a frame after the record node stopped drawing it. */
    @NonNull private final Runnable mRecycleFrozen = this::recycleRetiredFrozen;
    /** Set once {@link #release} has dropped the nodes: the picture draws nothing ever again. */
    private boolean mReleased;
    /**
     * Whether the nodes hold a whole picture: a recording, and the blur node drawing it. Set by
     * the recorder's first recording ({@link #recorded}), cleared when the nodes are emptied.
     */
    private boolean mReady;
    /** The nodes {@link #release} let go, emptied a frame later by {@link #mDiscardRetired}. */
    @Nullable private RenderNode mRetiredRecord;
    @Nullable private RenderNode mRetiredBlur;
    @Nullable private RenderNode mRetiredPage;
    /**
     * Empties the released nodes once the holder has drawn its stored frame in their place: the
     * frame the holder last recorded may still draw them, so they keep their pictures until the
     * next frame.
     */
    @NonNull private final Runnable mDiscardRetired = this::discardRetired;

    /**
     * Whether it shows the Workspaces' tint whole, over the windows too: a raised glass, which darkens evenly over a
     * window as it does on the stored frame ({@link WorkspaceGround}). What stands beside the windows does not.
     */
    public void setTintsWindows(boolean on) {
        if (on == mTintsWindows) return;
        mTintsWindows = on;
        mSurface.invalidate();
    }

    boolean tintsWindows() {
        return mTintsWindows;
    }

    LivePicture(@NonNull View surface, float blurRadiusPx) {
        mSurface = surface;
        mSceneRedraw = surface::invalidate;
        setBlurRadiusPx(blurRadiusPx);
    }

    /** Redraws the surface when the scene publishes, so the recorder takes the new frame. */
    @NonNull private final com.termux.app.chrome.scene.LiveSceneFrame.Surface mSceneRedraw;

    /**
     * Main thread, from the recorder's plan: this picture stands on the scene's frame, so its
     * surface is redrawn at the next publish. The recorder records only inside a frame something
     * else draws, and a surface no other view redraws (the Dock alone on Home) would otherwise
     * keep the frame it had. Asked again by every plan, as a pane's Live slab asks in its draw.
     */
    void followScene() {
        com.termux.app.chrome.scene.LiveSceneFrame.noteDrawn(mSceneRedraw,
            Math.round(mRadiusPx / mSurface.getResources().getDisplayMetrics().density));
    }

    /**
     * Whether this picture can be shown now: recorded and blurred at least once since it was
     * made or last emptied, and not released. A holder draws its stored frame until it is, and
     * the drawable invalidates its holder the moment it becomes so ({@link #recorded}).
     */
    public boolean ready() {
        return mReady && !mReleased;
    }

    /**
     * The recorder has just recorded this picture whole (inside a pre-draw, before the frame is
     * drawn). The first time since it was empty, the holder is invalidated so this same frame
     * swaps its stored frame for the picture.
     */
    void recorded() {
        if (mReady || mReleased) return;
        mReady = true;
        mDrawable.invalidateSelf();
        mAimed.invalidateSelf();
    }

    /**
     * Records {@code px} more of what is beneath, above the surface's top, so a second holder
     * standing there ({@link #aimAt}) has real pixels. Zero when there is none. Re-records on a
     * change only.
     */
    public void setReachTop(int px) {
        int reach = Math.max(0, px);
        if (reach == mReachTopPx) return;
        mReachTopPx = reach;
        forgetRecording();
    }

    int reachTopPx() {
        return mSurface instanceof Reach ? Math.max(mReachTopPx, ((Reach) mSurface).liveReachTopPx()) : mReachTopPx;
    }

    /** {@link #reachTopPx} as the picture drawn now was recorded. */
    private int drawnReachTopPx() {
        return mRecordedReach >= 0 ? mRecordedReach : reachTopPx();
    }

    /**
     * The second holder's origin against the surface's, in px: negative above or left of it. Its
     * drawable draws the same picture where that holder stands, without recording again.
     */
    public void aimAt(int originX, int originY) {
        if (originX == mAimedX && originY == mAimedY) return;
        mAimedX = originX;
        mAimedY = originY;
        mAimed.invalidateSelf();
    }

    /** The drawable for a second holder: the one picture, aimed by {@link #aimAt}. */
    @NonNull
    public Drawable aimedDrawable() {
        return mAimed;
    }

    @NonNull
    @Override
    public Drawable drawable() {
        return mDrawable;
    }

    /**
     * The wall's dim the recording carries, which the stored frame does not
     * ({@link LiveStoredParity}), to be taken back out; the recorder reads it from what it
     * records. The glass's colour is the program's, not this picture's (#321). Rebuilds the
     * effect only on a change.
     */
    void setRecordedDim(int dimColor) {
        if (dimColor == mParityDim) return;
        mParityDim = dimColor;
        rebuildParity();
    }

    private void rebuildParity() {
        float[] matrix = LiveStoredParity.matrix(mParityDim);
        mParityFilter = matrix == null ? null : new android.graphics.ColorMatrixColorFilter(matrix);
        if (mBlur != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) applyEffect();
    }

    /** The parity filter this picture's effect carries now, or null; for tests. */
    @Nullable ColorFilter parityFilter() {
        return mParityFilter;
    }

    /** The blur radius at full scale, in px; the next recording follows it. */
    public void setBlurRadiusPx(float radiusPx) {
        float radius = Math.max(0f, radiusPx);
        if (radius == mRadiusPx && mMarginPx > 0) return;
        mRadiusPx = radius;
        // Whole px of the finest layer, so an unblurred picture is not shifted by half of one.
        mMarginPx = Math.max(CLEAR_SCALE, (int) Math.ceil(radius));
        forgetRecording();
        if (mBlur != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) applyEffect();
    }

    /**
     * Whether the recorder has let this picture go (Live off, the surface detached, memory short):
     * it draws nothing any more, and its holder goes back to the stored frame until it is handed a
     * new one.
     */
    public boolean released() {
        return mReleased;
    }

    /** The surface this picture shows what is beneath. */
    @NonNull
    public View surface() {
        return mSurface;
    }

    /**
     * How far the recording reaches past the surface on each side, px: what the picture holds there.
     * One blur radius, and as far again as the surface asks to be drawn past its bounds ({@link
     * Reach}: a window growing under a gap drag shows real pixels in the room it grows into).
     */
    public int marginPx() {
        return mMarginPx + (mSurface instanceof Reach ? Math.max(0, ((Reach) mSurface).liveReachPx()) : 0);
    }

    /**
     * A surface that is drawn past its own bounds for a while (a window frame grown by a gap drag,
     * by translation and outline alone): how far, px, so its picture records that much more of
     * what is beneath on every side. A change records the picture again, so it is set once as the
     * drag begins and back to 0 as it ends, never per move.
     */
    public interface Reach {
        int liveReachPx();

        /**
         * How much more of what is beneath to record below the surface's bottom only, px: a glass
         * laid past its bottom edge (the Docked Dock's card running on to the screen's edge).
         */
        default int liveReachBottomPx() {
            return 0;
        }

        /** The same above its top: a glass whose edge bends in what is beneath the bar it joins there. */
        default int liveReachTopPx() {
            return 0;
        }
    }

    /** {@link Reach#liveReachBottomPx} of the surface, 0 for one without a reach. */
    int reachBottomPx() {
        return mSurface instanceof Reach ? Math.max(0, ((Reach) mSurface).liveReachBottomPx()) : 0;
    }

    /** The height the picture is recorded for: the surface's, and its reach below it. */
    int recordedSurfaceHeightPx() {
        return mSurface.getHeight() + reachBottomPx();
    }

    /** The margin the picture drawn now was recorded at: a reach that just changed waits for its recording. */
    private int drawnMarginPx() {
        return mRecordedMargin >= 0 ? mRecordedMargin : marginPx();
    }

    /**
     * How far a frozen page's slot reaches past the page, in px: the blur's reach at the layer's
     * scale, so the page's edge fades into the slot's clear border as it does in one picture.
     */
    int slotGutterPx() {
        float r = renderEffectRadius(mRadiusPx) / SCALE;
        return ((int) Math.ceil(3f * Math.max(0f, r)) + 1) * SCALE;
    }

    /** The node a recording goes into, sized to {@code width} x {@code height}, made on first use. */
    @RequiresApi(Build.VERSION_CODES.S)
    @NonNull
    RenderNode recordNode(int width, int height) {
        if (mRecord == null) mRecord = new RenderNode("LiveBackdrop.record");
        mRecord.setPosition(0, 0, width, height);
        RenderNode record = mRecord;
        ensureBlurNode(width, height);
        return record;
    }

    /**
     * The blur layer's scale for a {@code width} x {@code height} recording under a glass of
     * {@code blurRadiusPx}: {@link #CLEAR_SCALE} where nothing is blurred and that layer still fits
     * the picture's share of the budget ({@link LiveBackdrop#MAX_LAYER_BYTES}) beside a quarter-scale
     * layer across the window (a scene ground, a page layer), else {@link #SCALE}. Pure.
     */
    static int scaleFor(float blurRadiusPx, int width, int height, int windowWidth) {
        if (renderEffectRadius(blurRadiusPx) > 0f) return SCALE;
        long bytes = LiveBackdrop.layerBytes(width, height, CLEAR_SCALE)
            + LiveBackdrop.layerBytes(Math.max(width, windowWidth), height, SCALE);
        return bytes <= LiveBackdrop.MAX_LAYER_BYTES ? CLEAR_SCALE : SCALE;
    }

    private int scaleFor(int width, int height) {
        return scaleFor(mRadiusPx, width, height, mSurface.getRootView().getWidth());
    }

    /** Bytes the blur layer takes for a {@code width} x {@code height} recording, at its scale. */
    long blurLayerBytes(int width, int height) {
        return LiveBackdrop.layerBytes(width, height, scaleFor(width, height));
    }

    /** Re-cuts the blur node when the recording changes size or scale; else it stands as is. */
    @RequiresApi(Build.VERSION_CODES.S)
    private void ensureBlurNode(int width, int height) {
        int scale = scaleFor(width, height);
        if (scale != mBlurScale) {
            mBlurScale = scale;
            mBlurWidth = -1;
            // The holders drew the node back at the old scale: they draw again in this frame.
            mDrawable.invalidateSelf();
            mAimed.invalidateSelf();
        }
        int w = scaled(width, scale);
        int h = scaled(height, scale);
        boolean made = mBlur == null;
        if (made) mBlur = new RenderNode("LiveBackdrop.blur");
        if (!made && w == mBlurWidth && h == mBlurHeight && mBlur.hasDisplayList()) return;
        mBlurWidth = w;
        mBlurHeight = h;
        mBlur.setPosition(0, 0, w, h);
        if (made) applyEffect();
        RecordingCanvas canvas = mBlur.beginRecording(w, h);
        try {
            canvas.scale(1f / scale, 1f / scale);
            canvas.drawRenderNode(mRecord);
        } finally {
            mBlur.endRecording();
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private void applyEffect() {
        if (mBlur == null) return;
        RenderEffect effect = layerEffect();
        mBlur.setRenderEffect(effect);
        if (mSceneGround != null) mSceneGround.setRenderEffect(sceneEffect());
        // A change of radius, tint or frost reaches the frozen pages layer at once.
        if (mPage != null) mPage.setRenderEffect(effect);
    }

    /** The blur node's effect: the blur, then the stored frame's colours, then the frost. */
    @RequiresApi(Build.VERSION_CODES.S)
    @Nullable
    private RenderEffect layerEffect() {
        return effectAt(renderEffectRadius(mRadiusPx) / SCALE);
    }

    /** The scene ground's effect: {@link #layerEffect}'s, blurring only what the frame lacks. */
    @RequiresApi(Build.VERSION_CODES.S)
    @Nullable
    private RenderEffect sceneEffect() {
        return effectAt(sceneTopUpRadius(mRadiusPx, mSceneSigmaPx));
    }

    @RequiresApi(Build.VERSION_CODES.S)
    @Nullable
    private RenderEffect effectAt(float r) {
        RenderEffect effect = r > 0f
            ? RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP) : null;
        // The stored frame's colours (the wall's dim out), then the frost.
        if (mParityFilter != null) {
            RenderEffect parity = RenderEffect.createColorFilterEffect(mParityFilter);
            effect = effect == null ? parity : RenderEffect.createChainEffect(parity, effect);
        }
        if (mFilter != null) {
            RenderEffect tint = RenderEffect.createColorFilterEffect(mFilter);
            effect = effect == null ? tint : RenderEffect.createChainEffect(tint, effect);
        }
        return effect;
    }

    /**
     * The {@code RenderEffect} blur radius, at full scale, that blurs as much as the stored frame
     * does at {@code storedRadiusPx}, so switching Live on keeps the glass's strength. The stored
     * frame blurs with RenderScript's intrinsic (sigma = 0.4 r + 0.6 at its downsample factor f,
     * {@code FrameBake}), so 0.4 r + 0.6 f full-scale; Skia reads a RenderEffect radius
     * as sigma = 0.57735 r + 0.5, here on a 1/{@link #SCALE} node, so 0.57735 R + 0.5 SCALE.
     * Pure.
     */
    static float renderEffectRadius(float storedRadiusPx) {
        if (storedRadiusPx <= 0f) return 0f;
        return Math.max(0f, (storedSigmaPx(storedRadiusPx) - SKIA_SIGMA_BASE * SCALE) / SKIA_SIGMA_SLOPE);
    }

    /**
     * The Gaussian sigma, in screen pixels, the stored frame blurs with at {@code storedRadiusPx}:
     * RenderScript's 0.4 r + 0.6 at its downsample factor f, so 0.4 r + 0.6 f full-scale. The one
     * measure of a Look's blur the scene's frame is calibrated against too. Pure.
     */
    public static float storedSigmaPx(float storedRadiusPx) {
        if (storedRadiusPx <= 0f) return 0f;
        float f = WallpaperBlurSizing.downsampleFactor(storedRadiusPx);
        return STORED_SIGMA_SLOPE * storedRadiusPx + STORED_SIGMA_BASE * f;
    }

    /**
     * The blur radius on the quarter-scale scene ground that brings a frame already blurred at
     * {@code frameSigmaPx} (screen pixels) to the glass's own blur at {@code storedRadiusPx}:
     * Gaussians add as variances, so only sqrt(own^2 - frame^2) is left; none when the frame
     * already holds as much. Blurring the frame by the whole radius again made a Look over a moving
     * wallpaper twice as soft as over a photo. Pure.
     */
    static float sceneTopUpRadius(float storedRadiusPx, float frameSigmaPx) {
        float own = storedSigmaPx(storedRadiusPx);
        float left = own * own - frameSigmaPx * frameSigmaPx;
        if (own <= 0f || left <= 0f) return 0f;
        float sigma = (float) Math.sqrt(left);
        return Math.max(0f, (sigma / SCALE - SKIA_SIGMA_BASE) / SKIA_SIGMA_SLOPE);
    }

    /**
     * The blur radius on the quarter-scale node that blurs as much as a panel's old
     * {@code RealtimeBlurView} at {@code panelRadiusPx}, so a panel keeps its strength. On Android
     * 12+ that view drew the window at a quarter scale, scaled it back up and ran a full-scale
     * {@link RenderEffect} at the radius itself (sigma = 0.57735 R + 0.5); here the effect runs on a
     * 1/{@link #SCALE} node, where sigma counts {@link #SCALE} times: 0.57735 r + 0.5 = sigma /
     * SCALE. Both sides downsample and upscale the same way, so only the blur is matched. Pure.
     */
    static float panelQuarterRadius(float panelRadiusPx) {
        if (panelRadiusPx <= 0f) return 0f;
        float sigma = SKIA_SIGMA_SLOPE * panelRadiusPx + SKIA_SIGMA_BASE;
        return Math.max(0f, (sigma / SCALE - SKIA_SIGMA_BASE) / SKIA_SIGMA_SLOPE);
    }

    /**
     * The RenderScript radius that blurs a software Snapshot (below Android 12) as much as the GPU
     * Snapshot blurs a panel at {@code panelRadiusPx}, on a bitmap at 1/{@code scale}. The GPU path
     * comes to sigma = 0.57735 R + 0.5 at full scale ({@link #panelQuarterRadius}), so sigma /
     * {@code scale} on the bitmap; RenderScript's intrinsic reads a radius as sigma = 0.4 r + 0.6,
     * as {@link #renderEffectRadius} calibrates against the stored frame. 0 for no blur. Pure.
     */
    static float softwareScriptRadius(float panelRadiusPx, int scale) {
        if (panelRadiusPx <= 0f) return 0f;
        float sigma = (SKIA_SIGMA_SLOPE * panelRadiusPx + SKIA_SIGMA_BASE) / Math.max(1, scale);
        return Math.max(0f, (sigma - STORED_SIGMA_BASE) / STORED_SIGMA_SLOPE);
    }

    /**
     * A software Snapshot's downsample for a {@code width} x {@code height} recording: a quarter,
     * as the GPU Snapshot, or coarser when RenderScript's {@link #STORED_SCRIPT_CAP_PX} cannot
     * reach the radius there, or the bitmap would pass {@link #SOFTWARE_SNAPSHOT_MAX_BITMAP_BYTES}.
     * Pure.
     */
    static int softwareScale(float panelRadiusPx, int width, int height) {
        int scale = SCALE;
        while (scale < MAX_SOFTWARE_SCALE
            && (softwareScriptRadius(panelRadiusPx, scale) > STORED_SCRIPT_CAP_PX
                || softwareBitmapBytes(width, height, scale) > SOFTWARE_SNAPSHOT_MAX_BITMAP_BYTES)) {
            scale++;
        }
        return scale;
    }

    /** Bytes of a software Snapshot's ARGB bitmap over a {@code width} x {@code height} recording at 1/{@code scale}. */
    static long softwareBitmapBytes(int width, int height, int scale) {
        long w = Math.max(1, (width + scale - 1) / scale);
        long h = Math.max(1, (height + scale - 1) / scale);
        return w * h * 4L;
    }

    /** One software Snapshot's bitmap at most: a budget screen at a quarter, as one live layer. */
    static final long SOFTWARE_SNAPSHOT_MAX_BITMAP_BYTES = LiveBackdrop.MAX_LAYER_BYTES;

    /** A bound on {@link #softwareScale}'s search; nothing real comes near it. */
    static final int MAX_SOFTWARE_SCALE = 64;

    /** RenderScript's intrinsic blur: sigma = 0.4 r + 0.6, radius capped at 25 px. */
    static final float STORED_SIGMA_SLOPE = 0.4f;
    static final float STORED_SIGMA_BASE = 0.6f;
    static final float STORED_SCRIPT_CAP_PX = 25f;
    /** Skia's radius to sigma: 0.57735 r + 0.5. */
    static final float SKIA_SIGMA_SLOPE = 0.57735f;
    static final float SKIA_SIGMA_BASE = 0.5f;

    /** Lets the next pre-draw re-record whatever it finds. */
    void forgetRecording() {
        mRecordedBeneath.clear();
        mRecordedWidth = -1;
        mRecordedHeight = -1;
        mRecordedMargin = -1;
        mRecordedReach = -1;
        mRecordedPoseCount = -1;
    }

    // ---- The page layer --------------------------------------------------------------------

    /**
     * The page layer's node over {@code rect} (wall coordinates, full scale), sized to its quarter
     * and cut to a layer of its own when {@code layered}; made on first use. Its aim goes back to
     * none.
     */
    @RequiresApi(Build.VERSION_CODES.S)
    @NonNull
    RenderNode pageNode(@NonNull Rect rect, boolean layered) {
        if (mPage == null) {
            mPage = new RenderNode("LiveBackdrop.page");
            // The glass effect runs on the frozen pictures drawn here, every frame, as it runs
            // on the blur node: only the pages' content is a still.
            mPage.setRenderEffect(layerEffect());
        }
        mPage.setPosition(0, 0, quarter(rect.width()), quarter(rect.height()));
        mPage.setUseCompositingLayer(layered, null);
        mPage.setTranslationX(0f);
        mPageRect.set(rect);
        return mPage;
    }

    // ---- The frozen pages layer's slots ------------------------------------------------------

    /** The most pictures a frozen pages layer holds: the pages, then the wall's decor. */
    static final int MAX_SLOTS = 8;
    /** {@link Slots#page} for the slot that holds the wall's decor, drawn at full opacity. */
    static final int SLOT_DECOR = -1;

    /**
     * What a frozen pages layer's atlas holds: one slot per page (the page's own bounds and a
     * blur gutter around them, untransformed) and the wall's decor, side by side. The slots a
     * capture lays out ({@link #mLaid}) are kept apart from the ones the held picture draws
     * ({@link #mHeld}) so the held layer follows the pages while a refresh is in flight; they
     * swap when it lands.
     */
    private static final class Slots {
        /** A page slot's bounds in the page's own coordinates; the decor's, in the wall's. */
        final Rect[] rect = new Rect[MAX_SLOTS];
        /** The page a slot pictures (its index among the pages), or {@link #SLOT_DECOR}. */
        final int[] page = new int[MAX_SLOTS];
        /** The blur gutter around a page's bounds in its slot, in px; 0 for the decor. */
        final int[] gutter = new int[MAX_SLOTS];
        /** Where a slot starts in the captured picture, in its quarter px. */
        final int[] atlasX = new int[MAX_SLOTS];
        /** The alpha a slot is composited at now ({@link BackdropLayers#pageAlpha}). */
        final float[] alpha = new float[MAX_SLOTS];
        int count;
        int atlasWidth;
        int atlasHeight;

        void clear() {
            count = 0;
            atlasWidth = 0;
            atlasHeight = 0;
        }
    }

    @NonNull private Slots mLaid = new Slots();
    @NonNull private Slots mHeld = new Slots();
    /** Each slot's own node, blurred on its own, so a page's edge fades as it does today. */
    @Nullable private RenderNode[] mSlotNodes;
    @NonNull private final android.graphics.Paint mSlotPaint =
        new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);
    @NonNull private final Rect mSlotSrc = new Rect();
    @NonNull private final android.graphics.RectF mSlotDst = new android.graphics.RectF();
    /** A page's matrix, set from its pose each time the slots are drawn. */
    @NonNull private final Matrix mSlotMatrix = new Matrix();
    @NonNull private final float[] mSlotValues = new float[9];

    /** Forgets the slots being laid out, before a new capture lays them out again. */
    void clearSlots() {
        mLaid.clear();
    }

    /**
     * Adds the slot of page {@code page} (its index among the pages), {@code width} x
     * {@code height} px, composited at {@code alpha}: its node to record the page into,
     * untransformed, from the gutter's inset ({@link BackdropLayers#slotBounds}); positioned and
     * blurred. Null when there is no room.
     */
    @RequiresApi(Build.VERSION_CODES.S)
    @Nullable
    RenderNode addPageSlot(int page, int width, int height, float alpha) {
        if (mLaid.count >= MAX_SLOTS || width <= 0 || height <= 0) return null;
        int gutter = slotGutterPx();
        int i = mLaid.count;
        if (mLaid.rect[i] == null) mLaid.rect[i] = new Rect();
        mLaid.rect[i].set(0, 0, width, height);
        mLaid.gutter[i] = gutter;
        int scale = GlassPagePool.current().scale;
        return placeSlot(i, page, scaled(width + 2 * gutter, scale),
            scaled(height + 2 * gutter, scale), alpha);
    }

    /**
     * Adds the slot that holds the wall's decor over {@code rect} (wall coordinates, full scale),
     * at full opacity; its node to record into. Null when there is no room or the rect is empty.
     */
    @RequiresApi(Build.VERSION_CODES.S)
    @Nullable
    RenderNode addDecorSlot(@NonNull Rect rect) {
        if (mLaid.count >= MAX_SLOTS || rect.isEmpty()) return null;
        int i = mLaid.count;
        if (mLaid.rect[i] == null) mLaid.rect[i] = new Rect();
        mLaid.rect[i].set(rect);
        mLaid.gutter[i] = 0;
        int scale = GlassPagePool.current().scale;
        return placeSlot(i, SLOT_DECOR, scaled(rect.width(), scale), scaled(rect.height(), scale),
            1f);
    }

    @RequiresApi(Build.VERSION_CODES.S)
    @NonNull
    private RenderNode placeSlot(int i, int page, int w, int h, float alpha) {
        if (mSlotNodes == null) mSlotNodes = new RenderNode[MAX_SLOTS];
        mLaid.count = i + 1;
        mLaid.page[i] = page;
        mLaid.alpha[i] = alpha;
        mLaid.atlasX[i] = mLaid.atlasWidth;
        mLaid.atlasWidth += w;
        mLaid.atlasHeight = Math.max(mLaid.atlasHeight, h);
        RenderNode node = mSlotNodes[i];
        if (node == null) {
            node = new RenderNode("LiveBackdrop.pageSlot");
            mSlotNodes[i] = node;
        }
        node.setPosition(mLaid.atlasX[i], 0, mLaid.atlasX[i] + w, h);
        // A slot is captured as it is, with no effect: the blur, colours and frost run on the page
        // node each frame ({@link #pageNode}), so a change reaches the frozen layer at once.
        return node;
    }

    /**
     * Starts a capture of the slots laid out since {@link #clearSlots}, the page layer standing
     * over {@code rect}: the swipe's frozen page layer, collected by {@link #collectCapture}.
     * False when it could not start.
     */
    @RequiresApi(Build.VERSION_CODES.S)
    boolean startCapture(@NonNull Rect rect) {
        if (mLaid.count == 0 || mSlotNodes == null) return false;
        if (mCaptureRoot == null) mCaptureRoot = new RenderNode("LiveBackdrop.pageCapture");
        int w = Math.max(1, mLaid.atlasWidth);
        int h = Math.max(1, mLaid.atlasHeight);
        mCaptureRoot.setPosition(0, 0, w, h);
        RecordingCanvas canvas = mCaptureRoot.beginRecording(w, h);
        try {
            for (int i = 0; i < mLaid.count; i++) canvas.drawRenderNode(mSlotNodes[i]);
        } finally {
            mCaptureRoot.endRecording();
        }
        PageLayerCapture capture = mCapture instanceof PageLayerCapture
            ? (PageLayerCapture) mCapture : new PageLayerCapture();
        mCapture = capture;
        mPendingRect.set(rect);
        return capture.start(mCaptureRoot, w, h);
    }

    /** {@code px} at the page layer's quarter scale, rounded up, at least 1. */
    static int quarter(int px) {
        return scaled(px, SCALE);
    }

    /** {@code px} at 1/{@code scale}, rounded up, at least 1. */
    static int scaled(int px, int scale) {
        return Math.max(1, (px + scale - 1) / scale);
    }

    /**
     * The alphas the frozen slots are composited at, from the pages' poses now
     * ({@link BackdropLayers#pageAlpha}); the page node is recorded again only when one moved,
     * a handful of bitmap draws, never a capture or a blur.
     */
    @RequiresApi(Build.VERSION_CODES.S)
    void alphaPages(@NonNull float[] poses, int poseCount) {
        if (updateAlphas(poses, poseCount) && mFrozen != null && !mFrozen.isRecycled()) {
            recordFrozen(mFrozen);
        }
    }

    /** Sets the held slots' alphas from {@code poses}; whether any moved. */
    private boolean updateAlphas(@NonNull float[] poses, int poseCount) {
        Slots held = mHeld;
        boolean moved = false;
        for (int i = 0; i < held.count; i++) {
            int page = held.page[i];
            if (page == SLOT_DECOR || page >= poseCount) continue;
            float alpha = BackdropLayers.pageAlpha(poses, page);
            if (alpha != held.alpha[i]) {
                held.alpha[i] = alpha;
                moved = true;
            }
        }
        return moved;
    }

    /**
     * The pages turn: draws the held slots again at the matrices in {@code poses}, and takes
     * these poses as the ones the layer is drawn at, so a slide after it is moved from here.
     * Re-records the page node, a handful of bitmap draws; captures nothing and keeps the layer.
     */
    @RequiresApi(Build.VERSION_CODES.S)
    void redrawPages(@NonNull float[] poses, int poseCount) {
        Bitmap atlas = mFrozen;
        if (atlas == null || atlas.isRecycled() || poseCount != mRecordedPoseCount) return;
        System.arraycopy(poses, 0, mRecordedPoses, 0, poseCount * BackdropLayers.POSE_STRIDE);
        mPageAimPx = 0f;
        updateAlphas(poses, poseCount);
        recordFrozen(atlas);
    }

    /**
     * The page node over the frozen picture: each page's slot at its matrix (the pose it was
     * last drawn at, {@link #mRecordedPoses}, moved by the page node's own translation for a
     * slide), the decor where it stands, each at its alpha.
     */
    @RequiresApi(Build.VERSION_CODES.S)
    private void recordFrozen(@NonNull Bitmap atlas) {
        Slots held = mHeld;
        // The atlas is held at 1/scale of the pages' size, the page node at a quarter.
        int scale = GlassPagePool.current().scale;
        float toNode = scale / (float) SCALE;
        RenderNode page = pageNode(mPageRect, false);
        page.setTranslationX(mPageAimPx / SCALE);
        RecordingCanvas canvas = page.beginRecording(quarter(mPageRect.width()),
            quarter(mPageRect.height()));
        try {
            for (int i = 0; i < held.count; i++) {
                if (held.alpha[i] <= 0f) continue;
                Rect slot = held.rect[i];
                int gutter = held.gutter[i];
                int w = scaled(slot.width() + 2 * gutter, scale);
                int h = scaled(slot.height() + 2 * gutter, scale);
                mSlotSrc.set(held.atlasX[i], 0, held.atlasX[i] + w, h);
                mSlotPaint.setAlpha(Math.round(held.alpha[i] * 255f));
                if (held.page[i] == SLOT_DECOR) {
                    float left = (slot.left - mPageRect.left) / (float) SCALE;
                    float top = (slot.top - mPageRect.top) / (float) SCALE;
                    mSlotDst.set(left, top, left + w * toNode, top + h * toNode);
                    canvas.drawBitmap(atlas, mSlotSrc, mSlotDst, mSlotPaint);
                    continue;
                }
                if (held.page[i] >= mRecordedPoseCount) continue;
                System.arraycopy(mRecordedPoses, held.page[i] * BackdropLayers.POSE_STRIDE,
                    mSlotValues, 0, 9);
                mSlotMatrix.setValues(mSlotValues);
                // Atlas px to the page node's: x scale to the page's px, off the gutter, through
                // the page's matrix to the wall, off the layer's origin, and a quarter.
                int save = canvas.save();
                canvas.scale(1f / SCALE, 1f / SCALE);
                canvas.translate(-mPageRect.left, -mPageRect.top);
                canvas.concat(mSlotMatrix);
                canvas.translate(-gutter, -gutter);
                canvas.scale(scale, scale);
                mSlotDst.set(0f, 0f, w, h);
                canvas.drawBitmap(atlas, mSlotSrc, mSlotDst, mSlotPaint);
                canvas.restoreToCount(save);
            }
        } finally {
            page.endRecording();
        }
    }

    /** Whether a capture of the page layer is under way. */
    boolean capturing() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && mCapture instanceof PageLayerCapture
            && ((PageLayerCapture) mCapture).pending();
    }

    /**
     * The capture under way, once it has landed: the page layer then draws it, frozen. False while
     * it is still rendering or when it failed ({@link #capturing} tells which).
     */
    @RequiresApi(Build.VERSION_CODES.S)
    boolean collectCapture() {
        if (!(mCapture instanceof PageLayerCapture)) return false;
        Bitmap bitmap = ((PageLayerCapture) mCapture).poll();
        if (bitmap == null) return false;
        retireFrozen();
        mFrozen = bitmap;
        mPageAimPx = 0f;
        mPageRect.set(mPendingRect);
        // The slots the capture laid out are the ones the held picture draws from now on.
        Slots held = mHeld;
        mHeld = mLaid;
        mLaid = held;
        mLaid.clear();
        if (mStaged) {
            // A refresh landed: what it was taken from is what the layer holds now.
            mStaged = false;
            mRecordedPages.clear();
            mRecordedPages.addAll(mStagedPages);
            if (mRecordedPoses.length < mStagedPoses.length) {
                mRecordedPoses = new float[mStagedPoses.length];
            }
            System.arraycopy(mStagedPoses, 0, mRecordedPoses, 0, mStagedPoses.length);
            mRecordedPoseCount = mStagedPoseCount;
            mPageReach.set(mStagedReach);
        }
        keepCapturePoses();
        recordFrozen(bitmap);
        mPageMode = BackdropLayers.Mode.FROZEN;
        // The capture's recording is done with; the bitmap is all that is held.
        if (mSlotNodes != null) {
            for (int i = 0; i < mHeld.count; i++) {
                if (mSlotNodes[i] != null && mSlotNodes[i].hasDisplayList()) {
                    mSlotNodes[i].discardDisplayList();
                }
            }
        }
        return true;
    }

    /** Moves the page layer by {@code dxPx} in the wall's coordinates. */
    @RequiresApi(Build.VERSION_CODES.S)
    void aimPage(float dxPx) {
        mPageAimPx = dxPx;
        if (mPage != null) mPage.setTranslationX(dxPx / SCALE);
    }

    // ---- Backdrop layers -------------------------------------------------------------------

    /** The scene publish the ground holds, -1 for the stored frame or none. */
    int groundGeneration() {
        return mGroundGen;
    }

    /** Whether the holders draw the layers now, not the one picture. */
    boolean layered() {
        return mLayered;
    }

    /** The blur radius at full scale, in px. */
    float radiusPx() {
        return mRadiusPx;
    }

    /**
     * The ground as the stored frame: {@code frame} over {@code rectInRoot}, drawn with the frost
     * as the stored route draws it (the frame already carries its blur and colours), {@code tint}
     * over it (the ground strip's one colour, {@link BackdropLayers#strip}; 0 for none). Recorded
     * again only when the frame, its rect, the frost or the tint moved. A new frame with
     * {@code crossfade} eases in over the one before it ({@link FrameCrossfade}), as the stored
     * route's glass does: a Home page's glass frame served at rest would otherwise jump.
     * {@code glide}, while the row slides toward another rest, is that rest's frame drawn over
     * at {@code glideWeight}, so the ground lands on it with the row; null for none.
     */
    @RequiresApi(Build.VERSION_CODES.S)
    void groundStored(@NonNull Bitmap frame, @NonNull Rect rectInRoot, int tint, boolean crossfade,
                      @Nullable Bitmap glide, float glideWeight) {
        RenderNode ground = groundNode();
        Bitmap previous = mGroundPrevious;
        boolean fading = previous != null && !previous.isRecycled() && !mGroundFade.isFinished();
        int glideAlpha = glide == null || glide.isRecycled() || glide == frame ? 0
            : Math.round(255f * Math.max(0f, Math.min(1f, glideWeight)));
        if (glideAlpha == 0) glide = null;
        // A fade that has landed is recorded once more with the frame alone, letting the one it
        // eased from go (the recording holds it too).
        if (!fading && previous == null && frame == mGroundFrame && mGroundGen == -1
            && rectInRoot.equals(mGroundRect) && mGroundFilter == mFilter && tint == mGroundTint
            && glide == mGroundGlide && glideAlpha == mGroundGlideAlpha
            && ground.hasDisplayList()) return;
        // A glide let go short of its frame, the frame under it kept: eased back from what showed.
        boolean glideLost = frame == mGroundFrame && mGroundGlide != null && glide == null;
        if (frame != mGroundFrame || glideLost) {
            Bitmap from = mGroundFrame;
            // The frame a slide glided in shows already: it takes over outright.
            if (frame == mGroundGlide) crossfade = false;
            if (crossfade && from != null && !from.isRecycled() && mGroundGen == -1
                    && rectInRoot.equals(mGroundRect)) {
                // The fade starts from what showed: the frame and the glide over it.
                mGroundPrevious = from;
                mGroundPreviousGlide = mGroundGlide != null && !mGroundGlide.isRecycled()
                    ? mGroundGlide : null;
                mGroundPreviousGlideAlpha = mGroundGlideAlpha;
                mGroundFade.start();
                fading = true;
            } else {
                mGroundPrevious = null;
                mGroundFade.cancel();
                fading = false;
            }
        }
        if (!fading) {
            mGroundPrevious = null;
            mGroundPreviousGlide = null;
        }
        mGroundGlide = glide;
        mGroundGlideAlpha = glideAlpha;
        mGroundFrame = frame;
        mGroundGen = -1;
        mGroundRect.set(rectInRoot);
        mGroundFilter = mFilter;
        mGroundTint = tint;
        mGroundPaint.setColorFilter(mFilter);
        ground.setPosition(rectInRoot);
        RecordingCanvas canvas = ground.beginRecording(rectInRoot.width(), rectInRoot.height());
        try {
            mGroundDest.set(0, 0, rectInRoot.width(), rectInRoot.height());
            if (fading) {
                canvas.drawBitmap(mGroundPrevious, null, mGroundDest, mGroundPaint);
                Bitmap previousGlide = mGroundPreviousGlide;
                if (previousGlide != null && !previousGlide.isRecycled()) {
                    mGroundGlidePaint.setColorFilter(mFilter);
                    mGroundGlidePaint.setAlpha(mGroundPreviousGlideAlpha);
                    canvas.drawBitmap(previousGlide, null, mGroundDest, mGroundGlidePaint);
                }
                mGroundFadePaint.setColorFilter(mFilter);
                mGroundFadePaint.setAlpha(Math.round(255f * mGroundFade.progress()));
                canvas.drawBitmap(frame, null, mGroundDest, mGroundFadePaint);
            } else {
                canvas.drawBitmap(frame, null, mGroundDest, mGroundPaint);
            }
            if (glide != null) {
                mGroundGlidePaint.setColorFilter(mFilter);
                mGroundGlidePaint.setAlpha(glideAlpha);
                canvas.drawBitmap(glide, null, mGroundDest, mGroundGlidePaint);
            }
            drawGroundTint(canvas, tint);
        } finally {
            ground.endRecording();
        }
        // The next frame records the fade further on; none once it has landed.
        if (fading) mSurface.postInvalidateOnAnimation();
    }

    // ---- Motion log: the ground as last logged, so a line is written only when it changes -----

    @Nullable private String mTraceName;
    @Nullable private String mTraceRoute;
    @Nullable private Object mTraceFrame;
    @Nullable private Object mTraceGlide;
    private int mTraceGlideStep = -1;

    /**
     * One {@code glass} line when this surface's ground changes: its route ({@code stored},
     * {@code scene}, {@code one}), the frame, the glide over it in tenths, a fade starting. Only
     * called with {@link MotionLog#enabled} on.
     */
    void traceGround(@NonNull String route, @Nullable Object frame, @Nullable Object glide,
                     float glideWeight, boolean fade) {
        int step = glide == null ? -1 : Math.round(glideWeight * 10f);
        if (!fade && route.equals(mTraceRoute) && frame == mTraceFrame && glide == mTraceGlide
            && step == mTraceGlideStep) return;
        mTraceRoute = route;
        mTraceFrame = frame;
        mTraceGlide = glide;
        mTraceGlideStep = step;
        if (mTraceName == null) mTraceName = MotionLog.surfaceName(mSurface);
        MotionLog.log("glass", "s=" + mTraceName + " r=" + route + " f=" + MotionLog.tag(frame)
            + (glide == null ? "" : " g=" + MotionLog.tag(glide) + ":" + (step / 10f))
            + (fade ? " fade" : ""));
    }

    /** The stored frame the ground was last recorded with; null for none or the scene's. */
    @Nullable
    Bitmap storedGroundFrame() {
        return mGroundGen == -1 ? mGroundFrame : null;
    }

    /** The frame a slide glides the ground toward, as last recorded; null for none. */
    @Nullable
    Bitmap storedGlideFrame() {
        return mGroundGen == -1 ? mGroundGlide : null;
    }

    @Nullable private Bitmap mGroundGlide;
    private int mGroundGlideAlpha;
    /** The glide that showed over {@link #mGroundPrevious} as the fade began; null for none. */
    @Nullable private Bitmap mGroundPreviousGlide;
    private int mGroundPreviousGlideAlpha;
    @NonNull private final android.graphics.Paint mGroundGlidePaint =
        new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);

    /** The frame the ground eases from while {@link #mGroundFade} runs; null otherwise. */
    @Nullable private Bitmap mGroundPrevious;
    @NonNull private final FrameCrossfade mGroundFade = new FrameCrossfade();
    @NonNull private final android.graphics.Paint mGroundFadePaint =
        new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);

    @NonNull private final Rect mGroundDest = new Rect();

    /**
     * The ground strip's one colour over the ground, through the frost as the local layer's
     * blur node would put it (one colour is the same blurred or not). Nothing for transparent.
     */
    private void drawGroundTint(@NonNull android.graphics.Canvas canvas, int tint) {
        if ((tint >>> 24) == 0) return;
        mGroundTintPaint.setColor(tint);
        mGroundTintPaint.setColorFilter(mFilter);
        canvas.drawPaint(mGroundTintPaint);
    }

    @NonNull private final android.graphics.Paint mGroundTintPaint = new android.graphics.Paint();

    /**
     * The ground over a live scene: its frame of {@code generation} over {@code sceneInRoot},
     * blurred over {@code region} (root coordinates) as the one picture blurs it, so the hand-off
     * keeps the look, {@code tint} over it as {@link #groundStored} puts it. Recorded again for a
     * new frame, a region it does not hold or another tint.
     */
    @RequiresApi(Build.VERSION_CODES.S)
    void groundScene(@NonNull Bitmap frame, int generation, float frameSigmaPx,
                     @NonNull Rect sceneInRoot, @NonNull Rect region, int tint) {
        RenderNode ground = groundNode();
        if (mSceneGround != null && frameSigmaPx != mSceneSigmaPx) {
            mSceneSigmaPx = frameSigmaPx;
            mSceneGround.setRenderEffect(sceneEffect());
        }
        mSceneSigmaPx = frameSigmaPx;
        if (frame == mGroundFrame && generation == mGroundGen && sceneInRoot.equals(mGroundRect)
            && holdsSceneRegion(region) && tint == mGroundTint
            && ((tint >>> 24) == 0 || mGroundFilter == mFilter) && ground.hasDisplayList()) {
            return;
        }
        if (!holdsSceneRegion(region)) mSceneRegion.set(region);
        mGroundPrevious = null;
        mGroundFade.cancel();
        mGroundGlide = null;
        mGroundGlideAlpha = 0;
        mGroundPreviousGlide = null;
        mGroundFrame = frame;
        mGroundGen = generation;
        mGroundTint = tint;
        mGroundFilter = mFilter;
        mGroundRect.set(sceneInRoot);
        if (mSceneGround == null) {
            mSceneGround = new RenderNode("LiveBackdrop.sceneGround");
            mSceneGround.setRenderEffect(sceneEffect());
        }
        int w = quarter(mSceneRegion.width());
        int h = quarter(mSceneRegion.height());
        mSceneGround.setPosition(0, 0, w, h);
        RecordingCanvas scene = mSceneGround.beginRecording(w, h);
        try {
            scene.scale(1f / SCALE, 1f / SCALE);
            scene.translate(-mSceneRegion.left, -mSceneRegion.top);
            scene.drawBitmap(frame, null, sceneInRoot, mScenePaint);
        } finally {
            mSceneGround.endRecording();
        }
        ground.setPosition(mSceneRegion);
        RecordingCanvas canvas = ground.beginRecording(mSceneRegion.width(), mSceneRegion.height());
        try {
            canvas.scale(SCALE, SCALE);
            canvas.drawRenderNode(mSceneGround);
            drawGroundTint(canvas, tint);
        } finally {
            ground.endRecording();
        }
    }

    /**
     * Whether the scene ground held now serves {@code region}: it covers it and, where it is the
     * larger, still fits the picture's share beside the blur layer. A clear glass that shrank holds
     * a finer blur layer ({@link #scaleFor}), which its old ground may leave no room for.
     */
    private boolean holdsSceneRegion(@NonNull Rect region) {
        if (!mSceneRegion.contains(region)) return false;
        return mSceneRegion.equals(region) || Math.max(0, mBlurWidth) * 4L * Math.max(0, mBlurHeight)
            + LiveBackdrop.layerBytes(mSceneRegion.width(), mSceneRegion.height())
            <= LiveBackdrop.MAX_LAYER_BYTES;
    }

    @NonNull private final android.graphics.Paint mScenePaint =
        new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);

    @RequiresApi(Build.VERSION_CODES.S)
    @NonNull
    private RenderNode groundNode() {
        if (mGroundContent == null) mGroundContent = new RenderNode("LiveBackdrop.groundContent");
        return mGroundContent;
    }

    /** What the ground draws, in the root's coordinates (the node stands at its rect there). */
    @Nullable private RenderNode mGroundContent;

    /** Where the ground stands: the root's coordinates to the recording's, this frame. */
    @RequiresApi(Build.VERSION_CODES.S)
    void aimGround(@NonNull Matrix rootToRecording) {
        if (mGroundContent == null) return;
        if (mGround == null) {
            mGround = new RenderNode("LiveBackdrop.ground");
            mGround.setClipToBounds(false);
        }
        mGroundByMatrix = aim(mGround, mGroundContent, rootToRecording, mGroundByMatrix);
    }

    /** Where the pages layer stands: its quarter-scale coordinates to the recording's. */
    @RequiresApi(Build.VERSION_CODES.S)
    void aimPagesLayer(@NonNull Matrix pageToRecording) {
        if (mPage == null) return;
        if (mPagesAt == null) {
            mPagesAt = new RenderNode("LiveBackdrop.pagesAt");
            mPagesAt.setClipToBounds(false);
        }
        mPagesByMatrix = aim(mPagesAt, mPage, pageToRecording, mPagesByMatrix);
    }

    /** An aim holder's recording size: larger than any screen, and it costs nothing. */
    private static final int AIM_EXTENT_PX = 8192;

    /** The aim holders are recorded around a matrix (true) or moved by their translation alone. */
    private boolean mGroundByMatrix;
    private boolean mPagesByMatrix;
    @NonNull private final float[] mAimValues = new float[9];

    /**
     * Puts {@code content} at {@code matrix} through {@code holder}. A move (a slide, the
     * parallax) is the holder's translation, a property: nothing is recorded. Any other matrix
     * (a tilted or sunk page carrying the surface) records the holder around it, two operations.
     * Either way the glass's own display list and the blurred layers stay as they are. Returns
     * whether the holder is now recorded around a matrix.
     */
    @RequiresApi(Build.VERSION_CODES.S)
    private boolean aim(@NonNull RenderNode holder, @NonNull RenderNode content,
                        @NonNull Matrix matrix, boolean byMatrix) {
        float[] v = mAimValues;
        matrix.getValues(v);
        boolean move = v[Matrix.MSCALE_X] == 1f && v[Matrix.MSKEW_X] == 0f
            && v[Matrix.MSKEW_Y] == 0f && v[Matrix.MSCALE_Y] == 1f && v[Matrix.MPERSP_0] == 0f
            && v[Matrix.MPERSP_1] == 0f && v[Matrix.MPERSP_2] == 1f;
        // The holder never clips (its damage reaches the composite, which does); its recording
        // only has to hold the content wherever the matrix puts it.
        int w = AIM_EXTENT_PX;
        int h = AIM_EXTENT_PX;
        if (move) {
            if (byMatrix || !holder.hasDisplayList()) {
                holder.setPosition(0, 0, w, h);
                RecordingCanvas canvas = holder.beginRecording(w, h);
                try {
                    canvas.drawRenderNode(content);
                } finally {
                    holder.endRecording();
                }
            }
            holder.setTranslationX(v[Matrix.MTRANS_X]);
            holder.setTranslationY(v[Matrix.MTRANS_Y]);
            return false;
        }
        holder.setTranslationX(0f);
        holder.setTranslationY(0f);
        holder.setPosition(0, 0, w, h);
        RecordingCanvas canvas = holder.beginRecording(w, h);
        try {
            canvas.concat(matrix);
            canvas.drawRenderNode(content);
        } finally {
            holder.endRecording();
        }
        return true;
    }

    /**
     * The holders draw the layers from this frame on: the ground, the pages when {@code pages},
     * and the blur node over the local layer, composited in the one draw the glass's effect then
     * bends. Records the composite only when what it holds changed; asks the holders to draw it
     * in this same frame when they drew the one picture.
     */
    @RequiresApi(Build.VERSION_CODES.S)
    void showLayers(boolean pages, int width, int height) {
        if (mRecord == null || mBlur == null || mGround == null) return;
        if (pages && (mPagesAt == null || !mPagesAt.hasDisplayList())) return;
        if (mShown == null) mShown = new RenderNode("LiveBackdrop.layers");
        boolean resized = mShown.getWidth() != width || mShown.getHeight() != height;
        if (!mLayered || pages != mShownPages || resized || mShownScale != mBlurScale
            || !mShown.hasDisplayList()) {
            mShown.setPosition(0, 0, width, height);
            RecordingCanvas canvas = mShown.beginRecording(width, height);
            try {
                canvas.drawRenderNode(mGround);
                if (pages) canvas.drawRenderNode(mPagesAt);
                canvas.scale(mBlurScale, mBlurScale);
                canvas.drawRenderNode(mBlur);
            } finally {
                mShown.endRecording();
            }
            mShownPages = pages;
            mShownScale = mBlurScale;
        }
        if (!mLayered) {
            mLayered = true;
            mDrawable.invalidateSelf();
            mAimed.invalidateSelf();
        }
    }

    /**
     * The holders draw the one picture again, from this frame on. The caller records it in the
     * same pre-draw, so the landed frame is the resting glass.
     */
    void showOne() {
        if (MotionLog.enabled) traceGround("one", null, null, 0f, false);
        if (!mLayered) return;
        mLayered = false;
        mDrawable.invalidateSelf();
        mAimed.invalidateSelf();
    }

    /** Lets the layers' nodes go; the composite and the ground draw nothing until recorded again. */
    private void dropLayers() {
        mLayered = false;
        mShownPages = false;
        mRecordHoldsLocal = false;
        mRecordedLocal.clear();
        mGroundFrame = null;
        mGroundPrevious = null;
        mGroundFade.cancel();
        mGroundGlide = null;
        mGroundGlideAlpha = 0;
        mGroundPreviousGlide = null;
        mGroundGen = -1;
        mSceneRegion.setEmpty();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (mShown != null && mShown.hasDisplayList()) mShown.discardDisplayList();
            if (mGround != null && mGround.hasDisplayList()) mGround.discardDisplayList();
            if (mGroundContent != null && mGroundContent.hasDisplayList()) {
                mGroundContent.discardDisplayList();
            }
            if (mSceneGround != null && mSceneGround.hasDisplayList()) mSceneGround.discardDisplayList();
            if (mPagesAt != null && mPagesAt.hasDisplayList()) mPagesAt.discardDisplayList();
            emptyStackNodes(0);
        }
    }

    /**
     * Empties the stack nodes from {@code from} on: ones a recording no longer draws keep no
     * pixels (a Linux window's still) for as long as the picture lives.
     */
    @RequiresApi(Build.VERSION_CODES.Q)
    void emptyStackNodes(int from) {
        for (int i = from; i < mStackNodes.size(); i++) {
            RenderNode node = mStackNodes.get(i);
            if (node.hasDisplayList()) node.discardDisplayList();
        }
    }

    /** Whether the page layer holds a picture the record node can draw. */
    boolean hasPageLayer() {
        return mPage != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && mPage.hasDisplayList();
    }

    /**
     * Drops the page layer, its frozen picture and any capture under way. The caller records the
     * record node as one layer again in the same pre-draw, so nothing draws them from this frame
     * on.
     */
    void dropPageLayer() {
        mStaged = false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (mCapture instanceof PageLayerCapture) ((PageLayerCapture) mCapture).cancel();
            if (mPage != null && mPage.hasDisplayList()) mPage.discardDisplayList();
        }
        retireFrozen();
        mHeld.clear();
        mPageMode = BackdropLayers.Mode.LIVE;
        mRecordedPages.clear();
        mRecordedPoseCount = -1;
        mCapturePoseCount = -1;
    }

    /** The poses the held picture was just captured at are the ones it is drawn at. */
    private void keepCapturePoses() {
        int floats = mRecordedPoseCount * BackdropLayers.POSE_STRIDE;
        if (floats < 0) {
            mCapturePoseCount = -1;
            return;
        }
        if (mCapturePoses.length < floats) mCapturePoses = new float[floats];
        System.arraycopy(mRecordedPoses, 0, mCapturePoses, 0, floats);
        mCapturePoseCount = mRecordedPoseCount;
    }

    /**
     * Lets the frozen picture go: the frame the record node last drew it in may still be on its
     * way to the screen, so it is recycled a frame later.
     */
    private void retireFrozen() {
        Bitmap frozen = mFrozen;
        mFrozen = null;
        if (frozen == null) return;
        if (mRetiredFrozen != null) mRetiredFrozen.recycle();
        mRetiredFrozen = frozen;
        if (mSurface.isAttachedToWindow()) mSurface.postOnAnimation(mRecycleFrozen);
        else recycleRetiredFrozen();
    }

    private void recycleRetiredFrozen() {
        if (mRetiredFrozen != null) mRetiredFrozen.recycle();
        mRetiredFrozen = null;
    }

    /** Whether the page layer holds a frozen picture. */
    boolean holdsFrozen() {
        return mFrozen != null;
    }

    /** Bytes the held frozen picture takes, 0 with none. */
    long frozenBytes() {
        Bitmap frozen = mFrozen;
        return frozen == null || frozen.isRecycled() ? 0L
            : (long) frozen.getWidth() * frozen.getHeight() * 4L;
    }

    /** Bytes the picture the laid-out slots capture takes: the atlas, 4 bytes a pixel. */
    long atlasBytes() {
        return (long) Math.max(1, mLaid.atlasWidth) * Math.max(1, mLaid.atlasHeight) * 4L;
    }

    /**
     * Stages what a refresh capture was taken from while the held layer keeps its own
     * ({@link #mStaged}); false when none is held, and then it is recorded straight away.
     */
    void stageRecording(@NonNull ArrayList<View> pages, @NonNull float[] poses, int poseCount,
                        @NonNull android.graphics.RectF reach) {
        if (!hasPageLayer()) {
            mRecordedPages.clear();
            mRecordedPages.addAll(pages);
            int floats = poseCount * BackdropLayers.POSE_STRIDE;
            if (mRecordedPoses.length < floats) mRecordedPoses = new float[floats];
            System.arraycopy(poses, 0, mRecordedPoses, 0, floats);
            mRecordedPoseCount = poseCount;
            keepCapturePoses();
            mPageReach.set(reach);
            mStaged = false;
            return;
        }
        mStagedPages.clear();
        mStagedPages.addAll(pages);
        int floats = poseCount * BackdropLayers.POSE_STRIDE;
        if (mStagedPoses.length < floats) mStagedPoses = new float[floats];
        System.arraycopy(poses, 0, mStagedPoses, 0, floats);
        mStagedPoseCount = poseCount;
        mStagedReach.set(reach);
        mStaged = true;
    }

    /** Cancels a capture under way and forgets what it was staged from; the held layer stays. */
    void cancelCapture() {
        mStaged = false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && mCapture instanceof PageLayerCapture) {
            ((PageLayerCapture) mCapture).cancel();
        }
    }

    /**
     * Drops both nodes' display lists, and with them the blur layer (a node with nothing to draw
     * gives its layer back on the next frame), but keeps the nodes: the surface's own display list
     * still references the blur node, so when the surface shows again and the next recording
     * fills it, the picture is back without the surface being redrawn. For a surface that hid.
     */
    void trim() {
        mReady = false;
        dropLayers();
        dropPageLayer();
        mRefresh.reset();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (mBlur != null && mBlur.hasDisplayList()) mBlur.discardDisplayList();
            if (mRecord != null && mRecord.hasDisplayList()) mRecord.discardDisplayList();
        }
        mBlurWidth = -1;
        mBlurHeight = -1;
        forgetRecording();
    }

    /**
     * {@link #trim} and the nodes too: the picture is done with (Live off, memory short, the
     * holder let go). The holder draws its stored frame from its next draw on, but the frame it
     * recorded last may still draw these nodes, so while it is on screen they are emptied a frame
     * later rather than now; emptied now, that frame would show the glass with nothing in it.
     */
    void release() {
        if (mReleased) return;
        mReleased = true;
        mReady = false;
        mMotionPlan.forget();
        if (mSurface.isAttachedToWindow() && (mBlur != null || mRecord != null)) {
            // The page layer is drawn by the record node, so it goes with it a frame later; its
            // frozen picture is recycled on that same frame.
            mRetiredPage = mPage;
            mPage = null;
            dropPageLayer();
            mRetiredBlur = mBlur;
            mRetiredRecord = mRecord;
            mBlurWidth = -1;
            mBlurHeight = -1;
            forgetRecording();
            mSurface.postOnAnimation(mDiscardRetired);
        } else {
            trim();
        }
        mBlur = null;
        mRecord = null;
        mPage = null;
        mCaptureRoot = null;
        mSlotNodes = null;
        // The second holder is not the surface: it draws its stored frame from its next draw too.
        mAimed.invalidateSelf();
    }

    private void discardRetired() {
        dropLayers();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (mRetiredBlur != null && mRetiredBlur.hasDisplayList()) mRetiredBlur.discardDisplayList();
            if (mRetiredRecord != null && mRetiredRecord.hasDisplayList()) {
                mRetiredRecord.discardDisplayList();
            }
            if (mRetiredPage != null && mRetiredPage.hasDisplayList()) mRetiredPage.discardDisplayList();
        }
        mRetiredPage = null;
        mRetiredBlur = null;
        mRetiredRecord = null;
    }

    /** Whether {@link #release} still holds nodes it will empty on the next frame. Tests. */
    boolean retiring() {
        return mRetiredBlur != null || mRetiredRecord != null;
    }

    /** Whether the blur layer can exist now: what the budget counts. */
    boolean holdsLayer() {
        return mBlur != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && mBlur.hasDisplayList();
    }

    /** Whether a view still draws this picture: a holder clears the callback when it lets go. */
    boolean held() {
        return mDrawable.getCallback() != null || mAimed.getCallback() != null;
    }

    /** Draws the blur node back at full size, the recording's origin on the surface's. */
    private final class LiveDrawable extends Drawable {
        private int mAlpha = 255;
        /** The second holder's: aimed by {@link #aimAt}, and never sets the picture's colour filter. */
        private final boolean mSecond;

        LiveDrawable(boolean second) {
            mSecond = second;
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
            RenderNode blur = mBlur;
            // A software canvas (a screenshot of the view) cannot draw a node: nothing, not a crash.
            if (blur == null || !blur.hasDisplayList() || !(canvas instanceof RecordingCanvas)) return;
            // While the wall moves: the backdrop layers, composited at the recording's scale.
            RenderNode shown = mLayered ? mShown : null;
            boolean layers = shown != null && shown.hasDisplayList();
            int save = canvas.save();
            // The holder (an ImageView) has already moved the canvas to its content box.
            // The recording's origin is the surface's, less the margin and the reach above it.
            if (mSecond) {
                canvas.translate(-drawnMarginPx() - mAimedX, -drawnMarginPx() - drawnReachTopPx() - mAimedY);
            } else {
                canvas.translate(-drawnMarginPx() - mSurface.getPaddingLeft(),
                    -drawnMarginPx() - drawnReachTopPx() - mSurface.getPaddingTop());
            }
            if (layers) {
                ((RecordingCanvas) canvas).drawRenderNode(shown);
            } else {
                canvas.scale(mBlurScale, mBlurScale);
                ((RecordingCanvas) canvas).drawRenderNode(blur);
            }
            canvas.restoreToCount(save);
        }

        @Override
        public void setAlpha(int alpha) {
            mAlpha = alpha;
        }

        @Override
        public int getAlpha() {
            return mAlpha;
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
            if (mSecond || colorFilter == mFilter) return;
            mFilter = colorFilter;
            if (mBlur != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) applyEffect();
        }

        @Nullable
        @Override
        public ColorFilter getColorFilter() {
            return mFilter;
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
