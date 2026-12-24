package com.termux.app.fragments.settings.trmx;

import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceManager;
import androidx.preference.PreferenceScreen;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.R;
import com.termux.app.fragments.settings.RegistryPreferenceDataStore;
import com.termux.app.fragments.settings.SettingsLayoutUtils;
import com.termux.app.fragments.settings.SettingsMaterialDialogs;
import com.termux.app.fragments.settings.StatusActionPreference;
import com.termux.app.fragments.settings.termux.HomeGesturesRows;
import com.termux.app.launcher.notifications.LauncherNotificationAccess;
import com.termux.app.notice.AppNotice;
import com.termux.app.settings.UseAsAdapter;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;
import com.termux.shared.termux.settings.registry.SettingDeclarations;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

/**
 * One group of Trmx's Settings: its rows built from the tree ({@link TrmxSettingRows}), every
 * setting saved through the registry, and each setting row's menu (hold it: Copy as config,
 * Reset). One page per group, named by its own class so a saved Back stack reopens it.
 */
public abstract class TrmxSettingsGroupFragment extends PreferenceFragmentCompat {

    private static final String KEY_HOME_OFF = "terl_home_off";

    /** The values the page was built with; a resume rebuilds it only when one moved. */
    @Nullable private String mBuiltWith;
    /**
     * While shown: Use Trmx (Home: rebuild), the display Linux apps open in (Workspace: the set-up
     * row), or what the glass switches answer to (System).
     */
    @Nullable private android.content.SharedPreferences.OnSharedPreferenceChangeListener mPrefListener;
    private final Runnable mRefreshEffectRows = () -> {
        if (isAdded()) TrmxEffectRows.refresh(this);
    };
    /** Set up Linux apps on Workspace: what the display Linux apps open in still lacks. */
    @NonNull private final com.termux.app.fragments.settings.termux.GuiAppsSetupRow mSetupRow =
        new com.termux.app.fragments.settings.termux.GuiAppsSetupRow(this);
    /** The Set up Linux apps link's key: its page's class. */
    private static final String SETUP_ROW_KEY =
        com.termux.app.fragments.settings.termux.GuiAppsSetupGuideFragment.class.getName();

    @NonNull
    protected abstract TrmxSettingsTree.Group group();

    /** The class name of {@code group}'s page. */
    @NonNull
    public static String className(@NonNull TrmxSettingsTree.Group group) {
        switch (group) {
            case HOME: return Home.class.getName();
            case GESTURES: return Gestures.class.getName();
            case WORKSPACE: return Workspace.class.getName();
            case AI: return Ai.class.getName();
            case KEYBOARD: return KeyboardInput.class.getName();
            case SYSTEM: return SystemGroup.class.getName();
            default: throw new IllegalArgumentException(group.name());
        }
    }

    @Override
    public void onCreatePreferences(@Nullable Bundle savedInstanceState, @Nullable String rootKey) {
        build();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        TrmxRowMenu.attach(this, this::build);
    }

    @Override
    public void onStart() {
        super.onStart();
        Context context = getContext();
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences prefs = context == null ? null
            : com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.build(context);
        android.content.SharedPreferences store = prefs == null ? null : prefs.getSharedPreferences();
        if (store == null) return;
        if (group() == TrmxSettingsTree.Group.HOME) {
            mPrefListener = (changed, key) -> {
                if (!TERMUX_APP.KEY_USE_AS.equals(key)) return;
                View view = getView();
                if (view != null) view.post(() -> { if (isAdded()) build(); });
            };
        } else if (group() == TrmxSettingsTree.Group.WORKSPACE) {
            // Display server changed on this page: Set up Linux apps says what that display lacks.
            mPrefListener = (changed, key) -> {
                if (!TERMUX_APP.KEY_LINUX_DISPLAY_BACKEND.equals(key)) return;
                View view = getView();
                if (view != null) view.post(() -> {
                    if (!isAdded()) return;
                    refreshSetupRow();
                    Context now = getContext();
                    if (now != null) mSetupRow.offerOnSwitch(com.termux.app.wayland.LinuxDisplayBackend.current(now));
                });
            };
        } else if (group() == TrmxSettingsTree.Group.SYSTEM) {
            mPrefListener = (changed, key) -> {
                View view = getView();
                if (view == null || key == null) return;
                if (TERMUX_APP.KEY_USE_AS.equals(key)) view.post(this::offerAnotherHomeApp);
                if (TrmxEffectRows.answersTo(key)) {
                    // The preset writes several keys at once: one pass shows them all.
                    view.removeCallbacks(mRefreshEffectRows);
                    view.post(mRefreshEffectRows);
                }
            };
        } else {
            return;
        }
        com.termux.shared.settings.preferences.PreferenceDraft.listen(store, mPrefListener);
    }

    @Override
    public void onStop() {
        com.termux.app.x11.LinuxAppsMissingOffer.pageHandlesSwitch(this, false);
        Context context = getContext();
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences prefs = context == null ? null
            : com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.build(context);
        android.content.SharedPreferences store = prefs == null ? null : prefs.getSharedPreferences();
        if (store != null && mPrefListener != null) {
            com.termux.shared.settings.preferences.PreferenceDraft.unlisten(store, mPrefListener);
        }
        mPrefListener = null;
        super.onStop();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (group() == TrmxSettingsTree.Group.WORKSPACE) {
            com.termux.app.x11.LinuxAppsMissingOffer.pageHandlesSwitch(this, true);
        }
        if (getActivity() != null) getActivity().setTitle(group().titleRes);
        Context context = getContext();
        if (context != null && mBuiltWith != null && !mBuiltWith.equals(values(context))) build();
        // The accessibility service or Shizuku may have come or gone while the page was away.
        else if (hasHomeRows()) HomeGesturesRows.bind(this);
        // An install may have run, or the display changed, while the page was away.
        refreshSetupRow();
        // The wallpaper may have changed too.
        if (group() == TrmxSettingsTree.Group.SYSTEM) TrmxEffectRows.refresh(this);
        if (group() == TrmxSettingsTree.Group.WORKSPACE) {
            com.termux.app.fragments.settings.termux.LauncherSoundRows.updateStatus(this);
        }
        Preference progress = context == null ? null : findPreference(TrmxSettingsTree.SETUP_PROGRESS_KEY);
        if (progress != null) sayProgress(progress);
    }

    /** Set up Linux apps, where this page has it: at rest, or what the chosen display lacks. */
    private void refreshSetupRow() {
        Context context = getContext();
        Preference row = findPreference(SETUP_ROW_KEY);
        if (context == null || row == null) return;
        mSetupRow.refresh(row, () -> context.getString(R.string.trmx_settings_linux_setup_summary),
            com.termux.app.wayland.LinuxDisplayBackend.current(context));
    }

    @Override
    public void onDisplayPreferenceDialog(@NonNull Preference preference) {
        if (getContext() != null && SettingsMaterialDialogs.show(getContext(), preference)) return;
        super.onDisplayPreferenceDialog(preference);
    }

    /** Builds the page anew from the tree and the values saved now. */
    void build() {
        PreferenceManager manager = getPreferenceManager();
        Context context = manager.getContext();
        SettingsRegistry registry = TrmxSettings.registry(context);
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        RegistryPreferenceDataStore store = new RegistryPreferenceDataStore(
            RegistryPreferenceDataStore.ignoringUnknownKeys(), registry, TrmxSettings.applier(),
            TrmxSettingRows.rowsMap(), message -> Toast.makeText(app, message, Toast.LENGTH_SHORT).show());
        manager.setPreferenceDataStore(store);
        PreferenceScreen screen = manager.createPreferenceScreen(context);
        if (group() == TrmxSettingsTree.Group.HOME && TrmxSettings.homeIsOff(context)) {
            screen.addPreference(homeOffLine(context, registry));
        } else {
            TrmxSettingRows.addRows(context, screen, group(), registry,
                hasHomeRows() ? manager.inflateFromResource(context, R.xml.home_preferences, null) : null);
        }
        if (group() == TrmxSettingsTree.Group.SYSTEM) {
            screen.addPreference(setupProgressRow(context));
            screen.addPreference(setupAgainRow(context));
            screen.addPreference(tipsRow(context));
        }
        askForNotificationAccess(screen, context);
        // Before the store's own veto goes in front of it.
        if (group() == TrmxSettingsTree.Group.SYSTEM) TrmxEffectRows.bind(screen);
        store.bind(screen);
        setPreferenceScreen(screen);
        if (group() == TrmxSettingsTree.Group.SYSTEM) TrmxEffectRows.refresh(this);
        if (group() == TrmxSettingsTree.Group.WORKSPACE) {
            com.termux.app.fragments.settings.termux.LauncherSoundRows.bind(this,
                SettingDeclarations.SOUND.id, SettingDeclarations.MEDIA_CONTROLS.id);
        }
        // Home's gesture rows: their choices for what the phone offers now, an app picked by Open an app.
        if (hasHomeRows()) HomeGesturesRows.bind(this);
        SettingsLayoutUtils.applyScreenLayout(this);
        mBuiltWith = values(context);
    }

    /** Whether this group builds any of v1's Home rows (Gestures does). */
    private boolean hasHomeRows() {
        for (TrmxSettingsTree.Item item : TrmxSettingsTree.items(group())) {
            if (item.kind == TrmxSettingsTree.Item.Kind.HOME_ROW) return true;
        }
        return false;
    }

    /** This group's values as one string, and whether Home is off. */
    @NonNull
    private String values(@NonNull Context context) {
        SettingsRegistry registry = TrmxSettings.registry(context);
        StringBuilder values = new StringBuilder(String.valueOf(TrmxSettings.homeIsOff(context)));
        for (TrmxSettingsTree.Item item : TrmxSettingsTree.items(group())) {
            if (item.kind == TrmxSettingsTree.Item.Kind.SETTING) values.append('|').append(registry.get(item.id));
        }
        return values.toString();
    }

    /** Under Use Trmx as Terminal, Home's rows give way to one line, with Change. */
    @NonNull
    private Preference homeOffLine(@NonNull Context context, @NonNull SettingsRegistry registry) {
        StatusActionPreference line = new StatusActionPreference(context, null);
        line.setKey(KEY_HOME_OFF);
        line.setPersistent(false);
        line.setState(context.getString(R.string.trmx_settings_home_off),
            context.getString(R.string.trmx_settings_home_off_change), StatusActionPreference.Tone.NEUTRAL);
        line.setOnPreferenceClickListener(row -> {
            SettingsRegistry.Change change = registry.set(UseAsAdapter.ID, TERMUX_APP.USE_AS_HOME).change();
            if (change != null) TrmxSettings.applier().apply(change);
            build();
            return true;
        });
        return line;
    }

    /** Terminal was picked while Trmx is the phone's home app, which only Android can change. */
    private void offerAnotherHomeApp() {
        Context context = isAdded() ? getContext() : null;
        if (context == null || !TrmxSettings.homeIsOff(context)
            || !com.termux.app.setup.SetupCardSystem.isDefaultHome(context)) return;
        new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.settings_use_as_still_home_title)
            .setMessage(R.string.settings_use_as_still_home_message)
            .setNegativeButton(R.string.settings_use_as_keep_home, null)
            .setPositiveButton(R.string.settings_use_as_choose_home,
                (dialog, which) -> com.termux.app.HomeAppChooser.open(context))
            .show();
    }

    /** Setup progress (#529): what is still being set up, sent away on Home or not, and the way to it. */
    @NonNull
    private Preference setupProgressRow(@NonNull Context context) {
        com.termux.app.setup.progress.SetupProgress progress =
            com.termux.app.setup.progress.SetupProgress.get(context);
        Preference row = new Preference(context);
        row.setKey(TrmxSettingsTree.SETUP_PROGRESS_KEY);
        row.setPersistent(false);
        row.setTitle(R.string.setup_progress_title);
        sayProgress(row);
        row.setOnPreferenceClickListener(clicked -> {
            com.termux.app.setup.progress.SetupProgress.open(getActivity() == null ? context : getActivity(),
                progress.outstanding());
            return true;
        });
        return row;
    }

    /** Run setup again: the first launch's questions, over the launcher as it is. */
    @NonNull
    private Preference setupAgainRow(@NonNull Context context) {
        Preference row = new Preference(context);
        row.setKey(TrmxSettingsTree.SETUP_AGAIN_KEY);
        row.setPersistent(false);
        row.setTitle(R.string.setup_rerun_title);
        row.setSummary(R.string.setup_rerun_summary);
        row.setOnPreferenceClickListener(clicked -> {
            com.termux.app.fragments.settings.termux.GeneralPreferencesFragment.runSetupAgain(this);
            return true;
        });
        return row;
    }

    private static void sayProgress(@NonNull Preference row) {
        Context context = row.getContext();
        com.termux.app.setup.progress.SetupStatus now =
            com.termux.app.setup.progress.SetupProgress.get(context).outstanding();
        row.setSummary(now == null ? context.getString(R.string.setup_progress_none)
            : com.termux.app.setup.progress.SetupProgress.text(context, now));
    }

    /** Tips (#443): the first-run hints come back on Home. */
    @NonNull
    private static Preference tipsRow(@NonNull Context context) {
        Preference row = new Preference(context);
        row.setKey(TrmxSettingsTree.TIPS_KEY);
        row.setPersistent(false);
        row.setTitle(R.string.tips_settings_title);
        row.setSummary(R.string.tips_settings_summary);
        row.setOnPreferenceClickListener(clicked -> {
            com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences prefs =
                com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.build(context);
            if (prefs != null) {
                prefs.setTrmxTipsDone(null);
                prefs.setTrmxDockCuesShown(null);
                Toast.makeText(context, R.string.tips_settings_done, Toast.LENGTH_SHORT).show();
            }
            return true;
        });
        return row;
    }

    /** Notification dots switched on without notification access ask for it, as v1's row does. */
    private void askForNotificationAccess(@NonNull PreferenceScreen screen, @NonNull Context context) {
        Preference dots = screen.findPreference(SettingDeclarations.NOTIFICATION_DOTS.id);
        if (dots == null) return;
        dots.setOnPreferenceChangeListener((row, value) -> {
            if (Boolean.TRUE.equals(value) && !LauncherNotificationAccess.isEnabled(context)) {
                new MaterialAlertDialogBuilder(context)
                    .setTitle(R.string.termux_app_launcher_notification_access_title)
                    .setMessage(R.string.termux_app_launcher_notification_access_message)
                    .setPositiveButton(R.string.termux_app_launcher_notification_access_enable,
                        (dialog, which) -> openNotificationAccess(context))
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
            }
            return true;
        });
    }

    private static void openNotificationAccess(@NonNull Context context) {
        for (android.content.Intent intent : new android.content.Intent[] {
                LauncherNotificationAccess.detailSettingsIntent(context),
                LauncherNotificationAccess.listSettingsIntent()}) {
            try {
                context.startActivity(intent);
                return;
            } catch (RuntimeException ignored) {
                // The next one, then the notice.
            }
        }
        AppNotice.show(context, R.string.termux_app_launcher_notification_access_unavailable);
    }

    @Keep public static final class Home extends TrmxSettingsGroupFragment {
        @NonNull @Override protected TrmxSettingsTree.Group group() { return TrmxSettingsTree.Group.HOME; }
    }

    @Keep public static final class Gestures extends TrmxSettingsGroupFragment {
        @NonNull @Override protected TrmxSettingsTree.Group group() { return TrmxSettingsTree.Group.GESTURES; }
    }

    @Keep public static final class Workspace extends TrmxSettingsGroupFragment {
        @NonNull @Override protected TrmxSettingsTree.Group group() { return TrmxSettingsTree.Group.WORKSPACE; }
    }

    @Keep public static final class Ai extends TrmxSettingsGroupFragment {
        @NonNull @Override protected TrmxSettingsTree.Group group() { return TrmxSettingsTree.Group.AI; }
    }

    @Keep public static final class KeyboardInput extends TrmxSettingsGroupFragment {
        @NonNull @Override protected TrmxSettingsTree.Group group() { return TrmxSettingsTree.Group.KEYBOARD; }
    }

    @Keep public static final class SystemGroup extends TrmxSettingsGroupFragment {
        @NonNull @Override protected TrmxSettingsTree.Group group() { return TrmxSettingsTree.Group.SYSTEM; }
    }
}
