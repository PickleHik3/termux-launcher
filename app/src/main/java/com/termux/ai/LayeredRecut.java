package com.termux.ai;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;

import java.io.File;

/**
 * The "more / less in front" slider: the front is the depth map cut at a level
 * ({@link LayeredMath#depthCut}), so moving the level needs no model. Every made photo has the
 * map; it is the front a make gives where no subject model runs or the model found no subject. Edit mode
 * and the making screen re-cut a small copy of the stored depth map for their preview
 * ({@link #cut}), and Done writes the chosen level into the made Layered photo
 * ({@link LayeredTapping#commit(Context, String, float, java.util.List)}): a new front, a
 * background filled behind it, and the choices. The depth map is never made again.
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
