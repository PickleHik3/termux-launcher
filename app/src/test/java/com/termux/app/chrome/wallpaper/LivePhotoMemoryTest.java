package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.app.WallpaperManager;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Build;

import com.termux.app.chrome.ManagedWallpaper;
import com.termux.app.chrome.WallCanvasRecord;
import com.termux.app.chrome.WallpaperPictureReader;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowWallpaperManager;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * What Back to photo gives back, on real files: the photo that was up before the scene, on the phone
 * and on the launcher, each with its framing. The scene's still is a plain picture here; drawing it
 * needs a phone.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, shadows = LivePhotoMemoryTest.Phone.class)
public class LivePhotoMemoryTest {

    /**
     * The phone's wallpapers with their numbers, which the stand-in leaves out: each set gives a new
     * one, and a lock screen that shares Home's picture has -1.
     */
    @Implements(WallpaperManager.class)
    public static class Phone extends ShadowWallpaperManager {
        private int last = 100;
        private int home = 1;
        private int lock = -1;
        /** What Home was set to: the picture and the part of it that shows. */
        String homeShows = "";
        boolean refuses;

        @Implementation
        @Override
        protected int setStream(InputStream data, Rect crop, boolean backup, int which) {
            if (refuses) throw new IllegalStateException("no wallpaper service");
            byte[] bytes;
            try {
                bytes = data.readAllBytes();
            } catch (IOException e) {
                throw new AssertionError(e);
            }
            int set = super.setStream(new ByteArrayInputStream(bytes), crop, backup, which);
            landed(which, Arrays.hashCode(bytes) + " " + crop);
            return set;
        }

        @Implementation
        @Override
        protected int setBitmap(Bitmap picture, Rect crop, boolean backup, int which) {
            if (refuses) throw new IllegalStateException("no wallpaper service");
            int set = super.setBitmap(picture, crop, backup, which);
            landed(which, picture.getWidth() + "x" + picture.getHeight() + " " + crop);
            return set;
        }

        private void landed(int which, String shows) {
            last++;
            boolean onHome = (which & WallpaperManager.FLAG_SYSTEM) != 0;
            boolean onLock = (which & WallpaperManager.FLAG_LOCK) != 0;
            if (onHome) {
                home = last;
                homeShows = shows;
            }
            if (onLock) lock = onHome ? -1 : last;
        }

        @Implementation
        protected int getWallpaperId(int which) {
            return which == WallpaperManager.FLAG_LOCK ? lock : home;
        }
    }

    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private static final String SAME = TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME;
    private static final int HEIGHT = 80;

    private Application app;
    private TermuxAppSharedPreferences prefs;
    private File still;

    @Before
    public void setUp() throws IOException {
        app = RuntimeEnvironment.getApplication();
        prefs = TermuxAppSharedPreferences.build(app, false);
        assertNotNull(prefs);
        still = picture(20, false);
    }

    /** A photo told apart by its width, which the exact copy keeps; framed ones carry a record. */
    private File picture(int width, boolean framed) throws IOException {
        File file = new File(tmp.getRoot(), width + ".png");
        try (FileOutputStream out = new FileOutputStream(file)) {
            Bitmap.createBitmap(width, HEIGHT, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        if (framed) assertTrue(WallCanvasRecord.write(file, record(width)));
        return file;
    }

    private static WallCanvasRecord record(int width) {
        return new WallCanvasRecord(width, HEIGHT, new int[] {0, 0, width, HEIGHT}, 0, 0, null);
    }

    private void setOnPhone(File photo) {
        assertNull(WallpaperSlots.applyPhotoNow(app, photo, ManagedWallpaper.FLAGS_BOTH, true, SAME,
            HomeWallpaper.SetKind.CHOSEN_PHOTO));
        dropIfStale();
    }

    private void setOnLauncher(File photo) {
        assertNull(WallpaperSlots.applyAppOnlyNow(app, photo, HomeWallpaper.SetKind.CHOSEN_PHOTO));
        dropIfStale();
    }

    /** As {@link LiveWallpaperApplier#photoChosen} does after a set. */
    private void dropIfStale() {
        LiveRestorePlan.Memory memory = LiveWallpaperApplier.readMemory(app);
        if (LiveRestorePlan.dropOnPhotoChosen(memory, homeId(), lockId())) LiveWallpaperApplier.clearMemory(app);
    }

    /** A scene put on the phone: the memory as Done takes it, then the still. */
    private void sceneOnPhone() {
        LiveRestorePlan.Memory memory = LiveWallpaperApplier.memoryForStill(app, LiveWallpaperApplier.rememberNow(app));
        Uri staged = ManagedWallpaper.stageSource(app, still);
        assertNotNull(staged);
        assertTrue(ManagedWallpaper.apply(app, WallpaperManager.getInstance(app), staged,
            ManagedWallpaper.FLAGS_BOTH, 20, HEIGHT, prefs, null));
        prefs.setWallpaperLockChoice(SAME);
        if (memory != null) LiveWallpaperApplier.writeMemory(app, memory.withStillIds(homeId(), lockId()));
    }

    private int homeId() { return ManagedWallpaper.currentSystemWallpaperId(app); }

    private int lockId() { return ManagedWallpaper.currentLockWallpaperId(app); }

    /** The width of the picture Home wears in the launcher. */
    private int worn() {
        return widthOf(WallpaperPictureReader.managedWallpaperExactFile(app));
    }

    private static int widthOf(File file) {
        android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        android.graphics.BitmapFactory.decodeFile(file.getPath(), bounds);
        return bounds.outWidth;
    }

    private WallCanvasRecord framing(int width) {
        return WallCanvasRecord.read(WallpaperPictureReader.managedWallpaperExactFile(app), width, HEIGHT);
    }

    @Test
    public void thePhotoOnThePhoneComesBackWithItsFraming() throws IOException {
        setOnPhone(picture(40, true));
        sceneOnPhone();
        assertEquals(20, worn());

        assertEquals(LiveWallpaperApplier.Result.SET, LiveWallpaperApplier.restore(app));

        assertEquals(40, worn());
        assertEquals(record(40), framing(40));
        assertFalse(prefs.isWallpaperAppOnly());
    }

    /** Seen: green on the phone, a shader, orange for the launcher alone, a shader; Back to photo gave green. */
    @Test
    public void aPhotoForTheLauncherAloneSetBetweenTwoScenesComesBack_overThePhones() throws IOException {
        setOnPhone(picture(40, true));
        String green = onPhone();
        sceneOnPhone();
        setOnLauncher(picture(50, true));
        sceneOnPhone();
        sceneOnPhone();
        assertNotEquals("the still is on the phone", green, onPhone());

        assertEquals(LiveWallpaperApplier.Result.SET, LiveWallpaperApplier.restore(app));

        assertEquals("the launcher wears its own photo", 50, worn());
        assertEquals(record(50), framing(50));
        assertTrue(prefs.isWallpaperAppOnly());
        assertEquals("the phone has its photo", green, onPhone());
        assertNull("nothing is remembered any more", LiveWallpaperApplier.readMemory(app));
        File[] left = new File(app.getFilesDir(), "wallpaper/" + LiveRestorePlan.DIR).listFiles();
        assertEquals("no picture or record stays behind", 0, left == null ? 0 : left.length);
    }

    /** Filmed: green stood in the launcher for two seconds before its own photo came. */
    @Test
    public void onTheWayBackTheLauncherNeverWearsThePhonesPhoto() throws IOException {
        setOnPhone(picture(40, false));
        sceneOnPhone();
        setOnLauncher(picture(50, false));
        sceneOnPhone();
        List<Integer> seen = new ArrayList<>();
        SharedPreferences.OnSharedPreferenceChangeListener look = (store, key) -> seen.add(worn());
        prefs.getSharedPreferences().registerOnSharedPreferenceChangeListener(look);

        assertEquals(LiveWallpaperApplier.Result.SET, LiveWallpaperApplier.restore(app));

        prefs.getSharedPreferences().unregisterOnSharedPreferenceChangeListener(look);
        assertTrue(seen.toString(), seen.contains(50));
        assertFalse(seen.toString(), seen.contains(40));
    }

    /** Seen in the same film: "Allow wallpaper access" came up, for a picture that was neither's for a moment. */
    @Test
    public void aPhotoForTheLauncherAloneIsNeverNobodys() throws IOException {
        setOnPhone(picture(40, false));
        List<String> nobodys = new ArrayList<>();
        SharedPreferences.OnSharedPreferenceChangeListener look = (store, key) -> {
            if (!WallpaperPictureReader.managedPictureOnScreen(app, prefs)) nobodys.add(key);
        };
        prefs.getSharedPreferences().registerOnSharedPreferenceChangeListener(look);

        setOnLauncher(picture(50, false));
        PendingWallpaperPort port = new PendingWallpaperPort(app);
        assertTrue(port.keepPrevious());
        assertTrue(port.showInApp(picture(60, false)));

        prefs.getSharedPreferences().unregisterOnSharedPreferenceChangeListener(look);
        assertEquals(new ArrayList<>(), nobodys);
    }

    @Test
    public void whenThePhoneRefusesTheNextTryStillGivesBothBack() throws IOException {
        setOnPhone(picture(40, false));
        String green = onPhone();
        sceneOnPhone();
        setOnLauncher(picture(50, true));
        sceneOnPhone();
        phone().refuses = true;
        assertEquals(LiveWallpaperApplier.Result.FAILED, LiveWallpaperApplier.restore(app));
        assertEquals("the launcher's needs no phone", 50, worn());
        phone().refuses = false;

        assertEquals(LiveWallpaperApplier.Result.SET, LiveWallpaperApplier.restore(app));

        assertEquals(50, worn());
        assertEquals(record(50), framing(50));
        assertEquals(green, onPhone());
    }

    /** The second scene runs in the launcher only, so no still says which photo was under it. */
    @Test
    public void aSceneInTheLauncherOnlyGivesTheLaunchersPhotoBack() throws IOException {
        setOnPhone(picture(40, false));
        String green = onPhone();
        sceneOnPhone();
        setOnLauncher(picture(50, true));

        assertEquals(LiveWallpaperApplier.Result.SET, LiveWallpaperApplier.restore(app));

        assertEquals(50, worn());
        assertEquals(record(50), framing(50));
        assertEquals(green, onPhone());
    }

    /** Edit mode's try is worn by the launcher alone too, until Done or Back; it was never set. */
    @Test
    public void aPhotoOnlyTriedIsNeverTheOneThatComesBack() throws IOException {
        setOnPhone(picture(40, false));
        sceneOnPhone();
        PendingWallpaperPort port = new PendingWallpaperPort(app);
        assertTrue(port.keepPrevious());
        assertTrue(port.showInApp(picture(60, false)));
        assertEquals(60, worn());

        assertEquals(LiveWallpaperApplier.Result.SET, LiveWallpaperApplier.restore(app));

        assertEquals(40, worn());
        assertFalse(prefs.isWallpaperAppOnly());
    }

    @Test
    public void underATryTheLaunchersOwnPhotoIsStillTheOneThatWasSet() throws IOException {
        setOnPhone(picture(40, false));
        sceneOnPhone();
        setOnLauncher(picture(50, true));
        PendingWallpaperPort port = new PendingWallpaperPort(app);
        assertTrue(port.keepPrevious());
        assertTrue(port.showInApp(picture(60, false)));

        assertEquals(LiveWallpaperApplier.Result.SET, LiveWallpaperApplier.restore(app));

        assertEquals(50, worn());
        assertEquals(record(50), framing(50));
    }

    /** After any mix of photos and scenes, Back to photo gives the last photo of each. */
    @Test
    public void afterAnyMixBackToPhotoGivesTheLastPhotos() throws IOException {
        for (int seed = 0; seed < 25; seed++) {
            Random random = new Random(seed);
            List<String> log = new ArrayList<>();
            // Three apart: the phone gets a cut of the photo, which must tell each from the next.
            int next = 30;
            int phone = next += 3;
            setOnPhone(picture(phone, random.nextBoolean()));
            String phoneShows = onPhone();
            int launcher = phone;
            boolean scene = false;
            // Whether the phone's own photo can come back: a scene over a photo of the launcher's
            // alone, with nothing remembered, never learns it.
            boolean phoneKnown = true;
            for (int step = 0; step < 12; step++) {
                switch (random.nextInt(4)) {
                    case 0:
                        phone = launcher = next += 3;
                        setOnPhone(picture(phone, random.nextBoolean()));
                        phoneShows = onPhone();
                        phoneKnown = true;
                        scene = false;
                        log.add("phone " + phone);
                        break;
                    case 1:
                        launcher = next += 3;
                        setOnLauncher(picture(launcher, random.nextBoolean()));
                        scene = false;
                        log.add("launcher " + launcher);
                        break;
                    case 2:
                        if (LiveWallpaperApplier.readMemory(app) == null && prefs.isWallpaperAppOnly()) phoneKnown = false;
                        sceneOnPhone();
                        scene = true;
                        log.add("scene");
                        break;
                    default:
                        if (!scene) continue;
                        LiveWallpaperApplier.restore(app);
                        scene = false;
                        log.add("back");
                        String said = "seed " + seed + ": " + log;
                        assertEquals(said, launcher, worn());
                        if (phoneKnown) assertEquals(said, phoneShows, onPhone());
                        WallCanvasRecord kept = WallCanvasRecord.read(new File(tmp.getRoot(), launcher + ".png"), launcher, HEIGHT);
                        assertEquals(said, kept, framing(launcher));
                        break;
                }
            }
            LiveWallpaperApplier.clearMemory(app);
        }
    }

    /** What the phone's own Home shows. */
    private String onPhone() {
        return phone().homeShows;
    }

    private Phone phone() {
        return org.robolectric.shadow.api.Shadow.extract(WallpaperManager.getInstance(app));
    }
}
