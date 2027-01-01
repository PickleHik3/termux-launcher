package com.termux.app.window;

import androidx.annotation.NonNull;

/**
 * A stretch on the main thread in which everything lands where it goes instead of moving there: the launcher stands in
 * another place for a picture of it and is back before the screen draws ({@code app/sight}). What starts a motion asks
 * {@link #on} where it asks whether it may move at all ({@code ReducedMotion}, {@code AnimationSpeed}). Main thread only.
 */
public final class AtOnce {

    private static int sDepth;

    private AtOnce() {
    }

    public static boolean on() {
        return sDepth > 0 && android.os.Looper.myLooper() == android.os.Looper.getMainLooper();
    }

    public static void run(@NonNull Runnable moves) {
        sDepth++;
        try {
            moves.run();
        } finally {
            sDepth--;
        }
    }
}
