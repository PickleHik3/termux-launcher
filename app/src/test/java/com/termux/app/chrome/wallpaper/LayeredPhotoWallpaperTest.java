package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.os.Build;

import com.termux.ai.LayeredStore;
import com.termux.app.chrome.WallpaperBackdropView;
import com.termux.app.chrome.FramedPicture;
import com.termux.app.chrome.HomeViewPolicy;
import com.termux.app.chrome.ManagedWallpaper;
import com.termux.app.chrome.scene.ShaderStore;
import com.termux.app.chrome.scene.WallpaperMotion;
import com.termux.app.page.PageKind;
import com.termux.app.chrome.WallCanvasRecord;
import com.termux.app.chrome.WallCanvasRefit;
import com.termux.app.wall.LayeredPhotoLayers;
import com.termux.app.wall.WallCanvas;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import org.junit.Before;
import org.junit.Test;
import androidx.annotation.NonNull;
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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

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
        String error = LayeredPhotoWallpaper.applyNow(app, ID, (context, picture, recentAs) -> {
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
    public void homeReadDuringTheSetKeepsTheLayeredHomeViewAsFramed() throws Exception {
        madeFolder(ID);
        File exact = new File(filesDir, "exact.png");
        ExecutorService worker = Executors.newSingleThreadExecutor();
        WallCanvasRefit refit = new WallCanvasRefit(worker);
        int[] portrait = ManagedWallpaper.portraitSize(app);
        int[] size = new int[2];
        WallCanvasRecord[] landed = new WallCanvasRecord[1];
        // The Workspaces are below Home: a plain photo is re-fitted to the reach below, a Layered
        // photo never is. Home reads the new picture as soon as it lands, before the set returns.
        assertNull(LayeredPhotoWallpaper.applyNow(app, ID, (context, framed, recentAs) -> {
            LayeredPhotoWallpaper.forget(sharedPrefs());
            try {
                FramedPicture.copy(framed, exact);
            } catch (IOException e) {
                return "wallpaper_failed";
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(exact.getPath(), o);
            size[0] = o.outWidth;
            size[1] = o.outHeight;
            landed[0] = WallCanvasRecord.read(exact, size[0], size[1]);
            assertNotSame("a plain photo framed so would be re-fitted", landed[0],
                HomeViewPolicy.shown(
                    HomeViewPolicy.Kind.PLAIN_PHOTO, true, landed[0],
                    size[0], size[1], portrait[0], portrait[1], new float[4]));
            refit.request(exact, size[0], size[1], landed[0],
                () -> HomeViewPolicy.kindOf(
                    !LayeredPhotoWallpaper.activeId(sharedPrefs()).isEmpty(), false),
                true, portrait[0], portrait[1], new float[4], () -> { });
            return null;
        }));
        worker.shutdown();
        assertTrue(worker.awaitTermination(5, TimeUnit.SECONDS));
        assertNotNull(landed[0]);
        WallCanvasRecord now = WallCanvasRecord.read(exact, size[0], size[1]);
        assertNotNull(now);
        assertEquals("the home view stays where the Layered cut put it", landed[0].format(),
            now.format());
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
        assertTrue(dir.mkdirs());
        com.termux.app.chrome.FramedPicture.carryFraming(photo, new File(dir, LayeredPhotoWallpaper.HOME_VIEW_NAME));
        assertTrue(WallCanvasRecord.fileFor(new File(dir, LayeredPhotoWallpaper.HOME_VIEW_NAME)).isFile());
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
        java.io.File choices = new java.io.File(com.termux.ai.LayeredStore.dir(app, ID),
            com.termux.ai.LayeredStore.CHOICES_FILE);
        assertTrue(choices.setLastModified(1_000_000L));
        assertNull(LayeredPhotoWallpaper.applyNow(app, ID, (context, photo, recentAs) -> null));
        assertEquals(WallpaperMotion.Kind.PHOTO, ShaderStore.readMotion(sharedPrefs()).kind);
        assertEquals(ID, LayeredPhotoWallpaper.activeId(sharedPrefs()));
        assertTrue("it is the one set last: a photo chosen again takes these layers back",
            choices.lastModified() > 1_000_000L);
    }

    @Test
    public void aFailedSetRecordsNothing() throws IOException {
        madeFolder(ID);
        assertEquals("wallpaper_failed",
            LayeredPhotoWallpaper.applyNow(app, ID, (context, photo, recentAs) -> "wallpaper_failed"));
        assertEquals("", LayeredPhotoWallpaper.activeId(sharedPrefs()));
    }

    @Test
    public void onlyAMadeLayeredPhotoCanBeApplied() throws IOException {
        LayeredPhotoWallpaper.PhotoSetter never = (context, photo, recentAs) -> {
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
            () -> changes++, LayeredPhotoPictures::load, new LayeredPhotoPictureStore());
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
    public void sameIdAskedAgainKeepsTheEpochAndLeavingClearsVisitBytes() throws IOException {
        madeFolder(ID);
        LayeredPhotoWallpaper module = new LayeredPhotoWallpaper(filesDir, DIRECT, DIRECT,
            () -> changes++, madeLoader(), new LayeredPhotoPictureStore());
        module.setPreview(ID, false);
        int epoch = LayeredPhotoWallpaper.previewEpoch();
        module.setPreview(ID, true);
        assertEquals("a re-assert is not a new preview", epoch, LayeredPhotoWallpaper.previewEpoch());
        module.setPreview("other", false);
        assertTrue("another photo is", LayeredPhotoWallpaper.previewEpoch() != epoch);
        module.setVisitBytes(1000L);
        assertEquals(1000L, module.frontBytes());
        module.setPreview(null, false);
        assertEquals("a visit that is over holds nothing", 0L, module.frontBytes());
    }

    @Test
    public void staleSyncDoesNotSetDrawnFront() throws IOException {
        madeFolder(ID);
        LayeredPhotoWallpaper.remember(prefs, ID);
        List<Runnable> worker = new ArrayList<>();
        LayeredPhotoWallpaper module = new LayeredPhotoWallpaper(filesDir, worker::add, DIRECT,
            () -> changes++, madeLoader(), new LayeredPhotoPictureStore());
        module.setFrontLoader((id, dir, placement, budget, front) -> new LayeredPhotoPictures.Load(
            LayeredPhotoPictures.Status.MADE, pictures(id, placement.frameWidth, placement.frameHeight)));
        byte[] plane = new byte[16 * 16];
        java.util.Arrays.fill(plane, (byte) 255);
        LayeredPhotoPictures.Front older = LayeredPhotoPictures.Front.of(plane, 16, 16);
        LayeredPhotoPictures.Front newer = LayeredPhotoPictures.Front.of(plane, 16, 16);
        module.setPreview(ID, false);
        module.setPreviewFront(older);
        sync(module);
        // A newer front is asked for while the sync that took the older one is still on the worker.
        module.setPreviewFront(newer);
        assertEquals(2, worker.size());
        worker.get(0).run();
        assertFalse("the stale sync does not say the pictures stand on its front", module.frontActive());
        worker.get(1).run();
        assertTrue(module.frontActive());
        assertSame(newer, module.previewFront());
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

    // ---- glass's shared frame (#473) ----

    /** The activity's side of the re-cut: a recording sink, a hand-run clock and rest. */
    private static final class FakeGlass implements LayeredPhotoWallpaper.GlassHost,
        com.termux.app.chrome.CompositionSink {
        final List<String> calls = new ArrayList<>();
        final List<Long> wanted = new ArrayList<>();
        final List<Runnable> posted = new ArrayList<>();
        boolean atRest = true;
        long now;

        @Override public com.termux.app.chrome.CompositionSink glassFrame() {
            return this;
        }

        @Override public boolean rowAtRest() {
            return atRest;
        }

        @Override public void postDelayed(Runnable check, long delayMs) {
            posted.add(check);
        }

        @Override public void cancel(Runnable check) {
            posted.remove(check);
        }

        @Override public long uptimeMs() {
            return now;
        }

        @Override public void holdComposition() {
            calls.add("hold");
        }

        @Override public void layersChanged() {
        }

        @Override public void glide(long now) {
        }

        @Override public void wantComposition(long key,
                                              com.termux.app.chrome.WallpaperBlurCache.Composer composer) {
            calls.add("want");
            wanted.add(key);
            assertEquals(key == com.termux.app.wall.LayeredGlassFrame.FLAT, composer == null);
        }

        /** The pan stood still long enough: the posted check runs. */
        void quiet() {
            now += LayeredPhotoWallpaper.REST_CHECK_QUIET_MS;
            List<Runnable> due = new ArrayList<>(posted);
            posted.clear();
            for (Runnable check : due) check.run();
        }

        long lastWanted() {
            return wanted.get(wanted.size() - 1);
        }
    }

    private LayeredPhotoWallpaper layeredWithGlass(FakeGlass glass) throws IOException {
        madeFolder(ID);
        LayeredPhotoWallpaper.remember(prefs, ID);
        LayeredPhotoWallpaper module = module(madeLoader(), LayeredPhotoPictureStore.BUDGET_BYTES);
        sync(module);
        module.setGlassHost(glass);
        return module;
    }

    @Test
    public void glassIsCutFromTheSameOffsetsTheWallpapersViewDraws() throws IOException {
        FakeGlass glass = new FakeGlass();
        LayeredPhotoWallpaper module = layeredWithGlass(glass);
        WallpaperBackdropView view = new WallpaperBackdropView(app);
        int[] extents = {0, 0, 1000, 0};
        // A slide to Home page 2 and its last frame.
        module.place(view, 120f, PageKind.HOME, 1080, 2400, extents);
        module.place(view, 270f, PageKind.HOME, 1080, 2400, extents);
        assertEquals("one hold for the whole slide", java.util.Arrays.asList("hold"), glass.calls);
        glass.quiet();

        assertEquals(java.util.Arrays.asList("hold", "want"), glass.calls);
        long key = glass.lastWanted();
        float[] drawn = new float[LayeredPhotoLayers.OUT_SIZE];
        LayeredPhotoLayers.writeRest(drawn);
        view.copyLayerOffsets(drawn);
        assertEquals("parity: glass's key is the view's answer",
            com.termux.app.wall.LayeredGlassFrame.keyFor(drawn, true), key);
        assertEquals(Math.round(drawn[LayeredPhotoLayers.OUT_SUBJECT_X]),
            com.termux.app.wall.LayeredGlassFrame.subjectX(key));
        assertTrue(com.termux.app.wall.LayeredGlassFrame.subjectX(key) != 0);
        assertEquals(key, module.toldGlassKey());
    }

    @Test
    public void backOnHomePageOneGlassGoesBackToThePhoto() throws IOException {
        FakeGlass glass = new FakeGlass();
        LayeredPhotoWallpaper module = layeredWithGlass(glass);
        WallpaperBackdropView view = new WallpaperBackdropView(app);
        int[] extents = {0, 0, 1000, 0};
        module.place(view, 270f, PageKind.HOME, 1080, 2400, extents);
        glass.quiet();
        module.place(view, 100f, PageKind.HOME, 1080, 2400, extents);
        module.place(view, 0f, PageKind.HOME, 1080, 2400, extents);
        glass.quiet();

        assertEquals(java.util.Arrays.asList("hold", "want", "hold", "want"), glass.calls);
        assertEquals(com.termux.app.wall.LayeredGlassFrame.FLAT, glass.lastWanted());
    }

    @Test
    public void aRowThatDoesNotRestYetIsAskedAgainOnItsNextMove() throws IOException {
        FakeGlass glass = new FakeGlass();
        LayeredPhotoWallpaper module = layeredWithGlass(glass);
        WallpaperBackdropView view = new WallpaperBackdropView(app);
        int[] extents = {0, 0, 1000, 0};
        glass.atRest = false;
        module.place(view, 200f, PageKind.HOME, 1080, 2400, extents);
        glass.quiet();
        assertEquals("a finger holds the page: glass stays held", java.util.Arrays.asList("hold"), glass.calls);
        assertTrue("and nothing polls", glass.posted.isEmpty());

        glass.atRest = true;
        module.place(view, 270f, PageKind.HOME, 1080, 2400, extents);
        assertEquals("still one hold", java.util.Arrays.asList("hold"), glass.calls);
        glass.quiet();
        assertEquals(java.util.Arrays.asList("hold", "want"), glass.calls);
    }

    @Test
    public void aCheckThatComesEarlyWaitsForThePanToStandStill() throws IOException {
        FakeGlass glass = new FakeGlass();
        LayeredPhotoWallpaper module = layeredWithGlass(glass);
        WallpaperBackdropView view = new WallpaperBackdropView(app);
        int[] extents = {0, 0, 1000, 0};
        module.place(view, 200f, PageKind.HOME, 1080, 2400, extents);
        glass.now += LayeredPhotoWallpaper.REST_CHECK_QUIET_MS - 1;
        module.place(view, 270f, PageKind.HOME, 1080, 2400, extents);
        // The first check runs as posted, a hair after the last move: it posts itself again.
        Runnable check = glass.posted.remove(0);
        check.run();
        assertEquals(java.util.Arrays.asList("hold"), glass.calls);
        assertEquals(1, glass.posted.size());
        glass.quiet();
        assertEquals(java.util.Arrays.asList("hold", "want"), glass.calls);
    }

    @Test
    public void withAnimationsOffGlassIsNeverHeldOrCut() throws IOException {
        FakeGlass glass = new FakeGlass();
        madeFolder(ID);
        LayeredPhotoWallpaper.remember(prefs, ID);
        LayeredPhotoWallpaper module = module(madeLoader(), LayeredPhotoPictureStore.BUDGET_BYTES);
        module.sync(prefs, true, placement(FRAME_W, FRAME_H), false);
        module.setGlassHost(glass);
        module.place(new WallpaperBackdropView(app), 270f, PageKind.HOME, 1080, 2400,
            new int[] {0, 0, 1000, 0});
        assertTrue(glass.calls.isEmpty());
        assertTrue(glass.posted.isEmpty());
    }

    @Test
    public void aPlainPhotoNeverTouchesGlass() {
        FakeGlass glass = new FakeGlass();
        LayeredPhotoWallpaper module = module(madeLoader(), LayeredPhotoPictureStore.BUDGET_BYTES);
        sync(module);
        module.setGlassHost(glass);
        module.place(new WallpaperBackdropView(app), 270f, PageKind.HOME, 1080, 2400,
            new int[] {0, 0, 1000, 0});
        module.release();
        assertTrue(glass.calls.isEmpty());
    }

    @Test
    public void lettingThePicturesGoPutsGlassBackOnThePhoto() throws IOException {
        FakeGlass glass = new FakeGlass();
        LayeredPhotoWallpaper module = layeredWithGlass(glass);
        module.place(new WallpaperBackdropView(app), 270f, PageKind.HOME, 1080, 2400,
            new int[] {0, 0, 1000, 0});
        glass.quiet();
        module.release();
        assertEquals(java.util.Arrays.asList("hold", "want", "want"), glass.calls);
        assertEquals(com.termux.app.wall.LayeredGlassFrame.FLAT, glass.lastWanted());
    }

    // ---- the widget behind the subject (ADR 0064) ----

    private static final BehindWidget WIDGET = BehindWidget.builtin("clock",
        java.util.Collections.<String, String>emptyMap(), 0.5f, 0.3f, 0.6f, 0.5f);

    /** A stage, unattached, that hosts a plain view for any widget and records it on demand. */
    private BehindLayer stage() {
        return new BehindLayer(new android.widget.FrameLayout(app), new BehindLayer.Widgets() {
            @Override public android.view.View viewFor(@NonNull BehindWidget widget, int widthPx, int heightPx) {
                return new android.view.View(app);
            }

            @Override public void released(@NonNull BehindWidget widget) { }
        });
    }

    private LayeredPhotoWallpaper behindModule(FakeGlass glass, LayeredPhotoWallpaper.Loader loader,
                                               long[] wall, BehindLayer stage) throws IOException {
        madeFolder(ID);
        assertTrue(DepthLookStore.write(prefs, DepthLook.FIRST.withBehind(WIDGET)));
        LayeredPhotoWallpaper.remember(prefs, ID);
        LayeredPhotoWallpaper module = module(loader, LayeredPhotoPictureStore.BUDGET_BYTES);
        module.mWallClock = () -> wall[0];
        if (stage != null) module.setBehindStage(stage);
        sync(module);
        module.setGlassHost(glass);
        return module;
    }

    /**
     * The empty Home page's hint asks whether a widget stands behind, not whether it is drawn: on
     * an unlock the wallpaper can be reloading, and a hint let through for that gap showed
     * "Long-press to add widgets" on a black Home before the widget came in.
     */
    @Test
    public void theBehindSettingHoldsWhileTheWallpaperReloads() throws IOException {
        madeFolder(ID);
        assertTrue(DepthLookStore.write(prefs, DepthLook.FIRST.withBehind(WIDGET)));
        LayeredPhotoWallpaper.remember(prefs, ID);
        List<Runnable> worker = new ArrayList<>();
        LayeredPhotoWallpaper module = new LayeredPhotoWallpaper(filesDir, worker::add, DIRECT,
            () -> changes++, madeLoader(), new LayeredPhotoPictureStore(LayeredPhotoPictureStore.BUDGET_BYTES));
        sync(module);
        worker.remove(0).run();
        assertNotNull(module.behind());
        assertTrue(module.behindSet());
        module.release();
        assertTrue("a release lets go of pixels, not of the setting", module.behindSet());
        sync(module);
        assertNull("the reload has not landed", module.behind());
        assertTrue("while the reload runs", module.behindSet());
    }

    /**
     * A widget put behind in the editor: Done keeps the preview up until the commit is written,
     * then ends it and reloads the stored photo. The setting is the preview's from then on, so the
     * hint does not come through while that reload runs.
     */
    @Test
    public void aWidgetPutBehindInTheEditorHoldsThroughTheReloadAfterDone() throws IOException {
        madeFolder(ID);
        assertTrue(DepthLookStore.write(prefs, DepthLook.FIRST.withBehind(null)));
        LayeredPhotoWallpaper.remember(prefs, ID);
        List<Runnable> worker = new ArrayList<>();
        LayeredPhotoWallpaper module = new LayeredPhotoWallpaper(filesDir, worker::add, DIRECT,
            () -> changes++, madeLoader(), new LayeredPhotoPictureStore(LayeredPhotoPictureStore.BUDGET_BYTES));
        sync(module);
        worker.remove(0).run();
        assertFalse(module.behindSet());

        module.setPreview(ID, false);
        sync(module);
        worker.remove(0).run();
        module.setBehindPreview(WIDGET);
        assertTrue("the preview draws the widget", module.behindSet());

        assertTrue(DepthLookStore.write(prefs, DepthLook.FIRST.withBehind(WIDGET)));
        LayeredPhotoWallpaper.endPreviewAfter(LayeredPhotoWallpaper.previewEpoch());
        assertFalse(module.previewing());
        assertEquals("the stored photo reloads", 1, worker.size());
        assertTrue("before the reload lands", module.behindSet());
        worker.remove(0).run();
        assertTrue(module.behindSet());
    }

    @Test
    public void noBehindSettingWithNothingThereOrAnotherWallpaperOnScreen() throws IOException {
        madeFolder(ID);
        assertTrue(DepthLookStore.write(prefs, DepthLook.FIRST.withBehind(WIDGET)));
        LayeredPhotoWallpaper.remember(prefs, ID);
        LayeredPhotoWallpaper module = module(madeLoader(), LayeredPhotoPictureStore.BUDGET_BYTES);
        sync(module);
        assertTrue(module.behindSet());
        module.sync(prefs, false, placement(FRAME_W, FRAME_H), true);
        assertFalse("a wallpaper set elsewhere shows no widget", module.behindSet());

        LayeredPhotoWallpaper none = module(madeLoader(), LayeredPhotoPictureStore.BUDGET_BYTES);
        assertTrue(DepthLookStore.write(prefs, DepthLook.FIRST.withBehind(null)));
        sync(none);
        assertNull(none.behind());
        assertFalse(none.behindSet());
    }

    @Test
    public void everyLoadThatIsNotGoneKeepsTheWidget() throws IOException {
        for (LayeredPhotoPictures.Status status : new LayeredPhotoPictures.Status[] {
            LayeredPhotoPictures.Status.OVER_BUDGET, LayeredPhotoPictures.Status.FAILED,
            LayeredPhotoPictures.Status.UNREGISTERED, LayeredPhotoPictures.Status.NO_SUBJECT}) {
            madeFolder(ID);
            assertTrue(DepthLookStore.write(prefs, DepthLook.FIRST.withBehind(WIDGET)));
            LayeredPhotoWallpaper.remember(prefs, ID);
            LayeredPhotoWallpaper module = module((id, d, placement, budget) ->
                new LayeredPhotoPictures.Load(status, null), LayeredPhotoPictureStore.BUDGET_BYTES);
            sync(module);
            assertNotNull(status + " keeps the widget", module.behind());
            assertTrue(module.drawsLayers());
            module.release();
        }
    }

    @Test
    public void anOldLayeredPhotoHasNothingBehindAndNothingTicks() throws IOException {
        FakeGlass glass = new FakeGlass();
        LayeredPhotoWallpaper module = layeredWithGlass(glass);
        assertNull(module.behind());
        module.setInFront(true);
        assertFalse(module.ticking());
        assertTrue("nothing is remade", glass.calls.isEmpty());
        assertTrue(glass.posted.isEmpty());
    }

    @Test
    public void glassTakesTheWidgetAtOnceAndANewPictureAtTheMinuteOnlyInFront() throws IOException {
        FakeGlass glass = new FakeGlass();
        long[] wall = {10 * 60_000L + 5_000L};
        BehindLayer stage = stage();
        LayeredPhotoWallpaper module = behindModule(glass, madeLoader(), wall, stage);
        assertNotNull(module.behind());
        assertFalse("nothing changed: no tick", module.ticking());

        module.setInFront(true);
        // In front, glass is asked for the frame with the widget in it, on Home page 1.
        long first = glass.lastWanted();
        assertTrue(com.termux.app.wall.LayeredGlassFrame.hasBehind(first));
        assertEquals(0, com.termux.app.wall.LayeredGlassFrame.subjectX(first));
        assertFalse("a widget that does not change costs nothing", module.ticking());

        stage.recordNow();
        assertTrue("a new picture waits for the minute", module.ticking());
        assertEquals("not cut again before then", first, glass.lastWanted());
        module.onRecutTick();
        assertTrue(com.termux.app.wall.LayeredGlassFrame.isStale(first, glass.lastWanted()));
        assertFalse(module.ticking());

        module.setInFront(false);
        stage.recordNow();
        assertFalse("behind: no tick", module.ticking());
        long behind = glass.lastWanted();
        module.setInFront(true);
        assertTrue("coming to the front catches glass up at once",
            com.termux.app.wall.LayeredGlassFrame.isStale(behind, glass.lastWanted()));
    }

    @Test
    public void whileTheRowMovesANewPictureAsksNothingAndTheRestNamesIt() throws IOException {
        FakeGlass glass = new FakeGlass();
        BehindLayer stage = stage();
        LayeredPhotoWallpaper module = behindModule(glass, madeLoader(), new long[] {600_000L}, stage);
        module.setInFront(true);
        int asked = glass.wanted.size();
        WallpaperBackdropView view = new WallpaperBackdropView(app);
        module.place(view, 270f, PageKind.HOME, 1080, 2400, new int[] {0, 0, 1000, 0});
        stage.recordNow();
        module.onRecutTick();
        assertEquals(asked, glass.wanted.size());
        long beforeRest = glass.wanted.get(glass.wanted.size() - 1);
        glass.quiet();
        assertTrue(com.termux.app.wall.LayeredGlassFrame.hasBehind(glass.lastWanted()));
        assertTrue("the rest names the newest picture", com.termux.app.wall.LayeredGlassFrame.behindStamp(beforeRest)
            != com.termux.app.wall.LayeredGlassFrame.behindStamp(glass.lastWanted()));
    }

    @Test
    public void withAnEmptyMaskTheWidgetStillDrawsOnTop() throws IOException {
        FakeGlass glass = new FakeGlass();
        LayeredPhotoWallpaper module = behindModule(glass, (id, dir, placement, budget) ->
            new LayeredPhotoPictures.Load(LayeredPhotoPictures.Status.NO_SUBJECT, null), new long[] {600_000L},
            stage());
        assertNull(module.pictures());
        assertNotNull(module.behind());
        assertTrue(module.drawsLayers());
        WallpaperBackdropView view = new WallpaperBackdropView(app);
        module.dress(view);
        assertSame(module.behind(), view.behindScene());
        assertNull(view.layeredPictures());
    }

    @Test
    public void releasingLetsTheWidgetGoAndStopsTheTick() throws IOException {
        FakeGlass glass = new FakeGlass();
        BehindLayer stage = stage();
        LayeredPhotoWallpaper module = behindModule(glass, madeLoader(), new long[] {600_000L}, stage);
        module.setInFront(true);
        stage.recordNow();
        assertTrue(module.ticking());
        module.release();
        assertNull(module.behind());
        assertFalse(module.ticking());
        assertTrue("the tick is taken back", glass.posted.isEmpty());
        assertEquals(com.termux.app.wall.LayeredGlassFrame.FLAT, glass.lastWanted());
    }

    /** A reload lets go of the pictures, not the widget: only the photo leaving lets the widget go. */
    @Test
    public void aReloadKeepsTheWidgetHostedAndLeavingLetsItGo() throws IOException {
        int[] released = {0};
        BehindLayer stage = new BehindLayer(new android.widget.FrameLayout(app), new BehindLayer.Widgets() {
            @Override public android.view.View viewFor(@NonNull BehindWidget widget, int widthPx, int heightPx) {
                return new android.view.View(app);
            }

            @Override public void released(@NonNull BehindWidget widget) { released[0]++; }
        });
        LayeredPhotoWallpaper module = behindModule(new FakeGlass(), madeLoader(), new long[] {600_000L}, stage);
        module.release();
        // The activity dresses the backdrop after every sync, before the reload answers.
        module.dress(new com.termux.app.chrome.WallpaperBackdropView(app));
        assertEquals("a reload keeps the widget hosted", 0, released[0]);
        sync(module);
        assertEquals("the reload landed on the same widget", 0, released[0]);
        module.leave();
        assertEquals("the photo leaving lets it go", 1, released[0]);
    }

    @Test
    public void theWidgetSitsInTheHomeViewThePlacementNames() {
        LayeredPhotoPictures.Placement placement = new LayeredPhotoPictures.Placement(1620, 2412, PHOTO_W,
            PHOTO_H, 0, 0, null, new float[] {0f, 0f, PHOTO_W, PHOTO_H}, new int[] {0, 0, 1080, 2412});
        float[] box = new float[com.termux.app.wall.BehindBox.BOX_SIZE];
        BehindScene.of(WIDGET, placement).boxInto(0f, 0f, 1f, 1f, box);
        // Centred on Home page 1's screen, not on the wider frame.
        assertEquals(540f, (box[0] + box[2]) / 2f, 1e-2f);
        // No record of the home view: the whole frame stands in.
        BehindScene.of(WIDGET, placement(FRAME_W, FRAME_H)).boxInto(0f, 0f, 1f, 1f, box);
        assertEquals(FRAME_W / 2f, (box[0] + box[2]) / 2f, 1e-2f);
    }

    @Test
    public void answerIntoIsTheSameAnswer() {
        float[] out = new float[LayeredPhotoLayers.OUT_SIZE];
        LayeredPhotoLayers.answerInto(120f, PageKind.HOME, 0.3f, -0.2f, 0.5f, true, 1080, 2400, out);
        LayeredPhotoLayers a = LayeredPhotoLayers.answer(120f, PageKind.HOME, 0.3f, -0.2f, 0.5f,
            true, 1080, 2400);
        assertArrayEquals(new float[] {a.backgroundX, a.backgroundY, a.behindX, a.behindY, a.subjectX,
            a.subjectY, a.behindAlpha}, java.util.Arrays.copyOf(out, LayeredPhotoLayers.OUT_BEHIND_ALPHA + 1), 0f);
        assertSame(LayeredPhotoLayers.REST, LayeredPhotoLayers.answer(120f, PageKind.HOME, 0f,
            0f, 1f, false, 1080, 2400));
    }

    // ---- Parallax: the rig, its weight and its switch ----

    /** Display frames the test steps by hand: each pump runs what was posted, one frame later. */
    private static final class ManualFrames implements LayeredPhotoWallpaper.Frames {
        final List<Runnable> posted = new ArrayList<>();
        long nanos = 1_000_000_000L;

        @Override public long nowNanos() {
            return nanos;
        }

        @Override public void post(@NonNull Runnable step) {
            posted.add(step);
        }

        /** One frame; false when nothing was posted. */
        boolean pump() {
            if (posted.isEmpty()) return false;
            List<Runnable> now = new ArrayList<>(posted);
            posted.clear();
            nanos += 16_000_000L;
            for (Runnable step : now) step.run();
            return true;
        }

        int pumpToRest(int max) {
            int frames = 0;
            while (frames < max && pump()) frames++;
            return frames;
        }
    }

    /** A Layered photo with Parallax on, placed on Home page 1 in front, its frames stepped by hand. */
    private LayeredPhotoWallpaper tiltingModule(ManualFrames frames) throws IOException {
        madeFolder(ID);
        LayeredPhotoWallpaper.remember(prefs, ID);
        LayeredPhotoWallpaper module = module(madeLoader(), LayeredPhotoPictureStore.BUDGET_BYTES);
        module.setFrames(frames);
        sync(module);
        module.setInFront(true);
        module.setPageKind(PageKind.HOME);
        module.setTilt(true);
        WallpaperBackdropView view = new WallpaperBackdropView(app);
        module.dress(view);
        // Room past the screen on every side, so nothing holds the rig.
        module.place(view, 0f, PageKind.HOME, 1080, 2400, new int[] {120, 120, 600, 120});
        return module;
    }

    /** The layers follow a tilt over frames, all one way, the subject most and the widget behind between. */
    @Test
    public void aTiltCarriesEveryLayerWithWeight() throws IOException {
        ManualFrames frames = new ManualFrames();
        LayeredPhotoWallpaper module = tiltingModule(frames);
        assertTrue(LayeredPhotoLayers.isRest(module.offsets()));
        module.tiltSink().onTilt(1f, 0f);
        assertTrue("one frame asked for", frames.pump());
        float first = module.tiltNow()[0];
        assertTrue("the first frame moves a little: " + first, first > 0f && first < 0.2f);
        int count = frames.pumpToRest(400);
        assertTrue("then it rests, asking for no more frames: " + count, count < 120 && frames.posted.isEmpty());
        assertEquals(1f, module.tiltNow()[0], 0f);
        float[] at = module.offsets();
        float subject = at[LayeredPhotoLayers.OUT_SUBJECT_X];
        float clock = at[LayeredPhotoLayers.OUT_BEHIND_X];
        float background = at[LayeredPhotoLayers.OUT_BACKGROUND_X];
        assertTrue(subject > clock && clock > background && background > 0f);
        assertEquals("at the photo's strength",
            LayeredPhotoLayers.answer(0f, PageKind.HOME, 1f, 0f, module.strength(), 1f, true, 1080, 2400).subjectX,
            subject, 1e-3f);
    }

    /** Switched off, the layers glide home and stay there: a reading on its way moves nothing (pong 2026-12-14). */
    @Test
    public void switchedOffTheLayersGoHomeAndStay() throws IOException {
        ManualFrames frames = new ManualFrames();
        LayeredPhotoWallpaper module = tiltingModule(frames);
        module.tiltSink().onTilt(1f, 1f);
        frames.pumpToRest(400);
        assertFalse(LayeredPhotoLayers.isRest(module.offsets()));

        module.setTilt(false);
        assertTrue("they glide, not jump", frames.pump());
        assertFalse(LayeredPhotoLayers.isRest(module.offsets()));
        frames.pumpToRest(400);
        assertTrue("home", LayeredPhotoLayers.isRest(module.offsets()));

        module.tiltSink().onTilt(-1f, 1f);
        assertTrue("a late reading asks for no frame", frames.posted.isEmpty());
        assertTrue("and moves no layer", LayeredPhotoLayers.isRest(module.offsets()));
    }

    /** Off Home page 1 the layers go home at once, and readings move nothing there. */
    @Test
    public void anotherPageStillsTheRig() throws IOException {
        ManualFrames frames = new ManualFrames();
        LayeredPhotoWallpaper module = tiltingModule(frames);
        module.tiltSink().onTilt(1f, 0f);
        frames.pumpToRest(400);
        module.setPageKind(PageKind.TERMINAL);
        assertEquals(0f, module.tiltNow()[0], 0f);
        module.tiltSink().onTilt(1f, 0f);
        assertTrue(frames.posted.isEmpty());
    }

    @Test
    public void theStrengthScalesWhereTheLayersStand() throws IOException {
        ManualFrames frames = new ManualFrames();
        LayeredPhotoWallpaper module = tiltingModule(frames);
        module.tiltSink().onTilt(1f, 0f);
        frames.pumpToRest(400);
        module.setStrength(1f);
        float full = module.offsets()[LayeredPhotoLayers.OUT_SUBJECT_X];
        module.setStrength(0.5f);
        assertEquals(full / 2f, module.offsets()[LayeredPhotoLayers.OUT_SUBJECT_X], 1e-3f);
        module.setStrength(Float.NaN);
        assertEquals(DepthLook.DEFAULT_STRENGTH, module.strength(), 0f);
    }

    /** A preview's strength is the draft's, read as it stands when the load lands. */
    @Test
    public void aPreviewPlacesTheDraftsStrength() throws IOException {
        madeFolder(ID);
        LayeredPhotoWallpaper module = module(madeLoader(), LayeredPhotoPictureStore.BUDGET_BYTES);
        module.setPreview(ID, true, 0.9f);
        sync(module);
        assertEquals(0.9f, module.strength(), 0f);
        module.setPreview(ID, true, 0.3f);
        assertEquals("the same photo again takes the new strength at once", 0.3f, module.strength(), 0f);
    }

    // ---- the unlock entrance and the lock screen option (#472) ----

    private static final class FakeEntrance implements LayeredPhotoWallpaper.Entrance {
        int starts;
        boolean running;

        @Override public void start() {
            starts++;
            running = true;
        }

        @Override public void stop() {
            running = false;
        }

        @Override public boolean running() {
            return running;
        }
    }

    private LayeredPhotoWallpaper entranceModule(FakeEntrance entrance) throws IOException {
        FakeGlass glass = new FakeGlass();
        LayeredPhotoWallpaper module = layeredWithGlass(glass);
        module.setEntranceForTest(entrance);
        return module;
    }

    @Test
    public void anUnlockInFrontPlaysTheEntranceOnce() throws IOException {
        FakeEntrance entrance = new FakeEntrance();
        LayeredPhotoWallpaper module = entranceModule(entrance);
        module.setInFront(true);
        module.onUnlock();
        assertEquals(1, entrance.starts);
        module.setInFront(false);
        module.setInFront(true);
        assertEquals("coming forward from an app plays nothing", 1, entrance.starts);
    }

    @Test
    public void anUnlockSentTwiceForOneUnlockPlaysTheEntranceOnce() throws IOException {
        // Pong (Android 16) sends ACTION_USER_PRESENT twice for one unlock, ~440 ms apart: the
        // second must neither restart the entrance nor cut the running one short.
        FakeEntrance entrance = new FakeEntrance();
        LayeredPhotoWallpaper module = entranceModule(entrance);
        module.setInFront(true);
        module.onUnlock();
        module.onEntranceProgress(0.6f);
        module.onUnlock();
        assertEquals(1, entrance.starts);
        assertTrue("the first entrance runs on", module.entranceRunning());
        assertTrue(entrance.running);
    }

    @Test
    public void anUnlockSplitAcrossTheResumePlaysOnce() throws IOException {
        // The first of the pair can land before the launcher is back in front: it is ignored
        // there, and the second, in front, plays the one entrance.
        FakeEntrance entrance = new FakeEntrance();
        LayeredPhotoWallpaper module = entranceModule(entrance);
        module.onUnlock();
        module.setInFront(true);
        module.onUnlock();
        assertEquals(1, entrance.starts);
        assertTrue("the one entrance runs", entrance.running);
    }

    @Test
    public void theNextUnlockAfterGoingBehindPlaysAgain() throws IOException {
        FakeEntrance entrance = new FakeEntrance();
        LayeredPhotoWallpaper module = entranceModule(entrance);
        module.setInFront(true);
        module.onUnlock();
        module.onEntranceProgress(1f);
        entrance.running = false;
        module.setInFront(false);
        module.setInFront(true);
        module.onUnlock();
        assertEquals(2, entrance.starts);
    }

    @Test
    public void anUnlockThatLandedInAnotherAppPlaysNothingNowOrLater() throws IOException {
        FakeEntrance entrance = new FakeEntrance();
        LayeredPhotoWallpaper module = entranceModule(entrance);
        module.onUnlock();
        module.setInFront(true);
        assertEquals(0, entrance.starts);
    }

    @Test
    public void withAnimationsOffTheClockIsJustShown() throws IOException {
        FakeEntrance entrance = new FakeEntrance();
        LayeredPhotoWallpaper module = entranceModule(entrance);
        module.sync(prefs, true, placement(FRAME_W, FRAME_H), false);
        module.setInFront(true);
        module.onUnlock();
        assertEquals(0, entrance.starts);
    }

    @Test
    public void theEntranceDrawsPartedThenEndsOnTheRestWithGlassUntouched() throws IOException {
        FakeEntrance entrance = new FakeEntrance();
        FakeGlass glass = new FakeGlass();
        madeFolder(ID);
        LayeredPhotoWallpaper.remember(prefs, ID);
        LayeredPhotoWallpaper module = module(madeLoader(), LayeredPhotoPictureStore.BUDGET_BYTES);
        sync(module);
        module.setGlassHost(glass);
        module.setEntranceForTest(entrance);
        WallpaperBackdropView view = new WallpaperBackdropView(app);
        module.dress(view);
        module.place(view, 0f, PageKind.HOME, 1080, 2400, EXTENTS);
        glass.calls.clear();
        module.setInFront(true);
        module.onUnlock();
        assertEquals(1, entrance.starts);
        module.onEntranceProgress(0.25f);
        assertTrue(module.entranceRunning());
        float[] mid = module.offsets().clone();
        assertTrue("clock waits below its place", mid[LayeredPhotoLayers.OUT_BEHIND_Y] != 0f);
        assertTrue("clock is partly faded in", mid[LayeredPhotoLayers.OUT_BEHIND_ALPHA] < 1f);
        module.onEntranceProgress(1f);
        assertTrue(LayeredPhotoLayers.isRest(module.offsets()));
        assertFalse(module.entranceRunning());
        assertFalse("glass never held or cut for the entrance", glass.calls.contains("hold"));
    }

    @Test
    public void aSlideEndsTheEntranceOnTheRest() throws IOException {
        FakeEntrance entrance = new FakeEntrance();
        LayeredPhotoWallpaper module = entranceModule(entrance);
        WallpaperBackdropView view = new WallpaperBackdropView(app);
        module.dress(view);
        module.place(view, 0f, PageKind.HOME, 1080, 2400, EXTENTS);
        module.setInFront(true);
        module.onUnlock();
        module.onEntranceProgress(0.3f);
        assertTrue(module.entranceRunning());
        module.place(view, 40f, PageKind.HOME, 1080, 2400, EXTENTS);
        assertFalse(module.entranceRunning());
        assertFalse(entrance.running);
    }

    @Test
    public void theLauncherGoingBehindEndsTheEntrance() throws IOException {
        FakeEntrance entrance = new FakeEntrance();
        LayeredPhotoWallpaper module = entranceModule(entrance);
        module.setInFront(true);
        module.onUnlock();
        module.onEntranceProgress(0.3f);
        module.setInFront(false);
        assertFalse(module.entranceRunning());
        assertFalse(entrance.running);
    }

    /** A made Layered photo of its own photo, its choices last written at {@code at}. */
    private File madeOf(String id, String photo, long at) throws IOException {
        File dir = madeFolder(id);
        Files.write(new File(dir, "photo.png").toPath(), photo.getBytes(StandardCharsets.UTF_8));
        assertTrue(new File(dir, LayeredStore.CHOICES_FILE).setLastModified(at));
        return dir;
    }

    @Test
    public void settingALayeredPhotoKeepsItsPhotoAsTheRecentAndRemovesWhatCannotComeBack() throws IOException {
        File set = madeFolder(ID);
        long old = System.currentTimeMillis() - 2 * LayeredPhotoWallpaper.UNSET_KEPT_MS;
        assertTrue(new File(set, LayeredStore.CHOICES_FILE).setLastModified(old));
        File ofARecent = madeOf("lrecent", "a recent photo", old);
        File ofNothing = madeOf("lnothing", "a photo set long ago", old);
        File justMade = madeOf("ljustmade", "a photo made and not set yet", System.currentTimeMillis());
        RecentWallpapers recents = WallpaperSlots.recents(app);
        recents.add(new File(ofARecent, "photo.png"), 1000);

        // The set is told which photo to keep as the recent one, and keeps it as the real set
        // does (WallpaperSlots.keepRecent): the photo, never the cut it sets.
        assertNull(LayeredPhotoWallpaper.applyNow(app, ID, (context, framed, recentAs) -> {
            assertEquals(new File(set, "photo.png"), recentAs.photo);
            assertEquals(new File(set, LayeredPhotoWallpaper.HOME_VIEW_NAME), recentAs.framedAs);
            try {
                WallpaperSlots.recents(context).keepSource(framed, recentAs.photo, recentAs.framedAs, 2000);
            } catch (IOException e) {
                return "wallpaper_failed";
            }
            return null;
        }));

        List<File> list = recents.list();
        assertEquals("the photo and the older recent: the cut is not listed", 2, list.size());
        assertArrayEquals("the photo the layers were made of is the newest recent",
            Files.readAllBytes(new File(set, "photo.png").toPath()), Files.readAllBytes(list.get(0).toPath()));
        assertEquals("a photo chosen again finds these layers", ID,
            LayeredStore.madeFromIn(LayeredStore.rootIn(filesDir), list.get(0), ""));

        assertTrue("the wallpaper now", set.isDirectory());
        assertTrue("a recent photo's", ofARecent.isDirectory());
        assertTrue("made within the day", justMade.isDirectory());
        assertFalse("nothing can bring it back", ofNothing.exists());
        assertEquals("nothing more to remove", 0,
            LayeredPhotoWallpaper.prune(app, java.util.Collections.<String>emptySet()));
    }

    @Test
    public void pruneKeepsWhatAShaderHomesPhotoOrAnOpenVisitStillUses() throws IOException {
        long old = System.currentTimeMillis() - 2 * LayeredPhotoWallpaper.UNSET_KEPT_MS;
        File ofAShader = madeOf("lshader", "a shader's photo", old);
        File ofHome = madeOf("lhome", "Home's photo, Depth effects off", old);
        File held = madeOf("lheld", "taken back in edit mode", old);
        File ofNothing = madeOf("lnothing", "a photo set long ago", old);
        // A saved shader built on a Layered photo: no active id, not a recent photo.
        File shader = com.termux.app.chrome.scene.ShaderStore.shaderDir(app, "s1");
        assertTrue(shader.isDirectory() || shader.mkdirs());
        Files.write(new File(shader, com.termux.app.chrome.scene.ShaderStore.SOURCE_FILE).toPath(),
            "void main() {}".getBytes(StandardCharsets.UTF_8));
        com.termux.app.chrome.scene.ShaderLayeredLink.write(app, "s1",
            new com.termux.app.chrome.scene.ShaderLayeredLink("photo.png", "lshader"));
        HomeWallpaper.of(app).keepSet(HomeWallpaper.SetKind.CHOSEN_PHOTO, new File(ofHome, "photo.png"), true);

        assertEquals(1, LayeredPhotoWallpaper.prune(app, java.util.Collections.singleton("lheld")));
        assertTrue("the shader reads its mask and clock from it", ofAShader.isDirectory());
        assertTrue("turning Depth effects on takes it back", ofHome.isDirectory());
        assertTrue("Undo may bring it back", held.isDirectory());
        assertFalse(ofNothing.exists());
    }

    @Test
    public void pruneRemovesNothingWhileTheRecentPhotosCannotBeListed() throws IOException {
        long old = System.currentTimeMillis() - 2 * LayeredPhotoWallpaper.UNSET_KEPT_MS;
        File ofARecent = madeOf("lrecent", "a recent photo", old);
        RecentWallpapers recents = WallpaperSlots.recents(app);
        recents.add(new File(ofARecent, "photo.png"), 1000);
        assertTrue(new File(recents.directory(), RecentWallpapers.INDEX).delete());
        assertEquals(0, LayeredPhotoWallpaper.prune(app, java.util.Collections.<String>emptySet()));
        assertTrue(ofARecent.isDirectory());
    }
}
