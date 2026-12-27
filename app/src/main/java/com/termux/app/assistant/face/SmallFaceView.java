package com.termux.app.assistant.face;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;

import androidx.annotation.NonNull;

/**
 * The face on its own, its dots drawn close together: what the sheet's small face is, in a card. It
 * redraws only when its {@link BotDirector} delivers a frame.
 */
public final class SmallFaceView extends View implements BotDirector.Sink {
    /** From dot to dot. */
    private static final float PITCH_DP = 1.3f;

    private final DotBatch batch;
    private final float density;
    private final float[] near = new float[BotRaster.CELLS], lid = new float[BotRaster.CELLS];
    private final int plain, accent;
    @androidx.annotation.Nullable private float[] coverage;
    private float leanX, leanY, blink, headX, headY;

    public SmallFaceView(@NonNull Context context, int plain, int accent) {
        super(context);
        this.plain = plain;
        this.accent = accent;
        density = context.getResources().getDisplayMetrics().density;
        batch = new DotBatch(density);
        BotView.weigh(near, lid);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(Math.round(BotRaster.COLS * PITCH_DP * density), Math.round(BotRaster.ROWS * PITCH_DP * density));
    }

    @Override
    public void onBotFrame(@NonNull float[] cov, float lookX, float lookY, float shut) {
        coverage = cov;
        leanX = BotView.LEAN * lookX;
        leanY = BotView.LEAN * lookY;
        blink = shut;
        invalidate();
    }

    @Override
    public void onBotHead(float x, float y) {
        headX = x;
        headY = y;
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        float cell = PITCH_DP * density, eyeRow = BotRaster.EYE_Y - BotRaster.ROWS / 2f;
        batch.start(2 * BotRaster.CELLS);
        for (int c = 0; c < BotRaster.CELLS; c++) {
            float gx = c % BotRaster.COLS + .5f - BotRaster.COLS / 2f;
            float gy = c / BotRaster.COLS + .5f - BotRaster.ROWS / 2f;
            // The head turns a little after the eyes, and leans with the turn.
            float turn = headX * .011f;
            float x = getWidth() / 2f + cell * (gx + leanX * near[c] + .35f * headX - gy * turn);
            float y = getHeight() / 2f + cell * (gy + leanY * near[c] - (gy - eyeRow) * .4f * lid[c] * blink + .43f * headY + gx * turn);
            float v = coverage == null ? 0f : coverage[c];
            if (v > BotView.LIT_MIN) {
                float radius = BotView.LIT_RADIUS * cell * (.95f + .55f * v);
                batch.add(x, y, BotView.GLOW_RADIUS * radius, BotView.GLOW_ALPHA * v, true);
                batch.add(x, y, radius, .3f + .7f * v, true);
            } else {
                batch.add(x, y, .3f * density, DotSheetView.smallAlpha(gx, gy), false);
            }
        }
        batch.draw(canvas, plain, accent);
    }
}
