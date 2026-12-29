package com.termux.app.editmode;

import androidx.annotation.NonNull;

import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.registry.SettingDeclarations;

/** The screen effect's settings as the Workspace card holds them ({@link EditSession.Keyed}). */
public final class EffectSettings {

    private EffectSettings() {}

    /** The setting {@code key} as stored: an id, or a number for the strength and the curve. */
    @NonNull
    public static Object read(@NonNull TermuxAppSharedPreferences settings, @NonNull String key) {
        switch (key) {
            case EditSession.Keyed.EFFECT: return settings.getTerminalRetroEffect();
            case EditSession.Keyed.CONTROL_STYLE: return settings.getTerminalRetroControls();
            case EditSession.Keyed.EFFECT_STRENGTH: return settings.getTerminalRetroStrength();
            case EditSession.Keyed.EFFECT_CURVE: return settings.getTerminalRetroCurve();
            case EditSession.Keyed.EFFECT_ASSISTANT: return settings.isTerminalRetroOnAssistant() ? 1 : 0;
            default: throw new IllegalArgumentException(key);
        }
    }

    /** Stores {@code value} as the setting {@code key}. */
    public static void write(@NonNull TermuxAppSharedPreferences settings, @NonNull String key, @NonNull Object value) {
        switch (key) {
            case EditSession.Keyed.EFFECT: settings.setTerminalRetroEffect((String) value); break;
            case EditSession.Keyed.CONTROL_STYLE: settings.setTerminalRetroControls((String) value); break;
            case EditSession.Keyed.EFFECT_STRENGTH: settings.setTerminalRetroStrength((Integer) value); break;
            case EditSession.Keyed.EFFECT_CURVE: settings.setTerminalRetroCurve((Integer) value); break;
            case EditSession.Keyed.EFFECT_ASSISTANT: settings.setTerminalRetroOnAssistant((Integer) value != 0); break;
            default: throw new IllegalArgumentException(key);
        }
    }

    /** Whether the stored preference {@code key} is one the card shows beside the effect itself. */
    public static boolean shows(@NonNull String key) {
        return key.equals(SettingDeclarations.TERMINAL_CONTROL_STYLE.key)
            || key.equals(SettingDeclarations.TERMINAL_EFFECT_STRENGTH.key)
            || key.equals(SettingDeclarations.TERMINAL_EFFECT_CURVE.key)
            || key.equals(SettingDeclarations.TERMINAL_EFFECT_ASSISTANT.key)
            || key.equals(SettingDeclarations.TERMINAL_EFFECT_COMPOSITE.key);
    }
}
