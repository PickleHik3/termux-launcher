package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.preference.Preference;
import androidx.preference.PreferenceScreen;

import com.termux.R;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.fragments.settings.AppIconPreference;
import com.termux.app.fragments.settings.SettingsRowIcons;
import com.termux.app.fragments.settings.MaterialPreferenceFragment;
import com.termux.app.fragments.settings.SettingsLayoutUtils;
import com.termux.app.x11.LinuxAppCatalog;
import com.termux.app.x11.LinuxAppIcons;
import com.termux.app.x11.X11AppSettingsResolver;
import com.termux.app.x11.X11AppSettingsStore;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Every installed Linux app, one row each, opening that app's own page
 * ({@link X11AppPreferencesFragment}). An app whose settings differ from the display's names them.
 *
 * <p>Opened with {@link SettingsActivity#EXTRA_INITIAL_PLACE} naming a window's app (its id or
 * window class, as a window's settings button sends it), it goes on to that app's page once the
 * list is read, so Back comes to the list.
 *
 * <p>Built at runtime because the rows are the install's, like the page it replaces. The
 * catalogue and the icons are read off the main thread; coming back to the page only re-reads
 * the store, never rescans.
 */
@Keep
public final class X11AppsPreferencesFragment extends MaterialPreferenceFragment {

    private static final String KEY_PREFIX = SettingsRowIcons.LINUX_APP_KEY_PREFIX;
    /** The app still to open, kept across a recreate. */
    private static final String STATE_OPEN = "x11_apps_open";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService loadExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "x11-apps-load");
        thread.setDaemon(true);
        return thread;
    });
    @Nullable private X11AppSettingsStore store;
    private boolean bound;
    /** The app whose page opens once the list is read; null once it has, or for none. */
    @Nullable private String openOnBind;
    /** The apps the list shows, once read; null until then. */
    @Nullable private List<LinuxAppCatalog.LinuxApp> listed;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        Context context = getContext();
        if (context == null) return;
        PreferenceScreen screen = getPreferenceManager().createPreferenceScreen(context);
        setPreferenceScreen(screen);
        store = new X11AppSettingsStore(context);
        Bundle args = getArguments();
        if (savedInstanceState != null) openOnBind = savedInstanceState.getString(STATE_OPEN);
        else if (args != null) openOnBind = args.getString(SettingsActivity.EXTRA_INITIAL_PLACE);

        Preference loading = new Preference(context);
        loading.setKey("x11_apps_loading");
        loading.setTitle(R.string.settings_x11_apps_loading);
        loading.setSelectable(false);
        screen.addPreference(loading);
        SettingsLayoutUtils.applyScreenLayout(this);
        loadAsync(context.getApplicationContext());
    }

    @Override
    public void onResume() {
        super.onResume();
        if (getActivity() != null) getActivity().setTitle(R.string.settings_x11_apps_title);
        if (bound) refreshTags();
        openWanted();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (openOnBind != null) outState.putString(STATE_OPEN, openOnBind);
    }

    @Override
    public void onDestroy() {
        loadExecutor.shutdownNow();
        super.onDestroy();
    }

    private void loadAsync(@NonNull Context appContext) {
        loadExecutor.execute(() -> {
            List<LinuxAppCatalog.LinuxApp> apps;
            try {
                apps = new ArrayList<>(LinuxAppCatalog.scan(LinuxAppCatalog.roots()));
            } catch (RuntimeException e) {
                apps = new ArrayList<>();
            }
            apps.sort(Comparator.comparing((LinuxAppCatalog.LinuxApp app) -> app.name,
                String.CASE_INSENSITIVE_ORDER));
            List<Drawable> icons = new ArrayList<>(apps.size());
            for (LinuxAppCatalog.LinuxApp app : apps) icons.add(iconOf(appContext, app));
            List<LinuxAppCatalog.LinuxApp> sorted = apps;
            handler.post(() -> bind(sorted, icons));
        });
    }

    @Nullable
    private static Drawable iconOf(@NonNull Context context, @NonNull LinuxAppCatalog.LinuxApp app) {
        try {
            File file = LinuxAppIcons.find(app);
            return file == null ? null : LinuxAppIcons.load(context.getResources(), file);
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    private void bind(@NonNull List<LinuxAppCatalog.LinuxApp> apps, @NonNull List<Drawable> icons) {
        if (!isAdded()) return;
        PreferenceScreen screen = getPreferenceScreen();
        X11AppSettingsStore kept = store;
        if (screen == null || kept == null) return;
        screen.removeAll();
        bound = true;
        Context context = screen.getContext();
        if (apps.isEmpty()) {
            Preference empty = new Preference(context);
            empty.setKey("x11_apps_empty");
            empty.setTitle(R.string.settings_x11_apps_empty);
            empty.setSelectable(false);
            screen.addPreference(empty);
        }
        for (int i = 0; i < apps.size(); i++) {
            LinuxAppCatalog.LinuxApp app = apps.get(i);
            // An app's own icon keeps its colours; without one the row wears the settings glyph.
            Preference row = icons.get(i) != null ? new AppIconPreference(context) : new Preference(context);
            row.setKey(KEY_PREFIX + app.id);
            row.setTitle(app.name);
            if (icons.get(i) != null) row.setIcon(icons.get(i));
            row.setFragment(X11AppPreferencesFragment.class.getName());
            row.getExtras().putString(X11AppPreferencesFragment.ARG_ID, app.id);
            row.getExtras().putString(X11AppPreferencesFragment.ARG_NAME, app.name);
            row.getExtras().putBoolean(X11AppPreferencesFragment.ARG_DESKTOP, app.session);
            row.getExtras().putBoolean(X11AppPreferencesFragment.ARG_WAYLAND_DESKTOP,
                app.waylandSession
                    || com.termux.app.x11.DesktopsPage.isWaylandSession(app.session, app.desktopNames));
            row.setSummary(tag(context, kept, app.id));
            screen.addPreference(row);
        }
        SettingsLayoutUtils.applyScreenLayout(this);
        listed = apps;
        openWanted();
    }

    /**
     * Opens the page of the app a window asked for, once the list is read and the page can
     * change screens: a list read while Settings is away waits for its return.
     */
    private void openWanted() {
        String wanted = openOnBind;
        List<LinuxAppCatalog.LinuxApp> apps = listed;
        PreferenceScreen screen = getPreferenceScreen();
        if (wanted == null || apps == null || screen == null || !isAdded() || !isResumed()
            || getParentFragmentManager().isStateSaved()) return;
        openOnBind = null;
        String id = X11AppSettingsResolver.appIdFor(apps, wanted);
        Preference row = id == null ? null : screen.findPreference(KEY_PREFIX + id);
        if (row != null) onPreferenceTreeClick(row);
    }


    /** Re-reads the store for every row; the catalogue stays as it was. */
    private void refreshTags() {
        PreferenceScreen screen = getPreferenceScreen();
        X11AppSettingsStore kept = store;
        if (screen == null || kept == null) return;
        for (int i = 0; i < screen.getPreferenceCount(); i++) {
            Preference row = screen.getPreference(i);
            String key = row.getKey();
            if (key == null || !key.startsWith(KEY_PREFIX)) continue;
            row.setSummary(tag(row.getContext(), kept, key.substring(KEY_PREFIX.length())));
        }
    }

    /**
     * What differs for the app, named the way its page names each row and in the page's order
     * ("Opens in Single screen · Touch mode"); nothing when it all follows the display.
     */
    @VisibleForTesting
    @Nullable
    static CharSequence tag(@NonNull Context context, @NonNull X11AppSettingsStore store,
                            @NonNull String appId) {
        List<String> names = new ArrayList<>();
        for (X11AppSettingsStore.Setting setting : store.differing(appId)) {
            names.add(nameOf(context, store, appId, setting));
        }
        return names.isEmpty() ? null : android.text.TextUtils.join(" · ", names);
    }

    @NonNull
    private static String nameOf(@NonNull Context context, @NonNull X11AppSettingsStore store,
                                 @NonNull String appId, @NonNull X11AppSettingsStore.Setting setting) {
        switch (setting) {
            case OPENS_IN:
                // Where it opens is the one worth naming: it decides which kind of pane the app gets.
                return context.getString(R.string.settings_x11_apps_tag_opens_in, context.getString(
                    store.display(appId) == com.termux.app.wayland.LinuxDisplayBackend.Choice.X11
                        ? R.string.settings_linux_display_x11 : R.string.settings_linux_display_wayland));
            case VIA_X11: return context.getString(R.string.settings_x11_app_via_x11_title);
            case GRAPHICS: return context.getString(R.string.settings_x11_app_graphics_title);
            case TOUCH_MODE: return context.getString(R.string.settings_x11_app_touch_title);
            case SCALE: return context.getString(R.string.settings_x11_app_scale_title);
            case OPACITY: return context.getString(R.string.settings_x11_app_opacity_title);
            case PASTE_SHORTCUT: return context.getString(R.string.settings_x11_paste_shortcut_title);
            case HIDDEN: default: return context.getString(R.string.settings_x11_apps_tag_hidden);
        }
    }
}
