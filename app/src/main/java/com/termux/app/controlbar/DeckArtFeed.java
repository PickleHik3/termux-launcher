package com.termux.app.controlbar;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.icon.AppDeckArt;
import com.termux.app.launcher.icon.AppDeckArtCache;
import com.termux.app.launcher.icon.AppDeckBead;
import com.termux.app.launcher.icon.DockIconCache;
import com.termux.app.launcher.model.LauncherAppEntry;

import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * The App deck's art for Home's pinned apps (control bar refinement, "Icons"): the masked circle
 * and its reflection per app from {@link AppDeckArtCache}, the shared contact shadow and the
 * notification bead. What the cache already holds is taken at once; the rest renders on one idle
 * thread of its own and arrives on the main thread ({@link Sink#onArtArrived}), never rendered on
 * the main thread. Nothing starts until a pinned app carries its catalogue entry.
 *
 * <p>Every job carries the generation it was asked for: a new set of apps or a new size makes it
 * obsolete, and obsolete work neither renders nor publishes (art, shadow or bead). Held art is
 * charged against the budget before any miss is asked for, so a feed the cache already fills
 * renders nothing.
 */
final class DeckArtFeed {

    /** Art arrived for the apps last set, or the bead or shadow did: the deck is recorded again. */
    interface Sink {
        void onArtArrived();
    }

    /** What the feed renders from: the deck's art cache ({@link AppDeckArtCache}), or a test's stand-in. */
    interface Renders {
        /** Held art for {@code entry} at {@code density}; never renders. Main thread. */
        @Nullable AppDeckArt peek(@NonNull LauncherAppEntry entry, float density);

        /** The art for {@code entry} at {@code density}, rendered when not held. Art thread. */
        @Nullable AppDeckArt art(@NonNull LauncherAppEntry entry, float density);

        /** The shared contact shadow at {@code density}. Art thread. */
        @Nullable Bitmap shadow(float density);

        /** The bead in {@code accent} at {@code density}. Art thread. */
        @Nullable AppDeckBead bead(int accent, float density);

        /** The bytes the feed may hold. */
        int budgetBytes();

        /** What one app's art takes at {@code density}. */
        int bytesPerApp(float density);

        /** Drops everything rendered; only art at {@code density} is held from now on. */
        void invalidateAll(float density);

        /** Whether the icon pack changed since last asked: what the old one rendered no longer fits. */
        boolean iconPackChanged();
    }

    @Nullable private final Context mContext;
    @NonNull private final Sink mSink;
    /** The density the art is rendered at: the screen's, times the deck's Icon size. */
    private float mDensity;
    @NonNull private List<ControlBarView.PinnedApp> mApps = java.util.Collections.emptyList();
    @NonNull private final Handler mMain = new Handler(Looper.getMainLooper());
    @NonNull private final Executor mPost;
    @Nullable private Renders mRenders;
    @Nullable private Executor mWork;
    @Nullable private ThreadPoolExecutor mExecutor;
    /** The art held per app, its pixels charged against the art cache's budget. */
    @NonNull private final Held<AppDeckArt> mArt = new Held<>(AppDeckArt::bytes);
    /** The art at the size before, per app, while the new size's renders: let go as each arrives, all of it at the end. */
    @NonNull private AppDeckArt[] mBefore = NONE;
    private static final AppDeckArt[] NONE = new AppDeckArt[0];
    @Nullable private Bitmap mShadow;
    private boolean mShadowAsked;
    @Nullable private AppDeckBead mBead;
    private int mBeadAccent;
    private boolean mBeadAsked;
    /** Bumped by every new set of apps (and so every new size): art jobs of an older one stop and drop. */
    private volatile int mGeneration;
    /** Bumped by every new size: a shadow or bead job of an older size stops and drops. */
    private volatile int mSize;

    DeckArtFeed(@NonNull Context context, float density, @NonNull Sink sink) {
        mContext = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        mDensity = density;
        mSink = sink;
        mPost = mMain::post;
    }

    /** A feed over {@code renders}, its work run by {@code work} and its arrivals by {@code post}: for a test. */
    @VisibleForTesting
    DeckArtFeed(float density, @NonNull Sink sink, @NonNull Renders renders, @NonNull Executor work,
                @NonNull Executor post) {
        mContext = null;
        mDensity = density;
        mSink = sink;
        mRenders = renders;
        mWork = work;
        mPost = post;
    }

    /**
     * App {@code index}'s art, or null while it renders (or when it has no entry). While a new size
     * renders, its art at the size before: the deck draws it to the new one.
     */
    @Nullable
    AppDeckArt art(int index) {
        AppDeckArt art = mArt.get(index);
        return art == null && index < mBefore.length ? mBefore[index] : art;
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

    /** How many apps the feed renders art for, for tests. */
    @androidx.annotation.VisibleForTesting
    int appCount() {
        return mApps.size();
    }

    /** The pinned apps now, in order: held art is taken at once, missing art is rendered off the main thread. */
    void setApps(@NonNull List<ControlBarView.PinnedApp> apps) {
        mBefore = NONE;
        feed(apps);
    }

    private void feed(@NonNull List<ControlBarView.PinnedApp> apps) {
        mApps = apps;
        final int generation = ++mGeneration;
        boolean any = false;
        for (ControlBarView.PinnedApp app : apps) any |= app.entry != null;
        if (!any) {
            mArt.reset(apps.size(), 0);
            return;
        }
        Renders renders = renders();
        // The feed holds no more pixels than the cache may: past that, the apps draw their plain icons.
        mArt.reset(apps.size(), renders.budgetBytes());
        // A new icon pack keys new renders; what the old one rendered is dropped.
        if (renders.iconPackChanged()) {
            renders.invalidateAll(mDensity);
            // Jobs asked under the old pack stop and drop, as for a new size.
            mSize++;
            mBefore = NONE;
            mShadow = null;
            mShadowAsked = false;
            mBead = null;
            mBeadAsked = false;
        }
        final float density = mDensity;
        // Held art first, all of it charged, so only the room left is rendered: a warm full feed renders nothing.
        for (int i = 0; i < apps.size(); i++) {
            LauncherAppEntry entry = apps.get(i).entry;
            if (entry == null) continue;
            AppDeckArt held = renders.peek(entry, density);
            if (held != null) mArt.put(i, held);
        }
        long room = mArt.budget() - mArt.bytes();
        long left = room / Math.max(1, renders.bytesPerApp(density));
        final LauncherAppEntry[] missing = new LauncherAppEntry[apps.size()];
        boolean render = false;
        for (int i = 0; i < apps.size() && left > 0; i++) {
            LauncherAppEntry entry = apps.get(i).entry;
            if (entry == null || mArt.get(i) != null) continue;
            missing[i] = entry;
            render = true;
            left--;
        }
        askShadow();
        if (!render) {
            mBefore = NONE;
            return;
        }
        work().execute(() -> {
            for (int i = 0; i < missing.length; i++) {
                if (missing[i] == null) continue;
                // A newer set of apps or a new size: what is left here is not drawn any more.
                if (generation != mGeneration) return;
                AppDeckArt art = renders.art(missing[i], density);
                if (art == null) continue;
                final int index = i;
                mPost.execute(() -> {
                    if (generation != mGeneration) return;
                    if (index < mBefore.length) mBefore[index] = null;
                    if (mArt.put(index, art)) mSink.onArtArrived();
                });
            }
            mPost.execute(() -> {
                if (generation != mGeneration || mBefore.length == 0) return;
                // An app past the budget, or one that could not be drawn, shows its plain icon now.
                mBefore = NONE;
                mSink.onArtArrived();
            });
        });
    }

    /** Whether the size the art is drawn at stays as it is: the deck is placed for a picture of itself. */
    private boolean mDensityHeld;

    void holdDensity(boolean held) {
        mDensityHeld = held;
    }

    /**
     * Renders the art at {@code density} from now on ({@link AppDeckLayout.Geometry#iconDensity}):
     * the Icon size or a tall apps block draws other icons. Art at the old size is dropped from the
     * cache and shows only until the new one's arrives, so the budget holds one size at rest, work
     * asked at the old size stops and publishes nothing, and the apps last set, the shadow and the
     * bead are asked again. Nothing happens when the density is unchanged, so a one-line deck holds
     * what it did.
     */
    void setDensity(float density) {
        if (mDensityHeld) return;
        if (!(density > 0f) || density == mDensity) return;
        mDensity = density;
        mSize++;
        if (mRenders != null) mRenders.invalidateAll(density);
        mShadowAsked = false;
        mBead = null;
        boolean bead = mBeadAsked;
        mBeadAsked = false;
        AppDeckArt[] before = new AppDeckArt[mApps.size()];
        for (int i = 0; i < before.length; i++) before[i] = art(i);
        mBefore = before;
        feed(mApps);
        if (bead) askBead(mBeadAccent);
    }

    /** Holds no app and drops everything rendered: nothing shows this feed's art until apps are set again. */
    void release() {
        if (mApps.isEmpty()) return;
        setApps(java.util.Collections.emptyList());
        mSize++;
        if (mRenders != null) mRenders.invalidateAll(mDensity);
        mShadow = null;
        mShadowAsked = false;
        mBead = null;
        mBeadAsked = false;
    }

    /** The bead for {@code accent}: rendered off the main thread once per accent and size. */
    void askBead(int accent) {
        Renders renders = mRenders;
        if (renders == null) return;
        if (mBeadAsked && mBeadAccent == accent) return;
        mBeadAsked = true;
        mBeadAccent = accent;
        final float density = mDensity;
        final int size = mSize;
        work().execute(() -> {
            if (size != mSize) return;
            AppDeckBead bead = renders.bead(accent, density);
            mPost.execute(() -> {
                if (size != mSize || accent != mBeadAccent) return;
                mBead = bead;
                mSink.onArtArrived();
            });
        });
    }

    private void askShadow() {
        Renders renders = mRenders;
        if (mShadowAsked || renders == null) return;
        mShadowAsked = true;
        final float density = mDensity;
        final int size = mSize;
        work().execute(() -> {
            if (size != mSize) return;
            Bitmap shadow = renders.shadow(density);
            mPost.execute(() -> {
                if (size != mSize) return;
                mShadow = shadow;
                mSink.onArtArrived();
            });
        });
    }

    @NonNull
    private Renders renders() {
        Renders renders = mRenders;
        if (renders != null) return renders;
        Context context = mContext;
        DockIconCache source = new DockIconCache(context.getResources(),
            DockIconCache.memoryClassMb(context),
            () -> context.getPackageManager().getDefaultActivityIcon(),
            new DockIconCache.ArtworkSource() {
                @Nullable @Override
                public android.graphics.drawable.Drawable artwork(@NonNull LauncherAppEntry entry) {
                    return artworkDetailed(entry).drawable;
                }

                @NonNull @Override
                public com.termux.app.launcher.icon.LauncherIconStore.Artwork artworkDetailed(
                        @NonNull LauncherAppEntry entry) {
                    return LauncherAppDataProvider.getInstance(context).icons().artworkDetailed(entry);
                }
            });
        AppDeckArtCache cache = new AppDeckArtCache(context.getResources(), DockIconCache.memoryClassMb(context),
            source);
        renders = new Renders() {
            @Nullable @Override public AppDeckArt peek(@NonNull LauncherAppEntry entry, float density) {
                return cache.peek(entry, density);
            }

            @Nullable @Override public AppDeckArt art(@NonNull LauncherAppEntry entry, float density) {
                return cache.art(entry, density);
            }

            @Nullable @Override public Bitmap shadow(float density) {
                return cache.shadow(density);
            }

            @Nullable @Override public AppDeckBead bead(int accent, float density) {
                return cache.bead(accent, density);
            }

            @Override public int budgetBytes() {
                return cache.budgetBytes();
            }

            @Override public int bytesPerApp(float density) {
                return AppDeckArtCache.bytesPerApp(density, context.getResources().getDisplayMetrics().density);
            }

            @Override public void invalidateAll(float density) {
                cache.invalidateAll(density);
            }

            @Override public boolean iconPackChanged() {
                LauncherAppDataProvider provider = LauncherAppDataProvider.peekInstance();
                return provider != null && source.setIconPackIdentity(provider.iconPackIdentity());
            }
        };
        mRenders = renders;
        return renders;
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

        /** The bytes it may hold. */
        long budget() {
            return mBudget;
        }
    }

    /** Runs {@code work} on the deck's art thread: other Dock art that must not load on the main thread. */
    void execute(@NonNull Runnable work) {
        work().execute(work);
    }

    @NonNull
    private Executor work() {
        Executor work = mWork;
        return work != null ? work : executor();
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
