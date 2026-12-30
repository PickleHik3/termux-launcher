/*
 * Adapted from Kindalive (https://github.com/smithandrewjohn/kindalive),
 * expression/web_assets/face3d.js (frame loop and speaking flap).
 * Copyright (c) 2026 Andrew Smith. MIT License.
 */
package com.termux.app.assistant.face;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.mood.MoodEngine;
import com.termux.app.assistant.mood.MoodProjection;

import java.util.Random;
import java.util.function.BooleanSupplier;

/**
 * Decides when the bot computes and draws a frame. Not a view: it moves the twelve muscles to the
 * mood engine's projection as {@link FaceManner} wears it, runs blinks, the gaze and the speaking
 * flap, rasterises through {@link BotRaster} and hands the coverage to one {@link Sink}
 * ({@link BotView}). Everything it moves eases in and out, the mood slowest: the face is company
 * beside the text, so nothing in it may jump or fidget.
 *
 * <p>Nothing is scheduled at rest. A frame task (the {@link FaceClock}'s, which is the window
 * pipeline's {@code ASSISTANT_FACE} step) is posted only while a muscle is more than 0.005 from its
 * target, a blink runs, the gaze is more than 0.01 cells from its target, or the answer's flap
 * runs (30 Hz at most); each ends on its own. Blinks: one shortly after the page becomes active,
 * one at {@link #onSend}, one 0.3 s after {@link #onAnswerEnd}, and, while active, an idle life: a
 * blink 4-9 s after the last one began and a small sideways look every 8-16 s, each one delayed
 * task and one ease, nothing drawn in between; a still face reads as a stare. Reduced motion has no
 * idle life. A drift tick
 * (one delayed task) keeps the chemistry honest while the mood is visibly away from rest and
 * draws one frame, with no ease, when the face moved. Inactive (page off screen) cancels every
 * task. Main thread only; no allocation in a tick.
 */
public final class BotDirector {

    /** Receives the face after it changes. The arrays are the director's own: read them, never write. */
    public interface Sink {
        /**
         * @param coverage how strongly each cell of the face is lit ({@link BotRaster#render})
         * @param head how far each cell is part of the head behind it ({@link BotRaster#head})
         */
        void onBotFrame(float[] coverage, float[] head);

        /**
         * One that draws the shapes themselves: told where they are, and never what they light. The pose is the
         * director's own, as the arrays are.
         */
        default boolean onBotPose(FacePose pose) {
            return false;
        }

        /** Told before a frame: how far the head has turned after the eyes, cells; 0 unless it watches. */
        default void onBotHead(float x, float y) {
        }
    }

    /**
     * The looks that are not the mood: what the face shows while it watches the Assistant's terminal, and of an
     * answer whose model says no mood. Few, and each one mild.
     */
    public enum Bearing {
        WATCH(.24f, .08f, .04f, .16f, .03f, .05f, .03f, .13f),
        CONCERN(0f, .22f, .18f, .12f, .40f, 0f, .02f, .05f),
        PONDER(.18f, .15f, .08f, .16f, .22f, 0f, .03f, .08f),
        CONTENT(.42f, .03f, 0f, .05f, 0f, .03f, 0f, .10f),
        /** At something with no terminal to watch: narrowed eyes, on what lies before it. */
        WORK(.14f, .04f, 0f, .42f, 0f, 0f, .16f, .24f),
        ASK(.24f, 0f, .34f, 0f, .16f, .46f, 0f, .06f),
        ANSWER(.40f, 0f, .06f, 0f, 0f, .14f, 0f, 0f),
        GLAD(.66f, 0f, .06f, 0f, 0f, .24f, 0f, 0f);

        private final float smile, sad, wide, tight, inner, outer, brow, pucker;

        Bearing(float smile, float sad, float wide, float tight, float inner, float outer, float brow, float pucker) {
            this.smile = smile;
            this.sad = sad;
            this.wide = wide;
            this.tight = tight;
            this.inner = inner;
            this.outer = outer;
            this.brow = brow;
            this.pucker = pucker;
        }

        void wear(float[] out) {
            java.util.Arrays.fill(out, 0f);
            out[MoodProjection.LIP_CORNER_PULL] = smile;
            out[MoodProjection.LIP_CORNER_DEPRESS] = sad;
            out[MoodProjection.EYELID_UPPER_RAISE] = wide;
            out[MoodProjection.EYELID_LOWER_TIGHTEN] = tight;
            out[MoodProjection.BROW_INNER_RAISE] = inner;
            out[MoodProjection.BROW_OUTER_RAISE] = outer;
            out[MoodProjection.BROW_LOWER] = brow;
            out[MoodProjection.LIP_PUCKER] = pucker;
        }
    }

    /** About how long a change of mood, and a look, take to arrive. */
    static final float MOOD_S = 0.75f;
    static final float GAZE_S = 0.42f;
    /** The head follows the eyes about this long after them. */
    static final float HEAD_S = 0.9f;
    static final float SPEECH_TAU_S = 0.05f;
    /** About how long the mouth takes to become the dots, and back; and how long the light takes over the three. */
    static final float WORKS_TAU_S = 0.07f, ROUND_S = 1.5f;
    static final float BLINK_S = 0.30f;
    static final float MUSCLE_EPS = 0.005f;
    static final float GAZE_EPS = 0.01f;
    /** A drift tick moves the face only when a target moved this far. */
    static final float DRIFT_EPS = 0.03f;
    static final long FLAP_FRAME_MS = 33;
    static final long FLAP_PAUSE_MS = 1500;
    static final long WAIT_CAP_MS = 30_000;
    /** How long the look at an answer's end stays. */
    static final long LOOK_MS = 4_000;
    static final long DRIFT_MIN_MS = 30_000;
    static final long DRIFT_MAX_MS = 600_000;
    static final long DRIFT_DRIP_MS = 5_000;
    /** The share of a blink in which the lids fall; they rise in the rest. */
    static final float BLINK_FALL = 0.4f;
    static final long GLANCE_MIN_MS = 2600, GLANCE_SPAN_MS = 1800;
    static final long ACTIVE_BLINK_MIN_MS = 500, ACTIVE_BLINK_SPAN_MS = 500;
    static final long ANSWER_BLINK_MS = 300;
    static final float REST_GAZE_Y = 0.8f;
    static final float FIELD_GAZE_Y = 1.6f;
    static final float WAIT_GAZE_X = 0.9f;
    static final float WAIT_GAZE_Y = -0.4f;
    /** Idle blinks: the next begins 4-9 s after the last began. */
    static final long IDLE_BLINK_MIN_MS = 4000, IDLE_BLINK_SPAN_MS = 5000;
    /** Idle glances: a new sideways target every 8-16 s. */
    static final long IDLE_GLANCE_MIN_MS = 8000, IDLE_GLANCE_SPAN_MS = 8000;
    /** An idle glance's target is uniform in +-this many cells. */
    static final float IDLE_GLANCE_X = 0.8f;
    private static final long NONE = Long.MIN_VALUE;

    private final FaceClock clock;
    private final Random rng;
    private final MoodEngine engine;
    private final FacePose pose = new FacePose();
    private final BotRaster raster = new BotRaster();
    private final float[] coverage = new float[BotRaster.CELLS], head = new float[BotRaster.CELLS];
    private final float[] cur = new float[MoodProjection.MUSCLE_COUNT];
    private final float[] tgt = new float[MoodProjection.MUSCLE_COUNT];
    private final float[] rest = new float[MoodProjection.MUSCLE_COUNT];
    private final float[] eff = new float[MoodProjection.MUSCLE_COUNT];
    private final float[] scratch = new float[MoodProjection.MUSCLE_COUNT];
    private final float[] mood = new float[MoodProjection.MUSCLE_COUNT];
    private final float[] speed = new float[MoodProjection.MUSCLE_COUNT];

    private float gx, gy, tgx, tgy, vgx, vgy;
    /** The head's turn after the eyes, while the face watches. */
    private float hx, hy, vhx, vhy;
    /** What it shows instead of its mood while it watches the terminal; null when it does not. */
    @Nullable private Bearing bearing;
    /** What it shows instead of its mood otherwise; null for its mood. */
    @Nullable private Bearing look;
    private boolean lookingAt;
    private float watchX, watchY;
    /** {@link #look} goes by itself. */
    private boolean lookPasses;
    private boolean asleep, focused, waiting;
    private long waitStartMs;
    private float glanceX;
    private float blinkPhase = -1f;
    private float shut;
    private boolean idleLife = true;
    private float idleGlanceX;
    private int blinksStarted;

    private boolean speaking;
    private long speechStartMs, lastTextMs;
    private float speechJaw;
    /** It works: dots stand where its mouth is while that does not speak. How far they do, and where their light is. */
    private boolean working;
    private float works, round;

    private boolean active;
    private boolean reduced;
    private BooleanSupplier reducedSource;
    private boolean framePosted;
    private boolean dirty;
    private long lastStepMs = NONE;
    private long lastDrawMs = NONE;
    private long engineMs;
    private long driftPeriodMs = DRIFT_MIN_MS;
    private boolean driftArmed;
    private Sink sink;
    private boolean brows = true;
    private int draws;

    private final Runnable frameTask = this::frame;
    private final Runnable blinkTask = this::startBlink;
    private final Runnable glanceTask = this::onGlance;
    private final Runnable driftTask = this::onDrift;
    private final Runnable idleBlinkTask = this::onIdleBlink;
    private final Runnable idleGlanceTask = this::onIdleGlance;
    private final Runnable lookTask = () -> setLook(null);

    public BotDirector(@NonNull FaceClock clock, @NonNull Random rng, @NonNull MoodEngine engine) {
        this.clock = clock;
        this.rng = rng;
        this.engine = engine;
        engineMs = clock.nowMs();
        project(rest);
        System.arraycopy(rest, 0, tgt, 0, tgt.length);
        System.arraycopy(rest, 0, cur, 0, cur.length);
        gx = tgx = 0f;
        gy = tgy = REST_GAZE_Y;
    }

    // ---- Public API -----------------------------------------------------------------------

    /** The view that draws the coverage; it is called at once with the current frame. */
    public void setSink(@Nullable Sink s) {
        sink = s;
        if (s != null) {
            renderNow();
            deliver(s);
        }
    }

    /** As small as in a chat brows run into the eyes under them: without. */
    public void setBrows(boolean are) {
        if (brows == are) return;
        brows = are;
        if (sink == null) return;
        renderNow();
        deliver(sink);
    }

    /**
     * The page is the current page, attached, visible and uncovered. Going inactive cancels every
     * task and draws nothing; coming back advances the engine by the time away, draws once at the
     * targets with no ease, arms one blink and, if the mood is away, the drift tick.
     */
    public void setActive(boolean nowActive) {
        if (nowActive == active) return;
        active = nowActive;
        if (nowActive && reducedSource != null) reduced = reducedSource.getAsBoolean();
        if (!nowActive) {
            // A look that was to pass has passed when it comes back.
            if (lookPasses) look = null;
            cancelAll();
            speaking = false;
            speechJaw = 0f;
            blinkPhase = -1f;
            return;
        }
        advanceEngine();
        project(tgt);
        if (!waiting) tgx = 0f; // an idle glance does not outlive the time away
        snapToTargets();
        speechJaw = 0f;
        blinkPhase = -1f;
        lastStepMs = NONE;
        driftPeriodMs = DRIFT_MIN_MS;
        dirty = true;
        ensureFrame();
        blinkIn(ACTIVE_BLINK_MIN_MS + (long) (rng.nextDouble() * ACTIVE_BLINK_SPAN_MS));
        if (waiting) armGlance();
        armIdleGlance();
        armDrift();
    }

    /** Where {@link #setActive} re-reads reduced motion on each reactivation; null keeps the last value. */
    public void setReducedMotionSource(@Nullable BooleanSupplier source) {
        reducedSource = source;
    }

    /** Reduced motion (animator scale 0): no eases, blinks, glances or flap; each change draws its target once. */
    public void setReducedMotion(boolean reducedMotion) {
        if (reducedMotion == reduced) return;
        reduced = reducedMotion;
        if (reduced) {
            clock.cancel(blinkTask);
            clock.cancel(glanceTask);
            stopIdleLife();
            retargetGaze();
            blinkPhase = -1f;
            speechJaw = 0f;
            snapToTargets();
            requestDraw();
        } else {
            if (waiting) armGlance();
            armIdleBlink();
            armIdleGlance();
        }
    }

    /** Advances the engine to now; call before applying an event's impulses. */
    public void advanceEngine() {
        long now = clock.nowMs();
        if (now > engineMs) engine.advance((now - engineMs) / 1000.0);
        engineMs = now;
    }

    /**
     * The engine's levels changed (impulses were applied): the face eases to the new muscles. Safe
     * while inactive, when the next {@link #setActive} draws the result.
     */
    public void onMoodChanged() {
        project(tgt);
        driftPeriodMs = DRIFT_MIN_MS;
        if (active) {
            if (reduced) {
                snapToTargets();
                requestDraw();
            } else {
                ensureFrame();
            }
            armDrift();
        }
    }

    /** The person sent a message: one blink. */
    public void onSend() {
        blinkIn(0);
    }

    /** An answer ended: the flap stops and one blink follows 0.3 s later. */
    public void onAnswerEnd() {
        endSpeech();
        blinkIn(ANSWER_BLINK_MS);
    }

    /** The field has focus (Composing, or a follow-up): the bot watches it. */
    public void setFieldFocused(boolean isFocused) {
        if (focused == isFocused) return;
        focused = isFocused;
        retargetGaze();
    }

    /** A request waits for its first word: glances for at most 30 s; false ends them. */
    public void setWaiting(boolean isWaiting) {
        if (waiting == isWaiting) return;
        waiting = isWaiting;
        glanceX = 0f;
        clock.cancel(glanceTask);
        if (waiting) {
            waitStartMs = clock.nowMs();
            if (active && !reduced) armGlance();
        }
        retargetGaze();
    }

    /** The face watches the terminal and shows {@code how}; null: it is itself again. */
    public void setBearing(@Nullable Bearing how) {
        if (bearing == how) return;
        boolean idles = bearing == null || how == null;
        bearing = how;
        if (how == null) lookingAt = false;
        if (idles) {
            if (how == null) armIdleGlance();
            else stopGlances();
            retargetGaze();
        }
        onMoodChanged();
    }

    /** The face shows {@code how} in place of its mood, till the next; null: its mood again. The terminal's comes first. */
    public void setLook(@Nullable Bearing how) {
        clock.cancel(lookTask);
        lookPasses = false;
        if (look == how) return;
        look = how;
        advanceEngine();
        retargetGaze();
        onMoodChanged();
    }

    /** The same for a moment: then it is itself again. */
    public void showLook(@NonNull Bearing how) {
        setLook(active ? how : null);
        if (!active) return;
        lookPasses = true;
        clock.postDelayed(lookTask, LOOK_MS);
    }

    /** While it watches: the place its eyes hold, cells from straight ahead. */
    public void lookAt(float x, float y) {
        if (bearing == null) return;
        lookingAt = true;
        watchX = x;
        watchY = y;
        retargetGaze();
    }

    /** While it watches: up from the terminal, at the user. */
    public void lookUp() {
        if (!lookingAt) return;
        lookingAt = false;
        retargetGaze();
    }

    /** Glances would take its eyes off what it watches; blinks go on. */
    private void stopGlances() {
        clock.cancel(idleGlanceTask);
        idleGlanceX = 0f;
    }

    /** No model: eyes shut, gaze (0, +1). Awake again opens with one blink. */
    public void setAsleep(boolean isAsleep) {
        if (asleep == isAsleep) return;
        asleep = isAsleep;
        if (!asleep && active && !reduced) blinkPhase = BLINK_FALL;
        if (asleep) {
            stopIdleLife();
        } else {
            armIdleBlink();
            armIdleGlance();
        }
        retargetGaze();
        requestDraw();
    }

    /** Idle blinks and glances while active (on by default); off keeps only the event blinks. */
    void setIdleLife(boolean on) {
        if (idleLife == on) return;
        idleLife = on;
        if (on) {
            armIdleBlink();
            armIdleGlance();
        } else {
            stopIdleLife();
            retargetGaze();
        }
    }

    /** Visible text arrived in the answer; the mouth flaps from the first until 1.5 s after the last. */
    public void onSpeechText(long nowMs) {
        lastTextMs = nowMs;
        if (!speaking) {
            speaking = true;
            speechStartMs = nowMs;
        }
        if (active && !reduced) ensureFrame();
    }

    /** An answer is made: its mouth is three dots, but for the words it says. */
    public void setWorking(boolean isWorking) {
        if (working == isWorking) return;
        working = isWorking;
        if (!active) return;
        if (reduced) requestDraw();
        else ensureFrame();
    }

    /** The answer ended, stopped or failed: the target jaw is 0 and the mouth eases shut. */
    public void endSpeech() {
        if (!speaking) return;
        speaking = false;
        if (active && speechJaw > 0f) ensureFrame();
    }

    /** Drops every task and the sink. */
    public void release() {
        active = false;
        cancelAll();
        sink = null;
    }

    // ---- Reads for tests and the view ----------------------------------------------------

    float[] coverage() {
        return coverage;
    }

    float muscle(int i) {
        return cur[i];
    }

    float gazeX() {
        return gx;
    }

    float gazeY() {
        return gy;
    }

    /** How far a blink, or sleep, has the eyes shut: 0 to 1. */
    @androidx.annotation.VisibleForTesting
    float shut() {
        return shut;
    }

    float speechJaw() {
        return speechJaw;
    }

    /** The look it was last given; null when that has passed. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    public Bearing look() {
        return look;
    }

    float restMuscle(int i) {
        return rest[i];
    }

    int blinksStarted() {
        return blinksStarted;
    }

    // ---- Scheduling -----------------------------------------------------------------------

    private void cancelAll() {
        clock.cancel(frameTask);
        clock.cancel(blinkTask);
        clock.cancel(glanceTask);
        clock.cancel(driftTask);
        clock.cancel(idleBlinkTask);
        clock.cancel(idleGlanceTask);
        clock.cancel(lookTask);
        lookPasses = false;
        idleGlanceX = 0f;
        framePosted = false;
        driftArmed = false;
        lastStepMs = NONE;
    }

    private void ensureFrame() {
        if (!active || framePosted) return;
        framePosted = true;
        clock.postFrame(frameTask);
    }

    /** Draws once at the current state, without easing, then parks. */
    private void requestDraw() {
        if (!active) return;
        dirty = true;
        ensureFrame();
    }

    private void snapToTargets() {
        System.arraycopy(tgt, 0, cur, 0, cur.length);
        java.util.Arrays.fill(speed, 0f);
        gx = tgx;
        gy = tgy;
        vgx = vgy = 0f;
        hx = headGoalX();
        hy = headGoalY();
        vhx = vhy = 0f;
        works = working ? 1f : 0f;
        // Where one of the three is lit, for one that stands still.
        round = 0.12f;
    }

    private float headGoalX() { return lookingAt ? gx : 0f; }

    private float headGoalY() { return lookingAt ? gy : 0f; }

    /** The look it has, or the engine's mood as the face wears it. */
    private void project(float[] out) {
        Bearing worn = bearing != null ? bearing : look;
        if (worn != null) {
            worn.wear(out);
            return;
        }
        MoodProjection.muscles(engine, mood);
        FaceManner.wear(mood, out);
    }

    private boolean muscleMoving() {
        for (int i = 0; i < cur.length; i++) {
            if (cur[i] != tgt[i] && (Math.abs(tgt[i] - cur[i]) > MUSCLE_EPS || speed[i] != 0f)) return true;
        }
        return false;
    }

    private boolean gazeMoving() {
        return Math.abs(tgx - gx) > GAZE_EPS || Math.abs(tgy - gy) > GAZE_EPS
            || Math.abs(vgx) > GAZE_EPS || Math.abs(vgy) > GAZE_EPS || headMoving();
    }

    private boolean headMoving() {
        return Math.abs(headGoalX() - hx) > GAZE_EPS || Math.abs(headGoalY() - hy) > GAZE_EPS
            || Math.abs(vhx) > GAZE_EPS || Math.abs(vhy) > GAZE_EPS;
    }

    private boolean flapping(long now) {
        return speaking && now - lastTextMs <= FLAP_PAUSE_MS;
    }

    private void frame() {
        framePosted = false;
        if (!active) return;
        long now = clock.nowMs();
        boolean easing = !reduced && muscleMoving();
        boolean blinking = blinkPhase >= 0f;
        boolean gazing = !reduced && gazeMoving();
        boolean jawBusy = !reduced && (flapping(now) || speechJaw > 0f || working || works > 0f);
        // A flap alone draws at most 30 Hz: an early step posts again and draws nothing.
        if (!dirty && !easing && !blinking && !gazing && jawBusy
                && lastDrawMs != NONE && now - lastDrawMs < FLAP_FRAME_MS) {
            ensureFrame();
            return;
        }
        double dt = lastStepMs == NONE ? 1 / 60. : Math.min(.1, Math.max(0, (now - lastStepMs) / 1000.));
        lastStepMs = now;
        if (reduced) {
            snapToTargets();
            blinkPhase = -1f;
            speechJaw = 0f;
        } else {
            // Springs with no bounce: a change starts from rest and settles, whenever the next one comes.
            float w = 2f / MOOD_S, e = keep(w, dt);
            for (int i = 0; i < cur.length; i++) {
                float c = cur[i] - tgt[i], q = (speed[i] + w * c) * (float) dt;
                speed[i] = (speed[i] - w * q) * e;
                cur[i] = tgt[i] + (c + q) * e;
                if (Math.abs(tgt[i] - cur[i]) <= MUSCLE_EPS && Math.abs(speed[i]) <= MUSCLE_EPS * w) {
                    cur[i] = tgt[i];
                    speed[i] = 0f;
                }
            }
            float wg = 2f / GAZE_S, eg = keep(wg, dt);
            float cx = gx - tgx, qx = (vgx + wg * cx) * (float) dt;
            float cy = gy - tgy, qy = (vgy + wg * cy) * (float) dt;
            vgx = (vgx - wg * qx) * eg;
            vgy = (vgy - wg * qy) * eg;
            gx = tgx + (cx + qx) * eg;
            gy = tgy + (cy + qy) * eg;
            float wh = 2f / HEAD_S, eh = keep(wh, dt), nx = headGoalX(), ny = headGoalY();
            float dx = hx - nx, sx = (vhx + wh * dx) * (float) dt;
            float dy = hy - ny, sy = (vhy + wh * dy) * (float) dt;
            vhx = (vhx - wh * sx) * eh;
            vhy = (vhy - wh * sy) * eh;
            hx = nx + (dx + sx) * eh;
            hy = ny + (dy + sy) * eh;
            if (!gazeMoving()) {
                gx = tgx;
                gy = tgy;
                vgx = vgy = 0f;
                hx = headGoalX();
                hy = headGoalY();
                vhx = vhy = 0f;
            }
            if (blinkPhase >= 0f) {
                blinkPhase += (float) (dt / BLINK_S);
                if (blinkPhase > 1f) blinkPhase = -1f;
            }
            float st = 0f;
            if (flapping(now)) {
                double t = (now - speechStartMs) / 1000.0;
                st = (float) (0.06 + 0.16 * Math.abs(0.6 * Math.sin(2 * Math.PI * 2.2 * t)
                        + 0.4 * Math.sin(2 * Math.PI * 3.4 * t + 1.7)));
            }
            speechJaw += (st - speechJaw) * (float) (1 - Math.exp(-dt / SPEECH_TAU_S));
            if (st == 0f && speechJaw < 0.002f) speechJaw = 0f;
            float dots = working && !flapping(now) ? 1f : 0f;
            works += (dots - works) * (float) (1 - Math.exp(-dt / WORKS_TAU_S));
            if (Math.abs(dots - works) < 0.01f) works = dots;
            round = works == 0f ? 0f : (round + (float) dt / ROUND_S) % 1f;
        }
        draw();
        dirty = false;
        lastDrawMs = now;
        boolean more = !reduced && (muscleMoving() || gazeMoving() || blinkPhase >= 0f
                || flapping(now) || speechJaw > 0f || working || works > 0f);
        if (more) {
            ensureFrame();
        } else {
            // Parked: the next frame starts a new motion and its first step is one display frame.
            lastStepMs = NONE;
        }
    }

    private void renderNow() {
        System.arraycopy(cur, 0, eff, 0, eff.length);
        eff[MoodProjection.JAW_OPEN] = Math.min(1f, cur[MoodProjection.JAW_OPEN] + speechJaw);
        if (!brows) eff[MoodProjection.BROW_INNER_RAISE] = eff[MoodProjection.BROW_OUTER_RAISE] = eff[MoodProjection.BROW_LOWER] = 0f;
        shut = asleep ? 1f : blinkPhase >= 0f ? lids(blinkPhase) : 0f;
        pose.set(eff, shut, gx, gy, works, round);
    }

    /** What a spring of rate {@code w} keeps of its distance after {@code dt}, near enough to exp(-w dt). */
    private static float keep(float w, double dt) {
        double x = w * dt;
        return (float) (1 / (1 + x + .48 * x * x + .235 * x * x * x));
    }

    /** How far shut the lids are at {@code phase} of a blink: they fall, then rise more slowly. */
    static float lids(float phase) {
        return phase < BLINK_FALL ? smooth(phase / BLINK_FALL) : 1f - smooth((phase - BLINK_FALL) / (1f - BLINK_FALL));
    }

    private static float smooth(float t) {
        if (t <= 0f) return 0f;
        if (t >= 1f) return 1f;
        return t * t * t * (t * (t * 6f - 15f) + 10f);
    }

    private void deliver(Sink s) {
        if (s.onBotPose(pose)) return;
        // The dots stand still; the light moves over them.
        raster.render(pose, coverage);
        BotRaster.head(gx, gy - REST_GAZE_Y, head);
        s.onBotHead(hx, hy);
        s.onBotFrame(coverage, head);
    }

    private void draw() {
        renderNow();
        draws++;
        Sink s = sink;
        if (s != null) deliver(s);
    }

    // ---- Blinks and glances ---------------------------------------------------------------

    private void blinkIn(long delayMs) {
        if (!active || reduced) return;
        clock.cancel(blinkTask);
        if (delayMs <= 0) {
            // One already on its way is the event's too: starting over would open the lids at once.
            startBlink();
        } else {
            clock.postDelayed(blinkTask, delayMs);
        }
    }

    private void startBlink() {
        if (!active || reduced || blinkPhase >= 0f) return;
        blinkPhase = 0f;
        blinksStarted++;
        armIdleBlink();
        ensureFrame();
    }

    private boolean idleLifeRuns() {
        return idleLife && active && !reduced && !asleep;
    }

    private boolean glancesRun() {
        return idleLifeRuns() && bearing == null;
    }

    /** The next idle blink, {@link #IDLE_BLINK_MIN_MS} from now or later; replaces a pending one. */
    private void armIdleBlink() {
        clock.cancel(idleBlinkTask);
        if (!idleLifeRuns()) return;
        clock.postDelayed(idleBlinkTask, IDLE_BLINK_MIN_MS + (long) (rng.nextDouble() * IDLE_BLINK_SPAN_MS));
    }

    private void onIdleBlink() {
        if (!idleLifeRuns()) return;
        startBlink();
        // A blink already running did not re-arm: keep the chain going.
        if (blinkPhase >= 0f) armIdleBlink();
    }

    private void armIdleGlance() {
        clock.cancel(idleGlanceTask);
        if (!glancesRun()) return;
        clock.postDelayed(idleGlanceTask, IDLE_GLANCE_MIN_MS + (long) (rng.nextDouble() * IDLE_GLANCE_SPAN_MS));
    }

    private void onIdleGlance() {
        if (!glancesRun()) return;
        idleGlanceX = (float) ((rng.nextDouble() - 0.5) * 2.0 * IDLE_GLANCE_X);
        retargetGaze();
        armIdleGlance();
    }

    /** Cancels idle blinks and glances; the gaze returns to centre at the next retarget. */
    private void stopIdleLife() {
        clock.cancel(idleBlinkTask);
        clock.cancel(idleGlanceTask);
        idleGlanceX = 0f;
    }

    private void retargetGaze() {
        float nx, ny;
        if (asleep) {
            nx = 0f;
            ny = REST_GAZE_Y;
        } else if (lookingAt) {
            nx = watchX;
            ny = watchY;
        } else if (bearing != null) {
            nx = 0f;
            ny = REST_GAZE_Y;
        } else if (look == Bearing.WORK) {
            nx = idleGlanceX;
            ny = FIELD_GAZE_Y;
        } else if (waiting) {
            nx = glanceX;
            ny = WAIT_GAZE_Y;
        } else {
            nx = idleGlanceX;
            ny = focused ? FIELD_GAZE_Y : REST_GAZE_Y;
        }
        if (nx == tgx && ny == tgy) return;
        tgx = nx;
        tgy = ny;
        if (!active) return;
        if (reduced) {
            snapToTargets();
            requestDraw();
        } else {
            ensureFrame();
        }
    }

    private void armGlance() {
        if (!active || reduced || !waiting) return;
        long now = clock.nowMs();
        long delay = GLANCE_MIN_MS + (long) (rng.nextDouble() * GLANCE_SPAN_MS);
        // At the cap the gaze holds where it is.
        if (now + delay >= waitStartMs + WAIT_CAP_MS) return;
        clock.cancel(glanceTask);
        clock.postDelayed(glanceTask, delay);
    }

    private void onGlance() {
        if (!active || reduced || !waiting) return;
        if (clock.nowMs() >= waitStartMs + WAIT_CAP_MS) return;
        glanceX = glanceX == 0f ? (rng.nextBoolean() ? WAIT_GAZE_X : -WAIT_GAZE_X) : 0f;
        retargetGaze();
        armGlance();
    }

    // ---- Drift ----------------------------------------------------------------------------

    private boolean visiblyAway() {
        if (engine.activeDrips() > 0) return true;
        for (int i = 0; i < tgt.length; i++) {
            if (Math.abs(tgt[i] - rest[i]) >= DRIFT_EPS) return true;
        }
        return false;
    }

    private void armDrift() {
        clock.cancel(driftTask);
        driftArmed = false;
        if (!active || !visiblyAway()) return;
        driftArmed = true;
        clock.postDelayed(driftTask, engine.activeDrips() > 0 ? DRIFT_DRIP_MS : driftPeriodMs);
    }

    private void onDrift() {
        driftArmed = false;
        if (!active) return;
        advanceEngine();
        project(scratch);
        boolean moved = false;
        for (int i = 0; i < scratch.length; i++) {
            if (Math.abs(scratch[i] - tgt[i]) >= DRIFT_EPS) {
                moved = true;
                break;
            }
        }
        if (moved) {
            System.arraycopy(scratch, 0, tgt, 0, tgt.length);
            System.arraycopy(scratch, 0, cur, 0, cur.length);
            java.util.Arrays.fill(speed, 0f);
            requestDraw();
        } else {
            driftPeriodMs = Math.min(DRIFT_MAX_MS, driftPeriodMs * 2);
        }
        armDrift();
    }

    boolean driftArmed() {
        return driftArmed;
    }

    long driftPeriodMs() {
        return driftPeriodMs;
    }
}
