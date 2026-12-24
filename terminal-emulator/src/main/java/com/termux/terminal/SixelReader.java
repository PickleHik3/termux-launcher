package com.termux.terminal;

/**
 * Reads the text of a sixel string into a {@link TerminalSixel}, a byte at a time and keeping none
 * of it: colour registers ({@code #}), raster attributes ({@code "}), repeats ({@code !}),
 * {@code $} and {@code -}. Both terminal cores read with it.
 */
final class SixelReader {

    /** The room a picture starts with, in pixels each way; it grows as it is drawn. */
    private static final int START_SIZE = 100;

    private static final int NUMBER_CAP = 100_000_000;

    /**
     * The most a picture's pixels may take. They are on the Java heap until it is finished, so this
     * is less than a bitmap may; it is also all the Fast engine's image store keeps.
     */
    static final long MAX_PIXEL_BYTES = Math.min(TerminalBitmap.MAX_BITMAP_SIZE, KittyImageStore.MAX_STORED_BYTES);

    private TerminalSessionClient mClient;
    /** The picture being drawn, or null when none is: not begun, or dropped. */
    private TerminalSixel mSixel;
    /** The command being read: 0 for none, else {@code "}, {@code #} or {@code !}. */
    private int mCommand;
    /** For {@code #}: 0 while reading the register number, 1 while reading its colour. */
    private int mPhase;
    private int mRegister;
    private final int[] mNumbers = new int[4];
    private int mArg;
    private int mRepeat = 1;

    /**
     * A sixel string began (after its {@code q}); its pixels may take {@code maxPixelBytes}, and
     * those right of {@code maxWidth} are left out.
     */
    void begin(TerminalSessionClient client, int maxWidth, long maxPixelBytes) {
        drop();
        mClient = client;
        mSixel = TerminalSixel.build(client, START_SIZE, START_SIZE, maxWidth, maxPixelBytes);
    }

    /** Lets go of the picture; what is read until the next {@link #begin} is thrown away. */
    void drop() {
        // The client holds a whole screen of the app, and the reader lives as long as the terminal.
        mClient = null;
        mSixel = null;
        mCommand = 0;
        mPhase = 0;
        mArg = 0;
        mRepeat = 1;
    }

    /** Whether there is a picture being drawn: begun, and not dropped since. */
    boolean isReading() {
        return mSixel != null;
    }

    /** The string ended: its picture, or null when it was dropped. */
    TerminalSixel finish() {
        if (mSixel != null) finishCommand();
        TerminalSixel sixel = mSixel;
        drop();
        return sixel;
    }

    /** The next character of the string. */
    void read(int b) {
        if (mSixel == null) return;
        if (mCommand != 0) {
            if (b >= '0' && b <= '9') {
                if (mArg <= 3) mNumbers[mArg] = Math.min(NUMBER_CAP, mNumbers[mArg] * 10 + b - '0');
                return;
            }
            if (b == ';' && mCommand != '!') {
                if (mCommand == '#' && mPhase == 0) {
                    mRegister = mNumbers[0];
                    mPhase = 1;
                    clearNumbers();
                    return;
                }
                // A fifth number ends the command, and its ';' is skipped.
                if (++mArg > 3) finishCommand();
                return;
            }
            finishCommand();
            if (mSixel == null) return;
        }
        if ((b >= '?' && b <= '~') || b == '$' || b == '-') {
            if (!mSixel.readData(b, mRepeat)) mSixel = null;
            mRepeat = 1;
        } else if (b == '"' || b == '#' || b == '!') {
            mCommand = b;
            mPhase = 0;
            clearNumbers();
        }
    }

    private void clearNumbers() {
        mNumbers[0] = mNumbers[1] = mNumbers[2] = mNumbers[3] = 0;
        mArg = 0;
    }

    private void finishCommand() {
        int command = mCommand;
        mCommand = 0;
        switch (command) {
            case '"':
                // Pan;Pad;Ph;Pv: the image's size.
                if (mArg == 3 && mNumbers[2] > 0 && mNumbers[3] > 0 && !mSixel.resize(mNumbers[2], mNumbers[3]))
                    mSixel = null;
                break;
            case '#':
                if (mPhase == 0) {
                    mSixel.setColor(mNumbers[0]);
                } else if (mNumbers[0] == 2) {
                    mSixel.setRGBColor(mRegister, mNumbers[1], mNumbers[2], mNumbers[3]);
                }
                break;
            case '!':
                if (mNumbers[0] > TerminalSixel.SIXEL__MAX_REPEAT) {
                    Logger.logError(mClient, TerminalSixel.LOG_TAG, "The sixel repeat command Pn value "
                        + mNumbers[0] + " is greater than max repeat value " + TerminalSixel.SIXEL__MAX_REPEAT);
                    mSixel = null;
                } else {
                    mRepeat = mNumbers[0];
                }
                break;
            default:
                break;
        }
    }
}
