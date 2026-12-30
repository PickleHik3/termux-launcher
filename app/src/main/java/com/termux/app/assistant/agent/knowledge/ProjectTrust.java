package com.termux.app.assistant.agent.knowledge;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.util.Map;
import java.util.TreeMap;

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

        /** Every decision there is, by folder. */
        @NonNull Map<String, Boolean> projectTrusts();
    }

    @NonNull private final Store store;

    public ProjectTrust(@NonNull Store store) {
        this.store = store;
    }

    /** What was said of {@code folder}, or else of the nearest folder above it that something was said of. */
    @NonNull
    public Trust of(@NonNull File folder) {
        return of(folder, null);
    }

    /**
     * The same, with a no said of a folder above {@code project} left out: it was about what that folder says, and
     * nobody has been asked about the project's own.
     */
    @NonNull
    public Trust of(@NonNull File folder, @Nullable File project) {
        String top = project == null ? null : TextFiles.canonical(project);
        boolean above = false;
        for (File at = new File(TextFiles.canonical(folder)); at != null; at = at.getParentFile()) {
            Boolean said = store.projectTrust(at.getPath());
            if (said != null) return said ? Trust.TRUSTED : above ? Trust.ASKS : Trust.UNTRUSTED;
            above |= at.getPath().equals(top);
        }
        return Trust.ASKS;
    }

    public void set(@NonNull File folder, @NonNull Trust trust) {
        store.setProjectTrust(TextFiles.canonical(folder), trust == Trust.ASKS ? null : trust == Trust.TRUSTED);
    }

    /** Every folder something was said of, by its whole path, and whether it is trusted. */
    @NonNull
    public Map<String, Boolean> answers() {
        return new TreeMap<>(store.projectTrusts());
    }

    /** Changes what was said of a folder {@link #answers} gave, or forgets it with {@link Trust#ASKS}. */
    public void change(@NonNull String folder, @NonNull Trust trust) {
        // As it is kept: what the path leads to may be another folder by now.
        store.setProjectTrust(folder, trust == Trust.ASKS ? null : trust == Trust.TRUSTED);
    }
}
