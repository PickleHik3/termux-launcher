package com.termux.app.setup;

import android.os.SystemClock;
import android.view.View;

import androidx.annotation.NonNull;

import java.util.function.BooleanSupplier;

/**
 * Tells when the place the first launch opens on stands still, so its last page lifts from that place
 * and not from Home on the way there. It looks every {@link #LOOK_MS}, and answers after {@link #LIMIT_MS}
 * whatever moves: the page is never held for longer.
 */
public final class LandingWatch {

    static final long LIMIT_MS = 1200L;
    static final long LOOK_MS = 16L;
    /** Looks in a row with nothing moving: a move the last one started has begun by then. */
    static final int STILL_LOOKS = 3;

    private LandingWatch() {}

    /** Runs {@code landed} once, on {@code root}'s thread, when {@code moving} has ended. */
    public static void await(@NonNull View root, @NonNull BooleanSupplier moving, @NonNull Runnable landed) {
        long until = SystemClock.uptimeMillis() + LIMIT_MS;
        root.postDelayed(new Runnable() {
            private int mStill;

            @Override
            public void run() {
                mStill = moving.getAsBoolean() ? 0 : mStill + 1;
                if (mStill >= STILL_LOOKS || SystemClock.uptimeMillis() >= until) landed.run();
                else root.postDelayed(this, LOOK_MS);
            }
        }, LOOK_MS);
    }
}
