package com.termux.app.assistant.agent.knowledge;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What stands after a template's command, taken apart and put into the template, as pi does both. */
final class PromptArguments {
    private static final Pattern PLACE = Pattern.compile(
        "\\$\\{(\\d+|ARGUMENTS|@):-([^}]*)\\}|\\$\\{@:(\\d+)(?::(\\d+))?\\}|\\$(ARGUMENTS|@|\\d+)");

    private PromptArguments() {
    }

    /** Words as a shell takes them, but that a quote opens only at the start of one, and one never closed is text. */
    @NonNull
    static List<String> split(@NonNull String text) {
        List<String> out = new ArrayList<>();
        StringBuilder now = new StringBuilder();
        boolean begun = false;
        char quote = 0;
        int opened = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quote != 0) {
                if (c == '\\' && i + 1 < text.length() && text.charAt(i + 1) == quote) {
                    now.append(quote);
                    i++;
                } else if (c == quote) {
                    quote = 0;
                } else {
                    now.append(c);
                }
            } else if ((c == '"' || c == '\'') && !begun) {
                quote = c;
                opened = i;
                begun = true;
            } else if (Character.isWhitespace(c)) {
                if (begun) out.add(now.toString());
                now.setLength(0);
                begun = false;
            } else {
                now.append(c);
                begun = true;
            }
            if (quote != 0 && i == text.length() - 1) {
                // Read again from the quote, which is then a letter like any other.
                quote = 0;
                now.setLength(0);
                now.append(text.charAt(opened));
                i = opened;
            }
        }
        if (begun) out.add(now.toString());
        return out;
    }

    /** {@code template} with its places filled. What is put in is not looked through again. */
    @NonNull
    static String fill(@NonNull String template, @NonNull List<String> args) {
        String all = String.join(" ", args);
        Matcher m = PLACE.matcher(template);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String put;
            if (m.group(1) != null) {
                String value = m.group(1).equals("@") || m.group(1).equals("ARGUMENTS") ? all : at(args, number(m.group(1)) - 1);
                put = value.isEmpty() ? m.group(2) : value;
            } else if (m.group(3) != null) {
                int start = Math.min(args.size(), Math.max(0, number(m.group(3)) - 1));
                int end = m.group(4) == null ? args.size() : (int) Math.min(args.size(), (long) start + number(m.group(4)));
                put = String.join(" ", args.subList(start, end));
            } else {
                put = m.group(5).equals("@") || m.group(5).equals("ARGUMENTS") ? all : at(args, number(m.group(5)) - 1);
            }
            m.appendReplacement(out, Matcher.quoteReplacement(put));
        }
        m.appendTail(out);
        return out.toString();
    }

    private static int number(String digits) {
        return digits.length() > 9 ? Integer.MAX_VALUE : Integer.parseInt(digits);
    }

    private static String at(List<String> args, int i) {
        return i >= 0 && i < args.size() ? args.get(i) : "";
    }
}
