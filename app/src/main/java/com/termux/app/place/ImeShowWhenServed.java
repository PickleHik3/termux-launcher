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
 * {@link #STEP_MS}: once served it is shown, and asked again each step the keyboard is not up yet,
 * until the keyboard shows, the field is no longer the one handed it, or the system-ime Hold's
 * backstop has passed.
 */
public final class ImeShowWhenServed {

    /** How often the field is checked: about a frame, without asking for frames. */
    public static final long STEP_MS = 16L;

    /** The field the keyboard was handed to, as the steps see it. */
    public interface Field {
        /** Whether the keyboard is still this field's: given back, it is not shown any more. */
        boolean wanted();

        /** Whether Android serves this field now, so a show for it can land. */
        boolean served();

        /** Whether the system keyboard is up in this window. */
        boolean shown();

        /** Asks for the system keyboard for it; false when the ask was refused. */
        boolean show();

        /** Runs {@code step} after {@code delayMs}. */
        void later(@NonNull Runnable step, long delayMs);
    }

    private ImeShowWhenServed() {}

    /** Checks {@code field} now and after every step until its keyboard shows, or the backstop passes. */
    public static void start(@NonNull Field field, @NonNull LongSupplier clock) {
        long until = clock.getAsLong() + SystemImeRide.BACKSTOP_MS;
        boolean[] asked = new boolean[1];
        Runnable[] step = new Runnable[1];
        step[0] = () -> {
            if (!field.wanted() || field.shown()) return;
            // Asked once and taken: the keyboard is on its way; a refused ask is made again.
            if (field.served() && !asked[0]) asked[0] = field.show();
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
            @Override public boolean shown() {
                androidx.core.view.WindowInsetsCompat insets = androidx.core.view.ViewCompat.getRootWindowInsets(view);
                return insets != null && insets.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime());
            }
            @Override public boolean show() { return imm.showSoftInput(view, 0); }
            @Override public void later(@NonNull Runnable step, long delayMs) { view.postDelayed(step, delayMs); }
        }, SystemClock::uptimeMillis);
    }
}
