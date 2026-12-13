package com.termux.app.wayland;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.termux.R;
import com.termux.app.AppEdition;
import com.termux.app.x11.X11GpuProbe;

/**
 * The "Graphics add-on" row of Set up Linux apps: whether it shows, what it says for each
 * {@link MesaWaylandOverlay.State} and what its button does. Pure; the screen applies the answer.
 */
public final class GraphicsAddonRow {

    /** What the row's button does. */
    public enum Action {
        /** No button: nothing to do (installed, or the add-on is not offered yet). */
        NONE,
        /** Copy {@link Row#command}: what installs or updates the missing pieces. */
        COPY_INSTALL
    }

    /** The command that installs or updates the add-on, run in a terminal. */
    public static final String INSTALL_COMMAND = "tlstore install " + MesaWaylandOverlay.ITEM_ID;

    public static final class Row {
        @StringRes public final int summary;
        @NonNull public final Action action;
        /** What the button copies: every piece still missing in one command; null without a button. */
        @Nullable public final String command;

        Row(@StringRes int summary, @Nullable String command) {
            this.summary = summary;
            this.action = command == null ? Action.NONE : Action.COPY_INSTALL;
            this.command = command;
        }
    }

    private GraphicsAddonRow() {}

    /** The row's title; the same for every state. */
    @StringRes
    public static int title() {
        return R.string.settings_gui_apps_addon_title;
    }

    /**
     * Whether the row shows: only in a build with Wayland Display, with Wayland Display chosen,
     * on the edition the add-on is built for (the stock package).
     */
    public static boolean shows(boolean waylandBuilt, @NonNull LinuxDisplayBackend display,
                                @NonNull AppEdition edition) {
        return waylandBuilt && display == LinuxDisplayBackend.WAYLAND && edition == AppEdition.TERMUX;
    }

    /**
     * The row for {@code state}. {@code listed} is whether the store's catalogue offers the
     * add-on; an add-on that is not installed and not offered says so instead of offering it.
     * {@code turnipMissing} ({@link #turnipMissing}) adds Turnip's package: without it an Adreno
     * phone's graphics pick falls back to software, add-on or not. The command installs Mesa,
     * Turnip and the add-on in that order, whichever of them are missing.
     */
    @NonNull
    public static Row of(@NonNull MesaWaylandOverlay.State state, boolean listed,
                         boolean turnipMissing) {
        java.util.List<String> packages = new java.util.ArrayList<>();
        if (state == MesaWaylandOverlay.State.NO_MESA) packages.add("mesa");
        if (turnipMissing) packages.add(X11GpuProbe.TURNIP_PACKAGE);
        java.util.List<String> steps = new java.util.ArrayList<>();
        if (!packages.isEmpty()) steps.add("pkg install " + String.join(" ", packages));
        if (state != MesaWaylandOverlay.State.USE && listed) steps.add(INSTALL_COMMAND);
        // The packages alone (an installed add-on, or one not offered yet) say so, not "install it".
        String command = steps.isEmpty() ? null : String.join(" && ", steps);
        if (command == null) {
            return new Row(state == MesaWaylandOverlay.State.USE
                ? R.string.settings_gui_apps_addon_installed
                : R.string.settings_gui_apps_addon_unavailable, null);
        }
        boolean addOn = state != MesaWaylandOverlay.State.USE && listed;
        if (!addOn) return new Row(R.string.settings_gui_apps_addon_packages, command);
        return new Row(state == MesaWaylandOverlay.State.MISMATCH
            ? R.string.settings_gui_apps_addon_update
            : R.string.settings_gui_apps_addon_install, command);
    }

    /**
     * Whether Turnip is missing where it is wanted: a phone with an Adreno GPU ({@code kgsl}) whose
     * prefix has no Turnip driver file ({@code turnipIcd}).
     */
    public static boolean turnipMissing(boolean kgsl, boolean turnipIcd) {
        return kgsl && !turnipIcd;
    }

    /** Whether any of the catalogue texts (the refreshed one, the shipped one) names the add-on. */
    public static boolean listed(@NonNull String... catalogues) {
        for (@Nullable String text : catalogues) {
            if (text != null && text.contains(MesaWaylandOverlay.ITEM_ID)) return true;
        }
        return false;
    }
}
