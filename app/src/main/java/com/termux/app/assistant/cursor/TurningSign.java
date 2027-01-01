package com.termux.app.assistant.cursor;

import android.graphics.Canvas;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;
import androidx.core.graphics.ColorUtils;

import com.termux.app.controlbar.DockAssistant.State;
import com.termux.app.controlbar.DockAssistantSign;

/**
 * What the Assistant's two signs share ({@link CursorSign}, {@link BubbleSign}): one shape comes after another, and at
 * work a bar turns in place, an eighth at a time. Not a view and not a clock: who draws it says what time it is, and
 * draws again after {@link #waitAt}.
 */
abstract class TurningSign implements DockAssistantSign {

    /** The square it is drawn in, in its own units. */
    static final float BOX = 24f;
    static final float STEP_DEGREES = 45f;
    /** From one shape to the next, and from its turn back upright. */
    static final long CHANGE_MS = 240L;
    /** How small the shape that goes, and the one that comes, are at their least. */
    private static final float SMALL = .6f;
    /** So near a step's end nobody sees it move, as a share of the step. */
    private static final float HOLDS = .01f;
    private static final float SETS_OUT = timeOf(HOLDS), ARRIVES = timeOf(1f - HOLDS);
    private static final long NEVER = Long.MIN_VALUE;
    /**
     * Between two drawn moments of the turn, at most: the next of the steps all signs share ({@link com.termux.app.window.FrameBeat#bookShared}).
     * Every one draws part of the launcher's window again, and a job can take minutes.
     */
    static final long TURNS_EVERY_MS = 25L;

    /** From one eighth to the next, and how much of that the bar turns. */
    private final long stepMs, turnMs;
    @NonNull private State state = State.REST, before = State.REST;
    private long since = NEVER;
    private boolean still = true;
    private int litFrom, litTo;
    /** How far it had turned as it left its work, degrees, and how long it had worked; below 0: with no motion. */
    private float turnedTo;
    private long workedTo = -1L;

    TurningSign(long stepMs, long turnMs) {
        this.stepMs = stepMs;
        this.turnMs = turnMs;
    }

    /**
     * Draws {@code state}'s shape in the {@link #BOX}, in {@code lit}. {@code turned}: its bar, degrees. {@code worked}: for
     * how long it works, ms, of which {@code works} shows, 0 to 1.
     */
    abstract void paint(@NonNull Canvas canvas, @NonNull State state, float turned, long worked, float works, int lit);

    /** In how many ms it looks another way, {@code worked} ms into its work, where the step's turn is over; the next step is {@code next} away. */
    long waitAfterTurn(long worked, long next) {
        return next;
    }

    @Override
    public void show(@NonNull State next, int lit, long time, boolean still) {
        if (next == state) {
            // Recoloured with the theme it does not start over.
            if (!changesAt(time)) litFrom = lit;
            litTo = lit;
            // The user may have turned motion off, or on, since it began.
            this.still = still;
            return;
        }
        int litNow = litAt(time);
        turnedTo = turnAt(time);
        workedTo = workedAt(time);
        before = state;
        state = next;
        litFrom = litNow;
        litTo = lit;
        since = time;
        this.still = still;
    }

    private boolean changesAt(long time) {
        return !still && since != NEVER && time - since < CHANGE_MS;
    }

    /** How far the change is, 0 to 1. */
    private float along(long time) {
        if (!changesAt(time)) return 1f;
        float t = Math.max(0f, (time - since) / (float) CHANGE_MS);
        return t * t * (3f - 2f * t);
    }

    private int litAt(long time) {
        return ColorUtils.blendARGB(litFrom, litTo, along(time));
    }

    private long workedAt(long time) {
        return state == State.WORKS && !still ? Math.max(0L, time - since) : -1L;
    }

    /** How far the bar is turned, degrees; it looks the same half a turn on. */
    @VisibleForTesting
    float turnAt(long time) {
        if (state != State.WORKS) {
            // On to the next time it stands, never back.
            return state == State.REST && before == State.WORKS ? turnedTo + (180f - turnedTo) * along(time) : 0f;
        }
        if (still) return STEP_DEGREES;
        long ran = workedAt(time) % (4L * stepMs);
        return STEP_DEGREES * (ran / stepMs + eased(Math.min(1f, (ran % stepMs) / (float) turnMs)));
    }

    @Override
    public long waitAt(long time) {
        if (still) return STILL;
        if (changesAt(time)) return 0L;
        if (state != State.WORKS) return STILL;
        long worked = workedAt(time), in = worked % stepMs;
        float turn = in / (float) turnMs;
        if (turn < SETS_OUT) return (long) Math.ceil((SETS_OUT - turn) * turnMs);
        return turn < ARRIVES ? TURNS_EVERY_MS : waitAfterTurn(worked, (long) Math.ceil(stepMs - in + SETS_OUT * turnMs));
    }

    @Override
    public void draw(@NonNull Canvas canvas, float cx, float cy, float size, long time) {
        if (size <= 0f) return;
        int lit = litAt(time);
        float along = along(time);
        // The bar turns into its work and out of it: the same shape, with nothing to fade.
        boolean same = isBar(before) && isBar(state);
        int saved = canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(size / BOX, size / BOX);
        if (along < 1f && !same) {
            // Each at its own time, or two half-seen shapes would lie on each other.
            float goes = Math.min(1f, along * 2f), comes = Math.max(0f, along * 2f - 1f);
            if (goes < 1f) shape(canvas, before, before == State.WORKS ? turnedTo : 0f, workedTo, 1f, 1f - goes, lit);
            else shape(canvas, state, turnAt(time), workedAt(time), 1f, comes, lit);
        } else {
            boolean leaves = state == State.REST && before == State.WORKS;
            shape(canvas, state, turnAt(time), leaves ? workedTo : workedAt(time), leaves ? 1f - along : 1f, 1f, lit);
        }
        canvas.restoreToCount(saved);
    }

    static boolean isBar(@NonNull State state) {
        return state == State.REST || state == State.WORKS;
    }

    private void shape(@NonNull Canvas canvas, @NonNull State state, float turned, long worked, float works, float shown, int lit) {
        float scale = SMALL + (1f - SMALL) * shown;
        canvas.scale(scale, scale);
        canvas.translate(-BOX / 2f, -BOX / 2f);
        paint(canvas, state, turned, worked, works, faded(lit, shown));
    }

    static int faded(int colour, float shown) {
        return ColorUtils.setAlphaComponent(colour, Math.round((colour >>> 24) * shown));
    }

    // The step's curve, cubic-bezier(.6, 0, .15, 1): it leaves slowly, and arrives slower.

    private static float x(float s) {
        float r = 1f - s;
        return 3f * r * r * s * .6f + 3f * r * s * s * .15f + s * s * s;
    }

    private static float y(float s) {
        return 3f * (1f - s) * s * s + s * s * s;
    }

    @VisibleForTesting
    static float eased(float t) {
        return y(solve(t, false));
    }

    /** When the curve is at {@code share} of its way. */
    private static float timeOf(float share) {
        return x(solve(share, true));
    }

    private static float solve(float at, boolean ofY) {
        float low = 0f, high = 1f;
        for (int i = 0; i < 20; i++) {
            float middle = (low + high) / 2f;
            if ((ofY ? y(middle) : x(middle)) < at) low = middle;
            else high = middle;
        }
        return (low + high) / 2f;
    }
}
