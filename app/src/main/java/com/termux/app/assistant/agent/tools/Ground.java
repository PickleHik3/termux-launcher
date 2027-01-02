package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolOutput;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** Where a command or a script runs, and so which of the paths it names are the chat's own. */
final class Ground {
    /** Stands in a path for what only running it would tell. */
    static final String UNKNOWN = "$1";
    /** A script that runs a script that runs a script: this deep and no further. */
    private static final int SCRIPTS_DEEP = 3;
    private static final long LOOKED_THROUGH_MOST = 2L * 1024 * 1024;
    private static final int INNER_MOST = 40;
    private static final int WORDS_MOST = 100_000;
    /** How much of what the command writes into one file is kept, and how much is copied for all of them. */
    private static final int KEPT_MOST = (int) BashTool.SCRIPT_MOST_BYTES;
    private static final int COPIED_MOST = 8_000_000;
    private static final int LINE_SHOWN = 120;
    /** {@code {a,~/b}} is two paths, and one of them lies outside. */
    private static final Pattern BRACES_OUT = Pattern.compile("\\{([^{}]*,)?(~|/|\\.\\.)");
    /** What only the shell makes a name of. */
    private static final Pattern SIGN = Pattern.compile("[*?\\[{$]");

    /** What is on the phone, for the guess to look at. Paths are whole, {@code ~/…}, or start at the chat's folder. */
    interface Look {
        /** Writing to a file that is not there makes one and overwrites nothing. */
        boolean exists(@NonNull String path);

        boolean folder(@NonNull String path);

        /** Whether what starts in the folder commands start in starts in the chat's own: not so in a folder of the user's. */
        boolean startsInOwn();

        /** Whether it lies in the chat's own folder. */
        boolean own(@NonNull String path);

        /** Whether the user's folder lies in this one, which is the chat's own else: so it can be in a sandbox. */
        default boolean holdsProject(@NonNull String path) {
            return false;
        }

        /** What stands in it, or null when it is no text short enough to read through. */
        @Nullable String text(@NonNull String path);

        /** Whether it is a script too long for {@link #text} that names what reaches past the app; {@code abroad}: no shell's or Python's. */
        default boolean reaches(@NonNull String path, boolean abroad) {
            return false;
        }

        /** Whether it is one of the {@link LastingFiles}, as the far end of a link too. */
        default boolean lasting(@NonNull String path) {
            return false;
        }

        /** Whether this line of a settings file says what is set already. */
        default boolean settled(@NonNull String line) {
            return false;
        }

        /** Whether the launcher reads it: a new one changes how it looks. */
        default boolean launchers(@NonNull String path) {
            return false;
        }

        /** Whether one of them lies in this folder; {@code names}: of those only one so named. */
        default boolean holdsLasting(@NonNull String path, @Nullable Pattern names) {
            return false;
        }

        /** The names in a folder, or null. */
        @Nullable default String[] children(@NonNull String path) {
            return null;
        }
    }

    /** Sees nothing: every file may be there, and no script can be read. */
    @VisibleForTesting
    static final Look BLIND = new Look() {
        @Override public boolean exists(@NonNull String path) {
            return true;
        }

        @Override public boolean folder(@NonNull String path) {
            return false;
        }

        @Override public boolean startsInOwn() {
            return true;
        }

        @Override public boolean own(@NonNull String path) {
            return false;
        }

        @Nullable @Override public String text(@NonNull String path) {
            return null;
        }
    };

    /** What was found of the {@link LastingFiles} in all of one command. */
    static final class Found {
        /** It changes one of them. */
        boolean lasting;
        /** It changes what only the app's own pages may. */
        boolean sealed;
    }

    /** The values a name is given by the command, for a path that holds it; this many of each path at most. */
    private static final int VALUES_MOST = 40;
    private static final Pattern BRACES = Pattern.compile("(?<!\\$)(\\{)([^{},]*+,[^{}]*+)\\}");
    /** The user waits for the guess, on the phone's home screen: one that takes longer asks instead. */
    private static final long LONGEST_NS = 1_500_000_000L;
    private static final Pattern NAME_HELD = Pattern.compile("\\$\\{?([A-Za-z_]\\w*)\\}?");

    // Set while one is made, never after.
    @NonNull Look look = BLIND;
    /** The script these words stand in, as it was named; null for what the model typed. */
    @Nullable String file;
    /** The folder it runs in: empty is the chat's, null one that is not known. */
    @Nullable String at;
    /** Whether no more is to be known: {@link #at} is where it runs, or it has gone nowhere yet. */
    boolean sure;
    /** Whether every folder it works in is the chat's own, so that a relative path is. */
    boolean stays;
    /** Whether nothing in it names a place outside, so that a path held in a variable is the chat's own too. */
    boolean closed;
    /** Whether paths come to it from elsewhere, so that a variable may hold any. */
    boolean fed;
    /** Whether it runs on another machine, or in another system on this one: no path there is the chat's. */
    boolean away;
    /** Whether it runs in a shell of adb's or root's: there, what is not known asks. */
    boolean phone;
    /** Whether this is a look ahead: what a file holds may be another by the time it is used. */
    boolean ahead;
    /** Whether launcherctl then asks about it once more when it runs, and looks into the file as it is by then. */
    boolean askedAgain;
    /** Takes the lines of scripts that make the command ask; null when nobody reads them. */
    @Nullable List<String> why;
    /** The files the command itself has written so far, with what stands in them: they are not on the phone yet. */
    private Map<String, String> written;
    private int scripts;
    private int inner;
    /** How many words may still be looked at, and how much text copied, for all grounds of one command: the user waits for it. */
    private int[] left;
    /** The command as the model gave it, and the script this stands in. */
    @NonNull String told = "";
    Found found = new Found();
    private Map<String, List<String>> values;
    private long began;
    /** Whether {@link #told} names a lasting file, once looked for. */
    @Nullable private Boolean mentions;
    @Nullable private String mentionsOf;

    private Ground() {
    }

    private Ground copy() {
        Ground copy = new Ground();
        copy.look = look;
        copy.file = file;
        copy.at = at;
        copy.sure = sure;
        copy.stays = stays;
        copy.closed = closed;
        copy.fed = fed;
        copy.away = away;
        copy.phone = phone;
        copy.ahead = ahead;
        copy.askedAgain = askedAgain;
        copy.why = why;
        copy.written = written;
        copy.scripts = scripts;
        copy.inner = inner;
        copy.left = left;
        copy.told = told;
        copy.found = found;
        copy.values = values;
        copy.began = began;
        copy.mentions = mentions;
        copy.mentionsOf = mentionsOf;
        return copy;
    }

    /** {@code inChatFolder}: false for a command that starts somewhere nobody knows, as in a terminal. */
    @NonNull
    static Ground start(@NonNull Look look, boolean inChatFolder, @Nullable List<String> why) {
        Ground start = new Ground();
        start.look = look;
        start.at = inChatFolder ? "" : null;
        start.sure = start.closed = true;
        start.stays = inChatFolder && look.startsInOwn();
        start.why = why;
        start.written = new HashMap<>();
        start.left = new int[]{WORDS_MOST, COPIED_MOST};
        start.values = new HashMap<>();
        start.began = System.nanoTime();
        return start;
    }

    @NonNull
    Ground at(@Nullable String at, boolean sure, boolean stays, boolean closed) {
        Ground there = copy();
        there.at = at;
        there.sure = sure;
        there.stays = stays;
        there.closed = closed;
        return there;
    }

    /** The ground of the script {@code named}. One a terminal was given by a bare name was found in the chat's folder. */
    @NonNull
    Ground script(@NonNull String named) {
        Ground there = run();
        there.file = named;
        there.stays |= at == null && sure && !fed && !away && look.startsInOwn();
        if (askedAgain) {
            String text = text(named);
            // Its first line may name env, to find the shell.
            there.askedAgain = text != null && !BashRisk.HIDES_CALLER.matcher(text.replaceFirst("^#!\\S*/env[ \\t]+\\w+(?=\\s|$)", "")).find();
        }
        if (at == null) there.at = "";
        return there;
    }

    /** The ground of a program written into this command, or run by one: it stands in no other file. */
    @NonNull
    Ground run() {
        Ground there = copy();
        there.scripts++;
        there.inner++;
        return there;
    }

    /** The ground of a command that stands in this one. Where that is a script, its own line is the one to show. */
    @NonNull
    Ground within() {
        Ground there = copy();
        there.inner++;
        if (file != null) there.why = null;
        return there;
    }

    /** The same for paths another program hands on. {@code own}: they are the chat's, for that one looked nowhere else. */
    @NonNull
    Ground fed(boolean own) {
        Ground there = within();
        there.closed = own;
        there.fed = !own;
        // A pane, another machine: a shell of its own, which does not know whose chat it runs for.
        there.askedAgain &= own;
        return there;
    }

    /** The same on another machine. */
    @NonNull
    Ground away() {
        Ground there = fed(false).at(null, false, false, false);
        there.away = true;
        return there;
    }

    /** The same in a shell of adb's or root's. */
    @NonNull
    Ground phone() {
        Ground there = away();
        there.phone = true;
        return there;
    }

    /** The same for a program told to work in {@code folder}. */
    @NonNull
    Ground in(@NonNull String folder) {
        return at(hole(folder) < 0 ? whole(folder) : null, sure, ownFolder(folder), closed);
    }

    /** The same with nobody reading the lines. */
    @NonNull
    Ground quiet() {
        Ground there = copy();
        there.why = null;
        return there;
    }

    /** The command writes {@code text} to {@code path}, which it may run later. */
    void wrote(@NonNull String path, @NonNull String text) {
        String before = written.get(whole(path));
        String now = before == null ? text : before + "\n" + text;
        if (now.length() > KEPT_MOST) now = now.substring(0, KEPT_MOST);
        left[1] -= now.length();
        // A command that writes so much is a strange one: the rest of it is not looked at, and it asks.
        if (left[1] < 0) left[0] = -1;
        else written.put(whole(path), now);
    }

    /** What stands in the script {@code named}, or null when it cannot be read. */
    @Nullable
    String text(@NonNull String named) {
        String text = written.get(whole(named));
        if (text != null) return text;
        text = look.text(whole(named));
        if (text != null) return text;
        // Written under its whole name and run by its short one.
        String name = named.substring(named.lastIndexOf('/') + 1);
        for (Map.Entry<String, String> each : written.entrySet()) if (each.getKey().endsWith("/" + name) || each.getKey().equals(name)) return each.getValue();
        return null;
    }

    /** {@code line} of this script makes the command ask. What the model typed itself is on the card already. */
    void shows(@NonNull String line) {
        if (why == null || file == null) return;
        String said = "# in " + file.substring(file.lastIndexOf('/') + 1) + ":\n" + ToolOutput.line(line, LINE_SHOWN);
        if (!why.contains(said)) why.add(said);
    }

    /** What comes of the command, in words: the user need not know what it means. */
    void says(@NonNull String what) {
        if (why != null && !why.contains("# " + what)) why.add("# " + what);
    }

    /** The command gives {@code name} this value, in a loop or by itself. */
    void sets(@NonNull String name, @NonNull String value) {
        List<String> all = values.computeIfAbsent(name, n -> new ArrayList<>());
        if (all.size() < VALUES_MOST && !all.contains(value) && !value.contains("$" + name)) all.add(value);
    }

    /** A change to one of the {@link LastingFiles}. */
    @NonNull
    Risk hit(@NonNull String path) {
        found.lasting = true;
        if (LastingFiles.sealed(path)) found.sealed = true;
        says("Changes what every later chat is given");
        return Risk.ALWAYS;
    }

    /** {@code path} with the names the command gave values put in; itself when it holds none. */
    @NonNull
    List<String> filled(@NonNull String path) {
        List<String> out = new ArrayList<>();
        out.add(path);
        for (int i = 0; i < out.size() && out.size() < VALUES_MOST; i++) {
            // {a,b} is two paths.
            Matcher braces = BRACES.matcher(out.get(i));
            if (braces.find()) {
                for (String one : braces.group(2).split(",", -1)) {
                    if (out.size() < VALUES_MOST) out.add(out.get(i).substring(0, braces.start(1)) + one + out.get(i).substring(braces.end()));
                }
            }
            Matcher m = NAME_HELD.matcher(out.get(i));
            while (m.find()) {
                List<String> given = values.get(m.group(1));
                if (given == null) continue;
                String text = out.get(i);
                for (String value : given) {
                    if (out.size() < VALUES_MOST) out.add(text.substring(0, m.start()) + value + text.substring(m.end()));
                }
                break;
            }
        }
        return out;
    }

    /**
     * Whether writing to {@code path} changes one of the {@link LastingFiles}. {@code holds}: so does doing
     * it to a folder they lie in, as deleting or unpacking over it; {@code names}: only those so named.
     */
    boolean lasting(@NonNull String path, boolean holds, @Nullable Pattern names) {
        if (path.isEmpty()) return false;
        // Told as a command that cannot be read: it asks.
        if (late()) throw new IllegalStateException("Too much to look at");
        for (String each : filled(path)) {
            String whole = whole(each);
            if (LastingFiles.named(whole)) return true;
            boolean relative = !whole.startsWith("/") && !whole.startsWith("~");
            // Somewhere nobody knows: the command's own words are what there is to go by.
            if (relative && at == null && (!sure && mentioned() || whole.equals("memory.md"))) return true;
            if (relative && at == null) continue;
            if (hole(whole) < 0 && whole.indexOf('?') < 0 && whole.indexOf('[') < 0 && whole.indexOf('{') < 0) {
                if (look.lasting(whole) || holds && look.holdsLasting(whole, names)) return true;
                continue;
            }
            if (whole.indexOf('$') >= 0 && !whole.startsWith(ShellLine.TEMP)) {
                String before = whole.substring(0, whole.indexOf('$'));
                if (before.matches("(?i)(.*/)?\\.(assistant|agents|pi)/") || mentioned()) return true;
            }
            if (matches(whole, holds, names, new int[]{200})) return true;
        }
        return false;
    }

    /** What a glob stands for of the files that are there, one folder level at a time. */
    private boolean matches(String path, boolean holds, @Nullable Pattern names, int[] left) {
        String[] steps = path.split("/", -1);
        int glob = 0;
        while (glob < steps.length && !steps[glob].matches(".*[*?\\[{].*")) glob++;
        if (glob == steps.length) return look.lasting(path) || holds && look.holdsLasting(path, names);
        if (steps[glob].indexOf('$') >= 0) return false;
        String folder = String.join("/", Arrays.asList(steps).subList(0, glob));
        String[] children = look.children(folder.isEmpty() ? path.startsWith("/") ? "/" : "." : folder);
        Pattern pattern = glob(steps[glob]);
        if (children == null || pattern == null) return false;
        String rest = String.join("/", Arrays.asList(steps).subList(glob + 1, steps.length));
        for (String child : children) {
            // A shell's * does not take what begins with a point.
            if (child.startsWith(".") && !steps[glob].startsWith(".") || !pattern.matcher(child).matches()) continue;
            if (left[0]-- <= 0) return false;
            String there = (folder.isEmpty() ? path.startsWith("/") ? "/" : "" : folder + "/") + child + (rest.isEmpty() ? "" : "/" + rest);
            if (LastingFiles.named(there) || matches(there, holds, names, left)) return true;
        }
        return false;
    }

    /** A shell's pattern as a regular one; null when it cannot be read as one. */
    @Nullable
    static Pattern glob(@NonNull String glob) {
        StringBuilder out = new StringBuilder();
        int braces = 0;
        for (int i = 0; i < glob.length(); i++) {
            char c = glob.charAt(i);
            if (c == '*') out.append(".*");
            else if (c == '?') out.append('.');
            else if (c == '[' || c == ']') out.append(c);
            else if (c == '!' && i > 0 && glob.charAt(i - 1) == '[') out.append('^');
            else if (c == '{') {
                braces++;
                out.append("(?:");
            } else if (c == '}' && braces > 0) {
                braces--;
                out.append(')');
            } else if (c == ',' && braces > 0) out.append('|');
            else if (Character.isLetterOrDigit(c) || c == '-') out.append(c);
            else out.append('\\').append(c);
        }
        try {
            return Pattern.compile(out.toString(), Pattern.CASE_INSENSITIVE);
        } catch (PatternSyntaxException e) {
            return null;
        }
    }

    boolean tooDeep() {
        return scripts >= SCRIPTS_DEEP;
    }

    /** Whether a command of {@code words} more is too much to look at: commands in commands without end. */
    boolean lost(int words) {
        left[0] -= words + 1;
        return inner > INNER_MOST || left[0] < 0 || late();
    }

    private boolean late() {
        return System.nanoTime() - began > LONGEST_NS;
    }

    private boolean mentioned() {
        //noinspection StringEquality
        if (mentions == null || mentionsOf != told) {
            mentionsOf = told;
            mentions = LastingFiles.mentioned(told);
        }
        return mentions;
    }

    private boolean partition(String path) {
        for (String each : filled(path)) if (PhoneRisk.partition(each)) return true;
        return false;
    }

    @NonNull
    String whole(@NonNull String path) {
        String tidy = path.startsWith("./") && path.length() > 2 ? path.substring(2) : path;
        return path.startsWith("/") || path.startsWith("~") || at == null || at.isEmpty() ? tidy : at + "/" + tidy;
    }

    boolean own(@NonNull String path) {
        if (path.isEmpty() || path.equals(".") || path.equals("..") || path.startsWith("../") || path.contains("/../")
            || path.endsWith("/..") || path.indexOf('{') >= 0 && BRACES_OUT.matcher(path).find()) return false;
        if (path.startsWith(ShellLine.TEMP)) return true;
        if (away) return false;
        int hole = hole(path);
        int folder = hole < 0 ? -1 : path.lastIndexOf('/', hole);
        if (path.startsWith("/") || path.startsWith("~")) return look.own(hole < 0 ? path : path.substring(0, Math.max(0, folder)));
        // What stands before the hole keeps it in the folder: app-$v and app/$v.
        return hole != 0 || path.charAt(hole) == '*' ? stays : stays && closed;
    }

    /** What writing to {@code path} does, adding to it as well: a file of the user's is then not as it was. */
    @NonNull
    Risk writes(@NonNull String path) {
        if (path.equals("/dev/null") || path.equals("/dev/stderr") || path.equals("/dev/stdout")) return Risk.READ;
        if (partition(path)) return Risk.NEVER;
        if (lasting(path, false, null)) return hit(path);
        if (own(path)) return Risk.CHANGE;
        boolean known = !away && hole(path) < 0 && (path.startsWith("/") || path.startsWith("~/") || at != null && sure);
        return known && !look.exists(whole(path)) && !look.launchers(whole(path)) ? Risk.CHANGE : Risk.OVERWRITE;
    }

    /** What deleting or moving {@code path} does. */
    @NonNull
    Risk loses(@NonNull String path) {
        return partition(path) ? Risk.NEVER : lasting(path, true, null) ? hit(path) : own(path) ? Risk.CHANGE : Risk.DESTRUCTIVE;
    }

    /** What copying {@code from} to {@code to} does: into a folder it keeps its name. */
    @NonNull
    Risk puts(@NonNull String from, @NonNull String to) {
        String name = from.substring(from.lastIndexOf('/') + 1);
        // All that is in a folder, poured into another.
        if (name.isEmpty() || name.equals(".") || name.equals("..")) return max(writes(to), fills(to));
        boolean folder = to.endsWith("/") || hole(to) < 0 && look.folder(whole(to));
        Risk risk = writes(folder ? to + (to.endsWith("/") ? "" : "/") + name : to);
        // A folder that brings such files with it makes them there.
        return !lasting(from, false, null) && from.indexOf('$') < 0 && look.holdsLasting(whole(from), null) ? max(risk, hit(to)) : risk;
    }

    /** What unpacking into {@code folder} does: what lies there may give way, and what that is nobody sees here. */
    @NonNull
    Risk fills(@NonNull String folder) {
        if (lasting(folder, true, null)) return hit(folder);
        if (ownFolder(folder)) return Risk.CHANGE;
        if (look.holdsProject(whole(folder))) return Risk.OVERWRITE;
        boolean known = !away && hole(folder) < 0 && (folder.startsWith("/") || folder.startsWith("~") || at != null && sure);
        return known && !look.exists(whole(folder)) ? Risk.CHANGE : Risk.OVERWRITE;
    }

    /** Whether all in {@code folder} is the chat's own. */
    boolean ownFolder(@NonNull String folder) {
        return own(inside(folder)) && !look.holdsProject(whole(folder));
    }

    /** A path in {@code folder}. */
    @NonNull
    private static String inside(@NonNull String folder) {
        return folder.equals(".") || folder.equals("./") ? "x" : folder + (folder.endsWith("/") ? "x" : "/x");
    }

    private static Risk max(Risk a, Risk b) {
        return CommandRisk.max(a, b);
    }

    /** Where in {@code path} stands what only running it would tell. */
    private static int hole(String path) {
        int variable = path.indexOf('$');
        int any = path.indexOf('*');
        return variable < 0 ? any : any < 0 ? variable : Math.min(variable, any);
    }

    /** The phone as {@code context} finds it. */
    @NonNull
    static Look look(@NonNull ToolContext context) {
        LastingFiles lasting = new LastingFiles(context.home, context.workDir);
        return new Look() {
            @Override public boolean settled(@NonNull String line) {
                return context.settled.test(line);
            }

            @Override public boolean lasting(@NonNull String path) {
                return !path.isEmpty() && lasting.is(context.resolve(path));
            }

            @Override public boolean holdsLasting(@NonNull String path, @Nullable Pattern names) {
                return !path.isEmpty() && lasting.holds(context.resolve(path), names);
            }

            @Nullable @Override public String[] children(@NonNull String path) {
                return context.resolve(path).list();
            }

            @Override public boolean exists(@NonNull String path) {
                return context.exists(context.resolve(path));
            }

            @Override public boolean launchers(@NonNull String path) {
                return com.termux.app.state.LauncherFiles.isOne(context.home, context.resolve(path));
            }

            @Override public boolean folder(@NonNull String path) {
                return context.resolve(path).isDirectory();
            }

            @Override public boolean startsInOwn() {
                return context.inOwnDir(context.workDir);
            }

            @Override public boolean own(@NonNull String path) {
                Matcher sign = SIGN.matcher(path);
                // What a sign stands for is in the folder before it.
                String known = sign.find() && path.lastIndexOf('/', sign.start()) >= 0 ? path.substring(0, path.lastIndexOf('/', sign.start())) : path;
                return !known.isEmpty() && context.inOwnDir(context.resolve(known));
            }

            @Override public boolean holdsProject(@NonNull String path) {
                return context.holdsProject(context.resolve(path));
            }

            @Override public boolean reaches(@NonNull String path, boolean abroad) {
                File file = context.resolve(path);
                try {
                    if (!file.isFile() || file.length() > LOOKED_THROUGH_MOST || Files.binary(file)) return false;
                    String text = Files.text(file, LOOKED_THROUGH_MOST);
                    // Run by its own name, its first line tells whose it is.
                    String first = text.startsWith("#!") ? text.substring(0, Math.max(0, text.indexOf('\n'))) : "";
                    return abroad || first.matches(".*\\b(node|deno|bun|perl|ruby|php|lua)\\b.*") ? PhoneRisk.namedAbroad(text) : PhoneRisk.named(text);
                } catch (IOException | RuntimeException e) {
                    return false;
                }
            }

            @Nullable @Override public String text(@NonNull String path) {
                File file = context.resolve(path);
                try {
                    return file.isFile() && file.length() <= BashTool.SCRIPT_MOST_BYTES && !Files.binary(file)
                        ? Files.text(file, BashTool.SCRIPT_MOST_BYTES) : null;
                } catch (IOException | RuntimeException e) {
                    return null;
                }
            }
        };
    }
}
