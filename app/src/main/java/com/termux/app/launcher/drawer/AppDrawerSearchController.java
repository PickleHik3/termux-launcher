package com.termux.app.launcher.drawer;

import android.view.KeyEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.data.LauncherRankingEngine;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.terminal.ClipboardText;
import com.termux.app.terminal.CommandPaletteSoftKeyDecision;
import com.termux.app.terminal.inappkeyboard.FieldEditor;
import com.termux.app.terminal.inappkeyboard.TerminalKeyEventHandler;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import juloo.keyboard2.KeyValue;

/**
 * The drawer's search: one {@link AppDrawerSearchModel}, three intake channels and the ranking that
 * turns a query into the grid's contents.
 *
 * <p>The three channels are the palette's, wired the same way and for the same reason — the drawer
 * has no focused text field, so nothing arrives here by itself:
 *
 * <ul>
 *   <li><b>The in-app keyboard</b>, through {@link TerminalKeyEventHandler.KeyValueInterceptor}.
 *       That slot holds exactly one interceptor; sharing it with the palette is safe because
 *       {@code TerminalCommandPaletteController.show()} closes the drawer before installing its own.
 *   <li><b>Hardware keys</b>, through {@link #handleKeyDown} on the view client's key path.
 *   <li><b>System-IME text</b>, through {@link #handleCodePoint}. A third-party keyboard sends an
 *       unfocused overlay no key events at all — only committed text — so without this channel the
 *       drawer would open and then ignore everything typed into it.
 * </ul>
 *
 * <p>The IME decision table is {@link CommandPaletteSoftKeyDecision#decide} <em>verbatim</em>, not a
 * twin: which code points are text, which are Enter, which are a backspace an IME chose to commit
 * rather than send, and the rule that nothing leaks to the shell behind an open overlay are one set
 * of answers for this app. {@code capturing} is passed {@code false} — the drawer has no capture
 * mode — and that is the only difference from the palette's call.
 *
 * <p>Ranking runs on the calling (main) thread. {@link LauncherRankingEngine#filterAndRank} is pure
 * and already run per keystroke by the dock's own search over the same catalogue, so the work is
 * known and a thread hop would only buy the grid a frame of stale results. An empty query is not
 * ranked at all: it is the catalogue in provider order, which is what "no filter" has to mean if
 * the grid is to look the same every time it opens.
 */
public final class AppDrawerSearchController
    implements TerminalKeyEventHandler.KeyValueInterceptor {

    /**
     * Fuzzy-match floor. The dock's own app search and the palette's Apps section both rank at 70;
     * a drawer that disagreed would answer the same query two ways in one launcher.
     */
    public static final int SEARCH_TOLERANCE = 70;

    /** The drawer around the search: whether typing may reach it, and what Enter and Esc mean. */
    public interface Host {

        /** True while the drawer is open, i.e. while the three channels may claim anything. */
        boolean isSearchActive();

        /** Enter, on any channel: open the highlighted result (the first when none is). */
        void onSearchCommitRequested();

        /** Esc, or Back with an empty query: put the drawer away. */
        void onSearchDismissRequested();
    }

    /** The grid's half: a new ranked list, and whether the query behind it changed. */
    public interface ResultsListener {

        /**
         * @param results      the ranked list, or the whole catalogue when the query is empty
         * @param queryChanged true when the query itself moved, which is what resets the scroll,
         *                     disarms the close gesture and invalidates any anchored popup
         */
        void onSearchResultsChanged(@NonNull List<LauncherAppEntry> results, boolean queryChanged);

        /** The arrow keys moved the highlight; either index may be {@link AppDrawerSearchSelection#NONE}. */
        default void onSearchHighlightChanged(int oldIndex, int newIndex) { }

        /** Whether the list is stacked from the bottom, so the best match is nearest the search row. */
        default boolean searchRowsReversed() {
            return false;
        }

        /** Results per row in the current presentation: 1 for a list, the column count for a grid. */
        default int searchColumns() {
            return 1;
        }
    }

    private final AppDrawerSearchModel mModel = new AppDrawerSearchModel();
    private final AppDrawerSearchSelection mSelection = new AppDrawerSearchSelection();

    @NonNull private List<LauncherAppEntry> mCatalogue = Collections.emptyList();
    @NonNull private List<LauncherAppEntry> mResults = Collections.emptyList();
    @Nullable private Host mHost;
    @Nullable private ResultsListener mListener;
    private boolean mTextFieldOwnsInput;
    /** False while the drawer is being edited: typing is swallowed, only Back and Esc act. */
    private boolean mInputEnabled = true;

    public AppDrawerSearchController() {
        this(() -> null);
    }

    public AppDrawerSearchController(@NonNull ClipboardText clipboardSource) {
        mFieldEditor = new FieldEditor(clipboardSource);
    }

    private final FieldEditor mFieldEditor;

    /** The query, as the in-app keyboard's editing keys see it. */
    private final FieldEditor.Field mField = new FieldEditor.Field() {
        @NonNull @Override public String fieldText() { return mModel.query(); }
        @Override public void replaceFieldText(@NonNull String text) { replaceQuery(text, text.length()); }
        @Override public void insertFieldText(@NonNull String text) { insert(text); }
    };

    public void setHost(@Nullable Host host) {
        mHost = host;
    }

    public void setResultsListener(@Nullable ResultsListener listener) {
        mListener = listener;
    }

    /**
     * The Android-keyboard search: a focused text field owns typing, deleting and caret movement,
     * and reports the result through {@link #replaceQuery}. Strokes still reaching the terminal's
     * channels are the ones the field never saw, and are typed into the query as in the pill
     * search; the in-app keyboard's interceptor is left to the yielded keyboard.
     */
    public void setTextFieldOwnsInput(boolean owns) {
        mTextFieldOwnsInput = owns;
    }

    public boolean textFieldOwnsInput() {
        return mTextFieldOwnsInput;
    }

    /** Esc on the text field: the same press the key channel would have spent inside the drawer. */
    public void requestDismiss() {
        dismiss();
    }

    /** The text field's whole query after an edit; ranked only when the text itself moved. */
    public void replaceQuery(@NonNull String text, int caret) {
        boolean textChanged = !text.contentEquals(mModel.query());
        if (!mModel.replace(text, caret)) return;
        if (textChanged) rank(true);
        else notifyCaretOnly();
    }

    // ------------------------------------------------------------------ state

    @NonNull
    public String query() {
        return mModel.query();
    }

    public int caret() {
        return mModel.caret();
    }

    public boolean hasQuery() {
        return !mModel.isEmpty();
    }

    @NonNull
    public List<LauncherAppEntry> results() {
        return mResults;
    }

    @Nullable
    public LauncherAppEntry firstResult() {
        return mResults.isEmpty() ? null : mResults.get(0);
    }

    /** The result the arrow keys have highlighted, or {@link AppDrawerSearchSelection#NONE}. */
    public int highlightedIndex() {
        return mSelection.index();
    }

    /** What Enter opens: the highlighted result, else the first (touch clears the highlight). */
    @Nullable
    public LauncherAppEntry commitTarget() {
        int index = mSelection.index();
        if (index >= 0 && index < mResults.size()) return mResults.get(index);
        return firstResult();
    }

    /** A touch on the results: the highlight is a keyboard affordance and goes away. */
    public void clearHighlight() {
        int before = mSelection.index();
        if (mSelection.clear()) notifyHighlight(before, mSelection.index());
    }

    /**
     * An arrow key over the results. Up and Down always move the highlight while there is a query;
     * Left and Right do only in a grid, where they are the way along a row — in a list they stay the
     * caret's.
     *
     * @return true when the key was spent on the highlight
     */
    public boolean handleHighlightKey(int keyCode) {
        if (!hasQuery()) return false;
        int columns = columns();
        boolean moved;
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP:
                moved = moveHighlight(AppDrawerSearchOrderPolicy.upRowStep(rowsReversed()), columns, true);
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                moved = moveHighlight(-AppDrawerSearchOrderPolicy.upRowStep(rowsReversed()), columns, true);
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (columns <= 1) return false;
                moved = moveHighlight(-1, 1, false);
                break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (columns <= 1) return false;
                moved = moveHighlight(1, 1, false);
                break;
            default:
                return false;
        }
        return true;
    }

    private boolean rowsReversed() {
        ResultsListener listener = mListener;
        return listener != null && listener.searchRowsReversed();
    }

    private int columns() {
        ResultsListener listener = mListener;
        return listener == null ? 1 : Math.max(1, listener.searchColumns());
    }

    private boolean moveHighlight(int direction, int columns, boolean byRow) {
        int before = mSelection.index();
        boolean moved = byRow ? mSelection.moveRows(direction, columns)
            : mSelection.moveBy(direction);
        if (moved) notifyHighlight(before, mSelection.index());
        return moved;
    }

    private void notifyHighlight(int oldIndex, int newIndex) {
        ResultsListener listener = mListener;
        if (listener != null) listener.onSearchHighlightChanged(oldIndex, newIndex);
    }

    /**
     * The catalogue to rank against, pushed in by the grid whenever the provider has loaded or
     * changed. Re-ranks the current query against it, so a package install lands in a filtered grid
     * without the user retyping anything.
     */
    public void setCatalogue(@NonNull List<LauncherAppEntry> catalogue) {
        mCatalogue = new ArrayList<>(catalogue);
        rank(false);
    }

    /**
     * Empties the query.
     *
     * @return true when there was a query to empty — which is what makes Back clear the search
     *     before it closes the drawer, rather than doing both at once
     */
    public boolean clearQuery() {
        if (!mModel.clear()) return false;
        rank(true);
        return true;
    }

    /**
     * Back to a fresh search: no query, the whole catalogue, reported as a change whether or not
     * there was a query to drop. A drawer that has closed reopens showing its list from the top, and
     * that is the grid's cue to put it there.
     */
    public void reset() {
        mModel.clear();
        mFieldEditor.reset();
        rank(true);
    }

    private boolean isActive() {
        Host host = mHost;
        return host != null && host.isSearchActive();
    }

    private void rank(boolean queryChanged) {
        // filterAndRank already answers an empty query with a copy of the input list, in order, so
        // the "no filter" case needs no branch of its own here.
        mResults = LauncherRankingEngine.filterAndRank(mCatalogue, mModel.query(), SEARCH_TOLERANCE);
        mSelection.onResults(mResults.size(), !mModel.isEmpty(), queryChanged);
        notifyResults(queryChanged);
    }

    /** The query is unchanged and so is the ranking; only the pill has something new to draw. */
    private void notifyCaretOnly() {
        notifyResults(false);
    }

    private void notifyResults(boolean queryChanged) {
        ResultsListener listener = mListener;
        if (listener != null) listener.onSearchResultsChanged(mResults, queryChanged);
    }

    // ------------------------------------------------------------------ in-app keyboard

    @Override
    public boolean interceptKeyValue(@NonNull KeyValue value, boolean ctrl, boolean alt,
                                     boolean shift) {
        if (!isActive()) return false;
        // Edits, chords and tool keys follow the one field rule (FieldKeys); the keyboard's own
        // keys never get here. What is left is the query's.
        if (mFieldEditor.handle(mField, value, ctrl, alt, shift)) return true;
        switch (value.getKind()) {
            case Char:
                if (!ctrl && !alt) insert(String.valueOf(value.getChar()));
                return true;
            case String:
                if (!ctrl && !alt) insert(value.getString());
                return true;
            case Editing:
                switch (value.getEditing()) {
                    case SPACE_BAR: insert(" "); break;
                    case BACKSPACE: backspace(); break;
                    default: break;
                }
                return true;
            case Keyevent:
                handleKeyCode(value.getKeyevent());
                return true;
            case Event:
                if (value.getEvent() == KeyValue.Event.ACTION) commit();
                return true;
            case Slider:
                switch (value.getSlider()) {
                    case Cursor_left:
                        moveCaret(-Math.max(1, value.getSliderRepeat()));
                        break;
                    case Cursor_right:
                        moveCaret(Math.max(1, value.getSliderRepeat()));
                        break;
                    default:
                        break;
                }
                return true;
            default:
                // Everything else is swallowed: while a full-screen drawer is up nothing typed may
                // reach the shell behind it.
                return true;
        }
    }

    /** Whether typed text reaches the query; off while the drawer's edit mode is on. */
    public void setInputEnabled(boolean enabled) {
        mInputEnabled = enabled;
        // Search is inert while editing; a bead left on a result would claim an Enter it ignores.
        if (!enabled) clearHighlight();
    }

    // ------------------------------------------------------------------ hardware keys

    /**
     * A hardware or external-keyboard stroke, claimed before the terminal writes it.
     *
     * @return true when the drawer consumed the stroke
     */
    public boolean handleKeyDown(int keyCode, @NonNull KeyEvent event) {
        if (!isActive()) return false;
        if (!mInputEnabled) {
            if (event.getAction() == KeyEvent.ACTION_DOWN
                && (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE)) {
                dismiss();
            }
            return true;
        }
        // Whichever keyboard the search uses, a stroke that reaches this channel was sent to the
        // terminal, never to the drawer's text field: a focused field takes its own keys. So it is
        // typed into the query here, in either mode — declining it would hand it to the shell
        // behind a full-screen plane (a hardware key before the pill is tapped, or a field that has
        // not taken focus yet). The field is written back from the query it settles on.
        if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
        if (handleKeyCode(keyCode)) return true;
        // A chord is a shortcut, not a letter; swallowed rather than typed, as the palette does.
        if (event.isCtrlPressed() || event.isAltPressed()) return true;
        int unicode = event.getUnicodeChar();
        if (unicode >= ' ') insert(new String(Character.toChars(unicode)));
        return true;
    }

    // ------------------------------------------------------------------ system IME

    /**
     * Text committed by a system IME, claimed before the terminal writes it.
     *
     * @param ctrlDown a latched or held Ctrl already applied to the code point
     * @return true when the drawer consumed the code point
     */
    public boolean handleCodePoint(int codePoint, boolean ctrlDown) {
        if (!mInputEnabled) return isActive();
        CommandPaletteSoftKeyDecision.Action action =
            CommandPaletteSoftKeyDecision.decide(isActive(), false, codePoint, ctrlDown);
        switch (action) {
            case IGNORE:
                return false;
            case APPEND:
                insert(new String(Character.toChars(codePoint)));
                return true;
            case COMMIT:
                commit();
                return true;
            case BACKSPACE:
                backspace();
                return true;
            case COLLAPSE:
                dismiss();
                return true;
            case SWALLOW:
            default:
                return true;
        }
    }

    // ------------------------------------------------------------------ editing

    private boolean handleKeyCode(int keyCode) {
        if (handleHighlightKey(keyCode)) return true;
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                moveCaret(-1);
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                moveCaret(1);
                return true;
            case KeyEvent.KEYCODE_DEL:
                backspace();
                return true;
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                commit();
                return true;
            case KeyEvent.KEYCODE_ESCAPE:
            case KeyEvent.KEYCODE_BACK:
                dismiss();
                return true;
            default:
                return false;
        }
    }

    private void insert(@NonNull String text) {
        // A leading space matches nothing and is almost always the tail of the gesture that opened
        // the drawer; the palette drops it for the same reason.
        if (mModel.isEmpty() && text.trim().isEmpty()) return;
        if (mModel.insert(text)) rank(true);
    }

    private void backspace() {
        // A backspace with nothing left to delete is swallowed rather than closing the drawer: the
        // key that empties the query is the one most likely to be held down, and a drawer that
        // vanished on the repeat after the last character would be unusable.
        if (mModel.backspace()) rank(true);
    }

    private void moveCaret(int steps) {
        // The caret moved but the ranking did not: redraw the pill, re-rank nothing.
        if (mModel.moveCursor(steps)) notifyCaretOnly();
    }

    private void commit() {
        Host host = mHost;
        if (host != null) host.onSearchCommitRequested();
    }

    private void dismiss() {
        Host host = mHost;
        if (host != null) host.onSearchDismissRequested();
    }
}
