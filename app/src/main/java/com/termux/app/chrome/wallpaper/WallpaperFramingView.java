package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.wall.WallCanvas;
import com.termux.app.wall.WallFraming;

/**
 * The framing step's picture under its dotted overlay (ADR 0047). The photo moves with a drag and
 * zooms with a pinch; the overlay stays still: a "#" whose centre cell is the home view and whose
 * lines run out sideways as far as the reach goes, with the photo dimmed past it. In preview the
 * home view alone fills the view, with no overlay, so it is seen full size.
 *
 * <p>All geometry is {@link WallFraming}'s; this view turns its answers into one matrix and a few
 * rectangles. Nothing is allocated while a gesture runs, and the view never asks for a layout.
 * The overlay carries no text: it is drawn over a photo, so its lines are light on a dark edge
 * whatever the theme.</p>
 */
public final class WallpaperFramingView extends View {

    /** The dim past the reach: the photo is still seen, plainly not kept. */
    private static final int DIM_COLOR = Color.argb(166, 0, 0, 0);
    private static final int LINE_COLOR = Color.argb(235, 255, 255, 255);
    private static final int LINE_EDGE_COLOR = Color.argb(140, 0, 0, 0);
    private static final float LINE_DP = 1.5f;
    private static final float LINE_EDGE_DP = 3f;
    private static final float DASH_DP = 6f;
    /** Room kept clear around the overlay's standard span. */
    private static final float INSET_DP = 16f;

    @Nullable private WallFraming mFraming;
    @Nullable private Bitmap mPicture;
    /** The decoded picture's pixels to the upright photo's. */
    private final Matrix mPictureToPhoto = new Matrix();
    private final Matrix mMatrix = new Matrix();
    private final WallFraming.Overlay mOverlay = new WallFraming.Overlay();
    private final float[] mTransform = new float[3];
    private final Paint mPicturePaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint mDimPaint = new Paint();
    private final Paint mLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mLineEdgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int mInsetPx;
    private boolean mPreview;
    /** Edit mode's framing: the picture moves with two fingers only, one finger does nothing. */
    private boolean mTwoFingerOnly;

    private final ScaleGestureDetector mScale;
    private final GestureDetector mDrag;

    public WallpaperFramingView(@NonNull Context context) {
        super(context);
        float density = context.getResources().getDisplayMetrics().density;
        mInsetPx = Math.round(INSET_DP * density);
        mDimPaint.setColor(DIM_COLOR);
        DashPathEffect dash = new DashPathEffect(new float[] {DASH_DP * density, DASH_DP * density}, 0f);
        mLinePaint.setColor(LINE_COLOR);
        mLinePaint.setStyle(Paint.Style.STROKE);
        mLinePaint.setStrokeWidth(LINE_DP * density);
        mLinePaint.setPathEffect(dash);
        mLineEdgePaint.setColor(LINE_EDGE_COLOR);
        mLineEdgePaint.setStyle(Paint.Style.STROKE);
        mLineEdgePaint.setStrokeWidth(LINE_EDGE_DP * density);
        mLineEdgePaint.setPathEffect(dash);
        mScale = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(@NonNull ScaleGestureDetector detector) {
                WallFraming framing = mFraming;
                if (framing == null || mPreview || mOverlay.scale <= 0f) return false;
                framing.zoomBy(detector.getScaleFactor(),
                    (detector.getFocusX() - mOverlay.cell[WallCanvas.LEFT]) / mOverlay.scale,
                    (detector.getFocusY() - mOverlay.cell[WallCanvas.TOP]) / mOverlay.scale);
                refresh();
                return true;
            }
        });
        mDrag = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(@NonNull MotionEvent e) {
                return true;
            }

            @Override public boolean onScroll(@Nullable MotionEvent e1, @NonNull MotionEvent e2,
                                              float distanceX, float distanceY) {
                WallFraming framing = mFraming;
                if (framing == null || mPreview || mOverlay.scale <= 0f) return false;
                if (mTwoFingerOnly && e2.getPointerCount() < 2) return false;
                framing.dragBy(-distanceX / mOverlay.scale, -distanceY / mOverlay.scale);
                refresh();
                return true;
            }
        });
    }

    /**
     * Shows {@code picture}, decoded from the photo {@code facts} describes at {@code sample},
     * under {@code framing}. Null clears it.
     */
    void setPicture(@Nullable Bitmap picture, int sample,
                    @Nullable WallpaperFramingPictures.Facts facts, @Nullable WallFraming framing) {
        mPicture = picture;
        mFraming = framing;
        mPictureToPhoto.setScale(Math.max(1, sample), Math.max(1, sample));
        if (facts != null) mPictureToPhoto.postConcat(WallpaperFramingPictures.rawToUpright(facts));
        refresh();
    }

    /** The home view alone, full size ({@code true}), or the framing with its overlay. */
    public void setPreview(boolean preview) {
        if (mPreview == preview) return;
        mPreview = preview;
        refresh();
    }

    /** The picture moves and zooms only under two fingers (framing over the live screen). */
    public void setTwoFingerOnly(boolean twoFingerOnly) {
        mTwoFingerOnly = twoFingerOnly;
    }

    public boolean isPreview() {
        return mPreview;
    }

    /** The overlay as last placed, for tests. */
    @NonNull
    WallFraming.Overlay overlay() {
        return mOverlay;
    }

    /** Re-reads the framing after it changed outside a gesture (restored, reset). */
    public void refresh() {
        WallFraming framing = mFraming;
        if (framing != null && getWidth() > 0 && getHeight() > 0) {
            framing.overlayInto(getWidth(), getHeight(), mInsetPx, mPreview, mOverlay);
            framing.photoToViewInto(mOverlay, mTransform);
            mMatrix.set(mPictureToPhoto);
            mMatrix.postScale(mTransform[0], mTransform[0]);
            mMatrix.postTranslate(mTransform[1], mTransform[2]);
        }
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        refresh();
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (mFraming == null || mPreview) return false;
        boolean handled = mScale.onTouchEvent(event);
        handled |= mDrag.onTouchEvent(event);
        return handled || super.onTouchEvent(event);
    }

    @Override protected void onDraw(@NonNull Canvas canvas) {
        Bitmap picture = mPicture;
        if (picture == null || picture.isRecycled() || mFraming == null) return;
        float[] cell = mOverlay.cell;
        if (mPreview) {
            int save = canvas.save();
            canvas.clipRect(cell[WallCanvas.LEFT], cell[WallCanvas.TOP], cell[WallCanvas.RIGHT],
                cell[WallCanvas.BOTTOM]);
            canvas.drawBitmap(picture, mMatrix, mPicturePaint);
            canvas.restoreToCount(save);
            return;
        }
        canvas.drawBitmap(picture, mMatrix, mPicturePaint);
        float[] kept = mOverlay.kept;
        int w = getWidth();
        int h = getHeight();
        // Dimmed past the reach: above, below, and either side of the kept band.
        canvas.drawRect(0, 0, w, kept[WallCanvas.TOP], mDimPaint);
        canvas.drawRect(0, kept[WallCanvas.BOTTOM], w, h, mDimPaint);
        canvas.drawRect(0, kept[WallCanvas.TOP], kept[WallCanvas.LEFT], kept[WallCanvas.BOTTOM], mDimPaint);
        canvas.drawRect(kept[WallCanvas.RIGHT], kept[WallCanvas.TOP], w, kept[WallCanvas.BOTTOM], mDimPaint);
        drawLines(canvas, mLineEdgePaint);
        drawLines(canvas, mLinePaint);
    }

    /**
     * The "#": the cell's top and bottom run out sideways as far as the reach; its sides run as
     * far as the reach above and below, none for a picture that keeps none.
     */
    private void drawLines(@NonNull Canvas canvas, @NonNull Paint paint) {
        float[] cell = mOverlay.cell;
        float[] kept = mOverlay.kept;
        canvas.drawLine(kept[WallCanvas.LEFT], cell[WallCanvas.TOP], kept[WallCanvas.RIGHT],
            cell[WallCanvas.TOP], paint);
        canvas.drawLine(kept[WallCanvas.LEFT], cell[WallCanvas.BOTTOM], kept[WallCanvas.RIGHT],
            cell[WallCanvas.BOTTOM], paint);
        canvas.drawLine(cell[WallCanvas.LEFT], kept[WallCanvas.TOP], cell[WallCanvas.LEFT],
            kept[WallCanvas.BOTTOM], paint);
        canvas.drawLine(cell[WallCanvas.RIGHT], kept[WallCanvas.TOP], cell[WallCanvas.RIGHT],
            kept[WallCanvas.BOTTOM], paint);
    }
}
