package com.termux.app.terminal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.List;

/**
 * What restoring a saved pane does, as pure policy: where the shell opens, which program it starts
 * and the one line it prints when something saved is gone. A terminal pane keeps the program that
 * runs in it ({@code com.termux.app.tiling.PaneProgram}); restore always starts it. The activity
 * only creates the shell this answer describes.
 *
 * <p>Opening a saved Workspace and the desktop's rebuild after a restart both come through
 * {@link #plan}, so they follow the same rules. A pane that ran an agent in {@link AgentResume}
 * comes back resumed by the id it saved, or started fresh with one line saying so.
 */
public final class WorkspaceRestore {

    /**
     * A resume that fails inside this many seconds is a conversation that is gone (all three
     * agents exit 1 at once), so the pane starts the agent fresh; one that ran longer was a
     * session the user ended.
     */
    public static final int RESUME_FAILS_WITHIN_S = 10;

    private WorkspaceRestore() {}

    /** The user-facing lines, filled in by the activity from string resources. */
    public interface Notices {
        /** The program is not on the shell's PATH. */
        @NonNull String programMissing(@NonNull String program);

        /** An agent came back without its conversation: "Claude started a new conversation". */
        @NonNull String agentStartedFresh(@NonNull String agentName);

        /** The saved folder is gone; {@code program} is what was running there, or null. */
        @NonNull String folderMissing(@NonNull String folder, @Nullable String program);
    }

    /** Whether a saved folder still exists. */
    public interface FolderCheck {
        boolean exists(@NonNull String folder);
    }

    /** How one saved pane is brought back. */
    public static final class PanePlan {
        /** The folder the shell opens in: the saved one, or the default when it is gone. */
        @NonNull public final String cwd;
        /** What to start; empty for a plain shell. */
        @NonNull public final List<String> command;
        /** The one line printed first, or null. */
        @Nullable public final String note;
        /**
         * When {@link #command} is a resume that may find its conversation gone: what to start
         * instead. Empty otherwise.
         */
        @NonNull public final List<String> fallback;
        /** Printed before an agent starts fresh (no id, or the id was stale); null otherwise. */
        @Nullable public final String freshLine;

        PanePlan(@NonNull String cwd, @NonNull List<String> command, @Nullable String note) {
            this(cwd, command, note, Collections.<String>emptyList(), null);
        }

        PanePlan(@NonNull String cwd, @NonNull List<String> command, @Nullable String note,
                 @NonNull List<String> fallback, @Nullable String freshLine) {
            this.cwd = cwd;
            this.command = command;
            this.note = note;
            this.fallback = fallback;
            this.freshLine = freshLine;
        }
    }

    @NonNull
    public static PanePlan plan(@NonNull TerminalWorkspace.Pane pane, @NonNull FolderCheck folders,
                                @NonNull String defaultCwd, @NonNull Notices notices) {
        return plan(pane.cwd, pane.command, pane.agent, pane.agentSessionId, folders, defaultCwd, notices);
    }

    /**
     * The plan for a pane saved in folder {@code cwd} running {@code command} (empty for a plain
     * shell), with the conversation {@code agentSessionId} of {@code agent} when one was reported.
     */
    @NonNull
    public static PanePlan plan(@Nullable String cwd, @NonNull List<String> command, @Nullable String agent,
                                @Nullable String agentSessionId, @NonNull FolderCheck folders,
                                @NonNull String defaultCwd, @NonNull Notices notices) {
        if (cwd == null || cwd.isEmpty())
            return agentPlan(defaultCwd, command, agent, agentSessionId, notices);
        if (folders.exists(cwd)) return agentPlan(cwd, command, agent, agentSessionId, notices);
        // A program started in the wrong folder would not be the one that was saved.
        String program = command.isEmpty() ? null : command.get(0);
        return new PanePlan(defaultCwd, Collections.<String>emptyList(),
            notices.folderMissing(cwd, program));
    }

    /**
     * The plan for a pane whose folder is fine: an agent resumes by its id, and when that fails
     * starts fresh, without the conversation its saved command named.
     */
    @NonNull
    private static PanePlan agentPlan(@NonNull String cwd, @NonNull List<String> command,
                                      @Nullable String agent, @Nullable String agentSessionId,
                                      @NonNull Notices notices) {
        AgentResume.Row row = AgentResume.forCommand(command);
        if (row == null) return new PanePlan(cwd, command, null);
        String line = notices.agentStartedFresh(row.displayName);
        boolean resumable = row.agent.equals(agent) && AgentResume.isValidSessionId(agentSessionId);
        if (!resumable) {
            return new PanePlan(cwd, command, null, Collections.<String>emptyList(), line);
        }
        return new PanePlan(cwd, row.resume(agentSessionId), null, row.fresh(command), line);
    }

    /**
     * What the user's login shell ({@code userShell}) runs for {@code plan}, in its own quoting, or
     * null when the pane is a plain shell: it hands {@link #posixScript} to {@code sh}, the one
     * shell that gives a script's program the terminal ({@code set -m}) wherever it is run from.
     * zsh keeps job control off for {@code -c} whatever it is asked, and a program without the
     * terminal reads as an idle shell, so the next save would forget it.
     */
    @Nullable
    public static String script(@NonNull PanePlan plan, @NonNull String sh, @NonNull String userShell,
                                boolean fishStyle, @NonNull Notices notices) {
        if (plan.note == null && plan.command.isEmpty()) return null;
        return "exec " + shellQuote(sh, fishStyle) + " -c "
            + shellQuote(posixScript(plan, userShell, notices), fishStyle);
    }

    /**
     * {@code sh}'s script for {@code plan}: the program as a job of its own, then the user's login
     * shell in its place, so a program that quits leaves the pane usable.
     */
    @NonNull
    static String posixScript(@NonNull PanePlan plan, @NonNull String userShell, @NonNull Notices notices) {
        StringBuilder script = new StringBuilder("set -m; ");
        if (plan.note != null) {
            script.append(print(plan.note));
        } else {
            String program = plan.command.get(0);
            String run = commandLine(plan.command, false);
            if (!plan.fallback.isEmpty() && plan.freshLine != null) {
                run = resumeOrStartFresh(plan);
            } else if (plan.freshLine != null) {
                run = print(plan.freshLine) + "; " + run;
            }
            script.append("if command -v ").append(shellQuote(program, false))
                .append(" >/dev/null 2>&1; then ").append(run)
                .append("; else ").append(print(notices.programMissing(program))).append("; fi");
        }
        return script.append("; exec ").append(shellQuote(userShell, false)).append(" -l").toString();
    }

    /** Resume, and when that fails at once start the saved command fresh. */
    @NonNull
    private static String resumeOrStartFresh(@NonNull PanePlan plan) {
        String fresh = print(plan.freshLine) + "; " + commandLine(plan.fallback, false);
        return "t=$(date +%s); " + commandLine(plan.command, false) + " || { [ $(( $(date +%s) - t )) -lt "
            + RESUME_FAILS_WITHIN_S + " ] && { " + fresh + "; }; }";
    }

    @NonNull
    private static String print(@NonNull String line) {
        return "printf '%s\\n' " + shellQuote(line, false);
    }

    /**
     * Single-quote an argument so a shell reads it back as the one literal word it was.
     *
     * <p>The two families disagree inside single quotes. POSIX shells take every character
     * literally, so a quote has to end the string, be escaped outside it, and start a new one.
     * Fish instead honours {@code \'} and {@code \\} within the quotes, which means a backslash
     * must be doubled for fish and must not be for anyone else — and an argument ending in a
     * backslash would otherwise escape fish's own closing quote and swallow the rest of the line.
     */
    @NonNull
    public static String shellQuote(@NonNull String argument, boolean fishStyle) {
        if (fishStyle)
            return "'" + argument.replace("\\", "\\\\").replace("'", "\\'") + "'";
        return "'" + argument.replace("'", "'\\''") + "'";
    }

    /** {@code word} for a POSIX shell, quoted only where it has to be, for a line somebody reads. */
    @NonNull
    public static String quoted(@NonNull String word) {
        return word.matches("[A-Za-z0-9_@%+=:,./-]+") ? word : shellQuote(word, false);
    }

    /** Rebuild a shell command line from captured argv, quoting every word. */
    @NonNull
    public static String commandLine(@NonNull List<String> command, boolean fishStyle) {
        StringBuilder line = new StringBuilder();
        for (String argument : command) {
            if (line.length() > 0) line.append(' ');
            line.append(shellQuote(argument, fishStyle));
        }
        return line.toString();
    }
}
