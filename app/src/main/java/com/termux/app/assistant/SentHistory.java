package com.termux.app.assistant;

import androidx.annotation.NonNull;

import com.termux.app.assistant.agent.AgentTranscript;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** What of a chat its model is sent: cards become words or stay out, and what tells of notifications goes only where that may. */
final class SentHistory {
    /** On the mark of a summary made while the notifications might not go: they are no part of it. */
    private static final String WITHOUT_NOTIFICATIONS = "_tai_without_notifications";

    private SentHistory() {
    }

    /**
     * A settings card is not sent back to the model: an applied one becomes the one line saying what
     * was applied, any other card leaves its answer and the request before it out. A summary of the
     * notifications is told with its lines, or left out as well where they may not go ({@code notifications}).
     */
    @NonNull
    static List<AssistantMessage> withoutCards(@NonNull List<AssistantMessage> history, boolean notifications) {
        List<AssistantMessage> out = null;
        for (int i = 0; i < history.size(); i++) {
            AssistantMessage m = history.get(i);
            boolean summed = !m.isUser() && AssistantMissed.isCard(m.card);
            AssistantMissed missed = summed ? m.missed() : null;
            SettingsCard card = m.isUser() || summed ? null : SettingsCard.fromJson(m.card);
            if (card == null && !summed) {
                if (out != null) out.add(m);
                continue;
            }
            if (out == null) out = new ArrayList<>(history.subList(0, i));
            String note = card != null ? card.note() : missed != null && notifications ? missed.told(m.text) : null;
            if (note != null) {
                out.add(new AssistantMessage(m.id, m.chatId, m.role, note, m.state, m.errorCode, m.createdMs));
            } else if (!out.isEmpty() && out.get(out.size() - 1).isUser()) {
                // Nothing is sent for the card, so its request goes too: turns keep alternating.
                out.remove(out.size() - 1);
            }
        }
        return out == null ? history : out;
    }

    /** What the user asked last; "" for nothing. */
    @NonNull
    static String asked(@NonNull List<AssistantMessage> history) {
        for (int i = history.size() - 1; i >= 0; i--) {
            if (history.get(i).isUser()) return history.get(i).text;
        }
        return "";
    }

    /** The chat as an agent's model is sent it; {@code steps} are what its answers did ({@link AssistantChatStore#agentSteps}). */
    @NonNull
    static AgentTranscript transcript(@NonNull List<AssistantMessage> stored, @NonNull Map<Long, List<String>> steps, boolean notifications) {
        Map<Long, List<String>> sent = sendable(stored, steps, notifications);
        List<AssistantMessage> plain = new ArrayList<>(stored.size());
        for (AssistantMessage m : stored) {
            // An agent's answer is sent as what it did, whatever became of its card; any other card as before.
            plain.add(m.card != null && AssistantAgentTurn.worked(sent.get(m.id))
                ? new AssistantMessage(m.id, m.chatId, m.role, m.text, m.state, m.errorCode, m.createdMs) : m);
        }
        return AssistantAgentTurn.transcript(withoutCards(plain, notifications), sent);
    }

    /**
     * {@code steps} without the summaries that may tell of notifications, where those may not go: the ones made after a card
     * of them was in the chat, unless made without it. What they stood for is sent again, the card left out.
     */
    @NonNull
    private static Map<Long, List<String>> sendable(@NonNull List<AssistantMessage> stored, @NonNull Map<Long, List<String>> steps,
                                                    boolean notifications) {
        long card = Long.MAX_VALUE;
        for (AssistantMessage m : stored) if (!notifications && AssistantMissed.isCard(m.card)) card = Math.min(card, m.id);
        if (card == Long.MAX_VALUE) return steps;
        Map<Long, List<String>> out = new HashMap<>(steps);
        for (Map.Entry<Long, List<String>> answer : out.entrySet()) {
            if (answer.getKey() < card) continue;
            List<String> kept = new ArrayList<>(answer.getValue());
            kept.removeIf(SentHistory::mayTellNotifications);
            answer.setValue(kept);
        }
        return out;
    }

    private static boolean mayTellNotifications(@NonNull String step) {
        try {
            JSONObject kept = new JSONObject(step);
            return AgentTranscript.isSummaryMark(kept) && !kept.has(WITHOUT_NOTIFICATIONS);
        } catch (JSONException e) {
            return false;
        }
    }

    /** A step made while the notifications might not go: when it is a summary of the chat, that is noted on it. */
    static void madeWithoutNotifications(@NonNull JSONObject step) {
        if (!AgentTranscript.isSummaryMark(step)) return;
        try {
            step.put(WITHOUT_NOTIFICATIONS, true);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }
}
