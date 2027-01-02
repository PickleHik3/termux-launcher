package com.termux.app.controlbar.dock;

import com.termux.app.controlbar.StatusPlacement;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.ReadingKind;
import com.termux.app.page.UseAs;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The layouts that ship, as this install's settings say them: the set Use as picks, status where
 * its setting stands, and Home's Drawer item and A-Z strip as their switches say
 * ({@link DockLayoutDefaults#sets}). Pure: {@link #derive} takes them; {@link #device} reads them.
 */
public final class DockShippedLayouts {

    /** Where the shipped layouts come from; the store asks when its inputs may have changed. */
    public interface Source {
        @NonNull
        DockLayouts layouts();

        /**
         * Runs {@code changed} (on the main thread) whenever a setting the layouts derive from
         * changes, for as long as this source lives. The default watches nothing.
         */
        default void watch(@NonNull Runnable changed) {}

        /**
         * The readings the older per-reading switches left on ({@code bar.show_*}): the shipped
         * status row and an older layout's readings cluster hold these. Every one by default.
         */
        @NonNull
        default java.util.List<DockBlock> readingsShown() {
            return StatusItems.CLUSTER;
        }

        /**
         * The Drawer item and A-Z edge switches as they stand now; null when they cannot be told.
         * The store carries a switch flip into a Home layout the user already edited
         * ({@link DockSwitchPolicy}).
         */
        @Nullable
        default DockSwitchPolicy.Switches switches() {
            return null;
        }

        /**
         * The stored {@code home.az_edge} this install has not yet read into Home's layout, or null
         * once it has (or when it cannot be told). The store reads it once ({@link AzEdgeMigration}).
         */
        @Nullable
        default String azEdgeToMigrate() {
            return null;
        }

        /** The one-time A-Z step held: it is not asked again. */
        default void azEdgeMigrated() {
        }

        /**
         * Whether this install still owes the one-time step for the new default Docks:
         * the store then drops every saved layout, so each Dock is the new set, and calls {@link #newSetsAdopted} once that held. The default owes none.
         */
        default boolean newSetsDue() {
            return false;
        }

        /**
         * The step's settings half, called once the saved layouts are gone: status moves to the
         * top, unless it was hidden, the Drawer item goes, and the step is marked done.
         */
        default void newSetsAdopted() {
        }
    }

    /** The settings the shipped layouts derive from: a change of any of them derives them again. */
    private static final Set<String> INPUTS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
        TERMUX_APP.KEY_TRMX_BAR_READING, TERMUX_APP.KEY_TRMX_BAR_STATUS_PLACE, TERMUX_APP.KEY_USE_AS,
        TERMUX_APP.KEY_TRMX_DRAWER_TOOL)));

    private DockShippedLayouts() {}

    /** The shipped layouts for Use as ({@code terminalOnly}), the status place and the two switches. */
    @NonNull
    public static DockLayouts derive(boolean terminalOnly, @Nullable String place, boolean drawerTool,
                                     boolean azCarried) {
        return derive(terminalOnly ? UseAs.TERMINAL : UseAs.HOME, place, drawerTool, azCarried);
    }

    /** The shipped layouts for {@code useAs}, the status place and the two switches. */
    @NonNull
    public static DockLayouts derive(@NonNull UseAs useAs, @Nullable String place, boolean drawerTool,
                                     boolean azCarried) {
        return derive(DockLayoutDefaults.FIRST_SETS, useAs, place, drawerTool, azCarried);
    }

    /** {@link #derive}, out of the {@code sets} this install adopted. */
    @NonNull
    public static DockLayouts derive(int sets, @NonNull UseAs useAs, @Nullable String place, boolean drawerTool,
                                     boolean azCarried) {
        return DockLayoutDefaults.sets(sets, useAs, place == null ? StatusPlacement.TOP : place, drawerTool, azCarried);
    }

    /** The sets this device's install adopted. */
    public static int adoptedSets(@NonNull Context context) {
        return context.getSharedPreferences(
            TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION, Context.MODE_PRIVATE)
            .getInt(TERMUX_APP.KEY_TRMX_DOCK_SETS, 0);
    }

    /**
     * The shipped layouts as this device's settings say them, read afresh on every call; it
     * watches those settings, so the store derives them again when one changes.
     */
    @NonNull
    public static Source device(@NonNull Context context) {
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        return new DeviceSource(app);
    }

    /** {@link #device}: the app's settings, and a listener on them held as long as the source. */
    private static final class DeviceSource implements Source {
        @NonNull private final Context mApp;
        /** Held here: SharedPreferences keeps its listeners only weakly. */
        @Nullable private SharedPreferences.OnSharedPreferenceChangeListener mListener;

        DeviceSource(@NonNull Context app) {
            mApp = app;
        }

        @NonNull
        @Override
        public DockLayouts layouts() {
            TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(mApp, false);
            if (preferences == null) return derive(false, StatusPlacement.TOP, false, false);
            return derive(adoptedSets(mApp), UseAs.read(preferences.getUseAs()),
                preferences.getTrmxBarStatusPlace(),
                preferences.isTrmxDrawerToolShown(), false);
        }

        @Nullable
        @Override
        public String azEdgeToMigrate() {
            if (file().getBoolean(TERMUX_APP.KEY_TRMX_DOCK_AZ_MIGRATED, false)) return null;
            TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(mApp, false);
            return preferences == null ? null : preferences.getTrmxHomeAzEdge();
        }

        @Override
        public void azEdgeMigrated() {
            file().edit().putBoolean(TERMUX_APP.KEY_TRMX_DOCK_AZ_MIGRATED, true).apply();
        }

        @Override
        public boolean newSetsDue() {
            return adoptedSets(mApp) < DockLayoutDefaults.FIRST_SETS;
        }

        @Override
        public void newSetsAdopted() {
            SharedPreferences file = file();
            TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(mApp, false);
            if (preferences == null) return;
            if (!StatusPlacement.HIDDEN.equals(StatusPlacement.of(preferences.getTrmxBarStatusPlace()))) {
                preferences.setTrmxBarStatusPlace(StatusPlacement.TOP, StatusPlacement.TOP);
            }
            preferences.setTrmxDrawerToolShown(false);
            // The newest sets are drawn for the look a new install starts on: one that keeps an
            // older look takes the first.
            int sets = Math.max(DockLayoutDefaults.FIRST_SETS, file.getInt(TERMUX_APP.KEY_TRMX_DOCK_SETS_SHIPPED, 0));
            file.edit().putInt(TERMUX_APP.KEY_TRMX_DOCK_SETS, sets).apply();
        }

        @NonNull
        private SharedPreferences file() {
            return mApp.getSharedPreferences(
                TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION, Context.MODE_PRIVATE);
        }

        @Nullable
        @Override
        public DockSwitchPolicy.Switches switches() {
            TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(mApp, false);
            if (preferences == null) return null;
            return new DockSwitchPolicy.Switches(preferences.isTrmxDrawerToolShown());
        }

        @NonNull
        @Override
        public java.util.List<DockBlock> readingsShown() {
            TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(mApp, false);
            if (preferences == null) return StatusItems.CLUSTER;
            java.util.Set<ReadingKind> off =
                com.termux.app.controlbar.BarReadingSwitches.off(preferences::isTrmxBarReadingOn);
            java.util.List<DockBlock> shown = new java.util.ArrayList<>(StatusItems.CLUSTER);
            for (ReadingKind kind : off) shown.remove(StatusItems.blockOf(kind));
            return shown;
        }

        @Override
        public synchronized void watch(@NonNull Runnable changed) {
            if (mListener != null) return;
            mListener = (preferences, key) -> {
                if (key == null || INPUTS.contains(key)
                    || com.termux.app.controlbar.BarReadingSwitches.isSwitchKey(key)) changed.run();
            };
            mApp.getSharedPreferences(TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
                Context.MODE_PRIVATE).registerOnSharedPreferenceChangeListener(mListener);
        }
    }
}
