package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.LayeredStore.Choices;
import com.termux.ai.LayeredStore.Front;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.function.IntConsumer;
import java.util.function.LongSupplier;

/**
 * One make of a Layered photo, kept apart from Android, threads and services so it is tested end to
 * end with fake {@link Ports}: it runs the steps {@link Step}: download, depth, subject, objects, fill, save,
 * in order inside the photo's folder ({@link LayeredStore}), reports each step with its percent and
 * an overall percent that only grows, and ends done, failed (a plain reason) or cancelled.
 *
 * <ul>
 * <li>The front is the subject model's mask. Where the phone is known to run no subject model, the
 * subject run ends for want of memory on both models, or the model found no subject it is sure of
 * (an undecided mask, {@link LayeredMath#isUndecided}), it is the depth map cut at a level instead
 * and the choices say so; with no subject model the set requested from the downloader is the depth
 * model alone.</li>
 * <li>A mask that covers too little is empty: the make still completes, the background is the photo
 * and the choices say {@code empty}.</li>
 * <li>Cancel, from any thread, stops the step in flight through its port and removes the whole
 * folder. A failure leaves the folder, and running the same folder again skips every step whose file
 * is already there; a made Layered photo runs nothing at all.</li>
 * </ul>
 *
 * <p>{@link #run} blocks the calling thread (a worker) and calls the {@link Sink} from it; the
 * ports are called from it too, except {@link Ports#cancel}, which may come from any thread.
 */
final class LayeredMakeJob {
    /** The named steps, with the share of the overall percent each covers. */
    enum Step {
        DOWNLOAD("download", 0, 30),
        DEPTH("depth", 30, 20),
        SUBJECT("subject", 50, 20),
        /** Tap-to-choose's encoder over the photo, so each tap later runs only the decoder. */
        OBJECTS("objects", 70, 12),
        FILL("fill", 82, 13),
        SAVE("save", 95, 5);

        @NonNull final String label;
        final int base;
        final int share;

        Step(@NonNull String label, int base, int share) {
            this.label = label;
            this.base = base;
            this.share = share;
        }
    }

    static final String CODE_BAD_REQUEST = "bad_request";
    static final String CODE_WRITE_FAILED = "write_failed";
    static final String CODE_NO_SUBJECT_MODEL = TaiSubject.CODE_NO_SUBJECT_MODEL;
    static final String CODE_INSUFFICIENT_MEMORY = SubjectMaker.CODE_INSUFFICIENT_MEMORY;

    /** How a port's step ended. */
    static class Result {
        final boolean ok;
        final boolean cancelled;
        @NonNull final String code;
        @NonNull final String message;

        Result(boolean ok, boolean cancelled, @NonNull String code, @NonNull String message) {
            this.ok = ok;
            this.cancelled = cancelled;
            this.code = code;
            this.message = message;
        }

        @NonNull
        static Result ok() {
            return new Result(true, false, "", "");
        }

        @NonNull
        static Result failed(@NonNull String code, @NonNull String message) {
            return new Result(false, false, code, message);
        }

        @NonNull
        static Result cancelled() {
            return new Result(false, true, "cancelled", "Cancelled.");
        }
    }

    /** The subject run's end: {@code model} is the one that made the mask. */
    static final class SubjectResult extends Result {
        @NonNull final String model;

        SubjectResult(boolean ok, boolean cancelled, @NonNull String code, @NonNull String message,
                      @NonNull String model) {
            super(ok, cancelled, code, message);
            this.model = model;
        }
    }

    /** What reading or cutting a mask found: whether it is empty and, for a cut, the level used. */
    static final class MaskResult extends Result {
        final boolean empty;
        final float level;
        /** The subject model's mask was undecided ({@link LayeredMath#isUndecided}): it is no front. */
        final boolean undecided;

        MaskResult(boolean ok, @NonNull String code, @NonNull String message, boolean empty, float level) {
            this(ok, code, message, empty, level, false);
        }

        MaskResult(boolean ok, @NonNull String code, @NonNull String message, boolean empty, float level,
                   boolean undecided) {
            super(ok, false, code, message);
            this.empty = empty;
            this.level = level;
            this.undecided = undecided;
        }
    }

    /** What each step does, one call each, on the job's thread (except {@link #cancel}). */
    interface Ports {
        /** What the phone is known to run for the subject; decides the set and the depth-cut path. */
        @NonNull TaiSubjectChoice.Outcome remembered();

        @NonNull String depthModelId();

        /** Downloads what {@code set} is missing; {@code percent} 0-100. */
        @NonNull Result download(@NonNull TaiLayeredSet set, boolean allowMetered, @NonNull IntConsumer percent);

        /** Makes the depth map of {@code photo} at {@code out}. */
        @NonNull Result depth(@NonNull File photo, @NonNull File out, @NonNull IntConsumer percent);

        /**
         * The subject model's mask of {@code photo} at {@code out}, by the phone's own policy.
         * {@code downloading} hears the percent of a model fetched on the way (the CPU fallback,
         * when the set's model does not open), so that wait shows as a download too.
         */
        @NonNull SubjectResult subject(@NonNull File photo, @NonNull File out, boolean allowMetered,
                                       @NonNull IntConsumer percent, @NonNull IntConsumer downloading);

        /**
         * Hardens the mask file in place ({@link LayeredMath#harden}) and says whether what is left
         * is empty, and whether the mask as the model gave it was undecided.
         */
        @NonNull MaskResult harden(@NonNull File mask);

        /**
         * Cuts the depth map at {@code level} (NaN: the default for that map) into {@code out}, hardened
         * by the same rule as {@link #harden}.
         */
        @NonNull MaskResult cut(@NonNull File depth, float level, @NonNull File out);

        /**
         * Runs the tap-to-choose encoder over {@code photo} and saves its features at {@code out}
         * ({@link SamEmbedding}). Only on a photo whose front is the subject model's.
         */
        @NonNull Result objects(@NonNull File photo, @NonNull File out, @NonNull IntConsumer percent);

        /**
         * The layers of {@code photo} for the front {@code mask} ({@link LayeredLayers#writeIn}):
         * the matte at {@code matteOut} and the background filled behind it at {@code out}; with a
         * null mask (nothing in front) the background is the photo and no matte is written.
         */
        @NonNull Result fill(@NonNull File photo, @Nullable File mask, @NonNull File out, @NonNull File matteOut);

        /** Stops the port's work for {@code step}, if it is in flight. Any thread. */
        void cancel(@NonNull Step step);
    }

    /** How a done make ended up. */
    static final class Summary {
        @NonNull final Choices choices;
        /** Milliseconds per step, by {@link Step#ordinal()}; 0 for a skipped one. */
        @NonNull final long[] stepMs;

        Summary(@NonNull Choices choices, @NonNull long[] stepMs) {
            this.choices = choices;
            this.stepMs = stepMs;
        }
    }

    /** Reports, from the job's thread, in order: steps, then exactly one of done, failed, cancelled. */
    interface Sink {
        void onStep(@NonNull Step step, int stepPercent, int overallPercent);

        void onDone(@NonNull Summary summary);

        void onFailed(@NonNull Step step, @NonNull String code, @NonNull String message);

        void onCancelled();
    }

    private final File dir;
    @Nullable private final File source;
    private final boolean allowMetered;
    private final float level;
    private final Ports ports;
    private final Sink sink;
    private final LongSupplier clock;
    private final Object lock = new Object();
    private boolean cancelled;
    private boolean started;
    private boolean finished;
    @Nullable private Step current;
    private int overall;

    /**
     * @param dir the Layered photo's folder; made when missing
     * @param source the photo to copy into the folder, or null to use the one the folder already holds
     * @param level the depth-cut level 0..1 when the cut is taken, NaN for the default of the depth map
     * @param clock milliseconds, for the steps' times and the choices' creation time
     */
    LayeredMakeJob(@NonNull File dir, @Nullable File source, boolean allowMetered, float level,
                   @NonNull Ports ports, @NonNull Sink sink, @NonNull LongSupplier clock) {
        this.dir = dir;
        this.source = source;
        this.allowMetered = allowMetered;
        this.level = level;
        this.ports = ports;
        this.sink = sink;
        this.clock = clock;
    }

    /** Stops the make: the step in flight is stopped and the folder removed once {@link #run} sees it. Any thread, any time. */
    void cancel() {
        Step step;
        synchronized (lock) {
            if (finished) return;
            cancelled = true;
            step = current;
        }
        if (step != null) ports.cancel(step);
    }

    /** Runs the make to its end; never throws. */
    void run() {
        synchronized (lock) {
            if (started) return;
            started = true;
        }
        try {
            runSteps();
        } catch (RuntimeException e) {
            fail(current == null ? Step.DOWNLOAD : current, "run_failed", null);
        }
    }

    private void runSteps() {
        long[] stepMs = new long[Step.values().length];
        if (isCancelled()) {
            cancelDone();
            return;
        }
        if (!dir.isDirectory() && !dir.mkdirs()) {
            fail(Step.DOWNLOAD, CODE_WRITE_FAILED, null);
            return;
        }
        File photo = LayeredStore.photoIn(dir);
        if (photo == null) {
            if (source == null || !source.isFile()) {
                fail(Step.DOWNLOAD, CODE_BAD_REQUEST, null);
                return;
            }
            photo = new File(dir, LayeredStore.PHOTO_BASE + "." + extensionOf(source));
            try {
                Files.copy(source.toPath(), photo.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                fail(Step.DOWNLOAD, CODE_WRITE_FAILED, null);
                return;
            }
            // The photo's home view goes with it: the folder is framed as the photo was.
            com.termux.app.chrome.FramedPicture.carryFraming(source, new File(dir, LayeredStore.HOME_VIEW_FILE));
        }
        File depthFile = new File(dir, LayeredStore.DEPTH_FILE);
        File subjectFile = new File(dir, LayeredStore.SUBJECT_FILE);
        File backgroundFile = new File(dir, LayeredStore.BACKGROUND_FILE);
        File matteFile = new File(dir, LayeredStore.MATTE_FILE);
        Choices choices = LayeredStore.readChoices(dir);
        // A new make starts with the wallpaper clock on; a re-make keeps the clock it had.
        LayeredStore.Clock keptClock = choices == null ? LayeredStore.Clock.NEW_MAKE : choices.clock;
        boolean keptTilt = choices != null && choices.tilt;
        // A new make leaves the lock screen alone until the user turns the option on.
        boolean keptLock = choices != null && choices.lock;
        if (choices != null && !choices.hard) {
            // Made before the mask was hardened: its soft mask draws half-transparent. Re-make the
            // front and the background from the saved photo; the depth map is kept.
            choices = null;
            //noinspection ResultOfMethodCallIgnored
            subjectFile.delete();
            //noinspection ResultOfMethodCallIgnored
            backgroundFile.delete();
            //noinspection ResultOfMethodCallIgnored
            matteFile.delete();
        }
        if (choices != null && !choices.made && choices.edges < LayeredLayers.EDGES) {
            // A make left unfinished before the matte: its background was filled the old way.
            //noinspection ResultOfMethodCallIgnored
            backgroundFile.delete();
        }
        if (choices != null && choices.made && LayeredStore.isMade(dir)) {
            // A made Layered photo opens from its files: no port is touched.
            finishDone(new Summary(choices, stepMs));
            return;
        }
        boolean haveDepth = depthFile.isFile() && depthFile.length() > 0L;
        boolean haveSubject = choices != null && subjectFile.isFile() && subjectFile.length() > 0L;

        if (!haveDepth || !haveSubject) {
            Step step = Step.DOWNLOAD;
            long t = begin(step);
            TaiLayeredSet set = TaiLayeredSet.of(ports.depthModelId(), ports.remembered());
            Result r = ports.download(set, allowMetered, pct -> report(step, pct));
            if (!settle(step, r, stepMs, t)) return;
        }
        if (!haveDepth) {
            Step step = Step.DEPTH;
            long t = begin(step);
            Result r = ports.depth(photo, depthFile, pct -> report(step, pct));
            if (!r.ok) {
                //noinspection ResultOfMethodCallIgnored
                depthFile.delete();
            }
            if (!settle(step, r, stepMs, t)) return;
        }
        if (!haveSubject) {
            Step step = Step.SUBJECT;
            long t = begin(step);
            // A new automatic mask: one kept from earlier taps would no longer match it.
            //noinspection ResultOfMethodCallIgnored
            new File(dir, LayeredStore.SUBJECT_AUTO_FILE).delete();
            Choices found = findFront(step, photo, depthFile, subjectFile);
            if (found == null) return;
            choices = found.withClock(keptClock).withTilt(keptTilt).withLock(keptLock);
            try {
                LayeredStore.writeChoices(dir, choices);
            } catch (IOException e) {
                fail(step, CODE_WRITE_FAILED, null);
                return;
            }
            stepMs[step.ordinal()] = clock.getAsLong() - t;
            if (isCancelled()) {
                cancelDone();
                return;
            }
            report(step, 100);
        }
        File featuresFile = new File(dir, SamEmbedding.FILE);
        // Taps work over a depth cut too, where the tap models are on the phone: they are when the
        // subject model ran and was undecided.
        if ((choices.front == Front.SUBJECT || undecidedSubject)
            && !(featuresFile.isFile() && featuresFile.length() > 0L)) {
            // Not needed for the wallpaper: a failure leaves the tap tool to run it on its first tap.
            Step step = Step.OBJECTS;
            long t = begin(step);
            Result r = ports.objects(photo, featuresFile, pct -> report(step, pct));
            if (r.cancelled || isCancelled()) {
                cancelDone();
                return;
            }
            if (!r.ok) {
                //noinspection ResultOfMethodCallIgnored
                featuresFile.delete();
            }
            stepMs[step.ordinal()] = clock.getAsLong() - t;
            report(step, 100);
        }
        if (!(backgroundFile.isFile() && backgroundFile.length() > 0L)
            || (!choices.empty && !(matteFile.isFile() && matteFile.length() > 0L))) {
            Step step = Step.FILL;
            long t = begin(step);
            Result r = ports.fill(photo, choices.empty ? null : subjectFile, backgroundFile, matteFile);
            if (!r.ok) {
                //noinspection ResultOfMethodCallIgnored
                backgroundFile.delete();
                //noinspection ResultOfMethodCallIgnored
                matteFile.delete();
            }
            if (!settle(step, r, stepMs, t)) return;
        }
        Step save = Step.SAVE;
        long t = begin(save);
        Choices made = choices.madeNow().withEdges(LayeredLayers.EDGES);
        try {
            LayeredStore.writeChoices(dir, made);
        } catch (IOException e) {
            fail(save, CODE_WRITE_FAILED, null);
            return;
        }
        if (!LayeredStore.isMade(dir)) {
            fail(save, CODE_WRITE_FAILED, null);
            return;
        }
        stepMs[save.ordinal()] = clock.getAsLong() - t;
        if (isCancelled()) {
            cancelDone();
            return;
        }
        report(save, 100);
        finishDone(new Summary(made, stepMs));
    }

    /** This run's subject model gave an undecided mask: the front is a depth cut, and taps still work. */
    private boolean undecidedSubject;

    /**
     * The subject step: the model's mask, or the depth cut where there is no model or the model
     * was undecided. Returns the choices, or null after ending the make (failed or cancelled).
     */
    @Nullable
    private Choices findFront(@NonNull Step step, @NonNull File photo, @NonNull File depthFile,
                              @NonNull File subjectFile) {
        long created = clock.getAsLong();
        boolean modelKnownMissing = ports.remembered() == TaiSubjectChoice.Outcome.NONE;
        if (!modelKnownMissing) {
            // A fallback model fetched here reports as the download step; the overall percent holds.
            SubjectResult s = ports.subject(photo, subjectFile, allowMetered, pct -> report(step, pct),
                pct -> report(Step.DOWNLOAD, pct));
            if (s.cancelled || isCancelled()) {
                cancelDone();
                return null;
            }
            if (s.ok) {
                MaskResult m = ports.harden(subjectFile);
                if (!m.ok) {
                    fail(step, m.code, m.message);
                    return null;
                }
                if (!m.undecided) {
                    return new Choices(Front.SUBJECT, s.model, Float.NaN, m.empty, false, created, true);
                }
                // The model found no subject it is sure of: its mask is a patchwork, so the depth
                // map is cut instead, and the slider says how much stays in front.
                undecidedSubject = true;
                //noinspection ResultOfMethodCallIgnored
                subjectFile.delete();
            } else {
                //noinspection ResultOfMethodCallIgnored
                subjectFile.delete();
                if (!CODE_NO_SUBJECT_MODEL.equals(s.code) && !CODE_INSUFFICIENT_MEMORY.equals(s.code)) {
                    fail(step, s.code, s.message);
                    return null;
                }
            }
        }
        MaskResult cut = ports.cut(depthFile, level, subjectFile);
        if (isCancelled()) {
            cancelDone();
            return null;
        }
        if (!cut.ok) {
            //noinspection ResultOfMethodCallIgnored
            subjectFile.delete();
            fail(step, cut.code, cut.message);
            return null;
        }
        return new Choices(Front.DEPTH, "", cut.level, cut.empty, false, created, true);
    }

    /** Ends the make when a port's step did not succeed or the user cancelled; true to go on. */
    private boolean settle(@NonNull Step step, @NonNull Result r, @NonNull long[] stepMs, long startedAt) {
        if (r.cancelled || isCancelled()) {
            cancelDone();
            return false;
        }
        if (!r.ok) {
            fail(step, r.code, r.message);
            return false;
        }
        stepMs[step.ordinal()] = clock.getAsLong() - startedAt;
        report(step, 100);
        return true;
    }

    private long begin(@NonNull Step step) {
        synchronized (lock) {
            current = step;
        }
        report(step, 0);
        return clock.getAsLong();
    }

    private void report(@NonNull Step step, int percent) {
        int clamped = Math.max(0, Math.min(100, percent));
        int total;
        synchronized (lock) {
            if (finished || cancelled) return;
            total = Math.max(overall, step.base + step.share * clamped / 100);
            overall = total;
        }
        sink.onStep(step, clamped, total);
    }

    private boolean isCancelled() {
        synchronized (lock) {
            return cancelled;
        }
    }

    private void fail(@NonNull Step step, @NonNull String code, @Nullable String message) {
        if (!end()) return;
        sink.onFailed(step, code, plainMessage(code, message));
    }

    private void cancelDone() {
        if (!end()) return;
        LayeredStore.deleteDir(dir);
        sink.onCancelled();
    }

    private void finishDone(@NonNull Summary summary) {
        if (!end()) return;
        sink.onDone(summary);
    }

    /** Marks the make over; false when it already was. */
    private boolean end() {
        synchronized (lock) {
            if (finished) return false;
            finished = true;
            return true;
        }
    }

    @NonNull
    private static String extensionOf(@NonNull File file) {
        String name = file.getName();
        int dot = name.lastIndexOf('.');
        String ext = dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
        if (ext.isEmpty() || ext.length() > 5) return "img";
        for (int i = 0; i < ext.length(); i++) {
            if (!Character.isLetterOrDigit(ext.charAt(i)) || ext.charAt(i) > 'z') return "img";
        }
        return ext;
    }

    /** The reason as the user reads it: ours for a code we know, else the port's text, else a general one. */
    @NonNull
    static String plainMessage(@NonNull String code, @Nullable String portMessage) {
        switch (code) {
            case "download_failed":
            case "download_start_failed":
                return "The models could not be downloaded. Check the connection and try again.";
            case "hash_mismatch":
                return "A downloaded model was damaged. Try again.";
            case "no_space":
                return "There is not enough free storage for the models.";
            case "download_paused":
                return "The download paused because the phone is not on an unmetered network. Try again on Wi-Fi.";
            case "download_busy":
                return "The models are already being downloaded.";
            case "depth_busy":
                return "Another depth or subject image is being made. Try again in a moment.";
            case "runtime_busy":
                return "A chat or image model is answering. Try again after it.";
            case "runtime_unavailable":
                return "The local AI could not be reached. Try again.";
            case "insufficient_memory":
            case "out_of_memory":
                return "There is not enough free memory to make this photo. Close some apps and try again.";
            case "photo_unreadable":
                return "The photo could not be read.";
            case "depth_model_missing":
            case "model_unusable":
                return "A model needed for this photo is missing or cannot be used.";
            case CODE_BAD_REQUEST:
                return "There is no photo to make a Layered photo from.";
            case CODE_WRITE_FAILED:
                return "The Layered photo could not be saved. Check the free storage.";
            default:
                return portMessage == null || portMessage.trim().isEmpty()
                    ? "The Layered photo could not be made. Try again." : portMessage.trim();
        }
    }
}
