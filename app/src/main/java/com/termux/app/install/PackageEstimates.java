package com.termux.app.install;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The sizes worked out so far, by the packages they are for, shared by the pages that show one. One
 * is worked out at a time; a page asks again when told, so of picks changed quickly only the last
 * is still wanted. Main thread.
 */
@MainThread
public final class PackageEstimates {

    /** Works one out; off the main thread. Tests replace it. */
    @VisibleForTesting
    public interface Source {
        @NonNull PackageEstimate of(@NonNull Context app, @NonNull List<String> packages);
    }

    @VisibleForTesting public static Source source = PackageEstimate::of;

    private static final PackageEstimates SHARED = new PackageEstimates();

    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final Map<List<String>, PackageEstimate> mKnown = new HashMap<>();
    private final List<Runnable> mWatchers = new ArrayList<>();
    /** When the answers that may change by themselves (offline, unknown) came, by their packages. */
    private final Map<List<String>, Long> mUnsureAt = new HashMap<>();
    /** How long one of those stands: a page redrawn with it must not ask at once again. */
    private static final long UNSURE_MS = 10_000L;
    private boolean mWorking;
    /** Moves when what is installed may have changed: a size worked out before that is not kept. */
    private int mAge;

    private PackageEstimates() {}

    @NonNull
    public static PackageEstimates get() {
        return SHARED;
    }

    /** {@code watcher} runs each time a size is worked out, until {@link #unwatch}. */
    public void watch(@NonNull Runnable watcher) {
        if (!mWatchers.contains(watcher)) mWatchers.add(watcher);
    }

    public void unwatch(@NonNull Runnable watcher) {
        mWatchers.remove(watcher);
    }

    /** Something may have been installed, or the network come back, since. */
    public void forget() {
        mKnown.clear();
        mUnsureAt.clear();
        mAge++;
    }

    /** The size of {@code packages}, or null while it is worked out, which this starts. */
    @Nullable
    public PackageEstimate of(@NonNull Context context, @NonNull List<String> packages) {
        PackageEstimate known = mKnown.get(packages);
        Long unsureAt = known == null ? null : mUnsureAt.get(packages);
        if (unsureAt != null && SystemClock.elapsedRealtime() - unsureAt > UNSURE_MS) known = null;
        if (known != null || mWorking) return known;
        mWorking = true;
        int age = mAge;
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        List<String> asked = new ArrayList<>(packages);
        Thread thread = new Thread(() -> {
            PackageEstimate found = source.of(app, asked);
            mMain.post(() -> {
                mWorking = false;
                if (age == mAge) {
                    mKnown.put(asked, found);
                    if (found.state == PackageEstimate.State.OFFLINE || found.state == PackageEstimate.State.UNKNOWN)
                        mUnsureAt.put(asked, SystemClock.elapsedRealtime());
                    else mUnsureAt.remove(asked);
                }
                for (Runnable watcher : new ArrayList<>(mWatchers)) watcher.run();
            });
        }, "package-estimate");
        thread.setDaemon(true);
        thread.start();
        return null;
    }
}
