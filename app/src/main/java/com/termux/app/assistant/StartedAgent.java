package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.link.CodingAgent;

/** A coding agent that works in a chat of its own (ADR 0091), as the store has it; or that the user talks with themselves (ADR 0094). */
final class StartedAgent {
    final long chatId;
    @NonNull final CodingAgent kind;
    /** What who started it calls it; "" for one the user talks with themselves. */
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

    /** The one that is to answer in the chat to come. */
    @NonNull
    static StartedAgent toCome(@NonNull CodingAgent kind) {
        return new StartedAgent(0L, kind, "", null, null, 0L);
    }

    /** The user chose it to talk with: nobody gave it work, and its chat is one like any other. */
    boolean usersOwn() {
        return name.isEmpty();
    }

    /** What its chat is called, and it in a question. */
    @NonNull
    static String title(@NonNull CodingAgent kind, @NonNull String name) {
        return name.isEmpty() ? kind.title : kind.title + " · " + name;
    }
}
