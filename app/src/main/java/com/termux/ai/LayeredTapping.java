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
    /** The photo has no tap tool: it is not a subject-model front, or it is not made. */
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

        Outcome(boolean ok, @NonNull String code, @Nullable File object) {
            this.ok = ok;
            this.code = code;
            this.object = object;
        }
    }

    /** The photo's saved features. */
    @NonNull
    public static File featuresIn(@NonNull File dir) {
        return new File(dir, SamEmbedding.FILE);
    }

    /**
     * Runs the encoder over {@code photo} and saves its features at {@code out}: on the GPU on a
     * phone whose subject model runs there, else (or when the GPU cannot open it) on the CPU.
     */
    @WorkerThread
    @NonNull
    static SubjectMaker.Result encode(@NonNull Context app, @NonNull File photo, @NonNull File out,
                                      boolean allowMetered, @NonNull IntConsumer percent) {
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
        boolean gpu = TaiLayeredPhoto.recall(app) == TaiSubjectChoice.Outcome.ORMBG;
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
        LayeredStore.Choices choices = LayeredStore.readChoices(dir);
        File photo = LayeredStore.photoIn(dir);
        if (choices == null || choices.front != LayeredStore.Front.SUBJECT || photo == null) {
            return new Outcome(false, CODE_NOT_TAPPABLE, null);
        }
        File features = featuresIn(dir);
        if (!(features.isFile() && features.length() == SamEmbedding.BYTES)) {
            listener.onFindingObjects();
            SubjectMaker.Result encoded = encode(app, photo, features, false, p -> { });
            if (!encoded.ok) {
                //noinspection ResultOfMethodCallIgnored
                features.delete();
                return new Outcome(false, encoded.code, null);
            }
        }
        File object = new File(dir, LayeredTaps.fileName(tapId));
        SubjectMaker.Result r = TaiManager.getInstance(app).subject().tap(features.getPath(), x, y, object.getPath());
        if (!r.ok) {
            //noinspection ResultOfMethodCallIgnored
            object.delete();
            if (SubjectTapper.CODE_NO_FEATURES.equals(r.code)) {
                // Damaged features: the next tap makes them again.
                //noinspection ResultOfMethodCallIgnored
                features.delete();
            }
            return new Outcome(false, r.code, null);
        }
        return new Outcome(true, SubjectMaker.CODE_OK, object);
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

    // ---- Apply --------------------------------------------------------------------------------

    /** The files a commit reads and writes; the real one decodes PNGs, a test's holds planes. */
    interface Io {
        @NonNull LayeredImages.Gray readGray(@NonNull File file) throws IOException;

        void writeGray(@NonNull File file, @NonNull byte[] pixels, int w, int h) throws IOException;

        /** The background of {@code photo} filled behind {@code mask} (null: the photo as it is). */
        boolean fill(@NonNull File photo, @Nullable File mask, @NonNull File out);
    }

    /**
     * Saves {@code taps} into the made Layered photo {@code id}: its front made again from the
     * automatic mask and the taps' objects, its background filled behind that front, its choices.
     * Blocking; never on the main thread.
     *
     * @return false when it is not a made subject-model Layered photo, is being made, or a file
     *         could not be written
     */
    @WorkerThread
    public static boolean commit(@NonNull Context context, @NonNull String id, @NonNull List<LayeredTaps.Tap> taps) {
        Context app = context.getApplicationContext() == null ? context : context.getApplicationContext();
        if (LayeredMaker.get(app).isMaking(id)) return false;
        File dir;
        try {
            dir = LayeredStore.dir(app, id);
        } catch (IllegalArgumentException e) {
            return false;
        }
        LayeredMakePorts ports = new LayeredMakePorts(app);
        return commitIn(dir, taps, new Io() {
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
            public boolean fill(@NonNull File photo, @Nullable File mask, @NonNull File out) {
                return ports.fill(photo, mask, out).ok;
            }
        });
    }

    /** {@link #commit} on plain files. */
    static boolean commitIn(@NonNull File dir, @NonNull List<LayeredTaps.Tap> taps, @NonNull Io io) {
        LayeredStore.Choices choices = LayeredStore.readChoices(dir);
        File photo = LayeredStore.photoIn(dir);
        if (choices == null || choices.front != LayeredStore.Front.SUBJECT || photo == null
            || !LayeredStore.isMade(dir)) {
            return false;
        }
        if (choices.taps.equals(taps)) return true;
        File subject = new File(dir, LayeredStore.SUBJECT_FILE);
        File automatic = new File(dir, LayeredStore.SUBJECT_AUTO_FILE);
        File background = new File(dir, LayeredStore.BACKGROUND_FILE);
        File subjectPart = new File(dir, LayeredStore.SUBJECT_FILE + ".part");
        File backgroundPart = new File(dir, LayeredStore.BACKGROUND_FILE + ".part");
        try {
            if (!automatic.isFile()) {
                // The first edit: the automatic mask is kept as it was made, for reset and later edits.
                LayeredImages.Gray made = io.readGray(subject);
                io.writeGray(automatic, made.pixels, made.width, made.height);
            }
            LayeredImages.Gray auto = io.readGray(automatic);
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
            if (!io.fill(photo, empty ? null : subjectPart, backgroundPart)) return false;
            if (!replace(subjectPart, subject) || !replace(backgroundPart, background)) return false;
            LayeredStore.writeChoices(dir, choices.withTaps(taps, empty));
            dropUnused(dir, taps);
            return true;
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            return false;
        } finally {
            //noinspection ResultOfMethodCallIgnored
            subjectPart.delete();
            //noinspection ResultOfMethodCallIgnored
            backgroundPart.delete();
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
