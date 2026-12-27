package com.termux.app.assistant;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.notifications.LauncherNotificationBadgeStore;

import java.util.concurrent.Executor;

/** Counts what came since the last summary, off the main thread, while the page shows. */
final class AssistantMissedOffer {

    /** One notification is as quickly read as its summary. */
    static final int LEAST = 2;
    /** Several changes in a row, such as a download's progress, are one count. */
    private static final long AFTER_MS = 400L;

    private final AssistantMissedSource source;
    private final Executor io;
    private final Runnable counted;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable count = this::count;
    private final LauncherNotificationBadgeStore.Listener changed = packages -> soon();
    private boolean shown;
    @Nullable private AssistantMissed.Picked fresh;

    /** @param counted hears each count, on the main thread */
    AssistantMissedOffer(@NonNull AssistantMissedSource source, @NonNull Executor io, @NonNull Runnable counted) {
        this.source = source;
        this.io = io;
        this.counted = counted;
    }

    /** What to offer, as last counted; null for nothing. */
    @Nullable
    @MainThread
    AssistantMissed.Picked fresh() {
        return fresh;
    }

    void onShown() {
        shown = true;
        LauncherNotificationBadgeStore.addListener(changed);
        source.onTold(count);
        count();
    }

    void onHidden() {
        shown = false;
        LauncherNotificationBadgeStore.removeListener(changed);
        source.onTold(null);
        main.removeCallbacks(count);
    }

    /** Any thread. */
    private void soon() {
        main.removeCallbacks(count);
        main.postDelayed(count, AFTER_MS);
    }

    @MainThread
    private void count() {
        main.removeCallbacks(count);
        if (!shown) return;
        io.execute(() -> {
            AssistantMissed.Picked found = source.access() ? source.read(false) : null;
            main.post(() -> {
                fresh = found != null && found.count >= LEAST ? found : null;
                if (shown) counted.run();
            });
        });
    }
}
