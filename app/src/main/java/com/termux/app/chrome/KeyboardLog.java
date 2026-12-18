package com.termux.app.chrome;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The keyboard's decisions in the motion log, as {@code kb:<name> <fields>}: who asked Android for
 * its keyboard, each show and hide of the launcher's own with its reason and owner, a real text
 * field taking over and giving back, and what the drawer's search did. A report of a keyboard that
 * came up or stayed up by itself is read from these lines (Settings › Debugging › Motion log, then
 * {@code launcherctl motion-log dump}); the first one found a widget's terminal asking for the
 * Android keyboard on every focus.
 *
 * <p>One line per decision, never per frame. Callers guard on {@link MotionLog#enabled} before
 * building the fields.
 */
public final class KeyboardLog {

    /** The method every route to Android's keyboard goes through; its wrappers are not the asker. */
    private static final String IME_ASK_METHOD = "onSystemImeRequested";

    private KeyboardLog() {
    }

    public static void log(@NonNull String name, @Nullable String fields) {
        if (!MotionLog.enabled) return;
        MotionLog.log("kb:" + name, fields);
    }

    /**
     * Who asked for Android's keyboard, as {@code Class.method:line}: the first frame above every
     * {@code onSystemImeRequested} delegate, however many Hosts the ask came through.
     */
    @NonNull
    public static String imeAsker() {
        return askerOf(new Throwable().getStackTrace());
    }

    @NonNull
    static String askerOf(@NonNull StackTraceElement[] stack) {
        boolean seenAsk = false;
        for (StackTraceElement frame : stack) {
            String method = frame.getMethodName();
            boolean ask = method.equals(IME_ASK_METHOD) || method.startsWith("lambda$" + IME_ASK_METHOD);
            if (ask) {
                seenAsk = true;
                continue;
            }
            if (!seenAsk) continue;
            String cls = frame.getClassName();
            // A method reference handed on as a Runnable runs through a class the compiler made.
            if (cls.contains("$$ExternalSyntheticLambda") || cls.contains("$$Lambda")) continue;
            return cls.substring(cls.lastIndexOf('.') + 1) + "." + method + ":" + frame.getLineNumber();
        }
        return "?";
    }
}
