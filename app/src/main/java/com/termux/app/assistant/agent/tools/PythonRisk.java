package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;

import com.termux.app.assistant.agent.Risk;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Guesses from the calls a Python program makes what it would do, as {@link BashRisk} does from a
 * command's words and as much of a wall: the ways a model deletes, moves, writes and runs commands.
 * A path is followed through constants, {@code os.path.join} and {@code pathlib}; one that only
 * running it would tell is the chat's own when the program names no place outside.
 */
final class PythonRisk {
    private static final Set<String> LOSES = set("os.remove", "os.unlink", "os.rmdir", "os.removedirs", "os.truncate", "shutil.rmtree");
    private static final Set<String> MOVES = set("os.rename", "os.renames", "os.replace", "shutil.move");
    private static final Set<String> COPIES = set("shutil.copy", "shutil.copy2", "shutil.copyfile", "shutil.copytree");
    private static final Set<String> RUNS = set("os.system", "os.popen", "subprocess.run", "subprocess.call", "subprocess.check_call",
        "subprocess.check_output", "subprocess.Popen", "subprocess.getoutput", "subprocess.getstatusoutput");
    private static final Set<String> SAVES = set("save", "savefig", "to_csv", "to_excel", "to_json");
    /** Says nothing of its own about a path it stands in. */
    private static final Set<String> SILENT = set("os", "path", "pathlib", "Path", "PosixPath", "join", "joinpath", "expanduser", "expandvars",
        "abspath", "realpath", "normpath", "resolve", "absolute", "str", "fspath", "as_posix", "strip", "getcwd", "cwd");

    private static final Pattern CALL = Pattern.compile("\\b([A-Za-z_]\\w*)[ \\t]*\\(");
    private static final Pattern IMPORT = Pattern.compile("(?:^|[\\n;])[ \\t]*import[ \\t]+([^\\n;]+)");
    private static final Pattern FROM_IMPORT = Pattern.compile("(?:^|[\\n;])[ \\t]*from[ \\t]+([\\w.]+)[ \\t]+import[ \\t]+(?:\\(([^)]*)\\)|([^\\n;]+))");
    private static final Pattern NAMED = Pattern.compile("(?:^|[\\n;])[ \\t]*([A-Za-z_]\\w*)[ \\t]*(?::[^=\\n]+)?=(?!=)[ \\t]*([^\\n;]+)");
    /** Gives a name a value that is not one to read off a line. */
    private static final Pattern NAMED_ELSEWHERE = Pattern.compile("\\bfor\\s++([^\\n]*?)\\sin\\b|\\bas\\s+(\\w+)|\\bdef\\s+\\w+\\s*\\(([^)]*)\\)"
        + "|\\blambda\\b([^:\\n]*+):|\\b(\\w++)[ \\t]*+(?:[-+*/|&%@]|//|\\*\\*|:)=|(?:^|\\n)[ \\t]*(\\w++[ \\t]*+,[\\w, \\t]*+)=(?!=)|\\bglobal\\s+([^\\n]+)");
    private static final Pattern WORD = Pattern.compile("[A-Za-z_]\\w*");
    private static final Pattern MODE = Pattern.compile("[rwaxbtU+]+(:\\w*)?");
    private static final Pattern OUTSIDE = Pattern.compile("\\b(environ|getenv|expandvars|input|home|gettempdir|parents)\\b");
    private static final Pattern HANDED = Pattern.compile("\\b(argv|argparse|stdin)\\b");
    /** A name of the shell's in whose text the program stands, or of the program that wrote it. */
    private static final Pattern SHELL_NAME = Pattern.compile("\\$\\{?[A-Za-z_]");
    /** Takes a file apart into a list, which may be one of the user's files. */
    private static final Pattern LISTS = Pattern.compile("\\b(json|pickle|yaml)\\s*\\.\\s*(load|loads|safe_load)\\s*\\(|\\b(DictReader|reader|readlines|splitlines)\\s*\\("
        + "|\\bread(_text)?\\(\\)(\\s*\\.\\s*r?strip\\(\\))?\\s*\\.\\s*split\\(|\\bin\\s+open\\s*\\(");
    private static final Pattern OPENED = Pattern.compile("\\bopen\\b[^\\n]{0,300}\\)\\s*as\\s+(\\w+)");
    private static final Pattern GOES_THROUGH = Pattern.compile("\\bin\\s+(\\w+)");
    private static final int DEEP = 6;
    /** A call that changes a file, or starts something that may. */
    private static final Pattern WRITES = Pattern.compile("(?<!stdout\\.)(?<!stderr\\.)\\b(write\\w*|unlink|rmdir|rmtree|remove\\w*|rename\\w*"
        + "|os\\.replace|move|copy\\w*|symlink\\w*|link|hardlink_to|mkdir|makedirs|touch|truncate|dump|extractall|unpack_archive|system|popen|run"
        + "|Popen|call|check_call|check_output|chmod|urlretrieve|extract|execute\\w*|commit)\\s*\\(|\\bopen\\s*\\([^\\n]{0,300}?[\"'][rbt+]*[wax+][rbt+]*[\"']");

    private final String code;
    /** The code with the inside of its strings and its comments blotted out, every sign where it was. */
    private final char[] plain;
    private final String shape;
    /** For each opening quote, bracket or parenthesis, where its fellow stands, and back; -1 when it has none. */
    private final int[] fellow;
    private final Map<String, String> modules = new HashMap<>();
    private final Map<String, String> functions = new HashMap<>();
    /** The names given one value, once: where it stands. */
    private final Map<String, int[]> values = new HashMap<>();
    /** No program is worth more looking than this. */
    private int looks = 50_000;
    private Ground here;
    /** Whether it reads a list, so that a path which only running it would tell may lie anywhere. */
    private final boolean listed;

    private PythonRisk(String code, Ground from) {
        this.code = code;
        plain = code.toCharArray();
        fellow = new int[code.length()];
        Arrays.fill(fellow, -1);
        blot();
        shape = new String(plain);
        pair();
        names();
        listed = LISTS.matcher(shape).find() || goesThroughAFile();
        here = from;
        boolean closed = !OUTSIDE.matcher(shape).find() && (from.closed || !HANDED.matcher(shape).find() && !SHELL_NAME.matcher(code).find())
            && !namesAPlace(from);
        here = from.at(from.at, from.sure, from.stays, closed);
        goes();
    }

    /** What running {@code code} would do; it runs on {@code from}. */
    @NonNull
    static Risk of(@NonNull String code, @NonNull Ground from) {
        Ground within = from.within();
        within.why = from.why;
        within.told = from.told + "\n" + code;
        Risk worst = BashRisk.script(new PythonRisk(code, within).judge(), code, from);
        // What it writes is not always to be followed: one that names such a file and writes at all is asked about.
        if (worst != Risk.NEVER && LastingFiles.mentioned(code) && WRITES.matcher(code).find()) {
            worst = max(worst, from.hit(code.contains(LastingFiles.DATABASE) ? LastingFiles.DATABASE : code));
        }
        if (worst == Risk.NEVER || !OwnTerms.named(code)) return worst;
        for (String line : code.split("\n")) if (OwnTerms.named(line)) from.shows(line.trim());
        return Risk.ALWAYS;
    }

    private static Set<String> set(String... words) {
        return new HashSet<>(Arrays.asList(words));
    }

    private Risk judge() {
        Risk worst = Risk.CHANGE;
        for (Matcher call = CALL.matcher(shape); call.find(); ) {
            int open = call.end() - 1;
            if (fellow[open] < 0 || defines(call.start())) continue;
            // Too much to look through while somebody waits: it asks.
            if (here.lost(1)) return Risk.DESTRUCTIVE;
            int before = here.why == null ? 0 : here.why.size();
            shown = null;
            Risk risk = call(call.start(1), call.group(1), open);
            worst = max(worst, risk);
            if (risk.compareTo(Risk.OVERWRITE) < 0 || here.why == null || here.why.size() > before) continue;
            String line = code.substring(code.lastIndexOf('\n', call.start()) + 1, end(call.start())).trim();
            // A path that stands elsewhere is named.
            here.shows(shown == null || shown.contains("$") || line.contains(shown) ? line : line + " → " + shown);
        }
        return worst;
    }

    /** The path the last call was judged by. */
    private String shown;

    private Risk call(int start, String name, int open) {
        List<int[]> given = split(open + 1, fellow[open]);
        int dot = back(start);
        boolean method = dot >= 0 && shape.charAt(dot) == '.';
        int[] receiver = method ? receiver(dot) : null;
        String of = method ? shape.substring(receiver[0], receiver[1]).trim() : "";
        String whole = method ? modules.containsKey(of) ? modules.get(of) + "." + name : null : functions.get(name);
        if (whole != null) {
            if (LOSES.contains(whole)) return loses(given, 0);
            if (MOVES.contains(whole)) return max(loses(given, 1), loses(given, 0));
            if (COPIES.contains(whole)) return given.size() < 2 ? Risk.CHANGE : here.puts(path(given.get(0)), show(path(given.get(1))));
            if (RUNS.contains(whole)) return given.isEmpty() ? Risk.CHANGE : runs(given.get(0));
            if (method) return Risk.CHANGE;
        }
        if (name.equals("open")) {
            if (method && writes(given, 0)) return here.writes(show(path(receiver)));
            return !given.isEmpty() && writes(given, 1) ? here.writes(show(path(given.get(0)))) : Risk.CHANGE;
        }
        if (!method) return Risk.CHANGE;
        switch (name) {
            case "unlink":
            case "rmdir":
                return losing().loses(show(path(receiver)));
            case "rename":
            case "replace":
                // The one a path has takes one value; the one of a text takes two, of a date or a table a name.
                return given.size() == 1 && !text(given.get(0)).contains("=")
                    ? max(losing().loses(path(given.get(0))), losing().loses(show(path(receiver)))) : Risk.CHANGE;
            case "write_text":
            case "write_bytes":
                return here.writes(show(path(receiver)));
            default:
                return SAVES.contains(name) && !given.isEmpty() && !text(given.get(0)).contains("=")
                    ? here.writes(show(path(given.get(0)))) : Risk.CHANGE;
        }
    }

    private Risk loses(List<int[]> given, int which) {
        return which < given.size() ? losing().loses(show(path(given.get(which)))) : Risk.CHANGE;
    }

    /** Where it loses files. What it writes is not judged by this: naming new files after a list is everyday work. */
    private Ground losing() {
        return listed ? here.at(here.at, here.sure, here.stays, false) : here;
    }

    /** {@code with open(…) as f}, and then {@code for line in f}. */
    private boolean goesThroughAFile() {
        Set<String> opened = new HashSet<>();
        for (Matcher m = OPENED.matcher(shape); m.find(); ) opened.add(m.group(1));
        if (opened.isEmpty()) return false;
        for (Matcher m = GOES_THROUGH.matcher(shape); m.find(); ) if (opened.contains(m.group(1))) return true;
        return false;
    }

    private String show(String path) {
        shown = path;
        return path;
    }

    /** A command it runs, given as one text or as a list of words. */
    private Risk runs(int[] what) {
        // cmd = [...], and then run(cmd).
        for (int i = 0; i < DEEP && values.containsKey(shape.substring(what[0], what[1]).trim()); i++) what = values.get(shape.substring(what[0], what[1]).trim());
        int start = skip(what[0]);
        if (here.tooDeep() || start >= what[1]) return Risk.CHANGE;
        char first = shape.charAt(start);
        if ((first != '[' && first != '(') || fellow[start] < 0) return BashRisk.of(path(what), losing().run());
        List<String> words = new ArrayList<>();
        for (int[] word : split(start + 1, fellow[start])) words.add(path(word));
        return BashRisk.words(words.toArray(new String[0]), null, losing().run());
    }

    /** Whether the mode at {@code which}, or named {@code mode=}, lets it write. One not to be read may. */
    private boolean writes(List<int[]> given, int which) {
        for (int i = 0; i < given.size(); i++) {
            int[] one = given.get(i);
            int is = shape.indexOf('=', one[0]);
            boolean named = is >= 0 && is < one[1] && WORD.matcher(shape.substring(one[0], is).trim()).matches();
            if (named ? !shape.substring(one[0], is).trim().equals("mode") : i != which) continue;
            String mode = path(new int[]{named ? is + 1 : one[0], one[1]});
            if (!named && which == 0 && !MODE.matcher(mode).matches()) return false;
            return !MODE.matcher(mode).matches() || mode.matches(".*[wa+].*");
        }
        return false;
    }

    // --- Paths

    private String path(int[] of) {
        return path(of[0], of[1], 0);
    }

    /** The path the expression from {@code start} to {@code end} gives, {@link Ground#UNKNOWN} where only running it would tell. */
    private String path(int start, int end, int deep) {
        StringBuilder out = new StringBuilder();
        boolean glued = false;
        for (int i = start; i < end; ) {
            if (looks-- <= 0 || deep > DEEP) return Ground.UNKNOWN;
            char c = shape.charAt(i);
            if (c == '"' || c == '\'') {
                int close = fellow[i] < 0 ? end : fellow[i];
                add(out, string(i, deep), glued);
                glued = false;
                i = close + 1;
            } else if (c == '+') {
                glued = true;
                i++;
            } else if (c == '%') {
                return out.toString().replaceAll("%\\w", "\\$1");
            } else if (c == '_' || Character.isLetter(c)) {
                int stop = i;
                while (stop < end && letter(shape.charAt(stop))) stop++;
                String word = shape.substring(i, stop);
                int next = skip(stop);
                boolean calls = next < end && shape.charAt(next) == '(' && fellow[next] >= 0;
                boolean attribute = back(i) >= start && shape.charAt(back(i)) == '.';
                i = stop;
                if (stop < end && (shape.charAt(stop) == '"' || shape.charAt(stop) == '\'')) continue; // r"…", f"…"
                if (word.equals("home") && calls) {
                    add(out, "~", glued);
                } else if (word.equals("__file__") && here.file != null) {
                    add(out, here.file, glued);
                } else if (word.equals("parent")) {
                    String above = above(out.toString());
                    out.setLength(0);
                    out.append(above);
                    continue;
                } else if (word.equals("dirname") && calls) {
                    add(out, above(path(next + 1, fellow[next], deep + 1)), glued);
                    i = fellow[next] + 1;
                } else if (!attribute && values.containsKey(word)) {
                    int[] value = values.get(word);
                    add(out, path(value[0], value[1], deep + 1), glued);
                } else if (SILENT.contains(word)) {
                    continue;
                } else {
                    // A part of what stands before it, or a value of its own.
                    add(out, Ground.UNKNOWN, glued || attribute);
                    if (next < end && (shape.charAt(next) == '(' || shape.charAt(next) == '[') && fellow[next] >= 0) i = fellow[next] + 1;
                }
                glued = false;
            } else {
                i++;
            }
            if (out.length() > 1000) return Ground.UNKNOWN;
        }
        return out.toString();
    }

    private static void add(StringBuilder out, String piece, boolean glued) {
        if (glued) {
            out.append(piece);
            return;
        }
        // As os.path.join: a whole path begins anew.
        if (piece.startsWith("/") || piece.startsWith("~")) out.setLength(0);
        if (out.length() > 0 && !piece.isEmpty() && out.charAt(out.length() - 1) != '/') out.append('/');
        out.append(piece);
    }

    private static String above(String path) {
        int slash = path.lastIndexOf('/');
        return path.isEmpty() || path.endsWith("..") ? "../" + path : slash > 0 ? path.substring(0, slash) : slash == 0 ? "/" : path.equals("~") ? "/" : "";
    }

    /** What stands in the string that opens at {@code quote}; the names in an f-string's braces are followed. */
    private String string(int quote, int deep) {
        int size = triple(quote) ? 3 : 1;
        int close = fellow[quote] < 0 ? code.length() : fellow[quote] - size + 1;
        String text = code.substring(Math.min(quote + size, close), close);
        if (text.indexOf('{') < 0) return text;
        StringBuilder out = new StringBuilder();
        int from = 0;
        for (int open; (open = text.indexOf('{', from)) >= 0; ) {
            int end = text.indexOf('}', open);
            if (end < 0) break;
            int[] value = values.get(text.substring(open + 1, end).trim());
            out.append(text, from, open).append(value == null ? Ground.UNKNOWN : path(value[0], value[1], deep + 1));
            from = end + 1;
        }
        return out.append(text.substring(from)).toString();
    }

    // --- What the program says before it does anything

    private void names() {
        for (String module : new String[]{"os", "shutil", "subprocess"}) modules.put(module, module);
        for (Matcher m = IMPORT.matcher(shape); m.find(); ) {
            for (String one : m.group(1).split(",")) {
                String[] words = one.trim().split("\\s+as\\s+");
                if (words.length == 2) modules.put(words[1].trim(), words[0].trim());
            }
        }
        for (Matcher m = FROM_IMPORT.matcher(shape); m.find(); ) {
            for (String one : (m.group(2) != null ? m.group(2) : m.group(3)).split(",")) {
                String[] words = one.trim().split("\\s+as\\s+");
                functions.put(words[words.length - 1].trim(), m.group(1) + "." + words[0].trim());
            }
        }
        Set<String> twice = new HashSet<>();
        for (Matcher m = NAMED_ELSEWHERE.matcher(shape); m.find(); ) {
            for (int i = 1; i <= m.groupCount(); i++) {
                if (m.group(i) == null) continue;
                for (Matcher word = WORD.matcher(m.group(i)); word.find(); ) twice.add(word.group());
            }
        }
        int from = 0;
        for (Matcher m = NAMED.matcher(shape); m.find(from); from = Math.max(from + 1, m.end(1))) {
            if (values.put(m.group(1), new int[]{m.start(2), m.end(2)}) != null) twice.add(m.group(1));
        }
        for (String name : twice) values.remove(name);
    }

    /** Whether a string of it names a place outside the chat's folder. */
    private boolean namesAPlace(Ground from) {
        for (int i = 0; i < plain.length; i++) {
            if ((plain[i] != '"' && plain[i] != '\'') || fellow[i] <= i) continue;
            String text = string(i, DEEP);
            boolean outside = text.startsWith("~") || text.equals("..") || text.startsWith("../") || text.contains("/..")
                || text.startsWith("/") && text.length() > 1 && !text.startsWith("/dev/") && !from.look.own(text.replaceAll("/[^/]*\\$.*", ""))
                // A lone slash is the whole phone, unless it is what texts are cut or joined at.
                || text.equals("/") && !shape.startsWith(".join", fellow[i] + 1) && !shape.substring(Math.max(0, i - 6), i).endsWith("split(");
            if (outside) return true;
            i = fellow[i];
        }
        return false;
    }

    /** {@code os.chdir}: from there on a relative path lies elsewhere. */
    private void goes() {
        for (Matcher call = CALL.matcher(shape); call.find(); ) {
            if (!call.group(1).equals("chdir") || fellow[call.end() - 1] < 0) continue;
            String to = path(new int[]{call.end(), fellow[call.end() - 1]});
            boolean stays = here.stays && (to.isEmpty() || to.equals(".") || here.own(to));
            here = here.at(to.contains("$") ? null : here.whole(to), false, stays, here.closed);
        }
    }

    // --- The signs of the code

    private void blot() {
        for (int i = 0; i < plain.length; i++) {
            char c = plain[i];
            if (c == '#') {
                for (; i < plain.length && plain[i] != '\n'; i++) plain[i] = ' ';
            } else if (c == '"' || c == '\'') {
                int size = triple(i) ? 3 : 1;
                int at = i + size;
                while (at < plain.length && !closes(at, c, size)) {
                    if (size == 1 && plain[at] == '\n') break;
                    if (plain[at] == '\\' && at + 1 < plain.length) plain[at++] = '.';
                    plain[at++] = '.';
                }
                if (at + size > plain.length || plain[at] != c) continue;
                for (int j = 1; j < size; j++) plain[i + j] = plain[at + j - 1] = '.';
                fellow[i] = at + size - 1;
                fellow[at + size - 1] = i;
                i = at + size - 1;
            }
        }
    }

    private boolean triple(int at) {
        char c = code.charAt(at);
        return at + 2 < code.length() && code.charAt(at + 1) == c && code.charAt(at + 2) == c;
    }

    private boolean closes(int at, char quote, int size) {
        for (int i = 0; i < size; i++) if (at + i >= plain.length || code.charAt(at + i) != quote) return false;
        return true;
    }

    private void pair() {
        int[] open = new int[plain.length];
        int depth = 0;
        for (int i = 0; i < plain.length; i++) {
            char c = plain[i];
            if (c == '(' || c == '[' || c == '{') {
                open[depth++] = i;
            } else if ((c == ')' || c == ']' || c == '}') && depth > 0) {
                fellow[i] = open[--depth];
                fellow[open[depth]] = i;
            }
        }
    }

    /** What a call is given, one by one. */
    private List<int[]> split(int start, int end) {
        List<int[]> out = new ArrayList<>();
        int from = start;
        for (int i = start; i < end; i++) {
            char c = shape.charAt(i);
            if (fellow[i] > i && c != ',') i = fellow[i];
            else if (c == ',') {
                out.add(new int[]{from, i});
                from = i + 1;
            }
        }
        if (skip(from) < end) out.add(new int[]{from, end});
        return out;
    }

    /** What stands before the point of a method: a name, a call, a value in parentheses, and what those stand on. */
    private int[] receiver(int dot) {
        int at = dot;
        while (true) {
            int last = back(at);
            if (last < 0) return new int[]{0, dot};
            char c = shape.charAt(last);
            if ((c == ')' || c == ']' || c == '"' || c == '\'') && fellow[last] >= 0) {
                at = fellow[last];
                // A call or an index goes on with what it is of; a value in parentheses may stand alone.
                char of = at == 0 ? ' ' : shape.charAt(at - 1);
                if (of == ')' || of == ']') continue;
                if (!letter(of)) return new int[]{at, dot};
                last = at - 1;
            } else if (!letter(c)) {
                return new int[]{at, dot};
            }
            at = last;
            while (at > 0 && letter(shape.charAt(at - 1))) at--;
            int point = back(at);
            if (point < 0 || shape.charAt(point) != '.') return new int[]{at, dot};
            at = point;
        }
    }

    private static boolean letter(char c) {
        return c == '_' || Character.isLetterOrDigit(c);
    }

    private String text(int[] of) {
        return shape.substring(of[0], of[1]);
    }

    private boolean defines(int at) {
        int last = back(at);
        return last >= 2 && shape.startsWith("def", last - 2) || last >= 4 && shape.startsWith("class", last - 4);
    }

    private int end(int from) {
        int end = code.indexOf('\n', from);
        return end < 0 ? code.length() : end;
    }

    /** The first sign at or after {@code at} that is no space. */
    private int skip(int at) {
        while (at < shape.length() && Character.isWhitespace(shape.charAt(at))) at++;
        return at;
    }

    /** The last one before {@code at}, on its line; -1 when there is none. */
    private int back(int at) {
        at--;
        while (at >= 0 && (shape.charAt(at) == ' ' || shape.charAt(at) == '\t')) at--;
        return at >= 0 && shape.charAt(at) == '\n' ? -1 : at;
    }

    private static Risk max(Risk a, Risk b) {
        return a.compareTo(b) >= 0 ? a : b;
    }
}
