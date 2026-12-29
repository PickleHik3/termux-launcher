package com.termux.app.assistant.agent.knowledge;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;

/**
 * Whether the user trusts what a folder says. Skills, instructions and templates that lie in a project
 * are orders from whoever wrote it, so they count only once the user said so, as pi has it. Only the
 * app's own pages may call {@link #set}: no tool, command or file of the model's does. It reads and
 * writes the database: never on the main thread.
 */
public final class ProjectTrust {
    public enum Trust {
        /** Nobody has said: nothing of the folder is loaded, and the user may be asked. */
        ASKS,
        TRUSTED,
        UNTRUSTED
    }

    /** Where the decisions are kept, by the folder's whole path. */
    public interface Store {
        @Nullable Boolean projectTrust(@NonNull String folder);

        /** Null forgets the decision. */
        void setProjectTrust(@NonNull String folder, @Nullable Boolean trusted);
    }

    @NonNull private final Store store;

    public ProjectTrust(@NonNull Store store) {
        this.store = store;
    }

    /** What was said of {@code folder}, or else of the nearest folder above it that something was said of. */
    @NonNull
    public Trust of(@NonNull File folder) {
        for (File at = new File(TextFiles.canonical(folder)); at != null; at = at.getParentFile()) {
            Boolean said = store.projectTrust(at.getPath());
            if (said != null) return said ? Trust.TRUSTED : Trust.UNTRUSTED;
        }
        return Trust.ASKS;
    }

    public void set(@NonNull File folder, @NonNull Trust trust) {
        store.setProjectTrust(TextFiles.canonical(folder), trust == Trust.ASKS ? null : trust == Trust.TRUSTED);
    }
}
