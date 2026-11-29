package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.os.Build;

import com.termux.ai.LayeredStore;
import com.termux.app.chrome.WallpaperBackdropView;
import com.termux.app.chrome.scene.ShaderStore;
import com.termux.app.chrome.scene.WallpaperMotion;
import com.termux.app.page.PageKind;
import com.termux.app.wall.LayeredPhotoLayers;
import com.termux.app.wall.WallParallax;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

/**
 * The active Layered photo's rules: what records the id, what clears it, what a cold start does
 * with a stored one, and when the pictures are held, refused and let go.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class LayeredPhotoWallpaperTest {

    private static final String ID = "lcase1";
    private static final int FRAME_W = 150;
    private static final int FRAME_H = 200;
    private static final int PHOTO_W = 300;
    private static final int PHOTO_H = 400;
    private static final Executor DIRECT = Runnable::run;

    private Application app;
    private SharedPreferences prefs;
    private File filesDir;
    private int changes;
    private final List<String> loads = new ArrayList<>();

    @Before
    public void setUp() {
        app = (Application) RuntimeEnvironment.getApplication();
        prefs = app.getSharedPreferences("layered-test", Context.MODE_PRIVATE);
        prefs.edit().clear().commit();
        filesDir = app.getFilesDir();
        changes = 0;
        loads.clear();
    }

    private File madeFolder(String id) throws IOException {
        File dir = LayeredStore.dirIn(LayeredStore.rootIn(filesDir), id);
        assertTrue(dir.isDirectory() || dir.mkdirs());
        for (String name : new String[] {"photo.jpg", LayeredStore.DEPTH_FILE,
            LayeredStore.SUBJECT_FILE, LayeredStore.BACKGROUND_FILE}) {
            Files.write(new File(dir, name).toPath(), "x".getBytes(StandardCharsets.UTF_8));
        }
        LayeredStore.writeChoices(dir, new LayeredStore.Choices(LayeredStore.Front.SUBJECT,
            "ormbg", Float.NaN, false, true, 1L));
        return dir;
    }

    private static LayeredPhotoPictures pictures(String id, int frameW, int frameH) {
        Bitmap background = Bitmap.createBitmap(frameW, frameH, Bitmap.Config.ARGB_8888);
        Bitmap mask = Bitmap.createBitmap(frameW / 2, frameH / 2, Bitmap.Config.ALPHA_8);
        return new LayeredPhotoPictures(id, background, mask, new Matrix(),
            new Rect(10, 10, 40, 60), frameW, frameH);
    }

    /** A loader that makes pictures without reading the folder. */
    private LayeredPhotoWallpaper.Loader madeLoader() {
        return (id, dir, fw, fh, pw, ph, budget) -> {
            loads.add(id);
            return new LayeredPhotoPictures.Load(LayeredPhotoPictures.Status.MADE, pictures(id, fw, fh));
        };
    }

    private LayeredPhotoWallpaper module(LayeredPhotoWallpaper.Loader loader, long budget) {
        return new LayeredPhotoWallpaper(filesDir, DIRECT, DIRECT, () -> changes++, loader,
            new LayeredPhotoPictureStore(budget));
    }

    private void sync(LayeredPhotoWallpaper module) {
        module.sync(prefs, true, FRAME_W, FRAME_H, PHOTO_W, PHOTO_H, true);
    }

    // ---- the id ----

    @Test
    public void applyingRecordsTheIdAfterThePhotoIsSet() throws IOException {
        madeFolder(ID);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "lold").commit();
        String[] seen = new String[1];
        // The real photo path clears the id as it replaces the picture; the record comes after.
        String error = LayeredPhotoWallpaper.applyNow(app, ID, (context, photo) -> {
            LayeredPhotoWallpaper.forget(sharedPrefs());
            seen[0] = photo.getName();
            return null;
        });
        assertNull(error);
        assertEquals("photo.jpg", seen[0]);
        assertEquals(ID, LayeredPhotoWallpaper.activeId(sharedPrefs()));
    }

    @Test
    public void applyingAMovingWallpaperAwayMakesItAPhoto() throws IOException {
        madeFolder(ID);
        ShaderStore.apply(app, sharedPrefs(), WallpaperMotion.shader("s1"));
        assertNull(LayeredPhotoWallpaper.applyNow(app, ID, (context, photo) -> null));
        assertEquals(WallpaperMotion.Kind.PHOTO, ShaderStore.readMotion(sharedPrefs()).kind);
        assertEquals(ID, LayeredPhotoWallpaper.activeId(sharedPrefs()));
    }

    @Test
    public void aFailedSetRecordsNothing() throws IOException {
        madeFolder(ID);
        assertEquals("wallpaper_failed",
            LayeredPhotoWallpaper.applyNow(app, ID, (context, photo) -> "wallpaper_failed"));
        assertEquals("", LayeredPhotoWallpaper.activeId(sharedPrefs()));
    }

    @Test
    public void onlyAMadeLayeredPhotoCanBeApplied() throws IOException {
        LayeredPhotoWallpaper.PhotoSetter never = (context, photo) -> {
            throw new AssertionError("nothing is set");
        };
        assertEquals("bad_request", LayeredPhotoWallpaper.applyNow(app, "../x", never));
        assertEquals("not_found", LayeredPhotoWallpaper.applyNow(app, "lnothere", never));
        File dir = madeFolder(ID);
        assertTrue(new File(dir, LayeredStore.BACKGROUND_FILE).delete());
        assertEquals("not_made", LayeredPhotoWallpaper.applyNow(app, ID, never));
    }

    @Test
    public void aShaderOrAVideoClearsTheId() {
        SharedPreferences shared = sharedPrefs();
        LayeredPhotoWallpaper.remember(shared, ID);
        ShaderStore.apply(app, shared, WallpaperMotion.photo());
        assertEquals(ID, LayeredPhotoWallpaper.activeId(shared));
        ShaderStore.apply(app, shared, WallpaperMotion.video("clip.mp4"));
        assertEquals("", LayeredPhotoWallpaper.activeId(shared));
        LayeredPhotoWallpaper.remember(shared, ID);
        ShaderStore.apply(app, shared, WallpaperMotion.shader("s1"));
        assertEquals("", LayeredPhotoWallpaper.activeId(shared));
    }

    @Test
    public void clearingKeepsThePhotoAndForgetsTheId() {
        LayeredPhotoWallpaper.remember(sharedPrefs(), ID);
        LayeredPhotoWallpaper.clearNow(app);
        assertEquals("", LayeredPhotoWallpaper.activeId(sharedPrefs()));
    }

    /** The preferences the app's own code reads, the same instance the module is given in use. */
    private SharedPreferences sharedPrefs() {
        return com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences
            .build(app, false).getSharedPreferences();
    }

    // ---- the pictures ----

    @Test
    public void aColdStartWithAStoredIdLoadsItsPictures() throws IOException {
        madeFolder(ID);
        LayeredPhotoWallpaper.remember(prefs, ID);
        LayeredPhotoWallpaper module = module(madeLoader(), LayeredPhotoPictureStore.BUDGET_BYTES);
        sync(module);
        assertNotNull(module.pictures());
        assertEquals(ID, module.pictures().id);
        assertEquals(1, changes);
        // Nothing changed: not loaded again.
        sync(module);
        assertEquals(1, loads.size());
    }

    @Test
    public void aMissingFolderClearsTheId() {
        LayeredPhotoWallpaper.remember(prefs, ID);
        LayeredPhotoWallpaper module = new LayeredPhotoWallpaper(filesDir, DIRECT, DIRECT,
            () -> changes++);
        sync(module);
        assertNull(module.pictures());
        assertEquals("", LayeredPhotoWallpaper.activeId(prefs));
        assertEquals(0, changes);
    }

    @Test
    public void aWallpaperThatIsNoLongerAPhotoClearsTheIdAndLetsGo() throws IOException {
        madeFolder(ID);
        LayeredPhotoWallpaper.remember(prefs, ID);
        LayeredPhotoWallpaper module = module(madeLoader(), LayeredPhotoPictureStore.BUDGET_BYTES);
        sync(module);
        LayeredPhotoPictures held = module.pictures();
        assertNotNull(held);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_MOTION, WallpaperMotion.shader("s1").format())
            .commit();
        sync(module);
        assertNull(module.pictures());
        assertTrue(held.background.isRecycled());
        assertEquals("", LayeredPhotoWallpaper.activeId(prefs));
    }

    @Test
    public void aWallpaperFromOutsideStopsTheLayersAndKeepsTheId() throws IOException {
        madeFolder(ID);
        LayeredPhotoWallpaper.remember(prefs, ID);
        LayeredPhotoWallpaper module = module(madeLoader(), LayeredPhotoPictureStore.BUDGET_BYTES);
        sync(module);
        module.sync(prefs, false, FRAME_W, FRAME_H, PHOTO_W, PHOTO_H, true);
        assertNull(module.pictures());
        assertEquals(ID, LayeredPhotoWallpaper.activeId(prefs));
    }

    @Test
    public void picturesOverTheBudgetLeaveThePlainPhoto() throws IOException {
        madeFolder(ID);
        LayeredPhotoWallpaper.remember(prefs, ID);
        LayeredPhotoWallpaper module = module(madeLoader(), 1024L);
        sync(module);
        assertNull(module.pictures());
        assertEquals(0, changes);
        assertEquals(ID, LayeredPhotoWallpaper.activeId(prefs));
        // Refused once: not tried again for the same wallpaper.
        sync(module);
        assertEquals(1, loads.size());
    }

    @Test
    public void aFailedLoadLeavesThePlainPhoto() throws IOException {
        madeFolder(ID);
        LayeredPhotoWallpaper.remember(prefs, ID);
        LayeredPhotoWallpaper module = module((id, dir, fw, fh, pw, ph, budget) -> {
            throw new IllegalStateException("decode");
        }, LayeredPhotoPictureStore.BUDGET_BYTES);
        sync(module);
        assertNull(module.pictures());
        assertTrue(module.settled());
        assertEquals(ID, LayeredPhotoWallpaper.activeId(prefs));
    }

    @Test
    public void aNewFrameSizeLoadsAgainAndFreesTheOld() throws IOException {
        madeFolder(ID);
        LayeredPhotoWallpaper.remember(prefs, ID);
        LayeredPhotoWallpaper module = module(madeLoader(), LayeredPhotoPictureStore.BUDGET_BYTES);
        sync(module);
        LayeredPhotoPictures first = module.pictures();
        module.sync(prefs, true, FRAME_H, FRAME_W, PHOTO_W, PHOTO_H, true);
        assertTrue(first.background.isRecycled());
        assertTrue(module.pictures().fitsFrame(FRAME_H, FRAME_W));
    }

    @Test
    public void theViewLetsGoBeforeThePixelsDo() throws IOException {
        madeFolder(ID);
        LayeredPhotoWallpaper.remember(prefs, ID);
        boolean[] recycledWhenTold = {true};
        LayeredPhotoWallpaper[] self = new LayeredPhotoWallpaper[1];
        LayeredPhotoPictures[] seen = new LayeredPhotoPictures[1];
        self[0] = new LayeredPhotoWallpaper(filesDir, DIRECT, DIRECT, () -> {
            if (self[0].pictures() != null) seen[0] = self[0].pictures();
            else recycledWhenTold[0] = seen[0].background.isRecycled();
        }, madeLoader(), new LayeredPhotoPictureStore());
        sync(self[0]);
        self[0].release();
        assertFalse(recycledWhenTold[0]);
        assertTrue(seen[0].background.isRecycled());
        assertEquals(0L, self[0].heldBytes());
    }

    @Test
    public void aLoadThatLandsAfterARelease() throws IOException {
        madeFolder(ID);
        LayeredPhotoWallpaper.remember(prefs, ID);
        List<Runnable> worker = new ArrayList<>();
        LayeredPhotoWallpaper module = new LayeredPhotoWallpaper(filesDir, worker::add, DIRECT,
            () -> changes++, madeLoader(), new LayeredPhotoPictureStore());
        sync(module);
        module.release();
        worker.get(0).run();
        assertNull(module.pictures());
        assertEquals(0, changes);
    }

    // ---- placing the layers ----

    @Test
    public void restPanIsThePanOfThePageInFront() {
        assertEquals(0f, LayeredPhotoWallpaper.restPanPx(0, 3, 600), 0f);
        assertEquals(300f, LayeredPhotoWallpaper.restPanPx(1, 3, 600), 0f);
        assertEquals(600f, LayeredPhotoWallpaper.restPanPx(2, 3, 600), 0f);
        assertEquals(WallParallax.offsetPx(1, 4, 900), LayeredPhotoWallpaper.restPanPx(1, 4, 900), 0f);
        // Nothing pans: rest everywhere.
        assertEquals(0f, LayeredPhotoWallpaper.restPanPx(1, 3, 0), 0f);
        assertEquals(0f, LayeredPhotoWallpaper.restPanPx(0, 1, 600), 0f);
    }

    @Test
    public void aSlideHandsThePolicysAnswerToTheView() throws IOException {
        madeFolder(ID);
        LayeredPhotoWallpaper.remember(prefs, ID);
        LayeredPhotoWallpaper module = module(madeLoader(), LayeredPhotoPictureStore.BUDGET_BYTES);
        sync(module);
        WallpaperBackdropView view = new WallpaperBackdropView(app);
        // A third of the way from page 1 (rest 300) back toward page 0.
        float pan = 200f;
        float rest = LayeredPhotoWallpaper.restPanPx(1, 3, 600);
        module.place(view, pan, rest, PageKind.HOME, 1080, 2400);
        LayeredPhotoLayers expected = LayeredPhotoLayers.answer(pan, rest, PageKind.HOME, 0f, 0f, 1f,
            true, 1080, 2400);
        float[] got = module.offsets();
        assertEquals(expected.subjectX, got[LayeredPhotoLayers.OUT_SUBJECT_X], 0f);
        assertEquals(expected.backgroundX, got[LayeredPhotoLayers.OUT_BACKGROUND_X], 0f);
        assertTrue(got[LayeredPhotoLayers.OUT_SUBJECT_X] != 0f);
        assertFalse(LayeredPhotoLayers.isRest(got));
    }

    @Test
    public void withAnimationsOffTheLayersRest() throws IOException {
        madeFolder(ID);
        LayeredPhotoWallpaper.remember(prefs, ID);
        LayeredPhotoWallpaper module = module(madeLoader(), LayeredPhotoPictureStore.BUDGET_BYTES);
        module.sync(prefs, true, FRAME_W, FRAME_H, PHOTO_W, PHOTO_H, false);
        module.place(new WallpaperBackdropView(app), 200f, 300f, PageKind.HOME, 1080, 2400);
        assertTrue(LayeredPhotoLayers.isRest(module.offsets()));
    }

    @Test
    public void aPlainPhotoPlacesNothing() {
        LayeredPhotoWallpaper module = module(madeLoader(), LayeredPhotoPictureStore.BUDGET_BYTES);
        sync(module);
        module.place(new WallpaperBackdropView(app), 200f, 300f, PageKind.HOME, 1080, 2400);
        float[] rest = new float[LayeredPhotoLayers.OUT_SIZE];
        LayeredPhotoLayers.writeRest(rest);
        assertArrayEquals(rest, module.offsets(), 0f);
        assertTrue(loads.isEmpty());
    }

    @Test
    public void answerIntoIsTheSameAnswer() {
        float[] out = new float[LayeredPhotoLayers.OUT_SIZE];
        LayeredPhotoLayers.answerInto(120f, 300f, PageKind.HOME, 0.3f, -0.2f, 0.5f, true, 1080, 2400, out);
        LayeredPhotoLayers a = LayeredPhotoLayers.answer(120f, 300f, PageKind.HOME, 0.3f, -0.2f, 0.5f,
            true, 1080, 2400);
        assertArrayEquals(new float[] {a.backgroundX, a.backgroundY, a.clockX, a.clockY, a.subjectX,
            a.subjectY, a.clockAlpha}, out, 0f);
        assertSame(LayeredPhotoLayers.REST, LayeredPhotoLayers.answer(120f, 300f, PageKind.HOME, 0f,
            0f, 1f, false, 1080, 2400));
    }
}
