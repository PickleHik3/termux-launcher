package com.termux.app.setup;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.notice.AppNotice;
import com.termux.app.wall.UseAs;
import com.termux.privileged.PrivilegedChoice;
import com.termux.privileged.PrivilegedPolicyStore;
import com.termux.privileged.PrivilegedBackendManager;
import com.termux.privileged.lane.PrivilegedLaneBinding;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What Android has to allow, one row per feature that needs it, each standing with the feature it
 * serves: {@link PermissionRows} says which. A row has a tick for what the phone allows now; a tap
 * opens the phone's own screen or box at once, and the ticks are read again when the page is in
 * front again. Nothing asks by itself.
 */
final class AccessRows {

    @Nullable private SetupState mState;
    @NonNull private final Map<PermissionRows.Id, FlowRows.Row> mRows =
        new EnumMap<>(PermissionRows.Id.class);
    /** Rows whose box was shown once; a second tap goes to the page, as the box will not return. */
    @NonNull private final Set<PermissionRows.Id> mAsked = EnumSet.noneOf(PermissionRows.Id.class);

    /** A page is built afresh: its rows are added again. */
    void begin(@NonNull SetupState state) {
        mState = state;
        mRows.clear();
    }

    /** What the features on Home need. */
    @NonNull
    static List<PermissionRows.Id> home(@NonNull Context context, @NonNull UseAs useAs) {
        return PermissionRows.home(useAs, weather(context));
    }

    /** What the terminal's features need. */
    @NonNull
    static List<PermissionRows.Id> terminal(@NonNull Context context, @NonNull UseAs useAs) {
        return PermissionRows.terminal(useAs, weather(context));
    }

    private static boolean weather(@NonNull Context context) {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
        return prefs == null || prefs.isStatusWidgetWeatherEnabled();
    }

    /** The phone's answers are read again. */
    void refresh() {
        Context context = activity();
        if (context == null) return;
        for (Map.Entry<PermissionRows.Id, FlowRows.Row> entry : mRows.entrySet())
            entry.getValue().setTicked(granted(context, entry.getKey()));
    }

    // ---- rows -------------------------------------------------------------------------------

    void add(@NonNull Context context, @NonNull LinearLayout section, @NonNull PermissionRows.Id id) {
        FlowRows.Row row = FlowRows.row(section, titleOf(id), lineOf(id));
        row.withTick(granted(context, id));
        if (id == PermissionRows.Id.PRIVILEGED) addBackendPick(context, row);
        else row.onTap(() -> ask(id));
        mRows.put(id, row);
    }

    /** The default home app, asking to be chosen until it is; then a tick, and a tap still changes it. */
    void addHomeApp(@NonNull Context context, @NonNull LinearLayout section) {
        PermissionRows.Id id = PermissionRows.Id.HOME_APP;
        if (granted(context, id)) {
            add(context, section, id);
            return;
        }
        FlowRows.choice(FlowRows.row(section, titleOf(id), R.string.flow_review_home_app_line),
            context.getString(R.string.flow_review_choose), () -> ask(id));
    }

    private void ask(@NonNull PermissionRows.Id id) {
        SetupState state = mState;
        SetupState.Actions actions = state == null ? null : state.actions();
        if (actions == null) return;
        Activity activity = actions.activity();
        if (granted(activity, id) && id != PermissionRows.Id.HOME_APP) return;
        boolean asked = mAsked.contains(id);
        switch (id) {
            case FILES:
                PermissionActions.askFiles(activity);
                break;
            case NOTIFICATIONS:
                mAsked.add(id);
                PermissionActions.askNotifications(activity, asked);
                break;
            case NOTIFICATION_ACCESS:
                PermissionActions.askNotificationAccess(activity);
                break;
            case LOCATION:
                mAsked.add(id);
                PermissionActions.askRuntime(activity, Manifest.permission.ACCESS_COARSE_LOCATION,
                    PermissionActions.REQUEST_CODE_LOCATION, asked);
                break;
            case HOME_APP:
                PermissionActions.askHomeApp(activity);
                break;
            case ACCESSIBILITY:
                PermissionActions.askAccessibility(activity);
                break;
            case WALLPAPER:
                mAsked.add(id);
                PermissionActions.askRuntime(activity, Manifest.permission.READ_EXTERNAL_STORAGE,
                    PermissionActions.REQUEST_CODE_WALLPAPER, asked);
                break;
            case MICROPHONE:
                mAsked.add(id);
                PermissionActions.askRuntime(activity, Manifest.permission.RECORD_AUDIO,
                    PermissionActions.REQUEST_CODE_MICROPHONE, asked);
                break;
            default:
                break;
        }
    }

    // ---- privileged backend -----------------------------------------------------------------

    private void addBackendPick(@NonNull Context context, @NonNull FlowRows.Row row) {
        CharSequence[] labels = {context.getString(R.string.first_launch_perm_shizuku),
            context.getString(R.string.first_launch_perm_root)};
        View pills = FlowRows.actionPills(context, labels, index -> {
            if (index == 0) askShizuku(); else askRoot();
        });
        row.inside.setVisibility(View.VISIBLE);
        row.inside.addView(pills, SetupUi.matchWrap(0));
    }

    private void askShizuku() {
        Activity activity = activity();
        if (activity == null) return;
        Context app = activity.getApplicationContext();
        if (PrivilegedPolicyStore.getChoice(app) == PrivilegedChoice.ROOT) {
            PrivilegedPolicyStore.setChoice(app, PrivilegedChoice.AUTO);
            PrivilegedLaneBinding.getInstance().applyPolicy();
        }
        PrivilegedBackendManager manager = PrivilegedBackendManager.getInstance();
        try {
            manager.initializeShizukuOnly(app).thenAccept(available -> {
                boolean requested = available
                    && manager.requestPrivilegedPermission(
                        com.termux.privileged.ShizukuBackend.PERMISSION_REQUEST_CODE);
                activity.runOnUiThread(() -> {
                    if (!requested)
                        AppNotice.show(activity, R.string.first_launch_perm_shizuku_unavailable);
                    refreshTicks();
                });
            });
        } catch (RuntimeException unavailable) {
            AppNotice.show(activity, R.string.first_launch_perm_shizuku_unavailable);
        }
    }

    private void askRoot() {
        Activity activity = activity();
        if (activity == null) return;
        Context app = activity.getApplicationContext();
        PrivilegedPolicyStore.setChoice(app, PrivilegedChoice.ROOT);
        PrivilegedBackendManager manager = PrivilegedBackendManager.getInstance();
        try {
            // The superuser's own box shows while the backend is picked again.
            manager.initializeIfNeeded(app).thenCompose(ready -> manager.reselectBackend())
                .thenAccept(ready -> {
                    PrivilegedLaneBinding.getInstance().applyPolicy();
                    activity.runOnUiThread(this::refreshTicks);
                });
        } catch (RuntimeException unavailable) {
            refreshTicks();
        }
    }

    @Nullable
    private Activity activity() {
        SetupState state = mState;
        SetupState.Actions actions = state == null ? null : state.actions();
        return actions == null ? null : actions.activity();
    }

    private void refreshTicks() {
        refresh();
    }

    // ---- what the phone allows --------------------------------------------------------------

    static boolean granted(@NonNull Context context, @NonNull PermissionRows.Id id) {
        switch (id) {
            case FILES: return PermissionActions.filesGranted(context);
            case NOTIFICATIONS: return PermissionActions.notificationsGranted(context);
            case NOTIFICATION_ACCESS:
                return com.termux.app.launcher.notifications.LauncherNotificationAccess
                    .isEnabled(context);
            case LOCATION: return PermissionActions.locationGranted(context);
            case PRIVILEGED: return backendReady();
            case HOME_APP: return SetupCardSystem.isDefaultHome(context);
            case ACCESSIBILITY:
                return com.termux.app.launcher.LauncherLockAccessibilityAccess.isEnabled(context);
            case WALLPAPER: return PermissionActions.wallpaperGranted(context);
            case MICROPHONE: return PermissionActions.microphoneGranted(context);
            default: return false;
        }
    }

    private static boolean backendReady() {
        PrivilegedBackendManager.BackendState state =
            PrivilegedBackendManager.getInstance().getBackendState();
        return state == PrivilegedBackendManager.BackendState.READY
            || state == PrivilegedBackendManager.BackendState.FALLBACK_SHELL;
    }

    static int titleOf(@NonNull PermissionRows.Id id) {
        switch (id) {
            case FILES: return R.string.first_launch_perm_files;
            case NOTIFICATIONS: return R.string.first_launch_perm_notifications;
            case NOTIFICATION_ACCESS: return R.string.first_launch_perm_notification_access;
            case LOCATION: return R.string.first_launch_perm_location;
            case PRIVILEGED: return R.string.first_launch_perm_privileged;
            case HOME_APP: return R.string.first_launch_perm_home_app;
            case ACCESSIBILITY: return R.string.flow_extras_sleep;
            case WALLPAPER: return R.string.first_launch_look_wallpaper;
            default: return R.string.first_launch_perm_microphone;
        }
    }

    private static int lineOf(@NonNull PermissionRows.Id id) {
        switch (id) {
            case FILES: return R.string.first_launch_perm_files_line;
            case NOTIFICATIONS: return R.string.first_launch_perm_notifications_line;
            case NOTIFICATION_ACCESS: return R.string.first_launch_perm_notification_access_line;
            case LOCATION: return R.string.first_launch_perm_location_line;
            case PRIVILEGED: return R.string.first_launch_perm_privileged_line;
            case HOME_APP: return R.string.first_launch_perm_home_app_line;
            case ACCESSIBILITY: return R.string.flow_access_sleep_line;
            case WALLPAPER: return R.string.first_launch_look_wallpaper_line;
            default: return R.string.first_launch_perm_microphone_line;
        }
    }
}
