package com.termux.app.assistant.cursor;

import android.content.Context;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.View;
import android.view.animation.AnimationUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.DockAssistant;
import com.termux.app.controlbar.SignTurn;

/** The Assistant's cursor as a view of its own: only it is drawn again while it turns. */
public final class CursorView extends View {

    private final CursorSign sign = new CursorSign();
    private final SignTurn turn;
    private final int size;
    @Nullable private DockAssistant.State state;
    private int colour;

    public CursorView(@NonNull Context context, float sizeDp) {
        super(context);
        size = Math.round(sizeDp * context.getResources().getDisplayMetrics().density);
        turn = new SignTurn(context, this::invalidate);
        // What stands beside it says the state in words.
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void show(@NonNull DockAssistant.State state, int colour) {
        this.state = state;
        this.colour = colour;
        turn.read();
        sign.show(state, colour, SystemClock.uptimeMillis(), turn.isStill());
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(resolveSize(size, widthSpec), resolveSize(size, heightSpec));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (state == null) return;
        long now = AnimationUtils.currentAnimationTimeMillis();
        // What may move can have changed since it was told.
        sign.show(state, colour, now, turn.isStill());
        sign.draw(canvas, getWidth() / 2f, getHeight() / 2f, Math.min(getWidth(), getHeight()), now);
        turn.drawn(sign, now);
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        turn.setSeen(visible);
        if (visible) invalidate();
    }
}
