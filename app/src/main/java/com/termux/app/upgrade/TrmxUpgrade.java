package com.termux.app.upgrade;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

import com.termux.app.place.LayoutReset;
import com.termux.app.terminal.TerminalWorkspaceStore;
import com.termux.app.tiling.TilingDesktopStore;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.io.File;

/**
 * The one-time upgrade from v1 to Trmx (ADR 0037): the look and the layout start fresh, behaviour
 * settings that still have a row in Trmx keep their values, retired settings go
 * ({@link TrmxUpgradeFates}, {@link TrmxUpgradePlan}). No appearance reset number is raised.
 *
 * <p>Besides the preferences it resets v1's layouts as a new install has them (Home's widget grid
 * stays, {@link LayoutReset}) and deletes v1's arrangement autosave and Trmx's saved desktop, so
 * Trmx opens on its own first arrangement. {@code $HOME} otherwise, {@code $PREFIX},
 * {@code termux.properties}, tlstore items, the Assistant's models and settings, notification
 * history, the wallpaper and Home's pages are not touched.
 */
public final class TrmxUpgrade {

    private TrmxUpgrade() {}

    private static final String LOG_TAG = "TrmxUpgrade";

    /**
     * Runs the upgrade unless this install already has; never throws (a failure is logged and the
     * upgrade runs again next start). The start-up chain calls it before the look steps, as it
     * does {@code AppearanceReset.runAtStartUp}, after the wall's pages are seeded (Start in is
     * read from them).
     *
     * <p>A new install, and one that already ran Trmx through the pre-releases' switch, only
     * store the marker: neither holds anything of v1's to start fresh from.
     *
     * @param freshInstall whether this is a new install's first start
     * @return whether it removed v1's look and layout on this call
     */
    public static boolean runOnce(@NonNull Context context, boolean freshInstall) {
        try {
            TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, false);
            if (prefs == null) return false;
            if (freshInstall) return markDone(prefs.getSharedPreferences());
            return run(context, prefs, TermuxConstants.TERMUX_HOME_DIR);
        } catch (Throwable t) {
            Logger.logStackTraceWithMessage(LOG_TAG, "The upgrade to Trmx failed", t);
            return false;
        }
    }

    @VisibleForTesting
    static boolean run(@NonNull Context context, @NonNull TermuxAppSharedPreferences prefs,
                       @NonNull File homeDir) {
        SharedPreferences store = prefs.getSharedPreferences();
        if (store == null) return false;
        TrmxUpgradePlan plan = TrmxUpgradePlan.of(store.getAll());
        if (!plan.due) return false;
        if (plan.alreadyTrmx) return markDone(store);

        // The layouts are read while their flat copies are still stored, then written whole.
        try {
            LayoutReset.write(context, LayoutReset.prepare(prefs, context));
        } catch (Throwable t) {
            Logger.logStackTraceWithMessage(LOG_TAG, "The layouts were not reset", t);
        }
        File workspaces = new File(new File(homeDir, ".termux"), "workspaces");
        delete(new File(workspaces, TerminalWorkspaceStore.AUTOSAVE_FILE));
        delete(TilingDesktopStore.inHome(homeDir).file());

        // Last, in one commit with the marker: a start that dies before it runs the upgrade again.
        SharedPreferences.Editor editor = store.edit();
        for (String key : plan.removed) editor.remove(key);
        if (!store.getBoolean(KEY_START_IN_CARRIED, false)) {
            String startIn = wallStartIn(context);
            if (startIn != null) editor.putString(TermuxPreferenceConstants.TERMUX_APP.KEY_LAUNCHER_START_IN, startIn);
            editor.putBoolean(KEY_START_IN_CARRIED, true);
        }
        keepOwnKeyboard(store, editor, new File(homeDir, ".termux"));
        editor.putInt(TrmxUpgradePlan.KEY_DONE, TrmxUpgradePlan.VERSION);
        if (!editor.commit()) {
            Logger.logError(LOG_TAG, "The upgrade to Trmx did not write; it runs next start");
            return false;
        }
        Logger.logInfo(LOG_TAG, "Upgraded to Trmx: " + plan.removed.size() + " settings removed");
        return true;
    }

    /**
     * A v1 user's own keyboard ({@code ~/.termux/keyboard/layout.xml}) stays theirs: with no
     * layout chosen yet, the upgrade chooses Custom, which is the one layout that reads the file
     * (#513). Ctrl+Alt stays their leader where the file has no Trmx key.
     */
    private static void keepOwnKeyboard(@NonNull SharedPreferences store,
                                        @NonNull SharedPreferences.Editor editor,
                                        @NonNull File termuxDir) {
        if (store.contains(com.termux.app.terminal.inappkeyboard.TrmxKeyboardLayout.KEY)) return;
        File own = com.termux.app.terminal.inappkeyboard.KeyboardLayoutFiles.overrideFile(termuxDir,
            com.termux.app.terminal.inappkeyboard.LauncherKeyboardLayouts.LAYOUT_MAIN);
        if (own == null || !own.isFile()) return;
        editor.putString(com.termux.app.terminal.inappkeyboard.TrmxKeyboardLayout.KEY,
            com.termux.app.terminal.inappkeyboard.TrmxKeyboardLayout.CUSTOM);
        editor.putString(com.termux.app.terminal.inappkeyboard.TrmxKeyboardLayout.BASE_KEY,
            com.termux.app.terminal.inappkeyboard.TrmxKeyboardLayout.QWERTY);
    }

    /** Stores the marker and nothing else; always false, since nothing of v1's was removed. */
    private static boolean markDone(@androidx.annotation.Nullable SharedPreferences store) {
        if (store != null && !store.contains(TrmxUpgradePlan.KEY_DONE))
            store.edit().putInt(TrmxUpgradePlan.KEY_DONE, TrmxUpgradePlan.VERSION).apply();
        return false;
    }

    /** Stored once the wall's Start in has been carried, or the user chose one under Trmx. */
    static final String KEY_START_IN_CARRIED = com.termux.app.tiling.HomePlacePolicy.KEY_START_IN_SETTLED;

    /**
     * Carries the wall's Start in into the key Trmx reads, once per install; never throws. Until
     * the switch-over Trmx is a switch over a v1 install and nothing calls {@link #runOnce}, so
     * the desktop calls this before it first reads Start in. {@link #run} carries it as well and
     * stores the same marker, so the choice made under Trmx afterwards is never overwritten.
     */
    public static void carryStartInOnce(@NonNull Context context,
                                        @androidx.annotation.Nullable TermuxAppSharedPreferences prefs) {
        try {
            SharedPreferences store = prefs == null ? null : prefs.getSharedPreferences();
            if (store == null || store.getBoolean(KEY_START_IN_CARRIED, false)) return;
            SharedPreferences.Editor editor = store.edit();
            String startIn = wallStartIn(context);
            if (startIn != null) editor.putString(TermuxPreferenceConstants.TERMUX_APP.KEY_LAUNCHER_START_IN, startIn);
            // apply(): the value is readable at once and the write stays off the start-up path.
            editor.putBoolean(KEY_START_IN_CARRIED, true).apply();
        } catch (Throwable t) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Start in was not carried", t);
        }
    }

    /**
     * Trmx's Start in from the wall's, where v1 keeps the live choice once it has pages: a
     * terminal start stays a Workspace start; Home, Display and Assistant are Home. Null (leave
     * the stored key alone) when there is no wall store or it holds no pages.
     */
    @androidx.annotation.Nullable
    private static String wallStartIn(@NonNull Context context) {
        try {
            com.termux.app.wall.WallPagesStore wall = com.termux.app.wall.WallPagesStore.open(context);
            if (!wall.wasSeeded() || wall.current().pages().isEmpty()) return null;
            return com.termux.app.wall.WallRow.START_IN_TERMINAL.equals(wall.current().startIn())
                ? TermuxPreferenceConstants.TERMUX_APP.LAUNCHER_START_IN_TERMINAL
                : TermuxPreferenceConstants.TERMUX_APP.LAUNCHER_START_IN_HOME;
        } catch (Throwable t) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Start in was not read from the wall", t);
            return null;
        }
    }

    private static void delete(@NonNull File file) {
        if (file.isFile() && !file.delete())
            Logger.logError(LOG_TAG, "Could not delete " + file.getName());
    }
}
