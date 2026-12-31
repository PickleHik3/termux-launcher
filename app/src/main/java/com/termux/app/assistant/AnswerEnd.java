package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.mood.MoodTag;

/** How the making of an answer came out, for {@link AssistantEngine} to end it so. */
final class AnswerEnd {
    /** The user stopped it, or it may not go on. */
    static final AnswerEnd STOPPED = new AnswerEnd(AssistantMessage.STATE_STOPPED, null, null);

    /** One of the message's states. */
    @NonNull final String state;
    /** What went wrong, or a note to a whole answer. */
    @Nullable final String code;
    /** The mood its model gave; null where it was not looked for. */
    @Nullable final MoodTag mood;

    private AnswerEnd(@NonNull String state, @Nullable String code, @Nullable MoodTag mood) {
        this.state = state;
        this.code = code;
        this.mood = mood;
    }

    @NonNull
    static AnswerEnd complete(@Nullable MoodTag mood, @Nullable String note) {
        return new AnswerEnd(AssistantMessage.STATE_COMPLETE, note, mood);
    }

    @NonNull
    static AnswerEnd failed(@NonNull String code) {
        return new AnswerEnd(AssistantMessage.STATE_ERROR, code, null);
    }
}
