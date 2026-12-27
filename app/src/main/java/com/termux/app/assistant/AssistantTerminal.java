package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.function.BooleanSupplier;

/**
 * The terminals a chat works in: one shell of its own, opened by its first command and shown on the AI
 * page (pane 0), and the panes of the Workspaces it set up, counted from 1. Every call blocks and is
 * made off the main thread. The user's own terminals are out of its reach.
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
        /** The terminal closed under the command: it ran, unlike with every other {@link #problem}. */
        final boolean closed;

        Result(@NonNull String output, @Nullable Integer exitCode, boolean running) {
            this(output, exitCode, running, null, false);
        }

        private Result(@NonNull String output, @Nullable Integer exitCode, boolean running,
                       @Nullable String problem, boolean closed) {
            this.output = output;
            this.exitCode = exitCode;
            this.running = running;
            this.problem = problem;
            this.closed = closed;
        }

        @NonNull
        static Result problem(@NonNull String problem) {
            return new Result("", null, false, problem, false);
        }

        @NonNull
        static Result closed() {
            return new Result("", null, false, "The terminal closed.", true);
        }
    }

    /**
     * Types {@code command} at the chat's shell and waits until it has ended, seems to wait for input or
     * goes on without a word, {@code timeoutMs} has passed or {@code cancelled}; the output is this command's.
     */
    @NonNull
    Result run(long chatId, int pane, @NonNull String command, long timeoutMs, @NonNull BooleanSupplier cancelled);

    /** The name of the shell that opens, "bash". */
    @NonNull
    String shellName();

    /** Types {@code keys} at the program in front, waits a moment, and reads the screen. */
    @NonNull
    Result type(long chatId, int pane, @NonNull String keys, @NonNull BooleanSupplier cancelled);

    /** The last {@code lines} lines of the chat's shell, once what runs in it has ended, asks something, or {@code waitMs} has passed. */
    @NonNull
    Result read(long chatId, int pane, int lines, long waitMs, @NonNull BooleanSupplier cancelled);

    /**
     * Opens a Workspace named {@code name}, goes there, and starts each of {@code commands} in a pane of its
     * own, one after the other; the output says how each came up. The panes are the user's from then on.
     */
    @NonNull
    Result build(long chatId, @NonNull String name, @NonNull java.util.List<String> commands, @NonNull BooleanSupplier cancelled);

    /** The Workspace pane {@code pane} is in, by the name it was set up with, 0 for the newest one open; null when it is gone. */
    @Nullable
    String workspaceOf(long chatId, int pane);

    /** Ctrl+C for the chat's own command, once; nothing when that has ended. */
    void interrupt(long chatId);

    /** The chat was deleted: its shell ends. Called on the main thread. */
    void endChat(long chatId);

    /** Every chat was deleted. Called on the main thread. */
    void endAllChats();
}
