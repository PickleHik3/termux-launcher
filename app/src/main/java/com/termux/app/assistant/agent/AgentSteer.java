package com.termux.app.assistant.agent;

import androidx.annotation.NonNull;

import java.util.List;

/** A question the user sent into the answer being made. */
public final class AgentSteer {
    /** What the model is told: a command expanded, anything else as typed. */
    @NonNull public final String text;
    /** What the user typed, which the chat keeps. */
    @NonNull public final String typed;
    @NonNull public final List<AgentImage> images;

    public AgentSteer(@NonNull String text, @NonNull String typed, @NonNull List<AgentImage> images) {
        this.text = text;
        this.typed = typed;
        this.images = images;
    }
}
