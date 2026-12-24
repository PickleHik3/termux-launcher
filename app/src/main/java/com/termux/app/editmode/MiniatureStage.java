package com.termux.app.editmode;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.surfaces.EditSurfaceLook;

/**
 * The ground of edit mode's screen: the stage colour everywhere but the miniature, which shows
 * through a rounded hole. A press outside the miniature that nothing above takes (the air round
 * the column, the strip and the bar) ends here, so it never reaches the scaled shell; a press
 * inside the hole is left to the shell. Its path is rebuilt only when the hole moves.
 */
@SuppressLint("ViewConstructor")
final class MiniatureStage extends View {

    @NonNull private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Path mPath = new Path();
    @NonNull private final RectF mHole = new RectF();
    @NonNull private final Path mBackingPath = new Path();
    @NonNull private final Path mShellPath = new Path();
    @NonNull private final RectF mShell = new RectF();
    @NonNull private final android.graphics.Rect mFrom = new android.graphics.Rect();
    @NonNull private final RectF mTo = new RectF();
    @NonNull private final Paint mBackingPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    @Nullable private Bitmap mBacking;
    private boolean mHasShell;
    private float mRadius;
    private boolean mHasHole;

    MiniatureStage(@NonNull Context context) {
        super(context);
        mPaint.setColor(EditSurfaceLook.stage(context));
        mPaint.setStyle(Paint.Style.FILL);
        mPath.setFillType(Path.FillType.EVEN_ODD);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Sets the hole (the miniature, in this view's px); compares first, so an unmoved hole draws nothing new. */
    void setHole(float left, float top, float right, float bottom, float radiusPx) {
        if (mHasHole && mHole.left == left && mHole.top == top && mHole.right == right
            && mHole.bottom == bottom && mRadius == radiusPx) return;
        mHasHole = true;
        mHole.set(left, top, right, bottom);
        mRadius = radiusPx;
        rebuild();
        invalidate();
    }

    /**
     * The wallpaper that fills the hole where the scaled shell does not reach (a Dock as wide as the
     * screen, scaled down, leaves the panel's sides bare), cover-fitted to this view; {@code frame}
     * null fills them with the stage's ground; a shell that fills the hole, or {@code board} false,
     * draws nothing. The shell's rect is in this view's px.
     * Compares first. The Dock's own drawing and touch transform are not involved.
     */
    void setBacking(@Nullable Bitmap frame, float shellLeft, float shellTop, float shellRight, float shellBottom,
                    boolean board) {
        boolean has = frame != null && !frame.isRecycled();
        // With no frame cached yet the edges are the stage's own ground, never the pane showing.
        if (frame == mBacking && board == mHasShell && mShell.left == shellLeft && mShell.top == shellTop
            && mShell.right == shellRight && mShell.bottom == shellBottom) return;
        mBacking = has ? frame : null;
        mHasShell = board;
        mShell.set(shellLeft, shellTop, shellRight, shellBottom);
        rebuild();
        invalidate();
    }

    /** Whether the wallpaper backing is a frame (not the cold-cache fill of the stage's ground). */
    boolean backedByWallpaper() {
        return mBacking != null;
    }

    /** Whether the backing (the wallpaper, or the stage's ground while none is cached) paints at the point. */
    boolean backingAt(float x, float y) {
        if (mBackingPath.isEmpty()) return false;
        RectF bounds = new RectF();
        mBackingPath.computeBounds(bounds, true);
        return bounds.contains(x, y) && !mShell.contains(x, y) && inHole(x, y);
    }

    /** Whether the point stands in the hole. */
    boolean inHole(float x, float y) {
        return mHasHole && mHole.contains(x, y);
    }

    /** The whole overlay, under the system bars its padding keeps the others out of: this view's px are the overlay's. */
    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        android.view.View overlay = getParent() instanceof android.view.View ? (android.view.View) getParent() : this;
        setMeasuredDimension(
            MeasureSpec.getSize(widthMeasureSpec) + overlay.getPaddingLeft() + overlay.getPaddingRight(),
            MeasureSpec.getSize(heightMeasureSpec) + overlay.getPaddingTop() + overlay.getPaddingBottom());
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        setTranslationX(-left);
        setTranslationY(-top);
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        rebuild();
    }

    private void rebuild() {
        mPath.reset();
        mPath.addRect(0f, 0f, getWidth(), getHeight(), Path.Direction.CW);
        if (mHasHole) mPath.addRoundRect(mHole, mRadius, mRadius, Path.Direction.CW);
        mBackingPath.reset();
        if (mHasHole && mHasShell) {
            mBackingPath.addRoundRect(mHole, mRadius, mRadius, Path.Direction.CW);
            mShellPath.reset();
            mShellPath.addRect(mShell, Path.Direction.CW);
            mBackingPath.op(mShellPath, Path.Op.DIFFERENCE);
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        Bitmap frame = mBacking;
        if (frame == null && !mBackingPath.isEmpty()) canvas.drawPath(mBackingPath, mPaint);
        if (frame != null && !mBackingPath.isEmpty() && getWidth() > 0 && getHeight() > 0) {
            // Cover-fit the frame to the view, then show it only where the shell leaves the hole bare.
            float scale = Math.max(getWidth() / (float) frame.getWidth(), getHeight() / (float) frame.getHeight());
            float cropW = getWidth() / scale;
            float cropH = getHeight() / scale;
            mFrom.set(Math.round((frame.getWidth() - cropW) / 2f), Math.round((frame.getHeight() - cropH) / 2f),
                Math.round((frame.getWidth() + cropW) / 2f), Math.round((frame.getHeight() + cropH) / 2f));
            mTo.set(0f, 0f, getWidth(), getHeight());
            canvas.save();
            canvas.clipPath(mBackingPath);
            canvas.drawBitmap(frame, mFrom, mTo, mBackingPaint);
            canvas.restore();
        }
        canvas.drawPath(mPath, mPaint);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(@NonNull MotionEvent event) {
        // A gesture begun in the hole is the shell's; one begun on the stage ends here.
        return !inHole(event.getX(), event.getY());
    }
}
