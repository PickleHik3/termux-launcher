package com.termux.app.settings;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.settings.EffectsPreset.Level;

/** Effects presets held in memory, for the tests that only need the setting to be there. */
public final class MemoryPresets implements EffectsPresetAdapter.Presets {

    private Level mLevel = Level.BALANCED;

    @Nullable @Override public Level level() { return mLevel; }
    @Override public boolean offers(@NonNull Level level) { return true; }
    @Override public void pick(@NonNull Level level) { mLevel = level; }
    @Override public boolean leaveLowMemory() {
        boolean left = mLevel == Level.LOW_MEMORY;
        if (left) mLevel = Level.BALANCED;
        return left;
    }
    @Override public void reset() { mLevel = Level.BALANCED; }
}
