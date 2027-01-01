package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/** One answer the {@link AssistantEngine} has made: what was asked, which model has it, and all that comes of it. */
final class Generation {
    /** Who makes an answer; each has places of its own. */
    enum Room { PHONE, ONLINE, AGENT }

    final long chatId;
    /** The user text of a send; null for a retry. */
    @Nullable final String userText;
    /** The answer to redo, for a retry; 0 for a send. */
    final long retryMessageId;
    /** The picture files a question is sent with. */
    @NonNull List<File> files = Collections.emptyList();
    /** What it says and does. */
    @NonNull final LiveAnswer live;
    /** What the user sends into it while it is made. */
    @NonNull final SentQuestions sent;
    /** What it asks of its model. */
    @NonNull final AnswerRequests requests;
    /** The model it is answered with, and whether that runs on the phone; set with {@link #placed}. */
    @Nullable String modelId;
    boolean onPhone;
    /** The coding agent whose chat it is, which makes it; null for the Assistant's own. Set before a place is looked for. */
    @Nullable volatile StartedAgent other;
    /** The agents this answer started, by their chats: they stop with it. Guarded by itself. */
    final Set<Long> started = new HashSet<>();
    /** Who started the agent stopped it, and need not be told. */
    volatile boolean quiet;
    /** It has one of the places there are. Guarded by the lock of {@link AnswerTurns}. */
    boolean placed;
    /** The extensions were hashed and loaded for its question: the answer does not do it again. */
    boolean extensionsLoaded;

    private final AssistantChatStore store;

    Generation(long chatId, @Nullable String userText, long retryMessageId, @NonNull AssistantChatStore store, @NonNull LiveAnswer live,
               @NonNull Function<Generation, SentQuestions> sent, @NonNull Function<Generation, AnswerRequests> requests) {
        this.chatId = chatId;
        this.userText = userText;
        this.retryMessageId = retryMessageId;
        this.store = store;
        this.live = live;
        this.sent = sent.apply(this);
        this.requests = requests.apply(this);
    }

    @NonNull
    Room room() {
        return other != null ? Room.AGENT : onPhone ? Room.PHONE : Room.ONLINE;
    }

    /** Keeps one message of an agent's answer with it; a question that was sent into it has reached its model then. */
    void keep(@NonNull JSONObject message) {
        // What an extension added is kept with the answer too, and is no question of the user's.
        if (!SentQuestions.isOne(message)) {
            store.appendAgentStep(chatId, live.messageId(), message.toString());
            return;
        }
        try {
            message.put("_tai_at", live.saidLength());
            message.put("_tai_step", stepsDone());
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        sent.kept(live.messageId(), message);
    }

    int stepsDone() {
        AssistantJob job = live.job();
        return job == null ? 0 : job.steps.size();
    }

    /** The questions sent into it after which it said and did nothing, as they were kept. */
    @NonNull
    List<String> unanswered() {
        List<String> out = new ArrayList<>();
        List<String> kept = store.agentSteps(chatId).get(live.messageId());
        if (kept == null) return out;
        for (String json : kept) {
            try {
                JSONObject step = new JSONObject(json);
                if (SentQuestions.isOne(step) && step.optInt("_tai_at") == live.wordsLength() && step.optInt("_tai_step") == stepsDone()) out.add(json);
            } catch (JSONException e) {
                // A step that cannot be read is none.
            }
        }
        return out;
    }
}
