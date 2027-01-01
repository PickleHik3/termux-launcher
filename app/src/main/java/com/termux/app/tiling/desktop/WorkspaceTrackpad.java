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
 * cursor over every pane. The pure parts decide ({@link TrackpadGesture}, {@link CursorTarget},
 * {@link CursorShapePolicy}); this applies them. A terminal under the cursor gets
 * {@link TerminalView#workspacePointer}; any other pane's content gets mouse events, the path a
 * real mouse takes (a Linux window's pointer, the Display's cursor). A hold on a pane's top bar
 * lifts it through the desktop's own carry.
 *
 * <p>On the Workspace's chrome (a pill or tab bar, a gap, a Float's strip, edges or corner, the
 * air round the panes) the left button is a finger: its press opens a pointer touch
 * ({@link Desk#pointerTouch}) that the desktop hands through its own views, so every surface keeps
 * its own handling and timers; the cursor's moves are its moves and the release its lift. A right
 * click on a pill or tab picks it up, as a long press does (the next click puts it down). A sideways
 * two-finger scroll there pans the columns the way navigation mode's pan does. Nothing is allocated
 * per move: synthetic events are obtained and recycled, the scene is refilled on a finger's down only.
 */
final class WorkspaceTrackpad implements TrackpadGesture.Sink {

    /** What it needs of the desktop view. Positions are in the desktop's px. */
    interface Desk {
        /** The panes on screen now, and the gaps between them. */
        void fillScene(@NonNull CursorTarget.Scene scene);

        /** The area the cursor stays in: the Workspace above the bar and the keyboard, as {l, t, r, b}. */
        void cursorArea(@NonNull float[] out);

        /** Pane {@code paneId}'s content view (a terminal's {@link TerminalView} or another kind's), or null. */
        @Nullable View contentOf(long paneId);

        /** What a press at pane-local x on pane {@code paneId}'s top bar lands on ({@link TabStripLayout#ON_TAB} …). */
        int headerPartAt(long paneId, float localX);

        /**
         * One event of the pointer touch on the chrome: {@code action} is a {@link MotionEvent}
         * action (down, move, up or cancel), at the cursor ({@code x}, {@code y}), handed through the
         * desktop's views as a single finger's.
         */
        void pointerTouch(int action, float x, float y, long time);

        /** A sideways scroll over the chrome: the columns pan by {@code dx} px, as navigation mode's pan. */
        void panColumns(float dx, long time);

        /** The scroll that panned the columns ended: they settle as a released pan does. */
        void panColumnsEnded(long time);

        /** Whether the desktop carries a pane (a carry a pointer touch started included). */
        boolean carrying();

        /** Lifts pane {@code paneId} by its top bar at pane-local x, the cursor at ({@code x}, {@code y}); true when carried. */
        boolean pickUp(long paneId, float localX, float x, float y);

        void carryMoved(float x, float y);

        /** The carry ends: dropped by the cursor's rule, or put back. */
        void carryEnded(boolean drop, float x, float y);

        /** A click on pane {@code paneId}: it takes focus. */
        void pressPane(long paneId);

        /** The desktop's on-pane offset into {@code out}, for content views' own offsets. */
        void locationInWindow(@NonNull int[] out);

        /** Whether pane {@code paneId} shows a terminal. */
        boolean isTerminal(long paneId);

        /** Whether pane {@code paneId} is a Linux app's. */
        boolean isLinux(long paneId);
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
    @NonNull private final float[] mPicturePoint = new float[2];
    @NonNull private final MotionEvent.PointerProperties[] mProps = {new MotionEvent.PointerProperties()};
    @NonNull private final MotionEvent.PointerCoords[] mCoords = {new MotionEvent.PointerCoords()};
    private final Runnable mHold = this::holdDue;
    private boolean mActive;
    /** The pane the cursor last hovered, for leave and enter; and the one a press went to. */
    private long mHovered = CursorTarget.NO_PANE;
    private long mPressedOn = CursorTarget.NO_PANE;
    private int mPressedButton;
    /** What took that press, the program in it, and the last point it was told of, in its own px. */
    @Nullable private View mPressedView;
    @Nullable private Object mPressedProgram;
    private float mPressedX;
    private float mPressedY;
    /** The finger is being taken away, not lifted: what it held is let go with no click. */
    private boolean mGivenUp;
    private long mDownTime;
    private boolean mCarrying;
    /** The carry was picked up by a right click: the next click puts it down. */
    private boolean mClickCarry;
    /** A pointer touch on the chrome is open (the left button went down there and is held). */
    private boolean mStream;
    /** What the open pointer touch went down on, for its shape while it lasts. */
    @NonNull private CursorTarget.Part mStreamPart = CursorTarget.Part.NONE;
    private boolean mStreamGrabbable;
    /** A two-finger scroll over the chrome is panning the columns. */
    private boolean mPanning;
    /** The target the shape was last chosen for: over chrome it is chosen again only when this changes. */
    @Nullable private CursorTarget.Part mShapePart;
    private long mShapePane = CursorTarget.NO_PANE;
    private boolean mShapeGrabbable;
    private boolean mShapeCarrying;
    private boolean mShapePressed;

    WorkspaceTrackpad(@NonNull Desk desk, @NonNull WorkspaceCursor cursor) {
        mDesk = desk;
        mCursor = cursor;
        float density = cursor.getResources().getDisplayMetrics().density;
        mGesture.configure(ViewConfiguration.get(cursor.getContext()).getScaledTouchSlop(), 16f * density);
        mProps[0].id = 0;
        mProps[0].toolType = MotionEvent.TOOL_TYPE_MOUSE;
    }

    /** The mode became active (shown) or was set aside or turned off (hidden, any gesture ended). */
    void setActive(boolean active) {
        if (mActive == active) return;
        mActive = active;
        if (!active) {
            long now = SystemClock.uptimeMillis();
            cancelStream(now);
            if (mClickCarry) endCarry(false);
            mGivenUp = true;
            mGesture.event(TrackpadGesture.CANCEL, 0, 0f, 0f, 0f, 0f, now, this);
            mGivenUp = false;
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
                // The touch the chrome was given is given up, not lifted.
                cancelStream(time);
                break;
            default:
                return;
        }
        mGivenUp = action == TrackpadGesture.CANCEL;
        mGesture.event(action, count, ev.getX(0), ev.getY(0), x1, y1, time, this);
        mGivenUp = false;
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

    /** Puts the cursor at desktop ({@code x}, {@code y}) over the scene on screen now: where a test starts it. */
    void warpForTest(float x, float y) {
        mDesk.fillScene(mScene);
        mGesture.warpTo(x, y);
        mCursor.moveTo(mGesture.x(), mGesture.y());
        refreshShape();
    }

    /** The cursor moves to ({@code x}, {@code y}) as a finger would move it there. */
    void moveForTest(float x, float y, long time) {
        mGesture.warpTo(x, y);
        moved(mGesture.x(), mGesture.y(), time);
    }

    @NonNull
    CursorShape shapeForTest() {
        return mCursor.shape();
    }

    // ---- TrackpadGesture.Sink ---------------------------------------------------------------------

    @Override
    public void moved(float x, float y, long time) {
        mCursor.moveTo(x, y);
        if (mCarrying) {
            mDesk.carryMoved(x, y);
            return;
        }
        if (mStream) {
            // The held button drags what it went down on, wherever the cursor goes.
            mDesk.pointerTouch(MotionEvent.ACTION_MOVE, x, y, time);
            applyShape();
            return;
        }
        CursorTarget.at(mScene, x, y, mTarget);
        if (mTarget.paneId != mHovered) leaveHovered(time);
        if (mPressedOn != CursorTarget.NO_PANE) {
            // A held button drags in the pane it went down in, wherever the cursor goes.
            send(mPressedOn, TerminalView.POINTER_MOVE, mPressedButton, x, y, time);
        } else if (mTarget.part == CursorTarget.Part.BODY) {
            mHovered = mTarget.paneId;
            send(mTarget.paneId, TerminalView.POINTER_MOVE, 0, x, y, time);
        }
        applyShape();
    }

    @Override
    public void button(int button, boolean down, long time) {
        float x = mGesture.x();
        float y = mGesture.y();
        if (down) {
            if (mClickCarry) {
                // A pane picked up by a right click: any click puts it down at the cursor.
                endCarry(true);
                return;
            }
            CursorTarget.at(mScene, x, y, mTarget);
            if (CursorTarget.isChrome(mTarget.part)) {
                pressChrome(button, x, y, time);
                return;
            }
            mPressedOn = mTarget.paneId;
            mPressedButton = button;
            mDownTime = time;
            mDesk.pressPane(mTarget.paneId);
            mPressedView = mDesk.contentOf(mTarget.paneId);
            mPressedProgram = programIn(mPressedView);
            send(mTarget.paneId, TerminalView.POINTER_DOWN, button, x, y, time);
        } else {
            if (mStream && button == TrackpadGesture.LEFT) {
                mStream = false;
                mDesk.pointerTouch(MotionEvent.ACTION_UP, x, y, time);
                refreshShape();
                return;
            }
            long on = mPressedOn;
            View pressed = mPressedView;
            Object program = mPressedProgram;
            mPressedOn = CursorTarget.NO_PANE;
            mPressedView = null;
            mPressedProgram = null;
            if (on != CursorTarget.NO_PANE
                && !send(on, mGivenUp ? TerminalView.POINTER_CANCEL : TerminalView.POINTER_UP, button, x, y, time)
                && pressed != null && programIn(pressed) == program) letGo(pressed, button, time);
        }
        refreshShape();
    }

    /**
     * A button went down on the chrome: the left opens the pointer
     * touch, the right does what a long press there does.
     */
    private void pressChrome(int button, float x, float y, long time) {
        if (button == TrackpadGesture.LEFT) {
            mStream = true;
            mStreamPart = mTarget.part;
            mStreamGrabbable = grabbable();
            mDesk.pointerTouch(MotionEvent.ACTION_DOWN, x, y, time);
        } else if (button == TrackpadGesture.RIGHT) {
            // A pill's or a tab's long press lifts its pane: the cursor carries it to the next click.
            // Nothing else on the chrome has one.
            if (mTarget.part == CursorTarget.Part.HEADER && grabbable()) {
                mCarrying = mDesk.pickUp(mTarget.paneId, mTarget.localX, x, y);
                mClickCarry = mCarrying;
            }
        }
        refreshShape();
    }

    /** Over a header in {@link #mTarget}, whether a press there picks up: a tab or the grip. */
    private boolean grabbable() {
        if (mTarget.part != CursorTarget.Part.HEADER) return false;
        int on = mDesk.headerPartAt(mTarget.paneId, mTarget.localX);
        return on == TabStripLayout.ON_TAB || on == TabStripLayout.ON_GRIP;
    }

    /** The open pointer touch, if any, is given up (the mode went off, the finger was cancelled). */
    private void cancelStream(long time) {
        if (!mStream) return;
        mStream = false;
        mDesk.pointerTouch(MotionEvent.ACTION_CANCEL, mGesture.x(), mGesture.y(), time);
    }

    @Override
    public void scroll(float dx, float dy, long time) {
        if (mPanning) {
            if (dx == 0f && dy == 0f) {
                mPanning = false;
                mDesk.panColumnsEnded(time);
            } else if (dx != 0f) {
                mDesk.panColumns(dx, time);
            }
            return;
        }
        float x = mGesture.x();
        float y = mGesture.y();
        CursorTarget.at(mScene, x, y, mTarget);
        if (mTarget.part != CursorTarget.Part.BODY) {
            // Over the chrome only a sideways scroll does anything: it pans the columns.
            if (dx != 0f) {
                mPanning = true;
                mDesk.panColumns(dx, time);
            }
            return;
        }
        long id = mTarget.paneId;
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
        if (mCarrying) return false;
        CursorTarget.at(mScene, x, y, mTarget);
        if (mTarget.part != CursorTarget.Part.HEADER) return false;
        int on = mDesk.headerPartAt(mTarget.paneId, mTarget.localX);
        if (on != TabStripLayout.ON_TAB && on != TabStripLayout.ON_GRIP) return false;
        mCarrying = mDesk.pickUp(mTarget.paneId, mTarget.localX, x, y);
        refreshShape();
        return mCarrying;
    }

    @Override
    public void holdEnded(boolean drop, long time) {
        if (!mCarrying) return;
        endCarry(drop);
    }

    /** The carried pane settled by itself in an empty place: the cursor holds nothing, and no click is owed. */
    void carrySettled() {
        if (!mCarrying) return;
        mCarrying = false;
        mClickCarry = false;
        mDesk.fillScene(mScene);
        refreshShape();
    }

    /** The cursor's carry ends: dropped at the cursor, or put back. */
    private void endCarry(boolean drop) {
        mCarrying = false;
        mClickCarry = false;
        mDesk.carryEnded(drop, mGesture.x(), mGesture.y());
        mDesk.fillScene(mScene);
        refreshShape();
    }

    // ---- applying it ------------------------------------------------------------------------------

    /** The shape for what is under the cursor now; the view redraws only when it changes. */
    private void refreshShape() {
        CursorTarget.at(mScene, mGesture.x(), mGesture.y(), mTarget);
        applyShape();
    }

    /**
     * The shape for {@link #mTarget} (or, while a pointer touch is open, for what it went down on).
     * Over the chrome it is chosen again only when the target changes; over a terminal each move
     * asks whether a link lies under the cursor.
     */
    private void applyShape() {
        float x = mGesture.x();
        float y = mGesture.y();
        CursorTarget.Part part = mStream ? mStreamPart : mTarget.part;
        long id = mStream ? CursorTarget.NO_PANE : mTarget.paneId;
        boolean grabbable = mStream ? mStreamGrabbable : grabbable();
        boolean carrying = mCarrying || mDesk.carrying();
        boolean pressed = mGesture.pressed();
        if (part != CursorTarget.Part.BODY && part == mShapePart && id == mShapePane
            && grabbable == mShapeGrabbable && carrying == mShapeCarrying && pressed == mShapePressed) return;
        mShapePart = part;
        mShapePane = id;
        mShapeGrabbable = grabbable;
        mShapeCarrying = carrying;
        mShapePressed = pressed;
        CursorShapePolicy.Content content = id == CursorTarget.NO_PANE ? CursorShapePolicy.Content.OTHER
            : mDesk.isTerminal(id) ? CursorShapePolicy.Content.TERMINAL
            : mDesk.isLinux(id) ? CursorShapePolicy.Content.LINUX : CursorShapePolicy.Content.OTHER;
        boolean link = false;
        if (content == CursorShapePolicy.Content.TERMINAL && part == CursorTarget.Part.BODY) {
            View view = mDesk.contentOf(id);
            if (view instanceof TerminalView && toView(view, x, y)) {
                link = ((TerminalView) view).workspacePointerOverLink(mCoords[0].x, mCoords[0].y);
            }
        }
        // Linux clients' own cursor shapes are not reported by the host yet: null keeps the default.
        mCursor.setShape(CursorShapePolicy.choose(part, grabbable, content, link, null, carrying, pressed));
    }

    /** The cursor left the pane it hovered: a pane that is not a terminal hears a leave. */
    private void leaveHovered(long time) {
        long id = mHovered;
        mHovered = CursorTarget.NO_PANE;
        if (id == CursorTarget.NO_PANE) return;
        flushMove();
        View view = mDesk.contentOf(id);
        if (view != null && !(view instanceof TerminalView)) {
            dispatchGeneric(view, MotionEvent.ACTION_HOVER_EXIT, mGesture.x(), mGesture.y(), 0f, 0f, time);
        }
    }

    /** The program a terminal shows; a view shows another pane's once its own is off the screen. */
    @Nullable
    private static Object programIn(@Nullable View view) {
        return view instanceof TerminalView ? ((TerminalView) view).mEmulator : view;
    }

    /** The pane that took the press left the screen under it: it hears the button come up, where it last heard of the cursor. */
    private void letGo(@NonNull View view, int button, long time) {
        flushMove();
        if (view instanceof TerminalView) {
            ((TerminalView) view).workspacePointer(TerminalView.POINTER_CANCEL, button, mPressedX, mPressedY, time);
            return;
        }
        mCoords[0].clear();
        mCoords[0].x = mPressedX;
        mCoords[0].y = mPressedY;
        handTouch(view, MotionEvent.ACTION_CANCEL, button, time);
    }

    /**
     * One pointer event to pane {@code id}'s content at desktop point ({@code x}, {@code y}); false when the pane is not
     * on the screen and heard nothing.
     */
    private boolean send(long id, int action, int button, float x, float y, long time) {
        View view = mDesk.contentOf(id);
        if (view == null || !toView(view, x, y)) return false;
        if (view == mPressedView) {
            mPressedX = mCoords[0].x;
            mPressedY = mCoords[0].y;
        }
        if (view instanceof TerminalView) {
            ((TerminalView) view).workspacePointer(action, button, mCoords[0].x, mCoords[0].y, time);
            return true;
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
            return true;
        }
        // Any other event for a pane comes after the motion that preceded it.
        flushMove();
        switch (action) {
            case TerminalView.POINTER_DOWN:
                dispatchTouch(view, MotionEvent.ACTION_DOWN, x, y, button, time);
                break;
            case TerminalView.POINTER_UP:
                dispatchTouch(view, MotionEvent.ACTION_UP, x, y, button, time);
                break;
            case TerminalView.POINTER_CANCEL:
                dispatchTouch(view, MotionEvent.ACTION_CANCEL, x, y, button, time);
                break;
            default:
                break;
        }
        return true;
    }

    private boolean mMovePosted;
    private long mMoveId = CursorTarget.NO_PANE;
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
        if (id == CursorTarget.NO_PANE) return;
        mMoveId = CursorTarget.NO_PANE;
        View view = mDesk.contentOf(id);
        if (view == null || view instanceof TerminalView) return;
        if (mPressedOn == id) {
            dispatchTouch(view, MotionEvent.ACTION_MOVE, mMoveX, mMoveY, mMoveButton, mMoveTime);
        } else {
            dispatchGeneric(view, MotionEvent.ACTION_HOVER_MOVE, mMoveX, mMoveY, 0f, 0f, mMoveTime);
        }
    }

    /**
     * Desktop point into {@code view}'s own px, in {@link #mCoords}; false when the view is not on
     * screen. A terminal whose picture is bent gets the point that shows there, as a touch does.
     */
    private boolean toView(@NonNull View view, float x, float y) {
        if (!view.isAttachedToWindow()) return false;
        mDesk.locationInWindow(mDeskAt);
        view.getLocationInWindow(mViewAt);
        mCoords[0].clear();
        mCoords[0].x = x + mDeskAt[0] - mViewAt[0];
        mCoords[0].y = y + mDeskAt[1] - mViewAt[1];
        TerminalView.PictureMap map = view instanceof TerminalView
            ? ((TerminalView) view).getPictureMap() : null;
        if (map != null) {
            mPicturePoint[0] = mCoords[0].x;
            mPicturePoint[1] = mCoords[0].y;
            map.source(mPicturePoint);
            mCoords[0].x = mPicturePoint[0];
            mCoords[0].y = mPicturePoint[1];
        }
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
        if (toView(view, x, y)) handTouch(view, action, button, time);
    }

    /** One touch event of a mouse at {@link #mCoords}. */
    private void handTouch(@NonNull View view, int action, int button, long time) {
        int state = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL ? 0 : buttonState(button);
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
