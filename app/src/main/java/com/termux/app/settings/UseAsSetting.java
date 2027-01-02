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
        UseAs was = UseAs.read(prefs.getUseAs());
        // Terminal first opens on Workspace 1; leaving it opens on Home again (Terminal only
        // reads no Start in, so the Home it keeps is what a later Home screen opens on).
        if (useAs.opensOnWorkspace()) {
            prefs.setLauncherStartIn(TERMUX_APP.LAUNCHER_START_IN_TERMINAL);
        } else if (was.opensOnWorkspace()) {
            prefs.setLauncherStartIn(TERMUX_APP.LAUNCHER_START_IN_HOME);
        }
        prefs.setUseAs(useAs.value);
        takePages(context);
    }

    /**
     * Has the Home pages stand as the stored Use as says: Terminal only sets them aside, Home screen brings them
     * back. The pages and their ids stay, so nothing a page holds is lost, and the launcher's store hears the
     * write. For a writer of the preference itself, as a saved state of the launcher is.
     */
    public static void takePages(@NonNull Context context) {
        UseAs useAs = read(context);
        WallPagesStore.open(context).edit(pages ->
            useAs.showsHomePage() ? pages.attachDetached() : pages.detachHomes());
    }
}
