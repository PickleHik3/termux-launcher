package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Guesses from a command's words what it would do. A seat belt for a model's mistakes, never a wall.
 * It reads the shell and Python scripts a command runs; what another program does it cannot know, and
 * that counts as a change. It errs toward asking, so words inside quotes may be read as commands.
 */
public final class BashRisk {
    private static final Pattern PYTHON = Pattern.compile("python[0-9.]*");
    private static final Set<String> ROOT = set("su", "sudo", "tsu", "tsudo", "doas", "reboot", "magisk");
    private static final Set<String> DELETES = set("rm", "rmdir", "shred", "dd", "truncate", "mv", "wipefs", "unlink");
    /** Hands the file after it to a shell. */
    private static final Set<String> SHELLS = set("bash", "sh", "zsh", "dash", "source", ".");
    /** Runs what follows it: the words after are looked at as a command of their own. */
    private static final Set<String> WRAPS = set("source", ".", "command", "env", "nice", "nohup", "time", "exec", "xargs", "eval",
        "bash", "sh", "zsh", "fish", "dash", "busybox", "timeout", "setsid", "stdbuf", "then", "do", "else", "if", "while", "!");
    private static final Set<String> READS = set("ls", "cat", "head", "tail", "grep", "egrep", "fgrep", "rg", "wc", "pwd", "echo",
        "printf", "which", "type", "file", "stat", "du", "df", "ps", "date", "uname", "tree", "sort", "uniq", "cut", "tr",
        "jq", "diff", "cmp", "id", "whoami", "test", "[", "[[", "true", "false", "cd", "less", "more", "basename", "dirname",
        "realpath", "readlink", "sleep", "nproc", "free", "uptime", "hostname", "getprop", "column", "fold", "nl", "tac",
        "md5sum", "sha1sum", "sha256sum", "xxd", "hexdump", "strings", "awk", "printenv", "fd", "locate", "man", "help",
        "seq", "expr", "top", "htop", "pgrep", "lsof", "ip", "ifconfig", "ping", "dig", "nslookup", "export", "set", "fi", "done");
    private static final Set<String> GIT_READS = set("status", "log", "diff", "show", "blame", "ls-files", "rev-parse",
        "describe", "remote", "config", "shortlog", "grep", "reflog", "ls-remote", "cat-file", "fetch", "version", "help");

    /** What may name a place outside the folder a command runs in, for a variable to hold. */
    private static final Pattern REACHES_OUT = Pattern.compile("~|\\.\\.|`|(^|[\\s=\"':])/|\\$\\{?[A-Z_]|\\bread\\b"
        + "|\\$\\((?!\\(|\\s*(ls|seq|basename|date|echo|printf|find|sort)\\b)");
    /** What is no such place though it looks like one: an address, a range, a whole path that may be the chat's own. */
    private static final Pattern ADDRESS = Pattern.compile("\\b[a-z]++://[^\\s\"']*|\\{\\w+\\.\\.\\w+\\}");
    private static final Pattern WHOLE_PATH = Pattern.compile("(?<![\\w.*])~?/[^\\s\"';|&()<>]*");
    /** What a script was handed when it was run. */
    private static final Pattern HANDED = Pattern.compile("\\$\\{?[0-9@*]");
    private static final Pattern GOES = Pattern.compile("(^|[\\s;&|(])(cd|pushd)(?=[\\s;&|)]|$)[ \\t]*(\"[^\"\\n]*\"|'[^'\\n]*'|[^\\s;&|()]*)");
    private static final Pattern HOME = Pattern.compile("\\$HOME\\b|\\$\\{HOME\\}");
    /** To the folder the script lies in. */
    private static final Pattern GOES_HOME = Pattern.compile(
        "\\bcd[ \\t]+(--[ \\t]+)?\"?\\$\\([ \\t]*dirname[ \\t]+(--[ \\t]+)?\"?\\$\\{?(0|BASH_SOURCE)(\\[0\\])?\\}?\"?[ \\t]*\\)\"?");
    /** What sed is told to do: its signs are no commands. Not when the shell fills it in. */
    private static final Pattern SED = Pattern.compile("(\\bsed(?:[ \\t]+-\\S+)*[ \\t]+|[ \\t]-e[ \\t]+)('[^']*'|\"[^\"`(]*\")");

    private BashRisk() {
    }

    private static Set<String> set(String... words) {
        return new HashSet<>(Arrays.asList(words));
    }

    /**
     * The risk of running {@code command}. {@code inChatFolder}: true when it starts in the chat's
     * folder, false for one that starts somewhere nobody knows, as in a terminal.
     */
    @NonNull
    public static Risk of(@NonNull String command, boolean inChatFolder, @NonNull ToolContext context) {
        return of(command, Ground.start(Ground.look(context), inChatFolder, null));
    }

    /** The same without a look at the phone. */
    @VisibleForTesting
    @NonNull
    static Risk of(@NonNull String command, boolean inChatFolder) {
        return of(command, Ground.start(Ground.BLIND, inChatFolder, null));
    }

    /** The lines of the scripts {@code command} runs that make it ask, which the command alone does not show. */
    @NonNull
    public static List<String> why(@NonNull String command, boolean inChatFolder, @NonNull ToolContext context) {
        List<String> lines = new ArrayList<>();
        of(command, Ground.start(Ground.look(context), inChatFolder, lines));
        return lines;
    }

    @NonNull
    static Risk of(@NonNull String command, @NonNull Ground from) {
        InlinePython python = InlinePython.in(plain(command));
        Ground here = ground(python.around, from);
        Risk worst = parts(python.around, here);
        for (String program : python.programs) worst = max(worst, PythonRisk.of(program, here));
        return worst != Risk.READ && OwnTerms.named(command) ? Risk.ALWAYS : worst;
    }

    /** {@code command} without the signs that only look like some of its own. */
    private static String plain(String command) {
        String text = SED.matcher(command).replaceAll("$1s");
        text = HOME.matcher(text).replaceAll("~").replace("{}", "$FOUND");
        // 2>&1 writes no file, and &>file is >file: neither may be split at its &.
        return text.replaceAll("[0-9]*>&[0-9-]+", " ").replaceAll("&>", ">");
    }

    private static Ground ground(String text, Ground from) {
        String at = from.at;
        boolean sure = from.sure;
        boolean stays = from.stays;
        int went = 0;
        for (Matcher goes = GOES.matcher(text); goes.find(); went = goes.end()) {
            String to = bare(goes.group(3));
            // Only at the start does all of the command run there.
            boolean first = text.substring(went, goes.start(2)).replaceAll("[\\s;&(]", "").isEmpty();
            boolean whole = to.startsWith("/") || to.startsWith("~");
            boolean known = !to.isEmpty() && !to.equals("-") && to.indexOf('$') < 0 && to.indexOf('`') < 0 && (whole || at != null);
            at = !known ? null : tidy(whole || at.isEmpty() ? to : at + "/" + to);
            boolean own = known && (at.startsWith("/") || at.startsWith("~") ? from.look.own(at) : !at.startsWith(".."));
            stays = own && (stays || first && whole);
            sure &= first && known;
        }
        return from.at(at, sure, stays, closed(text, from));
    }

    /** {@code a/./b/..} is {@code a}. */
    private static String tidy(String path) {
        List<String> steps = new ArrayList<>();
        for (String step : path.split("/")) {
            int last = steps.size() - 1;
            if (step.equals("..") && last >= 0 && !steps.get(last).equals("..") && !steps.get(last).equals("~")) steps.remove(last);
            else if (!step.isEmpty() && !step.equals(".")) steps.add(step);
        }
        return (path.startsWith("/") ? "/" : "") + String.join("/", steps);
    }

    private static boolean closed(String text, Ground from) {
        Matcher paths = WHOLE_PATH.matcher(ADDRESS.matcher(text).replaceAll(""));
        StringBuffer rest = new StringBuffer();
        while (paths.find()) {
            boolean own = paths.group().startsWith("/dev/") || from.look.own(paths.group());
            paths.appendReplacement(rest, own ? "" : Matcher.quoteReplacement(paths.group()));
        }
        paths.appendTail(rest);
        return !REACHES_OUT.matcher(rest).find() && (from.closed || !HANDED.matcher(text).find());
    }

    private static Risk parts(String text, Ground here) {
        Risk worst = Risk.READ;
        // What $(…) prints is not known, and what stands in it is a command of its own.
        for (String part : text.replace("$(", "$FOUND\n").split("\\|\\||&&|[;|&\\n(){}`]")) worst = max(worst, part(part.trim(), here));
        return worst;
    }

    private static Risk part(String part, Ground here) {
        if (part.isEmpty()) return Risk.READ;
        String[] words = part.split("\\s+");
        Risk worst = Risk.READ;
        // What it writes with > or >>, wherever in the part that stands.
        for (int i = 0; i < words.length; i++) {
            String word = words[i];
            int sign = word.indexOf('>');
            if (sign < 0 || word.startsWith(">&", sign) || (sign > 0 && word.charAt(sign - 1) == '\\')) continue;
            String target = word.substring(sign + (word.startsWith(">>", sign) ? 2 : 1));
            if (target.isEmpty() && i + 1 < words.length) target = words[i + 1];
            target = bare(target);
            if (!target.isEmpty()) worst = max(worst, here.writes(target));
        }
        int first = 0;
        boolean byShell = false;
        while (first < words.length) {
            String word = bare(words[first]);
            // xargs hands the command paths nobody sees here.
            if (name(word).equals("xargs")) here = here.fed();
            byShell |= SHELLS.contains(name(word));
            // VAR=value before a command, a wrapper, or a wrapper's own option or number.
            boolean skipped = word.matches("[A-Za-z_][A-Za-z0-9_]*=.*") || WRAPS.contains(name(word))
                || (first > 0 && (word.startsWith("-") || word.matches("[0-9.]+[smhd]?")));
            if (!skipped) break;
            first++;
        }
        if (first >= words.length) return worst;
        String[] rest = Arrays.copyOfRange(words, first + 1, words.length);
        String command = name(bare(words[first]));
        // A script does what its lines do: a delete in it is a delete, though the command names none.
        worst = max(worst, PYTHON.matcher(command).matches() ? python(rest, here) : script(bare(words[first]), byShell, here));
        return max(worst, command(command, rest, here));
    }

    /** What the script {@code named} does, READ when it is none that can be read. */
    private static Risk script(String named, boolean byShell, Ground here) {
        String text = here.tooDeep() ? null : here.look.text(here.whole(named));
        if (text == null) return Risk.READ;
        String first = text.startsWith("#!") ? text.substring(0, Math.max(0, text.indexOf('\n'))) : "";
        if (!byShell && (named.endsWith(".py") || first.contains("python"))) return PythonRisk.of(text, here.script(named));
        if (!byShell && !named.endsWith(".sh") && !named.endsWith(".bash") && !named.endsWith(".zsh")
            && !first.endsWith("sh") && !first.contains("sh ")) return Risk.READ;
        int slash = named.lastIndexOf('/');
        text = GOES_HOME.matcher(text).replaceAll(Matcher.quoteReplacement("cd " + (slash < 0 ? "." : named.substring(0, slash))));
        Risk worst = of(text, here.script(named).quiet());
        if (here.why != null && worst.compareTo(Risk.OVERWRITE) >= 0) shows(text, ground(plain(text), here.script(named)));
        return worst;
    }

    /** Finds the lines of a script that make it ask, or those of a script it runs in its turn. */
    private static void shows(String text, Ground here) {
        for (String line : text.split("\n")) {
            if (line.trim().isEmpty() || line.trim().startsWith("#")) continue;
            int before = here.why.size();
            InlinePython python = InlinePython.in(plain(line));
            Risk risk = parts(python.around, here);
            for (String program : python.programs) risk = max(risk, PythonRisk.of(program, here.quiet()));
            boolean asks = risk.compareTo(Risk.OVERWRITE) >= 0 || OwnTerms.named(line);
            if (asks && here.why.size() == before) here.shows(line.trim());
        }
    }

    /** {@code python [options] file}: what the program in it does. */
    private static Risk python(String[] rest, Ground here) {
        for (int i = 0; i < rest.length; i++) {
            String word = bare(rest[i]);
            if (word.equals("-c") || word.equals("-") || word.startsWith("<")) return Risk.READ;
            if (word.equals("-m")) {
                if (i + 1 >= rest.length) return Risk.READ;
                String module = bare(rest[i + 1]);
                return module.equals("pip") ? command(module, Arrays.copyOfRange(rest, i + 2, rest.length), here)
                    : program(module.replace('.', '/') + ".py", here);
            }
            if (word.equals("-W") || word.equals("-X")) i++;
            else if (!word.startsWith("-")) return program(word, here);
        }
        return Risk.READ;
    }

    private static Risk program(String named, Ground here) {
        String text = here.tooDeep() ? null : here.look.text(here.whole(named));
        return text == null ? Risk.READ : PythonRisk.of(text, here.script(named));
    }

    private static Risk command(String command, String[] rest, Ground here) {
        if (ROOT.contains(command)) return Risk.ALWAYS;
        if (command.equals("launcherctl") && has(rest, "root", "reboot", "bootloader", "recovery")) return Risk.ALWAYS;
        // The launcher's settings are the user's own, like their files; the launcher tool changes them with Undo.
        // What it prints goes to the model's service: the user's notifications are asked about each time.
        if (command.equals("launcherctl") && has(rest, "notifications")) return Risk.ALWAYS;
        if (command.equals("launcherctl") && has(rest, "config") && OwnTerms.set(rest)) return Risk.ALWAYS;
        if (command.equals("launcherctl")) return has(rest, "config") && has(rest, "set") ? Risk.OVERWRITE
            : has(rest, "get", "list", "export", "battery") ? Risk.READ : Risk.CHANGE;
        if (command.startsWith("mkfs")) return Risk.DESTRUCTIVE;
        if (DELETES.contains(command)) {
            // dd names its file as of=path.
            boolean named = false;
            for (String word : rest) {
                String path = bare(word);
                if (path.startsWith("of=")) path = path.substring(3);
                else if (path.isEmpty() || path.startsWith("-") || path.contains("=")) continue;
                named = true;
                if (here.loses(path) == Risk.DESTRUCTIVE) return Risk.DESTRUCTIVE;
            }
            // What it deletes stands where it cannot be read.
            return named ? Risk.CHANGE : Risk.DESTRUCTIVE;
        }
        switch (command) {
            case "git":
                return git(rest);
            case "find":
                return has(rest, "-delete") || has(rest, "-exec", "-execdir", "-ok") ? execs(rest, here) : Risk.READ;
            case "sed":
                if (!has(rest, "-i", "--in-place") && !hasStart(rest, "-i")) return Risk.READ;
                return sed(rest, here);
            case "cp":
            case "install":
                return copies(rest, here);
            case "curl":
            case "wget":
                return fetches(command, rest, here);
            case "pkg":
            case "apt":
            case "apt-get":
            case "pacman":
            case "pip":
            case "pip3":
            case "npm":
            case "cargo":
            case "nix-env":
                return has(rest, "remove", "uninstall", "purge", "autoremove", "-R", "-Rs", "-Rns", "clean", "-e", "--uninstall")
                    ? Risk.DESTRUCTIVE : has(rest, "list", "search", "show", "info", "list-installed", "-Q", "-Qs", "-Ss", "-q")
                    ? Risk.READ : Risk.CHANGE;
            case "chmod":
            case "chown":
                return has(rest, "-R", "--recursive") ? Risk.OVERWRITE : Risk.CHANGE;
            case "kill":
            case "pkill":
            case "killall":
                // Ends a program, maybe the user's own; nothing of theirs on disk is lost by it. -0 and -l only look.
                return has(rest, "-0", "-l", "-L") ? Risk.READ : Risk.OVERWRITE;
            case "tee":
                Risk writes = Risk.CHANGE;
                for (String word : rest) if (!word.startsWith("-") && !bare(word).isEmpty()) writes = max(writes, here.writes(bare(word)));
                return writes;
            default:
                return READS.contains(command) ? Risk.READ : Risk.CHANGE;
        }
    }

    private static Risk git(String[] rest) {
        String verb = "";
        for (String word : rest) {
            if (word.startsWith("-")) continue;
            verb = bare(word);
            break;
        }
        if (verb.equals("reset") && has(rest, "--hard")) return Risk.DESTRUCTIVE;
        if (verb.equals("clean") || verb.equals("restore") || verb.equals("rm") || verb.equals("filter-branch")) return Risk.DESTRUCTIVE;
        if (verb.equals("checkout") && has(rest, "--", ".", "-f", "--force")) return Risk.DESTRUCTIVE;
        if (verb.equals("push") && has(rest, "-f", "--force", "--force-with-lease", "--delete", "--mirror")) return Risk.DESTRUCTIVE;
        if (verb.equals("branch") && has(rest, "-D", "-d", "--delete")) return Risk.DESTRUCTIVE;
        if (verb.equals("stash") && has(rest, "drop", "clear")) return Risk.DESTRUCTIVE;
        if (verb.equals("branch") || verb.equals("tag") || verb.equals("stash")) return rest.length <= 1 || has(rest, "list", "-l", "-a", "-r", "-v", "-vv") ? Risk.READ : Risk.CHANGE;
        return GIT_READS.contains(verb) ? Risk.READ : Risk.CHANGE;
    }

    /** {@code find … -exec cmd}: what the command it runs would do; {@code -delete} deletes. */
    private static Risk execs(String[] rest, Ground here) {
        if (has(rest, "-delete")) return Risk.DESTRUCTIVE;
        for (int i = 0; i + 1 < rest.length; i++) {
            if (!rest[i].equals("-exec") && !rest[i].equals("-execdir") && !rest[i].equals("-ok")) continue;
            String command = name(bare(rest[i + 1]));
            // What find hands it are found paths, not the chat's folder for sure.
            if (DELETES.contains(command)) return Risk.DESTRUCTIVE;
            return max(Risk.CHANGE, command(command, Arrays.copyOfRange(rest, i + 2, rest.length), here.fed()));
        }
        return Risk.CHANGE;
    }

    private static boolean has(String[] words, String... any) {
        for (String word : words) {
            String bare = bare(word);
            for (String one : any) if (bare.equals(one)) return true;
        }
        return false;
    }

    /** In place: which files, after the word that says what to do with them. */
    private static Risk sed(String[] rest, Ground here) {
        Risk worst = Risk.CHANGE;
        boolean told = false;
        for (int i = 0; i < rest.length; i++) {
            String word = bare(rest[i]);
            if (word.equals("-e") || word.equals("-f") || word.equals("--expression") || word.equals("--file")) {
                told = true;
                i++;
            } else if (!word.isEmpty() && !word.startsWith("-")) {
                if (told) worst = max(worst, here.writes(word));
                told = true;
            }
        }
        return worst;
    }

    private static Risk copies(String[] rest, Ground here) {
        List<String> paths = new ArrayList<>();
        for (String word : rest) if (!word.startsWith("-") && !bare(word).isEmpty()) paths.add(bare(word));
        Risk worst = Risk.CHANGE;
        if (has(rest, "-n", "--no-clobber")) return worst;
        for (int i = 0; i + 1 < paths.size(); i++) worst = max(worst, here.puts(paths.get(i), paths.get(paths.size() - 1)));
        return worst;
    }

    private static Risk fetches(String command, String[] rest, Ground here) {
        Risk worst = Risk.CHANGE;
        for (int i = 0; i + 1 < rest.length; i++) {
            boolean names = rest[i].matches(command.equals("curl") ? "-[a-zA-Z#]*o|--output" : "-[a-zA-Z]*[oO]|--output-document|--output-file");
            if (names && !rest[i + 1].equals("-")) worst = max(worst, here.writes(bare(rest[i + 1])));
        }
        return worst;
    }

    private static boolean hasStart(String[] words, String start) {
        for (String word : words) if (bare(word).startsWith(start) && !bare(word).startsWith("--")) return true;
        return false;
    }

    private static String bare(String word) {
        return word.replace("\"", "").replace("'", "");
    }

    /** {@code /usr/bin/rm} is {@code rm}. */
    private static String name(String word) {
        int slash = word.lastIndexOf('/');
        return slash < 0 ? word : word.substring(slash + 1);
    }

    private static Risk max(Risk a, Risk b) {
        return a.compareTo(b) >= 0 ? a : b;
    }
}
