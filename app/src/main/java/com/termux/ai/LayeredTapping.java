package com.termux.ai;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntConsumer;

/**
 * Tap-to-choose as the making screen uses it, all blocking and off the main thread:
 * <ul>
 * <li>{@link #encode}: the encoder over the photo once, its features saved as
 * {@link SamEmbedding#FILE} in the photo's folder (the make's objects step, and a photo made
 * before that step existed on its first tap);</li>
 * <li>{@link #tap}: the decoder for one point in the runtime process, the object saved as
 * {@link LayeredTaps#fileName};</li>
 * <li>{@link #commit}: on Apply, the front made again from the automatic mask and the taps, the
 * background filled behind it, the taps saved in the choices. No model runs.</li>
 * </ul>
 */
public final class LayeredTapping {
    /** The photo has no tap tool: it is not made, or its make found no objects to tap. */
    public static final String CODE_NOT_TAPPABLE = "not_tappable";

    private LayeredTapping() {}

    /** Hears that the encoder has to run first (a photo made before the objects step). */
    public interface Listener {
        void onFindingObjects();
    }

    /** How a tap ended: ok with its object's file, or a code {@code LayeredMaking} turns into a plain reason. */
    public static final class Outcome {
        public final boolean ok;
        @NonNull public final String code;
        @Nullable public final File object;
        /** The tap's own result (timings, scores, coverage), or null when no tap ran. */
        @Nullable public final SubjectMaker.Result result;
        /** The encoder's result when it ran first for this tap, else null. */
        @Nullable public final SubjectMaker.Result encoded;

        Outcome(boolean ok, @NonNull String code, @Nullable File object) {
            this(ok, code, object, null, null);
        }

        Outcome(boolean ok, @NonNull String code, @Nullable File object, @Nullable SubjectMaker.Result result,
                @Nullable SubjectMaker.Result encoded) {
            this.ok = ok;
            this.code = code;
            this.object = object;
            this.result = result;
            this.encoded = encoded;
        }
    }

    /** The photo's saved features. */
    @NonNull
    public static File featuresIn(@NonNull File dir) {
        return new File(dir, SamEmbedding.FILE);
    }

    /**
     * Runs the encoder over {@code photo} and saves its features at {@code out}, on the CPU:
     * features made on pong's GPU gave the decoder nothing to find at any point, while the same
     * photo's CPU features matched a desktop run, so the GPU is not used for them.
     */
    @WorkerThread
    @NonNull
    static SubjectMaker.Result encode(@NonNull Context app, @NonNull File photo, @NonNull File out,
                                      boolean allowMetered, @NonNull IntConsumer percent) {
        return encode(app, photo, out, SubjectMaker.ACCELERATOR_CPU, allowMetered, percent);
    }

    /** As above on {@code accelerator}; a GPU run that cannot open or run the encoder retries on the CPU. */
    @WorkerThread
    @NonNull
    static SubjectMaker.Result encode(@NonNull Context app, @NonNull File photo, @NonNull File out,
                                      @NonNull String accelerator, boolean allowMetered, @NonNull IntConsumer percent) {
        TaiSubject.Listener listener = new TaiSubject.Listener() {
            @Override
            public void onDownloading(int p) {
            }

            @Override
            public void onMaking(@NonNull String stage, int p) {
                percent.accept(p);
            }
        };
        String model = TaiModelCatalog.SAM2_TINY_ENCODER_ID;
        boolean gpu = SubjectMaker.ACCELERATOR_GPU.equals(accelerator);
        SubjectMaker.Result r = TaiSubject.run(app, photo, out, model,
            gpu ? SubjectMaker.ACCELERATOR_GPU : SubjectMaker.ACCELERATOR_CPU, "", allowMetered, listener);
        if (gpu && !r.ok && !r.cancelled && (SubjectMaker.CODE_GPU_UNAVAILABLE.equals(r.code)
            || SubjectMaker.CODE_RUN_FAILED.equals(r.code))) {
            r = TaiSubject.run(app, photo, out, model, SubjectMaker.ACCELERATOR_CPU, "", allowMetered, listener);
        }
        return r;
    }

    /**
     * The object at {@code (x, y)} (0..1 across the photo) of the made Layered photo {@code id},
     * saved as tap {@code tapId}'s file. Runs the encoder first when the photo has no features yet.
     */
    @WorkerThread
    @NonNull
    public static Outcome tap(@NonNull Context context, @NonNull String id, int tapId, float x, float y,
                              @NonNull Listener listener) {
        Context app = context.getApplicationContext() == null ? context : context.getApplicationContext();
        File dir;
        try {
            dir = LayeredStore.dir(app, id);
        } catch (IllegalArgumentException e) {
            return new Outcome(false, CODE_NOT_TAPPABLE, null);
        }
        return tapTo(app, id, x, y, new File(dir, LayeredTaps.fileName(tapId)), null, listener);
    }

    /**
     * The object at {@code (x, y)} (0..1 across the photo) of the made Layered photo {@code id},
     * written to {@code object}. Runs the encoder first when the photo has no features yet, or
     * always on {@code remakeOn} ({@code cpu} or {@code gpu}) when that is given (for measuring:
     * the features made on one accelerator against the other).
     */
    @WorkerThread
    @NonNull
    public static Outcome tapTo(@NonNull Context context, @NonNull String id, float x, float y, @NonNull File object,
                                @Nullable String remakeOn, @NonNull Listener listener) {
        Context app = context.getApplicationContext() == null ? context : context.getApplicationContext();
        File dir;
        try {
            dir = LayeredStore.dir(app, id);
        } catch (IllegalArgumentException e) {
            return new Outcome(false, CODE_NOT_TAPPABLE, null);
        }
        LayeredStore.Choices choices = LayeredStore.readChoices(dir);
        File photo = LayeredStore.photoIn(dir);
        // Any made photo takes taps: over the subject found, or over a depth cut.
        if (choices == null || photo == null) {
            return new Outcome(false, CODE_NOT_TAPPABLE, null);
        }
        File features = featuresIn(dir);
        SubjectMaker.Result encoded = null;
        if (remakeOn != null || !SamEmbedding.isCurrent(features)) {
            listener.onFindingObjects();
            encoded = remakeOn == null ? encode(app, photo, features, false, p -> { })
                : encode(app, photo, features, remakeOn, false, p -> { });
            if (!encoded.ok) {
                //noinspection ResultOfMethodCallIgnored
                features.delete();
                return new Outcome(false, encoded.code, null, null, encoded);
            }
        }
        SubjectMaker.Result r = TaiManager.getInstance(app).subject().tap(features.getPath(), x, y, object.getPath());
        if (!r.ok) {
            //noinspection ResultOfMethodCallIgnored
            object.delete();
            if (SubjectTapper.CODE_NO_FEATURES.equals(r.code)) {
                // Damaged features: the next tap makes them again.
                //noinspection ResultOfMethodCallIgnored
                features.delete();
            }
            return new Outcome(false, r.code, null, r, encoded);
        }
        return new Outcome(true, SubjectMaker.CODE_OK, object, r, encoded);
    }

    /**
     * The making screen is done tapping: the decoder and the photo's features kept warm in the
     * runtime process are let go. Blocking (a request to the runtime); off the main thread.
     */
    @WorkerThread
    public static void endTaps(@NonNull Context context) {
        try {
            TaiManager.getInstance(context.getApplicationContext() == null ? context
                : context.getApplicationContext()).subject().endTaps();
        } catch (org.json.JSONException | RuntimeException ignored) {
            // The runtime is gone: nothing of the taps stays.
        }
    }

    /** Stops the encoder or the tap in flight, if any. Blocking (a request to the runtime); off the main thread. */
    @WorkerThread
    public static void cancel(@NonNull Context context) {
        TaiSubject.cancel();
        try {
            TaiManager.getInstance(context.getApplicationContext() == null ? context
                : context.getApplicationContext()).subject().cancel();
        } catch (org.json.JSONException | RuntimeException ignored) {
            // Nothing to stop, or the runtime is gone: either way nothing of the tap stays.
        }
    }

    /**
     * The share of the photo (percent) in front now and with {@code object} added or taken out as
     * one tap: what {@code tai layered tap} reports. Null when a mask cannot be read.
     */
    @Nullable
    public static double[] frontWith(@NonNull Context context, @NonNull String id, @NonNull File object, float x,
                                     float y, boolean add) {
        try {
            File dir = LayeredStore.dir(context.getApplicationContext() == null ? context
                : context.getApplicationContext(), id);
            LayeredImages.Gray front = LayeredImages.decodeGray(new File(dir, LayeredStore.SUBJECT_FILE));
            LayeredImages.Gray obj = LayeredImages.decodeGray(object);
            byte[] fitted = LayeredTaps.fit(obj.pixels, obj.width, obj.height, front.width, front.height);
            List<LayeredTaps.Tap> taps = new ArrayList<>();
            taps.add(new LayeredTaps.Tap(1, x, y, add));
            List<byte[]> objects = new ArrayList<>();
            objects.add(fitted);
            byte[] after = LayeredTaps.combine(front.pixels, front.width, front.height, taps, objects);
            return new double[] {percentInFront(front.pixels), percentInFront(after)};
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static double percentInFront(@NonNull byte[] mask) {
        int n = 0;
        for (byte b : mask) if ((b & 0xFF) >= LayeredTaps.FRONT) n++;
        return mask.length == 0 ? 0.0 : Math.round(n * 1000.0 / mask.length) / 10.0;
    }

    // ---- Apply --------------------------------------------------------------------------------

    /** The files a commit reads and writes; the real one decodes PNGs, a test's holds planes. */
    interface Io {
        @NonNull LayeredImages.Gray readGray(@NonNull File file) throws IOException;

        void writeGray(@NonNull File file, @NonNull byte[] pixels, int w, int h) throws IOException;

        /**
         * The layers of {@code photo} for {@code mask} ({@link LayeredLayers#writeIn}): the
         * background at {@code out} and the matte at {@code matteOut} (null mask: the photo as it
         * is, no matte).
         */
        boolean fill(@NonNull File photo, @Nullable File mask, @NonNull File out, @NonNull File matteOut);
    }

    /**
     * Saves {@code taps} into the made Layered photo {@code id}, over the base it has (the subject
     * found, or its depth cut): {@link #commit(Context, String, float, List)} at the saved base.
     */
    @WorkerThread
    public static boolean commit(@NonNull Context context, @NonNull String id, @NonNull List<LayeredTaps.Tap> taps) {
        return commit(context, id, KEEP_BASE, taps);
    }

    /** {@link #commit(Context, String, float, List)}'s level for "the base the photo has now". */
    public static final float KEEP_BASE = Float.NEGATIVE_INFINITY;

    /** True when {@code dir} holds the objects found in its photo, so a tap runs without the encoder. */
    public static boolean hasFeatures(@NonNull File dir) {
        return SamEmbedding.isCurrent(featuresIn(dir));
    }

    /**
     * Saves what is in front of the made Layered photo {@code id}: its front made again from the
     * base and the taps' objects, its background filled behind that front, its choices. The base
     * is the subject a model found ({@code level} NaN) or the stored depth map cut at {@code level}
     * (0..1); the found subject is kept beside a front that no longer is it, so it can come back.
     * Blocking; never on the main thread.
     *
     * @param taps the taps over the base; null keeps the saved ones
     * @return false when it is not a made Layered photo, is being made, has no found subject to go
     *         back to, or a file could not be written
     */
    @WorkerThread
    public static boolean commit(@NonNull Context context, @NonNull String id, float level,
                                 @Nullable List<LayeredTaps.Tap> taps) {
        Context app = context.getApplicationContext() == null ? context : context.getApplicationContext();
        if (LayeredMaker.get(app).isMaking(id)) return false;
        File dir;
        try {
            dir = LayeredStore.dir(app, id);
        } catch (IllegalArgumentException e) {
            return false;
        }
        LayeredMakePorts ports = new LayeredMakePorts(app);
        return commitIn(dir, level, taps, new Io() {
            @NonNull
            @Override
            public LayeredImages.Gray readGray(@NonNull File file) throws IOException {
                return LayeredImages.decodeGray(file);
            }

            @Override
            public void writeGray(@NonNull File file, @NonNull byte[] pixels, int w, int h) throws IOException {
                LayeredImages.writeGray(file, pixels, w, h);
            }

            @Override
            public boolean fill(@NonNull File photo, @Nullable File mask, @NonNull File out,
                                @NonNull File matteOut) {
                return ports.fill(photo, mask, out, matteOut).ok;
            }
        });
    }

    /** {@link #commit(Context, String, List)} on plain files. */
    static boolean commitIn(@NonNull File dir, @NonNull List<LayeredTaps.Tap> taps, @NonNull Io io) {
        return commitIn(dir, KEEP_BASE, taps, io);
    }

    /** {@link #commit(Context, String, float, List)} on plain files. */
    static boolean commitIn(@NonNull File dir, float asked, @Nullable List<LayeredTaps.Tap> askedTaps,
                            @NonNull Io io) {
        synchronized (LayeredLayers.LOCK) {
            return commitLocked(dir, asked, askedTaps, io);
        }
    }

    private static boolean commitLocked(@NonNull File dir, float asked, @Nullable List<LayeredTaps.Tap> askedTaps,
                                        @NonNull Io io) {
        LayeredStore.Choices choices = LayeredStore.readChoices(dir);
        File photo = LayeredStore.photoIn(dir);
        if (choices == null || photo == null || !LayeredStore.isMade(dir)) return false;
        List<LayeredTaps.Tap> taps = askedTaps == null ? choices.taps : askedTaps;
        boolean wasCut = choices.front == LayeredStore.Front.DEPTH;
        float level = asked == KEEP_BASE ? (wasCut ? choices.level : Float.NaN) : asked;
        if (asked == KEEP_BASE && wasCut && Float.isNaN(level)) {
            // An older depth cut saved no level: it was cut where the depth map's own cut is.
            try {
                level = LayeredRecut.defaultLevel(io.readGray(new File(dir, LayeredStore.DEPTH_FILE)).pixels);
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                return false;
            }
        }
        boolean cut = !Float.isNaN(level);
        if (cut) level = Math.max(0f, Math.min(1f, level));
        // The subject found is the base only where the make found one.
        if (!cut && !choices.foundSubject()) return false;
        boolean sameBase = cut == wasCut
            && (!cut || (!Float.isNaN(choices.level) && Math.abs(choices.level - level) < 1e-4f));
        if (sameBase && choices.taps.equals(taps)) return true;
        File subject = new File(dir, LayeredStore.SUBJECT_FILE);
        File automatic = new File(dir, LayeredStore.SUBJECT_AUTO_FILE);
        File background = new File(dir, LayeredStore.BACKGROUND_FILE);
        File subjectPart = new File(dir, LayeredStore.SUBJECT_FILE + ".part");
        File backgroundPart = new File(dir, LayeredStore.BACKGROUND_FILE + ".part");
        File matte = new File(dir, LayeredStore.MATTE_FILE);
        File mattePart = new File(dir, LayeredStore.MATTE_FILE + ".part");
        try {
            if (!wasCut && !automatic.isFile()) {
                // The first edit: the subject found is kept as it was made, for reset and later edits.
                LayeredImages.Gray made = io.readGray(subject);
                io.writeGray(automatic, made.pixels, made.width, made.height);
            }
            LayeredImages.Gray auto;
            if (cut) {
                LayeredImages.Gray depth = io.readGray(new File(dir, LayeredStore.DEPTH_FILE));
                auto = new LayeredImages.Gray(LayeredRecut.cut(depth.pixels, depth.width, depth.height, level),
                    depth.width, depth.height);
            } else {
                auto = io.readGray(automatic);
            }
            List<byte[]> objects = new ArrayList<>();
            for (LayeredTaps.Tap tap : taps) {
                File file = new File(dir, LayeredTaps.fileName(tap.id));
                if (!file.isFile()) {
                    objects.add(null);
                    continue;
                }
                LayeredImages.Gray object = io.readGray(file);
                objects.add(LayeredTaps.fit(object.pixels, object.width, object.height, auto.width, auto.height));
            }
            byte[] front = LayeredTaps.combine(auto.pixels, auto.width, auto.height, taps, objects);
            boolean empty = LayeredTaps.isEmpty(front);
            io.writeGray(subjectPart, front, auto.width, auto.height);
            if (!io.fill(photo, empty ? null : subjectPart, backgroundPart, mattePart)) return false;
            // What is drawn from the front lands before the front itself: a load between two
            // replaces reads a matte and a background that agree with each other. Until the new
            // choices are written the layers count as stale, so a replace that fails part way is
            // made again from the front that stands (LayeredLayers.ensureCurrent).
            LayeredStore.writeChoices(dir, choices.withEdges(0));
            if (mattePart.isFile()) {
                if (!replace(mattePart, matte)) return false;
            } else {
                //noinspection ResultOfMethodCallIgnored
                matte.delete();
            }
            if (!replace(backgroundPart, background) || !replace(subjectPart, subject)) return false;
            LayeredStore.writeChoices(dir, choices.withFront(
                cut ? LayeredStore.Front.DEPTH : LayeredStore.Front.SUBJECT, cut ? level : Float.NaN, empty, taps)
                .withEdges(LayeredLayers.EDGES));
            dropUnused(dir, taps);
            return true;
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            return false;
        } finally {
            //noinspection ResultOfMethodCallIgnored
            subjectPart.delete();
            //noinspection ResultOfMethodCallIgnored
            backgroundPart.delete();
            //noinspection ResultOfMethodCallIgnored
            mattePart.delete();
        }
    }

    /** Removes the objects of taps that were undone or never applied. */
    static void dropUnused(@NonNull File dir, @NonNull List<LayeredTaps.Tap> kept) {
        Set<String> keep = new HashSet<>();
        for (LayeredTaps.Tap tap : kept) keep.add(LayeredTaps.fileName(tap.id));
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File file : files) {
            String name = file.getName();
            if (name.startsWith("tap-") && name.endsWith(".png") && !keep.contains(name)) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        }
    }

    private static boolean replace(@NonNull File from, @NonNull File to) {
        try {
            Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException e) {
            return false;
        }
    }
}
