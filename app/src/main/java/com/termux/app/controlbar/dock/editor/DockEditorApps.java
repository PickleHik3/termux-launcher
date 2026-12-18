package com.termux.app.controlbar.dock.editor;

import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.model.LauncherAppEntry;

import java.util.List;

/** What the Dock editor's views need from the launcher beyond the controller's host: apps and the system keyboard. */
public interface DockEditorApps {

    /** An app the sheet offers as an App button. */
    final class App implements DockAppSearch.Named {
        @NonNull public final String packageName;
        @Nullable public final String activity;
        @NonNull public final CharSequence label;
        @NonNull public final LauncherAppEntry entry;

        public App(@NonNull LauncherAppEntry entry) {
            this.entry = entry;
            this.packageName = entry.appRef.packageName;
            this.activity = entry.appRef.activityName;
            this.label = entry.label;
        }

        @NonNull @Override public String label() { return label.toString(); }

        @NonNull @Override public String packageName() { return packageName; }
    }

    /** The icon to show for {@code app}, from the launcher's bounded icon store; null when it has none. */
    @Nullable Drawable iconOf(@NonNull App app);

    /** The pinned apps, in the Dock's order: the sheet shows them as icons. */
    @NonNull List<App> pinnedApps();

    /** Every app, by name: "App…" lists them. */
    @NonNull List<App> allApps();

    /**
     * A text field of an editor card took the focus ({@code focused}): the system keyboard comes
     * up for it through the launcher's one hand-off, the in-app keyboard stepping aside. Lost: the
     * keyboard goes back once no text field holds the focus.
     */
    void fieldFocus(@NonNull android.view.View field, boolean focused);

    /** Whether the launcher owns the system keyboard's insets now: only then do they move the editor. */
    boolean systemImeOwned();

    /** The Dock's own ink: what the editor draws on the Dock's card takes it. */
    int dockInk();
}
