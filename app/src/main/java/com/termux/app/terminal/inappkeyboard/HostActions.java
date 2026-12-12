package com.termux.app.terminal.inappkeyboard;

/** Activity-owned actions that do not belong in terminal input dispatch. */
public interface HostActions {

    /**
     * Offer a keyboard chord to the user's key bindings, as the key event a hardware keyboard
     * would have produced. Returns true when a binding ran or took the stroke as the start of a
     * sequence, so the key must not also type anywhere. Hosts without bindings decline.
     */
    default boolean offerBindingChord(@androidx.annotation.NonNull android.view.KeyEvent down) {
        return false;
    }

    /**
     * Offer a key pressed under the Trmx key to the leader's bindings, as the key event with only
     * the modifiers held beside the Trmx key. True when a binding took it; false when nothing is
     * bound to it, and the key goes on without the Trmx key (which no app ever receives).
     */
    default boolean offerLeaderKey(@androidx.annotation.NonNull android.view.KeyEvent down) {
        return false;
    }

    /**
     * A key the launcher's keyboard is about to send to the terminal, offered to Workspace Trackpad
     * mode first (its double Esc leaves the mode). True when the mode took it; the keyboard then
     * offers the matching release too and sends nothing.
     */
    default boolean offerTrackpadKey(@androidx.annotation.NonNull android.view.KeyEvent event) {
        return false;
    }

    /** Enter from the launcher's keyboard, offered to an empty Workspace (it opens a terminal). */
    default boolean offerEnterToEmptyWorkspace(@androidx.annotation.NonNull android.view.KeyEvent event) {
        return false;
    }

    /**
     * A typed character the terminal has no session to take (Home under Trmx), offered to the
     * overlays' code point channel, where typing on Home opens the palette. Only reached when the
     * terminal view cannot deliver it to its client; otherwise the view offers it itself. True
     * when an overlay took it.
     */
    default boolean offerCodePointToOverlays(int codePoint, boolean ctrl) {
        return false;
    }

    /** The Trmx key is held down (show the bindings) or let go after a hold. */
    default void onTrmxKeyHeld(boolean held) {
    }

    /** True while a multi-stroke binding is waiting for its next stroke. */
    default boolean isBindingSequencePending() {
        return false;
    }

    /** The paste key: a fresh screenshot the keyboard offers, or else the clipboard. */
    void paste();

    /** Plain paste, what a modifier makes of the paste key: always the clipboard. */
    default void pasteClipboard() { paste(); }

    void copySelection();

    /** Select all terminal scrollback so a following copy action has ordinary editor semantics. */
    default void selectAll() {}

    /**
     * Copy an active terminal selection, or the current prompt input when nothing is selected.
     *
     * @return whether the terminal input line should also be cleared with Ctrl+U
     */
    default boolean prepareCut() { return false; }

    void requestTextLayout();

    void requestNumericLayout();

    void requestGreekMathLayout();

    void requestForwardLayout();

    void requestBackwardLayout();

    /** The settings key: the launcher's settings, not a page about the keyboard alone. */
    void openLauncherSettings();

    void hideKeyboard();

    /** The clipboard key: the history of what was copied in the launcher, over the keys. */
    default void showClipboardPanel() {}

    /** Back from the clipboard panel to the keys; a no-op while it is not up. */
    default void hideClipboardPanel() {}

    /** Launch platform speech recognition; chooser selects a recognizer explicitly when requested. */
    default void requestVoiceTyping(boolean chooser) {}

    void setComposePending(boolean pending);

    /** Toggle the keyboard view's Shift lock state and redraw it. */
    void toggleCapsLock();

    /** Reserved for a future app-owned suggestion source. */
    default void onSuggestionEntered(String text) {}

    /**
     * The keyboard's modifier snapshot changed (latch, lock or release). Drives the keybind
     * hint popup the host shows while a Ctrl+Alt prefix is held.
     */
    default void onKeyboardModifiersChanged(TerminalModifiers modifiers) {}

    /**
     * A {@code tool:<id>} key fired. The id is a launcher registry tool name, written straight
     * into the layout file, so exposing a new action on a key needs no code on either side.
     *
     * @param toolId registry tool name, e.g. {@code app.command_palette}
     */
    default void runLauncherTool(String toolId) {}

    void debugLog(String message);
}
