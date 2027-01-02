package com.termux.app.tiling;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.page.PaneKind;

/** What to open: a pane's kind and what it is restored from. */
public final class PaneSpec {

    @NonNull final PaneKind kind;
    @Nullable final String name;
    @Nullable final String workingDirectory;
    @Nullable final String appId;

    private PaneSpec(@NonNull PaneKind kind, @Nullable String name,
                       @Nullable String workingDirectory, @Nullable String appId) {
        this.kind = kind;
        this.name = name;
        this.workingDirectory = workingDirectory;
        this.appId = appId;
    }

    /** A shell starting in {@code workingDirectory} (null: the home directory). */
    @NonNull
    public static PaneSpec shell(@Nullable String workingDirectory) {
        return new PaneSpec(PaneKind.SHELL, null, workingDirectory, null);
    }

    /** A Linux app, known by its app id. */
    @NonNull
    public static PaneSpec linuxApp(@NonNull String appId, @Nullable String name) {
        return new PaneSpec(PaneKind.LINUX_APP, name, null, appId);
    }

    @NonNull
    public static PaneSpec display() {
        return new PaneSpec(PaneKind.DISPLAY, null, null, null);
    }

    @NonNull
    public static PaneSpec assistant() {
        return new PaneSpec(PaneKind.ASSISTANT, null, null, null);
    }
}
