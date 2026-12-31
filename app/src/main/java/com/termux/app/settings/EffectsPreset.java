package com.termux.app.settings;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.LiveBlurPolicy;
import com.termux.app.look.StoredTrmxLookStore;
import com.termux.app.surfaces.SurfacePresets;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;
import com.termux.shared.termux.settings.registry.SettingDeclarations;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * The Effects presets of Settings › System: Low memory, Balanced and Full.
 *
 * <p>A preset is a name for where the switches stand, never a mode over them: picking one writes
 * the switches of its column in {@link Effect}, and {@link #level} reads the name back from the
 * switches, so one flipped by hand moves the name with it (none when no column matches). Nothing
 * is stored for an install that never picked one, so an update changes nobody's settings.
 *
 * <p>A new effect gets a line in {@link Effect}; {@code EffectsPresetTest} fails for a glass,
 * battery or motion setting that has neither a line there nor a reason not to.
 */
public final class EffectsPreset {

    /** The presets, lightest first. */
    public enum Level {
        LOW_MEMORY("low_memory"),
        /** Everything but Live blur: Video and Shader wallpapers stay still. */
        BALANCED("balanced"),
        /** Needs an Android that can draw Live blur. */
        FULL("full");

        /** As the registry names it. */
        @NonNull public final String value;

        Level(@NonNull String value) {
            this.value = value;
        }
    }

    /** Every effect a preset sets, and what each preset sets it to; null leaves it as the user has it. */
    enum Effect {
        //                                                       Low memory  Balanced  Full
        REDUCE_IDLE(SettingDeclarations.REDUCE_IDLE.id,             true,     false,   false),
        GLASS_REFRACTION(SettingDeclarations.GLASS_REFRACTION.id,   false,    true,    true),
        LIVE_BLUR(LiveBlurSettingAdapter.ID,                        false,    false,   true),
        WALLPAPER_PARALLAX(SettingDeclarations.WALLPAPER_PARALLAX.id, false,  true,    true),
        CURSOR_TRAIL(SettingDeclarations.CURSOR_TRAIL.id,           false,    null,    null),
        TERMINAL_EFFECT(SettingDeclarations.TERMINAL_EFFECT.id,     false,    null,    null);

        @NonNull final String settingId;
        @Nullable private final Boolean mLowMemory;
        @Nullable private final Boolean mBalanced;
        @Nullable private final Boolean mFull;

        Effect(@NonNull String settingId, @Nullable Boolean lowMemory, @Nullable Boolean balanced,
               @Nullable Boolean full) {
            this.settingId = settingId;
            mLowMemory = lowMemory;
            mBalanced = balanced;
            mFull = full;
        }

        @Nullable
        Boolean at(@NonNull Level level) {
            return level == Level.LOW_MEMORY ? mLowMemory : level == Level.BALANCED ? mBalanced : mFull;
        }

        /** Drawn by the glass program, which only some Androids run. */
        boolean isGlass() {
            return this == GLASS_REFRACTION || this == LIVE_BLUR;
        }
    }

    /** The Look Low memory wears: plain frosted glass, its blur stored at a third of the screen. */
    private static final String LOW_MEMORY_LOOK = com.termux.app.look.TrmxLooks.FROSTED;
    private static final String TERMINAL_EFFECT_NONE = "none";
    private static final int TERMINAL_OPACITY_PERCENT = 100;

    @NonNull private final TermuxAppSharedPreferences mPrefs;
    @NonNull private final LiveBlurSettingAdapter.Switch mLiveBlur;
    private final boolean mGlassOffered;

    /**
     * @param liveBlur     the Live blur switch, whose default follows the phone
     * @param glassOffered whether this Android draws refraction and Live blur
     */
    EffectsPreset(@NonNull TermuxAppSharedPreferences prefs, @NonNull LiveBlurSettingAdapter.Switch liveBlur,
                  boolean glassOffered) {
        mPrefs = prefs;
        mLiveBlur = liveBlur;
        mGlassOffered = glassOffered;
    }

    /** The presets over the app's preferences, on this phone. */
    @NonNull
    public static EffectsPreset of(@NonNull Context context, @NonNull TermuxAppSharedPreferences prefs) {
        return new EffectsPreset(prefs, LiveBlurSettingAdapter.over(context, prefs),
            LiveBlurPolicy.offered(Build.VERSION.SDK_INT));
    }

    /** Whether this phone has {@code level}: without Live blur, Full would be Balanced again. */
    public boolean offers(@NonNull Level level) {
        return level != Level.FULL || mGlassOffered;
    }

    /** The preset the switches stand at now; null for the user's own mix. */
    @Nullable
    public Level level() {
        for (Level level : Level.values()) {
            if (offers(level) && matches(level)) return level;
        }
        return null;
    }

    private boolean matches(@NonNull Level level) {
        boolean preset = mPrefs.isLowMemoryPresetEnabled();
        // The same switches without its record are the user's own: Low memory was not picked.
        if (level == Level.LOW_MEMORY && !preset && mPrefs.getLowMemoryPresetSnapshot().isEmpty()) return false;
        // Its own mark keeps the glass from following what moves (LiveBlurPolicy).
        if (level == Level.FULL && preset) return false;
        for (Effect effect : Effect.values()) {
            Boolean at = effect.at(level);
            if (at == null || effect.isGlass() && !mGlassOffered) continue;
            if (at != isOn(effect)) return false;
        }
        return true;
    }

    /** Whether Glass refraction is on as Settings shows it: Reduce idle activity puts it out. */
    public boolean isRefractionOn() {
        return isOn(Effect.GLASS_REFRACTION);
    }

    /** Whether Live blur is on as Settings shows it: Reduce idle activity puts it out. */
    public boolean isLiveBlurOn() {
        return isOn(Effect.LIVE_BLUR);
    }

    /** Whether {@code effect} is on in fact. */
    private boolean isOn(@NonNull Effect effect) {
        return isStoredOn(effect) && !(effect.isGlass() && mPrefs.isLazyModeEnabled());
    }

    private boolean isStoredOn(@NonNull Effect effect) {
        switch (effect) {
            case REDUCE_IDLE: return mPrefs.isLazyModeEnabled();
            case GLASS_REFRACTION: return mPrefs.isFancierGlassEnabled();
            case LIVE_BLUR: return mLiveBlur.isOn();
            case WALLPAPER_PARALLAX: return mPrefs.isWallpaperParallaxEnabled();
            case CURSOR_TRAIL: return mPrefs.isTerminalCursorTrailEnabled();
            case TERMINAL_EFFECT: return !TERMINAL_EFFECT_NONE.equals(mPrefs.getTerminalRetroEffect());
            default: throw new IllegalArgumentException(effect.name());
        }
    }

    /** Stores it even where the default says the same: what was picked stays, whatever a later default is. */
    private void set(@NonNull Effect effect, boolean on) {
        switch (effect) {
            case REDUCE_IDLE: mPrefs.setLazyModeEnabled(on); break;
            case GLASS_REFRACTION: mPrefs.setFancierGlassEnabled(on); break;
            case LIVE_BLUR: mLiveBlur.store(on); break;
            case WALLPAPER_PARALLAX: mPrefs.setWallpaperParallaxEnabled(on); break;
            case CURSOR_TRAIL: mPrefs.setTerminalCursorTrailEnabled(on); break;
            case TERMINAL_EFFECT:
                // On is one of several effects, which is the user's to pick.
                if (!on) mPrefs.setTerminalRetroEffect(TERMINAL_EFFECT_NONE);
                break;
            default: throw new IllegalArgumentException(effect.name());
        }
    }

    /** Puts every switch where {@code level} has it. */
    public void pick(@NonNull Level level) {
        if (level == Level.LOW_MEMORY) {
            enterLowMemory();
        } else {
            leaveLowMemory();
            setAll(level);
        }
    }

    private void setAll(@NonNull Level level) {
        for (Effect effect : Effect.values()) {
            Boolean at = effect.at(level);
            // A phone that cannot draw the glass keeps the choice for an Android that can.
            if (at != null && !(effect.isGlass() && !mGlassOffered)) set(effect, at);
        }
    }

    /**
     * Where the other switches have to stand once {@code settingId} is flipped by hand, by id, in the
     * order to save them: what would keep it from working goes off and what it needs goes on, so a
     * switch always does what it says ({@link ChangedByHand}).
     */
    @NonNull
    Map<String, String> along(@NonNull String settingId, boolean on) {
        Map<String, String> along = new LinkedHashMap<>();
        if (!on) return along;
        boolean idle = mPrefs.isLazyModeEnabled();
        if (settingId.equals(Effect.GLASS_REFRACTION.settingId)) {
            // Live blur read as off, and stays off until it is asked for.
            if (idle && isStoredOn(Effect.LIVE_BLUR)) along.put(Effect.LIVE_BLUR.settingId, "false");
        } else if (settingId.equals(Effect.LIVE_BLUR.settingId)) {
            if (!isStoredOn(Effect.GLASS_REFRACTION)) along.put(Effect.GLASS_REFRACTION.settingId, "true");
        } else {
            return along;
        }
        if (idle) along.put(Effect.REDUCE_IDLE.settingId, "false");
        return along;
    }

    /** Low memory's mark goes where the flipped switch, or one it held off, would be kept from working by it. */
    void unmarkFor(@NonNull String settingId, boolean on) {
        // The glass switches Reduce idle activity held off come back as they were, so nothing else may hold them.
        if (settingId.equals(Effect.REDUCE_IDLE.settingId) ? !on : on && settingId.equals(Effect.LIVE_BLUR.settingId)) unmark();
    }

    /** Low memory's mark alone keeps glass from following what moves; its record stays, to leave by. */
    private void unmark() {
        if (mPrefs.isLowMemoryPresetEnabled()) mPrefs.setLowMemoryPresetEnabled(false);
    }

    /** Back to what this phone starts on: everything, with Live blur as its default has it. */
    public void reset() {
        pick(Level.BALANCED);
        mLiveBlur.forget();
    }

    /** Every stored key {@link #level} reads. */
    @NonNull
    public static Set<String> storedKeys() {
        return new HashSet<>(Arrays.asList(SettingDeclarations.REDUCE_IDLE.key,
            SettingDeclarations.GLASS_REFRACTION.key, TERMUX_APP.KEY_LIVE_BLUR,
            SettingDeclarations.WALLPAPER_PARALLAX.key, SettingDeclarations.CURSOR_TRAIL.key,
            SettingDeclarations.TERMINAL_EFFECT.key, TERMUX_APP.KEY_LOW_MEMORY_PRESET,
            TERMUX_APP.KEY_LOW_MEMORY_PRESET_SNAPSHOT));
    }

    /**
     * Sets Low memory and records every stored key it changed, with what it held and what it holds
     * now, so {@link #leaveLowMemory} can put back what the user has not changed since.
     */
    private void enterLowMemory() {
        SharedPreferences store = mPrefs.getSharedPreferences();
        if (store == null) return;
        Record record = Record.read(mPrefs.getLowMemoryPresetSnapshot());
        // A Look put on by hand since is the one to come back to.
        if (record.lookChanged(store.getAll())) record.forgetLook();
        Map<String, ?> before = new HashMap<>(store.getAll());
        wearLook();
        Map<String, ?> dressed = new HashMap<>(store.getAll());
        record.add(before, dressed, true);
        // What the editor's Terminal Opacity slider writes: the terminal's own key, and the copy
        // wallpaper mode restores from. The other surfaces keep the Look's opacity.
        mPrefs.setTerminalBackgroundOpacity(TERMINAL_OPACITY_PERCENT);
        // Frosted names its own glass motion; the classic one moves least.
        mPrefs.setSurfaceGlassMotion(TERMUX_APP.GLASS_MOTION_CLASSIC);
        setAll(Level.LOW_MEMORY);
        record.add(dressed, store.getAll(), false);
        record.complete(store.getAll());
        mPrefs.setLowMemoryPresetSnapshot(record.write());
        mPrefs.setLowMemoryPresetEnabled(true);
    }

    /**
     * Puts back what Low memory replaced, but for what was changed by hand since, and forgets it.
     * With no record only its mark goes. False when there was nothing of it to leave.
     */
    public boolean leaveLowMemory() {
        SharedPreferences store = mPrefs.getSharedPreferences();
        if (store == null) return false;
        boolean left = mPrefs.isLowMemoryPresetEnabled() || !mPrefs.getLowMemoryPresetSnapshot().isEmpty();
        Record record = Record.read(mPrefs.getLowMemoryPresetSnapshot());
        SharedPreferences.Editor editor = store.edit();
        record.restore(editor, store.getAll());
        editor.apply();
        if (!mPrefs.getLowMemoryPresetSnapshot().isEmpty()) mPrefs.setLowMemoryPresetSnapshot(null);
        unmark();
        return left;
    }

    private void wearLook() {
        for (SurfacePresets.Preset look : SurfacePresets.presets()) {
            if (LOW_MEMORY_LOOK.equals(look.id)) SurfacePresets.apply(mPrefs, look);
        }
        // The Look the glass wears is the Trmx store's: a pick there is what changes it (the
        // keys above are the older fallbacks).
        com.termux.app.chrome.SheetLook.trmxLook(mPrefs).pick(LOW_MEMORY_LOOK, true);
    }

    /** What Low memory replaced: each stored key with what it held and what Low memory wrote. */
    private static final class Record {

        /** Marks a record that also says what was written; one without it is from an older build. */
        private static final String VERSION = "v";
        private static final String KEYS = "keys";

        /**
         * What every older build wrote, whose record says only what was there before: with it a change
         * made by hand since is told apart. The rest is the Look's, which changed if its name did.
         */
        private static final Map<String, Object> OLDER_WROTE = new HashMap<>();
        static {
            OLDER_WROTE.put(SettingDeclarations.REDUCE_IDLE.key, true);
            OLDER_WROTE.put(SettingDeclarations.WALLPAPER_PARALLAX.key, false);
            OLDER_WROTE.put(SettingDeclarations.CURSOR_TRAIL.key, false);
            OLDER_WROTE.put(SettingDeclarations.TERMINAL_EFFECT.key, TERMINAL_EFFECT_NONE);
            OLDER_WROTE.put(TERMUX_APP.KEY_TERMINAL_BG_OPACITY, TERMINAL_OPACITY_PERCENT);
            OLDER_WROTE.put(TERMUX_APP.KEY_WALLPAPER_ENABLED_TERMINAL_BACKGROUND_OPACITY, TERMINAL_OPACITY_PERCENT);
            OLDER_WROTE.put(StoredTrmxLookStore.KEY_LOOK, LOW_MEMORY_LOOK);
        }

        private static final class Held {
            @NonNull JSONArray before;
            /** Null where an older build's record does not tell: that key goes back as it did there. */
            @Nullable JSONArray written;
            /** Part of the Look: it goes back whole or not at all. */
            boolean look;

            Held(@NonNull JSONArray before) {
                this.before = before;
            }
        }

        private final Map<String, Held> mHeld = new HashMap<>();

        /** An unreadable record is treated as none. */
        @NonNull
        static Record read(@NonNull String stored) {
            Record record = new Record();
            if (stored.isEmpty()) return record;
            try {
                JSONObject json = new JSONObject(stored);
                boolean older = !json.has(VERSION), named = false, dressed = false;
                JSONObject keys = older ? json : json.getJSONObject(KEYS);
                for (Iterator<String> names = keys.keys(); names.hasNext(); ) {
                    String key = names.next();
                    if (isOwnKey(key)) continue;
                    Held held;
                    if (older) {
                        held = new Held(keys.getJSONArray(key));
                        Object wrote = OLDER_WROTE.get(key);
                        if (wrote != null) held.written = encode(wrote);
                        held.look = wrote == null || key.equals(StoredTrmxLookStore.KEY_LOOK);
                    } else {
                        JSONObject each = keys.getJSONObject(key);
                        held = new Held(each.getJSONArray("before"));
                        held.written = each.getJSONArray("written");
                        held.look = each.optBoolean("look");
                    }
                    record.mHeld.put(key, held);
                    named |= key.equals(StoredTrmxLookStore.KEY_LOOK);
                    dressed |= older && key.startsWith(StoredTrmxLookStore.PREFIX);
                }
                if (dressed && !named) {
                    // Frosted was worn already, so that build had no new name to record.
                    Held look = new Held(encode(LOW_MEMORY_LOOK));
                    look.written = look.before;
                    look.look = true;
                    record.mHeld.put(StoredTrmxLookStore.KEY_LOOK, look);
                }
            } catch (JSONException e) {
                record.mHeld.clear();
            }
            return record;
        }

        @NonNull
        String write() {
            try {
                JSONObject keys = new JSONObject();
                for (Map.Entry<String, Held> entry : mHeld.entrySet()) {
                    Held held = entry.getValue();
                    JSONObject each = new JSONObject().put("before", held.before)
                        .put("written", held.written);
                    if (held.look) each.put("look", true);
                    keys.put(entry.getKey(), each);
                }
                return new JSONObject().put(VERSION, 2).put(KEYS, keys).toString();
            } catch (JSONException e) {
                return "";
            }
        }

        /** Records what changed from {@code before} to {@code after}, keeping what a key held first. */
        void add(@NonNull Map<String, ?> before, @NonNull Map<String, ?> after, boolean look) {
            Set<String> keys = new HashSet<>(before.keySet());
            keys.addAll(after.keySet());
            for (String key : keys) {
                if (isOwnKey(key) || Objects.equals(before.get(key), after.get(key))) continue;
                JSONArray was = encode(before.get(key));
                Held held = mHeld.get(key);
                if (held == null || held.written != null && !same(held.written, was)) {
                    held = new Held(was);
                    mHeld.put(key, held);
                }
                held.written = encode(after.get(key));
                held.look = look;
            }
        }

        /** Low memory has just been set again, so what an older build left unsaid is what stands now. */
        void complete(@NonNull Map<String, ?> now) {
            for (Map.Entry<String, Held> entry : mHeld.entrySet()) {
                Held held = entry.getValue();
                if (held.written == null) held.written = encode(now.get(entry.getKey()));
            }
        }

        boolean lookChanged(@NonNull Map<String, ?> now) {
            for (Map.Entry<String, Held> entry : mHeld.entrySet()) {
                if (entry.getValue().look && changed(entry.getValue(), now.get(entry.getKey()))) return true;
            }
            return false;
        }

        void forgetLook() {
            mHeld.values().removeIf(held -> held.look);
        }

        void restore(@NonNull SharedPreferences.Editor editor, @NonNull Map<String, ?> now) {
            boolean keepLook = lookChanged(now);
            for (Map.Entry<String, Held> entry : mHeld.entrySet()) {
                Held held = entry.getValue();
                if (held.look ? keepLook : changed(held, now.get(entry.getKey()))) continue;
                try {
                    put(editor, entry.getKey(), held.before);
                } catch (JSONException ignored) {
                    // A value that does not read stays as it is.
                }
            }
        }

        private static boolean changed(@NonNull Held held, @Nullable Object now) {
            return held.written != null && !same(held.written, encode(now));
        }

        private static boolean same(@NonNull JSONArray one, @NonNull JSONArray other) {
            return one.toString().equals(other.toString());
        }

        private static boolean isOwnKey(@NonNull String key) {
            return TERMUX_APP.KEY_LOW_MEMORY_PRESET.equals(key)
                || TERMUX_APP.KEY_LOW_MEMORY_PRESET_SNAPSHOT.equals(key);
        }

        /** A stored value as [type, value]; type "x" is a key that held nothing. */
        @NonNull
        private static JSONArray encode(@Nullable Object value) {
            JSONArray out = new JSONArray();
            if (value == null) return out.put("x");
            if (value instanceof Boolean) return out.put("b").put(value);
            if (value instanceof Integer) return out.put("i").put(value);
            if (value instanceof Long) return out.put("l").put(value);
            // As text: a float read back from JSON is a double, which prints otherwise.
            if (value instanceof Float) return out.put("f").put(String.valueOf(value));
            if (value instanceof Set) {
                Collection<String> sorted = new TreeSet<>();
                for (Object each : (Set<?>) value) sorted.add(String.valueOf(each));
                return out.put("s").put(new JSONArray(sorted));
            }
            return out.put("t").put(value);
        }

        private static void put(@NonNull SharedPreferences.Editor editor, @NonNull String key,
                                @NonNull JSONArray encoded) throws JSONException {
            switch (encoded.getString(0)) {
                case "b": editor.putBoolean(key, encoded.getBoolean(1)); break;
                case "i": editor.putInt(key, encoded.getInt(1)); break;
                case "l": editor.putLong(key, encoded.getLong(1)); break;
                case "f": editor.putFloat(key, (float) encoded.getDouble(1)); break;
                case "t": editor.putString(key, encoded.getString(1)); break;
                case "s":
                    JSONArray items = encoded.getJSONArray(1);
                    Set<String> set = new HashSet<>();
                    for (int i = 0; i < items.length(); i++) set.add(items.getString(i));
                    editor.putStringSet(key, set);
                    break;
                default: editor.remove(key); break;
            }
        }
    }
}
