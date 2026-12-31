package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.link.CodingAgent;

import java.util.Objects;

/** Who answers in the user's chats when it is a coding agent: which one, with which model, and how hard that thinks (ADR 0098). */
final class AgentPick {
    @NonNull final CodingAgent kind;
    /** In the agent's own words, as {@link com.termux.app.assistant.link.AgentModel} has them; null for the agent's choice. */
    @Nullable final String model, effort;

    AgentPick(@NonNull CodingAgent kind, @Nullable String model, @Nullable String effort) {
        this.kind = kind;
        this.model = model;
        this.effort = effort;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof AgentPick && kind == ((AgentPick) other).kind && Objects.equals(model, ((AgentPick) other).model)
            && Objects.equals(effort, ((AgentPick) other).effort);
    }

    @Override
    public int hashCode() {
        return Objects.hash(kind, model, effort);
    }
}
