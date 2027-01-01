package com.termux.app.look;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.settings.preferences.GlassMaterial;
import com.termux.shared.termux.settings.preferences.LookGrid;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;

/**
 * {@link TrmxLookStore} over a {@link LookStore} key-value adapter: {@link PrefsLookStore} in the
 * app, {@link MemoryLookStore} in tests. Every key starts with {@code terl.look.}, which no older look
 * key does, so the two models share a preferences file without touching each other.
 */
public final class StoredTrmxLookStore implements TrmxLookStore {

    public static final String PREFIX = "terl.look.";
    public static final String KEY_LOOK = PREFIX + "id";
    static final String KEY_CORNERS =
        com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.KEY_LOOK_CORNERS;
    static final String KEY_TINT = PREFIX + "tint";
    /** Custom's Tint amount (#497), beside Custom's Opacity and Blur ({@code custom.<property>}). */
    static final String KEY_CUSTOM_TINT = PREFIX + "custom.tint";
    /** The Depth position last set, kept while it still writes the stored thickness. */
    static final String KEY_DEPTH_SET = PREFIX + "depth_set";
    static final String KEY_BEND = PREFIX + "bend";
    static final String KEY_SHINE = PREFIX + "shine";
    static final String KEY_EDGE_WIDTH = PREFIX + "edge_width";
    /** Whether the glass behind text is thickened ({@link #readableGlass}); absent is off. */
    static final String KEY_READABLE_GLASS = PREFIX + "readable_glass";
    /** The Grain stop, absent while Grain follows Blur. */
    static final String KEY_GRAIN = PREFIX + "grain";
    /** Written once the Looks of 2026-12-09 are in ({@link #adoptLooks}); outside {@link #PREFIX}, so nothing that clears the look clears it. */
    static final String KEY_LOOKS_ADOPTED = "terl_looks_adopted_2026_12_09";
    /** Clear's slab and light before it took Liquid's values. */
    static final int OLD_CLEAR_BEND_DP = GlassMaterial.REALISTIC_BEND_DP;
    static final int OLD_CLEAR_SHINE = GlassMaterial.SHINE_DEFAULT;

    /**
     * Global's Corners, dp. The most is what a Dock item one cell wide can still follow: past it the
     * card's arc outgrows the items standing in its corners (ConcentricCorner).
     */
    public static final int DEFAULT_CORNER_DP =
        com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.DEFAULT_LOOK_CORNERS_DP;
    public static final int MAX_CORNER_DP =
        com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.MAX_LOOK_CORNERS_DP;

    private final LookStore store;
    private final List<TrmxLookSource> sources;
    @NonNull private final Physical physical;
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    /** While {@link #asOne} writes, and whether the listeners have something to hear after it. */
    private boolean writing, heard;
    /** Whether somebody else wrote one of {@link #physical}'s numbers and the listeners have not heard it yet. */
    private boolean waiting;
    private final Executor later;
    private final LookStore.Listener storeListener = this::onKeyChanged;

    public StoredTrmxLookStore(@NonNull LookStore store) {
        this(store, Collections.singletonList(TrmxLooks.shipped()));
    }

    /** {@code sources} in filmstrip order, the shipped Looks first; Custom comes last. */
    public StoredTrmxLookStore(@NonNull LookStore store, @NonNull List<TrmxLookSource> sources) {
        this(store, sources, null);
    }

    /**
     * {@code physical} is where Depth and Shine live (the renderer's own keys, in the app); null
     * keeps them under this store's keys.
     */
    public StoredTrmxLookStore(@NonNull LookStore store, @NonNull List<TrmxLookSource> sources,
                               @Nullable Physical physical) {
        this(store, sources, physical, Runnable::run);
    }

    /** {@code later} runs a notice once whoever writes at the moment is through; for the screen's own store. */
    public StoredTrmxLookStore(@NonNull LookStore store, @NonNull List<TrmxLookSource> sources,
                               @Nullable Physical physical, @NonNull Executor later) {
        this.store = store;
        this.later = later;
        this.sources = new ArrayList<>(sources);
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
            // Under this store's own keys, which it hears already.
            @Override public boolean keeps(@NonNull String key) { return false; }
        };
    }

    /**
     * Brings an install to the Looks of 2026-12-09, once: a new install wears Frosted; an install
     * that wore Clear without ever storing it keeps Clear; one wearing Clear or Liquid wears the
     * new Clear, taking its slab and light where it still had the old Clear's or Liquid's own (a
     * Depth or Edge brightness the user set stays). Nothing else is touched.
     */
    public static void adoptLooks(@NonNull LookStore store, @NonNull Physical physical, boolean freshInstall) {
        if (store.getBoolean(KEY_LOOKS_ADOPTED, false)) return;
        String id = store.getString(KEY_LOOK, "");
        if (id.isEmpty()) {
            if (!freshInstall) store.putString(KEY_LOOK, TrmxLooks.CLEAR);
        } else if (TrmxLooks.RETIRED_LIQUID.equals(id)) {
            store.putString(KEY_LOOK, TrmxLooks.CLEAR);
        }
        if (!freshInstall && TrmxLooks.CLEAR.equals(store.getString(KEY_LOOK, ""))
                && physical.bendDp() == OLD_CLEAR_BEND_DP && physical.shine() == OLD_CLEAR_SHINE) {
            TrmxLookSource.Look clear = TrmxLooks.shipped().find(TrmxLooks.CLEAR);
            if (clear != null) {
                physical.setBendDp(clear.bendDp);
                physical.setShine(clear.shine);
                store.remove(KEY_DEPTH_SET);
            }
        }
        store.putBoolean(KEY_LOOKS_ADOPTED, true);
    }

    /**
     * Depth and Shine where the renderer reads them: the app-wide glass values in the look grid
     * ({@code GlassRefraction.Look.of}), which edit mode writes too.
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
            @Override public boolean keeps(@NonNull String key) { return PHYSICAL_KEYS.contains(key); }
        };
    }

    /** Where {@link #physicalOver} keeps the three. */
    private static final java.util.Set<String> PHYSICAL_KEYS = new java.util.HashSet<>(java.util.Arrays.asList(
        LookGrid.key(LookGrid.Property.DEPTH, null), LookGrid.key(LookGrid.Property.SHINE, null),
        com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.KEY_SURFACE_GLASS_EDGE_SHARE));

    @NonNull
    private static String ownKey(TrmxSurface surface, TrmxProperty property) {
        return PREFIX + "own." + surface.slug + "." + property.slug;
    }

    @NonNull
    private static String customKey(TrmxProperty property) {
        return PREFIX + "custom." + property.slug;
    }

    @Nullable
    private TrmxLookSource.Look find(@NonNull String id) {
        for (TrmxLookSource source : sources) {
            TrmxLookSource.Look look = source.find(id);
            if (look != null) return look;
        }
        return null;
    }

    @NonNull
    @Override
    public List<String> lookIds() {
        List<String> ids = new ArrayList<>();
        for (TrmxLookSource source : sources) {
            for (TrmxLookSource.Look look : source.looks()) ids.add(look.id);
        }
        ids.add(CUSTOM);
        return ids;
    }

    @Override
    public int lookValue(@NonNull String lookId, @NonNull TrmxProperty property) {
        TrmxLookSource.Look look = CUSTOM.equals(lookId) ? null : find(lookId);
        if (look == null) return customValue(property);
        return property == TrmxProperty.OPACITY ? look.opacity : look.blur;
    }

    @Nullable
    @Override
    public TrmxLookSource.Look preset(@NonNull String lookId) {
        return CUSTOM.equals(lookId) ? null : find(lookId);
    }

    @Override
    public int tintAmountPercent() {
        if (CUSTOM.equals(look())) return customTint();
        String tint = tint();
        if (!TINT_AUTO.equals(tint)) return TrmxLookStore.tintAmountPercent(tint);
        TrmxLookSource.Look worn = preset(look());
        return worn == null ? 0 : worn.tintPercent;
    }

    @Override
    public int floorShare() {
        // Android's High contrast text wears Thicker glass too, without writing the switch (#518).
        if (!readableGlass() && !com.termux.app.chrome.AndroidReading.highContrastText()) return 0;
        TrmxLookSource.Look worn = preset(look());
        return worn == null ? TrmxGlass.FULL_FLOOR : worn.floorShare;
    }

    @Override
    public boolean readableGlass() {
        return store.getBoolean(KEY_READABLE_GLASS, false);
    }

    @Override
    public void setReadableGlass(boolean on) {
        if (on) store.putBoolean(KEY_READABLE_GLASS, true);
        else store.remove(KEY_READABLE_GLASS);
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
        asOne(() -> {
            physical.setBendDp(GlassMaterial.bendForDepth(position));
            store.putInt(KEY_DEPTH_SET, position);
        });
    }

    @Override
    public int shine() {
        return Math.max(GlassMaterial.MIN, Math.min(GlassMaterial.MAX, physical.shine()));
    }

    @Override
    public void setShine(int shine) {
        asOne(() -> physical.setShine(Math.max(GlassMaterial.MIN, Math.min(GlassMaterial.MAX, shine))));
    }

    @Override
    public int edgeWidth() {
        return GlassMaterial.clampEdgeWidth(physical.edgeWidth());
    }

    @Override
    public void setEdgeWidth(int percent) {
        asOne(() -> physical.setEdgeWidth(GlassMaterial.clampEdgeWidth(percent)));
    }

    @Override
    public boolean grainSet() {
        int stop = store.getInt(KEY_GRAIN, TrmxBlurStops.GRAIN_FOLLOWS_BLUR);
        return stop >= 0 && stop < TrmxBlurStops.COUNT;
    }

    @Override
    public int grainStop() {
        return grainSet() ? store.getInt(KEY_GRAIN, 0) : TrmxBlurStops.stopOf(global(TrmxProperty.BLUR));
    }

    @Override
    public void setGrainStop(int stop) {
        int kept = Math.max(0, Math.min(TrmxBlurStops.COUNT - 1, stop));
        store.putInt(KEY_GRAIN, kept);
    }

    @Override
    public void clearGrain() {
        store.remove(KEY_GRAIN);
    }

    @NonNull
    @Override
    public String look() {
        String id = store.getString(KEY_LOOK, "");
        if (CUSTOM.equals(id) || find(id) != null) return id;
        List<String> ids = lookIds();
        // Never stored: a new install's Look, Frosted (an older install was given its Clear by adoptLooks).
        if (id.isEmpty() && ids.contains(TrmxLooks.FROSTED)) return TrmxLooks.FROSTED;
        if (TrmxLooks.RETIRED_MINIMAL.equals(id) && ids.contains(TrmxLooks.SOLID)) return TrmxLooks.SOLID;
        // A Look that is gone (Liquid, one of the retired wallpaper Looks): the first one, Clear.
        return ids.get(0);
    }

    @NonNull
    @Override
    public Pick pick(@NonNull String lookId, boolean confirmed) {
        if (!lookIds().contains(lookId)) return new Pick(false, Collections.emptyList());
        List<OwnValue> own = ownValues();
        if (!own.isEmpty() && !confirmed) return new Pick(false, own);
        asOne(() -> {
            // A shipped Look is its whole preset (ADR 0033): its slab and its light, app-wide.
            TrmxLookSource.Look preset = preset(lookId);
            if (preset != null) {
                physical.setBendDp(preset.bendDp);
                physical.setShine(preset.shine);
                physical.setEdgeWidth(preset.edgeWidth);
                store.remove(KEY_DEPTH_SET);
                // A shipped Look's grain is its Blur's.
                if (grainSet()) clearGrain();
            }
            for (OwnValue value : own) store.remove(ownKey(value.surface, value.property));
            store.putString(KEY_LOOK, lookId);
        });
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
        for (TrmxSurface surface : TrmxSurface.values()) {
            if (!surface.acceptsOwn) continue;
            for (TrmxProperty property : TrmxProperty.values()) {
                if (holdsOwn(surface, property)) {
                    own.add(new OwnValue(surface, property, value(surface, property)));
                }
            }
        }
        return own;
    }

    @Override
    public int value(@NonNull TrmxSurface surface, @NonNull TrmxProperty property) {
        if (holdsOwn(surface, property)) {
            return property.fit(store.getInt(ownKey(surface, property), property.min));
        }
        return global(property);
    }

    @Override
    public int global(@NonNull TrmxProperty property) {
        String id = look();
        return lookValue(id, property);
    }

    @Override
    public boolean holdsOwn(@NonNull TrmxSurface surface, @NonNull TrmxProperty property) {
        return surface.acceptsOwn && store.has(ownKey(surface, property));
    }

    @Override
    public boolean setOwn(@NonNull TrmxSurface surface, @NonNull TrmxProperty property, int value) {
        if (!surface.acceptsOwn) return false;
        store.putInt(ownKey(surface, property), property.fit(value));
        return true;
    }

    @Override
    public void followGlobal(@NonNull TrmxSurface surface, @NonNull TrmxProperty property) {
        store.remove(ownKey(surface, property));
    }

    @Override
    public int customValue(@NonNull TrmxProperty property) {
        // A fresh Custom starts as the first Look, until the user sets its numbers.
        TrmxLookSource.Look first = find(lookIds().get(0));
        int fallback = first == null ? property.min
            : property == TrmxProperty.OPACITY ? first.opacity : first.blur;
        return property.fit(store.getInt(customKey(property), fallback));
    }

    @Override
    public void setCustomValue(@NonNull TrmxProperty property, int value) {
        store.putInt(customKey(property), property.fit(value));
    }

    @Override
    public int customTint() {
        // A fresh Custom starts as the first Look, as its Opacity and Blur do.
        TrmxLookSource.Look first = find(lookIds().get(0));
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
        return cornersOf(store.getInt(KEY_CORNERS, DEFAULT_CORNER_DP));
    }

    private static int cornersOf(int dp) {
        return Math.max(0, Math.min(MAX_CORNER_DP, dp));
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

    @Override
    public void floorMoved() {
        notifyChanged();
    }

    private void onKeyChanged(@Nullable String key) {
        boolean own = key == null || key.startsWith(PREFIX);
        if (!own && !physical.keeps(key)) return;
        if (writing) {
            heard = true;
        } else if (own) {
            notifyChanged();
        } else if (!waiting) {
            // A Look picked elsewhere writes these three first and its own name last: told once, with that.
            waiting = true;
            later.execute(() -> {
                if (waiting) notifyChanged();
            });
        }
    }

    /** One change that writes several keys: the listeners hear it once, when all of them are in place. */
    private void asOne(@NonNull Runnable writes) {
        writing = true;
        try {
            writes.run();
        } finally {
            writing = false;
        }
        if (!heard) return;
        heard = false;
        notifyChanged();
    }

    private void notifyChanged() {
        waiting = false;
        for (Listener listener : listeners) listener.onLookChanged();
    }
}
