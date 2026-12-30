package com.termux.app.assistant;

import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.MaterialTerminalColorScheme;
import com.termux.terminal.TerminalColors;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Code in an answer wears the colours of the user's terminal: comments, words in quotes, numbers, the language's own
 * words, the program a command starts and its options. It is a reader of characters and not of the language: what it
 * does not know stays in the colour of the words around it.
 */
final class AssistantCodeInk {

    /** Longer code keeps one colour: it is read again with every word that comes. */
    private static final int MOST = 16_000;
    private static final double READABLE = 4.5d;

    final int comment, string, number, word, name, option, removed;

    AssistantCodeInk(int comment, int string, int number, int word, int name, int option, int removed) {
        this.comment = comment;
        this.string = string;
        this.number = number;
        this.word = word;
        this.name = name;
        this.option = option;
        this.removed = removed;
    }

    /** What {@link #on} gave last, and for what: it is asked with every word of an answer, and moving a colour takes a search. */
    @Nullable private static AssistantCodeInk last;
    @Nullable private static int[] lastFor;

    /** The terminal's colours as they read on {@code ground}; {@code quiet} for comments. Main thread. */
    @NonNull
    static AssistantCodeInk on(int ground, int quiet) {
        int[] colors = TerminalColors.COLOR_SCHEME.mDefaultColors;
        int[] now = {ground, quiet, colors[1], colors[2], colors[3], colors[4], colors[5], colors[6]};
        if (last != null && Arrays.equals(now, lastFor)) return last;
        lastFor = now;
        return last = new AssistantCodeInk(quiet, readable(colors[2], ground), readable(colors[3], ground), readable(colors[5], ground),
            readable(colors[4], ground), readable(colors[6], ground), readable(colors[1], ground));
    }

    private static int readable(int color, int ground) {
        return MaterialTerminalColorScheme.readableOn(color | 0xFF000000, ground | 0xFF000000, READABLE);
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof AssistantCodeInk)) return false;
        AssistantCodeInk i = (AssistantCodeInk) o;
        return comment == i.comment && string == i.string && number == i.number && word == i.word && name == i.name
            && option == i.option && removed == i.removed;
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(new int[]{comment, string, number, word, name, option, removed});
    }

    // ------------------------------------------------------------------------------- languages

    private enum Family { SHELL, HASH, SLASH, DASH, DATA, DIFF, NONE }

    private static final Set<String> SHELL_WORDS = words("if then else elif fi for while until do done case esac in function "
        + "return export local set unset source end begin and or not switch");
    private static final Set<String> HASH_WORDS = words("def class return if elif else for while in not and or is None True False "
        + "import from as with try except finally raise lambda pass break continue yield global nonlocal async await del assert "
        + "end do then unless begin rescue module require self nil true false null");
    private static final Set<String> SLASH_WORDS = words("abstract as async await boolean break case catch char class const continue "
        + "default defer delete do double else enum export extends extern false final finally float fn for fun func function go if "
        + "impl implements import in instanceof int interface let long loop match mod mut namespace new nil null object override "
        + "package private protected pub public range return self short static struct super switch template this throw throws trait "
        + "true try type typedef typeof undefined union unsafe use using val var void volatile when where while yield");
    private static final Set<String> DASH_WORDS = words("select from where insert into values update set delete create table index "
        + "view drop alter join left right inner outer on as and or not null is in like order by group having limit distinct union "
        + "case when then else end primary key begin commit local function return if elseif do while for nil true false");
    private static final Set<String> DATA_WORDS = words("true false null yes no on off");

    private static Set<String> words(String all) {
        return new HashSet<>(Arrays.asList(all.split(" ")));
    }

    /** Whether code called {@code lang} is typed at a shell. */
    static boolean isShell(@NonNull String lang) {
        return family(lang) == Family.SHELL;
    }

    private static Family family(String lang) {
        String name = lang.trim().toLowerCase(Locale.ROOT);
        int end = 0;
        while (end < name.length() && !Character.isWhitespace(name.charAt(end)) && name.charAt(end) != '{') end++;
        switch (name.substring(0, end)) {
            case "sh": case "bash": case "zsh": case "fish": case "shell": case "console": case "terminal": case "shell-session":
                return Family.SHELL;
            case "python": case "py": case "python3": case "ruby": case "rb": case "perl": case "r": case "make": case "makefile":
            case "dockerfile": case "nix": case "elixir": case "cmake": case "awk":
                return Family.HASH;
            case "js": case "javascript": case "ts": case "typescript": case "jsx": case "tsx": case "java": case "kotlin": case "kt":
            case "c": case "h": case "cpp": case "c++": case "cc": case "cs": case "csharp": case "rust": case "rs": case "go":
            case "swift": case "php": case "scala": case "dart": case "groovy": case "gradle": case "zig": case "glsl": case "css":
            case "scss":
                return Family.SLASH;
            case "sql": case "sqlite": case "lua": case "haskell": case "hs":
                return Family.DASH;
            case "json": case "jsonc": case "json5": case "yaml": case "yml": case "toml": case "ini": case "conf": case "properties":
            case "env":
                return Family.DATA;
            case "diff": case "patch":
                return Family.DIFF;
            default:
                return Family.NONE;
        }
    }

    // ------------------------------------------------------------------------------- reading

    @NonNull
    CharSequence paint(@NonNull String code, @Nullable String lang) {
        Family family = family(lang == null ? "" : lang);
        if (family == Family.NONE || code.length() > MOST) return code;
        SpannableString out = new SpannableString(code);
        if (family == Family.DIFF) changes(out, code);
        else read(out, code, family);
        return out;
    }

    private void changes(SpannableString out, String code) {
        for (int from = 0; from < code.length(); ) {
            int end = lineEnd(code, from);
            char first = code.charAt(from);
            if (first == '+' || first == '-') ink(out, from, end, first == '+' ? string : removed);
            else if (first == '@') ink(out, from, end, option);
            from = end + 1;
        }
    }

    private void read(SpannableString out, String s, Family family) {
        boolean shell = family == Family.SHELL;
        // In a shell: the next word is a program.
        boolean starts = true;
        // Where commands have prompts, a line without one is what came of them.
        boolean prompts = shell && (s.startsWith("$ ") || s.contains("\n$ ")), line = prompts;
        int i = 0, n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (line && !s.startsWith("$ ", i)) {
                i = Math.min(n, lineEnd(s, i) + 1);
                continue;
            }
            line = false;
            if (c == '\n') {
                starts = i == 0 || s.charAt(i - 1) != '\\';
                line = prompts && starts;
                i++;
                continue;
            }
            if (Character.isWhitespace(c)) {
                i++;
                continue;
            }
            int end = comment(s, i, family);
            if (end > i) {
                ink(out, i, end, comment);
                i = end;
                continue;
            }
            if (c == '"' || c == '\'' || c == '`' && family == Family.SLASH) {
                end = quoteEnd(s, i, family);
                ink(out, i, end, string);
                i = end;
                starts = false;
                continue;
            }
            if (shell) {
                if (c == '$' && i + 1 < n && (isWord(s.charAt(i + 1)) || s.charAt(i + 1) == '{')) {
                    end = s.charAt(i + 1) == '{' ? s.indexOf('}', i) + 1 : wordEnd(s, i + 1);
                    if (end <= i) end = i + 1;
                    ink(out, i, end, option);
                    i = end;
                    starts = false;
                    continue;
                }
                if (c == '|' || c == '&' || c == ';' || c == '(' || c == '{') {
                    starts = true;
                    i++;
                    continue;
                }
                end = shellWordEnd(s, i);
                String said = s.substring(i, end);
                if (starts && said.equals("$")) {
                    ink(out, i, end, comment);
                } else if (starts && SHELL_WORDS.contains(said)) {
                    ink(out, i, end, word);
                    starts = !said.equals("for") && !said.equals("case") && !said.equals("export") && !said.equals("set");
                } else if (starts && said.indexOf('=') > 0) {
                    ink(out, i, i + said.indexOf('='), option);
                } else if (starts) {
                    ink(out, i, end, name);
                    // What these start is a program too.
                    starts = said.equals("sudo") || said.equals("env") || said.equals("exec") || said.equals("time");
                } else if (c == '-' && said.length() > 1) {
                    ink(out, i, end, option);
                }
                i = Math.max(end, i + 1);
                continue;
            }
            if (Character.isDigit(c)) {
                end = i;
                while (end < n && (isWord(s.charAt(end)) || s.charAt(end) == '.')) end++;
                ink(out, i, end, number);
                i = end;
                continue;
            }
            if (isWord(c)) {
                end = wordEnd(s, i);
                String said = s.substring(i, end);
                if (isOwnWord(said, family)) ink(out, i, end, word);
                else if (family == Family.DATA ? isKey(s, end) : end < n && s.charAt(end) == '(') ink(out, i, end, name);
                i = end;
                continue;
            }
            i++;
        }
    }

    private static boolean isOwnWord(String said, Family family) {
        switch (family) {
            case HASH: return HASH_WORDS.contains(said);
            case SLASH: return SLASH_WORDS.contains(said);
            case DASH: return DASH_WORDS.contains(said.toLowerCase(Locale.ROOT));
            case DATA: return DATA_WORDS.contains(said);
            default: return false;
        }
    }

    /** Whether a name in settings ends at {@code end}. */
    private static boolean isKey(String s, int end) {
        while (end < s.length() && s.charAt(end) == ' ') end++;
        return end < s.length() && (s.charAt(end) == ':' || s.charAt(end) == '=');
    }

    /** Where the comment that starts at {@code i} ends; {@code i} for none. */
    private static int comment(String s, int i, Family family) {
        char c = s.charAt(i), next = i + 1 < s.length() ? s.charAt(i + 1) : 0;
        boolean fresh = i == 0 || Character.isWhitespace(s.charAt(i - 1));
        switch (family) {
            case SHELL: case HASH:
                return c == '#' && fresh ? lineEnd(s, i) : i;
            case DATA:
                return (c == '#' || c == ';') && fresh || c == '/' && next == '/' ? lineEnd(s, i) : i;
            case DASH:
                return c == '-' && next == '-' ? lineEnd(s, i) : i;
            case SLASH:
                if (c == '/' && next == '/') return lineEnd(s, i);
                if (c == '/' && next == '*') {
                    int end = s.indexOf("*/", i + 2);
                    return end < 0 ? s.length() : end + 2;
                }
                return i;
            default:
                return i;
        }
    }

    /** Where the quote that opens at {@code i} closes: on its line, but for a shell's, a template's and a tripled one. */
    private static int quoteEnd(String s, int i, Family family) {
        char mark = s.charAt(i);
        String three = "" + mark + mark + mark;
        if (family == Family.HASH && s.startsWith(three, i)) {
            int end = s.indexOf(three, i + 3);
            return end < 0 ? s.length() : end + 3;
        }
        boolean lines = family == Family.SHELL || mark == '`';
        for (int j = i + 1; j < s.length(); j++) {
            char c = s.charAt(j);
            if (c == mark) return j + 1;
            if (c == '\\' && !(family == Family.SHELL && mark == '\'')) j++;
            else if (c == '\n' && !lines) return j;
        }
        // Not closed: in a shell more likely an apostrophe of a word than all that follows.
        return family == Family.SHELL ? lineEnd(s, i) : s.length();
    }

    private static int lineEnd(String s, int from) {
        int end = s.indexOf('\n', from);
        return end < 0 ? s.length() : end;
    }

    private static boolean isWord(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }

    private static int wordEnd(String s, int from) {
        int end = from;
        while (end < s.length() && isWord(s.charAt(end))) end++;
        return end;
    }

    private static int shellWordEnd(String s, int from) {
        int end = from;
        while (end < s.length() && !Character.isWhitespace(s.charAt(end)) && "|&;()\"'".indexOf(s.charAt(end)) < 0) {
            if (end > from && s.charAt(end) == '$') break;
            end++;
        }
        return end;
    }

    private static void ink(SpannableString out, int from, int to, int color) {
        int end = Math.min(to, out.length());
        if (end > from) out.setSpan(new ForegroundColorSpan(color), from, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }
}
