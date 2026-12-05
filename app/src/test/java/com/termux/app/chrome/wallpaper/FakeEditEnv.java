package com.termux.app.chrome.wallpaper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.util.ArrayDeque;

/**
 * {@link EditWallpaper}'s process for a test: the worker and the main thread as two queues the
 * test runs by hand, the tried photos' folder under {@code root}, and the Lock slot as the test
 * sets it.
 */
final class FakeEditEnv implements EditWallpaper.Env {

    final ArrayDeque<Runnable> worker = new ArrayDeque<>();
    final ArrayDeque<Runnable> main = new ArrayDeque<>();
    @NonNull private final File mRoot;
    WallpaperSlots.Choice lock = WallpaperSlots.Choice.sameAsHome();
    /** The current managed photo's kept original; null when none. */
    @Nullable File kept;
    int photoChosen;

    FakeEditEnv(@NonNull File root) {
        mRoot = root;
    }

    @Override public void onWorker(@NonNull Runnable task) {
        worker.add(task);
    }

    @Override public void onMain(@NonNull Runnable task) {
        main.add(task);
    }

    @Nullable @Override public File keptOriginal() {
        return kept;
    }

    @NonNull @Override public File candidateDir() {
        return new File(mRoot, "candidates");
    }

    @NonNull @Override public WallpaperSlotPlan.Inputs inputs() {
        return new WallpaperSlotPlan.Inputs(lock);
    }

    @Override public void photoChosen() {
        photoChosen++;
    }

    @Override public boolean recoverAfterProcessDeath() {
        return false;
    }

    /** Runs the worker's queue only, as a worker running ahead of the main thread would. */
    void runWorker() {
        while (!worker.isEmpty()) worker.poll().run();
    }

    /** Runs both queues until neither has work. */
    void drain() {
        while (!worker.isEmpty() || !main.isEmpty()) {
            while (!worker.isEmpty()) worker.poll().run();
            while (!main.isEmpty()) main.poll().run();
        }
    }

    /** How many tried photos' copies (and records) are on disk. */
    int copies() {
        String[] names = candidateDir().list();
        return names == null ? 0 : names.length;
    }
}
