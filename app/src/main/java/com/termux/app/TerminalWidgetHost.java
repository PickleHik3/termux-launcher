package com.termux.app;

import android.os.Bundle;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.terminal.TerminalSession;

/** What the Terminal widgets' coordinator reads and does through the activity. */
final class TerminalWidgetHost
        implements com.termux.app.launcher.widget.builtin.TerminalWidgetCoordinator.Host {
    @NonNull private final TermuxActivity mActivity;

    TerminalWidgetHost(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @Override @Nullable public com.termux.app.terminal.TerminalPaneController panes() {
        return mActivity.mPaneController;
    }

    @Override public boolean shellsReady() {
        // Before the start is settled an empty service is still deciding what to rebuild, and
        // a widget's shell would make it look busy.
        return mActivity.mTermuxService != null
            && (mActivity.mArrangementAutosaveArmed || !mActivity.mTermuxService.isTermuxSessionsEmpty());
    }

    @Override @Nullable public TerminalSession liveShell(@NonNull String handle) {
        return mActivity.mTermuxService == null ? null : mActivity.mTermuxService.getTerminalSessionForHandle(handle);
    }

    @Override @Nullable public TerminalSession createShell(@Nullable String cwd) {
        return mActivity.createShellForCwd(cwd, null);
    }

    @Override public void killShell(@NonNull TerminalSession shell) {
        if (mActivity.mTermuxService != null) mActivity.mTermuxService.killTermuxSession(shell);
    }

    @Override public boolean claimedElsewhere(@NonNull TerminalSession shell) {
        return mActivity.mTilingDesktop != null && mActivity.mTilingDesktop.claimsShell(shell);
    }

    @Override @Nullable public Bundle widgetConfig(int widgetId) {
        return com.termux.app.launcher.widget.builtin.TerminalWidgetRecords.config(mActivity.mWidgetHostController, widgetId);
    }

    @Override public void writeWidgetConfig(int widgetId, @NonNull Bundle config) {
        if (mActivity.mWidgetHostController != null)
            mActivity.mWidgetHostController.updateBuiltinConfig(widgetId, config);
    }

    @Override @NonNull public java.util.Map<Integer, Bundle> terminalWidgets() {
        return com.termux.app.launcher.widget.builtin.TerminalWidgetRecords.all(mActivity.mWidgetHostController);
    }

    @Override public void ensureFloatRoom() {
        mActivity.attachHomeFloatLayer();
    }

    @Override @Nullable public Boolean isShellIdle(@NonNull TerminalSession shell) {
        int pid = shell.getPid();
        return pid < 1 ? null : com.termux.app.terminal.ShellForeground.isIdle(pid);
    }
}
