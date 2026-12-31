package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.TaiCallerRequests;
import com.termux.app.assistant.usage.UsageLedger;

import org.json.JSONException;

import java.util.Collections;

/**
 * "What did I miss?": the app picks the notifications and the model writes a line on what waits for the user
 * and one for each app, with nothing else of the chat. What needs no model the app says itself.
 */
final class SummaryAnswer {
    private final AnswerKit kit;
    private final Generation g;
    private final AssistantMissedSource source;

    SummaryAnswer(@NonNull AnswerKit kit, @NonNull Generation g, @NonNull AssistantMissedSource source) {
        this.kit = kit;
        this.g = g;
        this.source = source;
    }

    @NonNull
    AnswerEnd make() {
        AssistantChatStore store = kit.store;
        String modelId = g.modelId;
        Boolean sends = TaiCallerRequests.isRemoteModel(modelId) ? source.sends() : Boolean.TRUE;
        AssistantMissed.Kind own = !source.access() ? AssistantMissed.Kind.NO_ACCESS
            : sends == null ? AssistantMissed.Kind.ASKS : sends ? null : AssistantMissed.Kind.KEPT;
        if (own != null) {
            store.setCard(g.live.messageId(), AssistantMissed.own(own).toJson());
            return says(source.says(own));
        }
        AssistantMissed.Picked picked = source.read(false);
        // Nothing since the last summary: what still stands in the shade, then.
        if (picked.apps.isEmpty()) picked = source.read(true);
        if (picked.apps.isEmpty()) return says(source.saysNone());
        // Unnamed, the request could still find a model of its own, and that one could be online.
        if (modelId == null) return AnswerEnd.failed(AssistantMessage.ERROR_MODEL_NOT_DOWNLOADED);
        AssistantMissed missed = new AssistantMissed(AssistantMissed.Kind.SUMMARY, picked.apps, picked.others);
        // Stored before a word is written: should the process end meanwhile, the chat still knows whose words these are.
        store.setCard(g.live.messageId(), missed.toJson());
        g.live.sumsUp(missed, this::waits);
        String body = request(picked, modelId);
        if (body == null) return AnswerEnd.failed(AssistantMessage.ERROR_OTHER);
        AnswerEnd cut = g.requests.ask(body, UsageLedger.Purpose.MISSED);
        g.live.mood();
        if (cut != null) return cut;
        String wrote = g.live.text();
        if (wrote.trim().isEmpty()) return AnswerEnd.failed(AssistantMessage.ERROR_EMPTY_ANSWER);
        AssistantMissed.Read read = AssistantMissed.read(wrote, missed.apps, true);
        store.setCard(g.live.messageId(), missed.with(read, true).toJson());
        source.told(picked.seen);
        g.live.summedUp();
        return says(read.now == null ? source.saysCount(picked.count) : waits(read));
    }

    /** What the model is asked, and the answer's time begins; null when it cannot be written. */
    @Nullable
    private String request(@NonNull AssistantMissed.Picked picked, @NonNull String modelId) {
        int window = kit.window();
        AssistantMissedPrompt prompt = source.prompt();
        String system = prompt.system();
        String text = prompt.user(AssistantMissed.body(picked, window / 2 - ContextFitter.estimateTokens(system)));
        ContextFitter.Result fit = ContextFitter.fit(Collections.singletonList(new AssistantMessage(0L, g.chatId,
            AssistantMessage.ROLE_USER, text, AssistantMessage.STATE_COMPLETE, null, kit.clock.getAsLong())), window);
        g.live.begins();
        try {
            return GuidedAnswer.body(fit, system, null, modelId).toString();
        } catch (JSONException e) {
            return null;
        }
    }

    /** The summary's one sentence on what waits for the user; empty while it has not come. */
    @NonNull
    private String waits(@NonNull AssistantMissed.Read read) {
        return read.now == null ? "" : read.now.isEmpty() ? source.says(AssistantMissed.Kind.SUMMARY) : read.now;
    }

    /** The answer is the app's own words. */
    @NonNull
    private AnswerEnd says(@NonNull String text) {
        g.live.replace(text);
        return AnswerEnd.complete(null, null);
    }
}
