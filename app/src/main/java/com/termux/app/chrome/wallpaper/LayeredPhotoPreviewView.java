package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The making screen's preview: the photo's home view fitted to the view, and over it, once found,
 * the depth map (nearer is brighter) and the front in the accent. The overlays are alpha-only
 * pictures covering the whole photo at their own size. Draws only when a picture or a setting
 * changes; nothing is allocated while drawing. The pictures belong to the screen, which recycles
 * them after handing null here.
 */
public final class LayeredPhotoPreviewView extends View {

    private static final int DEPTH_ALPHA = 110;
    private static final int FRONT_ALPHA = 140;

    private final Paint mPhotoPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint mDepthPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint mFrontPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Matrix mPhotoMatrix = new Matrix();
    private final Matrix mOverlayMatrix = new Matrix();
    private final RectF mSource = new RectF();
    private final RectF mShown = new RectF();

    @Nullable private Bitmap mPhoto;
    @Nullable private Bitmap mDepth;
    @Nullable private Bitmap mFront;
    private boolean mShowDepth;
    private boolean mShowFront;

    public LayeredPhotoPreviewView(@NonNull Context context) {
        super(context);
    }

    /** The colours of the depth overlay and of the front. */
    public void setColors(int depthColor, int frontColor) {
        mDepthPaint.setColor(depthColor);
        mDepthPaint.setAlpha(DEPTH_ALPHA);
        mFrontPaint.setColor(frontColor);
        mFrontPaint.setAlpha(FRONT_ALPHA);
        invalidate();
    }

    /**
     * The photo, and its home view in the photo bitmap's pixels (null: all of it). Main thread.
     */
    public void setPhoto(@Nullable Bitmap photo, @Nullable RectF home) {
        mPhoto = photo;
        if (photo == null) {
            mSource.setEmpty();
        } else if (home != null && home.width() > 0 && home.height() > 0) {
            mSource.set(home);
        } else {
            mSource.set(0, 0, photo.getWidth(), photo.getHeight());
        }
        invalidate();
    }

    public void setDepth(@Nullable Bitmap depth) {
        mDepth = depth;
        invalidate();
    }

    public void setFront(@Nullable Bitmap front) {
        mFront = front;
        invalidate();
    }

    /** Which overlays show; they draw only when their picture is there. */
    public void setShown(boolean depth, boolean front) {
        if (depth == mShowDepth && front == mShowFront) return;
        mShowDepth = depth;
        mShowFront = front;
        invalidate();
    }

    @Nullable
    Bitmap front() {
        return mFront;
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        Bitmap photo = mPhoto;
        int w = getWidth() - getPaddingLeft() - getPaddingRight();
        int h = getHeight() - getPaddingTop() - getPaddingBottom();
        if (photo == null || photo.isRecycled() || w <= 0 || h <= 0 || mSource.isEmpty()) return;
        float scale = Math.min(w / mSource.width(), h / mSource.height());
        float left = getPaddingLeft() + (w - mSource.width() * scale) / 2f;
        float top = getPaddingTop() + (h - mSource.height() * scale) / 2f;
        mShown.set(left, top, left + mSource.width() * scale, top + mSource.height() * scale);
        mPhotoMatrix.setTranslate(-mSource.left, -mSource.top);
        mPhotoMatrix.postScale(scale, scale);
        mPhotoMatrix.postTranslate(left, top);
        int save = canvas.save();
        canvas.clipRect(mShown);
        canvas.drawBitmap(photo, mPhotoMatrix, mPhotoPaint);
        if (mShowDepth) drawOverlay(canvas, mDepth, photo, mDepthPaint);
        if (mShowFront) drawOverlay(canvas, mFront, photo, mFrontPaint);
        canvas.restoreToCount(save);
    }

    private void drawOverlay(@NonNull Canvas canvas, @Nullable Bitmap overlay, @NonNull Bitmap photo,
                             @NonNull Paint paint) {
        if (overlay == null || overlay.isRecycled()) return;
        mOverlayMatrix.setScale((float) photo.getWidth() / overlay.getWidth(),
            (float) photo.getHeight() / overlay.getHeight());
        mOverlayMatrix.postConcat(mPhotoMatrix);
        canvas.drawBitmap(overlay, mOverlayMatrix, paint);
    }
}
