package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.view.View;

import com.termux.app.statusbar.TopPaneMediaState;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The one item of the bar that moves on its own asks for a frame only while there is something to see move. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class)
public class MediaTitleItemTest {

    private static final RectF PILL = new RectF(0f, 0f, 160f, 24f);

    private MediaTitleItem mItem;
    private final Canvas mCanvas = new Canvas(Bitmap.createBitmap(200, 40, Bitmap.Config.ARGB_8888));

    @Before
    public void setUp() {
        View host = new View(Robolectric.buildActivity(Activity.class).setup().get());
        BarDrawKit kit = new BarDrawKit(1f);
        mItem = new MediaTitleItem(host, kit, (canvas, box, state) -> { });
        mItem.setVisible(true);
    }

    /** 240 characters: longer than the pill however the test's fonts measure. */
    private static final String LONG = String.join(" ", java.util.Collections.nCopies(40, "la la"));

    private void draw(String title, boolean playing) {
        draw(title, playing, false);
    }

    private void draw(String title, boolean playing, boolean bars) {
        mItem.beginDraw();
        mItem.draw(mCanvas, PILL, new TopPaneMediaState("pkg", title, "", "Player", null, 0L, 0L, playing), bars, false);
        mItem.endDraw();
    }

    @Test
    public void aLongTitleMovesOnlyWhileItPlaysAndIsSeen() {
        draw(LONG, true);
        assertTrue(mItem.booked());
        mItem.setVisible(false);
        assertFalse("off the screen", mItem.booked());
        mItem.setVisible(true);
        assertTrue(mItem.booked());
        mItem.beginDraw();
        mItem.endDraw();
        assertFalse("the Dock no longer shows it", mItem.booked());
    }

    @Test
    public void aShortOrPausedTitleStandsStill() {
        draw("Ok", true);
        assertFalse(mItem.booked());
        mItem.beginDraw();
        mItem.endDraw();
        draw(LONG, false);
        assertFalse(mItem.booked());
    }

    @Test
    public void theSoundIsHeardOnlyWhileItsBarsCanBeSeen() {
        draw("Ok", true, true);
        assertFalse("the microphone is not allowed", SoundLevels.isHeard());
        org.robolectric.Shadows.shadowOf((Application) androidx.test.core.app.ApplicationProvider.getApplicationContext())
            .grantPermissions(android.Manifest.permission.RECORD_AUDIO);
        draw("Ok", true, false);
        assertFalse("the bars are off", SoundLevels.isHeard());
        draw("Ok", true, true);
        assertTrue(SoundLevels.isHeard());

        mItem.setVisible(false);
        assertFalse("off the screen", SoundLevels.isHeard());
        mItem.setVisible(true);
        assertTrue(SoundLevels.isHeard());
        mItem.setCardOpen(true);
        assertFalse("the card has them", SoundLevels.isHeard());
        mItem.setCardOpen(false);
        assertTrue(SoundLevels.isHeard());
        draw("Ok", false, true);
        assertFalse("paused", SoundLevels.isHeard());
        draw("Ok", true, true);
        assertTrue(SoundLevels.isHeard());
        mItem.release();
        assertFalse("the bar is gone", SoundLevels.isHeard());
    }

    @Test
    public void theTitleIsTheSongAndWhoPlaysIt() {
        assertEquals("Song \u00B7 Artist",
            MediaTitleItem.titleOf(new TopPaneMediaState("pkg", "Song", "Artist", "Player", null, 0L, 0L, true)));
        assertEquals("Player", MediaTitleItem.titleOf(new TopPaneMediaState("pkg", "", "", "Player", null, 0L, 0L, true)));
    }
}
