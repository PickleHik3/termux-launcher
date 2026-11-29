package com.termux.ai;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;

import java.io.File;
import java.io.IOException;

/**
 * The "more / less in front" slider of a phone that runs no subject model: its front is the depth
 * map cut at a level ({@link LayeredMath#depthCut}), so moving the level needs no model. The making
 * screen re-cuts a small copy of the stored depth map for its preview ({@link #cut}), and Apply
 * writes the chosen level into the made Layered photo ({@link #commit}): a new front, a background
 * filled behind it, and the choices. The depth map is never made again.
 */
public final class LayeredRecut {

    private LayeredRecut() {}

    /** The front of {@code depth} ({@code width x height}, 0..255 nearness) cut at {@code level}, hardened as a make hardens it. */
    @NonNull
    public static byte[] cut(@NonNull byte[] depth, int width, int height, float level) {
        return LayeredMath.harden(LayeredMath.depthCut(depth, level), width, height);
    }

    /** The level a make cuts {@code depth} at when the user has not moved it. */
    public static float defaultLevel(@NonNull byte[] depth) {
        return LayeredMath.defaultLevel(depth);
    }

    /** True when the front of the made Layered photo {@code id} is a depth cut the slider moves. */
    @WorkerThread
    public static boolean isDepthCut(@NonNull Context context, @NonNull String id) {
        LayeredStore.Choices choices = choicesOf(context, id);
        return choices != null && choices.front == LayeredStore.Front.DEPTH;
    }

    /**
     * Writes {@code level} into the made Layered photo {@code id}: its front cut again from the
     * stored depth map, its background filled behind that front, its choices. The old files stay
     * until the new ones are whole. Blocking; never on the main thread.
     *
     * @return false when it is not a made depth-cut Layered photo, is being made, or a file could
     *         not be written
     */
    @WorkerThread
    public static boolean commit(@NonNull Context context, @NonNull String id, float level) {
        Context app = context.getApplicationContext() == null ? context : context.getApplicationContext();
        if (LayeredMaker.get(app).isMaking(id)) return false;
        File dir;
        try {
            dir = LayeredStore.dir(app, id);
        } catch (IllegalArgumentException e) {
            return false;
        }
        LayeredStore.Choices choices = LayeredStore.readChoices(dir);
        File photo = LayeredStore.photoIn(dir);
        if (choices == null || choices.front != LayeredStore.Front.DEPTH || photo == null
            || !LayeredStore.isMade(dir)) {
            return false;
        }
        float wanted = Math.max(0f, Math.min(1f, level));
        if (!Float.isNaN(choices.level) && Math.abs(choices.level - wanted) < 1e-4f) return true;
        File subject = new File(dir, LayeredStore.SUBJECT_FILE);
        File background = new File(dir, LayeredStore.BACKGROUND_FILE);
        File subjectPart = new File(dir, LayeredStore.SUBJECT_FILE + ".part");
        File backgroundPart = new File(dir, LayeredStore.BACKGROUND_FILE + ".part");
        try {
            LayeredMakePorts ports = new LayeredMakePorts(app);
            LayeredMakeJob.MaskResult m = ports.cut(new File(dir, LayeredStore.DEPTH_FILE), wanted, subjectPart);
            if (!m.ok) return false;
            if (!ports.fill(photo, m.empty ? null : subjectPart, backgroundPart).ok) return false;
            if (!subjectPart.renameTo(subject) || !backgroundPart.renameTo(background)) return false;
            LayeredStore.writeChoices(dir, new LayeredStore.Choices(LayeredStore.Front.DEPTH, "", m.level,
                m.empty, true, choices.createdAtMs, true, choices.clock, choices.tilt, choices.lock,
                choices.taps));
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        } finally {
            //noinspection ResultOfMethodCallIgnored
            subjectPart.delete();
            //noinspection ResultOfMethodCallIgnored
            backgroundPart.delete();
        }
    }

    @WorkerThread
    @androidx.annotation.Nullable
    private static LayeredStore.Choices choicesOf(@NonNull Context context, @NonNull String id) {
        try {
            return LayeredStore.readChoices(LayeredStore.dir(context, id));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
