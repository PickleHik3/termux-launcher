package com.termux.app.wall;

import android.content.Context;
import android.graphics.LightingColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.Trace;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowInsets;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;

import com.termux.app.chrome.CornerZones;
import com.termux.app.haptics.Haptics;
import com.termux.app.launcher.home.HomePageTransition;
import com.termux.app.page.PageKind;
import com.termux.view.HoldTiming;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The pane wall: fixed, full-size places side by side — Home and the Terminal — of which
 * exactly one is on screen at rest. It wraps the terminal's pane host as the Terminal's page, so
 * the terminal never resizes for the wall and {@code TerminalPaneController} never learns the wall
 * exists. The display's frame is the Display page's view ({@link PageKind#DISPLAY}, ADR 0015
 * A3b), a page of its own beside the others; the Terminal's page is the pane host alone.
 *
 * <p>Not a {@code ViewPager2}: its pages must never be recycled (a recreated terminal or X
 * surface is a lost session), and its centre page runs its own
 * {@code requestDisallowInterceptTouchEvent} traffic. Three children, one offset and one spring
 * is the whole mechanism. The one touch the wall reads for itself is the border drag
 * ({@link BorderDrag}): a press held on the current page's border, then dragged sideways, which
 * is how a finger pages the wall on every place and in every mode — and, on the bottom border, a
 * vertical swipe without the hold, which carries the keyboard up or down under the finger
 * ({@link KeyboardReveal}) and is marked by a small grabber ({@link BorderGrabber}); and on the
 * top border its mirror, which folds and unfolds the status bar under the finger by the same rule
 * and wears the same grabber.
 *
 * <p>Every page is laid out at the host's size and moved with {@code translationX}, so a page
 * change and a whole drag cost no layout work. Only the pages on screen are laid out at all: a
 * page parked off screen keeps its last layout — the widget grid is not re-cut, the display's
 * surface not resized, for a change to the frame it cannot be seen in — and is laid out again in
 * the frame that brings it back (see {@link #applyPagePositions}).
 *
 * <p>The terminal page's margins are every page's margins. The activity lays the pane host out
 * inside the frame insets the surface editor decides — the dock's side gap, the border's air —
 * by setting margins on it, and the places beside it have to sit inside the same frame or the
 * wall reads as three differently sized sheets. So the wall reads the terminal page's
 * {@link MarginLayoutParams} and applies them to all of its pages; margins on the other pages are
 * ignored.
 */
public final class PaneWallLayout extends ViewGroup
        implements com.termux.app.chrome.LiveBackdrop.Wall, com.termux.app.chrome.GlassPose.Pages {

    // A slide is a page's spring (SettleSpring.page, the one the Home pages settle on too) that
    // starts where the finger let go and at the finger's own speed, so the release has no seam,
    // and lands without passing its rest. The same time whatever the destination, too: the slide
    // keeps its own clock (WallSlideClock), so the frames an arrival costs stretch it rather than
    // skip it.

    /**
     * How much longer than its way the slide's ticker is allowed to run before the slide is cut
     * short and settles where it stands: the ceiling under which a run of long frames can stretch
     * it.
     */
    private static final int SLIDE_STRETCH_CEILING = 2;

    public interface Listener {
        /** The wall has committed to a different page; the slide may still be running. */
        default void onWallPageChanged(@NonNull PageKind page) { }
        /** The slide has stopped, with {@code page} at rest on screen. */
        default void onWallPageSettled(@NonNull PageKind page) { }
        /**
         * The wall has committed to the cell of page {@code pageId}, of kind {@code page}
         * (ADR 0016); the slide may still be running. Tells {@link #onWallPageChanged} unless
         * overridden.
         */
        default void onWallCellChanged(int pageId, @NonNull PageKind page) {
            onWallPageChanged(page);
        }
        /**
         * The slide has stopped on the cell of page {@code pageId}, of kind {@code page}: the
         * moment a still there gives way to its kind's view. Tells {@link #onWallPageSettled}
         * unless overridden.
         */
        default void onWallCellSettled(int pageId, @NonNull PageKind page) {
            onWallPageSettled(page);
        }
        /**
         * A drag released past the row's last page ({@code steps} +1 at the right end) would have
         * paged on. True when the host takes the swipe (the wall then springs back).
         */
        default boolean onWallPastEnd(@NonNull PageKind page, int steps) { return false; }
        /** The wall moved: {@code offsetPx} is signed distance from the current page's rest. */
        default void onWallOffsetChanged(float offsetPx) { }
        /**
         * The Terminal page just went fully off screen, or just came back. Unlike the other
         * places it is never {@code INVISIBLE} (see {@link #applyPagePositions}), so nothing in
         * the view hierarchy notices it leaving on its own any more; this is the signal that
         * stands in for that, for the things a hidden terminal has to pause — kitty animations,
         * the cursor blinker, focus, accessibility — across every pane the terminal page holds.
         */
        default void onTerminalOffScreenChanged(boolean offScreen) { }
        /**
         * A Linux window just came to stand over the Terminal page, or went. The page stays where
         * it is (at alpha 0 while covered), so this is what tells its panes they cannot be seen.
         */
        default void onTerminalCoverChanged(boolean covered) { }
        /**
         * Whether {@code page} tips like a plank ({@link PlankTilt}) under a border drag — Fancier
         * Glass, with the phone animating. Asked as the drag claims the finger, for the page the
         * wall rests on and each page beside it, since the page arriving tips too.
         */
        default boolean isPlankTiltEnabled(@NonNull PageKind page) { return false; }
        /**
         * Whether a vertical swipe off the current page's bottom border — from the air between the
         * page's foot and the wall's, or a row into the page by the grabber
         * ({@link BorderDrag}) — is the keyboard's; asked as each
         * finger lands, and by the grabber that marks the border ({@link BorderGrabber}), which is
         * drawn only while it is.
         */
        default boolean isBorderKeyboardSwipeEnabled() { return false; }
        /**
         * A swipe off the bottom border asked for the keyboard, up to open and down to close:
         * the release-only path, for a swipe the keyboard could not follow
         * ({@link #onKeyboardRevealBegin} answered 0).
         */
        default void onBorderKeyboardSwipe(boolean open) { }
        /**
         * A keyboard swipe was just claimed, going up ({@code opening}) or down: the keyboard
         * is to follow the finger from here ({@link KeyboardReveal}). Answers the height in px
         * the finger drives it over — the keyboard's own — or 0 where it cannot follow (a
         * floating keyboard, the phone's own, one switched off, one already where the swipe
         * points), and then the release asks through {@link #onBorderKeyboardSwipe} as it always
         * has. Answering more than 0 takes the keyboard until {@link #onKeyboardRevealEnd}.
         */
        default int onKeyboardRevealBegin(boolean opening) { return 0; }
        /** How much of the keyboard shows for this frame of the swipe or its settle, 0 to 1. */
        default void onKeyboardRevealProgress(float reveal) { }
        /**
         * The keyboard the swipe drove came to rest, up ({@code open}) or down: where it began
         * for a swipe let go short or cancelled, the other state for one that went through.
         */
        default void onKeyboardRevealEnd(boolean open) { }
        /**
         * Whether a vertical swipe off the current page's top border — from the air between the
         * wall's top and the page's, or a row into the page by the grabber
         * ({@link BorderDrag}) — drives the status bar's fold: only
         * where the bar stands along the top and can unfold. Asked as each finger lands, and by
         * the top grabber on every frame the wall draws, so it has to be cheap.
         */
        default boolean isBorderStatusSwipeEnabled() { return false; }
        /**
         * A swipe off the top border asked for the status bar unfolded ({@code expand}, down) or
         * folded (up): the release-only path, for a swipe the bar did not follow
         * ({@link #onStatusFoldBegin} answered 0, or motion is reduced).
         */
        default void onBorderStatusSwipe(boolean expand) { }
        /**
         * A status bar swipe was just claimed, going down ({@code expanding}) or up: the bar's
         * fold is to follow the finger from here. Answers the fold's whole way in px — the open
         * bar's height less the folded one's — or 0 where it cannot follow (the bar already where
         * the swipe points, or a fold still landing), and then the release asks through
         * {@link #onBorderStatusSwipe}. Answering more than 0 takes the fold until
         * {@link #onStatusFoldEnd}.
         */
        default int onStatusFoldBegin(boolean expanding) { return 0; }
        /**
         * One frame of the fold under the finger: {@code towardOpenPx} is how far the finger has
         * taken the bar from the form it had, positive the way it opens, held to the fold's way.
         */
        default void onStatusFoldProgress(float towardOpenPx) { }
        /**
         * The finger let go of the fold, or lost it: land the bar unfolded ({@code expanded}) or
         * folded, from where the finger left it, at {@code towardOpenVelocityPxPerSec} (positive
         * the way it opens; 0 for a fold that was taken away rather than let go).
         */
        default void onStatusFoldEnd(boolean expanded, float towardOpenVelocityPxPerSec) { }
        /**
         * The page a held border sank ({@link PageSink}) is drawn at {@code scale} about its
         * centre, 1 once it is back at rest: for chrome drawn outside the page that frames it.
         */
        default void onPageSinkChanged(@NonNull PageKind page, float scale) { }
        /**
         * A page's plank tilt or sink dim changed on a frame that neither the slide
         * ({@link #onWallOffsetChanged}) nor the sink ({@link #onPageSinkChanged}) reports: a
         * drag claiming a moving wall, a surface page's stand-in joining mid-motion. Glass on the
         * pages is aimed past their transforms and re-aims here.
         */
        default void onPagePoseChanged() { }
        /**
         * Whether {@code page} holds another page of its own kind {@code steps} away on the row:
         * the next or previous window inside the Terminal's view ({@link WallRow}). A border
         * drag toward it moves the wall as toward any page, and its commit is a step inside
         * {@code page} ({@link #onInnerStep}) rather than a slide to another view.
         */
        default boolean hasInnerPage(@NonNull PageKind page, int steps) { return false; }
        /**
         * A border drag committed to the page {@code steps} away inside {@code page}, and the
         * wall still stands where the finger left it: the moment to take a picture of what is
         * leaving. {@link #onInnerStep} follows at once, with the wall back at rest.
         */
        default void onInnerStepBegin(@NonNull PageKind page, int steps) { }
        /**
         * The wall is back at rest on {@code page} after an inner step: the arriving page comes in
         * from {@code fromPx} beside its rest ({@link #nudgePage}), which is where the drag had
         * already brought it.
         */
        default void onInnerStep(@NonNull PageKind page, int steps, float fromPx) { }
        /**
         * Whether a border drag on {@code page} pages the wall. A Home page has no border: it
         * pages by a plain swipe anywhere, which its own view reads ({@link #beginPlainDrag}).
         * The keyboard and status swipes off its borders are asked separately.
         */
        default boolean isBorderPagingEnabled(@NonNull PageKind page) { return true; }
        /**
         * Whether a display runs on the Display page: its picture then owns the page to its rim
         * ({@link BorderReach#ownsContent}). Asked as a finger lands and as the borders are
         * published; {@link #refreshBorderReach} is the call when it changes.
         */
        default boolean isDisplayRunning() { return true; }
        /**
         * Whether a sideways swipe that starts at the screen point ({@code rawX}, {@code rawY})
         * inside {@code page} — on a terminal's text — pages the wall as a slide off a border
         * does ({@link BorderDrag}): the terminal there gives the swipe away
         * ({@link com.termux.app.terminal.TerminalBodySwipe}). Asked once as a finger lands
         * inside the page, on a wall that can page; it may look the point up in the views.
         */
        default boolean isBodySwipePaging(@NonNull PageKind page, float rawX, float rawY) {
            return false;
        }
        /**
         * Whether a clearly sideways swipe that starts at the screen point ({@code rawX}, {@code
         * rawY}) in {@code page}'s last row, on the seam band above the bottom border ({@link
         * SeamSwipe}), pages the wall: the terminal there gives the swipe away. The band is the
         * border's, so the body swipe's setting does not turn it off. Asked once as a finger
         * lands there, on a wall that can page.
         */
        default boolean isSeamSwipePaging(@NonNull PageKind page, float rawX, float rawY) {
            return isBodySwipePaging(page, rawX, rawY);
        }
        /**
         * A drag is taking the wall from {@code page}, a border drag or Home's plain swipe past
         * its last page: the moment to put the neighbouring view on the page beside the seam
         * (the first window when leaving Home) while it is still off screen.
         */
        default void onWallDragBegin(@NonNull PageKind page) { }
        /**
         * A drag on {@code page} now heads {@code steps} away (-1 bringing in the page on the
         * left, +1 the one on the right): on its first move, and again on each reversal. Asked
         * before the frame's offset is worked out, so the listener may re-build the page list
         * ({@link #setPages}) to put the page that way in place (ADR 0015: one Home frame,
         * re-bound to the Home run the drag heads for).
         */
        default void onWallDragHeading(@NonNull PageKind page, int steps) { }
    }

    private final Map<PageKind, View> mPageViews = new EnumMap<>(PageKind.class);
    /** No page: a cell id that is none of the wall's. */
    public static final int NO_PAGE = Integer.MIN_VALUE;
    /** A cell's position while a far jump leaves it out of the slide (W3). */
    private static final int HIDDEN = Integer.MAX_VALUE;
    /** One cell per page of the wall, in order (ADR 0016). */
    private List<Cell> mCells = Collections.singletonList(
        new Cell(kindPageId(PageKind.TERMINAL), PageKind.TERMINAL, null));
    /** The page kinds the cells hold, in the order of their first cell. */
    private List<PageKind> mKinds = Collections.singletonList(PageKind.TERMINAL);
    /** The page whose cell the wall is on. */
    private int mCurrentId = kindPageId(PageKind.TERMINAL);
    /** The kind of {@link #mCurrentId}'s page. */
    @NonNull private PageKind mCurrent = PageKind.TERMINAL;
    /** The binding: the page whose cell each kind's one view stands at. */
    private final Map<PageKind, Integer> mBoundIds = new EnumMap<>(PageKind.class);
    /**
     * The kinds whose view has nothing to show yet (the Terminal page with no window): the page
     * their view is bound to shows its card still on top of it, not live (ADR 0016 section 6).
     */
    private final java.util.Set<PageKind> mUnreadyKinds = java.util.EnumSet.noneOf(PageKind.class);
    /** The card still of each page whose cell has needed one, by page id. */
    private final Map<Integer, PageCardView> mCards = new java.util.HashMap<>();
    /**
     * Each page's last picture, taken as its kind's view left it (ADR 0016 section 2), shown in
     * its still; half the wall's size. The bitmaps are this layout's to recycle.
     */
    private final PageStillPolicy.Pictures<android.graphics.Bitmap> mPictures =
        new PageStillPolicy.Pictures<>();
    /** Told of each picture just before this layout recycles it; see {@link #setOnPictureDropped}. */
    @Nullable private androidx.core.util.Consumer<android.graphics.Bitmap> mOnPictureDropped;
    /**
     * During a far jump's slide (W3), the page the wall left: it stands one width beside the
     * arriving cell, and every other cell is out of the slide. {@link #NO_PAGE} otherwise.
     */
    private int mJumpFromId = NO_PAGE;
    /** Where that page stands from the arriving cell, in widths: -1 or +1. */
    private int mJumpSide;
    {
        mBoundIds.put(PageKind.TERMINAL, kindPageId(PageKind.TERMINAL));
    }
    @Nullable private Listener mListener;

    /** Signed distance from the current page's rest position, in px. */
    private float mOffsetPx;
    @Nullable private ValueAnimator mSlide;
    private boolean mSliding;
    /** Where the slide under way started, from the current page's rest; NaN while none runs. */
    private float mSlideFromPx = Float.NaN;
    private boolean mDragging;
    /** Overview before the first page (#356); null where nothing stands there. */
    @Nullable private OverviewEdge mOverviewEdge;
    /**
     * The swipe between the first page and Overview under way: {@link OverviewEdgePolicy#PULL},
     * {@link OverviewEdgePolicy#RETURN}, or 0 for none. While it runs the offset is the reveal.
     */
    private int mOverviewSwipe;
    /** This drag already asked Overview to come in, so a refusal is asked once, not per move. */
    private boolean mOverviewAsked;
    /** The settle of a swipe to or from Overview; null while none runs. */
    @Nullable private ValueAnimator mOverviewSettle;
    /** One page slid in from beside its place on top of wherever the wall puts it. */
    @Nullable private PageKind mNudgePage;
    private float mNudgePx;
    @Nullable private ValueAnimator mNudge;
    /**
     * The view a nudge carries off beside the one it brings in; null for a nudge that carries
     * nothing off.
     */
    @Nullable private View mNudgeLeaving;
    /** A swap and its nudge are being set up: their positions are applied once, together. */
    private boolean mDeferPositions;
    /** The Terminal's pane host: its page's view while a terminal window is in front. */
    @Nullable private View mTerminalHost;
    private boolean mReducedMotion;
    /** Uptime the wall last came to rest, for the grabbers' fade-in; -1 while it is off its rest. */
    private long mGrabberRestSinceMs;
    private boolean mGesturesEnabled = true;
    /**
     * A slide from one view to another ({@link #goTo} to a different page) is under way. Outside
     * one, a view standing beside a page with more pages of its own on that side is placed one
     * further out ({@link #applyPagePositions}), so a drag toward the next window shows the
     * window's arrival and not the view after the windows.
     */
    private boolean mCrossSlide;
    /**
     * Whether the last {@link #applyPagePositions} call reported the Terminal page off screen, or
     * {@code null} before the first call, so that first call always tells the listener where it
     * stands rather than only on a change from some assumed starting state.
     */
    @Nullable private Boolean mTerminalOffScreen;
    /** The border drag under way, if any; one instance, so a gesture allocates nothing. */
    private final BorderDrag mBorderDrag = new BorderDrag();
    /** The current page's border zones, refilled for every press ({@link #loadBorderZone}). */
    private final BorderDrag.Zone mBorderZone = new BorderDrag.Zone();
    /** Scratch for {@link #borderZone}; main thread only. */
    private final float[] mBorderZoneBounds = new float[4];
    /**
     * How much of each side border the phone's back swipe leaves to the wall, in dp. The side
     * borders lie inside the back swipe's strip, which takes any sideways drag that starts there,
     * so a hold could never page from them. Android grants a window 200dp of such exclusions per
     * edge; the A–Z pull tab ({@code AzPullTabLayer}) asks for its 56dp touch on a side too, so
     * the wall keeps to the rest.
     */
    private static final float SIDE_BACK_EXCLUSION_DP = 144f;
    /** The side stretches last handed to {@link #setSystemGestureExclusionRects}, in px. */
    private final Rect mBackExclusionLeft = new Rect();
    private final Rect mBackExclusionRight = new Rect();
    /** Where the armed finger landed, in the wall's coordinates: what the child's cancel says. */
    private float mBorderDownX;
    private float mBorderDownY;
    /** Held from the claim to the lift, for the release velocity the settle reads. */
    @Nullable private VelocityTracker mBorderVelocity;
    /**
     * Its own handler rather than {@link View#postDelayed}: a detached view queues those until
     * it is attached, and the hold has to fire or be cancelled on its own clock.
     */
    private final Handler mHoldHandler = new Handler(Looper.getMainLooper());
    private final Runnable mHoldElapsed = this::onBorderHoldElapsed;
    /** The border hold that pages the row once ({@link BorderHold}), and the glyph it fills. */
    private final BorderHold mPageHold = new BorderHold();
    private final BorderHoldGlyph mPageHoldGlyph = new BorderHoldGlyph();
    private final Runnable mPageHoldElapsed = this::onPageHoldElapsed;
    private final Runnable mPageHoldGlyphStart = this::invalidate;
    /** Frame-source counter for the idle audit: borderHold. */
    private static final com.termux.terminal.FrameProbe.Source BORDERHOLD =
        com.termux.terminal.FrameProbe.source("borderHold");
    /** True only inside {@link #cancelChildGesture()}: that cancel is the child's, not the stream's. */
    private boolean mCancellingChild;
    /**
     * The places whose pages tip under this drag ({@link PlankTilt}): the one the wall rests on
     * and the ones beside it that the listener lets tip, from the drag's claim to the wall's
     * settle; empty while no plank is engaged.
     */
    private final java.util.EnumSet<PageKind> mPlankPlaces =
        java.util.EnumSet.noneOf(PageKind.class);
    /**
     * Those places' pages that are tipping now, each on a hardware layer. A page joins once it
     * has been laid out, since its pivot is its own centre. Their angles are written beside their
     * translations in {@link #applyPagePositions}, so the tilt and the slide are one motion.
     */
    private final List<View> mTiltPages = new ArrayList<>(3);
    /**
     * The page the finger held and how far from its centre line it pressed, in px: the weight
     * every plank leans toward ({@link PlankTilt#lean}). It stays where it pressed on that page,
     * so after the lift it travels with the page and the planks keep leaning the same way while
     * the settle lays them flat.
     */
    @Nullable private View mWeightPage;
    private float mWeightOffsetPx;
    /** The keyboard swipe's grabber on the current page's bottom border. */
    @NonNull private final BorderGrabber mGrabber;
    /** The wall offset and sink the grabber was last drawn for, so a still wall redraws nothing. */
    private float mGrabberDrawnOffsetPx = Float.NaN;
    private float mGrabberDrawnSink = Float.NaN;
    /** The status bar swipe's grabber on the current page's top border. */
    @NonNull private final BorderGrabber mStatusGrabber;
    /** The glow along the border a hold that can page is on ({@link BorderGlow}). */
    @NonNull private final BorderGlow mGlow;
    /** The page the glow is drawn on: the one the wall rested on when the finger landed. */
    @Nullable private View mGlowPage;
    /**
     * The glow's page's size when the press lit it: the frame the glow stays in
     * ({@link BorderGlow#heldExtent}).
     */
    private int mGlowPageWidth;
    private int mGlowPageHeight;
    /**
     * Where the bottom border's glow lies for the press that lit it, in its page's own pixels: the
     * pressed pane's {@code left, right, bottom} ({@link PaneEdges}), and how far down the air
     * below the page reached ({@link BorderGlow#belowBand}).
     */
    private final float[] mGlowEdge = new float[3];
    private float mGlowAirBottom;
    /** Where the terminal page's panes stand along its bottom border; null: the page's frame. */
    @Nullable private PaneEdges mTerminalEdges;
    /**
     * The status bar's fold the finger drives ({@link Listener#onStatusFoldBegin}): its whole way
     * in px from the claim to the lift, 0 while no fold is engaged. The fold is carried on the
     * keyboard's reveal arithmetic ({@link KeyboardReveal}) with the direction turned over, since
     * the bar opens away from the top border as the keyboard opens away from the bottom one.
     */
    private int mFoldTravelPx;
    /** Whether the bar was unfolded when the engaged fold began. */
    private boolean mFoldFromOpen;
    /** How far unfolded the finger has the bar: 0 folded, 1 open. */
    private float mFold;
    /** Reused for the wall's place in its window, so a press allocates nothing. */
    private final int[] mWindowLocation = new int[2];
    /** Scratch for {@link #dockTopInWall}: the dock's place in the window. */
    private final int[] mDockLocation = new int[2];
    /** A Home page's grabber at rest and the box its swipe starts in ({@link #loadHomeGrabber}). */
    private final float[] mHomePill = new float[4];
    private final float[] mHomeHit = new float[4];
    /** The dock's top the Home grabber was last drawn over, so a dock that moves redraws it. */
    private float mDrawnDockTop = Float.NaN;
    /** Whether the dock's page dashes stood in for Home's grabber when it was last drawn. */
    private boolean mDrawnHomeDashes;
    /** Whether the last draw painted Home's grabber ({@link #watchGrabbersShown}). */
    private boolean mDrawnGrabberShown;
    /** Whether the last draw painted the top border's grabber ({@link #watchGrabbersShown}). */
    private boolean mDrawnStatusGrabberShown;
    /**
     * Watches the grabbers' switch and the dock under Home's grabber before each frame: the
     * keyboard swipe goes on and off with the keyboard (on Home it is on while a launcher keyboard
     * is up), and the dock rides up and down with the keyboard by its own layout and translation,
     * and the wall is told of neither.
     */
    private final android.view.ViewTreeObserver.OnPreDrawListener mDockWatch = () -> {
        watchGrabbersShown();
        watchDock();
        return true;
    };
    /**
     * The keyboard's height the finger drives the reveal over ({@link KeyboardReveal}), from a
     * keyboard swipe the listener took ({@link Listener#onKeyboardRevealBegin}) until the settle
     * lands; 0 while no reveal is engaged.
     */
    private int mRevealTravelPx;
    /** Whether the keyboard was up when the engaged reveal began. */
    private boolean mRevealFromOpen;
    /** How much of the keyboard shows: 0 down, 1 up. */
    private float mReveal;
    /** The reveal, and the finger's y, the finger is measured from. */
    private float mRevealStart;
    private float mRevealAnchorY;
    /** Where the settle running is taking the keyboard. */
    private boolean mRevealTarget;
    @Nullable private ValueAnimator mRevealSpring;
    /**
     * The page a held border sank ({@link PageSink}), from the hold's claim until it has sprung
     * back to rest after the lift, and its place; null while none is.
     */
    @Nullable private View mSinkPage;
    @Nullable private PageKind mSinkPlace;
    /** How far {@link #mSinkPage} is down: 0 at rest, 1 fully sunk, a little past either mid-spring. */
    private float mSink;
    /** The held side border for the plank's press: -1 left, +1 right, 0 top or bottom. */
    private int mSinkSide;
    /**
     * Whether the sunk page is dimmed, on a hardware layer. Not the display window showing its live
     * surface: a SurfaceView follows a scale on its frame but would be stranded by a layer. Its
     * stand-in ({@link SurfacePage}) takes the layer, from the moment it is up.
     */
    private boolean mSinkLayered;
    @Nullable private ValueAnimator mSinkSpring;
    /** The sunk page's layer paint; its colour filter is the dim, one cached filter per level. */
    private final Paint mSinkPaint = new Paint();
    private static final int SINK_DIM_STEPS = 16;
    @Nullable private LightingColorFilter[] mSinkDimFilters;
    private int mSinkDimLevel = -1;
    /**
     * The places whose surface pages ({@link SurfacePage}) were asked to hold still for the motion
     * under way, from its start until the wall rests with every sink risen.
     */
    private final java.util.EnumMap<PageKind, com.termux.app.window.Hold> mStillPlaces =
        new java.util.EnumMap<>(PageKind.class);
    /** The wall's wait on a surface page's still: named, released by the still or by the rest. */
    static final String STILL_HOLD = "wall-still";
    /** Settings' Page transition, which poses the pages as they slide ({@link WallPageTransition}). */
    @NonNull private HomePageTransition mTransition = HomePageTransition.DEFAULT;
    /** Scratch for one page's pose; main thread only. */
    private final HomePageTransition.Transform mPose = new HomePageTransition.Transform();
    /**
     * Each page view's {@code {slide, scale}}: where the slide puts it, in px from its rest — the
     * position an effect poses it from, and what every reader of "where is this page" reads, since
     * its translation is the effect's — and the scale its pose gives it, which the sink multiplies.
     * Weak, so a view that leaves the wall is not kept for it.
     */
    private final Map<View, float[]> mSlides = new WeakHashMap<>();
    /** The pages an effect poses now (scaled, faded or turned), each on a hardware layer. */
    private final List<View> mPosedPages = new ArrayList<>(3);
    /** Whether a page or window waits on the side the wall is moving toward, this frame. */
    private boolean mTurning;
    /** Whether the wall is moving across the seam between Home and the Terminal, this frame. */
    private boolean mSeamSlide;
    /**
     * Two children whose drawing is swapped while they share the screen, so the page the effect
     * puts on top is drawn over the other ({@link WallPageTransition#topSide}); -1 while none are.
     */
    private int mSwapLow = -1;
    private int mSwapHigh = -1;

    public PaneWallLayout(@NonNull Context context) {
        this(context, null);
    }

    public PaneWallLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setClipChildren(false);
        setClipToPadding(false);
        mGrabber = new BorderGrabber(this);
        mStatusGrabber = new BorderGrabber(this, true);
        mGlow = new BorderGlow(this);
    }

    public void setListener(@Nullable Listener listener) {
        mListener = listener;
    }

    /**
     * Settings' Page transition: how the pages turn as the wall slides between Home and the
     * Terminal and between windows. Read as the launcher comes to the front.
     */
    public void setPageTransition(@NonNull HomePageTransition effect) {
        if (effect == mTransition) return;
        mTransition = effect;
        applyPagePositions();
    }

    @NonNull
    public HomePageTransition pageTransition() {
        return mTransition;
    }

    /**
     * Where {@code view}'s slide puts it, in px from its rest: its translation under the slide,
     * and the position an effect poses it from under any other. What "where is this page" means.
     */
    public float slidePx(@NonNull View view) {
        float[] slide = mSlides.get(view);
        return slide == null ? view.getTranslationX() : slide[0];
    }

    /**
     * The terminal page's alpha as the wall last placed it ({@link #placePage}): its pose's while
     * a transition fades it, 0 while it is parked off screen, 1 otherwise and before it is added.
     */
    public float terminalPageAlpha() {
        return mTerminalHost == null ? 1f : mTerminalHost.getAlpha();
    }

    /**
     * A window is about to be pictured as it leaves ({@code DepartureCard}): the Terminal's page
     * drops its pose for the capture and stands flat at
     * {@link WallPageTransition#departureCaptureSlidePx}, so the card can be posed from there and
     * begin where the page stood. Nothing changes under the slide. The next placement poses the
     * page again; nothing is drawn in between.
     */
    public void flattenForDeparture() {
        View page = mPageViews.get(PageKind.TERMINAL);
        if (page == null || !mPosedPages.contains(page)) return;
        page.setTranslationX(WallPageTransition.departureCaptureSlidePx(mTransition,
            slidePx(page), getWidth()));
        float sink = page == mSinkPage ? PageSink.scale(mSink) : 1f;
        page.setScaleX(sink);
        page.setScaleY(sink);
        page.setRotationY(0f);
        page.setAlpha(1f);
    }

    public void setReducedMotion(boolean reduced) {
        mReducedMotion = reduced;
    }

    /**
     * Register the view that is one of the wall's places. Pass null to take a place away; the
     * view itself must already be a child of this layout (the terminal page comes from the
     * layout file, the others are added by their controllers).
     */
    public void setPageView(@NonNull PageKind page, @Nullable View view) {
        if (page == PageKind.TERMINAL) mTerminalHost = view;
        registerPageView(page, view);
    }

    /**
     * The live neighbour windows' views, previous then next ({@link LiveNeighbourPolicy}):
     * containers the pane controller fills with the adjacent windows' pane trees. The wall adds
     * them as its children, lays them out as the Terminal page and stands them one width either
     * side of it while it moves; at rest they are {@code GONE} but still laid out at the Terminal
     * page's size, so a resize reaches their shells at rest. An empty container is never shown.
     *
     * @param prepare run as a drag takes the wall from the Terminal, before anything moves, so
     *                the containers hold the windows beside the one in front now
     */
    public void setInnerNeighbourViews(@Nullable View previous, @Nullable View next,
                                       @Nullable Runnable prepare) {
        View[] views = {previous, next};
        for (int slot = 0; slot < 2; slot++) {
            View old = mInnerNeighbours[slot];
            View view = views[slot];
            if (old == view) continue;
            if (old != null && old.getParent() == this) removeView(old);
            mInnerNeighbours[slot] = view;
            if (view == null) continue;
            if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
            view.setVisibility(GONE);
            // Right after the Terminal page, so it draws as the page beside it would.
            int at = mTerminalHost == null ? -1 : indexOfChild(mTerminalHost);
            addView(view, at < 0 ? getChildCount() : at + 1);
        }
        mPrepareInnerNeighbours = prepare;
        applyPagePositions();
    }

    /** See {@link #setInnerNeighbourViews}: previous, next. */
    private final View[] mInnerNeighbours = new View[2];

    /**
     * A Linux window in front of the Terminal's row (spec #384, #392): drawn in the Terminal
     * page's place and posed as it is, while the pane host behind it is drawn at zero alpha, as
     * off screen. {@code GONE} while a terminal window is in front.
     */
    @Nullable private View mTerminalCover;
    private boolean mTerminalCoverShown;

    /** The view {@link #setTerminalCoverShown} stands in the Terminal page's place; null takes it away. */
    public void setTerminalCover(@Nullable View cover) {
        if (cover == mTerminalCover) return;
        View old = mTerminalCover;
        if (old != null && old.getParent() == this) removeView(old);
        if (old != null) mSlides.remove(old);
        mTerminalCover = cover;
        boolean wasShown = mTerminalCoverShown;
        mTerminalCoverShown = false;
        if (wasShown && mListener != null) mListener.onTerminalCoverChanged(false);
        if (cover != null) {
            if (cover.getParent() instanceof ViewGroup) ((ViewGroup) cover.getParent()).removeView(cover);
            cover.setVisibility(GONE);
            // Right after the Terminal page, so it draws over the pane host it hides.
            int at = mTerminalHost == null ? -1 : indexOfChild(mTerminalHost);
            addView(cover, at < 0 ? getChildCount() : at + 1);
        }
        applyPagePositions();
    }

    /** Whether the cover stands in the Terminal page's place: a Linux window is in front of the row. */
    public void setTerminalCoverShown(boolean shown) {
        boolean now = shown && mTerminalCover != null;
        if (now == mTerminalCoverShown) return;
        mTerminalCoverShown = now;
        if (mListener != null) mListener.onTerminalCoverChanged(now);
        applyPagePositions();
    }

    public boolean isTerminalCoverShown() {
        return mTerminalCoverShown;
    }

    /**
     * What the content in front is for the border and swipe rules: {@link PageKind#LINUX} while
     * the cover stands in the Terminal page's place, else the page in front.
     */
    @NonNull
    private PageKind frontContentPage() {
        return mCurrent == PageKind.TERMINAL && mTerminalCoverShown ? PageKind.LINUX : mCurrent;
    }

    /** The cover where the Terminal page stands, {@code onScreen} as it is; put away when not shown. */
    private void placeTerminalCover(float x, int width, boolean onScreen) {
        View cover = mTerminalCover;
        if (cover == null) return;
        if (!mTerminalCoverShown) {
            if (cover.getVisibility() != GONE) {
                unpose(cover);
                cover.setVisibility(GONE);
            }
            return;
        }
        poseOnWall(cover, x, width);
        cover.setVisibility(onScreen ? VISIBLE : INVISIBLE);
    }
    @Nullable private Runnable mPrepareInnerNeighbours;
    /** Between a released inner step's settle and its nudge (stepInside): the neighbours stay. */
    private boolean mInnerStepping;
    /** The nudge under way began inside an inner step, so the neighbours ride beside it. */
    private boolean mNudgeCarriesNeighbours;
    /** The released drag's wall speed while an inner step runs (stepInside), else NaN. */
    private float mInnerStepVelocity = Float.NaN;

    /**
     * Whether this pass measures and lays out {@code child}: a page on screen, and a live
     * neighbour beside the Terminal page even while it is off screen (INVISIBLE) or put away
     * (GONE, once filled and while the Terminal page is there). A neighbour is so sized for the
     * Terminal page's rest: a keyboard or chrome change resizes its shells then, and a crossing
     * lays it out at the size it already has.
     */
    private boolean isLaidOutNow(@NonNull View child) {
        int visibility = child.getVisibility();
        if (visibility == VISIBLE) return true;
        if (!isInnerNeighbour(child)) return false;
        if (visibility == INVISIBLE) return true;
        return mTerminalHost != null && mTerminalHost.getVisibility() != GONE
            && child instanceof ViewGroup && ((ViewGroup) child).getChildCount() > 0;
    }

    private boolean isInnerNeighbour(@NonNull View child) {
        return child == mInnerNeighbours[0] || child == mInnerNeighbours[1];
    }

    /**
     * Stands each live neighbour one width beside the Terminal page while the wall moves it,
     * as the page beside it would stand, and puts it away ({@code GONE}) otherwise.
     */
    private void placeInnerNeighbours(int width) {
        boolean terminalInFront = mCurrent == PageKind.TERMINAL && mTerminalHost != null
            && mPageViews.get(PageKind.TERMINAL) == mTerminalHost;
        boolean shown = LiveNeighbourPolicy.shown(terminalInFront, mDragging, mSliding,
            mNudgePage == PageKind.TERMINAL && mNudgeCarriesNeighbours, mInnerStepping);
        float terminalSlide = terminalInFront ? slideOf(mTerminalHost)[0] : 0f;
        for (int slot = 0; slot < 2; slot++) {
            View view = mInnerNeighbours[slot];
            if (view == null) continue;
            int side = LiveNeighbourPolicy.sideOf(slot);
            boolean filled = view instanceof ViewGroup && ((ViewGroup) view).getChildCount() > 0;
            if (!shown || !filled || !hasInnerPage(side)) {
                if (view.getVisibility() != GONE) {
                    unpose(view);
                    view.setVisibility(GONE);
                }
                continue;
            }
            float x = LiveNeighbourPolicy.slidePx(side, terminalSlide, width);
            poseOnWall(view, x, width);
            view.setAlpha(mPose.alpha);
            // No layout is asked for coming on screen: an INVISIBLE neighbour is laid out with
            // the pages (isLaidOutNow), and a filled one put away (GONE) was laid out at rest
            // already, so it comes on screen at the size it has. A released
            // step brings the leaving window on screen this way, and a pass there cost the frame.
            view.setVisibility(LiveNeighbourPolicy.onScreen(x, width) ? VISIBLE : INVISIBLE);
        }
    }

    private void registerPageView(@NonNull PageKind page, @Nullable View view) {
        View previous = mPageViews.get(page);
        if (previous != null && previous == mSinkPage && previous != view) finishSink();
        if (previous != null && previous != view && mTiltPages.contains(previous)) {
            releasePlankPage(previous);
        }
        if (previous != null && previous != view && previous == mWeightPage) mWeightPage = null;
        if (previous != null && previous != view && previous == mGlowPage) {
            mGlow.reset();
            mGlowPage = null;
        }
        // The view leaving this place is put flat; wherever it goes next places it again.
        if (previous != null && previous != view) unpose(previous);
        // A surface page leaving the wall lets go of its stand-in and the copy it kept.
        if (previous instanceof SurfacePage && previous != view) {
            endStillHold(mStillPlaces.remove(page));
            ((SurfacePage) previous).dropStill();
        }
        if (view == null) mPageViews.remove(page);
        else mPageViews.put(page, view);
        if (view != null && mUnreadyKinds.contains(page)) syncCards();
        applyPagePositions();
    }

    /**
     * Whether {@code kind}'s view is ready to show its page (true unless said otherwise): the
     * Terminal page's view with no window is not, and its cell shows its card still, on top of
     * the view, until a window arrives and the card gives way.
     */
    public void setKindReady(@NonNull PageKind kind, boolean ready) {
        if (ready ? !mUnreadyKinds.remove(kind) : !mUnreadyKinds.add(kind)) return;
        syncCards();
        applyPagePositions();
    }

    private boolean isReady(@NonNull PageKind kind) {
        return !mUnreadyKinds.contains(kind);
    }

    /** Where the terminal page's panes stand, for the bottom border's glow ({@link PaneEdges}). */
    public void setTerminalPaneEdges(@Nullable PaneEdges edges) {
        mTerminalEdges = edges;
    }

    @Nullable
    public View pageView(@NonNull PageKind page) {
        return mPageViews.get(page);
    }

    /**
     * One page of the wall as the layout lays it out (ADR 0016): a cell, keyed by its page id,
     * of a page kind, with the name its card still shows.
     */
    public static final class Cell {
        /** The page's id; a kind-only id ({@link #kindPageId}) before the page list is known. */
        public final int pageId;
        /** The page kind whose view shows this page when it is bound. */
        @NonNull public final PageKind kind;
        /** The page's name, as its card still shows it; null for the kind's own. */
        @Nullable public final String name;

        /** The cell of page {@code pageId}, of {@code kind}, named {@code name} on its card. */
        public Cell(int pageId, @NonNull PageKind kind, @Nullable String name) {
            this.pageId = pageId;
            this.kind = kind;
            this.name = name;
        }

        @Override public boolean equals(Object o) {
            if (!(o instanceof Cell)) return false;
            Cell other = (Cell) o;
            return pageId == other.pageId && kind == other.kind
                && java.util.Objects.equals(name, other.name);
        }

        @Override public int hashCode() { return java.util.Objects.hash(pageId, kind, name); }

        @Override public String toString() { return "Cell(" + pageId + ":" + kind + ")"; }
    }

    /**
     * The page id of the one cell of {@code kind} in a kind-only page list ({@link #setPages}):
     * a wall whose pages are not known, and the tests.
     */
    public static int kindPageId(@NonNull PageKind kind) {
        return -100 - kind.ordinal();
    }

    /**
     * A kind-only page list: one cell per kind, each with its kind's view bound to it. A page
     * that goes away while it is showing hands the wall to its neighbour on the left.
     */
    public void setPages(@NonNull List<PageKind> pages) {
        List<Cell> cells = new ArrayList<>(pages.size());
        for (PageKind page : pages) cells.add(new Cell(kindPageId(page), page, null));
        setCells(cells);
    }

    /**
     * Lay out one cell per page, in order (ADR 0016). The wall stays on the current page's cell.
     * When a kind-only list gives way to the real pages (or back), the pages are the same and
     * only their ids changed: the wall moves to its kind's bound page if it stays, else its
     * first page, and announces nothing, since the chrome keys off the page kind (ADR 0012).
     * When a real page the wall is on is removed, the wall is handed to the nearest page on its
     * left that stays, else the first, and that is announced once if the kind changed. Each kind
     * keeps its binding while its page stays; a kind whose bound page went is bound to the
     * current page when it is of that kind, else to its first page.
     */
    public void setCells(@NonNull List<Cell> cells) {
        List<Cell> resolved = new ArrayList<>(cells);
        if (resolved.isEmpty()) {
            PageKind home = PaneWallPolicy.homePage();
            resolved.add(new Cell(kindPageId(home), home, null));
        }
        if (resolved.equals(mCells)) return;
        List<Cell> before = mCells;
        mCells = Collections.unmodifiableList(resolved);
        List<PageKind> kinds = new ArrayList<>(3);
        for (Cell cell : mCells) if (!kinds.contains(cell.kind)) kinds.add(cell.kind);
        mKinds = Collections.unmodifiableList(kinds);
        // A far jump's stand-off is drawn against the list it was made on: a changed list mid-slide
        // drops it, and the cells between may come into the rest of the slide.
        clearJump();
        PageKind was = mCurrent;
        boolean moved = false;
        if (indexOfCell(mCurrentId) < 0) {
            int sameKind = NO_PAGE;
            if (isKindOnly(before) || isKindOnly(mCells)) {
                sameKind = boundPageId(was);
                if (kindOf(sameKind) != was) sameKind = firstPageOf(was);
            }
            if (sameKind != NO_PAGE) {
                mCurrentId = sameKind;
            } else {
                mCurrentId = cellAfterRemoval(before, mCurrentId);
                moved = true;
            }
        }
        mCurrent = mCells.get(indexOfCell(mCurrentId)).kind;
        moved &= mCurrent != was;
        resolveBindings();
        syncCards();
        if (moved) notifyPageChanged();
        applyPagePositions();
        publishBackExclusion();
    }

    /** Whether {@code cells} is a kind-only list: every id its kind's ({@link #kindPageId}). */
    private static boolean isKindOnly(@NonNull List<Cell> cells) {
        for (Cell cell : cells) if (cell.pageId != kindPageId(cell.kind)) return false;
        return true;
    }

    /** The cells, in order. */
    @NonNull
    List<Cell> cells() {
        return mCells;
    }

    /**
     * The page kinds the wall holds, in the order of their first cell: the controller's alone
     * to read; everything else reads the page list (ADR 0016).
     */
    @NonNull
    List<PageKind> pages() {
        return mKinds;
    }

    /** The index of page {@code pageId}'s cell; -1 when the wall has no such page. */
    int indexOfCell(int pageId) {
        List<Cell> cells = mCells;
        for (int i = 0; i < cells.size(); i++) if (cells.get(i).pageId == pageId) return i;
        return -1;
    }

    /**
     * Whether a wall {@code offsetPx} from its rest is moving across the seam: toward a page, not
     * a window inside this one, of the other half (Home on one side, the Terminal or the
     * display on the other).
     */
    boolean seamAhead(float offsetPx) {
        if (offsetPx == 0f || Float.isNaN(offsetPx)) return false;
        int heading = offsetPx > 0f ? -1 : 1;
        if (hasInnerPage(heading)) return false;
        int there = neighbourId(heading);
        if (there == NO_PAGE) return false;
        PageKind toward = kindOf(there);
        return toward != null
            && (mCurrent == PageKind.HOME) != (toward == PageKind.HOME);
    }

    /**
     * Whether the wall is moving across the seam this frame. The pages turn there by the page
     * transition as anywhere else; the chrome, which stays flat, eases on the wall's own offset
     * across the seam rather than on a clock of its own, as it does under the slide.
     */
    public boolean slidesAcrossSeam() {
        return mSeamSlide;
    }

    /** The kind of page {@code pageId}; null when the wall has no such page. */
    @Nullable
    PageKind kindOf(int pageId) {
        int at = indexOfCell(pageId);
        return at < 0 ? null : mCells.get(at).kind;
    }

    /** The page {@code steps} cells from the current one; {@link #NO_PAGE} past either end. */
    int neighbourId(int steps) {
        int at = indexOfCell(mCurrentId) + steps;
        return at < 0 || at >= mCells.size() ? NO_PAGE : mCells.get(at).pageId;
    }

    /** The page {@code kind}'s view is bound to; {@link #NO_PAGE} when the wall has none of it. */
    public int boundPageId(@NonNull PageKind kind) {
        Integer bound = mBoundIds.get(kind);
        return bound == null ? NO_PAGE : bound;
    }

    /**
     * Bind {@code kind}'s view to page {@code pageId}: the view stands at that cell, and the cell
     * it left shows its card still. Nothing when the page is not of that kind.
     */
    public void bind(@NonNull PageKind kind, int pageId) {
        if (kindOf(pageId) != kind) return;
        Integer was = mBoundIds.put(kind, pageId);
        if (was != null && was == pageId) return;
        // Live again: its picture is stale from here on. Not a Display page's: the display
        // frame shows that picture in its own still until the page's app comes forward.
        if (kind != PageKind.DISPLAY) keepPicture(pageId, null);
        syncCards();
        applyPagePositions();
    }

    /**
     * The binding of {@code kind}'s view is about to move to page {@code nextPageId}: keep a
     * picture of the page it leaves, drawn from the view while it still shows that page (W5:
     * before the view turns, so the picture is never the arriving page's). Called before
     * anything turns the view. Half the wall's size. Nothing for the display, whose surface
     * does not draw into a picture; its frame hands its own in through {@link #keepPicture}.
     */
    public void takePicture(@NonNull PageKind kind, int nextPageId) {
        int leaving = PageStillPolicy.pictureOnRebind(boundPageId(kind), nextPageId);
        if (leaving < 0 || kind == PageKind.DISPLAY) return;
        View view = mPageViews.get(kind);
        if (view == null || getWidth() <= 0 || getHeight() <= 0) return;
        // Still bound to the leaving page here, so stored without keepPicture's live check.
        storePicture(leaving, drawPicture(view, getWidth(), getHeight()));
    }

    /**
     * Page {@code pageId}'s last picture (null: none, it is live again), shown in its still while
     * its kind's view is bound elsewhere. The layout owns the bitmap from here and recycles the
     * one it replaces; a picture for a page that is live, or not on the wall, is let go at once.
     * A Display page's picture is its one copy (ADR 0016 section 2): kept while the page is bound
     * too, for the display frame's still, until the next one replaces it.
     */
    public void keepPicture(int pageId, @Nullable android.graphics.Bitmap picture) {
        boolean liveHere = isBoundHere(pageId) && kindOf(pageId) != PageKind.DISPLAY;
        if (picture != null && (kindOf(pageId) == null || liveHere)) {
            if (!picture.isRecycled()) picture.recycle();
            return;
        }
        storePicture(pageId, picture);
    }

    /** Keep {@code picture} as page {@code pageId}'s and show it in the page's still. */
    private void storePicture(int pageId, @Nullable android.graphics.Bitmap picture) {
        if (com.termux.app.chrome.MotionLog.enabled) {
            com.termux.app.chrome.MotionLog.log(picture == null ? "still-dropped" : "still-kept",
                "page=" + pageId + (picture == null ? ""
                    : " size=" + picture.getWidth() + "x" + picture.getHeight()));
        }
        PageCardView card = mCards.get(pageId);
        if (card != null) card.setPicture(picture);
        releasePicture(mPictures.put(pageId, picture));
    }

    /** Page {@code pageId}'s picture, kept for its still; null while it has none. */
    @Nullable
    public android.graphics.Bitmap pictureOf(int pageId) {
        return mPictures.get(pageId);
    }

    /** Whether page {@code pageId}'s kind's view is bound to it. */
    private boolean isBoundHere(int pageId) {
        PageKind kind = kindOf(pageId);
        return kind != null && boundPageId(kind) == pageId;
    }

    /**
     * Tells {@code onDropped} of each kept picture just before this layout recycles it, so a view
     * that draws one of them (the display frame's still) lets it go first; null for none.
     */
    public void setOnPictureDropped(
            @Nullable androidx.core.util.Consumer<android.graphics.Bitmap> onDropped) {
        mOnPictureDropped = onDropped;
    }

    private void releasePicture(@Nullable android.graphics.Bitmap picture) {
        if (picture == null || picture.isRecycled()) return;
        if (mOnPictureDropped != null) mOnPictureDropped.accept(picture);
        picture.recycle();
    }

    /**
     * {@code full} at half of {@code wallWidth} by {@code wallHeight} (the picture's own size
     * for a side the wall does not have yet), the full one recycled; null when it could not be
     * scaled. For a picture handed in from outside, as the display frame's.
     */
    @Nullable
    public static android.graphics.Bitmap halfPicture(@NonNull android.graphics.Bitmap full,
                                                      int wallWidth, int wallHeight) {
        int sideWidth = wallWidth > 0 ? wallWidth : full.getWidth();
        int sideHeight = wallHeight > 0 ? wallHeight : full.getHeight();
        if (full.getWidth() == PageStillPolicy.pictureSide(sideWidth)
                && full.getHeight() == PageStillPolicy.pictureSide(sideHeight)) {
            return full;
        }
        android.graphics.Bitmap half = newPicture(sideWidth, sideHeight);
        if (half != null) {
            new android.graphics.Canvas(half).drawBitmap(full, null,
                new Rect(0, 0, half.getWidth(), half.getHeight()),
                new Paint(Paint.FILTER_BITMAP_FLAG));
        }
        full.recycle();
        return half;
    }

    /**
     * An empty picture half of {@code wallWidth} by {@code wallHeight} ({@link
     * PageStillPolicy#pictureSide}); null when there is no memory for it.
     */
    @Nullable
    private static android.graphics.Bitmap newPicture(int wallWidth, int wallHeight) {
        try {
            return android.graphics.Bitmap.createBitmap(PageStillPolicy.pictureSide(wallWidth),
                PageStillPolicy.pictureSide(wallHeight), android.graphics.Bitmap.Config.ARGB_8888);
        } catch (OutOfMemoryError | IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * {@code view} drawn into a picture half of {@code wallWidth} by {@code wallHeight}
     * ({@link PageStillPolicy#pictureSide}); null when it cannot be drawn. A synchronous draw on
     * a scaled canvas: no window needed, and a still is only seen in motion.
     */
    @Nullable
    static android.graphics.Bitmap drawPicture(@NonNull View view, int wallWidth, int wallHeight) {
        int viewWidth = view.getWidth() > 0 ? view.getWidth() : wallWidth;
        int viewHeight = view.getHeight() > 0 ? view.getHeight() : wallHeight;
        android.graphics.Bitmap picture = newPicture(wallWidth, wallHeight);
        if (picture == null) return null;
        try {
            android.graphics.Canvas canvas = new android.graphics.Canvas(picture);
            canvas.scale(picture.getWidth() / (float) viewWidth,
                picture.getHeight() / (float) viewHeight);
            view.draw(canvas);
        } catch (RuntimeException e) {
            // A view that only draws in hardware: the page keeps its card.
            picture.recycle();
            return null;
        }
        return picture;
    }

    /**
     * The current kind's view turned to page {@code pageId} of its own (the Home frame paging
     * inside its run): the wall stands on that cell, the view bound to it, with no page change
     * announced. Nothing when the page is not of the current kind.
     */
    public void follow(int pageId) {
        if (pageId == mCurrentId || kindOf(pageId) != mCurrent) return;
        mCurrentId = pageId;
        mBoundIds.put(mCurrent, pageId);
        keepPicture(pageId, null);
        syncCards();
        applyPagePositions();
    }

    /** Whether page {@code pageId}'s cell shows its kind's view, live, rather than a still. */
    public boolean isLive(int pageId) {
        PageKind kind = kindOf(pageId);
        return kind != null && boundPageId(kind) == pageId && mPageViews.get(kind) != null
            && isReady(kind);
    }

    /** The card still of page {@code pageId}, once its cell has needed one; else null. */
    @Nullable
    public PageCardView cardOf(int pageId) {
        return mCards.get(pageId);
    }

    /** Whether {@code kind}'s view has a cell to stand at. */
    private boolean isLaid(@NonNull PageKind kind) {
        return mBoundIds.containsKey(kind);
    }

    /** The kind whose view stands live at the cell {@code steps} from the current; else null. */
    @Nullable
    private PageKind liveKindAt(int steps) {
        int id = steps == 0 ? mCurrentId : neighbourId(steps);
        if (id == NO_PAGE) return null;
        PageKind kind = kindOf(id);
        return kind != null && boundPageId(kind) == id ? kind : null;
    }

    /** The first page of {@code kind} among the cells; {@link #NO_PAGE} when there is none. */
    private int firstPageOf(@NonNull PageKind kind) {
        for (Cell cell : mCells) if (cell.kind == kind) return cell.pageId;
        return NO_PAGE;
    }

    /** Where the wall goes when page {@code removedId} leaves it; see {@link #setCells}. */
    private int cellAfterRemoval(@NonNull List<Cell> before, int removedId) {
        int was = -1;
        for (int i = 0; i < before.size(); i++) if (before.get(i).pageId == removedId) was = i;
        for (int i = was - 1; i >= 0; i--) {
            if (indexOfCell(before.get(i).pageId) >= 0) return before.get(i).pageId;
        }
        for (int i = was + 1; was >= 0 && i < before.size(); i++) {
            if (indexOfCell(before.get(i).pageId) >= 0) return before.get(i).pageId;
        }
        return mCells.get(0).pageId;
    }

    /** Every kind bound to a page of its kind that the wall holds; see {@link #setCells}. */
    private void resolveBindings() {
        for (PageKind kind : PageKind.values()) {
            Integer bound = mBoundIds.get(kind);
            if (bound != null && kindOf(bound) == kind) continue;
            int id = NO_PAGE;
            if (mCurrent == kind) {
                id = mCurrentId;
            } else {
                for (Cell cell : mCells) {
                    if (cell.kind == kind) { id = cell.pageId; break; }
                }
            }
            if (id == NO_PAGE) mBoundIds.remove(kind);
            else mBoundIds.put(kind, id);
        }
    }

    /**
     * A still for every cell whose kind's view is bound to another page, made the first time it
     * is needed, showing the page's picture when it has one; the stills and pictures of pages
     * that left go with them. The bound cell of a kind whose view is not ready (the Terminal
     * page with no window) shows its card too, on top of the view and without a picture. The
     * bound cell of a kind whose view is not built yet shows nothing, as it always has.
     */
    private void syncCards() {
        java.util.Iterator<Map.Entry<Integer, PageCardView>> it = mCards.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, PageCardView> entry = it.next();
            if (kindOf(entry.getKey()) != entry.getValue().kind()) {
                entry.getValue().setPicture(null);
                removeView(entry.getValue());
                it.remove();
            }
        }
        // A page that left the wall takes its picture with it.
        List<Integer> ids = new java.util.ArrayList<>();
        for (Cell cell : mCells) ids.add(cell.pageId);
        for (android.graphics.Bitmap dropped : mPictures.retain(ids)) releasePicture(dropped);
        for (Cell cell : mCells) {
            boolean bound = boundPageId(cell.kind) == cell.pageId;
            boolean unready = bound && !isReady(cell.kind);
            PageCardView card = mCards.get(cell.pageId);
            if (card != null) {
                card.setName(cell.name);
                card.setPicture(unready ? null : mPictures.get(cell.pageId));
                if (unready) raiseAboveView(card, cell.kind);
                continue;
            }
            if (bound && !unready) continue;
            card = new PageCardView(getContext(), cell.pageId, cell.kind, cell.name);
            card.setPicture(unready ? null : mPictures.get(cell.pageId));
            card.setVisibility(GONE);
            mCards.put(cell.pageId, card);
            // Under the kinds' views: a card is only ever seen beside them, but for the card of
            // a view not ready, which stands over that view at its cell.
            addView(card, 0);
            if (unready) raiseAboveView(card, cell.kind);
        }
    }

    /** Puts {@code card} above {@code kind}'s view in the drawing, when it is under it. */
    private void raiseAboveView(@NonNull PageCardView card, @NonNull PageKind kind) {
        View view = mPageViews.get(kind);
        if (view == null || indexOfChild(view) < 0 || indexOfChild(card) > indexOfChild(view)) {
            return;
        }
        removeView(card);
        addView(card, indexOfChild(view) + 1);
    }

    /**
     * Where the cell at {@code index} stands from the current one, in widths: its distance in
     * cells, but during a far jump only the arriving cell and the one left are in the slide.
     */
    private int cellPosition(int index, int current) {
        int jumpFrom = jumpFromId();
        if (jumpFrom != NO_PAGE) {
            if (index == current) return 0;
            if (mCells.get(index).pageId == jumpFrom) return mJumpSide;
            return HIDDEN;
        }
        return index - current;
    }

    /**
     * The page a far jump left, while its slide is under way: the stand-off belongs to that slide
     * alone, so at rest (no slide, the wall on its rest) it is {@link #NO_PAGE} whatever was left
     * behind, and every cell stands at its distance.
     */
    private int jumpFromId() {
        return mSliding || mOffsetPx != 0f ? mJumpFromId : NO_PAGE;
    }

    /**
     * The index of the cell a far jump left, while its slide is under way, else -1: with
     * {@link #jumpSide} what the slide shows beside the arriving cell.
     */
    int jumpLeftCellIndex() {
        int jumpFrom = jumpFromId();
        return jumpFrom == NO_PAGE ? -1 : indexOfCell(jumpFrom);
    }

    /** Where a far jump's left page stands from the arriving cell, in widths: -1 or +1. */
    int jumpSide() {
        return mJumpSide;
    }

    /** Drops a far jump's stand-off: the slide it belonged to is over or no longer its own. */
    private void clearJump() {
        mJumpFromId = NO_PAGE;
    }

    /** The kind of the page whose cell the wall is on. */
    @NonNull
    public PageKind currentPage() {
        return mCurrent;
    }

    /** The page whose cell the wall is on. */
    public int currentPageId() {
        return mCurrentId;
    }

    /** True while the wall is anywhere but at rest on its current page. */
    public boolean isMoving() {
        return mDragging || mSliding || mOverviewSettle != null;
    }

    /** True while the keyboard's reveal swipe drives the keyboard (from its engage to its settle). */
    public boolean isRevealingKeyboard() {
        return mRevealTravelPx > 0;
    }

    /** True while a finger is driving the wall. */
    public boolean isDragging() {
        return mDragging;
    }

    /**
     * Where the slide under way started, in px from the current page's rest as {@link #offsetPx}
     * reads: the offset a tap's slide or a released finger's settle set off from. NaN while no
     * slide runs: at rest, and under a finger.
     */
    public float slideFromPx() {
        return mSlideFromPx;
    }

    /**
     * Signed distance of the wall from the current page's rest, in px: positive when the pages
     * sit to the right of where they will land, so the current page is arriving from the right.
     */
    public float offsetPx() {
        return mOffsetPx;
    }

    /**
     * Whether a slide from one view to another ({@link #goTo} to a different page) is under way:
     * then the view beside the current page is the other kind's, never a window of the current
     * page's own, which is how the pages are placed ({@link #applyPagePositions}).
     */
    public boolean isCrossSlide() {
        return mCrossSlide;
    }

    /**
     * How far {@code page} stands off its place right now by a {@link #nudgePage}, in px,
     * positive to the right; 0 when it is not being nudged.
     */
    public float nudgePx(@NonNull PageKind page) {
        return page == mNudgePage ? mNudgePx : 0f;
    }

    /**
     * Whether {@code page}'s pixels are on screen, read off the page view itself rather than off
     * the record of which page is current. The two agree whenever the wall rests where it says it
     * does; a slide that was cut short leaves them apart, and then the pixels are the truth.
     * Before the first layout there are no pixels to ask, so the record answers.
     *
     * <p>The Terminal page stays {@code VISIBLE} even off screen (see {@link #applyPagePositions}),
     * so this reads its translation alone for it; the two-part check below still answers correctly
     * for it too, since an off-screen Terminal page's translation is never inside the width either.
     */
    public boolean isPageOnScreen(@NonNull PageKind page) {
        View view = mPageViews.get(page);
        if (view == null || !isLaid(page)) return false;
        int width = getWidth();
        if (width <= 0) return page == mCurrent;
        return view.getVisibility() == VISIBLE && Math.abs(slidePx(view)) < width;
    }

    /**
     * Whether the terminal's pane host has pixels on screen: the Terminal's page while a terminal
     * window is in front, or the window a nudge is carrying off.
     */
    public boolean isTerminalHostOnScreen() {
        View view = mTerminalHost;
        if (view == null || !isLaid(PageKind.TERMINAL)) return false;
        int width = getWidth();
        if (width <= 0) return mCurrent == PageKind.TERMINAL;
        return view.getAlpha() > 0f && Math.abs(slidePx(view)) < width;
    }

    /** True while the wall is at rest but not where its record says: a slide was cut short. */
    public boolean isRestingOffPage() {
        return !isMoving() && mOffsetPx != 0f;
    }

    /**
     * Slide {@code page} in from {@code fromPx} beside its place, on top of wherever the wall puts
     * it. The window bar's arrival used to animate the terminal page's own translation, which the
     * wall writes too; every movement of a page goes through the wall now so the position has one
     * owner. Only the page the wall rests on is moved; a wall that starts moving drops the nudge;
     * {@code onEnd} runs however it ends.
     */
    public void nudgePage(@NonNull PageKind page, float fromPx, long durationMs,
                          @Nullable android.view.animation.Interpolator interpolator,
                          @Nullable Runnable onEnd) {
        nudgePage(page, fromPx, durationMs, interpolator, onEnd, null);
    }

    /**
     * {@link #nudgePage}, its clock held behind {@code clock} (#173): the page is posed at
     * {@code fromPx} now and moves from the frame after the gate opens, so the frame the arriving
     * page first draws in does not eat the nudge. A null gate starts the clock at once.
     */
    public void nudgePage(@NonNull PageKind page, float fromPx, long durationMs,
                          @Nullable android.view.animation.Interpolator interpolator,
                          @Nullable Runnable onEnd, @Nullable FirstDrawGate clock) {
        startNudge(page, fromPx, durationMs, interpolator, onEnd, null, clock);
    }

    /**
     * {@link #nudgePage}, carrying {@code leaving} off beside the page coming in when it is the
     * Terminal's other view. False when no nudge could start; {@code onEnd} has run then.
     */
    private boolean startNudge(@NonNull PageKind page, float fromPx, long durationMs,
                               @Nullable android.view.animation.Interpolator interpolator,
                               @Nullable Runnable onEnd, @Nullable View leaving) {
        return startNudge(page, fromPx, durationMs, interpolator, onEnd, leaving, null);
    }

    private boolean startNudge(@NonNull PageKind page, float fromPx, long durationMs,
                               @Nullable android.view.animation.Interpolator interpolator,
                               @Nullable Runnable onEnd, @Nullable View leaving,
                               @Nullable FirstDrawGate clock) {
        stopNudge();
        // Only the page the wall rests on is nudged: a page the wall has put away would otherwise
        // slide across the place the user is looking at.
        if (mPageViews.get(page) == null || page != mCurrent || isMoving() || mOffsetPx != 0f
                || fromPx == 0f) {
            if (onEnd != null) onEnd.run();
            return false;
        }
        mNudgePage = page;
        mNudgePx = fromPx;
        mNudgeLeaving = leaving;
        // Only a released drag's own nudge carries the live neighbours; a chip's or a
        // shortcut's switch stays the picture it always was.
        mNudgeCarriesNeighbours = mInnerStepping;
        applyPagePositions();
        // A released drag whose leaving window rides live beside the arriving one carries on at
        // the finger's speed: the same page spring a cross-cell settle takes (startSlide), so the
        // first nudge frame moves as the last drag frame did. Everything else (a chip, a key, a
        // step whose leaving window is a picture on its own clock) keeps its curve.
        final SettleSpring handoff = releaseHandoff(fromPx);
        ValueAnimator nudge;
        if (handoff != null) {
            final long springMs = handoff.durationMs(SettleSpring.PAGE_REST_PX);
            nudge = ValueAnimator.ofFloat(0f, 1f);
            nudge.setDuration(Math.max(1L, springMs));
            nudge.setInterpolator(null);
            nudge.addUpdateListener(animation -> {
                long playTime = animation.getCurrentPlayTime();
                mNudgePx = playTime >= springMs ? 0f : handoff.displacementAt(playTime / 1000f);
                applyPagePositions();
            });
        } else {
            nudge = ValueAnimator.ofFloat(fromPx, 0f);
            nudge.setDuration(durationMs);
            if (interpolator != null) nudge.setInterpolator(interpolator);
            nudge.addUpdateListener(animation -> {
                mNudgePx = (Float) animation.getAnimatedValue();
                applyPagePositions();
            });
        }
        nudge.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (mNudge == animation) mNudge = null;
                mNudgePage = null;
                mNudgePx = 0f;
                mNudgeLeaving = null;
                mNudgeCarriesNeighbours = false;
                applyPagePositions();
                if (onEnd != null) onEnd.run();
            }
        });
        mNudge = nudge;
        if (clock == null) {
            nudge.start();
        } else {
            // Posed at fromPx above until the gate opens; a nudge stopped before then is not
            // started by it.
            clock.then(() -> {
                if (mNudge == nudge && !nudge.isStarted()) nudge.start();
            });
        }
        return true;
    }

    /**
     * The spring a released inner step's nudge runs on ({@link PaneWallPolicy#innerStepSettle}),
     * or null: not inside a released step, or the leaving window is not standing live in the
     * slot on the far side of the arriving one (a departure picture then runs its own clock).
     */
    @Nullable
    private SettleSpring releaseHandoff(float fromPx) {
        if (!mInnerStepping || Float.isNaN(mInnerStepVelocity) || fromPx == 0f) return null;
        View leaving = mInnerNeighbours[LiveNeighbourPolicy.slotOf(fromPx < 0f ? 1 : -1)];
        if (!(leaving instanceof ViewGroup) || ((ViewGroup) leaving).getChildCount() == 0) {
            return null;
        }
        return PaneWallPolicy.innerStepSettle(fromPx, mInnerStepVelocity,
            com.termux.app.AnimationSpeed.springTime(getContext()));
    }

    private void stopNudge() {
        ValueAnimator nudge = mNudge;
        mNudge = null;
        mNudgePage = null;
        mNudgePx = 0f;
        mNudgeLeaving = null;
        mNudgeCarriesNeighbours = false;
        if (nudge == null) return;
        // A nudge still held behind its gate has not started, and cancelling an animator that
        // never started tells nobody: started here, so its end listener runs on the cancel.
        if (!nudge.isStarted()) nudge.start();
        // Cancelling runs the end listener, which repositions the page and runs onEnd.
        nudge.cancel();
    }

    /** Off while another surface owns the gesture (the surface editor, for one). */
    public void setGesturesEnabled(boolean enabled) {
        boolean changed = enabled != mGesturesEnabled;
        mGesturesEnabled = enabled;
        // The grabber marks a gesture that is on: it goes and comes back with it, and so does the
        // side borders' hold on the back swipe.
        if (changed) {
            invalidate();
            publishBackExclusion();
        }
        // A border swipe under way asks for nothing once another surface owns the gesture, and
        // a keyboard it was carrying lands at once where it was going.
        if (!enabled && (mBorderDrag.isKeyboardSwipe() || mBorderDrag.isStatusSwipe())) {
            mBorderDrag.abandon();
        }
        if (!enabled) settleKeyboardRevealNow();
        // And a status bar fold under way goes back to the form the bar had.
        if (!enabled) settleStatusFoldNow();
        if (enabled || !mDragging) return;
        // The wall goes back to rest on its own — nothing else is going to release this drag now.
        interruptDrag();
        if (mReducedMotion) settleImmediately();
        else startSlide(0f);
    }

    public boolean areGesturesEnabled() {
        return mGesturesEnabled;
    }

    // ---- Navigation ------------------------------------------------------------------------

    /**
     * Go to the cell of a page of kind {@code page}, sliding unless {@code animate} is false or
     * motion is reduced: the current cell when it is of that kind, else the page its view is
     * bound to.
     */
    public boolean goTo(@NonNull PageKind page, boolean animate) {
        int id = mCurrent == page ? mCurrentId : boundPageId(page);
        return id != NO_PAGE && goToCell(id, animate, 0f);
    }

    /** Go to page {@code pageId}'s cell, sliding unless {@code animate} is false. */
    public boolean goToCell(int pageId, boolean animate) {
        return goToCell(pageId, animate, 0f);
    }

    /**
     * The same, with the slide starting at {@code velocityPxPerSec}: a released drag's own speed,
     * so its settle carries on from the finger rather than from still. A cell more than one away
     * is a far jump (W3): it arrives one width from a stand-off, beside the cell it left, and the
     * cells between are neither shown nor announced.
     */
    private boolean goToCell(int pageId, boolean animate, float velocityPxPerSec) {
        int to = indexOfCell(pageId);
        if (to < 0) return false;
        interruptDrag();
        // The wall is about to move: a keyboard still settling from a swipe lands first, and a
        // status bar fold under a finger goes back.
        settleKeyboardRevealNow();
        settleStatusFoldNow();
        if (pageId == mCurrentId && mOffsetPx == 0f) return true;
        stopNudge();
        if (pageId != mCurrentId) {
            mCrossSlide = true;
            int steps = to - indexOfCell(mCurrentId);
            // Carry the current visual position across the page change: the new cell's rest is
            // one width away per step, so the wall keeps drawing where it already was and
            // springs from there instead of jumping.
            if (Math.abs(steps) > 1) {
                mJumpFromId = mCurrentId;
                mJumpSide = -Integer.signum(steps);
                mOffsetPx += Integer.signum(steps) * (float) getWidth();
            } else {
                mJumpFromId = NO_PAGE;
                mOffsetPx += steps * (float) getWidth();
            }
            mCurrentId = pageId;
            mCurrent = mCells.get(to).kind;
            notifyPageChanged();
        }
        if (!animate || mReducedMotion || getWidth() <= 0) {
            // A jump lands everything at rest at once, a sunk page included.
            finishSink();
            settleImmediately();
        } else {
            startSlide(velocityPxPerSec);
        }
        return true;
    }

    /**
     * Stands the current page {@code side} widths off its rest (+1: arriving from the right), so
     * the {@link #goTo goTo(current)} that must follow slides it in: a frame re-bound to another
     * run of its kind (a home press to a Home page of another run, W9) arrives as a page from
     * elsewhere on the row does. Nothing at rest to move from (no width), nothing changes.
     */
    public void standOff(int side) {
        if (side == 0 || getWidth() <= 0) return;
        stopSlide();
        stopNudge();
        // The far jump's slide this stops is over: the page now stands off on its own.
        clearJump();
        mOffsetPx = Integer.signum(side) * (float) getWidth();
        mCrossSlide = true;
        applyPagePositions();
    }

    /** Go one place left ({@code -1}) or right ({@code +1}). */
    public boolean goBy(int steps, boolean animate) {
        int id = neighbourId(steps);
        return id != NO_PAGE && goToCell(id, animate);
    }

    // ---- Dragging (the border drag) ----------------------------------------------------------

    /** A flat drag with no plank, the border drag's motion without its press; for tests. */
    @androidx.annotation.VisibleForTesting
    void beginDrag() {
        beginDrag(false, 0f);
    }

    /**
     * @param plank whether the pages under the finger tip ({@link PlankTilt}), which is the
     *              border drag's own motion: a finger on the pane's edge pressing its weight in
     * @param fingerX where that finger pressed, in the wall's coordinates
     */
    private void beginDrag(boolean plank, float fingerX) {
        if (!mGesturesEnabled) return;
        Trace.beginSection("Wall.beginDrag");
        try {
            // A keyboard still settling from a swipe lands before the wall moves.
            settleKeyboardRevealNow();
            settleStatusFoldNow();
            mDragging = true;
            mDragHeading = 0;
            mOverviewAsked = false;
            stopSlide();
            stopNudge();
            if (mJumpFromId != NO_PAGE) {
                clearJump();
                applyPagePositions();
            }
            if (mListener != null) mListener.onWallDragBegin(mCurrent);
            // The windows beside the one in front are made ready before the first move shows them.
            if (mCurrent == PageKind.TERMINAL && mPrepareInnerNeighbours != null) {
                mPrepareInnerNeighbours.run();
            }
            // Before the plank and the sink look: a surface page with a copy to hand is still at
            // once, and takes them from the first frame.
            holdStillAround();
            if (plank) engagePlank(fingerX);
        } finally {
            Trace.endSection();
        }
    }

    /** Which way the drag under way last headed: -1, +1, or 0 before it has moved. */
    private int mDragHeading;

    /** Move the wall for a finger that has travelled {@code dxPx} since it went down. */
    public void dragTo(float dxPx) {
        if (!mDragging) return;
        Trace.beginSection("Wall.dragTo");
        try {
            int width = getWidth();
            // A finger moving right brings in the page on the left.
            int heading = dxPx > 0f ? -1 : dxPx < 0f ? 1 : 0;
            if (heading != 0 && heading != mDragHeading) {
                mDragHeading = heading;
                if (mListener != null) mListener.onWallDragHeading(mCurrent, heading);
            }
            // Past the first page Overview comes in under the finger instead of the edge resisting.
            if (mOverviewSwipe == 0 && !mOverviewAsked && dxPx > 0f && overviewBefore()) {
                mOverviewAsked = true;
                if (mOverviewEdge.beginPull(width)) mOverviewSwipe = OverviewEdgePolicy.PULL;
            }
            if (mOverviewSwipe != 0) {
                poseOverviewSwipe(OverviewEdgePolicy.reveal(mOverviewSwipe, dxPx, width));
                return;
            }
            mOffsetPx = PaneWallPolicy.offsetForDrag(dxPx, width, canStep(-1), canStep(1));
            applyPagePositions();
        } finally {
            Trace.endSection();
        }
    }

    /** Release the drag at {@code velocityPxPerSec} (positive to the right). */
    public void endDrag(float velocityPxPerSec) {
        endDrag(velocityPxPerSec, 0f);
    }

    /**
     * {@link #endDrag(float)}, for a drag claimed once the finger had already gone {@code
     * leadPx} sideways ({@link BorderDrag#claimLead}), which the flick's least distance counts.
     */
    public void endDrag(float velocityPxPerSec, float leadPx) {
        if (!mDragging) return;
        mDragging = false;
        // The finger let go: a sunk page springs back up as the wall carries it.
        riseSink();
        if (mOverviewSwipe != 0) {
            int width = getWidth();
            boolean open = OverviewEdgePolicy.settlesOpen(mOverviewSwipe, mOffsetPx,
                velocityPxPerSec, width, getResources().getDisplayMetrics().density, leadPx);
            // The wall moved one to one with the finger, so the settle carries on at its speed.
            settleOverviewSwipe(open, velocityPxPerSec);
            return;
        }
        boolean previousExists = canStep(-1);
        boolean nextExists = canStep(1);
        int steps = PaneWallPolicy.settle(mOffsetPx, velocityPxPerSec, getWidth(),
            getResources().getDisplayMetrics().density, previousExists, nextExists, leadPx);
        if (steps == 0 && mListener != null && (!previousExists || !nextExists)) {
            int past = PaneWallPolicy.pastEnd(mOffsetPx, velocityPxPerSec, getWidth(),
                getResources().getDisplayMetrics().density, previousExists, nextExists, leadPx);
            // The host took the swipe past the end: the wall springs back as for any short drag.
            if (past != 0) mListener.onWallPastEnd(mCurrent, past);
        }
        // The wall's own speed at the release, which the settle carries on from.
        float velocity = PaneWallPolicy.wallVelocity(mOffsetPx, velocityPxPerSec, previousExists,
            nextExists);
        settleSteps(steps, velocity);
    }

    /** Releases the drag {@code steps} away (0: back), where the claimant decided the landing itself. */
    void landDrag(int steps, float velocityPxPerSec) {
        if (!mDragging) return;
        mDragging = false;
        riseSink();
        settleSteps(steps == 0 || canStep(steps) ? steps : 0, velocityPxPerSec);
    }

    /** Lands the wall {@code steps} away (0: back where it was), carrying on at {@code velocity}. */
    private void settleSteps(int steps, float velocity) {
        if (steps == 0) {
            if (mReducedMotion) settleImmediately();
            else startSlide(velocity);
            return;
        }
        if (hasInnerPage(steps)) {
            stepInside(steps, velocity);
            return;
        }
        int id = neighbourId(steps);
        if (id != NO_PAGE) goToCell(id, true, velocity);
    }

    /**
     * Pages the wall one step toward {@code steps} (-1 the previous page or window, +1 the next)
     * as a flick would, from the rest or from a border drag in progress: the border hold's page
     * and a carried window's. False where there is nothing on that side or the wall is not free.
     */
    public boolean pageOnce(int steps) {
        if (!mGesturesEnabled || steps == 0 || !canStep(steps)) return false;
        if (!mDragging) {
            if (isMoving()) return false;
            beginDrag(false, 0f);
        }
        mDragging = false;
        riseSink();
        settleSteps(steps, 0f);
        return true;
    }

    // ---- Overview before the first page (#356) ------------------------------------------------

    /**
     * Overview stands before the first page: a drag past the first page brings it in under the
     * finger instead of resisting, and {@link #beginOverviewReturn} swipes back from it. Null
     * keeps the edge's resistance. The far end of the row always resists.
     */
    public void setOverviewEdge(@Nullable OverviewEdge edge) {
        mOverviewEdge = edge;
    }

    /**
     * Whether a drag toward the left from here would bring Overview in: the wall is on its first
     * page (nothing to step to on the left, window or cell) and Overview may come now.
     */
    public boolean overviewBefore() {
        return mOverviewEdge != null && mGesturesEnabled && !canStep(-1)
            && mOverviewEdge.available();
    }

    /**
     * The swipe from Overview back to the first page starts, with the first page one width to
     * the right, under Overview. The wall must already rest on its first page; the finger then
     * drives {@link #dragTo}, {@link #endDrag} and {@link #cancelDrag} as for any drag. False
     * when the wall is moving, not on its first page, or has no Overview before it.
     */
    public boolean beginOverviewReturn() {
        if (mOverviewEdge == null || !mGesturesEnabled || isMoving() || canStep(-1)) return false;
        beginDrag(false, 0f);
        if (!mDragging) return false;
        mOverviewAsked = true;
        mOverviewSwipe = OverviewEdgePolicy.RETURN;
        poseOverviewSwipe(OverviewEdgePolicy.startReveal(mOverviewSwipe, getWidth()));
        return true;
    }

    /** The first page and Overview at {@code revealPx}: moved only, nothing laid out. */
    private void poseOverviewSwipe(float revealPx) {
        mOffsetPx = OverviewEdgePolicy.pageOffset(revealPx);
        applyPagePositions();
        if (mOverviewEdge != null) mOverviewEdge.pose(revealPx, getWidth());
    }

    /** Where the settle under way lands: Overview open, or the first page. */
    private boolean mOverviewSettleOpen;

    /**
     * Lands the swipe with Overview {@code open} or not, on the wall's page spring from where the
     * finger left it, carrying on at {@code velocityPxPerSec}.
     */
    private void settleOverviewSwipe(boolean open, float velocityPxPerSec) {
        final int width = getWidth();
        final float rest = OverviewEdgePolicy.restReveal(open, width);
        float from = mOffsetPx - rest;
        if (mReducedMotion || width <= 0 || from == 0f) {
            landOverviewSwipe(open, true);
            return;
        }
        final SettleSpring spring = SettleSpring.page(from, velocityPxPerSec,
            com.termux.app.AnimationSpeed.springTime(getContext()));
        final long duration = spring.durationMs(SettleSpring.PAGE_REST_PX);
        // As the wall's own slide: the animator is the ticker, the clock a bounded step per frame.
        ValueAnimator settle = ValueAnimator.ofFloat(0f, 1f);
        settle.setDuration(duration * SLIDE_STRETCH_CEILING);
        settle.setInterpolator(null);
        settle.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            private long mLastPlayTimeMs;
            private long mElapsedMs;

            @Override public void onAnimationUpdate(ValueAnimator animation) {
                if (mOverviewSettle != animation) return;
                long playTime = animation.getCurrentPlayTime();
                mElapsedMs = WallSlideClock.advance(mElapsedMs, playTime - mLastPlayTimeMs);
                mLastPlayTimeMs = playTime;
                if (mElapsedMs >= duration) {
                    landOverviewSwipe(open, true);
                    return;
                }
                poseOverviewSwipe(rest + spring.displacementAt(mElapsedMs / 1000f));
            }
        });
        settle.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (mOverviewSettle == animation) landOverviewSwipe(open, true);
            }
        });
        mOverviewSettle = settle;
        mOverviewSettleOpen = open;
        settle.start();
    }

    /** A settle to or from Overview still running lands where it was going, now. */
    private void finishOverviewSettle() {
        if (mOverviewSettle != null) landOverviewSwipe(mOverviewSettleOpen, true);
    }

    /**
     * The swipe ends with Overview {@code open} or gone. Overview is told first, so an opening
     * one hides the layers under it before the page goes back to its rest under them.
     *
     * @param settle report the rest as any settle does; false where another move takes over
     */
    private void landOverviewSwipe(boolean open, boolean settle) {
        ValueAnimator running = mOverviewSettle;
        mOverviewSettle = null;
        if (running != null) running.cancel();
        if (mOverviewSwipe == 0) return;
        mOverviewSwipe = 0;
        int width = getWidth();
        if (mOverviewEdge != null) {
            mOverviewEdge.pose(OverviewEdgePolicy.restReveal(open, width), width);
            mOverviewEdge.end(open);
        }
        mOffsetPx = 0f;
        if (settle && !mDragging) settleImmediately();
        else applyPagePositions();
    }

    /** Whether {@link #pageOnce} has a page to land on {@code steps} away. */
    public boolean canPage(int steps) {
        return steps != 0 && canStep(steps);
    }

    /** Whether a drag {@code steps} away from the current page has a page to land on. */
    private boolean canStep(int steps) {
        return hasInnerPage(steps) || neighbourId(steps) != NO_PAGE;
    }

    private boolean hasInnerPage(int steps) {
        return mListener != null && mListener.hasInnerPage(mCurrent, steps);
    }

    /**
     * A released drag committed to the next page inside the current view (the next window): the
     * listener pictures what is leaving where it stands, the wall comes back to rest with the
     * page under it, and the listener brings the arriving page in from where the drag had
     * brought it, so the travel carries on from the finger.
     */
    private void stepInside(int steps, float releaseVelocityPxPerSec) {
        int width = getWidth();
        // Where the arriving page stands now: one width beyond the departing one, on the side
        // the drag pulled it in from.
        float fromPx = mOffsetPx + steps * (float) width;
        PageKind page = mCurrent;
        Trace.beginSection("Wall.innerStep");
        try {
            if (mListener != null) mListener.onInnerStepBegin(page, steps);
            // The live neighbours stay out through the settle: the arriving one is about to
            // become the page, and the one leaving carries on beside it in the nudge.
            mInnerStepping = true;
            mInnerStepVelocity = releaseVelocityPxPerSec;
            try {
                finishSink();
                settleImmediately();
                if (mListener != null) mListener.onInnerStep(page, steps, fromPx);
            } finally {
                mInnerStepping = false;
                mInnerStepVelocity = Float.NaN;
            }
            // No nudge followed (reduced motion, the display in front): they go away now.
            applyPagePositions();
        } finally {
            Trace.endSection();
        }
    }

    /**
     * A drag a page's own view started rather than a border: Home's plain swipe carrying on past
     * its last page into the row. No plank and no sink, since no border was pressed; the view
     * then moves the wall with {@link #dragTo} and lets go with {@link #endDrag} or
     * {@link #cancelDrag}.
     */
    public void beginPlainDrag() {
        beginDrag(false, 0f);
    }

    /** The claimant let go without a release (its stream was cancelled). */
    public void cancelDrag() {
        if (!mDragging) return;
        mDragging = false;
        riseSink();
        if (mOverviewSwipe != 0) {
            // Back where the swipe started: Overview out of sight, or Overview still open.
            settleOverviewSwipe(mOverviewSwipe == OverviewEdgePolicy.RETURN, 0f);
            return;
        }
        if (mReducedMotion) settleImmediately();
        else startSlide(0f);
    }

    /**
     * The wall is taking over from a live drag. Unlike {@link #cancelDrag}, the claimant did not
     * ask for this: the rest of that finger's motion is not the wall's to answer.
     */
    private void interruptDrag() {
        if (!mDragging) return;
        mDragging = false;
        riseSink();
        // Whoever takes over finds the wall at a rest: Overview lands where the swipe started.
        if (mOverviewSwipe != 0) {
            landOverviewSwipe(mOverviewSwipe == OverviewEdgePolicy.RETURN, false);
        }
        // The wall's own border drag is a claimant like the others: the rest of its finger's
        // travel is swallowed and moves nothing.
        mBorderDrag.abandon();
        syncBorderGlow();
    }

    // ---- The border drag ---------------------------------------------------------------------

    /**
     * Every touch on the wall passes through here, whoever ends up with it. A finger down on the
     * current page's border — the air between the page and the wall's edge, and on the left and
     * right {@link BorderDrag#SIDE_REACH_DP} of the page's clearance, or further in where that air
     * is thinner than {@link BorderDrag#MIN_BAND_DP} — arms the drag
     * ({@link BorderDrag}) and starts the hold's timer. Usually nothing under it is a child and the
     * wall keeps the stream ({@link #onTouchEvent}); where the zone reaches into the page, the
     * child under it gets the DOWN and everything after, exactly as if the border were not there,
     * until the hold fires on a finger that has held still. The claim is made by the timer, not
     * by a touch, and it is made here rather than in {@code onInterceptTouchEvent} because the
     * pane's own overlay forbids interception for the whole of a gesture it starts, and a border
     * drag has to be able to begin over it.
     *
     * <p>Once claimed, the stream is the wall's: the child was told to forget it
     * ({@link #cancelChildGesture}), so the terminal has released whatever mouse button or hold
     * it had begun, and every later event is read here and goes no further.
     *
     * <p>On any border outside the page's text — the air beyond the top and bottom edges, and the
     * air and clearance beside the left and right ones — a finger that sets off sideways before
     * the hold claims the wall by that move ({@link BorderDrag#slidePages}), and the drag begins
     * there as the hold's would ({@link #takeBorderDrag}). So does one on the page's text that
     * sets off clearly sideways, where the listener says the terminal under it gives the swipe
     * away ({@link Listener#isBodySwipePaging}): the terminal has had the DOWN and the moves
     * inside the slop, and is sent the cancel at the claim like any child under a border hold.
     *
     * <p>The keyboard swipe is claimed by the move rather than by the timer too: a
     * finger that sets off up or down from the bottom border, or from the box by its grabber a row
     * into the page, before the hold is the keyboard's ({@link BorderDrag#move}). Where the
     * listener can move the keyboard with it, the keyboard follows the finger and the lift
     * settles it ({@link KeyboardReveal}); elsewhere the lift
     * asks the listener to open or close it. The status bar's swipe off the top border is claimed
     * the same way and folds the bar under the finger ({@link #claimStatusSwipe}).
     */
    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (mCancellingChild) return super.dispatchTouchEvent(event);
        boolean handled = dispatchBorderTouch(event);
        // The grabber answers whatever the event made of the finger in its zone, and so does
        // the glow of a hold.
        syncGrabberPress(event);
        syncBorderGlow();
        return handled;
    }

    private boolean dispatchBorderTouch(@NonNull MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                armBorderDrag(event);
                break;
            case MotionEvent.ACTION_MOVE:
                // A finger that moves is a border drag, never a border hold.
                if (mPageHold.isFilling()) {
                    mPageHold.moved(event.getX(), event.getY(),
                        ViewConfiguration.get(getContext()).getScaledTouchSlop(), false,
                        SystemClock.uptimeMillis());
                    if (!mPageHold.isFilling()) endPageHold();
                }
                if (mBorderDrag.isPaging()) {
                    if (mBorderVelocity != null) mBorderVelocity.addMovement(event);
                    dragTo(mBorderDrag.travel(event.getX()));
                    return true;
                }
                if (mBorderDrag.isKeyboardSwipe()) {
                    if (mBorderVelocity != null) mBorderVelocity.addMovement(event);
                    trackKeyboardReveal(event.getY());
                    return true;
                }
                if (mBorderDrag.isStatusSwipe()) {
                    if (mBorderVelocity != null) mBorderVelocity.addMovement(event);
                    if (mStatusEngageDeferred) {
                        // Claimed by the second finger, so the way is known from the first move.
                        if (Math.abs(event.getY() - mBorderDownY)
                            >= ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                            mStatusEngageDeferred = false;
                            engageStatusFold(event.getY());
                        }
                        return true;
                    }
                    trackStatusFold(event.getY());
                    return true;
                }
                BorderDrag.Claim claim = mBorderDrag.move(event.getX(), event.getY());
                if (claim == BorderDrag.Claim.KEYBOARD) {
                    claimKeyboardSwipe(event);
                    return true;
                }
                if (claim == BorderDrag.Claim.STATUS) {
                    claimStatusSwipe(event);
                    return true;
                }
                if (claim == BorderDrag.Claim.PAGING) {
                    // Slid sideways off a border outside the text: the wall's at once, no hold.
                    mHoldHandler.removeCallbacks(mHoldElapsed);
                    if (mBorderDrag.seamSlides()) lightSeamGlow(event.getX());
                    if (takeBorderDrag(event.getX()) && mBorderVelocity != null) {
                        mBorderVelocity.addMovement(event);
                    }
                    return true;
                }
                if (claim == BorderDrag.Claim.ABANDONED) {
                    mHoldHandler.removeCallbacks(mHoldElapsed);
                }
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (isBorderClaimed()) return true;
                BorderDrag.Claim second = mBorderDrag.secondPointer();
                if (second == BorderDrag.Claim.STATUS) {
                    claimStatusSwipe(event);
                    return true;
                }
                if (second == BorderDrag.Claim.ABANDONED) {
                    mHoldHandler.removeCallbacks(mHoldElapsed);
                }
                break;
            case MotionEvent.ACTION_POINTER_UP:
                if (isBorderClaimed()) return true;
                break;
            case MotionEvent.ACTION_UP:
                if (mBorderDrag.isKeyboardSwipe()) {
                    releaseKeyboardSwipe(event);
                    return true;
                }
                if (mBorderDrag.isStatusSwipe()) {
                    releaseStatusSwipe(event);
                    return true;
                }
                if (mBorderDrag.isPaging()) {
                    releasePagingDrag(event);
                    return true;
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                if (mBorderDrag.isPaging()) {
                    releaseBorderDrag();
                    cancelDrag();
                    return true;
                }
                if (mBorderDrag.isKeyboardSwipe()) {
                    // Cancelled from above: the keyboard goes back to how it was.
                    releaseBorderDrag();
                    if (mRevealTravelPx > 0) settleKeyboardReveal(mRevealFromOpen, 0f);
                    return true;
                }
                if (mBorderDrag.isStatusSwipe()) {
                    // Cancelled from above: the bar goes back to the form it had.
                    releaseBorderDrag();
                    endStatusFold(mFoldFromOpen, 0f);
                    return true;
                }
                break;
            default:
                break;
        }
        boolean handled = super.dispatchTouchEvent(event);
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            releaseBorderDrag();
        }
        return handled;
    }

    /**
     * The flick's release of a border drag the wall owns: the finger's speed, and the travel its
     * claim left out ({@link BorderDrag#claimLead}), decide where the wall lands.
     */
    private void releasePagingDrag(@NonNull MotionEvent event) {
        float velocity = 0f;
        if (mBorderVelocity != null) {
            mBorderVelocity.addMovement(event);
            mBorderVelocity.computeCurrentVelocity(1000);
            velocity = mBorderVelocity.getXVelocity();
        }
        float lead = mBorderDrag.claimLead();
        releaseBorderDrag();
        endDrag(velocity, lead);
    }

    /**
     * Whether the wall is following a finger the dock has, from the dock's top in the seam band
     * ({@link #dispatchDockSeamTouch}); cleared by the wall's own next press.
     */
    private boolean mDockSeamPress;
    /** Scratch for {@link #dispatchDockSeamTouch}: the wall's place on screen. */
    private final int[] mDockSeamLocation = new int[2];

    /**
     * Every touch on the window, before any view has it, from whoever routes it (the activity),
     * so the seam band reaches into the dock's top ({@link SeamSwipe}): the dock keeps a finger
     * that lands there, and the wall watches it alongside. While this returns false the event
     * goes on to the views as usual. It returns true from the move that sets off clearly sideways
     * on the current window's seam ({@link BorderDrag#downOnDock}) to the lift: the wall has the
     * drag, exactly as from the border's air, and the router owes the dock a cancel and sends it
     * nothing more. A tap, a still finger, a steeper start or a second finger leave the dock its
     * gesture, and the hold never pages from there.
     */
    public boolean dispatchDockSeamTouch(@NonNull MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            armDockSeam(event);
            return false;
        }
        if (!mDockSeamPress) return false;
        getLocationOnScreen(mDockSeamLocation);
        float x = event.getRawX() - mDockSeamLocation[0];
        float y = event.getRawY() - mDockSeamLocation[1];
        boolean paging = mBorderDrag.isPaging();
        switch (action) {
            case MotionEvent.ACTION_MOVE:
                if (paging) {
                    if (mBorderVelocity != null) mBorderVelocity.addMovement(event);
                    dragTo(mBorderDrag.travel(x));
                    return true;
                }
                BorderDrag.Claim claim = mBorderDrag.move(x, y);
                if (claim == BorderDrag.Claim.PAGING) {
                    lightSeamGlow(x);
                    if (takeBorderDrag(x) && mBorderVelocity != null) {
                        mBorderVelocity.addMovement(event);
                    }
                    syncBorderGlow();
                    return true;
                }
                if (claim != BorderDrag.Claim.PENDING) endDockSeam();
                return false;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (paging) return true;
                endDockSeam();
                return false;
            case MotionEvent.ACTION_POINTER_UP:
                return paging;
            case MotionEvent.ACTION_UP:
                if (paging) {
                    releasePagingDrag(event);
                    mDockSeamPress = false;
                    syncBorderGlow();
                    return true;
                }
                endDockSeam();
                return false;
            case MotionEvent.ACTION_CANCEL:
                if (paging) {
                    releaseBorderDrag();
                    cancelDrag();
                    mDockSeamPress = false;
                    syncBorderGlow();
                    return true;
                }
                endDockSeam();
                return false;
            default:
                return paging;
        }
    }

    /**
     * A finger landed somewhere on the window: the wall follows it only where it is on the
     * dock's top in the current window's seam band, on a wall that can page, while no finger of
     * the wall's own is pressing.
     */
    private void armDockSeam(@NonNull MotionEvent event) {
        mDockSeamPress = false;
        if (!mGesturesEnabled || mBorderDrag.isArmed() || mDragging) return;
        if (mCells.size() <= 1 || mCurrent == PageKind.HOME) return;
        if (mListener != null && !mListener.isBorderPagingEnabled(mCurrent)) return;
        if (!isShown() || !loadBorderZone(true)) return;
        getLocationOnScreen(mDockSeamLocation);
        float x = event.getRawX() - mDockSeamLocation[0];
        float y = event.getRawY() - mDockSeamLocation[1];
        if (!mBorderDrag.downOnDock(x, y, mBorderZone,
                ViewConfiguration.get(getContext()).getScaledTouchSlop(), true)) {
            return;
        }
        mDockSeamPress = true;
        mBorderDownX = x;
        mBorderDownY = y;
    }

    /** The dock's press turned out to be the dock's: the wall lets it go. */
    private void endDockSeam() {
        mDockSeamPress = false;
        releaseBorderDrag();
    }

    /**
     * A clearly sideways start on the seam band beyond the air — the window's last row or the
     * dock's top — claimed the wall: no glow was lit at the touch, since a tap there is the
     * content's, so the bottom border lights now, under the pane at {@code x}, full at once.
     */
    private void lightSeamGlow(float x) {
        if (mGlow.isHeld()) return;
        mGlowPage = mPageViews.get(mCurrent);
        mGlowPageWidth = mGlowPage == null ? 0 : mGlowPage.getWidth();
        mGlowPageHeight = mGlowPage == null ? 0 : mGlowPage.getHeight();
        loadGlowEdge(mGlowPage, x);
        mGlow.light(BorderDrag.Border.BOTTOM);
    }

    /** Whether the wall owns the finger: the page drag, or one of the border swipes. */
    private boolean mStatusEngageDeferred;

    private boolean isBorderClaimed() {
        return mBorderDrag.isPaging() || mBorderDrag.isKeyboardSwipe()
            || mBorderDrag.isStatusSwipe();
    }

    /**
     * A DOWN nothing under the finger took — the air around the pages, which is the wall's own
     * and where the borders live — is kept only while the drag is armed, so a press on a border
     * can hold or swipe. Anything else that lands here belongs to an armed finger whose child has
     * already been cancelled, and is swallowed.
     */
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (mCancellingChild) return false;
        return mBorderDrag.isArmed();
    }

    /**
     * A finger landed. It arms the border drag when the wall has another place to go, and the
     * keyboard swipe when the listener wants it — on a wall of one place too, since the keyboard
     * has to be reachable from every place in every mode — and the status bar's swipe on the same
     * terms, below the phone's own strip at the top of the screen ({@link #topGestureLimit}). Every
     * one of them lives outside the current page's text, in the air between its edges and the
     * wall's and, on the sides, the page's clearance before its text ({@link #loadBorderZone}), so
     * the page keeps every tap, long press and click on its content.
     * The two vertical swipes also start near their grabber pills, a row into the page
     * ({@link BorderDrag#pillAt}): the child under the finger gets the press as it does wherever a
     * zone reaches in, and keeps it unless the finger sets off up or down before the hold.
     */
    private void armBorderDrag(@NonNull MotionEvent event) {
        // A finger of the wall's own comes first: whatever the dock's press was following is
        // the dock's from here.
        mDockSeamPress = false;
        releaseBorderDrag();
        if (!mGesturesEnabled) return;
        boolean canPage = mCells.size() > 1
            && (mListener == null || mListener.isBorderPagingEnabled(mCurrent));
        boolean keyboardSwipe = mListener != null && mListener.isBorderKeyboardSwipeEnabled();
        boolean statusSwipe = mListener != null && mListener.isBorderStatusSwipeEnabled();
        if (!canPage && !keyboardSwipe && !statusSwipe) return;
        if (!loadBorderZone(true)) return;
        // On the page's text, the terminal there is asked whether it gives a sideways swipe away.
        boolean bodySwipe = canPage && mListener != null
            && mBorderZone.holds(event.getX(), event.getY())
            && mListener.isBodySwipePaging(frontContentPage(), event.getRawX(), event.getRawY());
        // On the seam band's last row, the terminal there is asked the same, whatever the
        // setting: the band is the bottom border's.
        boolean seamSwipe = canPage && mListener != null
            && mBorderZone.seamAt(event.getX(), event.getY()) == SeamSwipe.Start.PANE
            && (bodySwipe
                || mListener.isSeamSwipePaging(mCurrent, event.getRawX(), event.getRawY()));
        boolean armed = mBorderDrag.down(event.getX(), event.getY(), mBorderZone,
            ViewConfiguration.get(getContext()).getScaledTouchSlop(), canPage, keyboardSwipe,
            statusSwipe, topGestureLimit(), bodySwipe, seamSwipe);
        if (!armed) return;
        mBorderDownX = event.getX();
        mBorderDownY = event.getY();
        long holdMs = HoldTiming.holdTimeoutMs();
        mHoldHandler.postDelayed(mHoldElapsed, holdMs);
        armPageHold(event.getX(), event.getY());
        // A press that could page lights its border at once: full where a slide pages at once,
        // and filling over the hold where only the hold does.
        if (mBorderDrag.holdPages()) {
            mGlowPage = mPageViews.get(mCurrent);
            mGlowPageWidth = mGlowPage == null ? 0 : mGlowPage.getWidth();
            mGlowPageHeight = mGlowPage == null ? 0 : mGlowPage.getHeight();
            loadGlowEdge(mGlowPage, event.getX());
            if (mBorderDrag.slidePages()) {
                mGlow.light(mBorderDrag.border());
            } else {
                mGlow.press(mBorderDrag.border(), SystemClock.uptimeMillis(), holdMs,
                    mReducedMotion);
            }
        }
    }

    /**
     * Fills {@link #mBorderZone} for the current page: its edges where it stands (its slide
     * applied when {@code withSlide}), and the air from each edge out to the wall's own edge — the
     * frame line and the space before the status bar, the dock or keyboard, or the screen's edge,
     * since the wall has no padding and meets its neighbours edge to edge. The air is measured at
     * rest, so a page caught mid-slide keeps a zone of the same width rather than one reaching over
     * the page sliding in beside it. The boxes by the grabber pills are centred where the pills
     * are drawn ({@link #grabberCentreX}).
     *
     * @return false where there is no page laid out to have a border
     */
    private boolean loadBorderZone(boolean withSlide) {
        View page = mPageViews.get(mCurrent);
        if (page == null || page.getWidth() <= 0 || page.getHeight() <= 0) return false;
        float density = getResources().getDisplayMetrics().density;
        float slide = withSlide ? page.getTranslationX() : 0f;
        mBorderZone.page(page.getLeft() + slide, page.getTop(), page.getRight() + slide,
                page.getBottom())
            // The air above stops at the status bar's edge, not under the bar the canvas
            // reaches up behind (PageTopInsets).
            .gaps(page.getLeft(), page.getTop() - pageTopInsetPx(page),
                getWidth() - page.getRight(), getHeight() - page.getBottom())
            .minBand(BorderDrag.MIN_BAND_DP * density)
            .sideReach(BorderDrag.SIDE_REACH_DP * density)
            .corner(CornerZones.paneSizePx(density))
            .pills(grabberCentreX(page, slide), BorderDrag.PILL_SWIPE_WIDTH_DP * density,
                BorderDrag.PILL_SWIPE_REACH_DP * density);
        // The display window's picture is the Linux app's to its rim: its borders stay in the
        // air around it (BorderReach). A terminal window shares its edges as it always has.
        BorderReach.apply(mBorderZone, BorderReach.ownsContent(frontContentPage(),
            mListener == null || mListener.isDisplayRunning()), density);
        // A window's bottom border is a seam band a fingertip tall, reaching into its last row
        // and the dock's top (SeamSwipe). Only for a press: the drawn borders never need it. A
        // Home page has no border.
        if (withSlide && mCurrent != PageKind.HOME) {
            float dockTop = dockGlassTopInWall();
            boolean dockBelow = !Float.isNaN(dockTop) && dockTop >= page.getBottom();
            float airBottom = dockBelow ? Math.min(getHeight(), dockTop) : getHeight();
            mBorderZone.seam(dockBelow ? dockTop : Float.NaN,
                SeamSwipe.paneReachPx(airBottom - page.getBottom(), density),
                SeamSwipe.dockReachPx(density));
        } else {
            mBorderZone.clearSeam();
        }
        // A Home page's grabber stands over the dock, and its swipe starts by it there.
        if (mCurrent == PageKind.HOME && loadHomeGrabber(page)) {
            mBorderZone.bottomPill(mHomeHit[0] + slide, mHomeHit[1], mHomeHit[2] + slide,
                mHomeHit[3]);
        } else {
            mBorderZone.clearBottomPill();
        }
        return true;
    }

    /**
     * Fills {@link #mHomePill} and {@link #mHomeHit} for the Home page {@code page} at rest
     * ({@link BorderDrag#homeGrabber}): centred on the screen's width, and standing on the dock's
     * top edge where the dock is on screen.
     *
     * @return false where {@code page} is not Home's
     */
    private boolean loadHomeGrabber(@NonNull View page) {
        if (page != mPageViews.get(PageKind.HOME)) return false;
        View root = getRootView();
        getLocationInWindow(mWindowLocation);
        float leftInset = mWindowLocation[0];
        float rightInset = root != null && root != this && root.getWidth() > 0
            ? root.getWidth() - mWindowLocation[0] - getWidth() : 0f;
        float density = getResources().getDisplayMetrics().density;
        BorderDrag.homeGrabber(getWidth(), leftInset, Math.max(0f, rightInset), page.getBottom(),
            dockTopInWall(), density, mHomePill, mHomeHit);
        return true;
    }

    /**
     * The top of the dock as it stands on screen, in the wall's coordinates: the dock's glass, or
     * the whole stack below the content where that is not drawn — up with the keyboard too, since
     * the dock rides on it. NaN where there is no dock on screen.
     */
    private float dockTopInWall() {
        View root = getRootView();
        if (root == null || root == this) return Float.NaN;
        View dock = root.findViewById(com.termux.R.id.accessory_surface_host);
        if (!isOnScreen(dock)) dock = root.findViewById(com.termux.R.id.accessory_stack_container);
        if (!isOnScreen(dock)) return Float.NaN;
        dock.getLocationInWindow(mDockLocation);
        getLocationInWindow(mWindowLocation);
        return mDockLocation[1] - mWindowLocation[1];
    }

    /**
     * The top of the dock's glass on screen, in the wall's coordinates; NaN where the glass is not
     * shown. Unlike {@link #dockTopInWall} it never falls back to the whole stack, whose top may
     * be the keyboard's: the seam band reaches into the dock's top and nothing else's.
     */
    private float dockGlassTopInWall() {
        View root = getRootView();
        if (root == null || root == this) return Float.NaN;
        View dock = root.findViewById(com.termux.R.id.accessory_surface_host);
        if (!isOnScreen(dock)) return Float.NaN;
        dock.getLocationInWindow(mDockLocation);
        getLocationInWindow(mWindowLocation);
        return mDockLocation[1] - mWindowLocation[1];
    }

    /**
     * Whether the dock's page dashes are on screen: the dock has more than one page, so its
     * dashes float just over the slab where Home's grabber would stand, and they are the cue.
     */
    private boolean homeDockShowsPageDashes() {
        View root = getRootView();
        if (root == null || root == this) return false;
        View dashes = root.findViewById(com.termux.R.id.apps_bar_indicator_band);
        return dashes instanceof com.termux.app.launcher.paging.PageTickStripView
            && isOnScreen(dashes)
            && ((com.termux.app.launcher.paging.PageTickStripView) dashes).getPageCount() > 1;
    }

    private static boolean isOnScreen(@Nullable View view) {
        return view != null && view.isShown() && view.getHeight() > 0;
    }

    /**
     * Before a frame: grabbers switched on or off since the last draw redraw the wall. Without it
     * a pill drawn while the drawer's search keyboard was up stayed over Home after the drawer
     * closed, until something else redrew the wall. Each grabber is watched on its own: one going
     * off while the other stays on still needs the wipe.
     */
    private void watchGrabbersShown() {
        if (isGrabberShown() != mDrawnGrabberShown
            || isStatusGrabberShown() != mDrawnStatusGrabberShown) {
            invalidate();
        }
    }

    /** Before a frame: a dock that moved under Home's grabber redraws it. */
    private void watchDock() {
        if (!isGrabberShown()) return;
        View home = mPageViews.get(PageKind.HOME);
        if (home == null || home.getVisibility() != VISIBLE) return;
        float top = dockTopInWall();
        boolean dashes = homeDockShowsPageDashes();
        if (Float.compare(top, mDrawnDockTop) == 0 && dashes == mDrawnHomeDashes) return;
        mDrawnDockTop = top;
        mDrawnHomeDashes = dashes;
        invalidate();
    }

    /**
     * Where the grabber pills of {@code page} are centred sideways, in the wall's coordinates:
     * the page's middle, carried by {@code slide} and scaled with the page about its pivot. One
     * answer for the drawn pills and the boxes a swipe starts in, so the two never part.
     */
    private static float grabberCentreX(@NonNull View page, float slide) {
        return page.getLeft() + slide + page.getPivotX()
            + (page.getWidth() / 2f - page.getPivotX()) * page.getScaleX();
    }

    /**
     * Where a border gesture is found along {@code side} of the current page at rest, in the
     * wall's own coordinates, less the corner squares: the air from the wall's edge to the page's,
     * and a little way in — {@link BorderDrag#SIDE_REACH_DP} on the left and right, more where
     * that air is thinner than {@link BorderDrag#MIN_BAND_DP}. For help
     * and the tour, which point at it.
     *
     * @return false, with {@code out} emptied, where there is no page or no zone on that side
     */
    public boolean borderZone(@NonNull BorderDrag.Border side, @NonNull Rect out) {
        if (!loadBorderZone(false) || !mBorderZone.bounds(side, mBorderZoneBounds)) {
            out.setEmpty();
            return false;
        }
        out.set((int) Math.floor(mBorderZoneBounds[0]), (int) Math.floor(mBorderZoneBounds[1]),
            (int) Math.ceil(mBorderZoneBounds[2]), (int) Math.ceil(mBorderZoneBounds[3]));
        return true;
    }

    /**
     * The foot of the phone's own touch strip along the top of the screen, in the wall's
     * coordinates: the notification shade's pull, and the status bar it is pulled from. The top
     * border is normally well below it, under the launcher's own status bar, but with that bar
     * hidden or thin it can reach up into the strip, and a press there is never the wall's.
     * Unbounded where the window reports no insets.
     */
    private float topGestureLimit() {
        WindowInsets insets = getRootWindowInsets();
        if (insets == null) return Float.NEGATIVE_INFINITY;
        @SuppressWarnings("deprecation")
        int strip = insets.getStableInsetTop();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            strip = Math.max(strip, insets.getSystemGestureInsets().top);
        }
        if (strip <= 0) return Float.NEGATIVE_INFINITY;
        getLocationInWindow(mWindowLocation);
        return strip - mWindowLocation[1];
    }

    /**
     * A finger down on a side border starts the border hold ({@link BorderHold}) when the row has
     * a window on that side: it pages the row once after {@link BorderHold#HOLD_MS} and shows its
     * glyph as it fills. The glyph asks for frames only from its start to the page.
     */
    private void armPageHold(float x, float y) {
        mPageHold.end();
        mHoldHandler.removeCallbacks(mPageHoldElapsed);
        mHoldHandler.removeCallbacks(mPageHoldGlyphStart);
        if (!mBorderDrag.holdPages()) return;
        BorderDrag.Border side = mBorderDrag.border();
        if (!canStep(BorderHold.steps(side))) return;
        long now = SystemClock.uptimeMillis();
        mPageHold.begin(side, x, y, now);
        if (!mPageHold.isFilling()) return;
        mHoldHandler.postDelayed(mPageHoldElapsed, BorderHold.HOLD_MS);
        if (!mReducedMotion) {
            mHoldHandler.postDelayed(mPageHoldGlyphStart,
                (long) (BorderHold.GLYPH_FROM * BorderHold.HOLD_MS) + 1L);
        }
    }

    /** The border hold ended unpaged (the finger moved, lifted or was taken): the glyph goes. */
    private void endPageHold() {
        mHoldHandler.removeCallbacks(mPageHoldElapsed);
        mHoldHandler.removeCallbacks(mPageHoldGlyphStart);
        if (mPageHold.side() == BorderDrag.Border.NONE) return;
        mPageHold.end();
        invalidate();
    }

    /**
     * The border hold ran its time on a finger that never moved: the row pages once toward that
     * side, with a vibration, and the border's drag is over; the finger's lift then does nothing.
     */
    private void onPageHoldElapsed() {
        BorderDrag.Claim claim = mBorderDrag.claim();
        if (claim != BorderDrag.Claim.PAGING && claim != BorderDrag.Claim.PENDING) {
            endPageHold();
            return;
        }
        int steps = BorderHold.steps(mPageHold.side());
        if (!mPageHold.fires(SystemClock.uptimeMillis(), canStep(steps))) {
            endPageHold();
            return;
        }
        Haptics.tick(this, HapticFeedbackConstants.LONG_PRESS);
        cancelChildGestureIfNeeded(claim);
        releaseBorderDrag();
        pageOnce(steps);
        syncBorderGlow();
        invalidate();
    }

    /** A hold that fires before the hold claim owes the content its cancel, as the claim does. */
    private void cancelChildGestureIfNeeded(@NonNull BorderDrag.Claim claim) {
        if (claim == BorderDrag.Claim.PENDING) cancelChildGesture();
    }

    /**
     * The border hold's glyph at the held border of the page the press landed on, drawn only while
     * it fills; it asks for the next frame only then.
     */
    private void drawPageHoldGlyph(@NonNull android.graphics.Canvas canvas) {
        if (!mPageHold.isFilling()) return;
        long now = SystemClock.uptimeMillis();
        float strength = mPageHold.glyph(now);
        View page = mGlowPage;
        if (page == null || strength <= 0f) return;
        float edgeX = mPageHold.side() == BorderDrag.Border.LEFT
            ? page.getLeft() + page.getTranslationX()
            : page.getRight() + page.getTranslationX();
        float density = getResources().getDisplayMetrics().density;
        mPageHoldGlyph.draw(canvas, mPageHold.side(), edgeX, mBorderDownY, strength, density,
            BorderGrabber.accent(getContext()));
        if (mPageHold.fill(now) < 1f) {
            BORDERHOLD.tick();
            postInvalidateOnAnimation();
        }
    }

    /**
     * The hold time passed with the finger still on the border: the wall takes the gesture from
     * here ({@link #takeBorderDrag}), from where the finger landed.
     */
    private void onBorderHoldElapsed() {
        if (!mBorderDrag.holdElapsed()) {
            // A still finger the hold could not page is the content's long press from here, and
            // a finger holding still sends no event to put a lit grabber back at rest.
            if (mBorderDrag.claim() == BorderDrag.Claim.ABANDONED) {
                mGrabber.setPressed(false, 0f, mReducedMotion);
                mStatusGrabber.setPressed(false, 0f, mReducedMotion);
            }
            syncBorderGlow();
            return;
        }
        takeBorderDrag(mBorderDownX);
    }

    /**
     * The border drag just claimed the finger — the hold elapsed, or a slide set off sideways —
     * and the wall takes the gesture: the child is told its touch is over, the hand is told the
     * claim was heard, and the drag begins where the finger stands, so the next move is the first
     * pixel of travel. The velocity tracker starts here too: the hold's stillness is not the
     * flick's. And the page sinks under the finger ({@link PageSink}), pushed in on a held side
     * where the plank is on: the weight is what says the wall was taken. Both claims go through
     * here, so a slide and a hold feel and look the same from the claim on.
     *
     * @param fingerX where the finger stands, for the plank's weight
     * @return whether the drag began; false where the wall can no longer page and the rest of the
     *         gesture is swallowed
     */
    private boolean takeBorderDrag(float fingerX) {
        if (!mGesturesEnabled || mCells.size() <= 1) {
            mBorderDrag.abandon();
            syncBorderGlow();
            return false;
        }
        cancelChildGesture();
        Haptics.tick(this, HapticFeedbackConstants.GESTURE_START);
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        // The claim made the finger the wall's, not a swipe's: the grabbers go back to rest.
        mGrabber.setPressed(false, 0f, mReducedMotion);
        mStatusGrabber.setPressed(false, 0f, mReducedMotion);
        mBorderVelocity = VelocityTracker.obtain();
        // The glow is full from here until the drag ends.
        syncBorderGlow();
        // A swipe on the AI page's own body or seam band is a Home page's plain swipe: no weight
        // on the page, so it leaves and arrives as Home's pages do (PaneWallPolicy#claimWeighsPage).
        boolean weighs = PaneWallPolicy.claimWeighsPage(mCurrent,
            mBorderDrag.bodySlides() || mBorderDrag.seamSlides());
        beginDrag(weighs, fingerX);
        if (weighs) engageSink(mBorderDrag.border());
        dragTo(0f);
        return true;
    }

    /**
     * Tell whichever child holds the stream that its touch is over, the moment the border claims
     * it. A cancel is the one ending that leaves nothing behind — no tap, no selection, no mouse
     * button left down — which is what a finger that turned out to be a border hold owes the
     * content. Waiting for the next event is not the same thing: a finger holding still sends
     * none, and the terminal's own hold fired into the gap. Down the wall's own dispatch, so the
     * wall stops being a touch target for it in the bargain and the rest of the stream lands
     * here.
     */
    private void cancelChildGesture() {
        long now = SystemClock.uptimeMillis();
        MotionEvent cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL,
            mBorderDownX, mBorderDownY, 0);
        mCancellingChild = true;
        try {
            super.dispatchTouchEvent(cancel);
        } finally {
            mCancellingChild = false;
            cancel.recycle();
        }
    }

    /**
     * A finger set off up or down from the bottom border before the hold: the content is told its
     * touch is over, exactly as for the border drag, and the rest of the stream is read here.
     * Where the listener can move the keyboard with the finger, it does from this move on
     * ({@link #engageKeyboardReveal}); where it cannot, nothing moves until the release asks.
     */
    private void claimKeyboardSwipe(@NonNull MotionEvent event) {
        mHoldHandler.removeCallbacks(mHoldElapsed);
        cancelChildGesture();
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        mBorderVelocity = VelocityTracker.obtain();
        mBorderVelocity.addMovement(event);
        engageKeyboardReveal(event.getY());
    }

    /**
     * The keyboard swipe's finger lifted. A keyboard following the finger settles on the spring
     * from where the finger left it, open or closed as {@link KeyboardReveal#settlesOpen} says;
     * otherwise up opens the keyboard, down closes it, and short is nothing.
     */
    private void releaseKeyboardSwipe(@NonNull MotionEvent event) {
        float velocity = 0f;
        if (mBorderVelocity != null) {
            mBorderVelocity.addMovement(event);
            mBorderVelocity.computeCurrentVelocity(1000);
            velocity = mBorderVelocity.getYVelocity();
        }
        float density = getResources().getDisplayMetrics().density;
        if (mRevealTravelPx > 0) {
            trackKeyboardReveal(event.getY());
            float revealVelocity = KeyboardReveal.revealVelocity(velocity, mRevealTravelPx);
            boolean open = KeyboardReveal.settlesOpen(mRevealFromOpen, mReveal, revealVelocity,
                KeyboardReveal.FLING_DP_PER_SEC * density / mRevealTravelPx);
            releaseBorderDrag();
            settleKeyboardReveal(open, revealVelocity);
            return;
        }
        BorderDrag.KeyboardSwipe swipe = mBorderDrag.keyboardRelease(event.getY(), velocity,
            BorderDrag.KEYBOARD_COMMIT_DP * density,
            BorderDrag.KEYBOARD_FLING_DP_PER_SEC * density);
        releaseBorderDrag();
        if (swipe != BorderDrag.KeyboardSwipe.NONE && mListener != null) {
            mListener.onBorderKeyboardSwipe(swipe == BorderDrag.KeyboardSwipe.OPEN);
        }
    }

    // ---- The status bar's fold under the finger ----------------------------------------------

    /**
     * A finger set off up or down from the top border before the hold: the content is told its
     * touch is over, as for the keyboard swipe, and the rest of the stream is read here. Where
     * the listener lets the bar's fold follow the finger it does from this move on; where it
     * cannot, or motion is reduced, nothing moves until the release asks.
     */
    private void claimStatusSwipe(@NonNull MotionEvent event) {
        mHoldHandler.removeCallbacks(mHoldElapsed);
        cancelChildGesture();
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        mBorderVelocity = VelocityTracker.obtain();
        mBorderVelocity.addMovement(event);
        // A second finger's landing has no direction yet: the fold waits for the first move.
        mStatusEngageDeferred = event.getActionMasked() == MotionEvent.ACTION_POINTER_DOWN;
        if (!mStatusEngageDeferred) engageStatusFold(event.getY());
    }

    /**
     * The status bar swipe was claimed with the finger at {@code y}: down unfolds the bar, up
     * folds it. The listener says whether the fold can follow ({@link Listener#onStatusFoldBegin})
     * and from here it is the finger's, measured from where the finger landed.
     */
    private void engageStatusFold(float y) {
        if (mReducedMotion || mListener == null) return;
        boolean expanding = y > mBorderDownY;
        int travel = mListener.onStatusFoldBegin(expanding);
        if (travel <= 0) return;
        mFoldTravelPx = travel;
        mFoldFromOpen = !expanding;
        mFold = mFoldFromOpen ? 1f : 0f;
        trackStatusFold(y);
    }

    /**
     * One move of the status bar swipe's finger: the fold is where the finger says, one to one
     * over its whole way, and crossing the point past which the release would go on (or back) is
     * felt as the keyboard's one light tick.
     */
    private void trackStatusFold(float y) {
        if (mFoldTravelPx <= 0) return;
        float start = mFoldFromOpen ? 1f : 0f;
        float before = mFold;
        // Down unfolds: the keyboard's reveal with the finger's travel turned over.
        float fold = KeyboardReveal.reveal(start, -(y - mBorderDownY), mFoldTravelPx);
        if (KeyboardReveal.crossesCommit(mFoldFromOpen, before, fold)) {
            Haptics.tick(this, HapticFeedbackConstants.CLOCK_TICK);
        }
        mFold = fold;
        if (mListener != null) mListener.onStatusFoldProgress((fold - start) * mFoldTravelPx);
    }

    /**
     * The status bar swipe's finger lifted. A fold following the finger lands open or folded as
     * {@link KeyboardReveal#settlesOpen} says, the keyboard's rule — a third of the way, or a
     * flick — from where the finger left it and at its speed; otherwise down unfolds the bar, up
     * folds it, and short is nothing.
     */
    private void releaseStatusSwipe(@NonNull MotionEvent event) {
        float velocity = 0f;
        if (mBorderVelocity != null) {
            mBorderVelocity.addMovement(event);
            mBorderVelocity.computeCurrentVelocity(1000);
            velocity = mBorderVelocity.getYVelocity();
        }
        float density = getResources().getDisplayMetrics().density;
        if (mFoldTravelPx > 0) {
            trackStatusFold(event.getY());
            boolean open = KeyboardReveal.settlesOpen(mFoldFromOpen, mFold,
                KeyboardReveal.revealVelocity(-velocity, mFoldTravelPx),
                KeyboardReveal.FLING_DP_PER_SEC * density / mFoldTravelPx);
            releaseBorderDrag();
            // Down is the way a top bar opens, so the finger's own speed is the fold's.
            endStatusFold(open, velocity);
            return;
        }
        BorderDrag.StatusSwipe swipe = mBorderDrag.statusRelease(event.getY(), velocity,
            BorderDrag.KEYBOARD_COMMIT_DP * density,
            BorderDrag.KEYBOARD_FLING_DP_PER_SEC * density);
        releaseBorderDrag();
        if (swipe != BorderDrag.StatusSwipe.NONE && mListener != null) {
            mListener.onBorderStatusSwipe(swipe == BorderDrag.StatusSwipe.EXPAND);
        }
    }

    /** The fold is the listener's again, landing {@code expanded} or folded. */
    private void endStatusFold(boolean expanded, float towardOpenVelocityPxPerSec) {
        if (mFoldTravelPx <= 0) return;
        mFoldTravelPx = 0;
        mFold = expanded ? 1f : 0f;
        if (mListener != null) mListener.onStatusFoldEnd(expanded, towardOpenVelocityPxPerSec);
    }

    /**
     * Put a status bar fold a finger is carrying back to the form the bar had, and swallow the
     * rest of that finger: for whatever is about to move the chrome another way.
     */
    public void settleStatusFoldNow() {
        if (mFoldTravelPx <= 0) return;
        if (mBorderDrag.isStatusSwipe()) mBorderDrag.abandon();
        endStatusFold(mFoldFromOpen, 0f);
    }

    /** True from a status bar swipe the listener let the fold follow until its lift. */
    public boolean isStatusFoldEngaged() {
        return mFoldTravelPx > 0;
    }

    /** How far unfolded the engaged fold has the bar, for tests. */
    float statusFold() {
        return mFold;
    }

    // ---- The keyboard under the finger -------------------------------------------------------

    /**
     * The keyboard swipe was claimed with the finger at {@code y}. A settle still running from the
     * last swipe is taken back by this finger where it stands; otherwise the listener is asked
     * whether the keyboard can follow ({@link Listener#onKeyboardRevealBegin}) — up opens, down
     * closes — and from here the reveal is the finger's. Reduced motion follows nothing: the
     * release asks, and the keyboard jumps.
     */
    private void engageKeyboardReveal(float y) {
        if (mRevealTravelPx > 0) {
            stopRevealSpring();
            mRevealStart = mReveal;
            mRevealAnchorY = y;
            return;
        }
        if (mReducedMotion || mListener == null) return;
        boolean opening = y < mBorderDownY;
        int travel = mListener.onKeyboardRevealBegin(opening);
        if (travel <= 0) return;
        mRevealTravelPx = travel;
        mRevealFromOpen = !opening;
        mRevealTarget = mRevealFromOpen;
        mReveal = opening ? 0f : 1f;
        mRevealStart = mReveal;
        // From where the finger landed, so the keyboard is already as far along as the finger.
        mRevealAnchorY = mBorderDownY;
        trackKeyboardReveal(y);
    }

    /**
     * One move of the keyboard swipe's finger: the reveal is where the finger says, and crossing
     * the point past which the release would go on (or back) is felt as one light tick.
     */
    private void trackKeyboardReveal(float y) {
        if (mRevealTravelPx <= 0) return;
        float before = mReveal;
        float reveal = KeyboardReveal.reveal(mRevealStart, y - mRevealAnchorY, mRevealTravelPx);
        if (KeyboardReveal.crossesCommit(mRevealFromOpen, before, reveal)) {
            Haptics.tick(this, HapticFeedbackConstants.CLOCK_TICK);
        }
        setReveal(reveal);
    }

    private void setReveal(float reveal) {
        if (reveal == mReveal) return;
        mReveal = reveal;
        if (mListener != null) mListener.onKeyboardRevealProgress(reveal);
    }

    /**
     * Settle the keyboard up ({@code open}) or down on a spring that starts where the reveal
     * stands and at {@code velocityPerSec}, the finger's own speed in the reveal's units. The
     * animator is only the ticker; the spring says where the reveal is at each frame, on the
     * slide's own bounded clock ({@link WallSlideClock}), and landing hands the keyboard back.
     */
    private void settleKeyboardReveal(final boolean open, float velocityPerSec) {
        stopRevealSpring();
        if (mRevealTravelPx <= 0) return;
        mRevealTarget = open;
        final float target = open ? 1f : 0f;
        if (mReducedMotion || (mReveal == target && velocityPerSec == 0f)) {
            endKeyboardReveal();
            return;
        }
        final SettleSpring spring = SettleSpring.of(mReveal - target, velocityPerSec,
            KeyboardReveal.SETTLE_OMEGA, KeyboardReveal.SETTLE_MAX_OMEGA);
        final long duration = spring.durationMs(KeyboardReveal.SETTLE_REST_PX / mRevealTravelPx);
        ValueAnimator ticker = ValueAnimator.ofFloat(0f, 1f);
        ticker.setDuration(duration * SLIDE_STRETCH_CEILING);
        ticker.setInterpolator(null);
        ticker.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            private long mLastPlayTimeMs;
            private long mElapsedMs;
            private boolean mEnding;

            @Override public void onAnimationUpdate(ValueAnimator animation) {
                if (mEnding) return;
                long playTime = animation.getCurrentPlayTime();
                mElapsedMs = WallSlideClock.advance(mElapsedMs, playTime - mLastPlayTimeMs);
                mLastPlayTimeMs = playTime;
                float reveal = target + spring.displacementAt(Math.min(duration, mElapsedMs)
                    / 1000f);
                setReveal(Math.max(0f, Math.min(1f, reveal)));
                if (mElapsedMs >= duration && mRevealSpring == animation) {
                    mEnding = true;
                    animation.end();
                }
            }
        });
        ticker.addListener(new AnimatorListenerAdapter() {
            private boolean mCancelled;
            @Override public void onAnimationCancel(Animator animation) { mCancelled = true; }
            @Override public void onAnimationEnd(Animator animation) {
                if (mRevealSpring == animation) mRevealSpring = null;
                if (!mCancelled) endKeyboardReveal();
            }
        });
        mRevealSpring = ticker;
        ticker.start();
    }

    private void stopRevealSpring() {
        ValueAnimator spring = mRevealSpring;
        mRevealSpring = null;
        if (spring != null) spring.cancel();
    }

    /** The reveal is where it was going: the keyboard is the listener's again. */
    private void endKeyboardReveal() {
        stopRevealSpring();
        if (mRevealTravelPx <= 0) return;
        boolean open = mRevealTarget;
        mRevealTravelPx = 0;
        setReveal(open ? 1f : 0f);
        if (mListener != null) mListener.onKeyboardRevealEnd(open);
    }

    /**
     * Land a keyboard the finger is carrying, or a settle still running, at once: the settle's
     * own destination, or where the swipe began for a finger still down, whose rest is then
     * swallowed. For whatever is about to move the chrome another way — the wall, another surface
     * taking the gestures, the place's own settle.
     */
    public void settleKeyboardRevealNow() {
        if (mRevealTravelPx <= 0) return;
        if (mBorderDrag.isKeyboardSwipe()) {
            mBorderDrag.abandon();
            mRevealTarget = mRevealFromOpen;
        } else if (mRevealSpring == null) {
            mRevealTarget = mRevealFromOpen;
        }
        endKeyboardReveal();
    }

    /** True from a keyboard swipe the listener let the keyboard follow until it has landed. */
    public boolean isKeyboardRevealEngaged() {
        return mRevealTravelPx > 0;
    }

    /** How much of the keyboard the engaged reveal shows, for tests. */
    float keyboardReveal() {
        return mReveal;
    }

    // ---- The grabber -------------------------------------------------------------------------

    /**
     * Whether the grabber is drawn: while the keyboard swipe is on and the wall's gestures are
     * its own.
     */
    public boolean isGrabberShown() {
        return mGesturesEnabled && mListener != null && mListener.isBorderKeyboardSwipeEnabled();
    }

    /** Whether the top border's grabber is drawn: while the status bar's swipe is on. */
    public boolean isStatusGrabberShown() {
        return mGesturesEnabled && mListener != null && mListener.isBorderStatusSwipeEnabled();
    }

    /**
     * A finger in the keyboard swipe's zone — the bottom border or the box by its pill, pending
     * there or holding the swipe — lights the grabber and draws it a little way along; the status
     * bar's grabber answers its own zone the same way; anything else puts them back at rest.
     */
    private void syncGrabberPress(@NonNull MotionEvent event) {
        boolean pressed = mBorderDrag.isKeyboardSwipe()
            || (mBorderDrag.claim() == BorderDrag.Claim.PENDING && mBorderDrag.isKeyboardEligible());
        float dy = pressed && mBorderDrag.isKeyboardSwipe() ? event.getY() - mBorderDownY : 0f;
        mGrabber.setPressed(pressed && isGrabberShown(), dy, mReducedMotion);
        boolean statusPressed = mBorderDrag.isStatusSwipe()
            || (mBorderDrag.claim() == BorderDrag.Claim.PENDING && mBorderDrag.isStatusEligible());
        float statusDy = statusPressed && mBorderDrag.isStatusSwipe()
            ? event.getY() - mBorderDownY : 0f;
        mStatusGrabber.setPressed(statusPressed && isStatusGrabberShown(), statusDy,
            mReducedMotion);
    }

    /** Where Home's grabber was last measured on the wallpaper, in screen space; reused. */
    private final android.graphics.Rect mHomeGroundRect = new android.graphics.Rect();
    private final int[] mHomeGroundRoot = new int[2];

    /**
     * Reads the wallpaper under Home's grabber at rest through {@code source} (the page's Look,
     * the shared measurement unless Adaptive legibility is on) and has the grabber made legible
     * on it ({@link BorderGrabber#setHomeGround}). Home's dress pass, never per frame.
     */
    public void refreshHomeGrabberGround(
            @NonNull com.termux.app.chrome.WidgetInkSource source) {
        View home = mPageViews.get(PageKind.HOME);
        if (home == null || !loadHomeGrabber(home)) return;
        com.termux.app.chrome.GlassAnchor.layoutOriginOnScreen(this, mWindowLocation,
            mHomeGroundRoot);
        mHomeGroundRect.set(Math.round(mHomePill[0]) + mWindowLocation[0],
            Math.round(mHomePill[1]) + mWindowLocation[1],
            Math.round(mHomePill[2]) + mWindowLocation[0],
            Math.round(mHomePill[3]) + mWindowLocation[1]);
        if (mHomeGroundRect.isEmpty()) return;
        int ground = source.wallpaperSample(mHomeGroundRect);
        if (android.graphics.Color.alpha(ground) == 0) ground = source.wallpaperFallback();
        mGrabber.setHomeGround(ground);
    }

    /** Re-read the grabbers' and the glow's accent, after a theme or scheme change. */
    public void refreshGrabberColor() {
        mGrabber.refreshColor();
        mStatusGrabber.refreshColor();
        mGlow.refreshColor();
    }

    // ---- The hold's glow ---------------------------------------------------------------------

    /**
     * Where the bottom border's glow goes for a press at the wall's {@code x} on {@code page}:
     * under the pane there ({@link PaneEdges}), or under the whole page where it has no panes of
     * its own; and the air below the page, down to the wall's own bottom edge, which meets the
     * dock, the keyboard or the screen's edge. Measured at the press, in the page's own pixels.
     */
    private void loadGlowEdge(@Nullable View page, float x) {
        mGlowAirBottom = 0f;
        if (page == null) return;
        float inPage = x - page.getLeft() - page.getTranslationX();
        if (page != mTerminalHost || mTerminalEdges == null
            || !mTerminalEdges.bottomEdgeAt(inPage, mGlowEdge)) {
            mGlowEdge[0] = 0f;
            mGlowEdge[1] = page.getWidth();
            mGlowEdge[2] = page.getHeight();
        }
        mGlowAirBottom = getHeight() - page.getTop();
    }

    /**
     * The glow follows the press it was lit for ({@link BorderGlow}): full once the wall claims
     * the finger, and fading out once the press is given up, handed to the keyboard's or the
     * status bar's grabber, or the drag ends — whatever made the finger anything but a pending
     * press that can page, or the wall's drag.
     */
    private void syncBorderGlow() {
        if (!mGlow.isHeld()) return;
        BorderDrag.Claim claim = mBorderDrag.claim();
        if (claim == BorderDrag.Claim.PAGING) {
            mGlow.claim();
        } else if (claim != BorderDrag.Claim.PENDING || !mBorderDrag.holdPages()) {
            mGlow.release(SystemClock.uptimeMillis(), mReducedMotion);
        }
    }

    /**
     * The glow along the held edge of the page it was lit on, as that page is drawn now: slid,
     * sunk about its pivot, tilted with the plank, and faded with its outline as it leaves its
     * rest. Inside the frame the press found, never beyond it: a page that grew since the press
     * leaves the glow where the finger was.
     */
    private void drawBorderGlow(@NonNull android.graphics.Canvas canvas) {
        View page = mGlowPage;
        if (page == null || !mGlow.isShowing()) return;
        if (page.getVisibility() != VISIBLE || page.getWidth() <= 0 || page.getHeight() <= 0) {
            return;
        }
        float visibility = PaneWallPolicy.pageOutlineAlpha(slidePx(page), getWidth());
        // Drawn in the page's own space, through the page's whole transform: its slide, its sink
        // and the plank's tilt (rotationY under a camera), so the glow stays on the edge the
        // page actually shows rather than where that edge would be flat.
        int save = canvas.save();
        canvas.translate(page.getLeft(), page.getTop());
        canvas.concat(page.getMatrix());
        // The bottom border's lies in the air below the pane pressed, which ends where it ended
        // at the press or higher, should the keyboard have come up since.
        mGlow.drawBelow(canvas, 0f, 0f, BorderGlow.heldExtent(mGlowPageWidth, page.getWidth()),
            BorderGlow.heldExtent(mGlowPageHeight, page.getHeight()), mGlowEdge[0], mGlowEdge[1],
            mGlowEdge[2], BorderGlow.heldExtent(mGlowAirBottom, getHeight() - page.getTop()), 1f,
            visibility, SystemClock.uptimeMillis());
        canvas.restoreToCount(save);
    }

    /** The hold's glow, for tests. */
    @NonNull
    BorderGlow borderGlow() {
        return mGlow;
    }

    /** The grabber, for tests. */
    @NonNull
    BorderGrabber grabber() {
        return mGrabber;
    }

    /** The top border's grabber, for tests. */
    @NonNull
    BorderGrabber statusGrabber() {
        return mStatusGrabber;
    }

    /**
     * The pages first, then the glow of a hold along the border it is on, then the grabbers over
     * the bottom and top borders of each page on screen: faded with the page's own outline as it
     * leaves its rest, so a slide shows one, and scaled with a sunk page about its centre, so
     * each stays on the edge it marks.
     */
    @Override
    protected void dispatchDraw(android.graphics.Canvas canvas) {
        super.dispatchDraw(canvas);
        mGrabberDrawnOffsetPx = mOffsetPx;
        mGrabberDrawnSink = mSink;
        mDrawnGrabberShown = isGrabberShown();
        mDrawnStatusGrabberShown = isStatusGrabberShown();
        drawDecor(canvas);
    }

    /** Live blur's page layer: the glow and the grabbers, as {@link #dispatchDraw} draws them now. */
    @Override
    public void drawDecorForBackdrop(@NonNull android.graphics.Canvas canvas) {
        drawDecor(canvas);
    }

    /** Live blur holds the pages in a layer of their own while the wall is anywhere but at rest. */
    @Override
    public boolean isMovingForBackdrop() {
        return isMoving();
    }

    /** The glass beneath the wall, told whenever something under the wall's pages invalidates. */
    @Nullable private Runnable mBackdropContentListener;

    @Override
    public void setBackdropContentListener(@Nullable Runnable listener) {
        mBackdropContentListener = listener;
    }

    /** Anything under the pages redrew (a terminal printing, a clock): the glass beneath may be stale. */
    @Override
    public void onDescendantInvalidated(@NonNull View child, @NonNull View target) {
        super.onDescendantInvalidated(child, target);
        Runnable listener = mBackdropContentListener;
        if (listener != null) listener.run();
    }

    /** Everything the wall draws over its pages: the border glow, then the grabbers. */
    private void drawDecor(@NonNull android.graphics.Canvas canvas) {
        drawBorderGlow(canvas);
        drawPageHoldGlyph(canvas);
        boolean bottom = isGrabberShown();
        boolean top = isStatusGrabberShown();
        if (!bottom && !top) return;
        // The pills hide while the wall is off its rest and fade in once, by time, from the first
        // frame drawn at rest: derived from the wall's own state each draw, so a cancelled
        // transition cannot leave them hidden.
        long now = SystemClock.uptimeMillis();
        boolean atRest = !isMoving() && mOffsetPx == 0f;
        if (!atRest) mGrabberRestSinceMs = -1L;
        else if (mGrabberRestSinceMs < 0L) mGrabberRestSinceMs = now;
        long sinceLand = atRest ? now - mGrabberRestSinceMs : 0L;
        float bottomLanded = BorderGrabber.landedVisibility(atRest, sinceLand, mReducedMotion,
            mGrabber.isPressed());
        float topLanded = BorderGrabber.landedVisibility(atRest, sinceLand, mReducedMotion,
            mStatusGrabber.isPressed());
        if (atRest && sinceLand < BorderGrabber.LANDING_FADE_MS && !mReducedMotion) {
            postInvalidateOnAnimation();
        }
        int width = getWidth();
        for (PageKind place : mKinds) {
            View page = mPageViews.get(place);
            if (page == null || page.getVisibility() != VISIBLE || page.getWidth() <= 0) continue;
            if (!(Math.abs(slidePx(page)) < 0.5f)) continue;
            float centreX = grabberCentreX(page, page.getTranslationX());
            float pivotY = page.getTop() + page.getTranslationY() + page.getPivotY();
            if (bottom && place == PageKind.HOME && loadHomeGrabber(page)) {
                // Home's stands over the dock, centred on the screen, and slides with its page.
                // Where the dock has pages its dashes stand there and are the cue themselves
                // (one cue, never two stacked); the swipe that starts by it is unchanged.
                mDrawnHomeDashes = homeDockShowsPageDashes();
                if (!mDrawnHomeDashes) {
                    mGrabber.drawHome(canvas, mHomePill[0], mHomePill[1], mHomePill[2],
                        mHomePill[3], page.getTranslationX(), bottomLanded);
                }
            } else if (bottom) {
                float bottomY = pivotY + (page.getHeight() - page.getPivotY()) * page.getScaleY();
                mGrabber.draw(canvas, centreX, bottomY, page.getScaleY(), bottomLanded);
            }
            if (top && place == PageKind.HOME) {
                float topY = pivotY - page.getPivotY() * page.getScaleY();
                mStatusGrabber.draw(canvas, centreX, topY, page.getScaleY(), topLanded);
            } else if (top) {
                // Over a window it hangs from the status bar's bottom border, which stays put as
                // the page sinks.
                mStatusGrabber.drawUnderBorder(canvas, centreX, statusBorderY(page),
                    page.getScaleY(), topLanded);
            }
        }
    }

    /**
     * The grabbers and the glow follow their page: a frame that moved the wall or sank the page
     * redraws them.
     */
    private void invalidateGrabberIfMoved() {
        if (!isGrabberShown() && !isStatusGrabberShown() && !mGlow.isShowing()) return;
        if (mOffsetPx == mGrabberDrawnOffsetPx && mSink == mGrabberDrawnSink) return;
        invalidate();
    }

    private void releaseBorderDrag() {
        mHoldHandler.removeCallbacks(mHoldElapsed);
        endPageHold();
        mBorderDrag.reset();
        mStatusEngageDeferred = false;
        if (mBorderVelocity != null) {
            mBorderVelocity.recycle();
            mBorderVelocity = null;
        }
    }

    /** The border drag's claim, for tests. */
    @NonNull
    BorderDrag.Claim borderDragClaim() {
        return mBorderDrag.claim();
    }

    // ---- The plank ---------------------------------------------------------------------------

    /**
     * A border drag claimed the finger at {@code fingerX}: the page the wall rests on and the
     * pages beside it become planks, each one the listener lets tip, until the settle lays them
     * flat — the page arriving tips with the page leaving, toward the same finger. A surface page
     * (the display window) tips only while its stand-in is up ({@link SurfacePage}), from whichever
     * frame that is. Each tipping page is on
     * a hardware layer for the length of the motion, so a screen of glyphs and glass is drawn flat
     * once per change and the tilt is a textured quad per frame rather than every glyph
     * re-rendered under a perspective matrix.
     */
    private void engagePlank(float fingerX) {
        // The plank is the slide's own dressing: another effect is the page's motion, and a turn
        // of its own would fight the plank's.
        if (mReducedMotion || getWidth() <= 0 || mListener == null
            || mTransition != HomePageTransition.SLIDE) return;
        View held = mPageViews.get(mCurrent);
        if (held == null || held.getWidth() <= 0 || held.getHeight() <= 0) return;
        // Planks still lying down from the last drag are laid flat first.
        releasePlank();
        for (int steps = -1; steps <= 1; steps++) {
            PageKind place = liveKindAt(steps);
            if (place == null || (steps != 0 && place == mCurrent)) continue;
            if (mListener.isPlankTiltEnabled(place)) mPlankPlaces.add(place);
        }
        if (!mPlankPlaces.isEmpty()) {
            // The weight stays where it pressed on the page it held.
            mWeightPage = held;
            mWeightOffsetPx = fingerX
                - (held.getLeft() + held.getTranslationX() + held.getWidth() / 2f);
            applyPlanks();
        }
        // Laying the last drag's planks flat and tipping these moves no page along the wall, so
        // no slide frame reports it.
        mListener.onPagePoseChanged();
    }

    /**
     * Every engaged place's page at the angle its position and the finger's weight say
     * ({@link PlankTilt}), plus the held side's press on a sunk page. A page joins the planks the
     * first time it has a size, since it tips about its own centre.
     */
    private void applyPlanks() {
        if (mPlankPlaces.isEmpty()) return;
        int width = getWidth();
        View weightPage = mWeightPage;
        float weightPx = (weightPage == null ? 0f : weightPage.getTranslationX()) + mWeightOffsetPx;
        for (PageKind place : mPlankPlaces) {
            View page = mPageViews.get(place);
            if (page == null || !isLaid(place)) continue;
            if (!mTiltPages.contains(page)) {
                if (page.getWidth() <= 0 || page.getHeight() <= 0) continue;
                // A live surface a rotation leaves flat and a layer strands: it joins once its
                // stand-in is up, at whatever angle the motion has reached by then.
                if (!canTransform(place, page)) continue;
                mTiltPages.add(page);
                page.setPivotX(page.getWidth() / 2f);
                page.setPivotY(page.getHeight() / 2f);
                page.setCameraDistance(PlankTilt.CAMERA_DISTANCE_DP
                    * getResources().getDisplayMetrics().density);
                syncPageLayer(page);
            }
            float x = page.getTranslationX();
            boolean sunk = page == mSinkPage;
            page.setRotationY(PlankTilt.angleDeg(x, width, PlankTilt.lean(x, weightPx, width),
                sunk ? mSinkSide : 0, sunk ? mSink : 0f));
        }
    }

    /**
     * The wall is at rest and any sunk page is back up: every plank flat, and each layer dropped
     * unless the sink still dims that page.
     */
    private void releasePlank() {
        mPlankPlaces.clear();
        mWeightPage = null;
        mWeightOffsetPx = 0f;
        while (!mTiltPages.isEmpty()) releasePlankPage(mTiltPages.get(mTiltPages.size() - 1));
    }

    /** One plank's page is going away, or the planks are laid down: flat, and its layer settled. */
    private void releasePlankPage(@NonNull View page) {
        mTiltPages.remove(page);
        page.setRotationY(0f);
        syncPageLayer(page);
    }

    /**
     * A hardware layer while the page tips, is dimmed or is posed by the page transition, carrying
     * the dim as its paint; none otherwise. Only ever called for a page the plank, the sink or the
     * transition has touched.
     */
    // DIAG(page-layer): debug.tl.page_layer=off draws posed pages without a layer; revert before merge.
    private static final com.termux.terminal.DebugChoice PAGE_LAYER =
        new com.termux.terminal.DebugChoice("debug.tl.page_layer", "on",
            com.termux.terminal.DebugSwitch.SYSTEM_PROPERTIES);

    private void syncPageLayer(@NonNull View page) {
        boolean dimmed = page == mSinkPage && mSinkLayered;
        boolean layered = !"off".equals(PAGE_LAYER.get(android.os.SystemClock.uptimeMillis()));
        if (dimmed || (layered && (mTiltPages.contains(page) || mPosedPages.contains(page)))) {
            page.setLayerType(View.LAYER_TYPE_HARDWARE, dimmed ? mSinkPaint : null);
        } else {
            page.setLayerType(View.LAYER_TYPE_NONE, null);
        }
    }

    /** The pages tipping under a drag, for tests; empty while none is. */
    @NonNull
    List<View> tiltPages() {
        return Collections.unmodifiableList(new ArrayList<>(mTiltPages));
    }

    // ---- The sink ----------------------------------------------------------------------------

    /**
     * The hold claimed the finger on {@code border}: the page the wall rests on sinks
     * ({@link PageSink}) — smaller about its centre, dimmer where it can be — and, where the plank
     * is on, is pushed in on a held side border. Every mode has it; reduced motion has none.
     */
    private void engageSink(@NonNull BorderDrag.Border border) {
        // Only under a drag the finger holds: its end is what brings the page back up.
        if (!mDragging || mReducedMotion || getWidth() <= 0) return;
        View page = mPageViews.get(mCurrent);
        if (page == null || page.getWidth() <= 0 || page.getHeight() <= 0) return;
        // The page the last drag left, still rising, lands at rest before this one goes down.
        if (mSinkPage != null && mSinkPage != page) finishSink();
        if (mSinkPage == null) {
            mSinkPage = page;
            mSinkPlace = mCurrent;
            mSinkLayered = canTransform(mCurrent, page);
            mSinkDimLevel = -1;
            page.setPivotX(page.getWidth() / 2f);
            page.setPivotY(page.getHeight() / 2f);
            if (mSinkLayered) syncPageLayer(page);
        }
        mSinkSide = border == BorderDrag.Border.LEFT ? -1
            : border == BorderDrag.Border.RIGHT ? 1 : 0;
        springSinkTo(1f, PageSink.SINK_STIFFNESS, PageSink.SINK_DAMPING);
    }

    /** The finger let go, or the wall was taken from under it: the sunk page springs back up. */
    private void riseSink() {
        if (mSinkPage == null) return;
        springSinkTo(0f, PageSink.RISE_STIFFNESS, PageSink.RISE_DAMPING);
    }

    /**
     * Run the sink from where it stands to {@code target} on a spring. The animator is only the
     * ticker; the spring's own curve says where the sink is at each frame, and reaching rest
     * hands the page back ({@link #finishSink}).
     */
    private void springSinkTo(final float target, final float stiffness, final float damping) {
        stopSinkSpring();
        final float from = mSink;
        if (from == target) {
            if (target == 0f) finishSink();
            return;
        }
        final long duration = Math.max(1L, PageSink.durationMs(stiffness, damping));
        ValueAnimator spring = ValueAnimator.ofFloat(0f, 1f);
        spring.setDuration(duration);
        spring.setInterpolator(null);
        spring.addUpdateListener(animation -> setSink(PageSink.value(from, target,
            Math.min(duration, animation.getCurrentPlayTime()), stiffness, damping)));
        spring.addListener(new AnimatorListenerAdapter() {
            private boolean mCancelled;
            @Override public void onAnimationCancel(Animator animation) { mCancelled = true; }
            @Override public void onAnimationEnd(Animator animation) {
                if (mSinkSpring == animation) mSinkSpring = null;
                if (mCancelled) return;
                if (target == 0f) finishSink();
                else setSink(target);
            }
        });
        mSinkSpring = spring;
        spring.start();
    }

    private void stopSinkSpring() {
        ValueAnimator spring = mSinkSpring;
        mSinkSpring = null;
        if (spring != null) spring.cancel();
    }

    /** Draw the sunk page at {@code sink}: its scale, its dim, and the plank's press on top. */
    private void setSink(float sink) {
        View page = mSinkPage;
        if (page == null) return;
        mSink = sink;
        float scale = PageSink.scale(sink);
        // On top of the scale the page transition gives the page, where it poses it.
        float posed = scale * poseScale(page);
        page.setScaleX(posed);
        page.setScaleY(posed);
        if (mSinkLayered) applySinkDim(page, sink);
        if (mTiltPages.contains(page)) applyPlanks();
        invalidateGrabberIfMoved();
        if (mListener != null && mSinkPlace != null) mListener.onPageSinkChanged(mSinkPlace, scale);
    }

    /**
     * The dim is the layer's colour filter, so a frame of it is a re-composite, never a redraw of
     * the page. Quantised, so a spring allocates at most one filter per level, once.
     */
    private void applySinkDim(@NonNull View page, float sink) {
        int level = PageSink.dimLevel(sink, SINK_DIM_STEPS);
        if (level == mSinkDimLevel) return;
        mSinkDimLevel = level;
        if (level == 0) {
            mSinkPaint.setColorFilter(null);
        } else {
            if (mSinkDimFilters == null) mSinkDimFilters = new LightingColorFilter[SINK_DIM_STEPS];
            LightingColorFilter filter = mSinkDimFilters[level];
            if (filter == null) {
                filter = new LightingColorFilter(PageSink.dimMultiplier(level, SINK_DIM_STEPS), 0);
                mSinkDimFilters[level] = filter;
            }
            mSinkPaint.setColorFilter(filter);
        }
        page.setLayerPaint(mSinkPaint);
    }

    /**
     * The sunk page is back at rest, or has to be at once (a jump, the page going away, the wall
     * leaving the window): full size, undimmed, its layer given back, and the plank laid flat if
     * the wall has already settled.
     */
    private void finishSink() {
        stopSinkSpring();
        View page = mSinkPage;
        if (page == null) return;
        PageKind place = mSinkPlace;
        boolean layered = mSinkLayered;
        mSinkPage = null;
        mSinkPlace = null;
        mSinkLayered = false;
        mSink = 0f;
        mSinkSide = 0;
        mSinkDimLevel = -1;
        mSinkPaint.setColorFilter(null);
        page.setScaleX(poseScale(page));
        page.setScaleY(poseScale(page));
        boolean tipping = mTiltPages.contains(page);
        // The press lies down with the sink; the travel's own tip stays where the wall is.
        if (tipping) applyPlanks();
        if (layered || tipping) syncPageLayer(page);
        invalidateGrabberIfMoved();
        if (mListener != null && place != null) mListener.onPageSinkChanged(place, 1f);
        if (!isMoving()) {
            releasePlank();
            releaseStills();
        }
    }

    /**
     * The brightness, of 255 per channel, the sink's dim leaves {@code page}: 255 unless it is the
     * sunk page and its layer is dimming it. Glass on the page undoes the dim on the wallpaper it
     * shows ({@code GlassFilters#undimmed}): the wallpaper behind a sinking page does not darken.
     */
    public int keptBrightness(@NonNull View page) {
        if (page != mSinkPage || !mSinkLayered || mSinkDimLevel <= 0) return 0xFF;
        return PageSink.dimMultiplier(mSinkDimLevel, SINK_DIM_STEPS) & 0xFF;
    }

    /** The page sunk under a hold, for tests; null while none is. */
    @Nullable
    View sinkPage() {
        return mSinkPage;
    }

    /** How far the sunk page is down, for tests. */
    float sink() {
        return mSink;
    }

    // ---- Surface pages ---------------------------------------------------------------------

    /**
     * Whether {@code page} can take a hardware layer and a rotation now. Every page can but one
     * whose picture is a live surface — the display window — while its stand-in is not up, which
     * keeps to what a surface allows: a scale.
     */
    private static boolean canTransform(@NonNull PageKind place, @NonNull View page) {
        return !(page instanceof SurfacePage) || ((SurfacePage) page).isStill();
    }

    /** A drag begins: the page it holds and the pages that can arrive beside it hold still. */
    private void holdStillAround() {
        if (mReducedMotion) return;
        for (int steps = -1; steps <= 1; steps++) {
            PageKind place = liveKindAt(steps);
            if (place != null) holdStill(place);
        }
    }

    /**
     * A slide begins: a surface page it carries on or off screen holds still — the page it lands
     * on, and any it moves that is on screen now. A page parked through the whole slide is not
     * asked.
     */
    private void holdStillForSlide() {
        if (mReducedMotion) return;
        int width = getWidth();
        for (Map.Entry<PageKind, View> entry : mPageViews.entrySet()) {
            View page = entry.getValue();
            if (!(page instanceof SurfacePage)) continue;
            boolean onScreen = page.getVisibility() == VISIBLE
                && Math.abs(slidePx(page)) < width;
            if (entry.getKey() == mCurrent || onScreen) holdStill(entry.getKey());
        }
    }

    private void holdStill(@NonNull PageKind place) {
        View page = mPageViews.get(place);
        if (!(page instanceof SurfacePage) || !isLaid(place)) return;
        if (!mStillPlaces.containsKey(place)) {
            mStillPlaces.put(place, com.termux.app.window.Hold.take(STILL_HOLD,
                SurfaceStandIn.COVER_BACKSTOP_MS));
        }
        ((SurfacePage) page).holdStill(() -> onStillReady(place));
    }

    /**
     * A surface page's stand-in is up, now or mid-motion: from this frame it takes what the
     * motion gives the other pages at the point it has reached — the sink's dim on its layer, the
     * plank's angle — so it snaps in where it would have been.
     */
    private void onStillReady(@NonNull PageKind place) {
        com.termux.app.window.Hold hold = mStillPlaces.get(place);
        if (hold == null) return;
        // The still is up: the wait ended by what it waited for (a later ask finds it ended).
        hold.signal();
        View page = mPageViews.get(place);
        if (page == null || !canTransform(place, page)) return;
        if (page == mSinkPage && !mSinkLayered) {
            mSinkLayered = true;
            mSinkDimLevel = -1;
            syncPageLayer(page);
            applySinkDim(page, mSink);
        }
        applyPlanks();
        if (mListener != null) mListener.onPagePoseChanged();
    }

    /**
     * The wall is at rest with every sink risen, and the planks and the layers are already gone:
     * each surface page it asked brings its live surface back.
     */
    private void releaseStills() {
        if (mStillPlaces.isEmpty()) return;
        List<PageKind> places = new ArrayList<>(mStillPlaces.keySet());
        for (com.termux.app.window.Hold hold : mStillPlaces.values()) endStillHold(hold);
        mStillPlaces.clear();
        for (PageKind place : places) {
            View page = mPageViews.get(place);
            if (page instanceof SurfacePage) ((SurfacePage) page).releaseStill();
        }
    }

    /** The places asked to hold still for the motion under way, for tests. */
    @NonNull
    java.util.Set<PageKind> stillPlaces() {
        java.util.EnumSet<PageKind> places = java.util.EnumSet.noneOf(PageKind.class);
        places.addAll(mStillPlaces.keySet());
        return Collections.unmodifiableSet(places);
    }

    /** The wall's still wait for {@code place} for the motion under way; null when none; tests. */
    @Nullable
    com.termux.app.window.Hold stillHold(@NonNull PageKind place) {
        return mStillPlaces.get(place);
    }

    /** A still wait the rest or the page's leaving ends: the motion's work landed. */
    private static void endStillHold(@Nullable com.termux.app.window.Hold hold) {
        if (hold != null) hold.landing();
    }

    // ---- Motion ----------------------------------------------------------------------------

    /**
     * Slide the wall from where it stands to its rest on the settle spring ({@link SettleSpring}),
     * starting at {@code velocityPxPerSec}: a released finger's own speed, or 0 for a slide with
     * no finger on it. Any planks ride the same motion, since their angle is the pages' position.
     */
    private void startSlide(float velocityPxPerSec) {
        if (mOffsetPx == 0f) {
            settleImmediately();
            return;
        }
        stopSlide();
        holdStillForSlide();
        // General › Animation speed: a slower or faster spring, read once per slide.
        final SettleSpring spring = SettleSpring.page(mOffsetPx, velocityPxPerSec,
            com.termux.app.AnimationSpeed.springTime(getContext()));
        final long duration = spring.durationMs(SettleSpring.PAGE_REST_PX);
        // The animator is the ticker only. The slide reads its own clock off the ticker's play
        // time, a bounded step per frame (WallSlideClock), so the first frame — which pre-rolls
        // the arriving place's chrome and lays its page out — cannot swallow the take-off. The
        // ticker is given more than the way as a ceiling and is ended from here once the clock
        // is up, which runs the same end listener as a ticker that ran out.
        ValueAnimator slide = ValueAnimator.ofFloat(0f, 1f);
        slide.setDuration(duration * SLIDE_STRETCH_CEILING);
        slide.setInterpolator(null);
        slide.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            private long mLastPlayTimeMs;
            private long mElapsedMs;
            private boolean mEnding;

            @Override public void onAnimationUpdate(ValueAnimator animation) {
                if (mEnding) return;
                long playTime = animation.getCurrentPlayTime();
                mElapsedMs = WallSlideClock.advance(mElapsedMs, playTime - mLastPlayTimeMs);
                mLastPlayTimeMs = playTime;
                mOffsetPx = mElapsedMs >= duration ? 0f
                    : spring.displacementAt(mElapsedMs / 1000f);
                applyPagePositions();
                if (mElapsedMs >= duration && mSlide == animation) {
                    mEnding = true;
                    animation.end();
                }
            }
        });
        slide.addListener(new AnimatorListenerAdapter() {
            private boolean mCancelled;
            @Override public void onAnimationCancel(Animator animation) { mCancelled = true; }
            @Override public void onAnimationEnd(Animator animation) {
                if (mSlide == animation) mSlide = null;
                if (mCancelled) return;
                mSettleEndsSlide = true;
                try {
                    settleImmediately();
                } finally {
                    mSettleEndsSlide = false;
                }
            }
        });
        mSlide = slide;
        mSliding = true;
        mSlideFromPx = mOffsetPx;
        slide.start();
    }

    private void stopSlide() {
        finishOverviewSettle();
        mSliding = false;
        // The grabbers fade in from the first frame drawn at rest: make sure one follows a landing
        // whose last offset frame was already drawn (also the fail-safe for a cancelled slide).
        if (isGrabberShown() || isStatusGrabberShown()) invalidate();
        mSlideFromPx = Float.NaN;
        ValueAnimator slide = mSlide;
        mSlide = null;
        if (slide != null) slide.cancel();
    }

    /** Set while a slide's own last frame settles the wall (its animator ended, not cancelled). */
    private boolean mSettleEndsSlide;

    /**
     * Whether the settle being reported is the last frame of a slide: the frame the page lands
     * in, drawn as the slide's last step. A listener may leave what does not show in it for just
     * after that frame (LandedFrameSettle). False for a settle with no slide behind it.
     */
    public boolean settleEndsSlide() {
        return mSettleEndsSlide;
    }

    private void settleImmediately() {
        Trace.beginSection("Wall.settle");
        try {
            stopSlide();
            mOffsetPx = 0f;
            mCrossSlide = false;
            clearJump();
            applyPagePositions();
            // A page still springing up keeps its plank until it lands (finishSink), so its
            // press lies down with the spring rather than snapping flat here.
            if (mSinkPage == null) {
                releasePlank();
                releaseStills();
            }
            if (mListener != null) mListener.onWallCellSettled(mCurrentId, mCurrent);
        } finally {
            Trace.endSection();
        }
    }

    private void notifyPageChanged() {
        // The side stretches are the current page's: pages are only moved, never laid out again,
        // so a page change is the one moment they would otherwise go stale.
        publishBackExclusion();
        if (mListener != null) mListener.onWallCellChanged(mCurrentId, mCurrent);
    }

    /**
     * Put every page where the current page and the offset say it goes. Pages are only moved,
     * never re-laid-out, and a page that is completely off screen stops drawing — mid-slide too:
     * the ring's third page, which a slide between the other two never shows, is not drawn along
     * with them.
     *
     * <p>The Terminal page is the one exception, and only since 707920f7 turned out to cost a
     * frame. That commit tightened {@code onScreen || moving ? VISIBLE : INVISIBLE} down to plain
     * {@code onScreen ? VISIBLE : INVISIBLE} so a slide no longer drew the ring's third page for
     * the whole motion — but it also means an off-screen page now turns INVISIBLE the very frame
     * it leaves, which is the frame the framework drops its display lists on, so the frame it
     * comes back has to re-record everything (the pane's rows, its glass, its padding band) from
     * nothing and misses vsync. The Terminal page is instead kept {@code VISIBLE} always and faded
     * with {@code alpha} to 0 while off screen: a zero-alpha node is skipped by the renderer but
     * keeps its display lists, so coming back repaints instead of re-recording. The other places
     * keep 707920f7's INVISIBLE behaviour unchanged — the display window's frame in particular
     * owns its own surface, which INVISIBLE is exactly right for. Because the Terminal page no
     * longer goes INVISIBLE, nothing in the view hierarchy notices it leaving on its own any more,
     * which is what {@link Listener#onTerminalOffScreenChanged} is for.
     */
    private void applyPagePositions() {
        if (mDeferPositions) return;
        int width = getWidth();
        // A turn has a page to turn to: a window arriving, or a place or window on the side the
        // wall is moving toward. A pull into either end of the row only slides. The slide asks
        // nothing, so its frames cost what they always did.
        // Across the seam between Home and the Terminal the pages turn by the page transition
        // too, as Home's pages do (ADR 0015 §4, amendment 2026-11-04); the chrome stays flat
        // and eases on the wall's offset, which the seam flag tells it.
        mSeamSlide = seamAhead(mOffsetPx);
        mTurning = mTransition != HomePageTransition.SLIDE && (mNudgePage != null
            || (mOffsetPx != 0f && canStep(mOffsetPx > 0f ? -1 : 1)));
        int current = indexOfCell(mCurrentId);
        for (Map.Entry<PageKind, View> entry : mPageViews.entrySet()) {
            View view = entry.getValue();
            int at = indexOfCell(boundPageId(entry.getKey()));
            if (at < 0) {
                if (view == mTerminalHost) {
                    parkTerminalPage(view, width);
                } else {
                    unpose(view);
                    view.setVisibility(GONE);
                }
                continue;
            }
            // Each kind's view stands at the cell of the page it is bound to.
            int position = cellPosition(at, current);
            if (position == HIDDEN) {
                placePage(view, 2f * Math.max(1, width), width);
                continue;
            }
            // The windows between the page in front and this view stand there too, unseen: the
            // view waits one width further out while the next step is still a window.
            if (position != 0 && !mCrossSlide && hasInnerPage(Integer.signum(position))) {
                position += Integer.signum(position);
            }
            float x = position * (float) width + mOffsetPx
                + (entry.getKey() == mNudgePage ? mNudgePx : 0f);
            placePage(view, x, width);
        }
        // Every other cell shows its card still.
        for (PageCardView card : mCards.values()) {
            int at = indexOfCell(card.pageId());
            if (at < 0 || (boundPageId(card.kind()) == card.pageId() && isReady(card.kind()))) {
                unpose(card);
                card.setVisibility(GONE);
                continue;
            }
            int position = cellPosition(at, current);
            placePage(card, position == HIDDEN ? 2f * Math.max(1, width)
                : position * (float) width + mOffsetPx, width);
        }
        placeInnerNeighbours(width);
        syncDrawingOrder(width);
        // The planks' angles are a function of where the pages stand, so the drag, the spring
        // back and the carry-out all read the same number and they are flat wherever they rest —
        // plus the held side's press, while the page is sunk. After every page has moved, since
        // each leans toward the weight on the page the finger held.
        applyPlanks();
        if (com.termux.app.chrome.MotionLog.enabled && (mOffsetPx != 0f || mNudgePage != null)) {
            logPagePoses(width);
        }
        invalidateGrabberIfMoved();
        if (mListener != null) mListener.onWallOffsetChanged(mOffsetPx);
    }

    /**
     * One {@code page-pose} line per page on screen, read from the views as they now stand, for a
     * transition review. Called only with the motion log on and the wall off its rest.
     */
    private void logPagePoses(int width) {
        for (Map.Entry<PageKind, View> entry : mPageViews.entrySet()) {
            View view = entry.getValue();
            if (!poseOnScreen(view, width)) continue;
            PageKind kind = entry.getKey();
            boolean surface = view instanceof SurfacePage;
            com.termux.app.chrome.MotionLog.log("page-pose", com.termux.app.chrome.MotionLog.poseKv(
                kind.name(), boundPageId(kind), WallPageTransition.effectFor(mTransition, surface).name(),
                slideOf(view)[0], width, view.getTranslationX(), view.getScaleX(), view.getAlpha(),
                view.getRotationY(), surface ? ((SurfacePage) view).isStill() : null));
        }
        for (PageCardView card : mCards.values()) {
            if (!poseOnScreen(card, width)) continue;
            com.termux.app.chrome.MotionLog.log("page-pose", com.termux.app.chrome.MotionLog.poseKv(
                card.kind().name(), card.pageId(),
                WallPageTransition.effectFor(mTransition, false).name(),
                slideOf(card)[0], width, card.getTranslationX(), card.getScaleX(), card.getAlpha(),
                card.getRotationY(), null));
        }
    }

    private boolean poseOnScreen(@NonNull View view, int width) {
        return view.getVisibility() == VISIBLE && view.getAlpha() > 0f
            && (width <= 0 || Math.abs(slideOf(view)[0]) < width);
    }

    /** One page's view at {@code x}: drawn while on screen, parked as its kind parks otherwise. */
    private void placePage(@NonNull View view, float x, int width) {
        poseOnWall(view, x, width);
        boolean onScreen = width <= 0 || Math.abs(x) < width;
        if (view == mTerminalHost) {
            view.setVisibility(VISIBLE);
            // Behind a Linux window in front it is drawn as off screen, so its glass never shows through.
            view.setAlpha(onScreen && !mTerminalCoverShown ? mPose.alpha : 0f);
            placeTerminalCover(x, width, onScreen);
            boolean offScreen = !onScreen;
            if (mListener != null
                    && (mTerminalOffScreen == null || mTerminalOffScreen != offScreen)) {
                mTerminalOffScreen = offScreen;
                mListener.onTerminalOffScreenChanged(offScreen);
            }
        } else {
            boolean wasOnScreen = view.getVisibility() == VISIBLE;
            view.setVisibility(onScreen ? VISIBLE : INVISIBLE);
            // A page coming back was skipped by every layout pass while it was parked, so
            // the frame may have moved under it: it is laid out again before it is drawn.
            // Inside a layout pass, onLayout lays it out itself once the positions are set.
            if (onScreen && !wasOnScreen && !isInLayout()) view.requestLayout();
        }
    }

    /**
     * The Terminal's view while the row has no window: off the row, but kept laid out and
     * VISIBLE at zero alpha as it is off screen anywhere else, so the terminal keeps its size and
     * its display lists for the window that brings the Terminal back.
     */
    private void parkTerminalPage(@NonNull View view, int width) {
        parkFlat(view, 2f * Math.max(1, width));
        if (mTerminalCover != null && mTerminalCover.getVisibility() != GONE) {
            unpose(mTerminalCover);
            mTerminalCover.setVisibility(GONE);
        }
        view.setVisibility(VISIBLE);
        view.setAlpha(0f);
        if (mListener != null && (mTerminalOffScreen == null || !mTerminalOffScreen)) {
            mTerminalOffScreen = true;
            mListener.onTerminalOffScreenChanged(true);
        }
    }

    // ---- The page transition -----------------------------------------------------------------

    /**
     * {@code view} where its slide puts it, posed by the page transition
     * ({@link WallPageTransition}). Under the slide — and for a page alone on screen, parked, or a
     * live surface — that is its translation alone, written exactly as the wall always wrote it.
     * Under another effect, while the page shares the screen, it is scaled, faded or turned too,
     * on a hardware layer for those frames only. The Terminal page's alpha is its caller's, which
     * also parks it by alpha ({@link #placePage}); {@link #mPose} holds the alpha to give it.
     */
    private void poseOnWall(@NonNull View view, float slidePx, int width) {
        float[] slide = slideOf(view);
        slide[0] = slidePx;
        HomePageTransition effect = WallPageTransition.effectFor(mTransition,
            view instanceof SurfacePage);
        WallPageTransition.pose(effect, slidePx, width, mTurning, mPose);
        boolean posed = !WallPageTransition.isFlat(mPose);
        boolean wasPosed = mPosedPages.contains(view);
        view.setTranslationX(mPose.translationX);
        if (!posed && !wasPosed) return;
        slide[1] = mPose.scale;
        float scale = mPose.scale * (view == mSinkPage ? PageSink.scale(mSink) : 1f);
        view.setScaleX(scale);
        view.setScaleY(scale);
        view.setRotationY(mPose.rotationY);
        view.setPivotX(mPose.pivotXFraction * (view.getWidth() > 0 ? view.getWidth() : width));
        view.setPivotY(view.getHeight() / 2f);
        if (view != mTerminalHost) view.setAlpha(mPose.alpha);
        if (posed == wasPosed) return;
        if (posed) {
            mPosedPages.add(view);
            view.setCameraDistance(HomePageTransition.CAMERA_DISTANCE_DP
                * getResources().getDisplayMetrics().density);
        } else {
            mPosedPages.remove(view);
        }
        syncPageLayer(view);
    }

    /** {@code view} parked flat at {@code slidePx}, as a page off screen always is. */
    private void parkFlat(@NonNull View view, float slidePx) {
        unpose(view);
        slideOf(view)[0] = slidePx;
        view.setTranslationX(slidePx);
    }

    /**
     * {@code view} loses any pose the transition gave it: full size bar a sink, unfaded, flat,
     * and off its layer unless the plank or the sink still wants one. Its translation is left.
     */
    private void unpose(@NonNull View view) {
        if (!mPosedPages.remove(view)) return;
        slideOf(view)[1] = 1f;
        float scale = view == mSinkPage ? PageSink.scale(mSink) : 1f;
        view.setScaleX(scale);
        view.setScaleY(scale);
        view.setRotationY(0f);
        view.setPivotX(view.getWidth() / 2f);
        view.setPivotY(view.getHeight() / 2f);
        if (view != mTerminalHost) view.setAlpha(1f);
        syncPageLayer(view);
    }

    @NonNull
    private float[] slideOf(@NonNull View view) {
        float[] slide = mSlides.get(view);
        if (slide == null) {
            slide = new float[] {view.getTranslationX(), 1f};
            mSlides.put(view, slide);
        }
        return slide;
    }

    /** The glass on {@code page} answers the transition's scale only, never the sink's. */
    @Override
    public float glassPoseScale(@NonNull View page) {
        return poseScale(page);
    }

    /** The scale the transition's pose gives {@code view}: 1 unless it is posed. */
    private float poseScale(@NonNull View view) {
        float[] slide = mSlides.get(view);
        return slide == null || !mPosedPages.contains(view) ? 1f : slide[1];
    }

    /**
     * Two pages sharing the screen under an effect that lays one over the other are drawn in that
     * order ({@link WallPageTransition#topSide}); every other frame keeps the children's order.
     */
    private void syncDrawingOrder(int width) {
        int low = -1;
        int high = -1;
        int side = WallPageTransition.topSide(mTransition);
        if (side != 0 && width > 0) {
            int first = -1;
            int second = -1;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                float[] slide = mSlides.get(child);
                if (slide == null || child.getVisibility() != VISIBLE
                    || !(Math.abs(slide[0]) < width)) continue;
                // Hidden behind the cover, the pane host is not one of the two sheets.
                if (child == mTerminalHost && mTerminalCoverShown) continue;
                if (first < 0) {
                    first = i;
                } else if (second < 0) {
                    second = i;
                } else {
                    first = -1;
                    break;
                }
            }
            if (first >= 0 && second >= 0) {
                float firstX = mSlides.get(getChildAt(first))[0];
                float secondX = mSlides.get(getChildAt(second))[0];
                // The child drawn first is to go on top: the two swap places in the drawing.
                if (side > 0 ? firstX > secondX : firstX < secondX) {
                    low = first;
                    high = second;
                }
            }
        }
        if (low == mSwapLow && high == mSwapHigh) return;
        mSwapLow = low;
        mSwapHigh = high;
        setChildrenDrawingOrderEnabled(low >= 0);
        invalidate();
    }

    @Override
    protected int getChildDrawingOrder(int childCount, int drawingPosition) {
        if (mSwapLow < 0 || mSwapHigh >= childCount) return drawingPosition;
        if (drawingPosition == mSwapLow) return mSwapHigh;
        if (drawingPosition == mSwapHigh) return mSwapLow;
        return drawingPosition;
    }

    /** The pages the transition poses now, for tests. */
    @NonNull
    List<View> posedPages() {
        return Collections.unmodifiableList(new ArrayList<>(mPosedPages));
    }

    // ---- Layout ----------------------------------------------------------------------------

    /**
     * The frame every page sits inside: the terminal page's margins, which the activity sets from
     * the surface editor's insets. A wall with no terminal page registered yet has no frame.
     */
    @NonNull
    private MarginLayoutParams pageMargins() {
        View terminal = mTerminalHost;
        ViewGroup.LayoutParams params = terminal == null ? null : terminal.getLayoutParams();
        if (params instanceof MarginLayoutParams) return (MarginLayoutParams) params;
        return new MarginLayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
    }

    /**
     * Air the terminal page keeps inside its own margins for the line drawn around it (the
     * terminal border's stroke and gap). The display window's card stands at the frame itself,
     * which is the shape model's opening, so it sits that much further out than the terminal's
     * content;
     * a Home page has no frame and stands at the wall's edge ({@link PaneWallPolicy#pageInsetPx}).
     */
    private int mTerminalFrameAirPx;

    /** See {@link #mTerminalFrameAirPx}; the frame the other pages stand at is the margins less it. */
    public void setTerminalFrameAirPx(int px) {
        int air = Math.max(0, px);
        if (air == mTerminalFrameAirPx) return;
        mTerminalFrameAirPx = air;
        requestLayout();
    }

    /**
     * The air a page keeps from the wall's edge on one side (PaneWallPolicy#pageInsetPx): the pane
     * host its margin, in front or not, so the terminal never resizes for the display window; the
     * display window's frame the opening (the margin less the terminal's own air); and a Home page
     * none, since it has no frame and its grid's rim is Home's Margin.
     */
    private int frameMarginPx(@NonNull View child, int marginPx, boolean side) {
        return PaneWallPolicy.pageInsetPx(pageKindOf(child), marginPx, mTerminalFrameAirPx, side,
            getResources().getDisplayMetrics().density);
    }

    /**
     * {@code child}'s frame margin at the top (PaneWallPolicy.pageTopFrameInsetPx): the Assistant's
     * card stands at the Terminal's top while the status row stands in the pages' frames.
     */
    private int frameTopMarginPx(@NonNull View child, int marginPx) {
        return PaneWallPolicy.pageTopFrameInsetPx(pageKindOf(child), marginPx, mTerminalFrameAirPx,
            getResources().getDisplayMetrics().density, mStatusRowPx > 0);
    }

    /** The room the pages' frames hold for the status row at their top; 0 when the strip stands. */
    private int mStatusRowPx;

    /**
     * The room the pages' frames hold for the status row (PaneRowPolicy.pageRoomPx): while there
     * is any, the Assistant's card stands at the Terminal's top ({@link #frameTopMarginPx}).
     * Compares first: a layout only on a change.
     */
    public void setStatusRowPx(int px) {
        int room = Math.max(0, px);
        if (room == mStatusRowPx) return;
        mStatusRowPx = room;
        requestLayout();
    }

    /**
     * What {@code child} stands as for its frame and its top: the pane host the terminal page
     * wherever it is parked, and anything else the page it is registered as (the display's frame
     * the Display page, which stands at the opening).
     */
    @Nullable
    private PageKind pageKindOf(@NonNull View child) {
        return child == mTerminalHost || child == mTerminalCover || isInnerNeighbour(child) ? PageKind.TERMINAL
            : pageOf(child);
    }

    /**
     * How far a Terminal page starts below the wall's top (PageTopInsets.terminalTopInsetPx):
     * the status bar's band while the canvas reaches up under the bar, so the terminal and the
     * display window keep their place on screen whichever way the canvas stands; a Home page
     * starts at {@link #mHomeTopInsetPx}. 0 while the canvas stands below the bar.
     */
    private int mTerminalTopInsetPx;

    /** See {@link #mTerminalTopInsetPx}. */
    public void setTerminalTopInsetPx(int px) {
        int inset = Math.max(0, px);
        if (inset == mTerminalTopInsetPx) return;
        mTerminalTopInsetPx = inset;
        requestLayout();
    }

    /**
     * How far a Home page starts below the wall's top (PageTopInsets.homeTopInsetPx): the band of
     * the bar Home wears along the top while the canvas reaches up under it, so Home starts below
     * its bar as a window's page does (#90), and its top border, where the status swipe starts,
     * is at the bar's foot. 0 for a Home without a bar along the top, and while the canvas stands
     * below the bar.
     */
    private int mHomeTopInsetPx;

    /** See {@link #mHomeTopInsetPx}. */
    public void setHomeTopInsetPx(int px) {
        int inset = Math.max(0, px);
        if (inset == mHomeTopInsetPx) return;
        mHomeTopInsetPx = inset;
        requestLayout();
    }

    /**
     * Whether the AI page starts where Home 1 does ({@link #mHomeTopInsetPx}): under Trmx, where
     * it is a page of Home under the same top row. Off, it starts at the Terminal's inset.
     */
    private boolean mAiPageFollowsHomeTop;

    /** See {@link #mAiPageFollowsHomeTop}. Compares first: a layout only on a change. */
    public void setAiPageFollowsHomeTop(boolean follows) {
        if (follows == mAiPageFollowsHomeTop) return;
        mAiPageFollowsHomeTop = follows;
        requestLayout();
    }

    /**
     * How far each kind of page ends above the wall's bottom: the room that page's own rest
     * leaves its content (PageRoom). 0 for a page never given one.
     */
    private final int[] mPageBottomInsetPx = new int[PageKind.values().length];

    /**
     * How far each page of {@code kind} ends above the wall's bottom (PageRoom: the room that
     * page's own rest leaves its content). Compared before it is set, so a pass that finds the
     * rest unchanged asks for no layout.
     */
    public void setPageBottomInsetPx(@NonNull PageKind kind, int px) {
        kind = kind.roomKind();
        int inset = Math.max(0, px);
        if (inset == mPageBottomInsetPx[kind.ordinal()]) return;
        mPageBottomInsetPx[kind.ordinal()] = inset;
        requestLayout();
    }

    /** How far every page ends in from the wall's left and right: beside the control bar's rail. */
    private int mPagesLeftInsetPx;
    private int mPagesRightInsetPx;

    /**
     * How far every page ends in from the wall's left and right sides (#427: beside the control
     * bar's rail in landscape; 0 otherwise). Compared before it is set.
     */
    public void setPagesSideInsetPx(int leftPx, int rightPx) {
        int left = Math.max(0, leftPx);
        int right = Math.max(0, rightPx);
        if (left == mPagesLeftInsetPx && right == mPagesRightInsetPx) return;
        mPagesLeftInsetPx = left;
        mPagesRightInsetPx = right;
        requestLayout();
    }

    /**
     * {@code kind}'s bottom inset as last set, read through its room ({@link PageKind#roomKind}:
     * a display window's is the Terminal's); 0 for a page never given one.
     */
    public int pageBottomInsetPx(@NonNull PageKind kind) {
        return mPageBottomInsetPx[kind.roomKind().ordinal()];
    }

    /**
     * The bottom inset each kind's page was last laid out at ({@link #pageBottomInsetPx} as the
     * last layout pass read it): a set inset lands a pass later, and what draws against the page
     * on the frames between reads where it stands, not where it is going. -1 before its first.
     */
    private final int[] mLaidOutBottomInsetPx = laidOutInsetsNone();

    private static int[] laidOutInsetsNone() {
        int[] insets = new int[PageKind.values().length];
        java.util.Arrays.fill(insets, -1);
        return insets;
    }

    /** {@code kind}'s page's bottom inset as last laid out; -1 before its first layout. */
    public int laidOutPageBottomInsetPx(@NonNull PageKind kind) {
        return mLaidOutBottomInsetPx[kind.roomKind().ordinal()];
    }

    /** How far {@code child} ends above the wall's bottom, beyond its frame. */
    private int pageBottomInsetPx(@NonNull View child) {
        // A live neighbour stands at the size the Terminal page does, so its shells never resize.
        PageKind kind = pageKindOf(child);
        return kind == null ? 0 : pageBottomInsetPx(kind);
    }

    /**
     * The status bar's bottom border above a window {@code page}, in the wall's coordinates: where
     * the page's frame starts. The frame's top margin is the opening's air from the bar
     * ({@code LiveChromeShape.terminalOpeningInsetPx}), measured from the bar's capsule under
     * Floating and from the bar itself under Docked, so its top is the bar's edge by construction;
     * the border swipe's air above the page ({@link #loadBorderZone}) starts at the same line.
     */
    float statusBorderY(@NonNull View page) {
        return getPaddingTop() + pageTopInsetPx(page);
    }

    /** Where {@code child} starts below the wall's top, beyond its frame (PageTopInsets). */
    private int pageTopInsetPx(@NonNull View child) {
        return PageTopInset.pageTopInsetPx(pageKindOf(child), mTerminalTopInsetPx,
            mHomeTopInsetPx, mAiPageFollowsHomeTop);
    }

    /** The page {@code child} is registered as, or null for a view that is no page. */
    @Nullable
    private PageKind pageOf(@NonNull View child) {
        for (Map.Entry<PageKind, View> entry : mPageViews.entrySet()) {
            if (entry.getValue() == child) return entry.getKey();
        }
        return null;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = MeasureSpec.getSize(heightMeasureSpec);
        setMeasuredDimension(width, height);
        MarginLayoutParams margins = pageMargins();
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            // A page parked off screen (INVISIBLE, see applyPagePositions) keeps its layout.
            if (!isLaidOutNow(child)) continue;
            int childWidth = MeasureSpec.makeMeasureSpec(Math.max(0, width - getPaddingLeft()
                - getPaddingRight() - mPagesLeftInsetPx - mPagesRightInsetPx
                - frameMarginPx(child, margins.leftMargin, true)
                - frameMarginPx(child, margins.rightMargin, true)), MeasureSpec.EXACTLY);
            int childHeight = MeasureSpec.makeMeasureSpec(Math.max(0, height - getPaddingTop()
                - getPaddingBottom() - pageTopInsetPx(child) - pageBottomInsetPx(child)
                - frameTopMarginPx(child, margins.topMargin)
                - frameMarginPx(child, margins.bottomMargin, false)), MeasureSpec.EXACTLY);
            child.measure(childWidth, childHeight);
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        // Positions first, so the pages this pass lays out are the ones on screen once the wall
        // has put them where the offset says. A slide cut short (the wall left the window
        // mid-way) leaves the pages displaced and the record ahead of them; the layout puts both
        // right and says so.
        if (isRestingOffPage()) settleImmediately();
        else applyPagePositions();
        MarginLayoutParams margins = pageMargins();
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (!isLaidOutNow(child)) continue;
            int left = getPaddingLeft() + mPagesLeftInsetPx + frameMarginPx(child, margins.leftMargin, true);
            int top = getPaddingTop() + pageTopInsetPx(child)
                + frameTopMarginPx(child, margins.topMargin);
            int right = Math.max(left, r - l - getPaddingRight() - mPagesRightInsetPx
                - frameMarginPx(child, margins.rightMargin, true));
            int bottom = Math.max(top, b - t - getPaddingBottom() - pageBottomInsetPx(child)
                - frameMarginPx(child, margins.bottomMargin, false));
            // A page that came on screen during this pass was not measured by it.
            if (child.getMeasuredWidth() != right - left || child.getMeasuredHeight() != bottom - top) {
                child.measure(MeasureSpec.makeMeasureSpec(right - left, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(bottom - top, MeasureSpec.EXACTLY));
            }
            // Recorded first: the page's own layout listeners read it as it lands.
            PageKind kind = pageKindOf(child);
            if (kind != null) mLaidOutBottomInsetPx[kind.roomKind().ordinal()] = pageBottomInsetPx(kind);
            child.layout(left, top, right, bottom);
        }
        publishBackExclusion();
    }

    /**
     * A display started or stopped: the Display page's borders change their reach
     * ({@link Listener#isDisplayRunning}), so the stretches left to the wall are published again.
     */
    public void refreshBorderReach() {
        publishBackExclusion();
    }

    /**
     * Asks the phone's back swipe to leave a stretch of each side border to the wall
     * ({@link #SIDE_BACK_EXCLUSION_DP}), centred along it, so a hold there can page. Only while
     * the wall can page at all and its gestures are on; otherwise the back swipe keeps the whole
     * edge. Every page sits the same Margin in, so the stretch does not move with the page.
     */
    private void publishBackExclusion() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return;
        Rect left = new Rect();
        Rect right = new Rect();
        // A Home page has no border to hold, so it leaves the back swipe its whole edge.
        if (mGesturesEnabled && mCells.size() > 1
                && (mListener == null || mListener.isBorderPagingEnabled(mCurrent))) {
            int stretch = Math.round(SIDE_BACK_EXCLUSION_DP
                * getResources().getDisplayMetrics().density);
            centredStretch(BorderDrag.Border.LEFT, stretch, left);
            centredStretch(BorderDrag.Border.RIGHT, stretch, right);
        }
        if (left.equals(mBackExclusionLeft) && right.equals(mBackExclusionRight)) return;
        mBackExclusionLeft.set(left);
        mBackExclusionRight.set(right);
        List<Rect> rects = new ArrayList<>(2);
        if (!left.isEmpty()) rects.add(left);
        if (!right.isEmpty()) rects.add(right);
        setSystemGestureExclusionRects(rects);
    }

    /** {@code side}'s border zone cut to {@code stretch} px about its middle, or empty. */
    private void centredStretch(@NonNull BorderDrag.Border side, int stretch, @NonNull Rect out) {
        if (!borderZone(side, out)) return;
        int half = Math.min(stretch, out.height()) / 2;
        int centre = out.centerY();
        out.top = centre - half;
        out.bottom = centre + half;
    }

    // The activity sets the terminal page's frame by writing margins into its layout params and
    // checks they *are* margin params first, so the wall has to hand out that kind — a plain
    // ViewGroup does not, and the pane host silently lost its side gap when it moved in here.

    @Override
    public LayoutParams generateLayoutParams(AttributeSet attrs) {
        return new MarginLayoutParams(getContext(), attrs);
    }

    @Override
    protected LayoutParams generateDefaultLayoutParams() {
        return new MarginLayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
    }

    @Override
    protected LayoutParams generateLayoutParams(LayoutParams params) {
        return params instanceof MarginLayoutParams ? new MarginLayoutParams((MarginLayoutParams) params)
            : new MarginLayoutParams(params);
    }

    @Override
    protected boolean checkLayoutParams(LayoutParams params) {
        return params instanceof MarginLayoutParams;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (isRestingOffPage()) settleImmediately();
        getViewTreeObserver().addOnPreDrawListener(mDockWatch);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        getViewTreeObserver().removeOnPreDrawListener(mDockWatch);
        mDrawnDockTop = Float.NaN;
        mSliding = false;
        stopSlide();
        // The slide stopped here never settles: its stand-off goes with it.
        clearJump();
        stopNudge();
        // A keyboard the finger or its settle was carrying lands where it was going.
        settleKeyboardRevealNow();
        settleStatusFoldNow();
        releaseBorderDrag();
        finishSink();
        releasePlank();
        releaseStills();
        mGrabber.reset();
        mStatusGrabber.reset();
        mGlow.reset();
        mGlowPage = null;
    }

    /** Live blur records what draws beneath a float's glass through this container. */
    @Override
    public void drawChildForBackdrop(@androidx.annotation.NonNull android.graphics.Canvas canvas,
                                     @androidx.annotation.NonNull android.view.View child) {
        drawChild(canvas, child, getDrawingTime());
    }
}
