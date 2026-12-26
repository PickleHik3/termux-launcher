package com.termux.app.launcher.icon;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.util.LruCache;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.launcher.model.LauncherAppEntry;

/**
 * The App deck's rendered variant of an app's artwork: the icon and its reflection
 * ({@link AppDeckArt}), kept apart from {@link DockIconCache} because it holds different pixels
 * (a 34 dp icon and a half-height mirror, not a padded glass tile) but built the same way: raw
 * artwork comes from the same source ({@link DockIconCache#rawArtworkDetailed}, so an icon pack
 * and the {@link LauncherIconStore} budget apply), the render happens on the icon thread, a miss
 * is rendered by {@link #art} and the main thread only {@link #peek}s.
 *
 * <p>Budget: one 64th of the per-app heap, clamped to 1..3 MB, charged by the pixels the
 * bitmaps hold. At 3x density one app costs 102 x 102 x 4 (icon) + 102 x 51 x 4 (reflection) =
 * 62,424 bytes, and 3,969 more for the shadow of one in its own shape, so the ceiling holds about
 * 50 apps and the floor 16. The shared shadow and a bead
 * are a few KB per density and live outside the budget, each held once.
 */
public final class AppDeckArtCache {

    /** Bumped whenever the render changes shape, so stale keys never resurrect older art. */
    public static final int RENDER_VERSION = 3;

    private static final int HEAP_DIVISOR = 64;
    private static final int MIN_BYTES = 1024 * 1024;
    private static final int MAX_BYTES = 3 * 1024 * 1024;

    @NonNull private final Resources resources;
    @NonNull private final DockIconCache source;
    @NonNull private final LruCache<String, AppDeckArt> cache;
    /** Bumped by {@link #invalidateAll}; a render begun before it is dropped, not stored. */
    private volatile int epoch;
    /** The density kept since {@link #invalidateAll(float)}; art at another density is rendered but not held. 0 = any. */
    private volatile float liveDensity;
    @Nullable private volatile Shadow shadow;
    @Nullable private volatile Bead bead;

    private static final class Shadow {
        final float density;
        final Bitmap bitmap;

        Shadow(float density, Bitmap bitmap) {
            this.density = density;
            this.bitmap = bitmap;
        }
    }

    private static final class Bead {
        final int accent;
        final float density;
        final AppDeckBead art;

        Bead(int accent, float density, AppDeckBead art) {
            this.accent = accent;
            this.density = density;
            this.art = art;
        }
    }

    public AppDeckArtCache(@NonNull Resources resources, int memoryClassMb,
                           @NonNull DockIconCache source) {
        this.resources = resources;
        this.source = source;
        this.cache = new LruCache<String, AppDeckArt>(resolveBudgetBytes(memoryClassMb)) {
            @Override
            protected int sizeOf(String key, AppDeckArt value) {
                return value.bytes();
            }
        };
    }

    public static int resolveBudgetBytes(int memoryClassMb) {
        return HeapBudget.of(memoryClassMb, HEAP_DIVISOR, MIN_BYTES, MAX_BYTES);
    }

    /**
     * The most bytes one app's art holds at {@code density} on a screen of {@code screenDensity}: the
     * icon square, the mirror that shows, and the shadow of an icon in its own shape.
     */
    public static int bytesPerApp(float density, float screenDensity) {
        int d = AppDeckGeometry.diameterPx(density);
        int shadow = AppDeckArtRenderer.ownShadowPx(density);
        return 4 * d * (d + AppDeckGeometry.reflectionHeightPx(d, screenDensity)) + shadow * shadow;
    }

    @NonNull
    public static String renderKey(@NonNull LauncherAppEntry entry, int diameterPx,
                                   @Nullable String iconPackIdentity) {
        return "deck" + RENDER_VERSION
            + (entry.iconPackArtwork ? "p" : "")
            + "[" + (iconPackIdentity == null ? "" : iconPackIdentity) + "]"
            + entry.artworkId() + "@" + diameterPx;
    }

    /** Held art for {@code entry} at {@code density}; never loads or renders. Main thread. */
    @Nullable
    public AppDeckArt peek(@NonNull LauncherAppEntry entry, float density) {
        return cache.get(renderKey(entry, AppDeckGeometry.diameterPx(density),
            source.iconPackIdentity()));
    }

    /**
     * The art for {@code entry} at {@code density} on a screen of {@code screenDensity}, from cache or
     * rendered now: call it on the icon thread. Null when
     * the artwork cannot be drawn. A stand-in for artwork still loading is rendered and returned
     * but not kept, as in {@link DockIconCache#icon}.
     */
    @Nullable
    public AppDeckArt art(@NonNull LauncherAppEntry entry, float density, float screenDensity) {
        int startEpoch = epoch;
        String identity = source.iconPackIdentity();
        String key = renderKey(entry, AppDeckGeometry.diameterPx(density), identity);
        AppDeckArt held = cache.get(key);
        if (held != null) return held;
        LauncherIconStore.Artwork artwork = source.rawArtworkDetailed(entry);
        AppDeckArt built = AppDeckArtRenderer.render(resources, artwork.drawable, density, screenDensity);
        if (built != null && !artwork.provisional && startEpoch == epoch && densityLive(density)
            && identity.equals(source.iconPackIdentity())) {
            cache.put(key, built);
        }
        return built;
    }

    /**
     * The contact shadow shared by every circle at {@code density}, rendered once and held; the
     * one held is replaced when the density changes. Icon thread (or first bind).
     */
    @NonNull
    public Bitmap shadow(float density) {
        Shadow held = shadow;
        if (held != null && held.density == density) return held.bitmap;
        Shadow fresh = new Shadow(density, AppDeckArtRenderer.renderShadow(density));
        if (densityLive(density)) shadow = fresh;
        return fresh.bitmap;
    }

    /**
     * The notification bead (and its reflection) for {@code accentArgb}, rendered once and held;
     * a new accent or density replaces it. Null when it cannot be drawn.
     */
    @Nullable
    public AppDeckBead bead(int accentArgb, float density) {
        Bead held = bead;
        if (held != null && held.accent == accentArgb && held.density == density) return held.art;
        AppDeckBead art = AppDeckBead.render(accentArgb, density,
            resources.getDisplayMetrics().density);
        if (densityLive(density)) bead = art == null ? null : new Bead(accentArgb, density, art);
        return art;
    }

    private boolean densityLive(float density) {
        float live = liveDensity;
        return live == 0f || live == density;
    }

    /** {@link #invalidateAll()}, and only art at {@code density} is held from now on: a render of an older size that is still running lands nowhere. */
    public void invalidateAll(float density) {
        liveDensity = density;
        invalidateAll();
    }

    /** Drops every rendered icon; the next bind re-renders. */
    public void invalidateAll() {
        epoch++;
        cache.evictAll();
        shadow = null;
        bead = null;
    }

    public int budgetBytes() {
        return cache.maxSize();
    }

    @VisibleForTesting
    public int sizeBytes() {
        return cache.size();
    }

    @VisibleForTesting
    public int evictionCount() {
        return cache.evictionCount();
    }
}
