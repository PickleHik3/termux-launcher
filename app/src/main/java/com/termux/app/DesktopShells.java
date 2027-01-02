package com.termux.app;

import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.terminal.TerminalSession;

/** The desktop's shells for Shell watch: every window's, held on screen or parked. */
final class DesktopShells implements com.termux.app.terminal.shellwatch.ShellWatch.Source {
    @NonNull private final TermuxActivity mActivity;

    DesktopShells(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @NonNull @Override
    public java.util.List<com.termux.app.terminal.shellwatch.ShellWatch.Shell> shells() {
        java.util.List<com.termux.app.terminal.shellwatch.ShellWatch.Shell> shells =
            new java.util.ArrayList<>();
        if (mActivity.mTilingDesktop == null) return shells;
        for (TerminalSession shell : mActivity.mTilingDesktop.liveShells()) shells.add(new DesktopShell(shell));
        return shells;
    }

    @Override public int onScreenPid() {
        TerminalSession seen = mActivity.seenTrmxShell();
        if (seen == null) seen = typedHomeFloat();
        return seen == null ? 0 : seen.getPid();
    }

    /**
     * A desktop window floating on Home that has the keyboard and shows: the shell the user
     * types in there is on screen too, though no Workspace is in front.
     */
    @Nullable
    private TerminalSession typedHomeFloat() {
        if (mActivity.mTilingDesktop == null || !mActivity.mIsVisible || mActivity.mPaneController == null) return null;
        TerminalSession active = mActivity.mPaneController.getActiveSession();
        if (!mActivity.mTilingDesktop.claimsShell(active)) return null;
        View view = mActivity.mPaneController.getViewForSession(active);
        return view != null && view.isShown() ? active : null;
    }
}
