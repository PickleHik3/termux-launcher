package com.termux.app.x11;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.TerminalActionDispatcher;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;

/**
 * Runs a {@code Terminal=true} Linux app (D5) in a new terminal window, right after the current
 * one, instead of on the display (ADR 0008): the same route {@code launcherctl window open}/
 * {@code pane focus}/{@code pane write} already drive through {@link TerminalActionDispatcher},
 * not a second one. Where windows are off (no split panes) it opens a pane instead. Never touches the
 * embedded X server or {@link X11LinuxAppRunner} — a container app's whole
 * {@code proot-distro login …} line runs inside the pane's shell exactly as
 * {@link LinuxAppCatalog.LinuxApp#command()} built it.
 *
 * <p>Every pane opened here is tagged with the app's id, and {@code pane.list} reports the tag
 * back, so a second tap can find the pane it opened last time rather than piling up a duplicate.
 * What it does with that pane depends on whether the app is confirmed still running in it
 * ({@link ForegroundState}, {@link #actionFor}):
 * <ul>
 *   <li><b>Confirmed still running</b> ({@code idle == false}) — focus it. Its input is never
 *       touched: typing into a pane that might be a live program (a TUI, an editor) rather than
 *       an idle shell is destructive, not merely wrong.
 *   <li><b>Confirmed idle</b> ({@code idle == true}) — the app already finished and this is now
 *       an ordinary shell sitting at a prompt; safe to re-run the command in it (write it in, as
 *       a user would type it, and focus).
 *   <li><b>Unknown</b> ({@code idle == null}) — never confirmed either way, so neither of the
 *       above is safe: open a fresh pane instead. A duplicate pane is untidy; a keystroke landing
 *       in whatever the existing one turns out to be running is not a trade worth making for
 *       tidiness.
 *   <li><b>No live pane at all</b> (never opened, or its shell has since exited) — open a fresh
 *       one; there is nothing to be unsure about.
 * </ul>
 *
 * <p><b>Why "confirmed" and not "assume running":</b> {@code pane.open}'s own wrapper (see
 * {@code TermuxActivity#createCommandShell}) runs the app then {@code exec}s into a login shell
 * that stays behind — same pid throughout, since {@code exec} replaces the process image in
 * place — so a pane's own liveness ({@code pane.list}'s {@code running}) cannot tell "the app is
 * still running" from "the app finished and this is now an idle shell".
 *
 * <p><b>Where the confirmed answer comes from:</b> {@link ProcfsForegroundState} reads
 * {@code /proc/<pid>/stat}'s {@code tpgid} directly — no privileged backend, and deliberately
 * <em>not</em> {@link com.termux.app.terminal.shellwatch.WindowForegroundResolver}, which reads the same
 * field but for a different reason needs one. That resolver's privileged read is for scanning
 * every numbered entry under {@code /proc} system-wide (summing a foreground group's CPU across
 * every other process's stat file too), which {@code hidepid} hides from an unprivileged app; a
 * pane's own shell is this app's own child, same uid, and {@code /proc/<pid>/stat} of the launcher's own
 * processes is already read unprivileged elsewhere in this codebase
 * ({@code ProcSessionTable}, used to sweep a killed pane's process group — see its class doc:
 * "under Android's hidepid mount only this uid's processes are listed, which is exactly the set a
 * pane can have started"). Verified by reading both classes rather than assumed.
 *
 * <p>{@code tpgid} identifies the pane's foreground process <em>group</em>, not a program by
 * name — for a container app that group's own leader is {@code proot-distro} (or an intermediate
 * {@code sh}), never the app inside it. This class never reads or matches a process name; it only
 * compares {@code tpgid} to the shell's own pid, so the wrapper-vs-real-command trap the window
 * chips hit once already does not apply here.
 */
public final class LinuxTerminalAppRunner {

    private static final String TAG_PREFIX = "linux-terminal-app:";

    private LinuxTerminalAppRunner() {}

    /**
     * Whether a pane's own foreground process group is idle (only the shell, nothing running in
     * it), when that is knowable at all. Null when unknown — the stat file could not be read or
     * parsed — never guessed.
     */
    public interface ForegroundState {
        @Nullable Boolean isIdle(int shellPid);
    }

    /**
     * The real, procfs-based {@link ForegroundState}: reads {@code /proc/<pid>/stat} directly,
     * unprivileged (see the class doc for why that is safe for this app's own pane shells).
     */
    public static final class ProcfsForegroundState implements ForegroundState {
        @Override @Nullable public Boolean isIdle(int shellPid) {
            return readIsIdle(new File("/proc/" + shellPid + "/stat"), shellPid);
        }
    }

    /** The tag a pane running {@code app} is opened with; stable across taps. */
    @NonNull
    static String tagFor(@NonNull LinuxAppCatalog.LinuxApp app) {
        return TAG_PREFIX + app.id;
    }

    /**
     * {@code /proc/<pid>/stat}'s {@code tpgid} (the 8th field; comm is skipped over since it can
     * itself contain spaces and parentheses), compared against {@code pid} itself: equal means
     * the shell is its own foreground — idle. Null when the file cannot be read or parsed (the
     * process has already gone, or the line is not in the expected shape) — same parsing style as
     * {@code ProcSessionTable.readPgrpAndSid}, which this mirrors.
     */
    @Nullable
    static Boolean readIsIdle(@NonNull File stat, int pid) {
        String line;
        try (BufferedReader reader = new BufferedReader(new FileReader(stat))) {
            line = reader.readLine();
        } catch (IOException | RuntimeException e) {
            return null;
        }
        if (line == null) return null;
        int close = line.lastIndexOf(')');
        if (close < 0) return null;
        String[] fields = line.substring(close + 1).trim().split(" ");
        if (fields.length < 6) return null;
        try {
            int tpgid = Integer.parseInt(fields[5]);
            return tpgid == pid || tpgid < 1;
        } catch (NumberFormatException e) {
            return null;
        }
    }

}
