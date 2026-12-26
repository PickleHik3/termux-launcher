package com.termux.app.overview;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.os.Build;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.concurrent.TimeUnit;

/** The chrome under Overview comes back to the alpha it stood at, however the hiding overlapped. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class LayersUnderOverviewTest {

    private static final float CHROME_REST = 0.8f;

    private View mChrome;
    private final java.util.List<Boolean> mAway = new java.util.ArrayList<>();
    private final LayersUnderOverview mUnder = new LayersUnderOverview(mAway::add);

    @Before public void setUp() {
        mChrome = new View(ApplicationProvider.getApplicationContext());
        mChrome.setAlpha(CHROME_REST);
    }

    @Test public void aSecondHideKeepsTheFirstRestAlpha() {
        mUnder.hide(mChrome);
        mUnder.hide(mChrome);
        assertEquals(0f, mChrome.getAlpha(), 0f);
        mUnder.restore();
        mUnder.restore();
        assertEquals(CHROME_REST, mChrome.getAlpha(), 0f);
    }

    /** Opened again while the last one is still fading the bar back in: it ends where it stood at rest. */
    @Test public void aBarStillFadingBackIsNotTakenForItsRest() {
        mUnder.fadeAway(mChrome, 100L);
        settle();
        assertEquals("gone with the sheet in", 0f, mChrome.getAlpha(), 0f);
        mUnder.fadeBack(100L);
        mChrome.setAlpha(0.3f);
        mUnder.fadeAway(mChrome, 100L);
        settle();
        assertEquals(0f, mChrome.getAlpha(), 0f);
        mUnder.fadeBack(100L);
        settle();
        assertEquals(CHROME_REST, mChrome.getAlpha(), 0f);
    }

    /** What stands on the chrome by its colour (Android's status icons) is told at each start, not when a fade ends. */
    @Test public void theChromeIsAwayFromTheOpeningToTheClosing() {
        mUnder.fadeAway(mChrome, 100L);
        assertEquals(java.util.Collections.singletonList(true), mAway);
        mAway.clear();
        mUnder.fadeBack(100L);
        assertEquals(java.util.Collections.singletonList(false), mAway);
    }

    private static void settle() {
        ShadowLooper.idleMainLooper(200, TimeUnit.MILLISECONDS);
    }
}
