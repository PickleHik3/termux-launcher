package com.termux.app.controlbar.dock.editor;

import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;

/** What the Dock editor's views need from the launcher beyond the controller's host: apps and the system keyboard. */
public interface DockEditorApps {

    /** An app the sheet offers as an App button. */
    final class App {
        @NonNull public final String packageName;
        @Nullable public final String activity;
        @NonNull public final CharSequence label;
        @Nullable public final Drawable icon;

        public App(@NonNull String packageName, @Nullable String activity, @NonNull CharSequence label,
                   @Nullable Drawable icon) {
            this.packageName = packageName;
            this.activity = activity;
            this.label = label;
            this.icon = icon;
        }
    }

    /** The pinned apps, in the Dock's order: the sheet shows them as icons. */
    @NonNull List<App> pinnedApps();

    /** Every app, by name: "App…" lists them. */
    @NonNull List<App> allApps();

    /**
     * A field of the editor is about to show the system keyboard: the launcher takes its
     * system-ime Hold first ({@code TermuxActivity.onSystemImeRequested()}).
     */
    void onSystemImeRequested();
}
