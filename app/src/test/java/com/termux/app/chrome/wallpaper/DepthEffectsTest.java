package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.core.app.ApplicationProvider;

import com.termux.ai.LayeredMaker;
import com.termux.ai.LayeredStore;
import com.termux.ai.LayeredTaps;
import com.termux.app.chrome.WallpaperBackdropView;
import com.termux.app.journal.EditJournal;
import com.termux.app.things.Selection;
import com.termux.app.things.Thing;
import com.termux.app.things.ThingIds;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Depth effects in edit mode over a fake wallpaper engine, a fake maker and the real Layered photo
 * module: what a make previews, which photo a draft is for, the switch against a queued
 * completion, the saved level, the saved-off clock and the line round the subject.
 */
@RunWith(RobolectricTestRunner.class)
public class DepthEffectsTest {

    private static final int FRAME_W = 100;
    private static final int FRAME_H = 200;
    private static final int PHOTO_W = 100;
    private static final int PHOTO_H = 200;

    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private final class FakeEnv implements EditWallpaper.Env {
        final ArrayDeque<Runnable> worker = new ArrayDeque<>();
        final ArrayDeque<Runnable> main = new ArrayDeque<>();
        @Nullable File kept;

        @Override public void onWorker(@NonNull Runnable task) {
            worker.add(task);
        }

        @Override public void onMain(@NonNull Runnable task) {
            main.add(task);
        }

        @Nullable @Override public File keptOriginal() {
            return kept;
        }

        @NonNull @Override public File candidateDir() {
            return new File(tmp.getRoot(), "candidates");
        }

        @NonNull @Override public WallpaperSlotPlan.Inputs inputs() {
            return new WallpaperSlotPlan.Inputs(WallpaperSlots.Choice.sameAsHome());
        }

        @Override public void photoChosen() {
        }

        @Override public boolean recoverAfterProcessDeath() {
            return false;
        }
    }

    private static final class FakeMaker implements DepthEffects.Maker {
        int starts;
        @Nullable File lastPhoto;
        boolean cancelled;
        String nextId = "m1";
        @Nullable DepthEffects.MakerListener listener;
        @Nullable String currentId;
        @Nullable LayeredMaking.Make current;

        @NonNull @Override public DepthEffects.Started start(@Nullable File photo, @Nullable String retryId) {
            starts++;
            lastPhoto = photo;
            return new DepthEffects.Started(true, nextId, "");
        }

        @Override public boolean cancel() {
            cancelled = true;
            return true;
        }

        @Override public boolean isMaking(@NonNull String id) {
            return !cancelled && id.equals(currentId);
        }

        @Override public boolean isMakingAnything() {
            return false;
        }

        @Nullable @Override public LayeredMaking.Make current(@NonNull String id) {
            return id.equals(currentId) ? current : null;
        }

        @Override public void listen(@Nullable DepthEffects.MakerListener l) {
            listener = l;
        }

        void fire(@NonNull String id, @NonNull LayeredMaker.Phase phase) {
            currentId = id;
            current = new LayeredMaking.Make(phase, "", 0, 0, "", "subject", false);
            if (listener != null) listener.onMake(id, current);
        }
    }

    private final class FakePlanes implements DepthEffects.Planes {
        @Nullable LayeredPhotoActivity.Gray depth;
        @Nullable LayeredPhotoActivity.Loaded taps;

        @Nullable @Override public LayeredPhotoActivity.Loaded taps(@NonNull File dir,
                                                                   @NonNull LayeredStore.Choices choices) {
            return taps;
        }

        @Nullable @Override public LayeredPhotoActivity.Gray depth(@NonNull File dir) {
            return depth;
        }
    }

    private final class FakeHost implements DepthEffects.Host {
        final WallpaperBackdropView backdrop = new WallpaperBackdropView(app);
        final LayeredPhotoWallpaper layered;
        final List<String> selected = new ArrayList<>();
        int landed;
        int syncs;

        FakeHost() {
            layered = new LayeredPhotoWallpaper(app.getFilesDir(), Runnable::run, Runnable::run, () -> { },
                (id, dir, placement, budget) -> new LayeredPhotoPictures.Load(
                    LayeredPhotoPictures.Status.MADE, pictures(id, placement.frameWidth, placement.frameHeight)),
                new LayeredPhotoPictureStore(24L * 1024 * 1024));
        }

        @Nullable @Override public WallpaperBackdropView backdrop() {
            return backdrop;
        }

        @Nullable @Override public LayeredPhotoWallpaper layered() {
            return layered;
        }

        @Nullable @Override public SharedPreferences prefs() {
            return prefs;
        }

        @Override public void select(@NonNull String thingId) {
            selected.add(thingId);
        }

        @Override public void landed() {
            landed++;
        }

        @Override public void syncLayered() {
            syncs++;
            layered.sync(prefs, true, placement(), true);
            layered.dress(backdrop);
        }
    }

    private Context app;
    private SharedPreferences prefs;
    private FakeEnv env;
    private FakeMaker maker;
    private FakePlanes planes;
    private FakeHost host;
    private EditWallpaper wallpaper;
    private DepthEffects depth;
    private EditJournal journal;

    @Before public void setUp() {
        app = ApplicationProvider.getApplicationContext();
        prefs = app.getSharedPreferences("depth-test", Context.MODE_PRIVATE);
        prefs.edit().clear().commit();
        env = new FakeEnv();
        maker = new FakeMaker();
        planes = new FakePlanes();
        host = new FakeHost();
        FakeWallpaperPort port = new FakeWallpaperPort();
        wallpaper = new EditWallpaper(new PendingWallpaper(port), env, () -> { });
        journal = new EditJournal();
        wallpaper.attach(journal);
        depth = new DepthEffects(app, host, wallpaper, maker, planes, Runnable::run);
    }

    // ---- Fixtures ----

    private static LayeredPhotoPictures pictures(String id, int frameW, int frameH) {
        Bitmap patch = Bitmap.createBitmap(30, 50, Bitmap.Config.ARGB_8888);
        Bitmap mask = Bitmap.createBitmap(15, 25, Bitmap.Config.ALPHA_8);
        return new LayeredPhotoPictures(id, patch, mask, new Matrix(), new Rect(10, 10, 40, 60), frameW, frameH);
    }

    private static LayeredPhotoPictures.Placement placement() {
        return new LayeredPhotoPictures.Placement(FRAME_W, FRAME_H, PHOTO_W, PHOTO_H, PHOTO_W, PHOTO_H,
            new int[] {0, 0, PHOTO_W, PHOTO_H}, new float[] {0f, 0f, PHOTO_W, PHOTO_H});
    }

    private File made(String id, LayeredStore.Front front, float level, LayeredStore.Clock clock)
        throws IOException {
        File dir = LayeredStore.dirIn(LayeredStore.rootIn(app.getFilesDir()), id);
        assertTrue(dir.isDirectory() || dir.mkdirs());
        Files.write(new File(dir, "photo.png").toPath(), new byte[] {1});
        LayeredStore.writeChoices(dir, new LayeredStore.Choices(front, "m", level, false, true, 1L, true, clock,
            false, true, Collections.<LayeredTaps.Tap>emptyList()));
        return dir;
    }

    private File photo(String name) throws IOException {
        File file = tmp.newFile(name);
        Files.write(file.toPath(), new byte[] {1, 2, 3});
        return file;
    }

    /** Runs the worker and main queues and the main looper until nothing is left. */
    private void drain() {
        for (int i = 0; i < 50; i++) {
            boolean any = !env.worker.isEmpty() || !env.main.isEmpty();
            while (!env.worker.isEmpty()) env.worker.poll().run();
            while (!env.main.isEmpty()) env.main.poll().run();
            shadowOf(Looper.getMainLooper()).idle();
            if (!any && env.worker.isEmpty() && env.main.isEmpty()) return;
        }
    }

    private void open() {
        depth.attach(journal);
        drain();
    }

    private static CompoundButton switchOf(View view) {
        if (view instanceof CompoundButton) return (CompoundButton) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                CompoundButton found = switchOf(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private CompoundButton rowSwitch() {
        View row = wallpaper.depthRow();
        assertNotNull(row);
        return switchOf(row);
    }

    private static android.widget.Button buttonOf(View view) {
        if (view instanceof android.widget.Button && !(view instanceof CompoundButton)) {
            return (android.widget.Button) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                android.widget.Button found = buttonOf(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    /** The one-time download is agreed: "Download and make". */
    private void agreeDownload() {
        android.widget.Button button = buttonOf(wallpaper.depthRow());
        assertNotNull("the gate asks for the download", button);
        assertEquals(View.VISIBLE, button.getVisibility());
        button.performClick();
    }

    private static String dump(View view) {
        StringBuilder out = new StringBuilder();
        if (view instanceof android.widget.TextView) {
            out.append('[').append(((android.widget.TextView) view).getText()).append(':')
                .append(view.getVisibility()).append(']');
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) out.append(dump(group.getChildAt(i)));
        }
        return out.toString();
    }

    private void select(String id) {
        Selection selection = new Selection();
        selection.select(id);
        depth.selectionChanged(selection);
    }

    /** The switch on a tried photo, the make done: the draft is the made photo's. */
    private void makeFor(File tried, String id) throws IOException {
        made(id, LayeredStore.Front.SUBJECT, Float.NaN, LayeredStore.Clock.NEW_MAKE);
        env.kept = tried;
        depth.shown(tried);
        drain();
        depth.values();
        rowSwitch().setChecked(true);
        drain();
        maker.nextId = id;
        agreeDownload();
        drain();
        assertEquals(dump(wallpaper.depthRow()), 1, maker.starts);
        maker.fire(id, LayeredMaker.Phase.DONE);
        drain();
    }

    private static byte[] bytes(Bitmap bitmap) {
        ByteBuffer buffer = ByteBuffer.allocate(bitmap.getByteCount());
        bitmap.copyPixelsToBuffer(buffer);
        return buffer.array();
    }

    // ---- Tests ----

    @Test public void completedMakePreviewsItsOwnPhoto() throws IOException {
        File tried = photo("a.jpg");
        open();
        makeFor(tried, "m1");

        assertTrue(host.selected.contains(ThingIds.DEPTH));
        assertTrue("the made photo previews before Done", host.layered.previewing());
        assertEquals("m1", host.layered.wantedId());
        assertNotNull("its tap placement is its own", host.layered.placement());
        assertNotNull("its clock is on the screen", host.backdrop.wallpaperClock());
        assertEquals("nothing reached the phone", "", LayeredPhotoWallpaper.activeId(prefs));

        depth.leaving(false);
        depth.attach(null);
        drain();
        assertFalse(host.layered.previewing());
        assertNull("Back takes the clock off", host.backdrop.wallpaperClock());
        assertEquals("", host.layered.wantedId());
    }

    @Test public void replacingPhotoInvalidatesOlderDepthDraft() throws IOException {
        File a = photo("a.jpg");
        File b = photo("b.jpg");
        open();
        makeFor(a, "m1");
        List<Thing> things = new ArrayList<>();
        depth.things(things);
        assertFalse("the draft is live for photo A", things.isEmpty());

        // B is picked over A: the draft for A shows nothing and offers nothing.
        depth.shown(b);
        drain();
        things.clear();
        depth.things(things);
        assertTrue(things.isEmpty());
        assertFalse("the switch is off for B", rowSwitch().isChecked());
        assertEquals("A's layers are not drawn over B", "", host.layered.wantedId());

        // Done keeps B: A's make and choices are never written or set.
        env.worker.clear();
        depth.leaving(true);
        depth.committed(b);
        assertTrue("nothing was queued for A", env.worker.isEmpty());
        assertEquals("", LayeredPhotoWallpaper.activeId(prefs));
        assertEquals(0, host.landed);
    }

    @Test public void doneSetsTheDraftOnlyWhenItsOwnPhotoLanded() throws IOException {
        File a = photo("a.jpg");
        open();
        makeFor(a, "m1");
        env.worker.clear();
        depth.leaving(true);
        assertTrue("it waits for the photo's set", env.worker.isEmpty());
        depth.committed(a);
        assertEquals("it writes once the photo is set", 1, env.worker.size());
    }

    @Test public void doneThatSetNoPhotoWritesNothing() throws IOException {
        File a = photo("a.jpg");
        open();
        makeFor(a, "m1");
        env.worker.clear();
        depth.leaving(true);
        depth.committed(null);
        assertTrue(env.worker.isEmpty());
        assertFalse(host.layered.previewing());
    }

    @Test public void firstPhotoPickEnablesDepthInSameVisit() throws IOException {
        open();
        assertFalse("no photo yet", rowSwitch().isEnabled());

        File tried = photo("a.jpg");
        depth.shown(tried);
        assertTrue("the pick previews: the switch follows", rowSwitch().isEnabled());

        // Undo of the pick: the committed picture again, which has no kept original.
        depth.shown(null);
        drain();
        assertFalse(rowSwitch().isEnabled());
    }

    @Test public void foregroundEditsPreviewAndUndo() throws IOException {
        made("act", LayeredStore.Front.DEPTH, 0.7f, LayeredStore.Clock.NEW_MAKE);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        byte[] ramp = new byte[16 * 16];
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) ramp[y * 16 + x] = (byte) (x * 16);
        planes.depth = new LayeredPhotoActivity.Gray(ramp, 16, 16);
        open();
        select(ThingIds.DEPTH);
        drain();
        byte[] was = depth.outlineForTest();
        assertNotNull("the subject is outlined while Depth is selected", was);

        depth.change(depth.values().withLevel(0.3f));
        drain();
        byte[] cut = depth.outlineForTest();
        assertNotNull(cut);
        assertFalse("a depth cut moves the displayed foreground", java.util.Arrays.equals(was, cut));
        assertEquals("not committed", 0.7f, LayeredStore.readChoices(
            LayeredStore.dirIn(LayeredStore.rootIn(app.getFilesDir()), "act")).level, 0f);

        assertTrue(journal.undo());
        drain();
        assertTrue("Undo restores the prior foreground", java.util.Arrays.equals(was, depth.outlineForTest()));
        assertEquals("act", LayeredPhotoWallpaper.activeId(prefs));
    }

    @Test public void subjectTapsUpdateTheDisplayedForegroundAndUndo() throws IOException {
        made("act", LayeredStore.Front.SUBJECT, Float.NaN, LayeredStore.Clock.NEW_MAKE);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        byte[] auto = new byte[8 * 8];
        for (int y = 2; y < 6; y++) for (int x = 2; x < 6; x++) auto[y * 8 + x] = (byte) 255;
        byte[] object = new byte[8 * 8];
        for (int y = 0; y < 2; y++) for (int x = 0; x < 2; x++) object[y * 8 + x] = (byte) 255;
        LayeredPhotoActivity.Loaded loaded = new LayeredPhotoActivity.Loaded();
        loaded.autoPlane = auto;
        loaded.autoWidth = 8;
        loaded.autoHeight = 8;
        loaded.savedTaps = Collections.emptyList();
        loaded.objects = new java.util.HashMap<>();
        loaded.objects.put(1, object);
        planes.taps = loaded;
        open();
        select(ThingIds.DEPTH);
        drain();
        byte[] was = depth.outlineForTest();
        assertNotNull(was);

        List<LayeredTaps.Tap> taps = new ArrayList<>();
        taps.add(new LayeredTaps.Tap(1, 0.1f, 0.1f, true));
        depth.change(depth.values().withTaps(taps));
        drain();
        assertFalse(java.util.Arrays.equals(was, depth.outlineForTest()));

        assertTrue(journal.undo());
        assertTrue("the tap is undone", depth.values().taps.isEmpty());
        drain();
        assertTrue(count(was) + " vs " + count(depth.outlineForTest()),
            java.util.Arrays.equals(was, depth.outlineForTest()));
    }

    private static int count(byte[] b) {
        int n = 0;
        if (b != null) for (byte x : b) if (x != 0) n++;
        return b == null ? -1 : n;
    }

    @Test public void resetCommitsDefaultCut() throws IOException {
        made("act", LayeredStore.Front.DEPTH, 0.3f, LayeredStore.Clock.NEW_MAKE);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        open();
        assertEquals("the saved level is shown", 0.3f, depth.values().level, 0f);
        depth.reset();
        assertTrue(depth.values().defaultLevel());
        assertTrue(journal.undo());
        assertEquals(0.3f, depth.values().level, 0f);

        byte[] ramp = new byte[16];
        for (int i = 0; i < 16; i++) ramp[i] = (byte) (i * 16);
        LayeredPhotoActivity.Gray gray = new LayeredPhotoActivity.Gray(ramp, 4, 4);
        float def = com.termux.ai.LayeredRecut.defaultLevel(ramp);
        assertEquals("Done commits the default cut, not nothing", def,
            DepthEffects.levelToWrite(depth.values().withLevel(DepthDraft.Values.DEFAULT_LEVEL), gray), 0f);
        assertTrue(Float.isNaN(DepthEffects.levelToWrite(depth.values().withLevel(Float.NaN), gray)));
        assertEquals(0.3f, DepthEffects.levelToWrite(depth.values(), gray), 0f);
    }

    @Test public void switchOffWinsOverQueuedCompletion() throws IOException {
        File tried = photo("a.jpg");
        made("m1", LayeredStore.Front.SUBJECT, Float.NaN, LayeredStore.Clock.NEW_MAKE);
        open();
        env.kept = tried;
        depth.shown(tried);
        drain();
        rowSwitch().setChecked(true);
        drain();
        maker.nextId = "m1";
        agreeDownload();
        drain();
        assertEquals(1, maker.starts);

        // The maker reports Done; the choices are being read on the worker when the switch goes off.
        maker.fire("m1", LayeredMaker.Phase.DONE);
        while (!env.worker.isEmpty()) env.worker.poll().run();
        rowSwitch().setChecked(false);
        drain();

        assertFalse("the delayed completion does not turn it back on", rowSwitch().isChecked());
        assertFalse(depth.values().on);
        assertTrue(host.selected.isEmpty());
        assertFalse(host.layered.previewing());
    }

    @Test public void enablingSavedOffClockMakesItSelectable() throws IOException {
        made("act", LayeredStore.Front.SUBJECT, Float.NaN, LayeredStore.Clock.OFF);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        open();
        host.syncLayered();
        assertNull("saved off: no clock on the phone", host.backdrop.wallpaperClock());

        LayeredStore.Clock on = new LayeredStore.Clock(true, LayeredStore.Clock.DEFAULT_FACE,
            LayeredStore.Clock.DEFAULT_SIZE, LayeredStore.Clock.DEFAULT_HEIGHT, 0, 0, false);
        depth.change(depth.values().withClock(on));
        drain();
        assertNotNull("turning it on draws a live clock", host.backdrop.wallpaperClock());
        assertNotNull(host.layered.clockBase());

        depth.leaving(false);
        depth.attach(null);
        drain();
        assertNull("Back takes it off again", host.backdrop.wallpaperClock());
    }

    @Test public void startMakeRunsFilesystemWorkOffMain() throws IOException {
        File tried = photo("a.jpg");
        open();
        env.kept = tried;
        depth.shown(tried);
        drain();
        rowSwitch().setChecked(true);
        // The gate is asked on the worker; nothing started yet.
        drain();
        agreeDownload();
        assertEquals("the maker is started from the worker's task", 1, env.worker.size());
        assertEquals(0, maker.starts);
        env.worker.poll().run();
        assertEquals(1, maker.starts);
        assertNotNull(maker.lastPhoto);
        assertTrue("it reads its own copy of the photo", maker.lastPhoto.getName().startsWith("depth-source-"));
        assertEquals("the result comes to main afterwards", 0, host.selected.size());
        shadowOf(Looper.getMainLooper()).idle();
    }

    @Test public void aMakeTheUserLeftComesBackFinishedOnItsDepthCard() throws IOException {
        made("m9", LayeredStore.Front.SUBJECT, Float.NaN, LayeredStore.Clock.NEW_MAKE);
        DepthEffects.offerResume("m9");
        open();
        assertEquals("no make runs again", 0, maker.starts);
        assertTrue(host.selected.contains(ThingIds.DEPTH));
        assertTrue(depth.values().on);
        assertEquals("m9", depth.values().id);
        assertEquals("set on Done, not before", "", LayeredPhotoWallpaper.activeId(prefs));
    }

    @Test public void theClockHeightIsAShareOfTheHomeView() {
        WallpaperClockScene scene = new WallpaperClockScene(LayeredStore.Clock.NEW_MAKE, 0xFFFFFFFF,
            new float[] {0f, 100f, 100f, 300f}, 100, 400);
        assertEquals(200f, scene.homeHeight(), 0f);
    }

    // ---- The cards ----

    private static void collect(View view, List<View> out) {
        out.add(view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), out);
        }
    }

    private View clockCard() {
        open();
        return new DepthCards.Clock(depth).build(app, new Thing(ThingIds.CLOCK, ThingIds.CLOCK,
            ThingIds.WALLPAPER, "Clock", () -> null));
    }

    @Test public void theFaceChipsAreTheBoardsThree() {
        assertEquals(3, WallpaperClockArt.CARD_FACES.length);
        List<View> all = new ArrayList<>();
        collect(clockCard(), all);
        int chips = 0;
        for (View v : all) {
            if (v instanceof android.widget.Button && !(v instanceof CompoundButton) && v.getTag() instanceof String) chips++;
        }
        assertEquals(3, chips);
    }

    @Test public void sevenSwatchesIncludingFromThePhotoAreTheSameSize() {
        List<View> all = new ArrayList<>();
        collect(clockCard(), all);
        List<View> swatches = new ArrayList<>();
        for (View v : all) {
            if (v.getTag() instanceof Integer && v.getParent() != null
                && v.getParent().getParent() instanceof android.widget.HorizontalScrollView) {
                swatches.add(v);
            }
        }
        assertEquals(7, swatches.size());
        int width = swatches.get(0).getLayoutParams().width;
        assertTrue(width > 0);
        for (View v : swatches) {
            assertEquals(width, v.getLayoutParams().width);
            assertEquals(width, v.getLayoutParams().height);
        }
    }

    @Test public void theDepthCardFollowsTheDraft() throws IOException {
        made("act", LayeredStore.Front.DEPTH, 0.4f, LayeredStore.Clock.NEW_MAKE);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        open();
        View card = new DepthCards.Depth(depth).build(app, new Thing(ThingIds.DEPTH, ThingIds.DEPTH,
            ThingIds.WALLPAPER, "Depth effects", () -> null));
        List<View> all = new ArrayList<>();
        collect(card, all);
        int switches = 0;
        for (View v : all) if (v instanceof CompoundButton) switches++;
        assertEquals("Clock behind the subject, Move with the phone, Also on the lock screen", 3, switches);
    }
}
