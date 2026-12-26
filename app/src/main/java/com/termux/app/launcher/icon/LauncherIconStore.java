package com.termux.app.launcher.icon;

import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.util.LruCache;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;

/**
 * Bounded ownership of raw launcher artwork — the picture an app ships, before the dock's glass
 * treatment is applied to it.
 *
 * <p>Every catalogue entry used to carry its own {@link Drawable} for the life of the process. That
 * is one icon per installed app and nothing ever gave one back: 115 apps held 36.4 MB here, and the
 * cost is linear in how many apps someone has, so a 300-app device pays around 90 MB for artwork
 * that is almost entirely off screen. The model objects now carry identity, and the pixels live
 * here under a budget.</p>
 *
 * <p>Two things make a budget small enough to work. Artwork is rasterised down to
 * {@link #MAX_RETAINED_PX} on the way in — the framework hands back the system-density
 * rasterisation, 284x284 on this display, where the drawer's grid caps its cells at 48dp and the
 * dock rail asks for 38dp, so most of those pixels could never be shown. And this sits behind
 * {@link DockIconCache}, which caches the rendered result: raw artwork is only wanted when that
 * one misses, or by the few surfaces that draw an app's own icon untreated.</p>
 *
 * <p>An entry that carries artwork of its own — a folder, a per-app icon override, a test stub —
 * keeps it and is never looked up here. Those are bespoke and there is nothing to load them from.</p>
 */
public final class LauncherIconStore {

    /**
     * The smallest per-icon cap, which is also the cap on a normal phone: the drawer grid draws
     * its icons at 48dp on Auto and at most 60dp at the largest Icon size step, and the dock rail
     * asks for 38dp, so up to a density of 3.2 this covers every size anything renders at. A
     * denser display with a larger icon raises the cap ({@link #setLargestIconDp}, rule and
     * numbers in {@link IconArtworkPolicy}) and the budget with it. At 284x284 an
     * {@code ARGB_8888} icon costs 323 KB and at 192x192 it costs 147 KB, which is the difference
     * between a budget that holds a catalogue and one that thrashes through it.
     */
    @VisibleForTesting
    static final int MAX_RETAINED_PX = IconArtworkPolicy.BASE_PX;

    /** The largest icon, in dp, assumed until an owner says otherwise: Auto's and the dock's 48dp. */
    private static final float DEFAULT_LARGEST_ICON_DP = 48f;

    /**
     * Produces an app's raw artwork when it is not held. Runs on whichever thread asked — for the
     * drawer and the dock that is the icon thread ({@link AsyncIconBinder}), so a load costs
     * the main thread nothing.
     */
    public interface ArtworkLoader {
        @Nullable Drawable load(@NonNull AppRef ref);

        /** {@link #load}, saying whether the result may be kept. By default it may. */
        @NonNull
        default Artwork loadArtwork(@NonNull AppRef ref) {
            return Artwork.kept(load(ref));
        }
    }

    /** Raw artwork and whether it may be kept. */
    public static final class Artwork {
        private static final Artwork NONE = new Artwork(null, false);

        @Nullable public final Drawable drawable;
        /**
         * A stand-in, drawn while the icon pack it should come from is still being read: shown,
         * never kept by the store or by anything rendered from it. The surfaces are told to draw
         * again once the pack lands.
         */
        public final boolean provisional;

        private Artwork(@Nullable Drawable drawable, boolean provisional) {
            this.drawable = drawable;
            this.provisional = provisional;
        }

        @NonNull
        public static Artwork kept(@Nullable Drawable drawable) {
            return drawable == null ? NONE : new Artwork(drawable, false);
        }

        @NonNull
        public static Artwork standIn(@Nullable Drawable drawable) {
            return new Artwork(drawable, true);
        }
    }

    @NonNull private final Resources resources;
    @NonNull private final ArtworkLoader loader;
    @NonNull private final LruCache<String, Drawable> cache;
    private final int memoryClassMb;
    /** The per-icon cap now in force; see {@link IconArtworkPolicy}. */
    private volatile int capPx;
    /** Which icon packs produced the held artwork. See {@link #artworkKey}. */
    @NonNull private volatile String iconPackIdentity = "";
    /**
     * Bumped by every {@link #invalidateAll()}. A load notes it before asking the loader and keeps
     * its result only if it has not moved, so artwork loaded on the worker under the previous
     * treatment cannot be put back after the eviction meant to remove it.
     */
    private volatile int epoch;
    /** Monochrome icons: everything handed out is grey. See {@link #setMonochrome}. */
    private volatile boolean monochrome;

    public LauncherIconStore(@NonNull Resources resources, int memoryClassMb,
                             @NonNull ArtworkLoader loader) {
        this.resources = resources;
        this.loader = loader;
        this.memoryClassMb = memoryClassMb;
        this.capPx = IconArtworkPolicy.capPx(resources.getDisplayMetrics().density, DEFAULT_LARGEST_ICON_DP);
        this.cache = new LruCache<String, Drawable>(
            IconArtworkPolicy.budgetBytes(memoryClassMb, capPx)) {
            @Override
            protected int sizeOf(String key, Drawable value) {
                return DrawablePixels.heldBytes(value);
            }
        };
    }

    /**
     * Tells the store the largest icon any surface will draw, in dp (the drawer's resolved size,
     * Home's size preset, the dock's), so the cap and budget follow the screen. When the cap
     * rises everything held is dropped, since it was shrunk to the old cap and would stay soft;
     * the next reads load at the new one. When it falls the held artwork stays until it is
     * evicted, {@code sizeOf} counts the pixels it really holds, and the smaller budget trims it.
     *
     * @return true when the cap rose and the store was dropped, so renders made from the old
     *         artwork are stale too.
     */
    public boolean setLargestIconDp(float largestIconDp) {
        // Read each time: Android's Display size can move while the process lives.
        int next = IconArtworkPolicy.capPx(resources.getDisplayMetrics().density, largestIconDp);
        if (next == capPx) return false;
        boolean raised = next > capPx;
        capPx = next;
        if (raised) invalidateAll();
        cache.resize(IconArtworkPolicy.budgetBytes(memoryClassMb, next));
        return raised;
    }

    /** The per-icon cap now in force, in pixels. */
    public int capPx() {
        return capPx;
    }

    /**
     * The raw artwork for {@code entry}: its own if it carries one, otherwise the held or freshly
     * loaded artwork for its app. Null when nothing could be produced, which callers already treat
     * as "draw the default".
     */
    @Nullable
    public Drawable artwork(@Nullable LauncherAppEntry entry) {
        return artworkDetailed(entry).drawable;
    }

    /**
     * The artwork for {@code entry} if it is at hand without loading: its own, or what the store
     * holds now. Null on a miss; the caller loads it off the main thread ({@link #artwork}).
     */
    @Nullable
    public Drawable peek(@Nullable LauncherAppEntry entry) {
        if (entry == null) return null;
        if (entry.icon != null) return entry.icon;
        return entry.appRef == null ? null : cache.get(artworkKey(entry.appRef, iconPackIdentity));
    }

    /** {@link #artwork(LauncherAppEntry)}, saying whether it is a stand-in not to be kept. */
    @NonNull
    public Artwork artworkDetailed(@Nullable LauncherAppEntry entry) {
        if (entry == null) return Artwork.NONE;
        if (entry.icon != null) return Artwork.kept(entry.icon);
        return load(entry.appRef);
    }

    /**
     * Monochrome icons on or off. What is held keeps its colour until {@link #invalidateAll()}, so
     * the owner drops it, and tells the surfaces, as for a new icon pack.
     */
    public void setMonochrome(boolean monochrome) {
        this.monochrome = monochrome;
    }

    /** Whether the artwork handed out is grey, for what is drawn onto it. */
    public boolean isMonochrome() {
        return monochrome;
    }

    /**
     * {@code artwork} as every surface shows it: in grey under Monochrome icons. For an icon an
     * entry is to carry itself; what the store loads is dressed already.
     */
    @Nullable
    public Drawable dressed(@Nullable Drawable artwork) {
        return monochrome ? GreyArtwork.of(resources, artwork) : artwork;
    }

    /**
     * Tells the store which icon packs the artwork it loads comes from, and drops everything held
     * under a different answer. Keyed the same way as {@link DockIconCache}, and for the same
     * reason: the artwork here is already icon-pack-treated, so a pack switch makes it stale, and
     * nothing but the key can guarantee that a missed invalidation does not resurrect it.
     *
     * @return true when the identity actually moved, and the store was therefore dropped.
     */
    public boolean setIconPackIdentity(@Nullable String identity) {
        String next = identity == null ? "" : identity;
        if (iconPackIdentity.equals(next)) return false;
        iconPackIdentity = next;
        invalidateAll();
        return true;
    }

    /** The identity the held artwork was keyed under. */
    @NonNull
    public String iconPackIdentity() {
        return iconPackIdentity;
    }

    /** The store key for one app under one icon-pack configuration. Pure, so it can be tested. */
    @NonNull
    public static String artworkKey(@NonNull AppRef ref, @Nullable String iconPackIdentity) {
        return (iconPackIdentity == null ? "" : iconPackIdentity) + "|" + ref.stableId();
    }

    /** The held or freshly loaded artwork for one app. */
    @Nullable
    public Drawable artwork(@Nullable AppRef ref) {
        return ref == null ? null : load(ref).drawable;
    }

    @NonNull
    private Artwork load(@NonNull AppRef ref) {
        int startEpoch = epoch;
        String identity = iconPackIdentity;
        String key = artworkKey(ref, identity);
        Drawable held = cache.get(key);
        if (held != null) return Artwork.kept(held);
        Artwork loaded = loader.loadArtwork(ref);
        Drawable retained = dressed(shrink(loaded.drawable));
        if (loaded.provisional) return Artwork.standIn(retained);
        if (retained != null && startEpoch == epoch && identity.equals(iconPackIdentity)) {
            cache.put(key, retained);
        }
        return Artwork.kept(retained);
    }

    /**
     * Hand the store artwork that has just been resolved anyway, so the first paint does not have
     * to load it again. The catalogue load already resolves every app on its worker thread; this is
     * what keeps that work useful without keeping every drawable alive forever.
     */
    public void prime(@Nullable AppRef ref, @Nullable Drawable artwork) {
        if (ref == null || artwork == null) return;
        Drawable retained = dressed(shrink(artwork));
        if (retained != null) cache.put(artworkKey(ref, iconPackIdentity), retained);
    }

    /** Drops every held drawable; the next read reloads at the current icon-pack treatment. */
    public void invalidateAll() {
        epoch++;
        cache.evictAll();
    }

    /** Bytes currently held. */
    @VisibleForTesting
    public int sizeBytes() {
        return cache.size();
    }

    /** Read-only budget. */
    public int budgetBytes() {
        return cache.maxSize();
    }

    /** Artwork is kept no larger than the cap, measured by the pixels it holds. */
    @Nullable
    private Drawable shrink(@Nullable Drawable source) {
        return DrawablePixels.shrink(resources, source, capPx);
    }
}
