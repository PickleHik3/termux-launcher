package com.termux.app.assistant;

import android.content.Context;
import android.util.DisplayMetrics;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.LinearSmoothScroller;
import androidx.recyclerview.widget.RecyclerView;

/**
 * Where the chat stands (ADR 0092 §5). A chat stands on its end; at a question it stands at that one's top, and what
 * is answered comes in under it, until the user scrolls. One asked here has the page for its answer: under a short
 * one stays the room that lets the question stand there. Read anywhere else, it keeps the line at the top as the page
 * gets taller or shorter.
 */
class AssistantThreadLayout extends LinearLayoutManager {
    @NonNull private final RecyclerView thread;
    @NonNull private final AssistantThreadAdapter rows;
    private boolean stands, hasRoom;
    /** The room under the end now, px. */
    private int roomPx;
    /**
     * What is asked may take this much of the screen at most, so that its answer is seen: of more, a pasted log, the last
     * of it. Not of the page: that changes with the keyboard.
     */
    private static final float ASKS_MOST = .3f;
    /** How much of what is asked is therefore over the page's top, px. */
    private int overPx;
    /** The thread as it was last laid out, px. */
    private int tallPx, widePx;
    /** Told where to go since then. */
    private boolean sent;

    AssistantThreadLayout(@NonNull RecyclerView thread, @NonNull AssistantThreadAdapter rows) {
        super(thread.getContext());
        this.thread = thread;
        this.rows = rows;
        setStackFromEnd(true);
    }

    /** Stands at the last question from here on; {@code withRoom}: also where its answer is shorter than the page. */
    void stand(boolean withRoom) {
        stands = true;
        hasRoom = withRoom;
        requestLayout();
    }

    /** Stands where it is; the room is there until another question is asked, or another chat is opened. */
    void letGo() {
        stands = false;
    }

    boolean stands() {
        // Scrolled back to the end of what has room under it, it is at the question again.
        if (!stands && roomPx > 0 && endsInView()) stands = true;
        return stands;
    }

    int roomPx() {
        return roomPx;
    }

    private boolean endsInView() {
        return endsIn(getHeight());
    }

    private boolean endsIn(int tall) {
        View last = findViewByPosition(getItemCount() - 1);
        return last != null && getDecoratedBottom(last) <= tall - getPaddingBottom();
    }

    @Override
    public void scrollToPositionWithOffset(int position, int offset) {
        sent = true;
        super.scrollToPositionWithOffset(position, offset);
    }

    @Override
    public void scrollToPosition(int position) {
        sent = true;
        super.scrollToPosition(position);
    }

    @Override
    public void onLayoutCompleted(RecyclerView.State state) {
        super.onLayoutCompleted(state);
        sent = false;
        tallPx = getHeight();
        widePx = getWidth();
    }

    /** By itself the list keeps its distance to the end, and what is read would go up and down with the page's foot. */
    private void keepTop() {
        if (sent || tallPx == getHeight() || widePx != getWidth() || endsIn(tallPx)) return;
        for (int i = 0; i < getChildCount(); i++) {
            View row = getChildAt(i);
            if (getDecoratedBottom(row) <= 0) continue;
            scrollToPositionWithOffset(getPosition(row), getDecoratedTop(row) - getPaddingTop());
            return;
        }
    }

    @Override
    public int getPaddingBottom() {
        return super.getPaddingBottom() + roomPx;
    }

    @Override
    public void onLayoutChildren(RecyclerView.Recycler recycler, RecyclerView.State state) {
        int at = rows.asked();
        boolean stand = stands() && at >= 0;
        if (stand) scrollToPositionWithOffset(at, offsetOf(at) - overPx);
        else if (!state.isPreLayout()) keepTop();
        super.onLayoutChildren(recycler, state);
        // How tall the question and its answer are was not known before: once more, with the room they leave.
        int over = overOf(at), room = hasRoom && at >= 0 ? roomUnder(at, over) : 0;
        if (room == roomPx && over == overPx) return;
        roomPx = room;
        overPx = over;
        if (stand) scrollToPositionWithOffset(at, offsetOf(at) - overPx);
        super.onLayoutChildren(recycler, state);
    }

    /** How far from the thread's upper end the row at {@code position} begins once it stands there, its gap with it: what is over it is just out of sight. */
    private int offsetOf(int position) {
        return position == 0 ? 0 : -Math.min(getPaddingTop(), gapPx(position));
    }

    private int gapPx(int position) {
        return rows.gapPx(thread.getContext(), position);
    }

    private int overOf(int at) {
        if (at < 0) return 0;
        View first = findViewByPosition(at), last = findViewByPosition(rows.questionBefore(rows.getItemCount()));
        if (first == null || last == null) return overPx;
        return Math.max(0, getDecoratedBottom(last) - getDecoratedTop(first) - Math.round(ASKS_MOST * thread.getResources().getDisplayMetrics().heightPixels));
    }

    private int roomUnder(int at, int over) {
        View question = findViewByPosition(at), last = findViewByPosition(getItemCount() - 1);
        // Of an answer whose end is out of sight that is worked out once it comes ({@link #scrollVerticallyBy}).
        if (last == null || question == null) return 0;
        int tall = getDecoratedBottom(last) - getDecoratedTop(question);
        return Math.max(0, getHeight() - super.getPaddingBottom() - getPaddingTop() - offsetOf(at) + over - tall);
    }

    @Override
    public int scrollVerticallyBy(int dy, RecyclerView.Recycler recycler, RecyclerView.State state) {
        int by = super.scrollVerticallyBy(dy, recycler, state), at = rows.asked();
        // The end came into sight, with room under it that was not known before: that is part of the way.
        if (roomPx == 0 && hasRoom && at >= 0 && (roomPx = roomUnder(at, overPx)) > 0 && by < dy) by += super.scrollVerticallyBy(dy - by, recycler, state);
        if (by != 0) letGo();
        return by;
    }

    /** Goes to the row at {@code position}, which then stands as a question does. */
    void glideTo(int position) {
        LinearSmoothScroller way = new LinearSmoothScroller(thread.getContext()) {
            @Override protected int getVerticalSnapPreference() {
                return SNAP_TO_START;
            }

            @Override public int calculateDtToFit(int viewStart, int viewEnd, int boxStart, int boxEnd, int snapPreference) {
                return super.calculateDtToFit(viewStart, viewEnd, boxStart + offsetOf(position), boxEnd, snapPreference);
            }

            // A long chat is gone through quicker than the list does by itself.
            @Override protected float calculateSpeedPerPixel(DisplayMetrics metrics) {
                return 9f / metrics.densityDpi;
            }
        };
        way.setTargetPosition(position);
        startSmoothScroll(way);
    }
}
