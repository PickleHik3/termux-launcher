package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.link.CodingAgent;

/** A coding agent that works in a chat of its own (ADR 0091), as the store has it. */
final class StartedAgent {
    final long chatId;
    @NonNull final CodingAgent kind;
    /** What who started it calls it. */
    @NonNull final String name;
    /** The user's own name for its model; null for the agent's choice. */
    @Nullable final String model;
    /** The agent's own name for the conversation, to go on with it; null until it has said one. */
    @Nullable final String session;
    /** The chat that started it; 0 for a program in a pane. */
    final long parent;

    StartedAgent(long chatId, @NonNull CodingAgent kind, @NonNull String name, @Nullable String model, @Nullable String session, long parent) {
        this.chatId = chatId;
        this.kind = kind;
        this.name = name;
        this.model = model;
        this.session = session;
        this.parent = parent;
    }

    /** What its chat is called. */
    @NonNull
    static String title(@NonNull CodingAgent kind, @NonNull String name) {
        return kind.title + " · " + name;
    }
}
