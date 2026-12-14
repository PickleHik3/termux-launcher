package com.termux.app.install;

import android.content.Context;
import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.termux.R;

/**
 * The words the install screen and its notification share, and the door to the screen: the app
 * sets it at start (the screen lives with the Settings pages, which this package sits below).
 */
public final class InstallScreen {

    /** Builds an intent that opens the install screen. */
    public interface Door {
        @NonNull
        Intent intent(@NonNull Context context);
    }

    @Nullable private static volatile Door door;

    private InstallScreen() {}

    /** Set once by the app at start. */
    public static void setDoor(@NonNull Door value) {
        door = value;
    }

    /** An intent that opens the install screen, or null before the app set the door. */
    @Nullable
    public static Intent intent(@NonNull Context context) {
        Door d = door;
        return d == null ? null : d.intent(context);
    }

    /** What {@code job} is called: "Linux apps", a desktop's name. */
    @NonNull
    public static String title(@NonNull Context context, @Nullable InstallJob job) {
        if (job == null) return context.getString(R.string.install_screen_title);
        return context.getString(job.kind.title, job.label);
    }

    /** The step in words: "Setting up mesa". */
    @NonNull
    public static String step(@NonNull Context context, @NonNull InstallLog.Step step, @Nullable String subject) {
        if (subject == null || subject.isEmpty()) {
            return context.getString(step == InstallLog.Step.DOWNLOADING
                ? R.string.install_step_downloading_plain : R.string.install_step_preparing);
        }
        @StringRes int res;
        switch (step) {
            case DOWNLOADING: res = R.string.install_step_downloading; break;
            case UNPACKING: res = R.string.install_step_unpacking; break;
            case SETTING_UP: res = R.string.install_step_setting_up; break;
            case INSTALLING: res = R.string.install_step_installing; break;
            case REMOVING: res = R.string.install_step_removing; break;
            case STEP: return subject;
            default: return context.getString(R.string.install_step_preparing);
        }
        return context.getString(res, subject);
    }

    /** Whether the install notification can show; see {@link InstallNotice#canShow}. */
    public static boolean notificationShows(@NonNull Context context) {
        return InstallNotice.canShow(context);
    }

    /** The system page that turns the install notification on. */
    @NonNull
    public static android.content.Intent notificationSettings(@NonNull Context context) {
        return InstallNotice.settingsIntent(context);
    }
}
