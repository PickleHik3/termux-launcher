package com.termux.app.wall;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.page.Page;
import com.termux.app.page.Pages;

/**
 * One page kind's slot on the wall while the wall holds a page of it: the page, its one view and
 * the id it is registered under in {@link Pages}. Building, registering and dropping live here
 * once, so the three are never out of step. The wall draws the view through {@link Stage}.
 */
final class WallPageSlot {

    /** Where the view stands: the wall adds it and gives its kind the view, or takes both back. */
    interface Stage {
        void show(@NonNull View view);

        void hide(@NonNull View view);
    }

    @Nullable private Page mPage;
    @Nullable private View mView;
    private int mId = PaneWallLayout.NO_PAGE;

    @Nullable
    View view() {
        return mView;
    }

    @Nullable
    Page page() {
        return mPage;
    }

    boolean isBuilt() {
        return mView != null;
    }

    /** Stands {@code page} on the stage as the slot's one page. */
    void build(@NonNull Page page, @NonNull Stage stage) {
        View view = page.view();
        mPage = page;
        mView = view;
        stage.show(view);
    }

    /** Registers the page under {@code id}, moving it when it stood under another. */
    void register(@Nullable Pages pages, int id) {
        if (pages == null || mPage == null || mId == id) return;
        if (mId != PaneWallLayout.NO_PAGE) pages.remove(mId);
        pages.put(id, mPage);
        mId = id;
    }

    /** Takes the page out of {@code pages}; the view stays. */
    void unregister(@Nullable Pages pages) {
        if (pages != null && mId != PaneWallLayout.NO_PAGE) pages.remove(mId);
        mId = PaneWallLayout.NO_PAGE;
    }

    /**
     * Takes the view off the stage and forgets the page, for a view built on a registry that has
     * gone: it is built again on the next one. Nothing is released.
     */
    void detach(@NonNull Stage stage) {
        View view = mView;
        mPage = null;
        mView = null;
        if (view != null) stage.hide(view);
    }

    /** The wall drops the page for good: the frame lets go, the page leaves the registry and the stage. */
    void drop(@Nullable Pages pages, @NonNull Stage stage) {
        View view = mView;
        if (view == null) return;
        mView = null;
        mPage = null;
        if (view instanceof DressedPage) ((DressedPage) view).release();
        unregister(pages);
        stage.hide(view);
    }
}
