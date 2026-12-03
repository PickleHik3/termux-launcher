package com.termux.app.controlbar;

import android.content.ComponentCallbacks2;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockItem;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

/**
 * App buttons' icons (ADR 0051): held only for the App buttons the Dock has placed now, so a row
 * not shown (the other keyboard state's, a rail's) keeps no pixels, and given back on a trim. The
 * pixels belong to the launcher's icon store ({@code LauncherIconStore}, its byte budget); what is
 * held here is an own drawable over the store's artwork (its bounds and alpha are the Dock's), and
 * dropping it leaves the store's budget the only owner.
 *
 * <p>An icon the store holds is taken at once; a miss loads on the worker (the pinned apps' art
 * thread) and is published on the main thread, the button drawn without its icon until then.
 * Icons that do not resolve yet (the apps' catalogue not loaded on a cold start) are read again
 * once it has loaded, asked once per set. Once given back on a trim nothing is read again, by a
 * late load, the catalogue or an artwork change, until the Dock is shown ({@link #shown}).</p>
 */
final class DockButtonArt {

    /** Where App buttons' icons come from: the launcher's icon store. */
    interface Source {
        /** The package's launcher icon, loading it on a miss; runs on the worker. Null for none. */
        @Nullable Drawable icon(@NonNull String packageName);

        /** The package's icon if the store holds it now, never loading; runs on the main thread. */
        @Nullable
        default Drawable held(@NonNull String packageName) {
            return null;
        }

        /** The app's name, as a screen reader says it; null when it is not known. */
        @Nullable
        default CharSequence label(@NonNull String packageName) {
            return null;
        }
    }

    /** Runs work once the apps' catalogue has loaded (at once when it has). */
    interface Catalogue {
        void whenLoaded(@NonNull Runnable work);
    }

    @NonNull private final Resources mResources;
    @NonNull private final Runnable mChanged;
    @NonNull private Executor mWorker;
    @NonNull private Executor mMain;
    @Nullable private Source mSource;
    @Nullable private Catalogue mCatalogue;
    /** The packages of the App buttons placed now, in order, no repeats. */
    @NonNull private final List<String> mWanted = new ArrayList<>();
    /** Scratch for {@link #want}, kept so placing allocates no list. */
    @NonNull private final List<String> mScratch = new ArrayList<>();
    @NonNull private final Map<String, Drawable> mIcons = new HashMap<>();
    /** Packages loading on the worker for the generation now. */
    @NonNull private final List<String> mLoading = new ArrayList<>();
    /** The icons were given back on a trim; nothing is read until the Dock is shown. */
    private boolean mReleased;
    /** The catalogue was asked to tell its load for the packages wanted now. */
    private boolean mCatalogueAsked;
    /** Bumped by every new set, source, refresh or release: a load for an older one is dropped. */
    private int mGeneration;

    /**
     * {@code changed} runs when the icons held changed: the rows are drawn again. Misses load on
     * {@code worker} and are published through {@code main}.
     */
    DockButtonArt(@NonNull Resources resources, @NonNull Executor worker, @NonNull Executor main,
                  @NonNull Runnable changed) {
        mResources = resources;
        mWorker = worker;
        mMain = main;
        mChanged = changed;
    }

    /** Tests: where misses load and where they are published. */
    void setExecutors(@NonNull Executor worker, @NonNull Executor main) {
        mWorker = worker;
        mMain = main;
    }

    /** Where the icons come from and the catalogue they resolve against; the icons are read again. */
    void setSource(@Nullable Source source, @Nullable Catalogue catalogue) {
        mSource = source;
        mCatalogue = catalogue;
        refresh();
    }

    /**
     * The App buttons placed now: whether the packages they want differ from those held (or were
     * given back), so the caller reads them ({@link #resolve}) once it is out of its layout pass.
     */
    boolean want(@NonNull List<DockItem> placed) {
        mScratch.clear();
        for (int i = 0; i < placed.size(); i++) {
            DockItem item = placed.get(i);
            if (item.isBlock() || item.button().tap().kind() != DockAct.Kind.APP) continue;
            String pkg = item.button().tap().packageName();
            if (!mScratch.contains(pkg)) mScratch.add(pkg);
        }
        if (mScratch.equals(mWanted) && !mReleased) return false;
        mWanted.clear();
        mWanted.addAll(mScratch);
        mCatalogueAsked = false;
        newGeneration();
        return true;
    }

    private void newGeneration() {
        mGeneration++;
        mLoading.clear();
    }

    /**
     * Reads the icons of the packages wanted: keeps those held, drops those no longer placed,
     * takes those the store holds and loads the rest on the worker. Does nothing while given back.
     */
    void resolve() {
        if (mReleased) return;
        boolean changed = false;
        java.util.Iterator<Map.Entry<String, Drawable>> held = mIcons.entrySet().iterator();
        while (held.hasNext()) {
            if (!mWanted.contains(held.next().getKey())) {
                held.remove();
                changed = true;
            }
        }
        final Source source = mSource;
        List<String> load = null;
        for (String pkg : mWanted) {
            if (mIcons.containsKey(pkg) || mLoading.contains(pkg)) continue;
            Drawable icon = source == null ? null : ownOf(safeHeld(source, pkg));
            if (icon != null) {
                mIcons.put(pkg, icon);
                changed = true;
            } else if (source != null) {
                if (load == null) load = new ArrayList<>();
                load.add(pkg);
            }
        }
        if (load != null) {
            mLoading.addAll(load);
            final List<String> packages = load;
            final int generation = mGeneration;
            mWorker.execute(() -> {
                final Drawable[] icons = new Drawable[packages.size()];
                for (int i = 0; i < icons.length; i++) icons[i] = safeIcon(source, packages.get(i));
                mMain.execute(() -> loaded(generation, packages, icons));
            });
        }
        if (changed) mChanged.run();
    }

    /** A load landed on the main thread: kept unless the set, source or release moved on since. */
    private void loaded(int generation, @NonNull List<String> packages, @NonNull Drawable[] icons) {
        if (generation != mGeneration || mReleased) return;
        boolean changed = false;
        boolean missing = false;
        for (int i = 0; i < icons.length; i++) {
            String pkg = packages.get(i);
            mLoading.remove(pkg);
            if (!mWanted.contains(pkg) || mIcons.containsKey(pkg)) continue;
            Drawable icon = ownOf(icons[i]);
            if (icon == null) {
                missing = true;
                continue;
            }
            mIcons.put(pkg, icon);
            changed = true;
        }
        Catalogue catalogue = mCatalogue;
        if (missing && catalogue != null && !mCatalogueAsked) {
            mCatalogueAsked = true;
            catalogue.whenLoaded(this::resolve);
        }
        if (changed) mChanged.run();
    }

    /** The artwork changed (an icon pack, an app updated): every icon is read again, unless given back. */
    void refresh() {
        boolean had = !mIcons.isEmpty();
        mIcons.clear();
        mCatalogueAsked = false;
        newGeneration();
        if (had) mChanged.run();
        resolve();
    }

    /**
     * Memory is short at {@code level}: from the UI hidden on, the icons are given back (nothing
     * here is on screen) and read again when the Dock is shown ({@link #shown}).
     */
    void trim(int level) {
        if (!releasesAt(level)) return;
        release();
    }

    /** Whether a trim at {@code level} gives the icons back: the UI hidden, or worse. */
    static boolean releasesAt(int level) {
        return level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN;
    }

    /** Gives every icon back; nothing is read again until {@link #shown}. */
    void release() {
        boolean had = !mIcons.isEmpty();
        mIcons.clear();
        mReleased = true;
        mCatalogueAsked = false;
        newGeneration();
        if (had) mChanged.run();
    }

    /** The Dock is shown again: icons given back are read again. Whether there was anything to do. */
    boolean shown() {
        if (!mReleased) return false;
        mReleased = false;
        resolve();
        return true;
    }

    /** The icon held for {@code packageName}; null for none. A map read, for drawing. */
    @Nullable
    Drawable icon(@NonNull String packageName) {
        return mIcons.get(packageName);
    }

    /** The app's name for {@code packageName} from the source; null when unknown. */
    @Nullable
    CharSequence label(@NonNull String packageName) {
        Source source = mSource;
        if (source == null) return null;
        try {
            return source.label(packageName);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The icons held now, by package. */
    @NonNull
    Map<String, Drawable> icons() {
        return mIcons;
    }

    @Nullable
    private static Drawable safeIcon(@NonNull Source source, @NonNull String pkg) {
        try {
            return source.icon(pkg);
        } catch (RuntimeException e) {
            // An icon that cannot be read is no icon; the Dock stands.
            return null;
        }
    }

    @Nullable
    private static Drawable safeHeld(@NonNull Source source, @NonNull String pkg) {
        try {
            return source.held(pkg);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** An own drawable over the store's artwork: its bounds and alpha are the Dock's alone. */
    @Nullable
    private Drawable ownOf(@Nullable Drawable icon) {
        if (icon == null) return null;
        Drawable.ConstantState state = icon.getConstantState();
        return state != null ? state.newDrawable(mResources).mutate() : icon;
    }
}
