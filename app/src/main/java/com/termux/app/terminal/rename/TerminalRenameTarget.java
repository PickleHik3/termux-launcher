package com.termux.app.terminal.rename;

import androidx.annotation.StringRes;

import com.termux.R;

/** What a rename is renaming, in the terminal's own hierarchy: a window holds panes. */
public enum TerminalRenameTarget {
    /** A window-bar tab. */
    WINDOW(R.string.terminal_rename_hint_window, R.string.window_menu_rename_title),
    /** One shell. */
    PANE(R.string.terminal_rename_hint_pane, R.string.title_rename_pane);

    /** The word the editor shows while nothing is typed. */
    @StringRes public final int hint;
    /** What the editor is called to a screen reader. */
    @StringRes public final int title;

    TerminalRenameTarget(@StringRes int hint, @StringRes int title) {
        this.hint = hint;
        this.title = title;
    }
}
