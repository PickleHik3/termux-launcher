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
