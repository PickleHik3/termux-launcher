package com.termux.view.textselection;

import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Rect;
import android.os.Build;
import android.text.TextUtils;
import android.view.ActionMode;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import androidx.annotation.Nullable;
import com.termux.terminal.TerminalContent;
import com.termux.terminal.TerminalRow;
import com.termux.terminal.WcWidth;
import com.termux.view.R;
import com.termux.view.TerminalView;
import com.termux.view.TerminalViewClient;

public class TextSelectionCursorController implements CursorController {

    private final TerminalView terminalView;

    private final TextSelectionHandleView mStartHandle, mEndHandle;

    private String mStoredSelectedText;

    private boolean mIsSelectingText = false;

    private long mShowStartTime = System.currentTimeMillis();

    private final int mHandleHeight;

    private int mSelX1 = -1, mSelX2 = -1, mSelY1 = -1, mSelY2 = -1;

    /** The selection's four corners, reused so a drag costs no allocation per event. */
    private final int[] mSnapScratch = new int[4];

    private ActionMode mActionMode;

    public final int ACTION_COPY = 1;

    public final int ACTION_PASTE = 2;

    public final int ACTION_MORE = 3;

    public final int ACTION_READ_ALOUD = 4;

    public final int ACTION_SWIPES = 5;

    public TextSelectionCursorController(TerminalView terminalView) {
        this.terminalView = terminalView;
        mStartHandle = new TextSelectionHandleView(terminalView, this, TextSelectionHandleView.LEFT);
        mEndHandle = new TextSelectionHandleView(terminalView, this, TextSelectionHandleView.RIGHT);
        mHandleHeight = Math.max(mStartHandle.getHandleHeight(), mEndHandle.getHandleHeight());
    }

    @Override
    public void show(MotionEvent event) {
        setInitialTextSelectionPosition(event);
        mStartHandle.positionAtCursor(mSelX1, mSelY1, true);
        mEndHandle.positionAtCursor(mSelX2 + 1, mSelY2, true);
        setActionModeCallBacks();
        mShowStartTime = System.currentTimeMillis();
        mIsSelectingText = true;
    }

    @Override
    public boolean hide() {
        if (!isActive())
            return false;
        // prevent hide calls right after a show call, like long pressing the down key
        // 300ms seems long enough that it wouldn't cause hide problems if action button
        // is quickly clicked after the show, otherwise decrease it
        if (System.currentTimeMillis() - mShowStartTime < 300) {
            return false;
        }
        mStartHandle.hide();
        mEndHandle.hide();
        if (mActionMode != null) {
            // This will hide the TextSelectionCursorController
            mActionMode.finish();
        }
        mSelX1 = mSelY1 = mSelX2 = mSelY2 = -1;
        mIsSelectingText = false;
        return true;
    }

    @Override
    public void render() {
        if (!isActive())
            return;
        mStartHandle.positionAtCursor(mSelX1, mSelY1, false);
        mEndHandle.positionAtCursor(mSelX2 + 1, mSelY2, false);
        if (mActionMode != null) {
            mActionMode.invalidate();
        }
    }

    public void setInitialTextSelectionPosition(MotionEvent event) {
        int[] columnAndRow = terminalView.getColumnAndRow(event, true);
        TerminalContent screen = terminalView.mEmulator.getContent();
        clampToScreen(columnAndRow, terminalView.mEmulator.mColumns, terminalView.mEmulator.mRows,
            screen.historyRows());
        mSelX1 = mSelX2 = columnAndRow[0];
        mSelY1 = mSelY2 = columnAndRow[1];
        expandSelectionToWord();
        snapSelectionToTextBlocks();
    }

    /**
     * Pulls a press's cell onto the screen: a long press in the clearance below the last row (or
     * past the last column) maps to a cell one beyond it, which the buffer refuses outright. The
     * selection starts on the nearest cell there is instead.
     */
    static void clampToScreen(int[] columnAndRow, int columns, int screenRows,
                              int activeTranscriptRows) {
        columnAndRow[0] = Math.max(0, Math.min(columnAndRow[0], columns - 1));
        columnAndRow[1] = Math.max(-activeTranscriptRows,
            Math.min(columnAndRow[1], screenRows - 1));
    }

    /**
     * D5: a text sizing block is one selection unit, so an end of the selection that lands inside
     * one is pushed out to that block's corner. The highlight then covers the whole block on every
     * row it spans and the handles sit at its corners; copying yields its text once either way.
     */
    private void snapSelectionToTextBlocks() {
        if (terminalView.mEmulator == null)
            return;
        mSnapScratch[0] = mSelX1;
        mSnapScratch[1] = mSelY1;
        mSnapScratch[2] = mSelX2;
        mSnapScratch[3] = mSelY2;
        if (!TextBlockSelection.snap(terminalView.mEmulator.getContent(), mSnapScratch))
            return;
        mSelX1 = mSnapScratch[0];
        mSelY1 = mSnapScratch[1];
        mSelX2 = mSnapScratch[2];
        mSelY2 = mSnapScratch[3];
    }

    /**
     * Grows a caret-sized selection at [mSelX1]/[mSelY1] over the word it sits on, leaving a
     * selection that starts on whitespace alone. Shared by the long-press path and by
     * {@link #selectAtCursor()}, so a key-triggered selection lands on the same word a tap would.
     */
    private void expandSelectionToWord() {
        TerminalContent screen = terminalView.mEmulator.getContent();
        TerminalRow line = screen.row(mSelY1);
        char[] text = line.mText;
        int startIndex = line.findStartOfColumn(mSelX1);
        if (startIndex >= 0 && startIndex < text.length && text[startIndex] != ' ') {
            // Selecting something other than whitespace. Expand to word by reading the row text once.
            while (mSelX1 > 0) {
                int prevIndex = line.findStartOfColumn(mSelX1 - 1);
                if (prevIndex < 0 || prevIndex >= text.length || text[prevIndex] == ' ') break;
                mSelX1--;
            }
            while (mSelX2 < terminalView.mEmulator.mColumns - 1) {
                int nextIndex = line.findStartOfColumn(mSelX2 + 1);
                if (nextIndex < 0 || nextIndex >= text.length || text[nextIndex] == ' ') break;
                mSelX2++;
            }
            mSelX2 = trimTrailingPunctuation(line, mSelX1, mSelX2);
        }
    }

    /**
     * The column where a word selected by whitespace ends once the sentence punctuation after it
     * is left out: a long press on {@code /tmp/handoff.md.} wants the path, not the full stop.
     * Only {@code . , ; : ! ?} count, since a closing quote or bracket belongs with its opener
     * at the word's start, and a word that is punctuation alone keeps its first cell.
     */
    static int trimTrailingPunctuation(TerminalRow line, int selX1, int selX2) {
        char[] text = line.mText;
        while (selX2 > selX1) {
            int index = line.findStartOfColumn(selX2);
            if (index < 0 || index >= text.length || ".,;:!?".indexOf(text[index]) < 0) break;
            selX2--;
        }
        return selX2;
    }

    /**
     * Starts a selection at the shell's cursor cell, expanded to the word under it, without a
     * MotionEvent. This is the entry point for keys and tools: the touch path anchors on where a
     * finger landed, but a key press has no coordinates, and the cursor is the one cell the user
     * is demonstrably looking at.
     */
    public void selectAtCursor() {
        if (terminalView.mEmulator == null)
            return;
        mSelX1 = mSelX2 = Math.max(0,
            Math.min(terminalView.mEmulator.getCursorCol(), terminalView.mEmulator.mColumns - 1));
        mSelY1 = mSelY2 = Math.max(0,
            Math.min(terminalView.mEmulator.getCursorRow(), terminalView.mEmulator.mRows - 1));
        expandSelectionToWord();
        snapSelectionToTextBlocks();
        mStartHandle.positionAtCursor(mSelX1, mSelY1, true);
        mEndHandle.positionAtCursor(mSelX2 + 1, mSelY2, true);
        if (!mIsSelectingText)
            setActionModeCallBacks();
        // Same reasoning as selectAll(): nothing here came from a long-press, so there are no
        // trailing touch events to guard against.
        mShowStartTime = 0L;
        mIsSelectingText = true;
    }

    /** Select all active rows, including scrollback, without synthesizing a long-press event. */
    public void selectAll() {
        if (terminalView.mEmulator == null)
            return;
        TerminalContent screen = terminalView.mEmulator.getContent();
        int scrollbackRows = Math.max(0,
            screen.activeRows() - terminalView.mEmulator.mRows);
        mSelX1 = 0;
        mSelY1 = -scrollbackRows;
        mSelX2 = Math.max(0, terminalView.mEmulator.mColumns - 1);
        mSelY2 = Math.max(0, terminalView.mEmulator.mRows - 1);
        mStartHandle.positionAtCursor(mSelX1, mSelY1, true);
        mEndHandle.positionAtCursor(mSelX2 + 1, mSelY2, true);
        if (!mIsSelectingText)
            setActionModeCallBacks();
        // Programmatic selection should be immediately dismissible; the 300ms guard only exists
        // to protect a touch long-press from its own trailing events.
        mShowStartTime = 0L;
        mIsSelectingText = true;
    }

    public void setActionModeCallBacks() {
        final ActionMode.Callback callback = new ActionMode.Callback() {

            @Override
            public boolean onCreateActionMode(ActionMode mode, Menu menu) {
                int show = MenuItem.SHOW_AS_ACTION_IF_ROOM | MenuItem.SHOW_AS_ACTION_WITH_TEXT;
                ClipboardManager clipboard = (ClipboardManager) terminalView.getContext().getSystemService(Context.CLIPBOARD_SERVICE);
                // Copy always shown, not IF_ROOM: the toolbar anchors to the selection rect, which
                // on a fresh long press is a single character wide - too narrow for any IF_ROOM
                // item, so without this Copy was silently pushed into the "More..." overflow.
                menu.add(Menu.NONE, ACTION_COPY, Menu.NONE, R.string.copy_text).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS | MenuItem.SHOW_AS_ACTION_WITH_TEXT);
                menu.add(Menu.NONE, ACTION_PASTE, Menu.NONE, R.string.paste_text).setEnabled(clipboard != null && clipboard.hasPrimaryClip()).setShowAsAction(show);
                TerminalViewClient client = terminalView.mClient;
                // Ahead of Read aloud: what does not fit goes behind the toolbar's own overflow.
                CharSequence swipes = client == null ? null : client.swipesActionLabel(terminalView);
                if (swipes != null) menu.add(Menu.NONE, ACTION_SWIPES, Menu.NONE, swipes).setShowAsAction(show);
                if (client != null && (client.isReadingAloud() || client.isReadAloudAvailable())) {
                    menu.add(Menu.NONE, ACTION_READ_ALOUD, Menu.NONE, client.isReadingAloud()
                        ? R.string.text_selection_stop_reading : R.string.text_selection_read_aloud).setShowAsAction(show);
                }
                menu.add(Menu.NONE, ACTION_MORE, Menu.NONE, R.string.text_selection_more);
                return true;
            }

            @Override
            public boolean onPrepareActionMode(ActionMode mode, Menu menu) {
                return false;
            }

            @Override
            public boolean onActionItemClicked(ActionMode mode, MenuItem item) {
                if (!isActive()) {
                    // Fix issue where the dialog is pressed while being dismissed.
                    return true;
                }
                switch(item.getItemId()) {
                    case ACTION_COPY:
                        String selectedText = getSelectedText();
                        terminalView.mTermSession.onCopyTextToClipboard(selectedText);
                        terminalView.stopTextSelectionMode();
                        break;
                    case ACTION_PASTE:
                        terminalView.stopTextSelectionMode();
                        terminalView.mTermSession.onPasteTextFromClipboard();
                        break;
                    case ACTION_READ_ALOUD:
                        // Taken before the selection goes, like Copy; a second tap while reading stops it.
                        String toRead = getSelectedText();
                        terminalView.stopTextSelectionMode();
                        if (terminalView.mClient != null) terminalView.mClient.onReadAloud(toRead);
                        break;
                    case ACTION_SWIPES:
                        terminalView.stopTextSelectionMode();
                        if (terminalView.mClient != null) terminalView.mClient.onSwipesAction(terminalView);
                        break;
                    case ACTION_MORE:
                        // We first store the selected text in case TerminalViewClient needs the
                        // selected text before MORE button was pressed since we are going to
                        // stop selection mode
                        mStoredSelectedText = getSelectedText();
                        // The text selection needs to be stopped before showing context menu,
                        // otherwise handles will show above popup
                        terminalView.stopTextSelectionMode();
                        terminalView.showContextMenu();
                        break;
                }
                return true;
            }

            @Override
            public void onDestroyActionMode(ActionMode mode) {
            }
        };
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            mActionMode = terminalView.startActionMode(callback);
            return;
        }
        //noinspection NewApi
        mActionMode = terminalView.startActionMode(new ActionMode.Callback2() {

            @Override
            public boolean onCreateActionMode(ActionMode mode, Menu menu) {
                return callback.onCreateActionMode(mode, menu);
            }

            @Override
            public boolean onPrepareActionMode(ActionMode mode, Menu menu) {
                return false;
            }

            @Override
            public boolean onActionItemClicked(ActionMode mode, MenuItem item) {
                return callback.onActionItemClicked(mode, item);
            }

            @Override
            public void onDestroyActionMode(ActionMode mode) {
                // Ignore.
            }

            @Override
            public void onGetContentRect(ActionMode mode, View view, Rect outRect) {
                // Measured as the handles' points are, from where the text is drawn (before a picture bends it).
                int x1 = terminalView.getPointX(Math.min(mSelX1, mSelX2 + 1));
                int x2 = terminalView.getPointX(Math.max(mSelX1, mSelX2 + 1));
                int[] span = clampToView(
                    terminalView.getPointY(mSelY1) + terminalView.mRenderer.getFontLineSpacingAndAscent(),
                    terminalView.getPointY(mSelY2 + 1) + mHandleHeight, terminalView.getHeight());
                outRect.set(x1, span[0], x2, span[1]);
            }
        }, ActionMode.TYPE_FLOATING);
    }

    /** Moves the selection's end to view point ({@code x}, {@code y}), as dragging its end handle does (a cursor drag). */
    public void extendTo(int x, int y) {
        if (!isActive()) return;
        updatePosition(mEndHandle, x, y);
        mEndHandle.positionAtCursor(mSelX2 + 1, mSelY2, false);
    }

    @Override
    public void updatePosition(TextSelectionHandleView handle, int x, int y) {
        TerminalContent screen = terminalView.mEmulator.getContent();
        final int scrollRows = screen.activeRows() - terminalView.mEmulator.mRows;
        if (handle == mStartHandle) {
            mSelX1 = terminalView.getCursorX(x);
            mSelY1 = terminalView.getCursorY(y);
            if (mSelX1 < 0) {
                mSelX1 = 0;
            }
            if (mSelY1 < -scrollRows) {
                mSelY1 = -scrollRows;
            } else if (mSelY1 > terminalView.mEmulator.mRows - 1) {
                mSelY1 = terminalView.mEmulator.mRows - 1;
            }
            if (mSelY1 > mSelY2) {
                mSelY1 = mSelY2;
            }
            if (mSelY1 == mSelY2 && mSelX1 > mSelX2) {
                mSelX1 = mSelX2;
            }
            if (!terminalView.mEmulator.isAlternateBufferActive()) {
                int topRow = terminalView.getTopRow();
                if (mSelY1 <= topRow) {
                    topRow--;
                    if (topRow < -scrollRows) {
                        topRow = -scrollRows;
                    }
                } else if (mSelY1 >= topRow + terminalView.mEmulator.mRows) {
                    topRow++;
                    if (topRow > 0) {
                        topRow = 0;
                    }
                }
                terminalView.setTopRow(topRow);
            }
            mSelX1 = getValidCurX(screen, mSelY1, mSelX1);
        } else {
            mSelX2 = terminalView.getCursorX(x);
            mSelY2 = terminalView.getCursorY(y);
            if (mSelX2 < 0) {
                mSelX2 = 0;
            }
            if (mSelY2 < -scrollRows) {
                mSelY2 = -scrollRows;
            } else if (mSelY2 > terminalView.mEmulator.mRows - 1) {
                mSelY2 = terminalView.mEmulator.mRows - 1;
            }
            if (mSelY1 > mSelY2) {
                mSelY2 = mSelY1;
            }
            if (mSelY1 == mSelY2 && mSelX1 > mSelX2) {
                mSelX2 = mSelX1;
            }
            if (!terminalView.mEmulator.isAlternateBufferActive()) {
                int topRow = terminalView.getTopRow();
                if (mSelY2 <= topRow) {
                    topRow--;
                    if (topRow < -scrollRows) {
                        topRow = -scrollRows;
                    }
                } else if (mSelY2 >= topRow + terminalView.mEmulator.mRows) {
                    topRow++;
                    if (topRow > 0) {
                        topRow = 0;
                    }
                }
                terminalView.setTopRow(topRow);
            }
            mSelX2 = getValidCurX(screen, mSelY2, mSelX2);
        }
        snapSelectionToTextBlocks();
        terminalView.invalidate();
    }

    private int getValidCurX(TerminalContent screen, int cy, int cx) {
        String line = screen.text(0, cy, cx, cy);
        if (!TextUtils.isEmpty(line)) {
            int col = 0;
            for (int i = 0, len = line.length(); i < len; i++) {
                char ch1 = line.charAt(i);
                if (ch1 == 0) {
                    break;
                }
                int wc;
                if (Character.isHighSurrogate(ch1) && i + 1 < len) {
                    char ch2 = line.charAt(++i);
                    wc = WcWidth.width(Character.toCodePoint(ch1, ch2));
                } else {
                    wc = WcWidth.width(ch1);
                }
                final int cend = col + wc;
                if (cx > col && cx < cend) {
                    return cend;
                }
                if (cend == col) {
                    return col;
                }
                col = cend;
            }
        }
        return cx;
    }

    public void decrementYTextSelectionCursors(int decrement) {
        mSelY1 -= decrement;
        mSelY2 -= decrement;
    }

    public boolean onTouchEvent(MotionEvent event) {
        return false;
    }

    public void onTouchModeChanged(boolean isInTouchMode) {
        if (!isInTouchMode) {
            terminalView.stopTextSelectionMode();
        }
    }

    @Override
    public void onDetached() {
    }

    @Override
    public boolean isActive() {
        return mIsSelectingText;
    }

    public void getSelectors(int[] sel) {
        if (sel == null || sel.length != 4) {
            return;
        }
        sel[0] = mSelY1;
        sel[1] = mSelY2;
        sel[2] = mSelX1;
        sel[3] = mSelX2;
    }

    /**
     * Get the currently selected text.
     */
    public String getSelectedText() {
        return terminalView.mEmulator.getSelectedText(mSelX1, mSelY1, mSelX2, mSelY2);
    }

    /**
     * Get the selected text stored before "MORE" button was pressed on the context menu.
     */
    @Nullable
    public String getStoredSelectedText() {
        return mStoredSelectedText;
    }

    /**
     * Unset the selected text stored before "MORE" button was pressed on the context menu.
     */
    public void unsetStoredSelectedText() {
        mStoredSelectedText = null;
    }

    public ActionMode getActionMode() {
        return mActionMode;
    }

    /**
     * @return true if this controller is currently used to move the start selection.
     */
    public boolean isSelectionStartDragged() {
        return mStartHandle.isDragging();
    }

    /**
     * @return true if this controller is currently used to move the end selection.
     */
    public boolean isSelectionEndDragged() {
        return mEndHandle.isDragging();
    }

    /**
     * The selection toolbar's content rect, top and bottom, kept inside the view. The rect is in
     * the view's own coordinates, so the bound is the view's own height: {@code getBottom()} is
     * the parent's, and a pane frame's top margin (or a pane shortened by a rising keyboard)
     * would let the rect run off the view.
     */
    static int[] clampToView(int top, int bottom, int viewHeight) {
        int clampedTop = Math.max(0, Math.min(top, viewHeight));
        int clampedBottom = Math.max(clampedTop, Math.min(bottom, viewHeight));
        return new int[] {clampedTop, clampedBottom};
    }
}
