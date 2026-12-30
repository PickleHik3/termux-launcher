package com.termux.app.assistant;

import androidx.annotation.NonNull;

/** The commands of a shell's code block, as they are copied and as they are typed in a terminal. */
final class AssistantCommand {

    private static final String PROMPT = "$ ";

    private AssistantCommand() {
    }

    /** As written, without the prompts when every line has one. */
    @NonNull
    static String copied(@NonNull String code) {
        String[] lines = code.split("\n", -1);
        for (String line : lines) if (!line.trim().isEmpty() && !line.startsWith(PROMPT)) return code;
        StringBuilder out = new StringBuilder();
        for (String line : lines) out.append(out.length() == 0 ? "" : "\n").append(line.startsWith(PROMPT) ? line.substring(2) : line);
        return out.toString();
    }

    /**
     * What a shell takes: of lines with prompts those alone, as the others are what came of them; no empty lines and none
     * that are only a comment, which not every shell knows at its prompt; and no Enter after the last. A text that a
     * command reads from the lines under it stays whole, and so does one that is nothing but comments.
     */
    @NonNull
    static String typed(@NonNull String code) {
        StringBuilder clean = new StringBuilder();
        for (int i = 0; i < code.length(); i++) {
            char c = code.charAt(i);
            // Nothing that is not seen, and that a terminal would take for a key.
            if (c == '\n' || c == '\t' || !Character.isISOControl(c)) clean.append(c);
        }
        String[] lines = clean.toString().split("\n");
        boolean prompts = false;
        for (String line : lines) prompts |= line.startsWith(PROMPT);
        boolean whole = !prompts && clean.indexOf("<<") >= 0;
        StringBuilder out = new StringBuilder();
        for (String line : lines) {
            if (prompts && !line.startsWith(PROMPT)) continue;
            String said = prompts ? line.substring(2) : line;
            if (!whole && (said.trim().isEmpty() || said.trim().startsWith("#"))) continue;
            if (out.length() > 0) out.append('\n');
            out.append(said);
        }
        if (out.length() == 0) out.append(clean);
        int end = out.length();
        while (end > 0 && Character.isWhitespace(out.charAt(end - 1))) end--;
        return out.substring(0, end);
    }
}
