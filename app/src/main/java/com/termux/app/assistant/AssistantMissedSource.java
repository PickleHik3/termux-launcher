package com.termux.app.assistant;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.R;
import com.termux.ai.TaiRemoteSettings;
import com.termux.app.launcher.notifications.LauncherNotificationAccess;
import com.termux.app.launcher.widget.builtin.NotificationsWidgetData;
import com.termux.app.launcher.widget.builtin.NotificationsWidgetView;
import com.termux.launcherctl.LauncherCtlNotificationListener;

import java.util.Collections;
import java.util.Set;

/** The phone's side of "What did I miss?": its notifications, what was summed up before, and what may be sent online. */
class AssistantMissedSource {

    private static final String KEY_TOLD = "missed_told_ids";
    private static final int LIMIT = 200;

    private final Context context;
    private final SharedPreferences prefs;
    private final TaiRemoteSettings online;
    /** Held here: the preferences keep only a weak hold on it. */
    @Nullable private SharedPreferences.OnSharedPreferenceChangeListener told;

    AssistantMissedSource(@NonNull Context context) {
        this.context = context.getApplicationContext();
        prefs = this.context.getSharedPreferences(AssistantPageController.PREFS, Context.MODE_PRIVATE);
        online = new TaiRemoteSettings(this.context);
    }

    /** Whether the launcher may read notifications. */
    boolean access() {
        return LauncherNotificationAccess.isEnabled(context);
    }

    /** Whether the online service may be sent them; null while the user was not asked. */
    @Nullable
    Boolean sends() {
        return online.sendsNotifications();
    }

    void setSends(boolean sends) {
        online.setSendsNotifications(sends);
    }

    /** Those still in the shade, of the last day at most: all, or the ones no summary told yet. */
    @WorkerThread
    @NonNull
    AssistantMissed.Picked read(boolean all) {
        long since = System.currentTimeMillis() - NotificationsWidgetData.WINDOW_MS;
        return AssistantMissed.pick(NotificationsWidgetData.every(NotificationsWidgetView.readRows(context), since, LIMIT,
            LauncherCtlNotificationListener.activeSilentKeys(), Collections.emptySet()), context.getPackageName(),
            all ? Collections.emptySet() : prefs.getStringSet(KEY_TOLD, Collections.emptySet()));
    }

    /** A summary was written: {@code seen} is no longer new. */
    void told(@NonNull Set<String> seen) {
        prefs.edit().putStringSet(KEY_TOLD, seen).apply();
    }

    /** {@code then} runs on the main thread after each summary, whichever chat asked for it; null to stop. */
    void onTold(@Nullable Runnable then) {
        if (told != null) prefs.unregisterOnSharedPreferenceChangeListener(told);
        told = then == null ? null : (changed, key) -> {
            if (KEY_TOLD.equals(key)) then.run();
        };
        if (told != null) prefs.registerOnSharedPreferenceChangeListener(told);
    }

    /** The app's language, as its model is told it. */
    @NonNull
    AssistantMissedPrompt prompt() {
        return new AssistantMissedPrompt(context.getResources().getConfiguration().getLocales().get(0));
    }

    /** The launcher's own answer. */
    @NonNull
    String says(@NonNull AssistantMissed.Kind kind) {
        switch (kind) {
            case ASKS: return context.getString(R.string.assistant_missed_ask, online.serviceName());
            case KEPT: return context.getString(R.string.assistant_missed_kept, online.serviceName());
            case NO_ACCESS: return context.getString(R.string.assistant_missed_no_access);
            // Of a summary, when nothing waits for the user.
            default: return context.getString(R.string.assistant_missed_nothing);
        }
    }

    @NonNull
    String saysNone() {
        return context.getString(R.string.assistant_missed_none);
    }

    @NonNull
    String saysCount(int count) {
        return context.getResources().getQuantityString(R.plurals.assistant_missed_new, count, count);
    }
}
