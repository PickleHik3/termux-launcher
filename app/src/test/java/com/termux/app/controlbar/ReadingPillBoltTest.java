package com.termux.app.controlbar;

import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Build;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Pong 12-02: a charging battery with a translucent fill crashed the home screen on every draw. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class ReadingPillBoltTest {

    @Test
    public void aTranslucentFillPicksABoltColourInsteadOfThrowing() {
        int ink = 0xFFE0E2EF;
        int bolt = ReadingPill.boltOn(ink, 0xE6E0E2EF);
        assertTrue(bolt == ink || bolt == (ReadingPill.backingColor(ink) | 0xFF000000));
    }

    @Test
    public void aPaleFillTakesTheDarkerOfTheTwo() {
        int ink = 0xFFF5F5F5;
        int backing = ReadingPill.backingColor(ink) | 0xFF000000;
        int bolt = ReadingPill.boltOn(ink, 0xFFFFF59D);
        assertTrue("a pale yellow fill takes the dark backing", bolt == backing);
    }
}
