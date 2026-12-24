package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The short picture a mode's button plays the first time the mode is turned that way, one each: what
 * the mode does shows only on the next gesture, so the button says it once. Shown once for good; its
 * hint plays it again.
 */
public enum DockCue {
    FIT_ON("fit_on", DockModes.Mode.FIT_PANES, true),
    FIT_OFF("fit_off", DockModes.Mode.FIT_PANES, false),
    AUTO_TILE_ON("auto_tile_on", DockModes.Mode.AUTO_TILE, true),
    AUTO_TILE_OFF("auto_tile_off", DockModes.Mode.AUTO_TILE, false),
    NAVIGATION("navigation", DockModes.Mode.NAVIGATION, true),
    TRACKPAD("trackpad", DockModes.Mode.TRACKPAD, true);

    /** Where the cues already shown are kept: their keys, separated by commas. */
    public interface Store {
        @Nullable String read();

        void write(@NonNull String shown);
    }

    /** Its name in {@link Store}. */
    @NonNull final String key;
    @NonNull final DockModes.Mode mode;
    final boolean on;

    DockCue(@NonNull String key, @NonNull DockModes.Mode mode, boolean on) {
        this.key = key;
        this.mode = mode;
        this.on = on;
    }

    /** The cue of {@code mode} turned {@code on}; null for a mode left, which shows by itself. */
    @Nullable
    static DockCue of(@NonNull DockModes.Mode mode, @Nullable Boolean on) {
        for (DockCue cue : values()) if (on != null && cue.mode == mode && cue.on == on) return cue;
        return null;
    }

    /** What it plays; {@code beside}: a new pane goes on the right of the one in front here, not below. */
    @NonNull
    DockScene scene(boolean beside) {
        switch (this) {
            case FIT_ON: return DockScene.FIT_ON;
            case FIT_OFF: return DockScene.FIT_OFF;
            case AUTO_TILE_ON: return beside ? DockScene.JOIN_BESIDE : DockScene.JOIN_BELOW;
            case AUTO_TILE_OFF: return DockScene.NEW_WINDOW;
            case NAVIGATION: return DockScene.NAVIGATION;
            default: return DockScene.TRACKPAD;
        }
    }

    /** Takes this cue's one showing from {@code store}: true the first time, false ever after. */
    boolean take(@NonNull Store store) {
        String shown = store.read();
        String kept = shown == null ? "" : shown.trim();
        for (String each : kept.split(",")) if (key.equals(each.trim())) return false;
        store.write(kept.isEmpty() ? key : kept + ',' + key);
        return true;
    }
}
