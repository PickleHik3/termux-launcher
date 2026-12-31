package com.termux.app.settings;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.settings.EffectsPreset.Level;
import com.termux.shared.termux.settings.registry.SettingAdapter;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingRefresh;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The Effects presets as a setting ({@link EffectsPreset}): reading it names where the effects' own
 * switches stand, setting it moves them. It holds nothing itself, so a settings file carries the
 * switches and not this.
 */
public final class EffectsPresetAdapter implements SettingAdapter {

    /** The id the registry lists it under. */
    public static final String ID = "battery.effects";
    /** The on-off switch Low memory was before it became one of three: scripts still name it. */
    static final String LOW_MEMORY_ID = "battery.low_memory_preset";

    /** What it reads as while the switches match no preset. */
    public static final String CUSTOM = "custom";

    /** The presets as the adapter drives them; the device's are {@link EffectsPreset}. */
    public interface Presets {
        /** Null for the user's own mix. */
        @Nullable
        Level level();

        boolean offers(@NonNull Level level);

        void pick(@NonNull Level level);

        /** Leaves Low memory, back to what it replaced. */
        /** False when there was nothing of it to leave. */
        boolean leaveLowMemory();

        /** Back to what the phone starts on. */
        void reset();
    }

    // Both presets stay a reload: each writes many settings at once, and some of those (Live blur) need one.
    private static final SettingDeclaration LOW_MEMORY = SettingDeclaration.bool(LOW_MEMORY_ID,
        SettingDeclaration.Store.APP_PREFERENCES, "low_memory_preset", false, SettingRefresh.RESTYLE)
        .notExported().notOffered();

    @NonNull private final Presets mPresets;
    /** Names the presets this phone has. */
    @NonNull private final SettingDeclaration mDeclaration;

    public EffectsPresetAdapter(@NonNull Presets presets) {
        mPresets = presets;
        List<String> levels = new ArrayList<>();
        for (Level level : Level.values()) if (presets.offers(level)) levels.add(level.value);
        mDeclaration = SettingDeclaration.choice(ID, SettingDeclaration.Store.APP_PREFERENCES,
            "effects_preset", levels, levels, Level.BALANCED.value, true, SettingRefresh.RESTYLE)
            .described("Effects", "Sets the glass, wallpaper and terminal effects together.")
            .shownAs(String.join(", ", levels) + "; reads custom for your own mix",
                "full on a phone with more than 6 GB of RAM, else balanced")
            .saidAs("my phone feels slow", "my battery drains too fast",
                "the launcher uses too much memory", "make it lighter for my old phone",
                "turn all the effects on")
            .notExported().notOffered();
    }

    @NonNull
    public static Presets over(@NonNull EffectsPreset presets) {
        return new Presets() {
            @Nullable @Override public Level level() { return presets.level(); }
            @Override public boolean offers(@NonNull Level level) { return presets.offers(level); }
            @Override public void pick(@NonNull Level level) { presets.pick(level); }
            @Override public boolean leaveLowMemory() { return presets.leaveLowMemory(); }
            @Override public void reset() { presets.reset(); }
        };
    }

    @Nullable
    @Override
    public SettingDeclaration declaration(@NonNull String id) {
        return ID.equals(id) ? mDeclaration : LOW_MEMORY_ID.equals(id) ? LOW_MEMORY : null;
    }

    @NonNull
    @Override
    public List<SettingDeclaration> declarations() {
        return Collections.singletonList(mDeclaration);
    }

    @NonNull
    @Override
    public String get(@NonNull SettingDeclaration declaration) {
        Level level = mPresets.level();
        if (declaration == LOW_MEMORY) return String.valueOf(level == Level.LOW_MEMORY);
        return level == null ? CUSTOM : level.value;
    }

    /** It only names where other settings stand. */
    @Override
    public boolean overrides(@NonNull SettingDeclaration declaration) {
        return false;
    }

    @Nullable
    @Override
    public SettingsRegistry.Refusal check(@NonNull SettingDeclaration declaration, @NonNull String value) {
        return declaration.choices.contains(word(value)) ? null : new SettingsRegistry.Refusal(
            declaration.id + " is one of " + String.join(", ", declaration.choices),
            String.join(", ", declaration.choices));
    }

    @NonNull
    @Override
    public SettingsRegistry.Outcome set(@NonNull SettingDeclaration declaration, @NonNull String value) {
        SettingsRegistry.Refusal refusal = check(declaration, value);
        if (refusal != null) return refusal;
        String old = get(declaration);
        String now = word(value);
        if (declaration == LOW_MEMORY && now.equals("false")) {
            // What it left behind goes too once a switch was flipped since, and the screen has to follow.
            if (mPresets.leaveLowMemory()) old = "true";
        } else if (!old.equals(now)) {
            mPresets.pick(declaration == LOW_MEMORY ? Level.LOW_MEMORY : levelOf(now));
        }
        return new SettingsRegistry.Change(declaration, old, now);
    }

    @NonNull
    @Override
    public SettingsRegistry.Outcome reset(@NonNull SettingDeclaration declaration) {
        if (declaration == LOW_MEMORY) return set(declaration, "false");
        String old = get(declaration);
        mPresets.reset();
        return new SettingsRegistry.Change(declaration, old, get(declaration));
    }

    @NonNull
    private static String word(@NonNull String value) {
        return value.trim().toLowerCase(Locale.ROOT);
    }

    @NonNull
    private static Level levelOf(@NonNull String value) {
        for (Level level : Level.values()) if (level.value.equals(value)) return level;
        throw new IllegalArgumentException(value);
    }
}
