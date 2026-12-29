package com.termux.app.assistant;

import android.content.Context;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;

import androidx.annotation.NonNull;

import com.termux.app.assistant.agent.tools.BashTool;
import com.termux.shared.shell.ShellUtils;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.shell.command.environment.TermuxShellEnvironment;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Starts an agent's command as a program on the phone: Termux's bash with the environment a
 * terminal's shell gets, as the leader of a group of its own, so that ending it ends what it started.
 */
public final class AssistantBash implements BashTool.Starter {
    private static final String SETSID = "/system/bin/setsid";

    /**
     * Runs before the command, and then it: the programs people know in colour print in colour, but only
     * what goes straight to where the command's own output goes. In a pipe, a file or $(…) they print as
     * ever, so no script reads a colour. The model never sees one either ({@code PrintedText}).
     * ls alone needs a TERM with colours: under a dumb one it leaves them out whatever it is told.
     */
    static final String COLOURS =
        "__coloured() { [ -p /proc/self/fd/1 ] && [ /proc/self/fd/1 -ef /proc/$$/fd/1 ]; }; "
            + "ls() { if __coloured; then TERM=xterm command ls --color=always \"$@\"; else command ls \"$@\"; fi; }; "
            + "grep() { if __coloured; then command grep --color=always \"$@\"; else command grep \"$@\"; fi; }; "
            + "rg() { if __coloured; then command rg --color=always \"$@\"; else command rg \"$@\"; fi; }; "
            + "diff() { if __coloured; then command diff --color=always \"$@\"; else command diff \"$@\"; fi; }; "
            // Only what shows something: a hook of the others would read the colours.
            + "git() { case $1 in status|diff|log|show|branch) if __coloured; then command git -c color.ui=always \"$@\"; "
            + "return; fi;; esac; command git \"$@\"; }; "
            + "__command=$1; shift; eval \"$__command\"";

    private final Context appContext;

    public AssistantBash(@NonNull Context context) {
        appContext = context.getApplicationContext();
    }

    /** The shell commands are written for: bash where it is installed, else what stands in for sh. */
    @NonNull
    public static String shell() {
        File bash = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "bash");
        if (bash.canExecute()) return bash.getPath();
        File sh = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "sh");
        return sh.canExecute() ? sh.getPath() : "/system/bin/sh";
    }

    /**
     * A command that has bash tell what it runs, or sends its whole output elsewhere: the first would tell
     * of these functions too, and the second would take their colours along.
     */
    private static final java.util.regex.Pattern BARE =
        java.util.regex.Pattern.compile("\\bset\\s[^;&|\\n]*-\\w*x|\\bxtrace\\b|\\bexec\\s+\\d*&?>");

    @NonNull
    static List<String> argv(@NonNull String shell, @NonNull String command) {
        return shell.endsWith("/bash") && !BARE.matcher(command).find() ? java.util.Arrays.asList(shell, "-c", COLOURS, "bash", command)
            : java.util.Arrays.asList(shell, "-c", command);
    }

    @NonNull
    @Override
    public Process start(@NonNull String command, @NonNull File directory) throws IOException {
        List<String> argv = new ArrayList<>();
        if (new File(SETSID).canExecute()) argv.add(SETSID);
        argv.addAll(argv(shell(), command));
        ProcessBuilder builder = new ProcessBuilder(argv).directory(directory).redirectErrorStream(true);
        Map<String, String> environment = builder.environment();
        environment.clear();
        environment.putAll(new TermuxShellEnvironment().getEnvironment(appContext, false));
        environment.put("PWD", directory.getPath());
        // No terminal: programs that ask for one print plainly.
        environment.put("TERM", "dumb");
        return builder.start();
    }

    @Override
    public void end(@NonNull Process process) {
        int pid = ShellUtils.getPid(process);
        if (pid <= 1 || !new File(SETSID).canExecute()) {
            BashTool.Starter.super.end(process);
            return;
        }
        try {
            // The whole group: the shell, and what it started and left behind.
            Os.kill(-pid, OsConstants.SIGTERM);
            if (!process.waitFor(2, TimeUnit.SECONDS)) Os.kill(-pid, OsConstants.SIGKILL);
        } catch (ErrnoException e) {
            process.destroyForcibly();
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
        }
    }
}
