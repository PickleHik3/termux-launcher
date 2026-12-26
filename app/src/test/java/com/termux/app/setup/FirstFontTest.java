package com.termux.app.setup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import com.termux.app.fonts.FontCatalog;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.io.InputStream;
import java.util.List;

/** The first launch's terminal font: what is offered can be seen, and one that fails is said so. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class FirstFontTest {

    /** A download the phone cut off leaves nobody to report it: the font still in use tells. */
    @Test
    public void aFontThatNeverCameIsReportedUntilAnotherIsInUse() {
        assertEquals(FirstFont.State.INSTALLING, FirstFont.state(true, "", ""));
        assertEquals(FirstFont.State.FAILED, FirstFont.state(false, "", ""));
        assertEquals(FirstFont.State.FAILED, FirstFont.state(false, "hack", "hack"));
        assertEquals(FirstFont.State.NONE, FirstFont.state(false, "jetbrains-mono", ""));
        assertEquals(FirstFont.State.NONE, FirstFont.state(false, "fira-code", "hack"));
    }

    /** Once it has arrived, going back to the font from before is a choice and no failure. */
    @Test
    public void aFontThatCameIsNotReportedAfterGoingBack() {
        Context context = RuntimeEnvironment.getApplication();
        android.content.SharedPreferences prefs = com.termux.shared.termux.settings.preferences
            .TermuxAppSharedPreferences.build(context).getSharedPreferences();
        prefs.edit().putString("first_run_font_asked", "jetbrains-mono")
            .putString("first_run_font_before", "").commit();
        com.termux.app.fonts.FontSettings fonts = new com.termux.app.fonts.FontSettings(context);
        assertEquals(FirstFont.State.FAILED, FirstFont.state(context));

        FontCatalog.Family family = FontCatalog.load(context).family("jetbrains-mono");
        fonts.setActive(family, fonts.getOptions(family));
        assertEquals(FirstFont.State.NONE, FirstFont.state(context));
        fonts.clearActive();

        assertEquals(FirstFont.State.NONE, FirstFont.state(context));
    }

    @Test
    public void everyFamilyOfferedShipsItsSample() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        List<FontCatalog.Family> offered = FirstFont.offered(context);
        assertEquals("maple-mono", offered.get(0).id);
        assertEquals(3, offered.size());
        for (FontCatalog.Family family : offered)
            try (InputStream sample = context.getAssets().open("fonts/sample/" + family.id + ".ttf")) {
                assertTrue(sample.read() >= 0);
            }
    }
}
