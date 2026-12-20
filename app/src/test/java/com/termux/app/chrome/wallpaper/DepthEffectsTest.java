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
import android.graphics.Color;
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
import com.termux.ai.LayeredTapping;
import com.termux.ai.LayeredTaps;
import com.termux.app.chrome.WallpaperBackdropView;
import com.termux.app.journal.EditJournal;
import com.termux.app.things.ThingProvider;
import com.termux.app.things.Selection;
import com.termux.app.things.AddItem;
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
 * completion, the saved level, the widget behind and the line round the subject.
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
        /** The kept original's identity (PhotoOriginals' nonce); another value is another picture. */
        String keptId = "k1";

        @Override public void onWorker(@NonNull Runnable task) {
            worker.add(task);
        }

        @Override public void onMain(@NonNull Runnable task) {
            main.add(task);
        }

        @Nullable @Override public File keptOriginal() {
            return kept;
        }

        @NonNull @Override public String keptIdentity() {
            return kept == null ? "" : keptId;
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

        /** The made Layered photo a photo's first byte answers to: the layers saved for it. */
        final java.util.Map<Byte, String> savedByMark = new java.util.HashMap<>();

        @Nullable String lastPrefer;
        /** What each make was asked to leave in the store, in order. */
        final List<java.util.Set<String>> roomKept = new ArrayList<>();

        @Override public void makeRoom(@NonNull java.util.Set<String> held) {
            roomKept.add(new java.util.TreeSet<>(held));
        }

        @Nullable @Override public String saved(@NonNull File photo, @NonNull String prefer) {
            lastPrefer = prefer;
            try {
                return savedByMark.get(Files.readAllBytes(photo.toPath())[0]);
            } catch (IOException e) {
                return null;
            }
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
            current = new LayeredMaking.Make(phase, "", 0, 0, "");
            if (listener != null) listener.onMake(id, current);
        }
    }

    private final class FakePlanes implements DepthEffects.Planes {
        @Nullable LayeredPlanes.Gray depth;
        @Nullable LayeredPlanes.Taps taps;
        /** A depth map of its own for a Layered photo, by id; else {@link #depth}. */
        final java.util.Map<String, LayeredPlanes.Gray> depths = new java.util.HashMap<>();

        @Nullable @Override public LayeredPlanes.Taps taps(@NonNull File dir,
                                                                   @NonNull LayeredStore.Choices choices) {
            return taps;
        }

        @Nullable @Override public LayeredPlanes.Gray depth(@NonNull File dir) {
            LayeredPlanes.Gray own = depths.get(dir.getName());
            return own != null ? own : depth;
        }
    }

    /** Done's writes as calls, each with how many photos the phone had been set to by then. */
    private final class FakeWrites implements DepthEffects.Writes {
        final List<String> calls = new ArrayList<>();
        /** Thrown by {@link #apply}, as an out-of-memory in a write would. */
        @Nullable Error applyThrows;

        @Override public boolean front(@NonNull Context c, @NonNull String id, float level,
                                       @NonNull List<LayeredTaps.Tap> taps) {
            String base = Float.isNaN(level) ? "found" : level == LayeredTapping.KEEP_BASE ? "kept"
                : String.valueOf(level);
            calls.add("front " + id + " " + base + " taps " + taps.size());
            return true;
        }

        @Nullable @Override public String apply(@NonNull Context c, @NonNull String id) {
            if (applyThrows != null) throw applyThrows;
            calls.add("apply " + id + " after " + port.phoneSets + " set");
            return null;
        }

        @Override public void clear(@NonNull Context c) {
            calls.add("clear");
        }
    }

    private final class FakeHost implements DepthEffects.Host {
        final WallpaperBackdropView backdrop = new WallpaperBackdropView(app);
        final LayeredPhotoWallpaper layered;
        final List<String> selected = new ArrayList<>();
        int landed;
        int syncs;

        FakeHost() {
            this(24L * 1024 * 1024);
        }

        FakeHost(long storeBudget) {
            layered = new LayeredPhotoWallpaper(app.getFilesDir(), Runnable::run, Runnable::run, () -> { },
                (id, dir, placement, budget) -> new LayeredPhotoPictures.Load(
                    LayeredPhotoPictures.Status.MADE, pictures(id, placement.frameWidth, placement.frameHeight)),
                new LayeredPhotoPictureStore(storeBudget));
            // The stage the activity hands the wallpaper: any widget is a plain view, recorded at once.
            layered.setBehindStage(new BehindLayer(new android.widget.FrameLayout(app), new BehindLayer.Widgets() {
                @Override public View viewFor(@NonNull BehindWidget widget, int widthPx, int heightPx) {
                    return new View(app);
                }

                @Override public void released(@NonNull BehindWidget widget) { }
            }));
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

        @Override public CardRows rows() { return com.termux.app.editmode.EditRows.KIT; }
        /** The things the Add sheet was opened for, and what it replaces, in order. */
        final List<String> adds = new ArrayList<>();
        @Override public void openAddAimedAt(@NonNull String thingId) { adds.add("for " + thingId); }
        @Override public void openAddReplacing(@NonNull String thingId) { adds.add("replacing " + thingId); }
        final FakeApps apps = new FakeApps();
        @Override public BehindApps behindApps() { return apps; }
        /** Where the bars at the top of the screen end, px; 0 when nothing covers the top. */
        int bars;
        @Override public int topBarsBottomOnScreen() { return bars; }
    }

    /** App widgets behind the subject, bound at once as the system does once consent was given. */
    private static final class FakeApps implements BehindApps {
        /** What each visit's close kept behind the subject: the stored look's, then the draft's. */
        final List<List<BehindWidget>> kept = new ArrayList<>();
        /** The id the next app widget is bound with. */
        int nextAppWidgetId = 41;

        @Override public boolean begin(@NonNull android.appwidget.AppWidgetProviderInfo info,
                                       @NonNull com.termux.app.launcher.widget.BehindAppWidgets.Added done) {
            done.added(++nextAppWidgetId, info.provider, 0L, info);
            return true;
        }

        @Nullable @Override public android.appwidget.AppWidgetProviderInfo infoOf(int appWidgetId) { return null; }
        @Override public boolean canReconfigure(int appWidgetId) { return false; }
        @Override public void reconfigure(int appWidgetId) { }
        @Override public void keepOnly(@Nullable BehindWidget... standing) {
            kept.add(java.util.Arrays.asList(standing));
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
    private FakeWallpaperPort port;
    private FakeWrites writes;

    @Before public void setUp() {
        app = ApplicationProvider.getApplicationContext();
        prefs = app.getSharedPreferences("depth-test", Context.MODE_PRIVATE);
        prefs.edit().clear().commit();
        env = new FakeEnv();
        maker = new FakeMaker();
        planes = new FakePlanes();
        host = new FakeHost();
        port = new FakeWallpaperPort();
        writes = new FakeWrites();
        wallpaper = new EditWallpaper(new PendingWallpaper(port), env, () -> { });
        journal = new EditJournal();
        wallpaper.attach(journal);
        depth = new DepthEffects(app, host, wallpaper, maker, planes, Runnable::run, writes);
    }

    /** Edit mode closes as its controller closes it: each provider leaves, then lets go, the wallpaper first. */
    private void close(boolean done) {
        wallpaper.leaving(done);
        wallpaper.attach(null);
        depth.leaving(done);
        depth.attach(null);
        journal.clear();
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

    /** A made Layered photo {@code id}; the launcher's look stands {@code behind}, with Lock screen on. */
    private File made(String id, LayeredStore.Front front, float level, @Nullable BehindWidget behind)
        throws IOException {
        File dir = LayeredStore.dirIn(LayeredStore.rootIn(app.getFilesDir()), id);
        assertTrue(dir.isDirectory() || dir.mkdirs());
        Files.write(new File(dir, "photo.png").toPath(), new byte[] {1});
        // Only a subject front names the model that found it; a depth cut made as one names none.
        LayeredStore.writeChoices(dir, new LayeredStore.Choices(front, front == LayeredStore.Front.SUBJECT ? "m" : "",
            level, false, true, 1L, true, Collections.<LayeredTaps.Tap>emptyList(), 0));
        assertTrue(DepthLookStore.write(prefs, DepthLook.FIRST.withBehind(behind).withLock(true)));
        return dir;
    }

    private File photo(String name) throws IOException {
        return photo(name, (byte) 1);
    }

    /** A photo whose bytes say which one it is. */
    private File photo(String name, byte mark) throws IOException {
        File file = tmp.newFile(name);
        Files.write(file.toPath(), new byte[] {mark, 2, 3});
        return file;
    }

    private static byte markOf(@Nullable File file) throws IOException {
        assertNotNull(file);
        return Files.readAllBytes(file.toPath())[0];
    }

    /** Asks for a make with the switch, agrees to the download; the maker has started {@code id}. */
    private void startMake(String id) {
        rowSwitch().setChecked(true);
        drain();
        maker.nextId = id;
        agreeDownload();
        drain();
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
        wallpaper.attach(journal);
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

    /** The one-time download is agreed: "Download and make", on the Depth card. */
    private void agreeDownload() {
        android.widget.Button button = buttonOf(depthCardView());
        assertNotNull("the gate asks for the download", button);
        assertEquals(View.VISIBLE, button.getVisibility());
        assertEquals(app.getString(com.termux.R.string.layered_photo_download), button.getText().toString());
        button.performClick();
    }

    @Nullable private View mDepthCardView;

    /** The Depth card as edit mode shows it: Depth effects' own card, built once. */
    private View depthCardView() {
        if (mDepthCardView == null) {
            Thing thing = new Thing(ThingIds.DEPTH, ThingIds.DEPTH, ThingIds.WALLPAPER, "Depth effects", () -> null);
            mDepthCardView = depth.card(thing).build(app, thing);
        }
        return mDepthCardView;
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
        made(id, LayeredStore.Front.SUBJECT, Float.NaN, DepthLook.FIRST_CLOCK);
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

    // ---- Picture report (run with -Preports.renders) ----

    /**
     * The Depth effects row, the Depth card (before a make and once made) and the card of the widget behind, drawn
     * as edit mode's sheet holds them, light and dark, into app/build/reports/edit-mode/depth-*.png.
     */
    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @org.robolectric.annotation.Config(qualifiers = "w411dp-h891dp-xhdpi")
    public void depthCardsPictureReport() throws IOException {
        com.termux.app.testing.ReportRenders.assumeRequested();
        for (boolean dark : new boolean[] {false, true}) {
            String tail = dark ? "-dark" : "";
            android.app.Activity activity = org.robolectric.Robolectric.buildActivity(android.app.Activity.class)
                .setup().get();
            if (dark) {
                android.content.res.Configuration night = new android.content.res.Configuration(
                    activity.getResources().getConfiguration());
                night.uiMode = (night.uiMode & ~android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                    | android.content.res.Configuration.UI_MODE_NIGHT_YES;
                activity.getResources().updateConfiguration(night, activity.getResources().getDisplayMetrics());
            }
            activity.setTheme(com.google.android.material.R.style.Theme_MaterialComponents_DayNight);
            setUp();
            mDepthCardView = null;
            open();
            File tried = photo("pic" + tail + ".png");
            env.kept = tried;
            depth.shown(tried);
            drain();
            Thing depthThing = new Thing(ThingIds.DEPTH, ThingIds.DEPTH, ThingIds.WALLPAPER, "Depth effects", () -> null);
            // Each picture from a card of its own, as edit mode builds one per visit.
            DepthCards.Depth before = new DepthCards.Depth(depth);
            shoot(activity, "depth-card-unmade" + tail, before.build(activity, depthThing));
            makeFor(tried, "made" + tail);
            View row = wallpaper.depthRow();
            assertNotNull(row);
            if (row.getParent() instanceof ViewGroup) ((ViewGroup) row.getParent()).removeView(row);
            shoot(activity, "depth-row" + tail, row);
            DepthCards.Depth made = new DepthCards.Depth(depth);
            shoot(activity, "depth-card-made" + tail, made.build(activity, depthThing));
            Thing behindThing = new Thing(ThingIds.BEHIND, ThingIds.BEHIND, ThingIds.DEPTH, "Clock", () -> null);
            View behind = depth.card(behindThing).build(activity, behindThing);
            shoot(activity, "depth-behind-card" + tail, behind);
            close(false);
        }
    }

    /** Draws {@code view} at the sheet's width on the sheet's colour. */
    private static void shoot(android.app.Activity activity, String name, View view) throws IOException {
        int width = activity.getResources().getDisplayMetrics().widthPixels
            - Math.round(16 * activity.getResources().getDisplayMetrics().density);
        android.widget.FrameLayout holder = new android.widget.FrameLayout(activity);
        holder.addView(view, new android.widget.FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        activity.setContentView(holder, new ViewGroup.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT));
        shadowOf(Looper.getMainLooper()).idle();
        holder.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        holder.layout(0, 0, holder.getMeasuredWidth(), holder.getMeasuredHeight());
        Bitmap bitmap = Bitmap.createBitmap(width, Math.max(1, holder.getMeasuredHeight()), Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(bitmap);
        canvas.drawColor(com.termux.app.surfaces.EditSurfaceLook.sheetColour(activity));
        holder.draw(canvas);
        holder.removeView(view);
        File dir = new File("build/reports/edit-mode");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(new File(dir, name + ".png"))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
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
        assertNotNull("its widget behind is on the screen", host.backdrop.behindScene());
        assertEquals("nothing reached the phone", "", LayeredPhotoWallpaper.activeId(prefs));

        depth.leaving(false);
        depth.attach(null);
        drain();
        assertFalse(host.layered.previewing());
        assertNull("Back takes the widget off", host.backdrop.behindScene());
        assertEquals("", host.layered.wantedId());
    }

    /**
     * A settings change re-records the widget, and for that frame its box may not be known. The
     * widget must stay listed: edit mode reads a thing gone from the list as removed and drops its
     * card for Home's (the Clock card jumped to Home on pong, 2026-12-10).
     */
    @Test public void theWidgetBehindStaysListedWhileItsDrawingIsNotReady() throws IOException {
        File a = photo("a.jpg");
        open();
        makeFor(a, "m1");
        Rect box = new Rect();
        assertFalse("the test backdrop is never laid out: no box, as in a rebuild",
            host.backdrop.behindBoxOnScreen(box));

        List<Thing> things = new ArrayList<>();
        depth.things(things);
        assertTrue("the widget is listed though its box is unknown", hasThing(things, ThingIds.BEHIND));

        DepthDraft.Values now = depth.values();
        assertNotNull(now);
        BehindWidget w = now.look.behind;
        depth.change(now.withBehind(w.withSettings(java.util.Collections.singletonMap("face", "slab"))));
        things.clear();
        depth.things(things);
        assertTrue("a settings change keeps it listed", hasThing(things, ThingIds.BEHIND));

        depth.change(depth.values().withBehind(null));
        things.clear();
        depth.things(things);
        assertFalse("with nothing behind there is nothing to select", hasThing(things, ThingIds.BEHIND));
        assertTrue("Depth effects itself stays", hasThing(things, ThingIds.DEPTH));
    }

    private static boolean hasThing(@NonNull List<Thing> things, @NonNull String id) {
        for (Thing thing : things) if (id.equals(thing.id)) return true;
        return false;
    }

    @Test public void replacingPhotoInvalidatesOlderDepthDraft() throws IOException {
        File a = photo("a.jpg");
        File b = photo("b.jpg");
        open();
        makeFor(a, "m1");
        List<Thing> things = new ArrayList<>();
        depth.things(things);
        assertFalse("the draft is live for photo A", things.isEmpty());

        // B is picked over A: A's layers and widget are gone; the Depth card offers to make B's (✦).
        depth.shown(b);
        drain();
        things.clear();
        depth.things(things);
        assertTrue(hasThing(things, ThingIds.DEPTH));
        assertFalse("no widget behind for B", hasThing(things, ThingIds.BEHIND));
        assertEquals(DepthRow.Trail.MAKE, depth.row().trail());
        assertFalse("the switch is off for B", rowSwitch().isChecked());
        assertEquals("A's layers are not drawn over B", "", host.layered.wantedId());

        // Done keeps B: A's make and choices are never written or set.
        assertNull("Done takes no write for A", depth.doneWrite());
        depth.leaving(true);
        assertEquals("", LayeredPhotoWallpaper.activeId(prefs));
        assertEquals(0, host.landed);
    }

    /** The end of the wallpaper's commit job: {@code write} runs, the outcome is heard, the write is told it is over. */
    private void commit(EditWallpaper.Outcome outcome, EditWallpaper.DoneWrite write) {
        boolean wrote = write.runIf(outcome);
        EditWallpaper.Outcome result = outcome.after(Collections.singletonList(write),
            wrote ? Collections.singletonList(write) : Collections.<EditWallpaper.DoneWrite>emptyList());
        depth.committed(result);
        write.finished(result);
    }

    @Test public void doneSetsTheDraftOnlyWhenItsOwnPhotoLanded() throws IOException {
        File a = photo("a.jpg");
        File b = photo("b.jpg");
        open();
        makeFor(a, "m1");
        EditWallpaper.DoneWrite write = depth.doneWrite();
        assertNotNull(write);
        assertFalse("another photo set: nothing written", write.runIf(EditWallpaper.Outcome.set(b)));
        assertTrue(writes.calls.isEmpty());
        assertTrue("its own photo set: written", write.runIf(EditWallpaper.Outcome.set(a)));
        assertEquals(Collections.singletonList("apply m1 after 0 set"), writes.calls);
    }

    @Test public void doneThatSetNoPhotoWritesNothing() throws IOException {
        File a = photo("a.jpg");
        open();
        makeFor(a, "m1");
        EditWallpaper.DoneWrite write = depth.doneWrite();
        assertNotNull(write);
        depth.leaving(true);
        depth.attach(null);
        assertTrue("the preview waits for the outcome", host.layered.previewing());
        commit(EditWallpaper.Outcome.of(EditWallpaper.Outcome.Kind.KEPT), write);
        assertTrue(writes.calls.isEmpty());
        assertFalse(host.layered.previewing());
    }

    /**
     * A photo chosen again (a recent one, or the same picture imported again) comes back plain,
     * Depth effects off; the switch then takes back the layers made of it, and nothing is made.
     */
    @Test public void aPhotoChosenAgainStaysPlainUntilTheSwitchTakesBackItsSavedLayers() throws IOException {
        made("old", LayeredStore.Front.DEPTH, 0.4f, DepthLook.FIRST_CLOCK);
        maker.savedByMark.put((byte) 7, "old");
        open();
        File again = photo("again.png", (byte) 7);
        depth.shown(again);
        drain();
        DepthDraft.Values now = depth.values();
        assertNotNull(now);
        assertFalse("choosing it leaves Depth effects off", now.on);
        assertFalse(rowSwitch().isChecked());
        assertEquals(0, maker.starts);

        rowSwitch().setChecked(true);
        drain();
        now = depth.values();
        assertTrue("the switch turns Depth effects on for it", now.on);
        assertEquals("old", now.id);
        assertEquals(again, now.photo);
        assertEquals("with the front it was left with", 0.4f, now.level, 0f);
        assertEquals("nothing is made again", 0, maker.starts);
        assertTrue("the row is the made one's, its switch on", rowSwitch().isChecked());

        // Undo takes Depth effects off again and the photo stays.
        assertTrue(journal.undo());
        drain();
        assertFalse(depth.values().on && "old".equals(depth.values().id));

        // A photo never made stays as it is.
        File fresh = photo("fresh.png", (byte) 8);
        depth.shown(fresh);
        drain();
        assertFalse(rowSwitch().isChecked());
        assertEquals(0, maker.starts);
    }

    /**
     * Edit mode opened on a Layered wallpaper, Depth effects on: a recent copy of the same photo
     * chosen then is not the draft's, so it comes back plain and Done sets it plain; the switch
     * takes the wallpaper's layers back for it.
     */
    @Test public void aRecentCopyOfTheLayeredWallpaperStaysPlainUntilTheSwitch() throws IOException {
        made("act", LayeredStore.Front.SUBJECT, Float.NaN, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        maker.savedByMark.put((byte) 7, "act");
        open();
        drain();
        assertTrue("edit mode opens with the wallpaper's Depth effects on", depth.values().on);

        File copy = photo("copy.png", (byte) 7);
        depth.shown(copy);
        drain();
        assertFalse("the copy comes back plain", rowSwitch().isChecked());
        assertNull("Done sets it plain", depth.doneWrite());

        rowSwitch().setChecked(true);
        drain();
        DepthDraft.Values now = depth.values();
        assertTrue(now.on);
        assertEquals("act", now.id);
        assertEquals(copy, now.photo);
        assertEquals("nothing is made again", 0, maker.starts);
    }

    @Test public void savedLayersAreNotTakenBackOverTheCardsStop() throws IOException {
        made("old", LayeredStore.Front.SUBJECT, Float.NaN, DepthLook.FIRST_CLOCK);
        maker.savedByMark.put((byte) 7, "old");
        open();
        // The switch turned on and the card's Stop pressed while the answer is on its way: the
        // layers are not taken back.
        depth.shown(photo("again2.png", (byte) 7));
        rowSwitch().setChecked(true);
        depth.stop();
        drain();
        assertFalse(depth.values().on && "old".equals(depth.values().id));
        assertEquals(0, maker.starts);
    }

    /** Layers a make gave and Undo took off stay off when an Undo shows the photo again. */
    @Test public void anUndoneMakeStaysOffWhenAnUndoShowsItsPhotoAgain() throws IOException {
        File a = photo("a.jpg", (byte) 7);
        open();
        makeFor(a, "m1");
        assertTrue(depth.values().on);
        // From now the store answers with the made one for this photo.
        maker.savedByMark.put((byte) 7, "m1");
        assertTrue(journal.undo());
        drain();
        assertFalse(depth.values().on && "m1".equals(depth.values().id));
        depth.shown(photo("b.jpg", (byte) 8));
        drain();
        depth.shown(a);
        drain();
        assertFalse("what Undo took off stays off", depth.values().on && "m1".equals(depth.values().id));
    }

    /** A new make clears out old Layered photos, never one this visit has had in its draft. */
    @Test public void aNewMakeLeavesWhatTheVisitHoldsInTheStore() throws IOException {
        made("act", LayeredStore.Front.SUBJECT, Float.NaN, DepthLook.FIRST_CLOCK);
        made("old", LayeredStore.Front.SUBJECT, Float.NaN, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        maker.savedByMark.put((byte) 7, "old");
        open();
        // A photo chosen again takes its old layers back by the switch; then another photo is made.
        depth.shown(photo("again.png", (byte) 7));
        rowSwitch().setChecked(true);
        drain();
        assertEquals("old", depth.values().id);
        makeFor(photo("fresh.png", (byte) 8), "m1");
        assertEquals(1, maker.roomKept.size());
        assertTrue(maker.roomKept.get(0).toString(), maker.roomKept.get(0).contains("old"));
        assertTrue(maker.roomKept.get(0).contains("act"));
    }

    /** Among several made of one photo, the wallpaper Home has now is the one asked for first. */
    @Test public void theLookupPrefersTheLayeredPhotoThatIsTheWallpaperNow() throws IOException {
        made("act", LayeredStore.Front.SUBJECT, Float.NaN, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        open();
        depth.shown(photo("again.png", (byte) 7));
        rowSwitch().setChecked(true);
        drain();
        assertEquals("act", maker.lastPrefer);
    }

    @Test public void doneAfterAPhotoTookItsLayersBackSetsThatLayeredPhoto() throws IOException {
        made("old", LayeredStore.Front.SUBJECT, Float.NaN, DepthLook.FIRST_CLOCK);
        maker.savedByMark.put((byte) 7, "old");
        open();
        File again = photo("again.png", (byte) 7);
        depth.shown(again);
        rowSwitch().setChecked(true);
        drain();
        EditWallpaper.DoneWrite write = depth.doneWrite();
        assertNotNull(write);
        depth.leaving(true);
        depth.attach(null);
        commit(EditWallpaper.Outcome.set(again), write);
        drain();
        assertEquals(1, writes.calls.size());
        assertTrue(writes.calls.get(0), writes.calls.get(0).startsWith("apply old "));
        assertEquals(0, maker.starts);
    }

    /** The switch on the wallpaper Home already has takes back its saved layers: no download, no make. */
    @Test public void theSwitchTakesBackSavedLayersOfTheWallpaperHomeHas() throws IOException {
        made("old", LayeredStore.Front.SUBJECT, Float.NaN, DepthLook.FIRST_CLOCK);
        maker.savedByMark.put((byte) 7, "old");
        env.kept = photo("kept.png", (byte) 7);
        open();
        drain();
        assertFalse(rowSwitch().isChecked());
        rowSwitch().setChecked(true);
        drain();
        assertEquals("nothing is made again", 0, maker.starts);
        DepthDraft.Values now = depth.values();
        assertTrue(now.on);
        assertEquals("old", now.id);
        assertNull("it is the committed picture's", now.photo);
        close(true);
        drain();
        assertEquals(java.util.Arrays.asList("apply old after 0 set"), writes.calls);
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
        made("act", LayeredStore.Front.DEPTH, 0.7f, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        byte[] ramp = new byte[16 * 16];
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) ramp[y * 16 + x] = (byte) (x * 16);
        planes.depth = new LayeredPlanes.Gray(ramp, 16, 16);
        // The pictures a front makes are told apart by their bounds: the front's own.
        List<LayeredPhotoPictures.Front> fronts = new ArrayList<>();
        host.layered.setFrontLoader((id, dir, placement, budget, front) -> {
            fronts.add(front);
            return new LayeredPhotoPictures.Load(LayeredPhotoPictures.Status.MADE,
                frontPictures(id, front, placement.frameWidth, placement.frameHeight));
        });
        open();
        host.syncLayered();
        Rect stored = new Rect(host.layered.pictures().subjectBounds);
        select(ThingIds.DEPTH);
        drain();
        byte[] was = depth.outlineForTest();
        assertNotNull("the subject is outlined while Depth is selected", was);

        depth.change(depth.values().withLevel(0.3f));
        drain();
        byte[] cut = depth.outlineForTest();
        assertNotNull(cut);
        assertFalse("a depth cut moves the displayed foreground", java.util.Arrays.equals(was, cut));
        assertEquals("the cut-out subject is made again from the new front", 1, fronts.size());
        assertTrue(java.util.Arrays.equals(com.termux.ai.LayeredRecut.cut(ramp, 16, 16, 0.3f),
            fronts.get(0).expanded()));
        assertEquals("the live screen draws it in front of the clock", boundsOf(fronts.get(0)),
            host.layered.pictures().subjectBounds);
        assertTrue(host.backdrop.layeredPictures() == host.layered.pictures());
        assertEquals("not committed", 0.7f, LayeredStore.readChoices(
            LayeredStore.dirIn(LayeredStore.rootIn(app.getFilesDir()), "act")).level, 0f);

        assertTrue(journal.undo());
        drain();
        assertTrue("Undo restores the prior foreground", java.util.Arrays.equals(was, depth.outlineForTest()));
        assertNull(host.layered.previewFront());
        assertEquals("the stored subject is drawn again", stored, host.layered.pictures().subjectBounds);
        assertEquals("act", LayeredPhotoWallpaper.activeId(prefs));
    }

    @Test public void depthStepsSurviveARebuildOfTheWindow() throws IOException {
        made("act", LayeredStore.Front.DEPTH, 0.7f, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        open();
        DepthDraft.Values opened = depth.values();
        depth.change(depth.values().withLevel(0.3f));
        depth.change(depth.values().withTilt(true));
        BehindWidget c = depth.values().look.behind;
        depth.change(depth.values().withBehind(c.withBox(c.across, 0.42f, c.width, c.shape)));
        drain();
        assertEquals(3, journal.size());
        DepthDraft.Values edited = depth.values();

        // The window is rebuilt: edit mode parks the providers and saves the order, the old visit ends.
        depth.park();
        String saved = journal.save();
        close(false);

        EditJournal rebuilt = new EditJournal();
        rebuilt.restore(saved);
        EditWallpaper wallpaper2 = new EditWallpaper(new PendingWallpaper(port), env, () -> { });
        DepthEffects depth2 = new DepthEffects(app, host, wallpaper2, maker, planes, Runnable::run, writes);
        wallpaper2.attach(rebuilt);
        depth2.attach(rebuilt);
        drain();

        assertEquals("the draft stands where it stood", edited, depth2.values());
        assertEquals("every step is the new window's", 3, rebuilt.size());
        assertTrue(rebuilt.undo());
        assertEquals(0.3f, depth2.values().level, 0f);
        assertTrue(depth2.values().look.tilt);
        assertEquals(c.height, depth2.values().look.behind.height, 0f);
        assertTrue(rebuilt.undo());
        assertFalse(depth2.values().look.tilt);
        assertEquals(EditJournal.RevertResult.DONE, rebuilt.revert());
        assertEquals(opened, depth2.values());
        assertEquals(0, rebuilt.size());
        assertFalse(rebuilt.canUndo());
    }

    /** A rebuilt window's Depth effects attached to a fresh journal, as edit mode reopens. */
    private DepthEffects rebuiltWindow(EditJournal rebuilt) {
        EditWallpaper wallpaper2 = new EditWallpaper(new PendingWallpaper(port), env, () -> { });
        DepthEffects depth2 = new DepthEffects(app, host, wallpaper2, maker, planes, Runnable::run, writes);
        wallpaper2.attach(rebuilt);
        depth2.attach(rebuilt);
        drain();
        return depth2;
    }

    private DepthDraft.Values openedAndEdited() throws IOException {
        made("act", LayeredStore.Front.DEPTH, 0.7f, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        open();
        DepthDraft.Values opened = depth.values();
        depth.change(depth.values().withLevel(0.3f));
        depth.change(depth.values().withTilt(true));
        drain();
        return opened;
    }

    @Test public void aParkTheWindowResumedFromIsNotTakenByALaterVisit() throws IOException {
        openedAndEdited();
        // The app stopped (park) and came back in the same window: the park is let go, then Done.
        depth.park();
        depth.unpark();
        close(true);

        EditJournal later = new EditJournal();
        DepthEffects depth2 = rebuiltWindow(later);
        assertEquals("a dead visit is not taken back", 0, later.size());
    }

    @Test public void aParkTheSameWindowReopensInPlaceIsTakenBack() throws IOException {
        openedAndEdited();
        DepthDraft.Values edited = depth.values();
        // A theme change or a turn of the phone rebuilds edit mode in this window: park, leave, reopen.
        depth.park();
        depth.keepParkForReopen();
        String saved = journal.save();
        close(false);

        EditJournal rebuilt = new EditJournal();
        rebuilt.restore(saved);
        wallpaper.attach(rebuilt);
        depth.attach(rebuilt);
        drain();
        assertEquals("the draft stands where it stood", edited, depth.values());
        assertEquals("every step is the reopened visit's", 2, rebuilt.size());
    }

    @Test public void aParkTheSameWindowDidNotAskToKeepIsStillLetGo() throws IOException {
        openedAndEdited();
        depth.park();
        close(false);

        EditJournal later = new EditJournal();
        wallpaper.attach(later);
        depth.attach(later);
        drain();
        assertEquals("a resumed visit is not taken back", 0, later.size());
    }

    @Test public void aParkIsNotTakenWhenThePhotoChangedAfterTheRebuild() throws IOException {
        openedAndEdited();
        depth.park();
        close(false);
        made("other", LayeredStore.Front.DEPTH, 0.7f, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "other").commit();

        EditJournal rebuilt = new EditJournal();
        DepthEffects depth2 = rebuiltWindow(rebuilt);
        assertEquals(0, rebuilt.size());
        assertEquals("other", depth2.values().id);
    }

    @Test public void aParkDroppedByARebuildThatDidNotReopenIsNotTaken() throws IOException {
        openedAndEdited();
        depth.park();
        close(false);
        // The rebuilt window did not reopen edit mode; a later visit on the same photo starts clean.
        DepthEffects.dropParked();

        EditJournal later = new EditJournal();
        rebuiltWindow(later);
        assertEquals("a dead visit is not taken back", 0, later.size());
    }

    @Test public void aParkWithNoPhotoIsNotTaken() throws IOException {
        openedAndEdited();
        depth.park();
        close(false);
        prefs.edit().remove(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO).commit();

        EditJournal rebuilt = new EditJournal();
        rebuiltWindow(rebuilt);
        assertEquals(0, rebuilt.size());
    }

    /** Where {@code front} is not zero, as frame pixels (the test's frame is the photo's size). */
    private static Rect boundsOf(LayeredPhotoPictures.Front front) {
        Rect out = new Rect();
        byte[] plane = front.expanded();
        for (int y = 0; y < front.height; y++) {
            for (int x = 0; x < front.width; x++) {
                if (plane[y * front.width + x] == 0) continue;
                if (out.isEmpty()) out.set(x, y, x + 1, y + 1);
                else out.union(x, y, x + 1, y + 1);
            }
        }
        return out;
    }

    private static LayeredPhotoPictures frontPictures(String id, LayeredPhotoPictures.Front front, int frameW,
                                                      int frameH) {
        Bitmap patch = Bitmap.createBitmap(30, 50, Bitmap.Config.ARGB_8888);
        Bitmap mask = Bitmap.createBitmap(15, 25, Bitmap.Config.ALPHA_8);
        return new LayeredPhotoPictures(id, patch, mask, new Matrix(), boundsOf(front), frameW, frameH);
    }

    @Test public void subjectTapsUpdateTheDisplayedForegroundAndUndo() throws IOException {
        made("act", LayeredStore.Front.SUBJECT, Float.NaN, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        byte[] auto = new byte[8 * 8];
        for (int y = 2; y < 6; y++) for (int x = 2; x < 6; x++) auto[y * 8 + x] = (byte) 255;
        byte[] object = new byte[8 * 8];
        for (int y = 0; y < 2; y++) for (int x = 0; x < 2; x++) object[y * 8 + x] = (byte) 255;
        LayeredPlanes.Taps loaded = new LayeredPlanes.Taps();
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

    /**
     * Start over takes the taps off a depth cut and keeps the cut its make chose: nothing on the
     * card moves the level, and an untouched photo has nothing to start over (review, 2026-12-19).
     */
    @Test public void startOverKeepsADepthCutsLevel() throws IOException {
        made("act", LayeredStore.Front.DEPTH, 0.3f, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        open();
        assertFalse("nothing to start over", depth.canStartOver());
        List<LayeredTaps.Tap> taps = new ArrayList<>();
        taps.add(new LayeredTaps.Tap(1, 0.1f, 0.1f, true));
        depth.change(depth.values().withTaps(taps));
        assertTrue(depth.canStartOver());
        depth.reset();
        assertTrue(depth.values().taps.isEmpty());
        assertEquals("the make's cut stays", 0.3f, depth.values().level, 0f);
    }

    @Test public void stopWinsOverQueuedCompletion() throws IOException {
        File tried = photo("a.jpg");
        made("m1", LayeredStore.Front.SUBJECT, Float.NaN, DepthLook.FIRST_CLOCK);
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

        // The maker reports Done; the choices are being read on the worker when Stop is pressed.
        maker.fire("m1", LayeredMaker.Phase.DONE);
        while (!env.worker.isEmpty()) env.worker.poll().run();
        depth.stop();
        drain();

        assertFalse("the delayed completion does not turn it back on", rowSwitch().isChecked());
        assertFalse(depth.values().on);
        assertTrue(host.selected.isEmpty());
        assertFalse(host.layered.previewing());
    }

    @Test public void aWidgetPutBehindNothingDrawsLiveAndBackTakesItOff() throws IOException {
        made("act", LayeredStore.Front.SUBJECT, Float.NaN, null);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        open();
        host.syncLayered();
        assertNull("saved with nothing behind", host.backdrop.behindScene());

        depth.change(depth.values().withBehind(DepthLook.FIRST_CLOCK));
        drain();
        assertNotNull("the widget draws at once", host.backdrop.behindScene());
        List<Thing> things = new ArrayList<>();
        depth.things(things);
        assertTrue("and can be selected", hasThing(things, ThingIds.BEHIND));

        depth.leaving(false);
        depth.attach(null);
        drain();
        assertNull("Back takes it off again", host.backdrop.behindScene());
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

    @Test public void aMakeTakesTheFramedPhotosHomeViewWithIt() throws IOException {
        File tried = photo("framed.jpg");
        com.termux.app.chrome.WallCanvasRecord.write(tried, new com.termux.app.chrome.WallCanvasRecord(
            4000, 2000, new int[] {800, 400, 1300, 1400}, 4000, 2000, new int[] {0, 0, 4000, 2000}));
        open();
        env.kept = tried;
        depth.shown(tried);
        drain();
        rowSwitch().setChecked(true);
        drain();
        agreeDownload();
        env.worker.poll().run();
        assertNotNull(maker.lastPhoto);
        assertTrue("the make's copy carries the home view",
            com.termux.app.chrome.WallCanvasRecord.fileFor(maker.lastPhoto).isFile());
    }

    @Test public void aMakeFromThePhotoOnHomeKeepsItsFraming() throws IOException {
        // No tried photo: the make is the kept original's, which keeps the framing beside it.
        File kept = photo("kept.jpg");
        com.termux.app.chrome.WallCanvasRecord.write(kept, new com.termux.app.chrome.WallCanvasRecord(
            4000, 2000, new int[] {800, 400, 1300, 1400}, 4000, 2000, new int[] {0, 0, 4000, 2000}));
        env.kept = kept;
        open();
        depth.shown(null);
        drain();
        rowSwitch().setChecked(true);
        drain();
        agreeDownload();
        env.worker.poll().run();
        assertNotNull(maker.lastPhoto);
        assertTrue("the make's copy carries the home view",
            com.termux.app.chrome.WallCanvasRecord.fileFor(maker.lastPhoto).isFile());
    }

    @Test public void anOriginalKeptWithoutAHomeViewTakesHomesWhenItFits() throws IOException {
        File photo = new File(tmp.getRoot(), "old-original.png");
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(40, 20,
            android.graphics.Bitmap.Config.ARGB_8888);
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(photo)) {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
        }
        File home = new File(tmp.getRoot(), "home-exact.png");
        File copy = new File(tmp.getRoot(), "depth-source-1.png");
        com.termux.app.chrome.WallCanvasRecord framing = new com.termux.app.chrome.WallCanvasRecord(
            40, 20, new int[] {8, 4, 13, 14}, 40, 20, new int[] {0, 0, 40, 20});
        com.termux.app.chrome.WallCanvasRecord.write(home, framing);
        DepthEffects.homeViewFromHome(photo, copy, home);
        assertEquals(framing, com.termux.app.chrome.WallCanvasRecord.read(copy, 40, 20));

        // Home's view of another size is another picture's: nothing is taken.
        File other = new File(tmp.getRoot(), "depth-source-2.png");
        com.termux.app.chrome.WallCanvasRecord.write(home, new com.termux.app.chrome.WallCanvasRecord(
            80, 20, new int[] {8, 4, 13, 14}, 80, 20, new int[] {0, 0, 80, 20}));
        DepthEffects.homeViewFromHome(photo, other, home);
        assertFalse(com.termux.app.chrome.WallCanvasRecord.fileFor(other).exists());
    }

    @Test public void aMakeTheUserLeftComesBackFinishedOnItsDepthCard() throws IOException {
        env.kept = photo("kept.jpg", (byte) 9);
        // The folder holds the committed picture's bytes: that is what makes it this photo's.
        maker.savedByMark.put((byte) 9, "m9");
        open();
        startMake("m9");
        assertEquals(1, maker.starts);
        // Back while it makes; it finishes, and its notice brings edit mode back.
        close(false);
        drain();
        made("m9", LayeredStore.Front.SUBJECT, Float.NaN, DepthLook.FIRST_CLOCK);
        DepthEffects.offerResume("m9");
        open();
        assertEquals("no make runs again", 1, maker.starts);
        assertTrue(host.selected.contains(ThingIds.DEPTH));
        assertTrue(depth.values().on);
        assertEquals("m9", depth.values().id);
        assertEquals("set on Done, not before", "", LayeredPhotoWallpaper.activeId(prefs));
    }

    @Test public void noticeDoesNotAdoptMakeForDifferentPhoto() throws IOException {
        // A make of a tried photo, left with Back: the photo went with the visit.
        open();
        File tried = photo("tried.jpg");
        depth.shown(tried);
        drain();
        startMake("m5");
        close(false);
        drain();
        made("m5", LayeredStore.Front.SUBJECT, Float.NaN, DepthLook.FIRST_CLOCK);
        DepthEffects.offerResume("m5");
        open();
        assertFalse("the tried photo's make is not this photo's", depth.values().on);
        assertTrue(host.selected.isEmpty());
        assertFalse("nothing previews", host.layered.previewing());
        close(true);
        drain();
        assertTrue("Done sets nothing over Home", writes.calls.isEmpty());

        // A make of Home's picture, and Home changed while it ran.
        File kept = photo("kept.jpg", (byte) 7);
        env.kept = kept;
        open();
        startMake("m6");
        close(false);
        drain();
        // Home's picture was replaced: the folder no longer holds the kept original's bytes.
        env.kept = photo("replaced.jpg", (byte) 8);
        maker.savedByMark.put((byte) 7, "m6");
        made("m6", LayeredStore.Front.SUBJECT, Float.NaN, DepthLook.FIRST_CLOCK);
        DepthEffects.offerResume("m6");
        open();
        assertFalse("another picture is Home now", depth.values().on);
        assertFalse(host.layered.previewing());
        close(true);
        drain();
        assertTrue(writes.calls.isEmpty());
    }

    @Test public void photoChangeDuringMakeGateCannotMislabelSource() throws IOException {
        File a = photo("a.jpg", (byte) 10);
        File b = photo("b.jpg", (byte) 20);
        open();
        depth.shown(a);
        drain();
        rowSwitch().setChecked(true);
        drain();
        // The download is agreed for A; before the worker starts the make, B shows.
        agreeDownload();
        assertEquals(0, maker.starts);
        depth.shown(b);
        drain();
        assertEquals(1, maker.starts);
        assertEquals("the make reads A, the photo it was asked for", 10, markOf(maker.lastPhoto));

        // It finishes: its layers are A's, and not drawn over B.
        made("m1", LayeredStore.Front.SUBJECT, Float.NaN, DepthLook.FIRST_CLOCK);
        maker.fire("m1", LayeredMaker.Phase.DONE);
        drain();
        assertEquals(a, depth.values().photo);
        assertEquals("", host.layered.wantedId());
    }

    // ---- Round 3: the engine's watcher, which photo landed, the front ----

    @Test public void pickerAndDoneNotifyDepth() throws IOException {
        open();
        assertFalse("no photo of ours yet", rowSwitch().isEnabled());

        // A pick through the engine: once it shows, Depth effects can be made from it.
        File picked = photo("a.jpg");
        wallpaper.show(picked, false, null);
        drain();
        assertTrue("the preview reached Depth effects", rowSwitch().isEnabled());

        // Its Undo through the journal: the committed picture again, which has none.
        journal.undo();
        drain();
        assertFalse("the Undo reached Depth effects", rowSwitch().isEnabled());

        // Picked again and made: the draft is for the copy the engine shows.
        wallpaper.show(picked, false, null);
        drain();
        made("m1", LayeredStore.Front.SUBJECT, Float.NaN, DepthLook.FIRST_CLOCK);
        startMake("m1");
        maker.fire("m1", LayeredMaker.Phase.DONE);
        drain();
        File shown = depth.values().photo;
        assertNotNull("made from the tried photo", shown);
        assertTrue(shown.getName().startsWith("p-"));
        assertEquals("its layers preview", "m1", host.layered.wantedId());
        assertEquals(0, port.phoneSets);

        // Done, as edit mode closes: the photo is set first, then its layers.
        close(true);
        assertTrue("nothing is written before the photo lands", writes.calls.isEmpty());
        drain();
        assertEquals(1, port.phoneSets);
        assertEquals(Collections.singletonList("apply m1 after 1 set"), writes.calls);
        assertEquals(1, host.landed);
    }

    @Test public void doneWithDifferentLandedPhotoSkipsWrite() throws IOException {
        File a = photo("a.jpg");
        File b = photo("b.jpg");
        open();
        makeFor(a, "m1");
        assertTrue(host.layered.previewing());
        EditWallpaper.DoneWrite write = depth.doneWrite();
        assertNotNull(write);
        depth.leaving(true);
        depth.attach(null);
        // B reached the worker before its preview reached the main thread: Done set B.
        commit(EditWallpaper.Outcome.set(b), write);
        drain();
        assertTrue("A's layers are not put on B", writes.calls.isEmpty());
        assertFalse("the preview is let go", host.layered.previewing());
        assertEquals(0, host.landed);
    }

    @Test public void doneWritesTheCutAndSetsTheLayeredPhoto() throws IOException {
        made("act", LayeredStore.Front.DEPTH, 0.7f, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        open();
        depth.change(depth.values().withLevel(0.3f).withTilt(true));
        drain();
        close(true);
        drain();
        assertEquals(java.util.Arrays.asList("front act 0.3 taps 0", "apply act after 0 set"), writes.calls);
        assertTrue("the look Done owns is written with the cut", DepthLookStore.read(prefs).tilt);
        assertEquals(1, host.landed);
        assertFalse(host.layered.previewing());
    }

    /** The slider is on a subject photo too: it cuts the depth map, and the reset arrow brings the subject back. */
    @Test public void theSliderCutsASubjectPhotoAndResetBringsTheSubjectBack() throws IOException {
        made("act", LayeredStore.Front.SUBJECT, Float.NaN, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        planes.taps = subjectTaps();
        byte[] down = new byte[8 * 8];
        for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) down[y * 8 + x] = (byte) (y * 32);
        planes.depths.put("act", new LayeredPlanes.Gray(down, 8, 8));
        open();
        select(ThingIds.DEPTH);
        drain();
        assertFalse("it opens on the subject found", depth.depthCut());
        assertTrue(depth.tappable());
        byte[] subject = depth.outlineForTest();
        assertNotNull(subject);

        depth.change(depth.values().withLevel(0.5f));
        drain();
        assertTrue(depth.depthCut());
        assertTrue("taps still choose over the cut", depth.tappable());
        byte[] edge = DepthEffects.outlineOf(com.termux.ai.LayeredRecut.cut(down, 8, 8, 0.5f), 8, 8).pixels;
        assertTrue("the cut is outlined, not the subject", java.util.Arrays.equals(edge, depth.outlineForTest()));

        depth.reset();
        drain();
        assertTrue("back to the subject found", Float.isNaN(depth.values().level));
        assertFalse(depth.depthCut());
        assertTrue(java.util.Arrays.equals(subject, depth.outlineForTest()));

        assertTrue(journal.undo());
        drain();
        close(true);
        drain();
        assertEquals("one write for the cut and its taps",
            java.util.Arrays.asList("front act 0.5 taps 0", "apply act after 0 set"), writes.calls);
    }

    /** Where the make found the photo's objects, taps choose over a cut with no subject behind it. */
    @Test public void aCutWithNoSubjectBehindItTakesTapsWhereTheObjectsWereFound() throws IOException {
        made("act", LayeredStore.Front.DEPTH, 0.5f, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        LayeredPlanes.Taps loaded = subjectTaps();
        loaded.autoPlane = null;
        loaded.tapFeatures = true;
        planes.taps = loaded;
        byte[] down = new byte[8 * 8];
        for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) down[y * 8 + x] = (byte) (y * 32);
        planes.depths.put("act", new LayeredPlanes.Gray(down, 8, 8));
        open();
        select(ThingIds.DEPTH);
        drain();
        assertTrue(depth.tappable());
        byte[] was = depth.outlineForTest();
        assertNotNull(was);
        List<LayeredTaps.Tap> taps = new ArrayList<>();
        taps.add(new LayeredTaps.Tap(1, 0.1f, 0.1f, true));
        depth.change(depth.values().withTaps(taps));
        drain();
        assertFalse("the tapped object joins the cut", java.util.Arrays.equals(was, depth.outlineForTest()));
        close(true);
        drain();
        assertEquals(java.util.Arrays.asList("front act 0.5 taps 1", "apply act after 0 set"), writes.calls);
    }

    @Test public void switchingMakeReloadsForeground() throws IOException {
        ArrayDeque<Runnable> tapsQueue = new ArrayDeque<>();
        depth = new DepthEffects(app, host, wallpaper, maker, planes, tapsQueue::add, writes);
        made("act", LayeredStore.Front.DEPTH, 0.5f, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        // A's nearness rises left to right, B's top to bottom: their fronts differ.
        byte[] across = new byte[16 * 16];
        byte[] down = new byte[16 * 16];
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                across[y * 16 + x] = (byte) (x * 16);
                down[y * 16 + x] = (byte) (y * 16);
            }
        }
        planes.depths.put("act", new LayeredPlanes.Gray(across, 16, 16));
        planes.depths.put("m2", new LayeredPlanes.Gray(down, 16, 16));
        byte[] edgeA = DepthEffects.outlineOf(com.termux.ai.LayeredRecut.cut(across, 16, 16, 0.5f), 16, 16).pixels;
        byte[] edgeB = DepthEffects.outlineOf(com.termux.ai.LayeredRecut.cut(down, 16, 16, 0.5f), 16, 16).pixels;
        open();
        select(ThingIds.DEPTH);
        // A's front is being read (its tap planes and its depth map) when B is made and adopted.
        assertEquals(2, tapsQueue.size());
        File tried = photo("t.jpg");
        depth.shown(tried);
        drain();
        made("m2", LayeredStore.Front.DEPTH, 0.5f, DepthLook.FIRST_CLOCK);
        startMake("m2");
        maker.fire("m2", LayeredMaker.Phase.DONE);
        drain();
        assertEquals("m2", depth.values().id);
        runTaps(tapsQueue);
        assertTrue("B outlines its own front, not A's late one",
            java.util.Arrays.equals(edgeB, depth.outlineForTest()));

        // Undo of the make: A again, with A's front.
        journal.undo();
        drain();
        assertEquals("act", depth.values().id);
        runTaps(tapsQueue);
        assertTrue(java.util.Arrays.equals(edgeA, depth.outlineForTest()));
    }

    @Test public void motionWinDropsCommittedPictureDraft() throws IOException {
        made("act", LayeredStore.Front.DEPTH, 0.7f, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        open();
        depth.change(depth.values().withLevel(0.3f));
        drain();
        // A video or shader chosen last wins Done: the committed picture is not what stays.
        wallpaper.setMotion(new EditWallpaper.Motion() {
            @Override public boolean pending() {
                return true;
            }

            @Override public void commit() {
            }
        });
        close(true);
        drain();
        assertTrue("no layers over the video", writes.calls.isEmpty());
        assertEquals(0, host.landed);
        assertFalse("the preview is let go", host.layered.previewing());
        assertEquals("act", LayeredPhotoWallpaper.activeId(prefs));
    }

    @Test public void failedSetDropsDraft() throws IOException {
        File a = photo("a.jpg");
        open();
        makeFor(a, "m1");
        EditWallpaper.DoneWrite write = depth.doneWrite();
        assertNotNull(write);
        depth.leaving(true);
        depth.attach(null);
        commit(EditWallpaper.Outcome.of(EditWallpaper.Outcome.Kind.FAILED), write);
        assertTrue(writes.calls.isEmpty());
        assertFalse(host.layered.previewing());
    }

    @Test public void notOursSetDropsDraft() throws IOException {
        File a = photo("a.jpg");
        open();
        makeFor(a, "m1");
        EditWallpaper.DoneWrite write = depth.doneWrite();
        assertNotNull(write);
        depth.leaving(true);
        depth.attach(null);
        commit(EditWallpaper.Outcome.of(EditWallpaper.Outcome.Kind.NOT_OURS), write);
        assertTrue(writes.calls.isEmpty());
        assertEquals(0, host.landed);
        assertFalse(host.layered.previewing());
    }

    @Test public void aFailedFrontRemakeKeepsThePictures() throws IOException {
        made("act", LayeredStore.Front.DEPTH, 0.7f, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        byte[] ramp = new byte[16 * 16];
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) ramp[y * 16 + x] = (byte) (x * 16);
        planes.depth = new LayeredPlanes.Gray(ramp, 16, 16);
        host.layered.setFrontLoader((id, dir, placement, budget, front) ->
            new LayeredPhotoPictures.Load(LayeredPhotoPictures.Status.FAILED, null));
        open();
        host.syncLayered();
        select(ThingIds.DEPTH);
        drain();
        depth.change(depth.values().withLevel(0.3f));
        drain();
        LayeredPhotoPictures stored = host.layered.pictures();
        assertNotNull(stored);
        depth.change(depth.values().withLevel(0.2f));
        drain();
        assertTrue("the subject is not lost to a failed remake", host.layered.pictures() == stored);
        assertFalse("what is drawn still stands on the stored subject", host.layered.frontActive());
        assertNull("a later sync makes what shows", host.layered.previewFront());
    }

    @Test public void noFullSizeFrontOutsideBudget() throws IOException {
        made("act", LayeredStore.Front.DEPTH, 0.7f, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        int w = 64;
        int h = 64;
        byte[] ramp = new byte[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) ramp[y * w + x] = (byte) (x * 4);
        planes.depth = new LayeredPlanes.Gray(ramp, w, h);
        List<Long> budgets = new ArrayList<>();
        host.layered.setFrontLoader((id, dir, placement, budget, front) -> {
            budgets.add(budget);
            return new LayeredPhotoPictures.Load(LayeredPhotoPictures.Status.MADE,
                frontPictures(id, front, placement.frameWidth, placement.frameHeight));
        });
        open();
        host.syncLayered();
        select(ThingIds.DEPTH);
        drain();
        depth.change(depth.values().withLevel(0.5f));
        drain();
        LayeredPhotoPictures.Front held = host.layered.previewFront();
        assertNotNull("the edited front is kept for the visit", held);
        assertTrue(held.plane.length + " bytes", held.plane.length > 0 && held.plane.length < w * h);
        assertEquals("it is charged against the pictures' budget, with the visit's planes",
            held.bytes() + depth.visitBytes(), host.layered.frontBytes());
        assertTrue("the front loader was offered what the planes leave of the budget",
            budgets.get(budgets.size() - 1) <= 24L * 1024 * 1024 - held.bytes());

        // A front all in front, larger than its share, is kept smaller, still the photo's shape.
        int big = 3000;
        byte[] all = new byte[big * big];
        java.util.Arrays.fill(all, (byte) 255);
        LayeredPhotoPictures.Front whole = LayeredPhotoPictures.Front.of(all, big, big);
        assertTrue(whole.bytes() + " bytes", whole.bytes() <= LayeredPhotoPictureStore.FRONT_BYTES);
        assertTrue(LayeredPhotoPictures.registers(big, big, whole.width, whole.height));

        // Back: nothing is held.
        close(false);
        drain();
        assertNull(host.layered.previewFront());
        assertEquals(0L, host.layered.frontBytes());
    }

    @Test public void aFrontCutWhileParkedIsDrawnWhenTheDraftGoesLive() throws IOException {
        ArrayDeque<Runnable> tapsQueue = new ArrayDeque<>();
        depth = new DepthEffects(app, host, wallpaper, maker, planes, tapsQueue::add, writes);
        made("act", LayeredStore.Front.DEPTH, 0.7f, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        byte[] ramp = new byte[16 * 16];
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) ramp[y * 16 + x] = (byte) (x * 16);
        planes.depth = new LayeredPlanes.Gray(ramp, 16, 16);
        List<LayeredPhotoPictures.Front> fronts = new ArrayList<>();
        host.layered.setFrontLoader((id, dir, placement, budget, front) -> {
            fronts.add(front);
            return new LayeredPhotoPictures.Load(LayeredPhotoPictures.Status.MADE,
                frontPictures(id, front, placement.frameWidth, placement.frameHeight));
        });
        open();
        host.syncLayered();
        select(ThingIds.DEPTH);
        runTaps(tapsQueue);
        fronts.clear();
        depth.change(depth.values().withLevel(0.2f));
        drain();
        // Another photo is tried while the cut runs: the draft is parked when the cut lands.
        depth.shown(photo("t.jpg"));
        drain();
        runTaps(tapsQueue);
        assertTrue("nothing is drawn for a parked draft", fronts.isEmpty());
        depth.shown(null);
        drain();
        assertFalse("the cut waits no longer once the draft is live", fronts.isEmpty());
    }

    // ---- Round 5: Done's write rides the wallpaper's own commit job ----

    /** A photo tried through the engine and made: the draft is for the copy the engine shows. */
    private void triedAndMade(String id) throws IOException {
        wallpaper.show(photo("a.jpg"), false, null);
        drain();
        made(id, LayeredStore.Front.SUBJECT, Float.NaN, DepthLook.FIRST_CLOCK);
        startMake(id);
        maker.fire(id, LayeredMaker.Phase.DONE);
        drain();
        assertEquals(id, depth.values().id);
    }

    @Test public void doneWriteRunsInTheCommitJobAfterSet() throws IOException {
        open();
        triedAndMade("m1");
        close(true);
        // The one job Done posts sets the photo and then its layers, with no trip to main between.
        assertEquals(1, env.worker.size());
        env.worker.poll().run();
        assertEquals(1, port.phoneSets);
        assertEquals(Collections.singletonList("apply m1 after 1 set"), writes.calls);
        drain();
        assertEquals(1, host.landed);
        assertFalse("the preview ends once the outcome is heard", host.layered.previewing());
    }

    @Test public void motionWinOrFailureRunsNoWrite() throws IOException {
        made("act", LayeredStore.Front.DEPTH, 0.7f, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        open();
        depth.change(depth.values().withLevel(0.3f));
        drain();
        wallpaper.setMotion(new EditWallpaper.Motion() {
            @Override public boolean pending() {
                return true;
            }

            @Override public void commit() {
            }
        });
        close(true);
        drain();
        assertTrue("no layers over the video", writes.calls.isEmpty());
        assertFalse(host.layered.previewing());
        wallpaper.setMotion(null);

        // A tried photo whose set fails: the phone keeps its wallpaper, and no layers go on.
        open();
        triedAndMade("m1");
        port.commitError = "wallpaper_failed";
        close(true);
        drain();
        assertEquals(0, port.phoneSets);
        assertTrue(writes.calls.isEmpty());
        assertEquals(0, host.landed);
        assertFalse(host.layered.previewing());
    }

    @Test public void reenteringEditModeBeforeOutcomeKeepsTheWrite() throws IOException {
        open();
        triedAndMade("m1");
        close(true);
        // Edit mode opens again before the commit job has run: Done's preview stays up meanwhile.
        wallpaper.attach(journal);
        depth.attach(journal);
        assertTrue(host.layered.previewing());
        drain();
        assertEquals(1, port.phoneSets);
        assertEquals(Collections.singletonList("apply m1 after 1 set"), writes.calls);
        assertEquals(1, host.landed);
    }

    @Test public void activityReleasedMidDoneStillWritesLayers() throws IOException {
        open();
        triedAndMade("m1");
        close(true);
        // The activity goes (rotation, theme) before the commit job has run.
        wallpaper.release();
        drain();
        assertEquals(1, port.phoneSets);
        assertEquals(Collections.singletonList("apply m1 after 1 set"), writes.calls);
    }

    @Test public void backWithCommittedPictureDraftWritesNothing() throws IOException {
        made("act", LayeredStore.Front.DEPTH, 0.7f, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        open();
        depth.change(depth.values().withLevel(0.3f).withTilt(true));
        drain();
        assertTrue(host.layered.previewing());
        close(false);
        drain();
        assertTrue(writes.calls.isEmpty());
        assertEquals(0, host.landed);
        assertFalse(host.layered.previewing());
        assertEquals(0.7f, LayeredStore.readChoices(
            LayeredStore.dirIn(LayeredStore.rootIn(app.getFilesDir()), "act")).level, 0f);
    }

    // ---- Round 6: nothing to get stuck ----

    /** A watcher that keeps what it hears. */
    private static final class SpyWatcher implements EditWallpaper.PhotoWatcher {
        final List<EditWallpaper.Outcome> heard = new ArrayList<>();

        @Override public void shown(@Nullable File tried) {
        }

        @Override public void committed(@NonNull EditWallpaper.Outcome outcome) {
            heard.add(outcome);
        }
    }

    @Test public void throwingWriteStillEndsPreviewAndPostsOutcome() throws IOException {
        open();
        triedAndMade("m1");
        SpyWatcher spy = new SpyWatcher();
        wallpaper.setPhotoWatcher(spy);
        writes.applyThrows = new OutOfMemoryError("write");
        close(true);
        drain();
        assertEquals("the outcome is heard once", 1, spy.heard.size());
        assertEquals(EditWallpaper.Outcome.Kind.SET, spy.heard.get(0).kind);
        assertFalse("the write did not change Home", spy.heard.get(0).wroteAny());
        assertEquals("the photo was set before the write", 1, port.phoneSets);
        assertFalse("the preview ends whatever the write did", host.layered.previewing());
    }

    @Test public void releasedMidDoneWithNoNewerInstanceEndsPreview() throws IOException {
        open();
        triedAndMade("m1");
        close(true);
        // The activity goes before the job runs and no other instance takes over.
        wallpaper.release();
        assertTrue(host.layered.previewing());
        drain();
        assertEquals(Collections.singletonList("apply m1 after 1 set"), writes.calls);
        assertFalse("nothing here had to hear the outcome to end the preview", host.layered.previewing());
    }

    @Test public void newerPreviewIsNotEndedByAnOlderDone() throws IOException {
        open();
        triedAndMade("m1");
        close(true);
        // A newer visit's preview starts before the older Done's job is over.
        host.layered.setPreview("newer", false);
        drain();
        assertEquals(Collections.singletonList("apply m1 after 1 set"), writes.calls);
        assertTrue("the newer preview stays", host.layered.previewing());
    }

    @Test public void overlappingDonesEndOncePerDone() throws IOException {
        File a = photo("a.jpg");
        File b = photo("b.jpg");
        open();
        makeFor(a, "m1");
        EditWallpaper.DoneWrite first = depth.doneWrite();
        assertNotNull(first);
        depth.leaving(true);
        depth.attach(null);
        // A second visit makes and previews another photo before the first Done's job is over.
        depth.attach(journal);
        drain();
        maker.starts = 0;
        makeFor(b, "m2");
        assertTrue(host.layered.previewing());
        EditWallpaper.DoneWrite second = depth.doneWrite();
        assertNotNull(second);
        depth.leaving(true);
        depth.attach(null);
        assertTrue("both Dones leave the preview to their jobs", host.layered.previewing());

        commit(EditWallpaper.Outcome.set(a), first);
        assertTrue("the first Done does not end the second one's preview", host.layered.previewing());
        commit(EditWallpaper.Outcome.set(b), second);
        assertFalse("the second Done ends it", host.layered.previewing());
        // A preview begun afterwards is nobody's Done to end.
        host.layered.setPreview("later", false);
        first.finished(EditWallpaper.Outcome.of(EditWallpaper.Outcome.Kind.KEPT));
        assertTrue(host.layered.previewing());
    }

    @Test public void failedJobBeforeWritesCarriesNothing() throws IOException {
        open();
        triedAndMade("m1");
        SpyWatcher spy = new SpyWatcher();
        wallpaper.setPhotoWatcher(spy);
        port.crashAt = port.calls;
        close(true);
        drain();
        assertEquals(1, spy.heard.size());
        assertEquals(EditWallpaper.Outcome.Kind.FAILED, spy.heard.get(0).kind);
        assertTrue("the writes never ran", writes.calls.isEmpty());
        assertEquals("so none is reported carried", 0, spy.heard.get(0).carriedCount());
    }

    @Test public void sliderCutsAgainAfterTheDepthMapWasLetGo() throws IOException {
        made("act", LayeredStore.Front.DEPTH, 0.7f, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        byte[] ramp = new byte[64 * 64];
        for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) ramp[y * 64 + x] = (byte) (x * 4);
        planes.depth = new LayeredPlanes.Gray(ramp, 64, 64);
        visitBytesAfterCut(6375L + 8000L);
        assertFalse("the map was let go", depth.depthMapHeld());
        LayeredPhotoPictures.Front before = host.layered.previewFront();
        depth.change(depth.values().withLevel(0.9f));
        drain();
        assertNotNull(host.layered.previewFront());
        assertTrue("the slider cut a new front", host.layered.previewFront() != before);
    }

    @Test public void newestUnsentFrontIsNeverShed() throws IOException {
        made("act", LayeredStore.Front.DEPTH, 0.7f, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        byte[] ramp = new byte[64 * 64];
        for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) ramp[y * 64 + x] = (byte) (x * 4);
        planes.depth = new LayeredPlanes.Gray(ramp, 64, 64);
        host = new FakeHost(100L);
        depth = new DepthEffects(app, host, wallpaper, maker, planes, Runnable::run, writes);
        host.layered.setFrontLoader((id, dir, placement, b, front) ->
            new LayeredPhotoPictures.Load(LayeredPhotoPictures.Status.MADE,
                frontPictures(id, front, placement.frameWidth, placement.frameHeight)));
        wallpaper.attach(null);
        wallpaper.attach(journal);
        depth.attach(journal);
        drain();
        host.syncLayered();
        select(ThingIds.DEPTH);
        drain();
        // Off, the cut has no live screen to draw on: the front waits, and nothing fits beside it.
        depth.change(depth.values().withOn(false).withLevel(0.5f));
        drain();
        depth.change(depth.values().withOn(true));
        drain();
        assertNotNull("the waiting front was not shed to make room", host.layered.previewFront());
    }

    @Test public void doneTakenPreviewSurvivesANotEngagedScreen() throws IOException {
        made("act", LayeredStore.Front.DEPTH, 0.7f, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        open();
        host.syncLayered();
        select(ThingIds.DEPTH);
        drain();
        DepthDraft.Values saved = depth.values();
        depth.change(saved.withLevel(0.3f));
        drain();
        assertTrue(host.layered.previewing());
        assertNotNull(depth.doneWrite());
        // The draft goes back to what is saved: nothing is engaged, but the commit job owns the preview's end.
        depth.change(saved);
        drain();
        assertTrue("the job, not the screen, ends the preview", host.layered.previewing());
    }

    @Test public void visitPlanesChargedAgainstBudget() throws IOException {
        made("act", LayeredStore.Front.DEPTH, 0.7f, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        int w = 64;
        int h = 64;
        byte[] ramp = new byte[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) ramp[y * w + x] = (byte) (x * 4);
        planes.depth = new LayeredPlanes.Gray(ramp, w, h);
        long roomy = visitBytesAfterCut(24L * 1024 * 1024);
        assertTrue("the depth map is charged (" + roomy + ")", roomy >= w * h);
        assertTrue(depth.depthMapHeld());
        assertEquals("what the store reserves is the fronts and the visit's planes",
            host.layered.previewFront().bytes() + roomy, host.layered.frontBytes());
        close(false);
        drain();
        assertEquals("a visit's end gives it all back", 0L, host.layered.frontBytes());

        // The pictures hold 6375 bytes; a budget that fits the pictures and the front, but not the depth map beside them.
        long tight = visitBytesAfterCut(6375L + 8000L);
        assertFalse("the depth map was let go to keep the subject (" + tight + " vs " + roomy + ")",
            depth.depthMapHeld());
        assertTrue(tight < roomy);
        assertNotNull("the subject stays", host.layered.pictures());
    }

    private long visitBytesAfterCut(long budget) throws IOException {
        host = new FakeHost(budget);
        depth = new DepthEffects(app, host, wallpaper, maker, planes, Runnable::run, writes);
        host.layered.setFrontLoader((id, dir, placement, b, front) ->
            new LayeredPhotoPictures.Load(LayeredPhotoPictures.Status.MADE,
                frontPictures(id, front, placement.frameWidth, placement.frameHeight)));
        wallpaper.attach(null);
        wallpaper.attach(journal);
        depth.attach(journal);
        drain();
        host.syncLayered();
        select(ThingIds.DEPTH);
        drain();
        depth.change(depth.values().withLevel(0.5f));
        drain();
        return depth.visitBytes();
    }

    @Test public void rotationKeepsTheEditedSubjectInPreview() throws IOException {
        made("act", LayeredStore.Front.DEPTH, 0.7f, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        byte[] ramp = new byte[16 * 16];
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) ramp[y * 16 + x] = (byte) (x * 16);
        planes.depth = new LayeredPlanes.Gray(ramp, 16, 16);
        List<LayeredPhotoPictures.Front> fronts = new ArrayList<>();
        host.layered.setFrontLoader((id, dir, placement, budget, front) -> {
            fronts.add(front);
            return new LayeredPhotoPictures.Load(LayeredPhotoPictures.Status.MADE,
                frontPictures(id, front, placement.frameWidth, placement.frameHeight));
        });
        open();
        host.syncLayered();
        select(ThingIds.DEPTH);
        drain();
        depth.change(depth.values().withLevel(0.3f));
        drain();
        assertEquals(1, fronts.size());
        Rect edited = new Rect(host.layered.pictures().subjectBounds);

        // Rotation: the frame is another size, and the pictures are made again for it.
        LayeredPhotoPictures.Placement turned = new LayeredPhotoPictures.Placement(FRAME_H, FRAME_W, PHOTO_W,
            PHOTO_H, PHOTO_W, PHOTO_H, new int[] {0, 0, PHOTO_W, PHOTO_H}, new float[] {0f, 0f, PHOTO_W, PHOTO_H});
        host.layered.sync(prefs, true, turned, true);
        drain();
        assertEquals("the edited subject is made again for the new frame", 2, fronts.size());
        assertEquals(edited, host.layered.pictures().subjectBounds);
        assertTrue(host.layered.frontActive());
    }

    private void runTaps(ArrayDeque<Runnable> queue) {
        for (int i = 0; i < 20 && !queue.isEmpty(); i++) {
            while (!queue.isEmpty()) queue.poll().run();
            drain();
        }
    }

    @Test public void outlineStaysWithinPixelBudget() throws IOException {
        int w = 1500;
        int h = 1000;
        byte[] front = new byte[w * h];
        for (int y = 200; y < 800; y++) for (int x = 300; x < 1200; x++) front[y * w + x] = (byte) 255;
        DepthEffects.Edge edge = DepthEffects.outlineOf(front, w, h);
        assertNotNull(edge);
        assertTrue(edge.width + "x" + edge.height,
            (long) edge.width * edge.height <= DepthEffects.OUTLINE_PIXEL_BUDGET);
        assertTrue("the subject is still outlined", SubjectOutline.any(edge.pixels));

        made("act", LayeredStore.Front.DEPTH, 0.5f, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        byte[] ramp = new byte[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) ramp[y * w + x] = (byte) (x * 255 / w);
        planes.depth = new LayeredPlanes.Gray(ramp, w, h);
        open();
        host.syncLayered();
        select(ThingIds.DEPTH);
        drain();
        assertNotNull(depth.outlineForTest());
        long held = depth.outlineBytesForTest();
        assertTrue(held + " bytes", held > 0 && held <= 2L * DepthEffects.OUTLINE_PIXEL_BUDGET);

        // Deselected, the outline's pixels go; so they do when edit mode closes.
        select(ThingIds.WALLPAPER);
        assertEquals(0L, depth.outlineBytesForTest());
        assertNull(host.backdrop.subjectOutline());
        select(ThingIds.DEPTH);
        drain();
        assertTrue(depth.outlineBytesForTest() > 0);
        close(false);
        drain();
        assertEquals(0L, depth.outlineBytesForTest());
    }

    @Test public void outlineRowsFollowThePicturesStride() {
        byte[] packed = {1, 2, 3, 4, 5, 6};
        byte[] padded = SubjectOutline.rows(packed, 3, 2, 5);
        assertTrue(java.util.Arrays.equals(new byte[] {1, 2, 3, 0, 0, 4, 5, 6, 0, 0}, padded));
        assertTrue("unpadded rows are the same array", SubjectOutline.rows(packed, 3, 2, 3) == packed);
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void outlineRendersWithPaddedRows() throws IOException {
        // An odd width: each row of the picture is laid out at the bitmap's own stride.
        made("act", LayeredStore.Front.SUBJECT, Float.NaN, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        int w = 13;
        int h = 9;
        byte[] auto = new byte[w * h];
        for (int y = 2; y < 7; y++) for (int x = 3; x < 10; x++) auto[y * w + x] = (byte) 255;
        LayeredPlanes.Taps loaded = new LayeredPlanes.Taps();
        loaded.autoPlane = auto;
        loaded.autoWidth = w;
        loaded.autoHeight = h;
        loaded.savedTaps = Collections.emptyList();
        loaded.objects = new java.util.HashMap<>();
        planes.taps = loaded;
        open();
        host.syncLayered();
        select(ThingIds.DEPTH);
        drain();
        Bitmap shown = host.backdrop.subjectOutline();
        assertNotNull("the backdrop draws the outline", shown);
        assertEquals(w, shown.getWidth());
        byte[] edge = SubjectOutline.edgeOf(auto, w, h);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int alpha = Color.alpha(shown.getPixel(x, y));
                assertEquals(x + "," + y, edge[y * w + x] & 0xFF, alpha);
            }
        }
    }

    // ---- The cards ----

    private static void collect(View view, List<View> out) {
        out.add(view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), out);
        }
    }

    /** The card of the widget behind, built as edit mode builds it, Depth effects open on a made photo. */
    private View behindCard() throws IOException {
        made("act", LayeredStore.Front.SUBJECT, Float.NaN, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        open();
        Thing thing = new Thing(ThingIds.BEHIND, ThingIds.BEHIND, ThingIds.DEPTH, "Clock", () -> null);
        return depth.card(thing).build(app, thing);
    }

    @Nullable private static View withText(@NonNull List<View> all, @NonNull String text) {
        for (View v : all) {
            if (v instanceof android.widget.TextView && text.contentEquals(((android.widget.TextView) v).getText())) {
                return v;
            }
        }
        return null;
    }

    /** The row or button {@code text} names: the clickable view that holds it. */
    @NonNull private static View clickableWith(@NonNull List<View> all, @NonNull String text) {
        View v = withText(all, text);
        assertNotNull(text, v);
        while (!v.isClickable() && v.getParent() instanceof View) v = (View) v.getParent();
        return v;
    }

    @Test public void theCardOfTheWidgetBehindReplacesAndRemovesIt() throws IOException {
        List<View> all = new ArrayList<>();
        collect(behindCard(), all);
        assertNotNull("its title is the widget's name", withText(all,
            app.getString(com.termux.app.launcher.widget.builtin.BuiltinWidgetKind.CLOCK.label)));
        assertEquals("the Clock has settings", View.VISIBLE,
            clickableWith(all, app.getString(com.termux.R.string.depth_effects_behind_settings)).getVisibility());

        clickableWith(all, app.getString(com.termux.R.string.depth_effects_behind_replace)).performClick();
        assertEquals("Replace opens the Add sheet in its place", "replacing " + ThingIds.BEHIND,
            host.adds.get(host.adds.size() - 1));

        clickableWith(all, app.getString(com.termux.R.string.depth_effects_behind_remove)).performClick();
        assertNull("Remove leaves nothing behind", depth.values().look.behind);
        assertEquals("and goes up to the Depth card", ThingIds.DEPTH, host.selected.get(host.selected.size() - 1));
        assertTrue("one step", journal.canUndo());
    }

    /**
     * Done writes the look on the wallpaper's commit job, after the visit has closed: the app
     * widget the draft stands behind the subject is kept through that close, or Done would set a
     * look naming a widget already let go (review, 2026-12-20).
     */
    @Test public void closingAVisitKeepsTheDraftsAppWidgetForDoneToWrite() throws IOException {
        made("act", LayeredStore.Front.SUBJECT, Float.NaN, null);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        open();
        BehindWidget app = BehindWidget.app(7, "org.example/.Weather", 0L, 0.5f, 0.3f, 0.6f, 0.5f);
        depth.change(depth.values().withBehind(app));
        close(true);
        assertEquals(1, host.apps.kept.size());
        assertNull("nothing stored yet", host.apps.kept.get(0).get(0));
        assertEquals("the draft's widget is kept", app, host.apps.kept.get(0).get(1));
    }

    private static AddItem appItem(String provider) {
        android.appwidget.AppWidgetProviderInfo info = new android.appwidget.AppWidgetProviderInfo();
        info.provider = android.content.ComponentName.unflattenFromString(provider);
        return new AddItem(AddItem.KIND_WIDGET, provider, provider,
            new com.termux.app.launcher.widget.WidgetProviderItem(0L, info, provider, 4, 2, 2, 1, true));
    }

    /**
     * An app widget the system binds at once (consent given before, nothing to set up) reports
     * back before the add returns: it stands behind the subject, and the sheet can place again
     * (it was stuck refusing every pick for the rest of edit mode, review 2026-12-20).
     */
    @Test public void anAppWidgetBoundAtOnceStandsAndTheSheetCanPlaceAgain() throws IOException {
        made("act", LayeredStore.Front.SUBJECT, Float.NaN, null);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        open();
        depth.openBehind();
        assertEquals("bound at once: the pick lands like the launcher's own, and the sheet closes",
            ThingIds.BEHIND, depth.place(appItem("org.example/.Weather"), null));
        assertEquals(42, depth.values().look.behind.appWidgetId);
        assertFalse("nothing is under way", depth.handedOn());

        depth.sheetClosed();
        select(ThingIds.BEHIND);
        List<View> all = new ArrayList<>();
        Thing thing = new Thing(ThingIds.BEHIND, ThingIds.BEHIND, ThingIds.DEPTH, "Weather", () -> null);
        collect(depth.card(thing).build(app, thing), all);
        clickableWith(all, app.getString(com.termux.R.string.depth_effects_behind_replace)).performClick();
        assertTrue("Replace's sheet places here", depth.canPlace(appItem("org.example/.Notes"), ThingIds.BEHIND));
        assertEquals(ThingIds.BEHIND, depth.place(appItem("org.example/.Notes"), ThingIds.BEHIND));
        assertEquals(43, depth.values().look.behind.appWidgetId);
    }

    private static AddItem builtinItem(String kind) {
        return new AddItem(AddItem.KIND_WIDGET, "builtin:" + kind, kind,
            com.termux.app.launcher.widget.WidgetProviderItem.builtin(0L, kind, kind, 4, 2, 2, 1, true));
    }

    @Test public void theAddSheetPutsAWidgetBehindOnlyWhenAimedHereAndKeepsThePlace() throws IOException {
        made("act", LayeredStore.Front.SUBJECT, Float.NaN, null);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        open();
        AddItem weather = builtinItem("weather");
        assertFalse("the sheet opened for Home does not place here", depth.canPlace(weather, null));

        depth.openBehind();
        assertEquals("with nothing behind, the door opens the Add sheet", "for " + ThingIds.DEPTH,
            host.adds.get(host.adds.size() - 1));
        assertTrue(depth.canPlace(weather, null));
        assertFalse("a Dock entry is not a widget", depth.canPlace(new AddItem("dock", "k", "Dock", null), null));
        assertEquals(ThingIds.BEHIND, depth.place(weather, null));
        BehindWidget placed = depth.values().look.behind;
        assertEquals("weather", placed.builtinKind);
        assertEquals(BehindWidget.DEFAULT_HEIGHT, placed.height, 0f);

        // Moved, then replaced: the new widget stands where the old one stood.
        depth.change(depth.values().withBehind(placed.withBox(0.3f, 0.6f, placed.width, placed.shape)));
        depth.sheetClosed();
        assertFalse("a closed sheet places nothing", depth.canPlace(builtinItem("clock"), ThingIds.BEHIND));
        select(ThingIds.BEHIND);
        List<View> all = new ArrayList<>();
        Thing thing = new Thing(ThingIds.BEHIND, ThingIds.BEHIND, ThingIds.DEPTH, "Weather", () -> null);
        collect(depth.card(thing).build(app, thing), all);
        clickableWith(all, app.getString(com.termux.R.string.depth_effects_behind_replace)).performClick();
        assertEquals(ThingIds.BEHIND, depth.place(builtinItem("clock"), ThingIds.BEHIND));
        BehindWidget replaced = depth.values().look.behind;
        assertEquals("clock", replaced.builtinKind);
        assertEquals(0.3f, replaced.across, 0f);
        assertEquals(0.6f, replaced.height, 0f);
        assertTrue(journal.undo());
        assertEquals("weather", depth.values().look.behind.builtinKind);
    }

    @Test public void theDepthCardFollowsTheDraft() throws IOException {
        made("act", LayeredStore.Front.DEPTH, 0.4f, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        open();
        View card = new DepthCards.Depth(depth).build(app, new Thing(ThingIds.DEPTH, ThingIds.DEPTH,
            ThingIds.WALLPAPER, "Depth effects", () -> null));
        List<View> all = new ArrayList<>();
        collect(card, all);
        int switches = 0;
        for (View v : all) if (v instanceof CompoundButton) switches++;
        assertEquals("Move with the phone, Also on the lock screen", 2, switches);
    }

    // ---- The flow of 2026-12-10: the row is a door, the make runs in the card, Back goes up ----

    @Test public void theDepthCardOpensBeforeAnythingIsMade() throws IOException {
        open();
        List<Thing> things = new ArrayList<>();
        depth.things(things);
        assertFalse("no photo: nothing to open", hasThing(things, ThingIds.DEPTH));

        depth.shown(photo("a.jpg"));
        things.clear();
        depth.things(things);
        assertTrue("a photo: the Depth card opens to make it", hasThing(things, ThingIds.DEPTH));
        assertEquals(DepthRow.Trail.MAKE, depth.row().trail());

        ((DepthEffectsRow) wallpaper.depthRow()).door().performClick();
        assertEquals("the row opens the Depth card", ThingIds.DEPTH, host.selected.get(host.selected.size() - 1));
    }

    @Test public void backGoesUpOneCard() throws IOException {
        View card = behindCard();
        Thing depthThing = new Thing(ThingIds.DEPTH, ThingIds.DEPTH, ThingIds.WALLPAPER, "Depth effects", () -> null);
        Thing behindThing = new Thing(ThingIds.BEHIND, ThingIds.BEHIND, ThingIds.WALLPAPER, "Clock", () -> null);
        assertEquals(ThingIds.WALLPAPER, depth.backTo(depthThing));
        assertEquals(ThingIds.DEPTH, depth.backTo(behindThing));

        List<View> all = new ArrayList<>();
        collect(card, all);
        android.widget.ImageButton up = null;
        for (View v : all) {
            if (v instanceof android.widget.ImageButton && app.getString(com.termux.R.string.edit_mode_back)
                .contentEquals(v.getContentDescription())) {
                up = (android.widget.ImageButton) v;
            }
        }
        assertNotNull("the widget's card has ‹", up);
        up.performClick();
        assertEquals("‹ goes up to the Depth card", ThingIds.DEPTH, host.selected.get(host.selected.size() - 1));
    }

    @Test public void stopOnTheCardEndsTheMakeAndKeepsTheDraft() throws IOException {
        File tried = photo("a.jpg");
        open();
        env.kept = tried;
        depth.shown(tried);
        drain();
        depthCardView();
        depth.make();
        drain();
        maker.nextId = "m1";
        agreeDownload();
        drain();
        maker.fire("m1", LayeredMaker.Phase.RUNNING);
        drain();
        assertEquals(DepthRow.Trail.MAKING, depth.row().trail());
        android.widget.Button stop = buttonOf(depthCardView());
        assertEquals(app.getString(com.termux.R.string.layered_photo_stop), stop.getText().toString());
        stop.performClick();
        drain();
        assertEquals(DepthRow.Trail.MAKE, depth.row().trail());
        assertFalse(depth.values().on);
    }

    private LayeredPlanes.Taps subjectTaps() {
        byte[] auto = new byte[8 * 8];
        for (int y = 2; y < 6; y++) for (int x = 2; x < 6; x++) auto[y * 8 + x] = (byte) 255;
        byte[] object = new byte[8 * 8];
        for (int y = 0; y < 2; y++) for (int x = 0; x < 2; x++) object[y * 8 + x] = (byte) 255;
        LayeredPlanes.Taps loaded = new LayeredPlanes.Taps();
        loaded.autoPlane = auto;
        loaded.autoWidth = 8;
        loaded.autoHeight = 8;
        loaded.savedTaps = Collections.emptyList();
        loaded.objects = new java.util.HashMap<>();
        loaded.objects.put(1, object);
        return loaded;
    }

    /** Taps on the picture choose only while Choose front is open; Done, Back and leaving close it. */
    @Test public void picturePressesAreDepthsOnlyWhilePicking() throws IOException {
        made("act", LayeredStore.Front.SUBJECT, Float.NaN, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        planes.taps = subjectTaps();
        open();
        select(ThingIds.DEPTH);
        drain();
        Selection selection = new Selection();
        selection.select(ThingIds.DEPTH);
        // A frame on the backdrop, so a press can land on the picture.
        host.backdrop.measure(View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY));
        host.backdrop.layout(0, 0, 100, 200);
        host.backdrop.showFrame(Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888), new Rect(0, 0, 100, 200), 0);
        float x = 50f;
        float y = 180f;
        assertNull("not picking: a tap on the picture is the screen's", depth.handleAt(x, y, selection));
        assertNull(depth.hitTest(x, y));

        depth.chooseFront();
        assertTrue(depth.picking());
        assertNotNull("picking: the picture's presses are taps", depth.handleAt(x, y, selection));

        assertTrue("Back stops picking", depth.back());
        assertFalse(depth.picking());
        assertFalse("then Back is edit mode's again", depth.back());

        depth.chooseFront();
        depth.stopPicking();
        assertFalse("Done closes it", depth.picking());

        depth.chooseFront();
        select(ThingIds.BEHIND);
        assertFalse("leaving the Depth card stops picking", depth.picking());
    }

    /**
     * The card's rows stand on the Depth card itself, and Choose front stands alone on it while it
     * is open (2026-12-19: the slider, the finger and the reset arrow made the front hard to choose).
     */
    @Test public void theDepthCardHoldsEveryControlAtItsRoot() throws IOException {
        made("act", LayeredStore.Front.SUBJECT, Float.NaN, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        planes.taps = subjectTaps();
        open();
        select(ThingIds.DEPTH);
        drain();
        View card = depthCardView();
        depth.card(depth.find(ThingIds.DEPTH)).refresh();
        String shown = dump(card);
        String door = app.getString(com.termux.R.string.depth_effects_choose_front);
        String done = app.getString(com.termux.R.string.depth_effects_done);
        String behind = app.getString(com.termux.R.string.depth_effects_behind);
        assertTrue(shown, textShown(card, door));
        assertFalse("Choose front is closed", textShown(card, done));
        assertTrue(shown, shown.contains("[" + behind + ":0]"));
        assertTrue(shown, shown.contains("[" + app.getString(com.termux.R.string.layered_photo_tilt) + ":0]"));
        assertTrue(shown, shown.contains("[" + app.getString(com.termux.R.string.layered_photo_lock) + ":0]"));
        assertFalse("no In front door", shown.contains("In front]"));

        // Parallax's strength shows only while Parallax is on, and moves the draft as it slides.
        android.widget.SeekBar strength = seekBarNamed(card,
            app.getString(com.termux.R.string.layered_photo_parallax_strength));
        assertNotNull(shown, strength);
        depth.change(depth.values().withTilt(false));
        depth.card(depth.find(ThingIds.DEPTH)).refresh();
        assertFalse("Parallax off: no strength", shownIn(strength, card));
        depth.change(depth.values().withTilt(true));
        depth.card(depth.find(ThingIds.DEPTH)).refresh();
        assertTrue("Parallax on: its strength under it", shownIn(strength, card));
        android.widget.SeekBar bar = strength;
        assertEquals("the slider shows the default strength", Math.round(DepthCards.shareOf(
            DepthLook.DEFAULT_STRENGTH) * bar.getMax()), bar.getProgress());

        depth.chooseFront();
        assertTrue("Choose front opens", textShown(card, done));
        assertFalse("and stands alone", textShown(card, behind) || textShown(card, door)
            || shownIn(strength, card));
        depth.stopPicking();
        assertTrue("Done brings the rows back", textShown(card, behind) && textShown(card, door));
    }

    /** Whether a text reading {@code text} under {@code root} is on screen, every parent shown. */
    private static boolean textShown(View root, String text) {
        List<View> all = new ArrayList<>();
        collect(root, all);
        for (View view : all) {
            if (view instanceof android.widget.TextView
                && text.contentEquals(((android.widget.TextView) view).getText()) && shownIn(view, root)) {
                return true;
            }
        }
        return false;
    }

    @Test public void theStrengthSliderNeverStillsTheLayers() {
        assertEquals(DepthCards.STRENGTH_MIN, DepthCards.strengthOf(0f), 1e-6f);
        assertEquals(1f, DepthCards.strengthOf(1f), 1e-6f);
        assertEquals(DepthCards.STRENGTH_MIN, DepthCards.strengthOf(Float.NaN), 1e-6f);
        for (float share = 0f; share <= 1f; share += 0.125f) {
            assertEquals(share, DepthCards.shareOf(DepthCards.strengthOf(share)), 1e-5f);
        }
        assertEquals(0f, DepthCards.shareOf(0f), 0f);
    }

    // ---- The widget behind under a hand ----

    /** A made photo previewing with its widget behind drawn on a laid-out backdrop, the widget selected. */
    private void behindOnScreen() throws IOException {
        open();
        makeFor(photo("a.jpg"), "m1");
        assertNotNull("the made photo's widget is on the screen", host.backdrop.behindScene());
        layOutBackdrop();
        select(ThingIds.BEHIND);
        android.graphics.RectF box = new android.graphics.RectF();
        assertTrue("the widget is drawn", host.backdrop.behindBoxOnScreen(box));
    }

    private void layOutBackdrop() {
        host.backdrop.measure(View.MeasureSpec.makeMeasureSpec(540, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1200, View.MeasureSpec.EXACTLY));
        host.backdrop.layout(0, 0, 540, 1200);
        host.backdrop.showFrame(Bitmap.createBitmap(540, 1200, Bitmap.Config.ARGB_8888), new Rect(0, 0, 540, 1200), 0);
    }

    private android.graphics.RectF behindBox() {
        android.graphics.RectF box = new android.graphics.RectF();
        layOutBackdrop();
        assertTrue(host.backdrop.behindBoxOnScreen(box));
        return box;
    }

    /** The widget moves across and down, both, and lands on the middle when let go near it. */
    @Test public void theWidgetMovesEveryWayAndSnapsToTheMiddle() throws IOException {
        behindOnScreen();
        BehindWidget before = depth.values().look.behind;
        android.graphics.RectF box = behindBox();
        Thing behind = depth.find(ThingIds.BEHIND);
        assertNotNull(behind);
        assertTrue(depth.beginMove(behind, box.centerX(), box.centerY()));
        assertEquals(BehindEdit.HAND_MOVE, depth.behindHand());
        depth.move(box.centerX() + 60f, box.centerY() + 120f);
        BehindWidget moved = depth.values().look.behind;
        assertTrue("it went right: " + moved.across, moved.across > before.across);
        assertTrue("and down: " + moved.height, moved.height > before.height);
        assertEquals("a move keeps the size", before.width, moved.width, 0f);
        android.graphics.RectF after = behindBox();
        assertEquals("the box followed the finger across", box.left + 60f, after.left, 1.5f);
        assertEquals("and down", box.top + 120f, after.top, 1.5f);

        // Back near the middle: it lands on it.
        depth.move(box.centerX() + 4f, box.centerY() + 120f);
        assertEquals(com.termux.app.wall.BehindBox.CENTRE, depth.values().look.behind.across, 0f);
        depth.endMove(false);
        assertEquals(BehindEdit.HAND_NONE, depth.behindHand());

        // One step back undoes the whole move.
        assertTrue(journal.undo());
        drain();
        assertEquals(before.height, depth.values().look.behind.height, 1e-6f);
        assertEquals(before.across, depth.values().look.behind.across, 1e-6f);
    }

    /** The widget never leaves its home view, across or down. */
    @Test public void aMovedWidgetStaysOnItsHomeView() throws IOException {
        behindOnScreen();
        android.graphics.RectF box = behindBox();
        Thing behind = depth.find(ThingIds.BEHIND);
        assertTrue(depth.beginMove(behind, box.centerX(), box.centerY()));
        depth.move(box.centerX() + 5000f, box.centerY() + 5000f);
        android.graphics.RectF home = new android.graphics.RectF();
        assertTrue(host.backdrop.behindHomeOnScreen(home));
        android.graphics.RectF far = behindBox();
        assertTrue(far.right <= home.right + 1f);
        assertTrue(far.bottom <= home.bottom + 1f);
        depth.move(box.centerX() - 5000f, box.centerY() - 5000f);
        far = behindBox();
        assertTrue(far.left >= home.left - 1f);
        assertTrue(far.top >= home.top - 1f);
        depth.endMove(true);
        assertEquals("a cancelled move puts it back", box.left, behindBox().left, 1f);
    }

    /** Dragged up past the bars at the top of the screen, the widget stops under them, and a pinch keeps it there. */
    @Test public void aMovedWidgetStopsUnderTheBars() throws IOException {
        behindOnScreen();
        android.graphics.RectF home = new android.graphics.RectF();
        assertTrue(host.backdrop.behindHomeOnScreen(home));
        android.graphics.RectF box = behindBox();
        host.bars = Math.round(home.top + 0.25f * (box.top - home.top) + 40f);
        Thing behind = depth.find(ThingIds.BEHIND);
        assertTrue(depth.beginMove(behind, box.centerX(), box.centerY()));
        depth.move(box.centerX(), box.centerY() - 5000f);
        assertEquals("it stops under the bars", host.bars, behindBox().top, 1.5f);
        depth.move(box.centerX() - 5000f, box.centerY() - 5000f);
        assertEquals("across as well", host.bars, behindBox().top, 1.5f);
        depth.endMove(false);
        drain();
        assertEquals("and stays there once let go", host.bars, behindBox().top, 1.5f);
    }

    /** The selected widget's bracket is a handle: pulled out, the widget grows from its top left. */
    @Test public void pullingTheCornerResizesTheWidgetFromItsTopLeft() throws IOException {
        behindOnScreen();
        BehindWidget before = depth.values().look.behind;
        android.graphics.RectF box = behindBox();
        android.graphics.RectF ring = new android.graphics.RectF();
        float[] vertex = new float[2];
        assertTrue("the selected widget wears its bracket", host.backdrop.behindBracketOnScreen(ring, vertex));
        Selection selection = new Selection();
        selection.select(ThingIds.BEHIND);
        ThingProvider.Handle handle = depth.handleAt(vertex[0], vertex[1], selection);
        assertNotNull("a press on the bracket takes it", handle);
        assertEquals(BehindEdit.CORNER_HANDLE, handle.handle);
        assertNull("a press in the widget's middle moves it instead",
            depth.handleAt(box.centerX(), box.centerY(), selection));

        assertTrue(depth.beginSize(handle, vertex[0], vertex[1]));
        depth.size(vertex[0] + 40f, vertex[1] + 40f * box.height() / box.width());
        assertTrue("it grew", depth.values().look.behind.width > before.width);
        android.graphics.RectF grown = behindBox();
        assertEquals("its left stays", box.left, grown.left, 1.5f);
        assertEquals("its top stays", box.top, grown.top, 1.5f);
        assertEquals("its corner follows the finger", box.right + 40f, grown.right, 2f);
        depth.endSize(false);

        assertTrue(journal.undo());
        drain();
        assertEquals(before.width, depth.values().look.behind.width, 1e-6f);
    }

    /** Two fingers scale the widget about its middle; a move under way hands over to them. */
    @Test public void aPinchScalesTheWidgetAboutItsMiddle() throws IOException {
        behindOnScreen();
        BehindWidget before = depth.values().look.behind;
        android.graphics.RectF box = behindBox();
        Thing behind = depth.find(ThingIds.BEHIND);
        assertTrue(depth.beginMove(behind, box.centerX(), box.centerY()));
        depth.move(box.centerX(), box.centerY() + 50f);
        assertTrue("two fingers take over the move", depth.beginScale(behind));
        assertEquals(BehindEdit.HAND_SCALE, depth.behindHand());
        depth.scale(0.8f);
        android.graphics.RectF scaled = behindBox();
        assertEquals("narrower by the fingers' share", box.width() * 0.8f, scaled.width(), 2f);
        assertEquals("about its middle across", box.centerX(), scaled.centerX(), 1.5f);
        assertEquals("and down, where the move left it", box.centerY() + 50f, scaled.centerY(), 2f);
        depth.endScale(false);
        // The move is not ended twice: the hand is gone.
        depth.endMove(false);

        assertTrue(journal.undo());
        drain();
        assertEquals("one step undoes the move and the scale", before.width, depth.values().look.behind.width, 1e-6f);
        assertEquals(before.height, depth.values().look.behind.height, 1e-6f);
    }

    @Test public void onlyTheWidgetBehindScales() throws IOException {
        behindOnScreen();
        assertFalse(depth.beginScale(depth.find(ThingIds.DEPTH)));
    }

    @Test public void aCancelledPinchPutsTheWidgetBack() throws IOException {
        behindOnScreen();
        BehindWidget before = depth.values().look.behind;
        assertTrue(depth.beginScale(depth.find(ThingIds.BEHIND)));
        depth.scale(1.4f);
        assertTrue(depth.values().look.behind.width > before.width);
        depth.endScale(true);
        assertEquals(before.width, depth.values().look.behind.width, 0f);
    }

    /** Whether {@code view} and every group up to {@code root} are visible. */
    private static boolean shownIn(View view, View root) {
        for (View v = view; v != null; v = v.getParent() instanceof View ? (View) v.getParent() : null) {
            if (v.getVisibility() != View.VISIBLE) return false;
            if (v == root) return true;
        }
        return true;
    }

    /** The slider named {@code name} (its spoken name) under {@code view}, or null. */
    @Nullable
    private static android.widget.SeekBar seekBarNamed(View view, String name) {
        if (view instanceof android.widget.SeekBar && name.contentEquals(view.getContentDescription())) {
            return (android.widget.SeekBar) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                android.widget.SeekBar found = seekBarNamed(group.getChildAt(i), name);
                if (found != null) return found;
            }
        }
        return null;
    }

    @Test public void undoLastTapTakesOneTapOff() throws IOException {
        made("act", LayeredStore.Front.SUBJECT, Float.NaN, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        planes.taps = subjectTaps();
        open();
        select(ThingIds.DEPTH);
        drain();
        List<LayeredTaps.Tap> taps = new ArrayList<>();
        taps.add(new LayeredTaps.Tap(1, 0.1f, 0.1f, true));
        taps.add(new LayeredTaps.Tap(2, 0.5f, 0.5f, false));
        depth.change(depth.values().withTaps(taps));
        depth.undoTap();
        assertEquals(1, depth.values().taps.size());
        assertEquals(1, depth.values().taps.get(0).id);
    }

    /** A subject photo whose objects were never found says so, never failing silently (pong 2026-12-10). */
    @Test public void tapsThatCannotWorkSaySo() throws IOException {
        made("act", LayeredStore.Front.SUBJECT, Float.NaN, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        LayeredPlanes.Taps loaded = subjectTaps();
        loaded.objects = null;
        planes.taps = loaded;
        open();
        select(ThingIds.DEPTH);
        drain();
        assertTrue(depth.tapsUnavailable());
    }

    /**
     * A depth-cut photo whose make saved no objects cannot change its front: the card says so and
     * offers no Choose front that would wait for taps forever (review, 2026-12-19).
     */
    @Test public void aDepthCutWithoutObjectsOffersNoChooseFront() throws IOException {
        made("act", LayeredStore.Front.DEPTH, 0.7f, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        LayeredPlanes.Taps loaded = subjectTaps();
        loaded.autoPlane = null;
        loaded.tapFeatures = false;
        planes.taps = loaded;
        open();
        select(ThingIds.DEPTH);
        drain();
        View card = depthCardView();
        depth.card(depth.find(ThingIds.DEPTH)).refresh();
        assertTrue(depth.tapsUnavailable());
        assertFalse("no door to a Choose front that cannot work",
            textShown(card, app.getString(com.termux.R.string.depth_effects_choose_front)));
        assertTrue("the card says why",
            textShown(card, app.getString(com.termux.R.string.depth_effects_taps_unavailable)));
    }

    /**
     * Choose front dims what stands behind even with nothing in front, where there is no outline
     * to draw: the whole photo dims, so it never reads as all in front (review, 2026-12-19).
     */
    @Test public void chooseFrontDimsTheBackWithNothingInFront() throws IOException {
        made("act", LayeredStore.Front.SUBJECT, Float.NaN, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        planes.taps = subjectTaps();
        open();
        select(ThingIds.DEPTH);
        drain();
        assertFalse(host.backdrop.backShaded());
        depth.chooseFront();
        drain();
        assertTrue("choosing: the back dims", host.backdrop.backShaded());
        depth.stopPicking();
        drain();
        assertFalse("Done: full light again", host.backdrop.backShaded());
    }

    /** "Behind the subject ›" opens the widget's card, or with nothing there the Add sheet aimed here. */
    @Test public void theBehindDoorOpensTheWidgetsCardOrTheAddSheet() throws IOException {
        made("act", LayeredStore.Front.SUBJECT, Float.NaN, null);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        open();
        assertNull(depth.values().look.behind);
        depth.openBehind();
        assertEquals("nothing behind: the Add sheet", "for " + ThingIds.DEPTH, host.adds.get(host.adds.size() - 1));
        assertNull("the Add sheet puts nothing there by itself", depth.values().look.behind);

        depth.change(depth.values().withBehind(DepthLook.FIRST_CLOCK));
        depth.openBehind();
        assertEquals(ThingIds.BEHIND, host.selected.get(host.selected.size() - 1));
        Thing behind = depth.find(ThingIds.BEHIND);
        assertNotNull(behind);
        assertEquals("the widget sits under Depth effects", ThingIds.DEPTH, behind.parentId);
    }

    /** Switched off from the row, a made photo's doors still open what they name, turning it on first. */
    @Test public void doorsOnAMadePhotoThatIsOffTurnItOn() throws IOException {
        made("act", LayeredStore.Front.SUBJECT, Float.NaN, DepthLook.FIRST_CLOCK);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        planes.taps = subjectTaps();
        open();
        rowSwitch().setChecked(false);
        drain();
        assertFalse(depth.values().on);
        assertEquals(DepthRow.Trail.MADE, depth.row().trail());
        select(ThingIds.DEPTH);
        depth.chooseFront();
        assertTrue("Choose what is in front turns it on", depth.values().on);
        assertTrue(depth.picking());

        depth.stopPicking();
        rowSwitch().setChecked(false);
        drain();
        depth.openBehind();
        assertTrue("Behind the subject › turns it on", depth.values().on);
        assertEquals(ThingIds.BEHIND, host.selected.get(host.selected.size() - 1));
    }

    private static void writePicture(File file, int w, int h, int topRowsWhite) throws IOException {
        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) bitmap.setPixel(x, y, y < topRowsWhite ? Color.WHITE : Color.BLACK);
        }
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(file)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    /** The first Clock, never moved, starts a new make where the subject hides it least. */
    @Test public void aNewMakesFirstClockIsPlacedClearOfTheSubject() throws IOException {
        File dir = made("m1", LayeredStore.Front.SUBJECT, Float.NaN, DepthLook.FIRST_CLOCK);
        writePicture(new File(dir, "photo.png"), PHOTO_W, PHOTO_H, 0);
        // The subject fills the top 60% of the photo: where a new make's Clock would stand.
        writePicture(new File(dir, LayeredStore.SUBJECT_FILE), PHOTO_W, PHOTO_H, PHOTO_H * 6 / 10);
        File tried = photo("a.jpg");
        open();
        host.syncLayered();
        env.kept = tried;
        depth.shown(tried);
        drain();
        depthCardView();
        depth.make();
        drain();
        maker.nextId = "m1";
        agreeDownload();
        drain();
        maker.fire("m1", LayeredMaker.Phase.DONE);
        drain();
        assertEquals("m1", depth.values().id);
        float height = depth.values().look.behind.height;
        assertTrue("below the subject, not at the default: " + height, height > 0.6f);
    }

    /**
     * The widget behind is the launcher's: a new photo's make stands the widget the user set on the
     * photo before, its settings and place and all (every new make went back to Minimal, 2026-12-19).
     */
    @Test public void aNewPhotosMakeKeepsTheWidgetTheUserSet() throws IOException {
        java.util.Map<String, String> slab = new java.util.LinkedHashMap<>();
        slab.put("face", "slab");
        slab.put("show_date", "on");
        BehindWidget mine = DepthLook.FIRST_CLOCK.withSettings(slab).withBox(0.3f, 0.7f, 0.6f, 0.5f);
        made("act", LayeredStore.Front.SUBJECT, Float.NaN, mine);
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, "act").commit();
        made("m1", LayeredStore.Front.SUBJECT, Float.NaN, mine);
        File tried = photo("a.jpg");
        open();
        env.kept = tried;
        depth.shown(tried);
        drain();
        depthCardView();
        depth.make();
        drain();
        maker.nextId = "m1";
        agreeDownload();
        drain();
        maker.fire("m1", LayeredMaker.Phase.DONE);
        drain();

        assertEquals("m1", depth.values().id);
        assertEquals(mine, depth.values().look.behind);
        close(true);
        drain();
        assertEquals("Done keeps it the launcher's", mine, DepthLookStore.read(prefs).behind);
    }
}
