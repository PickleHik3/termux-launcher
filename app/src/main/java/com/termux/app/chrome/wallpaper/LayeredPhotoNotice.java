package com.termux.app.chrome.wallpaper;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.os.Build;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.MakeFailure;
import androidx.core.app.NotificationCompat;

import com.termux.R;
import com.termux.ai.LayeredMaker;
import com.termux.app.notice.AppNotice;
import com.termux.shared.logger.Logger;

/**
 * Says when a Layered photo the user left is ready, or was not made: a notification that opens the
 * making screen on it ({@link LayeredPhotoActivity#openIntent}), or the launcher's notice pill when
 * notifications are off. Nothing is said while the making screen shows that make; it says it
 * itself.
 *
 * <p>One listener on the {@link LayeredMaker} for the process, attached by the making screen when
 * it starts a make; it holds the application context only. It speaks only for a make it saw
 * running, so attaching after an end (the maker hands the current state at once) says nothing.</p>
 */
public final class LayeredPhotoNotice {

    private static final String LOG_TAG = "LayeredPhotoNotice";
    private static final String CHANNEL_ID = "termux_launcher_layered_photo";
    private static final int NOTIFICATION_ID = 24115;

    @Nullable private static LayeredMaker.Listener sListener;
    /** The make the screen in front shows, or null; main thread. */
    @Nullable private static String sShownId;
    /** The make last seen running; main thread. */
    @Nullable private static String sRunningId;

    /** Makes started in edit mode: their notice reopens edit mode on the Depth card. Main thread. */
    @NonNull private static final java.util.Set<String> sEditModeIds = new java.util.HashSet<>();

    private LayeredPhotoNotice() {}

    /** Make {@code id} was started from edit mode's Depth effects row. Main thread. */
    @MainThread
    public static void editModeMake(@NonNull String id) {
        sEditModeIds.add(id);
    }

    /**
     * What the notice opens for make {@code id}: edit mode on its Depth card, carrying the make so
     * it comes back finished, not made again; the making screen for any other.
     */
    @NonNull
    static android.content.Intent intentFor(@NonNull Context app, @NonNull String id) {
        if (!sEditModeIds.contains(id)) return LayeredPhotoActivity.openIntent(app, id);
        // By name: the launcher's activity is not imported here, and the class keeps its name in every edition.
        return new android.content.Intent().setClassName(app, "com.termux.app.TermuxActivity")
            .putExtra(com.termux.app.editmode.EditModeDoor.EXTRA_CARD, com.termux.app.things.ThingIds.DEPTH)
            .putExtra(DepthEffects.EXTRA_MAKE, id)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK
                | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    /**
     * Where a tap on the notice for make {@code id} goes ({@link #intentFor}). On the notice's own
     * request code: FLAG_UPDATE_CURRENT rewrites every tap that shares code and target.
     */
    @NonNull
    static PendingIntent tapIntent(@NonNull Context app, @NonNull String id) {
        int flags = PendingIntent.FLAG_UPDATE_CURRENT
            | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);
        return PendingIntent.getActivity(app, NOTIFICATION_ID, intentFor(app, id), flags);
    }

    /** Starts listening, once per process. Main thread. */
    @MainThread
    public static void watch(@NonNull Context context) {
        if (sListener != null) return;
        Context app = context.getApplicationContext();
        sListener = state -> onState(app, state);
        LayeredMaker.get(app).addListener(sListener);
    }

    /** The making screen shows make {@code id} (null: it left); its notification goes. Main thread. */
    @MainThread
    public static void showing(@NonNull Context context, @Nullable String id) {
        sShownId = id;
        if (id != null) cancel(context.getApplicationContext());
    }

    @MainThread
    private static void onState(@NonNull Context app, @NonNull LayeredMaker.State state) {
        if (state.phase == LayeredMaker.Phase.RUNNING) {
            sRunningId = state.id;
            return;
        }
        boolean sawRunning = state.id.equals(sRunningId);
        if (state.phase == LayeredMaker.Phase.DONE || state.phase == LayeredMaker.Phase.FAILED
            || state.phase == LayeredMaker.Phase.CANCELLED) {
            sRunningId = null;
        }
        if (!sawRunning || state.id.equals(sShownId)) return;
        if (state.phase == LayeredMaker.Phase.DONE) {
            tell(app, state.id, app.getString(R.string.layered_photo_notice_ready),
                app.getString(R.string.layered_photo_notice_ready_text));
        } else if (state.phase == LayeredMaker.Phase.FAILED) {
            tell(app, state.id, app.getString(R.string.layered_photo_notice_failed),
                app.getString(MakeFailure.of(state.code).text()));
        }
    }

    private static void tell(@NonNull Context app, @NonNull String id, @NonNull String title, @NonNull String text) {
        if (!PhotoShaderNotification.canPost(app)) {
            AppNotice.show(app, title, false);
            return;
        }
        NotificationManager manager = app.getSystemService(NotificationManager.class);
        if (manager == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.getNotificationChannel(CHANNEL_ID) == null) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                app.getString(R.string.layered_photo_notice_channel), NotificationManager.IMPORTANCE_DEFAULT);
            channel.setDescription(app.getString(R.string.layered_photo_notice_channel_description));
            manager.createNotificationChannel(channel);
        }
        PendingIntent open = tapIntent(app, id);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_service_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true);
        try {
            manager.notify(NOTIFICATION_ID, builder.build());
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Posting the notice failed", e);
        }
    }

    private static void cancel(@NonNull Context app) {
        NotificationManager manager = app.getSystemService(NotificationManager.class);
        if (manager != null) manager.cancel(NOTIFICATION_ID);
    }
}
