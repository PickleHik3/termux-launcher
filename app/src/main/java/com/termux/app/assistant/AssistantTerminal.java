package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.tools.BashTool;

import java.util.function.BooleanSupplier;

/**
 * The terminals a chat works in: one shell of its own, opened by its first command and shown on the AI
 * page (pane 0), and by number, from 1, the panes of the Workspaces it set up and the user's terminals shared
 * with it. Every call blocks and is made off the main thread. No other terminal of the user's is in its reach.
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
        /** The terminal closed under the command: it ran, unlike with every {@link #problem}. */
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

        /** The same where its last words are known: the command took the shell along, as {@code exit 4} does. */
        @NonNull
        static Result closedWith(@NonNull String output, int exitCode) {
            return new Result(output, exitCode, false, null, true);
        }

        /** The user no longer shares the terminal: what runs there runs on, unread. */
        @NonNull
        static Result takenBack() {
            return new Result("", null, false, "The user stopped sharing this terminal. What was started there may still be running.", true);
        }
    }

    /** A terminal of the user's that they share with the chat. */
    final class Shared {
        final int pane;
        @NonNull final String name;
        /** The end of what it shows and printed before. */
        @NonNull final String shows;
        /** A program is in front of its shell. */
        final boolean running;

        Shared(int pane, @NonNull String name, @NonNull String shows, boolean running) {
            this.pane = pane;
            this.name = name;
            this.shows = shows;
            this.running = running;
        }
    }

    /**
     * Types {@code command} at the chat's shell and waits until it has ended, seems to wait for input or
     * goes on without a word, {@code timeoutMs} has passed or {@code cancelled}; the output is this command's.
     */
    @NonNull
    Result run(long chatId, int pane, @NonNull String command, long timeoutMs, @NonNull BooleanSupplier cancelled);

    /** Where the user watches the programs a chat runs beside its terminal; null for nowhere. */
    @Nullable
    default BashTool.Screen screen() {
        return null;
    }

    /** The name of the user's shell, "fish": a pane of a Workspace opens it. */
    @NonNull
    String shellName();

    /** Whether the chat's own terminal is bash, whatever the user's shell is. */
    boolean ownIsBash();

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

    /**
     * The Workspace pane {@code pane} is in, by the name it was set up with, or a shared terminal's name; 0 for
     * the newest Workspace that is open. Null when it is gone.
     */
    @Nullable
    String workspaceOf(long chatId, int pane);

    /** The pane {@code chatId} works in under the name {@code name}: 0 for its own terminal, -1 for none. */
    default int paneCalled(long chatId, @NonNull String name) {
        return -1;
    }

    /**
     * Opens a terminal of {@code chatId}'s own called {@code name}, out of sight, as its first is: its pane, or
     * -1 when none could be opened.
     */
    default int openCalled(long chatId, @NonNull String name, @NonNull BooleanSupplier cancelled) {
        return -1;
    }

    /** The pane the next one to open will be. */
    default int paneNext(long chatId) {
        return 1;
    }

    /** Whether a shell that reaches past the app, adb's or root's, was opened in {@code pane} and not left. Any thread. */
    default boolean reaches(long chatId, int pane) {
        return false;
    }

    /** Whether {@code pane} is a terminal of the user's, shared with the chat; not one the Assistant set up. */
    boolean isShared(long chatId, int pane);

    /** Whether what reads the line in shared {@code pane} may take a word that begins with ! for an earlier command. */
    boolean callsUpHistory(long chatId, int pane);

    /** The user's terminals shared with the chat, as they stand now. */
    @NonNull
    java.util.List<Shared> shared(long chatId);

    /** Ctrl+C for the chat's own command, once; nothing when that has ended. */
    void interrupt(long chatId);

    /** The chat was deleted: its shell ends. Called on the main thread. */
    void endChat(long chatId);

    /** The question being written began this chat: what was shared for it goes along. */
    void beginChat(long chatId);

    /** Every chat was deleted. Called on the main thread. */
    void endAllChats();
}
