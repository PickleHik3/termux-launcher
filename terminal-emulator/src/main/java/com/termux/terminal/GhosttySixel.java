package com.termux.terminal;

/**
 * Sixel on the Ghostty core. Ghostty ignores a sixel DCS, so the native write loop keeps its
 * bytes from the library and hands them here a few KiB at a time ({@link #feed}); at the end
 * {@link #end} says where the image goes, and the native side sends the pixels back to Ghostty as
 * a kitty image placed at the cursor.
 *
 * <p>The decoding is the Java core's own ({@link SixelReader}), and nothing of the string is kept,
 * so a sixel costs its pixels and nothing else. The placement rule is
 * {@link TerminalBitmap}'s: the image is padded (or cut) to whole cells, no wider than the room
 * right of the cursor, and takes the cells it covers.
 *
 * <p>Bounds: a string longer than {@link TerminalEmulator#MAX_IMAGE_SEQUENCE_LENGTH} and pixels
 * past {@link #maxPixelBytes()} drop the sixel; the rest of the string is read and thrown away,
 * and output after it parses as usual.
 */
final class GhosttySixel {

    /** The least room (bytes of pixels) the Ghostty side can keep an image in: its store's limit. */
    static long maxPixelBytes() {
        return Math.min(TerminalBitmap.MAX_BITMAP_SIZE, KittyImageStore.MAX_STORED_BYTES);
    }

    /** Positions in the {@code meta} array {@link #end} fills; mirrored by {@code sx_send_image} in the shim. */
    static final int META_RASTER_WIDTH = 0, META_RASTER_HEIGHT = 1, META_WIDTH = 2, META_HEIGHT = 3,
        META_CELLS_WIDE = 4, META_CELLS_HIGH = 5, META_COUNT = 6;

    private final TerminalSessionClient mClient;
    private final long mMaxPixelBytes;
    private final int mMaxDcsBytes;

    private final SixelReader mReader = new SixelReader();
    private boolean mActive;
    private long mBytes;

    GhosttySixel(TerminalSessionClient client) {
        this(client, maxPixelBytes(), TerminalEmulator.MAX_IMAGE_SEQUENCE_LENGTH);
    }

    GhosttySixel(TerminalSessionClient client, long maxPixelBytes, int maxDcsBytes) {
        mClient = client;
        mMaxPixelBytes = maxPixelBytes;
        mMaxDcsBytes = maxDcsBytes;
    }

    /** A sixel string began (after its {@code q}). */
    void begin() {
        abort();
        mActive = true;
        mReader.begin(mClient, mMaxPixelBytes);
    }

    /** Drop what has been read and expect no more of this string. */
    void abort() {
        mActive = false;
        mBytes = 0;
        mReader.drop();
    }

    /** Whether a sixel string is being read. */
    boolean isActive() {
        return mActive;
    }

    /** Whether the string being read still has an image to give (not dropped, not over a cap). */
    boolean isDecoding() {
        return mActive && mReader.isReading();
    }

    /** The next bytes of the string. */
    void feed(byte[] data, int length) {
        if (!mActive) begin();
        for (int i = 0; i < length; i++) {
            if (++mBytes > mMaxDcsBytes) mReader.drop();
            // Dropped, for this or by the reader: the rest of the string is thrown away.
            mReader.read(data[i] & 0xff);
        }
    }

    /**
     * The string ended with the cursor in column {@code cursorX} of a screen {@code columns} wide
     * and cells {@code cellW} by {@code cellH} pixels. Returns the pixels (ARGB, row after row at
     * {@code meta[META_RASTER_WIDTH]}) and fills {@code meta} with the raster's size, the size of the
     * image to place (the raster padded or cut to whole cells; what the raster lacks is transparent),
     * and how many cells wide it is; its rows follow from its height. Null when there is nothing to
     * place: the sixel was dropped, or empty of room.
     */
    int[] end(int cursorX, int columns, int cellW, int cellH, int[] meta) {
        try {
            TerminalSixel sixel = mReader.finish();
            if (sixel == null || sixel.getPixels() == null) return null;
            int available = columns - cursorX;
            if (available < 1 || cellW < 1 || cellH < 1 || meta == null || meta.length < META_COUNT) return null;
            int rasterW = sixel.getRasterWidth(), rasterH = sixel.getRasterHeight();
            int width = rasterW, height = rasterH;
            int contentW = sixel.getWidth(), contentH = sixel.getHeight();
            // TerminalBitmap.resizeBitmapConstraints: whole cells, and no wider than the room. A sixel
            // whose content already is whole cells keeps its raster as it is, as the Java core does.
            if (contentW > (long) cellW * available || contentW % cellW != 0 || contentH % cellH != 0) {
                width = (int) Math.min((long) cellW * available, (long) ((contentW - 1) / cellW) * cellW + cellW);
                height = ((contentH - 1) / cellH) * cellH + cellH;
            }
            int cellsW = Math.min(available, (width + cellW - 1) / cellW);
            int cellsH = (height + cellH - 1) / cellH;
            if ((long) cellsW * cellW < width) width = cellsW * cellW;
            if (width < 1 || height < 1 || (long) width * height * 4L > mMaxPixelBytes) return null;
            meta[META_RASTER_WIDTH] = rasterW;
            meta[META_RASTER_HEIGHT] = rasterH;
            meta[META_WIDTH] = width;
            meta[META_HEIGHT] = height;
            meta[META_CELLS_WIDE] = cellsW;
            meta[META_CELLS_HIGH] = cellsH;
            return sixel.getPixels();
        } finally {
            abort();
        }
    }
}
