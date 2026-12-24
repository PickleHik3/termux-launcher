package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.preference.SwitchPreferenceCompat;

import com.termux.R;
import com.termux.app.chrome.WallpaperPictureReader;
import com.termux.app.fragments.settings.termux.PerformanceRowPolicy.Reason;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

/**
 * Shows a switch {@link PerformanceRowPolicy} may turn down: free, with what it gives and gives up,
 * or greyed and off with why. Every page that has such a row shows it through here.
 */
public final class PerformanceRows {

    private PerformanceRows() {}

    /** What the policy asks about, as it stands now. */
    @NonNull
    public static PerformanceRowPolicy.Facts facts(@NonNull Context context,
                                                   @NonNull TermuxAppSharedPreferences prefs) {
        return new PerformanceRowPolicy.Facts(Build.VERSION.SDK_INT,
            prefs.isLazyModeEnabled(), prefs.isLowMemoryPresetEnabled(),
            WallpaperPictureReader.managedPictureOnScreen(context, prefs),
            prefs.isFancierGlassEnabled(), prefs.isUseSystemWallpaperEnabled());
    }

    /**
     * Shows {@code row} as {@code stored}, with what it gives when on ({@code onSummary}) and what it
     * gives up when off ({@code offSummary}); a greyed row says why in both states instead. The
     * switch's own on and off summaries are what a switch row shows, so both are set, never the
     * plain summary.
     */
    public static void show(@NonNull SwitchPreferenceCompat row, boolean stored, @NonNull Reason reason,
                            @StringRes int onSummary, @StringRes int offSummary) {
        row.setEnabled(reason.enabled());
        String on = summary(row.getContext(), reason, onSummary);
        String off = summary(row.getContext(), reason, offSummary);
        if (!on.contentEquals(String.valueOf(row.getSummaryOn()))) row.setSummaryOn(on);
        if (!off.contentEquals(String.valueOf(row.getSummaryOff()))) row.setSummaryOff(off);
        // A row shown off is not persisted while it is, so the stored choice is left alone; once
        // persisting again, setting it back writes only the value that is already stored.
        check(row, !reason.shownOff() && stored);
        row.setPersistent(!reason.shownOff());
    }

    /**
     * Moves {@code row} to {@code on} without saving it: it only shows what is stored, and a save
     * would run the setting's refresh, which shows the rows once more.
     */
    public static void check(@NonNull SwitchPreferenceCompat row, boolean on) {
        row.setPersistent(false);
        if (row.isChecked() != on) row.setChecked(on);
        row.setPersistent(true);
    }

    /** {@code reason} in words, or {@code normalSummary} when the row is free. */
    @NonNull
    static String summary(@NonNull Context context, @NonNull Reason reason, @StringRes int normalSummary) {
        return context.getString(reason.textRes == 0 ? normalSummary : reason.textRes);
    }
}
