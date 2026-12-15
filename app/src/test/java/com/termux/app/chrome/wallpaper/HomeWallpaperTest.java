package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import com.termux.app.chrome.scene.WallpaperMotion;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** What is on Home, with a fake system wallpaper id: a wallpaper set elsewhere offers no original. */
public class HomeWallpaperTest {

    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private static final class FakePort implements HomeWallpaper.Port {
        int system = 7;
        int stored = 7;
        boolean appOnly;
        boolean present = true;
        String layered = "";
        WallpaperMotion motion = WallpaperMotion.photo();
        File managed;

        @Override public int systemWallpaperId() { return system; }
        @Override public int storedWallpaperId() { return stored; }
        @Override public boolean appOnly() { return appOnly; }
        @Override public boolean managedPresent() { return present; }
        @NonNull @Override public String layeredId() { return layered; }
        @NonNull @Override public WallpaperMotion motion() { return motion; }
        @NonNull @Override public File managedFile() { return managed; }
    }

    private FakePort port;
    private HomeWallpaper home;

    @Before public void setUp() {
        port = new FakePort();
        port.managed = new File(tmp.getRoot(), "exact.png");
        home = new HomeWallpaper(new PhotoOriginals(new File(tmp.getRoot(), "originals")), port);
    }

    private File pic(String name) throws IOException {
        File f = new File(tmp.getRoot(), name);
        Files.write(f.toPath(), name.getBytes(StandardCharsets.UTF_8));
        return f;
    }

    @Test public void aPhotoTheLauncherSetKeepsItsOriginalAndOffersIt() throws IOException {
        pic("exact.png");
        home.adopt(pic("colour.jpg"));
        assertFalse(home.isForeign());
        assertEquals(HomeWallpaper.Kind.PHOTO, home.now().kind);
        assertTrue(home.keptOriginal().isFile());
        assertFalse(home.keptIdentity().isEmpty());
    }

    @Test public void anotherAppSettingTheWallpaperOffersNoOriginal() throws IOException {
        pic("exact.png");
        home.adopt(pic("colour.jpg"));
        port.system = 9;
        assertTrue(home.isForeign());
        assertEquals(HomeWallpaper.Kind.FOREIGN, home.now().kind);
        assertNull(home.keptOriginal());
        assertEquals("", home.keptIdentity());
        assertNull(home.now().original);
    }

    @Test public void theLaunchersOwnSetAfterwardsOffersItAgain() throws IOException {
        pic("exact.png");
        home.adopt(pic("colour.jpg"));
        port.system = 9;
        assertNull(home.keptOriginal());
        port.stored = 9;
        home.keepSet(pic("new.jpg"), true);
        assertNotNullOriginal();
    }

    private void assertNotNullOriginal() {
        assertTrue(home.keptOriginal().isFile());
    }

    @Test public void anAppOnlyPhotoIsNeverForeign() throws IOException {
        pic("exact.png");
        home.adopt(pic("colour.jpg"));
        port.system = 9;
        port.appOnly = true;
        assertFalse(home.isForeign());
        assertTrue(home.keptOriginal().isFile());
    }

    @Test public void anUnreadableSystemIdIsNotForeign() throws IOException {
        pic("exact.png");
        home.adopt(pic("colour.jpg"));
        port.system = -1;
        assertFalse(home.isForeign());
        assertTrue(home.keptOriginal().isFile());
    }

    @Test public void aLiveWallpaperSetKeepsNone() throws IOException {
        pic("exact.png");
        home.adopt(pic("colour.jpg"));
        home.liveSet();
        assertNull(home.keptOriginal());
        assertEquals("", home.keptIdentity());
    }

    @Test public void aLockOnlySetChangesNothing() throws IOException {
        pic("exact.png");
        home.adopt(pic("colour.jpg"));
        String before = home.keptIdentity();
        home.keepSet(pic("lock.jpg"), false);
        assertEquals(before, home.keptIdentity());
    }

    @Test public void layeredAndMovingKindsAreTold() throws IOException {
        pic("exact.png");
        port.layered = "abc";
        assertEquals(HomeWallpaper.Kind.LAYERED, home.now().kind);
        port.motion = WallpaperMotion.parse("video:clip.mp4");
        assertEquals(HomeWallpaper.Kind.VIDEO, home.now().kind);
    }
}
