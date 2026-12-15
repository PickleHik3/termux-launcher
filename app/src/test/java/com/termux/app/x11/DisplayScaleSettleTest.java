package com.termux.app.x11;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.os.Build;
import android.os.Looper;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.editmode.EditSession;
import com.termux.app.fragments.settings.termux.X11DisplayPreferencesFragment;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.concurrent.TimeUnit;

/** Edit mode's scale slider re-lays a running Display once per drag, with the drag's last value. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class DisplayScaleSettleTest {

    @Test
    public void aDragReachesTheDisplayOnceItsLastTickSettles() {
        Application app = ApplicationProvider.getApplicationContext();
        X11DisplayPreferencesFragment.X11DisplayPreferencesDataStore display =
            new X11DisplayPreferencesFragment.X11DisplayPreferencesDataStore(app);
        display.putString(DisplayInputSettings.KEY_RESOLUTION_MODE, "native");
        DisplayInputSettings settings = new DisplayInputSettings(app, () -> null);

        settings.set(EditSession.Keyed.DISPLAY_SCALE, 150);
        settings.set(EditSession.Keyed.DISPLAY_SCALE, 175);
        assertEquals("the slider reads its own value back", 175, settings.get(EditSession.Keyed.DISPLAY_SCALE));
        assertEquals("the Display has taken nothing mid-drag", "native",
            display.getString(DisplayInputSettings.KEY_RESOLUTION_MODE, null));

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(DisplayInputSettings.SCALE_SETTLE_MS, TimeUnit.MILLISECONDS);
        assertEquals("scaled", display.getString(DisplayInputSettings.KEY_RESOLUTION_MODE, null));
        assertEquals(175, display.getInt(DisplayInputSettings.KEY_SCALE, -1));

        settings.set(EditSession.Keyed.DISPLAY_SCALE, 100);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(DisplayInputSettings.SCALE_SETTLE_MS, TimeUnit.MILLISECONDS);
        assertEquals("100 is the screen's own pixels", "native",
            display.getString(DisplayInputSettings.KEY_RESOLUTION_MODE, null));
        assertEquals(100, settings.get(EditSession.Keyed.DISPLAY_SCALE));
    }
}
