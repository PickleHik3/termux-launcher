package com.termux.app.theme;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotSame;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.view.ContextThemeWrapper;

import com.google.android.material.color.MaterialColors;
import com.termux.R;
import com.termux.shared.theme.NightMode;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** The colours of a picture only the launcher shows, on a context with no activity. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class)
public class AppOnlyWallpaperColorsTest {

    private static final int GREEN = 0xFF2E7D32;

    /** A launcher in Dark on a phone in day: the card's own night colours beside the picture's (#564). */
    @Test
    public void theColoursKeepTheDayOrNightTheyAreLaidOver() {
        for (String phone : new String[] {"notnight", "night"}) for (boolean night : new boolean[] {true, false}) {
            RuntimeEnvironment.setQualifiers(phone);
            ContextThemeWrapper themed = new ContextThemeWrapper(RuntimeEnvironment.getApplication(),
                R.style.Theme_TermuxActivity_DayNight_NoActionBar);
            themed.applyOverrideConfiguration(NightMode.only(night));

            Context worn = AppOnlyWallpaperColors.wrap(themed, GREEN);

            String where = (night ? "night" : "day") + " on a phone in " + phone;
            assertNotSame(where, themed, worn);
            assertEquals(where, night, NightMode.isNight(worn));
            assertEquals(where, themed.getColor(R.color.termux_chip_done), worn.getColor(R.color.termux_chip_done));
            assertNotEquals(where + ": the picture's accent", primary(themed), primary(worn));
        }
    }

    private static int primary(Context context) {
        return MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, 0);
    }
}
