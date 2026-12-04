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
 * Decides when the bot computes and draws a frame (10-bot.md, "Rest and motion"). Not a view: it
 * eases the twelve muscles toward the mood engine's projection, runs blinks, the gaze and the
 * speaking flap, rasterises through {@link BotRaster} and hands the coverage to one {@link Sink}
 * ({@link BotView}).
 *
 * <p>Nothing is scheduled at rest. A frame task (the {@link FaceClock}'s, which is the window
 * pipeline's {@code ASSISTANT_FACE} step) is posted only while a muscle is more than 0.005 from its
 * target, a blink runs, the gaze is more than 0.01 cells from its target, or the answer's flap
 * runs (30 Hz at most); each ends on its own. Blinks: one shortly after the page becomes active,
 * one at {@link #onSend}, one 0.3 s after {@link #onAnswerEnd}, and, while active, Kindalive's idle
 * life (face3d.js:208-215): a blink 2.4-6 s after the last one began and a sideways glance every
 * 1.8-5 s, each one delayed task and a short ease, nothing drawn in between; a still face reads as
 * a stare. Reduced motion has no idle life. A drift tick
 * (one delayed task) keeps the chemistry honest while the mood is visibly away from rest and
 * draws one frame, with no ease, when the face moved. Inactive (page off screen) cancels every
 * task. Main thread only; no allocation in a tick.
 */
public final class BotDirector {

    /** Receives the coverage after it changes. Read the array; do not keep it. */
    public interface Sink {
        void onBotFrame(float[] coverage, float intensity);
    }

    static final float EASE_TAU_S = 0.11f;
    static final float GAZE_TAU_S = 0.06f;
    static final float SPEECH_TAU_S = 0.05f;
    static final float BLINK_S = 0.16f;
    static final float MUSCLE_EPS = 0.005f;
    static final float GAZE_EPS = 0.01f;
    /** A drift tick moves the face only when a target moved this far. */
    static final float DRIFT_EPS = 0.03f;
    static final long FLAP_FRAME_MS = 33;
    static final long FLAP_PAUSE_MS = 1500;
    static final long WAIT_CAP_MS = 30_000;
    static final long DRIFT_MIN_MS = 30_000;
    static final long DRIFT_MAX_MS = 600_000;
    static final long DRIFT_DRIP_MS = 5_000;
    static final long GLANCE_MIN_MS = 900, GLANCE_SPAN_MS = 700;
    static final long ACTIVE_BLINK_MIN_MS = 500, ACTIVE_BLINK_SPAN_MS = 500;
    static final long ANSWER_BLINK_MS = 300;
    static final float REST_GAZE_Y = 1.0f;
    static final float FIELD_GAZE_Y = 1.6f;
    static final float WAIT_GAZE_X = 1.1f;
    static final float WAIT_GAZE_Y = -0.8f;
    /** Idle blinks: the next begins 2.4-6 s after the last began (face3d.js:210). */
    static final long IDLE_BLINK_MIN_MS = 2400, IDLE_BLINK_SPAN_MS = 3600;
    /** Idle glances: a new sideways target every 1.8-5 s (face3d.js:214). */
    static final long IDLE_GLANCE_MIN_MS = 1800, IDLE_GLANCE_SPAN_MS = 3200;
    /** An idle glance's target is uniform in +-this many cells (face3d.js:214, (r - 0.5) * 2.2). */
    static final float IDLE_GLANCE_X = 1.1f;
    private static final long NONE = Long.MIN_VALUE;

    private final FaceClock clock;
    private final Random rng;
    private final MoodEngine engine;
    private final BotRaster raster = new BotRaster();
    private final float[] coverage = new float[BotRaster.CELLS];
    private final float[] cur = new float[MoodProjection.MUSCLE_COUNT];
    private final float[] tgt = new float[MoodProjection.MUSCLE_COUNT];
    private final float[] rest = new float[MoodProjection.MUSCLE_COUNT];
    private final float[] eff = new float[MoodProjection.MUSCLE_COUNT];
    private final float[] scratch = new float[MoodProjection.MUSCLE_COUNT];
    private final float[] emotions = new float[MoodProjection.EMOTION_COUNT];
    private float intensity;

    private float gx, gy, tgx, tgy;
    private boolean asleep, focused, waiting;
    private long waitStartMs;
    private float glanceX;
    private float blinkPhase = -1f;
    private boolean idleLife = true;
    private float idleGlanceX;
    private int blinksStarted;

    private boolean speaking;
    private long speechStartMs, lastTextMs;
    private float speechJaw;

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
    private int draws;

    private final Runnable frameTask = this::frame;
    private final Runnable blinkTask = this::startEventBlink;
    private final Runnable glanceTask = this::onGlance;
    private final Runnable driftTask = this::onDrift;
    private final Runnable idleBlinkTask = this::onIdleBlink;
    private final Runnable idleGlanceTask = this::onIdleGlance;

    public BotDirector(@NonNull FaceClock clock, @NonNull Random rng, @NonNull MoodEngine engine) {
        this.clock = clock;
        this.rng = rng;
        this.engine = engine;
        engineMs = clock.nowMs();
        MoodProjection.muscles(engine, rest);
        System.arraycopy(rest, 0, tgt, 0, tgt.length);
        System.arraycopy(rest, 0, cur, 0, cur.length);
        updateIntensity();
        gx = tgx = 0f;
        gy = tgy = REST_GAZE_Y;
    }

    // ---- Public API -----------------------------------------------------------------------

    /** The view that draws the coverage; it is called at once with the current frame. */
    public void setSink(@Nullable Sink s) {
        sink = s;
        if (s != null) {
            renderNow();
            s.onBotFrame(coverage, intensity);
        }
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
            cancelAll();
            speaking = false;
            speechJaw = 0f;
            blinkPhase = -1f;
            return;
        }
        advanceEngine();
        MoodProjection.muscles(engine, tgt);
        updateIntensity();
        System.arraycopy(tgt, 0, cur, 0, cur.length);
        if (!waiting) tgx = 0f; // an idle glance does not outlive the time away
        gx = tgx;
        gy = tgy;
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
        MoodProjection.muscles(engine, tgt);
        updateIntensity();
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

    /** No model: eyes shut, gaze (0, +1). Awake again opens with one blink. */
    public void setAsleep(boolean isAsleep) {
        if (asleep == isAsleep) return;
        asleep = isAsleep;
        if (!asleep && active && !reduced) blinkPhase = 0.5f;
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

    float speechJaw() {
        return speechJaw;
    }

    float restMuscle(int i) {
        return rest[i];
    }

    int draws() {
        return draws;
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
        gx = tgx;
        gy = tgy;
    }

    private boolean muscleMoving() {
        for (int i = 0; i < cur.length; i++) {
            if (Math.abs(tgt[i] - cur[i]) > MUSCLE_EPS) return true;
        }
        return false;
    }

    private boolean gazeMoving() {
        return Math.abs(tgx - gx) > GAZE_EPS || Math.abs(tgy - gy) > GAZE_EPS;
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
        boolean jawBusy = !reduced && (flapping(now) || speechJaw > 0f);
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
            float k = (float) (1 - Math.exp(-dt / EASE_TAU_S));
            for (int i = 0; i < cur.length; i++) {
                cur[i] += (tgt[i] - cur[i]) * k;
                if (Math.abs(tgt[i] - cur[i]) <= MUSCLE_EPS) cur[i] = tgt[i];
            }
            float kg = (float) (1 - Math.exp(-dt / GAZE_TAU_S));
            gx += (tgx - gx) * kg;
            gy += (tgy - gy) * kg;
            if (Math.abs(tgx - gx) <= GAZE_EPS) gx = tgx;
            if (Math.abs(tgy - gy) <= GAZE_EPS) gy = tgy;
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
        }
        draw();
        dirty = false;
        lastDrawMs = now;
        boolean more = !reduced && (muscleMoving() || gazeMoving() || blinkPhase >= 0f
                || flapping(now) || speechJaw > 0f);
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
        float blink = asleep ? 1f : (blinkPhase >= 0f ? 1f - Math.abs(blinkPhase - 0.5f) * 2f : 0f);
        raster.render(eff, blink, gx, gy, coverage);
    }

    private void draw() {
        renderNow();
        draws++;
        Sink s = sink;
        if (s != null) s.onBotFrame(coverage, intensity);
    }

    private void updateIntensity() {
        MoodProjection.emotions(engine, emotions);
        intensity = emotions[MoodProjection.dominant(emotions)];
    }

    // ---- Blinks and glances ---------------------------------------------------------------

    private void blinkIn(long delayMs) {
        if (!active || reduced) return;
        clock.cancel(blinkTask);
        if (delayMs <= 0) {
            startEventBlink();
        } else {
            clock.postDelayed(blinkTask, delayMs);
        }
    }

    /** Send and answer-end blinks win over a running idle blink: it restarts as the event's blink. */
    private void startEventBlink() {
        if (active && !reduced) blinkPhase = -1f;
        startBlink();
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

    /** The next idle blink, 2.4-6 s from now; replaces a pending one. */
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
        if (!idleLifeRuns()) return;
        clock.postDelayed(idleGlanceTask, IDLE_GLANCE_MIN_MS + (long) (rng.nextDouble() * IDLE_GLANCE_SPAN_MS));
    }

    private void onIdleGlance() {
        if (!idleLifeRuns()) return;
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
        MoodProjection.muscles(engine, scratch);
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
            updateIntensity();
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
