package com.termux.app.assistant.agent;

import androidx.annotation.NonNull;

import java.util.List;

/** A question the user sent into the answer being made. */
public final class AgentSteer {
    @NonNull public final String text;
    @NonNull public final List<AgentImage> images;

    public AgentSteer(@NonNull String text, @NonNull List<AgentImage> images) {
        this.text = text;
        this.images = images;
    }
}
