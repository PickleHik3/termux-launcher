package com.termux.app.assistant;

import android.content.Context;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.page.PlaceLine;
import com.termux.app.touch.OneFinger;

/**
 * The page's one view while it is open in a place's Dock (ADR 0099), in the room of that one's rows: called, its field
 * alone, for a question about what is on the screen; looked into, the chat over it as a text. A tap beside it puts it
 * away. Main thread.
 */
final class AssistantDockChat implements AssistantPageView.InDock {

    interface Host {
        /** The page's view, off the wall, until {@link #takeBack}; {@code wanted} runs when the wall needs it sooner. Null for no page. */
        @Nullable AssistantPageView lend(@NonNull Runnable wanted);

        void takeBack();

        /** The room over the keyboard, or the screen's edge, for all the Dock may be, px. */
        int roomPx();

        /** The keyboard stands under the Dock. */
        boolean typing();

        void goToPage();

        /** It opened, or it is away. */
        void changed(boolean open);
    }

    /** Of the room: the chat, and a card, which has more to show at once. Over the keyboard so much of the place stays in sight, dp. */
    private static final float CHAT = .5f, CARD = .62f;
    private static final int LEFT_DP = 104, LEAST_DP = 160;

    private final Context context;
    private final Host host;
    private final PlaceLine place;
    private final int[] at = new int[2];
    private int ink = android.graphics.Color.WHITE, accent = android.graphics.Color.WHITE;
    @Nullable private AssistantPageView page;
    @Nullable private Stage stage;
    private boolean called;

    AssistantDockChat(@NonNull Context context, @NonNull PlaceLine place, @NonNull Host host) {
        this.context = context;
        this.place = place;
        this.host = host;
    }

    boolean isOpen() {
        return page != null;
    }

    /** With its field alone. */
    boolean isCalled() {
        return called;
    }

    @Nullable
    AssistantPageView page() {
        return page;
    }

    void wear(int ink, int accent) {
        if (this.ink == ink && this.accent == accent) return;
        this.ink = ink;
        this.accent = accent;
        if (page != null) page.dressInDock();
    }

    /** The field, for a question about {@code seen}, with {@code first} done there; false when there is no page for it. */
    boolean call(@NonNull AssistantSeen seen, @NonNull java.util.function.Consumer<AssistantPageView> first) {
        if (page == null && !open(true)) return false;
        page.beginCall(seen);
        seen.whenPictured(picture -> {
            if (page == null || !page.callSees(seen, picture)) seen.forget();
        });
        first.accept(page);
        return true;
    }

    /** The chat {@code id}, or for 0 the one that was open. */
    boolean lookIn(long id) {
        if (page == null && !open(false)) return false;
        if (id > 0L) page.showChat(id);
        return true;
    }

    private boolean open(boolean calls) {
        AssistantPageView lent = host.lend(this::close);
        if (lent == null) return false;
        page = lent;
        called = calls;
        // Before it is seen: what it shows then is what it was opened for.
        lent.standIn(this, calls);
        stage = new Stage(context, this::onBack, lent::setOverEdgePx);
        stage.addView(lent, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        place.setLine(stage, true);
        host.changed(true);
        return true;
    }

    /** Puts it away. What was typed and not sent stays in the field. */
    void close() {
        AssistantPageView lent = page;
        Stage from = stage;
        if (lent == null || from == null) return;
        lent.leaveField();
        page = null;
        stage = null;
        called = false;
        lent.endCall();
        from.removeView(lent);
        lent.standIn(null, false);
        host.takeBack();
        // Whoever is told says what the Dock shows now: the line, or its rows alone.
        host.changed(false);
    }

    /** Back: what is open in it goes first, then the keyboard, then the chat. */
    boolean onBack() {
        if (page == null) return false;
        // A call with nothing written is put away whole; a new user's key goes back to who answers.
        if (!page.stepsBack() && (called && page.isFieldEmpty() || !page.handleBack())) close();
        return true;
    }

    // ------------------------------------------------------------------------------- a tap beside it

    private final OneFinger tap = new OneFinger();
    private boolean beside;
    private float downX, downY;

    /** Every touch of the window, on its way to who takes it: a tap on the place over the Dock puts the chat away, and is still the place's. */
    void watch(@NonNull MotionEvent ev) {
        if (stage == null) return;
        // Two fingers are no tap.
        if (ev.getPointerCount() > 1) beside = false;
        switch (tap.read(ev)) {
            case MotionEvent.ACTION_DOWN:
                stage.getLocationInWindow(at);
                downX = tap.x();
                downY = tap.y();
                beside = stage.isLaidOut() && downY < at[1] - AssistantUi.dp(context, 16);
                break;
            case MotionEvent.ACTION_MOVE:
                // Scrolling what is over it goes on beside the chat.
                if (Math.hypot(tap.x() - downX, tap.y() - downY) > ViewConfiguration.get(context).getScaledTouchSlop()) beside = false;
                break;
            case MotionEvent.ACTION_UP:
                if (beside && ev.getEventTime() - ev.getDownTime() < ViewConfiguration.getLongPressTimeout()) stage.post(this::close);
                beside = false;
                break;
            case MotionEvent.ACTION_CANCEL:
                beside = false;
                break;
            default:
        }
    }

    // ------------------------------------------------------------------------------- what the chat asks

    @Override public int ink() { return ink; }

    @Override public int accent() { return accent; }

    @Override
    public int mostPx(boolean card) {
        int room = host.roomPx(), least = AssistantUi.dp(context, LEAST_DP);
        int most = host.typing() ? room - AssistantUi.dp(context, LEFT_DP) : Math.round(room * (card ? CARD : CHAT));
        return Math.max(Math.min(least, room), most);
    }

    @Override
    public void looks() {
        called = false;
        if (page != null) page.requestLayout();
    }

    @Override
    public void openPage() {
        if (page != null) page.keepCall();
        close();
        host.goToPage();
    }

    /**
     * The room the page's view stands in. A swipe up or down in it is the chat's: down does what Back does where there is
     * nothing to scroll back to, and none leaves the place as one on the Dock's own rows would.
     */
    private static final class Stage extends FrameLayout implements PlaceLine.Rises {
        private static final int FIRES_DP = 40;
        private final Runnable back;
        private final java.util.function.IntConsumer overEdge;
        private final OneFinger finger = new OneFinger();
        private float downX, downY;
        /** The finger's way is still open; and it is the way back. */
        private boolean open, goes;

        Stage(@NonNull Context context, @NonNull Runnable back, @NonNull java.util.function.IntConsumer overEdge) {
            super(context);
            this.back = back;
            this.overEdge = overEdge;
        }

        @Override
        public void setOverEdgePx(int px) {
            overEdge.accept(px);
        }

        /** To the Dock under it: nothing here is a swipe of its own. */
        @Override
        public boolean canScrollVertically(int direction) {
            return true;
        }

        @Override
        public boolean onInterceptTouchEvent(@NonNull MotionEvent e) {
            return follow(e);
        }

        @Override
        public boolean onTouchEvent(@NonNull MotionEvent e) {
            if (follow(e) && finger.y() - downY > AssistantUi.dp(getContext(), FIRES_DP)) {
                goes = false;
                post(back);
            }
            return true;
        }

        /** Whether the finger is on the way back, over a child that takes its touches or over none. */
        private boolean follow(@NonNull MotionEvent e) {
            switch (finger.read(e)) {
                case MotionEvent.ACTION_DOWN:
                    downX = finger.x();
                    downY = finger.y();
                    open = true;
                    goes = false;
                    return false;
                case MotionEvent.ACTION_MOVE:
                    float down = finger.y() - downY, across = Math.abs(finger.x() - downX);
                    if (open && Math.max(Math.abs(down), across) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                        open = false;
                        goes = down > across && !scrollsBack(this, downX, downY);
                    }
                    return goes;
                case OneFinger.NOT_ITS:
                    return false;
                default:
                    open = false;
                    goes = false;
                    return false;
            }
        }

        /** Something under the finger has more over it, or is a text being written, whose caret the finger moves. */
        private static boolean scrollsBack(@NonNull ViewGroup in, float x, float y) {
            for (int i = in.getChildCount() - 1; i >= 0; i--) {
                View child = in.getChildAt(i);
                float cx = x + in.getScrollX() - child.getX(), cy = y + in.getScrollY() - child.getY();
                if (child.getVisibility() != VISIBLE || cx < 0 || cy < 0 || cx >= child.getWidth() || cy >= child.getHeight()) continue;
                if (child.canScrollVertically(-1)) return true;
                if (child instanceof android.widget.EditText && child.isFocused() && ((android.widget.EditText) child).length() > 0) return true;
                if (child instanceof ViewGroup && scrollsBack((ViewGroup) child, cx, cy)) return true;
            }
            return false;
        }

        /** A line that is scrolled into sight is the thread's own: the Dock around it stays. */
        @Override
        public boolean requestChildRectangleOnScreen(@NonNull View child, @NonNull Rect rectangle, boolean immediate) {
            return false;
        }
    }
}
