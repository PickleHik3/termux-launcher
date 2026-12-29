package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolOutput;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Where a command or a script runs, and so which of the paths it names are the chat's own. */
final class Ground {
    /** Stands in a path for what only running it would tell. */
    static final String UNKNOWN = "$1";
    /** A script that runs a script that runs a script: this deep and no further. */
    private static final int SCRIPTS_DEEP = 3;
    private static final int INNER_MOST = 40;
    private static final int WORDS_MOST = 100_000;
    /** How much of what the command writes into one file is kept, and how much is copied for all of them. */
    private static final int KEPT_MOST = (int) BashTool.SCRIPT_MOST_BYTES;
    private static final int COPIED_MOST = 8_000_000;
    private static final int LINE_SHOWN = 120;
    /** {@code {a,~/b}} is two paths, and one of them lies outside. */
    private static final Pattern BRACES_OUT = Pattern.compile("\\{([^{}]*,)?(~|/|\\.\\.)");

    /** What is on the phone, for the guess to look at. Paths are whole, {@code ~/…}, or start at the chat's folder. */
    interface Look {
        /** Writing to a file that is not there makes one and overwrites nothing. */
        boolean exists(@NonNull String path);

        boolean folder(@NonNull String path);

        /** Whether what starts in the folder commands start in starts in the chat's own: not so in a folder of the user's. */
        boolean startsInOwn();

        /** Whether it lies in the chat's own folder. */
        boolean own(@NonNull String path);

        /** What stands in it, or null when it is no text short enough to read through. */
        @Nullable String text(@NonNull String path);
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
    /** Takes the lines of scripts that make the command ask; null when nobody reads them. */
    @Nullable List<String> why;
    /** The files the command itself has written so far, with what stands in them: they are not on the phone yet. */
    private Map<String, String> written;
    private int scripts;
    private int inner;
    /** How many words may still be looked at, and how much text copied, for all grounds of one command: the user waits for it. */
    private int[] left;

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
        copy.why = why;
        copy.written = written;
        copy.scripts = scripts;
        copy.inner = inner;
        copy.left = left;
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
        return at(hole(folder) < 0 ? whole(folder) : null, sure, own(inside(folder)), closed);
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

    boolean tooDeep() {
        return scripts >= SCRIPTS_DEEP;
    }

    /** Whether a command of {@code words} more is too much to look at: commands in commands without end. */
    boolean lost(int words) {
        left[0] -= words + 1;
        return inner > INNER_MOST || left[0] < 0;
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
        if (PhoneRisk.partition(path)) return Risk.NEVER;
        if (own(path)) return Risk.CHANGE;
        boolean known = !away && hole(path) < 0 && (path.startsWith("/") || path.startsWith("~/") || at != null && sure);
        return known && !look.exists(whole(path)) ? Risk.CHANGE : Risk.OVERWRITE;
    }

    /** What deleting or moving {@code path} does. */
    @NonNull
    Risk loses(@NonNull String path) {
        return PhoneRisk.partition(path) ? Risk.NEVER : own(path) ? Risk.CHANGE : Risk.DESTRUCTIVE;
    }

    /** What copying {@code from} to {@code to} does: into a folder it keeps its name. */
    @NonNull
    Risk puts(@NonNull String from, @NonNull String to) {
        boolean folder = to.endsWith("/") || hole(to) < 0 && look.folder(whole(to));
        return writes(folder ? to + (to.endsWith("/") ? "" : "/") + from.substring(from.lastIndexOf('/') + 1) : to);
    }

    /** What unpacking into {@code folder} does: what lies there may give way, and what that is nobody sees here. */
    @NonNull
    Risk fills(@NonNull String folder) {
        if (own(inside(folder))) return Risk.CHANGE;
        boolean known = !away && hole(folder) < 0 && (folder.startsWith("/") || folder.startsWith("~") || at != null && sure);
        return known && !look.exists(whole(folder)) ? Risk.CHANGE : Risk.OVERWRITE;
    }

    /** A path in {@code folder}. */
    @NonNull
    static String inside(@NonNull String folder) {
        return folder.equals(".") || folder.equals("./") ? "x" : folder + (folder.endsWith("/") ? "x" : "/x");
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
        return new Look() {
            @Override public boolean exists(@NonNull String path) {
                return context.resolve(path).exists();
            }

            @Override public boolean folder(@NonNull String path) {
                return context.resolve(path).isDirectory();
            }

            @Override public boolean startsInOwn() {
                return context.inOwnDir(context.workDir);
            }

            @Override public boolean own(@NonNull String path) {
                return !path.isEmpty() && context.inOwnDir(context.resolve(path));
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
