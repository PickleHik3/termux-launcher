package com.termux.app.assistant.agent.knowledge;

import androidx.annotation.NonNull;

/** One skill: what the model is told of it, and the file it reads when the task calls for it. */
public final class Skill {
    @NonNull public final String name;
    @NonNull public final String description;
    /** The whole path of its {@code SKILL.md}. */
    @NonNull public final String path;
    /** False for one with {@code disable-model-invocation}: only its command brings it in. */
    public final boolean offered;
    /** Whether it lies in a project, not in the user's own folders. */
    public final boolean ofProject;

    Skill(@NonNull String name, @NonNull String description, @NonNull String path, boolean offered, boolean ofProject) {
        this.name = name;
        this.description = description;
        this.path = path;
        this.offered = offered;
        this.ofProject = ofProject;
    }
}
