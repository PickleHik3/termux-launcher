package com.termux.app.tips;

import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.page.UseAs;


/**
 * Whether Home offers to become the phone's home app ({@link Tip#HOME_APP}). Someone who left setup
 * without choosing it finds out at the first press of Home, which opens the launcher they had: the
 * offer comes when they return through that launcher's icon, not before.
 */
public final class HomeAppOffer {

    private boolean mCameBack;

    /** {@code intent} started the launcher or brought it back; {@code setupDone} before it did. */
    public void onStarted(@Nullable Intent intent, boolean setupDone) {
        if (setupDone && intent != null && Intent.ACTION_MAIN.equals(intent.getAction())
            && intent.hasCategory(Intent.CATEGORY_LAUNCHER)) mCameBack = true;
    }

    /** Whether to offer it now; a layout without a Home page is no home app. */
    public boolean due(boolean isHomeApp, @NonNull UseAs useAs) {
        return mCameBack && !isHomeApp && useAs.showsHomePage();
    }
}
