package com.termux.app;

import android.app.Activity;
import android.content.pm.PackageManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.util.function.Consumer;

/**
 * One permission Android is asked for from a control that has just said what it is for. Refused for
 * good, Android shows nothing for another request, so the app's own page in its settings opens instead.
 */
final class PermissionAsk {

    @NonNull private final Activity mActivity;
    @NonNull private final String mPermission;
    private final int mRequestCode;
    @NonNull private final Runnable mAppPage;
    private boolean mAsked;
    @Nullable private Consumer<Boolean> mAnswered;

    PermissionAsk(@NonNull Activity activity, @NonNull String permission, int requestCode, @NonNull Runnable appPage) {
        mActivity = activity;
        mPermission = permission;
        mRequestCode = requestCode;
        mAppPage = appPage;
    }

    boolean isAllowed() {
        return ContextCompat.checkSelfPermission(mActivity, mPermission) == PackageManager.PERMISSION_GRANTED;
    }

    /** Tells {@code answered} whether it is allowed: at once, or when the user has answered Android's question. */
    void ask(@NonNull Consumer<Boolean> answered) {
        if (isAllowed()) {
            answered.accept(true);
        } else if (mAsked && !ActivityCompat.shouldShowRequestPermissionRationale(mActivity, mPermission)) {
            answered.accept(false);
            mAppPage.run();
        } else {
            mAsked = true;
            mAnswered = answered;
            ActivityCompat.requestPermissions(mActivity, new String[] {mPermission}, mRequestCode);
        }
    }

    /** The user answered a question of Android's; false when it was not this one's. */
    boolean onResult(int requestCode) {
        if (requestCode != mRequestCode) return false;
        Consumer<Boolean> answered = mAnswered;
        mAnswered = null;
        boolean allowed = isAllowed();
        if (allowed) mAsked = false;
        if (answered != null) answered.accept(allowed);
        return true;
    }

    /** Whether it was allowed on the app's own page since it was refused, which tells nobody; true once. */
    boolean takeAllowedElsewhere() {
        if (!mAsked || !isAllowed()) return false;
        mAsked = false;
        return true;
    }
}
