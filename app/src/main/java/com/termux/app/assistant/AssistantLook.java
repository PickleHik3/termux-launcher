package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.face.BotDirector.Bearing;

/** What the face shows of an answer: what its model is doing, and how it went where the model says no mood. */
final class AssistantLook {

    private AssistantLook() {
    }

    /** While it is written: {@code job} is what it has done so far, {@code length} how long its words are. */
    @NonNull
    static Bearing during(@Nullable AssistantJob job, int length) {
        AssistantJob.Step last = job == null ? null : job.last();
        if (last == null) return length > 0 ? Bearing.ANSWER : Bearing.PONDER;
        if (last.state == AssistantJob.State.ASKING) return Bearing.ASK;
        if (last.state == AssistantJob.State.RUNNING) return Bearing.WORK;
        // The words before a step were said before it: only new ones are the answer again.
        if (length > Math.max(0, last.at)) return Bearing.ANSWER;
        return last.failed() ? Bearing.CONCERN : Bearing.PONDER;
    }

    /** Once it is there: a piece of work that went well is worth more than words. */
    @NonNull
    static Bearing after(@Nullable AssistantJob job) {
        AssistantJob.Step last = job == null ? null : job.last();
        return last != null && last.state == AssistantJob.State.DONE && !last.failed() ? Bearing.GLAD : Bearing.CONTENT;
    }
}
