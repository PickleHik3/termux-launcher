package com.termux.app.setup;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.fonts.FontCatalog;
import com.termux.app.fonts.FontDownloader;
import com.termux.app.fonts.FontInstallCoordinator;
import com.termux.app.fonts.FontInstaller;
import com.termux.app.fonts.FontSettings;
import com.termux.app.fonts.TerminalSampleView;
import com.termux.app.terminal.TerminalFontConfig;
import com.termux.app.terminal.TerminalFontLoader;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * The terminal font the first launch asked for: what it offers, how it looks before it is here,
 * and whether it still has to arrive. The font in use stays until the new one is installed.
 */
public final class FirstFont {

    private static final String LOG_TAG = "FirstFont";
    /** The font there is now, whatever it is. */
    static final String KEEP = "";
    /** What a new install starts on. */
    static final String FRESH = "maple-mono";
    static final int FRESH_SIZE_DP = 14;
    private static final String[] OFFERED = {FRESH, "jetbrains-mono", "fira-code"};
    /** The prefix keeps these out of a settings backup. */
    private static final String KEY_ASKED = "first_run_font_asked";
    private static final String KEY_BEFORE = "first_run_font_before";

    /** How the font asked for stands. */
    public enum State { NONE, INSTALLING, FAILED }

    private FirstFont() {}

    /** The families on offer besides the font there is now, which may be one of them. */
    @NonNull
    static List<FontCatalog.Family> offered(@NonNull Context context) {
        List<FontCatalog.Family> families = new ArrayList<>();
        FontCatalog.Result catalog = FontCatalog.load(context);
        String now = new FontSettings(context).getActiveFamilyId();
        for (String id : OFFERED) {
            FontCatalog.Family family = catalog.family(id);
            if (family != null && !id.equals(now)) families.add(family);
        }
        return families;
    }

    /** The family in use when the app manages the terminal's font, else null. */
    @Nullable
    static FontCatalog.Family inUse(@NonNull Context context) {
        String now = new FontSettings(context).getActiveFamilyId();
        return now.isEmpty() ? null : FontCatalog.load(context).family(now);
    }

    /** Nothing is configured: the terminals wear Android's own monospace. */
    static boolean isAndroids() {
        return TerminalFontLoader.load(TerminalFontConfig.load()).regular == Typeface.MONOSPACE;
    }

    static boolean isInstalled(@NonNull FontCatalog.Family family) {
        return new FontInstaller().isInstalled(family);
    }

    /** Dresses {@code sample} in {@code family}: its own file once here, the few letters shipped before. */
    static void show(@NonNull TerminalSampleView sample, @Nullable FontCatalog.Family family) {
        if (family == null) {
            sample.showTerminalFont();
            return;
        }
        Typeface face = null;
        try {
            face = isInstalled(family)
                ? Typeface.createFromFile(new File(new FontInstaller().getFamilyDir(family.id),
                    FontCatalog.FaceSlot.REGULAR.fileName))
                : Typeface.createFromAsset(sample.getContext().getAssets(),
                    "fonts/sample/" + family.id + ".ttf");
        } catch (RuntimeException unreadable) {
            Logger.logStackTraceWithMessage(LOG_TAG, "No sample of " + family.id, unreadable);
        }
        sample.showFace(face == null ? Typeface.MONOSPACE : face);
    }

    /** Puts {@code familyId} on the terminals: at once when it is here, else as soon as it has downloaded. */
    static void start(@NonNull Context context, @NonNull String familyId) {
        FontCatalog.Family family = familyId.equals(KEEP) ? null : FontCatalog.load(context).family(familyId);
        if (family == null) return;
        FontInstallCoordinator fonts = FontInstallCoordinator.getInstance(context);
        FontInstaller.Options options = new FontSettings(context).getOptions(family);
        if (fonts.reapply(family, options)) return;
        SharedPreferences prefs = prefs(context);
        if (prefs != null) prefs.edit().putString(KEY_ASKED, family.id)
            .putString(KEY_BEFORE, new FontSettings(context).getActiveFamilyId()).apply();
        fonts.start(family, options);
    }

    /** Read from what the installer says, so a download the phone cut off shows as failed. */
    @NonNull
    public static State state(@NonNull Context context) {
        SharedPreferences prefs = prefs(context);
        String asked = prefs == null ? "" : prefs.getString(KEY_ASKED, "");
        if (asked == null || asked.isEmpty()) return State.NONE;
        FontDownloader.Progress progress = FontInstallCoordinator.getInstance(context).getLastProgress();
        State state = state(progress != null && progress.isActive(),
            new FontSettings(context).getActiveFamilyId(), prefs.getString(KEY_BEFORE, ""));
        // Settled for good: going back to the font from before is a choice, not a failure.
        if (state == State.NONE) told(context);
        return state;
    }

    /** Any other font than the one from before settles it: the one asked for, or one picked since. */
    @NonNull
    static State state(boolean downloading, @NonNull String now, @Nullable String before) {
        if (downloading) return State.INSTALLING;
        return now.equals(before == null ? "" : before) ? State.FAILED : State.NONE;
    }

    /** Nothing more to say: it arrived, or the user has read that it did not. */
    public static void told(@NonNull Context context) {
        SharedPreferences prefs = prefs(context);
        if (prefs != null) prefs.edit().remove(KEY_ASKED).remove(KEY_BEFORE).apply();
    }

    @Nullable
    private static SharedPreferences prefs(@NonNull Context context) {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
        return prefs == null ? null : prefs.getSharedPreferences();
    }
}
