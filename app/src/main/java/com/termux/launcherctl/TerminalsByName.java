package com.termux.launcherctl;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.settings.registry.SettingsRegistry;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * What {@code launcherctl} asks of the Assistant, whose terminals its named ones are (ADR 0086). The Assistant's
 * side is given to {@link TerminalRoutes#answeredBy} as the app starts, so that nothing here knows the Assistant.
 * A {@code caller} is a pane's id, or the name of a program that has none. Calls block, and are made off the main
 * thread; {@code gone} says that nobody waits for the answer any more.
 */
public interface TerminalsByName {

    /** How long {@code run} and {@code wait} wait when nobody says, and at most. */
    long WAIT_MS = 60_000L, WAIT_MOST_MS = 600_000L;

    /**
     * Runs {@code command} in the terminal {@code name}, opened in {@code cwd} when there is none, and waits for its
     * end, a question or {@code waitMs}. {@code start}: does not wait, for what is there to go on.
     */
    @NonNull
    Answer run(@NonNull String caller, @NonNull String name, @NonNull String command, @Nullable String cwd, long waitMs,
               boolean start, @NonNull BooleanSupplier gone) throws JSONException;

    /**
     * Has the coding agent {@code agent} work on {@code task} in {@code cwd}, called {@code name} from then on: the other
     * verbs reach it as they do a terminal (ADR 0091). Does not wait for its end.
     */
    @NonNull
    Answer startAgent(@NonNull String caller, @NonNull String name, @NonNull String agent, @Nullable String model, @NonNull String task,
                      @Nullable String cwd, @NonNull BooleanSupplier gone) throws JSONException;

    /** Waits until what runs in {@code name} has ended, asks something, or printed {@code text}. */
    @NonNull
    Answer await(@NonNull String caller, @NonNull String name, @Nullable String text, long waitMs, @NonNull BooleanSupplier gone)
        throws JSONException;

    /** What {@code name} printed last, its last {@code lines} lines. */
    @NonNull
    Answer read(@NonNull String caller, @NonNull String name, int lines) throws JSONException;

    /** Every terminal of {@code caller}'s, and {@code front}, what the person is looking at. */
    @NonNull
    Answer status(@NonNull String caller, @NonNull String front) throws JSONException;

    /** Types {@code text} and Enter, or the one {@code key}, at the program that runs in {@code name}. */
    @NonNull
    Answer send(@NonNull String caller, @NonNull String name, @Nullable String text, @Nullable String key, @NonNull BooleanSupplier gone)
        throws JSONException;

    /** Ends what runs in {@code name} and closes it. */
    @NonNull
    Answer stop(@NonNull String caller, @NonNull String name) throws JSONException;

    /** Takes the person to {@code name}, in a Workspace; null when {@code caller} has no such terminal. */
    @Nullable
    Answer show(@NonNull String caller, @NonNull String name) throws JSONException;

    /** {@link #show} found no terminal called {@code name}, and a Workspace was looked for: {@code there}. */
    @NonNull
    Answer wentTo(@NonNull String name, boolean there) throws JSONException;

    /** Why {@code caller} may not have launcherctl do what {@code words} say; null when it may. It may wait for the person. */
    @Nullable
    String refusal(@NonNull Context app, @NonNull String caller, @NonNull List<String> words, @Nullable String cwd, @NonNull BooleanSupplier gone);

    /**
     * Has the page of the chat {@code caller} answers in do {@code args}, as the Assistant's browser tool takes them. What it
     * asks the person about it asks itself, and waits for them.
     */
    @NonNull
    Answer browse(@NonNull Context app, @NonNull String caller, @NonNull JSONObject args, @NonNull BooleanSupplier gone) throws JSONException;

    /** The settings {@code query} is about, one a line; "" for none. */
    @NonNull
    String settingsAbout(@NonNull SettingsRegistry settings, @NonNull String query);

    /** Which terminals {@code caller} may read: the one it runs in, its own and those shared with it. Asked on the main thread. */
    @NonNull
    java.util.function.Predicate<com.termux.terminal.TerminalSession> readableBy(@NonNull String caller);

    /** What a verb came to. */
    final class Answer {
        /** What a script's {@code launcherctl} exits with: a command's own code, 0, or one of launcherctl's. */
        public final int exit;
        /** What a program printed; "" for nothing. */
        @NonNull public final String text;
        /** One line on how it stands, or why nothing was done. */
        @NonNull public final String note;
        /** The same as fields. */
        @NonNull public final JSONObject fields;

        public Answer(int exit, @NonNull String text, @NonNull String note, @NonNull JSONObject fields) {
            this.exit = exit;
            this.text = text;
            this.note = note;
            this.fields = fields;
        }

        /** The text, and as the last line the exit code and the note. */
        @NonNull
        public String lines() {
            return text + (text.isEmpty() || text.endsWith("\n") ? "" : "\n") + exit + " " + note + "\n";
        }
    }
}
