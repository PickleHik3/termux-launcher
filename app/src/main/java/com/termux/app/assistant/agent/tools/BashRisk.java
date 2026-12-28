package com.termux.app.assistant.agent.tools;

import static com.termux.app.assistant.agent.tools.CommandRisk.bare;
import static com.termux.app.assistant.agent.tools.CommandRisk.max;
import static com.termux.app.assistant.agent.tools.CommandRisk.set;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;

import java.util.ArrayList;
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
    /** Hands the file after it to a shell. */
    private static final Set<String> SHELLS = set("bash", "sh", "zsh", "dash", "source", ".");
    /** Runs what follows it: the words after are looked at as a command of their own. */
    private static final Set<String> WRAPS = set("source", ".", "command", "env", "nice", "nohup", "time", "exec", "xargs", "eval",
        "bash", "sh", "zsh", "fish", "dash", "busybox", "timeout", "setsid", "stdbuf", "ionice", "builtin", "parallel", "watch",
        "then", "do", "else", "elif", "if", "while", "until", "!");
    /** Hand the command they run paths nobody sees here. */
    private static final Set<String> FEEDS = set("xargs", "parallel");
    /** The options of those that take the next word: it is not the command. */
    private static final Pattern TAKES = Pattern.compile("(xargs|parallel) (-[0rtpx]*[IdnPLsaEjNS]|--(max-args|max-procs|max-chars|max-lines|delimiter|arg-file|jobs|delay))"
        + "|timeout (-[sk]|--signal|--kill-after)|nice (-n|--adjustment)|ionice -[cnp]|env (-[uC]|--unset|--chdir)|exec -a|time (-[fo]|--format|--output)"
        + "|stdbuf -[ioe]|(ba|z|da)?sh (-[oO]|--rcfile|--init-file)|watch (-n|--interval)");
    private static final Pattern SETS_LAUNCHER = Pattern.compile("\\blauncherctl\\s+(config|look|layout|wallpaper)\\s+(set|reset|apply)\\b");
    /** What follows runs on another machine, or in another system on this one: no path there is the chat's. */
    private static final Pattern ELSEWHERE = Pattern.compile("(^|[\\s;&|(\"'])(ssh|adb[ \\t]+shell|proot-distro[ \\t]+login)\\s");
    /** What may name a place outside the folder a command runs in, for a variable to hold. */
    private static final Pattern REACHES_OUT = Pattern.compile("~|\\.\\.|`|(^|[\\s=\"':])/|\\$\\{?[A-Z_]|\\bread\\b"
        + "|\\$\\((?!\\(|\\s*(ls|seq|basename|date|echo|printf|find|sort)\\b)");
    /** What is no such place though it looks like one: an address, a range, a whole path that may be the chat's own. */
    private static final Pattern ADDRESS = Pattern.compile("\\b[a-z]++://[^\\s\"']*|\\{\\w+\\.\\.\\w+\\}");
    private static final Pattern WHOLE_PATH = Pattern.compile("(?<![\\w.*])~?/[^\\s\"';|&()<>]*");
    /** What a script was handed when it was run. */
    private static final Pattern HANDED = Pattern.compile("\\$\\{?[0-9@*]");
    private static final Pattern GOES = Pattern.compile("(^|[\\s;&|(\"'])(cd|pushd)(?=[\\s;&|)]|$)[ \\t]*(\"[^\"\\n]*\"|'[^'\\n]*'|[^\\s;&|()]*)");
    private static final Pattern HOME = Pattern.compile("\\$HOME\\b|\\$\\{HOME\\}");
    /** To the folder the script lies in. */
    private static final Pattern GOES_HOME = Pattern.compile(
        "\\bcd[ \\t]+(--[ \\t]+)?\"?\\$\\([ \\t]*dirname[ \\t]+(--[ \\t]+)?\"?\\$\\{?(0|BASH_SOURCE)(\\[0\\])?\\}?\"?[ \\t]*\\)\"?");
    /** What sed is told to do: its signs are no commands. Not when the shell fills it in. */
    private static final Pattern SED = Pattern.compile("(\\bsed(?:[ \\t]+-\\S+)*[ \\t]+|[ \\t]-e[ \\t]+)('[^']*'|\"[^\"`(]*\")");

    private BashRisk() {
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

    /** Whether it changes a setting or the look of the launcher, which the launcher tool does with Undo. */
    public static boolean setsLauncher(@NonNull String command) {
        return SETS_LAUNCHER.matcher(command.replaceAll("[\"'\\\\]", "")).find();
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
        // 2>&1 writes no file, and &>file and >|file are >file: none may be split at its sign.
        return text.replaceAll("[0-9]*>&[0-9-]+", " ").replace("&>", ">").replace(">|", ">");
    }

    private static Ground ground(String text, Ground from) {
        if (ELSEWHERE.matcher(text).find()) return from.fed();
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
        return max(worst, words(words, here));
    }

    /** What the program that {@code words} begin with does, whatever stands before it. */
    @NonNull
    static Risk words(@NonNull String[] words, @NonNull Ground from) {
        Ground here = from;
        int first = 0;
        boolean byShell = false;
        String wrap = "";
        for (; first < words.length; first++) {
            String word = bare(words[first]);
            // \rm is rm, not what the user has made of it.
            String name = name(word.replace("\\", ""));
            if (WRAPS.contains(name)) {
                wrap = name;
                if (FEEDS.contains(name)) here = here.fed();
                byShell |= SHELLS.contains(name);
            } else if (first > 0 && word.startsWith("-")) {
                if (wrap.equals("env") && word.matches("-C.*|--chdir.*")) here = here.fed();
                if (TAKES.matcher(wrap + " " + word).matches()) first++;
            } else if (!word.matches("[A-Za-z_][A-Za-z0-9_]*=.*") && !(first > 0 && word.matches("|[0-9.]+[smhd]?"))) {
                // VAR=value before a command, and a wrapper's number, are passed over as well.
                break;
            }
        }
        if (first >= words.length) return Risk.READ;
        // What is left of a find after its first command or bracket.
        if (words[first].startsWith("-")) return CommandRisk.finds(words, here);
        String[] rest = CommandRisk.from(words, first + 1);
        String command = name(bare(words[first]).replace("\\", ""));
        // A script does what its lines do: a delete in it is a delete, though the command names none.
        Risk scripts = PYTHON.matcher(command).matches() ? python(rest, here) : script(bare(words[first]), byShell, here);
        return max(scripts, CommandRisk.of(command, rest, here));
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
                return module.equals("pip") ? CommandRisk.of(module, CommandRisk.from(rest, i + 2), here)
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

    /** {@code /usr/bin/rm} is {@code rm}. */
    private static String name(String word) {
        int slash = word.lastIndexOf('/');
        return slash < 0 ? word : word.substring(slash + 1);
    }
}
