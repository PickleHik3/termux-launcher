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
import com.termux.app.page.PageKind;
import com.termux.view.HoldTiming;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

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
        /**
         * The wall has committed to the cell of page {@code pageId}, of kind {@code page}
         * (ADR 0016); the slide may still be running.
         */
        default void onWallCellChanged(int pageId, @NonNull PageKind page) { }
        /**
         * The slide has stopped on the cell of page {@code pageId}, of kind {@code page}: the
         * moment a still there gives way to its kind's view.
         */
        default void onWallCellSettled(int pageId, @NonNull PageKind page) { }
        /**
         * A drag released past the row's last page ({@code steps} +1 at the right end) would have
         * paged on. True when the host takes the swipe (the wall then springs back).
         */
        default boolean onWallPastEnd(@NonNull PageKind page, int steps) { return false; }
        /** The wall moved: {@code offsetPx} is signed distance from the current page's rest. */
        default void onWallOffsetChanged(float offsetPx) { }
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
         * A page's plank tilt, sink or dim changed on a frame the slide ({@link
         * #onWallOffsetChanged}) does not report. Glass on the pages is aimed past their transforms
         * and re-aims here.
         */
        default void onPagePoseChanged() { }
        /**
         * Whether a border drag on {@code page} pages the wall. A Home page has no border: it
         * pages by a plain swipe anywhere, which its own view reads ({@link #beginPlainDrag}).
         * The keyboard swipe is asked separately.
         */
        default boolean isBorderPagingEnabled(@NonNull PageKind page) { return true; }
        /**
         * Whether a sideways swipe that starts at the screen point ({@code rawX}, {@code rawY})
         * inside {@code page} pages the wall as a slide off a border does ({@link BorderDrag}): the
         * content there gives the swipe away. Asked once as a finger lands inside the page, on a
         * wall that can page; it may look the point up in the views.
         */
        default boolean isBodySwipePaging(@NonNull PageKind page, float rawX, float rawY) {
            return false;
        }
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
    /** The card still of each page whose cell has needed one, by page id. */
    private final Map<Integer, PageCardView> mCards = new java.util.HashMap<>();
    /**
     * Each page's last picture, taken as its kind's view left it (ADR 0016 section 2), shown in
     * its still; half the wall's size. The bitmaps are this layout's to recycle.
     */
    private final PageStillPolicy.Pictures<android.graphics.Bitmap> mPictures =
        new PageStillPolicy.Pictures<>();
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
    /** The view parked behind the pages ({@link #setParkedHost}). */
    @Nullable private View mParkedHost;
    private boolean mReducedMotion;
    /** Uptime the wall last came to rest, for the grabbers' fade-in; -1 while it is off its rest. */
    private long mGrabberRestSinceMs;
    private boolean mGesturesEnabled = true;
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
     * page's {@code left, right, bottom}, and how far down the air below the page reached
     * ({@link BorderGlow#belowBand}).
     */
    private final float[] mGlowEdge = new float[3];
    private float mGlowAirBottom;
    /** Reused for the wall's place in its window, so a press allocates nothing. */
    private final int[] mWindowLocation = new int[2];
    /** Scratch for {@link #keyboardTopInWall}: the keyboard's place in the window. */
    private final int[] mKeyboardLocation = new int[2];
    /** A Home page's grabber at rest and the box its swipe starts in ({@link #loadHomeGrabber}). */
    private final float[] mHomePill = new float[4];
    private final float[] mHomeHit = new float[4];
    /** The keyboard's top the Home grabber was last drawn over, so one that moves redraws it. */
    private float mDrawnKeyboardTop = Float.NaN;
    /** Whether the last draw painted the grabber ({@link #watchGrabberShown}). */
    private boolean mDrawnGrabberShown;
    /**
     * Watches the grabber's switch and the keyboard under Home's grabber before each frame: the
     * keyboard swipe goes on and off with the keyboard (on Home it is on while a launcher keyboard
     * is up), and the keyboard moves by its own layout and translation, and the wall is told of
     * neither.
     */
    private final android.view.ViewTreeObserver.OnPreDrawListener mGrabberWatch = () -> {
        watchGrabberShown();
        watchKeyboardTop();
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
     * back to rest after the lift; null while none is.
     */
    @Nullable private View mSinkPage;
    /** How far {@link #mSinkPage} is down: 0 at rest, 1 fully sunk, a little past either mid-spring. */
    private float mSink;
    /** The held side border for the plank's press: -1 left, +1 right, 0 top or bottom. */
    private int mSinkSide;
    @Nullable private ValueAnimator mSinkSpring;
    /** The sunk page's layer paint; its colour filter is the dim, one cached filter per level. */
    private final Paint mSinkPaint = new Paint();
    private static final int SINK_DIM_STEPS = 16;
    @Nullable private LightingColorFilter[] mSinkDimFilters;
    private int mSinkDimLevel = -1;
    public PaneWallLayout(@NonNull Context context) {
        this(context, null);
    }

    public PaneWallLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setClipChildren(false);
        setClipToPadding(false);
        mGrabber = new BorderGrabber(this);
        mGlow = new BorderGlow(this);
    }

    public void setListener(@Nullable Listener listener) {
        mListener = listener;
    }

    public void setReducedMotion(boolean reduced) {
        mReducedMotion = reduced;
    }

    /**
     * Register the view that is one of the wall's places. Pass null to take a place away; the
     * view itself must already be a child of this layout.
     */
    public void setPageView(@NonNull PageKind page, @Nullable View view) {
        View previous = mPageViews.get(page);
        if (previous != null && previous != view) {
            if (previous == mSinkPage) finishSink();
            if (mTiltPages.contains(previous)) releasePlankPage(previous);
            if (previous == mWeightPage) mWeightPage = null;
            if (previous == mGlowPage) {
                mGlow.reset();
                mGlowPage = null;
            }
        }
        if (view == null) mPageViews.remove(page);
        else mPageViews.put(page, view);
        applyPagePositions();
    }

    /**
     * The terminal's own pane host, a child of this layout but no page of it: out of sight, at zero
     * alpha, and laid out at the frame its margins say. Those margins are the Margin every page
     * reads, and its size is the one a new Linux window opens at.
     */
    public void setParkedHost(@Nullable View host) {
        mParkedHost = host;
        applyPagePositions();
    }

    @Nullable
    public View parkedHost() {
        return mParkedHost;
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
        // Live again: its picture is stale from here on.
        storePicture(pageId, null);
        syncCards();
        applyPagePositions();
    }

    /**
     * The binding of {@code kind}'s view is about to move to page {@code nextPageId}: keep a
     * picture of the page it leaves, drawn from the view while it still shows that page (W5:
     * before the view turns, so the picture is never the arriving page's). Called before
     * anything turns the view. Half the wall's size.
     */
    public void takePicture(@NonNull PageKind kind, int nextPageId) {
        int leaving = PageStillPolicy.pictureOnRebind(boundPageId(kind), nextPageId);
        if (leaving < 0) return;
        View view = mPageViews.get(kind);
        if (view == null || getWidth() <= 0 || getHeight() <= 0) return;
        storePicture(leaving, drawPicture(view, getWidth(), getHeight()));
    }

    /**
     * Keep {@code picture} as page {@code pageId}'s, shown in its still while its kind's view is
     * bound elsewhere (null: none, it is live again). The one it replaces is recycled.
     */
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

    private void releasePicture(@Nullable android.graphics.Bitmap picture) {
        if (picture == null || picture.isRecycled()) return;
        picture.recycle();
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
        storePicture(pageId, null);
        syncCards();
        applyPagePositions();
    }

    /** Whether page {@code pageId}'s cell shows its kind's view, live, rather than a still. */
    public boolean isLive(int pageId) {
        PageKind kind = kindOf(pageId);
        return kind != null && boundPageId(kind) == pageId && mPageViews.get(kind) != null;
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
     * that left go with them. The bound cell of a kind whose view is not built yet shows nothing.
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
            PageCardView card = mCards.get(cell.pageId);
            if (card != null) {
                card.setName(cell.name);
                card.setPicture(mPictures.get(cell.pageId));
                continue;
            }
            if (bound) continue;
            card = new PageCardView(getContext(), cell.pageId, cell.kind, cell.name);
            card.setPicture(mPictures.get(cell.pageId));
            card.setVisibility(GONE);
            mCards.put(cell.pageId, card);
            // Under the kinds' views: a card is only ever seen beside them.
            addView(card, 0);
        }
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
     * The page the current one slides beside at {@link #offsetPx}: the one a far jump left, else
     * the next cell on the side the offset opens; {@link #NO_PAGE} past the row's end.
     */
    int slideNeighbourId() {
        int jumpFrom = jumpFromId();
        // Positive: the pages sit to the right, so what is coming in is on the left.
        return jumpFrom != NO_PAGE ? jumpFrom : neighbourId(mOffsetPx > 0f ? -1 : 1);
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

    /** True while the wall is at rest but not where its record says: a slide was cut short. */
    public boolean isRestingOffPage() {
        return !isMoving() && mOffsetPx != 0f;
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
        if (!enabled && mBorderDrag.isKeyboardSwipe()) mBorderDrag.abandon();
        if (!enabled) settleKeyboardRevealNow();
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
        // The wall is about to move: a keyboard still settling from a swipe lands first.
        settleKeyboardRevealNow();
        if (pageId == mCurrentId && mOffsetPx == 0f) return true;
        if (pageId != mCurrentId) {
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
            mDragging = true;
            mOverviewAsked = false;
            stopSlide();
            if (mJumpFromId != NO_PAGE) {
                clearJump();
                applyPagePositions();
            }
            if (plank) engagePlank(fingerX);
        } finally {
            Trace.endSection();
        }
    }

    /** Move the wall for a finger that has travelled {@code dxPx} since it went down. */
    public void dragTo(float dxPx) {
        if (!mDragging) return;
        Trace.beginSection("Wall.dragTo");
        try {
            int width = getWidth();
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
        int id = neighbourId(steps);
        if (id != NO_PAGE) goToCell(id, true, velocity);
    }

    /**
     * Pages the wall one step toward {@code steps} (-1 the previous page, +1 the next) as a flick
     * would, from the rest or from a border drag in progress: the border hold's page. False where
     * there is nothing on that side or the wall is not free.
     */
    boolean pageOnce(int steps) {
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
     * page and Overview may come now.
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

    /** Whether a drag {@code steps} away from the current page has a page to land on. */
    private boolean canStep(int steps) {
        return neighbourId(steps) != NO_PAGE;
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
     * ({@link #cancelChildGesture}), and every later event is read here and goes no further.
     *
     * <p>On any border outside the page's content — the air beyond the top and bottom edges, and
     * the air and clearance beside the left and right ones — a finger that sets off sideways before
     * the hold claims the wall by that move ({@link BorderDrag#slidePages}), and the drag begins
     * there as the hold's would ({@link #takeBorderDrag}). So does one on the page's content that
     * sets off clearly sideways, where the listener says the content gives the swipe away ({@link
     * Listener#isBodySwipePaging}): the child under it has had the DOWN and the moves inside the
     * slop, and is sent the cancel at the claim like any child under a border hold.
     *
     * <p>The keyboard swipe is claimed by the move rather than by the timer too: a
     * finger that sets off up or down from the bottom border, or from the box by its grabber a row
     * into the page, before the hold is the keyboard's ({@link BorderDrag#move}). Where the
     * listener can move the keyboard with it, the keyboard follows the finger and the lift
     * settles it ({@link KeyboardReveal}); elsewhere the lift
     * asks the listener to open or close it.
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
                BorderDrag.Claim claim = mBorderDrag.move(event.getX(), event.getY());
                if (claim == BorderDrag.Claim.KEYBOARD) {
                    claimKeyboardSwipe(event);
                    return true;
                }
                if (claim == BorderDrag.Claim.PAGING) {
                    // Slid sideways off a border outside the text: the wall's at once, no hold.
                    mHoldHandler.removeCallbacks(mHoldElapsed);
                    if (mBorderDrag.fromLastRow()) lightBottomGlow();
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
                if (mBorderDrag.secondPointer() == BorderDrag.Claim.ABANDONED) {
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
     * A clearly sideways start in the page's last row claimed the wall: no glow was lit at the
     * touch, since a tap there is the content's, so the bottom border lights now, full at once.
     */
    private void lightBottomGlow() {
        if (mGlow.isHeld()) return;
        aimGlow();
        mGlow.light(BorderDrag.Border.BOTTOM);
    }

    /** Whether the wall owns the finger: the page drag, or the keyboard swipe. */
    private boolean isBorderClaimed() {
        return mBorderDrag.isPaging() || mBorderDrag.isKeyboardSwipe();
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
     * keyboard swipe when the listener wants it, on a wall of one place too. Both live outside the
     * current page's content, in the air between its edges and the wall's and, on the sides, the
     * page's clearance ({@link #loadBorderZone}), so the page keeps every tap, long press and click
     * on its content. The keyboard swipe also starts near its grabber pill, a row into the page
     * ({@link BorderDrag.Zone#pill}): the child under the finger gets the press as it does wherever
     * a zone reaches in, and keeps it unless the finger sets off up or down before the hold.
     */
    private void armBorderDrag(@NonNull MotionEvent event) {
        releaseBorderDrag();
        if (!mGesturesEnabled) return;
        boolean canPage = mCells.size() > 1
            && (mListener == null || mListener.isBorderPagingEnabled(mCurrent));
        boolean keyboardSwipe = mListener != null && mListener.isBorderKeyboardSwipeEnabled();
        if (!canPage && !keyboardSwipe) return;
        if (!loadBorderZone(true)) return;
        // On the page's content, that is asked whether it gives a sideways swipe away.
        boolean bodySwipe = canPage && mListener != null
            && mBorderZone.holds(event.getX(), event.getY())
            && mListener.isBodySwipePaging(mCurrent, event.getRawX(), event.getRawY());
        boolean armed = mBorderDrag.down(event.getX(), event.getY(), mBorderZone,
            ViewConfiguration.get(getContext()).getScaledTouchSlop(), canPage, keyboardSwipe,
            topGestureLimit(), bodySwipe);
        if (!armed) return;
        mBorderDownX = event.getX();
        mBorderDownY = event.getY();
        long holdMs = HoldTiming.holdTimeoutMs();
        mHoldHandler.postDelayed(mHoldElapsed, holdMs);
        armPageHold(event.getX(), event.getY());
        // A press that could page lights its border at once: full where a slide pages at once,
        // and filling over the hold where only the hold does.
        if (mBorderDrag.holdPages()) {
            aimGlow();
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
     * the page sliding in beside it. The box by the grabber pill is centred where the pill is
     * drawn ({@link #grabberCentreX}).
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
            // The air above stops at the foot of the row along Home's top.
            .gaps(page.getLeft(), page.getTop() - pageTopInsetPx(page),
                getWidth() - page.getRight(), getHeight() - page.getBottom())
            .minBand(BorderDrag.MIN_BAND_DP * density)
            .sideReach(BorderDrag.SIDE_REACH_DP * density)
            .corner(CornerZones.paneSizePx(density))
            .pill(grabberCentreX(page, slide), BorderDrag.PILL_SWIPE_WIDTH_DP * density,
                BorderDrag.PILL_SWIPE_REACH_DP * density)
            .lastRow(BorderDrag.lastRowReachPx(getHeight() - page.getBottom(), density));
        // A Home page's grabber stands over the keyboard, and its swipe starts by it there.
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
     * ({@link BorderDrag#homeGrabber}): centred on the screen's width, and standing on the
     * keyboard's top edge where that is on screen.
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
            keyboardTopInWall(), density, mHomePill, mHomeHit);
        return true;
    }

    /**
     * The top of the docked keyboard's container on screen, in the wall's coordinates; NaN where
     * there is none on screen.
     */
    private float keyboardTopInWall() {
        View root = getRootView();
        if (root == null || root == this) return Float.NaN;
        View keyboard = root.findViewById(com.termux.R.id.docked_keyboard_host);
        if (!isOnScreen(keyboard)) return Float.NaN;
        keyboard.getLocationInWindow(mKeyboardLocation);
        getLocationInWindow(mWindowLocation);
        return mKeyboardLocation[1] - mWindowLocation[1];
    }

    private static boolean isOnScreen(@Nullable View view) {
        return view != null && view.isShown() && view.getHeight() > 0;
    }

    /**
     * Before a frame: a grabber switched on or off since the last draw redraws the wall. Without it
     * a pill drawn while the drawer's search keyboard was up stayed over Home after the drawer
     * closed, until something else redrew the wall.
     */
    private void watchGrabberShown() {
        if (isGrabberShown() != mDrawnGrabberShown) invalidate();
    }

    /** Before a frame: a keyboard that moved under Home's grabber redraws it. */
    private void watchKeyboardTop() {
        if (!isGrabberShown()) return;
        View home = mPageViews.get(PageKind.HOME);
        if (home == null || home.getVisibility() != VISIBLE) return;
        float top = keyboardTopInWall();
        if (Float.compare(top, mDrawnKeyboardTop) == 0) return;
        mDrawnKeyboardTop = top;
        invalidate();
    }

    /**
     * Where the grabber pill of {@code page} is centred sideways, in the wall's coordinates: the
     * page's middle, carried by {@code slide} and scaled with the page about its pivot. One answer
     * for the drawn pill and the box a swipe starts in, so the two never part.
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
     * border can reach up into the strip, and a press there is never the wall's.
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
     * A finger down on a side border starts the border hold ({@link BorderHold}) when there is a
     * page on that side: it pages the row once after {@link BorderHold#HOLD_MS} and shows its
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
        // The claim made the finger the wall's, not a swipe's: the grabber goes back to rest.
        mGrabber.setPressed(false, 0f, mReducedMotion);
        mBorderVelocity = VelocityTracker.obtain();
        // The glow is full from here until the drag ends.
        syncBorderGlow();
        // A swipe on the page's own body is a Home page's plain swipe: no weight on the page, so
        // it leaves and arrives as Home's pages do.
        boolean weighs = !mBorderDrag.bodySlides();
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
     * none, and the content's own hold would fire into the gap. Down the wall's own dispatch, so the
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

    /**
     * A finger in the keyboard swipe's zone — the bottom border or the box by its pill, pending
     * there or holding the swipe — lights the grabber and draws it a little way along; anything
     * else puts it back at rest.
     */
    private void syncGrabberPress(@NonNull MotionEvent event) {
        boolean pressed = mBorderDrag.isKeyboardSwipe()
            || (mBorderDrag.claim() == BorderDrag.Claim.PENDING && mBorderDrag.isKeyboardEligible());
        float dy = pressed && mBorderDrag.isKeyboardSwipe() ? event.getY() - mBorderDownY : 0f;
        mGrabber.setPressed(pressed && isGrabberShown(), dy, mReducedMotion);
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

    /** Re-read the grabber's and the glow's accent, after a theme or scheme change. */
    public void refreshGrabberColor() {
        mGrabber.refreshColor();
        mGlow.refreshColor();
    }

    // ---- The hold's glow ---------------------------------------------------------------------

    /**
     * Aims the glow at the page in front for a press: its size then, which the glow stays inside,
     * and the air below it, down to the wall's own bottom edge.
     */
    private void aimGlow() {
        View page = mPageViews.get(mCurrent);
        mGlowPage = page;
        mGlowPageWidth = page == null ? 0 : page.getWidth();
        mGlowPageHeight = page == null ? 0 : page.getHeight();
        mGlowAirBottom = page == null ? 0f : getHeight() - page.getTop();
    }

    /**
     * The glow follows the press it was lit for ({@link BorderGlow}): full once the wall claims
     * the finger, and fading out once the press is given up, handed to the keyboard's grabber, or
     * the drag ends — whatever made the finger anything but a pending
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
        float visibility = PaneWallPolicy.pageOutlineAlpha(page.getTranslationX(), getWidth());
        // Drawn in the page's own space, through the page's whole transform: its slide, its sink
        // and the plank's tilt (rotationY under a camera), so the glow stays on the edge the
        // page actually shows rather than where that edge would be flat.
        int save = canvas.save();
        canvas.translate(page.getLeft(), page.getTop());
        canvas.concat(page.getMatrix());
        // The bottom border's lies in the air below the page, which ends where it ended at the
        // press or higher, should the keyboard have come up since.
        mGlow.drawBelow(canvas, 0f, 0f, BorderGlow.heldExtent(mGlowPageWidth, page.getWidth()),
            BorderGlow.heldExtent(mGlowPageHeight, page.getHeight()), 0f, mGlowPageWidth,
            mGlowPageHeight, BorderGlow.heldExtent(mGlowAirBottom, getHeight() - page.getTop()), 1f,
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

    /**
     * The pages first, then the glow of a hold along the border it is on, then the grabber over
     * the bottom border of the page at rest, scaled with a sunk page about its centre, so it stays
     * on the edge it marks.
     */
    @Override
    protected void dispatchDraw(android.graphics.Canvas canvas) {
        super.dispatchDraw(canvas);
        mGrabberDrawnOffsetPx = mOffsetPx;
        mGrabberDrawnSink = mSink;
        mDrawnGrabberShown = isGrabberShown();
        drawDecor(canvas);
    }

    /** Live blur's page layer: the glow and the grabber, as {@link #dispatchDraw} draws them now. */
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

    /** Everything the wall draws over its pages: the border glow, then the grabber. */
    private void drawDecor(@NonNull android.graphics.Canvas canvas) {
        drawBorderGlow(canvas);
        drawPageHoldGlyph(canvas);
        if (!isGrabberShown()) return;
        // The pill hides while the wall is off its rest and fades in once, by time, from the first
        // frame drawn at rest: derived from the wall's own state each draw, so a cancelled
        // transition cannot leave it hidden.
        long now = SystemClock.uptimeMillis();
        boolean atRest = !isMoving() && mOffsetPx == 0f;
        if (!atRest) mGrabberRestSinceMs = -1L;
        else if (mGrabberRestSinceMs < 0L) mGrabberRestSinceMs = now;
        long sinceLand = atRest ? now - mGrabberRestSinceMs : 0L;
        float landed = BorderGrabber.landedVisibility(atRest, sinceLand, mReducedMotion,
            mGrabber.isPressed());
        if (atRest && sinceLand < BorderGrabber.LANDING_FADE_MS && !mReducedMotion) {
            postInvalidateOnAnimation();
        }
        for (PageKind place : mKinds) {
            View page = mPageViews.get(place);
            if (page == null || page.getVisibility() != VISIBLE || page.getWidth() <= 0) continue;
            if (!(Math.abs(page.getTranslationX()) < 0.5f)) continue;
            if (place == PageKind.HOME && loadHomeGrabber(page)) {
                // Home's stands over the keyboard, centred on the screen, and slides with its page.
                mGrabber.drawHome(canvas, mHomePill[0], mHomePill[1], mHomePill[2],
                    mHomePill[3], page.getTranslationX(), landed);
            } else {
                float pivotY = page.getTop() + page.getTranslationY() + page.getPivotY();
                float bottomY = pivotY + (page.getHeight() - page.getPivotY()) * page.getScaleY();
                mGrabber.draw(canvas, grabberCentreX(page, page.getTranslationX()), bottomY,
                    page.getScaleY(), landed);
            }
        }
    }

    /**
     * The grabber and the glow follow their page: a frame that moved the wall or sank the page
     * redraws them.
     */
    private void invalidateGrabberIfMoved() {
        if (!isGrabberShown() && !mGlow.isShowing()) return;
        if (mOffsetPx == mGrabberDrawnOffsetPx && mSink == mGrabberDrawnSink) return;
        invalidate();
    }

    private void releaseBorderDrag() {
        mHoldHandler.removeCallbacks(mHoldElapsed);
        endPageHold();
        mBorderDrag.reset();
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
     * flat — the page arriving tips with the page leaving, toward the same finger. Each tipping page
     * is on a hardware layer for the length of the motion, so a screen of glyphs and glass is drawn flat
     * once per change and the tilt is a textured quad per frame rather than every glyph
     * re-rendered under a perspective matrix.
     */
    private void engagePlank(float fingerX) {
        if (mReducedMotion || getWidth() <= 0 || mListener == null) return;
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
     * A hardware layer while the page tips or is dimmed, carrying the dim as its paint; none
     * otherwise. Only ever called for a page the plank or the sink has touched.
     */
    private void syncPageLayer(@NonNull View page) {
        boolean dimmed = page == mSinkPage;
        if (dimmed || mTiltPages.contains(page)) {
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
     * ({@link PageSink}) — smaller about its centre, and dimmer — and, where the plank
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
            mSinkDimLevel = -1;
            page.setPivotX(page.getWidth() / 2f);
            page.setPivotY(page.getHeight() / 2f);
            syncPageLayer(page);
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
        page.setScaleX(scale);
        page.setScaleY(scale);
        applySinkDim(page, sink);
        if (mTiltPages.contains(page)) applyPlanks();
        invalidateGrabberIfMoved();
        if (mListener != null) mListener.onPagePoseChanged();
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
        mSinkPage = null;
        mSink = 0f;
        mSinkSide = 0;
        mSinkDimLevel = -1;
        mSinkPaint.setColorFilter(null);
        page.setScaleX(1f);
        page.setScaleY(1f);
        // The press lies down with the sink; the travel's own tip stays where the wall is.
        if (mTiltPages.contains(page)) applyPlanks();
        syncPageLayer(page);
        invalidateGrabberIfMoved();
        if (mListener != null) mListener.onPagePoseChanged();
        if (!isMoving()) releasePlank();
    }

    /**
     * The brightness, of 255 per channel, the sink's dim leaves {@code page}: 255 unless it is the
     * sunk page and its layer is dimming it. Glass on the page undoes the dim on the wallpaper it
     * shows ({@code GlassFilters#undimmed}): the wallpaper behind a sinking page does not darken.
     */
    public int keptBrightness(@NonNull View page) {
        if (page != mSinkPage || mSinkDimLevel <= 0) return 0xFF;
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
        // The grabber fades in from the first frame drawn at rest: make sure one follows a landing
        // whose last offset frame was already drawn (also the fail-safe for a cancelled slide).
        if (isGrabberShown()) invalidate();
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
            clearJump();
            applyPagePositions();
            // A page still springing up keeps its plank until it lands (finishSink), so its
            // press lies down with the spring rather than snapping flat here.
            if (mSinkPage == null) releasePlank();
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
     * never re-laid-out, and a page that is completely off screen stops drawing, mid-slide too.
     */
    private void applyPagePositions() {
        int width = getWidth();
        View host = mParkedHost;
        if (host != null) {
            host.setTranslationX(2f * Math.max(1, width));
            host.setAlpha(0f);
        }
        int current = indexOfCell(mCurrentId);
        for (Map.Entry<PageKind, View> entry : mPageViews.entrySet()) {
            // Each kind's view stands at the cell of the page it is bound to.
            int at = indexOfCell(boundPageId(entry.getKey()));
            if (at < 0) entry.getValue().setVisibility(GONE);
            else placePage(entry.getValue(), cellPosition(at, current), width);
        }
        // Every other cell shows its card still.
        for (PageCardView card : mCards.values()) {
            int at = indexOfCell(card.pageId());
            if (at < 0 || boundPageId(card.kind()) == card.pageId()) card.setVisibility(GONE);
            else placePage(card, cellPosition(at, current), width);
        }
        // The planks' angles are a function of where the pages stand, so the drag, the spring
        // back and the carry-out all read the same number and they are flat wherever they rest —
        // plus the held side's press, while the page is sunk. After every page has moved, since
        // each leans toward the weight on the page the finger held.
        applyPlanks();
        invalidateGrabberIfMoved();
        if (mListener != null) mListener.onWallOffsetChanged(mOffsetPx);
    }

    /** One page's view at its cell, {@code position} widths from the current: drawn while on screen. */
    private void placePage(@NonNull View view, int position, int width) {
        float x = position == HIDDEN ? 2f * Math.max(1, width) : position * (float) width + mOffsetPx;
        view.setTranslationX(x);
        boolean onScreen = width <= 0 || Math.abs(x) < width;
        boolean wasOnScreen = view.getVisibility() == VISIBLE;
        view.setVisibility(onScreen ? VISIBLE : INVISIBLE);
        // A page coming back was skipped by every layout pass while it was parked, so the frame may
        // have moved under it: it is laid out again before it is drawn. Inside a layout pass,
        // onLayout lays it out itself once the positions are set.
        if (onScreen && !wasOnScreen && !isInLayout()) view.requestLayout();
    }

    /** The wall gives its pages no scale of their own: the sink's is not the glass's to answer. */
    @Override
    public float glassPoseScale(@NonNull View page) {
        return 1f;
    }

    // ---- Layout ----------------------------------------------------------------------------

    /**
     * The frame every page sits inside: the parked host's margins, which the activity sets from
     * the surface editor's insets. A wall with no host yet has no frame.
     */
    @NonNull
    private MarginLayoutParams pageMargins() {
        View host = mParkedHost;
        ViewGroup.LayoutParams params = host == null ? null : host.getLayoutParams();
        if (params instanceof MarginLayoutParams) return (MarginLayoutParams) params;
        return new MarginLayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
    }

    /** The air {@code child} keeps from the wall's edge on one side ({@link PaneWallPolicy#pageInsetPx}). */
    private int frameMarginPx(@NonNull View child, int marginPx, boolean side) {
        return PaneWallPolicy.pageInsetPx(pageKindOf(child), marginPx, side,
            getResources().getDisplayMetrics().density);
    }

    /** What {@code child} is laid out as: the page it is registered as, the parked host the Terminal. */
    @Nullable
    private PageKind pageKindOf(@NonNull View child) {
        return child == mParkedHost ? PageKind.TERMINAL : pageOf(child);
    }

    /**
     * How far a page of Home starts below the wall's top: the band of the row that stands along
     * Home's top ({@code ControlBarPlacement.homeTopInsetPx}); 0 while none does.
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
     * {@code kind}'s bottom inset as last set, read through its room ({@link PageKind#roomKind});
     * 0 for a page never given one.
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
        PageKind kind = pageKindOf(child);
        return kind == null ? 0 : pageBottomInsetPx(kind);
    }

    /**
     * Where {@code child} starts below the wall's top, beyond its frame: a page of Home, the AI
     * page among them, below the row that stands along Home's top.
     */
    private int pageTopInsetPx(@NonNull View child) {
        PageKind page = pageKindOf(child);
        return page == PageKind.HOME || page == PageKind.ASSISTANT ? mHomeTopInsetPx : 0;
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
            if (child.getVisibility() != VISIBLE) continue;
            int childWidth = MeasureSpec.makeMeasureSpec(Math.max(0, width - getPaddingLeft()
                - getPaddingRight() - mPagesLeftInsetPx - mPagesRightInsetPx
                - frameMarginPx(child, margins.leftMargin, true)
                - frameMarginPx(child, margins.rightMargin, true)), MeasureSpec.EXACTLY);
            int childHeight = MeasureSpec.makeMeasureSpec(Math.max(0, height - getPaddingTop()
                - getPaddingBottom() - pageTopInsetPx(child) - pageBottomInsetPx(child)
                - frameMarginPx(child, margins.topMargin, false)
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
            if (child.getVisibility() != VISIBLE) continue;
            int left = getPaddingLeft() + mPagesLeftInsetPx + frameMarginPx(child, margins.leftMargin, true);
            int top = getPaddingTop() + pageTopInsetPx(child)
                + frameMarginPx(child, margins.topMargin, false);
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
        getViewTreeObserver().addOnPreDrawListener(mGrabberWatch);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        getViewTreeObserver().removeOnPreDrawListener(mGrabberWatch);
        mDrawnKeyboardTop = Float.NaN;
        mSliding = false;
        stopSlide();
        // The slide stopped here never settles: its stand-off goes with it.
        clearJump();
        // A keyboard the finger or its settle was carrying lands where it was going.
        settleKeyboardRevealNow();
        releaseBorderDrag();
        finishSink();
        releasePlank();
        mGrabber.reset();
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
