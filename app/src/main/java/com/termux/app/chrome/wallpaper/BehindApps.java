package com.termux.app.chrome.wallpaper;

import android.appwidget.AppWidgetProviderInfo;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.widget.BehindAppWidgets;

/**
 * The app widgets behind a Layered photo's subject, as Depth effects' edit uses them (ADR 0064):
 * adding one through the system's screens, its name, its own settings, and letting go of those
 * an edit added and never kept. Main thread.
 */
public interface BehindApps {

    /**
     * Starts adding {@code info}'s widget; {@code done} hears how it ended, possibly before this
     * returns. False when nothing was started.
     */
    @MainThread
    boolean begin(@NonNull AppWidgetProviderInfo info, @NonNull BehindAppWidgets.Added done);

    /** The provider of {@code appWidgetId} now, or null when it is not bound. */
    @Nullable
    AppWidgetProviderInfo infoOf(int appWidgetId);

    /** Whether {@code appWidgetId}'s provider offers its settings again once placed. */
    boolean canReconfigure(int appWidgetId);

    /** Opens {@code appWidgetId}'s own settings. */
    @MainThread
    void reconfigure(int appWidgetId);

    /**
     * Lets go of every app widget bound behind the subject but those {@code standing} name (the
     * stored look's and an open edit's; nulls and the launcher's own widgets are skipped).
     */
    @MainThread
    void keepOnly(@Nullable BehindWidget... standing);
}
