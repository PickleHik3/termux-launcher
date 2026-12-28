package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A command and the Python written into it, with {@code -c} or as lines after {@code <<}, apart: the one is no shell for the other. */
final class InlinePython {
    private static final Pattern LINES = Pattern.compile("<<-?[ \\t]*(['\"]?)(\\w+)\\1([^\\n]*)\\n");
    private static final Pattern GIVEN = Pattern.compile("\\bpython[0-9.]*[ \\t]+(?:-[a-zA-Z]+[ \\t]+)*-c[ \\t]*(['\"])");
    private static final Pattern RUNS = Pattern.compile("\\bpython[0-9.]*(?=[ \\t;&|)<]|$)|\\./[^\\s;&|]+\\.py\\b", Pattern.MULTILINE);

    /** The command without them. */
    @NonNull final String around;
    /** The programs it runs. */
    @NonNull final List<String> programs;

    private InlinePython(String around, List<String> programs) {
        this.around = around;
        this.programs = programs;
    }

    @NonNull
    static InlinePython in(@NonNull String command) {
        if (!command.contains("python") && !command.contains(".py")) return new InlinePython(command, new ArrayList<>());
        List<String> programs = new ArrayList<>();
        StringBuilder around = new StringBuilder();
        int from = 0;
        for (Matcher lines = LINES.matcher(command); lines.find(from); ) {
            String before = command.substring(command.lastIndexOf('\n', lines.start()) + 1, lines.start()) + lines.group(3);
            int end = end(command, lines.end(), lines.group(2));
            around.append(command, from, lines.start()).append(lines.group(3)).append('\n');
            if (before.contains("python") || before.matches(".*\\.py\\b.*")) programs.add(command.substring(lines.end(), end));
            else around.append(command, lines.end(), end).append('\n');
            // The word that ends them is no command either.
            from = end >= command.length() ? end : command.indexOf(lines.group(2), end) + lines.group(2).length();
        }
        around.append(command, from, command.length());
        String rest = given(around.toString(), programs);
        // One that is only written down is judged when it runs.
        if (!RUNS.matcher(rest).find()) programs.clear();
        return new InlinePython(rest, programs);
    }

    /** Where the lines end: at the line that is {@code word} alone, or with the command. */
    private static int end(String command, int from, String word) {
        for (int at = from; at < command.length(); ) {
            int stop = command.indexOf('\n', at);
            if (stop < 0) stop = command.length();
            if (command.substring(at, stop).trim().equals(word)) return at;
            at = stop + 1;
        }
        return command.length();
    }

    /** Takes out what stands after {@code -c}. */
    private static String given(String command, List<String> programs) {
        StringBuilder around = new StringBuilder();
        int from = 0;
        for (Matcher given = GIVEN.matcher(command); given.find(from); ) {
            char quote = given.group(1).charAt(0);
            StringBuilder program = new StringBuilder();
            int at = given.end();
            for (; at < command.length(); at++) {
                char c = command.charAt(at);
                if (quote == '\'' && command.startsWith("'\\''", at)) {
                    program.append('\'');
                    at += 3;
                } else if (quote == '"' && c == '\\' && at + 1 < command.length() && "\"\\$`".indexOf(command.charAt(at + 1)) >= 0) {
                    program.append(command.charAt(++at));
                } else if (c == quote) {
                    break;
                } else {
                    program.append(c);
                }
            }
            programs.add(program.toString());
            around.append(command, from, given.start(1));
            from = Math.min(command.length(), at + 1);
        }
        return around.append(command, from, command.length()).toString();
    }
}
