package com.termux.app.assistant.agent;

import androidx.annotation.NonNull;

/** What a call returns to the model. */
public final class ToolResult {
    @NonNull public final String text;
    /** The call did not do what was asked; the text says why. */
    public final boolean error;

    private ToolResult(@NonNull String text, boolean error) {
        this.text = text;
        this.error = error;
    }

    @NonNull
    public static ToolResult ok(@NonNull String text) {
        return new ToolResult(text, false);
    }

    @NonNull
    public static ToolResult error(@NonNull String text) {
        return new ToolResult(text, true);
    }
}
