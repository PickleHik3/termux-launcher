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
import com.termux.app.chrome.WallCanvasRecord;
import com.termux.app.wall.LayeredPhotoLayers;
import com.termux.app.wall.WallCanvas;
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
        for (String name : new String[] {LayeredStore.DEPTH_FILE,
            LayeredStore.SUBJECT_FILE, LayeredStore.BACKGROUND_FILE}) {
            Files.write(new File(dir, name).toPath(), "x".getBytes(StandardCharsets.UTF_8));
        }
        writePng(new File(dir, "photo.png"), PHOTO_W, PHOTO_H);
        LayeredStore.writeChoices(dir, new LayeredStore.Choices(LayeredStore.Front.SUBJECT,
            "ormbg", Float.NaN, false, true, 1L));
        return dir;
    }

    private static LayeredPhotoPictures pictures(String id, int frameW, int frameH) {
        Bitmap patch = Bitmap.createBitmap(30, 50, Bitmap.Config.ARGB_8888);
        Bitmap mask = Bitmap.createBitmap(15, 25, Bitmap.Config.ALPHA_8);
        return new LayeredPhotoPictures(id, patch, mask, new Matrix(),
            new Rect(10, 10, 40, 60), frameW, frameH);
    }

    private static LayeredPhotoPictures.Placement placement(int frameW, int frameH) {
        return new LayeredPhotoPictures.Placement(frameW, frameH, PHOTO_W, PHOTO_H, 0, 0, null,
            new float[] {0f, 0f, PHOTO_W, PHOTO_H});
    }

    /** A loader that makes pictures without reading the folder. */
    private LayeredPhotoWallpaper.Loader madeLoader() {
        return (id, dir, placement, budget) -> {
            loads.add(id);
            return new LayeredPhotoPictures.Load(LayeredPhotoPictures.Status.MADE,
                pictures(id, placement.frameWidth, placement.frameHeight));
        };
    }

    /** The frame's reach past the screen: the old half screen to the right, nothing else. */
    private static final int[] EXTENTS = {0, 0, 540, 0};

    private LayeredPhotoWallpaper module(LayeredPhotoWallpaper.Loader loader, long budget) {
        return new LayeredPhotoWallpaper(filesDir, DIRECT, DIRECT, () -> changes++, loader,
            new LayeredPhotoPictureStore(budget));
    }

    private void sync(LayeredPhotoWallpaper module) {
        module.sync(prefs, true, placement(FRAME_W, FRAME_H), true);
    }

    // ---- the id ----

    @Test
    public void applyingRecordsTheIdAfterThePhotoIsSet() throws IOException {
        madeFolder(ID);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "lold").commit();
        WallCanvasRecord[] seen = new WallCanvasRecord[1];
        // The real photo path clears the id as it replaces the picture; the record comes after.
        String error = LayeredPhotoWallpaper.applyNow(app, ID, (context, picture) -> {
            LayeredPhotoWallpaper.forget(sharedPrefs());
            assertEquals(LayeredPhotoWallpaper.FRAMED_FILE, picture.getName());
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeFile(picture.getPath(), o);
            seen[0] = WallCanvasRecord.read(picture, o.outWidth, o.outHeight);
            return null;
        });
        assertNull(error);
        assertNotNull("the framed picture carries its home view record", seen[0]);
        assertEquals(PHOTO_W, seen[0].photoWidth);
        assertNotNull(seen[0].source);
        assertEquals(ID, LayeredPhotoWallpaper.activeId(sharedPrefs()));
        assertFalse("the framed copy is removed once set",
            new File(app.getCacheDir(), LayeredPhotoWallpaper.FRAMED_FILE).exists());
    }

    @Test
    public void framingCutsTheDefaultCanvasWithTheLayersMarginsAndRecordsTheHomeView()
            throws IOException {
        // A wide photo, 4000 x 2000, for a 100 x 200 screen: room for every margin and reach.
        File photo = new File(filesDir, "wide.png");
        writePng(photo, 4000, 2000);
        File to = new File(filesDir, "framed.png");
        assertTrue(LayeredPhotoWallpaper.frame(photo, to, 100, 200, true));
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        android.graphics.BitmapFactory.decodeFile(to.getPath(), o);
        WallCanvasRecord record = WallCanvasRecord.read(to, o.outWidth, o.outHeight);
        assertNotNull(record);
        // Scaled so the home view is the screen's height.
        assertEquals(200f, record.home[WallCanvas.BOTTOM] - record.home[WallCanvas.TOP], 1f);
        float[] margins = new float[4];
        LayeredPhotoLayers.marginsInto(WallCanvas.STANDARD_REACH_LEFT,
            WallCanvas.STANDARD_REACH_RIGHT, margins);
        WallCanvas.Layout layout = new WallCanvas.Layout();
        WallCanvas.layout(record.pictureWidth, record.pictureHeight, record.home, 100, 200,
            LayeredPhotoLayers::marginsInto, new float[4], layout);
        assertEquals(25, layout.reach[WallCanvas.LEFT], 1);
        assertEquals(50, layout.reach[WallCanvas.RIGHT], 1);
        assertEquals(Math.round(margins[WallCanvas.TOP] * 200), layout.margin[WallCanvas.TOP], 1);
        assertTrue(layout.margin[WallCanvas.RIGHT] >= 5);
    }

    @Test
    public void framingFollowsTheHomeViewTheUserFramed() throws IOException {
        File photo = new File(filesDir, "wide.png");
        writePng(photo, 4000, 2000);
        // The framing step's whole photo and its record: a home view zoomed in at the left.
        int[] home = {800, 400, 1300, 1400};
        assertTrue(WallCanvasRecord.write(photo, new WallCanvasRecord(4000, 2000, home, 4000, 2000,
            new int[] {0, 0, 4000, 2000})));
        File dir = new File(filesDir, "made");
        assertTrue(LayeredPhotoWallpaper.keepHomeView(photo, dir));
        File to = new File(filesDir, "framed.png");
        assertTrue(LayeredPhotoWallpaper.frame(photo, to, 100, 200, true,
            new File(dir, LayeredPhotoWallpaper.HOME_VIEW_NAME)));
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        android.graphics.BitmapFactory.decodeFile(to.getPath(), o);
        WallCanvasRecord record = WallCanvasRecord.read(to, o.outWidth, o.outHeight);
        assertNotNull(record);
        assertNotNull(record.source);
        // The home view sits where it was framed: 1000 photo px tall, five per screen pixel.
        int[] canvas = record.source;
        float scale = (float) record.pictureWidth / (canvas[WallCanvas.RIGHT] - canvas[WallCanvas.LEFT]);
        assertEquals(800, canvas[WallCanvas.LEFT] + record.home[WallCanvas.LEFT] / scale, 6f);
        assertEquals(400, canvas[WallCanvas.TOP] + record.home[WallCanvas.TOP] / scale, 6f);
        assertEquals(200f, record.home[WallCanvas.BOTTOM] - record.home[WallCanvas.TOP], 1f);
        // Reach and margins around it, inside the photo.
        assertTrue(canvas[WallCanvas.LEFT] < 800 && canvas[WallCanvas.RIGHT] > 1300);
        assertTrue(canvas[WallCanvas.TOP] < 400 && canvas[WallCanvas.BOTTOM] > 1400);
        // Without the record the default framing is used.
        File other = new File(filesDir, "framed2.png");
        assertTrue(LayeredPhotoWallpaper.frame(photo, other, 100, 200, true,
            new File(filesDir, "missing")));
        android.graphics.BitmapFactory.decodeFile(other.getPath(), o);
        WallCanvasRecord plain = WallCanvasRecord.read(other, o.outWidth, o.outHeight);
        assertNotNull(plain);
        assertEquals(0, plain.source[WallCanvas.TOP]);
    }

    private static void writePng(File file, int width, int height) throws IOException {
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(file, false)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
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
        assertTrue(held.patch.isRecycled());
        assertEquals("", LayeredPhotoWallpaper.activeId(prefs));
    }

    @Test
    public void aWallpaperFromOutsideStopsTheLayersAndKeepsTheId() throws IOException {
        madeFolder(ID);
        LayeredPhotoWallpaper.remember(prefs, ID);
        LayeredPhotoWallpaper module = module(madeLoader(), LayeredPhotoPictureStore.BUDGET_BYTES);
        sync(module);
        module.sync(prefs, false, placement(FRAME_W, FRAME_H), true);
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
        LayeredPhotoWallpaper module = module((id, dir, placement, budget) -> {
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
        module.sync(prefs, true, placement(FRAME_H, FRAME_W), true);
        assertTrue(first.patch.isRecycled());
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
            else recycledWhenTold[0] = seen[0].patch.isRecycled();
        }, madeLoader(), new LayeredPhotoPictureStore());
        sync(self[0]);
        self[0].release();
        assertFalse(recycledWhenTold[0]);
        assertTrue(seen[0].patch.isRecycled());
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
    public void aSlideHandsThePolicysAnswerToTheView() throws IOException {
        madeFolder(ID);
        LayeredPhotoWallpaper.remember(prefs, ID);
        LayeredPhotoWallpaper module = module(madeLoader(), LayeredPhotoPictureStore.BUDGET_BYTES);
        sync(module);
        WallpaperBackdropView view = new WallpaperBackdropView(app);
        float pan = 200f;
        module.place(view, pan, PageKind.HOME, 1080, 2400, EXTENTS);
        LayeredPhotoLayers expected = LayeredPhotoLayers.answer(pan, PageKind.HOME, 0f, 0f, 1f,
            true, 1080, 2400);
        float[] got = module.offsets();
        assertEquals(expected.subjectX, got[LayeredPhotoLayers.OUT_SUBJECT_X], 0f);
        assertEquals(expected.backgroundX, got[LayeredPhotoLayers.OUT_BACKGROUND_X], 0f);
        assertTrue(got[LayeredPhotoLayers.OUT_SUBJECT_X] != 0f);
        assertFalse(LayeredPhotoLayers.isRest(got));
        // On the home view the layers register: rest.
        module.place(view, 0f, PageKind.HOME, 1080, 2400, EXTENTS);
        assertTrue(LayeredPhotoLayers.isRest(module.offsets()));
    }

    @Test
    public void aCanvasWithNoRoomHoldsTheLayersStill() throws IOException {
        madeFolder(ID);
        LayeredPhotoWallpaper.remember(prefs, ID);
        LayeredPhotoWallpaper module = module(madeLoader(), LayeredPhotoPictureStore.BUDGET_BYTES);
        sync(module);
        // At the row's far end of a frame with no margin past its reach.
        module.place(new WallpaperBackdropView(app), 540f, PageKind.HOME, 1080, 2400, EXTENTS);
        assertEquals(0f, module.offsets()[LayeredPhotoLayers.OUT_SUBJECT_X], 0f);
    }

    @Test
    public void withAnimationsOffTheLayersRest() throws IOException {
        madeFolder(ID);
        LayeredPhotoWallpaper.remember(prefs, ID);
        LayeredPhotoWallpaper module = module(madeLoader(), LayeredPhotoPictureStore.BUDGET_BYTES);
        module.sync(prefs, true, placement(FRAME_W, FRAME_H), false);
        module.place(new WallpaperBackdropView(app), 200f, PageKind.HOME, 1080, 2400, EXTENTS);
        assertTrue(LayeredPhotoLayers.isRest(module.offsets()));
    }

    @Test
    public void aPlainPhotoPlacesNothing() {
        LayeredPhotoWallpaper module = module(madeLoader(), LayeredPhotoPictureStore.BUDGET_BYTES);
        sync(module);
        module.place(new WallpaperBackdropView(app), 200f, PageKind.HOME, 1080, 2400, EXTENTS);
        float[] rest = new float[LayeredPhotoLayers.OUT_SIZE];
        LayeredPhotoLayers.writeRest(rest);
        assertArrayEquals(rest, module.offsets(), 0f);
        assertTrue(loads.isEmpty());
    }

    @Test
    public void answerIntoIsTheSameAnswer() {
        float[] out = new float[LayeredPhotoLayers.OUT_SIZE];
        LayeredPhotoLayers.answerInto(120f, PageKind.HOME, 0.3f, -0.2f, 0.5f, true, 1080, 2400, out);
        LayeredPhotoLayers a = LayeredPhotoLayers.answer(120f, PageKind.HOME, 0.3f, -0.2f, 0.5f,
            true, 1080, 2400);
        assertArrayEquals(new float[] {a.backgroundX, a.backgroundY, a.clockX, a.clockY, a.subjectX,
            a.subjectY, a.clockAlpha}, out, 0f);
        assertSame(LayeredPhotoLayers.REST, LayeredPhotoLayers.answer(120f, PageKind.HOME, 0f,
            0f, 1f, false, 1080, 2400));
    }
}
