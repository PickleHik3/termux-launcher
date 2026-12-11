package com.termux.ai;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;

import java.io.File;

/**
 * The "more / less in front" slider: the front is the depth map cut at a level
 * ({@link LayeredMath#depthCut}), so moving the level needs no model. Every made photo has the
 * map; it is the front a make gives where no subject model runs or the model found no subject. The making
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
     * stored depth map with its saved taps over it, its background filled behind that front, its
     * choices ({@link LayeredTapping#commit(Context, String, float, java.util.List)}). A photo whose
     * front was the subject found keeps that subject beside the cut. Blocking; never on the main thread.
     *
     * @return false when it is not a made Layered photo, is being made, or a file could not be written
     */
    @WorkerThread
    public static boolean commit(@NonNull Context context, @NonNull String id, float level) {
        if (Float.isNaN(level)) return false;
        return LayeredTapping.commit(context, id, level, null);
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
