package com.termux.app.tiling.desktop;

import android.os.SystemClock;
import android.view.Choreographer;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.view.TerminalView;

/**
 * Workspace Trackpad mode's hands (ADR 0046): turns the fingers the desktop hands it into one
 * cursor over every window. The pure parts decide ({@link TrackpadGesture}, {@link CursorTarget},
 * {@link CursorShapePolicy}); this applies them. A terminal under the cursor gets
 * {@link TerminalView#workspacePointer}; any other window's content gets mouse events, the path a
 * real mouse takes (a Linux window's pointer, the Display's cursor). A hold on a window's top bar
 * lifts it through the desktop's own carry. Nothing is allocated per move: synthetic events are
 * obtained and recycled, the scene is refilled on a finger's down only.
 */
final class WorkspaceTrackpad implements TrackpadGesture.Sink {

    /** What it needs of the desktop view. Positions are in the desktop's px. */
    interface Desk {
        /** The windows on screen now, and the gaps between them. */
        void fillScene(@NonNull CursorTarget.Scene scene);

        /** The area the cursor stays in: the Workspace above the bar and the keyboard, as {l, t, r, b}. */
        void cursorArea(@NonNull float[] out);

        /** Window {@code windowId}'s content view (a terminal's {@link TerminalView} or another kind's), or null. */
        @Nullable View contentOf(long windowId);

        /** What a press at window-local x on window {@code windowId}'s top bar lands on ({@link TabStripLayout#ON_TAB} …). */
        int headerPartAt(long windowId, float localX);

        /** A click on window {@code windowId}'s top bar at window-local ({@code x}, {@code y}), as a tap there. */
        void clickHeader(long windowId, float x, float y, long time);

        /** Lifts window {@code windowId} by its top bar at window-local x, the cursor at ({@code x}, {@code y}); true when carried. */
        boolean pickUp(long windowId, float localX, float x, float y);

        void carryMoved(float x, float y);

        /** The carry ends: dropped by the cursor's rule, or put back. */
        void carryEnded(boolean drop, float x, float y);

        /** A click on window {@code windowId}: it takes focus. */
        void pressWindow(long windowId);

        /** The desktop's on-window offset into {@code out}, for content views' own offsets. */
        void locationInWindow(@NonNull int[] out);

        /** Whether window {@code windowId} shows a terminal. */
        boolean isTerminal(long windowId);

        /** Whether window {@code windowId} is a Linux app's. */
        boolean isLinux(long windowId);
    }

    /** One scroll notch of a mouse wheel, in px of content, for content that reads wheel axes. */
    private static final float WHEEL_PX = 15f;

    @NonNull private final Desk mDesk;
    @NonNull private final WorkspaceCursor mCursor;
    @NonNull private final TrackpadGesture mGesture = new TrackpadGesture();
    @NonNull private final CursorTarget.Scene mScene = new CursorTarget.Scene();
    @NonNull private final CursorTarget.Result mTarget = new CursorTarget.Result();
    @NonNull private final float[] mArea = new float[4];
    @NonNull private final int[] mDeskAt = new int[2];
    @NonNull private final int[] mViewAt = new int[2];
    @NonNull private final MotionEvent.PointerProperties[] mProps = {new MotionEvent.PointerProperties()};
    @NonNull private final MotionEvent.PointerCoords[] mCoords = {new MotionEvent.PointerCoords()};
    private final Runnable mHold = this::holdDue;
    private boolean mActive;
    /** The window the cursor last hovered, for leave and enter; and the one a press went to. */
    private long mHovered = CursorTarget.NO_WINDOW;
    private long mPressedOn = CursorTarget.NO_WINDOW;
    private int mPressedButton;
    private boolean mPressedHeader;
    private long mDownTime;
    private boolean mCarrying;

    WorkspaceTrackpad(@NonNull Desk desk, @NonNull WorkspaceCursor cursor) {
        mDesk = desk;
        mCursor = cursor;
        float density = cursor.getResources().getDisplayMetrics().density;
        mGesture.configure(ViewConfiguration.get(cursor.getContext()).getScaledTouchSlop(), 16f * density);
        mScene.minHeaderPx = 24f * density;
        mProps[0].id = 0;
        mProps[0].toolType = MotionEvent.TOOL_TYPE_MOUSE;
    }

    /** The mode became active (shown) or was set aside or turned off (hidden, any gesture ended). */
    void setActive(boolean active) {
        if (mActive == active) return;
        mActive = active;
        if (!active) {
            mGesture.event(TrackpadGesture.CANCEL, 0, 0f, 0f, 0f, 0f, SystemClock.uptimeMillis(), this);
            mCursor.removeCallbacks(mHold);
            leaveHovered(SystemClock.uptimeMillis());
        } else {
            areaChanged();
            refreshShape();
        }
        mCursor.show(active);
    }

    boolean isActive() {
        return mActive;
    }

    /** No finger on the trackpad: what a double Esc needs. */
    boolean idle() {
        return mGesture.idle();
    }

    boolean carrying() {
        return mCarrying;
    }

    /** The Workspace's area changed (the keyboard rose or fell, the screen turned): the cursor stays inside. */
    void areaChanged() {
        mDesk.cursorArea(mArea);
        mGesture.setArea(mArea[0], mArea[1], mArea[2], mArea[3]);
        mCursor.moveTo(mGesture.x(), mGesture.y());
    }

    /** One touch event the desktop gave the trackpad, in the desktop's px. */
    void onTouch(@NonNull MotionEvent ev) {
        int count = Math.min(2, ev.getPointerCount());
        float x1 = count > 1 ? ev.getX(1) : 0f;
        float y1 = count > 1 ? ev.getY(1) : 0f;
        long time = ev.getEventTime();
        int action;
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                action = TrackpadGesture.DOWN;
                mDesk.fillScene(mScene);
                mCursor.removeCallbacks(mHold);
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                action = TrackpadGesture.POINTER_DOWN;
                break;
            case MotionEvent.ACTION_MOVE:
                action = TrackpadGesture.MOVE;
                break;
            case MotionEvent.ACTION_POINTER_UP:
                action = TrackpadGesture.POINTER_UP;
                break;
            case MotionEvent.ACTION_UP:
                action = TrackpadGesture.UP;
                break;
            case MotionEvent.ACTION_CANCEL:
                action = TrackpadGesture.CANCEL;
                break;
            default:
                return;
        }
        mGesture.event(action, count, ev.getX(0), ev.getY(0), x1, y1, time, this);
        if (action == TrackpadGesture.DOWN && mGesture.idle() == false && !mGesture.pressed()) {
            mCursor.postDelayed(mHold, TrackpadGesture.HOLD_MS);
        } else if (action != TrackpadGesture.DOWN) {
            mCursor.removeCallbacks(mHold);
        }
        if (action == TrackpadGesture.UP || action == TrackpadGesture.CANCEL) refreshShape();
    }

    private void holdDue() {
        mGesture.holdDue(SystemClock.uptimeMillis(), this);
    }

    // ---- TrackpadGesture.Sink ---------------------------------------------------------------------

    @Override
    public void moved(float x, float y, long time) {
        mCursor.moveTo(x, y);
        if (mCarrying) {
            mDesk.carryMoved(x, y);
            return;
        }
        CursorTarget.at(mScene, x, y, mTarget);
        if (mTarget.windowId != mHovered) leaveHovered(time);
        if (mPressedOn != CursorTarget.NO_WINDOW && !mPressedHeader) {
            // A held button drags in the window it went down in, wherever the cursor goes.
            send(mPressedOn, TerminalView.POINTER_MOVE, mPressedButton, x, y, time);
        } else if (mTarget.part == CursorTarget.Part.BODY) {
            mHovered = mTarget.windowId;
            send(mTarget.windowId, TerminalView.POINTER_MOVE, 0, x, y, time);
        }
        refreshShape();
    }

    @Override
    public void button(int button, boolean down, long time) {
        float x = mGesture.x();
        float y = mGesture.y();
        if (down) {
            CursorTarget.at(mScene, x, y, mTarget);
            if (mTarget.windowId == CursorTarget.NO_WINDOW) return;
            mPressedOn = mTarget.windowId;
            mPressedButton = button;
            mPressedHeader = mTarget.part == CursorTarget.Part.HEADER;
            mDownTime = time;
            mDesk.pressWindow(mTarget.windowId);
            if (mPressedHeader) {
                if (button == TrackpadGesture.LEFT) mDesk.clickHeader(mTarget.windowId, mTarget.localX, mTarget.localY, time);
            } else {
                send(mTarget.windowId, TerminalView.POINTER_DOWN, button, x, y, time);
            }
        } else {
            long on = mPressedOn;
            boolean header = mPressedHeader;
            mPressedOn = CursorTarget.NO_WINDOW;
            mPressedHeader = false;
            if (on != CursorTarget.NO_WINDOW && !header) send(on, TerminalView.POINTER_UP, button, x, y, time);
        }
        refreshShape();
    }

    @Override
    public void scroll(float dx, float dy, long time) {
        float x = mGesture.x();
        float y = mGesture.y();
        CursorTarget.at(mScene, x, y, mTarget);
        if (mTarget.part != CursorTarget.Part.BODY) return;
        long id = mTarget.windowId;
        flushMove();
        View view = mDesk.contentOf(id);
        if (view instanceof TerminalView) {
            ((TerminalView) view).workspacePointer(TerminalView.POINTER_SCROLL, 0, dx, dy, time);
        } else if (view != null && (dx != 0f || dy != 0f)) {
            dispatchGeneric(view, MotionEvent.ACTION_SCROLL, x, y, -dx / WHEEL_PX, -dy / WHEEL_PX, time);
        }
    }

    @Override
    public boolean hold(float x, float y, long time) {
        CursorTarget.at(mScene, x, y, mTarget);
        if (mTarget.part != CursorTarget.Part.HEADER) return false;
        int on = mDesk.headerPartAt(mTarget.windowId, mTarget.localX);
        if (on != TabStripLayout.ON_TAB && on != TabStripLayout.ON_GRIP) return false;
        mCarrying = mDesk.pickUp(mTarget.windowId, mTarget.localX, x, y);
        refreshShape();
        return mCarrying;
    }

    @Override
    public void holdEnded(boolean drop, long time) {
        if (!mCarrying) return;
        mCarrying = false;
        mDesk.carryEnded(drop, mGesture.x(), mGesture.y());
        mDesk.fillScene(mScene);
        refreshShape();
    }

    // ---- applying it ------------------------------------------------------------------------------

    /** The shape for what is under the cursor now; the view redraws only when it changes. */
    private void refreshShape() {
        float x = mGesture.x();
        float y = mGesture.y();
        CursorTarget.at(mScene, x, y, mTarget);
        long id = mTarget.windowId;
        CursorShapePolicy.Content content = id == CursorTarget.NO_WINDOW ? CursorShapePolicy.Content.OTHER
            : mDesk.isTerminal(id) ? CursorShapePolicy.Content.TERMINAL
            : mDesk.isLinux(id) ? CursorShapePolicy.Content.LINUX : CursorShapePolicy.Content.OTHER;
        boolean onHandle = mTarget.part == CursorTarget.Part.HEADER
            && mDesk.headerPartAt(id, mTarget.localX) == TabStripLayout.ON_GRIP;
        boolean link = false;
        if (content == CursorShapePolicy.Content.TERMINAL && mTarget.part == CursorTarget.Part.BODY) {
            View view = mDesk.contentOf(id);
            if (view instanceof TerminalView && toView(view, x, y)) {
                link = ((TerminalView) view).workspacePointerOverLink(mCoords[0].x, mCoords[0].y);
            }
        }
        // Linux clients' own cursor shapes are not reported by the host yet: null keeps the default.
        mCursor.setShape(CursorShapePolicy.choose(mTarget.part, onHandle, content, link, null, mCarrying,
            mGesture.pressed()));
    }

    /** The cursor left the window it hovered: a window that is not a terminal hears a leave. */
    private void leaveHovered(long time) {
        long id = mHovered;
        mHovered = CursorTarget.NO_WINDOW;
        if (id == CursorTarget.NO_WINDOW) return;
        flushMove();
        View view = mDesk.contentOf(id);
        if (view != null && !(view instanceof TerminalView)) {
            dispatchGeneric(view, MotionEvent.ACTION_HOVER_EXIT, mGesture.x(), mGesture.y(), 0f, 0f, time);
        }
    }

    /** One pointer event to window {@code id}'s content at desktop point ({@code x}, {@code y}). */
    private void send(long id, int action, int button, float x, float y, long time) {
        View view = mDesk.contentOf(id);
        if (view == null) return;
        if (view instanceof TerminalView) {
            if (!toView(view, x, y)) return;
            ((TerminalView) view).workspacePointer(action, button, mCoords[0].x, mCoords[0].y, time);
            return;
        }
        if (action == TerminalView.POINTER_MOVE) {
            // Motion for a Linux window or the Display is sent once a frame, the last position.
            mMoveId = id;
            mMoveButton = button;
            mMoveX = x;
            mMoveY = y;
            mMoveTime = time;
            if (!mMovePosted) {
                mMovePosted = true;
                Choreographer.getInstance().postFrameCallback(mMoveFrame);
            }
            return;
        }
        // Any other event for a window comes after the motion that preceded it.
        flushMove();
        switch (action) {
            case TerminalView.POINTER_DOWN:
                dispatchTouch(view, MotionEvent.ACTION_DOWN, x, y, button, time);
                break;
            case TerminalView.POINTER_UP:
                dispatchTouch(view, MotionEvent.ACTION_UP, x, y, button, time);
                break;
            default:
                break;
        }
    }

    private boolean mMovePosted;
    private long mMoveId = CursorTarget.NO_WINDOW;
    private int mMoveButton;
    private float mMoveX;
    private float mMoveY;
    private long mMoveTime;
    private final Choreographer.FrameCallback mMoveFrame = frameTimeNanos -> {
        mMovePosted = false;
        flushMove();
    };

    /** Sends the motion waiting for the frame, if any, and forgets it. */
    private void flushMove() {
        long id = mMoveId;
        if (id == CursorTarget.NO_WINDOW) return;
        mMoveId = CursorTarget.NO_WINDOW;
        View view = mDesk.contentOf(id);
        if (view == null || view instanceof TerminalView) return;
        if (mPressedOn == id && !mPressedHeader) {
            dispatchTouch(view, MotionEvent.ACTION_MOVE, mMoveX, mMoveY, mMoveButton, mMoveTime);
        } else {
            dispatchGeneric(view, MotionEvent.ACTION_HOVER_MOVE, mMoveX, mMoveY, 0f, 0f, mMoveTime);
        }
    }

    /** Desktop point into {@code view}'s own px, in {@link #mCoords}; false when the view is not on screen. */
    private boolean toView(@NonNull View view, float x, float y) {
        if (!view.isAttachedToWindow()) return false;
        mDesk.locationInWindow(mDeskAt);
        view.getLocationInWindow(mViewAt);
        mCoords[0].clear();
        mCoords[0].x = x + mDeskAt[0] - mViewAt[0];
        mCoords[0].y = y + mDeskAt[1] - mViewAt[1];
        return true;
    }

    private static int buttonState(int button) {
        switch (button) {
            case TrackpadGesture.RIGHT: return MotionEvent.BUTTON_SECONDARY;
            case TrackpadGesture.MIDDLE: return MotionEvent.BUTTON_TERTIARY;
            default: return MotionEvent.BUTTON_PRIMARY;
        }
    }

    private void dispatchTouch(@NonNull View view, int action, float x, float y, int button, long time) {
        if (!toView(view, x, y)) return;
        int state = action == MotionEvent.ACTION_UP ? 0 : buttonState(button);
        MotionEvent e = MotionEvent.obtain(mDownTime, time, action, 1, mProps, mCoords, 0, state,
            1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0);
        try {
            view.dispatchTouchEvent(e);
        } finally {
            e.recycle();
        }
    }

    private void dispatchGeneric(@NonNull View view, int action, float x, float y, float hScroll, float vScroll,
                                 long time) {
        if (!toView(view, x, y)) return;
        mCoords[0].setAxisValue(MotionEvent.AXIS_HSCROLL, hScroll);
        mCoords[0].setAxisValue(MotionEvent.AXIS_VSCROLL, vScroll);
        MotionEvent e = MotionEvent.obtain(time, time, action, 1, mProps, mCoords, 0, 0,
            1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0);
        try {
            view.dispatchGenericMotionEvent(e);
        } finally {
            e.recycle();
        }
    }
}
