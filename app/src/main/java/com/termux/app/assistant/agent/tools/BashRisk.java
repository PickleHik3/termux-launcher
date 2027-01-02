package com.termux.app.assistant.agent.tools;

import static com.termux.app.assistant.agent.tools.CommandRisk.from;
import static com.termux.app.assistant.agent.tools.CommandRisk.max;
import static com.termux.app.assistant.agent.tools.CommandRisk.named;
import static com.termux.app.assistant.agent.tools.CommandRisk.set;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Guesses from a command's words what it would do. A seat belt for a model's mistakes, never a wall.
 * {@link ShellLine} takes the command apart, this finds the program behind each part and where it
 * runs, and {@link CommandRisk} knows the programs. The shell and Python scripts a command runs are
 * read; what another program does it cannot know, and that counts as a change.
 */
public final class BashRisk {
    /** Using a web page by hand, the user's own signed-in one too: what the browser tool does with its rules, without them. */
    private static final Pattern DRIVES_PAGE = Pattern.compile("(?<![\\w.-])(terminal-browser\\b(?:\\\\\\n|[^;|&\\n])*?[\"',\\s](action|--headless|attach)|agent-browser)(?![\\w/-]|\\.[A-Za-z])");
    private static final Pattern PYTHON = Pattern.compile("python[0-9.]*");
    private static final Pattern ASSIGNS = Pattern.compile("([A-Za-z_][A-Za-z0-9_]*)(\\[[^\\]]*\\])?\\+?=[\\s\\S]*");
    private static final Set<String> SHELLS = set("bash", "sh", "zsh", "dash", "ksh", "fish");
    /** Stand before a command and change nothing of what it does. */
    private static final Set<String> LEADS = set("then", "do", "else", "elif", "if", "while", "until", "!", "{", "}", "coproc",
        "command", "builtin", "nohup", "setsid", "busybox", "toybox", "env", "nice", "ionice", "time", "timeout", "exec", "stdbuf");
    /** The options that take the next word, which is then not the command. */
    private static final Pattern TAKES = Pattern.compile("(xargs|parallel) (-[0rtpx]*[dnPLsaEjNS]|--(max-args|max-procs|max-chars|max-lines|delimiter|arg-file|jobs|delay))"
        + "|timeout (-[sk]|--signal|--kill-after)|nice (-n|--adjustment)|ionice -[cnp]|env (-[uCS]|--unset|--chdir)|exec -a|time (-[fo]|--format|--output)"
        + "|stdbuf -[ioe]|watch (-n|--interval)");
    private static final Pattern SETS_LAUNCHER = Pattern.compile("\\blauncherctl\\s+((config|settings|look|layout|home|wallpaper)\\s+(set|reset|apply)|state\\s+restore)\\b");
    /** What may name a place outside the folder a command runs in, for a variable to hold. */
    private static final Pattern REACHES_OUT = Pattern.compile("~|\\.\\.|(^|[\\s=\"':])/");
    private static final Pattern NAME = Pattern.compile("\\$\\{?([A-Za-z_][A-Za-z0-9_]*)");
    /** What a script was handed when it was run. */
    private static final Pattern HANDED = Pattern.compile("\\$\\{?[0-9@*]");
    /** What is no such place though it looks like one: an address, a range, a whole path that may be the chat's own. */
    private static final Pattern ADDRESS = Pattern.compile("\\b[a-z]++://[^\\s\"']*|\\{\\w+\\.\\.\\w+\\}");
    private static final Pattern WHOLE_PATH = Pattern.compile("(?<![\\w.*])~?/[^\\s\"';|&()<>]*");
    /** What these print names no place that their own words do not name. */
    private static final Set<String> PRINTS = set("ls", "seq", "basename", "date", "echo", "printf", "find", "mktemp", "pwd", "wc", "expr",
        "nproc", "uname", "whoami", "id");
    /** The same for these while they pass on what a pipe gives them. Out of a file they print what stands in it. */
    private static final Set<String> PASSES = set("head", "tail", "uniq", "grep", "sort", "tr");
    /** To the folder the script lies in. */
    private static final Pattern GOES_HOME = Pattern.compile(
        "\\bcd[ \\t]+(--[ \\t]+)?\"?\\$\\([ \\t]*dirname[ \\t]+(--[ \\t]+)?\"?\\$\\{?(0|BASH_SOURCE)(\\[0\\])?\\}?\"?[ \\t]*\\)\"?");

    private BashRisk() {
    }

    /**
     * The risk of running {@code command}. {@code inChatFolder}: true when it starts in the chat's
     * folder, false for one that starts somewhere nobody knows, as in a terminal.
     */
    @NonNull
    public static Risk of(@NonNull String command, boolean inChatFolder, @NonNull ToolContext context) {
        return onScreen(command, Ground.start(Ground.look(context), inChatFolder, null));
    }

    /**
     * The same before a chat runs it in its own folder. Its launcherctl asks for itself once more, with each file there as it is
     * by then, so one the command is still to write need not ask ahead. Where something may keep it from asking, a file of
     * settings asks here, whatever it holds now.
     */
    @NonNull
    static Risk ahead(@NonNull String command, @NonNull ToolContext context) {
        Ground from = Ground.start(Ground.look(context), true, null);
        from.ahead = true;
        from.askedAgain = !HIDES_CALLER.matcher(command).find();
        return onScreen(command, from);
    }

    /** What may keep launcherctl from knowing which chat it runs for, and so from asking. */
    static final Pattern HIDES_CALLER = Pattern.compile("CALLER|LAUNCHER_PANE|\\b(env|environ|unset|exec|eval)\\b");

    @NonNull
    private static Risk onScreen(@NonNull String command, @NonNull Ground from) {
        Risk risk = guess(command, from);
        return risk.compareTo(Risk.ALWAYS) < 0 && (ScreenCommands.in(command) || DRIVES_PAGE.matcher(command).find()) ? Risk.ALWAYS : risk;
    }

    /** One it cannot read asks: this runs in the user's home screen, which must not fall over a strange command. */
    private static Risk guess(String command, Ground from) {
        Risk risk;
        try {
            risk = of(command, from);
        } catch (RuntimeException | StackOverflowError e) {
            risk = Risk.DESTRUCTIVE;
        }
        // Read only in part, or not at all: one that names such a file is taken to change it.
        boolean read = risk != Risk.DESTRUCTIVE || ShellLine.read(command).whole;
        return !read && LastingFiles.mentioned(command) ? from.hit(command) : risk;
    }

    /** What of the lasting files {@code command} would change. */
    @NonNull
    static Ground.Found lasting(@NonNull String command, boolean inChatFolder, @NonNull ToolContext context) {
        Ground from = Ground.start(Ground.look(context), inChatFolder, null);
        if (guess(command, from) == Risk.DESTRUCTIVE && LastingFiles.mentioned(command)) from.hit(command);
        return from.found;
    }

    /** The same without a look at the phone. */
    @NonNull
    public static Risk of(@NonNull String command, boolean inChatFolder) {
        return guess(command, Ground.start(Ground.BLIND, inChatFolder, null));
    }

    /** The lines of the scripts {@code command} runs that make it ask, which the command alone does not show. */
    @NonNull
    public static List<String> why(@NonNull String command, boolean inChatFolder, @NonNull ToolContext context) {
        List<String> lines = new ArrayList<>();
        guess(command, Ground.start(Ground.look(context), inChatFolder, lines));
        return lines;
    }

    /**
     * The risk of typing {@code text} at a program that runs, which may be a shell or Python: the worse of the two.
     * {@code reaching}: a shell of adb's or root's is open there.
     */
    @NonNull
    public static Risk typed(@NonNull String text, boolean reaching, @NonNull ToolContext context) {
        Ground from = Ground.start(Ground.look(context), false, null);
        Risk worst = typed(text, reaching ? from.phone() : from, Ground.start(Ground.look(context), false, null));
        return reaching ? max(worst, Risk.ALWAYS) : worst;
    }

    @NonNull
    static Risk typed(@NonNull String text, @NonNull Ground shell, @NonNull Ground program) {
        Risk worst = guess(text, shell);
        try {
            Risk python = PythonRisk.of("import os, shutil, subprocess\n" + text, program);
            if (python.compareTo(Risk.OVERWRITE) >= 0) worst = max(worst, python);
        } catch (RuntimeException | StackOverflowError e) {
            worst = max(worst, Risk.DESTRUCTIVE);
        }
        return worst;
    }

    /** Whether {@code text} leaves a shell of adb's or root's open to be typed into. */
    public static boolean opensReaching(@NonNull String text) {
        return REACHING.matcher(text).find();
    }

    private static final Pattern REACHING = Pattern.compile("(^|[;&|\\n])[ \\t]*(\\S*/)?(rish|tsu|su( +-| +\\w+)?|sudo +(-[is]|su)"
        + "|(termux-)?adb( +-s +\\S+)? +shell( +su)?)[ \\t]*(\\n|$)");

    /** What {@code command} does besides changing the launcher, judged without that; null when it changes nothing of it, or also what later chats are given. */
    @Nullable
    public static Risk besidesLauncher(@NonNull String command, boolean inChatFolder, @NonNull ToolContext context) {
        if (!setsLauncher(command) || BashTool.savesLasting(command, inChatFolder, context)) return null;
        return of(SETS_LAUNCHER.matcher(command).replaceAll("launcherctl status"), inChatFolder, context);
    }

    /** Whether it changes a setting or the look of the launcher. */
    public static boolean setsLauncher(@NonNull String command) {
        return SETS_LAUNCHER.matcher(command.replaceAll("[\"'\\\\]", "")).find();
    }

    @NonNull
    static Risk of(@NonNull String command, @NonNull Ground from) {
        if (from.told.isEmpty()) from.told = command;
        ShellLine line = ShellLine.read(command);
        if (!line.whole) return Risk.DESTRUCTIVE;
        Risk worst = all(line.commands, from.at(from.at, from.sure, from.stays, closed(line.commands, from)));
        if (worst != Risk.READ && PhoneRisk.hidden(command)) worst = max(worst, PhoneRisk.leaves(command) ? Risk.NEVER : Risk.ALWAYS);
        if (worst == Risk.READ || worst == Risk.NEVER || !OwnTerms.named(command)) return worst;
        for (String each : command.split("\n")) if (OwnTerms.named(each)) from.shows(each.trim());
        return Risk.ALWAYS;
    }

    /** The commands one after the other: each runs where those before it have gone. */
    private static Risk all(List<ShellLine.Command> commands, Ground from) {
        Risk worst = Risk.READ;
        Ground here = from;
        for (int i = 0; i < commands.size(); i++) {
            ShellLine.Command command = commands.get(i);
            learns(command, here);
            int shown = here.why == null ? 0 : here.why.size();
            Risk risk = one(commands, i, here);
            worst = max(worst, risk);
            if (risk.compareTo(Risk.OVERWRITE) >= 0 && here.why != null && here.why.size() == shown) here.shows(command.line());
            writes(commands, i, here);
            // What stands in a pipe goes nowhere for the others.
            if (!command.piped && (i + 1 == commands.size() || !commands.get(i + 1).piped)) here = gone(commands, i, here);
        }
        return worst;
    }

    /** Keeps the values the command gives names: {@code f=AGENTS.md} and {@code for f in *.md}. */
    private static void learns(ShellLine.Command command, Ground here) {
        List<String> words = command.words;
        for (int i = 0; i < words.size(); i++) {
            Matcher assigns = ASSIGNS.matcher(words.get(i));
            if (assigns.matches()) here.sets(assigns.group(1), words.get(i).substring(words.get(i).indexOf('=') + 1));
        }
        int loop = words.indexOf("for");
        if (loop < 0 || loop + 2 >= words.size() || !words.get(loop + 2).equals("in")) return;
        for (int i = loop + 3; i < words.size(); i++) here.sets(words.get(loop + 1), words.get(i));
    }

    private static Risk one(List<ShellLine.Command> commands, int which, Ground here) {
        ShellLine.Command command = commands.get(which);
        Risk worst = Risk.READ;
        for (List<ShellLine.Command> inner : command.inner) worst = max(worst, all(inner, here));
        if (command.group != null) worst = max(worst, all(command.group, here));
        for (String path : command.writes) worst = max(worst, here.writes(path));
        return max(worst, words(command.words.toArray(new String[0]), new Input(commands, which, here), here));
    }

    /** What a command is given to read. */
    private static final class Input implements Supplier<String> {
        final List<ShellLine.Command> commands;
        final int which;
        final Ground here;

        Input(List<ShellLine.Command> commands, int which, Ground here) {
            this.commands = commands;
            this.which = which;
            this.here = here;
        }

        /** The text of it, or null when only running it would tell. */
        @Nullable
        @Override
        public String get() {
            ShellLine.Command command = commands.get(which);
            if (command.given != null) return command.given;
            if (command.reads != null) return here.text(command.reads);
            return command.piped && which > 0 ? printed(commands.get(which - 1), new Input(commands, which - 1, here), here) : null;
        }

        /** Whether it is handed anything to read. */
        boolean given() {
            ShellLine.Command command = commands.get(which);
            return command.given != null || command.reads != null || command.piped;
        }

        /** Whether it is given names of the chat's own files. */
        boolean own() {
            return commands.get(which).piped && which > 0 && ownNames(commands, which - 1, here);
        }
    }

    /** What {@code command} prints, where its words tell. */
    @Nullable
    private static String printed(ShellLine.Command command, @Nullable Input input, Ground here) {
        String[] words = command.words.toArray(new String[0]);
        switch (command.first()) {
            case "echo":
            case "printf":
                StringBuilder said = new StringBuilder();
                for (int i = 1; i < words.length; i++) if (i > 1 || !words[i].matches("-[neE]+")) said.append(words[i].replace("\\n", "\n")).append(' ');
                return said.toString();
            case "cat":
            case "tee":
                List<String> files = named(from(words, 1));
                if (files.isEmpty() || command.first().equals("tee")) return input == null ? null : input.get();
                StringBuilder all = new StringBuilder();
                for (String file : files) {
                    String text = here.text(file);
                    if (text == null) return null;
                    all.append(text).append('\n');
                    // No more of it is kept.
                    if (all.length() > BashTool.SCRIPT_MOST_BYTES) break;
                }
                return all.toString();
            default:
                return null;
        }
    }

    /** Keeps what the command writes into a file: it may be a script that is run next. */
    private static void writes(List<ShellLine.Command> commands, int which, Ground here) {
        ShellLine.Command command = commands.get(which);
        List<String> files = new ArrayList<>(command.writes);
        if (command.first().equals("tee")) files.addAll(named(from(command.words.toArray(new String[0]), 1)));
        if (files.isEmpty()) return;
        String text = printed(command, new Input(commands, which, here), here);
        if (text != null) for (String file : files) here.wrote(file, text);
    }

    /** Whether what the command prints are names of files in the chat's own folder, as far as its words tell. */
    private static boolean ownNames(List<ShellLine.Command> commands, int which, Ground here) {
        ShellLine.Command command = commands.get(which);
        if (command.group != null || !command.inner.isEmpty()) return false;
        String[] rest = command.words.isEmpty() ? new String[0] : from(command.words.toArray(new String[0]), 1);
        List<String> places = named(rest);
        String program = command.words.isEmpty() ? "" : command.words.get(0);
        switch (program) {
            case "find":
                return CommandRisk.findsOwn(rest, here);
            case "grep":
            case "rg":
                if (!CommandRisk.hasLike(rest, "-[a-zA-Z]*[lL]|--files.*")) break;
                if (!places.isEmpty()) places = places.subList(1, places.size());
                return allOwn(places, here);
            case "ls":
            case "fd":
                return allOwn(places, here);
            case "sort":
            case "uniq":
            case "head":
            case "tail":
                return command.piped && which > 0 && String.join("", places).matches("[0-9]*") && ownNames(commands, which - 1, here);
            default:
                return false;
        }
        return command.piped && which > 0 && places.size() < 2 && ownNames(commands, which - 1, here);
    }

    private static boolean allOwn(List<String> places, Ground here) {
        for (String place : places) if (!here.ownFolder(place)) return false;
        return here.own("x");
    }

    // --- Where it runs

    /** Where the commands after this one run. */
    private static Ground gone(List<ShellLine.Command> commands, int which, Ground here) {
        ShellLine.Command command = commands.get(which);
        int at = 0;
        while (at < command.words.size() && (LEADS.contains(command.words.get(at)) || ASSIGNS.matcher(command.words.get(at)).matches())) at++;
        int eval = at;
        while (at < command.words.size() && command.words.get(at).equals("eval")) at++;
        if (at > eval) {
            List<ShellLine.Command> told = ShellLine.read(String.join(" ", command.words.subList(at, command.words.size()))).commands;
            for (int i = 0; i < told.size(); i++) here = gone(told, i, here);
            return here;
        }
        if (at >= command.words.size() || !command.words.get(at).matches("cd|pushd|popd|chdir")) return here;
        List<String> named = new ArrayList<>();
        for (String word : command.words.subList(at + 1, command.words.size())) if (!word.startsWith("-") || word.equals("-")) named.add(word);
        String to = command.words.get(at).equals("popd") ? "-" : named.isEmpty() ? "~" : named.get(0);
        boolean whole = to.startsWith("/") || to.startsWith("~");
        if (to.isEmpty() || to.equals("-") || to.indexOf('$') >= 0 || to.indexOf('*') >= 0 || !whole && here.at == null) {
            return here.at(null, false, here.stays && here.ownFolder(to) && !to.equals("-"), here.closed);
        }
        String there = tidy(whole || here.at.isEmpty() ? to : here.at + "/" + to);
        boolean own = !here.away && (there.startsWith("/") || there.startsWith("~") ? here.look.own(there) : !there.startsWith(".."));
        // It may not get there, and what follows then runs where it was.
        boolean stays = own && (here.stays || whole && !command.or && (which == 0 || here.look.folder(there)));
        boolean maybe = at > 0 || command.or || command.and && which > 0 && commands.get(which - 1).first().matches("\\[|\\[\\[|test");
        return here.at(there, here.at == null && whole ? !maybe : here.sure && !maybe, stays, here.closed);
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

    /** Whether nothing in the commands names a place outside, for a variable of theirs to hold. */
    private static boolean closed(List<ShellLine.Command> commands, Ground from) {
        if (from.fed || from.away) return false;
        Set<String> given = new HashSet<>();
        StringBuilder words = new StringBuilder();
        if (!gathers(commands, from, words, given)) return false;
        // A name in capitals comes from outside; any other may, where this is run by something that names such a place.
        for (Matcher name = NAME.matcher(words); name.find(); ) {
            if (!given.contains(name.group(1)) && (!from.closed || !Character.isLowerCase(name.group(1).charAt(0)))) return false;
        }
        Matcher paths = WHOLE_PATH.matcher(ADDRESS.matcher(words).replaceAll(""));
        StringBuffer rest = new StringBuffer();
        while (paths.find()) {
            boolean own = paths.group().startsWith("/dev/") || from.look.own(paths.group());
            paths.appendReplacement(rest, own ? "" : Matcher.quoteReplacement(paths.group()));
        }
        paths.appendTail(rest);
        return !REACHES_OUT.matcher(rest).find() && (from.closed || !HANDED.matcher(words).find());
    }

    /** Gathers the words that may name a place, and the names they give values. False when one is read from elsewhere. */
    private static boolean gathers(List<ShellLine.Command> commands, Ground from, StringBuilder words, Set<String> given) {
        for (int i = 0; i < commands.size(); i++) {
            ShellLine.Command command = commands.get(i);
            boolean leads = true, code = false;
            for (int at = 0; at < command.words.size(); at++) {
                String word = command.words.get(at);
                Matcher assigns = ASSIGNS.matcher(word);
                if (assigns.matches()) given.add(assigns.group(1));
                else if (leads && !LEADS.contains(word)) {
                    leads = false;
                    if (word.matches("read|mapfile|readarray") && !new Input(commands, i, from).own()) return false;
                    String sets = word.matches("source|\\.") && at + 1 < command.words.size() ? from.text(command.words.get(at + 1)) : null;
                    if (sets != null) assigned(ShellLine.read(sets).commands, words, given);
                    // What these are told to do is no path, whatever its signs.
                    code = word.matches("sed|awk|gawk") || PYTHON.matcher(word).matches();
                    if (word.equals("for") && at + 1 < command.words.size()) given.add(command.words.get(at + 1));
                } else if (code && !word.startsWith("-")) {
                    code = false;
                    if (!PYTHON.matcher(command.words.get(at - 1)).matches()) continue;
                }
                words.append(word).append(' ');
            }
            for (String word : command.writes) words.append(word).append(' ');
            for (String word : command.values) words.append(word).append(' ');
            if (command.group != null && !gathers(command.group, from, words, given)) return false;
            for (List<ShellLine.Command> inner : command.inner) {
                if (!telling(inner) || !gathers(inner, from, words, given)) return false;
            }
        }
        return true;
    }

    /** Gathers the values that a script gives names, for the commands after it. */
    private static void assigned(List<ShellLine.Command> commands, StringBuilder words, Set<String> given) {
        for (ShellLine.Command command : commands) {
            for (String word : command.words) {
                Matcher assigns = ASSIGNS.matcher(word);
                if (!assigns.matches()) continue;
                given.add(assigns.group(1));
                words.append(word).append(' ');
            }
            if (command.group != null) assigned(command.group, words, given);
        }
    }

    /** Whether the commands print no place that their own words do not name. */
    private static boolean telling(List<ShellLine.Command> commands) {
        for (ShellLine.Command each : commands) {
            if (each.group != null ? !telling(each.group) : each.words.isEmpty() ? each.reads != null : !PRINTS.contains(each.first())
                && !(PASSES.contains(each.first()) && each.reads == null && (each.piped || namesFiles(each)))) return false;
        }
        return true;
    }

    /** {@code grep -l}: it prints where it found something, not what stands there. */
    private static boolean namesFiles(ShellLine.Command command) {
        return command.first().equals("grep") && CommandRisk.hasLike(command.words.toArray(new String[0]), "-[a-zA-Z]*[lL]|--files.*");
    }

    // --- Which program it is

    /** What the program that {@code words} begin with does, whatever stands before it. {@code input}: null when nobody knows. */
    @NonNull
    static Risk words(@NonNull String[] words, @Nullable Supplier<String> input, @NonNull Ground from) {
        if (from.lost(words.length)) return Risk.DESTRUCTIVE;
        Ground here = from;
        for (int i = 0; i < words.length; i++) {
            if (ASSIGNS.matcher(words[i]).matches()) continue;
            String name = name(words[i]);
            if (name.startsWith("$")) {
                Risk held = held(words[i], from(words, i + 1), input, here);
                if (held != null) return held;
            }
            // Termux has the two under names of its own as well.
            if (name.matches("termux-(adb|fastboot)")) name = name.substring(7);
            if (LEADS.contains(name)) {
                int options = options(name, words, i + 1);
                // Only asks what the name stands for.
                if (name.equals("command") && i + 1 < words.length && words[i + 1].matches("-[pvV]*[vV]")) return Risk.READ;
                if (name.equals("env")) {
                    String told = CommandRisk.value(Arrays.copyOfRange(words, i + 1, options), 'S', "--split-string");
                    if (told != null) return of(told + " " + String.join(" ", from(words, options)), here.within());
                    String folder = CommandRisk.value(Arrays.copyOfRange(words, i + 1, options), 'C', "--chdir");
                    if (folder != null) here = here.in(folder);
                }
                // How long it may take stands before the command.
                i = options - (name.equals("timeout") ? 0 : 1);
                continue;
            }
            String[] rest = from(words, i + 1);
            if (SHELLS.contains(name)) return shell(rest, input, here);
            if (PYTHON.matcher(name).matches()) return python(rest, input, here);
            switch (name) {
                case "rish":
                    return phone(rest, input, here);
                case "adb":
                    return adb(rest, input, here);
                case "su":
                case "tsu":
                case "magisk":
                case "sudo":
                case "tsudo":
                case "doas":
                    return root(name, rest, input, here);
                case "node":
                case "deno":
                case "bun":
                case "perl":
                case "ruby":
                case "php":
                case "lua":
                    Risk program = foreign(name, rest, input, here);
                    if (program != Risk.READ) return max(program, max(plants(name, rest, input, here), CommandRisk.of(name, rest, here)));
                    break;
                case "function":
                    i++;
                    continue;
                case "source":
                case ".":
                    return rest.length == 0 ? Risk.READ : max(unseen(rest[0], here), script(rest[0], true, here));
                case "eval":
                    return of(String.join(" ", rest), here.within());
                case "trap":
                    return rest.length < 2 ? Risk.READ : of(rest[0], here.within());
                case "watch":
                    return of(String.join(" ", from(rest, options(name, rest, 0))), here.within());
                case "xargs":
                case "parallel":
                    return feeds(name, rest, here.fed(input instanceof Input && ((Input) input).own() && here.own("x")));
                default:
                    break;
            }
            // A script does what its lines do: a delete in it is a delete, though the command names none.
            Risk scripts = words[i].indexOf('/') >= 0 ? script(words[i], false, here) : Risk.READ;
            // A shell elsewhere may be told what to do line by line.
            String told = input != null && name.matches("ssh|proot-distro") ? input.get() : null;
            if (told != null) scripts = max(scripts, of(told, here.away()));
            Risk risk = CommandRisk.of(name, rest, here);
            if (risk != Risk.READ && risk != Risk.NEVER) risk = max(risk, plants(name, rest, input, here));
            return max(scripts, risk);
        }
        return Risk.READ;
    }

    /** A program the command holds under a name, as {@code $ADB}: judged for each value it was given. Null when it was given none. */
    @Nullable
    private static Risk held(String word, String[] rest, @Nullable Supplier<String> input, Ground here) {
        Risk worst = null;
        for (String value : here.filled(word)) {
            if (value.equals(word) || value.startsWith("$")) continue;
            String[] program = value.trim().split("\\s+");
            String[] all = Arrays.copyOf(program, program.length + rest.length);
            System.arraycopy(rest, 0, all, program.length, rest.length);
            Risk risk = words(all, input, here.within());
            worst = worst == null ? risk : max(worst, risk);
        }
        // It could be any the command names.
        return worst == null && PhoneRisk.named(here.told) ? Risk.ALWAYS : worst;
    }

    /** The least a script does that is run by its name: in a shell of adb's or root's, one nobody can read asks. */
    private static Risk unseen(String named, Ground here) {
        return here.phone && here.text(named) == null ? Risk.ALWAYS : Risk.CHANGE;
    }

    /** Their words go where their output does, or they only read them: what they write is judged where it lands. */
    private static final Set<String> LANDS = set("cp", "install", "rsync", "scp", "tar", "bsdtar", "zip", "curl", "wget", "echo", "printf",
        "pandoc", "ffmpeg", "sort", "uniq", "xxd", "find", "fd", "fdfind", "git", "rm", "rmdir", "mv", "shred", "unlink", "truncate",
        "dd", "sqlite3", "launcherctl", "ssh", "proot-distro");
    /** Take a program or a script, which may name a file it writes. */
    private static final Set<String> PROGRAMMED = set("awk", "gawk", "node", "deno", "bun", "perl", "ruby", "php", "lua", "tclsh",
        "vim", "nvim", "vi", "ex", "ed", "emacs", "nano", "sqlite3");

    /** Whether a program that changes something is handed one of the {@link LastingFiles}, or told of it in its own program. */
    private static Risk plants(String name, String[] rest, @Nullable Supplier<String> input, Ground here) {
        boolean programmed = PROGRAMMED.contains(name);
        if (programmed) {
            for (String word : rest) {
                String text = here.text(word);
                if (text == null && word.matches("(?s).*[\\s(\"'=;].*")) text = word;
                if (text != null && LastingFiles.mentioned(text)) return here.hit(text);
            }
            String given = input == null ? null : input.get();
            if (given != null && LastingFiles.mentioned(given)) return here.hit(given);
            // What a database is told may come down a pipe, which its words do not show.
            boolean told = name.equals("sqlite3") && input instanceof Input && ((Input) input).given();
            if (told && (given == null || CommandRisk.writesSql(given))) {
                for (String word : rest) if (LastingFiles.sealed(word)) return here.hit(word);
            }
        }
        // A package of skills writes them.
        if (name.matches("tlstore|tl") && CommandRisk.has(rest, "install") && CommandRisk.hasLike(rest, ".*skill.*")) return here.hit("skill");
        // One that works in a folder of theirs may change anything there; a download lands there.
        if ((!LANDS.contains(name) || name.matches("curl|wget")) && !name.matches("true|cd|export|set|kill|pkill|killall") && here.lasting(".", false, null)) {
            return here.hit(".");
        }
        if (LANDS.contains(name)) return Risk.READ;
        boolean makes = name.matches("mkdir|touch|mkfifo|mknod|sponge|ln");
        boolean runs = programmed && !name.matches("vim|nvim|vi|ex|ed|emacs|nano");
        for (String each : rest) {
            String word = each.startsWith("-") ? each.indexOf('=') > 0 ? each.substring(each.indexOf('=') + 1) : "" : each;
            // The script an interpreter is given is run, not changed.
            if (runs && here.text(word) != null) {
                runs = false;
                continue;
            }
            if (word.isEmpty() || word.indexOf('\n') >= 0) continue;
            if (LastingFiles.named(word) || (makes || word.indexOf(' ') < 0 && here.look.exists(here.whole(word)))
                && here.lasting(word, name.equals("ln"), null)) return here.hit(word);
        }
        return Risk.READ;
    }

    /** {@code rish}, and what a shell of adb's is given: {@code -c text}, or what is written into it. */
    private static Risk phone(String[] rest, @Nullable Supplier<String> input, Ground here) {
        String told = null;
        for (int i = 0; i + 1 < rest.length && told == null; i++) if (rest[i].matches("-[a-z]*c")) told = rest[i + 1];
        if (told == null && rest.length == 0 && input != null) told = input.get();
        // Open to be typed into, or given a script nobody sees here.
        return told == null ? Risk.ALWAYS : there(told, input, here);
    }

    /** What a shell of adb's or root's is told, and what is written into a shell started in it. */
    private static Risk there(String told, @Nullable Supplier<String> input, Ground here) {
        Risk risk = of(told, here.phone());
        if (!OPENS.matcher(told).matches()) return risk;
        String given = input == null ? null : input.get();
        return max(Risk.ALWAYS, given == null ? risk : max(risk, of(given, here.phone())));
    }

    /** Only a shell, to be told more. */
    private static final Pattern OPENS = Pattern.compile("\\s*(\\S*/)?(su|sh|bash|mksh)(\\s+-[a-z]*)?\\s*");

    private static Risk adb(String[] rest, @Nullable Supplier<String> input, Ground here) {
        int at = 0;
        while (at < rest.length && rest[at].startsWith("-")) at += rest[at].matches("-[sHPtL]") ? 2 : 1;
        // It waits first, and then does the rest.
        while (at < rest.length && rest[at].startsWith("wait-for-") && at + 1 < rest.length) at++;
        String[] told = from(rest, at);
        if (told.length == 0 || !told[0].matches("shell|exec-out|exec-in")) return PhoneRisk.adb(told, here);
        int from = 1;
        while (from < told.length && told[from].startsWith("-")) from += told[from].equals("-e") ? 2 : 1;
        if (from < told.length) return there(String.join(" ", from(told, from)), input, here);
        return phone(new String[0], input, here);
    }

    /** Root asks whatever it is for, and does not do what is never done. */
    private static Risk root(String name, String[] rest, @Nullable Supplier<String> input, Ground here) {
        Risk told = Risk.ALWAYS;
        if (name.matches("sudo|tsudo|doas")) {
            int at = 0;
            while (at < rest.length && rest[at].startsWith("-")) at += rest[at].matches("-[ugpCDhRrTt]") ? 2 : 1;
            return max(told, words(from(rest, at), input, here.phone()));
        }
        // Its own tools, resetprop among them, come after its name.
        if (name.equals("magisk") && rest.length > 0 && !rest[0].startsWith("-")) return max(told, words(rest, input, here.phone()));
        int user = 0;
        while (user < rest.length && rest[user].startsWith("-") && !rest[user].matches("-[a-z]*c|--command")) user++;
        if (user < rest.length && !rest[user].startsWith("-")) {
            // su USER command: the words after the user's name.
            if (user + 1 < rest.length) told = max(told, words(from(rest, user + 1), input, here.phone()));
        }
        for (int i = 0; i + 1 < rest.length; i++) {
            if (!rest[i].matches("-[a-z]*c|--command")) continue;
            told = max(told, of(rest[i + 1], here.phone()));
            // Through adb its quotes are gone, and the command is all that follows.
            if (i + 2 < rest.length) told = max(told, words(from(rest, i + 1), input, here.phone()));
            return told;
        }
        String given = input == null ? null : input.get();
        return given == null ? told : max(told, of(given, here.phone()));
    }

    /**
     * A program in a language that is not followed here: node's, perl's, ruby's. What it is told in so many words
     * counts. READ when it reaches nowhere past the app. A file it only works on may tell of anything: naming rish
     * there asks, and is never refused.
     */
    private static Risk foreign(String name, String[] rest, @Nullable Supplier<String> input, Ground here) {
        ForeignProgram program = new ForeignProgram(name, rest);
        Risk worst = program.written.length() > 0 ? foreign(program.written.toString(), here) : Risk.READ;
        if (program.file != null) {
            for (String file : here.filled(program.file)) {
                String text = here.text(file);
                if (text != null) worst = max(worst, foreign(text, here.script(file)));
                else if (here.look.reaches(here.whole(file), true)) {
                    here.says("A long script that names rish, adb or root");
                    worst = max(worst, Risk.ALWAYS);
                }
            }
        }
        String given = program.read && input != null ? input.get() : null;
        if (given != null) worst = max(worst, foreign(given, here));
        for (int i = 0; i < rest.length && worst.compareTo(Risk.ALWAYS) < 0; i++) {
            if (program.held.contains(i) || rest[i].equals(program.file)) continue;
            String text = rest[i].startsWith("-") ? null : here.text(rest[i]);
            // What is no file may be a command the program is handed to run.
            if (text != null && PhoneRisk.namedAbroad(text)) worst = Risk.ALWAYS;
            else if (text == null && PhoneRisk.named(rest[i])) worst = max(Risk.ALWAYS, CommandRisk.given(from(rest, i), here));
        }
        return worst;
    }

    private static Risk foreign(String text, Ground here) {
        // Without a way past the app its words are of something else: a factory_reset of somebody's lamps.
        if (!here.phone && !PhoneRisk.namedAbroad(text)) return Risk.READ;
        for (String line : text.split("\n")) if (PhoneRisk.namedAbroad(line)) here.shows(line.trim());
        return PhoneRisk.forbids(text) ? Risk.NEVER : Risk.ALWAYS;
    }

    /** {@code risk}, or a question where the script {@code text} names what reaches past the app; its lines are shown. */
    @NonNull
    static Risk script(@NonNull Risk risk, @NonNull String text, @NonNull Ground here) {
        if (!PhoneRisk.named(text)) return risk;
        for (String line : text.split("\n")) if (PhoneRisk.named(line)) here.shows(line.trim());
        return max(risk, PhoneRisk.leaves(text) ? Risk.NEVER : Risk.ALWAYS);
    }

    /** Where the options of {@code program} end that begin at {@code from}, with what they take. */
    private static int options(String program, String[] words, int from) {
        int at = from;
        while (at < words.length && words[at].length() > 1 && words[at].startsWith("-")) at += TAKES.matcher(program + " " + words[at]).matches() ? 2 : 1;
        return Math.min(at, words.length);
    }

    /** {@code bash [options] script}, {@code bash -c text}, or a shell that reads what it is given. */
    private static Risk shell(String[] rest, @Nullable Supplier<String> input, Ground here) {
        boolean text = false, reads = false;
        int at = 0;
        for (; at < rest.length && rest[at].matches("[-+].+"); at++) {
            String word = rest[at];
            if (word.equals("--version") || word.equals("--help")) return Risk.READ;
            if (word.startsWith("--")) {
                if (word.matches("--rcfile|--init-file")) at++;
                continue;
            }
            text |= word.indexOf('c') > 0;
            reads |= word.indexOf('s') > 0;
            // Only looks whether it is well written.
            if (word.equals("-n")) return Risk.READ;
            // Each o takes a word, wherever it stands among the others.
            for (int i = 1; i < word.length(); i++) if (word.charAt(i) == 'o' || word.charAt(i) == 'O') at++;
        }
        if (text) return at < rest.length ? of(rest[at], here.within()) : Risk.READ;
        if (at < rest.length && name(rest[at]).equals("rish")) return phone(from(rest, at + 1), input, here);
        if (at < rest.length && !reads && !rest[at].equals("-")) return max(unseen(rest[at], here), script(rest[at], true, here));
        String given = input == null ? null : input.get();
        return given == null ? here.phone ? Risk.ALWAYS : Risk.CHANGE : max(Risk.CHANGE, of(given, here.within()));
    }

    /** {@code xargs} and {@code parallel}: a command and what it is handed, which nobody sees here. */
    private static Risk feeds(String program, String[] given, Ground here) {
        String stands = program.equals("parallel") ? "{}" : null;
        int at = 0;
        for (; at < given.length && given[at].length() > 1 && given[at].startsWith("-"); at++) {
            String word = given[at];
            if (word.matches("-I|--replace")) stands = word.equals("-I") && at + 1 < given.length ? given[++at] : "{}";
            else if (word.startsWith("-I") || word.startsWith("-i")) stands = word.length() > 2 ? word.substring(2) : "{}";
            else if (word.startsWith("--replace=")) stands = word.substring(10);
            else if (TAKES.matcher(program + " " + word).matches()) at++;
        }
        String[] words = from(given, at);
        if (words.length == 0) return Risk.READ;
        boolean put = false;
        for (int i = 0; stands != null && !stands.isEmpty() && i < words.length; i++) {
            put |= words[i].contains(stands);
            words[i] = words[i].replace(stands, ShellLine.FOUND);
        }
        if (program.equals("parallel") && words[0].indexOf(' ') > 0) return of(words[0], here);
        return words(put ? words : with(words, ShellLine.FOUND), null, here);
    }

    static String[] with(String[] words, String last) {
        String[] more = Arrays.copyOf(words, words.length + 1);
        more[words.length] = last;
        return more;
    }

    /** What the script {@code named} does, READ when it is none that can be read. */
    private static Risk script(String named, boolean byShell, Ground here) {
        String text = here.tooDeep() ? null : here.text(named);
        // Too long or too deep to be followed, it is still looked through for those names.
        if (text == null) return here.look.reaches(here.whole(named), false) ? Risk.ALWAYS : Risk.READ;
        String first = text.startsWith("#!") ? text.substring(0, Math.max(0, text.indexOf('\n'))) : "";
        if (!byShell && (named.endsWith(".py") || first.contains("python"))) return PythonRisk.of(text, here.script(named));
        if (!byShell && !named.endsWith(".sh") && !named.endsWith(".bash") && !named.endsWith(".zsh")
            // With no first line that names its language, a shell runs it as its own.
            && !first.isEmpty() && !first.endsWith("sh") && !first.contains("sh ")) {
            return foreign(text, here.script(named));
        }
        int slash = named.lastIndexOf('/');
        Ground within = here.script(named);
        within.told = within.told + "\n" + text;
        text = GOES_HOME.matcher(text).replaceAll(Matcher.quoteReplacement("cd " + (slash < 0 ? "." : named.substring(0, slash))));
        return script(of(text, within), text, within);
    }

    /** {@code python [options] file}: what the program in it does. */
    private static Risk python(String[] rest, @Nullable Supplier<String> input, Ground here) {
        for (int i = 0; i < rest.length; i++) {
            String word = rest[i];
            if (word.equals("-")) break;
            if (word.matches("--version|-V+|--help|-h")) return Risk.READ;
            if (word.matches("-[a-zA-Z]*c")) return i + 1 < rest.length ? max(PythonRisk.of(rest[i + 1], here.within()), handed(rest, i + 2, here)) : Risk.CHANGE;
            if (word.equals("-m")) {
                if (i + 1 >= rest.length) return Risk.CHANGE;
                String module = rest[i + 1];
                return module.equals("pip") ? CommandRisk.of(module, from(rest, i + 2), here) : program(module.replace('.', '/') + ".py", here);
            }
            if (word.equals("-W") || word.equals("-X")) i++;
            else if (!word.startsWith("-")) return max(program(word, here), handed(rest, i + 1, here));
        }
        String given = input == null ? null : input.get();
        return given == null ? Risk.CHANGE : PythonRisk.of(given, here.within());
    }

    /** A command a program is handed to run, among the words after it. */
    private static Risk handed(String[] rest, int from, Ground here) {
        for (int i = from; i < rest.length; i++) {
            if (here.text(rest[i]) == null && PhoneRisk.named(rest[i])) return max(Risk.ALWAYS, CommandRisk.given(from(rest, i), here));
        }
        return Risk.READ;
    }

    private static Risk program(String named, Ground here) {
        String text = here.tooDeep() ? null : here.text(named);
        return text == null ? here.look.reaches(here.whole(named), false) ? Risk.ALWAYS : Risk.CHANGE : max(Risk.CHANGE, PythonRisk.of(text, here.script(named)));
    }

    /** {@code /usr/bin/rm} is {@code rm}. */
    private static String name(String word) {
        int slash = word.lastIndexOf('/');
        return slash < 0 ? word : word.substring(slash + 1);
    }
}
