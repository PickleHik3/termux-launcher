package com.termux.app.setup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.page.UseAs;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** Who the card for the Trmx edition is shown to, where, and where its guide is. */
@RunWith(RobolectricTestRunner.class)
public class TrmxEditionCardTest {

    private final Context mContext = ApplicationProvider.getApplicationContext();

    @Test public void onlyTheTwoEditionsThatEndGetItAndOnce() {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(mContext, false);
        assertTrue(TrmxEditionCard.isDue("com.termux.launcher.nix", prefs));
        assertTrue(TrmxEditionCard.isDue("io.vaj.tl", prefs));
        assertFalse(TrmxEditionCard.isDue("com.termux", prefs));
        assertFalse("the edition it introduces", TrmxEditionCard.isDue("io.trmx.tl", prefs));
        prefs.getSharedPreferences().edit().putInt(TrmxEditionCard.KEY_SETTLED, 1).commit();
        assertFalse(TrmxEditionCard.isDue("com.termux.launcher.nix", prefs));
    }

    @Test public void onAHomePageItWaitsForTheCardsBeforeIt() {
        assertFalse("a Home screen on a terminal", TrmxEditionCard.mayStandOver(UseAs.HOME, false, false));
        assertFalse(TrmxEditionCard.mayStandOver(UseAs.HOME, true, true));
        assertTrue(TrmxEditionCard.mayStandOver(UseAs.HOME, true, false));
        assertFalse(TrmxEditionCard.mayStandOver(UseAs.TERMINAL_HOME, true, true));
    }

    /** They may never go to a Home page, so neither it nor a card that waits for one holds it back. */
    @Test public void someoneWhoOpensTheAppOnTheTerminalSeesItThere() {
        assertTrue(TrmxEditionCard.mayStandOver(UseAs.TERMINAL_HOME, false, true));
        assertTrue(TrmxEditionCard.mayStandOver(UseAs.TERMINAL, false, true));
    }

    /** The guide is read at the release's own tag: a branch moves on, an app that gets no more updates does not. */
    @Test public void theGuideIsTheOneOfThisRelease() {
        assertEquals("https://github.com/PickleHik3/termux-launcher/blob/nix-v2.0.0-pre.15/docs/en/Moving_To_Trmx.md",
            TrmxEditionCard.guideUrl("2.0.0-pre.15", "com.termux.launcher.nix"));
        assertEquals("https://github.com/PickleHik3/termux-launcher/blob/vaj-v2.0.0/docs/en/Moving_To_Trmx.md",
            TrmxEditionCard.guideUrl("2.0.0+dev.1a2b3c4", "io.vaj.tl"));
    }
}
