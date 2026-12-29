package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.HashSet;
import java.util.Set;

/**
 * Where the program is that {@code node}, {@code perl} and their like are told to run: written out after an option, in
 * a file, or in what they are given to read. The words are gone through from the left as the language does it, so that
 * a file the program only works on is never taken for the program.
 */
final class ForeignProgram {
    /** Options that take the word after them, which is then no program. */
    private static final Set<String> NODE_TAKES = CommandRisk.set("-r", "--require", "--import", "--loader", "--experimental-loader", "-C",
        "--conditions", "--env-file", "--title", "--preload", "--config", "-c", "--import-map", "--cwd", "--input-type", "--ext");

    /** The program as it is written out; empty for none. */
    @NonNull final StringBuilder written = new StringBuilder();
    /** The file it is in, or null. */
    @Nullable String file;
    /** It comes from what the language is given to read. */
    boolean read;
    /** The words that hold what is {@link #written}. */
    @NonNull final Set<Integer> held = new HashSet<>();

    ForeignProgram(@NonNull String language, @NonNull String[] words) {
        boolean said = language.matches("node|bun|deno") ? script(language, words) : clusters(language, words);
        // Nothing names one: it is read.
        read |= !said;
    }

    /** {@code node}, {@code bun} and {@code deno}, whose options are words. True when one was found. */
    private boolean script(String language, String[] words) {
        boolean evaluates = false, sub = !language.equals("node");
        for (int i = 0; i < words.length; i++) {
            String word = words[i];
            if (isInput(word)) return read = true;
            if (!evaluates && word.matches("-e|-p|-pe|--eval|--print")) {
                if (i + 1 < words.length) written.append(words[i + 1]);
                held.add(i + 1);
                return true;
            }
            if (!evaluates && word.matches("(?s)--(eval|print)=.*")) {
                written.append(word.substring(word.indexOf('=') + 1));
                held.add(i);
                return true;
            }
            if (word.startsWith("-")) {
                // Deno's -r takes nothing.
                if (NODE_TAKES.contains(word) && !(word.equals("-r") && language.equals("deno"))) i++;
            } else if (evaluates) {
                written.append(word);
                held.add(i);
                return true;
            } else if (sub && word.equals("eval")) {
                evaluates = true;
            } else if (sub && word.matches("run|test|watch|serve")) {
                sub = false;
            } else {
                file = word;
                return true;
            }
        }
        return false;
    }

    private static boolean isInput(String word) {
        return word.matches("-|/dev/stdin|/dev/fd/0|/proc/self/fd/0");
    }

    /** The others, whose options are letters that may stand together, the last of them with its value: {@code -lne'…'}. */
    private boolean clusters(String language, String[] words) {
        String program = language.equals("php") ? "rRBE" : language.equals("perl") ? "eE" : "e";
        // With their value in the same word, or in the next where there is none.
        String takes = language.equals("perl") ? "I" : language.equals("ruby") ? "rICE" : language.equals("php") ? "dcz" : "l";
        // With their value in the same word alone.
        String joined = language.equals("perl") ? "MmFCDViVx0l" : language.equals("ruby") ? "iFKTWx0" : "";
        boolean said = false;
        for (int i = 0; i < words.length; i++) {
            String word = words[i];
            if (!said && isInput(word)) return read = true;
            if (word.equals("--") || !word.startsWith("-")) {
                String named = word.equals("--") ? i + 1 < words.length ? words[i + 1] : null : word;
                if (!said) file = named;
                return said || named != null;
            }
            if (language.equals("php") && word.equals("--run") && i + 1 < words.length) word = "-r";
            if (word.startsWith("--")) continue;
            for (int at = 1; at < word.length(); at++) {
                char option = word.charAt(at);
                String rest = word.substring(at + 1);
                if (program.indexOf(option) >= 0) {
                    if (rest.isEmpty() && i + 1 < words.length) rest = words[++i];
                    written.append(rest).append('\n');
                    held.add(i);
                    said = true;
                } else if (language.equals("php") && option == 'f') {
                    file = !rest.isEmpty() ? rest : i + 1 < words.length ? words[i + 1] : null;
                    return true;
                } else if (takes.indexOf(option) >= 0) {
                    if (rest.isEmpty()) i++;
                } else if (joined.indexOf(option) >= 0) {
                    // -0777 and -l015 are numbers; what follows those is an option again.
                    if (option != '0' && option != 'l') break;
                    while (at + 1 < word.length() && Character.isDigit(word.charAt(at + 1))) at++;
                    continue;
                } else {
                    continue;
                }
                break;
            }
        }
        return said;
    }
}
