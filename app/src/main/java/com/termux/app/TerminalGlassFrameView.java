package com.termux.app;

import android.content.Context;
import android.graphics.Canvas;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

/**
 * The terminal's frame line round a lone pane: a background drawable set from
 * {@code applyTerminalBorderAppearance}, exactly like the View it replaced, which breaks over the
 * camera ({@link #setTopGap}). Over glass it is hidden: the glass draws its own edge.
 */
public final class TerminalGlassFrameView extends View {

    public TerminalGlassFrameView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setWillNotDraw(false);
    }

    private int mTopGapStartPx;
    private int mTopGapEndPx;
    private int mTopGapDepthPx;

    /**
     * Breaks the line's top over {@code [startPx, endPx)} (this view's own x), down
     * {@code depthPx}, where the camera stands over it; {@code endPx <= startPx} restores it.
     */
    public void setTopGap(int startPx, int endPx, int depthPx) {
        if (endPx <= startPx) {
            startPx = 0;
            endPx = 0;
            depthPx = 0;
        }
        if (startPx == mTopGapStartPx && endPx == mTopGapEndPx && depthPx == mTopGapDepthPx) return;
        mTopGapStartPx = startPx;
        mTopGapEndPx = endPx;
        mTopGapDepthPx = depthPx;
        invalidate();
    }

    /** The view draws nothing but its line, so the gap cuts it there. */
    @Override
    public void draw(Canvas canvas) {
        if (mTopGapEndPx <= mTopGapStartPx) {
            super.draw(canvas);
            return;
        }
        int save = canvas.save();
        try {
            canvas.clipOutRect(mTopGapStartPx, 0, mTopGapEndPx, mTopGapDepthPx);
            super.draw(canvas);
        } finally {
            canvas.restoreToCount(save);
        }
    }
}
