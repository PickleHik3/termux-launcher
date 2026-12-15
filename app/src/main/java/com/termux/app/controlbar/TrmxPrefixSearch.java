package com.termux.app.controlbar;

import android.view.KeyEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.TerminalAppSearchKeyDecision;
import com.termux.app.launcher.model.LauncherAppEntry;

import java.util.ArrayList;
import java.util.List;

/**
 * Under Trmx, the launcher's input character and a word typed at a shell prompt ({@code %ch})
 * search the apps in the control bar: its app deck shows the matches while the word stands, Enter
 * or a tap opens one and takes the typed text off the line, Esc leaves it. The typed text is the
 * terminal's own line, read again once the shell has echoed it ({@link #onScreenChanged}), so a
 * lagging screen (the Fast engine's snapshot) never leaves the bar on an old word.
 */
public final class TrmxPrefixSearch {

    /** What the search needs from the terminal, the catalogue and the bar. */
    public interface Host {
        /** Whether the bar has an apps area to show matches in, now. */
        boolean barCanShowResults();

        /** The launcher's input character; a blank (or space) is off. */
        char prefixChar();

        /** The text typed after the prefix on the cursor's line; {@code pending} is a key not echoed yet. */
        @Nullable String typedAfterPrefix(@Nullable Character pending);

        /** Whether the cursor's line carries the prefix at a prompt, in the normal buffer. */
        boolean prefixOnLine();

        boolean alternateBuffer();

        /** Takes the typed prefix and word off the shell's line. */
        void clearTypedLine();

        @NonNull List<LauncherAppEntry> catalogue();

        /** The apps matching {@code query} in best-first order; runs off the main thread. */
        @NonNull List<LauncherAppEntry> rank(@NonNull List<LauncherAppEntry> catalogue, @NonNull String query);

        void runOffMain(@NonNull Runnable task);

        void runOnMain(@NonNull Runnable task);

        /** Opens {@code entry}; false when it did not start. */
        boolean launch(@NonNull LauncherAppEntry entry);

        /** How many matches the bar's deck holds at once. */
        int capacity();

        /**
         * The bar shows {@code results} with {@code focus} lit, or its own apps again when empty.
         * Returns how many matches it actually drew, the first ones; the search holds to that.
         */
        int showResults(@NonNull List<LauncherAppEntry> results, int focus);
    }

    private final Host mHost;
    private final PrefixSearchModel mModel = new PrefixSearchModel();
    /** The prefix was typed; the word may not be. */
    private boolean mPrefixTyped;
    /** The prefix has been on the cursor's line since it was typed: after that, its loss is real. */
    private boolean mSeenOnLine;
    private int mGeneration;
    private boolean mShown;

    public TrmxPrefixSearch(@NonNull Host host) {
        mHost = host;
    }

    @NonNull
    public PrefixSearchModel model() {
        return mModel;
    }

    /** Whether a typed key or character is this search's to hear. */
    public boolean listening(int codePoint) {
        if (!mHost.barCanShowResults()) return false;
        if (mPrefixTyped || mModel.active()) return true;
        char prefix = mHost.prefixChar();
        return prefix != ' ' && codePoint == prefix;
    }

    /** Whether a key (Backspace, Enter) is this search's to hear. */
    public boolean listeningKey() {
        return mPrefixTyped || mModel.active();
    }

    /** A character was typed; the terminal has not echoed it yet. */
    public void onChar(char c) {
        if (!mHost.barCanShowResults()) return;
        char prefix = mHost.prefixChar();
        if (prefix != ' ' && c == prefix) mPrefixTyped = true;
        if (!mPrefixTyped) return;
        onLine();
        follow(PrefixSearchModel.normalize(mHost.typedAfterPrefix(c)));
    }

    /** Enter ends the search (the line runs); Backspace is read once it has landed. */
    public void onKey(boolean delete, boolean enter) {
        if (enter) {
            leave();
            return;
        }
        if (delete) onScreenChanged();
    }

    /** The shell's screen changed: the typed word is read again as the line now stands. */
    public void onScreenChanged() {
        if (!mPrefixTyped && !mModel.active()) return;
        if (!onLine()) {
            leave();
            return;
        }
        follow(PrefixSearchModel.normalize(mHost.typedAfterPrefix(null)));
    }

    /**
     * A key before the shell has it. True when the search takes it: arrows and Tab move the
     * focus, Enter opens the focused app. Esc and Back end the search and pass on, leaving the
     * text; Enter with no match passes on as an Enter.
     */
    public boolean onKeyDown(int keyCode) {
        if (!mPrefixTyped && !mModel.active()) return false;
        boolean literal = onLine();
        int key = keyCode == KeyEvent.KEYCODE_TAB ? KeyEvent.KEYCODE_DPAD_RIGHT : keyCode;
        switch (TerminalAppSearchKeyDecision.decide(literal, mHost.alternateBuffer(),
                mModel.results().size(), key)) {
            case PREVIOUS:
                return moveFocus(-1);
            case NEXT:
                return moveFocus(1);
            case LAUNCH:
                return launchFocused();
            case EXIT:
                leave();
                return false;
            default:
                if (!literal) leave();
                return false;
        }
    }

    /**
     * Whether the prefix counts as on the line: it does until the shell has echoed it once (a key
     * typed ahead of the echo, a lagging snapshot); after that it is what the line shows. A
     * prefix that never echoes ends with Enter, Esc or Back, or a change of front or row.
     */
    private boolean onLine() {
        if (mHost.prefixOnLine()) {
            mSeenOnLine = true;
            return true;
        }
        return !mSeenOnLine;
    }

    /** A tap on match {@code index} on the bar. */
    public void onResultTapped(int index) {
        if (mModel.setFocus(index)) launchFocused();
    }

    /** The search is over for any reason: the bar shows its own apps again. */
    public void leave() {
        mPrefixTyped = false;
        mSeenOnLine = false;
        mGeneration++;
        mModel.exit();
        sync();
    }

    private boolean moveFocus(int delta) {
        if (!mModel.moveFocus(delta)) return false;
        sync();
        return true;
    }

    private boolean launchFocused() {
        LauncherAppEntry entry = mModel.focused();
        if (entry == null) return false;
        if (!mHost.launch(entry)) return true;
        // The typed prefix and word come off the line as v1's launch took them (backspaces).
        mHost.clearTypedLine();
        leave();
        return true;
    }

    private void follow(@NonNull String word) {
        PrefixSearchModel.Change change = mModel.setQuery(word);
        if (change == PrefixSearchModel.Change.NONE) return;
        int generation = ++mGeneration;
        if (change == PrefixSearchModel.Change.EXIT) {
            sync();
            return;
        }
        // The bar keeps the last matches until the new ones come back off the main thread, so
        // a word typed quickly does not flicker the deck back and forth.
        List<LauncherAppEntry> snapshot = new ArrayList<>(mHost.catalogue());
        mHost.runOffMain(() -> {
            List<LauncherAppEntry> ranked = mHost.rank(snapshot, word);
            mHost.runOnMain(() -> {
                if (generation != mGeneration) return;
                if (mModel.setResults(word, ranked, mHost.capacity())) sync();
            });
        });
    }

    private void sync() {
        boolean show = mModel.visible();
        if (!show && !mShown) return;
        mShown = show;
        int drawn = mHost.showResults(show ? mModel.results() : new ArrayList<>(), mModel.focus());
        // The bar draws what its row holds: what it did not draw is neither focused nor opened.
        if (show && drawn > 0 && mModel.clampResults(drawn)) {
            mHost.showResults(mModel.results(), mModel.focus());
        }
    }
}
