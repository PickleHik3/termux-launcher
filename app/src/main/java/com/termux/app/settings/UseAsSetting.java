package com.termux.app.settings;

import android.content.Context;

import androidx.annotation.NonNull;

import com.termux.app.wall.UseAs;
import com.termux.app.wall.WallPagesStore;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

/**
 * Use as as it is stored, for the screens that only hold a {@link Context} (Settings, the welcome
 * sheet). What each answer means is {@link UseAs}'s; this only reads and writes the preference.
 */
public final class UseAsSetting {

    private UseAsSetting() {}

    /** The stored Use as; Home screen when the store cannot be read. */
    @NonNull
    public static UseAs read(@NonNull Context context) {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
        return UseAs.read(prefs == null ? null : prefs.getUseAs());
    }

    /** Stores {@code useAs}; the launcher's preference listener applies it to the wall. */
    public static void write(@NonNull Context context, @NonNull UseAs useAs) {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
        if (prefs == null) return;
        prefs.setUseAs(useAs.value);
        // Terminal only sets the Home pages aside, Home screen brings them back: the pages and
        // their ids stay, so nothing a page holds is lost. The launcher's store hears the write.
        WallPagesStore.open(context).edit(pages ->
            useAs.showsHomePage() ? pages.attachDetached() : pages.detachHomes());
        // Under Terl, Home screen starts on Home again: Terminal only had made the terminal the
        // start (the welcome sheet writes it), and that must not outlive the choice.
        if (useAs.showsHomePage() && prefs.isTerlDesktopEnabled()
                && !TERMUX_APP.LAUNCHER_START_IN_HOME.equals(prefs.getLauncherStartIn())) {
            prefs.setLauncherStartIn(TERMUX_APP.LAUNCHER_START_IN_HOME);
        }
    }
}
