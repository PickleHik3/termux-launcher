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

    // The wallpaper clock (ticket 471).
    @Nullable private com.termux.app.chrome.wallpaper.WallpaperClock mClock;
    @Nullable private WallpaperClockArt mClockArt;
    @Nullable private com.termux.app.chrome.wallpaper.WallpaperClock mLaidOutFor;
    private final RectF mLaidOutShown = new RectF();
    private final float[] mBoxes = new float[com.termux.app.wall.WallpaperClockPolicy.OUT_SIZE];
    /** The front drawn through its mask over the clock; rebuilt when its pictures or place change. */
    private final Paint mCutPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    @Nullable private Bitmap mCutFor;
    @Nullable private Bitmap mCutPhoto;
    private final RectF mCutShown = new RectF();

    /** The clock's outline over the subject while it is being placed ({@link ClockHint}). */
    private boolean mClockDragging;
    private long mClockChangedMs = ClockHint.NEVER;
    private final Runnable mHintStep = this::invalidate;

    // Tap-to-choose (ticket 475).
    /** Hears a tap on the photo, at 0..1 across the photo bitmap. */
    public interface TapListener {
        void onTap(float x, float y);
    }

    @Nullable private TapListener mTapListener;
    private final Matrix mInverse = new Matrix();
    private final float[] mPoint = new float[2];
    private float mDownX;
    private float mDownY;
    private final int mTouchSlop;

    public LayeredPhotoPreviewView(@NonNull Context context) {
        super(context);
        mTouchSlop = android.view.ViewConfiguration.get(context).getScaledTouchSlop();
    }

    /**
     * Taps on the photo go to {@code listener} (null: the preview takes no taps), and the front is
     * tinted over the clock's cut too, so what is in front shows while choosing.
     */
    public void setTapListener(@Nullable TapListener listener) {
        if (mTapListener == listener) return;
        mTapListener = listener;
        setClickable(listener != null);
        invalidate();
    }

    @Override
    public boolean onTouchEvent(@NonNull android.view.MotionEvent event) {
        TapListener listener = mTapListener;
        Bitmap photo = mPhoto;
        if (listener == null || photo == null || mShown.isEmpty()) return super.onTouchEvent(event);
        switch (event.getActionMasked()) {
            case android.view.MotionEvent.ACTION_DOWN:
                mDownX = event.getX();
                mDownY = event.getY();
                return mShown.contains(mDownX, mDownY);
            case android.view.MotionEvent.ACTION_UP:
                if (Math.abs(event.getX() - mDownX) > mTouchSlop || Math.abs(event.getY() - mDownY) > mTouchSlop
                    || !mShown.contains(event.getX(), event.getY()) || !mPhotoMatrix.invert(mInverse)) {
                    return true;
                }
                mPoint[0] = event.getX();
                mPoint[1] = event.getY();
                mInverse.mapPoints(mPoint);
                performClick();
                listener.onTap(mPoint[0] / photo.getWidth(), mPoint[1] / photo.getHeight());
                return true;
            default:
                return true;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(mHintStep);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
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

    /**
     * The wallpaper clock to show between the photo and its front, or null for none. Placed by
     * {@link com.termux.app.wall.WallpaperClockPolicy} in the home view as shown, the same answer
     * the wallpaper places it by; the front, drawn again through its mask, cuts it live while the
     * user drags. Main thread.
     */
    public void setClock(@Nullable com.termux.app.chrome.wallpaper.WallpaperClock clock, int ink, int ground,
                         boolean is24,
                         long wallMs) {
        if (clock == null || !clock.on) {
            if (mClock == null) return;
            mClock = null;
            invalidate();
            return;
        }
        mClock = clock;
        if (mClockArt == null) mClockArt = new WallpaperClockArt(getContext());
        mClockArt.configure(clock, ink, ground, is24);
        mClockArt.setTime(wallMs);
        mLaidOutFor = null;
        invalidate();
    }

    /**
     * The clock's box in the photo bitmap's pixels, for measuring its colour there; false when there
     * is no photo.
     */
    public boolean clockBoxInPhoto(@NonNull com.termux.app.chrome.wallpaper.WallpaperClock clock,
                                   @NonNull float[] out) {
        if (mPhoto == null || mSource.isEmpty()) return false;
        com.termux.app.wall.WallpaperClockPolicy.boxesInto(mSource.left, mSource.top, mSource.right,
            mSource.bottom, clock.size, clock.across, clock.height, clock.date, out);
        return true;
    }

    /**
     * The user is dragging the clock's size or height (true) or let go (false): while dragging the
     * clock's whole outline shows over the subject, and for a moment after, then fades back to the
     * true cut. Main thread.
     */
    public void setClockDragging(boolean dragging) {
        if (mClockDragging == dragging) return;
        mClockDragging = dragging;
        if (!dragging) mClockChangedMs = android.os.SystemClock.uptimeMillis();
        invalidate();
    }

    /** The clock's face or colour just changed: its whole outline shows for a moment. Main thread. */
    public void showClockHint() {
        mClockChangedMs = android.os.SystemClock.uptimeMillis();
        invalidate();
    }

    /** The clock this preview shows, or null. */
    @Nullable
    com.termux.app.chrome.wallpaper.WallpaperClock clock() {
        return mClock;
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
        if (drawClock(canvas, photo)) {
            // The cut is what shows the front: no tint over it, except while choosing what is in front.
            if (mTapListener != null && mShowFront) drawOverlay(canvas, mFront, photo, mFrontPaint);
            canvas.restoreToCount(save);
            return;
        }
        if (mShowFront) drawOverlay(canvas, mFront, photo, mFrontPaint);
        canvas.restoreToCount(save);
    }

    /**
     * The clock over the photo, then the front (the photo through the front's mask) over the clock.
     * The boxes and the front's paint are made again only when the clock, the size or the pictures
     * change, never per draw. False when no clock is shown.
     */
    private boolean drawClock(@NonNull Canvas canvas, @NonNull Bitmap photo) {
        com.termux.app.chrome.wallpaper.WallpaperClock clock = mClock;
        WallpaperClockArt art = mClockArt;
        if (clock == null || art == null) return false;
        if (clock != mLaidOutFor || !mShown.equals(mLaidOutShown)) {
            mLaidOutFor = clock;
            mLaidOutShown.set(mShown);
            com.termux.app.wall.WallpaperClockPolicy.boxesInto(mShown.left, mShown.top, mShown.right,
                mShown.bottom, clock.size, clock.across, clock.height, clock.date, mBoxes);
            art.setBoxes(mBoxes);
        }
        art.draw(canvas);
        Bitmap front = mFront;
        if (front == null || front.isRecycled() || !mShowFront) return true;
        drawCut(canvas, photo, front);
        drawHint(canvas, art);
        return true;
    }

    /**
     * The clock's whole outline over the front, faint, while it is being placed; schedules the next
     * draw only while the outline is held or fading, so nothing repaints at rest.
     */
    private void drawHint(@NonNull Canvas canvas, @NonNull WallpaperClockArt art) {
        long now = android.os.SystemClock.uptimeMillis();
        float strength = ClockHint.strength(now, mClockChangedMs, mClockDragging);
        if (strength > 0f) {
            int save = canvas.saveLayerAlpha(mShown, Math.round(strength * 255f));
            art.draw(canvas);
            canvas.restoreToCount(save);
        }
        long next = ClockHint.nextDrawInMs(now, mClockChangedMs, mClockDragging);
        removeCallbacks(mHintStep);
        if (next == 0L) postInvalidateOnAnimation();
        else if (next > 0L) postDelayed(mHintStep, next);
    }

    private void drawCut(@NonNull Canvas canvas, @NonNull Bitmap photo, @NonNull Bitmap front) {
        if (mCutFor != front || mCutPhoto != photo || !mShown.equals(mCutShown)) {
            mCutFor = front;
            mCutPhoto = photo;
            mCutShown.set(mShown);
            android.graphics.BitmapShader photoShader = new android.graphics.BitmapShader(photo,
                android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP);
            photoShader.setLocalMatrix(mPhotoMatrix);
            mOverlayMatrix.setScale((float) photo.getWidth() / front.getWidth(),
                (float) photo.getHeight() / front.getHeight());
            mOverlayMatrix.postConcat(mPhotoMatrix);
            android.graphics.BitmapShader maskShader = new android.graphics.BitmapShader(front,
                android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP);
            maskShader.setLocalMatrix(mOverlayMatrix);
            mCutPaint.setShader(new android.graphics.ComposeShader(photoShader, maskShader,
                android.graphics.PorterDuff.Mode.DST_IN));
        }
        canvas.drawRect(mShown, mCutPaint);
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
