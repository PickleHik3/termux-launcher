package com.termux.app.controlbar;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.icon.AppDeckArt;
import com.termux.app.launcher.icon.AppDeckArtCache;
import com.termux.app.launcher.icon.AppDeckBead;
import com.termux.app.launcher.icon.DockIconCache;
import com.termux.app.launcher.model.LauncherAppEntry;

import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * The App deck's art for Home's pinned apps (control bar refinement, "Icons"): the masked circle
 * and its reflection per app from {@link AppDeckArtCache}, the shared contact shadow and the
 * notification bead. What the cache already holds is taken at once; the rest renders on one idle
 * thread of its own and arrives on the main thread ({@link Sink#onArtArrived}), never rendered on
 * the main thread. Nothing starts until a pinned app carries its catalogue entry.
 */
final class DeckArtFeed {

    /** Art arrived for the apps last set, or the bead or shadow did: the deck is recorded again. */
    interface Sink {
        void onArtArrived();
    }

    @NonNull private final Context mContext;
    @NonNull private final Sink mSink;
    /** The density the art is rendered at: the screen's, times the deck's scale in a tall apps block. */
    private float mDensity;
    @NonNull private List<ControlBarView.PinnedApp> mApps = java.util.Collections.emptyList();
    @NonNull private final Handler mMain = new Handler(Looper.getMainLooper());
    @Nullable private DockIconCache mSource;
    @Nullable private AppDeckArtCache mCache;
    @Nullable private ThreadPoolExecutor mExecutor;
    /** The art held per app, its pixels charged against the art cache's budget. */
    @NonNull private final Held<AppDeckArt> mArt = new Held<>(AppDeckArt::bytes);
    @Nullable private Bitmap mShadow;
    private boolean mShadowAsked;
    @Nullable private AppDeckBead mBead;
    private int mBeadAccent;
    private boolean mBeadAsked;
    /** Bumped by every new set of apps, so art for an older set is dropped on arrival. */
    private int mGeneration;

    DeckArtFeed(@NonNull Context context, float density, @NonNull Sink sink) {
        mContext = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        mDensity = density;
        mSink = sink;
    }

    /** App {@code index}'s art, or null while it renders (or when it has no entry). */
    @Nullable
    AppDeckArt art(int index) {
        return mArt.get(index);
    }

    @Nullable
    Bitmap shadow() {
        return mShadow;
    }

    /** The bead in the accent last asked for, or null while it renders. */
    @Nullable
    AppDeckBead bead() {
        return mBead;
    }

    /** The pinned apps now, in order: held art is taken at once, missing art is rendered off the main thread. */
    void setApps(@NonNull List<ControlBarView.PinnedApp> apps) {
        mApps = apps;
        mGeneration++;
        boolean any = false;
        for (ControlBarView.PinnedApp app : apps) any |= app.entry != null;
        if (!any) {
            mArt.reset(apps.size(), 0);
            return;
        }
        AppDeckArtCache cache = cache();
        // The feed holds no more pixels than the cache may: past that, the apps draw their plain icons.
        mArt.reset(apps.size(), cache.budgetBytes());
        int renders = Math.max(0, cache.budgetBytes() / Math.max(1, AppDeckArtCache.bytesPerApp(mDensity)));
        DockIconCache source = mSource;
        LauncherAppDataProvider provider = LauncherAppDataProvider.peekInstance();
        // A new icon pack keys new renders; what the old one rendered is dropped.
        if (source != null && provider != null && source.setIconPackIdentity(provider.iconPackIdentity())) {
            cache.invalidateAll();
            mShadow = null;
            mShadowAsked = false;
            mBead = null;
            mBeadAsked = false;
        }
        final LauncherAppEntry[] missing = new LauncherAppEntry[apps.size()];
        boolean render = false;
        for (int i = 0; i < apps.size(); i++) {
            LauncherAppEntry entry = apps.get(i).entry;
            if (entry == null) continue;
            AppDeckArt held = cache.peek(entry, mDensity);
            if (held != null) mArt.put(i, held);
            else if (renders > 0) {
                // Only what the budget can hold is rendered, so a long list does not churn the cache.
                missing[i] = entry;
                render = true;
                renders--;
            }
        }
        askShadow();
        if (!render) return;
        final int generation = mGeneration;
        executor().execute(() -> {
            for (int i = 0; i < missing.length; i++) {
                if (missing[i] == null) continue;
                AppDeckArt art = cache.art(missing[i], mDensity);
                if (art == null) continue;
                final int index = i;
                mMain.post(() -> {
                    if (generation != mGeneration) return;
                    if (mArt.put(index, art)) mSink.onArtArrived();
                });
            }
        });
    }

    /**
     * Renders the art at {@code density} from now on ({@link AppDeckLayout.Geometry#iconDensity}):
     * a tall apps block draws bigger icons. Art at the old size is dropped from the cache, so the
     * budget holds one size at a time, and the apps last set, the shadow and the bead are asked
     * again. Nothing happens when the density is unchanged, so a one-line deck holds what it did.
     */
    void setDensity(float density) {
        if (!(density > 0f) || density == mDensity) return;
        mDensity = density;
        if (mCache != null) mCache.invalidateAll();
        mShadow = null;
        mShadowAsked = false;
        mBead = null;
        boolean bead = mBeadAsked;
        mBeadAsked = false;
        setApps(mApps);
        if (bead) askBead(mBeadAccent);
    }

    /** The bead for {@code accent}: rendered off the main thread once per accent. */
    void askBead(int accent) {
        if (mCache == null) return;
        if (mBeadAsked && mBeadAccent == accent) return;
        mBeadAsked = true;
        mBeadAccent = accent;
        AppDeckArtCache cache = mCache;
        executor().execute(() -> {
            AppDeckBead bead = cache.bead(accent, mDensity);
            mMain.post(() -> {
                if (accent != mBeadAccent) return;
                mBead = bead;
                mSink.onArtArrived();
            });
        });
    }

    private void askShadow() {
        if (mShadowAsked || mCache == null) return;
        mShadowAsked = true;
        AppDeckArtCache cache = mCache;
        executor().execute(() -> {
            Bitmap shadow = cache.shadow(mDensity);
            mMain.post(() -> {
                mShadow = shadow;
                mSink.onArtArrived();
            });
        });
    }

    @NonNull
    private AppDeckArtCache cache() {
        AppDeckArtCache cache = mCache;
        if (cache != null) return cache;
        DockIconCache source = new DockIconCache(mContext.getResources(),
            DockIconCache.memoryClassMb(mContext),
            () -> mContext.getPackageManager().getDefaultActivityIcon(),
            new DockIconCache.ArtworkSource() {
                @Nullable @Override
                public android.graphics.drawable.Drawable artwork(@NonNull LauncherAppEntry entry) {
                    return artworkDetailed(entry).drawable;
                }

                @NonNull @Override
                public com.termux.app.launcher.icon.LauncherIconStore.Artwork artworkDetailed(
                        @NonNull LauncherAppEntry entry) {
                    return LauncherAppDataProvider.getInstance(mContext).icons().artworkDetailed(entry);
                }
            });
        mSource = source;
        cache = new AppDeckArtCache(mContext.getResources(), DockIconCache.memoryClassMb(mContext),
            source);
        mCache = cache;
        return cache;
    }

    /**
     * Things held per app index within a byte budget: each is charged by {@code size} (the pixels
     * it really holds), and one that would pass the budget is not held. Main thread only.
     */
    static final class Held<T> {
        @NonNull private final java.util.function.ToIntFunction<T> mSize;
        @NonNull private Object[] mItems = new Object[0];
        private long mBytes;
        private long mBudget;

        Held(@NonNull java.util.function.ToIntFunction<T> size) {
            mSize = size;
        }

        /** Holds nothing, for {@code count} apps, within {@code budgetBytes}. */
        void reset(int count, long budgetBytes) {
            if (mItems.length != count) mItems = new Object[Math.max(0, count)];
            else java.util.Arrays.fill(mItems, null);
            mBytes = 0L;
            mBudget = Math.max(0L, budgetBytes);
        }

        @Nullable
        @SuppressWarnings("unchecked")
        T get(int index) {
            return index >= 0 && index < mItems.length ? (T) mItems[index] : null;
        }

        /** Holds {@code item} for {@code index}: false, holding nothing new, when it is out of range or past the budget. */
        @SuppressWarnings("unchecked")
        boolean put(int index, @NonNull T item) {
            if (index < 0 || index >= mItems.length) return false;
            T old = (T) mItems[index];
            long freed = old == null ? 0L : mSize.applyAsInt(old);
            long bytes = mBytes - freed + mSize.applyAsInt(item);
            if (bytes > mBudget) return false;
            mItems[index] = item;
            mBytes = bytes;
            return true;
        }

        /** The bytes held now. */
        long bytes() {
            return mBytes;
        }
    }

    /** Runs {@code work} on the deck's art thread: other Dock art that must not load on the main thread. */
    void execute(@NonNull Runnable work) {
        executor().execute(work);
    }

    /** One low-priority thread that ends when idle: the deck's renders are few and rare. */
    @NonNull
    private ThreadPoolExecutor executor() {
        ThreadPoolExecutor executor = mExecutor;
        if (executor != null) return executor;
        executor = new ThreadPoolExecutor(1, 1, 5L, TimeUnit.SECONDS, new LinkedBlockingQueue<>(),
            runnable -> {
                Thread thread = new Thread(() -> {
                    Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                    runnable.run();
                }, "ControlBarDeckArt");
                thread.setDaemon(true);
                return thread;
            });
        executor.allowCoreThreadTimeOut(true);
        mExecutor = executor;
        return executor;
    }
}
