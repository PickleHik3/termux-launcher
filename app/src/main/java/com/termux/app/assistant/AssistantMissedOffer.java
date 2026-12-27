package com.termux.app.assistant;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.notifications.LauncherNotificationBadgeStore;

import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;

/** Counts what came since the last summary, off the main thread, while the empty chat shows. */
final class AssistantMissedOffer {

    /** One notification is as quickly read as its summary. */
    static final int LEAST = 2;
    /** Several changes in a row, such as a download's progress, are one count. */
    private static final long AFTER_MS = 400L;

    /** Hears the count on the main thread; null while there is nothing to offer. */
    interface Sink {
        @MainThread
        void onCounted(@Nullable AssistantMissed.Picked fresh);
    }

    private final AssistantMissedSource source;
    private final Executor io;
    private final BooleanSupplier wanted;
    private final Sink sink;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable count = this::count;
    private final LauncherNotificationBadgeStore.Listener changed = packages -> refresh();
    private boolean shown;

    AssistantMissedOffer(@NonNull AssistantMissedSource source, @NonNull Executor io, @NonNull BooleanSupplier wanted,
                         @NonNull Sink sink) {
        this.source = source;
        this.io = io;
        this.wanted = wanted;
        this.sink = sink;
    }

    void onShown() {
        shown = true;
        LauncherNotificationBadgeStore.addListener(changed);
        count();
    }

    void onHidden() {
        shown = false;
        LauncherNotificationBadgeStore.removeListener(changed);
        main.removeCallbacks(count);
    }

    /** Any thread. */
    void refresh() {
        main.removeCallbacks(count);
        main.postDelayed(count, AFTER_MS);
    }

    private void count() {
        main.removeCallbacks(count);
        if (!shown || !wanted.getAsBoolean()) return;
        io.execute(() -> {
            AssistantMissed.Picked fresh = source.access() ? source.read(source.toldMs()) : null;
            boolean offers = fresh != null && fresh.count >= LEAST;
            main.post(() -> {
                if (shown) sink.onCounted(offers ? fresh : null);
            });
        });
    }
}
