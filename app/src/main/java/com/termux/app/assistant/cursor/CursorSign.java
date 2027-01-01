package com.termux.app.assistant.cursor;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;
import androidx.core.graphics.ColorUtils;

import com.termux.app.controlbar.DockAssistant.State;
import com.termux.app.controlbar.DockAssistantSign;

/**
 * The Assistant's sign: a terminal's cursor. At rest it stands; at work it turns in place, an eighth at a time; it is a
 * "!" when it needs the user, a check when done and a cross when it broke off. The shape says the state, the colour
 * only says it again. Not a view and not a clock: who draws it says what time it is, and draws again after
 * {@link #waitAt}.
 */
public final class CursorSign implements DockAssistantSign {

    /** The square it is drawn in, in its own units. */
    private static final float BOX = 24f;
    private static final float BAR_LEFT = 8.7f, BAR_TOP = 2.9f, BAR_WIDE = 6.6f, BAR_HIGH = 18.2f;
    private static final float ASK_LEFT = 9.6f, ASK_TOP = 2.2f, ASK_WIDE = 4.8f, ASK_HIGH = 12.6f, DOT_Y = 19.3f, DOT_R = 2.5f;
    private static final float LINE = 4.3f;

    /** An eighth of a turn, with the moment it holds in it. */
    static final long STEP_MS = 600L;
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

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path check = new Path(), cross = new Path();
    @NonNull private State state = State.REST, before = State.REST;
    private long since = NEVER;
    private boolean still = true;
    private int litFrom, litTo;
    /** How far it had turned as it left its work, degrees. */
    private float turnedTo;

    public CursorSign() {
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(LINE);
        check.moveTo(4.8f, 12.8f);
        check.lineTo(9.6f, 17.6f);
        check.lineTo(19.2f, 6.8f);
        cross.moveTo(6.3f, 6.3f);
        cross.lineTo(17.7f, 17.7f);
        cross.moveTo(17.7f, 6.3f);
        cross.lineTo(6.3f, 17.7f);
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

    /** How far the bar is turned, degrees; it looks the same half a turn on. */
    @VisibleForTesting
    float turnAt(long time) {
        if (state != State.WORKS) {
            // On to the next time it stands, never back.
            return state == State.REST && before == State.WORKS ? turnedTo + (180f - turnedTo) * along(time) : 0f;
        }
        if (still) return STEP_DEGREES;
        long ran = Math.max(0L, time - since) % (4L * STEP_MS);
        return STEP_DEGREES * (ran / STEP_MS + eased((ran % STEP_MS) / (float) STEP_MS));
    }

    @Override
    public long waitAt(long time) {
        if (still) return STILL;
        if (changesAt(time)) return 0L;
        if (state != State.WORKS) return STILL;
        float step = (Math.max(0L, time - since) % STEP_MS) / (float) STEP_MS;
        if (step >= ARRIVES) return (long) Math.ceil((1f - step + SETS_OUT) * STEP_MS);
        return step < SETS_OUT ? (long) Math.ceil((SETS_OUT - step) * STEP_MS) : TURNS_EVERY_MS;
    }

    @Override
    public void draw(@NonNull Canvas canvas, float cx, float cy, float size, long time) {
        if (size <= 0f) return;
        paint.setColor(litAt(time));
        int alpha = paint.getAlpha();
        float along = along(time);
        // The bar turns into its work and out of it: the same shape, with nothing to fade.
        boolean same = isBar(before) && isBar(state);
        int saved = canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(size / BOX, size / BOX);
        if (along < 1f && !same) {
            // Each at its own time, or two half-seen shapes would lie on each other.
            float goes = Math.min(1f, along * 2f), comes = Math.max(0f, along * 2f - 1f);
            if (goes < 1f) shape(canvas, before, before == State.WORKS ? turnedTo : 0f, 1f - goes, alpha);
            else shape(canvas, state, turnAt(time), comes, alpha);
        } else {
            shape(canvas, state, turnAt(time), 1f, alpha);
        }
        canvas.restoreToCount(saved);
    }

    private static boolean isBar(@NonNull State state) {
        return state == State.REST || state == State.WORKS;
    }

    private void shape(@NonNull Canvas canvas, @NonNull State state, float turned, float shown, int alpha) {
        paint.setAlpha(Math.round(alpha * shown));
        int saved = canvas.save();
        float scale = SMALL + (1f - SMALL) * shown;
        canvas.scale(scale, scale);
        if (turned % 180f != 0f) canvas.rotate(turned);
        canvas.translate(-BOX / 2f, -BOX / 2f);
        paint.setStyle(state == State.DONE || state == State.FAILED ? Paint.Style.STROKE : Paint.Style.FILL);
        switch (state) {
            case ASKS:
                canvas.drawRoundRect(ASK_LEFT, ASK_TOP, ASK_LEFT + ASK_WIDE, ASK_TOP + ASK_HIGH, ASK_WIDE / 2f, ASK_WIDE / 2f, paint);
                canvas.drawCircle(BOX / 2f, DOT_Y, DOT_R, paint);
                break;
            case DONE:
                canvas.drawPath(check, paint);
                break;
            case FAILED:
                canvas.drawPath(cross, paint);
                break;
            default:
                canvas.drawRoundRect(BAR_LEFT, BAR_TOP, BAR_LEFT + BAR_WIDE, BAR_TOP + BAR_HIGH, BAR_WIDE / 2f, BAR_WIDE / 2f, paint);
        }
        canvas.restoreToCount(saved);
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
