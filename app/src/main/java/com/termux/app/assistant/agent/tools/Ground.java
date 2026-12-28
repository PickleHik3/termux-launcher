package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolOutput;

import java.io.File;
import java.io.IOException;
import java.util.List;

/** Where a command or a script runs, and so which of the paths it names are the chat's own. */
final class Ground {
    /** Stands in a path for what only running it would tell. */
    static final String UNKNOWN = "$1";
    /** A script that runs a script that runs a script: this deep and no further. */
    private static final int SCRIPTS_DEEP = 3;
    private static final int LINE_SHOWN = 120;

    /** What is on the phone, for the guess to look at. Paths are whole, {@code ~/…}, or start at the chat's folder. */
    interface Look {
        /** Writing to a file that is not there makes one and overwrites nothing. */
        boolean exists(@NonNull String path);

        boolean folder(@NonNull String path);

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

        @Override public boolean own(@NonNull String path) {
            return false;
        }

        @Nullable @Override public String text(@NonNull String path) {
            return null;
        }
    };

    @NonNull final Look look;
    /** The script these words stand in, as it was named; null for what the model typed. */
    @Nullable final String file;
    /** The folder it runs in: empty is the chat's, null one that is not known. */
    @Nullable final String at;
    /** Whether all of it runs in {@link #at}. */
    final boolean sure;
    /** Whether every folder it works in is the chat's own, so that a relative path is. */
    final boolean stays;
    /** Whether nothing in it names a place outside, so that a path held in a variable is the chat's own too. */
    final boolean closed;
    /** Takes the lines of scripts that make the command ask; null when nobody reads them. */
    @Nullable final List<String> why;
    private final int depth;

    private Ground(Look look, String file, String at, boolean sure, boolean stays, boolean closed, List<String> why, int depth) {
        this.look = look;
        this.file = file;
        this.at = at;
        this.sure = sure;
        this.stays = stays;
        this.closed = closed;
        this.why = why;
        this.depth = depth;
    }

    /** {@code inChatFolder}: false for a command that starts somewhere nobody knows, as in a terminal. */
    @NonNull
    static Ground start(@NonNull Look look, boolean inChatFolder, @Nullable List<String> why) {
        return new Ground(look, null, inChatFolder ? "" : null, true, inChatFolder, true, why, 0);
    }

    @NonNull
    Ground at(@Nullable String at, boolean sure, boolean stays, boolean closed) {
        return new Ground(look, file, at, sure, stays, closed, why, depth);
    }

    /** The ground of the script {@code named}. One a terminal was given by a bare name was found in the chat's folder. */
    @NonNull
    Ground script(@NonNull String named) {
        return new Ground(look, named, at == null ? "" : at, sure, at == null || stays, closed, why, depth + 1);
    }

    /** The ground of a command a program runs: it stands in no other file. */
    @NonNull
    Ground run() {
        return new Ground(look, file, at, sure, stays, closed, why, depth + 1);
    }

    /** The same for paths that come from elsewhere, as those {@code xargs} hands on. */
    @NonNull
    Ground fed() {
        return new Ground(look, file, null, false, false, false, why, depth);
    }

    /** The same for a program told to work in {@code folder}. */
    @NonNull
    Ground in(@NonNull String folder) {
        return at(hole(folder) < 0 ? whole(folder) : null, sure, own(folder + "/."), closed);
    }

    /** The same with nobody reading the lines. */
    @NonNull
    Ground quiet() {
        return new Ground(look, file, at, sure, stays, closed, null, depth);
    }

    /** {@code line} of this script makes the command ask. What the model typed itself is on the card already. */
    void shows(@NonNull String line) {
        if (why == null || file == null) return;
        String said = "# in " + file.substring(file.lastIndexOf('/') + 1) + ":\n" + ToolOutput.line(line, LINE_SHOWN);
        if (!why.contains(said)) why.add(said);
    }

    boolean tooDeep() {
        return depth >= SCRIPTS_DEEP;
    }

    @NonNull
    String whole(@NonNull String path) {
        return path.startsWith("/") || path.startsWith("~") || at == null || at.isEmpty() ? path : at + "/" + path;
    }

    boolean own(@NonNull String path) {
        if (path.isEmpty() || path.equals(".") || path.equals("..") || path.startsWith("../") || path.contains("/../")
            || path.endsWith("/..")) return false;
        int hole = hole(path);
        int folder = hole < 0 ? -1 : path.lastIndexOf('/', hole);
        if (path.startsWith("/") || path.startsWith("~")) return look.own(hole < 0 ? path : path.substring(0, Math.max(0, folder)));
        return hole < 0 || folder > 0 || path.charAt(hole) == '*' ? stays : closed;
    }

    /** What writing to {@code path} does, adding to it as well: a file of the user's is then not as it was. */
    @NonNull
    Risk writes(@NonNull String path) {
        if (path.equals("/dev/null") || path.equals("/dev/stderr") || path.equals("/dev/stdout")) return Risk.READ;
        if (own(path)) return Risk.CHANGE;
        boolean known = hole(path) < 0 && (path.startsWith("/") || path.startsWith("~/") || at != null && sure);
        return known && !look.exists(whole(path)) ? Risk.CHANGE : Risk.OVERWRITE;
    }

    /** What deleting or moving {@code path} does. */
    @NonNull
    Risk loses(@NonNull String path) {
        return own(path) ? Risk.CHANGE : Risk.DESTRUCTIVE;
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
        String inside = folder.equals(".") ? "x" : folder + (folder.endsWith("/") ? "x" : "/x");
        if (own(inside)) return Risk.CHANGE;
        boolean known = hole(folder) < 0 && (folder.startsWith("/") || folder.startsWith("~") || at != null && sure);
        return known && !look.exists(whole(folder)) ? Risk.CHANGE : Risk.OVERWRITE;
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

            @Override public boolean own(@NonNull String path) {
                return !path.isEmpty() && context.inWorkDir(context.resolve(path));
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
