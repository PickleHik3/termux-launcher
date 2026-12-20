package com.termux.app.chrome;

import android.content.Context;
import android.provider.Settings;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

/**
 * Android's High contrast text (#518), as a floor under the launcher's own Reading settings: while
 * it is on, text wears at least the top Contrast step ({@link LegibilityLevel#terminalContrast})
 * and glass behind text at least Thicker glass ({@code StoredTrmxLookStore#floorShare}). The
 * user's own values are never written, so turning it off brings back exactly what they had.
 * Read at start-up and on each return to the launcher (the setting has no broadcast of its own).
 */
public final class AndroidReading {
    /** Android's own key for High contrast text (Settings.Secure, hidden; readable at sdk 28). */
    static final String KEY_HIGH_TEXT_CONTRAST = "high_text_contrast_enabled";

    private static volatile boolean sHighContrastText;

    private AndroidReading() {}

    /** Whether Android's High contrast text is on, as last read. */
    public static boolean highContrastText() {
        return sHighContrastText;
    }

    /** Reads the setting again; true when it moved since the last read. Never throws. */
    public static boolean refresh(@NonNull Context context) {
        boolean on;
        try {
            on = Settings.Secure.getInt(context.getContentResolver(), KEY_HIGH_TEXT_CONTRAST, 0) == 1;
        } catch (RuntimeException e) {
            on = false;
        }
        boolean moved = on != sHighContrastText;
        sHighContrastText = on;
        return moved;
    }

    @VisibleForTesting
    public static void setForTest(boolean on) {
        sHighContrastText = on;
    }
}
