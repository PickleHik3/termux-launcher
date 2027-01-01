package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;


/** How the making of an answer came out, for {@link AssistantEngine} to end it so. */
final class AnswerEnd {
    /** The user stopped it, or it may not go on. */
    static final AnswerEnd STOPPED = new AnswerEnd(AssistantMessage.STATE_STOPPED, null);

    /** One of the message's states. */
    @NonNull final String state;
    /** What went wrong, or a note to a whole answer. */
    @Nullable final String code;

    private AnswerEnd(@NonNull String state, @Nullable String code) {
        this.state = state;
        this.code = code;
    }

    @NonNull
    static AnswerEnd complete(@Nullable String note) {
        return new AnswerEnd(AssistantMessage.STATE_COMPLETE, note);
    }

    @NonNull
    static AnswerEnd failed(@NonNull String code) {
        return new AnswerEnd(AssistantMessage.STATE_ERROR, code);
    }
}
