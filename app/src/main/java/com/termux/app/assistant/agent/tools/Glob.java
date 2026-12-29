package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;

import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** A shell glob as a pattern, for the tools that match names. */
final class Glob {
    private Glob() {
    }

    /**
     * {@code *} and {@code ?} stay within a name, {@code **} crosses folders, {@code [...]} is one of some
     * characters; with {@code braces}, {@code {a,b}} is either.
     */
    @NonNull
    static Pattern of(@NonNull String glob, boolean braces) {
        StringBuilder regex = new StringBuilder();
        int open = 0;
        for (int i = 0; i < glob.length(); i++) {
            char c = glob.charAt(i);
            if (c == '*') {
                if (i + 1 < glob.length() && glob.charAt(i + 1) == '*') {
                    i++;
                    if (i + 1 < glob.length() && glob.charAt(i + 1) == '/') {
                        i++;
                        regex.append("(?:.*/)?");
                    } else {
                        regex.append(".*");
                    }
                } else {
                    regex.append("[^/]*");
                }
            } else if (c == '?') {
                regex.append("[^/]");
            } else if (c == '[' && glob.indexOf(']', i + 2) > 0) {
                int end = glob.indexOf(']', i + 2);
                String in = glob.substring(i + 1, end);
                boolean not = in.startsWith("!") || in.startsWith("^");
                regex.append(not ? "[^/" : "[").append((not ? in.substring(1) : in).replace("\\", "\\\\").replace("[", "\\[")
                    .replace("&", "\\&")).append(']');
                i = end;
            } else if (braces && c == '{' && glob.indexOf('}', i) > 0) {
                open++;
                regex.append("(?:");
            } else if (c == '}' && open > 0) {
                open--;
                regex.append(')');
            } else if (c == ',' && open > 0) {
                regex.append('|');
            } else {
                if (c == '\\' && i + 1 < glob.length()) c = glob.charAt(++i);
                regex.append(Pattern.quote(String.valueOf(c)));
            }
        }
        try {
            return Pattern.compile(regex.toString());
        } catch (PatternSyntaxException e) {
            // Taken as the words it is.
            return Pattern.compile(Pattern.quote(glob));
        }
    }
}
