package com.termux.app.terminal;

import android.view.Choreographer;
import android.view.View;

import androidx.annotation.NonNull;

import com.termux.app.Spring;

/**
 * The press of one terminal pane: a glass slab that tips a little toward the finger, slides a hair
 * the same way and dips, and springs back when the finger lifts. The slab, its text and its rim
 * share the pane's frame, so they move as one piece.
 *
 * <p>Critically damped springs run on a {@link Choreographer} loop that stops once nothing on the
 * pane moves by a pixel, so a pane at rest costs nothing. With reduced motion they snap.
 */
final class PanePlank implements Choreographer.FrameCallback {

    /** How far a pane may tip, in degrees: a pane is tall, and more reads as the screen keeling over. */
    private static final float TILT_DEG = 1.1f;
    /**
     * The slide that goes with the tilt. It has to stay inside the pane gap: a slab that crosses
     * the default 1dp gap rides over its neighbour's rim, which reads as a detached border.
     */
    private static final float SHIFT_DP = 0.5f;
    /** Vertical share of that slide. */
    private static final float SHIFT_Y_FACTOR = 0.5f;
    /** The press dip, as a share of the pane's size. */
    private static final float DIP = 0.006f;
    /**
     * How far the dip may pull an edge in, whatever the pane's size. Proportional alone, it moved
     * each edge of a pane that fills the screen by a dozen pixels, and the lit rim came off the
     * terminal's own edge.
     */
    private static final float DIP_TRAVEL_DP = 1f;
    /** The tilt turns about a line slightly below centre, so it reads as pushed, not spun. */
    private static final float PIVOT_BELOW_CENTRE = 0.6f;
    /** Far enough that the small tilt reads as depth, not distortion; dp. */
    private static final float CAMERA_DISTANCE_DP = 2600f;
    /** The perspective's eye distance that camera gives, px. */
    private static final float EYE_PX = CAMERA_DISTANCE_DP / 160f * 72f;
    /** A slab none of whose edges has further than this to go, px, has landed. */
    private static final float STILL_PX = 0.25f;

    @NonNull private final View mPane;
    private final float mDensity;
    private boolean mReducedMotion;
    private boolean mPressed;
    private boolean mFrameScheduled;
    /** True while {@link #doFrame} runs: a kick from inside it continues the loop and keeps its clock. */
    private boolean mInFrame;
    private long mLastFrameTimeNanos;

    // Every damping constant is 2*sqrt(stiffness), the critical value: one clean settle, no overshoot.
    private final Spring mRx = new Spring(0f, 170f, 26.08f);
    private final Spring mRy = new Spring(0f, 170f, 26.08f);
    private final Spring mPress = new Spring(0f, 320f, 35.78f);
    /** Where across the pane the tilt turns, 0..1: it follows the finger. */
    private final Spring mPivotX = new Spring(0.5f, 210f, 28.98f);

    PanePlank(@NonNull View pane) {
        mPane = pane;
        mDensity = pane.getResources().getDisplayMetrics().density;
        pane.setCameraDistance(mDensity * CAMERA_DISTANCE_DP);
    }

    void setReducedMotion(boolean reduced) {
        mReducedMotion = reduced;
    }

    /** A finger came down on the pane. {@code nx} and {@code ny} are 0..1 across and down it. */
    void press(float nx, float ny) {
        nx = clamp01(nx);
        ny = clamp01(ny);
        mPressed = true;
        mPivotX.target = nx;
        mRy.target = (nx - 0.5f) * 2f * TILT_DEG;
        mRx.target = -(ny - 0.5f) * 2f * TILT_DEG;
        mPress.target = 1f;
        kick();
    }

    /** The finger lifted, or set off on a gesture of its own: the pane springs back. */
    void release() {
        if (!mPressed) return;
        mPressed = false;
        mPress.target = 0f;
        mRx.target = 0f;
        mRy.target = 0f;
        kick();
    }

    /** Snaps the pane flat. */
    void reset() {
        mPressed = false;
        mRx.reset(0f);
        mRy.reset(0f);
        mPress.reset(0f);
        mPivotX.reset(0.5f);
        apply();
    }

    private void kick() {
        if (mFrameScheduled) return;
        mFrameScheduled = true;
        // A loop starting from rest has no previous frame to measure against; a re-post from inside
        // doFrame keeps its clock, or every frame would advance the springs by the minimum step
        // whatever the frame took.
        if (!mInFrame) mLastFrameTimeNanos = 0L;
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        mInFrame = true;
        try {
            step(frameTimeNanos);
        } finally {
            mInFrame = false;
        }
    }

    private void step(long frameTimeNanos) {
        mFrameScheduled = false;
        float dt = Spring.clampDelta(mLastFrameTimeNanos == 0L ? Spring.MIN_DT
            : (frameTimeNanos - mLastFrameTimeNanos) / 1_000_000_000f);
        mLastFrameTimeNanos = frameTimeNanos;
        boolean moving = mRx.tick(mReducedMotion, dt);
        moving |= mRy.tick(mReducedMotion, dt);
        moving |= mPress.tick(mReducedMotion, dt);
        moving |= mPivotX.tick(mReducedMotion, dt);
        if (!moving || still()) {
            // Exactly on the target: a hair of tilt left over would keep the pane in its own layer
            // ({@code PaneTiltClip}) for as long as it stands.
            moving = false;
            mRx.settle();
            mRy.settle();
            mPress.settle();
            mPivotX.settle();
        }
        apply();
        if (moving) kick();
    }

    /**
     * Whether the slab has nothing left to show: its springs go on for twice as long as anything
     * on it moves by a pixel, each frame a whole redraw.
     */
    private boolean still() {
        float width = mPane.getWidth(), height = mPane.getHeight();
        float rx = mRx.reach(), ry = mRy.reach(), press = mPress.reach();
        // The corner furthest from the pivot, whichever way the slab turns.
        float down = height * PIVOT_BELOW_CENTRE;
        float perDegree = (float) Math.toRadians(1d) * Math.max(width, down) / EYE_PX;
        float dip = Math.min(press * DIP * Math.max(width, height) / 2f,
            DIP_TRAVEL_DP * mDensity * press);
        return perDegree * (rx * down + ry * width)
            + (rx + ry) / TILT_DEG * mDensity * SHIFT_DP + dip < STILL_PX;
    }

    private void apply() {
        float width = mPane.getWidth(), height = mPane.getHeight();
        if (width <= 0f || height <= 0f) return;
        float shiftPx = mDensity * SHIFT_DP;
        // A uniform scale moves each edge by half the shrink, so the cap is doubled.
        float scale = 1f - Math.min(mPress.value * DIP,
            2f * DIP_TRAVEL_DP * mDensity / Math.max(width, height));
        mPane.setPivotX(width * clamp01(mPivotX.value));
        mPane.setPivotY(height * PIVOT_BELOW_CENTRE);
        mPane.setRotationX(mRx.value);
        mPane.setRotationY(mRy.value);
        mPane.setTranslationX(mRy.value / TILT_DEG * shiftPx);
        mPane.setTranslationY(-mRx.value / TILT_DEG * shiftPx * SHIFT_Y_FACTOR);
        mPane.setScaleX(scale);
        mPane.setScaleY(scale);
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }
}
