package com.termux.terminal;

import android.graphics.Bitmap;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Stack;

/**
 * Renders text into a screen. Contains all the terminal-specific knowledge and state. Emulates a subset of the X Window
 * System xterm terminal, which in turn is an emulator for a subset of the Digital Equipment Corporation vt100 terminal.
 * <p>
 * References:
 * <ul>
 * <li>http://invisible-island.net/xterm/ctlseqs/ctlseqs.html</li>
 * <li>http://en.wikipedia.org/wiki/ANSI_escape_code</li>
 * <li>http://man.he.net/man4/console_codes</li>
 * <li>http://bazaar.launchpad.net/~leonerd/libvterm/trunk/view/head:/src/state.c</li>
 * <li>http://www.columbia.edu/~kermit/k95manual/iso2022.html</li>
 * <li>http://www.vt100.net/docs/vt510-rm/chapter4</li>
 * <li>http://en.wikipedia.org/wiki/ISO/IEC_2022 - for 7-bit and 8-bit GL GR explanation</li>
 * <li>http://bjh21.me.uk/all-escapes/all-escapes.txt - extensive!</li>
 * <li>http://woldlab.caltech.edu/~diane/kde4.10/workingdir/kubuntu/konsole/doc/developer/old-documents/VT100/techref.
 * html - document for konsole - accessible!</li>
 * </ul>
 */
public final class TerminalEmulator {

    /**
     * Log unknown or unimplemented escape sequences received from the shell process.
     */
    private static final boolean LOG_ESCAPE_SEQUENCES = false;

    public static final int MOUSE_LEFT_BUTTON = 0;

    /**
     * Mouse moving while having left mouse button pressed.
     */
    public static final int MOUSE_LEFT_BUTTON_MOVED = 32;

    /**
     * Mouse moving with no button held: xterm's "no button" code 3 plus 32 for motion. Reported only
     * while any-event tracking (DECSET 1003) is on.
     */
    public static final int MOUSE_MOVED_NO_BUTTON = 35;

    public static final int MOUSE_WHEELUP_BUTTON = 64;

    public static final int MOUSE_WHEELDOWN_BUTTON = 65;
    
    public static final int MOUSE_WHEEL_LEFT = 66;
    public static final int MOUSE_WHEEL_RIGHT = 67;

    /** Modifier bits xterm adds to a mouse report's button code. */
    public static final int MOUSE_MODIFIER_SHIFT = 4;
    public static final int MOUSE_MODIFIER_ALT = 8;
    public static final int MOUSE_MODIFIER_CTRL = 16;

    /**
     * Used for invalid data - http://en.wikipedia.org/wiki/Replacement_character#Replacement_character
     */
    public static final int UNICODE_REPLACEMENT_CHAR = 0xFFFD;

    /**
     * Escape processing: Not currently in an escape sequence.
     */
    private static final int ESC_NONE = 0;

    /**
     * Escape processing: Have seen an ESC character - proceed to {@link #doEsc(int)}
     */
    private static final int ESC = 1;

    /**
     * Escape processing: Have seen ESC POUND
     */
    private static final int ESC_POUND = 2;

    /**
     * Escape processing: Have seen ESC and a character-set-select ( char
     */
    private static final int ESC_SELECT_LEFT_PAREN = 3;

    /**
     * Escape processing: Have seen ESC and a character-set-select ) char
     */
    private static final int ESC_SELECT_RIGHT_PAREN = 4;

    /**
     * Escape processing: "ESC [" or CSI (Control Sequence Introducer).
     */
    private static final int ESC_CSI = 6;

    /**
     * Escape processing: ESC [ ?
     */
    private static final int ESC_CSI_QUESTIONMARK = 7;

    /**
     * Escape processing: ESC [ $
     */
    private static final int ESC_CSI_DOLLAR = 8;

    /**
     * Escape processing: ESC %
     */
    private static final int ESC_PERCENT = 9;

    /**
     * Escape processing: ESC ] (AKA OSC - Operating System Controls)
     */
    private static final int ESC_OSC = 10;

    /**
     * Escape processing: ESC ] (AKA OSC - Operating System Controls) ESC
     */
    private static final int ESC_OSC_ESC = 11;

    /**
     * Escape processing: ESC [ >
     */
    private static final int ESC_CSI_BIGGERTHAN = 12;

    /**
     * Escape procession: "ESC P" or Device Control String (DCS)
     */
    private static final int ESC_P = 13;

    /**
     * Escape processing: CSI >
     */
    private static final int ESC_CSI_QUESTIONMARK_ARG_DOLLAR = 14;

    /**
     * Escape processing: CSI $ARGS ' '
     */
    private static final int ESC_CSI_ARGS_SPACE = 15;

    /**
     * Escape processing: CSI $ARGS '*'
     */
    private static final int ESC_CSI_ARGS_ASTERIX = 16;

    /**
     * Escape processing: CSI "
     */
    private static final int ESC_CSI_DOUBLE_QUOTE = 17;

    /**
     * Escape processing: CSI '
     */
    private static final int ESC_CSI_SINGLE_QUOTE = 18;

    /**
     * Escape processing: CSI !
     */
    private static final int ESC_CSI_EXCLAMATION = 19;
    /** Escape processing: "ESC _" or Application Program Command (APC). */
    private static final int ESC_APC = 20;
    /** Escape processing: "ESC _" or Application Program Command (APC), followed by Escape. */
    private static final int ESC_APC_ESCAPE = 21;
    /** Escape processing: ESC [ <parameter bytes> */
    private static final int ESC_CSI_UNSUPPORTED_PARAMETER_BYTE = 22;
    /** Escape processing: ESC [ <parameter bytes> <intermediate bytes> */
    private static final int ESC_CSI_UNSUPPORTED_INTERMEDIATE_BYTE = 23;
    /** Escape processing: "ESC [ =", used by the kitty keyboard protocol to set its flags. */
    private static final int ESC_CSI_EQUAL = 24;
    /** Escape processing: "ESC [ <", used by the kitty keyboard protocol to pop its mode stack. */
    private static final int ESC_CSI_LESSTHAN = 25;

    /** Escape processing: CSI &gt; parameters SPACE, used by kitty multiple cursors. */
    private static final int ESC_CSI_BIGGERTHAN_ARGS_SPACE = 26;

    /** Inside a kitty graphics APC past the ';': payload streams straight to the protocol layer. */
    private static final int ESC_APC_KITTY_PAYLOAD = 27;

    /** ESC seen while in {@link #ESC_APC_KITTY_PAYLOAD}. */
    private static final int ESC_APC_KITTY_PAYLOAD_ESCAPE = 28;

    /**
     * Absorbing an APC to its String Terminator without keeping or printing it: the sequence was
     * oversized, refused or failed mid-stream. Leaking the remainder as text is the one thing
     * that must never happen — it used to paint a wall of base64 over the screen.
     */
    private static final int ESC_APC_IGNORE = 29;

    /** ESC seen while in {@link #ESC_APC_IGNORE}. */
    private static final int ESC_APC_IGNORE_ESCAPE = 30;

    /** Escape processing: "CSI parameters #", the color stack's XTPUSHCOLORS/XTPOPCOLORS/XTREPORTCOLORS. */
    private static final int ESC_CSI_HASH = 31;

    /** The number of parameter arguments including colon separated sub-parameters. */
    static final int MAX_ESCAPE_PARAMETERS = 32;

    /** Maximum CSI payload before abandoning a sequence that never supplies a final byte. */
    static final int MAX_CSI_SEQUENCE_LENGTH = 256;

    /** Default maximum length for OSC, non-sixel DCS, and ignored APC payloads. */
    static final int MAX_STRING_SEQUENCE_LENGTH = 16 * 1024;

    /**
     * How much of a kitty graphics APC is buffered as a string: the control data plus the payload
     * of the small commands (queries, deletes). Pixel payloads never buffer — they stream — so
     * this only needs to fit an oversized query comfortably.
     */
    static final int MAX_KITTY_BUFFERED_APC_LENGTH = 64 * 1024;

    /** Absorb-to-ST safety net, so a sequence that never terminates cannot mute the terminal forever. */
    private static final int MAX_APC_ABSORB_LENGTH = 64 * 1024 * 1024;

    /** OSC 52 carries base64 clipboard data and intentionally has a larger, still finite limit. */
    static final int MAX_CLIPBOARD_SEQUENCE_LENGTH = (100 * 1024) + 10;

    /** Sixel and iTerm image strings may be large, but never larger than the bitmap memory cap. */
    static final int MAX_IMAGE_SEQUENCE_LENGTH = TerminalBitmap.MAX_BITMAP_SIZE + 150;

    /**
     * DECSET 1 - application cursor keys.
     */
    private static final int DECSET_BIT_APPLICATION_CURSOR_KEYS = 1;

    private static final int DECSET_BIT_REVERSE_VIDEO = 1 << 1;

    /**
     * http://www.vt100.net/docs/vt510-rm/DECOM: "When DECOM is set, the home cursor position is at the upper-left
     * corner of the screen, within the margins. The starting point for line numbers depends on the current top margin
     * setting. The cursor cannot move outside of the margins. When DECOM is reset, the home cursor position is at the
     * upper-left corner of the screen. The starting point for line numbers is independent of the margins. The cursor
     * can move outside of the margins."
     */
    private static final int DECSET_BIT_ORIGIN_MODE = 1 << 2;

    /**
     * http://www.vt100.net/docs/vt510-rm/DECAWM: "If the DECAWM function is set, then graphic characters received when
     * the cursor is at the right border of the page appear at the beginning of the next line. Any text on the page
     * scrolls up if the cursor is at the end of the scrolling region. If the DECAWM function is reset, then graphic
     * characters received when the cursor is at the right border of the page replace characters already on the page."
     */
    private static final int DECSET_BIT_AUTOWRAP = 1 << 3;

    /**
     * DECSET 25 - if the cursor should be enabled, {@link #isCursorEnabled()}.
     */
    private static final int DECSET_BIT_CURSOR_ENABLED = 1 << 4;

    private static final int DECSET_BIT_APPLICATION_KEYPAD = 1 << 5;

    /**
     * DECSET 1000 - if to report mouse press&release events.
     */
    private static final int DECSET_BIT_MOUSE_TRACKING_PRESS_RELEASE = 1 << 6;

    /**
     * DECSET 1002 - like 1000, but report moving mouse while pressed.
     */
    private static final int DECSET_BIT_MOUSE_TRACKING_BUTTON_EVENT = 1 << 7;

    /**
     * DECSET 1004 - send focus events: the view reports focus through {@link #onFocusChanged(boolean)}.
     */
    private static final int DECSET_BIT_SEND_FOCUS_EVENTS = 1 << 8;

    /**
     * DECSET 1006 - SGR-like mouse protocol (the modern sane choice).
     */
    private static final int DECSET_BIT_MOUSE_PROTOCOL_SGR = 1 << 9;

    /**
     * DECSET 1003 - like 1002, but report motion with no button held too.
     */
    private static final int DECSET_BIT_MOUSE_TRACKING_ANY_EVENT = 1 << 17;

    /**
     * DECSET 1016 - SGR-Pixels: the SGR format (whether or not 1006 is set), with the position in
     * pixels of the text area instead of cells, as in xterm, kitty, foot and WezTerm.
     */
    private static final int DECSET_BIT_MOUSE_PROTOCOL_SGR_PIXELS = 1 << 18;

    /** DECSET 1000, 1002 and 1003, of which at most one is on. */
    private static final int DECSET_BITS_MOUSE_TRACKING = DECSET_BIT_MOUSE_TRACKING_PRESS_RELEASE
        | DECSET_BIT_MOUSE_TRACKING_BUTTON_EVENT | DECSET_BIT_MOUSE_TRACKING_ANY_EVENT;

    /**
     * DECSET 2004 - see {@link #paste(String)}
     */
    private static final int DECSET_BIT_BRACKETED_PASTE_MODE = 1 << 10;

    /**
     * Toggled with DECLRMM - http://www.vt100.net/docs/vt510-rm/DECLRMM
     */
    private static final int DECSET_BIT_LEFTRIGHT_MARGIN_MODE = 1 << 11;

    /**
     * Not really DECSET bit... - http://www.vt100.net/docs/vt510-rm/DECSACE
     */
    private static final int DECSET_BIT_RECTANGULAR_CHANGEATTRIBUTE = 1 << 12;

    /**
     * DECSET 2031 - color preference notifications, as in kitty and Contour. While the mode is set
     * the terminal reports, unasked, whenever its default background flips between dark and light,
     * so that a program can restyle itself with the terminal instead of guessing from $COLORFGBG.
     */
    private static final int DECSET_BIT_COLOR_PREFERENCE_NOTIFICATIONS = 1 << 13;

    /**
     * The dark/light class of the default background as it was last reported under mode 2031. It is
     * primed when the mode is enabled, so that only a later flip produces a report and a color
     * change that keeps the class produces none.
     */
    private boolean mLastReportedDark;

    /**
     * DECSET 2026 - synchronized output, as in kitty, iTerm2 and Contour. While the mode is set the
     * screen the client sees is the one from before the mode was set: the emulator keeps parsing,
     * but no screen update is delivered, so a program that repaints in several writes shows one
     * finished frame instead of a half-drawn one.
     */
    private static final int DECSET_BIT_SYNCHRONIZED_UPDATE = 1 << 14;

    /**
     * DECSET 2048 - in-band resize notifications, as in kitty. While the mode is set every resize
     * tells the program its new size in rows, columns and pixels, so it need not race SIGWINCH with
     * a size query.
     */
    private static final int DECSET_BIT_IN_BAND_RESIZE_NOTIFICATIONS = 1 << 15;

    /**
     * DECSET 7727 - dictation marks, a private mode of this terminal. While it is set (together with
     * bracketed paste) the launcher's voice dictation announces itself to the program with OSC 7727
     * marks around its pastes, so the program can tell dictated phrases from typing. The emulator
     * only keeps the bit; the marks are written by the dictation code, see
     * {@link #isDictationMarksEnabled()}.
     */
    private static final int DECSET_BIT_DICTATION_MARKS = 1 << 16;

    /**
     * DECSET 5522 - paste events, as in kitty. While it is set a paste is not typed into the
     * program: it is told with an {@code OSC 5522} paste event which types the clipboard holds,
     * and reads the one it wants, see {@link #sendPasteEvent(List)}.
     */
    private static final int DECSET_BIT_PASTE_EVENTS = 1 << 19;

    /**
     * DECSET 5523 - touch reports, a private mode of this terminal. While it is set every finger on
     * the pane goes to the program as raw pointer events instead of being turned into mouse
     * clicks, scrolling or selection, so a program that draws its own page (a browser) can
     * recognise taps, drags and pinches itself; see {@link #sendTouchEvent}. The view reads it
     * through {@link #isTouchReportsMode()}.
     */
    private static final int DECSET_BIT_TOUCH_REPORTS = 1 << 20;

    /**
     * DECSET 2033 - visibility reports, the convention Ghostty, kitty and foot share. While it is
     * set the program hears {@code CSI ? 999 ; 1 n} (potentially visible) or {@code ; 2 n} (not
     * visible) when it is enabled and whenever {@link #onVisibilityChanged(boolean)} flips the
     * answer; {@code CSI ? 998 n} asks for it once, mode or not.
     */
    private static final int DECSET_BIT_VISIBILITY_REPORTS = 1 << 21;

    /** {@link #sendTouchEvent} kinds: a pointer went down, moved, went up, or was cancelled. */
    public static final int TOUCH_DOWN = 0;
    public static final int TOUCH_MOVE = 1;
    public static final int TOUCH_UP = 2;
    public static final int TOUCH_CANCEL = 3;

    /**
     * How long a synchronized update may hold the screen. The hold is a promise the program has to
     * keep, and a program that dies, blocks or simply forgets between "begin" and "end" would
     * otherwise freeze the pane for good; after this long the held frame is delivered and the mode
     * is treated as ended, which is the bounded hold kitty applies for the same reason. A second, as
     * in Ghostty: a frame carrying a picture over a slow link (terminal-browser over SSH) takes
     * longer than a short hold, and the hold running out paints the gap between frames.
     */
    static final long SYNCHRONIZED_UPDATE_TIMEOUT_MILLIS = 1000;

    /** Overridable so tests need not sleep for {@link #SYNCHRONIZED_UPDATE_TIMEOUT_MILLIS}. */
    private long mSynchronizedUpdateTimeoutMillis = SYNCHRONIZED_UPDATE_TIMEOUT_MILLIS;

    /** Wall-clock time at which the current synchronized update stops holding the screen. */
    private long mSynchronizedUpdateDeadline;

    /**
     * The directory the shell last reported with OSC 7, or null if it never did. Only a
     * {@code file://} URI for this machine is accepted, and its path is percent-decoded.
     */
    private String mReportedWorkingDirectory;

    private String mTitle;

    private final Stack<String> mTitleStack = new Stack<>();

    /**
     * The cursor position. Between (0,0) and (mRows-1, mColumns-1).
     */
    private int mCursorRow, mCursorCol;

    /**
     * The number of character rows and columns in the terminal screen.
     */
    public int mRows, mColumns;

    /** Size of a terminal cell in pixels. */
    private int mCellWidthPixels, mCellHeightPixels;

    /** The number of terminal transcript rows that can be scrolled back to. */
    public static final int TERMINAL_TRANSCRIPT_ROWS_MIN = 100;

    public static final int TERMINAL_TRANSCRIPT_ROWS_MAX = 50000;

    public static final int DEFAULT_TERMINAL_TRANSCRIPT_ROWS = 2000;

    /* The supported terminal cursor styles. */
    public static final int TERMINAL_CURSOR_STYLE_BLOCK = 0;

    public static final int TERMINAL_CURSOR_STYLE_UNDERLINE = 1;

    public static final int TERMINAL_CURSOR_STYLE_BAR = 2;

    public static final int DEFAULT_TERMINAL_CURSOR_STYLE = TERMINAL_CURSOR_STYLE_BLOCK;

    public static final Integer[] TERMINAL_CURSOR_STYLES_LIST = new Integer[] { TERMINAL_CURSOR_STYLE_BLOCK, TERMINAL_CURSOR_STYLE_UNDERLINE, TERMINAL_CURSOR_STYLE_BAR };

    /**
     * The terminal cursor styles.
     */
    private int mCursorStyle = DEFAULT_TERMINAL_CURSOR_STYLE;
    /** The shape the user set, as last taken. */
    private int mUserCursorStyle = DEFAULT_TERMINAL_CURSOR_STYLE;

    /** One kitty-protocol cursor. Coordinates are fixed screen cells, zero based. */
    public static final class ExtraCursor {
        public final int row;
        public final int col;
        /** 1 block, 2 bar, 3 underline, 29 follow the main cursor. */
        public final int shape;

        ExtraCursor(int row, int col, int shape) {
            this.row = row;
            this.col = col;
            this.shape = shape;
        }
    }

    /** Kitty dynamic color: 0 unset, 1 special/reverse, 2 RGB, 5 palette index. */
    public static final class ExtraCursorColor {
        public int type;
        public int value;
    }

    private final LinkedHashMap<Integer, ExtraCursor> mExtraCursors = new LinkedHashMap<>();
    private ExtraCursor[] mExtraCursorSnapshot = new ExtraCursor[0];
    private final ExtraCursorColor mExtraCursorTextColor = new ExtraCursorColor();
    private final ExtraCursorColor mExtraCursorColor = new ExtraCursorColor();

    /**
     * The normal screen buffer. Stores the characters that appear on the screen of the emulated terminal.
     */
    private final TerminalBuffer mMainBuffer;

    /**
     * The alternate screen buffer, exactly as large as the display and contains no additional saved lines (so that when
     * the alternate screen buffer is active, you cannot scroll back to view saved lines).
     * <p>
     * See http://www.xfree86.org/current/ctlseqs.html#The%20Alternate%20Screen%20Buffer
     */
    final TerminalBuffer mAltBuffer;

    /** @see #setClipboardCleanupEnabled(boolean) */
    private boolean mClipboardCleanupEnabled = true;

    /**
     * The current screen buffer, pointing at either {@link #mMainBuffer} or {@link #mAltBuffer}.
     */
    private TerminalBuffer mScreen;

    /**
     * The terminal session this emulator is bound to.
     */
    private final TerminalOutput mSession;

    private final KittyGraphicsProtocol mKittyGraphics;

    /** Desktop notifications a program asked for with {@code OSC 99}. */
    private final KittyNotifications mKittyNotifications = new KittyNotifications();

    /** The extended clipboard a program drives with {@code OSC 5522}; shares the OSC 52 callbacks. */
    private final KittyClipboard mKittyClipboard = new KittyClipboard();

    private final KittyClipboard.Handler mKittyClipboardHandler = new KittyClipboard.Handler() {
        @Override
        public void read(boolean pasted, KittyClipboard.ReadCallback callback) {
            mSession.onReadClipboard(pasted, callback);
        }

        @Override
        public void writeText(String text) {
            mSession.onCopyTextToClipboard(text);
        }

        @Override
        public void writeData(Map<String, byte[]> images, String text) {
            mSession.onWriteClipboard(images, text);
        }

        @Override
        public void write(String escapeSequence) {
            mSession.write(escapeSequence);
        }
    };

    /**
     * The text of the last {@code OSC 66} block written, or null when the last thing written was
     * ordinary text. REP repeats a block just as it repeats a character.
     */
    private String mLastTextBlockText;

    /** The packed size record of {@link #mLastTextBlockText}. */
    private int mLastTextBlockRecord;

    /**
     * What a finished {@code OSC 99} request does: the whole notification goes to the client, and
     * the answer to a query goes back down the pty to the program that asked.
     */
    private final KittyNotifications.Handler mKittyNotificationHandler = new KittyNotifications.Handler() {

        @Override
        public void show(KittyNotification notification) {
            mSession.onKittyNotification(notification);
        }

        @Override
        public void close(String id) {
            mSession.onKittyNotificationClose(id);
        }

        @Override
        public void write(String escapeSequence) {
            mSession.write(escapeSequence);
        }
    };

    /**
     * The mouse pointer shape a program asked for with {@code OSC 22}, or null when it wants the
     * terminal's own. The names are the CSS/X11 ones — {@code text}, {@code pointer},
     * {@code wait}, {@code crosshair} and the rest.
     */
    private String mPointerShape;

    /** Shapes set aside by {@code OSC 22 ; >}, newest last, so a program can put one back. */
    private final ArrayList<String> mPointerShapeStack = new ArrayList<>();

    /** See {@link #getKittyPlacementGeneration()}. */
    private long mKittyPlacementGeneration;

    TerminalSessionClient mClient;

    /**
     * Keeps track of the current argument of the current escape sequence. Ranges from 0 to MAX_ESCAPE_PARAMETERS-1.
     */
    private int mArgIndex;

    /**
     * Holds the arguments of the current escape sequence.
     */
    private final int[] mArgs = new int[MAX_ESCAPE_PARAMETERS];
    /** Holds the bit flags which arguments are sub parameters (after a colon) - bit N is set if <code>mArgs[N]</code> is a sub parameter. */
    private int mArgsSubParamsBitSet = 0;

    /**
     * Holds OSC and device control arguments, which can be strings.
     */
    private final StringBuilder mOSCOrDeviceControlArgs = new StringBuilder();

    /**
     * True if the current escape sequence should continue, false if the current escape sequence should be terminated.
     * Used when parsing a single character.
     */
    private boolean mContinueSequence;

    /**
     * The current state of the escape sequence state machine. One of the ESC_* constants.
     */
    private int mEscapeState;

    private boolean ESC_P_escape = false;

    private boolean ESC_P_sixel = false;

    /** Draws the sixel being received; holds a picture only while {@link #ESC_P_sixel} is set. */
    private final SixelReader mSixelReader = new SixelReader();

    private int mOscStringMaxLength = MAX_STRING_SEQUENCE_LENGTH;
    private int mCsiSequenceLength;
    private int mApcSequenceLength;

    /** True while the current APC started with 'G' — kitty graphics, with its own bounds. */
    private boolean mApcKitty;

    /** True once a kitty APC chose the buffered path, so a ';' in its payload stays payload. */
    private boolean mApcKittyBuffered;
    private int mDcsSequenceLength;
    private int mDcsSequenceMaxLength = MAX_STRING_SEQUENCE_LENGTH;
    private boolean mIgnoreCrLfForOsc = false;
    private ITermImage mITermImage;

    private final SavedScreenState mSavedStateMain = new SavedScreenState();

    private final SavedScreenState mSavedStateAlt = new SavedScreenState();

    /**
     * http://www.vt100.net/docs/vt102-ug/table5-15.html
     */
    private boolean mUseLineDrawingG0, mUseLineDrawingG1, mUseLineDrawingUsesG0 = true;

    /**
     * @see TerminalEmulator#mapDecSetBitToInternalBit(int)
     */
    private int mCurrentDecSetFlags, mSavedDecSetFlags;

    /**
     * If insert mode (as opposed to replace mode) is active. In insert mode new characters are inserted, pushing
     * existing text to the right. Characters moved past the right margin are lost.
     */
    private boolean mInsertMode;

    /**
     * An array of tab stops. mTabStop[i] is true if there is a tab stop set for column i.
     */
    private boolean[] mTabStop;

    /**
     * Top margin of screen for scrolling ranges from 0 to mRows-2. Bottom margin ranges from mTopMargin + 2 to mRows
     * (Defines the first row after the scrolling region). Left/right margin in [0, mColumns].
     */
    private int mTopMargin, mBottomMargin, mLeftMargin, mRightMargin;

    /**
     * If the next character to be emitted will be automatically wrapped to the next line. Used to disambiguate the case
     * where the cursor is positioned on the last column (mColumns-1). When standing there, a written character will be
     * output in the last column, the cursor not moving but this flag will be set. When outputting another character
     * this will move to the next line.
     */
    private boolean mAboutToAutoWrap;

    /**
     * The cell a change of width left the cursor on while the wrap was held back and the row got
     * room after it, or -1. See {@link #stepPastFilledRow}.
     */
    private int mFilledRowCursorCol = -1, mFilledRowCursorRow = -1;

    /**
     * If the cursor blinking is enabled. It requires cursor itself to be enabled, which is controlled
     * byt whether {@link #DECSET_BIT_CURSOR_ENABLED} bit is set or not.
     */
    private boolean mCursorBlinkingEnabled;

    /**
     * If currently cursor should be in a visible state or not if {@link #mCursorBlinkingEnabled}
     * is {@code true}.
     */
    private boolean mCursorBlinkState;

    /**
     * Current foreground, background and underline colors. Can either be a color index in [0,259] or a truecolor (24-bit) value.
     * For a 24-bit value the top byte (0xff000000) is set.
     *
     * @see TextStyle
     */
    int mForeColor, mBackColor, mUnderlineColor;

    /** Current {@link TextStyle} effect. */
    int mEffect;

    /**
     * The current underline style, one of the {@code TextStyle.UNDERLINE_STYLE_*} values. Kept beside
     * {@link #mEffect} because it is a field rather than a flag, but always consistent with
     * {@link TextStyle#CHARACTER_ATTRIBUTE_UNDERLINE}: the attribute is set exactly when this is not
     * {@link TextStyle#UNDERLINE_STYLE_NONE}.
     */
    int mUnderlineStyle;

    /** The OSC 8 link that text is currently part of, or {@link TerminalHyperlinks#NO_LINK}. */
    private int mCurrentHyperlinkId = TerminalHyperlinks.NO_LINK;

    /** No command has finished, or the shell reported no usable status. See {@link #getLastCommandExitCode()}. */
    public static final int COMMAND_EXIT_CODE_UNKNOWN = -1;

    private int mLastCommandExitCode = COMMAND_EXIT_CODE_UNKNOWN;

    /** No progress reported (OSC 9;4;0). */
    public static final int PROGRESS_STATE_NONE = 0;
    /** Determinate progress, {@link #getProgressValue()} in 0-100 (OSC 9;4;1). */
    public static final int PROGRESS_STATE_NORMAL = 1;
    /** Determinate progress that has hit an error (OSC 9;4;2). */
    public static final int PROGRESS_STATE_ERROR = 2;
    /** Working, no percentage (OSC 9;4;3). */
    public static final int PROGRESS_STATE_INDETERMINATE = 3;
    /** Determinate progress, paused (OSC 9;4;4). */
    public static final int PROGRESS_STATE_PAUSED = 4;

    /**
     * The ConEmu/Windows Terminal progress report ({@code OSC 9 ; 4 ; state ; percent ST}): what a
     * long-running command says about how far along it is, so the window it runs in can show a
     * progress ring rather than guess from output.
     */
    private int mProgressState = PROGRESS_STATE_NONE;
    private int mProgressValue;

    /** Whether any OSC 133 mark has been seen, which is how the app knows shell integration is set up. */
    private boolean mShellIntegrationSeen;
    /** True between OSC 133;C (command output) and OSC 133;D/prompt return. */
    private boolean mShellIntegrationCommandRunning;
    /** Commands that ended (OSC 133;D) and prompts that began (OSC 133;A) since this terminal began. */
    private int mCommandsEnded, mPromptsBegun;
    /** How many commands the shell said it started, and how many of those it said ended. */
    private int mCommandsStarted;
    private int mCommandsFinished;
    private long mCommandFinishedMs;
    private boolean mCommandTypedInto;

    /**
     * The kitty keyboard protocol state of one screen: its active flags and its mode stack.
     * <p>
     * The main and alternate screens keep separate stacks, as the protocol requires: an editor can then
     * change the mode on the alternate screen without knowing or disturbing what the shell set on the
     * main one.
     * </p>
     */
    private static final class KeyboardModes {

        /** Bounded so that a program cannot push its way through the session's memory. */
        static final int MAX_DEPTH = 16;

        int flags;

        final int[] stack = new int[MAX_DEPTH];

        int depth;

        void push(int newFlags) {
            if (depth == MAX_DEPTH) {
                // Evict the oldest entry, as the specification prescribes for a full stack.
                System.arraycopy(stack, 1, stack, 0, MAX_DEPTH - 1);
                depth--;
            }
            stack[depth++] = flags;
            flags = newFlags;
        }

        void pop(int count) {
            for (int i = 0; i < count; i++) {
                if (depth == 0) {
                    // Popping an empty stack resets the flags rather than being an error.
                    flags = 0;
                    return;
                }
                flags = stack[--depth];
            }
        }

        void reset() {
            flags = 0;
            depth = 0;
        }
    }

    private final KeyboardModes mKeyboardModesMain = new KeyboardModes();

    private final KeyboardModes mKeyboardModesAlt = new KeyboardModes();

    private KeyboardModes keyboardModes() {
        return (mScreen == mMainBuffer) ? mKeyboardModesMain : mKeyboardModesAlt;
    }

    /**
     * The kitty keyboard protocol enhancements the program on the current screen has asked for, as a bit
     * set of the {@code KittyKeyEncoder.FLAG_*} values. Zero means legacy key encoding.
     */
    public int getKeyboardFlags() {
        if (mGhostty != null) return mGhosttyKeyboardFlags;
        return keyboardModes().flags;
    }

    /**
     * "CSI = flags ; mode u" - set the keyboard enhancement flags. Mode 1 replaces them, 2 sets the
     * given bits, 3 clears the given bits.
     */
    private void setKeyboardFlags(int flags, int mode) {
        flags &= KittyKeyEncoder.FLAGS_MASK;
        KeyboardModes modes = keyboardModes();
        switch(mode) {
            case 1:
                modes.flags = flags;
                break;
            case 2:
                modes.flags |= flags;
                break;
            case 3:
                modes.flags &= ~flags;
                break;
            default:
                unknownParameter(mode);
                break;
        }
    }

    private final TerminalHyperlinks mHyperlinks = new TerminalHyperlinks();

    /**
     * Lines scrolled off the top: {@code pending} since the view last took them (a scrolled-back
     * view and a selection move up by them), and {@code total} ever, never reset. A kitty graphics
     * placement captures the cursor row when the command arrives but lands after an asynchronous
     * decode; the difference in the total across that gap is how many rows the captured anchor has
     * since moved up. Both buffers share it.
     */
    private final ScrollCount mScrolls = new ScrollCount();

    /**
     * If automatic scrolling of terminal is disabled
     */
    private boolean mAutoScrollDisabled;

    private final boolean mBoldWithBright;

    private byte mUtf8ToFollow, mUtf8Index;

    private final byte[] mUtf8InputBuffer = new byte[4];

    private int mLastEmittedCodePoint = -1;

    private final GraphemeClusterer mGraphemeClusterer = new GraphemeClusterer();
    private int mLastGraphemeRow = -1;
    private int mLastGraphemeColumn = -1;
    private int mLastGraphemeCursorRow = -1;
    private int mLastGraphemeCursorCol = -1;
    private boolean mLastGraphemeAboutToAutoWrap;

    public final TerminalColors mColors = new TerminalColors();

    private static final String LOG_TAG = "TerminalEmulator";

    private int cellW = 12, cellH = 12;

    /** Terminal name and version reported for XTVERSION ("CSI > 0 q"); the app supplies its version at startup. */
    private static String sXtVersionName = "termux-launcher";

    public static void setXtVersion(String appVersionName) {
        sXtVersionName = appVersionName == null || appVersionName.isEmpty()
            ? "termux-launcher" : "termux-launcher(" + appVersionName + ")";
    }

    /**
     * Our XTVERSION name. Ghostty panes answer it with GhosttyCore.XTVERSION_SUFFIX after it, copied
     * into native memory at creation.
     */
    static String xtVersionName() {
        return sXtVersionName;
    }

    public void setCellSize(int w, int h) {
        cellW = w;
        cellH = h;
    }

    /** All rows that ever scrolled off, on either screen and with either core. */
    public long scrollEventCount() {
        return mScrolls.total;
    }

    public int getCellWidthPixels() {
        return mCellWidthPixels;
    }

    public int getCellHeightPixels() {
        return mCellHeightPixels;
    }

    public int getRows() {
        return mRows;
    }

    public int getColumns() {
        return mColumns;
    }

    private boolean isDecsetInternalBitSet(int bit) {
        return (mCurrentDecSetFlags & bit) != 0;
    }

    private void setDecsetinternalBit(int internalBit, boolean set) {
        if (set) {
            // The mouse tracking modes are mutually exclusive.
            if ((internalBit & DECSET_BITS_MOUSE_TRACKING) != 0) {
                mCurrentDecSetFlags &= ~DECSET_BITS_MOUSE_TRACKING;
            }
            mCurrentDecSetFlags |= internalBit;
        } else {
            mCurrentDecSetFlags &= ~internalBit;
        }
    }

    static int mapDecSetBitToInternalBit(int decsetBit) {
        switch(decsetBit) {
            case 1:
                return DECSET_BIT_APPLICATION_CURSOR_KEYS;
            case 5:
                return DECSET_BIT_REVERSE_VIDEO;
            case 6:
                return DECSET_BIT_ORIGIN_MODE;
            case 7:
                return DECSET_BIT_AUTOWRAP;
            case 25:
                return DECSET_BIT_CURSOR_ENABLED;
            case 66:
                return DECSET_BIT_APPLICATION_KEYPAD;
            case 69:
                return DECSET_BIT_LEFTRIGHT_MARGIN_MODE;
            case 1000:
                return DECSET_BIT_MOUSE_TRACKING_PRESS_RELEASE;
            case 1002:
                return DECSET_BIT_MOUSE_TRACKING_BUTTON_EVENT;
            case 1003:
                return DECSET_BIT_MOUSE_TRACKING_ANY_EVENT;
            case 1004:
                return DECSET_BIT_SEND_FOCUS_EVENTS;
            case 1006:
                return DECSET_BIT_MOUSE_PROTOCOL_SGR;
            case 1016:
                return DECSET_BIT_MOUSE_PROTOCOL_SGR_PIXELS;
            case 2004:
                return DECSET_BIT_BRACKETED_PASTE_MODE;
            case 2026:
                return DECSET_BIT_SYNCHRONIZED_UPDATE;
            case 2031:
                return DECSET_BIT_COLOR_PREFERENCE_NOTIFICATIONS;
            case 2048:
                return DECSET_BIT_IN_BAND_RESIZE_NOTIFICATIONS;
            case 2033:
                return DECSET_BIT_VISIBILITY_REPORTS;
            case 7727:
                return DECSET_BIT_DICTATION_MARKS;
            case 5522:
                return DECSET_BIT_PASTE_EVENTS;
            case 5523:
                return DECSET_BIT_TOUCH_REPORTS;
            default:
                return -1;
        }
    }

    public TerminalEmulator(TerminalOutput session, boolean boldWithBright, int columns, int rows, int cellWidthPixels, int cellHeightPixels, Integer transcriptRows, TerminalSessionClient client) {
        mSession = session;
        mScreen = mMainBuffer = new TerminalBuffer(columns, getTerminalTranscriptRows(transcriptRows), rows);
        mAltBuffer = new TerminalBuffer(columns, rows, rows);
        mMainBuffer.setScrollCount(mScrolls, false);
        mAltBuffer.setScrollCount(mScrolls, true);
        mClient = client;
        mBoldWithBright = boldWithBright;
        mRows = rows;
        mColumns = columns;
        mCellWidthPixels = cellWidthPixels;
        mCellHeightPixels = cellHeightPixels;
        mTabStop = new boolean[mColumns];
        mKittyGraphics = new KittyGraphicsProtocol(this, session);
        TerminalBuffer.UnreachableImageListener collected = this::onKittyCellsCollected;
        mMainBuffer.setUnreachableImageListener(collected);
        mAltBuffer.setUnreachableImageListener(collected);
        reset();
    }

    public void updateTerminalSessionClient(TerminalSessionClient client) {
        mClient = client;
        setCursorStyle();
        setCursorBlinkState(true);
    }

    /**
     * The Java buffer on screen: the Java parser's own, and where Java-only features (sixel, text
     * sizing, kitty placements, extra cursors) live. Readers of rows, text and scroll position use
     * {@link #getContent()}, which serves both cores.
     */
    public TerminalBuffer getScreen() {
        return mScreen;
    }

    /** What this pane shows and holds, row by row, whichever core parses its output. */
    public TerminalContent getContent() {
        GhosttyContent ghostty = mGhosttyContent;
        return ghostty != null ? ghostty : mScreen;
    }

    public boolean isAlternateBufferActive() {
        return mScreen == mAltBuffer;
    }

    private int getTerminalTranscriptRows(Integer transcriptRows) {
        if (transcriptRows == null || transcriptRows < TERMINAL_TRANSCRIPT_ROWS_MIN || transcriptRows > TERMINAL_TRANSCRIPT_ROWS_MAX)
            return DEFAULT_TERMINAL_TRANSCRIPT_ROWS;
        else
            return transcriptRows;
    }

    /**
     * @param mouseButton one of the MOUSE_* constants of this class.
     */
    public void sendMouseEvent(int mouseButton, int column, int row, boolean pressed) {
        sendMouseEvent(mouseButton, column, row, pressed, 0);
    }

    /**
     * @param mouseButton one of the MOUSE_* constants of this class.
     * @param modifiers any of {@link #MOUSE_MODIFIER_SHIFT}, {@link #MOUSE_MODIFIER_ALT} and
     *                  {@link #MOUSE_MODIFIER_CTRL}, which xterm adds to the button code of press,
     *                  release and motion alike.
     */
    public void sendMouseEvent(int mouseButton, int column, int row, boolean pressed, int modifiers) {
        // Without a pixel position, a program that asked for pixels gets the cell's top-left one.
        column = Math.max(1, Math.min(mColumns, column));
        row = Math.max(1, Math.min(mRows, row));
        sendMouseEvent(mouseButton, column, row, (column - 1) * mCellWidthPixels,
            (row - 1) * mCellHeightPixels, pressed, modifiers);
    }

    /**
     * Report a mouse event at a cell and at the pixel inside it. The pixel is only used while
     * SGR-Pixels (DECSET 1016) is on, and is clamped to the text area there.
     *
     * @param column the 1-based cell column, clamped to the screen.
     * @param row the 1-based cell row, clamped to the screen.
     * @param pixelX the 0-based pixel from the left of the text area, in the cell size the program
     *               is told ({@link #getCellWidthPixels()}), so that {@code pixelX / cell width}
     *               is {@code column - 1}. It goes out 1-based, as xterm sends it.
     * @param pixelY the same from the top of the text area.
     */
    public void sendMouseEvent(int mouseButton, int column, int row, int pixelX, int pixelY, boolean pressed, int modifiers) {
        if (usesLibraryInputEncoders() && sendLibraryMouse(mouseButton, pixelX, pixelY, pressed, modifiers)) return;
        modifiers &= MOUSE_MODIFIER_SHIFT | MOUSE_MODIFIER_ALT | MOUSE_MODIFIER_CTRL;
        if (column < 1)
            column = 1;
        if (column > mColumns)
            column = mColumns;
        if (row < 1)
            row = 1;
        if (row > mRows)
            row = mRows;
        if (mouseButton == MOUSE_LEFT_BUTTON_MOVED && !isMouseTrackingMotionActive()) {
            // Do not send tracking.
        } else if (mouseButton == MOUSE_MOVED_NO_BUTTON && !isMouseTrackingAnyEventActive()) {
            // Motion with no button held is only for any-event tracking.
        } else if (isMousePixelPositionActive()) {
            pixelX = Math.max(0, Math.min(mColumns * mCellWidthPixels - 1, pixelX));
            pixelY = Math.max(0, Math.min(mRows * mCellHeightPixels - 1, pixelY));
            mSession.write(String.format(Locale.US, "\033[<%d;%d;%d" + (pressed ? 'M' : 'm'),
                mouseButton | modifiers, pixelX + 1, pixelY + 1));
        } else if (isDecsetInternalBitSet(DECSET_BIT_MOUSE_PROTOCOL_SGR)) {
            mSession.write(String.format("\033[<%d;%d;%d" + (pressed ? 'M' : 'm'), mouseButton | modifiers, column, row));
        } else {
            // 3 for release of all buttons.
            mouseButton = (pressed ? mouseButton : 3) | modifiers;
            // Clip to screen, and clip to the limits of 8-bit data.
            boolean out_of_bounds = column > 255 - 32 || row > 255 - 32;
            if (!out_of_bounds) {
                byte[] data = { '\033', '[', 'M', (byte) (32 + mouseButton), (byte) (32 + column), (byte) (32 + row) };
                mSession.write(data, 0, data.length);
            }
        }
    }

    /**
     * Report one pointer of a touch to a program in {@link #isTouchReportsMode()} as
     * {@code CSI < kind ; pointer ; x ; y ; time t}. Nothing is sent while the mode is not set.
     *
     * @param kind one of {@link #TOUCH_DOWN}, {@link #TOUCH_MOVE}, {@link #TOUCH_UP} and
     *             {@link #TOUCH_CANCEL}.
     * @param pointerId the pointer's id, which stays the same from its down to its up.
     * @param pixelX the 0-based pixel from the left of the text area, in the cell size the program
     *               is told, as {@link #sendMouseEvent(int, int, int, int, int, boolean, int)} takes
     *               it. It is clamped to the text area and goes out 1-based, as SGR-Pixels does.
     * @param pixelY the same from the top of the text area.
     * @param timeMillis when the pointer was there, in any monotonic millisecond clock; it goes out
     *                   masked to 31 bits, so the program only compares times with each other.
     */
    public void sendTouchEvent(int kind, int pointerId, int pixelX, int pixelY, long timeMillis) {
        if (!isTouchReportsMode()) return;
        pixelX = Math.max(0, Math.min(mColumns * mCellWidthPixels - 1, pixelX));
        pixelY = Math.max(0, Math.min(mRows * mCellHeightPixels - 1, pixelY));
        mSession.write(String.format(Locale.US, "\033[<%d;%d;%d;%d;%dt", kind, pointerId,
            pixelX + 1, pixelY + 1, timeMillis & 0x7fffffffL));
    }

    public void resize(int columns, int rows, int cellWidthPixels, int cellHeightPixels) {
        // Output the Ghostty core has parsed but not yet mirrored belongs to the old size.
        flushBatchedOutput();
        boolean cellSizeChanged = mCellWidthPixels != cellWidthPixels || mCellHeightPixels != cellHeightPixels;
        this.mCellWidthPixels = cellWidthPixels;
        this.mCellHeightPixels = cellHeightPixels;

        if (mRows == rows && mColumns == columns) {
            // A font size change moves the pixel size without moving the grid, and mode 2048 reports
            // pixels too, so it is still a resize as far as the program is concerned.
            if (cellSizeChanged) {
                endSynchronizedUpdateForResize();
                sendInBandResizeReport();
                resizeGhostty();
            }
            return;
        } else if (columns < 2 || rows < 2) {
            throw new IllegalArgumentException("rows=" + rows + ", columns=" + columns);
        }
        if (mRows != rows) {
            mRows = rows;
            mTopMargin = 0;
            mBottomMargin = mRows;
        }
        if (mColumns != columns) {
            int oldColumns = mColumns;
            mColumns = columns;
            boolean[] oldTabStop = mTabStop;
            mTabStop = new boolean[mColumns];
            setDefaultTabStops();
            int toTransfer = Math.min(oldColumns, columns);
            System.arraycopy(oldTabStop, 0, mTabStop, 0, toTransfer);
            mLeftMargin = 0;
            mRightMargin = mColumns;
        }
        endSynchronizedUpdateForResize();
        resizeScreen();
        // A Ghostty pane's history stays in the library; rows the Java reflow pushed above the
        // screen are not history, and its screen is rewritten from Ghostty's reflow below.
        if (mGhostty != null) mMainBuffer.clearTranscript();
        sendInBandResizeReport();
        resizeGhostty();
    }

    /**
     * The Ghostty core reflows on its own, screen and history alike; its screen then replaces the
     * one the Java buffer reflowed, and history rows read before the resize are read again. Ghostty
     * sends its own size report (mode 2048).
     */
    private void resizeGhostty() {
        if (mGhostty == null) return;
        try {
            mGhostty.setHistoryLimit(GhosttyCore.historyLimit(mMainBuffer.mTotalRows, mColumns));
            mGhostty.resize(mColumns, mRows, mCellWidthPixels, mCellHeightPixels);
            mGhosttyContent.forgetHistory();
            applyGhosttyState();
        } catch (RuntimeException e) {
            ghosttyFailed(e);
        }
    }

    /**
     * A resize ends an open synchronized update (mode 2026) and lets the screen draw, as kitty and
     * Ghostty do: the frame the program was holding was drawn for the old size, and its repaint
     * for the new one must not wait out the hold's timeout behind it.
     */
    private void endSynchronizedUpdateForResize() {
        if (!isDecsetInternalBitSet(DECSET_BIT_SYNCHRONIZED_UPDATE)) return;
        setDecsetinternalBit(DECSET_BIT_SYNCHRONIZED_UPDATE, false);
        mSynchronizedUpdateDeadline = 0;
        mKittyGraphics.synchronizedHoldEnded();
    }

    /**
     * Where {@link #resize} to {@code rows} rows, at the same columns, would move the rows now on
     * screen: how many rows down each surviving row lands (negative is up), before any resize has
     * happened. 0 when the row count does not change, and 0 on the alternate screen, which
     * resizes in place, top-anchored ({@link TerminalBuffer#resizeWithoutRewrap}).
     *
     * @see TerminalBuffer#predictRowsOnlyResizeShift
     */
    public int predictRowsOnlyResizeShift(int rows) {
        if (rows == mRows || rows < 2 || mScreen == mAltBuffer) return 0;
        // The Ghostty core settles the resize, so it predicts it too.
        if (mGhosttyContent != null)
            return GhosttyContent.rowsOnlyResizeShift(rows - mRows, mGhosttyContent.historyRows(),
                mCursorRow, mRows, mScreen.blankRowsAtBottomBelow(mCursorRow));
        return mScreen.predictRowsOnlyResizeShift(rows, mCursorRow);
    }

    /**
     * Tell the program its new size, if it asked for that with mode 2048: "CSI 48 ; rows ; columns ;
     * height ; width t", where the two pixel figures are those of the whole text area, the same ones
     * XTWINOPS 14 reports.
     */
    private void sendInBandResizeReport() {
        if (!isDecsetInternalBitSet(DECSET_BIT_IN_BAND_RESIZE_NOTIFICATIONS))
            return;
        mSession.write(String.format(Locale.US, "\033[48;%d;%d;%d;%dt",
            mRows, mColumns, mRows * mCellHeightPixels, mColumns * mCellWidthPixels));
    }

    /**
     * Whether a synchronized update (mode 2026) is holding screen updates back from the client right
     * now. A hold whose timeout has passed ends here, so the caller that asks is also the one that
     * unfreezes the screen — there is no separate expiry path to keep in step with this one. The
     * kitty graphics window that rides on the hold ends with it, on the same answer, unless a picture
     * is still arriving (see {@link KittyGraphicsProtocol#synchronizedHoldEnded}).
     */
    public boolean isScreenUpdateHeld() {
        if (!isDecsetInternalBitSet(DECSET_BIT_SYNCHRONIZED_UPDATE)) {
            mKittyGraphics.synchronizedHoldEnded();
            return false;
        }
        if (System.currentTimeMillis() >= mSynchronizedUpdateDeadline) {
            setDecsetinternalBit(DECSET_BIT_SYNCHRONIZED_UPDATE, false);
            mSynchronizedUpdateDeadline = 0;
            mKittyGraphics.synchronizedHoldEnded();
            endGhosttyHold();
            return false;
        }
        return true;
    }

    /**
     * Milliseconds until the current hold ends by itself, for a client that wants to wake up then.
     * Zero when nothing is held.
     */
    public long screenUpdateHoldRemainingMillis() {
        if (!isScreenUpdateHeld())
            return 0;
        return Math.max(0, mSynchronizedUpdateDeadline - System.currentTimeMillis());
    }

    /** Visible for tests, which must not sleep out a real one-second hold. */
    void setSynchronizedUpdateTimeoutMillisForTests(long timeoutMillis) {
        mSynchronizedUpdateTimeoutMillis = timeoutMillis;
    }

    /**
     * The directory the shell last reported with OSC 7, or null if it never did. The launcher opens
     * a new pane here rather than reading /proc, which only ever knew the shell's own directory and
     * not, for instance, where an ssh session or a subshell had got to.
     */
    public String getReportedWorkingDirectory() {
        return mReportedWorkingDirectory;
    }

    /**
     * Take the directory from an OSC 7 "file://host/path" report. Anything else — another scheme,
     * another machine's host, an undecodable path — leaves the remembered directory alone, since a
     * pane opening in the wrong place is worse than one opening in the default place.
     */
    private void setReportedWorkingDirectory(String uri) {
        if (uri == null || uri.isEmpty()) {
            mReportedWorkingDirectory = null;
            return;
        }
        if (!uri.regionMatches(true, 0, "file://", 0, 7)) {
            Logger.logWarn(mClient, LOG_TAG, "Ignoring OSC 7 with a non-file URI");
            return;
        }
        String hostAndPath = uri.substring(7);
        int pathStart = hostAndPath.indexOf('/');
        if (pathStart < 0) {
            Logger.logWarn(mClient, LOG_TAG, "Ignoring OSC 7 without a path");
            return;
        }
        String host = hostAndPath.substring(0, pathStart);
        if (!(host.isEmpty() || host.equalsIgnoreCase("localhost"))) {
            // A remote shell's directory does not exist on this device.
            Logger.logWarn(mClient, LOG_TAG, "Ignoring OSC 7 for another host");
            return;
        }
        String path = percentDecode(hostAndPath.substring(pathStart));
        if (path != null && !path.isEmpty())
            mReportedWorkingDirectory = path;
    }

    /**
     * Take the directory from an OSC 9;9 report: a plain path, which some shells put in double
     * quotes. Only an absolute path is a place a pane can open in.
     */
    private void setReportedWorkingDirectoryFromPath(String path) {
        if (path.length() > 1 && path.charAt(0) == '"' && path.charAt(path.length() - 1) == '"')
            path = path.substring(1, path.length() - 1);
        if (path.startsWith("/")) mReportedWorkingDirectory = path;
    }

    /** Whether an OSC 9 payload opens with one of ConEmu's report numbers, 1 to 12. */
    static boolean isConEmuReport(String parameter) {
        int end = parameter.indexOf(';');
        String number = end < 0 ? parameter : parameter.substring(0, end);
        if (number.isEmpty() || number.length() > 2) return false;
        for (int i = 0; i < number.length(); i++) {
            char c = number.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        if (number.charAt(0) == '0') return false;
        return Integer.parseInt(number) <= 12;
    }

    /**
     * Percent-decode a URI path into a file path. Unlike URLDecoder this leaves "+" alone, which in
     * a path is a plus sign and not a space, and it rejects a malformed escape rather than guessing.
     */
    private static String percentDecode(String path) {
        if (path.indexOf('%') < 0)
            return path;
        ByteArrayOutputStream decoded = new ByteArrayOutputStream(path.length());
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            if (c == '%') {
                if (i + 2 >= path.length())
                    return null;
                int hi = Character.digit(path.charAt(i + 1), 16);
                int lo = Character.digit(path.charAt(i + 2), 16);
                if (hi < 0 || lo < 0)
                    return null;
                decoded.write((hi << 4) | lo);
                i += 2;
            } else if (c < 0x80) {
                decoded.write(c);
            } else {
                // Already-literal non-ASCII, kept whole so a surrogate pair survives the round trip.
                int codePoint = path.codePointAt(i);
                byte[] utf8 = new String(Character.toChars(codePoint)).getBytes(StandardCharsets.UTF_8);
                decoded.write(utf8, 0, utf8.length);
                i += Character.charCount(codePoint) - 1;
            }
        }
        return new String(decoded.toByteArray(), StandardCharsets.UTF_8);
    }

    private void resizeScreen() {
        final int[] cursor = { mCursorCol, mCursorRow };
        final boolean onFilledRow = mAboutToAutoWrap
            && (mCursorCol == mScreen.mColumns - 1
                || (mCursorCol == mFilledRowCursorCol && mCursorRow == mFilledRowCursorRow));
        final boolean keptCursorRow;
        if (mScreen == mAltBuffer) {
            // In place, as kitty does: the ring below would wrap the alternate screen's rows at
            // its new, smaller total and show them rotated until the program repaints.
            keptCursorRow = mAltBuffer.resizeWithoutRewrap(mColumns, mRows, cursor, getStyle());
        } else {
            keptCursorRow = mScreen.resize(mColumns, mRows, mMainBuffer.mTotalRows, cursor, getStyle(),
                isAlternateBufferActive());
        }
        mCursorCol = cursor[0];
        mCursorRow = cursor[1];
        // The held back wrap was that of the row the cursor was on.
        if (!keptCursorRow) mAboutToAutoWrap = false;
        final boolean hasRoom = onFilledRow && keptCursorRow && mCursorCol < mColumns - 1;
        mFilledRowCursorCol = hasRoom ? mCursorCol : -1;
        mFilledRowCursorRow = hasRoom ? mCursorRow : -1;
        resetGraphemeTracking();
    }

    public int getCursorRow() {
        return mCursorRow;
    }

    public int getCursorCol() {
        return mCursorCol;
    }

    /**
     * Get the terminal cursor style. It will be one of {@link #TERMINAL_CURSOR_STYLES_LIST}
     */
    public int getCursorStyle() {
        return mCursorStyle;
    }

    /**
     * Set the terminal cursor style.
     */
    public void setCursorStyle() {
        Integer cursorStyle = null;
        if (mClient != null)
            cursorStyle = mClient.getTerminalCursorStyle();
        if (cursorStyle == null || !Arrays.asList(TERMINAL_CURSOR_STYLES_LIST).contains(cursorStyle))
            mCursorStyle = DEFAULT_TERMINAL_CURSOR_STYLE;
        else
            mCursorStyle = cursorStyle;
        mUserCursorStyle = mCursorStyle;
        if (mGhostty != null) {
            mGhostty.setDefaultCursorStyle(mUserCursorStyle);
            mGhosttyMainMissedStyle = isAlternateBufferActive();
        }
    }

    /** Whether a program has given the cursor another shape than the user's. */
    public boolean isCursorStyleFromProgram() {
        return mCursorStyle != mUserCursorStyle;
    }

    public boolean isReverseVideo() {
        return isDecsetInternalBitSet(DECSET_BIT_REVERSE_VIDEO);
    }

    public boolean isCursorEnabled() {
        return isDecsetInternalBitSet(DECSET_BIT_CURSOR_ENABLED);
    }

    /** Whether DECSET 2004, bracketed paste, is set. */
    public boolean isBracketedPasteMode() {
        return isDecsetInternalBitSet(DECSET_BIT_BRACKETED_PASTE_MODE);
    }

    /**
     * Whether DECSET 7727, dictation marks, is set. Marks are only worth sending while
     * {@link #isBracketedPasteMode()} holds as well: the paste brackets are what bound a phrase.
     */
    public boolean isDictationMarksEnabled() {
        return isDecsetInternalBitSet(DECSET_BIT_DICTATION_MARKS);
    }

    /**
     * Whether DECSET 5522, paste events, is set: a paste goes to the program as
     * {@link #sendPasteEvent(List)} instead of {@link #paste(String)}, never both.
     */
    public boolean isPasteEventsMode() {
        return isDecsetInternalBitSet(DECSET_BIT_PASTE_EVENTS);
    }

    /**
     * Whether DECSET 5523, touch reports, is set: fingers on the pane go to the program as
     * {@link #sendTouchEvent} reports and the view does nothing else with them.
     */
    public boolean isTouchReportsMode() {
        return isDecsetInternalBitSet(DECSET_BIT_TOUCH_REPORTS);
    }

    /**
     * Tell a program in {@link #isPasteEventsMode()} that the user pasted, offering the clipboard
     * in {@code mimeTypes}. The event carries a single-use password; the program's read that
     * brings it back is answered as the user's paste rather than as a program reading the
     * clipboard on its own.
     */
    /**
     * The view gained or lost keyboard focus (its own, or its window's). A program that asked for
     * focus events (DECSET 1004) hears {@code CSI I} and {@code CSI O}; nothing is written otherwise.
     * Touch handling is untouched: this is not a mouse-tracking mode.
     */
    public void onFocusChanged(boolean focused) {
        boolean library = usesLibraryInputEncoders();
        if (library) flushBatchedOutput();
        if (isDecsetInternalBitSet(DECSET_BIT_SEND_FOCUS_EVENTS)) {
            byte[] bytes = library ? GhosttyCore.encodeFocus(focused) : null;
            if (bytes != null) {
                if (bytes.length > 0) mSession.write(bytes, 0, bytes.length);
            } else {
                mSession.write(focused ? "\033[I" : "\033[O");
            }
        }
    }

    /** Whether the pane can be seen, as last told by {@link #onVisibilityChanged}; true until told. */
    private boolean mViewVisible = true;

    private static String visibilityReport(boolean visible) {
        return visible ? "\033[?999;1n" : "\033[?999;2n";
    }

    /**
     * The pane can or cannot be seen by the user (the view's single answer, shared with kitty
     * animation pause). A program that enabled mode 2033 hears the change; nothing is written for
     * a repeat of the same value or while the mode is off. The state belongs to the host, so a
     * terminal reset keeps it.
     */
    public void onVisibilityChanged(boolean visible) {
        if (mGhostty != null) {
            flushBatchedOutput();
            byte[] report = mGhostty.setVisible(visible);
            mViewVisible = visible;
            if (report != null) mSession.write(report, 0, report.length);
            return;
        }
        boolean changed = visible != mViewVisible;
        mViewVisible = visible;
        if (changed && isDecsetInternalBitSet(DECSET_BIT_VISIBILITY_REPORTS))
            mSession.write(visibilityReport(visible));
    }

    public void sendPasteEvent(List<String> mimeTypes) {
        mKittyClipboard.pasteEvent(mimeTypes, System.currentTimeMillis(), mKittyClipboardHandler);
    }

    public boolean shouldCursorBeVisible() {
        if (!isCursorEnabled())
            return false;
        else
            return mCursorBlinkingEnabled ? mCursorBlinkState : true;
    }

    /** Extra cursors share the main cursor blink phase, but not its DEC visibility flag. */
    public boolean shouldExtraCursorsBeVisible() {
        return mCursorBlinkingEnabled ? mCursorBlinkState : true;
    }

    /** Whether the cursor may blink now: off while the blinker is stopped, and after a program asked for a steady one. */
    public boolean isCursorBlinkingEnabled() {
        return mCursorBlinkingEnabled;
    }

    public void setCursorBlinkingEnabled(boolean cursorBlinkingEnabled) {
        this.mCursorBlinkingEnabled = cursorBlinkingEnabled;
    }

    public void setCursorBlinkState(boolean cursorBlinkState) {
        this.mCursorBlinkState = cursorBlinkState;
    }

    /**
     * Whether copy and paste run through {@link ClipboardCleanup}: copying drops a line's
     * trailing spaces and tabs and any blank lines left at the end, and pasting a single line
     * loses its trailing whitespace and newline so it runs instead of queuing an empty line
     * behind it. An emulator has no preferences access of its own; the app pushes the "Clipboard
     * Cleanup" setting here on every new session and again whenever the preference changes.
     */
    public void setClipboardCleanupEnabled(boolean clipboardCleanupEnabled) {
        mClipboardCleanupEnabled = clipboardCleanupEnabled;
    }

    /** @see #setClipboardCleanupEnabled(boolean) */
    public boolean isClipboardCleanupEnabled() {
        return mClipboardCleanupEnabled;
    }

    public boolean isKeypadApplicationMode() {
        return isDecsetInternalBitSet(DECSET_BIT_APPLICATION_KEYPAD);
    }

    public boolean isCursorKeysApplicationMode() {
        return isDecsetInternalBitSet(DECSET_BIT_APPLICATION_CURSOR_KEYS);
    }

    /**
     * If mouse events are being sent as escape codes to the terminal.
     */
    public boolean isMouseTrackingActive() {
        return isDecsetInternalBitSet(DECSET_BITS_MOUSE_TRACKING);
    }

    /**
     * If motion while a button is held should be reported, i.e. DECSET 1002 or 1003 is set.
     */
    public boolean isMouseTrackingMotionActive() {
        return isDecsetInternalBitSet(DECSET_BIT_MOUSE_TRACKING_BUTTON_EVENT | DECSET_BIT_MOUSE_TRACKING_ANY_EVENT);
    }

    /**
     * If motion with no button held should be reported too, i.e. DECSET 1003 is set; see
     * {@link #MOUSE_MOVED_NO_BUTTON}.
     */
    public boolean isMouseTrackingAnyEventActive() {
        return isDecsetInternalBitSet(DECSET_BIT_MOUSE_TRACKING_ANY_EVENT);
    }

    /**
     * If mouse positions go out in pixels rather than cells (DECSET 1016), so a caller that moves
     * the pointer within a cell has something new to report.
     */
    public boolean isMousePixelPositionActive() {
        return isDecsetInternalBitSet(DECSET_BIT_MOUSE_PROTOCOL_SGR_PIXELS);
    }

    /**
     * Indicates if bold should be shown with bright colors.
     */
    public boolean isBoldWithBright() {
        return mBoldWithBright;
    }

    private void setDefaultTabStops() {
        for (int i = 0; i < mColumns; i++) mTabStop[i] = (i & 7) == 0 && i != 0;
    }

    /**
     * Accept bytes (typically from the pseudo-teletype) and process them.
     *
     * @param buffer a byte array containing the bytes to be processed
     * @param length the number of bytes in the array to process
     */
    public void append(byte[] buffer, int length) {
        appendBatched(buffer, length);
        flushBatchedOutput();
    }

    /**
     * {@link #append}, except that with the Ghostty core the emulator's buffers, cursor and modes
     * catch up only at the next {@link #flushBatchedOutput()}. The session parses a turn of shell
     * output this way and flushes once before telling the client, so the mirror runs once per turn
     * rather than once per read. With the Java core this is {@link #append}.
     */
    void appendBatched(byte[] buffer, int length) {
        if (mGhostty != null) {
            writeGhostty(buffer, length);
            return;
        }
        int startRow = mCursorRow, startCol = mCursorCol;
        appendInternal(buffer, length);
        if (mCursorRow != startRow || mCursorCol != startCol)
            mCursorPositionChangedAtMillis = mClock.nowMillis();
    }

    /**
     * Bring the buffers up to date with output {@link #appendBatched} handed to the Ghostty core.
     * Does nothing with the Java core, or when nothing is waiting.
     */
    public void flushBatchedOutput() {
        if (!mGhosttyPending) return;
        int startRow = mCursorRow, startCol = mCursorCol;
        try {
            applyGhosttyState();
        } catch (RuntimeException e) {
            ghosttyFailed(e);
        }
        if (mCursorRow != startRow || mCursorCol != startCol)
            mCursorPositionChangedAtMillis = mClock.nowMillis();
    }

    private void appendInternal(byte[] buffer, int length) {
        // The app pushes a new palette by resetting the emulator's colors directly rather than
        // through an escape sequence, so a mode 2031 report can fall due between two sequences.
        // Noticing it here costs a flag test per pty read while the mode is off, which it usually is.
        notifyColorPreferenceIfChanged();
        int i = 0;
        while (i < length) {
            // The kitty payload fast path: hand whole runs of plain ASCII to the streaming decoder
            // instead of walking them byte by byte through the UTF-8 and escape machinery. This is
            // what pays for lifting the old 16 KiB APC ceiling — big images get cheaper, not dearer.
            if (mEscapeState == ESC_APC_KITTY_PAYLOAD && mUtf8ToFollow == 0) {
                int start = i;
                while (i < length && buffer[i] >= 32 && buffer[i] != 127) i++;
                if (i > start && !mKittyGraphics.streamFeed(buffer, start, i - start)) {
                    startApcAbsorb();
                }
                if (i >= length) return;
            } else if (ESC_P_sixel && mEscapeState == ESC_P && !ESC_P_escape && mUtf8ToFollow == 0) {
                // A picture's text, up to the escape that ends it, goes to its reader the same way.
                int start = i;
                int end = (int) Math.min(length, (long) i + mDcsSequenceMaxLength - mDcsSequenceLength);
                while (i < end && buffer[i] >= 32) mSixelReader.read(buffer[i++]);
                mDcsSequenceLength += i - start;
                if (i >= length) return;
            }
            processByte(buffer[i++]);
        }
    }

    // Experimental libghostty-vt core, chosen per session with debug.tl.terminal_core=ghostty.
    // Ghostty parses; the screen rows each sync changed are copied into this emulator's buffer, and
    // cursor and mode bits into its fields. History stays in Ghostty: readers reach it through
    // getContent() (GhosttyContent), and the Java transcript stays empty. OSC 8 links, OSC 133
    // prompt marks and exit codes, OSC 9;4 progress, OSC 22 pointer shapes and OSC 9/99/777
    // notifications reach the same state and callbacks as on the Java core (GhosttyCore events).
    // Kitty graphics are Ghostty's, drawn through GhosttyImages. Sixel, iTerm2 images and the fork's
    // own modes (7727, 5523) are not handled in this mode; OSC 66 sized text is written at normal size.

    /** The Ghostty core parsing this session's output, or null for the Java parser. */
    private GhosttyCore mGhostty;
    /** Its rows as readers see them; null exactly when {@link #mGhostty} is. */
    private GhosttyContent mGhosttyContent;
    /** Its kitty images as the renderer asks for them; null exactly when {@link #mGhostty} is. */
    private GhosttyImages mGhosttyImages;
    /** Colours read back from the Ghostty core, reused. */
    private final int[] mGhosttyColors = new int[TextStyle.NUM_INDEXED_COLORS];
    /** The cursor shape Ghostty reported last; only a change made by the program moves ours. */
    private int mGhosttyCursorShape = -1;
    /** The user picked a shape while a full screen program was open; the library told only that screen. */
    private boolean mGhosttyMainMissedStyle;
    /** The OSC 22 pointer shape Ghostty reported last; as with the cursor, only a change moves ours. */
    private int mGhosttyMouseShape = -1;
    /** Gives Ghostty rows this session's OSC 8 link ids; null exactly when {@link #mGhostty} is. */
    private GhosttyLinks mGhosttyLinks;

    /** What a Ghostty event does: the same as the sequence it came from does on the Java core. */
    private final GhosttyCore.EventTarget mGhosttyEvents = new GhosttyCore.EventTarget() {
        @Override
        public void onGhosttyEvent(int kind, int a, int b, String first, String second) {
            switch (kind) {
                case GhosttyNative.EVENT_PROMPT:
                    onGhosttyShellIntegration(a, b);
                    break;
                case GhosttyNative.EVENT_PROGRESS:
                    // As doOscProgress: a negative percentage keeps the last value.
                    setProgress(a, b);
                    break;
                case GhosttyNative.EVENT_NOTIFICATION:
                    // OSC 9 carries no title, which the Java core passes as null.
                    if (second != null && !(second.isEmpty() && (first == null || first.isEmpty())))
                        mSession.onNotification(first == null || first.isEmpty() ? null : first, second);
                    break;
                case GhosttyNative.EVENT_KITTY_NOTIFICATION:
                    if (first != null) mKittyNotifications.handle(first, mKittyNotificationHandler);
                    break;
                case GhosttyNative.EVENT_CLIPBOARD_READ:
                    if (first != null) {
                        boolean pasted = first.startsWith("5522;")
                            && mKittyClipboard.redeemsPasteEvent(first.substring(5), System.currentTimeMillis());
                        mSession.onClipboardReadRequest(new ClipboardReadRequest(mSession, first,
                            (a & 4) != 0, (a & 1) != 0, pasted));
                    }
                    break;
                case GhosttyNative.EVENT_PROGRAM_STATUS:
                    onGhosttyProgramStatus(a, b, first, second);
                    break;
                default:
                    break;
            }
        }
    };

    /** The OSC 7501 records of this terminal; stays empty on the Java core, which never produces them. */
    private final ProgramStatusStore mProgramStatus = new ProgramStatusStore();
    /** Whether the records changed during the delivery turn in progress. */
    private boolean mProgramStatusDirty;
    /** The records that entered blocked, done or error in this turn, by id; the last report of an id wins. */
    private final java.util.LinkedHashMap<String, ProgramStatus> mProgramStatusRaised = new java.util.LinkedHashMap<>();

    /** The OSC 7501 program-status records. Read-only for callers; the emulator is the only writer. */
    public ProgramStatusStore getProgramStatus() {
        return mProgramStatus;
    }

    /**
     * The user came back and pressed a key: finished (done, error) records go, and the session is
     * told once if that changed anything. Called by the app; the emulator never calls it itself.
     */
    public void markProgramStatusSeen() {
        if (mProgramStatus.markSeen()) mSession.onProgramStatusChanged(java.util.Collections.<ProgramStatus>emptyList());
    }

    /** The process ended: working and blocked records go, and the session is told once if that changed anything. */
    void onProgramStatusProcessExit() {
        if (mProgramStatus.onProcessExit()) mSession.onProgramStatusChanged(java.util.Collections.<ProgramStatus>emptyList());
    }

    private void onGhosttyProgramStatus(int a, int b, String first, String second) {
        if (first == null || second == null) return;
        int firstNul = first.indexOf('\0');
        int secondNul = second.indexOf('\0');
        if (firstNul < 0 || secondNul < 0) return;
        String id = first.substring(0, firstNul);
        int state = a & 0xff;
        if (!mProgramStatus.apply(state, (a >> 8) & 0xff, b, id, first.substring(firstNul + 1),
            second.substring(0, secondNul), second.substring(secondNul + 1))) return;
        mProgramStatusDirty = true;
        if (state == ProgramStatusStore.STATE_CLEAR) return;
        ProgramStatus record = mProgramStatus.get(id);
        if (record != null && (record.state == ProgramStatus.State.BLOCKED || record.state == ProgramStatus.State.DONE
            || record.state == ProgramStatus.State.ERROR)) {
            mProgramStatusRaised.put(id, record);
        } else {
            mProgramStatusRaised.remove(id);
        }
    }

    /**
     * Ends one delivery turn: one call to the session however many reports the turn held, with the
     * records that entered blocked, done or error and are still stored (a later clear, prompt or
     * replacement in the same turn takes a record out of it).
     */
    private void flushGhosttyProgramStatus() {
        if (!mProgramStatusDirty) return;
        mProgramStatusDirty = false;
        java.util.List<ProgramStatus> raised = new java.util.ArrayList<>(mProgramStatusRaised.size());
        for (ProgramStatus record : mProgramStatusRaised.values()) {
            if (mProgramStatus.get(record.id) == record) raised.add(record);
        }
        mProgramStatusRaised.clear();
        mSession.onProgramStatusChanged(raised);
    }
    /** The kitty keyboard flags Ghostty holds for the current screen. */
    private int mGhosttyKeyboardFlags;
    /** Set while {@link #applyGhosttyState} runs, so ending a hold from inside it does not sync again. */
    private boolean mGhosttyApplying;
    /** Whether output went to the Ghostty core since the last sync. */
    private boolean mGhosttyPending;

    /**
     * The DEC private mode bits Ghostty answers for, as {Ghostty bit, our bit} pairs. Read live at
     * every sync, held or not, as the Java core's are. Two are not here: cursor visibility (25) is
     * part of the frame a render hold keeps, and synchronized output (2026) is the hold itself; see
     * {@link #applyGhosttyHold}.
     */
    private static final int[][] GHOSTTY_MODE_BITS = {
        {GhosttyNative.MODE_APPLICATION_CURSOR_KEYS, DECSET_BIT_APPLICATION_CURSOR_KEYS},
        {GhosttyNative.MODE_REVERSE_VIDEO, DECSET_BIT_REVERSE_VIDEO},
        {GhosttyNative.MODE_ORIGIN, DECSET_BIT_ORIGIN_MODE},
        {GhosttyNative.MODE_AUTOWRAP, DECSET_BIT_AUTOWRAP},
        {GhosttyNative.MODE_APPLICATION_KEYPAD, DECSET_BIT_APPLICATION_KEYPAD},
        {GhosttyNative.MODE_MOUSE_PRESS_RELEASE, DECSET_BIT_MOUSE_TRACKING_PRESS_RELEASE},
        {GhosttyNative.MODE_MOUSE_BUTTON_EVENT, DECSET_BIT_MOUSE_TRACKING_BUTTON_EVENT},
        {GhosttyNative.MODE_MOUSE_ANY_EVENT, DECSET_BIT_MOUSE_TRACKING_ANY_EVENT},
        {GhosttyNative.MODE_FOCUS_EVENTS, DECSET_BIT_SEND_FOCUS_EVENTS},
        {GhosttyNative.MODE_MOUSE_SGR, DECSET_BIT_MOUSE_PROTOCOL_SGR},
        {GhosttyNative.MODE_MOUSE_SGR_PIXELS, DECSET_BIT_MOUSE_PROTOCOL_SGR_PIXELS},
        {GhosttyNative.MODE_BRACKETED_PASTE, DECSET_BIT_BRACKETED_PASTE_MODE},
        {GhosttyNative.MODE_PASTE_EVENTS, DECSET_BIT_PASTE_EVENTS},
        {GhosttyNative.MODE_REPORT_VISIBILITY, DECSET_BIT_VISIBILITY_REPORTS},
    };

    /** Where {@link #useGhosttyCore} reads {@link GhosttyCore#INPUT_PROPERTY} from; tests replace it. */
    private static DebugSwitch.Reader sInputPropertyReader = DebugSwitch.SYSTEM_PROPERTIES;

    static void setInputPropertyReaderForTests(DebugSwitch.Reader reader) {
        sInputPropertyReader = reader != null ? reader : DebugSwitch.SYSTEM_PROPERTIES;
    }

    /** Whether this session's keys, mouse and focus bytes come from libghostty; read when the core attaches. */
    private boolean mLibraryInput;
    /** Library mouse buttons (bit n is GhosttyMouseButton n) pressed and not yet released. */
    private int mLibraryButtonsDown;

    /**
     * Whether keys, mouse and focus reports are encoded by libghostty-vt: the Ghostty core is on and
     * {@link GhosttyCore#INPUT_PROPERTY} did not ask for {@code java}.
     */
    public boolean usesLibraryInputEncoders() {
        return mGhostty != null && mLibraryInput;
    }

    /**
     * Encode one key with the library from the terminal's live modes and write the bytes to the
     * session in one write. Callers pass no C0 control character as {@code text}; a single C0 or DEL
     * character is dropped here. Output the shell has produced is applied first, so a reply to a
     * query it made goes out before the key.
     *
     * @param ghosttyKey a GhosttyKeys.KEY_* value
     * @param action one of GhosttyKeys.ACTION_*
     * @param mods GhosttyKeys.MOD_* bits; {@code consumedMods} is the part the layout used to make {@code text}
     * @param unshiftedCodePoint the code point the key types with no modifier, or 0
     * @param text what the key produced, or null
     * @return the number of bytes written (0 when the library has nothing to send), or -1 when nothing
     *         was written because the library encoders are off or failed; the caller then uses the Java ones
     */
    public int sendLibraryKey(int ghosttyKey, int action, int mods, int consumedMods, int unshiftedCodePoint,
                              String text, boolean composing) {
        if (!usesLibraryInputEncoders()) return -1;
        flushBatchedOutput();
        GhosttyCore core = mGhostty;
        if (core == null) return -1;
        byte[] utf8 = null;
        if (text != null && !text.isEmpty()
            && !(text.length() == 1 && (text.charAt(0) < 0x20 || text.charAt(0) == 0x7f))) {
            utf8 = text.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        }
        byte[] bytes = core.encodeKey(ghosttyKey, action, mods, consumedMods, unshiftedCodePoint, utf8, composing);
        if (bytes == null) return -1;
        if (bytes.length > 0) mSession.write(bytes, 0, bytes.length);
        return bytes.length;
    }

    /**
     * {@link #sendMouseEvent} on the library path. False when the library failed, and the Java
     * encoder then reports the event. A wheel release writes nothing here (the Java encoder reports
     * one: SGR {@code m} or legacy code 3); the library has no wheel release.
     */
    private boolean sendLibraryMouse(int mouseButton, int pixelX, int pixelY, boolean pressed, int modifiers) {
        GhosttyCore core = mGhostty;
        if (core == null) return false;
        int action, button;
        boolean anyPressed;
        switch (mouseButton) {
            case MOUSE_LEFT_BUTTON: case 1: case 2:
                // Library buttons: left 1, right 2, middle 3.
                button = mouseButton == MOUSE_LEFT_BUTTON ? 1 : mouseButton == 1 ? 3 : 2;
                action = pressed ? 0 : 1;
                if (pressed) mLibraryButtonsDown |= 1 << button;
                else mLibraryButtonsDown &= ~(1 << button);
                anyPressed = mLibraryButtonsDown != 0;
                break;
            case MOUSE_LEFT_BUTTON_MOVED:
                button = 1; action = 2; anyPressed = true;
                break;
            case MOUSE_MOVED_NO_BUTTON:
                button = 0; action = 2; anyPressed = false;
                break;
            case MOUSE_WHEELUP_BUTTON: case MOUSE_WHEELDOWN_BUTTON: case MOUSE_WHEEL_LEFT: case MOUSE_WHEEL_RIGHT:
                if (!pressed) return true;
                button = 4 + (mouseButton - MOUSE_WHEELUP_BUTTON);
                action = 0; anyPressed = mLibraryButtonsDown != 0;
                break;
            default:
                return false;
        }
        flushBatchedOutput();
        int mods = 0;
        if ((modifiers & MOUSE_MODIFIER_SHIFT) != 0) mods |= GhosttyKeys.MOD_SHIFT;
        if ((modifiers & MOUSE_MODIFIER_ALT) != 0) mods |= GhosttyKeys.MOD_ALT;
        if ((modifiers & MOUSE_MODIFIER_CTRL) != 0) mods |= GhosttyKeys.MOD_CTRL;
        int width = mColumns * mCellWidthPixels, height = mRows * mCellHeightPixels;
        if (width < 1 || height < 1) return false;
        float x = Math.max(0, Math.min(width - 1, pixelX));
        float y = Math.max(0, Math.min(height - 1, pixelY));
        byte[] bytes = core.encodeMouse(action, button, mods, x, y, width, height, mCellWidthPixels,
            mCellHeightPixels, anyPressed);
        if (bytes == null) return false;
        if (bytes.length > 0) mSession.write(bytes, 0, bytes.length);
        return true;
    }

    /**
     * Parse this session's output with libghostty-vt from now on. False, with the Java parser kept,
     * when the library is not in this build or will not start.
     */
    public boolean useGhosttyCore() {
        if (mGhostty != null) return true;
        int[] colors = new int[TextStyle.NUM_INDEXED_COLORS];
        for (int i = 0; i < colors.length; i++) colors[i] = mColors.mCurrentColors[i] & 0xffffff;
        GhosttyCore core = GhosttyCore.create(mColumns, mRows, mCellWidthPixels, mCellHeightPixels, colors,
            GhosttyCore.historyLimit(mMainBuffer.mTotalRows, mColumns));
        if (core == null) return false;
        mGhostty = core;
        mLibraryInput = !GhosttyCore.INPUT_JAVA.equals(sInputPropertyReader.read(GhosttyCore.INPUT_PROPERTY));
        mLibraryButtonsDown = 0;
        core.setColorScheme(isDefaultBackgroundDark());
        core.setTerminfoName(mSession.getTerminfoName());
        core.setDefaultCursorStyle(mUserCursorStyle);
        mGhosttyLinks = new GhosttyLinks(mHyperlinks, new GhosttyLinks.UsedIds() {
            @Override
            public void markUsed(boolean[] used) {
                mMainBuffer.keepNewestHyperlinkIds(used, 0, Integer.MAX_VALUE);
                mAltBuffer.keepNewestHyperlinkIds(used, 0, Integer.MAX_VALUE);
                GhosttyContent content = mGhosttyContent;
                if (content != null) content.markUsedHyperlinkIds(used);
            }
        });
        mGhosttyContent = new GhosttyContent(core, mMainBuffer, mScrolls, mGhosttyLinks);
        mGhosttyImages = new GhosttyImages(core, mSession, TerminalEmulator::monotonicMillis,
            GhosttyImages.bitmapCache(core));
        mMainBuffer.clearTranscript();
        mGhosttyCursorShape = -1;
        mGhosttyMouseShape = -1;
        try {
            applyGhosttyState();
        } catch (RuntimeException e) {
            ghosttyFailed(e);
            return false;
        }
        return true;
    }

    /** Whether the Ghostty core is parsing this session's output. */
    public boolean isGhosttyCoreActive() {
        return mGhostty != null && mGhostty.isAlive();
    }

    /**
     * Free the Ghostty core of a session that is gone for good. Its history is not copied anywhere
     * first: a finished session that stays on screen keeps its core until it is dropped. A closing
     * pane may still draw, so reads are answered as before, the screen and the history rows last
     * drawn as they were and older history blank. Later output is ignored.
     */
    public void closeGhosttyCore() {
        releaseGhosttyImages();
        if (mGhostty != null) mGhostty.release();
    }

    /**
     * Leave a Ghostty core that would not start: free it and parse with the Java core from here on.
     * The screen stays; history does not, and a core that never ran has none.
     */
    public void releaseGhosttyCore() {
        GhosttyCore core = mGhostty;
        mGhostty = null;
        mGhosttyContent = null;
        mGhosttyPending = false;
        releaseGhosttyCompanions();
        if (core != null) core.release();
    }

    /** Give back the image bitmaps, their budget and their memory-trim registration. */
    private void releaseGhosttyImages() {
        GhosttyImages images = mGhosttyImages;
        mGhosttyImages = null;
        if (images != null) images.release();
    }

    /**
     * Give back what a pane keeps beside its Ghostty core, the images and the link-id bridge, when
     * the Java core takes over: a core that would not start ({@link #releaseGhosttyCore}) and a
     * Ghostty error ({@link #ghosttyFailed}).
     */
    private void releaseGhosttyCompanions() {
        releaseGhosttyImages();
        mGhosttyLinks = null;
        mGhosttyCursorShape = -1;
        mGhosttyMouseShape = -1;
    }

    /** The Ghostty core's primary-screen memory (see GhosttyNative.MEM_*), or null. */
    public long[] getGhosttyMemoryUsage() {
        return mGhostty == null ? null : mGhostty.memoryUsage();
    }

    /** The Ghostty core, or null; for {@link TerminalParseBench}. */
    GhosttyCore ghosttyCore() {
        return mGhostty;
    }

    /** The Ghostty core's images, or null; for tests in this package. */
    GhosttyImages ghosttyImages() {
        return mGhosttyImages;
    }

    /** For tests: draw this pane's Ghostty images from {@code cache} (stand-in bitmaps). */
    void useGhosttyImageCacheForTests(GhosttyImageCache<android.graphics.Bitmap> cache) {
        if (mGhostty == null) return;
        if (mGhosttyImages != null) mGhosttyImages.release();
        mGhosttyImages = new GhosttyImages(mGhostty, mSession, TerminalEmulator::monotonicMillis, cache);
    }

    /** When the Ghostty core was last handed output. */
    private long mGhosttyWrittenAt;
    /** With no output for this long, none is waiting for the rest of an escape sequence. */
    private static final long GHOSTTY_QUIET_MILLIS = 250;

    /**
     * Let go of every frame of the animation {@code image}, of {@code frames}, but the last, which stays
     * on show. False when there is nothing to do it to yet: the image has not come, or output is coming in.
     */
    public boolean keepLastFrame(int image, int frames) {
        if (mGhostty == null) return mKittyGraphics.keepLastFrame(image);
        if (mClock.nowMillis() - mGhosttyWrittenAt < GHOSTTY_QUIET_MILLIS) return false;
        // Ghostty keeps images per screen and works on the one in front, so a program's full screen steps
        // aside for it. Mode 47 switches and takes the cursor along: each screen gets its own back, the main
        // one because a resize meanwhile goes by it.
        flushBatchedOutput();
        boolean aside = isAlternateBufferActive();
        if (aside) writeGhostty("\0337\033[?47l");
        boolean there = mGhostty != null && mGhostty.imageInfo(image, new long[3]);
        if (there) {
            StringBuilder deletes = new StringBuilder();
            for (int i = 1; i < frames; i++) deletes.append("\033_Ga=d,d=f,q=2,r=1,i=").append(image).append("\033\\");
            writeGhostty(deletes.toString());
        }
        if (aside) writeGhostty("\0338\033[?47h\0338");
        flushBatchedOutput();
        return there;
    }

    private void writeGhostty(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.US_ASCII);
        writeGhostty(bytes, bytes.length);
    }

    /** Hand the bytes to Ghostty in one write. Nothing is copied until the next sync. */
    private void writeGhostty(byte[] buffer, int length) {
        if (length <= 0) return;
        // A hold past its deadline ends before more output is parsed, as the Java core's does on
        // the next question, so a program asking (DECRQM 2026) is never told it still holds.
        if (isDecsetInternalBitSet(DECSET_BIT_SYNCHRONIZED_UPDATE)) isScreenUpdateHeld();
        if (mGhostty == null) {
            appendBatched(buffer, length);
            return;
        }
        try {
            mGhostty.write(buffer, 0, length);
            mGhosttyPending = true;
            mGhosttyWrittenAt = mClock.nowMillis();
        } catch (RuntimeException e) {
            // The write may have been parsed in part; later output goes to the Java parser.
            ghosttyFailed(e);
        }
    }

    // Fail-safes and memory.

    /** Screens of history a replay carries above the screen (screen rows x 4). */
    static final int REPLAY_HISTORY_SCREENS = 4;

    /** The line a pane starts with when its Ghostty screen could not be kept. */
    static final String REPLAY_FAILED_NOTICE = "[Terminal reset after an error. Earlier output could not be kept.]\r\n";

    /**
     * A Ghostty error (a failed sync, write, resize or reset): carry on with the Java parser by
     * replay. The Java buffers hold no copy of Ghostty's history and may be behind its screen, so
     * Ghostty formats its screen and the last {@link #REPLAY_HISTORY_SCREENS} screens of history as
     * VT, the core is freed, and the bytes go through a fresh Java core of the same size. Text,
     * colours, modes and the cursor survive; images do not. If the formatter fails too, the Java
     * core starts empty with {@link #REPLAY_FAILED_NOTICE}.
     */
    private void ghosttyFailed(RuntimeException e) {
        Logger.logStackTraceWithMessage(mClient, LOG_TAG, "Terminal core: ghostty failed, replaying its screen into the Java core", e);
        GhosttyCore core = mGhostty;
        mGhostty = null;
        mGhosttyContent = null;
        mGhosttyPending = false;
        // Images are lost in a replay; links come back from the replayed OSC 8 into a pool the
        // fresh Java core starts empty (reset).
        releaseGhosttyCompanions();
        if (core == null) return;
        boolean alternate = mScreen == mAltBuffer;
        byte[] replay = null;
        try {
            replay = core.formatReplay(mRows * REPLAY_HISTORY_SCREENS);
        } catch (RuntimeException formatFailure) {
            Logger.logStackTraceWithMessage(mClient, LOG_TAG, "Terminal core: ghostty screen could not be formatted", formatFailure);
        } finally {
            core.release();
        }
        startFreshJavaCore();
        if (replay != null) {
            // The formatter writes the screen that is up; an alternate screen goes back where it was.
            if (alternate) appendBytes("\033[?1049h");
            appendInternal(replay, replay.length);
        } else {
            appendBytes(REPLAY_FAILED_NOTICE);
        }
        mCursorPositionChangedAtMillis = mClock.nowMillis();
        mSession.onScreenChanged();
    }

    /** Back to a just-created Java core of the current size, keeping the colours and the title. */
    private void startFreshJavaCore() {
        int[] colors = mColors.mCurrentColors.clone();
        mScreen = mMainBuffer;
        reset();
        System.arraycopy(colors, 0, mColors.mCurrentColors, 0, colors.length);
        mSession.onColorsChanged();
        mMainBuffer.clearTranscript();
        mMainBuffer.blockSet(0, 0, mColumns, mRows, ' ', TextStyle.NORMAL);
        mAltBuffer.blockSet(0, 0, mColumns, mRows, ' ', TextStyle.NORMAL);
        mCursorRow = mCursorCol = 0;
    }

    private void appendBytes(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        appendInternal(bytes, bytes.length);
    }

    /**
     * One idle compression step on the Ghostty core (see {@link GhosttyIdleCompressor}): a
     * {@code GhosttyNative.COMPRESS_*} result, or -1 with the Java core. Compression never changes
     * what the terminal holds, so an error here only stops the chain.
     */
    int compressGhosttyIdleStep() {
        GhosttyCore core = mGhostty;
        return core == null ? -1 : core.compressIdleStep();
    }

    /** For tests: make the Ghostty core's next sync fail as a Ghostty error would. */
    void failNextGhosttySyncForTests(RuntimeException failure, boolean formatterFailsToo) {
        if (mGhostty == null) return;
        mGhostty.failNextSyncForTests(failure);
        if (formatterFailsToo) mGhostty.breakFormatterForTests();
    }

    /** Copy what the last Ghostty writes changed into this emulator, then deliver their effects. */
    private void applyGhosttyState() {
        mGhosttyPending = false;
        GhosttyCore core = mGhostty;
        if (core == null) return;
        mGhosttyApplying = true;
        try {
            applyGhosttyState(core);
        } finally {
            mGhosttyApplying = false;
        }
    }

    /**
     * One sync. While a render hold (mode 2026) is on, the library leaves the frame it froze when the
     * hold began: the rows, cursor, screen and scroll count below are that frame's, and only modes,
     * replies and events are live, as with the Java core.
     */
    private void applyGhosttyState(GhosttyCore core) {
        GhosttyMirror.Stats stats = GhosttyMirror.stats;
        long syncStart = stats == null ? 0 : System.nanoTime();
        boolean synced = core.sync();
        if (stats != null) stats.sync(System.nanoTime() - syncStart);
        if (!synced) return;
        int[] state = core.state();
        int flags = state[GhosttyNative.STATE_FLAGS];
        TerminalBuffer screen = (flags & GhosttyNative.FLAG_ALT_SCREEN) != 0 ? mAltBuffer : mMainBuffer;
        if (screen != mScreen) {
            mScreen = screen;
            clearExtraCursors();
            // A resize reaches only the buffer on screen at the time, so the one switched to may
            // still have the size from before it (the keyboard came up or went down while the
            // other screen was showing). Left alone, its rows are never mirrored again and the
            // view reads rows it does not have. The Java core resizes on the switch too.
            if (mScreen.mColumns != mColumns || mScreen.mScreenRows != mRows) {
                resizeScreen();
                if (mScreen == mMainBuffer) mMainBuffer.clearTranscript();
                mGhosttyContent.forgetHistory();
            }
            resetGraphemeTracking();
        }
        // The rows that scrolled off move the shared scroll count, which a scrolled-back view and a
        // selection follow, by the same rows the Java core counts one line at a time.
        mGhosttyContent.onSync(mScreen, state[GhosttyNative.STATE_HISTORY],
            mScreen == mMainBuffer ? state[GhosttyNative.STATE_SCROLLED] : 0);
        if (state[GhosttyNative.STATE_COLS] == mColumns && state[GhosttyNative.STATE_ROWS] == mRows
            && mScreen.mColumns == mColumns && mScreen.mScreenRows == mRows) {
            GhosttyMirror.applyScreen(mScreen, mColumns, mRows, core.screen(), core.dirty(), core.extra(),
                mGhosttyLinks, core.linkRuns(), core.linkUris());
        }
        mCursorCol = Math.max(0, Math.min(mColumns - 1, state[GhosttyNative.STATE_CURSOR_X]));
        mCursorRow = Math.max(0, Math.min(mRows - 1, state[GhosttyNative.STATE_CURSOR_Y]));
        applyGhosttyModes(state[GhosttyNative.STATE_MODES]);
        setDecsetinternalBit(DECSET_BIT_CURSOR_ENABLED, (flags & GhosttyNative.FLAG_CURSOR_VISIBLE) != 0);
        applyGhosttyHold((flags & GhosttyNative.FLAG_HELD) != 0, (flags & GhosttyNative.FLAG_HOLD_BEGAN) != 0);
        mGhosttyKeyboardFlags = state[GhosttyNative.STATE_KITTY_FLAGS];
        int shape = state[GhosttyNative.STATE_CURSOR_STYLE];
        if (mGhosttyMainMissedStyle && mScreen == mMainBuffer) {
            mGhosttyMainMissedStyle = false;
            core.setDefaultCursorStyle(mUserCursorStyle);
            // The shape this screen still has is the one from before the pick, not a program's.
            mCursorStyle = mUserCursorStyle;
            mGhosttyCursorShape = shape;
        }
        if (mGhosttyCursorShape >= 0 && shape != mGhosttyCursorShape) {
            mCursorStyle = shape == GhosttyNative.CURSOR_BAR ? TERMINAL_CURSOR_STYLE_BAR
                : shape == GhosttyNative.CURSOR_UNDERLINE ? TERMINAL_CURSOR_STYLE_UNDERLINE
                : TERMINAL_CURSOR_STYLE_BLOCK;
        }
        mGhosttyCursorShape = shape;
        int mouseShape = state[GhosttyNative.STATE_MOUSE_SHAPE];
        if (mGhosttyMouseShape >= 0 && mouseShape != mGhosttyMouseShape)
            setPointerShape(GhosttyNative.mouseShapeName(mouseShape));
        mGhosttyMouseShape = mouseShape;

        if ((flags & GhosttyNative.FLAG_TITLE_CHANGED) != 0) setTitle(core.title());
        if ((flags & GhosttyNative.FLAG_PWD_CHANGED) != 0) setReportedWorkingDirectory(core.workingDirectory());
        if ((flags & GhosttyNative.FLAG_PALETTE_CHANGED) != 0 && core.colors(mGhosttyColors)) {
            System.arraycopy(mGhosttyColors, 0, mColors.mCurrentColors, 0, mGhosttyColors.length);
            mSession.onColorsChanged();
        }
        core.deliver(mGhosttyEvents, mSession);
        flushGhosttyProgramStatus();
        core.flushClipboard(mSession);
        if ((flags & GhosttyNative.FLAG_BELL) != 0) mSession.onBell();
    }

    private void applyGhosttyModes(int modes) {
        int mirrored = 0, set = 0;
        for (int[] pair : GHOSTTY_MODE_BITS) {
            mirrored |= pair[1];
            if ((modes & pair[0]) != 0) set |= pair[1];
        }
        mCurrentDecSetFlags = (mCurrentDecSetFlags & ~mirrored) | set;
    }

    /**
     * Follow Ghostty's render hold with the same bit and deadline the Java core's mode 2026 uses, so
     * {@link #isScreenUpdateHeld} answers for both cores and owns the one timeout. A hold that began
     * since the last sync arms the deadline, including one that began right after another ended; a
     * hold that ended (the program, a reset or a resize) hands the client one update, as the Java
     * core does on release. Setting the mode again during a hold does not reach here, so it does
     * not push the deadline out.
     */
    private void applyGhosttyHold(boolean held, boolean began) {
        boolean wasHeld = isDecsetInternalBitSet(DECSET_BIT_SYNCHRONIZED_UPDATE);
        if (held) {
            if (began || !wasHeld) {
                setDecsetinternalBit(DECSET_BIT_SYNCHRONIZED_UPDATE, true);
                mSynchronizedUpdateDeadline = System.currentTimeMillis() + mSynchronizedUpdateTimeoutMillis;
            }
        } else if (wasHeld) {
            setDecsetinternalBit(DECSET_BIT_SYNCHRONIZED_UPDATE, false);
            mSynchronizedUpdateDeadline = 0;
            mSession.onScreenChanged();
        }
    }

    /**
     * The hold ran out ({@link #isScreenUpdateHeld}): end it in Ghostty too and take the frame as it
     * is now, so the update the caller is about to deliver shows it. Nothing with the Java core.
     */
    private void endGhosttyHold() {
        GhosttyCore core = mGhostty;
        if (core == null) return;
        try {
            core.endHold();
        } catch (RuntimeException e) {
            ghosttyFailed(e);
            return;
        }
        mGhosttyPending = true;
        if (!mGhosttyApplying) flushBatchedOutput();
    }

    /** A clock the cursor-trail timestamp reads, injectable so a JVM test can control time. */
    public interface Clock {
        long nowMillis();
    }

    /** Monotonic, so a wall-clock change cannot open or shut the trail's delay gate. */
    public static long monotonicMillis() {
        return System.nanoTime() / 1_000_000L;
    }

    private Clock mClock = TerminalEmulator::monotonicMillis;

    /** For tests only: makes {@link #getCursorPositionChangedAtMillis()} deterministic. */
    void setClockForTests(Clock clock) {
        mClock = clock;
    }

    /**
     * When the client program last actually moved the cursor, on {@link Clock#nowMillis()}. Kitty's
     * cursor trail only picks up a new target once this many milliseconds have passed
     * ({@code cursor_trail}'s delay), so a burst of redraws that leave the cursor where it was does
     * not retrigger the trail on every one of them.
     */
    public long getCursorPositionChangedAtMillis() {
        return mCursorPositionChangedAtMillis;
    }

    private long mCursorPositionChangedAtMillis;

    private void processByte(byte byteToProcess) {
        if (mUtf8ToFollow > 0) {
            if ((byteToProcess & 0b11000000) == 0b10000000) {
                // 10xxxxxx, a continuation byte.
                mUtf8InputBuffer[mUtf8Index++] = byteToProcess;
                if (--mUtf8ToFollow == 0) {
                    byte firstByteMask = (byte) (mUtf8Index == 2 ? 0b00011111 : (mUtf8Index == 3 ? 0b00001111 : 0b00000111));
                    int codePoint = (mUtf8InputBuffer[0] & firstByteMask);
                    for (int i = 1; i < mUtf8Index; i++) codePoint = ((codePoint << 6) | (mUtf8InputBuffer[i] & 0b00111111));
                    if (((codePoint <= 0b1111111) && mUtf8Index > 1) || (codePoint < 0b11111111111 && mUtf8Index > 2) || (codePoint < 0b1111111111111111 && mUtf8Index > 3)) {
                        // Overlong encoding.
                        codePoint = UNICODE_REPLACEMENT_CHAR;
                    }
                    mUtf8Index = mUtf8ToFollow = 0;
                    if (codePoint >= 0x80 && codePoint <= 0x9F) {
                        // Sequence decoded to a C1 control character which we ignore. They are
                        // not used nowadays and increases the risk of messing up the terminal state
                        // on binary input. XTerm does not allow them in utf-8:
                        // "It is not possible to use a C1 control obtained from decoding the
                        // UTF-8 text" - http://invisible-island.net/xterm/ctlseqs/ctlseqs.html
                    } else {
                        switch(Character.getType(codePoint)) {
                            case Character.UNASSIGNED:
                            case Character.SURROGATE:
                                codePoint = UNICODE_REPLACEMENT_CHAR;
                        }
                        processCodePoint(codePoint);
                    }
                }
            } else {
                // Not a UTF-8 continuation byte so replace the entire sequence up to now with the replacement char:
                mUtf8Index = mUtf8ToFollow = 0;
                emitCodePoint(UNICODE_REPLACEMENT_CHAR);
                // The Unicode Standard Version 6.2 – Core Specification
                // (http://www.unicode.org/versions/Unicode6.2.0/ch03.pdf):
                // "If the converter encounters an ill-formed UTF-8 code unit sequence which starts with a valid first
                // byte, but which does not continue with valid successor bytes (see Table 3-7), it must not consume the
                // successor bytes as part of the ill-formed subsequence
                // whenever those successor bytes themselves constitute part of a well-formed UTF-8 code unit
                // subsequence."
                processByte(byteToProcess);
            }
        } else {
            if ((byteToProcess & 0b10000000) == 0) {
                // The leading bit is not set so it is a 7-bit ASCII character.
                processCodePoint(byteToProcess);
                return;
            } else if ((byteToProcess & 0b11100000) == 0b11000000) {
                // 110xxxxx, a two-byte sequence.
                mUtf8ToFollow = 1;
            } else if ((byteToProcess & 0b11110000) == 0b11100000) {
                // 1110xxxx, a three-byte sequence.
                mUtf8ToFollow = 2;
            } else if ((byteToProcess & 0b11111000) == 0b11110000) {
                // 11110xxx, a four-byte sequence.
                mUtf8ToFollow = 3;
            } else {
                // Not a valid UTF-8 sequence start, signal invalid data:
                processCodePoint(UNICODE_REPLACEMENT_CHAR);
                return;
            }
            mUtf8InputBuffer[mUtf8Index++] = byteToProcess;
        }
    }

    public void processCodePoint(int b) {
        // CAN and SUB cancel every escape string, including APC. APC is otherwise handled before
        // the control-character switch because its payload may contain arbitrary control bytes.
        if ((b == 24 || b == 26) && mEscapeState != ESC_NONE) {
            finishSequence();
            emitCodePoint(127);
            return;
        }

        if (isCsiState(mEscapeState) && ++mCsiSequenceLength > MAX_CSI_SEQUENCE_LENGTH) {
            finishSequence();
            return;
        }

        // The Application Program-Control (APC) string might be arbitrary non-printable characters, so handle that early.
        if (mEscapeState == ESC_APC) {
            doApc(b);
            return;
        } else if (mEscapeState == ESC_APC_ESCAPE) {
            doApcEscape(b);
            return;
        } else if (mEscapeState == ESC_APC_KITTY_PAYLOAD) {
            doApcKittyPayload(b);
            return;
        } else if (mEscapeState == ESC_APC_KITTY_PAYLOAD_ESCAPE) {
            doApcKittyPayloadEscape(b);
            return;
        } else if (mEscapeState == ESC_APC_IGNORE) {
            doApcIgnore(b);
            return;
        } else if (mEscapeState == ESC_APC_IGNORE_ESCAPE) {
            doApcIgnoreEscape(b);
            return;
        }

        switch (b) {
            case 0: // Null character (NUL, ^@). Do nothing.
                break;
            case // Bell (BEL, ^G, \a). If in an OSC sequence, BEL may terminate a string; otherwise signal bell.
            7:
                if (mEscapeState == ESC_OSC)
                    doOsc(b);
                else {
                    if (mEscapeState == ESC_APC) {
                        doApc(b);
                    }
                    mSession.onBell();
                }
                break;
            case // Backspace (BS, ^H).
            8:
                if (mLeftMargin == mCursorCol) {
                    // Jump to previous line if it was auto-wrapped.
                    int previousRow = mCursorRow - 1;
                    if (previousRow >= 0 && mScreen.getLineWrap(previousRow)) {
                        mScreen.clearLineWrap(previousRow);
                        setCursorRowCol(previousRow, mRightMargin - 1);
                    }
                } else if (mCursorCol > 0) {
                    setCursorCol(mCursorCol - 1);
                }
                break;
            case // Horizontal tab (HT, \t) - move to next tab stop, but not past edge of screen
            9:
                // XXX: Should perhaps use color if writing to new cells. Try with
                //       printf "\033[41m\tXX\033[0m\n"
                // The OSX Terminal.app colors the spaces from the tab red, but xterm does not.
                // Note that Terminal.app only colors on new cells, in e.g.
                //       printf "\033[41m\t\r\033[42m\tXX\033[0m\n"
                // the first cells are created with a red background, but when tabbing over
                // them again with a green background they are not overwritten.
                int tabCol = nextTabStop(1);
                if (tabCol != mCursorCol) mAboutToAutoWrap = false;
                mCursorCol = tabCol;
                break;
            // Line feed (LF, \n).
            case 10:
            // Vertical tab (VT, \v).
            case 11:
            case // Form feed (FF, \f).
            12:
                if ((mEscapeState != ESC_P || !ESC_P_sixel) && !mIgnoreCrLfForOsc) {
                    // Ignore CR/LF inside sixels or iterm2 data
                    doLinefeed();
                }
                break;
            case // Carriage return (CR, \r).
            13:
                if ((mEscapeState != ESC_P || !ESC_P_sixel) && !mIgnoreCrLfForOsc) {
                    // Ignore CR/LF inside sixels or iterm2 data
                    setCursorCol(mLeftMargin);
                }
                break;
            case // Shift Out (Ctrl-N, SO) → Switch to Alternate Character Set. This invokes the G1 character set.
            14:
                mUseLineDrawingUsesG0 = false;
                break;
            case // Shift In (Ctrl-O, SI) → Switch to Standard Character Set. This invokes the G0 character set.
            15:
                mUseLineDrawingUsesG0 = true;
                break;
            // CAN.
            case 24:
            case // SUB.
            26:
                break;
            case // ESC
            27:
                // Starts an escape sequence unless we're parsing a string
                if (mEscapeState == ESC_P) {
                    // XXX: Ignore escape when reading device control sequence, since it may be part of string terminator.
                    ESC_P_escape = true;
                    return;
                } else if (mEscapeState != ESC_OSC) {
                    if (mEscapeState != ESC_APC) {
                        startEscapeSequence();
                    } else {
                        doApc(b);
                    }
                } else {
                    doOsc(b);
                }
                break;
            default:
                mContinueSequence = false;
                switch(mEscapeState) {
                    case ESC_NONE:
                        if (b >= 32)
                            emitCodePoint(b);
                        break;
                    case ESC:
                        doEsc(b);
                        break;
                    case ESC_POUND:
                        doEscPound(b);
                        break;
                    case // Designate G0 Character Set (ISO 2022, VT100).
                    ESC_SELECT_LEFT_PAREN:
                        mUseLineDrawingG0 = (b == '0');
                        break;
                    case // Designate G1 Character Set (ISO 2022, VT100).
                    ESC_SELECT_RIGHT_PAREN:
                        mUseLineDrawingG1 = (b == '0');
                        break;
                    case ESC_CSI:
                        doCsi(b);
                        break;
                    case ESC_CSI_UNSUPPORTED_PARAMETER_BYTE:
                    case ESC_CSI_UNSUPPORTED_INTERMEDIATE_BYTE:
                        doCsiUnsupportedParameterOrIntermediateByte(b);
                        break;
                    case ESC_CSI_EXCLAMATION:
                        if (b == 'p') {
                            // Soft terminal reset (DECSTR, http://vt100.net/docs/vt510-rm/DECSTR).
                            reset();
                        } else {
                            unknownSequence(b);
                        }
                        break;
                    case ESC_CSI_QUESTIONMARK:
                        doCsiQuestionMark(b);
                        break;
                    case ESC_CSI_BIGGERTHAN:
                        doCsiBiggerThan(b);
                        break;
                    case ESC_CSI_BIGGERTHAN_ARGS_SPACE:
                        if (b == 'q') processExtraCursorSequence();
                        else unknownSequence(b);
                        break;
                    case ESC_CSI_EQUAL:
                        doCsiEqual(b);
                        break;
                    case ESC_CSI_HASH:
                        doCsiHash(b);
                        break;
                    case ESC_CSI_LESSTHAN:
                        doCsiLessThan(b);
                        break;
                    case ESC_CSI_DOLLAR:
                        boolean originMode = isDecsetInternalBitSet(DECSET_BIT_ORIGIN_MODE);
                        int effectiveTopMargin = originMode ? mTopMargin : 0;
                        int effectiveBottomMargin = originMode ? mBottomMargin : mRows;
                        int effectiveLeftMargin = originMode ? mLeftMargin : 0;
                        int effectiveRightMargin = originMode ? mRightMargin : mColumns;
                        switch(b) {
                            case // ${CSI}${SRC_TOP}${SRC_LEFT}${SRC_BOTTOM}${SRC_RIGHT}${SRC_PAGE}${DST_TOP}${DST_LEFT}${DST_PAGE}$v"
                            'v':
                                // Copy rectangular area (DECCRA - http://vt100.net/docs/vt510-rm/DECCRA):
                                // "If Pbs is greater than Pts, or Pls is greater than Prs, the terminal ignores DECCRA.
                                // The coordinates of the rectangular area are affected by the setting of origin mode (DECOM).
                                // DECCRA is not affected by the page margins.
                                // The copied text takes on the line attributes of the destination area.
                                // If the value of Pt, Pl, Pb, or Pr exceeds the width or height of the active page, then the value
                                // is treated as the width or height of that page.
                                // If the destination area is partially off the page, then DECCRA clips the off-page data.
                                // DECCRA does not change the active cursor position."
                                int topSource = Math.min(getArg(0, 1, true) - 1 + effectiveTopMargin, mRows);
                                int leftSource = Math.min(getArg(1, 1, true) - 1 + effectiveLeftMargin, mColumns);
                                // Inclusive, so do not subtract one:
                                int bottomSource = Math.min(Math.max(getArg(2, mRows, true) + effectiveTopMargin, topSource), mRows);
                                int rightSource = Math.min(Math.max(getArg(3, mColumns, true) + effectiveLeftMargin, leftSource), mColumns);
                                // int sourcePage = getArg(4, 1, true);
                                int destionationTop = Math.min(getArg(5, 1, true) - 1 + effectiveTopMargin, mRows);
                                int destinationLeft = Math.min(getArg(6, 1, true) - 1 + effectiveLeftMargin, mColumns);
                                // int destinationPage = getArg(7, 1, true);
                                int heightToCopy = Math.min(mRows - destionationTop, bottomSource - topSource);
                                int widthToCopy = Math.min(mColumns - destinationLeft, rightSource - leftSource);
                                mScreen.blockCopy(leftSource, topSource, widthToCopy, heightToCopy, destinationLeft, destionationTop);
                                break;
                            // ${CSI}${TOP}${LEFT}${BOTTOM}${RIGHT}${"
                            case '{':
                            // Selective erase rectangular area (DECSERA - http://www.vt100.net/docs/vt510-rm/DECSERA).
                            // ${CSI}${CHAR};${TOP}${LEFT}${BOTTOM}${RIGHT}$x"
                            case 'x':
                            // Fill rectangular area (DECFRA - http://www.vt100.net/docs/vt510-rm/DECFRA).
                            case // ${CSI}$${TOP}${LEFT}${BOTTOM}${RIGHT}$z"
                            'z':
                                // Erase rectangular area (DECERA - http://www.vt100.net/docs/vt510-rm/DECERA).
                                boolean erase = b != 'x';
                                boolean selective = b == '{';
                                // Only DECSERA keeps visual attributes, DECERA does not:
                                boolean keepVisualAttributes = erase && selective;
                                int argIndex = 0;
                                int fillChar = erase ? ' ' : getArg(argIndex++, -1, true);
                                // "Pch can be any value from 32 to 126 or from 160 to 255. If Pch is not in this range, then the
                                // terminal ignores the DECFRA command":
                                if ((fillChar >= 32 && fillChar <= 126) || (fillChar >= 160 && fillChar <= 255)) {
                                    // "If the value of Pt, Pl, Pb, or Pr exceeds the width or height of the active page, the value
                                    // is treated as the width or height of that page."
                                    int top = Math.min(getArg(argIndex++, 1, true) + effectiveTopMargin, effectiveBottomMargin + 1);
                                    int left = Math.min(getArg(argIndex++, 1, true) + effectiveLeftMargin, effectiveRightMargin + 1);
                                    int bottom = Math.min(getArg(argIndex++, mRows, true) + effectiveTopMargin, effectiveBottomMargin);
                                    int right = Math.min(getArg(argIndex, mColumns, true) + effectiveLeftMargin, effectiveRightMargin);
                                    long style = getStyle();
                                    for (int row = top - 1; row < bottom; row++) for (int col = left - 1; col < right; col++) if (!selective || (TextStyle.decodeEffect(mScreen.getStyleAt(row, col)) & TextStyle.CHARACTER_ATTRIBUTE_PROTECTED) == 0)
                                        mScreen.setChar(col, row, fillChar, keepVisualAttributes ? mScreen.getStyleAt(row, col) : style);
                                }
                                break;
                            // "${CSI}${TOP}${LEFT}${BOTTOM}${RIGHT}${ATTRIBUTES}$r"
                            case 'r':
                            // Change attributes in rectangular area (DECCARA - http://vt100.net/docs/vt510-rm/DECCARA).
                            case // "${CSI}${TOP}${LEFT}${BOTTOM}${RIGHT}${ATTRIBUTES}$t"
                            't':
                                // Reverse attributes in rectangular area (DECRARA - http://www.vt100.net/docs/vt510-rm/DECRARA).
                                boolean reverse = b == 't';
                                // "Coordinates of the rectangular area are affected by the setting of origin mode (DECOM)".
                                // The bottom and right are inclusive in the sequence and exclusive here.
                                int top = Math.min(getArg(0, 1, true) - 1 + effectiveTopMargin, effectiveBottomMargin);
                                int left = Math.min(getArg(1, 1, true) - 1 + effectiveLeftMargin, effectiveRightMargin);
                                int bottom = Math.min(getArg(2, mRows, true) + effectiveTopMargin, effectiveBottomMargin);
                                int right = Math.min(getArg(3, mColumns, true) + effectiveLeftMargin, effectiveRightMargin);
                                if (mArgIndex >= 4) {
                                    if (mArgIndex >= mArgs.length)
                                        mArgIndex = mArgs.length - 1;
                                    for (int i = 4; i <= mArgIndex; i++) {
                                        int bits = 0;
                                        // True if setting, false if clearing.
                                        boolean setOrClear = true;
                                        switch(getArg(i, 0, false)) {
                                            case // Attributes off (no bold, no underline, no blink, positive image).
                                            0:
                                                bits = (TextStyle.CHARACTER_ATTRIBUTE_BOLD | TextStyle.CHARACTER_ATTRIBUTE_UNDERLINE | TextStyle.CHARACTER_ATTRIBUTE_BLINK | TextStyle.CHARACTER_ATTRIBUTE_INVERSE);
                                                if (!reverse)
                                                    setOrClear = false;
                                                break;
                                            case // Bold.
                                            1:
                                                bits = TextStyle.CHARACTER_ATTRIBUTE_BOLD;
                                                break;
                                            case // Underline.
                                            4:
                                                bits = TextStyle.CHARACTER_ATTRIBUTE_UNDERLINE;
                                                break;
                                            case // Blink.
                                            5:
                                                bits = TextStyle.CHARACTER_ATTRIBUTE_BLINK;
                                                break;
                                            case // Negative image.
                                            7:
                                                bits = TextStyle.CHARACTER_ATTRIBUTE_INVERSE;
                                                break;
                                            case // No bold.
                                            22:
                                                bits = TextStyle.CHARACTER_ATTRIBUTE_BOLD;
                                                setOrClear = false;
                                                break;
                                            case // No underline.
                                            24:
                                                bits = TextStyle.CHARACTER_ATTRIBUTE_UNDERLINE;
                                                setOrClear = false;
                                                break;
                                            case // No blink.
                                            25:
                                                bits = TextStyle.CHARACTER_ATTRIBUTE_BLINK;
                                                setOrClear = false;
                                                break;
                                            case // Positive image.
                                            27:
                                                bits = TextStyle.CHARACTER_ATTRIBUTE_INVERSE;
                                                setOrClear = false;
                                                break;
                                        }
                                        if (reverse && !setOrClear) {
                                            // Reverse attributes in rectangular area ignores non-(1,4,5,7) bits.
                                        } else {
                                            mScreen.setOrClearEffect(bits, setOrClear, reverse, isDecsetInternalBitSet(DECSET_BIT_RECTANGULAR_CHANGEATTRIBUTE), effectiveLeftMargin, effectiveRightMargin, top, left, bottom, right);
                                        }
                                    }
                                } else {
                                    // Do nothing.
                                }
                                break;
                            default:
                                unknownSequence(b);
                        }
                        break;
                    case ESC_CSI_DOUBLE_QUOTE:
                        if (b == 'q') {
                            // http://www.vt100.net/docs/vt510-rm/DECSCA
                            int arg = getArg0(0);
                            if (arg == 0 || arg == 2) {
                                // DECSED and DECSEL can erase characters.
                                mEffect &= ~TextStyle.CHARACTER_ATTRIBUTE_PROTECTED;
                            } else if (arg == 1) {
                                // DECSED and DECSEL cannot erase characters.
                                mEffect |= TextStyle.CHARACTER_ATTRIBUTE_PROTECTED;
                            } else {
                                unknownSequence(b);
                            }
                        } else {
                            unknownSequence(b);
                        }
                        break;
                    case ESC_CSI_SINGLE_QUOTE:
                        if (b == '}') {
                            // Insert Ps Column(s) (default = 1) (DECIC), VT420 and up.
                            int columnsAfterCursor = mRightMargin - mCursorCol;
                            int columnsToInsert = Math.min(getArg0(1), columnsAfterCursor);
                            int columnsToMove = columnsAfterCursor - columnsToInsert;
                            mScreen.blockCopy(mCursorCol, 0, columnsToMove, mRows, mCursorCol + columnsToInsert, 0);
                            blockClear(mCursorCol, 0, columnsToInsert, mRows);
                        } else if (b == '~') {
                            // Delete Ps Column(s) (default = 1) (DECDC), VT420 and up.
                            int columnsAfterCursor = mRightMargin - mCursorCol;
                            int columnsToDelete = Math.min(getArg0(1), columnsAfterCursor);
                            int columnsToMove = columnsAfterCursor - columnsToDelete;
                            mScreen.blockCopy(mCursorCol + columnsToDelete, 0, columnsToMove, mRows, mCursorCol, 0);
                        } else {
                            unknownSequence(b);
                        }
                        break;
                    case ESC_PERCENT:
                        break;
                    case ESC_APC:
                        doApc(b);
                        break;
                    case ESC_APC_ESCAPE:
                        doApcEscape(b);
                        break;
                    case ESC_OSC:
                        doOsc(b);
                        break;
                    case ESC_OSC_ESC:
                        doOscEsc(b);
                        break;
                    case ESC_P:
                        doDeviceControl(b);
                        break;
                    case ESC_CSI_QUESTIONMARK_ARG_DOLLAR:
                        if (b == 'p') {
                            // Request DEC private mode (DECRQM).
                            int mode = getArg0(0);
                            int value;
                            if (mode == 47 || mode == 1047 || mode == 1049) {
                                // This state is carried by mScreen pointer.
                                value = (mScreen == mAltBuffer) ? 1 : 2;
                            } else if (mode == 2026) {
                                // A hold that ran past its timeout has already ended, whether or not
                                // the program got around to resetting the mode; report what is true.
                                value = isScreenUpdateHeld() ? 1 : 2;
                            } else {
                                int internalBit = mapDecSetBitToInternalBit(mode);
                                if (internalBit != -1) {
                                    // 1=set, 2=reset.
                                    value = isDecsetInternalBitSet(internalBit) ? 1 : 2;
                                } else {
                                    Logger.logError(mClient, LOG_TAG, "Got DECRQM for unrecognized private DEC mode=" + mode);
                                    // 0=not recognized, 3=permanently set, 4=permanently reset
                                    value = 0;
                                }
                            }
                            mSession.write(String.format(Locale.US, "\033[?%d;%d$y", mode, value));
                        } else {
                            unknownSequence(b);
                        }
                        break;
                    case ESC_CSI_ARGS_SPACE:
                        int arg = getArg0(0);
                        switch(b) {
                            case // "${CSI}${STYLE} q" - set cursor style (http://www.vt100.net/docs/vt510-rm/DECSCUSR).
                            'q':
                                switch(arg) {
                                    // Back to the user's own shape, as kitty, foot and Ghostty take it.
                                    case 0:
                                        mCursorStyle = mUserCursorStyle;
                                        setCursorBlinkingEnabled(true);
                                        break;
                                    // Blinking block.
                                    case 1:
                                    case // Steady block.
                                    2:
                                        mCursorStyle = TERMINAL_CURSOR_STYLE_BLOCK;
                                        setCursorBlinkingEnabled(arg != 2);
                                        break;
                                    // Blinking underline.
                                    case 3:
                                    case // Steady underline.
                                    4:
                                        mCursorStyle = TERMINAL_CURSOR_STYLE_UNDERLINE;
                                        setCursorBlinkingEnabled(arg != 4);
                                        break;
                                    // Blinking bar (xterm addition).
                                    case 5:
                                    case // Steady bar (xterm addition).
                                    6:
                                        mCursorStyle = TERMINAL_CURSOR_STYLE_BAR;
                                        setCursorBlinkingEnabled(arg != 6);
                                        break;
                                }
                                break;
                            case 't':
                            case 'u':
                                // Set margin-bell volume - ignore.
                                break;
                            default:
                                unknownSequence(b);
                        }
                        break;
                    case ESC_CSI_ARGS_ASTERIX:
                        int attributeChangeExtent = getArg0(0);
                        if (b == 'x' && (attributeChangeExtent >= 0 && attributeChangeExtent <= 2)) {
                            // Select attribute change extent (DECSACE - http://www.vt100.net/docs/vt510-rm/DECSACE).
                            setDecsetinternalBit(DECSET_BIT_RECTANGULAR_CHANGEATTRIBUTE, attributeChangeExtent == 2);
                        } else {
                            unknownSequence(b);
                        }
                        break;
                    default:
                        unknownSequence(b);
                        break;
                }
                if (!mContinueSequence)
                    mEscapeState = ESC_NONE;
                break;
        }
    }

    /**
     * When in {@link #ESC_P} ("device control") sequence.
     */
    private void doDeviceControl(int b) {
        boolean stringTerminator = ESC_P_escape && b == '\\';
        if (!stringTerminator && ++mDcsSequenceLength > mDcsSequenceMaxLength) {
            finishSequence();
            return;
        }
        if (ESC_P_sixel) {
            ESC_P_escape = false;
            if (!stringTerminator) {
                mSixelReader.read(b);
                continueSequence(mEscapeState);
                return;
            }
            ESC_P_sixel = false;
            int lines = mScreen.addSixel(mSixelReader.finish(), mCursorRow, mCursorCol, cellW, cellH);
            for (; lines > 0; lines--) {
                doLinefeed();
            }
            finishSequence();
        } else if (stringTerminator) { // ESC \ terminates the string
            String dcs = mOSCOrDeviceControlArgs.toString();
            // DCS $ q P t ST. Request Status String (DECRQSS)
            if (dcs.startsWith("$q")) {
                if (dcs.equals("$q\"p")) {
                    // DECSCL, conformance level, http://www.vt100.net/docs/vt510-rm/DECSCL:
                    String csiString = "64;1\"p";
                    mSession.write("\033P1$r" + csiString + "\033\\");
                } else {
                    finishSequenceAndLogError("Unrecognized DECRQSS string: '" + dcs + "'");
                }
            } else if (dcs.startsWith("+q")) {
                // Request Termcap/Terminfo String. The string following the "q" is a list of names encoded in
                // hexadecimal (2 digits per character) separated by ; which correspond to termcap or terminfo key
                // names.
                // Two special features are also recognized, which are not key names: Co for termcap colors (or colors
                // for terminfo colors), and TN for termcap name (or name for terminfo name).
                // xterm responds with DCS 1 + r P t ST for valid requests, adding to P t an = , and the value of the
                // corresponding string that xterm would send, or DCS 0 + r P t ST for invalid requests. The strings are
                // encoded in hexadecimal (2 digits per character).
                // Example:
                // :kr=\EOC: ks=\E[?1h\E=: ku=\EOA: le=^H:mb=\E[5m:md=\E[1m:\
                // where
                // kd=down-arrow key
                // kl=left-arrow key
                // kr=right-arrow key
                // ku=up-arrow key
                // #2=key_shome, "shifted home"
                // #4=key_sleft, "shift arrow left"
                // %i=key_sright, "shift arrow right"
                // *7=key_send, "shifted end"
                // k1=F1 function key
                // Example: Request for ku is "ESC P + q 6 b 7 5 ESC \", where 6b7d=ku in hexadecimal.
                // Xterm response in normal cursor mode:
                // "<27> P 1 + r 6 b 7 5 = 1 B 5 B 4 1" where 0x1B 0x5B 0x41 = 27 91 65 = ESC [ A
                // Xterm response in application cursor mode:
                // "<27> P 1 + r 6 b 7 5 = 1 B 5 B 4 1" where 0x1B 0x4F 0x41 = 27 91 65 = ESC 0 A
                // #4 is "shift arrow left":
                // *** Device Control (DCS) for '#4'- 'ESC P + q 23 34 ESC \'
                // Response: <27> P 1 + r 2 3 3 4 = 1 B 5 B 3 1 3 B 3 2 4 4 <27> \
                // where 0x1B 0x5B 0x31 0x3B 0x32 0x44 = ESC [ 1 ; 2 D
                // which we find in: TermKeyListener.java: KEY_MAP.put(KEYMOD_SHIFT | KEYCODE_DPAD_LEFT, "\033[1;2D");
                // See http://h30097.www3.hp.com/docs/base_doc/DOCUMENTATION/V40G_HTML/MAN/MAN4/0178____.HTM for what to
                // respond, as well as http://www.freebsd.org/cgi/man.cgi?query=termcap&sektion=5#CAPABILITIES for
                // the meaning of e.g. "ku", "kd", "kr", "kl"
                for (String part : dcs.substring(2).split(";")) {
                    if (part.length() % 2 == 0) {
                        StringBuilder transBuffer = new StringBuilder();
                        char c;
                        for (int i = 0; i < part.length(); i += 2) {
                            try {
                                c = (char) Long.decode("0x" + part.charAt(i) + "" + part.charAt(i + 1)).longValue();
                            } catch (NumberFormatException e) {
                                Logger.logStackTraceWithMessage(mClient, LOG_TAG, "Invalid device termcap/terminfo encoded name \"" + part + "\"", e);
                                continue;
                            }
                            transBuffer.append(c);
                        }
                        String trans = transBuffer.toString();
                        String responseValue;
                        switch(trans) {
                            case "Co":
                            case "colors":
                                // Number of colors.
                                responseValue = "256";
                                break;
                            case "TN":
                            case "name":
                                responseValue = "xterm";
                                break;
                            // What this terminal does beyond xterm-256color's terminfo, answered here
                            // so a program that asks the terminal (neovim, among others) learns it
                            // without a terminfo entry of our own: OSC 52 (taken, and a `?` read is
                            // answered, see TerminalSessionClient), 24-bit colour, underline styles
                            // (SGR 4:n) and underline colour (SGR 58). RGB, Tc and Su are booleans
                            // and answer with an empty value, as kitty does.
                            case "Ms":
                                responseValue = "\033]52;%p1%s;%p2%s\007";
                                break;
                            case "RGB":
                            case "Tc":
                            case "Su":
                                responseValue = "";
                                break;
                            case "Smulx":
                                responseValue = "\033[4:%p1%dm";
                                break;
                            case "Setulc":
                                responseValue = "\033[58:2::%p1%{65536}%/%d:%p1%{256}%/%{255}%&%d:%p1%{255}%&%d%;m";
                                break;
                            default:
                                responseValue = KeyHandler.getCodeFromTermcap(trans, isDecsetInternalBitSet(DECSET_BIT_APPLICATION_CURSOR_KEYS), isDecsetInternalBitSet(DECSET_BIT_APPLICATION_KEYPAD));
                                break;
                        }
                        if (responseValue == null) {
                            switch(trans) {
                                // Help key - ignore
                                case "%1":
                                case // Undo key - ignore.
                                "&8":
                                    break;
                                default:
                                    Logger.logWarn(mClient, LOG_TAG, "Unhandled termcap/terminfo name: '" + trans + "'");
                            }
                            // Respond with invalid request:
                            mSession.write("\033P0+r" + part + "\033\\");
                        } else {
                            StringBuilder hexEncoded = new StringBuilder();
                            for (int j = 0; j < responseValue.length(); j++) {
                                hexEncoded.append(String.format("%02X", (int) responseValue.charAt(j)));
                            }
                            mSession.write("\033P1+r" + part + "=" + hexEncoded + "\033\\");
                        }
                    } else {
                        Logger.logError(mClient, LOG_TAG, "Invalid device termcap/terminfo name of odd length: " + part);
                    }
                }
            } else {
                if (LOG_ESCAPE_SEQUENCES)
                    Logger.logError(mClient, LOG_TAG, "Unrecognized device control string: " + dcs);
            }
            finishSequence();
        } else if (b == 'q' && holdsOnlyNumbers(mOSCOrDeviceControlArgs)) {
            // DCS P1;P2;P3 q: a sixel picture. It may be very long, so it is drawn as it arrives.
            ESC_P_escape = false;
            ESC_P_sixel = true;
            mDcsSequenceMaxLength = MAX_IMAGE_SEQUENCE_LENGTH;
            mSixelReader.begin(mClient, (mColumns - mCursorCol) * cellW, SixelReader.MAX_PIXEL_BYTES);
            continueSequence(mEscapeState);
        } else {
            ESC_P_escape = false;
            if (!appendStringSequenceCodePoint(b)) {
                finishSequence();
            } else {
                continueSequence(mEscapeState);
            }
        }
    }

    /** Whether {@code args} is nothing but digits and {@code ;}, which an empty string is too. */
    private static boolean holdsOnlyNumbers(CharSequence args) {
        for (int i = 0; i < args.length(); i++) {
            char c = args.charAt(i);
            if (c != ';' && (c < '0' || c > '9')) return false;
        }
        return true;
    }

    /**
     * When in {@link #ESC_APC} (APC, Application Program Command) sequence.
     */
    private void doApc(int b) {
        if (b == 27) {
            continueSequence(ESC_APC_ESCAPE);
            return;
        }
        if (mApcSequenceLength == 0 && b == 'G') mApcKitty = true;
        if (++mApcSequenceLength > apcBufferLimit()) {
            // Oversized: swallow the rest up to ST. The old behaviour — dropping the sequence and
            // letting the remaining payload print as text — is exactly the base64 wall bug.
            startApcAbsorb();
            return;
        }
        if (mApcKitty && !mApcKittyBuffered && b == ';') {
            // The control data of a kitty graphics command just ended. Ask the protocol layer how
            // to take the payload: pixel data streams (unbounded by this parser, bounded by the
            // protocol's own 16 MiB transmission limit — kitten icat sends a whole image as one
            // unchunked APC, and real kitty accepts that, so parity means we do too); the small
            // commands stay buffered; a refused command is absorbed, already answered.
            switch (mKittyGraphics.beginStream(mOSCOrDeviceControlArgs.substring(1))) {
                case KittyGraphicsProtocol.STREAM_UPLOAD:
                    mOSCOrDeviceControlArgs.setLength(0);
                    continueSequence(ESC_APC_KITTY_PAYLOAD);
                    return;
                case KittyGraphicsProtocol.STREAM_REJECT:
                    startApcAbsorb();
                    return;
                default:
                    mApcKittyBuffered = true;
                    break;
            }
        }
        mOSCOrDeviceControlArgs.appendCodePoint(b);
    }

    /** The buffered ceiling for the current APC: kitty commands get room, the rest the old bound. */
    private int apcBufferLimit() {
        return mApcKitty ? MAX_KITTY_BUFFERED_APC_LENGTH : MAX_STRING_SEQUENCE_LENGTH;
    }

    /**
     * When in {@link #ESC_APC} (APC, Application Program Command) sequence.
     */
    private void doApcEscape(int b) {
        if (b == '\\') {
            // A String Terminator (ST), ending the APC escape sequence.
            mKittyGraphics.accept(mOSCOrDeviceControlArgs.toString());
            finishSequence();
        } else if (mApcSequenceLength > apcBufferLimit() - 2) {
            // ESC followed by anything other than '\\' is two payload code points.
            startApcAbsorb();
        } else {
            // The Escape character was not the start of a String Terminator (ST),
            // but instead just data inside of the APC escape sequence.
            mApcSequenceLength += 2;
            mOSCOrDeviceControlArgs.append('\033').appendCodePoint(b);
            continueSequence(ESC_APC);
        }
    }

    /** When streaming a kitty graphics payload ({@link #ESC_APC_KITTY_PAYLOAD}). */
    private void doApcKittyPayload(int b) {
        if (b == 27) {
            continueSequence(ESC_APC_KITTY_PAYLOAD_ESCAPE);
        } else if (!mKittyGraphics.streamFeed(b)) {
            startApcAbsorb();
        }
    }

    /** ESC inside a streamed kitty payload: ST finishes; anything else is (invalid) payload. */
    private void doApcKittyPayloadEscape(int b) {
        if (b == '\\') {
            mKittyGraphics.finishStream();
            finishSequence();
            return;
        }
        // A raw ESC is never valid base64, so the decoder refuses it and the client hears EINVAL;
        // the remainder is then absorbed rather than printed.
        if (!mKittyGraphics.streamFeed(27) || !mKittyGraphics.streamFeed(b)) {
            startApcAbsorb();
            return;
        }
        continueSequence(ESC_APC_KITTY_PAYLOAD);
    }

    /** Discard the rest of the current APC up to its String Terminator, printing nothing. */
    private void startApcAbsorb() {
        mOSCOrDeviceControlArgs.setLength(0);
        mApcSequenceLength = 0; // Reused as the absorb counter for the runaway safety net.
        continueSequence(ESC_APC_IGNORE);
    }

    private void doApcIgnore(int b) {
        if (b == 27) {
            continueSequence(ESC_APC_IGNORE_ESCAPE);
        } else if (++mApcSequenceLength > MAX_APC_ABSORB_LENGTH) {
            finishSequence();
        }
    }

    private void doApcIgnoreEscape(int b) {
        if (b == '\\') {
            finishSequence();
        } else {
            mApcSequenceLength += 2;
            continueSequence(ESC_APC_IGNORE);
        }
    }

    private int nextTabStop(int numTabs) {
        final int lastColumn = lineEnd(mCursorCol) - 1;
        for (int i = mCursorCol + 1; i < lastColumn; i++) if (mTabStop[i] && --numTabs == 0)
            return i;
        return lastColumn;
    }

    /**
     * Process byte while in the {@link #ESC_CSI_UNSUPPORTED_PARAMETER_BYTE} or
     * {@link #ESC_CSI_UNSUPPORTED_INTERMEDIATE_BYTE} escape state.
     *
     * Parse unsupported parameter, intermediate and final bytes but ignore them.
     *
     * > For Control Sequence Introducer, ... the ESC [ is followed by
     * > - any number (including none) of "parameter bytes" in the range 0x30–0x3F (ASCII 0–9:;<=>?),
     * > - then by any number of "intermediate bytes" in the range 0x20–0x2F (ASCII space and !"#$%&'()*+,-./),
     * > - then finally by a single "final byte" in the range 0x40–0x7E (ASCII @A–Z[\]^_`a–z{|}~).
     *
     * - https://en.wikipedia.org/wiki/ANSI_escape_code#Control_Sequence_Introducer_commands
     * - https://invisible-island.net/xterm/ecma-48-parameter-format.html#section5.4
     */
    private void doCsiUnsupportedParameterOrIntermediateByte(int b) {
        if (mEscapeState == ESC_CSI_UNSUPPORTED_PARAMETER_BYTE && b >= 0x30 && b <= 0x3F) {
            // Supported `0–9:;>?` or unsupported `<=` parameter byte after an
            // initial unsupported parameter byte in `doCsi()`, or a sequential parameter byte.
            continueSequence(ESC_CSI_UNSUPPORTED_PARAMETER_BYTE);
        } else if (b >= 0x20 && b <= 0x2F) {
            // Optional intermediate byte `!"#$%&'()*+,-./` after parameter or intermediate byte.
            continueSequence(ESC_CSI_UNSUPPORTED_INTERMEDIATE_BYTE);
        } else if (b >= 0x40 && b <= 0x7E) {
            // Final byte `@A–Z[\]^_`a–z{|}~` after parameter or intermediate byte.
            // Calling `unknownSequence()` would log an error with only a final byte, so ignore it for now.
            finishSequence();
        } else {
            unknownSequence(b);
        }
    }

    /** Process byte while in the {@link #ESC_CSI_QUESTIONMARK} escape state. */
    private void doCsiQuestionMark(int b) {
        switch(b) {
            // Selective erase in display (DECSED) - http://www.vt100.net/docs/vt510-rm/DECSED.
            case 'J':
            case // Selective erase in line (DECSEL) - http://vt100.net/docs/vt510-rm/DECSEL.
            'K':
                mAboutToAutoWrap = false;
                int fillChar = ' ';
                int startCol = -1;
                int startRow = -1;
                int endCol = -1;
                int endRow = -1;
                boolean justRow = (b == 'K');
                switch(getArg0(0)) {
                    case // Erase from the active position to the end, inclusive (default).
                    0:
                        startCol = mCursorCol;
                        startRow = mCursorRow;
                        endCol = mColumns;
                        endRow = justRow ? (mCursorRow + 1) : mRows;
                        break;
                    case // Erase from start to the active position, inclusive.
                    1:
                        startCol = 0;
                        startRow = justRow ? mCursorRow : 0;
                        endCol = mCursorCol + 1;
                        endRow = mCursorRow + 1;
                        break;
                    case // Erase all of the display/line.
                    2:
                        startCol = 0;
                        startRow = justRow ? mCursorRow : 0;
                        endCol = mColumns;
                        endRow = justRow ? (mCursorRow + 1) : mRows;
                        break;
                    default:
                        unknownSequence(b);
                        break;
                }
                long style = getStyle();
                for (int row = startRow; row < endRow; row++) {
                    for (int col = startCol; col < endCol; col++) {
                        if ((TextStyle.decodeEffect(mScreen.getStyleAt(row, col)) & TextStyle.CHARACTER_ATTRIBUTE_PROTECTED) == 0)
                            mScreen.setChar(col, row, fillChar, style);
                    }
                }
                break;
            case 'h':
            case 'l':
                if (mArgIndex >= mArgs.length)
                    mArgIndex = mArgs.length - 1;
                for (int i = 0; i <= mArgIndex; i++) doDecSetOrReset(b == 'h', mArgs[i]);
                break;
            case // Device Status Report (DSR, DEC-specific).
            'n':
                switch(getArg0(-1)) {
                    case 6:
                        // Extended Cursor Position (DECXCPR - http://www.vt100.net/docs/vt510-rm/DECXCPR). Page=1.
                        mSession.write(String.format(Locale.US, "\033[?%d;%d;1R", mCursorRow + 1, mCursorCol + 1));
                        break;
                    case 998:
                        // Visibility query, answered whether or not mode 2033 is set.
                        mSession.write(visibilityReport(mViewVisible));
                        break;
                    case 996:
                        // Color preference query, answered whether or not mode 2031 is set:
                        // "CSI ? 997 ; 1 n" for a dark default background, ";2" for a light one.
                        mSession.write(colorPreferenceReport(isDefaultBackgroundDark()));
                        break;
                    default:
                        finishSequence();
                        return;
                }
                break;
            case // XTSMGRAPHICS - "${CSI}?${Pi};${Pa};${Pv}S" set or request graphics attributes.
            'S': {
                // Pi: 1=color registers, 2=sixel geometry. Pa: 1=read, 2=reset, 3=set, 4=read maximum.
                // Reply is "CSI ? Pi ; Ps ; Pv S" with Ps 0=success, 1=bad Pi, 2=bad Pa, 3=failure.
                // Sixel clients (notcurses, libsixel) read these before deciding palette size and image
                // geometry, so a terminal advertising sixel in DA1 should answer rather than swallow it.
                int item = getArg0(0);
                int action = getArg1(0);
                if (item == 1) {
                    // The sixel implementation has a fixed 256 color registers, so read, reset,
                    // set and read-maximum all report that value.
                    mSession.write(action >= 1 && action <= 4 ? "\033[?1;0;256S" : "\033[?1;2;0S");
                } else if (item == 2) {
                    if (action == 1 || action == 4) {
                        mSession.write(String.format(Locale.US, "\033[?2;0;%d;%dS", mColumns * mCellWidthPixels, mRows * mCellHeightPixels));
                    } else {
                        // Geometry follows the screen size and cannot be reset or set.
                        mSession.write("\033[?2;2;0S");
                    }
                } else {
                    mSession.write(String.format(Locale.US, "\033[?%d;1;0S", item));
                }
                break;
            }
            case 'r':
            case 's':
                if (mArgIndex >= mArgs.length)
                    mArgIndex = mArgs.length - 1;
                for (int i = 0; i <= mArgIndex; i++) {
                    int externalBit = mArgs[i];
                    int internalBit = mapDecSetBitToInternalBit(externalBit);
                    if (internalBit == -1) {
                        Logger.logWarn(mClient, LOG_TAG, "Ignoring request to save/recall decset bit=" + externalBit);
                    } else {
                        if (b == 's') {
                            mSavedDecSetFlags |= internalBit;
                        } else {
                            doDecSetOrReset((mSavedDecSetFlags & internalBit) != 0, externalBit);
                        }
                    }
                }
                break;
            case 'u':
                // "CSI ? u" - the kitty keyboard protocol query. An application detects support by
                // sending this followed by a primary device attributes request: an answer to the
                // second with none to the first means the protocol is not implemented.
                mSession.write("\033[?" + getKeyboardFlags() + "u");
                break;
            case '$':
                continueSequence(ESC_CSI_QUESTIONMARK_ARG_DOLLAR);
                return;
            default:
                parseArg(b);
        }
    }

    public void doDecSetOrReset(boolean setting, int externalBit) {
        int internalBit = mapDecSetBitToInternalBit(externalBit);
        if (internalBit != -1) {
            setDecsetinternalBit(internalBit, setting);
        }
        switch(externalBit) {
            case // Application Cursor Keys (DECCKM).
            1:
                break;
            case // Set: 132 column mode (. Reset: 80 column mode. ANSI name: DECCOLM.
            3:
                // We don't actually set/reset 132 cols, but we do want the side effects
                // (FIXME: Should only do this if the 95 DECSET bit (DECNCSM) is set, and if changing value?):
                // Sets the left, right, top and bottom scrolling margins to their default positions, which is important for
                // the "reset" utility to really reset the terminal:
                mLeftMargin = mTopMargin = 0;
                mBottomMargin = mRows;
                mRightMargin = mColumns;
                // "DECCOLM resets vertical split screen mode (DECLRMM) to unavailable":
                setDecsetinternalBit(DECSET_BIT_LEFTRIGHT_MARGIN_MODE, false);
                // "Erases all data in page memory":
                blockClear(0, 0, mColumns, mRows);
                setCursorRowCol(0, 0);
                break;
            case // DECSCLM-Scrolling Mode. Ignore.
            4:
                break;
            case // Reverse video. No action.
            5:
                break;
            case // Set: Origin Mode. Reset: Normal Cursor Mode. Ansi name: DECOM.
            6:
                if (setting)
                    setCursorPosition(0, 0);
                break;
            // Wrap-around bit, not specific action.
            case 7:
            // Auto-repeat Keys (DECARM). Do not implement.
            case 8:
            // X10 mouse reporting - outdated. Do not implement.
            case 9:
            // Control cursor blinking - ignore.
            case 12:
            case // Hide/show cursor - no action needed, renderer will check with shouldCursorBeVisible().
            25:
                if (mClient != null)
                    mClient.onTerminalCursorStateChange(setting);
                break;
            // Allow 80 => 132 Mode, ignore.
            case 40:
            // TODO: Reverse wrap-around. Implement???
            case 45:
            case // Application keypad (DECNKM).
            66:
                break;
            case // Left and right margin mode (DECLRMM).
            69:
                if (!setting) {
                    mLeftMargin = 0;
                    mRightMargin = mColumns;
                }
                break;
            case 1000:
            case 1001:
            case 1002:
            case 1003:
            case 1004:
            // UTF-8 mouse mode, ignore.
            case 1005:
            // SGR Mouse Mode
            case 1006:
            case 1015:
            // SGR-Pixels Mouse Mode
            case 1016:
            case // Interpret "meta" key, sets eighth bit.
            1034:
                break;
            case // Set: Save cursor as in DECSC. Reset: Restore cursor as in DECRC.
            1048:
                if (setting)
                    saveCursor();
                else
                    restoreCursor();
                break;
            case 47:
            case 1047:
            case 1049:
                {
                    // Set: Save cursor as in DECSC and use Alternate Screen Buffer, clearing it first.
                    // Reset: Use Normal Screen Buffer and restore cursor as in DECRC.
                    TerminalBuffer newScreen = setting ? mAltBuffer : mMainBuffer;
                    if (newScreen != mScreen) {
                        mKittyGraphics.screenSwitched();
                        // The alternate screen is blanked as it is entered and forgotten as it is
                        // left, and its pictures with it: they are a layer over its cells, which
                        // the blanking below does not reach.
                        if (mAltBuffer.deleteKittyImages(-1, true) > 0) mKittyPlacementGeneration++;
                        clearExtraCursors();
                        boolean resized = !(newScreen.mColumns == mColumns && newScreen.mScreenRows == mRows);
                        if (setting)
                            saveCursor();
                        mScreen = newScreen;
                        resetGraphemeTracking();
                        if (!setting) {
                            int col = mSavedStateMain.mSavedCursorCol;
                            int row = mSavedStateMain.mSavedCursorRow;
                            restoreCursor();
                            if (resized) {
                                // Restore cursor position _not_ clipped to current screen (let resizeScreen() handle that):
                                mCursorCol = col;
                                mCursorRow = row;
                                mAboutToAutoWrap = mSavedStateMain.mSavedAboutToAutoWrap;
                            }
                        }
                        // Check if buffer size needs to be updated:
                        if (resized)
                            resizeScreen();
                        // Clear new screen if alt buffer:
                        if (newScreen == mAltBuffer)
                            newScreen.blockSet(0, 0, mColumns, mRows, ' ', getStyle());
                    }
                    break;
                }
            case 2004:
                // Bracketed paste mode - setting bit is enough.
                break;
            case 2026:
                // Synchronized output. Setting it starts the hold and arms its timeout; resetting it
                // ends the hold and hands the client the one update the whole frame is worth.
                if (setting) {
                    // A hold that ran out without anyone asking still ended then, and a window
                    // kept open past its hold for a picture still arriving ends with the next
                    // update: either is sealed before the new one can collect anything.
                    long now = System.currentTimeMillis();
                    if (mSynchronizedUpdateDeadline == 0 || now >= mSynchronizedUpdateDeadline)
                        mKittyGraphics.endSynchronizedWindow();
                    mSynchronizedUpdateDeadline = now + mSynchronizedUpdateTimeoutMillis;
                } else {
                    mSynchronizedUpdateDeadline = 0;
                    // Sealed first, so a window with nothing left to decode is part of this update.
                    mKittyGraphics.endSynchronizedWindow();
                    mSession.onScreenChanged();
                }
                break;
            case 2031:
                // Color preference notifications. Enabling primes the remembered class so that the
                // first flip after this point is reported and the current state is not re-announced.
                if (setting)
                    mLastReportedDark = isDefaultBackgroundDark();
                break;
            case 2048:
                // In-band resize notifications. Enabling reports the current size at once, so a
                // program that just asked does not have to wait for a resize to learn it.
                if (setting)
                    sendInBandResizeReport();
                break;
            case 2033:
                // Visibility reports. Every set reports the current state, even when already on.
                if (setting)
                    mSession.write(visibilityReport(mViewVisible));
                break;
            case 7727:
                // Dictation marks - setting bit is enough, the dictation code reads it.
                break;
            case 5522:
                // Paste events - setting bit is enough, the client's paste reads it.
                break;
            case 5523:
                // Touch reports - setting bit is enough, the view's touch handling reads it.
                break;
            default:
                unknownParameter(externalBit);
                break;
        }
    }

    /**
     * Process byte while in the {@link #ESC_CSI_EQUAL} escape state, "ESC [ =".
     * <p>
     * Only the kitty keyboard protocol's "CSI = flags ; mode u" is implemented; other sequences with
     * this parameter byte are ignored as before.
     * </p>
     */
    /**
     * Process byte while in the {@link #ESC_CSI_HASH} escape state, "ESC [ ... #": the xterm color
     * stack, which a program uses to borrow the palette and hand it back.
     *
     * <ul>
     * <li>{@code CSI Ps # P} — XTPUSHCOLORS, save the palette, optionally into a given slot.</li>
     * <li>{@code CSI Ps # Q} — XTPOPCOLORS, restore it.</li>
     * <li>{@code CSI # R} — XTREPORTCOLORS, answer "CSI ? index ; count # Q".</li>
     * </ul>
     */
    private void doCsiHash(int b) {
        switch(b) {
            case 'P':
                mColors.pushPalette(getArg0(0));
                break;
            case 'Q':
                if (mColors.popPalette(getArg0(0))) {
                    mSession.onColorsChanged();
                    notifyColorPreferenceIfChanged();
                }
                break;
            case 'R':
                mSession.write(String.format(Locale.US, "\033[?%d;%d#Q",
                    mColors.getColorStackIndex(), mColors.getColorStackCount()));
                break;
            default:
                parseArg(b);
        }
    }

    private void doCsiEqual(int b) {
        switch(b) {
            case 'u':
                setKeyboardFlags(getArg0(0), getArg1(1));
                break;
            default:
                parseArg(b);
        }
    }

    /** Process byte while in the {@link #ESC_CSI_LESSTHAN} escape state, "ESC [ &lt;". */
    private void doCsiLessThan(int b) {
        switch(b) {
            case // "CSI < number u" - pop that many keyboard mode stack entries, one by default.
            'u':
                keyboardModes().pop(Math.max(1, getArg0(1)));
                break;
            default:
                parseArg(b);
        }
    }

    private void doCsiBiggerThan(int b) {
        switch(b) {
            case // "CSI > flags u" - push the current keyboard flags and apply new ones.
            'u':
                keyboardModes().push(getArg0(0) & KittyKeyEncoder.FLAGS_MASK);
                break;
            case // "${CSI}>0q" - XTVERSION, report terminal name and version.
            'q':
                if (getArg0(0) == 0) {
                    // Response format is DCS > | text ST, matching xterm/kitty/foot ("name(version)").
                    mSession.write("\033P>|" + sXtVersionName + "\033\\");
                } else {
                    unknownSequence(b);
                }
                break;
            case // "${CSI}>c" or "${CSI}>c". Secondary Device Attributes (DA2).
            'c':
                // Originally this was used for the terminal to respond with "identification code, firmware version level,
                // and hardware options" (http://vt100.net/docs/vt510-rm/DA2), with the first "41" meaning the VT420
                // terminal type. This is not used anymore, but the second version level field has been changed by xterm
                // to mean it's release number ("patch numbers" listed at http://invisible-island.net/xterm/xterm.log.html),
                // and some applications use it as a feature check:
                // * tmux used to have a "xterm won't reach version 500 for a while so set that as the upper limit" check,
                // and then check "xterm_version > 270" if rectangular area operations such as DECCRA could be used.
                // * vim checks xterm version number >140 for "Request termcap/terminfo string" functionality >276 for SGR
                // mouse report.
                // The third number is a keyboard identifier not used nowadays.
                mSession.write("\033[>41;320;0c");
                break;
            case 'm':
                // https://bugs.launchpad.net/gnome-terminal/+bug/96676/comments/25
                // Depending on the first number parameter, this can set one of the xterm resources
                // modifyKeyboard, modifyCursorKeys, modifyFunctionKeys and modifyOtherKeys.
                // http://invisible-island.net/xterm/manpage/xterm.html#RESOURCES
                // * modifyKeyboard (parameter=1):
                // Normally xterm makes a special case regarding modifiers (shift, control, etc.) to handle special keyboard
                // layouts (legacy and vt220). This is done to provide compatible keyboards for DEC VT220 and related
                // terminals that implement user-defined keys (UDK).
                // The bits of the resource value selectively enable modification of the given category when these keyboards
                // are selected. The default is "0":
                // (0) The legacy/vt220 keyboards interpret only the Control-modifier when constructing numbered
                // function-keys. Other special keys are not modified.
                // (1) allows modification of the numeric keypad
                // (2) allows modification of the editing keypad
                // (4) allows modification of function-keys, overrides use of Shift-modifier for UDK.
                // (8) allows modification of other special keys
                // * modifyCursorKeys (parameter=2):
                // Tells how to handle the special case where Control-, Shift-, Alt- or Meta-modifiers are used to add a
                // parameter to the escape sequence returned by a cursor-key. The default is "2".
                // - Set it to -1 to disable it.
                // - Set it to 0 to use the old/obsolete behavior.
                // - Set it to 1 to prefix modified sequences with CSI.
                // - Set it to 2 to force the modifier to be the second parameter if it would otherwise be the first.
                // - Set it to 3 to mark the sequence with a ">" to hint that it is private.
                // * modifyFunctionKeys (parameter=3):
                // Tells how to handle the special case where Control-, Shift-, Alt- or Meta-modifiers are used to add a
                // parameter to the escape sequence returned by a (numbered) function-
                // key. The default is "2". The resource values are similar to modifyCursorKeys:
                // Set it to -1 to permit the user to use shift- and control-modifiers to construct function-key strings
                // using the normal encoding scheme.
                // - Set it to 0 to use the old/obsolete behavior.
                // - Set it to 1 to prefix modified sequences with CSI.
                // - Set it to 2 to force the modifier to be the second parameter if it would otherwise be the first.
                // - Set it to 3 to mark the sequence with a ">" to hint that it is private.
                // If modifyFunctionKeys is zero, xterm uses Control- and Shift-modifiers to allow the user to construct
                // numbered function-keys beyond the set provided by the keyboard:
                // (Control) adds the value given by the ctrlFKeys resource.
                // (Shift) adds twice the value given by the ctrlFKeys resource.
                // (Control/Shift) adds three times the value given by the ctrlFKeys resource.
                //
                // As a special case, legacy (when oldFunctionKeys is true) or vt220 (when sunKeyboard is true)
                // keyboards interpret only the Control-modifier when constructing numbered function-keys.
                // This is done to provide compatible keyboards for DEC VT220 and related terminals that
                // implement user-defined keys (UDK).
                // * modifyOtherKeys (parameter=4):
                // Like modifyCursorKeys, tells xterm to construct an escape sequence for other keys (such as "2") when
                // modified by Control-, Alt- or Meta-modifiers. This feature does not apply to function keys and
                // well-defined keys such as ESC or the control keys. The default is "0".
                // (0) disables this feature.
                // (1) enables this feature for keys except for those with well-known behavior, e.g., Tab, Backarrow and
                // some special control character cases, e.g., Control-Space to make a NUL.
                // (2) enables this feature for keys including the exceptions listed.
                Logger.logError(mClient, LOG_TAG, "(ignored) CSI > MODIFY RESOURCE: " + getArg0(-1) + " to " + getArg1(-1));
                break;
            case ' ':
                continueSequence(ESC_CSI_BIGGERTHAN_ARGS_SPACE);
                break;
            default:
                parseArg(b);
                break;
        }
    }

    /** Implements kitty's CSI &gt; ... SPACE q multiple-cursors protocol. */
    private void processExtraCursorSequence() {
        if (mArgs[0] < 0) {
            mSession.write("\033[>1;2;3;29;30;40;100;101 q");
            return;
        }
        int operation = mArgs[0];
        if (mArgIndex == 0) {
            if (operation == 100) writeExtraCursorQuery();
            else if (operation == 101) writeExtraCursorColorQuery();
            return;
        }
        int groupStart = 1;
        for (int i = 2; i <= mArgIndex + 1; i++) {
            boolean boundary = i > mArgIndex || (mArgsSubParamsBitSet & (1 << i)) == 0;
            if (boundary) {
                applyExtraCursorGroup(operation, groupStart, i);
                groupStart = i;
            }
        }
        rebuildExtraCursorSnapshot();
    }

    private void applyExtraCursorGroup(int operation, int start, int end) {
        int count = end - start;
        if (operation == 30 || operation == 40) {
            if (count <= 0) return;
            ExtraCursorColor color = operation == 40 ? mExtraCursorColor : mExtraCursorTextColor;
            int type = mArgs[start];
            if (type == 0 || type == 1) {
                color.type = type;
                color.value = 0;
            } else if (type == 2 && count >= 4) {
                color.type = 2;
                color.value = 0xff000000 | ((mArgs[start + 1] & 0xff) << 16)
                    | ((mArgs[start + 2] & 0xff) << 8) | (mArgs[start + 3] & 0xff);
            } else if (type == 5 && count >= 2) {
                color.type = 5;
                color.value = mArgs[start + 1] & 0xff;
            }
            return;
        }
        if (operation != 0 && operation != 1 && operation != 2
            && operation != 3 && operation != 29) return;
        int shape = operation;
        int coordinateType = count == 0 ? -1 : mArgs[start];
        if (coordinateType == 0) {
            setExtraCursor(mCursorRow, mCursorCol, shape);
        } else if (coordinateType == 2) {
            for (int i = start + 1; i + 1 < end; i += 2) {
                setExtraCursor(mArgs[i] - 1, mArgs[i + 1] - 1, shape);
            }
        } else if (coordinateType == 4) {
            if (count < 5) {
                setExtraCursorRectangle(0, 0, mRows - 1, mColumns - 1, shape);
            } else {
                for (int i = start + 1; i + 3 < end; i += 4) {
                    setExtraCursorRectangle(mArgs[i] - 1, mArgs[i + 1] - 1,
                        mArgs[i + 2] - 1, mArgs[i + 3] - 1, shape);
                }
            }
        }
    }

    private void setExtraCursor(int row, int col, int shape) {
        if (row < 0 || row >= mRows || col < 0 || col >= mColumns) return;
        int key = (row << 16) | col;
        if (shape == 0) mExtraCursors.remove(key);
        else mExtraCursors.put(key, new ExtraCursor(row, col, shape));
    }

    private void setExtraCursorRectangle(int top, int left, int bottom, int right, int shape) {
        top = Math.max(0, top);
        left = Math.max(0, left);
        bottom = Math.min(mRows - 1, bottom);
        right = Math.min(mColumns - 1, right);
        if (bottom < top || right < left) return;
        for (int row = top; row <= bottom; row++) {
            for (int col = left; col <= right; col++) setExtraCursor(row, col, shape);
        }
    }

    private void rebuildExtraCursorSnapshot() {
        mExtraCursorSnapshot = mExtraCursors.values().toArray(new ExtraCursor[0]);
    }

    private void clearExtraCursors() {
        if (mExtraCursors.isEmpty()) return;
        mExtraCursors.clear();
        mExtraCursorSnapshot = new ExtraCursor[0];
    }

    private void writeExtraCursorQuery() {
        StringBuilder response = new StringBuilder("\033[>100");
        for (ExtraCursor cursor : mExtraCursorSnapshot) {
            response.append(';').append(cursor.shape).append(":2:")
                .append(cursor.row + 1).append(':').append(cursor.col + 1);
        }
        mSession.write(response.append(" q").toString());
    }

    private void writeExtraCursorColorQuery() {
        mSession.write("\033[>101;30:" + serializeExtraCursorColor(mExtraCursorTextColor)
            + ";40:" + serializeExtraCursorColor(mExtraCursorColor) + " q");
    }

    private static String serializeExtraCursorColor(ExtraCursorColor color) {
        if (color.type == 1) return "1";
        if (color.type == 5) return "5:" + color.value;
        if (color.type == 2) return "2:" + ((color.value >> 16) & 0xff) + ':'
            + ((color.value >> 8) & 0xff) + ':' + (color.value & 0xff);
        return "0";
    }

    public ExtraCursor[] getExtraCursors() {
        return mExtraCursorSnapshot;
    }

    public ExtraCursorColor getExtraCursorColor() {
        return mExtraCursorColor;
    }

    public ExtraCursorColor getExtraCursorTextColor() {
        return mExtraCursorTextColor;
    }

    private void startEscapeSequence() {
        mEscapeState = ESC;
        mCsiSequenceLength = 0;
        mApcSequenceLength = 0;
        mDcsSequenceLength = 0;
        mDcsSequenceMaxLength = MAX_STRING_SEQUENCE_LENGTH;
        mArgIndex = 0;
        Arrays.fill(mArgs, -1);
        mArgsSubParamsBitSet = 0;
    }

    private void doLinefeed() {
        boolean belowScrollingRegion = mCursorRow >= mBottomMargin;
        int newCursorRow = mCursorRow + 1;
        if (belowScrollingRegion) {
            // Move down (but not scroll) as long as we are above the last row.
            if (mCursorRow != mRows - 1) {
                setCursorRow(newCursorRow);
            }
        } else {
            if (newCursorRow == mBottomMargin) {
                scrollDownOneLine();
                newCursorRow = mBottomMargin - 1;
            }
            setCursorRow(newCursorRow);
        }
    }

    private void continueSequence(int state) {
        mEscapeState = state;
        mContinueSequence = true;
    }

    private void doEscPound(int b) {
        switch(b) {
            case // Esc # 8 - DEC screen alignment test - fill screen with E's.
            '8':
                mScreen.blockSet(0, 0, mColumns, mRows, 'E', getStyle());
                break;
            default:
                unknownSequence(b);
                break;
        }
    }

    /**
     * Encountering a character in the {@link #ESC} state.
     */
    private void doEsc(int b) {
        switch(b) {
            case '#':
                continueSequence(ESC_POUND);
                break;
            case '(':
                continueSequence(ESC_SELECT_LEFT_PAREN);
                break;
            case ')':
                continueSequence(ESC_SELECT_RIGHT_PAREN);
                break;
            case // Back index (http://www.vt100.net/docs/vt510-rm/DECBI). Move left, insert blank column if start.
            '6':
                if (mCursorCol != mLeftMargin) {
                    // Left of the margin it moves too, and at the edge of the screen it stays.
                    if (mCursorCol > 0) mCursorCol--;
                    mAboutToAutoWrap = false;
                } else {
                    int rows = mBottomMargin - mTopMargin;
                    mScreen.blockCopy(mLeftMargin, mTopMargin, mRightMargin - mLeftMargin - 1, rows, mLeftMargin + 1, mTopMargin);
                    mScreen.blockSet(mLeftMargin, mTopMargin, 1, rows, ' ', TextStyle.encode(mForeColor, mBackColor, 0));
                }
                break;
            case // DECSC save cursor - http://www.vt100.net/docs/vt510-rm/DECSC
            '7':
                saveCursor();
                break;
            case // DECRC restore cursor - http://www.vt100.net/docs/vt510-rm/DECRC
            '8':
                restoreCursor();
                break;
            case // Forward Index (http://www.vt100.net/docs/vt510-rm/DECFI). Move right, insert blank column if end.
            '9':
                if (mCursorCol != mRightMargin - 1) {
                    if (mCursorCol < mColumns - 1) mCursorCol++;
                    mAboutToAutoWrap = false;
                } else {
                    int rows = mBottomMargin - mTopMargin;
                    mScreen.blockCopy(mLeftMargin + 1, mTopMargin, mRightMargin - mLeftMargin - 1, rows, mLeftMargin, mTopMargin);
                    mScreen.blockSet(mRightMargin - 1, mTopMargin, 1, rows, ' ', TextStyle.encode(mForeColor, mBackColor, 0));
                }
                break;
            case // RIS - Reset to Initial State (http://vt100.net/docs/vt510-rm/RIS).
            'c':
                reset();
                mMainBuffer.clearTranscript();
                blockClear(0, 0, mColumns, mRows);
                setCursorPosition(0, 0);
                break;
            case // INDEX
            'D':
                doLinefeed();
                break;
            case // Next line (http://www.vt100.net/docs/vt510-rm/NEL).
            'E':
                setCursorCol(isDecsetInternalBitSet(DECSET_BIT_ORIGIN_MODE) ? mLeftMargin : 0);
                doLinefeed();
                break;
            case // Cursor to lower-left corner of screen
            'F':
                setCursorRowCol(mBottomMargin - 1, 0);
                break;
            case // Tab set
            'H':
                mTabStop[mCursorCol] = true;
                break;
            case // "${ESC}M" - reverse index (RI).
            'M':
                // http://www.vt100.net/docs/vt100-ug/chapter3.html: "Move the active position to the same horizontal
                // position on the preceding line. If the active position is at the top margin, a scroll down is performed".
                if (mCursorRow <= mTopMargin) {
                    scrollRegionDown(1);
                } else {
                    mCursorRow--;
                }
                break;
            // SS2, ignore.
            case 'N':
            case // SS3, ignore.
            '0':
                break;
            case // Device control string
            'P':
                clearStringSequenceArgs();
                ESC_P_escape = false;
                mDcsSequenceLength = 0;
                mDcsSequenceMaxLength = MAX_STRING_SEQUENCE_LENGTH;
                continueSequence(ESC_P);
                break;
            case '[':
                mCsiSequenceLength = 0;
                continueSequence(ESC_CSI);
                break;
            case // DECKPAM
            '=':
                setDecsetinternalBit(DECSET_BIT_APPLICATION_KEYPAD, true);
                break;
            case // OSC
            ']':
                clearStringSequenceArgs();
                continueSequence(ESC_OSC);
                break;
            case '_': // APC - Application Program Command.
                clearStringSequenceArgs();
                mApcSequenceLength = 0;
                continueSequence(ESC_APC);
                break;
            default:
                unknownSequence(b);
                break;
        }
    }

    /**
     * DECSC save cursor - http://www.vt100.net/docs/vt510-rm/DECSC . See {@link #restoreCursor()}.
     */
    private void saveCursor() {
        SavedScreenState state = (mScreen == mMainBuffer) ? mSavedStateMain : mSavedStateAlt;
        state.mSavedCursorRow = mCursorRow;
        state.mSavedCursorCol = mCursorCol;
        state.mSavedEffect = mEffect;
        state.mSavedForeColor = mForeColor;
        state.mSavedBackColor = mBackColor;
        state.mSavedUnderlineStyle = mUnderlineStyle;
        state.mSavedUnderlineColor = mUnderlineColor;
        state.mSavedDecFlags = mCurrentDecSetFlags;
        state.mSavedOnFilledRow = mAboutToAutoWrap && mCursorCol == mFilledRowCursorCol
            && mCursorRow == mFilledRowCursorRow;
        state.mSavedAboutToAutoWrap = state.mSavedOnFilledRow
            || (mAboutToAutoWrap && mCursorCol == lineEnd(mCursorCol) - 1);
        state.mUseLineDrawingG0 = mUseLineDrawingG0;
        state.mUseLineDrawingG1 = mUseLineDrawingG1;
        state.mUseLineDrawingUsesG0 = mUseLineDrawingUsesG0;
    }

    /**
     * DECRS restore cursor - http://www.vt100.net/docs/vt510-rm/DECRC. See {@link #saveCursor()}.
     */
    private void restoreCursor() {
        SavedScreenState state = (mScreen == mMainBuffer) ? mSavedStateMain : mSavedStateAlt;
        setCursorRowCol(state.mSavedCursorRow, state.mSavedCursorCol);
        mAboutToAutoWrap = state.mSavedAboutToAutoWrap && mCursorCol == state.mSavedCursorCol
            && (state.mSavedOnFilledRow || mCursorCol == lineEnd(mCursorCol) - 1);
        final boolean onFilledRow = mAboutToAutoWrap && state.mSavedOnFilledRow;
        mFilledRowCursorCol = onFilledRow ? mCursorCol : -1;
        mFilledRowCursorRow = onFilledRow ? mCursorRow : -1;
        mEffect = state.mSavedEffect;
        mForeColor = state.mSavedForeColor;
        mBackColor = state.mSavedBackColor;
        mUnderlineStyle = state.mSavedUnderlineStyle;
        mUnderlineColor = state.mSavedUnderlineColor;
        int mask = (DECSET_BIT_AUTOWRAP | DECSET_BIT_ORIGIN_MODE);
        mCurrentDecSetFlags = (mCurrentDecSetFlags & ~mask) | (state.mSavedDecFlags & mask);
        mUseLineDrawingG0 = state.mUseLineDrawingG0;
        mUseLineDrawingG1 = state.mUseLineDrawingG1;
        mUseLineDrawingUsesG0 = state.mUseLineDrawingUsesG0;
    }

    /**
     * Following a CSI - Control Sequence Introducer, "\033[". {@link #ESC_CSI}.
     */
    private void doCsi(int b) {
        switch(b) {
            case '!':
                continueSequence(ESC_CSI_EXCLAMATION);
                break;
            case '"':
                continueSequence(ESC_CSI_DOUBLE_QUOTE);
                break;
            case '\'':
                continueSequence(ESC_CSI_SINGLE_QUOTE);
                break;
            case '$':
                continueSequence(ESC_CSI_DOLLAR);
                break;
            case '#':
                continueSequence(ESC_CSI_HASH);
                break;
            case '*':
                continueSequence(ESC_CSI_ARGS_ASTERIX);
                break;
            case '@':
                {
                    // "CSI{n}@" - Insert ${n} space characters (ICH) - http://www.vt100.net/docs/vt510-rm/ICH.
                    mAboutToAutoWrap = false;
                    int columnsAfterCursor = mColumns - mCursorCol;
                    int spacesToInsert = Math.min(getArg0(1), columnsAfterCursor);
                    int charsToMove = columnsAfterCursor - spacesToInsert;
                    mScreen.blockCopy(mCursorCol, mCursorRow, charsToMove, 1, mCursorCol + spacesToInsert, mCursorRow);
                    blockClear(mCursorCol, mCursorRow, spacesToInsert);
                }
                break;
            case // "CSI${n}A" - Cursor up (CUU) ${n} rows.
            'A':
                setCursorRow(Math.max(0, mCursorRow - getArg0(1)));
                break;
            case // "CSI${n}B" - Cursor down (CUD) ${n} rows.
            'B':
                setCursorRow(Math.min(mRows - 1, mCursorRow + getArg0(1)));
                break;
            // "CSI${n}C" - Cursor forward (CUF).
            case 'C':
            case // "CSI${n}a" - Horizontal position relative (HPR). From ISO-6428/ECMA-48.
            'a':
                setCursorCol(Math.min(lineEnd(mCursorCol) - 1, mCursorCol + getArg0(1)));
                break;
            case // "CSI${n}D" - Cursor backward (CUB) ${n} columns.
            'D':
                setCursorCol(Math.max(mLeftMargin, mCursorCol - getArg0(1)));
                break;
            case // "CSI{n}E - Cursor Next Line (CNL). From ISO-6428/ECMA-48.
            'E':
                setCursorPosition(0, mCursorRow + getArg0(1));
                break;
            case // "CSI{n}F - Cursor Previous Line (CPL). From ISO-6428/ECMA-48.
            'F':
                setCursorPosition(0, mCursorRow - getArg0(1));
                break;
            case // "CSI${n}G" - Cursor horizontal absolute (CHA) to column ${n}.
            'G':
                setCursorCol(Math.min(Math.max(1, getArg0(1)), mColumns) - 1);
                break;
            // "${CSI}${ROW};${COLUMN}H" - Cursor position (CUP).
            case 'H':
            case // "${CSI}${ROW};${COLUMN}f" - Horizontal and Vertical Position (HVP).
            'f':
                setCursorPosition(getArg1(1) - 1, getArg0(1) - 1);
                break;
            case // Cursor Horizontal Forward Tabulation (CHT). Move the active position n tabs forward.
            'I':
                setCursorCol(nextTabStop(getArg0(1)));
                break;
            case // "${CSI}${0,1,2,3}J" - Erase in Display (ED)
            'J':
                // ED ignores the scrolling margins.
                switch(getArg0(0)) {
                    case // Erase from the active position to the end of the screen, inclusive (default).
                    0:
                        blockClear(mCursorCol, mCursorRow, mColumns - mCursorCol);
                        blockClear(0, mCursorRow + 1, mColumns, mRows - (mCursorRow + 1));
                        break;
                    case // Erase from start of the screen to the active position, inclusive.
                    1:
                        blockClear(0, 0, mColumns, mCursorRow);
                        blockClear(0, mCursorRow, mCursorCol + 1);
                        break;
                    case // Erase all of the display - all lines are erased, changed to single-width, and the cursor does not
                    2:
                        // move..
                        mKittyGraphics.screenCleared();
                        blockClear(0, 0, mColumns, mRows);
                        clearExtraCursors();
                        break;
                    case // Delete all lines saved in the scrollback buffer (xterm etc)
                    3:
                        mMainBuffer.clearTranscript();
                        clearExtraCursors();
                        break;
                    case // xterm extension: erase the display and saved lines.
                    22:
                        clearExtraCursors();
                        break;
                    default:
                        unknownSequence(b);
                        return;
                }
                mAboutToAutoWrap = false;
                break;
            case // "CSI{n}K" - Erase in line (EL).
            'K':
                switch(getArg0(0)) {
                    case // Erase from the cursor to the end of the line, inclusive (default)
                    0:
                        blockClear(mCursorCol, mCursorRow, mColumns - mCursorCol);
                        break;
                    case // Erase from the start of the screen to the cursor, inclusive.
                    1:
                        blockClear(0, mCursorRow, mCursorCol + 1);
                        break;
                    case // Erase all of the line.
                    2:
                        blockClear(0, mCursorRow, mColumns);
                        break;
                    default:
                        unknownSequence(b);
                        return;
                }
                mAboutToAutoWrap = false;
                break;
            case // "${CSI}{N}L" - insert ${N} lines (IL).
            'L':
                {
                    int linesAfterCursor = mBottomMargin - mCursorRow;
                    int linesToInsert = Math.min(getArg0(1), linesAfterCursor);
                    if (linesToInsert > 0) mScreen.shiftRows(mCursorRow, mBottomMargin, linesToInsert, getStyle());
                }
                break;
            case // "${CSI}${N}M" - delete N lines (DL).
            'M':
                {
                    mAboutToAutoWrap = false;
                    int linesAfterCursor = mBottomMargin - mCursorRow;
                    int linesToDelete = Math.min(getArg0(1), linesAfterCursor);
                    if (linesToDelete > 0) mScreen.shiftRows(mCursorRow, mBottomMargin, -linesToDelete, getStyle());
                }
                break;
            case // "${CSI}{N}P" - delete ${N} characters (DCH).
            'P':
                {
                    // http://www.vt100.net/docs/vt510-rm/DCH: "If ${N} is greater than the number of characters between the
                    // cursor and the right margin, then DCH only deletes the remaining characters.
                    // As characters are deleted, the remaining characters between the cursor and right margin move to the left.
                    // Character attributes move with the characters. The terminal adds blank spaces with no visual character
                    // attributes at the right margin. DCH has no effect outside the scrolling margins."
                    mAboutToAutoWrap = false;
                    int cellsAfterCursor = mColumns - mCursorCol;
                    int cellsToDelete = Math.min(getArg0(1), cellsAfterCursor);
                    int cellsToMove = cellsAfterCursor - cellsToDelete;
                    mScreen.blockCopy(mCursorCol + cellsToDelete, mCursorRow, cellsToMove, 1, mCursorCol, mCursorRow);
                    blockClear(mCursorCol + cellsToMove, mCursorRow, cellsToDelete);
                }
                break;
            case 'S':
                {
                    // "${CSI}${N}S" - scroll up ${N} lines (default = 1) (SU).
                    final int linesToScroll = getArg0(1);
                    for (int i = 0; i < linesToScroll; i++) scrollDownOneLine();
                    break;
                }
            case 'T':
                if (mArgIndex == 0) {
                    // "${CSI}${N}T" - Scroll down N lines (default = 1) (SD).
                    // http://vt100.net/docs/vt510-rm/SD: "N is the number of lines to move the user window up in page
                    // memory. N new lines appear at the top of the display. N old lines disappear at the bottom of the
                    // display. You cannot pan past the top margin of the current page".
                    scrollRegionDown(Math.min(mBottomMargin - mTopMargin, getArg0(1)));
                } else {
                    // "${CSI}${func};${startx};${starty};${firstrow};${lastrow}T" - initiate highlight mouse tracking.
                    unimplementedSequence(b);
                }
                break;
            case // "${CSI}${N}X" - Erase ${N:=1} character(s) (ECH). FIXME: Clears character attributes?
            'X':
                mAboutToAutoWrap = false;
                mScreen.blockSet(mCursorCol, mCursorRow, Math.min(getArg0(1), mColumns - mCursorCol), 1, ' ', getStyle());
                break;
            case // Cursor Backward Tabulation (CBT). Move the active position n tabs backward.
            'Z':
                int numberOfTabs = getArg0(1);
                int newCol = mLeftMargin;
                for (int i = mCursorCol - 1; i >= 0; i--) if (mTabStop[i]) {
                    if (--numberOfTabs == 0) {
                        newCol = Math.max(i, mLeftMargin);
                        break;
                    }
                }
                if (newCol != mCursorCol) mAboutToAutoWrap = false;
                mCursorCol = newCol;
                break;
            case '?': // Esc [ ? -- start of a private parameter byte
                continueSequence(ESC_CSI_QUESTIONMARK);
                break;
            case '>': // "Esc [ >" -- start of a private parameter byte
                continueSequence(ESC_CSI_BIGGERTHAN);
                break;
            case '<': // "Esc [ <" -- start of a private parameter byte
                continueSequence(ESC_CSI_LESSTHAN);
                break;
            case '=': // "Esc [ =" -- start of a private parameter byte
                continueSequence(ESC_CSI_EQUAL);
                break;
            case '`': // Horizontal position absolute (HPA - http://www.vt100.net/docs/vt510-rm/HPA).
                setCursorColRespectingOriginMode(getArg0(1) - 1);
                break;
            case // Repeat the preceding graphic character Ps times (REP).
            'b':
                final int numRepeat = getArg0(1);
                if (mLastTextBlockText != null) {
                    // The last thing written was a sized block, so that is what repeats.
                    final String repeatedText = mLastTextBlockText;
                    final int repeatedRecord = mLastTextBlockRecord;
                    for (int i = 0; i < numRepeat; i++) writeTextSizeBlock(repeatedText, repeatedRecord);
                    break;
                }
                if (mLastEmittedCodePoint == -1)
                    break;
                for (int i = 0; i < numRepeat; i++) emitCodePoint(mLastEmittedCodePoint);
                break;
            case // Primary Device Attributes (http://www.vt100.net/docs/vt510-rm/DA1) if argument is missing or zero.
            'c':
                // The important part that may still be used by some (tmux stores this value but does not currently use it)
                // is the first response parameter identifying the terminal service class, where we send 64 for "vt420".
                // This is followed by a list of attributes which is probably unused by applications. Send like xterm.
                if (getArg0(0) == 0)
                    mSession.write("\033[?64;1;2;4;6;9;15;18;21;22c");
                break;
            case // ESC [ Pn d - Vert Position Absolute
            'd':
                setCursorRow(Math.min(Math.max(1, getArg0(1)), mRows) - 1);
                break;
            case // Vertical Position Relative (VPR). From ISO-6429 (ECMA-48).
            'e':
                setCursorPosition(mCursorCol, mCursorRow + getArg0(1));
                break;
            // case 'f': "${CSI}${ROW};${COLUMN}f" - Horizontal and Vertical Position (HVP). Grouped with case 'H'.
            case // Clear tab stop
            'g':
                switch(getArg0(0)) {
                    case 0:
                        mTabStop[mCursorCol] = false;
                        break;
                    case 3:
                        for (int i = 0; i < mColumns; i++) {
                            mTabStop[i] = false;
                        }
                        break;
                    default:
                        // Specified to have no effect.
                        break;
                }
                break;
            case // Set Mode
            'h':
                doSetMode(true);
                break;
            case // Reset Mode
            'l':
                doSetMode(false);
                break;
            case // Esc [ Pn m - character attributes. (can have up to 16 numerical arguments)
            'm':
                selectGraphicRendition();
                break;
            case // Esc [ Pn n - ECMA-48 Status Report Commands
            'n':
                // sendDeviceAttributes()
                switch(getArg0(0)) {
                    case // Device status report (DSR):
                    5:
                        // Answer is ESC [ 0 n (Terminal OK).
                        byte[] dsr = { (byte) 27, (byte) '[', (byte) '0', (byte) 'n' };
                        mSession.write(dsr, 0, dsr.length);
                        break;
                    case // Cursor position report (CPR):
                    6:
                        // Answer is ESC [ y ; x R, where x,y is
                        // the cursor location.
                        mSession.write(String.format(Locale.US, "\033[%d;%dR", mCursorRow + 1, mCursorCol + 1));
                        break;
                    default:
                        break;
                }
                break;
            case // "CSI${top};${bottom}r" - set top and bottom Margins (DECSTBM).
            'r':
                {
                    // https://vt100.net/docs/vt510-rm/DECSTBM.html
                    // The top margin defaults to 1, the bottom margin defaults to mRows.
                    // The escape sequence numbers top 1..23, but we number top 0..22.
                    // The escape sequence numbers bottom 2..24, and so do we (because we use a zero based numbering
                    // scheme, but we store the first line below the bottom-most scrolling line.
                    // As a result, we adjust the top line by -1, but we leave the bottom line alone.
                    // Also require that top + 2 <= bottom.
                    mTopMargin = Math.max(0, Math.min(getArg0(1) - 1, mRows - 2));
                    mBottomMargin = Math.max(mTopMargin + 2, Math.min(getArg1(mRows), mRows));
                    // DECSTBM moves the cursor to column 1, line 1 of the page respecting origin mode.
                    setCursorPosition(0, 0);
                }
                break;
            case 's':
                if (isDecsetInternalBitSet(DECSET_BIT_LEFTRIGHT_MARGIN_MODE)) {
                    // Set left and right margins (DECSLRM - http://www.vt100.net/docs/vt510-rm/DECSLRM).
                    mLeftMargin = Math.min(getArg0(1) - 1, mColumns - 2);
                    mRightMargin = Math.max(mLeftMargin + 1, Math.min(getArg1(mColumns), mColumns));
                    // DECSLRM moves the cursor to column 1, line 1 of the page.
                    setCursorPosition(0, 0);
                } else {
                    // Save cursor (ANSI.SYS), available only when DECLRMM is disabled.
                    saveCursor();
                }
                break;
            case // Window manipulation (from dtterm, as well as extensions)
            't':
                switch(getArg0(0)) {
                    case // Report xterm window state. If the xterm window is open (non-iconified), it returns CSI 1 t .
                    11:
                        mSession.write("\033[1t");
                        break;
                    case // Report xterm window position. Result is CSI 3 ; x ; y t
                    13:
                        mSession.write("\033[3;0;0t");
                        break;
                    case 14: // Report xterm window in pixels. Result is CSI 4 ; height ; width t
                        mSession.write(String.format(Locale.US, "\033[4;%d;%dt", mRows * mCellHeightPixels, mColumns * mCellWidthPixels));
                        break;
                    case 16: // Report xterm character cell size in pixels. Result is CSI 6 ; height ; width t
                        mSession.write(String.format(Locale.US, "\033[6;%d;%dt", mCellHeightPixels, mCellWidthPixels));
                        break;
                    case // Report the size of the text area in characters. Result is CSI 8 ; height ; width t
                    18:
                        mSession.write(String.format(Locale.US, "\033[8;%d;%dt", mRows, mColumns));
                        break;
                    case // Report the size of the screen in characters. Result is CSI 9 ; height ; width t
                    19:
                        // We report the same size as the view, since it's the view really isn't resizable from the shell.
                        mSession.write(String.format(Locale.US, "\033[9;%d;%dt", mRows, mColumns));
                        break;
                    case // Report xterm windows icon label. Result is OSC L label ST. Disabled due to security concerns:
                    20:
                        mSession.write("\033]LIconLabel\033\\");
                        break;
                    case // Report xterm windows title. Result is OSC l label ST. Disabled due to security concerns:
                    21:
                        mSession.write("\033]l\033\\");
                        break;
                    case 22:
                        // 22;0 -> Save xterm icon and window title on stack.
                        // 22;1 -> Save xterm icon title on stack.
                        // 22;2 -> Save xterm window title on stack.
                        mTitleStack.push(mTitle);
                        if (mTitleStack.size() > 20) {
                            // Limit size
                            mTitleStack.remove(0);
                        }
                        break;
                    case // Like 22 above but restore from stack.
                    23:
                        if (!mTitleStack.isEmpty())
                            setTitle(mTitleStack.pop());
                        break;
                    default:
                        // Ignore window manipulation.
                        break;
                }
                break;
            case // Restore cursor (ANSI.SYS).
            'u':
                restoreCursor();
                break;
            case ' ':
                continueSequence(ESC_CSI_ARGS_SPACE);
                break;
            default:
                parseArg(b);
                break;
        }
    }

    /**
     * Select Graphic Rendition (SGR) - see http://en.wikipedia.org/wiki/ANSI_escape_code#graphics.
     */
    private void selectGraphicRendition() {
        if (mArgIndex >= mArgs.length)
            mArgIndex = mArgs.length - 1;
        for (int i = 0; i <= mArgIndex; i++) {
            // Skip leading sub parameters:
            if ((mArgsSubParamsBitSet & (1 << i)) != 0) {
                continue;
            }

            int code = getArg(i, 0, false);
            if (code < 0) {
                if (mArgIndex > 0) {
                    continue;
                } else {
                    code = 0;
                }
            }
            if (code == 0) {
                // reset
                mForeColor = TextStyle.COLOR_INDEX_FOREGROUND;
                mBackColor = TextStyle.COLOR_INDEX_BACKGROUND;
                mUnderlineColor = TextStyle.DECORATION_COLOR_DEFAULT;
                mEffect = 0;
                mUnderlineStyle = TextStyle.UNDERLINE_STYLE_NONE;
            } else if (code == 1) {
                mEffect |= TextStyle.CHARACTER_ATTRIBUTE_BOLD;
            } else if (code == 2) {
                mEffect |= TextStyle.CHARACTER_ATTRIBUTE_DIM;
            } else if (code == 3) {
                mEffect |= TextStyle.CHARACTER_ATTRIBUTE_ITALIC;
            } else if (code == 4) {
                if (i + 1 <= mArgIndex && ((mArgsSubParamsBitSet & (1 << (i + 1))) != 0)) {
                    // Sub parameter, see https://sw.kovidgoyal.net/kitty/underlines/
                    i++;
                    int requestedStyle = mArgs[i];
                    // An unknown style is drawn as a single underline rather than dropped, which is
                    // what the kitty specification asks of terminals that do not know it.
                    if (requestedStyle < 0 || requestedStyle > TextStyle.UNDERLINE_STYLE_MAX)
                        requestedStyle = TextStyle.UNDERLINE_STYLE_SINGLE;
                    setUnderlineStyle(requestedStyle);
                } else {
                    setUnderlineStyle(TextStyle.UNDERLINE_STYLE_SINGLE);
                }
            } else if (code == 5) {
                mEffect |= TextStyle.CHARACTER_ATTRIBUTE_BLINK;
            } else if (code == 7) {
                mEffect |= TextStyle.CHARACTER_ATTRIBUTE_INVERSE;
            } else if (code == 8) {
                mEffect |= TextStyle.CHARACTER_ATTRIBUTE_INVISIBLE;
            } else if (code == 9) {
                mEffect |= TextStyle.CHARACTER_ATTRIBUTE_STRIKETHROUGH;
            } else if (code == 10) {
                // Exit alt charset (TERM=linux) - ignore.
            } else if (code == 11) {
                // Enter alt charset (TERM=linux) - ignore.
            } else if (code == 21) {
                // Doubly underlined (ECMA-48), the same rendition as SGR 4:2.
                setUnderlineStyle(TextStyle.UNDERLINE_STYLE_DOUBLE);
            } else if (code == 22) {
                // Normal color or intensity, neither bright, bold nor faint.
                mEffect &= ~(TextStyle.CHARACTER_ATTRIBUTE_BOLD | TextStyle.CHARACTER_ATTRIBUTE_DIM);
            } else if (code == 23) {
                // not italic, but rarely used as such; clears standout with TERM=screen
                mEffect &= ~TextStyle.CHARACTER_ATTRIBUTE_ITALIC;
            } else if (code == 24) {
                // underline: none
                setUnderlineStyle(TextStyle.UNDERLINE_STYLE_NONE);
            } else if (code == 25) {
                // blink: none
                mEffect &= ~TextStyle.CHARACTER_ATTRIBUTE_BLINK;
            } else if (code == 27) {
                // image: positive
                mEffect &= ~TextStyle.CHARACTER_ATTRIBUTE_INVERSE;
            } else if (code == 28) {
                mEffect &= ~TextStyle.CHARACTER_ATTRIBUTE_INVISIBLE;
            } else if (code == 29) {
                mEffect &= ~TextStyle.CHARACTER_ATTRIBUTE_STRIKETHROUGH;
            } else if (code >= 30 && code <= 37) {
                mForeColor = code - 30;
            } else if (code == 38 || code == 48 || code == 58) {
                // Extended set foreground(38)/background(48)/underline(58) color.
                // This is followed by either "2;$R;$G;$B" to set a 24-bit color or
                // "5;$INDEX" to set an indexed color.
                if (i + 2 > mArgIndex)
                    continue;
                int firstArg = mArgs[i + 1];
                if (firstArg == 2) {
                    // The colon form may carry an empty colour-space id before the components
                    // ("58:2::R:G:B", the Setulc string kitty and neovim use): skip that slot.
                    if (i + 5 <= mArgIndex && (mArgsSubParamsBitSet & (1 << (i + 2))) != 0 && mArgs[i + 2] < 0)
                        i++;
                    if (i + 4 > mArgIndex) {
                        Logger.logWarn(mClient, LOG_TAG, "Too few CSI" + code + ";2 RGB arguments");
                    } else {
                        int red = getArg(i + 2, 0, false);
                        int green = getArg(i + 3, 0, false);
                        int blue = getArg(i + 4, 0, false);

                        if (red < 0 || green < 0 || blue < 0 || red > 255 || green > 255 || blue > 255) {
                            finishSequenceAndLogError("Invalid RGB: " + red + "," + green + "," + blue);
                        } else {
                            int argbColor = 0xff_00_00_00 | (red << 16) | (green << 8) | blue;
                            switch (code) {
                                case 38: mForeColor = argbColor; break;
                                case 48: mBackColor = argbColor; break;
                                case 58: mUnderlineColor = argbColor; break;
                            }
                        }
                        // "2;P_r;P_g;P_r"
                        i += 4;
                    }
                } else if (firstArg == 5) {
                    int color = getArg(i + 2, 0, false);
                    i += 2; // "5;P_s"
                    if (color >= 0 && color < TextStyle.NUM_INDEXED_COLORS) {
                        switch (code) {
                            case 38: mForeColor = color; break;
                            case 48: mBackColor = color; break;
                            case 58: mUnderlineColor = color; break;
                        }
                    } else {
                        if (LOG_ESCAPE_SEQUENCES)
                            Logger.logWarn(mClient, LOG_TAG, "Invalid color index: " + color);
                    }
                } else {
                    finishSequenceAndLogError("Invalid ISO-8613-3 SGR first argument: " + firstArg);
                }
            } else if (code == 39) {
                // Set default foreground color.
                mForeColor = TextStyle.COLOR_INDEX_FOREGROUND;
            } else if (code >= 40 && code <= 47) {
                // Set background color.
                mBackColor = code - 40;
            } else if (code == 49) {
                // Set default background color.
                mBackColor = TextStyle.COLOR_INDEX_BACKGROUND;
            } else if (code == 59) { // Set default underline color.
                mUnderlineColor = TextStyle.DECORATION_COLOR_DEFAULT;
            } else if (code >= 90 && code <= 97) { // Bright foreground colors (aixterm codes).
                mForeColor = code - 90 + 8;
            } else if (code >= 100 && code <= 107) {
                // Bright background color (aixterm codes).
                mBackColor = code - 100 + 8;
            } else {
                if (LOG_ESCAPE_SEQUENCES)
                    Logger.logWarn(mClient, LOG_TAG, String.format("SGR unknown code %d", code));
            }
        }
    }

    private void doOsc(int b) {
        switch(b) {
            case // Bell.
            7:
                doOscSetTextParameters("\007");
                break;
            case // Escape.
            27:
                continueSequence(ESC_OSC_ESC);
                break;
            default:
                collectOSCArgs(b);
                break;
        }
    }

    private void doOscEsc(int b) {
        switch(b) {
            case '\\':
                doOscSetTextParameters("\033\\");
                break;
            default:
                // The ESC character was not followed by a \, so insert the ESC and
                // the current character in arg buffer.
                collectOSCArgs(27);
                collectOSCArgs(b);
                continueSequence(ESC_OSC);
                break;
        }
    }

    /**
     * Handle the payload of an OSC 8 sequence, "$params;$uri".
     * <p>
     * Text emitted from now on belongs to that link until a sequence with an empty URI closes it. Only
     * the {@code id=} parameter is defined; the rest is ignored, as the specification requires of
     * parameters a terminal does not know.
     * </p>
     */
    private void setCurrentHyperlink(String textParameter) {
        int uriStart = textParameter.indexOf(';');
        if (uriStart < 0) {
            // No parameter/URI separator at all. Malformed, so close any open link rather than guess.
            mCurrentHyperlinkId = TerminalHyperlinks.NO_LINK;
            return;
        }
        String params = textParameter.substring(0, uriStart);
        String uri = textParameter.substring(uriStart + 1);
        if (uri.isEmpty()) {
            mCurrentHyperlinkId = TerminalHyperlinks.NO_LINK;
            return;
        }
        for (int i = 0; i < uri.length(); i++) {
            // Control characters cannot appear in a URI; they must be percent encoded. A URI carrying
            // one is either corrupt or an attempt at smuggling, so drop the whole link.
            if (uri.charAt(i) < ' ' || uri.charAt(i) == 0x7f) {
                mCurrentHyperlinkId = TerminalHyperlinks.NO_LINK;
                return;
            }
        }
        String id = "";
        for (String param : params.split(":")) {
            if (param.startsWith("id=")) {
                id = param.substring(3);
                break;
            }
        }
        mCurrentHyperlinkId = mHyperlinks.intern(id, uri);
        if (mCurrentHyperlinkId == TerminalHyperlinks.NO_LINK && mHyperlinks.isFull()) {
            // Pay for one complete live-buffer scan here rather than maintaining fragile reference
            // counts across every erase, copy, scroll, resize, and reflow path. The scan leaves
            // room for many links, so a long listing of links does not scan again for each one.
            boolean[] used = new boolean[TerminalHyperlinks.MAX_LINKS + 1];
            int marked = mAltBuffer.keepNewestHyperlinkIds(used, 0, TerminalHyperlinks.KEPT_WHEN_FULL);
            mMainBuffer.keepNewestHyperlinkIds(used, marked, TerminalHyperlinks.KEPT_WHEN_FULL);
            if (mHyperlinks.reclaimUnused(used) > 0)
                mCurrentHyperlinkId = mHyperlinks.intern(id, uri);
        }
    }

    /**
     * Handle an OSC 133 shell integration mark, which a shell emits around its prompt and each command
     * so that the terminal can tell prompts, typed input, and output apart.
     * <p>
     * Only the marks that a terminal can act on are kept: the row a prompt starts on, the row typed
     * input starts on, the row output starts on, and the exit status of the last command. Everything
     * else in the sequence - the shell's own bookkeeping parameters - is ignored.
     * </p>
     *
     * @see <a href="https://sw.kovidgoyal.net/kitty/shell-integration/">kitty's shell integration</a>
     */
    private void doShellIntegration(String textParameter) {
        if (textParameter.isEmpty())
            return;
        char kind = textParameter.charAt(0);
        if (kind == 'A' || kind == 'B' || kind == 'C' || kind == 'D')
            mShellIntegrationSeen = true;
        switch(kind) {
            case 'A':
                mShellIntegrationCommandRunning = false;
                mPromptsBegun++;
                mScreen.setShellIntegrationMark(mCursorRow, TerminalRow.MARK_PROMPT_START);
                break;
            case 'B':
                mScreen.setShellIntegrationMark(mCursorRow, TerminalRow.MARK_COMMAND_START);
                break;
            case 'C':
                onCommandStarted();
                mScreen.setShellIntegrationMark(mCursorRow, TerminalRow.MARK_OUTPUT_START);
                break;
            case 'D':
                onCommandEnded();
                mLastCommandExitCode = COMMAND_EXIT_CODE_UNKNOWN;
                int separator = textParameter.indexOf(';');
                if (separator >= 0) {
                    try {
                        // The status may be followed by further "key=value" parameters; take the first field.
                        String status = textParameter.substring(separator + 1);
                        int nextSeparator = status.indexOf(';');
                        if (nextSeparator >= 0)
                            status = status.substring(0, nextSeparator);
                        if (!status.isEmpty())
                            mLastCommandExitCode = Integer.parseInt(status);
                    } catch (NumberFormatException e) {
                        // Leave the exit code unknown rather than failing the sequence.
                    }
                }
                // The command is over, so any progress it reported is over with it. A program that
                // is killed, or that simply forgets the closing "OSC 9;4;0", would otherwise leave
                // its window's pill turning a progress ring for work that has finished.
                mProgressState = PROGRESS_STATE_NONE;
                mProgressValue = 0;
                mSession.onCommandFinished(mLastCommandExitCode);
                break;
            default:
                if (LOG_ESCAPE_SEQUENCES)
                    Logger.logWarn(mClient, LOG_TAG, "Unknown OSC 133 mark '" + kind + "'");
                break;
        }
    }

    /**
     * An Operating System Controls (OSC) Set Text Parameters. May come here from BEL or ST.
     */
    private void doOscSetTextParameters(String bellOrStringTerminator) {
        int value = -1;
        String textParameter = "";
        // Extract initial $value from initial "$value;..." string.
        for (int mOSCArgTokenizerIndex = 0; mOSCArgTokenizerIndex < mOSCOrDeviceControlArgs.length(); mOSCArgTokenizerIndex++) {
            char b = mOSCOrDeviceControlArgs.charAt(mOSCArgTokenizerIndex);
            if (b == ';') {
                textParameter = mOSCOrDeviceControlArgs.substring(mOSCArgTokenizerIndex + 1);
                break;
            } else if (b >= '0' && b <= '9') {
                value = ((value < 0) ? 0 : value * 10) + (b - '0');
            } else {
                unknownSequence(b);
                return;
            }
        }
        switch(value) {
            // Change icon name and window title to T.
            case 0:
            // Change icon name to T.
            case 1:
            case // Change window title to T.
            2:
                setTitle(textParameter);
                break;
            case 4:
                // P s = 4 ; c ; spec → Change Color Number c to the color specified by spec. This can be a name or RGB
                // specification as per XParseColor. Any number of c name pairs may be given. The color numbers correspond
                // to the ANSI colors 0-7, their bright versions 8-15, and if supported, the remainder of the 88-color or
                // 256-color table.
                // If a "?" is given rather than a name or RGB specification, xterm replies with a control sequence of the
                // same form which can be used to set the corresponding color. Because more than one pair of color number
                // and specification can be given in one control sequence, xterm can make more than one reply.
                int colorIndex = -1;
                int parsingPairStart = -1;
                for (int i = 0; ; i++) {
                    boolean endOfInput = i == textParameter.length();
                    char b = endOfInput ? ';' : textParameter.charAt(i);
                    if (b == ';') {
                        if (parsingPairStart < 0) {
                            parsingPairStart = i + 1;
                        } else {
                            if (colorIndex < 0 || colorIndex > 255) {
                                unknownSequence(b);
                                return;
                            } else {
                                String indexedColorSpec = textParameter.substring(parsingPairStart, i);
                                if ("?".equals(indexedColorSpec)) {
                                    // Report the color in the same form xterm does, so that the reply
                                    // can be fed straight back as a set.
                                    mSession.write("\033]4;" + colorIndex + ";" + rgbColorSpec(mColors.mCurrentColors[colorIndex]) + bellOrStringTerminator);
                                } else {
                                    mColors.tryParseColor(colorIndex, indexedColorSpec);
                                    mSession.onColorsChanged();
                                }
                                colorIndex = -1;
                                parsingPairStart = -1;
                            }
                        }
                    } else if (parsingPairStart >= 0) {
                        // We have passed a color index and are now going through color spec.
                    } else if (parsingPairStart < 0 && (b >= '0' && b <= '9')) {
                        colorIndex = ((colorIndex < 0) ? 0 : colorIndex * 10) + (b - '0');
                    } else {
                        unknownSequence(b);
                        return;
                    }
                    if (endOfInput)
                        break;
                }
                break;
            // Set foreground color.
            case 10:
            // Set background color.
            case 11:
            case // Set cursor color.
            12:
                int specialIndex = TextStyle.COLOR_INDEX_FOREGROUND + (value - 10);
                int lastSemiIndex = 0;
                for (int charIndex = 0; ; charIndex++) {
                    boolean endOfInput = charIndex == textParameter.length();
                    if (endOfInput || textParameter.charAt(charIndex) == ';') {
                        try {
                            String colorSpec = textParameter.substring(lastSemiIndex, charIndex);
                            if ("?".equals(colorSpec)) {
                                // Report current color in the same format xterm and gnome-terminal does.
                                mSession.write("\033]" + value + ";" + rgbColorSpec(mColors.mCurrentColors[specialIndex]) + bellOrStringTerminator);
                            } else {
                                mColors.tryParseColor(specialIndex, colorSpec);
                                mSession.onColorsChanged();
                                notifyColorPreferenceIfChanged();
                            }
                            specialIndex++;
                            if (endOfInput || (specialIndex > TextStyle.COLOR_INDEX_CURSOR) || ++charIndex >= textParameter.length())
                                break;
                            lastSemiIndex = charIndex;
                        } catch (NumberFormatException e) {
                            // Ignore.
                        }
                    }
                }
                break;
            case // The shell reporting its directory: "7;file://$host/$path".
            7:
                setReportedWorkingDirectory(textParameter);
                break;
            case // Semantic hyperlink: "8;$params;$uri". An empty $uri closes the current link.
            8:
                setCurrentHyperlink(textParameter);
                break;
            case // Manipulate Selection Data: "$selection;$base64" writes, "$selection;?" queries.
            52:
                int selectionEnd = textParameter.indexOf(";");
                String clipboardSelection = selectionEnd < 0 ? "" : textParameter.substring(0, selectionEnd);
                if (clipboardSelection.isEmpty()) clipboardSelection = "c";
                String clipboardPayload = selectionEnd < 0 ? textParameter : textParameter.substring(selectionEnd + 1);
                if ("?".equals(clipboardPayload)) {
                    // A waiting program must not be left hanging: answer empty rather than nothing
                    // when there is no client, the setting is off, or the clipboard is unset.
                    String clipboardText = mSession.onReadTextFromClipboard();
                    String encoded = (clipboardText == null || clipboardText.isEmpty()) ? "" :
                        Base64.getEncoder().encodeToString(clipboardText.getBytes(StandardCharsets.UTF_8));
                    mSession.write("\033]52;" + clipboardSelection + ";" + encoded + bellOrStringTerminator);
                } else {
                    try {
                        String clipboardText = new String(Base64.getMimeDecoder().decode(clipboardPayload), StandardCharsets.UTF_8);
                        mSession.onCopyTextToClipboard(clipboardText);
                    } catch (Exception e) {
                        Logger.logError(mClient, LOG_TAG, "OSC Manipulate selection, invalid string '" + textParameter + "'");
                    }
                }
                break;
            case // Kitty extended clipboard: "5522;type=read|write|wdata|walias;payload".
            5522:
                mKittyClipboard.handle(textParameter, bellOrStringTerminator, mKittyClipboardHandler);
                break;
            case // Shell integration marks: "133;A" prompt, "133;B" command, "133;C" output, "133;D[;code]" done.
            133:
                doShellIntegration(textParameter);
                break;
            case 104:
                // "104;$c" → Reset Color Number $c. It is reset to the color specified by the corresponding X
                // resource. Any number of c parameters may be given. These parameters correspond to the ANSI colors 0-7,
                // their bright versions 8-15, and if supported, the remainder of the 88-color or 256-color table. If no
                // parameters are given, the entire table will be reset.
                if (textParameter.isEmpty()) {
                    mColors.reset();
                    mSession.onColorsChanged();
                    notifyColorPreferenceIfChanged();
                } else {
                    int lastIndex = 0;
                    for (int charIndex = 0; ; charIndex++) {
                        boolean endOfInput = charIndex == textParameter.length();
                        if (endOfInput || textParameter.charAt(charIndex) == ';') {
                            try {
                                int colorToReset = Integer.parseInt(textParameter.substring(lastIndex, charIndex));
                                mColors.reset(colorToReset);
                                mSession.onColorsChanged();
                                notifyColorPreferenceIfChanged();
                                if (endOfInput)
                                    break;
                                charIndex++;
                                lastIndex = charIndex;
                            } catch (NumberFormatException e) {
                                // Ignore.
                            }
                        }
                    }
                }
                break;
            // Reset foreground color.
            case 110:
            // Reset background color.
            case 111:
            case // Reset cursor color.
            112:
                mColors.reset(TextStyle.COLOR_INDEX_FOREGROUND + (value - 110));
                mSession.onColorsChanged();
                notifyColorPreferenceIfChanged();
                break;
            case // Reset highlight color.
            119:
                break;
            case // iTerm extemsions
            1337:
                int argsLength = mOSCOrDeviceControlArgs.length();
                String controlCommandPrefix = mOSCOrDeviceControlArgs.substring(5, Math.min(19, argsLength));

                if (controlCommandPrefix.startsWith("File=") ||
                    controlCommandPrefix.startsWith("MultipartFile=") ||
                    controlCommandPrefix.startsWith("FilePart=") ||
                    controlCommandPrefix.equals("FileEnd")) {
                    ITermImage iTermImage = null;
                    boolean oscArgsCleared = false;
                    int index;

                    if (controlCommandPrefix.startsWith("File=")) {
                        if (mITermImage != null) {
                            Logger.logWarn(mClient, LOG_TAG, "A new iTerm 'File' command received while already processing a 'MultipartFile' command");
                            mITermImage = null;
                        }

                        iTermImage = new ITermImage(mClient, false);
                        if ((index = iTermImage.readArguments(this, mOSCOrDeviceControlArgs, 10)) < 10 ||
                            !iTermImage.readImage(mOSCOrDeviceControlArgs, index)) {
                            iTermImage = null;
                        } else {
                            mOSCOrDeviceControlArgs.setLength(0);
                            oscArgsCleared = true;
                            if (!iTermImage.decodeImage()) {
                                iTermImage = null;
                            }
                        }
                    } else if (controlCommandPrefix.startsWith("MultipartFile=")) {
                        if (mITermImage != null) {
                            Logger.logWarn(mClient, LOG_TAG, "A new iTerm 'MultipartFile' command received while already processing a 'MultipartFile' command");
                            mITermImage = null;
                        }

                        iTermImage = new ITermImage(mClient, true);
                        if (iTermImage.readArguments(this, mOSCOrDeviceControlArgs, 19) < 19) {
                            iTermImage = null;
                        } else {
                            mITermImage = iTermImage;
                        }
                    } else if (controlCommandPrefix.startsWith("FilePart=")) {
                        if (mITermImage == null) {
                            Logger.logError(mClient, LOG_TAG, "An iTerm 'FilePart' command received without a 'MultipartFile' command preceding it");
                            return;
                        }

                        if (!mITermImage.readImage(mOSCOrDeviceControlArgs, 14)) {
                            mITermImage = null;
                        }
                    } else if (controlCommandPrefix.equals("FileEnd")) {
                        if (mITermImage == null) {
                            Logger.logError(mClient, LOG_TAG, "An iTerm 'FileEnd' command received without a 'MultipartFile' command preceding it");
                            return;
                        }

                        iTermImage = mITermImage;
                        mITermImage = null;
                        if (!iTermImage.setMultiPartImageRead() || !iTermImage.decodeImage()) {
                            iTermImage = null;
                        }
                    }

                    if (!oscArgsCleared) {
                        mOSCOrDeviceControlArgs.setLength(0);
                    }

                    if (iTermImage != null && iTermImage.isImageDecoded() && iTermImage.isInline()) {
                        int[] res = mScreen.addImage(iTermImage.getDecodedImage(), mCursorRow, mCursorCol, cellW, cellH,
                            iTermImage.getWidth(), iTermImage.getHeight(), iTermImage.shouldPreserveAspectRatio());
                        int col = res[1] + mCursorCol;
                        if (col < mColumns - 1) {
                            res[0] -= 1;
                        } else {
                            col = 0;
                        }
                        for (; res[0] > 0; res[0]--) {
                            doLinefeed();
                        }
                        mCursorCol = col;
                    }
                } else if (controlCommandPrefix.startsWith("ReportCellSize")) {
                    mSession.write(String.format(Locale.US, "\0331337;ReportCellSize=%d;%d\007", mCellHeightPixels, mCellWidthPixels));
                    if (!controlCommandPrefix.startsWith("MultipartFile=") &&
                        !controlCommandPrefix.startsWith("FilePart=")) {
                        mITermImage = null;
                    }
                }
                break;
            case 9:
                // ConEmu-style shell reports: the progress report (9;4;…), and otherwise the
                // iTerm2 notification (9;message) — agents ring it when a turn ends or an approval
                // is needed, and it is what lets a window say so without a bell.
                // ConEmu's other numbered reports (9;1 to 9;12) are not messages: 9;9 names the
                // working directory, as OSC 7 does, and the rest mean nothing here.
                if (textParameter.startsWith("4;") || textParameter.equals("4")) {
                    doOscProgress(textParameter);
                } else if (textParameter.startsWith("9;")) {
                    setReportedWorkingDirectoryFromPath(textParameter.substring(2));
                } else if (isConEmuReport(textParameter)) {
                    Logger.logWarn(mClient, LOG_TAG, "Ignoring a ConEmu OSC 9 report");
                } else if (!textParameter.isEmpty()) {
                    mSession.onNotification(null, textParameter);
                }
                break;
            case 22:
                // The mouse pointer shape a program wants while it is running: a text bar for an
                // editor, a busy pointer for a long job, a hand over something to click.
                setPointerShapeFromOsc(textParameter);
                break;
            case 66:
                // Text drawn larger than one cell: the program says how many times normal size and
                // how wide, and the terminal keeps a rectangle of cells for it.
                doTextSizing(textParameter);
                break;
            case 99:
                // The rich desktop notification. Unlike OSC 9 and OSC 777 this one carries a
                // proper request — a name to replace or close it by, how urgent it is, whether
                // the program wants to hear that the user tapped it — and it may arrive in pieces.
                mKittyNotifications.handle(textParameter, mKittyNotificationHandler);
                break;
            case 777: {
                // rxvt-unicode's notification: 777;notify;title;body.
                String[] parts = textParameter.split(";", 3);
                if (parts.length >= 2 && "notify".equals(parts[0])) {
                    mSession.onNotification(parts[1], parts.length > 2 ? parts[2] : "");
                }
                break;
            }
            default:
                unknownParameter(value);
                break;
        }
        if (mITermImage != null && value != 1337) {
            mITermImage = null;
        }
        finishSequence();
    }

    /** How many pointer shapes a program may set aside at once with {@code OSC 22 ; >}. */
    private static final int MAX_POINTER_SHAPE_STACK = 16;

    /**
     * {@code OSC 22} in its three forms: a plain name sets the shape, a leading {@code >} sets the
     * current one aside first, and a leading {@code <} puts the last one back. An empty name asks
     * for the terminal's own pointer again.
     */
    private void setPointerShapeFromOsc(String parameter) {
        String request = parameter == null ? "" : parameter.trim();
        if (request.startsWith(">")) {
            if (mPointerShapeStack.size() < MAX_POINTER_SHAPE_STACK)
                mPointerShapeStack.add(mPointerShape == null ? "" : mPointerShape);
            String shape = normalizePointerShape(request.substring(1));
            // ">" on its own only sets the current shape aside; it does not change it.
            if (shape != null) setPointerShape(shape);
            return;
        }
        if (request.startsWith("<")) {
            int count = 1;
            String rest = request.substring(1).trim();
            if (!rest.isEmpty()) {
                try {
                    count = Math.max(1, Integer.parseInt(rest));
                } catch (NumberFormatException e) {
                    count = 1;
                }
            }
            String restored = mPointerShape;
            for (int i = 0; i < count && !mPointerShapeStack.isEmpty(); i++)
                restored = mPointerShapeStack.remove(mPointerShapeStack.size() - 1);
            setPointerShape(restored == null || restored.isEmpty() ? null : restored);
            return;
        }
        setPointerShape(normalizePointerShape(request));
    }

    /** A shape name is a plain word; anything else is read as "give me the usual pointer". */
    private static String normalizePointerShape(String name) {
        if (name == null) return null;
        String trimmed = name.trim();
        if (trimmed.isEmpty() || trimmed.length() > 64) return null;
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            boolean plain = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                || (c >= '0' && c <= '9') || c == '-' || c == '_';
            if (!plain) return null;
        }
        return trimmed.toLowerCase(Locale.US);
    }

    private void setPointerShape(String shape) {
        if (Objects.equals(mPointerShape, shape)) return;
        mPointerShape = shape;
        mSession.onPointerShapeChanged(shape);
    }

    /**
     * The mouse pointer shape the running program asked for, or null when it wants the terminal's
     * own. See {@link #setPointerShapeFromOsc(String)}.
     */
    public String getPointerShape() {
        return mPointerShape;
    }

    /**
     * The user tapped a notification this terminal put up. Tells the program, when it asked to
     * hear about it; {@code button} is 0 for the notification itself.
     */
    public void kittyNotificationActivated(String id, int button) {
        if (id == null) return;
        String report = mKittyNotifications.activated(id, button);
        if (report != null) mSession.write(report);
    }

    /** A notification this terminal put up went away without being tapped. */
    public void kittyNotificationClosed(String id) {
        if (id == null) return;
        String report = mKittyNotifications.closed(id);
        if (report != null) mSession.write(report);
    }

    /**
     * Handle one {@code OSC 66}. With a forced width the whole text is one block; without one every
     * character becomes a block of its own, which is what a program drawing a heading sends.
     */
    private void doTextSizing(String args) {
        KittyTextSizing.Request request = KittyTextSizing.parse(args);
        if (request == null) return;
        if (request.width > 0) {
            // Text wider than the cells the program asked for is cut, not shrunk.
            String text = KittyTextSizing.cutToCells(request.text, request.textCells());
            if (text.isEmpty()) return;
            writeTextSizeBlock(text, packTextSizeRecord(request, request.width));
        } else {
            for (String grapheme : KittyTextSizing.splitGraphemes(request.text)) {
                int cellWidth = Math.min(Math.max(1, KittyTextSizing.measureCells(grapheme)),
                    KittyTextSizing.MAX_WIDTH);
                writeTextSizeBlock(grapheme, packTextSizeRecord(request, cellWidth));
            }
        }
    }

    private int packTextSizeRecord(KittyTextSizing.Request request, int cellWidth) {
        return KittyTextSizing.packRecord(request.scale, cellWidth, request.numerator,
            request.denominator, request.verticalAlign, request.horizontalAlign, false);
    }

    /**
     * Put one sized block at the cursor and move the cursor past it, on the same row. A block that
     * cannot fit the screen at all is thrown away and the cursor stays where it is.
     */
    private void writeTextSizeBlock(String text, int record) {
        final int blockRows = KittyTextSizing.rowsOf(record);
        final int blockColumns = KittyTextSizing.columnsOf(record);
        if (blockColumns > mRightMargin - mLeftMargin || blockRows > mBottomMargin - mTopMargin)
            return;
        final boolean autoWrap = isDecsetInternalBitSet(DECSET_BIT_AUTOWRAP);
        stepPastFilledRow();
        if (mCursorCol + blockColumns > lineEnd(mCursorCol)
            || (autoWrap && mAboutToAutoWrap && mCursorCol == lineEnd(mCursorCol) - 1)) {
            // Like a wide character, a block that does not fit goes to the next line whole.
            if (!autoWrap) return;
            mScreen.setLineWrap(mCursorRow);
            mCursorCol = mLeftMargin;
            if (mCursorRow + 1 < mBottomMargin) {
                mCursorRow++;
            } else {
                scrollDownOneLine();
            }
        }
        int rowsBelowMargin = mCursorRow + blockRows - mBottomMargin;
        for (int i = 0; i < rowsBelowMargin; i++) scrollDownOneLine();
        final int topRow = (rowsBelowMargin > 0) ? mCursorRow - rowsBelowMargin : mCursorRow;
        final int anchorColumn = mCursorCol;
        if (mInsertMode) {
            insertCells(anchorColumn, topRow, blockColumns);
        }
        mScreen.writeTextBlock(anchorColumn, topRow, text, record, getStyle(), mUnderlineColor,
            mCurrentHyperlinkId);
        mLastTextBlockText = text;
        mLastTextBlockRecord = record;
        mLastEmittedCodePoint = -1;
        // A combining mark arriving next belongs to the block's text, so point the grapheme
        // tracking at the anchor cell the way an ordinary write points it at the cell it filled.
        mGraphemeClusterer.accept(text.codePointBefore(text.length()), false);
        mLastGraphemeRow = topRow;
        mLastGraphemeColumn = anchorColumn;
        mCursorRow = topRow;
        if (autoWrap) mAboutToAutoWrap = (anchorColumn == lineEnd(anchorColumn) - blockColumns);
        mCursorCol = Math.min(anchorColumn + blockColumns, lineEnd(anchorColumn) - 1);
        mLastGraphemeCursorRow = mCursorRow;
        mLastGraphemeCursorCol = mCursorCol;
        mLastGraphemeAboutToAutoWrap = mAboutToAutoWrap;
    }

    private void blockClear(int sx, int sy, int w) {
        blockClear(sx, sy, w, 1);
    }

    private void blockClear(int sx, int sy, int w, int h) {
        mScreen.blockSet(sx, sy, w, h, ' ', getStyle());
    }

    private long getStyle() {
        return TextStyle.encode(mForeColor, mBackColor, mEffect, mUnderlineStyle);
    }

    /**
     * Set the underline style, keeping {@link TextStyle#CHARACTER_ATTRIBUTE_UNDERLINE} in step with it
     * so that code which only knows the attribute bit - DECCARA, the renderer's legacy path, terminfo
     * level styling - keeps working.
     */
    private void setUnderlineStyle(int underlineStyle) {
        mUnderlineStyle = underlineStyle;
        if (underlineStyle == TextStyle.UNDERLINE_STYLE_NONE) {
            mEffect &= ~TextStyle.CHARACTER_ATTRIBUTE_UNDERLINE;
        } else {
            mEffect |= TextStyle.CHARACTER_ATTRIBUTE_UNDERLINE;
        }
    }

    /**
     * An OSC 133 step the Ghostty core reported, kept as {@link #doShellIntegration} keeps it. The
     * prompt rows themselves are read from Ghostty's rows ({@link GhosttyContent#findPromptRow}).
     */
    private void onGhosttyShellIntegration(int step, int exitCode) {
        mShellIntegrationSeen = true;
        switch (step) {
            case GhosttyNative.SEMANTIC_PROMPT_START:
                mShellIntegrationCommandRunning = false;
                mPromptsBegun++;
                if (mProgramStatus.onPromptStart()) mProgramStatusDirty = true;
                break;
            case GhosttyNative.SEMANTIC_OUTPUT_START:
                onCommandStarted();
                break;
            case GhosttyNative.SEMANTIC_COMMAND_END:
                onCommandEnded();
                mLastCommandExitCode = exitCode == GhosttyNative.NO_EXIT_CODE ? COMMAND_EXIT_CODE_UNKNOWN : exitCode;
                mProgressState = PROGRESS_STATE_NONE;
                mProgressValue = 0;
                mSession.onCommandFinished(mLastCommandExitCode);
                break;
            default:
                break;
        }
    }

    private void onCommandStarted() {
        mShellIntegrationCommandRunning = true;
        mCommandTypedInto = false;
        mCommandsStarted++;
    }

    /** A key was typed: the command that runs, if any, waits for the user and not the user for it. */
    public void onKeyTyped() {
        mCommandTypedInto = mShellIntegrationCommandRunning;
    }

    /** Whether the command that runs was typed into since it started. */
    public boolean isCommandTypedInto() {
        return mCommandTypedInto;
    }

    /** A shell reports the last status again at every prompt: only one with a command before it finishes a command. */
    private void onCommandEnded() {
        mCommandsEnded++;
        if (mShellIntegrationCommandRunning) {
            mCommandsFinished++;
            mCommandFinishedMs = System.nanoTime() / 1_000_000L;
        }
        mShellIntegrationCommandRunning = false;
    }

    /** How many commands the shell has said it started; it only grows, so a reader sees each one. */
    public int getCommandsStarted() {
        return mCommandsStarted;
    }

    /**
     * How many of the commands that started have ended, each with {@link #getLastCommandExitCode()} at its
     * moment. Unlike {@link #getCommandsEnded()}, an empty line at the prompt does not count.
     */
    public int getCommandsFinished() {
        return mCommandsFinished;
    }

    /** When the last of {@link #getCommandsFinished()} ended, in ms of {@link System#nanoTime()}; 0 for none. */
    public long getCommandFinishedMs() {
        return mCommandFinishedMs;
    }

    /**
     * The exit status the shell last reported through OSC 133;D, or {@link #COMMAND_EXIT_CODE_UNKNOWN}
     * when no command has finished or shell integration is not in use.
     */
    public int getLastCommandExitCode() {
        return mLastCommandExitCode;
    }

    /**
     * {@code 4 ; state [; percent]} from OSC 9. State 0 clears, 1/2/4 carry a percentage (a missing or
     * malformed one keeps the last value, as Windows Terminal does), 3 is indeterminate. Anything
     * else is ignored rather than reset: an unknown state is a newer spec, not a request to clear.
     */
    private void doOscProgress(String parameter) {
        String[] parts = parameter.split(";", -1);
        if (parts.length < 2) return;
        int state;
        try {
            state = Integer.parseInt(parts[1].trim());
        } catch (NumberFormatException e) {
            return;
        }
        int percent = -1;
        if (parts.length > 2) {
            try {
                // Clamped from below here: on the wire a negative percentage is a malformed
                // zero, whereas a negative passed to setProgress means "keep the last value".
                percent = Math.max(0, Integer.parseInt(parts[2].trim()));
            } catch (NumberFormatException ignored) {
                // Keep the previous value.
            }
        }
        setProgress(state, percent);
    }

    /**
     * The one place a progress report lands, whether it came in as {@code OSC 9;4} or from the
     * launcher's local API: {@code state} is a {@code PROGRESS_STATE_*} constant and
     * {@code percent} the new value, or negative to keep the last one (what a report without a
     * percentage means). Out-of-range percentages are clamped. Returns false for a state this
     * terminal does not know, which is left alone rather than reset.
     */
    public boolean setProgress(int state, int percent) {
        switch (state) {
            case PROGRESS_STATE_NONE:
                mProgressState = PROGRESS_STATE_NONE;
                mProgressValue = 0;
                return true;
            case PROGRESS_STATE_INDETERMINATE:
                mProgressState = state;
                return true;
            case PROGRESS_STATE_NORMAL:
            case PROGRESS_STATE_ERROR:
            case PROGRESS_STATE_PAUSED:
                mProgressState = state;
                if (percent >= 0) mProgressValue = Math.min(100, percent);
                return true;
            default:
                return false;
        }
    }

    /** One of the {@code PROGRESS_STATE_*} constants: the last progress report from the shell. */
    public int getProgressState() {
        return mProgressState;
    }

    /** Percent complete, 0-100, meaningful for the determinate progress states. */
    public int getProgressValue() {
        return mProgressValue;
    }

    /** How many commands the shell has reported as ended: a caller that typed one sees it grow, however short the command was. */
    public int getCommandsEnded() {
        return mCommandsEnded;
    }

    /** How many prompts the shell has begun; the one after a command's end closes its output. */
    public int getPromptsBegun() {
        return mPromptsBegun;
    }

    /** Whether the shell has ever reported an OSC 133 mark, i.e. whether shell integration is active. */
    public boolean hasShellIntegration() {
        return mShellIntegrationSeen;
    }

    public boolean isShellIntegrationCommandRunning() {
        return mShellIntegrationSeen && mShellIntegrationCommandRunning;
    }

    /**
     * The closest row above or below {@code fromRow} where a shell prompt starts, or
     * {@link Integer#MIN_VALUE} if there is none. Rows are in the external coordinate system.
     */
    public int findPromptRow(int fromRow, boolean backwards) {
        GhosttyContent ghostty = mGhosttyContent;
        if (ghostty != null) return ghostty.findPromptRow(fromRow, backwards);
        return mScreen.findRowWithMark(fromRow, TerminalRow.MARK_PROMPT_START, backwards);
    }

    /** The hyperlink pool of this session. Ids come from {@link TerminalRow#getHyperlinkId(int)}. */
    public TerminalHyperlinks getHyperlinks() {
        return mHyperlinks;
    }

    /**
     * The OSC 8 link target of a cell, or null when the cell is not part of a hyperlink.
     *
     * @param row a row in the external coordinate system, so negative for transcript rows.
     */
    public String getHyperlinkUriAt(int row, int column) {
        TerminalContent content = getContent();
        if (column < 0 || column >= mColumns || row < -content.historyRows() || row >= mRows)
            return null;
        return mHyperlinks.getUri(content.row(row).getHyperlinkId(column));
    }

    /**
     * "CSI P_m h" for set or "CSI P_m l" for reset ANSI mode.
     */
    private void doSetMode(boolean newValue) {
        int modeBit = getArg0(0);
        switch(modeBit) {
            case // Set="Insert Mode". Reset="Replace Mode". (IRM).
            4:
                mInsertMode = newValue;
                break;
            case // Normal Linefeed (LNM).
            20:
                unknownParameter(modeBit);
                // http://www.vt100.net/docs/vt510-rm/LNM
                break;
            case 34:
                // Normal cursor visibility - when using TERM=screen, see
                // http://www.gnu.org/software/screen/manual/html_node/Control-Sequences.html
                break;
            default:
                unknownParameter(modeBit);
                break;
        }
    }

    /**
     * NOTE: The parameters of this function respect the {@link #DECSET_BIT_ORIGIN_MODE}. Use
     * {@link #setCursorRowCol(int, int)} for absolute pos.
     */
    private void setCursorPosition(int x, int y) {
        boolean originMode = isDecsetInternalBitSet(DECSET_BIT_ORIGIN_MODE);
        int effectiveTopMargin = originMode ? mTopMargin : 0;
        int effectiveBottomMargin = originMode ? mBottomMargin : mRows;
        int effectiveLeftMargin = originMode ? mLeftMargin : 0;
        int effectiveRightMargin = originMode ? mRightMargin : mColumns;
        int newRow = Math.max(effectiveTopMargin, Math.min(effectiveTopMargin + y, effectiveBottomMargin - 1));
        int newCol = Math.max(effectiveLeftMargin, Math.min(effectiveLeftMargin + x, effectiveRightMargin - 1));
        setCursorRowCol(newRow, newCol);
    }

    /** Move what is between the margins down, blanking the rows it leaves; what passes the bottom margin is gone. */
    private void scrollRegionDown(int lines) {
        if (mLeftMargin == 0 && mRightMargin == mColumns) {
            mScreen.shiftRows(mTopMargin, mBottomMargin, lines, getStyle());
            return;
        }
        int width = mRightMargin - mLeftMargin;
        mScreen.blockCopy(mLeftMargin, mTopMargin, width, mBottomMargin - mTopMargin - lines, mLeftMargin, mTopMargin + lines);
        blockClear(mLeftMargin, mTopMargin, width, lines);
    }

    private void scrollDownOneLine() {
        if (isAlternateBufferActive()) mScrolls.addAlternate(1);
        else mScrolls.add(1);
        long currentStyle = getStyle();
        if (mLeftMargin != 0 || mRightMargin != mColumns) {
            // Horizontal margin: Do not put anything into scroll history, just non-margin part of screen up.
            mScreen.blockCopy(mLeftMargin, mTopMargin + 1, mRightMargin - mLeftMargin, mBottomMargin - mTopMargin - 1, mLeftMargin, mTopMargin);
            // .. and blank bottom row between margins:
            mScreen.blockSet(mLeftMargin, mBottomMargin - 1, mRightMargin - mLeftMargin, 1, ' ', currentStyle);
        } else {
            mScreen.scrollDownOneLine(mTopMargin, mBottomMargin, currentStyle);
        }
    }

    /**
     * Process the next ASCII character of a parameter.
     *
     * <p>You must use the ; character to separate parameters and : to separate sub-parameters.
     *
     * <p>Parameter characters modify the action or interpretation of the sequence. Originally
     * you can use up to 16 parameters per sequence, but following at least xterm and alacritty
     * we use a common space for parameters and sub-parameters, allowing 32 in total.
     *
     * <p>All parameters are unsigned, positive decimal integers, with the most significant
     * digit sent first. Any parameter greater than 9999 (decimal) is set to 9999
     * (decimal). If you do not specify a value, a 0 value is assumed. A 0 value
     * or omitted parameter indicates a default value for the sequence. For most
     * sequences, the default value is 1.
     *
     * <p>References:
     * <a href="https://vt100.net/docs/vt510-rm/chapter4.html#S4.3.3">VT510 Video Terminal Programmer Information: Control Sequences</a>
     * <a href="https://github.com/alacritty/vte/issues/22">alacritty/vte: Implement colon separated CSI parameters</a>
     * */
    private void parseArg(int b) {
        if (b >= '0' && b <= '9') {
            if (mArgIndex < mArgs.length) {
                int oldValue = mArgs[mArgIndex];
                int thisDigit = b - '0';
                int value;
                if (oldValue >= 0) {
                    value = oldValue * 10 + thisDigit;
                } else {
                    value = thisDigit;
                }
                if (value > 9999)
                    value = 9999;
                mArgs[mArgIndex] = value;
            }
            continueSequence(mEscapeState);
        } else if (b == ';' || b == ':') {
            if (mArgIndex + 1 < mArgs.length) {
                mArgIndex++;
                if (b == ':') {
                    mArgsSubParamsBitSet |= 1 << mArgIndex;
                }
            } else {
                logError("Too many parameters when in state: " + mEscapeState);
            }
            continueSequence(mEscapeState);
        } else {
            unknownSequence(b);
        }
    }

    private int getArg0(int defaultValue) {
        return getArg(0, defaultValue, true);
    }

    private int getArg1(int defaultValue) {
        return getArg(1, defaultValue, true);
    }

    private int getArg(int index, int defaultValue, boolean treatZeroAsDefault) {
        int result = mArgs[index];
        if (result < 0 || (result == 0 && treatZeroAsDefault)) {
            result = defaultValue;
        }
        return result;
    }

    private void collectOSCArgs(int b) {
        if (appendStringSequenceCodePoint(b)) {
            updateOscHandling();
            continueSequence(mEscapeState);
        } else {
            unknownSequence(b);
        }
    }

    /**
     * Raise the length limit for the OSCs that carry payloads. The prefix is tested once, when the
     * sequence first reaches its length: it never changes after that, and both prefixes are ASCII,
     * so a surrogate pair stepping over that length cannot be one of them.
     */
    private void updateOscHandling() {
        final int length = mOSCOrDeviceControlArgs.length();
        if (length == 5 && startsWith(mOSCOrDeviceControlArgs, "1337;")) {
            mIgnoreCrLfForOsc = true;
            mOscStringMaxLength = MAX_IMAGE_SEQUENCE_LENGTH;
        } else if (length == 3 && startsWith(mOSCOrDeviceControlArgs, "52;")) {
            mOscStringMaxLength = MAX_CLIPBOARD_SEQUENCE_LENGTH;
        }
    }

    private static boolean startsWith(CharSequence text, String prefix) {
        if (text.length() < prefix.length()) return false;
        for (int i = 0; i < prefix.length(); i++)
            if (text.charAt(i) != prefix.charAt(i)) return false;
        return true;
    }

    private boolean appendStringSequenceCodePoint(int codePoint) {
        int codeUnits = Character.charCount(codePoint);
        if (mOSCOrDeviceControlArgs.length() > mOscStringMaxLength - codeUnits)
            return false;
        mOSCOrDeviceControlArgs.appendCodePoint(codePoint);
        return true;
    }

    private static boolean isCsiState(int state) {
        switch(state) {
            case ESC_CSI:
            case ESC_CSI_QUESTIONMARK:
            case ESC_CSI_DOLLAR:
            case ESC_CSI_BIGGERTHAN:
            case ESC_CSI_BIGGERTHAN_ARGS_SPACE:
            case ESC_CSI_QUESTIONMARK_ARG_DOLLAR:
            case ESC_CSI_ARGS_SPACE:
            case ESC_CSI_ARGS_ASTERIX:
            case ESC_CSI_DOUBLE_QUOTE:
            case ESC_CSI_SINGLE_QUOTE:
            case ESC_CSI_EXCLAMATION:
            case ESC_CSI_UNSUPPORTED_PARAMETER_BYTE:
            case ESC_CSI_UNSUPPORTED_INTERMEDIATE_BYTE:
            case ESC_CSI_EQUAL:
            case ESC_CSI_LESSTHAN:
            case ESC_CSI_HASH:
                return true;
            default:
                return false;
        }
    }

    private void clearStringSequenceArgs() {
        mOSCOrDeviceControlArgs.setLength(0);
        if (mOSCOrDeviceControlArgs.capacity() > MAX_STRING_SEQUENCE_LENGTH * 2)
            mOSCOrDeviceControlArgs.trimToSize();
    }

    private void unimplementedSequence(int b) {
        logError("Unimplemented sequence char '" + (char) b + "' (U+" + String.format("%04x", b) + ")");
        finishSequence();
    }

    private void unknownSequence(int b) {
        logError("Unknown sequence char '" + (char) b + "' (numeric value=" + b + ")");
        finishSequence();
    }

    private void unknownParameter(int parameter) {
        logError("Unknown parameter: " + parameter);
        finishSequence();
    }

    private void logError(String errorType) {
        if (LOG_ESCAPE_SEQUENCES) {
            StringBuilder buf = new StringBuilder();
            buf.append(errorType);
            buf.append(", escapeState=");
            buf.append(mEscapeState);
            boolean firstArg = true;
            if (mArgIndex >= mArgs.length)
                mArgIndex = mArgs.length - 1;
            for (int i = 0; i <= mArgIndex; i++) {
                int value = mArgs[i];
                if (value >= 0) {
                    if (firstArg) {
                        firstArg = false;
                        buf.append(", args={");
                    } else {
                        buf.append(',');
                    }
                    buf.append(value);
                }
            }
            if (!firstArg)
                buf.append('}');
            finishSequenceAndLogError(buf.toString());
        }
    }

    private void finishSequenceAndLogError(String error) {
        if (LOG_ESCAPE_SEQUENCES)
            Logger.logWarn(mClient, LOG_TAG, error);
        finishSequence();
    }

    private void finishSequence() {
        // A cancelled kitty payload stream (CAN/SUB, or a runaway absorb) must tell the protocol
        // layer; finishing after a clean ST is a no-op because finishStream() already closed it.
        if (mEscapeState == ESC_APC_KITTY_PAYLOAD || mEscapeState == ESC_APC_KITTY_PAYLOAD_ESCAPE)
            mKittyGraphics.abortStream();
        mApcKitty = false;
        mApcKittyBuffered = false;
        mEscapeState = ESC_NONE;
        mIgnoreCrLfForOsc = false;
        mOscStringMaxLength = MAX_STRING_SEQUENCE_LENGTH;
        mCsiSequenceLength = 0;
        mApcSequenceLength = 0;
        mDcsSequenceLength = 0;
        mDcsSequenceMaxLength = MAX_STRING_SEQUENCE_LENGTH;
        ESC_P_escape = false;
        if (ESC_P_sixel) {
            mSixelReader.drop();
            ESC_P_sixel = false;
        }
        clearStringSequenceArgs();
    }

    /**
     * Send a Unicode code point to the screen.
     *
     * @param codePoint The code point of the character to display
     */
    private void emitCodePoint(int codePoint) {
        mLastEmittedCodePoint = codePoint;
        mLastTextBlockText = null;
        if (mUseLineDrawingUsesG0 ? mUseLineDrawingG0 : mUseLineDrawingG1) {
            // http://www.vt100.net/docs/vt102-ug/table5-15.html.
            switch(codePoint) {
                case '_':
                    // Blank.
                    codePoint = ' ';
                    break;
                case '`':
                    // Diamond.
                    codePoint = '◆';
                    break;
                case '0':
                    // Solid block;
                    codePoint = '█';
                    break;
                case 'a':
                    // Checker board.
                    codePoint = '▒';
                    break;
                case 'b':
                    // Horizontal tab.
                    codePoint = '␉';
                    break;
                case 'c':
                    // Form feed.
                    codePoint = '␌';
                    break;
                case 'd':
                    // Carriage return.
                    codePoint = '\r';
                    break;
                case 'e':
                    // Linefeed.
                    codePoint = '␊';
                    break;
                case 'f':
                    // Degree.
                    codePoint = '°';
                    break;
                case 'g':
                    // Plus-minus.
                    codePoint = '±';
                    break;
                case 'h':
                    // Newline.
                    codePoint = '\n';
                    break;
                case 'i':
                    // Vertical tab.
                    codePoint = '␋';
                    break;
                case 'j':
                    // Lower right corner.
                    codePoint = '┘';
                    break;
                case 'k':
                    // Upper right corner.
                    codePoint = '┐';
                    break;
                case 'l':
                    // Upper left corner.
                    codePoint = '┌';
                    break;
                case 'm':
                    // Left left corner.
                    codePoint = '└';
                    break;
                case 'n':
                    // Crossing lines.
                    codePoint = '┼';
                    break;
                case 'o':
                    // Horizontal line - scan 1.
                    codePoint = '⎺';
                    break;
                case 'p':
                    // Horizontal line - scan 3.
                    codePoint = '⎻';
                    break;
                case 'q':
                    // Horizontal line - scan 5.
                    codePoint = '─';
                    break;
                case 'r':
                    // Horizontal line - scan 7.
                    codePoint = '⎼';
                    break;
                case 's':
                    // Horizontal line - scan 9.
                    codePoint = '⎽';
                    break;
                case 't':
                    // T facing rightwards.
                    codePoint = '├';
                    break;
                case 'u':
                    // T facing leftwards.
                    codePoint = '┤';
                    break;
                case 'v':
                    // T facing upwards.
                    codePoint = '┴';
                    break;
                case 'w':
                    // T facing downwards.
                    codePoint = '┬';
                    break;
                case 'x':
                    // Vertical line.
                    codePoint = '│';
                    break;
                case 'y':
                    // Less than or equal to.
                    codePoint = '≤';
                    break;
                case 'z':
                    // Greater than or equal to.
                    codePoint = '≥';
                    break;
                case '{':
                    // Pi.
                    codePoint = 'π';
                    break;
                case '|':
                    // Not equal to.
                    codePoint = '≠';
                    break;
                case '}':
                    // UK pound.
                    codePoint = '£';
                    break;
                case '~':
                    // Centered dot.
                    codePoint = '·';
                    break;
            }
        }
        boolean precedingCellIsCurrent = mLastGraphemeColumn >= 0
            && mCursorRow == mLastGraphemeCursorRow
            && mCursorCol == mLastGraphemeCursorCol
            && mAboutToAutoWrap == mLastGraphemeAboutToAutoWrap;
        if (mGraphemeClusterer.accept(codePoint, precedingCellIsCurrent)) {
            mScreen.appendCodePointToCell(mLastGraphemeColumn, mLastGraphemeRow, codePoint);
            if (mGraphemeClusterer.shouldWidenCell()) widenFlag(codePoint);
            return;
        }
        final boolean autoWrap = isDecsetInternalBitSet(DECSET_BIT_AUTOWRAP);
        final int displayWidth = WcWidth.width(codePoint);
        if (displayWidth > 0) stepPastFilledRow();
        final boolean cursorInLastColumn = mCursorCol == lineEnd(mCursorCol) - 1;
        if (autoWrap) {
            if (cursorInLastColumn && ((mAboutToAutoWrap && displayWidth == 1) || displayWidth == 2)) {
                mScreen.setLineWrap(mCursorRow);
                mCursorCol = mLeftMargin;
                if (mCursorRow + 1 < mBottomMargin) {
                    mCursorRow++;
                } else {
                    scrollDownOneLine();
                }
            }
        } else if (cursorInLastColumn && displayWidth == 2) {
            // The behaviour when a wide character is output with cursor in the last column when
            // autowrap is disabled is not obvious - it's ignored here.
            return;
        }
        final int lineEnd = lineEnd(mCursorCol);
        if (mInsertMode && displayWidth > 0) {
            insertCells(mCursorCol, mCursorRow, displayWidth);
        }
        int offsetDueToCombiningChar = ((displayWidth <= 0 && mCursorCol > 0 && !mAboutToAutoWrap) ? 1 : 0);
        int column = mCursorCol - offsetDueToCombiningChar;
        // Fix TerminalRow.setChar() ArrayIndexOutOfBoundsException index=-1 exception reported
        // The offsetDueToCombiningChar would never be 1 if mCursorCol was 0 to get column/index=-1,
        // so was mCursorCol changed after the offsetDueToCombiningChar conditional by another thread?
        // TODO: Check if there are thread synchronization issues with mCursorCol and mCursorRow, possibly causing others bugs too.
        if (column < 0)
            column = 0;
        mScreen.setChar(column, mCursorRow, codePoint, getStyle(), mUnderlineColor, mCurrentHyperlinkId);
        mLastGraphemeRow = mCursorRow;
        mLastGraphemeColumn = column;
        if (autoWrap && displayWidth > 0)
            mAboutToAutoWrap = (mCursorCol == lineEnd - displayWidth);
        mCursorCol = Math.min(mCursorCol + displayWidth, lineEnd - 1);
        mLastGraphemeCursorRow = mCursorRow;
        mLastGraphemeCursorCol = mCursorCol;
        mLastGraphemeAboutToAutoWrap = mAboutToAutoWrap;
    }

    /**
     * The column a line written at {@code column} ends before: the right margin, or the edge of the
     * screen for a cursor that was put to the right of that margin, as in xterm.
     */
    private int lineEnd(int column) {
        return column < mRightMargin ? mRightMargin : mColumns;
    }

    /**
     * The flag whose second letter just joined the first takes two cells. Its first letter was
     * written as a character of one cell, so what a wide character does as it is written is done
     * here: going to the next line when the row has one cell left, and inserting its other cell.
     */
    private void widenFlag(int secondLetter) {
        // A sized block says itself how many cells its text takes.
        if (mScreen.isTextSizeCell(mLastGraphemeColumn, mLastGraphemeRow)) return;
        final boolean autoWrap = isDecsetInternalBitSet(DECSET_BIT_AUTOWRAP);
        if (mLastGraphemeColumn == lineEnd(mLastGraphemeColumn) - 1) {
            // Without a next line to go to it stays in its one cell.
            if (!autoWrap || mRightMargin - mLeftMargin < 2) return;
            mScreen.setChar(mLastGraphemeColumn, mLastGraphemeRow, ' ', getStyle(), mUnderlineColor,
                mCurrentHyperlinkId);
            mScreen.setLineWrap(mCursorRow);
            if (mCursorRow + 1 < mBottomMargin) {
                mCursorRow++;
            } else {
                scrollDownOneLine();
            }
            if (mInsertMode) insertCells(mLeftMargin, mCursorRow, 1);
            mScreen.setChar(mLeftMargin, mCursorRow, mGraphemeClusterer.firstCodePoint(), getStyle(),
                mUnderlineColor, mCurrentHyperlinkId);
            mScreen.appendCodePointToCell(mLeftMargin, mCursorRow, secondLetter);
            mLastGraphemeColumn = mLeftMargin;
            mLastGraphemeRow = mCursorRow;
        }
        final int column = mLastGraphemeColumn;
        if (mInsertMode && mScreen.canWidenCell(column, mLastGraphemeRow))
            insertCells(column + 1, mLastGraphemeRow, 1);
        final int width = mScreen.widenCell(column, mLastGraphemeRow) ? 2 : 1;
        if (autoWrap) mAboutToAutoWrap = column == lineEnd(column) - width;
        mCursorCol = Math.min(column + width, lineEnd(column) - 1);
        mLastGraphemeCursorRow = mCursorRow;
        mLastGraphemeCursorCol = mCursorCol;
        mLastGraphemeAboutToAutoWrap = mAboutToAutoWrap;
    }

    /** Move what is at {@code column} and after it {@code cells} to the right, up to the right margin. */
    private void insertCells(int column, int row, int cells) {
        final int destination = column + cells;
        final int end = lineEnd(column);
        if (destination < end)
            mScreen.blockCopy(column, row, end - destination, 1, destination, row);
    }

    /**
     * While the wrap is held back the cursor stands on the character that filled the row. When a
     * resize gave that row room, output goes on after the character instead of over it, unless the
     * cursor was moved since.
     */
    private void stepPastFilledRow() {
        if (mFilledRowCursorCol < 0) return;
        if (mAboutToAutoWrap && mCursorCol == mFilledRowCursorCol && mCursorRow == mFilledRowCursorRow
            && mCursorCol < lineEnd(mCursorCol) - 1) {
            mCursorCol++;
            mAboutToAutoWrap = false;
        }
        mFilledRowCursorCol = mFilledRowCursorRow = -1;
    }

    private void setCursorRow(int row) {
        mCursorRow = row;
        mAboutToAutoWrap = false;
        resetGraphemeTracking();
    }

    private void setCursorCol(int col) {
        mCursorCol = col;
        mAboutToAutoWrap = false;
        resetGraphemeTracking();
    }

    /**
     * Set the cursor mode, but limit it to margins if {@link #DECSET_BIT_ORIGIN_MODE} is enabled.
     */
    private void setCursorColRespectingOriginMode(int col) {
        setCursorPosition(col, mCursorRow);
    }

    /**
     * TODO: Better name, distinguished from {@link #setCursorPosition(int, int)} by not regarding origin mode.
     */
    private void setCursorRowCol(int row, int col) {
        mCursorRow = Math.max(0, Math.min(row, mRows - 1));
        mCursorCol = Math.max(0, Math.min(col, mColumns - 1));
        mAboutToAutoWrap = false;
        resetGraphemeTracking();
    }

    /** Rows scrolled since the last {@link #clearScrollCounter()}; the view takes them through {@link #getContent()}. */
    public int getScrollCounter() {
        return mScrolls.pending;
    }

    public void clearScrollCounter() {
        mScrolls.pending = 0;
    }

    public boolean isAutoScrollDisabled() {
        return mAutoScrollDisabled;
    }

    public void toggleAutoScrollDisabled() {
        mAutoScrollDisabled = !mAutoScrollDisabled;
    }

    /**
     * Reset terminal state so user can interact with it regardless of present state.
     */
    public void reset() {
        resetGraphemeTracking();
        setCursorStyle();
        mArgIndex = 0;
        mContinueSequence = false;
        mEscapeState = ESC_NONE;
        mInsertMode = false;
        mTopMargin = mLeftMargin = 0;
        mBottomMargin = mRows;
        mRightMargin = mColumns;
        mAboutToAutoWrap = false;
        mForeColor = mSavedStateMain.mSavedForeColor = mSavedStateAlt.mSavedForeColor = TextStyle.COLOR_INDEX_FOREGROUND;
        mBackColor = mSavedStateMain.mSavedBackColor = mSavedStateAlt.mSavedBackColor = TextStyle.COLOR_INDEX_BACKGROUND;
        mUnderlineColor = mSavedStateMain.mSavedUnderlineColor = mSavedStateAlt.mSavedUnderlineColor = TextStyle.DECORATION_COLOR_DEFAULT;
        mUnderlineStyle = mSavedStateMain.mSavedUnderlineStyle = mSavedStateAlt.mSavedUnderlineStyle = TextStyle.UNDERLINE_STYLE_NONE;
        mCurrentHyperlinkId = TerminalHyperlinks.NO_LINK;
        mHyperlinks.clear();
        mLastCommandExitCode = COMMAND_EXIT_CODE_UNKNOWN;
        mProgressState = PROGRESS_STATE_NONE;
        mProgressValue = 0;
        mShellIntegrationCommandRunning = false;
        mShellIntegrationSeen = false;
        mKeyboardModesMain.reset();
        mKeyboardModesAlt.reset();
        setDefaultTabStops();
        mUseLineDrawingG0 = mUseLineDrawingG1 = false;
        mUseLineDrawingUsesG0 = true;
        mSavedStateMain.mSavedCursorRow = mSavedStateMain.mSavedCursorCol = mSavedStateMain.mSavedEffect = mSavedStateMain.mSavedDecFlags = 0;
        mSavedStateAlt.mSavedCursorRow = mSavedStateAlt.mSavedCursorCol = mSavedStateAlt.mSavedEffect = mSavedStateAlt.mSavedDecFlags = 0;
        mCurrentDecSetFlags = 0;
        // Initial wrap-around is not accurate but makes terminal more useful, especially on a small screen:
        setDecsetinternalBit(DECSET_BIT_AUTOWRAP, true);
        setDecsetinternalBit(DECSET_BIT_CURSOR_ENABLED, true);
        mSavedStateMain.mSavedAboutToAutoWrap = mSavedStateAlt.mSavedAboutToAutoWrap = false;
        mSavedStateMain.mSavedOnFilledRow = mSavedStateAlt.mSavedOnFilledRow = false;
        mSavedDecSetFlags = mSavedStateMain.mSavedDecFlags = mSavedStateAlt.mSavedDecFlags = mCurrentDecSetFlags;
        // XXX: Should we set terminal driver back to IUTF8 with termios?
        mUtf8Index = mUtf8ToFollow = 0;
        mSynchronizedUpdateDeadline = 0;
        mColors.clearStack();
        mColors.reset();
        mSession.onColorsChanged();
        mLastReportedDark = isDefaultBackgroundDark();
        ESC_P_escape = false;
        ESC_P_sixel = false;
        mSixelReader.drop();
        mOscStringMaxLength = MAX_STRING_SEQUENCE_LENGTH;
        mCsiSequenceLength = 0;
        mApcSequenceLength = 0;
        mKittyGraphics.abortStream();
        mApcKitty = false;
        mApcKittyBuffered = false;
        mDcsSequenceLength = 0;
        mDcsSequenceMaxLength = MAX_STRING_SEQUENCE_LENGTH;
        clearStringSequenceArgs();
        mIgnoreCrLfForOsc = false;
        mITermImage = null;
        mKittyGraphics.reset();
        mKittyNotifications.reset();
        mKittyClipboard.reset();
        mPointerShapeStack.clear();
        setPointerShape(null);
        clearExtraCursors();
        mExtraCursorColor.type = mExtraCursorColor.value = 0;
        mExtraCursorTextColor.type = mExtraCursorTextColor.value = 0;
        if (mGhostty != null) {
            try {
                mGhostty.reset();
                mGhosttyContent.forgetHistory();
                // The pointer shape was just reset to the terminal's own; Ghostty's is only recorded.
                mGhosttyMouseShape = -1;
                applyGhosttyState();
            } catch (RuntimeException e) {
                ghosttyFailed(e);
            }
        }
    }

    /**
     * Whether the current default background counts as dark, by the WCAG relative luminance of its
     * sRGB components: kitty derives the same binary answer from the background and never reports
     * "unknown".
     */
    private boolean isDefaultBackgroundDark() {
        return relativeLuminance(mColors.mCurrentColors[TextStyle.COLOR_INDEX_BACKGROUND]) < 0.5;
    }

    static double relativeLuminance(int color) {
        double r = linearizeSrgbComponent((color >> 16) & 0xFF);
        double g = linearizeSrgbComponent((color >> 8) & 0xFF);
        double b = linearizeSrgbComponent(color & 0xFF);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private static double linearizeSrgbComponent(int component) {
        double c = component / 255.0;
        return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    /** The color preference report, "CSI ? 997 ; 1 n" for dark and "CSI ? 997 ; 2 n" for light. */
    private static String colorPreferenceReport(boolean dark) {
        return "\033[?997;" + (dark ? 1 : 2) + "n";
    }

    /**
     * Report a dark/light flip of the default background to the program, once per flip, but only
     * while mode 2031 is set. A color change that keeps the class is silent.
     */
    private void notifyColorPreferenceIfChanged() {
        if (mGhostty != null)
            return; // the Fast core owns DSR 996 and mode 2031
        if (!isDecsetInternalBitSet(DECSET_BIT_COLOR_PREFERENCE_NOTIFICATIONS))
            return;
        boolean dark = isDefaultBackgroundDark();
        if (dark == mLastReportedDark)
            return;
        mLastReportedDark = dark;
        mSession.write(colorPreferenceReport(dark));
    }

    /**
     * Reload the default palette after the app changed the color scheme, reporting the flip to a
     * program that asked for mode 2031. The app has no other way into the emulator's colors.
     */
    public void resetColorsToScheme() {
        mColors.reset();
        mSession.onColorsChanged();
        if (mGhostty != null) {
            byte[] report = mGhostty.setColorScheme(isDefaultBackgroundDark());
            if (report != null) mSession.write(report, 0, report.length);
            return;
        }
        notifyColorPreferenceIfChanged();
    }

    /** Formats a color as xterm's "rgb:RRRR/GGGG/BBBB", 16 bits per channel. */
    private static String rgbColorSpec(int color) {
        int r = (65535 * ((color & 0x00FF0000) >> 16)) / 255;
        int g = (65535 * ((color & 0x0000FF00) >> 8)) / 255;
        int b = (65535 * ((color & 0x000000FF))) / 255;
        return String.format(Locale.US, "rgb:%04x/%04x/%04x", r, g, b);
    }

    private void resetGraphemeTracking() {
        mLastTextBlockText = null;
        mGraphemeClusterer.reset();
        mLastGraphemeRow = mLastGraphemeColumn = -1;
        mLastGraphemeCursorRow = mLastGraphemeCursorCol = -1;
        mLastGraphemeAboutToAutoWrap = false;
    }

    long getKittyGraphicsBytes() {
        return mMainBuffer.getKittyImageBytes() + mAltBuffer.getKittyImageBytes();
    }

    /** Resolve the stored image and virtual placement referenced by a U+10EEEE cell. */
    public boolean getKittyImagePlaceholder(long imageId, long placementId,
                                            KittyImagePlaceholder out) {
        if (mGhosttyImages != null) return mGhosttyImages.placeholder(imageId, placementId, out);
        return mKittyGraphics.getPlaceholder(imageId, placementId, out);
    }

    /**
     * The pixel generation of a stored kitty image — see {@link KittyImagePlaceholder#generation}
     * — without resolving a placement. 0 when there is no such image, so a renderer that asked
     * about an id whose image had not arrived yet sees the answer move when it does.
     */
    public long getKittyImageGeneration(long imageId) {
        if (mGhosttyImages != null) return mGhosttyImages.imageGeneration(imageId);
        return mKittyGraphics.imageGeneration(imageId);
    }

    /**
     * Bumped whenever a kitty placement is added, moved, re-cropped or deleted, or an animation
     * frame flip points placements at new pixels. Placements are a layer over the cells, so no cell
     * the renderer compares moves when they do; this is what tells it something did.
     */
    public long getKittyPlacementGeneration() {
        if (mGhosttyImages != null) return mGhosttyImages.placementsGeneration();
        return mKittyPlacementGeneration;
    }

    void noteKittyPlacementPixelsReplaced() {
        mKittyPlacementGeneration++;
    }

    boolean hasKittyVirtualPlacement(long imageId, long placementId) {
        return mKittyGraphics.hasVirtualPlacement(imageId, placementId);
    }

    /**
     * Put a kitty placement on the current screen: anchor its top-left cell at ({@code row},
     * {@code col}), and draw {@code bitmap}'s {@code source} rectangle {srcX, srcY, srcW, srcH} into
     * {@code width} x {@code height} reported pixels, {@code offsetX}/{@code offsetY} into that cell.
     *
     * <p>A placement command with a placement id replaces its own (image, placement) pair, and it
     * does so in place: the existing placement object is re-anchored and its fields updated, so a
     * program that moves a picture a few pixels a frame costs a field write and one redraw, with
     * nothing decoded, cropped or composited. A transmission that displays ({@code a=T}) replaces
     * the image, so its old placements go.</p>
     *
     * @param ownsBitmap whether the placement owns {@code bitmap} (an unstored transmission) or
     *     shares the image store's.
     */
    boolean placeKittyGraphics(Bitmap bitmap, boolean ownsBitmap, long ownedBytes,
                               KittyGraphicsProtocol.Command command, long imageId, int row, int col,
                               int[] source, int width, int height, int offsetX, int offsetY,
                               int cellWidth, int cellHeight) {
        // A picture taller than the screen may have pushed its own top row into the scrollback
        // while the cursor moved past it; it is anchored there, as the text it came with is.
        if (bitmap == null || row < -mScreen.getActiveTranscriptRows() || row >= mRows
            || col < 0 || col >= mColumns)
            return false;
        mPlacingKittyGraphics = true;
        try {
            KittyPlacement placement = null;
            if (command.action == 'p') {
                // Unidentified placements are additive, which is what makes several per image work.
                if (command.placementId != 0) {
                    placement = mScreen.findKittyPlacement(imageId, command.placementId);
                    if (placement != null && placement.anchor != null)
                        placement.anchor.removeKittyPlacement(placement);
                }
            } else if (imageId != 0) {
                mMainBuffer.deleteKittyImages(imageId, true);
                mAltBuffer.deleteKittyImages(imageId, true);
            }
            long previousBytes = placement == null ? 0 : placement.ownedBytes;
            long addedBytes = ownsBitmap ? Math.max(0, ownedBytes) : 0;
            if (addedBytes > 0
                && getKittyGraphicsBytes() - previousBytes + addedBytes > KittyGraphicsProtocol.MAX_DECODED_BYTES) {
                return false;
            }
            if (placement == null) placement = new KittyPlacement(imageId, command.placementId);
            placement.bitmap = bitmap;
            placement.ownsBitmap = ownsBitmap;
            placement.ownedBytes = addedBytes;
            placement.z = command.z;
            placement.column = col;
            placement.sourceX = source[0];
            placement.sourceY = source[1];
            placement.sourceWidth = source[2];
            placement.sourceHeight = source[3];
            placement.width = width;
            placement.height = height;
            placement.offsetX = offsetX;
            placement.offsetY = offsetY;
            placement.cellWidth = Math.max(1, cellWidth);
            placement.cellHeight = Math.max(1, cellHeight);
            placement.fitToColumns(mColumns);
            placement.rows = Math.max(1, (height + offsetY + placement.cellHeight - 1) / placement.cellHeight);
            mScreen.putKittyPlacement(placement, row);
            mKittyPlacementGeneration++;
            return true;
        } finally {
            mPlacingKittyGraphics = false;
        }
    }

    /**
     * The kitty placements that reach into the {@code rowCount} rows from external row
     * {@code topRow} of the current screen, for the renderer to draw over the cells.
     */
    public void collectKittyPlacements(int topRow, int rowCount, java.util.List<KittyPlacement> out) {
        // The renderer asks once per drawn frame, which is when the Ghostty core ticks animations.
        if (mGhosttyImages != null) {
            mGhosttyImages.collect(topRow, rowCount, mCellWidthPixels, mCellHeightPixels, out);
            return;
        }
        mScreen.collectVisibleKittyPlacements(topRow, rowCount, out);
    }

    /** The kitty graphics protocol of this terminal, for tests in this package. */
    KittyGraphicsProtocol kittyGraphics() {
        return mKittyGraphics;
    }

    /**
     * Supplies the first row on display, negative into the scrollback. The view owns scrolling, so
     * the position is pulled when it is needed rather than pushed from a dozen scroll sites where
     * one missed call would leave an animation stuck.
     */
    public interface TopRowProvider {
        int topRow();
    }

    private TopRowProvider mTopRowProvider;

    public void setTopRowProvider(TopRowProvider provider) {
        mTopRowProvider = provider;
    }

    /**
     * Whether any cell displaying this kitty image is on screen. With no view attached there is
     * nothing to hide behind, so everything counts as visible.
     */
    boolean isKittyImageOnScreen(long imageId) {
        if (mTopRowProvider == null) return true;
        return mScreen.hasKittyImageInRows(imageId, mTopRowProvider.topRow(), mRows);
    }

    /** Whether any U+10EEEE cell is in view, the coarse test for placeholder-displayed images. */
    boolean isAnyKittyPlaceholderCellOnScreen() {
        if (mTopRowProvider == null) return true;
        return mScreen.hasKittyPlaceholderCellInRows(mTopRowProvider.topRow(), mRows);
    }

    /**
     * Set while a placement is being written. Replacing a placement deletes its old cells before
     * it adds the new ones, and adding them can scroll — so without this a sweep landing in that
     * window would see a live animation with nothing displaying it and throw its frames away.
     */
    private boolean mPlacingKittyGraphics;

    /**
     * Report whether this terminal's output is on screen, so kitty animations can be suspended
     * while it is not. Frames and playback position are kept either way; only the ticking stops.
     */
    public void setKittyAnimationsVisible(boolean visible) {
        if (mGhosttyImages != null) mGhosttyImages.setVisible(visible);
        mKittyGraphics.setAnimationsVisible(visible);
    }

    /** Release every kitty graphics resource, including the pending animation tick. */
    public void shutdownKittyGraphics() {
        releaseGhosttyImages();
        if (mGhostty != null) mGhostty.dropImages();
        mKittyGraphics.shutdown();
    }

    /**
     * Write the line that says the process has ended. The process may have died in the middle of an
     * escape sequence, which would take the line as its own text, so a Ghostty core is told to
     * abandon it (CAN) first.
     */
    void appendExitLine(String line) {
        byte[] bytes = (isGhosttyCoreActive() ? "\030" + line : line).getBytes(StandardCharsets.UTF_8);
        append(bytes, bytes.length);
    }

    /**
     * Before any session: the share of the terminal image frame quota this process may hold, below
     * 1 for a while after the app was killed for low memory (the app's memory budget decides).
     */
    public static void setImageFrameQuotaScale(float scale) {
        KittyImageStore.setFrameQuotaScale(scale);
    }

    /**
     * Under memory pressure, give up animation and keep the picture: every stored animation drops
     * its frames and pauses on the frame it shows. The placements stay, so no cell goes
     * blank and no session is lost.
     */
    public void dropKittyAnimationFrames() {
        // The Ghostty core keeps no frames here, only bitmaps of what is on screen: drop those.
        if (mGhosttyImages != null) mGhosttyImages.trim();
        mKittyGraphics.dropAllAnimationFrames();
    }

    private void onKittyCellsCollected() {
        if (mPlacingKittyGraphics) return;
        mKittyGraphics.dropFramesOfUnreachableImages();
    }

    /** Whether a U+10EEEE cell survives on either screen, so virtual placements stay reachable. */
    boolean hasAnyKittyPlaceholderCell() {
        return mMainBuffer.hasAnyKittyPlaceholderCell() || mAltBuffer.hasAnyKittyPlaceholderCell();
    }

    /** Live placements of one stored kitty image on both screens, for animation frame flips. */
    java.util.List<KittyPlacement> kittyPlacementsFor(long imageId) {
        java.util.List<KittyPlacement> result = new java.util.ArrayList<>();
        mMainBuffer.collectKittyPlacements(imageId, result);
        mAltBuffer.collectKittyPlacements(imageId, result);
        return result;
    }

    /** Delete the kitty placements the filter matches on the current screen, returning them. */
    java.util.List<KittyPlacement> deleteKittyPlacements(TerminalBuffer.KittyPlacementFilter filter,
                                                         boolean includeScrollback) {
        java.util.List<KittyPlacement> deleted = mScreen.deleteKittyImages(filter, includeScrollback);
        if (!deleted.isEmpty()) mKittyPlacementGeneration++;
        return deleted;
    }

    void advanceKittyGraphicsCursor(KittyGraphicsProtocol.Command command, int imageWidth, int imageHeight,
                                    int row, int col, int cellWidth, int cellHeight) {
        if (command.noCursorMovement) return;
        int columns = Math.min(mColumns - col, (imageWidth + cellWidth - 1) / cellWidth);
        int rows = (imageHeight + cellHeight - 1) / cellHeight;
        int nextColumn = col + columns;
        if (nextColumn < mColumns) {
            rows--;
        } else {
            nextColumn = 0;
        }
        setCursorRowCol(row, col);
        while (rows-- > 0) doLinefeed();
        setCursorCol(nextColumn);
    }

    /** Remove one image's placements from both screens, as a retransmission replacement requires. */
    void deleteKittyImageEverywhere(long imageId) {
        if (mMainBuffer.deleteKittyImages(imageId, true) + mAltBuffer.deleteKittyImages(imageId, true) > 0)
            mKittyPlacementGeneration++;
    }

    void deleteVisibleKittyGraphics() {
        if (mScreen.deleteKittyImages(-1, false) > 0) mKittyPlacementGeneration++;
    }

    void deleteAllKittyGraphics() {
        if (mMainBuffer.deleteKittyImages(-1, true) + mAltBuffer.deleteKittyImages(-1, true) > 0)
            mKittyPlacementGeneration++;
    }

    /**
     * The long-press selection's text, for copy, cut and read-aloud. With Clipboard Cleanup on
     * this runs through {@link ClipboardCleanup#forCopy(String)}; it is the one caller of this
     * method ({@link com.termux.view.textselection.TextSelectionCursorController}), so cleanup
     * lands here rather than in {@link TerminalBuffer#getSelectedText}, whose other callers
     * (transcripts, find, AI context) must see the text exactly as it sits on screen.
     */
    public String getSelectedText(int x1, int y1, int x2, int y2) {
        String selectedText = getContent().text(x1, y1, x2, y2);
        return mClipboardCleanupEnabled ? ClipboardCleanup.forCopy(selectedText) : selectedText;
    }

    /** used to read aloud the character under the cursor in A11Y */
    public Character getChar(int x, int y) {
        return mScreen.getChar(x, y);
    }

    /** Get the terminal session's title (null if not set). */
    public String getTitle() {
        return mTitle;
    }

    /**
     * Change the terminal session's title.
     */
    private void setTitle(String newTitle) {
        String oldTitle = mTitle;
        mTitle = newTitle;
        if (!Objects.equals(oldTitle, newTitle)) {
            mSession.titleChanged(oldTitle, newTitle);
        }
    }

    /**
     * If DECSET 2004 is set, prefix paste with "\033[200~" and suffix with "\033[201~".
     */
    public void paste(String text) {
        // First: with Clipboard Cleanup on, trim a single-line paste's trailing whitespace and
        // newline (Windows Terminal's TrimPaste) so a copied one-line command runs immediately
        // instead of queuing an empty line behind it. A multi-line paste is left alone.
        if (mClipboardCleanupEnabled) text = ClipboardCleanup.forPaste(text);
        // Second: Always remove escape key and C1 control characters [0x80,0x9F]:
        text = text.replaceAll("(\u001B|[\u0080-\u009F])", "");
        // Third: Replace all newlines (\n) or CRLF (\r\n) with carriage returns (\r).
        text = text.replaceAll("\r?\n", "\r");
        // Then: Implement bracketed paste mode if enabled:
        boolean bracketed = isDecsetInternalBitSet(DECSET_BIT_BRACKETED_PASTE_MODE);
        if (bracketed)
            mSession.write("\033[200~");
        mSession.write(text);
        if (bracketed)
            mSession.write("\033[201~");
    }

    /**
     * http://www.vt100.net/docs/vt510-rm/DECSC
     */
    static final class SavedScreenState {

        /**
         * Saved state of the cursor position, Used to implement the save/restore cursor position escape sequences.
         */
        int mSavedCursorRow, mSavedCursorCol;

        int mSavedEffect, mSavedForeColor, mSavedBackColor;

        int mSavedUnderlineStyle;

        int mSavedUnderlineColor = TextStyle.DECORATION_COLOR_DEFAULT;

        int mSavedDecFlags;

        /** The cursor stood on the character that filled its row, so the next one wraps. */
        boolean mSavedAboutToAutoWrap;

        /** That row has got room since, see {@link #stepPastFilledRow}. */
        boolean mSavedOnFilledRow;

        boolean mUseLineDrawingG0, mUseLineDrawingG1, mUseLineDrawingUsesG0 = true;
    }

    @Override
    public String toString() {
        return "TerminalEmulator[size=" + mScreen.mColumns + "x" + mScreen.mScreenRows + ", margins={" + mTopMargin + "," + mRightMargin + "," + mBottomMargin + "," + mLeftMargin + "}]";
    }
}
