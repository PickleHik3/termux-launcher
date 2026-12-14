package com.termux.app.chrome.scene;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.chrome.WallCanvasRecord;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * A video's framing on disk (ADR 0047): the framing step's picture and record are adopted by the
 * import, a video with none keeps today's centre cover, and the home view reaches the layer as
 * fractions of the frame.
 */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class VideoFramingStoreTest {

    private final Context mContext = ApplicationProvider.getApplicationContext();

    /** A 300 x 400 picture cut from a 1920 x 1080 frame at {100, 0, 910, 1080}; home is its left 200 px. */
    private void writePending() throws IOException {
        File pending = VideoFramingStore.pending(mContext);
        Bitmap bitmap = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888);
        try (FileOutputStream out = new FileOutputStream(pending)) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out));
        }
        assertTrue(WallCanvasRecord.write(pending, new WallCanvasRecord(300, 400,
            new int[] {0, 0, 200, 400}, 1920, 1080, new int[] {100, 0, 910, 1080})));
    }

    @Test
    public void aVideoSetBeforeFramingExistedHasNoFraming() {
        assertNull(VideoFramingStore.read(mContext));
        assertNull(VideoFramingStore.stillBitmap(mContext));
    }

    @Test
    public void importAdoptsThePendingFramingAndTheLayerReadsItsHomeView() throws IOException {
        writePending();
        VideoFramingStore.adoptPending(mContext);
        assertFalse(VideoFramingStore.pending(mContext).exists());
        VideoFramingStore.Active active = VideoFramingStore.read(mContext);
        assertNotNull(active);
        assertArrayEquals(new float[] {100f / 1920f, 0f, 1f / 3f, 1f}, active.home, 1e-4f);
        assertNotNull(VideoFramingStore.stillBitmap(mContext));
    }

    @Test
    public void aNewVideoWithNoFramingDropsTheOldOne() throws IOException {
        writePending();
        VideoFramingStore.adoptPending(mContext);
        assertNotNull(VideoFramingStore.read(mContext));
        VideoFramingStore.adoptPending(mContext);
        assertNull(VideoFramingStore.read(mContext));
        assertFalse(WallCanvasRecord.fileFor(VideoFramingStore.active(mContext)).exists());
    }

    @Test
    public void aPictureWithoutItsRecordIsNotAFraming() throws IOException {
        writePending();
        assertTrue(WallCanvasRecord.fileFor(VideoFramingStore.pending(mContext)).delete());
        VideoFramingStore.adoptPending(mContext);
        assertNull(VideoFramingStore.read(mContext));
    }

    @Test
    public void theStillTakesTheFramingsRecordOrLosesAStaleOne() throws IOException {
        writePending();
        VideoFramingStore.adoptPending(mContext);
        File still = new File(VideoImport.dir(mContext), "still.png");
        assertTrue(still.getParentFile().isDirectory() || still.getParentFile().mkdirs());
        assertTrue(still.createNewFile());
        VideoFramingStore.carryRecord(mContext, true, still);
        assertEquals(VideoFramingStore.read(mContext).record.format(),
            new String(java.nio.file.Files.readAllBytes(WallCanvasRecord.fileFor(still).toPath())));
        VideoFramingStore.carryRecord(mContext, false, still);
        assertFalse(WallCanvasRecord.fileFor(still).exists());
    }

    @Test
    public void aFramedVideoIsItsOwnLayerThatKnowsItsHomeViewAndAnUnframedOneIsAsBefore()
            throws IOException {
        File video = VideoImport.file(mContext, "loop.mp4");
        assertTrue(video.getParentFile().isDirectory() || video.getParentFile().mkdirs());
        assertTrue(video.createNewFile());
        SceneSource plain = SceneSource.resolve(mContext, WallpaperMotion.video("loop.mp4"), 30, null);
        assertNotNull(plain);
        assertEquals("video:loop.mp4@loop.mp4", plain.key());
        assertNull(plain.spec().videoHome);
        assertFalse(plain.framed());

        writePending();
        VideoFramingStore.adoptPending(mContext);
        SceneSource framed = SceneSource.resolve(mContext, WallpaperMotion.video("loop.mp4"), 30, null);
        assertNotNull(framed);
        assertTrue(framed.key().startsWith("video:loop.mp4@loop.mp4#"));
        assertArrayEquals(new float[] {100f / 1920f, 0f, 1f / 3f, 1f}, framed.spec().videoHome, 1e-4f);
        assertTrue(framed.framed());
    }

    @Test
    public void discardingForgetsThePendingFrameAndPicture() throws IOException {
        writePending();
        assertTrue(VideoFramingStore.frameFile(mContext).createNewFile());
        VideoFramingStore.discardPending(mContext);
        assertFalse(VideoFramingStore.pending(mContext).exists());
        assertFalse(VideoFramingStore.frameFile(mContext).exists());
    }
}
