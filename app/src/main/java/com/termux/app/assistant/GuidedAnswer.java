package com.termux.app.assistant;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.TaiCallerRequests;
import com.termux.app.assistant.mood.MoodTag;
import com.termux.app.assistant.usage.UsageLedger;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Has a model answer in one request, with what the app looks up for it: a model on the phone, or an online one that takes no
 * tools. Settings it may change and what the guide says ride along with the question.
 */
final class GuidedAnswer {
    private static final String LOG_TAG = "AssistantEngine";

    private final AnswerKit kit;
    private final Generation g;
    private final List<AssistantMessage> stored;
    private final boolean tells;
    @Nullable private final String shown;
    /** A settings turn's: what the model was offered; null for none. */
    @Nullable private AssistantSettingsTurn.Shortlist shortlist;
    @Nullable private SettingsRegistry registry;

    /**
     * @param stored what stands in the chat before the answer
     * @param tells  whether a summary of the notifications in it may be sent on
     * @param shown  what the user's shared terminals show; null for none
     */
    GuidedAnswer(@NonNull AnswerKit kit, @NonNull Generation g, @NonNull List<AssistantMessage> stored, boolean tells, @Nullable String shown) {
        this.kit = kit;
        this.g = g;
        this.stored = stored;
        this.tells = tells;
        this.shown = shown;
    }

    @NonNull
    AnswerEnd make() {
        int window = kit.window();
        String system = null;
        JSONArray tools = null;
        String modelId = g.modelId;
        boolean remote = TaiCallerRequests.isRemoteModel(modelId);
        List<AssistantMessage> history = SentHistory.withoutCards(stored, tells);
        String request = SentHistory.asked(history);
        // An online model that takes no tools gets what an on-device one does, with nothing to call.
        AssistantHelpTurn help = request.isEmpty() ? null : kit.help();
        // Offered settings, a small model answers every question with "I can only change settings".
        boolean onlyAsks = help != null && AssistantAsk.isQuestion(request);
        if (kit.registry != null && !request.isEmpty() && !onlyAsks) {
            lookUp(request);
            if (shortlist != null && !shortlist.offered.isEmpty()) {
                boolean explains = help != null;
                system = remote ? AssistantSettingsTurn.writtenInstructions(shortlist)
                    : explains ? AssistantSettingsTurn.localInstructions(shortlist)
                    : AssistantSettingsTurn.instructions(shortlist);
                tools = AssistantSettingsTurn.tools(shortlist, !explains);
                window = Math.max(window / 2, window - AssistantSettingsTurn.reserveTokens(system, tools));
                if (remote) tools = null;
            }
        }
        boolean settingsTurn = system != null;
        String asksMood = kit.moodLine(modelId);
        if (asksMood != null) {
            system = system == null ? asksMood : system + "\n\n" + asksMood;
            window = Math.max(window / 2, window - asksMood.length() / 3);
        }
        if (!settingsTurn && help != null) {
            system = system == null ? AssistantHelpTurn.LOCAL_INSTRUCTIONS
                : AssistantHelpTurn.LOCAL_INSTRUCTIONS + "\n\n" + system;
            window = Math.max(window / 2, window - AssistantHelpTurn.LOCAL_INSTRUCTIONS.length() / 3);
        }
        String shown = remote ? this.shown : null;
        if (shown != null) system = system == null ? AssistantTerminalTools.SHARED_LOOK : system + "\n\n" + AssistantTerminalTools.SHARED_LOOK;
        if (!history.isEmpty() && history.get(history.size() - 1).isUser()) {
            // A small model gets one request: the best sections ride along with the question,
            // and stay with it, so the chat is sent the same way every later turn.
            String excerpts = help == null ? null : help.excerpts(request,
                AssistantHelpTurn.excerptBudget(window));
            AssistantMessage question = history.get(history.size() - 1);
            if (!Objects.equals(question.guide, excerpts)) {
                kit.store.setGuide(question.id, excerpts);
                question = question.withGuide(excerpts);
            }
            // With this request only: the chat keeps no copy of the user's screen.
            if (shown != null) question = question.withGuide(question.guide == null ? shown : question.guide + "\n\n" + shown);
            history = new ArrayList<>(history);
            history.set(history.size() - 1, question);
        }
        String body;
        try {
            body = body(ContextFitter.fit(history, window), system, tools, modelId).toString();
        } catch (JSONException e) {
            return AnswerEnd.failed(AssistantMessage.ERROR_OTHER);
        }
        g.live.begins();
        AnswerEnd cut = g.requests.ask(body, UsageLedger.Purpose.ANSWER);
        if (cut != null) return cut;
        // The held tag is read and dropped before anything below sees the text.
        MoodTag mood = g.live.mood();
        if (settle()) return AnswerEnd.complete(mood, null);
        if (g.requests.refusedCall() != null) return AnswerEnd.failed(AssistantMessage.ERROR_OTHER);
        return g.live.text().isEmpty() ? AnswerEnd.failed(AssistantMessage.ERROR_EMPTY_ANSWER) : AnswerEnd.complete(mood, null);
    }

    /** Finds the settings the request may be about: from here on the reply may be a change of them. */
    private void lookUp(@NonNull String request) {
        try {
            registry = Objects.requireNonNull(kit.registry).get();
            AssistantSettingsLookup lookup = kit.settings;
            shortlist = lookup != null ? lookup.lookup(registry, request) : AssistantSettingsTurn.lookup(registry, request);
        } catch (RuntimeException e) {
            Log.w(LOG_TAG, "Settings lookup failed: " + e);
            registry = null;
            shortlist = null;
        }
        AssistantSettingsTurn.Shortlist offered = shortlist;
        if (offered == null) return;
        // A settings change written as a line becomes a card; the line itself is not for the user.
        g.live.hides(words -> AssistantSettingsTurn.beginsCallLine(offered, words));
        g.requests.readCalls();
    }

    /**
     * Reads the model's reply as a settings turn: a card for the changes it proposed, its question
     * or words, or "No matching setting". Returns false when the turn was not a settings turn or the
     * answer is just text, which then ends as any answer does. A call the server refused is read
     * from what the model wrote; false when no change or question comes of it.
     */
    private boolean settle() {
        if (shortlist == null || registry == null) return false;
        String refused = g.requests.refusedCall();
        AssistantSettingsTurn.Answer answer = AssistantSettingsTurn.interpret(registry, shortlist,
            refused != null ? refused : g.live.text(), g.requests.calls());
        if (refused != null && answer.changes.isEmpty() && answer.question == null) return false;
        SettingsCard card = AssistantSettingsTurn.card(shortlist, answer);
        String text;
        if (card != null) {
            kit.cards.put(g.live.messageId(), card);
            text = card.summary();
        } else if (answer.question != null) {
            text = answer.question;
        } else if (!answer.text.isEmpty()) {
            text = answer.text;
        } else {
            // No valid call and no words of its own: the model found nothing to change.
            card = SettingsCard.noMatch(SentHistory.asked(kit.store.messages(g.chatId)));
            kit.cards.put(g.live.messageId(), card);
            text = card.summary();
        }
        g.live.replace(text);
        return true;
    }

    /**
     * The request body. It names the model it was written for: what may be in it was decided by whether
     * that one is online.
     */
    @NonNull
    static JSONObject body(@NonNull ContextFitter.Result fit, @Nullable String system,
                           @Nullable JSONArray tools, @Nullable String modelId) throws JSONException {
        JSONArray messages = new JSONArray();
        if (system != null) messages.put(new JSONObject().put("role", "system").put("content", system));
        for (ContextFitter.Sent sent : fit.sent) {
            messages.put(new JSONObject().put("role", sent.role).put("content", sent.text));
        }
        JSONObject body = new JSONObject().putOpt("model", modelId).put("messages", messages).put("stream", true)
            .put("stream_options", new JSONObject().put("include_usage", true));
        if (tools != null) body.put("tools", tools);
        return body;
    }
}
