package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.Risk;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;


/**
 * Guesses from a command's words what it would do. A seat belt for a model's mistakes, never a wall:
 * a command can hide what it does in a script, a variable or a program this has not heard of, and
 * those count as a change. It errs toward asking, so words inside quotes may be read as commands.
 */
public final class BashRisk {
    private static final Set<String> ROOT = set("su", "sudo", "tsu", "tsudo", "doas", "reboot", "magisk");
    private static final Set<String> DELETES = set("rm", "rmdir", "shred", "dd", "truncate", "mv", "wipefs", "unlink");
    /** Runs what follows it: the words after are looked at as a command of their own. */
    /** Hands the file after it to a shell. */
    private static final Set<String> SHELLS = set("bash", "sh", "zsh", "dash", "source", ".");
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
    public static Risk of(@NonNull String command, boolean inChatFolder) {
        return of(command, inChatFolder, BLIND);
    }

    /** What a command's words name on the phone, for the guess to look at. */
    public interface Look {
        /**
         * Whether a file named with its whole path ({@code /…} or {@code ~/…}) is there. Writing to one
         * that is not makes a file and overwrites nothing.
         */
        boolean exists(@NonNull String path);

        /** Whether a file named with its whole path lies in the chat's own folder. */
        boolean own(@NonNull String path);

        /**
         * The text of the shell script {@code path} names, or null when it is none that can be read.
         * {@code byShell}: it was handed to a shell ({@code bash x}), so it is one whatever its name.
         */
        @Nullable String script(@NonNull String path, boolean byShell);
    }

    /** Sees nothing: every file may be there, and no script can be read. */
    private static final Look BLIND = new Look() {
        @Override public boolean exists(@NonNull String path) {
            return true;
        }

        @Override public boolean own(@NonNull String path) {
            return false;
        }

        @Nullable @Override public String script(@NonNull String path, boolean byShell) {
            return null;
        }
    };

    /** A command with any of these may name a place outside the folder it runs in through a variable. */
    private static final java.util.regex.Pattern REACHES_OUT = java.util.regex.Pattern.compile(
        "~|\\.\\.|\\$\\(|`|(^|[\\s=\"':])/|\\$\\{?[A-Z_]|\\bread\\b");

    /** A script that runs a script that runs a script: this deep and no further. */
    private static final int SCRIPTS_DEEP = 3;

    @NonNull
    public static Risk of(@NonNull String command, boolean inChatFolder, @NonNull Look look) {
        return of(command, inChatFolder, look, 0);
    }

    private static Risk of(String command, boolean inChatFolder, Look look, int depth) {
        // A command that goes elsewhere first writes elsewhere: no path of it counts as the chat's folder.
        boolean stays = inChatFolder && !command.matches("(?s).*(^|[\\s;&|(])(cd|pushd)\\s.*");
        // A variable can only hold a place below the folder when nothing in the command names another.
        boolean closed = stays && !REACHES_OUT.matcher(command).find();
        Risk worst = Risk.READ;
        // 2>&1 writes no file, and &>file is >file: neither may be split at its &.
        command = command.replaceAll("[0-9]*>&[0-9-]+", " ").replaceAll("&>", ">");
        for (String part : command.split("\\|\\||&&|[;|&\\n(){}`]|\\$\\(")) {
            Risk risk = part(part.trim(), stays, closed, look, depth);
            if (risk.compareTo(worst) > 0) worst = risk;
        }
        return worst;
    }

    private static Risk part(String part, boolean stays, boolean closed, Look look, int depth) {
        if (part.isEmpty()) return Risk.READ;
        String[] words = part.split("\\s+");
        Risk worst = Risk.READ;
        // What it writes with > or >>, wherever in the part that stands.
        for (int i = 0; i < words.length; i++) {
            String word = words[i];
            int at = word.indexOf('>');
            if (at < 0 || word.startsWith(">&", at) || (at > 0 && word.charAt(at - 1) == '\\')) continue;
            boolean appends = word.startsWith(">>", at);
            String target = word.substring(at + (appends ? 2 : 1));
            if (target.isEmpty() && i + 1 < words.length) target = words[i + 1];
            target = bare(target);
            if (target.isEmpty() || target.equals("/dev/null") || target.equals("/dev/stderr") || target.equals("/dev/stdout")) continue;
            boolean makes = (target.startsWith("/") || target.startsWith("~/")) && !target.contains("$") && !target.contains("*")
                && !look.exists(target);
            // Adding to a file of the user's changes it as writing over it does.
            worst = max(worst, makes || own(target, stays, closed, look) ? Risk.CHANGE : Risk.OVERWRITE);
        }
        int first = 0;
        boolean fed = false;
        boolean byShell = false;
        while (first < words.length) {
            String word = bare(words[first]);
            // xargs hands the command paths nobody sees here.
            fed |= name(word).equals("xargs");
            byShell |= SHELLS.contains(name(word));
            // VAR=value before a command, a wrapper, or a wrapper's own option or number.
            boolean skipped = word.matches("[A-Za-z_][A-Za-z0-9_]*=.*") || WRAPS.contains(name(word))
                || (first > 0 && (word.startsWith("-") || word.matches("[0-9.]+[smhd]?")));
            if (!skipped) break;
            first++;
        }
        if (first >= words.length) return worst;
        // A script does what its lines do: a delete in it is a delete, though the command names none.
        String script = depth >= SCRIPTS_DEEP ? null : look.script(bare(words[first]), byShell);
        if (script != null) worst = max(worst, of(script, stays, look, depth + 1));
        String command = name(bare(words[first]));
        String[] rest = Arrays.copyOfRange(words, first + 1, words.length);
        return max(worst, command(command, rest, stays && !fed, closed && !fed, look));
    }

    private static Risk command(String command, String[] rest, boolean stays, boolean closed, Look look) {
        if (ROOT.contains(command)) return Risk.ALWAYS;
        if (command.equals("launcherctl") && has(rest, "root", "reboot", "bootloader", "recovery")) return Risk.ALWAYS;
        // The launcher's settings are the user's own, like their files; the launcher tool changes them with Undo.
        // What it prints goes to the model's service: the user's notifications are asked about each time.
        if (command.equals("launcherctl") && has(rest, "notifications")) return Risk.ALWAYS;
        if (command.equals("launcherctl")) return has(rest, "config") && has(rest, "set", "apply") ? Risk.OVERWRITE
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
                if (!own(path, stays, closed, look)) return Risk.DESTRUCTIVE;
            }
            return named || stays ? Risk.CHANGE : Risk.DESTRUCTIVE;
        }
        switch (command) {
            case "git":
                return git(rest);
            case "find":
                return has(rest, "-delete") || has(rest, "-exec", "-execdir", "-ok") ? execs(rest, stays, look) : Risk.READ;
            case "sed":
                if (!has(rest, "-i", "--in-place") && !hasStart(rest, "-i")) return Risk.READ;
                // In place: a file of the chat's own is its to change. Which word is the file is not told, so all must be.
                for (String word : rest) {
                    String path = bare(word);
                    if (path.isEmpty() || path.startsWith("-")) continue;
                    boolean place = path.startsWith("/") || path.startsWith("~") || path.contains("..") || path.contains("$");
                    if (place ? !own(path, stays, closed, look) : !stays) return Risk.OVERWRITE;
                }
                return Risk.CHANGE;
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
                // Ends a program, maybe the user's own; nothing of theirs on disk is lost by it.
                return Risk.OVERWRITE;
            case "tee":
                for (String word : rest) {
                    String path = bare(word);
                    if (path.startsWith("-") || path.isEmpty()) continue;
                    if (!own(path, stays, closed, look)) return Risk.OVERWRITE;
                }
                return Risk.CHANGE;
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
    private static Risk execs(String[] rest, boolean stays, Look look) {
        if (has(rest, "-delete")) return Risk.DESTRUCTIVE;
        for (int i = 0; i + 1 < rest.length; i++) {
            if (!rest[i].equals("-exec") && !rest[i].equals("-execdir") && !rest[i].equals("-ok")) continue;
            String command = name(bare(rest[i + 1]));
            // What find hands it are found paths, not the chat's folder for sure.
            if (DELETES.contains(command)) return Risk.DESTRUCTIVE;
            return max(Risk.CHANGE, command(command, Arrays.copyOfRange(rest, i + 2, rest.length), stays, false, look));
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

    /**
     * Whether {@code path} is the chat's own: below the folder the command starts in, or named whole
     * and lying in the chat's folder. One held in a variable counts only in a {@code closed} command.
     */
    private static boolean own(String path, boolean stays, boolean closed, Look look) {
        if (path.isEmpty() || path.equals(".") || path.equals("..") || path.startsWith("../") || path.contains("/../")
            || path.endsWith("/..")) return false;
        if (path.startsWith("/") || path.startsWith("~")) return !path.contains("$") && !path.contains("*") && look.own(path);
        return path.contains("$") ? closed : stays;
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
