package com.termux.app.assistant.agent.knowledge;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** A {@code /name} the user can type: a template, a skill, or what an extension adds. */
public final class AgentCommand {
    /** What the model is given in place of what was typed. */
    public interface Expansion {
        /** {@code args}: what stood after the name, as typed. Null to leave the text as the user wrote it. */
        @Nullable String expand(@NonNull String args);
    }

    /** Without the slash. */
    @NonNull public final String name;
    @NonNull public final String description;
    /** "user", "project", "skill", or what an extension calls itself. */
    @NonNull public final String source;
    /** As a template's {@code argument-hint} has it, or null. */
    @Nullable public final String argumentHint;
    @NonNull final Expansion expansion;

    public AgentCommand(@NonNull String name, @NonNull String description, @NonNull String source,
                        @Nullable String argumentHint, @NonNull Expansion expansion) {
        this.name = name;
        this.description = description;
        this.source = source;
        this.argumentHint = argumentHint;
        this.expansion = expansion;
    }
}
