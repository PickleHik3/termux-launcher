package com.termux.app.assistant.link;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;

/** Who an agent works for: it is told what the agent says and does, and decides on each step. All on the turn's thread. */
public interface AgentHost {
    /** What the agent calls this conversation, to go on with it later. */
    void session(@NonNull String id);

    /** More of what it says, as it comes. */
    void says(@NonNull String words);

    void thinks(@NonNull String words);

    /** It is about to do something. */
    void begins(@NonNull String id, @NonNull AgentCall call);

    /** Why it may not, for the agent; null when it may. Asks the user where they are to be asked, and waits for them. */
    @Nullable String refuses(@NonNull String id, @NonNull AgentCall call);

    /** What came of it. {@code exit}: of a command, where it was told. */
    void ends(@NonNull String id, @NonNull String printed, @Nullable Integer exit, boolean failed);

    /** What was sent to it meanwhile, each told once. */
    @NonNull List<String> heard();

    /** The agent has these of what was {@link #heard} now. */
    default void given(@NonNull List<String> texts) {
    }

    /**
     * It takes {@code text} in now, one of what it was {@link #given}: what it says and does from here on may be for that.
     * One that tells this tells it of every one, each when its turn comes, and of the question it was asked too, as "".
     */
    default void taken(@NonNull String text) {
    }

    /** It gave these back: it had no time for them in this turn. */
    default void returned(@NonNull List<String> texts) {
    }
}
