package com.termux.app.assistant;

import androidx.annotation.NonNull;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Whether a message asks something or asks for something. An on-device model gets one request, so
 * the app decides what rides in it: a question carries the guide and no settings, since a small
 * model offered settings answers "I can only change settings" to every question.
 */
final class AssistantAsk {
    /** "Can you make the text bigger?" is a request, whatever mark ends it. */
    private static final Pattern REQUEST = Pattern.compile(
        "^(please|(can|could|would|will) you|i('d| would) like|i want|i need|let's)\\b.*");
    private static final Pattern QUESTION = Pattern.compile(
        "^(how|what|what's|whats|why|where|where's|which|who|who's|when|is|are|does|do|did|can|could|should|"
            + "am|was|were|has|have|tell me|explain|show me how|help me)\\b.*");

    private AssistantAsk() {
    }

    static boolean isQuestion(@NonNull String message) {
        String text = message.trim().toLowerCase(Locale.ROOT).replace('\u2019', '\'')
            .replaceAll("\\s+", " ").replaceFirst("^(hey|hi|hello|ok|okay|so|and|but)[, ]+", "");
        if (REQUEST.matcher(text).matches()) {
            // "Can you tell me how…", "I want to know why…" ask all the same.
            return text.matches(".*\\b(tell me|explain|know|show me) (how|what|why|where|which|who|when|if|about)\\b.*");
        }
        return QUESTION.matcher(text).matches() || text.endsWith("?");
    }
}
