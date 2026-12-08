package com.termux.app.editmode;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Region;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;

/**
 * Arrange's sheet (prototype 4's {@code .arr}): the sheet's own look (glass, or the solid fill,
 * worn as this view's background through {@code EditSurfaceLook}) from under the bar to the
 * bottom, with the board panel cut out as a rounded hole, so the Dock and the wallpaper behind it
 * show there and nowhere else. A press on the sheet ends here; a press in the hole is left to the
 * board under it. Its path is rebuilt only when the hole moves.
 */
@SuppressLint("ViewConstructor")
final class ArrangeGround extends View {

    @NonNull private final Path mHolePath = new Path();
    @NonNull private final RectF mHole = new RectF();
    private float mRadius;
    private boolean mHasHole;

    ArrangeGround(@NonNull Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Sets the hole (the board panel, in this view's px); compares first, so an unmoved hole draws nothing new. */
    void setHole(float left, float top, float right, float bottom, float radiusPx) {
        if (mHasHole && mHole.left == left && mHole.top == top && mHole.right == right
            && mHole.bottom == bottom && mRadius == radiusPx) return;
        mHasHole = true;
        mHole.set(left, top, right, bottom);
        mRadius = radiusPx;
        mHolePath.reset();
        mHolePath.addRoundRect(mHole, radiusPx, radiusPx, Path.Direction.CW);
        invalidate();
    }

    /** The hole, for a test. */
    @NonNull
    RectF hole() {
        return mHole;
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        if (!mHasHole) {
            super.draw(canvas);
            return;
        }
        int saved = canvas.save();
        // DIFFERENCE is a shrinking op, allowed on every API level.
        canvas.clipPath(mHolePath, Region.Op.DIFFERENCE);
        super.draw(canvas);
        canvas.restoreToCount(saved);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(@NonNull MotionEvent event) {
        // A gesture begun in the hole is the board's; one begun on the sheet ends here.
        return !(mHasHole && mHole.contains(event.getX(), event.getY()));
    }
}
