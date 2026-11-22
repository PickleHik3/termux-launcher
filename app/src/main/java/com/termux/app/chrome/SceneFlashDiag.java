package com.termux.app.chrome;

import android.graphics.Matrix;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * DIAG(scene-flash2): temporary helpers for the scene-flash logging; reverted before merge.
 * Keys are built from primitives so an unchanged state costs no allocation; a line is written
 * only when a key changes.
 */
final class SceneFlashDiag {

    static final String EVENT = "scene-flash2";

    private static final float[] VALUES = new float[9];

    private SceneFlashDiag() {}

    static long mix(long h, long v) {
        return (h ^ v) * 0x100000001B3L + 0x9E3779B97F4A7C15L;
    }

    static long mix(long h, float v) {
        return mix(h, Float.floatToIntBits(v));
    }

    /** Main thread: the matrix's nine values mixed into {@code h}. */
    static long mix(long h, @NonNull Matrix m) {
        m.getValues(VALUES);
        for (float v : VALUES) h = mix(h, v);
        return h;
    }

    /** Main thread: {@code sx,kx,tx/ky,sy,ty/p0,p1,p2} of {@code m}. */
    @NonNull
    static String str(@NonNull Matrix m) {
        m.getValues(VALUES);
        return VALUES[0] + "," + VALUES[1] + "," + VALUES[2] + "/" + VALUES[3] + "," + VALUES[4]
            + "," + VALUES[5] + "/" + VALUES[6] + "," + VALUES[7] + "," + VALUES[8];
    }

    @NonNull
    static String id(@Nullable Object o) {
        if (o == null) return "null";
        return o.getClass().getSimpleName() + "@" + Integer.toHexString(System.identityHashCode(o));
    }

    /** The surface, where it is on screen, and its size. */
    @NonNull
    static String where(@NonNull View v, @NonNull int[] scratch) {
        v.getLocationOnScreen(scratch);
        return id(v) + " at=" + scratch[0] + "," + scratch[1] + " size=" + v.getWidth() + "x"
            + v.getHeight();
    }
}
