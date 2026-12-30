package com.termux.terminal;

import android.graphics.Bitmap;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Kitty graphics on the Ghostty core, against the real libghostty-vt built for this machine. Runs
 * only in builds made with {@code -Pghostty=true}; elsewhere every test returns at once.
 */
public class GhosttyKittyGraphicsTest extends TerminalTestCase {

    /** An output that keeps the delayed redraws GhosttyImages posts. */
    static final class RecordingOutput extends MockTerminalOutput {
        final List<Long> delays = new ArrayList<>();
        Runnable pending;
        int cancels;
        int screenChanges;

        @Override
        public void postTerminalUpdateDelayed(Runnable update, long delayMillis) {
            delays.add(delayMillis);
            pending = update;
        }

        @Override
        public void cancelTerminalUpdateDelayed(Runnable update) {
            cancels++;
            if (pending == update) pending = null;
        }

        @Override
        public void onScreenChanged() {
            screenChanges++;
        }
    }

    /** Bitmaps that are stand-ins, with the pixels each was given kept beside it. */
    static final class FakeBitmaps implements GhosttyImageCache.Bitmaps<Bitmap> {
        final Map<Bitmap, int[]> pixels = new HashMap<>();
        int created;

        @Override
        public Bitmap create(int width, int height) {
            try {
                Bitmap bitmap = KittyPlacementLayerTest.standInBitmap();
                pixels.put(bitmap, new int[width * height]);
                created++;
                return bitmap;
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        }

        @Override
        public void setRows(Bitmap bitmap, int[] argb, int width, int y, int rows) {
            System.arraycopy(argb, 0, pixels.get(bitmap), y * width, rows * width);
        }
    }

    private RecordingOutput mRecording;
    private long mNow = 1000;
    private FakeBitmaps mBitmaps;
    private KittyImageStore.FrameBudget mBudget;
    private GhosttyImages mImages;

    private static boolean libraryBuilt() {
        return System.getProperty(GhosttyNative.TEST_LIBRARY_DIR_PROPERTY) != null;
    }

    /** A Ghostty terminal whose images are read through a GhosttyImages with fakes around it. */
    private boolean ghostty(int columns, int rows) {
        if (!libraryBuilt()) return false;
        mRecording = new RecordingOutput();
        mOutput = mRecording;
        mTerminal = new TerminalEmulator(mOutput, false, columns, rows, INITIAL_CELL_WIDTH_PIXELS,
            INITIAL_CELL_HEIGHT_PIXELS, rows * 2, null);
        assertTrue("library failed to load: " + GhosttyNative.loadError(), mTerminal.useGhosttyCore());
        mBitmaps = new FakeBitmaps();
        mBudget = new KittyImageStore.FrameBudget();
        GhosttyCore core = mTerminal.ghosttyCore();
        mImages = new GhosttyImages(core, mOutput, () -> mNow,
            new GhosttyImageCache<>(core, mBitmaps, mBudget, KittyImageStore.MAX_FRAME_BYTES));
        return true;
    }

    private static String rgba(int... argb) {
        byte[] bytes = new byte[argb.length * 4];
        for (int i = 0; i < argb.length; i++) {
            bytes[i * 4] = (byte) (argb[i] >> 16);
            bytes[i * 4 + 1] = (byte) (argb[i] >> 8);
            bytes[i * 4 + 2] = (byte) argb[i];
            bytes[i * 4 + 3] = (byte) (argb[i] >>> 24);
        }
        return Base64.getEncoder().encodeToString(bytes);
    }

    private static String apc(String control, String payload) {
        return "\033_G" + control + (payload == null ? "" : ";" + payload) + "\033\\";
    }

    private List<KittyPlacement> collect() {
        List<KittyPlacement> out = new ArrayList<>();
        mImages.collect(0, mTerminal.mRows, INITIAL_CELL_WIDTH_PIXELS, INITIAL_CELL_HEIGHT_PIXELS, out);
        return out;
    }

    // ---- a=q answers are the Java core's, byte for byte ----

    private String javaReply(String input) {
        withTerminalSized(20, 5);
        mOutput.getOutputAndClear();
        enterString(input);
        return mOutput.getOutputAndClear();
    }

    private String ghosttyReply(String input) {
        assertTrue(ghostty(20, 5));
        mOutput.getOutputAndClear();
        enterString(input);
        return mOutput.getOutputAndClear();
    }

    private String ghosttyReplySplit(String input, int at) {
        assertTrue(ghostty(20, 5));
        mOutput.getOutputAndClear();
        enterString(input.substring(0, at));
        enterString(input.substring(at));
        return mOutput.getOutputAndClear();
    }

    /** A 2 x 1 RGBA PNG: opaque red, then half-transparent green. */
    private static byte[] tinyPng() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(new byte[] {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10});
        chunk(out, "IHDR", new byte[] {0, 0, 0, 2, 0, 0, 0, 1, 8, 6, 0, 0, 0});
        byte[] raw = {0, (byte) 0xff, 0, 0, (byte) 0xff, 0, (byte) 0xff, 0, (byte) 0x80};
        java.util.zip.Deflater deflater = new java.util.zip.Deflater();
        deflater.setInput(raw);
        deflater.finish();
        byte[] buffer = new byte[256];
        int n = deflater.deflate(buffer);
        deflater.end();
        chunk(out, "IDAT", java.util.Arrays.copyOf(buffer, n));
        chunk(out, "IEND", new byte[0]);
        return out.toByteArray();
    }

    private static void chunk(ByteArrayOutputStream out, String type, byte[] data) throws Exception {
        java.io.DataOutputStream stream = new java.io.DataOutputStream(out);
        stream.writeInt(data.length);
        byte[] typeBytes = type.getBytes(StandardCharsets.US_ASCII);
        stream.write(typeBytes);
        stream.write(data);
        java.util.zip.CRC32 crc = new java.util.zip.CRC32();
        crc.update(typeBytes);
        crc.update(data);
        stream.writeInt((int) crc.getValue());
    }

    public void testQueryAnswersMatchTheJavaCore() throws Exception {
        if (!libraryBuilt()) return;
        String png = Base64.getEncoder().encodeToString(tinyPng());
        File file = File.createTempFile("ghostty-kitty-query", ".rgb");
        file.deleteOnExit();
        java.nio.file.Files.write(file.toPath(), new byte[] {1, 2, 3});
        String path = Base64.getEncoder().encodeToString(file.getPath().getBytes(StandardCharsets.UTF_8));
        String missing = Base64.getEncoder().encodeToString("/nonexistent/ghostty-kitty".getBytes(StandardCharsets.UTF_8));
        String[] queries = {
            apc("i=31,s=1,v=1,a=q,t=d,f=24", "AAAA"),            // the canonical support probe
            apc("i=1,s=2,v=1,a=q,t=d,f=24", "AAAA"),             // wrong length
            apc("i=2,a=q,t=d,f=7", "AAAA"),                      // unknown format
            apc("i=3,a=q,t=s,f=100", "AAAA"),                    // shared memory: refused
            apc("i=4,s=1,v=1,a=q,t=s,f=24", "AAAA"),
            apc("i=5,a=q,f=100", png),                           // a real PNG
            apc("i=6,a=q,f=100", "AAAAAAAA"),                    // not a PNG
            apc("i=7,s=1,v=1,a=q,f=24", "!!!!"),                 // not base64
            apc("i=8,s=1,v=1,a=q,t=f,f=24", path),               // a file of the right size
            apc("i=9,s=1,v=1,a=q,t=f,f=24", missing),            // a missing file
            apc("i=10,s=1,v=1,a=q,f=24,o=x", "AAAA"),            // unknown compression
            apc("i=11,s=1,v=1,a=q,f=24,q=1", "AAAA"),            // quiet: no OK
            apc("i=12,s=2,v=1,a=q,f=24,q=2", "AAAA"),            // quieter: no error either
            apc("i=13,I=4,p=2,s=1,v=1,a=q,f=24", "AAAA"),        // number and placement echoed
            apc("a=q,i=14,s=1,v=1,f=32", "AAAAAA=="),            // a first
        };
        for (String query : queries) {
            String expected = javaReply(query);
            assertEquals(query, expected, ghosttyReply(query));
            assertEquals("split " + query, expected, ghosttyReplySplit(query, 6));
            assertEquals("split in the payload " + query, expected, ghosttyReplySplit(query, query.length() - 4));
        }
    }

    public void testQueryRepliesStayInOrderWithGhosttysOwn() {
        if (!libraryBuilt()) return;
        String input = "\033[c" + apc("i=31,s=1,v=1,a=q,t=d,f=24", "AAAA") + "\033[5n";
        String reply = ghosttyReply(input);
        int da = reply.indexOf("\033[?");
        int query = reply.indexOf("\033_Gi=31;OK\033\\");
        int status = reply.indexOf("\033[0n");
        assertTrue(reply, da >= 0 && query > da && status > query);
    }

    public void testATransmissionIsNotTakenForAQuery() {
        if (!ghostty(10, 4)) return;
        enterString(apc("a=T,i=1,f=32,s=1,v=1", rgba(0xff112233)));
        assertEquals("\033_Gi=1;OK\033\\", mOutput.getOutputAndClear());
        assertEquals(1, collect().size());
    }

    /** A one-pixel RGBA file named the way kitten names its temp files, in the JVM's temp dir. */
    private static String tempFilePayload() throws Exception {
        File file = File.createTempFile("kitty-tty-graphics-protocol-", ".rgba");
        file.deleteOnExit();
        java.nio.file.Files.write(file.toPath(), new byte[] {1, 2, 3, 4});
        return Base64.getEncoder().encodeToString(file.getPath().getBytes(StandardCharsets.UTF_8));
    }

    /**
     * kitten icat probes t=t with a query and then sends every GIF frame by the medium the reply
     * allowed, so the reply must be the Ghostty core's own: an OK for a temp file Ghostty then
     * refuses drew nothing and leaked "ENOENT: image not found" for each animation command.
     */
    public void testATempFileQueryAgreesWithWhatGhosttyLoads() throws Exception {
        if (!ghostty(10, 4)) return;
        mOutput.getOutputAndClear();
        enterString(apc("a=q,i=21,s=1,v=1,f=32,t=t", tempFilePayload()));
        boolean queryOk = "\033_Gi=21;OK\033\\".equals(mOutput.getOutputAndClear());
        enterString(apc("a=t,i=22,s=1,v=1,f=32,t=t,S=4", tempFilePayload()));
        boolean loaded = "\033_Gi=22;OK\033\\".equals(mOutput.getOutputAndClear());
        assertEquals("query OK " + queryOk + ", load OK " + loaded, loaded, queryOk);
    }

    /**
     * kitten 0.51 asks with S set to the length of the file's path, for a file of three bytes. A no
     * sends every picture through the pty (ghostty/patches/0002-*.patch).
     */
    public void testKittensOwnQuestionAboutTempFilesIsAnsweredYes() throws Exception {
        if (!ghostty(10, 4)) return;
        mOutput.getOutputAndClear();
        String path = tempFilePayload();
        enterString(apc("a=q,i=1,s=1,v=1,f=32,t=t,S=" + Base64.getDecoder().decode(path).length, path));
        assertEquals("\033_Gi=1;OK\033\\", mOutput.getOutputAndClear());
    }

    /** A picture with bytes missing is still refused, whatever size the program names. */
    public void testAFileShorterThanItsPictureIsRefused() throws Exception {
        if (!ghostty(10, 4)) return;
        mOutput.getOutputAndClear();
        enterString(apc("a=t,i=2,s=2,v=1,f=32,t=t,S=8", tempFilePayload()));
        assertEquals("\033_Gi=2;EINVAL: invalid data\033\\", mOutput.getOutputAndClear());
    }

    /**
     * The library's own delete reaches {@link KittyTempFiles}: the linker sends it there
     * (--wrap=unlinkat in build-libghostty.sh), which a library that deletes some other way would
     * slip past without a word.
     */
    public void testTheLibraryLeavesDeletingATempFileToTheOtherThread() throws Exception {
        if (!ghostty(10, 4)) return;
        List<Runnable> work = new ArrayList<>();
        java.util.concurrent.Executor own = KittyTempFiles.deleter;
        KittyTempFiles.deleter = work::add;
        try {
            String path = tempFilePayload();
            enterString(apc("a=t,i=23,s=1,v=1,f=32,t=t,q=2", path));
            assertFalse(new File(new String(Base64.getDecoder().decode(path), StandardCharsets.UTF_8)).exists());
            assertEquals(1, work.size());
        } finally {
            KittyTempFiles.deleter = own;
            for (Runnable delete : work) delete.run();
        }
    }

    // ---- transmit, place, pixels ----

    public void testATransmittedImageIsPlacedAtTheCursorWithItsPixels() {
        if (!ghostty(10, 4)) return;
        enterString("ab");
        enterString(apc("a=T,i=3,f=32,s=2,v=1,q=2", rgba(0xffff0000, 0x8000ff00)));
        List<KittyPlacement> placements = collect();
        assertEquals(1, placements.size());
        KittyPlacement p = placements.get(0);
        assertEquals(3, p.getImageId());
        assertEquals(2, p.getColumn());
        assertEquals(0, p.getRow());
        assertEquals(2, p.getWidth());
        assertEquals(1, p.getHeight());
        assertEquals(2, p.getSourceWidth());
        assertEquals(1, p.getSourceHeight());
        assertEquals(KittyPlacement.LAYER_ABOVE_TEXT, p.getLayer());
        assertEquals(INITIAL_CELL_WIDTH_PIXELS, p.getCellWidth());
        int[] pixels = mBitmaps.pixels.get(p.getBitmap());
        assertEquals(0xffff0000, pixels[0]);
        assertEquals(0x8000ff00, pixels[1]);
        assertEquals(8, mImages.cache().bytes());
        assertEquals(8, mBudget.used());
    }

    /**
     * A picture that output has pushed wholly off the screen is still there when the user scrolls
     * back to it, on the rows it was drawn on, and keeps moving up as more output arrives.
     */
    public void testAPictureScrolledIntoHistoryIsStillOnItsRows() {
        if (!ghostty(10, 30)) return;
        enterString("ab");
        enterString(apc("a=T,i=3,f=32,s=2,v=1,q=2", rgba(0xffff0000, 0x8000ff00)));
        // 29 lines reach the bottom row, 50 more scroll the picture 50 rows up, where the render
        // state no longer lists it.
        StringBuilder lines = new StringBuilder();
        for (int i = 0; i < 79; i++) lines.append("\r\n").append(i);
        enterString(lines.toString());
        assertEquals(0, collect().size());

        List<KittyPlacement> back = new ArrayList<>();
        mImages.collect(-50, mTerminal.mRows, INITIAL_CELL_WIDTH_PIXELS, INITIAL_CELL_HEIGHT_PIXELS, back);
        assertEquals(1, back.size());
        KittyPlacement p = back.get(0);
        assertEquals(3, p.getImageId());
        assertEquals(2, p.getColumn());
        assertEquals(-50, p.getRow());
        assertEquals(2, p.getWidth());
        assertEquals(1, p.getHeight());
        assertEquals(KittyPlacement.LAYER_ABOVE_TEXT, p.getLayer());
        assertEquals(0xffff0000, mBitmaps.pixels.get(p.getBitmap())[0]);

        enterString("\r\n79");
        back.clear();
        mImages.collect(-51, mTerminal.mRows, INITIAL_CELL_WIDTH_PIXELS, INITIAL_CELL_HEIGHT_PIXELS, back);
        assertEquals(1, back.size());
        assertEquals(-51, back.get(0).getRow());

        // Cleared with the scrollback, it is gone.
        enterString("\033[3J\033[2J");
        back.clear();
        mImages.collect(-51, mTerminal.mRows, INITIAL_CELL_WIDTH_PIXELS, INITIAL_CELL_HEIGHT_PIXELS, back);
        assertEquals(0, back.size());
    }

    /**
     * The same when the picture and the output that buries it arrive together (`timg pic; seq 200`
     * in one burst): the render state never listed it, so only the store says it exists.
     */
    public void testAPictureScrolledIntoHistoryInOneWriteIsStillOnItsRows() {
        if (!ghostty(10, 30)) return;
        assertEquals(0, collect().size());
        StringBuilder burst = new StringBuilder("ab");
        burst.append(apc("a=T,i=3,f=32,s=2,v=1,q=2", rgba(0xffff0000, 0x8000ff00)));
        for (int i = 0; i < 79; i++) burst.append("\r\n").append(i);
        enterString(burst.toString());
        assertEquals(0, collect().size());

        List<KittyPlacement> back = new ArrayList<>();
        mImages.collect(-50, mTerminal.mRows, INITIAL_CELL_WIDTH_PIXELS, INITIAL_CELL_HEIGHT_PIXELS, back);
        assertEquals(1, back.size());
        assertEquals(-50, back.get(0).getRow());
    }

    /**
     * A program that re-sends an image under the same id every frame (terminal-browser) must not
     * lose the picture while the next transmission is still arriving: libghostty-vt before 1.0.1
     * deleted the old image and its placements the moment the first chunk came in.
     */
    public void testAReplacedImageStaysUntilItsTransmissionEnds() {
        if (!ghostty(10, 4)) return;
        enterString(apc("a=T,i=1,p=1,C=1,f=32,s=2,v=1,q=2", rgba(0xffff0000, 0xff00ff00)));
        List<KittyPlacement> before = collect();
        assertEquals(1, before.size());
        assertEquals(0xffff0000, mBitmaps.pixels.get(before.get(0).getBitmap())[0]);

        String next = rgba(0xff0000ff, 0xffffffff);
        enterString(apc("a=T,i=1,p=1,C=1,f=32,s=2,v=1,q=2,m=1", next.substring(0, 8)));
        List<KittyPlacement> during = collect();
        assertEquals("the old picture is still placed mid-transmission", 1, during.size());
        assertEquals(0xffff0000, mBitmaps.pixels.get(during.get(0).getBitmap())[0]);

        enterString(apc("m=0", next.substring(8)));
        List<KittyPlacement> after = collect();
        assertEquals(1, after.size());
        assertEquals(0xff0000ff, mBitmaps.pixels.get(after.get(0).getBitmap())[0]);
        assertEquals(0xffffffff, mBitmaps.pixels.get(after.get(0).getBitmap())[1]);
    }

    public void testRgbAndPngImagesDecode() throws Exception {
        if (!ghostty(10, 4)) return;
        byte[] rgb = {(byte) 0x10, (byte) 0x20, (byte) 0x30};
        enterString(apc("a=T,i=4,f=24,s=1,v=1,q=2", Base64.getEncoder().encodeToString(rgb)));
        enterString(apc("a=T,i=5,f=100,q=2", Base64.getEncoder().encodeToString(tinyPng())));
        List<KittyPlacement> placements = collect();
        assertEquals(2, placements.size());
        for (KittyPlacement p : placements) {
            int[] pixels = mBitmaps.pixels.get(p.getBitmap());
            if (p.getImageId() == 4) {
                assertEquals(0xff102030, pixels[0]);
            } else {
                assertEquals(2, p.getSourceWidth());
                assertEquals(0xffff0000, pixels[0]);
                assertEquals(0x8000ff00, pixels[1]);
            }
        }
    }

    public void testAPlacementIsReadAgainOnlyWhenTheListMoves() {
        if (!ghostty(10, 4)) return;
        enterString(apc("a=T,i=3,f=32,s=1,v=1,q=2", rgba(0xffffffff)));
        KittyPlacement first = collect().get(0);
        long generation = mImages.placementsGeneration();
        enterString("text only");
        KittyPlacement again = collect().get(0);
        assertSame(first, again);
        assertEquals(generation, mImages.placementsGeneration());
        assertEquals("one copy of the pixels", 1, mBitmaps.created);
        enterString(apc("a=p,i=3,p=9,q=2", null));
        assertEquals(2, collect().size());
        assertTrue(generation != mImages.placementsGeneration());
    }

    public void testDeleteForms() {
        if (!ghostty(10, 6)) return;
        enterString(apc("a=T,i=1,p=1,f=32,s=1,v=1,q=2", rgba(0xffffffff)) + "\r\n");
        enterString(apc("a=T,i=2,p=1,f=32,s=1,v=1,q=2", rgba(0xffffffff)) + "\r\n");
        enterString(apc("a=p,i=2,p=2,q=2", null) + "\r\n");
        assertEquals(3, collect().size());
        enterString(apc("a=d,d=i,i=2,p=2,q=2", null));
        assertEquals(2, collect().size());
        enterString(apc("a=d,d=i,i=1,q=2", null));
        List<KittyPlacement> left = collect();
        assertEquals(1, left.size());
        assertEquals(2, left.get(0).getImageId());
        enterString(apc("a=d,d=A,q=2", null));
        assertEquals(0, collect().size());
        // Two frames later the bitmaps of images no longer drawn are gone, and their budget with them.
        collect();
        assertEquals(0, mImages.cache().size());
        assertEquals(0, mBudget.used());
    }

    public void testLayersFollowZ() {
        if (!ghostty(10, 6)) return;
        enterString(apc("a=T,i=1,f=32,s=1,v=1,z=5,q=2", rgba(0xffffffff)) + "\r\n");
        enterString(apc("a=T,i=2,f=32,s=1,v=1,z=-1,q=2", rgba(0xffffffff)) + "\r\n");
        enterString(apc("a=T,i=3,f=32,s=1,v=1,z=-1073741825,q=2", rgba(0xffffffff)) + "\r\n");
        enterString(apc("a=T,i=4,f=32,s=1,v=1,z=-7,q=2", rgba(0xffffffff)) + "\r\n");
        Map<Long, KittyPlacement> byId = new HashMap<>();
        for (KittyPlacement p : collect()) byId.put(p.getImageId(), p);
        assertEquals(KittyPlacement.LAYER_ABOVE_TEXT, byId.get(1L).getLayer());
        assertEquals(KittyPlacement.LAYER_BELOW_TEXT, byId.get(2L).getLayer());
        assertEquals(KittyPlacement.LAYER_BELOW_BACKGROUND, byId.get(3L).getLayer());
        assertEquals(KittyPlacement.LAYER_BELOW_TEXT, byId.get(4L).getLayer());
        assertEquals(5, byId.get(1L).getZ());
        assertEquals(-7, byId.get(4L).getZ());
        assertEquals(-1073741825, byId.get(3L).getZ());
    }

    // ---- Unicode placeholders ----

    public void testUnicodePlaceholdersResolveThroughTheirCells() {
        if (!ghostty(10, 4)) return;
        // A virtual placement 2 columns by 1 row of image 7, then its two cells: image id in the
        // foreground colour, row and column as diacritics.
        enterString(apc("a=T,U=1,i=7,c=2,r=1,f=32,s=2,v=1,q=2", rgba(0xffff0000, 0xff0000ff)));
        enterString("\033[38;5;7m􎻮̅̅􎻮̅̍\033[m");
        List<KittyPlacement> placements = collect();
        assertEquals("a placeholder image draws in its row, not as a placement", 0, placements.size());
        TerminalRow row = mTerminal.getContent().row(0);
        // The cell's diacritics, after the placeholder's own surrogate pair, as the renderer reads them.
        int end = row.findStartOfColumn(1);
        KittyUnicodePlaceholder.Cell cell = KittyUnicodePlaceholder.decode(row.mText, 2, end,
            TextStyle.decodeForeColor(row.getStyle(0)), TextStyle.DECORATION_COLOR_DEFAULT,
            TextStyle.DECORATION_COLOR_DEFAULT, null);
        assertNotNull(cell);
        assertEquals(7, cell.imageId);
        KittyImagePlaceholder out = new KittyImagePlaceholder();
        assertTrue(mImages.placeholder(7, 0, out));
        assertEquals(2, out.columns);
        assertEquals(1, out.rows);
        assertEquals(2, out.sourceWidth);
        assertEquals(1, out.sourceHeight);
        assertEquals(0xffff0000, mBitmaps.pixels.get(out.bitmap)[0]);
        assertEquals(out.generation, mImages.imageGeneration(7));
        assertFalse(mImages.placeholder(8, 0, out));
        // The emulator answers the renderer from Ghostty too (its own cache cannot make platform
        // bitmaps on the JVM, so the generation is what is compared).
        assertEquals(out.generation, mTerminal.getKittyImageGeneration(7));
        assertEquals(0, mTerminal.getKittyImageGeneration(8));
    }

    // ---- animation ----

    private void startTwoFrameAnimation() {
        enterString(apc("a=T,i=9,f=32,s=1,v=1,q=2", rgba(0xffff0000)));
        enterString(apc("a=f,i=9,f=32,s=1,v=1,z=100,q=2", rgba(0xff0000ff)));
        enterString(apc("a=a,i=9,r=1,z=100,q=2", null));
        enterString(apc("a=a,i=9,s=3,v=1,q=2", null));
    }

    /** kitten icat's GIF sequence: addressed by image number, frame controls without q. */
    public void testAGifAddressedByImageNumberAnimates() {
        if (!ghostty(10, 4)) return;
        mOutput.getOutputAndClear();
        String number = "I=1401116184";
        enterString(apc("a=T," + number + ",f=32,s=1,v=1,q=2", rgba(0xffff0000)));
        enterString(apc("a=a," + number + ",r=1,z=100,v=1", null));
        enterString(apc("a=a," + number + ",s=2", null));
        enterString(apc("a=f," + number + ",f=32,s=1,v=1,z=100,q=2", rgba(0xff0000ff)));
        enterString(apc("a=a," + number + ",s=3", null));
        String replies = mOutput.getOutputAndClear();
        assertFalse(replies, replies.contains("ENOENT"));
        List<KittyPlacement> placements = collect();
        assertEquals(1, placements.size());
        KittyPlacement p = placements.get(0);
        int firstPixel = mBitmaps.pixels.get(p.getBitmap())[0];
        assertEquals(0xffff0000, firstPixel);
        assertEquals(1, mRecording.delays.size());
        mNow += mRecording.delays.get(0);
        mRecording.pending.run();
        p = collect().get(0);
        assertEquals(0xff0000ff, mBitmaps.pixels.get(p.getBitmap())[0]);
    }

    public void testAnimationTicksOncePerFrameAndPostsOneRedraw() {
        if (!ghostty(10, 4)) return;
        startTwoFrameAnimation();
        KittyPlacement p = collect().get(0);
        long first = mImages.imageGeneration(9);
        int firstPixel = mBitmaps.pixels.get(p.getBitmap())[0];
        assertEquals(1, mRecording.delays.size());
        long delay = mRecording.delays.get(0);
        assertTrue("delay " + delay, delay >= GhosttyImages.MIN_REDRAW_MILLIS && delay <= 100);
        // Another frame before the redraw is due posts nothing new.
        mNow += 1;
        collect();
        assertEquals(1, mRecording.delays.size());
        // The redraw runs when due; the frame it draws shows the next animation frame.
        mNow += delay;
        mRecording.pending.run();
        assertEquals(1, mRecording.screenChanges);
        p = collect().get(0);
        assertTrue(first != mImages.imageGeneration(9));
        assertTrue(firstPixel != mBitmaps.pixels.get(p.getBitmap())[0]);
        assertEquals("the same bitmap, refilled", 1, mBitmaps.created);
        assertEquals(2, mRecording.delays.size());
    }

    public void testRedrawsAreNeverSoonerThanAFrame() {
        if (!ghostty(10, 4)) return;
        enterString(apc("a=T,i=9,f=32,s=1,v=1,q=2", rgba(0xffff0000)));
        enterString(apc("a=f,i=9,f=32,s=1,v=1,z=1,q=2", rgba(0xff0000ff)));
        enterString(apc("a=a,i=9,r=1,z=1,q=2", null));
        enterString(apc("a=a,i=9,s=3,v=1,q=2", null));
        collect();
        assertEquals(Long.valueOf(GhosttyImages.MIN_REDRAW_MILLIS), mRecording.delays.get(0));
    }

    public void testNothingIsScheduledAtRest() {
        if (!ghostty(10, 4)) return;
        enterString(apc("a=T,i=9,f=32,s=1,v=1,q=2", rgba(0xffff0000)));
        collect();
        collect();
        assertTrue(mRecording.delays.isEmpty());
    }

    public void testAHiddenPaneDoesNotTick() {
        if (!ghostty(10, 4)) return;
        startTwoFrameAnimation();
        collect();
        assertEquals(1, mRecording.delays.size());
        mImages.setVisible(false);
        assertNull("the posted redraw is withdrawn", mRecording.pending);
        assertEquals("a hidden pane keeps no bitmaps", 0, mBudget.used());
        long generation = mImages.cache().generationOf(9);
        mNow += 1000;
        collect();
        assertEquals("no tick, no redraw", 1, mRecording.delays.size());
        assertEquals(generation, mTerminal.ghosttyCore().imageGeneration(9));
        mImages.setVisible(true);
        collect();
        assertEquals(2, mRecording.delays.size());
    }

    /** The launcher's welcome: its logo arrives, rests, and then holds no more than a still one would. */
    public void testTheWelcomesLogoPlaysOnceAndLeavesOnlyItself() throws Exception {
        String logo = Base64.getEncoder().encodeToString(welcome("dark.png"));
        if (!ghostty(41, 10)) return;
        enterString(apc("a=T,i=1,f=100,c=16,r=3,C=1,q=2", logo));
        int[] still = mBitmaps.pixels.get(collect().get(0).getBitmap()).clone();

        if (!ghostty(41, 10)) return;
        enterString(new String(welcome("play-dark"), java.nio.charset.StandardCharsets.UTF_8));
        assertFalse("it opens on the prompt", java.util.Arrays.equals(still, shownPixels()));
        int ticks = 0;
        for (; mRecording.pending != null && ticks < 200; ticks++) {
            mNow += 33;
            Runnable tick = mRecording.pending;
            mRecording.pending = null;
            tick.run();
            collect();
        }
        assertTrue("it moved: " + ticks, ticks > 20);
        assertNull("it rests", mRecording.pending);
        assertTrue("on the logo", java.util.Arrays.equals(still, shownPixels()));

        mTerminal.setClockForTests(() -> mNow);
        enterString("$ ");
        assertFalse("output is coming in", mTerminal.keepLastFrame(LOGO, 31));
        mNow += 3000;
        assertTrue(mTerminal.keepLastFrame(LOGO, 31));
        assertTrue("still the logo", java.util.Arrays.equals(still, shownPixels()));
        assertNull(mRecording.pending);
        // 31 of the store's 32 MB: there is room for it beside the logo only once the frames are gone.
        enterString(apc("a=t,i=20,f=32,s=1024,v=7936,o=z,q=2", zeros(1024 * 7936 * 4)));
        assertEquals("the logo stays beside it", 1, collect().size());
    }

    /** The engine keeps pictures per screen, and a program in full screen has the other one in front. */
    public void testTheWelcomesFramesGoWhileAProgramIsFullScreen() throws Exception {
        if (!ghostty(41, 10)) return;
        enterString(new String(welcome("play-dark"), java.nio.charset.StandardCharsets.UTF_8) + "\r\n\n\n\nmain$ ");
        mTerminal.setClockForTests(() -> mNow);
        enterString("\033[?1049h\033[H\033[32mprogram\033[5;7Hx");
        mNow += 3000;
        assertTrue(mTerminal.keepLastFrame(LOGO, 31));
        assertTrue("the program is still in front", mTerminal.isAlternateBufferActive());
        enterString("y");
        assertEquals("where it was", "program", mTerminal.getScreen().getSelectedText(0, 0, 6, 0));
        assertEquals("xy", mTerminal.getScreen().getSelectedText(6, 4, 7, 4));
        enterString("\033[?1049l!");
        assertEquals("and so is the prompt", "main$ !", mTerminal.getScreen().getSelectedText(0, 4, 6, 4));
        enterString(apc("a=t,i=20,f=32,s=1024,v=7936,o=z,q=2", zeros(1024 * 7936 * 4)));
        assertEquals("room beside the logo", 1, collect().size());
    }

    /** The keyboard comes up over the program: the pane is shorter by the time the main screen is back. */
    public void testTheWelcomeStaysPutWhenThePaneGetsShorterUnderAProgram() throws Exception {
        if (!ghostty(41, 12)) return;
        mTerminal.setClockForTests(() -> mNow);
        enterString(new String(welcome("play-dark"), java.nio.charset.StandardCharsets.UTF_8) + "\r\n\n\n\nmain$ ");
        enterString("\033[?1049h\033[H\033[32mprogram\033[12;3H");
        mNow += 3000;
        assertTrue(mTerminal.keepLastFrame(LOGO, 31));
        enterString("x");
        assertEquals("the program's cursor is where it was", "x", mTerminal.getScreen().getSelectedText(2, 11, 2, 11));
        mTerminal.resize(41, 7, INITIAL_CELL_WIDTH_PIXELS, INITIAL_CELL_HEIGHT_PIXELS);
        enterString("\033[?1049l!");
        assertEquals("main$ !", mTerminal.getScreen().getSelectedText(0, 4, 6, 4));
    }

    private static final int LOGO = 0x74726D78;

    private int[] shownPixels() {
        return mBitmaps.pixels.get(collect().get(0).getBitmap()).clone();
    }

    private static byte[] welcome(String name) throws Exception {
        return java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("../app/src/main/assets/motd/" + name));
    }

    // ---- memory ----

    public void testBitmapsAreFreedOnTrimAndClose() {
        if (!ghostty(10, 4)) return;
        enterString(apc("a=T,i=3,f=32,s=1,v=1,q=2", rgba(0xffffffff)));
        collect();
        assertEquals(4, mBudget.used());
        mImages.trim();
        assertEquals(0, mBudget.used());
        collect();
        assertEquals(4, mBudget.used());
        mImages.release();
        assertEquals(0, mBudget.used());
    }

    public void testTheEmulatorReleasesItsBitmapsWithTheCore() {
        if (!libraryBuilt()) return;
        withTerminalSized(10, 4);
        assertTrue(mTerminal.useGhosttyCore());
        long before = KittyImageStore.sharedFrameBudget().used();
        enterString(apc("a=T,i=3,f=32,s=4,v=4,q=2", rgba(new int[16])));
        mTerminal.collectKittyPlacements(0, 4, new ArrayList<>());
        // On the JVM the platform bitmap is a stub that cannot be made, so nothing is charged;
        // what matters is that nothing stays charged after the pane closes or memory is trimmed.
        mTerminal.dropKittyAnimationFrames();
        assertEquals(before, KittyImageStore.sharedFrameBudget().used());
        mTerminal.releaseGhosttyCore();
        assertEquals(before, KittyImageStore.sharedFrameBudget().used());
    }

    public void testTheStoresShareTheJavaCoresConstants() {
        if (!libraryBuilt()) return;
        // Peak cost of a Ghostty pane's images: Ghostty's store, MAX_STORED_BYTES per screen, plus
        // on-screen bitmaps charged to the process-wide frame budget, MAX_FRAME_BYTES at most.
        assertEquals(32L * 1024 * 1024, KittyImageStore.MAX_STORED_BYTES);
        assertTrue(KittyImageStore.MAX_FRAME_BYTES >= 64L * 1024 * 1024);
        assertTrue(KittyImageStore.MAX_FRAME_BYTES <= 256L * 1024 * 1024);
        if (!ghostty(10, 4)) return;
        GhosttyImageCache<Bitmap> cache = GhosttyImages.bitmapCache(mTerminal.ghosttyCore());
        assertEquals(KittyImageStore.MAX_FRAME_BYTES, cache.limit());
        assertSame(KittyImageStore.sharedFrameBudget(), cache.budget());
        // Ghostty's store takes MAX_STORED_BYTES, not its own 10 MB default: a 20 MiB image fits,
        // one over 32 MiB does not.
        mOutput.getOutputAndClear();
        enterString(apc("a=t,i=20,f=32,s=2048,v=2560,o=z", zeros(2048 * 2560 * 4)));
        assertEquals("\033_Gi=20;OK\033\\", mOutput.getOutputAndClear());
        enterString(apc("a=t,i=21,f=32,s=2048,v=4097,o=z", zeros(2048 * 4097 * 4)));
        assertFalse(mOutput.getOutputAndClear().contains(";OK"));
    }

    private static String zeros(int length) {
        java.util.zip.Deflater deflater = new java.util.zip.Deflater();
        deflater.setInput(new byte[length]);
        deflater.finish();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[64 * 1024];
        while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer));
        deflater.end();
        return Base64.getEncoder().encodeToString(out.toByteArray());
    }
}
