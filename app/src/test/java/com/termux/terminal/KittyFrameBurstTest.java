package com.termux.terminal;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Bitmap;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Base64;
import java.util.Queue;
import java.util.concurrent.Executor;

/**
 * A GIF whose frames hold only what changed, sent faster than it is decoded: kitten names each frame
 * the one before as its base, and all of them arrive before the first is stored.
 */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class KittyFrameBurstTest {

    private static final int RED = 0xffff0000, GREEN = 0xff00ff00, BLUE = 0xff0000ff, WHITE = 0xffffffff;

    private final Queue<Runnable> mWorker = new ArrayDeque<>();
    private final StringBuilder mReplies = new StringBuilder();
    private long mTaken;
    private TerminalEmulator mTerminal;
    private KittyGraphicsProtocol mKitty;
    private KittyImageStore mStore;

    @Before public void setUp() {
        mTerminal = new TerminalEmulator(new TerminalOutput() {
            @Override public void write(byte[] data, int offset, int count) {
                mReplies.append(new String(data, offset, count, StandardCharsets.US_ASCII));
            }
            @Override public void titleChanged(String oldTitle, String newTitle) { }
            @Override public void onCopyTextToClipboard(String text) { }
            @Override public void onPasteTextFromClipboard() { }
            @Override public void onBell() { }
            @Override public void onColorsChanged() { }
        }, false, 20, 10, 10, 20, 50, null);
        mKitty = ReflectionHelpers.getField(mTerminal, "mKittyGraphics");
        mKitty.decoder = mWorker::add;
        mStore = mKitty.store();
    }

    @After public void tearDown() {
        mKitty.shutdown();
        KittyImageStore.sharedFrameBudget().spend(-mTaken);
    }

    /** Leave room for {@code bytes} of frames in the process's quota. */
    private void fillQuotaBut(long bytes) {
        mTaken = KittyImageStore.frameQuota() - KittyImageStore.sharedFrameBudget().used() - bytes;
        KittyImageStore.sharedFrameBudget().spend(mTaken);
    }

    private void send(String controls, int... argb) {
        send(controls, rgba(argb));
    }

    private void sendFile(String controls, File file, int... argb) throws Exception {
        Files.write(file.toPath(), rgba(argb));
        send(controls, file.getPath().getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] rgba(int... argb) {
        byte[] rgba = new byte[argb.length * 4];
        for (int i = 0; i < argb.length; i++) {
            rgba[i * 4] = (byte) (argb[i] >> 16);
            rgba[i * 4 + 1] = (byte) (argb[i] >> 8);
            rgba[i * 4 + 2] = (byte) argb[i];
            rgba[i * 4 + 3] = (byte) (argb[i] >>> 24);
        }
        return rgba;
    }

    private void send(String controls, byte[] payload) {
        byte[] command = ("\033_Gi=5," + controls + ";" + Base64.getEncoder().encodeToString(payload) + "\033\\")
            .getBytes(StandardCharsets.US_ASCII);
        mTerminal.append(command, command.length);
    }

    private void runWorker() {
        for (Runnable work; (work = mWorker.poll()) != null; ) work.run();
    }

    private int[] frame(int position) {
        Bitmap bitmap = KittyImageStore.frameBitmap(mStore.get(5), position);
        int[] pixels = new int[bitmap.getWidth() * bitmap.getHeight()];
        bitmap.getPixels(pixels, 0, bitmap.getWidth(), 0, 0, bitmap.getWidth(), bitmap.getHeight());
        return pixels;
    }

    @Test public void everyFrameBuildsOnTheOneBeforeIt() {
        send("a=T,f=32,s=4,v=1,q=2", RED, RED, RED, RED);
        send("a=f,f=32,s=1,v=1,x=1,c=1,q=2", GREEN);
        send("a=f,f=32,s=1,v=1,x=2,c=2,q=2", BLUE);
        send("a=f,f=32,s=1,v=1,x=3,c=3,q=2", WHITE);
        runWorker();
        assertEquals(4, KittyImageStore.frameCount(mStore.get(5)));
        assertArrayEquals(new int[] {RED, GREEN, RED, RED}, frame(2));
        assertArrayEquals(new int[] {RED, GREEN, BLUE, RED}, frame(3));
        assertArrayEquals(new int[] {RED, GREEN, BLUE, WHITE}, frame(4));
    }

    /** One that cannot be decoded is refused, and those around it come out right. */
    @Test public void aFrameThatFailsLeavesTheOthersRight() {
        send("a=T,f=32,s=4,v=1,q=2", RED, RED, RED, RED);
        send("a=f,f=32,s=1,v=1,x=1,c=1", GREEN);
        send("a=f,f=32,o=z,s=1,v=1,x=1", WHITE); // no zlib stream: found out while decoding
        send("a=f,f=32,s=1,v=1,x=2,c=2", BLUE);
        runWorker();
        assertEquals(mReplies.toString(), 3, mReplies.toString().split("\033_Gi=5;OK\033\\\\", -1).length);
        assertTrue(mReplies.toString(), mReplies.toString().contains("\033_Gi=5;EINVAL:"));
        assertArrayEquals(new int[] {RED, GREEN, BLUE, RED}, frame(3));
    }

    /** An edit is part of the frame for everything sent after it. */
    @Test public void aFrameBuildsOnAnEditSentJustBefore() {
        send("a=T,f=32,s=3,v=1,q=2", RED, RED, RED);
        send("a=f,f=32,s=1,v=1,x=0,c=1,q=2", GREEN);
        send("a=f,f=32,s=1,v=1,x=1,r=2,q=2", BLUE);
        send("a=f,f=32,s=1,v=1,x=2,c=2,q=2", WHITE);
        runWorker();
        assertArrayEquals(new int[] {GREEN, BLUE, RED}, frame(2));
        assertArrayEquals(new int[] {GREEN, BLUE, WHITE}, frame(3));
        assertEquals("the edit added no frame", 3, KittyImageStore.frameCount(mStore.get(5)));
    }

    /** Pixels copied from one frame to another wait for the frames sent before the copy. */
    @Test public void aCopyBetweenFramesWaitsForThem() {
        send("a=T,f=32,s=2,v=1,q=2", RED, RED);
        send("a=f,f=32,s=2,v=1,q=2", GREEN, GREEN);
        send("a=f,f=32,s=1,v=1,r=2,q=2", BLUE);
        send("a=c,r=2,c=1,q=2");
        runWorker();
        assertArrayEquals(new int[] {BLUE, GREEN}, frame(1));
    }

    /** A picture deleted while its frames wait takes them with it, and the next one starts afresh. */
    @Test public void framesOfADeletedPictureAreDropped() {
        send("a=T,f=32,s=2,v=1,q=2", RED, RED);
        send("a=f,f=32,s=1,v=1,c=1,q=2", GREEN);
        send("a=f,f=32,s=1,v=1,c=2,q=2", BLUE);
        mWorker.poll().run();
        mWorker.poll().run();
        send("a=d,d=I,q=2");
        runWorker();
        send("a=T,f=32,s=2,v=1,q=2", WHITE, WHITE);
        send("a=f,f=32,s=1,v=1,c=1,q=2", GREEN);
        runWorker();
        assertArrayEquals(new int[] {GREEN, WHITE}, frame(2));
    }

    /** With the memory for frames full, older ones go and every later one is still a whole picture. */
    @Test public void framesPastTheQuotaStayWhole() {
        int[] background = new int[12];
        Arrays.fill(background, RED);
        fillQuotaBut(4 * background.length * 4);
        send("a=T,f=32,s=12,v=1,q=2", background);
        for (int i = 1; i < 12; i++) send("a=f,f=32,s=1,v=1,x=" + i + ",c=" + i + ",q=2", GREEN);
        runWorker();
        KittyImageStore.Entry entry = mStore.get(5);
        assertEquals("some were folded", 5, KittyImageStore.frameCount(entry));
        int[] last = new int[12];
        Arrays.fill(last, GREEN);
        last[0] = RED;
        assertArrayEquals(last, frame(5));

        // The client still names them by its own count: an edit of frame 12, and frame 12 shown.
        send("a=f,f=32,s=1,v=1,x=0,r=12,q=2", BLUE);
        send("a=a,c=12");
        runWorker();
        last[0] = BLUE;
        assertArrayEquals(last, frame(5));
        assertEquals(4, entry.currentFrame);
    }

    /** One frame refused costs its own change, not the picture of every frame after it. */
    @Test public void aRefusedFrameKeepsItsNumber() {
        send("a=T,f=32,s=4,v=1,q=2", RED, RED, RED, RED);
        send("a=f,f=32,s=1,v=1,x=1,c=1,q=2", GREEN);
        ReflectionHelpers.setField(mKitty, "decodeBytesInFlight", (long) KittyGraphicsProtocol.MAX_TRANSMITTED_BYTES);
        send("a=f,f=32,s=1,v=1,x=2,c=2,q=1", GREEN);
        ReflectionHelpers.setField(mKitty, "decodeBytesInFlight", 0L);
        send("a=f,f=32,s=1,v=1,x=3,c=3,q=2", BLUE);
        runWorker();
        assertEquals("\033_Gi=5;ENOSPC:too much image data pending\033\\", mReplies.toString());
        assertArrayEquals(new int[] {RED, GREEN, RED, BLUE}, frame(3));
    }

    /** Nor does one that found no room, as while another film holds all of it. */
    @Test public void aFrameWithoutRoomKeepsItsNumber() {
        fillQuotaBut(0);
        send("a=T,f=32,s=3,v=1,q=2", RED, RED, RED);
        send("a=f,f=32,s=1,v=1,x=1,c=1,q=1", GREEN);
        runWorker();
        assertEquals("\033_Gi=5;ENOSPC:frame store is full\033\\", mReplies.toString());
        KittyImageStore.sharedFrameBudget().spend(-mTaken);
        mTaken = 0;
        send("a=f,f=32,s=1,v=1,x=2,c=2,q=2", BLUE);
        runWorker();
        assertArrayEquals(new int[] {RED, RED, BLUE}, frame(2));
    }

    /** A picture too large for one piece, and a frame, split the way kitten sends them over ssh. */
    @Test public void piecesWithoutALastMarkMakeOnePicture() {
        sendPieces("i=5,a=T,f=32,s=6,v=1,q=2", "a=T,q=2", RED, RED, RED, RED, RED, RED);
        sendPieces("i=5,a=f,f=32,s=3,v=1,x=1,c=1,q=2", "a=f,q=2", GREEN, BLUE, WHITE);
        runWorker();
        assertArrayEquals(new int[] {RED, RED, RED, RED, RED, RED}, frame(1));
        assertArrayEquals(new int[] {RED, GREEN, BLUE, WHITE, RED, RED}, frame(2));
    }

    /** Eight characters to a piece, which is whole base64, and {@code m=1} on all but the last. */
    private void sendPieces(String first, String next, int... argb) {
        String data = Base64.getEncoder().encodeToString(rgba(argb));
        for (int at = 0; at < data.length(); at += 8) {
            boolean last = at + 8 >= data.length();
            byte[] piece = ("\033_G" + (at == 0 ? first : next) + (last ? "" : ",m=1") + ";"
                + data.substring(at, Math.min(data.length(), at + 8)) + "\033\\").getBytes(StandardCharsets.US_ASCII);
            mTerminal.append(piece, piece.length);
        }
    }

    /** Playback set to start after the last frame starts there, not while the first still decode. */
    @Test public void controlsWaitForTheFramesBeforeThem() {
        send("a=T,f=32,s=2,v=1,q=2", RED, RED);
        send("a=f,f=32,s=1,v=1,c=1,q=2", GREEN);
        send("a=f,f=32,s=1,v=1,c=2,q=2", BLUE);
        send("a=a,c=3");
        assertEquals(0, mStore.get(5).currentFrame);
        runWorker();
        assertEquals(2, mStore.get(5).currentFrame);
    }

    /** A deleted frame moves the ones after it down by one, those the client counts included. */
    @Test public void framesAreCountedDownPastADeletedOne() {
        send("a=T,f=32,s=2,v=1,q=2", RED, RED);
        send("a=f,f=32,s=1,v=1,c=1,q=2", GREEN);
        send("a=f,f=32,s=1,v=1,c=1,q=2", BLUE);
        send("a=d,d=f,r=2,q=2");
        send("a=f,f=32,s=1,v=1,x=1,c=2,q=2", WHITE);
        runWorker();
        assertArrayEquals(new int[] {BLUE, WHITE}, frame(3));
    }

    /** Frame files leave their paths at once, are read in turn, and go when the terminal closes. */
    @Test public void frameFilesAreTakenAtOnceAndReadInTurn() throws Exception {
        File dir = Files.createTempDirectory("tty-graphics-protocol").toFile();
        Executor own = KittyTempFiles.deleter;
        KittyTempFiles.deleter = Runnable::run;
        try {
            send("a=T,f=32,s=3,v=1,q=2", RED, RED, RED);
            File file = new File(dir, "frame");
            for (int i = 0; i < 2; i++) {
                sendFile("a=f,t=t,f=32,s=1,v=1,x=" + i + ",c=" + (i + 1) + ",q=2", file, i == 0 ? GREEN : BLUE);
                assertFalse("the path is free for the next one", file.exists());
            }
            assertEquals(2, dir.list().length);
            runWorker();
            assertArrayEquals(new int[] {GREEN, BLUE, RED}, frame(3));
            assertEquals(0, dir.list().length);

            sendFile("a=f,t=t,f=32,s=1,v=1,c=1,q=2", file, WHITE);
            sendFile("a=f,t=t,f=32,s=1,v=1,c=1,q=2", file, WHITE);
            assertEquals(2, dir.list().length);
            mKitty.shutdown();
            runWorker();
            assertEquals(0, dir.list().length);
        } finally {
            KittyTempFiles.deleter = own;
            for (File left : dir.listFiles()) left.delete();
            dir.delete();
        }
    }
}
