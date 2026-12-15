package com.termux.app.surfaces;

import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.settings.preferences.PageLookKeys;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.SurfaceProperty;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.SurfaceSlot;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.util.Map;

/**
 * Brings an install's stored glass up to the unified glass controls, once
 * ({@link TERMUX_APP#KEY_SURFACE_GLASS_CONTROLS_FORMAT}). Runs at start-up after the preferences'
 * own migrations and before {@link SurfacePresets#readoptMovedLooks}.
 *
 * <ul>
 *   <li>An install on a shipped Look as it stood before (its old blur and grain, the full tint
 *       strength, Tint's {@code material} family, at any of the Look's edges) takes the Look as it
 *       ships now, so its stop stays that Look. Its colour is exactly what it was: the shipped
 *       Looks render the same tint under the new amount.</li>
 *   <li>Any other look keeps its look: the Tint values become amounts (a {@code material} look's
 *       strengths are its amounts and its family becomes {@code scheme}; any other family's
 *       become 0, its own colour), and every blur and grain pair moves to the nearest Glass
 *       position's ({@link GlassControls#snapped}), Solid's no-blur pair excepted.</li>
 *   <li>The blur wallpaper mode remembers for its return moves onto the curve beside Global's grain
 *       ({@link GlassControls#blurWithGrain}),
 *       and the Glass slider's positions are written for Global and every detached surface.</li>
 *   <li>The saved Custom look is rewritten in the current format ({@link SurfacePresets#fromLegacy},
 *       {@link SurfacePresets#rescaleTintAmounts}).</li>
 *   <li>Format 2: every Tint amount moves onto the stretched scale ({@link #FORMAT}).</li>
 *   <li>Format 3: the retired Shade's stored value is dropped.</li>
 *   <li>Format 4: Frost, Depth and Shine ({@link GlassLookUpgrade}); never on a fresh install.</li>
 *   <li>Format 5: Solid is opaque: a look that is the old Solid (92) takes 100
 *       ({@link GlassLookUpgrade#solidOpaque}); never on a fresh install.</li>
 *   <li>Format 6: dark glass wears the scheme's ink: a stored Obsidian, live and in the saved
 *       Custom look, becomes {@code scheme}; only an exact light Frosted keeps it
 *       ({@link SurfacePresets#isLightFrosted}).</li>
 * </ul>
 *
 * <p>A store that never wrote a tint key read the old default, the full strength; it is pinned
 * first, so nothing reads the new default of 0 in its place. Every write, the format marker
 * included, lands in one editor ({@link SurfacePresets.Batch}): a process killed half way leaves
 * the store as it was, never a Tint look stripped of its colour with the marker unset.</p>
 */
public final class GlassControlsMigration {

    private GlassControlsMigration() {}

    /**
     * The format this build brings a store to. 1 is the unification above; 2 stretched the Tint
     * scale so 100 reaches the accent's container, and every stored amount, Global and each
     * per-surface cell, is scaled to draw the colour it drew
     * ({@link com.termux.app.chrome.GlassLook#amountForLegacyPercent}: the Tint Look's 100 is 35).
     * A store at 0 takes both in the same edit; the saved Custom look is scaled on read
     * ({@link SurfacePresets#rescaleTintAmounts}) and rewritten. 3 retired Shade: the stored
     * value is removed (every earlier format takes that in the same edit) and the saved Custom
     * look sheds it on the rewrite ({@link SurfacePresets#RETIRED_SHADE_KEY}). 4 brought Frost,
     * Depth and Shine; 5 made Solid opaque; 6 gave dark glass the wallpaper's ink back
     * (stored Obsidian ink replaced once).
     */
    static final int FORMAT = 6;
    /** Dark glass wears the scheme's ink; a stored Obsidian nobody chose is replaced once. */
    private static final int FORMAT_WALLPAPER_INK = 6;
    /** The format that brought Frost, Depth and Shine. */
    private static final int FORMAT_SHINE = 4;
    /** Solid is opaque: a look that is the old Solid at 92 takes 100 ({@link GlassLookUpgrade#solidOpaque}). */
    private static final int FORMAT_SOLID_OPAQUE = 5;
    /** The format that stretched the Tint scale. */
    private static final int FORMAT_TINT_SCALE = 2;

    /**
     * The Looks' start-up work: this migration, then the saved Custom look in the grid's keys.
     * The application calls this, not the two apart.
     */
    public static void runAtStartUp(@NonNull TermuxAppSharedPreferences prefs) {
        runAtStartUp(prefs, false);
    }

    /**
     * As {@link #runAtStartUp(TermuxAppSharedPreferences)}, with freshness decided by the caller
     * before any start-up migration wrote a key ({@link TermuxAppSharedPreferences#isFreshInstall}).
     * A fresh install was just written whole in this build's format (Clear, every surface linked
     * to Global), so it has no legacy Tint to pin or carry across: doing so gives every surface its
     * own Tint cell, and the Look row then reads Custom.
     */
    public static void runAtStartUp(@NonNull TermuxAppSharedPreferences prefs,
                                    boolean freshInstall) {
        run(prefs, freshInstall);
        SurfacePresets.rewriteStoredCustom(prefs);
    }

    public static void run(@NonNull TermuxAppSharedPreferences prefs) {
        run(prefs, false);
    }

    /** As {@link #run(TermuxAppSharedPreferences)}; a fresh install skips the legacy Tint steps. */
    public static void run(@NonNull TermuxAppSharedPreferences prefs, boolean freshInstall) {
        SharedPreferences store = prefs.getSharedPreferences();
        int from = store == null ? FORMAT
            : store.getInt(TERMUX_APP.KEY_SURFACE_GLASS_CONTROLS_FORMAT, 0);
        if (from >= FORMAT)
            return;
        // The pages' own values the half upgrade wrote just before (ADR 0015 §6) are not this
        // migration's: its wall-wide writes would drop them, so they are put back as they were.
        Map<String, Object> pageValues = pageOverrides(store);
        SurfacePresets.Batch batch = new SurfacePresets.Batch(store);
        TermuxAppSharedPreferences into = SurfacePresets.writingInto(prefs, batch);
        if (from < 1) {
            if (!freshInstall) {
                pinLegacyTintStrengths(into, batch);
                migrateLive(into);
                rescaleTintAmounts(into, batch);
            }
            snapRememberedBlur(into, batch);
            writeGlassPositions(into);
        } else if (from < FORMAT_TINT_SCALE) {
            rescaleTintAmounts(into, batch);
        }
        // Format 3: Shade is retired; its stored value is dropped, and the look draws as Shade 0.
        batch.edit().remove(SurfacePresets.RETIRED_SHADE_KEY).apply();
        // Format 4: Frost, Depth and Shine. Each stored value takes the nearest of the new model,
        // the retired edge keys go; a fresh install was written whole in the new model.
        if (from < FORMAT_SHINE && !freshInstall) {
            GlassLookUpgrade.run(into.lookGrid());
            for (String key : RETIRED_EDGE_KEYS)
                batch.edit().remove(key).apply();
        }
        if (from < FORMAT_SOLID_OPAQUE && !freshInstall) GlassLookUpgrade.solidOpaque(into.lookGrid());
        // Format 6: pre.8 wrote the fixed Obsidian ink for Frosted, so every install on it holds
        // an ink it never chose, one navy over every wallpaper. Only light Frosted keeps Obsidian
        // (its white ink); a light-flagged store on any other look would carry the navy onto dark
        // glass, where nothing but an exact light Frosted is re-inked.
        boolean wallpaperInk = from < FORMAT_WALLPAPER_INK && !SurfacePresets.isLightFrosted(into);
        if (wallpaperInk && TERMUX_APP.GLASS_TINT_OBSIDIAN.equals(into.getSurfaceGlassTint()))
            into.setSurfaceGlassTint(TERMUX_APP.GLASS_TINT_SCHEME);
        String custom = into.getSurfaceCustomPreset();
        if (!custom.isEmpty()) {
            Map<String, Object> look = SurfacePresets.deserialize(custom);
            if (look != null && wallpaperInk && TERMUX_APP.GLASS_TINT_OBSIDIAN.equals(
                    look.get(TERMUX_APP.KEY_SURFACE_GLASS_TINT)))
                look.put(TERMUX_APP.KEY_SURFACE_GLASS_TINT, TERMUX_APP.GLASS_TINT_SCHEME);
            if (look != null && !look.isEmpty())
                into.setSurfaceCustomPreset(SurfacePresets.serialize(look));
        }
        batch.edit().putInt(TERMUX_APP.KEY_SURFACE_GLASS_CONTROLS_FORMAT, FORMAT).apply();
        batch.applyToStore();
        restore(store, pageValues);
    }

    /** The stored keys Shine and the derived face took over: dropped by the format 4 upgrade. */
    private static final String[] RETIRED_EDGE_KEYS = {
        TERMUX_APP.KEY_FANCIER_GLASS_EDGE_WIDTH, TERMUX_APP.KEY_FANCIER_GLASS_EDGE_LIGHT,
        TERMUX_APP.KEY_FANCIER_GLASS_SPECULAR, TERMUX_APP.KEY_FANCIER_GLASS_DISPERSION,
        TERMUX_APP.KEY_FANCIER_GLASS_CLARITY, TERMUX_APP.KEY_FANCIER_GLASS_FACE_CLARITY,
        TERMUX_APP.KEY_FANCIER_GLASS_DIM, TERMUX_APP.KEY_FANCIER_GLASS_SIZE_LENS,
    };

    /** Every page's own look value in {@code store} ({@code <detachable key>@<id>}). */
    @NonNull
    private static Map<String, Object> pageOverrides(@Nullable SharedPreferences store) {
        Map<String, Object> values = new java.util.HashMap<>();
        if (store == null) return values;
        for (Map.Entry<String, ?> entry : store.getAll().entrySet()) {
            String key = entry.getKey();
            int at = key.lastIndexOf(PageLookKeys.PAGE_SEPARATOR);
            com.termux.shared.termux.settings.preferences.LookGrid.Key cell =
                com.termux.shared.termux.settings.preferences.LookGrid.parse(key);
            if ((at > 0 && PageLookKeys.everHeld().contains(key.substring(0, at)))
                    || (cell != null && cell.page >= 0))
                values.put(key, entry.getValue());
        }
        return values;
    }

    /** Puts back each of {@code values} the migration removed; one it rewrote stays rewritten. */
    private static void restore(@Nullable SharedPreferences store,
                                @NonNull Map<String, Object> values) {
        if (store == null || values.isEmpty()) return;
        SharedPreferences.Editor editor = store.edit();
        boolean changed = false;
        for (Map.Entry<String, Object> entry : values.entrySet()) {
            if (store.contains(entry.getKey())) continue;
            Object value = entry.getValue();
            if (value instanceof Integer) editor.putInt(entry.getKey(), (Integer) value);
            else if (value instanceof String) editor.putString(entry.getKey(), (String) value);
            else if (value instanceof Float) editor.putFloat(entry.getKey(), (Float) value);
            else if (value instanceof Boolean) editor.putBoolean(entry.getKey(), (Boolean) value);
            else if (value instanceof Long) editor.putLong(entry.getKey(), (Long) value);
            else continue;
            changed = true;
        }
        if (changed) editor.apply();
    }

    /**
     * The blur wallpaper mode puts back when it is turned on again, on the curve: the position
     * nearest that blur with Global's grain, as it will be worn. No blur stays no blur.
     */
    private static void snapRememberedBlur(@NonNull TermuxAppSharedPreferences prefs,
                                           @NonNull SharedPreferences store) {
        if (!store.contains(TERMUX_APP.KEY_WALLPAPER_ENABLED_EXTRAKEYS_BLUR_RADIUS))
            return;
        int remembered = prefs.getWallpaperEnabledExtraKeysBlurRadius();
        int blur = GlassControls.blurWithGrain(remembered,
            prefs.getSurfaceGlobalValue(SurfaceProperty.GRAIN));
        if (blur != remembered)
            prefs.setWallpaperEnabledExtraKeysBlurRadius(blur);
    }

    /** The Glass slider's position for Global, and for each surface with its own blur or grain. */
    private static void writeGlassPositions(@NonNull TermuxAppSharedPreferences prefs) {
        int blur = prefs.getSurfaceGlobalValue(SurfaceProperty.BLUR);
        int grain = prefs.getSurfaceGlobalValue(SurfaceProperty.GRAIN);
        prefs.setSurfaceGlassPosition(null, GlassControls.glassFor(blur, grain));
        for (SurfaceSlot slot : SurfaceSlot.values()) {
            boolean ownBlur = !prefs.isSurfaceInheriting(slot, SurfaceProperty.BLUR);
            boolean ownGrain = !prefs.isSurfaceInheriting(slot, SurfaceProperty.GRAIN);
            if (!ownBlur && !ownGrain)
                continue;
            prefs.setSurfaceGlassPosition(slot, GlassControls.glassFor(
                ownBlur ? prefs.getSurfaceOverrideValue(slot, SurfaceProperty.BLUR) : blur,
                ownGrain ? prefs.getSurfaceOverrideValue(slot, SurfaceProperty.GRAIN) : grain));
        }
    }

    /**
     * Every stored Tint amount, Global and each per-surface cell, from the scale before format
     * 2 to its own, so each draws the colour it drew. A cell the store never set reads its
     * default, 0, which stays 0.
     */
    private static void rescaleTintAmounts(@NonNull TermuxAppSharedPreferences prefs,
                                           @NonNull SharedPreferences store) {
        int global = prefs.getSurfaceGlobalValue(SurfaceProperty.TINT);
        int scaledGlobal = com.termux.app.chrome.GlassLook.amountForLegacyPercent(global);
        if (scaledGlobal != global)
            prefs.setSurfaceGlobalValue(SurfaceProperty.TINT, scaledGlobal);
        for (SurfaceSlot slot : SurfaceSlot.values()) {
            if (prefs.isSurfaceInheriting(slot, SurfaceProperty.TINT,
                    TermuxAppSharedPreferences.PAGE_WALL))
                continue;
            int cell = prefs.getSurfaceOverrideValue(slot, SurfaceProperty.TINT);
            int scaled = com.termux.app.chrome.GlassLook.amountForLegacyPercent(cell);
            if (scaled != cell)
                prefs.setSurfaceRawValue(slot, SurfaceProperty.TINT, scaled);
        }
    }

    /** Writes the old default strength into every tint key the store never set. */
    private static void pinLegacyTintStrengths(@NonNull TermuxAppSharedPreferences prefs,
                                               @NonNull SharedPreferences store) {
        // A surface following Global reads Global's pin; one with its own cell already has a number.
        if (!prefs.lookGrid().has(com.termux.shared.termux.settings.preferences.LookGrid.Property.TINT,
                null))
            prefs.setSurfaceGlobalValue(SurfaceProperty.TINT, SurfacePresets.LEGACY_TINT_STRENGTH);
    }

    /** The live look, not a shipped one, carried across with its look kept. */
    static void migrateLive(@NonNull TermuxAppSharedPreferences prefs) {
        boolean material = TERMUX_APP.GLASS_TINT_MATERIAL.equals(prefs.getSurfaceGlassTint());
        if (material) {
            // The Material blend at strength s is the scheme ink at format 1's amount s: the
            // numbers stay here, and format 2's scaling follows.
            prefs.setSurfaceGlassTint(TERMUX_APP.GLASS_TINT_SCHEME);
        } else {
            prefs.setSurfaceGlobalValue(SurfaceProperty.TINT, 0);
            for (SurfaceSlot slot : SurfaceSlot.values()) {
                if (TermuxAppSharedPreferences.surfaceOverrideKey(slot, SurfaceProperty.TINT) != null)
                    prefs.setSurfaceRawValue(slot, SurfaceProperty.TINT, 0);
            }
        }
        int globalBlur = prefs.getSurfaceGlobalValue(SurfaceProperty.BLUR);
        int globalGrain = prefs.getSurfaceGlobalValue(SurfaceProperty.GRAIN);
        for (SurfaceSlot slot : SurfaceSlot.values()) {
            if (TermuxAppSharedPreferences.surfaceOverrideKey(slot, SurfaceProperty.BLUR) == null
                || TermuxAppSharedPreferences.surfaceOverrideKey(slot, SurfaceProperty.GRAIN) == null)
                continue;
            boolean ownBlur = !prefs.isSurfaceInheriting(slot, SurfaceProperty.BLUR);
            boolean ownGrain = !prefs.isSurfaceInheriting(slot, SurfaceProperty.GRAIN);
            if (!ownBlur && !ownGrain)
                continue;
            int[] pair = GlassControls.snapped(
                ownBlur ? prefs.getSurfaceOverrideValue(slot, SurfaceProperty.BLUR) : globalBlur,
                ownGrain ? prefs.getSurfaceOverrideValue(slot, SurfaceProperty.GRAIN) : globalGrain);
            prefs.detachSurfaceValue(slot, SurfaceProperty.BLUR, pair[0]);
            prefs.detachSurfaceValue(slot, SurfaceProperty.GRAIN, pair[1]);
        }
        int[] global = GlassControls.snapped(globalBlur, globalGrain);
        prefs.setSurfaceGlobalValue(SurfaceProperty.BLUR, global[0]);
        prefs.setSurfaceGlobalValue(SurfaceProperty.GRAIN, global[1]);
    }
}
