package com.termux.app.launcher.home;

import androidx.annotation.NonNull;

import java.util.List;

/**
 * Which of Home's pages its grid shows: the page itself, by its id, so it stays in front as pages beside it come, go
 * and move. Where it stands ({@link #index}) is read from the pages each time and kept nowhere.
 *
 * <p>The one place that remembers it. Whoever turns Home turns this, and the wall hears it from here. A page that goes
 * while it is in front leaves the nearest page on its left that stays, else the first. Main thread only.
 */
public final class HomePageInFront {

    /** No page of Home. */
    public static final int NONE = -1;

    /** Home's pages in their order. */
    public interface Pages {
        int count();

        /** The page at {@code index}, or {@link #NONE}. */
        int idAt(int index);

        /** Where page {@code id} stands, or -1. */
        int indexOf(int id);
    }

    /** Told each time another page comes in front, before it is drawn. */
    public interface Listener {
        void homePageInFront(int id);
    }

    @NonNull private final Pages mPages;
    @NonNull private final Listener mListener;
    private int mId;

    /** The first page is in front. */
    public HomePageInFront(@NonNull Pages pages, @NonNull Listener listener) {
        mPages = pages;
        mListener = listener;
        mId = pages.idAt(0);
    }

    public int id() {
        return mId;
    }

    /** Where it stands among Home's pages, from 0. */
    public int index() {
        return Math.max(0, mPages.indexOf(mId));
    }

    public boolean is(int id) {
        return mId == id;
    }

    /** The page at {@code index} comes in front, the first or last one for an index past the ends. Whether it is another page. */
    public boolean turnTo(int index) {
        return turnToPage(mPages.idAt(Math.max(0, Math.min(mPages.count() - 1, index))));
    }

    /** Page {@code id} comes in front; nothing when Home has no such page. Whether it is another page. */
    public boolean turnToPage(int id) {
        if (id == mId || mPages.indexOf(id) < 0) return false;
        mId = id;
        mListener.homePageInFront(id);
        return true;
    }

    /** Home's pages are other ones, or stand in another order, than {@code before}. */
    public void pagesChanged(@NonNull List<Integer> before) {
        if (mPages.indexOf(mId) >= 0) return;
        for (int at = before.indexOf(mId) - 1; at >= 0; at--) if (turnToPage(before.get(at))) return;
        turnTo(0);
    }
}
