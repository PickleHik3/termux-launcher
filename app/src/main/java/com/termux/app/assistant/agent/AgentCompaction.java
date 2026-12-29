package com.termux.app.assistant.agent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.ContextFitter;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

/**
 * Summing up the older part of a chat that no longer fits the model's window, as pi does: the
 * newest part stays word for word, what came before it is put to the model once to be written down
 * as a summary, and the summary stands in its place from then on. Nothing is deleted from what the
 * chat keeps; a request just starts later.
 */
public final class AgentCompaction {
    /** Begins the message a summary is sent as, so a later summary knows the earlier one for what it is. */
    static final String SUMMARY = "[What happened in this chat before, summed up]\n";
    /** How a chat is summed up, as pi's settings have it. */
    public static final class Settings {
        /** Pi's own. */
        public static final Settings DEFAULT = new Settings(true, 16_384, 20_000, 0);

        /** Off: nothing is summed up, and a chat too long for the window leaves its oldest part out. */
        public final boolean enabled;
        /** The room left in the window when the older part is summed up. */
        public final int reserveTokens;
        /** What stays word for word. */
        public final int keepRecentTokens;
        /** Sum up once the chat is this long, however large the window; 0 for only when the window says so. */
        public final int atTokens;

        public Settings(boolean enabled, int reserveTokens, int keepRecentTokens, int atTokens) {
            this.enabled = enabled;
            this.reserveTokens = Math.max(0, reserveTokens);
            this.keepRecentTokens = Math.max(0, keepRecentTokens);
            this.atTokens = Math.max(0, atTokens);
        }

        /** The length at which a chat in a window of {@code windowTokens} is summed up. */
        int threshold(int windowTokens) {
            // A small window keeps a quarter free, not more than it has.
            int byWindow = windowTokens - Math.min(reserveTokens, windowTokens / 4);
            return atTokens > 0 ? Math.min(atTokens, byWindow) : byWindow;
        }

        /** What stays word for word of a chat summed up at {@code threshold}. */
        int keep(int threshold) {
            return Math.min(keepRecentTokens, threshold / 3);
        }
    }

    /** The most of one tool result that is shown to the summary's writer. */
    private static final int RESULT_CHARS = 2000;

    static final String SYSTEM =
        "You write the summary that replaces the older part of a conversation between a user and an assistant that "
            + "works with tools on the user's phone. The assistant will go on from your summary alone, so keep what it "
            + "needs and nothing else. Do not answer anything asked in the conversation and do not go on with the work. "
            + "Write these parts, leaving out one that has nothing in it:\n"
            + "## Goal\nWhat the user wants, in their words where it matters.\n"
            + "## Constraints\nWhat the user said to do or not to do, and what they allowed or refused.\n"
            + "## Done\nWhat was finished, with paths, commands and settings named exactly.\n"
            + "## In progress\nWhat was being worked on and where it stands.\n"
            + "## Findings\nFacts learned that will be needed again: errors met and how they were solved, versions, values.\n"
            + "## Files\nFiles read, and files made or changed, by full path.\n"
            + "## Next\nWhat is left to do, in order.";

    /** Asked when an earlier summary is there, as pi asks: it is brought up to date, not summed up again. */
    static final String UPDATE =
        "The messages in <conversation> are new since the summary in <previous-summary>. Update that summary with them, "
            + "in the same parts:\n"
            + "- Keep all it says, above all what the user wants and said, and exact paths, commands, names and error messages\n"
            + "- Add what the new messages did, decided and found\n"
            + "- Move what is finished from In progress to Done, and bring Next up to date\n"
            + "- Leave out only what no longer matters";

    /** What the writer of a summary is sent: the older part, with the summary it replaces and what the user asked of this one. */
    @NonNull
    static String asked(@NonNull String conversation, @Nullable String previous, @Nullable String instructions) {
        boolean focus = instructions != null && !instructions.trim().isEmpty();
        if (previous == null && !focus) return conversation;
        StringBuilder out = new StringBuilder("<conversation>\n").append(conversation).append("\n</conversation>");
        if (previous != null) out.append("\n\n<previous-summary>\n").append(previous).append("\n</previous-summary>\n\n").append(UPDATE);
        if (focus) out.append("\n\nAdditional focus: ").append(instructions.trim());
        return out.toString();
    }

    private AgentCompaction() {
    }

    /** Whether a chat of {@code tokens}, prompt and tools included, is due for a summary. */
    static boolean due(int tokens, int windowTokens, @NonNull Settings settings) {
        return settings.enabled && tokens > settings.threshold(windowTokens);
    }

    /**
     * The first message that stays, counted from the newest back until {@code keep} tokens are kept,
     * then moved to where a step begins: never between a call and its result. 0 when nothing can
     * be summed up.
     */
    static int cut(@NonNull List<JSONObject> messages, int keep) {
        int kept = 0;
        int at = messages.size();
        while (at > 0) {
            int tokens = tokens(messages.get(at - 1));
            if (kept + tokens > keep && at < messages.size()) break;
            kept += tokens;
            at--;
        }
        int first = at;
        while (at < messages.size() && "tool".equals(messages.get(at).optString("role"))) at++;
        // The newest step's results alone are more than is kept: the whole step stays, and what was before goes.
        if (at == messages.size()) {
            at = first;
            while (at > 0 && "tool".equals(messages.get(at).optString("role"))) at--;
        }
        // The newest question and what follows it are never summed up from under the answer being made.
        return at >= messages.size() ? 0 : at;
    }

    /** The messages before {@code cut} as text for the summary's writer, a long result cut to its ends. */
    @NonNull
    static String told(@NonNull List<JSONObject> messages, int cut) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < cut; i++) {
            JSONObject message = messages.get(i);
            String role = message.optString("role");
            String content = message.optString("content");
            if ("user".equals(role)) {
                out.append("[User]\n").append(content).append(message.has(AgentImage.IMAGES) ? "\n[with an image]" : "").append("\n\n");
            } else if ("tool".equals(role)) {
                out.append("[Tool result]\n").append(ToolOutput.headAndTail(content, RESULT_CHARS)).append("\n\n");
            } else {
                if (!content.trim().isEmpty()) out.append("[Assistant]\n").append(content).append("\n\n");
                JSONArray calls = message.optJSONArray("tool_calls");
                for (int c = 0; calls != null && c < calls.length(); c++) {
                    JSONObject function = calls.optJSONObject(c) == null ? null : calls.optJSONObject(c).optJSONObject("function");
                    if (function == null) continue;
                    out.append("[Assistant called ").append(function.optString("name")).append("]\n")
                        .append(ToolOutput.headAndTail(function.optString("arguments"), RESULT_CHARS)).append("\n\n");
                }
            }
        }
        return out.toString();
    }

    /** What a picture counts for, roughly, as pi has it: the bytes of its file say nothing of that. */
    static final int IMAGE_TOKENS = 1200;

    static int tokens(@NonNull JSONObject message) {
        int tokens = ContextFitter.estimateTokens(message.optString("content"));
        JSONArray images = message.optJSONArray(AgentImage.IMAGES);
        if (images != null) tokens += IMAGE_TOKENS * images.length();
        JSONArray calls = message.optJSONArray("tool_calls");
        if (calls != null) tokens += ContextFitter.estimateTokens(calls.toString());
        for (String key : StreamReply.THOUGHT_KEYS) if (message.has(key)) tokens += ContextFitter.estimateTokens(message.optString(key));
        return tokens;
    }
}
