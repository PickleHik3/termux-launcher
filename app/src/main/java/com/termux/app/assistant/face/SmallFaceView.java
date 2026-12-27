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
    private static final float PITCH_DP = 1.4f;
    /** Its room, in cells: the head and as far as it moves with a look, so its round rim is never cut. */
    private static final int ROOM = 32;

    private static final float HEAD_ALPHA = .34f;

    private final DotBatch batch;
    private final float density;
    private final int plain, accent;
    @androidx.annotation.Nullable private float[] coverage, head;
    private float headX, headY;

    public SmallFaceView(@NonNull Context context, int plain, int accent) {
        super(context);
        this.plain = plain;
        this.accent = accent;
        density = context.getResources().getDisplayMetrics().density;
        batch = new DotBatch(density);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(Math.round(ROOM * PITCH_DP * density), Math.round(ROOM * PITCH_DP * density));
    }

    @Override
    public void onBotFrame(@NonNull float[] lit, @NonNull float[] round) {
        coverage = lit;
        head = round;
        invalidate();
    }

    @Override
    public void onBotHead(float x, float y) {
        headX = x;
        headY = y;
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        float cell = PITCH_DP * density;
        batch.start(2 * BotRaster.CELLS);
        for (int c = 0; c < BotRaster.CELLS; c++) {
            float gx = c % BotRaster.COLS + .5f - BotRaster.COLS / 2f;
            float gy = c / BotRaster.COLS + .5f - BotRaster.ROWS / 2f;
            // The head turns a little after the eyes, and leans with the turn.
            float turn = headX * .011f;
            float x = getWidth() / 2f + cell * (gx + .35f * headX - gy * turn);
            float y = getHeight() / 2f + cell * (gy + .43f * headY + gx * turn);
            float v = coverage == null ? 0f : coverage[c];
            if (v > BotView.LIT_MIN) {
                float radius = BotView.LIT_RADIUS * cell * (.95f + .55f * v);
                batch.add(x, y, BotView.GLOW_RADIUS * radius, BotView.GLOW_ALPHA * v, true);
                batch.add(x, y, radius, .3f + .7f * v, true);
            } else {
                float h = head == null ? 0f : head[c];
                DotSheetView.addUnlit(batch, x, y, DotSheetView.mix(.3f * density, DotSheetView.headRadius(cell), h),
                    DotSheetView.mix(DotSheetView.smallAlpha(gx, gy), HEAD_ALPHA, h), h);
            }
        }
        batch.draw(canvas, plain, accent);
    }
}
