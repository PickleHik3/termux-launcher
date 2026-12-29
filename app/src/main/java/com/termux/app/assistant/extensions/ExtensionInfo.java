package com.termux.app.assistant.extensions;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.util.Collections;
import java.util.List;

/** One extension that was found, as a page lists it. */
@Keep
public final class ExtensionInfo {
    public enum Kind {
        /** A file or folder of {@code ~/.assistant/extensions}. */
        ASSISTANT,
        /** One of pi's own, in {@code ~/.pi/agent/extensions}. */
        PI,
        /** A package installed into the Assistant's folder. */
        PACKAGE,
        /** The MCP servers of {@code ~/.assistant/mcp.json}: they run commands, so they are enabled like code. */
        MCP
    }

    /** What it is enabled by: the file or folder. */
    @NonNull public final File path;
    @NonNull public final Kind kind;
    @NonNull public final String name;
    /** The files the host loads; empty for MCP. */
    @NonNull public final List<File> entries;
    public final boolean enabled;
    /** It was enabled, its files changed since, and it was switched off. */
    public final boolean changed;
    /** Why it did not load, the last time it was tried; null for nothing. */
    @Nullable public final String error;

    ExtensionInfo(@NonNull File path, @NonNull Kind kind, @NonNull String name, @NonNull List<File> entries,
                  boolean enabled, boolean changed, @Nullable String error) {
        this.path = path;
        this.kind = kind;
        this.name = name;
        this.entries = Collections.unmodifiableList(entries);
        this.enabled = enabled;
        this.changed = changed;
        this.error = error;
    }

    @NonNull
    ExtensionInfo with(boolean enabled, boolean changed, @Nullable String error) {
        return new ExtensionInfo(path, kind, name, entries, enabled, changed, error);
    }
}
