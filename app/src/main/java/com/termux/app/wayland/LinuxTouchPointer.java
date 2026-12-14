package com.termux.app.wayland;

import androidx.annotation.NonNull;

/**
 * A finger on a Linux window as a mouse, for the Direct and Trackpad touch modes (Touch sends
 * real touches and never comes here). One per window; the controller feeds it each MotionEvent as
 * arrays and it answers with {@link ILinuxWindows} pointer events through a {@link Sink}. Pure and
 * allocation-free per event.
 *
 * <p><b>Direct</b>: the pointer is under the finger. A finger that moves past the slop, or stays
 * down {@link #PRESS_DELAY_MS}, presses the left button and drags; one that lifts first clicks.
 * Two fingers scroll (finger source) and press nothing; two fingers tapped together right-click.
 *
 * <p><b>Trackpad</b>: a laptop touchpad. One finger moves the pointer by its own movement, faster
 * the faster it moves; a tap clicks; a touch within {@link #DOUBLE_TAP_MS} of a tap holds the
 * button, so tap-then-drag drags and a second tap double-clicks. Two fingers scroll, and tapped
 * together right-click. The pointer stays inside the view; {@link #pointerX()} says where to draw it.
 */
final class LinuxTouchPointer {

    /** Receives one {@link ILinuxWindows} pointer event: x, y in view pixels, or a distance for scrolls. */
    interface Sink {
        void pointer(int action, int button, float x, float y, long timeMs);
    }

    /** A tap lifts within this. */
    static final long TAP_MS = 250L;
    /** Direct: a second finger within this of the first makes a two-finger gesture, with no press. */
    static final long PRESS_DELAY_MS = 100L;
    /** Trackpad: a touch this soon after a tap holds the button. */
    static final long DOUBLE_TAP_MS = 300L;
    /** Trackpad: the most a fast finger multiplies its movement by, over 1. */
    static final float MAX_EXTRA_GAIN = 1.5f;

    private static final int IDLE = 0;
    /** One finger down, nothing decided. */
    private static final int ONE = 1;
    /** The left button is held: Direct's drag, or Trackpad's tap-then-drag. */
    private static final int PRESSED = 2;
    /** Trackpad: one finger moving the pointer. */
    private static final int MOVING = 3;
    /** Two fingers down, not yet scrolling. */
    private static final int TWO = 4;
    private static final int SCROLL = 5;
    /** The gesture is over; the rest of its fingers are ignored. */
    private static final int SPENT = 6;

    private boolean trackpad;
    private float slop = 8f;
    /** Trackpad: a movement this long in one event doubles its distance. */
    private float accelPx = 16f;
    private float width;
    private float height;

    private int state = IDLE;
    private long downTime;
    private float downX;
    private float downY;
    /** The finger (one) or the first two fingers' midpoint (two), at the gesture's start and last event. */
    private float startX;
    private float startY;
    private float lastX;
    private float lastY;
    /** Two fingers may still be a right-click tap: nothing was pressed or moved first. */
    private boolean tapAllowed;
    /** Trackpad: the held button's finger has moved past the slop. */
    private boolean dragging;

    /** Trackpad: the pointer in view pixels, once placed. */
    private boolean placed;
    private float px;
    private float py;
    private long lastTapUp = Long.MIN_VALUE / 2;

    /** The slop a finger moves before it counts as moving, and the acceleration's scale, in px. */
    void configure(float slopPx, float accelPx) {
        if (slopPx > 0f) slop = slopPx;
        if (accelPx > 0f) this.accelPx = accelPx;
    }

    /** The view's size in px; the trackpad pointer stays inside it. */
    void setBounds(float width, float height) {
        this.width = width;
        this.height = height;
        if (placed) {
            px = clamp(px, width);
            py = clamp(py, height);
        }
    }

    /** Trackpad when true, else Direct; a change drops the gesture in progress. */
    void setTrackpad(boolean trackpad) {
        if (this.trackpad == trackpad) return;
        this.trackpad = trackpad;
        state = IDLE;
        lastTapUp = Long.MIN_VALUE / 2;
    }

    boolean isTrackpad() {
        return trackpad;
    }

    /** Whether there is a trackpad pointer to draw. */
    boolean pointerShown() {
        return trackpad && placed;
    }

    float pointerX() {
        return px;
    }

    float pointerY() {
        return py;
    }

    /**
     * One MotionEvent: its masked action, action index, and the first {@code count} pointers'
     * positions in view pixels.
     */
    void event(int action, int actionIndex, int count, @NonNull float[] xs, @NonNull float[] ys,
               long time, @NonNull Sink sink) {
        if (count <= 0 && action != ILinuxWindows.TOUCH_CANCEL) return;
        switch (action) {
            case ILinuxWindows.TOUCH_DOWN:
                down(xs[0], ys[0], time, sink);
                break;
            case ILinuxWindows.TOUCH_POINTER_DOWN:
                if (count >= 2) secondDown(xs, ys, time, sink);
                break;
            case ILinuxWindows.TOUCH_MOVE:
                move(count, xs, ys, time, sink);
                break;
            case ILinuxWindows.TOUCH_POINTER_UP:
                if (state == TWO || state == SCROLL) twoEnd(time, sink);
                break;
            case ILinuxWindows.TOUCH_UP:
                up(xs[0], ys[0], time, sink);
                break;
            case ILinuxWindows.TOUCH_CANCEL:
                cancel(time, sink);
                break;
            default:
                break;
        }
    }

    private void down(float x, float y, long time, @NonNull Sink sink) {
        state = ONE;
        downTime = time;
        downX = startX = lastX = x;
        downY = startY = lastY = y;
        tapAllowed = true;
        dragging = false;
        if (!trackpad) {
            sink.pointer(ILinuxWindows.POINTER_MOTION, 0, x, y, time);
            return;
        }
        if (!placed && width > 0f && height > 0f) {
            placed = true;
            px = width / 2f;
            py = height / 2f;
            sink.pointer(ILinuxWindows.POINTER_MOTION, 0, px, py, time);
        }
        if (placed && time - lastTapUp <= DOUBLE_TAP_MS) {
            sink.pointer(ILinuxWindows.POINTER_BUTTON_DOWN, ILinuxWindows.BTN_LEFT, px, py, time);
            state = PRESSED;
        }
    }

    private void secondDown(@NonNull float[] xs, @NonNull float[] ys, long time, @NonNull Sink sink) {
        switch (state) {
            case PRESSED:
                // A drag in progress gives way to a scroll; it can no longer be a tap.
                sink.pointer(ILinuxWindows.POINTER_BUTTON_UP, ILinuxWindows.BTN_LEFT,
                    trackpad ? px : lastX, trackpad ? py : lastY, time);
                tapAllowed = false;
                break;
            case MOVING:
                tapAllowed = false;
                break;
            case ONE:
                break;
            default:
                return;
        }
        state = TWO;
        startX = lastX = (xs[0] + xs[1]) / 2f;
        startY = lastY = (ys[0] + ys[1]) / 2f;
    }

    private void move(int count, @NonNull float[] xs, @NonNull float[] ys, long time, @NonNull Sink sink) {
        switch (state) {
            case ONE: {
                float x = xs[0];
                float y = ys[0];
                boolean moved = beyondSlop(x - startX, y - startY);
                if (trackpad) {
                    if (!moved) return;
                    state = MOVING;
                    moveBy(x - lastX, y - lastY, time, sink);
                } else {
                    if (!moved && time - downTime < PRESS_DELAY_MS) return;
                    sink.pointer(ILinuxWindows.POINTER_BUTTON_DOWN, ILinuxWindows.BTN_LEFT, downX, downY, time);
                    state = PRESSED;
                    sink.pointer(ILinuxWindows.POINTER_MOTION, 0, x, y, time);
                }
                lastX = x;
                lastY = y;
                return;
            }
            case PRESSED:
            case MOVING: {
                float x = xs[0];
                float y = ys[0];
                if (trackpad) {
                    if (state == PRESSED && !dragging) {
                        // A second tap that wobbles stays a double click.
                        if (!beyondSlop(x - startX, y - startY)) return;
                        dragging = true;
                    }
                    moveBy(x - lastX, y - lastY, time, sink);
                } else if (x != lastX || y != lastY) {
                    sink.pointer(ILinuxWindows.POINTER_MOTION, 0, x, y, time);
                }
                lastX = x;
                lastY = y;
                return;
            }
            case TWO:
            case SCROLL: {
                if (count < 2) return;
                float mx = (xs[0] + xs[1]) / 2f;
                float my = (ys[0] + ys[1]) / 2f;
                if (state == TWO) {
                    if (!beyondSlop(mx - startX, my - startY)) return;
                    state = SCROLL;
                }
                float dx = lastX - mx;
                float dy = lastY - my;
                if (dx != 0f || dy != 0f) {
                    sink.pointer(ILinuxWindows.POINTER_SCROLL_FINGER, 0, dx, dy, time);
                }
                lastX = mx;
                lastY = my;
                return;
            }
            default:
                break;
        }
    }

    /** A finger of two lifts: a tap right-clicks, a scroll stops; the gesture is spent either way. */
    private void twoEnd(long time, @NonNull Sink sink) {
        if (state == SCROLL) {
            sink.pointer(ILinuxWindows.POINTER_SCROLL_FINGER, 0, 0f, 0f, time);
        } else if (tapAllowed && time - downTime <= TAP_MS) {
            float x = trackpad ? px : downX;
            float y = trackpad ? py : downY;
            if (!trackpad) sink.pointer(ILinuxWindows.POINTER_MOTION, 0, x, y, time);
            sink.pointer(ILinuxWindows.POINTER_BUTTON_DOWN, ILinuxWindows.BTN_RIGHT, x, y, time);
            sink.pointer(ILinuxWindows.POINTER_BUTTON_UP, ILinuxWindows.BTN_RIGHT, x, y, time);
        }
        state = SPENT;
    }

    private void up(float x, float y, long time, @NonNull Sink sink) {
        switch (state) {
            case ONE:
                if (trackpad) {
                    if (placed && time - downTime <= TAP_MS) {
                        sink.pointer(ILinuxWindows.POINTER_BUTTON_DOWN, ILinuxWindows.BTN_LEFT, px, py, time);
                        sink.pointer(ILinuxWindows.POINTER_BUTTON_UP, ILinuxWindows.BTN_LEFT, px, py, time);
                        lastTapUp = time;
                    }
                } else {
                    sink.pointer(ILinuxWindows.POINTER_BUTTON_DOWN, ILinuxWindows.BTN_LEFT, downX, downY, time);
                    sink.pointer(ILinuxWindows.POINTER_BUTTON_UP, ILinuxWindows.BTN_LEFT, downX, downY, time);
                }
                break;
            case PRESSED:
                if (trackpad) {
                    sink.pointer(ILinuxWindows.POINTER_BUTTON_UP, ILinuxWindows.BTN_LEFT, px, py, time);
                    // The second tap of a double click does not start a third.
                    lastTapUp = Long.MIN_VALUE / 2;
                } else {
                    if (x != lastX || y != lastY) sink.pointer(ILinuxWindows.POINTER_MOTION, 0, x, y, time);
                    sink.pointer(ILinuxWindows.POINTER_BUTTON_UP, ILinuxWindows.BTN_LEFT, x, y, time);
                }
                break;
            case TWO:
            case SCROLL:
                twoEnd(time, sink);
                break;
            default:
                break;
        }
        state = IDLE;
    }

    private void cancel(long time, @NonNull Sink sink) {
        if (state == PRESSED) {
            sink.pointer(ILinuxWindows.POINTER_BUTTON_UP, ILinuxWindows.BTN_LEFT,
                trackpad ? px : lastX, trackpad ? py : lastY, time);
        } else if (state == SCROLL) {
            sink.pointer(ILinuxWindows.POINTER_SCROLL_FINGER, 0, 0f, 0f, time);
        }
        state = IDLE;
    }

    /** Trackpad: moves the pointer by a finger's movement, scaled up the faster it went. */
    private void moveBy(float dx, float dy, long time, @NonNull Sink sink) {
        if (!placed) return;
        float gain = gain((float) Math.hypot(dx, dy), accelPx);
        float nx = clamp(px + dx * gain, width);
        float ny = clamp(py + dy * gain, height);
        if (nx == px && ny == py) return;
        px = nx;
        py = ny;
        sink.pointer(ILinuxWindows.POINTER_MOTION, 0, px, py, time);
    }

    /** The trackpad's acceleration: 1 for a slow finger, rising to 1 + {@link #MAX_EXTRA_GAIN}. */
    static float gain(float distancePx, float accelPx) {
        return 1f + Math.min(distancePx / accelPx, MAX_EXTRA_GAIN);
    }

    private boolean beyondSlop(float dx, float dy) {
        return dx * dx + dy * dy > slop * slop;
    }

    private static float clamp(float v, float size) {
        if (v < 0f) return 0f;
        float max = Math.max(0f, size - 1f);
        return v > max ? max : v;
    }
}
