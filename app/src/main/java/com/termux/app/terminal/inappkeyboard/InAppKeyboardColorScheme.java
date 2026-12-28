package com.termux.app.terminal.inappkeyboard;

import android.content.Context;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

import juloo.keyboard2.Keyboard2View;

/**
 * Persisted swatches, role assignments, and the optional keyboard-background assignment for the
 * per-key keyboard color editor.
 *
 * <p>Every swatch slot is in one of two states:
 * <ul>
 *   <li><b>dynamic</b> — no color is stored. The slot is resolved from the host's live Material
 *       roles ({@link InAppKeyboardPaletteFactory#defaultEditorSwatches}) on every load and on
 *       every {@link #refreshDynamicSwatches}, so it follows the system theme and wallpaper.</li>
 *   <li><b>pinned</b> — an explicit ARGB value is stored and never changes with the wallpaper.
 *       A slot becomes pinned only through a manual assignment
 *       ({@link #pinSwatch}/{@link #setSwatch}).</li>
 * </ul>
 * Editing per-key role assignments ({@link #paint}) never pins anything, so the common case keeps
 * following the Material theme.
 *
 * <p>The Tinted Theming import UI is gone, but its persisted output — a full set of pinned slots
 * with the imported-palette flag — must keep rendering on devices that hold one, so the flag,
 * {@link #shouldApplyImportedPalette}, and {@link #applyToPalette} stay.
 */
public final class InAppKeyboardColorScheme {

    public static final int BASE16_COLOR_COUNT = 16;
    public static final int BASE24_COLOR_COUNT = 24;
    /** Persisted format version. Version 1 (absent field) stored 24 absolute colors. */
    public static final int SCHEMA_VERSION = 2;
    private static final int LEGACY_SCHEMA_VERSION = 1;

    public enum Role { KEY_BACKGROUND, KEY_BORDER, PRIMARY, SECONDARY, SECONDARY_BOTTOM }

    private static final String JSON_SCHEMA_VERSION = "schemaVersion";
    private static final String JSON_SWATCHES = "swatches";
    private static final String JSON_KEYS = "keys";
    private static final String JSON_BASE16_PALETTE = "base16Palette";
    private static final String JSON_IMPORTED_THEME_ID = "importedThemeId";
    private static final String JSON_KEYBOARD_BACKGROUND = "keyboardBg";
    private static final String JSON_BACKGROUND = "bg";
    private static final String JSON_BORDER = "border";
    private static final String JSON_PRIMARY = "primary";
    private static final String JSON_SECONDARY = "secondary";
    private static final String JSON_SECONDARY_BOTTOM = "secondaryBottom";

    /** A letter on a cap the user picked is about as strong as the letters round it, not barely legible. */
    private static final double PICKED_CAP_CONTRAST = 9d;

    /** Currently resolved color of every slot, pinned or dynamic. Always usable. */
    private final int[] mSwatches;
    /** Last known Material defaults; dynamic slots mirror these. */
    private final int[] mDynamicDefaults;
    private final boolean[] mPinned;
    private final Map<String, Assignment> mAssignments = new LinkedHashMap<>();
    private boolean mBase16Palette;
    private String mImportedThemeId = "";
    /** Swatch index painted behind the whole keyboard, or -1 for the theme's own surface. */
    private int mKeyboardBackgroundSwatch = -1;

    private InAppKeyboardColorScheme(@NonNull int[] materialDefaults) {
        int[] defaults = normalizeDefaults(materialDefaults);
        mSwatches = defaults;
        mDynamicDefaults = defaults.clone();
        mPinned = new boolean[defaults.length];
    }

    /**
     * A palette shorter than the Base24 slot count would leave the editor with missing swatches,
     * so short arrays are padded by repeating their last color.
     */
    @NonNull
    private static int[] normalizeDefaults(@Nullable int[] materialDefaults) {
        if (materialDefaults != null && materialDefaults.length >= BASE24_COLOR_COUNT)
            return materialDefaults.clone();
        int[] padded = new int[BASE24_COLOR_COUNT];
        for (int i = 0; i < padded.length; i++) {
            if (materialDefaults == null || materialDefaults.length == 0)
                padded[i] = 0xFF000000;
            else
                padded[i] = materialDefaults[Math.min(i, materialDefaults.length - 1)];
        }
        return padded;
    }

    @NonNull
    public static InAppKeyboardColorScheme fromJson(@NonNull Context context, String json) {
        return fromJson(InAppKeyboardPaletteFactory.defaultEditorSwatches(context), json);
    }

    /**
     * Context-free variant used by tests and by callers that already resolved the Material
     * defaults. {@code materialDefaults} seeds every dynamic slot.
     */
    /**
     * Whether a scheme parsed from {@code heldJson} over {@code heldDefaults} is the one {@code
     * json} over {@code defaults} would parse to: the same text and the same Material defaults,
     * which are everything {@link #fromJson(int[], String)} reads. Pure.
     */
    public static boolean sameSource(@Nullable String heldJson, @Nullable int[] heldDefaults,
                                     @Nullable String json, @Nullable int[] defaults) {
        return heldDefaults != null && defaults != null
            && java.util.Objects.equals(heldJson, json)
            && java.util.Arrays.equals(heldDefaults, defaults);
    }

    @NonNull
    public static InAppKeyboardColorScheme fromJson(@NonNull int[] materialDefaults, String json) {
        InAppKeyboardColorScheme scheme = new InAppKeyboardColorScheme(materialDefaults);
        int slotCount = scheme.swatchCount();
        if (json == null || json.trim().isEmpty())
            return scheme;
        try {
            JSONObject root = new JSONObject(json);
            scheme.mBase16Palette = root.optBoolean(JSON_BASE16_PALETTE, false);
            scheme.mImportedThemeId = root.optString(JSON_IMPORTED_THEME_ID, "");
            scheme.mKeyboardBackgroundSwatch = validIndex(
                root.optInt(JSON_KEYBOARD_BACKGROUND, -1), slotCount);
            int version = root.optInt(JSON_SCHEMA_VERSION, LEGACY_SCHEMA_VERSION);
            JSONArray swatches = root.optJSONArray(JSON_SWATCHES);
            if (swatches != null) {
                if (version <= LEGACY_SCHEMA_VERSION)
                    scheme.readLegacySwatches(swatches);
                else
                    // A schemaVersion from the future is read with the current rules: unknown
                    // fields are ignored and anything unreadable stays dynamic.
                    scheme.readVersionedSwatches(swatches);
            }
            JSONObject keys = root.optJSONObject(JSON_KEYS);
            if (keys != null) {
                Iterator<String> ids = keys.keys();
                while (ids.hasNext()) {
                    String id = ids.next();
                    JSONObject value = keys.optJSONObject(id);
                    if (value == null) continue;
                    Assignment assignment = new Assignment(
                        validIndex(value.optInt(JSON_BACKGROUND, -1), slotCount),
                        validIndex(value.optInt(JSON_BORDER, -1), slotCount),
                        validIndex(value.optInt(JSON_PRIMARY, -1), slotCount),
                        validIndex(value.optInt(JSON_SECONDARY, -1), slotCount),
                        validIndex(value.optInt(JSON_SECONDARY_BOTTOM, -1), slotCount));
                    if (!assignment.isEmpty()) scheme.mAssignments.put(id, assignment);
                }
            }
        } catch (JSONException ignored) {
            // A corrupt or old value must never make the keyboard settings page unusable.
        }
        return scheme;
    }

    /**
     * Version 2 stores dynamic slots as JSON {@code null} and pinned slots as a color. Missing,
     * null, or non-numeric entries stay dynamic; extra entries are ignored.
     */
    private void readVersionedSwatches(@NonNull JSONArray swatches) {
        for (int i = 0; i < Math.min(mSwatches.length, swatches.length()); i++) {
            Object value = swatches.opt(i);
            if (value instanceof Number)
                pinSwatch(i, ((Number) value).intValue());
        }
    }

    /**
     * Version 1 stored absolute colors with no record of which slots the user actually chose.
     * An imported palette is exactly the case that should stay fixed, so its colors are pinned;
     * everything else becomes dynamic and the stored colors are dropped, which is what
     * dynamic-by-default asks for. Per-key assignments survive either way.
     */
    private void readLegacySwatches(@NonNull JSONArray swatches) {
        if (!mBase16Palette)
            return;
        for (int i = 0; i < Math.min(mSwatches.length, swatches.length()); i++) {
            Object value = swatches.opt(i);
            if (value instanceof Number)
                pinSwatch(i, ((Number) value).intValue());
        }
    }

    private static int validIndex(int value, int count) {
        return value >= 0 && value < count ? value : -1;
    }

    public int swatchCount() { return mSwatches.length; }

    /** Resolved color of a slot, whether it is pinned or dynamic. */
    @ColorInt
    public int getSwatch(int index) { return mSwatches[index]; }

    /**
     * Manual assignment of an explicit color, which pins the slot: it stops following the
     * Material theme until {@link #unpinSwatch} puts it back.
     */
    public void setSwatch(int index, @ColorInt int color) { pinSwatch(index, color); }

    /** Pins a slot to an explicit color. Out-of-range indices are ignored. */
    public void pinSwatch(int index, @ColorInt int color) {
        if (index < 0 || index >= mSwatches.length)
            return;
        mSwatches[index] = color;
        mPinned[index] = true;
    }

    /**
     * Returns a slot to dynamic and immediately re-resolves it from the last known Material
     * defaults. Out-of-range indices are ignored.
     */
    public void unpinSwatch(int index) {
        if (index < 0 || index >= mSwatches.length)
            return;
        mPinned[index] = false;
        mSwatches[index] = mDynamicDefaults[index];
    }

    /** Returns every slot to dynamic. Also clears the imported-palette flag. */
    public void unpinAllSwatches() {
        for (int i = 0; i < mPinned.length; i++) {
            mPinned[i] = false;
            mSwatches[i] = mDynamicDefaults[i];
        }
        mBase16Palette = false;
        mImportedThemeId = "";
    }

    /** True when the slot holds an explicit color the user assigned or imported. */
    public boolean isSwatchPinned(int index) {
        return index >= 0 && index < mPinned.length && mPinned[index];
    }

    public boolean hasPinnedSwatches() {
        for (boolean pinned : mPinned) {
            if (pinned) return true;
        }
        return false;
    }

    /** True when every slot still follows the system Material theme. */
    public boolean isFullyDynamic() { return !hasPinnedSwatches(); }

    /**
     * Re-resolves every dynamic slot from a freshly resolved Material palette; pinned slots keep
     * their colors. Returns true when any resolved color changed.
     */
    public boolean refreshDynamicSwatches(@NonNull int[] materialDefaults) {
        boolean changed = false;
        for (int i = 0; i < Math.min(mDynamicDefaults.length, materialDefaults.length); i++) {
            mDynamicDefaults[i] = materialDefaults[i];
            if (mPinned[i] || mSwatches[i] == materialDefaults[i])
                continue;
            mSwatches[i] = materialDefaults[i];
            changed = true;
        }
        return changed;
    }

    /** Convenience overload resolving the current host Material roles. */
    public boolean refreshDynamicSwatches(@NonNull Context context) {
        return refreshDynamicSwatches(InAppKeyboardPaletteFactory.defaultEditorSwatches(context));
    }

    public boolean hasImportedPalette() { return mBase16Palette; }

    @NonNull
    public String getImportedThemeId() { return mImportedThemeId; }

    public void setImportedThemeId(@Nullable String themeId) {
        mImportedThemeId = themeId == null ? "" : themeId.trim();
    }

    /** Legacy imported palettes had no ID and remain enabled after upgrade. */
    public boolean shouldApplyImportedPalette(@Nullable String selectedTheme) {
        return "custom".equals(selectedTheme) || (mBase16Palette && mImportedThemeId.isEmpty());
    }

    /** Paints the whole keyboard background with a slot. Out-of-range indices are ignored. */
    public void setKeyboardBackgroundSwatch(int index) {
        if (index < 0 || index >= mSwatches.length)
            return;
        mKeyboardBackgroundSwatch = index;
    }

    /** Returns the keyboard background to the theme's own surface. */
    public void clearKeyboardBackgroundSwatch() {
        mKeyboardBackgroundSwatch = -1;
    }

    /** Assigned keyboard-background swatch index, or -1 when unset. */
    public int getKeyboardBackgroundSwatch() {
        return mKeyboardBackgroundSwatch;
    }

    /**
     * Resolved keyboard-background color, or {@code null} when the theme's own surface applies.
     * Like a per-key assignment it points at a slot, so a dynamic slot keeps it moving with the
     * wallpaper.
     */
    @Nullable
    public Integer resolvedKeyboardBackground() {
        return resolve(mKeyboardBackgroundSwatch);
    }

    /** Applies an imported Base16 scheme to the keyboard's semantic palette roles. */
    @NonNull
    public juloo.keyboard2.Theme.Palette applyToPalette(
        @NonNull juloo.keyboard2.Theme.Palette base) {
        if (!mBase16Palette || mSwatches.length < BASE16_COLOR_COUNT) return base;
        int keyBackground = preserveAlpha(mSwatches[0x1], base.keyBackground);
        // Base16 has no swatch of its own for the function-key tier the live keyboard now
        // shows (see InAppKeyboardPaletteFactory / inapp-keyboard/UPSTREAM.md), so it is
        // derived the way that tier reads against the letter keys elsewhere: one tone step
        // darker than the key background, labelled with the sub-label swatch.
        int functionKeyBackground = oneToneDarker(keyBackground);
        int functionLabelColor =
            InAppKeyboardPaletteFactory.ensureContrast(mSwatches[0x4], functionKeyBackground);
        return new juloo.keyboard2.Theme.Palette(
            preserveAlpha(mSwatches[0x0], base.keyboardBackground),
            keyBackground,
            preserveAlpha(mSwatches[0x2], base.actionKeyBackground),
            preserveAlpha(mSwatches[0x2], base.spaceBarBackground),
            preserveAlpha(mSwatches[0xD], base.activatedKeyBackground),
            mSwatches[0x5], mSwatches[0x4], mSwatches[0x7],
            // Pressed (non-selected) labels sit back, pre-composited in RGB against the
            // activated chip; see InAppKeyboardPaletteFactory for why alpha cannot carry this.
            androidx.core.graphics.ColorUtils.blendARGB(
                mSwatches[0xD] | 0xFF000000, mSwatches[0x7] | 0xFF000000, 130f / 255f),
            mSwatches[0xE], preserveAlpha(mSwatches[0x3], base.borderColor),
            base.borderEnabled, base.borderWidth, base.borderRadius, base.opacity,
            base.secondaryDimming, base.greyedDimming, mSwatches[0x6], mSwatches[0x4],
            new int[] {mSwatches[0x8], mSwatches[0x9], mSwatches[0xA], mSwatches[0xB],
                mSwatches[0xC], mSwatches[0xD], mSwatches[0xE], mSwatches[0xF]},
            base.keyGradientTopOverlay, base.keyGradientBottomOverlay,
            functionKeyBackground, functionLabelColor);
    }

    /** One M3 container tier darker, alpha preserved — see {@link #applyToPalette}. */
    private static int oneToneDarker(int color) {
        int darker = androidx.core.graphics.ColorUtils.blendARGB(
            color | 0xFF000000, android.graphics.Color.BLACK, 0.12f);
        return preserveAlpha(darker, color);
    }

    private static int preserveAlpha(int color, int alphaSource) {
        return (color & 0x00FFFFFF) | (alphaSource & 0xFF000000);
    }

    public void paint(@NonNull String keyId, @NonNull Role role, int swatchIndex) {
        if (swatchIndex < 0 || swatchIndex >= mSwatches.length)
            throw new IllegalArgumentException("Invalid swatch index");
        Assignment old = mAssignments.get(keyId);
        Assignment next = old == null ? new Assignment() : old.copy();
        switch (role) {
            case KEY_BACKGROUND: next.background = swatchIndex; break;
            case KEY_BORDER: next.border = swatchIndex; break;
            case PRIMARY: next.primary = swatchIndex; break;
            case SECONDARY: next.secondary = swatchIndex; break;
            case SECONDARY_BOTTOM: next.secondaryBottom = swatchIndex; break;
        }
        mAssignments.put(keyId, next);
    }

    @NonNull
    public Map<String, Keyboard2View.KeyColorOverride> resolvedOverrides() {
        Map<String, Keyboard2View.KeyColorOverride> result = new HashMap<>();
        for (Map.Entry<String, Assignment> entry : mAssignments.entrySet()) {
            Assignment a = entry.getValue();
            result.put(entry.getKey(), new Keyboard2View.KeyColorOverride(
                resolve(a.background), resolve(a.primary), resolve(a.secondary),
                resolve(a.secondaryBottom), resolve(a.border)));
        }
        return result;
    }

    /**
     * {@link #resolvedOverrides()} while the keyboard wears other colours than the theme's (a
     * screen effect's, a Linux window's), whose letters are {@code letter} and {@code subLetter}: a
     * key keeps the colours the user picked, on a picked cap with its unpainted letters made to read
     * there, and one painted in a colour of the theme goes with the keys round it.
     */
    @NonNull
    public Map<String, Keyboard2View.KeyColorOverride> pickedOverrides(@ColorInt int letter,
                                                                      @ColorInt int subLetter) {
        Map<String, Keyboard2View.KeyColorOverride> result = new HashMap<>();
        for (Map.Entry<String, Assignment> entry : mAssignments.entrySet()) {
            Assignment a = entry.getValue();
            Integer cap = picked(a.background);
            Integer primary = picked(a.primary);
            Integer secondary = picked(a.secondary);
            Integer secondaryBottom = picked(a.secondaryBottom);
            Integer border = picked(a.border);
            if (cap == null && primary == null && secondary == null && secondaryBottom == null && border == null)
                continue;
            if (cap != null) cap |= 0xFF000000;
            if (cap != null && primary == null)
                primary = InAppKeyboardPaletteFactory.ensureContrast(letter, cap, PICKED_CAP_CONTRAST);
            if (cap != null && secondary == null)
                secondary = InAppKeyboardPaletteFactory.ensureContrast(subLetter, cap);
            result.put(entry.getKey(),
                new Keyboard2View.KeyColorOverride(cap, primary, secondary, secondaryBottom, border));
        }
        return result;
    }

    /**
     * Whether the user coloured the keyboard as a whole, a palette or a background of their own,
     * with {@code selectedTheme} chosen. Painted keys do not: they stand among any others.
     */
    public boolean coloursWholeKeyboard(@Nullable String selectedTheme) {
        return shouldApplyImportedPalette(selectedTheme) || picked(mKeyboardBackgroundSwatch) != null;
    }

    private Integer resolve(int index) {
        return index < 0 ? null : mSwatches[index];
    }

    /** The colour of a slot the user gave one; null for none and for one of the theme's. */
    @Nullable
    private Integer picked(int index) {
        return isSwatchPinned(index) ? mSwatches[index] : null;
    }

    @NonNull
    public String toJson() {
        try {
            JSONObject root = new JSONObject();
            root.put(JSON_SCHEMA_VERSION, SCHEMA_VERSION);
            root.put(JSON_BASE16_PALETTE, mBase16Palette);
            root.put(JSON_IMPORTED_THEME_ID, mImportedThemeId);
            // Absent means unset, which keeps documents written before this field readable both
            // ways.
            if (mKeyboardBackgroundSwatch >= 0)
                root.put(JSON_KEYBOARD_BACKGROUND, mKeyboardBackgroundSwatch);
            JSONArray swatches = new JSONArray();
            // Dynamic slots are stored as null so they re-resolve from the Material theme.
            for (int i = 0; i < mSwatches.length; i++)
                swatches.put(mPinned[i] ? (Object) Integer.valueOf(mSwatches[i]) : JSONObject.NULL);
            root.put(JSON_SWATCHES, swatches);
            JSONObject keys = new JSONObject();
            for (Map.Entry<String, Assignment> entry : mAssignments.entrySet()) {
                Assignment a = entry.getValue();
                JSONObject value = new JSONObject();
                if (a.background >= 0) value.put(JSON_BACKGROUND, a.background);
                if (a.border >= 0) value.put(JSON_BORDER, a.border);
                if (a.primary >= 0) value.put(JSON_PRIMARY, a.primary);
                if (a.secondary >= 0) value.put(JSON_SECONDARY, a.secondary);
                if (a.secondaryBottom >= 0)
                    value.put(JSON_SECONDARY_BOTTOM, a.secondaryBottom);
                keys.put(entry.getKey(), value);
            }
            root.put(JSON_KEYS, keys);
            return root.toString();
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static final class Assignment {
        int background = -1;
        int border = -1;
        int primary = -1;
        int secondary = -1;
        int secondaryBottom = -1;

        Assignment() {}

        Assignment(int background, int border, int primary, int secondary,
                   int secondaryBottom) {
            this.background = background;
            this.border = border;
            this.primary = primary;
            this.secondary = secondary;
            this.secondaryBottom = secondaryBottom;
        }

        Assignment copy() {
            return new Assignment(background, border, primary, secondary, secondaryBottom);
        }

        boolean isEmpty() {
            return background < 0 && border < 0 && primary < 0 && secondary < 0
                && secondaryBottom < 0;
        }
    }
}
