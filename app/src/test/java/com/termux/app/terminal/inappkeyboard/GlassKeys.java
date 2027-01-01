package com.termux.app.terminal.inappkeyboard;

import android.content.Context;
import android.graphics.Color;

import com.termux.app.chrome.GlassLook;
import com.termux.app.chrome.LegibilityLevel;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import juloo.keyboard2.Theme;

/** The keyboard's glass palettes for tests: what is left out is as on a new install, before anything is measured. */
public final class GlassKeys {

    private GlassKeys() {}

    public static Theme.Palette palette(Context context, String variant) {
        return palette(context, variant, GlassLook.SCHEME);
    }

    public static Theme.Palette palette(Context context, String variant, GlassLook look) {
        return palette(context, variant, look, new int[0]);
    }

    public static Theme.Palette palette(Context context, String variant, GlassLook look, int face) {
        return palette(context, variant, look, Color.alpha(face) == 0 ? new int[0] : new int[] {face});
    }

    public static Theme.Palette palette(Context context, String variant, GlassLook look, int[] faces) {
        return palette(context, variant, look, faces, TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_KEY_OPACITY);
    }

    public static Theme.Palette palette(Context context, String variant, GlassLook look, int[] faces,
                                        int keyOpacityPercent) {
        return palette(context, variant, look, faces, keyOpacityPercent, InAppKeyboardPaletteFactory.TONE_ANY);
    }

    public static Theme.Palette palette(Context context, String variant, GlassLook look, int[] faces,
                                        int keyOpacityPercent, int tone) {
        return InAppKeyboardPaletteFactory.createGlass(InAppKeyboardPaletteFactory.glassInputs(context, variant,
            look, faces, keyOpacityPercent, tone,
            InAppKeyboardPaletteFactory.textContrast(LegibilityLevel.DEFAULT)));
    }
}
