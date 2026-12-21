package com.termux.app.terminal;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.BitmapShader;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.FrameCrossfade;
import com.termux.app.chrome.GlassAnchor;
import com.termux.app.chrome.GlassFilters;
import com.termux.app.chrome.GlassPrograms;
import com.termux.app.chrome.GlassMotionGate;
import com.termux.app.chrome.GlassPose;
import com.termux.app.chrome.GlassRefraction;
import com.termux.app.chrome.GlassSource;
import com.termux.app.chrome.LiveGlassEffect;
import com.termux.app.chrome.LivePicture;
import com.termux.app.chrome.SlabAim;
import com.termux.app.chrome.WallpaperParallax;
import com.termux.app.chrome.scene.LiveSceneFrame;

/**
 * One pane's glass. Draws the shared pre-blurred wallpaper frame through this pane's own rect, the
 * terminal tint over it, and the film grain on top — the same three layers the whole-terminal glass
 * pane uses, per pane, so a split window reads as several floating slabs rather than one sheet with
 * lines drawn on it.
 *
 * <p>The wallpaper frame is never cropped into a per-pane bitmap: panes resize on every split, drag
 * and keyboard toggle, and cropping would allocate a pane-sized ARGB_8888 bitmap each time. The one
 * cached frame is drawn through a matrix instead, recomputed only when this view's place over the
 * wallpaper actually changes — its layout position, the wall page's slide, sink or tilt, or the
 * wallpaper's own parallax offset. The page's transform is undone in that matrix
 * ({@link GlassAnchor#place}), so the wallpaper in the slab stays fixed to the screen while the
 * slab's own tint, grain and rim move with the page.
 *
 * <p>With Fancier Glass on ({@link #setRefraction}), that same aim is handed to
 * {@link GlassRefraction} as uniforms and the frame is drawn through its program instead — bent
 * under the slab's rim and lit along it — in the one pass the plain draw took. The tint and the
 * grain stay where they are: they are the slab's own surface, not the picture behind it. Under
 * Living glass the program is also told how far the slab is tipped (the plank, a held border, the
 * pane's own press), so a tipping slab displaces the picture through it as a tipped plate of
 * glass does, though the aim keeps that picture fixed to the screen.
 *
 * <p>A terminal pane is also a legibility band ({@link #setVeilSource}): over the tint it draws the
 * veil that keeps the palette's foreground readable on whatever wallpaper is under it, under the
 * grain and the rim, in addition to the user's own terminal opacity — the order
 * {@code GlassSurfaceFactory} gives a chrome band's veil.
 *
 * <p>A floating window's slab may show Live blur's picture of what is drawn beneath it instead
 * of the stored frame ({@link #setLivePicture}). A picture is a node, which a paint's program
 * cannot sample, so the live slab takes the effect route: the picture is drawn into a node of the
 * slab's own that carries the refraction as a {@code RenderEffect} ({@link LiveGlassEffect}), and
 * that node is drawn where the frame would have been. Only the picture is bent: the tint, the
 * veil, the grain and the rim are drawn over the node, on the slab's own canvas, as on the stored
 * frame.</p>
 */
public final class PaneGlassBackdropView extends View implements PaneRim.SlabEdge, LiveSceneFrame.Surface,
    StarfieldEffect.StarlessGlass, com.termux.app.chrome.FrameGlide.Surface {

    /**
     * Whether the Starfield's one sky is drawn over this slab ({@link #setStarlessSky}): the
     * wallpaper's own starlight is then taken off the frame where it is sampled, under the rim.
     */
    private boolean mStarless;
    /** The plain draw's starless frame, built on first use; see {@link StarlessFrame}. */
    @Nullable private StarlessFrame mStarlessFrame;
    /**
     * {@link #showsLivePicture} as the Starfield's binder last read it, so a draw that finds the
     * answer changed since (the live picture's first recording, its release) asks for one more
     * frame, in which the binder reads it again.
     */
    private boolean mSkyReadLive;

    /**
     * What this draw reads ({@link GlassSource}): the live picture, the scene's live frame or the
     * stored frame, and which frame the paint holds.
     */
    @NonNull private final GlassSource mSource = new GlassSource();

    /** Frame-source counter for the idle audit: paneGlass.pose. */
    private static final com.termux.terminal.FrameProbe.Source PANEGLASS_POSE = com.termux.terminal.FrameProbe.source("paneGlass.pose");

    /** Frame-source counter for the idle audit: paneGlass.crossfade. */
    private static final com.termux.terminal.FrameProbe.Source PANEGLASS_CROSSFADE = com.termux.terminal.FrameProbe.source("paneGlass.crossfade");

    private final Paint mFramePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint mTintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix mFrameMatrix = new Matrix();
    /** Where this slab stands over the wallpaper; read on every draw, see {@link GlassAnchor#place}. */
    private final GlassAnchor.Placement mPlacement = new GlassAnchor.Placement();
    /** The aim; the shader's matrix or the program's uniforms are set from it. */
    private final GlassAnchor.Aim mAim = new GlassAnchor.Aim();
    /** The matrix to the screen the aim was last written for. */
    private final Matrix mLastToScreen = new Matrix();
    private final int[] mRootLocation = new int[2];
    private final Rect mFrameRect = new Rect();
    private final RectF mClipRect = new RectF();
    /** The motion gate, asked as the slab's pose leaves rest; built on first use. */
    @Nullable private GlassMotionGate.Gate mMotionGate;
    /**
     * The slab's pose ({@link GlassPose}): what the program was last handed, the rest pose at
     * rest, and scratch to read the next one into. Read off the views on the way up on every draw
     * through the program.
     */
    private final GlassPose mPose = new GlassPose();
    private final GlassPose mPoseNext = new GlassPose();
    /** The gate's answer for the pose under way, or {@link #POSE_UNASKED} while the slab is at rest. */
    private int mPoseAllowed = POSE_UNASKED;
    /** Draws in a row the pose has read the same; see {@link #POSE_STILL_DRAWS}. */
    private int mPoseStillDraws;
    private static final int POSE_UNASKED = -1;
    private static final int POSE_NO = 0;
    private static final int POSE_YES = 1;
    /**
     * How many draws in a row a pose may read unchanged before the slab stops asking for frames
     * to follow it. A pane's press rig tips its frame on a spring of its own and never redraws
     * the slab, whose program only learns the pose when it draws; so while posed the slab asks
     * for the next frame itself, until the pose has held still this long (a finger resting on a
     * tipped pane costs no frames) or is at rest again (the rest look, written on that draw).
     * A press or a release on the slab starts it asking again; the wall re-aims its pages' slabs
     * on every frame it poses them anyway.
     */
    private static final int POSE_STILL_DRAWS = 6;

    @Nullable private Bitmap mFrame;
    @Nullable private BitmapShader mFrameShader;
    /**
     * The frame {@link #mFrame} is fading in from. Held (not recycled) here through the fade so a
     * scan for what is still on screen keeps finding it as long as this pane is still drawing it.
     */
    @Nullable private Bitmap mPreviousFrame;
    @Nullable private BitmapShader mPreviousFrameShader;
    /** A clearer frame of the same rect for the bent edge to show, or null; see {@link #setClearFrame}. */
    @Nullable private Bitmap mClearFrame;
    @Nullable private BitmapShader mClearShader;
    private final Paint mPreviousFramePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    @NonNull private final FrameCrossfade mCrossfade = new FrameCrossfade();
    /**
     * A slide toward a kept rest: while it runs {@link #mFrame} is that rest's frame and
     * {@link #mPreviousFrame} the one it fades from, at the slide's progress, not the clock's.
     */
    @NonNull private final com.termux.app.chrome.FrameGlide mGlide = new com.termux.app.chrome.FrameGlide();
    /** The preset's rim over the slab, or null (the hairline look draws none on a pane). */
    @Nullable private Drawable mRim;
    private float mRimRadiusPx = PaneGlass.NO_RIM;
    @Nullable private Drawable mGrain;
    /** The grain strength {@link #mGrain} was built from: a fresh drawable is not comparable. */
    private int mGrainStrength;
    @Nullable private ColorFilter mFrostFilter;
    /** The sink dim the frame paints' filter last undid; 255 for the plain frost. */
    private int mFilterKeptBrightness = 0xFF;
    /** False until the first {@link #setGlass} call, so the defaults are never mistaken for a dress. */
    private boolean mDressed;
    private int mTintColor;
    /** The radius this slab was dressed at; held to its size at draw when {@link #mCapRadius}. */
    private float mRadiusPx;
    /**
     * True when {@link #mRadiusPx} is the requested corner, capped against this slab's own size
     * at each draw ({@link PaneShape#radiusForBounds}) as the frame's clip caps it, so a slab
     * dressed before its first layout or resized without a re-dress still lights its arcs.
     */
    private boolean mCapRadius;
    /** The rect radius the programs last received; compared so an unmoved one is not resent. */
    private float mLastRectRadius = Float.NaN;
    /** Non-zero while this view paints only the corner arcs of an opaque page. */
    private float mCornerMaskRadiusPx;
    /** Painted in the arcs over the frame, or alone when there is none: a corner is never left open. */
    private int mCornerMaskFallbackColor = android.graphics.Color.TRANSPARENT;
    @Nullable private android.graphics.Path mCornerMaskPath;
    private int mCornerMaskWidth;
    private int mCornerMaskHeight;
    private float mCornerMaskPathRadius;
    /** True until the aim has been written for the frame, the program and the place drawn now. */
    private boolean mAimStale = true;
    private int mLastWidth = -1;
    private int mLastHeight = -1;
    /**
     * The wallpaper's live x-offset, or null while nothing pans. Read on every draw rather than
     * copied in, so every slab samples the frame at the same offset the backdrop draws it at.
     */
    @Nullable private WallpaperParallax mParallax;
    /**
     * Registers this slab with the window's glass service while attached: the glass commit draws it
     * again on any frame its page moved or the wallpaper panned, so no owner pushes a re-aim for
     * a wall slide, a sink, a tilt or the wallpaper's offset.
     */
    @NonNull private final SlabAim mSlabAim = new SlabAim(this);
    /** The parallax the matrix was last aimed for, in px. */
    private float mLastParallax;
    private float mLastParallaxY;
    /** The shader the aim was last written for; a rebind of the paint needs its own matrix. */
    @Nullable private BitmapShader mLastAimShader;
    /** Fancier Glass, or null for the plain draw. */
    @Nullable private GlassRefraction.Look mLook;
    /**
     * The programs the frame and the frame it crossfades from draw through, while {@link #mLook}
     * is set and the phone runs one; every uniform a kept program reads is written afresh before
     * it draws again.
     */
    private final GlassPrograms mPrograms = new GlassPrograms(mFramePaint, mPreviousFramePaint);
    /** Told when {@link #drawsEdge} changes; see {@link #setOnEdgeChanged}. */
    @Nullable private Runnable mOnEdgeChanged;
    /** {@link #drawsEdge} as last told. */
    private boolean mEdgeTold;
    /** Answers this slab's veil; null for a slab nobody measures. See {@link #setVeilSource}. */
    @Nullable private PaneSurfaceStyle mVeilSource;
    /**
     * The terminal pane's veil: the terminal's own background at the smallest alpha that lets the
     * palette's worst foreground clear its target here. Drawn over the tint, under the grain and
     * the rim — where it was measured, and in addition to the user's opacity.
     */
    private int mVeilColor = android.graphics.Color.TRANSPARENT;
    /** The laid-out rect {@link #mVeilColor} was asked for. */
    private final Rect mVeilRect = new Rect();
    private final int[] mVeilLocation = new int[2];
    private final int[] mVeilRootLocation = new int[2];

    /** Live blur's picture of what is beneath this slab, or null for the stored frame. */
    @Nullable private LivePicture mLivePicture;
    /** The picture's drawable this view shows: its own, or the aimed one. */
    @Nullable private Drawable mLiveDrawable;
    /** The node the live picture is drawn into, carrying the refraction; made on first live draw. */
    @Nullable private android.graphics.RenderNode mLiveNode;
    /** Builds the live node's effect, made again only when its uniforms move. */
    @Nullable private LiveGlassEffect mLiveEffect;
    /** The effect last set on {@link #mLiveNode}; typed loosely so this class loads below Android 12. */
    @Nullable private Object mLiveEffectSet;

    /**
     * The slab cut into tiles ({@link #setTiles}): left, top, right, bottom in this view's px,
     * four to a tile, and each tile's corner; null for the whole slab.
     */
    @Nullable private float[] mTiles;
    @Nullable private float[] mTileRadii;
    /** The Look's rim at each tile's corner, drawn while the tiles draw no edge light of their own. */
    @Nullable private Drawable[] mTileRims;
    /** Each tile's live node, effect builder and effect set: the {@link #mLiveNode} trio, per tile. */
    @Nullable private android.graphics.RenderNode[] mTileNodes;
    @Nullable private LiveGlassEffect[] mTileEffects;
    /** Typed loosely, as {@link #mLiveEffectSet} is. */
    @Nullable private Object[] mTileEffectsSet;

    public PaneGlassBackdropView(@NonNull Context context) {
        this(context, null);
    }

    /**
     * Shows {@code picture}, Live blur's recording of what is drawn beneath this slab, in place of
     * the stored frame, or puts the stored frame back for null. The slab holds the picture (its
     * drawable's callback) while it shows it; the recorder drops a picture nobody holds. The frame
     * keeps being dressed either way, so a picture released (Live off, memory short) falls back to
     * it on the next draw.
     */
    public void setLivePicture(@Nullable LivePicture picture) {
        setLivePicture(picture, false);
    }

    /**
     * {@link #setLivePicture(LivePicture)}; {@code aimed} shows the picture of another surface
     * through its aimed drawable ({@link LivePicture#aimAt}), as a float's titlebar shows its
     * float's picture, and leaves that picture's colour filter to its own surface.
     */
    public void setLivePicture(@Nullable LivePicture picture, boolean aimed) {
        Drawable shown = picture == null ? null : aimed ? picture.aimedDrawable() : picture.drawable();
        if (picture == mLivePicture && shown == mLiveDrawable) return;
        if (mLiveDrawable != null) mLiveDrawable.setCallback(null);
        mLivePicture = picture;
        mLiveDrawable = shown;
        if (shown != null) {
            shown.setCallback(this);
            if (!aimed) shown.setColorFilter(mFramePaint.getColorFilter());
        }
        // The live node is emptied by the next draw, which draws the stored frame in its place
        // ({@link #retireLiveNode}): emptied now, a frame this slab already recorded would show it
        // empty.
        mAimStale = true;
        tellEdge();
        invalidate();
    }

    /**
     * Cuts this slab into tiles (the Home Clock's Flip): left, top, right, bottom in this view's
     * px, four to a tile, and each tile's corner; null for the whole slab. The caller clips the
     * slab to the tiles. Each tile is glass of its own off the one picture: on the live route the
     * picture is bent and lit round each tile's own outline (a node and an effect per tile, one
     * recording between them); on the stored frame the frame is drawn plain, since one program
     * would light the square slab's edge rather than the tiles', and each tile wears the rim
     * {@code rims} makes at its corner (null for none). Idempotent; only redraws.
     */
    public void setTiles(@Nullable float[] rects, @Nullable float[] radii,
                         @Nullable PaneSurfaceStyle rims) {
        boolean cut = rects != null && radii != null && radii.length > 0
            && rects.length == 4 * radii.length;
        boolean same = java.util.Arrays.equals(cut ? rects : null, mTiles)
            && java.util.Arrays.equals(cut ? radii : null, mTileRadii);
        PaneSurfaceStyle rimStyle = cut ? rims : null;
        if (same && rimStyle == null && mTileRims == null) return;
        if (!same) {
            mTiles = cut ? rects.clone() : null;
            mTileRadii = cut ? radii.clone() : null;
            // The old nodes are dropped, not emptied: a frame already recorded may still draw them.
            mTileNodes = null;
            mTileEffects = null;
            mTileEffectsSet = null;
        }
        Drawable[] tileRims = null;
        if (rimStyle != null) {
            tileRims = new Drawable[radii.length];
            for (int i = 0; i < radii.length; i++) tileRims[i] = rimStyle.paneGlassRim(radii[i]);
        }
        mTileRims = tileRims;
        if (!same) {
            syncRefraction();
            mAimStale = true;
        }
        invalidate();
    }

    /** The tiles as last set, four numbers to a tile, or null; for tests. */
    @androidx.annotation.VisibleForTesting
    @Nullable float[] tiles() { return mTiles; }

    /** The live picture this slab was handed, or null. */
    @Nullable
    public LivePicture livePicture() {
        return mLivePicture;
    }

    /**
     * Whether a draw now takes the live route: a picture that is still live, a look to bend it
     * with, and a phone that runs the program. A corner mask never does.
     */
    boolean drawsLive() {
        LivePicture picture = mLivePicture;
        return picture != null && !picture.released() && mLook != null && mCornerMaskRadiusPx <= 0f
            && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU
            && GlassRefraction.available();
    }

    /**
     * Which picture this slab shows: the live one once it is on the live route and the recorder
     * has recorded and blurred it whole ({@link LivePicture#ready}), else the stored frame. The
     * one place the choice is made; a picture handed over before its first recording leaves the
     * stored frame up, and its first recording invalidates the slab to swap within that frame.
     */
    boolean showsLive() {
        return drawsLive() && mLivePicture.ready();
    }

    /** {@link #showsLive} where a draw takes it: a corner mask never does. */
    private boolean showsLiveHere() {
        return mCornerMaskRadiusPx <= 0f && showsLive();
    }

    @Override
    public boolean showsLivePicture() {
        mSkyReadLive = showsLiveHere();
        return mSkyReadLive;
    }

    /**
     * Empties the live node, and gives back its effect's layer, once the slab has no live picture
     * to show; called from a hardware draw that did not draw the node, so nothing still recorded
     * refers to it. Nothing to do on most draws: one field and one flag are read.
     */
    private void retireLiveNode(@NonNull Canvas canvas) {
        android.graphics.RenderNode node = mLiveNode;
        android.graphics.RenderNode[] tileNodes = mTileNodes;
        if ((node == null && tileNodes == null) || drawsLive()
                || android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q
                || !(canvas instanceof android.graphics.RecordingCanvas)) {
            return;
        }
        if (node != null && (mLiveEffectSet != null || node.hasDisplayList())) {
            mLiveEffectSet = null;
            node.setRenderEffect(null);
            node.discardDisplayList();
        }
        Object[] tileEffects = mTileEffectsSet;
        if (tileNodes == null || tileEffects == null) return;
        for (int i = 0; i < tileNodes.length; i++) {
            android.graphics.RenderNode tile = tileNodes[i];
            if (tile == null || (tileEffects[i] == null && !tile.hasDisplayList())) continue;
            tileEffects[i] = null;
            tile.setRenderEffect(null);
            tile.discardDisplayList();
        }
    }

    /**
     * The live picture's first recording asks for the swap ({@link LivePicture#recorded}): the
     * whole slab redraws, as the picture's bounds are set only when it is drawn.
     */
    @Override
    public void invalidateDrawable(@NonNull Drawable drawable) {
        if (mLiveDrawable != null && drawable == mLiveDrawable) {
            invalidate();
            return;
        }
        super.invalidateDrawable(drawable);
    }

    @Override
    protected boolean verifyDrawable(@NonNull Drawable who) {
        return super.verifyDrawable(who) || (mLiveDrawable != null && who == mLiveDrawable);
    }

    /**
     * The live route: the picture into {@link #mLiveNode} under the refraction effect, and the
     * node drawn here. False, drawing nothing, when it cannot run now (a software canvas, the
     * program refused), and the stored frame is drawn instead. The node is re-recorded on each
     * draw of the slab (one node reference), which the slab only makes when it was invalidated;
     * what is beneath it reaches the picture without the slab drawing at all.
     */
    private boolean drawLive(@NonNull Canvas canvas, int width, int height) {
        if (!showsLive() || !(canvas instanceof android.graphics.RecordingCanvas)) return false;
        // A scene on: the recording holds its frame, so this slab is redrawn at each publish and
        // the recorder (a pre-draw of that frame) records the new one.
        if (LiveSceneFrame.current() != null) LiveSceneFrame.noteDrawn(this);
        LivePicture picture = mLivePicture;
        GlassRefraction.Look look = mLook;
        float density = getResources().getDisplayMetrics().density;
        LiveGlassEffect builder = mLiveEffect;
        if (builder == null || builder.density() != density) {
            builder = new LiveGlassEffect(density);
            mLiveEffect = builder;
        }
        // The slab's pose follows the page as on the stored frame; at rest it does not move and
        // the effect stands as it was.
        GlassAnchor.place(this, mPlacement);
        if (movesWithPose() && readPose()) {
            PANEGLASS_POSE.tick();
            postInvalidateOnAnimation();
        }
        // The node reaches the picture's margin past the slab on every side, so the effect's
        // content holds the picture a turned slab shifts in from past its outline; a node cut at
        // the slab's own bounds held none, and the turn read a band of nothing there.
        int margin = picture.marginPx();
        if (mTiles != null) {
            return drawLiveTiles((android.graphics.RecordingCanvas) canvas, width, height, margin,
                look, density);
        }
        android.graphics.RenderEffect effect = builder.effect(width, height, margin,
            slabRadiusPx(mRadiusPx, mCapRadius, width, height),
            look, mPose);
        if (effect == null) return false;
        android.graphics.RenderNode node = mLiveNode;
        if (node == null) {
            node = new android.graphics.RenderNode("PaneGlass.live");
            mLiveNode = node;
        }
        node.setPosition(-margin, -margin, width + margin, height + margin);
        if (effect != mLiveEffectSet) {
            node.setRenderEffect(effect);
            mLiveEffectSet = effect;
        }
        Drawable drawable = mLiveDrawable;
        if (drawable == null) return false;
        android.graphics.RecordingCanvas recording =
            node.beginRecording(width + 2 * margin, height + 2 * margin);
        try {
            recording.translate(margin, margin);
            drawable.setBounds(0, 0, width, height);
            drawable.draw(recording);
        } finally {
            node.endRecording();
        }
        // Only the slab's own bounds show: the margin is what the effect reads, not what it draws.
        int save = canvas.save();
        canvas.clipRect(0, 0, width, height);
        ((android.graphics.RecordingCanvas) canvas).drawRenderNode(node);
        canvas.restoreToCount(save);
        return true;
    }

    /**
     * {@link #drawLive} for a slab cut into tiles: the one picture drawn into a node per tile,
     * each carrying the refraction round that tile's own outline and corner, and each node drawn
     * clipped to its tile. False, drawing nothing, when the program cannot run. The nodes and
     * builders are made once per set of tiles; at rest each effect is handed back as it was.
     */
    @androidx.annotation.RequiresApi(android.os.Build.VERSION_CODES.TIRAMISU)
    private boolean drawLiveTiles(@NonNull android.graphics.RecordingCanvas canvas, int width,
                                  int height, int margin, @NonNull GlassRefraction.Look look,
                                  float density) {
        float[] rects = mTiles;
        float[] radii = mTileRadii;
        Drawable drawable = mLiveDrawable;
        if (rects == null || radii == null || drawable == null) return false;
        int count = radii.length;
        if (mTileNodes == null || mTileEffects == null || mTileEffectsSet == null
                || mTileNodes.length != count) {
            mTileNodes = new android.graphics.RenderNode[count];
            mTileEffects = new LiveGlassEffect[count];
            mTileEffectsSet = new Object[count];
        }
        android.graphics.RenderNode[] nodes = mTileNodes;
        LiveGlassEffect[] builders = mTileEffects;
        Object[] effectsSet = mTileEffectsSet;
        // Every effect first: a program refused leaves the whole slab to the stored frame.
        for (int i = 0; i < count; i++) {
            int left = Math.round(rects[4 * i]);
            int top = Math.round(rects[4 * i + 1]);
            int tileWidth = Math.round(rects[4 * i + 2]) - left;
            int tileHeight = Math.round(rects[4 * i + 3]) - top;
            if (tileWidth <= 0 || tileHeight <= 0) continue;
            LiveGlassEffect builder = builders[i];
            if (builder == null || builder.density() != density) {
                builder = new LiveGlassEffect(density);
                builders[i] = builder;
            }
            android.graphics.RenderEffect effect = builder.effect(tileWidth, tileHeight, margin,
                radii[i], look, mPose);
            if (effect == null) return false;
            android.graphics.RenderNode node = nodes[i];
            if (node == null) {
                node = new android.graphics.RenderNode("PaneGlass.liveTile");
                nodes[i] = node;
            }
            node.setPosition(left - margin, top - margin, left + tileWidth + margin,
                top + tileHeight + margin);
            if (effect != effectsSet[i]) {
                node.setRenderEffect(effect);
                effectsSet[i] = effect;
            }
        }
        drawable.setBounds(0, 0, width, height);
        for (int i = 0; i < count; i++) {
            android.graphics.RenderNode node = nodes[i];
            if (node == null || effectsSet[i] == null) continue;
            int left = Math.round(rects[4 * i]);
            int top = Math.round(rects[4 * i + 1]);
            int right = Math.round(rects[4 * i + 2]);
            int bottom = Math.round(rects[4 * i + 3]);
            if (right <= left || bottom <= top) continue;
            // The tile's node holds the slab's picture from margin past the tile, moved so the
            // tile's corner stands margin in, as the whole slab's node holds it.
            android.graphics.RecordingCanvas recording = node.beginRecording(
                right - left + 2 * margin, bottom - top + 2 * margin);
            try {
                recording.translate(margin - left, margin - top);
                drawable.draw(recording);
            } finally {
                node.endRecording();
            }
            // Only the tile shows: the margin is what the effect reads, not what it draws.
            int save = canvas.save();
            canvas.clipRect(left, top, right, bottom);
            canvas.drawRenderNode(node);
            canvas.restoreToCount(save);
        }
        return true;
    }

    /** The inflated-from-XML constructor; the pane leaf layout declares this view. */
    public PaneGlassBackdropView(@NonNull Context context,
                                 @Nullable android.util.AttributeSet attrs) {
        super(context, attrs);
        setWillNotDraw(false);
    }

    /**
     * {@link #setGlass(Bitmap, Rect, int, Drawable, int, float, ColorFilter, boolean)} without a
     * crossfade — the swap lands outright, which is what a corner mask (never tracked for a
     * crossfade) and every caller that predates the wallpaper crossfade both still want.
     */
    public boolean setGlass(@Nullable Bitmap frame, @NonNull Rect frameRect, int tintColor,
                            @Nullable Drawable grain, int grainStrength, float radiusPx,
                            @Nullable ColorFilter frostFilter) {
        return setGlass(frame, frameRect, tintColor, grain, grainStrength, radiusPx, frostFilter,
            false);
    }

    /**
     * Dress this pane, or leave it exactly as it is.
     *
     * <p>Every chrome apply re-dresses every pane, and there are two applies to a frame; a page
     * change cost 78 of these passes, 174 ms, for panes whose glass had not moved (Pong,
     * 2026-09-09). So a re-dress with the frame the pane is already drawing, at the same rect,
     * tint, grain, radius and filter, is not a re-dress: it returns without building a shader or
     * invalidating, and the pane keeps the matrix it had. The frame is compared by identity, never
     * by pixels — a newly blurred frame is a new bitmap, which is what makes that sound.</p>
     *
     * <p>{@code frame} null while a fresh blur is in flight is not a reason to go tint-only: this
     * pane keeps drawing whatever it already had — {@code frame} simply loses the comparison to
     * {@code mFrame} below — until the next pass hands it a real one. {@code crossfade} asks for
     * the swap from that frame to a genuinely new one to fade over
     * {@link FrameCrossfade#DURATION_MS} instead of landing on the next draw; the caller already
     * knows this arrived to replace one a wallpaper change displaced, never a rotation or a radius
     * change.</p>
     *
     * @param frame         shared pre-blurred wallpaper frame, or null for a tint-and-grain-only pane
     * @param frameRect     that frame's rect in screen coordinates
     * @param grain         tiled grain layer, or null when grain is off
     * @param grainStrength what {@code grain} was built from; a fresh drawable compares equal to
     *                      nothing, so this is the grain's identity
     * @return true when this call actually re-dressed the pane
     */
    public boolean setGlass(@Nullable Bitmap frame, @NonNull Rect frameRect, int tintColor,
                            @Nullable Drawable grain, int grainStrength, float radiusPx,
                            @Nullable ColorFilter frostFilter, boolean crossfade) {
        return setGlass(frame, frameRect, tintColor, grain, grainStrength, radiusPx, false,
            frostFilter, crossfade);
    }

    /**
     * {@link #setGlass(Bitmap, Rect, int, Drawable, int, float, ColorFilter, boolean)} with
     * {@code capRadius}: true takes {@code radiusPx} as the requested corner and holds it to
     * this slab's own size at every draw, the way the frame's clip holds it, so the rect the
     * program lights follows the clip through a layout that never re-dresses the slab.
     */
    public boolean setGlass(@Nullable Bitmap frame, @NonNull Rect frameRect, int tintColor,
                            @Nullable Drawable grain, int grainStrength, float radiusPx,
                            boolean capRadius, @Nullable ColorFilter frostFilter,
                            boolean crossfade) {
        Bitmap requested = frame != null && !frame.isRecycled() ? frame : null;
        // The frame kept while a fresh one is in flight is only kept while it can still be drawn:
        // a recycled one goes tint-only until the next pass hands a real frame, rather than being
        // wrapped in a shader (which throws for a recycled bitmap).
        Bitmap held = mFrame != null && !mFrame.isRecycled() ? mFrame : null;
        Bitmap live = requested != null ? requested : held;
        if (mGlide.gliding()) {
            // The frame the glide fades from, handed again while the slide runs: it stands, and
            // the rest of the dress still applies. Anything else ends the glide; what showed was
            // mostly the glide's frame, now mFrame, which the new one fades in over.
            if (live == mPreviousFrame && mFrameRect.equals(frameRect)) live = mFrame;
            else if (live != mFrame) mGlide.reset();
        }
        if (mDressed && live == mFrame && mTintColor == tintColor && mRadiusPx == radiusPx
            && mCapRadius == capRadius && mGrainStrength == grainStrength && (mGrain == null) == (grain == null)
            && mFrostFilter == frostFilter && mFrameRect.equals(frameRect)) {
            return false;
        }
        mDressed = true;
        if (live != mFrame) {
            if (crossfade && mFrame != null && !mFrame.isRecycled() && mFrameRect.equals(frameRect)) {
                mPreviousFrame = mFrame;
                mPreviousFrameShader = mFrameShader;
            } else {
                mPreviousFrame = null;
                mPreviousFrameShader = null;
                mCrossfade.cancel();
            }
            if (mPreviousFrame != null) mCrossfade.start();
        }
        mFrame = live;
        // CLAMP, and drawn as a shader rather than as a bitmap: the cached frame does not always
        // reach the full width of the screen (it is downsampled for the blur, and on ROMs that
        // magnify the wallpaper it is captured against a compensated rect), and a plain drawBitmap
        // simply stopped where the image ran out — leaving a strip of sharp wallpaper down the
        // right edge of the pane. Clamping stretches the edge column over the shortfall, which is
        // how every other glass surface here already renders the same frame.
        mFrameShader = mFrame == null
            ? null : new BitmapShader(mFrame, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        mFramePaint.setShader(mFrameShader);
        syncRefraction();
        mFrameRect.set(frameRect);
        mTintColor = tintColor;
        mGrain = grain;
        mGrainStrength = grainStrength;
        mRadiusPx = radiusPx;
        mCapRadius = capRadius;
        mFrostFilter = frostFilter;
        applyFrameFilter(0xFF);
        mFilterKeptBrightness = 0xFF;
        mAimStale = true;   // force the matrix to be rebuilt against the new frame
        invalidate();
        return true;
    }

    /**
     * The preset's rim on this slab, cut at {@code radiusPx} ({@link PaneGlass#NO_RIM} for none),
     * built by {@code style} only when the radius or the presence changes. Idempotent, so every
     * dress may restate it.
     */
    public void setRim(float radiusPx, @NonNull PaneSurfaceStyle style) {
        if (radiusPx == mRimRadiusPx && (radiusPx < 0f || mRim != null)) return;
        mRimRadiusPx = radiusPx;
        mRim = radiusPx < 0f ? null : style.paneGlassRim(radiusPx);
        invalidate();
    }

    /**
     * Who says how much veil this slab needs, or null for a slab nobody measures (a wall page's).
     * Set by {@link PaneGlass#apply(PaneSurfaceStyle, View, PaneGlassBackdropView, float, boolean)}
     * for a terminal pane, whose ink is the palette's and has to read on this glass whatever the
     * wallpaper does; asked again at once, so a dress after a wallpaper, palette or legibility
     * change lands its new veil in the same pass.
     */
    public void setVeilSource(@Nullable PaneSurfaceStyle source) {
        if (mVeilSource != null && mVeilSource != source) mVeilSource.paneGlassForget(this);
        mVeilSource = source;
        if (refreshVeil()) invalidate();
    }

    /**
     * Sets the even-out matrix of a slab with no veil source (a Home widget's card): the frame is
     * drawn through it ahead of the frost. Re-dressed only when the numbers moved. While a veil
     * source is set, that source owns the matrix and this is overwritten on its next refresh.
     */
    public void setEvenOut(@Nullable android.graphics.ColorMatrix matrix) {
        if (java.util.Arrays.equals(matrix == null ? null : matrix.getArray(),
                mEvenOut == null ? null : mEvenOut.getArray())) {
            return;
        }
        mEvenOut = matrix;
        applyFrameFilter(mFilterKeptBrightness);
        invalidate();
    }

    /** The veil this slab is drawn with right now, for tests and the departure card. */
    public int veilColor() {
        return mVeilColor;
    }

    /**
     * Re-asks the veil for where this slab is laid out now. The rect is the laid-out one, which
     * ignores every transform — the root's editor scale among them — and the wall page's slide
     * too: a page sliding keeps the veil it had until it settles, rather than re-sampling the
     * wallpaper on every frame of the slide.
     *
     * @return true when the veil changed
     */
    /**
     * The frame's filter: the pane's even-out matrix ahead of the frost, then lifted by what the
     * page's sink will take away. Even-out acts on the blurred wallpaper, then frost, then tint,
     * opacity and grain as before.
     */
    private void applyFrameFilter(int keptBrightness) {
        ColorFilter filter = GlassFilters.undimmed(
            GlassFilters.withEvenOut(mEvenOut, mFrostFilter), keptBrightness);
        mFramePaint.setColorFilter(filter);
        mPreviousFramePaint.setColorFilter(filter);
        // The live picture wears the same frost and even-out, after its blur.
        if (mLivePicture != null && mLiveDrawable == mLivePicture.drawable()) {
            mLiveDrawable.setColorFilter(filter);
        }
    }

    /** The filter the frame is drawn through right now, for tests. */
    @Nullable ColorFilter frameFilterForTest() {
        return mFramePaint.getColorFilter();
    }

    /** The even-out matrix last asked of the veil source, or null. */
    @Nullable private android.graphics.ColorMatrix mEvenOut;

    /** The source's generation as of the last refresh; see {@link PaneSurfaceStyle#paneGlassGeneration}. */
    private int mVeilGeneration;

    /** True when the source says its answers may have changed since this slab last asked. */
    private boolean veilGenerationMoved() {
        return mVeilSource.paneGlassGeneration() != mVeilGeneration;
    }

    private boolean refreshVeil() {
        boolean moved = refreshVeilNow();
        // Read after asking: asking may itself measure the pane and move the generation.
        if (mVeilSource != null) mVeilGeneration = mVeilSource.paneGlassGeneration();
        return moved;
    }

    private boolean refreshVeilNow() {
        int veil = android.graphics.Color.TRANSPARENT;
        android.graphics.ColorMatrix evenOut = null;
        if (mVeilSource != null && getWidth() > 0 && getHeight() > 0) {
            restingOriginOnScreen(mVeilLocation, mVeilRootLocation);
            mVeilRect.set(mVeilLocation[0], mVeilLocation[1],
                mVeilLocation[0] + getWidth(), mVeilLocation[1] + getHeight());
            veil = mVeilSource.paneGlassVeil(mVeilRect, this);
            evenOut = mVeilSource.paneGlassEvenOut(mVeilRect, this);
        } else {
            mVeilRect.setEmpty();
            // No source: a matrix set by hand (setEvenOut) stands.
            if (mVeilSource == null) evenOut = mEvenOut;
        }
        boolean evenOutMoved = !java.util.Arrays.equals(
            evenOut == null ? null : evenOut.getArray(), mEvenOut == null ? null : mEvenOut.getArray());
        if (evenOutMoved) {
            mEvenOut = evenOut;
            applyFrameFilter(mFilterKeptBrightness);
        }
        if (veil == mVeilColor) return evenOutMoved;
        mVeilColor = veil;
        return true;
    }

    /**
     * Where this slab rests on screen: the laid-out position, without the wall page's slide and
     * without any motion an owner published ({@link GlassAnchor#setMotion}: a window sliding in,
     * a FLIP move). The veil and the even-out matrix belong to the resting rect, so a slide asks
     * once and draws with that answer on every frame, rather than treating each position as a new
     * pane and sampling the wallpaper for it.
     */
    private void restingOriginOnScreen(@NonNull int[] out, @NonNull int[] rootScratch) {
        float x = 0f;
        float y = 0f;
        android.view.View current = this;
        while (true) {
            x += current.getLeft();
            y += current.getTop();
            android.view.ViewParent parent = current.getParent();
            if (!(parent instanceof android.view.View)) break;
            android.view.View parentView = (android.view.View) parent;
            x -= parentView.getScrollX();
            y -= parentView.getScrollY();
            current = parentView;
        }
        current.getLocationOnScreen(rootScratch);
        out[0] = Math.round(x) + rootScratch[0];
        out[1] = Math.round(y) + rootScratch[1];
    }

    /**
     * A slab shown by a window switch is asked for its veil and even-out matrix as soon as it is
     * laid out, so its first drawn frame already wears the matrix its pane band has.
     */
    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        android.os.Trace.beginSection("Pane.glass.layout");
        try {
            onLayoutImpl(changed, left, top, right, bottom);
        } finally {
            android.os.Trace.endSection();
        }
    }

    private boolean mVeilHeld;

    /**
     * Hold the veil while a gesture moves this slab: a move or resize alone no longer asks the
     * source for a veil, so the ink is not re-solved per move. A generation move still refreshes
     * at once. Releasing asks once if the slab moved meanwhile. The glass itself keeps tracking.
     */
    public void setVeilHeld(boolean held) {
        if (mVeilHeld == held) return;
        mVeilHeld = held;
        if (!held && mVeilSource != null && mCornerMaskRadiusPx <= 0f
                && getWidth() > 0 && getHeight() > 0
                && (veilRectMoved() || veilGenerationMoved())) {
            refreshVeil();
            invalidate();
        }
    }

    /** True when the veil is due: the generation moved, or the rect did and it is not held. */
    private boolean veilDue() {
        return veilGenerationMoved() || (!mVeilHeld && veilRectMoved());
    }

    private void onLayoutImpl(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (mVeilSource != null && mCornerMaskRadiusPx <= 0f && veilDue()) {
            if (refreshVeil()) invalidate();
        }
    }

    /** True when this slab has moved or resized since its veil was asked for. */
    private boolean veilRectMoved() {
        restingOriginOnScreen(mVeilLocation, mVeilRootLocation);
        return mVeilRect.left != mVeilLocation[0] || mVeilRect.top != mVeilLocation[1]
            || mVeilRect.width() != getWidth() || mVeilRect.height() != getHeight();
    }

    /**
     * Paint only the four corner arcs, and skip the tint and grain.
     *
     * <p>For a page whose content is an opaque surface the system composites outside the view
     * hierarchy — the X display — so no parent clip can round it. The arcs are painted over the
     * surface with what sits behind the page instead, which rounds the page's corners for the
     * same cost as any other draw.
     *
     * @param radiusPx the corner radius to cut, or 0 to go back to painting the whole slab
     */
    public void setCornerMaskRadius(float radiusPx) {
        float resolved = Math.max(0f, radiusPx);
        if (mCornerMaskRadiusPx == resolved) return;
        mCornerMaskRadiusPx = resolved;
        syncRefraction();
        invalidate();
    }

    /**
     * Fancier Glass on this slab: the frame is bent under the rim and lit along it, through
     * {@link GlassRefraction}, at this slab's own corner radius. Null puts the plain draw back —
     * the default mode, and what every phone below API 33 draws whatever it is handed. Idempotent,
     * so every dress may restate it. A corner mask never refracts: it stands in for what is
     * behind the page, which has no rim.
     */
    public void setRefraction(@Nullable GlassRefraction.Look look) {
        if (java.util.Objects.equals(look, mLook)) return;
        mLook = look;
        syncRefraction();
        // Whichever way the draw goes now, its aim has to be written afresh: the program's on
        // first use, the shader's matrix after the program cleared it.
        mAimStale = true;
        invalidate();
    }

    /**
     * A clearer frame of the wallpaper, captured for the very rect the frame was (the cache's
     * one rect at a lower blur), which the bent edge shows in place of the frost under the look's
     * clarity — as {@link com.termux.app.chrome.SharedFrameDrawable#setClearFrame} does. Any
     * resolution; the program is told its pixel size against the frame's. Null, the default,
     * keeps the frost at the edge, and a plain draw ignores it. Idempotent, so every dress may
     * restate it.
     */
    public void setClearFrame(@Nullable Bitmap clearFrame) {
        Bitmap live = clearFrame != null && !clearFrame.isRecycled() ? clearFrame : null;
        if (live == mClearFrame) return;
        mClearFrame = live;
        mClearShader = live == null
            ? null : new BitmapShader(live, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        mSource.storedBound();
        syncClarity();
        invalidate();
    }

    /** The clearer frame this pane draws its edge from, so the blur cache never recycles it under a draw. */
    @Nullable
    public Bitmap heldClearFrame() {
        return mClearFrame;
    }

    /**
     * Whether this slab's stored edge keeps the frost while Live blur is on, as its live route's
     * does ({@link GlassPrograms#setFrostsWhileLive}): a widget's card, which takes either route.
     */
    public void setFrostsWhileLive(boolean frost) {
        // Asked at every wear: only a change of the flag or of Live blur redraws.
        if (!mPrograms.setFrostsWhileLive(frost)) return;
        syncClarity();
        invalidate();
    }

    /** Hands the program the clear frame at its pixel size against the frame's, or nothing. */
    private void syncClarity() {
        mPrograms.setClarity(mFrame, mClearFrame, mClearShader);
    }

    /**
     * Whether the glass answers the slab's pose: every convex look. The concave lens draws none of
     * it, so a slab wearing it asks for no frames to follow a pose it would draw the same through.
     */
    private boolean movesWithPose() {
        GlassRefraction.Look look = mLook;
        return look == null || !look.concave;
    }

    /** True while the frame is drawn through the refraction program rather than plain. */
    public boolean refracts() {
        return mPrograms.drawn();
    }

    /** The refraction look this slab bends with now, or null for none; for tests. */
    @androidx.annotation.VisibleForTesting
    @Nullable GlassRefraction.Look refraction() { return mLook; }

    /**
     * True while this slab's own program draws its outline, the gathered light: it is shown, it
     * has a frame, and that frame is drawn through the program, not plain (no look, a corner mask,
     * a driver that refused the program, Android 12). The pane's resting border yields to it
     * ({@link PaneRim}); every other case keeps the border.
     */
    @Override
    public boolean drawsEdge() {
        return getVisibility() == View.VISIBLE && ((mPrograms.drawn() && mFrame != null
            && !mFrame.isRecycled()) || drawsLive());
    }

    @Override
    public void setOnEdgeChanged(@Nullable Runnable onEdgeChanged) {
        mOnEdgeChanged = onEdgeChanged;
        mEdgeTold = drawsEdge();
    }

    /** Tells the border once {@link #drawsEdge} has moved, so it redraws with or without its line. */
    private void tellEdge() {
        boolean edge = drawsEdge();
        if (edge == mEdgeTold) return;
        mEdgeTold = edge;
        Runnable told = mOnEdgeChanged;
        if (told != null) told.run();
    }

    @Override
    public void setVisibility(int visibility) {
        super.setVisibility(visibility);
        tellEdge();
    }

    /**
     * Points the paints at the program or at the frame's own shader, whichever the look asks for
     * and the phone can run. On every frame change and look change, never per draw: the program
     * captures its input when it is set.
     */
    private void syncRefraction() {
        syncProgram();
        tellEdge();
    }

    private void syncProgram() {
        mLastAimShader = null;
        mSource.storedBound();
        // Tiles keep the look for the live route, but one program on the paint would bend and
        // light the square slab's edge, not the tiles': the stored frame goes on plain.
        boolean plain = mCornerMaskRadiusPx > 0f || mTiles != null;
        if (mPrograms.dress(plain ? null : mLook, getResources().getDisplayMetrics().density,
                mFrameShader, mPreviousFrameShader)) syncClarity();
    }

    /**
     * A finger came down on this slab: its pane's press rig starts to tip it, and the slab follows
     * the pose ({@link #followPose}). The glass itself does not dent: a rigid slab does not deform
     * under a finger, and the dent it once had read as a ripple (the user, 2026-10-20). Nothing on
     * a slab drawn plain.
     */
    public void pressGlass() {
        if (!mPrograms.drawn() || getWidth() <= 0 || getHeight() <= 0) return;
        followPose();
    }

    /** The finger lifted or the gesture went elsewhere: the rig tips back. Safe to repeat. */
    public void releaseGlass() {
        followPose();
    }

    /**
     * A press or a release sets the press rig's tilt moving: ask for frames to follow it again,
     * even where it had held still long enough for the slab to stop asking.
     */
    private void followPose() {
        mPoseStillDraws = 0;
        if (mPrograms.drawn() && !mPose.isRest()) {
            PANEGLASS_POSE.tick();
            postInvalidateOnAnimation();
        }
    }

    @NonNull
    private GlassMotionGate.Gate motionGate() {
        GlassMotionGate.Gate gate = mMotionGate;
        if (gate == null) {
            gate = GlassMotionGate.of(getContext());
            mMotionGate = gate;
        }
        return gate;
    }

    /**
     * The slab's pose now, into {@link #mPose} ({@link GlassPose#read}): the turns of every view on
     * the way up — a Carousel or stack page, the plank's tip, a held border's press, a terminal
     * pane's own press rig on its frame, which the aim leaves out on purpose
     * ({@link GlassAnchor#place}) but which tips the glass all the same — and the scale the page
     * transition gives the page. The gate is asked once, as the slab leaves rest, never per frame;
     * where the glass may not move the slab draws at rest whatever poses it. Walks the tree
     * without allocating.
     *
     * @return true when the slab should draw again next frame to follow its pose
     */
    private boolean readPose() {
        GlassPose next = mPoseNext;
        GlassPose.read(this, next);
        if (next.isRest()) {
            // At rest: the next pose asks the gate afresh.
            mPoseAllowed = POSE_UNASKED;
        } else {
            if (mPoseAllowed == POSE_UNASKED) {
                mPoseAllowed = motionGate().allowed() ? POSE_YES : POSE_NO;
            }
            if (mPoseAllowed == POSE_NO) next.reset();
        }
        boolean moved = !next.same(mPose);
        mPose.set(next);
        if (mPose.isRest()) {
            mPoseStillDraws = 0;
            return false;
        }
        if (moved) mPoseStillDraws = 0;
        else mPoseStillDraws++;
        return mPoseStillDraws < POSE_STILL_DRAWS;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mSlabAim.attach();
        if (mVeilSource == null) return;
        mVeilSource.paneGlassPark(this, false);
        // Asked again only when its rect or the generation moved; else the kept answer stands.
        if (getWidth() > 0 && veilDue() && refreshVeil()) invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        mSlabAim.detach();
        // The pane stops counting but keeps its answer for its return (onAttachedToWindow).
        if (mVeilSource != null) mVeilSource.paneGlassPark(this, true);
        // A slab that comes back starts from rest, never from the pose it left with.
        mPose.reset();
        mPoseAllowed = POSE_UNASKED;
        mPoseStillDraws = 0;
    }

    /** The colour laid over the arcs: the wall's dim over its wallpaper, or a flat colour alone. */
    public void setCornerMaskFallbackColor(int color) {
        if (mCornerMaskFallbackColor == color) return;
        mCornerMaskFallbackColor = color;
        invalidate();
    }

    /**
     * The Starfield's one sky over this slab: on, the wallpaper's blurred stars are taken off the
     * stored frame this slab samples ({@link StarfieldSky#starlight}), in the refraction program
     * or the plain draw alike, before the rim, tint, veil and grain go over it. Never on while the
     * slab shows the live picture ({@link #showsLivePicture}).
     */
    @Override
    public void setStarlessSky(boolean on) {
        if (mStarless == on) return;
        mStarless = on;
        mAimStale = true;
        invalidate();
    }

    /** The starlight ring in {@code frame}'s px, which covers {@code rect} of the screen; 0 when off. */
    private float starRingIn(@NonNull Bitmap frame, @Nullable Rect rect) {
        if (!mStarless) return 0f;
        return StarfieldSky.ringInFrame(getRootView().getHeight(), frame.getHeight(),
            rect == null || rect.height() <= 0 ? frame.getHeight() : rect.height());
    }

    /** {@link StarfieldSky#GLASS_SMOOTH_PX} in {@code frame}'s px, as {@link #starRingIn}. */
    private static float starSmoothIn(@NonNull Bitmap frame, @Nullable Rect rect) {
        return StarfieldSky.smoothInFrame(frame.getHeight(),
            rect == null || rect.height() <= 0 ? frame.getHeight() : rect.height());
    }

    /**
     * Re-aim on the next draw; call after this slab has moved in a way its own frame cannot see
     * (a float dragged by its container's params, a FLIP move). A page's slide, sink or tilt and the
     * wallpaper's pan need no call: the glass service sees them on every drawn frame ({@link SlabAim}).
     */
    public void invalidateGlassPosition() {
        mAimStale = true;
        invalidate();
    }

    /** Whose glass this slab is, for the glass service's place: a window's until told otherwise. */
    public void wearAs(@NonNull com.termux.app.look.Wearer wearer) {
        mSlabAim.wearAs(wearer);
    }

    /**
     * Follow the wallpaper's parallax: the frame is sampled {@code parallax.offsetPx()} further
     * along on every draw. Null stops following. Whoever moves the offset invalidates this view;
     * the draw itself notices the change and re-aims.
     */
    public void setParallax(@Nullable WallpaperParallax parallax) {
        if (mParallax == parallax) return;
        mParallax = parallax;
        mSlabAim.setParallax(parallax);
        invalidateGlassPosition();
    }

    /** A new live scene frame is out: draw it. */
    @Override
    public void invalidateLive() {
        invalidate();
    }

    /** The frame this pane is drawing, so the blur cache never recycles it under a draw. */
    @Nullable
    public Bitmap heldFrame() {
        return mFrame;
    }

    /**
     * The frame a crossfade is still fading out of, so the blur cache never recycles it mid-fade —
     * null once the fade has landed on {@link #heldFrame()} alone, or when the last swap never
     * crossfaded at all.
     */
    @Nullable
    public Bitmap fadingFrame() {
        return mGlide.gliding() || !mCrossfade.isFinished() ? mPreviousFrame : null;
    }

    @Override
    public void invalidateGlide() {
        invalidate();
    }

    /**
     * One step of a slide's glide, before this draw picks its frame
     * ({@link com.termux.app.chrome.FrameGlide#step}): a glide that starts puts the rest's frame
     * over the one shown, one that turns swaps the frame over it, one that lands or is let go
     * carries on as a timed fade from where it stood.
     */
    private void stepGlide() {
        boolean was = mGlide.gliding();
        int step = mGlide.step(was ? mPreviousFrame : mFrame);
        if (step != com.termux.app.chrome.FrameGlide.NONE && com.termux.app.chrome.MotionLog.enabled) {
            com.termux.app.chrome.MotionLog.log("glass", "s=" + com.termux.app.chrome.MotionLog.surfaceName(this)
                + " r=slab-glide step=" + step + " to=" + com.termux.app.chrome.MotionLog.tag(mGlide.target())
                + " at=" + mGlide.weight());
        }
        if (step == com.termux.app.chrome.FrameGlide.START) {
            Bitmap target = mGlide.target();
            if (target == null) return;
            if (!was) {
                mPreviousFrame = mFrame;
                mPreviousFrameShader = mFrameShader;
            }
            mCrossfade.cancel();
            mFrame = target;
            mFrameShader = new BitmapShader(target, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            mFramePaint.setShader(mFrameShader);
            syncRefraction();
            mAimStale = true;
        } else if (step == com.termux.app.chrome.FrameGlide.LAND) {
            // At rest away from the base: the rest of the way on the clock, from where the slide
            // left it, or at once under Reduce motion.
            if (!com.termux.app.ReducedMotion.isEnabled(getContext())) {
                mCrossfade.startAt(mGlide.weight());
            } else {
                mCrossfade.cancel();
            }
        } else if (step == com.termux.app.chrome.FrameGlide.LOSE) {
            Bitmap base = mPreviousFrame;
            if (base == null || base.isRecycled()) {
                mCrossfade.cancel();
                return;
            }
            // Back to the base, fading out of the frame that was gliding in, from where it stood.
            mPreviousFrame = mFrame;
            mPreviousFrameShader = mFrameShader;
            mFrame = base;
            mFrameShader = new BitmapShader(base, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            mFramePaint.setShader(mFrameShader);
            if (!com.termux.app.ReducedMotion.isEnabled(getContext())) {
                mCrossfade.startAt(1f - mGlide.weight());
            } else {
                mCrossfade.cancel();
            }
            syncRefraction();
            mAimStale = true;
        }
    }


    /**
     * True when this draw is a software canvas (the window-switch card is one) and the slab wears
     * a refraction program: AGSL needs the GPU, so the card shows the slab as the plain frosted
     * frame instead of leaving the frame out, which left the departing pane bare.
     */
    static boolean drawsPlainOnSoftware(boolean hasProgram, boolean hardwareCanvas) {
        return drawsPlainOnSoftware(hasProgram, hardwareCanvas, false);
    }

    /**
     * {@link #drawsPlainOnSoftware(boolean, boolean)} for a frame that may be held in GPU memory:
     * a software canvas cannot draw a {@code HARDWARE} frame at all, so with or without a program
     * it takes the plain draw, which reads the frame's software sampling copy.
     */
    static boolean drawsPlainOnSoftware(boolean hasProgram, boolean hardwareCanvas,
                                        boolean hardwareFrame) {
        return !hardwareCanvas && (hasProgram || hardwareFrame);
    }

    private static boolean isHardware(@Nullable Bitmap bitmap) {
        return bitmap != null && bitmap.getConfig() == Bitmap.Config.HARDWARE;
    }

    /** Whether the frame is drawn through its own paint: on the GPU always, else only plain and software. */
    static boolean drawsOnPaint(boolean hasProgram, boolean hardwareCanvas, boolean hardwareFrame) {
        return hardwareCanvas || (!hasProgram && !hardwareFrame);
    }

    @Nullable private BitmapShader mSoftShader;
    @Nullable private Bitmap mSoftShaderFrame;
    private final Paint mSoftPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Matrix mSoftMatrix = new Matrix();

    /** The frame through the frost and even-out filter, aimed as the plain draw aims it. */
    private void drawFramePlain(@NonNull Canvas canvas, int width, int height,
                                @Nullable Bitmap frame, @Nullable Rect frameRect,
                                float parallaxPx, float parallaxYPx) {
        if (frame == null) return;
        // A HARDWARE frame is drawn from its small software copy, scaled back up to the frame.
        Bitmap readable = com.termux.app.chrome.HardwareFrame.readable(frame);
        if (readable == null) return;
        if (mSoftShader == null || mSoftShaderFrame != readable) {
            mSoftShader = new BitmapShader(readable, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            mSoftShaderFrame = readable;
        }
        GlassAnchor.place(this, mPlacement);
        mAim.set(mPlacement.toScreen, frameRect, frame.getWidth(), frame.getHeight(), parallaxPx,
            parallaxYPx);
        mAim.shaderMatrix(mSoftMatrix);
        if (readable != frame) {
            mSoftMatrix.preScale(frame.getWidth() / (float) readable.getWidth(),
                frame.getHeight() / (float) readable.getHeight());
        }
        mSoftShader.setLocalMatrix(mSoftMatrix);
        mSoftPaint.setShader(mSoftShader);
        mSoftPaint.setColorFilter(GlassFilters.undimmed(
            GlassFilters.withEvenOut(mEvenOut, mFrostFilter), mPlacement.keptBrightness));
        canvas.drawRect(0f, 0f, width, height, mSoftPaint);
    }

    // DIAG(slab-route): the route each slab draws, logged once per change; reverted before merge.
    private int mDiagRoute = -1;

    private void diagRoute(boolean live, @NonNull Canvas canvas) {
        LivePicture picture = mLivePicture;
        int pageLayer = -1;
        android.view.View current = this;
        while (current.getParent() instanceof android.view.View) {
            android.view.View parent = (android.view.View) current.getParent();
            if (parent instanceof com.termux.app.wall.PaneWallLayout) {
                pageLayer = current.getLayerType();
                break;
            }
            current = parent;
        }
        int route = (live ? 1 : 0) | (drawsLive() ? 2 : 0) | (picture != null ? 4 : 0)
            | (picture != null && picture.released() ? 8 : 0)
            | (picture != null && picture.ready() ? 16 : 0)
            | (mFrame != null && !mFrame.isRecycled() ? 32 : 0)
            | (canvas.isHardwareAccelerated() ? 64 : 0)
            | (canvas instanceof android.graphics.RecordingCanvas ? 128 : 0)
            | ((pageLayer + 1) << 8)
            | (LiveSceneFrame.current() != null ? 1 << 12 : 0)
            | (mLook != null ? 1 << 13 : 0);
        if (route == mDiagRoute) return;
        mDiagRoute = route;
        com.termux.app.chrome.MotionLog.log("slab-route", "id=" + Integer.toHexString(
            System.identityHashCode(this)) + " w=" + getWidth() + " live=" + live
            + " drawsLive=" + drawsLive() + " pic=" + (picture != null) + " released="
            + (picture != null && picture.released()) + " ready="
            + (picture != null && picture.ready()) + " frame=" + (mFrame != null)
            + " hw=" + canvas.isHardwareAccelerated() + " recording="
            + (canvas instanceof android.graphics.RecordingCanvas) + " pageLayer=" + pageLayer
            + " scene=" + (LiveSceneFrame.current() != null) + " look=" + (mLook != null));
    }

    /**
     * Whether the frame is left out of this draw: the live scene frame is a hardware bitmap,
     * which a software canvas (the departure card's) refuses. Pure.
     */
    static boolean skipsFrame(boolean liveFrame, boolean hardwareCanvas) {
        return liveFrame && !hardwareCanvas;
    }

    /**
     * Whether the departure card's software canvas draws the scene's live frame plain through the
     * slab's own filter (the even-out matrix is what makes the pane at rest darker than the raw
     * wallpaper): a slab, not a corner mask, whose frame has a software-readable copy. Pure.
     */
    static boolean drawsSceneFramePlain(boolean liveFrame, boolean hardwareCanvas,
                                        boolean cornerMask, boolean readable) {
        return skipsFrame(liveFrame, hardwareCanvas) && !cornerMask && readable;
    }

    /** What goes over the frame: tint, veil, grain, rim; the corner mask's own colour instead. */
    private void drawDressing(@NonNull Canvas canvas, int width, int height, boolean live) {
        // A corner mask stands in for what is behind the page, so it takes neither the pane
        // tint nor the grain: those belong to a pane's own slab, and the page has none. It takes
        // the wall's own colour over the frame - the dim the root wears - or alone.
        if (mCornerMaskRadiusPx > 0f) {
            if (android.graphics.Color.alpha(mCornerMaskFallbackColor) > 0) {
                mTintPaint.setColor(mCornerMaskFallbackColor);
                canvas.drawRect(0f, 0f, width, height, mTintPaint);
            }
        } else {
            if (android.graphics.Color.alpha(mTintColor) > 0) {
                mTintPaint.setColor(mTintColor);
                canvas.drawRect(0f, 0f, width, height, mTintPaint);
            }
            // A pane that moved or resized (a split, a divider drag, the keyboard) re-asks for its
            // veil here: none of those re-dress it, and the veil is memoised per rect, so a pane
            // that did not move costs one walk up the tree.
            if (android.graphics.Color.alpha(mVeilColor) > 0) {
                mTintPaint.setColor(mVeilColor);
                canvas.drawRect(0f, 0f, width, height, mTintPaint);
            }
            if (mGrain != null) {
                mGrain.setBounds(0, 0, width, height);
                mGrain.draw(canvas);
            }
            // The slab's program draws its own rim when it draws the edge; the stroke is the
            // fallback for a slab with no program (software canvas, API < 33, refraction off).
            if (mRim != null && !drawsEdge()) {
                mRim.setBounds(0, 0, width, height);
                mRim.draw(canvas);
            }
            // Tiles on the live route light their own edges; on the stored frame, drawn plain,
            // each wears the rim at its own corner.
            Drawable[] tileRims = mTileRims;
            float[] tiles = mTiles;
            if (!live && tileRims != null && tiles != null) {
                for (int i = 0; i < tileRims.length; i++) {
                    Drawable rim = tileRims[i];
                    if (rim == null) continue;
                    rim.setBounds(Math.round(tiles[4 * i]), Math.round(tiles[4 * i + 1]),
                        Math.round(tiles[4 * i + 2]), Math.round(tiles[4 * i + 3]));
                    rim.draw(canvas);
                }
            }
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0) return;
        // Before the frame is drawn, so a pane moved or newly shown draws its first frame with
        // the even-out matrix its rect already has.
        if (mCornerMaskRadiusPx <= 0f && mVeilSource != null && veilDue()) {
            refreshVeil();
        }
        int save = canvas.save();
        if (mCornerMaskRadiusPx > 0f) {
            // Everything outside the rounded page, which is exactly the four arcs: the round
            // page clipped out, which the GPU does by itself, where the arcs as one path were
            // drawn into a page-sized mask on the CPU every frame.
            canvas.clipRect(0f, 0f, width, height);
            canvas.clipOutPath(cornerMaskPath(width, height));
        } else if (mRadiusPx > 0f) {
            mClipRect.set(0f, 0f, width, height);
            canvas.clipRect(mClipRect);   // the round clip is the parent frame's; this bounds ours
        }
        // A software canvas refuses a RuntimeShader (a RealtimeBlurView capturing the window is
        // one), so the refracted frame sits that pass out; it only feeds another view's blur.
        LiveSceneFrame.Frame liveFrame = LiveSceneFrame.current();
        // One source for this draw: the live picture where its node can be drawn, else the scene's
        // live frame, else the stored frame.
        GlassSource source = mSource;
        float storedParallax = mParallax == null ? 0f : mParallax.offsetPx();
        float storedParallaxY = mParallax == null ? 0f : mParallax.offsetYPx();
        boolean liveHere = showsLiveHere();
        boolean liveShown = liveHere && canvas instanceof android.graphics.RecordingCanvas;
        // Only a GPU draw of the stored frame glides: a software pass (a window capture), a live
        // picture and a scene's live frame leave the glide as it stands.
        if (!liveHere && liveFrame == null && mFrame != null && canvas.isHardwareAccelerated()) {
            com.termux.app.chrome.FrameGlide.noteDrawn(this);
            stepGlide();
        }
        // Under the Starfield (starless, or already read as live) the binder's one-sky answer
        // must follow the picture shown: a change since its last read costs one more frame.
        if ((mStarless || mSkyReadLive) && liveHere != mSkyReadLive
                && canvas.isHardwareAccelerated()) {
            mSkyReadLive = liveHere;
            postInvalidateOnAnimation();
        }
        int kind = source.select(liveShown, liveFrame, mFrame, mFrameShader, mFrameRect,
            storedParallax, storedParallaxY);
        // The live frame is a hardware bitmap, which a software canvas refuses outright.
        if (kind == GlassSource.SCENE && skipsFrame(true, canvas.isHardwareAccelerated())) {
            // Only the frame sits out: the tint, veil, grain and rim still go over the ground the
            // departure card painted, so the card is as dark as the pane it replaces. The frame
            // goes under them plain, through the slab's own filter, aimed as the live frame is.
            // The live frame's software copy, the one the departure card's ground was drawn from.
            Bitmap liveReadable = LiveSceneFrame.readable(liveFrame);
            if (mFrame != null && !mFrame.isRecycled() && mFrameShader != null
                    && drawsSceneFramePlain(true, false, mCornerMaskRadiusPx > 0f,
                        liveReadable != null)) {
                drawFramePlain(canvas, width, height, liveReadable, LiveSceneFrame.rect(), 0f, 0f);
            }
            drawDressing(canvas, width, height, false);
            canvas.restoreToCount(save);
            return;
        }
        // The scene went off: the still frame goes back on the paint.
        if (kind != GlassSource.SCENE && source.takeRebind()) syncRefraction();
        // Live blur: what is beneath, bent, in place of the frame; the layers below go on top.
        boolean live = kind == GlassSource.LIVE && drawLive(canvas, width, height);
        if (kind == GlassSource.LIVE && !live) {
            // The phone refused the live effect: the frame this slab holds instead. A second
            // select, with liveShown false, overwrites the first one's kind and fields.
            kind = source.select(false, liveFrame, mFrame, mFrameShader, mFrameRect, storedParallax,
                storedParallaxY);
        }
        if (com.termux.app.chrome.MotionLog.enabled) diagRoute(live, canvas); // DIAG(slab-route)
        if (!live) retireLiveNode(canvas);
        // Any frame the paint may sample held in GPU memory keeps a software canvas off the paint.
        boolean hardwareFrame = isHardware(mFrame) || isHardware(mPreviousFrame)
            || isHardware(mClearFrame);
        if (!live && mFrame != null && !mFrame.isRecycled() && mFrameShader != null
                && drawsPlainOnSoftware(mPrograms.drawn(), canvas.isHardwareAccelerated(),
                    hardwareFrame)) {
            drawFramePlain(canvas, width, height, mFrame, mFrameRect, storedParallax,
                storedParallaxY);
        }
        if (!live && mFrame != null && !mFrame.isRecycled() && mFrameShader != null
                && drawsOnPaint(mPrograms.drawn(), canvas.isHardwareAccelerated(),
                    hardwareFrame)) {
            // The selected frame: the stored one, or the wallpaper scene's live frame, one shader
            // shared by every surface, so its matrix is re-aimed on every draw. Only the stored
            // frame pans and crossfades.
            BitmapShader aimShader = source.shader();
            Bitmap aimFrame = source.bitmap();
            Rect aimRect = source.rect();
            if (kind == GlassSource.SCENE) {
                if (source.takeRebind()) {
                    if (!mPrograms.rebind(aimShader)) mFramePaint.setShader(aimShader);
                }
                mAimStale = true;
                LiveSceneFrame.noteDrawn(this);
            }
            // Where this slab is on screen through its page's slide, sink and tilt: the frame is
            // aimed past all of it, so the wallpaper in the slab stays where the wallpaper behind
            // the wall is. The parallax carries the wallpaper to the left under it.
            GlassAnchor.place(this, mPlacement);
            // The sink dims the page's layer, this slab with it; the wallpaper behind does not
            // darken, so the frame is lifted by as much as the layer will take away.
            int kept = mPlacement.keptBrightness;
            if (kept != mFilterKeptBrightness) {
                mFilterKeptBrightness = kept;
                applyFrameFilter(kept);
            }
            float parallax = source.parallaxPx();
            float parallaxY = source.parallaxYPx();
            float rectRadius = slabRadiusPx(mRadiusPx, mCapRadius, width, height);
            boolean drawn = mPrograms.drawn();
            if (drawn && movesWithPose()) {
                // The page's pose, never its speed: a turn or a scale changes the glass as it
                // would change a real slab; a slide changes nothing. At rest it asks for no
                // frames and the program draws the rest look.
                if (readPose()) {
                    PANEGLASS_POSE.tick();
                    postInvalidateOnAnimation();
                }
                mPrograms.pose(mPose);
            }
            if (mAimStale || aimShader != mLastAimShader || !mPlacement.toScreen.equals(mLastToScreen)
                || width != mLastWidth || height != mLastHeight || parallax != mLastParallax
                || parallaxY != mLastParallaxY || rectRadius != mLastRectRadius) {
                mAimStale = false;
                mLastRectRadius = rectRadius;
                mLastToScreen.set(mPlacement.toScreen);
                mLastWidth = width;
                mLastHeight = height;
                mLastParallax = parallax;
                mLastParallaxY = parallaxY;
                mLastAimShader = aimShader;
                mAim.set(mPlacement.toScreen, aimRect, aimFrame.getWidth(), aimFrame.getHeight(),
                    parallax, parallaxY);
                float[] aim = mAim.scaleOffset;
                if (drawn) {
                    // The same aim, as the slab's own: the program samples the frame by its own
                    // pixels, and the rim runs along this slab's own rounded rect, so the bend and
                    // the light move with the page while the wallpaper they bend stays put. The
                    // picture it crossfades from stands on the same slab.
                    mPrograms.aim(aim, aimFrame.getWidth(), aimFrame.getHeight(), mAim.local);
                    mPrograms.rect(0f, 0f, width, height, rectRadius);
                    mPrograms.starless(starRingIn(aimFrame, aimRect), starSmoothIn(aimFrame, aimRect));
                    if (!mPrograms.crossfading() && mPreviousFrameShader != null) {
                        // No program for the retiring frame: it fades out drawn plain.
                        mAim.shaderMatrix(mFrameMatrix);
                        mPreviousFrameShader.setLocalMatrix(mFrameMatrix);
                    }
                } else {
                    mAim.shaderMatrix(mFrameMatrix);
                    aimShader.setLocalMatrix(mFrameMatrix);
                    // The retired frame shares this pane's rect and, always, the current frame's
                    // own size — both are full captures of the same radius — so the same matrix
                    // aims it.
                    if (mPreviousFrameShader != null) mPreviousFrameShader.setLocalMatrix(mFrameMatrix);
                }
            }
            boolean gliding = mGlide.gliding();
            float progress = gliding ? mGlide.weight() : mCrossfade.progress();
            boolean fading = source.crossfades() && progress < 1f && mPreviousFrame != null
                && !mPreviousFrame.isRecycled()
                && mPreviousFrameShader != null
                && mPreviousFrame.getWidth() == mFrame.getWidth()
                && mPreviousFrame.getHeight() == mFrame.getHeight();
            if (fading) {
                if (!drawn || !mPrograms.crossfading()) {
                    mPreviousFramePaint.setShader(mPreviousFrameShader);
                }
                mPreviousFramePaint.setAlpha(255);
                canvas.drawRect(0f, 0f, width, height, mPreviousFramePaint);
                mFramePaint.setAlpha(Math.round(255f * progress));
                canvas.drawRect(0f, 0f, width, height, mFramePaint);
                PANEGLASS_CROSSFADE.tick();
                // A glide is drawn again as the slide moves (FrameGlide.moved), a fade by the clock.
                if (!gliding) postInvalidateOnAnimation();
            } else {
                // A glide that has come all the way keeps its base until its frame is served.
                if (!gliding) {
                    mPreviousFrame = null;
                    mPreviousFrameShader = null;
                    mPrograms.endCrossfade();
                }
                mFramePaint.setAlpha(255);
                Paint framePaint = mFramePaint;
                if (!drawn && mStarless) {
                    // Drawn plain: the frame goes through the starless program, aimed as it is.
                    StarlessFrame starless = mStarlessFrame;
                    if (starless == null) mStarlessFrame = starless = new StarlessFrame();
                    Paint starlessPaint = starless.paint(aimShader, aimFrame.getWidth(),
                        aimFrame.getHeight(), mFrameMatrix,
                        starRingIn(aimFrame, aimRect), starSmoothIn(aimFrame, aimRect), mFramePaint);
                    if (starlessPaint != null) framePaint = starlessPaint;
                }
                canvas.drawRect(0f, 0f, width, height, framePaint);
            }
        }
        drawDressing(canvas, width, height, live);
        canvas.restoreToCount(save);
    }
    /** The radius the programs' rect is drawn at, at this slab's present size. For tests. */
    float rectRadiusPx() {
        return slabRadiusPx(mRadiusPx, mCapRadius, getWidth(), getHeight());
    }

    /**
     * The corner the slab's rect is lit at: {@code radiusPx} held to {@code width} by
     * {@code height} as the frame's clip holds it when {@code capRadius}, else as given.
     */
    static float slabRadiusPx(float radiusPx, boolean capRadius, int width, int height) {
        return capRadius ? PaneShape.radiusForBounds(radiusPx, width, height) : radiusPx;
    }

    /**
     * The corners' clip: the round page, clipped out. Rebuilt only when the size or the radius changes, never per draw.
     */
    @NonNull
    private android.graphics.Path cornerMaskPath(int width, int height) {
        if (mCornerMaskPath != null && mCornerMaskWidth == width && mCornerMaskHeight == height
            && mCornerMaskPathRadius == mCornerMaskRadiusPx) {
            return mCornerMaskPath;
        }
        float radius = PaneShape.radiusForBounds(mCornerMaskRadiusPx, width, height);
        android.graphics.Path path = mCornerMaskPath == null
            ? new android.graphics.Path() : mCornerMaskPath;
        path.reset();
        path.addRoundRect(0f, 0f, width, height, radius, radius,
            android.graphics.Path.Direction.CW);
        mCornerMaskPath = path;
        mCornerMaskWidth = width;
        mCornerMaskHeight = height;
        mCornerMaskPathRadius = mCornerMaskRadiusPx;
        return path;
    }

    /**
     * This view's position on screen as laid out, ignoring every transform on the way up but one:
     * the wall page's slide, returned separately — the anchor every glass surface shares, see
     * {@link GlassAnchor#layoutOriginOnScreen}.
     *
     * @return the wall page's translation on the way up, in px; 0 off the wall
     */
    // Package-private so the regression test can pin it directly.
    float layoutOriginOnScreen(@NonNull int[] out) {
        return GlassAnchor.layoutOriginOnScreen(this, out, mRootLocation);
    }

}
