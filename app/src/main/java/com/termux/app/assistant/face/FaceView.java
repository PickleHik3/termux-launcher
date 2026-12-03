package com.termux.app.assistant.face;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;

/**
 * Draws one lane of a {@link FaceDirector} as round dots, dot to gap 10:3: 221 dots for the hero
 * ({@link FaceParams#HERO}), 63 for the mini. Hero on the page is dot 5 dp, gap 1.5 dp; the
 * header mini is dot 2, gap 1; the mini beside the status is dot 3, gap 1. No bitmap and no
 * allocation in {@link #onDraw}; it redraws only when the director delivers a changed frame.
 *
 * <p>A dot's colour is {@code (1-a-w)*off + a*accent + w*white}, mixed per channel. The caller
 * passes the page palette in {@link #setColors}: off is onSurface at 8% over the pane, accent is
 * primary, white is onSurface.
 */
public final class FaceView extends View implements FaceDirector.Listener {
    private final int cols;
    private final int rows;
    private final float dotPx;
    private final float gapPx;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int offA, offR, offG, offB;
    private int accA, accR, accG, accB;
    private int whtA, whtR, whtG, whtB;
    private float[] accent;
    private float[] white;
    private FaceDirector director;

    /** @param width {@link FaceParams#HERO} or {@link FaceParams#MINI} */
    public FaceView(Context context, int width, float dotDp, float gapDp) {
        super(context);
        float density = context.getResources().getDisplayMetrics().density;
        cols = width;
        rows = FaceParams.heightOf(width);
        dotPx = dotDp * density;
        gapPx = gapDp * density;
        setColors(0x14FFFFFF, 0xFF8FD3FF, 0xFFFFFFFF);
    }

    /** Off, accent and white colours (ARGB), from the page's palette. */
    public void setColors(int off, int accentColor, int whiteColor) {
        offA = Color.alpha(off); offR = Color.red(off); offG = Color.green(off); offB = Color.blue(off);
        accA = Color.alpha(accentColor); accR = Color.red(accentColor);
        accG = Color.green(accentColor); accB = Color.blue(accentColor);
        whtA = Color.alpha(whiteColor); whtR = Color.red(whiteColor);
        whtG = Color.green(whiteColor); whtB = Color.blue(whiteColor);
        invalidate();
    }

    /** Listens to {@code d}'s page lane for this view's size while attached. */
    public void bind(FaceDirector d) {
        if (director == d) return;
        if (director != null && isAttachedToWindow()) director.removePageListener(cols, this);
        director = d;
        if (d != null && isAttachedToWindow()) d.addPageListener(cols, this);
    }

    @Override
    public void onFrame(float[] a, float[] w) {
        accent = a;
        white = w;
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (director != null) director.addPageListener(cols, this);
    }

    @Override
    protected void onDetachedFromWindow() {
        if (director != null) director.removePageListener(cols, this);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = (int) Math.ceil(cols * dotPx + (cols - 1) * gapPx);
        int h = (int) Math.ceil(rows * dotPx + (rows - 1) * gapPx);
        setMeasuredDimension(resolveSize(w, widthSpec), resolveSize(h, heightSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float[] a = accent;
        float[] w = white;
        float pitch = dotPx + gapPx;
        float radius = dotPx / 2f;
        float contentW = cols * dotPx + (cols - 1) * gapPx;
        float contentH = rows * dotPx + (rows - 1) * gapPx;
        float x0 = (getWidth() - contentW) / 2f + radius;
        float y0 = (getHeight() - contentH) / 2f + radius;
        int i = 0;
        for (int row = 0; row < rows; row++) {
            float cy = y0 + row * pitch;
            for (int col = 0; col < cols; col++, i++) {
                float ca = a == null ? 0f : a[i];
                float cw = w == null ? 0f : w[i];
                float off = Math.max(0f, 1f - ca - cw);
                paint.setColor(Color.argb(
                        (int) (off * offA + ca * accA + cw * whtA + .5f),
                        (int) (off * offR + ca * accR + cw * whtR + .5f),
                        (int) (off * offG + ca * accG + cw * whtG + .5f),
                        (int) (off * offB + ca * accB + cw * whtB + .5f)));
                canvas.drawCircle(x0 + col * pitch, cy, radius, paint);
            }
        }
    }
}
