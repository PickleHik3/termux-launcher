package com.termux.app.assistant;

import androidx.annotation.NonNull;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Whether a message only asks something. An on-device model gets one request, so the app decides
 * what rides in it: a question carries the guide and no settings, since a small model offered
 * settings answers "I can only change settings" to every question. Anything in doubt is no question
 * here, a message in another language too: it carries its settings, and the guide beside them.
 */
final class AssistantAsk {
    /** Where one thing said ends and the next begins: "it's too bright, could you turn on dark mode?" */
    private static final Pattern CLAUSES = Pattern.compile("[,.;:!?\\n]+\\s*|\\s+(?:and|but|so)\\s+");
    /** What comes before the asking: "hey how do I…", "please, how do I…". */
    private static final Pattern OPENER = Pattern.compile(
        "^(?:(?:hey|hi|hello|ok|okay|so|and|but|also|well|oh|btw|by the way)\\b[ ,.!]*"
            + "|please\\b[ ,]*(?=(?:how|what|why|where|which|who|when)\\b))+");
    private static final Pattern REQUEST = Pattern.compile(
        "^(please|(can|could|would|will) you|(can|could|may) i (have|get)|i('d| would) like|i want|i need|let's)\\b.*");
    /** "Can you tell me how…" and "I want to know why…" ask all the same. */
    private static final Pattern ASKS_TO_BE_TOLD = Pattern.compile(
        ".*\\b(tell me|explain|know|show me) (how|what|why|where|which|who|when|if|about)\\b.*");
    private static final Pattern QUESTION = Pattern.compile(
        "^(how|what|what's|whats|why|where|where's|which|who|who's|when|is|are|does|do|did|can|could|should|"
            + "am|was|were|has|have|tell me|explain|show me how)\\b.*");

    private AssistantAsk() {
    }

    static boolean isQuestion(@NonNull String message) {
        String text = message.trim().toLowerCase(Locale.ROOT).replace('\u2019', '\'').replaceAll("[ \\t]+", " ");
        boolean asks = false;
        for (String part : CLAUSES.split(OPENER.matcher(text).replaceFirst(""))) {
            String clause = OPENER.matcher(part).replaceFirst("");
            if (ASKS_TO_BE_TOLD.matcher(clause).matches()) asks = true;
            else if (REQUEST.matcher(clause).matches()) return false;
            else if (QUESTION.matcher(clause).matches()) asks = true;
        }
        return asks;
    }
}
