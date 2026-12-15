package com.termux.ai;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;


import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.function.LongSupplier;

/**
 * Owns the one make of a Layered photo that can run, in the launcher's main process (the home
 * screen outlives any screen); the models run where they always do, in the AI runtime process,
 * through {@link TaiDepth}, {@link TaiSubject} and {@link TaiLayeredPhoto}. The picker and the
 * local API ask for the same things:
 *
 * <ul>
 * <li>{@link #start}: one make at a time, a second is refused as {@code make_busy}. A new make
 * gets a new id and folder; a retry names the failed make's id and skips what its folder holds.</li>
 * <li>{@link #addListener}: callbacks arrive on the main thread, and a newly attached listener is
 * handed the current {@link State} at once, so a screen can close, reopen and see where the make
 * is without cancelling it. {@link #removeListener} on the way out: the maker holds an attached
 * listener (and so whatever it captures) until then, and nothing else of a screen.</li>
 * <li>{@link #cancel}: stops the make and removes its folder.</li>
 * </ul>
 *
 * <p>The depth and subject steps block a worker thread of this process while the runtime works; the
 * fill and save steps run on that same worker, never the main thread, and their arrays are
 * released when each returns.
 */
public final class LayeredMaker {
    static final String CODE_BUSY = "make_busy";

    /** Where the make is. After the end it stays {@code DONE}, {@code FAILED} or {@code CANCELLED} until the next one starts. */
    public enum Phase { IDLE, RUNNING, DONE, FAILED, CANCELLED }

    /** Everything a screen or the shell shows about the make; immutable. */
    public static final class State {
        @NonNull public final Phase phase;
        @NonNull public final String id;
        @NonNull public final String folder;
        /** The step in flight ({@code download}, {@code depth}, {@code subject}, {@code fill}, {@code save}), or the failed one; empty before the first. */
        @NonNull public final String step;
        public final int stepPercent;
        /** 0-100 of the whole make; only grows within a make. */
        public final int percent;
        /** The plain reason code when {@code FAILED}, else empty. */
        @NonNull public final String code;
        @NonNull public final String message;
        /** {@code subject}, {@code depth}, or {@code none} when no usable front was found; empty until the make is done. */
        @NonNull public final String front;
        /** The subject model that made the front ({@code ormbg}, {@code u2net}); empty otherwise. */
        @NonNull public final String model;
        public final boolean empty;
        /** The depth-cut level used, NaN when the front was not a depth cut. */
        public final float level;
        /** Milliseconds per step in step order, or null until the make is done. */
        @Nullable public final long[] stepMs;

        State(@NonNull Phase phase, @NonNull String id, @NonNull String folder, @NonNull String step,
              int stepPercent, int percent, @NonNull String code, @NonNull String message, @NonNull String front,
              @NonNull String model, boolean empty, float level, @Nullable long[] stepMs) {
            this.phase = phase;
            this.id = id;
            this.folder = folder;
            this.step = step;
            this.stepPercent = stepPercent;
            this.percent = percent;
            this.code = code;
            this.message = message;
            this.front = front;
            this.model = model;
            this.empty = empty;
            this.level = level;
            this.stepMs = stepMs;
        }

        @NonNull
        static State idle() {
            return new State(Phase.IDLE, "", "", "", 0, 0, "", "", "", "", false, Float.NaN, null);
        }

        /**
         * The state as the local API answers: {@code ok}, {@code cancelled}, {@code running}, {@code
         * code}, {@code message}, {@code id}, {@code folder}, {@code step}, {@code percent},
         * {@code front} ({@code subject|depth|none}), {@code model}, {@code empty}, {@code level}
         * (a depth cut only) and {@code ms}: the time of each step.
         */
        @NonNull
        public JSONObject toJson() {
            JSONObject json = new JSONObject();
            try {
                json.put("ok", phase == Phase.DONE).put("cancelled", phase == Phase.CANCELLED)
                    .put("running", phase == Phase.RUNNING).put("code", code).put("message", message)
                    .put("id", id).put("folder", folder).put("step", step).put("percent", percent)
                    .put("front", front).put("model", model).put("empty", empty);
                if (!Float.isNaN(level)) json.put("level", (double) level);
                if (stepMs != null) {
                    JSONObject ms = new JSONObject();
                    LayeredMakeJob.Step[] steps = LayeredMakeJob.Step.values();
                    for (int i = 0; i < steps.length && i < stepMs.length; i++) ms.put(steps[i].label, stepMs[i]);
                    json.put("ms", ms);
                }
            } catch (JSONException ignored) {
            }
            return json;
        }

        boolean ended() {
            return phase == Phase.DONE || phase == Phase.FAILED || phase == Phase.CANCELLED;
        }
    }

    /** Called on the main thread with the state when it changes, and once at attach. */
    public interface Listener {
        void onState(@NonNull State state);
    }

    /** What {@link #start} answers: the new make's id, or why it was refused. */
    public static final class Started {
        public final boolean accepted;
        @NonNull public final String id;
        @NonNull public final String code;
        @NonNull public final String message;

        Started(boolean accepted, @NonNull String id, @NonNull String code, @NonNull String message) {
            this.accepted = accepted;
            this.id = id;
            this.code = code;
            this.message = message;
        }
    }

    /** Makes the ports of one make; the real ones talk to the AI runtime. */
    interface PortsFactory {
        @NonNull LayeredMakeJob.Ports create(@NonNull File dir);
    }

    private static final Object INSTANCE_LOCK = new Object();
    @Nullable private static LayeredMaker instance;

    private final File root;
    private final PortsFactory portsFactory;
    private final Executor worker;
    private final Executor poster;
    private final LongSupplier clock;
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Object lock = new Object();
    @Nullable private LayeredMakeJob job;
    @NonNull private volatile State state = State.idle();

    /** How a failed make is told: the sentence the screens show, and the logs. */
    interface Reporter {
        @NonNull String sentence(@NonNull MakeFailure failure);

        void failed(@NonNull String step, @NonNull MakeFailure failure, @NonNull String detail);
    }

    /** Tests' reporter: the cause as the sentence, no logs. */
    private static final Reporter QUIET = new Reporter() {
        @NonNull @Override public String sentence(@NonNull MakeFailure failure) {
            return failure.cause.name();
        }

        @Override public void failed(@NonNull String step, @NonNull MakeFailure failure, @NonNull String detail) { }
    };

    private final Reporter reporter;

    LayeredMaker(@NonNull File root, @NonNull PortsFactory portsFactory, @NonNull Executor worker,
                 @NonNull Executor poster, @NonNull LongSupplier clock) {
        this(root, portsFactory, worker, poster, clock, QUIET);
    }

    LayeredMaker(@NonNull File root, @NonNull PortsFactory portsFactory, @NonNull Executor worker,
                 @NonNull Executor poster, @NonNull LongSupplier clock, @NonNull Reporter reporter) {
        this.reporter = reporter;
        this.root = root;
        this.portsFactory = portsFactory;
        this.worker = worker;
        this.poster = poster;
        this.clock = clock;
    }

    /** The launcher's maker. */
    @NonNull
    public static LayeredMaker get(@NonNull Context context) {
        synchronized (INSTANCE_LOCK) {
            if (instance == null) {
                Context app = context.getApplicationContext() == null ? context : context.getApplicationContext();
                Handler main = new Handler(Looper.getMainLooper());
                instance = new LayeredMaker(LayeredStore.root(app), dir -> new LayeredMakePorts(app),
                    runnable -> {
                        Thread thread = new Thread(runnable, "layered-make");
                        thread.setPriority(Thread.NORM_PRIORITY - 1);
                        thread.start();
                    }, main::post, System::currentTimeMillis, new Reporter() {
                        @NonNull @Override public String sentence(@NonNull MakeFailure failure) {
                            return app.getString(failure.text());
                        }

                        @Override public void failed(@NonNull String step, @NonNull MakeFailure failure,
                                                     @NonNull String detail) {
                            failure.log(app, step, detail);
                        }
                    });
            }
            return instance;
        }
    }

    @NonNull
    public State state() {
        return state;
    }

    /** True while a make is running. */
    public boolean isRunning() {
        return state.phase == Phase.RUNNING;
    }

    /** True while the make of {@code id} is running: its folder is not to be removed. */
    public boolean isMaking(@NonNull String id) {
        State s = state;
        return s.phase == Phase.RUNNING && s.id.equals(id);
    }

    /** Attaches {@code listener} and hands it the current state at once (nothing when no make has run). */
    public void addListener(@NonNull Listener listener) {
        listeners.addIfAbsent(listener);
        State now = state;
        if (now.phase != Phase.IDLE) poster.execute(() -> listener.onState(now));
    }

    /** Detaches {@code listener}; the make goes on. */
    public void removeListener(@NonNull Listener listener) {
        listeners.remove(listener);
    }

    /**
     * Starts a make. A new one takes {@code photo} (copied into the new folder) together with its
     * home view, the framing record beside it ({@code WallCanvasRecord.fileFor(photo)}), which
     * the folder keeps as {@link LayeredStore#HOME_VIEW_FILE}; and a new id; with
     * {@code retryId} (the id of a failed make) it resumes that folder from the files it holds and
     * {@code photo} may be null. {@code level} is the depth-cut level 0..1 where the cut is taken,
     * NaN for the default. Never blocks; the progress comes through the listeners.
     */
    @NonNull
    public Started start(@Nullable File photo, @Nullable String retryId, float level, boolean allowMetered) {
        String id;
        File dir;
        File source = null;
        if (retryId != null) {
            try {
                dir = LayeredStore.dirIn(root, retryId);
            } catch (IllegalArgumentException e) {
                return new Started(false, "", LayeredMakeJob.CODE_BAD_REQUEST, "That Layered photo id is not valid.");
            }
            if (!dir.isDirectory()) {
                return new Started(false, "", LayeredMakeJob.CODE_BAD_REQUEST, "There is no Layered photo to retry.");
            }
            id = retryId;
        } else {
            if (photo == null || !photo.isFile()) {
                return new Started(false, "", LayeredMakeJob.CODE_BAD_REQUEST,
                    reporter.sentence(MakeFailure.of(LayeredMakeJob.CODE_BAD_REQUEST)));
            }
            id = LayeredStore.newId();
            dir = LayeredStore.dirIn(root, id);
            source = photo;
        }
        LayeredMakeJob made;
        synchronized (lock) {
            if (state.phase == Phase.RUNNING) {
                return new Started(false, "", CODE_BUSY, "A Layered photo is already being made.");
            }
            if (retryId == null) LayeredStore.deleteUnfinishedIn(root, null);
            made = new LayeredMakeJob(dir, source, allowMetered, level, portsFactory.create(dir),
                new JobSink(id, dir), clock);
            job = made;
            publish(new State(Phase.RUNNING, id, dir.getPath(), "", 0, 0, "", "", "", "", false, Float.NaN, null));
        }
        worker.execute(made::run);
        return new Started(true, id, "", "");
    }

    /** Stops the make in flight and removes its folder; false when none is running. Any thread. */
    public boolean cancel() {
        LayeredMakeJob running;
        synchronized (lock) {
            if (state.phase != Phase.RUNNING) return false;
            running = job;
        }
        if (running != null) running.cancel();
        return true;
    }

    private void publish(@NonNull State next) {
        state = next;
        for (Listener listener : listeners) poster.execute(() -> listener.onState(next));
    }

    /** The job's reports turned into states. */
    private final class JobSink implements LayeredMakeJob.Sink {
        private final String id;
        private final String folder;

        JobSink(@NonNull String id, @NonNull File dir) {
            this.id = id;
            this.folder = dir.getPath();
        }

        @Override
        public void onStep(@NonNull LayeredMakeJob.Step step, int stepPercent, int overallPercent) {
            publish(new State(Phase.RUNNING, id, folder, step.label, stepPercent, overallPercent, "", "", "", "",
                false, Float.NaN, null));
        }

        @Override
        public void onDone(@NonNull LayeredMakeJob.Summary summary) {
            LayeredStore.Choices c = summary.choices;
            String front = c.empty ? LayeredStore.Front.NONE.stored : c.front.stored;
            publish(new State(Phase.DONE, id, folder, LayeredMakeJob.Step.SAVE.label, 100, 100, "", "", front,
                c.model, c.empty, c.level, summary.stepMs));
        }

        @Override
        public void onFailed(@NonNull LayeredMakeJob.Step step, @NonNull String code, @NonNull String detail) {
            State was = state;
            MakeFailure failure = MakeFailure.of(code);
            reporter.failed(step.label, failure, detail);
            publish(new State(Phase.FAILED, id, folder, step.label, was.stepPercent, was.percent, code,
                reporter.sentence(failure), "",
                "", false, Float.NaN, null));
        }

        @Override
        public void onCancelled() {
            publish(new State(Phase.CANCELLED, id, folder, "", 0, 0, "cancelled", "Cancelled.", "", "", false,
                Float.NaN, null));
        }
    }
}
