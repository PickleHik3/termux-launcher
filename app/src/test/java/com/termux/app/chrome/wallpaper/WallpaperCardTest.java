package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import com.google.android.material.materialswitch.MaterialSwitch;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.core.app.ApplicationProvider;

import com.termux.app.surfaces.AppearanceSurfaceController;
import com.termux.app.things.Thing;
import com.termux.app.things.ThingIds;

import com.termux.app.journal.EditJournal;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.File;
import java.io.IOException;
import java.util.function.Consumer;

/**
 * The Wallpaper card over a fake host: the Depth effects row Depth effects hands over is in the
 * card and its switch reaches the depth provider, the picker is built only once the card shows
 * (edit mode is open then), a page answering late for a released visit lets go, Done commits the
 * last choice (a photo pick still in flight, a crop still up, or a previewed scene) and only it,
 * a failed picker load can be tried again, and Back goes to the page only while the card shows.
 */
@RunWith(RobolectricTestRunner.class)
public class WallpaperCardTest {

    private final class FakeHost implements WallpaperCard.Host {
        int built;
        @Nullable AppearanceSurfaceController.Navigator navigator;
        @Nullable Consumer<AppearanceSurfaceController.OverviewPage> ready;
        @Nullable View mounted;

        @Override public void buildPicker(@NonNull AppearanceSurfaceController.Navigator navigator,
                                          @NonNull Consumer<AppearanceSurfaceController.OverviewPage> ready) {
            built++;
            this.navigator = navigator;
            this.ready = ready;
        }

        @Override public void mount(@Nullable View view) {
            mounted = view;
        }

        @Override public boolean pageLeftOfHome() {
            return false;
        }

        @Override public boolean framedForLauncherAlone() {
            return false;
        }

        @Override public CardRows rows() { return com.termux.app.editmode.EditRows.KIT; }
    }

    private static class FakePage implements AppearanceSurfaceController.OverviewPage {
        final View root;
        boolean pending;
        boolean consumesBack;
        /** The Photo side's height in px; -1 fills (Video, Shader). */
        int contentHeight = -1;
        /** Photo is up (Depth effects stands with it). */
        boolean photo = true;
        @Nullable Runnable contentChanged;
        int shown;
        int released;
        int committed;

        FakePage(Context context) {
            root = new View(context);
        }

        @NonNull @Override public View root() {
            return root;
        }

        @NonNull @Override public CharSequence title() {
            return "Wallpaper";
        }

        @Override public void onShown() {
            shown++;
        }

        @Override public void onHidden() {
        }

        @Override public void release() {
            released++;
        }

        @Override public boolean consumeBack() {
            return consumesBack;
        }

        @Override public boolean hasPendingChanges() {
            return pending;
        }

        @Override public int contentHeightPx(int widthPx) {
            return contentHeight;
        }

        @Override public boolean showsPhoto() {
            return photo;
        }

        @Override public void setContentChangedListener(@Nullable Runnable listener) {
            contentChanged = listener;
        }

        @Override public void commit(@NonNull Runnable done, @NonNull Runnable failed) {
            committed++;
            done.run();
        }
    }

    /** The crop's pictures: a small preview, and a cut that writes its name. */
    private static final class FakePictures implements WallpaperFramer.Pictures {
        int cuts;

        @Override public WallpaperFramingPictures.Facts facts(@NonNull File photo) {
            return new WallpaperFramingPictures.Facts(1000, 2000, 0);
        }

        @Override public android.graphics.Bitmap decodePreview(@NonNull File photo, int sample) {
            return android.graphics.Bitmap.createBitmap(50, 100, android.graphics.Bitmap.Config.ARGB_8888);
        }

        @Override public boolean render(@NonNull File photo, @NonNull WallpaperFramingPictures.Facts facts,
                                        @NonNull com.termux.app.wall.WallFraming framing, @NonNull File out) {
            cuts++;
            try {
                java.nio.file.Files.write(out.toPath(), ("cut of " + photo.getName()).getBytes());
            } catch (java.io.IOException e) {
                return false;
            }
            return true;
        }
    }

    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private Context mContext;
    private FakeEditEnv mEnv;
    private FakeWallpaperPort mPort;
    private PendingWallpaper mEngine;
    private EditWallpaper mWallpaper;
    private EditJournal mJournal;
    private FakeHost mHost;
    private FakePictures mPictures;
    private WallpaperCard mCard;
    private final Thing mThing = new Thing(ThingIds.WALLPAPER, ThingIds.WALLPAPER, null, "Wallpaper", null);

    @Before
    public void setUp() {
        mContext = ApplicationProvider.getApplicationContext();
        mEnv = new FakeEditEnv(tmp.getRoot());
        mPort = new FakeWallpaperPort();
        mPort.requireFiles = true;
        mEngine = new PendingWallpaper(mPort);
        mWallpaper = new EditWallpaper(mEngine, mEnv, () -> { });
        mJournal = new EditJournal();
        mWallpaper.attach(mJournal);
        mHost = new FakeHost();
        mPictures = new FakePictures();
        mCard = new WallpaperCard(mContext, mHost, mWallpaper, c -> new View(c), Runnable::run, Runnable::run,
            mPictures);
    }

    /** A photo of the picker's, as the framing step or a thumbnail leaves it. */
    private File picked(String name) throws IOException {
        File dir = new File(tmp.getRoot(), "pending");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        File f = new File(dir, name);
        java.nio.file.Files.write(f.toPath(), name.getBytes());
        return f;
    }

    /** Edit mode's Done or another way out, as its providers hear it (the wallpaper first, then the card). */
    private void close(boolean done) {
        mWallpaper.leaving(done);
        mCard.leaving(done);
        mWallpaper.attach(null);
        mCard.released();
    }

    /** The card up with its picker page. */
    private FakePage cardUp() {
        mCard.build(mContext, mThing);
        mCard.shown(mThing);
        FakePage page = new FakePage(mContext);
        mHost.ready.accept(page);
        return page;
    }

    /** The crop on over the tried picture, moved by two fingers. */
    private void cropMoved() {
        mCard.framer().start();
        assertTrue(mCard.framer().isOn());
        assertNotNull("the framing stands over the live screen", mHost.mounted);
        mCard.framer().framing().zoomBy(1.5f, 10f, 10f);
        assertTrue(mCard.framer().moved());
    }

    @Test
    public void depthRowFollowsActualPickerTab() {
        mCard.build(mContext, mThing);
        mCard.shown(mThing);
        assertEquals("hidden until the picker reports its tab", View.GONE, mCard.depthVisibility());
        FakePage page = new FakePage(mContext);
        page.photo = false; // opened straight on Shader
        page.contentHeight = -1;
        mHost.ready.accept(page);
        assertEquals(View.GONE, mCard.depthVisibility());
        page.photo = true; // back to Photo
        page.contentHeight = 300;
        page.contentChanged.run();
        assertEquals(View.VISIBLE, mCard.depthVisibility());
        page.photo = false; // Video measures its own height too, and still has no Depth effects
        page.contentHeight = 420;
        page.contentChanged.run();
        assertEquals(View.GONE, mCard.depthVisibility());
    }

    /** Video is as tall as its page: the card holds all of it and scrolls, so the Frame rate is never cut. */
    @Test
    public void thePickerTakesVideosWholeHeight() {
        mCard.build(mContext, mThing);
        mCard.shown(mThing);
        FakePage page = new FakePage(mContext);
        page.photo = false;
        page.contentHeight = dp(WallpaperCard.PICKER_HEIGHT_DP + 140);
        mHost.ready.accept(page);
        assertEquals(dp(WallpaperCard.PICKER_HEIGHT_DP + 140), pickerFrameHeight(page));
    }

    @Test
    public void doneDuringPhotoPreviewCommitsLatestPick() throws IOException {
        cardUp();
        WallpaperPickerPage.Slots slots = mWallpaper.slots(new EditWallpaperTestSlots());
        final String[] answer = {null};
        // A thumbnail is tapped; Done comes before its plan reached the worker.
        slots.apply(WallpaperSlots.Slot.HOME, WallpaperSlots.Choice.photo(picked("a.png")),
            (ok, error) -> answer[0] = ok ? "ok" : error);
        close(true);
        mEnv.drain();
        assertEquals("the pick was tried, then set", "ok", answer[0]);
        assertEquals("set once", 1, mPort.phoneSets);
        assertTrue(mPort.phone.startsWith("p-"));
        assertEquals(1, mEnv.photoChosen);
        assertEquals(0, mEnv.copies());
    }

    @Test
    public void doneWhileCroppingCommitsWithoutReopening() throws IOException {
        cardUp();
        mWallpaper.show(picked("a.png"), false, null);
        mEnv.drain();
        String tried = mEngine.candidate().getName();
        cropMoved();
        close(true);
        mEnv.drain();
        assertEquals("the cut was made once", 1, mPictures.cuts);
        assertEquals("only the cut reached the phone", 1, mPort.phoneSets);
        assertFalse("the cut, not the photo under it", tried.equals(mPort.phone));
        assertNull("the framing is down", mHost.mounted);
        assertFalse(mCard.framer().isOn());
        assertEquals("nothing reopens the picker", 1, mHost.built);
        // A later visit starts clean: nothing of the cut reaches it.
        EditJournal next = new EditJournal();
        mWallpaper.attach(next);
        mEnv.drain();
        assertEquals(0, next.size());
        assertFalse(mEngine.isPending());
        assertEquals(0, mEnv.copies());
    }

    /**
     * Emulator 12-05: with the crop up, a photo tried showed the previous picture in the framing.
     * The crop frames the picture the live screen shows: the one just tried.
     */
    @Test
    public void cropFramesTheTriedPhoto() throws IOException {
        mEnv.kept = picked("pink.png");
        cardUp();
        mCard.framer().start();
        assertEquals("nothing tried: the current photo", mEnv.kept, mCard.framer().photo());
        mWallpaper.show(picked("blue.png"), false, null);
        mEnv.drain();
        File tried = mEngine.candidate();
        assertNotNull(tried);
        assertTrue("the crop stays up", mCard.framer().isOn());
        assertEquals("the crop frames the photo just tried", tried, mCard.framer().photo());
        assertNotNull("over the live screen", mHost.mounted);
    }

    /**
     * Emulator 12-05: one-finger drags with the crop up moved nothing. Through the real path, edit
     * mode's touch owner hands the drag to the crop's view, which moves the framing.
     */
    @Test
    public void cropDragMovesTheFraming() throws IOException {
        mEnv.kept = picked("tall.png");
        cardUp();
        mCard.framer().start();
        View crop = mHost.mounted;
        assertNotNull(crop);
        int width = 1080;
        int height = 2400;
        crop.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        crop.layout(0, 0, width, height);
        com.termux.app.things.ThingTouchView touch =
            new com.termux.app.things.ThingTouchView(mContext, new NoThings());
        touch.layout(0, 0, width, height);
        touch.setTwoFingerTarget(crop);
        assertFalse(mCard.framer().moved());
        long down = android.os.SystemClock.uptimeMillis();
        touch(touch, down, down, android.view.MotionEvent.ACTION_DOWN, 540, 1200);
        for (int i = 1; i <= 10; i++) {
            touch(touch, down, down + i * 16L, android.view.MotionEvent.ACTION_MOVE, 540 + i * 10, 1200 + i * 40);
        }
        touch(touch, down, down + 200L, android.view.MotionEvent.ACTION_UP, 640, 1600);
        assertTrue("a one-finger drag moved the framing", mCard.framer().moved());
    }

    private static void touch(@NonNull View view, long down, long at, int action, float x, float y) {
        android.view.MotionEvent event = android.view.MotionEvent.obtain(down, at, action, x, y, 0);
        view.onTouchEvent(event);
        event.recycle();
    }

    /** Edit mode's things with none under the finger. */
    private static final class NoThings implements com.termux.app.things.TouchDispatch.Target {
        @Nullable @Override public com.termux.app.things.ThingRegistry.Hit hit(float x, float y) { return null; }
        @Override public boolean isSelected(@NonNull String id) { return false; }
        @Override public boolean hasSelection() { return false; }
        @Override public void select(@NonNull com.termux.app.things.ThingRegistry.Hit hit) { }
        @Override public void add(@NonNull com.termux.app.things.ThingRegistry.Hit hit) { }
        @Override public boolean beginMove(@NonNull com.termux.app.things.ThingRegistry.Hit hit, float x, float y) {
            return false;
        }
        @Override public void move(@NonNull com.termux.app.things.ThingRegistry.Hit hit, float x, float y) { }
        @Override public void endMove(@NonNull com.termux.app.things.ThingRegistry.Hit hit, boolean canceled) { }
        @Override public boolean beginSize(@NonNull com.termux.app.things.ThingRegistry.Hit hit, float x, float y) {
            return false;
        }
        @Override public void size(@NonNull com.termux.app.things.ThingRegistry.Hit hit, float x, float y) { }
        @Override public void endSize(@NonNull com.termux.app.things.ThingRegistry.Hit hit, boolean canceled) { }
        @Override public void pinchIn() { }
    }

    @Test
    public void doneWithCropOnCommitsTheCut() throws IOException {
        // No photo tried this visit: the crop frames the current photo's kept original.
        mEnv.kept = picked("original.png");
        cardUp();
        cropMoved();
        close(true);
        mEnv.drain();
        assertEquals(1, mPictures.cuts);
        assertEquals("Done set the cut", 1, mPort.phoneSets);
        assertTrue(mPort.phone.startsWith("p-"));
        assertEquals(1, mEnv.photoChosen);
    }

    @Test
    public void doneCommitsOnlyLatestChoiceAcrossPhotoAndMotion() throws IOException {
        // A photo, then a video: the video is the last choice.
        FakePage page = cardUp();
        mWallpaper.show(picked("a.png"), false, null);
        mEnv.drain();
        mWallpaper.recordMotion(() -> true);
        page.pending = true;
        close(true);
        mEnv.drain();
        assertEquals("the video is committed", 1, page.committed);
        assertEquals("the photo never reaches the phone", 0, mPort.phoneSets);
        assertEquals("committed", mPort.onScreen);
        assertEquals("the scene is not ended", 0, mEnv.photoChosen);
        assertEquals(0, mEnv.copies());

        // A video, then a photo (still in flight at Done): the photo is the last choice.
        mWallpaper.attach(new EditJournal());
        page = cardUp();
        mWallpaper.recordMotion(() -> true);
        page.pending = true;
        mWallpaper.show(picked("b.png"), false, null);
        close(true);
        mEnv.drain();
        assertEquals("the video is left to be put back", 0, page.committed);
        assertEquals("one set: the photo", 1, mPort.phoneSets);
        assertTrue(mPort.phone.startsWith("p-"));
        assertEquals("the photo ends the scene", 1, mEnv.photoChosen);

        // A photo, then a video, then the video's Undo: the photo is the last choice again.
        mWallpaper.attach(mJournal = new EditJournal());
        page = cardUp();
        mWallpaper.show(picked("c.png"), false, null);
        mEnv.drain();
        mWallpaper.recordMotion(() -> true);
        assertTrue(mJournal.undo());
        page.pending = false;
        close(true);
        mEnv.drain();
        assertEquals(0, page.committed);
        assertEquals(2, mPort.phoneSets);
    }

    @Test
    public void failedLoadCanRetryOnNextShow() {
        mCard.build(mContext, mThing);
        mCard.shown(mThing);
        assertTrue(mCard.loading());
        // The picker could not load: the host closes it and never hands a page.
        mHost.navigator.close();
        assertFalse(mCard.loading());
        mCard.shown(mThing);
        assertEquals("the next show tries again", 2, mHost.built);
        FakePage page = new FakePage(mContext);
        mHost.ready.accept(page);
        assertSame(page, mCard.page());
    }

    @Test
    public void hiddenPickerDoesNotConsumeBack() {
        FakePage page = cardUp();
        page.consumesBack = true;
        assertTrue(mCard.back());
        // Another card is up now; the picker's page stays cached under it.
        mCard.hidden();
        assertFalse("Back reaches the visible card", mCard.back());
        mCard.shown(mThing);
        assertTrue(mCard.back());
    }

    private int pickerFrameHeight(FakePage page) {
        return ((View) page.root.getParent()).getLayoutParams().height;
    }

    private int dp(int dp) {
        return Math.round(dp * mContext.getResources().getDisplayMetrics().density);
    }

    @Test
    public void thePickerHoldsNoEmptyBandWhenPhotoHasNoStrip() {
        mCard.build(mContext, mThing);
        mCard.shown(mThing);
        FakePage page = new FakePage(mContext);
        page.contentHeight = dp(180);
        mHost.ready.accept(page);
        assertEquals(dp(180), pickerFrameHeight(page));

        // Video or Shader fills the fixed height; Photo again is its own height.
        page.contentHeight = -1;
        assertNotNull(page.contentChanged);
        page.contentChanged.run();
        assertEquals(dp(WallpaperCard.PICKER_HEIGHT_DP), pickerFrameHeight(page));
        page.contentHeight = dp(180);
        page.contentChanged.run();
        assertEquals(dp(180), pickerFrameHeight(page));
    }

    @Test
    public void recentsArrivingAfterOpenGrowThePicker() {
        mCard.build(mContext, mThing);
        mCard.shown(mThing);
        FakePage page = new FakePage(mContext);
        page.contentHeight = dp(180);
        mHost.ready.accept(page);
        int without = pickerFrameHeight(page);

        // The strip's tiles arrive: the frame grows so the strip shows.
        page.contentHeight = dp(300);
        page.contentChanged.run();
        assertTrue(pickerFrameHeight(page) > without);
        assertEquals(dp(300), pickerFrameHeight(page));

        // And back when they go.
        page.contentHeight = dp(180);
        page.contentChanged.run();
        assertEquals(without, pickerFrameHeight(page));
    }

    @Test
    public void chooseThePhotoIsNotClippedAtFontScale13() {
        android.content.res.Configuration config = new android.content.res.Configuration(
            mContext.getResources().getConfiguration());
        config.fontScale = 1.3f;
        Context big = mContext.createConfigurationContext(config);
        android.widget.Button choose = new android.widget.Button(big);
        choose.setText("Choose photo");
        FakePage page = new FakePage(mContext) {
            @Override public int contentHeightPx(int widthPx) {
                choose.measure(View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                return choose.getMeasuredHeight();
            }
        };
        mCard.build(mContext, mThing);
        mCard.shown(mThing);
        mHost.ready.accept(page);
        assertTrue("the frame holds what the control measures at the larger font",
            pickerFrameHeight(page) >= choose.getMeasuredHeight());
        assertTrue(choose.getMeasuredHeight() > 0);
    }

    @Test
    public void depthRowIsDimmedWithoutAPhotoAndSaysWhy() {
        DepthEffectsRow row = new DepthEffectsRow(mContext, com.termux.app.editmode.EditRows.KIT);
        row.show(DepthRow.of(false, false, false, null, 0));
        assertFalse(row.door().isEnabled());
        assertEquals(mContext.getString(com.termux.R.string.depth_effects_needs_photo), row.lineText().toString());

        row.show(DepthRow.of(false, false, true, null, 0));
        assertTrue(row.door().isEnabled());
        assertEquals("", row.lineText().toString());
        MaterialSwitch toggle = firstSwitch(row);
        assertNotNull(toggle);
        assertEquals("nothing made: no switch to turn", View.GONE, toggle.getVisibility());
    }

    @Test
    public void wallpaperCardsDepthRowOpensTheCardAndItsSwitchShowsWhatIsMade() {
        DepthEffectsRow row = new DepthEffectsRow(mContext, com.termux.app.editmode.EditRows.KIT);
        final boolean[] opened = {false};
        final boolean[] switched = {false};
        row.setActions(new DepthEffectsRow.Actions() {
            @Override public void onOpen() {
                opened[0] = true;
            }

            @Override public void onSwitch(boolean on) {
                switched[0] = on;
            }
        });
        row.show(DepthRow.of(false, false, true, null, 0));
        mWallpaper.setDepthRow(row);

        ViewGroup card = (ViewGroup) mCard.build(mContext, mThing);
        assertTrue("the row is in the card", isInside(card, row));
        row.door().performClick();
        assertTrue("a tap on the row opens the Depth card", opened[0]);

        row.show(DepthRow.of(false, true, true, null, 0));
        MaterialSwitch toggle = firstSwitch(row);
        assertNotNull(toggle);
        assertEquals(View.VISIBLE, toggle.getVisibility());
        toggle.setChecked(true);
        assertTrue("switching it on reaches the depth provider", switched[0]);
    }

    @Test
    public void aDepthRowThatRegistersAfterTheCardIsBuiltJoinsWhenTheCardShows() {
        ViewGroup card = (ViewGroup) mCard.build(mContext, mThing);
        DepthEffectsRow row = new DepthEffectsRow(mContext, com.termux.app.editmode.EditRows.KIT);
        assertFalse(isInside(card, row));
        mWallpaper.setDepthRow(row);
        mCard.shown(mThing);
        assertTrue(isInside(card, row));
        mWallpaper.setDepthRow(null);
        mCard.shown(mThing);
        assertFalse("a row taken back leaves the card", isInside(card, row));
    }

    @Test
    public void thePickerIsBuiltOnlyWhenTheCardShowsAndOnce() {
        mCard.build(mContext, mThing);
        assertEquals("building the card is not showing it", 0, mHost.built);
        mCard.shown(mThing);
        mCard.shown(mThing);
        assertEquals("a card shown twice asks once while it loads", 1, mHost.built);
        assertTrue(mCard.loading());
        assertTrue(mHost.navigator.isLive());
    }

    @Test
    public void theBuiltPageStandsInTheCardAndLetsGoWithIt() {
        mCard.build(mContext, mThing);
        mCard.shown(mThing);
        FakePage page = new FakePage(mContext);
        mHost.ready.accept(page);
        assertSame(page, mCard.page());
        assertEquals(1, page.shown);
        assertNotNull(page.root.getParent());
        mCard.shown(mThing);
        assertEquals("a page already up is not built again", 1, mHost.built);

        mCard.released();
        assertEquals(1, page.released);
        assertNull(page.root.getParent());
        assertNull(mCard.page());
    }

    @Test
    public void aPageThatAnswersAfterTheCardWasReleasedLetsGoAtOnce() {
        mCard.build(mContext, mThing);
        mCard.shown(mThing);
        AppearanceSurfaceController.Navigator navigator = mHost.navigator;
        Consumer<AppearanceSurfaceController.OverviewPage> ready = mHost.ready;
        mCard.released();
        assertFalse("a navigator of an older visit is not live", navigator.isLive());
        FakePage late = new FakePage(mContext);
        ready.accept(late);
        assertEquals(1, late.released);
        assertNull(mCard.page());
    }

    @Test
    public void doneCommitsAPreviewedScenePageAndAnyOtherLeavingDoesNot() {
        FakePage page = cardUp();
        page.pending = true;
        mWallpaper.leaving(false);
        mCard.leaving(false);
        assertEquals(0, page.committed);
        mWallpaper.attach(new EditJournal());
        mWallpaper.leaving(true);
        mCard.leaving(true);
        assertEquals(1, page.committed);
        mWallpaper.attach(new EditJournal());
        page.pending = false;
        mWallpaper.leaving(true);
        assertEquals("nothing pending, nothing to commit", 1, page.committed);
    }

    @Test
    public void backGoesToThePagesOwnBackFirst() {
        mCard.build(mContext, mThing);
        mCard.shown(mThing);
        FakePage page = new FakePage(mContext);
        mHost.ready.accept(page);
        assertFalse(mCard.back());
        page.consumesBack = true;
        assertTrue(mCard.back());
    }

    @Test
    public void editModeStaysThroughAStopOnlyWhileAStepTheCardLaunchedIsOut() {
        assertFalse(WallpaperCard.staysThroughStop(true, false, false, false));
        assertTrue(WallpaperCard.staysThroughStop(true, true, false, false));
        assertTrue("a video at its framing step", WallpaperCard.staysThroughStop(true, false, true, false));
        assertTrue(WallpaperCard.staysThroughStop(true, false, false, true));
        assertFalse("no picker up", WallpaperCard.staysThroughStop(false, true, true, true));
    }

    private static boolean isInside(@NonNull ViewGroup parent, @NonNull View view) {
        for (View up = view; up != null; ) {
            if (up == parent) return true;
            if (!(up.getParent() instanceof View)) return false;
            up = (View) up.getParent();
        }
        return false;
    }

    @Nullable
    private static MaterialSwitch firstSwitch(@NonNull ViewGroup group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof MaterialSwitch) return (MaterialSwitch) child;
            if (child instanceof ViewGroup) {
                MaterialSwitch found = firstSwitch((ViewGroup) child);
                if (found != null) return found;
            }
        }
        return null;
    }

    /** A picker's slots that only count what reached the phone through them. */
    private static final class EditWallpaperTestSlots implements WallpaperPickerPage.Slots {
        int applies;

        @NonNull @Override public WallpaperSlots.State read() {
            return new WallpaperSlots.State(WallpaperSlots.Choice.photo(), WallpaperSlots.Choice.sameAsHome());
        }

        @Override public void apply(@NonNull WallpaperSlots.Slot slot, @NonNull WallpaperSlots.Choice choice,
                                    WallpaperSlots.Callback cb) {
            applies++;
            if (cb != null) cb.onDone(true, null);
        }
    }
}
