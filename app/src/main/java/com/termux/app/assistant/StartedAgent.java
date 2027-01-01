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
    /** How hard it is to think, in the agent's own word; null for the agent's choice. */
    @Nullable final String effort;
    /** The agent's own name for the conversation, to go on with it; null until it has said one. */
    @Nullable final String session;
    /** The chat that started it; 0 for a program in a pane. */
    final long parent;

    StartedAgent(long chatId, @NonNull CodingAgent kind, @NonNull String name, @Nullable String model, @Nullable String effort,
                 @Nullable String session, long parent) {
        this.chatId = chatId;
        this.kind = kind;
        this.name = name;
        this.model = model;
        this.effort = effort;
        this.session = session;
        this.parent = parent;
    }

    /** The one that is to answer in the chat to come. */
    @NonNull
    static StartedAgent toCome(@NonNull AgentPick pick) {
        return own(0L, pick);
    }

    /** The one of chat {@code chatId}, which the user begins. */
    @NonNull
    static StartedAgent own(long chatId, @NonNull AgentPick pick) {
        return new StartedAgent(chatId, pick.kind, "", pick.model, pick.effort, null, 0L);
    }

    /** The same agent and conversation, that answers as {@code pick} says from its next turn on. */
    @NonNull
    StartedAgent with(@NonNull AgentPick pick) {
        return new StartedAgent(chatId, kind, name, pick.model, pick.effort, session, parent);
    }

    @NonNull
    AgentPick pick() {
        return new AgentPick(kind, model, effort);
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
