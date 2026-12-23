package com.termux.app.launcher.widget;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.util.AttributeSet;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;

import com.termux.R;
import com.termux.app.AnimationSpeed;
import com.termux.app.launcher.home.HomeGestures;
import com.termux.app.launcher.home.HomePageIndicator;
import com.termux.app.wall.pageswitch.PageBarBand;
import com.termux.app.wall.pageswitch.PageBarLook;
import com.termux.app.wall.pageswitch.PageBarModel;
import com.termux.app.wall.pageswitch.PageBarView;
import com.termux.app.launcher.home.HomePageTransition;
import com.termux.app.wall.SettleSpring;

import java.util.List;

/** The widget grid's own body, a page of the pane wall; it has no authority over the wall or the terminal's geometry. */
public final class WidgetPaneView extends FrameLayout
        implements com.termux.app.chrome.LiveBackdrop.Container,
        com.termux.app.chrome.GlassPose.Pages {
    /** How far two fingers must close in before a pinch opens the page overview. */
    private static final float PINCH_COMMIT_DP = 48f;

    public interface Listener {
        /** The horizontal page swipe committed; the coordinator re-renders onto this page. */
        void onPageChangeRequested(int page);
        /** The edit bar's Done: keep the layout and close edit mode. */
        default void onWidgetEditCommit() { }
        /** Put the layout back as it was when edit mode opened, and close. */
        default void onWidgetEditDiscard() { }
        /** The edit bar's Undo: the session's last change goes back. */
        default void onWidgetEditUndo() { }
        /** The edit bar's Revert: the layout goes back as edit mode found it; editing goes on. */
        default void onWidgetEditRevert() { }
        /** The edit bar's bin: remove the selected widget. */
        default void onWidgetEditRemove() { }
        /** The edit bar's gear: open the selected widget's own settings. */
        default void onWidgetEditSettings() { }
        /** The edit bar's Add widget chip. */
        default void onWidgetEditAddWidget() { }
        /** The + on the page's border tab: another page, and the pane turns to it. */
        default void onWidgetAddPage() { }
        /**
         * A vertical swipe on the page's free area let go, up ({@code up}) or down: the palette
         * gesture ({@link HomeSwipePolicy}). Also sent for a swipe that starts on a widget that
         * does not scroll vertically; never for one that does, a Home float or the picker.
         */
        default void onFreeAreaVerticalSwipe(boolean up) { }
        /**
         * A press on the free area while swipe up is the app drawer: the moment to get the drawer's
         * content ready, so the finger's first move finds it built.
         */
        default void onFreeAreaDrawerPressed() { }
        /**
         * A swipe up on the free area, set to the drawer, passed the slop: true when the drawer's
         * live drag took it ({@code claimRawY} is the finger's screen y at the claim, where the
         * drawer's top edge starts following it 1:1), after which the pane
         * reports {@link #onFreeAreaDrawerDrag}, then {@link #onFreeAreaDrawerDragEnd} or
         * {@link #onFreeAreaDrawerDragCancel} and sends no palette swipe. False leaves the
         * gesture to the discrete swipe.
         */
        default boolean onFreeAreaDrawerDragBegin(float claimRawY) { return false; }
        /** Every move of the drawer's live drag; {@code rawY} is the finger's screen y. */
        default void onFreeAreaDrawerDrag(float rawY) { }
        /** The finger let go; {@code velocityYPxPerSec} is positive downward. */
        default void onFreeAreaDrawerDragEnd(float velocityYPxPerSec) { }
        /** The stream was cancelled: the drawer eases back to where it was. */
        default void onFreeAreaDrawerDragCancel() { }
        /**
         * A swipe down on the free area passed the slop at ({@code rawX}, {@code rawY}), screen
         * coordinates, at {@code time} (uptime ms): true when the system shade follows it live,
         * after which the pane reports {@link #onFreeAreaPullDown}, then
         * {@link #onFreeAreaPullDownEnd} or {@link #onFreeAreaPullDownCancel} instead of a
         * palette swipe. False leaves the gesture to the discrete swipe.
         */
        default boolean onFreeAreaPullDownBegin(float rawX, float rawY, long time) { return false; }
        /** Every move of the live pull down. */
        default void onFreeAreaPullDown(float rawX, float rawY, long time) { }
        /**
         * The live pull down let go; {@code releaseWay} is how the swipe reads
         * ({@link HomeSwipePolicy#release}: positive down, 0 for neither).
         */
        default void onFreeAreaPullDownEnd(float rawX, float rawY, long time, int releaseWay) { }
        /** The live pull down's stream was cancelled. */
        default void onFreeAreaPullDownCancel() { }
        /**
         * Two taps in quick succession on the page's free area; sent only while
         * {@link #setExtraGestures} watches for it.
         */
        default void onFreeAreaDoubleTap() { }
        /**
         * Two fingers that set off on the free area swiped up ({@code up}) or down and lifted;
         * sent only while {@link #setExtraGestures} watches for it.
         */
        default void onFreeAreaTwoFingerSwipe(boolean up) { }
        /**
         * Two fingers that set off on the free area pinched in: the page overview. Always
         * watched, whatever the gesture settings say.
         */
        default void onFreeAreaPinchIn() { }
        /**
         * The page's content moved sideways: the swipe drags it, or a page slides in or back.
         * Per frame of that motion; {@link #contentShiftFraction} says where it stands.
         */
        default void onContentShifted() { }
    }

    /**
     * The seam out of Home into the rest of the wall's row (ADR 0008): a plain swipe forward on
     * the last Home page carries on into the first window instead of resisting. The pane asks
     * whether the row goes on, then hands the drag over to the wall, in screen coordinates, since
     * this view slides with the wall while the finger drives it.
     */
    public interface Seam {
        /** Whether a forward swipe on the last Home page leaves Home: the row has a page after it. */
        boolean canLeaveForward();
        /**
         * Whether a backward swipe on the first page of the bound run leaves Home: the row has a
         * page before the run (ADR 0015: a Home run after the Terminal page).
         */
        default boolean canLeaveBackward() { return false; }
        /** The swipe is the wall's from here. */
        void begin();
        /** The finger has travelled {@code dxPx} on screen since it went down, positive right. */
        void drag(float dxPx);
        /** The finger let go at {@code velocityPxPerSec}, positive right. */
        void end(float velocityPxPerSec);
        /** The stream was cancelled. */
        void cancel();
    }

    /**
     * Where the finger carrying a widget out of the picker is, and where it let go.
     *
     * <p>The picker is a sheet over this pane, so a widget dragged out of it starts its life as a
     * press on a list row inside a child of this view and has to end as a drop on the grid, with
     * the sheet dismissed in between. Nothing below can follow that: the row it started on is
     * recycled away with the sheet. So the pane itself takes the stream over for the rest of the
     * gesture and reports it here in screen coordinates.
     */
    public interface CarryListener {
        void onCarryMove(float rawX, float rawY);
        void onCarryEnd(float rawX, float rawY, boolean canceled);
    }

    /**
     * A layer pinned to the Home page on screen: it shows what belongs to that page (the Home
     * floats), moves with the page's content while a swipe drags it and while the next page slides
     * in, and keeps the page's swipe from starting on what it holds.
     */
    public interface PagePinnedLayer {
        /** The Home page {@code page} is the one on screen now. */
        void onHomePageShown(int page);
        /** Whether a press at ({@code x}, {@code y}), in the pane's coordinates, lands on the layer. */
        boolean holdsPoint(float x, float y);
        /**
         * Whether a press there on the layer gives a sideways swipe to the page: it pages Home (or
         * crosses the seam) as a swipe on the free area does, while taps and vertical swipes stay
         * with what is under the finger.
         */
        default boolean yieldsSidewaysSwipe(float x, float y) { return false; }
        /** Whether anything of the page in view is drawn on the layer now (a float that is up). */
        default boolean showsAnything() { return false; }
        /**
         * Every event of a gesture on the pane after its press, before anything below sees it:
         * the layer saw the press go down, but takes no touch, so the rest only reaches it here.
         */
        default void onPaneTouch(@NonNull MotionEvent event) {}
    }

    /**
     * What else may lie over Home, read each frame rather than pushed: the drawer and the palette
     * open and close along many paths, and a hint still drawn under one is what a missed one
     * looks like ({@link WidgetEmptyHintPolicy}).
     */
    public interface HintCover {
        /** The app drawer's plane is engaged: open, or on its way in or out. */
        boolean drawerUp();
        /** The command palette is open. */
        boolean paletteUp();
        /** An editor is open over Home: edit mode, or the Appearance editor and its sheets. */
        boolean editorUp();
        /** Overview is open. */
        boolean overviewUp();
        /**
         * A widget stands behind the Layered photo's subject: a Home with it is not empty. The setting, not the
         * drawing, so the hint stays out while the wallpaper comes back after an unlock.
         */
        boolean behindWidgetUp();
    }

    private static final float PAGE_EDGE_RESISTANCE = 0.35f;
    /** The camera's distance for a turned page, in dp: the one every turned page shares. */
    private static final float CAMERA_DISTANCE_DP = HomePageTransition.CAMERA_DISTANCE_DP;

    private final WidgetGridView grid;
    private final LinearLayout empty;
    private final TextView emptyMessage;
    private final TextView notice;
    private final WidgetPickerSheetView picker;
    /** The page bar: the band under the grid ({@link PageBarBand}), the pill in it. */
    private final PageBarView dots;
    /**
     * The Marks look's line, inside the pill ({@link PageBarView#setFittedContent}): fed by the
     * activity's marks controller, a title of its own never shown (the pill has no row to end in).
     */
    private final com.termux.app.statusbar.MarksLineView marks;
    /** The empty page's hint stands on the wallpaper: its ink follows it. */
    private final HomeLabelInk hintInk = new HomeLabelInk();
    private final Runnable hideNotice;
    private final int touchSlop;
    private final int doubleTapSlop;
    private Listener listener;
    private boolean reducedMotion;
    @NonNull private HomePageIndicator indicator = HomePageIndicator.DEFAULT;
    @NonNull private PageBarLook pageBarLook = PageBarLook.DEFAULT;
    /** How the page moves while a swipe turns it (Settings › Home › Page transition). */
    @NonNull private HomePageTransition transition = HomePageTransition.DEFAULT;
    /**
     * General › Animation speed's multiplier; 0 is Off, the instant cut. Any other speed stretches
     * the settle's spring as it does the wall's ({@code AnimationSpeed.springTime}).
     */
    private float motionScale = 1f;
    /**
     * Where the page's content stands off its rest, in px, positive to the right: the finger's
     * drag and the settle move this, and the effect draws it ({@link #applyContentShift}). Kept
     * apart from the views' own translation, which an effect may not move at all.
     */
    private float contentShiftPx;
    @Nullable private ValueAnimator contentSettle;
    /** The content is drawn through a hardware layer for an effect's motion; see {@link #setContentLayered}. */
    private boolean contentLayered;
    @NonNull private final HomePageTransition.Transform contentTransform =
        new HomePageTransition.Transform();

    /**
     * The page beside the one on screen while the content is off its rest: a second grid, bound
     * once to that page's records, drawn through the same effect one page width to the side
     * (the page the finger is bringing in, or the page that is leaving as the turn settles).
     * Null until a drag first needs it; kept hidden and empty between motions.
     */
    @Nullable private WidgetGridView neighbour;
    /** The page the neighbour grid is bound to; -1 for none. */
    private int neighbourPage = -1;
    /** The wall revision the neighbour's cells were built for. */
    private long neighbourRevision;
    /** The bound run of Home pages ({@link #setRun}); runLast -1 for every page. */
    private int runFirst = 0;
    private int runLast = -1;
    @Nullable private LauncherWidgetRepository repository;
    @NonNull private final HomePageTransition.Transform neighbourTransform =
        new HomePageTransition.Transform();

    private int pageCount = 1;
    private int currentPage;
    private boolean pagingTracking;
    private boolean pagingDragging;
    private float pagingDownX, pagingDownY;
    /** The seam out of Home, if the wall gave one, and whether the swipe under way is its. */
    @Nullable private Seam seam;
    private boolean seamDragging;
    /** Where the finger went down on screen, and its speed on screen, for the seam's drag. */
    private float pagingDownRawX;
    @Nullable private VelocityTracker seamVelocity;
    private boolean pageCommitPending;
    private int pageCommitDirection;
    private float pageCommitDragX;
    /** The released finger's speed, px per second, which the committed page's settle carries on. */
    private float pageCommitVelocity;
    @Nullable private VelocityTracker pagingVelocity;
    /**
     * The palette gesture: whether the press landed on the free area (no widget, no Home float,
     * no picker, no edit chrome), and whether its vertical swipe is under way.
     */
    private boolean verticalCandidate;
    private boolean verticalDragging;
    /** Swipe up's action on the free area (Settings › Home › Gestures); the drawer drags live. */
    @NonNull private com.termux.app.launcher.home.HomeGestures.Action swipeUpAction =
        com.termux.app.launcher.home.HomeGestures.Action.NONE;
    /** The free-area stream is the app drawer's live drag. */
    private boolean drawerDragging;
    /** The palette gesture's stream is a swipe down the system shade follows live. */
    private boolean shadePulling;
    /**
     * Settings › Home › Gestures: whether a double tap and a two-finger swipe on the free area are
     * watched for. Off (nothing set for them), the page reads taps and second fingers as before.
     */
    private boolean watchDoubleTap;
    private boolean watchTwoFinger;
    /** Whether the press now down landed on the free area and has not travelled. */
    private boolean freePress;
    /** The last tap's lift on the free area, for a double tap; -1 for none. */
    private long lastTapUpMs = -1;
    private float lastTapX, lastTapY;
    /** The press now down is the second of a double tap, fired on its lift. */
    private boolean secondTap;
    /** A press on a widget began while an icon was carried in: its lift is claimed, no tap. */
    private boolean widgetTapGuard;
    /** Two fingers set off on the free area, watched for a vertical swipe; then claimed. */
    private boolean twoFingerTracking;
    private boolean twoFingerDragging;
    private float twoFingerDownX, twoFingerDownY;
    /** Two fingers set off on the free area, watched for a pinch in; then claimed. */
    private boolean pinchTracking;
    /** A pinch fired: the rest of the gesture is this view's, and does nothing more. */
    private boolean pinchClaimed;
    private float pinchStartSpan;

    public WidgetPaneView(@NonNull Context context, AttributeSet attrs) { this(context); }

    public WidgetPaneView(@NonNull Context context) {
        super(context); setId(R.id.widget_pane); setClipChildren(true); setClipToPadding(true);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        doubleTapSlop = ViewConfiguration.get(context).getScaledDoubleTapSlop();
        // Provider text inputs may take focus; the pane and its hosts never keep it themselves.
        setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
        setFocusable(false);

        grid = new WidgetGridView(context); grid.setId(R.id.widget_grid);
        float cameraDistance = CAMERA_DISTANCE_DP * getResources().getDisplayMetrics().density;
        grid.setCameraDistance(cameraDistance);
        // The page bar sits in a band below the grid, never over its last row. The band is kept
        // while the indicator is on (a keyboard hides the pill, not the band, and adding a page
        // does not shrink every cell); with the indicator off the grid takes the band's height.
        LayoutParams gridParams = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
        gridParams.bottomMargin = gridBottomInsetPx(0, bandOn(), 0,
            getResources().getDisplayMetrics().density);
        addView(grid, gridParams);

        empty = new LinearLayout(context); empty.setOrientation(LinearLayout.VERTICAL);
        empty.setCameraDistance(cameraDistance);
        empty.setGravity(Gravity.CENTER);
        emptyMessage = new TextView(context); emptyMessage.setId(R.id.widget_empty_message);
        emptyMessage.setText(R.string.widget_unsupported); emptyMessage.setGravity(Gravity.CENTER);
        empty.addView(emptyMessage, new LinearLayout.LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        addView(empty, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        // Out until a render says the device has no widgets, so a supported one never flashes it.
        empty.setVisibility(GONE);

        dots = new PageBarView(context); dots.setId(R.id.widget_page_dots);
        LayoutParams dotsParams = new LayoutParams(LayoutParams.MATCH_PARENT,
            PageBarBand.bandHeightPx(bandOn(), false, dockEdgeGapPx, density()),
            Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        dotsParams.bottomMargin = 0;
        addView(dots, dotsParams);
        dots.setVisibility(INVISIBLE);
        marks = new com.termux.app.statusbar.MarksLineView(context, null);
        marks.setId(R.id.widget_page_marks);
        marks.setTitleShown(false);
        marks.setZoomListener(() -> dots.setTouchedEnd(marks.touchedEndPx()));
        dots.setGroundInkListener(marks::setGroundInk);
        dots.setFittedContent(marks);
        dots.setFitted(pageBarLook.marksShown());

        notice = new TextView(context); notice.setId(R.id.widget_pane_notice); notice.setGravity(Gravity.CENTER);
        hideNotice = () -> notice.setVisibility(GONE);
        notice.setVisibility(GONE); notice.setPadding(dp(12), dp(6), dp(12), dp(6));
        notice.setMinHeight(dp(48)); notice.setMaxLines(2); notice.setEllipsize(android.text.TextUtils.TruncateAt.END);
        androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(notice, 9, 15, 1,
            android.util.TypedValue.COMPLEX_UNIT_SP);
        LayoutParams noticeParams = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
            Gravity.TOP | Gravity.CENTER_HORIZONTAL); addView(notice, noticeParams);

        picker = new WidgetPickerSheetView(context, new WidgetPickerAdapter.Listener() {
            @Override public void onProviderSelected(@NonNull WidgetProviderItem item) {
                if (providerListener != null) providerListener.onProviderSelected(item);
            }
            @Override public void onProviderHeld(@NonNull WidgetProviderItem item,
                                                 @NonNull View card, float rawX, float rawY) {
                if (providerListener != null) providerListener.onProviderHeld(item, card, rawX, rawY);
            }
        });
        picker.setId(R.id.widget_picker_sheet);
        pickerLayer = new PickerLayer(context);
        pickerLayer.addView(picker, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        addView(pickerLayer, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        // Out in the sheets layer the picker's top follows this pane's (under the top bar), after
        // each layout: set only on a change, so it asks for one more layout at most.
        addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> alignPickerTop());
    }

    private final int[] paneOnScreen = new int[2];
    private final int[] layerOnScreen = new int[2];

    private void alignPickerTop() {
        if (!pickerInSheets()) return;
        getLocationOnScreen(paneOnScreen);
        ((View) pickerLayer.getParent()).getLocationOnScreen(layerOnScreen);
        pickerLayer.alignTop(Math.max(0, paneOnScreen[1] - layerOnScreen[1]));
    }

    /**
     * The picker's frame. Attached, it stands in the window's sheets layer, over the Dock and down
     * to the screen's bottom edge behind the navigation bar; without that layer (a test's bare
     * window) it stays in this pane. Either way a widget carried out of it is this pane's stream
     * ({@link #beginCarry}): a press on the picker reaches this frame first, not the pane.
     */
    private final class PickerLayer extends FrameLayout {
        PickerLayer(@NonNull Context context) {
            super(context);
        }

        @Override public boolean dispatchTouchEvent(@NonNull MotionEvent event) {
            // In the pane the pane's own dispatch already gave the carry its part. Out in the
            // sheets layer a carry's stream goes through that same dispatch, moved into the pane's
            // frame: a second finger turns pages and the carrying finger's lift still drops it.
            if (getParent() == WidgetPaneView.this) return super.dispatchTouchEvent(event);
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                // A fresh press: whatever the last stream left (a carry, a paging finger) is over.
                if (carry != null) takeCarried(event);
                endDragSwipe();
                return super.dispatchTouchEvent(event);
            }
            if (carry == null && pagingFingers == 0) return super.dispatchTouchEvent(event);
            MotionEvent moved = MotionEvent.obtain(event);
            try {
                getLocationOnScreen(layerOnScreen);
                WidgetPaneView.this.getLocationOnScreen(paneOnScreen);
                moved.offsetLocation(layerOnScreen[0] - paneOnScreen[0], layerOnScreen[1] - paneOnScreen[1]);
                return WidgetPaneView.this.dispatchTouchEvent(moved);
            } finally {
                moved.recycle();
            }
        }

        /** Starts the picker {@code px} down the layer: where the pane's top stands, so only its foot moves. */
        void alignTop(int px) {
            if (getPaddingTop() != px) setPadding(0, px, 0, 0);
        }

        /** The cancel an intercepting parent would send the picker's rows. */
        void cancelRows(@NonNull MotionEvent cancel) {
            super.dispatchTouchEvent(cancel);
        }
    }

    @NonNull private final PickerLayer pickerLayer;

    /** Stands the picker's frame over the others of its layer, as the picker opens. */
    public void raisePicker() {
        com.termux.app.window.WindowLayers.raiseWithin(pickerLayer);
    }

    /** Whether the picker stands in the sheets layer (over the Dock), not in this pane. */
    private boolean pickerInSheets() {
        return pickerLayer.getParent() != null && pickerLayer.getParent() != this;
    }

    /** Puts the picker's frame in the window's sheets layer, when the window has one. */
    private void placePickerLayer() {
        View found = getRootView().findViewById(com.termux.app.window.WindowLayer.SHEETS.hostId());
        if (!(found instanceof ViewGroup) || pickerLayer.getParent() == found) return;
        ViewParent old = pickerLayer.getParent();
        if (old instanceof ViewGroup) ((ViewGroup) old).removeView(pickerLayer);
        ((ViewGroup) found).addView(pickerLayer, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        picker.setDockReservePx(0);
        alignPickerTop();
    }

    private WidgetPickerAdapter.Listener providerListener;
    @Nullable private View pinnedLayer;
    @Nullable private HintCover hintCover;
    /** A few boolean reads a frame; only a change touches the hint. */
    private final ViewTreeObserver.OnPreDrawListener hintCoverCheck = () -> {
        syncEmptyHint();
        return true;
    };

    /** What else may cover Home, so the empty page's hint steps out from under it. */
    public void setEmptyHintCover(@Nullable HintCover cover) {
        hintCover = cover;
        syncEmptyHint();
    }

    /**
     * The empty page's hint, hidden (not gone: the page's layout stays) while a float, the drawer
     * or the palette is over it, each see-through, or while a widget stands behind the subject.
     */
    private void syncEmptyHint() {
        boolean floatOnPage = pinnedLayer instanceof PagePinnedLayer
            && pinnedLayer.getVisibility() == VISIBLE && ((PagePinnedLayer) pinnedLayer).showsAnything();
        HintCover cover = hintCover;
        boolean shown = WidgetEmptyHintPolicy.shown(floatOnPage,
            cover != null && cover.drawerUp(), cover != null && cover.paletteUp(),
            cover != null && cover.editorUp(), cover != null && cover.overviewUp(),
            cover != null && cover.behindWidgetUp());
        int visibility = shown ? VISIBLE : INVISIBLE;
        if (emptyMessage.getVisibility() == visibility) return;
        emptyMessage.setVisibility(visibility);
        // The dress pass skips a hidden hint, so one coming back takes the ink of the Look now.
        if (shown) {
            com.termux.app.chrome.WidgetInkSource source = HomeLabelInk.sourceFor(this);
            if (source != null) refreshOwnInks(source);
        }
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnPreDrawListener(hintCoverCheck);
        placePickerLayer();
    }

    /**
     * Pins {@code layer} to the Home pages: drawn over the grid and under the page dots, the picker
     * and the edit chrome, told which page is on screen and carried with the page's content.
     */
    public <T extends View & PagePinnedLayer> void setPagePinnedLayer(@Nullable T layer) {
        if (pinnedLayer == layer) return;
        if (pinnedLayer != null) {
            if (contentLayered) pinnedLayer.setLayerType(LAYER_TYPE_NONE, null);
            removeView(pinnedLayer);
        }
        pinnedLayer = layer;
        if (layer == null) return;
        if (layer.getParent() instanceof ViewGroup) ((ViewGroup) layer.getParent()).removeView(layer);
        addView(layer, indexOfChild(empty) + 1,
            new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        layer.setCameraDistance(CAMERA_DISTANCE_DP * getResources().getDisplayMetrics().density);
        if (contentLayered) layer.setLayerType(LAYER_TYPE_HARDWARE, null);
        applyTransform(layer);
        layer.onHomePageShown(currentPage);
    }

    private boolean pinnedLayerHolds(@NonNull MotionEvent event) {
        return pinnedLayer instanceof PagePinnedLayer && pinnedLayer.getVisibility() == VISIBLE
            && ((PagePinnedLayer) pinnedLayer).holdsPoint(event.getX(), event.getY());
    }

    private boolean pinnedLayerYieldsSideways(@NonNull MotionEvent event) {
        return pinnedLayer instanceof PagePinnedLayer && pinnedLayer.getVisibility() == VISIBLE
            && ((PagePinnedLayer) pinnedLayer).yieldsSidewaysSwipe(event.getX(), event.getY());
    }

    /** The wall's seam: a forward swipe on the last Home page carries on into the row. */
    public void setSeam(@Nullable Seam value) {
        seam = value;
    }

    /**
     * The run of Home pages this view pages inside (ADR 0015, A2a): global Home-page indexes
     * {@code first} to {@code last}, both included. The swipe stops, or hands to the wall, at the
     * run's ends rather than the repository's. {@code last} below 0 is every page, as before.
     */
    public void setRun(int first, int last) {
        runFirst = Math.max(0, first);
        runLast = last;
    }

    /** The first page of the bound run, held to the pages there are. */
    private int runFirstPage() {
        return Math.max(0, Math.min(pageCount - 1, runFirst));
    }

    /** The last page of the bound run, held to the pages there are. */
    private int runLastPage() {
        int last = runLast < 0 ? pageCount - 1 : Math.min(pageCount - 1, runLast);
        return Math.max(runFirstPage(), last);
    }

    private int runPageCount() {
        return runLastPage() - runFirstPage() + 1;
    }

    public void setListener(@NonNull Listener value,
                            @NonNull WidgetPickerAdapter.Listener providers) {
        listener = value; providerListener = providers;
    }
    public void setReducedMotion(boolean value) { reducedMotion = value; }

    /**
     * Settings › Home › Page indicator: the dots, or none. With none the band they stood in goes
     * to the grid, which resizes once.
     */
    public void setPageIndicator(@NonNull HomePageIndicator value) {
        if (indicator == value) return;
        indicator = value;
        applyBand();
        setPageState(pageCount, currentPage);
    }

    /**
     * Status bar card › Page bar: Marks fits the pill to the marks, Glyphs keeps one slot a glyph.
     * The band stands under both looks. Compared before it applies.
     */
    public void setPageBarLook(@NonNull PageBarLook value) {
        if (pageBarLook == value) return;
        pageBarLook = value;
        marks.cancelTouch();
        dots.setFitted(value.marksShown());
        setPageState(pageCount, currentPage);
    }

    private boolean bandOn() {
        return PageBarBand.bandOn(indicator.glyphsShown());
    }

    /**
     * Whether a keyboard, the in-app one or the system's, is up on Home. The pill is put away
     * while it is and comes back with the keyboard down; the band keeps its height, so no keyboard
     * toggle resizes the grid.
     */
    public void setKeyboardUp(boolean up) {
        if (keyboardUp == up) return;
        keyboardUp = up;
        applyBand();
    }

    /**
     * The band, from the indicator, the dock's reserve and the keyboard ({@link PageBarBand}): its
     * height and bottom margin, the grid's bottom margin and the pill's visibility, each compared
     * before it is set. INVISIBLE, never GONE: the band is the grid's inset whether or not the
     * pill shows.
     */
    private void applyBand() {
        float density = density();
        boolean on = bandOn();
        LayoutParams gridParams = (LayoutParams) grid.getLayoutParams();
        int gridBottom = gridBottomInsetPx(dockReservePx, on, dockEdgeGapPx, density);
        if (gridParams.bottomMargin != gridBottom) {
            gridParams.bottomMargin = gridBottom;
            grid.setLayoutParams(gridParams);
        }
        LayoutParams dotsParams = (LayoutParams) dots.getLayoutParams();
        int band = PageBarBand.bandHeightPx(on, PageBarBand.dockRowsBelow(dockReservePx),
            dockEdgeGapPx, density);
        int bottom = PageBarBand.bottomMarginPx(dockReservePx);
        if (dotsParams.height != band || dotsParams.bottomMargin != bottom) {
            dotsParams.height = band;
            dotsParams.bottomMargin = bottom;
            dots.setLayoutParams(dotsParams);
        }
        boolean shown = PageBarBand.shown(on, keyboardUp);
        int visibility = shown ? VISIBLE : INVISIBLE;
        if (dots.getVisibility() != visibility) {
            // A touch already down on the pill is given back before it goes.
            if (!shown) {
                dots.release();
                marks.cancelTouch();
            }
            dots.setVisibility(visibility);
        }
    }

    /** What swipe up on the free area is set to; the drawer follows the finger. */
    public void setSwipeUpAction(@NonNull com.termux.app.launcher.home.HomeGestures.Action action) {
        swipeUpAction = action;
    }

    /** Whether a double tap and a two-finger swipe on the free area are watched for. */
    public void setExtraGestures(boolean doubleTap, boolean twoFinger) {
        watchDoubleTap = doubleTap;
        watchTwoFinger = twoFinger;
        if (!doubleTap) lastTapUpMs = -1;
    }

    /**
     * How the page moves while a swipe turns it, and General › Animation speed's multiplier on
     * the settle (0 for Off). Read when the launcher comes to the front; a motion under way keeps
     * what it started with.
     */
    public void setPageMotion(@NonNull HomePageTransition effect, float speedMultiplier) {
        motionScale = Math.max(0f, speedMultiplier);
        if (transition == effect) return;
        transition = effect;
        applyContentShift();
    }
    @NonNull public WidgetGridView grid() { return grid; }

    /**
     * What the page writes straight on the wallpaper takes light or dark ink from the wallpaper
     * under it, not from the theme (editor-redesign §8): every icon's and folder's label, the
     * empty page's hint and the page dots. Called on the page's dress pass (a new Look, frame or
     * wallpaper) and after a layout; cheap when nothing moved, each piece keeping its own sample.
     */
    public void refreshWallpaperInk() {
        com.termux.app.chrome.WidgetInkSource source = HomeLabelInk.sourceFor(this);
        if (source == null) return;
        refreshLabelInks(grid);
        refreshOwnInks(source);
    }

    /** The hint and the dots, on their own sample each. */
    private void refreshOwnInks(@NonNull com.termux.app.chrome.WidgetInkSource source) {
        if (empty.getVisibility() == VISIBLE && emptyMessage.getVisibility() == VISIBLE) {
            hintInk.wallpaperUnder(emptyMessage, source);
            hintInk.apply(emptyMessage, false, getResources().getDisplayMetrics().density);
        }
        if (dots.getVisibility() == VISIBLE) dots.redress();
    }

    /** Every Home icon and folder under {@code parent}; widgets' own trees are not walked. */
    private static void refreshLabelInks(@NonNull ViewGroup parent) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            if (child instanceof HomeAppIconView) {
                ((HomeAppIconView) child).refreshLabelInk();
            } else if (child instanceof HomeFolderView) {
                ((HomeFolderView) child).refreshLabelInk();
            } else if (child instanceof ViewGroup
                    && !(child instanceof android.appwidget.AppWidgetHostView)
                    && !(child instanceof com.termux.app.launcher.widget.builtin.BuiltinWidgetView)) {
                refreshLabelInks((ViewGroup) child);
            }
        }
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        com.termux.app.chrome.WidgetInkSource source = HomeLabelInk.sourceFor(this);
        if (source != null) refreshOwnInks(source);
    }

    /** The band at the pane's bottom the dock takes at rest; see {@link #setDockReservePx}. */
    private int dockReservePx;
    /** The edge gap the dock keeps above the pane's bottom; see {@link #setDockReservePx}. */
    private int dockEdgeGapPx;

    /**
     * The band at the pane's bottom the dock stands over at rest
     * ({@code KeyboardOverlayPolicy#homeGridDockReservePx}, #104): the page bar and the grid stand
     * above it, so the grid's last row is never behind the dock. The grid's rows are cut from what
     * is left. Zero when no dock rows stand at the bottom: the pill then takes the dock's place
     * where the dock's bottom would stand: {@code edgeGapPx}, the dock's own edge gap, is the air
     * under it. The two arrive together so the band is cut once.
     */
    public void setDockReservePx(int px, int edgeGapPx) {
        int wanted = Math.max(0, px);
        int wantedGap = Math.max(0, edgeGapPx);
        if (dockReservePx == wanted && dockEdgeGapPx == wantedGap) return;
        boolean reserveMoved = dockReservePx != wanted;
        dockReservePx = wanted;
        dockEdgeGapPx = wantedGap;
        applyBand();
        // In the sheets layer the picker stands over the Dock, so it keeps no band for it.
        if (reserveMoved && !pickerInSheets()) picker.setDockReservePx(wanted);
    }

    /** Whether a keyboard is up on Home; see {@link #setKeyboardUp}. */
    private boolean keyboardUp;

    public int dockReservePx() {
        return dockReservePx;
    }

    /**
     * How far above the pane's bottom the grid ends: the dock's band, then the page bar's band
     * (none with the indicator off; kept while a keyboard hides the pill).
     */
    static int gridBottomInsetPx(int dockReservePx, boolean indicatorOn, int edgeGapPx,
                                 float density) {
        return PageBarBand.bottomMarginPx(dockReservePx) + PageBarBand.bandHeightPx(indicatorOn,
            PageBarBand.dockRowsBelow(dockReservePx), edgeGapPx, density);
    }

    /**
     * A pane corner may still claim the finger that is down, so nothing in the grid runs a long
     * press of its own until it cannot. The page's frame decides that on the landing point and
     * says so here; two long presses on one finger is the bug this closes, where a hold in a
     * corner opened the corner tab and the grid's menu on top of it.
     */
    public void setHoldExempt(boolean exempt) { grid.setHoldExempt(exempt); }
    @NonNull public WidgetPickerSheetView picker() { return picker; }
    public boolean onBackPressed() {
        if (!picker.isOpen()) return false;
        picker.close();
        return true;
    }

    /** Lazily created edit chrome; always the last child so it draws over every pane surface. */
    @NonNull public WidgetEditOverlayView widgetEditOverlay() {
        if (editOverlay == null) {
            editOverlay = new WidgetEditOverlayView(getContext());
            editOverlay.setId(R.id.widget_edit_overlay);
            addView(editOverlay, new LayoutParams(LayoutParams.MATCH_PARENT,
                LayoutParams.MATCH_PARENT));
        } else if (indexOfChild(editOverlay) != getChildCount() - 1) {
            com.termux.app.window.WindowLayers.raiseWithin(editOverlay);
        }
        return editOverlay;
    }

    public void hideWidgetEditOverlay() {
        if (editOverlay != null) editOverlay.hide();
    }

    /**
     * Where a widget crossing between pages is drawn. Lazily created like the edit chrome, and
     * kept under it so the snap ghost on the page below the finger is never hidden by the widget
     * the finger is carrying.
     */
    @NonNull public WidgetDragLayerView widgetDragLayer() {
        if (dragLayer == null) {
            dragLayer = new WidgetDragLayerView(getContext());
            dragLayer.setId(R.id.widget_drag_layer);
            addView(dragLayer, new LayoutParams(LayoutParams.MATCH_PARENT,
                LayoutParams.MATCH_PARENT));
        }
        if (editOverlay != null && indexOfChild(editOverlay) != getChildCount() - 1) {
            com.termux.app.window.WindowLayers.raiseWithin(editOverlay);
        }
        return dragLayer;
    }

    /** Lets go of anything the drag layer is carrying; nothing to do when it was never made. */
    public void releaseWidgetDragLayer() {
        if (dragLayer != null) dragLayer.drop(null, false);
    }

    @Nullable private WidgetDragLayerView dragLayer;
    @Nullable private CarryListener carry;

    /**
     * Takes the finger that is currently on the picker over. Everything under this pane is sent
     * the cancel an intercepting parent would have sent it, so the row the press began on lets go
     * cleanly and performs no click, and every later event of that gesture goes to {@code listener}
     * instead of to a child. Ancestors are asked to keep their hands off it for the same reason.
     */
    public void beginCarry(@NonNull CarryListener listener) {
        if (carry != null) return;
        carry = listener;
        boolean inSheets = pickerInSheets();
        ViewParent parent = inSheets ? pickerLayer.getParent() : getParent();
        if (parent != null) parent.requestDisallowInterceptTouchEvent(true);
        long now = SystemClock.uptimeMillis();
        MotionEvent cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0);
        if (inSheets) pickerLayer.cancelRows(cancel);
        else super.dispatchTouchEvent(cancel);
        cancel.recycle();
    }

    /**
     * Gives the stream back without a drop. The finger may still be down; it simply owns nothing
     * from here, which is what a picker closing under it or a pane going away amounts to.
     */
    public void endCarry() { carry = null; }

    /** Whether a widget is being carried out of the picker right now. */
    public boolean carrying() { return carry != null; }

    /**
     * What the pane asks while a second finger is down: whether the first one is carrying
     * something across pages, and to turn the page under it.
     */
    public interface DragPager {
        /** Whether something is being dragged that can be carried to another page. */
        boolean dragTurnsPages();
        /** Turns the page under the drag: +1 the next page, -1 the previous one. */
        void turnDragPage(int direction);
        /**
         * A second finger tapped at ({@code rawX}, {@code rawY}) on screen while the drag is held:
         * the item there joins the carry, or leaves it ({@link HomeMultiPick}).
         */
        default void tapDuringDrag(float rawX, float rawY) { }
    }

    @Nullable private DragPager dragPager;
    /**
     * The fingers that landed while something was being dragged, by pointer id bit. They are
     * this view's: nothing under it ever hears of them, so the drag and every child go on
     * reading the one finger that carries, by index 0 as they always have.
     */
    private int pagingFingers;
    private final DragPageSwipe dragSwipe = new DragPageSwipe();
    private final int[] tapAt = new int[2];
    @Nullable private VelocityTracker dragSwipeVelocity;

    public void setDragPager(@Nullable DragPager value) { dragPager = value; }

    /** Whether a drag is under way that a second finger may turn the page for. */
    private boolean dragTurnsPages() {
        return carry != null || (dragPager != null && dragPager.dragTurnsPages());
    }

    /**
     * While one finger carries an icon or a widget, a second finger swiping sideways turns the
     * page under it ({@link DragPageSwipe}). Such a finger is taken here and kept from everything
     * below, so the carried item follows only the finger that holds it, a lift of the second
     * finger is never the drop, and a lift of the first one is: it reaches the children as the
     * gesture's {@code ACTION_UP}, and whatever fingers are left are this view's until they lift.
     * With no drag under way every event passes untouched.
     */
    @Override public boolean dispatchTouchEvent(@NonNull MotionEvent event) {
        int action = event.getActionMasked();
        if (action != MotionEvent.ACTION_DOWN && pinnedLayer instanceof PagePinnedLayer)
            ((PagePinnedLayer) pinnedLayer).onPaneTouch(event);
        if (action == MotionEvent.ACTION_DOWN) endDragSwipe();
        if (action == MotionEvent.ACTION_CANCEL) {
            endDragSwipe();
            return dispatchCarriedTouch(event);
        }
        if (pagingFingers == 0 && action != MotionEvent.ACTION_POINTER_DOWN) {
            return dispatchCarriedTouch(event);
        }
        if (watchPagingFinger(event, action)) return true;
        if (pagingFingers == 0) return dispatchCarriedTouch(event);
        MotionEvent kept = withoutPointers(event, pagingFingers);
        if (kept == null) return true;
        try {
            return dispatchCarriedTouch(kept);
        } finally {
            kept.recycle();
        }
    }

    /**
     * Reads a second finger's part of {@code event}; true when the event was that finger's alone
     * and goes no further.
     */
    private boolean watchPagingFinger(@NonNull MotionEvent event, int action) {
        switch (action) {
            case MotionEvent.ACTION_POINTER_DOWN: {
                if (pagingFingers == 0 && !dragTurnsPages()) return false;
                int id = event.getPointerId(event.getActionIndex());
                if (id < 0 || id >= 32) return false;
                pagingFingers |= 1 << id;
                // The rest of the gesture is the drag's and this finger's, whichever lifts first:
                // nothing above the pane takes it as a swipe of its own.
                ViewParent parent = getParent();
                if (parent != null) parent.requestDisallowInterceptTouchEvent(true);
                if (!dragSwipe.tracking()) {
                    // A third finger is taken too, but only the first one off the drag swipes.
                    int index = event.getActionIndex();
                    dragSwipe.down(id, event.getX(index), event.getY(index));
                    if (dragSwipeVelocity == null) dragSwipeVelocity = VelocityTracker.obtain();
                    dragSwipeVelocity.clear();
                    dragSwipeVelocity.addMovement(event);
                }
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (!dragSwipe.tracking()) return false;
                int index = event.findPointerIndex(dragSwipe.pointerId());
                if (index < 0) return false;
                if (dragSwipeVelocity != null) dragSwipeVelocity.addMovement(event);
                float commit = com.termux.app.wall.PagePolicy.COMMIT_FRACTION * getWidth();
                int way = dragSwipe.move(event.getX(index), event.getY(index), touchSlop, commit);
                if (way != DragPageSwipe.NONE) turnDragPage(way);
                return false;
            }
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_UP: {
                int index = event.getActionIndex();
                int id = event.getPointerId(index);
                if (id < 0 || id >= 32 || (pagingFingers & (1 << id)) == 0) return false;
                pagingFingers &= ~(1 << id);
                if (dragSwipe.tracking() && dragSwipe.pointerId() == id) {
                    float x = event.getX(index), y = event.getY(index);
                    if (dragSwipe.isTap(x, y, touchSlop) && dragPager != null
                        && dragTurnsPages()) {
                        getLocationOnScreen(tapAt);
                        dragPager.tapDuringDrag(tapAt[0] + x, tapAt[1] + y);
                    }
                    float velocityX = 0f;
                    if (dragSwipeVelocity != null) {
                        dragSwipeVelocity.addMovement(event);
                        dragSwipeVelocity.computeCurrentVelocity(1000);
                        velocityX = dragSwipeVelocity.getXVelocity(id);
                    }
                    int way = dragSwipe.lift(event.getX(index), velocityX, getWidth(),
                        getResources().getDisplayMetrics().density);
                    if (way != DragPageSwipe.NONE) turnDragPage(way);
                }
                if (action == MotionEvent.ACTION_UP) endDragSwipe();
                return true;
            }
            default:
                return false;
        }
    }

    /** Turns the page under the drag, if one is still under way: the carrying finger may be up. */
    private void turnDragPage(int direction) {
        if (dragPager != null && dragTurnsPages()) dragPager.turnDragPage(direction);
    }

    private void endDragSwipe() {
        pagingFingers = 0;
        dragSwipe.reset();
        if (dragSwipeVelocity != null) dragSwipeVelocity.clear();
    }

    /**
     * {@code event} as it would have been had the fingers in {@code dropped} (pointer id bits)
     * never landed, or null when none of its pointers is left. A lift of the last finger kept is
     * the gesture's {@code ACTION_UP}. Coordinates, raw ones included, are the original's; the
     * history is not carried over.
     */
    @Nullable static MotionEvent withoutPointers(@NonNull MotionEvent event, int dropped) {
        int count = event.getPointerCount();
        int keptCount = 0;
        for (int i = 0; i < count; i++) {
            if (!droppedPointer(event.getPointerId(i), dropped)) keptCount++;
        }
        if (keptCount == 0) return null;
        int action = event.getActionMasked();
        int actionIndex = event.getActionIndex();
        // Raw minus local: written in raw terms and offset back, so getRawX() stays the screen's.
        float offsetX = event.getRawX() - event.getX();
        float offsetY = event.getRawY() - event.getY();
        MotionEvent.PointerProperties[] properties =
            new MotionEvent.PointerProperties[keptCount];
        MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[keptCount];
        int newActionIndex = -1;
        for (int i = 0, k = 0; i < count; i++) {
            if (droppedPointer(event.getPointerId(i), dropped)) continue;
            if (i == actionIndex) newActionIndex = k;
            properties[k] = new MotionEvent.PointerProperties();
            event.getPointerProperties(i, properties[k]);
            coords[k] = new MotionEvent.PointerCoords();
            event.getPointerCoords(i, coords[k]);
            coords[k].x += offsetX;
            coords[k].y += offsetY;
            k++;
        }
        int newAction = action;
        if (action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_POINTER_UP) {
            if (newActionIndex < 0) return null; // a dropped finger's own event
            if (keptCount == 1) {
                newAction = action == MotionEvent.ACTION_POINTER_UP
                    ? MotionEvent.ACTION_UP : MotionEvent.ACTION_DOWN;
            } else {
                newAction = action
                    | (newActionIndex << MotionEvent.ACTION_POINTER_INDEX_SHIFT);
            }
        }
        MotionEvent kept = MotionEvent.obtain(event.getDownTime(), event.getEventTime(),
            newAction, keptCount, properties, coords, event.getMetaState(),
            event.getButtonState(), event.getXPrecision(), event.getYPrecision(),
            event.getDeviceId(), event.getEdgeFlags(), event.getSource(), event.getFlags());
        kept.offsetLocation(-offsetX, -offsetY);
        return kept;
    }

    private static boolean droppedPointer(int id, int dropped) {
        return id >= 0 && id < 32 && (dropped & (1 << id)) != 0;
    }

    /** The stream as the pane always took it: the picker's carry first, then the children. */
    private boolean dispatchCarriedTouch(@NonNull MotionEvent event) {
        if (carry != null && takeCarried(event)) return true;
        return super.dispatchTouchEvent(event);
    }

    /** The carry's part of {@code event}: true when the carry took it and it goes no further. */
    private boolean takeCarried(@NonNull MotionEvent event) {
        CarryListener carried = carry;
        if (carried == null) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                carried.onCarryMove(event.getRawX(), event.getRawY());
                return true;
            case MotionEvent.ACTION_UP:
                carry = null;
                carried.onCarryEnd(event.getRawX(), event.getRawY(), false);
                return true;
            case MotionEvent.ACTION_CANCEL:
                carry = null;
                carried.onCarryEnd(event.getRawX(), event.getRawY(), true);
                return true;
            case MotionEvent.ACTION_DOWN:
                // A press with no lift before it: the carrying finger was lost somewhere this
                // view never heard about. End the carry and let the new press through.
                carry = null;
                carried.onCarryEnd(event.getRawX(), event.getRawY(), true);
                return false;
            default:
                // Second fingers belong to nobody while one is carrying a widget.
                return true;
        }
    }

    /**
     * Slides the page that has just been rendered in from one side, exactly as a committed swipe
     * does: a widget dragged into the edge band turns the page, and the turn has to read as the
     * same movement the finger already knows.
     */
    public void slideInFrom(int direction) {
        enterFromSide(direction, 0f, 0f);
    }

    /** The edit bar's Done, relayed to the coordinator: keep the layout and close. */
    public void commitWidgetEdit() {
        if (listener != null) listener.onWidgetEditCommit();
    }

    /** Put the layout back as the session found it, and close. */
    public void discardWidgetEdit() {
        if (listener != null) listener.onWidgetEditDiscard();
    }

    /** The edit bar's Undo: the last change the session made goes back. */
    public void undoWidgetEdit() {
        if (listener != null) listener.onWidgetEditUndo();
    }

    /** The edit bar's Revert: every change the session made goes back, and editing goes on. */
    public void revertWidgetEdit() {
        if (listener != null) listener.onWidgetEditRevert();
    }

    /** The edit bar's Add widget chip: the widget picker. */
    public void addWidgetFromEdit() {
        if (listener != null) listener.onWidgetEditAddWidget();
    }

    /** The edit bar's bin. */
    public void removeWidgetFromEdit() {
        if (listener != null) listener.onWidgetEditRemove();
    }

    /** The edit bar's gear. */
    public void openWidgetSettingsFromEdit() {
        if (listener != null) listener.onWidgetEditSettings();
    }

    /** {@link #widgetEditSelection()} while no widget is selected. */
    public static final int NO_SELECTION = Integer.MIN_VALUE;

    /** Whether the session has a widget selected, which is when the bar offers its bin. */
    public boolean widgetEditSelected() { return widgetEditSelection != NO_SELECTION; }

    /**
     * The selected widget's id, or {@link #NO_SELECTION}: the bar cancels a bin or gear press
     * held while it changes, so a press never acts on a widget selected after it began.
     */
    public int widgetEditSelection() { return widgetEditSelection; }

    /** Whether the selected widget has a settings screen of its own. */
    public boolean widgetEditSelectionHasSettings() { return widgetEditSelectionHasSettings; }

    /** The coordinator's selection; the edit bar's watcher hears it when it changes. */
    public void setWidgetEditSelection(int appWidgetId, boolean hasSettings) {
        hasSettings &= appWidgetId != NO_SELECTION;
        if (widgetEditSelection == appWidgetId && widgetEditSelectionHasSettings == hasSettings) return;
        widgetEditSelection = appWidgetId;
        widgetEditSelectionHasSettings = hasSettings;
        if (widgetEditWatcher != null) widgetEditWatcher.run();
    }

    private int widgetEditSelection = NO_SELECTION;
    private boolean widgetEditSelectionHasSettings;

    /** How many changes the open session holds; what Undo, Revert and Done count. */
    public int widgetEditChanges() { return widgetEditChanges; }

    /**
     * The coordinator's count of the session's changes; the edit bar's watcher hears every change
     * of it.
     */
    public void setWidgetEditChanges(int changes) {
        if (widgetEditChanges == changes) return;
        widgetEditChanges = changes;
        if (widgetEditWatcher != null) widgetEditWatcher.run();
    }

    /** Told whenever {@link #widgetEditChanges()} or the selection moves; the edit bar redresses its glyphs. */
    public void setWidgetEditWatcher(@Nullable Runnable watcher) {
        widgetEditWatcher = watcher;
    }

    private int widgetEditChanges;
    @Nullable private Runnable widgetEditWatcher;

    /** The + on the page's border tab, relayed the same way. */
    public void addWidgetPage() {
        if (listener != null) listener.onWidgetAddPage();
    }

    public boolean widgetEditActive() { return editOverlay != null && editOverlay.isShowing(); }

    /** Edit mode's touch owner holds the widgets: this pane only sees presses on bare space. */
    private boolean editModeOwnsTouch;

    /**
     * While edit mode owns the touches on widgets, a widget stays selected without taking the
     * pane's own swipes: a press on bare space pages Home as it does at rest.
     */
    public void setEditModeOwnsTouch(boolean owned) { editModeOwnsTouch = owned; }

    /** Whether a selected widget keeps this pane's own gestures (page swipes, pinch) from starting. */
    boolean editHoldsTouch() { return widgetEditActive() && !editModeOwnsTouch; }

    /**
     * Whether a point, in this view's coordinates, is on the widget edit chrome. The page's frame
     * asks before it takes a tap for its own border band: a top-row widget's remove chip sits
     * inside that band, and without this the page swallowed the press and the widget could not be
     * removed.
     */
    public boolean widgetEditWantsPoint(float x, float y) {
        return editOverlay != null && editOverlay.isShowing() && editOverlay.wantsPoint(x, y);
    }

    private WidgetEditOverlayView editOverlay;

    public void render(@NonNull LauncherWidgetRepository repository,
                       @NonNull LauncherWidgetHostController.Capability capability) {
        render(repository, capability, 0);
    }

    public void render(@NonNull LauncherWidgetRepository repository,
                       @NonNull LauncherWidgetHostController.Capability capability, int page) {
        hideWidgetEditOverlay();
        this.repository = repository;
        List<LauncherWidgetRecord> pageRecords = repository.recordsOnPage(page);
        swapWithNeighbour(repository, page, pageRecords);
        boolean populated = !pageRecords.isEmpty();
        grid.refresh(repository.gridDefinition(), pageRecords);
        // An empty page is bare; the one text it shows says the device has no widgets.
        boolean supported = capability == LauncherWidgetHostController.Capability.AVAILABLE;
        empty.setVisibility(populated || supported ? GONE : VISIBLE);
        // The grid stays visible even empty: cell-free surface owns the long-press menu, and the
        // picker span/fit is derived from its real measured pixels.
        grid.setVisibility(VISIBLE);
        setPageState(repository.pageCount(), page);
        // A render in the middle of a motion keeps the neighbour beside the page it shows now.
        if (contentShiftPx != 0f) applyContentShift();
    }


    /** The page bar's pages: what the wall has, in its order, and where the user is. */
    public void setPageBar(@Nullable PageBarModel model) {
        dots.setModel(model);
    }

    /** Where a touch on the page bar goes. */
    public void setPageBarEntry(@Nullable PageBarView.Entry entry) {
        dots.setEntry(entry);
    }

    private float density() { return getResources().getDisplayMetrics().density; }

    /** Updates the indicator and, after a committed swipe, slides the new page's content in. */
    public void setPageState(int count, int current) {
        int previousPage = currentPage;
        pageCount = Math.max(1, count);
        currentPage = Math.max(0, Math.min(pageCount - 1, current));
        applyBand();
        if (pinnedLayer instanceof PagePinnedLayer)
            ((PagePinnedLayer) pinnedLayer).onHomePageShown(currentPage);
        if (pageCommitPending && currentPage != previousPage) {
            pageCommitPending = false;
            enterFromSide(pageCommitDirection, pageCommitDragX, pageCommitVelocity);
        } else if (!pagingDragging) {
            setContentTranslationX(0f);
        }
    }

    public int currentPage() { return currentPage; }

    private final int[] noticeAt = new int[2];

    /** Keeps the notice below the status bar and cutout whatever the page's own top is. */
    private void clearNoticeOfBars() {
        androidx.core.view.WindowInsetsCompat insets =
            androidx.core.view.ViewCompat.getRootWindowInsets(this);
        int barsTop = insets == null ? 0 : insets.getInsets(
            androidx.core.view.WindowInsetsCompat.Type.statusBars()
            | androidx.core.view.WindowInsetsCompat.Type.displayCutout()
            | androidx.core.view.WindowInsetsCompat.Type.captionBar()).top;
        getLocationInWindow(noticeAt);
        int top = com.termux.app.notice.AppNoticePlacement.placementTop(
            com.termux.app.notice.AppNoticePlacement.insetFloor(barsTop, noticeAt[1]), 0,
            getResources().getDisplayMetrics().density);
        LayoutParams params = (LayoutParams) notice.getLayoutParams();
        if (params.topMargin == top) return;
        params.topMargin = top;
        notice.setLayoutParams(params);
    }

    public void showNotice(@NonNull String message) {
        clearNoticeOfBars();
        notice.setText(message); notice.setContentDescription(message); notice.setVisibility(VISIBLE);
        notice.removeCallbacks(hideNotice); notice.postDelayed(hideNotice, 3500);
    }

    // ---- Horizontal page swipe -------------------------------------------------------------
    // The wall's own sideways drag is arbitrated above this page, from the status bar. This
    // intercept claims a stream only when horizontal travel wins the slop race inside the grid,
    // so the grid's own pages move without stealing a vertical scroll or a widget tap.
    //
    // The same slop race decides the palette gesture (HomeSwipePolicy): a press on the free area
    // (the grid's empty cells and the air between widgets) that sets off mostly vertically is
    // claimed here, and its lift is reported up or down. A widget keeps its own touches, a Home
    // float its own, and the dock is never under this view's touch at all.

    @Override public boolean onInterceptTouchEvent(@NonNull MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pagingDragging = false;
                seamDragging = false;
                verticalDragging = false;
                drawerDragging = false;
                if (shadePulling) {
                    // A stream that ended without reaching this view: let the shade go.
                    shadePulling = false;
                    if (listener != null) listener.onFreeAreaPullDownCancel();
                }
                // A swipe on a Home float is the float's, except a sideways one on its terminal
                // when the terminal has no use for it: that one pages as it would beside it.
                boolean onFloat = pinnedLayerHolds(event);
                boolean free = !picker.isOpen() && !editHoldsTouch()
                    && !insideNestedScrollingChild(this, event)
                    && (!onFloat || pinnedLayerYieldsSideways(event));
                // One page still tracks when the seam is open: its forward swipe is the wall's.
                pagingTracking = (runPageCount() > 1 || seamOpen() || seamOpenBackward())
                    && free;
                // A sideways swipe on a widget pages; a vertical one is Home's too (drawer, shade)
                // unless the widget under the finger scrolls vertically, and a vertical one on a
                // float is its terminal's scroll. Only a press on free space is a tap or a warm-up.
                WidgetCellView pressedCell = free && !onFloat ? widgetUnder(event) : null;
                boolean onFreeSpace = free && !onFloat && pressedCell == null;
                verticalCandidate = onFreeSpace
                    || (pressedCell != null && !ownsVerticalSwipe(pressedCell, event));
                freePress = onFreeSpace;
                // An icon carried in from the dock or the drawer: a tap on a widget is not the
                // widget's. The lift is claimed below, so the widget hears a cancel, not a tap.
                widgetTapGuard = pressedCell != null && IconCarry.inProgress();
                twoFingerTracking = false;
                twoFingerDragging = false;
                pinchTracking = false;
                pinchClaimed = false;
                secondTap = watchDoubleTap && freePress && HomeGestures.isSecondTap(lastTapUpMs,
                    lastTapX, lastTapY, event.getEventTime(), event.getX(), event.getY(),
                    ViewConfiguration.getDoubleTapTimeout(), doubleTapSlop);
                // Any press that is not a second tap ends whatever first tap came before it.
                if (!secondTap) lastTapUpMs = -1;
                pagingDownX = event.getX(); pagingDownY = event.getY();
                pagingDownRawX = event.getRawX();
                if (freePress
                    && swipeUpAction == com.termux.app.launcher.home.HomeGestures.Action.DRAWER
                    && listener != null) {
                    listener.onFreeAreaDrawerPressed();
                }
                if (pagingTracking || verticalCandidate) {
                    if (pagingVelocity == null) pagingVelocity = VelocityTracker.obtain();
                    pagingVelocity.clear();
                    pagingVelocity.addMovement(event);
                }
                break;
            case MotionEvent.ACTION_MOVE:
                if (pinchClaimed) return true;
                if (pinchTracking) {
                    float span = pinchSpan(event);
                    float commit = PINCH_COMMIT_DP * getResources().getDisplayMetrics().density;
                    if (com.termux.app.wall.PageOverviewPolicy.isPinchIn(pinchStartSpan, span,
                            commit)) {
                        // The page overview: claimed, so whatever was under the fingers is
                        // cancelled, and the rest of the gesture does nothing more.
                        pinchTracking = false;
                        twoFingerTracking = false;
                        pinchClaimed = true;
                        if (listener != null) listener.onFreeAreaPinchIn();
                        return true;
                    }
                    // Spreading is not a pinch in.
                    if (span - pinchStartSpan > touchSlop) pinchTracking = false;
                }
                if (twoFingerTracking) {
                    float tdx = meanX(event) - twoFingerDownX;
                    float tdy = meanY(event) - twoFingerDownY;
                    if (Math.abs(tdy) > touchSlop && Math.abs(tdy) > Math.abs(tdx)) {
                        // Two fingers going up or down on the free area: the gesture's, and
                        // whatever was under the first finger is cancelled by the claim.
                        twoFingerTracking = false;
                        twoFingerDragging = true;
                        return true;
                    }
                    if (Math.abs(tdx) > touchSlop) twoFingerTracking = false;
                    break;
                }
                if (Math.abs(event.getX() - pagingDownX) > touchSlop
                    || Math.abs(event.getY() - pagingDownY) > touchSlop) {
                    // Travel is not a tap: neither the first nor the second of a double tap.
                    freePress = false;
                    secondTap = false;
                }
                if ((!pagingTracking && !verticalCandidate) || pagingDragging || verticalDragging)
                    break;
                if (editHoldsTouch()) {
                    // A hold turned this press into a widget drag after the page had started
                    // watching it; the drag owns the rest of the gesture, sideways included.
                    pagingTracking = false;
                    verticalCandidate = false;
                    break;
                }
                if (pagingVelocity != null) pagingVelocity.addMovement(event);
                float dx = event.getX() - pagingDownX;
                float dy = event.getY() - pagingDownY;
                HomeSwipePolicy.Axis axis = HomeSwipePolicy.axis(dx, dy, touchSlop);
                if (axis == HomeSwipePolicy.Axis.VERTICAL) {
                    pagingTracking = false;
                    if (verticalCandidate && listener != null
                        && HomeDrawerDragPolicy.claims(swipeUpAction, dx, dy, touchSlop)
                        && listener.onFreeAreaDrawerDragBegin(event.getRawY())) {
                        // Swipe up is the drawer: it follows the finger from this move, which
                        // is not delivered to onTouchEvent.
                        drawerDragging = true;
                        verticalCandidate = false;
                        listener.onFreeAreaDrawerDrag(event.getRawY());
                        return true;
                    }
                    if (verticalCandidate) {
                        // The palette gesture: the grid's long press is cancelled by the claim.
                        verticalDragging = true;
                        // Swipe down may pull the shade under the finger from this move on.
                        shadePulling = dy > 0 && listener != null
                            && listener.onFreeAreaPullDownBegin(event.getRawX(), event.getRawY(),
                                event.getEventTime());
                        return true;
                    }
                } else if (axis == HomeSwipePolicy.Axis.HORIZONTAL) {
                    verticalCandidate = false;
                    if (!pagingTracking) break;
                    int way = dx < 0 ? 1 : -1;
                    if (com.termux.app.wall.WallRow.swipeLeavesRun(currentPage - runFirstPage(),
                            runPageCount(), way, way > 0 ? seamOpen() : seamOpenBackward())) {
                        // Off the run's edge page: the swipe goes on into the row.
                        pagingDragging = true;
                        seamDragging = true;
                        beginSeamDrag(event);
                        return true;
                    }
                    if (runPageCount() <= 1) {
                        // Nothing to page and no seam this way: the swipe is not Home's.
                        pagingTracking = false;
                        break;
                    }
                    pagingDragging = true;
                    // The move that claims the stream is not delivered to onTouchEvent: the
                    // page follows the finger from this move, not the next one.
                    dragContentTo(resistedDrag(event.getX() - pagingDownX));
                    return true;
                }
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                pagingTracking = false;
                verticalCandidate = false;
                secondTap = false;
                // The second finger of a two-finger swipe, when one is set and the first finger
                // is still on the free area; a third finger is nobody's.
                boolean twoOnFree = freePress && event.getPointerCount() == 2
                    && !pagingDragging && !verticalDragging && !editHoldsTouch();
                twoFingerTracking = watchTwoFinger && twoOnFree;
                pinchTracking = twoOnFree;
                if (pinchTracking) pinchStartSpan = pinchSpan(event);
                freePress = false;
                if (twoFingerTracking) {
                    twoFingerDownX = meanX(event);
                    twoFingerDownY = meanY(event);
                }
                break;
            case MotionEvent.ACTION_UP:
                if (widgetTapGuard) {
                    widgetTapGuard = false;
                    freePress = false;
                    secondTap = false;
                    pagingTracking = false;
                    verticalCandidate = false;
                    return true;
                }
                noteTapLift(event);
                pagingTracking = false;
                verticalCandidate = false;
                twoFingerTracking = false;
                pinchTracking = false;
                break;
            case MotionEvent.ACTION_CANCEL:
                widgetTapGuard = false;
                pagingTracking = false;
                verticalCandidate = false;
                twoFingerTracking = false;
                pinchTracking = false;
                freePress = false;
                secondTap = false;
                break;
            default:
                break;
        }
        return pagingDragging || verticalDragging || drawerDragging || twoFingerDragging
            || pinchClaimed;
    }

    /** How far apart the first two fingers are; 0 with fewer. */
    private static float pinchSpan(@NonNull MotionEvent event) {
        if (event.getPointerCount() < 2) return 0f;
        return (float) Math.hypot(event.getX(0) - event.getX(1), event.getY(0) - event.getY(1));
    }

    /**
     * A lift with no travel on the free area, short of a long press: the first tap of a double
     * tap, or its second, which fires the gesture.
     */
    private void noteTapLift(@NonNull MotionEvent event) {
        boolean tap = freePress && !pagingDragging && !verticalDragging
            && event.getEventTime() - event.getDownTime() < ViewConfiguration.getLongPressTimeout();
        boolean second = secondTap;
        freePress = false;
        secondTap = false;
        if (!watchDoubleTap || !tap) {
            lastTapUpMs = -1;
            return;
        }
        if (second) {
            lastTapUpMs = -1;
            if (listener != null) listener.onFreeAreaDoubleTap();
            return;
        }
        lastTapUpMs = event.getEventTime();
        lastTapX = event.getX();
        lastTapY = event.getY();
    }

    /** The two-finger swipe's stream after its claim: the lift of either finger decides. */
    private boolean onTwoFingerTouch(@NonNull MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_UP: {
                if (!twoFingerDragging) return true;
                twoFingerDragging = false;
                float commit = com.termux.app.wall.BorderDrag.KEYBOARD_COMMIT_DP
                    * getResources().getDisplayMetrics().density;
                int way = HomeGestures.twoFingerDirection(meanX(event) - twoFingerDownX,
                    meanY(event) - twoFingerDownY, commit);
                if (way != 0 && listener != null) listener.onFreeAreaTwoFingerSwipe(way < 0);
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                twoFingerDragging = false;
                return true;
            default:
                return true;
        }
    }

    /** The mean of the first two fingers' positions; the one finger's own when only one is down. */
    private static float meanX(@NonNull MotionEvent event) {
        return event.getPointerCount() < 2 ? event.getX()
            : (event.getX(0) + event.getX(1)) / 2f;
    }

    private static float meanY(@NonNull MotionEvent event) {
        return event.getPointerCount() < 2 ? event.getY()
            : (event.getY(0) + event.getY(1)) / 2f;
    }

    @Override public boolean onTouchEvent(@NonNull MotionEvent event) {
        if (pinchClaimed) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                pinchClaimed = false;
            }
            return true;
        }
        if (twoFingerDragging) return onTwoFingerTouch(event);
        if (drawerDragging) return onDrawerTouch(event);
        if (verticalDragging) return onVerticalTouch(event);
        if (!pagingDragging) return false;
        if (seamDragging) return onSeamTouch(event);
        if (pagingVelocity != null) pagingVelocity.addMovement(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                dragContentTo(resistedDrag(event.getX() - pagingDownX));
                return true;
            case MotionEvent.ACTION_UP:
                finishPageDrag(event.getX() - pagingDownX);
                return true;
            case MotionEvent.ACTION_CANCEL:
                pagingDragging = false;
                pagingTracking = false;
                settleContentBack();
                return true;
            default:
                return true;
        }
    }

    /** The drawer's live drag after its claim: the plane follows, the lift or the cancel ends it. */
    private boolean onDrawerTouch(@NonNull MotionEvent event) {
        if (pagingVelocity != null) pagingVelocity.addMovement(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                if (listener != null) listener.onFreeAreaDrawerDrag(event.getRawY());
                return true;
            case MotionEvent.ACTION_UP: {
                drawerDragging = false;
                float velocityY = 0f;
                if (pagingVelocity != null) {
                    pagingVelocity.computeCurrentVelocity(1000);
                    velocityY = pagingVelocity.getYVelocity();
                }
                if (listener != null) listener.onFreeAreaDrawerDragEnd(velocityY);
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                drawerDragging = false;
                if (listener != null) listener.onFreeAreaDrawerDragCancel();
                return true;
            default:
                return true;
        }
    }

    /**
     * The palette gesture's stream after its claim: nothing moves under the finger, and the lift
     * asks up or down by the wall's keyboard swipe rule ({@link HomeSwipePolicy#release}).
     */
    private boolean onVerticalTouch(@NonNull MotionEvent event) {
        if (pagingVelocity != null) pagingVelocity.addMovement(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                if (shadePulling && listener != null) {
                    listener.onFreeAreaPullDown(event.getRawX(), event.getRawY(),
                        event.getEventTime());
                }
                return true;
            case MotionEvent.ACTION_UP: {
                verticalDragging = false;
                verticalCandidate = false;
                float velocityY = 0f;
                if (pagingVelocity != null) {
                    pagingVelocity.computeCurrentVelocity(1000);
                    velocityY = pagingVelocity.getYVelocity();
                }
                float density = getResources().getDisplayMetrics().density;
                int way = HomeSwipePolicy.release(event.getY() - pagingDownY, velocityY,
                    com.termux.app.wall.BorderDrag.KEYBOARD_COMMIT_DP * density,
                    com.termux.app.wall.BorderDrag.KEYBOARD_FLING_DP_PER_SEC * density);
                if (shadePulling) {
                    // The shade had the swipe: it settles by itself, or falls back to opening.
                    shadePulling = false;
                    if (listener != null) {
                        listener.onFreeAreaPullDownEnd(event.getRawX(), event.getRawY(),
                            event.getEventTime(), way);
                    }
                    return true;
                }
                if (way != 0 && listener != null) listener.onFreeAreaVerticalSwipe(way < 0);
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                verticalDragging = false;
                verticalCandidate = false;
                if (shadePulling) {
                    shadePulling = false;
                    if (listener != null) listener.onFreeAreaPullDownCancel();
                }
                return true;
            default:
                return true;
        }
    }

    /** The widget a press lands on, on the page in view; null on free space. */
    @Nullable private WidgetCellView widgetUnder(@NonNull MotionEvent event) {
        if (grid.getVisibility() != VISIBLE) return null;
        for (int i = grid.getChildCount() - 1; i >= 0; i--) {
            View child = grid.getChildAt(i);
            if (child instanceof WidgetCellView && child.getVisibility() == VISIBLE
                && insideView(child, event)) return (WidgetCellView) child;
        }
        return null;
    }

    /**
     * Whether a vertical swipe starting at the event's point is the widget's own: a view there
     * scrolls up or down now, or is a collection, scroller, text field or nested scroller that
     * may (a list too short to scroll today still keeps its swipes). Screen coordinates.
     */
    static boolean ownsVerticalSwipe(@NonNull View view, @NonNull MotionEvent event) {
        if (view.getVisibility() != VISIBLE || !insideView(view, event)) return false;
        if (view instanceof android.widget.AdapterView
            || view instanceof android.widget.ScrollView
            || view instanceof androidx.recyclerview.widget.RecyclerView
            || view instanceof android.widget.EditText
            || view instanceof android.webkit.WebView
            || ViewCompat.isNestedScrollingEnabled(view)
            || view.canScrollVertically(1) || view.canScrollVertically(-1)) return true;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                if (ownsVerticalSwipe(group.getChildAt(i), event)) return true;
            }
        }
        return false;
    }

    private boolean seamOpen() {
        return seam != null && seam.canLeaveForward();
    }

    private boolean seamOpenBackward() {
        return seam != null && seam.canLeaveBackward();
    }

    private void beginSeamDrag(@NonNull MotionEvent event) {
        if (seamVelocity == null) seamVelocity = VelocityTracker.obtain();
        seamVelocity.clear();
        addSeamMovement(event);
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        if (seam != null) seam.begin();
    }

    /** The seam's drag, read on screen: this view moves with the wall the finger is driving. */
    private boolean onSeamTouch(@NonNull MotionEvent event) {
        addSeamMovement(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                if (seam != null) seam.drag(event.getRawX() - pagingDownRawX);
                return true;
            case MotionEvent.ACTION_UP: {
                float velocityX = 0f;
                if (seamVelocity != null) {
                    seamVelocity.computeCurrentVelocity(1000);
                    velocityX = seamVelocity.getXVelocity();
                }
                endSeamDrag();
                if (seam != null) seam.end(velocityX);
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                endSeamDrag();
                if (seam != null) seam.cancel();
                return true;
            default:
                return true;
        }
    }

    private void endSeamDrag() {
        pagingDragging = false;
        pagingTracking = false;
        seamDragging = false;
    }

    private void addSeamMovement(@NonNull MotionEvent event) {
        if (seamVelocity == null) return;
        MotionEvent screen = MotionEvent.obtain(event);
        screen.setLocation(event.getRawX(), event.getRawY());
        seamVelocity.addMovement(screen);
        screen.recycle();
    }

    private float resistedDrag(float dx) {
        boolean pastStart = dx > 0 && currentPage <= runFirstPage();
        boolean pastEnd = dx < 0 && currentPage >= runLastPage();
        return pastStart || pastEnd ? dx * PAGE_EDGE_RESISTANCE : dx;
    }

    private void finishPageDrag(float dx) {
        pagingDragging = false;
        pagingTracking = false;
        float velocityX = 0f;
        if (pagingVelocity != null) {
            pagingVelocity.computeCurrentVelocity(1000);
            velocityX = pagingVelocity.getXVelocity();
        }
        // The one page rule; a drag to the left (negative) brings the next page in.
        turnPage(-com.termux.app.wall.PagePolicy.turn(dx, velocityX,
            Math.max(1, getWidth()), getResources().getDisplayMetrics().density), dx, 0f, velocityX);
    }

    // ---- a drag from outside the page (ScreenDrag) ---------------------------------------------------

    /** Where the content stood when a finger outside the page took it: a settle caught on its way. */
    private float outsideDragFromPx;
    private boolean outsideDragging;

    /** Whether a page of the run in front stands {@code step} away. */
    boolean canDragPage(int step) {
        int to = currentPage + step;
        return step != 0 && to >= runFirstPage() && to <= runLastPage();
    }

    /** A finger outside the page takes it, from where a settle under way has it; false while it is edited or held. */
    boolean beginPageDrag() {
        if (picker.isOpen() || editHoldsTouch() || pagingDragging) return false;
        outsideDragFromPx = contentShiftPx;
        outsideDragging = true;
        return true;
    }

    /** That finger has gone {@code dx} sideways: the page follows as under one of its own. */
    void dragPage(float dx) {
        if (outsideDragging) dragContentTo(outsideDragFromPx + resistedDrag(dx));
    }

    /** That finger let go at {@code dx}, moving at {@code velocityX} px/s: the page {@code step} away comes in, or this one goes back (0). */
    void endPageDrag(int step, float dx, float velocityX) {
        if (!outsideDragging) return;
        outsideDragging = false;
        turnPage(step, dx, outsideDragFromPx, velocityX);
    }

    /** The drag at {@code dx}, begun with the content {@code fromPx} off its rest, ends on the page {@code direction} away. */
    private void turnPage(int direction, float dx, float fromPx, float velocityX) {
        int target = Math.max(runFirstPage(), Math.min(runLastPage(), currentPage + direction));
        // The content moved with the finger, at its speed, except into an end, where it only
        // ever took the resistance's share of the travel and so of the speed too.
        float contentVelocity = resistedDrag(dx) != dx ? velocityX * PAGE_EDGE_RESISTANCE
            : velocityX;
        if (target != currentPage && listener != null) {
            pageCommitPending = true;
            pageCommitDirection = direction;
            pageCommitDragX = fromPx + resistedDrag(dx);
            pageCommitVelocity = velocityX;
            listener.onPageChangeRequested(target);
            if (pageCommitPending) { // the coordinator did not re-render; recover in place
                pageCommitPending = false;
                settleContentBack(contentVelocity);
            }
        } else {
            settleContentBack(contentVelocity);
        }
    }

    /**
     * The turned page's content starts the settle where the neighbour layer stood: the real grid
     * now shows the page the finger brought in, posed as that layer was, and the layer carries the
     * page that leaves (see {@link #syncNeighbour}). Without a drag (a page change from elsewhere)
     * it is the page coming in from the side the turn heads for.
     */
    private void enterFromSide(int direction, float dragX, float velocityPxPerSec) {
        if (instantMotion()) { setContentTranslationX(0f); return; }
        float start = direction > 0 ? getWidth() + dragX : dragX - getWidth();
        setContentTranslationX(start);
        // The page just rendered lays out and draws on the next frame, which can take as long as
        // the whole settle (#173): posed at the start for that frame, the spring's clock starts
        // on the frame after, still carrying the release's speed.
        animateContentTranslationX(velocityPxPerSec, true);
    }

    private void settleContentBack() {
        settleContentBack(0f);
    }

    private void settleContentBack(float velocityPxPerSec) {
        if (instantMotion() || contentShiftPx == 0f) { setContentTranslationX(0f); return; }
        animateContentTranslationX(velocityPxPerSec);
    }

    /** Reduce motion, or Animation speed at Off: the page lands at once. */
    private boolean instantMotion() {
        return reducedMotion || motionScale <= 0f;
    }

    private void setContentTranslationX(float value) {
        cancelContentSettle();
        moveContent(value);
    }

    /**
     * The finger moves the content: a settle under way is cut short, but what waits for it
     * ({@link #runWhenContentSettles}) keeps waiting for the settle this drag ends in, so a Home
     * crossing's landing never runs with the finger down (C7).
     */
    private void dragContentTo(float value) {
        ValueAnimator settle = contentSettle;
        contentSettle = null;
        if (settle != null) settle.cancel();
        moveContent(value);
    }

    /**
     * Stops the settle under way, if one is. A settle still held behind its gate has not started,
     * and cancelling it tells no listener, so the settle is let go of here rather than in its end
     * listener.
     */
    private void cancelContentSettle() {
        ValueAnimator settle = contentSettle;
        contentSettle = null;
        if (settle != null) settle.cancel();
        runAfterSettle();
    }

    /**
     * Whether the page's content is settling, a page sliding in or back: from the moment the
     * settle is posed, held clock included, until it lands or is cut short.
     */
    public boolean isContentSettling() {
        return contentSettle != null;
    }

    /**
     * Runs {@code action} once the settle under way lands or is cut short, or now if none is:
     * work too heavy for a settle's frames waits for it (#173).
     */
    public void runWhenContentSettles(@NonNull Runnable action) {
        if (contentSettle == null) {
            action.run();
            return;
        }
        afterSettle.add(action);
    }

    /**
     * Runs {@code action} once the turn being rendered is at rest: after this pass, where the
     * settle is posed, and then after that settle; soon after, when nothing moves.
     */
    public void runAtRest(@NonNull Runnable action) {
        post(() -> runWhenContentSettles(action));
    }

    private void runAfterSettle() {
        if (contentSettle != null || afterSettle.isEmpty()) return;
        java.util.List<Runnable> waiting = new java.util.ArrayList<>(afterSettle);
        afterSettle.clear();
        for (Runnable action : waiting) action.run();
    }

    /** What waits for the settle under way; see {@link #runWhenContentSettles}. */
    private final java.util.List<Runnable> afterSettle = new java.util.ArrayList<>(1);

    private void moveContent(float value) {
        contentShiftPx = value;
        applyContentShift();
        if (listener != null) listener.onContentShifted();
    }

    /** Draws {@link #contentShiftPx} through the chosen effect onto everything the page shows. */
    private void applyContentShift() {
        int width = getWidth();
        float position = width <= 0 ? 0f : contentShiftPx / width;
        // A turn is a page with another page that way; a pull against either end only slides.
        boolean turning = position < 0f ? currentPage < runLastPage()
            : position > 0f && currentPage > runFirstPage();
        // A widget carried across pages in edit mode turns them with the plain slide: its drop
        // is aimed at the grid, which must not be scaled or turned under it.
        HomePageTransition effect = widgetEditActive() ? HomePageTransition.SLIDE : transition;
        effect.transform(position, width, turning, contentTransform);
        // An effect that scales, fades or turns the page draws it from one layer for the frames
        // of the motion, so its widgets and floats are not drawn again under each new transform.
        setContentLayered(effect != HomePageTransition.SLIDE && contentShiftPx != 0f);
        applyTransform(grid);
        applyTransform(empty);
        if (pinnedLayer != null) {
            pinnedLayer.animate().cancel();
            applyTransform(pinnedLayer);
        }
        syncNeighbour(position, width, effect, turning);
    }

    /**
     * Keeps the second page layer: while the content is off its rest and a page lies that way,
     * the layer holds that page ({@code currentPage} + 1 for a drag to the left, - 1 to the right)
     * and is posed by the same effect one page width from the page on screen. It is bound when
     * the page it should hold changes, never per frame, and dropped once the content is at rest.
     * Not during the edit mode's page flips, which only slide a single page.
     */
    private void syncNeighbour(float position, int width, @NonNull HomePageTransition effect,
                               boolean turning) {
        int want = turning && repository != null && width > 0 && contentShiftPx != 0f
            && !widgetEditActive() ? currentPage + (position < 0f ? 1 : -1) : -1;
        if (want < 0) {
            if (neighbour != null && neighbour.getVisibility() == VISIBLE) dropNeighbour();
            return;
        }
        if (!NeighbourBinding.reusable(neighbour != null, neighbourPage, neighbourRevision,
            want, repository == null ? 0L : repository.revision())) {
            bindNeighbour(want);
        } else if (neighbour != null && neighbour.getVisibility() != VISIBLE) {
            neighbour.setLayerType(contentLayered ? LAYER_TYPE_HARDWARE : LAYER_TYPE_NONE, null);
            neighbour.setVisibility(VISIBLE);
        }
        WidgetGridView layer = neighbour;
        if (layer == null) return;
        float other = position + (position < 0f ? 1f : -1f);
        effect.transform(other, width, true, neighbourTransform);
        applyTransform(layer, neighbourTransform);
        // Depth sinks the page leaving forward and Stack the one under the stack: the one that
        // slides goes over it, whichever of the two pages that is.
        boolean under = effect == HomePageTransition.STACK ? position < 0f
            : effect == HomePageTransition.DEPTH && position > 0f;
        placeNeighbour(layer, under);
    }

    /**
     * The neighbour layer's place in the child order: just under the page's grid while it is the
     * page that sinks, just over it otherwise. Only moves it when the answer changed (a swipe that
     * turns round), and by detaching and attaching, so nothing leaves the window or lays out.
     */
    @androidx.annotation.VisibleForTesting
    void placeNeighbour(@NonNull WidgetGridView layer, boolean under) {
        int at = indexOfChild(layer);
        int gridAt = indexOfChild(grid);
        if (at < 0 || gridAt < 0 || (under ? at < gridAt : at > gridAt)) return;
        ViewGroup.LayoutParams params = layer.getLayoutParams();
        detachViewFromParent(layer);
        attachViewToParent(layer, under ? indexOfChild(grid) : indexOfChild(grid) + 1, params);
        invalidate();
    }

    private void bindNeighbour(int page) {
        LauncherWidgetRepository source = repository;
        if (source == null) return;
        WidgetGridView layer = neighbour;
        if (layer == null) {
            layer = new WidgetGridView(getContext());
            layer.setCameraDistance(CAMERA_DISTANCE_DP * getResources().getDisplayMetrics().density);
            layer.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            neighbour = layer;
            addView(layer, indexOfChild(grid) + 1, new LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        }
        LayoutParams params = (LayoutParams) layer.getLayoutParams();
        params.bottomMargin = ((LayoutParams) grid.getLayoutParams()).bottomMargin;
        layer.setLayoutParams(params);
        layer.mirrorConfigFrom(grid);
        layer.clear();
        layer.refresh(source.gridDefinition(), source.recordsOnPage(page));
        layer.setLayerType(contentLayered ? LAYER_TYPE_HARDWARE : LAYER_TYPE_NONE, null);
        layer.setVisibility(VISIBLE);
        neighbourPage = page;
        neighbourRevision = source.revision();
    }

    /**
     * A swipe that ends where it began hides the layer and keeps its cells, bound to the page and
     * wall revision they were built for, so the next drag toward that page builds nothing. Any
     * render that does not turn onto that page lets them go.
     */
    private void dropNeighbour() {
        WidgetGridView layer = neighbour;
        if (layer == null) { neighbourPage = -1; return; }
        layer.setVisibility(GONE);
    }

    private void releaseNeighbour() {
        neighbourPage = -1;
        WidgetGridView layer = neighbour;
        if (layer == null) return;
        layer.clear();
        layer.setVisibility(GONE);
    }

    /**
     * A turn onto the page the second layer holds: the two grids trade cells, the page arriving
     * takes the layer's and the page leaving hands the layer its own. A cell moves by detaching
     * and attaching, never leaving the window, so no built-in stops and starts inside the touch
     * handler. Any other render drops what the layer holds, as it always did.
     */
    private void swapWithNeighbour(@NonNull LauncherWidgetRepository source, int page,
                                   @NonNull List<LauncherWidgetRecord> pageRecords) {
        WidgetGridView layer = neighbour;
        int leaving = currentPage;
        boolean swap = layer != null && layer.getVisibility() == VISIBLE && neighbourPage == page
            && neighbourRevision == source.revision() && leaving != page
            && leaving >= 0 && leaving < source.pageCount();
        if (!swap) { releaseNeighbour(); return; }
        List<LauncherWidgetRecord> leavingRecords = source.recordsOnPage(leaving);
        grid.adoptCellsFrom(layer, pageRecords);
        layer.clear();
        layer.mirrorConfigFrom(grid);
        layer.adoptCellsFrom(grid, leavingRecords);
        layer.refresh(source.gridDefinition(), leavingRecords);
        neighbourPage = leaving;
    }

    /**
     * Whether {@code view} stands in the second page layer: a cell of the Home page beside the
     * one in front, kept for the next turn, shown or not.
     */
    public boolean heldAside(@NonNull View view) {
        WidgetGridView layer = neighbour;
        if (layer == null) return false;
        for (android.view.ViewParent parent = view.getParent(); parent != null; parent = parent.getParent()) {
            if (parent == layer) return true;
        }
        return false;
    }

    /** The second page layer, shown or hidden with the page it keeps; for tests. */
    @androidx.annotation.VisibleForTesting
    @Nullable WidgetGridView keptLayer() {
        return neighbour;
    }

    /** The second page layer's grid while a motion has one; for tests. */
    @androidx.annotation.VisibleForTesting
    @Nullable WidgetGridView neighbourGrid() {
        return neighbour != null && neighbour.getVisibility() == VISIBLE ? neighbour : null;
    }

    @androidx.annotation.VisibleForTesting
    int neighbourPage() { return neighbourGrid() == null ? -1 : neighbourPage; }

    /** Whether the page's content draws through a hardware layer: only while an effect moves it. */
    private void setContentLayered(boolean layered) {
        if (contentLayered == layered) return;
        contentLayered = layered;
        int type = layered ? LAYER_TYPE_HARDWARE : LAYER_TYPE_NONE;
        grid.setLayerType(type, null);
        empty.setLayerType(type, null);
        if (pinnedLayer != null) pinnedLayer.setLayerType(type, null);
        if (neighbour != null) neighbour.setLayerType(type, null);
    }

    private void applyTransform(@NonNull View view) {
        applyTransform(view, contentTransform);
    }

    /** A page's scale here is only ever the page transition's ({@link #applyTransform}). */
    @Override
    public float glassPoseScale(@NonNull View page) {
        return page.getScaleX();
    }

    private void applyTransform(@NonNull View view, @NonNull HomePageTransition.Transform t) {
        view.setTranslationX(t.translationX);
        view.setScaleX(t.scale);
        view.setScaleY(t.scale);
        view.setAlpha(t.alpha);
        view.setRotationY(t.rotationY);
        int width = view.getWidth() > 0 ? view.getWidth() : getWidth();
        view.setPivotX(t.pivotXFraction * width);
        view.setPivotY(view.getHeight() / 2f);
    }

    /**
     * How far the page's content stands off its rest, as a fraction of the pane's width,
     * positive to the right: mid-swipe, and while a page slides in or back. 0 at rest. The
     * wallpaper pans by this whatever effect draws the page.
     */
    public float contentShiftFraction() {
        int width = getWidth();
        return width <= 0 ? 0f : contentShiftPx / width;
    }

    /**
     * The settle a page rides once the finger lets go: the wall's own spring, so a flick settles
     * fast and a slow drag slow on Home as on the wall (#153).
     */
    @NonNull
    static SettleSpring settleSpring(float shiftPx, float velocityPxPerSec, float springTime) {
        return SettleSpring.page(shiftPx, velocityPxPerSec, springTime);
    }

    /** Settles the content from where it stands to rest, starting at {@code velocityPxPerSec}. */
    private void animateContentTranslationX(float velocityPxPerSec) {
        animateContentTranslationX(velocityPxPerSec, false);
    }

    /**
     * @param afterNextDraw whether the spring's clock waits for the window's next draw, the
     *                      arriving page's first ({@link com.termux.app.wall.FirstDrawGate}); the
     *                      content stands where it is until then
     */
    private void animateContentTranslationX(float velocityPxPerSec, boolean afterNextDraw) {
        // Replaced, not cut short: what waits for the settle waits for this one too.
        ValueAnimator previous = contentSettle;
        contentSettle = null;
        if (previous != null) previous.cancel();
        final SettleSpring spring = settleSpring(contentShiftPx, velocityPxPerSec,
            AnimationSpeed.springTime(getContext()));
        final long duration = spring.durationMs(SettleSpring.PAGE_REST_PX);
        // The animator is the clock only; the spring says where the page stands.
        ValueAnimator settle = ValueAnimator.ofFloat(0f, 1f);
        settle.setDuration(duration);
        settle.setInterpolator(null);
        // The page reports each frame, so the wallpaper pans on the page's own curve.
        settle.addUpdateListener(animation -> {
            float fraction = animation.getAnimatedFraction();
            moveContent(fraction >= 1f ? 0f : spring.displacementAt(fraction * duration / 1000f));
        });
        settle.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (contentSettle != animation) return;
                contentSettle = null;
                runAfterSettle();
            }
        });
        contentSettle = settle;
        if (!afterNextDraw) {
            settle.start();
            return;
        }
        com.termux.app.wall.FirstDrawGate.afterNextDraw(this).then(() -> {
            // Not once another motion has taken the content over.
            if (contentSettle == settle && !settle.isStarted()) settle.start();
        });
    }

    private static boolean insideNestedScrollingChild(@NonNull ViewGroup parent,
                                                      @NonNull MotionEvent event) {
        for (int i = parent.getChildCount() - 1; i >= 0; i--) {
            View child = parent.getChildAt(i);
            if (child.getVisibility() != VISIBLE || !insideView(child, event)) continue;
            if (ViewCompat.isNestedScrollingEnabled(child)) return true;
            if (child instanceof ViewGroup
                && insideNestedScrollingChild((ViewGroup) child, event)) return true;
        }
        return false;
    }

    private static boolean insideView(@NonNull View view, @NonNull MotionEvent event) {
        if (view.getWidth() <= 0 || view.getHeight() <= 0) return false;
        int[] location = new int[2];
        view.getLocationOnScreen(location);
        return event.getRawX() >= location[0] && event.getRawX() < location[0] + view.getWidth()
            && event.getRawY() >= location[1] && event.getRawY() < location[1] + view.getHeight();
    }

    @Override protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(hintCoverCheck);
        if (contentSettle != null) {
            ValueAnimator settle = contentSettle;
            // A settle still held behind its gate is started so that end() lands it.
            if (!settle.isStarted()) settle.start();
            settle.end();
            contentSettle = null;
        }
        runAfterSettle();
        if (pagingVelocity != null) { pagingVelocity.recycle(); pagingVelocity = null; }
        if (seamVelocity != null) { seamVelocity.recycle(); seamVelocity = null; }
        // The picker's frame stays in the sheets layer: the pane and that layer leave with their
        // window together, and the next attach moves the frame to the new window's layer.
        carry = null;
        super.onDetachedFromWindow();
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    /** Live blur records what draws beneath a float's glass through this container. */
    @Override
    public void drawChildForBackdrop(@androidx.annotation.NonNull android.graphics.Canvas canvas,
                                     @androidx.annotation.NonNull android.view.View child) {
        drawChild(canvas, child, getDrawingTime());
    }
}
