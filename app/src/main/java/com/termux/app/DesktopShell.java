package com.termux.app;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.terminal.TerminalSession;

/** One desktop pane as Shell watch reads it. */
final class DesktopShell implements com.termux.app.terminal.shellwatch.ShellWatch.Shell {
    @NonNull private final TerminalSession mShell;

    DesktopShell(@NonNull TerminalSession shell) {
        mShell = shell;
    }

    @Override public int pid() { return mShell.getPid(); }
    @Override public long lastInputMs() { return mShell.getLastWriteUptimeMs(); }
    @Nullable @Override public String title() { return mShell.getTitle(); }
    @Override public boolean fullScreen() { return isFullScreenApplication(mShell); }

    @Override public boolean progressError() {
        com.termux.terminal.TerminalEmulator emulator = mShell.getEmulator();
        return emulator != null && emulator.getProgressState()
            == com.termux.terminal.TerminalEmulator.PROGRESS_STATE_ERROR;
    }

    @Nullable @Override public String screen() {
        com.termux.terminal.TerminalEmulator emulator = mShell.getEmulator();
        return emulator == null ? null : emulator.getContent().text(0, 0, emulator.mColumns,
            emulator.mRows - 1, true, false);
    }

    @Nullable @Override public String screenTail() { return agentScreenTail(mShell); }

    /** The bottom rows of a pane, which is all a screen rule ever looks at. */
    @Nullable
    private static String agentScreenTail(@NonNull TerminalSession shell) {
        com.termux.terminal.TerminalEmulator emulator = shell.getEmulator();
        if (emulator == null) return null;
        int top = Math.max(0, emulator.mRows - com.termux.app.terminal.AgentScreenRules.TAIL_ROWS);
        return emulator.getContent().text(0, top, emulator.mColumns,
            emulator.mRows - 1, true, false);
    }

    /** Whether {@code shell} has a full-screen application on the alternate screen buffer. */
    private static boolean isFullScreenApplication(@NonNull TerminalSession shell) {
        com.termux.terminal.TerminalEmulator emulator = shell.getEmulator();
        return emulator != null && emulator.isAlternateBufferActive();
    }
}
