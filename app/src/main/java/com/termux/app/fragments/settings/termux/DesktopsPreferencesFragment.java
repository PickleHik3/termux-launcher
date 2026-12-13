package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.os.Bundle;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.Preference;
import androidx.preference.PreferenceScreen;

import com.termux.R;
import com.termux.app.fragments.settings.MaterialPreferenceFragment;
import com.termux.app.fragments.settings.SettingsLayoutUtils;
import com.termux.app.x11.DesktopCatalogue;
import com.termux.app.install.InstallRun;
import com.termux.app.x11.DesktopInstallRun;
import com.termux.app.x11.DesktopsPage;
import com.termux.app.x11.LinuxAppCatalog;
import com.termux.app.x11.ProotDistro;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;

import java.io.File;
import java.util.List;

/**
 * Settings › Linux apps › Desktops: every desktop the catalogue offers. An installed desktop's row
 * opens that desktop's own settings page ({@link X11AppPreferencesFragment}); one that is not
 * installed offers Install, which hands it to the install screen ({@link DesktopInstallRun}) and
 * opens that screen; a row whose install runs, or failed, opens it again. The install belongs to
 * the process, not to this page: the page rebuilds from the runner's state whenever it changes.
 * Rows are built from the files on disk and the runner's state each time ({@link DesktopsPage}).
 */
@Keep
public final class DesktopsPreferencesFragment extends MaterialPreferenceFragment {

    private static final String LOG_TAG = "DesktopsPreferencesFragment";
    private static final String KEY_PREFIX = "x11_desktop:";
    /** A row whose tap installs; the key marks it as an action, not a way into a page. */
    public static final String INSTALL_KEY_PREFIX = "x11_desktop_install:";

    private boolean building;
    @Nullable private InstallRun.State shownState;
    @Nullable private String shownDesktop;

    /** The runner changed: the rows rebuild when its state or its desktop did, not on every line it reads. */
    private final InstallRun.Listener runListener = () -> {
        Context context = getContext();
        if (context == null || building) return;
        InstallRun run = InstallRun.get(context);
        String desktop = DesktopInstallRun.desktopId(run);
        if (run.state() == shownState && java.util.Objects.equals(desktop, shownDesktop)) return;
        build();
    };

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        Context context = getContext();
        if (context == null) return;
        setPreferenceScreen(getPreferenceManager().createPreferenceScreen(context));
        build();
    }

    /** Desktops the app catalogue found in containers: they open their settings, nothing more. */
    private static void addContainerDesktops(@NonNull Context context,
                                             @NonNull PreferenceScreen screen) {
        java.util.List<DesktopsPage.ContainerRow> rows;
        try {
            rows = DesktopsPage.containerRows(LinuxAppCatalog.scan(LinuxAppCatalog.roots()));
        } catch (RuntimeException e) {
            // An unreadable container leaves the page without its desktops, not without the page.
            Logger.logStackTraceWithMessage(LOG_TAG, "Reading the containers' desktops failed", e);
            return;
        }
        for (DesktopsPage.ContainerRow row : rows) {
            Preference preference = new Preference(context);
            preference.setKey(KEY_PREFIX + row.appId);
            preference.setTitle(row.name);
            preference.setSummary(R.string.settings_x11_desktop_installed);
            preference.setFragment(X11AppPreferencesFragment.class.getName());
            preference.getExtras().putString(X11AppPreferencesFragment.ARG_ID, row.appId);
            preference.getExtras().putString(X11AppPreferencesFragment.ARG_NAME, row.name);
            preference.getExtras().putBoolean(X11AppPreferencesFragment.ARG_DESKTOP, true);
            screen.addPreference(preference);
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        Context context = getContext();
        if (getActivity() != null) getActivity().setTitle(R.string.settings_x11_desktops_title);
        if (context == null) return;
        InstallRun.get(context).addListener(runListener);
        build();
    }

    @Override
    public void onPause() {
        Context context = getContext();
        if (context != null) InstallRun.get(context).removeListener(runListener);
        super.onPause();
    }

    private void build() {
        Context context = getContext();
        PreferenceScreen screen = getPreferenceScreen();
        if (context == null || screen == null) return;
        building = true;
        try {
            InstallRun run = InstallRun.get(context);
            shownState = run.state();
            shownDesktop = DesktopInstallRun.desktopId(run);
            screen.removeAll();
            for (DesktopsPage.Row row : rowsFor(run)) screen.addPreference(preferenceOf(context, row));
            addContainerDesktops(context, screen);
            SettingsLayoutUtils.applyScreenLayout(this);
        } finally {
            building = false;
        }
    }

    @NonNull
    private static List<DesktopsPage.Row> rowsFor(@NonNull InstallRun run) {
        return DesktopsPage.rows(
            file -> new File(TermuxConstants.TERMUX_PREFIX_DIR_PATH, file).exists(),
            file -> false, DesktopInstallRun.desktopId(run), DesktopInstallRun.phase(run),
            DesktopInstallRun.kind(run));
    }

    @NonNull
    private Preference preferenceOf(@NonNull Context context, @NonNull DesktopsPage.Row row) {
        Preference preference = new Preference(context);
        preference.setKey(KEY_PREFIX + row.desktopId);
        preference.setTitle(row.name);
        DesktopCatalogue.Desktop desktop = DesktopCatalogue.byId(row.desktopId);
        switch (row.status) {
            case INSTALLED:
                preference.setSummary(R.string.settings_x11_desktop_installed);
                bindSettings(preference, desktop);
                break;
            case INSTALLING:
            case REMOVING:
                // The install screen shows it.
                preference.setSummary(row.status == DesktopsPage.Status.INSTALLING
                    ? R.string.settings_x11_desktop_installing : R.string.settings_x11_desktop_removing);
                preference.setOnPreferenceClickListener(p -> {
                    openInstallScreen();
                    return true;
                });
                break;
            case REMOVE_FAILED:
                preference.setSummary(R.string.settings_x11_desktop_remove_failed);
                bindSettings(preference, desktop);
                break;
            case UNAVAILABLE:
                preference.setSummary(R.string.settings_x11_desktop_install);
                preference.setSelectable(false);
                preference.setEnabled(false);
                break;
            case FAILED:
            case NOT_INSTALLED:
            default:
                preference.setKey(INSTALL_KEY_PREFIX + row.desktopId);
                preference.setSummary(row.status == DesktopsPage.Status.FAILED
                    ? R.string.settings_x11_desktop_try_again : R.string.settings_x11_desktop_install);
                if (desktop == null || !row.canInstall()) {
                    preference.setSelectable(false);
                } else {
                    preference.setOnPreferenceClickListener(p -> {
                        DesktopInstallRun.start(context, desktop, this::openInstallScreen);
                        return true;
                    });
                }
                break;
        }
        return preference;
    }

    private void openInstallScreen() {
        android.app.Activity activity = getActivity();
        if (activity != null && isAdded()) InstallRunFragment.open(activity);
    }

    private static void bindSettings(@NonNull Preference preference, @Nullable DesktopCatalogue.Desktop desktop) {
        LinuxAppCatalog.LinuxApp session = desktop != null ? sessionOf(desktop) : null;
        if (session == null) {
            preference.setSelectable(false);
            return;
        }
        preference.setFragment(X11AppPreferencesFragment.class.getName());
        preference.getExtras().putString(X11AppPreferencesFragment.ARG_ID, session.id);
        preference.getExtras().putString(X11AppPreferencesFragment.ARG_NAME, session.name);
        preference.getExtras().putBoolean(X11AppPreferencesFragment.ARG_DESKTOP, true);
        preference.getExtras().putBoolean(X11AppPreferencesFragment.ARG_WAYLAND_DESKTOP,
            desktop.kind == DesktopCatalogue.Kind.WAYLAND);
    }

    /** The prefix's session entry for {@code desktop}: the key its settings are stored under. */
    @Nullable
    private static LinuxAppCatalog.LinuxApp sessionOf(@NonNull DesktopCatalogue.Desktop desktop) {
        try {
            for (LinuxAppCatalog.LinuxApp app
                    : LinuxAppCatalog.scan(LinuxAppCatalog.rootsOf(ProotDistro.Container.PREFIX))) {
                if (app.session && DesktopsPage.isSessionOf(desktop, app)) return app;
            }
        } catch (RuntimeException e) {
            // An unreadable desktop file leaves the row without a page, not the page without rows.
        }
        return null;
    }
}
