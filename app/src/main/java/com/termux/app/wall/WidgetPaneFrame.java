package com.termux.app.wall;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.chrome.CornerHold;
import com.termux.app.chrome.CornerHoldArbiter;
import com.termux.app.chrome.CornerTabGlyphs;
import com.termux.app.chrome.CornerZones;
import com.termux.app.haptics.Haptics;
import com.termux.app.terminal.PaneContentFrame;
import com.termux.app.terminal.PaneGlass;
import com.termux.app.terminal.PaneGlassBackdropView;
import com.termux.app.terminal.PaneBorderStyle;
import com.termux.app.terminal.PaneRim;
import com.termux.app.terminal.PaneSurfaceStyle;
import com.termux.view.HoldTiming;

/**
 * The wall's Widgets page: the app-widget grid wearing a terminal pane's dress. It is a
 * {@link PaneContentFrame} like a terminal pane, dressed by {@link PaneGlass} and
 * {@link PaneRim} from the same {@link PaneSurfaceStyle} the panes read, so nothing here can
 * drift from the surface the user tuned.
 *
 * <p>The grid view is moved in rather than inflated: there is one widget grid in the app, and it
 * keeps its app-widget host views across the move.
 *
 * <p>A <em>hold</em> on one of the page's four corners drops the same tab the display window's
 * corners drop, with the page's own buttons: the pencil that starts editing the widgets, the plus
 * that adds a page, the wallpaper and help. Home has no minimal mode (ADR 0008:
 * the Home layout is worn whatever minimal mode says), so the minimal button every
 * window's tab carries is not here.
 * It comes out of the corner that was touched, so the tab lands under the thumb that asked for it.
 * While a widget is being edited the corners rest: the edit bar at the foot of the screen
 * ({@link com.termux.app.editmode.WidgetEditBar}) carries Add widget, the grid's size and the
 * Undo, Revert and Done glyphs (#506). Everything between the corners is the widgets': a grid that reaches the
 * rim is touchable to its last pixel.
 */
public final class WidgetPaneFrame extends PaneContentFrame
    implements com.termux.app.launcher.widget.builtin.BuiltinWidgetView.GlassSource, DressedPage {

    /**
     * The built-in widgets live on this page, fed the Look's glass and Corners
     * ({@link PaneSurfaceStyle#lookGlass}: Global's values, not the terminal's).
     */
    private final java.util.Set<com.termux.app.launcher.widget.builtin.BuiltinWidgetView>
        mGlassWidgets = new java.util.LinkedHashSet<>();

    @Nullable @Override public PaneSurfaceStyle widgetGlassStyle() {
        return com.termux.app.chrome.HomeCardDress.look(mStyle);
    }

    /**
     * The Look's "Widgets on glass". Read once while the page is attached and kept in step by the
     * store's listener, since a dress pass runs on every slider tick; read on each pass while
     * detached, when nothing watches the store.
     */
    private boolean mWidgetsOnGlass;
    /** Whether {@link #mWidgetsOnGlass} is kept in step by {@link #mWidgetsOnGlassListener}. */
    private boolean mWidgetsOnGlassWatched;
    @Nullable private android.content.SharedPreferences mWidgetsOnGlassStore;
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener
        mWidgetsOnGlassListener = (store, key) -> {
            // The Widgets cells (ADR 0017): glass off is Opacity 100 at Frost 0 there. A Widgets
            // cell redresses the cards; a Global or page cell only when it moves the switch, since
            // the chrome pass already redresses on the Look's own change.
            com.termux.shared.termux.settings.preferences.LookGrid.Key cell = key == null ? null
                : com.termux.shared.termux.settings.preferences.LookGrid.parse(key);
            if (key != null && (cell == null || (cell.element != null && cell.element
                    != com.termux.shared.termux.settings.preferences.LookGrid.Element.WIDGETS))) {
                return;
            }
            boolean before = mWidgetsOnGlass;
            readWidgetsOnGlass();
            if (mWidgetsOnGlass != before || (cell != null && cell.element != null))
                redressWidgets();
        };

    @Override public boolean widgetsOnGlass() { return mWidgetsOnGlass; }

    private void readWidgetsOnGlass() {
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences prefs =
            com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences
                .build(getContext(), false);
        mWidgetsOnGlass = prefs != null && prefs.isWidgetsOnGlassEnabled();
    }

    private void watchWidgetsOnGlass() {
        unwatchWidgetsOnGlass();
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences prefs =
            com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences
                .build(getContext(), false);
        android.content.SharedPreferences store = prefs == null ? null
            : prefs.getSharedPreferences();
        mWidgetsOnGlass = prefs != null && prefs.isWidgetsOnGlassEnabled();
        if (store == null) return;
        com.termux.shared.settings.preferences.PreferenceDraft.listen(store, mWidgetsOnGlassListener);
        mWidgetsOnGlassStore = store;
        mWidgetsOnGlassWatched = true;
    }

    private void unwatchWidgetsOnGlass() {
        if (mWidgetsOnGlassStore != null)
            com.termux.shared.settings.preferences.PreferenceDraft.unlisten(mWidgetsOnGlassStore, mWidgetsOnGlassListener);
        mWidgetsOnGlassStore = null;
        mWidgetsOnGlassWatched = false;
    }

    @Override public void addGlassWidget(
            @NonNull com.termux.app.launcher.widget.builtin.BuiltinWidgetView widget) {
        mGlassWidgets.add(widget);
        syncLookWorn();
    }

    /** The page bar's pill holds the blur frame while it is dressed in glass. */
    private boolean mBarGlassWanted;

    @Override public void setBarGlassWanted(boolean wanted) {
        if (mBarGlassWanted == wanted) return;
        mBarGlassWanted = wanted;
        syncLookWorn();
    }

    @Override public void removeGlassWidget(
            @NonNull com.termux.app.launcher.widget.builtin.BuiltinWidgetView widget) {
        mGlassWidgets.remove(widget);
        syncLookWorn();
    }

    // A widget's glass blurs what is beneath it at the Look's blur, the stored frame's own.
    @Override public boolean liveBlur() {
        return mHost != null && mHost.liveBlur();
    }

    @Nullable @Override
    public com.termux.app.chrome.LivePicture attachLiveGlass(@NonNull View slab,
                                                             @Nullable Runnable redress) {
        return attachLiveGlass(slab, -1, redress);
    }

    @Nullable @Override
    public com.termux.app.chrome.LivePicture attachLiveGlass(@NonNull View slab, int blurDp,
                                                             @Nullable Runnable redress) {
        com.termux.app.chrome.LookGlassStyle look = mStyle == null ? null : mStyle.lookGlass();
        if (mLiveGlass == null || look == null) return null;
        return mLiveGlass.wear(slab, blurDp >= 0 ? blurDp : look.spec().blurDp, redress);
    }

    @Override public void detachLiveGlass(@NonNull View slab) {
        if (mLiveGlass != null) mLiveGlass.drop(slab);
    }

    @Override public void cellsReparented(@NonNull java.util.List<View> cells, @NonNull View from) {
        if (mLiveGlass != null) mLiveGlass.reparented(cells, from);
    }

    /** Where a widget's glass is worn and given back; the Home page's glass. */
    public interface Glass {
        /** The slab's live picture at {@code blurDp}; null while another kind is granted. */
        @Nullable
        com.termux.app.chrome.LivePicture wear(@NonNull View slab, int blurDp,
                                               @Nullable Runnable redress);

        /** The slab gave its glass back. */
        void drop(@NonNull View slab);

        /** {@code cells} left {@code from} for another grid without a layout. */
        default void reparented(@NonNull java.util.List<View> cells, @NonNull View from) {}
    }

    public void setGlass(@Nullable Glass glass) {
        mLiveGlass = glass;
    }

    /**
     * Battery saver, outline text and the system contrast, watched while the page is attached:
     * a change re-dresses its widgets at once instead of at the next dress pass.
     */
    @Nullable private com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass.SystemWatch
        mSystemWatch;

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (mSystemWatch == null) {
            mSystemWatch = new com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass
                .SystemWatch(getContext(), this::redressWidgets);
        }
        mSystemWatch.start();
        watchWidgetsOnGlass();
    }

    /**
     * A system ask for the solid card or the "Widgets on glass" switch changed: the frame is held
     * or let go, the widgets re-dress. Also run by the activity when Home's own polarity moves.
     */
    public void redressWidgets() {
        syncLookWorn();
        PaneSurfaceStyle look = widgetGlassStyle();
        for (com.termux.app.launcher.widget.builtin.BuiltinWidgetView widget
                : new java.util.ArrayList<>(mGlassWidgets))
            widget.onGlassStyle(look);
    }

    /**
     * The Look holds a blur frame for these widgets only while one of them would wear its glass:
     * not for a widget that battery saver, outline text or high contrast draws solid.
     */
    private void syncLookWorn() {
        com.termux.app.chrome.LookGlassStyle look = mStyle == null ? null : mStyle.lookGlass();
        if (look == null) return;
        boolean worn = mBarGlassWanted;
        for (com.termux.app.launcher.widget.builtin.BuiltinWidgetView widget : mGlassWidgets) {
            if (worn) break;
            if (widget.wantsGlassFrame()) {
                worn = true;
                break;
            }
        }
        look.setWorn(worn);
    }

    /** What the page needs from the launcher. */
    public interface Host {
        /**
         * The pencil: start editing the widgets, exactly as the long-press menu does. False when
         * there is no widget to edit, and the pencil offers the grid's size on its own.
         */
        boolean editWidgets();
        default void showHelpOverlay() {}
        /** The sheets' glass the edit bar wears; null wears the solid sheet fill. */
        @Nullable default com.termux.app.surfaces.EditSurfaceLook.Glass sheetGlass() { return null; }
        /** The sliders: open the Appearance editor on this place, as every corner tab does. */
        default void openSurfaceEditor() {}
        /** Whether the launcher is in minimal mode, which the tab's glyph shows. */
        default boolean isMinimalMode() { return false; }
        /** The minimal-mode glyph: turn minimal mode on or off, as every corner tab does. */
        default void toggleMinimalMode() {}
        /** The columns the grid is showing now. */
        int widgetGridColumns();
        /** The rows the grid is showing now. */
        int widgetGridRows();
        /** What this wall can hold; the wheels offer no more than that. */
        @NonNull default com.termux.app.launcher.widget.WidgetGridCaps widgetGridCaps() {
            return com.termux.app.launcher.widget.WidgetGridCaps.unbounded();
        }
        /** A wheel moved: keep the grid this size, and reflow the page onto it. */
        void setWidgetGrid(int columns, int rows);
        /** Whether Live blur is in effect now. */
        default boolean liveBlur() { return false; }
    }

    /** The buttons the page's border tab carries. */
    private static final int ACTION_EDIT = 1;
    private static final int ACTION_HELP = 3;
    /** The plus: another widgets page, which the pane turns to. */
    private static final int ACTION_ADD_PAGE = 8;
    /** "Appearance": the Appearance editor on Home's card, as every corner tab opens it. */
    private static final int ACTION_APPEARANCE = 9;
    /** Minimal mode on or off; the glyph shows which. The same button every place's tab has. */
    private static final int ACTION_MINIMAL = 10;

    private final PaneRim mRim = new PaneRim();
    @Nullable private PaneGlassBackdropView mGlass;
    @Nullable private View mGrid;
    @Nullable private PaneSurfaceStyle mStyle;
    @Nullable private PaneControlsView mControls;
    @Nullable private Host mHost;
    @Nullable private Glass mLiveGlass;
    @Nullable private com.termux.app.launcher.widget.WidgetGridSizePopup mGridSizePopup;
    /** The edit bar while widgets are being edited; made on the first session. */
    @Nullable private com.termux.app.editmode.WidgetEditBar mEditBar;
    private boolean mEditing;
    private int mPressedAction = PaneControlsView.ACTION_NONE;
    /** The corner the finger landed in, from its landing to its lift, held or not. */
    private int mPressedCorner = CornerZones.NONE;
    /** Who owns a finger down in a corner square: the widgets under it, or this corner. */
    private final CornerHoldArbiter mHold = new CornerHoldArbiter();
    /**
     * Its own handler rather than {@link View#postDelayed}: a detached view queues those until it
     * is attached, and the hold has to fire whether or not this page is on screen yet.
     */
    private final Handler mHoldHandler = new Handler(Looper.getMainLooper());
    private final Runnable mHoldElapsed = this::onHoldElapsed;
    /** Whether the tab was out when the finger landed: a corner hold puts it away, or moves it. */
    private boolean mShownAtDown;
    /** And which corner it was out of, so a hold on another corner moves it rather than closing it. */
    private int mShownCornerAtDown = CornerZones.NONE;
    private boolean mTouchMoved;
    private float mDownX, mDownY;
    /** True only inside {@link #cancelGridGesture()}: that cancel is the grid's, not the page's. */
    private boolean mCancellingGrid;

    public WidgetPaneFrame(Context context) {
        super(context);
    }

    public WidgetPaneFrame(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        mGlass = findViewById(R.id.widget_pane_glass);
        PaneGlass.followLayout(mGlass);
        mGrid = findViewById(R.id.widget_pane);
        setPaneContent(mGrid);
        // The tab sits above everything, drawn only while shown; the frame itself answers the
        // taps, so the view never stands between a finger and a widget.
        mControls = new PaneControlsView(getContext());
        mControls.setListener(this::runControl);
        addView(mControls, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        applyRestingActions();
    }

    public void setHost(@Nullable Host host) {
        mHost = host;
        refreshEditBar();
    }

    @Nullable
    public View grid() {
        return mGrid;
    }

    /** Runs {@code work} once the Home page's turn under way is at rest; at once without a page view. */
    public void runAtRest(@NonNull Runnable work) {
        if (mGrid instanceof com.termux.app.launcher.widget.WidgetPaneView) {
            ((com.termux.app.launcher.widget.WidgetPaneView) mGrid).runAtRest(work);
        } else {
            work.run();
        }
    }

    /** Whether {@code view} is in a cell held aside: on the Home page beside the one in front. */
    public boolean heldAside(@NonNull View view) {
        return mGrid instanceof com.termux.app.launcher.widget.WidgetPaneView
            && ((com.termux.app.launcher.widget.WidgetPaneView) mGrid).heldAside(view);
    }

    /**
     * The widget edit session opened or closed. Editing, the edit bar stands at the foot of the
     * screen and the corner tab goes away; leaving editing takes the bar down.
     */
    public void applyWidgetEditing(boolean editing) {
        if (mEditing == editing) return;
        mEditing = editing;
        dismissGridSizePopup();
        if (mControls != null) mControls.dismiss();
        if (editing) showEditBar();
        else if (mEditBar != null) {
            mEditBar.setVisibility(GONE);
            mEditBar.syncLook();
        }
    }

    /** The edit bar, for a test that taps its chips and glyphs; null before the first session. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    com.termux.app.editmode.WidgetEditBar editBar() {
        return mEditBar;
    }

    /**
     * Puts the edit bar up in the window's editor layer, across the foot of the screen and clear of
     * the system bars; made once and kept, so a session's start costs only a visibility change.
     */
    @Nullable
    @androidx.annotation.VisibleForTesting
    com.termux.app.surfaces.EditSurfaceLook.Glass editBarGlass() {
        return mHost == null ? null : mHost.sheetGlass();
    }

    private void showEditBar() {
        if (mEditBar == null) {
            mEditBar = new com.termux.app.editmode.WidgetEditBar(getContext(),
                new com.termux.app.editmode.WidgetEditBar.Actions() {
                    @Override public void onAddWidget() {
                        if (pane() != null) pane().addWidgetFromEdit();
                    }
                    @Override public void onGridSize(@NonNull View chip) { openGridSizePopup(chip); }
                    // The old toolbar's ?: the same help overlay the corner tab's ? opens.
                    @Override public void onHelp() { if (mHost != null) mHost.showHelpOverlay(); }
                    @Override public void onUndo() { if (pane() != null) pane().undoWidgetEdit(); }
                    @Override public void onRevert() {
                        if (pane() != null) pane().revertWidgetEdit();
                    }
                    @Override public void onDone() { if (pane() != null) pane().commitWidgetEdit(); }
                    @Override public void onRemoveWidget() {
                        if (pane() != null) pane().removeWidgetFromEdit();
                    }
                    @Override public void onWidgetSettings() {
                        if (pane() != null) pane().openWidgetSettingsFromEdit();
                    }
                }, editBarGlass());
            androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(mEditBar, (bar, insets) -> {
                fitEditBar(insets);
                return insets;
            });
            android.widget.FrameLayout.LayoutParams params = new android.widget.FrameLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT,
                android.view.Gravity.BOTTOM);
            View root = getRootView();
            if (root == this || !com.termux.app.window.WindowLayers.add(root::findViewById,
                    com.termux.app.window.WindowLayer.EDITOR, mEditBar, params)) {
                // Not in a window yet (a test's bare page): the page itself holds the bar.
                addView(mEditBar, params);
            }
            com.termux.app.launcher.widget.WidgetPaneView pane = pane();
            if (pane != null) {
                pane.setWidgetEditWatcher(() -> {
                    if (mEditBar == null) return;
                    mEditBar.setChanges(pane.widgetEditChanges());
                    syncEditBarSelection(pane);
                });
            }
        }
        refreshEditBar();
        mEditBar.setVisibility(VISIBLE);
        mEditBar.syncLook();
        // Not left to a dispatch: a sibling that consumed the insets would leave the bar under the
        // navigation bar.
        fitEditBar(null);
        androidx.core.view.ViewCompat.requestApplyInsets(mEditBar);
    }

    /**
     * Pads the edit bar clear of the system bars plus {@link #EDIT_BAR_GAP_DP}. Reads the window's
     * own insets, since an earlier sibling in the layer may have consumed the dispatched ones
     * (a targetSdk 28 app gets the legacy dispatch); {@code dispatched} is the fallback while the
     * bar has no window. Pads only when the numbers differ.
     */
    private void fitEditBar(@Nullable androidx.core.view.WindowInsetsCompat dispatched) {
        com.termux.app.editmode.WidgetEditBar bar = mEditBar;
        if (bar == null) return;
        androidx.core.view.WindowInsetsCompat insets =
            androidx.core.view.ViewCompat.getRootWindowInsets(bar);
        if (insets == null) insets = dispatched;
        androidx.core.graphics.Insets bars = insets == null ? androidx.core.graphics.Insets.NONE
            : insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars());
        int gap = Math.round(EDIT_BAR_GAP_DP * getResources().getDisplayMetrics().density);
        int left = bars.left + gap, right = bars.right + gap, bottom = bars.bottom + gap;
        if (bar.getPaddingLeft() == left && bar.getPaddingRight() == right
            && bar.getPaddingBottom() == bottom && bar.getPaddingTop() == 0) return;
        bar.setPadding(left, 0, right, bottom);
    }

    /** The room between the edit bar and the screen's edges, dp. */
    private static final int EDIT_BAR_GAP_DP = 8;

    /** The bar reads the grid's size and the session's changes as they are now. */
    private void refreshEditBar() {
        if (mEditBar == null) return;
        if (mHost != null) mEditBar.setGrid(mHost.widgetGridColumns(), mHost.widgetGridRows());
        com.termux.app.launcher.widget.WidgetPaneView pane = pane();
        mEditBar.setChanges(pane == null ? 0 : pane.widgetEditChanges());
        syncEditBarSelection(pane);
    }

    /** The selection the bar's bin and gear were last shown for; a change cancels a held press. */
    private int mEditBarSelection = com.termux.app.launcher.widget.WidgetPaneView.NO_SELECTION;

    /** The bar's bin and gear follow the pane's selection, a press held across a change cancelled. */
    private void syncEditBarSelection(
            @Nullable com.termux.app.launcher.widget.WidgetPaneView pane) {
        if (mEditBar == null) return;
        int selection = pane == null ? com.termux.app.launcher.widget.WidgetPaneView.NO_SELECTION
            : pane.widgetEditSelection();
        if (selection != mEditBarSelection) {
            mEditBarSelection = selection;
            mEditBar.cancelWidgetPresses();
        }
        mEditBar.setWidgetActions(pane != null && pane.widgetEditSelected(),
            pane != null && pane.widgetEditSelectionHasSettings());
    }

    @Nullable
    private com.termux.app.launcher.widget.WidgetPaneView pane() {
        return mGrid instanceof com.termux.app.launcher.widget.WidgetPaneView
            ? (com.termux.app.launcher.widget.WidgetPaneView) mGrid : null;
    }

    /** Put the controls away, for a host that moved the wall on. */
    /** Whether the border tab is out (or coming out). */
    @androidx.annotation.VisibleForTesting
    boolean isControlsTabShown() {
        return mControls != null && mControls.isControlsShown();
    }

    /** The tab, for a test that has to find where it came out. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    PaneControlsView controlsTab() {
        return mControls;
    }

    /**
     * The ? of the tab that is up, in screen coordinates; false when no tab is showing. The tab
     * draws its buttons rather than laying them out as views, so nothing outside can find that one.
     */
    public boolean helpButtonRectOnScreen(@androidx.annotation.NonNull android.graphics.Rect out) {
        if (mControls == null || !mControls.actionBounds(ACTION_HELP, mHelpButtonBounds)) return false;
        int[] origin = new int[2];
        mControls.getLocationOnScreen(origin);
        out.set(Math.round(mHelpButtonBounds.left) + origin[0],
            Math.round(mHelpButtonBounds.top) + origin[1],
            Math.round(mHelpButtonBounds.right) + origin[0],
            Math.round(mHelpButtonBounds.bottom) + origin[1]);
        return !out.isEmpty();
    }
    private final android.graphics.RectF mHelpButtonBounds = new android.graphics.RectF();

    /** Where the plus sits on the resting tab; false when the tab is not out. */
    @androidx.annotation.VisibleForTesting
    boolean addPageButtonBounds(@NonNull RectF out) {
        return mControls != null && mControls.actionBounds(ACTION_ADD_PAGE, out);
    }

    public void dismissControls() {
        dismissGridSizePopup();
        if (mControls != null) mControls.dismiss();
    }

    private void applyRestingActions() {
        if (mControls == null) return;
        mControls.setActions(PaneControlsView.Action.glyph(ACTION_EDIT, CornerTabGlyphs.EDIT,
                getContext().getString(R.string.pane_controls_edit_widgets)),
            PaneControlsView.Action.drawn(ACTION_ADD_PAGE, WidgetPaneFrame::drawPlusMark,
                PaneControlsView.TINT_PRIMARY,
                getContext().getString(R.string.pane_controls_add_page)),
            PaneControlsView.Action.glyph(ACTION_APPEARANCE, CornerTabGlyphs.APPEARANCE,
                getContext().getString(R.string.pane_controls_wallpaper_style)),
            // No minimal button: minimal mode is the Terminal's, and a Home page never enters it.
            PaneControlsView.Action.label(ACTION_HELP, CornerTabGlyphs.help(getContext()),
                getContext().getString(R.string.pane_controls_help)));
    }

    /** Redraws the tab, whose minimal-mode glyph follows the launcher's state. */
    public void invalidateControls() {
        if (mControls != null) mControls.invalidate();
    }

    /** The tick, in the same hand-drawn family the panes' own close and maximise marks use. */
    public static void drawTickMark(@NonNull Canvas canvas, @NonNull RectF button,
                                     @NonNull Paint paint, float density) {
        float cx = button.centerX();
        float cy = button.centerY();
        canvas.drawLine(cx - 5f * density, cy - 0.5f * density,
            cx - 1.5f * density, cy + 3.5f * density, paint);
        canvas.drawLine(cx - 1.5f * density, cy + 3.5f * density,
            cx + 5f * density, cy - 4f * density, paint);
    }

    /** The plus, drawn in the same family: another widgets page. */
    private static void drawPlusMark(@NonNull Canvas canvas, @NonNull RectF button,
                                     @NonNull Paint paint, float density) {
        float cx = button.centerX();
        float cy = button.centerY();
        canvas.drawLine(cx - 5f * density, cy, cx + 5f * density, cy, paint);
        canvas.drawLine(cx, cy - 5f * density, cx, cy + 5f * density, paint);
    }

    /** The plus, which the grid's own coordinator answers. */
    private void runAddWidgetPage() {
        if (!(mGrid instanceof com.termux.app.launcher.widget.WidgetPaneView)) return;
        ((com.termux.app.launcher.widget.WidgetPaneView) mGrid).addWidgetPage();
    }

    private void runControl(int id) {
        if (id == ACTION_ADD_PAGE) {
            runAddWidgetPage();
            dismissControls();
            return;
        }
        if (mHost == null) return;
        if (id == ACTION_HELP) { mHost.showHelpOverlay(); dismissControls(); }
        else if (id == ACTION_APPEARANCE) { dismissControls(); mHost.openSurfaceEditor(); }
        else if (id == ACTION_MINIMAL) { dismissControls(); mHost.toggleMinimalMode(); }
        // An empty page has no widget to edit, but its grid can still be sized for what comes.
        else if (id == ACTION_EDIT && !mHost.editWidgets()) openGridSizePopup();
    }

    /**
     * The pencil, asked for from outside the tab (Home's long-press sheet's Edit pages): edit the
     * widgets, or on a page with none, the grid's wheels hanging off {@code anchor}, a rectangle in
     * this page's own coordinates.
     */
    public void runPencil(@NonNull android.graphics.RectF anchor) {
        if (mHost == null) return;
        dismissControls();
        if (!mHost.editWidgets()) openGridSizePopup(anchor);
    }

    /** The wheels, hanging off the tab that opened them. */
    private void openGridSizePopup() {
        if (mHost == null || mControls == null) return;
        android.graphics.RectF tab = new android.graphics.RectF();
        mControls.tabBounds(tab);
        openGridSizePopup(tab);
    }

    /** The wheels, hanging off the edit bar's grid chip. */
    private void openGridSizePopup(@NonNull View chip) {
        int[] chipAt = new int[2];
        int[] pageAt = new int[2];
        chip.getLocationOnScreen(chipAt);
        getLocationOnScreen(pageAt);
        float left = chipAt[0] - pageAt[0];
        float top = chipAt[1] - pageAt[1];
        openGridSizePopup(new android.graphics.RectF(left, top, left + chip.getWidth(),
            top + chip.getHeight()));
    }

    private void openGridSizePopup(@NonNull android.graphics.RectF tab) {
        if (mHost == null) return;
        dismissGridSizePopup();
        mGridSizePopup = com.termux.app.launcher.widget.WidgetGridSizePopup.show(this, tab,
            mHost.widgetGridColumns(), mHost.widgetGridRows(), mHost.widgetGridCaps(),
            (columns, rows) -> {
                if (mHost != null) mHost.setWidgetGrid(columns, rows);
                refreshEditBar();
            });
    }

    @androidx.annotation.VisibleForTesting
    boolean isGridSizePopupShown() {
        return mGridSizePopup != null && mGridSizePopup.isShowing();
    }

    private void dismissGridSizePopup() {
        if (mGridSizePopup != null) {
            mGridSizePopup.dismiss();
            mGridSizePopup = null;
        }
    }

    /**
     * A hold on one of the page's corners drops the controls out of it, as a hold on a pane's
     * corner does; a tap on one of them runs it, and a touch anywhere else puts them away and goes
     * on to the grid.
     *
     * <p>A corner square is not a button. The finger that lands in one is the widgets' until it
     * has rested for {@link HoldTiming#holdTimeoutMs()}, so a tap, a drag and a widget's own
     * controls all reach the grid as if the square were not there; only when the hold fires does
     * this frame take the gesture, which is where the child is told to forget it.
     */
    @Override
    public boolean onInterceptTouchEvent(@NonNull MotionEvent event) {
        // The cancel the corner sends the grid when it claims the hold passes back through here:
        // it is for the child, and reading it as the end of the gesture would undo the claim.
        if (mCancellingGrid) return false;
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) return onFrameDown(event);
        // Read before the event is played: the hold is claimed by its timer rather than by a
        // touch, so an event arriving after it is the first the grid must not see.
        boolean claimed = mHold.isClaimed();
        onHoldEvent(event);
        return mPressedAction != PaneControlsView.ACTION_NONE || claimed;
    }

    /**
     * The finger landed. The tab's own buttons are taken at once — the tab is a control, and it is
     * tapped — and a corner only starts its timer, leaving the gesture with the grid.
     *
     * @return whether this frame takes the touch from the widgets.
     */
    private boolean onFrameDown(@NonNull MotionEvent event) {
        cancelHold();
        mPressedAction = PaneControlsView.ACTION_NONE;
        mPressedCorner = CornerZones.NONE;
        mTouchMoved = false;
        mDownX = event.getX();
        mDownY = event.getY();
        mShownAtDown = mControls != null && mControls.isControlsShown();
        mShownCornerAtDown = mShownAtDown ? mControls.corner() : CornerZones.NONE;
        if (mShownAtDown) {
            int action = mControls.actionAt(mDownX, mDownY);
            if (action != PaneControlsView.ACTION_NONE) {
                mPressedAction = action;
                return true;
            }
            // The editing tab is the mode's own chrome, so only leaving the mode puts it away.
            if (!mEditing) mControls.dismiss();
        }
        float slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        int corner = mHold.down(mDownX, mDownY, getWidth(), getHeight(),
            getResources().getDisplayMetrics().density, editChromeWantsPoint(mDownX, mDownY),
            slop);
        // Whether the grid may run a long press of its own is settled here, on the landing point,
        // rather than by whichever timer fires first: a press in a square is the corner's.
        applyGridHoldExemption();
        if (corner == CornerZones.NONE) return false;
        mPressedCorner = corner;
        mHoldHandler.postDelayed(mHoldElapsed, HoldTiming.holdTimeoutMs());
        return false;
    }

    /**
     * One event of a gesture that started in a corner square. It arrives here from
     * {@link #onInterceptTouchEvent} while the grid is holding the gesture and from
     * {@link #onTouchEvent} once nothing else wants it — never both, since a frame that is
     * intercepting has no child left to dispatch to.
     */
    private void onHoldEvent(@NonNull MotionEvent event) {
        if (!mHold.isTracking()) return;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                if (mHold.move(event.getX(), event.getY()) == CornerHold.Move.ABANDONED)
                    mHoldHandler.removeCallbacks(mHoldElapsed);
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                // Two fingers on a page are a scroll or a pinch, never a hold.
                if (mHold.secondFinger()) mHoldHandler.removeCallbacks(mHoldElapsed);
                break;
            case MotionEvent.ACTION_UP:
                mHoldHandler.removeCallbacks(mHoldElapsed);
                if (mHold.lift() == CornerHold.Lift.OPEN_TAB) openHeldCornerTab();
                mPressedCorner = CornerZones.NONE;
                break;
            case MotionEvent.ACTION_CANCEL:
                cancelHold();
                break;
            default:
                break;
        }
        // A corner that gave the gesture up hands the grid its long press back in the same breath.
        applyGridHoldExemption();
    }

    /**
     * The hold time passed with the finger still in the square. The corner takes the gesture from
     * here: the grid is told its touch is over, the hand is told the hold was heard, and every
     * event from now on is this frame's.
     */
    private void onHoldElapsed() {
        if (!mHold.holdElapsed()) return;
        cancelGridGesture();
        Haptics.tick(this, HapticFeedbackConstants.LONG_PRESS);
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
    }

    /**
     * Tell the grid the touch it has been tracking is over, the moment the corner claims it. A
     * cancel is the one ending that leaves nothing behind — no tap, no menu, no half-started drag
     * — which is what a finger that turned out to be a corner hold owes the widgets. Waiting for
     * the next event to intercept is not the same thing: a finger that is holding still sends no
     * events, and the grid's own long press fired into the gap.
     */
    private void cancelGridGesture() {
        long now = SystemClock.uptimeMillis();
        MotionEvent cancel =
            MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, mDownX, mDownY, 0);
        mCancellingGrid = true;
        try {
            // Down the frame's own dispatch, so whichever child is holding the stream is the one
            // told to forget it — and the frame stops being a touch target for it in the bargain.
            dispatchTouchEvent(cancel);
        } finally {
            mCancellingGrid = false;
            cancel.recycle();
        }
    }

    /**
     * Hold the grid's own long press back for as long as a corner may still claim the finger, and
     * give it back the moment one cannot. One question, asked of {@link CornerHoldArbiter} after
     * every event, so the two are never both armed on the same press.
     */
    private void applyGridHoldExemption() {
        if (mGrid instanceof com.termux.app.launcher.widget.WidgetPaneView) {
            ((com.termux.app.launcher.widget.WidgetPaneView) mGrid)
                .setHoldExempt(!mHold.contentMayLongPress());
        }
    }

    /** Out of the corner that was held; the corner it is already out of puts it away again. */
    private void openHeldCornerTab() {
        // While widgets are being edited the edit bar carries every action; the corners rest.
        if (mControls == null || mPressedCorner == CornerZones.NONE || mEditing) return;
        if (!mShownAtDown || mShownCornerAtDown != mPressedCorner) mControls.show(mPressedCorner);
        else dismissControls();
    }

    private void cancelHold() {
        mHoldHandler.removeCallbacks(mHoldElapsed);
        mHold.reset();
        mPressedCorner = CornerZones.NONE;
        applyGridHoldExemption();
    }

    /**
     * Which corner a touch down may be held at for the page, or {@link CornerZones#NONE} when the
     * point is none of them. The edit chrome comes first: a widget's own remove chip and resize
     * handles are inside the page's corners, and they are the widget's whatever the finger does.
     */
    @androidx.annotation.VisibleForTesting
    static int claimedCorner(float x, float y, int width, int height, float density,
                             boolean editChromeWantsPoint) {
        return CornerHoldArbiter.cornerFor(x, y, width, height, density, editChromeWantsPoint);
    }

    /**
     * Whether the widget edit chrome has something at this point. The grid's outermost cells are
     * only the grid's own 6dp padding from the page's rim, so a top-row widget's remove chip and
     * an edge cell's resize handles land inside the border band; those presses are the widget's,
     * not the page's.
     */
    private boolean editChromeWantsPoint(float x, float y) {
        if (!mEditing || !(mGrid instanceof com.termux.app.launcher.widget.WidgetPaneView)) {
            return false;
        }
        com.termux.app.launcher.widget.WidgetPaneView pane =
            (com.termux.app.launcher.widget.WidgetPaneView) mGrid;
        return pane.widgetEditWantsPoint(x - pane.getLeft(), y - pane.getTop());
    }

    /**
     * What a gesture the grid did not want does next. The tab's buttons are pressed and released
     * here as they always were; a corner is only ever the hold's, and its events are played into
     * the same state machine {@link #onInterceptTouchEvent} feeds.
     */
    @Override
    public boolean onTouchEvent(@NonNull MotionEvent event) {
        if (mCancellingGrid) return false;
        if (mPressedAction == PaneControlsView.ACTION_NONE && !mHold.isTracking()) {
            return super.onTouchEvent(event);
        }
        // The down was read in onInterceptTouchEvent, which every gesture passes through first.
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) return true;
        if (mPressedAction == PaneControlsView.ACTION_NONE) {
            onHoldEvent(event);
            return true;
        }
        float slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                if (Math.hypot(event.getX() - mDownX, event.getY() - mDownY) > slop) mTouchMoved = true;
                return true;
            case MotionEvent.ACTION_UP:
                if (mControls != null && !mTouchMoved
                    && mControls.actionAt(event.getX(), event.getY()) == mPressedAction) {
                    Haptics.tick(this, HapticFeedbackConstants.CONTEXT_CLICK);
                    // Help reads the ? off the tab, so it runs while the tab is still out and puts
                    // the tab away itself.
                    if (mPressedAction != ACTION_HELP)
                        mControls.dismiss();
                    mControls.activate(mPressedAction);
                }
                mPressedAction = PaneControlsView.ACTION_NONE;
                return true;
            case MotionEvent.ACTION_CANCEL:
                mPressedAction = PaneControlsView.ACTION_NONE;
                return true;
            default:
                return true;
        }
    }

    /**
     * Dress the page. Idempotent and cheap, so it can run on every surface-editor slider tick and
     * on every frost refresh, exactly as the panes' own pass does.
     */
    @Override
    public void applyStyle(@Nullable PaneSurfaceStyle style) {
        mStyle = style;
        if (!mWidgetsOnGlassWatched) readWidgetsOnGlass();
        float density = getResources().getDisplayMetrics().density;
        float requestedRadiusPx = PaneGlass.radiusPx(style, density);
        // A Home page wears no frame (ADR 0008): no slab, no line, the widgets straight on the
        // wallpaper as on any launcher. The style still dresses the corner tab below.
        boolean framed = false;
        boolean glass = PaneGlass.apply(framed ? style : null, this, mGlass, requestedRadiusPx);
        // The page's frame line: the slab's lit rim on glass, the terminal's plain stroke while
        // the border preference is on without it. Drawn on the page itself, so it moves with the
        // page and fades with the other pages' rims, and so the border drag that pages the wall
        // (BorderDrag) has the same line to find here as on the terminal. Off both, no line.
        boolean border = framed && (glass || PaneRim.plainBorderWanted(style));
        float radiusPx = border ? requestedRadiusPx : 0f;
        float strokePx = glass ? com.termux.app.GlassRimRenderer.strokePx(density)
            : border ? PaneRim.stockStrokePx(density) : 0f;
        // The tab is part of the page's own outline: it sits flush in the corner it came out of,
        // inside the rim's line, and that line is its outer edge. Its material is its own fixed
        // recipe, the app's wallpaper blur under a panel scrim, the same on every screen; with no
        // line there is nothing for it to sit inside.
        if (mControls != null) {
            mControls.setPaneBorder(radiusPx, strokePx);
            PaneGlass.dressTab(style, mControls, com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.PAGE_WALL);
        }
        // A page is never a divided pane, so its radius is the surface's own. The frame clips to
        // it under any line, as the lone terminal pane's host does under the plain border: a
        // widget's square corner poking past the arc reads as the frame being broken.
        setPaneShape(radiusPx, border);
        // The page is alone on screen while it shows, so it wears the shared rim, the same
        // border as the status bar, dock and keyboard, never the focus colour.
        if (border) mRim.apply(this, glass, radiusPx, PaneBorderStyle.lone(), style);
        else mRim.clear(this);
        // The widgets take the Look this pass hands out, in the same pass as every pane, so none
        // of them is left drawing a frame the cache has let go. A copy: a widget whose card
        // changes may register again while it is fed.
        syncLookWorn();
        PaneSurfaceStyle look = widgetGlassStyle();
        for (com.termux.app.launcher.widget.builtin.BuiltinWidgetView widget
                : new java.util.ArrayList<>(mGlassWidgets))
            widget.onGlassStyle(look);
        // The hosted app widgets' cells take the same corner in the same pass.
        if (look != null && mGrid instanceof com.termux.app.launcher.widget.WidgetPaneView) {
            ((com.termux.app.launcher.widget.WidgetPaneView) mGrid).grid()
                .setCellCornerRadius(PaneGlass.radiusPx(look, density));
        }
        // The labels, the hint and the page dots read the wallpaper under them through the same
        // Look, so a new wallpaper, dim or mode reaches them on the pass that reaches the widgets.
        if (mGrid instanceof com.termux.app.launcher.widget.WidgetPaneView)
            ((com.termux.app.launcher.widget.WidgetPaneView) mGrid).refreshWallpaperInk();
        // So does Home's grabber, which stands over the dock where the dock shows no dashes.
        if (look instanceof com.termux.app.chrome.WidgetInkSource) {
            for (android.view.ViewParent p = getParent(); p != null; p = p.getParent()) {
                if (p instanceof PaneWallLayout) {
                    ((PaneWallLayout) p).refreshHomeGrabberGround(
                        (com.termux.app.chrome.WidgetInkSource) look);
                    break;
                }
            }
        }
    }

    /**
     * The wall moved this page, or the wallpaper panned under it: its widgets re-dress. The slab
     * and the tab re-aim through the glass service ({@code SlabAim}). Per frame of a slide.
     */
    public void onWallMoved() {
        for (com.termux.app.launcher.widget.builtin.BuiltinWidgetView widget : mGlassWidgets)
            widget.onGlassMoved();
    }

    /** How much of the page's rim the wall's slide leaves showing; see PaneWallPolicy#outlineAlpha. */
    @Override
    public void setOutlineTravelAlpha(float alpha) {
        mRim.setTravelAlpha(alpha);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (mSystemWatch != null) mSystemWatch.stop();
        unwatchWidgetsOnGlass();
        cancelHold();
        dismissGridSizePopup();
        if (mEditBar != null && mEditBar.getParent() != this
                && mEditBar.getParent() instanceof android.view.ViewGroup) {
            // The bar lives in the window's editor layer; it leaves with this page.
            ((android.view.ViewGroup) mEditBar.getParent()).removeView(mEditBar);
            mEditBar = null;
        }
        mRim.cancel();
    }
}
