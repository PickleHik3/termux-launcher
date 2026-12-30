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

    private final SmallFacePainter painter;
    private final float density;
    private final int plain, accent;
    @androidx.annotation.Nullable private float[] coverage, head;
    private float headX, headY;

    public SmallFaceView(@NonNull Context context, int plain, int accent) {
        super(context);
        this.plain = plain;
        this.accent = accent;
        density = context.getResources().getDisplayMetrics().density;
        painter = new SmallFacePainter(density);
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
        painter.draw(canvas, getWidth() / 2f, getHeight() / 2f, PITCH_DP * density, coverage, head, 1f, headX, headY, true, null,
            plain, accent);
    }
}
