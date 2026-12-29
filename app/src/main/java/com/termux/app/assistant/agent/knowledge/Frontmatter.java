package com.termux.app.assistant.agent.knowledge;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The block between two {@code ---} lines at the top of a skill or a template. Only the YAML such files
 * use is read: plain, quoted, folded and literal texts by a name. Anything else is refused rather than
 * guessed, and what is nested under a name is passed over.
 */
final class Frontmatter {
    private static final Pattern KEY = Pattern.compile("([A-Za-z0-9_][A-Za-z0-9_.-]*):(?:[ \\t]+(.*))?");
    private static final Pattern BLOCK = Pattern.compile("([|>])([+-]?)[0-9]?([+-]?)(?:[ \\t]+#.*)?");

    /** The values by name; a name with nested values under it has the empty text. */
    @NonNull final Map<String, String> values;
    /** What follows the block; all of the file when it has none. */
    @NonNull final String body;

    private Frontmatter(Map<String, String> values, String body) {
        this.values = values;
        this.body = body;
    }

    /** Throws {@link IllegalArgumentException}, with the line that could not be read. */
    @NonNull
    static Frontmatter parse(@NonNull String content) {
        String text = content.startsWith("\uFEFF") ? content.substring(1) : content;
        text = text.replace("\r\n", "\n").replace('\r', '\n');
        if (!text.startsWith("---")) return new Frontmatter(new LinkedHashMap<>(), text);
        int end = text.indexOf("\n---", 3);
        if (end < 0) return new Frontmatter(new LinkedHashMap<>(), text);
        String yaml = end < 4 ? "" : text.substring(4, end);
        return new Frontmatter(read(yaml.split("\n", -1)), text.substring(end + 4).trim());
    }

    private static Map<String, String> read(String[] lines) {
        Map<String, String> out = new LinkedHashMap<>();
        for (int i = 0; i < lines.length; ) {
            String line = lines[i];
            if (line.trim().isEmpty() || line.startsWith("#")) {
                i++;
                continue;
            }
            Matcher key = KEY.matcher(line);
            if (!key.matches()) throw new IllegalArgumentException("Cannot read the line: " + line);
            // What is indented under it, and the empty lines among that.
            List<String> under = new ArrayList<>();
            for (i++; i < lines.length && (lines[i].trim().isEmpty() || lines[i].startsWith(" ")
                || lines[i].startsWith("\t") || lines[i].startsWith("-")); i++) under.add(lines[i]);
            String written = key.group(2) == null ? "" : key.group(2).trim();
            if (out.put(key.group(1), value(written, under)) != null) {
                throw new IllegalArgumentException("Twice: " + key.group(1));
            }
        }
        return out;
    }

    private static String value(String written, List<String> under) {
        Matcher block = BLOCK.matcher(written);
        if (block.matches()) return block(under, block.group(1).equals(">"), block.group(2) + block.group(3));
        if (written.isEmpty() || written.startsWith("#")) {
            // A list or a map, or a plain text that starts on the next line.
            String first = first(under);
            if (first == null || first.startsWith("- ") || first.equals("-") || KEY.matcher(first).matches()) return "";
            written = "";
        }
        StringBuilder whole = new StringBuilder(written);
        for (String line : under) {
            String more = line.trim();
            if (more.isEmpty()) whole.append('\n');
            else {
                if (whole.length() > 0 && whole.charAt(whole.length() - 1) != '\n') whole.append(' ');
                whole.append(more);
            }
        }
        String text = whole.toString().trim();
        if (text.startsWith("\"")) return doubled(text);
        if (text.startsWith("'")) return single(text);
        int comment = text.indexOf(" #");
        if (comment >= 0) text = text.substring(0, comment).trim();
        if (!text.isEmpty() && "&*!%@`}".indexOf(text.charAt(0)) >= 0) throw new IllegalArgumentException("Cannot read: " + text);
        if (text.startsWith("[") || text.startsWith("{")) {
            if (!text.endsWith(text.startsWith("[") ? "]" : "}")) throw new IllegalArgumentException("Not closed: " + text);
        } else if (text.contains(": ") || text.endsWith(":")) {
            throw new IllegalArgumentException("A text with \": \" in it needs quotes: " + text);
        }
        return text;
    }

    private static String first(List<String> under) {
        for (String line : under) if (!line.trim().isEmpty() && !line.trim().startsWith("#")) return line.trim();
        return null;
    }

    /** {@code |} keeps the lines, {@code >} joins them; {@code chomp} says what becomes of the last line ends. */
    private static String block(List<String> under, boolean folded, String chomp) {
        int indent = -1;
        for (String line : under) {
            if (line.trim().isEmpty()) continue;
            int n = 0;
            while (n < line.length() && line.charAt(n) == ' ') n++;
            if (indent < 0) indent = n;
            if (n < indent || n == 0) throw new IllegalArgumentException("Badly indented: " + line);
        }
        StringBuilder out = new StringBuilder();
        boolean joins = false;
        for (String line : under) {
            String text = line.length() > indent && indent >= 0 ? line.substring(indent) : "";
            if (!folded) {
                out.append(text).append('\n');
                continue;
            }
            // Lines of one paragraph are joined with a space; a more indented one stays by itself.
            boolean plain = !text.isEmpty() && !text.startsWith(" ");
            if (joins && plain) out.setCharAt(out.length() - 1, ' ');
            else if (joins && text.isEmpty()) out.setLength(out.length() - 1);
            out.append(text).append('\n');
            joins = plain;
        }
        int last = out.length();
        while (last > 0 && out.charAt(last - 1) == '\n') last--;
        if (chomp.contains("+")) return out.toString();
        return chomp.contains("-") || last == 0 ? out.substring(0, last) : out.substring(0, last) + "\n";
    }

    private static String doubled(String text) {
        StringBuilder out = new StringBuilder();
        for (int i = 1; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '"') return ends(text, i, out);
            if (c != '\\') {
                out.append(c);
                continue;
            }
            char next = ++i < text.length() ? text.charAt(i) : ' ';
            int at = "ntr\"\\/".indexOf(next);
            if (at >= 0) out.append("\n\t\r\"\\/".charAt(at));
            else if (next == 'u' && i + 4 < text.length()) {
                try {
                    out.append((char) Integer.parseInt(text.substring(i + 1, i + 5), 16));
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("Cannot read: " + text);
                }
                i += 4;
            } else throw new IllegalArgumentException("Cannot read: " + text);
        }
        throw new IllegalArgumentException("No closing quote: " + text);
    }

    private static String single(String text) {
        StringBuilder out = new StringBuilder();
        for (int i = 1; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c != '\'') out.append(c);
            else if (i + 1 < text.length() && text.charAt(i + 1) == '\'') out.append(text.charAt(++i));
            else return ends(text, i, out);
        }
        throw new IllegalArgumentException("No closing quote: " + text);
    }

    private static String ends(String text, int quote, StringBuilder out) {
        String rest = text.substring(quote + 1).trim();
        if (!rest.isEmpty() && !rest.startsWith("#")) throw new IllegalArgumentException("Words after the quote: " + text);
        return out.toString();
    }
}
