package com.termux.view;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.ActionMode;
import android.view.HapticFeedbackConstants;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MotionEvent;
import android.view.PointerIcon;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewTreeObserver;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.DecelerateInterpolator;
import android.view.autofill.AutofillManager;
import android.view.autofill.AutofillValue;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputContentInfo;
import android.widget.Scroller;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import com.termux.terminal.GhosttyKeys;
import com.termux.terminal.KeyHandler;
import com.termux.terminal.KittyKeyEncoder;
import com.termux.terminal.TerminalContent;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalLinks;
import com.termux.terminal.TerminalSession;
import com.termux.terminal.TextStyle;
import com.termux.view.textselection.TextSelectionCursorController;

import java.util.Arrays;
import java.util.Objects;

/**
 * View displaying and interacting with a {@link TerminalSession}.
 */
public final class TerminalView extends View {

    /**
     * Log terminal view key and IME events.
     */
    private static boolean TERMINAL_VIEW_KEY_LOGGING_ENABLED = false;

    /**
     * The currently displayed terminal session, whose emulator is {@link #mEmulator}.
     */
    public TerminalSession mTermSession;

    /**
     * Our terminal emulator whose session is {@link #mTermSession}.
     */
    public TerminalEmulator mEmulator;

    public TerminalRenderer mRenderer;
    /** Kept here and given to every renderer this view builds: a text size or font change replaces it. */
    private boolean mCursorSuppressed;

    /**
     * The focus last reported to the emulator (DECSET 1004): this view's own focus and its window's
     * together. Kept so a change in either reports once, and a session switch hands it over.
     */
    private boolean mReportedFocus;

    /**
     * How long a pane has to stay hidden before its program is told (DECSET 2033). Becoming visible
     * is reported at once; the wait keeps a scrub across several Trmx columns from flipping a
     * program between its hidden and full frame rate.
     */
    static final long HIDDEN_REPORT_DWELL_MS = 200;

    /** The pane is hidden by a Linux window standing over the Terminal page. */
    public static final int HIDDEN_BY_LINUX_WINDOW = 1;
    /** The pane is hidden by its Trmx column being wholly off screen. */
    public static final int HIDDEN_BY_TRMX_COLUMN = 1 << 1;

    /** The {@code HIDDEN_BY_*} inputs that say the pane cannot be seen right now. */
    private int mHiddenBy;
    /** What the program was last told: 1 visible, 0 hidden, -1 nothing yet (a new session). */
    private int mReportedVisible = -1;
    /** The answer the latest update computed; the dwell reports it only if it is still hidden. */
    private boolean mVisibleNow = true;
    private boolean mHiddenReportPending;
    private final Runnable mReportHidden = () -> {
        mHiddenReportPending = false;
        if (!mVisibleNow) sendVisibility(false);
    };

    /**
     * Whether this pane's cursor trail listener is turned on: the preference and the device's
     * power state, folded together by whoever installed the listener. Kept here rather than only
     * forwarded, so a listener installed after the policy already ran (a pane created mid-session)
     * still learns the current state instead of defaulting to on.
     */
    private boolean mCursorTrailEnabled = true;

    /**
     * Told about this pane's cursor every frame it might have moved, and about the discontinuities
     * — session switch, resize, scroll or prompt jump — that must not be smeared across. Owned by
     * whoever composes the panes, since the trail itself is drawn above all of them, not by any one
     * view; see {@link com.termux.view.TerminalView.CursorTrailListener}.
     */
    @Nullable private CursorTrailListener mCursorTrailListener;

    /** Per-pane timing counters; recording uses only primitive fields and fixed arrays. */
    private final TerminalRenderMetrics mRenderMetrics = new TerminalRenderMetrics();

    /**
     * A sink for what key input actually reached the shell, for the app's key inspector.
     * <p>
     * The point of reporting it from here is that this is where the encoders are chosen, so a
     * diagnostic sees what was really written rather than a second guess at it.
     * </p>
     */
    public interface KeyInputProbe {

        /**
         * @param encoder which encoder produced the bytes: "kitty", "keyhandler" or "text".
         * @param bytes   what was written to the shell.
         */
        void onKeyBytesWritten(String encoder, String bytes);
    }

    /** Null in normal use; set only while the key inspector is open. */
    @Nullable
    private KeyInputProbe mKeyInputProbe;

    public TerminalViewClient mClient;

    private boolean mUseTransparentFrameClear;
    /**
     * A split-pane drag may change this view's Android bounds many times per second. Sending every
     * intermediate geometry to the PTY generates a SIGWINCH storm and makes interactive shells
     * repaint their prompt repeatedly. The pane controller pauses those updates for the duration
     * of the gesture and commits the final rows/columns once the drag is released.
     */
    private boolean mTerminalSizeUpdatesPaused;
    private boolean mTerminalSizeUpdatePending;
    /**
     * While a held resize is pending, the slack kept above the grid: the slack it had when the
     * hold began, so the old grid stays anchored at the top of a pane that grows or shrinks under
     * it (background below, cut at the bottom) instead of being re-centred each frame. -1 at rest,
     * where the grid is centred in its view as usual (ADR 0019).
     */
    private int mHeldGridSlackPx = -1;
    /**
     * What the last draw reported to the cursor trail with: the held slack it drew with and the
     * emulator's cursor-move stamp, so the next draw can tell a cursor the pane's geometry moved on
     * screen from one the program moved ({@link #cursorTrailSnaps}).
     */
    private int mTrailHeldSlackPx = -1;
    private long mTrailCursorStampMillis = Long.MIN_VALUE;
    /**
     * Pixels at the top of this view that the text keeps clear of while the view's own bounds (and
     * the glass behind it) still reach there: the camera's band when Full screen lifts the pane to
     * the screen's top edge (FullScreenCornerPolicy). The rows are counted in what is left below
     * it and the grid is centred there; zero everywhere else, which is exactly the old layout.
     */
    private int mTextTopInsetPx;
    /**
     * Room kept clear below the grid, px: a bare pane's reach under the fold's capsules, which the
     * pane's glass still reaches. The rows are counted in what is left above it and the grid is
     * centred there; zero everywhere else. While the transcript is scrolled back, the lines below
     * the screen are drawn there; scrolled back by no more than this room, the view still follows
     * the output ({@link #followsOutput}).
     */
    private int mTextBottomInsetPx;
    /**
     * Whether the lines that scrolled away above the grid are drawn in the text top inset
     * ({@link #setHistoryBand}): a bare pane's band under the Workspace's top bar. The grid, the
     * rows the session is sized to and every touch stay where the inset puts them.
     */
    private boolean mHistoryBand;
    /** How strongly the band is drawn, 0 to 1: it fades in or out when it turns on or off. */
    private float mHistoryBandShown;
    @Nullable private ValueAnimator mHistoryBandFade;
    /** How far above the grid the lines that scrolled away are drawn, past the view's top ({@link #setLinesAbove}). */
    private int mLinesAbovePx;
    @Nullable private Paint mHistoryBandVeil;
    private static final android.graphics.PorterDuffXfermode VEIL_OUT =
        new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_OUT);
    private static final android.graphics.PorterDuffXfermode VEIL_UNDER =
        new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_OVER);
    /** How long the band takes to come or go (spec bare-single-window: Live glass starting or stopping). */
    static final long HISTORY_BAND_FADE_MS = 220L;
    /**
     * The pane wall's slide moves the keyboard over or off this view's bottom edge while the grid
     * keeps its rows until the settle (ADR 0003). From {@link #beginTravelDisplacement} to the
     * resize that ends it, the grid is drawn from where it stood when the travel began — the
     * view's top does not move during a slide, only its bottom — displaced toward where that
     * resize will put it, so the resize lands on rows that are already there.
     */
    private boolean mTravelActive;
    /** The vertical content offset and the height the grid was drawn at when the travel began. */
    private float mTravelAnchorOffsetPx;
    private int mTravelAnchorHeightPx;
    /** How far down the grid is drawn from the anchor this frame; negative is up. */
    private float mTravelDisplacementPx;
    /**
     * How many rows the settle's resize will bring into view above the rows on screen: the
     * transcript a growth reveals over a bottom-anchored grid, 0 for a shrink and on the
     * alternate screen. The travel draws them already, in the room the view is gaining.
     */
    private int mTravelRevealRows;
    /** What the centring slack above the grid changes by at the settle, and how far the travel is. */
    private float mTravelHeadroomChangePx;
    private float mTravelProgress;
    /** Whether the reflow that ends this travel is to be frosted; set by the settle. */
    private boolean mFrostOnTravelReflow;
    /** Whether this travel is frosted throughout ({@link #holdTravelFrost}), to thaw as it ends. */
    private boolean mTravelFrostHeld;
    /** Frame-source counters for the idle audit. */
    private static final com.termux.terminal.FrameProbe.Source TERMINAL_SCROLL = com.termux.terminal.FrameProbe.source("terminal.scroll");
    private static final com.termux.terminal.FrameProbe.Source TERMINAL_REFLOWFROST = com.termux.terminal.FrameProbe.source("terminal.reflowFrost");
    /** The frost's change, while one runs (API 31+), and how deep it stands, 0 to 1. */
    @Nullable private ValueAnimator mReflowFrost;
    private float mReflowFrostLevel;
    /** How long the frost over a travel's reflow takes to thaw. */
    static final long REFLOW_FROST_MS = 110L;
    /** How long a held frost takes to come in. */
    static final long TRAVEL_FROST_IN_MS = 60L;
    /** Per-instance instrumentation seam; production leaves this null. */
    public interface SizeUpdateObserver { void onUpdateSize(TerminalView view); }
    private SizeUpdateObserver mSizeUpdateObserver;
    private int mTransparentFrameOverlayColor;

    /**
     * Ghostty's {@code window-padding-color = extend}, ported to a pane: whether the empty band
     * between the text grid and the view's own edge is painted with the background colour of the
     * nearest edge cell, rather than left to show whatever is behind the pane. Off leaves the band
     * fully transparent, which is what a plain shell wants (the glass or wallpaper behind the pane
     * keeps showing through); on, a full-screen app that paints its own background — opencode's
     * black, for instance — reaches all the way to the pane's rounded border.
     */
    private boolean mPaddingFillEnabled;
    /** Reused across frames; a fresh Paint per draw would be an allocation onDraw cannot afford. */
    private final Paint mPaddingFillPaint = new Paint();
    /** How many columns/rows the edge-colour arrays below currently describe; 0 while disabled or
     *  before the first frame with an emulator attached. */
    private int mEdgeColorsColumns;
    private int mEdgeColorsRows;
    /** One colour per column, taken from the top and bottom visible rows; 0 (transparent) wherever
     *  that cell's background is the terminal's own default. Reused across frames and only grown,
     *  never reallocated on every draw. */
    private int[] mEdgeTopColors = new int[0];
    private int[] mEdgeBottomColors = new int[0];
    /** One colour per row, taken from the first and last column of each visible row. */
    private int[] mEdgeLeftColors = new int[0];
    private int[] mEdgeRightColors = new int[0];
    /** The previous frame's arrays, kept only to tell whether this frame's colours actually moved —
     *  a blinking cursor or a spinner glyph redraws every frame without changing any of them, and
     *  the pane frame outside this view must not be asked to repaint its own band for that. */
    private int[] mPrevEdgeTopColors = new int[0];
    private int[] mPrevEdgeBottomColors = new int[0];
    private int[] mPrevEdgeLeftColors = new int[0];
    private int[] mPrevEdgeRightColors = new int[0];
    /** Told when this frame's edge colours differ from the last frame's. Null in normal use; the
     *  pane frame around this view sets itself once it knows its content is a terminal. */
    @Nullable
    private PaddingFillListener mPaddingFillListener;

    /** See {@link #mPaddingFillListener}. */
    public interface PaddingFillListener {
        void onPaddingFillColorsChanged();
    }

    /**
     * A second reader of the edge colours, for a chrome strip that joins the top or bottom row (a
     * Trmx window's titlebar): while one is set the colours are sampled even with padding fill off,
     * and no margin is painted for it. Told only when they changed, like the padding fill's.
     */
    @Nullable
    private EdgeRowListener mEdgeRowListener;

    /** See {@link #mEdgeRowListener}. */
    public interface EdgeRowListener {
        void onEdgeRowsChanged();
    }

    private TextSelectionCursorController mTextSelectionCursorController;

    /**
     * Whether the pane wall keeps this view's page fully off screen (see
     * {@code PaneWallLayout#applyPagePositions}). That page's Terminal is never {@code INVISIBLE}
     * any more, only faded with {@code alpha}, so nothing in the view hierarchy notices it leaving
     * on its own — this view is told directly instead, and pauses everything INVISIBLE used to
     * pause for free: kitty animations, the cursor blinker's invalidates, focus and accessibility.
     */
    private boolean mWallOffScreen;

    private Handler mTerminalCursorBlinkerHandler;

    private TerminalCursorBlinkerRunnable mTerminalCursorBlinkerRunnable;

    private int mTerminalCursorBlinkerRate;

    private boolean mCursorInvisibleIgnoreOnce;

    public static final int TERMINAL_CURSOR_BLINK_RATE_MIN = 100;

    public static final int TERMINAL_CURSOR_BLINK_RATE_MAX = 2000;

    /**
     * The top row of text to display. Ranges from -activeTranscriptRows to 0.
     */
    int mTopRow;

    /** A finger or the wheel put {@link #mTopRow} where it is, not a jump to a line; see {@link #followsOutput}. */
    private boolean mTopRowByHand;

    int[] mDefaultSelectors = new int[] { -1, -1, -1, -1 };

    /** Find-session highlights, copy-mode cursor and selection, or null when no find is running. */
    @Nullable private TerminalFindOverlay mFindOverlay;

    float mScaleFactor = 1.f;

    /**
     * Per-event scale factor deviation from 1 below which {@link #mScaleFactor} is left alone.
     * A two-finger scroll drag has near-constant span between fingers, but hand tremor still
     * makes the scale detector report a scale factor that isn't exactly 1 each frame; without
     * this the jitter is read as a deliberate pinch and changes the font size while scrolling.
     * A real pinch changes span by much more than this per frame.
     */
    private static final float SCALE_JITTER_THRESHOLD = 0.015f;

    final GestureAndScaleRecognizer mGestureRecognizer;

    /**
     * Keep track of where mouse touch event started which we report as mouse scroll.
     */
    private final MousePoint mMouseScrollStart = new MousePoint();

    /**
     * Where a real pointer was last reported, so motion that would repeat it is not sent again:
     * per pixel when the program asked for pixels, per cell for hovering.
     */
    private final MousePoint mMouseMotionLast = new MousePoint();

    /** Working space for the position of the event being handled; see {@link #pointAt}. */
    private final MousePoint mMousePointScratch = new MousePoint();

    /**
     * Whether the gesture now down is reported to the program as touches (DECSET 5523), decided
     * on its first finger so that a mode flipped mid-gesture never hands the gesture recogniser
     * half a stream. See {@link #handleTouchReports}.
     */
    private boolean mTouchReportsGesture;

    /** Bit {@code id} is set while pointer {@code id} of that gesture is down and reported. */
    private int mTouchReportPointers;

    /** The text-area pixel each reported pointer was last reported at, by pointer id. */
    private final int[] mTouchReportLastX = new int[Integer.SIZE], mTouchReportLastY = new int[Integer.SIZE];

    /**
     * Keep track of the time when a touch event leading to sending mouse scroll events started.
     */
    private long mMouseStartDownTime = -1;
    /** Set while the Workspace pointer's wheel is sent: its notches are not pinned to a start cell. */
    private boolean mWheelAtPointer;

    final Scroller mScroller;

    /**
     * What was left in from scrolling movement.
     */
    float mScrollRemainder;
    float mScrollXRemainder;

    /**
     * How far into {@link #mTopRow}'s row the transcript is scrolled, in pixels, in [0, line spacing).
     * The logical scroll position stays row based; this is only applied when drawing, which is what
     * makes transcript scrolling move per pixel instead of per row.
     */
    private float mScrollOffsetPixels;

    private boolean mSmoothFlingActive;

    private boolean mSmoothSettleActive;

    /** A finger drag is moving the transcript by pixels; ends when the finger lifts. */
    private boolean mSmoothDragActive;

    /**
     * Counts every redraw that may have changed what the grid shows, which is every invalidate but
     * the smooth scroll's own (see {@link #invalidate()}). The scroll cache keys on it.
     */
    private long mContentGeneration;

    /** Set only around the smooth scroll's own invalidates, which move the grid but not its rows. */
    private boolean mScrollPositionInvalidate;

    /** Whether the cached grid of a smooth scroll still matches; see {@link ScrollRenderCache}. */
    private final ScrollRenderCache mScrollRenderCache = new ScrollRenderCache();

    /** The cached grid itself, API 29 and up only; null outside a smooth scroll. */
    @Nullable
    private ScrollRenderCache.Node mScrollGridNode;

    /** The renderer that recorded {@link #mScrollGridNode}: a replaced renderer's rows are gone. */
    @Nullable
    private TerminalRenderer mScrollGridRenderer;

    private static final int SCROLL_SETTLE_DURATION_MS = 120;

    /**
     * Set while a finger drag is being reported to an application which asked for motion reporting,
     * during which the drag must not also scroll the view.
     */
    private boolean mTouchMouseDragActive;

    /**
     * Set for the remainder of a gesture whose motion was reported as a mouse drag, so that the tap
     * and fling handling of that same gesture does not add events of its own.
     */
    private boolean mTouchMouseDragReported;

    /**
     * Shift was held (or latched) at this tap, so it is the app's own: a mouse-tracking program
     * gets no click for it and the link under the finger opens instead, the xterm convention.
     * Decided once at touch-up, because reading the latch consumes it.
     */
    private boolean mTapShiftBypass;
    /**
     * The link under the finger when it lifted for what may be a tap. Read at the lift, offered at
     * the confirmation 300 ms later, by which time a program may have redrawn the screen.
     */
    private TerminalLinks.Link mTapLink;
    /** Whether a tap reads addresses out of the text, or only OSC 8 hyperlinks. */
    private boolean mUrlTapEnabled;

    /** Modifier bits of the left press in flight, so its motion and release carry the same ones. */
    private int mMousePressModifiers;

    /** The axis a finger drag scrolls along, decided once it has travelled; reset at each down. */
    private int mScrollAxis;
    private static final int SCROLL_AXIS_UNDECIDED = 0;
    private static final int SCROLL_AXIS_VERTICAL = 1;
    private static final int SCROLL_AXIS_HORIZONTAL = 2;

    /**
     * The axis this drag scrolls along. A mouse's own scrolling is left alone; a finger's is locked
     * to whichever way it had travelled further when it first moved past the touch slop.
     */
    private int scrollAxisFor(MotionEvent event) {
        if (event.isFromSource(InputDevice.SOURCE_MOUSE)) return SCROLL_AXIS_UNDECIDED;
        if (mScrollAxis == SCROLL_AXIS_UNDECIDED) {
            float dx = Math.abs(event.getX() - mTouchDownX);
            float dy = Math.abs(event.getY() - mTouchDownY);
            if (dx * dx + dy * dy > (float) mTouchSlop * mTouchSlop)
                mScrollAxis = dx > dy ? SCROLL_AXIS_HORIZONTAL : SCROLL_AXIS_VERTICAL;
        }
        return mScrollAxis;
    }

    private final MousePoint mTouchMouseDragLast = new MousePoint();

    /**
     * Mouse mode: every touch is the mouse, for a program that asked for one. A finger down is
     * the left button down at its cell, a move is the button held and moved, a lift is the
     * release; two fingers turn the wheel, one notch per line of travel in the natural direction
     * - the content follows the fingers - and a fast lift lets it run on, as the transcript
     * does. A program that is not tracking the mouse gets none of this typed at it: a finger
     * does nothing and two fingers scroll the transcript instead. None of the view's own touch
     * behaviour - dragging the transcript, selecting text, the long-press menu - applies while
     * it is on, and it all comes back when it is off.
     */
    private boolean mTouchMouseMode;

    /** The pointer shape a running program asked for with OSC 22, or null for the usual one. */
    @Nullable private String mRequestedPointerShape;

    /**
     * Set by the chrome above this view while a finger that landed in one of its pane corner
     * squares is down: that hold belongs to the corner and opens its tab, so the view never starts
     * a hold of its own for it. Taps and drags there still reach the view as usual.
     * See {@link HoldTiming} for why the two holds must never race.
     */
    private boolean mHoldExempt;
    /** Mouse mode's left button, and whether its press is still waiting on a pane corner. */
    private final MouseModePress mTouchMouseModePress = new MouseModePress();
    private final MousePoint mTouchMouseModeLast = new MousePoint();
    /** Two fingers are down and their travel is the wheel. */
    private boolean mTouchMouseWheelActive;
    private float mTouchMouseWheelStartY;
    private int mTouchMouseWheelSent;
    private final MousePoint mTouchMouseWheelAt = new MousePoint();
    private android.view.VelocityTracker mTouchMouseWheelVelocity;
    /** Carries the wheel on after a fast two-finger lift; its axis is finger travel in pixels. */
    private Scroller mTouchMouseWheelFling;
    private int mTouchMouseWheelFlingSent;
    private final Runnable mTouchMouseWheelFlingStep = new Runnable() {
        @Override
        public void run() {
            if (mTouchMouseWheelFling == null || mEmulator == null) return;
            if (!mTouchMouseWheelFling.computeScrollOffset()) return;
            int notches = Math.round(mTouchMouseWheelFling.getCurrY() / touchMouseWheelNotchPx());
            turnWheel(notches - mTouchMouseWheelFlingSent, mTouchMouseWheelAt);
            mTouchMouseWheelFlingSent = notches;
            if (!mTouchMouseWheelFling.isFinished()) postOnAnimation(this);
        }
    };

    private final int mTouchSlop;

    /** Where the current gesture's finger landed, which is where a still finger clicks. */
    private float mTouchDownX, mTouchDownY;

    /** Whether this gesture has actually scrolled anything; see {@link TapPrecision.ScrollDelivery}. */
    private final TapPrecision.ScrollDelivery mScrollDelivery = new TapPrecision.ScrollDelivery();

    /**
     * The hold, which is this view's own and no longer the stock long press: see {@link HoldGesture}.
     * The gesture detector is left with taps, scrolls, flings, double taps and the pinch.
     */
    private final HoldGesture mHoldGesture = new HoldGesture();

    /** Set for the rest of a gesture the hold took over, so the tap and fling paths let it be. */
    private boolean mHoldConsumedGesture;

    /** The finger's landing, kept so the hold has an event to start text selection from. */
    private MotionEvent mHoldDownEvent;

    private final Runnable mHoldRunnable = new Runnable() {

        @Override
        public void run() {
            boolean mouseTracking = mEmulator != null && mRenderer != null
                && mEmulator.isMouseTrackingActive();
            applyHoldOutcome(mHoldGesture.holdElapsed(mouseTracking, isTouchMouseDragReportingEnabled()));
        }
    };

    /** The hold's second stage: a finger that never moved goes on to select text. */
    private final Runnable mHoldSelectRunnable = new Runnable() {

        @Override
        public void run() {
            applyHoldOutcome(mHoldGesture.selectElapsed());
        }
    };

    /**
     * If non-zero, this is the last unicode code point received if that was a combining character.
     */
    int mCombiningAccent;

    private char mSplitChar = ' ';

    /**
     * The current AutoFill type returned for {@link View#getAutofillType()} by {@link #getAutofillType()}.
     *
     * The default is {@link #AUTOFILL_TYPE_NONE} so that AutoFill UI, like toolbar above keyboard
     * is not shown automatically, like on Activity starts/View create. This value should be updated
     * to required value, like {@link #AUTOFILL_TYPE_TEXT} before calling
     * {@link AutofillManager#requestAutofill(View)} so that AutoFill UI shows. The updated value
     * set will automatically be restored to {@link #AUTOFILL_TYPE_NONE} in
     * {@link #autofill(AutofillValue)} so that AutoFill UI isn't shown anymore by calling
     * {@link #resetAutoFill()}.
     */
    @RequiresApi(api = Build.VERSION_CODES.O)
    private int mAutoFillType = AUTOFILL_TYPE_NONE;

    /**
     * The current AutoFill type returned for {@link View#getImportantForAutofill()} by
     * {@link #getImportantForAutofill()}.
     *
     * The default is {@link #IMPORTANT_FOR_AUTOFILL_NO} so that view is not considered important
     * for AutoFill. This value should be updated to required value, like
     * {@link #IMPORTANT_FOR_AUTOFILL_YES} before calling {@link AutofillManager#requestAutofill(View)}
     * so that Android and apps consider the view as important for AutoFill to process the request.
     * The updated value set will automatically be restored to {@link #IMPORTANT_FOR_AUTOFILL_NO} in
     * {@link #autofill(AutofillValue)} by calling {@link #resetAutoFill()}.
     */
    @RequiresApi(api = Build.VERSION_CODES.O)
    private int mAutoFillImportance = IMPORTANT_FOR_AUTOFILL_NO;

    /**
     * The current AutoFill hints returned for {@link View#getAutofillHints()} ()} by {@link #getAutofillHints()} ()}.
     *
     * The default is an empty `string[]`. This value should be updated to required value. The
     * updated value set will automatically be restored an empty `string[]` in
     * {@link #autofill(AutofillValue)} by calling {@link #resetAutoFill()}.
     */
    private String[] mAutoFillHints = new String[0];

    private final AccessibilityManager mAccessibilityManager;

    /** Text-changed events for a screen reader: only while one reads, and folded per burst. */
    private final AccessibilityTextUpdates mAccessibilityTextUpdates =
        new AccessibilityTextUpdates(new AccessibilityTextUpdates.Host() {
            @Override
            public void postDelayed(Runnable action, long delayMs) {
                TerminalView.this.postDelayed(action, delayMs);
            }

            @Override
            public void removeCallbacks(Runnable action) {
                TerminalView.this.removeCallbacks(action);
            }

            @Override
            public void sendTextChanged() {
                // The service reads the text it is handed in onPopulateAccessibilityEvent.
                sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED);
            }
        });

    private final AccessibilityManager.AccessibilityStateChangeListener mAccessibilityStateListener =
        enabled -> refreshAccessibilityServiceState();

    private final AccessibilityManager.TouchExplorationStateChangeListener mTouchExplorationListener =
        enabled -> refreshAccessibilityServiceState();

    /**
     * The {@link KeyEvent} is generated from a virtual keyboard, like manually with the {@link KeyEvent#KeyEvent(int, int)} constructor.
     */
    // -1
    public final static int KEY_EVENT_SOURCE_VIRTUAL_KEYBOARD = KeyCharacterMap.VIRTUAL_KEYBOARD;

    /**
     * The {@link KeyEvent} is generated from a non-physical device, like if 0 value is returned by {@link KeyEvent#getDeviceId()}.
     */
    public final static int KEY_EVENT_SOURCE_SOFT_KEYBOARD = 0;

    private static final String LOG_TAG = "TerminalView";

    public TerminalView(Context context, AttributeSet attributes) {
        // NO_UCD (unused code)
        super(context, attributes);
        // The grid is columns, not reading order: column 0 is on the left in every locale, and
        // right-to-left text inside it is the program's business (bidi is not done here).
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        mGestureRecognizer = new GestureAndScaleRecognizer(context, new GestureAndScaleRecognizer.Listener() {

            @Override
            public boolean onUp(MotionEvent event) {
                mScrollRemainder = 0.0f;
                mScrollXRemainder = 0.0f;
                if (mScroller.isFinished())
                    settleScrollOffset();
                // A fling or a settle carries the cached grid on; a drag that stopped on a row
                // boundary leaves nothing moving, and so nothing for the cache to serve.
                if (!mSmoothFlingActive && !mSmoothSettleActive)
                    retireScrollCache();
                mTapLink = null;
                if (mTouchMouseDragReported)
                    return true;
                if (mHoldConsumedGesture)
                    return true;
                if (isSelectingText() || mScrollDelivery.delivered())
                    return false;
                mTapLink = linkUnderTap(event);
                if (mEmulator != null && mRenderer != null && mEmulator.isMouseTrackingActive() && !event.isFromSource(InputDevice.SOURCE_MOUSE)) {
                    if (takeShiftForTap(event)) {
                        // Shift bypasses the program: no click goes to it, and the confirmed tap
                        // that follows offers whatever link is there.
                        mTapShiftBypass = true;
                        return false;
                    }
                    // Quick event processing when mouse tracking is active - do not wait for check of double tapping
                    // for zooming.
                    float[] at = TapPrecision.clickPointFor(mTouchDownX, mTouchDownY, event.getX(),
                        event.getY(), mRenderer.mFontLineSpacing);
                    sendClickAt(pointAt(at[0], at[1], mMousePointScratch), event);
                    mClient.onMouseTrackingTap(event);
                    return true;
                }
                return false;
            }

            @Override
            public boolean onSingleTapUp(MotionEvent event) {
                if (mEmulator == null)
                    return true;
                // A hold that started this very selection must not be read as the tap that ends it.
                if (mHoldConsumedGesture)
                    return true;
                if (isSelectingText()) {
                    stopTextSelectionMode();
                    return true;
                }
                requestFocus();
                TerminalLinks.Link link = mTapLink;
                mTapLink = null;
                if (mEmulator.isMouseTrackingActive()) {
                    // The program already got this tap as its click (see onUp), unless Shift held
                    // it back; either way a link under the finger is still offered, as in a shell.
                    mTapShiftBypass = false;
                    if (link != null) mClient.onLinkTap(link, event);
                    return true;
                }
                if (link != null) {
                    mClient.onLinkTap(link, event);
                    return true;
                }
                mClient.onSingleTapUp(event);
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent e, float distanceX, float distanceY) {
                if (mEmulator == null)
                    return true;
                if (mTouchMouseDragActive)
                    return true;
                // After a hold a drag is a mouse drag or a selection handle, never a scroll.
                if (mHoldConsumedGesture)
                    return true;
                if (mEmulator.isMouseTrackingActive() && e.isFromSource(InputDevice.SOURCE_MOUSE) && !mTapShiftBypass) {
                    // If moving with mouse pointer while pressing button, report that instead of scroll.
                    // This means that we never report moving with button press-events for touch input,
                    // since we cannot just start sending these events without a starting press event,
                    // which we do not do for touch input, only mouse in onTouchEvent().
                    sendMouseEventCode(e, TerminalEmulator.MOUSE_LEFT_BUTTON_MOVED, true);
                } else {
                    // A finger drag scrolls along one axis, the one it started out along. A thumb
                    // never travels straight, and without this every few pixels of sideways drift
                    // on a vertical drag went to a mouse-tracking program as a sideways wheel
                    // notch between the vertical ones - which many programs read as the wheel
                    // turning the other way, so the scroll stalled or jittered.
                    int axis = scrollAxisFor(e);
                    if (axis == SCROLL_AXIS_HORIZONTAL) distanceY = 0f;
                    if (axis == SCROLL_AXIS_VERTICAL) distanceX = 0f;
                    if (isSmoothScrollAllowed()) {
                        abortSmoothScroll();
                        mSmoothDragActive = true;
                        float before = getScrollPixelPosition();
                        setScrollPixelPosition(before + distanceY);
                        mScrollDelivery.pixelsScrolled(before, getScrollPixelPosition());
                        invalidateScrollPosition();
                    } else {
                        distanceY += mScrollRemainder;
                        int deltaRows = (int) (distanceY / mRenderer.mFontLineSpacing);
                        mScrollRemainder = distanceY - deltaRows * mRenderer.mFontLineSpacing;
                        mScrollDelivery.rowsScrolled(deltaRows);
                        doScroll(e, deltaRows);
                    }

                    distanceX += mScrollXRemainder;
                    int deltaCols = (int) (distanceX / mRenderer.mFontWidth);
                    mScrollXRemainder = distanceX - deltaCols * mRenderer.mFontWidth;
//mClient.logError("scrolll", distanceY, distanceX);
                    mScrollDelivery.columnsScrolled(deltaCols);
                    doScrollX(e, deltaCols);
                }
                return true;
            }

            @Override
            public boolean onScale(float focusX, float focusY, float scale) {
                if (mEmulator == null || isSelectingText())
                    return true;
                if (Math.abs(scale - 1f) < SCALE_JITTER_THRESHOLD)
                    return true;
                mScaleFactor *= scale;
                mScaleFactor = mClient.onScale(mScaleFactor);
                return true;
            }

            @Override
            public boolean onFling(final MotionEvent e2, float velocityX, float velocityY) {
                if (mEmulator == null)
                    return true;
                if (mTouchMouseDragReported)
                    return true;
                if (mHoldConsumedGesture)
                    return true;
                // Do not start scrolling until last fling has been taken care of. A flick that
                // keeps the running one going is still a scroll, so it is no tap either.
                if (!mScroller.isFinished()) {
                    mScrollDelivery.flung(mScroller.getCurrY(), mScroller.getFinalY());
                    return true;
                }
                // A sideways swipe is not a vertical fling, however much it drifted.
                if (mScrollAxis == SCROLL_AXIS_HORIZONTAL && !e2.isFromSource(InputDevice.SOURCE_MOUSE))
                    return true;
                final boolean mouseTrackingAtStartOfFling = mEmulator.isMouseTrackingActive();
                if (isSmoothScrollAllowed()) {
                    mSmoothFlingActive = true;
                    mScroller.fling(0, Math.round(getScrollPixelPosition()), 0, -(int) velocityY, 0, 0,
                        getScrollPixelMinimum(), 0);
                    mScrollDelivery.flung(mScroller.getStartY(), mScroller.getFinalY());
                    postOnAnimation(mSmoothScrollRunnable);
                    return true;
                }
                float SCALE = 0.25f;
                if (mouseTrackingAtStartOfFling) {
                    mScroller.fling(0, 0, 0, -(int) (velocityY * SCALE), 0, 0, -mEmulator.mRows / 2, mEmulator.mRows / 2);
                } else {
                	//this doesn't fling in less
                    mScroller.fling(0, mTopRow, 0, -(int) (velocityY * SCALE), 0, 0, -mEmulator.getContent().historyRows(), 0);
                }
                // The lift is read by onUp next: while the wheel runs on, a program tracking the
                // mouse must not also get it as a click, nor the client a tap to raise the keyboard.
                mScrollDelivery.flung(mScroller.getStartY(), mScroller.getFinalY());
                postOnAnimation(new Runnable() {

                    private int mLastY = 0;

                    @Override
                    public void run() {
                        if (mouseTrackingAtStartOfFling != mEmulator.isMouseTrackingActive()) {
                            mScroller.abortAnimation();
                            return;
                        }
                        if (mScroller.isFinished())
                            return;
                        boolean more = mScroller.computeScrollOffset();
                        int newY = mScroller.getCurrY();
                        int diff = mouseTrackingAtStartOfFling ? (newY - mLastY) : (newY - mTopRow);
                        doScroll(e2, diff);
                        mLastY = newY;
                        if (more)
                            postOnAnimation(this);
                    }
                });
                return true;
            }

            @Override
            public boolean onDown(float x, float y) {
                // Why is true not returned here?
                // https://developer.android.com/training/gestures/detector.html#detect-a-subset-of-supported-gestures
                // Although setting this to true still does not solve the following errors when long pressing in terminal view text area
                // ViewDragHelper: Ignoring pointerId=0 because ACTION_DOWN was not received for this pointer before ACTION_MOVE
                // Commenting out the call to mGestureDetector.onTouchEvent(event) in GestureAndScaleRecognizer#onTouchEvent() removes
                // the error logging, so issue is related to GestureDetector
                return false;
            }

            @Override
            public boolean onDoubleTap(MotionEvent event) {
                // Do not treat is as a single confirmed tap - it may be followed by zoom.
                return false;
            }

            @Override
            public void onLongPress(MotionEvent event) {
                // The hold is the view's own now, and fires earlier than this - see HoldTiming. The
                // detector's long press is kept only for what it does to the detector itself: it
                // stops the lift that ends a hold from arriving as a tap or a fling.
            }
        });
        mScroller = new Scroller(context);
        mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        mAccessibilityManager = (AccessibilityManager) context.getSystemService(Context.ACCESSIBILITY_SERVICE);
        refreshAccessibilityServiceState();

        // A view is important for accessibility if it fires accessibility events
        // and if it is reported to accessibility services that query the screen.
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);

        // Off by default already, but stated explicitly: the padding fill's rects share edges that
        // are snapped to the same integer pixels the renderer's own cells are, and anti-aliasing
        // would blend a translucent hairline into exactly those shared edges, undoing the snap.
        mPaddingFillPaint.setAntiAlias(false);
    }

    /**
     * @param client The {@link TerminalViewClient} interface implementation to allow
     *                           for communication between {@link TerminalView} and its client.
     */
    public void setTerminalViewClient(TerminalViewClient client) {
        this.mClient = client;
    }

    /**
     * Sets whether terminal view key logging is enabled or not.
     *
     * @param value The boolean value that defines the state.
     */
    public void setIsTerminalViewKeyLoggingEnabled(boolean value) {
        TERMINAL_VIEW_KEY_LOGGING_ENABLED = value;
    }

    /** Show an emulator without a session behind it, for tests that drive the view's input. */
    @androidx.annotation.VisibleForTesting
    void setEmulatorForTest(TerminalEmulator emulator) {
        mEmulator = emulator;
    }

    /** Type into a session whose emulator is already there, for tests of the key routes. */
    @androidx.annotation.VisibleForTesting
    void setSessionForTest(TerminalSession session) {
        mTermSession = session;
        mEmulator = session.getEmulator();
    }

    /** Focus as a program sees it: this view's own focus while its window has focus too. */
    private void reportFocus() {
        boolean focused = hasFocus() && hasWindowFocus();
        if (focused == mReportedFocus)
            return;
        mReportedFocus = focused;
        if (mEmulator != null)
            mEmulator.onFocusChanged(focused);
    }

    @Override
    protected void onFocusChanged(boolean gainFocus, int direction, Rect previouslyFocusedRect) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect);
        reportFocus();
    }

    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        reportFocus();
    }

    /**
     * Attach a {@link TerminalSession} to this view.
     *
     * @param session The {@link TerminalSession} this view will be displaying.
     */
    public boolean attachSession(TerminalSession session) {
        if (session == mTermSession)
            return false;
        mTopRow = 0;
        updateKittyAnimationVisibility();
        // The session going out of view loses the focus it was told it had; the new one is told
        // once its emulator is here (updateSize → reportFocus).
        if (mReportedFocus && mEmulator != null)
            mEmulator.onFocusChanged(false);
        mReportedFocus = false;
        // Likewise the session leaving the view can no longer be seen through it, and the one
        // arriving is told its state from scratch.
        if (mHiddenReportPending) {
            removeCallbacks(mReportHidden);
            mHiddenReportPending = false;
        }
        if (mEmulator != null && mReportedVisible != 0)
            mEmulator.onVisibilityChanged(false);
        mReportedVisible = -1;
        mTermSession = session;
        mEmulator = null;
        updateKittyAnimationVisibility();
        mCombiningAccent = 0;
        // A different session's cursor is somewhere else entirely; do not streak across the switch.
        notifyCursorTrailSnap();
        updateSize(false, "attach");
        // Wait with enabling the scrollbar until we have a terminal to get scroll position from.
        setVerticalScrollBarEnabled(true);
        return true;
    }

    @Override
    public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
        // Ensure that inputType is only set if TerminalView is selected view with the keyboard and
        // an alternate view is not selected, like an EditText. This is necessary if an activity is
        // initially started with the alternate view or if activity is returned to from another app
        // and the alternate view was the one selected the last time.
        if (mClient.isTerminalViewSelected()) {
            if (mClient.shouldEnforceCharBasedInput()) {
                // Some keyboards seems do not reset the internal state on TYPE_NULL.
                // Affects mostly Samsung stock keyboards.
                // https://github.com/termux/termux-app/issues/686
                // However, this is not a valid value as per AOSP since `InputType.TYPE_CLASS_*` is
                // not set and it logs a warning:
                // W/InputAttributes: Unexpected input class: inputType=0x00080090 imeOptions=0x02000000
                // https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:packages/inputmethods/LatinIME/java/src/com/android/inputmethod/latin/InputAttributes.java;l=79
                outAttrs.inputType = InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
            } else {
                // Using InputType.NULL is the most correct input type and avoids issues with other hacks.
                //
                // Previous keyboard issues:
                // https://github.com/termux/termux-packages/issues/25
                // https://github.com/termux/termux-app/issues/87.
                // https://github.com/termux/termux-app/issues/126.
                // https://github.com/termux/termux-app/issues/137 (japanese chars and TYPE_NULL).
                outAttrs.inputType = InputType.TYPE_NULL;
            }
        } else {
            // Corresponds to android:inputType="text"
            outAttrs.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_NORMAL;
        }
        // Note that IME_ACTION_NONE cannot be used as that makes it impossible to input newlines using the on-screen
        // keyboard on Android TV (see https://github.com/termux/termux-app/issues/221).
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN;
        // Keyboards only offer pictures (their clipboard strip, GIFs) to editors that declare
        // them; what is inserted goes to the client, as a paste does.
        outAttrs.contentMimeTypes = new String[] {"image/*"};
        return new BaseInputConnection(this, true) {

            @Override
            public boolean commitContent(InputContentInfo inputContentInfo, int flags, Bundle opts) {
                if (TERMINAL_VIEW_KEY_LOGGING_ENABLED)
                    mClient.logInfo(LOG_TAG, "IME: commitContent(" + inputContentInfo.getDescription() + ", " + flags + ")");
                String mime = null;
                for (int i = 0; i < inputContentInfo.getDescription().getMimeTypeCount() && mime == null; i++) {
                    String type = inputContentInfo.getDescription().getMimeType(i);
                    if (type != null && type.startsWith("image/") && !type.equals("image/*")) mime = type;
                }
                if (mEmulator == null || mime == null) return false;
                if ((flags & InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION) != 0) {
                    try {
                        inputContentInfo.requestPermission();
                    } catch (Exception e) {
                        mClient.logStackTraceWithMessage(LOG_TAG, "IME: commitContent permission refused", e);
                        return false;
                    }
                }
                stopTextSelectionMode();
                boolean taken = mClient.onCommitContent(TerminalView.this, inputContentInfo.getContentUri(), mime,
                    inputContentInfo::releasePermission);
                if (!taken) inputContentInfo.releasePermission();
                return taken;
            }

            @Override
            public boolean finishComposingText() {
                if (TERMINAL_VIEW_KEY_LOGGING_ENABLED)
                    mClient.logInfo(LOG_TAG, "IME: finishComposingText()");
                super.finishComposingText();
                sendTextToTerminal(getEditable());
                getEditable().clear();
                return true;
            }

            @Override
            public boolean commitText(CharSequence text, int newCursorPosition) {
                if (TERMINAL_VIEW_KEY_LOGGING_ENABLED) {
                    mClient.logInfo(LOG_TAG, "IME: commitText(\"" + text + "\", " + newCursorPosition + ")");
                }
                super.commitText(text, newCursorPosition);
                if (mEmulator == null)
                    return true;
                Editable content = getEditable();
                sendTextToTerminal(content);
                content.clear();
                return true;
            }

            @Override
            public boolean deleteSurroundingText(int leftLength, int rightLength) {
                if (TERMINAL_VIEW_KEY_LOGGING_ENABLED) {
                    mClient.logInfo(LOG_TAG, "IME: deleteSurroundingText(" + leftLength + ", " + rightLength + ")");
                }
                // The stock Samsung keyboard with 'Auto check spelling' enabled sends leftLength > 1.
                KeyEvent deleteKey = new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL);
                for (int i = 0; i < leftLength; i++) sendKeyEvent(deleteKey);
                return super.deleteSurroundingText(leftLength, rightLength);
            }

            void sendTextToTerminal(CharSequence text) {
                stopTextSelectionMode();
                final int textLengthInChars = text.length();
                for (int i = 0; i < textLengthInChars; i++) {
                    char firstChar = text.charAt(i);
                    int codePoint;
                    if (Character.isHighSurrogate(firstChar)) {
                        if (++i < textLengthInChars) {
                            codePoint = Character.toCodePoint(firstChar, text.charAt(i));
                        } else {
                            // At end of string, with no low surrogate following the high:
                            codePoint = TerminalEmulator.UNICODE_REPLACEMENT_CHAR;
                        }
                    } else {
                        codePoint = firstChar;
                    }
                    // Check onKeyDown() for details.
                    if (mClient.readShiftKey())
                        codePoint = Character.toUpperCase(codePoint);
                    boolean ctrlHeld = false;
                    // On the Fast engine Enter, Tab and Backspace stay the keys they are (Ctrl+M under
                    // the kitty protocol is not Enter); inputCodePoint hands them to the library.
                    final boolean library = mEmulator != null && mEmulator.usesLibraryInputEncoders();
                    if (library && (codePoint == '\n' || codePoint == '\r')) {
                        codePoint = '\r';
                    } else if (codePoint <= 31 && codePoint != 27 && !(library && (codePoint == '\t' || codePoint == 8))) {
                        if (codePoint == '\n') {
                            // The AOSP keyboard and descendants seems to send \n as text when the enter key is pressed,
                            // instead of a key event like most other keyboard apps. A terminal expects \r for the enter
                            // key (although when icrnl is enabled this doesn't make a difference - run 'stty -icrnl' to
                            // check the behaviour).
                            codePoint = '\r';
                        }
                        // E.g. penti keyboard for ctrl input.
                        ctrlHeld = true;
                        switch(codePoint) {
                            case 31:
                                codePoint = '_';
                                break;
                            case 30:
                                codePoint = '^';
                                break;
                            case 29:
                                codePoint = ']';
                                break;
                            case 28:
                                codePoint = '\\';
                                break;
                            default:
                                codePoint += 96;
                                break;
                        }
                    }
                    inputCodePoint(KEY_EVENT_SOURCE_SOFT_KEYBOARD, codePoint, ctrlHeld, false);
                }
            }
        };
    }

    @Override
    protected int computeVerticalScrollRange() {
        return mEmulator == null ? 1 : mEmulator.getContent().activeRows();
    }

    @Override
    protected int computeVerticalScrollExtent() {
        return mEmulator == null ? 1 : mEmulator.mRows;
    }

    @Override
    protected int computeVerticalScrollOffset() {
        return mEmulator == null ? 1 : mEmulator.getContent().activeRows() + mTopRow - mEmulator.mRows;
    }

    /** The rows are being scrolled: the one thing the scrollbar shows for. */
    private boolean mScrollWakesBar;

    /**
     * Android wakes the bar of every view that comes on screen, too. A terminal shows it only as it
     * is scrolled: on an arrival it would flash with nothing touched, and its fade would paint the
     * whole terminal again on every frame.
     */
    @Override
    protected boolean awakenScrollBars(int startDelay, boolean invalidate) {
        return mScrollWakesBar && computeVerticalScrollRange() > computeVerticalScrollExtent()
            && super.awakenScrollBars(startDelay, invalidate);
    }

    /** The rows were scrolled: shows the bar, and answers whether that drew the view again. */
    @androidx.annotation.VisibleForTesting
    boolean wakeScrollBar(boolean invalidate) {
        mScrollWakesBar = true;
        try {
            return awakenScrollBars(ViewConfiguration.getScrollDefaultDelay(), invalidate);
        } finally {
            mScrollWakesBar = false;
        }
    }

    /** The screen changed and was not drawn, since nobody could see it ({@link #noteScreenMissed}). */
    private boolean mScreenMissed;

    /** The screen changed while this view was out of sight: {@link #onScreenUpdated} is still owed. */
    public void noteScreenMissed() {
        mScreenMissed = true;
    }

    public boolean isScreenMissed() {
        return mScreenMissed;
    }

    public void onScreenUpdated() {
        onScreenUpdated(false);
    }

    public void onScreenUpdated(boolean skipScrolling) {
        mScreenMissed = false;
        if (mEmulator == null)
            return;
        TerminalContent content = mEmulator.getContent();
        int rowsInHistory = content.historyRows();
        // Taken every time, so rows scrolled while following the output never move a later view.
        int rowShift = content.takeScrolledRows();
        if (mTopRow < -rowsInHistory) {
            mTopRow = -rowsInHistory;
            clearScrollOffset();
        }
        boolean findShown = mFindOverlay != null && mFindOverlay.showsOn(mEmulator);
        boolean held = isSelectingText() || findShown || mEmulator.isAutoScrollDisabled();
        // A program that takes the mouse takes the finger too: nothing could bring the last lines out again.
        if (!held && standsBehindInset() && mEmulator.isMouseTrackingActive()) {
            mTopRow = 0;
            clearScrollOffset();
        }
        if (held || !followsOutput()) {
            // Do not scroll when selecting text, while a search has something lit, or when the user
            // has scrolled up in the transcript: keep the viewport pinned to the same content
            // while output arrives.
            // The user gets back to following the output by scrolling to the bottom, or to where the
            // last lines stand behind the bottom inset, or by typing (see snapToBottomForInput()).
            if (-mTopRow + rowShift > rowsInHistory) {
                // .. unless we're hitting the end of the history transcript, in which
                // case we abort text selection and stay pinned at the oldest line.
                if (isSelectingText())
                    stopTextSelectionMode();
                mTopRow = -rowsInHistory;
                clearScrollOffset();
            } else {
                // Held at the bottom, it is the output that takes the last lines down, not a finger.
                if (mTopRow == 0 && rowShift > 0) mTopRowByHand = false;
                mTopRow -= rowShift;
                decrementYTextSelectionCursors(rowShift);
            }
        }
        invalidate();
        // Tell a screen reader the content of this control changed, so that it gets the updated text.
        mAccessibilityTextUpdates.onScreenUpdated();
    }

    private void refreshAccessibilityServiceState() {
        if (mAccessibilityManager == null) return;
        mAccessibilityTextUpdates.setServiceState(mAccessibilityManager.isEnabled(),
            mAccessibilityManager.isTouchExplorationEnabled());
    }

    // ultimately called as a result of the code in updateScreen
    @Override
    public void onPopulateAccessibilityEvent(AccessibilityEvent event) {
        super.onPopulateAccessibilityEvent(event);

        // add our (most up to date) text
        final CharSequence text = getText();
        if (!TextUtils.isEmpty(text)) {
            event.getText().add(text);
        }
    }

    // called by accessibility service exploring what's available
    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo node) {
        super.onInitializeAccessibilityNodeInfo(node);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            node.setImportantForAccessibility(true);
        }

        final CharSequence text = getText();
        node.setText(text);

        // why only if text is non-empty? cargo cult, core TextView does this check,
        // and the accessibility guide example also does this check, who am I to argue
        if (!TextUtils.isEmpty(text)) {
            // all granularities are valid, don't let the accessibility system guess;
            // this allows a TalkBack user to navigate by char/word/paragraph within
            // the TerminalView text only without accidently breaking out; other navigation
            // modes such as default/controls allow you to move to other controls
            node.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_NEXT_AT_MOVEMENT_GRANULARITY);
            node.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_PREVIOUS_AT_MOVEMENT_GRANULARITY);
            node.setMovementGranularities(AccessibilityNodeInfo.MOVEMENT_GRANULARITY_CHARACTER
                | AccessibilityNodeInfo.MOVEMENT_GRANULARITY_WORD
                | AccessibilityNodeInfo.MOVEMENT_GRANULARITY_LINE
                | AccessibilityNodeInfo.MOVEMENT_GRANULARITY_PARAGRAPH
                | AccessibilityNodeInfo.MOVEMENT_GRANULARITY_PAGE);

            // add more selection actions
            node.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_SELECTION);
            node.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLEAR_SELECTION);
        }

        // behave more like a multiline text view
        node.setEditable(true);
        node.setMultiLine(true);
        node.setScrollable(true);
        node.setCanOpenPopup(true);

        // add actions that you can do on this thing
        node.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
        node.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_LONG_CLICK);
        node.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_FOCUS);
        node.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_COPY);
        node.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_PASTE);
        node.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        node.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);

        // Add accessibility actions

        node.addAction(new AccessibilityNodeInfo.AccessibilityAction(
            R.id.a11y_speak_cursor_position,
            getResources().getString(R.string.a11y_speak_cursor_position_text)));
        node.addAction(new AccessibilityNodeInfo.AccessibilityAction(
            R.id.a11y_speak_cursor_line,
            getResources().getString(R.string.a11y_speak_cursor_line_text)));
        // Using a different to the Copy action in the popup, which you can technically
        // get to if someone tells you it's there. You can't have the same button label
        // do different things in different contexts; hence, different label
        node.addAction(new AccessibilityNodeInfo.AccessibilityAction(
            R.id.a11y_copy_id,
            getResources().getString(R.string.a11y_copy_screen_text)));
        node.addAction(new AccessibilityNodeInfo.AccessibilityAction(
            R.id.a11y_paste_id,
            getResources().getString(R.string.paste_text)));
        node.addAction(new AccessibilityNodeInfo.AccessibilityAction(
            R.id.a11y_show_termux_menu_id,
            getResources().getString(R.string.a11y_termux_menu_text)));
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        // only handle custom actions here, the defaults implemented by super are good enough
        if (action == R.id.a11y_show_termux_menu_id) {
            showContextMenu();
            return true;
        } else if (action == R.id.a11y_paste_id) {
            doPaste();
            return true;
        } else if (action == R.id.a11y_copy_id) {
            // I can't quite figure out how to make TextSelectionHandleView and/or
            // TextSelectionCursor accessible; and I can't figure out how to hook up
            // with the Accessibility Selection (2 finger 2x tap & hold) either;
            // so at least give people the option to copy the screen; the whole
            // transcript might be too much, plus there's a share transcript option
            // in the More... menu;
            // 3 finger double tap works as copy, but editable fields elsewhere tend
            // to offer a Copy accessibility option
            ClipboardManager clipboard = (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData clip = ClipData.newPlainText("screen text", getText());
            clipboard.setPrimaryClip(clip);
            CharSequence copied = getResources().getText(R.string.copied_to_clipboard_text);
            if (mClient != null) mClient.onShowNotice(copied);
            else Toast.makeText(getContext(), copied, Toast.LENGTH_SHORT).show();

            return true;
        } else if (action == R.id.a11y_speak_cursor_position && mEmulator != null) {
            // because TalkBack might omit speaking out whitespace or punctuation,
            // get the character under cursor to get a better idea what "column 24" means...
            // in conjunction with "speak line", it should give you a good idea where you are
            Character charAtCursor = mEmulator.getChar(mEmulator.getCursorCol(), mEmulator.getCursorRow());
            // get the unicode name of the character; The screen reader may be configured to not
            // speak out punctuation, and it will probably not say " "
            String namedCharAtCursor = charAtCursor != null
                ? Character.getName(charAtCursor)
                : "";
            // Character.getName() is allowed to return null...
            // ...and it's easy to "accidently" your terminal with an unfortunate cat
            if (namedCharAtCursor == null)
                namedCharAtCursor = "unknown";
            // "line Y / nScreenLines column X / nScreenColumns. unicode_name_of_character"
            final String text = getResources().getString(R.string.a11y_line_text) +
                " " +
                (mEmulator.getCursorRow() + 1) +
                " / " +
                mEmulator.mRows +
                " " +
                getResources().getString(R.string.a11y_column_text) +
                " " +
                (mEmulator.getCursorCol() + 1) +
                " / " +
                mEmulator.mColumns +
                ". " +
                namedCharAtCursor;
            announceForAccessibility(text);
            return true;
        } else if (action == R.id.a11y_speak_cursor_line && mEmulator != null) {
            CharSequence lineText = mEmulator.getContent().text(0, mEmulator.getCursorRow(), mEmulator.mColumns, mEmulator.getCursorRow());
            announceForAccessibility(lineText);
            return true;
        }

        return super.performAccessibilityAction(action, args);
    }

    /** This must be called by the hosting activity in {@link Activity#onContextMenuClosed(Menu)}
     * when context menu for the {@link TerminalView} is started by
     * {@link TextSelectionCursorController#ACTION_MORE} is closed.
     */
    public void onContextMenuClosed(Menu menu) {
        // Unset the stored text since it shouldn't be used anymore and should be cleared from memory
        unsetStoredSelectedText();
    }

    /**
     * Sets the text size, which in turn sets the number of rows and columns.
     *
     * @param textSize the new font size, in density-independent pixels.
     */
    public void setTextSize(int textSize) {
        // The same size again is the same renderer; every caller that stamps a default and then
        // the real value would otherwise build it twice.
        if (mRenderer != null && mRenderer.mTextSize == textSize) return;
        final TerminalRenderer replaced = mRenderer;
        mRenderer = replaced == null
            ? new TerminalRenderer(textSize, Typeface.MONOSPACE, null, null, null)
            : new TerminalRenderer(textSize, replaced.mTypeface, replaced.mBoldTypeface,
                replaced.mItalicTypeface, replaced.mBoldItalicTypeface, replaced.mSymbolMaps,
                replaced.mLigaturePolicy, replaced.mFontFeatures, replaced.mFontVariations,
                replaced.mFontMetricsAdjustments, replaced.mBoxDrawingPolicy,
                replaced.mFallbackTypefaces, replaced.mSymbolExpansion, replaced);
        mRenderer.setUrlUnderlineColor(mUrlUnderlineColor);
        mRenderer.setContrastBackdrop(mContrastBackdrop);
        mRenderer.setContrastFloor(mContrastFloor);
        mRenderer.setContrastHeldPale(mContrastHeldPale);
        mRenderer.setCursorSuppressed(mCursorSuppressed);
        relayoutIfFirstRowMoved(replaced);
        // The new renderer has taken everything worth inheriting; the old one's per-row recordings
        // are the size of the screen and will never be replayed again.
        if (replaced != null) replaced.release();
        updateSize();
    }

    /**
     * Gives a view that has no renderer yet the fonts and size of {@code sibling}, built on the
     * sibling's caches: the variable-font instances, the fallback memo and the measured ASCII
     * advances all carry over, so a new pane does not pay for what a pane beside it already has.
     * The host's own size and font pass follows and finds nothing to redo when they match.
     */
    public void adoptFontFrom(@Nullable TerminalView sibling) {
        if (mRenderer != null || sibling == null || sibling.mRenderer == null) return;
        TerminalRenderer r = sibling.mRenderer;
        mRenderer = new TerminalRenderer(r.mTextSize, r.mTypeface, r.mBoldTypeface,
            r.mItalicTypeface, r.mBoldItalicTypeface, r.mSymbolMaps, r.mLigaturePolicy,
            r.mFontFeatures, r.mFontVariations, r.mFontMetricsAdjustments, r.mBoxDrawingPolicy,
            r.mFallbackTypefaces, r.mSymbolExpansion, r);
        mRenderer.setContrastBackdrop(mContrastBackdrop);
        mRenderer.setContrastFloor(mContrastFloor);
        mRenderer.setContrastHeldPale(mContrastHeldPale);
        mRenderer.setCursorSuppressed(mCursorSuppressed);
        relayoutIfFirstRowMoved(null);
        updateSize();
    }

    private int mUrlUnderlineColor;

    /** See {@link TerminalRenderer#setUrlUnderlineColor}; survives a renderer rebuild. */
    public void setUrlUnderlineColor(int color) {
        if (mUrlUnderlineColor == color) return;
        mUrlUnderlineColor = color;
        if (mRenderer != null) mRenderer.setUrlUnderlineColor(color);
        invalidate();
    }

    private int mContrastBackdrop;

    /**
     * What this pane's text on the default background really stands on, opaque, or transparent
     * for the palette's own background; see {@link TerminalRenderer#setContrastBackdrop}. Survives
     * a renderer rebuild. Call it when the backdrop is measured anew, never per frame.
     */
    public void setContrastBackdrop(int color) {
        if (mContrastBackdrop == color) return;
        mContrastBackdrop = color;
        if (mRenderer != null) mRenderer.setContrastBackdrop(color);
        invalidate();
    }

    private double mContrastFloor = ContrastFloor.TEXT;

    /**
     * The contrast this pane's normal text is held to (faint text proportionally lower); see
     * {@link TerminalRenderer#setContrastFloor}. Survives a renderer rebuild; set on change only.
     */
    public void setContrastFloor(double floor) {
        final double text = floor > 0d ? floor : ContrastFloor.TEXT;
        if (mContrastFloor == text) return;
        mContrastFloor = text;
        if (mRenderer != null) mRenderer.setContrastFloor(text);
        invalidate();
    }

    private boolean mContrastHeldPale;

    /**
     * Whether this pane's text is held pale ({@link TerminalRenderer#setContrastHeldPale}): never
     * darkened to reach its floor. Survives a renderer rebuild; set on change only.
     */
    public void setContrastHeldPale(boolean heldPale) {
        if (mContrastHeldPale == heldPale) return;
        mContrastHeldPale = heldPale;
        if (mRenderer != null) mRenderer.setContrastHeldPale(heldPale);
        invalidate();
    }

    public void setTypeface(Typeface newTypeface, Typeface newItalicTypeface) {
        setTypeface(newTypeface, null, newItalicTypeface, null);
    }

    /** Apply independent regular, bold, italic and bold-italic terminal faces. */
    public void setTypeface(Typeface regular, Typeface bold, Typeface italic,
                            Typeface boldItalic) {
        setTypeface(regular, bold, italic, boldItalic, null);
    }

    /** Apply the primary faces and repeatable explicit symbol-font ranges atomically. */
    public void setTypeface(Typeface regular, Typeface bold, Typeface italic,
                            Typeface boldItalic, TerminalRenderer.SymbolMap[] symbolMaps) {
        setTypeface(regular, bold, italic, boldItalic, symbolMaps,
            TerminalRenderer.LigaturePolicy.NEVER);
    }

    /** Apply all font sources and shaping policy as one renderer replacement. */
    public void setTypeface(Typeface regular, Typeface bold, Typeface italic,
                            Typeface boldItalic, TerminalRenderer.SymbolMap[] symbolMaps,
                            TerminalRenderer.LigaturePolicy ligaturePolicy) {
        setTypeface(regular, bold, italic, boldItalic, symbolMaps, ligaturePolicy,
            TerminalRenderer.FontFeatures.NONE);
    }

    /** Apply all font sources and shaping settings as one renderer replacement. */
    public void setTypeface(Typeface regular, Typeface bold, Typeface italic,
                            Typeface boldItalic, TerminalRenderer.SymbolMap[] symbolMaps,
                            TerminalRenderer.LigaturePolicy ligaturePolicy,
                            TerminalRenderer.FontFeatures fontFeatures) {
        setTypeface(regular, bold, italic, boldItalic, symbolMaps, ligaturePolicy, fontFeatures,
            TerminalRenderer.FontVariations.NONE);
    }

    /** Apply all font sources and per-run shaping settings as one renderer replacement. */
    public void setTypeface(Typeface regular, Typeface bold, Typeface italic,
                            Typeface boldItalic, TerminalRenderer.SymbolMap[] symbolMaps,
                            TerminalRenderer.LigaturePolicy ligaturePolicy,
                            TerminalRenderer.FontFeatures fontFeatures,
                            TerminalRenderer.FontVariations fontVariations) {
        setTypeface(regular, bold, italic, boldItalic, symbolMaps, ligaturePolicy, fontFeatures,
            fontVariations, TerminalRenderer.FontMetricsAdjustments.NONE);
    }

    /** Apply all font sources, shaping settings, and bounded metrics atomically. */
    public void setTypeface(Typeface regular, Typeface bold, Typeface italic,
                            Typeface boldItalic, TerminalRenderer.SymbolMap[] symbolMaps,
                            TerminalRenderer.LigaturePolicy ligaturePolicy,
                            TerminalRenderer.FontFeatures fontFeatures,
                            TerminalRenderer.FontVariations fontVariations,
                            TerminalRenderer.FontMetricsAdjustments fontMetricsAdjustments) {
        setTypeface(regular, bold, italic, boldItalic, symbolMaps, ligaturePolicy, fontFeatures,
            fontVariations, fontMetricsAdjustments, TerminalRenderer.BoxDrawingPolicy.DEFAULT);
    }

    /** Apply all font sources, shaping settings, metrics, and box-drawing policy atomically. */
    public void setTypeface(Typeface regular, Typeface bold, Typeface italic,
                            Typeface boldItalic, TerminalRenderer.SymbolMap[] symbolMaps,
                            TerminalRenderer.LigaturePolicy ligaturePolicy,
                            TerminalRenderer.FontFeatures fontFeatures,
                            TerminalRenderer.FontVariations fontVariations,
                            TerminalRenderer.FontMetricsAdjustments fontMetricsAdjustments,
                            TerminalRenderer.BoxDrawingPolicy boxDrawingPolicy) {
        setTypeface(regular, bold, italic, boldItalic, symbolMaps, ligaturePolicy, fontFeatures,
            fontVariations, fontMetricsAdjustments, boxDrawingPolicy, null);
    }

    /**
     * Apply every font source, including the ordered fallback chain, as one renderer replacement.
     *
     * @param fallbackTypefaces faces tried in order for code points the face chosen for a run has
     *                          no glyph for, after any {@code symbol_map} match and before
     *                          Android's own platform fallback.
     */
    public void setTypeface(Typeface regular, Typeface bold, Typeface italic,
                            Typeface boldItalic, TerminalRenderer.SymbolMap[] symbolMaps,
                            TerminalRenderer.LigaturePolicy ligaturePolicy,
                            TerminalRenderer.FontFeatures fontFeatures,
                            TerminalRenderer.FontVariations fontVariations,
                            TerminalRenderer.FontMetricsAdjustments fontMetricsAdjustments,
                            TerminalRenderer.BoxDrawingPolicy boxDrawingPolicy,
                            Typeface[] fallbackTypefaces) {
        setTypeface(regular, bold, italic, boldItalic, symbolMaps, ligaturePolicy, fontFeatures,
            fontVariations, fontMetricsAdjustments, boxDrawingPolicy, fallbackTypefaces,
            TerminalRenderer.SymbolExpansion.DEFAULT);
    }

    /**
     * As above, with the {@code narrow_symbols} ceilings on how far a private-use symbol may spread
     * into the blank cells after it.
     */
    public void setTypeface(Typeface regular, Typeface bold, Typeface italic,
                            Typeface boldItalic, TerminalRenderer.SymbolMap[] symbolMaps,
                            TerminalRenderer.LigaturePolicy ligaturePolicy,
                            TerminalRenderer.FontFeatures fontFeatures,
                            TerminalRenderer.FontVariations fontVariations,
                            TerminalRenderer.FontMetricsAdjustments fontMetricsAdjustments,
                            TerminalRenderer.BoxDrawingPolicy boxDrawingPolicy,
                            Typeface[] fallbackTypefaces,
                            TerminalRenderer.SymbolExpansion symbolExpansion) {
        final TerminalRenderer replaced = mRenderer;
        mRenderer = new TerminalRenderer(replaced.mTextSize, regular, bold, italic, boldItalic,
            symbolMaps, ligaturePolicy, fontFeatures, fontVariations, fontMetricsAdjustments,
            boxDrawingPolicy, fallbackTypefaces, symbolExpansion, replaced);
        mRenderer.setUrlUnderlineColor(mUrlUnderlineColor);
        mRenderer.setContrastBackdrop(mContrastBackdrop);
        mRenderer.setContrastFloor(mContrastFloor);
        mRenderer.setContrastHeldPale(mContrastHeldPale);
        mRenderer.setCursorSuppressed(mCursorSuppressed);
        relayoutIfFirstRowMoved(replaced);
        replaced.release();
        updateSize();
        invalidate();
    }

    /** Whether a renderer/font has been set (safe to call {@link #setTypeface}). */
    public boolean isFontInitialized() {
        return mRenderer != null;
    }

    @Override
    public boolean onCheckIsTextEditor() {
        return true;
    }

    @Override
    public boolean isOpaque() {
        return true;
    }

    public void setSplitChar(char splitChar) {
        mSplitChar = splitChar;
    }

    /**
     * A space split char is "no app-search prefix" (the switch off, or a blank value): every reader
     * of the split char asks this, so none of them reads a line as an app-search query.
     */
    static boolean hasSearchPrefix(char splitChar) {
        return splitChar != ' ';
    }

    public String getCurrentInput() {
        if (mEmulator == null) {
            return null;
        }
        int row = mEmulator.getCursorRow();
        return currentInputInLine(mEmulator.getContent().text(0, row, 99, row), mSplitChar);
    }

    public String getCurrentInput(char currentChar) {
        if (mEmulator == null) {
            return null;
        }
        int row = mEmulator.getCursorRow();
        int cut = mEmulator.getCursorCol();
        return currentInputInLine(mEmulator.getContent().text(0, row, 99, row), cut, mSplitChar, currentChar);
    }

    static String currentInputInLine(String text, char splitChar) {
        if (text == null || !hasSearchPrefix(splitChar) || text.indexOf(splitChar) < 0) {
            return null;
        }
        return lettersAfter(text, text.indexOf(splitChar));
    }

    static String currentInputInLine(String originalText, int cut, char splitChar, char currentChar) {
        if (originalText == null || !hasSearchPrefix(splitChar) || originalText.indexOf(splitChar) < 0) {
            return null;
        }
        if (cut >= originalText.length()) {
            originalText = originalText + currentChar;
        } else if (cut > 0) {
            originalText = originalText.substring(0, cut) + currentChar + originalText.substring(cut);
        } else if (cut == 0) {
            originalText = originalText + currentChar;
        }
        return lettersAfter(originalText, originalText.indexOf(splitChar));
    }

    private static String lettersAfter(String text, int splitIndex) {
        text = text.substring(splitIndex + 1);
        text = text.replaceAll("[^a-zA-Z ]", "");
        text = text.replaceAll(" {2,}", " ");
        return text.trim();
    }

    /**
     * Returns true only for a literal split-prefixed command at the cursor in the normal buffer.
     * This deliberately avoids the permissive space fallback used by legacy suggestion parsing.
     */
    public boolean isCurrentInputAppSearchMode() {
        if (mEmulator == null || isAlternateBufferActive()) return false;
        int row = mEmulator.getCursorRow();
        int cursor = mEmulator.getCursorCol();
        String line = mEmulator.getContent().text(0, row, 99, row);
        return hasAppSearchPrefixInLine(line, cursor, mSplitChar);
    }

    static boolean hasAppSearchPrefixInLine(String line, int cursor, char splitChar) {
        if (line == null || !hasSearchPrefix(splitChar)) return false;
        int end = Math.max(0, Math.min(cursor, line.length()));
        int split = line.lastIndexOf(splitChar, Math.max(0, end - 1));
        if (split < 0) return false;
        if (split > 0 && "$#>❯λ".indexOf(line.charAt(split - 1)) < 0) {
            int prompt = -1;
            for (int i = split - 1; i >= 0; i--) {
                if ("$#>❯λ".indexOf(line.charAt(i)) >= 0) {
                    prompt = i;
                    break;
                }
            }
            int commandStart = prompt + 1;
            for (int i = commandStart; i < split; i++) {
                if (!Character.isWhitespace(line.charAt(i))) return false;
            }
        }
        for (int i = split + 1; i < end; i++) {
            char c = line.charAt(i);
            if (!Character.isLetter(c) && c != ' ') return false;
        }
        return true;
    }

    public boolean isAlternateBufferActive() {
        return mEmulator != null && mEmulator.isAlternateBufferActive();
    }

    static String extractCurrentInputFromLine(String originalText, int cut, char splitChar, Character insertCharOrNull) {
        if (originalText == null || !hasSearchPrefix(splitChar)) {
            return null;
        }
        String workingText = originalText;
        if (insertCharOrNull != null) {
            if (cut == 0 || cut >= workingText.length()) {
                workingText = workingText + insertCharOrNull.charValue();
            } else if (cut > 0) {
                StringBuilder builder = new StringBuilder(workingText.length() + 1);
                builder.append(workingText, 0, cut);
                builder.append(insertCharOrNull.charValue());
                builder.append(workingText.substring(cut));
                workingText = builder.toString();
            }
        }
        int splitIndex = workingText.indexOf(splitChar);
        if (splitIndex < 0) {
            splitIndex = workingText.indexOf(' ');
        }
        if (splitIndex < 0) {
            return null;
        }
        String text = workingText.substring(splitIndex + 1);
        text = text.replaceAll("[^a-zA-Z ]", "");
        text = text.replaceAll(" {2,}", " ");
        return text.trim();
    }

    public void clearInputLine() {
        KeyEvent deleteKey = new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL);
        int width = backspacesToClear(getCurrentInput());
        for (int i = 0; i < width; i++) {
            onKeyDown(KeyEvent.KEYCODE_DEL, deleteKey);
        }
    }

    /** How many backspaces clear a search query: none when there is no query to clear. */
    static int backspacesToClear(String input) {
        return input == null ? 0 : input.length() + 10;
    }


    /**
     * Get the zero indexed column and row of the terminal view for the
     * position of the event.
     *
     * @param event The event with the position to get the column and row for.
     * @param relativeToScroll If true the column number will take the scroll
     * position into account. E.g. if scrolled 3 lines up and the event
     * position is in the top left, column will be -3 if relativeToScroll is
     * true and 0 if relativeToScroll is false.
     * @return Array with the column and row.
     */
    public int[] getColumnAndRow(MotionEvent event, boolean relativeToScroll) {
        int column = getColumnForX(event.getX());
        int row = getRowForY(event.getY());
        if (relativeToScroll) {
            row += mTopRow;
        }
        return new int[] { column, row };
    }

    /** The link under a lifted finger, or null; see {@link TerminalLinks#at}. */
    private TerminalLinks.Link linkUnderTap(MotionEvent event) {
        if (mEmulator == null || mRenderer == null) return null;
        int[] cell = getColumnAndRow(event, true);
        return TerminalLinks.at(mEmulator, cell[0], cell[1], mUrlTapEnabled);
    }

    /** Whether a tap reads addresses out of the text; OSC 8 hyperlinks are always offered. */
    public void setUrlTapEnabled(boolean enabled) {
        mUrlTapEnabled = enabled;
    }

    /** The renderer's line spacing in pixels, or 0 before a renderer exists. */
    public int getFontLineSpacing() {
        return mRenderer == null ? 0 : mRenderer.mFontLineSpacing;
    }

    /**
     * How far below this view's top edge the first row's cells start, in px, or 0 before a
     * renderer exists: the renderer's ascent allowance, which every row is drawn under and which
     * {@link #getVerticalContentOffset()} adds its own slack to. A frame laying this view out
     * inside a rounded corner counts it as clearance the top edge already has.
     */
    public int getFirstRowTopPx() {
        return mRenderer == null ? 0 : mRenderer.getFontLineSpacingAndAscent();
    }

    /**
     * A new renderer may start its first row a different distance down ({@link #getFirstRowTopPx}),
     * and the frame around this view sizes its top margin from that, so it has to measure again —
     * a font change on its own moves no view and would leave the old margin in place until the
     * next layout for some other reason.
     */
    private void relayoutIfFirstRowMoved(@Nullable TerminalRenderer replaced) {
        if (replaced == null
            || replaced.getFontLineSpacingAndAscent() != mRenderer.getFontLineSpacingAndAscent())
            requestLayout();
    }

    private int getColumnForX(float x) {
        return (int) (textAreaOffsetX(x) / mRenderer.mFontWidth);
    }

    private int getRowForY(float y) {
        return (int) (textAreaOffsetY(y) / mRenderer.mFontLineSpacing);
    }

    /** How far right of the grid's left edge view position {@code x} is, in pixels. */
    private float textAreaOffsetX(float x) {
        return x - getHorizontalContentOffset();
    }

    /** How far below the first row's top view position {@code y} is, in pixels. */
    private float textAreaOffsetY(float y) {
        // While a smooth fling/settle holds a fractional offset, drawn content sits that many
        // pixels above its nominal row position, so screen Y maps back by adding it; the
        // centring offset shifts it the other way.
        return y - getVerticalContentOffset() + mScrollOffsetPixels
            - mRenderer.mFontLineSpacingAndAscent;
    }

    /**
     * Where the pointer is, as a program tracking the mouse reads it: the cell under it and, for a
     * program that asked for pixels (DECSET 1016), the pixel of the text area under it, both
     * 0-based. See {@link TerminalView#pointAt}.
     */
    static final class MousePoint {
        int column = Integer.MIN_VALUE, row = Integer.MIN_VALUE;
        int pixelX = Integer.MIN_VALUE, pixelY = Integer.MIN_VALUE;

        void set(MousePoint other) {
            column = other.column;
            row = other.row;
            pixelX = other.pixelX;
            pixelY = other.pixelY;
        }

        /** Hold no position, so whatever comes next is news. */
        void forget() {
            column = row = pixelX = pixelY = Integer.MIN_VALUE;
        }

        /** Whether moving here from {@code other} is no news: the same pixel, or the same cell. */
        boolean sameAs(MousePoint other, boolean pixels) {
            return pixels ? pixelX == other.pixelX && pixelY == other.pixelY
                : column == other.column && row == other.row;
        }
    }

    /**
     * The cell and text-area pixel under view position ({@code x}, {@code y}), written into
     * {@code out}. The cell is {@link #getColumnForX} and {@link #getRowForY}'s. The pixel is
     * counted in the cell size the program was told ({@link TerminalEmulator#getCellWidthPixels()},
     * {@link TerminalEmulator#getCellHeightPixels()}), because the program finds the cell by
     * dividing the pixel by that size: the drawn cell can be a fraction of a pixel wider than the
     * whole number the program gets, and a raw device pixel would then divide to a column further
     * right the further right it is. Where the two sizes agree - rows always, columns whenever
     * the font's advance is a whole number of pixels - it is the device pixel.
     */
    private MousePoint pointAt(float x, float y, MousePoint out) {
        float offsetX = textAreaOffsetX(x);
        float offsetY = textAreaOffsetY(y);
        out.column = (int) (offsetX / mRenderer.mFontWidth);
        out.row = (int) (offsetY / mRenderer.mFontLineSpacing);
        out.pixelX = textAreaPixel(offsetX, mRenderer.mFontWidth, mEmulator.getCellWidthPixels(),
            mEmulator.mColumns);
        out.pixelY = textAreaPixel(offsetY, mRenderer.mFontLineSpacing,
            mEmulator.getCellHeightPixels(), mEmulator.mRows);
        return out;
    }

    /**
     * One axis of {@link #pointAt}'s pixel: {@code offsetPx} into the text area, where a cell is
     * drawn {@code drawnCellPx} long, counted in cells of {@code reportedCellPx} and clamped to the
     * {@code cells} there are. The re-count is kept inside the cell the offset falls in, found by
     * the same float division the cell mapping uses, so that the pixel divided by
     * {@code reportedCellPx} is always that cell whatever the rounding.
     */
    static int textAreaPixel(float offsetPx, float drawnCellPx, int reportedCellPx, int cells) {
        if (drawnCellPx <= 0f || reportedCellPx <= 0 || cells <= 0) return 0;
        long cellStart = (long) Math.floor(offsetPx / drawnCellPx) * reportedCellPx;
        long pixel = (long) Math.floor((double) offsetPx * reportedCellPx / drawnCellPx);
        pixel = Math.max(cellStart, Math.min(cellStart + reportedCellPx - 1, pixel));
        return (int) Math.max(0, Math.min(cells * reportedCellPx - 1L, pixel));
    }

    /** Turn mouse mode on or off; see {@link #mTouchMouseMode}. */
    public void setTouchMouseMode(boolean enabled) {
        if (mTouchMouseMode == enabled) return;
        MouseModePress.Step step = mTouchMouseModePress.release();
        if (step == MouseModePress.Step.RELEASE && mEmulator != null) {
            sendMouseEventAt(TerminalEmulator.MOUSE_LEFT_BUTTON, mTouchMouseModeLast, false);
        }
        mTouchMouseWheelActive = false;
        stopTouchMouseWheelFling();
        mTouchMouseMode = enabled;
    }

    public boolean isTouchMouseMode() {
        return mTouchMouseMode;
    }

    /**
     * The pointer a running program asked for — a text bar in an editor, a busy pointer for a long
     * job — or null for the usual one.
     *
     * <p>Only a mouse or trackpad has a pointer to change. The two touch ways of driving a mouse
     * here draw nothing on screen, so there is nothing for them to show.
     */
    public void setRequestedPointerShape(@Nullable String shape) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return;
        if (Objects.equals(mRequestedPointerShape, shape)) return;
        mRequestedPointerShape = shape;
        setPointerIcon(shape == null ? null : PointerIcon.getSystemIcon(getContext(),
            pointerIconType(shape)));
    }

    /**
     * The CSS and X11 pointer names a program may ask for, mapped to what Android draws. Names
     * Android has no pointer for fall back to the arrow rather than being refused.
     */
    private static int pointerIconType(@NonNull String shape) {
        switch (shape) {
            case "text":
            case "xterm":
            case "ibeam":
                return PointerIcon.TYPE_TEXT;
            case "vertical-text":
                return PointerIcon.TYPE_VERTICAL_TEXT;
            case "pointer":
            case "hand":
            case "hand2":
            case "pointing-hand":
                return PointerIcon.TYPE_HAND;
            case "crosshair":
            case "cross":
                return PointerIcon.TYPE_CROSSHAIR;
            case "wait":
            case "watch":
                return PointerIcon.TYPE_WAIT;
            case "progress":
            case "left-ptr-watch":
                return PointerIcon.TYPE_CONTEXT_MENU;
            case "help":
            case "question-arrow":
                return PointerIcon.TYPE_HELP;
            case "move":
            case "fleur":
            case "all-scroll":
                return PointerIcon.TYPE_ALL_SCROLL;
            case "not-allowed":
            case "no-drop":
            case "forbidden":
                return PointerIcon.TYPE_NO_DROP;
            case "grab":
            case "openhand":
                return PointerIcon.TYPE_GRAB;
            case "grabbing":
            case "closedhand":
                return PointerIcon.TYPE_GRABBING;
            case "alias":
                return PointerIcon.TYPE_ALIAS;
            case "copy":
                return PointerIcon.TYPE_COPY;
            case "cell":
                return PointerIcon.TYPE_CROSSHAIR;
            case "zoom-in":
                return PointerIcon.TYPE_ZOOM_IN;
            case "zoom-out":
                return PointerIcon.TYPE_ZOOM_OUT;
            case "e-resize":
            case "w-resize":
            case "ew-resize":
            case "col-resize":
                return PointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW;
            case "n-resize":
            case "s-resize":
            case "ns-resize":
            case "row-resize":
                return PointerIcon.TYPE_VERTICAL_DOUBLE_ARROW;
            case "nwse-resize":
            case "nw-resize":
            case "se-resize":
                return PointerIcon.TYPE_TOP_LEFT_DIAGONAL_DOUBLE_ARROW;
            case "nesw-resize":
            case "ne-resize":
            case "sw-resize":
                return PointerIcon.TYPE_TOP_RIGHT_DIAGONAL_DOUBLE_ARROW;
            case "none":
                return PointerIcon.TYPE_NULL;
            default:
                return PointerIcon.TYPE_ARROW;
        }
    }

    /**
     * The whole of a touch stream in mouse mode. One finger is the left button: down at the cell
     * under it, held while it moves cell to cell, released where it lifts. A second finger makes
     * the gesture the wheel instead - one notch per line of travel, from the fingers' midpoint -
     * and releases the button; lifting fast lets the wheel run on. Nothing is typed at a program
     * that did not ask for the mouse: see {@link #turnWheel}.
     */
    private void handleTouchMouseMode(MotionEvent event) {
        int action = event.getActionMasked();
        MousePoint at = pointAt(event.getX(), event.getY(), mMousePointScratch);
        boolean tracking = mEmulator.isMouseTrackingActive();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                stopTouchMouseWheelFling();
                if (mTouchMouseWheelVelocity == null) {
                    mTouchMouseWheelVelocity = android.view.VelocityTracker.obtain();
                } else {
                    mTouchMouseWheelVelocity.clear();
                }
                mTouchMouseWheelVelocity.addMovement(event);
                mTouchMouseModeLast.set(at);
                applyMouseModePress(mTouchMouseModePress.down(tracking, mHoldExempt));
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                applyMouseModePress(mTouchMouseModePress.pointerDown());
                if (mTouchMouseWheelVelocity != null) mTouchMouseWheelVelocity.addMovement(event);
                mTouchMouseWheelActive = true;
                mTouchMouseWheelStartY = meanY(event);
                mTouchMouseWheelSent = 0;
                mTouchMouseWheelAt.set(at);
                break;
            case MotionEvent.ACTION_MOVE:
                if (mTouchMouseWheelVelocity != null) mTouchMouseWheelVelocity.addMovement(event);
                if (mTouchMouseWheelActive && event.getPointerCount() >= 2) {
                    // Fingers moving up bring the content up, which is the wheel turning down.
                    int notches = Math.round((mTouchMouseWheelStartY - meanY(event))
                        / touchMouseWheelNotchPx());
                    turnWheel(notches - mTouchMouseWheelSent, mTouchMouseWheelAt);
                    mTouchMouseWheelSent = notches;
                    break;
                }
                // A press deferred for a pane corner goes out here, at the cell the finger landed
                // on, the moment the movement is real enough that no corner is going to claim it.
                applyMouseModePress(mTouchMouseModePress.move(movedPastSlop(event)));
                // Motion goes out per cell, or per pixel to a program that asked for pixels.
                if (mTouchMouseModePress.isPressed()
                    && !at.sameAs(mTouchMouseModeLast, mEmulator.isMousePixelPositionActive())) {
                    mTouchMouseModeLast.set(at);
                    sendMouseEventAt(TerminalEmulator.MOUSE_LEFT_BUTTON_MOVED, mTouchMouseModeLast, true);
                }
                break;
            case MotionEvent.ACTION_POINTER_UP:
                if (mTouchMouseWheelActive) {
                    mTouchMouseWheelActive = false;
                    flingTouchMouseWheel();
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (mTouchMouseWheelActive) {
                    mTouchMouseWheelActive = false;
                    if (action == MotionEvent.ACTION_UP) flingTouchMouseWheel();
                }
                applyMouseModePress(action == MotionEvent.ACTION_UP
                    ? mTouchMouseModePress.up() : mTouchMouseModePress.cancel());
                if (mTouchMouseWheelVelocity != null) {
                    mTouchMouseWheelVelocity.recycle();
                    mTouchMouseWheelVelocity = null;
                }
                break;
            default:
                break;
        }
    }

    /** Send what mouse mode's button owes the program, always at the cell it is tracking. */
    private void applyMouseModePress(MouseModePress.Step step) {
        switch (step) {
            case PRESS:
                sendMouseEventAt(TerminalEmulator.MOUSE_LEFT_BUTTON, mTouchMouseModeLast, true);
                break;
            case CLICK:
                sendClickAt(mTouchMouseModeLast, null);
                break;
            case RELEASE:
                sendMouseEventAt(TerminalEmulator.MOUSE_LEFT_BUTTON, mTouchMouseModeLast, false);
                break;
            default:
                break;
        }
    }

    /** Whether this gesture has travelled far enough to be a drag rather than a finger resting. */
    private boolean movedPastSlop(MotionEvent event) {
        float dx = event.getX() - mTouchDownX;
        float dy = event.getY() - mTouchDownY;
        return dx * dx + dy * dy > (float) mTouchSlop * mTouchSlop;
    }

    /** The midpoint of every finger down, so one finger drifting does not jolt the wheel. */
    private static float meanY(MotionEvent event) {
        int count = event.getPointerCount();
        float sum = 0f;
        for (int i = 0; i < count; i++) sum += event.getY(i);
        return count == 0 ? 0f : sum / count;
    }

    /** One wheel notch is one line of finger travel: content follows the fingers. */
    private float touchMouseWheelNotchPx() {
        float lineHeight = mRenderer == null ? 0f : mRenderer.mFontLineSpacing;
        return lineHeight > 0f ? lineHeight : 16f * getResources().getDisplayMetrics().density;
    }

    /**
     * Turn the wheel {@code notches} clicks, down for positive. A program tracking the mouse gets
     * wheel buttons at the gesture's point; the transcript scrolls itself otherwise, or arrow keys
     * stand in on the alternate screen, exactly as a two-finger drag does outside mouse mode.
     */
    private void turnWheel(int notches, MousePoint at) {
        if (notches == 0 || mEmulator == null) return;
        boolean down = notches > 0;
        int amount = Math.abs(notches);
        for (int i = 0; i < amount; i++) {
            if (mEmulator.isMouseTrackingActive()) {
                sendMouseEventAt(down ? TerminalEmulator.MOUSE_WHEELDOWN_BUTTON
                    : TerminalEmulator.MOUSE_WHEELUP_BUTTON, at, true);
            } else if (mEmulator.isAlternateBufferActive()) {
                handleKeyCode(down ? KeyEvent.KEYCODE_DPAD_DOWN : KeyEvent.KEYCODE_DPAD_UP, 0);
            } else {
                mTopRow = Math.min(0, Math.max(-(mEmulator.getContent().historyRows()),
                    mTopRow + (down ? 1 : -1)));
                mTopRowByHand = true;
                if (!wakeScrollBar(true)) invalidate();
            }
        }
    }

    /** Let the wheel run on from the fingers' speed at the lift, slowing as a fling does. */
    private void flingTouchMouseWheel() {
        if (mTouchMouseWheelVelocity == null) return;
        mTouchMouseWheelVelocity.computeCurrentVelocity(1000);
        float velocityY = mTouchMouseWheelVelocity.getYVelocity();
        int minimum = ViewConfiguration.get(getContext()).getScaledMinimumFlingVelocity();
        if (Math.abs(velocityY) < minimum) return;
        if (mTouchMouseWheelFling == null) mTouchMouseWheelFling = new Scroller(getContext());
        // The fling's axis is finger travel upwards, the same sign as the notch count.
        mTouchMouseWheelFling.fling(0, 0, 0, Math.round(-velocityY), 0, 0,
            Integer.MIN_VALUE / 2, Integer.MAX_VALUE / 2);
        mTouchMouseWheelFlingSent = 0;
        postOnAnimation(mTouchMouseWheelFlingStep);
    }

    private void stopTouchMouseWheelFling() {
        removeCallbacks(mTouchMouseWheelFlingStep);
        if (mTouchMouseWheelFling != null) mTouchMouseWheelFling.abortAnimation();
    }

    /**
     * Send a single mouse event code to the terminal.
     */
    void sendMouseEventCode(MotionEvent e, int button, boolean pressed) {
        MousePoint at = pointAt(e.getX(), e.getY(), mMousePointScratch);
        if (pressed && (button >= TerminalEmulator.MOUSE_WHEELDOWN_BUTTON && button <= TerminalEmulator.MOUSE_WHEEL_RIGHT)) {
            // A finger's wheel stays at where the drag began; a pointer's wheel reports where the
            // pointer is now, as a real mouse's does.
            if (mWheelAtPointer) {
                // reported at the event's own position
            } else if (mMouseStartDownTime == e.getDownTime()) {
                at = mMouseScrollStart;
            } else {
                mMouseStartDownTime = e.getDownTime();
                mMouseScrollStart.set(at);
            }
        } else if (!isWheelButton(button)) {
            // A pointer's motion arrives here from more than one path. Per cell, a dragged button's
            // motion has always gone out as it came; per pixel, and when hovering, a repeat of the
            // last position reported is no news.
            boolean pixels = mEmulator.isMousePixelPositionActive();
            boolean motion = button == TerminalEmulator.MOUSE_LEFT_BUTTON_MOVED
                || button == TerminalEmulator.MOUSE_MOVED_NO_BUTTON;
            if (motion && (pixels || button == TerminalEmulator.MOUSE_MOVED_NO_BUTTON)
                && at.sameAs(mMouseMotionLast, pixels))
                return;
            mMouseMotionLast.set(at);
        }
        int modifiers = mouseModifiersFor(e, button, pressed);
        mEmulator.sendMouseEvent(button, at.column + 1, at.row + 1, at.pixelX, at.pixelY, pressed, modifiers);
    }

    private static boolean isWheelButton(int button) {
        return button >= TerminalEmulator.MOUSE_WHEELUP_BUTTON && button <= TerminalEmulator.MOUSE_WHEEL_RIGHT;
    }

    /**
     * The modifier bits a mouse report owes. A left press reads the keyboard and the extra keys row
     * (consuming a one-shot latch, which so covers the press and its release) and remembers the
     * bits; motion and release repeat them. A wheel notch, like a pointer hovering with no button
     * held, takes only what the hardware keyboard holds, so it does not eat a latch meant for the
     * next click.
     */
    private int mouseModifiersFor(MotionEvent e, int button, boolean pressed) {
        if (isWheelButton(button) || button == TerminalEmulator.MOUSE_MOVED_NO_BUTTON)
            return e == null ? 0 : modifiersOf(e, false, false, false);
        if (button == TerminalEmulator.MOUSE_LEFT_BUTTON && pressed)
            return mMousePressModifiers = takeMouseModifiers(e);
        int modifiers = mMousePressModifiers;
        if (!pressed) mMousePressModifiers = 0;
        return modifiers;
    }

    /** Hardware keyboard modifiers on the event, plus any the extra keys row held. */
    private static int modifiersOf(MotionEvent e, boolean ctrlLatched, boolean altLatched, boolean shiftLatched) {
        int modifiers = 0;
        if (shiftLatched || (e != null && (e.getMetaState() & KeyEvent.META_SHIFT_ON) != 0)) modifiers |= TerminalEmulator.MOUSE_MODIFIER_SHIFT;
        if (altLatched || (e != null && (e.getMetaState() & KeyEvent.META_ALT_ON) != 0)) modifiers |= TerminalEmulator.MOUSE_MODIFIER_ALT;
        if (ctrlLatched || (e != null && (e.getMetaState() & KeyEvent.META_CTRL_ON) != 0)) modifiers |= TerminalEmulator.MOUSE_MODIFIER_CTRL;
        return modifiers;
    }

    /** Modifier bits for a click, reading (and so consuming) the extra keys row's latches. */
    private int takeMouseModifiers(MotionEvent e) {
        // Every read happens, so no latch is left over to leak into the next key.
        boolean ctrl = mClient.readControlKey();
        boolean alt = mClient.readAltKey();
        boolean shift = mClient.readShiftKey();
        return modifiersOf(e, ctrl, alt, shift);
    }

    /** Whether Shift is on for this tap, held on a keyboard or latched in the extra keys row. */
    private boolean takeShiftForTap(MotionEvent e) {
        boolean latched = mClient.readShiftKey();
        return latched || (e.getMetaState() & KeyEvent.META_SHIFT_ON) != 0;
    }

    /** When any terminal view last scrolled; see {@link #lastScrollUptimeMillis}. */
    private static volatile long sLastScrollUptime = Long.MIN_VALUE / 4;

    /**
     * The uptime of the last scroll in any terminal view (a drag, a fling or a mouse wheel), so
     * the app can hold its screen events while the user scrolls.
     */
    public static long lastScrollUptimeMillis() {
        return sLastScrollUptime;
    }

    /**
     * Perform a scroll, either from dragging the screen or by scrolling a mouse wheel.
     */
    void doScroll(MotionEvent event, int rowsDown) {
        sLastScrollUptime = SystemClock.uptimeMillis();
        boolean up = rowsDown < 0;
        int amount = Math.abs(rowsDown);
        for (int i = 0; i < amount; i++) {
            if (mEmulator.isMouseTrackingActive()) {
                sendMouseEventCode(event, up ? TerminalEmulator.MOUSE_WHEELUP_BUTTON : TerminalEmulator.MOUSE_WHEELDOWN_BUTTON, true);
            } else if (mEmulator.isAlternateBufferActive()) {
                // Send up and down key events for scrolling, which is what some terminals do to make scroll work in
                // e.g. less, which shifts to the alt screen without mouse handling.
                handleKeyCode(up ? KeyEvent.KEYCODE_DPAD_UP : KeyEvent.KEYCODE_DPAD_DOWN, 0);
            } else {
                mTopRow = Math.min(0, Math.max(-(mEmulator.getContent().historyRows()), mTopRow + (up ? -1 : 1)));
                mTopRowByHand = true;
                if (!wakeScrollBar(true))
                    invalidate();
            }
        }
    }
    
    void doScrollX(MotionEvent event, int cols) {
        boolean left = cols < 0;
        int amount = Math.abs(cols);
        for (int i = 0; i < amount; i++) {
            if (mEmulator.isMouseTrackingActive()) {
                sendMouseEventCode(event, left ? TerminalEmulator.MOUSE_WHEEL_LEFT : TerminalEmulator.MOUSE_WHEEL_RIGHT, true);
            } else if (mEmulator.isAlternateBufferActive()) {
            	/* less is broken let me know if it works elsewhere @john-peterson
                handleKeyCode(left ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT, 0);
                */
            } else {
            	/*
                mTopRow = Math.min(0, Math.max(-(mEmulator.getContent().historyRows()), mTopRow + (up ? -1 : 1)));
                if (!awakenScrollBars())
                    invalidate();
                    */
            }
        }
    }

    /**
     * Whether transcript scrolling may move by pixels rather than by whole rows. The alternate
     * screen and mouse tracking translate a scroll into keys and wheel events, which have no
     * fractional part, and selection coordinates are row based.
     */
    private boolean isSmoothScrollAllowed() {
        return mEmulator != null && mRenderer != null && !mEmulator.isAlternateBufferActive()
            && !mEmulator.isMouseTrackingActive() && !isSelectingText();
    }

    private float getScrollPixelPosition() {
        return mTopRow * (float) mRenderer.mFontLineSpacing + mScrollOffsetPixels;
    }

    private int getScrollPixelMinimum() {
        return -mEmulator.getContent().historyRows() * mRenderer.mFontLineSpacing;
    }

    /**
     * Move the transcript to a pixel position, clamped to the transcript, splitting it into the
     * row the view starts at and the pixel offset into that row.
     */
    private void setScrollPixelPosition(float position) {
        final int lineSpacing = mRenderer.mFontLineSpacing;
        position = Math.max(getScrollPixelMinimum(), Math.min(0f, position));
        int newTopRow = (int) Math.floor(position / lineSpacing);
        float offset = position - newTopRow * (float) lineSpacing;
        if (offset >= lineSpacing) {
            newTopRow++;
            offset = 0f;
        }
        mTopRow = newTopRow;
        mTopRowByHand = true;
        mScrollOffsetPixels = offset;
        invalidateScrollPosition();
    }

    /**
     * Redraw for a move of the smooth scroll alone. The grid's rows are what they were, so this is
     * the one invalidate that leaves the scroll cache's recording valid. The scrollbar is woken
     * without its own invalidate, which would arrive later, outside the flag, and count as content.
     */
    private void invalidateScrollPosition() {
        wakeScrollBar(false);
        mScrollPositionInvalidate = true;
        try {
            invalidate();
        } finally {
            mScrollPositionInvalidate = false;
        }
    }

    /**
     * Every redraw but the smooth scroll's own may change what the grid shows - output, the cursor
     * blink, a text size or colour change, the framework's own - so it moves the generation the
     * scroll cache's recording is keyed on. {@code postInvalidate} and
     * {@code postInvalidateOnAnimation} arrive here too.
     */
    @Override
    public void invalidate() {
        if (!mScrollPositionInvalidate) mContentGeneration++;
        super.invalidate();
    }

    /** Whether the transcript is being moved by pixels right now: a drag, a fling or a settle. */
    private boolean isSmoothScrollMoving() {
        return (mSmoothDragActive || mSmoothFlingActive || mSmoothSettleActive)
            && isSmoothScrollAllowed();
    }

    /**
     * The smooth scroll the cached grid served is over. The recording is freed by the next frame,
     * which draws live: the frame on screen still draws it, so freeing it here would blank the grid
     * for any frame shown before this view records again.
     */
    private void retireScrollCache() {
        mScrollRenderCache.forget();
        if (mScrollGridNode != null) invalidate();
    }

    /** Free the cached grid now; only once no display list of this view draws it any more. */
    private void discardScrollCache() {
        mScrollRenderCache.forget();
        mScrollGridRenderer = null;
        if (mScrollGridNode != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) mScrollGridNode.discard();
            mScrollGridNode = null;
        }
    }

    /**
     * Scroll to the bottom of the transcript on user-initiated input, so typed characters are
     * visible even when the user had scrolled up (matching desktop terminals' scroll-on-keystroke).
     */
    /**
     * Writes {@code text} to the session as typed input: a selection ends and the view snaps to
     * the bottom first, as for a typed code point. For the in-app keyboard's string keys, which
     * used to write to the session directly and so left a scrolled or selecting view where it was.
     */
    public void inputText(@NonNull String text) {
        if (mTermSession == null) return;
        if (isSelectingText()) stopTextSelectionMode();
        snapToBottomForInput();
        markProgramStatusSeen();
        mTermSession.write(text);
    }

    /**
     * The user typed into this pane, so a program's finished or failed status in it has been seen.
     * Called only where the view writes the user's own input, never for bytes the emulator sends.
     */
    private void markProgramStatusSeen() {
        TerminalEmulator emulator = mEmulator;
        if (emulator != null) emulator.markProgramStatusSeen();
    }

    private void snapToBottomForInput() {
        if (mTopRow == 0 || staysForInput()) return;
        mTopRow = 0;
        clearScrollOffset();
        invalidate();
    }

    /** The last lines stand behind what floats over the bottom inset, and no fling is taking them out of sight. */
    private boolean staysForInput() {
        return followsOutput() && (!mSmoothFlingActive
            || mScroller.getFinalY() >= -behindRows() * mRenderer.mFontLineSpacing);
    }

    /**
     * Whether new output and typing leave the view where it stands: at the bottom, or scrolled back
     * by no more lines than fit in the bottom inset, behind what floats over it. Only a finger or the
     * wheel puts them there, and takes them out again; from further back, or where a search or a jump
     * left the view, typing returns to the bottom.
     */
    private boolean followsOutput() {
        return mTopRow == 0 || standsBehindInset() && !mEmulator.isMouseTrackingActive()
            && !mEmulator.isAlternateBufferActive();
    }

    /** Whether the last lines were scrolled behind what floats over the bottom inset, and no further. */
    private boolean standsBehindInset() {
        return mTopRowByHand && mTopRow < 0 && mTopRow >= -behindRows();
    }

    /** The lines the bottom inset has room for, one that is half in it counted: 0 without an inset. */
    private int behindRows() {
        if (mTextBottomInsetPx <= 0 || mRenderer == null || mRenderer.mFontLineSpacing <= 0) return 0;
        return Math.round(mTextBottomInsetPx / (float) mRenderer.mFontLineSpacing);
    }

    /** Drop any fractional offset, for the cases where the row position is set from elsewhere. */
    private void clearScrollOffset() {
        abortSmoothScroll();
        mSmoothDragActive = false;
        retireScrollCache();
        if (mScrollOffsetPixels != 0f) {
            mScrollOffsetPixels = 0f;
            invalidateScrollPosition();
        }
    }

    private void abortSmoothScroll() {
        if (mSmoothFlingActive || mSmoothSettleActive) {
            mSmoothFlingActive = false;
            mSmoothSettleActive = false;
            mScroller.abortAnimation();
            retireScrollCache();
        }
    }

    /**
     * Animate a resting fractional offset back onto a row boundary, so that everything working in
     * row coordinates - selection, taps, accessibility - agrees with what is drawn.
     */
    private void settleScrollOffset() {
        if (mRenderer == null || mEmulator == null || mScrollOffsetPixels == 0f)
            return;
        final int lineSpacing = mRenderer.mFontLineSpacing;
        int from = Math.round(getScrollPixelPosition());
        int to = Math.round(from / (float) lineSpacing) * lineSpacing;
        to = Math.max(getScrollPixelMinimum(), Math.min(0, to));
        if (from == to) {
            mScrollOffsetPixels = 0f;
            invalidateScrollPosition();
            retireScrollCache();
            return;
        }
        mSmoothSettleActive = true;
        mScroller.startScroll(0, from, 0, to - from, SCROLL_SETTLE_DURATION_MS);
        postOnAnimation(mSmoothScrollRunnable);
    }

    private final Runnable mSmoothScrollRunnable = new Runnable() {

        @Override
        public void run() {
            if (!mSmoothFlingActive && !mSmoothSettleActive)
                return;
            if (!isSmoothScrollAllowed()) {
                abortSmoothScroll();
                mScrollOffsetPixels = 0f;
                invalidate();
                return;
            }
            boolean more = mScroller.computeScrollOffset();
            setScrollPixelPosition(mScroller.getCurrY());
            if (more) {
                TERMINAL_SCROLL.tick();
                postOnAnimation(this);
                return;
            }
            boolean wasFling = mSmoothFlingActive;
            mSmoothFlingActive = false;
            mSmoothSettleActive = false;
            if (wasFling) {
                settleScrollOffset();
                if (!mSmoothSettleActive) retireScrollCache();
            } else {
                mScrollOffsetPixels = 0f;
                invalidateScrollPosition();
                retireScrollCache();
            }
        }
    };

    /**
     * Whether a finger drag should be reported to the application as a mouse drag, which is the
     * case when it asked for motion while a button is held down.
     */
    private boolean isTouchMouseDragReportingEnabled() {
        return mEmulator != null && mRenderer != null && mEmulator.isMouseTrackingMotionActive();
    }

    private void sendMouseEventAt(int button, MousePoint at, boolean pressed) {
        mEmulator.sendMouseEvent(button, at.column + 1, at.row + 1, at.pixelX, at.pixelY, pressed,
            mouseModifiersFor(null, button, pressed));
    }

    /**
     * Press and release the left button on one point, which is the whole of a finger click. The
     * modifiers are read once, so a latched one-shot Ctrl covers both halves and is then spent.
     */
    private void sendClickAt(MousePoint at, MotionEvent e) {
        int modifiers = takeMouseModifiers(e);
        mEmulator.sendMouseEvent(TerminalEmulator.MOUSE_LEFT_BUTTON, at.column + 1, at.row + 1,
            at.pixelX, at.pixelY, true, modifiers);
        mEmulator.sendMouseEvent(TerminalEmulator.MOUSE_LEFT_BUTTON, at.column + 1, at.row + 1,
            at.pixelX, at.pixelY, false, modifiers);
    }

    /**
     * Tell the view whether the finger now down belongs to a pane corner. The pane chrome calls this
     * with {@code true} before forwarding a corner square's {@code ACTION_DOWN} and with
     * {@code false} once that finger lifts or the corner has claimed it, so the view never recognises
     * a hold for a touch the corner will take at {@link HoldTiming#holdTimeoutMs()}.
     */
    public void setHoldExempt(boolean exempt) {
        mHoldExempt = exempt;
        if (exempt) {
            cancelHoldTimers();
            applyHoldOutcome(mHoldGesture.cancel());
        }
    }

    /** Whether the finger now down belongs to a pane corner rather than to this view's holds. */
    public boolean isHoldExempt() {
        return mHoldExempt;
    }

    /**
     * A hold is offered to any finger on the terminal itself, whether or not a program is reading
     * the mouse - a plain shell's hold is text selection. Mouse mode is its own explicit mode, a
     * real pointer needs no hold, and a finger in a pane corner belongs to the corner's tab.
     */
    private boolean isHoldAvailable(MotionEvent event) {
        return mEmulator != null && mRenderer != null && !mTouchMouseMode
            && !event.isFromSource(InputDevice.SOURCE_MOUSE) && !isSelectingText() && !mHoldExempt;
    }

    /**
     * Feed the hold its side of the touch stream. It consumes nothing - the gesture recogniser
     * still sees every event - it only decides what the gesture turns out to have meant.
     */
    private void handleHoldTouch(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mHoldConsumedGesture = false;
                cancelHoldTimers();
                releaseHoldDownEvent();
                mHoldGesture.reset();
                // Once the hold has handed the finger the mouse, one cell of travel is a drag; the
                // touch slop still decides everything before that.
                mHoldGesture.down(event.getX(), event.getY(), mTouchSlop,
                    mRenderer == null ? 0f : mRenderer.mFontWidth,
                    mRenderer == null ? 0f : mRenderer.mFontLineSpacing,
                    isHoldAvailable(event));
                if (mHoldGesture.isPending()) {
                    mHoldDownEvent = MotionEvent.obtain(event);
                    // Both stages are timed from the landing, so the second is not lengthened by
                    // however long the first took to be recognised.
                    postDelayed(mHoldRunnable, HoldTiming.holdTimeoutMs());
                    postDelayed(mHoldSelectRunnable, HoldTiming.selectTimeoutMs());
                }
                break;
            case MotionEvent.ACTION_MOVE:
                applyHoldOutcome(mHoldGesture.move(event.getX(), event.getY()));
                if (!mHoldGesture.isPending())
                    removeCallbacks(mHoldRunnable);
                // A finger that has travelled has said what it wanted; only a still one goes on.
                if (!mHoldGesture.reachesSelect())
                    removeCallbacks(mHoldSelectRunnable);
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                cancelHoldTimers();
                applyHoldOutcome(mHoldGesture.pointerDown());
                break;
            case MotionEvent.ACTION_UP:
                cancelHoldTimers();
                applyHoldOutcome(mHoldGesture.up(event.getX(), event.getY()));
                releaseHoldDownEvent();
                break;
            case MotionEvent.ACTION_CANCEL:
                cancelHoldTimers();
                applyHoldOutcome(mHoldGesture.cancel());
                releaseHoldDownEvent();
                break;
        }
    }

    /** Do what one touch event meant to the hold. */
    private void applyHoldOutcome(HoldGesture.Outcome outcome) {
        switch (outcome) {
            case HOLD_SELECTED:
                // The second stage: a finger that already held and kept holding. Its own haptic,
                // so going further is felt as an answer and not as the first buzz again. A plain
                // shell has no mouse to offer, so its very first stage is this one.
                if (mHoldConsumedGesture) {
                    performHapticFeedback(Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                        ? HapticFeedbackConstants.CONFIRM : HapticFeedbackConstants.LONG_PRESS);
                } else if (!recogniseHold()) {
                    break;
                }
                if (!isSelectingText())
                    startTextSelectionMode(mHoldDownEvent);
                break;
            case HOLD_MOUSE:
                recogniseHold();
                break;
            case DRAG_STARTED:
                mTouchMouseDragActive = true;
                mTouchMouseDragReported = true;
                pointAt(mHoldGesture.holdX(), mHoldGesture.holdY(), mTouchMouseDragLast);
                // Distinct from the hold's own haptic, so committing to a reported drag - as
                // opposed to the finger lifting into a click - is felt.
                performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                sendMouseEventAt(TerminalEmulator.MOUSE_LEFT_BUTTON, mTouchMouseDragLast, true);
                // The move that committed the drag is also the first move to report.
                reportTouchMouseDragTo(mHoldGesture.x(), mHoldGesture.y());
                break;
            case DRAG_MOVED:
                reportTouchMouseDragTo(mHoldGesture.x(), mHoldGesture.y());
                break;
            case DRAG_ENDED:
                releaseTouchMouseDrag();
                break;
            case CLICK:
                // The lift clicks where a plain tap would: TapPrecision picks the cell from the
                // landing and the lift together, so a thumb that rolled does not click next door.
                if (mEmulator != null && mRenderer != null && mEmulator.isMouseTrackingActive()) {
                    float[] at = TapPrecision.clickPointFor(mHoldGesture.holdX(),
                        mHoldGesture.holdY(), mHoldGesture.x(), mHoldGesture.y(),
                        mRenderer.mFontLineSpacing);
                    sendClickAt(pointAt(at[0], at[1], mMousePointScratch), null);
                }
                break;
            case ABANDONED:
                // The hold gives the gesture back rather than keeping it: two fingers that are both
                // moving are the wheel or the pinch, and those need the scroll path again.
                mHoldConsumedGesture = false;
                break;
            case NOTHING:
            default:
                break;
        }
    }

    /**
     * The hold is recognised: it owns this gesture, the client gets the point its action sheet
     * opens at, and the user is told with one buzz.
     *
     * @return false when the client took the hold for itself and the finger is no longer ours.
     */
    private boolean recogniseHold() {
        mHoldConsumedGesture = true;
        if (mHoldDownEvent == null || mClient.onLongPress(mHoldDownEvent)) {
            mHoldGesture.cancel();
            return false;
        }
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        return true;
    }

    /** Tell a program that asked for motion where the held button has got to. */
    private void reportTouchMouseDragTo(float x, float y) {
        if (!mTouchMouseDragActive)
            return;
        // Per cell, or per pixel to a program that asked for pixels.
        MousePoint at = pointAt(x, y, mMousePointScratch);
        if (at.sameAs(mTouchMouseDragLast, mEmulator.isMousePixelPositionActive()))
            return;
        mTouchMouseDragLast.set(at);
        sendMouseEventAt(TerminalEmulator.MOUSE_LEFT_BUTTON_MOVED, mTouchMouseDragLast, true);
    }

    /** Neither stage of the hold is owed any longer. */
    private void cancelHoldTimers() {
        removeCallbacks(mHoldRunnable);
        removeCallbacks(mHoldSelectRunnable);
    }

    private void releaseHoldDownEvent() {
        if (mHoldDownEvent != null) {
            mHoldDownEvent.recycle();
            mHoldDownEvent = null;
        }
    }

    private void releaseTouchMouseDrag() {
        if (!mTouchMouseDragActive)
            return;
        mTouchMouseDragActive = false;
        sendMouseEventAt(TerminalEmulator.MOUSE_LEFT_BUTTON, mTouchMouseDragLast, false);
    }

    /**
     * Overriding {@link View#onGenericMotionEvent(MotionEvent)}.
     */
    @Override
    public boolean onGenericMotionEvent(MotionEvent event) {
        if (mEmulator != null && event.isFromSource(InputDevice.SOURCE_MOUSE) && event.getAction() == MotionEvent.ACTION_SCROLL) {
            // Handle mouse wheel scrolling.
            boolean up = event.getAxisValue(MotionEvent.AXIS_VSCROLL) > 0.0f;
            doScroll(event, up ? -3 : 3);
            return true;
        }
        return false;
    }

    /** {@link #workspacePointer} actions. */
    public static final int POINTER_MOVE = 0;
    public static final int POINTER_DOWN = 1;
    public static final int POINTER_UP = 2;
    /** x and y are a scroll's distance in px of content; (0, 0) ends the scroll. */
    public static final int POINTER_SCROLL = 3;
    /** {@link #workspacePointer} buttons. */
    public static final int POINTER_LEFT = 1;
    public static final int POINTER_RIGHT = 2;
    public static final int POINTER_MIDDLE = 3;
    /** xterm's middle and right button codes (left is {@link TerminalEmulator#MOUSE_LEFT_BUTTON}). */
    private static final int XTERM_MIDDLE = 1;
    private static final int XTERM_RIGHT = 2;

    private boolean mPointerLeftDown;
    private boolean mPointerSelecting;
    private long mPointerDownTime;
    private float mPointerDownX;
    private float mPointerDownY;
    private float mPointerScrollRest;
    private float mPointerScrollRestX;
    private float mPointerX;
    private float mPointerY;
    private int mPointerLinkColumn = Integer.MIN_VALUE;
    private int mPointerLinkRow = Integer.MIN_VALUE;
    private boolean mPointerOverLink;

    /**
     * The Workspace cursor (Workspace Trackpad mode) over this terminal, at ({@code x}, {@code y})
     * in this view's px. It goes down the paths a real mouse takes: a program that asked for the
     * mouse gets clicks, drags, motion and the wheel; otherwise a click focuses (and opens a link
     * under it), a drag with the left button held selects text, and a scroll moves the scrollback.
     * Synthetic events are obtained and recycled; nothing is kept.
     */
    public void workspacePointer(int action, int button, float x, float y, long time) {
        if (mEmulator == null || mRenderer == null) return;
        boolean tracking = mEmulator.isMouseTrackingActive();
        if (action != POINTER_SCROLL) {
            mPointerX = x;
            mPointerY = y;
        }
        switch (action) {
            case POINTER_MOVE:
                if (mPointerLeftDown) {
                    if (tracking) {
                        sendPointerCode(TerminalEmulator.MOUSE_LEFT_BUTTON_MOVED, true, x, y, time);
                    } else {
                        float slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                        float dx = x - mPointerDownX;
                        float dy = y - mPointerDownY;
                        if (!mPointerSelecting && dx * dx + dy * dy > slop * slop) {
                            MotionEvent start = pointerEvent(MotionEvent.ACTION_DOWN, mPointerDownX, mPointerDownY, time);
                            try {
                                if (isSelectingText()) stopTextSelectionMode();
                                startTextSelectionMode(start);
                            } finally {
                                start.recycle();
                            }
                            mPointerSelecting = isSelectingText();
                        }
                        if (mPointerSelecting && mTextSelectionCursorController != null) {
                            mTextSelectionCursorController.extendTo(Math.round(x),
                                Math.round(y + mRenderer.mFontLineSpacingAndAscent));
                        }
                    }
                } else if (mEmulator.isMouseTrackingAnyEventActive()) {
                    sendPointerCode(TerminalEmulator.MOUSE_MOVED_NO_BUTTON, true, x, y, time);
                }
                break;
            case POINTER_DOWN:
                requestFocus();
                if (button == POINTER_LEFT) {
                    mPointerLeftDown = true;
                    mPointerSelecting = false;
                    mPointerDownTime = time;
                    mPointerDownX = x;
                    mPointerDownY = y;
                    if (tracking) sendPointerCode(TerminalEmulator.MOUSE_LEFT_BUTTON, true, x, y, time);
                } else if (button == POINTER_RIGHT) {
                    if (tracking) sendPointerCode(XTERM_RIGHT, true, x, y, time);
                    else showContextMenu();
                } else if (button == POINTER_MIDDLE) {
                    if (tracking) sendPointerCode(XTERM_MIDDLE, true, x, y, time);
                    else doPaste();
                }
                break;
            case POINTER_UP:
                if (button == POINTER_LEFT) {
                    boolean wasDown = mPointerLeftDown;
                    boolean selected = mPointerSelecting;
                    mPointerLeftDown = false;
                    mPointerSelecting = false;
                    if (tracking) {
                        sendPointerCode(TerminalEmulator.MOUSE_LEFT_BUTTON, false, x, y, time);
                    } else if (wasDown && !selected) {
                        if (isSelectingText()) {
                            stopTextSelectionMode();
                        } else {
                            MotionEvent up = pointerEvent(MotionEvent.ACTION_UP, x, y, time);
                            try {
                                TerminalLinks.Link link = linkUnderTap(up);
                                if (link != null) mClient.onLinkTap(link, up);
                            } finally {
                                up.recycle();
                            }
                        }
                    }
                } else if (tracking && button == POINTER_RIGHT) {
                    sendPointerCode(XTERM_RIGHT, false, x, y, time);
                } else if (tracking && button == POINTER_MIDDLE) {
                    sendPointerCode(XTERM_MIDDLE, false, x, y, time);
                }
                break;
            case POINTER_SCROLL: {
                if (x == 0f && y == 0f) {
                    mPointerScrollRest = 0f;
                    mPointerScrollRestX = 0f;
                    break;
                }
                float line = mRenderer.mFontLineSpacing;
                float cell = mRenderer.mFontWidth;
                mPointerScrollRest += y;
                int rows = line > 0f ? (int) (mPointerScrollRest / line) : 0;
                if (rows != 0) mPointerScrollRest -= rows * line;
                // A positive x is a scroll to the left, as the trackpad's other wheel paths take it.
                mPointerScrollRestX += x;
                int cols = cell > 0f ? -(int) (mPointerScrollRestX / cell) : 0;
                if (cols != 0) mPointerScrollRestX += cols * cell;
                if (rows == 0 && cols == 0) break;
                MotionEvent wheel = pointerEvent(MotionEvent.ACTION_MOVE, mPointerX, mPointerY, time);
                mWheelAtPointer = true;
                try {
                    if (rows != 0) doScroll(wheel, rows);
                    if (cols != 0) doScrollX(wheel, cols);
                } finally {
                    mWheelAtPointer = false;
                    wheel.recycle();
                }
                break;
            }
            default:
                break;
        }
    }

    /**
     * Whether a link lies under ({@code x}, {@code y}) in this view's px, for the Workspace cursor's
     * shape. Looked up again only when the cell under it changes.
     */
    public boolean workspacePointerOverLink(float x, float y) {
        if (mEmulator == null || mRenderer == null) return false;
        int column = getColumnForX(x);
        int row = getRowForY(y) + mTopRow;
        if (column == mPointerLinkColumn && row == mPointerLinkRow) return mPointerOverLink;
        mPointerLinkColumn = column;
        mPointerLinkRow = row;
        mPointerOverLink = TerminalLinks.at(mEmulator, column, row, mUrlTapEnabled) != null;
        return mPointerOverLink;
    }

    /** A mouse event at ({@code x}, {@code y}) for the existing mouse paths; the caller recycles it. */
    private MotionEvent pointerEvent(int action, float x, float y, long time) {
        MotionEvent e = MotionEvent.obtain(mPointerDownTime, time, action, x, y, 0);
        e.setSource(InputDevice.SOURCE_MOUSE);
        return e;
    }

    private void sendPointerCode(int code, boolean pressed, float x, float y, long time) {
        MotionEvent e = pointerEvent(MotionEvent.ACTION_MOVE, x, y, time);
        try {
            sendMouseEventCode(e, code, pressed);
        } finally {
            e.recycle();
        }
    }

    /**
     * A mouse or trackpad pointer moving with no button held, which a program that asked for every
     * motion (DECSET 1003) is told about. The framework still gets every hover event after.
     */
    @Override
    public boolean onHoverEvent(MotionEvent event) {
        if (mEmulator != null && mRenderer != null && event.isFromSource(InputDevice.SOURCE_MOUSE)) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_HOVER_MOVE && mEmulator.isMouseTrackingAnyEventActive()) {
                sendMouseEventCode(event, TerminalEmulator.MOUSE_MOVED_NO_BUTTON, true);
            } else if (action == MotionEvent.ACTION_HOVER_EXIT) {
                // Coming back in is news, wherever it lands.
                mMouseMotionLast.forget();
            }
        }
        return super.onHoverEvent(event);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    @TargetApi(23)
    public boolean onTouchEvent(MotionEvent event) {
        // Translated fully off the wall's own width already keeps a touch from hitting this view
        // (see PaneWallLayout#applyPagePositions); this is only the belt to that braces, since the
        // page is never INVISIBLE any more to fall back on for the framework's own touch gating.
        if (mWallOffScreen)
            return false;
        if (mEmulator == null)
            return true;
        if (handleTouchReports(event))
            return true;
        final int action = event.getAction();
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)
            mSmoothDragActive = false;
        if (action == MotionEvent.ACTION_CANCEL && !mSmoothFlingActive && !mSmoothSettleActive)
            retireScrollCache();
        if (action == MotionEvent.ACTION_DOWN) {
            com.termux.terminal.TouchDownListener.fire();
            mTouchDownX = event.getX();
            mTouchDownY = event.getY();
            mScrollDelivery.reset();
            mTouchMouseDragActive = false;
            mTouchMouseDragReported = false;
            mTapShiftBypass = false;
            mScrollAxis = SCROLL_AXIS_UNDECIDED;
        }
        handleHoldTouch(event);
        if (mTouchMouseMode && !event.isFromSource(InputDevice.SOURCE_MOUSE)) {
            if (isSelectingText()) stopTextSelectionMode();
            handleTouchMouseMode(event);
            return true;
        }
        if (isSelectingText()) {
            updateFloatingToolbarVisibility(event);
            mGestureRecognizer.onTouchEvent(event);
            return true;
        } else if (event.isFromSource(InputDevice.SOURCE_MOUSE)) {
            if (event.isButtonPressed(MotionEvent.BUTTON_SECONDARY)) {
                if (action == MotionEvent.ACTION_DOWN)
                    showContextMenu();
                return true;
            } else if (event.isButtonPressed(MotionEvent.BUTTON_TERTIARY)) {
                doPaste();
            } else if (mEmulator.isMouseTrackingActive()) { // BUTTON_PRIMARY.
                // A pointer held with Shift is the app's, as for a finger tap: nothing is reported
                // for the whole press, and the confirmed tap opens the link under it.
                if (action == MotionEvent.ACTION_DOWN) mTapShiftBypass = (event.getMetaState() & KeyEvent.META_SHIFT_ON) != 0;
                if (!mTapShiftBypass) switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                    case MotionEvent.ACTION_UP:
                        sendMouseEventCode(event, TerminalEmulator.MOUSE_LEFT_BUTTON, event.getAction() == MotionEvent.ACTION_DOWN);
                        break;
                    case MotionEvent.ACTION_MOVE:
                        sendMouseEventCode(event, TerminalEmulator.MOUSE_LEFT_BUTTON_MOVED, true);
                        break;
                }
            }
        }
        mGestureRecognizer.onTouchEvent(event);
        return true;
    }

    /**
     * Touch reports (DECSET 5523): while the program asked for them, every finger on the text
     * area goes to it as down, move, up and cancel reports at the pixel mode 1016 would report,
     * and the terminal does nothing else with the gesture - no hold, no taps, no scrolling, no
     * selection, no pinch zoom; the program recognises gestures itself. A real mouse is left to
     * the mouse modes, and a finger that lands outside the text area is not reported at all.
     *
     * @return whether the event was this gesture's, and so is consumed.
     */
    private boolean handleTouchReports(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            mTouchReportsGesture = mRenderer != null && mEmulator.isTouchReportsMode()
                && !event.isFromSource(InputDevice.SOURCE_MOUSE);
            mTouchReportPointers = 0;
            if (mTouchReportsGesture) {
                if (isSelectingText()) stopTextSelectionMode();
                // The program owns the whole gesture: a pane-wall page swipe or a parent's pinch
                // must not take it over halfway and cancel it.
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            }
        }
        if (!mTouchReportsGesture) return false;
        long time = event.getEventTime();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                int index = event.getActionIndex();
                int id = event.getPointerId(index);
                float offsetX = textAreaOffsetX(event.getX(index));
                float offsetY = textAreaOffsetY(event.getY(index));
                if (id >= 0 && id < Integer.SIZE && offsetX >= 0 && offsetY >= 0
                    && offsetX < mEmulator.mColumns * mRenderer.mFontWidth
                    && offsetY < mEmulator.mRows * mRenderer.mFontLineSpacing) {
                    mTouchReportPointers |= 1 << id;
                    reportTouch(TerminalEmulator.TOUCH_DOWN, event, index);
                }
                break;
            }
            case MotionEvent.ACTION_MOVE:
                for (int index = 0; index < event.getPointerCount(); index++) {
                    if (isTouchReported(event.getPointerId(index)))
                        reportTouch(TerminalEmulator.TOUCH_MOVE, event, index);
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP: {
                int index = event.getActionIndex();
                int id = event.getPointerId(index);
                if (isTouchReported(id)) {
                    reportTouch(TerminalEmulator.TOUCH_UP, event, index);
                    mTouchReportPointers &= ~(1 << id);
                }
                break;
            }
            case MotionEvent.ACTION_CANCEL:
                for (int id = 0; id < Integer.SIZE; id++) {
                    if (!isTouchReported(id)) continue;
                    mEmulator.sendTouchEvent(TerminalEmulator.TOUCH_CANCEL, id,
                        mTouchReportLastX[id], mTouchReportLastY[id], time);
                }
                mTouchReportPointers = 0;
                break;
        }
        return true;
    }

    private boolean isTouchReported(int pointerId) {
        return pointerId >= 0 && pointerId < Integer.SIZE && (mTouchReportPointers & (1 << pointerId)) != 0;
    }

    /**
     * Report pointer {@code index} of {@code event} where it is now; a move that stays on the
     * pixel it was last reported at is no news and is not sent. Historical samples are dropped:
     * the program gets the latest position of each event.
     */
    private void reportTouch(int kind, MotionEvent event, int index) {
        int id = event.getPointerId(index);
        MousePoint at = pointAt(event.getX(index), event.getY(index), mMousePointScratch);
        if (kind == TerminalEmulator.TOUCH_MOVE && at.pixelX == mTouchReportLastX[id]
            && at.pixelY == mTouchReportLastY[id]) return;
        mTouchReportLastX[id] = at.pixelX;
        mTouchReportLastY[id] = at.pixelY;
        mEmulator.sendTouchEvent(kind, id, at.pixelX, at.pixelY, event.getEventTime());
    }

    /** A middle click or the accessibility action: the client pastes, as for every other paste. */
    private void doPaste() {
        if (mEmulator == null || mClient == null) return;
        snapToBottomForInput();
        mClient.onPasteRequest(this);
    }

    @Override
    public boolean showContextMenu() {
        if (mClient != null && mClient.onShowContextMenu(this)) {
            return true;
        }
        return super.showContextMenu();
    }

    @Override
    public boolean showContextMenu(float x, float y) {
        if (mClient != null && mClient.onShowContextMenu(this)) {
            return true;
        }
        return super.showContextMenu(x, y);
    }

    /** Whether a hardware Ctrl+Space is yielded to Android (for keyboard language switching). */
    private boolean isCtrlSpacePassThrough(int keyCode, KeyEvent event) {
        return isCtrlSpacePassThrough(mClient.shouldPassCtrlSpaceToAndroid(), keyCode, event.isCtrlPressed());
    }

    static boolean isCtrlSpacePassThrough(boolean enabled, int keyCode, boolean ctrlPressed) {
        return enabled && keyCode == KeyEvent.KEYCODE_SPACE && ctrlPressed;
    }

    @Override
    public boolean onKeyPreIme(int keyCode, KeyEvent event) {
        if (TERMINAL_VIEW_KEY_LOGGING_ENABLED)
            mClient.logInfo(LOG_TAG, "onKeyPreIme(keyCode=" + keyCode + ", event=" + event + ")");
        if (isCtrlSpacePassThrough(keyCode, event)) {
            return super.onKeyPreIme(keyCode, event);
        }
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            cancelRequestAutoFill();
            if (isSelectingText()) {
                stopTextSelectionMode();
                return true;
            } else if (mClient.shouldBackButtonBeMappedToEscape()) {
                // Intercept back button to treat it as escape:
                switch(event.getAction()) {
                    case KeyEvent.ACTION_DOWN:
                        return onKeyDown(keyCode, event);
                    case KeyEvent.ACTION_UP:
                        return onKeyUp(keyCode, event);
                }
            }
        } else if (mClient.shouldUseCtrlSpaceWorkaround() && keyCode == KeyEvent.KEYCODE_SPACE && event.isCtrlPressed()) {
            /* ctrl+space does not work on some ROMs without this workaround.
               However, this breaks it on devices where it works out of the box. */
            return onKeyDown(keyCode, event);
        }
        return super.onKeyPreIme(keyCode, event);
    }

    @Nullable private String mSelectedTextAtKeyDown;

    /**
     * Key presses in software keyboards will generally NOT trigger this listener, although some
     * may elect to do so in some situations. Do not rely on this to catch software key presses.
     * Gboard calls this when shouldEnforceCharBasedInput() is disabled (InputType.TYPE_NULL) instead
     * of calling commitText(), with deviceId=-1. However, Hacker's Keyboard, OpenBoard, LG Keyboard
     * call commitText().
     *
     * This function may also be called directly without android calling it, like by
     * `TerminalExtraKeys` which generates a KeyEvent manually which uses {@link KeyCharacterMap#VIRTUAL_KEYBOARD}
     * as the device (deviceId=-1), as does Gboard. That would normally use mappings defined in
     * `/system/usr/keychars/Virtual.kcm`. You can run `dumpsys input` to find the `KeyCharacterMapFile`
     * used by virtual keyboard or hardware keyboard. Note that virtual keyboard device is not the
     * same as software keyboard, like Gboard, etc. Its a fake device used for generating events and
     * for testing.
     *
     * We handle shift key in `commitText()` to convert codepoint to uppercase case there with a
     * call to {@link Character#toUpperCase(int)}, but here we instead rely on getUnicodeChar() for
     * conversion of keyCode, for both hardware keyboard shift key (via effectiveMetaState) and
     * `mClient.readShiftKey()`, based on value in kcm files.
     * This may result in different behaviour depending on keyboard and android kcm files set for the
     * InputDevice for the event passed to this function. This will likely be an issue for non-english
     * languages since `Virtual.kcm` in english only by default or at least in AOSP. For both hardware
     * shift key (via effectiveMetaState) and `mClient.readShiftKey()`, `getUnicodeChar()` is used
     * for shift specific behaviour which usually is to uppercase.
     *
     * For fn key on hardware keyboard, android checks kcm files for hardware keyboards, which is
     * `Generic.kcm` by default, unless a vendor specific one is defined. The event passed will have
     * {@link KeyEvent#META_FUNCTION_ON} set. If the kcm file only defines a single character or unicode
     * code point `\\uxxxx`, then only one event is passed with that value. However, if kcm defines
     * a `fallback` key for fn or others, like `key DPAD_UP { ... fn: fallback PAGE_UP }`, then
     * android will first pass an event with original key `DPAD_UP` and {@link KeyEvent#META_FUNCTION_ON}
     * set. But this function will not consume it and android will pass another event with `PAGE_UP`
     * and {@link KeyEvent#META_FUNCTION_ON} not set, which will be consumed.
     *
     * Now there are some other issues as well, firstly ctrl and alt flags are not passed to
     * `getUnicodeChar()`, so modified key values in kcm are not used. Secondly, if the kcm file
     * for other modifiers like shift or fn define a non-alphabet, like { fn: '\u0015' } to act as
     * DPAD_LEFT, the `getUnicodeChar()` will correctly return `21` as the code point but action will
     * not happen because the `handleKeyCode()` function that transforms DPAD_LEFT to `\033[D`
     * escape sequence for the terminal to perform the left action would not be called since its
     * called before `getUnicodeChar()` and terminal will instead get `21 0x15 Negative Acknowledgement`.
     * The solution to such issues is calling `getUnicodeChar()` before the call to `handleKeyCode()`
     * if user has defined a custom kcm file, like done in POC mentioned in #2237. Note that
     * Hacker's Keyboard calls `commitText()` so don't test fn/shift with it for this function.
     * https://github.com/termux/termux-app/pull/2237
     * https://github.com/agnostic-apollo/termux-app/blob/terminal-code-point-custom-mapping/terminal-view/src/main/java/com/termux/view/TerminalView.java
     *
     * Key Character Map (kcm) and Key Layout (kl) files info:
     * https://source.android.com/devices/input/key-character-map-files
     * https://source.android.com/devices/input/key-layout-files
     * https://source.android.com/devices/input/keyboard-devices
     * AOSP kcm and kl files:
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/base/data/keyboards
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/base/packages/InputDevices/res/raw
     *
     * KeyCodes:
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/base/core/java/android/view/KeyEvent.java
     * https://cs.android.com/android/platform/superproject/+/master:frameworks/native/include/android/keycodes.h
     *
     * `dumpsys input`:
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/native/services/inputflinger/reader/EventHub.cpp;l=1917
     *
     * Loading of keymap:
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/native/services/inputflinger/reader/EventHub.cpp;l=1644
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/native/libs/input/Keyboard.cpp;l=41
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/native/libs/input/InputDevice.cpp
     * OVERLAY keymaps for hardware keyboards may be combined as well:
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/native/libs/input/KeyCharacterMap.cpp;l=165
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/native/libs/input/KeyCharacterMap.cpp;l=831
     *
     * Parse kcm file:
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/native/libs/input/KeyCharacterMap.cpp;l=727
     * Parse key value:
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/native/libs/input/KeyCharacterMap.cpp;l=981
     *
     * `KeyEvent.getUnicodeChar()`
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/base/core/java/android/view/KeyEvent.java;l=2716
     * https://cs.android.com/android/platform/superproject/+/master:frameworks/base/core/java/android/view/KeyCharacterMap.java;l=368
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/base/core/jni/android_view_KeyCharacterMap.cpp;l=117
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/native/libs/input/KeyCharacterMap.cpp;l=231
     *
     * Keyboard layouts advertised by applications, like for hardware keyboards via #ACTION_QUERY_KEYBOARD_LAYOUTS
     * Config is stored in `/data/system/input-manager-state.xml`
     * https://github.com/ris58h/custom-keyboard-layout
     * Loading from apps:
     * https://cs.android.com/android/platform/superproject/+/master:frameworks/base/services/core/java/com/android/server/input/InputManagerService.java;l=1221
     * Set:
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/base/core/java/android/hardware/input/InputManager.java;l=89
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/base/core/java/android/hardware/input/InputManager.java;l=543
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:packages/apps/Settings/src/com/android/settings/inputmethod/KeyboardLayoutDialogFragment.java;l=167
     * https://cs.android.com/android/platform/superproject/+/master:frameworks/base/services/core/java/com/android/server/input/InputManagerService.java;l=1385
     * https://cs.android.com/android/platform/superproject/+/master:frameworks/base/services/core/java/com/android/server/input/PersistentDataStore.java
     * Get overlay keyboard layout
     * https://cs.android.com/android/platform/superproject/+/master:frameworks/base/services/core/java/com/android/server/input/InputManagerService.java;l=2158
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/base/services/core/jni/com_android_server_input_InputManagerService.cpp;l=616
     */
    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (TERMINAL_VIEW_KEY_LOGGING_ENABLED)
            mClient.logInfo(LOG_TAG, "onKeyDown(keyCode=" + keyCode + ", isSystem()=" + event.isSystem() + ", event=" + event + ")");
        if (mEmulator == null) {
            // Nothing to type into, but Back still reaches the client, as its release does
            // (onKeyUp): whatever the client puts over this view has to hear the press, or the
            // release arrives alone and is taken for a Back nothing claimed.
            if (keyCode == KeyEvent.KEYCODE_BACK)
                return mClient.onKeyDown(keyCode, event, mTermSession) || super.onKeyDown(keyCode, event);
            // The phone's own keys (the volume rocker, the camera key) go on to the window: a view
            // that keeps them leaves the volume unchangeable wherever it holds the focus.
            if (event.isSystem()) return super.onKeyDown(keyCode, event);
            return true;
        }
        if (isCtrlSpacePassThrough(keyCode, event)) {
            return super.onKeyDown(keyCode, event);
        }
        // A modifier alone leaves the selection up, so a chord (Ctrl+Shift+C) can still copy it;
        // the key that follows ends it, and the client may read what it held during this press.
        boolean clientHandled;
        try {
            if (!KeyEvent.isModifierKey(keyCode)) {
                mSelectedTextAtKeyDown = getSelectedText();
                if (isSelectingText()) stopTextSelectionMode();
            }
            clientHandled = mClient.onKeyDown(keyCode, event, mTermSession);
        } finally {
            // Held only for the client's call: the view keeps no selection text at rest.
            mSelectedTextAtKeyDown = null;
        }
        if (clientHandled) {
            invalidate();
            return true;
        } else if (event.isSystem() && (!mClient.shouldBackButtonBeMappedToEscape() || keyCode != KeyEvent.KEYCODE_BACK)) {
            return super.onKeyDown(keyCode, event);
        } else if (event.getAction() == KeyEvent.ACTION_MULTIPLE && keyCode == KeyEvent.KEYCODE_UNKNOWN) {
            markProgramStatusSeen();
            if (mEmulator.usesLibraryInputEncoders() && event.getCharacters() != null) {
                typeCharactersOnLibrary(event.getCharacters());
                return true;
            }
            mTermSession.write(event.getCharacters());
            return true;
        } else if (keyCode == KeyEvent.KEYCODE_LANGUAGE_SWITCH) {
            return super.onKeyDown(keyCode, event);
        }
        // The Fast engine's keys are encoded by libghostty-vt from the live terminal modes, after
        // every client hook above has had its say, so app shortcuts win on both engines. Standard
        // goes on to the Java encoders below, unchanged.
        if (mEmulator.usesLibraryInputEncoders()) {
            Boolean handled = onKeyDownOnLibrary(keyCode, event);
            if (handled != null)
                return handled;
        }
        // The kitty keyboard protocol, when the program on this session asked for it. It runs after the
        // client's own bindings so app shortcuts keep winning, and before the legacy encoders so that
        // the program gets the unambiguous form it requested.
        if (handleKittyKeyEvent(keyCode, event, event.getRepeatCount() > 0 ? KittyKeyEncoder.EVENT_REPEAT : KittyKeyEncoder.EVENT_PRESS))
            return true;
        final int metaState = event.getMetaState();
        final boolean controlDown = event.isCtrlPressed() || mClient.readControlKey();
        final boolean leftAltDown = (metaState & KeyEvent.META_ALT_LEFT_ON) != 0 || mClient.readAltKey();
        final boolean shiftDown = event.isShiftPressed() || mClient.readShiftKey();
        final boolean rightAltDownFromEvent = (metaState & KeyEvent.META_ALT_RIGHT_ON) != 0;
        int keyMod = 0;
        if (controlDown)
            keyMod |= KeyHandler.KEYMOD_CTRL;
        if (event.isAltPressed() || leftAltDown)
            keyMod |= KeyHandler.KEYMOD_ALT;
        if (shiftDown)
            keyMod |= KeyHandler.KEYMOD_SHIFT;
        if (event.isNumLockOn())
            keyMod |= KeyHandler.KEYMOD_NUM_LOCK;
        // https://github.com/termux/termux-app/issues/731
        if (!event.isFunctionPressed() && handleKeyCode(keyCode, keyMod)) {
            if (TERMINAL_VIEW_KEY_LOGGING_ENABLED)
                mClient.logInfo(LOG_TAG, "handleKeyCode() took key event");
            return true;
        }
        // Clear Ctrl since we handle that ourselves:
        int bitsToClear = KeyEvent.META_CTRL_MASK;
        if (rightAltDownFromEvent) {
            // Let right Alt/Alt Gr be used to compose characters.
        } else {
            // Use left alt to send to terminal (e.g. Left Alt+B to jump back a word), so remove:
            bitsToClear |= KeyEvent.META_ALT_ON | KeyEvent.META_ALT_LEFT_ON;
        }
        int effectiveMetaState = event.getMetaState() & ~bitsToClear;
        if (shiftDown)
            effectiveMetaState |= KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON;
        if (mClient.readFnKey())
            effectiveMetaState |= KeyEvent.META_FUNCTION_ON;
        int result = event.getUnicodeChar(effectiveMetaState);
        if (TERMINAL_VIEW_KEY_LOGGING_ENABLED)
            mClient.logInfo(LOG_TAG, "KeyEvent#getUnicodeChar(" + effectiveMetaState + ") returned: " + result);
        if (result == 0) {
            return false;
        }
        int oldCombiningAccent = mCombiningAccent;
        if ((result & KeyCharacterMap.COMBINING_ACCENT) != 0) {
            // If entered combining accent previously, write it out:
            if (mCombiningAccent != 0)
                inputCodePoint(event.getDeviceId(), mCombiningAccent, controlDown, leftAltDown);
            mCombiningAccent = result & KeyCharacterMap.COMBINING_ACCENT_MASK;
        } else {
            if (mCombiningAccent != 0) {
                int combinedChar = KeyCharacterMap.getDeadChar(mCombiningAccent, result);
                if (combinedChar > 0)
                    result = combinedChar;
                mCombiningAccent = 0;
            }
            inputCodePoint(event.getDeviceId(), result, controlDown, leftAltDown);
        }
        if (mCombiningAccent != oldCombiningAccent)
            invalidate();
        return true;
    }

    /** {@code cp} as the library takes key text: nothing for 0, a C0 control or DEL. */
    private static int libraryCodePoint(int cp) {
        return cp < 0x20 || cp == 0x7f ? 0 : cp;
    }

    private static String libraryText(int cp) {
        cp = libraryCodePoint(cp);
        return cp == 0 ? "" : new String(Character.toChars(cp));
    }

    /**
     * One key event through the library encoder of the Fast engine, with what a key written to the
     * session does around it.
     *
     * @return the bytes written, 0 when the library had nothing to send, -1 when this is not the
     *         library path (or the library failed) and the Java encoders should have the key
     */
    private int sendKeyToLibrary(int key, int action, int mods, int consumedMods, int unshifted, String text,
                                 boolean composing) {
        TerminalEmulator emulator = mEmulator;
        if (emulator == null)
            return -1;
        int written = emulator.sendLibraryKey(key, action, mods, consumedMods, unshifted, text, composing);
        if (written > 0) {
            emulator.setCursorBlinkState(true);
            if (action != GhosttyKeys.ACTION_RELEASE)
                snapToBottomForInput();
            markProgramStatusSeen();
            if (mKeyInputProbe != null)
                probeKeyBytes("library", "key=" + key + " action=" + action + " mods=" + mods + " text=" + text
                    + " -> " + written + " bytes");
        }
        return written;
    }

    /**
     * A physical key on the Fast engine: modifiers, the text the layout makes of it and the dead-key
     * state go to the library, which encodes them for the program's modes.
     *
     * @return whether the key was taken, or null when the library path is not in use and the Java
     *         encoders should go on
     */
    private Boolean onKeyDownOnLibrary(int keyCode, KeyEvent event) {
        final int metaState = event.getMetaState();
        // Each sticky modifier of the extra keys is consumed by being read, so each is read once.
        final boolean ctrl = event.isCtrlPressed() || mClient.readControlKey();
        final boolean alt = event.isAltPressed() || mClient.readAltKey();
        final boolean shift = event.isShiftPressed() || mClient.readShiftKey();
        final boolean fn = mClient.readFnKey();
        final boolean rightAlt = (metaState & KeyEvent.META_ALT_RIGHT_ON) != 0;
        // Shift+Page Up/Down scroll the scrollback instead of typing, as on the Java path, where a
        // program that asked for the kitty protocol gets the key instead.
        mEmulator.setCursorBlinkState(true);
        if (mEmulator.getKeyboardFlags() == 0 && !event.isFunctionPressed()
                && handleKeyCodeAction(keyCode, shift ? KeyHandler.KEYMOD_SHIFT : 0))
            return true;
        int key = keyCode == KeyEvent.KEYCODE_BACK ? GhosttyKeys.KEY_ESCAPE : GhosttyKeys.fromAndroidKeyCode(keyCode);
        int mods = GhosttyKeys.fromAndroidMetaState(metaState);
        if (ctrl)
            mods |= GhosttyKeys.MOD_CTRL;
        if (alt)
            mods |= GhosttyKeys.MOD_ALT;
        if (shift)
            mods |= GhosttyKeys.MOD_SHIFT;
        final int unshifted = libraryCodePoint(event.getUnicodeChar(0) & KeyCharacterMap.COMBINING_ACCENT_MASK);
        // The text as the Java path builds it: Ctrl is the library's to apply, left Alt is a modifier,
        // right Alt (Alt Gr) composes characters.
        int bitsToClear = KeyEvent.META_CTRL_MASK;
        if (!rightAlt)
            bitsToClear |= KeyEvent.META_ALT_ON | KeyEvent.META_ALT_LEFT_ON;
        int effectiveMetaState = metaState & ~bitsToClear;
        if (shift)
            effectiveMetaState |= KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON;
        if (fn)
            effectiveMetaState |= KeyEvent.META_FUNCTION_ON;
        final int result = event.getUnicodeChar(effectiveMetaState);
        if (TERMINAL_VIEW_KEY_LOGGING_ENABLED)
            mClient.logInfo(LOG_TAG, "KeyEvent#getUnicodeChar(" + effectiveMetaState + ") returned: " + result);
        // Fn plus a key the layout gives no character: Android sends the key's fallback instead.
        if (event.isFunctionPressed() && result == 0)
            return false;
        final int action = event.getRepeatCount() > 0 ? GhosttyKeys.ACTION_REPEAT : GhosttyKeys.ACTION_PRESS;
        int oldCombiningAccent = mCombiningAccent;
        int text = result;
        boolean composing = false;
        if ((result & KeyCharacterMap.COMBINING_ACCENT) != 0) {
            // A dead key: the program is told it is composing, and the accent waits for the next key.
            if (mCombiningAccent != 0)
                inputCodePoint(event.getDeviceId(), mCombiningAccent, ctrl, (metaState & KeyEvent.META_ALT_LEFT_ON) != 0);
            mCombiningAccent = result & KeyCharacterMap.COMBINING_ACCENT_MASK;
            composing = true;
            text = 0;
        } else if (mCombiningAccent != 0) {
            int combinedChar = KeyCharacterMap.getDeadChar(mCombiningAccent, result);
            if (combinedChar > 0)
                text = combinedChar;
            mCombiningAccent = 0;
        }
        if (mCombiningAccent != oldCombiningAccent)
            invalidate();
        final int typed = libraryCodePoint(text);
        if (!composing && key == GhosttyKeys.KEY_UNIDENTIFIED && typed == 0)
            return false;
        int consumed = 0;
        if (shift && typed != unshifted)
            consumed |= GhosttyKeys.MOD_SHIFT;
        if (rightAlt && !composing) {
            int withoutAlt = libraryCodePoint(event.getUnicodeChar(effectiveMetaState
                & ~(KeyEvent.META_ALT_ON | KeyEvent.META_ALT_LEFT_ON | KeyEvent.META_ALT_RIGHT_ON)));
            if (withoutAlt != typed)
                consumed |= GhosttyKeys.MOD_ALT | GhosttyKeys.MOD_ALT_SIDE;
        }
        int written = sendKeyToLibrary(key, action, mods, consumed, unshifted, composing ? "" : libraryText(typed), composing);
        if (written < 0 && !composing)
            return null;
        return true;
    }

    /** Raw characters (ACTION_MULTIPLE) typed one by one on the Fast engine, as IME text is. */
    private void typeCharactersOnLibrary(String characters) {
        for (int i = 0; i < characters.length(); ) {
            int cp = characters.codePointAt(i);
            i += Character.charCount(cp);
            inputCodePoint(KEY_EVENT_SOURCE_SOFT_KEYBOARD, cp == '\n' ? '\r' : cp, false, false);
        }
    }

    /**
     * One code point (from the soft or in-app keyboard, an extra key or IME text) as a key event for the
     * library: the US-layout key that types it, Shift when the layout needs it, Ctrl and Alt as given.
     * Enter, Tab, Escape and Backspace arrive as their control characters and are the keys, with no text;
     * the other controls are Ctrl plus the character that makes them.
     *
     * @return whether the library took it
     */
    private boolean inputCodePointOnLibrary(int codePoint, boolean ctrl, boolean alt) {
        int mods = (ctrl ? GhosttyKeys.MOD_CTRL : 0) | (alt ? GhosttyKeys.MOD_ALT : 0);
        int key;
        switch (codePoint) {
            case 13:
            case 10:
                key = GhosttyKeys.KEY_ENTER;
                break;
            case 9:
                key = GhosttyKeys.KEY_TAB;
                break;
            case 27:
                key = GhosttyKeys.KEY_ESCAPE;
                break;
            case 127:
            case 8:
                key = GhosttyKeys.KEY_BACKSPACE;
                break;
            default:
                key = GhosttyKeys.KEY_UNIDENTIFIED;
        }
        if (key != GhosttyKeys.KEY_UNIDENTIFIED)
            return sendKeyToLibrary(key, GhosttyKeys.ACTION_PRESS, mods, 0, 0, "", false) >= 0;
        int cp = codePoint;
        if (cp == 0) {
            cp = ' ';
            mods |= GhosttyKeys.MOD_CTRL;
        } else if (cp >= 1 && cp <= 26) {
            cp += 96;
            mods |= GhosttyKeys.MOD_CTRL;
        } else if (cp >= 28 && cp <= 31) {
            cp = "\\]^_".charAt(cp - 28);
            mods |= GhosttyKeys.MOD_CTRL;
        } else if (!Character.isValidCodePoint(cp) || (cp >= 0xD800 && cp <= 0xDFFF)) {
            return false;
        }
        int consumed = 0;
        if (GhosttyKeys.shiftForCodePoint(cp)) {
            mods |= GhosttyKeys.MOD_SHIFT;
            consumed = GhosttyKeys.MOD_SHIFT;
        }
        return sendKeyToLibrary(GhosttyKeys.keyForCodePoint(cp), GhosttyKeys.ACTION_PRESS, mods, consumed,
            GhosttyKeys.unshiftedForCodePoint(cp), libraryText(cp), false) >= 0;
    }

    public void inputCodePoint(int eventSource, int codePoint, boolean controlDownFromEvent, boolean leftAltDownFromEvent) {
        if (TERMINAL_VIEW_KEY_LOGGING_ENABLED) {
            mClient.logInfo(LOG_TAG, "inputCodePoint(eventSource=" + eventSource + ", codePoint=" + codePoint + ", controlDownFromEvent=" + controlDownFromEvent + ", leftAltDownFromEvent=" + leftAltDownFromEvent + ")");
        }
        if (mTermSession == null)
            return;
        // A key typed while text is selected ends the selection, as a hardware key does in
        // onKeyDown: the in-app keyboard reaches this entry directly, and a selection it left
        // standing kept pinning the screen to the selected rows while the shell went on printing,
        // so the typed keys landed but nothing new showed until something resized the view.
        if (isSelectingText())
            stopTextSelectionMode();
        // Ensure cursor is shown when a key is pressed down like long hold on (arrow) keys
        if (mEmulator != null)
            mEmulator.setCursorBlinkState(true);
        final boolean controlDown = controlDownFromEvent || mClient.readControlKey();
        final boolean altDown = leftAltDownFromEvent || mClient.readAltKey();
        if (mClient.onCodePoint(codePoint, controlDown, mTermSession))
            return;
        final boolean library = mEmulator != null && mEmulator.usesLibraryInputEncoders();
        // On the Fast engine Ctrl travels as a modifier of the key; the library makes the control character.
        if (controlDown && !library) {
            if (codePoint >= 'a' && codePoint <= 'z') {
                codePoint = codePoint - 'a' + 1;
            } else if (codePoint >= 'A' && codePoint <= 'Z') {
                codePoint = codePoint - 'A' + 1;
            } else if (codePoint == ' ' || codePoint == '2') {
                codePoint = 0;
            } else if (codePoint == '[' || codePoint == '3') {
                // ^[ (Esc)
                codePoint = 27;
            } else if (codePoint == '\\' || codePoint == '4') {
                codePoint = 28;
            } else if (codePoint == ']' || codePoint == '5') {
                codePoint = 29;
            } else if (codePoint == '^' || codePoint == '6') {
                // control-^
                codePoint = 30;
            } else if (codePoint == '_' || codePoint == '7' || codePoint == '/') {
                // "Ctrl-/ sends 0x1f which is equivalent of Ctrl-_ since the days of VT102"
                // - http://apple.stackexchange.com/questions/24261/how-do-i-send-c-that-is-control-slash-to-the-terminal
                codePoint = 31;
            } else if (codePoint == '8') {
                // DEL
                codePoint = 127;
            }
        }
        if (codePoint > -1) {
            // If not virtual or soft keyboard.
            if (eventSource > KEY_EVENT_SOURCE_SOFT_KEYBOARD) {
                // Work around bluetooth keyboards sending funny unicode characters instead
                // of the more normal ones from ASCII that terminal programs expect - the
                // desire to input the original characters should be low.
                switch(codePoint) {
                    case // SMALL TILDE.
                    0x02DC:
                        // TILDE (~).
                        codePoint = 0x007E;
                        break;
                    case // MODIFIER LETTER GRAVE ACCENT.
                    0x02CB:
                        // GRAVE ACCENT (`).
                        codePoint = 0x0060;
                        break;
                    case // MODIFIER LETTER CIRCUMFLEX ACCENT.
                    0x02C6:
                        // CIRCUMFLEX ACCENT (^).
                        codePoint = 0x005E;
                        break;
                }
            }
            if (library && inputCodePointOnLibrary(codePoint, controlDown, altDown))
                return;
            snapToBottomForInput();
            markProgramStatusSeen();
            // If left alt, send escape before the code point to make e.g. Alt+B and Alt+F work in readline:
            mTermSession.writeCodePoint(altDown, codePoint);
            if (mKeyInputProbe != null) {
                probeKeyBytes("text", (altDown ? "\033" : "") + new String(Character.toChars(codePoint)));
            }
        }
    }

    /**
     * Input the specified keyCode if applicable and return if the input was consumed.
     */
    public boolean handleKeyCode(int keyCode, int keyMod) {
        // Ensure cursor is shown when a key is pressed down like long hold on (arrow) keys
        if (mEmulator != null)
            mEmulator.setCursorBlinkState(true);
        if (handleKeyCodeAction(keyCode, keyMod))
            return true;
        if (mEmulator != null && mEmulator.usesLibraryInputEncoders()) {
            int key = GhosttyKeys.fromAndroidKeyCode(keyCode);
            if (key == GhosttyKeys.KEY_UNIDENTIFIED)
                return false;
            int mods = 0;
            if ((keyMod & KeyHandler.KEYMOD_CTRL) != 0)
                mods |= GhosttyKeys.MOD_CTRL;
            if ((keyMod & KeyHandler.KEYMOD_ALT) != 0)
                mods |= GhosttyKeys.MOD_ALT;
            if ((keyMod & KeyHandler.KEYMOD_SHIFT) != 0)
                mods |= GhosttyKeys.MOD_SHIFT;
            if ((keyMod & KeyHandler.KEYMOD_NUM_LOCK) != 0)
                mods |= GhosttyKeys.MOD_NUM_LOCK;
            if (sendKeyToLibrary(key, GhosttyKeys.ACTION_PRESS, mods, 0, 0, "", false) >= 0)
                return true;
        }
        TerminalEmulator term = mTermSession.getEmulator();
        String code = KeyHandler.getCode(keyCode, keyMod, term.isCursorKeysApplicationMode(), term.isKeypadApplicationMode());
        if (code == null)
            return false;
        snapToBottomForInput();
        markProgramStatusSeen();
        mTermSession.write(code);
        probeKeyBytes("keyhandler", code);
        return true;
    }

    public boolean handleKeyCodeAction(int keyCode, int keyMod) {
        boolean shiftDown = (keyMod & KeyHandler.KEYMOD_SHIFT) != 0;
        switch(keyCode) {
            case KeyEvent.KEYCODE_PAGE_UP:
            case KeyEvent.KEYCODE_PAGE_DOWN:
                // shift+page_up and shift+page_down should scroll scrollback history instead of
                // scrolling command history or changing pages
                if (shiftDown) {
                    long time = SystemClock.uptimeMillis();
                    MotionEvent motionEvent = MotionEvent.obtain(time, time, MotionEvent.ACTION_DOWN, 0, 0, 0);
                    doScroll(motionEvent, keyCode == KeyEvent.KEYCODE_PAGE_UP ? -mEmulator.mRows : mEmulator.mRows);
                    motionEvent.recycle();
                    return true;
                }
        }
        return false;
    }

    /**
     * Called when a key is released in the view.
     *
     * @param keyCode The keycode of the key which was released.
     * @param event   A {@link KeyEvent} describing the event.
     * @return Whether the event was handled.
     */
    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (TERMINAL_VIEW_KEY_LOGGING_ENABLED)
            mClient.logInfo(LOG_TAG, "onKeyUp(keyCode=" + keyCode + ", event=" + event + ")");
        // Back's release reaches the client with no emulator too, as its press does: an overlay
        // that claimed the press swallows the release there.
        if (mEmulator == null && keyCode != KeyEvent.KEYCODE_BACK)
            return event.isSystem() ? super.onKeyUp(keyCode, event) : true;
        if (isCtrlSpacePassThrough(keyCode, event)) {
            return super.onKeyUp(keyCode, event);
        }
        if (mClient.onKeyUp(keyCode, event)) {
            invalidate();
            return true;
        } else if (event.isSystem()) {
            // Let system key events through.
            return super.onKeyUp(keyCode, event);
        }
        if (mEmulator != null && mEmulator.usesLibraryInputEncoders()) {
            // Sticky modifiers were read by the press; a release carries the keyboard's own.
            int key = keyCode == KeyEvent.KEYCODE_BACK ? GhosttyKeys.KEY_ESCAPE : GhosttyKeys.fromAndroidKeyCode(keyCode);
            if (key == GhosttyKeys.KEY_UNIDENTIFIED)
                return true;
            int unshifted = libraryCodePoint(event.getUnicodeChar(0) & KeyCharacterMap.COMBINING_ACCENT_MASK);
            if (sendKeyToLibrary(key, GhosttyKeys.ACTION_RELEASE, GhosttyKeys.fromAndroidMetaState(event.getMetaState()),
                    0, unshifted, "", false) >= 0)
                return true;
        }
        // Only the kitty keyboard protocol has any use for a release event; legacy encoding has none.
        handleKittyKeyEvent(keyCode, event, KittyKeyEncoder.EVENT_RELEASE);
        return true;
    }

    /**
     * Encode a key event with the kitty keyboard protocol, if the program on this session has turned it
     * on for the current screen.
     *
     * @return true when the event was dealt with, either by writing bytes or by deliberately producing
     *         none. False means the caller should carry on with legacy encoding.
     */
    private boolean handleKittyKeyEvent(int keyCode, KeyEvent event, int eventType) {
        if (mEmulator == null || mTermSession == null)
            return false;
        final int flags = mEmulator.getKeyboardFlags();
        if (flags == 0)
            return false;
        int unshifted = event.getUnicodeChar(0);
        if ((unshifted & KeyCharacterMap.COMBINING_ACCENT) != 0) {
            // A dead key. Composition happens in the legacy path, which owns mCombiningAccent.
            return false;
        }
        int modifiers = 0;
        if (event.isCtrlPressed() || mClient.readControlKey())
            modifiers |= KittyKeyEncoder.MOD_CTRL;
        if (event.isAltPressed() || mClient.readAltKey())
            modifiers |= KittyKeyEncoder.MOD_ALT;
        if (event.isShiftPressed() || mClient.readShiftKey())
            modifiers |= KittyKeyEncoder.MOD_SHIFT;
        // Android's META is the Windows/Command key, which the protocol calls super.
        if (event.isMetaPressed())
            modifiers |= KittyKeyEncoder.MOD_SUPER;
        if (event.isCapsLockOn())
            modifiers |= KittyKeyEncoder.MOD_CAPS_LOCK;
        if (event.isNumLockOn())
            modifiers |= KittyKeyEncoder.MOD_NUM_LOCK;
        int shifted = event.getUnicodeChar(KeyEvent.META_SHIFT_ON) & ~KeyCharacterMap.COMBINING_ACCENT;
        int text = event.getUnicodeChar(event.getMetaState() & ~KeyEvent.META_CTRL_MASK) & ~KeyCharacterMap.COMBINING_ACCENT;
        String encoded = KittyKeyEncoder.encode(keyCode, unshifted, shifted, text, modifiers, eventType, flags);
        if (encoded == null)
            return false;
        if (!encoded.isEmpty()) {
            if (TERMINAL_VIEW_KEY_LOGGING_ENABLED)
                mClient.logInfo(LOG_TAG, "kitty keyboard flags=" + flags + " sent " + encoded.substring(1));
            mEmulator.setCursorBlinkState(true);
            markProgramStatusSeen();
            mTermSession.write(encoded);
            probeKeyBytes("kitty", encoded);
        }
        return true;
    }

    /**
     * This is called during layout when the size of this view has changed. If you were just added to the view
     * hierarchy, you're called with the old values of 0.
     */
    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        android.os.Trace.beginSection("Terminal.sizeChanged");
        try {
            onSizeChangedImpl(w, h, oldw, oldh);
        } finally {
            android.os.Trace.endSection();
        }
    }

    private void onSizeChangedImpl(int w, int h, int oldw, int oldh) {
        if (mTerminalSizeUpdatesPaused) {
            // Held (ADR 0019): the grid is what it was, so its recording stays good and this
            // redraw does not count as new content; the resize that ends the hold retires it.
            holdGridAtTop(oldh > 0 ? oldh : h);
            if (mTravelLands) placeLanded(h);
            mTerminalSizeUpdatePending = true;
            invalidateGeometryOnly();
        } else {
            retireScrollCache();
            updateSize(false, "layout");
        }
    }

    /** Redraw for a change of this view's frame alone; see {@link #invalidateScrollPosition}. */
    private void invalidateGeometryOnly() {
        mScrollPositionInvalidate = true;
        try {
            invalidate();
        } finally {
            mScrollPositionInvalidate = false;
        }
    }

    /**
     * Check if the terminal size in rows and columns should be updated.
     */
    public void updateSize() {
        updateSize(false, "direct");
    }

    /**
     * @param cause what asked for this size, for the {@link #GEOMETRY_LOG_TAG} line written when
     *              the session is actually resized: {@code layout}, {@code attach}, {@code direct}
     *              (a caller's own re-measure), or the cause a paused span was resumed with
     */
    private void updateSize(boolean allowZeroHeight, @NonNull String cause) {
        if (mTerminalSizeUpdatesPaused) {
            takeRunningGrid();
            holdGridAtTop(getHeight());
            if (mTravelLands) placeLanded(getHeight());
            mTerminalSizeUpdatePending = true;
            invalidateGeometryOnly();
            return;
        }
        if (mHeldGridSlackPx >= 0) {
            mHeldGridSlackPx = -1;
            // The held grid's recording ends with the hold: never replayed across a real resize.
            retireScrollCache();
            invalidate();
        }
        // A travel ends on the resize it was drawn toward, whether or not the grid moves: a slide
        // that sprang back finds the grid already fitting and the displacement already zero.
        boolean travelling = mTravelActive;
        boolean reflowed = false;
        if (mSizeUpdateObserver != null) mSizeUpdateObserver.onUpdateSize(this);
        int viewWidth = getWidth();
        int viewHeight = getHeight();
        // mRenderer may be null if the view is laid out before its font/text size is set
        // (e.g. a split pane made visible before setTextSize()). Nothing to size yet.
        // A settled host takeover may intentionally leave the pane at zero height. It still owes
        // the PTY its single final (minimum-row) size; ordinary pre-layout zeroes remain ignored.
        if (viewWidth == 0 || (viewHeight == 0 && !allowZeroHeight)
            || mTermSession == null || mRenderer == null) {
            if (travelling) endTravelDisplacement(false);
            return;
        }
        // Set to 80 and 24 if you want to enable vttest.
        int newColumns = Math.max(4, (int) (viewWidth / mRenderer.mFontWidth));
        int newRows = rowsFor(gridHeightPx(viewHeight), mTextTopInsetPx, mRenderer.mFontLineSpacingAndAscent,
            mRenderer.mFontLineSpacing);
        if (mEmulator == null || (newColumns != mEmulator.mColumns || newRows != mEmulator.mRows)) {
            reflowed = true;
            logSessionResize(newColumns, newRows, cause);
            boolean follows = mEmulator != null && followsOutput();
            android.os.Trace.beginSection("Terminal.updateSize");
            try {
                mTermSession.updateSize(newColumns, newRows, (int) mRenderer.getFontWidth(),
                    mRenderer.getFontLineSpacing());
                mEmulator = mTermSession.getEmulator();
                updateKittyAnimationVisibility();
                mClient.onEmulatorSet();
                // A session that just came into a focused view is told so (DECSET 1004).
                reportFocus();
                // Update mTerminalCursorBlinkerRunnable inner class mEmulator on session change
                if (mTerminalCursorBlinkerRunnable != null)
                    mTerminalCursorBlinkerRunnable.setEmulator(mEmulator);
                // Behind the bottom inset the last lines stay there; anywhere else the resize goes to the last line.
                mTopRow = follows && mEmulator != null
                    ? Math.max(mTopRow, -mEmulator.getContent().historyRows()) : 0;
                mFindLiftRows = mFindOverlay == null ? 0 : cursorLiftRows();
                clearScrollOffset();
                scrollTo(0, 0);
                // Reflow moved every cell, so the remembered cursor cell no longer means anything.
                notifyCursorTrailSnap();
                invalidate();
            } finally {
                android.os.Trace.endSection();
            }
        }
        if (travelling) endTravelDisplacement(reflowed);
    }

    /**
     * A view given a session that runs already, while sizes are held: it shows the session's grid
     * as it stands, and only the resize waits. Without it a pane that came back into view stood
     * empty until the hold ended.
     */
    private void takeRunningGrid() {
        if (mEmulator != null || mTermSession == null || mRenderer == null) return;
        TerminalEmulator running = mTermSession.getEmulator();
        if (running == null) return;
        mEmulator = running;
        updateKittyAnimationVisibility();
        mClient.onEmulatorSet();
        reportFocus();
        if (mTerminalCursorBlinkerRunnable != null) mTerminalCursorBlinkerRunnable.setEmulator(running);
        mTopRow = 0;
        clearScrollOffset();
    }

    /**
     * Tag of the one line written per PTY resize, kept for confirming on a device which path a
     * resize came through: {@code adb logcat -s TermGeom}.
     */
    public static final String GEOMETRY_LOG_TAG = "TermGeom";

    /** The cause a resume carries when a return hold covered the paused span it ends. */
    public static final String CAUSE_RETURN_HOLD = "return-hold";

    /**
     * Where the motion log hears about resizes and reflow frosts: installed by the app, null in
     * other hosts. Callers read {@link #sMotionLogEnabled} first, so a build with the log off
     * builds no line.
     */
    public interface MotionSink {
        void log(String event, String kv);
    }

    private static volatile MotionSink sMotionSink;

    /**
     * Where a pane's size changes and draws are reported for the crossing counters: installed by
     * the app while the motion log is on, null otherwise. Passes only values already at hand.
     */
    public interface CrossingProbe {
        void onResize(String pane, String from, String to, String cause);

        void onDraw(String pane, long durationNanos);
    }

    private static volatile CrossingProbe sCrossingProbe;

    public static void setCrossingProbe(@Nullable CrossingProbe probe) {
        sCrossingProbe = probe;
    }
    /** True while the motion log is on; the app keeps it in step with its switch. */
    public static volatile boolean sMotionLogEnabled;

    public static void setMotionSink(@Nullable MotionSink sink) {
        sMotionSink = sink;
    }

    private static void motionLog(String event, String kv) {
        MotionSink sink = sMotionSink;
        if (sink != null) sink.log(event, kv);
    }

    private void logSessionResize(int newColumns, int newRows,
                                  @NonNull String cause) {
        // The session's emulator, not this view's: a freshly attached session already has a size.
        TerminalEmulator prior = mTermSession.getEmulator();
        String from = prior == null ? "none" : prior.mColumns + "x" + prior.mRows;
        android.util.Log.d(GEOMETRY_LOG_TAG, "resize " + from + " -> " + newColumns + "x" + newRows
            + " cause=" + cause
            + " returnHold=" + CAUSE_RETURN_HOLD.equals(cause));
        if (sMotionLogEnabled) {
            motionLog("pty-resize", "from=" + from + " to=" + newColumns + "x" + newRows
                + " cause=" + cause + " returnHold=" + CAUSE_RETURN_HOLD.equals(cause));
            CrossingProbe probe = sCrossingProbe;
            if (probe != null) probe.onResize(mTermSession.mHandle, from,
                newColumns + "x" + newRows, cause);
        }
    }

    // ---- The place slide's travel (see mTravelActive) ------------------------------------------

    /**
     * Begin drawing the grid from where it stands now, ahead of the slide's first layout. Idempotent
     * while a travel runs; {@link #setTravelDisplacement} begins one itself when none has.
     */
    public void beginTravelDisplacement() {
        mTravelLands = false;
        if (mTravelActive) return;
        mTravelActive = true;
        mTravelAnchorOffsetPx = getVerticalContentOffset();
        mTravelAnchorHeightPx = getHeight();
        mTravelDisplacementPx = 0f;
        mTravelRevealRows = 0;
        mTravelHeadroomChangePx = 0f;
        mTravelProgress = 0f;
        mFrostOnTravelReflow = false;
        mTravelFrostHeld = false;
    }

    /**
     * One frame of the slide: the grid is drawn {@code progress} of the way to where a resize from
     * the height the travel began at to that plus {@code futureHeightDeltaPx} will put its rows,
     * centred as the settle's layout will draw it, with the buffer's bottom-anchored shift on top
     * ({@link #predictResizeDisplacementPx}). The transcript that resize will pull in above the
     * rows is drawn above them already ({@link #mTravelRevealRows}), so a growing view fills with
     * the lines it will show instead of opening empty until the settle.
     * The cursor trail snaps to the rows rather than smearing along a whole slide.
     */
    public void setTravelDisplacement(int futureHeightDeltaPx, float progress) {
        beginTravelDisplacement();
        int toHeightPx = mTravelAnchorHeightPx + futureHeightDeltaPx;
        float target = predictResizeDisplacementPx(mTravelAnchorHeightPx, toHeightPx);
        float clamped = Math.max(0f, Math.min(1f, progress));
        float displacement = target * clamped;
        int revealRows = Math.max(0, predictResizeRowShift(toHeightPx));
        float headroomChange = predictResizeHeadroomChangePx(mTravelAnchorHeightPx, toHeightPx);
        mTravelProgress = clamped;
        if (displacement == mTravelDisplacementPx && revealRows == mTravelRevealRows
            && headroomChange == mTravelHeadroomChangePx) return;
        mTravelDisplacementPx = displacement;
        mTravelRevealRows = revealRows;
        mTravelHeadroomChangePx = headroomChange;
        notifyCursorTrailSnap();
        invalidate();
    }

    /** The view is laid out where it stays, under a grid still held: see {@link #landHeldGrid}. */
    private boolean mTravelLands;

    /**
     * This view gets the size it stays at while its grid is held: from that layout to the resize
     * that ends the hold the rows are drawn where the resize puts them, not where the held grid
     * stands. Nothing with no hold: the layout resizes the grid itself.
     */
    public void landHeldGrid() {
        if (!mTerminalSizeUpdatesPaused) return;
        endTravelDisplacement(false);
        beginTravelDisplacement();
        mTravelLands = true;
    }

    /** {@link #landHeldGrid}, laid out {@code heightPx} tall. */
    private void placeLanded(int heightPx) {
        if (!canPredictResize(heightPx, heightPx)) return;
        int rows = rowsForHeight(heightPx);
        // Scrolled back the rows stay, as rowsMovePx has it: the resize goes to the last line.
        int shift = !followsOutput() ? 0 : mEmulator.predictRowsOnlyResizeShift(rows);
        // From the held grid's own place, whatever inset and slack it kept.
        mTravelAnchorOffsetPx = getVerticalContentOffset();
        mTravelHeadroomChangePx = verticalContentOffsetPx(gridHeightPx(heightPx), mTextTopInsetPx,
            rows * mRenderer.mFontLineSpacing + mRenderer.mFontLineSpacingAndAscent) - mTravelAnchorOffsetPx;
        mTravelDisplacementPx = mTravelHeadroomChangePx + shift * (float) mRenderer.mFontLineSpacing;
        mTravelRevealRows = Math.max(0, shift);
        mTravelProgress = 1f;
        notifyCursorTrailSnap();
    }

    /** Ends a travel that comes to nothing: the rows stand where the grid has them, held or not. */
    public void dropTravelDisplacement() {
        endTravelDisplacement(false);
    }

    /**
     * How far down {@link #setTravelDisplacement} puts the grid by the end of that change of height.
     * A caller that moves this whole view along the way holds the grid at one end of it instead, so
     * nothing is drawn again until the travel lands.
     */
    public float travelDisplacementFor(int futureHeightDeltaPx) {
        if (!mTravelActive) return 0f;
        return predictResizeDisplacementPx(mTravelAnchorHeightPx, mTravelAnchorHeightPx + futureHeightDeltaPx);
    }

    /**
     * Whether the settle's resize can be drawn ahead of it: on the normal screen the rows land
     * where {@link TerminalEmulator#predictRowsOnlyResizeShift} says. The alternate screen's
     * full-screen program repaints itself after the resize, so nothing drawn early is what it
     * will show; that travel is better frosted throughout ({@link #holdTravelFrost}).
     */
    public boolean canPlaceTravelRows() {
        return mEmulator != null && !mEmulator.isAlternateBufferActive();
    }

    /**
     * Frosts the grid for the rest of this travel: the blur comes in over
     * {@link #TRAVEL_FROST_IN_MS} and stays until the travel ends, reflowed or sprung back, when
     * it thaws as a reflow's frost does. For rows the travel cannot place
     * ({@link #canPlaceTravelRows}); nothing outside a travel, and nothing below API 31. The
     * caller gates it on motion the way it gates the settle's frost.
     */
    public void holdTravelFrost() {
        if (!mTravelActive || mTravelFrostHeld) return;
        mTravelFrostHeld = true;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            animateReflowFrost(1f, TRAVEL_FROST_IN_MS);
    }

    /** Whether this travel is frosted throughout; see {@link #holdTravelFrost}. */
    boolean isTravelFrostHeld() {
        return mTravelActive && mTravelFrostHeld;
    }

    /**
     * The slide landed. A resize that is paused or pending ends the travel itself as it lands
     * ({@link #updateSize}), so the rows keep their place across the frames between the settle's
     * layout and the resize it posts; with none owed the travel ends now.
     *
     * @param frostReflow whether the reflow that ends the travel is drawn under a brief frost that
     *                    thaws to the sharp rows — the mask for whatever the prediction could not
     *                    place: a line that rewraps, a full-screen program's own repaint
     */
    public void settleTravelDisplacement(boolean frostReflow) {
        if (!mTravelActive) return;
        mFrostOnTravelReflow = frostReflow;
        if (mTerminalSizeUpdatesPaused || mTerminalSizeUpdatePending) return;
        endTravelDisplacement(false);
    }

    private void endTravelDisplacement(boolean reflowed) {
        if (!mTravelActive) return;
        mTravelActive = false;
        mTravelLands = false;
        mTravelDisplacementPx = 0f;
        mTravelRevealRows = 0;
        mTravelHeadroomChangePx = 0f;
        mTravelProgress = 0f;
        // A held frost thaws whichever way the travel ends; otherwise only a reflow the settle
        // asked to frost is.
        boolean held = mTravelFrostHeld;
        boolean frost = reflowed && mFrostOnTravelReflow;
        mTravelFrostHeld = false;
        mFrostOnTravelReflow = false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (held) animateReflowFrost(0f, REFLOW_FROST_MS);
            else if (frost) frostReflow();
        }
        notifyCursorTrailSnap();
        invalidate();
    }

    /**
     * How far, in pixels, the rows drawn now move when this view is resized from
     * {@code fromHeightPx} to {@code toHeightPx} at the same columns with the settle's bottom
     * anchor. Exact for a rows-only resize (see {@link TerminalEmulator#predictRowsOnlyResizeShift});
     * 0 before there is a grid to speak of.
     */
    float predictResizeDisplacementPx(int fromHeightPx, int toHeightPx) {
        if (!canPredictResize(fromHeightPx, toHeightPx)) return 0f;
        int toRows = rowsForHeight(toHeightPx);
        int rowShift = mEmulator.predictRowsOnlyResizeShift(toRows);
        return travelDisplacementPx(gridHeightPx(fromHeightPx), gridHeightPx(toHeightPx), mTextTopInsetPx,
            mEmulator.mRows,
            toRows, rowShift, mRenderer.mFontLineSpacing, mRenderer.mFontLineSpacingAndAscent);
    }

    /** How many rows down the settle's resize to {@code toHeightPx} moves the rows on screen. */
    private int predictResizeRowShift(int toHeightPx) {
        if (!canPredictResize(mTravelAnchorHeightPx, toHeightPx)) return 0;
        return mEmulator.predictRowsOnlyResizeShift(rowsForHeight(toHeightPx));
    }

    /** What the centring slack above the grid changes by across that resize. */
    private float predictResizeHeadroomChangePx(int fromHeightPx, int toHeightPx) {
        if (!canPredictResize(fromHeightPx, toHeightPx)) return 0f;
        return travelHeadroomChangePx(gridHeightPx(fromHeightPx), gridHeightPx(toHeightPx), mTextTopInsetPx,
            mEmulator.mRows,
            rowsForHeight(toHeightPx), mRenderer.mFontLineSpacing,
            mRenderer.mFontLineSpacingAndAscent);
    }

    private boolean canPredictResize(int fromHeightPx, int toHeightPx) {
        return mEmulator != null && mRenderer != null && fromHeightPx > 0 && toHeightPx > 0
            && mRenderer.mFontLineSpacing > 0;
    }

    /**
     * The rows {@link #updateSize} gives a view this tall below the text top inset: the same
     * {@link #rowsFor} it sizes the session with, so the prediction and the resize agree.
     */
    private int rowsForHeight(int heightPx) {
        return rowsFor(gridHeightPx(heightPx), mTextTopInsetPx, mRenderer.mFontLineSpacingAndAscent,
            mRenderer.mFontLineSpacing);
    }

    /**
     * The arithmetic behind {@link #predictResizeDisplacementPx}: the grid is drawn below the text
     * top inset and centred in what is left ({@link #getVerticalContentOffset}), so a row's move is
     * the change in that offset plus the rows the buffer shifts the screen by. The same on either
     * buffer.
     *
     * @param topInsetPx the text top inset ({@link #setTextTopInsetPx}), the same on both sides
     * @param rowShift   how many rows down each surviving row lands, from the buffer's prediction
     */
    static float travelDisplacementPx(int fromHeightPx, int toHeightPx, int topInsetPx,
                                      int fromRows, int toRows, int rowShift, int lineSpacingPx,
                                      int ascentPx) {
        return travelHeadroomChangePx(fromHeightPx, toHeightPx, topInsetPx, fromRows, toRows,
            lineSpacingPx, ascentPx) + rowShift * (float) lineSpacingPx;
    }

    /**
     * The slack part of that move: how far the grid's top edge moves with the resize, read from
     * {@link #verticalContentOffsetPx} as the drawn grid is.
     */
    static float travelHeadroomChangePx(int fromHeightPx, int toHeightPx, int topInsetPx,
                                        int fromRows, int toRows, int lineSpacingPx,
                                        int ascentPx) {
        int fromTop = verticalContentOffsetPx(fromHeightPx, topInsetPx,
            fromRows * lineSpacingPx + ascentPx);
        int toTop = verticalContentOffsetPx(toHeightPx, topInsetPx,
            toRows * lineSpacingPx + ascentPx);
        return toTop - fromTop;
    }

    /**
     * How many rows above {@code topRow} a travel draws: the rows the settle's resize reveals
     * ({@code revealRows}), as far as the transcript reaches. Past the transcript's first line
     * the resize shows blank rows, which is what drawing nothing there shows too.
     */
    static int travelFillRows(int revealRows, int topRow, int activeTranscriptRows) {
        return Math.max(0, Math.min(revealRows, topRow + activeTranscriptRows));
    }

    /**
     * Where, in this view's pixels, a travel that reveals rows cuts its drawing off at the top:
     * the grid's top edge as the settle's layout will move it, {@code progress} of the way from
     * where it stood when the travel began. The revealed rows come out from under this edge as
     * the grid travels down, so at the travel's start none of them shows in the slack above the
     * grid, and at its end the edge is exactly where the resized grid begins.
     */
    static float travelFillClipTopPx(float anchorOffsetPx, float headroomChangePx, float progress,
                                     int ascentPx) {
        return anchorOffsetPx + headroomChangePx * progress + ascentPx;
    }

    /** The rows above {@link #mTopRow} this frame draws; 0 outside a travel that reveals any. */
    int currentTravelFillRows() {
        if (!mTravelActive || mTravelRevealRows <= 0 || mEmulator == null
            || mEmulator.isAlternateBufferActive())
            return 0;
        return travelFillRows(mTravelRevealRows, mTopRow,
            mEmulator.getContent().historyRows());
    }

    /**
     * M1's frost-on-reflow, in the default mode: the rows the reflow just laid are drawn under a
     * blur about half a row deep that thaws over {@link #REFLOW_FROST_MS}. A RenderEffect on this
     * view alone, so the glass behind the text stays sharp. Below API 31 the reflow lands plain.
     */
    @RequiresApi(Build.VERSION_CODES.S)
    private void frostReflow() {
        if (sMotionLogEnabled) motionLog("reflow-frost-start", "radiusPx=" + reflowFrostRadiusPx());
        cancelReflowFrostAnimation();
        mReflowFrostLevel = 1f;
        applyReflowFrost(reflowFrostRadiusPx());
        animateReflowFrost(0f, REFLOW_FROST_MS);
    }

    /**
     * Carries the frost from the depth it stands at to {@code toLevel} (1 is the full blur, 0
     * none) over {@code durationMs}, on the reflow frost's decelerating curve. A frost already
     * changing is taken on from where it has got to.
     */
    @RequiresApi(Build.VERSION_CODES.S)
    private void animateReflowFrost(float toLevel, long durationMs) {
        cancelReflowFrostAnimation();
        final float radius = reflowFrostRadiusPx();
        if (mReflowFrostLevel == toLevel) {
            applyReflowFrost(radius * toLevel);
            return;
        }
        ValueAnimator frost = ValueAnimator.ofFloat(mReflowFrostLevel, toLevel);
        frost.setDuration(durationMs);
        frost.setInterpolator(new DecelerateInterpolator());
        frost.addUpdateListener(animation -> {
            if (mReflowFrost != animation) return;
            TERMINAL_REFLOWFROST.tick();
            mReflowFrostLevel = (float) animation.getAnimatedValue();
            applyReflowFrost(radius * mReflowFrostLevel);
        });
        frost.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (mReflowFrost != animation) return;
                mReflowFrost = null;
                mReflowFrostLevel = toLevel;
                applyReflowFrost(radius * toLevel);
            }
        });
        mReflowFrost = frost;
        frost.start();
    }

    /** Stops a frost mid-change, leaving it at the depth it had reached. */
    private void cancelReflowFrostAnimation() {
        ValueAnimator running = mReflowFrost;
        mReflowFrost = null;
        if (running != null) running.cancel();
    }

    /** Takes any frost off at once: a view leaving the window keeps none. */
    private void clearReflowFrost() {
        cancelReflowFrostAnimation();
        mTravelFrostHeld = false;
        if (mReflowFrostLevel == 0f) return;
        mReflowFrostLevel = 0f;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) applyReflowFrost(0f);
    }

    /** About half a row deep. */
    private float reflowFrostRadiusPx() {
        return Math.max(2f, mRenderer == null ? 8f : mRenderer.mFontLineSpacing * 0.45f);
    }

    /** The blur radius last handed to setRenderEffect, on the half-pixel grid; 0 for none. */
    private float mAppliedReflowFrostRadiusPx;

    /**
     * Sets the frost's blur. The radius is taken to the nearest half pixel, finer than the eye can
     * tell, and an animator tick that lands on the radius already set builds no new effect.
     */
    @RequiresApi(Build.VERSION_CODES.S)
    private void applyReflowFrost(float radiusPx) {
        float radius = radiusPx < 0.5f ? 0f : Math.round(radiusPx * 2f) / 2f;
        if (radius == mAppliedReflowFrostRadiusPx) return;
        mAppliedReflowFrostRadiusPx = radius;
        setRenderEffect(radius == 0f ? null
            : RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP));
    }

    /** Coalesce transient layout changes without forwarding every one to the attached PTY. */
    public void setTerminalSizeUpdatesPaused(boolean paused) {
        setTerminalSizeUpdatesPaused(paused, false);
    }

    /** Resume a coalesced resize after the final layout pass; a settled takeover may size to zero height. */
    public void setTerminalSizeUpdatesPaused(boolean paused,
                                             boolean allowZeroHeightOnResume) {
        setTerminalSizeUpdatesPaused(paused, allowZeroHeightOnResume, "resume");
    }

    /**
     * As {@link #setTerminalSizeUpdatesPaused(boolean, boolean)}, naming what ended the pause for
     * the resize log line ({@link #CAUSE_RETURN_HOLD} when a return hold covered it).
     */
    public void setTerminalSizeUpdatesPaused(boolean paused, boolean allowZeroHeightOnResume,
                                             @NonNull String resumeCause) {
        if (mTerminalSizeUpdatesPaused == paused) return;
        mTerminalSizeUpdatesPaused = paused;
        if (!paused && mTerminalSizeUpdatePending) {
            mTerminalSizeUpdatePending = false;
            // Run after the final split layout pass so only the settled geometry reaches the PTY.
            new Handler(Looper.getMainLooper()).post(
                () -> updateSize(allowZeroHeightOnResume, resumeCause));
        } else if (!paused && mTravelLands) {
            // Landed at the size it had: no resize comes to end it.
            endTravelDisplacement(false);
        }
    }

    /**
     * Keeps the text {@code px} below this view's top edge (see {@link #mTextTopInsetPx}): fewer
     * rows, the grid centred in what is left, touches mapped through the same offset. A change
     * resizes the session at once, or, while size updates are paused, with the pending resize the
     * resume delivers, so a hold covering the move that asked for it lands both in one pass.
     */
    public void setTextTopInsetPx(int px) {
        int inset = Math.max(0, px);
        if (inset == mTextTopInsetPx) return;
        mTextTopInsetPx = inset;
        retireScrollCache();
        updateSize(false, "text-inset");
        invalidate();
    }

    /**
     * Draws the transcript's last lines in the text top inset ({@link #setTextTopInsetPx}), above
     * the grid, as if the view's top were the grid's: only lines that really scrolled away, none on
     * the alternate screen. Changes nothing the session or a touch sees. The lines below the screen
     * show in a text bottom inset whether this is on or not.
     */
    public void setHistoryBand(boolean on) {
        setHistoryBand(on, true);
    }

    /**
     * As {@link #setHistoryBand(boolean)}; with {@code fade}, a band on screen fades in or out
     * over {@link #HISTORY_BAND_FADE_MS} rather than coming or going at once. Only how strongly
     * its lines are drawn changes: the grid and the rows the session is sized to stay.
     */
    public void setHistoryBand(boolean on, boolean fade) {
        float target = on ? 1f : 0f;
        if (mHistoryBand == on && (fade || mHistoryBandShown == target && mHistoryBandFade == null)) return;
        mHistoryBand = on;
        ValueAnimator running = mHistoryBandFade;
        mHistoryBandFade = null;
        if (running != null) running.cancel();
        // The lines of a pane that grew (setLinesAbove) are there already: nothing to fade in.
        if (!fade || !isShown() || mEmulator == null || on && mLinesAbovePx > 0) {
            mHistoryBandShown = target;
            invalidate();
            return;
        }
        ValueAnimator motion = ValueAnimator.ofFloat(mHistoryBandShown, target);
        motion.setDuration(Math.max(1L, Math.round(HISTORY_BAND_FADE_MS * Math.abs(target - mHistoryBandShown))));
        motion.addUpdateListener(a -> {
            mHistoryBandShown = (float) a.getAnimatedValue();
            invalidate();
        });
        motion.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (mHistoryBandFade != animation) return;
                mHistoryBandFade = null;
                mHistoryBandShown = target;
                invalidate();
            }
        });
        mHistoryBandFade = motion;
        motion.start();
    }

    /**
     * Draws the lines that scrolled away for {@code px} above the grid, past this view's own top,
     * at full strength; 0 ends it. For a pane that grows with this view laid out as it was: its
     * frame carries the view down to where the rows will stand ({@link #rowsMovePx}), uncovers these
     * lines above them through the view's clip bounds, and nothing is drawn again on the way.
     */
    public void setLinesAbove(int px) {
        if (px == mLinesAbovePx) return;
        mLinesAbovePx = px;
        invalidate();
    }

    /** The top edge of the grid's first row in this view, as it is drawn now. */
    public int gridTopPx() {
        return mRenderer == null ? 0 : Math.round(currentDrawOffset()) + mRenderer.mFontLineSpacingAndAscent;
    }

    /** How far above the grid {@link #setLinesAbove} draws. */
    public int linesAbovePx() {
        return mLinesAbovePx;
    }

    /**
     * How far down, px, the rows on screen go in the grid when it gets {@code heightPx} for its text
     * at these columns, negative for up: the last line stays in a shorter one, and a taller one
     * brings lines back above them. 0 scrolled back, where the resize goes to the last line, and on
     * the alternate screen.
     */
    public int rowsMovePx(int heightPx) {
        if (mEmulator == null || mRenderer == null || mRenderer.mFontLineSpacing <= 0 || !followsOutput()) return 0;
        int rows = rowsFor(Math.max(0, heightPx), 0, mRenderer.mFontLineSpacingAndAscent, mRenderer.mFontLineSpacing);
        return mEmulator.predictRowsOnlyResizeShift(rows) * mRenderer.mFontLineSpacing;
    }

    /**
     * {@link #rowsMovePx} on the way there, as a finger takes the text's height from {@code fromPx}
     * to {@code toPx}: with the finger between two counts of rows, not a line at a time.
     */
    public float rowsTravelPx(int fromPx, float toPx) {
        if (mEmulator == null || mRenderer == null || mRenderer.mFontLineSpacing <= 0 || !followsOutput()) return 0f;
        return rowsAlongPx(toPx) - rowsAlongPx(fromPx);
    }

    private float rowsAlongPx(float heightPx) {
        float rows = Math.max(LEAST_ROWS,
            (heightPx - mRenderer.mFontLineSpacingAndAscent) / mRenderer.mFontLineSpacing);
        int whole = (int) rows;
        int at = mEmulator.predictRowsOnlyResizeShift(whole);
        int next = mEmulator.predictRowsOnlyResizeShift(whole + 1);
        return (at + (next - at) * (rows - whole)) * mRenderer.mFontLineSpacing;
    }

    /** How strongly the band is drawn now, 0 to 1. */
    float historyBandShown() {
        return mHistoryBandShown;
    }

    /**
     * Thins the band between {@code bandTopPx} and {@code bandBottomPx} to {@code shown} of its strength, in the layer it
     * was drawn in, and lays the frame's own ground back under what is left, as a band that is
     * off shows it.
     */
    private void veilHistoryBand(@NonNull Canvas canvas, float bandTopPx, float bandBottomPx, float shown) {
        if (bandBottomPx <= bandTopPx) return;
        Paint veil = mHistoryBandVeil;
        if (veil == null) veil = mHistoryBandVeil = new Paint();
        veil.setXfermode(VEIL_OUT);
        veil.setColor(android.graphics.Color.argb(Math.round(255f * (1f - shown)), 0, 0, 0));
        canvas.drawRect(0f, bandTopPx, getWidth(), bandBottomPx, veil);
        int ground = mEmulator.isReverseVideo()
            ? mEmulator.mColors.mCurrentColors[TextStyle.COLOR_INDEX_FOREGROUND]
            : mUseTransparentFrameClear ? mTransparentFrameOverlayColor : 0;
        if ((ground >>> 24) == 0) return;
        veil.setXfermode(VEIL_UNDER);
        veil.setColor(ground);
        canvas.drawRect(0f, bandTopPx, getWidth(), bandBottomPx, veil);
    }

    /**
     * How many lines a history band draws above a grid whose top edge is {@code gridTopPx} down
     * the view: enough to reach the view's top, and no more than lie above {@code topRow} in the
     * transcript ({@code historyRows} of them, the screen's top being row 0). None while off, on
     * the alternate screen, or with no room above the grid.
     */
    static int historyBandRows(boolean on, boolean alternateScreen, float gridTopPx, int lineSpacingPx,
                               int topRow, int historyRows) {
        if (!on || alternateScreen || gridTopPx <= 0f || lineSpacingPx <= 0) return 0;
        int reach = (int) Math.ceil(gridTopPx / lineSpacingPx);
        return Math.max(0, Math.min(reach, topRow + historyRows));
    }

    /**
     * Where the padding fill may start, in the grid's draw coordinates (the view's top is
     * {@code -drawOffset}, row 0's top {@code firstRowTopPx}): the view's top with no text top
     * inset; with one, row 0's own top, so its colours never run up under the bar the inset
     * clears, into the slack or the lines that scrolled away there (plain ground under the bar,
     * spec bare-single-window 2026-12-16).
     */
    static float paddingFillTopPx(int textTopInsetPx, float firstRowTopPx, float drawOffset) {
        return textTopInsetPx <= 0 ? -drawOffset : firstRowTopPx;
    }

    /**
     * Keeps the grid {@code px} above this view's bottom edge (see {@link #mTextBottomInsetPx}):
     * fewer rows, the grid centred in what is left, so the prompt never stands in that room. A
     * change resizes the session as {@link #setTextTopInsetPx} does.
     */
    public void setTextBottomInsetPx(int px) {
        int inset = Math.max(0, px);
        if (inset == mTextBottomInsetPx) return;
        boolean follows = mEmulator != null && followsOutput();
        mTextBottomInsetPx = inset;
        if (follows && mTopRow < -behindRows()) {
            mTopRow = -behindRows();
            clearScrollOffset();
        }
        // Scrolled back with nothing over these lines yet: nobody put them behind it.
        if (!follows) mTopRowByHand = false;
        retireScrollCache();
        updateSize(false, "text-inset");
        invalidate();
    }

    /** The height the grid is sized and centred in, of a view {@code heightPx} tall: above the bottom inset. */
    private int gridHeightPx(int heightPx) {
        return Math.max(0, heightPx - mTextBottomInsetPx);
    }

    /**
     * How many lines are drawn below a grid whose bottom edge is {@code gridBottomPx} down a view
     * {@code heightPx} tall: enough to reach the view's bottom, and no more than lie below the
     * screen, which only a transcript scrolled back ({@code topRow} above 0) has. None on the
     * alternate screen, or with no room below the grid.
     */
    static int historyBelowRows(boolean alternateScreen, float gridBottomPx, int heightPx,
                                int lineSpacingPx, int topRow) {
        if (alternateScreen || topRow >= 0 || lineSpacingPx <= 0) return 0;
        float room = heightPx - gridBottomPx;
        if (room <= 0f) return 0;
        int reach = (int) Math.ceil(room / lineSpacingPx);
        return Math.min(reach, -topRow);
    }

    /**
     * The rows a view {@code heightPx} tall holds below a text inset of {@code topInsetPx}: what
     * the session is sized to. Never fewer than four.
     */
    public static int rowsFor(int heightPx, int topInsetPx, int spacingAndAscentPx, int lineSpacingPx) {
        int usable = heightPx - Math.max(0, topInsetPx);
        return Math.max(LEAST_ROWS, (usable - spacingAndAscentPx) / lineSpacingPx);
    }

    /**
     * How far down a grid of {@code contentPx} is drawn in a view {@code heightPx} tall with a text
     * inset of {@code topInsetPx}: past the inset, then centred in what is left below it.
     */
    static int verticalContentOffsetPx(int heightPx, int topInsetPx, int contentPx) {
        int inset = Math.max(0, topInsetPx);
        return inset + centredSlackPx(heightPx - inset, contentPx);
    }

    /**
     * Where the grid's first row starts in this view once it has {@code widthPx} by
     * {@code heightPx} for its text (its insets taken off), into {@code out} (x, y): with the
     * columns and rows {@link #updateSize} gives it there, centred as
     * {@link #getHorizontalContentOffset} and {@link #getVerticalContentOffset} do. False without
     * a renderer.
     */
    public boolean gridAt(int widthPx, int heightPx, @NonNull float[] out) {
        if (mRenderer == null) return false;
        int columns = Math.max(4, (int) (widthPx / mRenderer.mFontWidth));
        out[0] = Math.max(0f, (widthPx - columns * mRenderer.mFontWidth) / 2f);
        int height = Math.max(0, heightPx);
        int rows = rowsFor(height, 0, mRenderer.mFontLineSpacingAndAscent, mRenderer.mFontLineSpacing);
        out[1] = verticalContentOffsetPx(height, 0, rows * mRenderer.mFontLineSpacing
            + mRenderer.mFontLineSpacingAndAscent) + mRenderer.mFontLineSpacingAndAscent;
        return true;
    }

    /**
     * The first time a pending resize is held, keeps the slack the grid had above it in a view
     * {@code heightPx} tall, so the held grid stays where it was at the top from then on.
     */
    private void holdGridAtTop(int heightPx) {
        if (mHeldGridSlackPx >= 0) return;
        // Not laid out yet: the slack is the first height's.
        if (heightPx <= 0 && getHeight() <= 0) return;
        if (mEmulator == null || mRenderer == null || heightPx <= 0) {
            mHeldGridSlackPx = 0;
            return;
        }
        int contentHeight = mEmulator.mRows * mRenderer.mFontLineSpacing
            + mRenderer.mFontLineSpacingAndAscent;
        mHeldGridSlackPx = heldGridSlackPx(gridHeightPx(heightPx), mTextTopInsetPx, contentHeight);
    }

    /** The slack above a grid of {@code contentPx} in a view {@code heightPx} tall, below the inset. */
    static int heldGridSlackPx(int heightPx, int topInsetPx, int contentPx) {
        return verticalContentOffsetPx(heightPx, topInsetPx, contentPx) - Math.max(0, topInsetPx);
    }

    /** Resume a cached, currently hidden pane without delivering its stale detached geometry. */
    public void resumeTerminalSizeUpdatesDiscardingPending() {
        if (mHeldGridSlackPx >= 0) retireScrollCache();
        mHeldGridSlackPx = -1;
        mTerminalSizeUpdatePending = false;
        mTerminalSizeUpdatesPaused = false;
        // The resize the rows were travelling to is the one discarded.
        endTravelDisplacement(false);
    }

    public void setSizeUpdateObserverForTests(SizeUpdateObserver observer) {
        mSizeUpdateObserver = observer;
    }

    /** Current rendered character-cell width, or zero until a renderer has been configured. */
    public float getTerminalCellWidthPixels() {
        return mRenderer == null ? 0f : mRenderer.getFontWidth();
    }

    /** Rendered text size in pixels, or zero until a renderer is configured. */
    public float getTerminalTextSizePixels() {
        return mRenderer == null ? 0f : mRenderer.mTextSize;
    }

    /** The face the transcript is drawn in, so a surface about the terminal can match it. */
    @Nullable
    public android.graphics.Typeface getTerminalTypeface() {
        return mRenderer == null ? null : mRenderer.mTypeface;
    }

    /** Current rendered character-cell line height, or zero until a renderer is configured. */
    public float getTerminalCellHeightPixels() {
        return mRenderer == null ? 0f : mRenderer.getFontLineSpacing();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (mEmulator == null) {
            // Nothing to draw yet, and nothing painted: the launcher's panes sit on glass and the
            // wallpaper, and a black fill here was a black frame each time a pane was rebuilt
            // before its session came back (a launcher restart).
        } else {
            long drawStartNanos = SystemClock.elapsedRealtimeNanos();
            // render the terminal view and highlight any selected text
            int[] sel = mDefaultSelectors;
            if (mTextSelectionCursorController != null) {
                mTextSelectionCursorController.getSelectors(sel);
            }
            final float scrollOffset = mScrollOffsetPixels;
            final float drawOffset = currentDrawOffset();
            computeEdgeColorsIfEnabled();
            final boolean paintingPaddingFill = mPaddingFillEnabled && mEdgeColorsColumns > 0;
            // A travel toward a taller grid draws the transcript its resize will reveal above the
            // rows, where the resize will put it: drawing starts that many rows up and is moved up
            // by as many lines, so mTopRow, hit-testing and every row below stay where they were.
            final int travelRows = currentTravelFillRows();
            // Outside a travel, a bare pane's band shows the lines that scrolled away above the
            // grid, up to the view's top: drawn the same way, with nothing cut above them.
            final float gridTopPx = drawOffset + mRenderer.mFontLineSpacingAndAscent;
            // A pane that grows shows them higher than that, and whole.
            final float pastTopPx = mLinesAbovePx > 0 ? Math.max(0f, mLinesAbovePx - gridTopPx) : 0f;
            final float bandShown = mLinesAbovePx > 0 ? 1f : mHistoryBandShown;
            // Rows raised over the top of a very short view take no place in it: there it draws nothing.
            final boolean lifted = travelRows == 0 && liftRows() > 0;
            final int fillRows = travelRows > 0 ? travelRows : lifted ? 0 : historyBandRows(
                bandShown > 0f && (mTextTopInsetPx > 0 || mLinesAbovePx > 0),
                mEmulator.isAlternateBufferActive(), gridTopPx + pastTopPx,
                mRenderer.mFontLineSpacing, mTopRow, mEmulator.getContent().historyRows());
            // Under a bottom inset (the fold's capsules over a bare pane) the lines below the screen
            // show while the transcript is scrolled back, a travel's rows carrying them along.
            final float gridBottomPx = drawOffset + mRenderer.mFontLineSpacingAndAscent
                + mEmulator.mRows * (float) mRenderer.mFontLineSpacing;
            final int belowRows = mTextBottomInsetPx <= 0 ? 0
                : historyBelowRows(mEmulator.isAlternateBufferActive(), gridBottomPx, getHeight(),
                    mRenderer.mFontLineSpacing, mTopRow);
            // A band fading in or out is drawn whole in a layer, then thinned there to its strength.
            final int bandLayer = travelRows == 0 && fillRows > 0 && bandShown < 1f
                ? canvas.saveLayer(0f, 0f, getWidth(), getHeight(), null) : -1;
            final float fillClipTop = travelRows > 0 ? GridPixels.snap(travelFillClipTopPx(
                mTravelAnchorOffsetPx, mTravelHeadroomChangePx, mTravelProgress,
                mRenderer.mFontLineSpacingAndAscent)) : -pastTopPx;
            final int drawTopRow = mTopRow - fillRows;
            final int extraRows = fillRows + belowRows + (scrollOffset != 0f ? 1 : 0);
            // Everything this pane draws stays inside it, in every state: rows displaced by a
            // travel, a held grid larger than a pane that shrank under it, a classic image or a
            // placeholder reaching past the last row. The pane frame around this view lets its
            // children draw outside their bounds on purpose (glows, rims, shadows), so the clip
            // is this view's own, not the frame's (ADR 0019).
            canvas.save();
            canvas.clipRect(0f, -pastTopPx, getWidth(), getHeight());
            if (drawOffset != 0f) canvas.translate(0f, drawOffset);
            if (paintingPaddingFill)
                drawPaddingFill(canvas, getHorizontalContentOffset(), drawOffset,
                    travelRows > 0 ? fillClipTop - drawOffset : Float.NaN,
                    paddingFillTopPx(mTextTopInsetPx, Math.round(mRenderer.getFontLineSpacingAndAscent()),
                        drawOffset));
            if (fillRows > 0) {
                // The revealed rows come out from under the grid's moving top edge, so none of
                // them shows in the slack above the grid before the travel has made room for it.
                // The frame's ground is laid first, since the render's own would stop at the cut.
                mRenderer.clearFrame(mEmulator, canvas, mUseTransparentFrameClear,
                    mTransparentFrameOverlayColor);
                canvas.clipRect(0f, fillClipTop - drawOffset, getWidth(), getHeight() - drawOffset);
                canvas.translate(0f, -fillRows * (float) mRenderer.mFontLineSpacing);
            }
            if (lifted) {
                mRenderer.clearFrame(mEmulator, canvas, mUseTransparentFrameClear,
                    mTransparentFrameOverlayColor);
                canvas.clipRect(0f, mTextTopInsetPx + mRenderer.mFontLineSpacingAndAscent - drawOffset, getWidth(),
                    getHeight() - drawOffset);
            }
            // Between row crossings a smooth scroll only moves the grid, so it is drawn from a
            // recording made at zero translation; the translation above stays outside it. A held
            // resize (ADR 0019) only changes the frame around a grid that stays as it was, so a
            // divider drag replays the same recording instead of rendering the text every move.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                && ScrollRenderCache.applies(canvas.isHardwareAccelerated(), Build.VERSION.SDK_INT,
                    isSmoothScrollMoving() || mHeldGridSlackPx >= 0, mTravelActive, fillRows,
                    isSelectingText() || !selectorsAtRest(sel))) {
                drawGridThroughScrollCache(canvas, drawTopRow, sel, extraRows);
            } else {
                // This frame's recording no longer draws the cached grid, so it can go. A software
                // canvas is someone's copy of this view, not its display list, which may still.
                if (mScrollGridNode != null && canvas.isHardwareAccelerated())
                    discardScrollCache();
                mRenderer.render(mEmulator, canvas, drawTopRow, sel[0], sel[1], sel[2], sel[3], mUseTransparentFrameClear, mTransparentFrameOverlayColor, getHorizontalContentOffset(), extraRows);
            }
            if (mFindOverlay != null) {
                mRenderer.renderFindOverlay(mEmulator, canvas, drawTopRow, mFindOverlay,
                    getHorizontalContentOffset(), extraRows);
            }
            // The trail itself is drawn by whoever composes the panes (it spans all of them, not
            // just this view); this pane only reports that its cursor may have moved, or — while
            // selecting text — that it should be hidden and not smeared into.
            if (mCursorTrailListener != null && !mRecordingAhead) {
                final long cursorStamp = mEmulator.getCursorPositionChangedAtMillis();
                final boolean programMoved = cursorStamp != mTrailCursorStampMillis;
                final boolean slackChanged = mHeldGridSlackPx != mTrailHeldSlackPx;
                mTrailCursorStampMillis = cursorStamp;
                mTrailHeldSlackPx = mHeldGridSlackPx;
                if (isSelectingText()
                    || cursorTrailSnaps(mHeldGridSlackPx >= 0, slackChanged, programMoved))
                    mCursorTrailListener.onCursorTrailSnap(this);
                else
                    mCursorTrailListener.onCursorMayHaveMoved(this);
            }
            canvas.restore();
            if (bandLayer >= 0) {
                veilHistoryBand(canvas, 0f, Math.min(getHeight(), gridTopPx), bandShown);
                canvas.restoreToCount(bandLayer);
            }
            // render the text selection handles
            renderTextSelection();
            if (mRecordingAhead) return;
            long drawEndNanos = SystemClock.elapsedRealtimeNanos();
            mRenderMetrics.recordDraw(drawStartNanos, drawEndNanos, mFrameBudgetNanos);
            if (sMotionLogEnabled && mTermSession != null) {
                CrossingProbe probe = sCrossingProbe;
                if (probe != null) probe.onDraw(mTermSession.mHandle, drawEndNanos - drawStartNanos);
            }
        }
    }

    /**
     * Whether this draw's cursor position is a discontinuity the trail must snap across rather
     * than animate. The pane's geometry can move the cursor on screen with no reflow behind it:
     * while a resize is held (a divider drag, a corner drag, the keyboard) the old grid stays
     * anchored at the top of a pane that moves and changes size under it, and when the hold ends
     * the grid goes back to being centred. Those are the pane moving, not the cursor, so they
     * snap (ADR 0019 follow-up; kitty skips the trail over a live resize the same way). A cursor
     * the program moved still trails, even while held, unless the anchor itself jumped this draw.
     *
     * @param gridHeld            a held grid is drawn at its kept slack ({@code mHeldGridSlackPx >= 0})
     * @param heldSlackChanged    the hold began, ended or re-anchored since the last draw
     * @param cursorMovedByProgram the emulator's cursor-move stamp changed since the last draw
     */
    static boolean cursorTrailSnaps(boolean gridHeld, boolean heldSlackChanged,
                                    boolean cursorMovedByProgram) {
        if (heldSlackChanged) return true;
        return gridHeld && !cursorMovedByProgram;
    }

    private static boolean selectorsAtRest(int[] sel) {
        return sel[0] == -1 && sel[1] == -1 && sel[2] == -1 && sel[3] == -1;
    }

    /**
     * Draw the grid from the smooth scroll's recording, recording it first when the top row, the
     * content or the frame's geometry moved since. The recording is the same render call the live
     * path makes, into a canvas of the same size, so a replayed frame is the frame it would have
     * drawn.
     */
    @RequiresApi(Build.VERSION_CODES.Q)
    private void drawGridThroughScrollCache(Canvas canvas, int drawTopRow, int[] sel, int extraRows) {
        final int width = canvas.getWidth();
        final int height = canvas.getHeight();
        final float horizontalOffset = getHorizontalContentOffset();
        final long generation = mContentGeneration;
        final boolean held = mHeldGridSlackPx >= 0;
        if (mScrollGridNode == null) mScrollGridNode = new ScrollRenderCache.Node();
        if (held) {
            // The recording's own ground stops at the height it was recorded at; a pane that grew
            // under its held grid still gets the ground over the whole of itself, as the live
            // render lays it over the whole clip. Laying it twice is the same pixels.
            mRenderer.clearFrame(mEmulator, canvas, mUseTransparentFrameClear,
                mTransparentFrameOverlayColor);
        }
        final boolean reusable = held
            ? mScrollRenderCache.canReuseHeld(drawTopRow, extraRows, width, horizontalOffset,
                mUseTransparentFrameClear, mTransparentFrameOverlayColor, generation)
            : mScrollRenderCache.canReuse(drawTopRow, extraRows, width, height, horizontalOffset,
                mUseTransparentFrameClear, mTransparentFrameOverlayColor, generation);
        if (mScrollGridRenderer != mRenderer || !reusable) {
            android.os.Trace.beginSection("Terminal.scrollCache.record");
            try {
                Canvas into = mScrollGridNode.beginRecording(width, height);
                try {
                    mRenderer.render(mEmulator, into, drawTopRow, sel[0], sel[1], sel[2], sel[3],
                        mUseTransparentFrameClear, mTransparentFrameOverlayColor, horizontalOffset,
                        extraRows);
                } finally {
                    mScrollGridNode.endRecording();
                }
            } finally {
                android.os.Trace.endSection();
            }
            // Keyed on the generation from before the render: anything the render itself
            // invalidated is redrawn by the next frame.
            mScrollRenderCache.remember(drawTopRow, extraRows, width, height, horizontalOffset,
                mUseTransparentFrameClear, mTransparentFrameOverlayColor, generation);
            mScrollGridRenderer = mRenderer;
        }
        android.os.Trace.beginSection("Terminal.scrollCache.draw");
        try {
            mScrollGridNode.draw(canvas);
        } finally {
            android.os.Trace.endSection();
        }
    }

    /** One frame at the display's refresh rate, for the render metrics; read on attach and on display change. */
    private long mFrameBudgetNanos = 16_666_667L;

    private final android.hardware.display.DisplayManager.DisplayListener mDisplayListener =
        new android.hardware.display.DisplayManager.DisplayListener() {
            @Override public void onDisplayAdded(int displayId) { }

            @Override public void onDisplayRemoved(int displayId) { }

            @Override public void onDisplayChanged(int displayId) {
                android.view.Display display = getDisplay();
                if (display != null && display.getDisplayId() == displayId) refreshFrameBudget();
            }
        };

    private void refreshFrameBudget() {
        android.view.Display display = getDisplay();
        float refreshRate = display == null ? 60f : display.getRefreshRate();
        mFrameBudgetNanos = refreshRate > 0f
            ? (long) (1_000_000_000d / refreshRate) : 16_666_667L;
    }

    /** Snapshot of this pane's renderer counters. Percentiles allocate only when queried. */
    public TerminalRenderMetrics.Snapshot getRenderMetricsSnapshot() {
        return mRenderMetrics.snapshot();
    }

    /** Starts a fresh benchmark window for this pane. */
    public void resetRenderMetrics() {
        mRenderMetrics.reset();
    }

    /** Install or remove the key input diagnostic sink. */
    public void setKeyInputProbe(@Nullable KeyInputProbe probe) {
        mKeyInputProbe = probe;
    }

    private void probeKeyBytes(String encoder, String bytes) {
        KeyInputProbe probe = mKeyInputProbe;
        if (probe != null)
            probe.onKeyBytesWritten(encoder, bytes);
    }

    /**
     * Whether the cursor animates between cells. Off by policy - power save, or the user's preference -
     * rather than by the view's own judgement.
     * <p>
     * The trail itself is owned by whoever composes the panes, not by this view, so this only
     * remembers the flag and forwards it — see {@link CursorTrailListener#onCursorTrailEnabledChanged}.
     */
    public void setCursorTrailEnabled(boolean enabled) {
        if (mCursorTrailEnabled == enabled)
            return;
        mCursorTrailEnabled = enabled;
        if (mCursorTrailListener != null)
            mCursorTrailListener.onCursorTrailEnabledChanged(this, enabled);
    }

    /**
     * Installs the composer's cursor trail listener. Replays the current enabled state and, when a
     * pane is being attached fresh, asks for a snap rather than letting a stale cell smear in.
     */
    public void setCursorTrailListener(@Nullable CursorTrailListener listener) {
        mCursorTrailListener = listener;
        if (listener != null) listener.onCursorTrailEnabledChanged(this, mCursorTrailEnabled);
    }

    /**
     * Notifies the installed {@link CursorTrailListener}, if any, that this pane hit a
     * discontinuity — a session switch, a resize/reflow, or a scroll/prompt jump — across which the
     * trail must not smear.
     */
    private void notifyCursorTrailSnap() {
        if (mCursorTrailListener != null) mCursorTrailListener.onCursorTrailSnap(this);
    }

    /**
     * The pane composer's window onto one pane's cursor: whether it may have moved this frame, a
     * discontinuity it must not be smeared across, and the enabled policy — the app's
     * {@code TermuxTerminalViewClient#applyCursorTrailPolicy} — applied to it. The unified trail
     * itself lives above every pane, not inside any one {@link TerminalView}, which is why this is
     * a callback rather than something the view draws for itself.
     */
    public interface CursorTrailListener {
        /** This pane's cursor cell, shape or visibility may have changed since the last frame. */
        void onCursorMayHaveMoved(@NonNull TerminalView view);

        /** A discontinuity: forget any in-flight trail and snap to the current cell next frame. */
        void onCursorTrailSnap(@NonNull TerminalView view);

        /** The policy — preference and power state — changed for this pane. */
        void onCursorTrailEnabledChanged(@NonNull TerminalView view, boolean enabled);
    }

    public void setUseTransparentFrameClear(boolean useTransparentFrameClear) {
        if (mUseTransparentFrameClear == useTransparentFrameClear) return;
        mUseTransparentFrameClear = useTransparentFrameClear;
        invalidate();
    }

    public void setTransparentFrameOverlayColor(int transparentFrameOverlayColor) {
        if (mTransparentFrameOverlayColor == transparentFrameOverlayColor) return;
        mTransparentFrameOverlayColor = transparentFrameOverlayColor;
        invalidate();
    }

    /** See {@link #mPaddingFillEnabled}. */
    public void setPaddingFillEnabled(boolean enabled) {
        if (mPaddingFillEnabled == enabled) return;
        mPaddingFillEnabled = enabled;
        if (!enabled) clearEdgeColors();
        invalidate();
    }

    public boolean isPaddingFillEnabled() {
        return mPaddingFillEnabled;
    }

    /** See {@link #mEdgeRowListener}; null stops the sampling that only it asked for. */
    public void setEdgeRowListener(@Nullable EdgeRowListener listener) {
        if (mEdgeRowListener == listener) return;
        mEdgeRowListener = listener;
        if (listener == null && !mPaddingFillEnabled) {
            // Nothing keeps the colours fresh now: forget them, so a later reader never sees stale ones.
            mEdgeColorsColumns = 0;
            mEdgeColorsRows = 0;
        } else {
            invalidate();
        }
    }

    /** Whether a chrome strip reads the edge rows now (for tests and diagnostics). */
    public boolean hasEdgeRowListener() {
        return mEdgeRowListener != null;
    }

    /**
     * Stops {@code listener}'s sampling, unless another reader has taken the slot since (the
     * slot holds one reader: a frame that lost it sets itself again at its next join).
     */
    public void removeEdgeRowListener(@Nullable EdgeRowListener listener) {
        if (listener != null && mEdgeRowListener == listener) setEdgeRowListener(null);
    }

    /**
     * The one colour the top visible row has across its whole width, or 0 when it is not one solid
     * colour (a cell on the default background, two colours) or nothing is sampled.
     */
    public int getEdgeRowSolidTop() {
        return solidColour(mEdgeTopColors, mEdgeColorsColumns);
    }

    /** {@link #getEdgeRowSolidTop()} for the bottom visible row. */
    public int getEdgeRowSolidBottom() {
        return solidColour(mEdgeBottomColors, mEdgeColorsColumns);
    }

    /** The colour all of {@code colors}' first {@code count} entries share, else 0 (also for none). */
    static int solidColour(int[] colors, int count) {
        if (count <= 0 || count > colors.length) return 0;
        final int first = colors[0];
        if (first == 0) return 0;
        for (int i = 1; i < count; i++) if (colors[i] != first) return 0;
        return first;
    }

    /** The pane frame around this view calls this once it knows this view is its terminal child. */
    public void setPaddingFillListener(@Nullable PaddingFillListener listener) {
        mPaddingFillListener = listener;
    }

    /** How many columns/rows this frame's edge-colour arrays describe; 0 when there is nothing to
     *  paint (disabled, or no emulator attached yet). */
    public int getEdgeColumnCount() {
        return mEdgeColorsColumns;
    }

    public int getEdgeRowCount() {
        return mEdgeColorsRows;
    }

    /** The colour to extend into the gutter above/below column {@code column}; 0 for none. */
    public int getEdgeColumnColorTop(int column) {
        return column >= 0 && column < mEdgeColorsColumns ? mEdgeTopColors[column] : 0;
    }

    public int getEdgeColumnColorBottom(int column) {
        return column >= 0 && column < mEdgeColorsColumns ? mEdgeBottomColors[column] : 0;
    }

    /** The colour to extend into the gutter left/right of row {@code row}; 0 for none. */
    public int getEdgeRowColorLeft(int row) {
        return row >= 0 && row < mEdgeColorsRows ? mEdgeLeftColors[row] : 0;
    }

    public int getEdgeRowColorRight(int row) {
        return row >= 0 && row < mEdgeColorsRows ? mEdgeRightColors[row] : 0;
    }

    /**
     * This view's own left edge of column {@code column}, in this view's coordinate space, rounded
     * to the exact same device pixel {@link TerminalRenderer}'s {@code drawCellRect} snaps a cell's
     * own left edge to. {@code column} may run one past the last real column, to read the right edge
     * of the last one — the formula stays valid past the emulator's width, since it never indexes an
     * array.
     *
     * <p>Column widths are not all equal: {@code fontWidth} is rarely a whole number of pixels, so
     * rounding each column's edge independently — the way the grid itself is drawn — lets one column
     * in a run absorb an extra pixel rather than leaving every column a fraction short. Handing the
     * pane frame outside this view this same rounding, rather than a float it would round its own
     * way, is what keeps its band meeting the grid with no hairline gap at any column boundary.
     */
    public float getPaddingColumnLeft(int column) {
        return mRenderer == null ? 0f : Math.round(getHorizontalContentOffset() + column * mRenderer.getFontWidth());
    }

    /**
     * This view's own top edge of row {@code row}, in this view's coordinate space, rounded the same
     * way {@code drawCellRect} rounds a row's own top edge. {@code row} may run one past the last
     * real row, to read the bottom edge of the last one.
     */
    public float getPaddingRowTop(int row) {
        if (mRenderer == null) return 0f;
        int drawOffset = GridPixels.snap(getVerticalContentOffset() - mScrollOffsetPixels);
        return GridPixels.rowEdge(drawOffset + mRenderer.getFontLineSpacingAndAscent(),
            mRenderer.getFontLineSpacing(), row);
    }

    /**
     * {@link #computeEdgeColors()} if padding fill is on, otherwise a no-op. Called both from this
     * view's own {@link #onDraw} and, before that, from {@code PaneContentFrame#dispatchDraw} — the
     * frame around this view draws its padding-fill band from these same colours just before this
     * view is drawn, and used to draw last frame's, because this view's own {@code onDraw} had not
     * run yet to refresh them for the frame under way. Calling it again from here costs one cheap,
     * allocation-free pass and changes nothing, since the colours calling it early already leaves
     * behind are this frame's.
     */
    public void computeEdgeColorsIfEnabled() {
        if (mPaddingFillEnabled || mEdgeRowListener != null) computeEdgeColors();
    }

    /**
     * Recompute this frame's edge colours from the current emulator screen, and tell
     * {@link #mPaddingFillListener} when they differ from last frame's — so the pane frame outside
     * this view knows to repaint its own band without being asked on every frame that redraws the
     * same background (a blinking cursor, a spinner glyph turning over).
     *
     * <p>O(rows + columns): one style lookup per edge cell, no allocation once the arrays have
     * grown to this screen's size.
     */
    private void computeEdgeColors() {
        if (mEmulator == null || mRenderer == null) {
            clearEdgeColors();
            return;
        }
        final int columns = mEmulator.mColumns;
        final int rows = mEmulator.mRows;
        if (columns <= 0 || rows <= 0) {
            clearEdgeColors();
            return;
        }
        if (mEdgeTopColors.length < columns) {
            mEdgeTopColors = new int[columns];
            mEdgeBottomColors = new int[columns];
        }
        if (mEdgeLeftColors.length < rows) {
            mEdgeLeftColors = new int[rows];
            mEdgeRightColors = new int[rows];
        }
        final int[] palette = mEmulator.mColors.mCurrentColors;
        final boolean boldWithBright = mEmulator.isBoldWithBright();
        final boolean reverseVideo = mEmulator.isReverseVideo();
        // Global reverse video floods the whole canvas with the palette foreground colour
        // (TerminalRenderer#renderRows), so a "default" cell's resolved background is then that
        // foreground — and the gutter needs no fill of its own there either.
        final int defaultBack = reverseVideo
            ? palette[TextStyle.COLOR_INDEX_FOREGROUND] : palette[TextStyle.COLOR_INDEX_BACKGROUND];
        final TerminalContent screen = mEmulator.getContent();
        final int topExternalRow = mTopRow;
        final int bottomExternalRow = mTopRow + rows - 1;
        for (int c = 0; c < columns; c++) {
            mEdgeTopColors[c] = edgeBackColor(screen, topExternalRow, c, palette, boldWithBright, reverseVideo, defaultBack);
            mEdgeBottomColors[c] = edgeBackColor(screen, bottomExternalRow, c, palette, boldWithBright, reverseVideo, defaultBack);
        }
        keepOnlyWholeRow(mEdgeTopColors, columns);
        keepOnlyWholeRow(mEdgeBottomColors, columns);
        for (int r = 0; r < rows; r++) {
            final int externalRow = mTopRow + r;
            mEdgeLeftColors[r] = edgeBackColor(screen, externalRow, 0, palette, boldWithBright, reverseVideo, defaultBack);
            mEdgeRightColors[r] = edgeBackColor(screen, externalRow, columns - 1, palette, boldWithBright, reverseVideo, defaultBack);
        }
        final boolean changed = columns != mEdgeColorsColumns || rows != mEdgeColorsRows
            || !edgeColorsMatch(mEdgeTopColors, mPrevEdgeTopColors, columns)
            || !edgeColorsMatch(mEdgeBottomColors, mPrevEdgeBottomColors, columns)
            || !edgeColorsMatch(mEdgeLeftColors, mPrevEdgeLeftColors, rows)
            || !edgeColorsMatch(mEdgeRightColors, mPrevEdgeRightColors, rows);
        mEdgeColorsColumns = columns;
        mEdgeColorsRows = rows;
        if (changed) {
            if (mPrevEdgeTopColors.length < columns) {
                mPrevEdgeTopColors = new int[columns];
                mPrevEdgeBottomColors = new int[columns];
            }
            if (mPrevEdgeLeftColors.length < rows) {
                mPrevEdgeLeftColors = new int[rows];
                mPrevEdgeRightColors = new int[rows];
            }
            System.arraycopy(mEdgeTopColors, 0, mPrevEdgeTopColors, 0, columns);
            System.arraycopy(mEdgeBottomColors, 0, mPrevEdgeBottomColors, 0, columns);
            System.arraycopy(mEdgeLeftColors, 0, mPrevEdgeLeftColors, 0, rows);
            System.arraycopy(mEdgeRightColors, 0, mPrevEdgeRightColors, 0, rows);
            if (mPaddingFillEnabled && mPaddingFillListener != null)
                mPaddingFillListener.onPaddingFillColorsChanged();
            if (mEdgeRowListener != null) mEdgeRowListener.onEdgeRowsChanged();
        }
    }

    /**
     * Clear a top or bottom edge row unless every one of its cells has a background of its own.
     * A row that is all colour — a status line, a title bar — reads as one band running on into
     * the padding. A row that mixes coloured cells with default ones is drawn shapes, such as the
     * pill tabs a TUI's dock draws with Powerline caps, and extending only its coloured cells puts
     * a square block above each rounded pill. Ghostty's {@code window-padding-color = extend}
     * makes the same call. The side bands keep their per-row colours.
     */
    static void keepOnlyWholeRow(int[] colors, int count) {
        for (int i = 0; i < count; i++) {
            if (colors[i] == 0) {
                Arrays.fill(colors, 0, count, 0);
                return;
            }
        }
    }

    private static boolean edgeColorsMatch(int[] current, int[] previous, int count) {
        if (previous.length < count) return false;
        for (int i = 0; i < count; i++) if (current[i] != previous[i]) return false;
        return true;
    }

    /** A cell's resolved background colour, or 0 (transparent) when it is the default background —
     *  reusing {@link TerminalRenderer#resolveRunColors} so the gutter and the grid never disagree
     *  about what a cell's background actually is. */
    static int edgeBackColor(TerminalContent screen, int externalRow, int column, int[] palette,
                                      boolean boldWithBright, boolean reverseVideo, int defaultBack) {
        final long style = screen.row(externalRow).getStyle(column);
        // A picture's cell holds the picture's number where another holds its colours.
        if (TextStyle.isBitmap(style)) return 0;
        final int backColor = (int) TerminalRenderer.resolveRunColors(style, palette, boldWithBright, reverseVideo);
        return backColor == defaultBack ? 0 : backColor;
    }

    private void clearEdgeColors() {
        if (mEdgeColorsColumns == 0 && mEdgeColorsRows == 0) return;
        mEdgeColorsColumns = 0;
        mEdgeColorsRows = 0;
        if (mPaddingFillListener != null) mPaddingFillListener.onPaddingFillColorsChanged();
        if (mEdgeRowListener != null) mEdgeRowListener.onEdgeRowsChanged();
    }

    /**
     * Paint the in-view slack the centred grid leaves against this view's own edges: the headroom
     * above row 0 and the leftover below the last row, and the centring margin either side of the
     * grid when the view is wider than its columns need. The first and last run of every band
     * reach the view's own corner, so the four squares where a vertical band meets a horizontal
     * one are painted too — by both, in the one colour the corner cell has — and nothing behind
     * the grid shows through beside its slack. Called inside the same translate {@link #onDraw}
     * applies before rendering the grid, so row math lines up with the renderer's exactly, scroll
     * animation included.
     *
     * <p>Every rect below shares its edges with {@code getPaddingColumnLeft}/{@code getPaddingRowTop}
     * — the same {@code Math.round(offset + n * step)} {@code drawCellRect} snaps a cell's own edges
     * to — and runs of equal colour are coalesced into a single rect first, so two neighbouring
     * columns or rows of the same colour share no internal edge at all. That, together with the fill
     * paint's anti-aliasing being off, is what keeps a translucent hairline from ever forming at a
     * column or row boundary: there is nothing left to blend at a boundary between rects, and no
     * boundary at all between same-coloured ones.
     *
     * <p>The wider band outside this view — the pane's own rounded-corner clearance — is not this
     * view's to paint; {@code PaneContentFrame} reads these same colours through the accessors above
     * and extends them the rest of the way to the pane's border, using the same rounding.
     *
     * @param topBandBottom where the headroom band stops, in the translated canvas's coordinates:
     *                      NaN for row 0's top edge, or the cut a travel's revealed rows come out
     *                      from under, so the band never lies beneath them
     * @param fillTop where the fill may start at all, in the translated canvas's coordinates: the
     *                view's top, or lower under a text top inset ({@link #paddingFillTopPx})
     */
    private void drawPaddingFill(Canvas canvas, float horizontalOffset, float drawOffset,
                                 float topBandBottom, float fillTop) {
        final float fontWidth = mRenderer.getFontWidth();
        final float fontLineSpacing = mRenderer.getFontLineSpacing();
        final float firstRowTop = Math.round(mRenderer.getFontLineSpacingAndAscent());
        final float topBandEnd = Float.isNaN(topBandBottom) ? firstRowTop
            : Math.min(firstRowTop, Math.round(topBandBottom));
        final float viewWidth = getWidth();
        final float viewTop = Math.max(-drawOffset, fillTop);
        // The bottom slack stops at the bottom inset: the band under it is plain ground.
        final float viewBottom = getHeight() - Math.max(0, mTextBottomInsetPx) - drawOffset;
        final float rowsBottom = Math.round(firstRowTop + mEdgeColorsRows * fontLineSpacing);
        int c = 0;
        while (c < mEdgeColorsColumns) {
            final int topColor = mEdgeTopColors[c];
            int runEnd = c + 1;
            while (runEnd < mEdgeColorsColumns && mEdgeTopColors[runEnd] == topColor) runEnd++;
            if (topColor != 0) {
                final float left = c == 0 ? 0f : Math.round(horizontalOffset + c * fontWidth);
                final float right = runEnd == mEdgeColorsColumns
                    ? viewWidth : Math.round(horizontalOffset + runEnd * fontWidth);
                mPaddingFillPaint.setColor(topColor);
                canvas.drawRect(left, viewTop, right, topBandEnd, mPaddingFillPaint);
            }
            c = runEnd;
        }
        c = 0;
        while (c < mEdgeColorsColumns) {
            final int bottomColor = mEdgeBottomColors[c];
            int runEnd = c + 1;
            while (runEnd < mEdgeColorsColumns && mEdgeBottomColors[runEnd] == bottomColor) runEnd++;
            if (bottomColor != 0) {
                final float left = c == 0 ? 0f : Math.round(horizontalOffset + c * fontWidth);
                final float right = runEnd == mEdgeColorsColumns
                    ? viewWidth : Math.round(horizontalOffset + runEnd * fontWidth);
                mPaddingFillPaint.setColor(bottomColor);
                canvas.drawRect(left, rowsBottom, right, viewBottom, mPaddingFillPaint);
            }
            c = runEnd;
        }
        if (horizontalOffset > 0f) {
            final float leftSlackRight = Math.round(horizontalOffset);
            final float rightSlackLeft = viewWidth - leftSlackRight;
            int r = 0;
            while (r < mEdgeColorsRows) {
                final int leftColor = mEdgeLeftColors[r];
                int runEnd = r + 1;
                while (runEnd < mEdgeColorsRows && mEdgeLeftColors[runEnd] == leftColor) runEnd++;
                if (leftColor != 0) {
                    // Into a corner only where the edge row runs on into its padding too: beside a
                    // row that does not, the strip's end stood under it as a tab of its own.
                    final float top = r == 0 && mEdgeTopColors[0] != 0
                        ? viewTop : Math.round(firstRowTop + r * fontLineSpacing);
                    final float bottom = runEnd == mEdgeColorsRows && mEdgeBottomColors[0] != 0
                        ? viewBottom : Math.round(firstRowTop + runEnd * fontLineSpacing);
                    mPaddingFillPaint.setColor(leftColor);
                    canvas.drawRect(0f, top, leftSlackRight, bottom, mPaddingFillPaint);
                }
                r = runEnd;
            }
            r = 0;
            while (r < mEdgeColorsRows) {
                final int rightColor = mEdgeRightColors[r];
                int runEnd = r + 1;
                while (runEnd < mEdgeColorsRows && mEdgeRightColors[runEnd] == rightColor) runEnd++;
                if (rightColor != 0) {
                    final float top = r == 0 && mEdgeTopColors[mEdgeColorsColumns - 1] != 0
                        ? viewTop : Math.round(firstRowTop + r * fontLineSpacing);
                    final float bottom = runEnd == mEdgeColorsRows && mEdgeBottomColors[mEdgeColorsColumns - 1] != 0
                        ? viewBottom : Math.round(firstRowTop + runEnd * fontLineSpacing);
                    mPaddingFillPaint.setColor(rightColor);
                    canvas.drawRect(rightSlackLeft, top, viewWidth, bottom, mPaddingFillPaint);
                }
                r = runEnd;
            }
        }
    }

    public TerminalSession getCurrentSession() {
        return mTermSession;
    }

    private CharSequence getText() {
        if (mEmulator == null) return "";
        return mEmulator.getContent().text(0, mTopRow, mEmulator.mColumns, mTopRow + mEmulator.mRows);
    }

    /**
     * Where the owner draws this view's points when it bends the picture on its way to the screen
     * (a CRT effect). Both directions take and leave the point in this view's px.
     */
    public interface PictureMap {
        /** Where the view's own point shows. */
        void shown(@NonNull float[] point);

        /** The view's own point that shows here. */
        void source(@NonNull float[] point);
    }

    @Nullable private PictureMap mPictureMap;

    /** How the picture is bent, for what stands over the view in a window of its own; null for flat. */
    public void setPictureMap(@Nullable PictureMap map) {
        mPictureMap = map;
    }

    @Nullable
    public PictureMap getPictureMap() {
        return mPictureMap;
    }

    public int getCursorX(float x) {
        return (int) ((x - getHorizontalContentOffset()) / mRenderer.mFontWidth);
    }

    public int getCursorY(float y) {
        return (int) (((y - getVerticalContentOffset() - mRenderer.mFontLineSpacingAndAscent)
            / mRenderer.mFontLineSpacing) + mTopRow);
    }

    public int getPointX(int cx) {
        if (cx > mEmulator.mColumns) {
            cx = mEmulator.mColumns;
        }
        return Math.round(getHorizontalContentOffset() + (cx * mRenderer.mFontWidth));
    }

    public int getPointY(int cy) {
        return Math.round((cy - mTopRow) * mRenderer.mFontLineSpacing + getVerticalContentOffset());
    }

    /** The rows this view's height holds at the current text size. */
    public int getRowsForViewSize() {
        if (mRenderer == null) return 0;
        return rowsFor(gridHeightPx(getHeight()), mTextTopInsetPx, mRenderer.mFontLineSpacingAndAscent,
            mRenderer.mFontLineSpacing);
    }

    /**
     * The columns this view's present size holds, whatever the session is sized to now: during a
     * held resize, the columns the resize will give it.
     */
    private int columnsForViewSize() {
        return Math.max(4, (int) (getWidth() / mRenderer.mFontWidth));
    }

    public float getHorizontalContentOffset() {
        if (mEmulator == null || mRenderer == null) {
            return 0f;
        }
        // Landed (landHeldGrid), as wide as the resize it waits for makes it.
        float contentWidth = (mTravelLands ? columnsForViewSize() : mEmulator.mColumns) * mRenderer.mFontWidth;
        return Math.max(0f, (getWidth() - contentWidth) / 2f);
    }

    /**
     * How far down the grid is drawn this frame. A travelling grid is drawn from where it stood
     * when the travel began, displaced toward where the settle's resize will put it (see
     * mTravelActive); a smooth scroll shifts it by its pixel offset.
     *
     * <p>Always a whole number of pixels ({@link GridPixels#snap}): the grid is translated by this,
     * and a fraction here would put every row's edge between two pixels.
     */
    private float currentDrawOffset() {
        return GridPixels.snap((mTravelActive
            ? mTravelAnchorOffsetPx + mTravelDisplacementPx : getVerticalContentOffset())
            - mScrollOffsetPixels);
    }

    /**
     * The top of screen row {@code screenRow} (0 is the top visible row) as this frame draws it,
     * in this view's pixels: with the grid's offset, a travel's displacement, a smooth scroll and
     * the renderer's ascent slack, so whatever tracks the cursor lands on the painted cell.
     */
    public float getRowTopPixels(int screenRow) {
        if (mRenderer == null) return 0f;
        return rowTop(currentDrawOffset(), mRenderer.mFontLineSpacingAndAscent,
            mRenderer.mFontLineSpacing, screenRow);
    }

    /** The renderer's row top: it starts rows {@code spacingAndAscent} down from the draw offset. */
    static float rowTop(float drawOffset, int spacingAndAscent, int lineSpacing, int screenRow) {
        return drawOffset + spacingAndAscent + (float) screenRow * lineSpacing;
    }

    /**
     * How far down the grid is drawn: centred in the view, on either buffer.
     *
     * <p>Rows are integral, so up to a line of the view's height is left over, and it has to sit
     * somewhere. It is split between the top and the bottom ({@link #centredSlackPx}), the way
     * the columns' leftover is already split between the sides
     * ({@link #getHorizontalContentOffset}), so the grid sits the same distance off every edge of
     * the pane and a full-screen program's frame floats no further below the top border than it
     * stands above the bottom one. The grid used to anchor to the bottom on the normal buffer, so
     * the prompt kept a constant distance off the border across resizes; with the leftover split
     * the prompt moves by at most half a row when the pane's height changes. Where the dock pads
     * the pane down to a whole number of rows ({@code TermuxActivity}'s flush padding) the
     * leftover is zero and nothing moves at all.
     *
     * <p>A text top inset ({@link #setTextTopInsetPx}) is added first and the leftover is split in
     * what is left below it, so the draw offset, {@link #getCursorY} and {@link #getPointY} all
     * keep clear of it through this one number.
     *
     * <p>The first row's cells start a further {@code mFontLineSpacingAndAscent} down from here
     * (the renderer's ascent allowance); the frame around this view counts that as clearance the
     * top edge already has.
     */
    public float getVerticalContentOffset() {
        if (mEmulator == null || mRenderer == null) {
            return 0f;
        }
        float lift = liftRows() * (float) mRenderer.mFontLineSpacing;
        // A held grid stays at the top of its pane while the pane changes size under it.
        if (mHeldGridSlackPx >= 0) return Math.max(0, mTextTopInsetPx) + mHeldGridSlackPx - lift;
        int contentHeight = mEmulator.mRows * mRenderer.mFontLineSpacing
            + mRenderer.mFontLineSpacingAndAscent;
        return verticalContentOffsetPx(gridHeightPx(getHeight()), mTextTopInsetPx, contentHeight) - lift;
    }

    /**
     * The slack a grid of {@code contentPx} leaves at the near edge of a view {@code extentPx}
     * long when it is centred: half the leftover, rounded down, so rows and columns keep landing
     * on whole pixels and the far edge takes the odd pixel. Never negative: a grid that overflows
     * its view starts at the edge.
     */
    static int centredSlackPx(int extentPx, int contentPx) {
        return Math.max(0, extentPx - contentPx) / 2;
    }

    /**
     * Hide or show this pane's own text cursor. Used by the split-pane layer so only the focused
     * pane carries one, and so both ends of a cursor smear can be dark while the smear itself is
     * the cursor in flight.
     */
    public void setCursorSuppressed(boolean suppressed) {
        mCursorSuppressed = suppressed;
        if (mRenderer != null && mRenderer.setCursorSuppressed(suppressed)) invalidate();
    }

    public int getTopRow() {
        return mTopRow;
    }

    public void setTopRow(int mTopRow) {
        if (mTopRow != this.mTopRow) mTopRowByHand = false;
        this.mTopRow = mTopRow;
        clearScrollOffset();
    }

    /** Jump to a row from the screen buffer's external coordinate system. */
    /**
     * Installs (or with null clears) the find session's highlights, copy-mode cursor and selection.
     * The view only draws them; every decision about what they contain lives above it.
     */
    public void setFindOverlay(@Nullable TerminalFindOverlay overlay) {
        if ((overlay == null) != (mFindOverlay == null) && mEmulator != null && overflowRows() > 0) {
            // A search starts from what shows, and gives the view back to the cursor.
            mFindLiftRows = overlay == null ? 0 : cursorLiftRows();
            notifyCursorTrailSnap();
        }
        mFindOverlay = overlay;
        invalidate();
    }

    /**
     * Scrolls the least amount that brings {@code row} onto the screen, keeping a margin of context
     * around it where the transcript allows. Unlike {@link #jumpToBufferRow(int)} — which pins the
     * row to the top — this leaves the view alone when the row is already comfortably visible, so
     * walking matches inside one screenful does not make the transcript jump under the reader.
     */
    public boolean revealBufferRow(int row, int marginRows) {
        if (mEmulator == null) return false;
        int lowest = -mEmulator.getContent().historyRows();
        int shown = rowsInSight();
        int margin = Math.max(0, Math.min(marginRows, Math.max(0, (shown - 1) / 2)));
        int lift = liftRows();
        int first = mTopRow + lift;
        int target = first;
        if (row < first + margin) target = row - margin;
        else if (row > first + shown - 1 - margin)
            target = row - shown + 1 + margin;
        target = Math.max(lowest, Math.min(mEmulator.mRows - shown, target));
        if (target == first) return false;
        // Past the live screen's top there is nothing to scroll: the grid is drawn higher instead.
        mFindLiftRows = Math.max(0, target);
        mTopRow = Math.min(0, target);
        mTopRowByHand = false;
        clearScrollOffset();
        notifyCursorTrailSnap();
        invalidate();
        return true;
    }

    /** A session has at least this many rows, however short its view. */
    private static final int LEAST_ROWS = 4;

    /** How many rows a search has raised the live screen by ({@link #liftRows}). */
    private int mFindLiftRows;

    /**
     * Rows of the live screen that stand out over the top of a view too short to show them all: the
     * cursor's row stays in sight, or while a search is open the row it stands on.
     */
    private int liftRows() {
        int over = overflowRows();
        if (over <= 0) return 0;
        int lift = Math.min(over, mFindOverlay != null ? mFindLiftRows : cursorLiftRows());
        // Scrolled back to the oldest rows it is given up, or they would stay over the top.
        return mTopRow == 0 ? lift
            : Math.min(lift, Math.max(0, mEmulator.getContent().historyRows() + mTopRow));
    }

    private int cursorLiftRows() {
        return Math.max(0, Math.min(overflowRows(), mEmulator.getCursorRow() - rowsInSight() + 1));
    }

    /** The live rows this view has no room for. A grid with more than the least is only held a while. */
    private int overflowRows() {
        return mEmulator.mRows > LEAST_ROWS ? 0 : mEmulator.mRows - rowsInSight();
    }

    /** The rows that fit in this view. */
    private int rowsInSight() {
        if (mRenderer == null || getHeight() <= 0) return mEmulator.mRows;
        return Math.max(1, Math.min(mEmulator.mRows, (gridHeightPx(getHeight()) - mTextTopInsetPx
            - mRenderer.mFontLineSpacingAndAscent) / mRenderer.mFontLineSpacing));
    }

    public boolean jumpToBufferRow(int row) {
        if (mEmulator == null) return false;
        int lowest = -mEmulator.getContent().historyRows();
        int newTopRow = Math.max(lowest, Math.min(0, row));
        if (newTopRow == mTopRow) return false;
        mTopRow = newTopRow;
        mTopRowByHand = false;
        clearScrollOffset();
        notifyCursorTrailSnap();
        if (isSelectingText()) stopTextSelectionMode();
        invalidate();
        return true;
    }

    /**
     * Scroll so that the closest shell prompt above or below the top of the view is the first row shown.
     * Needs the shell to emit OSC 133 marks; without them there is nothing to jump to.
     *
     * @return true if the view moved.
     */
    public boolean jumpToPrompt(boolean backwards) {
        if (mEmulator == null)
            return false;
        int row = mEmulator.findPromptRow(mTopRow, backwards);
        if (row == Integer.MIN_VALUE)
            return false;
        int lowest = -mEmulator.getContent().historyRows();
        int newTopRow = Math.max(lowest, Math.min(0, row));
        if (newTopRow == mTopRow) {
            // The prompt is already on screen: the view cannot scroll past its last row, so there is
            // nothing to move and reporting success would be a lie.
            return false;
        }
        mTopRow = newTopRow;
        mTopRowByHand = false;
        clearScrollOffset();
        // A jump is a discontinuity, so do not streak the cursor across it.
        notifyCursorTrailSnap();
        if (isSelectingText())
            stopTextSelectionMode();
        invalidate();
        return true;
    }

    /**
     * Define functions required for AutoFill API
     */
    @RequiresApi(api = Build.VERSION_CODES.O)
    @Override
    public void autofill(AutofillValue value) {
        if (value.isText()) {
            markProgramStatusSeen();
            mTermSession.write(value.getTextValue().toString());
        }

        resetAutoFill();
    }

    @RequiresApi(api = Build.VERSION_CODES.O)
    @Override
    public int getAutofillType() {
        return mAutoFillType;
    }

    @RequiresApi(api = Build.VERSION_CODES.O)
    @Override
    public String[] getAutofillHints() {
        return mAutoFillHints;
    }

    @RequiresApi(api = Build.VERSION_CODES.O)
    @Override
    public AutofillValue getAutofillValue() {
        return AutofillValue.forText("");
    }

    @RequiresApi(api = Build.VERSION_CODES.O)
    @Override
    public int getImportantForAutofill() {
        return mAutoFillImportance;
    }

    @RequiresApi(api = Build.VERSION_CODES.O)
    private synchronized void resetAutoFill() {
        // Restore none type so that AutoFill UI isn't shown anymore.
        mAutoFillType = AUTOFILL_TYPE_NONE;
        mAutoFillImportance = IMPORTANT_FOR_AUTOFILL_NO;
        mAutoFillHints = new String[0];
    }

    public AutofillManager getAutoFillManagerService() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null;

        try {
            Context context = getContext();
            if (context == null) return null;
            return context.getSystemService(AutofillManager.class);
        } catch (Exception e) {
            mClient.logStackTraceWithMessage(LOG_TAG, "Failed to get AutofillManager service", e);
            return null;
        }
    }

    public boolean isAutoFillEnabled() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false;

        try {
            AutofillManager autofillManager = getAutoFillManagerService();
            return autofillManager != null && autofillManager.isEnabled();
        } catch (Exception e) {
            mClient.logStackTraceWithMessage(LOG_TAG, "Failed to check if Autofill is enabled", e);
            return false;
        }
    }

    public synchronized void requestAutoFill(String[] autoFillHints) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        if (autoFillHints == null || autoFillHints.length < 1) return;

        try {
            AutofillManager autofillManager = getAutoFillManagerService();
            if (autofillManager != null && autofillManager.isEnabled()) {
                // Update type that will be returned by `getAutofillType()` so that AutoFill UI is shown.
                mAutoFillType = AUTOFILL_TYPE_TEXT;
                // Update importance that will be returned by `getImportantForAutofill()` so that
                // AutoFill considers the view as important.
                mAutoFillImportance = IMPORTANT_FOR_AUTOFILL_YES;
                // Update hints that will be returned by `getAutofillHints()` for which to show AutoFill UI.
                mAutoFillHints = autoFillHints;
                autofillManager.requestAutofill(this);
            }
        } catch (Exception e) {
            mClient.logStackTraceWithMessage(LOG_TAG, "Failed to request Autofill", e);
        }
    }

    public synchronized void cancelRequestAutoFill() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        if (mAutoFillType == AUTOFILL_TYPE_NONE) return;

        try {
            AutofillManager autofillManager = getAutoFillManagerService();
            if (autofillManager != null && autofillManager.isEnabled()) {
                resetAutoFill();
                autofillManager.cancel();
            }
        } catch (Exception e) {
            mClient.logStackTraceWithMessage(LOG_TAG, "Failed to cancel Autofill request", e);
        }
    }





    /**
     * Set terminal cursor blinker rate. It must be between {@link #TERMINAL_CURSOR_BLINK_RATE_MIN}
     * and {@link #TERMINAL_CURSOR_BLINK_RATE_MAX}, otherwise it will be disabled.
     *
     * The {@link #setTerminalCursorBlinkerState(boolean, boolean)} must be called after this
     * for changes to take effect if not disabling.
     *
     * @param blinkRate The value to set.
     * @return Returns {@code true} if setting blinker rate was successfully set, otherwise [@code false}.
     */
    public synchronized boolean setTerminalCursorBlinkerRate(int blinkRate) {
        boolean result;
        // If cursor blinking rate is not valid
        if (blinkRate != 0 && (blinkRate < TERMINAL_CURSOR_BLINK_RATE_MIN || blinkRate > TERMINAL_CURSOR_BLINK_RATE_MAX)) {
            mClient.logError(LOG_TAG, "The cursor blink rate must be in between " + TERMINAL_CURSOR_BLINK_RATE_MIN + "-" + TERMINAL_CURSOR_BLINK_RATE_MAX + ": " + blinkRate);
            mTerminalCursorBlinkerRate = 0;
            result = false;
        } else {
            mClient.logVerbose(LOG_TAG, "Setting cursor blinker rate to " + blinkRate);
            mTerminalCursorBlinkerRate = blinkRate;
            result = true;
        }
        if (mTerminalCursorBlinkerRate == 0) {
            mClient.logVerbose(LOG_TAG, "Cursor blinker disabled");
            stopTerminalCursorBlinker();
        }
        return result;
    }

    /**
     * Sets whether cursor blinker should be started or stopped. Cursor blinker will only be
     * started if {@link #mTerminalCursorBlinkerRate} does not equal 0 and is between
     * {@link #TERMINAL_CURSOR_BLINK_RATE_MIN} and {@link #TERMINAL_CURSOR_BLINK_RATE_MAX}.
     *
     * This should be called when the view holding this activity is resumed or stopped so that
     * cursor blinker does not run when activity is not visible. If you call this on onResume()
     * to start cursor blinking, then ensure that {@link #mEmulator} is set, otherwise wait for the
     * {@link TerminalViewClient#onEmulatorSet()} event after calling {@link #attachSession(TerminalSession)}
     * for the first session added in the activity since blinking will not start if {@link #mEmulator}
     * is not set, like if activity is started again after exiting it with double back press. Do not
     * call this directly after {@link #attachSession(TerminalSession)} since {@link #updateSize()}
     * may return without setting {@link #mEmulator} since width/height may be 0. Its called again in
     * {@link #onSizeChanged(int, int, int, int)}. Calling on onResume() if emulator is already set
     * is necessary, since onEmulatorSet() may not be called after activity is started after device
     * display timeout with double tap and not power button.
     *
     * It should also be called on the
     * {@link com.termux.terminal.TerminalSessionClient#onTerminalCursorStateChange(boolean)}
     * callback when cursor is enabled or disabled so that blinker is disabled if cursor is not
     * to be shown. It should also be checked if activity is visible if blinker is to be started
     * before calling this.
     *
     * It should also be called after terminal is reset with {@link TerminalSession#reset()} in case
     * cursor blinker was disabled before reset due to call to
     * {@link com.termux.terminal.TerminalSessionClient#onTerminalCursorStateChange(boolean)}.
     *
     * How cursor blinker starting works is by registering a {@link Runnable} with the looper of
     * the main thread of the app which when run, toggles the cursor blinking state and re-registers
     * itself to be called with the delay set by {@link #mTerminalCursorBlinkerRate}. When cursor
     * blinking needs to be disabled, we just cancel any callbacks registered. We don't run our own
     * "thread" and let the thread for the main looper do the work for us, whose usage is also
     * required to update the UI, since it also handles other calls to update the UI as well based
     * on a queue.
     *
     * Note that when moving cursor in text editors like nano, the cursor state is quickly
     * toggled `-> off -> on`, which would call this very quickly sequentially. So that if cursor
     * is moved 2 or more times quickly, like long hold on arrow keys, it would trigger
     * `-> off -> on -> off -> on -> ...`, and the "on" callback at index 2 is automatically
     * cancelled by next "off" callback at index 3 before getting a chance to be run. For this case
     * we log only if {@link #TERMINAL_VIEW_KEY_LOGGING_ENABLED} is enabled, otherwise would clutter
     * the log. We don't start the blinking with a delay to immediately show cursor in case it was
     * previously not visible.
     *
     * @param start If cursor blinker should be started or stopped.
     * @param startOnlyIfCursorEnabled If set to {@code true}, then it will also be checked if the
     *                                 cursor is even enabled by {@link TerminalEmulator} before
     *                                 starting the cursor blinker.
     */
    public synchronized void setTerminalCursorBlinkerState(boolean start, boolean startOnlyIfCursorEnabled) {
        // Stop any existing cursor blinker callbacks
        stopTerminalCursorBlinker();
        if (mEmulator == null)
            return;
        mEmulator.setCursorBlinkingEnabled(false);
        if (start) {
            // If cursor blinker is not enabled or is not valid
            if (mTerminalCursorBlinkerRate < TERMINAL_CURSOR_BLINK_RATE_MIN || mTerminalCursorBlinkerRate > TERMINAL_CURSOR_BLINK_RATE_MAX)
                return;
            else // If cursor blinder is to be started only if cursor is enabled
            if (startOnlyIfCursorEnabled && !mEmulator.isCursorEnabled()) {
                if (TERMINAL_VIEW_KEY_LOGGING_ENABLED)
                    mClient.logVerbose(LOG_TAG, "Ignoring call to start cursor blinker since cursor is not enabled");
                return;
            }
            // Start cursor blinker runnable
            if (TERMINAL_VIEW_KEY_LOGGING_ENABLED)
                mClient.logVerbose(LOG_TAG, "Starting cursor blinker with the blink rate " + mTerminalCursorBlinkerRate);
            if (mTerminalCursorBlinkerHandler == null)
                mTerminalCursorBlinkerHandler = new Handler(Looper.getMainLooper());
            mTerminalCursorBlinkerRunnable = new TerminalCursorBlinkerRunnable(mEmulator, mTerminalCursorBlinkerRate);
            mEmulator.setCursorBlinkingEnabled(true);
            // Every blinker starts with the cursor shown; one started under a hold would not say so
            // itself, and the cursor would stay off where the last one left it.
            if (mBlinkHeld) mEmulator.setCursorBlinkState(true);
            mTerminalCursorBlinkerRunnable.run();
        }
    }

    /**
     * Cancel the terminal cursor blinker callbacks
     */
    private void stopTerminalCursorBlinker() {
        if (mTerminalCursorBlinkerHandler != null && mTerminalCursorBlinkerRunnable != null) {
            if (TERMINAL_VIEW_KEY_LOGGING_ENABLED)
                mClient.logVerbose(LOG_TAG, "Stopping cursor blinker");
            mTerminalCursorBlinkerHandler.removeCallbacks(mTerminalCursorBlinkerRunnable);
        }
    }

    /** Whether the cursor keeps the state it is in ({@link #holdBlink}). */
    private boolean mBlinkHeld;

    /** Holds the cursor as it is while the view moves: a blink draws the whole view again. */
    public void holdBlink(boolean held) {
        mBlinkHeld = held;
    }

    private class TerminalCursorBlinkerRunnable implements Runnable {

        private TerminalEmulator mEmulator;

        private final int mBlinkRate;

        // Initialize with false so that initial blink state is visible after toggling
        boolean mCursorVisible = false;

        public TerminalCursorBlinkerRunnable(TerminalEmulator emulator, int blinkRate) {
            mEmulator = emulator;
            mBlinkRate = blinkRate;
        }

        public void setEmulator(TerminalEmulator emulator) {
            mEmulator = emulator;
        }

        public void run() {
            try {
                if (mEmulator != null && !mBlinkHeld) {
                    // Toggle the blink state and then invalidate() the view so
                    // that onDraw() is called, which then calls TerminalRenderer.render()
                    // which checks with TerminalEmulator.shouldCursorBeVisible() to decide whether
                    // to draw the cursor or not
                    mCursorVisible = !mCursorVisible;
                    //mClient.logVerbose(LOG_TAG, "Toggling cursor blink state to " + mCursorVisible);
                    mEmulator.setCursorBlinkState(mCursorVisible);
                    // The state above is kept current regardless, so the cursor reads right the
                    // instant the page returns; only the invalidate that would re-record this
                    // view's now-retained display list for nobody to see is skipped while away.
                    if (!mWallOffScreen) invalidate();
                }
            } finally {
                // Recall the Runnable after mBlinkRate milliseconds to toggle the blink state
                mTerminalCursorBlinkerHandler.postDelayed(this, mBlinkRate);
            }
        }
    }

    /**
     * Define functions required for text selection and its handles.
     */
    TextSelectionCursorController getTextSelectionCursorController() {
        if (mTextSelectionCursorController == null) {
            mTextSelectionCursorController = new TextSelectionCursorController(this);
            final ViewTreeObserver observer = getViewTreeObserver();
            if (observer != null) {
                observer.addOnTouchModeChangeListener(mTextSelectionCursorController);
            }
        }
        return mTextSelectionCursorController;
    }

    private void showTextSelectionCursors(MotionEvent event) {
        getTextSelectionCursorController().show(event);
    }

    private boolean hideTextSelectionCursors() {
        // Nothing is selected until a controller exists; building one only to hear "no" would
        // load the selection handles' drawables on the first keystroke.
        if (mTextSelectionCursorController == null)
            return false;
        return getTextSelectionCursorController().hide();
    }

    private void renderTextSelection() {
        if (mTextSelectionCursorController != null)
            mTextSelectionCursorController.render();
    }

    public boolean isSelectingText() {
        if (mTextSelectionCursorController != null) {
            return mTextSelectionCursorController.isActive();
        } else {
            return false;
        }
    }

    /**
     * Get the currently selected text if selecting.
     */
    public String getSelectedText() {
        if (isSelectingText() && mTextSelectionCursorController != null)
            return mTextSelectionCursorController.getSelectedText();
        else
            return null;
    }

    /**
     * The text that was selected when the key now being handled went down, before that key ended
     * the selection; null when nothing was. Valid only inside {@code mClient.onKeyDown}.
     */
    @Nullable
    public String getSelectedTextAtKeyDown() {
        return mSelectedTextAtKeyDown;
    }

    /**
     * Get the selected text stored before "MORE" button was pressed on the context menu.
     */
    @Nullable
    public String getStoredSelectedText() {
        return mTextSelectionCursorController != null ? mTextSelectionCursorController.getStoredSelectedText() : null;
    }

    /**
     * Unset the selected text stored before "MORE" button was pressed on the context menu.
     */
    public void unsetStoredSelectedText() {
        if (mTextSelectionCursorController != null)
            mTextSelectionCursorController.unsetStoredSelectedText();
    }

    private ActionMode getTextSelectionActionMode() {
        if (mTextSelectionCursorController != null) {
            return mTextSelectionCursorController.getActionMode();
        } else {
            return null;
        }
    }

    public void startTextSelectionMode(MotionEvent event) {
        if (!requestFocus()) {
            return;
        }
        // Selection works in row coordinates, so it may not be started while a row is half scrolled.
        clearScrollOffset();
        showTextSelectionCursors(event);
        mClient.copyModeChanged(isSelectingText());
        invalidate();
    }

    /** Start selecting text at the shell cursor, expanded to the word under it. */
    public void startTextSelectionAtCursor() {
        if (mEmulator == null || !requestFocus())
            return;
        // Selection works in row coordinates, so it may not be started while a row is half scrolled.
        clearScrollOffset();
        getTextSelectionCursorController().selectAtCursor();
        mClient.copyModeChanged(isSelectingText());
        invalidate();
    }

    /** Select the complete active terminal buffer, including scrollback. */
    public void selectAllText() {
        if (mEmulator == null || !requestFocus())
            return;
        clearScrollOffset();
        getTextSelectionCursorController().selectAll();
        mClient.copyModeChanged(isSelectingText());
        invalidate();
    }

    public void stopTextSelectionMode() {
        if (hideTextSelectionCursors()) {
            mClient.copyModeChanged(isSelectingText());
            invalidate();
        }
    }

    private void decrementYTextSelectionCursors(int decrement) {
        if (mTextSelectionCursorController != null) {
            mTextSelectionCursorController.decrementYTextSelectionCursors(decrement);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        android.os.Trace.beginSection("Terminal.attached");
        android.os.Trace.endSection();
        updateRowKeeper();
        updateKittyAnimationVisibility();
        // A cached pane re-attached at the pixel size it left with gets no onSizeChanged, so a
        // resize it missed while hidden would never reach the PTY. The post runs after the
        // attaching layout pass; updateSize is a no-op when the grid already fits.
        post(this::updateSize);
        if (mTextSelectionCursorController != null) {
            getViewTreeObserver().addOnTouchModeChangeListener(mTextSelectionCursorController);
        }
        refreshFrameBudget();
        android.hardware.display.DisplayManager displayManager =
            getContext().getSystemService(android.hardware.display.DisplayManager.class);
        if (displayManager != null) displayManager.registerDisplayListener(mDisplayListener, null);
        if (mAccessibilityManager != null) {
            mAccessibilityManager.addAccessibilityStateChangeListener(mAccessibilityStateListener);
            mAccessibilityManager.addTouchExplorationStateChangeListener(mTouchExplorationListener);
            refreshAccessibilityServiceState();
        }
    }

    /**
     * The session this view has last reported as on screen, so the report can be withdrawn when it
     * stops being so. A kitty animation ticks and composites a frame at a time forever otherwise,
     * whether or not anything can see it — a hidden pane and a dark screen both keep it running.
     */
    private TerminalSession mKittyAnimatingSession;

    /**
     * Holds the grid's row recordings in the window's render tree while this view is attached but
     * hidden (its page or layer INVISIBLE). The renderer drops every recording under a node no
     * longer drawn, so a Workspace hidden behind Home came back recording all its rows again in
     * the first frame of the slide. A drawable on the root's overlay draws them inside a holder
     * node at alpha 0: the renderer skips the holder whole each frame (nothing is replayed or
     * painted), and its recording keeps the rows in the tree. Shown again, the view draws them.
     */
    private final class RowKeeper extends android.graphics.drawable.Drawable {
        private final android.graphics.RenderNode mHolder = new android.graphics.RenderNode("TerminalRowKeeper");

        RowKeeper() {
            mHolder.setPosition(0, 0, 1, 1);
            mHolder.setAlpha(0f);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            TerminalRenderer renderer = mRenderer;
            if (renderer == null || !canvas.isHardwareAccelerated()) return;
            Canvas into = mHolder.beginRecording(1, 1);
            try {
                renderer.drawKeptRows(into);
            } finally {
                mHolder.endRecording();
            }
            canvas.drawRenderNode(mHolder);
        }

        void release() {
            mHolder.discardDisplayList();
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(@Nullable android.graphics.ColorFilter filter) { }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSPARENT; }
    }

    @Nullable private RowKeeper mRowKeeper;
    @Nullable private View mRowKeeperRoot;

    private void updateRowKeeper() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) return;
        boolean hidden = isAttachedToWindow() && !isShown() && isHardwareAccelerated();
        if (hidden == (mRowKeeper != null)) return;
        if (!hidden) {
            dropRowKeeper();
            return;
        }
        View root = getRootView();
        if (root == null || root == this) return;
        RowKeeper keeper = new RowKeeper();
        keeper.setBounds(0, 0, 1, 1);
        root.getOverlay().add(keeper);
        root.invalidate();
        mRowKeeper = keeper;
        mRowKeeperRoot = root;
    }

    /** Drawn by {@link #recordAhead}: nothing of this pass is on screen, so nobody hears of it. */
    private boolean mRecordingAhead;

    /**
     * Records the grid's rows while this view is hidden and has none yet, for the {@link RowKeeper}
     * to hold: the first frame that shows a terminal then replays them. Recorded in that frame they
     * took 8 to 17 ms each (pong, 12-23), under the finger that brings the first Workspace in.
     *
     * @return whether it recorded; false when there is nothing to do.
     */
    public boolean recordAhead() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || mRowKeeper == null || mRowKeeperRoot == null
            || mEmulator == null || mRenderer == null || getWidth() <= 0 || getHeight() <= 0
            // A held resize draws a recording of its own: its images are not let go under it.
            || mHeldGridSlackPx >= 0 || mRenderer.holdsRows()) return false;
        android.graphics.RenderNode scratch = new android.graphics.RenderNode("TerminalAhead");
        scratch.setPosition(0, 0, getWidth(), getHeight());
        android.os.Trace.beginSection("Terminal.ahead");
        mRecordingAhead = true;
        try {
            Canvas into = scratch.beginRecording(getWidth(), getHeight());
            try {
                onDraw(into);
            } finally {
                scratch.endRecording();
                // Pixels stay within the image store's budget only while drawn (drawKeptRows).
                mRenderer.dropRowImages();
                scratch.discardDisplayList();
            }
        } finally {
            mRecordingAhead = false;
            android.os.Trace.endSection();
        }
        mRowKeeperRoot.invalidate();
        return mRenderer.holdsRows();
    }

    private void dropRowKeeper() {
        RowKeeper keeper = mRowKeeper;
        View root = mRowKeeperRoot;
        mRowKeeper = null;
        mRowKeeperRoot = null;
        if (keeper == null || root == null) return;
        root.getOverlay().remove(keeper);
        root.invalidate();
        keeper.release();
    }

    /**
     * Tell the emulator whether its output is on screen. Playback is only suspended, never thrown
     * away: the frames and the place in them survive, so scrolling an animation back into view or
     * coming back to its pane picks it up where it would have been.
     */
    private void updateKittyAnimationVisibility() {
        boolean onScreen = !mWallOffScreen && mHiddenBy == 0 && isShown()
            && getWindowVisibility() == View.VISIBLE;
        reportVisibility(onScreen);
        TerminalSession target = onScreen && mEmulator != null ? mTermSession : null;
        if (mKittyAnimatingSession != null && mKittyAnimatingSession != target) {
            TerminalEmulator emulator = mKittyAnimatingSession.getEmulator();
            if (emulator != null) {
                emulator.setKittyAnimationsVisible(false);
                // The emulator outlives this view, so the scroll-position callback has to go with
                // the view or it holds the whole activity through it.
                emulator.setTopRowProvider(null);
            }
        }
        mKittyAnimatingSession = target;
        if (target != null) {
            target.getEmulator().setTopRowProvider(() -> mTopRow);
            target.getEmulator().setKittyAnimationsVisible(true);
        }
    }

    /**
     * Whether the program can be told its pane is visible (DECSET 2033), from the same boolean
     * that pauses kitty animation. Visible is reported at once; hidden only once it has stayed
     * hidden for {@link #HIDDEN_REPORT_DWELL_MS}, and a pending hidden report is dropped when the
     * pane comes back. Repeats of the same answer write nothing, so several inputs changing in one
     * frame give one report.
     */
    private void reportVisibility(boolean visible) {
        boolean comesIn = visible && !mVisibleNow;
        mVisibleNow = visible;
        // Whatever brings it in, a slide, a finger or its app, its first frame is up to date.
        if (comesIn && mScreenMissed) onScreenUpdated();
        if (visible) {
            if (mHiddenReportPending) {
                removeCallbacks(mReportHidden);
                mHiddenReportPending = false;
            }
            if (mReportedVisible != 1) sendVisibility(true);
        } else if (mReportedVisible != 0 && !mHiddenReportPending) {
            mHiddenReportPending = true;
            postDelayed(mReportHidden, HIDDEN_REPORT_DWELL_MS);
        }
    }

    private void sendVisibility(boolean visible) {
        if (mEmulator == null) return;
        mReportedVisible = visible ? 1 : 0;
        mEmulator.onVisibilityChanged(visible);
    }

    /** Whether the pane can be seen right now: the boolean that pauses kitty animation and feeds DECSET 2033. */
    public boolean isPaneOnScreen() {
        return mVisibleNow;
    }

    /**
     * Set or clear one reason the pane cannot be seen ({@code HIDDEN_BY_*}), on top of the wall
     * ({@link #setWallPageOffScreen}) and the view's own visibility. Call it on change only.
     */
    public void setPaneHiddenBy(int source, boolean hidden) {
        int next = hidden ? (mHiddenBy | source) : (mHiddenBy & ~source);
        if (next == mHiddenBy) return;
        mHiddenBy = next;
        updateKittyAnimationVisibility();
    }

    /**
     * Told by the pane wall whenever this view's page crosses fully on or off screen. The wall
     * keeps the Terminal page {@code VISIBLE} throughout, alpha-faded rather than INVISIBLE while
     * away, so this is the only place any of the following actually changes, and it has to do by
     * hand everything {@code onVisibilityChanged}/{@code isShown()} used to give for free:
     * suspend kitty animation playback, stop the cursor blinker invalidating a hidden pane, drop
     * focus so a hardware keyboard cannot type into a place the user cannot see, and pull the pane
     * out of the accessibility tree.
     */
    public void setWallPageOffScreen(boolean offScreen) {
        if (mWallOffScreen == offScreen) return;
        mWallOffScreen = offScreen;
        if (offScreen && isFocused()) clearFocus();
        setImportantForAccessibility(offScreen
            ? IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            : IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        updateKittyAnimationVisibility();
        // The cursor blinker kept toggling its state while away, just without the invalidate that
        // would have drawn it (see TerminalCursorBlinkerRunnable#run); one is owed now so the
        // frame that brings the page back does not show a blink state a frame or two stale.
        if (!offScreen) invalidate();
    }

    /**
     * Refuse focus while the wall keeps this page off screen (see {@link #setWallPageOffScreen}),
     * whichever way it was asked for — a click elsewhere in the pane host, focus search moving
     * across a hardware Tab, or one of this view's own callers. Without this a hidden pane, which
     * is never actually INVISIBLE any more, would still happily take focus back and catch a
     * hardware keyboard's keystrokes nobody can see land.
     */
    @Override
    public boolean requestFocus(int direction, @Nullable android.graphics.Rect previouslyFocusedRect) {
        if (mWallOffScreen) return false;
        return super.requestFocus(direction, previouslyFocusedRect);
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        updateKittyAnimationVisibility();
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        updateKittyAnimationVisibility();
        updateRowKeeper();
    }

    @Override
    protected void onDetachedFromWindow() {
        android.os.Trace.beginSection("Terminal.detached");
        android.os.Trace.endSection();
        super.onDetachedFromWindow();
        // Detaching drops this view's display list, so nothing draws the cached grid any more.
        discardScrollCache();
        dropRowKeeper();
        cancelHoldTimers();
        mHoldGesture.reset();
        releaseHoldDownEvent();
        updateKittyAnimationVisibility();
        clearReflowFrost();
        android.hardware.display.DisplayManager displayManager =
            getContext().getSystemService(android.hardware.display.DisplayManager.class);
        if (displayManager != null) displayManager.unregisterDisplayListener(mDisplayListener);
        if (mAccessibilityManager != null) {
            mAccessibilityManager.removeAccessibilityStateChangeListener(mAccessibilityStateListener);
            mAccessibilityManager.removeTouchExplorationStateChangeListener(mTouchExplorationListener);
        }
        mAccessibilityTextUpdates.cancel();
        if (mTextSelectionCursorController != null) {
            // Might solve the following exception
            // android.view.WindowLeaked: Activity com.termux.app.TermuxActivity has leaked window android.widget.PopupWindow
            stopTextSelectionMode();
            getViewTreeObserver().removeOnTouchModeChangeListener(mTextSelectionCursorController);
            mTextSelectionCursorController.onDetached();
        }
    }

    /**
     * Define functions required for long hold toolbar.
     */
    private final Runnable mShowFloatingToolbar = new Runnable() {

        @RequiresApi(api = Build.VERSION_CODES.M)
        @Override
        public void run() {
            if (getTextSelectionActionMode() != null) {
                // hide off.
                getTextSelectionActionMode().hide(0);
            }
        }
    };

    @RequiresApi(api = Build.VERSION_CODES.M)
    private void showFloatingToolbar() {
        if (getTextSelectionActionMode() != null) {
            int delay = ViewConfiguration.getDoubleTapTimeout();
            postDelayed(mShowFloatingToolbar, delay);
        }
    }

    @RequiresApi(api = Build.VERSION_CODES.M)
    void hideFloatingToolbar() {
        if (getTextSelectionActionMode() != null) {
            removeCallbacks(mShowFloatingToolbar);
            getTextSelectionActionMode().hide(-1);
        }
    }

    public void updateFloatingToolbarVisibility(MotionEvent event) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && getTextSelectionActionMode() != null) {
            switch(event.getActionMasked()) {
                case MotionEvent.ACTION_MOVE:
                    hideFloatingToolbar();
                    break;
                // fall through
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    showFloatingToolbar();
            }
        }
    }
}
