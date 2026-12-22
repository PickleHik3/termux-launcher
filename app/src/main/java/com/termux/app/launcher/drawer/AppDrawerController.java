package com.termux.app.launcher.drawer;

import android.content.Context;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Rect;
import android.provider.Settings;
import android.view.Choreographer;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.content.ContextCompat;

import com.google.android.material.color.MaterialColors;

import com.termux.R;
import com.termux.app.Spring;
import com.termux.app.SuggestionBarView;
import com.termux.app.dock.DockLayout;
import com.termux.app.fragments.settings.termux.CategorySortNow;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.data.LauncherCategoryPendingApps;
import com.termux.app.launcher.data.LauncherCategoryReviewStore;
import com.termux.app.launcher.data.LauncherCategorySortService;
import com.termux.app.notice.AppNotice;
import com.termux.app.launcher.drawer.AppDrawerTransitionGeometry.Frame;
import com.termux.app.terminal.ClipboardText;
import com.termux.app.terminal.inappkeyboard.InAppKeyboardPaletteFactory;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants;

/**
 * Owner of the app drawer plane: its state, its motion, and every transform the transition applies
 * to the dock and the accessory bands underneath it.
 *
 * <p>Deliberately shaped like {@code TerminalCommandPaletteController} — one {@link Spring}
 * channel ticked on a {@link Choreographer} callback, one {@code applyFrame} that is the single
 * writer of every animated property, views bound lazily on first use and left {@code INVISIBLE}
 * rather than {@code GONE} so the host stays measured and the glass picture can gate its own
 * work on {@code isShown()}.
 *
 * <p><b>The transition is one number.</b> {@code p ∈ [0,1]}, 0 = dock, 1 = full drawer. Under a
 * finger {@code p} is the raw travelled fraction with no easing at all, so the plane tracks 1:1;
 * only the release is animated. Everything else — the plane rectangle, the corner radius, the glass
 * cross-fade, the dock's lift, the row fades, the accessory bands — is a pure function of {@code p}
 * evaluated in {@link #applyFrame}. Nothing else may write those properties while the drawer is
 * engaged.
 *
 * <p><b>The invisible handoff.</b> At {@code p == 0} the plane rectangle <em>is</em> the dock glass
 * rect: same bounds from {@code accessory_surface_host}, and the same corner radius and horizontal
 * inset the dock itself is laid out with, both read off the one {@link DockLayout} the activity
 * resolves through {@link Host#dockLayout()}. The first tenth of the transition is then a
 * cross-fade between two identical rectangles, which is what makes the drawer look like the dock
 * growing rather than a sheet appearing over it. Any change that lets the seed rect drift from the
 * dock rect breaks that, visibly.
 *
 * <p><b>Nothing is measured per frame.</b> While the drawer is engaged the accessory stack's layout
 * is frozen ({@code setTerminalToolbarHeight} and {@code applyAccessoryGeometryIfNeeded} early-return
 * and set a pending flag), because that path runs the flush-padding solver and a terminal resize —
 * a SIGWINCH per frame. The band rectangles and the dock↔keyboard gap are captured once, at drag
 * begin, and fed back to {@link AppDrawerAccessoryChoreography} unchanged on every frame;
 * re-measuring them is what reopens the accessory feedback loop. The freeze is replayed on close,
 * from a {@code finally}, so a throw can never leave the dock deaf to style changes.
 *
 * <h2>Public API</h2>
 *
 * <p>Step 6 ({@code SuggestionBarView} arbitration) drives the opening drag through:
 *
 * <ul>
 *   <li>{@link #beginDrag(float, AppDrawerGestureArbiter.Pull, AppDrawerPullGeometry.Seed)} — the
 *       row's arbiter latched {@code DRAWER_DRAG}; pass the {@code ACTION_DOWN} point projected
 *       onto the pull's axis, the pull itself and the rectangle the plane grows out of. Captures
 *       geometry and takes ownership of the stack.
 *   <li>{@link #updateDrag(float)} — every {@code ACTION_MOVE}, the same projected coordinate.
 *   <li>{@link #endDrag(float)} — {@code ACTION_UP}, with the release velocity in px/s, positive
 *       along the pull. Applies {@link AppDrawerCommitPolicy} and springs to the outcome.
 *   <li>{@link #cancelDrag()} — {@code ACTION_CANCEL}: springs back to where the drag started.
 * </ul>
 *
 * <p>and reads state through {@link #isOpen()} / {@link #isEngaged()}. {@link #close(boolean)}
 * (back press, palette summon) and {@link #closeImmediate()} (lifecycle, HOME) put it away.
 * {@link #setDockChoreographyTarget} registers the dock's own choreography sink — Step 6 implements
 * {@link AppDrawerDockChoreographyTarget#setDrawerTransitionProgress(float)} on
 * {@code SuggestionBarView} to stagger the pinned icons out; until then the controller no-ops
 * safely with no target set.
 */
public final class AppDrawerController implements Choreographer.FrameCallback,
    AppDrawerPlaneView.Callbacks, AppDrawerContentView.Callbacks,
    AppDrawerSearchController.Host {

    /** What the plane needs from the activity: its views, its prefs, the dock it grows out of. */
    public interface Host {
        @NonNull Context context();

        @Nullable <T extends View> T findView(int viewId);

        @Nullable TermuxAppSharedPreferences preferences();

        /**
         * The band at the screen's bottom the drawer's host reaches through, under the gesture
         * pill ({@link com.termux.app.place.BottomInsets#sheetsBandPx}); 0 while the system
         * keyboard is up.
         */
        int sheetsBandPx();

        /** The half of the wall the drawer opens over: Home's or the Terminal's look. */
        int restingPage();

        /** The one dock-geometry snapshot the seed rect, radius and inset all come off. */
        @NonNull DockLayout dockLayout();

        /** The launcher row the grid borrows icons, tint and launch ladder from; null before built. */
        @Nullable SuggestionBarView suggestionBar();

        /**
         * The plane has settled open, or has finished closing and been torn down.
         *
         * @param userDriven whether the finger did it. A close the launcher performed on its own —
         *     HOME, {@code onStop}, a rotation, a preference reload — reaches here exactly like a
         *     swipe does, and a listener that cannot tell them apart reads the user's trip to the
         *     home screen as a gesture they never made.
         */
        default void onDrawerOpenSettled(boolean open, boolean userDriven) {}

        /** A name field in a drawer dialog is about to ask for the system keyboard. */
        default void onSystemImeRequested() {}

        /**
         * The card's own glass for the section switch's refracting slab, held (its blur frame
         * asked for) while {@code wanted}; null where there is none. Released with {@code false}.
         */
        @Nullable
        default com.termux.app.chrome.DrawerCardGlassStyle drawerSwitchGlass(boolean wanted) {
            return null;
        }

        /**
         * The search capsule's Live picture for {@code slab} at {@code blurDp}: the slab registers
         * as the glass service's drawer search surface, wanting Live; null while another kind is
         * granted (the slab then draws the wallpaper frame). {@code redress} runs when that moves.
         */
        @Nullable
        default com.termux.app.chrome.LivePicture drawerSearchGlassWear(@NonNull View slab,
                int blurDp, @Nullable Runnable redress) {
            return null;
        }

        /** The capsule's slab gave its glass back: its registry entry and picture are let go. */
        default void drawerSearchGlassDrop(@NonNull View slab) {}

        /** The card's own blur radius in dp, the capsule's blur; zero where there is none. */
        default int drawerSearchGlassBlurDp() {
            return 0;
        }

        /** The style a terminal pane's corner tab is dressed with; null where the app has none. */
        @Nullable
        default com.termux.app.terminal.PaneSurfaceStyle drawerTabStyle() {
            return null;
        }

        /** The border a terminal pane paints around its corner tab, in px. */
        default float drawerTabBorderPx() {
            return 0f;
        }

        /** Wallpaper frost for the plane's glass; true when the live blur should rest. */
        boolean applyWallpaperFrost(@NonNull ImageView frost);

        /**
         * Home's grid, folders, widgets and page dots, faded by alpha alone while the plane covers
         * them; 1 whenever the drawer is not engaged. See {@link AppDrawerHomeCoverPolicy}.
         */
        default void setHomeContentAlpha(float alpha) {}

        /**
         * The gap the terminal pane leaves above the keyboard on the Terminal, in px: the plane
         * ends this far above the built-in keyboard the search raised. Negative keeps the gap
         * measured at the pull. See {@link AppDrawerKeyboardSeparation}.
         */
        default float searchKeyboardGapPx() {
            return -1f;
        }

        /**
         * The terminal pane's corner radius, in px: the Docked plane's bottom corners above the
         * built-in keyboard. Negative keeps the drawer's own radius.
         */
        default float searchKeyboardCornerRadiusPx() {
            return -1f;
        }

        /**
         * Margin, in px: the air Docked's drawer card leaves at the screen's sides and top and above
         * the built-in keyboard. Negative means none. See {@link AppDrawerKeyboardSeparation}.
         */
        default float searchKeyboardMarginPx() {
            return -1f;
        }

        /**
         * Under Trmx, the sheet's side gap ({@link SheetSideGap}: Margin, never less than the
         * Dock's air), px; negative means none, and the sides keep {@link #searchKeyboardMarginPx}
         * (Docked) or the dock's inset (the rounded style).
         */
        default float sheetSideGapPx() {
            return -1f;
        }

        /**
         * Whether the built-in keyboard is up. It stands laid out while it is down, below the
         * screen and clipped by the stack's one writer, so its view being laid out says nothing:
         * a keyboard that is down has no band for the drawer to choreograph.
         */
        default boolean inAppKeyboardShown() {
            return true;
        }

        /**
         * The built-in keyboard card's corner radius, in px, for the hole the scrim cuts around
         * it: a Floating card's, or the top corners of Docked's slice; 0 for a square card.
         */
        default float inAppKeyboardCardRadiusPx() {
            return 0f;
        }

        /**
         * The drawer's glass handoff, once per frame of its motion: 0 shut, 1 once the plane's own
         * glass has taken over (the dock's glass is gone by then), and the drawer's progress (which
         * sets its dim). The built-in keyboard under an open drawer wears the sheet's glass and dim
         * at this fraction ({@code KeyboardSheetLook}); it asks no animator of its own.
         */
        default void onDrawerSheetFraction(float fraction, float progress) {}

        /**
         * The drawer's glass changed kind while open (Live granted or lost, a memory trim): what
         * the keyboard under it wears follows ({@link #drawerPictureCarriesDim}).
         */
        default void onDrawerGlassKindChanged() {}

        /** Re-applies the accessory geometry the engaged plane suppressed. Runs from a finally. */
        void flushPendingAccessoryGeometry();

        /**
         * The built-in keyboard came up under the engaged plane: lay the accessory stack out for it
         * once, through the freeze. The stack is held at the height it had at the pull, and a
         * keyboard raised inside it is measured against that height and cut off at the bottom.
         * One pass, at the decision; everything after it stays frozen until the close.
         */
        void layOutAccessoryStackForRaisedKeyboard();

        /**
         * Lands a keyboard move or swipe still under way, before the drawer measures the stack and
         * takes it over: its geometry is captured at rest, and nothing else writes the stack's
         * translation once the drawer owns it.
         */
        default void settleKeyboardMotion() {}

        /** Claims (or releases) the in-app keyboard's single interceptor slot for the search. */
        void setInterceptorActive(boolean active);

        /** The search asked for a system IME while the terminal keeps focus. */
        void requestSearchKeyboard();
        /** Dismiss the system IME: the drawer is taking the screen and must not open under it. */
        void hideSystemKeyboard();
        /** The drawer is gone; an IME it dismissed on the way in comes back. */
        void restoreSystemKeyboard();

        /**
         * The list was scrolled with the system keyboard up for the search: it goes, and is not
         * brought back on close (a pill tap asks for it again).
         */
        default void dismissSearchSystemKeyboard() {}

        /**
         * Whether the close will put the built-in keyboard down: the search raised it, the user
         * has not claimed it since, and it is still up. See {@link AppDrawerKeyboardLowering}.
         */
        default boolean drawerCloseLowersKeyboard() { return false; }

        /**
         * The built-in keyboard was scrolled (or dragged) away from under the open drawer: the
         * drawer only slid it out of sight. Under the control bar the keyboard goes down for real
         * here, so the bar and the drawer's own band take the room back and a close does not bring
         * it up again (pong, 11-28). Told once the slide has carried it all
         * the way out (or the drawer closes first), never while it is still on screen.
         */
        default void keyboardScrolledAway() {}

        /**
         * The built-in keyboard put down by hand (Back, its hide key) has slid all the way out from
         * under the open drawer ({@link AppDrawerController#putKeyboardDownByHand}): it goes down
         * for real now, with or without the control bar. Told once, or with the close if that
         * comes first.
         */
        default void keyboardPutDownByHand() {}

        /**
         * Whether a scroll down the list puts the built-in keyboard down even when it was up before
         * the drawer opened (which the drawer otherwise leaves where it is): under the control bar
         * the scroll puts it down, Docked and Floating alike (pong, 11-28).
         */
        default boolean scrollPutsKeyboardDown() { return false; }

        /**
         * How far this frame slides the built-in keyboard's band down from where it stands up
         * ({@link AppDrawerKeyboardSeparation#keyboardSlidePx}; 0 at its top, all of it at reveal
         * 0), -1 while it moves none (no band, a keyboard that stays, the system keyboard); told
         * so what rides on the keyboard (the control bar) moves on the same frame.
         */
        default void keyboardBandSlid(float slidePx) {}

        /**
         * The Android-keyboard search: the drawer's own text field takes focus from the terminal and
         * the system keyboard is shown for it. The built-in keyboard, if enabled, yields without
         * moving — the plane covers it and the accessory stack must not relayout under an open plane.
         */
        void beginTextFieldSearch(@NonNull EditText field);

        /** The search is over: focus returns to the terminal and the keyboard the field showed goes. */
        void endTextFieldSearch(@NonNull EditText field);

        /** The app-drawer settings page, where categorization is run. */
        void openAppDrawerSettings();

        /**
         * Home, for an app picked up in the drawer to be carried to (it closes the drawer and
         * takes the drag over); null where there is no Home, and the drawer's own drag runs.
         */
        @Nullable default com.termux.app.launcher.widget.HomeAppDrop.Target homeAppDropTarget() {
            return null;
        }
    }

    /**
     * The dock's half of the choreography. Implemented by {@code SuggestionBarView} in Step 6: the
     * controller owns the plane and the bands, the dock owns its own children (the pinned-icon
     * stagger), and this is the only line between them.
     */
    public interface AppDrawerDockChoreographyTarget {

        /** @param progress 0 = dock, 1 = full drawer */
        void setDrawerTransitionProgress(float progress);
    }

    /**
     * Critically damped ({@code 2·√420 ≈ 41}), settling in about 260ms — the same arrival the top
     * status bar's collapse uses, and stiff enough that a committed drawer is there before the
     * finger has left the glass. Safe only because {@link Spring} substeps.
     */
    private static final float STIFFNESS = 420f;
    private static final float DAMPING = 41f;
    /**
     * Closing runs on a stiffer spring: the same 420/41 that makes opening land softly reads as a
     * crawl on the way out — a critically damped spring spends its last hundred milliseconds
     * creeping through the final few percent, and a dismissal should feel decisive.
     */
    /**
     * Closing is not a spring at all: a spring's exponential tail is a crawl through the last few
     * percent however it is tuned, and a dismissal should read as one decisive motion. The plane
     * exits on a fixed-length accelerating curve — it leaves at the speed of the release and speeds
     * up into the dock, ending dead on zero with no tail — scaled by how far it has to travel so a
     * barely-open plane doesn't take the full ride.
     */
    private static final long CLOSE_ANIM_FULL_TRAVEL_MS = 220L;
    private static final long CLOSE_ANIM_MIN_MS = 100L;
    private static final android.view.animation.Interpolator CLOSE_ANIM_CURVE =
        new android.view.animation.PathInterpolator(0.4f, 0f, 1f, 1f);

    private static final float MIN_TRAVEL_DP = 120f;
    private static final float MAX_TRAVEL_DP = 260f;
    /** The dock's hop as the drag starts, paid back before the plane fills the screen. */
    private static final float DOCK_LIFT_DP = 8f;

    /** Glass handoff: two identical rectangles swapping over the first tenth of the transition. */
    static final float GLASS_FADE_END = 0.10f;
    /**
     * The dock's rows leave early — they are the dock's, not the drawer's. One window for all of
     * them, ending where the pinned icons' own staggered wave ends, so no row on the glass is gone
     * before another: a row with a curve of its own reads as peeling off the surface, and with the
     * apps row hidden the letters are the only row there is to notice it in.
     */
    private static final float ROW_FADE_START = 0.02f;
    private static final float ROW_FADE_END = 0.30f;

    /** Below this the closing spring is close enough to shut to tear the plane down. */
    /**
     * Where a closing plane is done: ~0.6% of the travel is under a dozen pixels, already inside
     * the dock glass, and cutting there is what makes the close end decisively — the spring tail
     * below this line is pure crawl.
     */
    private static final float CLOSED_EPSILON = 0.006f;
    /** Breathing room between the plane's bottom edge and a system keyboard's top. */
    private static final float IME_GAP_DP = 8f;

    private final Host mHost;
    private final float mDensity;
    private final Spring mProgress = new Spring(0f, STIFFNESS, DAMPING);
    /** True while the plane is exiting on the timed curve instead of the spring. */
    private boolean mCloseTimeAnim;
    private long mCloseAnimStartNanos;
    private float mCloseAnimStartValue;
    /**
     * The search keyboard's reveal, {@code k ∈ [0,1]}. A second, independent transition: the drawer
     * is already open and {@code p} pinned at 1 when a keystroke brings the keyboard up
     * <em>through</em> the plane, so the bands the open drawer pushed away have to come back without
     * {@code p} moving at all. The keyboard's one move ({@code controlbar/KeyboardMoveChannel}:
     * 300 ms up, 250 ms down, emphasized), the same curve and time the keyboard has on every other
     * place: the drawer owns the stack while it is open, so this channel is the one owner of the
     * keyboard's reveal then. Ticked in the same {@link #doFrame} — a second {@link Choreographer}
     * loop would render the two on different frames, and the plane's bottom edge and the
     * keyboard's top are the same edge to the eye.
     */
    private final com.termux.app.controlbar.KeyboardMoveChannel mReveal =
        new com.termux.app.controlbar.KeyboardMoveChannel(0f);
    private final AppDrawerSearchController mSearch;
    private final AppDrawerCategoryNudgePolicy mCategoryNudge = new AppDrawerCategoryNudgePolicy();
    /** Held here: the review store keeps only a weak reference to it. */
    private final Runnable mCategoryNoticeListener = this::onCategoryNoticeChanged;
    /** What the row above the categories last said. */
    @NonNull private AppDrawerCategoryNotice mCategoryNotice = AppDrawerCategoryNotice.NONE;
    /** Read per open: the Android-keyboard search, through the content's own text field. */
    private boolean mTextFieldSearch;
    /** True from the host being asked to focus the field until it is asked to let it go. */
    private boolean mTextFieldSearchBegun;
    /** A field focus owed to the next frame the content is visible on; a hidden view cannot take it. */
    private boolean mTextFieldFocusPending;
    /** The system keyboard's top edge in host coordinates while it is up over the plane; 0 when not. */
    private float mImePinTopPx;
    /** The rectangle the content is currently laid out in; the open rect less any keyboard. */
    @Nullable private Frame mContentRect;
    private boolean mHostClipped;
    private final Rect mHostClipScratch = new Rect();
    @NonNull private AppDrawerLayoutConfig mLayoutConfig = AppDrawerLayoutConfig.defaults();
    /** Where the search bar stands as last applied ({@link DrawerSettings#searchBottom}). */
    private boolean mSearchAtBottom = DrawerSettings.SEARCH_BOTTOM_DEFAULT;

    private final int[] mHostLocation = new int[2];
    private final int[] mViewLocation = new int[2];
    /** Reused by {@code setClipBounds}, which copies; never handed out. */
    private final Rect mClipScratch = new Rect();

    @Nullable private FrameLayout mHostLayout;
    @Nullable private FrameLayout mGlass;
    @Nullable private AppDrawerPlaneView mPlane;
    @Nullable private AppDrawerContentView mContent;
    @Nullable private AppDrawerDockChoreographyTarget mDockTarget;
    /**
     * Registered on the host while the drawer is engaged. The system-IME fallback relayouts the
     * content root under an open plane, which moves the window bar and therefore the open rect; the
     * captured bands are deliberately <em>not</em> re-read, because re-measuring them is what
     * reopens the accessory feedback loop this transition freezes.
     */
    @Nullable private View.OnLayoutChangeListener mHostLayoutListener;

    // Captured once per gesture. Everything below is read-only until the next capture.
    @Nullable private Frame mDockRect;
    /**
     * Where the dock rests once the stack has been laid out for a keyboard the search raised. The
     * close lands the plane here; taken on only at full open, where the plane's frame does not
     * read the dock at all, so taking it on never moves the plane.
     */
    @Nullable private Frame mRaisedKeyboardDockRect;
    /** The dock's rect at the pull: where it rests again once a keyboard the search raised is down. */
    @Nullable private Frame mPullDockRect;
    /**
     * This close puts down the keyboard the search raised ({@link AppDrawerKeyboardLowering}).
     * Set when a close starts; cleared at rest, open or closed.
     */
    private boolean mLowering;
    @Nullable private Frame mOpenRect;
    @Nullable private AppDrawerAccessoryChoreography.Band mExtraKeysBand;
    @Nullable private AppDrawerAccessoryChoreography.Band mKeyboardBand;
    @Nullable private AppDrawerAccessoryChoreography.Band mStatusBand;
    @Nullable private View mAccessorySurface;
    @Nullable private View mAppsPager;
    @Nullable private View mAzRow;
    @Nullable private View mIndicatorBand;
    @Nullable private View mAzFxUnderlay;
    @Nullable private View mAzFxOverlay;
    @Nullable private View mAzLabelOverlay;
    @Nullable private View mKeyboardView;
    /** The dock as one object: the glass and every row standing on it, hopping together. */
    @Nullable private View[] mDockLiftGroup;
    /** Every row that leaves before the plane fills it, on one curve. */
    @Nullable private View[] mDockRowFadeGroup;
    /** The app-owned top status bar, the one band above the plane. */
    @Nullable private View mStatusBarView;
    /** The status-bar inset strip: the same pane's glass, continued above the pane's own top. */
    @Nullable private View mStatusInsetStripView;
    private float mStatusCompactHeightPx;
    private boolean mRoundedStyle;
    private boolean mHasBands;
    private float mSeedRadiusPx;
    private float mOpenRadiusPx;
    private float mTravelPx;
    /**
     * The row pull's travel, which the release rule's thresholds are read in. Equal to
     * {@link #mTravelPx} except after a follow, so a follow commits at the same finger distance.
     */
    private float mReleaseTravelPx;
    private float mLiftPx;
    private float mSlopPx;
    /** The slop the live drag takes off: the claim's for a pull on the row, none for a follow. */
    private float mDragSlopPx;
    private float mCapturedGapPx;
    /** Radius of the frame currently painted; shared with the glass pane's outline provider. */
    private float mCurrentRadiusPx;

    private boolean mEngaged;
    private boolean mOpen;
    private boolean mDragging;
    /** What waits for the drawer to be out of the way ({@link #closeThen}); run once it is shut. */
    @NonNull private final java.util.List<Runnable> mAfterClose = new java.util.ArrayList<>();
    /** The plane's picture of what is beneath it; the settle logic freezes and retakes it. */
    @Nullable private com.termux.app.chrome.PanelBackdrop mBackdrop;
    @NonNull private AppDrawerCommitPolicy.Direction mDirection =
        AppDrawerCommitPolicy.Direction.OPENING;
    private float mDownRawY;
    /** Progress the current drag started from; non-zero only when catching a settling plane. */
    private float mGrabProgress;

    /** True once {@link #warmUp()} has built and bound the grid; it runs at most once per process. */
    private boolean mWarmed;
    /** A warm-up waiting on the catalogue or on the host's geometry; one retry is in flight. */
    private boolean mWarmDeferred;

    private boolean mFrameScheduled;
    private long mLastFrameTimeNanos;
    /** True while {@link #doFrame} runs: a kick from inside it continues the loop and keeps its clock. */
    private boolean mInFrame;

    public AppDrawerController(@NonNull Host host) {
        mHost = host;
        mSearch = new AppDrawerSearchController(ClipboardText.forContext(host.context()));
        mDensity = host.context().getResources().getDisplayMetrics().density;
        // Wired here rather than with the views: the three intake channels are routed through the
        // activity, which has no idea whether the plane has been built yet, and a search that only
        // answered once a RecyclerView existed would silently let the first keystrokes through to
        // the shell. isSearchActive() reads mOpen, so an unbuilt drawer still claims nothing.
        mSearch.setHost(this);
        TermuxAppSharedPreferences preferences = host.preferences();
        if (preferences != null) mLayoutConfig = AppDrawerLayoutConfig.from(preferences);
        mSearchAtBottom = DrawerSettings.searchBottom(host.context());
    }

    // ------------------------------------------------------------------ state

    /**
     * Whether the drawer's glass is a recorded picture (Live or Snapshot) now, which carries the
     * scene's dim as its veil; its stored frost hides the dim instead.
     */
    public boolean drawerPictureCarriesDim() {
        return mBackdrop != null && mBackdrop.isOpen();
    }

    /** True while the drawer is the target state — what the back press consumer asks. */
    public boolean isOpen() {
        return mOpen;
    }

    /**
     * The host the Home exit fades while the drawer is open; null otherwise. It carries the glass
     * pane, the dim and the plane, so they leave as one surface.
     */
    @Nullable
    public View exitView() {
        return mOpen ? mHostLayout : null;
    }

    /**
     * True while the plane owns the accessory stack's transforms: open, dragging, or still
     * settling. Every geometry seam in {@code TermuxActivity} gates on this.
     */
    public boolean isEngaged() {
        return mEngaged;
    }

    /** True while a finger's drag owns the plane ({@link #beginDrag} took it). */
    public boolean isDragging() {
        return mDragging;
    }

    public void setDockChoreographyTarget(@Nullable AppDrawerDockChoreographyTarget target) {
        mDockTarget = target;
    }

    // ------------------------------------------------------------------ gesture

    /**
     * Takes ownership of the transition. Direction is read from the current state rather than
     * passed in: a drag that starts with the drawer up is a close, and one that starts on the dock
     * is an open, and there is no third case.
     *
     * @param downPull the gesture's {@code ACTION_DOWN} point on the pull's own axis
     */
    public void beginDrag(float downPull) {
        beginDrag(downPull, AppDrawerGestureArbiter.Pull.DOWN, AppDrawerPullGeometry.Seed.DOCK);
    }

    /**
     * The same, told which way the pull runs and which rectangle the plane grows out of — the
     * pinned apps row's edge decides both ({@link AppDrawerPullGeometry}). A rail therefore opens
     * sideways out of the rail's own column and closes back into it, with no dock hop, while the
     * bottom dock keeps the motion it has always had.
     *
     * <p>Both are read once here and frozen for the life of the transition, like every other number
     * the capture takes: a close drag continues the rectangle the open drag grew.
     */
    public void beginDrag(float downPull, @NonNull AppDrawerGestureArbiter.Pull pull,
                          @NonNull AppDrawerPullGeometry.Seed seed) {
        if (!bindViews()) return;
        // Engaged means the plane is already on screen, so the only gesture that can reach this is
        // the plane's own — and the plane only claims downward drags.
        boolean closing = mEngaged || mOpen;
        // Cold start only: geometry captured mid-transition would bake the transforms already
        // applied to the bands into their captured tops.
        if (!closing && !captureGeometry(pull, seed)) return;
        mDirection = closing
            ? AppDrawerCommitPolicy.Direction.CLOSING
            : AppDrawerCommitPolicy.Direction.OPENING;
        mDownRawY = downPull;
        mDragSlopPx = mSlopPx;
        mDragging = true;
        mProgress.vel = 0f;
        if (!closing) {
            mProgress.reset(0f);
            prepareOverlay();
        }
        // Where the finger picked the transition up. Zero on a cold open and one on a settled
        // drawer; anything between is a plane caught mid-settle, which continues from there rather
        // than snapping to an end.
        mGrabProgress = mProgress.value;
        mCloseTimeAnim = false;
        mEngaged = true;
        if (!closing) applyBackdropMaterial();
        else beginLoweringIfKeyboardGoes();
        // With the embedded keyboard the IME can never be up here; with the system keyboard it
        // stayed open across the drawer, covering the grid until dismissed by hand. A keyboard the
        // drawer's own text field put up is the search's, and is put away with the search instead.
        if (!closing || !mTextFieldSearchBegun) mHost.hideSystemKeyboard();
        applyFrame(mProgress.value);
        // The rope needs frames for the whole drag, not just for the release: its anchor is a
        // function of p, so the chain has to be integrated while the finger is moving or the letters
        // would arrive already settled on the frame the finger left the glass.
        kick();
    }

    /**
     * A cold open whose finger is not on the pinned apps row (Home's swipe up): the plane's top
     * edge follows the finger edge for edge ({@link AppDrawerPullGeometry#followTravelPx}), from
     * {@code anchorPull}, the claim point on the pull's axis, with no slop taken off and no dock
     * hop. A close drag on the plane afterwards keeps that travel, so it follows too. Refused
     * while the plane is engaged, like any open.
     */
    public void beginFollowDrag(float anchorPull, @NonNull AppDrawerGestureArbiter.Pull pull,
                                @NonNull AppDrawerPullGeometry.Seed seed) {
        if (mEngaged || mOpen) return;
        beginDrag(anchorPull, pull, seed);
        if (!mDragging || mDockRect == null || mOpenRect == null) return;
        mTravelPx = AppDrawerPullGeometry.followTravelPx(mDockRect.top, mOpenRect.top,
            dp(MIN_TRAVEL_DP), mTravelPx);
        mLiftPx = AppDrawerPullGeometry.FOLLOW_LIFT_PX;
        mDragSlopPx = 0f;
        mDownRawY = anchorPull;
        applyFrame(mProgress.value);
    }

    /**
     * Opens the plane without a finger, for a key or a tool: the cold-open half of
     * {@link #beginDrag} followed by a settle open. Does nothing when the plane is already up.
     * The caller names the pull and seed the same way the pinned apps row's own drag does.
     */
    public void open(@NonNull AppDrawerGestureArbiter.Pull pull,
                     @NonNull AppDrawerPullGeometry.Seed seed) {
        if (!bindViews()) return;
        if (mEngaged || mOpen) return;
        if (!captureGeometry(pull, seed)) return;
        mDirection = AppDrawerCommitPolicy.Direction.OPENING;
        mProgress.reset(0f);
        prepareOverlay();
        mDragging = false;
        mGrabProgress = 0f;
        mCloseTimeAnim = false;
        mEngaged = true;
        applyBackdropMaterial();
        mHost.hideSystemKeyboard();
        applyFrame(0f);
        settle(true, 0f);
    }

    /** Every {@code ACTION_MOVE} of a claimed drag. The plane tracks this 1:1, unsmoothed. */
    public void updateDrag(float rawY) {
        if (!mDragging) return;
        float travelled = AppDrawerTransitionGeometry.progressForDrag(rawY, mDownRawY, mDragSlopPx,
            mTravelPx);
        float p = AppDrawerTransitionGeometry.clamp01(
            mDirection == AppDrawerCommitPolicy.Direction.OPENING
                ? mGrabProgress + travelled : mGrabProgress - travelled);
        mProgress.value = p;
        mProgress.target = p;
        mProgress.vel = 0f;
        applyFrame(p);
        // A finger that pauses mid-drag still leaves the chain travelling, and the progress spring
        // reports settled the moment it is told where the finger is: without this the loop would end
        // on the first stationary frame and the rope would freeze mid-swing under the finger.
        kick();
    }

    /** @param velocityPxPerSec release velocity, positive downwards */
    public void endDrag(float velocityPxPerSec) {
        if (!mDragging) return;
        mDragging = false;
        AppDrawerCommitPolicy.Decision decision = AppDrawerCommitPolicy.decide(
            AppDrawerPullGeometry.releaseProgress(mProgress.value, mGrabProgress, mTravelPx,
                mReleaseTravelPx),
            velocityPxPerSec, mDirection, mDensity);
        boolean open;
        switch (decision) {
            case COMMIT_OPEN: open = true; break;
            case COMMIT_CLOSE: open = false; break;
            case CANCEL:
            default:
                open = cancelTarget();
                break;
        }
        settle(open, velocityPxPerSec);
    }

    /** A second pointer, a window losing the stream, an ancestor stealing it: revert. */
    public void cancelDrag() {
        if (!mDragging) return;
        mDragging = false;
        settle(cancelTarget(), 0f);
    }

    /**
     * "Put it back" — the end the drag was picked up from. That is the direction's own end for the
     * two ordinary cases (a cold pull off the dock, a push down on a settled drawer) and the nearer
     * end for a plane caught mid-settle, which has no direction end to return to.
     */
    private boolean cancelTarget() {
        return mGrabProgress >= 0.5f;
    }

    /**
     * Springs shut. {@code fromBack} carries no velocity by construction — a back press is a
     * decision, not a throw — and exists so callers do not have to invent one.
     */
    public void close(boolean fromBack) {
        if (!mEngaged && !mOpen) return;
        mDragging = false;
        settle(false, 0f);
    }

    /**
     * Springs shut, then runs {@code then} once the drawer is out of the way: what it does is seen
     * on what the drawer covered (the App menu's Pin lands on the dock). Runs it now when the
     * drawer is already shut, and as soon as it opens again if it never got there.
     */
    public void closeThen(@NonNull Runnable then) {
        if (!mEngaged && !mOpen) {
            then.run();
            return;
        }
        mAfterClose.add(then);
        close(false);
    }

    /** Runs what waited for the drawer to shut ({@link #closeThen}), each once. */
    private void runAfterClose() {
        if (mAfterClose.isEmpty()) return;
        java.util.List<Runnable> due = new java.util.ArrayList<>(mAfterClose);
        mAfterClose.clear();
        for (Runnable each : due) each.run();
    }

    /**
     * Drops the drawer with no animation, for {@code onStop}, HOME and configuration changes, where
     * a settling spring would otherwise be resumed against geometry that no longer exists.
     */
    public void closeImmediate() {
        closeImmediate(false);
    }

    /** As {@link #closeImmediate()}; {@code homePress} also empties the search and scrolls to the top. */
    public void closeImmediate(boolean homePress) {
        mDragging = false;
        mOpen = false;
        mProgress.reset(0f);
        if (!mEngaged) return;
        applyFrame(0f);
        onClosed(false, homePress);
    }

    private void settle(boolean open, float velocityPxPerSec) {
        mOpen = open;
        // Opened again before it shut: what waited for the close is not held back any longer.
        if (open) runAfterClose();
        // Interactivity and the interceptor slot follow the decision, not the animation: a plane
        // still springing shut must already have stopped taking touches and already have handed the
        // in-app keyboard's single interceptor slot back, or a keystroke during the close would be
        // typed into a drawer that is on its way out.
        applyContentOpenState();
        if (open) {
            mHost.onDrawerOpenSettled(true, true);
            requestSearchKeyboardOnOpenIfEnabled();
            LauncherCategoryReviewStore.setListener(mCategoryNoticeListener);
            // A sort that ended while the drawer was being pulled open told nobody.
            onCategoryNoticeChanged();
            nudgeCategorizationIfPending();
        } else {
            LauncherCategoryReviewStore.removeListener(mCategoryNoticeListener);
            beginLoweringIfKeyboardGoes();
            endTextFieldSearchIfBegun();
        }
        retargetReveal();
        mCloseTimeAnim = !open;
        mCloseAnimStartNanos = 0L;
        mProgress.target = open ? 1f : 0f;
        // Progress runs with the finger when opening and against it when closing, so the injected
        // velocity is negated in the closing direction. Feeding the raw sign there makes a hard
        // downward flick launch the spring away from the target it was just told to reach.
        float sign = mDirection == AppDrawerCommitPolicy.Direction.CLOSING ? -1f : 1f;
        mProgress.vel = mTravelPx > 0f ? (velocityPxPerSec / mTravelPx) * sign : 0f;
        mEngaged = true;
        kick();
    }

    // ------------------------------------------------------------------ plane callbacks

    @Override
    public void onPlaneDragBegin(float downRawY) {
        beginDrag(downRawY);
    }

    @Override
    public void onPlaneDrag(float rawY) {
        updateDrag(rawY);
    }

    @Override
    public void onPlaneDragEnd(float velocityPxPerSec) {
        endDrag(velocityPxPerSec);
    }

    @Override
    public void onPlaneDragCancel() {
        cancelDrag();
    }

    // ------------------------------------------------------------------ content callbacks

    // Routed back through the plane rather than straight into beginDrag/updateDrag: the plane holds
    // the arbiter that decides whether it is already driving this stream, and one gesture must
    // produce exactly one begin. Everything below therefore lands in onPlaneDrag* above.

    @Override
    public void onContentCloseDragBegin(float downRawY) {
        if (mPlane != null) mPlane.beginCloseDragFromContent(downRawY);
    }

    @Override
    public void onContentCloseDragUpdate(float rawY) {
        if (mPlane != null) mPlane.updateCloseDragFromContent(rawY);
    }

    @Override
    public void onContentCloseDragEnd(float velocityPxPerSec) {
        if (mPlane != null) mPlane.endCloseDragFromContent(velocityPxPerSec);
    }

    @Override
    public void onContentCloseDragCancel() {
        if (mPlane != null) mPlane.cancelCloseDragFromContent();
    }

    // ------------------------------------------------------------------ search

    /** The intake the activity's three channels route into. */
    @NonNull
    public AppDrawerSearchController getSearchController() {
        return mSearch;
    }

    /** Hardware and external-keyboard strokes, claimed while the drawer is open. */
    public boolean handleSearchKey(int keyCode, @NonNull KeyEvent event) {
        return mSearch.handleKeyDown(keyCode, event);
    }

    /** Text committed by a system IME, claimed while the drawer is open. */
    public boolean handleSearchCodePoint(int codePoint, boolean ctrlDown) {
        return mSearch.handleCodePoint(codePoint, ctrlDown);
    }

    @Override
    public boolean isSearchActive() {
        return mOpen;
    }

    @Override
    public void onSearchCommitRequested() {
        AppDrawerContentView content = mContent;
        // The launch itself is the dock's ladder, transitions and usage recording included; the
        // drawer is put away by the lifecycle path the launch triggers.
        if (content != null) content.launchHighlightedResult();
    }

    @Override
    public void onCornerSettingsRequested() {
        mHost.openAppDrawerSettings();
    }

    @Override
    public int gridColumnIndex() {
        TermuxAppSharedPreferences preferences = mHost.preferences();
        return preferences == null ? 0 : AppDrawerGridChoices.indexOf(
            AppDrawerGridChoices.COLUMN_VALUES, preferences.getAppLauncherDrawerColumns());
    }

    @Override
    public int gridRowIndex() {
        TermuxAppSharedPreferences preferences = mHost.preferences();
        return preferences == null ? 0 : AppDrawerGridChoices.indexOf(
            AppDrawerGridChoices.ROW_VALUES, preferences.getAppLauncherDrawerRows());
    }

    /**
     * The corner tab's grid-size wheels write the preferences the Drawer layout page writes, then
     * the open drawer takes the new grid in place (a reload would close it, and with it edit mode).
     */
    @Override
    public void onGridSizeChosen(int columnIndex, int rowIndex) {
        TermuxAppSharedPreferences preferences = mHost.preferences();
        if (preferences == null) return;
        preferences.setAppLauncherDrawerColumns(
            AppDrawerGridChoices.valueAt(AppDrawerGridChoices.COLUMN_VALUES, columnIndex));
        if (rowIndex >= 0) {
            preferences.setAppLauncherDrawerRows(
                AppDrawerGridChoices.valueAt(AppDrawerGridChoices.ROW_VALUES, rowIndex));
        }
        AppDrawerLayoutConfig config = AppDrawerLayoutConfig.from(preferences);
        if (config.equals(mLayoutConfig)) return;
        mLayoutConfig = config;
        applyLayoutConfig();
    }

    @Override
    public void onSearchDismissRequested() {
        // Esc and Back arrive here through the key channels, which the terminal's client runs
        // before the activity's onBackPressed can walk its hierarchy — so this is the only place
        // that hierarchy exists for a keystroke. Spend the press inside the drawer first: clear a
        // typed query, or collapse an expanded (or mid-transition) category back to the tile grid.
        // Only a press nothing inside claimed may close the whole plane.
        AppDrawerContentView content = mContent;
        if (content != null && content.handleBackInDrawer()) return;
        close(true);
    }

    /**
     * A package installed, removed or changed. Idempotent, and re-driven from the activity's own
     * package-state refresh rather than from a one-shot provider callback: {@code invalidate()}
     * clears pending callbacks, so a drawer that trusted one would sit on a stale grid.
     */
    public void onAppCatalogChanged() {
        AppDrawerContentView content = mContent;
        if (content != null) content.onAppCatalogChanged();
    }

    /** The Look, the wallpaper frame or the scheme may have moved; the switch's glass re-dresses if so. */
    public void onGlassChanged() {
        AppDrawerContentView content = mContent;
        if (content != null) content.refreshSwitchGlass();
    }

    /** Applies a launcher preference reload without rebuilding the activity or drawer tree. */
    public void onPreferencesReloaded() {
        TermuxAppSharedPreferences preferences = mHost.preferences();
        AppDrawerLayoutConfig config = preferences == null ? AppDrawerLayoutConfig.defaults()
            : AppDrawerLayoutConfig.from(preferences);
        boolean searchAtBottom = DrawerSettings.searchBottom(mHost.context());
        if (!AppDrawerArrangement.changed(mLayoutConfig, mSearchAtBottom, config, searchAtBottom)) {
            return;
        }
        if (mEngaged || mOpen) closeImmediate();
        mLayoutConfig = config;
        mSearchAtBottom = searchAtBottom;
        applyLayoutConfig();
    }

    /**
     * Back, while the drawer is open.
     *
     * @return true when the press was spent clearing a non-empty query, i.e. when the drawer must
     *     stay open; false when the caller should close it
     */
    public boolean onBackPressedInDrawer() {
        AppDrawerContentView content = mContent;
        return content != null && content.handleBackInDrawer();
    }

    // ------------------------------------------------------------------ motion

    private void kick() {
        if (mFrameScheduled) return;
        mFrameScheduled = true;
        // A loop starting from rest has no previous frame to measure against; a re-post from inside
        // doFrame keeps its clock, or every frame would advance the spring by the minimum step
        // whatever the frame took — on a slow frame the settle then crawls (a plane springing shut
        // with the keyboard still pushed off screen), and its own writes keep the frames slow.
        if (!mInFrame) mLastFrameTimeNanos = 0L;
        Choreographer.getInstance().postFrameCallback(this);
    }

    /**
     * Restarts the loop for the drawer's effects. Called by the content when a scrub starts or is
     * released on a drawer that has finished settling, where nothing else would ask for a frame.
     *
     * <p>Gated on {@link #mEngaged}: a frame requested by a drawer that is already torn down would
     * enter {@link #doFrame} with {@code p} at zero and run the teardown a second time, against
     * geometry that has already been handed back.
     */
    public void requestFrames() {
        if (!mEngaged) return;
        kick();
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        mInFrame = true;
        try {
            doFrameInner(frameTimeNanos);
        } finally {
            mInFrame = false;
        }
    }

    private void doFrameInner(long frameTimeNanos) {
        mFrameScheduled = false;
        float dt = mLastFrameTimeNanos == 0L
            ? Spring.MIN_DT
            : (frameTimeNanos - mLastFrameTimeNanos) / 1_000_000_000f;
        mLastFrameTimeNanos = frameTimeNanos;
        dt = Spring.clampDelta(dt);
        boolean reducedMotion = isReducedMotion();
        boolean moving;
        if (mCloseTimeAnim && !mDragging) {
            if (mCloseAnimStartNanos == 0L) {
                mCloseAnimStartNanos = frameTimeNanos;
                mCloseAnimStartValue = Math.max(0f, mProgress.value);
            }
            long durationMs = Math.max(CLOSE_ANIM_MIN_MS,
                (long) (CLOSE_ANIM_FULL_TRAVEL_MS * mCloseAnimStartValue));
            float t = Math.min(1f, (frameTimeNanos - mCloseAnimStartNanos) / (durationMs * 1e6f));
            if (reducedMotion) t = 1f;
            mProgress.value = mCloseAnimStartValue * (1f - CLOSE_ANIM_CURVE.getInterpolation(t));
            mProgress.vel = 0f;
            moving = t < 1f;
            if (!moving) {
                mCloseTimeAnim = false;
                mProgress.value = 0f;
            }
        } else {
            moving = mProgress.tick(reducedMotion, dt);
        }
        // The reveal rides this loop rather than one of its own: the plane's bottom edge and the
        // keyboard's top are the same edge to the eye, and two Choreographer callbacks would show
        // them a frame apart.
        boolean revealMoving = mReveal.tickAt(reducedMotion, frameTimeNanos);
        // The rope and the scrub highlight, on this loop rather than one of their own — the growing
        // rectangle and the letters inside it are one surface.
        AppDrawerContentView content = mContent;
        boolean fxMoving = content != null
            && content.advanceDrawerFx(mProgress.value, dt, reducedMotion);
        boolean gateMoving = stepContentGate(dt);
        applyFrame(mProgress.value);
        payPendingTextFieldFocus();
        // The !mDragging guard is the single most dangerous line in this slice. Before B-3 the loop
        // never ran during a drag, so this branch could not be reached with a finger down. The rope
        // needs frames *during* the opening drag, where mOpen is false and p starts at zero — which
        // without the guard tears the drawer down on the first frame of every open and presents as
        // "the drawer sometimes refuses to open".
        if (!mDragging && !mOpen && mProgress.value < CLOSED_EPSILON) {
            mProgress.reset(0f);
            mReveal.reset(0f);
            applyFrame(0f);
            // Reached only by a settle the finger asked for: a release, a cancelled drag, Back.
            // The lifecycle's own teardown goes through closeImmediate() and says so.
            onClosed(true, false);
            return;
        }
        if (moving || revealMoving || fxMoving || gateMoving || mTextFieldFocusPending) kick();
        // The plane's picture stands still while the plane moves (a Snapshot is taken on the open
        // and once more when the plane comes to rest open; Live refreshes only when what is beneath
        // it changes). Scrub and rope frames deliberately do not move it: they move content above
        // the glass, never what is behind it.
        applyBackdropRest();
    }

    /**
     * Tells the plane's picture whether the plane is moving: a Snapshot is frozen for the whole
     * motion and retaken once, when the plane comes to rest open; a close or a drag rests on that.
     */
    @VisibleForTesting
    void applyBackdropRest() {
        com.termux.app.chrome.PanelBackdrop backdrop = mBackdrop;
        if (backdrop == null) return;
        boolean settled = isSettledOpen(mOpen, mDragging, mProgress.target, mProgress.value);
        backdrop.setMoving(!settled);
        applyGlassCover(settled && backdrop.kind() != null);
    }

    /** The card stands at rest over the page and the glass service was told so. */
    private boolean mGlassCovering;
    private final int[] mCoverWhere = new int[2];
    private final android.graphics.Rect mCoverRect = new android.graphics.Rect();

    /**
     * While the card rests open it covers what is beneath it: the glass service takes the Live
     * slots of the surfaces it hides (Home's widgets and floats under the card), so the card and
     * the search capsule riding it are Live first. Told once as the card comes to rest and once
     * as it leaves (a drag, a close), never per frame.
     */
    private void applyGlassCover(boolean covering) {
        if (covering == mGlassCovering) return;
        FrameLayout host = mHostLayout;
        AppDrawerPlaneView plane = mPlane;
        com.termux.app.glass.GlassService glass = host == null ? null
            : com.termux.app.glass.GlassService.of(host);
        mGlassCovering = covering && glass != null && plane != null;
        if (glass == null) return;
        com.termux.app.chrome.PanelBackdrop backdrop = mBackdrop;
        if (!mGlassCovering) {
            if (backdrop != null) backdrop.uncover();
            return;
        }
        Frame frame = plane.getFrame();
        host.getLocationInWindow(mCoverWhere);
        // Inward, as the plane's outline is cut: a surface on the edge is still seen.
        mCoverRect.set(mCoverWhere[0] + (int) Math.ceil(frame.left),
            mCoverWhere[1] + (int) Math.ceil(frame.top),
            mCoverWhere[0] + (int) Math.floor(frame.right),
            mCoverWhere[1] + (int) Math.floor(frame.bottom));
        if (backdrop != null) backdrop.cover(mCoverRect);
    }

    /** True for the length of one Snapshot's recording; see {@link #mSettledScene}. */
    private boolean mCapturingSettledScene;

    /**
     * Every Snapshot shows the settled-open scene, whichever frame it is taken on: the dim at p = 1,
     * the dock faded out, the keyboard where the reveal is going. The first capture of an open
     * used to be taken at p ~ 0.03 — almost no dim, the dock still showing — and the settled one at
     * p = 1, so the frost jumped from bright to dim just before the plane came to rest. The real
     * frame is put back straight after; nothing of the swap reaches the screen.
     */
    private final com.termux.app.chrome.PanelBackdrop.Scene mSettledScene =
        new com.termux.app.chrome.PanelBackdrop.Scene() {
            private float mHeldReveal;

            @Override public void beforeSnapshot() {
                if (!mEngaged || mCapturingSettledScene) return;
                mCapturingSettledScene = true;
                mHeldReveal = mReveal.value;
                mReveal.value = mPosingKeyboardGone ? 0f : mReveal.target;
                mBackdropKeyboardGone = mReveal.value <= 0f;
                applyFrame(1f);
            }

            @Override public void afterSnapshot() {
                if (!mCapturingSettledScene) return;
                mReveal.value = mHeldReveal;
                applyFrame(mProgress.value);
                mCapturingSettledScene = false;
            }
        };

    @VisibleForTesting
    static boolean isSettledOpen(boolean open, boolean dragging, float target, float value) {
        return open && !dragging && target >= 1f && value >= 0.999f;
    }

    /**
     * The keyboard-on-open preference: a committed open asks for the keyboard itself, so the drawer
     * arrives ready to type instead of waiting for the pill to be tapped.
     *
     * <p>Read here rather than cached with the layout config: the switch takes effect on the next
     * open with no drawer rebuild, and this runs once per open, not per frame.
     */
    private void requestSearchKeyboardOnOpenIfEnabled() {
        AppDrawerContentView content = mContent;
        TermuxAppSharedPreferences preferences = mHost.preferences();
        if (content == null || preferences == null
            || !preferences.isAppLauncherDrawerSearchOnOpenEnabled()) {
            return;
        }
        if (skipsSearchKeyboardOnOpen(mTextFieldSearch, isLandscape())) return;
        content.requestSearchKeyboard();
    }

    /**
     * In landscape the system keyboard covers all but the search field of the drawer, so an
     * Android-keyboard search does not open with it raised; the pill tap still raises it on demand.
     * The in-app keyboard is a band of the drawer's own layout and keeps the on-open behaviour.
     */
    @VisibleForTesting
    static boolean skipsSearchKeyboardOnOpen(boolean textFieldSearch, boolean landscape) {
        return textFieldSearch && landscape;
    }

    private boolean isLandscape() {
        return mHost.context().getResources().getConfiguration().orientation
            == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
    }

    /** Whether the drawer shows Categories: the type itself, or Default on its Categories section. */
    private boolean presentsCategories() {
        AppDrawerContentView content = mContent;
        return content != null ? content.presentedType() == AppDrawerViewType.CATEGORIES
            : mLayoutConfig.viewType == AppDrawerViewType.CATEGORIES;
    }

    /**
     * The categories layout's nudge: apps installed since the last categorization run land in
     * "Other" until it is run again, and past a handful of them the drawer says so once, on the
     * open. Silent for every other layout, for a user who has never run it, and until the count
     * changes again. Counted off the main thread; an answer that arrives after the drawer closed
     * or left the categories layout is dropped and asked again on the next open.
     */
    private void nudgeCategorizationIfPending() {
        if (!presentsCategories()) return;
        // The row above the categories is about something the person asked: nothing else beside it.
        if (mCategoryNotice != AppDrawerCategoryNotice.NONE
            && mCategoryNotice != AppDrawerCategoryNotice.AI_CATEGORY) return;
        Context context = mHost.context();
        LauncherCategoryPendingApps.countWaitingAsync(context,
            LauncherAppDataProvider.getInstance(context).getAllApps(), waiting -> {
                if (waiting == LauncherCategoryPendingApps.NEVER_SORTED) mCategoryNudge.reset();
                if (!mOpen || !presentsCategories()) return;
                if (waiting == LauncherCategoryPendingApps.NEVER_SORTED || !mCategoryNudge.onDrawerOpened(waiting)) {
                    AppDrawerContentView current = mContent;
                    if (current != null && current.refreshCategoryNotice() == AppDrawerCategoryNotice.NONE)
                        offerCategorySuggestions();
                    return;
                }
                AppNotice.shell(context,
                    context.getResources().getQuantityString(R.plurals.app_drawer_category_pending_notice,
                        waiting, waiting),
                    context.getString(R.string.app_drawer_category_pending_notice_hint), null, false,
                    () -> CategorySortNow.start(context));
            });
    }

    /**
     * Once ever, when the categories do not fit this drawer's apps (one crowded category): "Get
     * categories that fit your apps".
     */
    private void offerCategorySuggestions() {
        AppDrawerContentView content = mContent;
        if (content == null || !content.wantsCategorySuggestions()) return;
        content.markCategorySuggestionsOffered();
        Context context = mHost.context();
        AppNotice.shell(context, context.getString(R.string.app_drawer_category_suggest_notice),
            context.getString(R.string.app_drawer_category_suggest_notice_hint), null, false,
            () -> com.termux.app.activities.SettingsActivity.openAppDrawerSettings(context, true));
    }

    /**
     * A sort started, ended or was answered while the drawer is open: the row above the categories
     * says so. An open category covers the row, so moves that arrive then are said in a notice too;
     * so is a sort that found nothing, since the row then only goes away.
     */
    private void onCategoryNoticeChanged() {
        AppDrawerContentView content = mContent;
        if (content == null) return;
        // Default's Categories page is a swipe away from its Apps page, with no new open between.
        if (!presentsCategories() && !content.isDefaultPagesActive()) return;
        AppDrawerCategoryNotice before = mCategoryNotice;
        AppDrawerCategoryNotice now = content.refreshCategoryNotice();
        mCategoryNotice = now;
        content.lookForAiApps();
        if (before != AppDrawerCategoryNotice.SORTING || now == before || !mOpen || !presentsCategories()) return;
        Context context = mHost.context();
        if (now == AppDrawerCategoryNotice.REVIEW) {
            if (content.getCategoryView().isOverview()) return;
            com.termux.app.launcher.data.LauncherCategoryMoves.Review review =
                new LauncherCategoryReviewStore(context).pending();
            int count = review == null ? 0 : review.moves.size();
            AppNotice.shell(context,
                context.getResources().getQuantityString(R.plurals.app_drawer_category_review_notice, count, count),
                context.getString(R.string.app_drawer_category_review_notice_hint), null, false, () -> {
                    AppDrawerContentView current = mContent;
                    if (current != null) current.reviewCategoryMoves();
                });
        } else if (now != AppDrawerCategoryNotice.UNFINISHED) {
            String outcome = LauncherCategorySortService.getOutcome();
            if (outcome != null && new LauncherCategoryReviewStore(context).asked() == null)
                AppNotice.show(context, outcome, false);
        }
    }

    /**
     * The content asked for a keyboard — a pill tap, or the keyboard-on-open preference. With the
     * Android-keyboard search on, that is the drawer's own text field and the system keyboard;
     * otherwise it is the terminal-owned request the host has always answered.
     */
    @VisibleForTesting
    void onSearchKeyboardRequested() {
        AppDrawerContentView content = mContent;
        if (mTextFieldSearch && content != null) {
            mTextFieldSearchBegun = true;
            // A committed fling can settle with the content still faded out, and a view that is not
            // shown refuses focus. The frame loop pays the focus the first frame it can.
            if (content.isShown()) {
                mHost.beginTextFieldSearch(content.searchInput());
            } else {
                mTextFieldFocusPending = true;
                kick();
            }
            return;
        }
        mHost.requestSearchKeyboard();
    }

    private void payPendingTextFieldFocus() {
        if (!mTextFieldFocusPending || !mOpen) return;
        AppDrawerContentView content = mContent;
        if (content == null || !content.isShown()) return;
        mTextFieldFocusPending = false;
        mHost.beginTextFieldSearch(content.searchInput());
    }

    private void endTextFieldSearchIfBegun() {
        mTextFieldFocusPending = false;
        if (!mTextFieldSearchBegun) return;
        mTextFieldSearchBegun = false;
        AppDrawerContentView content = mContent;
        if (content != null) mHost.endTextFieldSearch(content.searchInput());
    }

    /**
     * The system keyboard's inset, from the activity's window insets, whenever it changes.
     *
     * <p>The keyboard is a window of its own that the plane cannot pin to a band, so this is how the
     * plane learns where its top edge is: the reveal then shortens the plane to sit above it — and
     * lays the grid out for the space that is left — exactly as it does for the built-in keyboard.
     *
     * @param imeBottomPx the keyboard's height above the window's bottom edge; 0 when hidden
     */
    public void onImeInsetChanged(int imeBottomPx) {
        float pin = resolveImePinTopPx(imeBottomPx);
        if (pin == mImePinTopPx) return;
        mImePinTopPx = pin;
        if (!mEngaged) return;
        retargetReveal();
        applyContentInsets();
        applyFrame(mProgress.value);
    }

    private float resolveImePinTopPx(int imeBottomPx) {
        FrameLayout host = mHostLayout;
        if (host == null || imeBottomPx <= 0 || host.getHeight() <= 0) return 0f;
        View root = host.getRootView();
        int windowHeight = root == null || root.getHeight() <= 0 ? host.getHeight() : root.getHeight();
        host.getLocationInWindow(mViewLocation);
        float pin = windowHeight - imeBottomPx - mViewLocation[1];
        return pin < host.getHeight() ? Math.max(0f, pin) : 0f;
    }

    // ------------------------------------------------------------------ keyboard away on scroll

    /** How far down the list the current scroll has gone, for the keyboard; 0 at rest. */
    private float mKeyboardScrollPx;
    /** True while the scroll, not the spring, is holding the built-in keyboard part-way down. */
    private boolean mKeyboardScrollHolding;
    /** The system keyboard was sent away by the current scroll; once per scroll. */
    private boolean mSystemImeScrolledAway;

    /**
     * One step of the finger's scroll down the list. Past the threshold the built-in keyboard is
     * held down by the distance scrolled (the reveal written straight from the scroll, no spring,
     * no layout) until it is gone; the system keyboard, which cannot be moved, goes at the
     * threshold. The content's insets are left alone until the end, then laid out once.
     */
    private void onKeyboardScrollStep(int dy) {
        AppDrawerContentView content = mContent;
        if (!mOpen || content == null) return;
        if (mImePinTopPx > 0f) {
            mKeyboardScrollPx = AppDrawerKeyboardScrollHide.accumulate(mKeyboardScrollPx, dy);
            if (mSystemImeScrolledAway || !AppDrawerKeyboardScrollHide.reachesThreshold(
                    mKeyboardScrollPx, dp(AppDrawerKeyboardScrollHide.THRESHOLD_DP))) return;
            mSystemImeScrolledAway = true;
            content.dismissSearchKeyboardByScroll();
            mHost.dismissSearchSystemKeyboard();
            return;
        }
        takeStayingKeyboardForScroll();
        AppDrawerAccessoryChoreography.Band keyboard = mKeyboardBand;
        // Only a keyboard the reveal has up: one still rising, or one already going, is left be.
        // One that was up before the drawer opened is the Terminal's and stays where it is, unless
        // the host puts it down on a scroll (under the bar).
        if (keyboard == null || !hasRevealableKeyboard() || keyboardStaysUp()
            || (!mKeyboardScrollHolding && mReveal.target < 1f)) return;
        mKeyboardScrollPx = AppDrawerKeyboardScrollHide.accumulate(mKeyboardScrollPx, dy);
        float hidden = AppDrawerKeyboardScrollHide.hiddenFraction(mKeyboardScrollPx,
            dp(AppDrawerKeyboardScrollHide.THRESHOLD_DP), keyboard.heightPx);
        if (hidden <= 0f) return;
        // The card's bottom starts down over where the keyboard stood.
        if (!mKeyboardScrollHolding) retakeBackdropForKeyboardGone();
        mKeyboardScrollHolding = true;
        float k = 1f - hidden;
        mReveal.value = k;
        // Target held at the value: nothing chases it while the finger drives it.
        mReveal.target = k;
        if (hidden >= 1f) {
            finishKeyboardScrollAway();
            return;
        }
        applyFrame(mProgress.value);
    }

    /**
     * The finger started dragging a list while the search keyboard is up: the user is browsing,
     * not searching, so the keyboard goes at once — the way the keyboard-away scroll ends, which
     * the reveal animates back to the keyboard-down card. The query stays.
     */
    @VisibleForTesting
    void onListDragHidesKeyboard() {
        AppDrawerContentView content = mContent;
        if (!mOpen || content == null) return;
        if (mImePinTopPx > 0f) {
            if (mSystemImeScrolledAway) return;
            mSystemImeScrolledAway = true;
            content.dismissSearchKeyboardByScroll();
            mHost.dismissSearchSystemKeyboard();
            return;
        }
        takeStayingKeyboardForScroll();
        if (!hasRevealableKeyboard() || keyboardStaysUp() || mReveal.target <= 0f) return;
        finishKeyboardScrollAway();
    }

    /** The scroll came to rest: a keyboard held part-way finishes going, or springs back up. */
    private void onKeyboardScrollIdle() {
        mKeyboardScrollPx = 0f;
        mSystemImeScrolledAway = false;
        if (!mKeyboardScrollHolding) return;
        mKeyboardScrollHolding = false;
        if (AppDrawerKeyboardScrollHide.dismissesAtRest(1f - mReveal.value)) {
            finishKeyboardScrollAway();
        } else {
            mReveal.target = 1f;
            kick();
        }
    }

    /**
     * The keyboard is away: the content drops its reveal target, and the content is laid out
     * once for the full height, its top where it was so the list does not jump.
     */
    private void finishKeyboardScrollAway() {
        mKeyboardScrollHolding = false;
        AppDrawerContentView content = mContent;
        if (content != null) content.dismissSearchKeyboardByScroll();
        retargetReveal();
        mReveal.target = 0f;
        applyContentInsets();
        applyFrame(mProgress.value);
        retakeBackdropForKeyboardGone();
        kick();
        mKeyboardDownOwed = true;
        payKeyboardDownIfSlidAway();
    }

    /**
     * Retargets the search-keyboard reveal. Driven by the content — a first keystroke, a query
     * emptied, a pill tap — and by the system keyboard's inset; never polled.
     */
    private void retargetReveal() {
        AppDrawerContentView content = mContent;
        float target = AppDrawerKeyboardSeparation.revealTarget(
            content != null && hasRevealableKeyboard(), mOpen, keyboardStaysUp(),
            content == null ? 0f : content.getRevealFraction());
        if (mReveal.target == target) return;
        boolean keyboardGoing = target < mReveal.target;
        mReveal.target = target;
        applyContentInsets();
        if (keyboardGoing) retakeBackdropForKeyboardGone();
        kick();
    }

    /** The plane's last Snapshot was posed with no keyboard revealed ({@link #mSettledScene}). */
    private boolean mBackdropKeyboardGone;
    /** True for the length of a keyboard-gone retake: the scene poses the keyboard all the way down. */
    private boolean mPosingKeyboardGone;

    /**
     * The keyboard is going from under the open card, whose bottom now comes down over where it
     * stood: a Snapshot picture taken with the keyboard up would show it through the glass there, a
     * ghost of the screen before. Taken again once, at the decision (or as a scroll starts to hold
     * it down), of the open scene with the keyboard gone. Live refreshes on its own.
     */
    private void retakeBackdropForKeyboardGone() {
        com.termux.app.chrome.PanelBackdrop backdrop = mBackdrop;
        if (backdrop == null || !mOpen || !mEngaged || mBackdropKeyboardGone) return;
        mPosingKeyboardGone = true;
        try {
            backdrop.retake();
        } finally {
            mPosingKeyboardGone = false;
        }
    }

    /**
     * Lays the content out for the space the keyboard leaves it. The plane's rectangle shortens with
     * the reveal spring frame by frame, but the grid is re-laid once, at the decision: a grid that
     * kept the full-height layout under a shortened plane would have its last rows under the
     * keyboard, reachable by no amount of scrolling.
     */
    private void applyContentInsets() {
        AppDrawerPlaneView plane = mPlane;
        AppDrawerContentView content = mContent;
        Frame rect = contentRect();
        if (content != null && rect != null) content.setKeyboardTopPx(keyboardTopInContentPx(rect));
        if (plane == null || content == null || rect == null || rect.equals(mContentRect)) return;
        boolean heightOnly = mContentRect != null && mContentRect.left == rect.left
            && mContentRect.right == rect.right && mContentRect.top == rect.top;
        mContentRect = rect;
        plane.setContentInsets(rect);
        applyContentMetrics(content, rect, heightOnly);
    }

    /**
     * The keyboard's top in the content's coordinates (the content is laid out from
     * {@code rect}'s top), or {@link AppDrawerCapsuleLayout#NO_KEYBOARD} while none is up or on
     * its way: Trmx's capsule stands on it and wears its focus outline while it is up.
     */
    private int keyboardTopInContentPx(@NonNull Frame rect) {
        if (mReveal.target <= 0f || !hasRevealableKeyboard()) {
            return AppDrawerCapsuleLayout.NO_KEYBOARD;
        }
        float pin = pinTopPx();
        if (!(pin > 0f)) return AppDrawerCapsuleLayout.NO_KEYBOARD;
        return Math.round(pin - rect.top);
    }

    @Nullable
    private Frame contentRect() {
        Frame base = resolveContentBaseRect(mOpenRect);
        if (base == null) return null;
        if (mReveal.target <= 0f || !hasRevealableKeyboard()) return base;
        // The plane's bottom where the reveal is going: the same function applyFrame reads with the
        // reveal's value, so the content ends where the plane comes to rest.
        float bottom = AppDrawerKeyboardSeparation.cardBottomPx(base.bottom, pinTopPx(),
            planeGapPx(), mReveal.target);
        // Docked's card starts below the status bar: the search field starts with it.
        float top = AppDrawerKeyboardSeparation.dockedCard(mRoundedStyle, mImePinTopPx > 0f)
            ? Math.max(base.top, dockedCardTopPx()) : base.top;
        if (bottom >= base.bottom && top == base.top) return base;
        return new Frame(base.left, top, base.right, Math.max(top, Math.min(base.bottom, bottom)));
    }

    private boolean isReducedMotion() {
        return com.termux.app.ReducedMotion.isEnabled(mHost.context());
    }

    // ------------------------------------------------------------------ views

    private boolean bindViews() {
        if (mPlane != null) return true;
        mHostLayout = mHost.findView(R.id.app_drawer_host);
        mGlass = mHost.findView(R.id.app_drawer_glass);
        if (mHostLayout == null || mGlass == null) return false;
        // The handoff fades a ViewGroup, which by default means an offscreen layer allocated on
        // every frame of the ramp. The children it holds are two translucent surfaces at alpha
        // below 0.1 for a tenth of the transition; the layer buys a blend nobody can see.
        mHostLayout.forceHasOverlappingRendering(false);
        mGlass.setClipToOutline(true);
        mGlass.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                // The backdrop pane is clipped to the same rounded rect the plane paints, so the
                // frost/blur can never show outside the glass. Rounded inward for the same reason
                // the plane's own outline is.
                AppDrawerPlaneView plane = mPlane;
                if (plane == null) return;
                Frame frame = plane.getFrame();
                outline.setRoundRect((int) Math.ceil(frame.left), (int) Math.ceil(frame.top),
                    (int) Math.floor(frame.right), (int) Math.floor(frame.bottom),
                    mCurrentRadiusPx);
            }
        });
        AppDrawerPlaneView plane = new AppDrawerPlaneView(mHost.context());
        plane.setCallbacks(this);
        // Added after the glass pane, so it paints over the blur without needing an elevation that
        // would cast a shadow from a full-screen caster.
        mHostLayout.addView(plane, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        mPlane = plane;
        buildContent(plane);
        return true;
    }

    /**
     * The grid and its search, built into the plane's content host.
     *
     * <p>Built here — from {@link #bindViews()}, and therefore on the first {@link #beginDrag} —
     * rather than at activity start: a session that never pulls the drawer down never inflates a
     * {@code RecyclerView}, an adapter or a search controller. The cost is paid once, on the frame
     * a drag begins, where the plane is still a dock-sized rectangle and nothing of the grid is
     * visible yet. If that first frame ever measures badly on a real device, the warm-up moves to
     * {@code TermuxActivity#scheduleLauncherCatalogWarmup()} (the 450ms post-resume hook, which
     * already exists for exactly this shape of work) — never onto the touch path itself.
     */
    private void buildContent(@NonNull AppDrawerPlaneView plane) {
        AppDrawerContentView content = new AppDrawerContentView(mHost.context(),
            mHost.suggestionBar());
        content.setCallbacks(this);
        content.setTypingHook(mHost::onSystemImeRequested);
        content.setSwitchGlassSource(mHost::drawerSwitchGlass);
        content.setSearchGlassHost(new AppDrawerContentView.SearchGlassHost() {
            @Nullable @Override public com.termux.app.chrome.LivePicture wear(@NonNull View slab,
                    int blurDp, @Nullable Runnable redress) {
                return mHost.drawerSearchGlassWear(slab, blurDp, redress);
            }

            @Override public void drop(@NonNull View slab) {
                mHost.drawerSearchGlassDrop(slab);
            }

            @Override public int blurDp() {
                return mHost.drawerSearchGlassBlurDp();
            }
        });
        content.setTabStyleSource(new AppDrawerContentView.TabStyleSource() {
            @Nullable @Override public com.termux.app.terminal.PaneSurfaceStyle style() {
                return mHost.drawerTabStyle();
            }

            @Override public float borderPx() {
                return mHost.drawerTabBorderPx();
            }
        });
        content.setRevealListener(this::retargetReveal);
        content.setFrameRequestListener(this::requestFrames);
        content.setSearchKeyboardRequestListener(this::onSearchKeyboardRequested);
        content.setHomeAppDropTarget(mHost.homeAppDropTarget());
        content.setKeyboardScrollListener(new AppDrawerContentView.KeyboardScrollListener() {
            @Override public void onListScrolledDown(int dy) { onKeyboardScrollStep(dy); }
            @Override public void onListScrollIdle() { onKeyboardScrollIdle(); }
            @Override public void onListDragStarted() { onListDragHidesKeyboard(); }
        });
        // A drawer that is not open is not a surface: interactivity is turned on by prepareOverlay
        // and off again on close, and never follows p.
        content.setInteractive(false);
        content.setVisibility(View.INVISIBLE);
        plane.getContentHost().addView(content, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        // The plane asks the grid before it claims anything: see AppDrawerPlaneView.CloseDragGate.
        plane.setCloseDragGate(content);
        mContent = content;
    }

    /**
     * Builds, binds and lays the grid out ahead of the first pull, off the touch path.
     *
     * <p>{@link #buildContent} charged the whole content tree to the frame the first drag began on:
     * a {@code RecyclerView}'s first layout and first bind of sixteen cells, measured at 95ms of
     * traversal inside a 139ms frame on a 120Hz phone. Nothing about that work needs a finger on the
     * glass, so the launcher pays it once it has been up and quiet for a moment instead — the same
     * tree, at the same geometry, in a frame nobody is waiting on.
     *
     * <p>Invisible by construction: {@code app_drawer_host} stays {@code INVISIBLE} and the plane's
     * content host stays at alpha 0, so the tree is measured and laid out (only {@code GONE} would
     * skip that) while nothing of it is drawn, takes a touch or reaches accessibility. The glass
     * material, the backdrop blur and the wallpaper frost are {@link #prepareOverlay}'s and are not
     * touched here.
     *
     * <p>Runs at most once. A drawer that has already been pulled — the plane exists — is left
     * alone, and so is one that is disabled, one whose host has not laid out, and one whose
     * catalogue has not loaded: binding an empty grid would warm the wrong layout. The last two
     * defer once and come back rather than giving up.
     *
     * @return true when this call built the content; false when it was refused or deferred, in
     *     which case the first pull runs exactly as it always has.
     */
    public boolean warmUp() {
        // The plane existing means a pull has already built everything this would have built.
        if (mWarmed || mPlane != null || mContent != null || mEngaged || mOpen) return false;
        TermuxAppSharedPreferences preferences = mHost.preferences();
        if (preferences == null) return false;
        // The grid borrows its icons, tint and launch ladder from the dock; before that exists
        // there is nothing to warm.
        if (mHost.suggestionBar() == null) return false;
        View host = mHost.findView(R.id.app_drawer_host);
        if (host == null) return false;
        if (host.getWidth() <= 0 || host.getHeight() <= 0) return deferWarmUp(host);
        LauncherAppDataProvider provider = LauncherAppDataProvider.getInstance(mHost.context());
        if (!provider.hasLoadedApps()) {
            if (mWarmDeferred) return false;
            mWarmDeferred = true;
            provider.warmAsync(this::retryWarmUp);
            return false;
        }
        if (!bindViews()) return false;
        AppDrawerPlaneView plane = mPlane;
        AppDrawerContentView content = mContent;
        if (plane == null || content == null) return false;
        // Resolved exactly as captureGeometry resolves it, so the layout this pays for is the layout
        // the first pull would have paid for: the column count is a function of the plane's width,
        // and a grid warmed at the wrong width would be re-laid out on the touch frame anyway.
        mRoundedStyle = mHost.dockLayout().capsule;
        mOpenRadiusPx = resolveOpenRadiusPx();
        mOpenRect = resolveOpenRect();
        if (mOpenRect == null) return false;
        prepareContent(plane);
        // prepareContent ends by showing the content for an open that is not happening. Put it back
        // to what buildContent left it at — the measure and layout happen either way, and the open
        // path is the only thing allowed to show it.
        content.setVisibility(View.INVISIBLE);
        mWarmed = true;
        return true;
    }

    /** One retry, when the host has been inflated but not yet laid out. */
    private boolean deferWarmUp(@NonNull View host) {
        if (mWarmDeferred) return false;
        mWarmDeferred = true;
        host.post(this::retryWarmUp);
        return false;
    }

    /**
     * The deferred attempt. Every guard is re-read: a drawer opened, disabled or torn down while
     * the catalogue was loading refuses here exactly as it would have refused on the first call.
     */
    private void retryWarmUp() {
        mWarmDeferred = false;
        warmUp();
    }

    /** The nearest view holding both {@code a} and {@code b} (or one of them), else null. */
    @Nullable
    private static View commonRoot(@Nullable View a, @Nullable View b) {
        if (a == null || b == null) return a != null ? a : b;
        for (View up = b; up != null; ) {
            for (View other = a; other != null; ) {
                if (other == up) return up;
                other = other.getParent() instanceof View ? (View) other.getParent() : null;
            }
            up = up.getParent() instanceof View ? (View) up.getParent() : null;
        }
        return a;
    }

    /** Lays {@code view} out at its own bounds, only when a layout was requested and it has a size. */
    private static void layOutIfRequested(@Nullable View view) {
        if (view == null || !view.isLayoutRequested() || view.getWidth() <= 0 || view.getHeight() <= 0) return;
        view.measure(View.MeasureSpec.makeMeasureSpec(view.getWidth(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(view.getHeight(), View.MeasureSpec.EXACTLY));
        view.layout(view.getLeft(), view.getTop(), view.getRight(), view.getBottom());
    }

    /**
     * Everything the transition reads, sampled once per gesture.
     *
     * @return false when the dock has not laid out yet, in which case the drag is refused rather
     *     than run against a zero rect.
     */
    private boolean captureGeometry(@NonNull AppDrawerGestureArbiter.Pull pull,
                                    @NonNull AppDrawerPullGeometry.Seed seed) {
        // Before anything is read: a keyboard still moving lands first (Host#settleKeyboardMotion).
        mHost.settleKeyboardMotion();
        FrameLayout host = mHostLayout;
        View dock = seedView(seed);
        // The landing asked for a layout it has not had: lay out the root the host and the dock
        // share (they sit in different layers), so the bounds read below are the landing's, not
        // the moving stack's.
        layOutIfRequested(commonRoot(host, dock));
        if (host == null || dock == null || host.getWidth() <= 0 || host.getHeight() <= 0
            || dock.getWidth() <= 0 || dock.getHeight() <= 0) return false;

        host.getLocationOnScreen(mHostLocation);
        Frame dockRect = frameOf(dock);
        if (dockRect == null) return false;
        mDockRect = dockRect;
        mPullDockRect = dockRect;
        mRaisedKeyboardDockRect = null;
        mLowering = false;

        // One dock-geometry snapshot for the whole capture: style, seed radius and (via
        // resolveOpenRect) the outer inset all come off the same value.
        DockLayout dockLayout = mHost.dockLayout();
        mRoundedStyle = dockLayout.capsule;
        // The seed's short side, which is the dock row's height and the rail column's width: a
        // capsule is rounded by the band it is, whichever way the band lies.
        mSeedRadiusPx = mRoundedStyle
            ? dockLayout.capsuleCornerRadiusPx(Math.min(dock.getWidth(), dock.getHeight())) : 0f;
        mOpenRadiusPx = resolveOpenRadiusPx();

        mOpenRect = resolveOpenRect();

        mTravelPx = AppDrawerTransitionGeometry.resolveOpenTravelPx(
            AppDrawerPullGeometry.travelSpanPx(pull, host.getWidth(), host.getHeight()),
            dp(MIN_TRAVEL_DP), dp(MAX_TRAVEL_DP));
        mReleaseTravelPx = mTravelPx;
        mLiftPx = AppDrawerPullGeometry.liftPxFor(pull, dp(DOCK_LIFT_DP));
        mSlopPx = ViewConfiguration.get(mHost.context()).getScaledTouchSlop();

        mAccessorySurface = isControlBarSeed(dock) ? null : dock;
        mAppsPager = mHost.findView(R.id.apps_bar_viewpager);
        mAzRow = mHost.findView(R.id.apps_bar_az_row);
        mIndicatorBand = mHost.findView(R.id.apps_bar_indicator_band);
        // The A-Z scrub's three effect layers fade on the row's ramp with the row itself. The label
        // overlay is the one that actually matters: it is a match_parent child of
        // activity_termux_root_relative_layout, a sibling of the drawer host that wins in z, so a
        // scrub label left painting would sit on top of the plane rather than behind it.
        mAzFxUnderlay = mHost.findView(R.id.apps_bar_az_fx_underlay);
        mAzFxOverlay = mHost.findView(R.id.apps_bar_az_fx_overlay);
        mAzLabelOverlay = mHost.findView(R.id.apps_bar_az_label_overlay);
        // Groups, not a list of calls: the dock hops as one object and its rows leave on one
        // curve, and that is only true if there is one place a row can be left out of.
        mDockLiftGroup = new View[] {mAccessorySurface, mAppsPager, mAzRow, mIndicatorBand};
        mDockRowFadeGroup = new View[] {
            mAzRow, mIndicatorBand, mAzFxUnderlay, mAzFxOverlay, mAzLabelOverlay};
        captureBands(dockRect);
        captureStatusBand(dockLayout);
        return true;
    }

    /**
     * The top status bar, measured once — whichever form it is in.
     *
     * <p>Captured like the bottom bands and for the same reason: the pane's height <em>is</em> the
     * terminal's height, so the transition may only transform it. The compact height comes from the
     * dock layout rather than being assumed, because the rounded style's pane is a different size
     * and the collapse channel is the difference between the two.
     *
     * <p>A hidden bar (terminal-only styles, fullscreen) leaves a null band and no writes at all,
     * which is what keeps a pane that is {@code GONE} from being handed a translation it would still
     * be wearing the next time something makes it visible.
     */
    private void captureStatusBand(@NonNull DockLayout dockLayout) {
        mStatusBarView = mHost.findView(R.id.terminal_window_bar_host);
        mStatusInsetStripView = mHost.findView(R.id.terminal_status_bar_background);
        Frame bar = isBandVisible(mStatusBarView) ? frameOf(mStatusBarView) : null;
        mStatusBand = bar == null ? null
            : new AppDrawerAccessoryChoreography.Band(bar.top, bar.height());
        mStatusCompactHeightPx = dockLayout.compactStatusBarHeightPx;
    }

    /**
     * The rectangle the plane grows into. Depends only on the host and the two radius/inset
     * preferences — nothing about the accessory stack, and nothing about the top status bar —
     * which is what makes it the one thing the host layout listener may safely recompute while the
     * drawer is open.
     *
     * <p><b>Docked: a card of its own.</b> The host is laid out with negative vertical margins that
     * give back what {@code fitsSystemWindows} padded the root by, and Docked's drawer stands inside
     * that bled host as a card ({@link AppDrawerKeyboardSeparation#dockedCardRestFrame}): Margin in
     * from the sides, below the status bar and above the navigation band, keyboard up or down. A
     * keyboard only moves its bottom; its width never changes, so the grid is laid out once per
     * open. The launcher's own status bar leaves through {@link AppDrawerStatusBandChoreography}.
     *
     * <p>The rounded style keeps its panel inside the system bars, the dock's outer margin in from
     * the sides.
     *
     * @return null when the host has not laid out; callers keep the rect they already had
     */
    @Nullable
    private Frame resolveOpenRect() {
        FrameLayout host = mHostLayout;
        if (host == null || host.getWidth() <= 0 || host.getHeight() <= 0) return null;
        host.getLocationOnScreen(mHostLocation);
        if (!mRoundedStyle) {
            return AppDrawerKeyboardSeparation.dockedCardRestFrame(host.getWidth(),
                host.getHeight(), hostBleedTopPx(), sheetsBandPx(), mHost.searchKeyboardMarginPx(),
                sideGapPx(mHost.searchKeyboardMarginPx()));
        }
        // The drawer keeps the dock's outer margin rather than inventing one — same preference,
        // same edge. The horizontal lerp is carried by the plane rect itself, whose seed left/right
        // are the dock's and whose open left/right are this inset.
        int dockInsetPx = mHost.dockLayout().horizontalInsetPx;
        float inset = sideGapPx(
            AppDrawerTransitionGeometry.resolveInsetPx(dockInsetPx, dockInsetPx, 1f));
        return new Frame(inset, hostBleedTopPx(), host.getWidth() - inset,
            host.getHeight() - sheetsBandPx());
    }

    /**
     * The rectangle the grid, the A–Z strip and the search field are laid out in with the keyboard
     * down: the open rect itself, under both Styles, so the content is sized for the card or panel
     * that shows it and never for a larger rectangle the glass then clips.
     *
     * @return null when there is no open rect yet
     */
    @Nullable
    private Frame resolveContentBaseRect(@Nullable Frame openRect) {
        return openRect;
    }

    /**
     * How far the drawer host reaches past the padded content root at the top.
     *
     * <p>The activity writes this as a negative margin from the same insets the strip is
     * sized by, once per inset change and never on the touch path. Reading them back here is how
     * the content finds the safe area again without a second copy of the same two numbers — and it
     * is why a host that was never bled (a test tree, an activity whose insets never arrived) falls
     * back to exactly the rectangle the drawer had before.
     */
    private float hostBleedTopPx() {
        ViewGroup.MarginLayoutParams margins = hostMargins();
        return margins == null ? 0f : Math.max(0f, -margins.topMargin);
    }

    /** The band at the screen's bottom the host reaches through, from the one owner. */
    private float sheetsBandPx() {
        return Math.max(0, mHost.sheetsBandPx());
    }

    @Nullable
    private ViewGroup.MarginLayoutParams hostMargins() {
        FrameLayout host = mHostLayout;
        if (host == null) return null;
        ViewGroup.LayoutParams params = host.getLayoutParams();
        return params instanceof ViewGroup.MarginLayoutParams
            ? (ViewGroup.MarginLayoutParams) params : null;
    }

    /**
     * The extra-keys row and the in-app keyboard, measured once.
     *
     * <p>A band that is not showing becomes a zero-height band pinned at the top of whichever band
     * <em>is</em> showing. That keeps both recipes honest with one keyboard or none: the default
     * style's combined slide adds no height for the missing band, and the rounded style's pin still
     * has a real edge to hold the captured gap against.
     */
    private void captureBands(@NonNull Frame dockRect) {
        captureBands(dockRect, false);
    }

    /**
     * @param resting measure each band where its layout puts it, ignoring the translation the
     *     choreography is holding it at: a re-capture with the plane open finds the bands pushed
     *     away, and the band the recipe needs is the one they rest in.
     */
    private void captureBands(@NonNull Frame dockRect, boolean resting) {
        // A keyboard that is down stands laid out below the screen and is cut by the stack's one
        // writer: it has no band to choreograph, and the drawer writes none of its properties.
        mKeyboardView = mHost.inAppKeyboardShown()
            ? mHost.findView(R.id.inapp_keyboard_container) : null;
        mKeyboardBandGone = false;
        Frame keyboard = isBandVisible(mKeyboardView)
            ? (resting ? restingFrameOf(mKeyboardView) : frameOf(mKeyboardView)) : null;
        // Read at the pull only: a keyboard the search raises later is the drawer's, not this.
        if (!resting) {
            mKeyboardUpAtPull = keyboard != null;
            mStayingKeyboardTaken = false;
        }
        // The card inside the keyboard band, at the band's resting place: the Floating scrim's hole
        // adds the band's live translation to it each frame.
        mKeyboardCardView = mHost.findView(R.id.inapp_keyboard_view_host);
        Frame card = keyboard != null && isBandVisible(mKeyboardCardView)
            ? frameOf(mKeyboardCardView) : null;
        if (card != null && mKeyboardView != null) {
            float dy = mKeyboardView.getTranslationY();
            card = new Frame(card.left, card.top - dy, card.right, card.bottom - dy);
        }
        mKeyboardCardFrame = card;
        mHasBands = keyboard != null;
        if (!mHasBands) {
            mExtraKeysBand = null;
            mKeyboardBand = null;
            mCapturedGapPx = 0f;
            return;
        }
        float pinTop = keyboard.top;
        // The gap the rounded recipe must hold constant: the 4dp topMargin plus stack spacing,
        // measured rather than assumed, because the dock's height scale moves it.
        mCapturedGapPx = Math.max(0f, pinTop - dockRect.bottom);
        // No key row stands over the keyboard any more: the recipe's row is an empty band on it.
        mExtraKeysBand = new AppDrawerAccessoryChoreography.Band(pinTop, 0f);
        mKeyboardBand = new AppDrawerAccessoryChoreography.Band(keyboard.top, keyboard.height());
    }

    /**
     * Whether the keyboard the bands were captured with has gone down with the drawer open (Back,
     * its hide key, a scroll): it has no band any more, as {@link #captureBands} has it for one
     * down at the pull, until a capture measures one again.
     */
    private boolean mKeyboardBandGone;

    /**
     * The keyboard's band view, or null once that keyboard has gone down: it is the stack's
     * writer's again, and the close moves none of it (pong 12-19: the close faded its empty glass
     * back in and slid it down over Home as a dark block).
     */
    @Nullable
    private View keyboardBandView() {
        return mKeyboardBandGone ? null : mKeyboardView;
    }

    private static boolean isBandVisible(@Nullable View view) {
        return view != null && view.getVisibility() == View.VISIBLE && view.getHeight() > 0;
    }

    /** A view's on-screen bounds, in host coordinates. */
    /**
     * The view the plane is seeded from. A rail or a lying-down row off the dock is its own
     * rectangle; anything else is the dock's glass. A seed that has not laid out — a rail with
     * nothing pinned, say — falls back to the dock rather than refusing the drag.
     */
    @Nullable
    private View seedView(@NonNull AppDrawerPullGeometry.Seed seed) {
        View view = null;
        switch (seed) {
            case RAIL: view = mHost.findView(R.id.place_apps_bar_host); break;
            case PLANK: view = mHost.findView(R.id.place_off_dock_plank_host); break;
            case DOCK:
            default: break;
        }
        if (view != null && view.getWidth() > 0 && view.getHeight() > 0) return view;
        View dock = mHost.findView(R.id.accessory_surface_host);
        if (dock != null && dock.getWidth() > 0 && dock.getHeight() > 0) return dock;
        // The sheet grows from the control bar, which it leaves where it is
        // ({@link #isControlBarSeed}).
        View bar = mHost.findView(R.id.control_bar);
        return bar != null && bar.getWidth() > 0 && bar.getHeight() > 0 ? bar : dock;
    }

    /** Whether the seed is Trmx's control bar: its rect only, never faded or lifted as v1's dock is. */
    private static boolean isControlBarSeed(@Nullable View seed) {
        return seed != null && seed.getId() == R.id.control_bar;
    }

    @Nullable
    private Frame frameOf(@Nullable View view) {
        if (view == null || mHostLayout == null) return null;
        view.getLocationOnScreen(mViewLocation);
        float left = mViewLocation[0] - mHostLocation[0];
        float top = mViewLocation[1] - mHostLocation[1];
        return new Frame(left, top, left + view.getWidth(), top + view.getHeight());
    }

    /** {@link #frameOf} against the host's location now, not the one captured at the pull. */
    @Nullable
    private Frame liveFrameOf(@NonNull View view) {
        FrameLayout host = mHostLayout;
        if (host == null) return null;
        host.getLocationOnScreen(mHostLocation);
        return frameOf(view);
    }

    /** {@link #frameOf} less the view's own vertical translation. */
    @Nullable
    private Frame restingFrameOf(@Nullable View view) {
        Frame frame = frameOf(view);
        if (frame == null) return null;
        float dy = view.getTranslationY();
        return new Frame(frame.left, frame.top - dy, frame.right, frame.bottom - dy);
    }

    /**
     * The built-in keyboard came up while the plane is open: the search raised it, on a place
     * where it was down when the drawer was pulled. The bands were measured at the pull with no
     * keyboard among them, so the reveal had nothing to bring up; they are measured again once
     * the keyboard is on screen, and the reveal then brings it up through the plane exactly as it
     * does a keyboard that was up before the drawer opened.
     *
     * <p>"On screen" means {@link View#VISIBLE} and laid out, not merely laid out: over glass the
     * keyboard's open reveal ({@code KeyboardGeometryChoreographer}) lays the container out
     * {@link View#INVISIBLE} and flips it to visible a frame or two later, once its backdrop is
     * ready. That flip changes no bounds, so a layout listener never hears it, and a measure taken
     * on the layout found no visible band: the reveal stayed at zero and the keyboard stayed
     * under the plane. The wait is a pre-draw check instead, which the flip's redraw reaches.
     */
    public void onBuiltInKeyboardRaised() {
        if (!mEngaged || mTextFieldSearch) return;
        View keyboard = mHost.findView(R.id.inapp_keyboard_container);
        if (keyboard == null) return;
        // The stack was frozen at the pull with the keyboard down, and a keyboard raised inside it
        // is measured against that height: whole rows cut off the bottom. It is laid out for the
        // keyboard once here, and the bands are measured on the layout that pass books.
        if (keyboard.getVisibility() != View.GONE) mHost.layOutAccessoryStackForRaisedKeyboard();
        if (isRaisedKeyboardMeasurable(keyboard.getVisibility(), keyboard.getHeight(),
                isLayoutPending(keyboard))) {
            stopAwaitingRaisedKeyboard();
            recaptureBandsForRaisedKeyboard();
            return;
        }
        if (mRaisedKeyboardWatch != null) return;
        // Never holds a frame back: the check only decides when to measure.
        mRaisedKeyboardWatch = com.termux.app.window.FirstLayout.beforeEachDrawUntil(keyboard, () -> {
            if (!mEngaged) {
                stopAwaitingRaisedKeyboard();
                return true;
            }
            if (isRaisedKeyboardMeasurable(keyboard.getVisibility(), keyboard.getHeight(),
                    isLayoutPending(keyboard))) {
                stopAwaitingRaisedKeyboard();
                recaptureBandsForRaisedKeyboard();
                return true;
            }
            return false;
        });
    }

    /**
     * Whether a keyboard the search raised can be measured into the bands: shown (not still
     * hidden behind its open reveal), with a height, and with no layout pending.
     */
    @VisibleForTesting
    static boolean isRaisedKeyboardMeasurable(int visibility, int heightPx,
                                              boolean layoutRequested) {
        return visibility == View.VISIBLE && heightPx > 0 && !layoutRequested;
    }

    /**
     * A layout pending anywhere above the keyboard, not only on it: the stack's resize books its
     * layout on the stack and its ancestors and leaves the keyboard's own flag clear while its
     * bounds are still the cut-off ones.
     */
    private static boolean isLayoutPending(@NonNull View keyboard) {
        return keyboard.isLayoutRequested() || keyboard.getRootView().isLayoutRequested();
    }

    /** The one pre-draw wait for {@link #onBuiltInKeyboardRaised}; gone on close. */
    private void stopAwaitingRaisedKeyboard() {
        com.termux.app.window.FirstLayout.Handle watch = mRaisedKeyboardWatch;
        mRaisedKeyboardWatch = null;
        if (watch != null) watch.cancel();
    }

    @Nullable private com.termux.app.window.FirstLayout.Handle mRaisedKeyboardWatch;

    private void recaptureBandsForRaisedKeyboard() {
        Frame dockRect = mDockRect;
        FrameLayout host = mHostLayout;
        if (!mEngaged || dockRect == null || host == null) return;
        boolean hadBands = mHasBands;
        float gap = mCapturedGapPx;
        host.getLocationOnScreen(mHostLocation);
        // The stack has been laid out for the keyboard, so the dock stands above it now: the gap
        // is measured against where the dock rests, and the close lands the plane there.
        Frame restingDock = restingDockRect();
        captureBands(restingDock != null ? restingDock : dockRect, true);
        // Without a dock to measure, a gap already known is kept rather than measured against the
        // dock rect of the pull, which the stack's relayout has left stale.
        if (restingDock == null && hadBands && mHasBands) mCapturedGapPx = gap;
        if (restingDock != null) {
            mRaisedKeyboardDockRect = restingDock;
            adoptRaisedKeyboardDockRect(mProgress.value);
        }
        retargetReveal();
        applyContentInsets();
        applyFrame(mProgress.value);
        kick();
    }

    /** The seed view where its layout puts it, less the lift; null when it is not showing. */
    @Nullable
    private Frame restingDockRect() {
        View dock = mAccessorySurface;
        if (dock == null || dock.getVisibility() != View.VISIBLE || dock.getWidth() <= 0
            || dock.getHeight() <= 0) return null;
        return restingFrameOf(dock);
    }

    /**
     * Takes on the dock rect measured for a raised keyboard once the plane is fully open. Below
     * that the plane's frame is still part dock, and swapping its seed would jump the plane.
     */
    private void adoptRaisedKeyboardDockRect(float progress) {
        Frame raised = mRaisedKeyboardDockRect;
        if (raised == null || progress < 1f) return;
        mDockRect = raised;
        mRaisedKeyboardDockRect = null;
    }

    /**
     * A close is starting: if it will put down a keyboard the search raised, the dock and the
     * keyboard go to their keyboard-down places with it rather than when it has finished.
     */
    private void beginLoweringIfKeyboardGoes() {
        if (mLowering || mPullDockRect == null || mTextFieldSearch || mImePinTopPx > 0f) return;
        mLowering = mHost.drawerCloseLowersKeyboard();
    }

    /** {@code -1} on the preference means "follow the rounded-surface token", as the dock's does. */
    private float resolveOpenRadiusPx() {
        // The drawer wears the Look's Corners.
        return dp(com.termux.app.chrome.SheetLook.sheets(mHost.preferences()).cornersDp);
    }

    /** The Dock rows, read once per open and handed to the grid. */
    private void applyDrawerSettings() {
        AppDrawerContentView content = mContent;
        if (content == null) return;
        content.setOpenOnlyMatch(DrawerSettings.openOnlyMatch(mHost.context()));
        // Default is the sheet's own rail, always there on the user's side; the other types keep
        // the strip the user chose, or none (AppDrawerArrangement).
        content.setAzSide(AppDrawerArrangement.azSide(mLayoutConfig.viewType,
            DrawerSettings.azSide(mHost.context())));
        // The search bar and the switch stand together, at the bottom in thumb reach or on top.
        boolean searchAtBottom = DrawerSettings.searchBottom(mHost.context());
        mSearchAtBottom = searchAtBottom;
        content.setCapsule(AppDrawerArrangement.capsule());
        content.setSearchAtBottom(searchAtBottom);
    }

    /** Raises the overlay and picks its backdrop material for this open. */
    /**
     * The drawer's tint opacity, 0..1: the sheets' glass (Global's at the sheets' floor, ADR 0031
     * section 2), floored with a frost as well
     * ({@link com.termux.app.chrome.SheetLook#drawer}), so a notice behind never reads through.
     * What {@link #prepareOverlay} paints the plane with.
     */
    public static float overlayOpacity(@Nullable TermuxAppSharedPreferences preferences) {
        if (preferences == null) return 0.5f;
        return com.termux.app.chrome.SheetLook.drawer(preferences).opacityPercent / 100f;
    }

    private void prepareOverlay() {
        FrameLayout host = mHostLayout;
        FrameLayout glass = mGlass;
        AppDrawerPlaneView plane = mPlane;
        if (host == null || glass == null || plane == null) return;
        TermuxAppSharedPreferences preferences = mHost.preferences();
        // Global's glass at the sheets' opacity floor (ADR 0031), Trmx's drawer too.
        com.termux.app.look.TrmxGlass.Worn sheets = com.termux.app.chrome.SheetLook.drawer(preferences);
        float opacity = overlayOpacity(preferences);
        int grain = preferences == null
            ? TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_DOCK_GLASS_GRAIN
            : sheets.grainPercent;
        int accent = MaterialColors.getColor(mHost.context(), androidx.appcompat.R.attr.colorPrimary,
            ContextCompat.getColor(mHost.context(), R.color.termux_primary));
        // Under Trmx the drawer's base also carries Trmx's Tint colour at its amount.
        int base = com.termux.app.chrome.SheetLook.tinted(sheets, mHost.context(), com.termux.app.chrome.GlassLook.of(preferences),
            InAppKeyboardPaletteFactory.resolveDockGlassBaseColor(mHost.context()), accent);
        plane.applyGlassMaterial(base, accent, opacity, grain);
        glass.setVisibility(View.VISIBLE);
        host.setVisibility(View.VISIBLE);
        applyDrawerSettings();
        // The plane's picture is opened by the caller once the drawer is engaged: the open's
        // Snapshot poses the settled scene (mSettledScene), which only an engaged drawer can pose.
        // Opened here, the first Snapshot recorded Home as it stood (the dock showing, no dim) and
        // the settled one replaced it, so the frost changed mid-open.
        prepareContent(plane);
        addHostLayoutListener();
    }

    /**
     * The grid, made ready for one open.
     *
     * <p>Every one of these is re-resolved rather than cached: the column count is a function of the
     * plane's width and the icon size of the density, so a rotation that reused the last open's
     * metrics would lay a portrait grid out in landscape. The catalogue is re-pushed for the same
     * reason a package change re-pushes it — {@code LauncherAppDataProvider.invalidate()} drops
     * pending callbacks, so nothing here may depend on a one-shot registration surviving.
     */
    private void prepareContent(@NonNull AppDrawerPlaneView plane) {
        AppDrawerContentView content = mContent;
        Frame contentRect = resolveContentBaseRect(mOpenRect);
        if (content == null || contentRect == null) return;
        content.setDock(mHost.suggestionBar());
        plane.setContentInsets(contentRect);
        mContentRect = contentRect;
        // Which keyboard the search will ask for is decided here, once per open, so a switch flipped
        // in Settings takes effect on the next pull and never mid-search.
        TermuxAppSharedPreferences preferences = mHost.preferences();
        mTextFieldSearch = preferences != null
            && preferences.isAppLauncherDrawerSearchAndroidKeyboardEnabled();
        mSearch.setTextFieldOwnsInput(mTextFieldSearch);
        content.setTextFieldSearch(mTextFieldSearch);
        // The remembered section goes in first and silently, so the type swap below builds the
        // right presentation once and nothing writes back the value just read.
        content.restoreSection(storedSection(preferences));
        content.setViewType(mLayoutConfig.viewType);
        content.setDrawerOpenForGlass(true);
        applyContentMetrics(content, contentRect, false);
        content.bind(LauncherAppDataProvider.getInstance(mHost.context()), mSearch);
        // Before the first frame, so the categories do not move under a row that arrives late.
        mCategoryNotice = content.refreshCategoryNotice();
        // Visible, but not yet interactive: interactivity is settle()'s to grant, and it grants it
        // from mOpen alone. The plane's own alpha-driven visibility flip on the content host keeps
        // this hidden until the sprout has actually reached it.
        content.setVisibility(View.VISIBLE);
        retargetReveal();
        startRevealForOpen();
    }

    /**
     * Docked's keyboard that was up at the pull stays up: the reveal starts at its target, so the
     * plane comes in as a card above the keyboard card and the dim runs round the keyboard from the
     * first frame. See {@link AppDrawerKeyboardSeparation#revealAtOpen}.
     */
    @VisibleForTesting
    void startRevealForOpen() {
        float start = AppDrawerKeyboardSeparation.revealAtOpen(keyboardStaysUp(), mReveal.target,
            mReveal.value);
        if (start == mReveal.value) return;
        mReveal.value = start;
    }

    @NonNull
    private static AppDrawerSection storedSection(@Nullable TermuxAppSharedPreferences preferences) {
        return preferences == null ? AppDrawerSection.APPS
            : AppDrawerSection.fromPreference(preferences.getAppLauncherDrawerSection());
    }

    /** The user moved between Default's sections: remember it, and size the section now shown. */
    @Override
    public void onSectionChanged(@NonNull AppDrawerSection section) {
        TermuxAppSharedPreferences preferences = mHost.preferences();
        if (preferences != null) preferences.setAppLauncherDrawerSection(section.preferenceValue);
        hideSearchKeyboardForSection(section);
        AppDrawerContentView content = mContent;
        // Default's pages are sized for both sections at once; a turn changes no metric.
        if (content != null && content.isDefaultPagesActive()) return;
        reapplyMetrics();
    }

    /**
     * The switch committed to {@code section} (the settle, so a drag that comes back never gets
     * here): Categories has no search field, so the keyboard goes the way a list drag sends it,
     * the query kept. A keyboard that was up before the drawer opened is the Terminal's and stays.
     */
    @VisibleForTesting
    void hideSearchKeyboardForSection(@NonNull AppDrawerSection section) {
        if (!AppDrawerSectionKeyboardPolicy.hidesKeyboard(section, searchKeyboardUp())) return;
        onListDragHidesKeyboard();
        // No scroll follows to report idle, so the once-per-scroll latch is released here.
        mSystemImeScrolledAway = false;
    }

    /** Whether the search keyboard is up and {@link #onListDragHidesKeyboard} would send it away. */
    private boolean searchKeyboardUp() {
        if (!mOpen) return false;
        if (mImePinTopPx > 0f) return true;
        return hasRevealableKeyboard() && !keyboardStaysUp() && mReveal.target > 0f;
    }

    /** Default's pages gave way to a search or came back: the grid's metrics differ between them. */
    @Override
    public void onPagesPresentationChanged() {
        reapplyMetrics();
    }

    private void reapplyMetrics() {
        AppDrawerContentView content = mContent;
        Frame rect = mContentRect != null ? mContentRect : resolveContentBaseRect(mOpenRect);
        if (content == null || rect == null) return;
        applyContentMetrics(content, rect, false);
        content.rebindCurrentResults();
    }

    /** Reconfigures the existing content tree; never enters styling/accessory/activity paths. */
    private void applyLayoutConfig() {
        AppDrawerContentView content = mContent;
        Frame rect = mContentRect != null ? mContentRect : resolveContentBaseRect(mOpenRect);
        if (content == null || rect == null) return;
        content.cancelTransientFolderState();
        // The strip's side and the chrome's place follow the type before it is laid out.
        applyDrawerSettings();
        content.setViewType(mLayoutConfig.viewType);
        applyContentMetrics(content, rect, false);
        content.rebindCurrentResults();
    }

    /**
     * Columns, rows and cell sizes for the rectangle the content is laid out in.
     *
     * <p>Every one of these is re-resolved rather than cached: the column count is a function of the
     * plane's width and the icon size of the density, so a rotation that reused the last open's
     * metrics would lay a portrait grid out in landscape. {@code heightOnly} is the keyboard coming
     * or going: the vertical grid's metrics are width-only and skip the rebind, the paged layouts
     * re-chunk their rows for the height that is left.
     */
    /**
     * The height the category cards are sized for: the content's keyboard-down height. The reveal
     * shortens the content rect above the keyboard, and sizing the cards from that squashed them.
     */
    @VisibleForTesting
    float categoryMetricsHeightPx(@NonNull Frame rect) {
        Frame base = resolveContentBaseRect(mOpenRect);
        return base == null ? rect.height() : Math.max(rect.height(), base.height());
    }

    /**
     * How far the content ends above the card's usable bottom, for the rectangle it is laid out in.
     * A rect shorter than the keyboard-down base is a keyboard being up (in-app or system). Under
     * both Styles the card ends where the rect does, above the navigation band, so nothing of it
     * runs under a bar. Read at the keyboard decision with the rest of the content's layout, never
     * per frame of the reveal.
     */
    @VisibleForTesting
    int resolveContentBottomInsetPx(@NonNull AppDrawerContentView content, @NonNull Frame rect) {
        Frame base = resolveContentBaseRect(mOpenRect);
        boolean keyboardUp = base != null && rect.bottom < base.bottom;
        return Math.round(AppDrawerContentInsetPolicy.contentBottomInsetPx(rect.bottom, rect.bottom,
            0f, keyboardUp, content.contentInsetPx()));
    }

    private void applyContentMetrics(@NonNull AppDrawerContentView content, @NonNull Frame rect,
                                     boolean heightOnly) {
        // First: the page rows are sized from the pager's usable height, which this inset decides.
        content.setBottomInsetPx(resolveContentBottomInsetPx(content, rect));
        content.setCardCornerRadiusPx(mOpenRadiusPx);
        float labelHeightPx = resolveCellLabelHeightPx();
        AppDrawerLayoutConfig config = mLayoutConfig;
        // Default is whichever of the two its section shows, sized exactly as that type is.
        // Default's pages size both renderers at once: the grid as the Vertical type with the strip
        // subtracted, the categories as their own type. Only a search in Categories takes the grid
        // at full width.
        boolean pages = content.isDefaultPagesActive();
        switch (content.presentedType()) {
            case VERTICAL:
                if (heightOnly && !pages) return;
                if (!heightOnly) {
                    content.setVerticalMetrics(AppDrawerGridMetrics.resolve(rect.width()
                        - AppDrawerRopeMetrics.resolveColumnWidthPx(mDensity), mDensity,
                        labelHeightPx, config.verticalColumns, config.iconSizeDp));
                }
                if (pages) applyCategoryMetrics(content, rect, labelHeightPx, config, heightOnly);
                break;
            case HORIZONTAL:
                content.setHorizontalMetrics(AppDrawerHorizontalGridMetrics.resolve(rect.width(),
                    content.horizontalPagerUsableHeight(rect.height()), mDensity, labelHeightPx,
                    config.horizontalColumns, config.horizontalRows, config.iconSizeDp));
                if (heightOnly) content.rebindCurrentResults();
                break;
            case CATEGORIES:
                if (pages) {
                    // Categories settled on Default's pages: the grid beside it is still Apps'.
                    if (!heightOnly) {
                        content.setVerticalMetrics(AppDrawerGridMetrics.resolve(rect.width()
                            - AppDrawerRopeMetrics.resolveColumnWidthPx(mDensity), mDensity,
                            labelHeightPx, config.verticalColumns, config.iconSizeDp));
                    }
                } else {
                    // Category search temporarily reuses the shipped vertical grid at full width.
                    // It gets AUTO geometry here and deliberately reads no vertical grid preference.
                    content.setVerticalMetrics(AppDrawerGridMetrics.resolve(rect.width(), mDensity,
                        labelHeightPx, 0, config.iconSizeDp));
                }
                applyCategoryMetrics(content, rect, labelHeightPx, config, heightOnly);
                break;
        }
    }

    private void applyCategoryMetrics(@NonNull AppDrawerContentView content, @NonNull Frame rect,
                                      float labelHeightPx, @NonNull AppDrawerLayoutConfig config,
                                      boolean heightOnly) {
        SuggestionBarView dock = mHost.suggestionBar();
        int budget = dock == null ? 6 * 1024 * 1024 : dock.getRenderedIconCacheBudgetBytes();
        // Sized for the keyboard-down card, never for the space the keyboard leaves: the
        // category cards keep their shape and size and scroll inside the shortened card.
        content.setCategoryMetrics(AppDrawerCategoryGridMetrics.resolve(rect.width(),
            content.horizontalPagerUsableHeight(categoryMetricsHeightPx(rect)), mDensity,
            resolveCategoryTileHeadingHeightPx(), labelHeightPx, mOpenRadiusPx, budget,
            config.categoryColumns, config.iconSizeDp));
        if (heightOnly) content.rebindCurrentResults();
    }

    /**
     * The height of one cell's single-line label, at the user's font scale.
     *
     * <p>Measured off a {@link Paint} rather than by inflating and measuring a {@code TextView}:
     * the cell's label sets {@code includeFontPadding(false)}, so its single-line height is exactly
     * the font's descent minus its ascent, and this runs once per open instead of laying a throwaway
     * view out.
     */
    private float resolveCellLabelHeightPx() {
        Paint paint = new Paint();
        paint.setTextSize(AppDrawerAppsAdapter.LABEL_TEXT_SP
            * mHost.context().getResources().getDisplayMetrics().scaledDensity);
        // The whole-pixel metrics a TextView lays its line out with (ascent floored, descent
        // ceiled): the float ones come up to two pixels short, and the bead's bottom then clamps.
        Paint.FontMetricsInt metrics = paint.getFontMetricsInt();
        return metrics.descent - metrics.ascent;
    }

    /**
     * The tile heading is 13sp, independently of the expanded app rows' 11sp labels.
     *
     * <p>One line-height, not two. The band was two because "Communication &amp; Social" was
     * expected to wrap, but at the shipped two-column width nothing does, so every card carried an
     * empty line between its title and its icons. The label is ellipsized to one line instead.
     */
    private float resolveCategoryTileHeadingHeightPx() {
        Paint paint = new Paint();
        paint.setTextSize(AppDrawerCategoryTileView.HEADING_TEXT_SP
            * mHost.context().getResources().getDisplayMetrics().scaledDensity);
        Paint.FontMetrics metrics = paint.getFontMetrics();
        return metrics.descent - metrics.ascent;
    }

    private void addHostLayoutListener() {
        FrameLayout host = mHostLayout;
        if (host == null || mHostLayoutListener != null) return;
        mHostLayoutListener = (v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom)
            -> onHostLayoutChanged();
        host.addOnLayoutChangeListener(mHostLayoutListener);
    }

    private void removeHostLayoutListener() {
        FrameLayout host = mHostLayout;
        if (host == null || mHostLayoutListener == null) return;
        host.removeOnLayoutChangeListener(mHostLayoutListener);
        mHostLayoutListener = null;
    }

    /**
     * Recomputes <em>only</em> the open rect. Not the bands, not the gap, not the dock rect: those
     * are frozen for the life of the transition on purpose, and a layout pass provoked by the system
     * IME rising is precisely the moment re-reading them would bake the transforms already applied
     * into their captured tops.
     */
    private void onHostLayoutChanged() {
        if (!mEngaged) return;
        Frame openRect = resolveOpenRect();
        if (openRect == null || openRect.equals(mOpenRect)) return;
        mOpenRect = openRect;
        applyContentInsets();
        applyFrame(mProgress.value);
    }

    /**
     * The plane's glass is the glass every other surface wears
     * ({@link com.termux.app.chrome.PanelBackdrop}): while the glass service grants the
     * card Live, the recorder's backdrop layers (the stored frame as ground, the pages, and what is
     * beneath in the window, live) at the card's own blur, the dock's; otherwise the crop of the
     * shared pre-blurred wallpaper frame that stands beneath it, as the dock shows. Without the crop
     * (dock blur off, a live wallpaper) the plane is simply tinted glass.
     */
    private void applyBackdropMaterial() {
        ImageView frost = mHost.findView(R.id.app_drawer_wallpaper_backdrop);
        View blur = mHost.findView(R.id.app_drawer_blur);
        // An opaque plane (Trmx's sheets) shows nothing under it: no frost or picture is taken or
        // held for it (round 5 review P3-1).
        boolean opaque = overlayOpacity(mHost.preferences()) >= 1f;
        if (opaque && frost != null) {
            if (frost.getDrawable() != null) frost.setImageDrawable(null);
            if (frost.getVisibility() != View.GONE) frost.setVisibility(View.GONE);
        }
        boolean frosted = !opaque && frost != null && mHost.applyWallpaperFrost(frost);
        if (!(blur instanceof ImageView)) return;
        if (mBackdrop == null) {
            mBackdrop = new com.termux.app.chrome.PanelBackdrop((ImageView) blur, blur);
            mBackdrop.setScene(mSettledScene);
            // The scene dim is the host's background: beneath the glass on screen, but a recording
            // holds only the views beneath, so the picture wears the settled dim itself.
            mBackdrop.setVeil(com.termux.app.GlassBackdropTint.colorFor(1f));
            mBackdrop.setKindListener(kind -> mHost.onDrawerGlassKindChanged());
        }
        TermuxAppSharedPreferences preferences = mHost.preferences();
        boolean wallpaperMode = preferences != null && preferences.isUseSystemWallpaperEnabled();
        boolean wanted = !opaque && (frosted || !wallpaperMode);
        if (wanted) blur.setVisibility(View.VISIBLE);
        // Not Live: the entry stays, so a policy event that grants Live puts the layers up; the
        // surface draws nothing over the stored frame until then.
        // The card's blur is the dock's, the stored frame's radius the layers' ground is cut at.
        boolean pictured = wanted && mBackdrop.open(com.termux.shared.view.ViewUtils.dpToPx(
            mHost.context(), Math.max(0, mHost.drawerSearchGlassBlurDp())));
        if (!wanted) {
            mGlassCovering = false;
            mBackdrop.close();
            blur.setVisibility(View.GONE);
        }
        // The content waits for the picture under it (AppDrawerContentGate).
        startContentGate(!pictured || mBackdrop.pictureUp());
    }

    /** The content's share of the material: see {@link AppDrawerContentGate}. */
    private float mContentGate = 1f;
    private float mContentGateElapsedS;

    @VisibleForTesting
    void startContentGate(boolean materialUp) {
        mContentGate = materialUp ? 1f : 0f;
        mContentGateElapsedS = 0f;
        AppDrawerPlaneView plane = mPlane;
        if (plane != null) plane.setContentGate(mContentGate);
        if (!materialUp) kick();
    }

    /** One frame of the gate; true while it still needs frames. */
    @VisibleForTesting
    boolean stepContentGate(float dtS) {
        if (mContentGate >= 1f) return false;
        mContentGateElapsedS += dtS;
        com.termux.app.chrome.PanelBackdrop backdrop = mBackdrop;
        mContentGate = AppDrawerContentGate.step(mContentGate,
            backdrop == null || backdrop.pictureUp(), mContentGateElapsedS, dtS);
        AppDrawerPlaneView plane = mPlane;
        if (plane != null) plane.setContentGate(mContentGate);
        return mContentGate < 1f;
    }

    // ------------------------------------------------------------------ per-frame

    /**
     * The single writer of the transition. Order matters only in that the plane frame is resolved
     * first — the rounded accessory recipe pins the keyboard to its bottom edge.
     */
    private void applyFrame(float progress) {
        applyFrameNow(progress);
        if (!mCapturingSettledScene) payKeyboardDownIfSlidAway();
    }

    /**
     * A keyboard the scroll sent away goes down for real once the reveal has slid it all the way
     * out ({@link Host#keyboardScrolledAway}): before that the keyboard, its keys still on it,
     * carries the bar down on the drawer's own frames. Round 6: a list drag put it down at once,
     * its keys vanished, and its layout landed while the bar was still riding the empty card.
     */
    private boolean mKeyboardDownOwed;

    /** Puts the keyboard down for real once it is slid away; a reveal sent back up keeps it. */
    private void payKeyboardDownIfSlidAway() {
        if (!mKeyboardDownOwed) return;
        if (mReveal.target > 0f) {
            mKeyboardDownOwed = false;
            mKeyboardDownByHand = false;
            return;
        }
        if (revealFraction() > 0f) return;
        payKeyboardDown();
    }

    /** The owed keyboard goes down for real, as the hand or the scroll asked. */
    private void payKeyboardDown() {
        mKeyboardBandGone = true;
        boolean byHand = mKeyboardDownByHand;
        mKeyboardDownOwed = false;
        mKeyboardDownByHand = false;
        if (byHand) mHost.keyboardPutDownByHand();
        else mHost.keyboardScrolledAway();
    }

    /** The keyboard owed down was put down by hand, not scrolled away. */
    private boolean mKeyboardDownByHand;

    /**
     * The keyboard put down by hand (Back, its hide key) while the drawer is open. A built-in
     * keyboard the drawer's reveal holds up slides out on the reveal, its keys on it, as a list
     * drag sends it, and goes down for real once it is out ({@link Host#keyboardPutDownByHand}).
     * Hidden straight away instead, its state went down while the frozen stack and the reveal kept
     * it on screen (emulator, 12-02). The search, its focus and its query stay for the next press.
     *
     * @return true when the drawer took it (or is already sending it); false when the drawer
     *     holds no built-in keyboard up (shut, the system keyboard's search, a text-field search,
     *     a keyboard already under the plane) and the caller puts it down itself
     */
    public boolean putKeyboardDownByHand() {
        if (!mOpen || mContent == null || mImePinTopPx > 0f || !hasRevealableKeyboard()) return false;
        if (mKeyboardDownOwed) {
            mKeyboardDownByHand = true;
            return true;
        }
        if (mReveal.target <= 0f) {
            // Not revealed, so the caller puts it down itself: its band goes with it.
            mKeyboardBandGone = true;
            return false;
        }
        // A keyboard up before the pull is the drawer's to send from here, as under the bar's scroll.
        if (staysUpAtPull()) mStayingKeyboardTaken = true;
        mKeyboardDownByHand = true;
        finishKeyboardScrollAway();
        return true;
    }

    /** A keyboard put down by hand or scrolled away is still sliding out; it is going, not up. */
    public boolean isKeyboardGoingDown() {
        return mKeyboardDownOwed;
    }

    private void applyFrameNow(float progress) {
        AppDrawerPlaneView plane = mPlane;
        Frame dockRect = mDockRect;
        Frame openRect = mOpenRect;
        if (plane == null || mHostLayout == null || dockRect == null || openRect == null) return;
        float p = AppDrawerTransitionGeometry.clamp01(progress);
        // Never from the settled-scene capture's p = 1: adopting the seed there would move the
        // plane of the frame actually shown.
        if (mRaisedKeyboardDockRect != null && p >= 1f && !mCapturingSettledScene) {
            adoptRaisedKeyboardDockRect(p);
            dockRect = mDockRect;
        }

        // A close that has come back to rest open is no longer putting the keyboard down.
        if (mLowering && p >= 1f && mOpen && !mDragging && !mCapturingSettledScene)
            mLowering = false;
        Frame pullDock = mPullDockRect;
        boolean lowering = mLowering && pullDock != null;
        // Where the dock is laid out now: above the raised keyboard once the stack was laid out
        // for it, whether or not the plane's seed has taken that rect on yet.
        Frame laidOutDock = mRaisedKeyboardDockRect != null ? mRaisedKeyboardDockRect : dockRect;
        float stackOffset = lowering
            ? AppDrawerKeyboardLowering.offsetPx(laidOutDock.top, pullDock.top, p) : 0f;
        float seedOffset = lowering
            ? AppDrawerKeyboardLowering.offsetPx(dockRect.top, pullDock.top, p) : 0f;
        float keyboardExit = lowering && mKeyboardBand != null
            ? AppDrawerKeyboardLowering.keyboardExitPx(mKeyboardBand.topPx,
                mHostLayout.getHeight(), p) : 0f;

        float lift = -mLiftPx * AppDrawerTransitionGeometry.dockLiftFraction(p);
        // The search keyboard's reveal only ever shortens the plane from the bottom. At k = 0 this
        // is skipped entirely, so an open drawer with nothing typed into it draws the same rectangle
        // it drew in B-1 — down to the allocation, which is why the branch is on k and not on
        // whether a keyboard exists.
        float k = revealFraction();
        if (lowering) k = AppDrawerKeyboardLowering.reveal(k, p);
        // Docked's card wears the pane's corners all round in every frame, the pull and the close
        // included; Floating's panel grows its radius from the capsule's.
        float openRadiusPx = AppDrawerKeyboardSeparation.openRadiusPx(mRoundedStyle,
            mOpenRadiusPx, mHost.searchKeyboardCornerRadiusPx());
        mCurrentRadiusPx = mRoundedStyle
            ? AppDrawerTransitionGeometry.resolveRadiusPx(mSeedRadiusPx, openRadiusPx, p)
            : openRadiusPx;
        // Either style slides the drawer's own keyboard as a card (never faded: see
        // AppDrawerKeyboardSeparation.keyboardSlidePx), open or closing, and the card's bottom
        // rides one gap above the keyboard's live top. A lowering close drives the same slide
        // through its own reveal (AppDrawerKeyboardLowering.reveal), so the keyboard leaves on the
        // close's frames; its exit is that slide, never added to it. A keyboard that was up before
        // the pull stays where it is. A system keyboard keeps the band recipe.
        boolean keyboardSlides = k > 0f && mKeyboardBand != null && !keyboardStaysUp()
            && mImePinTopPx <= 0f;
        float keyboardSlidePx = keyboardSlides
            ? AppDrawerKeyboardSeparation.keyboardSlidePx(mHostLayout.getHeight(),
                mKeyboardBand.topPx, k)
            : 0f;
        // What rides the keyboard moves first; the rest's bottom then follows the band as drawn.
        // A band the drawer moves is told at every reveal, its slide at 0 being all of it (gone):
        // the frame a scroll's dismissal ends on, before the keyboard goes down for real, already
        // stands at the keyboard-down rest.
        boolean bandMoves = mKeyboardBand != null && hasRevealableKeyboard() && !keyboardStaysUp()
            && mImePinTopPx <= 0f;
        mHost.keyboardBandSlid(!bandMoves ? -1f : keyboardSlides ? keyboardSlidePx
            : AppDrawerKeyboardSeparation.keyboardSlidePx(mHostLayout.getHeight(),
                mKeyboardBand.topPx, k));
        Frame frame = AppDrawerTransitionGeometry.resolvePlaneFrame(dockRect, openRect, p,
            lift + seedOffset);
        boolean scrimAroundKeyboard = scrimRunsAroundKeyboard(k,
            mImePinTopPx > 0f, mKeyboardCardFrame != null);
        if (!mRoundedStyle) {
            // Docked is the card in every frame, at rest and through the pull, the release, a
            // cancelled pull and every close: the card's sides and corners, its bottom where the
            // keyboard puts it now (one gap above the keyboard's live top while it slides, else
            // the keyboard-down rest), only its top moving with p from the dock's toward the
            // card's. One owner, dockedCardFrame at full reveal, for every phase.
            float rest = openRect.bottom;
            float bottom = rest;
            if (k > 0f) {
                bottom = keyboardSlides
                    ? AppDrawerKeyboardSeparation.cardBottomOverKeyboardPx(rest,
                        pinTopPx() + keyboardSlidePx, planeGapPx())
                    : AppDrawerKeyboardSeparation.cardBottomPx(rest, pinTopPx() + keyboardExit,
                        planeGapPx(), k);
            }
            frame = AppDrawerKeyboardSeparation.dockedCardFrame(frame, mHostLayout.getWidth(),
                sideGapPx(mHost.searchKeyboardMarginPx()), dockedCardTopPx(), bottom, 1f);
        } else if (k > 0f) {
            // A keyboard that stays is a fixed floor: the panel rests one gap above it and, on the
            // way to and from the capsule, never reaches below its own frame.
            float bottom = keyboardStaysUp() || keyboardSlides
                ? AppDrawerKeyboardSeparation.cardBottomOverKeyboardPx(frame.bottom,
                    pinTopPx() + (keyboardSlides ? keyboardSlidePx : keyboardExit), planeGapPx())
                : AppDrawerKeyboardSeparation.cardBottomPx(frame.bottom,
                    pinTopPx() + keyboardExit, planeGapPx(), k);
            frame = new Frame(frame.left,
                AppDrawerKeyboardSeparation.revealPlaneTopPx(mRoundedStyle, frame.top,
                    mCurrentRadiusPx),
                frame.right, bottom);
        }
        if (k > 0f) {
            float pinTop = pinTopPx() + keyboardExit;
            // The scene dim is the host's background and the host covers the whole screen, keyboard
            // included. Clipped to the edge the reveal is uncovering, so the keyboard comes back at
            // its own brightness rather than under the drawer's shade. Around the built-in keyboard
            // the dim runs on below and around its card instead, with the card cut out of it (the
            // scrim's hole, below): the plane never reaches below this clip, so the clip only ever
            // decided the dim's extent.
            if (scrimAroundKeyboard) {
                if (mHostClipped) {
                    mHostLayout.setClipBounds(null);
                    mHostClipped = false;
                }
            } else {
                mHostClipScratch.set(0, 0, mHostLayout.getWidth(), Math.round(
                    AppDrawerTransitionGeometry.resolveRevealClipBottom(mHostLayout.getHeight(),
                        pinTop, k)));
                mHostLayout.setClipBounds(mHostClipScratch);
                mHostClipped = true;
            }
        } else if (mHostClipped) {
            mHostLayout.setClipBounds(null);
            mHostClipped = false;
        }
        plane.setFrame(frame, mCurrentRadiusPx, p);
        if (mGlass != null) mGlass.invalidateOutline();
        applyRopeVisibleBottom(frame, k);

        // Inverted standardized dim: the scene behind the drawer (terminal, dock) darkens with
        // the drawer's own spring while the glass keeps its opacity. setBackgroundColor reuses
        // the host's ColorDrawable after the first frame, so this stays allocation-free. Around a
        // Floating keyboard card the same colour is painted by the scrim with the card cut out.
        // Never through a null background: a background arriving on a view that had none requests
        // a layout, and the swap between the two drawables (same zero minimum size, no padding)
        // does not.
        if (!scrimAroundKeyboard) {
            mHostLayout.setBackgroundColor(com.termux.app.GlassBackdropTint.colorFor(p));
        }

        // Glass handoff: the host carries the fade so the frost/blur pane and the painted slab
        // cross over as one surface.
        float handoff = AppDrawerTransitionGeometry.ramp(p, 0f, GLASS_FADE_END);
        mHostLayout.setAlpha(handoff);
        applyAlpha(mAccessorySurface, 1f - handoff);

        // The hop belongs to the dock, not to its rows: the glass takes the same lift the plane's
        // seed rect takes, so the two rectangles the hand-off cross-fades stay identical and every
        // row standing on the glass rises with it instead of off it. Never
        // accessory_stack_container: applyDockImeOffset owns that view's translationY, and writing
        // it here makes the dock jump by the IME lift.
        applyGroupTranslationY(mDockLiftGroup, lift + stackOffset);

        applyGroupAlpha(mDockRowFadeGroup,
            1f - AppDrawerTransitionGeometry.ramp(p, ROW_FADE_START, ROW_FADE_END));

        // The built-in keyboard's bands come back with the reveal only when they are what is being
        // revealed; under a system keyboard they stay where the plane pushed them.
        applyAccessoryBands(p, frame.bottom, mImePinTopPx > 0f ? 0f
                : AppDrawerKeyboardSeparation.bandRevealFraction(keyboardStaysUp(), k),
            stackOffset, keyboardExit, lowering);
        // The drawer's own keyboard: its whole card, at full opacity, slid as one.
        if (keyboardSlides) applyBand(keyboardBandView(), keyboardSlidePx, 0f, 1f);
        // After the bands: the hole follows the keyboard card where this frame has put it.
        if (scrimAroundKeyboard) applyKeyboardScrim(p);
        applyStatusBand(p);
        mHost.setHomeContentAlpha(AppDrawerHomeCoverPolicy.homeAlpha(p));

        AppDrawerDockChoreographyTarget target = mDockTarget;
        if (target != null) target.setDrawerTransitionProgress(p);
        // Not the settled-scene capture's p = 1: that is a picture of the open drawer, not a frame.
        if (!mCapturingSettledScene) mHost.onDrawerSheetFraction(handoff, p);
    }

    /**
     * The A–Z strip's letters spread over the part of the card above its moving bottom. The content
     * is laid out once, at the keyboard decision, for where the card comes to rest; while the reveal
     * carries the bottom there, the strip redistributes in draw from
     * {@link AppDrawerRopeMetrics#visibleTrackHeightPx}, so no layout runs per frame. Without a
     * reveal nothing cuts it: the open's own motion never squeezes the letters.
     */
    private void applyRopeVisibleBottom(@NonNull Frame frame, float reveal) {
        AppDrawerContentView content = mContent;
        Frame rect = mContentRect;
        if (content == null) return;
        content.setRopeVisibleBottomPx(reveal > 0f && rect != null
            ? frame.bottom - rect.top : Float.POSITIVE_INFINITY);
    }

    /**
     * The reveal, clamped and gated on there being an in-app keyboard to reveal.
     *
     * <p>Without a keyboard band the fallback channel is the system IME, which is a window of its
     * own that the plane cannot pin itself to — {@code pinTop} would be a band that does not exist —
     * so the reveal stays at zero and the plane keeps its full rectangle.
     */
    private float revealFraction() {
        if (!hasRevealableKeyboard()) return 0f;
        return AppDrawerTransitionGeometry.clamp01(mReveal.value);
    }

    /**
     * Whether the built-in keyboard keeps its place for the whole open and close: see
     * {@link AppDrawerKeyboardSeparation#keyboardStaysUp}.
     */
    private boolean keyboardStaysUp() {
        return !mStayingKeyboardTaken && staysUpAtPull();
    }

    /** {@link AppDrawerKeyboardSeparation#keyboardStaysUp} for the keyboard as it was at the pull. */
    private boolean staysUpAtPull() {
        return AppDrawerKeyboardSeparation.keyboardStaysUp(mRoundedStyle, mImePinTopPx > 0f,
            mTextFieldSearch, mKeyboardUpAtPull);
    }

    /**
     * A keyboard up before the drawer opened was taken by a scroll down the list
     * ({@link Host#scrollPutsKeyboardDown}): from then on it is the drawer's, and goes as a keyboard
     * the search raised goes, then down for real ({@link Host#keyboardScrolledAway}).
     */
    private boolean mStayingKeyboardTaken;

    /** The scroll takes a keyboard that was up at the pull, where the host puts it down on a scroll. */
    private void takeStayingKeyboardForScroll() {
        if (mStayingKeyboardTaken || !staysUpAtPull() || !mHost.scrollPutsKeyboardDown()) return;
        mStayingKeyboardTaken = true;
    }

    /** Whether the built-in keyboard was up when the drawer was pulled; false once it is shut. */
    public boolean keyboardWasUpAtPull() {
        return mEngaged && mKeyboardUpAtPull;
    }

    /** Set at the pull's band capture: the built-in keyboard was up before the drawer opened. */
    private boolean mKeyboardUpAtPull;

    private boolean hasRevealableKeyboard() {
        if (mImePinTopPx > 0f) return true;
        return !mTextFieldSearch && mHasBands && mExtraKeysBand != null && mKeyboardBand != null
            && mKeyboardBand.heightPx > 0f;
    }

    /** The edge the plane shortens to: the system keyboard's top when it is up, else the band's. */
    private float pinTopPx() {
        return mImePinTopPx > 0f ? mImePinTopPx : capturedPinTopPx();
    }

    /**
     * The air between the plane and the keyboard. The built-in keyboard's is the terminal pane's
     * gap, so the drawer stands off the keyboard as the pane does on the Terminal; the system
     * keyboard keeps its own.
     */
    private float revealGapPx() {
        if (mImePinTopPx > 0f) return dp(IME_GAP_DP);
        return AppDrawerKeyboardSeparation.revealGapPx(mHost.searchKeyboardGapPx(), mCapturedGapPx);
    }

    /** The sheet's side gap: Trmx's {@link SheetSideGap} when the host gives one, else {@code otherPx}. */
    private float sideGapPx(float otherPx) {
        float gap = mHost.sheetSideGapPx();
        return gap >= 0f ? gap : otherPx;
    }

    /** Docked's card top: {@link AppDrawerKeyboardSeparation#dockedCardTopPx}. */
    private float dockedCardTopPx() {
        return AppDrawerKeyboardSeparation.dockedCardTopPx(hostBleedTopPx(),
            mHost.searchKeyboardMarginPx());
    }

    /** The air the plane ends above the keyboard: {@link AppDrawerKeyboardSeparation#planeGapPx}. */
    private float planeGapPx() {
        return AppDrawerKeyboardSeparation.planeGapPx(mRoundedStyle, mImePinTopPx > 0f,
            revealGapPx(), mHost.searchKeyboardMarginPx());
    }

    /** The captured keyboard top; the plane covers the terminal extra-keys band above this edge. */
    private float capturedPinTopPx() {
        AppDrawerAccessoryChoreography.Band keyboard = mKeyboardBand;
        return keyboard == null ? 0f : keyboard.topPx;
    }

    /** The Floating scrim, made on first use. */
    @Nullable private AppDrawerScrimDrawable mScrim;
    /** The keyboard card's resting rect in host coordinates; null when no keyboard was measured. */
    @Nullable private Frame mKeyboardCardFrame;
    @Nullable private View mKeyboardCardView;
    private final android.graphics.RectF mScrimHoleScratch = new android.graphics.RectF();

    /**
     * Whether the scene dim runs below and around the keyboard rather than stopping at its top:
     * while the built-in keyboard is being revealed, once its card has been measured, under either
     * Style. The keyboard card's own corners then show the dimmed wallpaper the drawer card stands
     * on, not the bare one. A system keyboard keeps the clip at its top.
     */
    @VisibleForTesting
    static boolean scrimRunsAroundKeyboard(float reveal, boolean systemIme, boolean cardMeasured) {
        return reveal > 0f && !systemIme && cardMeasured;
    }

    /** The dim over the whole host, the keyboard card cut out where this frame has put it. */
    @VisibleForTesting
    void applyKeyboardScrim(float p) {
        FrameLayout host = mHostLayout;
        Frame card = mKeyboardCardFrame;
        if (host == null || card == null) return;
        if (mScrim == null) mScrim = new AppDrawerScrimDrawable();
        if (host.getBackground() != mScrim) host.setBackground(mScrim);
        mScrim.setColor(com.termux.app.GlassBackdropTint.colorFor(p));
        // Where the card stands now, every translation above it included; the resting rect plus
        // the band's translation only when it cannot be read (not attached).
        View cardView = mKeyboardCardView;
        Frame live = cardView != null && cardView.isAttachedToWindow() && isBandVisible(cardView)
            ? liveFrameOf(cardView) : null;
        if (live != null) {
            mScrimHoleScratch.set(live.left, live.top, live.right, live.bottom);
        } else {
            float dy = mKeyboardView == null ? 0f : mKeyboardView.getTranslationY();
            mScrimHoleScratch.set(card.left, card.top + dy, card.right, card.bottom + dy);
        }
        float radius = mHost.inAppKeyboardCardRadiusPx();
        // Docked's keyboard runs off the bottom of the screen with square corners there: the hole
        // runs one radius past it, so only its top corners are cut round.
        if (!mRoundedStyle) mScrimHoleScratch.bottom += Math.max(0f, radius);
        mScrim.setHole(mScrimHoleScratch, radius);
    }

    /**
     * @param stackOffsetPx   the extra keys' way to their keyboard-down place, as the dock's
     * @param keyboardExitPx  the keyboard's way out under a close that puts it down
     */
    private void applyAccessoryBands(float p, float planeBottomPx, float reveal,
                                     float stackOffsetPx, float keyboardExitPx, boolean lowering) {
        if (!mHasBands || mExtraKeysBand == null || mKeyboardBand == null) return;
        AppDrawerAccessoryChoreography.Result result = AppDrawerAccessoryChoreography.resolve(
            mRoundedStyle, p, mExtraKeysBand, mKeyboardBand, mCapturedGapPx, planeBottomPx);
        // Byte-identical to `result` at reveal 0, so this is unconditional rather than branched.
        result = AppDrawerAccessoryChoreography.blendTowardIdentity(result, reveal);
        applyBand(keyboardBandView(), result.keyboardTranslationY + keyboardExitPx,
            result.keyboardClipTopPx, lowering
                ? AppDrawerKeyboardLowering.keyboardAlpha(result.keyboardAlpha, p)
                : result.keyboardAlpha);
    }

    /**
     * The top band, on the same three channels the bottom ones use. Skipped entirely when no bar
     * was captured — the plane still grows to the host's top edge either way.
     */
    private void applyStatusBand(float p) {
        AppDrawerAccessoryChoreography.Band band = mStatusBand;
        if (band == null) return;
        AppDrawerStatusBandChoreography.Result result = AppDrawerStatusBandChoreography.resolve(
            p, band.heightPx, mStatusCompactHeightPx);
        applyBand(mStatusBarView, result.translationY, result.clipTopPx, result.alpha);
        // The inset strip is that same pane's glass continued above it, so it leaves on the pane's
        // own fade and on nothing else: its height and its translation are the activity's, written
        // from the status inset, and a transform here would drop it back over the terminal. The
        // plane covers the strip outright at p = 1 — it is the later sibling — but the plane's top
        // edge does not arrive until then, and a bright band standing over a darkening scene for
        // the whole transition is the thing being fixed.
        applyAlpha(mStatusInsetStripView, result.alpha);
    }

    /**
     * One band, one frame: a translation, a top clip and an alpha. The clip is what shrinks the
     * rounded style's capsule without touching its layout — and therefore without disturbing the
     * padding inside it.
     */
    private void applyBand(@Nullable View view, float translationY, float clipTopPx, float alpha) {
        if (view == null) return;
        view.setTranslationY(translationY);
        view.setAlpha(alpha);
        if (clipTopPx <= 0f) {
            view.setClipBounds(null);
            return;
        }
        int top = Math.min(view.getHeight(), Math.round(clipTopPx));
        mClipScratch.set(0, top, view.getWidth(), view.getHeight());
        view.setClipBounds(mClipScratch);
    }

    private static void applyAlpha(@Nullable View view, float alpha) {
        if (view != null) view.setAlpha(alpha);
    }

    private static void applyTranslationY(@Nullable View view, float translationY) {
        if (view != null) view.setTranslationY(translationY);
    }

    private static void applyGroupAlpha(@Nullable View[] group, float alpha) {
        if (group == null) return;
        for (View view : group) applyAlpha(view, alpha);
    }

    private static void applyGroupTranslationY(@Nullable View[] group, float translationY) {
        if (group == null) return;
        for (View view : group) applyTranslationY(view, translationY);
    }

    // ------------------------------------------------------------------ teardown

    /** A close that is not a Home press; the drawer's own tests reach this form by reflection. */
    private void onClosed(boolean userDriven) {
        onClosed(userDriven, false);
    }

    /**
     * Settled shut: hand every transformed view back exactly as it was found, drop the full-screen
     * frost bitmap, and replay the accessory geometry the freeze suppressed.
     *
     * <p>The flush is in a {@code finally} and the engaged flag is cleared beside it, because a
     * throw anywhere in the restore would otherwise leave {@code setTerminalToolbarHeight} and
     * {@code applyAccessoryGeometryIfNeeded} suppressed for the life of the activity — a dock that
     * silently stops responding to every style and height change.
     */
    private void onClosed(boolean userDriven, boolean homePress) {
        // A close before the slide finished still puts the keyboard the scroll sent away down.
        if (mKeyboardDownOwed) payKeyboardDown();
        // The static slot must not hold this controller (and its activity) past the drawer.
        LauncherCategoryReviewStore.removeListener(mCategoryNoticeListener);
        mHost.onDrawerOpenSettled(false, userDriven);
        try {
            // First, and before anything that can throw: a full-screen grid left interactive and
            // VISIBLE over the terminal swallows every touch, and does it silently.
            applyContentOpenState();
            AppDrawerContentView content = mContent;
            if (content != null) {
                content.cancelCloseDrag();
                // Routed through the grid rather than straight at the search, so the pill, the
                // scroll position and the reveal request are emptied with the query.
                if (homePress) content.resetSearchToTop();
                else content.resetSearch();
                content.disarm();
                content.stopOverpullSpring();
                // A re-open must never start from a stale chain or a dim cell: the rope goes back to
                // the straight rest line and the highlight releases every attached child to 1/1.
                content.resetDrawerFx();
                content.setDrawerOpenForGlass(false);
                content.setVisibility(View.INVISIBLE);
            } else {
                // The query lives on the controller and outlives any view: a drawer closed before
                // its grid was ever built must still reopen empty.
                mSearch.reset();
            }
            mReveal.reset(0f);
            mKeyboardScrollPx = 0f;
            mKeyboardScrollHolding = false;
            mSystemImeScrolledAway = false;
            endTextFieldSearchIfBegun();
            mImePinTopPx = 0f;
            mContentRect = null;
            if (mHostLayout != null && mHostClipped) {
                mHostLayout.setClipBounds(null);
                mHostClipped = false;
            }
            removeHostLayoutListener();
            stopAwaitingRaisedKeyboard();
            mRaisedKeyboardDockRect = null;
            mLowering = false;
            mKeyboardUpAtPull = false;
            mStayingKeyboardTaken = false;
            applyAlpha(mAccessorySurface, 1f);
            applyGroupTranslationY(mDockLiftGroup, 0f);
            applyGroupAlpha(mDockRowFadeGroup, 1f);
            if (mKeyboardBandGone && mKeyboardView != null) {
                // Down and cut by the stack's writer: only what the drawer wrote goes back, its
                // translation and the alpha its slide out ended on, never the writer's clip.
                mKeyboardView.setTranslationY(0f);
                applyAlpha(mKeyboardView, 1f);
            } else {
                applyBand(mKeyboardView, 0f, 0f, 1f);
            }
            mKeyboardBandGone = false;
            // Unconditional, unlike applyStatusBand's null guard: a bar that was captured and then
            // hidden mid-transition must still be handed back untransformed.
            applyBand(mStatusBarView, 0f, 0f, 1f);
            applyAlpha(mStatusInsetStripView, 1f);
            mHost.setHomeContentAlpha(1f);
            AppDrawerDockChoreographyTarget target = mDockTarget;
            if (target != null) target.setDrawerTransitionProgress(0f);
            mHost.onDrawerSheetFraction(0f, 0f);
            if (mHostLayout != null) {
                mHostLayout.setAlpha(1f);
                mHostLayout.setVisibility(View.INVISIBLE);
            }
            // Letting the entry go lets every surface the card covered back.
            mGlassCovering = false;
            if (mBackdrop != null) mBackdrop.close();
            startContentGate(true);
            if (mGlass != null) mGlass.setVisibility(View.INVISIBLE);
            ImageView frost = mHost.findView(R.id.app_drawer_wallpaper_backdrop);
            if (frost != null) {
                frost.setImageDrawable(null);
                frost.setVisibility(View.GONE);
            }
            mHasBands = false;
            mStatusBand = null;
            mStatusInsetStripView = null;
        } finally {
            mEngaged = false;
            mHost.flushPendingAccessoryGeometry();
            mHost.restoreSystemKeyboard();
        }
        runAfterClose();
    }

    /**
     * The two things that must track {@link #mOpen} exactly and never {@code p}: whether the grid
     * answers touches, and whether the in-app keyboard's single interceptor slot is the drawer's.
     *
     * <p>The slot is shared with the command palette, which is why this is driven from the open
     * state and released the instant the drawer decides to close — the palette closes the drawer
     * before installing its own interceptor, and the two must never both think they hold it.
     */
    private void applyContentOpenState() {
        AppDrawerContentView content = mContent;
        if (content != null) content.setInteractive(mOpen);
        mHost.setInterceptorActive(mOpen);
    }

    private float dp(float value) {
        return value * mDensity;
    }
}
