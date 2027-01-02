package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.Risk;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What one program does with the words it is given, for {@link BashRisk}, which finds the programs in
 * a command. One that is not known here changes something.
 */
final class CommandRisk {
    private static final Set<String> ROOT = set("su", "sudo", "tsu", "tsudo", "doas", "reboot", "magisk");
    private static final Set<String> DELETES = set("rm", "rmdir", "shred", "dd", "truncate", "mv", "wipefs", "unlink", "rename", "srm", "trash-put");
    private static final Set<String> READS = set("ls", "cat", "bat", "batcat", "eza", "head", "tail", "grep", "egrep", "fgrep", "rg", "wc", "pwd", "echo",
        "printf", "which", "type", "file", "stat", "du", "df", "ps", "date", "uname", "cut", "tr",
        "jq", "diff", "cmp", "id", "whoami", "test", "[", "[[", "true", "false", "less", "more", "basename", "dirname",
        "realpath", "readlink", "sleep", "nproc", "free", "uptime", "hostname", "getprop", "column", "fold", "nl", "tac",
        "md5sum", "sha1sum", "sha256sum", "hexdump", "strings", "printenv", "locate", "man", "help",
        "seq", "expr", "top", "htop", "pgrep", "lsof", "ip", "ifconfig", "ping", "dig", "nslookup", "export", "set", "fi", "done",
        "for", "case", "esac", "select", "read", "break", "continue", "return", "exit", "local", "declare", "shift", "unset", "wait", ":", "cd", "pushd", "popd");
    private static final Set<String> GIT_READS = set("status", "log", "diff", "show", "blame", "ls-files", "rev-parse",
        "describe", "shortlog", "grep", "ls-remote", "cat-file", "fetch", "version", "help");
    /** Send something out in the user's name. */
    private static final Set<String> SENDS = set("termux-sms-send", "termux-telephony-call");
    /** Print what is the user's own business, which then goes to the model's service: asked about as notifications are. */
    private static final Set<String> PRIVATE = set("termux-sms-list", "termux-sms-inbox", "termux-call-log", "termux-contact-list",
        "termux-notification-list", "termux-clipboard-get");
    private static final String SQL_WRITES = "(?is).*\\b(delete|drop|update|insert|replace|alter|create)\\b.*";
    /** A text in an awk program or what it prints in parentheses, and what writes a file or runs a command once those are out of the way. */
    private static final Pattern AWK_TEXT = Pattern.compile("(?<=\\bprintf?)\\s*\\([^()]*\\)|\"[^\"\\\\]*+(?:\\\\.[^\"\\\\]*+)*+\"", Pattern.DOTALL);
    private static final Pattern AWK_WRITES = Pattern.compile("\\bsystem\\s*\\(|\\bprintf?\\b[^;}\n]*(>|(?<!\\|)\\|(?!\\|))|\\|\\s*getline");
    private static final Pattern SED_WRITES = Pattern.compile("(?:^|[;/}0-9$\\s])[wW]\\s+([^\\s;]+)");
    private static final Pattern JOINED = Pattern.compile("-[a-zA-Z]*?[oOP]([~/.$].*)");
    private static final String VERSION = "v?[0-9][0-9.]*";

    private CommandRisk() {
    }

    static boolean writesSql(String text) {
        return text.matches(SQL_WRITES);
    }

    static Set<String> set(String... words) {
        return new HashSet<>(Arrays.asList(words));
    }

    @NonNull
    static Risk of(@NonNull String command, @NonNull String[] rest, @NonNull Ground here) {
        Risk phone = PhoneRisk.of(command, rest, here);
        if (phone != null) return phone;
        if (command.equals("reboot")) return PhoneRisk.restarts(rest, here);
        if (ROOT.contains(command) || PRIVATE.contains(command)) return Risk.ALWAYS;
        if (rest.length == 1 && rest[0].matches("--help|--version")) return Risk.READ;
        if (SENDS.contains(command) || command.startsWith("mkfs")) return Risk.DESTRUCTIVE;
        if (command.equals("mv")) return moves(rest, here);
        if (DELETES.contains(command)) return command.equals("dd") ? images(rest, here) : deletes(rest, here);
        List<String> named = named(rest);
        switch (command) {
            case "launcherctl":
                return launcher(rest, named, here);
            case "git":
                return git(rest, here);
            case "find":
                return finds(rest, here);
            case "fd":
            case "fdfind":
                for (int i = 0; i < rest.length; i++) {
                    if (rest[i].matches("-[a-zA-Z]*[xX]|--exec|--exec-batch")) return found(from(rest, i + 1), here.fed(false));
                }
                return Risk.READ;
            case "ssh":
                for (int i = 0; i < rest.length; i++) {
                    if (rest[i].startsWith("-")) i += rest[i].matches("-[a-zA-Z]*[bcDEeFIiJLlmOopQRSWw]") ? 1 : 0;
                    else return max(Risk.CHANGE, elsewhere(from(rest, i + 1 < rest.length && rest[i + 1].equals("--") ? i + 2 : i + 1), here));
                }
                return Risk.CHANGE;
            case "proot-distro":
                if (first(named, "list")) return Risk.READ;
                if (first(named, "remove", "reset", "restore")) return Risk.DESTRUCTIVE;
                return max(Risk.CHANGE, BashRisk.words(from(rest, after(rest, "--")), null, here.away()));
            case "sed":
                // Its w writes a file of its own.
                for (String word : rest) {
                    Matcher into = SED_WRITES.matcher(word);
                    while (into.find()) if (here.lasting(into.group(1), false, null)) return here.hit(into.group(1));
                }
                return hasLike(rest, "--in-place.*|-[nErsuz]*i.*") ? inPlace(rest, "-[nErsuzi]*[ef]", here) : Risk.READ;
            case "perl":
            case "ruby":
                return hasLike(rest, "-[pnlaw0-9]*i.*") ? inPlace(rest, "-[a-zA-Z0-9]*e", here) : Risk.CHANGE;
            case "awk":
            case "gawk":
                if (has(rest, "inplace")) return each(named, here);
                // Its program may write files and run commands of its own.
                if (PhoneRisk.named(String.join(" ", rest)) && AWK_WRITES.matcher(AWK_TEXT.matcher(String.join(" ", rest)).replaceAll("\"\"")).find()) return Risk.ALWAYS;
                return AWK_WRITES.matcher(AWK_TEXT.matcher(String.join(" ", rest)).replaceAll("\"\"")).find() ? Risk.OVERWRITE : Risk.READ;
            case "mogrify":
            case "sponge":
                return each(named, here);
            case "pandoc":
                String made = value(rest, 'o', "--output");
                return made == null ? Risk.CHANGE : max(Risk.CHANGE, here.writes(made));
            case "scp":
                if (named.size() < 2 || named.get(named.size() - 1).indexOf(':') > 0) return Risk.CHANGE;
                named.replaceAll(path -> path.substring(path.indexOf(':') + 1));
                return copies(rest, named, here);
            case "sort":
            case "tree":
                String into = value(rest, 'o', "--output");
                return into == null ? Risk.READ : here.writes(into);
            case "xxd":
                named = named(rest, "-[lscgo]|-(len|seek|cols|groupsize)");
                return named.size() > 1 ? max(Risk.CHANGE, here.writes(named.get(1))) : Risk.READ;
            case "uniq":
                return named.size() > 1 ? here.writes(named.get(1)) : Risk.READ;
            case "cp":
            case "install":
                return adds(copies(rest, named, here), has(rest, "-n", "--no-clobber"));
            case "ln":
                return flag(rest, 'f', "--force") ? copies(rest, named, here) : Risk.CHANGE;
            case "rsync":
                return rsync(rest, here);
            case "tar":
            case "bsdtar":
                return tar(rest, here);
            case "zip":
                if (flag(rest, 'm', "--move")) return max(Risk.DESTRUCTIVE, takes(named, here));
                return named.isEmpty() ? Risk.CHANGE : max(Risk.CHANGE, here.writes(named.get(0)));
            case "unzip":
                if (hasLike(rest, "-[ltpvzZ]+")) return Risk.READ;
                return adds(fills(value(rest, 'd', "-d"), here), flag(rest, 'n', "-n"));
            case "7z":
            case "7za":
            case "7zz":
                return sevenZip(rest, named, here);
            case "gzip":
            case "gunzip":
            case "bzip2":
            case "bunzip2":
            case "xz":
            case "unxz":
                // Each file gives way to its other form.
                return hasLike(rest, "-[a-z0-9]*[cklt][a-z0-9]*|--(stdout|to-stdout|keep|list|test)") ? Risk.CHANGE : each(named, here);
            case "patch":
                if (has(rest, "--dry-run")) return Risk.READ;
                return named.isEmpty() ? fills(value(rest, 'd', "--directory"), here) : max(Risk.CHANGE, here.writes(named.get(0)));
            case "curl":
            case "wget":
                return fetches(command, rest, here);
            case "ffmpeg":
                return has(rest, "-y") && !named.isEmpty() ? max(Risk.CHANGE, here.writes(named.get(named.size() - 1))) : Risk.CHANGE;
            case "sqlite3":
                return !named.isEmpty() && (String.join(" ", rest).matches(SQL_WRITES) || hasLike(rest, "(?s).*\\.(restore|read|import|clone|save)\\b.*"))
                    ? max(Risk.CHANGE, here.writes(named.get(0))) : Risk.CHANGE;
            case "tee":
                return each(named, here);
            case "chmod":
            case "chown":
                return flag(rest, 'R', "--recursive") ? allBelow(named, here) : Risk.CHANGE;
            case "crontab":
                return flag(rest, 'l', "-l") ? Risk.READ : flag(rest, 'r', "-r") ? Risk.DESTRUCTIVE : Risk.OVERWRITE;
            case "kill":
            case "pkill":
            case "killall":
                // Ends a program, maybe the user's own; nothing of theirs on disk is lost by it. -0 and -l only look.
                if (has(rest, "-0", "-l", "-L")) return Risk.READ;
                // The one this command has started itself.
                for (String each : named) if (!each.equals(ShellLine.CHILD) && !each.matches("%\\d+")) return Risk.OVERWRITE;
                return named.isEmpty() ? Risk.OVERWRITE : Risk.CHANGE;
            case "tmux":
                return max(hasLike(rest, "kill-.*") ? Risk.OVERWRITE : Risk.CHANGE, given(rest, here));
            case "gh":
                named = named(rest, "-R|--repo|-X|--method");
                return named.size() > 1 && named.get(1).equals("delete") || has(rest, "DELETE", "-XDELETE", "--method=DELETE") ? Risk.DESTRUCTIVE : Risk.CHANGE;
            case "rclone":
                return first(named, "sync", "move", "moveto", "delete", "deletefile", "purge", "rmdir", "rmdirs", "cleanup", "dedupe") ? Risk.DESTRUCTIVE : Risk.CHANGE;
            case "termux-restore":
            case "termux-reset":
                return Risk.DESTRUCTIVE;
            case "termux-backup":
                return each(named, here);
            case "pacman":
                return hasLike(rest, "-R.*|--remove") ? Risk.DESTRUCTIVE : hasLike(rest, "-Q.*|-S[a-z]*[sig]|--query") ? Risk.READ : Risk.CHANGE;
            case "nix-env":
                return has(rest, "-e", "--uninstall") ? Risk.DESTRUCTIVE : hasLike(rest, "-q.*|--query") ? Risk.READ : Risk.CHANGE;
            case "dpkg":
                return has(rest, "-r", "-P", "--remove", "--purge") ? Risk.DESTRUCTIVE : hasLike(rest, "-[lLsS]|--list.*|--status|--search") ? Risk.READ : Risk.CHANGE;
            case "pkg":
            case "apt":
            case "apt-get":
            case "pip":
            case "pip3":
            case "npm":
            case "yarn":
            case "pnpm":
            case "bun":
            case "cargo":
            case "gem":
            case "tlstore":
            case "tl":
                return first(named, "remove", "uninstall", "purge", "autoremove", "clean", "rm", "un") ? Risk.DESTRUCTIVE
                    : first(named, "list", "search", "show", "info", "list-installed", "list-all", "files", "ls", "view", "freeze", "outdated")
                    ? Risk.READ : Risk.CHANGE;
            default:
                if (READS.contains(command)) return Risk.READ;
                if (here.phone) return Risk.ALWAYS;
                return max(Risk.CHANGE, given(TELLS.contains(command) ? actions(rest) : rest, here));
        }
    }

    /** Say something to the user, in words that are no command. */
    private static final Set<String> TELLS = set("termux-notification", "termux-toast", "termux-tts-speak", "termux-dialog", "termux-clipboard-set",
        "termux-share", "notify-send");
    private static final Set<String> REACHES = set("rish", "adb", "fastboot", "termux-adb", "termux-fastboot", "su", "sudo", "tsu", "tsudo");

    /** What a notification runs when it is tapped. */
    private static String[] actions(String[] rest) {
        List<String> runs = new ArrayList<>();
        for (int i = 1; i < rest.length; i++) if (rest[i - 1].matches("--(button\\d-)?(action|on-delete)")) runs.add(rest[i]);
        return runs.toArray(new String[0]);
    }

    /** A program not known here may run what it is given: words that lose something when run count as run. */
    static Risk given(@NonNull String[] rest, @NonNull Ground here) {
        Risk worst = Risk.READ;
        for (int i = 0; i < rest.length; i++) {
            String word = rest[i];
            // flock, tmux and their like start what stands after their own words.
            if (REACHES.contains(word.substring(word.lastIndexOf('/') + 1))) return max(worst, BashRisk.words(from(rest, i), null, here.within()));
            if (word.indexOf(' ') < 0 && word.indexOf('\n') < 0) continue;
            Risk risk = BashRisk.of(word, here.within().quiet());
            if (risk.compareTo(Risk.DESTRUCTIVE) >= 0) worst = max(worst, risk);
        }
        return worst;
    }

    /** What another machine is told to run: its shell gets the words as one line. */
    private static Risk elsewhere(String[] words, Ground here) {
        return BashRisk.of(String.join(" ", words), here.away());
    }

    /** A command run with each thing a search finds. */
    private static Risk found(String[] words, Ground here) {
        boolean put = false;
        for (int i = 0; i < words.length; i++) {
            put |= words[i].contains("{}");
            words[i] = words[i].replace("{}", ShellLine.FOUND);
        }
        return BashRisk.words(put ? words : BashRisk.with(words, ShellLine.FOUND), null, here);
    }

    /** {@code dd}, which names its file as {@code of=path}. */
    private static Risk images(String[] rest, Ground here) {
        for (String word : rest) if (word.startsWith("of=")) return here.loses(word.substring(3));
        return Risk.READ;
    }

    /** {@code mv}: what goes is lost where it was, and what comes is judged where it lands. */
    private static Risk moves(String[] rest, Ground here) {
        String folder = value(rest, 't', "--target-directory");
        List<String> named = named(rest);
        if (folder == null && named.size() < 2) return deletes(rest, here);
        String to = folder != null ? folder : named.get(named.size() - 1);
        List<String> from = new ArrayList<>(folder != null ? named : named.subList(0, named.size() - 1));
        from.remove(to);
        Risk worst = Risk.CHANGE;
        for (String each : from) {
            worst = max(worst, here.loses(each));
            Risk lands = here.puts(each, to);
            if (lands == Risk.ALWAYS || lands == Risk.NEVER) worst = max(worst, lands);
        }
        // Outside the chat's folder, the move is a loss to what stood there.
        Risk there = PhoneRisk.partition(to) ? Risk.NEVER : here.own(to) ? Risk.CHANGE : Risk.DESTRUCTIVE;
        return max(worst, there);
    }

    private static Risk deletes(String[] rest, Ground here) {
        boolean named = false;
        Risk worst = Risk.CHANGE;
        for (String path : rest) {
            if (path.isEmpty() || path.startsWith("-")) continue;
            named = true;
            worst = max(worst, here.loses(path));
        }
        // What it deletes stands where it cannot be read.
        return named ? worst : Risk.DESTRUCTIVE;
    }

    /**
     * The launcher's settings and looks are the user's own, like their files; the launcher tool changes
     * them with Undo. What a private place prints goes to the model's service: it is asked about each time.
     */
    private static Risk launcher(String[] rest, List<String> named, Ground here) {
        if (named.isEmpty() || asksHelp(rest)) return Risk.READ;
        // It judges each step itself, by what is on the page, and asks about it: nothing of that is in these words.
        if (rest[0].equals("browser")) return Risk.READ;
        String group = named.get(0);
        String verb = named.size() > 1 ? named.get(1) : "";
        if (group.equals("root") && verb.equals("reboot") || group.equals("action") && hasLike(rest, "device\\.restart.*")) return PhoneRisk.restarts(rest, here);
        if (has(rest, "root", "reboot", "bootloader", "recovery") || group.equals("notifications")) return Risk.ALWAYS;
        switch (group) {
            case "run":
            case "start":
                return givesWork(rest) ? Risk.CHANGE : runs(rest, here);
            case "send":
                return sends(rest, here);
            // A program's own terminals. Whose they are, the launcher sees to.
            case "status":
            case "read":
            case "wait":
            case "stop":
                return Risk.READ;
            case "config":
            case "settings":
                if (verb.equals("apply")) {
                    if (here.ahead && !here.askedAgain) return Risk.ALWAYS;
                    // What came through a pipe launcherctl hands on behind the dash when it asks.
                    boolean piped = has(rest, "-");
                    String held = named.size() != 3 ? null : piped ? named.get(2) : here.text(named.get(2));
                    // A script may keep launcherctl from asking, out of sight.
                    return held == null && here.askedAgain && here.file == null || !OwnTerms.applies(held, here.look) ? Risk.OVERWRITE : Risk.ALWAYS;
                }
                return OwnTerms.set(rest) ? Risk.ALWAYS : verb.equals("set") ? Risk.OVERWRITE : Risk.READ;
            case "look":
            case "layout":
            case "wallpaper":
                // A file of the chat's, as with screenshot: the launcher stays as it is.
                if (verb.equals("picture")) return max(Risk.CHANGE, here.writes(named.get(named.size() - 1)));
                return verb.equals("get") ? Risk.READ : Risk.OVERWRITE;
            case "home":
                return verb.equals("get") || verb.equals("widgets") ? Risk.READ : Risk.OVERWRITE;
            case "state":
                return verb.equals("restore") ? OwnTerms.homeIsLocked(here.look) ? Risk.ALWAYS : Risk.OVERWRITE : verb.equals("save") ? Risk.CHANGE : Risk.READ;
            case "clipboard":
                return verb.equals("paste") ? Risk.ALWAYS : Risk.CHANGE;
            case "agent":
                return verb.equals("install-hooks") ? Risk.OVERWRITE : Risk.CHANGE;
            case "pane":
            case "window":
                // A terminal of the user's: typing in it asks each time, as it does through the terminal tools.
                if (verb.equals("write")) return Risk.ALWAYS;
                if (verb.equals("read") || verb.equals("close")) return Risk.OVERWRITE;
                if (!verb.equals("open")) return verb.equals("focus") || verb.equals("resize") ? Risk.CHANGE : Risk.READ;
                return max(Risk.CHANGE, BashRisk.words(opened(rest), null, here.fed(false)));
            case "workspace":
                return verb.equals("list") ? Risk.READ : Risk.CHANGE;
            case "action":
                return verb.equals("list") ? Risk.READ : Risk.CHANGE;
            case "screenshot":
                return max(Risk.CHANGE, here.writes(named.get(named.size() - 1)));
            case "volume":
                return named.size() > 2 ? Risk.CHANGE : Risk.READ;
            case "apps":
            case "battery":
            case "linux-apps":
            case "x11":
                return Risk.READ;
            default:
                return Risk.CHANGE;
        }
    }

    /** {@code start NAME --agent CODEX -- WORDS} runs no command: the agent is asked about each of its own steps. */
    private static boolean givesWork(String[] rest) {
        boolean agent = false;
        for (int i = 1; i < rest.length && rest[0].equals("start"); i++) {
            if (rest[i].equals("--")) return agent;
            if (!rest[i].matches("[\\w.,=:/~+@-]+")) return false;
            agent |= rest[i].equals("--agent") || rest[i].startsWith("--agent=");
        }
        return false;
    }

    /** What {@code run NAME -- CMD} runs, in a terminal that may stand in any folder: one word is a shell's line, several a program's. */
    private static Risk runs(String[] rest, Ground here) {
        Ground there = here.fed(false).at(null, false, false, false);
        for (int i = 1; i < rest.length; i++) {
            if (rest[i].equals("--")) {
                String[] command = from(rest, i + 1);
                return command.length == 1 ? BashRisk.of(command[0], there) : BashRisk.words(command, null, there);
            }
            // May be anything once it runs, a command too.
            if (!rest[i].matches("[\\w.,=:/~+@-]+")) return Risk.DESTRUCTIVE;
        }
        return Risk.READ;
    }

    /** What {@code send NAME TEXT} types at a program that runs, which may be a shell. */
    private static Risk sends(String[] rest, Ground here) {
        if (rest.length > 2 && rest[2].startsWith("--key")) {
            return rest[rest.length - 1].matches("(?i)(--key=)?ctrl\\+c") ? Risk.READ : Risk.CHANGE;
        }
        int at = rest.length > 2 && rest[2].equals("--") ? 3 : 2;
        Ground there = here.fed(false).at(null, false, false, false);
        return max(Risk.CHANGE, BashRisk.typed(String.join(" ", from(rest, at)), there, there.within()));
    }

    /** The commands of launcherctl whose second word is a verb; what follows the others may be a text. */
    private static final Set<String> WITH_VERBS = new HashSet<>(Arrays.asList("workspace", "window", "pane", "agent", "clipboard",
        "keyboard", "wallpaper", "state", "root", "action", "config", "settings", "look", "layout", "home", "motion-log", "x11", "media"));

    /**
     * Whether launcherctl only prints its help: asked for first, or right after a command or its verb.
     * Further on it may be the value of an option, or belong to a text or the command a new pane runs.
     */
    private static boolean asksHelp(String[] rest) {
        int most = rest.length > 0 && WITH_VERBS.contains(rest[0]) ? 3 : 2;
        for (int i = 0; i < Math.min(most, rest.length); i++) {
            if (rest[i].equals("--help") || rest[i].equals("-h") || i == 0 && rest[i].equals("help")) return true;
            if (rest[i].startsWith("-")) return false;
        }
        return false;
    }

    /** The command a new pane starts with, after the pane's own options: they end at the first other word, or at --. */
    private static String[] opened(String[] rest) {
        for (int i = after(rest, "open"); i < rest.length; i++) {
            if (rest[i].equals("--")) return from(rest, i + 1);
            if (!rest[i].startsWith("--")) return from(rest, i);
            if (rest[i].matches("--(cwd|title|tag|from|workspace|direction|split|size|columns|rows)")) i++;
        }
        return new String[0];
    }

    private static Risk git(String[] all, Ground from) {
        Ground here = from;
        int at = 0;
        while (at < all.length && all[at].startsWith("-")) {
            if (all[at].equals("-C") && at + 1 < all.length) here = here.in(all[at + 1]);
            at += all[at].matches("-C|-c|--git-dir|--work-tree|--namespace") ? 2 : 1;
        }
        if (at >= all.length) return Risk.READ;
        String[] rest = from(all, at + 1);
        List<String> named = named(rest);
        Risk risk = git(all[at], rest, named, here);
        return risk == Risk.READ || risk == Risk.NEVER ? risk : max(risk, rewrites(all[at], named, here));
    }

    /** Whether a git command changes a lasting file: one it names, or any where it works in their folder. */
    private static Risk rewrites(String verb, List<String> named, Ground here) {
        if (verb.matches("add|commit|push|tag|branch|fetch|remote|config|reflog|notes")) return Risk.READ;
        for (String word : named) if (LastingFiles.named(word) || LastingFiles.named(here.whole(word))) return here.hit(word);
        return here.lasting(".", false, null) ? here.hit(".") : Risk.READ;
    }

    private static Risk git(String verb, String[] rest, List<String> named, Ground here) {
        switch (verb) {
            case "reset":
                return has(rest, "--hard", "--merge") ? Risk.DESTRUCTIVE : Risk.CHANGE;
            case "clean":
                return flag(rest, 'n', "--dry-run") ? Risk.READ : Risk.DESTRUCTIVE;
            case "restore":
                return flag(rest, 'S', "--staged") && !flag(rest, 'W', "--worktree") ? Risk.CHANGE : Risk.DESTRUCTIVE;
            case "rm":
                return has(rest, "--cached") ? Risk.CHANGE : Risk.DESTRUCTIVE;
            case "filter-branch":
            case "filter-repo":
            case "prune":
            case "checkout-index":
                return Risk.DESTRUCTIVE;
            case "checkout":
                // -B takes a branch that is there away from its own commits.
                if (has(rest, "-B")) return Risk.DESTRUCTIVE;
                if (has(rest, "-b", "--orphan")) return Risk.CHANGE;
                // One word is a branch, unless a file has that name; after a commit stand files.
                return has(rest, "--", ".") || flag(rest, 'f', "--force") || named.size() > 1 || named.size() == 1 && isFile(named.get(0), here)
                    ? Risk.DESTRUCTIVE : Risk.CHANGE;
            case "switch":
                return flag(rest, 'f', "--force") || has(rest, "--discard-changes", "-C", "--force-create") ? Risk.DESTRUCTIVE : Risk.CHANGE;
            case "push":
                return flag(rest, 'f', "--force") || flag(rest, 'd', "--delete") || hasLike(rest, "--force-.*|--mirror|--prune|[+:].*")
                    ? Risk.DESTRUCTIVE : Risk.CHANGE;
            case "branch":
                if (flag(rest, 'D', "--delete") || flag(rest, 'd', "--force") || flag(rest, 'f', "-M")) return Risk.DESTRUCTIVE;
                return named.isEmpty() || hasLike(rest, "-[alrv]+|--list|--contains") ? Risk.READ : Risk.CHANGE;
            case "tag":
                return flag(rest, 'd', "--delete") ? Risk.DESTRUCTIVE : named.isEmpty() || flag(rest, 'l', "--list") ? Risk.READ : Risk.CHANGE;
            case "stash":
                return first(named, "drop", "clear") ? Risk.DESTRUCTIVE : first(named, "list", "show") ? Risk.READ : Risk.CHANGE;
            case "worktree":
                return first(named, "remove", "prune") ? Risk.DESTRUCTIVE : first(named, "list") ? Risk.READ : Risk.CHANGE;
            case "reflog":
                return first(named, "expire", "delete") ? Risk.DESTRUCTIVE : Risk.READ;
            case "remote":
                return named.isEmpty() || first(named, "show", "get-url") ? Risk.READ : Risk.CHANGE;
            case "config":
                if (hasLike(rest, "--get.*|--list|-l") || first(named, "get", "list")) return Risk.READ;
                if (named.size() < 2 && !hasLike(rest, "--unset.*|--edit|-e|--remove-section")) return Risk.READ;
                return has(rest, "--global", "--system") ? max(Risk.CHANGE, here.writes("~/.gitconfig")) : Risk.CHANGE;
            default:
                return GIT_READS.contains(verb) ? Risk.READ : Risk.CHANGE;
        }
    }

    private static boolean isFile(String word, Ground here) {
        String path = here.whole(word);
        return word.matches(".*(\\.[A-Za-z]\\w*|/|\\*.*)") && !word.matches(VERSION) || here.look.folder(path) || here.look.text(path) != null;
    }

    /** {@code find}: what the commands it runs would do with what it finds. */
    private static Risk finds(String[] words, Ground here) {
        Risk worst = Risk.READ;
        boolean own = findsOwn(words, here);
        for (int i = 0; i < words.length; i++) {
            if (words[i].equals("-delete")) {
                worst = max(worst, max(own ? Risk.CHANGE : Risk.DESTRUCTIVE, reaches(words, here)));
            } else if (words[i].matches("-(exec|ok)(dir)?")) {
                int end = i + 1;
                while (end < words.length && !words[end].equals(";") && !(words[end].equals("+") && words[end - 1].equals("{}"))) end++;
                Risk run = found(Arrays.copyOfRange(words, i + 1, end), here.fed(own));
                worst = max(worst, run == Risk.READ ? run : max(run, reaches(words, here)));
                i = end;
            } else if (words[i].matches("-fprint[0f]?|-fls") && i + 1 < words.length) {
                worst = max(worst, here.writes(words[++i]));
            }
        }
        return worst;
    }

    /** Whether what {@code find} finds, and then changes, may be a lasting file. */
    private static Risk reaches(String[] words, Ground here) {
        List<String> names = new ArrayList<>();
        for (int i = 0; i + 1 < words.length; i++) if (words[i].matches("-i?name")) names.add(words[i + 1]);
        // Several names, or one of them denied: any may be meant.
        Pattern only = names.size() == 1 && !has(words, "!", "-not", "-o") ? Ground.glob(names.get(0)) : null;
        for (String word : words) {
            if (word.matches("-[HLP]")) continue;
            if (word.startsWith("-") || word.equals("(") || word.equals("!")) break;
            if (here.lasting(word, true, only)) return here.hit(word);
        }
        return words.length > 0 && words[0].startsWith("-") && here.lasting(".", true, only) ? here.hit(".") : Risk.READ;
    }

    /** Whether {@code find} with these words looks nowhere but in the chat's own folder. */
    static boolean findsOwn(@NonNull String[] words, @NonNull Ground here) {
        for (String word : words) {
            if (word.matches("-[HLP]")) continue;
            if (word.startsWith("-") || word.equals("(") || word.equals("!")) break;
            if (!here.ownFolder(word)) return false;
        }
        return here.own("x");
    }

    /** In place: which files, after the word that says what to do with them. {@code tells}: an option that says it instead. */
    private static Risk inPlace(String[] rest, String tells, Ground here) {
        Risk worst = Risk.CHANGE;
        boolean told = false;
        for (int i = 0; i < rest.length; i++) {
            String word = rest[i];
            if (word.matches(tells) || word.equals("--expression") || word.equals("--file")) {
                told = true;
                i++;
            } else if (word.startsWith("-")) {
                told |= word.startsWith("-e") || word.startsWith("--expression=") || word.startsWith("--file=");
            } else if (!word.isEmpty()) {
                if (told) worst = max(worst, here.writes(word));
                told = true;
            }
        }
        return worst;
    }

    /** {@code keeps}: what is there stays, so nothing of the user's gives way; a new skill is one all the same. */
    private static Risk adds(Risk risk, boolean keeps) {
        return keeps && risk.compareTo(Risk.ALWAYS) < 0 ? Risk.CHANGE : risk;
    }

    private static Risk copies(String[] rest, List<String> named, Ground here) {
        String folder = value(rest, 't', "--target-directory");
        if (folder == null && named.size() < 2) return Risk.CHANGE;
        String to = folder != null ? folder + "/" : named.get(named.size() - 1);
        Risk worst = Risk.CHANGE;
        for (String from : folder != null ? named : named.subList(0, named.size() - 1)) worst = max(worst, here.puts(from, to));
        return worst;
    }

    private static Risk rsync(String[] rest, Ground here) {
        if (flag(rest, 'n', "--dry-run")) return Risk.READ;
        if (has(rest, "--remove-source-files")) return deletes(rest, here);
        List<String> named = named(rest, "-[a-zA-Z]*[efTBM]|--(exclude|include|exclude-from|include-from|files-from|filter|rsh|port|bwlimit|max-size|min-size|log-file"
            + "|backup-dir|suffix|link-dest|compare-dest|copy-dest|partial-dir|temp-dir|chmod|chown|out-format|info|debug|timeout|contimeout|password-file|rsync-path)");
        if (named.size() < 2) return Risk.CHANGE;
        String to = named.get(named.size() - 1);
        boolean away = to.indexOf(':') > 0;
        if (hasLike(rest, "--del(ete.*)?")) return away ? Risk.DESTRUCTIVE : max(Risk.CHANGE, here.loses(to));
        // To another machine, or beside what is there.
        return away ? Risk.CHANGE : adds(fills(to, here), has(rest, "--ignore-existing"));
    }

    private static Risk tar(String[] given, Ground here) {
        String[] rest = given.clone();
        // Its first word may be options without their dash.
        if (rest.length > 0 && rest[0].matches("[a-zA-Z]+")) rest[0] = "-" + rest[0];
        if (has(rest, "--remove-files")) return max(Risk.DESTRUCTIVE, takes(named(rest), here));
        if (flag(rest, 't', "--list")) return Risk.READ;
        if (flag(rest, 'x', "--extract") || has(rest, "--get")) {
            if (flag(rest, 'O', "--to-stdout")) return Risk.READ;
            return adds(fills(value(rest, 'C', "--directory"), here), hasLike(rest, "-[a-zA-Z]*k[a-zA-Z]*|--keep-old-files|--skip-old-files"));
        }
        String archive = value(rest, 'f', "--file");
        return archive == null || archive.equals("-") ? Risk.CHANGE : max(Risk.CHANGE, here.writes(archive));
    }

    private static Risk sevenZip(String[] rest, List<String> named, Ground here) {
        if (first(named, "l", "t")) return Risk.READ;
        if (!first(named, "x", "e")) return named.size() < 2 ? Risk.CHANGE : max(Risk.CHANGE, here.writes(named.get(1)));
        for (String word : rest) if (word.startsWith("-o")) return fills(word.substring(2), here);
        return fills(null, here);
    }

    /** {@code folder}: null for the one it runs in. */
    private static Risk fills(@Nullable String folder, Ground here) {
        return here.fills(folder == null ? "." : folder);
    }

    /** An archive that takes its files with it: lasting ones are changed by that. */
    private static Risk takes(List<String> named, Ground here) {
        for (String path : named) if (here.lasting(path, true, null)) return here.hit(path);
        return Risk.READ;
    }

    private static Risk fetches(String command, String[] rest, Ground here) {
        Risk worst = Risk.CHANGE;
        // Saved under the name the address ends in, in the folder it is told.
        String folder = command.equals("curl") ? value(rest, '\0', "--output-dir") : value(rest, 'P', "--directory-prefix");
        if (command.equals("curl") ? hasLike(rest, "-[a-zA-Z#]*O[a-zA-Z#]*|--remote-name(-all)?")
            : !hasLike(rest, "-[a-zA-Z]*O.*|--output-document.*|--spider")) {
            for (String word : rest) {
                if (!word.contains("://")) continue;
                String name = word.substring(word.lastIndexOf('/') + 1).replaceAll("[?#].*", "");
                worst = max(worst, here.writes(folder == null ? name : folder + "/" + name));
            }
        }
        for (int i = 0; i + 1 < rest.length; i++) {
            boolean names = rest[i].matches(command.equals("curl") ? "-[a-zA-Z#]*o|--output" : "-[a-zA-Z]*[oO]|--output-document|--output-file");
            if (names && !rest[i + 1].equals("-")) worst = max(worst, here.writes(rest[i + 1]));
        }
        // The file joined to its letter.
        for (String word : rest) {
            Matcher joined = JOINED.matcher(word);
            if (joined.matches() && LastingFiles.named(joined.group(1))) worst = max(worst, here.writes(joined.group(1)));
        }
        for (String word : rest) if (word.matches("--output(-document|-file)?=[^-].*")) worst = max(worst, here.writes(word.substring(word.indexOf('=') + 1)));
        return worst;
    }

    /** Writes to every one of {@code paths}. */
    private static Risk each(List<String> paths, Ground here) {
        Risk worst = Risk.CHANGE;
        for (String path : paths) worst = max(worst, here.writes(path));
        return worst;
    }

    /** Changes the folders after the first word, which says how. */
    private static Risk allBelow(List<String> named, Ground here) {
        Risk worst = Risk.CHANGE;
        for (int i = 1; i < named.size(); i++) worst = max(worst, here.fills(named.get(i)));
        return worst;
    }

    // --- Words

    /** The words that are no options. The value of an option is among them. */
    @NonNull
    static List<String> named(@NonNull String[] words) {
        List<String> named = new ArrayList<>();
        for (String word : words) if (!word.startsWith("-") && !word.isEmpty()) named.add(word);
        return named;
    }

    /** The same without the words that the options {@code takes} take. */
    private static List<String> named(String[] words, String takes) {
        List<String> named = new ArrayList<>();
        for (int i = 0; i < words.length; i++) {
            if (words[i].matches(takes)) i++;
            else if (!words[i].startsWith("-") && !words[i].isEmpty()) named.add(words[i]);
        }
        return named;
    }

    private static boolean first(List<String> named, String... any) {
        return !named.isEmpty() && Arrays.asList(any).contains(named.get(0));
    }

    static boolean has(String[] words, String... any) {
        for (String word : words) if (Arrays.asList(any).contains(word)) return true;
        return false;
    }

    static boolean hasLike(String[] words, String pattern) {
        for (String word : words) if (word.matches(pattern)) return true;
        return false;
    }

    /** Whether {@code letter} stands among short options, alone or with others, or {@code whole} does. */
    private static boolean flag(String[] words, char letter, String whole) {
        return hasLike(words, "-[a-zA-Z0-9]*" + letter + "[a-zA-Z0-9]*") || has(words, whole);
    }

    /** The value of the option {@code letter} or {@code whole}: the word after it, or what it is joined with. */
    @Nullable
    static String value(String[] words, char letter, String whole) {
        for (int i = 0; i < words.length; i++) {
            String word = words[i];
            if (word.equals(whole) || word.matches("-[a-zA-Z0-9]*" + letter)) return i + 1 < words.length ? words[i + 1] : null;
            if (word.startsWith(whole + "=")) return word.substring(whole.length() + 1);
            if (word.length() > 2 && word.startsWith("-" + letter)) return word.substring(2);
        }
        return null;
    }

    /** Where the words after {@code mark} begin; their end when it does not stand there. */
    private static int after(String[] words, String mark) {
        for (int i = 0; i < words.length; i++) if (words[i].equals(mark)) return i + 1;
        return words.length;
    }

    static String[] from(String[] words, int first) {
        return Arrays.copyOfRange(words, Math.min(first, words.length), words.length);
    }

    @NonNull
    static Risk max(@NonNull Risk a, @NonNull Risk b) {
        return a.compareTo(b) >= 0 ? a : b;
    }
}
