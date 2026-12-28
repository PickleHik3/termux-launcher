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
final class AssistantBash implements BashTool.Starter {
    private static final String SETSID = "/system/bin/setsid";

    private final Context appContext;

    AssistantBash(@NonNull Context context) {
        appContext = context.getApplicationContext();
    }

    /** The shell commands are written for: bash where it is installed, else what stands in for sh. */
    @NonNull
    static String shell() {
        File bash = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "bash");
        if (bash.canExecute()) return bash.getPath();
        File sh = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "sh");
        return sh.canExecute() ? sh.getPath() : "/system/bin/sh";
    }

    @NonNull
    @Override
    public Process start(@NonNull String command, @NonNull File directory) throws IOException {
        List<String> argv = new ArrayList<>();
        if (new File(SETSID).canExecute()) argv.add(SETSID);
        argv.add(shell());
        argv.add("-c");
        argv.add(command);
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
