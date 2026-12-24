package com.termux.app.chrome.wallpaper;

/** What the wallpaper picker asks of whoever hosts it. */
public interface PickerNavigator {
    /** Closes the picker at once, applying nothing. */
    void close();

    /** Done: the pending wallpaper applied, then the picker closed. */
    void done();

    /** Back: up a level inside the picker, else out of it, asking first about a pending choice. */
    void back();

    /**
     * Whether the request this navigator belongs to is still the current one. A build answering
     * for an older request must touch no shared state.
     */
    default boolean isLive() {
        return true;
    }
}
