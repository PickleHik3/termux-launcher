package com.termux.app.controlbar.dock.editor;

import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.model.LauncherAppEntry;

import java.util.List;

/** What the Dock editor's views need from the launcher beyond the controller's host: apps and the system keyboard. */
public interface DockEditorApps {

    /** An app the sheet offers as an App button. */
    final class App {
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
    }

    /**
     * The sheets' glass the editor's bar, cards and Add sheet wear (EditSurfaceLook); null (Terl off)
     * wears the solid sheet fill.
     */
    @Nullable
    default com.termux.app.surfaces.EditSurfaceLook.Glass sheetGlass() {
        return null;
    }

    /** The icon to show for {@code app}, from the launcher's bounded icon store; null when it has none. */
    @Nullable Drawable iconOf(@NonNull App app);

    /** The pinned apps, in the Dock's order: the sheet shows them as icons. */
    @NonNull List<App> pinnedApps();

    /** Every app, by name: "App…" lists them. */
    @NonNull List<App> allApps();

    /**
     * A field of the editor is about to show the system keyboard: the launcher takes its
     * system-ime Hold first ({@code TermuxActivity.onSystemImeRequested()}).
     */
    void onSystemImeRequested();

    /** Whether the launcher owns the system keyboard's insets now: only then do they move the editor. */
    boolean systemImeOwned();

    /** The Dock's own ink: what the editor draws on the Dock's card takes it. */
    int dockInk();
}
