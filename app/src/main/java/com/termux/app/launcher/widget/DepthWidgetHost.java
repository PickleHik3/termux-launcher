package com.termux.app.launcher.widget;

import android.app.Activity;
import android.content.Intent;
import android.view.ViewGroup;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.wallpaper.BehindLayer;
import com.termux.app.chrome.wallpaper.BehindWidget;
import com.termux.app.window.WindowLayer;
import com.termux.app.window.WindowLayers;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Everything behind a Layered photo's subject that lives with the activity (ADR 0064): the stage
 * the widget is hosted and recorded on ({@link BehindLayer}), the app widgets' own host
 * ({@link BehindAppWidgets}) and where the launcher's own widgets come from. The activity makes one
 * once its window is up, passes its lifecycle and activity results, and hands {@link #stage} to
 * whatever draws what stands behind. Main thread.
 */
public final class DepthWidgetHost {

    @NonNull private final BehindAppWidgets mApps;
    @NonNull private final BehindLayer mStage;

    public DepthWidgetHost(@NonNull Activity activity, @NonNull Supplier<WidgetPaneController> pane) {
        mApps = new BehindAppWidgets(activity);
        ViewGroup ground = WindowLayers.host(activity, WindowLayer.GROUND);
        if (ground == null) throw new IllegalStateException("No window to host the widget behind the subject in");
        mStage = new BehindLayer(ground, new BehindWidgetViews(activity, pane, mApps));
    }

    /** Where the widget behind is hosted and recorded. */
    @NonNull
    public BehindLayer stage() {
        return mStage;
    }

    /** The app widgets' own host: adding one, its settings, its view. */
    @NonNull
    public BehindAppWidgets apps() {
        return mApps;
    }

    /** The launcher came to the front: app widgets update again. */
    @MainThread
    public void start() {
        mApps.start();
    }

    /** The launcher left the front: app widget updates wait. */
    @MainThread
    public void stop() {
        mApps.stop();
    }

    /** The activity is going: the stage leaves the window. */
    @MainThread
    public void release() {
        mApps.stop();
        mStage.release();
    }

    /** True for an activity result of the app widgets' own host; then it is taken here. */
    @MainThread
    public boolean handleActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        return mApps.handleActivityResult(requestCode, resultCode, data);
    }

    /**
     * Deletes every app widget the depth host owns but those {@code standing} name (the stored
     * look's and an open edit's; nulls and the launcher's own widgets are skipped).
     */
    @MainThread
    public void keepOnly(@Nullable BehindWidget... standing) {
        Set<Integer> keep = new HashSet<>();
        if (standing != null) {
            for (BehindWidget widget : standing) {
                if (widget != null && !widget.isBuiltin()) keep.add(widget.appWidgetId);
            }
        }
        mApps.keepOnly(keep);
    }
}
