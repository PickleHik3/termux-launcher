package com.termux.app.controlbar;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.model.ReadingKind;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.util.EnumSet;
import java.util.Set;

/**
 * One switch per reading (Processor, Memory, Battery, Weather, Now playing), each kept under its own
 * {@code bar.show_*} key and on by default: whether the shipped Docks hold it. A Dock the user
 * arranged holds its own items. Pure; the store is read through {@link Store}.
 */
public final class BarReadingSwitches {

    private BarReadingSwitches() {}

    /** Reads one switch by its key. */
    public interface Store {
        boolean isOn(@NonNull String key);
    }

    /** The readings that have a switch. */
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
}
