package com.termux.app;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import androidx.test.core.app.ApplicationProvider;

import com.termux.shared.shell.command.ExecutionCommand;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.shell.command.environment.TermuxShellEnvironment;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** A program {@code tlstore} puts in {@code ~/.local/bin} runs by its name in a new terminal. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class UserProgramsOnPathTest {

    private static final String PREFIX_BIN = TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH;

    private final Context mContext = ApplicationProvider.getApplicationContext();

    @Test public void aShellFindsTheUsersProgramsBeforeTermuxs() {
        assertEquals(TermuxConstants.TERMUX_HOME_DIR_PATH + "/.local/bin:" + PREFIX_BIN, pathOf(shell(false)));
    }

    /** A program of the user's by the same name must not take the place of one the launcher runs. */
    @Test public void theLaunchersOwnJobsRunTermuxsPrograms() {
        ExecutionCommand job = shell(false);
        job.setShellCommandShellEnvironment = false;
        assertEquals(PREFIX_BIN, pathOf(job));
        assertEquals(PREFIX_BIN, new TermuxShellEnvironment().getEnvironment(mContext, false).get("PATH"));
    }

    /** Failsafe is the way out when something in the home folder breaks the shell. */
    @Test public void aFailsafeShellKeepsAndroidsPath() {
        assertEquals(System.getenv("PATH"), pathOf(shell(true)));
    }

    private String pathOf(ExecutionCommand command) {
        return new TermuxShellEnvironment().setupShellCommandEnvironment(mContext, command).get("PATH");
    }

    /** A command as TermuxService makes a terminal's. */
    private static ExecutionCommand shell(boolean failsafe) {
        ExecutionCommand command = new ExecutionCommand(1, "/bin/sh", null, null,
            TermuxConstants.TERMUX_HOME_DIR_PATH, ExecutionCommand.Runner.TERMINAL_SESSION.getName(), failsafe);
        command.setShellCommandShellEnvironment = true;
        return command;
    }
}
