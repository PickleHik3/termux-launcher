package com.termux.app.install;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.os.Build;
import android.os.SystemClock;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.shared.notification.NotificationUtils;

/**
 * The install's notification: while it runs, its title, step and progress, which reopen the
 * screen; when it ends with no screen showing, one line saying how, cleared by a tap. Never shown
 * over the screen itself. Updates at most once a second.
 */
final class InstallNotice implements InstallRun.Listener {

    private static final String GROUP = "launcher_install";
    private static final String CHANNEL_ID = "launcher_install";
    private static final int NOTIFICATION_ID = 1450;
    private static final long MIN_UPDATE_MS = 1000L;

    @NonNull private final Context app;
    @NonNull private final InstallRun run;
    private long lastPostAt;
    @NonNull private String lastText = "";
    private boolean showing;
    private InstallRun.State lastState = InstallRun.State.IDLE;

    InstallNotice(@NonNull Context app, @NonNull InstallRun run) {
        this.app = app;
        this.run = run;
    }

    @MainThread
    @Override
    public void onInstallChanged() {
        InstallRun.Snapshot now = run.snapshot();
        InstallRun.State previous = lastState;
        lastState = now.state;
        if (run.isScreenShown() || now.state == InstallRun.State.IDLE) {
            cancel();
            return;
        }
        if (now.state == InstallRun.State.RUNNING) {
            String text = now.stopping ? app.getString(R.string.install_state_stopping)
                : InstallScreen.step(app, now.step, now.subject);
            long at = SystemClock.elapsedRealtime();
            if (showing && text.equals(lastText) && at - lastPostAt < MIN_UPDATE_MS) return;
            lastText = text;
            lastPostAt = at;
            // The job's own name ("Linux apps", "Removing XFCE"), as the screen's title says it.
            post(InstallScreen.title(app, now.job), text, now.percent, true);
            return;
        }
        // Ended while nobody watched: say how, once, at the moment it ends.
        boolean endedNow = previous == InstallRun.State.RUNNING
            || (now.state == InstallRun.State.INTERRUPTED && previous == InstallRun.State.IDLE);
        if (now.state.ended() && endedNow) {
            String title = InstallScreen.title(app, now.job);
            post(now.state == InstallRun.State.DONE
                    ? app.getString(R.string.install_notice_done, title)
                    : app.getString(R.string.install_notice_failed, title),
                null, -2, false);
        }
    }

    private void post(@NonNull String title, String text, int percent, boolean ongoing) {
        NotificationManager manager = NotificationUtils.getNotificationManager(app);
        if (manager == null) return;
        try {
            NotificationUtils.setupNotificationChannel(app, CHANNEL_ID,
                app.getString(R.string.install_channel), NotificationManager.IMPORTANCE_LOW);
            Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(app, CHANNEL_ID) : new Notification.Builder(app);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);
            builder.setSmallIcon(R.drawable.ic_service_notification)
                .setContentTitle(title)
                .setOngoing(ongoing)
                .setAutoCancel(!ongoing)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                // A group of its own: left ungrouped, Android bundles it with the terminal's
                // session notification, and a tap on that bundle opens the launcher, not this run.
                .setGroup(GROUP);
            android.content.Intent open = InstallScreen.intent(app);
            if (open != null) builder.setContentIntent(PendingIntent.getActivity(app, NOTIFICATION_ID, open, flags));
            if (text != null) builder.setContentText(text);
            if (percent >= 0) builder.setProgress(100, percent, false);
            else if (percent == -1) builder.setProgress(0, 0, true);
            manager.notify(NOTIFICATION_ID, builder.build());
            showing = ongoing;
        } catch (RuntimeException e) {
            // A notice that cannot show must not stop the install.
        }
    }

    private void cancel() {
        NotificationManager manager = NotificationUtils.getNotificationManager(app);
        if (manager != null) manager.cancel(NOTIFICATION_ID);
        showing = false;
    }
}
