package com.termux.app.controlbar;

import android.content.ComponentCallbacks2;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockLimits;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.launcher.icon.DrawablePixels;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

/**
 * App buttons' icons (ADR 0051): held only for the App buttons the Dock has placed now, so a row
 * not shown (the other keyboard state's, a rail's) keeps no pixels, and given back on a trim.
 *
 * <p>Budget: like the pinned apps' deck ({@code AppDeckArtCache}), the Dock holds its own copy of
 * each icon, drawn once at the size a button draws it ({@link DockButtonLook#APP_ICON_DP}), and
 * keeps no reference to the icon store's artwork, so the store's budget bounds the store and this
 * one bounds the Dock. Each copy is charged by the pixels its bitmap holds; the budget is
 * {@link #MAX_APP_BUTTONS} such icons ({@link #budgetBytes}): at 3x density 84 x 84 x 4 = 28,224
 * bytes an icon, 1.35 MB in all. An icon that does not fit is not held: its button draws its label
 * ({@link #unfit}), and it is tried again once held icons go.</p>
 *
 * <p>An icon the store holds is taken at once; a miss loads (and is copied) on the worker (the
 * pinned apps' art thread) and is published on the main thread, the button drawn without its icon
 * until then (its plate alone: a label there would flash before every icon). Icons that do not
 * resolve yet (the apps' catalogue not loaded on a cold start) are read again once it has loaded,
 * asked once per set; an entry with no icon after that has none ({@link #absent}), and its button
 * draws its label. Once given back on a trim nothing is read
 * again, by a late load, the catalogue or an artwork change, until the Dock is shown
 * ({@link #shown}).</p>
 */
final class DockButtonArt {

    /**
     * Where App buttons' icons come from: the launcher's icon store. An App button names a package
     * and, optionally, one of its activities ({@code activity} null for the package's default
     * entry): two launcher activities of one package are two entries, each with its own icon and
     * name.
     */
    interface Source {
        /** The entry's launcher icon, loading it on a miss; runs on the worker. Null for none. */
        @Nullable Drawable icon(@NonNull String packageName, @Nullable String activity);

        /** The entry's icon if the store holds it now, never loading; runs on the main thread. */
        @Nullable
        default Drawable held(@NonNull String packageName, @Nullable String activity) {
            return null;
        }

        /** The app's name, as a screen reader says it; null when it is not known. */
        @Nullable
        default CharSequence label(@NonNull String packageName, @Nullable String activity) {
            return null;
        }
    }

    /** Runs work once the apps' catalogue has loaded (at once when it has). */
    interface Catalogue {
        void whenLoaded(@NonNull Runnable work);
    }

    /**
     * The most App buttons a layout shows at once: the most buttons of least width a line holds, on
     * the most rows that show together (rows marked Always count in both states, so the larger
     * state's limit).
     */
    static final int MAX_APP_BUTTONS = Math.max(DockLimits.MAX_ROWS_KEYBOARD_DOWN, DockLimits.MAX_ROWS_TYPING)
        * (DockLayout.UNITS / DockLayout.LEAST_WIDTH);

    /** The side of one icon's own copy at {@code density}: the size a button draws it, px. */
    static int iconPx(float density) {
        return Math.max(1, (int) Math.ceil(DockButtonLook.APP_ICON_DP * (density > 0f ? density : 1f)));
    }

    /** The budget for icons of side {@code iconPx}: {@link #MAX_APP_BUTTONS} ARGB_8888 copies. */
    static int budgetBytes(int iconPx) {
        long bytes = (long) MAX_APP_BUTTONS * iconPx * iconPx * 4L;
        return bytes > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) bytes;
    }

    @NonNull private final Resources mResources;
    /** The side of each icon's own copy, px. */
    private int mIconPx;
    /** What the icons held may cost together, bytes. */
    private int mBudgetBytes;
    /** What the icons held cost now, bytes ({@code DrawablePixels.heldBytes} of each). */
    private int mHeldBytes;
    /** Entries wanted whose icon did not fit the budget: their buttons draw their label. */
    @NonNull private final List<String> mUnfit = new ArrayList<>();
    /**
     * Entries wanted that have no icon (the app is gone): a load came back empty with the apps'
     * catalogue loaded. Their buttons draw their label; they are still read with every set, so
     * an icon that appears replaces the label.
     */
    @NonNull private final List<String> mAbsent = new ArrayList<>();
    @NonNull private final Runnable mChanged;
    @NonNull private Executor mWorker;
    @NonNull private Executor mMain;
    @Nullable private Source mSource;
    @Nullable private Catalogue mCatalogue;
    /** The App buttons placed now by what they open ({@link #keyOf}), in order, no repeats. */
    @NonNull private final List<String> mWanted = new ArrayList<>();
    /** Scratch for {@link #want}, kept so placing allocates no list. */
    @NonNull private final List<String> mScratch = new ArrayList<>();
    @NonNull private final Map<String, Drawable> mIcons = new HashMap<>();
    /** Packages loading on the worker for the generation now. */
    @NonNull private final List<String> mLoading = new ArrayList<>();
    /** The icons were given back on a trim; nothing is read until the Dock is shown. */
    private boolean mReleased;
    /** The Dock's window is in front ({@link #shown}, {@link #hidden}). */
    private boolean mInFront;
    /** The catalogue was asked to tell its load for the entries wanted now. */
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
        mIconPx = iconPx(resources.getDisplayMetrics().density);
        mBudgetBytes = budgetBytes(mIconPx);
        mWorker = worker;
        mMain = main;
        mChanged = changed;
    }

    /** The density the buttons are drawn at, the largest they come to: icons of another size are read again. */
    void setDensity(float density) {
        int iconPx = iconPx(density);
        if (iconPx == mIconPx) return;
        mIconPx = iconPx;
        mBudgetBytes = budgetBytes(iconPx);
        refresh();
    }

    /** Tests: where misses load and where they are published. */
    void setExecutors(@NonNull Executor worker, @NonNull Executor main) {
        mWorker = worker;
        mMain = main;
    }

    /** Tests: a smaller budget, to see what does not fit. Icons are read again. */
    void setBudgetBytes(int bytes) {
        mBudgetBytes = Math.max(0, bytes);
        refresh();
    }

    /** Where the icons come from and the catalogue they resolve against; the icons are read again. */
    void setSource(@Nullable Source source, @Nullable Catalogue catalogue) {
        mSource = source;
        mCatalogue = catalogue;
        refresh();
    }

    /**
     * As {@link #want(List)}, and also the App buttons of {@code beside}: the other pages of the
     * rows in front, so a swipe that turns the pages never waits on an icon. The page in front
     * comes first, so when the pages hold more App buttons than the budget has room for it is the
     * later ones that do not fit, and their buttons draw their label.
     */
    boolean want(@NonNull List<DockItem> placed, @NonNull List<DockItem> beside) {
        mScratch.clear();
        collect(placed);
        collect(beside);
        if (mScratch.equals(mWanted) && !mReleased) return false;
        mWanted.clear();
        mWanted.addAll(mScratch);
        mCatalogueAsked = false;
        newGeneration();
        return true;
    }

    private void collect(@NonNull List<DockItem> items) {
        for (int i = 0; i < items.size(); i++) {
            DockItem item = items.get(i);
            if (item.isBlock() || item.button().tap().kind() != DockAct.Kind.APP) continue;
            String key = keyOf(item.button().tap());
            if (!mScratch.contains(key)) mScratch.add(key);
        }
    }

    private void newGeneration() {
        mGeneration++;
        mLoading.clear();
    }

    /**
     * Reads the icons of the entries wanted: keeps those held, drops those no longer placed,
     * takes those the store holds and loads the rest on the worker. Does nothing while given back.
     */
    void resolve() {
        if (mReleased) return;
        boolean changed = false;
        java.util.Iterator<Map.Entry<String, Drawable>> held = mIcons.entrySet().iterator();
        while (held.hasNext()) {
            Map.Entry<String, Drawable> entry = held.next();
            if (!mWanted.contains(entry.getKey())) {
                mHeldBytes -= DrawablePixels.heldBytes(entry.getValue());
                held.remove();
                changed = true;
            }
        }
        // Entries that did not fit are tried again once an icon's room is free.
        for (int i = mUnfit.size() - 1; i >= 0; i--) {
            if (!mWanted.contains(mUnfit.get(i))) mUnfit.remove(i);
        }
        for (int i = mAbsent.size() - 1; i >= 0; i--) {
            if (!mWanted.contains(mAbsent.get(i))) mAbsent.remove(i);
        }
        if (!mUnfit.isEmpty() && fits(mLoading.size())) {
            mUnfit.clear();
            changed = true;
        }
        final Source source = mSource;
        List<String> load = null;
        for (String key : mWanted) {
            if (mIcons.containsKey(key) || mLoading.contains(key) || mUnfit.contains(key)) continue;
            int pending = mLoading.size() + (load == null ? 0 : load.size());
            if (!fits(pending)) {
                mUnfit.add(key);
                changed = true;
                continue;
            }
            Drawable icon = source == null ? null : copyOf(safeIcon(source, key, true));
            if (icon != null) {
                changed |= hold(key, icon);
            } else if (source != null) {
                if (load == null) load = new ArrayList<>();
                load.add(key);
            }
        }
        if (load != null) {
            mLoading.addAll(load);
            final List<String> keys = load;
            final int generation = mGeneration;
            mWorker.execute(() -> {
                final Drawable[] icons = new Drawable[keys.size()];
                for (int i = 0; i < icons.length; i++) icons[i] = copyOf(safeIcon(source, keys.get(i), false));
                mMain.execute(() -> loaded(generation, keys, icons));
            });
        }
        if (changed) mChanged.run();
    }

    /** A load landed on the main thread: kept unless the set, source or release moved on since. */
    private void loaded(int generation, @NonNull List<String> keys, @NonNull Drawable[] icons) {
        if (generation != mGeneration || mReleased) return;
        boolean changed = false;
        List<String> missing = null;
        for (int i = 0; i < icons.length; i++) {
            String key = keys.get(i);
            mLoading.remove(key);
            if (!mWanted.contains(key) || mIcons.containsKey(key)) continue;
            Drawable icon = icons[i];
            if (icon == null) {
                if (missing == null) missing = new ArrayList<>();
                missing.add(key);
                continue;
            }
            changed |= hold(key, icon);
        }
        Catalogue catalogue = mCatalogue;
        if (missing != null && catalogue != null && !mCatalogueAsked) {
            // Perhaps only not resolved yet: read once more when the catalogue has loaded.
            mCatalogueAsked = true;
            if (changed) mChanged.run();
            catalogue.whenLoaded(this::resolve);
            return;
        }
        if (missing != null) {
            // Empty with the catalogue loaded (or none to wait for): these have no icon.
            for (String key : missing) {
                if (mAbsent.contains(key)) continue;
                mAbsent.add(key);
                changed = true;
            }
        }
        if (changed) mChanged.run();
    }

    /**
     * Holds {@code icon} for {@code key} when its pixels fit the budget; otherwise the entry is
     * marked unfit (its button draws its label). Either way what is drawn changed.
     */
    private boolean hold(@NonNull String key, @NonNull Drawable icon) {
        int cost = DrawablePixels.heldBytes(icon);
        if ((long) mHeldBytes + cost > mBudgetBytes) {
            if (!mUnfit.contains(key)) mUnfit.add(key);
            return true;
        }
        mIcons.put(key, icon);
        mHeldBytes += cost;
        mAbsent.remove(key);
        return true;
    }

    /** Whether one more icon fits beside those held and {@code pending} loading. */
    private boolean fits(int pending) {
        long one = (long) mIconPx * mIconPx * 4L;
        return mHeldBytes + (pending + 1) * one <= mBudgetBytes;
    }

    private void clearHeld() {
        mIcons.clear();
        mUnfit.clear();
        mAbsent.clear();
        mHeldBytes = 0;
    }

    /** The artwork changed (an icon pack, an app updated): every icon is read again, unless given back. */
    void refresh() {
        boolean had = !mIcons.isEmpty() || !mUnfit.isEmpty() || !mAbsent.isEmpty();
        clearHeld();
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
        // These are the levels of a hidden launcher. One heard with the Dock back in front came late,
        // and nothing after it would read the icons again: they stay.
        if (mInFront || !releasesAt(level)) return;
        release();
    }

    /** Whether a trim at {@code level} gives the icons back: the UI hidden, or worse. */
    static boolean releasesAt(int level) {
        return level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN;
    }

    /** Gives every icon back; nothing is read again until {@link #shown}. */
    void release() {
        boolean had = !mIcons.isEmpty() || !mUnfit.isEmpty() || !mAbsent.isEmpty();
        clearHeld();
        mReleased = true;
        mCatalogueAsked = false;
        newGeneration();
        if (had) mChanged.run();
    }

    /** The Dock is shown again: icons given back are read again. Whether there was anything to do. */
    boolean shown() {
        mInFront = true;
        if (!mReleased) return false;
        mReleased = false;
        resolve();
        return true;
    }

    /** The Dock's window went out of sight: a trim may give the icons back. */
    void hidden() {
        mInFront = false;
    }

    /**
     * What an App act opens, as the icons are keyed: its spec, the package or
     * {@code package/activity}, so two activities of one package hold two icons.
     */
    @NonNull
    static String keyOf(@NonNull DockAct app) {
        return app.value();
    }

    /** The icon held for the App act {@code app}; null for none. A map read, for drawing. */
    @Nullable
    Drawable icon(@NonNull DockAct app) {
        return mIcons.get(keyOf(app));
    }

    /** The icon held for {@code key} ({@link #keyOf}); null for none. */
    @Nullable
    Drawable icon(@NonNull String key) {
        return mIcons.get(key);
    }

    /** Entries {@link #elsewhere} asked for once. */
    @NonNull private final java.util.Set<String> mAskedElsewhere = new java.util.HashSet<>();

    /**
     * The icon of {@code app} for a button that stands somewhere else than in the rows, a copy of the caller's own; null
     * while the store holds none, and then {@code loaded} runs once it does.
     */
    @Nullable
    Drawable elsewhere(@NonNull DockAct app, @NonNull Runnable loaded) {
        Source source = mSource;
        if (source == null) return null;
        Drawable held = source.held(app.packageName(), app.activity());
        if (held != null) return held.getConstantState() == null ? held : held.getConstantState().newDrawable(mResources).mutate();
        if (mAskedElsewhere.add(keyOf(app))) mWorker.execute(() -> {
            if (source.icon(app.packageName(), app.activity()) != null) mMain.execute(loaded);
        });
        return null;
    }

    /** The app's name for the App act {@code app} from the source; null when unknown. */
    @Nullable
    CharSequence label(@NonNull DockAct app) {
        Source source = mSource;
        if (source == null) return null;
        try {
            return source.label(app.packageName(), app.activity());
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Whether the App act {@code app}'s icon did not fit the budget: its button draws its label.
     * A list read, for drawing.
     */
    boolean unfit(@NonNull DockAct app) {
        return !mUnfit.isEmpty() && mUnfit.contains(keyOf(app));
    }

    /**
     * Whether the App act {@code app} has no icon to wait for: every read came back empty with the
     * apps' catalogue loaded. Its button draws its label. A list read, for drawing.
     */
    boolean absent(@NonNull DockAct app) {
        return !mAbsent.isEmpty() && mAbsent.contains(keyOf(app));
    }

    /** What the icons held cost now, bytes. */
    int heldBytes() {
        return mHeldBytes;
    }

    /** What they may cost together, bytes. */
    int budgetBytes() {
        return mBudgetBytes;
    }

    /** The icons held now, by {@link #keyOf}. */
    @NonNull
    Map<String, Drawable> icons() {
        return mIcons;
    }

    /**
     * The icon for {@code key} ({@link #keyOf}): the one the store holds when {@code heldOnly}
     * (main thread, no load), else loaded on a miss (the worker).
     */
    @Nullable
    private static Drawable safeIcon(@NonNull Source source, @NonNull String key, boolean heldOnly) {
        try {
            DockAct app = DockAct.app(key);
            return heldOnly ? source.held(app.packageName(), app.activity())
                : source.icon(app.packageName(), app.activity());
        } catch (RuntimeException e) {
            // An icon that cannot be read is no icon; the Dock stands.
            return null;
        }
    }

    /**
     * The Dock's own copy of {@code art}: drawn once into a bitmap of {@link #mIconPx} through a
     * drawable of its own (the store's bounds are never touched, whatever thread this runs on).
     * Null for no art, or when it cannot be drawn.
     */
    @Nullable
    private Drawable copyOf(@Nullable Drawable art) {
        if (art == null) return null;
        try {
            Drawable.ConstantState state = art.getConstantState();
            if (state == null) return null;
            Drawable own = state.newDrawable(mResources).mutate();
            Bitmap bitmap = Bitmap.createBitmap(mIconPx, mIconPx, Bitmap.Config.ARGB_8888);
            own.setBounds(0, 0, mIconPx, mIconPx);
            own.draw(new Canvas(bitmap));
            return new BitmapDrawable(mResources, bitmap);
        } catch (RuntimeException | OutOfMemoryError e) {
            // No copy is no icon: the button draws without it.
            return null;
        }
    }
}
