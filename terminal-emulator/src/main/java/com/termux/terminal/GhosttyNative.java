package com.termux.terminal;

import java.io.File;
import java.nio.charset.StandardCharsets;

/**
 * The JNI surface of {@code libtermux-ghostty.so}: libghostty-vt linked into a small shim
 * ({@code terminal-emulator/ghostty/ghostty_jni.c}). The library is only in builds made with
 * {@code -Pghostty=true}; everywhere else {@link #isAvailable()} is false and nothing here runs.
 *
 * <p>Every call takes a handle from {@link #nativeCreate} and is made on the session's main thread.
 * A zero or freed handle does nothing.
 */
final class GhosttyNative {

    /** Ints per cell in the row arrays the shim fills; the layout matches ghostty_jni.c. */
    static final int CELL_INTS = 5;
    static final int CELL_CODEPOINT = 0;
    /** Style flags in bits 0-15, the cell's width kind in 16-17, its extra code points from 20. */
    static final int CELL_ATTRS = 1;
    static final int CELL_FG = 2;
    static final int CELL_BG = 3;
    static final int CELL_UNDERLINE = 4;

    /** Width kinds in {@link #CELL_ATTRS}. */
    static final int WIDE_NARROW = 0;
    static final int WIDE_WIDE = 1;
    static final int WIDE_SPACER_TAIL = 2;
    static final int WIDE_SPACER_HEAD = 3;

    /** Set in a row result when the row soft-wraps into the next; the low bits count its extras. */
    static final int ROW_WRAPPED = 1 << 24;
    static final int ROW_EXTRA_MASK = ROW_WRAPPED - 1;
    /** Set in a row result when OSC 133 marked the row as the first line of a shell prompt. */
    static final int ROW_PROMPT = 1 << 25;

    /**
     * The link runs a sync or row read writes: element 0 is the run count, then per run of
     * {@link #LINK_INTS} its row, first column, end column (exclusive), and the offset and length
     * of its UTF-8 URI in the byte array passed beside it.
     */
    static final int LINK_Y = 0;
    static final int LINK_X0 = 1;
    static final int LINK_X1 = 2;
    static final int LINK_URI_OFFSET = 3;
    static final int LINK_URI_LENGTH = 4;
    static final int LINK_INTS = 5;

    /** Extra code points (combining marks and the like) one sync or row read carries at most. */
    static final int EXTRA_CAPACITY = 8192;

    /** Slots of the state block {@link #nativeSync} fills. */
    static final int STATE_COLS = 0;
    static final int STATE_ROWS = 1;
    static final int STATE_CURSOR_X = 2;
    static final int STATE_CURSOR_Y = 3;
    static final int STATE_FLAGS = 4;
    static final int STATE_SCROLLED = 5;
    static final int STATE_HISTORY = 6;
    static final int STATE_MODES = 7;
    static final int STATE_KITTY_FLAGS = 8;
    static final int STATE_CURSOR_STYLE = 9;
    /** The pointer shape a program asked for with OSC 22, as a {@link #mouseShapeName} index. */
    static final int STATE_MOUSE_SHAPE = 10;
    static final int STATE_COUNT = 11;

    /** Bits of {@link #STATE_FLAGS}. */
    static final int FLAG_CURSOR_VISIBLE = 1;
    static final int FLAG_ALT_SCREEN = 1 << 1;
    static final int FLAG_CURSOR_BLINK = 1 << 2;
    static final int FLAG_PALETTE_CHANGED = 1 << 3;
    static final int FLAG_TITLE_CHANGED = 1 << 4;
    static final int FLAG_PWD_CHANGED = 1 << 5;
    static final int FLAG_BELL = 1 << 6;
    static final int FLAG_DIRTY_FULL = 1 << 7;
    /** A render hold (mode 2026) is on: the rows, cursor and scroll state are the frame it froze. */
    static final int FLAG_HELD = 1 << 8;
    /** A hold began since the last sync; this sync carries the frame from just before it. */
    static final int FLAG_HOLD_BEGAN = 1 << 9;

    /** Bits of {@link #STATE_MODES}, one per DEC private mode. */
    static final int MODE_APPLICATION_CURSOR_KEYS = 1;       // 1
    static final int MODE_REVERSE_VIDEO = 1 << 1;            // 5
    static final int MODE_ORIGIN = 1 << 2;                   // 6
    static final int MODE_AUTOWRAP = 1 << 3;                 // 7
    static final int MODE_CURSOR_VISIBLE = 1 << 4;           // 25
    static final int MODE_APPLICATION_KEYPAD = 1 << 5;       // 66
    static final int MODE_MOUSE_PRESS_RELEASE = 1 << 6;      // 1000
    static final int MODE_MOUSE_BUTTON_EVENT = 1 << 7;       // 1002
    static final int MODE_MOUSE_ANY_EVENT = 1 << 8;          // 1003
    static final int MODE_FOCUS_EVENTS = 1 << 9;             // 1004
    static final int MODE_MOUSE_SGR = 1 << 10;               // 1006
    static final int MODE_MOUSE_SGR_PIXELS = 1 << 11;        // 1016
    static final int MODE_BRACKETED_PASTE = 1 << 12;         // 2004
    static final int MODE_SYNCHRONIZED_OUTPUT = 1 << 13;     // 2026
    static final int MODE_PASTE_EVENTS = 1 << 14;            // 5522
    static final int MODE_MOUSE_X10 = 1 << 15;               // 9
    static final int MODE_REPORT_VISIBILITY = 1 << 16;       // 2033

    /** Cursor shapes in {@link #STATE_CURSOR_STYLE}. */
    static final int CURSOR_BAR = 0;
    static final int CURSOR_BLOCK = 1;
    static final int CURSOR_UNDERLINE = 2;
    static final int CURSOR_BLOCK_HOLLOW = 3;

    // Kinds of Sink.onEvent.

    /** OSC 133: {@code a} is a {@code SEMANTIC_*} step, {@code b} the exit code or {@link #NO_EXIT_CODE}. */
    static final int EVENT_PROMPT = 1;
    /** OSC 9;4: {@code a} is the state (0-4, as the Java core numbers them), {@code b} the percent or -1. */
    static final int EVENT_PROGRESS = 2;
    /** OSC 9 or OSC 777: {@code first} is the title (empty when the protocol has none), {@code second} the body. */
    static final int EVENT_NOTIFICATION = 3;
    /** OSC 99: {@code first} is everything after {@code 99;}. */
    static final int EVENT_KITTY_NOTIFICATION = 4;
    /**
     * A clipboard read (OSC 52 {@code ?} or OSC 5522 read): {@code first} is the whole string after
     * {@code ESC ]} (such as {@code 52;c;?}); {@code a} has bit 0 set for a listing-only 5522
     * request, bit 1 when a listing was asked for, bit 2 when the string ended with ST (not BEL).
     */
    static final int EVENT_CLIPBOARD_READ = 5;
    /**
     * OSC 7501 program status, one validated report: {@code a} is the state (0 idle, 1 working, 2 done,
     * 3 blocked, 4 error, 5 clear) | (kind (0 none, 1 permission, 2 question, 3 auth) << 8), {@code b}
     * the progress or -1, {@code first} is id, NUL, app and {@code second} is title, NUL, message.
     */
    static final int EVENT_PROGRAM_STATUS = 6;

    /** OSC 133 steps in {@link #EVENT_PROMPT}. */
    static final int SEMANTIC_PROMPT_START = 1;
    static final int SEMANTIC_INPUT_START = 2;
    static final int SEMANTIC_OUTPUT_START = 3;
    static final int SEMANTIC_COMMAND_END = 4;
    /** {@link #EVENT_PROMPT}'s exit code when the shell reported none. */
    static final int NO_EXIT_CODE = Integer.MIN_VALUE;

    /** Where native calls come back to during a write. No call may touch the terminal. */
    interface Sink {
        /** Bytes the terminal answers the program with (device reports and the like). */
        void onPtyReply(byte[] data);

        /** UTF-8 text a program put on the clipboard (OSC 52). */
        void onClipboardWrite(byte[] data);

        /**
         * A kitty graphics query ({@code a=q}), the APC content from its {@code G}, kept from Ghostty
         * so the Java core's code answers it. Called between writes, never from a library callback.
         */
        void onKittyQuery(byte[] apc);

        /**
         * The next part of a sixel string kept from Ghostty ({@code op} is 0 to begin one, 1 for data,
         * 2 to cancel it). Called between library calls, never from a library callback.
         */
        void onSixel(int op, byte[] data);

        /**
         * A sixel string ended with the cursor in column {@code cursorX}: its pixels, and in
         * {@code meta} what {@link GhosttySixel#end} says about where they go; null for no image.
         */
        int[] onSixelEnd(int cursorX, int columns, int cellW, int cellH, int[] meta);

        /** Something a program asked for (see EVENT_*); strings are UTF-8 or null. */
        void onEvent(int kind, int a, int b, byte[] first, byte[] second);
    }

    /**
     * OSC 22 pointer shapes by the library's number, as the CSS names the Java core keeps
     * ({@code TerminalEmulator.getPointerShape}).
     */
    private static final String[] MOUSE_SHAPES = {
        "default", "context-menu", "help", "pointer", "progress", "wait", "cell", "crosshair", "text",
        "vertical-text", "alias", "copy", "move", "no-drop", "not-allowed", "grab", "grabbing", "all-scroll",
        "col-resize", "row-resize", "n-resize", "e-resize", "s-resize", "w-resize", "ne-resize", "nw-resize",
        "se-resize", "sw-resize", "ew-resize", "ns-resize", "nesw-resize", "nwse-resize", "zoom-in", "zoom-out",
    };

    /** The CSS name of a library pointer shape, or null for one this build does not know. */
    static String mouseShapeName(int shape) {
        return shape >= 0 && shape < MOUSE_SHAPES.length ? MOUSE_SHAPES[shape] : null;
    }

    /**
     * System property naming a directory holding the library, for JVM tests on the host and for
     * {@link TerminalParseBench}, which runs outside the app.
     */
    static final String TEST_LIBRARY_DIR_PROPERTY = "termux.ghostty.libDir";

    private static final String LIBRARY = "termux-ghostty";
    private static final Object LOAD_LOCK = new Object();
    private static int sLoadState; // 0 not tried, 1 loaded, -1 failed
    private static Throwable sLoadError;

    private GhosttyNative() {}

    /** Load the library once. False, for good, when it is not in this build or will not load. */
    static boolean isAvailable() {
        synchronized (LOAD_LOCK) {
            if (sLoadState == 0) {
                try {
                    String dir = System.getProperty(TEST_LIBRARY_DIR_PROPERTY);
                    if (dir != null && !dir.isEmpty())
                        System.load(new File(dir, "lib" + LIBRARY + ".so").getAbsolutePath());
                    else
                        System.loadLibrary(LIBRARY);
                    sLoadState = 1;
                } catch (Throwable t) {
                    sLoadError = t;
                    sLoadState = -1;
                }
            }
            return sLoadState == 1;
        }
    }

    /** Why {@link #isAvailable()} said no, or null. */
    static Throwable loadError() {
        synchronized (LOAD_LOCK) {
            return sLoadError;
        }
    }

    /** Called from native code to decode a borrowed string; invalid UTF-8 becomes U+FFFD. */
    static String utf8(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8);
    }

    static native long nativeCreate(int columns, int rows, int cellWidthPixels, int cellHeightPixels,
                                    int historyRows, Sink sink, byte[] xtVersion);

    static native void nativeFree(long handle);

    /** 259 colours, 0xRRGGBB: the palette, then foreground, background and cursor. */
    static native void nativeSetColors(long handle, int[] colors);

    /** The cursor shape ({@code CURSOR_*}) that {@code CSI 0 q} and a reset bring back. */
    static native void nativeSetDefaultCursorStyle(long handle, int style);

    /** Parse {@code length} bytes from {@code offset} in one go. */
    static native void nativeWrite(long handle, byte[] data, int offset, int length);

    /**
     * The bytes for one key event, encoded from the terminal's live modes (cursor keys, keypad, kitty
     * flags of the active screen). {@code key}, {@code action} and {@code mods} are the library's
     * GhosttyKey, GhosttyKeyAction and GhosttyMods values (see {@link GhosttyKeys}); {@code utf8} is
     * the text the key produced or null, and holds no C0 control character. Length 0 means nothing
     * to send; null means the encoder failed.
     */
    static native byte[] nativeEncodeKey(long handle, int key, int action, int mods, int consumedMods,
                                         int unshiftedCodePoint, byte[] utf8OrNull, boolean composing);

    /**
     * The bytes for one mouse event under the terminal's live tracking and format modes. {@code action}
     * is 0 press, 1 release, 2 motion; {@code button} is the library's GhosttyMouseButton, 0 for none;
     * {@code x}, {@code y} are pixels from the top-left of a {@code screenWidth} x {@code screenHeight}
     * area of {@code cellWidth} x {@code cellHeight} cells. Length 0 means nothing to send; null
     * means the encoder failed.
     */
    static native byte[] nativeEncodeMouse(long handle, int action, int button, int mods, float x, float y,
                                           int screenWidth, int screenHeight, int cellWidth, int cellHeight,
                                           boolean anyButtonPressed);

    /** {@code CSI I} for focus gained, {@code CSI O} for lost, as the library writes them. */
    static native byte[] nativeEncodeFocus(boolean gained);

    /** The most rows of history the primary screen keeps; Ghostty prunes in whole pages. */
    static native void nativeSetHistoryLimit(long handle, int rows);

    static native void nativeResize(long handle, int columns, int rows, int cellWidthPixels, int cellHeightPixels);

    static native void nativeReset(long handle);

    /**
     * Store the colour scheme DSR 996 answers with. Returns the mode 2031 report bytes when the
     * scheme changed while that mode is set, else null.
     */
    static native byte[] nativeSetColorScheme(long handle, boolean dark);

    /** Store whether the pane can be seen; returns the CSI ? 999 report when it changed under mode 2033, else null. */
    static native byte[] nativeSetVisible(long handle, boolean visible);

    /** Set the TERM name XTGETTCAP TN answers with (1 to 128 bytes). */
    static native void nativeSetTerminfoName(long handle, byte[] name);

    /**
     * The bytes the library writes to answer the clipboard read {@code request} (the string after
     * {@code ESC ]}), given the app's decision: denied, or allowed with {@code text} (null for an
     * empty clipboard). Touches no core, so it may be called at any time from any thread; null when
     * nothing is written.
     */
    static native byte[] nativeEncodeClipboardReply(byte[] request, boolean st, boolean allowed, byte[] text);

    /** End a render hold that outlived its timeout, as if the program had reset mode 2026. */
    static native void nativeEndHold(long handle);

    /**
     * Fill {@code state} (see STATE_*), and for each row changed since the last sync its cells in
     * {@code screen} at {@code y * columns * CELL_INTS} and its extras in {@code extra}, in row
     * order; {@code dirty[y]} is the row result (extras | {@link #ROW_WRAPPED} | {@link #ROW_PROMPT})
     * or -1 if unchanged. The changed rows' OSC 8 links go to {@code links} and {@code uris} (see
     * {@link #LINK_INTS}).
     */
    static native boolean nativeSync(long handle, int[] state, int[] screen, int[] dirty, int[] extra,
                                     int[] links, byte[] uris);

    /**
     * Read history row {@code y} (0 is the oldest kept), its links into {@code links} and {@code uris}
     * as row 0. Valid between a sync and the next write.
     */
    static native int nativeReadHistoryRow(long handle, int y, int[] cells, int[] extra, int[] links, byte[] uris);

    /**
     * The first history row from {@code from} towards {@code to} (both inclusive, 0 is the oldest
     * kept) that starts a shell prompt, or -1. Reads only the rows' prompt flags.
     */
    static native int nativeFindPromptRow(long handle, int from, int to);

    /** The current 259 colours as 0xAARRGGBB. */
    static native boolean nativeGetColors(long handle, int[] out);

    static native String nativeGetTitle(long handle);

    static native String nativeGetPwd(long handle);

    /** Slots of {@link #nativeMemoryUsage}, all for the primary screen; -1 when unavailable. */
    static final int MEM_RESIDENT_BYTES = 0;
    static final int MEM_VIRTUAL_BYTES = 1;
    static final int MEM_COMPRESSED_BYTES = 2;
    static final int MEM_PAGES = 3;
    static final int MEM_COMPRESSED_PAGES = 4;
    /** 1 when compressing history can free memory on this device, 0 when not. */
    static final int MEM_COMPRESSION_SUPPORTED = 5;

    /** The primary screen's memory (see MEM_*), or null. Looks at every page: for measuring only. */
    static native long[] nativeMemoryUsage(long handle);

    /** {@link #nativeCompress} results. */
    static final int COMPRESS_UNSUPPORTED = 0;
    static final int COMPRESS_PENDING = 1;
    static final int COMPRESS_COMPLETE = 2;

    /**
     * Compress history: one bounded step, or every eligible page when {@code full}. Returns a
     * COMPRESS_* result, or -1 on error.
     */
    static native int nativeCompress(long handle, boolean full);

    // Kitty graphics; see the matching section of ghostty_jni.c.

    /** Ints per placement in {@link #nativeKittyPlacements}; the layout matches ghostty_jni.c. */
    static final int KP_IMAGE_ID = 0, KP_KIND = 1, KP_LAYER = 2, KP_Z = 3, KP_COL = 4, KP_ROW = 5,
        KP_GRID_COLS = 6, KP_GRID_ROWS = 7, KP_OFFSET_X = 8, KP_OFFSET_Y = 9, KP_WIDTH = 10,
        KP_HEIGHT = 11, KP_SRC_X = 12, KP_SRC_Y = 13, KP_SRC_W = 14, KP_SRC_H = 15,
        KP_PLACEMENT_ID = 16, KP_INTS = 17;

    /** {@link #KP_KIND}: one row of placeholder cells, placed relative to another, or at a cell. */
    static final int KIND_VIRTUAL = 0, KIND_RELATIVE = 1, KIND_FIXED = 2;

    /** Ints per virtual placement in {@link #nativeKittyVirtualPlacements}. */
    static final int KV_IMAGE_ID = 0, KV_PLACEMENT_ID = 1, KV_COLUMNS = 2, KV_ROWS = 3, KV_SRC_X = 4,
        KV_SRC_Y = 5, KV_SRC_W = 6, KV_SRC_H = 7, KV_INTS = 8;

    /** Slots of {@link #nativeKittyFrame}. */
    static final int FRAME_PLACEMENTS_GENERATION = 0, FRAME_NEXT_DUE = 1, FRAME_STORAGE_GENERATION = 2,
        FRAME_SLOTS = 3;

    /**
     * Turn kitty graphics on: {@code storageLimit} bytes per screen, file media, temp files from
     * {@code tempDir} (UTF-8, or null). Images are off until this is called.
     */
    static native boolean nativeKittySetup(long handle, long storageLimit, byte[] tempDir);

    /**
     * Once per drawn frame: fill {@code out} (FRAME_*). Animations advance to {@code nowMillis} only
     * when {@code tick}; the next due time is on the same clock, or -1 when nothing plays.
     */
    static native boolean nativeKittyFrame(long handle, long nowMillis, boolean tick, long[] out);

    /** The image list of the last sync, {@link #KP_INTS} ints each; returns how many there are. */
    static native int nativeKittyPlacements(long handle, int[] out);

    /** The active screen's virtual placements, {@link #KV_INTS} ints each; returns how many. */
    static native int nativeKittyVirtualPlacements(long handle, int[] out);

    /** An image's width, height and generation, when its pixels are stored. */
    static native boolean nativeKittyImageInfo(long handle, int imageId, long[] out);

    /**
     * Rows of an image as straight 0xAARRGGBB; the rows copied, or -1 when the image is gone or
     * no longer at {@code generation}.
     */
    static native int nativeKittyImageCopy(long handle, int imageId, long generation, int firstRow, int rows,
                                           int[] argb);

    /** An image's generation, 0 when it is not stored. */
    static native long nativeKittyImageGeneration(long handle, int imageId);

    // Fail-safes and memory (wave 3 slice 6).

    /**
     * The active screen and up to {@code historyRows} rows of history above it as VT bytes, for a
     * Java emulator of the same size to replay: text, styles, modes and the cursor. Null when the
     * formatter fails.
     */
    static native byte[] nativeFormatReplay(long handle, int historyRows);

    /** The most bytes of history the primary screen keeps; Ghostty prunes in whole pages. */
    static native void nativeSetHistoryByteLimit(long handle, long bytes);

    /** The compression activity token, compared for equality only; -1 on error. */
    static native long nativeCompressionActivity(long handle);
}
