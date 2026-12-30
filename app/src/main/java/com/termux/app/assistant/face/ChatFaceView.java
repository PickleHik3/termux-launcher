package com.termux.app.assistant.face;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The face in a chat: its features alone, no larger than a finger. It is one view that goes from place to place
 * ({@link #stand}), so it is never seen twice; made larger it lies exactly over the sheet's own face, which it
 * takes over from and gives back to.
 */
public final class ChatFaceView extends View implements BotDirector.Sink {
    /** From dot to dot in a chat. */
    public static final float CELL_DP = 2.4f;
    /** Room for the dots that stand furthest out as the head leans, in cells. */
    private static final int EDGE = 2;

    private final SmallFacePainter painter;
    private final float cell;
    @Nullable private BotDirector director;
    @Nullable private float[] coverage, head;
    private float headShare;
    private int plain, accent;

    public ChatFaceView(@NonNull Context context) {
        super(context);
        float density = context.getResources().getDisplayMetrics().density;
        cell = CELL_DP * density;
        painter = new SmallFacePainter(density);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void setColors(int plain, int accent) {
        this.plain = plain;
        this.accent = accent;
        invalidate();
    }

    /** Takes the face from {@code d}; null lets it go. */
    public void bind(@Nullable BotDirector d) {
        if (director == d) return;
        if (director != null) director.setSink(null);
        director = d;
        if (d != null) d.setSink(this);
    }

    /** The middle of the features, in the parent's px, their pitch, and how much of the head is behind them. */
    public void stand(float x, float y, float cellPx, float head) {
        float scale = cellPx / cell;
        setTranslationX(x - getWidth() / 2f);
        // The features stand a little over the middle of the cells.
        setTranslationY(y - getHeight() / 2f);
        setScaleX(scale);
        setScaleY(scale);
        if (headShare == head) return;
        headShare = head;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(Math.round((BotRaster.COLS + 2 * EDGE) * cell), Math.round((BotRaster.ROWS + 2 * EDGE) * cell));
    }

    @Override
    public void onBotFrame(@NonNull float[] lit, @NonNull float[] round) {
        coverage = lit;
        head = round;
        invalidate();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        painter.draw(canvas, getWidth() / 2f, getHeight() / 2f, cell, coverage, headShare > 0f ? head : null, headShare, 0f, 0f, false, null,
            plain, accent);
    }
}
