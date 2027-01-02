package com.termux.app.theme;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.os.Build;

import androidx.appcompat.app.AppCompatActivity;

import com.termux.app.TermuxActivity;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.chrome.wallpaper.SceneImportActivity;
import com.termux.app.launcher.pin.HomePinRequestActivity;
import com.termux.app.terminal.SeparateTerminalActivity;
import com.termux.shared.activities.ReportActivity;
import com.termux.shared.theme.NightMode;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.List;

/**
 * Motion pass of 01-02: with a theme of its own the launcher built its screen in the phone's day or night, saw the other
 * one asked for in onCreate, and built it again: two starts for one, and a black screen between them on a theme change.
 * Each screen has the app's night mode before its onCreate.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class)
public final class AppNightModeFromTheStartTest {

    private static final List<Class<? extends AppCompatActivity>> SCREENS = Arrays.asList(TermuxActivity.class,
        SettingsActivity.class, SeparateTerminalActivity.class, SceneImportActivity.class, HomePinRequestActivity.class,
        ReportActivity.class);

    @After public void theModeGoesBack() {
        NightMode.setAppNightMode(null);
    }

    /** AppCompat wears it from there on a phone; under Robolectric it leaves the configuration alone. */
    @Test public void aScreenKnowsTheAppsNightModeBeforeItIsBuilt() {
        for (NightMode mode : NightMode.values()) {
            NightMode.setAppNightMode(mode.getName());
            for (Class<? extends AppCompatActivity> screen : SCREENS) {
                assertEquals(screen.getSimpleName() + ", " + mode, mode.getMode(),
                    Robolectric.buildActivity(screen).get().getDelegate().getLocalNightMode());
            }
        }
    }
}
