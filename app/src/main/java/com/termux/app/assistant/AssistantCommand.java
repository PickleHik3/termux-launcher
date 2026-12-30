package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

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
     * that are only a comment, which not every shell knows at its prompt; and no Enter after the last. The lines a command
     * goes on in, after a backslash, in quotes or as the text it reads, stay as they are. One that is nothing but comments
     * stays whole.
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
        StringBuilder out = new StringBuilder();
        Reading reading = new Reading();
        for (String line : lines) {
            String said = line;
            if (!reading.goesOn()) {
                if (prompts && !line.startsWith(PROMPT)) continue;
                if (prompts) said = line.substring(PROMPT.length());
                if (said.trim().isEmpty() || said.trim().startsWith("#")) continue;
            }
            if (out.length() > 0) out.append('\n');
            out.append(said);
            reading.line(said);
        }
        if (out.length() == 0) out.append(clean);
        int end = out.length();
        while (end > 0 && Character.isWhitespace(out.charAt(end - 1))) end--;
        return out.substring(0, end);
    }

    /** Whether a command is done at the end of a line, as a shell would see it. */
    private static final class Reading {
        /** The quote that is open, 0 for none. */
        private char quote;
        private boolean backslash;
        /** The word that ends the text a command reads; null for none. */
        @Nullable private String until;

        boolean goesOn() {
            return quote != 0 || backslash || until != null;
        }

        void line(@NonNull String line) {
            if (until != null) {
                if (line.trim().equals(until)) until = null;
                return;
            }
            backslash = false;
            String reads = null;
            for (int i = 0; i < line.length(); i++) {
                char c = line.charAt(i);
                if (quote == '\'') {
                    if (c == quote) quote = 0;
                } else if (c == '\\') {
                    backslash = i == line.length() - 1;
                    i++;
                } else if (quote != 0) {
                    if (c == quote) quote = 0;
                } else if (c == '\'' || c == '"') {
                    quote = c;
                } else if (c == '#' && (i == 0 || Character.isWhitespace(line.charAt(i - 1)))) {
                    break;
                } else if (line.startsWith("<<<", i)) {
                    i += 2;
                } else if (line.startsWith("<<", i)) {
                    int from = i + 2;
                    while (from < line.length() && (line.charAt(from) == '-' || line.charAt(from) == ' ')) from++;
                    int to = from;
                    while (to < line.length() && !Character.isWhitespace(line.charAt(to)) && ";|&<>)".indexOf(line.charAt(to)) < 0) to++;
                    String word = line.substring(from, to).replace("'", "").replace("\"", "").replace("\\", "");
                    if (!word.isEmpty()) reads = word;
                    i = Math.max(i + 1, to - 1);
                }
            }
            if (quote == 0) until = reads;
        }
    }
}
