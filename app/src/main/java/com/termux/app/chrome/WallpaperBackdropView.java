package com.termux.app.chrome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Picture;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.wallpaper.LayeredPhotoPictures;
import com.termux.app.chrome.wallpaper.SubjectPaint;
import com.termux.app.chrome.wallpaper.BehindScene;
import com.termux.app.things.ResizeBracket;
import com.termux.app.wall.BehindBox;

/**
 * The wallpaper the launcher draws for itself, behind every surface.
 *
 * <p>It paints the radius-0 wallpaper frame from {@link WallpaperBlurCache} — the same frame every
 * glass crop is cut from — at the rect it was captured for, then the wall's dim over it. Because
 * backdrop and glass are one picture at one offset, the ROM's own composite zoom stops mattering;
 * see {@link WallpaperBackdropPolicy}.</p>
 *
 * <p>The frame's rect is the decor's, which reaches under the transparent system bars, so the view
 * deliberately paints outside its own bounds — the same thing the status glass does with a negative
 * translation, and for the same reason. Both rely on the no-clip chain the edge-to-edge layout sets
 * up ({@code clipChildren=false} on the root and the terminal container).</p>
 *
 * <p>A frame is handed in when one lands, and the view is re-recorded then. A page sliding over
 * it does not touch this view unless the wallpaper pans: with a managed wallpaper the captured
 * frame is wider than the screen ({@link WallpaperParallax}) and the wall's owner moves the
 * shared offset and invalidates this view per frame of the slide, which draws the same bitmap
 * that much further left — a translate, never a new frame.</p>
 *
 * <p>A Layered photo ({@link #setLayeredPictures}) adds a patch of its filled background and the
 * subject mask, both over the subject's bounds. At rest on the home view the layers add up to
 * exactly the frame, so the frame alone is drawn, as for any photo. While the layer policy puts
 * them off their rest ({@link #setLayerOffsets}) the background is the frame with the patch over
 * the subject's place, both at the background's offset; then {@link #drawBetweenLayers}; then the
 * subject: the frame itself through the mask, one rect over the subject's bounds with a shader
 * that composes the frame with the mask (no offscreen layer), at the subject's offset; then the
 * dim. Per frame of a slide that is the frame, the patch's rect and the subject's rect: three
 * draws, nothing allocated. Glass does not read this view: it samples the stored frame at the pan,
 * which the blur cache re-cuts from the composed picture when the row rests where the layers part
 * (ticket 473); radius 0, this view's own frame, always stays the photo.</p>
 */
public final class WallpaperBackdropView extends View {

    @Nullable private Bitmap mFrame;
    /** The wallpaper's live x-offset, read at draw time; null while nothing pans. */
    @Nullable private WallpaperParallax mParallax;
    /**
     * The frame {@link #mFrame} is fading in from, drawn underneath it while {@link #mCrossfade}
     * has not reached 1. Held (not recycled) here through the fade so a scan for what is still on
     * screen — {@code isFrameInUse} — keeps finding it exactly where {@link #heldFrame()} answers.
     */
    @Nullable private Bitmap mPreviousFrame;
    @NonNull private final FrameCrossfade mCrossfade = new FrameCrossfade();
    /** The screen rect {@link #mFrame} was captured for; empty while no frame is held. */
    @NonNull private final Rect mFrameRect = new Rect();
    /** {@link #mFrameRect} in this view's own coordinates. Reused; never allocated in a draw. */
    @NonNull private final Rect mDest = new Rect();
    /**
     * Where the cut last asked for goes: {@link #mDest}, but while a frame stands in for it
     * ({@link #standsInFor}). What stands behind is placed by it: its scene is that cut's.
     */
    @NonNull private final Rect mAskedRect = new Rect();
    @NonNull private final Rect mAskedDest = new Rect();
    @NonNull private final Paint mFramePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    @NonNull private final Paint mDimPaint = new Paint();
    @NonNull private final int[] mLocation = new int[2];
    @NonNull private final int[] mRootScratch = new int[2];
    private int mDimColor = Color.TRANSPARENT;

    /** The Layered photo's pictures, or null for a plain photo. Owned by LayeredPhotoWallpaper. */
    @Nullable private LayeredPhotoPictures mLayers;
    /**
     * A front edit mode has just cut, drawn as the subject's matte in place of {@link #mLayers}'
     * own until the pictures made for it arrive ({@link #setLayeredPictures} lets it go). Null for none.
     */
    @Nullable private LayeredPhotoPictures.LiveMatte mLive;
    /**
     * The layer policy's offsets, added to the pan in its direction (x) and down the screen (y);
     * all zero at rest.
     */
    private float mBackgroundX, mBackgroundY, mSubjectX, mSubjectY;
    /** The frame through the mask; rebuilt when the frame, the pictures or the rect change. */
    @NonNull private final Paint mSubjectPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    /** {@link LayeredPhotoPictures#subjectBounds} in this view's coordinates: where the patch goes. */
    @NonNull private final Rect mPatchRect = new Rect();
    /** Where the subject is drawn: the patch's rect, and a live matte's reach past it. */
    @NonNull private final Rect mSubjectRect = new Rect();
    @NonNull private final Matrix mFrameShaderMatrix = new Matrix();
    @NonNull private final Matrix mMaskShaderMatrix = new Matrix();
    @NonNull private final Matrix mPlateShaderMatrix = new Matrix();
    /** Makes {@link #mSubjectPaint}'s shader, edge unmixed where the system can. */
    @NonNull private final SubjectPaint mSubjectShaders = new SubjectPaint();
    /** The frame {@link #mSubjectPaint} was built for, so a new frame rebuilds it. */
    @Nullable private Bitmap mSubjectPaintFrame;

    /** Where the widget behind the subject stands, or null for none (ADR 0064). */
    @Nullable private BehindScene mBehind;
    /** The widget's newest picture ({@code BehindLayer}), or null while there is none. */
    @Nullable private Picture mBehindPicture;
    /** {@link BehindScene#boxInto}'s answer in this view's coordinates. Reused. */
    @NonNull private final RectF mBehindBox = new RectF();
    @NonNull private final float[] mBehindBoxScratch = new float[BehindBox.BOX_SIZE];
    /** The layer policy's offset for what stands behind (x added to the pan, y down the screen) and its alpha. */
    private float mBehindX, mBehindY;
    private float mBehindAlpha = 1f;

    public WallpaperBackdropView(@NonNull Context context) {
        super(context);
        init();
    }

    public WallpaperBackdropView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        setWillNotDraw(false);
        mDimPaint.setStyle(Paint.Style.FILL);
        // Nothing captured yet: the system wallpaper shows through, rather than a black window.
        setVisibility(INVISIBLE);
    }

    /**
     * {@link #showFrame(Bitmap, Rect, int, boolean)} without a crossfade — every swap this makes
     * lands outright, which is what a pending capture, a rotation and every caller that predates
     * the wallpaper crossfade all still want.
     */
    public void showFrame(@Nullable Bitmap frame, @NonNull Rect frameRect, int dimColor) {
        showFrame(frame, frameRect, dimColor, false);
    }

    /**
     * Shows {@code frame} for {@code frameRect} with {@code dimColor} over it.
     *
     * <p>A null frame means the capture is still on the blur worker. The frame already held then
     * stays up while it was captured for this same rect — the wallpaper may have changed underneath
     * it, but its geometry has not, so the worst it shows is the previous picture for a frame or
     * two instead of the misaligned system one. It stays too when only the cut's margins changed (the
     * room it keeps to pan, which goes with Android's animations): it still covers this screen, and
     * behind it there may be nothing but black. On a screen it does not cover (a rotation, a window
     * that grew) the backdrop goes away until the new frame lands.</p>
     *
     * <p>{@code crossfade} asks for the swap from whatever is up now to {@code frame} to fade over
     * {@link FrameCrossfade#DURATION_MS} instead of landing on the next draw — the caller already
     * knows this frame arrived to replace one a wallpaper change displaced
     * ({@link WallpaperBlurCache#isCrossfadedRadius}), never a rotation or a radius change.</p>
     */
    public void showFrame(@Nullable Bitmap frame, @NonNull Rect frameRect, int dimColor,
                          boolean crossfade) {
        if (frame != null && frame.isRecycled()) frame = null;
        if (frame == null && (mFrame == null || mFrame.isRecycled()
            || !mFrameRect.equals(frameRect) && !standsInFor(frameRect))) {
            hide();
            return;
        }
        mStandsIn = frame == null && !mFrameRect.equals(frameRect);
        if (frame != null && frame != mFrame) {
            if (crossfade && mFrame != null && !mFrame.isRecycled() && mFrameRect.equals(frameRect)) {
                mPreviousFrame = mFrame;
                mCrossfade.start();
            } else {
                mPreviousFrame = null;
                mCrossfade.cancel();
            }
            mFrame = frame;
            mFrameRect.set(frameRect);
        }
        mAskedRect.set(frameRect);
        mDimColor = dimColor;
        mDimPaint.setColor(dimColor);
        updateDestRect();
        setVisibility(VISIBLE);
        invalidate();
    }

    /** The frame held was cut with other margins than the one on its way: it pans no further than it reaches. */
    private boolean mStandsIn;

    /** Whether the frame held covers the screen {@code frameRect} is cut for, the same way up. */
    private boolean standsInFor(@NonNull Rect frameRect) {
        View root = getRootView();
        return mFrameRect.width() > mFrameRect.height() == frameRect.width() > frameRect.height()
            && root.getWidth() > 0 && root.getHeight() > 0
            && mFrameRect.contains(0, 0, root.getWidth(), root.getHeight());
    }

    /**
     * The Layered photo's pictures to draw with the frame, or null for a plain photo. The offsets
     * go back to rest: whoever places the layers sets them again on the next pan.
     */
    public void setLayeredPictures(@Nullable LayeredPhotoPictures layers) {
        if (mLayers == layers) return;
        boolean wasMoved = layersMoved();
        boolean hadLive = mLive != null;
        mLayers = layers;
        mLive = null;
        mBackgroundX = mBackgroundY = mSubjectX = mSubjectY = 0f;
        rebuildSubjectPaint();
        // Only a change on screen asks for a draw: at rest the layers add up to the frame (a
        // live matte that goes may have differed from the one that lands, so it asks too).
        if ((wasMoved || hadLive) && mFrame != null) invalidate();
    }

    /**
     * Draws {@code live} as the subject's matte, over the pictures held now, until new pictures
     * arrive; null goes back to theirs. A front Depth effects cut or tapped, seen at once.
     */
    public void setLiveMatte(@Nullable LayeredPhotoPictures.LiveMatte live) {
        if (mLive == live) return;
        mLive = live;
        rebuildSubjectPaint();
        if (mFrame != null) invalidate();
    }

    /** The pictures this view draws with the frame, or null. */
    @Nullable
    public LayeredPhotoPictures layeredPictures() {
        return mLayers;
    }

    /**
     * Where the layer policy puts the background and the subject now: x is added to the pan (the
     * picture moves that much further left), y moves down the screen. All zero is rest.
     */
    public void setLayerOffsets(float backgroundX, float backgroundY, float subjectX,
                                float subjectY) {
        if (backgroundX == mBackgroundX && backgroundY == mBackgroundY
            && subjectX == mSubjectX && subjectY == mSubjectY) {
            return;
        }
        mBackgroundX = backgroundX;
        mBackgroundY = backgroundY;
        mSubjectX = subjectX;
        mSubjectY = subjectY;
        if (mFrame != null && mLayers != null) invalidate();
    }

    /**
     * The offsets this view draws the layers at, into {@code out} in
     * {@link com.termux.app.wall.LayeredPhotoLayers#answerInto}'s background and subject slots:
     * glass's re-cut names its picture from the same answer (ticket 473's parity test).
     */
    public void copyLayerOffsets(@NonNull float[] out) {
        out[com.termux.app.wall.LayeredPhotoLayers.OUT_BACKGROUND_X] = mBackgroundX;
        out[com.termux.app.wall.LayeredPhotoLayers.OUT_BACKGROUND_Y] = mBackgroundY;
        out[com.termux.app.wall.LayeredPhotoLayers.OUT_SUBJECT_X] = mSubjectX;
        out[com.termux.app.wall.LayeredPhotoLayers.OUT_SUBJECT_Y] = mSubjectY;
    }

    /**
     * The widget to draw between the background and the subject, or null for none: where it stands
     * ({@code scene}) and its newest picture. It is placed in the frame's coordinates
     * ({@link BehindScene#boxInto}), so it pans with the background; with no subject's pictures it
     * draws on top of the photo.
     */
    public void setBehind(@Nullable BehindScene scene, @Nullable Picture picture) {
        boolean samePlace = scene == mBehind || (scene != null && scene.sameAs(mBehind));
        if (samePlace && picture == mBehindPicture) return;
        if (!samePlace) {
            mBehind = scene;
            mBehindX = mBehindY = 0f;
            mBehindAlpha = 1f;
            rebuildBehindBox();
        }
        mBehindPicture = picture;
        if (mFrame != null) invalidate();
    }

    /** Where what stands behind the subject is placed now, or null. */
    @Nullable
    public BehindScene behindScene() {
        return mBehind;
    }

    /** How much of what stands behind the subject shows. For tests. */
    @androidx.annotation.VisibleForTesting
    public float behindAlpha() {
        return mBehindAlpha;
    }

    /** Where the layer policy puts what stands behind: x added to the pan, y down the screen, and its alpha. */
    public void setBehindPlacement(float behindX, float behindY, float behindAlpha) {
        if (behindX == mBehindX && behindY == mBehindY && behindAlpha == mBehindAlpha) return;
        mBehindX = behindX;
        mBehindY = behindY;
        mBehindAlpha = behindAlpha;
        if (mFrame != null && mBehind != null) invalidate();
    }

    /** The widget's box as this view draws it, for the parity test. */
    @androidx.annotation.VisibleForTesting
    @NonNull
    RectF behindBox() {
        return mBehindBox;
    }

    /** Places the widget's box over {@link #mAskedDest}; on a new frame, rect or place, never per draw. */
    private void rebuildBehindBox() {
        BehindScene scene = mBehind;
        if (scene == null || mAskedDest.isEmpty() || scene.frameWidth <= 0 || scene.frameHeight <= 0) {
            mBehindBox.setEmpty();
        } else {
            scene.boxInto(mAskedDest.left, mAskedDest.top, (float) mAskedDest.width() / scene.frameWidth,
                (float) mAskedDest.height() / scene.frameHeight, mBehindBoxScratch);
            mBehindBox.set(mBehindBoxScratch[BehindBox.LEFT], mBehindBoxScratch[BehindBox.TOP],
                mBehindBoxScratch[BehindBox.RIGHT], mBehindBoxScratch[BehindBox.BOTTOM]);
        }
        placeBehindRing();
    }

    /** True while a widget stands behind, has a picture and a box, and is not faded out. */
    private boolean behindShown() {
        return mBehind != null && mBehindPicture != null && !mBehindBox.isEmpty() && mBehindAlpha > 0f;
    }

    /** True while any layer is off its rest. */
    private boolean layersMoved() {
        return mBackgroundX != 0f || mBackgroundY != 0f || mSubjectX != 0f || mSubjectY != 0f;
    }

    /**
     * The dim over the frame, on its own. The wall's ground colour is settled after the pass that
     * dresses the glass, so the opacity sliders would otherwise show a pass late on the backdrop
     * while the root's background under it had already moved.
     */
    /** The dim drawn over the frame now; a live recording of this view carries it. */
    public int dimColor() {
        return getVisibility() == VISIBLE && mFrame != null ? mDimColor : android.graphics.Color.TRANSPARENT;
    }

    public void setDimColor(int dimColor) {
        if (mDimColor == dimColor) return;
        mDimColor = dimColor;
        mDimPaint.setColor(dimColor);
        if (mFrame != null) invalidate();
    }

    /**
     * Follow the wallpaper's parallax: the frame is drawn {@code parallax.offsetPx()} further left
     * on every draw. Null stops following. Whoever moves the offset invalidates this view.
     */
    public void setParallax(@Nullable WallpaperParallax parallax) {
        if (mParallax == parallax) return;
        mParallax = parallax;
        if (mFrame != null) invalidate();
    }

    /** Puts the backdrop away and lets go of its frames, so the cache can recycle them. */
    public void hide() {
        boolean wasShowing = mFrame != null;
        mFrame = null;
        mPreviousFrame = null;
        mCrossfade.cancel();
        mFrameRect.setEmpty();
        mDest.setEmpty();
        mAskedDest.setEmpty();
        rebuildSubjectPaint();
        setVisibility(INVISIBLE);
        if (wasShowing) invalidate();
    }

    /** The frame this view is painting, so the blur cache never recycles it under a draw. */
    @Nullable
    public Bitmap heldFrame() {
        return mFrame;
    }

    /** The screen rect {@link #heldFrame()} was captured for; empty while no frame is held. */
    public void copyHeldFrameRect(@NonNull Rect out) {
        out.set(mFrameRect);
    }

    /**
     * The frame a crossfade is still fading out of, so the blur cache never recycles it mid-fade —
     * null once the fade has landed on {@link #heldFrame()} alone.
     */
    @Nullable
    public Bitmap fadingFrame() {
        return mCrossfade.isFinished() ? null : mPreviousFrame;
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        updateDestRect();
    }

    private void updateDestRect() {
        if (mFrame == null) {
            mDest.setEmpty();
            mAskedDest.setEmpty();
            rebuildSubjectPaint();
            return;
        }
        // The laid-out origin, not getLocationOnScreen: the editor scales the root this view is in,
        // the frame was captured with the root at identity, and a layout pass that lands mid-session
        // would otherwise bake the scale into the rect, with nothing to redo it on exit.
        GlassAnchor.layoutOriginOnScreen(this, mLocation, mRootScratch);
        destFor(mFrameRect, mLocation[0], mLocation[1], mDest);
        destFor(mAskedRect, mLocation[0], mLocation[1], mAskedDest);
        rebuildSubjectPaint();
        rebuildBehindBox();
    }

    /**
     * Builds the subject's paint: the frame and the mask, each mapped onto {@link #mDest} by its
     * shader's matrix, so the frame shows only where the mask is, with the plate behind the
     * subject taken out of its edge where the system can ({@link SubjectPaint}). One draw of one
     * rect per frame of a slide, with no offscreen layer; only rebuilt when the frame, the
     * pictures or the rect change.
     */
    private void rebuildSubjectPaint() {
        LayeredPhotoPictures layers = mLayers;
        Bitmap frame = mFrame;
        if (layers == null || frame == null || frame.isRecycled() || mDest.isEmpty()
            || !layers.usable() || !layers.fitsFrame(frame.getWidth(), frame.getHeight())) {
            mSubjectPaint.setShader(null);
            mSubjectPaintFrame = null;
            mSubjectRect.setEmpty();
            mPatchRect.setEmpty();
            return;
        }
        float scaleX = (float) mDest.width() / frame.getWidth();
        float scaleY = (float) mDest.height() / frame.getHeight();
        mFrameShaderMatrix.setScale(scaleX, scaleY);
        mFrameShaderMatrix.postTranslate(mDest.left, mDest.top);
        LayeredPhotoPictures.LiveMatte live = mLive;
        Bitmap matte = live != null && !live.matte.isRecycled() ? live.matte : layers.mask;
        mMaskShaderMatrix.set(matte == layers.mask ? layers.maskToFrame : live.matteToFrame);
        mMaskShaderMatrix.postConcat(mFrameShaderMatrix);
        Rect bounds = layers.subjectBounds;
        // The plate covers the subject's bounds in the frame's pixels, as the background draws it.
        mPlateShaderMatrix.setScale((float) bounds.width() / Math.max(1, layers.patch.getWidth()),
            (float) bounds.height() / Math.max(1, layers.patch.getHeight()));
        mPlateShaderMatrix.postTranslate(bounds.left, bounds.top);
        mPlateShaderMatrix.postConcat(mFrameShaderMatrix);
        mSubjectPaint.setShader(mSubjectShaders.shaderFor(frame, mFrameShaderMatrix, matte,
            mMaskShaderMatrix, layers.patch, mPlateShaderMatrix));
        mSubjectPaintFrame = frame;
        mPatchRect.set(mDest.left + Math.round(bounds.left * scaleX),
            mDest.top + Math.round(bounds.top * scaleY),
            mDest.left + Math.round(bounds.right * scaleX),
            mDest.top + Math.round(bounds.bottom * scaleY));
        mSubjectRect.set(mPatchRect);
        if (matte != layers.mask) {
            // A live front can reach past the held pictures' subject: the subject is drawn over both.
            Rect reach = live.frameBounds;
            mSubjectRect.union(mDest.left + Math.round(reach.left * scaleX),
                mDest.top + Math.round(reach.top * scaleY),
                mDest.left + Math.round(reach.right * scaleX),
                mDest.top + Math.round(reach.bottom * scaleY));
        }
    }

    /** {@code frameRect} (screen) in a view whose laid-out origin on screen is {@code (x, y)}. */
    @androidx.annotation.VisibleForTesting
    static void destFor(@NonNull Rect frameRect, int originX, int originY, @NonNull Rect out) {
        out.set(frameRect);
        out.offset(-originX, -originY);
    }

    /**
     * True while the frame covers every pixel of this view: the wallpaper capture is opaque and the
     * dim over it is black, so the output is too, whatever the bitmap's own alpha flag says.
     */
    @Override
    public boolean isOpaque() {
        return mFrame != null && !mFrame.isRecycled()
            && mDest.left <= 0 && mDest.top <= 0
            && mDest.right >= getWidth() && mDest.bottom >= getHeight()
            && getWidth() > 0 && getHeight() > 0;
    }

    /** Frame-source counter for the idle audit: wallpaperCrossfade. */
    private static final com.termux.terminal.FrameProbe.Source FRAMES = com.termux.terminal.FrameProbe.source("wallpaperCrossfade");

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        Bitmap frame = mFrame;
        if (frame == null || frame.isRecycled() || mDest.isEmpty()) return;
        float progress = mCrossfade.progress();
        Bitmap previous = mPreviousFrame;
        boolean fading = progress < 1f && previous != null && !previous.isRecycled();
        // The dim covers the view whatever the offset; only the picture slides under it. The
        // frame is wider than the screen by the offset's whole travel, so no edge ever shows.
        float offsetPx = mParallax == null ? 0f : mParallax.offsetPx();
        float offsetYPx = mParallax == null ? 0f : mParallax.offsetYPx();
        if (mStandsIn) {
            View root = getRootView();
            offsetPx = Math.max(mFrameRect.left, Math.min(offsetPx, mFrameRect.right - root.getWidth()));
            offsetYPx = Math.max(mFrameRect.top, Math.min(offsetYPx, mFrameRect.bottom - root.getHeight()));
        }
        int save = canvas.save();
        canvas.translate(-offsetPx, -offsetYPx);
        if (fading) {
            // Both frames share this backdrop's own rect — a crossfade only ever starts when the
            // geometry held, never across a rotation — so one dest rect draws either of them.
            drawFrame(canvas, previous, 255);
            drawFrame(canvas, frame, Math.round(255f * progress));
            FRAMES.tick();
            postInvalidateOnAnimation();
        } else if (drawsLayers(canvas, frame)) {
            mPreviousFrame = null;
            drawLayers(canvas, frame);
        } else {
            mPreviousFrame = null;
            drawFrame(canvas, frame, 255);
        }
        drawSubjectOutline(canvas);
        canvas.restoreToCount(save);
        if (Color.alpha(mDimColor) > 0) canvas.drawRect(mDest, mDimPaint);
        drawBehindRing(canvas, offsetPx, offsetYPx);
    }

    // ---- Edit mode: what stands behind as a thing, taps on the picture -----------------------------------

    /** The line round the subject edit mode draws while Depth effects is selected; null while not. */
    @Nullable private Bitmap mOutline;
    @NonNull private final android.graphics.Matrix mOutlineMatrix = new android.graphics.Matrix();
    @NonNull private final Paint mOutlinePaint = new Paint(Paint.FILTER_BITMAP_FLAG);

    /**
     * Draws {@code outline} (an {@code ALPHA_8} picture laid over the whole photo) in {@code color}
     * where the photo's frame puts it, or takes the line off with null. The caller owns the bitmap.
     */
    public void setSubjectOutline(@Nullable Bitmap outline,
                                  @Nullable LayeredPhotoPictures.Placement placement, int color) {
        Bitmap shown = outline;
        if (shown != null && (placement == null || shown.isRecycled()
            || !com.termux.app.chrome.wallpaper.DepthTapMap.outlineMatrix(placement, shown.getWidth(),
                shown.getHeight(), mOutlineMatrix))) {
            shown = null;
        }
        mOutlinePaint.setColor(color);
        if (shown == mOutline && shown == null) return;
        mOutline = shown;
        invalidate();
    }

    /** The line round the subject this view draws, or null. */
    @Nullable
    public Bitmap subjectOutline() {
        return mOutline;
    }

    /** Choose front is open: what stands behind the subject is drawn dimmed, the subject at full. */
    private boolean mBackShaded;
    @Nullable private Paint mShadePaint;

    /** How dark Choose front lays what stands behind: about half, so it still reads as the photo. */
    static final int SHADE_ALPHA = 0x8C;

    /**
     * Dims what stands behind the subject (the photo and the widget there), or stops: the layers are
     * drawn apart while it is on, the subject over the shade. With no subject's pictures (nothing
     * is in front) the whole photo dims.
     */
    public void setBackShaded(boolean shaded) {
        if (mBackShaded == shaded) return;
        mBackShaded = shaded;
        invalidate();
    }

    /** Whether Choose front's shade is on. */
    public boolean backShaded() {
        return mBackShaded;
    }

    private void drawSubjectOutline(@NonNull Canvas canvas) {
        Bitmap outline = mOutline;
        if (outline == null || outline.isRecycled() || !canvas.isHardwareAccelerated()) return;
        int save = canvas.save();
        canvas.translate(mDest.left, mDest.top);
        canvas.drawBitmap(outline, mOutlineMatrix, mOutlinePaint);
        canvas.restoreToCount(save);
    }

    /** Edit mode's ring around what stands behind while it is selected; null while it is not. */
    @Nullable private android.graphics.drawable.Drawable mBehindRing;
    @NonNull private final Rect mBehindRingBounds = new Rect();
    /** The ring's corner radius, px: where its resize bracket stands in from the corner. */
    private float mBehindRingRadius;
    /** The resize bracket's paint, its two arms (x0, y0, x1, y1 twice) and its corner, in view px before any offset. */
    @Nullable private Paint mBehindBracketPaint;
    @NonNull private final float[] mBehindBracket = new float[8];
    @NonNull private final float[] mBehindBracketVertex = new float[2];

    /**
     * Rings what stands behind with {@code ring}, whose corners are {@code radiusPx} round, and a
     * resize bracket at its bottom corner (left in a right-to-left layout) in {@code bracketColour}:
     * {@link ResizeBracket}'s look, the one the Dock's selected item wears. A colour of 0 draws no
     * bracket; a null ring takes both off.
     */
    public void setBehindRing(@Nullable android.graphics.drawable.Drawable ring, float radiusPx,
                              @androidx.annotation.ColorInt int bracketColour) {
        boolean bracket = ring != null && bracketColour != 0;
        if (ring == mBehindRing && radiusPx == mBehindRingRadius
            && (bracket ? mBehindBracketPaint != null && mBehindBracketPaint.getColor() == bracketColour
                : mBehindBracketPaint == null)) {
            return;
        }
        mBehindRing = ring;
        mBehindRingRadius = radiusPx;
        if (bracket) {
            if (mBehindBracketPaint == null) {
                mBehindBracketPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                mBehindBracketPaint.setStyle(Paint.Style.STROKE);
                mBehindBracketPaint.setStrokeCap(Paint.Cap.ROUND);
            }
            mBehindBracketPaint.setStrokeWidth(ResizeBracket.STROKE_DP * getResources().getDisplayMetrics().density);
            mBehindBracketPaint.setColor(bracketColour);
        } else {
            mBehindBracketPaint = null;
        }
        placeBehindRing();
        invalidate();
    }

    /**
     * The widget's box in screen pixels as drawn now (pan and layer offset included), unrounded,
     * into {@code out}; false when nothing stands behind.
     */
    public boolean behindBoxOnScreen(@NonNull RectF out) {
        if (!behindShown() || mDest.isEmpty()) return false;
        out.set(mBehindBox);
        out.offset(behindToScreenX(), behindToScreenY());
        return true;
    }

    /** {@link #behindBoxOnScreen(RectF)}, rounded. */
    public boolean behindBoxOnScreen(@NonNull Rect out) {
        if (!behindShown() || mDest.isEmpty()) return false;
        out.set(Math.round(mBehindBox.left), Math.round(mBehindBox.top), Math.round(mBehindBox.right),
            Math.round(mBehindBox.bottom));
        out.offset(Math.round(behindToScreenX()), Math.round(behindToScreenY()));
        return true;
    }

    /**
     * The home view the widget is placed in ({@link BehindScene#homeInto}), in screen pixels as it
     * is drawn now (its layer offset included), into {@code out}; false while nothing is placed.
     */
    public boolean behindHomeOnScreen(@NonNull RectF out) {
        BehindScene scene = mBehind;
        if (scene == null || mAskedDest.isEmpty() || scene.frameWidth <= 0 || scene.frameHeight <= 0) return false;
        scene.homeInto(mAskedDest.left, mAskedDest.top, (float) mAskedDest.width() / scene.frameWidth,
            (float) mAskedDest.height() / scene.frameHeight, mHomeScratch);
        out.set(mHomeScratch[0], mHomeScratch[1], mHomeScratch[2], mHomeScratch[3]);
        out.offset(behindToScreenX(), behindToScreenY());
        return true;
    }

    @NonNull private final float[] mHomeScratch = new float[4];

    /**
     * The resize bracket's corner on screen, as drawn now, into {@code vertex} (x, y), and the
     * ring it stands on into {@code ring}; false while no bracket is drawn.
     */
    public boolean behindBracketOnScreen(@NonNull RectF ring, @NonNull float[] vertex) {
        if (mBehindBracketPaint == null || mBehindRing == null || mBehindRingBounds.isEmpty() || !behindShown()) {
            return false;
        }
        float dx = behindToScreenX();
        float dy = behindToScreenY();
        ring.set(mBehindBox);
        ring.offset(dx, dy);
        vertex[0] = mBehindBracketVertex[0] + dx;
        vertex[1] = mBehindBracketVertex[1] + dy;
        return true;
    }

    /** Whether the resize bracket stands at the ring's bottom left: a right-to-left layout. */
    public boolean behindBracketRtl() {
        return getLayoutDirection() == LAYOUT_DIRECTION_RTL;
    }

    /** From this view's own px, before any offset, to the screen's, as what stands behind is drawn now. */
    private float behindToScreenX() {
        float offsetPx = mParallax == null ? 0f : mParallax.offsetPx();
        return mLocation[0] - offsetPx - mBehindX;
    }

    private float behindToScreenY() {
        float offsetYPx = mParallax == null ? 0f : mParallax.offsetYPx();
        return mLocation[1] - offsetYPx + mBehindY;
    }

    /**
     * The wallpaper frame's pixel under the screen point ({@code rawX}, {@code rawY}) into
     * {@code out} (x, y), the pan included; false when no frame is drawn or the point is off it.
     */
    public boolean frameAt(float rawX, float rawY, @NonNull float[] out) {
        if (mFrame == null || mDest.isEmpty()) return false;
        float offsetPx = mParallax == null ? 0f : mParallax.offsetPx();
        float offsetYPx = mParallax == null ? 0f : mParallax.offsetYPx();
        float x = rawX - mLocation[0] + offsetPx - mDest.left;
        float y = rawY - mLocation[1] + offsetYPx - mDest.top;
        if (x < 0f || y < 0f || x >= mDest.width() || y >= mDest.height()) return false;
        out[0] = x;
        out[1] = y;
        return true;
    }

    /** Sets the ring's bounds and the bracket's arms from the box; on a new ring, place or rect, never per draw. */
    private void placeBehindRing() {
        if (mBehindRing == null) return;
        mBehindRingBounds.set(Math.round(mBehindBox.left), Math.round(mBehindBox.top),
            Math.round(mBehindBox.right), Math.round(mBehindBox.bottom));
        mBehindRing.setBounds(mBehindRingBounds);
        if (mBehindBracketPaint == null || mBehindRingBounds.isEmpty()) return;
        float density = getResources().getDisplayMetrics().density;
        float arm = ResizeBracket.ARM_DP * density;
        boolean rtl = behindBracketRtl();
        ResizeBracket.vertex(mBehindBox, mBehindRingRadius, ResizeBracket.CORNER_SHARE,
            ResizeBracket.INSET_DP * density, arm, rtl, mBehindBracketVertex);
        float x = mBehindBracketVertex[0];
        float y = mBehindBracketVertex[1];
        mBehindBracket[0] = x;
        mBehindBracket[1] = y;
        mBehindBracket[2] = x + (rtl ? arm : -arm);
        mBehindBracket[3] = y;
        mBehindBracket[4] = x;
        mBehindBracket[5] = y;
        mBehindBracket[6] = x;
        mBehindBracket[7] = y - arm;
    }

    private void drawBehindRing(@NonNull Canvas canvas, float offsetPx, float offsetYPx) {
        android.graphics.drawable.Drawable ring = mBehindRing;
        if (ring == null || mBehindRingBounds.isEmpty() || !behindShown()) return;
        int save = canvas.save();
        canvas.translate(-offsetPx - mBehindX, -offsetYPx + mBehindY);
        ring.draw(canvas);
        Paint bracket = mBehindBracketPaint;
        if (bracket != null) canvas.drawLines(mBehindBracket, bracket);
        canvas.restoreToCount(save);
    }

    /**
     * The one condition for the layered path, on a canvas that can draw it (a software picture of
     * the page gets the plain frame): a widget stands behind the subject, or a Layered photo's pictures
     * made for this frame have a layer off its rest. At rest with nothing behind the layers add up to
     * the frame, so the frame alone is drawn.
     */
    private boolean drawsLayers(@NonNull Canvas canvas, @NonNull Bitmap frame) {
        if (!canvas.isHardwareAccelerated()) return false;
        if (behindShown()) return true;
        // Choose front's shade goes between the layers, or over the whole photo when nothing is in front.
        if (mBackShaded) return true;
        return subjectDrawn(frame) && layersMoved();
    }

    /** True while the subject's pictures are made for this frame and can be drawn. */
    private boolean subjectDrawn(@NonNull Bitmap frame) {
        return mLayers != null && mSubjectPaintFrame == frame && mLayers.usable();
    }

    /**
     * The background (the frame, the patch over the subject's place) at its offset, what sits
     * between the layers, then the subject at its own. With no subject's pictures what stands
     * behind is the top layer.
     */
    private void drawLayers(@NonNull Canvas canvas, @NonNull Bitmap frame) {
        LayeredPhotoPictures layers = subjectDrawn(frame) ? mLayers : null;
        int save = canvas.save();
        // A frame that stands in pans no further than it reaches (onDraw).
        if (!mStandsIn) canvas.translate(-mBackgroundX, mBackgroundY);
        drawFrame(canvas, frame, 255);
        if (layers != null && !mPatchRect.isEmpty()) {
            mFramePaint.setFilterBitmap(true);
            canvas.drawBitmap(layers.patch, null, mPatchRect, mFramePaint);
        }
        canvas.restoreToCount(save);
        drawBetweenLayers(canvas);
        if (mBackShaded) {
            if (mShadePaint == null) {
                mShadePaint = new Paint();
                mShadePaint.setColor(Color.argb(SHADE_ALPHA, 0, 0, 0));
            }
            canvas.drawPaint(mShadePaint);
        }
        if (layers == null || mSubjectRect.isEmpty()) return;
        save = canvas.save();
        canvas.translate(-mSubjectX, mSubjectY);
        canvas.drawRect(mSubjectRect, mSubjectPaint);
        canvas.restoreToCount(save);
    }

    /**
     * Between the background and the subject, in the frame's coordinates with the pan applied: the
     * widget's picture in its box, at the policy's offset for it. Its alpha is 1 at rest on Home; the
     * unlock entrance and the way to a Workspace fade it, and pay for its layer only then.
     */
    private void drawBetweenLayers(@NonNull Canvas canvas) {
        Picture picture = mBehindPicture;
        if (!behindShown() || picture == null) return;
        if (!com.termux.app.chrome.wallpaper.BehindLayer.drawsOn(canvas, picture)) return;
        int save = mBehindAlpha < 1f
            ? canvas.saveLayerAlpha(mBehindBox.left - mBehindX, mBehindBox.top + mBehindY,
                mBehindBox.right - mBehindX, mBehindBox.bottom + mBehindY, Math.round(255f * mBehindAlpha))
            : canvas.save();
        canvas.translate(-mBehindX, mBehindY);
        canvas.drawPicture(picture, mBehindBox);
        canvas.restoreToCount(save);
    }

    private void drawFrame(@NonNull Canvas canvas, @NonNull Bitmap held, int alpha) {
        // A software canvas (a page picture, a snapshot) cannot draw a HARDWARE frame: it gets
        // the frame's small software copy, scaled up to the same rect.
        Bitmap frame = canvas.isHardwareAccelerated() ? held : HardwareFrame.readable(held);
        if (frame == null) return;
        boolean sameSize = frame.getWidth() == mDest.width() && frame.getHeight() == mDest.height();
        // The frame was captured at exactly this size; drawing it 1:1 skips the filter, same as
        // before there was an alpha to set at all.
        mFramePaint.setFilterBitmap(!sameSize);
        mFramePaint.setAlpha(alpha);
        if (sameSize) {
            canvas.drawBitmap(frame, mDest.left, mDest.top, mFramePaint);
        } else {
            canvas.drawBitmap(frame, null, mDest, mFramePaint);
        }
    }
}
