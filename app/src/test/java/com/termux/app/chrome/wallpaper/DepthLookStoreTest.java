package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import androidx.test.core.app.ApplicationProvider;

import com.termux.ai.LayeredStore;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Depth effects' look moved from each Layered photo to the launcher: an upgrade keeps the look the
 * user had on the wallpaper, and once stored the launcher's look is the one every photo wears.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class DepthLookStoreTest {

    private Context mApp;
    private SharedPreferences mPrefs;
    private File mRoot;

    @Before
    public void setUp() {
        mApp = ApplicationProvider.getApplicationContext();
        mPrefs = mApp.getSharedPreferences("depth-look-test", Context.MODE_PRIVATE);
        mPrefs.edit().clear().commit();
        mRoot = LayeredStore.root(mApp);
    }

    /** A made Layered photo whose choices file is {@code json}, written {@code at}. */
    private void made(String id, String json, long at) throws IOException {
        File dir = LayeredStore.dirIn(mRoot, id);
        assertTrue(dir.isDirectory() || dir.mkdirs());
        Files.write(new File(dir, LayeredStore.CHOICES_FILE).toPath(), json.getBytes(StandardCharsets.UTF_8));
        assertTrue(new File(dir, LayeredStore.CHOICES_FILE).setLastModified(at));
    }

    private static String oldChoices(long createdAt, String look) {
        return "{\"version\":1,\"front\":\"subject\",\"model\":\"ormbg\",\"made\":true,\"createdAt\":" + createdAt
            + ",\"hard\":true" + look + "}";
    }

    @Test
    public void anUpgradeKeepsTheLookOfThePhotoOnTheWallpaper() throws IOException {
        made("lact", oldChoices(1L, ",\"tilt\":true,\"parallax\":0.7,\"lock\":false,"
            + "\"clock\":{\"on\":true,\"face\":\"slab\",\"size\":0.5,\"height\":0.6,\"date\":true}"), 1_000L);
        made("lnew", oldChoices(9L, ",\"clock\":{\"on\":true,\"face\":\"lcd\"}"), 9_000L);
        mPrefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "lact").commit();

        DepthLook look = DepthLookStore.seeded(mRoot, mPrefs);

        // The photo's clock moves to the Clock widget, as wide and where it stood, with its date line.
        assertEquals("clock", look.behind.builtinKind);
        assertEquals("slab", look.behind.settings.get("face"));
        assertEquals("on", look.behind.settings.get("show_date"));
        assertEquals(0.65f, look.behind.width, 1e-6f);
        assertEquals(0.6f, look.behind.height, 1e-6f);
        assertTrue(look.tilt);
        assertEquals(0.7f, look.strength, 1e-6f);
        assertFalse(look.lock);
        assertEquals("stored, so every later read sees it", look, DepthLookStore.read(mPrefs));
    }

    @Test
    public void withNoneOnTheWallpaperTheNewestMadePhotoSeedsAndAnOldFilesGapsReadAsThatSchemaDid() throws IOException {
        made("lold", oldChoices(1L, ",\"clock\":{\"on\":true,\"face\":\"slab\"}"), 1_000L);
        // Written before the clock, the strength and the lock existed.
        made("lnew", oldChoices(9L, ""), 9_000L);

        DepthLook look = DepthLookStore.seeded(mRoot, mPrefs);

        assertNull("no clock then: nothing behind", look.behind);
        assertTrue("no lock key then: on", look.lock);
        assertEquals(DepthLook.DEFAULT_STRENGTH, look.strength, 1e-6f);
    }

    @Test
    public void aLookStoredWithTheWallpaperClockStandsTheClockWidgetInItsPlace() {
        mPrefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_DEPTH_LOOK, "{\"tilt\":true,\"strength\":0.5,"
            + "\"lock\":false,\"clock\":{\"on\":true,\"face\":\"lcd\",\"size\":1,\"across\":0.3,"
            + "\"height\":0.7,\"colour\":-1,\"date\":false}}").commit();

        DepthLook look = DepthLookStore.read(mPrefs);

        assertEquals("clock", look.behind.builtinKind);
        assertEquals("lcd", look.behind.settings.get("face"));
        assertEquals("off", look.behind.settings.get("show_date"));
        assertEquals(0.3f, look.behind.across, 1e-6f);
        assertEquals(0.7f, look.behind.height, 1e-6f);
        assertEquals("as wide as the clock stood", 0.95f, look.behind.width, 1e-6f);
        assertTrue(look.tilt);

        mPrefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_DEPTH_LOOK,
            "{\"tilt\":false,\"clock\":{\"on\":false,\"face\":\"lcd\"}}").commit();
        assertNull("a clock switched off stands nothing", DepthLookStore.read(mPrefs).behind);

        assertTrue(DepthLookStore.write(mPrefs, look.withBehind(null)));
        assertNull("nothing behind stays nothing, never the first Clock", DepthLookStore.read(mPrefs).behind);
    }

    @Test
    public void nothingMadeSeedsTheFirstLookAndAStoredLookIsNeverSeededOver() throws IOException {
        assertEquals(DepthLook.FIRST, DepthLookStore.seeded(mRoot, mPrefs));

        DepthLook mine = DepthLook.FIRST.withBehind(null).withTilt(true);
        assertTrue(DepthLookStore.write(mPrefs, mine));
        made("lact", oldChoices(1L, ",\"clock\":{\"on\":true,\"face\":\"lcd\"}"), 1_000L);
        mPrefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "lact").commit();

        assertEquals(mine, DepthLookStore.seeded(mRoot, mPrefs));
    }
}
