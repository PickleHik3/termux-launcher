package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Build;

import com.termux.app.terminal.MaterialTerminalColorScheme;
import com.termux.shared.termux.settings.preferences.TerminalContrastLevel;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** The terminal Opacity scales the even-out: 0% none, 34% and above full, linear between. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class EvenOutStrengthTest {

    private static final TerminalContrastLevel LEVEL = TerminalContrastLevel.DEFAULT;

    @Test
    public void strengthFollowsOpacity() {
        assertEquals(0, ChromeInk.evenOutStrengthPercent(0));
        assertEquals(50, ChromeInk.evenOutStrengthPercent(17));
        assertEquals(100, ChromeInk.evenOutStrengthPercent(34));
        assertEquals(100, ChromeInk.evenOutStrengthPercent(84));
    }

    @Test
    public void identityChangesOnlyWithinTheScalingRange() {
        EvenOut.Ceiling[] c = MaterialTerminalColorScheme.evenOutCeilings(
            RuntimeEnvironment.getApplication(), LEVEL);
        assertTrue(policy(c, 84).sameAs(policy(c, 60)));
        assertTrue(!policy(c, 20).sameAs(policy(c, 21)));
        assertTrue(!policy(c, 0).sameAs(policy(c, 84)));
    }

    private static ChromeInk.EvenOutPolicy policy(EvenOut.Ceiling[] c, int opacity) {
        return new ChromeInk.EvenOutPolicy(LEVEL, c[0], c[1], ChromeInk.Polarity.PALE_INK,
            ChromeInk.evenOutStrengthPercent(opacity));
    }
}
