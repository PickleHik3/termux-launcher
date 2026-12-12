package com.termux.app.place;

import android.content.Context;
import android.os.SystemClock;
import android.view.View;
import android.view.inputmethod.InputMethodManager;

import androidx.annotation.NonNull;

import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/**
 * Shows the system keyboard for a field once Android serves it. A window the in-app keyboard held
 * the system keyboard off ({@code FLAG_ALT_FOCUSABLE_IM}) takes it again only after its next layout
 * reaches the window manager; a show asked for before then is refused ("view is not served"), and
 * the insets API's request that stands in for it can be dropped on the way (the Layout table's
 * search took up to three taps on pong, 2026-12-12). So the field is checked every
 * {@link #STEP_MS} and shown the moment it is served, until it is no longer the one handed the
 * keyboard or the system-ime Hold's backstop has passed.
 */
public final class ImeShowWhenServed {

    /** How often the field is checked: about a frame, without asking for frames. */
    public static final long STEP_MS = 16L;

    /** The field the keyboard was handed to, as the steps see it. */
    public interface Field {
        /** Whether the keyboard is still this field's: given back, it is not shown any more. */
        boolean wanted();

        /** Whether Android serves this field now, so a show for it lands. */
        boolean served();

        /** Shows the system keyboard for it. */
        void show();

        /** Runs {@code step} after {@code delayMs}. */
        void later(@NonNull Runnable step, long delayMs);
    }

    private ImeShowWhenServed() {}

    /** Checks {@code field} now and after every step until it is served and shown, or the backstop passes. */
    public static void start(@NonNull Field field, @NonNull LongSupplier clock) {
        long until = clock.getAsLong() + SystemImeRide.BACKSTOP_MS;
        Runnable[] step = new Runnable[1];
        step[0] = () -> {
            if (!field.wanted()) return;
            if (field.served()) {
                field.show();
                return;
            }
            if (clock.getAsLong() < until) field.later(step[0], STEP_MS);
        };
        step[0].run();
    }

    /** {@link #start} for a view of this window, while {@code wanted} holds. */
    public static void start(@NonNull View view, @NonNull BooleanSupplier wanted) {
        InputMethodManager imm = (InputMethodManager) view.getContext()
            .getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm == null) return;
        start(new Field() {
            @Override public boolean wanted() { return wanted.getAsBoolean() && view.hasFocus(); }
            @Override public boolean served() { return imm.isActive(view); }
            @Override public void show() { imm.showSoftInput(view, 0); }
            @Override public void later(@NonNull Runnable step, long delayMs) { view.postDelayed(step, delayMs); }
        }, SystemClock::uptimeMillis);
    }
}
