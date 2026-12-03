package com.termux.app.assistant.face;

import java.util.ArrayList;
import java.util.Random;

/**
 * Decides when the Dot face computes and draws a frame. Not a view: it owns one
 * {@link FaceTimeline} and up to three lanes of LED state (hero, header mini, bar mini) that
 * {@link FaceView}s and the control bar mark listen to. Hero and header mini share the director,
 * so they never disagree.
 *
 * <p>Nothing is scheduled at rest. A frame task is posted only while something moves (a morph, a
 * gesture, a reaction, a gaze saccade, a loop) and somebody is listening; the last frame is the
 * target's canonical sample, after which the director parks. Idle blinks and glances are discrete
 * delayed events through one token, armed only while the page is active and the face is READY.
 *
 * <p>"Active" is the page being shown. The bar mark is the exception: while a request runs
 * (state THINKING or ANSWERING) the bar lane keeps ticking with the page away, gets a frame only
 * when it changed, and gets one last frame when the request ends or THINKING hits its 30 s cap
 * (the face then holds its pose). Main thread only.
 */
public final class FaceDirector {

    /** Receives the arrays of a lane after they change. Do not keep the arrays' values; read them. */
    public interface Listener {
        void onFrame(float[] accent, float[] white);
    }

    /** A brief one-shot expression from the ready face. */
    public enum Reaction { PLEASED, UNSURE }

    /** Test hook: every idle or reaction gesture the moment it starts. */
    interface GestureObserver {
        void onGesture(FaceGesture gesture, long atMs);
    }

    public static final long THINKING_CAP_MS = 30_000;
    static final long BLINK_MIN_MS = 3500, BLINK_SPAN_MS = 4000;
    static final long GLANCE_MIN_MS = 12000, GLANCE_SPAN_MS = 12000;
    static final long GESTURE_GAP_MS = 1500;
    /** LED persistence tail after a move: 74 ms half-life is under 1% after this. */
    static final long SETTLE_MS = 450;
    private static final double SACCADE_MS = 56;
    private static final double FOLLOW_LAG_MS = 47;
    private static final long NONE = Long.MIN_VALUE;

    private enum Motion { NONE, GESTURE, REACTION }

    /** One audience's LED state and scratch. */
    private static final class Lane {
        final int width;
        final FaceRaster raster;
        final float[] a, w, ta, tw, pa, pw;
        final float[] frame;
        final FaceParams raw = new FaceParams(), out = new FaceParams();
        final FaceParams src = new FaceParams(), dst = new FaceParams();
        boolean srcFrozen;
        final ArrayList<Listener> listeners = new ArrayList<>(2);

        Lane(int width, boolean bar) {
            this.width = width;
            raster = new FaceRaster(width);
            int n = raster.cells;
            a = new float[n]; w = new float[n]; ta = new float[n]; tw = new float[n];
            pa = new float[n]; pw = new float[n];
            frame = bar ? new float[n] : null;
        }
    }

    private final FaceClock clock;
    private final Random rng;
    private final FaceTimeline timeline = new FaceTimeline();
    private Lane hero, mini, bar;

    private FaceState state = FaceState.READY;
    private long stateStartMs;
    private double epoch;
    private double morphDur;
    private FaceState fromState = FaceState.READY;
    private long fromStartMs;
    private double fromEpoch;
    private long busyUntilMs;
    private boolean capped;
    private long capMs;

    private Motion motion = Motion.NONE;
    private FaceGesture gesture;
    private FaceState reactionPeak;
    private long motionStartMs;
    private double motionDur;

    private boolean active;
    private boolean reduced;
    private long lastMs = NONE;
    private boolean framePosted;

    private float attX0, attY0, attX1, attY1;
    private long attStartMs = NONE;

    private long nextBlinkMs = NONE, nextGlanceMs = NONE;
    private long idleAtMs = NONE;
    private GestureObserver observer;

    private final Runnable frameTask = this::frame;
    private final Runnable idleTask = this::onIdle;

    public FaceDirector(FaceClock clock, Random rng) {
        this.clock = clock;
        this.rng = rng;
        stateStartMs = clock.nowMs();
    }

    // ---- Public API -----------------------------------------------------------------------

    /** Sets the face's state; the face morphs from where it is. A request runs in THINKING and ANSWERING. */
    public void setState(FaceState next) {
        if (next == state) return;
        long now = clock.nowMs();
        boolean wasRunning = running(state);
        boolean steady = motion == Motion.NONE && now - stateStartMs >= morphDur * 1000;
        if (steady) {
            fromState = state;
            fromStartMs = stateStartMs;
            fromEpoch = epoch;
        }
        freezeSources(!steady);
        clearIdle();
        motion = Motion.NONE;
        state = next;
        stateStartMs = now;
        capped = false;
        morphDur = reduced ? 0 : durationFor(fromState, next);
        epoch = morphDur;
        busyUntilMs = reduced ? 0 : now + (long) (morphDur * 1000) + SETTLE_MS;
        if (reduced) {
            snapAll(now);
            publishPage(true);
            if (running(next) || wasRunning) publishBar(true);
        } else if (wasRunning && !running(next)) {
            // The request ended: the bar draws the new rest face once and stops.
            if (bar != null) {
                canonical(bar, now);
                publishBar(true);
            }
        }
        drive(now);
    }

    /** Where the gaze rests, -1..1 each way; the eyes move once and stay. Callers hold (0, 0) outside READY. */
    public void setAttention(float x, float y) {
        if (x == attX1 && y == attY1) return;
        long now = clock.nowMs();
        if (reduced || !active) {
            attX0 = attX1 = x;
            attY0 = attY1 = y;
            attStartMs = NONE;
            if (reduced && active) {
                snapAll(now);
                publishPage(true);
            }
            return;
        }
        attX0 = attX(now);
        attY0 = attY(now);
        attX1 = x;
        attY1 = y;
        attStartMs = now;
        busyUntilMs = Math.max(busyUntilMs, now + (long) (SACCADE_MS + FOLLOW_LAG_MS) + SETTLE_MS);
        drive(now);
    }

    /** One shot from the ready face that returns to the current state. Ignored unless READY, active and animated. */
    public void react(Reaction reaction) {
        long now = clock.nowMs();
        if (!active || reduced || state != FaceState.READY) return;
        clearIdle();
        reactionPeak = reaction == Reaction.PLEASED ? FaceState.PLEASED : FaceState.UNSURE;
        motionDur = reaction == Reaction.PLEASED ? 1.67 : 1.85;
        motion = Motion.REACTION;
        motionStartMs = now;
        drive(now);
    }

    /**
     * The page is the current page, attached, visible and uncovered. Going inactive cancels the
     * idle timer and, unless a request mirrors to the bar, the frame task; coming back redraws once.
     */
    public void setActive(boolean nowActive) {
        if (nowActive == active) return;
        active = nowActive;
        long now = clock.nowMs();
        clearIdle();
        if (nowActive) {
            lastMs = NONE;
            snapPage(now);
            publishPage(true);
        } else {
            motion = Motion.NONE;
            attX0 = attX1;
            attY0 = attY1;
            attStartMs = NONE;
        }
        drive(now);
    }

    /** Reduced motion (system animator scale 0): each state change draws its canonical frame at once. */
    public void setReducedMotion(boolean reducedMotion) {
        if (reducedMotion == reduced) return;
        reduced = reducedMotion;
        long now = clock.nowMs();
        clearIdle();
        motion = Motion.NONE;
        if (reduced) {
            morphDur = 0;
            epoch = 0;
            busyUntilMs = 0;
            snapAll(now);
            publishPage(true);
        }
        drive(now);
    }

    /** Drops every listener and pending callback. */
    public void release() {
        active = false;
        clearIdle();
        clock.cancel(frameTask);
        framePosted = false;
        motion = Motion.NONE;
        if (hero != null) hero.listeners.clear();
        if (mini != null) mini.listeners.clear();
        if (bar != null) bar.listeners.clear();
    }

    /** Listens on the page's hero (width {@link FaceParams#HERO}) or header mini ({@link FaceParams#MINI}); called once with the current frame. */
    public void addPageListener(int width, Listener listener) {
        Lane lane = pageLane(width);
        if (!lane.listeners.contains(listener)) lane.listeners.add(listener);
        listener.onFrame(lane.a, lane.w);
        drive(clock.nowMs());
    }

    public void removePageListener(int width, Listener listener) {
        Lane lane = width == FaceParams.HERO ? hero : mini;
        if (lane != null) lane.listeners.remove(listener);
        drive(clock.nowMs());
    }

    /**
     * Listens as the control bar mark: frames only while a request runs, one last at its end.
     * Called once with the current frame, which is the parked READY face at rest.
     */
    public void addBarListener(Listener listener) {
        long now = clock.nowMs();
        if (bar == null) {
            bar = new Lane(FaceParams.MINI, true);
            if (running(state)) snap(bar, now); else canonical(bar, now);
            copyPrev(bar);
            updateBarFrame();
        }
        if (!bar.listeners.contains(listener)) bar.listeners.add(listener);
        listener.onFrame(bar.a, bar.w);
        drive(now);
    }

    public void removeBarListener(Listener listener) {
        if (bar != null) bar.listeners.remove(listener);
        drive(clock.nowMs());
    }

    /** The bar lane's light per cell, accent plus white clamped to 1, for {@code FaceMark.draw}. Null until a bar listener exists. */
    public float[] barFrame() {
        return bar == null ? null : bar.frame;
    }

    public FaceState state() {
        return state;
    }

    /** True while a request is mirrored: THINKING or ANSWERING. */
    public static boolean running(FaceState s) {
        return s == FaceState.THINKING || s == FaceState.ANSWERING;
    }

    void setGestureObserver(GestureObserver o) {
        observer = o;
    }

    // ---- Scheduling -----------------------------------------------------------------------

    private static boolean isLoop(FaceState s) {
        return s == FaceState.LISTENING || s == FaceState.THINKING || s == FaceState.ANSWERING;
    }

    private static double durationFor(FaceState from, FaceState to) {
        if (to == FaceState.ASLEEP) return 1.467;
        if (from == FaceState.ASLEEP) return 1.017;
        switch (to) {
            case LISTENING: return .717;
            case THINKING: return .867;
            case READY: return .7;
            default: return .8;
        }
    }

    private boolean pageConsumer() {
        return active && ((hero != null && !hero.listeners.isEmpty()) || (mini != null && !mini.listeners.isEmpty()));
    }

    private boolean barConsumer() {
        return bar != null && !bar.listeners.isEmpty() && running(state);
    }

    private boolean moving(long now) {
        return motion != Motion.NONE || now < busyUntilMs || (isLoop(state) && !capped && !reduced);
    }

    /** Posts the frame task if something moves for a listener, else cancels it; arms the idle timer. */
    private void drive(long now) {
        boolean consumer = pageConsumer() || barConsumer();
        if (consumer && moving(now)) {
            if (!framePosted) {
                framePosted = true;
                clock.postFrame(frameTask);
            }
        } else if (framePosted) {
            framePosted = false;
            clock.cancel(frameTask);
        }
        armIdle(now);
    }

    private void frame() {
        framePosted = false;
        step(clock.nowMs());
    }

    private void step(long now) {
        double dt = lastMs == NONE ? 1 / 60. : Math.min(.1, Math.max(0, (now - lastMs) / 1000.));
        lastMs = now;
        boolean justCapped = false;
        if (state == FaceState.THINKING && !capped && now - stateStartMs >= THINKING_CAP_MS) {
            capped = true;
            capMs = stateStartMs + THINKING_CAP_MS;
            justCapped = true;
        }
        if (motion != Motion.NONE && now >= motionStartMs + (long) (motionDur * 1000)) {
            finishMotion();
        }
        boolean moving = moving(now);
        boolean pageOn = active;
        boolean barOn = barConsumer();
        if (hero != null && pageOn && !hero.listeners.isEmpty()) advance(hero, now, dt, moving);
        if (mini != null && pageOn && !mini.listeners.isEmpty()) advance(mini, now, dt, moving);
        if (bar != null && barOn) advance(bar, now, dt, moving);
        if (justCapped) {
            // Hold the pose for any lane that was not drawn this tick, so a returning page matches.
            if (hero != null && !(pageOn && !hero.listeners.isEmpty())) snap(hero, now);
            if (mini != null && !(pageOn && !mini.listeners.isEmpty())) snap(mini, now);
            if (bar != null && !barOn) snap(bar, now);
        }
        publishPage(false);
        publishBar(false);
        drive(now);
    }

    private void advance(Lane lane, long now, double dt, boolean moving) {
        if (moving) {
            renderTarget(lane, now);
            FaceLeds.respond(lane.a, lane.w, lane.ta, lane.tw, dt);
            FaceLeds.clamp(lane.a, lane.w);
        } else {
            snap(lane, now);
        }
    }

    private void finishMotion() {
        long end = motionStartMs + (long) (motionDur * 1000);
        if (motion == Motion.GESTURE) {
            if (gesture == FaceGesture.GLANCE) {
                nextGlanceMs = end + GLANCE_MIN_MS + (long) (rng.nextDouble() * GLANCE_SPAN_MS);
                nextBlinkMs = Math.max(nextBlinkMs, end + GESTURE_GAP_MS);
            } else {
                nextBlinkMs = end + BLINK_MIN_MS + (long) (rng.nextDouble() * BLINK_SPAN_MS);
                nextGlanceMs = Math.max(nextGlanceMs, end + GESTURE_GAP_MS);
            }
        } else {
            nextBlinkMs = Math.max(nextBlinkMs, end + GESTURE_GAP_MS);
            nextGlanceMs = Math.max(nextGlanceMs, end + GESTURE_GAP_MS);
        }
        motion = Motion.NONE;
    }

    // ---- Idle gestures --------------------------------------------------------------------

    private void clearIdle() {
        clock.cancel(idleTask);
        idleAtMs = NONE;
        nextBlinkMs = nextGlanceMs = NONE;
    }

    private void armIdle(long now) {
        if (!active || reduced || state != FaceState.READY || motion != Motion.NONE || !pageConsumer()) {
            if (idleAtMs != NONE) {
                clock.cancel(idleTask);
                idleAtMs = NONE;
            }
            return;
        }
        if (nextBlinkMs == NONE) nextBlinkMs = now + BLINK_MIN_MS + (long) (rng.nextDouble() * BLINK_SPAN_MS);
        if (nextGlanceMs == NONE) nextGlanceMs = now + GLANCE_MIN_MS + (long) (rng.nextDouble() * GLANCE_SPAN_MS);
        long at = Math.max(Math.min(nextBlinkMs, nextGlanceMs), stateStartMs + (long) (morphDur * 1000));
        if (idleAtMs == at) return;
        clock.cancel(idleTask);
        idleAtMs = at;
        clock.postDelayed(idleTask, Math.max(0, at - now));
    }

    private void onIdle() {
        long now = clock.nowMs();
        idleAtMs = NONE;
        if (!active || reduced || state != FaceState.READY || motion != Motion.NONE) return;
        boolean blinkDue = nextBlinkMs != NONE && now >= nextBlinkMs;
        boolean glanceDue = nextGlanceMs != NONE && now >= nextGlanceMs;
        if (!blinkDue && !glanceDue) {
            armIdle(now);
            return;
        }
        FaceGesture g;
        if (glanceDue && (!blinkDue || nextGlanceMs < nextBlinkMs)) {
            g = FaceGesture.GLANCE;
        } else {
            g = rng.nextInt(8) == 0 ? FaceGesture.DOUBLE_BLINK : FaceGesture.BLINK;
        }
        motion = Motion.GESTURE;
        gesture = g;
        motionStartMs = now;
        motionDur = g.durationSeconds();
        if (observer != null) observer.onGesture(g, now);
        drive(now);
    }

    // ---- Sampling and publishing ----------------------------------------------------------

    private Lane pageLane(int width) {
        long now = clock.nowMs();
        if (width == FaceParams.HERO) {
            if (hero == null) {
                hero = new Lane(width, false);
                snap(hero, now);
                copyPrev(hero);
            }
            return hero;
        }
        if (mini == null) {
            mini = new Lane(FaceParams.MINI, false);
            snap(mini, now);
            copyPrev(mini);
        }
        return mini;
    }

    /** Keeps a morph's source frozen at the current sample when its own clock cannot be replayed. */
    private void freezeSources(boolean freeze) {
        if (hero != null) {
            hero.srcFrozen = freeze;
            if (freeze) hero.src.set(hero.raw);
        }
        if (mini != null) {
            mini.srcFrozen = freeze;
            if (freeze) mini.src.set(mini.raw);
        }
        if (bar != null) {
            bar.srcFrozen = freeze;
            if (freeze) bar.src.set(bar.raw);
        }
    }

    private double attEase(long now) {
        if (attStartMs == NONE) return 1;
        return FaceMorph.ease((now - attStartMs) / SACCADE_MS);
    }

    private float attX(long now) {
        return attX0 + (attX1 - attX0) * (float) attEase(now);
    }

    private float attY(long now) {
        return attY0 + (attY1 - attY0) * (float) attEase(now);
    }

    /** Samples the lane's parameters at {@code now} into {@code lane.raw}. */
    private void sample(Lane lane, long now) {
        long at = capped ? Math.min(now, capMs) : now;
        double tState = (at - stateStartMs) / 1000.;
        int w = lane.width;
        switch (motion) {
            case GESTURE: {
                double t = (at - motionStartMs) / 1000.;
                FaceGesture g = gesture;
                if (w == FaceParams.MINI) {
                    g = g == FaceGesture.GLANCE ? null : FaceGesture.BLINK;
                }
                if (g == null) timeline.stateAt(FaceState.READY, t, 0., w, lane.raw);
                else timeline.gesture(g, t, w, lane.raw);
                return;
            }
            case REACTION:
                if (w == FaceParams.MINI) {
                    timeline.stateAt(FaceState.READY, 0., 0., w, lane.raw);
                } else {
                    timeline.reaction(reactionPeak, (at - motionStartMs) / 1000., motionDur, w, lane.raw);
                }
                return;
            default:
                break;
        }
        if (tState < morphDur) {
            if (!lane.srcFrozen) {
                timeline.stateAt(fromState, (at - fromStartMs) / 1000., fromEpoch, w, lane.src);
            }
            timeline.stateAt(state, tState, epoch, w, lane.dst);
            FaceMorph.morph(lane.src, lane.dst, tState, morphDur, lane.raw);
        } else {
            timeline.stateAt(state, tState, epoch, w, lane.raw);
        }
    }

    private double renderTime(long now) {
        long at = capped ? Math.min(now, capMs) : now;
        double t = (at - stateStartMs) / 1000.;
        if (motion != Motion.NONE) return (at - motionStartMs) / 1000.;
        return isLoop(state) ? t : Math.min(t, morphDur);
    }

    /** Fills lane.ta/tw with the target frame at {@code now}: sample, add the gaze, rasterise. */
    private void renderTarget(Lane lane, long now) {
        sample(lane, now);
        rasterise(lane, now, renderTime(now));
    }

    private void rasterise(Lane lane, long now, double t) {
        FaceParams o = lane.out;
        o.set(lane.raw);
        if (attX0 != 0 || attY0 != 0 || attX1 != 0 || attY1 != 0) {
            o.gazeX += attX(now);
            o.gazeY += attY(now);
            o.followX += attX((long) (now - FOLLOW_LAG_MS));
            o.followY += attY((long) (now - FOLLOW_LAG_MS));
        }
        lane.raster.render(o, t, lane.ta, lane.tw);
    }

    /** Sets the lane's LEDs to the target frame at {@code now} with no persistence. */
    private void snap(Lane lane, long now) {
        renderTarget(lane, now);
        System.arraycopy(lane.ta, 0, lane.a, 0, lane.a.length);
        System.arraycopy(lane.tw, 0, lane.w, 0, lane.w.length);
    }

    /** Sets the lane to the current state's rest frame, ignoring any move in progress. */
    private void canonical(Lane lane, long now) {
        FacePoses.fill(state, lane.width, lane.raw);
        rasterise(lane, now, 0.);
        System.arraycopy(lane.ta, 0, lane.a, 0, lane.a.length);
        System.arraycopy(lane.tw, 0, lane.w, 0, lane.w.length);
    }

    private void snapAll(long now) {
        if (hero != null) snap(hero, now);
        if (mini != null) snap(mini, now);
        if (bar != null) snap(bar, now);
    }

    private void snapPage(long now) {
        if (hero != null) snap(hero, now);
        if (mini != null) snap(mini, now);
    }

    private void copyPrev(Lane lane) {
        System.arraycopy(lane.a, 0, lane.pa, 0, lane.a.length);
        System.arraycopy(lane.w, 0, lane.pw, 0, lane.w.length);
    }

    private boolean changed(Lane lane) {
        float[] a = lane.a, w = lane.w, pa = lane.pa, pw = lane.pw;
        for (int i = 0; i < a.length; i++) {
            if (a[i] != pa[i] || w[i] != pw[i]) return true;
        }
        return false;
    }

    private void updateBarFrame() {
        float[] f = bar.frame;
        for (int i = 0; i < f.length; i++) f[i] = Math.min(1f, bar.a[i] + bar.w[i]);
    }

    private void publish(Lane lane, boolean force) {
        if (!force && !changed(lane)) return;
        copyPrev(lane);
        if (lane.frame != null) updateBarFrame();
        ArrayList<Listener> ls = lane.listeners;
        for (int i = 0; i < ls.size(); i++) ls.get(i).onFrame(lane.a, lane.w);
    }

    private void publishPage(boolean force) {
        if (!active) return;
        if (hero != null) publish(hero, force);
        if (mini != null) publish(mini, force);
    }

    private void publishBar(boolean force) {
        if (bar == null) return;
        if (force || barConsumer()) publish(bar, force);
    }
}
