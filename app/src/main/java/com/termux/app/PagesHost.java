package com.termux.app;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.models.LauncherToolRegistry;

/** What adding a page in edit mode, and its Undo, reads and changes: Home's pages through the wall, Workspaces through the desktop. */
final class PagesHost implements com.termux.app.overview.PageAdds.Host {
    @NonNull private final TermuxActivity mActivity;

    PagesHost(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @Override public boolean homePagesShown() { return mActivity.useAs().showsHomePage(); }
    @Override public int homePageContents(int page) { return mActivity.homePageContents(homePageId(page)); }
    @Override public int addWorkspace() {
        com.termux.app.tiling.desktop.TilingDesktop desktop = mActivity.mTilingDesktop;
        if (desktop == null) return 0;
        com.termux.app.tiling.TilingStack was = desktop.snapshot();
        int before = was.workspaceCount();
        com.termux.app.tiling.Place stay = was.current();
        desktop.run(com.termux.app.tiling.TilingInput.Command.NEW_PANE);
        if (desktop.isWorkspaceInFront()) {
            // A new terminal on a Workspace joins it; the Workspace is made by sending it on.
            desktop.onTool(LauncherToolRegistry.TOOL_PANE_SEND_PREFIX + desktop.workspaceCount());
        }
        // The user stays where they were: the button beside the miniature steps to the new one.
        if (!stay.equals(desktop.snapshot().current())) desktop.goTo(stay);
        return desktop.snapshot().workspaceCount() > before ? before : 0;
    }
    @Override public int homePageCount() { return mActivity.wallPages().homePageIdsForRepository().size(); }
    @Override public int homePageId(int index) { return mActivity.homePageId(index); }
    @Override public int homePageIndex(int id) { return mActivity.wallPages().homePageIdsForRepository().indexOf(id); }
    @Override public int workspaceCount() {
        // The empty Workspace waiting at the end is no destination for a move.
        return mActivity.mTilingDesktop == null ? 0 : mActivity.mTilingDesktop.snapshot().movableWorkspaceCount();
    }
    @Override public long workspaceKey(int number) {
        com.termux.app.tiling.TilingWorkspace workspace = mActivity.mTilingDesktop == null ? null
            : mActivity.mTilingDesktop.snapshot().workspace(number);
        return workspace == null || workspace.isEmpty() ? 0 : workspace.uid();
    }
    @Override public int workspaceNumber(long key) {
        return mActivity.mTilingDesktop == null || key == 0 ? 0 : mActivity.mTilingDesktop.snapshot().numberOfUid(key);
    }
    @Override public boolean moveWorkspace(int from, int to) {
        return mActivity.mTilingDesktop != null && mActivity.mTilingDesktop.moveWorkspace(from, to);
    }
    @Override public int addHomePage(int at) {
        int count = mActivity.wallPages().homePageIdsForRepository().size();
        int id = mActivity.addHomePageWithLook();
        if (id < 0) return -1;
        int index = mActivity.wallPages().homePageIdsForRepository().indexOf(id);
        if (index >= 0 && at >= 0 && at < index) {
            int to = at;
            mActivity.editWallPages(pages -> pages.moveHomePage(index, to));
            return at;
        }
        return index >= 0 ? index : count;
    }
    @Override public boolean removeEmptyHomePage(int index) {
        int id = homePageId(index);
        if (id < 0 || mActivity.homePageContents(id) > 0) return false;
        return mActivity.mWidgetPaneController != null && mActivity.mWidgetPaneController.removePage(id);
    }
    @Override public long newestPaneId() {
        return mActivity.mTilingDesktop == null ? 0 : mActivity.mTilingDesktop.snapshot().newestPaneId();
    }
    @Override public long freshPane(int number) {
        com.termux.app.tiling.TilingWorkspace workspace = mActivity.mTilingDesktop == null ? null
            : mActivity.mTilingDesktop.snapshot().workspace(number);
        return workspace == null || workspace.panes().size() != 1 ? 0 : workspace.panes().get(0).id();
    }
    @Override public boolean removeFreshWorkspace(int number, long windowId) {
        if (mActivity.mTilingDesktop == null) return false;
        com.termux.app.tiling.TilingWorkspace workspace = mActivity.mTilingDesktop.snapshot().workspace(number);
        if (workspace == null || workspace.panes().size() != 1) return false;
        long id = workspace.panes().get(0).id();
        // The fresh window is gone and another has come in: that one is the user's, not this step's.
        if (id != windowId) return true;
        mActivity.mTilingDesktop.closePaneAsked(id);
        // A shell running a program asks first: the step stands until the window is really gone.
        return mActivity.mTilingDesktop.snapshot().pane(id) == null;
    }
    @Nullable @Override public Object keepHomePage(int index) {
        int id = homePageId(index);
        if (id < 0 || mActivity.mPreferences == null) return null;
        com.termux.app.wall.WallPages.Page page = mActivity.wallPages().page(id);
        return new KeptHomePage(page == null ? null : page.name,
            com.termux.app.look.PageLook.overridesOf(
                new com.termux.app.look.PrefsLookStore(mActivity.mPreferences.getSharedPreferences()), id));
    }
    @Override public int putBackHomePage(@NonNull Object kept, int at) {
        if (!(kept instanceof KeptHomePage) || mActivity.mPreferences == null) return -1;
        KeptHomePage page = (KeptHomePage) kept;
        int index = addHomePage(at);
        int id = homePageId(index);
        if (id < 0) return -1;
        com.termux.app.look.PageLook.putOverrides(
            new com.termux.app.look.PrefsLookStore(mActivity.mPreferences.getSharedPreferences()), id, page.look);
        mActivity.mGround.refresh();
        if (page.name != null) mActivity.editWallPages(pages -> pages.rename(id, page.name));
        return id;
    }
}
