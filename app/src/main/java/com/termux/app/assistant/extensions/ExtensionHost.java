package com.termux.app.assistant.extensions;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

import org.json.JSONObject;

import java.io.IOException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The process that runs the extensions, as the app talks to it: requests that wait for their answer,
 * notes that wait for none, and what it says unasked. An interface so that tests can stand in for Node.
 */
public interface ExtensionHost {
    /** What the host says unasked: dialogs, actions, what was registered, diagnostics. Any thread. */
    interface Listener {
        void onMessage(@NonNull JSONObject message);

        /** The process ended, by itself or by {@link #close}. */
        default void onClosed(@NonNull String why) {
        }
    }

    /** How one request is waited for. */
    final class Waiting {
        /** The most the host may take, without the time the user takes; 0 for no limit. */
        long timeoutMs;
        @NonNull BooleanSupplier cancelled = () -> false;
        /** True while the time is the user's, so the limit does not count it. */
        @NonNull BooleanSupplier paused = () -> false;
        @NonNull Consumer<JSONObject> update = piece -> { };
        /** Answers what the host asks of the app while it works on the request, on the waiting thread. */
        @NonNull Function<JSONObject, JSONObject> call = asked -> {
            throw new IllegalStateException("Nothing can be asked here.");
        };

        @VisibleForTesting
        public long timeoutMsForTest() {
            return timeoutMs;
        }

        @VisibleForTesting
        public boolean cancelledForTest() {
            return cancelled.getAsBoolean();
        }

        @VisibleForTesting
        @NonNull
        public Function<JSONObject, JSONObject> callForTest() {
            return call;
        }

        @NonNull
        Waiting limit(long ms) {
            timeoutMs = ms;
            return this;
        }

        @NonNull
        Waiting until(@NonNull BooleanSupplier cancelled) {
            this.cancelled = cancelled;
            return this;
        }

        @NonNull
        Waiting pausedWhile(@NonNull BooleanSupplier paused) {
            this.paused = paused;
            return this;
        }

        @NonNull
        Waiting updates(@NonNull Consumer<JSONObject> update) {
            this.update = update;
            return this;
        }

        @NonNull
        Waiting answering(@NonNull Function<JSONObject, JSONObject> call) {
            this.call = call;
            return this;
        }
    }

    /** Sends a request and waits for its result. Throws when the host failed it, took too long, stopped or was cancelled. */
    @NonNull
    JSONObject request(@NonNull String method, @NonNull JSONObject params, @NonNull Waiting waiting) throws IOException;

    /** A request nobody waits for; left out when the host is far behind. */
    void note(@NonNull String method, @NonNull JSONObject params);

    /** A line that is no request, as a dialog's answer. */
    void send(@NonNull JSONObject message);

    boolean alive();

    /** Has the extensions shut down, then ends the process and all it started. Returns at once. */
    void close();
}
