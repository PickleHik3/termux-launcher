package com.termux.app.setup;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.wall.UseAs;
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
        row.onTap(() -> ask(id));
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
            default:
                break;
        }
    }

    @Nullable
    private Activity activity() {
        SetupState state = mState;
        SetupState.Actions actions = state == null ? null : state.actions();
        return actions == null ? null : actions.activity();
    }

    // ---- what the phone allows --------------------------------------------------------------

    static boolean granted(@NonNull Context context, @NonNull PermissionRows.Id id) {
        switch (id) {
            case NOTIFICATIONS: return PermissionActions.notificationsGranted(context);
            case NOTIFICATION_ACCESS:
                return com.termux.app.launcher.notifications.LauncherNotificationAccess
                    .isEnabled(context);
            case LOCATION: return PermissionActions.locationGranted(context);
            case HOME_APP: return SetupCardSystem.isDefaultHome(context);
            case ACCESSIBILITY:
                return com.termux.app.launcher.LauncherLockAccessibilityAccess.isEnabled(context);
            case WALLPAPER: return PermissionActions.wallpaperGranted(context);
            default: return false;
        }
    }

    static int titleOf(@NonNull PermissionRows.Id id) {
        switch (id) {
            case NOTIFICATIONS: return R.string.first_launch_perm_notifications;
            case NOTIFICATION_ACCESS: return R.string.first_launch_perm_notification_access;
            case LOCATION: return R.string.first_launch_perm_location;
            case HOME_APP: return R.string.first_launch_perm_home_app;
            case ACCESSIBILITY: return R.string.flow_extras_sleep;
            default: return R.string.first_launch_look_wallpaper;
        }
    }

    private static int lineOf(@NonNull PermissionRows.Id id) {
        switch (id) {
            case NOTIFICATIONS: return R.string.first_launch_perm_notifications_line;
            case NOTIFICATION_ACCESS: return R.string.first_launch_perm_notification_access_line;
            case LOCATION: return R.string.first_launch_perm_location_line;
            case HOME_APP: return R.string.first_launch_perm_home_app_line;
            case ACCESSIBILITY: return R.string.flow_access_sleep_line;
            default: return R.string.first_launch_look_wallpaper_line;
        }
    }
}
