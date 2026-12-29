package com.termux.app.assistant;

import android.content.Context;
import android.content.res.Configuration;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ScrollView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

/**
 * The row of a question about a command, no taller than the thread: its title and its buttons stay in
 * view, and a long command scrolls between them.
 */
final class AssistantAskFrame extends FrameLayout {
    /** The command asked about; null for a row that asks nothing. */
    @Nullable private Command command;
    /** Told when the screen was turned or resized. */
    @Nullable Runnable onTurned;
    private final OnLayoutChangeListener resized = (v, l, t, r, b, ol, ot, or, ob) -> {
        if (command != null && b - t != ob - ot) post(this::requestLayout);
    };

    AssistantAskFrame(@NonNull Context context) {
        super(context);
    }

    void asksAbout(@Nullable Command command) {
        this.command = command;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (getParent() instanceof RecyclerView) ((View) getParent()).addOnLayoutChangeListener(resized);
    }

    @Override
    protected void onDetachedFromWindow() {
        if (getParent() instanceof RecyclerView) ((View) getParent()).removeOnLayoutChangeListener(resized);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (onTurned != null) onTurned.run();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        if (command != null) give(command, Integer.MAX_VALUE);
        super.onMeasure(widthSpec, heightSpec);
        if (command == null || !(getParent() instanceof RecyclerView)) return;
        int over = getMeasuredHeight() - AssistantChatView.readRoomPx((RecyclerView) getParent());
        if (over <= 0) return;
        give(command, Math.max(command.leastPx, command.getMeasuredHeight() - over));
        super.onMeasure(widthSpec, heightSpec);
    }

    /** Has the command, and what it stands in, measured afresh with no more than {@code px}. */
    private void give(@NonNull Command command, int px) {
        if (command.mostPx == px) return;
        command.mostPx = px;
        for (View v = command; v != this; v = (View) v.getParent()) v.forceLayout();
    }

    /** All of a command where there is room, else as much as fits, fading where it goes on. */
    static final class Command extends ScrollView {
        private static final int LEAST_DP = 36, FADE_DP = 28;
        private final int leastPx;
        private int mostPx = Integer.MAX_VALUE;
        private float downX, downY;

        Command(@NonNull Context context, @NonNull View line) {
            super(context);
            leastPx = AssistantUi.dp(context, LEAST_DP);
            addView(line, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            setVerticalFadingEdgeEnabled(true);
            setOverScrollMode(OVER_SCROLL_NEVER);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            super.onMeasure(widthSpec, mostPx == Integer.MAX_VALUE ? heightSpec
                : MeasureSpec.makeMeasureSpec(mostPx, MeasureSpec.AT_MOST));
        }

        /** The fade takes a quarter at most: the one line a low screen has room for stays readable. */
        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            setFadingEdgeLength(Math.min(AssistantUi.dp(getContext(), FADE_DP), h / 4));
        }

        /** A finger that moves up or down here scrolls the command, not the chat; one that moves across still turns the page. */
        @Override
        public boolean dispatchTouchEvent(@NonNull MotionEvent e) {
            if (canScrollVertically(1) || canScrollVertically(-1)) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    downX = e.getX();
                    downY = e.getY();
                    getParent().requestDisallowInterceptTouchEvent(true);
                } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                    float across = Math.abs(e.getX() - downX);
                    if (across > Math.abs(e.getY() - downY) && across > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                        getParent().requestDisallowInterceptTouchEvent(false);
                    }
                }
            }
            return super.dispatchTouchEvent(e);
        }
    }
}
