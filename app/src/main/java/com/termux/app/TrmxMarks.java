package com.termux.app;

import androidx.annotation.NonNull;

import com.termux.app.page.WindowStateMark;
import com.termux.terminal.TerminalSession;

/** Where Trmx's windows read their state marks: their panes, and the Linux windows host. */
final class TrmxMarks implements com.termux.app.tiling.desktop.TilingDesktop.MarkSource {
    @NonNull private final TermuxActivity mActivity;

    TrmxMarks(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @NonNull @Override
    public WindowStateMark shellMark(@NonNull TerminalSession shell) {
        return mActivity.mPaneController == null ? WindowStateMark.NONE
            : mActivity.mPaneController.paneMark(shell);
    }

    @NonNull @Override public WindowStateMark linuxMark(long linuxId) {
        return mActivity.mLinuxWindows != null && mActivity.mLinuxWindows.asksForUser(linuxId)
            ? WindowStateMark.ATTENTION : WindowStateMark.NONE;
    }

    @Override public void marksMayHaveChanged() {
        mActivity.scheduleTrmxMarks();
    }
}
