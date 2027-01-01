package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

/** The app's own wallpapers: each is a file of its own, known again wherever its bytes went. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class TrmxWallpapersTest {

    @Rule public TemporaryFolder tmp = new TemporaryFolder();
    private final Context context = RuntimeEnvironment.getApplication();

    private File copyOf(File picture) throws IOException {
        File copy = new File(tmp.getRoot(), "system-wallpaper-exact.png");
        Files.write(copy.toPath(), Files.readAllBytes(picture.toPath()));
        return copy;
    }

    @Test
    public void eachIsKnownByItsBytesAndNoOtherPictureIs() throws IOException {
        for (String id : TrmxWallpapers.ids()) {
            File picture = TrmxWallpapers.portrait(context, id);
            assertNotNull(id, picture);
            assertEquals(id, TrmxWallpapers.of(context, copyOf(picture)));
        }
        File other = tmp.newFile("photo.png");
        Files.write(other.toPath(), new byte[] {1, 2, 3});
        assertNull(TrmxWallpapers.of(context, other));
    }

    /**
     * Set from 2.0.0-pre.17 or before, it stays the person's wallpaper, and turned the phone still draws its landscape
     * picture. It is not the one offered under that name now, so that one can be picked in its place.
     */
    @Test
    public void aPictureOfAnEarlierReleaseKeepsItsLandscapeAndIsNotTheOneOfferedNow() throws IOException {
        File managed = new File(tmp.getRoot(), "system-wallpaper-exact.png");
        try (java.io.InputStream in = getClass().getResourceAsStream("/wallpapers/dusk-of-december-2026.webp")) {
            Files.copy(in, managed.toPath());
        }
        assertNull(TrmxWallpapers.of(context, managed));
        assertEquals(TrmxWallpapers.landscape(context, TrmxWallpapers.DUSK),
            new TrmxWallpapers.ForScreen().file(context, managed, true));
        byte[] bytes = Files.readAllBytes(managed.toPath());
        bytes[bytes.length - 1]++;
        Files.write(managed.toPath(), bytes);
        assertEquals("as long, but another picture", managed, new TrmxWallpapers.ForScreen().file(context, managed, true));
    }

    /** Parallax shows a photo larger, with room round Home (ADR 0097): these are drawn for it, sharp on a screen 1080 px wide. */
    @Test
    public void eachHasTheRoomTheOtherPlacesMoveInto() throws IOException {
        for (String id : TrmxWallpapers.ids()) {
            byte[] webp = Files.readAllBytes(TrmxWallpapers.portrait(context, id).toPath());
            // A lossy WebP says its size in its first frame's header, in 14 bits each.
            assertEquals(id, "VP8 ", new String(webp, 12, 4, java.nio.charset.StandardCharsets.US_ASCII));
            int width = (webp[26] & 0xFF) | (webp[27] & 0x3F) << 8;
            int height = (webp[28] & 0xFF) | (webp[29] & 0x3F) << 8;
            assertTrue(id + " is " + width + " x " + height, width >= 1485 && height >= 3377);
        }
    }

    @Test
    public void aCopyThatIsNotTheAppsPictureAnyMoreIsWrittenAgain() throws IOException {
        File picture = TrmxWallpapers.portrait(context, TrmxWallpapers.DUNE);
        Files.write(picture.toPath(), new byte[] {1});
        assertEquals(TrmxWallpapers.DUNE,
            TrmxWallpapers.of(context, TrmxWallpapers.portrait(context, TrmxWallpapers.DUNE)));
    }

    @Test
    public void onItsSideTheScreenDrawsTheLandscapePictureOfTheAppsOwnOnly() throws IOException {
        TrmxWallpapers.ForScreen screen = new TrmxWallpapers.ForScreen();
        File managed = copyOf(TrmxWallpapers.portrait(context, TrmxWallpapers.CARBON));
        assertEquals(managed, screen.file(context, managed, false));
        assertEquals(TrmxWallpapers.landscape(context, TrmxWallpapers.CARBON),
            screen.file(context, managed, true));
        // The person sets a photo of theirs: the held answer goes with the picture it was for.
        Files.write(managed.toPath(), new byte[] {1, 2, 3});
        assertTrue(managed.setLastModified(1_000_000L));
        assertEquals(managed, screen.file(context, managed, true));
    }
}
