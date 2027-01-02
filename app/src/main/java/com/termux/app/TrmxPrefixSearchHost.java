package com.termux.app;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.view.TerminalView;

import java.util.ArrayList;
import java.util.List;

/** What the Trmx bar's app search asks of the focused terminal, the catalogue and the bar. */
final class TrmxPrefixSearchHost implements com.termux.app.controlbar.TrmxPrefixSearch.Host {
    @NonNull private final TermuxActivity mActivity;

    TrmxPrefixSearchHost(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @Nullable
    private TerminalView view() {
        TerminalView view = mActivity.getTerminalView();
        if (view != null) view.setSplitChar(mActivity.searchPrefixChar());
        return view;
    }

    @Override public boolean barCanShowResults() {
        return mActivity.mControlBar != null && mActivity.mControlBar.canShowSearchResults();
    }

    @Override public char prefixChar() {
        return mActivity.searchPrefixChar();
    }

    @Nullable @Override public String typedAfterPrefix(@Nullable Character pending) {
        TerminalView view = view();
        if (view == null) return null;
        return pending == null ? view.getCurrentInput() : view.getCurrentInput(pending);
    }

    @Override public boolean prefixOnLine() {
        TerminalView view = view();
        return view != null && view.isCurrentInputAppSearchMode();
    }

    @Override public boolean alternateBuffer() {
        TerminalView view = mActivity.getTerminalView();
        return view != null && view.isAlternateBufferActive();
    }

    @Override public void clearTypedLine() {
        TerminalView view = view();
        if (view != null) view.clearInputLine();
    }

    @NonNull @Override public List<com.termux.app.launcher.model.LauncherAppEntry> catalogue() {
        return com.termux.app.launcher.data.LauncherAppDataProvider.getInstance(mActivity)
            .getAllApps();
    }

    @NonNull @Override public List<com.termux.app.launcher.model.LauncherAppEntry> rank(
            @NonNull List<com.termux.app.launcher.model.LauncherAppEntry> catalogue,
            @NonNull String query) {
        // The tolerance app search has always had, so the matches are the ones users know.
        return com.termux.app.launcher.data.LauncherRankingEngine.filterAndRank(catalogue, query, 70);
    }

    @Override public void runOffMain(@NonNull Runnable task) {
        if (mActivity.mTrmxSearchExecutor == null) {
            java.util.concurrent.ThreadPoolExecutor pool = new java.util.concurrent.ThreadPoolExecutor(
                0, 1, 20, java.util.concurrent.TimeUnit.SECONDS,
                new java.util.concurrent.LinkedBlockingQueue<>());
            mActivity.mTrmxSearchExecutor = pool;
        }
        mActivity.mTrmxSearchExecutor.execute(task);
    }

    @Override public void runOnMain(@NonNull Runnable task) {
        mActivity.mTrmxSearchMain.post(task);
    }

    @Override public boolean launch(@NonNull com.termux.app.launcher.model.LauncherAppEntry entry) {
        return mActivity.openOnDesktopLaunched(entry);
    }

    @Override public int capacity() {
        return mActivity.mControlBar == null ? 0 : mActivity.mControlBar.searchCapacity();
    }

    @Override public int showResults(@NonNull List<com.termux.app.launcher.model.LauncherAppEntry> results,
                                     int focus) {
        if (mActivity.mControlBar == null) return 0;
        com.termux.app.launcher.data.LauncherAppDataProvider provider =
            com.termux.app.launcher.data.LauncherAppDataProvider.getInstance(mActivity);
        List<com.termux.app.controlbar.ControlBarView.PinnedApp> apps = new ArrayList<>();
        for (com.termux.app.launcher.model.LauncherAppEntry entry : results) {
            apps.add(new com.termux.app.controlbar.ControlBarView.PinnedApp(
                provider.icons().artwork(entry), entry.label != null ? entry.label : "",
                entry.appRef.packageName, entry));
        }
        return mActivity.mControlBar.showSearchResults(apps, focus);
    }
}
