package com.termux.app;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** Whether one of the app's screens can be seen: the launcher, Settings, a dialog's host. Main thread. */
final class AppInSight {

    private static int sStarted;
    @Nullable private static Runnable sListener;

    private AppInSight() {}

    static boolean now() {
        return sStarted > 0;
    }

    /** Told whenever the app comes into sight or goes; one listener, the terminal's service. */
    static void listen(@Nullable Runnable listener) {
        sListener = listener;
    }

    static void unlisten(@NonNull Runnable listener) {
        if (sListener == listener) sListener = null;
    }

    /** Called once, from the application object. */
    static void install(@NonNull Application application) {
        sStarted = 0;
        application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityStarted(@NonNull Activity activity) {
                if (sStarted++ == 0) tell();
            }

            @Override public void onActivityStopped(@NonNull Activity activity) {
                if (sStarted > 0 && --sStarted == 0) tell();
            }

            @Override public void onActivityCreated(@NonNull Activity a, @Nullable Bundle b) {}
            @Override public void onActivityResumed(@NonNull Activity a) {}
            @Override public void onActivityPaused(@NonNull Activity a) {}
            @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle b) {}
            @Override public void onActivityDestroyed(@NonNull Activity a) {}
        });
    }

    private static void tell() {
        if (sListener != null) sListener.run();
    }
}
