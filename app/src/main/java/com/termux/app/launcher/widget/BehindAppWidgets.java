package com.termux.app.launcher.widget;

import android.app.Activity;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.os.UserHandle;
import android.os.UserManager;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.logger.Logger;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * The app widgets that stand behind a Layered photo's subject (ADR 0064 §4), on a widget host of
 * their own: Home's host recovers onto a page every widget it owns that Home does not show. This
 * host keeps only the widgets {@link #keepOnly} is told of (the stored look's and an open edit's)
 * and deletes any other it owns, which is also how an add that was never saved is cleaned up.
 *
 * <p>Adding one is bind (with the system's consent screen when needed), then the provider's own
 * settings screen when it asks for one; the activity hands both results to
 * {@link #handleActivityResult}. One add at a time. Main thread.</p>
 */
public final class BehindAppWidgets {
    private static final String LOG_TAG = "BehindAppWidgets";

    /** The host's id: Home's is {@link LauncherAppWidgetHost#APPWIDGET_HOST_ID}. */
    public static final int HOST_ID = 0x544D;
    public static final int REQUEST_BIND = 4717;
    public static final int REQUEST_CONFIGURE = 4718;
    public static final int REQUEST_RECONFIGURE = 4719;

    /** How an add ended. */
    public interface Added {
        /** Bound (and set up, when the provider asked): stand it behind the subject. */
        void added(int appWidgetId, @NonNull ComponentName provider, long profileSerial,
                   @NonNull AppWidgetProviderInfo info);

        /** Declined, cancelled or failed: nothing stands, and the id is gone. */
        void notAdded();
    }

    @NonNull private final Activity mActivity;
    @NonNull private final AppWidgetManager mManager;
    @NonNull private final Host mHost;
    @NonNull private final Map<Integer, AppWidgetHostView> mViews = new HashMap<>();
    /** The sizes each view was last told, px, so a repeat says nothing to the provider. */
    @NonNull private final Map<Integer, Long> mSizes = new HashMap<>();
    private int mPendingId;
    @Nullable private AppWidgetProviderInfo mPendingInfo;
    @Nullable private Added mPendingDone;
    private boolean mListening;

    public BehindAppWidgets(@NonNull Activity activity) {
        mActivity = activity;
        mManager = AppWidgetManager.getInstance(activity);
        mHost = new Host(activity);
    }

    /** The launcher came to the front: widgets update again. */
    @MainThread
    public void start() {
        if (mListening) return;
        try {
            mHost.startListening();
            mListening = true;
        } catch (RuntimeException failed) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Listening failed", failed);
        }
    }

    /** The launcher left the front: updates wait. */
    @MainThread
    public void stop() {
        if (!mListening) return;
        mListening = false;
        try {
            mHost.stopListening();
        } catch (RuntimeException ignored) {
            // Nothing to stop.
        }
    }

    /**
     * Starts adding {@code info}'s widget; {@code done} hears how it ended, possibly before this
     * returns. False when an add is already under way or the system refused at once.
     */
    @MainThread
    public boolean begin(@NonNull AppWidgetProviderInfo info, @NonNull Added done) {
        if (mPendingDone != null) return false;
        int id;
        try {
            id = mHost.allocateAppWidgetId();
        } catch (RuntimeException failed) {
            return false;
        }
        mPendingId = id;
        mPendingInfo = info;
        mPendingDone = done;
        UserHandle profile = info.getProfile() == null ? Process.myUserHandle() : info.getProfile();
        try {
            if (mManager.bindAppWidgetIdIfAllowed(id, profile, info.provider, new Bundle())) {
                afterBound();
                return true;
            }
            Intent consent = new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, profile);
            mActivity.startActivityForResult(consent, REQUEST_BIND);
            return true;
        } catch (ActivityNotFoundException | SecurityException failed) {
            fail();
            return true;
        } catch (RuntimeException failed) {
            fail();
            return true;
        }
    }

    /** True for this host's request codes; then the result is taken here. */
    @MainThread
    public boolean handleActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        if (requestCode == REQUEST_RECONFIGURE) {
            mReconfiguring = false;
            return true;
        }
        if (requestCode != REQUEST_BIND && requestCode != REQUEST_CONFIGURE) return false;
        if (mPendingDone == null) return true;
        int returned = data == null ? -1 : data.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1);
        if (resultCode != Activity.RESULT_OK || (returned != -1 && returned != mPendingId)) {
            fail();
            return true;
        }
        if (requestCode == REQUEST_BIND) {
            afterBound();
        } else {
            finish();
        }
        return true;
    }

    private void afterBound() {
        AppWidgetProviderInfo info = infoOf(mPendingId);
        if (info == null) {
            fail();
            return;
        }
        WidgetConfigurePolicy.Decision configure = WidgetConfigurePolicy.decide(info.configure,
            Build.VERSION.SDK_INT >= 28 ? info.widgetFeatures : 0, Build.VERSION.SDK_INT,
            info.configure != null);
        if (configure == WidgetConfigurePolicy.Decision.NONE) {
            finish();
            return;
        }
        try {
            mHost.startAppWidgetConfigureActivityForResult(mActivity, mPendingId, 0, REQUEST_CONFIGURE, null);
        } catch (ActivityNotFoundException | SecurityException failed) {
            fail();
        } catch (RuntimeException failed) {
            fail();
        }
    }

    private void finish() {
        Added done = mPendingDone;
        int id = mPendingId;
        AppWidgetProviderInfo info = infoOf(id);
        clearPending();
        if (done == null) return;
        if (info == null) {
            delete(id);
            done.notAdded();
            return;
        }
        done.added(id, info.provider, serialOf(info.getProfile()), info);
    }

    private void fail() {
        Added done = mPendingDone;
        int id = mPendingId;
        clearPending();
        delete(id);
        if (done != null) done.notAdded();
    }

    private void clearPending() {
        mPendingId = 0;
        mPendingInfo = null;
        mPendingDone = null;
    }

    /** True while the app's settings screen, opened from here, is out. */
    private boolean mReconfiguring;

    /**
     * True while a system or app screen this host opened is out (the bind's consent, the widget's
     * setup or its settings): edit mode waits through the launcher's stop for its answer.
     */
    public boolean awaitingScreen() {
        return mPendingDone != null || mReconfiguring;
    }

    /** Whether {@code appWidgetId}'s provider offers its settings again once placed. */
    public boolean canReconfigure(int appWidgetId) {
        AppWidgetProviderInfo info = infoOf(appWidgetId);
        if (info == null || info.configure == null) return false;
        return WidgetConfigurePolicy.reconfigurable(info.configure,
            Build.VERSION.SDK_INT >= 28 ? info.widgetFeatures : 0, Build.VERSION.SDK_INT, true);
    }

    /** Opens {@code appWidgetId}'s own settings; nothing about the widget's place changes. */
    @MainThread
    public void reconfigure(int appWidgetId) {
        if (!canReconfigure(appWidgetId)) return;
        try {
            mReconfiguring = true;
            mHost.startAppWidgetConfigureActivityForResult(mActivity, appWidgetId, 0, REQUEST_RECONFIGURE, null);
        } catch (RuntimeException failed) {
            mReconfiguring = false;
            Logger.logStackTraceWithMessage(LOG_TAG, "Opening the widget's settings failed", failed);
        }
    }

    /** The provider of {@code appWidgetId} now, or null when it is not bound. */
    @Nullable
    public AppWidgetProviderInfo infoOf(int appWidgetId) {
        if (appWidgetId == 0) return null;
        try {
            return mManager.getAppWidgetInfo(appWidgetId);
        } catch (RuntimeException failed) {
            return null;
        }
    }

    /**
     * {@code appWidgetId}'s view, told it stands {@code widthPx} by {@code heightPx}; null when the
     * widget is no longer bound.
     */
    @MainThread
    @Nullable
    public AppWidgetHostView view(int appWidgetId, int widthPx, int heightPx) {
        AppWidgetHostView view = mViews.get(appWidgetId);
        if (view == null) {
            AppWidgetProviderInfo info = infoOf(appWidgetId);
            if (info == null) return null;
            try {
                view = mHost.createView(mActivity, appWidgetId, info);
            } catch (RuntimeException failed) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Making the widget's view failed", failed);
                return null;
            }
            mViews.put(appWidgetId, view);
        }
        long size = ((long) widthPx << 32) | (heightPx & 0xFFFFFFFFL);
        Long told = mSizes.get(appWidgetId);
        if (told == null || told != size) {
            mSizes.put(appWidgetId, size);
            float density = mActivity.getResources().getDisplayMetrics().density;
            int w = Math.round(widthPx / density);
            int h = Math.round(heightPx / density);
            Bundle options = new Bundle();
            options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, w);
            options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, w);
            options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, h);
            options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, h);
            try {
                mManager.updateAppWidgetOptions(appWidgetId, options);
            } catch (RuntimeException ignored) {
                // The provider keeps the size it had.
            }
        }
        return view;
    }

    /** {@code appWidgetId}'s view is off the stage: it is made again when it comes back. */
    @MainThread
    public void dropView(int appWidgetId) {
        mViews.remove(appWidgetId);
        mSizes.remove(appWidgetId);
    }

    /**
     * Deletes every widget this host owns but {@code keep} (and an add under way): the stored
     * look's widget and an open edit's are all that stand here.
     */
    @MainThread
    public void keepOnly(@NonNull Set<Integer> keep) {
        int[] owned;
        try {
            owned = mHost.getAppWidgetIds();
        } catch (RuntimeException failed) {
            return;
        }
        for (int id : owned) {
            if (keep.contains(id) || id == mPendingId) continue;
            Logger.logInfo(LOG_TAG, "Deleting widget " + id + ": nothing stands it behind the subject");
            delete(id);
        }
    }

    private void delete(int appWidgetId) {
        if (appWidgetId == 0) return;
        dropView(appWidgetId);
        try {
            mHost.deleteAppWidgetId(appWidgetId);
        } catch (RuntimeException ignored) {
            // Already gone.
        }
    }

    private long serialOf(@Nullable UserHandle profile) {
        UserManager users = (UserManager) mActivity.getSystemService(Context.USER_SERVICE);
        UserHandle user = profile == null ? Process.myUserHandle() : profile;
        return users == null ? 0L : users.getSerialNumberForUser(user);
    }

    /** The host: views as Home's are made, inflated off the main thread, failures kept in the view. */
    private static final class Host extends AppWidgetHost {
        Host(@NonNull Context context) {
            super(context, HOST_ID);
        }

        @Override
        protected AppWidgetHostView onCreateView(Context context, int appWidgetId, AppWidgetProviderInfo appWidget) {
            SafeLauncherAppWidgetHostView view = new SafeLauncherAppWidgetHostView(
                LauncherAppWidgetHost.widgetContext(context), null);
            view.setExecutor(LauncherAppWidgetHost.INFLATE_EXECUTOR);
            return view;
        }
    }
}
