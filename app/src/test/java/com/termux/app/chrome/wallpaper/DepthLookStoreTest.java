package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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

        assertEquals("slab", look.clock.face);
        assertEquals(0.5f, look.clock.size, 1e-6f);
        assertEquals(0.6f, look.clock.height, 1e-6f);
        assertTrue(look.clock.date);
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

        assertFalse("no clock then: off", look.clock.on);
        assertTrue("no lock key then: on", look.lock);
        assertEquals(DepthLook.DEFAULT_STRENGTH, look.strength, 1e-6f);
    }

    @Test
    public void nothingMadeSeedsTheFirstLookAndAStoredLookIsNeverSeededOver() throws IOException {
        assertEquals(DepthLook.FIRST, DepthLookStore.seeded(mRoot, mPrefs));

        DepthLook mine = DepthLook.FIRST.withClock(WallpaperClock.FIRST.withFace("slab")).withTilt(true);
        assertTrue(DepthLookStore.write(mPrefs, mine));
        made("lact", oldChoices(1L, ",\"clock\":{\"on\":true,\"face\":\"lcd\"}"), 1_000L);
        mPrefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "lact").commit();

        assertEquals(mine, DepthLookStore.seeded(mRoot, mPrefs));
    }
}
