package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.model.LauncherAppEntry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The bar's app search from the terminal (the launcher's input character, {@code %}, then the
 * words to look for): what was typed, the ranked apps for it, and which one Enter opens. Pure;
 * the controller feeds it the typed text and the ranking, and the bar draws {@link #results}.
 */
public final class PrefixSearchModel {

    /** The longest word the search takes, as v1's did. */
    public static final int MAX_QUERY_CHARS = 10;

    /** What a new query did to the bar. */
    public enum Change { NONE, ENTER, UPDATE, EXIT }

    @NonNull private String mQuery = "";
    @NonNull private List<LauncherAppEntry> mResults = Collections.emptyList();
    private int mFocus = -1;

    /**
     * The search word for the text typed after the prefix: empty for no search (a blank, a space,
     * a path or option character, or more than {@link #MAX_QUERY_CHARS}), as v1 read it.
     */
    @NonNull
    public static String normalize(@Nullable String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_QUERY_CHARS) return "";
        for (int i = 0; i < trimmed.length(); i++) {
            switch (trimmed.charAt(i)) {
                case ' ': case '/': case '.': case '-': case '_': case ':':
                    return "";
                default:
                    break;
            }
        }
        return trimmed;
    }

    /** Whether a search is on: a word is typed (its results may still be on their way). */
    public boolean active() {
        return !mQuery.isEmpty();
    }

    /** Whether the bar shows results: a search is on and found apps. */
    public boolean visible() {
        return active() && !mResults.isEmpty();
    }

    @NonNull
    public String query() {
        return mQuery;
    }

    @NonNull
    public List<LauncherAppEntry> results() {
        return mResults;
    }

    /** The app Enter opens, or -1 when there is none. */
    public int focus() {
        return mFocus;
    }

    @Nullable
    public LauncherAppEntry focused() {
        return mFocus >= 0 && mFocus < mResults.size() ? mResults.get(mFocus) : null;
    }

    /**
     * The word typed so far ({@link #normalize}d; empty for none). A new word drops the old
     * results at once, so the bar never offers apps for text no longer there.
     */
    @NonNull
    public Change setQuery(@NonNull String query) {
        if (query.equals(mQuery)) return Change.NONE;
        boolean was = active();
        mQuery = query;
        mResults = Collections.emptyList();
        mFocus = -1;
        if (query.isEmpty()) return was ? Change.EXIT : Change.NONE;
        return was ? Change.UPDATE : Change.ENTER;
    }

    /**
     * The ranked apps for {@code query}, at most {@code limit}. Refused (false) when the word has
     * moved on since it was asked: a late answer never shows. The first app is focused.
     */
    public boolean setResults(@NonNull String query, @NonNull List<LauncherAppEntry> ranked, int limit) {
        if (!active() || !mQuery.equals(query)) return false;
        mResults = new ArrayList<>(ranked.subList(0, Math.max(0, Math.min(limit, ranked.size()))));
        mFocus = mResults.isEmpty() ? -1 : 0;
        return true;
    }

    /** Keeps only the first {@code limit} results (and the focus within them); true when any went. */
    public boolean clampResults(int limit) {
        if (limit < 0 || mResults.size() <= limit) return false;
        mResults = new ArrayList<>(mResults.subList(0, limit));
        if (mFocus >= limit) mFocus = limit - 1;
        return true;
    }

    /** Moves the focus {@code delta} apps, round the ends; false when there is no app to focus. */
    public boolean moveFocus(int delta) {
        int count = mResults.size();
        if (count == 0) return false;
        mFocus = Math.floorMod(Math.max(0, mFocus) + delta, count);
        return true;
    }

    /** Focuses app {@code index}; false when there is none. */
    public boolean setFocus(int index) {
        if (index < 0 || index >= mResults.size()) return false;
        mFocus = index;
        return true;
    }

    /** The search is over: nothing typed counts, nothing shows. */
    public void exit() {
        mQuery = "";
        mResults = Collections.emptyList();
        mFocus = -1;
    }
}
