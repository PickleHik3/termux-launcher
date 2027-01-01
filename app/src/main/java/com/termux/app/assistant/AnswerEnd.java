package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.List;

/** How the making of an answer came out, for {@link AssistantEngine} to end it so. */
final class AnswerEnd {
    /** The user stopped it, or it may not go on. */
    static final AnswerEnd STOPPED = new AnswerEnd(AssistantMessage.STATE_STOPPED, null);

    /** One of the message's states. */
    @NonNull final String state;
    /** What went wrong, or a note to a whole answer. */
    @Nullable final String code;
    /** Of a failed one: the questions sent into it that got no word of an answer, as they were kept with it. They are asked next. */
    @NonNull final List<String> unanswered;

    private AnswerEnd(@NonNull String state, @Nullable String code) {
        this(state, code, Collections.emptyList());
    }

    private AnswerEnd(@NonNull String state, @Nullable String code, @NonNull List<String> unanswered) {
        this.state = state;
        this.code = code;
        this.unanswered = unanswered;
    }

    @NonNull
    static AnswerEnd complete(@Nullable String note) {
        return new AnswerEnd(AssistantMessage.STATE_COMPLETE, note);
    }

    @NonNull
    static AnswerEnd failed(@NonNull String code) {
        return new AnswerEnd(AssistantMessage.STATE_ERROR, code);
    }

    /** It, with {@code questions} to be asked next should it have failed. */
    @NonNull
    AnswerEnd leaving(@NonNull List<String> questions) {
        return state.equals(AssistantMessage.STATE_ERROR) ? new AnswerEnd(state, code, questions) : this;
    }
}
