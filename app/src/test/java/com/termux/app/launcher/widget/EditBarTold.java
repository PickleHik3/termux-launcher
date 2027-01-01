package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;

import androidx.annotation.NonNull;

/**
 * The edit bar as it stands on screen: it asks the pane when it is told that something moved, and shows that until it is
 * told again. A test asks after every step whether it would show what is so now.
 */
final class EditBarTold {
    private final WidgetPaneView pane;
    private String shown;

    EditBarTold(@NonNull WidgetPaneView pane) {
        this.pane = pane;
        shown = now();
        pane.setWidgetEditWatcher(() -> shown = now());
    }

    private String now() {
        return "widget " + pane.widgetEditSelection() + ", settings " + pane.widgetEditSelectionHasSettings()
            + ", changes " + pane.widgetEditChanges();
    }

    void showsWhatIsSo(@NonNull String after) { assertEquals(after + ": the edit bar", now(), shown); }
}
