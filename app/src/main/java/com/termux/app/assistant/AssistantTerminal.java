package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.function.BooleanSupplier;

/**
 * The Assistant's own terminal: one shell for a chat, opened by its first command and shown on the
 * AI page. Every call blocks and is made off the main thread. The user's own terminals are out of
 * its reach.
 */
interface AssistantTerminal {

    /** What a call found. */
    final class Result {
        /** What was printed, newest last; "" for nothing. */
        @NonNull final String output;
        /** The exit code, or null while it runs or when the shell does not report one. */
        @Nullable final Integer exitCode;
        /** A program is still in front of the shell. */
        final boolean running;
        /** Why nothing could be done, in words for the model; null when it was. */
        @Nullable final String problem;

        Result(@NonNull String output, @Nullable Integer exitCode, boolean running) {
            this(output, exitCode, running, null);
        }

        private Result(@NonNull String output, @Nullable Integer exitCode, boolean running,
                       @Nullable String problem) {
            this.output = output;
            this.exitCode = exitCode;
            this.running = running;
            this.problem = problem;
        }

        @NonNull
        static Result problem(@NonNull String problem) {
            return new Result("", null, false, problem);
        }
    }

    /**
     * Types {@code command} at the chat's shell and waits until it has ended, seems to wait for input or
     * goes on without a word, {@code timeoutMs} has passed or {@code cancelled}; the output is this command's.
     */
    @NonNull
    Result run(long chatId, @NonNull String command, long timeoutMs, @NonNull BooleanSupplier cancelled);

    /** Types {@code keys} at the program in front, waits a moment, and reads the screen. */
    @NonNull
    Result type(long chatId, @NonNull String keys, @NonNull BooleanSupplier cancelled);

    /** The last {@code lines} lines of the chat's shell, once what runs in it has ended, asks something, or {@code waitMs} has passed. */
    @NonNull
    Result read(long chatId, int lines, long waitMs, @NonNull BooleanSupplier cancelled);

    /** Ctrl+C for what the chat's shell runs now; nothing when it runs nothing. */
    void interrupt(long chatId);

    /** The chat was deleted: its shell ends. Called on the main thread. */
    void endChat(long chatId);
}
