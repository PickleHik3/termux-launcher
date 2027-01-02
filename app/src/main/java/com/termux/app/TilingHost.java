package com.termux.app;

import android.graphics.Rect;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.page.PaneKind;
import com.termux.terminal.TerminalSession;

/** What the tiling desktop reads and does through the activity. */
final class TilingHost implements com.termux.app.tiling.desktop.TilingDesktop.Host {
    @NonNull private final TermuxActivity mActivity;

    TilingHost(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @Override @Nullable public com.termux.app.terminal.TerminalPaneController panes() {
        return mActivity.mPaneController;
    }

    @Override public boolean shellsReady() {
        return mActivity.trmxShellsReady();
    }

    @Override @Nullable public TerminalSession liveShell(@NonNull String handle) {
        return mActivity.mTermuxService == null ? null : mActivity.mTermuxService.getTerminalSessionForHandle(handle);
    }

    @Override @Nullable public TerminalSession createShell(@Nullable String cwd, boolean welcome) {
        return mActivity.createShellForCwd(cwd != null && new java.io.File(cwd).isDirectory() ? cwd : null, null,
            false, welcome && !mActivity.isReducedMotionEnabled());
    }

    @Override @Nullable public TerminalSession createCommandShell(@NonNull java.util.List<String> command,
                                                                   @Nullable String cwd, @Nullable String title,
                                                                   boolean stayBehind) {
        return mActivity.createCommandShell(command,
            cwd != null && new java.io.File(cwd).isDirectory() ? cwd : null, title, stayBehind);
    }

    @Override @NonNull public com.termux.app.tiling.desktop.TilingDesktop.ShellPrograms shellPrograms() {
        return mActivity.mTrmxShellPrograms;
    }

    @Override public void killShell(@NonNull TerminalSession shell) {
        if (mActivity.mTermuxService != null) mActivity.mTermuxService.killTermuxSession(shell);
    }

    @Override public void confirmClose(@NonNull TerminalSession shell, @Nullable Rect over,
                                       @NonNull Runnable close) {
        mActivity.confirmCloseShell(shell, over, close);
    }

    @Override public boolean reducedMotion() {
        return mActivity.isReducedMotionEnabled();
    }

    @Override @Nullable public com.termux.app.tiling.desktop.TilingPaneContent content(
            @NonNull PaneKind kind) {
        return mActivity.tilingContent(kind);
    }

    @Override @NonNull public com.termux.app.tiling.desktop.HomeRow homeRow() { return mActivity.mHomeRow; }

    // Saved Workspaces' Linux apps (#431): launched again by the process's relauncher.
    @Override @Nullable public com.termux.app.tiling.desktop.TilingDesktop.SavedLinuxApps savedLinuxApps() {
        if (!com.termux.app.wayland.WaylandSupport.available()) return null;
        if (mActivity.mSavedLinuxApps == null) mActivity.mSavedLinuxApps = new SavedLinuxAppsHost(mActivity);
        return mActivity.mSavedLinuxApps;
    }
}
