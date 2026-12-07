package com.termux.app.editmode;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;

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

    /** Whether the point stands in the hole. */
    boolean inHole(float x, float y) {
        return mHasHole && mHole.contains(x, y);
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
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        canvas.drawPath(mPath, mPaint);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(@NonNull MotionEvent event) {
        // A gesture begun in the hole is the shell's; one begun on the stage ends here.
        return !inHole(event.getX(), event.getY());
    }
}
