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
            if (sDepth == 0) afterLayout();
        }
    }

    /** What waits for the layout that goes on, or is asked for, to be done. */
    private static final java.util.ArrayDeque<Runnable> LATER = new java.util.ArrayDeque<>();

    /** As {@link android.view.View#post}, for what is placed by a layout just done: in such a stretch it is done once that is. */
    public static void post(@NonNull android.view.View view, @NonNull Runnable after) {
        if (!on()) view.post(after);
        else if (!LATER.contains(after)) LATER.add(after);
    }

    /** The layout is done: what waited for it is run. Whether there was any, and so perhaps another layout to do. */
    public static boolean afterLayout() {
        boolean any = false;
        for (int left = LATER.size(); left > 0; left--) {
            LATER.remove().run();
            any = true;
        }
        return any;
    }
}
