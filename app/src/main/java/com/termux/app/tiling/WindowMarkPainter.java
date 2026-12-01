package com.termux.app.tiling;

import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import androidx.annotation.NonNull;

import com.termux.app.terminal.WindowStateMark;

/**
 * Draws a window's state badge (#488) where {@link WindowMarkLook} places it: a capsule in the
 * mark's colour with its glyph, a bell (needs attention) or a tick (finished), stroked as the
 * board's 24-unit drawings are. One per view that draws badges; nothing is allocated per frame.
 */
public final class WindowMarkPainter {

    @NonNull private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final RectF mBox = new RectF();
    @NonNull private final Matrix mMatrix = new Matrix();
    @NonNull private final Path mDrawn = new Path();
    /** The bell and the tick in their 24-unit drawings. */
    @NonNull private static final Path BELL = bell();
    @NonNull private static final Path TICK = tick();

    public WindowMarkPainter() {
        mPaint.setStrokeCap(Paint.Cap.ROUND);
        mPaint.setStrokeJoin(Paint.Join.ROUND);
    }

    /** {@code mark}'s badge in the box ({@code left}, {@code top}, {@code right}, {@code bottom}); none draws nothing. */
    public void draw(@NonNull Canvas canvas, @NonNull WindowStateMark mark, float left, float top,
                     float right, float bottom, float density) {
        if (!WindowMarkLook.draws(mark) || right <= left || bottom <= top) return;
        mBox.set(left, top, right, bottom);
        float radius = mBox.height() / 2f;
        mPaint.setStyle(Paint.Style.FILL);
        mPaint.setColor(WindowMarkLook.fill(mark));
        canvas.drawRoundRect(mBox, radius, radius, mPaint);
        float scale = mBox.height() / (WindowMarkLook.HEIGHT_DP * density);
        float glyph = WindowMarkLook.GLYPH_DP * density * scale;
        float units = glyph / 24f;
        mMatrix.setScale(units, units);
        mMatrix.postTranslate(mBox.centerX() - glyph / 2f, mBox.centerY() - glyph / 2f);
        mDrawn.reset();
        mDrawn.addPath(mark == WindowStateMark.FINISHED ? TICK : BELL, mMatrix);
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeWidth(WindowMarkLook.GLYPH_STROKE * units);
        mPaint.setColor(WindowMarkLook.ink(mark));
        canvas.drawPath(mDrawn, mPaint);
    }

    /** The board's bell: {@code M6 16v-5a6 6 0 0 1 12 0v5l2 2H4z M10 20a2 2 0 0 0 4 0}. */
    @NonNull
    private static Path bell() {
        Path p = new Path();
        p.moveTo(6f, 16f);
        p.lineTo(6f, 11f);
        p.arcTo(new RectF(6f, 5f, 18f, 17f), 180f, 180f, false);
        p.lineTo(18f, 16f);
        p.lineTo(20f, 18f);
        p.lineTo(4f, 18f);
        p.close();
        p.moveTo(10f, 20f);
        p.arcTo(new RectF(10f, 18f, 14f, 22f), 180f, -180f, false);
        return p;
    }

    /** The board's tick: {@code M5 12.5l4.5 4.5L19 7.5}. */
    @NonNull
    private static Path tick() {
        Path p = new Path();
        p.moveTo(5f, 12.5f);
        p.lineTo(9.5f, 17f);
        p.lineTo(19f, 7.5f);
        return p;
    }
}
