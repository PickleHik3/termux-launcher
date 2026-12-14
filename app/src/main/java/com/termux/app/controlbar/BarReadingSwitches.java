package com.termux.app.controlbar;

import androidx.annotation.NonNull;

import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.util.EnumSet;
import java.util.Set;

/**
 * The Dock card's Readings row: one switch per reading (Processor, Memory, Battery, Weather, Now
 * playing), each kept under its own {@code bar.show_*} key and on by default. Pure; the activity
 * reads the store through {@link Store}.
 */
public final class BarReadingSwitches {

    private BarReadingSwitches() {}

    /** Reads one switch by its key. */
    public interface Store {
        boolean isOn(@NonNull String key);
    }

    /** The readings that have a switch, in the row's order. */
    public static final ReadingKind[] SWITCHED = {ReadingKind.CPU, ReadingKind.RAM, ReadingKind.BATTERY,
        ReadingKind.WEATHER, ReadingKind.MEDIA};

    /** The key {@code kind}'s switch is kept under. */
    @NonNull
    public static String keyOf(@NonNull ReadingKind kind) {
        switch (kind) {
            case CPU: return TERMUX_APP.KEY_TRMX_BAR_SHOW_CPU;
            case RAM: return TERMUX_APP.KEY_TRMX_BAR_SHOW_RAM;
            case WEATHER: return TERMUX_APP.KEY_TRMX_BAR_SHOW_WEATHER;
            case MEDIA: return TERMUX_APP.KEY_TRMX_BAR_SHOW_MEDIA;
            case BATTERY:
            default: return TERMUX_APP.KEY_TRMX_BAR_SHOW_BATTERY;
        }
    }

    /** Whether {@code key} is one of the switches' keys. */
    public static boolean isSwitchKey(String key) {
        if (key == null) return false;
        for (ReadingKind kind : SWITCHED) if (keyOf(kind).equals(key)) return true;
        return false;
    }

    /** The readings switched off. */
    @NonNull
    public static Set<ReadingKind> off(@NonNull Store store) {
        Set<ReadingKind> off = EnumSet.noneOf(ReadingKind.class);
        for (ReadingKind kind : SWITCHED) if (!store.isOn(keyOf(kind))) off.add(kind);
        return off;
    }

    /** The readings switched on as their stored words joined by commas, "-" for none (the edit step's value). */
    @NonNull
    public static String shownList(@NonNull Store store) {
        StringBuilder out = new StringBuilder();
        for (ReadingKind kind : SWITCHED) {
            if (!store.isOn(keyOf(kind))) continue;
            if (out.length() > 0) out.append(',');
            out.append(kind.key());
        }
        return out.length() == 0 ? "-" : out.toString();
    }

    /** Whether {@code kind} is in a {@link #shownList} value. */
    public static boolean listed(@NonNull String list, @NonNull ReadingKind kind) {
        for (String word : list.split(",")) if (word.equals(kind.key())) return true;
        return false;
    }

    /** {@code list} with {@code kind} switched to {@code on}, in the row's order. */
    @NonNull
    public static String toggled(@NonNull String list, @NonNull ReadingKind kind, boolean on) {
        return shownList(key -> {
            for (ReadingKind k : SWITCHED) {
                if (keyOf(k).equals(key)) return k == kind ? on : listed(list, k);
            }
            return false;
        });
    }
}
