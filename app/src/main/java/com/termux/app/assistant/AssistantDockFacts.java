package com.termux.app.assistant;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.DockAssistant;

import java.util.concurrent.Executor;

/**
 * What a large Assistant widget says beside what the chat does: what the user asked, why an answer broke off, and which
 * number, and so which folder, the next chat has. It is kept with the chats, so it is read away from the main thread, and
 * only once such a widget stands in a Dock. Main thread.
 */
final class AssistantDockFacts {

    /** The chats; asked off the main thread. */
    interface Chats {
        @NonNull String asked(long chat);

        /** The code the newest answer broke off with, or "". */
        @NonNull String broke(long chat);

        /** Below 1 where nobody can say. */
        long next();
    }

    private final Chats chats;
    private final Executor io, main;
    private final Runnable changed;
    private boolean wanted;
    /** Whose facts these are; and the reading that counts. */
    private long of, next;
    private int reading;
    @NonNull private DockAssistant.State in = DockAssistant.State.REST;
    @NonNull private String asked = "", broke = "";

    AssistantDockFacts(@NonNull Chats chats, @NonNull Executor io, @NonNull Executor main, @NonNull Runnable changed) {
        this.chats = chats;
        this.io = io;
        this.main = main;
        this.changed = changed;
    }

    /** A widget with room for them stands in a Dock, or none does. */
    void want(boolean wanted) {
        if (this.wanted == wanted) return;
        this.wanted = wanted;
        if (wanted) read();
    }

    /** The widget shows chat {@code id} in {@code state}, or 0 for none. */
    void show(long id, @NonNull DockAssistant.State state) {
        if (of == id && in == state) return;
        // Another chat's question is not this one's.
        if (of != id) asked = broke = "";
        of = id;
        in = state;
        if (wanted) read();
    }

    private void read() {
        long id = of;
        boolean failed = in == DockAssistant.State.FAILED;
        int mine = ++reading;
        io.execute(() -> {
            String question = id <= 0L ? "" : chats.asked(id).trim(), why = id <= 0L || !failed ? "" : chats.broke(id);
            long number = chats.next();
            main.execute(() -> {
                if (mine != reading) return;
                if (question.equals(asked) && why.equals(broke) && number == next) return;
                asked = question;
                broke = why;
                next = number;
                changed.run();
            });
        });
    }

    /** "" until it is known. */
    @NonNull
    String asked() {
        return asked;
    }

    @NonNull
    String broke() {
        return broke;
    }

    /** The number of the chat to come; below 1 until it is known. */
    long next() {
        return next;
    }
}
