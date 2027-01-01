package com.termux.app.assistant.cursor;

import android.content.Context;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.View;
import android.view.animation.AnimationUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.DockAssistant;
import com.termux.app.controlbar.DockAssistantSign;
import com.termux.app.controlbar.SignTurn;

/** The Assistant's sign as a view of its own: only it is drawn again while it turns. */
public final class CursorView extends View {

    private final DockAssistantSign sign;
    private final SignTurn turn;
    private final int size;
    @Nullable private DockAssistant.State state;
    private int colour;

    /** The cursor, as on the Assistant's page. */
    public CursorView(@NonNull Context context, float sizeDp) {
        this(context, sizeDp, new CursorSign());
    }

    /** The cursor in its speech bubble, as everywhere else. */
    @NonNull
    public static CursorView inBubble(@NonNull Context context, float sizeDp) {
        return new CursorView(context, sizeDp, new BubbleSign());
    }

    private CursorView(@NonNull Context context, float sizeDp, @NonNull DockAssistantSign sign) {
        super(context);
        this.sign = sign;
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
