package com.termux.app.setup;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.io.File;

/**
 * Whether the user is still to be told that new terminals open in Fish: from the moment the first
 * launch asks for the Trmx setup until they have read it or opened one, through restarts and a
 * retried install.
 */
public final class ShellNews {

    /** The prefix keeps it out of a settings backup. */
    private static final String KEY = "first_run_shell_asked";

    private ShellNews() {}

    static void asked(@NonNull Context context) {
        SharedPreferences prefs = prefs(context);
        if (prefs != null) prefs.edit().putBoolean(KEY, true).apply();
    }

    public static void told(@NonNull Context context) {
        SharedPreferences prefs = prefs(context);
        if (prefs != null) prefs.edit().remove(KEY).apply();
    }

    /** A terminal opened: once the setup is in, it is the news itself. */
    public static void terminalOpened(@NonNull Context context) {
        if (!ready(context)) return;
        told(context);
        com.termux.app.setup.progress.SetupProgress.checkSoon(context);
    }

    /** Asked for, and there now. */
    public static boolean ready(@NonNull Context context) {
        SharedPreferences prefs = prefs(context);
        return prefs != null && prefs.getBoolean(KEY, false)
            && LoginShell.isTrmx(new File(TermuxConstants.TERMUX_HOME_DIR_PATH));
    }

    @Nullable
    private static SharedPreferences prefs(@NonNull Context context) {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
        return prefs == null ? null : prefs.getSharedPreferences();
    }
}
