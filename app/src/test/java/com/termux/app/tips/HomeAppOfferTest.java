package com.termux.app.tips;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Intent;
import android.os.Build;

import com.termux.app.wall.UseAs;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** When Home offers to become the phone's home app. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class HomeAppOfferTest {

    private final HomeAppOffer mOffer = new HomeAppOffer();

    @Test
    public void itComesWithAReturnThroughTheOldLaunchersIcon() {
        mOffer.onStarted(started(Intent.CATEGORY_LAUNCHER), false);
        assertFalse("setup asks for itself", mOffer.due(false, UseAs.HOME));
        mOffer.onStarted(started(Intent.CATEGORY_HOME), true);
        assertFalse("the Home button came here", mOffer.due(false, UseAs.HOME));

        mOffer.onStarted(started(Intent.CATEGORY_LAUNCHER), true);
        assertTrue(mOffer.due(false, UseAs.HOME));
        assertTrue(mOffer.due(false, UseAs.TERMINAL_HOME));
    }

    @Test
    public void itIsNotForTheHomeAppNorForALayoutWithoutHome() {
        mOffer.onStarted(started(Intent.CATEGORY_LAUNCHER), true);
        assertFalse(mOffer.due(true, UseAs.HOME));
        assertFalse(mOffer.due(false, UseAs.TERMINAL));
    }

    private static Intent started(String category) {
        return new Intent(Intent.ACTION_MAIN).addCategory(category);
    }
}
