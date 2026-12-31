package com.termux.app.chrome;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Build;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/** The home view record: its format, its file beside the picture, and the system's part from it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class WallCanvasRecordTest {

    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    private static WallCanvasRecord layered() {
        return new WallCanvasRecord(1800, 2472, new int[] {54, 36, 1134, 2436}, 3000, 4000,
            new int[] {120, 300, 2880, 4090});
    }

    @Test
    public void aRecordReadsBackAsWritten() {
        WallCanvasRecord record = layered();
        assertEquals(record, WallCanvasRecord.parse(record.format()));
        WallCanvasRecord plain = new WallCanvasRecord(1620, 2400, new int[] {0, 0, 1080, 2400},
            0, 0, null);
        WallCanvasRecord read = WallCanvasRecord.parse(plain.format());
        assertNotNull(read);
        assertNull(read.source);
        assertEquals(0, read.photoWidth);
        assertFalse("one from before says nothing about its room", read.roomChosen);
        WallCanvasRecord chosen = new WallCanvasRecord(1800, 2472, layered().home, 3000, 4000, layered().source, true);
        assertEquals(chosen, WallCanvasRecord.parse(chosen.format()));
        assertTrue(WallCanvasRecord.parse(chosen.format()).roomChosen);
    }

    @Test
    public void anythingElseIsNoRecord() {
        assertNull(WallCanvasRecord.parse(null));
        assertNull(WallCanvasRecord.parse(""));
        assertNull(WallCanvasRecord.parse("wallcanvas 2\npicture 10 10\nhome 0 0 5 10\n"));
        assertNull(WallCanvasRecord.parse("wallcanvas 1\npicture 10 10\nhome 0 0 x 10\n"));
        assertNull("a home view outside the picture",
            WallCanvasRecord.parse("wallcanvas 1\npicture 10 10\nhome 0 0 11 10\n"));
    }

    @Test
    public void aRecordForAnotherPictureSizeIsNone() throws IOException {
        File picture = temporary.newFile("system-wallpaper-exact.png");
        assertTrue(WallCanvasRecord.write(picture, layered()));
        assertEquals(layered(), WallCanvasRecord.read(picture, 1800, 2472));
        assertNull(WallCanvasRecord.read(picture, 1620, 2400));
    }

    @Test
    public void theSystemGetsTheHomeViewWhenThereIsARecordAndTheCentreWhenNot() throws IOException {
        Rect full = new Rect(0, 0, 1800, 2472);
        assertEquals(new Rect(54, 36, 1134, 2436),
            ManagedWallpaper.systemPart(full, layered(), 1080, 2400));
        Rect legacy = new Rect(0, 0, 1620, 2400);
        assertEquals(new Rect(270, 0, 1350, 2400),
            ManagedWallpaper.systemPart(legacy, null, 1080, 2400));
        assertEquals(ManagedWallpaper.systemCentre(legacy, 1080, 2400),
            ManagedWallpaper.systemPart(legacy, null, 1080, 2400));
        Rect narrow = new Rect(0, 0, 1000, 2400);
        assertSame(narrow, ManagedWallpaper.systemPart(narrow, null, 1080, 2400));

        File staged = temporary.newFile("staged.png");
        try (FileOutputStream out = new FileOutputStream(staged)) {
            out.write(1);
        }
        WallCanvasRecord.write(staged, layered());
        assertEquals(layered(), ManagedWallpaper.recordOf(Uri.fromFile(staged), full));
        assertNull(ManagedWallpaper.recordOf(Uri.fromFile(staged), legacy));
        assertArrayEquals(new int[] {54, 36, 1134, 2436},
            ManagedWallpaper.recordOf(Uri.fromFile(staged), full).home);
    }

    /** Android's copy is what the lock screen shows: unlocking to Home must not shift or resize the photo. */
    @Test
    public void theSystemGetsThePhotoAsLargeAsHomeShowsIt() {
        Rect full = new Rect(0, 0, 1080, 2400);
        Rect moving = ManagedWallpaper.systemPart(full, null, HomeViewPolicy.Kind.PLAIN_PHOTO, true, 1080, 2400);
        WallCanvasRecord home = HomeViewPolicy.shown(HomeViewPolicy.Kind.PLAIN_PHOTO, true, null, 1080, 2400, 1080, 2400);
        assertNotNull(home);
        assertEquals(new Rect(home.home[0], home.home[1], home.home[2], home.home[3]), moving);
        assertSame("Parallax off: the whole photo", full,
            ManagedWallpaper.systemPart(full, null, HomeViewPolicy.Kind.PLAIN_PHOTO, false, 1080, 2400));
        assertSame("a still keeps its own framing", full,
            ManagedWallpaper.systemPart(full, null, HomeViewPolicy.Kind.STILL, true, 1080, 2400));
    }

    @Test
    public void aWriteThatFailsLeavesThePreviousRecord() throws IOException {
        File picture = temporary.newFile("wall.png");
        WallCanvasRecord previous = new WallCanvasRecord(1620, 2400, new int[] {0, 0, 1080, 2400}, 0, 0, null);
        assertTrue(WallCanvasRecord.write(picture, previous));
        // The temporary file cannot be created: the write fails.
        assertTrue(WallCanvasRecord.tempFor(picture).mkdir());
        assertFalse(WallCanvasRecord.write(picture,
            new WallCanvasRecord(1620, 2400, new int[] {60, 0, 1020, 2133}, 0, 0, null)));
        assertEquals("the previous record is still the one read", previous, WallCanvasRecord.read(picture, 1620, 2400));
    }
}
