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

    private ToolResult(@NonNull String text, boolean error, @Nullable Integer exitCode) {
        this.text = text;
        this.error = error;
        this.exitCode = exitCode;
    }

    /** The same result with other words, as when it is cut to fit. */
    @NonNull
    public ToolResult withText(@NonNull String text) {
        return new ToolResult(text, error, exitCode);
    }

    @NonNull
    public ToolResult exited(int code) {
        return new ToolResult(text, error, code);
    }

    @NonNull
    public static ToolResult ok(@NonNull String text) {
        return new ToolResult(text, false, null);
    }

    @NonNull
    public static ToolResult error(@NonNull String text) {
        return new ToolResult(text, true, null);
    }
}
