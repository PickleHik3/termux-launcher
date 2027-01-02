package com.termux.app.state;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.os.ParcelFileDescriptor;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.chrome.wallpaper.HomeWallpaper;
import com.termux.app.chrome.wallpaper.WallpaperSlots;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowWallpaperManager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The home and the lock screen's pictures, set and put back: which of the phone's two screens shows what. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, shadows = PicturesGoBackTest.Phone.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PicturesGoBackTest {
    private static final int BOTH = WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK;
    private static final int FIRST = 100, SECOND = 120, LOCKED = 140;

    /** Android's two wallpapers. A lock screen that was never set by itself shares Home's picture. */
    @Implements(WallpaperManager.class)
    public static class Phone extends ShadowWallpaperManager {
        /** One phone, whichever context asks for its manager. */
        private static int last, home, lock;
        /** How wide the picture on each is: the part that is cut out of one has no colours here. */
        static int homeShows, lockShows;
        /** Whether Android lets the launcher read them. */
        static boolean readable;

        static void anew() {
            last = 100;
            home = 1;
            lock = -1;
            homeShows = lockShows = 0;
            readable = true;
        }

        @Implementation
        @Override
        protected int setStream(InputStream data, Rect crop, boolean backup, int which) {
            return shows(BitmapFactory.decodeStream(data), which);
        }

        @Implementation
        @Override
        protected int setBitmap(Bitmap picture, Rect crop, boolean backup, int which) {
            return shows(picture, which);
        }

        private int shows(Bitmap picture, int which) {
            last++;
            boolean shared = lock < 0;
            if ((which & WallpaperManager.FLAG_SYSTEM) != 0) {
                // Set for Home alone, a lock screen that shared its picture keeps the old one.
                if (shared && (which & WallpaperManager.FLAG_LOCK) == 0) lock = last++;
                home = last;
                homeShows = picture.getWidth();
            }
            if ((which & WallpaperManager.FLAG_LOCK) != 0) {
                lock = (which & WallpaperManager.FLAG_SYSTEM) != 0 ? -1 : last;
                lockShows = picture.getWidth();
            }
            return last;
        }

        /** The picture a screen has of its own; only its size is in it. */
        @Implementation
        protected ParcelFileDescriptor getWallpaperFile(int which) {
            if (which == WallpaperManager.FLAG_LOCK && lock < 0 || !readable) return null;
            try {
                File file = File.createTempFile("wallpaper", ".png");
                try (FileOutputStream out = new FileOutputStream(file)) {
                    int width = which == WallpaperManager.FLAG_LOCK ? lockShows : homeShows;
                    Bitmap.createBitmap(width, 2 * width, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, out);
                }
                return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
            } catch (java.io.IOException e) {
                throw new AssertionError(e);
            }
        }

        @Implementation
        protected int getWallpaperId(int which) {
            return which == WallpaperManager.FLAG_LOCK ? lock : home;
        }
    }

    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private final Context app = ApplicationProvider.getApplicationContext();
    private KeptFiles kept;

    @Before
    public void setUp() throws Exception {
        Phone.anew();
        kept = new KeptFiles(folder.newFolder("kept"));
        sets(picture("first", FIRST), BOTH, TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME);
    }

    /** As the launcher does it: the main thread is told less. */
    private static <T> T worker(Callable<T> work) throws Exception {
        ExecutorService thread = Executors.newSingleThreadExecutor();
        try {
            return thread.submit(work).get();
        } finally {
            thread.shutdown();
        }
    }

    private File picture(String name, int size) throws Exception {
        Bitmap bitmap = Bitmap.createBitmap(size, 2 * size, Bitmap.Config.ARGB_8888);
        File file = folder.newFile(name + ".png");
        try (FileOutputStream out = new FileOutputStream(file)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        return file;
    }

    private void sets(File picture, int flags, String lock) throws Exception {
        assertNull(worker(() -> WallpaperSlots.applyPhotoNow(app, picture, flags, (flags & WallpaperManager.FLAG_SYSTEM) != 0, lock, HomeWallpaper.SetKind.CHOSEN_PHOTO)));
    }

    private Map<String, String> read() throws Exception {
        return worker(() -> SetupWallpaper.read(app, kept));
    }

    /** What goes back where {@code before} stood. */
    private Map<String, String> back(Map<String, String> before) throws Exception {
        Map<String, String> writes = new TreeMap<>();
        for (Map.Entry<String, Setup.Change> each : new Setup(read()).to(new Setup(before)).entrySet()) writes.put(Setup.name(each.getKey()), each.getValue().after);
        return writes;
    }

    private java.util.Set<String> write(Map<String, String> writes) throws Exception {
        return worker(() -> SetupWallpaper.write(app, kept, writes));
    }

    /** The lock screen reads "same as Home" before and after, so it is no part of what goes back: its picture has to all the same. */
    @Test
    public void onBothScreens_theLockScreenGoesBackAlong() throws Exception {
        int first = Phone.homeShows;
        Map<String, String> before = read();
        assertEquals("same", before.get("wallpaper/lock"));
        sets(picture("second", SECOND), BOTH, TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME);
        assertNotEquals(first, Phone.lockShows);
        Map<String, String> writes = back(before);
        assertEquals(Collections.singleton("home"), writes.keySet());
        assertEquals(Collections.emptySet(), write(writes));
        assertEquals(first, Phone.homeShows);
        assertEquals("and not the newer picture", first, Phone.lockShows);
        assertEquals(before, read());
    }

    /** The launcher still has "same" down for a lock screen that kept its old picture when Home alone was set. */
    @Test
    public void onHomeAloneTwice_theLockScreenKeepsItsOwn() throws Exception {
        for (boolean readable : new boolean[] {true, false}) {
            Phone.readable = readable;
            sets(picture("both" + readable, FIRST), BOTH, TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME);
            int first = Phone.homeShows;
            Map<String, String> start = read();
            sets(picture("second" + readable, SECOND), WallpaperManager.FLAG_SYSTEM, null);
            int second = Phone.homeShows;
            Map<String, String> before = read();
            sets(picture("third" + readable, LOCKED), WallpaperManager.FLAG_SYSTEM, null);
            assertEquals(Collections.emptySet(), write(back(before)));
            assertEquals(second, Phone.homeShows);
            assertEquals("it never showed the second", first, Phone.lockShows);
            assertEquals(before, read());
            assertEquals(Collections.emptySet(), write(back(start)));
            assertEquals(first, Phone.homeShows);
            assertEquals("and is shared again", start, read());
        }
    }

    /** One answer sets both screens and the next Home alone: the first one's picture does not stay on the lock screen. */
    @Test
    public void bothAndThenHomeAlone_allGoesBack() throws Exception {
        int first = Phone.homeShows;
        Map<String, String> start = read();
        sets(picture("second", SECOND), BOTH, TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME);
        sets(picture("third", LOCKED), WallpaperManager.FLAG_SYSTEM, null);
        assertNotEquals(first, Phone.lockShows);
        assertEquals(Collections.emptySet(), write(back(start)));
        assertEquals(first, Phone.homeShows);
        assertEquals(first, Phone.lockShows);
        assertEquals(start, read());
    }

    /** A picture of its own on a lock screen that is to be the same goes back to it, and it still is to be the same. */
    @Test
    public void aLockScreensOwnPictureUnderSameAsHomeGoesBack() throws Exception {
        sets(picture("second", SECOND), WallpaperManager.FLAG_SYSTEM, null);
        int home = Phone.homeShows, lock = Phone.lockShows;
        Map<String, String> before = read();
        assertTrue(before.get("wallpaper/lock"), before.get("wallpaper/lock").endsWith(":same"));
        sets(picture("third", LOCKED), BOTH, TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME);
        assertEquals(Collections.emptySet(), write(back(before)));
        assertEquals(home, Phone.homeShows);
        assertEquals(lock, Phone.lockShows);
        assertTrue(WallpaperSlots.read(app).lock.sameAsHome);
    }

    @Test
    public void onHomeAlone_theLockScreenIsLeftAlone() throws Exception {
        sets(picture("locked", LOCKED), WallpaperManager.FLAG_LOCK, TERMUX_APP.VALUE_WALLPAPER_LOCK_PHOTO);
        int first = Phone.homeShows, locked = Phone.lockShows;
        Map<String, String> before = read();
        sets(picture("second", SECOND), WallpaperManager.FLAG_SYSTEM, null);
        assertEquals(Collections.emptySet(), write(back(before)));
        assertEquals(first, Phone.homeShows);
        assertEquals(locked, Phone.lockShows);
        assertEquals(before, read());
    }

    /** Only the launcher had its picture, and the phone's two were set since: what the lock screen showed then cannot be read, and is said. */
    @Test
    public void whatTheLockScreenShowedUnderTheLaunchersOwnPictureIsSaid() throws Exception {
        Phone.readable = false;
        assertNull(worker(() -> WallpaperSlots.applyAppOnlyNow(app, picture("own", 160), HomeWallpaper.SetKind.CHOSEN_PHOTO)));
        Map<String, String> before = read();
        assertNull(worker(() -> WallpaperSlots.applyAppOnlyNow(app, picture("own2", 180), HomeWallpaper.SetKind.CHOSEN_PHOTO)));
        assertEquals("the phone's were not touched", Collections.emptySet(), write(back(before)));
        assertEquals(before, read());
        sets(picture("second", SECOND), BOTH, TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME);
        assertEquals(Collections.singleton("lock"), write(back(before)));
        assertEquals(before.get("wallpaper/home"), read().get("wallpaper/home"));
    }
}
