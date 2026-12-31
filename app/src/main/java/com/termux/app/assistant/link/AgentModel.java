package com.termux.app.assistant.link;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A model a coding agent can answer with. */
public final class AgentModel {
    /** What the agent is given to answer with it. */
    @NonNull public final String id;
    /** The agent's own name for it; "" when it gives none. */
    @NonNull public final String name;
    /** How hard it can be told to think, in the agent's words, the least first; empty where there is no choice. */
    @NonNull public final List<String> efforts;

    public AgentModel(@NonNull String id, @NonNull String name, @NonNull List<String> efforts) {
        this.id = id;
        this.name = name;
        this.efforts = Collections.unmodifiableList(new ArrayList<>(efforts));
    }

    @NonNull
    public AgentModel named(@NonNull String name) {
        return new AgentModel(id, name, efforts);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof AgentModel && id.equals(((AgentModel) other).id) && name.equals(((AgentModel) other).name)
            && efforts.equals(((AgentModel) other).efforts);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }
}
