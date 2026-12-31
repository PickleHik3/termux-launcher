package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.SharedPreferences;
import android.view.ContextThemeWrapper;
import android.view.View;

import androidx.annotation.NonNull;

import com.google.android.material.button.MaterialButtonToggleGroup;
import com.termux.R;
import com.termux.app.chrome.scene.ScenePreview;
import com.termux.app.chrome.scene.ShaderStore;
import com.termux.app.chrome.scene.WallpaperMotion;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;
import android.app.Application;

/**
 * The Photo | Video | Shader host on Android 13: it opens on the stored motion, the Shader kind
 * lists shaders and opens the editor, Back goes from the editor to the list, an empty shader is
 * not applied, the Video page has Back to photo only while a motion is in
 * use, and terminal-app mode shows the phone-wallpaper switch. Thumbnails stay blank here (GL
 * does not draw under Robolectric). Android 9 and below: {@link WallpaperLiveHostBelow29Test}.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {android.os.Build.VERSION_CODES.TIRAMISU}, qualifiers = "w411dp-h891dp-xxhdpi", application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class WallpaperLiveHostTest {

    private Activity mActivity;
    private ContextThemeWrapper mThemed;
    private SharedPreferences mStore;

    @Before
    public void setUp() {
        mActivity = Robolectric.buildActivity(Activity.class).setup().get();
        mThemed = new ContextThemeWrapper(mActivity, R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(mActivity, false);
        assertNotNull(prefs);
        mStore = prefs.getSharedPreferences();
        ShaderStore.apply(mActivity, mStore, WallpaperMotion.photo());
    }

    @NonNull
    private WallpaperLiveHost open(boolean homeApp) {
        return open(homeApp, mActivity, mThemed);
    }

    @NonNull
    private WallpaperLiveHost open(boolean homeApp, @NonNull Activity activity, @NonNull ContextThemeWrapper themed) {
        WallpaperPickerPage.Slots slots = new WallpaperPickerPage.Slots() {
            @NonNull @Override public WallpaperSlots.State read() {
                return new WallpaperSlots.State(WallpaperSlots.Choice.photo(), WallpaperSlots.Choice.sameAsHome());
            }

            @Override public void apply(@NonNull WallpaperSlots.Slot slot, @NonNull WallpaperSlots.Choice choice,
                                        @androidx.annotation.Nullable WallpaperSlots.Callback cb) {}

            @Override public boolean isHomeApp() {
                return homeApp;
            }
        };
        WallpaperPickerPage picker = new WallpaperPickerPage(themed, slots, new WallpaperPickerPage.Listener() {
            @Override public void onPickPhoto(@NonNull WallpaperSlots.Slot slot, @NonNull WallpaperPickerPage.ReturnState back) {}
            @Override public void onApplied(@NonNull WallpaperSlots.Slot slot, @NonNull WallpaperSlots.Choice choice) {}
        }, () -> {});
        WallpaperLiveHost host = new WallpaperLiveHost(themed, picker, () -> {});
        activity.setContentView(host.root());
        return host;
    }

    private static void tap(View v) {
        v.performClick();
    }

    @Test
    public void opensOnPhotoWithNothingInUse() {
        WallpaperLiveHost host = open(true);
        assertEquals(WallpaperMotion.Kind.PHOTO, host.kind());
        assertFalse(host.showingLive());
        assertNotNull(host.list());
        assertEquals(View.VISIBLE, host.picker().root().getVisibility());
        assertEquals(View.GONE, host.list().root().getVisibility());
        assertEquals(View.GONE, host.video().root().getVisibility());
    }

    @Test
    public void theKindRowOffersPhotoVideoAndShader() {
        WallpaperLiveHost host = open(true);
        MaterialButtonToggleGroup group = host.root().findViewById(R.id.segmented_pill_track);
        int visible = 0;
        for (int i = 0; i < group.getChildCount(); i++) {
            if (group.getChildAt(i).getVisibility() == View.VISIBLE) visible++;
        }
        assertEquals(3, visible);
        assertEquals(R.id.segmented_pill_default, group.getCheckedButtonId());

        group.check(R.id.segmented_pill_third);
        assertEquals(WallpaperMotion.Kind.SHADER, host.kind());
        assertTrue(host.showingLive());
        assertEquals(View.GONE, host.picker().root().getVisibility());
        assertEquals(View.VISIBLE, host.list().root().getVisibility());

        group.check(R.id.segmented_pill_capsule);
        assertEquals(WallpaperMotion.Kind.VIDEO, host.kind());
        assertEquals(View.VISIBLE, host.video().root().getVisibility());
        assertEquals(View.GONE, host.list().root().getVisibility());

        group.check(R.id.segmented_pill_default);
        assertEquals(WallpaperMotion.Kind.PHOTO, host.kind());
        assertEquals(View.VISIBLE, host.picker().root().getVisibility());
    }

    /** Emulator, 12-31: with edit mode open, the shader came back over a photo set by command. */
    @Test
    public void aPhotoSetByCommandWhileOpenIsNotUndoneByClosing() {
        ShaderStore.apply(mActivity, mStore, WallpaperMotion.shader("abc"));
        WallpaperLiveHost host = open(true);

        PhotoShaderNotification.photoSetOutside(mActivity);
        host.release();

        assertEquals(WallpaperMotion.photo(), ShaderStore.readMotion(mStore));
    }

    /** The shader the card opened with, back by Revert, is not what plays once a command set a photo. */
    @Test
    public void aPhotoSetByCommandAfterARevertStaysThroughDone() throws Exception {
        String id = savedShader("Waves");
        ShaderStore.apply(mActivity, mStore, WallpaperMotion.shader("abc"));
        WallpaperLiveHost host = open(true);
        java.util.List<WallpaperSteps.Back> steps = new java.util.ArrayList<>();
        host.setStepRecorder(steps::add, step -> {});
        host.previewMotion(WallpaperMotion.shader(id));
        host.photoTries().putOpeningBack();
        assertEquals("the try and the Revert", 2, steps.size());

        PhotoShaderNotification.photoSetOutside(mActivity);

        assertFalse("Done has nothing to set", host.hasPendingChanges());
        assertTrue(steps.get(1).undo());
        assertEquals("Undo of the Revert plays the tried shader", WallpaperMotion.shader(id), ScenePreview.motion());
        host.release();
        assertEquals(WallpaperMotion.photo(), stored());
    }

    @Test
    public void opensOnShaderWhileOneIsInUse_withBackToPhotoOnTheList() {
        ShaderStore.apply(mActivity, mStore, WallpaperMotion.shader("abc"));
        WallpaperLiveHost host = open(true);
        assertEquals(WallpaperMotion.Kind.SHADER, host.kind());
        // The sheet must not wait on the GONE photo picker's readiness (it never comes).
        assertTrue(host.showingLive());
        assertEquals(View.GONE, host.picker().root().getVisibility());
        assertEquals(View.VISIBLE, host.list().backToPhotoButton().getVisibility());
    }

    @Test
    public void opensOnVideoWhileOneIsInUse() {
        ShaderStore.apply(mActivity, mStore, WallpaperMotion.video("loop.mp4"));
        WallpaperLiveHost host = open(true);
        assertEquals(WallpaperMotion.Kind.VIDEO, host.kind());
        assertEquals(View.VISIBLE, host.video().backToPhotoButton().getVisibility());
    }

    @Test
    public void theVideoPageOpensWithTheStoredStatusLine() {
        ShaderStore.apply(mActivity, mStore, WallpaperMotion.video("127.gif"));
        mStore.edit().putString("wallpaper_video_hint", "GIF 320x320").commit();
        WallpaperLiveHost host = open(true);
        host.video().show(WallpaperMotion.video("127.gif"), 30);
        host.video().setHint("In use: 127.gif\nGIF 320x320");
        host.video().setBusy(false);
        assertEquals(View.VISIBLE, host.video().hintLine().getVisibility());
        assertEquals("In use: 127.gif\nGIF 320x320", host.video().hintLine().getText().toString());
        MaterialButtonToggleGroup group = host.root().findViewById(R.id.segmented_pill_track);
        group.check(R.id.segmented_pill_default);
        group.check(R.id.segmented_pill_capsule);
        assertEquals(View.VISIBLE, host.video().hintLine().getVisibility());
        assertTrue(host.video().hintLine().getText().toString().startsWith("In use: 127.gif"));
    }

    /** The card sizes its picker frame from this height: the Frame rate row must sit inside it. */
    @Test
    public void theVideoSideAsksForItsWholeHeight_soTheFrameRateIsNotClipped() {
        WallpaperLiveHost host = open(true);
        MaterialButtonToggleGroup group = host.root().findViewById(R.id.segmented_pill_track);
        group.check(R.id.segmented_pill_capsule);
        host.video().setHint("loop.mp4 · 1080×2400 · 30 fps");
        host.video().setBackToPhotoVisible(true);
        int width = 1100;
        int asked = host.contentHeightPx(width);
        assertTrue("Video asks for a height of its own, not the fixed one", asked > 0);
        View root = host.root();
        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(asked, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, width, asked);
        for (int id : new int[] {R.id.video_knob_rate, R.id.video_back_to_photo}) {
            View view = root.findViewById(id);
            int bottom = view.getHeight();
            for (View v = view; v != root; v = (View) v.getParent()) bottom += v.getTop();
            assertTrue("bottom " + bottom + " within " + asked, bottom <= asked);
        }
    }

    /** In the card a shader's tile is a Photo tile's size, so the page must grow to hold what is under it. */
    @Test
    public void theShaderSideAsksForItsWholeHeight_soBackToPhotoIsNotClipped() {
        ShaderStore.apply(mActivity, mStore, WallpaperMotion.video("127.gif"));
        WallpaperLiveHost host = open(true);
        host.forCard(com.termux.app.editmode.EditRows.KIT, () -> {});
        MaterialButtonToggleGroup group = host.root().findViewById(R.id.segmented_pill_track);
        group.check(R.id.segmented_pill_third);
        host.list().showForTest(java.util.Arrays.asList("Rain window", "Slow Burn"), WallpaperMotion.video("127.gif"));
        int width = 1100;
        int asked = host.contentHeightPx(width);
        assertTrue("Shader asks for a height of its own, not the fixed one", asked > 0);
        View root = host.root();
        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(asked, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, width, asked);
        View back = root.findViewById(R.id.shader_list_back_to_photo);
        assertEquals(View.VISIBLE, back.getVisibility());
        int bottom = back.getHeight();
        for (View v = back; v != root; v = (View) v.getParent()) bottom += v.getTop();
        assertTrue("bottom " + bottom + " within " + asked, bottom <= asked);
        host.release();
    }

    /** The card's Photo, Video and Shader pages end their rows where the card's own rows end. */
    @Test
    public void inTheCardARowOfChipsEndsWhereItsRowDoes() {
        WallpaperLiveHost host = open(true);
        host.picker().forCard();
        host.forCard(com.termux.app.editmode.EditRows.KIT, () -> {});
        MaterialButtonToggleGroup group = host.root().findViewById(R.id.segmented_pill_track);
        java.util.List<String> early = new java.util.ArrayList<>();
        int rows = 0;
        for (int page : new int[] {R.id.segmented_pill_default, R.id.segmented_pill_capsule, R.id.segmented_pill_third}) {
            group.check(page);
            View root = host.root();
            root.measure(View.MeasureSpec.makeMeasureSpec(1100, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(3000, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 1100, 3000);
            rows += com.termux.app.editmode.RowEnds.under(root, host.kind().name(), early);
        }
        assertEquals(java.util.Collections.emptyList(), early);
        assertTrue("Frame rate is one", rows >= 1);
        host.release();
    }

    @Test
    public void inTheCardAFrameRateChipSetsTheRate() {
        ShaderStore.writeVideoRate(mStore, 30);
        WallpaperLiveHost host = open(true);
        host.forCard(com.termux.app.editmode.EditRows.KIT, () -> {});
        MaterialButtonToggleGroup group = host.root().findViewById(R.id.segmented_pill_track);
        group.check(R.id.segmented_pill_capsule);
        View chip = shownWith(host.root(), mActivity.getString(R.string.live_rate_60));
        assertNotNull(chip);

        tap(chip);

        assertEquals(60, mStore.getInt(ShaderStore.KEY_VIDEO_RATE, 0));
        assertTrue("and shows as the one in force", chip.isSelected());
        host.release();
    }

    private int rate() {
        return mStore.getInt(ShaderStore.KEY_VIDEO_RATE, 0);
    }

    /** The card open on Video with every step recorded, and its pill for {@code label}. */
    @NonNull
    private View ratePill(@NonNull WallpaperLiveHost host, int label) {
        host.forCard(com.termux.app.editmode.EditRows.KIT, () -> {});
        MaterialButtonToggleGroup group = host.root().findViewById(R.id.segmented_pill_track);
        group.check(R.id.segmented_pill_capsule);
        View chip = shownWith(host.root(), mActivity.getString(label));
        assertNotNull(chip);
        return chip;
    }

    /** Seen: 60 fps tapped, "nothing to undo" stood on, and Revert left 60 while Back gave 30. */
    @Test
    public void inTheCardAFrameRateIsOneUndoStep_andRevertPutsTheOpenedOneBack() {
        ShaderStore.writeVideoRate(mStore, 30);
        WallpaperLiveHost host = open(true);
        java.util.List<WallpaperSteps.Back> choices = new java.util.ArrayList<>();
        java.util.List<WallpaperSteps.Back> others = new java.util.ArrayList<>();
        host.setStepRecorder(choices::add, others::add);
        View sixty = ratePill(host, R.string.live_rate_60);

        tap(sixty);
        tap(sixty);
        assertEquals("the same rate again is no step", 1, others.size());
        assertTrue("it is no choice of what plays", choices.isEmpty());
        assertFalse("nothing for Done to set on the phone", host.hasPendingChanges());

        assertTrue(others.get(0).undo());
        assertEquals(30, rate());
        assertFalse("the pill follows", sixty.isSelected());

        tap(sixty);
        host.photoTries().putOpeningBack();
        assertEquals("Revert gives the rate the card opened with", 30, rate());
        assertEquals("as a step", 3, others.size());
        assertTrue(others.get(2).undo());
        assertEquals("whose Undo gives the tapped one again", 60, rate());
        host.release();
    }

    @Test
    public void doneKeepsAFrameRateChangedOnItsOwn_andLeavingWithoutItDoesNot() {
        ShaderStore.writeVideoRate(mStore, 30);
        WallpaperLiveHost host = open(true);
        host.setStepRecorder(step -> {}, step -> {});
        tap(ratePill(host, R.string.live_rate_60));
        host.photoTries().done();
        host.release();
        assertEquals("Done", 60, rate());

        WallpaperLiveHost again = open(true);
        again.setStepRecorder(step -> {}, step -> {});
        tap(ratePill(again, R.string.live_rate_15));
        assertEquals(15, rate());
        again.release();
        assertEquals("no Done", 60, rate());
    }

    /** Live blur off stops every moving wallpaper: the card says so in a row that opens the setting, and the row goes once it is on. */
    @Test
    public void inTheCardLiveBlurOffIsARowThatOpensIt() {
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences prefs =
            com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.build(mActivity, false);
        prefs.setLiveBlurEnabled(false);
        ShaderStore.apply(mActivity, mStore, WallpaperMotion.video("loop.mp4"));
        WallpaperLiveHost host = open(true);
        int[] opened = {0};
        host.forCard(com.termux.app.editmode.EditRows.KIT, () -> opened[0]++);
        String name = mActivity.getString(R.string.settings_performance_live_blur_title);
        View row = shownWith(host.root(), name);
        assertNotNull("the row stands while it is off", row);
        while (row != null && !row.hasOnClickListeners()) row = (View) row.getParent();
        assertNotNull(row);
        row.performClick();
        assertEquals(1, opened[0]);
        int fits[] = {0};
        host.setContentChangedListener(() -> fits[0]++);
        prefs.setLiveBlurEnabled(true);
        host.onWindowBack();
        assertNull("gone once it is on", shownWith(host.root(), name));
        assertEquals("the card fits its new height", 1, fits[0]);
        host.release();
    }

    /** The first text reading {@code words} whose view and parents up to {@code root} are visible. */
    private static View shownWith(View root, String words) {
        if (root.getVisibility() != View.VISIBLE) return null;
        if (root instanceof android.widget.TextView
            && words.contentEquals(((android.widget.TextView) root).getText())) return root;
        if (root instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = shownWith(group.getChildAt(i), words);
                if (found != null) return found;
            }
        }
        return null;
    }

    @Test
    public void theVideoSideReportsAChangeWhenItsContentGrows() {
        WallpaperLiveHost host = open(true);
        int[] changes = {0};
        host.setContentChangedListener(() -> changes[0]++);
        MaterialButtonToggleGroup group = host.root().findViewById(R.id.segmented_pill_track);
        group.check(R.id.segmented_pill_capsule);
        int before = changes[0];
        host.video().setHint("loop.mp4");
        assertTrue(changes[0] > before);
    }

    @Test
    public void chooseOffersVideosAndGifs() {
        // The pickers register on a ComponentActivity's result registry.
        Activity activity = Robolectric.buildActivity(androidx.activity.ComponentActivity.class).setup().get();
        WallpaperLiveHost host = open(true, activity,
            new ContextThemeWrapper(activity, R.style.Theme_TermuxActivity_DayNight_NoActionBar));
        tap(host.video().chooseButton());
        android.content.Intent intent = org.robolectric.Shadows.shadowOf(activity).getNextStartedActivity();
        assertNotNull(intent);
        assertEquals(android.content.Intent.ACTION_OPEN_DOCUMENT, intent.getAction());
        java.util.List<String> types = java.util.Arrays.asList(
            intent.getStringArrayExtra(android.content.Intent.EXTRA_MIME_TYPES));
        assertTrue(types.toString(), types.contains("video/*"));
        assertTrue(types.toString(), types.contains("image/gif"));
    }

    @Test
    public void theVideoPage_hasBackToPhotoOnlyWhileInUse() {
        WallpaperLiveHost host = open(true);
        host.video().show(WallpaperMotion.photo(), 30);
        assertEquals(View.VISIBLE, host.video().chooseButton().getVisibility());
        assertEquals(View.GONE, host.video().backToPhotoButton().getVisibility());
        assertEquals(View.GONE, host.video().hintLine().getVisibility());
        host.video().show(WallpaperMotion.video("loop.mp4"), 30);
        assertEquals(View.VISIBLE, host.video().backToPhotoButton().getVisibility());
    }

    @Test
    public void newShaderOpensTheEditor_andBackGoesToTheList() {
        MaterialButtonToggleGroup group = null;
        WallpaperLiveHost host = open(true);
        group = host.root().findViewById(R.id.segmented_pill_track);
        group.check(R.id.segmented_pill_third);
        assertFalse(host.consumeBack());
        tap(host.list().newButton());
        assertTrue(host.editorShown());
        ShaderEditorPage editor = host.editor();
        assertTrue(editor.isNew());
        // A new shader has nothing to delete or share and nothing in use to go back from.
        assertEquals(View.GONE, editor.deleteButton().getVisibility());
        assertEquals(View.GONE, editor.shareButton().getVisibility());
        assertEquals(View.GONE, editor.backToPhotoButton().getVisibility());
        assertEquals(View.GONE, editor.errorStrip().getVisibility());
        assertEquals(View.GONE, editor.tooHeavyLine().getVisibility());

        assertTrue(host.consumeBack());
        assertFalse(host.editorShown());
        ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS);
        assertEquals(View.VISIBLE, host.list().root().getVisibility());
        assertEquals(View.GONE, editor.root().getVisibility());
        assertFalse(host.consumeBack());
    }

    @Test
    public void applyingAnEmptyShader_showsTheMessageAndChangesNothing() {
        WallpaperLiveHost host = open(true);
        ((MaterialButtonToggleGroup) host.root().findViewById(R.id.segmented_pill_track))
            .check(R.id.segmented_pill_third);
        tap(host.list().newButton());
        ShaderEditorPage editor = host.editor();
        tap(editor.applyButton());
        assertEquals(View.VISIBLE, editor.errorStrip().getVisibility());
        assertEquals(mActivity.getString(R.string.shader_empty),
            ((android.widget.TextView) editor.errorStrip()).getText().toString());
        assertEquals(WallpaperMotion.photo(), ShaderStore.readMotion(mStore));
        assertTrue(editor.applyButton().isEnabled());
    }

    @Test
    public void theEditorShowsTooHeavyOnlyWhenTheRunningShaderHoldsForWeight() {
        WallpaperLiveHost host = open(true);
        host.setHeldReasonSource(() -> com.termux.app.chrome.scene.ShaderSafety.REASON_TOO_HEAVY);
        ((MaterialButtonToggleGroup) host.root().findViewById(R.id.segmented_pill_track))
            .check(R.id.segmented_pill_third);
        tap(host.list().newButton());
        assertEquals(View.VISIBLE, host.editor().tooHeavyLine().getVisibility());
        host.setHeldReasonSource(() -> null);
        host.consumeBack();
        tap(host.list().newButton());
        assertEquals(View.GONE, host.editor().tooHeavyLine().getVisibility());
    }

    @Test
    public void alsoPhoneRowShowsInTerminalAppModeOnly() {
        assertEquals(View.GONE, open(true).editor().alsoRow().getVisibility());
        assertEquals(View.VISIBLE, open(false).editor().alsoRow().getVisibility());
    }

    @Test
    public void aSceneAddedFromImportIsTriedAsItsTileWouldBe_orOpenedForItsPhoto() throws Exception {
        String id = savedShader("Rain");
        WallpaperLiveHost host = open(true);
        java.util.List<WallpaperSteps.Back> steps = new java.util.ArrayList<>();
        host.setStepRecorder(steps::add, step -> {});
        java.lang.reflect.Method added = WallpaperLiveHost.class.getDeclaredMethod("onSceneAdded",
            androidx.activity.result.ActivityResult.class);
        added.setAccessible(true);
        // A preview on the sheet, kept by Done and undone by Back, like a tile's tap: applied
        // behind the sheet's back, closing it would put the old wallpaper back.
        added.invoke(host, new androidx.activity.result.ActivityResult(android.app.Activity.RESULT_OK,
            new android.content.Intent().putExtra(SceneImportActivity.RESULT_ID, id)));
        await(() -> !steps.isEmpty());
        assertEquals(WallpaperMotion.shader(id), ScenePreview.motion());
        assertFalse(host.editorShown());

        String over = savedShader("Ring");
        added.invoke(host, new androidx.activity.result.ActivityResult(android.app.Activity.RESULT_OK,
            new android.content.Intent().putExtra(SceneImportActivity.RESULT_ID, over)
                .putExtra(SceneImportActivity.RESULT_NEEDS_PHOTO, true)));
        assertTrue("drawn over a photo it has not got: its editor, for the Photo row", host.editorShown());
        assertEquals(over, host.editor().id());
        host.release();
    }

    private String savedShader(String name) throws java.io.IOException {
        String id = ShaderStore.newId();
        ShaderStore.writeSource(mActivity, id, "void mainImage(out vec4 c, in vec2 p) { c = vec4(1.0); }");
        ShaderStore.writeMeta(mActivity, id, ShaderStore.Meta.defaults(name));
        return id;
    }

    @Test
    public void aShaderDoorBeforeThePickerIsBuilt_opensThatShadersEditor() throws Exception {
        String id = savedShader("Waves");
        // No picker is up: the request waits for the one the launcher builds next.
        open(true).release();
        assertTrue(ShaderEditorRequest.send(ShaderEditorRequest.encode(id, false)));
        WallpaperLiveHost host = open(true);
        assertTrue(host.showingLive());
        assertTrue(host.editorShown());
        assertEquals(id, host.editor().id());
        assertFalse(host.editor().isNew());
        assertEquals("a saved shader can be shared", View.VISIBLE, host.editor().shareButton().getVisibility());
    }

    @Test
    public void aShaderDoorWithThePickerUp_opensThatShadersEditor_andAGoneShaderShowsTheList() throws Exception {
        String id = savedShader("Waves");
        WallpaperLiveHost host = open(true);
        assertEquals(WallpaperMotion.Kind.PHOTO, host.kind());
        ShaderEditorRequest.send(ShaderEditorRequest.encode(id, false));
        assertTrue(host.editorShown());
        assertEquals(id, host.editor().id());

        ShaderStore.delete(mActivity, id);
        String other = ShaderStore.newId();
        ShaderEditorRequest.send(ShaderEditorRequest.encode(other, true));
        assertEquals(WallpaperMotion.Kind.SHADER, host.kind());
        assertFalse(host.editorShown());
    }

    /** A source that records the import and answers ok with {@code name}. */
    private static final class RecordingSource implements WallpaperLiveHost.VideoSource {
        final java.util.concurrent.CountDownLatch imported = new java.util.concurrent.CountDownLatch(1);
        volatile android.net.Uri uri;

        @NonNull @Override
        public Result importFile(@NonNull android.content.Context context, @NonNull android.net.Uri u) {
            uri = u;
            imported.countDown();
            return new Result(true, "clip.mp4", null, null);
        }
    }

    @Test
    public void aReleasedHostRefusesAFramedVideo_andARebuiltOneTakesIt_onVideo() throws Exception {
        android.net.Uri video = android.net.Uri.parse("content://media/picker/0/video/7");
        // The host that launched the framing was let go while the launcher was behind the step.
        WallpaperLiveHost launched = open(true);
        launched.release();
        assertTrue(launched.isReleased());
        assertFalse(launched.takeFramedVideo(video, Activity.RESULT_OK));

        // The picker opened again for the answer takes it: it turns to Video and imports it.
        WallpaperLiveHost rebuilt = open(true);
        RecordingSource source = new RecordingSource();
        rebuilt.setVideoSource(source);
        assertEquals(WallpaperMotion.Kind.PHOTO, rebuilt.kind());
        assertTrue(rebuilt.takeFramedVideo(video, Activity.RESULT_OK));
        assertEquals(WallpaperMotion.Kind.VIDEO, rebuilt.kind());
        assertEquals(View.VISIBLE, rebuilt.video().root().getVisibility());
        assertTrue(source.imported.await(5, java.util.concurrent.TimeUnit.SECONDS));
        assertEquals(video, source.uri);
    }

    @Test
    public void aCancelledFramingTurnsToVideoAndImportsNothing() throws Exception {
        WallpaperLiveHost host = open(true);
        RecordingSource source = new RecordingSource();
        host.setVideoSource(source);
        assertTrue(host.takeFramedVideo(android.net.Uri.parse("content://x/1"), Activity.RESULT_CANCELED));
        assertEquals(WallpaperMotion.Kind.VIDEO, host.kind());
        assertFalse(source.imported.await(200, java.util.concurrent.TimeUnit.MILLISECONDS));
    }

    @Test
    public void nothingIsAwaitedUntilAStepIsLaunched() {
        WallpaperLiveHost host = open(true);
        assertFalse(host.awaitingResult());
        host.release();
        assertFalse(host.awaitingResult());
    }

    @Test
    public void aShaderDoorKeepsAnEditorWithChangesOnAnotherShader() throws Exception {
        String first = savedShader("First");
        String second = savedShader("Second");
        WallpaperLiveHost host = open(true);
        ShaderEditorRequest.send(ShaderEditorRequest.encode(first, false));
        android.widget.EditText code = host.editor().root().findViewById(R.id.shader_code);
        code.setText("void mainImage(out vec4 c, in vec2 p) { c = vec4(0.5); }");
        ShaderEditorRequest.send(ShaderEditorRequest.encode(second, false));
        assertTrue(host.editorShown());
        assertEquals("the edits are not thrown away", first, host.editor().id());

        // Unchanged, the editor gives way to the requested shader.
        code.setText("void mainImage(out vec4 c, in vec2 p) { c = vec4(1.0); }");
        ShaderEditorRequest.send(ShaderEditorRequest.encode(second, false));
        assertEquals(second, host.editor().id());
    }

    /** A video source that stores the picked file as {@code name}, replacing what is stored, as the import does. */
    private static final class StoringSource implements WallpaperLiveHost.VideoSource {
        final String name;

        StoringSource(String name) {
            this.name = name;
        }

        @NonNull @Override
        public Result importFile(@NonNull android.content.Context context, @NonNull android.net.Uri u) {
            java.io.File dir = com.termux.app.chrome.scene.VideoImport.dir(context);
            dir.mkdirs();
            java.io.File[] old = dir.listFiles();
            if (old != null) for (java.io.File f : old) f.delete();
            try {
                java.nio.file.Files.write(new java.io.File(dir, name).toPath(), name.getBytes());
            } catch (java.io.IOException e) {
                return new Result(false, null, null, "io");
            }
            return new Result(true, name, null, null);
        }

        @NonNull @Override
        public Result importInto(@NonNull android.content.Context context, @NonNull android.net.Uri u,
                                 @NonNull Progress progress, @NonNull java.io.File into) {
            try {
                java.nio.file.Files.write(new java.io.File(into, name).toPath(), name.getBytes());
            } catch (java.io.IOException e) {
                return new Result(false, null, null, "io");
            }
            return new Result(true, name, null, null);
        }
    }

    /** Runs the main looper until {@code done} holds (the import runs on the host's own thread). */
    private static void await(java.util.function.BooleanSupplier done) throws InterruptedException {
        long end = System.currentTimeMillis() + 5000;
        while (!done.getAsBoolean() && System.currentTimeMillis() < end) {
            ShadowLooper.idleMainLooper();
            Thread.sleep(10);
        }
        ShadowLooper.idleMainLooper();
        assertTrue(done.getAsBoolean());
    }

    @NonNull
    private WallpaperMotion stored() {
        return ShaderStore.readMotion(mStore);
    }

    @NonNull
    private java.io.File storedVideo(String name, String body) throws java.io.IOException {
        java.io.File dir = com.termux.app.chrome.scene.VideoImport.root(mActivity);
        assertTrue(dir.isDirectory() || dir.mkdirs());
        java.io.File f = new java.io.File(dir, name);
        java.nio.file.Files.write(f.toPath(), body.getBytes());
        ShaderStore.apply(mActivity, mStore, WallpaperMotion.video(name));
        return f;
    }

    /** Imports {@code name} through the card's framing answer and waits for its Undo step. */
    private void importInCard(WallpaperLiveHost host, java.util.List<WallpaperSteps.Back> steps, String name)
            throws InterruptedException {
        int before = steps.size();
        host.setVideoSource(new StoringSource(name));
        assertTrue(host.takeFramedVideo(android.net.Uri.parse("content://x/" + name), Activity.RESULT_OK));
        await(() -> steps.size() == before + 1);
    }

    @NonNull
    private java.io.File staging() {
        return new java.io.File(new java.io.File(mActivity.getFilesDir(), "wallpaper"), "video-staging");
    }

    @Test
    public void storedVideoUntouchedUntilDone() throws Exception {
        java.io.File a = storedVideo("a.mp4", "mine");
        byte[] bytes = java.nio.file.Files.readAllBytes(a.toPath());
        java.util.Map<String, ?> prefsBefore = new java.util.HashMap<>(mStore.getAll());
        WallpaperLiveHost host = open(true);
        java.util.List<WallpaperSteps.Back> steps = new java.util.ArrayList<>();
        host.setStepRecorder(steps::add, step -> {});
        importInCard(host, steps, "b.mp4");

        // The try plays from staging; the stored choice, its files and the folder key are as they were.
        assertEquals(WallpaperMotion.video("b.mp4"), ScenePreview.motion());
        java.io.File staged = ScenePreview.videoDir();
        assertNotNull(staged);
        assertTrue(staged.getPath().startsWith(staging().getPath()));
        assertTrue(new java.io.File(staged, "b.mp4").isFile());
        assertEquals(staged, com.termux.app.chrome.scene.VideoImport.dir(mActivity));
        assertEquals(WallpaperMotion.video("a.mp4"), stored());
        assertEquals(prefsBefore.get(TermuxConstantsKeys.MOTION), mStore.getAll().get(TermuxConstantsKeys.MOTION));
        assertEquals(null, mStore.getString(com.termux.app.chrome.scene.VideoImport.KEY_VIDEO_FOLDER, null));
        assertTrue(java.util.Arrays.equals(bytes, java.nio.file.Files.readAllBytes(a.toPath())));
        assertTrue("Done has the try to set", host.hasPendingChanges());

        // Done: the try becomes the stored video, named in the choice; the old files go after.
        boolean[] done = new boolean[2];
        host.commit(() -> done[0] = true, () -> done[1] = true);
        await(() -> done[0] || done[1]);
        assertTrue(done[0]);
        assertEquals(WallpaperMotion.video("b.mp4"), stored());
        String id = mStore.getString(com.termux.app.chrome.scene.VideoImport.KEY_VIDEO_FOLDER, null);
        assertNotNull(id);
        java.io.File chosen = new java.io.File(com.termux.app.chrome.scene.VideoImport.root(mActivity), id);
        assertTrue(new java.io.File(chosen, "b.mp4").isFile());
        assertEquals(chosen, com.termux.app.chrome.scene.VideoImport.dir(mActivity));
        assertFalse("the old video went after the choice named the new one", a.exists());
        assertEquals("the try ends", null, ScenePreview.motion());
        host.release();
    }

    /** Whatever the card tries, the journal's listener hears of it: Undo, Revert and Done light by it. */
    @Test
    public void everyChangeOfTheCardReachesTheJournal() throws Exception {
        String id = savedShader("Waves");
        ShaderStore.writeVideoRate(mStore, 30);
        WallpaperLiveHost host = open(true);
        com.termux.app.journal.EditJournal journal = new com.termux.app.journal.EditJournal();
        WallpaperSteps steps = new WallpaperSteps();
        steps.attach(journal);
        int[] heard = {0};
        journal.listen(() -> heard[0]++);
        java.util.List<WallpaperSteps.Back> made = new java.util.ArrayList<>();
        host.setStepRecorder(back -> {
            steps.record(WallpaperSteps.Kind.MOTION, back);
            made.add(back);
        }, back -> steps.record(WallpaperSteps.Kind.OTHER, back));

        host.previewMotion(WallpaperMotion.shader(id));
        assertEquals("a shader", 1, heard[0]);
        importInCard(host, made, "b.mp4");
        assertEquals("a video", 2, heard[0]);
        tap(ratePill(host, R.string.live_rate_60));
        assertEquals("its frame rate", 3, heard[0]);
        tap(host.list().backToPhotoButton());
        ShadowLooper.idleMainLooper();
        assertEquals("Back to Photo", 4, heard[0]);
        assertEquals(4, journal.changes());

        for (int left = 3; left >= 0; left--) {
            assertTrue(journal.undo());
            assertEquals(left, journal.changes());
        }
        assertEquals(8, heard[0]);
        assertEquals(null, ScenePreview.motion());
        assertEquals(30, rate());
        host.release();
    }

    @Test
    public void undoAfterARevertPlaysTheTriedVideoAgain() throws Exception {
        storedVideo("a.mp4", "mine");
        WallpaperLiveHost host = open(true);
        java.util.List<WallpaperSteps.Back> steps = new java.util.ArrayList<>();
        host.setStepRecorder(steps::add, step -> {});
        importInCard(host, steps, "b.mp4");
        java.io.File b = ScenePreview.videoDir();

        host.photoTries().putOpeningBack();
        assertEquals("the stored video plays", null, ScenePreview.motion());
        assertFalse("Done has nothing to set", host.hasPendingChanges());
        assertEquals("one step", 2, steps.size());

        assertTrue(steps.get(1).undo());
        assertEquals(WallpaperMotion.video("b.mp4"), ScenePreview.motion());
        assertEquals(b, ScenePreview.videoDir());
        assertTrue("its file was kept", new java.io.File(b, "b.mp4").isFile());
        assertTrue(host.hasPendingChanges());
        host.release();
    }

    @Test
    public void undoAndBackDropStagingOnly() throws Exception {
        java.io.File a = storedVideo("a.mp4", "mine");
        WallpaperLiveHost host = open(true);
        java.util.List<WallpaperSteps.Back> steps = new java.util.ArrayList<>();
        host.setStepRecorder(steps::add, step -> {});
        importInCard(host, steps, "b.mp4");
        java.io.File b = ScenePreview.videoDir();
        importInCard(host, steps, "c.mp4");
        java.io.File c = ScenePreview.videoDir();
        assertNotNull(b);
        assertNotNull(c);

        // Undo: the newest try's files go; the one before plays again; nothing stored moved.
        assertTrue(steps.get(1).undo());
        assertEquals(WallpaperMotion.video("b.mp4"), ScenePreview.motion());
        assertEquals(b, ScenePreview.videoDir());
        await(() -> !c.exists());
        assertTrue(b.isDirectory());
        assertTrue(a.isFile());
        assertEquals(WallpaperMotion.video("a.mp4"), stored());
        assertTrue(host.hasPendingChanges());

        // Back (closing without Done): every try goes; the stored video plays, untouched.
        host.release();
        assertEquals(null, ScenePreview.motion());
        await(() -> !b.exists());
        assertTrue(a.isFile());
        assertEquals(WallpaperMotion.video("a.mp4"), stored());
        assertEquals(null, mStore.getString(com.termux.app.chrome.scene.VideoImport.KEY_VIDEO_FOLDER, null));
    }

    @Test
    public void releasedDuringFailedDoneClearsPreviewAndStaging() throws Exception {
        java.io.File a = storedVideo("a.mp4", "mine");
        WallpaperLiveHost host = open(true);
        java.util.List<WallpaperSteps.Back> steps = new java.util.ArrayList<>();
        host.setStepRecorder(steps::add, step -> {});
        importInCard(host, steps, "b.mp4");
        java.io.File staged = ScenePreview.videoDir();
        assertNotNull(staged);
        java.io.File visit = staged.getParentFile();
        // The try's folder is gone, so Done cannot move it in.
        for (java.io.File f : staged.listFiles()) f.delete();
        staged.delete();

        boolean[] done = new boolean[2];
        host.commit(() -> done[0] = true, () -> done[1] = true);
        // The card goes while Done is in flight.
        host.release();
        await(() -> done[0] || done[1]);
        assertTrue("Done failed", done[1]);
        assertEquals("the scene is not left playing the try", null, ScenePreview.motion());
        await(() -> !visit.exists());
        assertTrue(a.isFile());
        assertEquals(WallpaperMotion.video("a.mp4"), stored());
        assertEquals(null, mStore.getString(com.termux.app.chrome.scene.VideoImport.KEY_VIDEO_FOLDER, null));
    }

    /** The copies a visit makes go when another wallpaper is chosen, but not one the user has edited. */
    @Test
    public void aCopyEditedThisVisitStaysWhenAnotherWallpaperIsChosen() throws Exception {
        java.util.List<String> slugs = new java.util.ArrayList<>();
        for (com.termux.app.chrome.scene.ShaderExamples.Example e
            : com.termux.app.chrome.scene.ShaderExamples.load(mActivity)) if (!e.overPhoto()) slugs.add(e.slug);
        WallpaperLiveHost host = open(true);
        String edited = pickedCopy(host, slugs.get(0));
        String untouched = pickedCopy(host, slugs.get(1));
        String source = ShaderStore.readText(ShaderStore.sourceFile(mActivity, edited));
        ShaderStore.writeSource(mActivity, edited, source + "\n// mine");

        host.previewMotion(WallpaperMotion.photo());
        host.release();

        for (int i = 0; i < 100 && ShaderStore.sourceFile(mActivity, untouched).isFile(); i++) Thread.sleep(50);
        assertFalse("the untouched copy goes", ShaderStore.sourceFile(mActivity, untouched).isFile());
        assertTrue("the edited one stays", ShaderStore.sourceFile(mActivity, edited).isFile());
    }

    /** Taps the bundled shader {@code slug} and waits for the copy that plays it. */
    @NonNull
    private String pickedCopy(@NonNull WallpaperLiveHost host, @NonNull String slug) throws Exception {
        WallpaperMotion before = stored();
        host.pickExample(slug);
        for (int i = 0; i < 100 && before.equals(stored()); i++) {
            Thread.sleep(50);
            ShadowLooper.idleMainLooper();
        }
        assertEquals(slug + " plays", WallpaperMotion.Kind.SHADER, stored().kind);
        assertFalse(before.equals(stored()));
        return stored().id;
    }

    @Test
    public void failedShaderDoneKeepsTriesAndPreview() throws Exception {
        String id = savedShader("Waves");
        WallpaperLiveHost host = open(true);
        java.util.List<WallpaperSteps.Back> steps = new java.util.ArrayList<>();
        host.setStepRecorder(steps::add, step -> {});
        host.previewMotion(WallpaperMotion.shader(id));
        assertEquals(WallpaperMotion.shader(id), ScenePreview.motion());
        assertTrue(host.hasPendingChanges());

        // The apply fails: the scene keeps playing the try, which is still there to retry.
        host.mApplyOverride = (motion, cb) -> cb.onDone(LiveWallpaperApplier.Result.FAILED);
        boolean[] done = new boolean[2];
        host.commit(() -> done[0] = true, () -> done[1] = true);
        ShadowLooper.idleMainLooper();
        assertTrue(done[1]);
        assertFalse(done[0]);
        assertEquals(WallpaperMotion.shader(id), ScenePreview.motion());
        assertTrue("the try is still pending", host.hasPendingChanges());
        assertEquals("nothing stored moved", WallpaperMotion.photo(), stored());

        // The retry lands: the try ends only now.
        host.mApplyOverride = (motion, cb) -> cb.onDone(LiveWallpaperApplier.Result.IN_APP_ONLY);
        done[1] = false;
        host.commit(() -> done[0] = true, () -> done[1] = true);
        ShadowLooper.idleMainLooper();
        assertTrue(done[0]);
        assertEquals(null, ScenePreview.motion());
        host.release();
    }

    /**
     * The card's Undo, Back and Done never move or delete files on the main thread: those calls
     * sit inside the worker's tasks ({@code IO.execute}), and {@code VideoStaging} throws on main,
     * which the two tests above run Undo, Back and Done on.
     */
    @Test
    public void noMainThreadFileIo() throws Exception {
        String src = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
            "src/main/java/com/termux/app/chrome/wallpaper/WallpaperLiveHost.java")), java.nio.charset.StandardCharsets.UTF_8);
        String[] methods = {"private boolean undoTried(", "private void revertPreview(", "private void endPreview(",
            "private void dropStaging(", "public void commit(", "private void commitStaged("};
        String[] forbidden = {".delete(", ".renameTo(", ".listFiles(", ".mkdirs(", ".commit()",
            "VideoStaging.drop(", "VideoStaging.promote(", "VideoStaging.newImport(", "VideoStaging.sweep",
            "FileOutputStream", "FileInputStream", "Files."};
        for (String m : methods) {
            String body = withoutWorkerTasks(methodBody(src, m));
            for (String f : forbidden) {
                assertFalse(m + " calls " + f + " on the main thread", body.contains(f));
            }
        }
    }

    @NonNull
    private static String methodBody(String src, String signature) {
        int at = src.indexOf(signature);
        assertTrue(signature, at >= 0);
        int open = src.indexOf('{', at);
        int end = matching(src, open, '{', '}');
        return src.substring(open, end + 1);
    }

    /** {@code body} with every {@code IO.execute(...)} argument cut out. */
    @NonNull
    private static String withoutWorkerTasks(String body) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (true) {
            int at = body.indexOf("IO.execute(", i);
            if (at < 0) break;
            out.append(body, i, at);
            int open = at + "IO.execute".length();
            i = matching(body, open, '(', ')') + 1;
        }
        return out.append(body.substring(i)).toString();
    }

    private static int matching(String s, int open, char o, char c) {
        int depth = 0;
        for (int i = open; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == o) depth++;
            else if (ch == c && --depth == 0) return i;
        }
        throw new AssertionError("unbalanced");
    }

    /** The stored choice's preference key. */
    private static final class TermuxConstantsKeys {
        static final String MOTION = com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.KEY_WALLPAPER_MOTION;
    }

    @Test
    public void cardBackToPhotoPreviewsAndUndoes() {
        ShaderStore.apply(mActivity, mStore, WallpaperMotion.shader("abc"));
        WallpaperLiveHost host = open(true);
        java.util.List<WallpaperSteps.Back> steps = new java.util.ArrayList<>();
        host.setStepRecorder(steps::add, step -> {});
        assertFalse(host.hasPendingChanges());
        tap(host.list().backToPhotoButton());
        ShadowLooper.idleMainLooper();
        assertEquals("the photo is tried", WallpaperMotion.photo(), ScenePreview.motion());
        assertEquals("nothing stored changed", WallpaperMotion.shader("abc"), stored());
        assertEquals("one step", 1, steps.size());
        assertTrue("Done puts the photos back on the phone; nothing was set yet", host.hasPendingChanges());

        assertTrue(steps.get(0).undo());
        assertEquals(null, ScenePreview.motion());
        assertEquals(WallpaperMotion.shader("abc"), stored());
        assertFalse(host.hasPendingChanges());

        // Back to Photo again, then closing without Done: the shader plays, never having moved.
        tap(host.list().backToPhotoButton());
        ShadowLooper.idleMainLooper();
        assertEquals(WallpaperMotion.photo(), ScenePreview.motion());
        host.release();
        assertEquals(null, ScenePreview.motion());
        assertEquals(WallpaperMotion.shader("abc"), stored());
    }

    @Test
    public void photoAfterShaderStopsTheShaderPreview() throws Exception {
        String id = savedShader("Waves");
        WallpaperLiveHost host = open(true);
        java.util.List<WallpaperSteps.Back> steps = new java.util.ArrayList<>();
        host.setStepRecorder(steps::add, step -> {});
        host.previewMotion(WallpaperMotion.shader(id));
        assertEquals(WallpaperMotion.shader(id), ScenePreview.motion());

        // A photo tried after it: the last choice wins and the scene stops playing the shader.
        java.io.File photo = new java.io.File(mActivity.getCacheDir(), "p-1.png");
        EditWallpaper.PhotoTries tries = host.photoTries();
        tries.tried(photo);
        assertEquals(WallpaperMotion.photo(), ScenePreview.motion());

        // Undo of the photo brings the shader back; Undo of the shader then ends the preview.
        tries.gone(photo);
        assertEquals(WallpaperMotion.shader(id), ScenePreview.motion());
        assertTrue(steps.get(0).undo());
        assertEquals(null, ScenePreview.motion());
        host.release();
    }

    @Test
    public void aPhotoTriedWithNothingPlayingLeavesTheSceneAlone() {
        WallpaperLiveHost host = open(true);
        host.setStepRecorder(step -> {}, step -> {});
        host.photoTries().tried(new java.io.File(mActivity.getCacheDir(), "p-2.png"));
        assertEquals(null, ScenePreview.motion());
        host.release();
    }

    @Test
    public void shaderTryIsAnUndoStep() throws Exception {
        String id = savedShader("Waves");
        WallpaperLiveHost host = open(true);
        java.util.List<WallpaperSteps.Back> steps = new java.util.ArrayList<>();
        host.setStepRecorder(steps::add, step -> {});
        // The card's own path: a tap on a saved shader's tile.
        java.lang.reflect.Method pick = WallpaperLiveHost.class.getDeclaredMethod("pickShader", String.class);
        pick.setAccessible(true);
        pick.invoke(host, id);
        await(() -> !steps.isEmpty());
        assertEquals("one Undo step", 1, steps.size());
        assertEquals(WallpaperMotion.shader(id), ScenePreview.motion());
        assertEquals("nothing stored moved", WallpaperMotion.photo(), stored());

        assertTrue(steps.get(0).undo());
        assertEquals(null, ScenePreview.motion());
        host.release();
    }

    @Test
    public void shaderCarouselRestoresAfterRebuild() {
        java.util.List<String> names = java.util.Arrays.asList("a", "b", "c", "d", "e", "f", "g", "h", "i", "j");
        WallpaperLiveHost first = open(true);
        ShaderListPage list = first.list();
        layOutAt(list.root());
        list.showForTest(names, WallpaperMotion.photo());
        layOutAt(list.root());
        int max = list.rowScroll().getScrollX();
        ((android.widget.HorizontalScrollView) list.rowScroll()).scrollTo(150, 0);
        int x = list.rowScrollX();
        assertTrue("the row is wider than the page and scrolled", x > 0);
        int posY = first.gridScrollY();
        int posX = first.gridScrollX();
        assertEquals(x, posX);
        first.release();

        WallpaperLiveHost second = open(true);
        second.restoreSide(true, posX, posY);
        ShaderListPage again = second.list();
        layOutAt(again.root());
        again.showForTest(names, WallpaperMotion.photo());
        layOutAt(again.root());
        assertEquals("the carousel is where it was", x, again.rowScrollX());
        second.release();
    }

    private void layOutAt(@NonNull View v) {
        float d = mThemed.getResources().getDisplayMetrics().density;
        int w = Math.round(360 * d);
        int h = Math.round(228 * d);
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, h);
    }
}
