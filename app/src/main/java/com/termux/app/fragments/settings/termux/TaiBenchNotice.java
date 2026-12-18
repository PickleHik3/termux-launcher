package com.termux.app.fragments.settings.termux;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.app.activities.SettingsActivity;
import com.termux.shared.notification.NotificationUtils;

/**
 * The benchmark's one notification: while a run waits for you to come back, which model and step
 * it paused at, with Open and Stop. Shown only while paused and away from the run screen; a run
 * that goes on needs none, as you are on its screen. Not ongoing: it may be swiped away, and the
 * run still stops on its own after 30 minutes away.
 */
public final class TaiBenchNotice {
    private static final String CHANNEL_ID = "tai_benchmark";
    private static final String GROUP = "tai_benchmark";
    private static final int NOTIFICATION_ID = 1460;
    static final String ACTION_STOP = "com.termux.app.tai.action.BENCH_STOP";

    private TaiBenchNotice() {
    }

    /** Posts or updates the paused notification: {@code title} the model, {@code text} the step. */
    static void showPaused(@NonNull Context context, @NonNull String title, @NonNull String text) {
        Context app = context.getApplicationContext();
        NotificationManager manager = NotificationUtils.getNotificationManager(app);
        if (manager == null) return;
        try {
            NotificationUtils.setupNotificationChannel(app, CHANNEL_ID,
                app.getString(R.string.tai_bench_notice_channel), NotificationManager.IMPORTANCE_LOW);
            Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(app, CHANNEL_ID) : new Notification.Builder(app);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);
            Intent open = SettingsActivity.createFragmentIntent(app, TaiBenchRunFragment.class, R.string.tai_bench_run_title);
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent openIntent = PendingIntent.getActivity(app, com.termux.app.notice.NotificationTap.AI_BENCH.code(), open, flags);
            PendingIntent stopIntent = PendingIntent.getBroadcast(app, NOTIFICATION_ID,
                new Intent(app, StopReceiver.class).setAction(ACTION_STOP), flags);
            builder.setSmallIcon(R.drawable.ic_service_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(openIntent)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                // A group of its own, so Android does not bundle it with the terminal's session.
                .setGroup(GROUP)
                .addAction(new Notification.Action.Builder(null, app.getString(R.string.tai_bench_notice_open), openIntent).build())
                .addAction(new Notification.Action.Builder(null, app.getString(R.string.tai_bench_stop), stopIntent).build());
            manager.notify(NOTIFICATION_ID, builder.build());
        } catch (RuntimeException ignored) {
            // A notice that cannot show must not stop the run.
        }
    }

    static void cancel(@NonNull Context context) {
        NotificationManager manager = NotificationUtils.getNotificationManager(context.getApplicationContext());
        if (manager != null) manager.cancel(NOTIFICATION_ID);
    }

    /** The notification's Stop: stops the run as the screen's Stop does. Not exported. */
    public static final class StopReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || !ACTION_STOP.equals(intent.getAction())) return;
            cancel(context);
            TaiBenchSession.get().stop(context);
        }
    }
}
