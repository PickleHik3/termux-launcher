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

/**
 * App buttons' icons (ADR 0051): held only for the App buttons the Dock has placed now, so a row
 * not shown (the other keyboard state's, a rail's) keeps no pixels, and given back on a trim. The
 * pixels belong to the launcher's icon store ({@code LauncherIconStore}, its byte budget); what is
 * held here is an own drawable over the store's artwork (its bounds and alpha are the Dock's), and
 * dropping it leaves the store's budget the only owner. Icons that do not resolve yet (the apps'
 * catalogue not loaded on a cold start) are read again once it has loaded, asked once per set.
 */
final class DockButtonArt {

    /** Where App buttons' icons come from: the launcher's icon store. */
    interface Source {
        /** The package's launcher icon; null for none, or while the catalogue is not loaded. */
        @Nullable Drawable icon(@NonNull String packageName);
    }

    /** Runs work once the apps' catalogue has loaded (at once when it has). */
    interface Catalogue {
        void whenLoaded(@NonNull Runnable work);
    }

    @NonNull private final Resources mResources;
    @NonNull private final Runnable mChanged;
    @Nullable private Source mSource;
    @Nullable private Catalogue mCatalogue;
    /** The packages of the App buttons placed now, in order, no repeats. */
    @NonNull private final List<String> mWanted = new ArrayList<>();
    /** Scratch for {@link #want}, kept so placing allocates no list. */
    @NonNull private final List<String> mScratch = new ArrayList<>();
    @NonNull private final Map<String, Drawable> mIcons = new HashMap<>();
    /** The icons were given back on a trim and are read again when the Dock is shown. */
    private boolean mReleased;
    /** The catalogue was asked to tell its load for the packages wanted now. */
    private boolean mCatalogueAsked;

    /** {@code changed} runs when the icons held changed: the rows are drawn again. */
    DockButtonArt(@NonNull Resources resources, @NonNull Runnable changed) {
        mResources = resources;
        mChanged = changed;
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
        return true;
    }

    /**
     * Reads the icons of the packages wanted: keeps those held, drops those no longer placed, and
     * asks the catalogue once when one does not resolve yet.
     */
    void resolve() {
        boolean changed = mReleased;
        mReleased = false;
        java.util.Iterator<Map.Entry<String, Drawable>> held = mIcons.entrySet().iterator();
        while (held.hasNext()) {
            if (!mWanted.contains(held.next().getKey())) {
                held.remove();
                changed = true;
            }
        }
        boolean missing = false;
        Source source = mSource;
        for (String pkg : mWanted) {
            if (mIcons.containsKey(pkg)) continue;
            Drawable icon = source == null ? null : ownOf(safeIcon(source, pkg));
            if (icon == null) {
                missing = true;
                continue;
            }
            mIcons.put(pkg, icon);
            changed = true;
        }
        Catalogue catalogue = mCatalogue;
        if (missing && source != null && catalogue != null && !mCatalogueAsked) {
            mCatalogueAsked = true;
            catalogue.whenLoaded(this::resolve);
        }
        if (changed) mChanged.run();
    }

    /** The artwork changed (an icon pack, an app updated): every icon is read again. */
    void refresh() {
        boolean had = !mIcons.isEmpty();
        mIcons.clear();
        mCatalogueAsked = false;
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

    /** Gives every icon back; they are read again on {@link #shown}. */
    void release() {
        boolean had = !mIcons.isEmpty();
        mIcons.clear();
        mReleased = true;
        if (had) mChanged.run();
    }

    /** The Dock is shown again: icons given back are read again. Whether there was anything to do. */
    boolean shown() {
        if (!mReleased) return false;
        resolve();
        return true;
    }

    /** The icon held for {@code packageName}; null for none. A map read, for drawing. */
    @Nullable
    Drawable icon(@NonNull String packageName) {
        return mIcons.get(packageName);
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

    /** An own drawable over the store's artwork: its bounds and alpha are the Dock's alone. */
    @Nullable
    private Drawable ownOf(@Nullable Drawable icon) {
        if (icon == null) return null;
        Drawable.ConstantState state = icon.getConstantState();
        return state != null ? state.newDrawable(mResources).mutate() : icon;
    }
}
