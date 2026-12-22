package com.termux.terminal;

import android.graphics.Bitmap;

import java.util.Arrays;

public class TerminalSixel {

    public static final String LOG_TAG = "TerminalSixel";

    public static final int[] SIXEL__INITIAL_COLOR_MAP = {
        0xFF000000, 0xFF3333CC, 0xFFCC2323, 0xFF33CC33, 0xFFCC33CC, 0xFF33CCCC, 0xFFCCCC33, 0xFF777777,
        0xFF444444, 0xFF565699, 0xFF994444, 0xFF569956, 0xFF995699, 0xFF569999, 0xFF999956, 0xFFCCCCCC
    };

    public static final int SIXEL__LINE_LEN = 6;
    public static final int SIXEL__BITMAP_RESIZE_EXTRA_DIMENSION = 100;
    public static final int SIXEL__MAX_REPEAT = 8192;

    protected final TerminalSessionClient mClient;
    /**
     * The picture so far, ARGB, {@link #mPixelsWidth} per row; null once dropped. Plain ints rather
     * than a {@link Bitmap}: a sixel is drawn a few pixels at a time, and one
     * {@link Bitmap#setPixel} costs a couple of hundred times what an array store does.
     */
    private int[] mPixels;
    private int mPixelsWidth;
    private int mPixelsHeight;
    private final long mMaxPixelBytes;
    /** Where the picture will be cut anyway: nothing right of it is kept. */
    private final int mMaxWidth;
    protected int mWidth;
    protected int mHeight;
    protected int mCurX;
    protected int mCurY;
    protected final int[] mColorMap;
    protected int mColor;

    private TerminalSixel(TerminalSessionClient client, int width, int height, int maxWidth, long maxPixelBytes) {
        mClient = client;
        mMaxWidth = maxWidth;
        mMaxPixelBytes = maxPixelBytes;
        mPixels = new int[width * height];
        mPixelsWidth = width;
        mPixelsHeight = height;
        mColorMap = new int[256];
        System.arraycopy(SIXEL__INITIAL_COLOR_MAP, 0, mColorMap, 0, 16);
        mColor = mColorMap[0];
    }

    /**
     * A sixel of {@code width} by {@code height} transparent pixels, which grows as it is drawn but
     * never past {@code maxPixelBytes}; null when that does not fit. What is drawn right of
     * {@code maxWidth} is left out.
     */
    public static TerminalSixel build(TerminalSessionClient client, int width, int height, int maxWidth, long maxPixelBytes) {
        try {
            if ((long) width * height * 4L > maxPixelBytes) return null;
            return new TerminalSixel(client, width, height, maxWidth, maxPixelBytes);
        } catch (Throwable t) {
            if (t instanceof OutOfMemoryError) System.gc();
            Logger.logError(client, LOG_TAG,
                "Create sixel pixels for width " + width + " with height " + height + " failed: " + t.getMessage());
            return null;
        }
    }

    /**
     * The picture as a bitmap of {@code width} by {@code height}, cut there and transparent where it
     * does not reach; null once dropped, or when that does not fit.
     */
    Bitmap toBitmap(int width, int height) {
        if (mPixels == null) return null;
        long bytes = (long) width * height * 4L;
        if (width < 1 || height < 1 || bytes > mMaxPixelBytes) {
            Logger.logError(mClient, LOG_TAG, "A sixel bitmap with width " + width + " and height " + height
                + " has size " + bytes + " greater than max bitmap size " + mMaxPixelBytes);
            return null;
        }
        try {
            Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            // Android's own never is; the stand-in of a test run off a device is.
            if (bitmap == null) return null;
            bitmap.setPixels(mPixels, 0, mPixelsWidth, 0, 0, Math.min(width, mPixelsWidth), Math.min(height, mPixelsHeight));
            return bitmap;
        } catch (OutOfMemoryError e) {
            Logger.logWarn(mClient, LOG_TAG, "Out of memory for a sixel bitmap");
            return null;
        }
    }

    /** The pixels, ARGB, {@link #getRasterWidth()} per row; null once dropped. */
    public int[] getPixels() {
        return mPixels;
    }

    /** The width of the pixel store, which is at least {@link #getWidth()}. */
    public int getRasterWidth() {
        return mPixelsWidth;
    }

    /** The height of the pixel store, which is at least {@link #getHeight()}. */
    public int getRasterHeight() {
        return mPixelsHeight;
    }

    /** Grow the pixel store to {@code w} by {@code h}, keeping what it holds; false (and gone) if that fails. */
    private boolean growRaster(int w, int h) {
        long bytes = (long) w * (long) h * 4L;
        if (bytes <= 0 || bytes > mMaxPixelBytes) {
            Logger.logError(mClient, LOG_TAG,
                "The new sixel bitmap after resize with width " + w + " and height " + h +
                    " has size " + bytes + " greater than max bitmap size " + mMaxPixelBytes);
            mPixels = null;
            return false;
        }
        int[] grown;
        try {
            grown = new int[w * h];
        } catch (OutOfMemoryError e) {
            Logger.logWarn(mClient, LOG_TAG, "Out of memory resizing sixel bitmap");
            mPixels = null;
            return false;
        }
        int copyW = Math.min(mPixelsWidth, w);
        int copyH = Math.min(mPixelsHeight, h);
        for (int y = 0; y < copyH; y++) {
            System.arraycopy(mPixels, y * mPixelsWidth, grown, y * w, copyW);
        }
        mPixels = grown;
        mPixelsWidth = w;
        mPixelsHeight = h;
        return true;
    }

    public int getWidth() {
        return mWidth;
    }

    public int getHeight() {
        return mHeight;
    }

    /**
     * How many cells {@code cellWidth} pixels wide the picture takes, no more than {@code room}. One
     * with nothing drawn takes its pixel store's size, so it still clears the space it asked for.
     */
    int cellsWide(int cellWidth, int room) {
        int width = mWidth > 0 ? mWidth : mPixelsWidth;
        return Math.min(room, (width - 1) / cellWidth + 1);
    }

    /** How many cells {@code cellHeight} pixels high the picture takes; see {@link #cellsWide}. */
    int cellsHigh(int cellHeight) {
        int height = mHeight > 0 ? mHeight : mPixelsHeight;
        return (height - 1) / cellHeight + 1;
    }

    public boolean readData(int codePoint, int repeat) {
        if (mPixels == null) {
            return false;
        }

        if (repeat > SIXEL__MAX_REPEAT) {
            Logger.logError(mClient, LOG_TAG,
                "The sixel repeat value " + repeat + " is greater than max repeat value " + SIXEL__MAX_REPEAT);
            return false;
        }

        if (codePoint == '$') {
            mCurX = 0;
            return true;
        }

        if (codePoint == '-') {
            mCurX = 0;
            mCurY += SIXEL__LINE_LEN;
            return true;
        }

        repeat = Math.min(repeat, mMaxWidth - mCurX);
        if (getRasterWidth() < mCurX + repeat) {
            int newBitmapWidth = mCurX + repeat + SIXEL__BITMAP_RESIZE_EXTRA_DIMENSION;
            if (newBitmapWidth < 0) {
                Logger.logError(mClient, LOG_TAG, "The new sixel bitmap width overflowed");
                return false;
            }

            if (!growRaster(newBitmapWidth, getRasterHeight())) {
                return false;
            }
        }

        if (getRasterHeight() < mCurY + SIXEL__LINE_LEN) {
            int newBitmapHeight = mCurY + SIXEL__BITMAP_RESIZE_EXTRA_DIMENSION;
            if (newBitmapHeight < 0) {
                Logger.logError(mClient, LOG_TAG, "The new sixel bitmap height overflowed");
                return false;
            }

            if (!growRaster(getRasterWidth(), newBitmapHeight)) {
                return false;
            }
        }

        if (mCurX + repeat > getRasterWidth()) {
            repeat = getRasterWidth() - mCurX;
        }

        if (mCurY + SIXEL__LINE_LEN > getRasterHeight()) {
            Logger.logError(mClient, LOG_TAG,
                "The sixel cursor y position " + (mCurY + SIXEL__LINE_LEN) + " is greater than bitmap height " + getRasterHeight());
            return false;
        }

        if (repeat > 0 && codePoint >= '?' && codePoint <= '~') {
            int b = codePoint - '?';
            if (mCurY + SIXEL__LINE_LEN > mHeight) {
                mHeight = mCurY + SIXEL__LINE_LEN;
            }

            for (int i = 0; i < SIXEL__LINE_LEN; i++) {
                if ((b & (1 << i)) != 0) {
                    int from = (mCurY + i) * mPixelsWidth + mCurX;
                    Arrays.fill(mPixels, from, from + repeat, mColor);
                }
            }

            mCurX += repeat;
            if (mCurX > mWidth) {
                mWidth = mCurX;
            }
        }

        return true;
    }

    public boolean resize(int sixelWidth, int sixelHeight) {
        if (mPixels == null || sixelWidth < 1 || sixelHeight < 1) {
            return false;
        }

        int newBitmapWidth = Math.max(Math.min(sixelWidth, mMaxWidth), getRasterWidth());
        int newBitmapHeight = Math.max(sixelHeight, getRasterHeight());
        if (newBitmapWidth > getRasterWidth() || newBitmapHeight > getRasterHeight()) {
            return growRaster(newBitmapWidth, newBitmapHeight);
        }

        return true;
    }

    public void setColor(int color) {
        if (color >= 0 && color < mColorMap.length) {
            mColor = mColorMap[color];
        }
    }

    public void setRGBColor(int color, int r, int g, int b) {
        if (color >= 0 && color < mColorMap.length) {
            int red = Math.min(255, r * 255 / 100);
            int green = Math.min(255, g * 255 / 100);
            int blue = Math.min(255, b * 255 / 100);
            mColor = 0xff000000 + (red << 16) + (green << 8) + blue;
            mColorMap[color] = mColor;
        }
    }
}
