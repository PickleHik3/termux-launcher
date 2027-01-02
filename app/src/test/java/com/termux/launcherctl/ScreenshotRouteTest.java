package com.termux.launcherctl;

import android.app.Application;

import com.termux.app.sight.PlaceSight;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class ScreenshotRouteTest {
    private static final File FILE = new File("/cache/sight/a.png");

    @Test
    public void aPictureIsAFileAndWhatItLeavesOutIsSaid() throws Exception {
        JSONObject whole = ScreenshotRoute.answer(new PlaceSight.Seen(FILE, 720, 1600, false, ""), false);
        assertTrue(whole.getBoolean("ok"));
        assertEquals(FILE.getPath(), whole.getString("file"));
        assertEquals(720, whole.getInt("width"));
        assertEquals(1600, whole.getInt("height"));
        assertFalse(whole.getBoolean("left_out"));
        assertEquals("/cache/sight/a.png\n720 x 1600 pixels\n",
            ScreenshotRoute.answer(new PlaceSight.Seen(FILE, 720, 1600, false, ""), true).getString(ConfigCommand.TEXT));
        assertEquals("/cache/sight/a.png\n720 x 1600 pixels; what a pane shows that is not yours is left out\n",
            ScreenshotRoute.answer(new PlaceSight.Seen(FILE, 720, 1600, true, ""), true).getString(ConfigCommand.TEXT));
    }

    @Test
    public void whyThereIsNoneIsSaid() throws Exception {
        JSONObject none = ScreenshotRoute.answer(PlaceSight.Seen.none("The launcher is not open."), true);
        assertFalse(none.getBoolean("ok"));
        assertTrue(none.toString(), none.toString().contains("The launcher is not open."));
    }

    @Test
    public void aPlaceThereIsNoneOfIsRefusedWithTheNamesThereAre() throws Exception {
        JSONObject none = ScreenshotRoute.take(RuntimeEnvironment.getApplication(), new JSONObject().put("place", "kitchen"));
        assertFalse(none.getBoolean("ok"));
        assertTrue(none.toString(), none.toString().contains("home"));
        for (String place : new String[] {"kitchen", "front"}) {
            JSONObject ahead = ScreenshotRoute.ahead(RuntimeEnvironment.getApplication(), new JSONObject().put("place", place).put("files", new org.json.JSONArray().put("bar.home.row.1 = search")));
            assertFalse(ahead.getBoolean("ok"));
            assertTrue(ahead.toString(), ahead.toString().contains("workspace:N"));
        }
        JSONObject nothing = ScreenshotRoute.ahead(RuntimeEnvironment.getApplication(), new JSONObject().put("place", "home"));
        assertTrue(nothing.toString(), nothing.toString().contains("nothing in the file to draw"));
    }
}
