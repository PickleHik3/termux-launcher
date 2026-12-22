package com.termux.app.terminal;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.graphics.Typeface;
import android.os.Build;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatImageButton;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.widget.ImageViewCompat;

import com.google.android.material.color.MaterialColors;
import com.termux.R;
import com.termux.app.statusbar.WindowActivityRing;
import com.termux.shared.termux.TermuxConstants;
import com.termux.terminal.TerminalSession;
import com.termux.view.TerminalRenderer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** One compact app-owned row for the current tmux-style window list. */
public final class TerminalWindowBar extends HorizontalScrollView {

    /**
     * Shared with the terminal surface so both pieces of the window switch settle together.
     * Deliberately unhurried: with the spring-shaped settle curve the pan spends its middle
     * moving fast and its ends easing, so the extra time reads as weight, not lag.
     */
    public static final long WINDOW_SWITCH_ANIMATION_DURATION_MS = 560L;

    public interface OnWindowSelectedListener {
        void onWindowSelected(int index);
    }

    public interface OnCreateWindowListener {
        void onCreateWindow();
    }

    /**
     * The × revealed on the selected chip was tapped. The bar has no idea what a window is — the
     * host closes the one this index stands for, and asks first if it has to.
     */
    public interface OnWindowCloseRequestedListener {
        void onWindowCloseRequested(int index);
    }

    /**
     * A chip was tapped, whatever the tap went on to mean.
     *
     * <p>Separate from {@link OnWindowSelectedListener}, which only hears the taps that change
     * which window is current: the tap that asks the selected chip for its close button is spent
     * on the reveal and never reaches that one. Anything that cares about the gesture rather than
     * about the outcome listens here.
     */
    public interface OnChipTappedListener {
        void onWindowChipTapped(int index);
    }

    /**
     * A window's chip was lifted by a long press, dragged along the bar and dropped at another
     * place in the row. The bar has already let go of it; the host moves the window and hands the
     * row back through {@link #setWindows}. Never called for a drop where the chip was picked up.
     */
    public interface OnWindowChipMovedListener {
        void onWindowChipMoved(int from, int to);
    }

    /**
     * A window chip held still for {@link com.termux.app.wall.pageswitch.MarkControls#HOLD_MS}:
     * the window's controls open, as a held mark's do. The chip is lifted at the same moment, so
     * a hold that then moves along the bar still reorders; a lift over a control acts on the
     * window and puts the chip back. Positions are raw screen x.
     */
    public interface OnWindowChipHeldListener {
        /** Chip {@code index} was held still with the finger at {@code rawX}: the controls open. */
        void onChipHeld(int index, @NonNull View chip, float rawX);

        /**
         * The finger moved to ({@code rawX}, {@code rawY}) while held, pointer {@code pointerId}:
         * true when a control took the rest of the stream (Move's carry), and the bar lets go.
         */
        boolean onHeldMove(float rawX, float rawY, int pointerId);

        /**
         * The finger lifted at {@code rawX}: true when it lifted on a control, which acts (after
         * the bar has let go of the chip) and the chip goes back to its place.
         */
        boolean onHeldLift(float rawX);

        /** The hold ended without a lift (a cancel, the row replaced): the controls go. */
        void onHeldEnd();
    }

    /** Visual label plus a spoken label that does not expose Nerd Font private-use glyphs. */
    public static final class WindowItem {
        @NonNull public final String label;
        @NonNull public final String spokenLabel;
        /** Whether a shell in this window is producing output right now. */
        public final boolean busy;
        /**
         * Whether a shell in this window has rung its bell — a prompt, a permission request, an agent
         * handing its turn back. Shown as a bell after the label, the way Windows Terminal marks a
         * tab; independent of {@link #busy}, since a window can be both working and asking.
         */
        public final boolean attention;
        /**
         * Whether a command in this window finished a real stretch of work while the user was
         * elsewhere. Shown as a tick after the label until the window is visited; a bell outranks
         * it, since a window that is asking is not finished.
         */
        public final boolean done;
        /**
         * Whether that command failed, as its shell reported the status (OSC 133;D). The tick
         * becomes a cross in the attention colour, so a window the user was not watching says
         * whether the work succeeded and not only that it ended. False whenever no status was
         * reported: a shell without integration cannot tell success from failure, and guessing is
         * worse than the plain tick.
         */
        public final boolean doneFailed;
        /**
         * What the shell itself reports about how far along it is, when it does: 0-100 for a
         * percentage, {@link #NO_PERCENTAGE} when it is working without one (or reports nothing).
         * Only read while {@link #busy}.
         */
        public final int progress;
        /** Whether the reported progress is in its error state, so the ring can say so. */
        public final boolean progressError;
        /**
         * What an AI coding agent in this window is doing, rolled up over its panes, or null when
         * none of them is running one. Not drawn on its own: it drives the ring and the chip's
         * mark in place of the shell's bell and busy reading, see {@link TerminalWindowBar#markFor}.
         */
        @Nullable public final AgentStatus.State agentState;
        /**
         * The app's own mark for a Display-place window: its desktop icon reduced to a
         * single-colour silhouette, which the chip tints like the process glyph. Null everywhere
         * else, and for a window whose {@code WM_CLASS} matches no installed app — the chip then
         * draws its generic glyph.
         */
        @Nullable public final Bitmap icon;

        /** Whether this is a Home float's chip while the float is minimised (#91). */
        public final boolean minimised;

        /**
         * What a program in this window reports about itself, rolled up over its panes, or null
         * when none does (or only idle). While set, the pill shows its text in place of the title.
         */
        @Nullable public final Status status;

        /** A program's own status as the pill shows it. */
        public static final class Status {
            public enum Kind { WORKING, BLOCKED, DONE, ERROR }

            @NonNull public final Kind kind;
            /** The whole reading, such as "claude needs input 40%": what the pill is read out as. */
            @NonNull public final String text;
            /** What the pill shows, such as "claude 40%": the colour says the rest. */
            @NonNull public final String pill;

            public Status(@NonNull Kind kind, @NonNull String text) {
                this(kind, text, text);
            }

            public Status(@NonNull Kind kind, @NonNull String text, @NonNull String pill) {
                this.kind = kind;
                this.text = text;
                this.pill = pill.isEmpty() ? text : pill;
            }

            @Override
            public boolean equals(@Nullable Object other) {
                if (this == other) return true;
                if (!(other instanceof Status)) return false;
                Status that = (Status) other;
                return kind == that.kind && text.equals(that.text) && pill.equals(that.pill);
            }

            @Override
            public int hashCode() {
                return 31 * (31 * kind.hashCode() + text.hashCode()) + pill.hashCode();
            }
        }

        public static final int NO_PERCENTAGE = -1;
        /** A minimised float's chip, as an alpha: reduced emphasis against an open window's. */
        public static final float MINIMISED_ALPHA = 0.75f;
        /** The dot a minimised float's chip wears, its diameter. */
        public static final float MINIMISED_DOT_DP = 4f;

        public WindowItem(@NonNull String label, @NonNull String spokenLabel) {
            this(label, spokenLabel, false, false);
        }

        public WindowItem(@NonNull String label, @NonNull String spokenLabel, boolean busy) {
            this(label, spokenLabel, busy, false);
        }

        public WindowItem(@NonNull String label, @NonNull String spokenLabel, boolean busy,
                          boolean attention) {
            this(label, spokenLabel, busy, attention, NO_PERCENTAGE, false, false);
        }

        public WindowItem(@NonNull String label, @NonNull String spokenLabel, boolean busy,
                          boolean attention, int progress, boolean progressError) {
            this(label, spokenLabel, busy, attention, progress, progressError, false);
        }

        public WindowItem(@NonNull String label, @NonNull String spokenLabel, boolean busy,
                          boolean attention, int progress, boolean progressError, boolean done) {
            this(label, spokenLabel, busy, attention, progress, progressError, done, false);
        }

        public WindowItem(@NonNull String label, @NonNull String spokenLabel, boolean busy,
                          boolean attention, int progress, boolean progressError, boolean done,
                          boolean doneFailed) {
            this(label, spokenLabel, busy, attention, progress, progressError, done, doneFailed,
                null);
        }

        public WindowItem(@NonNull String label, @NonNull String spokenLabel, boolean busy,
                          boolean attention, int progress, boolean progressError, boolean done,
                          boolean doneFailed, @Nullable AgentStatus.State agentState) {
            this(label, spokenLabel, busy, attention, progress, progressError, done, doneFailed,
                agentState, null);
        }

        public WindowItem(@NonNull String label, @NonNull String spokenLabel, boolean busy,
                          boolean attention, int progress, boolean progressError, boolean done,
                          boolean doneFailed, @Nullable AgentStatus.State agentState,
                          @Nullable Bitmap icon) {
            this(label, spokenLabel, busy, attention, progress, progressError, done, doneFailed,
                agentState, icon, false);
        }

        public WindowItem(@NonNull String label, @NonNull String spokenLabel, boolean busy,
                          boolean attention, int progress, boolean progressError, boolean done,
                          boolean doneFailed, @Nullable AgentStatus.State agentState,
                          @Nullable Bitmap icon, boolean minimised) {
            this(label, spokenLabel, busy, attention, progress, progressError, done, doneFailed,
                agentState, icon, minimised, null);
        }

        public WindowItem(@NonNull String label, @NonNull String spokenLabel, boolean busy,
                          boolean attention, int progress, boolean progressError, boolean done,
                          boolean doneFailed, @Nullable AgentStatus.State agentState,
                          @Nullable Bitmap icon, boolean minimised, @Nullable Status status) {
            this.status = status;
            this.minimised = minimised;
            this.label = label;
            this.spokenLabel = spokenLabel;
            this.busy = busy;
            this.attention = attention;
            this.progress = progress;
            this.progressError = progressError;
            this.done = done;
            this.doneFailed = doneFailed;
            this.agentState = agentState;
            this.icon = icon;
        }

        /**
         * A copy carrying the activity states. A copy method rather than more constructor arguments on
         * every factory, so itemFor / itemForResolved / truncateFile and their tests stay as they
         * are.
         */
        @NonNull
        public WindowItem withBusy(boolean busy) {
            return busy == this.busy ? this
                : new WindowItem(label, spokenLabel, busy, attention, progress, progressError, done,
                    doneFailed, agentState, icon, minimised, status);
        }

        @NonNull
        public WindowItem withAttention(boolean attention) {
            return attention == this.attention ? this
                : new WindowItem(label, spokenLabel, busy, attention, progress, progressError, done,
                    doneFailed, agentState, icon, minimised, status);
        }

        @NonNull
        public WindowItem withDone(boolean done) {
            return withDone(done, done && doneFailed);
        }

        /** @param failed the finished command's own verdict; only meaningful while {@code done}. */
        @NonNull
        public WindowItem withDone(boolean done, boolean failed) {
            return done == this.done && failed == this.doneFailed ? this
                : new WindowItem(label, spokenLabel, busy, attention, progress, progressError, done,
                    failed, agentState, icon, minimised, status);
        }

        /** The shell's own progress report; {@link #NO_PERCENTAGE} for indeterminate. */
        @NonNull
        public WindowItem withProgress(int progress, boolean progressError) {
            return progress == this.progress && progressError == this.progressError ? this
                : new WindowItem(label, spokenLabel, busy, attention, progress, progressError, done,
                    doneFailed, agentState, icon, minimised, status);
        }

        /** The rolled-up agent reading for this window's panes; null leaves it to the shell. */
        @NonNull
        public WindowItem withAgentState(@Nullable AgentStatus.State agentState) {
            return agentState == this.agentState ? this
                : new WindowItem(label, spokenLabel, busy, attention, progress, progressError, done,
                    doneFailed, agentState, icon, minimised, status);
        }

        /**
         * The app icon a Display window's chip wears; null draws the generic glyph. A copy rather
         * than another constructor argument, so the item can be built from the window list before
         * the icon has been resolved off the main thread and re-attached when it arrives.
         */
        @NonNull
        public WindowItem withIcon(@Nullable Bitmap icon) {
            return icon == this.icon ? this
                : new WindowItem(label, spokenLabel, busy, attention, progress, progressError, done,
                    doneFailed, agentState, icon, minimised, status);
        }

        /**
         * The chip of a Home float: the label carries the float's page, as the page dots count it,
         * and the spoken label says what it is ({@code spokenMark}, such as "Home float, page 2").
         */
        @NonNull
        public WindowItem withHomeFloat(int page, @NonNull String spokenMark) {
            return new WindowItem(label + HomeFloatPolicy.chipPageMark(page),
                spokenLabel + ", " + spokenMark, busy, attention, progress, progressError, done,
                doneFailed, agentState, icon, minimised, status);
        }

        /**
         * A minimised Home float's chip (#91): drawn at {@link #MINIMISED_ALPHA} with a small dot
         * ({@link #MINIMISED_DOT_DP}), the way the old run strip marked a parked float. The
         * spoken label already says it, so this is the sighted reading only.
         */
        @NonNull
        public WindowItem withMinimised(boolean minimised) {
            return minimised == this.minimised ? this
                : new WindowItem(label, spokenLabel, busy, attention, progress, progressError, done,
                    doneFailed, agentState, icon, minimised, status);
        }

        /** A program's own status; null leaves the pill to the title and the shell's marks. */
        @NonNull
        public WindowItem withStatus(@Nullable Status status) {
            return java.util.Objects.equals(status, this.status) ? this
                : new WindowItem(label, spokenLabel, busy, attention, progress, progressError, done,
                    doneFailed, agentState, icon, minimised, status);
        }

        /** The alpha this chip rests at: dimmed while it is a minimised float's. */
        public float restAlpha() {
            return minimised ? MINIMISED_ALPHA : 1f;
        }

        /** Whether the two would draw the same marks. Labels are compared separately. */
        boolean sameActivity(@NonNull WindowItem other) {
            return busy == other.busy && attention == other.attention && done == other.done
                && doneFailed == other.doneFailed
                && progress == other.progress && progressError == other.progressError
                && agentState == other.agentState && icon == other.icon
                && minimised == other.minimised
                && java.util.Objects.equals(status, other.status);
        }

        /**
         * Value equality over everything a chip draws or speaks, so a list of these is a cheap
         * content key: a view that is handed the same windows again can tell it has nothing to do
         * without knowing what any of the fields mean. Labels plus {@link #sameActivity}, which
         * together cover every field.
         *
         * <p>The icon is compared by identity, exactly as {@code sameActivity} does: the resolver
         * hands back the same bitmap while nothing has moved, and comparing a few hundred kilobytes
         * of pixels on a path that runs several times a second would cost more than the rebuild it
         * is meant to save.
         */
        @Override
        public boolean equals(@Nullable Object other) {
            if (this == other) return true;
            if (!(other instanceof WindowItem)) return false;
            WindowItem that = (WindowItem) other;
            return label.equals(that.label) && spokenLabel.equals(that.spokenLabel)
                && sameActivity(that);
        }

        @Override
        public int hashCode() {
            // The icon is left out deliberately: equal items always hash equal, and two items that
            // differ only by bitmap identity are rare enough not to be worth an identity hash.
            int hash = label.hashCode();
            hash = 31 * hash + spokenLabel.hashCode();
            hash = 31 * hash + (busy ? 1 : 0);
            hash = 31 * hash + (attention ? 1 : 0);
            hash = 31 * hash + (done ? 1 : 0);
            hash = 31 * hash + (doneFailed ? 1 : 0);
            hash = 31 * hash + (minimised ? 1 : 0);
            hash = 31 * hash + progress;
            hash = 31 * hash + (progressError ? 1 : 0);
            hash = 31 * hash + (agentState == null ? 0 : agentState.hashCode());
            hash = 31 * hash + (status == null ? 0 : status.hashCode());
            return hash;
        }
    }

    /**
     * The one word a user reads for an agent's state, here and in the sessions browser. Product
     * copy: "Working", "Needs you", "Idle" — never the mechanism behind the reading.
     */
    @Nullable
    public static String agentStateWord(@NonNull Context context,
                                        @Nullable AgentStatus.State state) {
        if (state == null) return null;
        switch (state) {
            case WORKING: return context.getString(R.string.termux_agent_state_working);
            case BLOCKED: return context.getString(R.string.termux_agent_state_blocked);
            default: return context.getString(R.string.termux_agent_state_idle);
        }
    }

    /**
     * The × the selected chip grows on its trailing side, in dp, and the target a thumb gets for
     * it through the status row's touch delegate.
     */
    private static final float CLOSE_SEGMENT_DP = ChipWatermarkGeometry.CLOSE_SEGMENT_DP;
    private static final float CLOSE_TARGET_DP = 24f;
    /** The hairline before the × keeps this much of the selected outline's alpha. */
    private static final float CLOSE_DIVIDER_ALPHA = .45f;

    private final SelectionStrip mTabs;

    /** Live chip strip, excluding the separate create button. */
    public View chipStripView() { return mTabs; }

    @Nullable private OnWindowSelectedListener mSelectionListener;
    @Nullable private OnChipTappedListener mChipTapListener;
    @Nullable private OnCreateWindowListener mCreateListener;
    @Nullable private OnWindowCloseRequestedListener mCloseListener;
    /** Which chip is offering its ×, and for how much longer. */
    private final ChipRevealPolicy mReveal = new ChipRevealPolicy();
    /**
     * The × itself. Built at the first reveal and kept from then on, hidden between reveals rather
     * than added and removed: a chip row that gains and loses a child on every tap cannot be
     * reused across a refresh, and a rebuilt row loses the selection slide.
     */
    @Nullable private AppCompatImageButton mCloseButton;
    @Nullable private Runnable mRevealTimeout;
    /** The × opening or closing its segment of the chip; null while it is at rest. */
    @Nullable private ValueAnimator mCloseRevealAnimator;
    /** Whether the status row's touch delegate is the one this bar put there. */
    private boolean mOwnsTouchDelegate;
    private final int mTouchSlop;
    private boolean mGestureHorizontal;
    private boolean mGestureRejected;
    private float mTouchDownX;
    private float mTouchDownY;
    /** The DOWN time of the stream being tracked, so a DOWN seen twice is set up once. */
    private long mStreamDownTime = -1L;
    private int mSelectedIndex = -1;
    /** See {@link #setSelectedChipOffersClose}; true off Home. */
    private boolean mSelectedChipOffersClose = true;
    @NonNull private List<WindowItem> mItems = new ArrayList<>();
    private Typeface mTerminalTypeface = Typeface.MONOSPACE;
    /** The terminal's symbol_map ranges, so a tab label's icon is drawn by the face that has it. */
    @NonNull private TerminalRenderer.SymbolMap[] mSymbolMaps = new TerminalRenderer.SymbolMap[0];
    private boolean mCapsuleSurface;
    private float mStatusBarRadiusPx;
    private int mSelectedTextColor;
    private int mUnselectedTextColor;
    private int mUnselectedFillColor;
    private int mUnselectedStrokeColor;
    private int mSelectedFillColor;
    private int mSelectedStrokeColor;
    private int mGlyphColor;
    private int mUnselectedHaloColor;
    private int mSelectedHaloColor;
    private int mBusyColor;
    private int mAttentionColor;
    private int mDoneColor;
    @Nullable private Integer mPlaceAccent;
    /**
     * Who says what this bar is standing on, or null when nothing can measure it — a preview, a
     * test, a bar the activity has not dressed yet. Null keeps the authored palette exactly as it
     * was: every measured colour here is additive.
     */
    @Nullable private com.termux.app.chrome.ChromeInk mChromeInk;
    /** The band as last measured, or null while nothing has been. */
    @Nullable private WindowChipInk.Palette mGlassPalette;
    /** The sample generation and the band rect {@link #mGlassPalette} was measured for. */
    private int mGlassGeneration = -1;
    @NonNull private final android.graphics.Rect mGlassBandRect = new android.graphics.Rect();
    @NonNull private final android.graphics.Rect mGlassMeasuredRect = new android.graphics.Rect();
    /** Whether the strip ends with the plus that opens a new window. */
    private boolean mCreateButtonShown = true;
    @Nullable private ValueAnimator mSelectionAnimator;
    /**
     * The clock the breathing chips redraw on, at 4 Hz. A timer rather than a {@link
     * ValueAnimator}: an animator asks the Choreographer for a callback every vsync for as long as
     * any shell is working, which on a 120 Hz panel kept the whole launcher drawing at 120 fps for
     * one chip. The breath's level comes from the clock either way, so the tick only decides how
     * many steps it visits.
     */
    @Nullable private Runnable mBreathTick;
    /**
     * Window visibility as last reported, rather than read from getWindowVisibility(): the framework
     * dispatches this during attach, and reading it keeps the animator honest without depending on
     * a ViewRootImpl the view may not have yet.
     */
    private boolean mWindowVisible = true;
    /** The chip whose fresh × should be scrolled into view on the next layout pass. */
    private int mPendingRevealScroll = ChipRevealPolicy.NONE;
    /** The chip that just became the current window, to be scrolled into view on the next layout. */
    private int mPendingSelectedScroll = -1;
    /** The strip easing to a chip; the finger takes over from it the moment it lands. */
    @Nullable private ValueAnimator mScrollAnimator;
    /**
     * How far the chips feather out where they run past the viewport: at the readings' end while
     * there are more to the right, at the badge's end once the row is scrolled.
     */
    static final float OVERFLOW_FADE_DP = 16f;
    private boolean mAttached;

    // --- Reordering: a long press lifts a window's chip, a drag along the bar moves it. ---

    /** How far past a neighbour's centre the lifted chip's centre goes before they swap. */
    private static final float REORDER_MARGIN_DP = 6f;
    /** The lifted chip grows by this much and stands this far above the row. */
    private static final float LIFT_SCALE = 1.06f;
    private static final float LIFT_ELEVATION_DP = 4f;
    /** The other chips parting, and the lifted one settling into its slot on release. */
    private static final long PART_MS = 160L;
    /** The scrolling zone at each end of an overflowing bar, and its fastest step per frame. */
    private static final float AUTO_SCROLL_EDGE_DP = 32f;
    private static final float AUTO_SCROLL_STEP_DP = 6f;

    @Nullable private OnWindowChipMovedListener mMoveListener;
    @Nullable private OnWindowChipHeldListener mHeldListener;
    /** The held listener opened its controls for the lift under way. */
    private boolean mHeldOpen;
    /** How many chips, from the first, stand for the Terminal's windows and so can be moved. */
    private int mMovableChipCount;
    /** The long press that lifts {@link #mPendingLiftIndex}, armed at DOWN on a movable chip. */
    @Nullable private Runnable mPendingLift;
    private int mPendingLiftIndex = -1;
    /** The chip being dragged, or -1. */
    private int mLiftedIndex = -1;
    /** The index the lifted chip would drop at now. */
    private int mLiftHover = -1;
    /** Swallow the rest of a stream whose chip was lifted, even after the chip went back. */
    private boolean mLiftOwnsStream;
    /** The finger's last x in this bar's own coordinates, while a stream is live. */
    private float mLastTouchX;
    /** The finger's x in the strip minus the lifted chip's resting left, so the chip never jumps. */
    private float mLiftGrab;
    /** Every chip's resting edges at the lift, in row order (mirrored for a right-to-left bar). */
    @NonNull private int[] mRestLefts = new int[0];
    @NonNull private int[] mRestRights = new int[0];
    @Nullable private ValueAnimator mPartAnimator;
    @Nullable private Runnable mAutoScrollTick;

    public TerminalWindowBar(Context context, AttributeSet attrs) {
        super(context, attrs);
        setHorizontalScrollBarEnabled(false);
        setFillViewport(false);
        setClipToPadding(true);
        setClipChildren(true);
        setOverScrollMode(OVER_SCROLL_NEVER);
        // The scroll view's own fading edges grow with how much is hidden past each end, so a row
        // that fits draws none and a row that overflows by a few pixels feathers only a little.
        setHorizontalFadingEdgeEnabled(true);
        setFadingEdgeLength(dp(OVERFLOW_FADE_DP));
        mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        // The parent already supplies the intended gap after the session indicator. A second
        // leading inset here made that gap look like trailing padding owned by the session chip.
        // The trailing end is the status row's to set (setTrailingGapPx): the chips stop one gap
        // short of the readings, and how much of that gap is the bar's depends on the readings.
        setPaddingRelative(0, dp(2), 0, dp(2));
        mTabs = new SelectionStrip(context);
        mTabs.setGravity(Gravity.CENTER_VERTICAL);
        mTabs.setOrientation(LinearLayout.HORIZONTAL);
        mTabs.setClipChildren(true);
        mTabs.setClipToPadding(true);
        addView(mTabs, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT));
        reloadTerminalTypeface();
        updatePalette();
    }

    /**
     * The space the bar keeps after its last visible chip, inside its own bounds, so the chips'
     * viewport stops there. Returns whether it changed, so a measuring parent knows to measure
     * again.
     */
    public boolean setTrailingGapPx(int px) {
        mTrailingGapPx = Math.max(0, px);
        return applySidePadding();
    }

    /** The status row's trailing gap, before the screen's corners are added to it. */
    private int mTrailingGapPx;
    /** The window's camera box and corners while Full screen; null outside it. */
    @Nullable private com.termux.app.statusbar.StatusRowKeepOut.Screen mScreenKeepOut;
    /** The answer the bar's padding was last made for. */
    @NonNull private com.termux.app.statusbar.StatusRowKeepOut.Answer mKeepOut =
        com.termux.app.statusbar.StatusRowKeepOut.Answer.NONE;

    /**
     * The window's camera box and corner radii, handed over only while Full screen (null outside
     * it, which leaves the bar as it always was). Where the bar stands in that window's top band,
     * its ends step in from the screen's corners. Compared first, so the host may hand it over on
     * every insets pass.
     */
    public void setScreenKeepOut(@Nullable com.termux.app.statusbar.StatusRowKeepOut.Screen screen) {
        if (mScreenKeepOut == null ? screen == null : mScreenKeepOut.equals(screen)) return;
        mScreenKeepOut = screen;
        if (onWindowLaidOutForKeepOut()) requestLayout();
    }

    /** For tests: the answer the bar's padding is made for now. */
    @NonNull
    com.termux.app.statusbar.StatusRowKeepOut.Answer keepOut() {
        return mKeepOut;
    }

    /**
     * Re-reads the answer for where the bar stands at rest (translations left out) and pads the
     * bar for it. A pane that moves under the bar (Full screen lifting it to the top) leaves the
     * bar's own frame as it was, so this is asked after every window layout as well.
     *
     * @return whether the padding changed
     */
    private boolean onWindowLaidOutForKeepOut() {
        int x = 0;
        int y = 0;
        View view = this;
        while (true) {
            x += view.getLeft();
            y += view.getTop();
            android.view.ViewParent parent = view.getParent();
            if (!(parent instanceof View)) break;
            View up = (View) parent;
            x -= up.getScrollX();
            y -= up.getScrollY();
            view = up;
        }
        com.termux.app.statusbar.StatusRowKeepOut.Answer answer = getWidth() <= 0
            ? com.termux.app.statusbar.StatusRowKeepOut.Answer.NONE
            : WindowBarKeepOut.answer(mScreenKeepOut, view.getWidth(), view.getHeight(), x, y,
                x + getWidth(), y + getHeight());
        if (answer.equals(mKeepOut)) return false;
        mKeepOut = answer;
        return applySidePadding();
    }

    private final android.view.ViewTreeObserver.OnGlobalLayoutListener mKeepOutLaidOut = () -> {
        if (onWindowLaidOutForKeepOut()) requestLayout();
    };

    /** Pads the bar's sides for the corners plus the trailing gap; whether anything changed. */
    private boolean applySidePadding() {
        int[] sides = WindowBarKeepOut.sidePaddingPx(mKeepOut, mTrailingGapPx,
            getLayoutDirection() == LAYOUT_DIRECTION_RTL);
        if (getPaddingLeft() == sides[0] && getPaddingRight() == sides[1]) return false;
        setPadding(sides[0], getPaddingTop(), sides[1], getPaddingBottom());
        return true;
    }

    /**
     * The chips' own width at rest, as last measured: the close button a chip may be offering is
     * left out, since it comes and goes on a tap.
     */
    public int restingContentWidthPx() {
        return Math.max(0, mTabs.getMeasuredWidth() - mTabs.closeExtentPx());
    }

    /**
     * Whether the selected chip's window is on screen on {@code page}: on the Terminal and the
     * Display it is; on Home and the Assistant the chip stands for a window to go to.
     */
    public static boolean selectedChipOnScreen(@Nullable com.termux.app.page.PageKind page) {
        return page == com.termux.app.page.PageKind.TERMINAL
            || page == com.termux.app.page.PageKind.DISPLAY;
    }

    /**
     * Whether a tap on the selected chip offers its ×: on the Terminal, where that window is on
     * screen. On Home the same chip stands for the window in front of the row, which a tap brings
     * on screen instead (the selected chip could not be reached from Home at all, #90).
     */
    public void setSelectedChipOffersClose(boolean offers) {
        if (mSelectedChipOffersClose == offers) return;
        mSelectedChipOffersClose = offers;
        if (!offers) {
            mReveal.onTouchElsewhere();
            applyReveal();
        }
    }

    public void setOnWindowSelectedListener(@Nullable OnWindowSelectedListener listener) {
        mSelectionListener = listener;
    }

    public void setOnCreateWindowListener(@Nullable OnCreateWindowListener listener) {
        mCreateListener = listener;
    }

    public void setOnWindowCloseRequestedListener(@Nullable OnWindowCloseRequestedListener listener) {
        mCloseListener = listener;
    }

    /** Whether the strip offers the plus; a place with nothing to add leaves it out. */
    public void setCreateButtonShown(boolean shown) {
        if (mCreateButtonShown == shown) return;
        mCreateButtonShown = shown;
        for (int i = mTabs.getChildCount() - 1; i >= 0; i--) {
            View child = mTabs.getChildAt(i);
            if (child != mCloseButton && child instanceof AppCompatImageButton) mTabs.removeViewAt(i);
        }
        if (shown) addCreateButton(mItems.isEmpty());
    }

    /**
     * The plus at the end of the strip, or null when this place is not offering one. Same test the
     * strip uses to take it away again, so the two can never disagree about which child it is.
     */
    @Nullable
    public View createWindowButtonView() {
        if (!mCreateButtonShown) return null;
        for (int i = mTabs.getChildCount() - 1; i >= 0; i--) {
            View child = mTabs.getChildAt(i);
            if (child != mCloseButton && child instanceof AppCompatImageButton) return child;
        }
        return null;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        // A finger that lands on a pill gives the pill its DOWN; the strip only meets the stream
        // when it intercepts a sideways move. Its bookkeeping has to start at the DOWN either way.
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) beginStream(event);
        // A lifted chip takes the stream from the chip view itself: it gets its CANCEL, so the
        // long press never also lands as a tap, and every event from here on is the drag's.
        // Handled here as well as in onTouchEvent, since the event that is intercepted is the one
        // onTouchEvent never sees — and it can be the release.
        if (mLiftOwnsStream) {
            onLiftedStreamEvent(event);
            return true;
        }
        trackPendingLift(event);
        return super.onInterceptTouchEvent(event);
    }

    /** Reset everything a finger's stream carries; once per DOWN, whichever path sees it first. */
    private void beginStream(MotionEvent event) {
        if (mStreamDownTime == event.getDownTime()) return;
        mStreamDownTime = event.getDownTime();
        mLastTouchRawX = event.getRawX();
        mTouchDownX = event.getX();
        mTouchDownY = event.getY();
        mLastTouchX = event.getX();
        mGestureHorizontal = false;
        mGestureRejected = false;
        // A chip still settling from the last drop lands now, before anything reads the row.
        if (mPartAnimator != null && mLiftedIndex < 0) mPartAnimator.end();
        mLiftOwnsStream = false;
        cancelPendingLift();
        armPendingLift(event);
        cancelScrollAnimation();
        mReveal.onTouchDown();
        // A finger that lands anywhere but on the chip offering its × puts it away — including the
        // one that is on its way to the plus, or to the bar's empty end. The × itself lives inside
        // the chip's own bounds, so the tap that closes a window survives this.
        if (!isInsideRevealedChip(event)) {
            mReveal.onTouchElsewhere();
            applyReveal();
        }
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            beginStream(event);
            return super.onTouchEvent(event);
        }
        if (mLiftOwnsStream) {
            onLiftedStreamEvent(event);
            return true;
        }
        trackPendingLift(event);
        if (action == MotionEvent.ACTION_MOVE) {
            float totalX = event.getX() - mTouchDownX;
            float totalY = event.getY() - mTouchDownY;
            if (!mGestureHorizontal && !mGestureRejected) {
                if (Math.abs(totalY) > mTouchSlop && Math.abs(totalY) >= Math.abs(totalX)) {
                    mGestureRejected = true;
                    // The status bar's pull. Like a chip scroll it is a drag, not a tap, so it
                    // neither reveals a × nor leaves one behind when the finger lifts.
                    mReveal.onScrollStarted();
                    applyReveal();
                } else if (Math.abs(totalX) > mTouchSlop
                    && Math.abs(totalX) > Math.abs(totalY) * 1.2f) {
                    mGestureHorizontal = true;
                    mReveal.onScrollStarted();
                    applyReveal();
                }
            }
            // Past the last chip the strip just stops: paging the wall is the border drag's job.
            return super.onTouchEvent(event);
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            boolean handled = super.onTouchEvent(event);
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
            mStreamDownTime = -1L;
            mGestureHorizontal = false;
            mGestureRejected = false;
            return handled;
        }
        return super.onTouchEvent(event);
    }

    /**
     * The pills' shape. The caller resolves it — the status row's own chip-radius knob, falling back
     * to the bar's shape while that knob is untouched — so a Docked bar can carry rounded pills and
     * the sessions indicator beside them can never disagree about the number.
     */
    public void setSurfaceStyle(boolean capsule, float statusBarRadiusPx) {
        float radius = Math.max(0f, statusBarRadiusPx);
        if (mCapsuleSurface == capsule && mStatusBarRadiusPx == radius) return;
        mCapsuleSurface = capsule;
        mStatusBarRadiusPx = radius;
        updatePalette();
        applyTabSurfaceStyle();
    }

    public void setWindows(@NonNull List<WindowItem> items, int selectedIndex) {
        boolean typefaceChanged = reloadTerminalTypeface();
        // sameActivity has to be part of the guard: an activity-only flip changes neither the
        // labels nor the selection, so without it the new state would be silently dropped here.
        if (!typefaceChanged && selectedIndex == mSelectedIndex && sameItems(mItems, items)
            && sameActivity(mItems, items)) return;
        int previousSelected = mSelectedIndex;
        if (previousSelected >= 0 && selectedIndex != previousSelected) {
            // Diagnostic for the chip highlight jumping on its own (2026-10-22): who refreshed
            // the bar with a different current window. Remove once the cause is known.
            android.util.Log.w("TermuxWindowBar", "selection " + previousSelected + " -> "
                + selectedIndex + " items=" + items.size(), new Throwable("window bar selection"));
        }
        // A × belongs to one window of one list. A different list, or the same list with the
        // selection somewhere else, is no longer the row it was revealed on.
        if (!sameItems(mItems, items)) mReveal.onItemsChanged();
        else if (selectedIndex != mSelectedIndex) mReveal.onSelectionChanged();
        // sameItems deliberately still compares labels only, so starting a command keeps
        // canReuseTabs true: re-inflating the pill row would also kill the selection slide.
        boolean canReuseTabs = !typefaceChanged && sameItems(mItems, items)
            && mTabs.getChildCount()
                == items.size() + (mCreateButtonShown ? 1 : 0) + closeButtonChildCount();
        mSelectedIndex = selectedIndex;
        mItems = new ArrayList<>(items);
        updatePalette();
        if (canReuseTabs) {
            applyActivityStates(false);
            applyTabContentDescriptions();
            if (previousSelected >= 0 && previousSelected != selectedIndex) {
                animateSelectionSlide(previousSelected, selectedIndex);
            } else {
                cancelSelectionAnimation();
                mTabs.snapSelection(selectedIndex);
                applyStableTabSelection();
            }
            applyReveal();
            // Only a new current window moves the row: a refresh of the same one (a ring turning,
            // a title changing) leaves wherever the finger scrolled it.
            if (previousSelected != selectedIndex) scrollSelectedIntoView(selectedIndex);
            return;
        }

        cancelSelectionAnimation();
        // The chip views are about to be replaced: a chip in the finger or settling into its slot
        // belongs to the row that is going away, so it is let go without a move.
        abandonLift();
        mTabs.removeAllViews();
        for (int i = 0; i < items.size(); i++) {
            final int index = i;
            WindowItem item = items.get(i);
            boolean selected = i == selectedIndex;
            TextView tab = createTab(item, selected);
            tab.setOnClickListener(v -> onChipTapped(index));
            // A long press on any chip is the bar's. One that cannot lift (a Home float's, the
            // Display's) is swallowed here, so it never reaches the terminal's text selection.
            tab.setOnLongClickListener(v -> !canLiftChip(index));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT);
            if (i > 0) params.setMarginStart(dp(3));
            mTabs.addView(tab, params);
        }
        if (mCreateButtonShown) addCreateButton(items.isEmpty());
        mTabs.setWindowCount(items.size());
        updateBusyAnimator();
        applyTabContentDescriptions();
        mTabs.snapSelection(selectedIndex);
        applyStableTabSelection();
        applyReveal();
        scrollSelectedIntoView(selectedIndex);
    }

    /**
     * A chip was tapped. The first tap on any chip selects it, as it always has; a tap on the chip
     * that is already selected asks for its × instead, and a second one takes it back.
     */
    private void onChipTapped(int index) {
        if (mChipTapListener != null) mChipTapListener.onWindowChipTapped(index);
        // On Home the selected chip is the row's front window, which is not on screen: a tap on
        // it travels to the window rather than offering its ×, so the selection is passed as
        // "none" and the reveal only puts away whatever it was showing.
        boolean spentOnTheClose = mReveal.onChipTap(index,
            mSelectedChipOffersClose ? mSelectedIndex : -1, SystemClock.uptimeMillis());
        applyReveal();
        if (spentOnTheClose) return;
        if (mSelectionListener != null) mSelectionListener.onWindowSelected(index);
    }

    // --- Reordering ---------------------------------------------------------------------------
    //
    // A long press on a window's chip lifts it; the finger then carries it along the bar, the
    // other chips part to show where it would land, and the release drops it there. Where things
    // go is WindowReorderPolicy's to say; this only measures the chips and moves their views, by
    // translation, so nothing above the bar is laid out again while the finger moves.

    /** The window chips, which are the strip's first children: the plus and the × come after. */
    private int chipCount() {
        return Math.min(mItems.size(), mTabs.getChildCount());
    }

    /** Which chips may move, as the policy reads it: the first {@link #mMovableChipCount}. */
    @NonNull
    private boolean[] movableMask(int count) {
        boolean[] mask = new boolean[count];
        for (int i = 0; i < count && i < mMovableChipCount; i++) mask[i] = true;
        return mask;
    }

    private boolean isRtl() {
        return getLayoutDirection() == LAYOUT_DIRECTION_RTL;
    }

    /** {@code barX}, in this bar's own coordinates, in the strip's. */
    private float stripX(float barX) {
        return barX + getScrollX() - mTabs.getLeft();
    }

    /** The window chip under {@code barX}, or -1. */
    private int chipIndexAt(float barX) {
        float x = stripX(barX);
        int count = chipCount();
        for (int i = 0; i < count; i++) {
            View chip = mTabs.getChildAt(i);
            if (x >= chip.getLeft() && x < chip.getRight()) return i;
        }
        return -1;
    }

    /** Whether a long press on chip {@code index} would lift it, as the policy reads it. */
    private boolean canLiftChip(int index) {
        int count = chipCount();
        return mMoveListener != null
            && WindowReorderPolicy.canLift(index, count, movableMask(count));
    }

    /** A DOWN on a chip that can move starts the long press that lifts it. */
    private void armPendingLift(@NonNull MotionEvent event) {
        if (mMoveListener == null || mLiftedIndex >= 0) return;
        int count = chipCount();
        int index = chipIndexAt(event.getX());
        if (!WindowReorderPolicy.canLift(index, count, movableMask(count))) return;
        mPendingLiftIndex = index;
        mPendingLift = () -> {
            mPendingLift = null;
            int lift = mPendingLiftIndex;
            mPendingLiftIndex = -1;
            liftChip(lift);
        };
        // A still hold opens the window's controls with the lift, at the marks' hold time.
        postDelayed(mPendingLift, mHeldListener != null
            ? com.termux.app.wall.pageswitch.MarkControls.HOLD_MS
            : ViewConfiguration.getLongPressTimeout());
    }

    private void cancelPendingLift() {
        if (mPendingLift != null) removeCallbacks(mPendingLift);
        mPendingLift = null;
        mPendingLiftIndex = -1;
    }

    /** A finger that travels before the long press lands is a scroll or a pull, never a lift. */
    private void trackPendingLift(@NonNull MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_MOVE) {
            mLastTouchX = event.getX();
            mLastTouchRawX = event.getRawX();
            if (mPendingLift != null && (Math.abs(event.getX() - mTouchDownX) > mTouchSlop
                || Math.abs(event.getY() - mTouchDownY) > mTouchSlop)) {
                cancelPendingLift();
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
            || action == MotionEvent.ACTION_POINTER_DOWN) {
            cancelPendingLift();
        }
    }

    /** The long press landed: the chip rises into the finger and the stream is the drag's. */
    private void liftChip(int index) {
        int count = chipCount();
        if (mLiftedIndex >= 0 || mStreamDownTime < 0
            || !WindowReorderPolicy.canLift(index, count, movableMask(count))) return;
        // The row has to stand at rest to be measured: the × folds away (it pushes the chips
        // after it along) and an easing scroll stops where it is.
        mReveal.hide();
        applyReveal();
        cancelScrollAnimation();
        if (mPartAnimator != null) mPartAnimator.end();
        int width = mTabs.getWidth();
        boolean rtl = isRtl();
        mRestLefts = new int[count];
        mRestRights = new int[count];
        for (int i = 0; i < count; i++) {
            View chip = mTabs.getChildAt(i);
            mRestLefts[i] = rtl ? width - chip.getRight() : chip.getLeft();
            mRestRights[i] = rtl ? width - chip.getLeft() : chip.getRight();
        }
        View chip = mTabs.getChildAt(index);
        mLiftedIndex = index;
        mLiftHover = index;
        mLiftOwnsStream = true;
        mLiftGrab = stripX(mLastTouchX) - chip.getLeft();
        chip.setPressed(false);
        chip.setScaleX(LIFT_SCALE);
        chip.setScaleY(LIFT_SCALE);
        // Over its neighbours by draw order; the lift is the chip's shadow.
        mTabs.setDrawnLast(chip);
        chip.setTranslationZ(dpF(LIFT_ELEVATION_DP));
        com.termux.app.haptics.Haptics.tick(this, android.view.HapticFeedbackConstants.LONG_PRESS);
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        yieldStatusBarFold();
        mTabs.invalidate();
        if (mHeldListener != null) {
            mHeldOpen = true;
            mHeldListener.onChipHeld(index, chip, mLastTouchRawX);
        }
    }

    /** The raw x of the stream's last event: where a held chip's controls read the finger. */
    private float mLastTouchRawX;

    /** The held chip's controls go, without acting. */
    private void endHeld() {
        if (!mHeldOpen) return;
        mHeldOpen = false;
        if (mHeldListener != null) mHeldListener.onHeldEnd();
    }

    /**
     * The status bar folds from a drag across it that starts anywhere, a chip included. Once a
     * chip is in the finger the stream is the drag's, so the fold is told to stand down.
     */
    private void yieldStatusBarFold() {
        android.view.ViewParent parent = getParent();
        while (parent != null) {
            if (parent instanceof com.termux.app.statusbar.StatusBarSwipeLayout) {
                ((com.termux.app.statusbar.StatusBarSwipeLayout) parent).yieldStreamToChild();
                return;
            }
            parent = parent.getParent();
        }
    }

    /** Every event of a stream whose chip was lifted, from the lift to the release. */
    private void onLiftedStreamEvent(@NonNull MotionEvent event) {
        mLastTouchRawX = event.getRawX();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                mLastTouchX = event.getX();
                if (mHeldOpen && mHeldListener != null && mHeldListener.onHeldMove(
                    event.getRawX(), event.getRawY(), event.getPointerId(0))) {
                    mHeldOpen = false;
                    if (mLiftedIndex >= 0) dropLifted(false);
                    endLiftedStream();
                    return;
                }
                if (mLiftedIndex < 0) return;
                if (WindowReorderPolicy.leavesRow(event.getX() - mTouchDownX,
                    event.getY() - mTouchDownY, getHeight())) {
                    // Off the row rather than along it: the chip goes back, and the rest of the
                    // stream is still swallowed so the strip does not start scrolling mid-way.
                    endHeld();
                    dropLifted(false);
                    return;
                }
                followFinger();
                startAutoScrollIfNeeded();
                return;
            case MotionEvent.ACTION_UP: {
                boolean onControl = mHeldOpen && mHeldListener != null
                    && mHeldListener.onHeldLift(event.getRawX());
                mHeldOpen = false;
                if (mLiftedIndex >= 0) dropLifted(!onControl);
                endLiftedStream();
                return;
            }
            case MotionEvent.ACTION_CANCEL:
                endHeld();
                if (mLiftedIndex >= 0) dropLifted(false);
                endLiftedStream();
                return;
            default:
        }
    }

    private void endLiftedStream() {
        mLiftOwnsStream = false;
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
        mStreamDownTime = -1L;
        mGestureHorizontal = false;
        mGestureRejected = false;
    }

    /** The lifted chip under the finger, kept inside the window chips, and the others parted. */
    private void followFinger() {
        int from = mLiftedIndex;
        int count = mRestLefts.length;
        if (from < 0 || from >= count || from >= mTabs.getChildCount()) return;
        View chip = mTabs.getChildAt(from);
        int width = mRestRights[from] - mRestLefts[from];
        int stripWidth = mTabs.getWidth();
        boolean rtl = isRtl();
        float stripLeft = stripX(mLastTouchX) - mLiftGrab;
        float fingerLeft = rtl ? stripWidth - (stripLeft + width) : stripLeft;
        // The chip is drawn inside the window chips' span, but where it lands is read from the
        // finger: a chip as wide as the last one could otherwise never get its centre past it.
        int last = Math.min(mMovableChipCount, count) - 1;
        float rowLeft = Math.max(mRestLefts[0], Math.min(fingerLeft, mRestRights[last] - width));
        stripLeft = rtl ? stripWidth - rowLeft - width : rowLeft;
        chip.setTranslationX(stripLeft - chip.getLeft());
        int hover = WindowReorderPolicy.dropIndex(mRestLefts, mRestRights, from,
            fingerLeft + width / 2f, mLiftHover, dpF(REORDER_MARGIN_DP), movableMask(count));
        if (hover != mLiftHover) {
            mLiftHover = hover;
            animateChips(translationsFor(from, hover), from, -1, null);
        }
        // The selection's surface is drawn by the strip under the chip it belongs to.
        mTabs.invalidate();
    }

    /** Each chip's translation while the chip lifted from {@code from} hovers at {@code to}. */
    @NonNull
    private float[] translationsFor(int from, int to) {
        int count = Math.min(mRestLefts.length, mTabs.getChildCount());
        int[] lefts = WindowReorderPolicy.shiftedLefts(mRestLefts, mRestRights, from, to,
            movableMask(mRestLefts.length));
        int stripWidth = mTabs.getWidth();
        boolean rtl = isRtl();
        float[] out = new float[count];
        for (int i = 0; i < count; i++) {
            int width = mRestRights[i] - mRestLefts[i];
            int stripLeft = rtl ? stripWidth - lefts[i] - width : lefts[i];
            out[i] = stripLeft - mTabs.getChildAt(i).getLeft();
        }
        return out;
    }

    /**
     * Lets go of the lifted chip: into the slot it hovers at when {@code keep}, back where it
     * came from otherwise. The move is reported once the chip has settled, with every chip back
     * at rest, so the row the host hands back replaces a row standing still.
     */
    private void dropLifted(boolean keep) {
        stopAutoScroll();
        int from = mLiftedIndex;
        if (from < 0) return;
        int to = keep ? mLiftHover : from;
        mLiftedIndex = -1;
        mLiftHover = -1;
        animateChips(translationsFor(from, to), -1, from, () -> {
            resetChipTransforms();
            if (to != from && mMoveListener != null) mMoveListener.onWindowChipMoved(from, to);
        });
    }

    /** Lets go of everything without a move: the row is being replaced, or the bar is leaving. */
    private void abandonLift() {
        endHeld();
        boolean moving = mLiftedIndex >= 0 || mPartAnimator != null;
        cancelPendingLift();
        stopAutoScroll();
        if (mPartAnimator != null) {
            ValueAnimator animator = mPartAnimator;
            mPartAnimator = null;
            animator.cancel();
        }
        if (moving) resetChipTransforms();
        mLiftedIndex = -1;
        mLiftHover = -1;
    }

    private void resetChipTransforms() {
        mTabs.setDrawnLast(null);
        for (int i = 0; i < mTabs.getChildCount(); i++) {
            View child = mTabs.getChildAt(i);
            child.setTranslationX(0f);
            child.setScaleX(1f);
            child.setScaleY(1f);
            child.setTranslationZ(0f);
        }
        mTabs.invalidate();
    }

    /**
     * Eases each chip's translation to {@code targets}, leaving {@code skip} (the chip in the
     * finger) alone and bringing {@code settling} (the chip let go of) back to its resting size
     * and height on the way. Straight to the end while nobody can see the bar.
     */
    private void animateChips(@NonNull float[] targets, int skip, int settling,
                              @Nullable Runnable onEnd) {
        if (mPartAnimator != null) {
            ValueAnimator previous = mPartAnimator;
            mPartAnimator = null;
            previous.cancel();
        }
        int count = Math.min(targets.length, mTabs.getChildCount());
        float[] starts = new float[count];
        for (int i = 0; i < count; i++) starts[i] = mTabs.getChildAt(i).getTranslationX();
        View settled = settling >= 0 && settling < count ? mTabs.getChildAt(settling) : null;
        float startScale = settled == null ? 1f : settled.getScaleX();
        float startZ = settled == null ? 0f : settled.getTranslationZ();
        ValueAnimator.AnimatorUpdateListener step = value -> {
            float t = value.getAnimatedFraction();
            for (int i = 0; i < count && i < mTabs.getChildCount(); i++) {
                if (i == skip) continue;
                mTabs.getChildAt(i).setTranslationX(starts[i] + (targets[i] - starts[i]) * t);
            }
            if (settled != null) {
                float scale = startScale + (1f - startScale) * t;
                settled.setScaleX(scale);
                settled.setScaleY(scale);
                settled.setTranslationZ(startZ * (1f - t));
            }
            mTabs.invalidate();
        };
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(PART_MS);
        animator.setInterpolator(settleInterpolator());
        animator.addUpdateListener(step);
        animator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (mPartAnimator != animation) return;
                mPartAnimator = null;
                if (onEnd != null) onEnd.run();
            }
        });
        mPartAnimator = animator;
        if (!mAttached || !mWindowVisible) {
            animator.end();
            return;
        }
        animator.start();
    }

    /** Near an end of an overflowing bar the strip scrolls under the held chip, frame by frame. */
    private void startAutoScrollIfNeeded() {
        if (mAutoScrollTick != null || mLiftedIndex < 0 || autoScrollStep() == 0) return;
        mAutoScrollTick = new Runnable() {
            @Override public void run() {
                int step = mLiftedIndex < 0 ? 0 : autoScrollStep();
                if (step == 0) {
                    mAutoScrollTick = null;
                    return;
                }
                scrollBy(step, 0);
                followFinger();
                postOnAnimation(this);
            }
        };
        postOnAnimation(mAutoScrollTick);
    }

    private int autoScrollStep() {
        int viewport = getWidth() - getPaddingLeft() - getPaddingRight();
        int maxScroll = Math.max(0,
            mTabs.getWidth() + getPaddingLeft() + getPaddingRight() - getWidth());
        return WindowReorderPolicy.autoScrollStep(mLastTouchX - getPaddingLeft(), viewport,
            dp(AUTO_SCROLL_EDGE_DP), dp(AUTO_SCROLL_STEP_DP), getScrollX(), maxScroll);
    }

    private void stopAutoScroll() {
        if (mAutoScrollTick != null) removeCallbacks(mAutoScrollTick);
        mAutoScrollTick = null;
    }

    /** Whether the × is currently a child of the strip, revealed or waiting hidden. */
    private int closeButtonChildCount() {
        return mCloseButton != null && mCloseButton.getParent() == mTabs ? 1 : 0;
    }

    /** Whether {@code event} landed on the chip that is offering its ×, the × included. */
    private boolean isInsideRevealedChip(@NonNull MotionEvent event) {
        int index = mReveal.revealedIndex();
        if (index < 0 || index >= mItems.size() || index >= mTabs.getChildCount()) return false;
        float x = event.getX() + getScrollX() - mTabs.getLeft();
        return mTabs.isInsideChipWithClose(index, x);
    }

    /** Put the × where the policy says it belongs, and arm the timer that takes it away again. */
    private void applyReveal() {
        if (mRevealTimeout != null) {
            removeCallbacks(mRevealTimeout);
            mRevealTimeout = null;
        }
        int index = mReveal.revealedIndex();
        if (index < 0 || index >= mItems.size()) {
            if (mTabs.closeTarget() != ChipRevealPolicy.NONE
                || (mCloseButton != null && mCloseButton.getVisibility() != GONE)) {
                cancelCloseReveal();
                mTabs.setCloseTarget(ChipRevealPolicy.NONE);
                mTabs.setCloseRevealFraction(0f);
                if (mCloseButton != null) mCloseButton.setVisibility(GONE);
                mTabs.requestLayout();
            }
            updateCloseTouchDelegate();
            return;
        }
        AppCompatImageButton close = ensureCloseButton();
        close.setContentDescription(getResources().getString(
            R.string.termux_window_tab_close_content_description, mItems.get(index).spokenLabel));
        boolean fresh = mTabs.closeTarget() != index || close.getVisibility() != VISIBLE;
        close.setVisibility(VISIBLE);
        mTabs.setCloseTarget(index);
        mTabs.requestLayout();
        if (fresh) {
            startCloseReveal();
            // Scrolled from onLayout, once the strip has been measured with the × in it.
            mPendingRevealScroll = index;
        }
        mRevealTimeout = () -> {
            mRevealTimeout = null;
            if (mReveal.onTimeout(SystemClock.uptimeMillis())) applyReveal();
        };
        postDelayed(mRevealTimeout, Math.max(0L, mReveal.hideAt() - SystemClock.uptimeMillis()));
    }

    /**
     * The × opens as a segment of the chip itself rather than a lid over its trailing end: the chip
     * grows, its neighbours are pushed along, and the selection highlight follows the wider shape.
     * Only the segment's own pixels move — {@link SelectionStrip} measures the full width from the
     * moment the × is asked for and offsets the row by hand — so nothing above the bar is laid out
     * again on any of the 180 ms.
     */
    private void startCloseReveal() {
        cancelCloseReveal();
        if (!mAttached || !mWindowVisible) {
            mTabs.setCloseRevealFraction(1f);
            updateCloseTouchDelegate();
            return;
        }
        mTabs.setCloseRevealFraction(0f);
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(ChipWatermarkGeometry.CLOSE_REVEAL_MS);
        animator.setInterpolator(settleInterpolator());
        // The delegate is set once the segment has arrived rather than per frame: a thumb cannot
        // reach for a target that is still opening, and a Rect a frame is allocation for nothing.
        animator.addUpdateListener(
            value -> mTabs.setCloseRevealFraction((Float) value.getAnimatedValue()));
        animator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (mCloseRevealAnimator == animation) mCloseRevealAnimator = null;
                updateCloseTouchDelegate();
            }
        });
        mCloseRevealAnimator = animator;
        animator.start();
    }

    private void cancelCloseReveal() {
        if (mCloseRevealAnimator == null) return;
        mCloseRevealAnimator.cancel();
        mCloseRevealAnimator = null;
    }

    /**
     * The × is 24dp wide but only as tall as the chip it sits in, on a row that is 24dp itself.
     * The status row lends it the rest through a touch delegate, so the thumb target is square
     * without the control drawing any bigger.
     */
    private void updateCloseTouchDelegate() {
        View row = statusRow();
        if (!(row instanceof android.view.ViewGroup)) return;
        AppCompatImageButton close = mCloseButton;
        if (close == null || close.getVisibility() != VISIBLE || close.getWidth() <= 0) {
            if (mOwnsTouchDelegate) {
                row.setTouchDelegate(null);
                mOwnsTouchDelegate = false;
            }
            return;
        }
        android.graphics.Rect bounds =
            new android.graphics.Rect(0, 0, close.getWidth(), close.getHeight());
        ((android.view.ViewGroup) row).offsetDescendantRectToMyCoords(close, bounds);
        int target = dp(CLOSE_TARGET_DP);
        bounds.inset(-Math.max(0, target - bounds.width()) / 2,
            -Math.max(0, target - bounds.height()) / 2);
        row.setTouchDelegate(new android.view.TouchDelegate(bounds, close));
        mOwnsTouchDelegate = true;
    }

    /** The status row this bar stands in, or the nearest ancestor that can hold the delegate. */
    @Nullable
    private View statusRow() {
        View candidate = null;
        android.view.ViewParent parent = getParent();
        while (parent instanceof View) {
            View view = (View) parent;
            if (candidate == null) candidate = view;
            if (view.getId() == R.id.terminal_status_row) return view;
            parent = view.getParent();
        }
        return candidate;
    }

    /**
     * The × is a measured segment of the selected chip: it takes room of its own, behind a hairline
     * divider, and the chips after it move along rather than being covered. It is built once and
     * kept, hidden between reveals — a chip row that gains and loses a child on every tap cannot be
     * reused across a refresh, and a rebuilt row loses the selection slide.
     */
    @NonNull
    /**
     * The box the add and close icons occupy, in dp. The old 10dp marks drew a 1.3dp stroke; the
     * Roundline window icons are 24-unit outlines with a 2-unit stroke, so 16dp gives them a
     * 1.33dp stroke (13dp of ink) and leaves air in the 24dp row.
     */
    static final int WINDOW_ICON_DP = 16;

    /** {@code res} reporting {@link #WINDOW_ICON_DP} as its size, so a CENTER image view keeps it. */
    @NonNull
    static android.graphics.drawable.Drawable windowIcon(@NonNull Context context, int res) {
        android.graphics.drawable.Drawable icon = ContextCompat.getDrawable(context, res);
        final int side = Math.round(WINDOW_ICON_DP * context.getResources().getDisplayMetrics().density);
        return new android.graphics.drawable.DrawableWrapper(icon.mutate()) {
            @Override public int getIntrinsicWidth() { return side; }
            @Override public int getIntrinsicHeight() { return side; }
        };
    }

    private AppCompatImageButton ensureCloseButton() {
        AppCompatImageButton close = mCloseButton;
        if (close == null) {
            close = new AppCompatImageButton(getContext());
            close.setImageDrawable(windowIcon(getContext(), R.drawable.ic_rl_window_close));
            close.setScaleType(ImageView.ScaleType.CENTER);
            close.setPadding(0, 0, 0, 0);
            // Clickable and focusable on purpose: the status bar's gesture treats a clickable
            // descendant of this row as child-owned, so a finger on the × can never start an
            // expand or a collapse instead of closing the window.
            close.setClickable(true);
            close.setFocusable(true);
            close.setOnClickListener(v -> {
                int target = mReveal.revealedIndex();
                mReveal.hide();
                applyReveal();
                if (target >= 0 && mCloseListener != null) {
                    mCloseListener.onWindowCloseRequested(target);
                }
            });
            mCloseButton = close;
        }
        if (close.getParent() != mTabs) {
            if (close.getParent() instanceof android.view.ViewGroup) {
                ((android.view.ViewGroup) close.getParent()).removeView(close);
            }
            // Zero width in the strip's own flow: the segment is measured and placed by
            // SelectionStrip, which is also what keeps every chip's index where it was.
            mTabs.addView(close, new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT));
        }
        mTabs.setCloseSegment(close, dp(CLOSE_SEGMENT_DP),
            dp(ChipWatermarkGeometry.CLOSE_DIVIDER_DP));
        applyCloseButtonStyle(close);
        return close;
    }

    /**
     * The × takes the selected chip's own fill: it is part of that chip now, not a lid over it, so
     * it wants no surface of its own — the highlight the strip draws already runs the whole width,
     * and the hairline in front of it is what says where the title ends.
     */
    private void applyCloseButtonStyle(@NonNull AppCompatImageButton close) {
        close.setBackground(null);
        ImageViewCompat.setImageTintList(close, ColorStateList.valueOf(mSelectedTextColor));
    }

    /**
     * Called from both setWindows branches. Missing the reuse branch would leave a stale description
     * on every pill whose label happened not to change.
     */
    private void applyTabContentDescriptions() {
        for (int i = 0; i < mItems.size() && i < mTabs.getChildCount(); i++) {
            WindowItem item = mItems.get(i);
            // spokenLabel is never modified: the busy state is a separate sentence, so a screen
            // reader announcing the window does not have to re-read a changed name.
            String description = getResources().getString(
                R.string.termux_window_tab_content_description, i + 1, mItems.size(),
                item.spokenLabel);
            if (item.attention) description += " · "
                + getResources().getString(R.string.termux_window_tab_attention_content_description);
            else if (item.done) description += " · " + getResources().getString(item.doneFailed
                ? R.string.termux_window_tab_failed_content_description
                : R.string.termux_window_tab_done_content_description);
            if (item.busy) {
                description += " · " + getResources().getString(
                    R.string.termux_window_tab_busy_content_description);
                if (item.progress != WindowItem.NO_PERCENTAGE) description += ", " + getResources()
                    .getString(R.string.termux_window_tab_progress_content_description, item.progress);
            }
            // The agent sentence rides on the description rather than on spokenLabel itself: the
            // label is what sameItems compares, so changing it as the agent's state moved would
            // re-inflate the whole pill row and kill the selection slide.
            String agent = agentStateWord(getContext(), item.agentState);
            if (agent != null) description += " · " + agent + ".";
            if (item.status != null) description += " · " + item.status.text + ".";
            mTabs.getChildAt(i).setContentDescription(description);
        }
    }

    /**
     * Re-set each reused pill's text so it carries the marks its window's state calls for: the ring
     * in place of the process glyph while the shell is working, the bell after the label once it has
     * rung. Only pills whose state moved are touched unless {@code force}, so a refresh that changes
     * nothing costs no layout.
     */
    private void applyActivityStates(boolean force) {
        for (int i = 0; i < mItems.size() && i < mTabs.getChildCount(); i++) {
            View child = mTabs.getChildAt(i);
            if (!(child instanceof TextView)) continue;
            WindowItem item = mItems.get(i);
            Object shown = child.getTag(R.id.terminal_window_tab_state);
            if (!force && shown instanceof WindowItem && ((WindowItem) shown).sameActivity(item)
                && ((WindowItem) shown).label.equals(item.label)) continue;
            if (!(shown instanceof WindowItem) || !((WindowItem) shown).label.equals(item.label)
                || !java.util.Objects.equals(((WindowItem) shown).status, item.status)) {
                setTitle((TextView) child, item);
            }
            MinimisedDotDrawable.wear((TextView) child, item.minimised);
            applyChipWatermark((TextView) child, item, i == mSelectedIndex ? 1f : 0f);
            child.setAlpha(item.restAlpha());
            child.setTag(R.id.terminal_window_tab_state, item);
        }
        updateBusyAnimator();
    }

    /**
     * The pill's text: the window's title, and nothing else, except that a program's own status
     * ({@link WindowItem#status}) replaces the title while it has one. Every indicator the label used to
     * spend characters on — the process glyph, the ring, the bell, the tick, the agent's reading — is
     * drawn by {@link ChipWatermarkDrawable} behind and around the title instead, so nine
     * characters of a directory are nine characters of a directory.
     *
     * <p>The Nerd Font spans stay: a window the user named can carry an icon of its own inside the
     * title, and it has to be drawn by a face that has it.
     */
    @NonNull
    private CharSequence tabText(@NonNull WindowItem item) {
        if (item.status != null) return item.status.pill;
        String title = titleOf(item.label);
        return TerminalLabelSymbolSpans.apply(
            com.termux.shared.termux.font.NerdFontSpans.span(getContext(), title), mSymbolMaps);
    }

    /** The pill's text, and the width that text may take. */
    private void setTitle(@NonNull TextView tab, @NonNull WindowItem item) {
        // A program's status ("demo 40%") is a name the pill's colour reads out; it stays whole.
        tab.setMaxWidth(dp(item.status != null ? STATUS_CHIP_MAX_DP
            : WHOLE_NAMES.contains(titleOf(item.label)) ? WIDE_CHIP_MAX_DP : 104));
        tab.setText(tabText(item));
    }

    /** The label without the process glyph the factories put in front of it. */
    @NonNull
    public static String titleOf(@NonNull String label) {
        int glyphEnd = leadingGlyphEnd(label);
        if (glyphEnd == 0) return label;
        return glyphEnd < label.length() ? label.substring(glyphEnd + 1) : "";
    }

    /** The process glyph the watermark draws, or null for a label that carries none. */
    @Nullable
    static String glyphOf(@NonNull String label) {
        int glyphEnd = leadingGlyphEnd(label);
        return glyphEnd == 0 ? null : label.substring(0, glyphEnd);
    }

    /**
     * The one mark the chip wears, as a tint over the whole of it.
     *
     * <p>A pane running an agent is read from the agent, because the agent is the better witness.
     * The generic layer underneath cannot tell a Codex that has finished its turn from one that is
     * asking a question — both ring the bell — so on those panes its bell means the turn ended and
     * the mark is a tick, while only {@code BLOCKED} is allowed to say the window wants the user.
     * Working says nothing here at all: the ring is already saying it.
     *
     * <p>An ordinary shell keeps the rules it always had, where a bell is the news and outranks a
     * command that merely ended.
     */
    @NonNull
    static ChipWatermarkDrawable.Mark markFor(@NonNull WindowItem item) {
        if (item.status != null) {
            switch (item.status.kind) {
                case BLOCKED: return ChipWatermarkDrawable.Mark.ATTENTION;
                case ERROR: return ChipWatermarkDrawable.Mark.FAILED;
                case DONE: return ChipWatermarkDrawable.Mark.DONE;
                default: return ChipWatermarkDrawable.Mark.NONE;
            }
        }
        if (item.agentState != null) {
            if (item.agentState == AgentStatus.State.BLOCKED) {
                return ChipWatermarkDrawable.Mark.ATTENTION;
            }
            if (item.agentState == AgentStatus.State.WORKING) {
                return ChipWatermarkDrawable.Mark.NONE;
            }
            if (!item.attention && !item.done) return ChipWatermarkDrawable.Mark.NONE;
            return item.doneFailed ? ChipWatermarkDrawable.Mark.FAILED
                : ChipWatermarkDrawable.Mark.DONE;
        }
        if (item.attention) return ChipWatermarkDrawable.Mark.ATTENTION;
        if (item.done) {
            return item.doneFailed ? ChipWatermarkDrawable.Mark.FAILED
                : ChipWatermarkDrawable.Mark.DONE;
        }
        return ChipWatermarkDrawable.Mark.NONE;
    }

    /**
     * Whether the chip's outline is drawing the ring — the one thing that says work is happening.
     *
     * <p>On a pane running an agent the agent's own report drives it, not the CPU heuristic: the
     * two were reporting the same fact in two places, and the agent is right more often — it still
     * says it is working through a pause the heuristic would read as finished.
     */
    private static boolean showsRing(@NonNull WindowItem item) {
        if (item.agentState != null) return item.agentState == AgentStatus.State.WORKING;
        return item.busy;
    }

    /**
     * Finished in the done colour, everything else in the attention colour. A failure shares that
     * colour with a window asking for the user and is told apart by edging the chip without
     * filling it ({@link ChipWatermarkDrawable.Mark#filled}): both are news you have to act on,
     * and neither should be mistaken for the other.
     */
    private int markColor(@NonNull ChipWatermarkDrawable.Mark mark) {
        return mark == ChipWatermarkDrawable.Mark.DONE ? mDoneColor : mAttentionColor;
    }

    /**
     * Everything the chip draws that is not its title: the fill and outline, the process glyph (or
     * the window's own icon) watermarked behind the text, the ring while a shell works, and the
     * mark's tint, which outranks the ring. One drawable per pill, reused — the pills themselves
     * are reused across a refresh, and a new background on every state change would cost a layout
     * pass each time.
     */
    private void applyChipWatermark(@NonNull TextView tab, @NonNull WindowItem item,
                                    float selection) {
        if (mDeck != null) {
            applyDeckChip(tab, item, selection >= 0.5f);
            return;
        }
        if (!(tab.getBackground() instanceof ChipWatermarkDrawable)) {
            // Back from the deck: the title's start makes room for the watermark again.
            // The end keeps whatever the minimised dot added to it.
            tab.setPaddingRelative(dp(3.5f) + dp(ChipWatermarkGeometry.TITLE_NUDGE_DP),
                tab.getPaddingTop(), tab.getPaddingEnd(), tab.getPaddingBottom());
        }
        ChipWatermarkDrawable chip = watermarkOf(tab);
        chip.setSurface(mStatusBarRadiusPx, dp(ChipWatermarkGeometry.OUTLINE_WIDTH_DP),
            mUnselectedFillColor, mUnselectedStrokeColor);
        chip.setRtl(getLayoutDirection() == LAYOUT_DIRECTION_RTL);
        String glyph = glyphOf(item.label);
        chip.setGlyph(glyph, glyph == null ? null : watermarkFace(glyph));
        chip.setIcon(item.icon);
        chip.setGlyphColor(mGlyphColor);
        chip.setSelection(selection);
        applyTitleHalo(tab, selection);
        chip.setActivity(showsRing(item), item.progress,
            item.progressError ? mAttentionColor : mBusyColor, mLazyMode);
        ChipWatermarkDrawable.Mark mark = markFor(item);
        chip.setMark(mark, markColor(mark));
    }

    /**
     * The deck look's chip (wave 8): a raised deck button whose LED carries the window's state,
     * in place of the watermark, the ring and the mark. The title stands past the LED.
     */
    private void applyDeckChip(@NonNull TextView tab, @NonNull WindowItem item, boolean current) {
        DeckChipDrawable chip = deckChipOf(tab);
        chip.setDeck(mDeck);
        chip.setLed(true);
        chip.setRtl(getLayoutDirection() == LAYOUT_DIRECTION_RTL);
        chip.setState(current, markFor(item) == ChipWatermarkDrawable.Mark.ATTENTION,
            showsRing(item), needsClock(item) && !mLazyMode);
        tab.setPaddingRelative(dp(DeckChipDrawable.TITLE_START_DP), tab.getPaddingTop(),
            tab.getPaddingEnd(), tab.getPaddingBottom());
        applyTitleHalo(tab, current ? 1f : 0f);
    }

    @NonNull
    private DeckChipDrawable deckChipOf(@NonNull View view) {
        android.graphics.drawable.Drawable background = view.getBackground();
        if (background instanceof DeckChipDrawable) return (DeckChipDrawable) background;
        DeckChipDrawable chip = new DeckChipDrawable(getResources().getDisplayMetrics().density);
        view.setBackground(chip);
        return chip;
    }

    /** The deck chip a pill is wearing, or null off the deck. */
    @Nullable
    private DeckChipDrawable deckChipAt(int index) {
        if (index < 0 || index >= mTabs.getChildCount()) return null;
        android.graphics.drawable.Drawable background = mTabs.getChildAt(index).getBackground();
        return background instanceof DeckChipDrawable ? (DeckChipDrawable) background : null;
    }

    /**
     * Dresses the bar in the deck look while the chrome draws a terminal effect (wave 8): the
     * chips and the "+" as raised deck buttons, the window in front's title and LED lit. Null
     * puts the plain chips back exactly as they were.
     */
    public void setDeckLook(@Nullable DeckLook deck) {
        if (deck == null ? mDeck == null : deck.equals(mDeck)) return;
        mDeck = deck;
        updatePalette();
        applyCreateButtonDeck();
        reapplyLabelInk();
        invalidate();
    }

    @Nullable private DeckLook mDeck;

    /** The "+" as a deck button without an LED, or back to no background. */
    private void applyCreateButtonDeck() {
        View add = createWindowButtonView();
        if (add == null) return;
        if (mDeck == null) {
            if (add.getBackground() instanceof DeckChipDrawable) add.setBackground(null);
            return;
        }
        deckChipOf(add).setDeck(mDeck);
    }

    /**
     * The soft halo under a title, in the fill of the chip it stands on: the glyph runs behind the
     * first letters now, and without this they sit in it rather than on it. The two fills differ,
     * so the halo travels with the selection exactly as the text colour does.
     */
    private void applyTitleHalo(@NonNull TextView tab, float selection) {
        float fraction = selection < 0f ? 0f : selection > 1f ? 1f : selection;
        tab.setShadowLayer(dpF(ChipWatermarkGeometry.TITLE_HALO_DP), 0f, 0f,
            ColorUtils.blendARGB(mUnselectedHaloColor, mSelectedHaloColor, fraction));
    }

    /** Every pill's watermark at once, after a palette, radius or face change. */
    private void applyChipWatermarks() {
        for (int i = 0; i < mItems.size() && i < mTabs.getChildCount(); i++) {
            View child = mTabs.getChildAt(i);
            if (child instanceof TextView) {
                applyChipWatermark((TextView) child, mItems.get(i), i == mSelectedIndex ? 1f : 0f);
            }
        }
    }

    @NonNull
    private ChipWatermarkDrawable watermarkOf(@NonNull TextView tab) {
        android.graphics.drawable.Drawable background = tab.getBackground();
        if (background instanceof ChipWatermarkDrawable) return (ChipWatermarkDrawable) background;
        ChipWatermarkDrawable chip =
            new ChipWatermarkDrawable(getResources().getDisplayMetrics().density);
        tab.setBackground(chip);
        return chip;
    }

    /**
     * The face that has the watermark's code point, resolved exactly as the label's own icons are:
     * a configured symbol_map first, the bundled symbols face behind it, and the terminal's regular
     * face as the last resort. A watermark drawn by a face without the glyph is tofu behind the
     * title, which is worse than no watermark at all — but the bundled face carries the whole Nerd
     * set, so that only happens where it failed to load.
     */
    @Nullable
    private Typeface watermarkFace(@NonNull String glyph) {
        if (glyph.isEmpty()) return null;
        Typeface mapped = TerminalLabelSymbolSpans.faceFor(mSymbolMaps, glyph.codePointAt(0));
        if (mapped != null) return mapped;
        Typeface bundled = com.termux.shared.termux.font.NerdFontSpans.typeface(getContext());
        return bundled != null ? bundled : mTerminalTypeface;
    }

    /** For tests: the drawable one chip is wearing, or null before the row is populated. */
    @Nullable
    @androidx.annotation.VisibleForTesting
    ChipWatermarkDrawable chipWatermarkAt(int index) {
        if (index < 0 || index >= mTabs.getChildCount()) return null;
        android.graphics.drawable.Drawable background = mTabs.getChildAt(index).getBackground();
        return background instanceof ChipWatermarkDrawable ? (ChipWatermarkDrawable) background
            : null;
    }

    /**
     * Length of the process glyph the factories put in front of every label — one private-use code
     * point and the space after it — or 0 when the label does not start with one.
     */
    static int leadingGlyphEnd(@NonNull String label) {
        if (label.isEmpty()) return 0;
        int codePoint = label.codePointAt(0);
        int type = Character.getType(codePoint);
        if (type != Character.PRIVATE_USE) return 0;
        int end = Character.charCount(codePoint);
        // A label that is the glyph alone - a process its icon names - is all slot.
        if (end == label.length()) return end;
        return label.charAt(end) == ' ' ? end : 0;
    }

    /** Whether any pill is drawing a mark that moves, which is all the clock below exists for. */
    private boolean hasIndeterminateWindow() {
        for (WindowItem item : mItems) {
            if (needsClock(item)) return true;
        }
        return false;
    }

    /**
     * The breath is the only mark that needs frames; a percentage ring and every mark's tint are
     * as static as the label. A marked chip draws its tint instead of the breath, so a working
     * window with news costs no frames either.
     */
    static boolean needsClock(@NonNull WindowItem item) {
        return showsRing(item) && item.progress == WindowItem.NO_PERCENTAGE
            && markFor(item) == ChipWatermarkDrawable.Mark.NONE;
    }

    /**
     * Lazy mode shows a working window as a colour instead of a breathing one: the chip's fill takes
     * a tint of the ring colour and its whole edge turns that colour, drawn once, so nothing redraws
     * for as long as the window stays busy. A stationary arc was tried once and read as a stuck
     * spinner; a changed chip reads as a state. A reported percentage still draws its still ring.
     */
    public void setLazyMode(boolean lazy) {
        if (mLazyMode == lazy) return;
        mLazyMode = lazy;
        applyActivityStates(true);
    }

    private boolean mLazyMode;

    /**
     * One clock for the whole bar rather than one per pill: setWindows's removeAllViews() then has
     * nothing to clean up, and every chip breathes in phase. It only invalidates the pills that
     * breathe; a percentage ring and a bell are as static as the label. It runs on a timer — four
     * a second, on the breath's own step boundaries, see {@link
     * WindowActivityRing#nextBreatheTickDelayMs} — and not at all in lazy mode, where a working chip
     * is a still tint. The turning arc this replaced redrew 30 times a second and cost close to half
     * a core on the device.
     *
     * <p>Deliberately not folded into mSelectionAnimator. Both only invalidate, so they compose;
     * sharing one animator would stall the activity indication for the length of every window switch.
     */
    private void updateBusyAnimator() {
        boolean breathing = hasIndeterminateWindow() && mAttached && mWindowVisible && !mLazyMode;
        if (!breathing && mBreathTick != null) {
            removeCallbacks(mBreathTick);
            mBreathTick = null;
        }
        if (breathing && mBreathTick == null) {
            mBreathTick = new Runnable() {
                @Override public void run() {
                    if (mBreathTick != this) return;
                    invalidateBreathingRings();
                    postDelayed(this, nextRingTickDelayMs());
                }
            };
            postDelayed(mBreathTick, nextRingTickDelayMs());
        }
    }

    /** The wait until the breathing chips next need a redraw: to the next step boundary. */
    private static long nextRingTickDelayMs() {
        return WindowActivityRing.nextBreatheTickDelayMs(SystemClock.uptimeMillis());
    }

    /**
     * For tests: how many times the breathing chips have been asked to redraw since the row was
     * built. The one number that says whether the ring is on the vsync clock or on its own.
     */
    @androidx.annotation.VisibleForTesting int mRingRedraws;

    private void invalidateBreathingRings() {
        mRingRedraws++;
        for (int i = 0; i < mItems.size() && i < mTabs.getChildCount(); i++) {
            if (needsClock(mItems.get(i))) mTabs.getChildAt(i).invalidate();
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        // The × moves with the row it is in; its borrowed thumb target has to move with it.
        updateCloseTouchDelegate();
        if (mPendingRevealScroll != ChipRevealPolicy.NONE) {
            int index = mPendingRevealScroll;
            mPendingRevealScroll = ChipRevealPolicy.NONE;
            // The × is what the thumb is reaching for; it outranks the selection's own scroll.
            mPendingSelectedScroll = -1;
            scrollRevealedIntoView(index);
        } else if (mPendingSelectedScroll >= 0) {
            int index = mPendingSelectedScroll;
            mPendingSelectedScroll = -1;
            revealSelected(index);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mAttached = true;
        getViewTreeObserver().addOnGlobalLayoutListener(mKeepOutLaidOut);
        updateBusyAnimator();
    }

    @Override
    protected void onDetachedFromWindow() {
        mAttached = false;
        getViewTreeObserver().removeOnGlobalLayoutListener(mKeepOutLaidOut);
        abandonLift();
        cancelScrollAnimation();
        if (mBreathTick != null) {
            removeCallbacks(mBreathTick);
            mBreathTick = null;
        }
        cancelCloseReveal();
        // A × is a four-second offer, not a state: a row that left the window comes back without it.
        mReveal.hide();
        applyReveal();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        mWindowVisible = visibility == VISIBLE;
        updateBusyAnimator();
    }

    /** For tests: the × a chip is offering right now, or null while no chip is offering one. */
    @Nullable
    @androidx.annotation.VisibleForTesting
    public View revealedCloseView() {
        return closeButtonView();
    }

    /**
     * The close button a chip is offering right now, or null while no chip is offering one.
     *
     * <p>It is a child of the strip only between the tap that asks for it and the timeout that
     * takes it away, so a caller that wants to point at it has to ask again every time it draws.
     */
    @Nullable
    public View closeButtonView() {
        return mCloseButton != null && mCloseButton.getVisibility() == VISIBLE ? mCloseButton : null;
    }

    /**
     * Where the chip at {@code index} stands on screen, cut to the part the bar shows: false while
     * the bar is not on screen, the chip is not laid out, or it is scrolled out of sight. Asked
     * once per minimise, for the float's flight into its chip.
     */
    public boolean chipBoundsOnScreen(int index, @NonNull android.graphics.Rect out) {
        return chipBoundsOnScreen(this, mTabs, index, mItems.size(), out);
    }

    /**
     * Where {@code chips}' child at {@code index} stands on screen, cut to the part {@code host}
     * shows: false while the host is not on screen, {@code index} is not one of its
     * {@code itemCount} chips, the chip is not laid out, or it is scrolled out of sight. The bar's
     * row and the status bar's window column ask it alike.
     */
    public static boolean chipBoundsOnScreen(@NonNull View host,
                                             @NonNull android.view.ViewGroup chips,
                                             int index, int itemCount,
                                             @NonNull android.graphics.Rect out) {
        if (!host.isShown() || index < 0 || index >= itemCount || index >= chips.getChildCount())
            return false;
        View chip = chips.getChildAt(index);
        if (chip.getWidth() <= 0 || chip.getHeight() <= 0) return false;
        int[] at = new int[2];
        chip.getLocationOnScreen(at);
        out.set(at[0], at[1], at[0] + chip.getWidth(), at[1] + chip.getHeight());
        host.getLocationOnScreen(at);
        return out.intersect(at[0], at[1], at[0] + host.getWidth(), at[1] + host.getHeight());
    }

    /** Told about every chip tap, including the one spent on revealing the close button. */
    public void setOnChipTappedListener(@Nullable OnChipTappedListener listener) {
        mChipTapListener = listener;
    }

    /** Told where a dragged chip was dropped; without one no chip lifts. */
    /** Who opens a held window chip's controls; null keeps the long press a plain reorder lift. */
    public void setOnWindowChipHeldListener(@Nullable OnWindowChipHeldListener listener) {
        mHeldListener = listener;
    }

    public void setOnWindowChipMovedListener(@Nullable OnWindowChipMovedListener listener) {
        mMoveListener = listener;
    }

    /**
     * How many chips, counted from the first, stand for the Terminal's windows and may be dragged
     * to reorder them. The chips after them — the display's, the Home floats' — and every chip of
     * a place whose row is not the Terminal's (Home, Display) pass 0 and never lift.
     */
    public void setMovableChipCount(int count) {
        mMovableChipCount = Math.max(0, count);
    }

    /** For tests: the chip being dragged right now, or -1. */
    @androidx.annotation.VisibleForTesting
    int liftedChipIndex() {
        return mLiftedIndex;
    }

    /** For tests: the surface the selected chip is standing on, × segment included. */
    @androidx.annotation.VisibleForTesting
    boolean selectionHighlightBounds(@NonNull RectF output) {
        return mTabs.copyCurrentHighlightBounds(output);
    }

    /** For tests: whether a working window's chip is breathing right now. */
    @androidx.annotation.VisibleForTesting
    public boolean isBusyAnimationRunning() {
        return mBreathTick != null;
    }

    private TextView createTab(@NonNull WindowItem item, boolean selected) {
        Context context = getContext();
        TextView tab = new TextView(context);
        tab.setGravity(Gravity.CENTER);
        tab.setMinWidth(0);
        // A half-dp on each side is visible at modern phone densities without making the compact
        // window row feel loose; the leading side carries the title's nudge past the glyph too.
        tab.setPaddingRelative(dp(3.5f) + dp(ChipWatermarkGeometry.TITLE_NUDGE_DP), 0,
            dp(3.5f), 0);
        tab.setSingleLine(true);
        tab.setIncludeFontPadding(false);
        tab.setTextAlignment(TEXT_ALIGNMENT_CENTER);
        tab.setEllipsize(TextUtils.TruncateAt.END);
        // Bundled symbols face first, symbol_map faces second: both spans land on a shared PUA
        // run, and the later-applied user-configured face wins at draw time — the bundled Nerd
        // Font glyphs only ever fill runs no symbol_map claims.
        setTitle(tab, item);
        tab.setTag(R.id.terminal_window_tab_state, item);
        tab.setTextColor(selected ? mSelectedTextColor : mUnselectedTextColor);
        tab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tab.setTypeface(mTerminalTypeface, selected ? Typeface.BOLD : Typeface.NORMAL);
        // Never narrower than the watermark behind it: a window whose whole label is its process
        // icon has no title left to size the chip, and a sliver of a glyph reads as damage.
        tab.setMinWidth(dp(ChipWatermarkGeometry.GLYPH_SIZE_DP)
            + dp(ChipWatermarkGeometry.TITLE_NUDGE_DP) + dp(3.5f) * 2);
        applyChipWatermark(tab, item, selected ? 1f : 0f);
        // A minimised float's mark: the same dot the status column's chips wear, in the title's ink.
        MinimisedDotDrawable.wear(tab, item.minimised);
        tab.setSelected(selected);
        tab.setFocusable(true);
        return tab;
    }

    private void addCreateButton(boolean firstItem) {
        Context context = getContext();
        // The plus is the place's too: the same accent as the chips beside it, a little quieter.
        int accent = mPlaceAccent != null ? mPlaceAccent
            : MaterialColors.getColor(context, com.termux.shared.R.attr.termuxColorPrimary,
                ContextCompat.getColor(context, R.color.termux_primary));
        AppCompatImageButton add = new AppCompatImageButton(context);
        add.setImageDrawable(windowIcon(context, R.drawable.ic_rl_window_add));
        ImageViewCompat.setImageTintList(add, ColorStateList.valueOf(plusTint(accent)));
        add.setScaleType(ImageView.ScaleType.CENTER);
        add.setBackground(null);
        add.setPadding(0, 0, 0, 0);
        add.setContentDescription(getResources().getString(R.string.termux_window_new_content_description));
        add.setOnClickListener(v -> {
            if (mCreateListener != null) mCreateListener.onCreateWindow();
        });
        if (mDeck != null) deckChipOf(add).setDeck(mDeck);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(24), LayoutParams.MATCH_PARENT);
        if (!firstItem) params.setMarginStart(dp(3));
        mTabs.addView(add, params);
    }

    private void animateSelectionSlide(int previousSelected, int selectedIndex) {
        // A pane switch driven through the pane API can now land while the bar's window is not
        // visible (the Activity is stopped, not destroyed; see TerminalActionDispatcher). Same
        // reasoning as updateBusyAnimator: an invisible window still delivers frame callbacks, so
        // an ungated animator here would spend real frames sliding a highlight nobody can see.
        if (!mWindowVisible || previousSelected < 0 || previousSelected >= mItems.size()
            || selectedIndex < 0 || selectedIndex >= mItems.size()) {
            mTabs.snapSelection(selectedIndex);
            applyStableTabSelection();
            return;
        }
        RectF start = new RectF();
        RectF end = new RectF();
        if (!mTabs.copyCurrentHighlightBounds(start)
            || !mTabs.copyChildBounds(selectedIndex, end)) {
            mTabs.snapSelection(selectedIndex);
            applyStableTabSelection();
            return;
        }

        cancelSelectionAnimation();
        applyAnimatedTabSelection(previousSelected, selectedIndex, 0f);
        mTabs.setAnimatedHighlight(start);
        mSelectionAnimator = ValueAnimator.ofFloat(0f, 1f);
        mSelectionAnimator.setDuration(
            com.termux.app.AnimationSpeed.scale(getContext(), WINDOW_SWITCH_ANIMATION_DURATION_MS));
        mSelectionAnimator.setInterpolator(settleInterpolator());
        mSelectionAnimator.addUpdateListener(animation -> {
            float progress = (Float) animation.getAnimatedValue();
            mTabs.setAnimatedHighlight(lerp(start, end, progress));
            applyAnimatedTabSelection(previousSelected, selectedIndex, progress);
        });
        mSelectionAnimator.addListener(new AnimatorListenerAdapter() {
            private boolean mCancelled;

            @Override public void onAnimationCancel(Animator animation) {
                mCancelled = true;
            }

            @Override public void onAnimationEnd(Animator animation) {
                if (mSelectionAnimator == animation) mSelectionAnimator = null;
                if (mCancelled) return;
                mTabs.snapSelection(selectedIndex);
                applyStableTabSelection();
            }
        });
        mSelectionAnimator.start();
    }

    /**
     * The × takes precedence over the row's resting scroll: a chip near the trailing end grows
     * into room the bar does not have (the stats cluster owns the rest of the status row), so the
     * strip slides just far enough for the whole segment to sit inside the viewport. Runs after
     * the layout pass that measured the × into the strip, so the scroll range already reaches it.
     */
    private void scrollRevealedIntoView(int index) {
        if (mTabs.closeTarget() != index || index < 0 || index >= mTabs.getChildCount()) return;
        View chip = mTabs.getChildAt(index);
        // Clear of the feathered edge, so the × is not offered half faded.
        int margin = Math.max(dp(5), getHorizontalFadingEdgeLength());
        int viewport = getWidth() - getPaddingLeft() - getPaddingRight();
        if (viewport <= 0 || chip.getWidth() <= 0) return;
        int extent = mTabs.closeExtentPx();
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        int left = rtl ? chip.getLeft() - extent : chip.getLeft();
        int right = rtl ? chip.getRight() : chip.getRight() + extent;
        int target = getScrollX();
        if (right + margin > target + viewport) target = right + margin - viewport;
        if (left - margin < target) target = left - margin;
        // When the chip and its × are wider than the viewport, the × wins: it is the thing the
        // thumb is reaching for.
        if (right + margin > target + viewport) target = right + margin - viewport;
        int maxScroll = Math.max(0, mTabs.getWidth() + getPaddingLeft() + getPaddingRight()
            - getWidth());
        target = Math.max(0, Math.min(target, maxScroll));
        if (target == getScrollX()) return;
        if (mAttached && mWindowVisible) animateScrollTo(target);
        else scrollTo(target, 0);
    }

    /** Scrolled from onLayout, once the row has been measured with this list in it. */
    private void scrollSelectedIntoView(int selectedIndex) {
        if (selectedIndex < 0) return;
        mPendingSelectedScroll = selectedIndex;
        requestLayout();
    }

    /**
     * The current window's chip, brought whole into view past the faded edges with as little
     * travel as that takes; a chip already in view leaves the row where it is.
     */
    private void revealSelected(int selectedIndex) {
        // The list can be rebuilt shorter before this runs (an X11 app opening and closing
        // windows in a burst), so the index is checked again against the row as it is now.
        if (selectedIndex < 0 || selectedIndex >= mItems.size()
            || selectedIndex >= mTabs.getChildCount()) return;
        View selected = mTabs.getChildAt(selectedIndex);
        int viewport = getWidth() - getPaddingLeft() - getPaddingRight();
        if (viewport <= 0 || selected.getWidth() <= 0) return;
        int maxScroll = Math.max(0, mTabs.getWidth() + getPaddingLeft() + getPaddingRight()
            - getWidth());
        int target = ChipScrollPolicy.scrollToShow(selected.getLeft(), selected.getRight(),
            getScrollX(), viewport, getHorizontalFadingEdgeLength(), maxScroll);
        if (target == getScrollX()) return;
        // Same reasoning as animateSelectionSlide: an invisible window still gets animated,
        // it just never shows it, so skip straight to the end state while nobody can see it.
        if (mAttached && mWindowVisible) animateScrollTo(target);
        else scrollTo(target, 0);
    }

    private void animateScrollTo(int target) {
        cancelScrollAnimation();
        ValueAnimator animator = ValueAnimator.ofInt(getScrollX(), target);
        animator.setDuration(
            com.termux.app.AnimationSpeed.scale(getContext(), WINDOW_SWITCH_ANIMATION_DURATION_MS));
        animator.setInterpolator(settleInterpolator());
        animator.addUpdateListener(value -> scrollTo((Integer) value.getAnimatedValue(), 0));
        animator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (mScrollAnimator == animation) mScrollAnimator = null;
            }
        });
        mScrollAnimator = animator;
        animator.start();
    }

    private void cancelScrollAnimation() {
        ValueAnimator animator = mScrollAnimator;
        mScrollAnimator = null;
        if (animator != null) animator.cancel();
    }

    private Interpolator settleInterpolator() {
        return Motion.settle();
    }

    private void cancelSelectionAnimation() {
        if (mSelectionAnimator == null) return;
        mSelectionAnimator.cancel();
        mSelectionAnimator = null;
    }

    private void applyStableTabSelection() {
        for (int i = 0; i < mItems.size() && i < mTabs.getChildCount(); i++) {
            TextView tab = (TextView) mTabs.getChildAt(i);
            boolean selected = i == mSelectedIndex;
            tab.setSelected(selected);
            tab.setTextColor(selected ? mSelectedTextColor : mUnselectedTextColor);
            tab.setTypeface(mTerminalTypeface, selected ? Typeface.BOLD : Typeface.NORMAL);
            applyTitleHalo(tab, selected ? 1f : 0f);
            ChipWatermarkDrawable chip = chipWatermarkAt(i);
            if (chip != null) chip.setSelection(selected ? 1f : 0f);
            DeckChipDrawable deckChip = deckChipAt(i);
            if (deckChip != null) deckChip.setCurrent(selected);
            tab.setAlpha(mItems.get(i).restAlpha());
            tab.setTranslationX(0f);
        }
    }

    private void applyAnimatedTabSelection(int previousSelected, int selectedIndex, float progress) {
        for (int i = 0; i < mItems.size() && i < mTabs.getChildCount(); i++) {
            TextView tab = (TextView) mTabs.getChildAt(i);
            tab.setSelected(i == selectedIndex);
            ChipWatermarkDrawable chip = chipWatermarkAt(i);
            DeckChipDrawable deckChip = deckChipAt(i);
            if (deckChip != null) deckChip.setCurrent(i == selectedIndex);
            if (i == previousSelected) {
                tab.setTextColor(ColorUtils.blendARGB(
                    mSelectedTextColor, mUnselectedTextColor, progress));
                tab.setTypeface(mTerminalTypeface, Typeface.BOLD);
                applyTitleHalo(tab, 1f - progress);
                if (chip != null) chip.setSelection(1f - progress);
            } else if (i == selectedIndex) {
                tab.setTextColor(ColorUtils.blendARGB(
                    mUnselectedTextColor, mSelectedTextColor, progress));
                tab.setTypeface(mTerminalTypeface, Typeface.BOLD);
                applyTitleHalo(tab, progress);
                if (chip != null) chip.setSelection(progress);
            } else {
                tab.setTextColor(mUnselectedTextColor);
                tab.setTypeface(mTerminalTypeface, Typeface.NORMAL);
                applyTitleHalo(tab, 0f);
                if (chip != null) chip.setSelection(0f);
            }
            tab.setAlpha(mItems.get(i).restAlpha());
            tab.setTranslationX(0f);
        }
    }

    /**
     * The colour of the place whose chips these are — the wall's Widgets, Terminal and Display
     * each have one — for the selected chip's fill and stroke. Null is the theme's primary.
     */
    public void setPlaceAccent(@Nullable Integer accent) {
        if (accent == null ? mPlaceAccent == null : accent.equals(mPlaceAccent)) return;
        mPlaceAccent = accent;
        updatePalette();
        for (int i = 0; i < mTabs.getChildCount(); i++) {
            View child = mTabs.getChildAt(i);
            if (child == mCloseButton) {
                applyCloseButtonStyle(mCloseButton);
            } else if (child instanceof TextView) {
                ((TextView) child).setTextColor(child.isSelected()
                    ? mSelectedTextColor : mUnselectedTextColor);
            } else if (child instanceof AppCompatImageButton) {
                int tint = accent != null ? accent
                    : MaterialColors.getColor(getContext(), com.termux.shared.R.attr.termuxColorPrimary,
                        ContextCompat.getColor(getContext(), R.color.termux_primary));
                ImageViewCompat.setImageTintList((AppCompatImageButton) child,
                    ColorStateList.valueOf(plusTint(tint)));
            }
        }
        applyChipWatermarks();
        invalidate();
    }

    /**
     * Who can say what this bar is standing on.
     *
     * <p>The chips are drawn on glass, and the role colours they were dressed in are authored
     * against an opaque card: over the wallpaper the user reported, the label composited to 1.03:1
     * of the band it stood on. Given this, every colour is derived from the band as measured
     * instead — see {@link WindowChipInk}. Given null, nothing is measured and the bar keeps the
     * authored palette exactly as it was.</p>
     */
    public void setChromeInk(@Nullable com.termux.app.chrome.ChromeInk ink) {
        if (mChromeInk == ink) return;
        mChromeInk = ink;
        mGlassPalette = null;
        mGlassGeneration = -1;
        mGlassMeasuredRect.setEmpty();
        updatePalette();
        reapplyLabelInk();
        invalidate();
    }

    /** The band as last measured; null until something could measure it. For tests. */
    @Nullable
    public WindowChipInk.Palette glassPalette() {
        return mGlassPalette;
    }

    /**
     * The band under the chips, measured once and remembered until the measurement could move.
     *
     * <p>{@link com.termux.app.chrome.ChromeInk#onGlass} is called here and nowhere else in this
     * view: a band carries one veil, so asking twice in a frame — at two targets, or from two
     * pieces of the same bar — would let the last caller decide it. The strictest tier the bar
     * carries is its labels, so that is the tier the band is resolved at, and every other ink the
     * chips need is derived from the surface it left.</p>
     *
     * @return null when nothing can be measured yet: no chrome attached, or a band whose view has
     *     not been laid out. Both heal on a later frame through {@link #syncGlassPalette()}.
     */
    @Nullable
    private WindowChipInk.Palette measureBand(int accent) {
        if (mChromeInk == null) {
            mGlassPalette = null;
            return null;
        }
        if (!mChromeInk.bandRect(com.termux.app.chrome.GlassBackdropCache.Band.WINDOW_BAR,
            mGlassBandRect)) {
            mGlassPalette = null;
            mGlassGeneration = -1;
            mGlassMeasuredRect.setEmpty();
            return null;
        }
        Context context = getContext();
        int onSurface = MaterialColors.getColor(context,
            com.termux.shared.R.attr.termuxColorOnSurface,
            ContextCompat.getColor(context, R.color.termux_on_surface));
        int surfaceBase = MaterialColors.getColor(context,
            com.termux.shared.R.attr.termuxColorSurfaceBase,
            ContextCompat.getColor(context, R.color.termux_surface_base));
        com.termux.app.chrome.OnGlass.Resolution resolved = mChromeInk.onGlass(
            com.termux.app.chrome.GlassBackdropCache.Band.WINDOW_BAR, mGlassBandRect,
            WindowChipInk.neutralSeed(onSurface, surfaceBase, false),
            WindowChipInk.neutralSeed(onSurface, surfaceBase, true),
            com.termux.app.chrome.OnGlass.TARGET_BODY_TEXT);
        // Read after the resolve, never before: the band's own vote is cast inside onGlass, and a
        // polarity read before it would be answering for a chrome that had not seen this band.
        boolean pale =
            mChromeInk.polarity() == com.termux.app.chrome.ChromeInk.Polarity.PALE_INK;
        int neutral = WindowChipInk.neutralSeed(onSurface, surfaceBase, pale);
        // A window-label poll re-dresses the whole bar; the tone walks behind a palette are not
        // worth repeating for an answer that cannot have changed.
        if (mGlassPalette == null
            || !mGlassPalette.matches(resolved.surface, pale, neutral, accent)) {
            mGlassPalette = WindowChipInk.resolve(resolved.surface, pale, neutral, accent);
        }
        mGlassGeneration = mChromeInk.backdrops().generation();
        mGlassMeasuredRect.set(mGlassBandRect);
        return mGlassPalette;
    }

    /**
     * Re-measures the band when the measurement could have moved — the wallpaper, the palette or
     * the mode changed (a new sample generation), or the band itself moved on screen.
     *
     * <p>Driven from the draw pass rather than from a callback because that is where a band that
     * could not be read yet heals: {@link com.termux.app.chrome.GlassBackdropCache} answers an
     * unreadable band from the mode's nominal glass and bumps its generation when a real sample
     * lands, and a bar whose background view had not been laid out simply asks again. Two int
     * comparisons and a rect comparison per frame; the measurement itself runs on a change.</p>
     */
    private void syncGlassPalette() {
        if (mChromeInk == null) return;
        if (!mChromeInk.bandRect(com.termux.app.chrome.GlassBackdropCache.Band.WINDOW_BAR,
            mGlassBandRect)) {
            // Nothing to measure against. Costs nothing to keep asking, and re-dressing the bar on
            // every frame because a view is not laid out yet would.
            if (mGlassPalette == null) return;
            updatePalette();
            reapplyLabelInk();
            return;
        }
        if (mChromeInk.backdrops().generation() == mGlassGeneration
            && mGlassMeasuredRect.equals(mGlassBandRect)) {
            return;
        }
        updatePalette();
        reapplyLabelInk();
    }

    /**
     * The labels' colour after a re-measure, and nothing else: a selection slide owns the alpha and
     * the travel of every chip while it runs, and this can land in the middle of one.
     */
    private void reapplyLabelInk() {
        if (mSelectionAnimator != null && mSelectionAnimator.isRunning()) return;
        for (int i = 0; i < mItems.size() && i < mTabs.getChildCount(); i++) {
            View child = mTabs.getChildAt(i);
            if (!(child instanceof TextView)) continue;
            boolean selected = i == mSelectedIndex;
            ((TextView) child).setTextColor(selected ? mSelectedTextColor : mUnselectedTextColor);
            applyTitleHalo((TextView) child, selected ? 1f : 0f);
        }
        if (mCloseButton != null) applyCloseButtonStyle(mCloseButton);
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        syncGlassPalette();
        super.dispatchDraw(canvas);
    }

    /** The plus that opens a window: the place's accent, an icon, so the icon tier. */
    private int plusTint(int accent) {
        WindowChipInk.Palette glass = mGlassPalette;
        if (glass == null || mChromeInk == null) {
            // No band was measured: the role itself, opaque; the icon tier is only ever tuned on
            // a measured band, never faded by a fixed alpha.
            return accent;
        }
        return WindowChipInk.towardPolarity(glass.band, accent,
            mChromeInk.polarity() == com.termux.app.chrome.ChromeInk.Polarity.PALE_INK,
            com.termux.app.chrome.OnGlass.TARGET_LARGE_TEXT);
    }

    private void updatePalette() {
        Context context = getContext();
        int primary = mPlaceAccent != null ? mPlaceAccent
            : MaterialColors.getColor(context, com.termux.shared.R.attr.termuxColorPrimary,
                ContextCompat.getColor(context, R.color.termux_primary));
        int onSurface = MaterialColors.getColor(context, com.termux.shared.R.attr.termuxColorOnSurface,
            ContextCompat.getColor(context, R.color.termux_on_surface));
        int onSurfaceVariant = MaterialColors.getColor(context,
            com.termux.shared.R.attr.termuxColorOnSurfaceVariant,
            ContextCompat.getColor(context, R.color.termux_on_surface_variant));
        int secondary = MaterialColors.getColor(context,
            com.termux.shared.R.attr.termuxColorSecondary,
            ContextCompat.getColor(context, R.color.termux_secondary));
        // Primary for the ring ("something is happening"), tertiary for done, error for the
        // bell and a failed progress report: error is the one Material role that is warm in every
        // generated palette, and a window waiting on the user has to be findable without reading
        // any label. Done and busy are different roles, so a finished chip never reads as one
        // that is still going. Primary rather than secondary because secondary is the palette's
        // low-chroma role, and once the glass tones it pale it was barely apart from the outline;
        // the toning keeps hue and chroma, so primary stays a colour.
        mBusyColor = primary;
        mAttentionColor = MaterialColors.getColor(context,
            com.termux.shared.R.attr.termuxColorError,
            ContextCompat.getColor(context, R.color.termux_error));
        mDoneColor = MaterialColors.getColor(context,
            com.termux.shared.R.attr.termuxColorTertiary, primary);

        WindowChipInk.Palette glass = measureBand(primary);
        if (glass == null) {
            // Nothing can say what the bar stands on: the authored palette, unchanged. These are
            // the numbers the app drew with before the light-mode round, so a preview or a test
            // sees exactly what it always saw and no band is guessed at.
            mSelectedTextColor = onSurface;
            mUnselectedTextColor = ColorUtils.setAlphaComponent(
                ColorUtils.blendARGB(onSurfaceVariant, secondary, .18f), 148);
            mUnselectedFillColor = ColorUtils.setAlphaComponent(secondary, 16);
            mUnselectedStrokeColor = ColorUtils.setAlphaComponent(secondary, 34);
            mSelectedFillColor = ColorUtils.setAlphaComponent(primary, 58);
            mSelectedStrokeColor = ColorUtils.setAlphaComponent(primary, 112);
            // The watermark is the place's accent, never the label's colour: sharing the title's
            // colour is what buried the glyph under it on the phone. Only its alpha moves with the
            // selection — 30% at rest, 52% on the chip the user is in.
            mGlyphColor = primary;
            // The halo the title is drawn over, one per fill: near-opaque, so letters read against
            // the glyph running behind them.
            mUnselectedHaloColor = ChipWatermarkGeometry.haloColor(mUnselectedFillColor);
            mSelectedHaloColor = ChipWatermarkGeometry.haloColor(mSelectedFillColor);
        } else {
            // The band was measured, so every colour is derived from what is really under it. The
            // alphas that used to be authored here are gone: 16/255 of termux_secondary over the
            // reporting device's wallpaper composited to 1.01:1 of the band, and the label at 148
            // to 1.03:1 — which is the bug the user saw as "the chip is simply not there".
            mSelectedTextColor = glass.selectedLabel;
            mUnselectedTextColor = glass.restingLabel;
            mUnselectedFillColor = glass.restingFill;
            mUnselectedStrokeColor = glass.restingStroke;
            mSelectedFillColor = glass.selectedFill;
            mSelectedStrokeColor = glass.selectedStroke;
            mGlyphColor = glass.glyph;
            mUnselectedHaloColor = glass.restingHalo;
            mSelectedHaloColor = glass.selectedHalo;
            // The marks ride the outline and each is the only carrier of its own fact, so they
            // take the outline's tier rather than the label's.
            boolean pale = mChromeInk != null
                && mChromeInk.polarity() == com.termux.app.chrome.ChromeInk.Polarity.PALE_INK;
            mBusyColor = WindowChipInk.towardPolarity(glass.band, mBusyColor, pale,
                com.termux.app.chrome.OnGlass.TARGET_LARGE_TEXT);
            mAttentionColor = WindowChipInk.towardPolarity(glass.band, mAttentionColor, pale,
                com.termux.app.chrome.OnGlass.TARGET_LARGE_TEXT);
            mDoneColor = WindowChipInk.towardPolarity(glass.band, mDoneColor, pale,
                com.termux.app.chrome.OnGlass.TARGET_LARGE_TEXT);
        }
        if (mDeck != null) {
            // The deck's buttons carry the selection themselves (the lit title and LED): no
            // sliding highlight over them, and the title's halo is the key it stands on.
            mSelectedTextColor = mDeck.lit;
            mSelectedFillColor = android.graphics.Color.TRANSPARENT;
            mSelectedStrokeColor = android.graphics.Color.TRANSPARENT;
            mUnselectedHaloColor = mDeck.key;
            mSelectedHaloColor = mDeck.key;
        }
        mTabs.setHighlightStyle(mSelectedFillColor, mSelectedStrokeColor,
            mStatusBarRadiusPx, dp(1));
        applyChipWatermarks();
    }

    private void applyTabSurfaceStyle() {
        applyActivityStates(true);
        applyStableTabSelection();
        if (mCloseButton != null) applyCloseButtonStyle(mCloseButton);
        mTabs.invalidate();
    }

    private static RectF lerp(@NonNull RectF start, @NonNull RectF end, float progress) {
        return new RectF(
            start.left + (end.left - start.left) * progress,
            start.top + (end.top - start.top) * progress,
            start.right + (end.right - start.right) * progress,
            start.bottom + (end.bottom - start.bottom) * progress);
    }

    /**
     * Draws one selected surface beneath the pills so it can travel without moving their labels,
     * and owns the × the selected chip grows on its trailing side.
     */
    private static final class SelectionStrip extends LinearLayout {

        private final Paint mFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mDividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mAnimatedHighlight = new RectF();
        private final RectF mDrawBounds = new RectF();
        private int mWindowCount;
        private int mSelection = -1;
        private boolean mHasAnimatedHighlight;
        private float mCornerRadius;
        /** The chip whose trailing side carries the ×, or {@link ChipRevealPolicy#NONE}. */
        private int mCloseIndex = ChipRevealPolicy.NONE;
        @Nullable private View mCloseSegment;
        /** The segment's width once it has finished opening, and how far open it is now. */
        private int mCloseFullWidthPx;
        private int mCloseDividerPx;
        private float mCloseFraction;
        /** How far the chips after the segment are currently pushed, so an offset never doubles. */
        private int mAppliedShiftPx;

        /** The chip drawn over its neighbours (the lifted one, until it has settled), or null. */
        @Nullable private View mDrawnLast;

        /** Draws {@code chip} after the others, whatever its place in the row. */
        void setDrawnLast(@Nullable View chip) {
            if (mDrawnLast == chip) return;
            mDrawnLast = chip;
            // Only while a chip is out of its place: the row draws in plain child order at rest.
            setChildrenDrawingOrderEnabled(chip != null);
            invalidate();
        }

        @Override
        protected int getChildDrawingOrder(int childCount, int drawingPosition) {
            int at = mDrawnLast == null ? -1 : indexOfChild(mDrawnLast);
            if (at < 0 || at >= childCount) return drawingPosition;
            if (drawingPosition < at) return drawingPosition;
            return drawingPosition == childCount - 1 ? at : drawingPosition + 1;
        }

        SelectionStrip(@NonNull Context context) {
            super(context);
            setWillNotDraw(false);
            mFillPaint.setStyle(Paint.Style.FILL);
            mStrokePaint.setStyle(Paint.Style.STROKE);
            mDividerPaint.setStyle(Paint.Style.FILL);
        }

        void setCloseSegment(@Nullable View segment, int fullWidthPx, int dividerPx) {
            mCloseSegment = segment;
            mCloseFullWidthPx = Math.max(0, fullWidthPx);
            mCloseDividerPx = Math.max(0, dividerPx);
        }

        void setCloseTarget(int index) {
            if (mCloseIndex == index) return;
            // Undone against the chip that carried it, before the index that identifies those
            // neighbours moves: an offset left behind is a row that never returns to its own width.
            if (mAppliedShiftPx != 0) {
                offsetFollowers(-mAppliedShiftPx);
                mAppliedShiftPx = 0;
            }
            mCloseIndex = index;
        }

        int closeTarget() {
            return mCloseIndex;
        }

        /** How far open the × stands, 0 to 1. Moves pixels only: the measure is already final. */
        void setCloseRevealFraction(float fraction) {
            float clamped = fraction < 0f ? 0f : fraction > 1f ? 1f : fraction;
            if (mCloseFraction == clamped) return;
            mCloseFraction = clamped;
            placeCloseSegment();
            invalidate();
        }

        /** The room the × takes in the row, whether or not it has finished opening into it. */
        private int closeExtentPx() {
            return hasCloseSegment() ? mCloseFullWidthPx : 0;
        }

        private boolean hasCloseSegment() {
            View segment = mCloseSegment;
            return segment != null && segment.getVisibility() != GONE && segment.getParent() == this
                && mCloseIndex >= 0 && mCloseIndex < mWindowCount && mCloseIndex < getChildCount();
        }

        /** Whether {@code x}, in this strip's own coordinates, is on a chip or on its ×. */
        boolean isInsideChipWithClose(int index, float x) {
            if (index < 0 || index >= getChildCount()) return false;
            View chip = getChildAt(index);
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            int shift = index == mCloseIndex ? currentShiftPx() : 0;
            float left = rtl ? chip.getLeft() - shift : chip.getLeft();
            float right = rtl ? chip.getRight() : chip.getRight() + shift;
            return x >= left && x < right;
        }

        private int currentShiftPx() {
            return hasCloseSegment()
                ? ChipWatermarkGeometry.closeSegmentWidthPx(mCloseFraction, mCloseFullWidthPx) : 0;
        }

        @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            int extra = closeExtentPx();
            if (extra <= 0) return;
            // The segment is a zero-width child in the flow, so the row has to be told about the
            // room it takes. Counted in full from the first frame: the scroll extents then hold
            // still while it opens, and only the segment's own pixels move.
            setMeasuredDimension(getMeasuredWidth() + extra, getMeasuredHeight());
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            mAppliedShiftPx = 0;
            placeCloseSegment();
        }

        /**
         * Opens the gap after the chip that asked for the ×, pushes the chips behind it along, and
         * gives the segment the gap. Offsets rather than a layout pass: a 180 ms open that walked
         * the whole activity's layout every frame is exactly the per-frame work the row cannot
         * afford.
         */
        private void placeCloseSegment() {
            View segment = mCloseSegment;
            if (segment == null || segment.getParent() != this) return;
            int shift = currentShiftPx();
            if (!hasCloseSegment()) {
                if (mAppliedShiftPx != 0) offsetFollowers(-mAppliedShiftPx);
                mAppliedShiftPx = 0;
                segment.layout(0, 0, 0, 0);
                return;
            }
            offsetFollowers(shift - mAppliedShiftPx);
            mAppliedShiftPx = shift;
            View chip = getChildAt(mCloseIndex);
            int height = getHeight();
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            int left = rtl ? chip.getLeft() - shift : chip.getRight();
            segment.measure(MeasureSpec.makeMeasureSpec(shift, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
            segment.layout(left, 0, left + shift, height);
        }

        /** Every child laid out after the chip carrying the ×, the create button included. */
        private void offsetFollowers(int dx) {
            if (dx == 0) return;
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            for (int i = mCloseIndex + 1; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child == mCloseSegment) continue;
                child.offsetLeftAndRight(rtl ? -dx : dx);
            }
        }

        void setWindowCount(int windowCount) {
            mWindowCount = Math.max(0, windowCount);
        }

        void setHighlightStyle(int fillColor, int strokeColor, float cornerRadius,
                               float strokeWidth) {
            mFillPaint.setColor(fillColor);
            mStrokePaint.setColor(strokeColor);
            // Softer than the outline: it separates the title from the ×, it does not frame it.
            mDividerPaint.setColor(ColorUtils.setAlphaComponent(strokeColor,
                Math.round(android.graphics.Color.alpha(strokeColor) * CLOSE_DIVIDER_ALPHA)));
            mStrokePaint.setStrokeWidth(strokeWidth);
            mCornerRadius = Math.max(0f, cornerRadius);
            invalidate();
        }

        void snapSelection(int selection) {
            mSelection = selection;
            mHasAnimatedHighlight = false;
            invalidate();
        }

        void setAnimatedHighlight(@NonNull RectF bounds) {
            mAnimatedHighlight.set(bounds);
            mHasAnimatedHighlight = true;
            invalidate();
        }

        boolean copyCurrentHighlightBounds(@NonNull RectF output) {
            if (mHasAnimatedHighlight && !mAnimatedHighlight.isEmpty()) {
                output.set(mAnimatedHighlight);
                return true;
            }
            return copyChildBounds(mSelection, output);
        }

        /** A chip's bounds, grown over the × while it is the one carrying it. */
        boolean copyChildBounds(int index, @NonNull RectF output) {
            if (index < 0 || index >= mWindowCount || index >= getChildCount()) return false;
            View child = getChildAt(index);
            if (child.getWidth() <= 0 || child.getHeight() <= 0) return false;
            output.set(child.getLeft(), child.getTop(), child.getRight(), child.getBottom());
            // A chip carried along the row by a reorder drag takes its surface with it.
            output.offset(child.getTranslationX(), 0f);
            if (index == mCloseIndex && hasCloseSegment()) {
                int shift = currentShiftPx();
                if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) output.left -= shift;
                else output.right += shift;
            }
            return true;
        }

        @Override protected void dispatchDraw(@NonNull Canvas canvas) {
            // Reused: the selection slide invalidates this strip every frame it is running, and a
            // fresh RectF per frame is pure allocation on an animation path.
            RectF bounds = mDrawBounds;
            boolean hasBounds;
            if (mHasAnimatedHighlight) {
                bounds.set(mAnimatedHighlight);
                hasBounds = !bounds.isEmpty();
            } else {
                hasBounds = copyChildBounds(mSelection, bounds);
            }
            if (hasBounds) {
                float strokeInset = mStrokePaint.getStrokeWidth() / 2f;
                bounds.inset(strokeInset, strokeInset);
                canvas.drawRoundRect(bounds, mCornerRadius, mCornerRadius, mFillPaint);
                canvas.drawRoundRect(bounds, mCornerRadius, mCornerRadius, mStrokePaint);
            }
            drawCloseDivider(canvas);
            super.dispatchDraw(canvas);
        }

        /** The hairline the × stands behind, in the selected chip's own stroke colour. */
        private void drawCloseDivider(@NonNull Canvas canvas) {
            if (mCloseDividerPx <= 0 || !hasCloseSegment()) return;
            int shift = currentShiftPx();
            if (shift <= 0) return;
            View chip = getChildAt(mCloseIndex);
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            // Where the title ends and the × begins, not where the chip now ends.
            float x = rtl ? chip.getLeft() - mCloseDividerPx : chip.getRight();
            float inset = chip.getHeight() * .2f;
            canvas.drawRect(x, chip.getTop() + inset, x + mCloseDividerPx,
                chip.getBottom() - inset, mDividerPaint);
        }
    }

    /**
     * Take the faces the terminal itself is drawing with, rather than reading font.ttf on our own:
     * the row's labels are terminal text, icons included, and a face the panes are not using is how
     * a symbol_map'd icon code point ends up as tofu here.
     *
     * <p>Identity is the whole change check — the holder returns the same value while nothing has
     * moved — so this stays a pair of pointer comparisons on a path the pill row walks often.
     */
    private boolean reloadTerminalTypeface() {
        TerminalLabelFaces faces = TerminalLabelFaces.current();
        if (faces.regular == mTerminalTypeface && faces.symbolMaps == mSymbolMaps) return false;
        mTerminalTypeface = faces.regular;
        mSymbolMaps = faces.symbolMaps;
        return true;
    }

    /** Activity flags only; kept out of sameItems so a flip does not re-inflate the pill row. */
    private static boolean sameActivity(@NonNull List<WindowItem> left,
                                    @NonNull List<WindowItem> right) {
        if (left.size() != right.size()) return false;
        for (int i = 0; i < left.size(); i++) {
            if (!left.get(i).sameActivity(right.get(i))) return false;
        }
        return true;
    }

    private static boolean sameItems(@NonNull List<WindowItem> left,
                                     @NonNull List<WindowItem> right) {
        if (left.size() != right.size()) return false;
        for (int i = 0; i < left.size(); i++) {
            WindowItem a = left.get(i);
            WindowItem b = right.get(i);
            if (!a.label.equals(b.label) || !a.spokenLabel.equals(b.spokenLabel)) return false;
        }
        return true;
    }

    /**
     * The chip at {@code index}, so a surface can find where a window's chip stands (a Home
     * float's Minimise flies into it). Null before the row is populated or past its end.
     */
    @Nullable
    public View chipViewAt(int index) {
        if (index < 0 || index >= mItems.size() || index >= mTabs.getChildCount()) return null;
        return mTabs.getChildAt(index);
    }

    /**
     * The width of the chip in front: the selected one, else the first shown. The least the bar
     * must be given for one whole chip to show; 0 when there are none.
     */
    public int frontChipWidthPx() {
        View chip = selectedTabView();
        if (chip == null || chip.getVisibility() == GONE) {
            chip = null;
            for (int i = 0; i < mTabs.getChildCount() && chip == null; i++) {
                if (mTabs.getChildAt(i).getVisibility() != GONE) chip = mTabs.getChildAt(i);
            }
        }
        return chip == null ? 0 : chip.getMeasuredWidth();
    }

    /**
     * The selected tab's view, so a surface can anchor itself to the window it belongs to. Null
     * before the row is populated or while nothing is selected.
     */
    @Nullable
    public View selectedTabView() {
        if (mSelectedIndex < 0 || mSelectedIndex >= mTabs.getChildCount()) return null;
        return mTabs.getChildAt(mSelectedIndex);
    }

    /** Process is represented only by a Nerd Font glyph; visible text is the compact directory. */
    @NonNull
    public static WindowItem itemFor(@NonNull Context context, @Nullable TerminalSession session, int index) {
        if (session == null) {
            String fallback = context.getString(R.string.window_tab_spoken_number, index + 1);
            return new WindowItem(glyph(0xE795) + " " + (index + 1), fallback);
        }
        String process = processName(session.getTitle());
        String directory = directoryName(session.getCwd(), session.getTitle());
        String spokenProcess = process == null
            ? context.getString(R.string.window_tab_spoken_terminal) : process;
        return new WindowItem(processGlyph(process) + " " + directory,
            context.getString(R.string.window_tab_spoken, spokenProcess, directory));
    }

    /**
     * Build an item for a window the user has named. The name replaces the derived text but keeps
     * the live process glyph, so a named tab still shows at a glance what is running in it — the
     * name says which window it is, the glyph says what it is doing.
     */
    @NonNull
    public static WindowItem itemForNamed(@NonNull Context context, @NonNull String name,
                                          @Nullable String processName) {
        String spokenProcess = processName == null
            ? context.getString(R.string.window_tab_spoken_terminal) : processName;
        return new WindowItem(processGlyph(processName) + " " + name,
            name + ", " + spokenProcess);
    }

    /**
     * Build an item from foreground detection: the glyph reflects {@code processName}, while the
     * visible text is a pre-truncated basename (open file, process name, or directory). Callers own
     * the label priority; this only maps the glyph and pairs it with the spoken label.
     */
    @NonNull
    public static WindowItem itemForResolved(@Nullable String processName,
                                             @NonNull String displayText,
                                             @NonNull String spokenLabel) {
        String glyph = processGlyph(processName);
        return new WindowItem(displayText.isEmpty() ? glyph : glyph + " " + displayText,
            spokenLabel);
    }

    /**
     * The window-bar policy for a pane whose foreground the resolver identified: the open file for
     * an editor, otherwise the process name itself — always as visible text, even when
     * {@code processName}'s own glyph already depicts it. That "always" matters once a pane starts
     * working: {@link #tabText} only ever replaces the leading glyph run with the progress ring, so
     * a pill whose only content was that glyph (pacman mid-update, say) went blank but for a
     * spinning ring the moment it became busy, with nothing left beside the ring to read.
     */
    @NonNull
    public static WindowItem itemForForegroundProcess(@NonNull Context context,
                                                       @NonNull String processName,
                                                       @Nullable String openFile) {
        if (openFile != null) {
            return itemForResolved(processName, truncateFile(openFile),
                context.getString(R.string.window_tab_spoken_editing, processName, openFile));
        }
        return itemForResolved(processName, truncateProcess(processName), processName);
    }

    /** Terminal editors whose foreground presence means "show the open file, not the process". */
    public static boolean isEditor(@Nullable String process) {
        if (process == null) return false;
        switch (process.toLowerCase(Locale.ROOT)) {
            case "vim":
            case "vi":
            case "nvim":
            case "neovim":
            case "nano":
            case "emacs":
            case "emacsclient":
            case "hx":
            case "helix":
            case "micro":
            case "kak":
            case "kakoune":
            case "ne":
            case "joe":
            case "vis":
            case "ed":
                return true;
            default:
                return false;
        }
    }

    /** Directory basename for a foreground-derived cwd, middle-truncated like the idle label. */
    @NonNull
    public static String directoryLabel(@Nullable String cwd) {
        return directoryName(cwd, null);
    }

    /**
     * The most a pill's text runs to. The row is a phone's status bar: a pill carries one short
     * item - the open file, the process, the directory - and the glyph in its slot says the rest.
     */
    static final int LABEL_MAX_CHARS = 9;

    /**
     * Programs whose name only reads as itself whole: cut to nine characters, terminal-browser is
     * "termi…ser", which names nothing. Their chips get {@link #WIDE_CHIP_MAX_DP} to hold it.
     */
    private static final Set<String> WHOLE_NAMES = Collections.singleton("terminal-browser");

    /** The widest chip, for a {@link #WHOLE_NAMES} label: sixteen characters at 10.5sp. */
    private static final int WIDE_CHIP_MAX_DP = 124;

    /**
     * A chip showing a program's status: about 22 characters at 10.5sp, so "claude needs input
     * 40%" stays whole; a longer name still ends in an ellipsis.
     */
    private static final int STATUS_CHIP_MAX_DP = 176;

    @NonNull
    public static String truncateProcess(@NonNull String process) {
        if (WHOLE_NAMES.contains(process)) return process;
        return middleEllipsize(process, LABEL_MAX_CHARS);
    }

    /**
     * Middle-truncate a filename while preserving its extension where possible, e.g.
     * {@code terminal…java}. Falls back to plain middle truncation when the extension is too long
     * to keep.
     */
    @NonNull
    public static String truncateFile(@NonNull String name) {
        int maxChars = LABEL_MAX_CHARS;
        String cleaned = name;
        if (cleaned.length() <= maxChars) return cleaned;
        int dot = cleaned.lastIndexOf('.');
        if (dot <= 0 || dot == cleaned.length() - 1) return middleEllipsize(cleaned, maxChars);
        String base = cleaned.substring(0, dot);
        String ext = cleaned.substring(dot + 1);
        // Only worth preserving when the extension still leaves room for a meaningful head.
        if (ext.length() > maxChars - 3) return middleEllipsize(cleaned, maxChars);
        int head = maxChars - ext.length() - 1;
        if (head < 1) return middleEllipsize(cleaned, maxChars);
        return base.substring(0, head) + "…" + ext;
    }

    /** The chip glyph for {@code process}; the table lives in {@link ProcessGlyphs}. */
    @NonNull
    private static String processGlyph(@Nullable String process) {
        return ProcessGlyphs.forProcess(process);
    }

    /** Public so a named tab can keep the process glyph the derived label would have picked. */
    @Nullable
    public static String processName(@Nullable String title) {
        String cleaned = clean(title);
        if (cleaned == null) return null;
        int inDirectory = cleaned.indexOf(" in <");
        if (inDirectory > 0) cleaned = cleaned.substring(0, inDirectory);
        int separator = cleaned.indexOf(' ');
        if (separator > 0) cleaned = cleaned.substring(0, separator);
        int slash = cleaned.lastIndexOf('/');
        if (slash >= 0) cleaned = cleaned.substring(slash + 1);
        cleaned = cleaned.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._+-]", "");
        return cleaned.isEmpty() ? null : cleaned;
    }

    @NonNull
    private static String directoryName(@Nullable String cwd, @Nullable String title) {
        String path = clean(cwd);
        if (path == null) {
            String cleanedTitle = clean(title);
            if (cleanedTitle != null) {
                int open = cleanedTitle.lastIndexOf('<');
                int close = cleanedTitle.lastIndexOf('>');
                if (open >= 0 && close > open) path = cleanedTitle.substring(open + 1, close);
                else if (cleanedTitle.endsWith(" ~")) path = "home";
            }
        }
        if (path == null || path.equals(TermuxConstants.TERMUX_HOME_DIR_PATH) || path.equals("~")) {
            return "home";
        }
        while (path.length() > 1 && path.endsWith("/")) path = path.substring(0, path.length() - 1);
        int slash = path.lastIndexOf('/');
        String leaf = slash >= 0 ? path.substring(slash + 1) : path;
        if (leaf.isEmpty()) leaf = "/";
        return middleEllipsize(leaf, LABEL_MAX_CHARS);
    }

    @NonNull
    static String middleEllipsize(@NonNull String value, int maxChars) {
        if (value.length() <= maxChars || maxChars < 5) return value;
        int tail = Math.max(2, maxChars / 3);
        int head = maxChars - tail - 1;
        return value.substring(0, head) + "…" + value.substring(value.length() - tail);
    }

    @Nullable
    private static String clean(@Nullable String value) {
        if (value == null) return null;
        String cleaned = value.replace('\n', ' ').replace('\r', ' ').trim().replaceAll("\\s+", " ");
        return cleaned.isEmpty() ? null : cleaned;
    }

    @NonNull
    private static String glyph(int codePoint) {
        return new String(Character.toChars(codePoint));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** A blur radius is not a layout distance: rounding 1.5dp to whole pixels coarsens the halo. */
    private float dpF(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
