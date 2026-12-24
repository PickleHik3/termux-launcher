package com.termux.app.settings;

import android.content.Context;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.chrome.LiveBlurPolicy;
import com.termux.app.settings.EffectsPreset.Level;

import java.util.List;

/** What Settings and the first launch call each Effects preset, and say it gives. */
public final class EffectsWords {

    private EffectsWords() {}

    @NonNull
    public static CharSequence label(@NonNull Context context, @NonNull Level level) {
        switch (level) {
            case LOW_MEMORY: return context.getText(R.string.effects_low_memory);
            case BALANCED: return context.getText(R.string.effects_balanced);
            default: return context.getText(R.string.effects_full);
        }
    }

    /** The labels of the presets {@code values} names, as the registry spells them. */
    @NonNull
    public static CharSequence[] labels(@NonNull Context context, @NonNull List<String> values) {
        CharSequence[] labels = new CharSequence[values.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = values.get(i);
            for (Level level : Level.values())
                if (level.value.equals(values.get(i))) labels[i] = label(context, level);
        }
        return labels;
    }

    /** What {@code level} gives on this phone; null is the user's own mix. */
    @NonNull
    public static CharSequence line(@NonNull Context context, @Nullable Level level) {
        if (level == null) return context.getText(R.string.effects_own_mix_line);
        switch (level) {
            case LOW_MEMORY: return context.getText(R.string.effects_low_memory_line);
            case BALANCED: return context.getText(LiveBlurPolicy.offered(Build.VERSION.SDK_INT)
                ? R.string.effects_balanced_line : R.string.effects_balanced_line_no_glass);
            default: return context.getText(R.string.effects_full_line);
        }
    }
}
