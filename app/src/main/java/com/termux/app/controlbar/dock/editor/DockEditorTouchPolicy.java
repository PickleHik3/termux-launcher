package com.termux.app.controlbar.dock.editor;

/**
 * Who may claim a touch stream ahead of the views. While the Dock editor is open its full-screen
 * overlay is the page's top surface, so the chrome under it (the thin status row, the page bar,
 * the Home pill, the surface long-press, the dock seam) claims nothing; popups and the notice
 * pill, which sit in higher layers, are decided before this is asked.
 */
public final class DockEditorTouchPolicy {

    private DockEditorTouchPolicy() {}

    /** Whether chrome under the editor's overlay may claim a stream. */
    public static boolean underlyingChromeMayClaim(boolean dockEditorStaged) {
        return !dockEditorStaged;
    }
}
