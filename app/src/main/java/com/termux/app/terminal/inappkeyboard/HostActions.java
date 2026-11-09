package com.termux.app.terminal.inappkeyboard;

/** Activity-owned actions that do not belong in terminal input dispatch. */
public interface HostActions {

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

    /**
     * The held space bar's places dock. The keyboard reports the fill, asks for the dock when the
     * hold is full and then forwards the finger that held the bar, in screen pixels, until it
     * comes up; the host owns the dock and what choosing a cell does.
     */
    default boolean placesReducedMotion() { return false; }

    /** The colour the space bar's fill grows in: the place on screen's own. 0 for the keyboard's. */
    default int placesAccent() { return 0; }

    /** One of the three rising ticks while the space bar fills, [step] 0 to 2. */
    default void placesFillTick(int step) {}

    /** The hold is full: put the dock up. True once it is; false leaves an ordinary press. */
    default boolean openPlacesDock() { return false; }

    default void placesHandoffMove(float rawX, float rawY) {}

    default void placesHandoffUp(float rawX, float rawY) {}

    default void placesHandoffCancel() {}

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
