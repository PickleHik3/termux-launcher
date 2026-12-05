package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.SharedPreferences;
import android.view.ContextThemeWrapper;
import android.view.View;

import androidx.annotation.NonNull;

import com.google.android.material.button.MaterialButtonToggleGroup;
import com.termux.R;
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
 * not applied, the Video page has its format line and Back to photo only while a motion is in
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
        WallpaperPickerPage picker = new WallpaperPickerPage(mThemed, slots, new WallpaperPickerPage.Listener() {
            @Override public void onPickPhoto(@NonNull WallpaperSlots.Slot slot, @NonNull WallpaperPickerPage.ReturnState back) {}
            @Override public void onApplied(@NonNull WallpaperSlots.Slot slot, @NonNull WallpaperSlots.Choice choice) {}
            @Override public void onOpenLook() {}
            @Override public void onOpenIcons() {}
        }, () -> {});
        WallpaperLiveHost host = new WallpaperLiveHost(mThemed, picker, () -> {});
        mActivity.setContentView(host.root());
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

    @Test
    public void theVideoPage_hasTheFormatLineAndBackToPhotoOnlyWhileInUse() {
        WallpaperLiveHost host = open(true);
        host.video().show(WallpaperMotion.photo(), 30);
        android.widget.TextView format = host.video().root().findViewById(R.id.video_format);
        assertTrue(format.getText().toString().startsWith("Best: an H.265 MP4"));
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
        // A new shader has nothing to delete and nothing in use to go back from.
        assertEquals(View.GONE, editor.deleteButton().getVisibility());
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
    public void theVideoSourceUntilWaveB_saysVideoIsNotReady() {
        WallpaperLiveHost.VideoSource.Result r = WallpaperLiveHost.VideoSource.UNAVAILABLE
            .importFile(mActivity, android.net.Uri.parse("content://x/y"));
        assertFalse(r.ok);
        assertEquals("Video arrives in the next build", r.error);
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

    @Test
    public void replacingVideoKeepsPriorMediaUntilDone() throws Exception {
        java.io.File dir = com.termux.app.chrome.scene.VideoImport.dir(mActivity);
        assertTrue(dir.isDirectory() || dir.mkdirs());
        java.io.File a = new java.io.File(dir, "a.mp4");
        java.nio.file.Files.write(a.toPath(), "a".getBytes());
        ShaderStore.apply(mActivity, mStore, WallpaperMotion.video("a.mp4"));
        // The card opens over the running video; each preview is one step of edit mode's journal.
        WallpaperLiveHost host = open(true);
        java.util.List<WallpaperSteps.Back> steps = new java.util.ArrayList<>();
        host.setStepRecorder(steps::add);
        host.setVideoSource(new StoringSource("b.mp4"));
        assertTrue(host.takeFramedVideo(android.net.Uri.parse("content://x/b"), Activity.RESULT_OK));
        await(() -> steps.size() == 1);
        assertEquals("the new video is previewed", WallpaperMotion.video("b.mp4"), stored());
        assertTrue("Done still has it to set: nothing was set yet", host.hasPendingChanges());
        assertFalse(a.exists());

        // Undo plays the previous video again, its files back in place.
        assertTrue(steps.get(0).undo());
        // The files go back on the host's worker, then the choice naming them follows.
        await(() -> WallpaperMotion.video("a.mp4").equals(stored()));
        assertTrue(a.isFile());
        assertFalse(new java.io.File(dir, "b.mp4").exists());
        assertFalse(host.hasPendingChanges());

        // Two imports, then closing without Done: the video the card opened with is back.
        host.setVideoSource(new StoringSource("c.mp4"));
        assertTrue(host.takeFramedVideo(android.net.Uri.parse("content://x/c"), Activity.RESULT_OK));
        await(() -> steps.size() == 2);
        host.setVideoSource(new StoringSource("d.mp4"));
        assertTrue(host.takeFramedVideo(android.net.Uri.parse("content://x/d"), Activity.RESULT_OK));
        await(() -> steps.size() == 3);
        assertEquals(WallpaperMotion.video("d.mp4"), stored());
        host.release();
        await(() -> WallpaperMotion.video("a.mp4").equals(stored()));
        assertTrue(a.isFile());
        assertFalse(new java.io.File(dir, "c.mp4").exists());
        assertFalse(new java.io.File(dir, "d.mp4").exists());
    }

    @Test
    public void cardBackToPhotoPreviewsAndUndoes() {
        ShaderStore.apply(mActivity, mStore, WallpaperMotion.shader("abc"));
        WallpaperLiveHost host = open(true);
        java.util.List<WallpaperSteps.Back> steps = new java.util.ArrayList<>();
        host.setStepRecorder(steps::add);
        assertFalse(host.hasPendingChanges());
        tap(host.list().backToPhotoButton());
        ShadowLooper.idleMainLooper();
        assertEquals("the photo is previewed", WallpaperMotion.photo(), stored());
        assertEquals("one step", 1, steps.size());
        assertTrue("Done puts the photos back on the phone; nothing was set yet", host.hasPendingChanges());

        assertTrue(steps.get(0).undo());
        assertEquals(WallpaperMotion.shader("abc"), stored());
        assertFalse(host.hasPendingChanges());

        // Back to Photo again, then closing without Done: the shader is back.
        tap(host.list().backToPhotoButton());
        ShadowLooper.idleMainLooper();
        assertEquals(WallpaperMotion.photo(), stored());
        host.release();
        assertEquals(WallpaperMotion.shader("abc"), stored());
    }
}
