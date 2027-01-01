package com.termux.app.page;

import androidx.annotation.NonNull;

/**
 * The page the wall last came to rest on, and which of Home's pages: the chrome is arranged and dressed for it and the
 * keyboard on screen is its own. A slide changes nothing here before it has ended, so what is being left can still be
 * asked for as the new page arrives. The wall rests behind a Workspace too; what the user sees is {@link InFront}'s to say.
 *
 * <p>The one place that remembers it. Main thread only.
 */
public final class RestingPage {

    /** No Home page: the wall rests elsewhere, or Home's page has not been asked for yet. */
    public static final int NO_HOME_PAGE = -1;

    @NonNull private PageKind mKind = PageKind.TERMINAL;
    private int mHomePage = NO_HOME_PAGE;
    private boolean mRested;

    /** The page the wall will open on, so the first frame already wears its chrome. Before the first rest. */
    public void opensOn(@NonNull PageKind kind) {
        if (!mRested) mKind = kind;
    }

    @NonNull
    public PageKind kind() {
        return mKind;
    }

    public boolean is(@NonNull PageKind kind) {
        return mKind == kind;
    }

    /** Whether the wall has come to rest at all; until then {@link #kind} is where it will open. */
    public boolean rested() {
        return mRested;
    }

    /** The wall is at rest on {@code kind}, on Home with page {@code homePage} in front. Whether the kind is another one. */
    public boolean rest(@NonNull PageKind kind, int homePage) {
        mRested = true;
        mHomePage = kind == PageKind.HOME ? homePage : NO_HOME_PAGE;
        boolean moved = kind != mKind;
        mKind = kind;
        return moved;
    }

    /** The id of the Home page whose keyboard is on screen, or {@link #NO_HOME_PAGE}. */
    public int homePage() {
        return mHomePage;
    }

    /** Home's pager came to rest on page {@code homePage}; nothing while the wall rests elsewhere. */
    public void turnTo(int homePage) {
        if (mKind == PageKind.HOME) mHomePage = homePage;
    }
}
