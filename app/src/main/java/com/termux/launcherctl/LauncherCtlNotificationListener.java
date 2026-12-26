package com.termux.launcherctl;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.Person;

import com.termux.app.launcher.notifications.LauncherNotificationAccess;
import com.termux.app.launcher.notifications.LauncherNotificationBadgeStore;
import com.termux.app.launcher.notifications.NotificationCardSurface;
import com.termux.app.statusbar.MediaSessionPick;
import com.termux.app.statusbar.TopPaneFeed;
import com.termux.app.statusbar.TopPaneMediaState;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Feeds what is playing to {@link TopPaneFeed}, keeps the app-icon dots current, and
 * hands the notifications of the apps the user enabled to {@link LauncherCtlNotificationStore}
 * (and to the {@code /v1/notifications/active} route through {@link #captureActive}). What is playing depends on listener access, so it surfaces only while this service is
 * connected.
 */
public class LauncherCtlNotificationListener extends NotificationListenerService
        implements TopPaneFeed.Controls {
    private static final String LOG_TAG = "LauncherCtlNotifListener";
    private static final String NOTIFICATION_LISTENER_HINT =
        "Enable notification access for Trmx Launcher so notification history can be recorded.";

    /** At most this often does the bar coming on screen re-read the active sessions. */
    private static final long MEDIA_RESYNC_MIN_INTERVAL_MS = 1000L;

    /** How long a listener the user allowed may take to connect before the system is asked for it. */
    static final long CONNECT_GRACE_MS = 10_000L;
    /** At most this often is the system asked. */
    static final long RECONNECT_MIN_INTERVAL_MS = 60_000L;

    private static final Handler sMain = new Handler(Looper.getMainLooper());
    private static boolean sConnectCheckPending;
    private static long sReconnectAskedMs = Long.MIN_VALUE / 2;

    private static volatile boolean listenerConnected;
    private static volatile LauncherCtlNotificationListener activeInstance;

    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    /**
     * Group key of every active notification that is not a group summary, by key, so the history
     * can tell whether a summary has children without asking for the whole shade again.
     */
    private final ConcurrentHashMap<String, String> mChildGroups = new ConcurrentHashMap<>();
    @Nullable private volatile TermuxAppSharedPreferences mPreferences;
    /** Read from the listener, main and API threads, so concurrent. */
    private final Map<String, String> mAppLabels = new ConcurrentHashMap<>();
    private final MediaSessionManager.OnActiveSessionsChangedListener mSessionsListener =
        controllers -> {
            if (isLive()) watchSessions(controllers);
        };

    /**
     * Every active media session, in the system's priority order, each with a callback of its
     * own. The sessions-changed callback only says when a session comes or goes, not when one
     * that is already active starts playing, so the media row follows a player only if every
     * session is watched, not just the one on the row. Only playback states are kept for the
     * sessions not followed: their artwork is never held.
     */
    private final LinkedHashMap<MediaSession.Token, WatchedSession> mWatched = new LinkedHashMap<>();
    /** The watched session the media row follows, picked by {@link MediaSessionPick}. */
    @Nullable private WatchedSession mFollowed;
    @Nullable private MediaController mTopPaneController;
    /**
     * What {@link #mTopPaneController} last reported, kept from its callbacks so republishing
     * needs no binder call and an unchanged track keeps the same artwork bitmap (which is what
     * lets {@link TopPaneFeed#setMedia} see the state as unchanged).
     */
    @Nullable private PlaybackState mTopPaneState;
    @Nullable private MediaMetadata mTopPaneMetadata;
    private long mLastMediaResyncMs = Long.MIN_VALUE / 2;

    /**
     * Between {@link #onListenerConnected} and {@link #onListenerDisconnected}. The system can
     * keep calling an instance it has already unbound and destroyed (dumpsys then lists the
     * listener twice); such an instance must not write the process-wide state the live one owns.
     */
    private boolean mConnected;
    private boolean mDestroyed;

    /** One active session and the callback that tells us its playback state. */
    private final class WatchedSession extends MediaController.Callback {
        @NonNull final MediaController controller;
        int state;

        WatchedSession(@NonNull MediaController controller) {
            this.controller = controller;
            this.state = stateOf(readPlaybackState(controller));
        }

        @Override public void onPlaybackStateChanged(@Nullable PlaybackState playback) {
            if (!isLive()) return;
            state = stateOf(playback);
            if (mFollowed == this) mTopPaneState = playback;
            followTopPaneSession();
        }

        @Override public void onMetadataChanged(@Nullable MediaMetadata metadata) {
            if (!isLive() || mFollowed != this) return;
            mTopPaneMetadata = metadata;
            publishTopPaneMedia();
        }

        @Override public void onSessionDestroyed() {
            if (!isLive()) return;
            unwatch(this);
            followTopPaneSession();
        }
    }

    @Override
    public void onDestroy() {
        mDestroyed = true;
        super.onDestroy();
    }

    @Override
    public void onListenerConnected() {
        if (mDestroyed) {
            Logger.logWarn(LOG_TAG, "Ignoring a connection to a destroyed listener instance");
            return;
        }
        activeInstance = this;
        mConnected = true;
        listenerConnected = true;
        Logger.logInfo(LOG_TAG, "Notification listener connected");
        TopPaneFeed.setControls(this);
        TopPaneFeed.setListenerConnected(true);
        seedChildGroups(rebuildBadges());
        registerSessionsListener();
        syncTopPaneMedia();
    }

    /**
     * The framework calls this from {@link #onDestroy} as well, so it can run twice; and it can
     * run for an instance a newer one has already replaced. Its own sessions always go;
     * the process-wide state (the dots, the feed) only when it is still the live instance.
     */
    @Override
    public void onListenerDisconnected() {
        boolean current = activeInstance == this;
        if (current) activeInstance = null;
        mConnected = false;
        unregisterSessionsListener();
        unwatchAllSessions();
        mChildGroups.clear();
        if (!current) return;
        listenerConnected = false;
        LauncherNotificationBadgeStore.clear();
        TopPaneFeed.setControls(null);
        TopPaneFeed.setListenerConnected(false);
        Logger.logWarn(LOG_TAG, "Notification listener disconnected");
        requestRebindUnlessDestroyed();
    }

    /**
     * The system unbinds a listener on its own (a crash of its host, a rebind sweep) and only
     * brings it back when asked: without this the media row and the dots stay off until the user
     * grants access again. A destroyed instance is the system letting go, so it asks nothing.
     */
    private void requestRebindUnlessDestroyed() {
        if (mDestroyed) return;
        try {
            sRebinder.accept(new ComponentName(this, LauncherCtlNotificationListener.class));
            Logger.logInfo(LOG_TAG, "Asked the system to rebind the notification listener");
        } catch (RuntimeException e) {
            Logger.logWarn(LOG_TAG, "Could not ask for a listener rebind: " + e);
        }
    }

    /** For tests: as if nothing had been asked in this process. */
    @androidx.annotation.VisibleForTesting
    static void forgetReconnects() {
        sMain.removeCallbacksAndMessages(null);
        sConnectCheckPending = false;
        sReconnectAskedMs = -RECONNECT_MIN_INTERVAL_MS;
    }

    /** Test seam: what asks the system for a rebind. */
    @androidx.annotation.VisibleForTesting
    static volatile java.util.function.Consumer<ComponentName> sRebinder =
        NotificationListenerService::requestRebind;

    /** Test seam: what makes the system let go of a listener it still counts as bound. */
    @androidx.annotation.VisibleForTesting
    static volatile java.util.function.Consumer<ComponentName> sUnbinder = name -> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            NotificationListenerService.requestUnbind(name);
        }
    };

    /**
     * Home came on screen: a listener the user allowed that has still not connected a moment later
     * is asked for again. The system can lose one without a word (no disconnect arrives in a new
     * process), and what is playing and the dots then stay off until access is given anew.
     */
    @androidx.annotation.MainThread
    public static void ensureConnected(@NonNull Context context) {
        if (listenerConnected || sConnectCheckPending) return;
        Context app = context.getApplicationContext();
        sConnectCheckPending = true;
        sMain.postDelayed(() -> {
            sConnectCheckPending = false;
            askAgainIfMissing(app);
        }, CONNECT_GRACE_MS);
    }

    private static void askAgainIfMissing(@NonNull Context context) {
        if (listenerConnected || !LauncherNotificationAccess.isEnabled(context)) return;
        long now = SystemClock.elapsedRealtime();
        if (now - sReconnectAskedMs < RECONNECT_MIN_INTERVAL_MS) return;
        sReconnectAskedMs = now;
        ComponentName name = LauncherNotificationAccess.listenerComponent(context);
        try {
            // A rebind alone does nothing for a listener the system believes it holds. Before Android 14
            // there is no unbind to ask for, so there it only helps one the system knows it let go of.
            sUnbinder.accept(name);
            sRebinder.accept(name);
            Logger.logWarn(LOG_TAG, "Notification listener allowed but not connected; asking the system for it");
        } catch (RuntimeException e) {
            Logger.logWarn(LOG_TAG, "Could not ask for the notification listener: " + e);
        }
    }

    /** Whether this instance is the connection the process listens through. */
    private boolean isLive() {
        return mConnected && !mDestroyed && activeInstance == this;
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (!isLive()) return;
        LauncherNotificationBadgeStore.onNotificationPosted(sbn, null);
        onShadePosted(sbn);
        persistPosted(sbn);
        refreshTopPaneMediaFor(sbn);
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn, NotificationListenerService.RankingMap rankingMap) {
        if (!isLive()) return;
        LauncherNotificationBadgeStore.onNotificationPosted(sbn, rankingMap);
        onShadePosted(sbn);
        persistPosted(sbn);
        refreshTopPaneMediaFor(sbn);
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        if (!isLive()) return;
        LauncherNotificationBadgeStore.onNotificationRemoved(sbn);
        if (sbn != null) mChildGroups.remove(sbn.getKey());
        persistRemoved(sbn);
        refreshTopPaneMediaFor(sbn);
    }

    /** Records a post for the history's group lookup. */
    private void onShadePosted(@Nullable StatusBarNotification sbn) {
        if (sbn == null || sbn.getKey() == null) return;
        if (sbn.getNotification() == null) mChildGroups.remove(sbn.getKey());
        else trackChildGroup(sbn);
    }

    private void trackChildGroup(@NonNull StatusBarNotification sbn) {
        String groupKey = sbn.getGroupKey();
        if (isGroupSummary(sbn) || groupKey == null) mChildGroups.remove(sbn.getKey());
        else mChildGroups.put(sbn.getKey(), groupKey);
    }

    private void seedChildGroups(@Nullable StatusBarNotification[] active) {
        mChildGroups.clear();
        if (active == null) return;
        for (StatusBarNotification sbn : active) {
            if (sbn == null || sbn.getKey() == null || sbn.getNotification() == null) continue;
            trackChildGroup(sbn);
        }
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn, NotificationListenerService.RankingMap rankingMap) {
        onNotificationRemoved(sbn);
    }

    public static boolean isListenerConnected() {
        return listenerConnected;
    }

    /**
     * The keys of the notifications in the shade that the system ranks below the default
     * importance: the ones that arrive without a sound or a peek. Empty when the listener is not
     * connected.
     */
    @NonNull
    public static Set<String> activeSilentKeys() {
        Set<String> keys = new HashSet<>();
        LauncherCtlNotificationListener listener = activeInstance;
        if (listener == null) return keys;
        try {
            RankingMap map = listener.getCurrentRanking();
            if (map == null) return keys;
            Ranking ranking = new Ranking();
            for (String key : map.getOrderedKeys()) {
                if (map.getRanking(key, ranking)
                    && ranking.getImportance() < android.app.NotificationManager.IMPORTANCE_DEFAULT) {
                    keys.add(key);
                }
            }
        } catch (Exception e) {
            Logger.logWarn(LOG_TAG, "Could not read notification importance: " + e.getMessage());
        }
        return keys;
    }

    public static boolean dismissNotification(String key) {
        LauncherCtlNotificationListener listener = activeInstance;
        if (listener == null || key == null || key.isEmpty()) return false;
        try {
            listener.cancelNotification(key);
            return true;
        } catch (Throwable throwable) {
            Logger.logWarn(LOG_TAG, "Failed to dismiss notification: " + throwable.getMessage());
            return false;
        }
    }

    /** The live notification behind {@code key}, or null when it is gone or the listener is not bound. */
    @Nullable
    public static StatusBarNotification findActive(@Nullable String key) {
        LauncherCtlNotificationListener listener = activeInstance;
        if (listener == null || key == null || key.isEmpty()) return null;
        return listener.activeNotification(key);
    }

    /** The notifications in the shade now; null when the listener is not bound or cannot read them. */
    @Nullable
    public static StatusBarNotification[] activeNotifications() {
        LauncherCtlNotificationListener listener = activeInstance;
        if (listener == null) return null;
        try {
            return listener.getActiveNotifications();
        } catch (Throwable throwable) {
            Logger.logWarn(LOG_TAG, "Could not read the shade: " + throwable.getMessage());
            return null;
        }
    }

    /** The keys of the notifications in the shade that take a typed reply. */
    @NonNull
    public static Set<String> replyableKeys() {
        Set<String> keys = new HashSet<>();
        LauncherCtlNotificationListener listener = activeInstance;
        if (listener == null) return keys;
        try {
            StatusBarNotification[] active = listener.getActiveNotifications();
            if (active == null) return keys;
            for (StatusBarNotification sbn : active) {
                if (sbn != null && NotificationCardSurface.replyAction(sbn.getNotification()) != null) {
                    keys.add(sbn.getKey());
                }
            }
        } catch (Throwable throwable) {
            Logger.logWarn(LOG_TAG, "Could not read reply actions: " + throwable.getMessage());
        }
        return keys;
    }

    /**
     * Opens {@code key} the way tapping it in the shade would: its
     * {@code contentIntent} is sent and an auto-cancelling notification is cleared. False when the
     * notification is gone, has no such intent, or the intent was cancelled; the caller then
     * opens the app.
     */
    public static boolean openNotification(@Nullable String key) {
        StatusBarNotification sbn = findActive(key);
        Notification notification = sbn == null ? null : sbn.getNotification();
        if (notification == null || notification.contentIntent == null) return false;
        try {
            notification.contentIntent.send();
        } catch (Throwable throwable) {
            Logger.logWarn(LOG_TAG, "Notification content intent failed: " + throwable.getMessage());
            return false;
        }
        if ((notification.flags & Notification.FLAG_AUTO_CANCEL) != 0) dismissNotification(key);
        return true;
    }

    public static String getListenerHint() {
        return NOTIFICATION_LISTENER_HINT;
    }

    /** Rebuilds the dots from the whole shade and hands the shade back, or null on failure. */
    @Nullable
    private StatusBarNotification[] rebuildBadges() {
        try {
            StatusBarNotification[] active = getActiveNotifications();
            LauncherNotificationBadgeStore.syncFromActiveNotifications(active, null);
            return active;
        } catch (Exception e) {
            Logger.logErrorExtended(LOG_TAG, "Failed to rebuild notification badges: " + e.getMessage());
            return null;
        }
    }

    /**
     * The preferences, built once: building them resolves a package context, which is not
     * something to do per notification. The getters still read the live store, so a change in
     * Settings is seen on the next notification.
     */
    @Nullable
    private TermuxAppSharedPreferences preferences() {
        TermuxAppSharedPreferences preferences = mPreferences;
        if (preferences == null) {
            preferences = TermuxAppSharedPreferences.build(this);
            mPreferences = preferences;
        }
        return preferences;
    }

    /**
     * What the history keeps, read from preferences on every call so a change in Settings takes
     * effect on the next notification.
     *
     * <p>Notification access alone does not authorise writing anything: it is granted for dots
     * and what is playing, which read notifications in memory and forget them. History
     * persists them under the Termux home, where anything running as the app UID -- any package
     * installed in the shell, any script a user pastes -- can read message bodies long after the
     * notification itself is gone. So it records only the packages the user put in the set.
     */
    private static final class HistoryConfig {
        final Set<String> packages;
        final boolean maskCodes;
        final int retentionDays;

        HistoryConfig(Set<String> packages, boolean maskCodes, int retentionDays) {
            this.packages = packages;
            this.maskCodes = maskCodes;
            this.retentionDays = retentionDays;
        }
    }

    @Nullable
    private HistoryConfig historyConfig() {
        try {
            TermuxAppSharedPreferences preferences = preferences();
            if (preferences == null) return null;
            return new HistoryConfig(preferences.getNotificationHistoryPackages(),
                preferences.isNotificationHistoryMaskCodesEnabled(),
                preferences.getNotificationHistoryRetentionDays());
        } catch (Exception e) {
            Logger.logErrorExtended(LOG_TAG, "Failed to read notification history preferences: " + e.getMessage());
            return null;
        }
    }

    private void persistPosted(StatusBarNotification sbn) {
        if (sbn == null || sbn.getNotification() == null) return;
        HistoryConfig config = historyConfig();
        if (config == null || !config.packages.contains(sbn.getPackageName())) return;
        try {
            List<LauncherCtlNotificationEvent> rows = capture(sbn);
            LauncherCtlNotificationStore.getInstance()
                .persistPosted(rows, config.maskCodes, config.retentionDays);
        } catch (Exception e) {
            Logger.logErrorExtended(LOG_TAG, "Failed to persist posted notification: " + e.getMessage());
        }
    }

    private void persistRemoved(StatusBarNotification sbn) {
        if (sbn == null) return;
        HistoryConfig config = historyConfig();
        if (config == null || !config.packages.contains(sbn.getPackageName())) return;
        LauncherCtlNotificationStore.getInstance().persistRemoved(sbn.getKey());
    }

    /**
     * What is in the shade now for the given apps, newest first, or null when the listener is not
     * connected. Cut from the same capture the history uses, so noise (ongoing, progress, media,
     * a group summary its children already cover) is left out here too.
     */
    @Nullable
    public static List<LauncherCtlNotificationEvent> captureActive(@NonNull Set<String> packages,
                                                                   boolean maskCodes) {
        LauncherCtlNotificationListener listener = activeInstance;
        if (listener == null) return null;
        List<LauncherCtlNotificationEvent> rows = new ArrayList<>();
        try {
            StatusBarNotification[] active = listener.getActiveNotifications();
            if (active == null) return rows;
            for (StatusBarNotification sbn : active) {
                if (sbn == null || sbn.getNotification() == null) continue;
                if (!packages.contains(sbn.getPackageName())) continue;
                for (LauncherCtlNotificationEvent row : listener.capture(sbn)) {
                    rows.add(maskCodes ? row.mapText(LauncherCtlNotificationMasker::mask) : row);
                }
            }
        } catch (Exception e) {
            Logger.logErrorExtended(LOG_TAG, "Failed to read active notifications: " + e.getMessage());
        }
        rows.sort((a, b) -> Long.compare(b.messageTime, a.messageTime));
        return rows;
    }

    /**
     * One row per distinct message in a notification, or none when it is noise.
     *
     * <p>Noise is what says nothing a person would look up later: ongoing notifications (a running
     * service, a call), progress bars, media controls, and a group summary. A summary is skipped
     * when its children are in the shade, since they carry the individual messages, and when it has
     * no lines of its own (it is only a counter, "3 new messages"). One that does carry InboxStyle
     * lines or messages and has no children is the only place the content lives, so it is kept.
     */
    @NonNull
    private List<LauncherCtlNotificationEvent> capture(@NonNull StatusBarNotification sbn) {
        Notification notification = sbn.getNotification();
        Bundle extras = notification.extras != null ? notification.extras : new Bundle();
        if (isHistoryNoise(sbn, notification, extras)) return new ArrayList<>();

        List<String> lines = null;
        CharSequence[] rawLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
        if (rawLines != null && rawLines.length > 0) {
            lines = new ArrayList<>();
            for (CharSequence line : rawLines) if (line != null) lines.add(line.toString());
        }

        String conversation = toStringOrNull(extras, Notification.EXTRA_CONVERSATION_TITLE);
        List<LauncherCtlNotificationEvent.Message> messages = null;
        try {
            NotificationCompat.MessagingStyle style =
                NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification);
            if (style != null) {
                CharSequence styleTitle = style.getConversationTitle();
                if (styleTitle != null && styleTitle.length() > 0) conversation = styleTitle.toString();
                messages = new ArrayList<>();
                for (NotificationCompat.MessagingStyle.Message message : style.getMessages()) {
                    CharSequence text = message.getText();
                    Person person = message.getPerson();
                    CharSequence name = person == null ? null : person.getName();
                    messages.add(new LauncherCtlNotificationEvent.Message(
                        name == null ? null : name.toString(),
                        text == null ? null : text.toString(), message.getTimestamp()));
                }
            }
        } catch (Exception e) {
            Logger.logWarn(LOG_TAG, "Could not read messaging style: " + e.getMessage());
        }

        boolean carriesLines = (lines != null && !lines.isEmpty())
            || (messages != null && !messages.isEmpty());
        if (isGroupSummary(sbn) && (!carriesLines || groupHasChildren(sbn))) {
            return new ArrayList<>();
        }

        String packageName = sbn.getPackageName();
        return LauncherCtlNotificationEvent.explode(sbn.getKey(), packageName, appLabel(packageName),
            notification.category, notification.getChannelId(), conversation,
            toStringOrNull(extras, Notification.EXTRA_TITLE),
            toStringOrNull(extras, Notification.EXTRA_TEXT),
            toStringOrNull(extras, Notification.EXTRA_BIG_TEXT),
            toStringOrNull(extras, Notification.EXTRA_SUB_TEXT), sbn.getPostTime(), lines, messages);
    }

    private static boolean isHistoryNoise(@NonNull StatusBarNotification sbn,
                                          @NonNull Notification notification, @NonNull Bundle extras) {
        if (sbn.isOngoing() || (notification.flags
            & (Notification.FLAG_ONGOING_EVENT | Notification.FLAG_FOREGROUND_SERVICE)) != 0) {
            return true;
        }
        if (extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0) > 0
            || extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
            || Notification.CATEGORY_PROGRESS.equals(notification.category)) {
            return true;
        }
        String template = extras.getString(Notification.EXTRA_TEMPLATE);
        return Notification.CATEGORY_TRANSPORT.equals(notification.category)
            || extras.containsKey(Notification.EXTRA_MEDIA_SESSION)
            || (template != null && template.endsWith("MediaStyle"));
    }

    /**
     * Whether another, non-summary notification in the shade shares the summary's group. Read
     * from {@link #mChildGroups}, which the callbacks keep level with the shade.
     */
    private boolean groupHasChildren(@NonNull StatusBarNotification summary) {
        String groupKey = summary.getGroupKey();
        if (groupKey == null) return false;
        for (Map.Entry<String, String> child : mChildGroups.entrySet()) {
            if (child.getKey().equals(summary.getKey())) continue;
            if (groupKey.equals(child.getValue())) return true;
        }
        return false;
    }

    private String toStringOrNull(Bundle extras, String key) {
        if (extras == null) return null;
        CharSequence value = extras.getCharSequence(key);
        return value == null ? null : value.toString();
    }

    private Bitmap extractAlbumArt(MediaMetadata metadata) {
        Bitmap art = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (art != null) return art;
        art = metadata.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (art != null) return art;
        return metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
    }

    // ---- What is playing --------------------------------------------

    private static boolean isGroupSummary(@NonNull StatusBarNotification sbn) {
        return (sbn.getNotification().flags & Notification.FLAG_GROUP_SUMMARY) != 0;
    }

    private String appLabel(@NonNull String packageName) {
        String cached = mAppLabels.get(packageName);
        if (cached != null) return cached;
        String label = packageName;
        try {
            PackageManager manager = getPackageManager();
            ApplicationInfo info = manager.getApplicationInfo(packageName, 0);
            CharSequence resolved = manager.getApplicationLabel(info);
            if (resolved != null && resolved.length() > 0) label = resolved.toString();
        } catch (Exception ignored) {
        }
        mAppLabels.put(packageName, label);
        return label;
    }

    private void registerSessionsListener() {
        try {
            MediaSessionManager manager =
                (MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);
            if (manager == null) return;
            manager.addOnActiveSessionsChangedListener(mSessionsListener,
                new ComponentName(this, LauncherCtlNotificationListener.class), mMainHandler);
        } catch (Throwable throwable) {
            Logger.logWarn(LOG_TAG, "Failed to observe media sessions: " + throwable.getMessage());
        }
    }

    private void unregisterSessionsListener() {
        try {
            MediaSessionManager manager =
                (MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);
            if (manager != null) manager.removeOnActiveSessionsChangedListener(mSessionsListener);
        } catch (Throwable ignored) {
        }
    }

    /** Reads the active sessions and watches each of them; see {@link #mWatched}. */
    private void syncTopPaneMedia() {
        try {
            MediaSessionManager manager =
                (MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);
            if (manager == null) return;
            watchSessions(manager.getActiveSessions(
                new ComponentName(this, LauncherCtlNotificationListener.class)));
        } catch (SecurityException e) {
            Logger.logWarn(LOG_TAG, "Media sessions unavailable without notification listener access");
        } catch (Throwable throwable) {
            Logger.logErrorExtended(LOG_TAG, "Failed to sync media sessions: " + throwable.getMessage());
        }
    }

    /**
     * Brings {@link #mWatched} level with {@code controllers}, in their order. A session already
     * watched keeps its controller and callback (the fresh controller is dropped) and has its
     * state read again, as a backstop for a callback that never came.
     */
    private void watchSessions(@Nullable List<MediaController> controllers) {
        LinkedHashMap<MediaSession.Token, WatchedSession> next = new LinkedHashMap<>();
        if (controllers != null) {
            for (MediaController controller : controllers) {
                MediaSession.Token token = controller == null ? null : controller.getSessionToken();
                if (token == null || next.containsKey(token)) continue;
                WatchedSession held = mWatched.remove(token);
                if (held != null) {
                    refreshState(held);
                    next.put(token, held);
                    continue;
                }
                WatchedSession watched = new WatchedSession(controller);
                try {
                    controller.registerCallback(watched, mMainHandler);
                } catch (Throwable throwable) {
                    Logger.logWarn(LOG_TAG, "Failed to watch a media session: " + throwable.getMessage());
                }
                next.put(token, watched);
            }
        }
        for (WatchedSession gone : mWatched.values()) release(gone);
        mWatched.clear();
        mWatched.putAll(next);
        followTopPaneSession();
    }

    private void unwatch(@NonNull WatchedSession session) {
        mWatched.values().remove(session);
        release(session);
    }

    private void unwatchAllSessions() {
        for (WatchedSession session : mWatched.values()) release(session);
        mWatched.clear();
        release(mFollowed);
    }

    /** Stops listening to {@code session}; the row lets go of it if it was following it. */
    private void release(@Nullable WatchedSession session) {
        if (session == null) return;
        try {
            session.controller.unregisterCallback(session);
        } catch (Throwable ignored) {
        }
        if (session == mFollowed) {
            mFollowed = null;
            mTopPaneController = null;
            mTopPaneState = null;
            mTopPaneMetadata = null;
        }
    }

    private void refreshState(@NonNull WatchedSession session) {
        PlaybackState playback = readPlaybackState(session.controller);
        session.state = stateOf(playback);
        if (session == mFollowed) mTopPaneState = playback;
    }

    /**
     * Asks {@link MediaSessionPick} which watched session the row follows, switches to it if that
     * changed, and publishes. Reads only the cached states, so it is cheap enough to run on every
     * state change of any session and on every notification.
     */
    private void followTopPaneSession() {
        List<WatchedSession> sessions = new ArrayList<>(mWatched.values());
        int[] states = new int[sessions.size()];
        int current = MediaSessionPick.NONE;
        for (int i = 0; i < states.length; i++) {
            WatchedSession session = sessions.get(i);
            states[i] = session.state;
            if (session == mFollowed) current = i;
        }
        int pick = MediaSessionPick.choose(states, current);
        WatchedSession next = pick == MediaSessionPick.NONE ? null : sessions.get(pick);
        if (next != mFollowed) {
            mFollowed = next;
            mTopPaneController = next == null ? null : next.controller;
            mTopPaneState = null;
            mTopPaneMetadata = null;
            if (next != null) {
                try {
                    mTopPaneState = next.controller.getPlaybackState();
                    mTopPaneMetadata = next.controller.getMetadata();
                    next.state = stateOf(mTopPaneState);
                } catch (Throwable throwable) {
                    Logger.logWarn(LOG_TAG, "Failed to read media session: " + throwable.getMessage());
                }
            }
        }
        publishTopPaneMedia();
    }

    /**
     * After a notification event: a post or removal from an app with a watched session (its own
     * media notification moving) re-reads that session's state, as a backstop for a callback that
     * has not arrived yet. A media notification naming a session that is not watched means a
     * sessions change was missed, so the sessions are read again. Any other notification only
     * republishes, which {@link TopPaneFeed#setMedia} drops as unchanged.
     */
    private void refreshTopPaneMediaFor(@Nullable StatusBarNotification sbn) {
        String packageName = sbn == null ? null : sbn.getPackageName();
        if (packageName != null) {
            for (WatchedSession session : mWatched.values()) {
                if (packageName.equals(session.controller.getPackageName())) refreshState(session);
            }
            MediaSession.Token token = mediaSessionOf(sbn);
            if (token != null && !mWatched.containsKey(token)) {
                syncTopPaneMedia();
                return;
            }
        }
        followTopPaneSession();
    }

    @Nullable
    private static MediaSession.Token mediaSessionOf(@NonNull StatusBarNotification sbn) {
        try {
            Notification notification = sbn.getNotification();
            Bundle extras = notification == null ? null : notification.extras;
            if (extras == null) return null;
            Object token = extras.getParcelable(Notification.EXTRA_MEDIA_SESSION);
            return token instanceof MediaSession.Token ? (MediaSession.Token) token : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static PlaybackState readPlaybackState(@NonNull MediaController controller) {
        try {
            return controller.getPlaybackState();
        } catch (Throwable throwable) {
            Logger.logWarn(LOG_TAG, "Failed to read playback state: " + throwable.getMessage());
            return null;
        }
    }

    /** A session that reports no state counts as having none. */
    private static int stateOf(@Nullable PlaybackState playback) {
        return playback == null ? PlaybackState.STATE_NONE : playback.getState();
    }

    private void publishTopPaneMedia() {
        if (!isLive()) return;
        MediaController controller = mTopPaneController;
        if (controller == null) {
            TopPaneFeed.setMedia(null);
            return;
        }
        PlaybackState state = mTopPaneState;
        int value = stateOf(state);
        if (!MediaSessionPick.showsRow(value)) {
            TopPaneFeed.setMedia(null);
            return;
        }
        MediaMetadata metadata = mTopPaneMetadata;
        String title = metadata == null ? null : text(metadata, MediaMetadata.METADATA_KEY_TITLE);
        String artist = metadata == null ? null : text(metadata, MediaMetadata.METADATA_KEY_ARTIST);
        long duration = metadata == null ? 0L : metadata.getLong(MediaMetadata.METADATA_KEY_DURATION);
        Bitmap art = metadata == null ? null : extractAlbumArt(metadata);
        String mediaId = metadata == null ? null : metadata.getString(MediaMetadata.METADATA_KEY_MEDIA_ID);
        MediaSession.Token token = controller.getSessionToken();
        TopPaneFeed.setMedia(new TopPaneMediaState(controller.getPackageName(), title, artist,
            appLabel(controller.getPackageName()), art,
            state == null ? 0L : state.getPosition(), duration,
            MediaSessionPick.playsOn(value),
            state == null ? 0L : state.getLastPositionUpdateTime(),
            token == null ? 0 : token.hashCode(), mediaId, canSeek(state),
            value == PlaybackState.STATE_PLAYING && state != null ? state.getPlaybackSpeed() : 0f,
            state != null && state.getPosition() != PlaybackState.PLAYBACK_POSITION_UNKNOWN,
            value != PlaybackState.STATE_PLAYING && MediaSessionPick.playsOn(value)));
    }

    @Nullable
    private String text(@NonNull MediaMetadata metadata, @NonNull String key) {
        CharSequence value = metadata.getText(key);
        return value == null ? null : value.toString();
    }

    @Override
    public boolean skipPrevious() {
        MediaController controller = mTopPaneController;
        if (controller == null) return false;
        controller.getTransportControls().skipToPrevious();
        return true;
    }

    @Override
    public boolean togglePlayPause(boolean play) {
        MediaController controller = mTopPaneController;
        if (controller == null) return false;
        if (play) controller.getTransportControls().play();
        else controller.getTransportControls().pause();
        return true;
    }

    @Override
    public boolean skipNext() {
        MediaController controller = mTopPaneController;
        if (controller == null) return false;
        controller.getTransportControls().skipToNext();
        return true;
    }

    /**
     * The custom action the launcher's own Linux media session takes in place of a plain seek: its
     * extras carry the media id the seek was validated against and the position, so the session
     * can drop a seek that a queued track change has overtaken.
     */
    public static final String ACTION_SEEK_CHECKED = "com.termux.launcherctl.SEEK_CHECKED";
    public static final String EXTRA_MEDIA_ID = "media_id";
    public static final String EXTRA_POSITION_MS = "position_ms";

    /** Whether a session in {@code state} takes a seek. */
    private static boolean canSeek(@Nullable PlaybackState state) {
        return state != null && (state.getActions() & PlaybackState.ACTION_SEEK_TO) != 0;
    }

    @Override
    public boolean seekTo(@NonNull TopPaneMediaState on, long positionMs) {
        MediaController controller = mTopPaneController;
        if (controller == null) return false;
        // The request was drawn for one session and track: read what the session holds now, and
        // send nothing if it has moved on since.
        MediaMetadata metadata;
        MediaSession.Token token;
        try {
            metadata = controller.getMetadata();
            token = controller.getSessionToken();
        } catch (Throwable throwable) {
            return false;
        }
        if (!TopPaneMediaState.stillOn(on, controller.getPackageName(), token == null ? 0 : token.hashCode(),
            metadata == null ? null : text(metadata, MediaMetadata.METADATA_KEY_TITLE),
            metadata == null ? null : text(metadata, MediaMetadata.METADATA_KEY_ARTIST),
            metadata == null ? 0L : metadata.getLong(MediaMetadata.METADATA_KEY_DURATION),
            metadata == null ? null : metadata.getString(MediaMetadata.METADATA_KEY_MEDIA_ID))) {
            return false;
        }
        // A session that does not take a seek is not sent one, and the bar is told nothing moved.
        PlaybackState playback = readPlaybackState(controller);
        // Stopped, errored or stateless sessions take no seek, whatever actions they last listed.
        if (!MediaSessionPick.showsRow(stateOf(playback)) || !canSeek(playback)) return false;
        try {
            String validated = metadata == null
                ? null : metadata.getString(MediaMetadata.METADATA_KEY_MEDIA_ID);
            if (validated != null && getPackageName().equals(controller.getPackageName())) {
                // The Linux session: it checks the track again when the seek is delivered.
                Bundle extras = new Bundle();
                extras.putString(EXTRA_MEDIA_ID, validated);
                extras.putLong(EXTRA_POSITION_MS, positionMs);
                controller.getTransportControls().sendCustomAction(ACTION_SEEK_CHECKED, extras);
            } else {
                controller.getTransportControls().seekTo(positionMs);
            }
        } catch (Throwable throwable) {
            Logger.logWarn(LOG_TAG, "Failed to seek a media session: " + throwable.getMessage());
            return false;
        }
        return true;
    }

    @Override
    public void resyncMedia() {
        if (!isLive()) return;
        long now = SystemClock.elapsedRealtime();
        if (now - mLastMediaResyncMs < MEDIA_RESYNC_MIN_INTERVAL_MS) return;
        mLastMediaResyncMs = now;
        syncTopPaneMedia();
    }

    @Nullable
    private StatusBarNotification activeNotification(@NonNull String key) {
        try {
            StatusBarNotification[] active = getActiveNotifications(new String[] {key});
            if (active != null && active.length > 0) return active[0];
        } catch (Throwable throwable) {
            Logger.logWarn(LOG_TAG, "Failed to read notification " + key + ": "
                + throwable.getMessage());
        }
        return null;
    }
}
