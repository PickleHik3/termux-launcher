package com.termux.app.launcher.widget;

/**
 * Whether an empty Home page's text (the notice that the device has no widgets) shows. What lies over Home is
 * see-through: a Home float's terminal has no body of its own, and the app drawer and the command
 * palette are tinted glass, and so are the editor's sheets and Overview. A hint left drawn under any of them reads through it as if it were
 * the overlay's own text, so it steps out while one is up and comes back when Home is bare again.
 * A Home with a widget behind the subject is not empty either: the hint stays out while one stands there.
 */
public final class WidgetEmptyHintPolicy {

    private WidgetEmptyHintPolicy() {}

    /**
     * @param floatOnPage a Home float shows on the page in view (minimised ones are chips in the
     *     bar and do not count)
     * @param drawerUp the app drawer's plane is engaged: open, or on its way in or out
     * @param paletteUp the command palette is open
     * @param editorUp an editor is open over Home (edit mode, or the Appearance editor and its sheets)
     * @param overviewUp Overview is open
     * @param behindWidgetUp a widget stands behind the Layered photo's subject
     */
    public static boolean shown(boolean floatOnPage, boolean drawerUp, boolean paletteUp,
                                 boolean editorUp, boolean overviewUp, boolean behindWidgetUp) {
        return !floatOnPage && !drawerUp && !paletteUp && !editorUp && !overviewUp
            && !behindWidgetUp;
    }
}
