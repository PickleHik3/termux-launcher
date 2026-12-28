package com.termux.app.assistant.agent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** What a call returns to the model. */
public final class ToolResult {
    @NonNull public final String text;
    /** The call did not do what was asked; the text says why. */
    public final boolean error;

    /** A program's exit code, for the page; null for a tool that runs none. */
    @Nullable public final Integer exitCode;

    /** What a program came to, for the page. */
    public enum Ran {
        YES,
        /** Nothing ran after all; the text tells the model why. */
        NO,
        /** It ran, and what became of it was not seen: its terminal closed. */
        UNSEEN
    }

    @NonNull public final Ran ran;
    /** What it printed, without the words added for the model; null when that is the text. */
    @Nullable public final String printed;

    private ToolResult(@NonNull String text, boolean error, @Nullable Integer exitCode, @NonNull Ran ran, @Nullable String printed) {
        this.text = text;
        this.error = error;
        this.exitCode = exitCode;
        this.ran = ran;
        this.printed = printed;
    }

    /** The same result with other words, as when it is cut to fit. */
    @NonNull
    public ToolResult withText(@NonNull String text) {
        return new ToolResult(text, error, exitCode, ran, printed);
    }

    @NonNull
    public ToolResult exited(int code) {
        return new ToolResult(text, error, code, ran, printed);
    }

    @NonNull
    public ToolResult ran(@NonNull Ran ran, @NonNull String printed) {
        return new ToolResult(text, error, exitCode, ran, printed);
    }

    @NonNull
    public static ToolResult ok(@NonNull String text) {
        return new ToolResult(text, false, null, Ran.YES, null);
    }

    @NonNull
    public static ToolResult error(@NonNull String text) {
        return new ToolResult(text, true, null, Ran.YES, null);
    }
}
