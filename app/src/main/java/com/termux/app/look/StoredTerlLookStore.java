package com.termux.app.look;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.settings.preferences.GlassMaterial;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * {@link TerlLookStore} over a {@link LookStore} key-value adapter: {@link PrefsLookStore} in the
 * app, {@link MemoryLookStore} in tests. Every key starts with {@code terl.look.}, which no v1 look
 * key does, so the two models share a preferences file without touching each other.
 */
public final class StoredTerlLookStore implements TerlLookStore {

    public static final String PREFIX = "terl.look.";
    static final String KEY_LOOK = PREFIX + "id";
    static final String KEY_CORNERS = PREFIX + "corners";
    static final String KEY_TINT = PREFIX + "tint";
    /** Custom's Tint amount (#497), beside Custom's Opacity and Blur ({@code custom.<property>}). */
    static final String KEY_CUSTOM_TINT = PREFIX + "custom.tint";
    /** The Depth position last set, kept while it still writes the stored thickness. */
    static final String KEY_DEPTH_SET = PREFIX + "depth_set";
    static final String KEY_BEND = PREFIX + "bend";
    static final String KEY_SHINE = PREFIX + "shine";
    static final String KEY_EDGE_WIDTH = PREFIX + "edge_width";
    /** The Grain stop, absent while Grain follows Blur. */
    static final String KEY_GRAIN = PREFIX + "grain";
    /** Written once the Looks of 2026-12-09 are in ({@link #adoptLooks}); outside {@link #PREFIX}, so nothing that clears the look clears it. */
    static final String KEY_LOOKS_ADOPTED = "terl_looks_adopted_2026_12_09";
    /** Clear's slab and light before it took Liquid's values. */
    static final int OLD_CLEAR_BEND_DP = GlassMaterial.REALISTIC_BEND_DP;
    static final int OLD_CLEAR_SHINE = GlassMaterial.SHINE_DEFAULT;

    public static final int DEFAULT_CORNER_DP = 26;
    public static final int MAX_CORNER_DP = 48;

    private final LookStore store;
    private final List<TerlLookSource> sources;
    @NonNull private final Physical physical;
    /** Whether {@link #physical} keeps its numbers outside this store's keys: its writes are told here. */
    private final boolean physicalOutside;
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final LookStore.Listener storeListener = key -> {
        if (key == null || key.startsWith(PREFIX)) {
            // Grain written from anywhere (an import, another store over the same file) reaches the glass.
            if (key == null || KEY_GRAIN.equals(key)) syncGrain();
            notifyChanged();
        }
    };

    private void syncGrain() {
        if (physicalOutside) TerlBlurStops.setGrainStop(store.getInt(KEY_GRAIN, TerlBlurStops.GRAIN_FOLLOWS_BLUR));
    }

    public StoredTerlLookStore(@NonNull LookStore store) {
        this(store, Collections.singletonList(TerlLooks.shipped()));
    }

    /** {@code sources} in filmstrip order, the shipped Looks first; Custom comes last. */
    public StoredTerlLookStore(@NonNull LookStore store, @NonNull List<TerlLookSource> sources) {
        this(store, sources, null);
    }

    /**
     * {@code physical} is where Depth and Shine live (the renderer's own keys, in the app); null
     * keeps them under this store's keys.
     */
    public StoredTerlLookStore(@NonNull LookStore store, @NonNull List<TerlLookSource> sources,
                               @Nullable Physical physical) {
        this.store = store;
        this.sources = new ArrayList<>(sources);
        this.physicalOutside = physical != null;
        this.physical = physical != null ? physical : new Physical() {
            @Override public int bendDp() {
                return store.getInt(KEY_BEND, GlassMaterial.REALISTIC_BEND_DP);
            }
            @Override public void setBendDp(int dp) { store.putInt(KEY_BEND, dp); }
            @Override public int shine() { return store.getInt(KEY_SHINE, GlassMaterial.SHINE_DEFAULT); }
            @Override public void setShine(int shine) { store.putInt(KEY_SHINE, shine); }
            @Override public int edgeWidth() {
                return store.getInt(KEY_EDGE_WIDTH, GlassMaterial.EDGE_WIDTH_DEFAULT);
            }
            @Override public void setEdgeWidth(int percent) { store.putInt(KEY_EDGE_WIDTH, percent); }
        };
        // The app's store is the one every glass reads its grain through.
        if (physicalOutside) TerlBlurStops.setGrainStop(store.getInt(KEY_GRAIN, TerlBlurStops.GRAIN_FOLLOWS_BLUR));
    }

    /**
     * Brings an install to the Looks of 2026-12-09, once: a new install wears Frosted; an install
     * that wore Clear without ever storing it keeps Clear; one wearing Clear or Liquid wears the
     * new Clear, taking its slab and light where it still had the old Clear's or Liquid's own (a
     * Depth or Edge brightness the user set stays). Nothing else is touched.
     */
    public static void adoptLooks(@NonNull LookStore store, @NonNull Physical physical, boolean freshInstall,
                                  boolean terlOn) {
        if (store.getBoolean(KEY_LOOKS_ADOPTED, false)) return;
        // Only an install that has run Terl wore one of its Looks: without that the slab and light
        // are v1's own (whose shipped pair is the old Clear's) and are not to be moved.
        boolean ranTerl = terlOn;
        for (String key : store.keys()) if (key.startsWith(PREFIX)) ranTerl = true;
        if (!ranTerl) {
            store.putBoolean(KEY_LOOKS_ADOPTED, true);
            return;
        }
        String id = store.getString(KEY_LOOK, "");
        if (id.isEmpty()) {
            if (!freshInstall) store.putString(KEY_LOOK, TerlLooks.CLEAR);
        } else if (TerlLooks.RETIRED_LIQUID.equals(id)) {
            store.putString(KEY_LOOK, TerlLooks.CLEAR);
        }
        if (!freshInstall && TerlLooks.CLEAR.equals(store.getString(KEY_LOOK, ""))
                && physical.bendDp() == OLD_CLEAR_BEND_DP && physical.shine() == OLD_CLEAR_SHINE) {
            TerlLookSource.Look clear = TerlLooks.shipped().find(TerlLooks.CLEAR);
            if (clear != null) {
                physical.setBendDp(clear.bendDp);
                physical.setShine(clear.shine);
                store.remove(KEY_DEPTH_SET);
            }
        }
        store.putBoolean(KEY_LOOKS_ADOPTED, true);
    }

    /**
     * Depth and Shine where the renderer reads them: v1's app-wide glass values in the look grid
     * ({@code GlassRefraction.Look.of}), which the Appearance editor writes too.
     */
    @NonNull
    public static Physical physicalOver(
            @NonNull com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences preferences) {
        return new Physical() {
            @Override public int bendDp() { return preferences.getFancierGlassBendDp(); }
            @Override public void setBendDp(int dp) { preferences.setFancierGlassBendDp(dp); }
            @Override public int shine() { return preferences.getGlassShine(); }
            @Override public void setShine(int shine) { preferences.setGlassShine(shine); }
            @Override public int edgeWidth() { return preferences.getGlassEdgeWidth(); }
            @Override public void setEdgeWidth(int percent) { preferences.setGlassEdgeWidth(percent); }
        };
    }

    @NonNull
    private static String ownKey(TerlSurface surface, TerlProperty property) {
        return PREFIX + "own." + surface.slug + "." + property.slug;
    }

    @NonNull
    private static String customKey(TerlProperty property) {
        return PREFIX + "custom." + property.slug;
    }

    @Nullable
    private TerlLookSource.Look find(@NonNull String id) {
        for (TerlLookSource source : sources) {
            TerlLookSource.Look look = source.find(id);
            if (look != null) return look;
        }
        return null;
    }

    @NonNull
    @Override
    public List<String> lookIds() {
        List<String> ids = new ArrayList<>();
        for (TerlLookSource source : sources) {
            for (TerlLookSource.Look look : source.looks()) ids.add(look.id);
        }
        ids.add(CUSTOM);
        return ids;
    }

    @Override
    public int lookValue(@NonNull String lookId, @NonNull TerlProperty property) {
        TerlLookSource.Look look = CUSTOM.equals(lookId) ? null : find(lookId);
        if (look == null) return customValue(property);
        return property == TerlProperty.OPACITY ? look.opacity : look.blur;
    }

    @Nullable
    @Override
    public TerlLookSource.Look preset(@NonNull String lookId) {
        return CUSTOM.equals(lookId) ? null : find(lookId);
    }

    @Override
    public int tintAmountPercent() {
        if (CUSTOM.equals(look())) return customTint();
        String tint = tint();
        if (!TINT_AUTO.equals(tint)) return TerlLookStore.tintAmountPercent(tint);
        TerlLookSource.Look worn = preset(look());
        return worn == null ? 0 : worn.tintPercent;
    }

    @Override
    public int floorShare() {
        TerlLookSource.Look worn = preset(look());
        return worn == null ? TerlGlass.FULL_FLOOR : worn.floorShare;
    }

    @Override
    public int depth() {
        int bend = physical.bendDp();
        int set = store.getInt(KEY_DEPTH_SET, -1);
        return set >= GlassMaterial.MIN && set <= GlassMaterial.MAX && GlassMaterial.bendForDepth(set) == bend
            ? set : GlassMaterial.depthForBend(bend);
    }

    @Override
    public void setDepth(int depth) {
        int position = Math.max(GlassMaterial.MIN, Math.min(GlassMaterial.MAX, depth));
        physical.setBendDp(GlassMaterial.bendForDepth(position));
        // This store's own key, written last: its listeners hear the change once, thickness in place.
        store.putInt(KEY_DEPTH_SET, position);
    }

    @Override
    public int shine() {
        return Math.max(GlassMaterial.MIN, Math.min(GlassMaterial.MAX, physical.shine()));
    }

    @Override
    public void setShine(int shine) {
        physical.setShine(Math.max(GlassMaterial.MIN, Math.min(GlassMaterial.MAX, shine)));
        if (physicalOutside) notifyChanged();
    }

    @Override
    public int edgeWidth() {
        return GlassMaterial.clampEdgeWidth(physical.edgeWidth());
    }

    @Override
    public void setEdgeWidth(int percent) {
        physical.setEdgeWidth(GlassMaterial.clampEdgeWidth(percent));
        if (physicalOutside) notifyChanged();
    }

    @Override
    public boolean grainSet() {
        int stop = store.getInt(KEY_GRAIN, TerlBlurStops.GRAIN_FOLLOWS_BLUR);
        return stop >= 0 && stop < TerlBlurStops.COUNT;
    }

    @Override
    public int grainStop() {
        return grainSet() ? store.getInt(KEY_GRAIN, 0) : TerlBlurStops.stopOf(global(TerlProperty.BLUR));
    }

    @Override
    public void setGrainStop(int stop) {
        int kept = Math.max(0, Math.min(TerlBlurStops.COUNT - 1, stop));
        if (physicalOutside) TerlBlurStops.setGrainStop(kept);
        store.putInt(KEY_GRAIN, kept);
    }

    @Override
    public void clearGrain() {
        if (physicalOutside) TerlBlurStops.setGrainStop(TerlBlurStops.GRAIN_FOLLOWS_BLUR);
        store.remove(KEY_GRAIN);
    }

    @NonNull
    @Override
    public String look() {
        String id = store.getString(KEY_LOOK, "");
        if (CUSTOM.equals(id) || find(id) != null) return id;
        List<String> ids = lookIds();
        // Never stored: a new install's Look, Frosted (an older install was given its Clear by adoptLooks).
        if (id.isEmpty() && ids.contains(TerlLooks.FROSTED)) return TerlLooks.FROSTED;
        // A Look that is gone (Liquid, one of the retired wallpaper Looks): the first one, Clear.
        return ids.get(0);
    }

    @NonNull
    @Override
    public Pick pick(@NonNull String lookId, boolean confirmed) {
        if (!lookIds().contains(lookId)) return new Pick(false, Collections.emptyList());
        List<OwnValue> own = ownValues();
        if (!own.isEmpty() && !confirmed) return new Pick(false, own);
        // A shipped Look is its whole preset (ADR 0033): its slab and its light, app-wide, set
        // before the Look is written, so whoever the write tells sees them already.
        TerlLookSource.Look preset = preset(lookId);
        if (preset != null) {
            physical.setBendDp(preset.bendDp);
            physical.setShine(preset.shine);
            store.remove(KEY_DEPTH_SET);
            // A shipped Look's grain is its Blur's.
            if (grainSet()) clearGrain();
        }
        for (OwnValue value : own) store.remove(ownKey(value.surface, value.property));
        store.putString(KEY_LOOK, lookId);
        return new Pick(true, own);
    }

    @Override
    public void wear(@NonNull String lookId) {
        if (lookIds().contains(lookId)) store.putString(KEY_LOOK, lookId);
    }

    @NonNull
    @Override
    public List<OwnValue> ownValues() {
        List<OwnValue> own = new ArrayList<>();
        for (TerlSurface surface : TerlSurface.values()) {
            if (!surface.acceptsOwn) continue;
            for (TerlProperty property : TerlProperty.values()) {
                if (holdsOwn(surface, property)) {
                    own.add(new OwnValue(surface, property, value(surface, property)));
                }
            }
        }
        return own;
    }

    @Override
    public int value(@NonNull TerlSurface surface, @NonNull TerlProperty property) {
        if (holdsOwn(surface, property)) {
            return property.fit(store.getInt(ownKey(surface, property), property.min));
        }
        return global(property);
    }

    @Override
    public int global(@NonNull TerlProperty property) {
        String id = look();
        return lookValue(id, property);
    }

    @Override
    public boolean holdsOwn(@NonNull TerlSurface surface, @NonNull TerlProperty property) {
        return surface.acceptsOwn && store.has(ownKey(surface, property));
    }

    @Override
    public boolean setOwn(@NonNull TerlSurface surface, @NonNull TerlProperty property, int value) {
        if (!surface.acceptsOwn) return false;
        store.putInt(ownKey(surface, property), property.fit(value));
        return true;
    }

    @Override
    public void followGlobal(@NonNull TerlSurface surface, @NonNull TerlProperty property) {
        store.remove(ownKey(surface, property));
    }

    @Override
    public int customValue(@NonNull TerlProperty property) {
        // A fresh Custom starts as the first Look, until the user sets its numbers.
        TerlLookSource.Look first = find(lookIds().get(0));
        int fallback = first == null ? property.min
            : property == TerlProperty.OPACITY ? first.opacity : first.blur;
        return property.fit(store.getInt(customKey(property), fallback));
    }

    @Override
    public void setCustomValue(@NonNull TerlProperty property, int value) {
        store.putInt(customKey(property), property.fit(value));
    }

    @Override
    public int customTint() {
        // A fresh Custom starts as the first Look, as its Opacity and Blur do.
        TerlLookSource.Look first = find(lookIds().get(0));
        return clampTint(store.getInt(KEY_CUSTOM_TINT, first == null ? 0 : first.tintPercent));
    }

    @Override
    public void setCustomTint(int percent) {
        store.putInt(KEY_CUSTOM_TINT, clampTint(percent));
    }

    private static int clampTint(int percent) {
        return Math.max(0, Math.min(MAX_CUSTOM_TINT, percent));
    }

    @Override
    public int cornerRadiusDp() {
        return Math.max(0, Math.min(MAX_CORNER_DP, store.getInt(KEY_CORNERS, DEFAULT_CORNER_DP)));
    }

    @Override
    public void setCornerRadiusDp(int dp) {
        store.putInt(KEY_CORNERS, Math.max(0, Math.min(MAX_CORNER_DP, dp)));
    }

    @NonNull
    @Override
    public String tint() {
        String tint = store.getString(KEY_TINT, TINT_AUTO);
        return TINTS.contains(tint) ? tint : TINT_AUTO;
    }

    @Override
    public void setTint(@NonNull String tint) {
        store.putString(KEY_TINT, TINTS.contains(tint) ? tint : TINT_AUTO);
    }

    @Override
    public void addListener(@NonNull Listener listener) {
        if (listeners.isEmpty()) store.addListener(storeListener);
        listeners.add(listener);
    }

    @Override
    public void removeListener(@NonNull Listener listener) {
        listeners.remove(listener);
        if (listeners.isEmpty()) store.removeListener(storeListener);
    }

    private void notifyChanged() {
        for (Listener listener : listeners) listener.onLookChanged();
    }
}
