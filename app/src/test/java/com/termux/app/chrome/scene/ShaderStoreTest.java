package com.termux.app.chrome.scene;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** What a saved shader reads back as, and where its photo and depth image live. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class ShaderStoreTest {

    private final Context mContext = ApplicationProvider.getApplicationContext();

    private Uri picked(String name) throws IOException {
        File f = new File(mContext.getCacheDir(), name);
        Files.write(f.toPath(), new byte[] {7, 7});
        return Uri.fromFile(f);
    }

    @Test
    public void metaRoundTripsWithAndWithoutDepth() {
        ShaderStore.Meta with = new ShaderStore.Meta("A", ShaderSafety.Quality.HALF, 30, "p.png", "d.png");
        ShaderStore.Meta back = ShaderStore.Meta.parse(with.toJson(), "x");
        assertEquals("p.png", back.texture);
        assertEquals("d.png", back.depth);
        ShaderStore.Meta without = new ShaderStore.Meta("A", ShaderSafety.Quality.HALF, 30, "p.png", null);
        assertNull(ShaderStore.Meta.parse(without.toJson(), "x").depth);
        assertFalse(without.toJson().contains("depth"));
    }

    @Test
    public void keepMovingSurvivesASaveAndAShaderSavedBeforeItRests() {
        ShaderStore.Meta on = new ShaderStore.Meta("A", ShaderSafety.Quality.HALF, 30, null, null, true);
        assertTrue(ShaderStore.Meta.parse(on.toJson(), "x").keepMoving);
        ShaderStore.Meta old = ShaderStore.Meta.parse("{\"name\":\"Old\",\"quality\":\"half\",\"rate\":30}", "x");
        assertFalse(old.keepMoving);
    }

    @Test
    public void knobsSurviveASaveAndAnOldShaderReadsTheDefaults() {
        ShaderKnobs knobs = ShaderKnobs.DEFAULT.withSpeed(1.5f).withIntensity(0.8f)
            .withColors(new int[] {0xff2040, 0x102030, 0xffffff}).withParam("uStorm", 1.2f);
        ShaderStore.Meta saved = ShaderStore.Meta.parse(new ShaderStore.Meta("A", ShaderSafety.Quality.HALF, 30,
            null, null, false, knobs).toJson(), "x");
        assertEquals(knobs, saved.knobs);
        ShaderStore.Meta old = ShaderStore.Meta.parse("{\"name\":\"Old\",\"quality\":\"half\",\"rate\":30}", "x");
        assertEquals(ShaderKnobs.DEFAULT, old.knobs);
        assertTrue(old.knobs.followsLook());
    }

    @Test
    public void knobValuesFromAFileAreHeldToTheirRanges() {
        ShaderStore.Meta m = ShaderStore.Meta.parse(
            "{\"name\":\"A\",\"speed\":9,\"intensity\":-1,\"colors\":[\"#zzz\"]}", "x");
        assertEquals(ShaderKnobs.SPEED_MAX, m.knobs.speed, 0f);
        assertEquals(0f, m.knobs.intensity, 0f);
        assertTrue("colours it cannot read follow the Look", m.knobs.followsLook());
    }

    @Test
    public void metaWrittenBeforeDepthReadsAsNoDepth() {
        ShaderStore.Meta old = ShaderStore.Meta.parse(
            "{\"name\":\"Old\",\"quality\":\"half\",\"rate\":30,\"texture\":\"p.png\"}", "x");
        assertEquals("p.png", old.texture);
        assertNull(old.depth);
    }

    @Test
    public void unsafeDepthNameIsDropped() {
        assertNull(ShaderStore.Meta.parse("{\"depth\":\"../d.png\"}", "x").depth);
        assertNull(new ShaderStore.Meta("A", ShaderSafety.Quality.HALF, 30, null, "a/b.png").depth);
    }

    @Test
    public void depthFileSitsInTheShaderFolder() {
        ShaderStore.Meta meta = new ShaderStore.Meta("A", ShaderSafety.Quality.HALF, 30, null, "d.png");
        assertEquals(new File(ShaderStore.shaderDir(mContext, "s1"), "d.png"),
            ShaderStore.depthFile(mContext, "s1", meta));
        assertNull(ShaderStore.depthFile(mContext, "s1", ShaderStore.Meta.defaults("A")));
    }

    @Test
    public void madeDepthNameIsRecognisedAndNeverATextureName() {
        assertTrue(ShaderStore.isMadeDepth(ShaderStore.MADE_DEPTH_FILE));
        assertFalse(ShaderStore.isMadeDepth("photo.png"));
        assertFalse(ShaderStore.isMadeDepth(null));
        assertNotEquals(ShaderStore.MADE_DEPTH_FILE, ShaderStore.textureName(ShaderStore.MADE_DEPTH_FILE));
    }

    @Test
    public void importedPhotoNeverTakesTheDepthName() throws IOException {
        String name = ShaderStore.importTexture(mContext, "s1", picked("same.png"), "same.png", null, "same.png");
        assertEquals("photo-same.png", name);
        assertTrue(new File(ShaderStore.shaderDir(mContext, "s1"), name).isFile());
        String made = ShaderStore.importTexture(mContext, "s1", picked("m.png"), ShaderStore.MADE_DEPTH_FILE,
            null, null);
        assertNotEquals(ShaderStore.MADE_DEPTH_FILE, made);
    }

    @Test
    public void importedDepthNeverTakesThePhotoNameOrTheMadeName() throws IOException {
        String name = ShaderStore.importDepth(mContext, "s2", picked("same2.png"), "same2.png", null, "same2.png");
        assertEquals("depth-same2.png", name);
        String made = ShaderStore.importDepth(mContext, "s2", picked("m2.png"), ShaderStore.MADE_DEPTH_FILE,
            null, null);
        assertNotEquals(ShaderStore.MADE_DEPTH_FILE, made);
        String plain = ShaderStore.importDepth(mContext, "s2", picked("d2.png"), "d2.png", name, "photo.png");
        assertEquals("d2.png", plain);
        assertFalse(new File(ShaderStore.shaderDir(mContext, "s2"), name).exists());
    }

    @Test
    public void deletingAShaderRemovesBothImages() throws IOException {
        ShaderStore.writeSource(mContext, "s3", "void mainImage(out vec4 c, in vec2 f) { c = vec4(0.0); }");
        String photo = ShaderStore.importTexture(mContext, "s3", picked("p3.png"), "p3.png", null, null);
        String depth = ShaderStore.importDepth(mContext, "s3", picked("d3.png"), "d3.png", null, photo);
        ShaderStore.writeMeta(mContext, "s3",
            new ShaderStore.Meta("S", ShaderSafety.Quality.HALF, 30, photo, depth));
        File dir = ShaderStore.shaderDir(mContext, "s3");
        assertTrue(new File(dir, photo).isFile());
        assertTrue(new File(dir, depth).isFile());
        ShaderStore.delete(mContext, "s3");
        assertFalse(new File(dir, photo).exists());
        assertFalse(new File(dir, depth).exists());
        assertFalse(dir.exists());
    }

    @Test
    public void aKeptSourceComesBackOnce_andNothingIsKeptWithoutASource() throws IOException {
        String id = ShaderStore.newId();
        assertFalse(ShaderStore.keepPreviousSource(mContext, id));
        assertFalse(ShaderStore.restorePreviousSource(mContext, id));
        ShaderStore.writeSource(mContext, id, "old");
        assertTrue(ShaderStore.keepPreviousSource(mContext, id));
        ShaderStore.writeSource(mContext, id, "new");
        assertTrue(ShaderStore.restorePreviousSource(mContext, id));
        assertEquals("old", ShaderStore.readText(ShaderStore.sourceFile(mContext, id)));
        assertFalse(ShaderStore.previousSourceFile(mContext, id).exists());

        assertTrue(ShaderStore.keepPreviousSource(mContext, id));
        ShaderStore.dropPreviousSource(mContext, id);
        assertFalse(ShaderStore.previousSourceFile(mContext, id).exists());
        assertEquals("one shader in the list, the kept copy is not another", 1,
            countId(ShaderStore.list(mContext), id));
        ShaderStore.delete(mContext, id);
    }

    @Test
    public void aPictureIsNeverStoredUnderTheKeptSourcesName() {
        assertNotEquals(ShaderStore.PREVIOUS_SOURCE_FILE, ShaderStore.textureName(ShaderStore.PREVIOUS_SOURCE_FILE));
    }

    @Test
    public void aFramedPhotoTakesItsRecordAndAPlainOneLosesIt() throws IOException {
        String id = "framed1";
        File pending = ShaderStore.pendingPhoto(mContext, id);
        assertTrue(pending.getParentFile().mkdirs() || pending.getParentFile().isDirectory());
        Files.write(pending.toPath(), new byte[] {7, 7});
        com.termux.app.chrome.WallCanvasRecord.write(pending,
            new com.termux.app.chrome.WallCanvasRecord(100, 200, new int[] {10, 20, 60, 120}, 0, 0, null));
        String name = ShaderStore.adoptPendingPhoto(mContext, id, "sky.png", null);
        File texture = new File(ShaderStore.shaderDir(mContext, id), name);
        assertTrue(texture.isFile());
        assertFalse("the pending photo is gone", pending.exists());
        assertTrue(com.termux.app.chrome.WallCanvasRecord.fileFor(texture).isFile());
        assertFalse(com.termux.app.chrome.WallCanvasRecord.fileFor(pending).exists());

        // The same name picked again without framing drops the old record.
        ShaderStore.importTexture(mContext, id, picked("sky.png"), "sky.png", null, null);
        assertFalse(com.termux.app.chrome.WallCanvasRecord.fileFor(texture).exists());
        ShaderStore.delete(mContext, id);
    }

    @Test
    public void removingAPhotoRemovesItsRecord() throws IOException {
        String id = "framed2";
        File pending = ShaderStore.pendingPhoto(mContext, id);
        assertTrue(pending.getParentFile().mkdirs() || pending.getParentFile().isDirectory());
        Files.write(pending.toPath(), new byte[] {7, 7});
        com.termux.app.chrome.WallCanvasRecord.write(pending,
            new com.termux.app.chrome.WallCanvasRecord(100, 200, new int[] {10, 20, 60, 120}, 0, 0, null));
        String name = ShaderStore.adoptPendingPhoto(mContext, id, "a.png", null);
        File texture = new File(ShaderStore.shaderDir(mContext, id), name);
        ShaderStore.removeTexture(mContext, id, name);
        assertFalse(texture.exists());
        assertFalse(com.termux.app.chrome.WallCanvasRecord.fileFor(texture).exists());
        ShaderStore.delete(mContext, id);
    }

    @Test
    public void aPhotoWithNoRecordHasNoFramedHome() {
        assertNull(ShaderStore.photoHome(null));
        assertNull(ShaderStore.photoHome(new File(mContext.getCacheDir(), "nothing.png")));
    }

    // ---- The pending marker and the proven key --------------------------------------------------

    private SharedPreferences prefs() {
        return mContext.getSharedPreferences("pending-test", Context.MODE_PRIVATE);
    }

    private void freshMarkers() {
        ShaderStore.clearPending(mContext);
        //noinspection ResultOfMethodCallIgnored
        ShaderStore.provenFile(mContext).delete();
    }

    private void writeShader(String id, String text, long mtime) throws IOException {
        File source = ShaderStore.sourceFile(mContext, id);
        assertTrue(source.getParentFile().mkdirs() || source.getParentFile().isDirectory());
        Files.write(source.toPath(), text.getBytes(StandardCharsets.UTF_8));
        assertTrue(source.setLastModified(mtime));
    }

    private void importVideo(String name, byte[] bytes, long mtime) throws IOException {
        File dir = VideoImport.dir(mContext);
        assertTrue(dir.mkdirs() || dir.isDirectory());
        File record = new File(dir, VideoVariants.META_FILE);
        Files.write(record.toPath(), ("{\"name\":\"" + name + "\"}").getBytes(StandardCharsets.UTF_8));
        assertTrue(record.setLastModified(mtime));
        Files.write(VideoImport.file(mContext, name).toPath(), bytes);
    }

    private String marker() throws IOException {
        return new String(Files.readAllBytes(ShaderStore.pendingFile(mContext).toPath()), StandardCharsets.UTF_8);
    }

    @Test
    public void proofKeyJoinsTheFormAndItsFacts() {
        assertEquals("shader:a|", ShaderStore.proofKey("shader:a"));
        assertEquals("shader:a|5,12,0,0", ShaderStore.proofKey("shader:a", 5L, 12L, 0L, 0L));
        assertNotEquals(ShaderStore.proofKey("shader:a", 5L, 12L), ShaderStore.proofKey("shader:a", 6L, 12L));
    }

    @Test
    public void applyWritesTheMarkerWithItsProofKey() throws IOException {
        freshMarkers();
        writeShader("p1", "void main(){}", 1_000_000L);
        WallpaperMotion motion = WallpaperMotion.shader("p1");
        ShaderStore.apply(mContext, prefs(), motion);
        assertEquals(ShaderStore.proofKey(mContext, motion), marker());
    }

    @Test
    public void reapplyProvenWallpaperWhilePowerHeld() throws IOException {
        freshMarkers();
        importVideo("loop.mp4", new byte[] {1, 2, 3}, 2_000_000L);
        WallpaperMotion motion = WallpaperMotion.video("loop.mp4");
        ShaderStore.apply(mContext, prefs(), motion);
        // Its layer drew 3 s once.
        ShaderStore.proved(mContext, ShaderStore.proofKey(mContext, motion));
        assertFalse(ShaderStore.hasPending(mContext));
        // Done applies it again; with a power hold its kept layer may never draw again.
        ShaderStore.apply(mContext, prefs(), motion);
        assertFalse("a proven, unchanged choice is not put on trial again", ShaderStore.hasPending(mContext));
    }

    @Test
    public void reapplyProvenChoiceDropsAnotherChoicesMarker() throws IOException {
        freshMarkers();
        writeShader("p2", "a", 1_000_000L);
        writeShader("p3", "b", 1_000_000L);
        WallpaperMotion proven = WallpaperMotion.shader("p2");
        ShaderStore.apply(mContext, prefs(), proven);
        ShaderStore.proved(mContext, ShaderStore.proofKey(mContext, proven));
        ShaderStore.apply(mContext, prefs(), WallpaperMotion.shader("p3"));
        assertTrue(ShaderStore.hasPending(mContext));
        ShaderStore.apply(mContext, prefs(), proven);
        assertFalse(ShaderStore.hasPending(mContext));
    }

    @Test
    public void expiredClearCannotDeleteNewerApply() throws IOException {
        freshMarkers();
        writeShader("pa", "a", 1_000_000L);
        writeShader("pb", "b", 1_000_000L);
        String keyA = ShaderStore.proofKey(mContext, WallpaperMotion.shader("pa"));
        ShaderStore.apply(mContext, prefs(), WallpaperMotion.shader("pa"));
        ShaderStore.apply(mContext, prefs(), WallpaperMotion.shader("pb"));
        String keyB = marker();
        // A's layer finishes its 3 s after B was applied.
        ShaderStore.proved(mContext, keyA);
        assertTrue(ShaderStore.hasPending(mContext));
        assertEquals(keyB, marker());
        assertFalse("B is still on trial", ShaderStore.pendingIsStale(mContext));
        ShaderStore.proved(mContext, keyB);
        assertFalse(ShaderStore.hasPending(mContext));
    }

    @Test
    public void editedShaderIsOnTrialAgain() throws IOException {
        freshMarkers();
        writeShader("pe", "void main(){}", 1_000_000L);
        WallpaperMotion motion = WallpaperMotion.shader("pe");
        ShaderStore.apply(mContext, prefs(), motion);
        ShaderStore.proved(mContext, ShaderStore.proofKey(mContext, motion));
        writeShader("pe", "void main(){ }", 2_000_000L);
        ShaderStore.apply(mContext, prefs(), motion);
        assertTrue("an edited source is unproven", ShaderStore.hasPending(mContext));
    }

    @Test
    public void newVideoIsOnTrialAgain() throws IOException {
        freshMarkers();
        importVideo("loop.mp4", new byte[] {1, 2, 3}, 2_000_000L);
        ShaderStore.apply(mContext, prefs(), WallpaperMotion.video("loop.mp4"));
        ShaderStore.proved(mContext, ShaderStore.proofKey(mContext, WallpaperMotion.video("loop.mp4")));
        // Another file imported over it, under the same name and then under another.
        importVideo("loop.mp4", new byte[] {4, 5, 6, 7}, 3_000_000L);
        ShaderStore.apply(mContext, prefs(), WallpaperMotion.video("loop.mp4"));
        assertTrue("a replaced import is unproven", ShaderStore.hasPending(mContext));
        ShaderStore.clearPending(mContext);
        importVideo("other.mp4", new byte[] {4, 5, 6, 7}, 3_000_000L);
        ShaderStore.apply(mContext, prefs(), WallpaperMotion.video("other.mp4"));
        assertTrue("a different video is unproven", ShaderStore.hasPending(mContext));
    }

    @Test
    public void legacyEmptyMarkerIsClearedByAProof() throws IOException {
        freshMarkers();
        File marker = ShaderStore.pendingFile(mContext);
        assertTrue(marker.getParentFile().mkdirs() || marker.getParentFile().isDirectory());
        Files.write(marker.toPath(), new byte[0]);
        ShaderStore.proved(mContext, "shader:x|1,2,0,0");
        assertFalse(ShaderStore.hasPending(mContext));
        Files.write(marker.toPath(), new byte[] {'1'});
        assertFalse("an old build's marker is not stale", ShaderStore.pendingIsStale(mContext));
    }

    @Test
    public void markerNamingTheProvenKeyIsStale() throws IOException {
        freshMarkers();
        writeShader("ps", "a", 1_000_000L);
        WallpaperMotion motion = WallpaperMotion.shader("ps");
        String key = ShaderStore.proofKey(mContext, motion);
        ShaderStore.proved(mContext, key);
        ShaderStore.writePending(mContext, key);
        assertTrue(ShaderStore.pendingIsStale(mContext));
    }

    @Test
    public void photoClearsTheMarkerAndKeepsTheProvenKey() throws IOException {
        freshMarkers();
        writeShader("pp", "a", 1_000_000L);
        WallpaperMotion motion = WallpaperMotion.shader("pp");
        ShaderStore.apply(mContext, prefs(), motion);
        ShaderStore.proved(mContext, ShaderStore.proofKey(mContext, motion));
        ShaderStore.apply(mContext, prefs(), WallpaperMotion.shader("pq"));
        ShaderStore.apply(mContext, prefs(), WallpaperMotion.photo());
        assertFalse(ShaderStore.hasPending(mContext));
        ShaderStore.apply(mContext, prefs(), motion);
        assertFalse(ShaderStore.hasPending(mContext));
    }

    @Test
    public void provenAThenBThenReapplyingAWritesNoMarker() throws IOException {
        freshMarkers();
        writeShader("qa", "a", 1_000_000L);
        writeShader("qb", "b", 1_000_000L);
        WallpaperMotion a = WallpaperMotion.shader("qa");
        WallpaperMotion b = WallpaperMotion.shader("qb");
        ShaderStore.apply(mContext, prefs(), a);
        ShaderStore.proved(mContext, ShaderStore.proofKey(mContext, a));
        ShaderStore.apply(mContext, prefs(), b);
        ShaderStore.proved(mContext, ShaderStore.proofKey(mContext, b));
        ShaderStore.apply(mContext, prefs(), a);
        assertFalse("A is still proven after B", ShaderStore.hasPending(mContext));
    }

    @Test
    public void provenSetIsBoundedAtEightAndDropsTheOldest() {
        java.util.List<String> keys = new java.util.ArrayList<>();
        for (int i = 0; i < 10; i++) keys = ShaderStore.provenWith(keys, "k" + i, 8);
        assertEquals(java.util.Arrays.asList("k9", "k8", "k7", "k6", "k5", "k4", "k3", "k2"), keys);
        assertEquals(java.util.Arrays.asList("k5", "k9", "k8", "k7", "k6", "k4", "k3", "k2"),
            ShaderStore.provenWith(keys, "k5", 8));
    }

    @Test
    public void provenFileFromBeforeReadsAsOneKey() throws IOException {
        freshMarkers();
        writeShader("qo", "a", 1_000_000L);
        WallpaperMotion motion = WallpaperMotion.shader("qo");
        File proven = ShaderStore.provenFile(mContext);
        assertTrue(proven.getParentFile().mkdirs() || proven.getParentFile().isDirectory());
        Files.write(proven.toPath(), ShaderStore.proofKey(mContext, motion).getBytes(StandardCharsets.UTF_8));
        ShaderStore.apply(mContext, prefs(), motion);
        assertFalse(ShaderStore.hasPending(mContext));
        ShaderStore.proved(mContext, "shader:z|1");
        assertEquals(2, new String(Files.readAllBytes(proven.toPath()), StandardCharsets.UTF_8).split("\n").length);
    }

    @Test
    public void shaderWhosePhotoNameChangesIsOnTrialAgain() throws IOException {
        freshMarkers();
        writeShader("qn", "a", 1_000_000L);
        File dir = ShaderStore.sourceFile(mContext, "qn").getParentFile();
        File one = new File(dir, "one.png");
        File two = new File(dir, "two.png");
        Files.write(one.toPath(), new byte[] {1});
        Files.write(two.toPath(), new byte[] {1});
        assertTrue(one.setLastModified(5_000_000L));
        assertTrue(two.setLastModified(5_000_000L));
        ShaderStore.writeMeta(mContext, "qn", new ShaderStore.Meta("S", ShaderSafety.Quality.HALF, 30, "one.png", null));
        WallpaperMotion motion = WallpaperMotion.shader("qn");
        ShaderStore.apply(mContext, prefs(), motion);
        ShaderStore.proved(mContext, ShaderStore.proofKey(mContext, motion));
        ShaderStore.writeMeta(mContext, "qn", new ShaderStore.Meta("S", ShaderSafety.Quality.HALF, 30, "two.png", null));
        ShaderStore.apply(mContext, prefs(), motion);
        assertTrue("another photo with the same time is unproven", ShaderStore.hasPending(mContext));
    }

    @Test
    public void keyTextCannotCarryANewlineOrTheSeparator() {
        assertEquals("", ShaderStore.keyText(null));
        assertEquals("a%0ab%7cc%2cd", ShaderStore.keyText("a\nb|c,d"));
        // Distinct names stay distinct, so a second photo never inherits the first one's proof.
        org.junit.Assert.assertNotEquals(ShaderStore.keyText("wall,day.png"),
            ShaderStore.keyText("wall_day.png"));
        org.junit.Assert.assertNotEquals(ShaderStore.keyText("a%2cb"), ShaderStore.keyText("a,b"));
    }

    private static int countId(java.util.List<ShaderStore.Entry> entries, String id) {
        int n = 0;
        for (ShaderStore.Entry e : entries) if (e.id.equals(id)) n++;
        return n;
    }

    @Test
    public void aShaderRateKeepsStillAndTheThreeFrameRates() {
        for (int hz : new int[] {0, 15, 30, 60}) {
            assertEquals(hz, new ShaderStore.Meta("A", ShaderSafety.Quality.HALF, hz, null, null).rateHz);
        }
        assertEquals(30, new ShaderStore.Meta("A", ShaderSafety.Quality.HALF, 45, null, null).rateHz);
    }

    @Test
    public void aChoiceThatNeverPlayedIsNotOnTrial() {
        // Live blur off: the choice is applied (marker written) but no layer starts. The next start
        // must not read that as a crash and put the photo back.
        ShaderStore.writePending(mContext, "k1");
        assertTrue(ShaderStore.hasPending(mContext));
        assertFalse(ShaderStore.pendingArmed(mContext));
        ShaderStore.armPending(mContext);
        assertTrue(ShaderStore.pendingArmed(mContext));
        ShaderStore.clearPending(mContext);
        assertFalse(ShaderStore.hasPending(mContext));
        assertFalse(ShaderStore.pendingArmed(mContext));
    }

    @Test
    public void aNewChoiceIsNotArmedByTheLastOnesTrial() {
        ShaderStore.writePending(mContext, "k1");
        ShaderStore.armPending(mContext);
        ShaderStore.writePending(mContext, "k2");
        assertFalse(ShaderStore.pendingArmed(mContext));
        ShaderStore.clearPending(mContext);
    }

    @Test
    public void armingWithoutAMarkerArmsNothing() {
        ShaderStore.clearPending(mContext);
        ShaderStore.armPending(mContext);
        assertFalse(ShaderStore.pendingArmed(mContext));
    }
}
