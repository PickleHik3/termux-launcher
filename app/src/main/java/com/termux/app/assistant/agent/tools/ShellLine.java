package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A shell's text taken apart as a shell does it: into the commands it runs, each with its words
 * without their quotes, the files it writes and what it is given to read. Nothing is run or looked
 * up: what only running it would tell stands in a word as {@code $name}.
 */
final class ShellLine {
    /** What another command prints, or finds. */
    static final String FOUND = "$found";
    /** What {@code mktemp} made: new, so nobody's yet. */
    static final String TEMP = "$mktemp";
    /** The program started last. */
    static final String CHILD = "$!";
    /** This many commands in each other, and no more is read. */
    private static final int DEEP = 24;

    /** The shell's own words before a command. */
    private static final Set<String> LEADS = CommandRisk.set("then", "do", "else", "{", "!");

    static final class Command {
        /** The program and what it is given; assignments and words such as {@code then} may stand before it. */
        final List<String> words = new ArrayList<>();
        /** The files after {@code >}, {@code >>} and their kin. */
        final List<String> writes = new ArrayList<>();
        /** The file after {@code <}. */
        @Nullable String reads;
        /** The text after {@code <<} or {@code <<<}. */
        @Nullable String given;
        /** What {@code name=(…)} holds. */
        final List<String> values = new ArrayList<>();
        /** The commands in {@code $(…)}: they run before it. */
        final List<List<Command>> inner = new ArrayList<>();
        /** The commands in {@code (…)}, for which this stands. */
        @Nullable List<Command> group;
        /** The command before it prints into it. */
        boolean piped;
        /** Runs only when the one before it went well, or only when it did not. */
        boolean and, or;
        private String text = "";
        private int from, to;
        private int leads;

        /** The lines it stands on, as one. */
        @NonNull
        String line() {
            int start = from;
            while (start < to && Character.isWhitespace(text.charAt(start))) start++;
            start = Math.min(to, text.lastIndexOf('\n', start) + 1);
            int stop = text.indexOf('\n', to);
            return text.substring(start, stop < 0 ? text.length() : stop).replaceAll("\\\\\r?\n[ \t]*", "").trim();
        }

        private void clear() {
            words.clear();
            leads = 0;
        }

        private boolean isEmpty() {
            return words.isEmpty() && writes.isEmpty() && reads == null && given == null && values.isEmpty() && inner.isEmpty() && group == null;
        }

        /** The word that says what it is, after those of the shell's own. */
        @NonNull
        String first() {
            while (leads < words.size() && LEADS.contains(words.get(leads))) leads++;
            return leads < words.size() ? words.get(leads) : "";
        }
    }

    /** Shared by the readers of texts in texts. */
    private static final class State {
        int deep;
        boolean lost;
        /** The names whose value is known to be {@link #TEMP} or {@link #CHILD}. */
        final Map<String, String> known = new HashMap<>();
    }

    private static final class Lines {
        final Command of;
        final String end;
        final boolean plain;

        Lines(Command of, String end, boolean plain) {
            this.of = of;
            this.end = end;
            this.plain = plain;
        }
    }

    /** False when more stands in each other than is read. */
    final boolean whole;
    @NonNull final List<Command> commands;

    private ShellLine(List<Command> commands, boolean whole) {
        this.commands = commands;
        this.whole = whole;
    }

    @NonNull
    static ShellLine read(@NonNull String text) {
        State state = new State();
        List<Command> commands = new Reader(text, state).list(false);
        return new ShellLine(commands, !state.lost);
    }

    private static final class Reader {
        private final String text;
        private final State state;
        private final List<Lines> due = new ArrayList<>();
        private int at;
        /** Whether the word read last had quotes. */
        private boolean quoted;

        Reader(String text, State state) {
            this.text = text;
            this.state = state;
        }

        /** Commands to the end, or to the {@code )} that closes them. */
        List<Command> list(boolean closes) {
            List<Command> out = new ArrayList<>();
            deeper();
            Command now = new Command();
            int from = at, cases = 0;
            while (at < text.length()) {
                char c = text.charAt(at);
                if (skips()) continue;
                boolean test = now.first().equals("[[") && !now.words.get(now.words.size() - 1).equals("]]");
                if (test && "<>()&|".indexOf(c) >= 0) {
                    // Signs of a comparison.
                    now.words.add(String.valueOf(c));
                    at++;
                } else if (c == '\n' || c == ';' || c == '|' || c == '&' && !text.startsWith("&>", at)) {
                    end(now, from, out);
                    if (now.first().equals("case")) cases++;
                    if (now.first().equals("esac")) cases--;
                    now = new Command();
                    char next = at + 1 < text.length() ? text.charAt(at + 1) : ' ';
                    now.or = c == '|' && next == '|';
                    now.piped = c == '|' && next != '|';
                    now.and = c == '&' && next == '&';
                    at += c != '\n' && (next == c || c != '&' && next == '&') ? 2 : 1;
                    if (c == '\n') bodies();
                    from = at;
                } else if (c == '#') {
                    while (at < text.length() && text.charAt(at) != '\n') at++;
                } else if (c == '(') {
                    int sum = text.startsWith("((", at) && now.words.isEmpty() ? sum(at + 2) : -1;
                    if (sum >= 0) {
                        inside(text.substring(at + 2, sum - 2), now);
                        now.words.add("true");
                        at = sum;
                    } else if (!now.words.isEmpty() && empty()) {
                        // name() begins a function: its name is no command.
                        now.clear();
                        at = text.indexOf(')', at) + 1;
                    } else {
                        if (!now.words.isEmpty() && !now.words.get(now.words.size() - 1).matches("then|do|else|if|elif|while|until|!|\\{|time")) {
                            end(now, from, out);
                            now = new Command();
                        }
                        at++;
                        now.group = list(true);
                    }
                } else if (c == ')') {
                    boolean begins = now.first().equals("case");
                    at++;
                    if (begins || cases > 0) {
                        // It ends a pattern of a case, which is no command.
                        if (begins) cases++;
                        else now.clear();
                        while (!begins && now.piped && !out.isEmpty() && !out.get(out.size() - 1).first().equals("case")) {
                            now.piped = out.remove(out.size() - 1).piped;
                        }
                        end(now, from, out);
                        now = new Command();
                        from = at;
                    } else if (closes) {
                        at--;
                        break;
                    } else {
                        end(now, from, out);
                        now = new Command();
                        from = at;
                    }
                } else if (redirects()) {
                    redirect(now);
                } else {
                    String word = word(now);
                    now.words.add(word);
                    learn(word, now);
                }
            }
            end(now, from, out);
            if (closes && at < text.length()) at++;
            state.deep--;
            return out;
        }

        /** One thing in another; in too many it reads no further. */
        private void deeper() {
            if (++state.deep <= DEEP) return;
            state.lost = true;
            at = text.length();
        }

        /** Over a space, and a line's end that a backslash takes away. */
        private boolean skips() {
            char c = text.charAt(at);
            if (c == ' ' || c == '\t' || c == '\r') at++;
            else if (text.startsWith("\\\n", at)) at += 2;
            else if (text.startsWith("\\\r\n", at)) at += 3;
            else return false;
            return true;
        }

        /** Whether nothing stands between the bracket here and the next one. */
        private boolean empty() {
            int next = at + 1;
            while (next < text.length() && Character.isWhitespace(text.charAt(next))) next++;
            return next < text.length() && text.charAt(next) == ')';
        }

        private void end(Command now, int from, List<Command> out) {
            if (now.isEmpty()) return;
            now.text = text;
            now.from = from;
            now.to = at;
            out.add(now);
        }

        /** Keeps in mind a name that is given what is known to be the command's own. */
        private void learn(String word, Command now) {
            int is = word.indexOf('=');
            if (is <= 0) return;
            String value = word.substring(is + 1), name = word.substring(0, is);
            List<Command> last = now.inner.isEmpty() ? null : now.inner.get(now.inner.size() - 1);
            boolean temp = value.equals(FOUND) && last != null && last.size() == 1 && last.get(0).first().equals("mktemp");
            if (temp || value.equals(CHILD)) state.known.put(name, temp ? TEMP : CHILD);
            else state.known.remove(name);
        }

        // --- What is written and read

        /** Whether a {@code <} or {@code >} stands here, maybe after a number. */
        private boolean redirects() {
            int sign = at;
            while (sign < text.length() && Character.isDigit(text.charAt(sign))) sign++;
            if (text.startsWith("&>", at)) sign = at + 1;
            if (sign >= text.length() || text.charAt(sign) != '<' && text.charAt(sign) != '>') return false;
            // <(…) is a word.
            if (sign == at && sign + 1 < text.length() && text.charAt(sign + 1) == '(') return false;
            at = sign;
            return true;
        }

        private void redirect(Command now) {
            if (text.startsWith("<<<", at)) {
                at += 3;
                now.given = target(now) + "\n";
            } else if (text.startsWith("<<", at)) {
                at += text.startsWith("<<-", at) ? 3 : 2;
                String end = target(now);
                due.add(new Lines(now, end, quoted));
            } else if (text.startsWith("<&", at)) {
                at += 2;
                target(now);
            } else if (text.startsWith("<", at) && !text.startsWith("<>", at)) {
                at++;
                now.reads = target(now);
            } else {
                boolean both = text.startsWith(">&", at);
                at++;
                if (at < text.length() && ">|&".indexOf(text.charAt(at)) >= 0) at++;
                String to = target(now);
                // 2>&1 writes no file.
                if (!to.isEmpty() && !(both && to.matches("[0-9]*-?"))) now.writes.add(to);
            }
        }

        private String target(Command now) {
            while (at < text.length() && skips()) continue;
            return word(now);
        }

        /** The lines after {@code <<}, which begin behind the line it stands on. */
        private void bodies() {
            for (Lines each : due) {
                int start = at, end = text.length();
                while (at < text.length()) {
                    int stop = text.indexOf('\n', at);
                    if (stop < 0) stop = text.length();
                    boolean last = text.substring(at, stop).trim().equals(each.end);
                    if (last) end = at;
                    at = Math.min(text.length(), stop + 1);
                    if (last) break;
                }
                each.of.given = text.substring(start, end);
                if (!each.plain) inside(each.of.given, each.of);
            }
            due.clear();
        }

        // --- Words

        private String word(Command now) {
            StringBuilder out = new StringBuilder();
            quoted = false;
            while (at < text.length()) {
                char c = text.charAt(at);
                if (c == '\\') {
                    if (skips()) continue;
                    quoted = true;
                    if (++at < text.length()) out.append(text.charAt(at++));
                } else if (c == '\'') {
                    quoted = true;
                    int end = text.indexOf('\'', at + 1);
                    if (end < 0) end = text.length();
                    out.append(text, at + 1, end);
                    at = Math.min(text.length(), end + 1);
                } else if (c == '"') {
                    quoted = true;
                    at++;
                    doubled(out, now, true);
                } else if (text.startsWith("$'", at)) {
                    quoted = true;
                    at += 2;
                    escaped(out);
                } else if (text.startsWith("$\"", at)) {
                    at++;
                } else if (c == '$' || c == '`') {
                    value(out, now);
                } else if ((c == '<' || c == '>') && out.length() == 0 && text.startsWith("(", at + 1)) {
                    at += 2;
                    now.inner.add(list(true));
                    out.append(FOUND);
                } else if (c == '(' && out.length() > 0 && !quoted && out.charAt(out.length() - 1) == '=') {
                    at++;
                    values(now);
                } else if (c == '(' && !now.words.isEmpty() && out.length() > 0 && "!@*+?".indexOf(out.charAt(out.length() - 1)) >= 0) {
                    // !(this|that) stands for files as * does.
                    out.append('*');
                    int end = text.indexOf(')', at);
                    at = end < 0 ? text.length() : end + 1;
                } else if (" \t\r\n;&|()<>".indexOf(c) >= 0) {
                    break;
                } else {
                    out.append(c);
                    at++;
                }
            }
            return out.toString();
        }

        /** {@code name=(…)} */
        private void values(Command now) {
            deeper();
            while (at < text.length() && text.charAt(at) != ')') {
                char c = text.charAt(at);
                if (skips()) continue;
                if (c == '#') while (at < text.length() && text.charAt(at) != '\n') at++;
                else if ("\n;&|<>(".indexOf(c) >= 0) at++;
                else now.values.add(word(now));
            }
            state.deep--;
            at = Math.min(text.length(), at + 1);
        }

        /** Between double quotes, or in lines that are filled in as if they stood there. */
        private void doubled(StringBuilder out, Command now, boolean closes) {
            while (at < text.length()) {
                char c = text.charAt(at);
                if (c == '"' && closes) {
                    at++;
                    return;
                }
                if (c == '\\' && at + 1 < text.length()) {
                    char next = text.charAt(at + 1);
                    if (next != '\n') out.append("\"\\$`".indexOf(next) >= 0 ? "" : "\\").append(next);
                    at += 2;
                } else if (c == '$' || c == '`') {
                    value(out, now);
                } else {
                    out.append(c);
                    at++;
                }
            }
        }

        /** The commands in {@code part}, which is no command itself. */
        private void inside(String part, Command now) {
            if (part.indexOf('$') < 0 && part.indexOf('`') < 0) return;
            Reader reader = new Reader(part, state);
            reader.deeper();
            reader.doubled(new StringBuilder(), now, false);
            state.deep--;
        }

        private void escaped(StringBuilder out) {
            for (; at < text.length() && text.charAt(at) != '\''; at++) {
                char c = text.charAt(at);
                if (c == '\\' && at + 1 < text.length()) {
                    c = text.charAt(++at);
                    c = c == 'n' ? '\n' : c == 't' ? '\t' : c;
                }
                out.append(c);
            }
            at = Math.min(text.length(), at + 1);
        }

        /** What begins with {@code $}, or stands between backticks. */
        private void value(StringBuilder out, Command now) {
            if (text.charAt(at) == '`') {
                int end = at + 1;
                while (end < text.length() && text.charAt(end) != '`') end += text.charAt(end) == '\\' ? 2 : 1;
                String part = text.substring(at + 1, Math.min(end, text.length())).replace("\\`", "`").replace("\\$", "$").replace("\\\\", "\\");
                now.inner.add(new Reader(part, state).list(false));
                out.append(FOUND);
                at = Math.min(text.length(), end + 1);
                return;
            }
            int sum = text.startsWith("$((", at) ? sum(at + 3) : -1;
            if (sum >= 0) {
                inside(text.substring(at + 3, sum - 2), now);
                out.append(FOUND);
                at = sum;
            } else if (text.startsWith("$(", at)) {
                at += 2;
                List<Command> inner = list(true);
                now.inner.add(inner);
                boolean here = inner.size() == 1 && inner.get(0).words.size() == 1 && inner.get(0).first().equals("pwd");
                out.append(here && begins(out) ? "." : FOUND);
            } else if (text.startsWith("${", at)) {
                int end = at + 2;
                for (int open = 1; end < text.length(); end++) {
                    char c = text.charAt(end);
                    if (c == '{') open++;
                    if (c == '}' && --open == 0) break;
                }
                String name = text.substring(at + 2, Math.min(end, text.length()));
                at = Math.min(text.length(), end + 1);
                if (name.matches("\\w+")) {
                    named(name, out);
                } else {
                    inside(name, now);
                    out.append("${").append(name).append('}');
                }
            } else {
                int end = at + 1;
                while (end < text.length() && (text.charAt(end) == '_' || Character.isLetterOrDigit(text.charAt(end)))) end++;
                if (end == at + 1) {
                    // $1 is above; $@, $? and $! are one sign.
                    if (end < text.length() && "@*#?!$-".indexOf(text.charAt(end)) >= 0) end++;
                    out.append(text, at, end);
                } else {
                    named(text.substring(at + 1, end), out);
                }
                at = end;
            }
        }

        private void named(String name, StringBuilder out) {
            String known = state.known.get(name);
            if (known != null) out.append(known);
            else if (name.equals("HOME")) out.append('~');
            else if (name.equals("PWD") && begins(out)) out.append('.');
            else out.append('$').append(name);
        }

        private static boolean begins(StringBuilder out) {
            return out.length() == 0 || out.charAt(out.length() - 1) == '=';
        }

        /** Where the sum ends that begins at {@code from}, after its two brackets; -1 when it is none. */
        private int sum(int from) {
            int open = 2;
            for (int i = from; i < text.length(); i++) {
                char c = text.charAt(i);
                if (c == '(') open++;
                if (c == ')' && --open == 0) return text.charAt(i - 1) == ')' ? i + 1 : -1;
            }
            return -1;
        }
    }
}
